package dev.dimension.flare.data.network.pinterest

import com.fleeksoft.ksoup.Ksoup
import dev.dimension.flare.common.CacheState
import dev.dimension.flare.common.JSON
import dev.dimension.flare.data.datasource.microblog.handler.UserHandler
import dev.dimension.flare.data.datasource.microblog.loader.UserLoader
import dev.dimension.flare.data.model.ProxyRef
import dev.dimension.flare.data.network.ktorClient
import dev.dimension.flare.data.network.nullableFallbackJson
import dev.dimension.flare.data.network.pinterest.model.PinterestBoard
import dev.dimension.flare.data.network.pinterest.model.PinterestBoardsPage
import dev.dimension.flare.data.network.pinterest.model.PinterestFeedPage
import dev.dimension.flare.data.network.pinterest.model.PinterestPin
import dev.dimension.flare.data.network.pinterest.model.PinterestPinner
import dev.dimension.flare.data.network.pinterest.model.PinterestRepinResult
import dev.dimension.flare.data.network.pinterest.model.PinterestResourceEnvelope
import dev.dimension.flare.data.network.pinterest.model.PinterestViewerUser
import dev.dimension.flare.data.platform.PINTEREST_HOST
import dev.dimension.flare.data.platform.PINTEREST_PLATFORM_ID
import dev.dimension.flare.data.platform.PINTEREST_SHORT_LINK_HOST
import dev.dimension.flare.data.platform.PinterestCredential
import dev.dimension.flare.data.repository.LoginExpiredException
import dev.dimension.flare.model.MicroBlogKey
import dev.dimension.flare.model.PlatformShortLink
import dev.dimension.flare.ui.model.UiHandle
import dev.dimension.flare.ui.model.UiProfile
import dev.dimension.flare.ui.model.mapper.toPinner
import io.ktor.client.HttpClient
import io.ktor.client.HttpClientConfig
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.forms.FormDataContent
import io.ktor.client.request.get
import io.ktor.client.request.head
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.client.statement.request
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.Parameters
import io.ktor.http.URLProtocol
import io.ktor.http.Url
import io.ktor.http.encodeURLQueryComponent
import io.ktor.http.encodedPath
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import kotlinx.serialization.serializer
import kotlin.time.Clock

internal const val PINTEREST_END_BOOKMARK: String = "-end-"
private const val DEFAULT_SAVE_BOARD_NAME: String = "Flare Saved"
private val pinterestNumericIdRegex = Regex("[1-9][0-9]{0,29}")
private val pinterestUsernameRegex = Regex("[A-Za-z0-9_.-]{1,64}")

internal object PinterestUserHandleCache {
    private const val MAX_ENTRIES = 512
    private val mapState = MutableStateFlow<Map<String, String>>(emptyMap())

    fun record(
        userId: String?,
        username: String?,
    ) {
        val cleanId = userId?.trim()?.takeIf(pinterestNumericIdRegex::matches) ?: return
        val cleanUsername =
            username
                ?.trim()
                ?.removePrefix("@")
                ?.takeIf { pinterestUsernameRegex.matches(it) && !pinterestNumericIdRegex.matches(it) }
                ?: return
        mapState.update { current ->
            if (current[cleanId] == cleanUsername) {
                current
            } else {
                val mutable = LinkedHashMap<String, String>(current)
                mutable.remove(cleanId)
                mutable[cleanId] = cleanUsername
                while (mutable.size > MAX_ENTRIES) {
                    val eldestKey = mutable.keys.firstOrNull() ?: break
                    mutable.remove(eldestKey)
                }
                mutable
            }
        }
    }

    fun usernameFor(userId: String): String? = mapState.value[userId.trim()]
}

internal class PinterestService(
    private val credentialFlow: Flow<PinterestCredential>,
    private val accountKey: MicroBlogKey? = null,
    private val onCredentialRefreshed: suspend (PinterestCredential, PinterestCredential) -> Unit = { _, _ -> },
    private val proxy: ProxyRef = ProxyRef.Global,
    private val circuitBreaker: PinterestCircuitBreaker? = null,
    private val now: () -> Long = { Clock.System.now().toEpochMilliseconds() },
    engine: HttpClientEngine? = null,
) {
    private val csrfRefreshMutex = Mutex()
    private val defaultBoardMutex = Mutex()
    private val cachedDefaultSaveBoardId = MutableStateFlow<String?>(null)
    private val savedPinRepinIds = MutableStateFlow<Map<String, String>>(emptyMap())

    private val clientConfig: HttpClientConfig<*>.() -> Unit = {
        followRedirects = false
        expectSuccess = false
        install(ContentNegotiation) {
            nullableFallbackJson(JSON)
        }
        install(PinterestHeaderPlugin) {
            credentials = credentialFlow
            now = this@PinterestService.now
        }
    }

    private val client: HttpClient by lazy {
        if (engine != null) {
            HttpClient(engine, clientConfig)
        } else {
            ktorClient(
                proxy = proxy,
                protectRequestHeaders = true,
                config = clientConfig,
            )
        }
    }

    fun savedRepinIdFor(pinId: String): String? = savedPinRepinIds.value[pinId]

    private suspend fun <T> withBreaker(
        explicitLogin: Boolean = false,
        block: suspend PinterestCircuitBreaker.() -> T,
    ): T {
        val gate =
            circuitBreaker
                ?: PinterestCircuitBreaker.forAccount(accountKey?.toString() ?: "login:${credentialFlow.first().csrfToken.hashCode()}")
        return gate.execute(explicitLogin = explicitLogin) {
            gate.block()
        }
    }

    suspend fun verifyViewerSession(): PinterestViewerUser =
        withBreaker(explicitLogin = true) {
            fetchAuthenticatedViewerInternal()
        }

    private suspend fun PinterestCircuitBreaker.fetchAuthenticatedViewerInternal(): PinterestViewerUser {
        val settingsViewer =
            runCatching {
                val dataJson =
                    Json.encodeToString(
                        buildJsonObject {
                            putJsonObject("options") {}
                            putJsonObject("context") {}
                        },
                    )
                val envelope =
                    requestResource<JsonObject>(
                        path = "/resource/UserSettingsResource/get/",
                        sourceUrl = "/",
                        pwsHandler = "www/index.js",
                        dataParam = dataJson,
                    )
                val payloadViewer =
                    envelope.resourceResponse?.data?.let {
                        JSON.decodeFromJsonElement<PinterestViewerUser>(it)
                    }
                val contextViewer = envelope.clientContext?.user
                payloadViewer?.mergedWith(contextViewer) ?: contextViewer
            }.getOrElse { error ->
                if (
                    error is CancellationException ||
                    error is LoginExpiredException ||
                    error is PinterestAuthenticationException ||
                    error is PinterestRateLimitedException
                ) {
                    throw error
                }
                null
            }

        if (settingsViewer != null && settingsViewer.hasValidViewerId()) {
            val enriched = enrichViewerIfNeeded(settingsViewer)
            PinterestUserHandleCache.record(enriched.id, enriched.username)
            maybePersistUsername(enriched.username)
            return enriched
        }

        val ssrViewer = fetchViewerFromSsrHomePage()
        if (ssrViewer != null && ssrViewer.hasValidViewerId()) {
            val enriched = enrichViewerIfNeeded(ssrViewer)
            PinterestUserHandleCache.record(enriched.id, enriched.username)
            maybePersistUsername(enriched.username)
            return enriched
        }

        throw authExpiredException("Unable to verify authenticated Pinterest viewer.")
    }

    private suspend fun PinterestCircuitBreaker.enrichViewerIfNeeded(viewer: PinterestViewerUser): PinterestViewerUser {
        val cleanUsername = viewer.username?.trim()?.takeIf(String::isNotEmpty) ?: return viewer
        val hasAvatar =
            listOf(
                viewer.imageXlargeUrl,
                viewer.imageLargeUrl,
                viewer.imageMediumUrl,
                viewer.profileImage,
                viewer.imageSmallUrl,
            ).any { !it.isNullOrBlank() }
        val hasName = !viewer.resolvedFullName().isNullOrBlank()
        if (hasAvatar && hasName) return viewer

        val fullProfile =
            runCatching { fetchUserResourceByUsername(cleanUsername) }.getOrNull()
                ?: return viewer
        return viewer.mergedWith(
            PinterestViewerUser(
                id = fullProfile.id,
                username = fullProfile.username,
                fullName = fullProfile.resolvedDisplayName(),
                firstName = fullProfile.firstName,
                lastName = fullProfile.lastName,
                about = fullProfile.about,
                imageXlargeUrl = fullProfile.imageXlargeUrl,
                imageLargeUrl = fullProfile.imageLargeUrl,
                imageMediumUrl = fullProfile.imageMediumUrl,
                imageSmallUrl = fullProfile.imageSmallUrl,
                profileImage = fullProfile.profileImage,
                followerCount = fullProfile.followerCount,
                followingCount = fullProfile.followingCount,
                pinCount = fullProfile.pinCount,
                isVerifiedMerchant = fullProfile.isVerifiedMerchant,
                verifiedIdentity = fullProfile.verifiedIdentity,
            ),
        )
    }

    suspend fun getHomeFeed(bookmark: String? = null): PinterestFeedPage =
        withBreaker {
            val dataJson =
                Json.encodeToString(
                    buildJsonObject {
                        putJsonObject("options") {
                            put(
                                "bookmarks",
                                buildJsonArray {
                                    if (!bookmark.isNullOrBlank()) add(bookmark)
                                },
                            )
                            put("field_set_key", "hf_grid")
                            put("in_nux", false)
                            put("prepend", false)
                        }
                        putJsonObject("context") {}
                    },
                )
            val envelope =
                requestResource<JsonArray>(
                    path = "/resource/UserHomefeedResource/get/",
                    sourceUrl = "/",
                    pwsHandler = "www/index.js",
                    dataParam = dataJson,
                )
            extractFeedPage(envelope, bookmark)
        }

    suspend fun getFollowingFeed(bookmark: String? = null): PinterestFeedPage =
        withBreaker {
            val dataJson =
                Json.encodeToString(
                    buildJsonObject {
                        putJsonObject("options") {
                            put(
                                "bookmarks",
                                buildJsonArray {
                                    if (!bookmark.isNullOrBlank()) add(bookmark)
                                },
                            )
                            put("field_set_key", "grid_item")
                        }
                        putJsonObject("context") {}
                    },
                )
            val envelope =
                requestResource<JsonElement>(
                    path = "/resource/UserFollowingFeedResource/get/",
                    sourceUrl = "/following/",
                    pwsHandler = "www/following.js",
                    dataParam = dataJson,
                )
            extractFlexibleFeedPage(envelope, bookmark)
        }

    suspend fun getPinDetail(pinId: String): PinterestPin =
        withBreaker {
            val cleanId = pinId.trim()
            require(pinterestNumericIdRegex.matches(cleanId)) { "Invalid Pinterest pin ID: $pinId" }
            val sourceUrl = "/pin/$cleanId/"
            val dataJson =
                Json.encodeToString(
                    buildJsonObject {
                        putJsonObject("options") {
                            put("id", cleanId)
                            put("field_set_key", "detailed")
                            put("fetch_visual_search_objects", false)
                        }
                        putJsonObject("context") {}
                    },
                )
            val envelope =
                requestResource<JsonObject>(
                    path = "/resource/PinResource/get/",
                    sourceUrl = sourceUrl,
                    pwsHandler = "www/pin/[id].js",
                    dataParam = dataJson,
                )
            val dataObj =
                envelope.resourceResponse?.data
                    ?: throw PinterestRequestException("Pinterest did not return pin $cleanId.")
            JSON.decodeFromJsonElement<PinterestPin>(dataObj).also { pin ->
                PinterestUserHandleCache.record(pin.pinner?.id, pin.pinner?.username)
                PinterestUserHandleCache.record(pin.nativeCreator?.id, pin.nativeCreator?.username)
                PinterestUserHandleCache.record(pin.originPinner?.id, pin.originPinner?.username)
            }
        }

    suspend fun getRelatedPins(
        pinId: String,
        bookmark: String? = null,
    ): PinterestFeedPage =
        withBreaker {
            val cleanId = pinId.trim()
            require(pinterestNumericIdRegex.matches(cleanId)) { "Invalid Pinterest pin ID: $pinId" }
            val sourceUrl = "/pin/$cleanId/"
            val dataJson =
                Json.encodeToString(
                    buildJsonObject {
                        putJsonObject("options") {
                            put("pin", cleanId)
                            put("context_pin_ids", buildJsonArray {})
                            put("search_query", "")
                            put("source", "deep_linking")
                            put("top_level_source", "deep_linking")
                            put("top_level_source_depth", 1)
                            put("is_pdp", false)
                            put(
                                "bookmarks",
                                buildJsonArray {
                                    if (!bookmark.isNullOrBlank()) add(bookmark)
                                },
                            )
                        }
                        putJsonObject("context") {}
                    },
                )
            val envelope =
                requestResource<JsonElement>(
                    path = "/resource/RelatedModulesResource/get/",
                    sourceUrl = sourceUrl,
                    pwsHandler = "www/pin/[id].js",
                    dataParam = dataJson,
                )
            val page = extractFlexibleFeedPage(envelope, bookmark)
            page.copy(
                items =
                    page.items.filterNot { item ->
                        (item["id"] as? JsonPrimitive)?.contentOrNull?.trim() == cleanId
                    },
            )
        }

    suspend fun searchPins(
        query: String,
        bookmark: String? = null,
    ): PinterestFeedPage =
        withBreaker {
            val cleanQuery = query.trim()
            if (cleanQuery.isEmpty()) {
                return@withBreaker PinterestFeedPage(items = emptyList(), nextBookmark = null)
            }
            val encodedQuery = cleanQuery.encodeURLQueryComponent()
            val sourceUrl = "/search/pins/?q=$encodedQuery&rs=typed"
            val dataJson =
                Json.encodeToString(
                    buildJsonObject {
                        putJsonObject("options") {
                            put("query", cleanQuery)
                            put("scope", "pins")
                            put("auto_correction_disabled", false)
                            put("redux_normalize_feed", true)
                            put("rs", "typed")
                            put(
                                "bookmarks",
                                buildJsonArray {
                                    if (!bookmark.isNullOrBlank()) add(bookmark)
                                },
                            )
                        }
                        putJsonObject("context") {}
                    },
                )
            val envelope =
                requestResource<JsonElement>(
                    path = "/resource/BaseSearchResource/get/",
                    sourceUrl = sourceUrl,
                    pwsHandler = "www/search/[scope].js",
                    dataParam = dataJson,
                )
            extractFlexibleFeedPage(envelope, bookmark)
        }

    suspend fun getUserBoards(
        usernameOrId: String? = null,
        bookmark: String? = null,
    ): PinterestBoardsPage =
        withBreaker {
            val resolvedUsername =
                if (usernameOrId.isNullOrBlank() || usernameOrId.trim() == accountKey?.id) {
                    resolveOwnUsernameInternal()
                } else {
                    resolveUsernameForIdentifierInternal(usernameOrId)
                }
            val sourceUrl = "/$resolvedUsername/_saved/"
            val dataJson =
                Json.encodeToString(
                    buildJsonObject {
                        putJsonObject("options") {
                            put("username", resolvedUsername)
                            put("privacy_filter", "all")
                            put("sort", "last_pinned_to")
                            put("field_set_key", "profile_grid_item")
                            put("group_by", "visibility")
                            put("include_profile_pins", false)
                            put("redux_normalize_feed", true)
                            put(
                                "bookmarks",
                                buildJsonArray {
                                    if (!bookmark.isNullOrBlank()) add(bookmark)
                                },
                            )
                        }
                        putJsonObject("context") {}
                    },
                )
            val envelope =
                requestResource<JsonElement>(
                    path = "/resource/BoardsResource/get/",
                    sourceUrl = sourceUrl,
                    pwsHandler = "www/[username]/_saved.js",
                    dataParam = dataJson,
                )
            val rawPage = extractFlexibleFeedPage(envelope, bookmark)
            val boards =
                rawPage.items
                    .mapNotNull { obj ->
                        runCatching { JSON.decodeFromJsonElement<PinterestBoard>(obj) }.getOrNull()
                    }.filter { board ->
                        val type = board.type?.trim()?.lowercase()
                        (type == null || type == "board") &&
                            !board.id.isNullOrBlank() &&
                            !board.name.isNullOrBlank()
                    }.distinctBy { it.id }
            boards.forEach { board ->
                PinterestUserHandleCache.record(board.owner?.id, board.owner?.username)
            }
            if ((usernameOrId.isNullOrBlank() || usernameOrId.trim() == accountKey?.id) && boards.isNotEmpty()) {
                val firstId = boards.first().id?.trim()
                if (!firstId.isNullOrEmpty() && cachedDefaultSaveBoardId.value == null) {
                    cachedDefaultSaveBoardId.value = firstId
                }
            }
            PinterestBoardsPage(
                boards = boards,
                nextBookmark = rawPage.nextBookmark,
            )
        }

    suspend fun getBoardFeed(
        boardId: String,
        boardUrl: String? = null,
        bookmark: String? = null,
    ): PinterestFeedPage =
        withBreaker {
            val cleanBoardId = boardId.trim()
            require(pinterestNumericIdRegex.matches(cleanBoardId)) { "Invalid Pinterest board ID: $boardId" }
            val normalizedBoardUrl =
                boardUrl
                    ?.trim()
                    ?.takeIf { it.startsWith("/") && it.none { ch -> ch.code < 32 } }
                    ?: "/"
            val dataJson =
                Json.encodeToString(
                    buildJsonObject {
                        putJsonObject("options") {
                            put("board_id", cleanBoardId)
                            if (normalizedBoardUrl != "/") {
                                put("board_url", normalizedBoardUrl)
                            }
                            put("page_size", 25)
                            put("prepend", false)
                            put("field_set_key", "react_grid_pin")
                            put("filter_section_pins", false)
                            put(
                                "bookmarks",
                                buildJsonArray {
                                    if (!bookmark.isNullOrBlank()) add(bookmark)
                                },
                            )
                        }
                        putJsonObject("context") {}
                    },
                )
            val envelope =
                requestResource<JsonElement>(
                    path = "/resource/BoardFeedResource/get/",
                    sourceUrl = normalizedBoardUrl,
                    pwsHandler = if (normalizedBoardUrl == "/") "www/index.js" else "www/[username]/[slug].js",
                    dataParam = dataJson,
                )
            extractFlexibleFeedPage(envelope, bookmark)
        }

    suspend fun savePinToBoard(
        pinId: String,
        boardId: String? = null,
    ): PinterestRepinResult =
        withBreaker {
            val cleanPinId = pinId.trim()
            require(pinterestNumericIdRegex.matches(cleanPinId)) { "Invalid Pinterest pin ID: $pinId" }
            val targetBoardId =
                boardId
                    ?.trim()
                    ?.takeIf(pinterestNumericIdRegex::matches)
                    ?: resolveOrCreateDefaultSaveBoardId()
            val sourceUrl = "/pin/$cleanPinId/"
            val dataJson =
                Json.encodeToString(
                    buildJsonObject {
                        putJsonObject("options") {
                            put("board_id", targetBoardId)
                            put("pin_id", cleanPinId)
                            put("is_buyable_pin", false)
                            put("is_removable", false)
                        }
                        putJsonObject("context") {}
                    },
                )
            val envelope =
                requestResource<JsonObject>(
                    path = "/resource/RepinResource/create/",
                    sourceUrl = sourceUrl,
                    pwsHandler = "www/pin/[id].js",
                    dataParam = dataJson,
                    method = HttpMethod.Post,
                )
            val createdPinId =
                (envelope.resourceResponse?.data?.get("id") as? JsonPrimitive)
                    ?.contentOrNull
                    ?.trim()
                    ?.takeIf(pinterestNumericIdRegex::matches)
            if (createdPinId != null) {
                savedPinRepinIds.update { it + (cleanPinId to createdPinId) }
            }
            PinterestRepinResult(
                createdPinId = createdPinId,
                boardId = targetBoardId,
            )
        }

    suspend fun deleteSavedPin(
        originalPinId: String,
        repinId: String? = null,
    ) = withBreaker {
        val cleanOriginalId = originalPinId.trim()
        val targetId =
            repinId?.trim()?.takeIf(pinterestNumericIdRegex::matches)
                ?: savedPinRepinIds.value[cleanOriginalId]
                ?: cleanOriginalId
        require(pinterestNumericIdRegex.matches(targetId)) { "Invalid Pinterest pin ID to delete: $targetId" }
        val sourceUrl = "/pin/$targetId/"
        val dataJson =
            Json.encodeToString(
                buildJsonObject {
                    putJsonObject("options") {
                        put("id", targetId)
                    }
                    putJsonObject("context") {}
                },
            )
        requestResource<JsonElement>(
            path = "/resource/PinResource/delete/",
            sourceUrl = sourceUrl,
            pwsHandler = "www/pin/[id].js",
            dataParam = dataJson,
            method = HttpMethod.Post,
        )
        savedPinRepinIds.update { it - cleanOriginalId - targetId }
    }

    private suspend fun PinterestCircuitBreaker.resolveOrCreateDefaultSaveBoardId(): String =
        defaultBoardMutex.withLock {
            cachedDefaultSaveBoardId.value?.let { return@withLock it }
            val ownUsername = resolveOwnUsernameInternal()
            val boardsDataJson =
                Json.encodeToString(
                    buildJsonObject {
                        putJsonObject("options") {
                            put("username", ownUsername)
                            put("privacy_filter", "all")
                            put("sort", "last_pinned_to")
                            put("field_set_key", "profile_grid_item")
                            put("group_by", "visibility")
                            put("include_profile_pins", false)
                            put("redux_normalize_feed", true)
                            put("bookmarks", buildJsonArray {})
                        }
                        putJsonObject("context") {}
                    },
                )
            val boardsEnvelope =
                requestResource<JsonElement>(
                    path = "/resource/BoardsResource/get/",
                    sourceUrl = "/$ownUsername/_saved/",
                    pwsHandler = "www/[username]/_saved.js",
                    dataParam = boardsDataJson,
                )
            val firstExistingBoardId =
                extractFlexibleFeedPage(boardsEnvelope, null)
                    .items
                    .mapNotNull { runCatching { JSON.decodeFromJsonElement<PinterestBoard>(it) }.getOrNull() }
                    .firstOrNull { !it.id.isNullOrBlank() && (it.type == null || it.type.equals("board", ignoreCase = true)) }
                    ?.id
                    ?.trim()
            if (!firstExistingBoardId.isNullOrEmpty()) {
                cachedDefaultSaveBoardId.value = firstExistingBoardId
                return@withLock firstExistingBoardId
            }

            val createBoardJson =
                Json.encodeToString(
                    buildJsonObject {
                        putJsonObject("options") {
                            put("name", DEFAULT_SAVE_BOARD_NAME)
                            put("description", "")
                            put("privacy", "secret")
                        }
                        putJsonObject("context") {}
                    },
                )
            val createEnvelope =
                requestResource<JsonObject>(
                    path = "/resource/BoardResource/create/",
                    sourceUrl = "/$ownUsername/_saved/",
                    pwsHandler = "www/[username]/_saved.js",
                    dataParam = createBoardJson,
                    method = HttpMethod.Post,
                )
            val createdBoardId =
                (createEnvelope.resourceResponse?.data?.get("id") as? JsonPrimitive)
                    ?.contentOrNull
                    ?.trim()
                    ?.takeIf(pinterestNumericIdRegex::matches)
                    ?: throw PinterestRequestException("Unable to locate or create a Pinterest board for saving.")
            cachedDefaultSaveBoardId.value = createdBoardId
            createdBoardId
        }

    suspend fun getUserProfile(usernameOrId: String): PinterestPinner =
        withBreaker {
            val target = usernameOrId.trim().removePrefix("@").trim('/')
            require(pinterestUsernameRegex.matches(target)) { "Invalid Pinterest user identifier: $usernameOrId" }

            // Case 1: Signed-in account's own profile (looked up by numeric accountKey.id on Accounts screen)
            if (accountKey != null && target == accountKey.id) {
                return@withBreaker fetchOwnAccountPinner(accountKey.id)
            }

            // Case 2: Another user's numeric ID -> resolve handle from memory cache or Room CacheDatabase first
            if (pinterestNumericIdRegex.matches(target)) {
                val knownHandle = lookupKnownHandleForUserId(target)
                if (knownHandle != null) {
                    val pinner = fetchUserResourceByUsername(knownHandle)
                    val withId = if (pinner.id.isNullOrBlank()) pinner.copy(id = target) else pinner
                    PinterestUserHandleCache.record(withId.id, withId.username)
                    return@withBreaker withId
                }
            }

            // Case 3: Username lookup (or fallback if unknown numeric ID)
            val pinner = fetchUserResourceByIdentifier(target)
            PinterestUserHandleCache.record(pinner.id, pinner.username)
            pinner
        }

    private suspend fun PinterestCircuitBreaker.fetchOwnAccountPinner(ownId: String): PinterestPinner {
        val savedUsername =
            credentialFlow
                .first()
                .username
                ?.trim()
                ?.takeIf(String::isNotEmpty)
                ?: lookupKnownHandleForUserId(ownId)

        if (savedUsername != null) {
            val fromUserResource =
                runCatching {
                    fetchUserResourceByUsername(savedUsername)
                }.getOrElse { error ->
                    if (
                        error is CancellationException ||
                        error is LoginExpiredException ||
                        error is PinterestAuthenticationException ||
                        error is PinterestRateLimitedException
                    ) {
                        throw error
                    }
                    null
                }
            if (fromUserResource != null && !fromUserResource.username.isNullOrBlank()) {
                val normalized = fromUserResource.copy(id = fromUserResource.id?.takeIf(String::isNotBlank) ?: ownId)
                PinterestUserHandleCache.record(ownId, normalized.username)
                maybePersistUsername(normalized.username)
                return normalized
            }
        }

        val viewer = fetchAuthenticatedViewerInternal()
        val viewerUsername = viewer.username?.trim()?.takeIf(String::isNotEmpty)
        if (viewerUsername != null && viewerUsername != savedUsername) {
            val enriched =
                runCatching { fetchUserResourceByUsername(viewerUsername) }.getOrNull()
            if (enriched != null) {
                val merged =
                    enriched.copy(
                        id = ownId,
                        username = enriched.username?.takeIf(String::isNotBlank) ?: viewerUsername,
                        fullName = enriched.resolvedDisplayName() ?: viewer.resolvedFullName() ?: viewerUsername,
                        about = enriched.about?.takeIf(String::isNotBlank) ?: viewer.about,
                        imageXlargeUrl = enriched.imageXlargeUrl?.takeIf(String::isNotBlank) ?: viewer.imageXlargeUrl,
                        imageLargeUrl = enriched.imageLargeUrl?.takeIf(String::isNotBlank) ?: viewer.imageLargeUrl,
                        imageMediumUrl = enriched.imageMediumUrl?.takeIf(String::isNotBlank) ?: viewer.imageMediumUrl,
                        imageSmallUrl = enriched.imageSmallUrl?.takeIf(String::isNotBlank) ?: viewer.imageSmallUrl,
                        profileImage = enriched.profileImage?.takeIf(String::isNotBlank) ?: viewer.profileImage,
                    )
                PinterestUserHandleCache.record(ownId, merged.username)
                maybePersistUsername(merged.username)
                return merged
            }
        }

        val fallbackPinner = viewer.toPinner(fallbackUserId = ownId).copy(id = ownId)
        PinterestUserHandleCache.record(ownId, fallbackPinner.username)
        maybePersistUsername(fallbackPinner.username)
        return fallbackPinner
    }

    private suspend fun PinterestCircuitBreaker.fetchUserResourceByUsername(username: String): PinterestPinner {
        val clean = username.trim().removePrefix("@").trim('/')
        val sourceUrl = "/$clean/"
        val dataJson =
            Json.encodeToString(
                buildJsonObject {
                    putJsonObject("options") {
                        put("username", clean)
                        put("field_set_key", "profile")
                    }
                    putJsonObject("context") {}
                },
            )
        val envelope =
            requestResource<JsonObject>(
                path = "/resource/UserResource/get/",
                sourceUrl = sourceUrl,
                pwsHandler = "www/[username].js",
                dataParam = dataJson,
            )
        val dataObj =
            envelope.resourceResponse?.data
                ?: throw PinterestRequestException("Pinterest did not return profile for $clean.")
        return JSON.decodeFromJsonElement<PinterestPinner>(dataObj).also { pinner ->
            PinterestUserHandleCache.record(pinner.id, pinner.username)
        }
    }

    private suspend fun PinterestCircuitBreaker.fetchUserResourceByIdentifier(target: String): PinterestPinner {
        val isNumeric = pinterestNumericIdRegex.matches(target)
        if (!isNumeric) {
            return fetchUserResourceByUsername(target)
        }
        val dataJson =
            Json.encodeToString(
                buildJsonObject {
                    putJsonObject("options") {
                        put("user_id", target)
                        put("field_set_key", "profile")
                    }
                    putJsonObject("context") {}
                },
            )
        val envelope =
            requestResource<JsonObject>(
                path = "/resource/UserResource/get/",
                sourceUrl = "/",
                pwsHandler = "www/index.js",
                dataParam = dataJson,
            )
        val dataObj =
            envelope.resourceResponse?.data
                ?: throw PinterestRequestException("Pinterest did not return profile for $target.")
        return JSON.decodeFromJsonElement<PinterestPinner>(dataObj)
    }

    suspend fun getUserPins(
        usernameOrId: String,
        bookmark: String? = null,
    ): PinterestFeedPage =
        withBreaker {
            val resolvedIdentifier = resolveUsernameForIdentifierInternal(usernameOrId)
            val isStillNumeric = pinterestNumericIdRegex.matches(resolvedIdentifier)
            val sourceUrl = if (isStillNumeric) "/" else "/$resolvedIdentifier/_created/"
            val dataJson =
                Json.encodeToString(
                    buildJsonObject {
                        putJsonObject("options") {
                            if (isStillNumeric) {
                                put("user_id", resolvedIdentifier)
                            } else {
                                put("username", resolvedIdentifier)
                            }
                            put(
                                "bookmarks",
                                buildJsonArray {
                                    if (!bookmark.isNullOrBlank()) add(bookmark)
                                },
                            )
                            put("field_set_key", "grid_item")
                        }
                        putJsonObject("context") {}
                    },
                )
            val envelope =
                requestResource<JsonElement>(
                    path = "/resource/UserPinsResource/get/",
                    sourceUrl = sourceUrl,
                    pwsHandler = if (isStillNumeric) "www/index.js" else "www/[username]/_created.js",
                    dataParam = dataJson,
                )
            extractFlexibleFeedPage(envelope, bookmark)
        }

    private suspend fun PinterestCircuitBreaker.resolveOwnUsernameInternal(): String {
        credentialFlow
            .first()
            .username
            ?.trim()
            ?.takeIf(String::isNotEmpty)
            ?.let { return it }
        accountKey?.id?.let { id -> lookupKnownHandleForUserId(id) }?.let { return it }
        val viewer = fetchAuthenticatedViewerInternal()
        return viewer.username?.trim()?.takeIf(String::isNotEmpty)
            ?: throw PinterestRequestException("Unable to determine Pinterest username for current account.")
    }

    private suspend fun PinterestCircuitBreaker.resolveUsernameForIdentifierInternal(usernameOrId: String): String {
        val target = usernameOrId.trim().removePrefix("@").trim('/')
        require(pinterestUsernameRegex.matches(target)) { "Invalid Pinterest user identifier: $usernameOrId" }
        if (!pinterestNumericIdRegex.matches(target)) {
            return target
        }
        if (accountKey != null && target == accountKey.id) {
            return resolveOwnUsernameInternal()
        }
        return lookupKnownHandleForUserId(target) ?: target
    }

    private suspend fun lookupKnownHandleForUserId(numericId: String): String? {
        PinterestUserHandleCache.usernameFor(numericId)?.let { return it }
        val cachedDbHandle =
            runCatching {
                val noopLoader =
                    object : UserLoader {
                        override suspend fun userByHandleAndHost(uiHandle: UiHandle): UiProfile = throw UnsupportedOperationException()

                        override suspend fun userById(id: String): UiProfile = throw UnsupportedOperationException()
                    }
                val cacheState =
                    UserHandler(
                        host = PINTEREST_HOST,
                        loader = noopLoader,
                        proxy = proxy,
                    ).userById(numericId)
                        .data
                        .firstOrNull()
                (cacheState as? CacheState.Success)
                    ?.data
                    ?.handle
                    ?.normalizedRaw
                    ?.takeIf { it.isNotBlank() && !pinterestNumericIdRegex.matches(it) }
            }.getOrNull()
        if (cachedDbHandle != null) {
            PinterestUserHandleCache.record(numericId, cachedDbHandle)
        }
        return cachedDbHandle
    }

    private fun extractFeedPage(
        envelope: PinterestResourceEnvelope<JsonArray>,
        currentBookmark: String?,
    ): PinterestFeedPage {
        val items =
            envelope.resourceResponse
                ?.data
                ?.filterIsInstance<JsonObject>()
                .orEmpty()
        val nextBookmark = extractNextBookmark(envelope, currentBookmark)
        return PinterestFeedPage(
            items = items,
            nextBookmark = nextBookmark,
        )
    }

    private fun extractFlexibleFeedPage(
        envelope: PinterestResourceEnvelope<JsonElement>,
        currentBookmark: String?,
    ): PinterestFeedPage {
        val rawData = envelope.resourceResponse?.data
        val arrayElement: JsonArray? =
            when (rawData) {
                is JsonArray -> {
                    rawData
                }

                is JsonObject -> {
                    (rawData["results"] as? JsonArray)
                        ?: (rawData["data"] as? JsonArray)
                        ?: (rawData["pins"] as? JsonArray)
                        ?: (rawData["items"] as? JsonArray)
                }

                else -> {
                    null
                }
            }
        val items = arrayElement?.filterIsInstance<JsonObject>().orEmpty()
        val nestedBookmark =
            (rawData as? JsonObject)
                ?.get("bookmark")
                ?.let { it as? JsonPrimitive }
                ?.contentOrNull
                ?.takeIf(String::isNotBlank)
        val nextBookmark =
            (extractNextBookmark(envelope, currentBookmark) ?: nestedBookmark)
                ?.takeUnless { cursor ->
                    cursor.equals(PINTEREST_END_BOOKMARK, ignoreCase = true) || cursor == currentBookmark
                }
        return PinterestFeedPage(
            items = items,
            nextBookmark = nextBookmark,
        )
    }

    private fun <T> extractNextBookmark(
        envelope: PinterestResourceEnvelope<T>,
        currentBookmark: String?,
    ): String? {
        val rawNextBookmark =
            envelope.resourceResponse
                ?.bookmark
                ?.takeIf(String::isNotBlank)
                ?: envelope.resource
                    ?.options
                    ?.bookmarks
                    ?.firstOrNull()
                    ?.takeIf(String::isNotBlank)
        return rawNextBookmark?.takeUnless { cursor ->
            cursor.equals(PINTEREST_END_BOOKMARK, ignoreCase = true) || cursor == currentBookmark
        }
    }

    private suspend inline fun <reified T : JsonElement> PinterestCircuitBreaker.requestResource(
        path: String,
        sourceUrl: String,
        pwsHandler: String,
        dataParam: String,
        method: HttpMethod = HttpMethod.Get,
    ): PinterestResourceEnvelope<T> =
        executeResourceCall(
            deserializer = serializer<PinterestResourceEnvelope<T>>(),
            path = path,
            sourceUrl = sourceUrl,
            pwsHandler = pwsHandler,
            dataParam = dataParam,
            method = method,
            allowCsrfRetry = true,
        )

    private suspend fun <T : JsonElement> PinterestCircuitBreaker.executeResourceCall(
        deserializer: DeserializationStrategy<PinterestResourceEnvelope<T>>,
        path: String,
        sourceUrl: String,
        pwsHandler: String,
        dataParam: String,
        method: HttpMethod,
        allowCsrfRetry: Boolean,
    ): PinterestResourceEnvelope<T> {
        val response =
            if (method == HttpMethod.Post) {
                client.post("https://$PINTEREST_HOST$path") {
                    attributes.put(pinterestSourceUrlAttr, sourceUrl)
                    attributes.put(pinterestPwsHandlerAttr, pwsHandler)
                    setBody(
                        FormDataContent(
                            Parameters.build {
                                append("source_url", sourceUrl)
                                append("data", dataParam)
                            },
                        ),
                    )
                }
            } else {
                client.get("https://$PINTEREST_HOST$path") {
                    attributes.put(pinterestSourceUrlAttr, sourceUrl)
                    attributes.put(pinterestPwsHandlerAttr, pwsHandler)
                    parameter("source_url", sourceUrl)
                    parameter("data", dataParam)
                }
            }

        val rotatedCredential = handleResponseCookiesAndRateLimit(response)
        val statusCode = response.status.value

        if (statusCode == HttpStatusCode.Unauthorized.value) {
            throw authExpiredException()
        }

        if (statusCode == HttpStatusCode.Forbidden.value) {
            if (allowCsrfRetry && refreshCsrfFromHomePage()) {
                return executeResourceCall(
                    deserializer = deserializer,
                    path = path,
                    sourceUrl = sourceUrl,
                    pwsHandler = pwsHandler,
                    dataParam = dataParam,
                    method = method,
                    allowCsrfRetry = false,
                )
            }
            throw authExpiredException()
        }

        if (statusCode in 300..399) {
            val location = response.headers[HttpHeaders.Location].orEmpty()
            if (location.contains("/login", ignoreCase = true)) {
                throw authExpiredException()
            }
            throw PinterestRequestException("Pinterest redirected unexpectedly ($statusCode).")
        }

        if (statusCode !in 200..299) {
            throw PinterestRequestException("Pinterest returned HTTP $statusCode.")
        }

        val rawBody = response.bodyAsText().trim()
        if (!rawBody.startsWith("{")) {
            if (rawBody.contains("/login/", ignoreCase = true)) {
                throw authExpiredException()
            }
            throw PinterestRequestException("Pinterest returned a non-JSON response.")
        }

        val envelope =
            runCatching {
                JSON.decodeFromString(deserializer, rawBody)
            }.getOrElse { cause ->
                throw PinterestRequestException("Failed to decode Pinterest resource response.", cause)
            }

        if (envelope.clientContext?.isAuthenticated == false) {
            throw authExpiredException()
        }

        val respError = envelope.resourceResponse?.error
        if (respError != null && respError != JsonNull) {
            val errMsg =
                (respError as? JsonObject)
                    ?.get("message")
                    ?.let { it as? JsonPrimitive }
                    ?.contentOrNull
                    ?: envelope.resourceResponse.message
                    ?: "Pinterest could not complete this request."
            throw PinterestRequestException(errMsg)
        }

        val newAppVersion =
            envelope.clientContext
                ?.appVersion
                ?.trim()
                ?.takeIf(String::isNotEmpty)
        if (newAppVersion != null && newAppVersion != rotatedCredential.appVersion) {
            val withVersion = rotatedCredential.copy(appVersion = newAppVersion)
            onCredentialRefreshed(rotatedCredential, withVersion)
        }

        return envelope
    }

    private suspend fun PinterestCircuitBreaker.fetchViewerFromSsrHomePage(): PinterestViewerUser? {
        val response =
            client.get("https://$PINTEREST_HOST/") {
                attributes.put(pinterestHtmlDocumentAttr, true)
            }
        val rotatedCredential = handleResponseCookiesAndRateLimit(response)
        val statusCode = response.status.value
        if (statusCode == HttpStatusCode.Unauthorized.value || statusCode == HttpStatusCode.Forbidden.value) {
            throw authExpiredException()
        }
        if (statusCode !in 200..299) {
            return null
        }
        val html = response.bodyAsText()
        val document = Ksoup.parse(html)
        val scriptJson =
            document
                .getElementById("__PWS_INITIAL_PROPS__")
                ?.data()
                ?.trim()
                ?.takeIf(String::isNotEmpty)
                ?: document
                    .getElementById("__PWS_DATA__")
                    ?.data()
                    ?.trim()
                    ?.takeIf(String::isNotEmpty)
                ?: return null

        val root = runCatching { JSON.parseToJsonElement(scriptJson) as? JsonObject }.getOrNull() ?: return null
        val propsObj = (root["props"] as? JsonObject) ?: root
        val reduxObj = propsObj["initialReduxState"] as? JsonObject
        val contextObj = (propsObj["context"] as? JsonObject) ?: (root["context"] as? JsonObject)

        val appVersion =
            (contextObj?.get("app_version") as? JsonPrimitive)?.contentOrNull
                ?: (propsObj["appVersion"] as? JsonPrimitive)?.contentOrNull
                ?: (root["appVersion"] as? JsonPrimitive)?.contentOrNull
        if (!appVersion.isNullOrBlank() && appVersion != rotatedCredential.appVersion) {
            onCredentialRefreshed(rotatedCredential, rotatedCredential.copy(appVersion = appVersion))
        }

        val reduxViewer =
            (reduxObj?.get("viewer") as? JsonObject)
                ?.let { runCatching { JSON.decodeFromJsonElement<PinterestViewerUser>(it) }.getOrNull() }
        val contextViewer =
            (contextObj?.get("user") as? JsonObject)
                ?.let { runCatching { JSON.decodeFromJsonElement<PinterestViewerUser>(it) }.getOrNull() }
        return reduxViewer?.mergedWith(contextViewer) ?: contextViewer
    }

    private suspend fun PinterestCircuitBreaker.refreshCsrfFromHomePage(): Boolean =
        csrfRefreshMutex.withLock {
            val before = credentialFlow.first()
            val response =
                client.get("https://$PINTEREST_HOST/") {
                    attributes.put(pinterestHtmlDocumentAttr, true)
                }
            if (response.status.value == HttpStatusCode.TooManyRequests.value) {
                throwRateLimited(response.headers[HttpHeaders.RetryAfter])
            }
            val setCookies = response.headers.getAll(HttpHeaders.SetCookie).orEmpty()
            val rotation = before.rotatedWithSetCookies(response.request.url, setCookies, now())
            if (rotation.authRevoked) {
                throw authExpiredException()
            }
            if (response.status.value == HttpStatusCode.Unauthorized.value) {
                throw authExpiredException()
            }
            if (rotation.changed) {
                onCredentialRefreshed(before, rotation.credential)
                return@withLock true
            }
            false
        }

    private suspend fun PinterestCircuitBreaker.handleResponseCookiesAndRateLimit(response: HttpResponse): PinterestCredential {
        val previous = response.request.attributes[pinterestRequestCredentialAttr]
        val setCookies = response.headers.getAll(HttpHeaders.SetCookie).orEmpty()
        val rotation = previous.rotatedWithSetCookies(response.request.url, setCookies, now())
        if (rotation.authRevoked) {
            throw authExpiredException()
        }
        val active =
            if (rotation.changed) {
                onCredentialRefreshed(previous, rotation.credential)
                rotation.credential
            } else {
                previous
            }
        if (response.status.value == HttpStatusCode.TooManyRequests.value) {
            throwRateLimited(response.headers[HttpHeaders.RetryAfter])
        }
        return active
    }

    private suspend fun maybePersistUsername(username: String?) {
        val clean = username?.trim()?.takeIf(String::isNotEmpty) ?: return
        val current = credentialFlow.first()
        if (current.username != clean) {
            onCredentialRefreshed(current, current.copy(username = clean))
        }
    }

    private fun authExpiredException(message: String = "Pinterest session expired."): Exception =
        if (accountKey != null) {
            LoginExpiredException(accountKey = accountKey, platformId = PINTEREST_PLATFORM_ID)
        } else {
            PinterestAuthenticationException(message)
        }
}

private fun PinterestViewerUser.hasValidViewerId(): Boolean {
    val cleanId = id?.trim() ?: return false
    return pinterestNumericIdRegex.matches(cleanId) && cleanId != "0"
}

private val shortCodePattern = Regex("[A-Za-z0-9_-]{1,32}")
private val pinPathPattern = Regex("^/pin/(?:[A-Za-z0-9_-]*--)?([1-9][0-9]{0,29})(?:/.*)?$")
private val redirectStatuses =
    setOf(
        HttpStatusCode.MovedPermanently,
        HttpStatusCode.Found,
        HttpStatusCode.SeeOther,
        HttpStatusCode.TemporaryRedirect,
        HttpStatusCode.PermanentRedirect,
    )

private val pinterestShortLinkClientConfig: HttpClientConfig<*>.() -> Unit = {
    followRedirects = false
    expectSuccess = false
    install(HttpTimeout) {
        requestTimeoutMillis = 3_000
    }
}

private val defaultPinterestShortLinkClient by lazy {
    ktorClient(protectRequestHeaders = true, config = pinterestShortLinkClientConfig)
}

internal val pinterestShortLink: PlatformShortLink =
    PlatformShortLink(PINTEREST_SHORT_LINK_HOST) { url ->
        resolvePinterestShortLink(url)
    }

internal suspend fun resolvePinterestShortLink(
    url: String,
    client: HttpClient? = null,
): String? {
    val original = runCatching { Url(url) }.getOrNull() ?: return null
    if (!original.host.equals(PINTEREST_SHORT_LINK_HOST, ignoreCase = true)) return null
    if (original.protocol != URLProtocol.HTTPS && original.protocol != URLProtocol.HTTP) return null
    if (original.port != original.protocol.defaultPort || original.user != null || original.password != null) return null
    val code = original.encodedPath.trim('/')
    if (!shortCodePattern.matches(code)) return null

    val httpClient = client ?: defaultPinterestShortLinkClient
    val response =
        try {
            httpClient.head("https://$PINTEREST_SHORT_LINK_HOST/$code")
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return null
        }
    if (response.status !in redirectStatuses) return null
    val location = response.headers[HttpHeaders.Location] ?: return null
    val target = runCatching { Url(location) }.getOrNull() ?: return null
    if (target.protocol != URLProtocol.HTTPS || (target.port != URLProtocol.HTTPS.defaultPort && target.port != 0)) return null
    if (!isPinterestWebHost(target.host) || target.user != null || target.password != null) return null

    val pinId = pinPathPattern.matchEntire(target.encodedPath)?.groupValues?.get(1)
    if (pinId != null) {
        return "https://$PINTEREST_HOST/pin/$pinId/"
    }
    val cleanSegment = target.encodedPath.trim('/')
    return if (pinterestUsernameRegex.matches(cleanSegment)) {
        "https://$PINTEREST_HOST/$cleanSegment/"
    } else {
        null
    }
}

internal fun extractPinterestPinId(rawSegment: String): String? {
    val clean = rawSegment.trim().trim('/')
    if (pinterestNumericIdRegex.matches(clean)) return clean
    val slugTail = clean.substringAfterLast("--", "")
    return slugTail.takeIf(pinterestNumericIdRegex::matches)
}

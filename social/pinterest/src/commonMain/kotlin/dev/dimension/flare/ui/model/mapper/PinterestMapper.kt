package dev.dimension.flare.ui.model.mapper

import dev.dimension.flare.common.JSON
import dev.dimension.flare.data.datasource.microblog.ActionMenu
import dev.dimension.flare.data.datasource.microblog.PostActionFamily
import dev.dimension.flare.data.datasource.microblog.SemanticPostAction
import dev.dimension.flare.data.datasource.microblog.semanticPostActionMenu
import dev.dimension.flare.data.model.ProxyRef
import dev.dimension.flare.data.network.pinterest.PinterestUserHandleCache
import dev.dimension.flare.data.network.pinterest.isPinterestWebHost
import dev.dimension.flare.data.network.pinterest.model.PinterestImageSpec
import dev.dimension.flare.data.network.pinterest.model.PinterestPin
import dev.dimension.flare.data.network.pinterest.model.PinterestPinner
import dev.dimension.flare.data.network.pinterest.model.PinterestStoryPage
import dev.dimension.flare.data.network.pinterest.model.PinterestVideoVariant
import dev.dimension.flare.data.network.pinterest.model.PinterestVideos
import dev.dimension.flare.data.network.pinterest.model.PinterestViewerUser
import dev.dimension.flare.data.platform.PINTEREST_HOST
import dev.dimension.flare.data.platform.PINTEREST_PLATFORM_ID
import dev.dimension.flare.data.platform.PINTEREST_SHORT_LINK_HOST
import dev.dimension.flare.model.AccountType
import dev.dimension.flare.model.MicroBlogKey
import dev.dimension.flare.ui.model.ClickEvent
import dev.dimension.flare.ui.model.UiCard
import dev.dimension.flare.ui.model.UiHandle
import dev.dimension.flare.ui.model.UiIcon
import dev.dimension.flare.ui.model.UiMedia
import dev.dimension.flare.ui.model.UiProfile
import dev.dimension.flare.ui.model.UiTimelineV2
import dev.dimension.flare.ui.model.UiTranslatableText
import dev.dimension.flare.ui.model.asType
import dev.dimension.flare.ui.model.bindMediaProxy
import dev.dimension.flare.ui.model.toUiImage
import dev.dimension.flare.ui.model.withProxy
import dev.dimension.flare.ui.render.UiRichText
import dev.dimension.flare.ui.render.parseHtml
import dev.dimension.flare.ui.render.toUi
import dev.dimension.flare.ui.render.toUiPlainText
import dev.dimension.flare.ui.route.DeeplinkRoute
import io.ktor.http.HttpHeaders
import io.ktor.http.URLProtocol
import io.ktor.http.Url
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentMapOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.decodeFromJsonElement
import kotlin.time.Clock
import kotlin.time.Instant

private val pinNumericIdRegex = Regex("[1-9][0-9]{0,29}")
private val previewSpecPriority = listOf("736x", "564x", "474x", "236x")
private val mp4VariantPriority =
    listOf(
        "V_720P",
        "V_EXP7",
        "V_EXP6",
        "V_EXP5",
        "V_EXP4",
        "V_EXP3",
        "V_480P",
        "V_360P",
    )
private val hlsVariantPriority =
    listOf(
        "V_HLSV4",
        "V_HLSV3_MOBILE",
        "V_HLSV3_WEB",
    )

/**
 * Public Referer header only; session cookies must never be attached to `pinimg.com` CDN requests.
 */
internal val PINTEREST_MEDIA_HEADERS =
    persistentMapOf(
        HttpHeaders.Referrer to "https://$PINTEREST_HOST/",
    )

internal fun isTrustedPinterestMediaUrl(rawUrl: String?): Boolean {
    val value = rawUrl?.trim()?.takeIf(String::isNotEmpty) ?: return false
    val parsed = runCatching { Url(value) }.getOrNull() ?: return false
    if (parsed.protocol != URLProtocol.HTTPS) return false
    if (parsed.port != URLProtocol.HTTPS.defaultPort && parsed.port != 0) return false
    if (parsed.user != null || parsed.password != null) return false
    val host = parsed.host.lowercase()
    return host == "pinimg.com" || host.endsWith(".pinimg.com")
}

internal fun JsonObject.toPinterestPostOrNull(
    accountKey: MicroBlogKey,
    syntheticCreatedAt: Instant? = null,
    fallbackCreatedAt: Instant = Clock.System.now(),
    savedRepinId: String? = null,
): UiTimelineV2.Post? {
    if (isPromotedOrNonPinJson()) return null
    val decoded = runCatching { JSON.decodeFromJsonElement<PinterestPin>(this) }.getOrNull() ?: return null
    return decoded.toUiPostOrNull(
        accountKey = accountKey,
        syntheticCreatedAt = syntheticCreatedAt,
        fallbackCreatedAt = fallbackCreatedAt,
        savedRepinId = savedRepinId,
    )
}

internal fun PinterestPin.toUiPostOrNull(
    accountKey: MicroBlogKey,
    syntheticCreatedAt: Instant? = null,
    fallbackCreatedAt: Instant = Clock.System.now(),
    savedRepinId: String? = null,
): UiTimelineV2.Post? {
    val cleanId = id?.trim()?.takeIf(pinNumericIdRegex::matches) ?: return null
    val normalizedType = type?.trim()?.lowercase()
    if (normalizedType != null && normalizedType != "pin") return null
    if (
        isPromoted == true ||
        promotedIsLeadAd == true ||
        isDownstreamPromotion == true ||
        (promoter != null && promoter != JsonNull) ||
        (sponsorship != null && sponsorship != JsonNull)
    ) {
        return null
    }

    val altDescription =
        altText?.trim()?.takeIf(String::isNotEmpty)
            ?: autoAltText?.trim()?.takeIf(String::isNotEmpty)
    val attachments = extractAttachments(altDescription)
    if (attachments.isEmpty()) return null

    pinner?.let { PinterestUserHandleCache.record(it.id, it.username) }
    nativeCreator?.let { PinterestUserHandleCache.record(it.id, it.username) }
    originPinner?.let { PinterestUserHandleCache.record(it.id, it.username) }
    board?.owner?.let { PinterestUserHandleCache.record(it.id, it.username) }

    val statusKey = MicroBlogKey(id = cleanId, host = PINTEREST_HOST)
    val accountType = AccountType.Specific(accountKey)
    val author =
        (
            nativeCreator?.takeIf { !it.username.isNullOrBlank() || !it.id.isNullOrBlank() }
                ?: originPinner?.takeIf { !it.username.isNullOrBlank() || !it.id.isNullOrBlank() }
                ?: pinner
        )?.toUiProfileOrNull(accountKey)
            ?: fallbackDomainAuthor(domain, accountKey)

    val richContent = buildPinRichText()
    val boardChannel =
        board
            ?.name
            ?.trim()
            ?.takeIf(String::isNotEmpty)
            ?.let { boardName ->
                val boardId =
                    board.id?.trim()?.takeIf(String::isNotEmpty)
                        ?: board.url?.trim()?.takeIf(String::isNotEmpty)
                        ?: boardName
                UiTimelineV2.Post.SourceChannel(
                    id = boardId,
                    name = boardName,
                )
            }

    val externalCard = buildExternalLinkCard()
    val isOwnedRepin = pinner?.id?.trim() == accountKey.id && board != null
    val effectiveSavedPinId = savedRepinId ?: cleanId.takeIf { isOwnedRepin }
    val isSaved = effectiveSavedPinId != null
    val saveCount =
        (aggregatedPinData?.aggregatedStats?.saves ?: repinCount ?: 0L)
            .coerceAtLeast(if (isSaved) 1L else 0L)
    val saveAction =
        semanticPostActionMenu(
            postKey = statusKey,
            action = if (isSaved) SemanticPostAction.Unbookmark else SemanticPostAction.Bookmark,
            actionToken = effectiveSavedPinId,
            count = saveCount,
            accountKey = accountKey,
        )

    val shareUrl = "https://$PINTEREST_HOST/pin/$cleanId/"
    val shareAction =
        ActionMenu.Item(
            icon = UiIcon.Share,
            text = ActionMenu.Item.Text.Localized(ActionMenu.Item.Text.Localized.Type.Share),
            actionFamily = PostActionFamily.Share,
            clickEvent =
                ClickEvent.Deeplink(
                    DeeplinkRoute.Status.ShareSheet(
                        statusKey = statusKey,
                        accountType = accountType,
                        shareUrl = shareUrl,
                    ),
                ),
        )

    val resolvedTimestamp =
        syntheticCreatedAt
            ?: parsePinterestCreatedAt(createdAt)
            ?: fallbackCreatedAt

    return UiTimelineV2
        .Post(
            platformId = PINTEREST_PLATFORM_ID,
            platformIcon = UiIcon.Pinterest.asType(),
            images = attachments.toImmutableList(),
            sensitive = false,
            contentWarning = null,
            user = author,
            content = UiTranslatableText(original = richContent),
            actions = persistentListOf(saveAction, shareAction),
            poll = null,
            card = externalCard,
            statusKey = statusKey,
            createdAt = resolvedTimestamp.toUi(),
            sourceChannel = boardChannel,
            visibility = UiTimelineV2.Post.Visibility.Public,
            clickEvent = ClickEvent.Deeplink(DeeplinkRoute.Status.Detail(statusKey, accountType)),
            accountType = accountType,
        ).bindMediaProxy()
}

internal fun PinterestPinner.toUiProfile(
    accountKey: MicroBlogKey,
    expectedUserId: String? = null,
): UiProfile =
    requireNotNull(toUiProfileOrNull(accountKey = accountKey, expectedUserId = expectedUserId)) {
        "Pinterest user profile is missing id and username."
    }

internal fun PinterestViewerUser.toPinner(fallbackUserId: String? = null): PinterestPinner =
    PinterestPinner(
        id = id?.takeIf(String::isNotBlank) ?: fallbackUserId,
        username = username,
        fullName = resolvedFullName(),
        firstName = firstName,
        lastName = lastName,
        about = about,
        imageXlargeUrl = imageXlargeUrl,
        imageLargeUrl = imageLargeUrl,
        imageMediumUrl = imageMediumUrl,
        imageSmallUrl = imageSmallUrl,
        profileImage = profileImage,
        followerCount = followerCount,
        followingCount = followingCount,
        pinCount = pinCount,
        isVerifiedMerchant = isVerifiedMerchant,
        verifiedIdentity = verifiedIdentity,
    )

internal fun PinterestViewerUser.toUiProfile(accountKey: MicroBlogKey): UiProfile =
    toPinner(fallbackUserId = accountKey.id).toUiProfile(
        accountKey = accountKey,
        expectedUserId = accountKey.id,
    )

/**
 * Maps a Pinterest user into [UiProfile].
 *
 * IMPORTANT: [UiProfile.key] MUST prefer the canonical numeric user ID (`cleanId`) over `username`
 * so that `UserHandler.userById(accountKey.id)` (`CacheDatabase.userDao().findByKey(accountKey)`)
 * matches the persisted `DbUser` row for the signed-in account on the Accounts screen.
 */
internal fun PinterestPinner.toUiProfileOrNull(
    accountKey: MicroBlogKey,
    expectedUserId: String? = null,
): UiProfile? {
    val cleanUsername = username?.trim()?.takeIf(String::isNotEmpty)
    val cleanId =
        id?.trim()?.takeIf(pinNumericIdRegex::matches)
            ?: expectedUserId?.trim()?.takeIf(pinNumericIdRegex::matches)
    if (cleanId != null && cleanUsername != null) {
        PinterestUserHandleCache.record(cleanId, cleanUsername)
    }

    val resolvedHandle = cleanUsername ?: cleanId ?: return null
    val profileKey = MicroBlogKey(id = cleanId ?: cleanUsername ?: resolvedHandle, host = PINTEREST_HOST)
    val displayName = resolvedDisplayName() ?: resolvedHandle
    val avatarUrl =
        listOf(imageXlargeUrl, imageLargeUrl, imageMediumUrl, profileImage, imageSmallUrl)
            .firstOrNull(::isTrustedPinterestMediaUrl)
    val isVerified =
        isVerifiedMerchant == true ||
            (verifiedIdentity is JsonObject && verifiedIdentity.isNotEmpty())
    return UiProfile(
        key = profileKey,
        platformId = PINTEREST_PLATFORM_ID,
        platformIcon = UiIcon.Pinterest.asType(),
        handle = UiHandle(raw = resolvedHandle, host = PINTEREST_HOST),
        nameInternal = displayName.toUiPlainText(),
        avatar = avatarUrl.toUiImage(customHeaders = PINTEREST_MEDIA_HEADERS),
        clickEvent =
            ClickEvent.Deeplink(
                DeeplinkRoute.Profile.User(
                    accountType = AccountType.Specific(accountKey),
                    userKey = profileKey,
                ),
            ),
        banner = null,
        description = about?.trim()?.takeIf(String::isNotEmpty)?.toUiPlainText(),
        matrices =
            UiProfile.Matrices(
                fansCount = followerCount ?: 0L,
                followsCount = followingCount ?: 0L,
                statusesCount = pinCount ?: 0L,
            ),
        mark = if (isVerified) persistentListOf(UiProfile.Mark.Verified) else persistentListOf(),
        bottomContent = null,
    ).withProxy(ProxyRef.forAccount(accountKey))
}

private fun fallbackDomainAuthor(
    domain: String?,
    accountKey: MicroBlogKey,
): UiProfile {
    val label = domain?.trim()?.takeIf(String::isNotEmpty) ?: "Pinterest"
    val key = MicroBlogKey(id = "pinterest", host = PINTEREST_HOST)
    return UiProfile(
        key = key,
        platformId = PINTEREST_PLATFORM_ID,
        platformIcon = UiIcon.Pinterest.asType(),
        handle = UiHandle(raw = label, host = PINTEREST_HOST),
        nameInternal = label.toUiPlainText(),
        avatar = null as UiMedia.Image?,
        clickEvent = ClickEvent.Noop,
        banner = null as UiMedia.Image?,
        description = null,
        matrices = UiProfile.Matrices(0L, 0L, 0L),
        mark = persistentListOf(),
        bottomContent = null,
    ).withProxy(ProxyRef.forAccount(accountKey))
}

private fun JsonObject.isPromotedOrNonPinJson(): Boolean {
    val rawType = (this["type"] as? JsonPrimitive)?.contentOrNull?.trim()?.lowercase()
    if (rawType != null && rawType != "pin") return true
    if ((this["is_promoted"] as? JsonPrimitive)?.booleanOrNull == true) return true
    if ((this["promoted_is_lead_ad"] as? JsonPrimitive)?.booleanOrNull == true) return true
    if ((this["is_downstream_promotion"] as? JsonPrimitive)?.booleanOrNull == true) return true
    if ((this["is_ad"] as? JsonPrimitive)?.booleanOrNull == true) return true
    val adUrl = (this["ad_destination_url"] as? JsonPrimitive)?.contentOrNull
    if (!adUrl.isNullOrBlank()) return true
    val promoterEl = this["promoter"]
    if (promoterEl != null && promoterEl != JsonNull) return true
    val sponsorshipEl = this["sponsorship"]
    if (sponsorshipEl != null && sponsorshipEl != JsonNull) return true
    return false
}

private fun PinterestPin.extractAttachments(altDescription: String?): List<UiMedia> {
    val carouselSlots = carouselData?.carouselSlots.orEmpty()
    if (carouselSlots.size >= 2) {
        val carouselMedia =
            carouselSlots.mapNotNull { slot ->
                val slotAlt = slot.title?.trim()?.takeIf(String::isNotEmpty) ?: altDescription
                slot.images.toImageOrGifMediaOrNull(slotAlt)
            }
        if (carouselMedia.isNotEmpty()) return carouselMedia
    }

    val storyPages = storyPinData?.pages.orEmpty()
    if (storyPages.size >= 2) {
        val storyMedia =
            storyPages.mapNotNull { page ->
                page.extractStoryPageMediaOrNull(images, altDescription)
            }
        if (storyMedia.isNotEmpty()) return storyMedia
    }

    val primaryVideo =
        videos.toVideoMediaOrNull(images, altDescription)
            ?: storyPages.firstOrNull()?.extractStoryVideoOrNull(images, altDescription)
    if (primaryVideo != null) {
        return listOf(primaryVideo)
    }

    val primaryImageOrGif =
        images.toImageOrGifMediaOrNull(
            altDescription = altDescription,
            embedSrc = embed?.src,
            embedType = embed?.type,
        ) ?: storyPages.firstOrNull()?.extractStoryPageMediaOrNull(images, altDescription)

    return listOfNotNull(primaryImageOrGif)
}

private fun PinterestStoryPage.extractStoryVideoOrNull(
    fallbackImages: Map<String, PinterestImageSpec>?,
    altDescription: String?,
): UiMedia.Video? {
    val pageImages = image?.images ?: blocks?.firstNotNullOfOrNull { it.image?.images } ?: fallbackImages
    val pageVideos = video ?: blocks?.firstNotNullOfOrNull { it.video } ?: return null
    return pageVideos.toVideoMediaOrNull(pageImages, altDescription)
}

private fun PinterestStoryPage.extractStoryPageMediaOrNull(
    fallbackImages: Map<String, PinterestImageSpec>?,
    altDescription: String?,
): UiMedia? {
    extractStoryVideoOrNull(fallbackImages, altDescription)?.let { return it }
    val pageImages = image?.images ?: blocks?.firstNotNullOfOrNull { it.image?.images } ?: return null
    return pageImages.toImageOrGifMediaOrNull(altDescription)
}

private fun PinterestVideos?.toVideoMediaOrNull(
    pinImages: Map<String, PinterestImageSpec>?,
    altDescription: String?,
): UiMedia.Video? {
    val variants = this?.videoList?.takeIf { it.isNotEmpty() } ?: return null
    val validVariants =
        variants.entries
            .filter { (_, variant) -> isTrustedPinterestMediaUrl(variant.url) }
            .associate { it.key to it.value }
    if (validVariants.isEmpty()) return null

    val mp4Candidate = selectBestMp4Variant(validVariants)
    val hlsCandidate = if (mp4Candidate == null) selectBestHlsVariant(validVariants) else null
    val chosen = mp4Candidate ?: hlsCandidate ?: return null
    val videoUrl = chosen.url?.trim() ?: return null

    val fallbackCoverSpec = pinImages.selectPreviewSpec() ?: pinImages.selectOriginalSpec()
    val thumbnail =
        fallbackCoverSpec?.url?.trim()
            ?: chosen.thumbnail?.trim()?.takeIf(::isTrustedPinterestMediaUrl)
            ?: ""

    val resolvedWidth =
        (chosen.width?.takeIf { it > 0 } ?: fallbackCoverSpec?.width?.takeIf { it > 0 } ?: 0).toFloat()
    val resolvedHeight =
        (chosen.height?.takeIf { it > 0 } ?: fallbackCoverSpec?.height?.takeIf { it > 0 } ?: 0).toFloat()

    val durationMillis =
        chosen.duration
            ?.takeIf { it.isFinite() && it > 0.0 }
            ?.let { raw ->
                // Pinterest video_list duration is reported in milliseconds on some endpoints and seconds on others.
                if (raw > 1_000.0) raw.toLong() else (raw * 1_000.0).toLong()
            }

    return UiMedia.Video(
        url = videoUrl,
        thumbnailUrl = thumbnail,
        description = altDescription,
        width = resolvedWidth,
        height = resolvedHeight,
        customHeaders = PINTEREST_MEDIA_HEADERS,
        downloadUrl = if (mp4Candidate != null) videoUrl else null,
        durationMillis = durationMillis,
    )
}

private fun selectBestMp4Variant(variants: Map<String, PinterestVideoVariant>): PinterestVideoVariant? {
    for (key in mp4VariantPriority) {
        val candidate = variants[key]
        if (candidate != null && candidate.url.isMp4Url()) {
            return candidate
        }
    }
    return variants.values
        .filter { it.url.isMp4Url() }
        .maxByOrNull { (it.width ?: 0).coerceAtLeast(0).toLong() * (it.height ?: 0).coerceAtLeast(0).toLong() }
}

private fun selectBestHlsVariant(variants: Map<String, PinterestVideoVariant>): PinterestVideoVariant? {
    for (key in hlsVariantPriority) {
        val candidate = variants[key]
        if (candidate != null && isTrustedPinterestMediaUrl(candidate.url)) {
            return candidate
        }
    }
    return variants.values.firstOrNull { variant ->
        variant.url
            ?.substringBefore('?')
            ?.endsWith(".m3u8", ignoreCase = true) == true
    }
}

private fun String?.isMp4Url(): Boolean =
    this
        ?.substringBefore('?')
        ?.endsWith(".mp4", ignoreCase = true) == true

private fun Map<String, PinterestImageSpec>?.selectOriginalSpec(): PinterestImageSpec? {
    if (this.isNullOrEmpty()) return null
    val orig = this["orig"]?.takeIf { isTrustedPinterestMediaUrl(it.url) }
    if (orig != null) return orig
    return values
        .filter { isTrustedPinterestMediaUrl(it.url) }
        .maxByOrNull { (it.width ?: 0).coerceAtLeast(0).toLong() * (it.height ?: 0).coerceAtLeast(0).toLong() }
}

private fun Map<String, PinterestImageSpec>?.selectPreviewSpec(): PinterestImageSpec? {
    if (this.isNullOrEmpty()) return null
    for (key in previewSpecPriority) {
        val spec = this[key]?.takeIf { isTrustedPinterestMediaUrl(it.url) }
        if (spec != null) return spec
    }
    return selectOriginalSpec()
}

private fun Map<String, PinterestImageSpec>?.toImageOrGifMediaOrNull(
    altDescription: String?,
    embedSrc: String? = null,
    embedType: String? = null,
): UiMedia? {
    val origSpec = selectOriginalSpec()
    val previewSpec = selectPreviewSpec()
    val fullSpec = origSpec ?: previewSpec ?: return null
    val fullUrl = fullSpec.url?.trim() ?: return null
    val previewUrl = previewSpec?.url?.trim() ?: fullUrl
    val resolvedWidth =
        (origSpec?.width?.takeIf { it > 0 } ?: previewSpec?.width?.takeIf { it > 0 } ?: 0).toFloat()
    val resolvedHeight =
        (origSpec?.height?.takeIf { it > 0 } ?: previewSpec?.height?.takeIf { it > 0 } ?: 0).toFloat()

    val isGif =
        fullUrl.substringBefore('?').endsWith(".gif", ignoreCase = true) ||
            embedType.equals("gif", ignoreCase = true)
    if (isGif) {
        val gifUrl = embedSrc?.trim()?.takeIf(::isTrustedPinterestMediaUrl) ?: fullUrl
        val staticPreview =
            this
                ?.get("474x")
                ?.url
                ?.trim()
                ?.takeIf { isTrustedPinterestMediaUrl(it) && !it.substringBefore('?').endsWith(".gif", ignoreCase = true) }
                ?: this
                    ?.get("236x")
                    ?.url
                    ?.trim()
                    ?.takeIf { isTrustedPinterestMediaUrl(it) && !it.substringBefore('?').endsWith(".gif", ignoreCase = true) }
                ?: previewUrl
        return UiMedia.Gif(
            url = gifUrl,
            previewUrl = staticPreview,
            description = altDescription,
            width = resolvedWidth,
            height = resolvedHeight,
            customHeaders = PINTEREST_MEDIA_HEADERS,
        )
    }

    return UiMedia.Image(
        url = fullUrl,
        previewUrl = previewUrl,
        description = altDescription,
        width = resolvedWidth,
        height = resolvedHeight,
        sensitive = false,
        customHeaders = PINTEREST_MEDIA_HEADERS,
    )
}

private fun PinterestPin.buildPinRichText(): UiRichText {
    val cleanTitle =
        title?.trim()?.takeIf(String::isNotEmpty)
            ?: gridTitle?.trim()?.takeIf(String::isNotEmpty)
            ?: attribution?.title?.trim()?.takeIf(String::isNotEmpty)
    val storyTextFallback =
        storyPinData
            ?.pages
            ?.flatMap { it.blocks.orEmpty() }
            ?.mapNotNull { it.text?.trim()?.takeIf(String::isNotEmpty) }
            ?.distinct()
            ?.joinToString("\n")
            ?.takeIf(String::isNotEmpty)
    val cleanDescription =
        description?.trim()?.takeIf(String::isNotEmpty)
            ?: closeupUnifiedDescription?.trim()?.takeIf(String::isNotEmpty)
            ?: storyTextFallback

    return when {
        cleanTitle != null && cleanDescription != null && !cleanTitle.equals(cleanDescription, ignoreCase = true) -> {
            val html = "<b>${escapeHtml(cleanTitle)}</b><br>${escapeHtml(cleanDescription).replace("\n", "<br>")}"
            parseHtml(html).toUi()
        }

        cleanTitle != null -> {
            cleanTitle.toUiPlainText()
        }

        cleanDescription != null -> {
            cleanDescription.toUiPlainText()
        }

        else -> {
            "".toUiPlainText()
        }
    }
}

private fun PinterestPin.buildExternalLinkCard(): UiCard? {
    val rawLink =
        link?.trim()?.takeIf(String::isNotEmpty)
            ?: attribution?.url?.trim()?.takeIf(String::isNotEmpty)
            ?: return null
    val parsed = runCatching { Url(rawLink) }.getOrNull() ?: return null
    if (parsed.protocol != URLProtocol.HTTPS && parsed.protocol != URLProtocol.HTTP) return null
    if (parsed.user != null || parsed.password != null) return null
    if (isPinterestWebHost(parsed.host) || parsed.host.equals(PINTEREST_SHORT_LINK_HOST, ignoreCase = true)) {
        return null
    }
    val meta = richMetadata ?: richSummary
    val cardTitle =
        meta?.title?.trim()?.takeIf(String::isNotEmpty)
            ?: attribution?.title?.trim()?.takeIf(String::isNotEmpty)
            ?: domain?.trim()?.takeIf(String::isNotEmpty)
            ?: parsed.host
    val cardSubtitle =
        (meta?.siteName ?: meta?.displayName ?: attribution?.providerName ?: domain)
            ?.trim()
            ?.takeIf { it.isNotEmpty() && !it.equals(cardTitle, ignoreCase = true) }
    return UiCard(
        title = cardTitle,
        description = cardSubtitle,
        media = null,
        url = rawLink,
    )
}

private fun escapeHtml(text: String): String =
    buildString(text.length) {
        for (ch in text) {
            when (ch) {
                '&' -> append("&amp;")
                '<' -> append("&lt;")
                '>' -> append("&gt;")
                '"' -> append("&quot;")
                '\'' -> append("&#39;")
                else -> append(ch)
            }
        }
    }

private val rfc2822Regex =
    Regex("""(?i)(?:[a-z]{3},\s*)?(\d{1,2})\s+([a-z]{3})\s+(\d{4})\s+(\d{2}):(\d{2}):(\d{2})\s*([+-]\d{4}|gmt|utc)?""")

internal fun parsePinterestCreatedAt(raw: String?): Instant? {
    val value = raw?.trim()?.takeIf(String::isNotEmpty) ?: return null
    runCatching { Instant.parse(value) }.getOrNull()?.let { return it }
    val match = rfc2822Regex.find(value) ?: return null
    val day = match.groupValues[1].toIntOrNull() ?: return null
    val month =
        when (match.groupValues[2].lowercase()) {
            "jan" -> 1
            "feb" -> 2
            "mar" -> 3
            "apr" -> 4
            "may" -> 5
            "jun" -> 6
            "jul" -> 7
            "aug" -> 8
            "sep" -> 9
            "oct" -> 10
            "nov" -> 11
            "dec" -> 12
            else -> null
        } ?: return null
    val year = match.groupValues[3].toIntOrNull() ?: return null
    val hour = match.groupValues[4].toIntOrNull() ?: return null
    val minute = match.groupValues[5].toIntOrNull() ?: return null
    val second = match.groupValues[6].toIntOrNull() ?: return null
    if (day !in 1..31 || hour !in 0..23 || minute !in 0..59 || second !in 0..59) return null

    val tzRaw = match.groupValues[7]
    val offsetSeconds =
        if (tzRaw.startsWith('+') || tzRaw.startsWith('-')) {
            val sign = if (tzRaw[0] == '-') -1 else 1
            val tzHours = tzRaw.substring(1, 3).toIntOrNull() ?: 0
            val tzMinutes = tzRaw.substring(3, 5).toIntOrNull() ?: 0
            sign * (tzHours * 3_600 + tzMinutes * 60)
        } else {
            0
        }

    val adjustedYear = year - if (month <= 2) 1 else 0
    val era = adjustedYear / 400
    val yearOfEra = adjustedYear - era * 400
    val monthPrime = month + if (month > 2) -3 else 9
    val dayOfYear = (153 * monthPrime + 2) / 5 + day - 1
    val dayOfEra = yearOfEra * 365 + yearOfEra / 4 - yearOfEra / 100 + dayOfYear
    val days = era * 146_097L + dayOfEra - 719_468L
    val epochSeconds = days * 86_400L + hour * 3_600L + minute * 60L + second - offsetSeconds
    return Instant.fromEpochSeconds(epochSeconds)
}

package dev.dimension.flare.data.datasource.pinterest

import androidx.paging.Pager
import androidx.paging.PagingSource
import androidx.paging.PagingState
import dev.dimension.flare.data.datasource.microblog.AuthenticatedMicroblogDataSource
import dev.dimension.flare.data.datasource.microblog.DatabaseUpdater
import dev.dimension.flare.data.datasource.microblog.PostDetailTab
import dev.dimension.flare.data.datasource.microblog.PostDetailTabs
import dev.dimension.flare.data.datasource.microblog.PostEvent
import dev.dimension.flare.data.datasource.microblog.ProfileTab
import dev.dimension.flare.data.datasource.microblog.SearchOperation
import dev.dimension.flare.data.datasource.microblog.SemanticPostAction
import dev.dimension.flare.data.datasource.microblog.datasource.PinnableTimelineTabDataSource
import dev.dimension.flare.data.datasource.microblog.datasource.PinnableTimelineTabSection
import dev.dimension.flare.data.datasource.microblog.datasource.PostDataSource
import dev.dimension.flare.data.datasource.microblog.datasource.TimelineTabConfigurationDataSource
import dev.dimension.flare.data.datasource.microblog.datasource.UserDataSource
import dev.dimension.flare.data.datasource.microblog.handler.PostEventHandler
import dev.dimension.flare.data.datasource.microblog.handler.PostHandler
import dev.dimension.flare.data.datasource.microblog.handler.UserHandler
import dev.dimension.flare.data.datasource.microblog.loader.PostLoader
import dev.dimension.flare.data.datasource.microblog.loader.UserLoader
import dev.dimension.flare.data.datasource.microblog.paging.CacheableRemoteLoader
import dev.dimension.flare.data.datasource.microblog.paging.PagingRequest
import dev.dimension.flare.data.datasource.microblog.paging.PagingResult
import dev.dimension.flare.data.datasource.microblog.paging.RemoteLoader
import dev.dimension.flare.data.datasource.microblog.paging.notSupported
import dev.dimension.flare.data.datasource.microblog.pagingConfig
import dev.dimension.flare.data.datasource.microblog.semanticPostActionMenu
import dev.dimension.flare.data.model.IconType
import dev.dimension.flare.data.model.ProxyRef
import dev.dimension.flare.data.model.tab.ShortcutSpec
import dev.dimension.flare.data.model.tab.TimelineCandidate
import dev.dimension.flare.data.model.tab.TimelineSpec
import dev.dimension.flare.data.network.pinterest.PINTEREST_END_BOOKMARK
import dev.dimension.flare.data.network.pinterest.PinterestService
import dev.dimension.flare.data.network.pinterest.model.PinterestFeedPage
import dev.dimension.flare.data.platform.PinterestBoardTimelineData
import dev.dimension.flare.data.platform.PinterestPlatformSpec
import dev.dimension.flare.model.AccountType
import dev.dimension.flare.model.MicroBlogKey
import dev.dimension.flare.ui.model.UiHandle
import dev.dimension.flare.ui.model.UiHashtag
import dev.dimension.flare.ui.model.UiIcon
import dev.dimension.flare.ui.model.UiProfile
import dev.dimension.flare.ui.model.UiStrings
import dev.dimension.flare.ui.model.UiText
import dev.dimension.flare.ui.model.UiTimelineV2
import dev.dimension.flare.ui.model.asText
import dev.dimension.flare.ui.model.asType
import dev.dimension.flare.ui.model.mapper.isTrustedPinterestMediaUrl
import dev.dimension.flare.ui.model.mapper.toPinterestPostOrNull
import dev.dimension.flare.ui.model.mapper.toUiPostOrNull
import dev.dimension.flare.ui.model.mapper.toUiProfile
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds

internal class PinterestDataSource(
    override val accountKey: MicroBlogKey,
    private val service: PinterestService,
) : AuthenticatedMicroblogDataSource,
    UserDataSource,
    PostDataSource,
    UserLoader,
    PostLoader,
    PostEventHandler.Handler,
    TimelineTabConfigurationDataSource,
    PinnableTimelineTabDataSource {
    private val accountType = AccountType.Specific(accountKey)

    override val userHandler by lazy {
        UserHandler(
            host = accountKey.host,
            loader = this,
            proxy = ProxyRef.forAccount(accountKey),
        )
    }
    override val postHandler by lazy { PostHandler(accountType, this) }
    override val postEventHandler by lazy { PostEventHandler(accountType, this) }

    private val homeTab =
        PinterestPlatformSpec.homeFeedTimelineSpec.galleryCandidate(
            data = TimelineSpec.AccountBasedData(accountKey),
            icon = UiIcon.Pinterest.asType(),
            title = UiText.Raw("Pinterest"),
        )

    private val followingTab =
        PinterestPlatformSpec.followingTimelineSpec.galleryCandidate(
            data = TimelineSpec.AccountBasedData(accountKey),
            icon = UiIcon.Follow.asType(),
            title = UiStrings.Following.asText(),
        )

    override val defaultTabs: ImmutableList<TimelineCandidate<*>> = persistentListOf(homeTab)

    override val builtInTimelineTabs: ImmutableList<TimelineCandidate<*>> =
        persistentListOf(
            homeTab,
            followingTab,
        )

    override val shortcuts: ImmutableList<ShortcutSpec> =
        persistentListOf(
            ShortcutSpec(
                title = UiStrings.Home,
                icon = UiIcon.Home,
                target = ShortcutSpec.Target.Timeline(homeTab),
            ),
            ShortcutSpec(
                title = UiStrings.Following,
                icon = UiIcon.Follow,
                target = ShortcutSpec.Target.Timeline(followingTab),
            ),
        )

    override val pinnableTimelineTabs: List<PinnableTimelineTabSection> by lazy {
        listOf(
            PinnableTimelineTabSection(
                title = UiText.Raw("Boards"),
                data =
                    Pager(config = pagingConfig) {
                        PinterestBoardsPagingSource(
                            service = service,
                            accountKey = accountKey,
                        )
                    }.flow,
            ),
        )
    }

    override fun homeTimeline(): RemoteLoader<UiTimelineV2> =
        PinterestHomeFeedRemoteMediator(
            accountKey = accountKey,
            service = service,
        )

    fun followingTimeline(): RemoteLoader<UiTimelineV2> =
        PinterestFeedTimelineLoader(
            pagingKey = "pinterest_following_$accountKey",
            accountKey = accountKey,
            service = service,
            useSyntheticMonotonicTimestamps = false,
            fetch = service::getFollowingFeed,
        )

    fun boardTimeline(
        boardId: String,
        boardUrl: String? = null,
    ): RemoteLoader<UiTimelineV2> =
        PinterestFeedTimelineLoader(
            pagingKey = "pinterest_board_${boardId}_$accountKey",
            accountKey = accountKey,
            service = service,
            useSyntheticMonotonicTimestamps = false,
            fetch = { bookmark ->
                service.getBoardFeed(
                    boardId = boardId,
                    boardUrl = boardUrl,
                    bookmark = bookmark,
                )
            },
        )

    fun relatedPinsTimeline(statusKey: MicroBlogKey): RemoteLoader<UiTimelineV2> =
        PinterestFeedTimelineLoader(
            pagingKey = "pinterest_related_${statusKey}_$accountKey",
            accountKey = accountKey,
            service = service,
            useSyntheticMonotonicTimestamps = true,
            fetch = { bookmark ->
                service.getRelatedPins(
                    pinId = statusKey.id,
                    bookmark = bookmark,
                )
            },
        )

    override fun userTimeline(
        userKey: MicroBlogKey,
        mediaOnly: Boolean,
    ): RemoteLoader<UiTimelineV2> =
        PinterestFeedTimelineLoader(
            pagingKey = "pinterest_user_pins_${userKey}_${accountKey}_$mediaOnly",
            accountKey = accountKey,
            service = service,
            mediaOnly = mediaOnly,
            useSyntheticMonotonicTimestamps = false,
            fetch = { bookmark ->
                service.getUserPins(
                    usernameOrId = userKey.id,
                    bookmark = bookmark,
                )
            },
        )

    override fun context(statusKey: MicroBlogKey): RemoteLoader<UiTimelineV2> =
        PinterestPinContextLoader(
            accountKey = accountKey,
            statusKey = statusKey,
            service = service,
            relatedLoader = relatedPinsTimeline(statusKey) as CacheableRemoteLoader<UiTimelineV2>,
        )

    override suspend fun postDetailTabs(statusKey: MicroBlogKey): PostDetailTabs =
        PostDetailTabs(
            tabs =
                listOf(
                    PostDetailTab(
                        id = "related",
                        title = UiStrings.Discover.asText(),
                        loader = { relatedPinsTimeline(statusKey) },
                    ),
                ),
        )

    override suspend fun userByHandleAndHost(uiHandle: UiHandle): UiProfile =
        service.getUserProfile(uiHandle.normalizedRaw).toUiProfile(accountKey = accountKey)

    override suspend fun userById(id: String): UiProfile =
        service.getUserProfile(id).toUiProfile(
            accountKey = accountKey,
            expectedUserId = id.takeIf { it == accountKey.id },
        )

    override suspend fun status(statusKey: MicroBlogKey): UiTimelineV2 =
        requireNotNull(
            service
                .getPinDetail(statusKey.id)
                .toUiPostOrNull(
                    accountKey = accountKey,
                    savedRepinId = service.savedRepinIdFor(statusKey.id),
                ),
        ) {
            "Pinterest did not return pin ${statusKey.id}"
        }

    override suspend fun profileTabs(userKey: MicroBlogKey): ImmutableList<ProfileTab> {
        val boards =
            runCatching {
                service.getUserBoards(usernameOrId = userKey.id).boards
            }.getOrElse { error ->
                if (error is CancellationException) throw error
                emptyList()
            }
        return buildList {
            add(
                ProfileTab(
                    name = UiStrings.Posts,
                    displayType = ProfileTab.DisplayType.Gallery,
                    showAllImagesInGallery = false,
                    loader = userTimeline(userKey, mediaOnly = false),
                ),
            )
            boards.forEach { board ->
                val boardId = board.id?.trim()?.takeIf(String::isNotEmpty) ?: return@forEach
                val boardName = board.name?.trim()?.takeIf(String::isNotEmpty) ?: return@forEach
                add(
                    ProfileTab(
                        id = "pinterest_board_$boardId",
                        name = UiText.Raw(boardName),
                        displayType = ProfileTab.DisplayType.Gallery,
                        showAllImagesInGallery = false,
                        loader = boardTimeline(boardId = boardId, boardUrl = board.url),
                    ),
                )
            }
        }.toImmutableList()
    }

    override val searchOperations: Set<SearchOperation> = setOf(SearchOperation.Posts)

    override fun searchStatus(query: String): RemoteLoader<UiTimelineV2> =
        PinterestFeedTimelineLoader(
            pagingKey = "pinterest_search_${query.trim()}_$accountKey",
            accountKey = accountKey,
            service = service,
            useSyntheticMonotonicTimestamps = true,
            fetch = { bookmark ->
                service.searchPins(
                    query = query,
                    bookmark = bookmark,
                )
            },
        )

    override fun searchUser(query: String): RemoteLoader<UiProfile> = notSupported()

    override fun discoverUsers(): RemoteLoader<UiProfile> = notSupported()

    override fun discoverStatuses(): RemoteLoader<UiTimelineV2> = notSupported()

    override fun discoverHashtags(): RemoteLoader<UiHashtag> = notSupported()

    override fun following(userKey: MicroBlogKey): RemoteLoader<UiProfile> = notSupported()

    override fun fans(userKey: MicroBlogKey): RemoteLoader<UiProfile> = notSupported()

    override suspend fun deleteStatus(statusKey: MicroBlogKey) {
        service.deleteSavedPin(originalPinId = statusKey.id)
    }

    override suspend fun handle(
        event: PostEvent,
        updater: DatabaseUpdater,
    ) {
        when (event) {
            is PostEvent.Semantic -> {
                when (event.action) {
                    SemanticPostAction.Bookmark -> {
                        val explicitBoardId =
                            event.actionToken
                                ?.takeIf { it.startsWith("board:") }
                                ?.removePrefix("board:")
                                ?.trim()
                                ?.takeIf(String::isNotEmpty)
                        val result =
                            service.savePinToBoard(
                                pinId = event.postKey.id,
                                boardId = explicitBoardId,
                            )
                        updater.updateActionMenu(
                            postKey = event.postKey,
                            newActionMenu =
                                semanticPostActionMenu(
                                    postKey = event.postKey,
                                    action = SemanticPostAction.Unbookmark,
                                    actionToken = result.createdPinId ?: event.postKey.id,
                                    count = (event.count + 1L).coerceAtLeast(1L),
                                    accountKey = accountKey,
                                ),
                        )
                    }

                    SemanticPostAction.Unbookmark -> {
                        val repinId =
                            event.actionToken
                                ?.takeUnless { it.startsWith("board:") }
                                ?.trim()
                                ?.takeIf(String::isNotEmpty)
                        service.deleteSavedPin(
                            originalPinId = event.postKey.id,
                            repinId = repinId,
                        )
                        updater.updateActionMenu(
                            postKey = event.postKey,
                            newActionMenu =
                                semanticPostActionMenu(
                                    postKey = event.postKey,
                                    action = SemanticPostAction.Bookmark,
                                    actionToken = null,
                                    count = (event.count - 1L).coerceAtLeast(0L),
                                    accountKey = accountKey,
                                ),
                        )
                    }

                    else -> {
                        throw UnsupportedOperationException("Unsupported Pinterest semantic action: ${event.action}")
                    }
                }
            }

            is PostEvent.PluginAction -> {
                if (event.action == "save_to_board") {
                    val boardId = event.parameters["board_id"]?.trim()?.takeIf(String::isNotEmpty)
                    service.savePinToBoard(
                        pinId = event.postKey.id,
                        boardId = boardId,
                    )
                } else {
                    throw UnsupportedOperationException("Unsupported Pinterest action: ${event.action}")
                }
            }

            else -> {
                throw UnsupportedOperationException("Unsupported Pinterest event: ${event::class.simpleName}")
            }
        }
    }
}

internal class PinterestFeedTimelineLoader(
    override val pagingKey: String,
    private val accountKey: MicroBlogKey,
    private val service: PinterestService,
    private val mediaOnly: Boolean = false,
    private val useSyntheticMonotonicTimestamps: Boolean = false,
    override val canJoinTimeline: Boolean = false,
    private val fetch: suspend (String?) -> PinterestFeedPage,
) : CacheableRemoteLoader<UiTimelineV2> {
    override suspend fun load(
        pageSize: Int,
        request: PagingRequest,
    ): PagingResult<UiTimelineV2> {
        if (request is PagingRequest.Prepend) return PagingResult(endOfPaginationReached = true)
        val history =
            (request as? PagingRequest.Append)
                ?.let { PinterestHomeFeedRemoteMediator.decodeCursorHistory(it.nextKey) }
                .orEmpty()
        val page = fetch(history.lastOrNull())
        val anchor = Clock.System.now()
        val seenInBatch = HashSet<MicroBlogKey>(page.items.size)
        val items = ArrayList<UiTimelineV2.Post>(page.items.size)
        var acceptedIdx = 0
        for (raw in page.items) {
            val rawId = (raw["id"] as? JsonPrimitive)?.contentOrNull?.trim()
            val timestamp = anchor - acceptedIdx.seconds
            val mapped =
                runCatching {
                    raw.toPinterestPostOrNull(
                        accountKey = accountKey,
                        syntheticCreatedAt = timestamp.takeIf { useSyntheticMonotonicTimestamps },
                        fallbackCreatedAt = timestamp,
                        savedRepinId = rawId?.let(service::savedRepinIdFor),
                    )
                }.getOrNull() ?: continue
            if (mediaOnly && mapped.images.isEmpty()) continue
            if (!seenInBatch.add(mapped.statusKey)) continue
            items += mapped
            acceptedIdx++
        }
        val nextBookmark =
            page.nextBookmark?.takeIf { candidate ->
                candidate.isNotBlank() &&
                    !candidate.equals(PINTEREST_END_BOOKMARK, ignoreCase = true) &&
                    candidate !in history
            }
        val nextKey = nextBookmark?.let { PinterestHomeFeedRemoteMediator.encodeCursorHistory(history, it) }
        return PagingResult(
            data = items,
            nextKey = nextKey,
            endOfPaginationReached = nextKey == null,
        )
    }
}

internal class PinterestBoardsPagingSource(
    private val service: PinterestService,
    private val accountKey: MicroBlogKey,
) : PagingSource<String, TimelineCandidate<*>>() {
    override fun getRefreshKey(state: PagingState<String, TimelineCandidate<*>>): String? = null

    override suspend fun load(params: LoadParams<String>): LoadResult<String, TimelineCandidate<*>> =
        try {
            val history = PinterestHomeFeedRemoteMediator.decodeCursorHistory(params.key)
            val page = service.getUserBoards(bookmark = history.lastOrNull())
            val candidates =
                page.boards.mapNotNull { board ->
                    val boardId = board.id?.trim()?.takeIf(String::isNotEmpty) ?: return@mapNotNull null
                    val boardName = board.name?.trim()?.takeIf(String::isNotEmpty) ?: return@mapNotNull null
                    val coverIcon =
                        board
                            .bestCoverUrl()
                            ?.takeIf(::isTrustedPinterestMediaUrl)
                            ?.let { IconType.Url(it) }
                            ?: UiIcon.Pin.asType()
                    PinterestPlatformSpec.boardTimelineSpec.galleryCandidate(
                        data =
                            PinterestBoardTimelineData(
                                accountKey = accountKey,
                                boardId = boardId,
                                boardName = boardName,
                                boardUrl = board.url,
                            ),
                        title = UiText.Raw(boardName),
                        icon = coverIcon,
                    )
                }
            val nextBookmark =
                page.nextBookmark?.takeIf { candidate ->
                    candidate.isNotBlank() &&
                        !candidate.equals(PINTEREST_END_BOOKMARK, ignoreCase = true) &&
                        candidate !in history
                }
            val nextKey = nextBookmark?.let { PinterestHomeFeedRemoteMediator.encodeCursorHistory(history, it) }
            LoadResult.Page(
                data = candidates,
                prevKey = null,
                nextKey = nextKey,
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            LoadResult.Error(error)
        }
}

private class PinterestPinContextLoader(
    private val accountKey: MicroBlogKey,
    private val statusKey: MicroBlogKey,
    private val service: PinterestService,
    private val relatedLoader: CacheableRemoteLoader<UiTimelineV2>,
) : CacheableRemoteLoader<UiTimelineV2> {
    override val pagingKey: String = "pinterest_context_${statusKey}_$accountKey"
    override val collapseReplyChains: Boolean = false

    override suspend fun load(
        pageSize: Int,
        request: PagingRequest,
    ): PagingResult<UiTimelineV2> =
        when (request) {
            PagingRequest.Refresh -> {
                val post =
                    requireNotNull(
                        service
                            .getPinDetail(statusKey.id)
                            .toUiPostOrNull(
                                accountKey = accountKey,
                                savedRepinId = service.savedRepinIdFor(statusKey.id),
                            ),
                    ) {
                        "Pinterest did not return pin ${statusKey.id}"
                    }
                PagingResult(
                    data = listOf(post),
                    nextKey = FIRST_RELATED_PAGE,
                )
            }

            is PagingRequest.Append -> {
                val subRequest =
                    if (request.nextKey == FIRST_RELATED_PAGE) {
                        PagingRequest.Refresh
                    } else {
                        request
                    }
                relatedLoader.load(pageSize, subRequest)
            }

            is PagingRequest.Prepend -> {
                PagingResult(endOfPaginationReached = true)
            }
        }

    private companion object {
        const val FIRST_RELATED_PAGE = "related_first_page"
    }
}

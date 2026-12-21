package dev.dimension.flare.data.datasource.pinterest

import dev.dimension.flare.data.datasource.microblog.paging.ItemAccessObserver
import dev.dimension.flare.data.datasource.microblog.paging.PagingRequest
import dev.dimension.flare.data.datasource.microblog.paging.PagingResult
import dev.dimension.flare.data.datasource.microblog.paging.RecommendationRefreshSource
import dev.dimension.flare.data.network.pinterest.PINTEREST_END_BOOKMARK
import dev.dimension.flare.data.network.pinterest.PinterestService
import dev.dimension.flare.model.MicroBlogKey
import dev.dimension.flare.ui.model.UiTimelineV2
import dev.dimension.flare.ui.model.contentPostOrNull
import dev.dimension.flare.ui.model.mapper.toPinterestPostOrNull
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

internal class PinterestHomeFeedRemoteMediator(
    private val accountKey: MicroBlogKey,
    private val service: PinterestService,
    private val clockNow: () -> Instant = { Clock.System.now() },
) : RecommendationRefreshSource,
    ItemAccessObserver {
    override val pagingKey: String = "pinterest_home_$accountKey"
    override val canJoinTimeline: Boolean = false
    override val refreshGapOncePerSession: Boolean = true

    private val recentSeenPinIds = MutableStateFlow<List<String>>(emptyList())

    override fun onItemAccessed(item: UiTimelineV2) {
        val pinId =
            item
                .contentPostOrNull()
                ?.statusKey
                ?.id
                ?.takeIf(String::isNotBlank) ?: return
        recordSeenPinIds(listOf(pinId))
    }

    override suspend fun load(
        pageSize: Int,
        request: PagingRequest,
    ): PagingResult<UiTimelineV2> {
        if (request is PagingRequest.Prepend) {
            return PagingResult(endOfPaginationReached = true)
        }

        val history =
            when (request) {
                PagingRequest.Refresh -> emptyList()
                is PagingRequest.Append -> decodeCursorHistory(request.nextKey)
                is PagingRequest.Prepend -> emptyList()
            }

        val cursor = history.lastOrNull()
        val page = service.getHomeFeed(bookmark = cursor)
        val batchAnchor = clockNow()
        val posts = mapBatchWithMonotonicTimestamps(page.items, batchAnchor)
        recordSeenPinIds(posts.map { it.statusKey.id })

        val nextBookmark =
            page.nextBookmark?.takeIf { candidate ->
                candidate.isNotBlank() &&
                    !candidate.equals(PINTEREST_END_BOOKMARK, ignoreCase = true) &&
                    candidate !in history
            }
        val nextKey =
            nextBookmark?.let { validNext ->
                encodeCursorHistory(history, validNext)
            }

        return PagingResult(
            data = posts,
            nextKey = nextKey,
            endOfPaginationReached = nextKey == null,
        )
    }

    override suspend fun loadRecommendations(
        pageSize: Int,
        cursor: String?,
        seenPostIds: List<String>,
    ): PagingResult<UiTimelineV2> {
        val history = decodeCursorHistory(cursor)
        val currentBookmark = history.lastOrNull() ?: cursor?.takeUnless { it.startsWith("[") }
        val page = service.getHomeFeed(bookmark = currentBookmark)
        val excludedIds = (recentSeenPinIds.value + seenPostIds).toHashSet()
        val batchAnchor = clockNow()
        val unseenPosts =
            mapBatchWithMonotonicTimestamps(
                rawItems = page.items,
                batchAnchor = batchAnchor,
                excludedIds = excludedIds,
            )

        val effectiveHistory =
            if (history.isNotEmpty()) {
                history
            } else {
                listOfNotNull(currentBookmark)
            }
        val nextBookmark =
            page.nextBookmark?.takeIf { candidate ->
                candidate.isNotBlank() &&
                    !candidate.equals(PINTEREST_END_BOOKMARK, ignoreCase = true) &&
                    candidate !in effectiveHistory
            }
        val nextKey = nextBookmark?.let { encodeCursorHistory(effectiveHistory, it) }

        return PagingResult(
            data = unseenPosts,
            nextKey = nextKey,
            endOfPaginationReached = nextKey == null,
        )
    }

    private fun mapBatchWithMonotonicTimestamps(
        rawItems: List<JsonObject>,
        batchAnchor: Instant,
        excludedIds: Set<String> = emptySet(),
    ): List<UiTimelineV2.Post> {
        if (rawItems.isEmpty()) return emptyList()
        val seenInBatch = HashSet<String>(rawItems.size)
        val result = ArrayList<UiTimelineV2.Post>(rawItems.size)
        var acceptedIndex = 0
        for (raw in rawItems) {
            val rawId = (raw["id"] as? JsonPrimitive)?.contentOrNull?.trim()
            val syntheticTimestamp = batchAnchor - acceptedIndex.seconds
            val mapped =
                runCatching {
                    raw.toPinterestPostOrNull(
                        accountKey = accountKey,
                        syntheticCreatedAt = syntheticTimestamp,
                        fallbackCreatedAt = syntheticTimestamp,
                        savedRepinId = rawId?.let(service::savedRepinIdFor),
                    )
                }.getOrNull() ?: continue
            val pinId = mapped.statusKey.id
            if (pinId in excludedIds || !seenInBatch.add(pinId)) continue
            result += mapped
            acceptedIndex++
        }
        return result
    }

    private fun recordSeenPinIds(ids: List<String>) {
        if (ids.isEmpty()) return
        recentSeenPinIds.update { previous ->
            val updated = previous.toMutableList()
            for (id in ids) {
                if (id.isBlank()) continue
                updated.remove(id)
                updated.add(id)
            }
            updated.takeLast(MAX_TRACKED_SEEN_PINS)
        }
    }

    internal companion object {
        private const val MAX_CURSOR_HISTORY = 8
        private const val MAX_TRACKED_SEEN_PINS = 200

        internal fun decodeCursorHistory(encoded: String?): List<String> {
            if (encoded.isNullOrBlank()) return emptyList()
            return if (encoded.startsWith("[")) {
                runCatching { Json.decodeFromString<List<String>>(encoded) }
                    .getOrDefault(emptyList())
                    .filter(String::isNotBlank)
            } else {
                listOf(encoded)
            }
        }

        internal fun encodeCursorHistory(
            history: List<String>,
            nextBookmark: String,
        ): String = Json.encodeToString(history.takeLast(MAX_CURSOR_HISTORY - 1) + nextBookmark)
    }
}

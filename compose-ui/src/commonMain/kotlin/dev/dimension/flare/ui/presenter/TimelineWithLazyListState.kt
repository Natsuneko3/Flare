package dev.dimension.flare.ui.presenter

import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridItemInfo
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.platform.LocalDensity
import dev.dimension.flare.common.PagingState
import dev.dimension.flare.common.onSuccess
import dev.dimension.flare.data.model.tab.UiTimelineTabItem
import dev.dimension.flare.ui.model.UiTimelineV2
import dev.dimension.flare.ui.model.asTimelinePostItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.withContext
import moe.tlaster.precompose.molecule.producePresenter
import kotlin.math.roundToInt
import kotlin.time.TimeSource

@Immutable
public interface TimelineWithLazyListState : TimelineItemPresenter.State {
    public val displayedListState: PagingState<UiTimelineV2> get() = listState
    public val showNewToots: Boolean
    public val lazyListState: LazyStaggeredGridState
    public val newPostsCount: Int

    public fun onNewTootsShown()

    public fun commitRefreshAtTop() {
        onNewTootsShown()
        reading?.positionChanged(0, 0.0, itemKey = null)
    }

    public fun loadGap(message: UiTimelineV2.Gap) {
        message.onActivate?.invoke {}
    }
}

/**
 * UI-side composable that exposes the timeline paging state plus scroll-bound indicator state
 * (new-toots banner, scroll-to-top etc.) bound to the supplied [lazyStaggeredGridState].
 *
 * The paging/refresh portion runs inside a molecule presenter scoped to a `ViewModel`
 * (so it survives configuration changes), while the lazyListState-dependent effects run in
 * plain Composition. This avoids capturing a stale `LazyStaggeredGridState` across Activity
 * recreation — every fresh Composition rebinds its own [lazyStaggeredGridState] to the effects.
 */
@Composable
public fun rememberTimelineItemPresenterWithLazyListState(
    item: UiTimelineTabItem,
    isHomeTimeline: Boolean = false,
    lazyStaggeredGridState: LazyStaggeredGridState = rememberLazyStaggeredGridState(),
    leadingItemCount: Int = 0,
    isCurrentlyVisible: Boolean = true,
    holdCurrentItems: Boolean = false,
    trackNewPosts: Boolean = true,
): TimelineWithLazyListState {
    // The mixed source key sorts and serializes all enabled child sources.
    val sourceKey = remember(item) { item.id to item.contentSourceKey }
    val baseState by producePresenter("timeline_${item.id}_${sourceKey.second}_$isHomeTimeline") {
        remember(sourceKey, isHomeTimeline) { TimelineItemPresenter(item, isHomeTimeline) }.invoke()
    }
    return key(item.id, sourceKey.second, isHomeTimeline, baseState.refreshOwner) {
        rememberTimelineWithLazyListState(
            baseState,
            lazyStaggeredGridState,
            leadingItemCount,
            LocalDensity.current.density,
            isCurrentlyVisible,
            sourceKey,
            holdCurrentItems,
            trackNewPosts,
        )
    }
}

@Composable
internal fun rememberTimelineWithLazyListState(
    baseState: TimelineItemPresenter.State,
    lazyListState: LazyStaggeredGridState,
    leadingItemCount: Int = 0,
    density: Float = 1f,
    isCurrentlyVisible: Boolean = true,
    recommendationScopeKey: Any? = null,
    holdCurrentItems: Boolean = false,
    trackNewPosts: Boolean = true,
): TimelineWithLazyListState {
    // Keep the grid, reading tracker and recommendation exposure on the same immutable
    // Paging snapshot. The caller still observes live load states through listState.
    var retained by remember { mutableStateOf<PagingState.Success<UiTimelineV2>?>(null) }
    val incoming = baseState.listState
    // The mediator waits for bookmark restoration. Let its local prefix keep growing
    // until the requested item can be measured, even during a manual refresh.
    // Once captured, defer any replacement pager's own bookmark until the reveal.
    val hold = holdCurrentItems && (retained != null || baseState.reading?.restorePosition == null)
    val keepReading = hold || incoming is PagingState.Error || incoming is PagingState.Loading
    val displayed = if (keepReading) retained ?: incoming else incoming
    SideEffect {
        if (!keepReading) {
            retained = null
        } else if (hold && retained == null && incoming is PagingState.Success) {
            retained = incoming
        }
    }
    val latestDisplayed by rememberUpdatedState(displayed)
    val latestBaseState by rememberUpdatedState(baseState)
    val latestReading by rememberUpdatedState(baseState.reading)
    val currentLeadingItemCount by rememberUpdatedState(leadingItemCount)
    LaunchedEffect(lazyListState, baseState.supportsRecommendationRefresh, isCurrentlyVisible, recommendationScopeKey) {
        if (!baseState.supportsRecommendationRefresh || !isCurrentlyVisible) return@LaunchedEffect
        val clock = TimeSource.Monotonic.markNow()
        val exposure = RecommendationExposureTracker<UiTimelineV2>()
        snapshotFlow {
            val paging = latestDisplayed as? PagingState.Success<UiTimelineV2>
            val layout = lazyListState.layoutInfo
            if (paging == null) {
                emptyMap()
            } else {
                recommendationVisibleItems(
                    measuredItems =
                        layout.visibleItemsInfo.map {
                            RecommendationViewportItem(it.index, it.key, it.offset.y, it.offset.y + it.size.height)
                        },
                    viewportStart = maxOf(0, layout.viewportStartOffset),
                    viewportEnd = layout.viewportEndOffset,
                    leadingItemCount = currentLeadingItemCount,
                    itemCount = paging.itemCount,
                    peek = paging::peek,
                    postKey = { item -> item.stableItemKey.takeIf { item.asTimelinePostItem() != null } },
                ).associateBy { it.stableItemKey }
            }
        }.collectLatest { visible ->
            while (true) {
                val now = clock.elapsedNow().inWholeMilliseconds
                val viewed = exposure.update(visible, now)
                if (viewed.isNotEmpty()) latestBaseState.markRecommendationsViewed(viewed)
                val remaining = exposure.nextDelay(now) ?: break
                delay(remaining.coerceAtLeast(1))
            }
        }
    }
    var restoring by remember { mutableStateOf(false) }
    var scrollingByUser by remember { mutableStateOf(false) }
    var gapAnchor by remember { mutableStateOf<GapScrollAnchor?>(null) }
    var activatingGaps by remember { mutableStateOf(emptySet<Pair<String, Long>>()) }
    var newPostCount by remember(trackNewPosts) { mutableIntStateOf(0) }
    val isAtTheTop by remember(lazyListState) {
        derivedStateOf {
            lazyListState.firstVisibleItemIndex == 0 &&
                lazyListState.firstVisibleItemScrollOffset == 0
        }
    }
    LaunchedEffect(lazyListState, baseState.reading != null) {
        latestReading?.restoreCurrentPosition()
    }
    if (displayed is PagingState.Empty) SideEffect { gapAnchor = null }
    displayed.onSuccess {
        val currentPagingState by rememberUpdatedState(this)
        SideEffect {
            val anchor = gapAnchor
            if (anchor != null && !lazyListState.isScrollInProgress && latestReading?.restorePosition == null) {
                val index = (0 until itemCount).firstOrNull { peek(it)?.stableItemKey == anchor.itemKey }
                val visible = lazyListState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == anchor.itemKey }
                if (index != null && (visible?.index != index + leadingItemCount || visible.offset.y != -anchor.scrollOffset)) {
                    lazyListState.requestScrollToItem(index + leadingItemCount, anchor.scrollOffset)
                }
            }
        }
        LaunchedEffect(this, gapAnchor, leadingItemCount) {
            val anchor = gapAnchor ?: return@LaunchedEffect
            val index = (0 until itemCount).firstOrNull { peek(it)?.stableItemKey == anchor.itemKey }
            if (index == null) {
                val keys = (0 until itemCount).mapNotNull { peek(it)?.stableItemKey }.toSet()
                val oldIndex = anchor.itemOrder.indexOf(anchor.itemKey)
                // A clipped paging window is not evidence that the reading item was deleted.
                if (anchor.itemOrder.take(oldIndex).any { it in keys } &&
                    anchor.itemOrder.drop(oldIndex + 1).any { it in keys }
                ) {
                    gapAnchor = null
                }
                return@LaunchedEffect
            }
            // Queue a remeasure during layout notification, before the displaced item is drawn.
            withContext(Dispatchers.Main.immediate) {
                snapshotFlow {
                    val layout = lazyListState.layoutInfo
                    layout.totalItemsCount to layout.visibleItemsInfo.map { Triple(it.key, it.offset, it.size) }
                }.collect {
                    if (lazyListState.isScrollInProgress || latestReading?.restorePosition != null) return@collect
                    val visible = lazyListState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == anchor.itemKey }
                    if (visible?.index == index + leadingItemCount && visible.offset.y == -anchor.scrollOffset) return@collect
                    restoring = true
                    try {
                        lazyListState.requestScrollToItem(index + leadingItemCount, anchor.scrollOffset)
                    } finally {
                        restoring = false
                    }
                }
            }
        }
        val reader = baseState.reading.takeUnless { hold }
        val target = reader?.restorePosition
        // A replacement page can contain the target without changing itemCount.
        LaunchedEffect(target, this, lazyListState, leadingItemCount) {
            if (target == null || reader.restorePosition !== target || lazyListState.isScrollInProgress) return@LaunchedEffect
            val index =
                if (target.itemKey != null) {
                    (0 until itemCount).firstOrNull { peek(it)?.stableItemKey == target.itemKey }
                } else {
                    target.index.takeIf { it in 0 until itemCount && peek(it) != null }
                } ?: return@LaunchedEffect
            gapAnchor = null
            restoring = true
            try {
                lazyListState.scrollToItem(index + leadingItemCount)
                if (reader.restorePosition !== target) return@LaunchedEffect
                val height =
                    lazyListState.layoutInfo.visibleItemsInfo
                        .firstOrNull { it.index == index + leadingItemCount }
                        ?.size
                        ?.height
                val offset = (-target.offset * density).roundToInt().coerceAtMost(height?.minus(1)?.coerceAtLeast(0) ?: Int.MAX_VALUE)
                if (offset != 0) lazyListState.scrollToItem(index + leadingItemCount, offset)
                reader.restorationFinished()
            } finally {
                restoring = false
            }
        }
        LaunchedEffect(lazyListState) {
            var userScrolled = false
            snapshotFlow { lazyListState.isScrollInProgress }.distinctUntilChanged().collect { scrolling ->
                if (restoring) return@collect
                if (scrolling) {
                    gapAnchor = null
                    userScrolled = true
                    scrollingByUser = true
                    latestReading?.restorationFinished()
                } else if (userScrolled) {
                    latestReading?.let { reading ->
                        val visible =
                            lazyListState.layoutInfo.visibleItemsInfo
                                .firstReadingItem(currentPagingState, currentLeadingItemCount)
                        if (visible != null) {
                            reading.positionChanged(
                                visible.index - currentLeadingItemCount,
                                visible.offset.y.toDouble() / density,
                                visible.key as? String,
                            )
                        }
                    }
                    userScrolled = false
                    scrollingByUser = false
                }
            }
        }
        val hasReading = baseState.reading != null
        LaunchedEffect(lazyListState, hasReading, density) {
            if (!hasReading) return@LaunchedEffect
            snapshotFlow {
                lazyListState.layoutInfo.visibleItemsInfo
                    .firstReadingItem(currentPagingState, currentLeadingItemCount)
                    ?.let { Triple(it.index - currentLeadingItemCount, it.offset.y, it.key as? String) }
            }.collect { position ->
                if (!restoring && position != null) {
                    latestReading?.viewportChanged(position.first, position.second.toDouble() / density, position.third)
                }
            }
        }
        DisposableEffect(lazyListState) {
            onDispose {
                if (scrollingByUser && !restoring && latestReading?.restorePosition == null) {
                    lazyListState.layoutInfo.visibleItemsInfo
                        .firstReadingItem(currentPagingState, currentLeadingItemCount)?.let {
                            latestReading
                                ?.positionChanged(
                                    it.index - currentLeadingItemCount,
                                    it.offset.y.toDouble() / density,
                                    it.key as? String,
                                )
                        }
                }
                latestReading?.savePosition()
            }
        }
        LaunchedEffect(lazyListState, trackNewPosts) {
            if (!trackNewPosts) return@LaunchedEffect
            var previousKeys = emptySet<String>()
            snapshotFlow {
                val pagingState = currentPagingState
                (0 until pagingState.itemCount).mapNotNull { pagingState.peek(it)?.itemKey }
            }.collect { keys ->
                if (keys.isNotEmpty()) {
                    // Count the new prefix before the first previously loaded post.
                    // Scroll indices can already have moved by the time this snapshot arrives.
                    if (previousKeys.isNotEmpty() && !isAtTheTop) {
                        newPostCount += keys.takeWhile { it !in previousKeys }.size
                    }
                    previousKeys = keys.toSet()
                }
            }
        }
        LaunchedEffect(lazyListState, trackNewPosts) {
            if (!trackNewPosts) return@LaunchedEffect
            snapshotFlow {
                val index = lazyListState.firstVisibleItemIndex
                index to
                    lazyListState.layoutInfo.visibleItemsInfo
                        .firstOrNull { it.index == index }
                        ?.key
            }.drop(1)
                .collect { (index, key) ->
                    if (newPostCount == 0) return@collect
                    // Consume posts on viewport changes, not paging updates whose
                    // new indices may arrive before the grid preserves its position.
                    // A measured item's key also excludes any leading header cards.
                    val pagingState = currentPagingState
                    newPostCount =
                        remainingNewPostsCount(
                            newPostCount = newPostCount,
                            visibleIndex = index,
                            visibleKey = key,
                            leadingItemCount = currentLeadingItemCount,
                            itemCount = pagingState.itemCount,
                        ) {
                            pagingState.peek(it)?.itemKey
                        }
                }
        }
    }
    if (trackNewPosts) {
        LaunchedEffect(isAtTheTop) {
            if (isAtTheTop) {
                newPostCount = 0
            }
        }
    }
    return object :
        TimelineWithLazyListState,
        TimelineItemPresenter.State by baseState {
        override val displayedListState = displayed

        override fun commitRefreshAtTop() {
            gapAnchor = null
            super.commitRefreshAtTop()
        }

        override val showNewToots = baseState.reading?.hasNewContent ?: (newPostCount > 0)
        override val lazyListState = lazyListState
        override val newPostsCount = newPostCount

        override fun onNewTootsShown() {
            newPostCount = 0
        }

        override fun loadGap(message: UiTimelineV2.Gap) {
            val activate = message.onActivate ?: return
            val request = message.stableItemKey to message.revision
            if (message.loading || request in activatingGaps) return
            activatingGaps += request
            gapAnchor = null
            displayed.onSuccess {
                val gapIndex = (0 until itemCount).firstOrNull { peek(it)?.stableItemKey == message.stableItemKey } ?: return@onSuccess
                val next = (gapIndex + 1 until itemCount).firstOrNull { peek(it)?.isPaginationGap == false }
                val visible = lazyListState.layoutInfo.visibleItemsInfo
                val below =
                    next?.let { index ->
                        visible.firstOrNull { it.index == index + leadingItemCount && it.key == peek(index)?.stableItemKey }
                    }
                val anchor = below ?: visible.firstReadingItem(this, leadingItemCount)
                if (anchor != null) {
                    val index = anchor.index - leadingItemCount
                    val itemKey = checkNotNull(peek(index)).stableItemKey
                    gapAnchor =
                        GapScrollAnchor(
                            itemKey,
                            -anchor.offset.y,
                            (0 until itemCount).mapNotNull { peek(it)?.takeUnless { it.isPaginationGap }?.stableItemKey },
                        )
                    latestReading?.positionChanged(index, anchor.offset.y.toDouble() / density, itemKey)
                }
            }
            activate { activatingGaps -= request }
        }
    }
}

// Staggered lanes are ordered by index, so a later lane may still start higher on screen.
private fun List<LazyStaggeredGridItemInfo>.firstReadingItem(
    paging: PagingState.Success<UiTimelineV2>,
    leadingItemCount: Int,
): LazyStaggeredGridItemInfo? {
    var best: LazyStaggeredGridItemInfo? = null
    for (info in this) {
        val offset = info.offset
        if (offset.y + info.size.height <= 0) continue
        if (best != null) {
            val current = best.offset
            if (offset.y > current.y || (offset.y == current.y && offset.x >= current.x)) continue
        }
        val index = info.index - leadingItemCount
        if (index !in 0 until paging.itemCount) continue
        val post = paging.peek(index) ?: continue
        if (!post.isPaginationGap && post.stableItemKey == info.key) best = info
    }
    return best
}

internal inline fun remainingNewPostsCount(
    newPostCount: Int,
    visibleIndex: Int,
    visibleKey: Any?,
    leadingItemCount: Int,
    itemCount: Int,
    itemKeyAt: (Int) -> String?,
): Int {
    if (newPostCount == 0) return 0
    if (visibleKey == null) {
        return if (visibleIndex >= 0) minOf(newPostCount, visibleIndex) else newPostCount
    }

    val hintedPostIndex = visibleIndex - leadingItemCount
    if (hintedPostIndex in 0 until itemCount && itemKeyAt(hintedPostIndex) == visibleKey) {
        return minOf(newPostCount, hintedPostIndex)
    }

    // Paging may have changed before the grid updates its measured indices. Only
    // a key inside the unread prefix can reduce the count, so avoid scanning the
    // rest of a deep timeline while those snapshots temporarily disagree.
    for (index in 0 until minOf(newPostCount, itemCount)) {
        if (itemKeyAt(index) == visibleKey) return index
    }
    return newPostCount
}

private data class GapScrollAnchor(
    val itemKey: String,
    val scrollOffset: Int,
    val itemOrder: List<String>,
)

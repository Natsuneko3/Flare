package dev.dimension.flare.ui.component

import androidx.compose.foundation.MutatePriority
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import dev.dimension.flare.common.PagingState
import dev.dimension.flare.ui.model.UiTimelineV2
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive

internal class TimelineRefreshTopTracker {
    var manualRefreshSignal by mutableIntStateOf(0)
        private set

    fun notifyRefreshRequested() {
        manualRefreshSignal += 1
    }
}

@Composable
internal fun rememberTimelineRefreshTopTracker(): TimelineRefreshTopTracker = remember { TimelineRefreshTopTracker() }

internal fun PagingState<UiTimelineV2>.firstTimelinePostKey(): String? =
    (this as? PagingState.Success<UiTimelineV2>)?.let { paging ->
        (0 until paging.itemCount)
            .asSequence()
            .mapNotNull { paging.peek(it) }
            .firstOrNull { !it.isPaginationGap }
            ?.stableItemKey
    }

internal suspend fun LazyStaggeredGridState.snapToTopInterruptingScroll() {
    try {
        scroll(MutatePriority.UserInput) {
            // Interrupt any in-flight user drag or fling momentum before snapping to top.
        }
    } catch (_: CancellationException) {
        currentCoroutineContext().ensureActive()
    }
    requestScrollToItem(0, 0)
    scrollToItem(0, 0)
}

internal suspend fun LazyStaggeredGridState.animateToTopInterruptingScroll() {
    try {
        scroll(MutatePriority.UserInput) {
            // Interrupt any in-flight user drag or fling momentum before animating to top.
        }
    } catch (_: CancellationException) {
        currentCoroutineContext().ensureActive()
    }
    animateScrollToItem(0, 0)
    if (firstVisibleItemIndex != 0 || firstVisibleItemScrollOffset != 0) {
        animateScrollToItem(0, 0)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SnapTimelineToTopOnRefreshEffect(
    lazyListState: LazyStaggeredGridState,
    isRefreshing: Boolean,
    headItemKey: String?,
    tracker: TimelineRefreshTopTracker,
    waitFrameForWaveCapture: Boolean = true,
    suppressSnap: Boolean = false,
    topAppBarScrollBehavior: TopAppBarScrollBehavior? = null,
    onSnappedToTop: () -> Unit = {},
) {
    val expandBottomBar = LocalExpandBottomBar.current
    val latestHeadItemKey by rememberUpdatedState(headItemKey)
    val latestSuppressSnap by rememberUpdatedState(suppressSnap)
    val latestOnSnappedToTop by rememberUpdatedState(onSnappedToTop)
    val latestExpandBottomBar by rememberUpdatedState(expandBottomBar)
    val latestScrollBehavior by rememberUpdatedState(topAppBarScrollBehavior)

    var sawRefreshing by remember { mutableStateOf(isRefreshing && !suppressSnap) }
    var preRefreshHeadKey by remember { mutableStateOf(headItemKey) }
    var awaitingPostRefreshHead by remember { mutableStateOf(isRefreshing && !suppressSnap) }
    var handledManualSignal by remember { mutableIntStateOf(tracker.manualRefreshSignal) }

    fun expandNavigationChrome() {
        latestScrollBehavior?.state?.let { barState ->
            barState.heightOffset = 0f
            barState.contentOffset = 0f
        }
        latestExpandBottomBar?.invoke()
    }

    LaunchedEffect(suppressSnap) {
        if (suppressSnap) {
            sawRefreshing = false
            awaitingPostRefreshHead = false
            preRefreshHeadKey = latestHeadItemKey
            handledManualSignal = tracker.manualRefreshSignal
        }
    }

    LaunchedEffect(tracker.manualRefreshSignal) {
        if (tracker.manualRefreshSignal != handledManualSignal) {
            handledManualSignal = tracker.manualRefreshSignal
            if (!latestSuppressSnap) {
                preRefreshHeadKey = latestHeadItemKey
                awaitingPostRefreshHead = true
            }
        }
    }

    LaunchedEffect(isRefreshing) {
        if (latestSuppressSnap) {
            sawRefreshing = false
            awaitingPostRefreshHead = false
            preRefreshHeadKey = latestHeadItemKey
            return@LaunchedEffect
        }
        if (isRefreshing) {
            if (!sawRefreshing) {
                preRefreshHeadKey = latestHeadItemKey
            }
            sawRefreshing = true
            awaitingPostRefreshHead = true
        } else if (sawRefreshing) {
            sawRefreshing = false
            val headChangedAlready = latestHeadItemKey != null && latestHeadItemKey != preRefreshHeadKey
            awaitingPostRefreshHead = !headChangedAlready
            if (headChangedAlready) {
                preRefreshHeadKey = latestHeadItemKey
            }
            if (waitFrameForWaveCapture) {
                // Let RefreshContainer freeze/rasterize the pre-completion frame before snapping to 0.
                withFrameNanos { }
            }
            if (latestSuppressSnap) {
                awaitingPostRefreshHead = false
                return@LaunchedEffect
            }
            latestOnSnappedToTop()
            expandNavigationChrome()
            lazyListState.snapToTopInterruptingScroll()
        }
    }

    // Room's invalidated PagingSource can publish the prepended head items a few milliseconds
    // after mediator.refresh flips to NotLoading, which would otherwise anchor-shift index 0 down.
    LaunchedEffect(headItemKey, isRefreshing, awaitingPostRefreshHead, suppressSnap) {
        if (suppressSnap) {
            awaitingPostRefreshHead = false
            preRefreshHeadKey = headItemKey
            return@LaunchedEffect
        }
        if (!isRefreshing && awaitingPostRefreshHead && headItemKey != null && headItemKey != preRefreshHeadKey) {
            awaitingPostRefreshHead = false
            preRefreshHeadKey = headItemKey
            latestOnSnappedToTop()
            expandNavigationChrome()
            lazyListState.requestScrollToItem(0, 0)
            lazyListState.snapToTopInterruptingScroll()
        }
    }

    LaunchedEffect(isRefreshing, awaitingPostRefreshHead) {
        if (!isRefreshing && awaitingPostRefreshHead) {
            delay(1_000L)
            awaitingPostRefreshHead = false
        }
    }
}

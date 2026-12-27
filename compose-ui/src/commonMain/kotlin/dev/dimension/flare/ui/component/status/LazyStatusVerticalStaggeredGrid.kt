package dev.dimension.flare.ui.component.status

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.FlingBehavior
import androidx.compose.foundation.gestures.ScrollableDefaults
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridScope
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import dev.dimension.flare.data.model.TimelineDisplayMode
import dev.dimension.flare.ui.common.plus
import dev.dimension.flare.ui.component.LocalPlaybackPageScrolling
import dev.dimension.flare.ui.component.LocalPlaybackPageSelected
import dev.dimension.flare.ui.component.LocalTimelineAppearance
import dev.dimension.flare.ui.component.LocalTimelinePlayback
import dev.dimension.flare.ui.component.TimelinePlaybackCoordinator
import dev.dimension.flare.ui.theme.PlatformTheme
import dev.dimension.flare.ui.theme.isLightTheme
import dev.dimension.flare.ui.theme.screenHorizontalPadding
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlin.math.abs

@Composable
public fun LazyStatusVerticalStaggeredGrid(
    modifier: Modifier = Modifier,
    columns: StaggeredGridCells = StaggeredGridCells.Adaptive(320.dp),
    state: LazyStaggeredGridState = rememberLazyStaggeredGridState(),
    contentPadding: PaddingValues = PaddingValues(0.dp),
    reverseLayout: Boolean = false,
    verticalItemSpacing: Dp = 0.dp,
    horizontalArrangement: Arrangement.Horizontal =
        Arrangement.spacedBy(
            8.dp,
            Alignment.CenterHorizontally,
        ),
    flingBehavior: FlingBehavior = ScrollableDefaults.flingBehavior(),
    userScrollEnabled: Boolean = true,
    forceCardMode: Boolean = false,
    allowGalleryMode: Boolean = false,
    galleryStyle: TimelineGalleryStyle = TimelineGalleryStyle.Standard,
    cardGridPadding: Dp? = null,
    content: LazyStaggeredGridScope.() -> Unit,
) {
    val displayMode = LocalTimelineAppearance.current.timelineDisplayMode
    val effectiveMode =
        if (forceCardMode || (displayMode == TimelineDisplayMode.Gallery && !allowGalleryMode)) {
            TimelineDisplayMode.Card
        } else {
            displayMode
        }
    val isGallery = effectiveMode == TimelineDisplayMode.Gallery
    val effectiveGalleryStyle = if (isGallery) galleryStyle else TimelineGalleryStyle.Standard
    val isPureImageThreeColumn = effectiveGalleryStyle == TimelineGalleryStyle.PureImageThreeColumn
    val outerPadding =
        contentPadding +
            PaddingValues(
                horizontal =
                    when {
                        isPureImageThreeColumn -> PureImageGalleryHorizontalPadding
                        isGallery -> screenHorizontalPadding
                        else -> cardGridPadding ?: StatusComponentDefaults.cardHorizontalPadding
                    },
            )
    val multiColumnPadding =
        if (isGallery || cardGridPadding != null) {
            outerPadding
        } else {
            contentPadding +
                PaddingValues(
                    horizontal = StatusComponentDefaults.cardHorizontalPadding - StatusComponentDefaults.multiColumnCardHorizontalPadding,
                )
        }
    val layoutDirection = LocalLayoutDirection.current
    val density = LocalDensity.current
    val effectiveColumns =
        when {
            isPureImageThreeColumn -> PinterestGalleryGridCells
            isGallery -> TimelineGalleryGridCells
            else -> columns
        }
    val effectiveHorizontalArrangement =
        if (isPureImageThreeColumn) {
            Arrangement.spacedBy(PureImageGalleryItemSpacing, Alignment.CenterHorizontally)
        } else {
            horizontalArrangement
        }
    // Both gallery presets always have multiple lanes. The grid measures their exact
    // count on resize, so only card/plain layouts need a separate width observer.
    val multipleColumns =
        if (isGallery) {
            true
        } else {
            val viewportWidthPx by remember(state) {
                derivedStateOf { state.layoutInfo.viewportSize.width }
            }
            with(density) {
                with(effectiveColumns) {
                    val horizontalPadding =
                        multiColumnPadding.calculateStartPadding(layoutDirection).roundToPx() +
                            multiColumnPadding.calculateEndPadding(layoutDirection).roundToPx()
                    calculateCrossAxisCellSizes(
                        (viewportWidthPx - horizontalPadding).coerceAtLeast(0),
                        effectiveHorizontalArrangement.spacing.roundToPx(),
                    ).size > 1
                }
            }
        }
    val bigScreen = !isGallery && multipleColumns
    val plainTimeline = !bigScreen && effectiveMode == TimelineDisplayMode.Plain
    val padding =
        when {
            plainTimeline -> contentPadding
            bigScreen -> multiColumnPadding
            else -> outerPadding
        }
    val actualVerticalSpacing =
        when {
            isPureImageThreeColumn -> PureImageGalleryItemSpacing
            isGallery -> 8.dp
            bigScreen -> verticalItemSpacing
            else -> 2.dp
        }
    val playbackScope = rememberCoroutineScope()
    val playback = remember(state) { TimelinePlaybackCoordinator(playbackScope) }
    val pageSelected = LocalPlaybackPageSelected.current
    val pageScrolling = LocalPlaybackPageScrolling.current
    val pager = remember(playback) { Any() }
    SideEffect {
        playback.multipleColumns = multipleColumns
        playback.setPageSelected(pageSelected)
        playback.setScrolling(pager, pageScrolling, vertical = true)
    }
    val motion =
        remember(playback, density) {
            object : NestedScrollConnection {
                override suspend fun onPreFling(available: Velocity): Velocity {
                    if (abs(available.y) > 1200f * density.density) playback.pauseForMotion()
                    return Velocity.Zero
                }
            }
        }
    DisposableEffect(playback) { onDispose { playback.close() } }
    LaunchedEffect(state, playback) {
        snapshotFlow { state.isScrollInProgress }.distinctUntilChanged().collect { scrolling ->
            playback.setScrolling(source = state, scrolling = scrolling, vertical = true)
        }
    }
    val gridModifier =
        if (plainTimeline && isLightTheme()) {
            modifier.background(PlatformTheme.colorScheme.card)
        } else {
            modifier
        }
    CompositionLocalProvider(
        LocalIsScrollingInProgress provides state.isScrollInProgress,
        LocalTimelinePlayback provides playback,
        LocalMultipleColumns provides bigScreen,
        LocalEffectiveTimelineDisplayMode provides effectiveMode,
        LocalTimelineGalleryStyle provides effectiveGalleryStyle,
    ) {
        LazyVerticalStaggeredGrid(
            modifier =
                gridModifier.nestedScroll(motion).onGloballyPositioned {
                    val bounds = Rect(it.positionInWindow(), it.size.toSize())
                    // Scaffold/window padding reserves the area occupied by bars.
                    val viewport =
                        with(density) {
                            Rect(
                                bounds.left + contentPadding.calculateLeftPadding(layoutDirection).toPx(),
                                bounds.top + contentPadding.calculateTopPadding().toPx(),
                                bounds.right - contentPadding.calculateRightPadding(layoutDirection).toPx(),
                                bounds.bottom - contentPadding.calculateBottomPadding().toPx(),
                            )
                        }
                    playback.viewport = viewport.intersect(it.boundsInWindow())
                },
            columns = if (plainTimeline) StaggeredGridCells.Fixed(1) else effectiveColumns,
            state = state,
            contentPadding = padding,
            reverseLayout = reverseLayout,
            verticalItemSpacing = actualVerticalSpacing,
            horizontalArrangement = effectiveHorizontalArrangement,
            flingBehavior = flingBehavior,
            userScrollEnabled = userScrollEnabled,
            content = content,
        )
    }
}

public enum class TimelineGalleryStyle {
    Standard,
    PureImageThreeColumn,
}

private val PureImageGalleryHorizontalPadding = 6.dp
private val PureImageGalleryItemSpacing = 6.dp

internal val LocalIsScrollingInProgress =
    androidx.compose.runtime.compositionLocalOf { false }

internal val LocalMultipleColumns =
    androidx.compose.runtime.compositionLocalOf { false }

internal val LocalEffectiveTimelineDisplayMode =
    androidx.compose.runtime.compositionLocalOf<TimelineDisplayMode?> { null }

internal val LocalTimelineGalleryStyle =
    androidx.compose.runtime.compositionLocalOf { TimelineGalleryStyle.Standard }

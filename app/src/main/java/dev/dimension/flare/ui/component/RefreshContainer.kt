package dev.dimension.flare.ui.component

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshState
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

internal val PullToRefreshRestingOffset = 14.dp
internal val PullToRefreshMaxOverpullOffset = 14.dp
internal const val PULL_TO_REFRESH_VISIBILITY_THRESHOLD = 0.01f
private const val PULL_TO_REFRESH_OVERPULL_DAMPING = 0.6f

internal fun calculatePullToRefreshTranslationY(
    distanceFraction: Float,
    isRefreshing: Boolean,
    restingOffsetPx: Float,
    maxOverpullOffsetPx: Float,
    indicatorHeightPx: Float,
): Float {
    val safeHeight = indicatorHeightPx.coerceAtLeast(0f)
    val effectiveFraction = if (isRefreshing) 1f else distanceFraction.coerceAtLeast(0f)
    val visible = isRefreshing || effectiveFraction > PULL_TO_REFRESH_VISIBILITY_THRESHOLD
    if (!visible) return -safeHeight
    if (effectiveFraction <= 1f) {
        return -safeHeight + effectiveFraction * (safeHeight + restingOffsetPx)
    }
    val overpull = effectiveFraction - 1f
    val dampedOverpull = maxOverpullOffsetPx * (overpull / (overpull + PULL_TO_REFRESH_OVERPULL_DAMPING))
    return restingOffsetPx + dampedOverpull
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RefreshContainer(
    isRefreshing: Boolean,
    onRefresh: () -> Unit,
    content: @Composable BoxScope.() -> Unit,
    modifier: Modifier = Modifier,
    contentAlignment: Alignment = Alignment.TopStart,
    indicatorPadding: PaddingValues = PaddingValues(0.dp),
    refreshWaveEnabled: Boolean = true,
) {
    val hapticFeedback = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val refreshState = rememberPullToRefreshState()
    val host = LocalRefreshWaveHost.current
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val canPlay = refreshWaveEnabled && lifecycle == Lifecycle.State.RESUMED && host != null
    val pulled by remember(refreshState) {
        derivedStateOf { refreshState.distanceFraction > PULL_TO_REFRESH_VISIBILITY_THRESHOLD }
    }
    var pending by remember { mutableStateOf(false) }
    var ringBounds by remember { mutableStateOf(Rect.Zero) }
    // A committed pull can finish from cache without a visible isRefreshing transition.
    // A partial pull only changes 'pulled'. A new pull or navigation cancels play().
    LaunchedEffect(canPlay, isRefreshing, pulled) {
        when {
            !canPlay -> {
                pending = false
                ringBounds = Rect.Zero
            }

            isRefreshing -> {
                pending = true
            }

            pending && !pulled -> {
                pending = false
                val source = ringBounds
                ringBounds = Rect.Zero
                if (!source.isEmpty) host.play(source)
            }
        }
    }
    // workaround for https://issuetracker.google.com/issues/248274004
    SideEffect {
        if (!isRefreshing && refreshState.distanceFraction == 1f) {
            scope.launch {
                refreshState.animateToHidden()
            }
        }
    }
    LaunchedEffect(Unit) {
        snapshotFlow { refreshState.distanceFraction }
            .map { it >= 1f }
            .distinctUntilChanged()
            .drop(1) // drop initial value
            .collect {
                hapticFeedback.performHapticFeedback(
                    HapticFeedbackType.GestureThresholdActivate,
                )
            }
    }
    PullToRefreshBox(
        isRefreshing = isRefreshing,
        onRefresh = {
            pending = canPlay
            onRefresh()
        },
        modifier = modifier,
        content = content,
        state = refreshState,
        contentAlignment = contentAlignment,
        indicator = {
            LiquidGlassPullToRefreshIndicator(
                state = refreshState,
                isRefreshing = isRefreshing,
                returning = pending && !isRefreshing,
                onRestingBounds = { ringBounds = it },
                modifier =
                    Modifier
                        .align(Alignment.TopCenter)
                        .padding(indicatorPadding),
            )
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LiquidGlassPullToRefreshIndicator(
    state: PullToRefreshState,
    isRefreshing: Boolean,
    returning: Boolean,
    onRestingBounds: (Rect) -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier =
            modifier.graphicsLayer {
                val fraction = if (isRefreshing) 1f else state.distanceFraction
                val visible = isRefreshing || fraction > PULL_TO_REFRESH_VISIBILITY_THRESHOLD
                alpha = if (visible) fraction.coerceIn(0f, 1f) else 0f
                val scale = if (isRefreshing) 1f else (0.72f + 0.28f * fraction.coerceIn(0f, 1f))
                scaleX = scale
                scaleY = scale
                translationY =
                    calculatePullToRefreshTranslationY(
                        distanceFraction = state.distanceFraction,
                        isRefreshing = isRefreshing || returning,
                        restingOffsetPx = PullToRefreshRestingOffset.toPx(),
                        maxOverpullOffsetPx = PullToRefreshMaxOverpullOffset.toPx(),
                        indicatorHeightPx = size.height,
                    )
            },
        contentAlignment = Alignment.Center,
    ) {
        if (isRefreshing || state.distanceFraction > PULL_TO_REFRESH_VISIBILITY_THRESHOLD) {
            LiquidGlassLoadingIndicator(
                modifier =
                    Modifier.onGloballyPositioned { coordinates ->
                        // Measure the actual translated ring, never its shrinking exit frames.
                        if (isRefreshing || (!returning && state.distanceFraction >= 1f)) {
                            onRestingBounds(coordinates.boundsInWindow())
                        }
                    },
                contained = true,
                progress =
                    if (isRefreshing) {
                        null
                    } else {
                        { state.distanceFraction.coerceIn(0f, 1f) }
                    },
            )
        }
    }
}

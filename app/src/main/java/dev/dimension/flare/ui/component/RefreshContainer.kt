package dev.dimension.flare.ui.component

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshState
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RefreshContainer(
    isRefreshing: Boolean,
    onRefresh: () -> Unit,
    content: @Composable BoxScope.() -> Unit,
    modifier: Modifier = Modifier,
    contentAlignment: Alignment = Alignment.TopStart,
    indicatorPadding: PaddingValues = PaddingValues(0.dp),
) {
    val hapticFeedback = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val refreshState = rememberPullToRefreshState()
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
        onRefresh = onRefresh,
        modifier = modifier,
        content = content,
        state = refreshState,
        contentAlignment = contentAlignment,
        indicator = {
            LiquidGlassPullToRefreshIndicator(
                state = refreshState,
                isRefreshing = isRefreshing,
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
    modifier: Modifier = Modifier,
) {
    val maxOffset = PullToRefreshDefaults.PositionalThreshold
    Box(
        modifier =
            modifier.graphicsLayer {
                val fraction = if (isRefreshing) 1f else state.distanceFraction
                val clamped = fraction.coerceIn(0f, 1.35f)
                val visible = isRefreshing || fraction > 0.01f
                alpha = if (visible) fraction.coerceIn(0f, 1f) else 0f
                val scale = if (isRefreshing) 1f else (0.72f + 0.28f * fraction.coerceIn(0f, 1f))
                scaleX = scale
                scaleY = scale
                translationY =
                    if (visible) {
                        clamped * maxOffset.toPx() - size.height * 0.25f
                    } else {
                        -size.height
                    }
            },
        contentAlignment = Alignment.Center,
    ) {
        if (isRefreshing || state.distanceFraction > 0.01f) {
            LiquidGlassLoadingIndicator(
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

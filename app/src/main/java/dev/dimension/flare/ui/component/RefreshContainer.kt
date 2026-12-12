package dev.dimension.flare.ui.component

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

internal val PullToRefreshRestingOffset = 14.dp
internal val PullToRefreshMaxOverpullOffset = 14.dp
internal const val PULL_TO_REFRESH_VISIBILITY_THRESHOLD = 0.01f
private const val PULL_TO_REFRESH_OVERPULL_DAMPING = 0.6f
private const val INSTANT_REFRESH_FALLBACK_MS = 420L
private val LoadingWaveSourceDiameter = 44.dp
private const val DISSOLVE_GATHER_DURATION_MS = 220
private const val DISSOLVE_GATHER_SCALE = 0.86f
private const val DISSOLVE_BLOOM_SCALE_DURATION_MS = 260
private const val DISSOLVE_BLOOM_ALPHA_DURATION_MS = 230
private const val DISSOLVE_BLOOM_BLUR_DURATION_MS = 220
private const val DISSOLVE_BLOOM_TARGET_SCALE = 2.15f
private const val DISSOLVE_BLOOM_TARGET_BLUR_DP = 10f
private val DissolveBloomScaleEasing = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)
private val DissolveBloomAlphaEasing = CubicBezierEasing(0.22f, 0.61f, 0.36f, 1f)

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
    enableDistortionWave: Boolean = true,
    isContentLoaded: Boolean = true,
    refreshWaveTrigger: Int = 0,
) {
    val hapticFeedback = LocalHapticFeedback.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val refreshState = rememberPullToRefreshState()
    val rootWaveController = LocalRefreshDistortionWaveController.current
    var localWaveTrigger by remember { mutableIntStateOf(0) }
    var localWaveSourceDp by remember { mutableStateOf<GlassDistortionWaveRect?>(null) }
    var lastExternalWaveTrigger by remember { mutableIntStateOf(refreshWaveTrigger) }
    var armedByLoading by remember { mutableStateOf(enableDistortionWave && (isRefreshing || !isContentLoaded)) }
    var armedByTrigger by remember { mutableStateOf(false) }
    var sawIndicatorVisibleWhileArmed by remember { mutableStateOf(isRefreshing) }
    var isDissolvingIntoWave by remember { mutableStateOf(false) }
    var dissolveWaveGeneration by remember { mutableIntStateOf(0) }
    var instantFallbackTick by remember { mutableIntStateOf(0) }
    val dissolveScale = remember { Animatable(1f) }
    val dissolveAlpha = remember { Animatable(1f) }
    val dissolveBlurDp = remember { Animatable(0f) }
    val latestIsRefreshing by rememberUpdatedState(isRefreshing)
    val latestIsContentLoaded by rememberUpdatedState(isContentLoaded)
    val latestEnableDistortionWave by rememberUpdatedState(enableDistortionWave)

    var containerOriginInWindowPx by remember { mutableStateOf(Offset.Zero) }
    var containerSizePx by remember { mutableStateOf(IntSize.Zero) }
    var lastIndicatorCenterInWindowPx by remember { mutableStateOf<Offset?>(null) }

    val restingOffsetPx = with(density) { PullToRefreshRestingOffset.toPx() }
    val topPaddingPx = with(density) { indicatorPadding.calculateTopPadding().toPx() }
    val sourceDiameterPx = with(density) { LoadingWaveSourceDiameter.toPx() }
    val densityScale = density.density.coerceAtLeast(1f)

    fun resolveLoadingIconRectInWindowPx(): GlassDistortionWaveRect? {
        if (containerSizePx.width <= 0 || containerSizePx.height <= 0) return null
        val radiusPx = sourceDiameterPx * 0.5f
        val center =
            lastIndicatorCenterInWindowPx
                ?: Offset(
                    x = containerOriginInWindowPx.x + containerSizePx.width * 0.5f,
                    y = containerOriginInWindowPx.y + topPaddingPx + restingOffsetPx + radiusPx,
                )
        return GlassDistortionWaveRect(
            x = center.x - radiusPx,
            y = center.y - radiusPx,
            width = sourceDiameterPx,
            height = sourceDiameterPx,
        )
    }

    fun fireRefreshWave() {
        if (!enableDistortionWave || containerSizePx.width <= 0 || containerSizePx.height <= 0) return
        val windowRectPx = resolveLoadingIconRectInWindowPx()
        if (rootWaveController != null) {
            rootWaveController.triggerWave(sourceInWindowPx = windowRectPx)
        } else {
            localWaveSourceDp =
                windowRectPx?.let { rect ->
                    GlassDistortionWaveRect(
                        x = (rect.x - containerOriginInWindowPx.x) / densityScale,
                        y = (rect.y - containerOriginInWindowPx.y) / densityScale,
                        width = rect.width / densityScale,
                        height = rect.height / densityScale,
                    )
                }
            localWaveTrigger++
        }
    }

    LaunchedEffect(refreshWaveTrigger, enableDistortionWave) {
        if (refreshWaveTrigger != lastExternalWaveTrigger) {
            lastExternalWaveTrigger = refreshWaveTrigger
            if (enableDistortionWave) {
                armedByTrigger = true
                instantFallbackTick++
            }
        }
    }
    LaunchedEffect(isRefreshing, isContentLoaded, enableDistortionWave) {
        if (!enableDistortionWave) {
            armedByLoading = false
            armedByTrigger = false
            sawIndicatorVisibleWhileArmed = false
            isDissolvingIntoWave = false
        } else if (isRefreshing || !isContentLoaded) {
            armedByLoading = true
            if (isRefreshing) {
                sawIndicatorVisibleWhileArmed = true
                isDissolvingIntoWave = false
            }
        }
    }
    LaunchedEffect(refreshState) {
        snapshotFlow {
            val indicatorVisible =
                latestIsRefreshing ||
                    refreshState.distanceFraction > PULL_TO_REFRESH_VISIBILITY_THRESHOLD
            if (armedByLoading && indicatorVisible) {
                sawIndicatorVisibleWhileArmed = true
            }
            armedByLoading && latestEnableDistortionWave && latestIsContentLoaded && !latestIsRefreshing
        }.distinctUntilChanged().collect { readyToFire ->
            if (readyToFire) {
                val shouldDissolveIndicator =
                    sawIndicatorVisibleWhileArmed ||
                        refreshState.distanceFraction > PULL_TO_REFRESH_VISIBILITY_THRESHOLD
                armedByLoading = false
                armedByTrigger = false
                sawIndicatorVisibleWhileArmed = false
                if (shouldDissolveIndicator) {
                    isDissolvingIntoWave = true
                    dissolveWaveGeneration++
                }
                fireRefreshWave()
            }
        }
    }
    LaunchedEffect(dissolveWaveGeneration, isRefreshing, enableDistortionWave) {
        if (dissolveWaveGeneration <= 0 || isRefreshing || !enableDistortionWave) {
            isDissolvingIntoWave = false
            return@LaunchedEffect
        }
        isDissolvingIntoWave = true
        dissolveScale.snapTo(1f)
        dissolveAlpha.snapTo(1f)
        dissolveBlurDp.snapTo(0f)
        // Phase 1: 蓄能收束，与光波 240ms anticipation / inhale 吸光阶段同步
        dissolveScale.animateTo(
            targetValue = DISSOLVE_GATHER_SCALE,
            animationSpec = tween(durationMillis = DISSOLVE_GATHER_DURATION_MS, easing = FastOutSlowInEasing),
        )
        // Phase 2: 原地绽放融光，与光波破壳扩散同步
        coroutineScope {
            launch {
                dissolveScale.animateTo(
                    targetValue = DISSOLVE_BLOOM_TARGET_SCALE,
                    animationSpec = tween(durationMillis = DISSOLVE_BLOOM_SCALE_DURATION_MS, easing = DissolveBloomScaleEasing),
                )
            }
            launch {
                dissolveAlpha.animateTo(
                    targetValue = 0f,
                    animationSpec = tween(durationMillis = DISSOLVE_BLOOM_ALPHA_DURATION_MS, easing = DissolveBloomAlphaEasing),
                )
            }
            launch {
                dissolveBlurDp.animateTo(
                    targetValue = DISSOLVE_BLOOM_TARGET_BLUR_DP,
                    animationSpec = tween(durationMillis = DISSOLVE_BLOOM_BLUR_DURATION_MS, easing = LinearOutSlowInEasing),
                )
            }
        }
        isDissolvingIntoWave = false
    }
    LaunchedEffect(instantFallbackTick) {
        if (instantFallbackTick <= 0) return@LaunchedEffect
        delay(INSTANT_REFRESH_FALLBACK_MS)
        val indicatorVisible =
            latestIsRefreshing ||
                refreshState.distanceFraction > PULL_TO_REFRESH_VISIBILITY_THRESHOLD
        if (armedByTrigger && !armedByLoading && latestIsContentLoaded && !indicatorVisible && latestEnableDistortionWave) {
            armedByTrigger = false
            fireRefreshWave()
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

    val pullToRefreshContent: @Composable (Modifier) -> Unit = { boxModifier ->
        PullToRefreshBox(
            isRefreshing = isRefreshing,
            onRefresh = {
                if (enableDistortionWave) {
                    armedByTrigger = true
                    instantFallbackTick++
                }
                onRefresh()
            },
            content = content,
            modifier =
                boxModifier.onGloballyPositioned { coords ->
                    containerOriginInWindowPx = coords.positionInWindow()
                    containerSizePx = coords.size
                },
            state = refreshState,
            contentAlignment = contentAlignment,
            indicator = {
                LiquidGlassPullToRefreshIndicator(
                    state = refreshState,
                    isRefreshing = isRefreshing,
                    isDissolvingIntoWave = isDissolvingIntoWave,
                    dissolveScale = dissolveScale.value,
                    dissolveAlpha = dissolveAlpha.value,
                    dissolveBlurDp = dissolveBlurDp.value,
                    onIndicatorPositioned = { posInWindow, size ->
                        if (size.width > 0 && size.height > 0) {
                            lastIndicatorCenterInWindowPx =
                                Offset(
                                    x = posInWindow.x + size.width * 0.5f,
                                    y = posInWindow.y + restingOffsetPx + size.height * 0.5f,
                                )
                        }
                    },
                    modifier =
                        Modifier
                            .align(Alignment.TopCenter)
                            .padding(indicatorPadding),
                )
            },
        )
    }

    if (rootWaveController != null) {
        pullToRefreshContent(modifier)
    } else {
        GlassDistortionWaveBox(
            trigger = localWaveTrigger,
            modifier = modifier,
            style = GlassDistortionWaveStyle.VerticalDown,
            source = localWaveSourceDp,
            appearance = GlassDistortionWaveAppearance.Dark,
            enabled = enableDistortionWave,
        ) {
            pullToRefreshContent(Modifier)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LiquidGlassPullToRefreshIndicator(
    state: PullToRefreshState,
    isRefreshing: Boolean,
    isDissolvingIntoWave: Boolean,
    dissolveScale: Float,
    dissolveAlpha: Float,
    dissolveBlurDp: Float,
    onIndicatorPositioned: (Offset, IntSize) -> Unit,
    modifier: Modifier = Modifier,
) {
    val supportsBlur = remember { BlurEffect(1f, 1f).isSupported() }
    Box(
        modifier =
            modifier
                .onGloballyPositioned { coords ->
                    onIndicatorPositioned(coords.positionInWindow(), coords.size)
                }.graphicsLayer {
                    if (isDissolvingIntoWave) {
                        alpha = dissolveAlpha.coerceIn(0f, 1f)
                        scaleX = dissolveScale
                        scaleY = dissolveScale
                        translationY = PullToRefreshRestingOffset.toPx()
                        val blurPx = dissolveBlurDp.dp.toPx()
                        renderEffect =
                            if (supportsBlur && blurPx > 0.5f) {
                                BlurEffect(blurPx, blurPx, TileMode.Decal)
                            } else {
                                null
                            }
                    } else {
                        val fraction = if (isRefreshing) 1f else state.distanceFraction
                        val visible = isRefreshing || fraction > PULL_TO_REFRESH_VISIBILITY_THRESHOLD
                        alpha = if (visible) fraction.coerceIn(0f, 1f) else 0f
                        val scale = if (isRefreshing) 1f else (0.72f + 0.28f * fraction.coerceIn(0f, 1f))
                        scaleX = scale
                        scaleY = scale
                        translationY =
                            calculatePullToRefreshTranslationY(
                                distanceFraction = state.distanceFraction,
                                isRefreshing = isRefreshing,
                                restingOffsetPx = PullToRefreshRestingOffset.toPx(),
                                maxOverpullOffsetPx = PullToRefreshMaxOverpullOffset.toPx(),
                                indicatorHeightPx = size.height,
                            )
                        renderEffect = null
                    }
                },
        contentAlignment = Alignment.Center,
    ) {
        if (isDissolvingIntoWave || isRefreshing || state.distanceFraction > PULL_TO_REFRESH_VISIBILITY_THRESHOLD) {
            LiquidGlassLoadingIndicator(
                contained = true,
                progress =
                    if (isRefreshing || isDissolvingIntoWave) {
                        null
                    } else {
                        { state.distanceFraction.coerceIn(0f, 1f) }
                    },
            )
        }
    }
}

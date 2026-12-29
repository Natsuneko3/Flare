package dev.dimension.flare.ui.component

import android.animation.ValueAnimator
import android.os.Build
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** Lets a programmatic refresh capture the outgoing cards before replacing the grid. */
class RefreshRevealState internal constructor() {
    internal var pending by mutableStateOf(false)
    internal var capture: (suspend () -> Unit)? = null
}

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

internal fun hasValidWindowRect(rect: Rect): Boolean =
    !rect.isEmpty &&
        rect.left.isFinite() &&
        rect.top.isFinite() &&
        rect.right.isFinite() &&
        rect.bottom.isFinite() &&
        rect.width > 0f &&
        rect.width.isFinite() &&
        rect.height > 0f &&
        rect.height.isFinite()

internal data class RefreshRevealGuardState(
    val hasValidCaptureLayer: Boolean,
    val awaitingWaveAfterRefresh: Boolean,
    val holdingOldBeforeWave: Boolean,
    val playingDualLayerReveal: Boolean,
    val showOldSnapshot: Boolean,
    val shouldRecordLiveFrame: Boolean,
)

// Paging moves the content every frame. Only the draw layers need its exact window coordinates.
internal fun refreshPositionValidity(position: () -> Offset) =
    derivedStateOf {
        val offset = position()
        offset.x.isFinite() && offset.y.isFinite()
    }

internal fun evaluateRefreshRevealGuard(
    revealEnabled: Boolean,
    userDismissedReveal: Boolean,
    snapshotCaptureFailed: Boolean,
    isRefreshing: Boolean,
    pulled: Boolean,
    pending: Boolean,
    isPlayingWave: Boolean,
    hasValidSnapshot: Boolean,
    hasRecordedLayer: Boolean,
    captureLayerSize: IntSize,
    contentSize: IntSize,
    hasFiniteContentPosition: Boolean,
    ringBounds: Rect,
    hostBounds: Rect?,
    activePxPerPoint: Float,
    activeWaveSource: Rect?,
    activeModel: VerticalWaveModel?,
): RefreshRevealGuardState {
    val hasValidCaptureLayer =
        hasRecordedLayer &&
            captureLayerSize.width > 0 &&
            captureLayerSize.height > 0
    val hasValidContentGeometry =
        contentSize.width > 0 &&
            contentSize.height > 0 &&
            hasFiniteContentPosition
    val validHostBounds = hostBounds?.takeIf(::hasValidWindowRect)
    val hasValidHostGeometry =
        validHostBounds != null &&
            activePxPerPoint > 0f &&
            activePxPerPoint.isFinite()
    val canDualLayerReveal =
        revealEnabled &&
            !userDismissedReveal &&
            !snapshotCaptureFailed &&
            hasValidContentGeometry &&
            hasValidHostGeometry

    val hasLaunchablePendingSource =
        validHostBounds != null &&
            hasValidWindowRect(ringBounds) &&
            validHostBounds.overlaps(ringBounds)

    val awaitingWaveAfterRefresh =
        canDualLayerReveal &&
            !isRefreshing &&
            pending &&
            hasLaunchablePendingSource &&
            (hasValidSnapshot || hasValidCaptureLayer)

    val holdingOldBeforeWave = awaitingWaveAfterRefresh

    val hasValidActiveWaveModel =
        validHostBounds != null &&
            activeWaveSource != null &&
            hasValidWindowRect(activeWaveSource) &&
            validHostBounds.overlaps(activeWaveSource) &&
            activeModel != null &&
            activeModel.width > 0f &&
            activeModel.width.isFinite() &&
            activeModel.height > 0f &&
            activeModel.height.isFinite() &&
            activeModel.centerX.isFinite() &&
            activeModel.centerY.isFinite()

    val playingDualLayerReveal =
        isPlayingWave &&
            canDualLayerReveal &&
            hasValidSnapshot &&
            hasValidActiveWaveModel

    val showOldSnapshot = playingDualLayerReveal || holdingOldBeforeWave

    val shouldRecordLiveFrame =
        revealEnabled &&
            !isPlayingWave &&
            !holdingOldBeforeWave &&
            !hasValidSnapshot &&
            (pulled || isRefreshing || pending)

    return RefreshRevealGuardState(
        hasValidCaptureLayer = hasValidCaptureLayer,
        awaitingWaveAfterRefresh = awaitingWaveAfterRefresh,
        holdingOldBeforeWave = holdingOldBeforeWave,
        playingDualLayerReveal = playingDualLayerReveal,
        showOldSnapshot = showOldSnapshot,
        shouldRecordLiveFrame = shouldRecordLiveFrame,
    )
}

private suspend fun captureOldSnapshotOrNull(
    captureLayer: GraphicsLayer,
    hasRecordedLayer: Boolean,
): ImageBitmap? {
    if (
        !hasRecordedLayer ||
        captureLayer.isReleased ||
        captureLayer.size.width <= 0 ||
        captureLayer.size.height <= 0
    ) {
        return null
    }
    return try {
        captureLayer.toImageBitmap().takeIf { it.width > 0 && it.height > 0 }
    } catch (e: CancellationException) {
        throw e
    } catch (_: Throwable) {
        null
    }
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
    programmaticReveal: RefreshRevealState? = null,
) {
    val hapticFeedback = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val refreshState = rememberPullToRefreshState()
    val host = LocalRefreshWaveHost.current
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val canPlay = refreshWaveEnabled && lifecycle == Lifecycle.State.RESUMED && host != null
    val revealEnabled = canPlay && ValueAnimator.areAnimatorsEnabled()
    val pulled by remember(refreshState) {
        derivedStateOf { refreshState.distanceFraction > PULL_TO_REFRESH_VISIBILITY_THRESHOLD }
    }
    var pending by remember { mutableStateOf(false) }
    var refreshTriggerTick by remember { mutableIntStateOf(0) }
    val generation = remember { IntArray(1) }
    var isPlayingWave by remember { mutableStateOf(false) }
    var userDismissedReveal by remember { mutableStateOf(false) }
    var snapshotCaptureFailed by remember { mutableStateOf(false) }
    var ringBounds by remember { mutableStateOf(Rect.Zero) }
    var contentTopLeftInWindow by remember { mutableStateOf(Offset.Zero) }
    val hasFiniteContentPosition by remember { refreshPositionValidity { contentTopLeftInWindow } }
    var contentSize by remember { mutableStateOf(IntSize.Zero) }
    val captureLayer = rememberGraphicsLayer()
    var hasRecordedLayer by remember { mutableStateOf(false) }
    var oldSnapshot by remember { mutableStateOf<ImageBitmap?>(null) }
    val fallbackNewClipPath = remember { Path() }
    val fallbackOldClipPath = remember { Path() }

    val activeWave = host?.active
    val activeModel = host?.activeModel
    val validSnapshot = oldSnapshot?.takeIf { it.width > 0 && it.height > 0 }
    val guardState =
        evaluateRefreshRevealGuard(
            revealEnabled = revealEnabled,
            userDismissedReveal = userDismissedReveal,
            snapshotCaptureFailed = snapshotCaptureFailed,
            isRefreshing = isRefreshing,
            pulled = pulled,
            pending = pending,
            isPlayingWave = isPlayingWave,
            hasValidSnapshot = validSnapshot != null,
            hasRecordedLayer = hasRecordedLayer && !captureLayer.isReleased,
            captureLayerSize = captureLayer.size,
            contentSize = contentSize,
            hasFiniteContentPosition = hasFiniteContentPosition,
            ringBounds = ringBounds,
            hostBounds = host?.hostBounds,
            activePxPerPoint = host?.activePxPerPoint ?: 0f,
            activeWaveSource = activeWave?.source,
            activeModel = activeModel,
        )
    val hasValidCaptureLayer = guardState.hasValidCaptureLayer
    val awaitingWaveAfterRefresh = guardState.awaitingWaveAfterRefresh
    val holdingOldBeforeWave = guardState.holdingOldBeforeWave
    val playingDualLayerReveal = guardState.playingDualLayerReveal
    val showOldSnapshot = guardState.showOldSnapshot
    val shouldRecordLiveFrame = guardState.shouldRecordLiveFrame

    LaunchedEffect(revealEnabled) {
        if (!revealEnabled) {
            userDismissedReveal = false
            snapshotCaptureFailed = false
            oldSnapshot = null
            hasRecordedLayer = false
        }
    }

    // Rasterize the last live pre-completion frame right when refresh finishes so the
    // timeline stays 100% live and scrollable throughout isRefreshing == true.
    LaunchedEffect(awaitingWaveAfterRefresh, refreshTriggerTick) {
        if (awaitingWaveAfterRefresh && oldSnapshot == null) {
            val token = generation[0]
            val captured = captureOldSnapshotOrNull(captureLayer, hasRecordedLayer)
            if (generation[0] == token) {
                if (captured != null) {
                    oldSnapshot = captured
                } else {
                    snapshotCaptureFailed = true
                }
            }
        }
    }

    // A committed pull can finish from cache without a visible isRefreshing transition.
    // A partial pull only changes 'pulled'. A new pull or navigation cancels play().
    LaunchedEffect(canPlay, isRefreshing, pulled, refreshTriggerTick) {
        when {
            !canPlay -> {
                generation[0] += 1
                pending = false
                isPlayingWave = false
                userDismissedReveal = false
                snapshotCaptureFailed = false
                oldSnapshot = null
                hasRecordedLayer = false
                ringBounds = Rect.Zero
            }

            isRefreshing -> {
                generation[0] += 1
                pending = true
                userDismissedReveal = false
                snapshotCaptureFailed = false
                oldSnapshot = null
                if (isPlayingWave) {
                    isPlayingWave = false
                }
            }

            pending && !pulled -> {
                val token = generation[0]
                val source = ringBounds
                val hostBoundsSnapshot = host.hostBounds
                val canLaunchWave =
                    hasValidWindowRect(source) &&
                        hasValidWindowRect(hostBoundsSnapshot) &&
                        hostBoundsSnapshot.overlaps(source)
                try {
                    if (canLaunchWave) {
                        if (
                            revealEnabled &&
                            !userDismissedReveal &&
                            !snapshotCaptureFailed &&
                            hasRecordedLayer &&
                            !captureLayer.isReleased &&
                            oldSnapshot == null
                        ) {
                            val captured = captureOldSnapshotOrNull(captureLayer, hasRecordedLayer)
                            if (generation[0] == token) {
                                if (captured != null) {
                                    oldSnapshot = captured
                                } else {
                                    snapshotCaptureFailed = true
                                }
                            }
                        }
                        if (generation[0] == token) {
                            pending = false
                            ringBounds = Rect.Zero
                            if (ValueAnimator.areAnimatorsEnabled()) {
                                isPlayingWave = true
                                host.play(source)
                            }
                        }
                    }
                } finally {
                    isPlayingWave = false
                    if (generation[0] == token) {
                        pending = false
                        oldSnapshot = null
                        snapshotCaptureFailed = false
                        if (!pulled && !isRefreshing) {
                            hasRecordedLayer = false
                            ringBounds = Rect.Zero
                        }
                    }
                }
            }

            !pulled && !isPlayingWave -> {
                oldSnapshot = null
                snapshotCaptureFailed = false
                hasRecordedLayer = false
                ringBounds = Rect.Zero
            }
        }
    }

    val latestIsRefreshing by rememberUpdatedState(isRefreshing)
    val latestPending by rememberUpdatedState(pending)
    val latestIsPlayingWave by rememberUpdatedState(isPlayingWave)

    if (programmaticReveal != null) {
        SideEffect {
            programmaticReveal.pending = canPlay && (pending || isPlayingWave)
            programmaticReveal.capture = {
                if (revealEnabled && hasRecordedLayer && !captureLayer.isReleased && oldSnapshot == null) {
                    // Lazy items may release their child layers as soon as the new data is applied.
                    val token = generation[0]
                    val captured = captureOldSnapshotOrNull(captureLayer, hasRecordedLayer)
                    if (generation[0] == token) {
                        oldSnapshot = captured
                        snapshotCaptureFailed = captured == null
                    }
                }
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

    val newContentModifier =
        when {
            playingDualLayerReveal -> {
                val activeHost = host
                val wave = activeWave
                val model = activeModel
                if (activeHost == null || wave == null || model == null) {
                    Modifier
                } else {
                    val pxPerPoint = activeHost.activePxPerPoint
                    val hostBounds = activeHost.hostBounds
                    val shaders = activeHost.activeShaders
                    if (Build.VERSION.SDK_INT >= 33 && shaders != null) {
                        Modifier.graphicsLayer {
                            val frame = model.frame(wave.seconds.value)
                            renderEffect =
                                shaders.reveal(
                                    model = model,
                                    frame = frame,
                                    pxPerPoint = pxPerPoint,
                                    contentOffsetX = contentTopLeftInWindow.x - hostBounds.left,
                                    contentOffsetY = contentTopLeftInWindow.y - hostBounds.top,
                                    inverted = false,
                                )
                        }
                    } else {
                        Modifier.drawWithContent {
                            val frame = model.frame(wave.seconds.value)
                            when {
                                frame.time <= VerticalWaveModel.GATHER -> {
                                    return@drawWithContent
                                }

                                frame.time < VerticalWaveModel.REVEAL_END_SECONDS -> {
                                    val path =
                                        buildWaveFrontPath(
                                            model = model,
                                            frame = frame,
                                            pxPerPoint = pxPerPoint,
                                            offsetX = contentTopLeftInWindow.x - hostBounds.left,
                                            offsetY = contentTopLeftInWindow.y - hostBounds.top,
                                            path = fallbackNewClipPath,
                                        )
                                    clipPath(path) {
                                        this@drawWithContent.drawContent()
                                    }
                                }

                                else -> {
                                    drawContent()
                                }
                            }
                        }
                    }
                }
            }

            holdingOldBeforeWave -> {
                // Hold the pre-completion visual only for the brief ring-retract window after refresh finishes.
                Modifier.graphicsLayer { alpha = 0f }
            }

            shouldRecordLiveFrame -> {
                Modifier.drawWithContent {
                    if (size.width >= 1f && size.height >= 1f) {
                        captureLayer.record {
                            this@drawWithContent.drawContent()
                        }
                        hasRecordedLayer = true
                        drawLayer(captureLayer)
                    } else {
                        hasRecordedLayer = false
                        drawContent()
                    }
                }
            }

            else -> {
                Modifier
            }
        }

    val oldSnapshotModifier =
        when {
            !showOldSnapshot -> {
                Modifier
            }

            playingDualLayerReveal -> {
                val activeHost = host
                val wave = activeWave
                val model = activeModel
                if (activeHost == null || wave == null || model == null) {
                    Modifier
                } else {
                    val pxPerPoint = activeHost.activePxPerPoint
                    val hostBounds = activeHost.hostBounds
                    val shaders = activeHost.activeShaders
                    if (Build.VERSION.SDK_INT >= 33 && shaders != null) {
                        Modifier.graphicsLayer {
                            val frame = model.frame(wave.seconds.value)
                            if (frame.time >= VerticalWaveModel.REVEAL_END_SECONDS) {
                                alpha = 0f
                                renderEffect = null
                            } else {
                                alpha = 1f
                                renderEffect =
                                    shaders.reveal(
                                        model = model,
                                        frame = frame,
                                        pxPerPoint = pxPerPoint,
                                        contentOffsetX = contentTopLeftInWindow.x - hostBounds.left,
                                        contentOffsetY = contentTopLeftInWindow.y - hostBounds.top,
                                        inverted = true,
                                    )
                            }
                        }
                    } else {
                        Modifier.drawWithContent {
                            val frame = model.frame(wave.seconds.value)
                            when {
                                frame.time <= VerticalWaveModel.GATHER -> {
                                    drawContent()
                                }

                                frame.time < VerticalWaveModel.REVEAL_END_SECONDS -> {
                                    val path =
                                        buildWaveFrontPath(
                                            model = model,
                                            frame = frame,
                                            pxPerPoint = pxPerPoint,
                                            offsetX = contentTopLeftInWindow.x - hostBounds.left,
                                            offsetY = contentTopLeftInWindow.y - hostBounds.top,
                                            path = fallbackOldClipPath,
                                        )
                                    clipPath(path, clipOp = ClipOp.Difference) {
                                        this@drawWithContent.drawContent()
                                    }
                                }

                                else -> {
                                    return@drawWithContent
                                }
                            }
                        }
                    }
                }
            }

            else -> {
                Modifier
            }
        }

    PullToRefreshBox(
        isRefreshing = isRefreshing,
        onRefresh = {
            generation[0] += 1
            refreshTriggerTick += 1
            pending = canPlay
            userDismissedReveal = false
            snapshotCaptureFailed = false
            oldSnapshot = null
            onRefresh()
        },
        modifier = modifier,
        content = {
            Box(
                modifier =
                    Modifier
                        .onGloballyPositioned { coordinates ->
                            if (coordinates.isAttached) {
                                contentTopLeftInWindow = coordinates.boundsInWindow().topLeft
                                contentSize = coordinates.size
                            }
                        }.pointerInput(Unit) {
                            awaitEachGesture {
                                awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                                if (!latestIsRefreshing && (latestPending || latestIsPlayingWave)) {
                                    userDismissedReveal = true
                                    oldSnapshot = null
                                }
                            }
                        },
                contentAlignment = contentAlignment,
                propagateMinConstraints = true,
            ) {
                Box(
                    modifier = newContentModifier,
                    contentAlignment = contentAlignment,
                    propagateMinConstraints = true,
                    content = content,
                )
                if (showOldSnapshot) {
                    Canvas(modifier = Modifier.matchParentSize().then(oldSnapshotModifier)) {
                        if (validSnapshot != null) {
                            if (size.width.isFinite() && size.height.isFinite()) {
                                val dstWidth = size.width.roundToInt()
                                val dstHeight = size.height.roundToInt()
                                if (dstWidth > 0 && dstHeight > 0) {
                                    drawImage(
                                        image = validSnapshot,
                                        dstSize = IntSize(dstWidth, dstHeight),
                                    )
                                }
                            }
                        } else if (hasValidCaptureLayer && !captureLayer.isReleased) {
                            drawLayer(captureLayer)
                        }
                    }
                }
            }
        },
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
                        if (coordinates.isAttached && (isRefreshing || (!returning && state.distanceFraction >= 1f))) {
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

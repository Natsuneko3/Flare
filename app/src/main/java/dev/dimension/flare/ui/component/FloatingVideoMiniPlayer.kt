package dev.dimension.flare.ui.component

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import compose.icons.FontAwesomeIcons
import compose.icons.fontawesomeicons.Solid
import compose.icons.fontawesomeicons.solid.Expand
import compose.icons.fontawesomeicons.solid.Pause
import compose.icons.fontawesomeicons.solid.Play
import compose.icons.fontawesomeicons.solid.VolumeHigh
import compose.icons.fontawesomeicons.solid.VolumeXmark
import compose.icons.fontawesomeicons.solid.Xmark
import dev.dimension.flare.R
import dev.dimension.flare.ui.model.UiMedia
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.koin.compose.koinInject
import kotlin.math.roundToInt

internal const val FLOATING_MINI_PLAYER_WIDTH_DP = 200f
internal const val FLOATING_MINI_PLAYER_MIN_WIDTH_DP = 148f
internal const val FLOATING_MINI_PLAYER_MAX_WIDTH_DP = 380f
internal const val FLOATING_MINI_PLAYER_MIN_ASPECT_RATIO = 0.75f
internal const val FLOATING_MINI_PLAYER_MAX_ASPECT_RATIO = 16f / 9f
private const val FLOATING_MINI_PLAYER_MAX_SAFE_WIDTH_FRACTION = 0.92f
private const val FLOATING_MINI_PLAYER_MAX_SAFE_HEIGHT_FRACTION = 0.82f
private val FloatingMiniPlayerShape = RoundedCornerShape(16.dp)
private val FloatingMiniPlayerEdgeMargin = 12.dp
private val FloatingMiniPlayerBottomClearance = 84.dp
private val FloatingMiniPlayerDismissThreshold = 72.dp
internal const val FLOATING_MINI_PLAYER_CONTROLS_AUTO_HIDE_MS = 3_500L

data class FloatingVideoSession(
    val media: UiMedia.Video,
    val initialPositionMs: Long,
    val muted: Boolean,
    val onExpandToFullScreen: () -> Unit,
)

@Stable
internal class MiniPlayerControlsState {
    var controlsVisible: Boolean by mutableStateOf(true)
        private set

    var interactedOutside: Boolean by mutableStateOf(false)
        private set

    var interactionTick: Int by mutableIntStateOf(0)
        private set

    fun resetForNewSession() {
        controlsVisible = true
        interactedOutside = false
        interactionTick += 1
    }

    fun onOutsideInteraction() {
        if (controlsVisible) {
            interactedOutside = true
        }
    }

    fun onMiniPlayerTap() {
        if (!controlsVisible || interactedOutside) {
            controlsVisible = true
            interactedOutside = false
            interactionTick += 1
        } else {
            controlsVisible = false
            interactedOutside = false
        }
    }

    fun onControlAction() {
        controlsVisible = true
        interactedOutside = false
        interactionTick += 1
    }

    fun onGestureFinished() {
        if (controlsVisible) {
            interactedOutside = false
            interactionTick += 1
        }
    }

    fun onAutoHide() {
        controlsVisible = false
        interactedOutside = false
    }

    fun shouldScheduleAutoHide(
        isPaused: Boolean,
        isDragging: Boolean,
        isResizing: Boolean,
    ): Boolean = controlsVisible && !isPaused && !isDragging && !isResizing
}

@Stable
class FloatingVideoController {
    var activeSession: FloatingVideoSession? by mutableStateOf(null)
        private set

    var isMuted: Boolean by mutableStateOf(false)
        private set

    var isPaused: Boolean by mutableStateOf(false)
        private set

    var preferredWidthDp: Float by mutableFloatStateOf(FLOATING_MINI_PLAYER_WIDTH_DP)
        private set

    internal val controlsState = MiniPlayerControlsState()
    internal var miniPlayerBoundsInHost: Rect? = null
    internal var initialPositionAppliedSession: FloatingVideoSession? = null

    fun openMiniPlayer(
        media: UiMedia.Video,
        initialPositionMs: Long = 0L,
        muted: Boolean = false,
        onExpandToFullScreen: () -> Unit,
    ) {
        isMuted = muted
        isPaused = false
        initialPositionAppliedSession = null
        controlsState.resetForNewSession()
        activeSession =
            FloatingVideoSession(
                media = media,
                initialPositionMs = initialPositionMs.coerceAtLeast(0L),
                muted = muted,
                onExpandToFullScreen = onExpandToFullScreen,
            )
    }

    fun dismiss() {
        activeSession = null
        isPaused = false
        miniPlayerBoundsInHost = null
        initialPositionAppliedSession = null
        controlsState.resetForNewSession()
    }

    fun dismissIfMatching(mediaUrl: String) {
        if (activeSession?.media?.url == mediaUrl) {
            dismiss()
        }
    }

    fun toggleMute() {
        isMuted = !isMuted
        controlsState.onControlAction()
    }

    fun togglePlayPause() {
        isPaused = !isPaused
        controlsState.onControlAction()
    }

    fun updatePreferredWidthDp(widthDp: Float) {
        if (widthDp.isFinite() && widthDp > 0f) {
            preferredWidthDp = widthDp.coerceIn(120f, FLOATING_MINI_PLAYER_MAX_WIDTH_DP)
        }
    }

    fun expandToFullScreen() {
        val callback = activeSession?.onExpandToFullScreen ?: return
        dismiss()
        callback()
    }

    internal fun onHostPointerDown(positionInHost: Offset) {
        if (activeSession == null) return
        val bounds = miniPlayerBoundsInHost ?: return
        if (!bounds.contains(positionInHost)) {
            controlsState.onOutsideInteraction()
        }
    }
}

internal class FloatingVideoControllerViewModel : ViewModel() {
    val controller = FloatingVideoController()
}

val LocalFloatingVideoController: ProvidableCompositionLocal<FloatingVideoController?> =
    staticCompositionLocalOf { null }

internal data class MiniPlayerBoundsPx(
    val minX: Float,
    val maxX: Float,
    val minY: Float,
    val maxY: Float,
)

internal data class MiniPlayerFramePx(
    val widthDp: Float,
    val widthPx: Float,
    val heightPx: Float,
    val offsetX: Float,
    val offsetY: Float,
)

internal fun resolveMiniPlayerAspectRatio(aspectRatio: Float): Float =
    aspectRatio
        .takeIf { it.isFinite() && it > 0f }
        ?.coerceIn(FLOATING_MINI_PLAYER_MIN_ASPECT_RATIO, FLOATING_MINI_PLAYER_MAX_ASPECT_RATIO)
        ?: FLOATING_MINI_PLAYER_MAX_ASPECT_RATIO

internal fun calculateMiniPlayerWidthRangeDp(
    containerWidthDp: Float,
    containerHeightDp: Float,
    aspectRatio: Float,
    horizontalReservedDp: Float = FloatingMiniPlayerEdgeMargin.value * 2f,
    verticalReservedDp: Float = FloatingMiniPlayerEdgeMargin.value + FloatingMiniPlayerBottomClearance.value,
    minWidthDp: Float = FLOATING_MINI_PLAYER_MIN_WIDTH_DP,
    maxWidthCapDp: Float = FLOATING_MINI_PLAYER_MAX_WIDTH_DP,
): ClosedFloatingPointRange<Float> {
    val clampedRatio = resolveMiniPlayerAspectRatio(aspectRatio)
    val availableWidthDp = (containerWidthDp - horizontalReservedDp).coerceAtLeast(120f)
    val availableHeightDp = (containerHeightDp - verticalReservedDp).coerceAtLeast(120f)
    val maxByWidth = availableWidthDp * FLOATING_MINI_PLAYER_MAX_SAFE_WIDTH_FRACTION
    val maxByHeight = availableHeightDp * FLOATING_MINI_PLAYER_MAX_SAFE_HEIGHT_FRACTION * clampedRatio
    val rawMax = minOf(maxWidthCapDp, maxByWidth, maxByHeight).coerceAtLeast(120f)
    val resolvedMin = minOf(minWidthDp.coerceAtLeast(120f), rawMax)
    val resolvedMax = maxOf(resolvedMin, rawMax)
    return resolvedMin..resolvedMax
}

internal fun resolveMiniPlayerSizeDp(
    aspectRatio: Float,
    widthDp: Float = FLOATING_MINI_PLAYER_WIDTH_DP,
    widthRangeDp: ClosedFloatingPointRange<Float>? = null,
): Pair<Float, Float> {
    val safeWidth =
        if (widthRangeDp != null) {
            widthDp.coerceIn(widthRangeDp.start, widthRangeDp.endInclusive)
        } else {
            widthDp.coerceAtLeast(120f)
        }
    val clampedRatio = resolveMiniPlayerAspectRatio(aspectRatio)
    return safeWidth to (safeWidth / clampedRatio)
}

internal fun calculateMiniPlayerBoundsPx(
    containerWidthPx: Float,
    containerHeightPx: Float,
    playerWidthPx: Float,
    playerHeightPx: Float,
    leftInsetPx: Float,
    rightInsetPx: Float,
    topInsetPx: Float,
    bottomInsetPx: Float,
    edgeMarginPx: Float,
    bottomClearancePx: Float,
): MiniPlayerBoundsPx {
    val minX = leftInsetPx + edgeMarginPx
    val maxX = (containerWidthPx - rightInsetPx - edgeMarginPx - playerWidthPx).coerceAtLeast(minX)
    val minY = topInsetPx + edgeMarginPx
    val maxY = (containerHeightPx - bottomInsetPx - bottomClearancePx - playerHeightPx).coerceAtLeast(minY)
    return MiniPlayerBoundsPx(
        minX = minX,
        maxX = maxX,
        minY = minY,
        maxY = maxY,
    )
}

internal fun calculatePinchResizedMiniPlayerFrame(
    currentWidthDp: Float,
    currentOffsetX: Float,
    currentOffsetY: Float,
    zoomChange: Float,
    panX: Float,
    panY: Float,
    centroidLocalX: Float,
    centroidLocalY: Float,
    aspectRatio: Float,
    widthRangeDp: ClosedFloatingPointRange<Float>,
    densityScale: Float,
    containerWidthPx: Float,
    containerHeightPx: Float,
    leftInsetPx: Float,
    rightInsetPx: Float,
    topInsetPx: Float,
    bottomInsetPx: Float,
    edgeMarginPx: Float,
    bottomClearancePx: Float,
): MiniPlayerFramePx {
    val safeDensity = densityScale.takeIf { it.isFinite() && it > 0f } ?: 1f
    val safeZoom = zoomChange.takeIf { it.isFinite() && it > 0f }?.coerceIn(0.5f, 2.0f) ?: 1f
    val (oldWidthDp, oldHeightDp) = resolveMiniPlayerSizeDp(aspectRatio, currentWidthDp, widthRangeDp)
    val oldWidthPx = oldWidthDp * safeDensity
    val oldHeightPx = oldHeightDp * safeDensity

    val (newWidthDp, newHeightDp) =
        resolveMiniPlayerSizeDp(
            aspectRatio = aspectRatio,
            widthDp = oldWidthDp * safeZoom,
            widthRangeDp = widthRangeDp,
        )
    val newWidthPx = newWidthDp * safeDensity
    val newHeightPx = newHeightDp * safeDensity

    val anchorX = if (oldWidthPx > 0f) (centroidLocalX / oldWidthPx).coerceIn(0f, 1f) else 0.5f
    val anchorY = if (oldHeightPx > 0f) (centroidLocalY / oldHeightPx).coerceIn(0f, 1f) else 0.5f

    val rawOffsetX = currentOffsetX + panX - (newWidthPx - oldWidthPx) * anchorX
    val rawOffsetY = currentOffsetY + panY - (newHeightPx - oldHeightPx) * anchorY

    val bounds =
        calculateMiniPlayerBoundsPx(
            containerWidthPx = containerWidthPx,
            containerHeightPx = containerHeightPx,
            playerWidthPx = newWidthPx,
            playerHeightPx = newHeightPx,
            leftInsetPx = leftInsetPx,
            rightInsetPx = rightInsetPx,
            topInsetPx = topInsetPx,
            bottomInsetPx = bottomInsetPx,
            edgeMarginPx = edgeMarginPx,
            bottomClearancePx = bottomClearancePx,
        )

    return MiniPlayerFramePx(
        widthDp = newWidthDp,
        widthPx = newWidthPx,
        heightPx = newHeightPx,
        offsetX = rawOffsetX.coerceIn(bounds.minX, bounds.maxX),
        offsetY = rawOffsetY.coerceIn(bounds.minY, bounds.maxY),
    )
}

internal fun calculateHandleResizedMiniPlayerFrame(
    startWidthDp: Float,
    startOffsetX: Float,
    startOffsetY: Float,
    totalDragDxPx: Float,
    anchorEndEdge: Boolean,
    aspectRatio: Float,
    widthRangeDp: ClosedFloatingPointRange<Float>,
    densityScale: Float,
    containerWidthPx: Float,
    containerHeightPx: Float,
    leftInsetPx: Float,
    rightInsetPx: Float,
    topInsetPx: Float,
    bottomInsetPx: Float,
    edgeMarginPx: Float,
    bottomClearancePx: Float,
): MiniPlayerFramePx {
    val safeDensity = densityScale.takeIf { it.isFinite() && it > 0f } ?: 1f
    val (resolvedStartWidthDp, _) = resolveMiniPlayerSizeDp(aspectRatio, startWidthDp, widthRangeDp)
    val startWidthPx = resolvedStartWidthDp * safeDensity
    val startRightPx = startOffsetX + startWidthPx

    val widthDeltaPx = if (anchorEndEdge) -totalDragDxPx else totalDragDxPx
    val targetWidthDp = resolvedStartWidthDp + (widthDeltaPx / safeDensity)
    val (newWidthDp, newHeightDp) =
        resolveMiniPlayerSizeDp(
            aspectRatio = aspectRatio,
            widthDp = targetWidthDp,
            widthRangeDp = widthRangeDp,
        )
    val newWidthPx = newWidthDp * safeDensity
    val newHeightPx = newHeightDp * safeDensity

    val bounds =
        calculateMiniPlayerBoundsPx(
            containerWidthPx = containerWidthPx,
            containerHeightPx = containerHeightPx,
            playerWidthPx = newWidthPx,
            playerHeightPx = newHeightPx,
            leftInsetPx = leftInsetPx,
            rightInsetPx = rightInsetPx,
            topInsetPx = topInsetPx,
            bottomInsetPx = bottomInsetPx,
            edgeMarginPx = edgeMarginPx,
            bottomClearancePx = bottomClearancePx,
        )

    val rawOffsetX = if (anchorEndEdge) startRightPx - newWidthPx else startOffsetX
    return MiniPlayerFramePx(
        widthDp = newWidthDp,
        widthPx = newWidthPx,
        heightPx = newHeightPx,
        offsetX = rawOffsetX.coerceIn(bounds.minX, bounds.maxX),
        offsetY = startOffsetY.coerceIn(bounds.minY, bounds.maxY),
    )
}

internal fun calculateMiniPlayerSnapPosition(
    currentX: Float,
    currentY: Float,
    containerWidth: Float,
    playerWidth: Float,
    minX: Float,
    maxX: Float,
    minY: Float,
    maxY: Float,
): Pair<Float, Float> {
    val safeMaxX = maxOf(minX, maxX)
    val safeMaxY = maxOf(minY, maxY)
    val centerX = currentX + playerWidth / 2f
    val snappedX = if (centerX < containerWidth / 2f) minX else safeMaxX
    val clampedY = currentY.coerceIn(minY, safeMaxY)
    return snappedX to clampedY
}

internal fun shouldDismissMiniPlayerOnDragEnd(
    currentX: Float,
    currentY: Float,
    containerWidth: Float,
    playerWidth: Float,
    minY: Float,
    totalDragX: Float,
    totalDragY: Float,
    dismissThresholdPx: Float,
): Boolean {
    val threshold = dismissThresholdPx.coerceAtLeast(1f)
    val swipedUpOut = currentY < minY - threshold * 0.65f && totalDragY < -threshold
    val swipedLeftOut = currentX < -playerWidth * 0.35f && totalDragX < -threshold
    val swipedRightOut = currentX + playerWidth > containerWidth + playerWidth * 0.35f && totalDragX > threshold
    return swipedUpOut || swipedLeftOut || swipedRightOut
}

internal val PictureInPictureIcon: ImageVector by lazy {
    ImageVector
        .Builder(
            name = "PictureInPictureAlt",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            path(
                fill = null,
                stroke = SolidColor(Color.White),
                strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(3f, 7f)
                curveTo(3f, 5.895f, 3.895f, 5f, 5f, 5f)
                horizontalLineTo(19f)
                curveTo(20.105f, 5f, 21f, 5.895f, 21f, 7f)
                verticalLineTo(17f)
                curveTo(21f, 18.105f, 20.105f, 19f, 19f, 19f)
                horizontalLineTo(5f)
                curveTo(3.895f, 19f, 3f, 18.105f, 3f, 17f)
                close()
            }
            path(
                fill = SolidColor(Color.White),
            ) {
                moveTo(12f, 11.5f)
                curveTo(12f, 10.948f, 12.448f, 10.5f, 13f, 10.5f)
                horizontalLineTo(18f)
                curveTo(18.552f, 10.5f, 19f, 10.948f, 19f, 11.5f)
                verticalLineTo(15.5f)
                curveTo(19f, 16.052f, 18.552f, 16.5f, 18f, 16.5f)
                horizontalLineTo(13f)
                curveTo(12.448f, 16.5f, 12f, 16.052f, 12f, 15.5f)
                close()
            }
        }.build()
}

private val MiniPlayerResizeNeswIcon: ImageVector by lazy {
    ImageVector
        .Builder(
            name = "MiniPlayerResizeNesw",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            path(
                fill = null,
                stroke = SolidColor(Color.White),
                strokeLineWidth = 2.2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(14f, 5f)
                horizontalLineTo(19f)
                verticalLineTo(10f)
                moveTo(19f, 5f)
                lineTo(5f, 19f)
                moveTo(10f, 19f)
                horizontalLineTo(5f)
                verticalLineTo(14f)
            }
        }.build()
}

private val MiniPlayerResizeNwseIcon: ImageVector by lazy {
    ImageVector
        .Builder(
            name = "MiniPlayerResizeNwse",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            path(
                fill = null,
                stroke = SolidColor(Color.White),
                strokeLineWidth = 2.2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(10f, 5f)
                horizontalLineTo(5f)
                verticalLineTo(10f)
                moveTo(5f, 5f)
                lineTo(19f, 19f)
                moveTo(14f, 19f)
                horizontalLineTo(19f)
                verticalLineTo(14f)
            }
        }.build()
}

@Composable
private fun rememberFloatingVideoController(): FloatingVideoController {
    val owner = LocalViewModelStoreOwner.current
    return if (owner != null) {
        viewModel<FloatingVideoControllerViewModel>(viewModelStoreOwner = owner).controller
    } else {
        remember { FloatingVideoController() }
    }
}

@Composable
fun FloatingVideoMiniPlayerHost(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val controller = rememberFloatingVideoController()
    CompositionLocalProvider(LocalFloatingVideoController provides controller) {
        Box(
            modifier =
                modifier
                    .fillMaxSize()
                    .pointerInput(controller) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                            controller.onHostPointerDown(down.position)
                        }
                    },
        ) {
            content()
            FloatingVideoMiniPlayerOverlay(
                controller = controller,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

@Composable
private fun FloatingVideoMiniPlayerOverlay(
    controller: FloatingVideoController,
    modifier: Modifier = Modifier,
    surfaceBindingManager: SurfaceBindingManager = koinInject(),
) {
    val session = controller.activeSession ?: return
    val controlsState = controller.controlsState
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val windowInfo = LocalWindowInfo.current
    val systemBarPadding = WindowInsets.systemBars.asPaddingValues()
    val scope = rememberCoroutineScope()

    LaunchedEffect(windowInfo.isWindowFocused) {
        if (!windowInfo.isWindowFocused) {
            controlsState.onOutsideInteraction()
        }
    }

    LaunchedEffect(session) {
        if (controller.initialPositionAppliedSession !== session) {
            controller.initialPositionAppliedSession = session
            surfaceBindingManager.rememberPlaybackPosition(session.media.url, session.initialPositionMs)
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            controller.miniPlayerBoundsInHost = null
        }
    }

    BoxWithConstraints(modifier = modifier) {
        val containerWidthPx = constraints.maxWidth.toFloat()
        val containerHeightPx = constraints.maxHeight.toFloat()
        val containerWidthDp = with(density) { constraints.maxWidth.toDp().value }
        val containerHeightDp = with(density) { constraints.maxHeight.toDp().value }

        val leftInsetDp = systemBarPadding.calculateLeftPadding(layoutDirection).value
        val rightInsetDp = systemBarPadding.calculateRightPadding(layoutDirection).value
        val topInsetDp = systemBarPadding.calculateTopPadding().value
        val bottomInsetDp = systemBarPadding.calculateBottomPadding().value

        val widthRangeDp =
            remember(
                containerWidthDp,
                containerHeightDp,
                session.media.aspectRatio,
                leftInsetDp,
                rightInsetDp,
                topInsetDp,
                bottomInsetDp,
            ) {
                calculateMiniPlayerWidthRangeDp(
                    containerWidthDp = containerWidthDp,
                    containerHeightDp = containerHeightDp,
                    aspectRatio = session.media.aspectRatio,
                    horizontalReservedDp = leftInsetDp + rightInsetDp + FloatingMiniPlayerEdgeMargin.value * 2f,
                    verticalReservedDp =
                        topInsetDp + bottomInsetDp + FloatingMiniPlayerEdgeMargin.value + FloatingMiniPlayerBottomClearance.value,
                )
            }

        val (widthDp, heightDp) =
            resolveMiniPlayerSizeDp(
                aspectRatio = session.media.aspectRatio,
                widthDp = controller.preferredWidthDp,
                widthRangeDp = widthRangeDp,
            )

        val playerWidthPx = with(density) { widthDp.dp.toPx() }
        val playerHeightPx = with(density) { heightDp.dp.toPx() }
        val edgeMarginPx = with(density) { FloatingMiniPlayerEdgeMargin.toPx() }
        val bottomClearancePx = with(density) { FloatingMiniPlayerBottomClearance.toPx() }
        val dismissThresholdPx = with(density) { FloatingMiniPlayerDismissThreshold.toPx() }

        val leftInsetPx = with(density) { leftInsetDp.dp.toPx() }
        val rightInsetPx = with(density) { rightInsetDp.dp.toPx() }
        val topInsetPx = with(density) { topInsetDp.dp.toPx() }
        val bottomInsetPx = with(density) { bottomInsetDp.dp.toPx() }

        val bounds =
            calculateMiniPlayerBoundsPx(
                containerWidthPx = containerWidthPx,
                containerHeightPx = containerHeightPx,
                playerWidthPx = playerWidthPx,
                playerHeightPx = playerHeightPx,
                leftInsetPx = leftInsetPx,
                rightInsetPx = rightInsetPx,
                topInsetPx = topInsetPx,
                bottomInsetPx = bottomInsetPx,
                edgeMarginPx = edgeMarginPx,
                bottomClearancePx = bottomClearancePx,
            )

        val offsetX = remember { Animatable(bounds.maxX) }
        val offsetY = remember { Animatable(bounds.maxY) }
        var initialized by remember { mutableStateOf(false) }
        var isDragging by remember { mutableStateOf(false) }
        var isResizing by remember { mutableStateOf(false) }
        var handleAtStartEdge by remember { mutableStateOf(true) }

        SideEffect {
            controller.miniPlayerBoundsInHost =
                Rect(
                    left = offsetX.value,
                    top = offsetY.value,
                    right = offsetX.value + playerWidthPx,
                    bottom = offsetY.value + playerHeightPx,
                )
            if (!isDragging && !isResizing) {
                handleAtStartEdge = (offsetX.value + playerWidthPx / 2f) >= containerWidthPx / 2f
            }
        }

        LaunchedEffect(bounds.minX, bounds.maxX, bounds.minY, bounds.maxY) {
            if (!initialized) {
                offsetX.snapTo(bounds.maxX)
                offsetY.snapTo(bounds.maxY)
                initialized = true
            } else if (!isDragging && !isResizing) {
                val (snappedX, clampedY) =
                    calculateMiniPlayerSnapPosition(
                        currentX = offsetX.value,
                        currentY = offsetY.value,
                        containerWidth = containerWidthPx,
                        playerWidth = playerWidthPx,
                        minX = bounds.minX,
                        maxX = bounds.maxX,
                        minY = bounds.minY,
                        maxY = bounds.maxY,
                    )
                offsetX.snapTo(snappedX)
                offsetY.snapTo(clampedY)
            }
        }

        LaunchedEffect(
            controlsState.controlsVisible,
            controlsState.interactionTick,
            controller.isPaused,
            isDragging,
            isResizing,
        ) {
            if (controlsState.shouldScheduleAutoHide(controller.isPaused, isDragging, isResizing)) {
                delay(FLOATING_MINI_PLAYER_CONTROLS_AUTO_HIDE_MS)
                controlsState.onAutoHide()
            }
        }

        val activePlayer = surfaceBindingManager.playerFor(session.media)
        LaunchedEffect(activePlayer, controller.isPaused) {
            activePlayer?.let { player ->
                if (controller.isPaused) {
                    player.pause()
                } else {
                    player.play()
                }
            }
        }

        fun animateSnapToEdge(
            currentWidthPxSnapshot: Float,
            currentBounds: MiniPlayerBoundsPx,
        ) {
            val (snappedX, clampedY) =
                calculateMiniPlayerSnapPosition(
                    currentX = offsetX.value,
                    currentY = offsetY.value,
                    containerWidth = containerWidthPx,
                    playerWidth = currentWidthPxSnapshot,
                    minX = currentBounds.minX,
                    maxX = currentBounds.maxX,
                    minY = currentBounds.minY,
                    maxY = currentBounds.maxY,
                )
            scope.launch {
                launch {
                    offsetX.animateTo(
                        snappedX,
                        spring(
                            dampingRatio = Spring.DampingRatioMediumBouncy,
                            stiffness = Spring.StiffnessMedium,
                        ),
                    )
                }
                launch {
                    offsetY.animateTo(
                        clampedY,
                        spring(
                            dampingRatio = Spring.DampingRatioNoBouncy,
                            stiffness = Spring.StiffnessMedium,
                        ),
                    )
                }
            }
        }

        var dragGestureTotalX by remember { mutableFloatStateOf(0f) }
        var dragGestureTotalY by remember { mutableFloatStateOf(0f) }
        var handleResizeStartWidthDp by remember { mutableFloatStateOf(widthDp) }
        var handleResizeStartOffsetX by remember { mutableFloatStateOf(0f) }
        var handleResizeStartOffsetY by remember { mutableFloatStateOf(0f) }
        var handleResizeTotalDxPx by remember { mutableFloatStateOf(0f) }
        var handleResizeAnchorEnd by remember { mutableStateOf(true) }

        val compactControls = widthDp < 176f
        val controlButtonSize = if (compactControls) 28.dp else 32.dp
        val controlIconSize = if (compactControls) 12.5.dp else 14.dp
        val overlayPadding = if (compactControls) 6.dp else 8.dp
        val bottomControlSpacing = if (compactControls) 6.dp else 10.dp

        MediaViewerPlayback {
            MediaViewerSelection(listOf(session.media.url), 0)
            Box(
                modifier =
                    Modifier
                        .offset { IntOffset(offsetX.value.roundToInt(), offsetY.value.roundToInt()) }
                        .size(width = widthDp.dp, height = heightDp.dp)
                        .shadow(
                            elevation = 12.dp,
                            shape = FloatingMiniPlayerShape,
                            clip = false,
                        ).clip(FloatingMiniPlayerShape)
                        .background(Color.Black)
                        .border(
                            width = 1.dp,
                            color = Color.White.copy(alpha = 0.28f),
                            shape = FloatingMiniPlayerShape,
                        ).testTag("floating_mini_player_card"),
            ) {
                VideoPlayer(
                    media = session.media,
                    contentDescription = session.media.accessibleDescription(),
                    modifier = Modifier.fillMaxSize(),
                    muted = controller.isMuted,
                    showControls = false,
                    keepScreenOn = !controller.isPaused,
                    aspectRatio = session.media.aspectRatio,
                    contentScale = ContentScale.Crop,
                    autoPlay = true,
                )

                GlassVoiceWaveGlow(
                    active = !controller.isPaused && !controller.isMuted,
                    level = 0.28f,
                    height = 36.dp,
                    modifier =
                        Modifier
                            .fillMaxSize()
                            .miniPlayerSurfaceGestures(
                                key = session.media.url,
                                onTap = {
                                    controlsState.onMiniPlayerTap()
                                },
                                onDragStart = {
                                    isDragging = true
                                    dragGestureTotalX = 0f
                                    dragGestureTotalY = 0f
                                },
                                onDrag = { dragAmount ->
                                    dragGestureTotalX += dragAmount.x
                                    dragGestureTotalY += dragAmount.y
                                    scope.launch(start = CoroutineStart.UNDISPATCHED) {
                                        offsetX.snapTo(offsetX.value + dragAmount.x)
                                        offsetY.snapTo(offsetY.value + dragAmount.y)
                                    }
                                },
                                onDragCancel = {
                                    isDragging = false
                                    dragGestureTotalX = 0f
                                    dragGestureTotalY = 0f
                                    controlsState.onGestureFinished()
                                    animateSnapToEdge(playerWidthPx, bounds)
                                },
                                onDragEnd = {
                                    isDragging = false
                                    val totalX = dragGestureTotalX
                                    val totalY = dragGestureTotalY
                                    dragGestureTotalX = 0f
                                    dragGestureTotalY = 0f
                                    if (
                                        shouldDismissMiniPlayerOnDragEnd(
                                            currentX = offsetX.value,
                                            currentY = offsetY.value,
                                            containerWidth = containerWidthPx,
                                            playerWidth = playerWidthPx,
                                            minY = bounds.minY,
                                            totalDragX = totalX,
                                            totalDragY = totalY,
                                            dismissThresholdPx = dismissThresholdPx,
                                        )
                                    ) {
                                        activePlayer?.pause()
                                        controller.dismiss()
                                    } else {
                                        controlsState.onGestureFinished()
                                        animateSnapToEdge(playerWidthPx, bounds)
                                    }
                                },
                                onDragToPinch = {
                                    isDragging = false
                                    dragGestureTotalX = 0f
                                    dragGestureTotalY = 0f
                                },
                                onPinchStart = {
                                    isResizing = true
                                },
                                onPinch = { zoom, pan, centroid ->
                                    val nextFrame =
                                        calculatePinchResizedMiniPlayerFrame(
                                            currentWidthDp = controller.preferredWidthDp,
                                            currentOffsetX = offsetX.value,
                                            currentOffsetY = offsetY.value,
                                            zoomChange = zoom,
                                            panX = pan.x,
                                            panY = pan.y,
                                            centroidLocalX = centroid.x,
                                            centroidLocalY = centroid.y,
                                            aspectRatio = session.media.aspectRatio,
                                            widthRangeDp = widthRangeDp,
                                            densityScale = density.density,
                                            containerWidthPx = containerWidthPx,
                                            containerHeightPx = containerHeightPx,
                                            leftInsetPx = leftInsetPx,
                                            rightInsetPx = rightInsetPx,
                                            topInsetPx = topInsetPx,
                                            bottomInsetPx = bottomInsetPx,
                                            edgeMarginPx = edgeMarginPx,
                                            bottomClearancePx = bottomClearancePx,
                                        )
                                    controller.updatePreferredWidthDp(nextFrame.widthDp)
                                    scope.launch(start = CoroutineStart.UNDISPATCHED) {
                                        offsetX.snapTo(nextFrame.offsetX)
                                        offsetY.snapTo(nextFrame.offsetY)
                                    }
                                },
                                onPinchEnd = {
                                    isResizing = false
                                    controlsState.onGestureFinished()
                                    val latestSize =
                                        resolveMiniPlayerSizeDp(session.media.aspectRatio, controller.preferredWidthDp, widthRangeDp)
                                    val latestWidthPx = with(density) { latestSize.first.dp.toPx() }
                                    val latestHeightPx = with(density) { latestSize.second.dp.toPx() }
                                    val latestBounds =
                                        calculateMiniPlayerBoundsPx(
                                            containerWidthPx = containerWidthPx,
                                            containerHeightPx = containerHeightPx,
                                            playerWidthPx = latestWidthPx,
                                            playerHeightPx = latestHeightPx,
                                            leftInsetPx = leftInsetPx,
                                            rightInsetPx = rightInsetPx,
                                            topInsetPx = topInsetPx,
                                            bottomInsetPx = bottomInsetPx,
                                            edgeMarginPx = edgeMarginPx,
                                            bottomClearancePx = bottomClearancePx,
                                        )
                                    animateSnapToEdge(latestWidthPx, latestBounds)
                                },
                            ),
                ) {
                    AnimatedVisibility(
                        visible = controlsState.controlsVisible,
                        enter = fadeIn(),
                        exit = fadeOut(),
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        Box(
                            modifier =
                                Modifier
                                    .fillMaxSize()
                                    .background(
                                        Brush.verticalGradient(
                                            colors =
                                                listOf(
                                                    Color.Black.copy(alpha = 0.56f),
                                                    Color.Black.copy(alpha = 0.22f),
                                                    Color.Black.copy(alpha = 0.62f),
                                                ),
                                        ),
                                    ).padding(overlayPadding),
                        ) {
                            Row(
                                modifier = Modifier.align(Alignment.TopEnd),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                MiniPlayerGlassButton(
                                    icon = FontAwesomeIcons.Solid.Expand,
                                    contentDescription = stringResource(R.string.media_mini_player_expand),
                                    buttonSize = controlButtonSize,
                                    iconSize = controlIconSize,
                                    modifier = Modifier.testTag("floating_mini_player_expand"),
                                    onClick = {
                                        activePlayer?.let { player ->
                                            surfaceBindingManager.rememberPlaybackPosition(
                                                session.media.url,
                                                player.currentPosition.coerceAtLeast(0L),
                                            )
                                        }
                                        controller.expandToFullScreen()
                                    },
                                )
                                MiniPlayerGlassButton(
                                    icon = FontAwesomeIcons.Solid.Xmark,
                                    contentDescription = stringResource(R.string.media_mini_player_close),
                                    buttonSize = controlButtonSize,
                                    iconSize = controlIconSize,
                                    modifier = Modifier.testTag("floating_mini_player_close"),
                                    onClick = {
                                        activePlayer?.pause()
                                        controller.dismiss()
                                    },
                                )
                            }

                            Row(
                                modifier = Modifier.align(Alignment.BottomCenter),
                                horizontalArrangement = Arrangement.spacedBy(bottomControlSpacing),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                MiniPlayerGlassButton(
                                    icon =
                                        if (controller.isPaused) {
                                            FontAwesomeIcons.Solid.Play
                                        } else {
                                            FontAwesomeIcons.Solid.Pause
                                        },
                                    contentDescription =
                                        stringResource(
                                            if (controller.isPaused) {
                                                R.string.media_play
                                            } else {
                                                R.string.media_pause
                                            },
                                        ),
                                    buttonSize = controlButtonSize,
                                    iconSize = controlIconSize,
                                    modifier = Modifier.testTag("floating_mini_player_play_pause"),
                                    onClick = {
                                        controller.togglePlayPause()
                                    },
                                )
                                MiniPlayerGlassButton(
                                    icon =
                                        if (controller.isMuted) {
                                            FontAwesomeIcons.Solid.VolumeXmark
                                        } else {
                                            FontAwesomeIcons.Solid.VolumeHigh
                                        },
                                    contentDescription =
                                        stringResource(
                                            if (controller.isMuted) {
                                                R.string.media_unmute
                                            } else {
                                                R.string.media_mute
                                            },
                                        ),
                                    buttonSize = controlButtonSize,
                                    iconSize = controlIconSize,
                                    modifier = Modifier.testTag("floating_mini_player_mute"),
                                    onClick = {
                                        controller.toggleMute()
                                    },
                                )
                            }

                            MiniPlayerResizeHandle(
                                icon = if (handleAtStartEdge) MiniPlayerResizeNeswIcon else MiniPlayerResizeNwseIcon,
                                contentDescription = stringResource(R.string.media_mini_player_resize),
                                buttonSize = controlButtonSize,
                                iconSize = controlIconSize,
                                modifier =
                                    Modifier
                                        .align(if (handleAtStartEdge) Alignment.BottomStart else Alignment.BottomEnd)
                                        .testTag("floating_mini_player_resize_handle"),
                                onResizeStart = {
                                    isResizing = true
                                    handleResizeStartWidthDp = widthDp
                                    handleResizeStartOffsetX = offsetX.value
                                    handleResizeStartOffsetY = offsetY.value
                                    handleResizeTotalDxPx = 0f
                                    handleResizeAnchorEnd = handleAtStartEdge
                                    controlsState.onControlAction()
                                },
                                onResizeDrag = { dragDelta ->
                                    handleResizeTotalDxPx += dragDelta.x
                                    val nextFrame =
                                        calculateHandleResizedMiniPlayerFrame(
                                            startWidthDp = handleResizeStartWidthDp,
                                            startOffsetX = handleResizeStartOffsetX,
                                            startOffsetY = handleResizeStartOffsetY,
                                            totalDragDxPx = handleResizeTotalDxPx,
                                            anchorEndEdge = handleResizeAnchorEnd,
                                            aspectRatio = session.media.aspectRatio,
                                            widthRangeDp = widthRangeDp,
                                            densityScale = density.density,
                                            containerWidthPx = containerWidthPx,
                                            containerHeightPx = containerHeightPx,
                                            leftInsetPx = leftInsetPx,
                                            rightInsetPx = rightInsetPx,
                                            topInsetPx = topInsetPx,
                                            bottomInsetPx = bottomInsetPx,
                                            edgeMarginPx = edgeMarginPx,
                                            bottomClearancePx = bottomClearancePx,
                                        )
                                    controller.updatePreferredWidthDp(nextFrame.widthDp)
                                    scope.launch(start = CoroutineStart.UNDISPATCHED) {
                                        offsetX.snapTo(nextFrame.offsetX)
                                        offsetY.snapTo(nextFrame.offsetY)
                                    }
                                },
                                onResizeEnd = {
                                    isResizing = false
                                    controlsState.onGestureFinished()
                                    val latestSize =
                                        resolveMiniPlayerSizeDp(session.media.aspectRatio, controller.preferredWidthDp, widthRangeDp)
                                    val latestWidthPx = with(density) { latestSize.first.dp.toPx() }
                                    val latestHeightPx = with(density) { latestSize.second.dp.toPx() }
                                    val latestBounds =
                                        calculateMiniPlayerBoundsPx(
                                            containerWidthPx = containerWidthPx,
                                            containerHeightPx = containerHeightPx,
                                            playerWidthPx = latestWidthPx,
                                            playerHeightPx = latestHeightPx,
                                            leftInsetPx = leftInsetPx,
                                            rightInsetPx = rightInsetPx,
                                            topInsetPx = topInsetPx,
                                            bottomInsetPx = bottomInsetPx,
                                            edgeMarginPx = edgeMarginPx,
                                            bottomClearancePx = bottomClearancePx,
                                        )
                                    animateSnapToEdge(latestWidthPx, latestBounds)
                                },
                                onResizeYieldToPinch = {
                                    controlsState.onGestureFinished()
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

private enum class MiniPlayerGestureMode {
    PendingTapOrDrag,
    ChildClaimedSinglePointer,
    Dragging,
    Pinching,
}

@Composable
private fun Modifier.miniPlayerSurfaceGestures(
    key: Any?,
    onTap: () -> Unit,
    onDragStart: () -> Unit,
    onDrag: (Offset) -> Unit,
    onDragCancel: () -> Unit,
    onDragEnd: () -> Unit,
    onDragToPinch: () -> Unit,
    onPinchStart: () -> Unit,
    onPinch: (zoom: Float, pan: Offset, centroid: Offset) -> Unit,
    onPinchEnd: () -> Unit,
): Modifier {
    val latestOnTap by rememberUpdatedState(onTap)
    val latestOnDragStart by rememberUpdatedState(onDragStart)
    val latestOnDrag by rememberUpdatedState(onDrag)
    val latestOnDragCancel by rememberUpdatedState(onDragCancel)
    val latestOnDragEnd by rememberUpdatedState(onDragEnd)
    val latestOnDragToPinch by rememberUpdatedState(onDragToPinch)
    val latestOnPinchStart by rememberUpdatedState(onPinchStart)
    val latestOnPinch by rememberUpdatedState(onPinch)
    val latestOnPinchEnd by rememberUpdatedState(onPinchEnd)

    return pointerInput(key) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Main)
            var mode =
                if (down.isConsumed) {
                    MiniPlayerGestureMode.ChildClaimedSinglePointer
                } else {
                    down.consume()
                    MiniPlayerGestureMode.PendingTapOrDrag
                }
            val primaryPointerId: PointerId = down.id
            var accumulatedMove = Offset.Zero
            var settled = false

            try {
                while (true) {
                    val initialEvent = awaitPointerEvent(PointerEventPass.Initial)
                    val initialPressed = initialEvent.changes.filter { it.pressed }

                    if (initialPressed.size >= 2 || mode == MiniPlayerGestureMode.Pinching) {
                        if (mode != MiniPlayerGestureMode.Pinching) {
                            if (mode == MiniPlayerGestureMode.Dragging) {
                                latestOnDragToPinch()
                            }
                            mode = MiniPlayerGestureMode.Pinching
                            latestOnPinchStart()
                        }
                        if (initialPressed.size >= 2) {
                            val zoom = initialEvent.calculateZoom()
                            val pan = initialEvent.calculatePan()
                            val centroid = initialEvent.calculateCentroid(useCurrent = false)
                            if (zoom.isFinite() && zoom > 0f && centroid != Offset.Unspecified) {
                                latestOnPinch(zoom, pan, centroid)
                            }
                        } else if (initialPressed.size == 1) {
                            val pan = initialEvent.calculatePan()
                            if (pan != Offset.Zero) {
                                latestOnPinch(1f, pan, initialPressed.first().previousPosition)
                            }
                        }
                        initialEvent.changes.forEach { it.consume() }
                        awaitPointerEvent(PointerEventPass.Main)
                        if (initialPressed.isEmpty()) {
                            settled = true
                            latestOnPinchEnd()
                            break
                        }
                        continue
                    }

                    val mainEvent = awaitPointerEvent(PointerEventPass.Main)
                    val anyPressed = mainEvent.changes.any { it.pressed }

                    when (mode) {
                        MiniPlayerGestureMode.ChildClaimedSinglePointer -> {
                            if (!anyPressed) {
                                settled = true
                                break
                            }
                        }

                        MiniPlayerGestureMode.PendingTapOrDrag -> {
                            val primaryChange =
                                mainEvent.changes.firstOrNull { it.id == primaryPointerId }
                                    ?: mainEvent.changes.firstOrNull()
                            if (primaryChange == null || primaryChange.isConsumed) {
                                if (!anyPressed) {
                                    settled = true
                                    break
                                }
                            } else if (!primaryChange.pressed) {
                                primaryChange.consume()
                                settled = true
                                latestOnTap()
                                break
                            } else {
                                val delta = primaryChange.position - primaryChange.previousPosition
                                accumulatedMove += delta
                                if (accumulatedMove.getDistance() > viewConfiguration.touchSlop) {
                                    mode = MiniPlayerGestureMode.Dragging
                                    primaryChange.consume()
                                    latestOnDragStart()
                                    latestOnDrag(accumulatedMove)
                                }
                            }
                        }

                        MiniPlayerGestureMode.Dragging -> {
                            val primaryChange =
                                mainEvent.changes.firstOrNull { it.id == primaryPointerId }
                                    ?: mainEvent.changes.firstOrNull()
                            if (primaryChange != null && primaryChange.pressed) {
                                val delta = primaryChange.position - primaryChange.previousPosition
                                if (delta != Offset.Zero) {
                                    primaryChange.consume()
                                    latestOnDrag(delta)
                                }
                            }
                            if (!anyPressed) {
                                val wasCanceled = mainEvent.changes.any { it.isConsumed }
                                settled = true
                                if (wasCanceled) {
                                    latestOnDragCancel()
                                } else {
                                    primaryChange?.consume()
                                    latestOnDragEnd()
                                }
                                break
                            }
                        }

                        MiniPlayerGestureMode.Pinching -> {
                            if (!anyPressed) {
                                settled = true
                                latestOnPinchEnd()
                                break
                            }
                        }
                    }
                }
            } catch (cancel: CancellationException) {
                if (!settled) {
                    when (mode) {
                        MiniPlayerGestureMode.Dragging -> latestOnDragCancel()
                        MiniPlayerGestureMode.Pinching -> latestOnPinchEnd()
                        else -> Unit
                    }
                }
                throw cancel
            }
        }
    }
}

@Composable
private fun MiniPlayerResizeHandle(
    icon: ImageVector,
    contentDescription: String,
    onResizeStart: () -> Unit,
    onResizeDrag: (Offset) -> Unit,
    onResizeEnd: () -> Unit,
    onResizeYieldToPinch: () -> Unit,
    modifier: Modifier = Modifier,
    buttonSize: Dp = 32.dp,
    iconSize: Dp = 14.dp,
) {
    val latestOnResizeStart by rememberUpdatedState(onResizeStart)
    val latestOnResizeDrag by rememberUpdatedState(onResizeDrag)
    val latestOnResizeEnd by rememberUpdatedState(onResizeEnd)
    val latestOnResizeYieldToPinch by rememberUpdatedState(onResizeYieldToPinch)

    Box(
        modifier =
            modifier
                .size(buttonSize)
                .clip(CircleShape)
                .background(Color.Black.copy(alpha = 0.48f))
                .border(
                    width = 0.75.dp,
                    color = Color.White.copy(alpha = 0.28f),
                    shape = CircleShape,
                ).semantics {
                    this.contentDescription = contentDescription
                    this.role = Role.Button
                }.pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = true, pass = PointerEventPass.Main)
                        down.consume()
                        latestOnResizeStart()
                        var activePointerId = down.id
                        var endedNormally = false
                        try {
                            while (true) {
                                val event = awaitPointerEvent(PointerEventPass.Main)
                                if (event.changes.count { it.pressed } >= 2 ||
                                    event.changes.any { it.pressed && it.isConsumed }
                                ) {
                                    endedNormally = true
                                    latestOnResizeYieldToPinch()
                                    break
                                }
                                val change =
                                    event.changes.firstOrNull { it.id == activePointerId }
                                        ?: event.changes.firstOrNull()
                                if (change == null || !change.pressed) {
                                    change?.consume()
                                    endedNormally = true
                                    latestOnResizeEnd()
                                    break
                                }
                                activePointerId = change.id
                                val delta = change.position - change.previousPosition
                                change.consume()
                                if (delta != Offset.Zero) {
                                    latestOnResizeDrag(delta)
                                }
                            }
                        } finally {
                            if (!endedNormally) {
                                latestOnResizeEnd()
                            }
                        }
                    }
                },
        contentAlignment = Alignment.Center,
    ) {
        FAIcon(
            imageVector = icon,
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier.size(iconSize),
        )
    }
}

@Composable
private fun MiniPlayerGlassButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    buttonSize: Dp = 32.dp,
    iconSize: Dp = 14.dp,
) {
    Box(
        modifier =
            modifier
                .size(buttonSize)
                .clip(CircleShape)
                .background(Color.Black.copy(alpha = 0.48f))
                .border(
                    width = 0.75.dp,
                    color = Color.White.copy(alpha = 0.28f),
                    shape = CircleShape,
                ).semantics {
                    this.contentDescription = contentDescription
                    this.role = Role.Button
                }.clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        FAIcon(
            imageVector = icon,
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier.size(iconSize),
        )
    }
}

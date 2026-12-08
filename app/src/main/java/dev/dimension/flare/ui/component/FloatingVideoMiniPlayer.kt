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
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.koin.compose.koinInject
import kotlin.math.abs
import kotlin.math.roundToInt

internal const val FLOATING_MINI_PLAYER_WIDTH_DP = 200f
internal const val FLOATING_MINI_PLAYER_MIN_ASPECT_RATIO = 0.75f
internal const val FLOATING_MINI_PLAYER_MAX_ASPECT_RATIO = 16f / 9f
private val FloatingMiniPlayerShape = RoundedCornerShape(16.dp)
private val FloatingMiniPlayerEdgeMargin = 12.dp
private val FloatingMiniPlayerBottomClearance = 84.dp
private val FloatingMiniPlayerDismissThreshold = 72.dp
private const val FLOATING_MINI_PLAYER_CONTROLS_AUTO_HIDE_MS = 3_500L

data class FloatingVideoSession(
    val media: UiMedia.Video,
    val initialPositionMs: Long,
    val muted: Boolean,
    val onExpandToFullScreen: () -> Unit,
)

@Stable
class FloatingVideoController {
    var activeSession: FloatingVideoSession? by mutableStateOf(null)
        private set

    var isMuted: Boolean by mutableStateOf(false)
        private set

    var isPaused: Boolean by mutableStateOf(false)
        private set

    fun openMiniPlayer(
        media: UiMedia.Video,
        initialPositionMs: Long = 0L,
        muted: Boolean = false,
        onExpandToFullScreen: () -> Unit,
    ) {
        isMuted = muted
        isPaused = false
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
    }

    fun dismissIfMatching(mediaUrl: String) {
        if (activeSession?.media?.url == mediaUrl) {
            dismiss()
        }
    }

    fun toggleMute() {
        isMuted = !isMuted
    }

    fun togglePlayPause() {
        isPaused = !isPaused
    }

    fun expandToFullScreen() {
        val callback = activeSession?.onExpandToFullScreen ?: return
        dismiss()
        callback()
    }
}

val LocalFloatingVideoController: ProvidableCompositionLocal<FloatingVideoController?> =
    staticCompositionLocalOf { null }

internal fun resolveMiniPlayerSizeDp(
    aspectRatio: Float,
    widthDp: Float = FLOATING_MINI_PLAYER_WIDTH_DP,
): Pair<Float, Float> {
    val safeWidth = widthDp.coerceAtLeast(120f)
    val clampedRatio =
        aspectRatio
            .takeIf { it.isFinite() && it > 0f }
            ?.coerceIn(FLOATING_MINI_PLAYER_MIN_ASPECT_RATIO, FLOATING_MINI_PLAYER_MAX_ASPECT_RATIO)
            ?: FLOATING_MINI_PLAYER_MAX_ASPECT_RATIO
    return safeWidth to (safeWidth / clampedRatio)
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

@Composable
fun FloatingVideoMiniPlayerHost(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val controller = remember { FloatingVideoController() }
    CompositionLocalProvider(LocalFloatingVideoController provides controller) {
        Box(modifier = modifier.fillMaxSize()) {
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
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val systemBarPadding = WindowInsets.systemBars.asPaddingValues()
    val scope = rememberCoroutineScope()

    val (widthDp, heightDp) = remember(session.media.aspectRatio) { resolveMiniPlayerSizeDp(session.media.aspectRatio) }

    LaunchedEffect(session.media.url, session.initialPositionMs) {
        surfaceBindingManager.rememberPlaybackPosition(session.media.url, session.initialPositionMs)
    }

    BoxWithConstraints(modifier = modifier) {
        val containerWidthPx = constraints.maxWidth.toFloat()
        val containerHeightPx = constraints.maxHeight.toFloat()
        val playerWidthPx = with(density) { widthDp.dp.toPx() }
        val playerHeightPx = with(density) { heightDp.dp.toPx() }
        val edgeMarginPx = with(density) { FloatingMiniPlayerEdgeMargin.toPx() }
        val bottomClearancePx = with(density) { FloatingMiniPlayerBottomClearance.toPx() }
        val dismissThresholdPx = with(density) { FloatingMiniPlayerDismissThreshold.toPx() }

        val leftInsetPx = with(density) { systemBarPadding.calculateLeftPadding(layoutDirection).toPx() }
        val rightInsetPx = with(density) { systemBarPadding.calculateRightPadding(layoutDirection).toPx() }
        val topInsetPx = with(density) { systemBarPadding.calculateTopPadding().toPx() }
        val bottomInsetPx = with(density) { systemBarPadding.calculateBottomPadding().toPx() }

        val minX = leftInsetPx + edgeMarginPx
        val maxX = (containerWidthPx - rightInsetPx - edgeMarginPx - playerWidthPx).coerceAtLeast(minX)
        val minY = topInsetPx + edgeMarginPx
        val maxY = (containerHeightPx - bottomInsetPx - bottomClearancePx - playerHeightPx).coerceAtLeast(minY)

        val offsetX = remember { Animatable(maxX) }
        val offsetY = remember { Animatable(maxY) }
        var initialized by remember { mutableStateOf(false) }

        LaunchedEffect(minX, maxX, minY, maxY) {
            if (!initialized) {
                offsetX.snapTo(maxX)
                offsetY.snapTo(maxY)
                initialized = true
            } else {
                val (snappedX, clampedY) =
                    calculateMiniPlayerSnapPosition(
                        currentX = offsetX.value,
                        currentY = offsetY.value,
                        containerWidth = containerWidthPx,
                        playerWidth = playerWidthPx,
                        minX = minX,
                        maxX = maxX,
                        minY = minY,
                        maxY = maxY,
                    )
                offsetX.snapTo(snappedX)
                offsetY.snapTo(clampedY)
            }
        }

        var showControls by remember(session.media.url) { mutableStateOf(true) }
        var isDragging by remember { mutableStateOf(false) }
        var dragTotalX by remember { mutableFloatStateOf(0f) }
        var dragTotalY by remember { mutableFloatStateOf(0f) }

        LaunchedEffect(showControls, controller.isPaused, isDragging) {
            if (showControls && !controller.isPaused && !isDragging) {
                delay(FLOATING_MINI_PLAYER_CONTROLS_AUTO_HIDE_MS)
                showControls = false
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
                        ).pointerInput(session.media.url, minX, maxX, minY, maxY) {
                            detectDragGestures(
                                onDragStart = {
                                    isDragging = true
                                    dragTotalX = 0f
                                    dragTotalY = 0f
                                },
                                onDrag = { change, dragAmount ->
                                    change.consume()
                                    dragTotalX += dragAmount.x
                                    dragTotalY += dragAmount.y
                                    scope.launch {
                                        offsetX.snapTo(offsetX.value + dragAmount.x)
                                        offsetY.snapTo(offsetY.value + dragAmount.y)
                                    }
                                },
                                onDragCancel = {
                                    isDragging = false
                                    val (snappedX, clampedY) =
                                        calculateMiniPlayerSnapPosition(
                                            currentX = offsetX.value,
                                            currentY = offsetY.value,
                                            containerWidth = containerWidthPx,
                                            playerWidth = playerWidthPx,
                                            minX = minX,
                                            maxX = maxX,
                                            minY = minY,
                                            maxY = maxY,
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
                                },
                                onDragEnd = {
                                    isDragging = false
                                    if (
                                        shouldDismissMiniPlayerOnDragEnd(
                                            currentX = offsetX.value,
                                            currentY = offsetY.value,
                                            containerWidth = containerWidthPx,
                                            playerWidth = playerWidthPx,
                                            minY = minY,
                                            totalDragX = dragTotalX,
                                            totalDragY = dragTotalY,
                                            dismissThresholdPx = dismissThresholdPx,
                                        )
                                    ) {
                                        activePlayer?.pause()
                                        controller.dismiss()
                                    } else {
                                        val (snappedX, clampedY) =
                                            calculateMiniPlayerSnapPosition(
                                                currentX = offsetX.value,
                                                currentY = offsetY.value,
                                                containerWidth = containerWidthPx,
                                                playerWidth = playerWidthPx,
                                                minX = minX,
                                                maxX = maxX,
                                                minY = minY,
                                                maxY = maxY,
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
                                },
                            )
                        }.clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                        ) {
                            if (abs(dragTotalX) < 12f && abs(dragTotalY) < 12f) {
                                showControls = !showControls
                            }
                        },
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

                AnimatedVisibility(
                    visible = showControls,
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
                                ).padding(8.dp),
                    ) {
                        Row(
                            modifier = Modifier.align(Alignment.TopEnd),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            MiniPlayerGlassButton(
                                icon = FontAwesomeIcons.Solid.Expand,
                                contentDescription = stringResource(R.string.media_mini_player_expand),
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
                                onClick = {
                                    activePlayer?.pause()
                                    controller.dismiss()
                                },
                            )
                        }

                        Row(
                            modifier = Modifier.align(Alignment.BottomCenter),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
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
                                onClick = {
                                    controller.toggleMute()
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MiniPlayerGlassButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier =
            modifier
                .size(32.dp)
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
            modifier = Modifier.size(14.dp),
        )
    }
}

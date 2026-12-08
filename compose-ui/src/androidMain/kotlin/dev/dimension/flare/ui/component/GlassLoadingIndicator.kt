package dev.dimension.flare.ui.component

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

private const val RING_ROTATION_DURATION_MS = 1150
private const val RING_SWEEP_DURATION_MS = 1600

private val PrismRingColors =
    listOf(
        Color(0xFF38BDF8),
        Color(0xFFA855F7),
        Color(0xFFFB7185),
        Color(0xFF38BDF8),
    )

@Composable
public fun LiquidGlassLoadingIndicator(
    modifier: Modifier = Modifier,
    contained: Boolean = true,
    progress: (() -> Float)? = null,
    color: Color? = null,
    size: Dp = if (contained) 52.dp else 24.dp,
) {
    if (contained) {
        val motion = rememberGlassMotion(reduced = glassReducesMotion(), pull = false)
        val hazeState = LocalSurfaceHazeState.current
        val ringPadding = (size * 0.21f).coerceAtLeast(6.dp)
        val strokeWidth = if (size >= 44.dp) 3.dp else 2.5.dp
        LiquidGlassSurface(
            motion = motion,
            modifier = modifier.size(size),
            material = GlassMaterial.Clear,
            color = Color.Unspecified,
            tint = null,
            contentColor = MaterialTheme.colorScheme.onSurface,
            hazeState = hazeState,
            enabled = true,
            onClick = null,
            elevation = 3.dp,
            trackPointer = false,
        ) {
            Box(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .padding(ringPadding),
                contentAlignment = Alignment.Center,
            ) {
                PrismRingCanvas(
                    modifier = Modifier.fillMaxSize(),
                    progress = progress,
                    color = color,
                    strokeWidth = strokeWidth,
                )
            }
        }
    } else {
        val strokeWidth =
            when {
                size >= 36.dp -> 3.dp
                size <= 16.dp -> 2.dp
                else -> 2.5.dp
            }
        PrismRingCanvas(
            modifier = modifier.size(size),
            progress = progress,
            color = color,
            strokeWidth = strokeWidth,
        )
    }
}

@Composable
private fun PrismRingCanvas(
    modifier: Modifier,
    progress: (() -> Float)?,
    color: Color?,
    strokeWidth: Dp,
) {
    val isDark = isSystemInDarkTheme()
    val reducesMotion = glassReducesMotion()
    val trackColor = if (isDark) Color.White.copy(alpha = 0.12f) else Color.Black.copy(alpha = 0.12f)

    val animatedRotation: Float
    val animatedSweep: Float

    if (progress != null || reducesMotion) {
        animatedRotation = 0f
        animatedSweep = PRISM_RING_REDUCED_MOTION_SWEEP_DEGREES
    } else {
        val infiniteTransition = rememberInfiniteTransition(label = "LiquidGlassPrismRing")
        val rotation by infiniteTransition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec =
                infiniteRepeatable(
                    animation = tween(durationMillis = RING_ROTATION_DURATION_MS, easing = LinearEasing),
                    repeatMode = RepeatMode.Restart,
                ),
            label = "PrismRingRotation",
        )
        val sweep by infiniteTransition.animateFloat(
            initialValue = PRISM_RING_MIN_SWEEP_DEGREES,
            targetValue = PRISM_RING_MAX_SWEEP_DEGREES,
            animationSpec =
                infiniteRepeatable(
                    animation = tween(durationMillis = RING_SWEEP_DURATION_MS, easing = FastOutSlowInEasing),
                    repeatMode = RepeatMode.Reverse,
                ),
            label = "PrismRingSweep",
        )
        animatedRotation = rotation
        animatedSweep = sweep
    }

    Canvas(modifier = modifier) {
        val strokePx = strokeWidth.toPx()
        val inset = strokePx / 2f
        val arcSize = Size(size.width - strokePx, size.height - strokePx)
        val topLeft = Offset(inset, inset)
        val stroke = Stroke(width = strokePx, cap = StrokeCap.Round)

        drawArc(
            color = trackColor,
            startAngle = 0f,
            sweepAngle = 360f,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = stroke,
        )

        val arcBrush =
            if (color != null) {
                Brush.sweepGradient(
                    colors =
                        listOf(
                            color.copy(alpha = 0.25f),
                            color,
                            color,
                            color.copy(alpha = 0.25f),
                        ),
                    center = center,
                )
            } else {
                Brush.sweepGradient(
                    colors = PrismRingColors,
                    center = center,
                )
            }

        val arcState =
            if (progress != null) {
                resolvePrismRingDeterminateArc(progress())
            } else {
                resolvePrismRingIndeterminateArc(
                    animatedRotation = animatedRotation,
                    animatedSweep = animatedSweep,
                    reducesMotion = reducesMotion,
                )
            }

        if (arcState.visible) {
            rotate(degrees = arcState.rotationDegrees, pivot = center) {
                drawArc(
                    brush = arcBrush,
                    startAngle = 0f,
                    sweepAngle = arcState.sweepDegrees,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = stroke,
                )
            }
        }
    }
}

package dev.dimension.flare.ui.component

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

internal enum class GlassActionPhase(
    val merged: Boolean,
) {
    Idle(false),
    Pending(true),
    Success(true),
    Failed(false),
}

@Composable
public fun GlassActionButton(
    label: String,
    onAction: suspend () -> Boolean,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    pendingLabel: String = label,
    successLabel: String = label,
    errorLabel: String = label,
    icon: (@Composable () -> Unit)? = null,
    resetAfterMillis: Long = 0,
    resetKey: Any? = Unit,
    onSuccess: (() -> Unit)? = null,
    material: GlassMaterial = GlassMaterial.Clear,
    size: GlassSize = GlassSize.Md,
    color: Color = Color.Unspecified,
    tint: Float? = null,
    pull: Boolean = true,
    tempo: GlassTempo = GlassTempo.Quick,
    hazeState: HazeState? = LocalSurfaceHazeState.current,
) {
    var phase by remember(resetKey) { mutableStateOf(GlassActionPhase.Idle) }
    var request by remember(resetKey) { mutableIntStateOf(0) }
    val action by rememberUpdatedState(onAction)
    val complete by rememberUpdatedState(onSuccess)
    val successGraphemeCount = remember(successLabel) { glassGraphemes(successLabel).size }
    val hold = maxOf(glassLabelEntranceMillis(successGraphemeCount, tempo), 540) + 600L
    val motionReduced = glassReducesMotion()
    val motion = rememberGlassMotion(motionReduced, pull, phase.merged, mergeOnPress = true)
    LaunchedEffect(resetKey, request) {
        if (request == 0) return@LaunchedEffect
        val success =
            try {
                action()
            } catch (e: CancellationException) {
                phase = GlassActionPhase.Idle
                throw e
            } catch (_: Exception) {
                false
            }
        phase = if (success) GlassActionPhase.Success else GlassActionPhase.Failed
        if (success) {
            if (!motionReduced) motion.pulse(hold / 1000f)
            if (complete != null) {
                if (!motionReduced) delay(hold)
                complete?.invoke()
            }
            if (resetAfterMillis > 0) {
                delay((resetAfterMillis - if (complete != null && !motionReduced) hold else 0L).coerceAtLeast(0L))
                phase = GlassActionPhase.Idle
            }
        }
    }
    val text =
        when (phase) {
            GlassActionPhase.Idle -> label
            GlassActionPhase.Pending -> pendingLabel
            GlassActionPhase.Success -> successLabel
            GlassActionPhase.Failed -> errorLabel
        }
    val canStart = enabled && !phase.merged
    LiquidGlassSurface(
        motion = motion,
        modifier = modifier,
        material = material,
        color = color,
        tint = tint,
        contentColor = MaterialTheme.colorScheme.onSurface,
        hazeState = hazeState,
        enabled = enabled || phase.merged,
        clickEnabled = canStart,
        onClick = {
            if (canStart && !phase.merged) {
                phase = GlassActionPhase.Pending
                request++
            }
        },
        elevation = 0.dp,
        action = true,
    ) {
        val height = size.height
        Layout(
            modifier = Modifier.defaultMinSize(minHeight = height),
            content = {
                GlassSwap(
                    value = text,
                    style = MaterialTheme.typography.labelLarge.copy(color = LocalContentColor.current, fontSize = size.fontSize),
                    modifier = Modifier.padding(start = height * 0.5f, end = height * 0.15f),
                    tempo = tempo,
                )
                Box(Modifier.size(height), contentAlignment = Alignment.Center) {
                    GlassSwapIcon(identity = phase.takeUnless { it == GlassActionPhase.Failed } ?: GlassActionPhase.Idle, tempo = tempo) {
                        if (!phase.merged && icon != null) {
                            icon()
                        } else {
                            GlassActionGlyph(phase, motionReduced, Modifier.size(size.iconSize))
                        }
                    }
                }
            },
        ) { measurables, constraints ->
            val progress = motion.frame.drop.coerceIn(0f, 1f)
            val base = constraints.copy(minWidth = 0, minHeight = 0)
            val drop = measurables[1].measure(base)
            val gap = (drop.width * (0.625f - 0.725f * progress)).toInt()
            val distance = (drop.width + gap).coerceAtLeast(0)
            val labelPlaceable =
                measurables[0].measure(
                    base.copy(maxWidth = if (base.hasBoundedWidth) (base.maxWidth - distance).coerceAtLeast(0) else base.maxWidth),
                )
            val width =
                (maxOf(labelPlaceable.width, drop.width * 5 / 4 - gap) + distance)
                    .coerceIn(constraints.minWidth, constraints.maxWidth)
            val totalHeight = maxOf(drop.height, labelPlaceable.height).coerceIn(constraints.minHeight, constraints.maxHeight)
            layout(width, totalHeight) {
                labelPlaceable.place(0, (totalHeight - labelPlaceable.height) / 2)
                drop.place(width - drop.width - (3.dp.toPx() * progress).toInt(), (totalHeight - drop.height) / 2)
            }
        }
    }
}

@Composable
private fun GlassActionGlyph(
    phase: GlassActionPhase,
    reduced: Boolean,
    modifier: Modifier,
) {
    val tint = LocalContentColor.current
    val check = remember { Animatable(0f) }
    val rotation =
        if (phase == GlassActionPhase.Pending && !reduced) {
            rememberInfiniteTransition(label = "Action spinner").animateFloat(
                initialValue = 0f,
                targetValue = 360f,
                animationSpec = infiniteRepeatable(tween(800, easing = LinearEasing), RepeatMode.Restart),
                label = "Rotation",
            )
        } else {
            null
        }
    LaunchedEffect(phase, reduced) {
        if (phase == GlassActionPhase.Success) {
            check.snapTo(if (reduced) 1f else 0f)
            if (!reduced) {
                delay(120)
                check.animateTo(1f, tween(420, easing = CubicBezierEasing(0.65f, 0f, 0.35f, 1f)))
            }
        }
    }
    val measure = remember { PathMeasure() }
    val path = remember { Path() }
    val segment = remember { Path() }
    Canvas(modifier) {
        val scale = size.minDimension / 24f
        val stroke = Stroke(2.5f * scale, cap = StrokeCap.Round, join = StrokeJoin.Round)
        when (phase) {
            GlassActionPhase.Pending -> {
                drawArc(
                    color = tint,
                    startAngle = rotation?.value ?: 0f,
                    sweepAngle = 294f,
                    useCenter = false,
                    topLeft = Offset(3f, 3f) * scale,
                    size =
                        androidx.compose.ui.geometry
                            .Size(18f * scale, 18f * scale),
                    style = stroke,
                )
            }

            GlassActionPhase.Success -> {
                path.rewind()
                segment.rewind()
                path.moveTo(4.5f * scale, 12.75f * scale)
                path.lineTo(10.5f * scale, 18.75f * scale)
                path.lineTo(19.5f * scale, 5.25f * scale)
                measure.setPath(path, false)
                if (measure.getSegment(0f, measure.length * check.value, segment)) drawPath(segment, tint, style = stroke)
            }

            else -> {
                drawLine(tint, Offset(4f, 12f) * scale, Offset(18f, 12f) * scale, 2f * scale, StrokeCap.Round)
                drawLine(tint, Offset(11f, 5f) * scale, Offset(18f, 12f) * scale, 2f * scale, StrokeCap.Round)
                drawLine(tint, Offset(18f, 12f) * scale, Offset(11f, 19f) * scale, 2f * scale, StrokeCap.Round)
            }
        }
    }
}

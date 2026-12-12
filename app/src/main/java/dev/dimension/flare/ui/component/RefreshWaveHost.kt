package dev.dimension.flare.ui.component

import android.animation.ValueAnimator
import android.os.Build
import android.util.Log
import android.view.RoundedCorner
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sign
import kotlin.math.sin

internal val LocalRefreshWaveHost = staticCompositionLocalOf<RefreshWaveController?> { null }

internal class RefreshWaveController {
    internal class Wave(
        val source: Rect,
    ) {
        val seconds = Animatable(0f)
    }

    var active by mutableStateOf<Wave?>(null)
        private set

    internal var hostBounds by mutableStateOf(Rect.Zero)
    internal var activeModel by mutableStateOf<VerticalWaveModel?>(null)
    internal var activePxPerPoint by mutableFloatStateOf(1f)
    internal var activeShaders: VerticalWaveShaders? = null

    // The originating refresh container owns this coroutine, including its cancellation.
    suspend fun play(source: Rect) {
        if (!ValueAnimator.areAnimatorsEnabled()) return
        val wave = Wave(source)
        active = wave
        try {
            wave.seconds.animateTo(
                VerticalWaveModel.DURATION_MS / 1000f,
                tween(VerticalWaveModel.DURATION_MS, easing = LinearEasing),
            )
        } finally {
            if (active === wave) active = null
        }
    }
}

/** One window-sized surface so the wave crosses the app bars and split-pane boundaries. */
@Composable
internal fun RefreshWaveHost(content: @Composable () -> Unit) {
    val controller = remember { RefreshWaveController() }
    val wave = controller.active
    val density = LocalDensity.current.density
    val view = LocalView.current
    var bounds by remember { mutableStateOf(Rect.Zero) }
    val model =
        remember(wave, bounds, density) {
            if (wave == null || bounds.isEmpty || !bounds.overlaps(wave.source)) return@remember null
            val cornerPx =
                if (Build.VERSION.SDK_INT >= 31) {
                    view.rootWindowInsets?.getRoundedCorner(RoundedCorner.POSITION_TOP_LEFT)?.radius ?: 0
                } else {
                    0
                }
            VerticalWaveModel.fromWindow(bounds, wave.source, density, cornerPx.toFloat())
        }
    val pxPerPoint = density * (model?.scale ?: 1f)
    val shaders =
        if (Build.VERSION.SDK_INT >= 33 && view.isHardwareAccelerated) {
            remember {
                lazy {
                    try {
                        VerticalWaveShaders()
                    } catch (e: IllegalArgumentException) {
                        Log.w("RefreshWave", "Using Canvas fallback", e)
                        null
                    }
                }
            }
        } else {
            null
        }
    SideEffect {
        controller.hostBounds = bounds
        controller.activeModel = model
        controller.activePxPerPoint = pxPerPoint
        controller.activeShaders = if (model != null) shaders?.value else null
    }
    Box(
        modifier = Modifier.fillMaxSize().onGloballyPositioned { bounds = it.boundsInWindow() },
        propagateMinConstraints = true,
    ) {
        // Read the animation clock only at draw time. At rest there is no offscreen layer.
        val frame =
            remember(wave, model) {
                if (wave == null || model == null) null else derivedStateOf { model.frame(wave.seconds.value) }
            }
        val lens =
            if (Build.VERSION.SDK_INT >= 33 && model != null && frame != null) {
                Modifier.graphicsLayer {
                    renderEffect = shaders?.value?.lens(model, frame.value, pxPerPoint)
                }
            } else {
                Modifier
            }
        Box(modifier = lens, propagateMinConstraints = true) {
            CompositionLocalProvider(LocalRefreshWaveHost provides controller, content = content)
        }
        if (frame != null && model != null) {
            Canvas(Modifier.matchParentSize()) {
                val now = frame.value
                val canvas = drawContext.canvas.nativeCanvas
                if (Build.VERSION.SDK_INT >= 33 && canvas.isHardwareAccelerated && shaders?.value != null) {
                    shaders.value?.drawBand(canvas, model, now, pxPerPoint)
                } else {
                    drawFallbackBand(model, now)
                }
                model.forEachParticle(now) { x, y, diameter, alpha ->
                    drawCircle(
                        color = Color.White,
                        radius = diameter * pxPerPoint * 0.5f,
                        center = Offset(x * pxPerPoint, size.height - y * pxPerPoint),
                        alpha = alpha,
                    )
                }
            }
        }
    }
}

// Trace the zero-distance contour of the same bent front as the shader.
internal fun buildWaveFrontPath(
    model: VerticalWaveModel,
    frame: VerticalWaveFrame,
    pxPerPoint: Float,
    offsetX: Float = 0f,
    offsetY: Float = 0f,
    path: Path = Path(),
): Path {
    path.reset()
    val hostHeightPx = model.height * pxPerPoint
    val centerX = model.centerX * pxPerPoint - offsetX
    val centerY = hostHeightPx - model.centerY * pxPerPoint - offsetY
    for (i in 0 until 128) {
        val angle = i * PI / 64
        val dx = cos(angle).toFloat()
        val dy = sin(angle).toFloat()
        val shoulder = sign(dx) * frame.spine
        val s = (shoulder + dx * frame.radius) * 0.0058f
        val bend = 0.62f * sin(s + frame.time * 1.1f) + 0.38f * sin(s * 2.1f - frame.time * 1.5f + 1.7f)
        val radius = frame.radius - frame.swell * bend * hypot(dx * frame.squash, dy)
        val x = centerX + (shoulder + dx * radius) * pxPerPoint / frame.squash
        val y = centerY - dy * radius * pxPerPoint
        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    path.close()
    return path
}

// Pre-Android 13 has no RuntimeShader. Keep the same front, timing and particles.
private fun DrawScope.drawFallbackBand(
    model: VerticalWaveModel,
    frame: VerticalWaveFrame,
) {
    val px = density * model.scale
    val palette = listOf(Color(0xFF7EC4FF), Color(0xFFB428E6), Color(0xFFEB64A0), Color(0xFFFFB07A), Color(0xFF7ED9EE))
    val brush = Brush.horizontalGradient(palette)
    if (frame.glow > 0f) {
        val path = buildWaveFrontPath(model, frame, px)
        for (step in 1..8) {
            drawPath(path, brush, alpha = frame.glow * 0.14f, style = Stroke(width = step * 28f * px))
        }
        drawPath(path, Color.White, alpha = frame.glow * 0.4f, style = Stroke(width = 18f * px))
    }
    if (frame.rim > 0f) {
        val fade = (1f - frame.clearRadius / frame.radius).coerceIn(0f, 1f)
        drawRect(brush, alpha = frame.rim * fade, style = Stroke(width = density * 3f))
    }
}

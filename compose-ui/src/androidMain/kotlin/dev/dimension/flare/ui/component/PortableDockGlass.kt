// Adapted from NiladriHazra/LiquidDroid, library/portable/RuneBackdrop.kt (bea01534535a51bc8d9e0f2c680c5a12ee4fa8cb).
// SPDX-License-Identifier: Apache-2.0. See app/src/main/assets/licenses/liquiddroid-apache-2.0.txt.
// Flare changes: use the existing Haze source, cache the bounded filter, tune capsule optics and interaction.
package dev.dimension.flare.ui.component

import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsContext
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeEffectDrawScope
import dev.chrisbanes.haze.HazeEffectFactory
import dev.chrisbanes.haze.HazeEffectInputSnapshot
import dev.chrisbanes.haze.HazeEffectLayoutScope
import dev.chrisbanes.haze.HazeEffectRenderer
import dev.chrisbanes.haze.HazeEffectRuntimeDrawScope
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.InternalHazeApi
import dev.chrisbanes.haze.hazeEffect
import kotlin.math.ceil

/** The enclosing Surface clips the capsule. Foreground text and icons never enter the filter. */
@Composable
public fun Modifier.portableDockGlass(
    source: HazeState,
    surface: Color,
    onDraw: ((path: String, recorded: Boolean) -> Unit)? = null,
): Modifier {
    val base = background(surface.copy(alpha = 1f))
    if (Build.VERSION.SDK_INT < 31 || glassNeedsOpaqueSurface()) {
        return if (onDraw == null) base else base.drawBehind { onDraw("opaque", false) }
    }
    val factory = remember(onDraw) { DockLensFactory(onDraw) }
    return base.hazeEffect(factory, HazeInput.Sources(source), surface)
}

/** Draw-only touch feedback. The item owns click, drag cancellation and long press. */
@Composable
public fun Modifier.dockTouchLight(): Modifier {
    if (glassReducesMotion() || glassNeedsOpaqueSurface()) return this
    var touch by remember { mutableStateOf<Offset?>(null) }
    return pointerInput(Unit) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            try {
                touch = down.position
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val pointer = event.changes.firstOrNull { it.id == down.id && it.pressed } ?: break
                    touch = pointer.position.takeIf { it.x in 0f..size.width.toFloat() && it.y in 0f..size.height.toFloat() }
                }
            } finally {
                touch = null
            }
        }
    }.drawBehind {
        val center = touch ?: return@drawBehind
        drawRect(
            Brush.radialGradient(
                listOf(Color.White.copy(alpha = 0.22f), Color.Transparent),
                center = center,
                radius = size.height.coerceAtLeast(1f) * 1.3f,
            ),
        )
    }
}

/** Observe Material's own press/cancel stream without changing hit targets or consuming pointers. */
@Composable
public fun Modifier.dockIconPress(interactions: InteractionSource): Modifier {
    if (glassReducesMotion()) return this
    val pressed by interactions.collectIsPressedAsState()
    val zoom by animateFloatAsState(
        targetValue = if (pressed) GLASS_PRESS_SCALE else 1f,
        animationSpec = spring(dampingRatio = GLASS_PRESS_DAMPING_RATIO, stiffness = GLASS_PRESS_STIFFNESS),
        label = "Dock icon press",
    )
    return graphicsLayer {
        scaleX = zoom
        scaleY = zoom
    }
}

internal class DockSample(
    val bounds: Size,
    val radius: Float,
) {
    val step =
        when {
            radius >= 24f -> 3f
            radius >= 8f -> 2f
            else -> 1f
        }
    val blur = radius / step
    val pad = ceil(blur * 1.5f)
    val extent = bounds / step
    val size = IntSize(ceil(extent.width + 2 * pad).toInt(), ceil(extent.height + 2 * pad).toInt())
}

private val DockBlur = 9.dp

@RequiresApi(31)
private class DockLensFactory(
    private val onDraw: ((String, Boolean) -> Unit)?,
) : HazeEffectFactory<Color> {
    override fun createRenderer(): HazeEffectRenderer<Color> = DockLensRenderer(onDraw)
}

@RequiresApi(31)
@OptIn(InternalHazeApi::class)
private class DockLensRenderer(
    private val onDraw: ((String, Boolean) -> Unit)?,
) : HazeEffectRenderer<Color> {
    private var owner: GraphicsContext? = null
    private var layer: GraphicsLayer? = null
    private var grid: DockSample? = null
    private var lastInput: HazeEffectInputSnapshot? = null
    private var lastOrigin = Offset.Unspecified
    private var magnify = false
    private var failed = false
    private val lens = if (Build.VERSION.SDK_INT >= 33) DockLens() else null

    override fun HazeEffectLayoutScope.calculateLayerBounds(style: Color): Rect = modifierBounds.inflate(ceil(DockBlur.toPx() * 1.5f))

    override fun HazeEffectDrawScope.draw(style: Color) {
        val runtime = this as? HazeEffectRuntimeDrawScope
        if (failed || runtime == null || modifierBounds.isEmpty || !runtime.hasDrawableInput ||
            !drawContext.canvas.nativeCanvas.isHardwareAccelerated
        ) {
            onDraw?.invoke(if (failed) "failed" else "opaque", false)
            return
        }
        try {
            render(runtime, style)
        } catch (_: RuntimeException) {
            // Some drivers reject a valid RenderEffect when assigning it to the layer.
            failed = true
            onDraw?.invoke("failed", false)
        }
    }

    private fun HazeEffectDrawScope.render(
        runtime: HazeEffectRuntimeDrawScope,
        style: Color,
    ) {
        val bounds = modifierBounds
        val target =
            layer ?: runtime.requireGraphicsContext().let {
                owner = it
                it.createGraphicsLayer().also { created ->
                    created.clip = true
                    layer = created
                }
            }
        val radius = DockBlur.toPx()
        val sample =
            grid?.takeIf { it.bounds == bounds.size && it.radius == radius }
                ?: DockSample(bounds.size, radius).also {
                    val optics =
                        try {
                            if (Build.VERSION.SDK_INT >= 33) lens?.refract(it) else null
                        } catch (_: RuntimeException) {
                            null
                        }
                    magnify = optics == null
                    target.renderEffect = optics ?: BlurEffect(it.blur, it.blur, TileMode.Clamp)
                    grid = it
                    lastInput = null
                }
        // Haze's snapshot covers layer identity, content version and the source-to-dock transform.
        val input = runtime.inputSnapshot
        val record = input == null || input != lastInput || lastOrigin != bounds.topLeft
        if (record) {
            target.record(this, layoutDirection, sample.size) {
                val destination = this
                translate(sample.pad, sample.pad) {
                    scale(1f / sample.step, 1f / sample.step, pivot = Offset.Zero) {
                        translate(-bounds.left, -bounds.top) {
                            with(runtime) { destination.drawInput() }
                        }
                    }
                }
            }
            lastInput = input
            lastOrigin = bounds.topLeft
        }
        scale(if (magnify) 1.025f else 1f) {
            scale(sample.step, sample.step, pivot = Offset.Zero) {
                translate(-sample.pad, -sample.pad) { drawLayer(target) }
            }
        }
        onDraw?.invoke(if (magnify) "blur" else "lens", record)
        drawRect(style.copy(alpha = if (style.luminance() < 0.5f) 0.57f else 0.62f))
    }

    override fun dispose() {
        layer?.let { owner?.releaseGraphicsLayer(it) }
        layer = null
        owner = null
        lastInput = null
        grid = null
    }
}

@RequiresApi(33)
private class DockLens {
    private val shader =
        try {
            RuntimeShader(DOCK_LENS)
        } catch (_: RuntimeException) {
            null
        }

    fun refract(sample: DockSample): RenderEffect? {
        val input = shader ?: return null
        val half = sample.extent / 2f
        input.setFloatUniform("extent", half.width, half.height)
        input.setFloatUniform("corner", half.minDimension)
        input.setFloatUniform("pad", sample.pad)
        val lens = android.graphics.RenderEffect.createRuntimeShaderEffect(input, "scene")
        val frost = android.graphics.RenderEffect.createBlurEffect(sample.blur, sample.blur, android.graphics.Shader.TileMode.CLAMP)
        return android.graphics.RenderEffect
            .createChainEffect(lens, frost)
            .asComposeRenderEffect()
    }
}

private const val DOCK_LENS = """
uniform shader scene;
uniform float2 extent;
uniform float corner;
uniform float pad;
half4 main(float2 uv) {
    float2 p = uv - float2(pad) - extent;
    float2 edge = max(abs(p) - extent + float2(corner), float2(0.0));
    float len = length(edge);
    float band = max(0.5, corner * 0.52);
    float rim = 1.0 - smoothstep(0.0, band, max(corner - len, 0.0));
    float2 normal = sign(p) * edge / max(len, 0.001);
    half4 color = scene.eval(uv - normal * (rim * band * 0.34));
    float light = max(0.0, dot(normal, float2(-0.55, -0.835)));
    half highlight = half(rim * rim * (0.10 + 0.42 * light * light));
    return half4(mix(color.rgb, half3(color.a), highlight), color.a);
}
"""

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
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlurEffect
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
): Modifier {
    val base = background(surface.copy(alpha = 1f))
    if (Build.VERSION.SDK_INT < 31 || glassNeedsOpaqueSurface()) return base
    return base.hazeEffect(DockLensFactory, HazeInput.Sources(source), surface)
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
private object DockLensFactory : HazeEffectFactory<Color> {
    override fun createRenderer(): HazeEffectRenderer<Color> = DockLensRenderer()
}

@RequiresApi(31)
@OptIn(InternalHazeApi::class)
private class DockLensRenderer : HazeEffectRenderer<Color> {
    private var owner: GraphicsContext? = null
    private var layer: GraphicsLayer? = null
    private var grid: DockSample? = null
    private var lastInput: HazeEffectInputSnapshot? = null
    private var lastOrigin = Offset.Unspecified
    private var magnify = false
    private val lens = if (Build.VERSION.SDK_INT >= 33) DockLens() else null

    override fun HazeEffectLayoutScope.calculateLayerBounds(style: Color): Rect = modifierBounds.inflate(ceil(DockBlur.toPx() * 1.5f))

    override fun HazeEffectDrawScope.draw(style: Color) {
        val runtime = this as HazeEffectRuntimeDrawScope
        val bounds = modifierBounds
        if (bounds.isEmpty || !runtime.hasDrawableInput || !drawContext.canvas.nativeCanvas.isHardwareAccelerated) return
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
                    val optics = if (Build.VERSION.SDK_INT >= 33) lens?.refract(it) else null
                    magnify = optics == null
                    target.renderEffect = optics ?: BlurEffect(it.blur, it.blur, TileMode.Clamp)
                    grid = it
                    lastInput = null
                }
        // Haze's snapshot covers layer identity, content version and the source-to-dock transform.
        val input = runtime.inputSnapshot
        if (input == null || input !== lastInput || lastOrigin != bounds.topLeft) {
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
        } catch (_: IllegalArgumentException) {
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
    return scene.eval(uv - normal * (rim * band * 0.34));
}
"""

package dev.dimension.flare.ui.component

import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import androidx.annotation.RequiresApi
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.roundToIntSize
import dev.chrisbanes.haze.HazeEffectDrawScope
import dev.chrisbanes.haze.HazeEffectFactory
import dev.chrisbanes.haze.HazeEffectLayoutScope
import dev.chrisbanes.haze.HazeEffectRenderer
import dev.chrisbanes.haze.HazeEffectRuntimeDrawScope
import dev.chrisbanes.haze.InternalHazeApi

@RequiresApi(33)
internal object LiquidGlassAgslFactory : HazeEffectFactory<LiquidGlassStyle> {
    override fun createRenderer(): HazeEffectRenderer<LiquidGlassStyle> = LiquidGlassAgslRenderer()
}

@RequiresApi(33)
@OptIn(InternalHazeApi::class)
private class LiquidGlassAgslRenderer : HazeEffectRenderer<LiquidGlassStyle> {
    private var layer: GraphicsLayer? = null
    private var shader: RuntimeShader? = null
    private var shaderFailed = false

    override fun HazeEffectLayoutScope.calculateLayerBounds(style: LiquidGlassStyle): Rect = modifierBounds.inflate(26.dp.toPx())

    override fun HazeEffectDrawScope.draw(style: LiquidGlassStyle) {
        val context = this as HazeEffectRuntimeDrawScope
        if (context.layerSize.isEmpty()) return
        val effectShader =
            shader ?: if (shaderFailed) {
                null
            } else {
                try {
                    RuntimeShader(LIQUID_GLASS_AGSL).also { shader = it }
                } catch (_: IllegalArgumentException) {
                    shaderFailed = true
                    null
                }
            }
        if (effectShader == null || !drawContext.canvas.nativeCanvas.isHardwareAccelerated) {
            drawLiquidGlassFallback(style, Rect(Offset.Zero, modifierBounds.size))
            return
        }
        val scene = style.scene(modifierBounds, density)
        val geometry = scene.lens
        val frame = style.motion.frame
        val target = layer ?: context.requireGraphicsContextForLayer().createGraphicsLayer().also { layer = it }
        val bounds = modifierBounds
        target.record(size = context.layerSize.roundToIntSize()) {
            drawRect(style.surface)
            if (style.material == GlassMaterial.Clear && style.sampleBackdrop && context.hasDrawableInput) {
                with(context) { this@record.drawInput() }
            } else if (style.material == GlassMaterial.Clear) {
                drawGlassEnvironment(style, bounds)
            }
        }
        effectShader.apply {
            setFloatUniform("body", geometry.center.x, geometry.center.y, geometry.half.x, geometry.half.y)
            setFloatUniform("droplet", scene.droplet.x, scene.droplet.y, scene.dropRadius, scene.bridge)
            setFloatUniform("unit", bounds.height / 120f)
            setFloatUniform("press", frame.press.coerceIn(0f, 1f))
            setFloatUniform("clearGlass", if (style.material == GlassMaterial.Clear) 1f else 0f)
            setFloatUniform("opaque", if (style.opaque) 1f else 0f)
            setFloatUniform("dark", if (style.dark) 1f else 0f)
            rgb("surfaceColor", style.surface)
            rgb("glassColor", style.color)
            setFloatUniform("tint", style.tint)
            val anchor = frame.anchor.localTo(bounds)
            val longer = bounds.size.maxDimension
            setFloatUniform("light", anchor.x, anchor.y, frame.light, (0.9f * longer).coerceIn(36.dp.toPx(), 180.dp.toPx()))
            val pointer = frame.pointer
            val aim = if (frame.light > 0f) anchor else pointer.localTo(bounds)
            setFloatUniform("aim", aim.x, aim.y, maxOf(frame.light, if (pointer != Offset.Unspecified) 1f else 0f))
            for (index in 0..2) {
                val flash = frame.flashes.getOrNull(index)
                val point = (flash?.point ?: Offset.Unspecified).localTo(bounds)
                setFloatUniform("flash$index", point.x, point.y, flash?.intensity ?: 0f, (longer * (flash?.spread ?: 1f)).coerceAtLeast(1f))
            }
            for (index in 0..1) {
                val neighbor = scene.neighbors.getOrNull(index)
                val lens = neighbor?.lens ?: geometry
                setFloatUniform("neighbor$index", lens.center.x, lens.center.y, lens.half.x, lens.half.y)
                val received = neighbor?.light ?: Offset.Zero
                setFloatUniform(
                    "join$index",
                    neighbor?.bridge ?: 0f,
                    neighbor?.intensity ?: 0f,
                    received.x,
                    received.y,
                )
            }
        }
        target.renderEffect = RenderEffect.createRuntimeShaderEffect(effectShader, "backdrop").asComposeRenderEffect()
        translate(-context.layerOffset.x, -context.layerOffset.y) {
            drawLayer(target)
        }
    }

    override fun dispose() {
        val graphicsLayer = layer ?: return
        graphicsLayerOwner?.releaseGraphicsLayer(graphicsLayer)
        layer = null
    }

    private var graphicsLayerOwner: androidx.compose.ui.graphics.GraphicsContext? = null

    private fun HazeEffectRuntimeDrawScope.requireGraphicsContextForLayer(): androidx.compose.ui.graphics.GraphicsContext =
        requireGraphicsContext().also { graphicsLayerOwner = it }

    private fun RuntimeShader.rgb(
        name: String,
        color: Color,
    ) {
        setFloatUniform(name, color.red, color.green, color.blue)
    }
}

internal fun Offset.localTo(bounds: Rect): Offset = if (this == Offset.Unspecified) bounds.center else this + bounds.topLeft

/* Optical model adapted from bilalgursen/liquid-glass, revision 6dedc5d.

MIT License

Copyright (c) 2026 Bilal Abdullah Gürşen

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE.
*/
private const val LIQUID_GLASS_AGSL = """
uniform shader backdrop;
uniform float4 body, droplet, neighbor0, neighbor1, join0, join1;
uniform float4 flash0, flash1, flash2, light;
uniform float3 surfaceColor, glassColor, aim;
uniform float unit, press, clearGlass, opaque, dark, tint;

float box(float2 p, float4 b) {
    float radius = min(b.z, b.w);
    float2 q = abs(p - b.xy) - b.zw + radius;
    return length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - radius;
}
float melt(float a, float b, float k) {
    if (k <= 0.0) return min(a, b);
    float h = clamp(0.5 + 0.5 * (a - b) / k, 0.0, 1.0);
    return mix(a, b, h) - k * h * (1.0 - h);
}
float ownShape(float2 p) {
    float d = box(p, body);
    if (droplet.z > 0.0) d = melt(d, length(p - droplet.xy) - droplet.z, droplet.w);
    return d;
}
float shape(float2 p) {
    float d = ownShape(p);
    if (join0.x > 0.0) d = melt(d, box(p, neighbor0), join0.x);
    if (join1.x > 0.0) d = melt(d, box(p, neighbor1), join1.x);
    return d;
}
float heightField(float d, float bevel) {
    float u = 1.0 - pow(clamp(-d / bevel, 0.0, 1.0), 1.0 / 1.4);
    return sqrt(max(0.0, 1.0 - u * u));
}
float3 softSample(float2 p, float r) {
    return float3(backdrop.eval(p).rgb * 0.5 +
        (backdrop.eval(p + float2(r, 0.0)).rgb + backdrop.eval(p - float2(r, 0.0)).rgb +
         backdrop.eval(p + float2(0.0, r)).rgb + backdrop.eval(p - float2(0.0, r)).rgb) * 0.125);
}
float glow(float2 p, float4 flash) {
    float2 d = (p - flash.xy) / flash.w;
    return flash.z * exp(-dot(d, d) * 5.0);
}
half4 main(float2 p) {
    float own = ownShape(p);
    if (join0.x > 0.0 && box(p, neighbor0) < own) return half4(0.0);
    if (join1.x > 0.0 && box(p, neighbor1) <= own) return half4(0.0);
    float dist = shape(p);
    if (dist > 1.0) return half4(0.0);
    float opacity = 1.0 - smoothstep(-0.5, 0.5, dist);
    if (opaque > 0.5) return half4(half3(glassColor * opacity), half(opacity));

    float bevel = max(0.01, mix(50.4, 62.0, press) * unit);
    float depth = 1.0 - heightField(dist, bevel);
    float edge = 1.0 - smoothstep(0.0, bevel * 0.35, -dist);
    float eps = max(0.3, 1.25 * unit);
    float dx = shape(p + float2(eps, 0.0));
    float dy = shape(p + float2(0.0, eps));
    float2 dir = normalize(float2(dx - dist, dy - dist) + float2(0.000001));
    float2 bend = -dir * mix(44.0, 37.0, press) * unit * pow(edge, 1.6);
    float r = exp2(mix(0.35, 2.2, pow(edge, 1.3))) * unit;
    float3 glass;
    if (clearGlass > 0.5) {
        glass = edge < 0.001 ? softSample(p, r) :
            float3(softSample(p + bend * 1.042, r).r, softSample(p + bend, r).g,
                   softSample(p + bend * 0.958, r).b);
        glass = mix(glass, glassColor, tint);
    } else {
        glass = mix(surfaceColor, glassColor, 1.0 - edge * 0.2);
    }

    float up = max(-dir.y, 0.0), down = max(dir.y, 0.0);
    float left = max(-dir.x, 0.0), right = max(dir.x, 0.0);
    float2 gradient = (float2(heightField(dx, bevel), heightField(dy, bevel)) - (1.0 - depth)) / eps;
    float3 normal = normalize(float3(-gradient * 42.0 * unit, 1.0));
    float2 around = (p - body.xy) / body.zw;
    float top = (1.0 - smoothstep(-0.05, 0.75, around.y)) * (1.0 - around.x * 0.12) * 0.18 + 0.02;
    float3 topDim = pow(clamp(1.0 - float3(1.0, 1.0, 0.72) * top, 0.0, 1.0), float3(1.0 / 2.2));
    glass *= topDim;
    float inner = 0.1;
    float innerBand = smoothstep(bevel * -0.19, bevel * -0.024, dist);
    float deepBand = smoothstep(bevel * -0.73, bevel * -0.13, dist);
    float ringX = (dist + bevel * 0.45) / (bevel * 0.26);
    float ring = exp(-ringX * ringX);
    glass *= pow(clamp(1.0 - innerBand * (up + left * 0.6 + right * 0.3 + down * 0.15) * inner * 2.2, 0.0, 1.0), 1.0 / 2.2);
    glass *= pow(clamp(1.0 - deepBand * left * inner * 2.0, 0.0, 1.0), 1.0 / 2.2);
    glass *= pow(clamp(1.0 - ring * (right * 0.9 + up * 0.5 + left * 0.4 + down * 0.3) * inner * 1.5, 0.0, 1.0), 1.0 / 2.2);
    glass += float3(1.0, 0.92, 0.86) * smoothstep(0.72, 0.98, depth) * down * 0.08;
    float rimW = max(1.1, unit);
    float rimLine = 1.0 - smoothstep(0.0, rimW * 1.6, abs(dist + rimW * 1.8));
    float airy = (p.y - body.y) / max(0.01, 30.0 * unit);
    float studio = right * right * exp(-airy * airy) * 0.9 + down * down * 0.2 + left * left * 0.55;
    float facing = dot(dir, normalize(aim.xy - body.xy + float2(0.000001)));
    float aimed = facing * facing * (facing >= 0.0 ? 0.9 : 0.55);
    float lean = aim.z * 0.4;
    glass += rimLine * mix(studio, aimed, lean) * 0.55;
    glass += pow(clamp(1.0 - normal.z, 0.0, 1.0), 6.0) * mix(right, max(facing, 0.0), lean) * 0.02;

    float received = join0.y * exp(-length(p - join0.zw) / body.w) +
                     join1.y * exp(-length(p - join1.zw) / body.w);
    float glowHere = glow(p, flash0) + glow(p, flash1) + glow(p, flash2) + received;
    float glassL = max(dot(glass, float3(0.2126, 0.7152, 0.0722)), 0.0001);
    glass *= pow(glassL, 1.0 / (1.0 + glowHere)) / glassL;
    float fall = length(p - light.xy) / light.w;
    float white = light.z * mix(0.30, 0.16, dark) * exp(-fall * fall * 5.0);
    glass = mix(glass, float3(1.0), white);
    return half4(half3(clamp(glass, 0.0, 1.0) * opacity), half(opacity));
}
"""

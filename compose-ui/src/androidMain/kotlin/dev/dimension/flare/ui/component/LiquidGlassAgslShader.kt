package dev.dimension.flare.ui.component

import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.roundToIntSize
import dev.chrisbanes.haze.HazeEffectDrawScope
import dev.chrisbanes.haze.HazeEffectFactory
import dev.chrisbanes.haze.HazeEffectLayoutScope
import dev.chrisbanes.haze.HazeEffectRenderer
import dev.chrisbanes.haze.HazeEffectRuntimeDrawScope
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.InternalHazeApi
import dev.chrisbanes.haze.hazeEffect

@RequiresApi(33)
@Composable
internal fun Modifier.liquidGlassAgsl(
    style: LiquidGlassStyle,
    source: HazeState?,
    borderWidth: Dp,
): Modifier {
    if (source == null) return hazeEffect(LiquidGlassAgslFactory, HazeInput.Content, style)
    val proceduralLayer = rememberGraphicsLayer()
    val procedural = remember { LiquidGlassAgslRenderer() }
    // A source can be added, removed or filtered out. Haze skips custom rendering when no
    // source is selected, so paint the same procedural lens when the source pass did not run.
    return drawWithContent {
        style.pass.rendered = false
        drawContent()
        if (!style.pass.rendered && !size.isEmpty()) {
            val padding = liquidGlassPadding(size.height)
            val offset = Offset(padding, padding)
            val bounds = Rect(offset, size)
            val extent = Size(size.width + 2 * padding, size.height + 2 * padding)
            with(procedural) {
                drawLens(style, bounds, extent, proceduralLayer, false, borderWidth)
            }
        }
    }.hazeEffect(LiquidGlassAgslFactory, HazeInput.Sources(source), style)
}

private fun Density.liquidGlassPadding(height: Float): Float =
    maxOf(36.dp.toPx(), (0.55f * height).coerceIn(24.dp.toPx(), 96.dp.toPx()) + 12.dp.toPx())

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

    override fun HazeEffectLayoutScope.calculateLayerBounds(style: LiquidGlassStyle): Rect =
        modifierBounds.inflate(liquidGlassPadding(modifierBounds.height))

    override fun HazeEffectDrawScope.draw(style: LiquidGlassStyle) {
        val context = this as HazeEffectRuntimeDrawScope
        if (context.layerSize.isEmpty() || modifierBounds.isEmpty) return
        style.pass.rendered = true
        val target = layer ?: context.requireGraphicsContextForLayer().createGraphicsLayer().also { layer = it }
        val captured = style.sampleBackdrop && context.hasDrawableInput
        drawLens(style, modifierBounds, context.layerSize, target, captured) {
            val capture = this
            with(context) { capture.drawInput() }
        }
    }

    fun DrawScope.drawLens(
        style: LiquidGlassStyle,
        bounds: Rect,
        extent: Size,
        target: GraphicsLayer,
        captured: Boolean,
        borderWidth: Dp = 0.75.dp,
        drawBackdrop: DrawScope.() -> Unit = {},
    ) {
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
            drawLiquidGlassFallback(style, Rect(Offset.Zero, bounds.size), borderWidth)
            return
        }
        val scene = style.scene(bounds, density)
        val geometry = scene.lens
        val frame = style.motion.frame
        target.record(size = extent.roundToIntSize()) {
            drawRect(style.surface)
            if (style.material == GlassMaterial.Clear && captured) {
                drawBackdrop()
            } else if (style.material == GlassMaterial.Clear) {
                drawGlassEnvironment(style, bounds)
            }
        }
        effectShader.apply {
            setFloatUniform("body", geometry.center.x, geometry.center.y, geometry.half.x, geometry.half.y)
            setFloatUniform("droplet", scene.droplet.x, scene.droplet.y, scene.dropRadius, scene.bridge)
            setFloatUniform("unit", bounds.height / 120f)
            setFloatUniform("press", frame.press.coerceIn(0f, 1f))
            setFloatUniform("backdropSize", extent.width, extent.height)
            setFloatUniform("captured", if (captured) 1f else 0f)
            setFloatUniform("mirrorReach", (0.55f * bounds.height).coerceIn(24.dp.toPx(), 96.dp.toPx()))
            setFloatUniform("shadowStrength", if (style.member.action) 0.8f else (style.elevation.toPx() / 3.dp.toPx()).coerceIn(0f, 1.5f))
            setFloatUniform(
                "frontNeighbors",
                if (scene.neighbors.getOrNull(0)?.drawnOver == true) 1f else 0f,
                if (scene.neighbors.getOrNull(1)?.drawnOver == true) 1f else 0f,
            )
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
        translate(-bounds.left, -bounds.top) {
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
uniform float2 backdropSize, frontNeighbors;
uniform float unit, press, clearGlass, opaque, dark, tint, captured, mirrorReach, shadowStrength;
const float3 LUMA = float3(0.2126, 0.7152, 0.0722);

float power(float base, float exponent) {
    return pow(max(base, 0.0001), exponent);
}
float shade(float amount) {
    return power(clamp(amount, 0.0, 1.0), 1.0 / 2.2);
}
float3 shadeRgb(float3 amount) {
    return pow(max(clamp(amount, 0.0, 1.0), float3(0.0001)), float3(1.0 / 2.2));
}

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
    float u = 1.0 - power(clamp(-d / bevel, 0.0, 1.0), 1.0 / 1.4);
    return sqrt(max(0.0, 1.0 - u * u));
}
float3 sampleBackdrop(float2 p) {
    return float3(backdrop.eval(clamp(p, float2(0.5), max(backdropSize - 0.5, 0.5))).rgb);
}
float3 softSample(float2 p, float sigma) {
    if (sigma < 0.48) return sampleBackdrop(p);
    float3 sum = float3(0.0);
    float total = 0.0;
    for (int i = 0; i < 12; ++i) {
        float f = float(i) + 0.5;
        float radial = f / 12.0;
        float angle = f * 2.39996323;
        float weight = exp(-1.5 * radial);
        float2 offset = sqrt(radial) * (2.5 * sigma) * float2(cos(angle), sin(angle));
        sum += sampleBackdrop(p + offset) * weight;
        total += weight;
    }
    return sum / total;
}
float3 prism(float2 base, float2 spread, float sigma) {
    if (length(spread) < 0.35) return softSample(base, sigma);
    float3 a = softSample(base + spread, sigma);
    float3 b = softSample(base + spread * 0.6667, sigma);
    float3 c = softSample(base + spread * 0.3333, sigma);
    float3 d = softSample(base, sigma);
    float3 f = softSample(base - spread * 0.3333, sigma);
    float3 g = softSample(base - spread * 0.6667, sigma);
    float3 k = softSample(base - spread, sigma);
    return float3(
        (a.r + b.r * 0.6667 + c.r * 0.3333) * 0.5,
        (b.g * 0.3333 + c.g * 0.6667 + d.g + f.g * 0.6667 + g.g * 0.3333) / 3.0,
        (f.b * 0.3333 + g.b * 0.6667 + k.b) * 0.5
    );
}
float3 mirrorPatch(float2 center, float2 tangent) {
    return sampleBackdrop(center) * 0.4 +
        (sampleBackdrop(center + tangent) + sampleBackdrop(center - tangent)) * 0.3;
}
float shareWith(float own, float nearDist, float drawnOver) {
    float difference = own - nearDist;
    // The lower canvas stays solid until the upper canvas has fully covered the seam.
    if (drawnOver > 0.5) return 1.0 - smoothstep(2.0, 4.0, difference);
    return 1.0 - smoothstep(-2.0, 2.0, difference);
}
float glow(float2 p, float4 flash) {
    float2 d = (p - flash.xy) / flash.w;
    return flash.z * exp(-dot(d, d) * 5.0);
}
half4 main(float2 p) {
    float own = ownShape(p);
    float share = 1.0;
    if (join0.x > 0.0) share *= shareWith(own, box(p, neighbor0), frontNeighbors.x);
    if (join1.x > 0.0) share *= shareWith(own, box(p, neighbor1), frontNeighbors.y);
    if (share <= 0.0) return half4(0.0);

    float dist = shape(p);
    float mask = 1.0 - smoothstep(-0.5, 0.5, dist);
    float shadow = 0.0;
    if (dist > 0.0 && dist < 45.0 * unit && shadowStrength > 0.0) {
        float caster = max(shape(p - float2(0.0, mix(11.0, 22.0, press) * unit)), 0.0);
        float softness = max(0.01, mix(20.4, 34.0, press) * unit);
        float falloff = caster / softness;
        shadow = exp(-3.5 * falloff * falloff) * mix(0.066, 0.12, press) *
            shadowStrength * (1.0 - mask) * share * (1.0 - smoothstep(32.0, 45.0, dist / unit));
    }
    float opacity = mask * share;
    if (mask <= 0.0) return half4(0.0, 0.0, 0.0, half(shadow));
    if (opaque > 0.5) return half4(half3(glassColor * opacity), half(opacity + shadow * (1.0 - opacity)));

    float bevel = max(0.01, mix(50.4, 62.0, press) * unit);
    float depth = 1.0 - heightField(dist, bevel);
    float edge = 1.0 - smoothstep(0.0, bevel * 0.42, -dist);
    float eps = max(0.3, 1.25 * unit);
    float dx = shape(p + float2(eps, 0.0));
    float dy = shape(p + float2(0.0, eps));
    float2 dir = normalize(float2(dx - dist, dy - dist) + float2(0.000001));
    float2 bend = -dir * mix(46.0, 38.0, press) * unit * power(edge, 1.45);
    float sigma = mix(0.45, 3.2, power(edge, 1.3)) * unit;
    float3 glass;
    if (clearGlass > 0.5) {
        glass = prism(p + bend, bend * 0.16, sigma);
        float luminance = dot(glass, LUMA);
        glass = mix(max(mix(float3(luminance), glass, 1.24), 0.0), glassColor, tint);
    } else {
        glass = mix(surfaceColor, glassColor, 1.0 - edge * 0.2);
    }

    float up = max(-dir.y, 0.0), down = max(dir.y, 0.0);
    float left = max(-dir.x, 0.0), right = max(dir.x, 0.0);
    float2 gradient = (float2(heightField(dx, bevel), heightField(dy, bevel)) - (1.0 - depth)) / eps;
    float3 normal = normalize(float3(-gradient * 42.0 * unit, 1.0));
    float2 around = (p - body.xy) / body.zw;
    float top = (1.0 - smoothstep(-0.05, 0.75, around.y)) * (1.0 - around.x * 0.12) * 0.18 + 0.02;
    float3 topDim = shadeRgb(1.0 - float3(1.0, 1.0, 0.72) * top);
    glass *= topDim;
    float inner = 0.1;
    float innerBand = smoothstep(bevel * -0.19, bevel * -0.024, dist);
    float deepBand = smoothstep(bevel * -0.73, bevel * -0.13, dist);
    float ringX = (dist + bevel * 0.45) / (bevel * 0.26);
    float ring = exp(-ringX * ringX);
    glass *= shade(1.0 - innerBand * (up + left * 0.6 + right * 0.3 + down * 0.15) * inner * 2.2);
    glass *= shade(1.0 - deepBand * left * inner * 2.0);
    glass *= shade(1.0 - ring * (right * 0.9 + up * 0.5 + left * 0.4 + down * 0.3) * inner * 1.5);
    glass += float3(1.0, 0.92, 0.86) * smoothstep(0.72, 0.98, depth) * down * 0.08;
    const float rimW = 1.1;
    float rimLine = 1.0 - smoothstep(0.0, rimW * 1.25, abs(dist + rimW * 1.15));
    float airy = (p.y - body.y) / max(0.01, 30.0 * unit);
    float studio = right * right * exp(-airy * airy) * 0.9 + down * down * 0.2 + left * left * 0.55;
    float facing = dot(dir, normalize(aim.xy - body.xy + float2(0.000001)));
    float aimed = facing * facing * (facing >= 0.0 ? 0.9 : 0.55);
    float lean = aim.z * 0.4;
    float3 rimColor = float3(1.0);
    float mirrorDepth = max(0.01, 0.58 * min(body.z, body.w));
    if (clearGlass > 0.5 && dist > -mirrorDepth) {
        float into = clamp(-dist / mirrorDepth, 0.0, 1.0);
        float reach = mirrorReach * (1.0 - into);
        float2 rimAt = p - dir * dist;
        float2 tangent = float2(-dir.y, dir.x) * mirrorReach * 0.23;
        float3 weights = float3(0.25, 0.35, 0.40);
        float3 seen = float3(0.0);
        float3 under = float3(0.0);
        for (int i = 0; i < 3; ++i) {
            float ahead = reach * (0.4 + 0.3 * float(i));
            seen += mirrorPatch(rimAt + dir * ahead, tangent) * weights[i];
            under += mirrorPatch(rimAt - dir * min(ahead, min(body.z, body.w)), tangent) * weights[i];
        }
        float3 lies = abs(under - surfaceColor);
        under = mix(surfaceColor, under, smoothstep(0.08, 0.24, max(max(lies.r, lies.g), lies.b)));
        float peak = max(max(seen.r, seen.g), seen.b);
        float3 bounce = mix(float3(1.0), seen / max(peak, 0.001), smoothstep(0.08, 0.5, peak));
        rimColor = mix(rimColor, bounce, down * 0.6);
        rimColor = mix(rimColor, bounce * 0.6, mix(left, max(-facing, 0.0), lean) * 0.85);

        float3 delta = (seen - under) * 1.8;
        float strength = max(max(abs(delta.r), abs(delta.g)), abs(delta.b));
        float3 hue = delta / max(strength, 0.0001);
        float band = (1.0 - into) * 0.7 * smoothstep(0.0, rimW * 1.8, -dist);
        float reflection = max(rimLine, band) * min(strength, 1.0);
        glass *= 1.0 - max(-hue, 0.0) * reflection * 0.65;
        glass += max(clamp(under + hue, 0.0, 1.0) - glass, 0.0) * reflection;
    }
    float fresnel = power(clamp(1.0 - normal.z, 0.0, 1.0), 6.0);
    glass += rimColor * (rimLine * mix(studio, aimed, lean) * 0.55 +
        fresnel * mix(right, max(facing, 0.0), lean) * 0.02);

    float received = join0.y * exp(-length(p - join0.zw) / body.w) +
                     join1.y * exp(-length(p - join1.zw) / body.w);
    float glowHere = glow(p, flash0) + glow(p, flash1) + glow(p, flash2) + received;
    float glassL = max(dot(glass, LUMA), 0.0001);
    glass *= power(glassL, 1.0 / (1.0 + glowHere)) / glassL;
    float fall = length(p - light.xy) / light.w;
    float white = light.z * mix(0.30, 0.16, dark) * exp(-fall * fall * 5.0);
    glass = mix(glass, float3(1.0), white);
    if (clearGlass > 0.5 && captured < 0.5) {
        opacity *= clamp(mix(0.26, 0.82, max(edge, rimLine)) + white, 0.0, 1.0);
    }
    return half4(half3(clamp(glass, 0.0, 1.0) * opacity), half(opacity + shadow * (1.0 - opacity)));
}
"""

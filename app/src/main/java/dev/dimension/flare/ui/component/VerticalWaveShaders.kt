package dev.dimension.flare.ui.component

import android.graphics.BlendMode
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import androidx.annotation.RequiresApi
import androidx.compose.ui.graphics.asComposeRenderEffect

// Vertical "glow" port of Libraries.dev's distortion-waves (model.ts and shader.ts).
// Copyright (c) 2026 Jakub Antalik. MIT license in assets/licenses/distortion-waves.txt.
@RequiresApi(33)
internal class VerticalWaveShaders {
    private val lens = RuntimeShader(FIELD + LENS)
    private val band = RuntimeShader(FIELD + BAND)
    private val revealNew = RuntimeShader(FIELD + REVEAL)
    private val revealOld = RuntimeShader(FIELD + REVEAL)
    private val paint = Paint()
    private val lumps = FloatArray(7 * 3)
    private var blurScale = 0f
    private lateinit var nearBlur: RenderEffect
    private lateinit var farBlur: RenderEffect

    private fun RuntimeShader.setField(
        model: VerticalWaveModel,
        frame: VerticalWaveFrame,
        pxPerPoint: Float,
    ) {
        setFloatUniform("px", pxPerPoint)
        setFloatUniform("extent", model.width, model.height)
        setFloatUniform("origin", model.centerX, model.centerY)
        setFloatUniform("front", frame.spine, frame.radius, frame.squash, frame.swell)
        setFloatUniform("time", frame.time)
    }

    fun lens(
        model: VerticalWaveModel,
        frame: VerticalWaveFrame,
        pxPerPoint: Float,
    ): androidx.compose.ui.graphics.RenderEffect? {
        if (frame.energy == 0f && frame.gravity == 0f) return null
        lens.setField(model, frame, pxPerPoint)
        lens.setFloatUniform("motion", frame.energy, frame.gravity)

        // Each layer samples the live content through the same five spectral taps.
        // Composite near over sharp, then far over near using the front's blur mask.
        fun layer(
            from: Float,
            to: Float,
        ): RenderEffect {
            lens.setFloatUniform("blurRange", from, to)
            val effect = RenderEffect.createRuntimeShaderEffect(lens, "content")
            if (to == 0f) return effect
            return RenderEffect.createChainEffect(effect, if (from == 0f) nearBlur else farBlur)
        }

        var result = layer(0f, 0f)
        if (frame.energy > 0f) {
            if (blurScale != pxPerPoint) {
                blurScale = pxPerPoint
                nearBlur = RenderEffect.createBlurEffect(7f * blurScale, 7f * blurScale, Shader.TileMode.CLAMP)
                farBlur = RenderEffect.createBlurEffect(18f * blurScale, 18f * blurScale, Shader.TileMode.CLAMP)
            }
            result = RenderEffect.createBlendModeEffect(result, layer(0f, 7f), BlendMode.SRC_OVER)
            if (frame.energy * 18f > 7f) {
                result = RenderEffect.createBlendModeEffect(result, layer(7f, 18f), BlendMode.SRC_OVER)
            }
        }
        return result.asComposeRenderEffect()
    }

    fun drawBand(
        canvas: Canvas,
        model: VerticalWaveModel,
        frame: VerticalWaveFrame,
        pxPerPoint: Float,
    ) {
        if (frame.glow == 0f && frame.rim == 0f) return
        band.setField(model, frame, pxPerPoint)
        band.setFloatUniform("corner", model.cornerRadius)
        band.setFloatUniform("strength", frame.glow, frame.rim)
        band.setFloatUniform("clearRadius", frame.clearRadius, frame.hairClearRadius)
        band.setFloatUniform("halfLine", 0.75f / model.thinScale)
        model.fillLumps(frame.time, lumps)
        band.setFloatUniform("lumps", lumps)
        paint.shader = band
        canvas.drawRect(0f, 0f, model.width * pxPerPoint, model.height * pxPerPoint, paint)
    }

    fun reveal(
        model: VerticalWaveModel,
        frame: VerticalWaveFrame,
        pxPerPoint: Float,
        contentOffsetX: Float,
        contentOffsetY: Float,
        inverted: Boolean = false,
    ): androidx.compose.ui.graphics.RenderEffect? {
        if (frame.time >= VerticalWaveModel.REVEAL_END_SECONDS) return null
        val flight = (frame.time - VerticalWaveModel.GATHER.toFloat()).coerceAtLeast(0f)
        val launchRamp = (flight / 0.08f).coerceIn(0f, 1f)
        val launchMask = launchRamp * launchRamp * (3f - 2f * launchRamp)
        val shader = if (inverted) revealOld else revealNew
        shader.setField(model, frame, pxPerPoint)
        shader.setFloatUniform("contentOffset", contentOffsetX, contentOffsetY)
        shader.setFloatUniform("revealEdge", -52f, 28f, launchMask, if (inverted) 1f else 0f)
        return RenderEffect.createRuntimeShaderEffect(shader, "content").asComposeRenderEffect()
    }
}

private const val FIELD = """
uniform float px;
uniform float2 extent;
uniform float2 origin;
uniform float4 front;
uniform float time;

float2 wavePoint(float2 pos) {
    return float2(pos.x / px, extent.y - pos.y / px);
}

// Signed distance in points, with the gradient normal to the expanding front.
float field(float2 q, out float2 normal, out float g) {
    float mx = q.x * front.z;
    float2 v = float2(max(abs(mx) - front.x, 0.0), q.y);
    float len = max(length(v), 0.001);
    float2 grad = float2(v.x * sign(q.x) * front.z, v.y) / len;
    g = max(length(grad), 0.001);
    normal = grad / g;
    // Two frequencies drift in opposite directions, giving each shoulder a different bend.
    float s = mx * 0.0058;
    float bend = 0.62 * sin(s + time * 1.1) + 0.38 * sin(s * 2.1 - time * 1.5 + 1.7);
    return (len - front.y) / g + front.w * bend;
}
"""

private const val LENS = """
uniform shader content;
uniform float2 motion;
uniform float2 blurRange;

float4 readAt(float2 s) {
    float2 p = clamp(s, float2(0.5), extent - 0.5);
    return content.eval(float2(p.x, extent.y - p.y) * px);
}

half4 main(float2 pos) {
    float2 p = wavePoint(pos);
    float2 q = p - origin;
    float2 normal;
    float g;
    float d = field(q, normal, g);
    float mask = 1.0;
    if (blurRange.y > 0.0) {
        float bu = d / (d > 0.0 ? 90.0 : 240.0);
        float radius = motion.x * 18.0 * exp(-bu * bu);
        mask = smoothstep(blurRange.x, blurRange.y, radius);
        if (mask < 0.0005) return half4(0);
    }
    float u = d / (150.0 * (d > 0.0 ? 0.85 : 1.5));
    float2 swollen = normal * motion.x * 34.0 * exp(-u * u);
    float r = max(length(q), 1.0);
    float2 inward = q / r * motion.y;
    float2 s = p - swollen + inward * exp(-r / 900.0);
    float2 split = (swollen - inward * exp(-r / 240.0)) * 0.78;
    if (dot(split, split) < 0.0625) return half4(readAt(s) * mask);
    float4 a = readAt(s - split);
    float4 b = readAt(s - split * 0.5);
    float4 c = readAt(s);
    float4 e = readAt(s + split * 0.5);
    float4 f = readAt(s + split);
    float3 rgb = float3(
        0.571 * a.r + 0.343 * b.r + 0.086 * c.r,
        0.206 * b.g + 0.588 * c.g + 0.206 * e.g,
        0.086 * c.b + 0.343 * e.b + 0.571 * f.b
    );
    return half4(rgb, (a.a + b.a + c.a + e.a + f.a) * 0.2) * mask;
}
"""

private const val BAND = """
uniform float corner;
uniform float2 strength;
uniform float2 clearRadius;
uniform float halfLine;
uniform float3 lumps[7];
const float PI = 3.14159265;

// Where a point is along the edge, clockwise from the top centre, pt; .y is
// the whole perimeter. From BorderBeamKit's borderPathCoord.
float2 perimeterAt(float2 p, float2 halfSize, float r) {
  float ex = max(halfSize.x - r, 0.0);
  float ey = max(halfSize.y - r, 0.0);
  float arc = 0.5 * PI * r;
  float P = 4.0 * (ex + ey + arc);
  float ax = abs(p.x);
  float ay = abs(p.y);
  if (ax > ex && ay > ey) {
    float2 v = p - float2(sign(p.x) * ex, sign(p.y) * ey);
    float a;
    float base;
    if (p.x >= 0.0 && p.y < 0.0) { a = atan(v.x, -v.y); base = ex; }
    else if (p.x >= 0.0) { a = atan(v.y, v.x); base = ex + arc + 2.0 * ey; }
    else if (p.y >= 0.0) { a = atan(-v.x, v.y); base = 3.0 * ex + 2.0 * arc + 2.0 * ey; }
    else { a = atan(-v.y, -v.x); base = 3.0 * ex + 3.0 * arc + 4.0 * ey; }
    return float2(base + r * clamp(a, 0.0, 0.5 * PI), P);
  }
  bool sideHit = ax > ex ? true : (ay > ey ? false : (halfSize.x - ax) < (halfSize.y - ay));
  if (sideHit) return float2(p.x >= 0.0 ? ex + arc + (p.y + ey) : 3.0 * ex + 3.0 * arc + 2.0 * ey + (ey - p.y), P);
  return float2(p.y < 0.0 ? (p.x >= 0.0 ? p.x : P + p.x) : ex + 2.0 * arc + 2.0 * ey + (ex - p.x), P);
}

// How thick the colour on the edges is at s along the perimeter, as a share
// of rimWidth: BorderBeamKit's glow, wrapped round the view.
float rimThickness(float s, float P) {
  float t = 0.08;
  for (int i = 0; i < 7; i++) {
    float ds = s - lumps[i].x;
    ds -= P * floor(ds / P + 0.5);
    float k = ds / lumps[i].y;
    t += lumps[i].z * exp(-k * k);
  }
  return t / 1.0498;
}

// Interleaved gradient noise: enough to hide banding, not enough to see.
float dither(float2 p) {
  return fract(52.9829189 * fract(dot(p, float2(0.06711056, 0.00583715)))) - 0.5;
}

// Colorful in OKLab, precomputed with the reference oklab() conversion.
float3 palAt(float k) {
    if (k == 0.0) return float3(0.859714584, 0.004340676, 0.172722239);
    if (k == 1.0) return float3(0.796673992, -0.046122454, -0.099906590);
    if (k == 2.0) return float3(0.588609211, 0.186568270, -0.189554649);
    if (k == 3.0) return float3(0.687489825, 0.176526872, -0.015369981);
    if (k == 4.0) return float3(0.821529575, 0.066946073, 0.094665043);
    if (k == 5.0) return float3(0.739845798, 0.023117652, -0.134589373);
    return float3(0.836470653, -0.075049183, -0.051507357);
}

// One colour from the ring of OKLab colours, mixed so neighbours never pass
// through grey.
float3 paletteAt(float u) {
  float x = fract(u) * 7.0;
  float i = min(floor(x), 7.0 - 1.0);
  float j = i + 1.0;
  if (j >= 7.0) j = 0.0;
  float m = fract(x);
  m = m * m * (3.0 - 2.0 * m);
  return mix(palAt(i), palAt(j), m);
}

float3 oklabToSRGB(float3 c) {
  float l = c.x + 0.3963377774 * c.y + 0.2158037573 * c.z;
  float m = c.x - 0.1055613458 * c.y - 0.0638541728 * c.z;
  float s = c.x - 0.0894841775 * c.y - 1.2914855480 * c.z;
  l = l * l * l;
  m = m * m * m;
  s = s * s * s;
  float3 lin = clamp(float3(
    4.0767416621 * l - 3.3077115913 * m + 0.2309699292 * s,
    -1.2684380046 * l + 2.6097574011 * m - 0.3413193965 * s,
    -0.0041960863 * l - 0.7034186147 * m + 1.7076147010 * s
  ), 0.0, 1.0);
  return mix(12.92 * lin, 1.055 * pow(lin, float3(1.0 / 2.4)) - 0.055, step(float3(0.0031308), lin));
}

float gaussian(float x) {
    return exp(-x * x);
}

half4 main(float2 pos) {
    float2 p = wavePoint(pos);
    float2 q = p - origin;
    float2 normal;
    float g;
    float d = field(q, normal, g);
    float2 c = p - extent * 0.5;
    float2 cornerDelta = abs(c) - (extent * 0.5 - corner);
    float inset = max(corner - length(max(cornerDelta, 0.0)) - min(max(cornerDelta.x, cornerDelta.y), 0.0), 0.0);
    float along = q.x * 0.0068;
    float bandA = 0.0;
    if (strength.x > 0.0 && d < 130.0) {
        if (d >= 0.0) {
            float k = 1.0 - d / 130.0;
            bandA = k * k * k * (k * (k * 6.0 - 15.0) + 10.0);
        } else {
            float lobes = 0.5 + 0.5 * sin(along * 1.3 + time * 1.4) * cos(along * 0.6 - time * 0.7 + 1.2);
            bandA = pow(max(1.0 + d / (300.0 * mix(0.6, 1.3, lobes)), 0.0), 2.3);
        }
        bandA *= strength.x * 0.92 * mix(0.6, 1.0, exp(-inset / 140.0));
    }
    float rimA = 0.0;
    float hairA = 0.0;
    float shimmer = 0.5;
    if (strength.y > 0.0 && inset < 14.0 * 2.2 * 2.9) {
        float2 edge = perimeterAt(c, extent * 0.5, corner);
        float thickness = max(rimThickness(edge.x, edge.y), 0.04);
        float reached = 1.0 - smoothstep(-91.0, 65.0, d);
        float2 kept = smoothstep(float2(-343.0), float2(343.0), d + (front.y - clearRadius) / g);
        shimmer = 0.5 + 0.5 * sin(time * 3.4 - edge.x / edge.y * 4.0 * PI);
        rimA = gaussian(inset / (14.0 * thickness)) * reached * kept.x * strength.y
            * mix(1.0, 0.7 + 0.3 * shimmer, 0.6);
        float line = 1.0 - smoothstep(halfLine, halfLine + 0.75, inset);
        hairA = line * reached * kept.y * strength.y * 0.9
            * mix(0.5, 1.0, smoothstep(0.1, 1.5, thickness))
            * mix(1.0, 0.55 + 0.45 * shimmer, 0.6);
    }
    float a = 1.0 - (1.0 - bandA) * (1.0 - rimA);
    float total = 1.0 - (1.0 - a) * (1.0 - hairA);
    if (total <= 0.0005) return half4(0);

    float flow = 0.62 + along * 0.2 + time * 0.13 + d * 0.0015 + 0.05 * sin(q.y * 0.009 + time);
    float3 lab = paletteAt(flow);
    lab = mix(lab, float3(0.750465023, 0.172207601, -0.018799493), 0.5 * gaussian((d - 30.0) / 50.0));
    lab = mix(lab, float3(0.768493220, -0.065744070, -0.114393813), 0.5 * gaussian((d + 84.0) / 72.0));
    lab.yz *= 1.22;
    lab = mix(lab, float3(0.99, 0.0, 0.0), 0.7 * gaussian((d + 8.0) / 26.0));
    float around = atan(c.y / extent.y, c.x / extent.x);
    float3 rimLab = paletteAt(around / (2.0 * PI) + time * 0.27 + inset * 0.0012);
    rimLab.yz *= 1.1;
    lab = mix(lab, rimLab, rimA / (rimA + bandA + 0.0001));
    float3 rgb = oklabToSRGB(lab);
    if (hairA > 0.0) {
        float3 lineInk = float3(1.0);
        float3 hair = mix(oklabToSRGB(rimLab), lineInk, 0.95 * (0.5 + 0.5 * shimmer));
        rgb = (rgb * a * (1.0 - hairA) + hair * hairA) / total;
    }
    float noise = dither(pos) * 2.0 / 255.0;
    float alpha = clamp(total + noise, 0.0, 1.0);
    return half4(clamp(rgb + noise, 0.0, 1.0) * alpha, alpha);
}
"""

private const val REVEAL = """
uniform shader content;
uniform float2 contentOffset;
uniform float4 revealEdge;

half4 main(float2 pos) {
    float launch = revealEdge.z;
    float invert = revealEdge.w;
    float reveal = 0.0;
    if (launch > 0.001) {
        float2 p = wavePoint(pos + contentOffset);
        float2 q = p - origin;
        float2 normal;
        float g;
        float d = field(q, normal, g);
        reveal = (1.0 - smoothstep(revealEdge.x, revealEdge.y, d)) * launch;
    }
    float mask = mix(reveal, 1.0 - reveal, invert);
    if (mask <= 0.001) return half4(0);
    return half4(content.eval(pos) * mask);
}
"""

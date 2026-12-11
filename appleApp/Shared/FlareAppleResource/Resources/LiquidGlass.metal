#include <metal_stdlib>
#include <SwiftUI/SwiftUI.h>
using namespace metal;

// Adapted from bilalgursen/liquid-glass (MIT); see LiquidGlass-MIT.txt.
// xyz of each geometry vector hold the center and radius or other half extent.
static float capsule(float2 p, float4 geometry) {
    float r = min(geometry.z, geometry.w);
    float2 q = abs(p - geometry.xy) - geometry.zw + r;
    return length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - r;
}

static float melt(float a, float b, float k) {
    if (k <= 0.0001) return min(a, b);
    float h = clamp(0.5 + 0.5 * (a - b) / k, 0.0, 1.0);
    return mix(a, b, h) - k * h * (1.0 - h);
}

static float ownDistance(float2 p, float4 body, float4 drop) {
    float d = capsule(p, body);
    return drop.z > 0.0 ? melt(d, length(p - drop.xy) - drop.z, drop.w) : d;
}

static float shape(float2 p, float4 body, float4 drop, float4 near0, float4 near1, float2 join) {
    float d = ownDistance(p, body, drop);
    if (join.x > 0.0) d = melt(d, capsule(p, near0), join.x);
    if (join.y > 0.0) d = melt(d, capsule(p, near1), join.y);
    return d;
}

static float coverage(float2 p, float d, float4 body, float4 drop, float4 near0, float4 near1, float2 join) {
    float own = ownDistance(p, body, drop);
    // Both lenses contribute in a narrow band about the bridge's bisector.
    float weight = 1.0;
    if (join.x > 0) weight *= smoothstep(-0.75, 0.75, capsule(p, near0) - own);
    if (join.y > 0) weight *= smoothstep(-0.75, 0.75, capsule(p, near1) - own);
    return sqrt(weight) * (1.0 - smoothstep(-0.45, 0.45, d));
}

static float safePow(float x, float y) {
    return x > 1e-6 ? pow(x, y) : 0.0;
}

static float dim(float k) {
    return safePow(clamp(k, 0.0, 1.0), 1.0 / 2.2);
}

static float relief(float d, float bevel) {
    float t = safePow(clamp(-d / bevel, 0.0, 1.0), 1.0 / 1.4);
    return sqrt(max(0.0, 1.0 - (1.0 - t) * (1.0 - t)));
}

struct Optics {
    float d, a, edge, bevel;
    float2 direction;
    float3 normal;
};

static Optics optics(float2 p, float4 body, float4 drop, float4 near0, float4 near1, float4 joins, float4 options) {
    float d = shape(p, body, drop, near0, near1, joins.xy);
    float a = coverage(p, d, body, drop, near0, near1, joins.xy);
    float bevel = max(0.1, mix(50.4, 62.0, options.y) * options.x);
    float dx = shape(p + float2(0.4, 0), body, drop, near0, near1, joins.xy);
    float dy = shape(p + float2(0, 0.4), body, drop, near0, near1, joins.xy);
    float depth = relief(d, bevel);
    return {d, a, 1.0 - smoothstep(0.0, bevel * 0.35, -d), bevel,
        normalize(float2(dx - d, dy - d) + 1e-6),
        normalize(float3(depth - relief(dx, bevel), depth - relief(dy, bevel), 0.4 / bevel))};
}

static float gaussian(float2 p, float4 flash) {
    float2 q = (p - flash.xy) / max(flash.w, 1.0);
    return flash.z * exp(-dot(q, q));
}

static float3 shade(float3 glass, float2 p, float4 body, Optics o, float4 pointer, float4 light,
                    float4 f0, float4 f1, float4 f2, float4 joins, float4 near0, float4 near1, float scale, float3 rimColor) {
    float up = max(-o.direction.y, 0.0), down = max(o.direction.y, 0.0);
    float left = max(-o.direction.x, 0.0), right = max(o.direction.x, 0.0);
    float nx = (p.x - body.x) / max(body.z, 1.0);
    float ny = (p.y - body.y) / max(body.w, 1.0);
    float top = (1.0 - smoothstep(-0.05, 0.75, ny)) * (1.0 - nx * 0.12) * 0.048;
    glass *= float3(dim(1.0 - top), dim(1.0 - top), dim(1.0 - 0.72 * top));
    float inner = smoothstep(-0.19 * o.bevel, -0.024 * o.bevel, o.d);
    float deep = smoothstep(-0.73 * o.bevel, -0.13 * o.bevel, o.d);
    float ring = clamp(-o.d / o.bevel, 0.0, 1.0);
    float x = (ring - 0.45) / 0.26;
    glass *= dim(1.0 - inner * (up + 0.6 * left + 0.3 * right + 0.15 * down) * 0.16)
           * dim(1.0 - deep * left * 0.15)
           * dim(1.0 - exp(-x * x) * (0.9 * right + 0.5 * up + 0.4 * left + 0.3 * down) * 0.11);
    float depth = 1.0 - relief(o.d, o.bevel);
    glass += float3(1.0, 0.92, 0.86) * smoothstep(0.72, 0.98, depth) * down * 0.08;
    float rimW = max(0.42, scale * 0.9);
    float rim = 1.0 - smoothstep(0.0, rimW, abs(o.d + 0.25 * rimW));
    float2 aim = normalize(pointer.xy - body.xy + 1e-5);
    float facing = dot(o.direction, aim);
    float ys = (p.y - body.y) / max(1.0, body.w / 2.0);
    float studio = right * right * exp(-ys * ys) * 0.9 + down * down * 0.2 + left * left * 0.55;
    float rimDirection = mix(studio, facing * facing * (facing >= 0 ? 0.9 : 0.55), pointer.z * 0.4);
    glass += rimColor * (rim * rimDirection * 0.42 + safePow(1.0 - o.normal.z, 6.0) * right * 0.02);
    float glow = gaussian(p, f0) + gaussian(p, f1) + gaussian(p, f2);
    glow += joins.z * exp(-max(capsule(p, near0), 0.0) / max(1.0, body.w));
    glow += joins.w * exp(-max(capsule(p, near1), 0.0) / max(1.0, body.w));
    float luma = dot(clamp(glass, 0.0, 1.0), float3(0.2126, 0.7152, 0.0722));
    if (glow > 0.0 && luma > 1e-5) glass *= pow(luma, 1.0 / (1.0 + glow)) / luma;
    return clamp(mix(glass, float3(1.0), gaussian(p, light)), 0.0, 1.0);
}

[[stitchable]] half4 flareGlassMask(float2 p, half4 input, float4 body, float4 drop, float4 near0, float4 near1, float4 joins) {
    float d = shape(p, body, drop, near0, near1, joins.xy);
    return input * half(coverage(p, d, body, drop, near0, near1, joins.xy));
}

[[stitchable]] half4 flareGlassSurface(float2 p, half4 input, float4 body, float4 drop, float4 near0, float4 near1,
                                      float4 joins, float4 options, float4 tint, float4 pointer, float4 light,
                                      float4 f0, float4 f1, float4 f2) {
    Optics o = optics(p, body, drop, near0, near1, joins, options);
    if (o.a <= 0.0) return half4(0);
    float3 base = options.z > 0.5 ? tint.rgb : float3(options.w > 0.5 ? 0.09 : 0.72);
    float3 lit = shade(base, p, body, o, pointer, light, f0, f1, f2, joins, near0, near1, options.x, float3(1.0, 0.98, 0.94));
    if (options.z > 0.5) {
        float alpha = o.a * tint.a * (1.0 - o.edge * 0.2);
        return half4(half3(lit * alpha), half(alpha));
    }
    // The live material beneath supplies the backdrop when no mirror is installed.
    float3 lift = max(lit - base, 0.0);
    lift += float3(max(0.0, -o.direction.x), 0.18, max(0.0, o.direction.x)) * o.edge * 0.028;
    float brightness = max(max(lift.r, lift.g), lift.b);
    float highlights = min(brightness * 1.4, 0.75);
    float3 reflection = lift / max(brightness, 1e-5);
    float pigment = tint.a * (1.0 - highlights);
    return half4(half3((reflection * highlights + tint.rgb * pigment) * o.a), half((highlights + pigment) * o.a));
}

static float3 backdrop(SwiftUI::Layer layer, float2 p, float3 surface) {
    float4 color = float4(layer.sample(p));
    return color.rgb + (1.0 - color.a) * surface;
}

static float3 softened(SwiftUI::Layer layer, float2 p, float radius, float3 surface) {
    // Small isotropic disk approximates the reference's mip-filtered backdrop.
    float3 sum = backdrop(layer, p, surface) * 2.0;
    for (int i = 0; i < 4; ++i) {
        float angle = float(i) * 2.39996323;
        float2 offset = float2(cos(angle), sin(angle)) * radius * sqrt((float(i) + 0.5) / 4.0);
        sum += backdrop(layer, p + offset, surface);
    }
    return sum / 6.0;
}

static float3 prism(SwiftUI::Layer layer, float2 base, float2 spread, float soft, float3 surface) {
    if (length(spread) < 0.3) return backdrop(layer, base, surface);
    float3 a = softened(layer, base + spread, soft, surface);
    float3 b = softened(layer, base + spread * 0.6667, soft, surface);
    float3 c = softened(layer, base + spread * 0.3333, soft, surface);
    float3 d = softened(layer, base, soft, surface);
    float3 f = softened(layer, base - spread * 0.3333, soft, surface);
    float3 g = softened(layer, base - spread * 0.6667, soft, surface);
    float3 k = softened(layer, base - spread, soft, surface);
    return float3((a.r + b.r * 0.6667 + c.r * 0.3333) * 0.5,
                  (b.g * 0.3333 + c.g * 0.6667 + d.g + f.g * 0.6667 + g.g * 0.3333) / 3.0,
                  (f.b * 0.3333 + g.b * 0.6667 + k.b) * 0.5);
}

static float3 mirror(SwiftUI::Layer layer, float2 p, Optics o, float4 body,
                     float4 near0, float4 near1, float2 join, float3 surface) {
    float3 white = float3(1.0, 0.98, 0.94);
    if (o.d < -2.2) return white;
    float reach = clamp(body.w * 0.72, 6.0, 32.0);
    float2 outside = p + o.direction * reach;
    float facing = 0.0;
    if (join.x > 0.0) facing = max(facing, dot(o.direction, normalize(near0.xy - body.xy + 1e-5)));
    if (join.y > 0.0) facing = max(facing, dot(o.direction, normalize(near1.xy - body.xy + 1e-5)));
    float3 seen = softened(layer, outside, 1.7, surface);
    float peak = max(max(seen.r, seen.g), seen.b);
    return mix(white, seen / max(peak, 1e-4), smoothstep(0.08, 0.5, peak) * (0.18 + 0.28 * max(0.0, facing)));
}

[[stitchable]] half4 flareGlassRefraction(float2 p, SwiftUI::Layer layer, float4 body, float4 drop,
                                         float4 near0, float4 near1, float4 joins, float4 options, float4 tint,
                                         float4 pointer, float4 light, float4 f0, float4 f1, float4 f2,
                                         float4 surface) {
    Optics o = optics(p, body, drop, near0, near1, joins, options);
    if (o.a <= 0.0) return half4(0);
    float2 bend = -o.direction * min(48.0, mix(44.0, 37.0, options.y) * options.x) * safePow(o.edge, 1.6);
    float2 sample = body.xy + (p - body.xy) / (1.0 + 0.06 * relief(o.d, o.bevel));
    float2 spread = bend * 0.16;
    float soft = max(mix(0.35, 2.2, safePow(o.edge, 1.3)), length(spread) / 3.0);
    float3 transmitted = prism(layer, sample + bend, spread, soft, surface.rgb);
    float luma = dot(transmitted, float3(0.2126, 0.7152, 0.0722));
    float3 glass = mix(max(mix(float3(luma), transmitted, 1.22), 0.0), tint.rgb, tint.a);
    float3 rimColor = mirror(layer, p, o, body, near0, near1, joins.xy, surface.rgb);
    return half4(half3(shade(glass, p, body, o, pointer, light, f0, f1, f2, joins, near0, near1, options.x, rimColor) * o.a), half(o.a));
}

static float3 flareSpectralPalette(float t) {
    float3 cyan = float3(0.22, 0.74, 0.97);
    float3 violet = float3(0.55, 0.36, 0.96);
    float3 magenta = float3(0.93, 0.28, 0.60);
    float3 amber = float3(0.96, 0.62, 0.04);
    float p = fract(t) * 4.0;
    if (p < 1.0) return mix(cyan, violet, p);
    if (p < 2.0) return mix(violet, magenta, p - 1.0);
    if (p < 3.0) return mix(magenta, amber, p - 2.0);
    return mix(amber, cyan, p - 3.0);
}

[[stitchable]] half4 flareVoiceWaveGlow(float2 p, half4 input, float4 boundsAndTime,
                                        float4 primary, float4 secondary, float4 options) {
    float2 res = max(boundsAndTime.xy, float2(1.0));
    float time = boundsAndTime.z;
    float level = options.x;
    float envelope = options.y;
    float darkMode = options.z;

    float2 uv = p / res;
    float x = uv.x;
    float yFromBottom = 1.0 - uv.y;

    float centerFocus = exp(-pow((x - 0.5) * 1.95, 2.0));
    float w1 = sin(x * 7.2 + time * 2.7) * 0.5 + 0.5;
    float w2 = sin(x * 13.5 - time * 3.6 + 1.3) * 0.5 + 0.5;
    float w3 = sin(x * 4.1 + time * 1.6 - 0.8) * 0.5 + 0.5;
    float wave = 0.46 * w1 + 0.34 * w2 + 0.20 * w3;

    float ridgeHeight = (0.20 + 0.54 * level) * (0.42 + 0.58 * centerFocus) * (0.62 + 0.38 * wave);
    float body = smoothstep(ridgeHeight + 0.36, 0.0, yFromBottom);
    float crest = exp(-pow((yFromBottom - ridgeHeight * 0.64) / 0.12, 2.0)) * (0.35 + 0.65 * centerFocus);
    float secondaryCrest = exp(-pow((yFromBottom - ridgeHeight * 0.32) / 0.16, 2.0)) * centerFocus;

    float3 spectrum = flareSpectralPalette(x * 0.85 + time * 0.14 + w2 * 0.16);
    float3 themeMix = mix(primary.rgb, secondary.rgb, clamp(x * 0.7 + 0.3 * w1, 0.0, 1.0));
    float3 prismTint = mix(spectrum, themeMix, 0.26);
    float3 glassWhite = float3(0.95, 0.98, 1.0);
    float3 finalRgb = mix(prismTint, glassWhite, crest * (darkMode > 0.5 ? 0.45 : 0.58));

    float baseAlpha = (body * (0.50 + 0.38 * level) + crest * (0.42 + 0.32 * level) + secondaryCrest * 0.18) * envelope;
    float alpha = clamp(baseAlpha * (darkMode > 0.5 ? 0.84 : 0.68), 0.0, 0.94);
    return half4(half3(finalRgb * alpha), half(alpha));
}

[[stitchable]] half4 flareDistortionWave(float2 p, SwiftUI::Layer layer, float4 boundsAndProgress,
                                         float4 primary, float4 secondary, float4 options) {
    float2 safeRes = max(boundsAndProgress.xy, float2(1.0));
    float progress = boundsAndProgress.z;
    float strength = boundsAndProgress.w;
    float direction = options.x;
    float darkMode = options.y;

    float2 uv = p / safeRes;
    float2 dirVec = float2(0.0, 1.0);
    float dist = 0.0;
    float colorPhase = 0.0;

    if (direction > 1.5) {
        float2 centered = (p - safeRes * 0.5) / max(length(safeRes) * 0.52, 1.0);
        float radius = length(centered);
        float angle = atan2(centered.y, centered.x);
        float angularRipple = sin(angle * 6.0 + progress * 9.0) * 0.018;
        dirVec = centered / max(radius, 0.001);
        float front = progress * 1.24;
        dist = (radius + angularRipple) - front;
        colorPhase = (angle / 6.2831853) + 0.5 + progress * 0.55 - dist * 1.4;
    } else if (direction > 0.5) {
        dirVec = float2(1.0, 0.0);
        float ripple = sin(uv.y * 13.0 + progress * 9.0) * 0.036 + sin(uv.y * 23.0 - progress * 6.0) * 0.014;
        float front = -0.18 + progress * 1.38;
        dist = (uv.x + ripple) - front;
        colorPhase = uv.y * 0.75 + progress * 0.60 - dist * 1.6;
    } else {
        dirVec = float2(0.0, 1.0);
        float ripple = sin(uv.x * 13.0 + progress * 9.0) * 0.036 + sin(uv.x * 23.0 - progress * 6.0) * 0.014;
        float front = -0.18 + progress * 1.38;
        dist = (uv.y + ripple) - front;
        colorPhase = uv.x * 0.75 + progress * 0.60 - dist * 1.6;
    }

    float primaryBand = exp(-pow(dist / 0.105, 2.0)) * strength;
    float trailingDist = dist + 0.155;
    float secondaryBand = exp(-pow(trailingDist / 0.085, 2.0)) * strength * 0.58;
    float totalBand = clamp(primaryBand + secondaryBand, 0.0, 1.35);

    float waveSlope = (-dist * primaryBand * 1.25) + (-trailingDist * secondaryBand * 0.85);
    float displacement = waveSlope * min(safeRes.x, safeRes.y) * 0.17;
    float2 offset = dirVec * displacement;
    float2 chroma = dirVec * (primaryBand * 8.5 + secondaryBand * 3.5);

    float2 pR = clamp(p + offset + chroma, float2(0.5), safeRes - 0.5);
    float2 pG = clamp(p + offset, float2(0.5), safeRes - 0.5);
    float2 pB = clamp(p + offset - chroma, float2(0.5), safeRes - 0.5);

    half4 sR = layer.sample(pR);
    half4 sG = layer.sample(pG);
    half4 sB = layer.sample(pB);
    float3 refracted = float3(sR.r, sG.g, sB.b);

    float3 spectrum = flareSpectralPalette(colorPhase);
    float3 themeMix = mix(primary.rgb, secondary.rgb, clamp(uv.x * 0.6 + uv.y * 0.4, 0.0, 1.0));
    float3 prismColor = mix(spectrum, themeMix, 0.22);

    float primaryCrest = exp(-pow(dist / 0.038, 2.0)) * strength;
    float secondaryCrest = exp(-pow(trailingDist / 0.036, 2.0)) * strength * 0.45;
    float tintMix = clamp(totalBand * (darkMode > 0.5 ? 0.44 : 0.34), 0.0, 0.58);
    float3 lit = mix(refracted, prismColor, tintMix);
    lit += prismColor * (primaryCrest * 0.34 + secondaryCrest * 0.18);
    lit += float3(0.96, 0.98, 1.0) * primaryCrest * (darkMode > 0.5 ? 0.28 : 0.36);

    return half4(half3(clamp(lit, 0.0, 1.0)), sG.a);
}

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

// ─── Distortion Waves (ported 1:1 from Jakub Antalik's Libraries.dev, MIT License, © 2026 Jakub Antalik) ───

constant float dwCoverZone = 60.0;

static float dwHeldAt(float2 p, device const float *f) {
    float hold = f[16];
    if (hold <= 0.0) return 1.0;
    return smoothstep(hold * 0.9, hold * 1.8, length(p - float2(f[0], f[1])));
}

struct DWField {
    float d;
    float2 n;
    float2 q;
    float2 raw;
    float g;
};

static DWField dwFieldAt(float2 p, device const float *f) {
    float2 raw = p - float2(f[0], f[1]);
    float cs = cos(f[14]), sn = sin(f[14]);
    float2 q = float2(cs * raw.x + sn * raw.y, -sn * raw.x + cs * raw.y);
    float spine = f[2], radius = f[3], squash = f[4], time = f[5], swell = f[7];

    float mx = q.x * squash;
    float2 v = float2(max(abs(mx) - spine, 0.0), q.y);
    float l = max(length(v), 1e-3);
    float2 grad = float2(v.x * sign(q.x) * squash, v.y) / l;
    float g = max(length(grad), 1e-3);

    float bend;
    float tangentSlope = 0.0;
    if (f[15] > 0.5) {
        float a = atan2(q.y, q.x);
        bend = 0.62 * sin(2.0 * a + time * 1.1) + 0.38 * sin(3.0 * a - time * 1.5 + 1.7);
        tangentSlope = (1.24 * cos(2.0 * a + time * 1.1) + 1.14 * cos(3.0 * a - time * 1.5 + 1.7)) / max(l, 48.0);
    } else {
        float a = atan2(q.y, mx);
        float radialGate = smoothstep(18.0, 115.0, l);
        float p1 = 2.0 * a + time * 1.22 + 0.45;
        float p2 = 3.0 * a - time * 1.58 + 1.70;
        float p3 = 4.0 * a + time * 0.95 - 0.85;
        float angular = 0.48 * sin(p1) + 0.34 * sin(p2) + 0.18 * cos(p3);
        float s = mx * 0.0095 + q.y * 0.0036;
        float spatial = 0.58 * sin(s + time * 1.12) + 0.42 * sin(s * 2.15 - time * 1.48 + 1.70);
        bend = mix(spatial, 0.62 * angular + 0.38 * spatial, radialGate);
        float dAngular = 0.96 * cos(p1) + 1.02 * cos(p2) - 0.72 * sin(p3);
        tangentSlope = radialGate * 0.62 * dAngular / max(l, 48.0);
    }

    float2 baseN = grad / g;
    float2 tangent = float2(-baseN.y, baseN.x);
    float2 n = normalize(baseN + tangent * (swell * tangentSlope));
    DWField out;
    out.d = (l - radius) / g + swell * bend;
    out.n = float2(cs * n.x - sn * n.y, sn * n.x + cs * n.y);
    out.q = q;
    out.raw = raw;
    out.g = g;
    return out;
}

constant int dwSpectrumSamples = 5;
constant half3 dwSpectrum[dwSpectrumSamples] = {
    half3(0.571, 0.000, 0.000),
    half3(0.343, 0.206, 0.000),
    half3(0.086, 0.588, 0.086),
    half3(0.000, 0.206, 0.343),
    half3(0.000, 0.000, 0.571),
};

[[stitchable]] half4 flareDistortionWaveLens(
    float2 p, SwiftUI::Layer layer,
    device const float *f, int fc,
    float amplitude, float width, float aberration, float side,
    float blur, float blurAhead, float blurBehind
) {
    if (fc < 19) return half4(0.0);
    DWField w = dwFieldAt(p, f);
    float energy = f[6], gravity = f[10];
    float2 bounds = max(float2(f[8], f[9]) - 0.5, float2(0.5));

    float cover = 1.0;
    if (side > 1.5) {
        cover = 1.0;
    } else if (side > 0.5) {
        if (f[17] > 0.5) cover = smoothstep(-dwCoverZone, dwCoverZone, w.d);
        if (cover <= 0.0) return half4(0.0);
    } else if (side < -0.5) {
        if (w.d > dwCoverZone + 6.0) return half4(0.0);
    }

    float u = w.d / max(width * (w.d > 0.0 ? 0.85 : 1.5), 1e-3);
    float lift = exp(-u * u);
    float r = max(length(w.raw), 1.0);

    float held = dwHeldAt(p, f);
    float2 swollen = w.n * energy * amplitude * lift * held;
    float2 inward = w.raw / r;
    float2 s = p - swollen + inward * gravity * exp(-r / 900.0) * held;
    float2 split = (swollen - inward * gravity * exp(-r / 240.0) * held) * aberration;

    if (fabs(side) <= 0.5) {
        float bu = w.d / max(w.d > 0.0 ? blurAhead : blurBehind, 1e-3);
        float blurRadius = energy * blur * exp(-bu * bu) * held;
        float moved = max(smoothstep(0.03, 0.4, length(s - p)), smoothstep(0.03, 0.4, length(split)));
        cover = max(moved, smoothstep(0.0, 0.6, blurRadius));
        if (cover <= 0.001) return half4(0.0);
    }

    if (dot(split, split) < 0.0625) {
        return layer.sample(clamp(s, float2(0.5), bounds)) * half(cover);
    }

    half4 out = half4(0.0);
    for (int i = 0; i < dwSpectrumSamples; i++) {
        float along = float(i) / float(dwSpectrumSamples - 1) * 2.0 - 1.0;
        half4 c = layer.sample(clamp(s + split * along, float2(0.5), bounds));
        out += half4(c.rgb * dwSpectrum[i], c.a / half(dwSpectrumSamples));
    }
    return out * half(cover);
}

[[stitchable]] half4 flareDistortionWaveBlurMask(
    float2 p, half4 color,
    device const float *f, int fc,
    float blur, float ahead, float behind, float from, float to
) {
    if (fc < 19) return half4(0.0);
    DWField w = dwFieldAt(p, f);
    float u = w.d / max(w.d > 0.0 ? ahead : behind, 1e-3);
    float radius = f[6] * blur * exp(-u * u) * dwHeldAt(p, f);
    float t = clamp((radius - from) / max(to - from, 1e-3), 0.0, 1.0);
    return color * half(t * t * (3.0 - 2.0 * t));
}

static float3 dwOklabToSRGB(float3 c) {
    float l = c.x + 0.3963377774 * c.y + 0.2158037573 * c.z;
    float m = c.x - 0.1055613458 * c.y - 0.0638541728 * c.z;
    float s = c.x - 0.0894841775 * c.y - 1.2914855480 * c.z;
    l = l * l * l; m = m * m * m; s = s * s * s;
    float3 lin = clamp(float3(
        4.0767416621 * l - 3.3077115913 * m + 0.2309699292 * s,
        -1.2684380046 * l + 2.6097574011 * m - 0.3413193965 * s,
        -0.0041960863 * l - 0.7034186147 * m + 1.7076147010 * s
    ), 0.0, 1.0);
    return mix(12.92 * lin, 1.055 * pow(max(lin, float3(1e-5)), float3(1.0 / 2.4)) - 0.055, step(float3(0.0031308), lin));
}

static float dwSq(float x) { return x * x; }

static float dwContinuousRectSDF(float2 p, float2 halfSize, float radius) {
    float a = min(radius * 1.528665, min(halfSize.x, halfSize.y));
    float2 q = abs(p) - (halfSize - a);
    if (q.x <= 0.0 || q.y <= 0.0) {
        return max(abs(p.x) - halfSize.x, abs(p.y) - halfSize.y);
    }
    const float n = 3.26;
    float2 u = max(q / max(a, 1e-3), float2(1e-4));
    float norm = pow(pow(u.x, n) + pow(u.y, n), 1.0 / n);
    float2 g = pow(max(u / max(norm, 1e-4), float2(1e-4)), float2(n - 1.0));
    return (norm - 1.0) * a / max(length(g), 1e-3);
}

static float2 dwPerimeterAt(float2 p, float2 halfSize, float r) {
    float ex = max(halfSize.x - r, 0.0);
    float ey = max(halfSize.y - r, 0.0);
    float arc = 0.5 * M_PI_F * r;
    float P = max(4.0 * (ex + ey + arc), 1.0);
    float ax = fabs(p.x), ay = fabs(p.y);
    if (ax > ex && ay > ey) {
        float2 v = p - float2(copysign(ex, p.x), copysign(ey, p.y));
        float a, base;
        if (p.x >= 0.0 && p.y < 0.0) { a = atan2(v.x, -v.y);  base = ex; }
        else if (p.x >= 0.0)         { a = atan2(v.y, v.x);   base = ex + arc + 2.0 * ey; }
        else if (p.y >= 0.0)         { a = atan2(-v.x, v.y);  base = 3.0 * ex + 2.0 * arc + 2.0 * ey; }
        else                         { a = atan2(-v.y, -v.x); base = 3.0 * ex + 3.0 * arc + 4.0 * ey; }
        return float2(base + r * clamp(a, 0.0, 0.5 * M_PI_F), P);
    }
    bool side = ax > ex ? true : (ay > ey ? false : (halfSize.x - ax) < (halfSize.y - ay));
    if (side) {
        return float2(p.x >= 0.0 ? ex + arc + (p.y + ey) : 3.0 * ex + 3.0 * arc + 2.0 * ey + (ey - p.y), P);
    }
    return float2(p.y < 0.0 ? (p.x >= 0.0 ? p.x : P + p.x) : ex + 2.0 * arc + 2.0 * ey + (ex - p.x), P);
}

static float dwRimThickness(float s, float P, float time, device const float *lumps, int count) {
    float t = 0.08;
    for (int i = 0; i + 2 < count; i += 3) {
        float ds = s - lumps[i];
        ds -= P * rint(ds / P);
        t += lumps[i + 2] * exp(-dwSq(ds / max(lumps[i + 1], 1e-3)));
    }
    float u = (s / max(P, 1.0)) * 2.0 * M_PI_F;
    float organic = 1.0 + 0.22 * sin(3.0 * u + time * 1.15) + 0.14 * cos(5.0 * u - time * 1.45 + 0.9);
    return (t / 1.0498) * organic;
}

static float dwDither(float2 p) {
    return fract(52.9829189 * fract(dot(p, float2(0.06711056, 0.00583715)))) - 0.5;
}

static float3 dwPaletteAt(device const float *palette, int count, float u) {
    float x = fract(u) * float(count);
    int i = min(int(x), count - 1);
    int j = (i + 1) % count;
    float m = fract(x);
    m = m * m * (3.0 - 2.0 * m);
    return mix(
        float3(palette[i * 3], palette[i * 3 + 1], palette[i * 3 + 2]),
        float3(palette[j * 3], palette[j * 3 + 1], palette[j * 3 + 2]),
        m
    );
}

[[stitchable]] half4 flareDistortionWaveBand(
    float2 p, half4 color,
    device const float *f, int fc,
    device const float *palette, int pc,
    float lead, float tail, float strength,
    float rimWidth, float rimSoftness, float cornerRadius, float unevenness, float pulse,
    float hairWidth, float hairOpacity, float hairWhite,
    device const float *lumps, int lumpCount,
    float light
) {
    if (fc < 19 || pc < 9) return half4(0.0);
    float glow = f[11], rim = f[13];
    float2 size = max(float2(f[8], f[9]), float2(1.0));
    float2 c = p - size * 0.5;
    float inset = max(-dwContinuousRectSDF(c, size * 0.5, cornerRadius), 0.0);
    float maxRimInset = max(rimWidth * 4.2 * (1.0 + 2.2 * unevenness), hairWidth * 0.5 + 1.5);
    bool nearEdge = rim > 0.0 && inset < maxRimInset;
    if (glow <= 0.0 && !nearEdge) return half4(0.0);

    DWField w = dwFieldAt(p, f);
    float d = w.d, time = f[5];

    bool ring = f[15] > 0.5;
    float turn = atan2(w.q.y, w.q.x);
    float arcTurn = atan2(w.q.y, w.q.x * f[4]);
    float spanAxis = ring ? size.x : (fabs(sin(f[14])) > 0.7 ? size.y : size.x);
    float orientSign = cos(f[14]) < 0.0 ? -1.0 : 1.0;
    float along = (w.q.x * orientSign) * (3.628 / max(spanAxis, 1.0));
    float lobes = ring
        ? 0.5 + 0.5 * sin(2.0 * turn + time * 1.4) * cos(turn - time * 0.7 + 1.2)
        : 0.5 + 0.5 * (
            0.58 * sin(along * 1.7 + arcTurn * 1.5 + time * 1.42) * cos(along * 0.8 - arcTurn + time * 0.72 + 1.1) +
            0.42 * sin(3.0 * arcTurn - time * 1.18 + 0.6)
        );
    float localLead = lead * mix(0.76, 1.26, lobes);
    float bandA = 0.0;
    if (glow > 0.0 && d < localLead) {
        if (d >= 0.0) {
            float k = 1.0 - d / max(localLead, 1e-3);
            bandA = k * k * k * (k * (k * 6.0 - 15.0) + 10.0);
        } else {
            float base = max(1.0 - clamp(-d / max(tail * mix(0.48, 1.38, lobes), 1e-3), 0.0, 1.0), 1e-5);
            bandA = pow(base, 2.15);
        }
        bandA *= glow * strength * mix(0.62, 1.0, exp(-inset / 150.0)) * dwHeldAt(p, f);
    }

    float around = atan2(c.y / size.y, c.x / size.x);
    float rimA = 0.0;
    float hairA = 0.0;
    float shimmer = 0.5;
    if (nearEdge) {
        float2 edge = dwPerimeterAt(c, size * 0.5, cornerRadius);
        float thickness = 1.0;
        if (unevenness > 0.0) {
            thickness = max(1.0 + (dwRimThickness(edge.x, edge.y, time, lumps, lumpCount) - 1.0) * unevenness, 0.03);
        }
        float wRim = max(rimWidth * thickness, 1e-3);
        float kCore = inset / wRim;
        float kHalo = inset / (wRim * 1.75);
        float edgeGuard = 1.0 - smoothstep(maxRimInset * 0.68, maxRimInset, inset);
        float hug = (0.72 * exp(-kCore * kCore) + 0.28 * exp(-kHalo * kHalo)) * edgeGuard;
        float lumpPresence = unevenness > 0.0 ? smoothstep(0.05, 0.88, thickness) : 1.0;
        float reached = 1.0 - smoothstep(-lead * 0.75, lead * 0.55, d);
        float lumpHold = (min(thickness, 2.6) - 1.0) * rimSoftness * 0.36;
        float kept = smoothstep(-rimSoftness, rimSoftness, d + (f[3] - f[12]) / w.g + lumpHold);
        shimmer = 0.5 + 0.5 * sin(time * 3.1 - edge.x / edge.y * 4.0 * M_PI_F);
        rimA = hug * lumpPresence * reached * kept * rim * mix(1.0, 0.68 + 0.32 * shimmer, pulse);

        if (hairWidth > 0.0) {
            float line = 1.0 - smoothstep(hairWidth * 0.5, hairWidth * 0.5 + 0.85, inset);
            float hairKept = smoothstep(-rimSoftness, rimSoftness, d + (f[3] - f[18]) / w.g + lumpHold * 0.5);
            hairA = line * reached * hairKept * rim * hairOpacity
                * mix(0.32, 1.0, smoothstep(0.08, 1.45, thickness))
                * mix(1.0, 0.52 + 0.48 * shimmer, pulse);
        }
    }

    float a = 1.0 - (1.0 - bandA) * (1.0 - rimA);
    float total = 1.0 - (1.0 - a) * (1.0 - hairA);
    if (total <= 0.0005) return half4(0.0);

    int n = max(pc / 3 - 2, 1);
    float flow = 0.62 + (ring ? turn / (2.0 * M_PI_F) : along * 0.22 + 0.06 * sin(arcTurn * 2.0 + time * 0.8))
        + time * 0.13 + d * 0.0015 + (ring ? 0.0 : 0.05 * sin(w.q.y * 0.009 + time));
    float3 lab = dwPaletteAt(palette, n, flow);
    float3 warm = float3(palette[n * 3], palette[n * 3 + 1], palette[n * 3 + 2]);
    float3 cool = float3(palette[n * 3 + 3], palette[n * 3 + 4], palette[n * 3 + 5]);
    lab = mix(lab, warm, 0.52 * exp(-dwSq((d - 32.0) / 56.0)));
    lab = mix(lab, cool, 0.52 * exp(-dwSq((d + 88.0) / 78.0)));
    lab.yz *= 1.24;
    float crestW = mix(20.0, 34.0, lobes);
    float crest = 0.54 * exp(-dwSq((d + 8.0) / crestW)) + 0.22 * exp(-dwSq((d + 18.0) / (crestW * 2.1)));
    lab = mix(lab, float3(0.99, 0.0, 0.0), crest * (1.0 - light));

    float3 rimLab = dwPaletteAt(palette, n, around / (2.0 * M_PI_F) + time * (0.11 + 0.22 * pulse) + inset * 0.0022);
    rimLab.yz *= 1.20;
    lab = mix(lab, rimLab, rimA / (rimA + bandA + 1e-4));

    float3 rgb = dwOklabToSRGB(lab);
    if (hairA > 0.0) {
        float3 hair = mix(dwOklabToSRGB(rimLab), mix(float3(1.0), float3(0.05), light), hairWhite * (0.45 + 0.55 * shimmer));
        rgb = (rgb * a * (1.0 - hairA) + hair * hairA) / total;
    }

    float noise = dwDither(p) * 2.0 / 255.0;
    return half4(half3(clamp(rgb * total + noise, 0.0, 1.0)), half(clamp(total + noise, 0.0, 1.0)));
}

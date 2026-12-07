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
    // Adjacent canvases each paint their own side of the same distance field.
    if ((join.x > 0 && capsule(p, near0) < own) || (join.y > 0 && capsule(p, near1) < own)) return 0;
    return 1.0 - smoothstep(-0.45, 0.45, d);
}

static float relief(float d, float bevel) {
    float t = pow(clamp(-d / bevel, 0.0, 1.0), 1.0 / 1.4);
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
                    float4 f0, float4 f1, float4 f2, float4 joins, float4 near0, float4 near1) {
    float up = max(-o.direction.y, 0.0), down = max(o.direction.y, 0.0);
    float left = max(-o.direction.x, 0.0), right = max(o.direction.x, 0.0);
    float depth = clamp(-o.d / o.bevel, 0.0, 1.0);
    float top = (1.0 - smoothstep(-0.05, 0.75, o.normal.y)) * (1.0 - o.normal.x * 0.12) * 0.048;
    glass *= 1.0 - float3(1, 1, 0.72) * top;
    float inner = smoothstep(-0.19 * o.bevel, -0.024 * o.bevel, o.d);
    float deep = smoothstep(-0.73 * o.bevel, -0.13 * o.bevel, o.d);
    float x = (depth - 0.45) / 0.26;
    glass *= (1.0 - inner * (up + 0.6 * left + 0.3 * right + 0.15 * down) * 0.16)
           * (1.0 - deep * left * 0.15)
           * (1.0 - exp(-x * x) * (0.9 * right + 0.5 * up + 0.4 * left + 0.3 * down) * 0.11);
    glass += float3(1.0, 0.92, 0.86) * smoothstep(0.72, 0.98, depth) * down * 0.08;
    float rim = 1.0 - smoothstep(0.0, 1.76, abs(o.d + 1.98));
    float2 aim = normalize(pointer.xy - body.xy + 1e-5);
    float facing = dot(o.direction, aim);
    float ys = (p.y - body.y) / max(1.0, body.w / 2.0);
    float studio = right * right * exp(-ys * ys) * 0.9 + down * down * 0.2 + left * left * 0.55;
    float rimDirection = mix(studio, facing * facing * (facing >= 0 ? 0.9 : 0.55), pointer.z * 0.4);
    glass += float3(1.0, 0.98, 0.94) * (rim * rimDirection * 0.42 + pow(1.0 - o.normal.z, 6.0) * right * 0.12);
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
    float3 lit = shade(base, p, body, o, pointer, light, f0, f1, f2, joins, near0, near1);
    if (options.z > 0.5) {
        float alpha = o.a * tint.a * (1.0 - o.edge * 0.2);
        return half4(half3(lit * alpha), half(alpha));
    }
    // The live material beneath supplies the backdrop when no mirror is installed.
    float3 delta = lit - base;
    float3 dispersed = float3(max(0.0, -o.direction.x), 0.18, max(0.0, o.direction.x)) * o.edge * 0.028;
    float a = clamp(max(max(abs(delta.r), abs(delta.g)), abs(delta.b)) * 1.65 + 0.03 + tint.a, 0.0, 0.92);
    float3 overlay = clamp(base + (delta + dispersed) / max(0.01, a), 0.0, 1.0);
    overlay = mix(overlay, tint.rgb, tint.a);
    return half4(half3(overlay * a * o.a), half(a * o.a));
}

static float3 tap(SwiftUI::Layer layer, float2 p, float2 bend, float2 soft) {
    float3 mid = float3(layer.sample(p + bend).rgb);
    float red = float(layer.sample(p + bend * 1.042).r);
    float blue = float(layer.sample(p + bend * 0.958).b);
    return float3(red, mid.g, blue) * 0.64 + 0.18 * float3(layer.sample(p + bend + soft).rgb + layer.sample(p + bend - soft).rgb);
}

[[stitchable]] half4 flareGlassRefraction(float2 p, SwiftUI::Layer layer, float4 body, float4 drop,
                                         float4 near0, float4 near1, float4 joins, float4 options, float4 tint,
                                         float4 pointer, float4 light, float4 f0, float4 f1, float4 f2) {
    Optics o = optics(p, body, drop, near0, near1, joins, options);
    if (o.a <= 0.0) return half4(0);
    float2 bend = -o.direction * mix(44.0, 37.0, options.y) * options.x * pow(o.edge, 1.6);
    float2 sample = body.xy + (p - body.xy) / (1.0 + 0.06 * relief(o.d, o.bevel));
    float2 soft = float2(-o.direction.y, o.direction.x) * mix(0.35, 2.2, pow(o.edge, 1.3));
    float3 base = tap(layer, sample, bend, soft);
    float3 glass = mix(base, tint.rgb, tint.a * (options.z > 0.5 ? (1.0 - o.edge * 0.2) : 1.0));
    return half4(half3(shade(glass, p, body, o, pointer, light, f0, f1, f2, joins, near0, near1) * o.a), half(o.a));
}

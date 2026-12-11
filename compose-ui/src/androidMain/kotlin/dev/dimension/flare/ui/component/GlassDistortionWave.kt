package dev.dimension.flare.ui.component

import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.os.Build
import android.view.RoundedCorner
import android.view.View
import androidx.annotation.RequiresApi
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp

/*
 * Android AGSL + Compose Canvas renderer ported 1:1 from Jakub Antalik's
 * Libraries.dev (DistortionWavesKit / packages/distortion-waves), MIT License.
 * Copyright (c) 2026 Jakub Antalik.
 */

@Stable
public class RefreshDistortionWaveController {
    public var trigger: Int by mutableIntStateOf(0)
        private set

    public var sourceInWindowPx: GlassDistortionWaveRect? by mutableStateOf(null)
        private set

    public fun triggerWave(sourceInWindowPx: GlassDistortionWaveRect? = null) {
        this.sourceInWindowPx = sourceInWindowPx
        trigger += 1
    }
}

public val LocalRefreshDistortionWaveController: ProvidableCompositionLocal<RefreshDistortionWaveController?> =
    staticCompositionLocalOf { null }

@Composable
public fun GlassDistortionWaveBox(
    trigger: Any?,
    modifier: Modifier = Modifier,
    style: GlassDistortionWaveStyle = GlassDistortionWaveStyle.VerticalDown,
    source: GlassDistortionWaveRect? = null,
    sourceInWindowPx: GlassDistortionWaveRect? = null,
    focus: GlassDistortionWavePoint? = null,
    appearance: GlassDistortionWaveAppearance = GlassDistortionWaveAppearance.Dark,
    useWindowCorners: Boolean = false,
    playOnMount: Boolean = false,
    reduceMotionOverride: Boolean? = null,
    enabled: Boolean = true,
    content: @Composable BoxScope.() -> Unit,
) {
    val reduceMotion = reduceMotionOverride ?: glassReducesMotion()
    val surfaceIsLight = MaterialTheme.colorScheme.background.luminance() > 0.5f
    val resolvedLight = appearance.isLight(surfaceIsLight)
    val density = LocalDensity.current.density.coerceAtLeast(1f)
    val hostView = LocalView.current
    var containerSizePx by remember { mutableStateOf(IntSize.Zero) }
    var boxOriginInWindowPx by remember { mutableStateOf(Offset.Zero) }
    var hasMounted by remember { mutableStateOf(false) }
    var lastHandledTrigger by remember { mutableStateOf(trigger) }
    var activeLightSurface by remember { mutableStateOf(resolvedLight) }
    val progressAnim = remember { Animatable(0f) }
    var isRunning by remember { mutableStateOf(false) }

    LaunchedEffect(trigger, enabled, reduceMotion, playOnMount) {
        val shouldStart =
            if (!hasMounted) {
                hasMounted = true
                lastHandledTrigger = trigger
                playOnMount
            } else if (trigger != lastHandledTrigger) {
                lastHandledTrigger = trigger
                true
            } else {
                false
            }
        if (!shouldStart) return@LaunchedEffect
        if (!enabled || reduceMotion) {
            isRunning = false
            progressAnim.snapTo(0f)
            return@LaunchedEffect
        }
        activeLightSurface = resolvedLight
        isRunning = true
        progressAnim.snapTo(0f)
        try {
            progressAnim.animateTo(
                targetValue = 1f,
                animationSpec =
                    tween(
                        durationMillis = style.durationMillis,
                        easing = LinearEasing,
                    ),
            )
        } finally {
            isRunning = false
            progressAnim.snapTo(0f)
        }
    }

    val progress = progressAnim.value
    val live =
        enabled &&
            !reduceMotion &&
            isRunning &&
            progress > 0f &&
            progress < 1f &&
            containerSizePx.width > 0 &&
            containerSizePx.height > 0
    val widthDp = containerSizePx.width / density
    val heightDp = containerSizePx.height / density
    val windowCornerDp =
        if (useWindowCorners) {
            resolveWindowCornerRadiusDp(hostView, density)
        } else {
            null
        }
    val effectiveStyle =
        remember(style, activeLightSurface, windowCornerDp) {
            val adapted = if (activeLightSurface) style.light() else style
            if (windowCornerDp != null && windowCornerDp > 0.0) {
                adapted.copy(cornerRadius = windowCornerDp)
            } else {
                adapted
            }
        }
    val resolvedSource =
        remember(source, sourceInWindowPx, boxOriginInWindowPx, density, effectiveStyle.type, widthDp, heightDp) {
            when {
                source != null -> {
                    source
                }

                sourceInWindowPx != null -> {
                    GlassDistortionWaveRect(
                        x = (sourceInWindowPx.x - boxOriginInWindowPx.x) / density,
                        y = (sourceInWindowPx.y - boxOriginInWindowPx.y) / density,
                        width = sourceInWindowPx.width / density,
                        height = sourceInWindowPx.height / density,
                    )
                }

                else -> {
                    defaultDistortionWaveSource(effectiveStyle.type, widthDp, heightDp)
                }
            }
        }
    val front =
        if (live) {
            GlassWaveFront.compute(
                progress = progress.toDouble(),
                source = resolvedSource,
                widthDp = widthDp,
                heightDp = heightDp,
                style = effectiveStyle,
                focus = focus,
            )
        } else {
            null
        }
    val particles =
        remember(effectiveStyle.particleCount, effectiveStyle.particleSize, effectiveStyle.particleLife) {
            List(effectiveStyle.particleCount) { idx -> GlassWaveParticle(idx, effectiveStyle) }
        }
    val agslHolder =
        if (Build.VERSION.SDK_INT >= 33) {
            remember { DistortionWaveAgslHolder() }
        } else {
            null
        }

    val lensActive = live && front != null && (front.energy > 0.0005 || front.gravity > 0.01)
    val contentModifier =
        if (Build.VERSION.SDK_INT >= 33 && lensActive && agslHolder != null) {
            Modifier.applyDistortionWaveLens(
                holder = agslHolder,
                front = front,
                style = effectiveStyle,
                sizePx = containerSizePx,
                density = density,
            )
        } else {
            Modifier
        }

    Box(
        modifier =
            modifier.onGloballyPositioned { coords ->
                containerSizePx = coords.size
                boxOriginInWindowPx = coords.positionInWindow()
            },
    ) {
        Box(
            modifier = contentModifier,
            content = content,
        )
        if (live && front != null) {
            val lumps =
                GlassWaveRim.lumps(
                    time = front.time,
                    widthDp = front.width,
                    heightDp = front.height,
                    cornerRadius = effectiveStyle.cornerRadius,
                    pulse = effectiveStyle.rimPulse,
                )
            val packedPalette =
                remember(effectiveStyle.palette) {
                    effectiveStyle.palette.packedOklab7()
                }
            Canvas(modifier = Modifier.matchParentSize()) {
                var drewAgslBand = false
                if (Build.VERSION.SDK_INT >= 33 && agslHolder != null && drawContext.canvas.nativeCanvas.isHardwareAccelerated) {
                    drewAgslBand =
                        drawAgslWaveBand(
                            holder = agslHolder,
                            front = front,
                            style = effectiveStyle,
                            packedPalette = packedPalette,
                            lumps = lumps,
                            density = density,
                            isLight = activeLightSurface,
                        )
                }
                if (!drewAgslBand) {
                    drawFallbackWaveBand(
                        front = front,
                        style = effectiveStyle,
                        isLight = activeLightSurface,
                    )
                }
                drawWaveParticles(
                    front = front,
                    source = resolvedSource,
                    particles = particles,
                    density = density,
                    isLight = activeLightSurface,
                )
            }
        }
    }
}

private fun resolveWindowCornerRadiusDp(
    view: View,
    density: Float,
): Double? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return 38.0
    val insets = view.rootWindowInsets ?: return 38.0
    val topLeft = insets.getRoundedCorner(RoundedCorner.POSITION_TOP_LEFT)?.radius ?: 0
    val topRight = insets.getRoundedCorner(RoundedCorner.POSITION_TOP_RIGHT)?.radius ?: 0
    val bottomLeft = insets.getRoundedCorner(RoundedCorner.POSITION_BOTTOM_LEFT)?.radius ?: 0
    val bottomRight = insets.getRoundedCorner(RoundedCorner.POSITION_BOTTOM_RIGHT)?.radius ?: 0
    val maxPx = maxOf(topLeft, topRight, bottomLeft, bottomRight)
    return if (maxPx > 0) (maxPx.toFloat() / density).toDouble().coerceIn(18.0, 64.0) else 38.0
}

@RequiresApi(33)
private class DistortionWaveAgslHolder {
    var lensShader: RuntimeShader? = null
    var bandShader: RuntimeShader? = null
    var bandBrush: ShaderBrush? = null
    var lensFailed: Boolean = false
    var bandFailed: Boolean = false

    fun obtainLensShader(): RuntimeShader? {
        if (lensFailed) return null
        lensShader?.let { return it }
        return try {
            RuntimeShader(GLASS_DISTORTION_WAVE_LENS_AGSL).also { lensShader = it }
        } catch (_: IllegalArgumentException) {
            lensFailed = true
            null
        }
    }

    fun obtainBandShaderAndBrush(): Pair<RuntimeShader, ShaderBrush>? {
        if (bandFailed) return null
        val existingShader = bandShader
        val existingBrush = bandBrush
        if (existingShader != null && existingBrush != null) {
            return existingShader to existingBrush
        }
        return try {
            val created = RuntimeShader(GLASS_DISTORTION_WAVE_BAND_AGSL)
            val brush = ShaderBrush(created)
            bandShader = created
            bandBrush = brush
            created to brush
        } catch (_: IllegalArgumentException) {
            bandFailed = true
            null
        }
    }
}

@RequiresApi(33)
private fun Modifier.applyDistortionWaveLens(
    holder: DistortionWaveAgslHolder,
    front: GlassWaveFront,
    style: GlassDistortionWaveStyle,
    sizePx: IntSize,
    density: Float,
): Modifier =
    graphicsLayer {
        val shader = holder.obtainLensShader()
        if (shader == null || sizePx.width <= 0 || sizePx.height <= 0) {
            renderEffect = null
            return@graphicsLayer
        }
        shader.setFloatUniform("uSizePx", sizePx.width.toFloat(), sizePx.height.toFloat())
        shader.setFloatUniform("uDensity", density)
        shader.setFloatUniform(
            "uField0",
            front.originX.toFloat(),
            front.originY.toFloat(),
            front.spine.toFloat(),
            front.radius.toFloat(),
        )
        shader.setFloatUniform(
            "uField1",
            front.squash.toFloat(),
            front.time.toFloat(),
            front.energy.toFloat(),
            front.swell.toFloat(),
        )
        shader.setFloatUniform(
            "uField2",
            front.gravity.toFloat(),
            front.tilt.toFloat(),
            if (front.ring) 1f else 0f,
            front.hold.toFloat(),
        )
        shader.setFloatUniform(
            "uLensParams",
            style.amplitude.toFloat(),
            style.lensWidth.toFloat(),
            style.aberration.toFloat(),
            style.blur.toFloat(),
        )
        shader.setFloatUniform(
            "uBlurRange",
            style.blurAhead.toFloat(),
            style.blurBehind.toFloat(),
        )
        renderEffect = RenderEffect.createRuntimeShaderEffect(shader, "content").asComposeRenderEffect()
    }

@RequiresApi(33)
private fun DrawScope.drawAgslWaveBand(
    holder: DistortionWaveAgslHolder,
    front: GlassWaveFront,
    style: GlassDistortionWaveStyle,
    packedPalette: FloatArray,
    lumps: FloatArray,
    density: Float,
    isLight: Boolean,
): Boolean {
    val pair = holder.obtainBandShaderAndBrush() ?: return false
    val shader = pair.first
    val brush = pair.second
    shader.setFloatUniform("uSizeDp", front.width.toFloat(), front.height.toFloat())
    shader.setFloatUniform("uDensity", density)
    shader.setFloatUniform(
        "uField0",
        front.originX.toFloat(),
        front.originY.toFloat(),
        front.spine.toFloat(),
        front.radius.toFloat(),
    )
    shader.setFloatUniform(
        "uField1",
        front.squash.toFloat(),
        front.time.toFloat(),
        front.glow.toFloat(),
        front.swell.toFloat(),
    )
    shader.setFloatUniform(
        "uField2",
        front.clearRadius.toFloat(),
        front.rim.toFloat(),
        front.tilt.toFloat(),
        if (front.ring) 1f else 0f,
    )
    shader.setFloatUniform(
        "uField3",
        front.hold.toFloat(),
        front.hairClearRadius.toFloat(),
        if (isLight) 1f else 0f,
    )
    shader.setFloatUniform(
        "uBandParams",
        style.lead.toFloat(),
        style.tail.toFloat(),
        style.strength.toFloat(),
    )
    shader.setFloatUniform(
        "uRimParams",
        style.rimWidth.toFloat(),
        style.rimSoftness.toFloat(),
        style.cornerRadius.toFloat(),
        style.rimUnevenness.toFloat(),
    )
    shader.setFloatUniform(
        "uHairParams",
        style.rimPulse.toFloat(),
        style.hairlineWidth.toFloat(),
        style.hairlineOpacity.toFloat(),
        style.hairlineWhite.toFloat(),
    )
    for (idx in 0 until 7) {
        shader.setFloatUniform(
            "pal$idx",
            packedPalette[idx * 3],
            packedPalette[idx * 3 + 1],
            packedPalette[idx * 3 + 2],
        )
        shader.setFloatUniform(
            "lump$idx",
            lumps[idx * 3],
            lumps[idx * 3 + 1],
            lumps[idx * 3 + 2],
        )
    }
    shader.setFloatUniform("palAhead", packedPalette[21], packedPalette[22], packedPalette[23])
    shader.setFloatUniform("palBehind", packedPalette[24], packedPalette[25], packedPalette[26])
    drawRect(brush = brush)
    return true
}

private fun DrawScope.drawWaveParticles(
    front: GlassWaveFront,
    source: GlassDistortionWaveRect,
    particles: List<GlassWaveParticle>,
    density: Float,
    isLight: Boolean,
) {
    val coreColor = if (isLight) Color(0.05f, 0.05f, 0.05f, 1f) else Color.White
    val haloColor = if (isLight) Color(0.05f, 0.05f, 0.05f, 0.22f) else Color(1f, 0.96f, 1f, 0.26f)
    for (particle in particles) {
        val alpha = particle.opacity(front)
        if (alpha <= 0.002f) continue
        val pointDp = particle.positionDp(front, source)
        val center = Offset(pointDp.x * density, pointDp.y * density)
        if (center.x < -10f || center.x > size.width + 10f || center.y < -10f || center.y > size.height + 10f) {
            continue
        }
        val radiusPx = (particle.sizeDp * density * 0.5f).coerceAtLeast(1.1f)
        drawCircle(
            color = haloColor.copy(alpha = (haloColor.alpha * alpha).coerceIn(0f, 1f)),
            radius = radiusPx * 1.85f,
            center = center,
        )
        drawCircle(
            color = coreColor.copy(alpha = alpha),
            radius = radiusPx,
            center = center,
        )
    }
}

private fun DrawScope.drawFallbackWaveBand(
    front: GlassWaveFront,
    style: GlassDistortionWaveStyle,
    isLight: Boolean,
) {
    val density = this.density
    val colors =
        style.palette.colors.map { c ->
            Color(
                red = (c.r / 255.0).toFloat().coerceIn(0f, 1f),
                green = (c.g / 255.0).toFloat().coerceIn(0f, 1f),
                blue = (c.b / 255.0).toFloat().coerceIn(0f, 1f),
            )
        }
    if (front.glow > 0.005) {
        val bandAlpha = (front.glow * style.strength).toFloat().coerceIn(0f, 1f)
        val centerPx = Offset(front.originX.toFloat() * density, front.originY.toFloat() * density)
        val radiusPx = (front.radius.toFloat() * density).coerceAtLeast(12f)
        val leadPx = style.lead.toFloat() * density
        val tailPx = style.tail.toFloat() * density
        val inner = ((radiusPx - tailPx) / (radiusPx + leadPx)).coerceIn(0f, 0.85f)
        val peak = (radiusPx / (radiusPx + leadPx)).coerceIn(inner + 0.03f, 0.96f)
        val brush =
            Brush.radialGradient(
                colorStops =
                    arrayOf(
                        0f to Color.Transparent,
                        inner to Color.Transparent,
                        ((inner + peak) * 0.5f) to colors[1 % colors.size].copy(alpha = bandAlpha * 0.68f),
                        (peak - 0.02f).coerceAtLeast(inner) to Color.White.copy(alpha = bandAlpha * 0.72f),
                        peak to colors[3 % colors.size].copy(alpha = bandAlpha),
                        1f to Color.Transparent,
                    ),
                center = centerPx,
                radius = (radiusPx + leadPx).coerceAtLeast(24f),
            )
        drawRect(brush = brush)
    }
    if (front.rim > 0.01) {
        val rimAlpha = front.rim.toFloat().coerceIn(0f, 1f)
        val cornerPx = style.cornerRadius.toFloat() * density
        val strokePx = style.rimWidth.toFloat() * density
        drawRoundRect(
            brush = Brush.sweepGradient(colors + colors.first()),
            topLeft = Offset(strokePx * 0.5f, strokePx * 0.5f),
            size = Size((size.width - strokePx).coerceAtLeast(1f), (size.height - strokePx).coerceAtLeast(1f)),
            cornerRadius = CornerRadius(cornerPx, cornerPx),
            alpha = rimAlpha * 0.52f,
            style = Stroke(width = strokePx),
        )
        if (style.hairlineWidth > 0.0) {
            val hairColor = if (isLight) Color(0.05f, 0.05f, 0.05f, 1f) else Color.White
            drawRoundRect(
                color = hairColor.copy(alpha = (rimAlpha * style.hairlineOpacity.toFloat()).coerceIn(0f, 1f)),
                cornerRadius = CornerRadius(cornerPx, cornerPx),
                style = Stroke(width = style.hairlineWidth.dp.toPx()),
            )
        }
    }
}

private const val GLASS_DISTORTION_WAVE_LENS_AGSL: String = """
uniform shader content;
uniform float2 uSizePx;
uniform float uDensity;
uniform float4 uField0;
uniform float4 uField1;
uniform float4 uField2;
uniform float4 uLensParams;
uniform float2 uBlurRange;

struct Field {
    float d;
    float2 n;
    float2 raw;
};

float heldAt(float2 p) {
    float hold = uField2.w;
    if (hold <= 0.0) return 1.0;
    return smoothstep(hold * 0.9, hold * 1.8, length(p - uField0.xy));
}

Field fieldAt(float2 p) {
    float2 raw = p - uField0.xy;
    float cs = cos(uField2.y);
    float sn = sin(uField2.y);
    float2 q = float2(cs * raw.x + sn * raw.y, -sn * raw.x + cs * raw.y);
    float spine = uField0.z;
    float radius = uField0.w;
    float squash = uField1.x;
    float time = uField1.y;
    float swell = uField1.w;

    float mx = q.x * squash;
    float2 v = float2(max(abs(mx) - spine, 0.0), q.y);
    float l = max(length(v), 0.001);
    float sx = q.x >= 0.0 ? 1.0 : -1.0;
    float2 grad = float2(v.x * sx * squash, v.y) / l;
    float g = max(length(grad), 0.001);

    float bend;
    float tangentSlope = 0.0;
    if (uField2.z > 0.5) {
        float a = atan(q.y, q.x);
        bend = 0.62 * sin(2.0 * a + time * 1.1) + 0.38 * sin(3.0 * a - time * 1.5 + 1.7);
        tangentSlope = (1.24 * cos(2.0 * a + time * 1.1) + 1.14 * cos(3.0 * a - time * 1.5 + 1.7)) / max(l, 48.0);
    } else {
        float a = atan(q.y, mx);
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
    Field outField;
    outField.d = (l - radius) / g + swell * bend;
    outField.n = float2(cs * n.x - sn * n.y, sn * n.x + cs * n.y);
    outField.raw = raw;
    return outField;
}

half4 sampleClamped(float2 px) {
    float2 clamped = clamp(px, float2(0.5), max(uSizePx - 0.5, float2(0.5)));
    return content.eval(clamped);
}

float jitterAngle(float2 px) {
    return fract(52.9829189 * fract(dot(px, float2(0.06711056, 0.00583715)))) * 6.2831853;
}

half4 sampleGaussianSpiral32(float2 centerPx, float radiusPx, float phaseOffset) {
    if (radiusPx < 0.55) {
        return sampleClamped(centerPx);
    }
    half4 acc = half4(0.0);
    float total = 0.0;
    for (int i = 0; i < 32; ++i) {
        float fi = float(i) + 0.5;
        float radial = fi / 32.0;
        float angle = fi * 2.39996323 + phaseOffset;
        float weight = exp(-2.15 * radial);
        float2 offset = sqrt(radial) * radiusPx * float2(cos(angle), sin(angle));
        acc += sampleClamped(centerPx + offset) * half(weight);
        total += weight;
    }
    return acc / half(max(total, 0.001));
}

half4 sampleGaussianSpiral18(float2 centerPx, float radiusPx, float phaseOffset) {
    if (radiusPx < 0.55) {
        return sampleClamped(centerPx);
    }
    half4 acc = half4(0.0);
    float total = 0.0;
    for (int i = 0; i < 18; ++i) {
        float fi = float(i) + 0.5;
        float radial = fi / 18.0;
        float angle = fi * 2.39996323 + phaseOffset;
        float weight = exp(-2.15 * radial);
        float2 offset = sqrt(radial) * radiusPx * float2(cos(angle), sin(angle));
        acc += sampleClamped(centerPx + offset) * half(weight);
        total += weight;
    }
    return acc / half(max(total, 0.001));
}

half4 main(float2 fragCoord) {
    float2 p = fragCoord / max(uDensity, 0.001);
    Field w = fieldAt(p);
    float energy = uField1.z;
    float gravity = uField2.x;
    float held = heldAt(p);

    float lensScale = uLensParams.y * (w.d > 0.0 ? 0.85 : 1.5);
    float u = w.d / max(lensScale, 0.001);
    float lift = exp(-u * u);
    float r = max(length(w.raw), 1.0);

    float2 swollen = w.n * (energy * uLensParams.x * lift * held);
    float2 inward = w.raw / r;
    float2 s = p - swollen + inward * (gravity * exp(-r / 900.0) * held);
    float2 split = (swollen - inward * (gravity * exp(-r / 240.0) * held)) * uLensParams.z;

    float bu = w.d / max(w.d > 0.0 ? uBlurRange.x : uBlurRange.y, 0.001);
    float blurRadiusPx = energy * uLensParams.w * exp(-bu * bu) * held * uDensity;
    float2 disp = s - p;
    if (blurRadiusPx < 0.55 && dot(split, split) < 0.0625 && dot(disp, disp) < 0.0025) {
        return sampleClamped(fragCoord);
    }
    float basePhase = jitterAngle(fragCoord) * 0.14;

    if (dot(split, split) < 0.0625) {
        return sampleGaussianSpiral32(s * uDensity, blurRadiusPx, basePhase);
    }

    half4 c0 = sampleGaussianSpiral18((s - split) * uDensity, blurRadiusPx, basePhase);
    half4 c1 = sampleGaussianSpiral18((s - split * 0.5) * uDensity, blurRadiusPx, basePhase + 1.256637);
    half4 c2 = sampleGaussianSpiral18(s * uDensity, blurRadiusPx, basePhase + 2.513274);
    half4 c3 = sampleGaussianSpiral18((s + split * 0.5) * uDensity, blurRadiusPx, basePhase + 3.769911);
    half4 c4 = sampleGaussianSpiral18((s + split) * uDensity, blurRadiusPx, basePhase + 5.026548);

    half3 rgb =
        c0.rgb * half3(0.571, 0.000, 0.000) +
        c1.rgb * half3(0.343, 0.206, 0.000) +
        c2.rgb * half3(0.086, 0.588, 0.086) +
        c3.rgb * half3(0.000, 0.206, 0.343) +
        c4.rgb * half3(0.000, 0.000, 0.571);
    half alpha = (c0.a + c1.a + c2.a + c3.a + c4.a) * half(0.2);
    return half4(rgb, alpha);
}
"""

private const val GLASS_DISTORTION_WAVE_BAND_AGSL: String = """
uniform float2 uSizeDp;
uniform float uDensity;
uniform float4 uField0;
uniform float4 uField1;
uniform float4 uField2;
uniform float3 uField3;
uniform float3 uBandParams;
uniform float4 uRimParams;
uniform float4 uHairParams;
uniform float3 pal0, pal1, pal2, pal3, pal4, pal5, pal6, palAhead, palBehind;
uniform float3 lump0, lump1, lump2, lump3, lump4, lump5, lump6;

const float PI = 3.14159265;

struct Field {
    float d;
    float2 q;
    float g;
};

float sq(float x) {
    return x * x;
}

float heldAt(float2 p) {
    float hold = uField3.x;
    if (hold <= 0.0) return 1.0;
    return smoothstep(hold * 0.9, hold * 1.8, length(p - uField0.xy));
}

Field fieldAt(float2 p) {
    float2 raw = p - uField0.xy;
    float cs = cos(uField2.z);
    float sn = sin(uField2.z);
    float2 q = float2(cs * raw.x + sn * raw.y, -sn * raw.x + cs * raw.y);
    float spine = uField0.z;
    float radius = uField0.w;
    float squash = uField1.x;
    float time = uField1.y;
    float swell = uField1.w;

    float mx = q.x * squash;
    float2 v = float2(max(abs(mx) - spine, 0.0), q.y);
    float l = max(length(v), 0.001);
    float sx = q.x >= 0.0 ? 1.0 : -1.0;
    float2 grad = float2(v.x * sx * squash, v.y) / l;
    float g = max(length(grad), 0.001);

    float bend;
    if (uField2.w > 0.5) {
        float a = atan(q.y, q.x);
        bend = 0.62 * sin(2.0 * a + time * 1.1) + 0.38 * sin(3.0 * a - time * 1.5 + 1.7);
    } else {
        float a = atan(q.y, mx);
        float radialGate = smoothstep(18.0, 115.0, l);
        float angular =
            0.48 * sin(2.0 * a + time * 1.22 + 0.45) +
            0.34 * sin(3.0 * a - time * 1.58 + 1.70) +
            0.18 * cos(4.0 * a + time * 0.95 - 0.85);
        float s = mx * 0.0095 + q.y * 0.0036;
        float spatial = 0.58 * sin(s + time * 1.12) + 0.42 * sin(s * 2.15 - time * 1.48 + 1.70);
        bend = mix(spatial, 0.62 * angular + 0.38 * spatial, radialGate);
    }

    Field outField;
    outField.d = (l - radius) / g + swell * bend;
    outField.q = q;
    outField.g = g;
    return outField;
}

float continuousRectSDF(float2 p, float2 halfSize, float radius) {
    float a = min(radius * 1.528665, min(halfSize.x, halfSize.y));
    float2 q = abs(p) - (halfSize - a);
    if (q.x <= 0.0 || q.y <= 0.0) {
        return max(abs(p.x) - halfSize.x, abs(p.y) - halfSize.y);
    }
    float2 u = max(q / max(a, 0.001), float2(0.0001));
    float norm = pow(pow(u.x, 3.26) + pow(u.y, 3.26), 1.0 / 3.26);
    float2 base = max(u / max(norm, 0.0001), float2(0.0001));
    float2 gg = float2(pow(base.x, 2.26), pow(base.y, 2.26));
    return (norm - 1.0) * a / max(length(gg), 0.001);
}

float2 perimeterAt(float2 p, float2 halfSize, float r) {
    float ex = max(halfSize.x - r, 0.0);
    float ey = max(halfSize.y - r, 0.0);
    float arc = 0.5 * PI * r;
    float P = max(4.0 * (ex + ey + arc), 1.0);
    float ax = abs(p.x);
    float ay = abs(p.y);
    if (ax > ex && ay > ey) {
        float sx = p.x >= 0.0 ? 1.0 : -1.0;
        float sy = p.y >= 0.0 ? 1.0 : -1.0;
        float2 v = p - float2(sx * ex, sy * ey);
        float a;
        float base;
        if (p.x >= 0.0 && p.y < 0.0) {
            a = atan(v.x, -v.y);
            base = ex;
        } else if (p.x >= 0.0) {
            a = atan(v.y, v.x);
            base = ex + arc + 2.0 * ey;
        } else if (p.y >= 0.0) {
            a = atan(-v.x, v.y);
            base = 3.0 * ex + 2.0 * arc + 2.0 * ey;
        } else {
            a = atan(-v.y, -v.x);
            base = 3.0 * ex + 3.0 * arc + 4.0 * ey;
        }
        return float2(base + r * clamp(a, 0.0, 0.5 * PI), P);
    }
    bool sideHit = ax > ex ? true : (ay > ey ? false : (halfSize.x - ax) < (halfSize.y - ay));
    if (sideHit) {
        float sCoord = p.x >= 0.0 ? ex + arc + (p.y + ey) : 3.0 * ex + 3.0 * arc + 2.0 * ey + (ey - p.y);
        return float2(sCoord, P);
    }
    float topBottom = p.y < 0.0 ? (p.x >= 0.0 ? p.x : P + p.x) : ex + 2.0 * arc + 2.0 * ey + (ex - p.x);
    return float2(topBottom, P);
}

float lumpTerm(float s, float P, float3 lump) {
    float ds = s - lump.x;
    ds -= P * floor(ds / P + 0.5);
    float k = ds / max(lump.y, 0.001);
    return lump.z * exp(-k * k);
}

float rimThickness(float s, float P, float time) {
    float t = 0.08 +
        lumpTerm(s, P, lump0) +
        lumpTerm(s, P, lump1) +
        lumpTerm(s, P, lump2) +
        lumpTerm(s, P, lump3) +
        lumpTerm(s, P, lump4) +
        lumpTerm(s, P, lump5) +
        lumpTerm(s, P, lump6);
    float u = (s / max(P, 1.0)) * 2.0 * PI;
    float organic = 1.0 + 0.22 * sin(3.0 * u + time * 1.15) + 0.14 * cos(5.0 * u - time * 1.45 + 0.9);
    return (t / 1.0498) * organic;
}

float3 pickPalette(int idx) {
    if (idx <= 0) return pal0;
    if (idx == 1) return pal1;
    if (idx == 2) return pal2;
    if (idx == 3) return pal3;
    if (idx == 4) return pal4;
    if (idx == 5) return pal5;
    return pal6;
}

float3 paletteAt(float u) {
    float x = fract(u) * 7.0;
    int i = min(int(floor(x)), 6);
    int j = i == 6 ? 0 : i + 1;
    float m = fract(x);
    m = m * m * (3.0 - 2.0 * m);
    return mix(pickPalette(i), pickPalette(j), m);
}

float linearToSrgb1(float c) {
    return c <= 0.0031308 ? 12.92 * c : 1.055 * pow(max(c, 0.00001), 1.0 / 2.4) - 0.055;
}

float3 oklabToSRGB(float3 c) {
    float l = c.x + 0.3963377774 * c.y + 0.2158037573 * c.z;
    float m = c.x - 0.1055613458 * c.y - 0.0638541728 * c.z;
    float s = c.x - 0.0894841775 * c.y - 1.2914855480 * c.z;
    l = l * l * l;
    m = m * m * m;
    s = s * s * s;
    float3 lin = clamp(
        float3(
            4.0767416621 * l - 3.3077115913 * m + 0.2309699292 * s,
            -1.2684380046 * l + 2.6097574011 * m - 0.3413193965 * s,
            -0.0041960863 * l - 0.7034186147 * m + 1.7076147010 * s
        ),
        0.0,
        1.0
    );
    return float3(linearToSrgb1(lin.r), linearToSrgb1(lin.g), linearToSrgb1(lin.b));
}

float dither(float2 px) {
    return fract(52.9829189 * fract(dot(px, float2(0.06711056, 0.00583715)))) - 0.5;
}

half4 main(float2 fragCoord) {
    float2 p = fragCoord / max(uDensity, 0.001);
    float glow = uField1.z;
    float rim = uField2.y;
    float rimWidth = uRimParams.x;
    float rimSoftness = uRimParams.y;
    float cornerRadius = uRimParams.z;
    float unevenness = uRimParams.w;
    float pulse = uHairParams.x;
    float hairWidth = uHairParams.y;
    float hairOpacity = uHairParams.z;
    float hairWhite = uHairParams.w;
    float light = uField3.z;

    float2 c = p - uSizeDp * 0.5;
    float inset = max(-continuousRectSDF(c, uSizeDp * 0.5, cornerRadius), 0.0);
    float maxRimInset = max(rimWidth * 4.2 * (1.0 + 2.2 * unevenness), hairWidth * 0.5 + 1.5);
    bool nearEdge = rim > 0.0 && inset < maxRimInset;
    if (glow <= 0.0 && !nearEdge) {
        return half4(0.0);
    }

    Field w = fieldAt(p);
    float d = w.d;
    float time = uField1.y;
    float lead = uBandParams.x;
    float tail = uBandParams.y;
    float strength = uBandParams.z;

    bool ring = uField2.w > 0.5;
    float turn = atan(w.q.y, w.q.x);
    float arcTurn = atan(w.q.y, w.q.x * uField1.x);
    float spanAxis = ring ? uSizeDp.x : (abs(sin(uField2.z)) > 0.7 ? uSizeDp.y : uSizeDp.x);
    float orientSign = cos(uField2.z) < 0.0 ? -1.0 : 1.0;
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
            float k = 1.0 - d / max(localLead, 0.001);
            bandA = k * k * k * (k * (k * 6.0 - 15.0) + 10.0);
        } else {
            float tailSpan = max(tail * mix(0.48, 1.38, lobes), 0.001);
            float base = max(1.0 - clamp(-d / tailSpan, 0.0, 1.0), 0.00001);
            bandA = pow(base, 2.15);
        }
        bandA *= glow * strength * mix(0.62, 1.0, exp(-inset / 150.0)) * heldAt(p);
    }

    float around = atan(c.y / max(uSizeDp.y, 1.0), c.x / max(uSizeDp.x, 1.0));
    float rimA = 0.0;
    float hairA = 0.0;
    float shimmer = 0.5;
    if (nearEdge) {
        float2 edge = perimeterAt(c, uSizeDp * 0.5, cornerRadius);
        float thickness = 1.0;
        if (unevenness > 0.0) {
            thickness = max(1.0 + (rimThickness(edge.x, edge.y, time) - 1.0) * unevenness, 0.03);
        }
        float wRim = max(rimWidth * thickness, 0.001);
        float kCore = inset / wRim;
        float kHalo = inset / (wRim * 1.75);
        float edgeGuard = 1.0 - smoothstep(maxRimInset * 0.68, maxRimInset, inset);
        float hug = (0.72 * exp(-kCore * kCore) + 0.28 * exp(-kHalo * kHalo)) * edgeGuard;
        float lumpPresence = unevenness > 0.0 ? smoothstep(0.05, 0.88, thickness) : 1.0;
        float reached = 1.0 - smoothstep(-lead * 0.75, lead * 0.55, d);
        float lumpHold = (min(thickness, 2.6) - 1.0) * rimSoftness * 0.36;
        float kept = smoothstep(-rimSoftness, rimSoftness, d + (uField0.w - uField2.x) / w.g + lumpHold);
        shimmer = 0.5 + 0.5 * sin(time * 3.1 - edge.x / edge.y * 4.0 * PI);
        rimA = hug * lumpPresence * reached * kept * rim * mix(1.0, 0.68 + 0.32 * shimmer, pulse);

        if (hairWidth > 0.0) {
            float line = 1.0 - smoothstep(hairWidth * 0.5, hairWidth * 0.5 + 0.85, inset);
            float hairKept = smoothstep(-rimSoftness, rimSoftness, d + (uField0.w - uField3.y) / w.g + lumpHold * 0.5);
            hairA = line * reached * hairKept * rim * hairOpacity
                * mix(0.32, 1.0, smoothstep(0.08, 1.45, thickness))
                * mix(1.0, 0.52 + 0.48 * shimmer, pulse);
        }
    }

    float a = 1.0 - (1.0 - bandA) * (1.0 - rimA);
    float total = 1.0 - (1.0 - a) * (1.0 - hairA);
    if (total <= 0.0005) {
        return half4(0.0);
    }

    float flow = 0.62 + (ring ? turn / (2.0 * PI) : along * 0.22 + 0.06 * sin(arcTurn * 2.0 + time * 0.8)) +
        time * 0.13 + d * 0.0015 + (ring ? 0.0 : 0.05 * sin(w.q.y * 0.009 + time));
    float3 lab = paletteAt(flow);
    lab = mix(lab, palAhead, 0.52 * exp(-sq((d - 32.0) / 56.0)));
    lab = mix(lab, palBehind, 0.52 * exp(-sq((d + 88.0) / 78.0)));
    lab.yz *= 1.24;
    float crestW = mix(20.0, 34.0, lobes);
    float crest = 0.54 * exp(-sq((d + 8.0) / crestW)) + 0.22 * exp(-sq((d + 18.0) / (crestW * 2.1)));
    lab = mix(lab, float3(0.99, 0.0, 0.0), crest * (1.0 - light));

    float3 rimLab = paletteAt(around / (2.0 * PI) + time * (0.11 + 0.22 * pulse) + inset * 0.0022);
    rimLab.yz *= 1.20;
    lab = mix(lab, rimLab, rimA / (rimA + bandA + 0.0001));

    float3 rgb = oklabToSRGB(lab);
    if (hairA > 0.0) {
        float3 hairTarget = mix(float3(1.0), float3(0.05), light);
        float3 hair = mix(oklabToSRGB(rimLab), hairTarget, hairWhite * (0.45 + 0.55 * shimmer));
        rgb = (rgb * a * (1.0 - hairA) + hair * hairA) / total;
    }

    float noise = dither(fragCoord) * 2.0 / 255.0;
    float outAlpha = clamp(total + noise, 0.0, 1.0);
    float3 outPremul = clamp(rgb * total + noise, 0.0, 1.0);
    return half4(half3(outPremul), half(outAlpha));
}
"""

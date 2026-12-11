package dev.dimension.flare.ui.component

import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.dimension.flare.ui.component.platform.platformReducesMotion
import kotlin.math.hypot
import kotlin.math.sin

private val SpectralCyan = Color(0xFF38BDF8)
private val SpectralViolet = Color(0xFF8B5CF6)
private val SpectralMagenta = Color(0xFFEC4899)
private val SpectralAmber = Color(0xFFF59E0B)

@Composable
public fun GlassVoiceWaveGlow(
    active: Boolean,
    modifier: Modifier = Modifier,
    level: Float? = null,
    height: Dp = 76.dp,
    primaryColor: Color = MaterialTheme.colorScheme.primary,
    secondaryColor: Color = MaterialTheme.colorScheme.tertiary,
    reduceMotionOverride: Boolean? = null,
    phaseOverride: Float? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    val reducedMotion = reduceMotionOverride ?: platformReducesMotion()
    val isDark = isSystemInDarkTheme()
    val targetEnvelope = if (active) 1f else 0f
    val envelope by animateFloatAsState(
        targetValue = targetEnvelope,
        animationSpec = tween(durationMillis = if (reducedMotion) 120 else 320),
        label = "glassVoiceWaveEnvelope",
    )
    var elapsedSeconds by remember { mutableFloatStateOf(phaseOverride ?: 0f) }

    LaunchedEffect(active, envelope > 0.001f, reducedMotion, phaseOverride) {
        if (phaseOverride != null) {
            elapsedSeconds = phaseOverride
            return@LaunchedEffect
        }
        if (reducedMotion || (!active && envelope <= 0.001f)) {
            return@LaunchedEffect
        }
        var lastNanos = withFrameNanos { it }
        while (active || envelope > 0.001f) {
            val now = withFrameNanos { it }
            val dt = ((now - lastNanos) / 1e9f).coerceIn(0f, 0.1f)
            elapsedSeconds += dt
            lastNanos = now
        }
    }

    val effectiveTime = phaseOverride ?: elapsedSeconds
    val effectiveEnvelope = if (phaseOverride != null && active) 1f else envelope
    val effectiveLevel =
        if (level != null) {
            GlassWaveMetrics.clampLevel(level) * effectiveEnvelope
        } else {
            GlassWaveMetrics.syntheticVoiceLevel(
                elapsedSeconds = effectiveTime,
                active = active || effectiveEnvelope > 0.001f,
                reducedMotion = reducedMotion,
            ) * effectiveEnvelope
        }

    Box(modifier = modifier) {
        if (effectiveEnvelope > 0.001f) {
            VoiceWaveGlowLayer(
                timeSeconds = effectiveTime,
                level = effectiveLevel,
                envelope = effectiveEnvelope,
                primaryColor = primaryColor,
                secondaryColor = secondaryColor,
                isDark = isDark,
                reducedMotion = reducedMotion,
                modifier =
                    Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(height),
            )
        }
        content()
    }
}

@Composable
private fun VoiceWaveGlowLayer(
    timeSeconds: Float,
    level: Float,
    envelope: Float,
    primaryColor: Color,
    secondaryColor: Color,
    isDark: Boolean,
    reducedMotion: Boolean,
    modifier: Modifier = Modifier,
) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !reducedMotion) {
        VoiceWaveGlowAgslCanvas(
            timeSeconds = timeSeconds,
            level = level,
            envelope = envelope,
            primaryColor = primaryColor,
            secondaryColor = secondaryColor,
            isDark = isDark,
            modifier = modifier,
        )
    } else {
        VoiceWaveGlowFallbackCanvas(
            timeSeconds = timeSeconds,
            level = level,
            envelope = envelope,
            primaryColor = primaryColor,
            secondaryColor = secondaryColor,
            isDark = isDark,
            reducedMotion = reducedMotion,
            modifier = modifier,
        )
    }
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
@Composable
private fun VoiceWaveGlowAgslCanvas(
    timeSeconds: Float,
    level: Float,
    envelope: Float,
    primaryColor: Color,
    secondaryColor: Color,
    isDark: Boolean,
    modifier: Modifier = Modifier,
) {
    val shader =
        remember {
            runCatching { RuntimeShader(GLASS_VOICE_WAVE_AGSL) }.getOrNull()
        }
    if (shader == null) {
        VoiceWaveGlowFallbackCanvas(
            timeSeconds = timeSeconds,
            level = level,
            envelope = envelope,
            primaryColor = primaryColor,
            secondaryColor = secondaryColor,
            isDark = isDark,
            reducedMotion = false,
            modifier = modifier,
        )
        return
    }
    val brush = remember(shader) { ShaderBrush(shader) }
    Canvas(modifier = modifier) {
        if (size.width <= 0f || size.height <= 0f) return@Canvas
        if (!drawContext.canvas.nativeCanvas.isHardwareAccelerated) {
            drawVoiceWaveFallback(
                timeSeconds = timeSeconds,
                level = level,
                envelope = envelope,
                primaryColor = primaryColor,
                secondaryColor = secondaryColor,
                isDark = isDark,
                reducedMotion = false,
            )
            return@Canvas
        }
        shader.setFloatUniform("resolution", size.width, size.height)
        shader.setFloatUniform("time", timeSeconds)
        shader.setFloatUniform("level", level)
        shader.setFloatUniform("envelope", envelope)
        shader.setFloatUniform("darkMode", if (isDark) 1f else 0f)
        shader.setFloatUniform("primaryColor", primaryColor.red, primaryColor.green, primaryColor.blue)
        shader.setFloatUniform("secondaryColor", secondaryColor.red, secondaryColor.green, secondaryColor.blue)
        drawRect(brush = brush)
    }
}

@Composable
private fun VoiceWaveGlowFallbackCanvas(
    timeSeconds: Float,
    level: Float,
    envelope: Float,
    primaryColor: Color,
    secondaryColor: Color,
    isDark: Boolean,
    reducedMotion: Boolean,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        if (size.width <= 0f || size.height <= 0f) return@Canvas
        drawVoiceWaveFallback(
            timeSeconds = timeSeconds,
            level = level,
            envelope = envelope,
            primaryColor = primaryColor,
            secondaryColor = secondaryColor,
            isDark = isDark,
            reducedMotion = reducedMotion,
        )
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawVoiceWaveFallback(
    timeSeconds: Float,
    level: Float,
    envelope: Float,
    primaryColor: Color,
    secondaryColor: Color,
    isDark: Boolean,
    reducedMotion: Boolean,
) {
    val alphaScale = (if (isDark) 0.62f else 0.48f) * envelope
    val drift = if (reducedMotion) 0f else sin(timeSeconds * 1.9f) * size.width * 0.14f
    val secondaryDrift = if (reducedMotion) 0f else sin(timeSeconds * 1.35f + 1.4f) * size.width * 0.18f
    val tertiaryDrift = if (reducedMotion) 0f else sin(timeSeconds * 2.4f + 2.7f) * size.width * 0.12f
    val glowRadius = size.width * (0.44f + 0.20f * level)

    drawRect(
        brush =
            Brush.verticalGradient(
                0f to Color.Transparent,
                0.48f to SpectralViolet.copy(alpha = alphaScale * (0.28f + 0.34f * level)),
                0.78f to SpectralMagenta.copy(alpha = alphaScale * (0.42f + 0.38f * level)),
                1f to SpectralCyan.copy(alpha = alphaScale * (0.62f + 0.38f * level)),
            ),
    )
    drawCircle(
        brush =
            Brush.radialGradient(
                colors =
                    listOf(
                        SpectralCyan.copy(alpha = alphaScale * (0.68f + 0.32f * level)),
                        primaryColor.copy(alpha = alphaScale * 0.35f),
                        Color.Transparent,
                    ),
                center = Offset(size.width * 0.35f + drift, size.height * 0.98f),
                radius = glowRadius.coerceAtLeast(1f),
            ),
        radius = glowRadius.coerceAtLeast(1f),
        center = Offset(size.width * 0.35f + drift, size.height * 0.98f),
    )
    drawCircle(
        brush =
            Brush.radialGradient(
                colors =
                    listOf(
                        SpectralMagenta.copy(alpha = alphaScale * (0.58f + 0.32f * level)),
                        secondaryColor.copy(alpha = alphaScale * 0.30f),
                        Color.Transparent,
                    ),
                center = Offset(size.width * 0.65f - secondaryDrift, size.height * 0.96f),
                radius = (glowRadius * 0.88f).coerceAtLeast(1f),
            ),
        radius = (glowRadius * 0.88f).coerceAtLeast(1f),
        center = Offset(size.width * 0.65f - secondaryDrift, size.height * 0.96f),
    )
    drawCircle(
        brush =
            Brush.radialGradient(
                colors =
                    listOf(
                        SpectralAmber.copy(alpha = alphaScale * (0.34f + 0.28f * level)),
                        Color.Transparent,
                    ),
                center = Offset(size.width * 0.5f + tertiaryDrift, size.height * 1.02f),
                radius = (glowRadius * 0.68f).coerceAtLeast(1f),
            ),
        radius = (glowRadius * 0.68f).coerceAtLeast(1f),
        center = Offset(size.width * 0.5f + tertiaryDrift, size.height * 1.02f),
    )
}

@Composable
public fun GlassDistortionWaveOverlay(
    trigger: Any?,
    modifier: Modifier = Modifier,
    direction: GlassWaveDirection = GlassWaveDirection.Center,
    durationMillis: Long = GlassWaveMetrics.DISTORTION_DURATION_MS,
    primaryColor: Color = MaterialTheme.colorScheme.primary,
    secondaryColor: Color = MaterialTheme.colorScheme.tertiary,
    playOnMount: Boolean = false,
    reduceMotionOverride: Boolean? = null,
    progressOverride: Float? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    if (direction == GlassWaveDirection.Vertical && progressOverride == null) {
        GlassDistortionWaveBox(
            trigger = trigger,
            modifier = modifier,
            style = GlassDistortionWaveStyle.VerticalDown,
            appearance = GlassDistortionWaveAppearance.Dark,
            playOnMount = playOnMount,
            reduceMotionOverride = reduceMotionOverride,
            content = content,
        )
        return
    }
    val reducedMotion = reduceMotionOverride ?: platformReducesMotion()
    val isDark = isSystemInDarkTheme()
    var hasRendered by remember { mutableStateOf(false) }
    var progress by remember { mutableFloatStateOf(progressOverride ?: 1f) }

    LaunchedEffect(trigger, reducedMotion, durationMillis, progressOverride, playOnMount) {
        if (progressOverride != null) {
            progress = progressOverride.coerceIn(0f, 1f)
            return@LaunchedEffect
        }
        if (!hasRendered) {
            hasRendered = true
            if (!playOnMount) {
                progress = 1f
                return@LaunchedEffect
            }
        }
        if (reducedMotion || durationMillis <= 0L) {
            progress = 1f
            return@LaunchedEffect
        }
        val startNanos = withFrameNanos { it }
        progress = 0.001f
        while (true) {
            val now = withFrameNanos { it }
            val elapsedMs = (now - startNanos) / 1_000_000L
            val next = GlassWaveMetrics.distortionProgress(elapsedMs, durationMillis)
            progress = next
            if (next >= 1f) break
        }
    }

    val activeProgress = progressOverride?.coerceIn(0f, 1f) ?: progress
    val bandStrength = GlassWaveMetrics.distortionBandStrength(activeProgress)
    val isWaveVisible = !reducedMotion && bandStrength > 0.001f

    val shader =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            remember {
                runCatching { RuntimeShader(GLASS_DISTORTION_WAVE_AGSL) }.getOrNull()
            }
        } else {
            null
        }

    val effectModifier =
        if (!isWaveVisible) {
            Modifier
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && shader != null) {
            Modifier.distortionWaveAgsl(
                shader = shader,
                progress = activeProgress,
                strength = bandStrength,
                direction = direction,
                primaryColor = primaryColor,
                secondaryColor = secondaryColor,
                isDark = isDark,
            )
        } else {
            Modifier.distortionWaveFallback(
                progress = activeProgress,
                strength = bandStrength,
                direction = direction,
                primaryColor = primaryColor,
                secondaryColor = secondaryColor,
                isDark = isDark,
            )
        }

    Box(modifier = modifier.then(effectModifier), content = content)
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private fun Modifier.distortionWaveAgsl(
    shader: RuntimeShader,
    progress: Float,
    strength: Float,
    direction: GlassWaveDirection,
    primaryColor: Color,
    secondaryColor: Color,
    isDark: Boolean,
): Modifier =
    graphicsLayer {
        if (size.width > 0f && size.height > 0f) {
            shader.setFloatUniform("resolution", size.width, size.height)
            shader.setFloatUniform("progress", progress)
            shader.setFloatUniform("strength", strength)
            shader.setFloatUniform("direction", direction.shaderCode.toFloat())
            shader.setFloatUniform("darkMode", if (isDark) 1f else 0f)
            shader.setFloatUniform("primaryColor", primaryColor.red, primaryColor.green, primaryColor.blue)
            shader.setFloatUniform("secondaryColor", secondaryColor.red, secondaryColor.green, secondaryColor.blue)
            renderEffect = RenderEffect.createRuntimeShaderEffect(shader, "content").asComposeRenderEffect()
        }
    }

private fun Modifier.distortionWaveFallback(
    progress: Float,
    strength: Float,
    direction: GlassWaveDirection,
    primaryColor: Color,
    secondaryColor: Color,
    isDark: Boolean,
): Modifier =
    drawWithContent {
        drawContent()
        if (size.width <= 0f || size.height <= 0f) return@drawWithContent
        val alpha = (if (isDark) 0.42f else 0.34f) * strength
        when (direction) {
            GlassWaveDirection.Center -> {
                val maxRadius = hypot(size.width, size.height) * 0.68f
                val radius = (progress * maxRadius).coerceAtLeast(1f)
                val inner = (radius - maxRadius * 0.24f).coerceAtLeast(0f) / radius
                val mid1 = (inner + (1f - inner) * 0.30f).coerceIn(0.05f, 0.92f)
                val mid2 = (inner + (1f - inner) * 0.62f).coerceIn(0.08f, 0.95f)
                val mid3 = (inner + (1f - inner) * 0.85f).coerceIn(0.12f, 0.98f)
                drawCircle(
                    brush =
                        Brush.radialGradient(
                            0f to Color.Transparent,
                            inner.coerceIn(0f, 0.88f) to Color.Transparent,
                            mid1 to SpectralMagenta.copy(alpha = alpha * 0.72f),
                            mid2 to SpectralViolet.copy(alpha = alpha * 0.95f),
                            mid3 to SpectralCyan.copy(alpha = alpha),
                            1f to Color.Transparent,
                            center = center,
                            radius = radius,
                        ),
                    radius = radius,
                    center = center,
                )
            }

            GlassWaveDirection.Horizontal -> {
                val band = size.width * 0.32f
                val frontX = -band + progress * (size.width + band * 2f)
                drawRect(
                    brush =
                        Brush.horizontalGradient(
                            colors =
                                listOf(
                                    Color.Transparent,
                                    SpectralAmber.copy(alpha = alpha * 0.55f),
                                    SpectralMagenta.copy(alpha = alpha * 0.82f),
                                    SpectralViolet.copy(alpha = alpha * 0.95f),
                                    SpectralCyan.copy(alpha = alpha),
                                    primaryColor.copy(alpha = alpha * 0.55f),
                                    Color.Transparent,
                                ),
                            startX = frontX - band,
                            endX = frontX + band,
                        ),
                )
            }

            GlassWaveDirection.Vertical -> {
                val band = size.height * 0.32f
                val frontY = -band + progress * (size.height + band * 2f)
                drawRect(
                    brush =
                        Brush.verticalGradient(
                            colors =
                                listOf(
                                    Color.Transparent,
                                    SpectralAmber.copy(alpha = alpha * 0.55f),
                                    SpectralMagenta.copy(alpha = alpha * 0.82f),
                                    SpectralViolet.copy(alpha = alpha * 0.95f),
                                    SpectralCyan.copy(alpha = alpha),
                                    secondaryColor.copy(alpha = alpha * 0.55f),
                                    Color.Transparent,
                                ),
                            startY = frontY - band,
                            endY = frontY + band,
                        ),
                )
            }
        }
    }

private const val GLASS_VOICE_WAVE_AGSL = """
uniform float2 resolution;
uniform float time;
uniform float level;
uniform float envelope;
uniform float darkMode;
uniform float3 primaryColor;
uniform float3 secondaryColor;

float3 spectralPalette(float t) {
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

half4 main(float2 fragCoord) {
    float2 uv = fragCoord / max(resolution, float2(1.0));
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

    float3 spectrum = spectralPalette(x * 0.85 + time * 0.14 + w2 * 0.16);
    float3 themeMix = mix(primaryColor, secondaryColor, clamp(x * 0.7 + 0.3 * w1, 0.0, 1.0));
    float3 prismTint = mix(spectrum, themeMix, 0.26);
    float3 glassWhite = float3(0.95, 0.98, 1.0);
    float3 finalRgb = mix(prismTint, glassWhite, crest * (darkMode > 0.5 ? 0.45 : 0.58));

    float baseAlpha = (body * (0.50 + 0.38 * level) + crest * (0.42 + 0.32 * level) + secondaryCrest * 0.18) * envelope;
    float alpha = clamp(baseAlpha * (darkMode > 0.5 ? 0.84 : 0.68), 0.0, 0.94);
    return half4(half3(finalRgb * alpha), half(alpha));
}
"""

private const val GLASS_DISTORTION_WAVE_AGSL = """
uniform shader content;
uniform float2 resolution;
uniform float progress;
uniform float strength;
uniform float direction;
uniform float darkMode;
uniform float3 primaryColor;
uniform float3 secondaryColor;

float3 spectralPalette(float t) {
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

half4 main(float2 fragCoord) {
    float2 safeRes = max(resolution, float2(1.0));
    float2 uv = fragCoord / safeRes;
    float2 dirVec = float2(0.0, 1.0);
    float dist = 0.0;
    float colorPhase = 0.0;

    if (direction > 1.5) {
        float2 centered = (fragCoord - safeRes * 0.5) / max(length(safeRes) * 0.52, 1.0);
        float radius = length(centered);
        float angle = atan(centered.y, centered.x);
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

    float2 pR = clamp(fragCoord + offset + chroma, float2(0.5), safeRes - 0.5);
    float2 pG = clamp(fragCoord + offset, float2(0.5), safeRes - 0.5);
    float2 pB = clamp(fragCoord + offset - chroma, float2(0.5), safeRes - 0.5);

    half4 sR = content.eval(pR);
    half4 sG = content.eval(pG);
    half4 sB = content.eval(pB);
    float3 refracted = float3(sR.r, sG.g, sB.b);

    float3 spectrum = spectralPalette(colorPhase);
    float3 themeMix = mix(primaryColor, secondaryColor, clamp(uv.x * 0.6 + uv.y * 0.4, 0.0, 1.0));
    float3 prismColor = mix(spectrum, themeMix, 0.22);

    float primaryCrest = exp(-pow(dist / 0.038, 2.0)) * strength;
    float secondaryCrest = exp(-pow(trailingDist / 0.036, 2.0)) * strength * 0.45;
    float tintMix = clamp(totalBand * (darkMode > 0.5 ? 0.44 : 0.34), 0.0, 0.58);
    float3 lit = mix(refracted, prismColor, tintMix);
    lit += prismColor * (primaryCrest * 0.34 + secondaryCrest * 0.18);
    lit += float3(0.96, 0.98, 1.0) * primaryCrest * (darkMode > 0.5 ? 0.28 : 0.36);

    return half4(half3(clamp(lit, 0.0, 1.0)), sG.a);
}
"""

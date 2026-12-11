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
    val alphaScale = (if (isDark) 0.56f else 0.42f) * envelope
    val cyanPrism = Color(0xFF38BDF8)
    val drift = if (reducedMotion) 0f else sin(timeSeconds * 1.9f) * size.width * 0.12f
    val secondaryDrift = if (reducedMotion) 0f else sin(timeSeconds * 1.35f + 1.4f) * size.width * 0.16f
    val glowRadius = size.width * (0.42f + 0.18f * level)

    drawRect(
        brush =
            Brush.verticalGradient(
                0f to Color.Transparent,
                0.55f to primaryColor.copy(alpha = alphaScale * (0.28f + 0.35f * level)),
                1f to cyanPrism.copy(alpha = alphaScale * (0.55f + 0.45f * level)),
            ),
    )
    drawCircle(
        brush =
            Brush.radialGradient(
                colors =
                    listOf(
                        primaryColor.copy(alpha = alphaScale * (0.65f + 0.35f * level)),
                        Color.Transparent,
                    ),
                center = Offset(size.width * 0.5f + drift, size.height * 0.98f),
                radius = glowRadius.coerceAtLeast(1f),
            ),
        radius = glowRadius.coerceAtLeast(1f),
        center = Offset(size.width * 0.5f + drift, size.height * 0.98f),
    )
    drawCircle(
        brush =
            Brush.radialGradient(
                colors =
                    listOf(
                        secondaryColor.copy(alpha = alphaScale * (0.52f + 0.30f * level)),
                        Color.Transparent,
                    ),
                center = Offset(size.width * 0.5f - secondaryDrift, size.height * 0.96f),
                radius = (glowRadius * 0.85f).coerceAtLeast(1f),
            ),
        radius = (glowRadius * 0.85f).coerceAtLeast(1f),
        center = Offset(size.width * 0.5f - secondaryDrift, size.height * 0.96f),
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
    reduceMotionOverride: Boolean? = null,
    progressOverride: Float? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    val reducedMotion = reduceMotionOverride ?: platformReducesMotion()
    val isDark = isSystemInDarkTheme()
    var hasRendered by remember { mutableStateOf(false) }
    var progress by remember { mutableFloatStateOf(progressOverride ?: 1f) }

    LaunchedEffect(trigger, reducedMotion, durationMillis, progressOverride) {
        if (progressOverride != null) {
            progress = progressOverride.coerceIn(0f, 1f)
            return@LaunchedEffect
        }
        if (!hasRendered) {
            hasRendered = true
            progress = 1f
            return@LaunchedEffect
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
        val cyanPrism = Color(0xFF38BDF8)
        val alpha = (if (isDark) 0.34f else 0.26f) * strength
        when (direction) {
            GlassWaveDirection.Center -> {
                val maxRadius = hypot(size.width, size.height) * 0.65f
                val radius = (progress * maxRadius).coerceAtLeast(1f)
                val inner = (radius - maxRadius * 0.18f).coerceAtLeast(0f) / radius
                drawCircle(
                    brush =
                        Brush.radialGradient(
                            0f to Color.Transparent,
                            inner.coerceIn(0f, 0.9f) to Color.Transparent,
                            ((inner + 1f) * 0.5f).coerceIn(0.05f, 0.96f) to primaryColor.copy(alpha = alpha),
                            0.98f to cyanPrism.copy(alpha = alpha * 0.85f),
                            1f to Color.Transparent,
                            center = center,
                            radius = radius,
                        ),
                    radius = radius,
                    center = center,
                )
            }

            GlassWaveDirection.Horizontal -> {
                val band = size.width * 0.28f
                val frontX = -band + progress * (size.width + band * 2f)
                drawRect(
                    brush =
                        Brush.horizontalGradient(
                            colors =
                                listOf(
                                    Color.Transparent,
                                    primaryColor.copy(alpha = alpha),
                                    cyanPrism.copy(alpha = alpha * 0.9f),
                                    secondaryColor.copy(alpha = alpha * 0.7f),
                                    Color.Transparent,
                                ),
                            startX = frontX - band,
                            endX = frontX + band,
                        ),
                )
            }

            GlassWaveDirection.Vertical -> {
                val band = size.height * 0.28f
                val frontY = -band + progress * (size.height + band * 2f)
                drawRect(
                    brush =
                        Brush.verticalGradient(
                            colors =
                                listOf(
                                    Color.Transparent,
                                    primaryColor.copy(alpha = alpha),
                                    cyanPrism.copy(alpha = alpha * 0.9f),
                                    secondaryColor.copy(alpha = alpha * 0.7f),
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

half4 main(float2 fragCoord) {
    float2 uv = fragCoord / max(resolution, float2(1.0));
    float x = uv.x;
    float yFromBottom = 1.0 - uv.y;

    float centerFocus = exp(-pow((x - 0.5) * 2.15, 2.0));
    float w1 = sin(x * 7.5 + time * 2.6) * 0.5 + 0.5;
    float w2 = sin(x * 13.0 - time * 3.4 + 1.3) * 0.5 + 0.5;
    float w3 = sin(x * 4.2 + time * 1.5 - 0.8) * 0.5 + 0.5;
    float wave = (0.48 * w1 + 0.32 * w2 + 0.20 * w3);

    float ridgeHeight = (0.18 + 0.52 * level) * (0.45 + 0.55 * centerFocus) * (0.65 + 0.35 * wave);
    float body = smoothstep(ridgeHeight + 0.34, 0.0, yFromBottom);
    float crest = exp(-pow((yFromBottom - ridgeHeight * 0.62) / 0.14, 2.0)) * centerFocus;

    float3 cyanPrism = float3(0.22, 0.74, 0.97);
    float3 glassWhite = float3(0.92, 0.97, 1.0);
    float mixFactor = clamp(x * 0.75 + 0.25 * w2, 0.0, 1.0);
    float3 baseTint = mix(primaryColor, secondaryColor, mixFactor);
    float3 prismTint = mix(baseTint, cyanPrism, 0.38 + 0.24 * w1);
    float3 finalRgb = mix(prismTint, glassWhite, crest * (darkMode > 0.5 ? 0.42 : 0.55));

    float baseAlpha = (body * (0.48 + 0.36 * level) + crest * (0.34 + 0.32 * level)) * envelope;
    float alpha = clamp(baseAlpha * (darkMode > 0.5 ? 0.78 : 0.62), 0.0, 0.92);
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

half4 main(float2 fragCoord) {
    float2 safeRes = max(resolution, float2(1.0));
    float2 uv = fragCoord / safeRes;
    float2 dirVec = float2(0.0, 1.0);
    float dist = 0.0;

    if (direction > 1.5) {
        float2 centered = (fragCoord - safeRes * 0.5) / max(length(safeRes) * 0.55, 1.0);
        float radius = length(centered);
        dirVec = centered / max(radius, 0.001);
        float front = progress * 1.18;
        dist = radius - front;
    } else if (direction > 0.5) {
        dirVec = float2(1.0, 0.0);
        float ripple = sin(uv.y * 12.0 + progress * 8.0) * 0.035;
        float front = -0.15 + progress * 1.30;
        dist = (uv.x + ripple) - front;
    } else {
        dirVec = float2(0.0, 1.0);
        float ripple = sin(uv.x * 12.0 + progress * 8.0) * 0.035;
        float front = -0.15 + progress * 1.30;
        dist = (uv.y + ripple) - front;
    }

    float band = exp(-pow(dist / 0.11, 2.0)) * strength;
    float waveSlope = -dist * band;
    float displacement = waveSlope * min(safeRes.x, safeRes.y) * 0.14;
    float2 offset = dirVec * displacement;
    float2 chroma = dirVec * (band * 5.5);

    float2 pR = clamp(fragCoord + offset + chroma, float2(0.5), safeRes - 0.5);
    float2 pG = clamp(fragCoord + offset, float2(0.5), safeRes - 0.5);
    float2 pB = clamp(fragCoord + offset - chroma, float2(0.5), safeRes - 0.5);

    half4 sR = content.eval(pR);
    half4 sG = content.eval(pG);
    half4 sB = content.eval(pB);
    float3 refracted = float3(sR.r, sG.g, sB.b);

    float3 cyanPrism = float3(0.22, 0.74, 0.97);
    float3 tint = mix(primaryColor, secondaryColor, clamp(uv.x * 0.6 + uv.y * 0.4, 0.0, 1.0));
    tint = mix(tint, cyanPrism, 0.42);
    float crest = exp(-pow(dist / 0.045, 2.0)) * strength;
    float tintMix = clamp(band * (darkMode > 0.5 ? 0.34 : 0.24), 0.0, 0.45);
    float3 lit = mix(refracted, tint, tintMix) + float3(0.94, 0.98, 1.0) * crest * (darkMode > 0.5 ? 0.24 : 0.32);

    return half4(half3(clamp(lit, 0.0, 1.0)), sG.a);
}
"""

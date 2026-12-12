package dev.dimension.flare.ui.component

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
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.dimension.flare.ui.component.platform.platformReducesMotion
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
@Suppress("UNUSED_PARAMETER")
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
    useWindowCorners: Boolean = false,
    cornerRadiusDp: Double? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    val style =
        when (direction) {
            GlassWaveDirection.Vertical -> GlassDistortionWaveStyle.VerticalDown
            GlassWaveDirection.Horizontal -> GlassDistortionWaveStyle.Horizontal
            GlassWaveDirection.Center -> GlassDistortionWaveStyle.CenterShowcase
        }
    GlassDistortionWaveBox(
        trigger = trigger,
        modifier = modifier,
        style = style,
        appearance = GlassDistortionWaveAppearance.Dark,
        useWindowCorners = useWindowCorners,
        cornerRadiusDp = cornerRadiusDp,
        playOnMount = playOnMount,
        reduceMotionOverride = reduceMotionOverride,
        progressOverride = progressOverride,
        enabled = durationMillis > 0L,
        content = content,
    )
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

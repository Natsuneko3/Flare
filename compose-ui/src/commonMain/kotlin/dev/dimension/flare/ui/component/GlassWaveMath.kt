package dev.dimension.flare.ui.component

import kotlin.math.PI
import kotlin.math.pow
import kotlin.math.sin

public enum class GlassWaveDirection(
    internal val shaderCode: Int,
) {
    Vertical(0),
    Horizontal(1),
    Center(2),
}

public object GlassWaveMetrics {
    public const val DISTORTION_DURATION_MS: Long = 460L
    public const val VOICE_ENERGY_PERIOD_SEC: Float = 2.4f
    public const val REDUCED_MOTION_VOICE_LEVEL: Float = 0.32f

    public fun distortionProgress(
        elapsedMs: Long,
        durationMs: Long = DISTORTION_DURATION_MS,
    ): Float {
        if (durationMs <= 0L) return 1f
        val linear = (elapsedMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
        val inv = 1f - linear
        return 1f - inv * inv * inv
    }

    public fun distortionBandStrength(progress: Float): Float {
        val clamped = progress.coerceIn(0f, 1f)
        if (clamped <= 0f || clamped >= 1f) return 0f
        return sin(clamped * PI).toFloat().coerceIn(0f, 1f).pow(0.85f)
    }

    public fun syntheticVoiceLevel(
        elapsedSeconds: Float,
        active: Boolean,
        reducedMotion: Boolean,
    ): Float {
        if (!active) return 0f
        if (reducedMotion) return REDUCED_MOTION_VOICE_LEVEL
        val phase = (elapsedSeconds / VOICE_ENERGY_PERIOD_SEC) * (2.0 * PI)
        val primary = 0.5 + 0.5 * sin(phase)
        val harmonic = 0.5 + 0.5 * sin(phase * 1.73 + 0.9)
        val shimmer = 0.5 + 0.5 * sin(phase * 2.85 + 2.1)
        val combined = 0.52 * primary + 0.31 * harmonic + 0.17 * shimmer
        return (0.24 + 0.68 * combined).toFloat().coerceIn(0f, 1f)
    }

    public fun clampLevel(level: Float): Float = level.coerceIn(0f, 1f)
}

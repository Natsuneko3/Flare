package dev.dimension.flare.ui.component

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class GlassWaveMathTest {
    @Test
    fun distortionProgressEasesMonotonicallyAndClamps() {
        assertEquals(0f, GlassWaveMetrics.distortionProgress(-100L), 0.0001f)
        assertEquals(0f, GlassWaveMetrics.distortionProgress(0L), 0.0001f)
        val quarter = GlassWaveMetrics.distortionProgress(GlassWaveMetrics.DISTORTION_DURATION_MS / 4L)
        val half = GlassWaveMetrics.distortionProgress(GlassWaveMetrics.DISTORTION_DURATION_MS / 2L)
        val threeQuarters = GlassWaveMetrics.distortionProgress((GlassWaveMetrics.DISTORTION_DURATION_MS * 3L) / 4L)
        assertTrue(quarter in 0.5f..0.7f, "Expected cubic-out ease at quarter duration, got $quarter")
        assertTrue(half > quarter && threeQuarters > half && threeQuarters < 1f)
        assertEquals(1f, GlassWaveMetrics.distortionProgress(GlassWaveMetrics.DISTORTION_DURATION_MS), 0.0001f)
        assertEquals(1f, GlassWaveMetrics.distortionProgress(GlassWaveMetrics.DISTORTION_DURATION_MS * 2L), 0.0001f)
    }

    @Test
    fun distortionBandStrengthIsZeroAtEndpointsAndPeaksMidway() {
        assertEquals(0f, GlassWaveMetrics.distortionBandStrength(-0.2f), 0.0001f)
        assertEquals(0f, GlassWaveMetrics.distortionBandStrength(0f), 0.0001f)
        assertEquals(1f, GlassWaveMetrics.distortionBandStrength(0.5f), 0.001f)
        assertEquals(0f, GlassWaveMetrics.distortionBandStrength(1f), 0.0001f)
        assertEquals(0f, GlassWaveMetrics.distortionBandStrength(1.5f), 0.0001f)
    }

    @Test
    fun syntheticVoiceLevelRespectsActiveAndReducedMotion() {
        assertEquals(0f, GlassWaveMetrics.syntheticVoiceLevel(0.5f, active = false, reducedMotion = false), 0.0001f)
        assertEquals(0f, GlassWaveMetrics.syntheticVoiceLevel(0.5f, active = false, reducedMotion = true), 0.0001f)
        assertEquals(
            GlassWaveMetrics.REDUCED_MOTION_VOICE_LEVEL,
            GlassWaveMetrics.syntheticVoiceLevel(1.2f, active = true, reducedMotion = true),
            0.0001f,
        )
        val samples = (0..24).map { step -> GlassWaveMetrics.syntheticVoiceLevel(step * 0.1f, active = true, reducedMotion = false) }
        assertTrue(samples.all { it in 0.23f..0.93f })
        assertTrue((samples.maxOrNull() ?: 0f) - (samples.minOrNull() ?: 0f) > 0.25f)
    }

    @Test
    fun clampLevelBoundsInput() {
        assertEquals(0f, GlassWaveMetrics.clampLevel(-1f), 0.0001f)
        assertEquals(0.45f, GlassWaveMetrics.clampLevel(0.45f), 0.0001f)
        assertEquals(1f, GlassWaveMetrics.clampLevel(2.5f), 0.0001f)
    }
}

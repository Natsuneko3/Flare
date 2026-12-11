package dev.dimension.flare.ui.component

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class GlassDistortionWaveMathTest {
    @Test
    fun verticalPresetMatchesLibrariesDevTimingAndParameters() {
        val style = GlassDistortionWaveStyle.Vertical
        assertEquals(GlassDistortionWaveType.Vertical, style.type)
        assertEquals(0.5, style.anticipation, 1e-6)
        assertEquals(2.28, style.travel, 1e-6)
        assertEquals(-0.35, style.linger, 1e-6)
        assertEquals(3.03, style.rimFade, 1e-6)
        assertEquals(0.47, style.hairlineLinger, 1e-6)
        assertEquals(3.0, style.hairlineFade, 1e-6)
        assertEquals(3.62, style.durationSeconds, 1e-6)
        assertEquals(3620, style.durationMillis)
        assertEquals(34.0, style.amplitude, 1e-6)
        assertEquals(150.0, style.lensWidth, 1e-6)
        assertEquals(0.78, style.aberration, 1e-6)
        assertEquals(18.0, style.blur, 1e-6)
        assertEquals(64, style.particleCount)
    }

    @Test
    fun lightSurfaceAdaptationScalesOpacitiesBlurAndPalette() {
        val dark = GlassDistortionWaveStyle.Vertical
        val light = dark.light()
        assertEquals(GlassDistortionWavePalette.LightColorful, light.palette)
        assertEquals(dark.strength * 0.6, light.strength, 1e-6)
        assertEquals(dark.rimStrength * 0.6, light.rimStrength, 1e-6)
        assertEquals(dark.hairlineOpacity * 0.6, light.hairlineOpacity, 1e-6)
        assertEquals(dark.gatherGlow * 0.6, light.gatherGlow, 1e-6)
        assertEquals(dark.blur * 0.35, light.blur, 1e-6)
        assertEquals(dark.blurBehind * 0.5, light.blurBehind, 1e-6)
    }

    @Test
    fun waveFrontProgressesFromAnticipationPullToLaunchAndClear() {
        val style = GlassDistortionWaveStyle.Vertical
        val source = defaultDistortionWaveSource(style.type, widthDp = 393f, heightDp = 852f)

        val anticipationFront =
            GlassWaveFront.compute(
                progress = 0.08,
                source = source,
                widthDp = 393f,
                heightDp = 852f,
                style = style,
            )
        assertFalse(anticipationFront.launched)
        assertTrue(anticipationFront.gravity > 0.0)
        assertEquals(0.0, anticipationFront.energy, 1e-6)

        val midTravelFront =
            GlassWaveFront.compute(
                progress = 0.25,
                source = source,
                widthDp = 393f,
                heightDp = 852f,
                style = style,
            )
        assertTrue(midTravelFront.launched)
        assertTrue(midTravelFront.energy > 0.1)
        assertTrue(midTravelFront.glow > 0.1)
        assertTrue(midTravelFront.squash > 1.0)

        val endFront =
            GlassWaveFront.compute(
                progress = 0.95,
                source = source,
                widthDp = 393f,
                heightDp = 852f,
                style = style,
            )
        assertTrue(endFront.hasCleared)
        assertEquals(0.0, endFront.energy, 1e-6)
        assertEquals(0.0, endFront.glow, 1e-6)
    }

    @Test
    fun rimLumpsAndParticlesAreDeterministic() {
        val style = GlassDistortionWaveStyle.Vertical
        val lumpsA = GlassWaveRim.lumps(time = 1.2, widthDp = 393.0, heightDp = 852.0, cornerRadius = 44.0, pulse = 0.6)
        val lumpsB = GlassWaveRim.lumps(time = 1.2, widthDp = 393.0, heightDp = 852.0, cornerRadius = 44.0, pulse = 0.6)
        assertEquals(21, lumpsA.size)
        for (i in lumpsA.indices) {
            assertTrue(abs(lumpsA[i] - lumpsB[i]) < 1e-5f)
        }

        val source = defaultDistortionWaveSource(style.type, widthDp = 393f, heightDp = 852f)
        val front = GlassWaveFront.compute(progress = 0.22, source = source, widthDp = 393f, heightDp = 852f, style = style)
        val particleA = GlassWaveParticle(index = 7, style = style)
        val particleB = GlassWaveParticle(index = 7, style = style)
        assertEquals(particleA.opacity(front), particleB.opacity(front))
        assertEquals(particleA.positionDp(front, source), particleB.positionDp(front, source))
    }
}

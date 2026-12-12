package dev.dimension.flare.ui.component

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class GlassDistortionWaveMathTest {
    @Test
    fun verticalAndVerticalDownPresetsMatchLibrariesDevShowcaseTimingAndColors() {
        val style = GlassDistortionWaveStyle.Vertical
        assertEquals(GlassDistortionWaveType.Vertical, style.type)
        assertEquals(0.45, style.anticipation, 1e-6)
        assertEquals(2.28, style.travel, 1e-6)
        assertEquals(0.22, style.linger, 1e-6)
        assertEquals(2.55, style.rimFade, 1e-6)
        assertEquals(0.48, style.hairlineLinger, 1e-6)
        assertEquals(2.50, style.hairlineFade, 1e-6)
        assertEquals(3.65, style.durationSeconds, 1e-6)
        assertEquals(3650, style.durationMillis)
        assertEquals(68, style.particleCount)
        assertEquals(GlassDistortionWavePalette.Colorful, style.palette)
        assertEquals(27, style.palette.packedOklab7().size)

        val topDown = GlassDistortionWaveStyle.VerticalDown
        assertEquals(GlassDistortionWaveType.VerticalDown, topDown.type)
        assertEquals(0.24, topDown.anticipation, 1e-6)
        assertEquals(2.36, topDown.travel, 1e-6)
        assertEquals(0.92, topDown.linger, 1e-6)
        assertEquals(2.45, topDown.rimFade, 1e-6)
        assertEquals(48.0, topDown.swell, 1e-6)
        assertEquals(26.0, topDown.blur, 1e-6)
        assertEquals(105.0, topDown.blurAhead, 1e-6)
        assertEquals(340.0, topDown.blurBehind, 1e-6)
        assertEquals(22.0, topDown.rimWidth, 1e-6)
        assertEquals(1.55, topDown.rimUnevenness, 1e-6)
        assertEquals(420.0, topDown.rimSoftness, 1e-6)
        assertEquals(4.17, topDown.durationSeconds, 1e-6)
        assertEquals(4170, topDown.durationMillis)
        assertEquals(72, topDown.particleCount)
        assertEquals(GlassDistortionWavePalette.Colorful, topDown.palette)
    }

    @Test
    fun verticalDownSpreadsTopToBottomFromLoadingIconCenterWithWideParticlesAndFourSidedRim() {
        val style = GlassDistortionWaveStyle.VerticalDown
        val loadingIconSource = GlassDistortionWaveRect(x = 196.5f - 22f, y = 116f - 22f, width = 44f, height = 44f)

        val anticipation =
            GlassWaveFront.compute(
                progress = 0.03,
                source = loadingIconSource,
                widthDp = 393f,
                heightDp = 852f,
                style = style,
            )
        assertFalse(anticipation.launched)
        assertTrue(anticipation.downward)
        assertEquals(loadingIconSource.midX.toDouble(), anticipation.originX, 1e-4)
        assertEquals(loadingIconSource.midY.toDouble(), anticipation.originY, 1e-4)

        val downwardDome =
            GlassWaveFront.compute(
                progress = 0.22,
                source = loadingIconSource,
                widthDp = 393f,
                heightDp = 852f,
                style = style,
            )
        assertTrue(downwardDome.launched)
        assertEquals(loadingIconSource.midX.toDouble(), downwardDome.originX, 1e-4)
        assertEquals(loadingIconSource.midY.toDouble(), downwardDome.originY, 1e-4)
        assertTrue(downwardDome.squash in 1.08..1.28)
        assertTrue(downwardDome.swell > 35.0)
        assertTrue(downwardDome.energy > 0.75)
        assertEquals(0.0, downwardDome.spine, 1e-4)

        var maxHorizontalOffset = 0f
        var downwardParticleCount = 0
        for (idx in 0 until style.particleCount) {
            val particle = GlassWaveParticle(idx, style)
            val pos = particle.positionDp(downwardDome, loadingIconSource)
            if (pos.y > loadingIconSource.midY) downwardParticleCount++
            maxHorizontalOffset = maxOf(maxHorizontalOffset, abs(pos.x - loadingIconSource.midX))
        }
        assertEquals(style.particleCount, downwardParticleCount)
        assertTrue(maxHorizontalOffset > 120f)

        val residueFront =
            GlassWaveFront.compute(
                progress = 0.56,
                source = loadingIconSource,
                widthDp = 393f,
                heightDp = 852f,
                style = style,
            )
        assertEquals(0.0, residueFront.energy, 1e-6)
        assertEquals(0.0, residueFront.glow, 1e-6)
        assertTrue(residueFront.rim > 0.85)
    }

    @Test
    fun lightSurfaceAdaptationAndDarkDefaultBehaveAsExpected() {
        assertFalse(GlassDistortionWaveAppearance.Dark.isLight(surfaceIsLight = true))
        assertTrue(GlassDistortionWaveAppearance.Automatic.isLight(surfaceIsLight = true))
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
    fun rimLumpsAndParticlesAreDeterministic() {
        val style = GlassDistortionWaveStyle.VerticalDown
        val lumpsA = GlassWaveRim.lumps(time = 1.2, widthDp = 393.0, heightDp = 852.0, cornerRadius = 44.0, pulse = 0.65)
        val lumpsB = GlassWaveRim.lumps(time = 1.2, widthDp = 393.0, heightDp = 852.0, cornerRadius = 44.0, pulse = 0.65)
        assertEquals(21, lumpsA.size)
        for (i in lumpsA.indices) {
            assertTrue(abs(lumpsA[i] - lumpsB[i]) < 1e-5f)
        }

        val source = defaultDistortionWaveSource(style.type, widthDp = 393f, heightDp = 852f)
        val front = GlassWaveFront.compute(progress = 0.24, source = source, widthDp = 393f, heightDp = 852f, style = style)
        val particleA = GlassWaveParticle(index = 7, style = style)
        val particleB = GlassWaveParticle(index = 7, style = style)
        assertEquals(particleA.opacity(front), particleB.opacity(front))
        assertEquals(particleA.positionDp(front, source), particleB.positionDp(front, source))
    }

    @Test
    fun centerShowcaseAndHorizontalHaveOrganicDispersionAndPostWaveRimResidue() {
        val center = GlassDistortionWaveStyle.CenterShowcase
        assertEquals(GlassDistortionWaveType.Center, center.type)
        assertEquals(GlassDistortionWavePalette.Colorful, center.palette)
        assertFalse(center.holdSource)
        assertTrue(center.aberration > 0.75)
        assertTrue(center.swell >= 30.0)
        assertTrue(center.rimUnevenness > 1.2)
        assertTrue(center.durationSeconds > 3.5)

        val centerSource = defaultDistortionWaveSource(center.type, widthDp = 393f, heightDp = 852f)
        val midCenter = GlassWaveFront.compute(0.20, centerSource, 393f, 852f, center)
        assertTrue(midCenter.launched)
        assertEquals(0.0, midCenter.hold, 1e-6)
        assertTrue(midCenter.energy > 0.6)
        assertTrue(midCenter.glow > 0.6)

        val residueCenter = GlassWaveFront.compute(0.58, centerSource, 393f, 852f, center)
        assertEquals(0.0, residueCenter.energy, 1e-6)
        assertEquals(0.0, residueCenter.glow, 1e-6)
        assertTrue(residueCenter.rim > 0.85)

        val horizontal = GlassDistortionWaveStyle.Horizontal
        assertEquals(GlassDistortionWaveType.Horizontal, horizontal.type)
        assertTrue(horizontal.aberration > 0.75)
        assertTrue(horizontal.swell >= 28.0)
        assertTrue(horizontal.durationSeconds > 3.5)
        val horizSource = defaultDistortionWaveSource(horizontal.type, widthDp = 393f, heightDp = 852f)
        val residueHoriz = GlassWaveFront.compute(0.58, horizSource, 393f, 852f, horizontal)
        assertEquals(0.0, residueHoriz.energy, 1e-6)
        assertTrue(residueHoriz.rim > 0.85)

        assertEquals(1.0f, computeDistortionWaveVirtualScale(393f, 852f), 0.001f)
        assertEquals(0.6f, computeDistortionWaveVirtualScale(320f, 100f), 0.001f)
    }
}

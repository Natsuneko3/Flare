package dev.dimension.flare.ui.component

import androidx.compose.ui.geometry.Rect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VerticalWaveModelTest {
    // Reference values from distortion-waves/src/model.ts, defaultStyle("vertical"),
    // 394 x 831 viewport, source {x:171, y:699, w:52, h:52}, corner radius 22.
    private fun model() = VerticalWaveModel(394f, 831f, 197f, 725f, 52f, 52f, 22f)

    @Test
    fun gatherContractsOntoTheRingBeforeLaunch() {
        val wave = model()
        assertEquals(82f, wave.frame(0f).radius, 0.001f)
        assertEquals(54f, wave.frame(0.25f).radius, 0.001f)
        val launch = wave.frame(0.5f)
        assertEquals(26f, launch.radius, 0.001f)
        assertEquals(24f, launch.gravity, 0.001f)
        assertEquals(0f, launch.energy, 0.001f)
        assertEquals(0.165f, launch.glow, 0.001f)
    }

    @Test
    fun matchesVerticalFrontAndEdgeWipe() {
        val wave = model()
        val front = wave.frame(0.625f)
        assertEquals(252.0237f, front.radius, 0.001f)
        assertEquals(1.18124f, front.squash, 0.0001f)
        assertEquals(0.234346f, front.moved, 0.0001f)
        assertEquals(19.30019f, front.swell, 0.001f)
        assertEquals(9.56067f, front.gravity, 0.001f)
        assertEquals(0.899284f, front.glow, 0.0001f)
        assertEquals(0.469158f, front.rim, 0.0001f)
        val fade = wave.frame(1.5f)
        assertEquals(335.40666f, fade.clearRadius, 0.001f)
        assertEquals(-29.88169f, fade.hairClearRadius, 0.001f)
        val lumps = FloatArray(21)
        wave.fillLumps(0.625f, lumps)
        assertEquals(102.07384f, lumps[0], 0.001f)
        assertEquals(113.87875f, lumps[1], 0.001f)
        assertEquals(1.61929f, lumps[2], 0.001f)
        assertTrue(lumps.all { it.isFinite() })
    }

    @Test
    fun flippedParticlesGatherThenFlyDownFromTheRing() {
        val wave = model()

        fun checkFirst(
            time: Float,
            expectedX: Float,
            expectedY: Float,
            expectedAlpha: Float,
            visibleCount: Int,
        ) {
            var count = 0
            wave.forEachParticle(wave.frame(time)) { x, y, diameter, alpha ->
                if (count++ == 0) {
                    assertEquals(expectedX, x, 0.001f)
                    assertEquals(expectedY, wave.height - y, 0.001f)
                    assertEquals(1.234758f, diameter, 0.0001f)
                    assertEquals(expectedAlpha, alpha, 0.0001f)
                }
            }
            assertEquals(visibleCount, count)
        }
        // The web renderer skips particles with alpha <= 0.002.
        checkFirst(0.25f, 192.20662f, 209.75449f, 0.109186f, visibleCount = 62)
        checkFirst(0.625f, 206.11749f, 347.81405f, 0.513003f, visibleCount = 64)
    }

    @Test
    fun cardScaleKeepsTheMirroredOriginAndWideShoulders() {
        val bounds = Rect(8f, 16f, 388f, 463f)
        val source = Rect(174f, 37f, 222f, 85f)
        val wave = VerticalWaveModel.fromWindow(bounds, source, 1f, 38f)
        assertEquals(0.7122451f, wave.scale, 0.00001f)
        assertEquals(190f, wave.centerX * wave.scale, 0.001f)
        assertEquals(45f, (wave.height - wave.centerY) * wave.scale, 0.001f)
        assertEquals(338f, wave.sourceWidth * wave.scale, 0.001f)
        assertEquals(56.48f, wave.frame(0.66f).spine, 0.01f)
        assertEquals(0f, wave.frame(0.8f).spine, 0.001f)
    }

    @Test
    fun settlesAfterTheEdgeAndParticlesHaveCleared() {
        assertEquals(3620, VerticalWaveModel.DURATION_MS)
        val wave = model()
        val end = wave.frame(3.62f)
        assertEquals(0f, end.gravity + end.glow + end.energy + end.rim, 0.0001f)
        wave.forEachParticle(end) { _, _, _, _ -> error("Lingering particle") }
    }
}

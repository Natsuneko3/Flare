package dev.dimension.flare.ui.component

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntSize
import kotlin.math.sqrt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class GlassPullAndCohesionTest {
    @Test
    fun rubberBandIsBoundedSymmetricAndKeepsCircularLensAxes() {
        assertEquals(0f, rubberBand(0f, 10f))
        assertEquals(rubberBand(123f, 10f), -rubberBand(-123f, 10f))
        assertTrue(rubberBand(100_000f, 10f) < 10f)
        val x = pullStretch(25f, 300f, 40f, 0.20f)
        val y = pullStretch(5f, 15f, 40f, 0.20f)
        val sx = x / sqrt(y)
        val sy = y / sqrt(x)
        assertEquals(1.20f, x)
        assertEquals(sqrt(x * y), sx * sy, 0.0001f)
        assertTrue(sx > sy)
    }

    @Test
    fun bridgeFallsOffBetweenThreeAndSixDp() {
        assertEquals(6f, cohesionSoftness(2.9f, 40f))
        assertEquals(3f, cohesionSoftness(4.5f, 40f))
        assertEquals(0f, cohesionSoftness(6f, 40f))
        assertEquals(2.4f, cohesionSoftness(0f, 2f))
    }

    @Test
    fun dropletFusesAndSplitsOnItsOwnSpringCurves() {
        val motion = GlassMotion(initiallyMerged = false)
        motion.press(Offset(40f, 20f), IntSize(120, 40), density = 1f)
        repeat(24) { motion.step(1f / 120f, reduced = false, pull = true, merged = true) }
        assertTrue(motion.frame.drop in 0.5f..0.99f)
        assertTrue(dropletBridge(40f, motion.frame.drop) > 0f)
        motion.release()
        repeat(240) { motion.step(1f / 120f, reduced = false, pull = true, merged = true) }
        assertEquals(1f, motion.frame.drop)
        assertEquals(0f, dropletBridge(40f, motion.frame.drop))
        repeat(24) { motion.step(1f / 120f, reduced = false, pull = true, merged = false) }
        assertTrue(motion.frame.drop > 0.5f)
        repeat(480) { motion.step(1f / 120f, reduced = false, pull = true, merged = false) }
        assertFalse(motion.step(1f / 120f, reduced = false, pull = true, merged = false))
        assertEquals(0f, motion.frame.drop)
    }

    @Test
    fun reducedMotionDisablesPullAndKeepsPressLightAtTouchPoint() {
        val motion = GlassMotion(initiallyMerged = false)
        val anchor = Offset(20f, 20f)
        motion.press(anchor, IntSize(40, 40), 1f)
        motion.move(Offset(60f, 30f))
        assertFalse(motion.step(0f, reduced = true, pull = true, merged = true))
        assertEquals(anchor, motion.frame.anchor)
        assertEquals(Offset.Zero, motion.frame.pull)
        assertEquals(1f, motion.frame.drop)
        assertEquals(1f, motion.frame.light)
        motion.release()
        assertFalse(motion.step(1f, reduced = true, pull = true, merged = false))
        assertEquals(0f, motion.frame.light)
    }

    @Test
    fun textEntranceUsesTenMillisBetweenGraphemes() {
        assertEquals(280, glassLabelEntranceMillis(4, GlassTempo.Quick))
        assertEquals(430, glassLabelEntranceMillis(4, GlassTempo.Default))
    }
}

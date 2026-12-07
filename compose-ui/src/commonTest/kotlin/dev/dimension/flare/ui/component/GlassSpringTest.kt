package dev.dimension.flare.ui.component

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class GlassSpringTest {
    @Test
    fun closedFormMatchesAcrossFrameRates() {
        for (spec in listOf(GlassSprings.press, GlassSprings.pullFollow(64f), GlassSprings.dropletOut)) {
            val direct = GlassSpring(-2f, 3f)
            val stepped = GlassSpring(-2f, 3f)
            stepSpring(direct, 1f, spec, 0.2f)
            repeat(24) { stepSpring(stepped, 1f, spec, 1f / 120f) }
            assertEquals(direct.x, stepped.x, 0.0001f)
            assertEquals(direct.v, stepped.v, 0.0001f)
        }
    }

    @Test
    fun sleepsOnlyWhenDisplacementAndVelocityBothConverge() {
        val spring = GlassSpring(1f, 0.1f)
        assertTrue(stepSpring(spring, 1f, GlassSprings.press, 0f))
        repeat(240) { stepSpring(spring, 1f, GlassSprings.press, 1f / 120f) }
        assertFalse(stepSpring(spring, 1f, GlassSprings.press, 0f))
        assertEquals(1f, spring.x)
        assertEquals(0f, spring.v)

        val large = GlassSpring(999.6f, 4f)
        assertFalse(stepSpring(large, 1_000f, GlassSprings.press, 0f))
        assertEquals(1_000f, large.x)
    }

    @Test
    fun hoverAxesOscillateAtDifferentRates() {
        val x = GlassSpring()
        val y = GlassSpring()
        stepSpring(x, 1f, GlassSprings.hoverX, 0.18f)
        stepSpring(y, 1f, GlassSprings.hoverY, 0.18f)
        assertTrue(abs(x.x - y.x) > 0.1f)
    }
}

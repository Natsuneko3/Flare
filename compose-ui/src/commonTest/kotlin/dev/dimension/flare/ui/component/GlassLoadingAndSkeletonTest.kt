package dev.dimension.flare.ui.component

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class GlassLoadingAndSkeletonTest {
    @Test
    fun determinateArcHidesAtZeroOrNegativeAndClampsUpperBound() {
        val zero = resolvePrismRingDeterminateArc(0f)
        assertFalse(zero.visible)
        assertEquals(0f, zero.sweepDegrees)
        assertEquals(-90f, zero.rotationDegrees)

        val negative = resolvePrismRingDeterminateArc(-0.3f)
        assertFalse(negative.visible)
        assertEquals(0f, negative.sweepDegrees)

        val overflow = resolvePrismRingDeterminateArc(1.8f)
        assertTrue(overflow.visible)
        assertEquals(PRISM_RING_DETERMINATE_MAX_SWEEP_DEGREES, overflow.sweepDegrees)
        assertEquals(0f, overflow.rotationDegrees)
    }

    @Test
    fun determinateArcAppliesMinimumSweepAndScalesMonotonically() {
        val tiny = resolvePrismRingDeterminateArc(0.01f)
        assertTrue(tiny.visible)
        assertEquals(PRISM_RING_DETERMINATE_MIN_SWEEP_DEGREES, tiny.sweepDegrees)

        val half = resolvePrismRingDeterminateArc(0.5f)
        assertTrue(half.visible)
        assertEquals(160f, half.sweepDegrees, 0.001f)
        assertEquals(-45f, half.rotationDegrees, 0.001f)

        val threeQuarters = resolvePrismRingDeterminateArc(0.75f)
        assertTrue(threeQuarters.sweepDegrees > half.sweepDegrees)
        assertTrue(threeQuarters.rotationDegrees > half.rotationDegrees)
    }

    @Test
    fun indeterminateArcRespectsReducedMotionAndSweepBounds() {
        val normal =
            resolvePrismRingIndeterminateArc(
                animatedRotation = 180f,
                animatedSweep = 120f,
                reducesMotion = false,
            )
        assertTrue(normal.visible)
        assertEquals(90f, normal.rotationDegrees, 0.001f)
        assertEquals(120f, normal.sweepDegrees, 0.001f)

        val clampedLow =
            resolvePrismRingIndeterminateArc(
                animatedRotation = 45f,
                animatedSweep = 10f,
                reducesMotion = false,
            )
        assertEquals(PRISM_RING_MIN_SWEEP_DEGREES, clampedLow.sweepDegrees)

        val clampedHigh =
            resolvePrismRingIndeterminateArc(
                animatedRotation = 45f,
                animatedSweep = 340f,
                reducesMotion = false,
            )
        assertEquals(PRISM_RING_MAX_SWEEP_DEGREES, clampedHigh.sweepDegrees)

        val reduced =
            resolvePrismRingIndeterminateArc(
                animatedRotation = 270f,
                animatedSweep = 220f,
                reducesMotion = true,
            )
        assertTrue(reduced.visible)
        assertEquals(-90f, reduced.rotationDegrees)
        assertEquals(PRISM_RING_REDUCED_MOTION_SWEEP_DEGREES, reduced.sweepDegrees)
    }

    @Test
    fun shimmerPhaseFreezesUnderReducedMotionAndBandAdvancesAcrossBounds() {
        assertEquals(GLASS_SHIMMER_REDUCED_MOTION_PHASE, resolveGlassShimmerPhase(0.12f, reducesMotion = true))
        assertEquals(0.12f, resolveGlassShimmerPhase(0.12f, reducesMotion = false))

        assertNull(computeGlassShimmerBand(width = 0f, height = 24f, phase = 0.5f))
        assertNull(computeGlassShimmerBand(width = 100f, height = -4f, phase = 0.5f))

        val startBand = assertNotNull(computeGlassShimmerBand(width = 100f, height = 20f, phase = 0f))
        val endBand = assertNotNull(computeGlassShimmerBand(width = 100f, height = 20f, phase = 1f))
        assertEquals(120f, startBand.endX - startBand.startX, 0.001f)
        assertTrue(endBand.startX > startBand.startX)
        assertTrue(endBand.startY > startBand.startY)
    }
}

package dev.dimension.flare.ui.component.status

import kotlin.test.Test
import kotlin.test.assertEquals

class FeedMediaAspectRatioTest {
    @Test
    fun clampsUltraWideAndUltraTallRatiosWithinSafeCardBounds() {
        assertEquals(2.0f, resolveFeedMediaAspectRatio(3.2f), 0.0001f)
        assertEquals(0.75f, resolveFeedMediaAspectRatio(0.4f), 0.0001f)
        assertEquals(1.5f, resolveFeedMediaAspectRatio(1.5f), 0.0001f)
    }

    @Test
    fun fallsBackToSquareForInvalidRatios() {
        assertEquals(1f, resolveFeedMediaAspectRatio(0f), 0.0001f)
        assertEquals(1f, resolveFeedMediaAspectRatio(-1.2f), 0.0001f)
        assertEquals(1f, resolveFeedMediaAspectRatio(Float.NaN), 0.0001f)
        assertEquals(1f, resolveFeedMediaAspectRatio(Float.POSITIVE_INFINITY), 0.0001f)
    }
}

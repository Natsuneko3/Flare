package dev.dimension.flare.ui.component

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RefreshContainerOffsetTest {
    @Test
    fun hiddenStateRetractsIndicatorAboveTopBar() {
        val indicatorHeight = 52f
        assertEquals(
            -indicatorHeight,
            calculatePullToRefreshTranslationY(
                distanceFraction = 0f,
                isRefreshing = false,
                restingOffsetPx = 14f,
                maxOverpullOffsetPx = 14f,
                indicatorHeightPx = indicatorHeight,
            ),
            0.001f,
        )
        assertEquals(
            -indicatorHeight,
            calculatePullToRefreshTranslationY(
                distanceFraction = PULL_TO_REFRESH_VISIBILITY_THRESHOLD,
                isRefreshing = false,
                restingOffsetPx = 14f,
                maxOverpullOffsetPx = 14f,
                indicatorHeightPx = indicatorHeight,
            ),
            0.001f,
        )
    }

    @Test
    fun refreshingStateRestsCompactlyBelowTopBar() {
        val restingOffset = 14f
        assertEquals(
            restingOffset,
            calculatePullToRefreshTranslationY(
                distanceFraction = 0f,
                isRefreshing = true,
                restingOffsetPx = restingOffset,
                maxOverpullOffsetPx = 14f,
                indicatorHeightPx = 52f,
            ),
            0.001f,
        )
        assertEquals(
            restingOffset,
            calculatePullToRefreshTranslationY(
                distanceFraction = 1f,
                isRefreshing = false,
                restingOffsetPx = restingOffset,
                maxOverpullOffsetPx = 14f,
                indicatorHeightPx = 52f,
            ),
            0.001f,
        )
        assertTrue(PullToRefreshRestingOffset.value in 12f..18f)
    }

    @Test
    fun pullProgressInterpolatesSmoothlyToRestingOffset() {
        val indicatorHeight = 52f
        val restingOffset = 14f
        val quarter =
            calculatePullToRefreshTranslationY(
                distanceFraction = 0.25f,
                isRefreshing = false,
                restingOffsetPx = restingOffset,
                maxOverpullOffsetPx = 14f,
                indicatorHeightPx = indicatorHeight,
            )
        val half =
            calculatePullToRefreshTranslationY(
                distanceFraction = 0.5f,
                isRefreshing = false,
                restingOffsetPx = restingOffset,
                maxOverpullOffsetPx = 14f,
                indicatorHeightPx = indicatorHeight,
            )
        val full =
            calculatePullToRefreshTranslationY(
                distanceFraction = 1f,
                isRefreshing = false,
                restingOffsetPx = restingOffset,
                maxOverpullOffsetPx = 14f,
                indicatorHeightPx = indicatorHeight,
            )

        assertTrue(quarter > -indicatorHeight)
        assertTrue(half > quarter)
        assertTrue(full > half)
        assertEquals(-indicatorHeight + 0.5f * (indicatorHeight + restingOffset), half, 0.001f)
    }

    @Test
    fun overpullAppliesElasticDampingWithoutDroppingIntoContent() {
        val restingOffset = 14f
        val maxOverpull = 14f
        val mildOverpull =
            calculatePullToRefreshTranslationY(
                distanceFraction = 1.35f,
                isRefreshing = false,
                restingOffsetPx = restingOffset,
                maxOverpullOffsetPx = maxOverpull,
                indicatorHeightPx = 52f,
            )
        val heavyOverpull =
            calculatePullToRefreshTranslationY(
                distanceFraction = 3.0f,
                isRefreshing = false,
                restingOffsetPx = restingOffset,
                maxOverpullOffsetPx = maxOverpull,
                indicatorHeightPx = 52f,
            )

        assertTrue(mildOverpull > restingOffset)
        assertTrue(heavyOverpull > mildOverpull)
        assertTrue(heavyOverpull < restingOffset + maxOverpull)
    }
}

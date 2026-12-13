package dev.dimension.flare.ui.screen.home

import androidx.compose.ui.unit.Constraints
import dev.dimension.flare.ui.component.calculateFloatingBottomBarItemMaxWidths
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeRefreshRegistryTest {
    @Test
    fun refresh_invokesActiveTargetAndBlocksDuplicateTriggerWhileRefreshing() {
        val registry = HomeRefreshRegistry()
        assertFalse(registry.hasTarget)
        assertFalse(registry.isRefreshing)

        var triggerCount = 0
        lateinit var target: HomeRefreshTarget
        target =
            HomeRefreshTarget(
                onRefresh = {
                    triggerCount += 1
                    target.isRefreshing = true
                },
            )
        registry.register(target)
        assertTrue(registry.hasTarget)
        assertFalse(registry.isRefreshing)

        registry.refresh()
        assertEquals(1, triggerCount)
        assertTrue(registry.isRefreshing)

        registry.refresh()
        assertEquals(1, triggerCount)

        target.isRefreshing = false
        assertFalse(registry.isRefreshing)

        registry.refresh()
        assertEquals(2, triggerCount)

        registry.unregister(target)
        assertFalse(registry.hasTarget)
    }

    @Test
    fun refresh_supportsSwitchingActiveTimelineTarget() {
        val registry = HomeRefreshRegistry()
        var firstCalls = 0
        var secondCalls = 0
        val first = HomeRefreshTarget(onRefresh = { firstCalls += 1 })
        val second = HomeRefreshTarget(onRefresh = { secondCalls += 1 })

        registry.register(first)
        registry.refresh()
        assertEquals(1, firstCalls)
        assertEquals(0, secondCalls)

        registry.unregister(first)
        registry.register(second)
        registry.refresh()
        assertEquals(1, firstCalls)
        assertEquals(1, secondCalls)
    }

    @Test
    fun floatingBottomBarWidths_returnsNullWhenNaturalItemsFit() {
        val capped =
            calculateFloatingBottomBarItemMaxWidths(
                intrinsicWidths = listOf(64, 64, 64, 64),
                availableWidth = 292,
                spacingPx = 4,
            )
        assertNull(capped)
        assertNull(
            calculateFloatingBottomBarItemMaxWidths(
                intrinsicWidths = listOf(64, 64, 64, 64),
                availableWidth = Constraints.Infinity,
                spacingPx = 4,
            ),
        )
    }

    @Test
    fun floatingBottomBarWidths_capsItemsWithoutOverflowOnNarrowWidth() {
        val capped =
            calculateFloatingBottomBarItemMaxWidths(
                intrinsicWidths = listOf(64, 120, 64, 64),
                availableWidth = 260,
                spacingPx = 4,
            )
        assertEquals(listOf(62, 62, 62, 62), capped)
        val total = requireNotNull(capped).sum() + 4 * 3
        assertEquals(260, total)
    }

    @Test
    fun floatingBottomBarWidths_preservesCompactItemsAndHandlesTinyBudget() {
        val capped =
            calculateFloatingBottomBarItemMaxWidths(
                intrinsicWidths = listOf(48, 120, 52, 50),
                availableWidth = 248,
                spacingPx = 4,
            )
        assertEquals(listOf(48, 86, 52, 50), capped)
        assertEquals(248, requireNotNull(capped).sum() + 4 * 3)

        val tiny =
            calculateFloatingBottomBarItemMaxWidths(
                intrinsicWidths = listOf(56, 76, 56, 56),
                availableWidth = 8,
                spacingPx = 4,
            )
        assertEquals(listOf(0, 0, 0, 0), tiny)
    }
}

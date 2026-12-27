package dev.dimension.flare.ui.component

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.IntSize
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class DockSampleTest {
    @Test
    fun switchesResolutionOnlyAtThePortableBlurThresholds() {
        val bounds = Size(1080f, 144f)
        assertEquals(1f, DockSample(bounds, 7.99f).step)
        assertEquals(2f, DockSample(bounds, 8f).step)
        assertEquals(2f, DockSample(bounds, 23.99f).step)
        assertEquals(3f, DockSample(bounds, 24f).step)
        assertEquals(IntSize(414, 102), DockSample(bounds, 54f).size)
    }

    @Test
    fun preservesBlurAndFullyCoversOddAndMinimizedDockSizes() {
        for (width in listOf(1f, 47f, 177.5f, 627f, 1871f)) {
            for (radius in listOf(7f, 9f, 22.5f, 27f, 36f)) {
                val grid = DockSample(Size(width, 155f), radius)
                assertEquals(radius, grid.blur * grid.step, 0.001f)
                assertTrue(grid.pad * grid.step >= 1.5f * radius)
                val extraWidth = (grid.size.width - 2 * grid.pad) * grid.step - width
                val extraHeight = (grid.size.height - 2 * grid.pad) * grid.step - 155f
                assertTrue(extraWidth >= 0f && extraWidth < grid.step)
                assertTrue(extraHeight >= 0f && extraHeight < grid.step)
            }
        }
    }
}

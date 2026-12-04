package dev.dimension.flare.ui.component

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class GlassContrastTest {
    @Test
    fun translucentTintPreservesTextContrastOverLightAndDarkImages() {
        listOf(Color.White to Color(0xFF252A34), Color.Black to Color(0xFFE6EDF8)).forEach { (foreground, tint) ->
            val opacity = glassBackdropOpacity(foreground, listOf(tint))
            assertTrue(opacity < 1f)
            listOf(Color.Black, Color.White).forEach { backdrop ->
                val face = tint.copy(alpha = opacity).compositeOver(backdrop)
                assertTrue(glassContrast(foreground, face) >= 4.5f)
            }
        }
    }

    @Test
    fun aPressHighlightWithMarginalContrastKeepsTheEntireInteractionOpaque() {
        val restingTint = Color(0xFF444444)
        val pressedTint = Color(0xFF737373)
        assertTrue(glassContrast(Color.White, pressedTint) >= 4.5f)
        assertTrue(glassBackdropOpacity(Color.White, listOf(restingTint)) < 1f)
        assertEquals(1f, glassBackdropOpacity(Color.White, listOf(restingTint, pressedTint)))
    }
}

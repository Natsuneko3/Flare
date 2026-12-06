package dev.dimension.flare.ui.component

import androidx.compose.ui.graphics.Color
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class GlassContrastTest {
    @Test
    fun reduceMotionNeverForcesOpaqueGlassFallback() {
        assertFalse(
            resolveGlassOpaqueFallback(
                systemOpaque = false,
                reduceTransparency = false,
                increaseContrast = false,
            ),
        )
        assertTrue(
            resolveGlassOpaqueFallback(
                systemOpaque = true,
                reduceTransparency = false,
                increaseContrast = false,
            ),
        )
        assertTrue(
            resolveGlassOpaqueFallback(
                systemOpaque = false,
                reduceTransparency = true,
                increaseContrast = false,
            ),
        )
        assertTrue(
            resolveGlassOpaqueFallback(
                systemOpaque = false,
                reduceTransparency = false,
                increaseContrast = true,
            ),
        )
    }

    @Test
    fun clearGlassTintEliminatesOpaquePaintAndCapsDestructiveTint() {
        assertEquals(0f, CLEAR_GLASS_WHITE_POINT)
        val lightClear = resolveClearGlassTint(tint = Color(0xFF252A34), dark = false)
        val darkClear = resolveClearGlassTint(tint = Color(0xFFE6EDF8), dark = true)
        // Compose sRGB Color quantizes alpha to 8-bit (1/255 ≈ 0.0039f).
        assertEquals(CLEAR_GLASS_DEFAULT_TINT_ALPHA, lightClear.alpha, 0.005f)
        assertTrue(darkClear.alpha in CLEAR_GLASS_MIN_TINT_ALPHA..0.06f)

        val destructive = resolveClearGlassTint(tint = Color.Red.copy(alpha = 0.08f), dark = false)
        assertEquals(CLEAR_GLASS_DESTRUCTIVE_TINT_ALPHA, destructive.alpha, 0.005f)

        val clamped = resolveClearGlassTint(tint = Color.Blue.copy(alpha = 0.84f), dark = false)
        assertTrue(clamped.alpha <= CLEAR_GLASS_DESTRUCTIVE_TINT_ALPHA + 0.005f)
    }

    @Test
    fun liquidPressPhysicsExpandsOutwardAndTextShadowAdaptsToLuminance() {
        assertEquals(1.045f, GLASS_PRESS_SCALE, 0.0001f)
        assertEquals(0.56f, GLASS_PRESS_DAMPING_RATIO, 0.0001f)
        assertEquals(460f, GLASS_PRESS_STIFFNESS, 0.0001f)

        val darkShadowForLightText = glassTextShadow(Color.White)
        assertEquals(4f, darkShadowForLightText.blurRadius, 0.0001f)
        assertEquals(0.30f, darkShadowForLightText.color.alpha, 0.005f)

        val lightHaloForDarkText = glassTextShadow(Color(0xFF1C1B1F))
        assertEquals(4f, lightHaloForDarkText.blurRadius, 0.0001f)
        assertTrue(lightHaloForDarkText.color.red > 0.9f)
    }

    @Test
    fun opaqueAccessibilityFallbackMaintainsAccessibleForegroundContrast() {
        listOf(Color(0xFF1C1B1F), Color(0xFFF6F7FB)).forEach { surface ->
            val resolved =
                resolveAccessibleForeground(
                    desired = Color(0xFF777777),
                    background = surface,
                )
            assertTrue(glassContrast(resolved, surface) >= TEXT_CONTRAST)
        }
    }
}

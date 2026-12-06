package dev.dimension.flare.ui.component

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.filters.SdkSuppress
import dev.chrisbanes.haze.ExperimentalHazeApi
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.glass.GlassAccessibilitySettings
import dev.chrisbanes.haze.glass.LocalGlassAccessibilitySettings
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import dev.dimension.flare.ui.component.platform.PlatformButton
import dev.dimension.flare.ui.component.platform.PlatformErrorButton
import dev.dimension.flare.ui.component.platform.PlatformFilledTonalButton
import dev.dimension.flare.ui.component.platform.PlatformOutlinedButton
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import kotlin.math.abs

class GlassControlsTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun platformVariantsPreserveClicksAndDisabledSemantics() {
        val clicks = mutableListOf<String>()
        composeRule.setContent {
            MaterialTheme {
                Column {
                    PlatformButton(onClick = { clicks += "Primary" }) { Text("Primary") }
                    PlatformButton(
                        onClick = { clicks += "BadgeIcon" },
                        icon = { Text("+") },
                        text = { Text("BadgeIcon") },
                    )
                    PlatformFilledTonalButton(onClick = { clicks += "Tonal" }) { Text("Tonal") }
                    PlatformOutlinedButton(onClick = { clicks += "Outlined" }) { Text("Outlined") }
                    PlatformErrorButton(onClick = { clicks += "Error" }) { Text("Error") }
                    GlassButtonGroup(modifier = Modifier.testTag("empty-group")) {}
                    GlassButtonGroup {
                        GlassIconButton(onClick = { clicks += "GroupAction" }) { Text("G") }
                    }
                    PlatformButton(onClick = { error("Disabled button clicked") }, enabled = false) {
                        Text("Disabled")
                    }
                    PlatformButton(
                        onClick = { error("Disabled icon button clicked") },
                        icon = { Text("*") },
                        text = { Text("DisabledBadgeIcon") },
                        enabled = false,
                    )
                }
            }
        }
        val actions = listOf("Primary", "BadgeIcon", "Tonal", "Outlined", "Error", "G")
        val expected = listOf("Primary", "BadgeIcon", "Tonal", "Outlined", "Error", "GroupAction")
        actions.forEach { composeRule.onNodeWithText(it).assertIsEnabled().performClick() }
        composeRule.onNodeWithText("Disabled").assertIsNotEnabled()
        composeRule.onNodeWithText("DisabledBadgeIcon").assertIsNotEnabled()
        val emptyBounds = composeRule.onNodeWithTag("empty-group").fetchSemanticsNode().boundsInRoot
        assertEquals(0f, emptyBounds.width, 0.01f)
        assertEquals(0f, emptyBounds.height, 0.01f)
        composeRule.runOnIdle { assertEquals(expected, clicks) }
    }

    @Test
    fun glassifyWithoutSourceUsesCrystalClearFallbackAndKeepsForegroundSharp() {
        composeRule.setContent {
            Box(
                modifier =
                    Modifier
                        .size(80.dp)
                        .background(Color.Red)
                        .testTag("glass"),
                contentAlignment = Alignment.Center,
            ) {
                Glassify(
                    hazeState = null,
                    modifier = Modifier.matchParentSize(),
                    shape = CircleShape,
                    color = Color.Blue.copy(alpha = 0.04f),
                    contentColor = Color.White,
                ) {
                    Box(Modifier.size(8.dp).background(Color.White))
                }
            }
        }
        val pixels = composeRule.onNodeWithTag("glass").captureToImage().toPixelMap()
        val center = pixels[pixels.width / 2, pixels.height / 2]
        val face = pixels[pixels.width / 4, pixels.height / 2]
        assertEquals(Color.White, center)
        assertTrue("Crystal fallback must stay ultra-clear rather than opaque: $face", face.red > 0.75f)
    }

    @Test
    fun provideGlassAccessibilityKeepsGlassTranslucentByDefault() {
        composeRule.setContent {
            MaterialTheme {
                ProvideGlassAccessibility {
                    Box(
                        modifier =
                            Modifier
                                .size(80.dp)
                                .background(Color.Red)
                                .testTag("a11y-glass"),
                        contentAlignment = Alignment.Center,
                    ) {
                        Glassify(
                            hazeState = null,
                            modifier = Modifier.matchParentSize(),
                            shape = CircleShape,
                        ) {}
                    }
                }
            }
        }
        val pixels = composeRule.onNodeWithTag("a11y-glass").captureToImage().toPixelMap()
        val face = pixels[pixels.width / 2, pixels.height / 2]
        assertTrue("Default glass accessibility must remain translucent: $face", face.red > 0.75f)
    }

    @SdkSuppress(minSdkVersion = 33)
    @OptIn(ExperimentalHazeApi::class)
    @Test
    fun glassifySamplesAnIndependentBackdropUntilTransparencyIsReduced() {
        val reduceTransparency = mutableStateOf(false)
        composeRule.setContent {
            MaterialTheme {
                val hazeState = rememberHazeState()
                Box(Modifier.size(200.dp, 80.dp).testTag("optical-glass"), contentAlignment = Alignment.Center) {
                    Canvas(Modifier.matchParentSize().hazeSource(hazeState)) {
                        val halfWidth = size.width / 2
                        drawRect(Color.Red, size = Size(halfWidth, size.height))
                        drawRect(Color.Blue, topLeft = Offset(halfWidth, 0f), size = Size(halfWidth, size.height))
                    }
                    CompositionLocalProvider(
                        LocalGlassAccessibilitySettings provides GlassAccessibilitySettings(reduceTransparency = reduceTransparency.value),
                    ) {
                        Glassify(
                            hazeState = hazeState,
                            modifier = Modifier.matchParentSize(),
                            color = Color.White.copy(alpha = 0.04f),
                            contentColor = Color.Black,
                        ) {}
                    }
                }
            }
        }
        composeRule.waitUntil(timeoutMillis = 5_000) {
            val pixels = composeRule.onNodeWithTag("optical-glass").captureToImage().toPixelMap()
            val left = pixels[pixels.width / 4, pixels.height / 2]
            val right = pixels[pixels.width * 3 / 4, pixels.height / 2]
            left.red > right.red + 0.25f && right.blue > left.blue + 0.25f
        }
        composeRule.runOnIdle { reduceTransparency.value = true }
        val pixels = composeRule.onNodeWithTag("optical-glass").captureToImage().toPixelMap()
        val left = pixels[pixels.width / 4, pixels.height / 2]
        val right = pixels[pixels.width * 3 / 4, pixels.height / 2]
        assertTrue(
            "Reduced transparency fallback (~0.90f) must suppress backdrop bleed: left=$left, right=$right",
            abs(left.red - right.red) <= 0.12f && abs(left.blue - right.blue) <= 0.12f,
        )
    }

    @Test
    fun scaffoldSharesItsSourceOnlyWithFloatingSlots() {
        val states = mutableMapOf<String, HazeState?>()
        val recordSource: (String, HazeState?) -> Unit = { slot, state -> states[slot] = state }
        composeRule.setContent {
            FlareScaffold(
                topBar = { RecordSource("top", recordSource) },
                bottomBar = { RecordSource("bottom", recordSource) },
                floatingActionButton = { RecordSource("fab", recordSource) },
                snackbarHost = { RecordSource("snackbar", recordSource) },
            ) {
                RecordSource("content", recordSource)
            }
        }
        composeRule.runOnIdle {
            assertEquals(setOf("top", "bottom", "fab", "snackbar", "content"), states.keys)
            assertNotNull(states["top"])
            assertSame(states["top"], states["bottom"])
            assertSame(states["top"], states["fab"])
            assertNull(states["snackbar"])
            assertNull(states["content"])
        }
    }
}

@Composable
private fun RecordSource(
    slot: String,
    onSource: (String, HazeState?) -> Unit,
) {
    val state = LocalSurfaceHazeState.current
    SideEffect { onSource(slot, state) }
    Box(Modifier.size(32.dp))
}

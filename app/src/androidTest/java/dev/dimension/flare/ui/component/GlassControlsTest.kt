package dev.dimension.flare.ui.component

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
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
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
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
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File
import kotlin.math.abs
import kotlin.math.roundToInt

class GlassControlsTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun SemanticsNodeInteraction.captureScreenNode(): ImageBitmap {
        composeRule.waitForIdle()
        val node = fetchSemanticsNode()
        val position = node.positionOnScreen
        val bounds = node.boundsInRoot
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        val screen = requireNotNull(automation.takeScreenshot()).copy(Bitmap.Config.ARGB_8888, false)
        return Bitmap
            .createBitmap(
                screen,
                position.x.roundToInt(),
                position.y.roundToInt(),
                bounds.width.roundToInt(),
                bounds.height.roundToInt(),
            ).asImageBitmap()
    }

    @Test
    @SdkSuppress(minSdkVersion = 33)
    fun actionDropletAndPillGeometryRenderOnHardware() {
        val action = CompletableDeferred<Boolean>()
        val backdrop = Color(0xFF512746)
        composeRule.setContent {
            MaterialTheme {
                Box(Modifier.fillMaxSize().background(backdrop), contentAlignment = Alignment.Center) {
                    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        GlassButton("Continue", onClick = {})
                        GlassActionButton(
                            label = "Deploy",
                            pendingLabel = "Deploying",
                            successLabel = "Deployed",
                            onAction = { action.await() },
                            modifier = Modifier.testTag("droplet"),
                            material = GlassMaterial.Tinted,
                            color = Color(0xFF91F0C8),
                        )
                        GlassButtonGroup(
                            modifier = Modifier.testTag("single-lens"),
                            color = Color(0xFF91F0C8),
                        ) {
                            GlassButtonGroupItem(onClick = {}, reveal = "Archive") { Text("A") }
                            GlassButtonGroupSeparator()
                            GlassIconButton(onClick = {}) { Text("B") }
                        }
                        GlassCohesionScope {
                            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                GlassIconButton(
                                    onClick = {},
                                    modifier = Modifier.testTag("pull"),
                                    material = GlassMaterial.Tinted,
                                    color = Color(0xFF91F0C8),
                                ) { Text("+") }
                                GlassIconButton(
                                    onClick = {},
                                    material = GlassMaterial.Tinted,
                                    color = Color(0xFF91F0C8),
                                ) { Text("−") }
                            }
                        }
                    }
                }
            }
        }
        val button = composeRule.onNodeWithTag("droplet")
        val apart = button.captureScreenNode().toPixelMap()
        val h = apart.height
        val gapX = (apart.width - 1.125f * h).toInt()
        val gap = apart[gapX, h / 2]
        assertTrue("The separate droplet exposes the background in its gap: $gap", abs(gap.red - backdrop.red) < 0.10f)
        val droplet = apart[apart.width - h / 4, h / 2]
        assertTrue("The idle droplet is drawn to the right of the gap: $droplet", droplet.green > 0.55f)

        val group = composeRule.onNodeWithTag("single-lens").captureScreenNode().toPixelMap()
        assertTrue("One continuous lens covers both group items", group[group.width / 2, group.height / 4].green > 0.55f)

        val drag = composeRule.onNodeWithTag("pull")
        val neutral = drag.captureScreenNode().toPixelMap()
        val x = neutral.width * 5 / 8
        val y = neutral.height / 20
        composeRule.mainClock.autoAdvance = false
        drag.performTouchInput {
            down(center)
            moveBy(Offset(0f, center.y * 1.35f))
        }
        composeRule.mainClock.advanceTimeBy(350)
        val pulled = drag.captureScreenNode().toPixelMap()
        assertTrue("A drag moves the rounded lens away from the upper edge", pulled[x, y].green < neutral[x, y].green)
        drag.performTouchInput { cancel() }
        composeRule.mainClock.advanceTimeBy(1_200)
        composeRule.mainClock.autoAdvance = true

        button.performClick()
        composeRule.onNodeWithText("Deploying").assertIsNotEnabled()
        composeRule.mainClock.advanceTimeBy(1_000)
        val merged = button.captureScreenNode().toPixelMap()
        val filled = merged[merged.width - merged.height * 9 / 8, merged.height / 4]
        assertTrue("The merged capsule fills the old gap: $filled", filled.green > 0.55f)
        composeRule.runOnIdle { action.complete(true) }
        composeRule.onNodeWithText("Deployed").assertIsNotEnabled()
        composeRule.mainClock.advanceTimeBy(1_300)
        composeRule.waitForIdle()
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val screenshot = requireNotNull(instrumentation.uiAutomation.takeScreenshot())
        File(instrumentation.targetContext.cacheDir, "flare_android_lg1to1_verify.png").outputStream().use {
            screenshot.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    @Test
    @SdkSuppress(minSdkVersion = 33)
    fun clearLensSamplesTheHazeSource() {
        composeRule.setContent {
            MaterialTheme {
                GlassBackdropSection(
                    modifier = Modifier.size(220.dp, 80.dp),
                    backdrop = {
                        Canvas(Modifier.matchParentSize()) {
                            drawRect(Color(0xFFA62020))
                            drawRect(
                                color = Color(0xFF2588D8),
                                topLeft = Offset(size.width / 2f, 0f),
                                size = Size(size.width / 2f, size.height),
                            )
                        }
                    },
                ) {
                    GlassButton(
                        onClick = {},
                        modifier = Modifier.align(Alignment.Center).size(140.dp, 40.dp).testTag("haze-lens"),
                    ) {}
                }
            }
        }
        val lens = composeRule.onNodeWithTag("haze-lens").captureScreenNode().toPixelMap()
        val red = lens[lens.width / 4, lens.height / 2]
        val blue = lens[lens.width * 3 / 4, lens.height / 2]
        assertTrue(
            "The clear material samples both sides of the independent backdrop: $red and $blue",
            red.red > blue.red && blue.blue > red.blue,
        )
        val rim = lens[lens.width * 3 / 4, lens.height / 20]
        assertTrue("The lens shades the captured color along its upper bevel: $rim and $blue", rim.blue < blue.blue - 0.02f)
    }

    @Test
    fun actionResetCancelsPendingAndAllowsRetries() {
        val reset = mutableStateOf(0)
        val first = CompletableDeferred<Boolean>()
        var attempts = 0
        composeRule.setContent {
            MaterialTheme {
                GlassActionButton(
                    label = "Sync",
                    pendingLabel = "Syncing",
                    successLabel = "Synced",
                    errorLabel = "Retry sync",
                    resetKey = reset.value,
                    onAction = {
                        attempts++
                        if (attempts == 1) first.await() else false
                    },
                )
            }
        }
        composeRule.onNodeWithText("Sync").performClick()
        composeRule.onNodeWithText("Syncing").assertIsNotEnabled()
        composeRule.runOnIdle {
            reset.value++
            first.complete(true)
        }
        composeRule.onNodeWithText("Sync").assertIsEnabled().performClick()
        composeRule.onNodeWithText("Retry sync").assertIsEnabled()
        composeRule.runOnIdle { assertEquals(2, attempts) }
    }

    @Test
    fun verticalListScrollWinsOverPullWithoutClicking() {
        var clicked = false
        var scroll = 0
        composeRule.setContent {
            MaterialTheme {
                val list = rememberLazyListState()
                val position = list.firstVisibleItemIndex * 1_000 + list.firstVisibleItemScrollOffset
                SideEffect { scroll = position }
                LazyColumn(Modifier.size(260.dp, 200.dp).testTag("list"), state = list) {
                    item {
                        Box(Modifier.fillMaxWidth().padding(top = 120.dp), contentAlignment = Alignment.Center) {
                            GlassButton("Drag me", onClick = { clicked = true }, modifier = Modifier.testTag("list-button"))
                        }
                    }
                    items(12) {
                        Box(Modifier.size(200.dp, 70.dp)) { Text("Item $it") }
                    }
                }
            }
        }
        val list = composeRule.onNodeWithTag("list")
        list.performTouchInput {
            swipeUp(startY = height * 0.7f, endY = height * 0.12f)
        }
        composeRule.runOnIdle {
            assertTrue("The list must scroll when a gesture starts on its glass button", scroll > 0)
            assertTrue("Scrolling must cancel the button click", !clicked)
        }
    }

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
        val pixels = composeRule.onNodeWithTag("glass").captureScreenNode().toPixelMap()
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
        val pixels = composeRule.onNodeWithTag("a11y-glass").captureScreenNode().toPixelMap()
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
            val pixels = composeRule.onNodeWithTag("optical-glass").captureScreenNode().toPixelMap()
            val left = pixels[pixels.width / 4, pixels.height / 2]
            val right = pixels[pixels.width * 3 / 4, pixels.height / 2]
            left.red > right.red + 0.25f && right.blue > left.blue + 0.25f
        }
        composeRule.runOnIdle { reduceTransparency.value = true }
        composeRule.waitUntil(
            conditionDescription = "Reduced transparency suppresses backdrop bleed",
            timeoutMillis = 5_000,
        ) {
            val pixels = composeRule.onNodeWithTag("optical-glass").captureScreenNode().toPixelMap()
            val left = pixels[pixels.width / 4, pixels.height / 2]
            val right = pixels[pixels.width * 3 / 4, pixels.height / 2]
            abs(left.red - right.red) <= 0.12f && abs(left.blue - right.blue) <= 0.12f
        }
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

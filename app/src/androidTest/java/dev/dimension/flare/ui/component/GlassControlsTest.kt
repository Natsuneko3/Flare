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
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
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
        composeRule.setContent {
            Column(Modifier.fillMaxSize()) {
                MaterialTheme {
                    GlassBackdropSection(
                        modifier = Modifier.fillMaxWidth().weight(1f),
                        backdrop = { Canvas(Modifier.matchParentSize()) { drawGlassGrid() } },
                    ) {
                        GlassButton(
                            label = "Continue",
                            onClick = {},
                            modifier = Modifier.align(Alignment.Center),
                            size = GlassSize.Lg,
                            tint = 0f,
                        )
                    }
                }
                MaterialTheme(colorScheme = darkColorScheme()) {
                    GlassBackdropSection(
                        modifier = Modifier.fillMaxWidth().weight(1.35f),
                        backdrop = { Canvas(Modifier.matchParentSize()) { drawGlassAurora() } },
                    ) {
                        Column(
                            modifier = Modifier.align(Alignment.Center),
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            GlassActionButton(
                                label = "Deploy",
                                onAction = { true },
                                material = GlassMaterial.Clear,
                                tint = 0f,
                            )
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
        }
        val button = composeRule.onNodeWithTag("droplet")
        val apart = button.captureScreenNode().toPixelMap()
        val h = apart.height
        val gapX = (apart.width - 1.125f * h).toInt()
        val gap = apart[gapX, h / 2]
        assertTrue("The separate droplet exposes the aurora in its gap: $gap", gap.green < 0.50f)
        val droplet = apart[apart.width - h / 4, h / 2]
        assertTrue("The idle droplet is drawn to the right of the gap: $droplet", droplet.green > 0.55f)

        val group = composeRule.onNodeWithTag("single-lens").captureScreenNode().toPixelMap()
        assertTrue("One continuous lens covers both group items", group[group.width / 2, group.height / 4].green > 0.55f)

        val drag = composeRule.onNodeWithTag("pull")
        val neutral = drag.captureScreenNode().toPixelMap()

        fun topEdge(pixels: PixelMap): Int =
            (0 until pixels.height / 4).firstOrNull { y ->
                (pixels.width * 3 / 8..pixels.width * 5 / 8).count { x -> pixels[x, y].green > 0.6f } > pixels.width / 8
            } ?: pixels.height / 4

        val restEdge = topEdge(neutral)
        composeRule.mainClock.autoAdvance = false
        drag.performTouchInput {
            down(center.copy(y = center.y * 0.5f))
            moveTo(center.copy(y = center.y * 1.85f))
        }
        var pulledEdge = restEdge
        repeat(4) {
            if (pulledEdge - restEdge < 3) {
                composeRule.mainClock.advanceTimeBy(100)
                pulledEdge = topEdge(drag.captureScreenNode().toPixelMap())
            }
        }
        assertTrue("A drag moves the lens edge down at least 3 px: $restEdge -> $pulledEdge", pulledEdge - restEdge >= 3)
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
        val cache = instrumentation.targetContext.cacheDir
        val partial = File(cache, "flare_android_lg1to1_verify.png.tmp")
        partial.outputStream().use {
            check(screenshot.compress(Bitmap.CompressFormat.PNG, 100, it))
        }
        check(partial.renameTo(File(cache, "flare_android_lg1to1_verify.png")))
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
    @SdkSuppress(minSdkVersion = 33)
    fun clearLensBendsAHighContrastBoundaryAndSeparatesRedFromBlue() {
        val showLens = mutableStateOf(false)
        composeRule.setContent {
            MaterialTheme {
                GlassBackdropSection(
                    modifier = Modifier.size(280.dp, 124.dp),
                    backdrop = {
                        Canvas(Modifier.matchParentSize()) {
                            drawGlassGrid()
                            val edge = size.width / 2f + 70.dp.toPx()
                            val halfStripe = 5.dp.toPx()
                            drawRect(
                                color = Color(0xFF2C2C2C),
                                topLeft = Offset(0f, size.height / 2f - halfStripe),
                                size = Size(size.width, halfStripe * 2f),
                            )
                            drawRect(
                                color = Color(0xFFF6F6F6),
                                topLeft = Offset(edge, size.height / 2f - halfStripe),
                                size = Size(12.dp.toPx(), halfStripe * 2f),
                            )
                        }
                    },
                ) {
                    Box(Modifier.align(Alignment.Center).size(160.dp, 48.dp).testTag("spectral-lens")) {
                        if (showLens.value) GlassButton(onClick = {}, modifier = Modifier.matchParentSize(), tint = 0f) {}
                    }
                }
            }
        }
        val node = composeRule.onNodeWithTag("spectral-lens")
        val baseline = node.captureScreenNode().toPixelMap()
        val center = baseline.height / 2
        val start = baseline.width - baseline.height / 4
        val end = baseline.width - 4
        val backdropEdge = (start until end).first { baseline[it, center].green > 0.55f }
        composeRule.runOnIdle { showLens.value = true }
        var shift = 0
        var split = 0f
        composeRule.waitUntil(timeoutMillis = 6_000) {
            val lens = node.captureScreenNode().toPixelMap()
            val bentEdge =
                (start until end - 1).lastOrNull { lens[it, center].green > 0.55f && lens[it + 1, center].green <= 0.55f }
            shift = bentEdge?.minus(backdropEdge) ?: 0
            split = (start until end).maxOf { lens[it, center].blue - lens[it, center].red }
            shift >= baseline.height * 0.10f && split >= 0.12f
        }
        assertTrue("The rim samples inward and displaces the boundary: $shift px", shift >= baseline.height * 0.10f)
        assertTrue("The neutral boundary shows R/B prism separation: $split", split >= 0.12f)
    }

    @Test
    @SdkSuppress(minSdkVersion = 33)
    fun clearLensPaintsWithAnEmptyHazeState() {
        val backdrop = Color(0xFF5D2455)
        composeRule.setContent {
            MaterialTheme {
                Box(Modifier.size(200.dp, 90.dp).background(backdrop), contentAlignment = Alignment.Center) {
                    GlassButton(
                        onClick = {},
                        modifier = Modifier.size(120.dp, 40.dp).testTag("empty-source-lens"),
                        hazeState = rememberHazeState(),
                    ) {}
                }
            }
        }
        val lens = composeRule.onNodeWithTag("empty-source-lens").captureScreenNode().toPixelMap()
        val center = lens[lens.width / 2, lens.height / 2]
        assertTrue("The clear lens has a visible fallback while Haze has no source: $center", center.green > backdrop.green + 0.15f)
    }

    private fun DrawScope.drawGlassGrid() {
        drawRect(Color(0xFFE8EAF2))
        val step = 7.dp.toPx()
        for (line in 0..(size.width / step).toInt()) {
            val x = line * step
            drawLine(Color(0xFF81869B), Offset(x, 0f), Offset(x, size.height), 0.5.dp.toPx())
        }
        for (line in 0..(size.height / step).toInt()) {
            val y = line * step
            drawLine(Color(0xFF81869B), Offset(0f, y), Offset(size.width, y), 0.5.dp.toPx())
        }
        drawCircle(Color(0xFFFF6B35), 49.dp.toPx(), Offset(center.x - 58.dp.toPx(), center.y - 26.dp.toPx()))
        drawCircle(Color(0xFF22D3EE), 43.dp.toPx(), Offset(center.x + 67.dp.toPx(), center.y + 23.dp.toPx()))
    }

    private fun DrawScope.drawGlassAurora() {
        drawRect(Brush.verticalGradient(listOf(Color(0xFF121129), Color(0xFF201938), Color(0xFF0D1524))))
        drawRect(
            Brush.radialGradient(
                listOf(Color(0x995C2CB9), Color.Transparent),
                center = Offset(size.width * 0.25f, size.height * 0.37f),
                radius = size.width * 0.55f,
            ),
        )
        drawRect(
            Brush.radialGradient(
                listOf(Color(0x99428FA0), Color.Transparent),
                center = Offset(size.width * 0.83f, size.height * 0.18f),
                radius = size.width * 0.50f,
            ),
        )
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
            timeoutMillis = 30_000,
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

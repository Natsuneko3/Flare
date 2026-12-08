package dev.dimension.flare.ui.component

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.FileOutputStream

@RunWith(AndroidJUnit4::class)
class GlassLoadingTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun renderLiquidGlassLoadingAndSkeletonShowcaseAndExportScreenshot() {
        composeRule.setContent {
            Column(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .background(Color(0xFFF3F6FA))
                        .testTag(SHOWCASE_ROOT_TAG),
            ) {
                Row(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .weight(0.46f),
                ) {
                    MaterialTheme(colorScheme = lightColorScheme()) {
                        GlassLoadingBackdropPanel(
                            title = "Light Glass",
                            darkBackdrop = false,
                            containedTag = LIGHT_CONTAINED_TAG,
                            inlineTag = LIGHT_INLINE_TAG,
                            modifier =
                                Modifier
                                    .weight(1f)
                                    .fillMaxHeight(),
                        )
                    }
                    MaterialTheme(colorScheme = darkColorScheme()) {
                        GlassLoadingBackdropPanel(
                            title = "Dark Glass",
                            darkBackdrop = true,
                            containedTag = DARK_CONTAINED_TAG,
                            inlineTag = DARK_INLINE_TAG,
                            modifier =
                                Modifier
                                    .weight(1f)
                                    .fillMaxHeight(),
                        )
                    }
                }
                MaterialTheme(colorScheme = lightColorScheme()) {
                    Box(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .weight(0.54f)
                                .background(Color(0xFFEAF0F7)),
                    ) {
                        GlassTimelineSkeletonList(
                            modifier = Modifier.testTag(SKELETON_LIST_TAG),
                            itemCount = 2,
                        )
                    }
                }
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag(SHOWCASE_ROOT_TAG).assertIsDisplayed()
        composeRule.onNodeWithTag(LIGHT_CONTAINED_TAG).assertIsDisplayed()
        composeRule.onNodeWithTag(LIGHT_INLINE_TAG).assertIsDisplayed()
        composeRule.onNodeWithTag(DARK_CONTAINED_TAG).assertIsDisplayed()
        composeRule.onNodeWithTag(DARK_INLINE_TAG).assertIsDisplayed()
        composeRule.onNodeWithTag(SKELETON_LIST_TAG).assertIsDisplayed()

        // Allow Haze / AGSL backdrop and shimmer frames to render on the RenderThread before capturing.
        Thread.sleep(400L)
        composeRule.waitForIdle()

        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val screenshot = instrumentation.uiAutomation.takeScreenshot()
        assertNotNull("Expected uiAutomation.takeScreenshot() to return a bitmap", screenshot)

        val outputFile = File(instrumentation.targetContext.cacheDir, SCREENSHOT_FILE_NAME)
        FileOutputStream(outputFile).use { stream ->
            assertTrue(
                "Expected screenshot PNG compression to succeed",
                requireNotNull(screenshot).compress(Bitmap.CompressFormat.PNG, 100, stream),
            )
        }
        assertTrue("Expected exported screenshot to exist and be non-empty", outputFile.exists() && outputFile.length() > 0L)
    }

    @Composable
    private fun GlassLoadingBackdropPanel(
        title: String,
        darkBackdrop: Boolean,
        containedTag: String,
        inlineTag: String,
        modifier: Modifier = Modifier,
    ) {
        val hazeState = rememberHazeState()
        Box(modifier = modifier) {
            Canvas(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .hazeSource(hazeState),
            ) {
                val gradient =
                    if (darkBackdrop) {
                        listOf(Color(0xFF0F172A), Color(0xFF1E293B), Color(0xFF3B0764))
                    } else {
                        listOf(Color(0xFFE0F2FE), Color(0xFFFCE7F3), Color(0xFFFEF3C7))
                    }
                drawRect(brush = Brush.linearGradient(colors = gradient))

                val gridStep = 14.dp.toPx()
                val gridColor =
                    if (darkBackdrop) {
                        Color(0xFF38BDF8).copy(alpha = 0.28f)
                    } else {
                        Color(0xFF0F172A).copy(alpha = 0.14f)
                    }
                var x = 0f
                while (x <= size.width) {
                    drawLine(gridColor, Offset(x, 0f), Offset(x, size.height), strokeWidth = 1.dp.toPx())
                    x += gridStep
                }
                var y = 0f
                while (y <= size.height) {
                    drawLine(gridColor, Offset(0f, y), Offset(size.width, y), strokeWidth = 1.dp.toPx())
                    y += gridStep
                }

                drawCircle(
                    color = if (darkBackdrop) Color(0xFFEC4899).copy(alpha = 0.45f) else Color(0xFF0284C7).copy(alpha = 0.35f),
                    radius = size.minDimension * 0.28f,
                    center = Offset(size.width * 0.28f, size.height * 0.38f),
                )
                drawCircle(
                    color = if (darkBackdrop) Color(0xFF22D3EE).copy(alpha = 0.40f) else Color(0xFFF43F5E).copy(alpha = 0.32f),
                    radius = size.minDimension * 0.26f,
                    center = Offset(size.width * 0.72f, size.height * 0.65f),
                )
            }

            CompositionLocalProvider(LocalSurfaceHazeState provides hazeState) {
                Column(
                    modifier =
                        Modifier
                            .fillMaxSize()
                            .padding(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall,
                        color = if (darkBackdrop) Color.White else Color(0xFF0F172A),
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        LiquidGlassLoadingIndicator(
                            modifier = Modifier.testTag(containedTag),
                            contained = true,
                        )
                        LiquidGlassLoadingIndicator(
                            contained = true,
                            progress = { 0.68f },
                        )
                    }
                    LiquidGlassLoadingIndicator(
                        modifier = Modifier.testTag(inlineTag),
                        contained = false,
                        size = 24.dp,
                    )
                }
            }
        }
    }

    private companion object {
        const val SHOWCASE_ROOT_TAG = "loading_showcase_root"
        const val LIGHT_CONTAINED_TAG = "loading_light_contained"
        const val LIGHT_INLINE_TAG = "loading_light_inline"
        const val DARK_CONTAINED_TAG = "loading_dark_contained"
        const val DARK_INLINE_TAG = "loading_dark_inline"
        const val SKELETON_LIST_TAG = "loading_skeleton_list"
        const val SCREENSHOT_FILE_NAME = "flare_android_loading_verify.png"
    }
}

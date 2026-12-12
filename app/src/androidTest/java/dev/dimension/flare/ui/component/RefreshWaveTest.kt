package dev.dimension.flare.ui.component

import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.dp
import androidx.test.filters.SdkSuppress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class RefreshWaveTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun waitsForTheRingThenPlaysOnceAtItsRestingCenter() {
        val refreshing = mutableStateOf(true)
        val padding = mutableStateOf(48.dp)
        lateinit var host: RefreshWaveController
        var bounds = Rect.Zero
        rule.setContent {
            RefreshWaveHost {
                host = requireNotNull(LocalRefreshWaveHost.current)
                RefreshContainer(
                    modifier = Modifier.fillMaxSize().onGloballyPositioned { bounds = it.boundsInWindow() },
                    isRefreshing = refreshing.value,
                    onRefresh = {},
                    indicatorPadding = PaddingValues(top = padding.value),
                    content = {},
                )
            }
        }
        rule.waitForIdle()
        rule.mainClock.autoAdvance = false
        rule.runOnIdle {
            assertNull(host.active)
            refreshing.value = false
        }
        rule.mainClock.advanceTimeByFrame()
        rule.runOnIdle { assertNull(host.active) }
        rule.mainClock.advanceTimeBy(600)
        val wave = rule.runOnIdle { requireNotNull(host.active) }
        assertEquals(bounds.center.x, wave.source.center.x, 2f)
        assertEquals(bounds.top + with(rule.density) { 88.dp.toPx() }, wave.source.center.y, 2f)
        rule.runOnIdle { padding.value = 56.dp }
        rule.mainClock.advanceTimeBy(150)
        rule.runOnIdle {
            assertSame(wave, host.active)
            refreshing.value = true
        }
        rule.mainClock.advanceTimeBy(500)
        rule.runOnIdle {
            assertNull(host.active)
            refreshing.value = false
        }
        rule.mainClock.advanceTimeBy(700)
        rule.runOnIdle { assertNotNull(host.active) }
        rule.mainClock.advanceTimeBy(VerticalWaveModel.DURATION_MS.toLong())
        rule.runOnIdle { assertNull(host.active) }
    }

    @Test
    fun onlyACommittedPullCanPlayWhenRefreshFinishesFromCache() {
        lateinit var host: RefreshWaveController
        var requests = 0
        val visible = mutableStateOf(true)
        rule.setContent {
            RefreshWaveHost {
                host = requireNotNull(LocalRefreshWaveHost.current)
                RefreshContainer(
                    isRefreshing = false,
                    onRefresh = { requests++ },
                    refreshWaveEnabled = visible.value,
                    content = {
                        Box(Modifier.fillMaxSize().testTag("list").verticalScroll(rememberScrollState()))
                    },
                )
            }
        }
        rule.waitForIdle()
        rule.mainClock.autoAdvance = false
        rule.onNodeWithTag("list").performTouchInput {
            swipe(center, center + Offset(0f, 52.dp.toPx()), durationMillis = 280)
        }
        rule.mainClock.advanceTimeBy(700)
        rule.runOnIdle {
            assertEquals(0, requests)
            assertNull(host.active)
        }
        rule.onNodeWithTag("list").performTouchInput {
            swipe(topCenter + Offset(0f, 12.dp.toPx()), center, durationMillis = 360)
        }
        rule.mainClock.advanceTimeBy(800)
        rule.runOnIdle {
            assertEquals(1, requests)
            assertNotNull(host.active)
            visible.value = false
        }
        rule.mainClock.advanceTimeBy(64)
        rule.runOnIdle { assertNull(host.active) }
    }

    @SdkSuppress(minSdkVersion = 33)
    @Test
    fun refractionPreservesWhiteWithoutADarkBackdrop() {
        val bounds = Rect(0f, 0f, 380f, 447f)
        val model = VerticalWaveModel.fromWindow(bounds, Rect(166f, 21f, 214f, 69f), density = 1f, cornerPx = 38f)
        val shaders = VerticalWaveShaders()
        val frame = model.frame(0.7f)
        rule.setContent {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Canvas(
                    Modifier
                        .requiredSize(with(rule.density) { 380.toDp() }, with(rule.density) { 447.toDp() })
                        .testTag("lens")
                        .graphicsLayer { renderEffect = shaders.lens(model, frame, model.scale) },
                ) {
                    drawContext.canvas.nativeCanvas.drawColor(Color.WHITE)
                }
            }
        }
        val bitmap =
            rule
                .onNodeWithTag("lens")
                .captureToImage()
                .asAndroidBitmap()
                .copy(Bitmap.Config.ARGB_8888, false)
        // Include the arc, the blurred area inside it and the untouched page below.
        for (x in 10 until bitmap.width - 10 step 12) {
            for (y in 10 until bitmap.height - 10 step 12) {
                val pixel = bitmap.getPixel(x, y)
                assertTrue("Darkening at ($x, $y)", minOf(Color.red(pixel), Color.green(pixel), Color.blue(pixel)) >= 252)
            }
        }
    }

    @SdkSuppress(minSdkVersion = 33)
    @Test
    fun verticalArcMatchesTheConfirmCardAcrossItsWidth() {
        val bounds = Rect(0f, 0f, 380f, 447f)
        val source = Rect(166f, 21f, 214f, 69f)
        val model = VerticalWaveModel.fromWindow(bounds, source, density = 1f, cornerPx = 38f)
        val shaders = VerticalWaveShaders()
        val time = mutableStateOf(0f)
        rule.setContent {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Canvas(
                    Modifier
                        .requiredSize(with(rule.density) { 380.toDp() }, with(rule.density) { 447.toDp() })
                        .testTag("wave"),
                ) {
                    val canvas = drawContext.canvas.nativeCanvas
                    canvas.drawColor(Color.rgb(32, 32, 32))
                    shaders.drawBand(canvas, model, model.frame(time.value), model.scale)
                }
            }
        }

        fun capture(seconds: Float): Bitmap {
            rule.runOnIdle { time.value = seconds }
            rule.waitForIdle()
            return rule
                .onNodeWithTag("wave")
                .captureToImage()
                .asAndroidBitmap()
                .copy(Bitmap.Config.ARGB_8888, false)
        }

        // Sample the brightest part of the white core at five columns. The reference
        // screenshots are normalized to the 380 x 447 card and flipped vertically.
        fun checkArc(
            seconds: Float,
            expected: List<Int>,
        ) {
            val bitmap = capture(seconds)
            val peaks =
                (2..6).map { col ->
                    val x = bitmap.width * col / 8
                    (3..360).maxBy { y ->
                        val pixel = bitmap.getPixel(x, bitmap.height - 1 - y)
                        minOf(Color.red(pixel), Color.green(pixel), Color.blue(pixel))
                    }
                }
            assertTrue("Expected a higher right shoulder after reflection: $peaks", peaks.last() > peaks.first() + 8)
            for (index in expected.indices) {
                assertEquals("Vertical at $seconds s, peaks $peaks", expected[index].toFloat(), peaks[index].toFloat(), 9f)
            }
        }
        checkArc(0.7f, listOf(177, 165, 171, 181, 197))
        checkArc(0.799f, listOf(91, 79, 84, 95, 113))
        checkArc(0.91f, listOf(5, 3, 6, 9, 27))

        val background = Color.rgb(32, 32, 32)
        val rim = capture(1.8f)
        assertEquals(background, rim.getPixel(190, 223))
        assertTrue(rim.getPixel(190, 446) != background)
        assertEquals(background, capture(3.62f).getPixel(190, 446))
    }
}

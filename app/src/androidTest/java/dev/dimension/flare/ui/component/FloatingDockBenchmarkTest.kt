package dev.dimension.flare.ui.component

import android.os.Handler
import android.os.HandlerThread
import android.os.PowerManager
import android.util.Log
import android.view.FrameMetrics
import android.view.Window
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.annotation.RequiresApi
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import coil3.compose.AsyncImage
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import dev.dimension.flare.R
import dev.dimension.flare.data.model.ProxyRef
import dev.dimension.flare.data.model.TimelineDisplayMode
import dev.dimension.flare.data.model.appearance.GlobalAppearance
import dev.dimension.flare.data.model.appearance.TimelineAppearance
import dev.dimension.flare.ui.component.status.LazyStatusVerticalStaggeredGrid
import dev.dimension.flare.ui.component.status.TimelineGalleryStyle
import dev.dimension.flare.ui.model.UiMedia
import dev.dimension.flare.ui.theme.FlareTheme
import kotlinx.coroutines.delay
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.math.ceil

/**
 * Opt in with -Pflare.isolatedDockTest=true and run this class in the separate .docktest package.
 * All variants use the same app build, warmed local fixtures and one shared Haze source.
 * FrameMetrics covers app window submissions, not SurfaceFlinger presentation or video decode FPS.
 */
@RunWith(AndroidJUnit4::class)
@SdkSuppress(minSdkVersion = 31)
@RequiresApi(31)
class FloatingDockBenchmarkTest {
    private enum class Material { Original, Portable, Solid }

    private enum class Scene { Tabs, Feed, Gallery, Video }

    @Test
    fun compareDockMaterials() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        assumeTrue(context.packageName.endsWith(".docktest"))
        val clips =
            List(2) { index ->
                val file = File(context.cacheDir, "dock-$index.mp4")
                instrumentation.context.assets
                    .open("handoff.mp4")
                    .use { input -> file.outputStream().use(input::copyTo) }
                UiMedia.Video(
                    url = file.toURI().toString(),
                    thumbnailUrl = "",
                    description = null,
                    height = 144f,
                    width = 256f,
                    proxy = ProxyRef.System,
                )
            }
        val thread = HandlerThread("DockFrames").apply { start() }
        val handler = Handler(thread.looper)
        try {
            ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
                for (scene in Scene.entries) {
                    // One unreported warm-up per variant, then rotate first position across three runs.
                    for (round in 0..3) {
                        repeat(3) { index ->
                            val material = Material.entries[(index + round) % 3]
                            val done = CountDownLatch(1)
                            val frames = Frames()
                            scenario.onActivity { host ->
                                host.window.addOnFrameMetricsAvailableListener(frames, handler)
                                host.setContent {
                                    CompositionLocalProvider(LocalGlobalAppearance provides GlobalAppearance.Default) {
                                        FlareTheme(dynamicColor = false) {
                                            androidx.compose.runtime.key(frames) {
                                                Workload(scene, material, clips, frames, done)
                                            }
                                        }
                                    }
                                }
                            }
                            check(done.await(15, TimeUnit.SECONDS)) { "No completed workload for $scene/$material" }
                            scenario.onActivity { host ->
                                host.window.removeOnFrameMetricsAvailableListener(frames)
                                if (round > 0) {
                                    val thermal = requireNotNull(host.getSystemService(PowerManager::class.java)).currentThermalStatus
                                    val hz = requireNotNull(host.window.decorView.display).refreshRate
                                    Log.i("FlareDock", "$scene/$material r=$round hz=$hz thermal=$thermal ${frames.report()}")
                                }
                            }
                        }
                    }
                }
            }
        } finally {
            thread.quitSafely()
        }
    }

    @Composable
    private fun Workload(
        scene: Scene,
        material: Material,
        clips: List<UiMedia.Video>,
        frames: Frames,
        done: CountDownLatch,
    ) {
        val source = rememberHazeState()
        val grid = rememberLazyStaggeredGridState()
        var page by remember { mutableIntStateOf(0) }
        val gallery = scene == Scene.Gallery || (scene == Scene.Tabs && page % 2 == 1)
        val mode = if (gallery) TimelineDisplayMode.Gallery else TimelineDisplayMode.Card
        val appearance = remember(mode) { TimelineAppearance.Default.copy(timelineDisplayMode = mode) }
        CompositionLocalProvider(LocalTimelineAppearance provides appearance) {
            // Constrain unfolded tablets to the same three-column viewport as the cover display.
            Box(Modifier.width(360.dp).fillMaxHeight()) {
                Box(Modifier.fillMaxSize().hazeSource(source).background(MaterialTheme.colorScheme.surface)) {
                    if (scene == Scene.Video) {
                        VideoPlayer(clips[page % 2], null, modifier = Modifier.fillMaxSize(), muted = true)
                    } else {
                        LazyStatusVerticalStaggeredGrid(
                            modifier = Modifier.fillMaxSize(),
                            state = grid,
                            allowGalleryMode = true,
                            galleryStyle = TimelineGalleryStyle.PureImageThreeColumn,
                        ) {
                            items(180, key = { it }) { index ->
                                Box(Modifier.fillMaxWidth().height((118 + index % 4 * 24).dp).background(Color(0xFF315580))) {
                                    AsyncImage(
                                        model = R.mipmap.ic_launcher,
                                        contentDescription = null,
                                        modifier = Modifier.fillMaxSize(),
                                        contentScale = ContentScale.Crop,
                                    )
                                    if (!gallery) Text("Flare • $index", color = Color.White)
                                }
                            }
                        }
                    }
                }
                val position = Modifier.align(Alignment.BottomCenter).padding(bottom = 40.dp)
                val labels: @Composable () -> Unit = {
                    Row(Modifier.width(272.dp).padding(18.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                        repeat(4) { Text(if (page == it) "  ●  " else "  ○  ") }
                    }
                }
                if (material == Material.Solid) {
                    Surface(modifier = position, shape = RoundedCornerShape(50), shadowElevation = 6.dp, content = labels)
                } else {
                    GlassNavigationSurface(source, floating = material == Material.Portable, modifier = position, content = labels)
                }
            }
        }
        LaunchedEffect(frames) {
            delay(450)
            frames.start = System.nanoTime()
            when (scene) {
                Scene.Feed, Scene.Gallery -> {
                    grid.animateScrollBy(7200f, tween(1600, easing = LinearEasing))
                }

                Scene.Tabs, Scene.Video -> {
                    repeat(6) {
                        page = (page + 1) % 4
                        delay(300)
                    }
                }
            }
            frames.end = System.nanoTime()
            delay(250)
            done.countDown()
        }
    }

    private class Frames : Window.OnFrameMetricsAvailableListener {
        @Volatile var start = Long.MAX_VALUE

        @Volatile var end = Long.MAX_VALUE
        private val total = mutableListOf<Long>()
        private val gpu = mutableListOf<Long>()
        private var late = 0
        private var dropped = 0

        @Synchronized
        override fun onFrameMetricsAvailable(
            window: Window,
            frame: FrameMetrics,
            lost: Int,
        ) {
            if (frame.getMetric(FrameMetrics.INTENDED_VSYNC_TIMESTAMP) !in start until end) return
            val duration = frame.getMetric(FrameMetrics.TOTAL_DURATION)
            val budget = frame.getMetric(FrameMetrics.DEADLINE)
            if (duration <= 0 || budget <= 0) return
            total += duration
            if (duration > budget) late++
            dropped += lost
            frame.getMetric(FrameMetrics.GPU_DURATION).takeIf { it > 0 }?.let { gpu += it }
        }

        @Synchronized
        fun report(): String {
            check(total.isNotEmpty())

            fun List<Long>.ms(p: Double) = if (isEmpty()) null else sorted()[ceil(size * p).toInt() - 1] / 1e6
            return "n=${total.size} lost=$dropped fps=${total.size * 1e9 / (end - start)} latePct=${late * 100.0 / total.size} " +
                "p95=${total.ms(.95)} p99=${total.ms(.99)} gpu95=${gpu.ms(.95)} gpu99=${gpu.ms(.99)}"
        }
    }
}

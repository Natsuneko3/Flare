package dev.dimension.flare.ui.component

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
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
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.ComposeUiFlags
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import coil3.compose.AsyncImage
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import dev.dimension.flare.data.model.ProxyRef
import dev.dimension.flare.data.model.TimelineDisplayMode
import dev.dimension.flare.data.model.appearance.GlobalAppearance
import dev.dimension.flare.data.model.appearance.TimelineAppearance
import dev.dimension.flare.ui.component.status.LazyStatusVerticalStaggeredGrid
import dev.dimension.flare.ui.component.status.TimelineGalleryStyle
import dev.dimension.flare.ui.model.UiMedia
import dev.dimension.flare.ui.theme.FlareTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.compose.koinInject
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

    @OptIn(ExperimentalComposeUiApi::class)
    @Test
    fun compareDockMaterials() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        requireDockTestTarget()
        val requested = InstrumentationRegistry.getArguments().getString("scene")
        val scenes = if (requested == null) Scene.entries else listOf(Scene.valueOf(requested))
        val images =
            List(12) { index ->
                val bitmap = Bitmap.createBitmap(384, 320 + 32 * (index % 4), Bitmap.Config.ARGB_8888)
                val canvas = Canvas(bitmap)
                val paint = Paint(Paint.ANTI_ALIAS_FLAG)
                canvas.drawColor(0xff214578.toInt() + 0x00100907 * index)
                repeat(20) { line ->
                    paint.color = 0x5545d8fc + line * 0x00050200
                    canvas.drawCircle((line * 79 % 400).toFloat(), (index * 91 + line * 37) % 420f, 12f + line * 3, paint)
                }
                bitmap
            }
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
        val previousMediaQueryFlag = ComposeUiFlags.isMediaQueryIntegrationEnabled
        try {
            // Like MainActivity, enable media queries before the Compose host creates its root.
            ComposeUiFlags.isMediaQueryIntegrationEnabled = true
            ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
                for (scene in scenes) {
                    // One unreported warm-up per variant, then rotate first position across three runs.
                    for (round in 0..3) {
                        repeat(3) { index ->
                            val material = Material.entries[(index + round) % 3]
                            val done = CountDownLatch(1)
                            val frames = Frames(material)
                            scenario.onActivity { host ->
                                host.window.addOnFrameMetricsAvailableListener(frames, handler)
                                host.setContent {
                                    CompositionLocalProvider(LocalGlobalAppearance provides GlobalAppearance.Default) {
                                        FlareTheme(dynamicColor = false) {
                                            androidx.compose.runtime.key(frames) {
                                                Workload(scene, material, clips, images, frames, done)
                                            }
                                        }
                                    }
                                }
                            }
                            check(done.await(45, TimeUnit.SECONDS)) { "No completed workload for $scene/$material" }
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
            ComposeUiFlags.isMediaQueryIntegrationEnabled = previousMediaQueryFlag
            thread.quitSafely()
            clips.forEach { File(java.net.URI(it.url)).delete() }
        }
    }

    @Composable
    private fun Workload(
        scene: Scene,
        material: Material,
        clips: List<UiMedia.Video>,
        images: List<Bitmap>,
        frames: Frames,
        done: CountDownLatch,
    ) {
        val source = rememberHazeState()
        val grid = rememberLazyStaggeredGridState()
        val pager = rememberPagerState { 4 }
        val scope = rememberCoroutineScope()
        val view = LocalView.current
        val player = if (scene == Scene.Video) koinInject<SurfaceBindingManager>().player else null
        var page by remember { mutableIntStateOf(0) }
        val gallery = scene == Scene.Gallery
        val mode = if (gallery) TimelineDisplayMode.Gallery else TimelineDisplayMode.Card
        val appearance = remember(mode) { TimelineAppearance.Default.copy(timelineDisplayMode = mode) }
        val select: (Int) -> Unit = { index ->
            if (scene == Scene.Tabs) scope.launch { pager.animateScrollToPage(index, animationSpec = tween(240)) }
        }
        DisposableEffect(player) {
            player?.addListener(frames)
            player?.addAnalyticsListener(frames)
            onDispose {
                player?.removeListener(frames)
                player?.removeAnalyticsListener(frames)
            }
        }
        CompositionLocalProvider(LocalTimelineAppearance provides appearance) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Box(Modifier.width(360.dp).fillMaxHeight()) {
                    Box(Modifier.fillMaxSize().hazeSource(source).background(MaterialTheme.colorScheme.surface)) {
                        when (scene) {
                            Scene.Video -> {
                                val clip = clips[(page / 2) % 2]
                                MediaViewerPlayback {
                                    MediaViewerSelection(listOf(clip.cacheKey), 0)
                                    key(page) {
                                        val reset =
                                            remember {
                                                if (page % 2 == 0) VideoPlaybackHandoff(clip.cacheKey, 0, true, muted = true) else null
                                            }
                                        VideoPlayer(clip, null, modifier = Modifier.fillMaxSize(), muted = true, handoff = reset)
                                    }
                                }
                            }

                            Scene.Tabs -> {
                                HorizontalPager(state = pager, modifier = Modifier.fillMaxSize()) { tab ->
                                    FixtureGrid(rememberLazyStaggeredGridState(), images, false, tab)
                                }
                            }

                            Scene.Feed, Scene.Gallery -> {
                                FixtureGrid(grid, images, gallery, 0)
                            }
                        }
                    }
                    GlassNavigationSurface(
                        source,
                        floating = true,
                        modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 40.dp),
                        treatment = { tint ->
                            when (material) {
                                Material.Original -> Modifier.navigationGlass(source, RoundedCornerShape(50), tint)
                                Material.Portable -> Modifier.portableDockGlass(source, tint, remember(frames) { frames::draw })
                                Material.Solid -> Modifier.background(tint)
                            }
                        },
                    ) {
                        FloatingBottomBarRow(4.dp, Modifier.padding(horizontal = 12.dp, vertical = 4.dp)) {
                            listOf("Home", "Search", "Inbox", "Saved").forEachIndexed { index, label ->
                                val press = remember { MutableInteractionSource() }
                                FloatingDockItem(
                                    selected = pager.currentPage == index,
                                    label = { Text(label) },
                                    onClick = { select(index) },
                                    icon = { Text(label.take(1), Modifier.dockIconPress(press)) },
                                    interactionSource = press,
                                )
                            }
                        }
                    }
                }
            }
        }
        LaunchedEffect(frames) {
            delay(500)
            if (player != null) frames.awaitFirstFrame(player, 0)
            if (scene == Scene.Feed || gallery) {
                frames.lanes =
                    grid.layoutInfo.visibleItemsInfo
                        .map { it.offset.x }
                        .distinct()
                        .size
                check(frames.lanes == if (gallery) 3 else 1) { "Unexpected columns: " + frames.lanes }
            }
            frames.start = System.nanoTime()
            val refresh =
                launch {
                    while (true) {
                        frames.rates.add(requireNotNull(view.display).refreshRate)
                        delay(100)
                    }
                }
            when (scene) {
                Scene.Feed, Scene.Gallery -> {
                    grid.animateScrollBy(7200f, tween(1600, easing = LinearEasing))
                    check(grid.firstVisibleItemIndex > 0)
                }

                Scene.Tabs -> {
                    repeat(6) {
                        val target = (it + 1) % 4
                        select(target)
                        withTimeout(3000) { snapshotFlow { pager.settledPage }.first { page -> page == target } }
                        delay(60)
                    }
                }

                Scene.Video -> {
                    val video = requireNotNull(player)
                    repeat(6) {
                        val before = video.currentPosition
                        val first = frames.firstFrames
                        val sourceChanges = frames.sourceChanges
                        page++
                        frames.awaitFirstFrame(video, first)
                        if (page % 2 == 0) {
                            check(video.currentPosition < 2000 && frames.sourceChanges > sourceChanges)
                            frames.switched++
                        } else {
                            check(video.currentPosition >= before && frames.sourceChanges == sourceChanges)
                            frames.reused++
                        }
                        delay(350)
                    }
                }
            }
            refresh.cancel()
            frames.end = System.nanoTime()
            delay(300)
            done.countDown()
        }
    }

    @Composable
    private fun FixtureGrid(
        grid: LazyStaggeredGridState,
        images: List<Bitmap>,
        gallery: Boolean,
        tab: Int,
    ) {
        LazyStatusVerticalStaggeredGrid(
            modifier = Modifier.fillMaxSize(),
            state = grid,
            allowGalleryMode = true,
            galleryStyle = TimelineGalleryStyle.PureImageThreeColumn,
        ) {
            items(180, key = { it }) { index ->
                Box(Modifier.fillMaxWidth().height((118 + index % 4 * 24).dp)) {
                    AsyncImage(
                        model = images[(index + tab * 3) % images.size],
                        contentDescription = null,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop,
                    )
                    if (!gallery) {
                        Text("Flare • $tab / $index", Modifier.padding(12.dp), color = Color.White)
                        Text("Reply    Repost    Save", Modifier.align(Alignment.BottomStart).padding(12.dp), color = Color.White)
                    }
                }
            }
        }
    }

    private class Frames(
        private val material: Material,
    ) :
        Window.OnFrameMetricsAvailableListener,
        Player.Listener,
        AnalyticsListener {
        val rates = mutableSetOf<Float>()
        // One instance per scene, material and round. A static dock can be replayed
        // without another Compose draw after the preparation period.
        private var setupLast: String? = null
        private val setupPaths = linkedSetOf<String>()
        private val windowPaths = linkedSetOf<String>()
        var lanes = 0
        var firstFrames = 0
        var switched = 0
        var reused = 0
        var sourceChanges = 0
        private var invalid = 0
        private var records = 0
        private var draws = 0
        private var videoDrops = 0
        private var fallbacks = 0

        fun draw(
            renderer: String,
            recorded: Boolean,
        ) {
            val now = System.nanoTime()
            if (now < start) {
                setupLast = renderer
                setupPaths += renderer
                return
            }
            if (now >= end) return
            windowPaths += renderer
            draws++
            if (recorded) records++
            if (renderer != "lens") fallbacks++
        }

        override fun onRenderedFirstFrame() {
            firstFrames++
        }

        override fun onMediaItemTransition(
            mediaItem: MediaItem?,
            reason: Int,
        ) {
            sourceChanges++
        }

        override fun onDroppedVideoFrames(
            eventTime: AnalyticsListener.EventTime,
            droppedFrames: Int,
            elapsedMs: Long,
        ) {
            if (System.nanoTime() in start until end) videoDrops += droppedFrames
        }

        suspend fun awaitFirstFrame(
            player: Player,
            previous: Int,
        ) {
            withTimeout(5000) {
                while (firstFrames <= previous || !player.isPlaying) {
                    check(player.playerError == null)
                    delay(10)
                }
            }
        }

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
            dropped += lost
            if (duration <= 0 || budget <= 0) {
                invalid++
                return
            }
            total += duration
            if (duration > budget) late++
            frame.getMetric(FrameMetrics.GPU_DURATION).takeIf { it > 0 }?.let { gpu += it }
        }

        @Synchronized
        fun report(): String {
            check(total.isNotEmpty())
            val source =
                when {
                    material != Material.Portable -> "configured"
                    windowPaths.isNotEmpty() -> "window"
                    setupLast != null -> "setup-only"
                    else -> "unobserved"
                }
            check(source != "unobserved") { "Portable path=unknown pathSource=$source draws=$draws setupLast=none" }
            val path =
                when (material) {
                    Material.Original -> "haze-internal-unknown"
                    Material.Solid -> material.name
                    Material.Portable -> windowPaths.singleOrNull() ?: if (draws == 0) "unknown" else "mixed"
                }

            fun Set<String>.paths() = if (isEmpty()) "none" else joinToString(",")

            fun List<Long>.ms(p: Double) = if (isEmpty()) null else sorted()[ceil(size * p).toInt() - 1] / 1e6
            return "n=${total.size} lost=$dropped invalid=$invalid submitHz=${total.size * 1e9 / (end - start)} " +
                "late=$late latePct=${late * 100.0 / total.size} " +
                "p50=${total.ms(.50)} p95=${total.ms(.95)} p99=${total.ms(.99)} " +
                "gpuN=${gpu.size} gpu50=${gpu.ms(.50)} gpu95=${gpu.ms(.95)} gpu99=${gpu.ms(.99)} " +
                "displayHz=$rates lanes=$lanes path=$path draws=$draws records=$records fallback=$fallbacks " +
                "pathSource=$source setupLast=${setupLast ?: "none"} setupPaths=${setupPaths.paths()} windowPaths=${windowPaths.paths()} " +
                "first=$firstFrames same=$reused switch=$switched videoDrops=$videoDrops"
        }
    }
}

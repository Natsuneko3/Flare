package dev.dimension.flare.ui.screen.media

import android.graphics.Bitmap
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.ComposeUiFlags
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.rememberDecoratedNavEntries
import androidx.test.platform.app.InstrumentationRegistry
import coil3.imageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import dev.dimension.flare.data.model.ProxyRef
import dev.dimension.flare.data.model.appearance.GlobalAppearance
import dev.dimension.flare.ui.component.LocalGlobalAppearance
import dev.dimension.flare.ui.component.LocalMediaSharedElementCoordinator
import dev.dimension.flare.ui.component.LocalSharedTransitionScope
import dev.dimension.flare.ui.component.MediaOverlaySceneStrategy
import dev.dimension.flare.ui.component.MediaSharedElementCoordinator
import dev.dimension.flare.ui.component.MediaSharedElementKey
import dev.dimension.flare.ui.component.MediaSharedElementSourceBox
import dev.dimension.flare.data.network.ProxyNetwork
import dev.dimension.flare.ui.component.media
import dev.dimension.flare.ui.model.UiMedia
import dev.dimension.flare.ui.route.AndroidNavDisplay
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.runBlocking
import java.net.InetAddress
import java.net.ServerSocket
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File

@OptIn(ExperimentalSharedTransitionApi::class, ExperimentalComposeUiApi::class)
class MediaSharedTransitionTest {
    @get:Rule val compose = createComposeRule()

    private val originalQueries = ComposeUiFlags.isMediaQueryIntegrationEnabled
    private val file = File.createTempFile("viewer", ".png", InstrumentationRegistry.getInstrumentation().targetContext.cacheDir)
    private val host get() = compose.onNodeWithTag("host")

    private fun openViewer(original: String? = null) {
        ComposeUiFlags.isMediaQueryIntegrationEnabled = true
        val bitmap = Bitmap.createBitmap(1200, 900, Bitmap.Config.ARGB_8888).apply { eraseColor(android.graphics.Color.RED) }
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
        val uri = file.toURI().toString()
        val media = UiMedia.Image(original ?: uri, uri, null, 900f, 1200f, false, proxy = ProxyRef.Global)
        if (original != null) {
            val context = InstrumentationRegistry.getInstrumentation().targetContext
            runBlocking {
                val request = ImageRequest.Builder(context).media(requireNotNull(media.preview), ProxyNetwork.snapshot(media.proxy)).build()
                assertTrue(context.imageLoader.execute(request) is SuccessResult)
            }
        }
        val key = MediaSharedElementKey.Url(media.url)
        val coordinator = MediaSharedElementCoordinator()
        val stack = mutableStateListOf("feed")
        compose.setContent {
            SharedTransitionLayout(Modifier.size(360.dp, 400.dp).background(Color.Black).testTag("host")) {
                CompositionLocalProvider(
                    LocalGlobalAppearance provides GlobalAppearance(),
                    LocalSharedTransitionScope provides this,
                    LocalMediaSharedElementCoordinator provides coordinator,
                ) {
                    val provider = remember {
                        { route: String ->
                            val metadata = if (route == "image") MediaOverlaySceneStrategy.mediaOverlay() else emptyMap()
                            NavEntry(route, metadata = metadata) {
                                if (route == "feed") {
                                    Box(Modifier.fillMaxSize()) {
                                        MediaSharedElementSourceBox(key, RoundedCornerShape(8.dp)) {
                                            Box(Modifier.size(120.dp, 90.dp).background(Color.Green))
                                        }
                                    }
                                } else {
                                    RawMediaScreen(persistentListOf(media), 0, null, { stack.removeLast() }, {}, LocalUriHandler.current)
                                }
                            }
                        }
                    }
                    AndroidNavDisplay(
                        entries = rememberDecoratedNavEntries(stack, emptyList(), provider),
                        sceneStrategies = remember { listOf(MediaOverlaySceneStrategy(coordinator)) },
                        cornerShape = null,
                        transitionSpec = { fadeIn() togetherWith fadeOut() },
                        popTransitionSpec = { fadeIn() togetherWith fadeOut() },
                        onBack = { stack.removeLast() },
                    )
                }
            }
        }
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false
        compose.runOnIdle {
            coordinator.beginOpen(key)
            stack.add("image")
        }
        compose.mainClock.advanceTimeBy(320)
    }

    @After
    fun cleanup() {
        ComposeUiFlags.isMediaQueryIntegrationEnabled = originalQueries
        file.delete()
    }

    @Test
    fun imageStaysVisibleThroughTheEndOfTheOpeningAnimation() {
        openViewer()
        repeat(15) {
            compose.mainClock.advanceTimeByFrame()
            val pixels = host.captureToImage().toPixelMap()
            val center = pixels[pixels.width / 2, pixels.height / 2]
            assertTrue("Blank viewer on frame $it: $center", center.red > 0.7f || center.green > 0.7f)
        }
    }

    @Test
    fun cachedPreviewRemainsVisibleWhileOriginalIsPending() {
        ServerSocket(0, 2, InetAddress.getByName("127.0.0.1")).use { server ->
            server.soTimeout = 5_000
            openViewer("http://127.0.0.1:${server.localPort}/original.png")
            server.accept().use {
                compose.mainClock.advanceTimeBy(400)
                val pixels = host.captureToImage().toPixelMap()
                val preview = pixels[pixels.width / 3, pixels.height / 3]
                assertTrue("Preview lost while loading: $preview", preview.red > 0.7f)
            }
        }
    }

    @Test
    fun swipeRevealsThumbnailBeforeTheViewerLeavesTheScreen() {
        openViewer()
        compose.mainClock.advanceTimeBy(800)
        host.performTouchInput { swipeDown() }
        compose.mainClock.advanceTimeBy(64)
        val pixels = host.captureToImage().toPixelMap()
        val thumbnail = pixels[pixels.width / 6, pixels.height / 9]
        assertTrue("Missing thumbnail behind swipe: $thumbnail", thumbnail.green > 0.4f)
    }
}

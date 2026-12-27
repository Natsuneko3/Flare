package dev.dimension.flare.ui.component

import android.os.SystemClock
import android.util.Log
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.ui.ComposeUiFlags
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsConfiguration
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getAllSemanticsNodes
import androidx.compose.ui.semantics.getOrNull
import androidx.core.view.descendants
import androidx.lifecycle.Lifecycle
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.dimension.flare.R
import dev.dimension.flare.data.model.ProxyRef
import dev.dimension.flare.ui.FlareApp
import dev.dimension.flare.ui.model.UiMedia
import dev.dimension.flare.ui.route.Route
import dev.dimension.flare.ui.route.Router
import dev.dimension.flare.ui.theme.FlareTheme
import kotlinx.collections.immutable.persistentListOf
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.compose.koinInject
import java.io.File
import java.util.concurrent.FutureTask

@OptIn(ExperimentalComposeUiApi::class)
@RunWith(AndroidJUnit4::class)
class FloatingVideoPlaybackTest {
    init {
        requireDockTestTarget()
    }

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private lateinit var activity: ComponentActivity
    private val stack = TopLevelBackStack<Route>(Route.Settings.About)
    private lateinit var manager: SurfaceBindingManager

    private val previousMediaQueryFlag = ComposeUiFlags.isMediaQueryIntegrationEnabled

    @After
    fun restoreMediaQueryFlag() {
        ComposeUiFlags.isMediaQueryIntegrationEnabled = previousMediaQueryFlag
    }

    @Test
    fun realViewerAndMiniPlayerTransferTheLiveClockAndPauseIntent() {
        // Match MainActivity before creating the Compose host.
        ComposeUiFlags.isMediaQueryIntegrationEnabled = true
        ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
            scenario.onActivity { host ->
                activity = host
                host.setContent {
                    manager = koinInject()
                    FlareApp {
                        FlareTheme {
                            FloatingVideoMiniPlayerHost {
                                Router(stack.backStack, navigate = stack::add, onBack = stack::removeLast, openDrawer = {})
                            }
                        }
                    }
                }
            }
            checkPlayback(scenario)
        }
    }

    private fun checkPlayback(scenario: ActivityScenario<ComponentActivity>) {
        val first = video()
        val second = video()
        onMain { stack.add(Route.Media.RawMedia(persistentListOf(first))) }
        waitForVideo(first, playing = true)
        val player = onMain { manager.player }
        seekSlider(0.25f)
        minimize()
        waitForVideo(first, playing = true)
        click(R.string.media_mute)
        await("mute") { player.volume == 0f }
        expand(first, playing = true, minimum = 6_000, muted = true)

        minimize()
        await("preserved mute") { control(R.string.media_unmute) != null && player.volume == 0f }
        click(R.string.media_unmute)
        await("restored sound") { player.volume > 0f }
        click(R.string.media_pause)
        waitForVideo(first, playing = false)
        expand(first, playing = false, minimum = 6_000)

        // Toggle and expand before Compose can propagate the new mute intent to the binding.
        minimize()
        waitForVideo(first, playing = false)
        expand(first, playing = false, minimum = 6_000, muted = true, toggleMute = true)
        minimize()
        waitForVideo(first, playing = false, muted = true)
        expand(first, playing = false, minimum = 6_000, toggleMute = true)

        seekSlider(0.5f)
        minimize()
        waitForVideo(first, playing = false)
        onMain { assertEquals(15_000L, player.currentPosition) }
        // There is no slider on the mini-player. Seek and invoke the real
        // expand action in the same main-thread turn, before decoder callbacks.
        expand(first, playing = false, minimum = 19_250, seekMs = 19_250)
        onMain {
            assertSame(player, manager.playerFor(first))
            assertEquals(19_250L, player.currentPosition)
            player.seekTo(12_345)
        }
        // Discard the retained media source, then rebind the same route. The new
        // seek must win over the original expansion and survive asynchronous prepare.
        scenario.moveToState(Lifecycle.State.CREATED)
        await("source release") { player.mediaItemCount == 0 }
        scenario.moveToState(Lifecycle.State.RESUMED)
        waitForVideo(first, playing = false)
        onMain {
            Log.i("FlareHandoff", "rebound position=${player.currentPosition} playing=${player.playWhenReady}")
            assertEquals(12_345L, player.currentPosition)
            stack.removeLast()
        }
        await("viewer detach") { manager.playerFor(first) == null }
        onMain { stack.add(Route.Media.RawMedia(persistentListOf(second))) }
        waitForVideo(second, playing = true)
        onMain {
            assertSame(player, manager.playerFor(second))
            Log.i("FlareHandoff", "second video position=${player.currentPosition} playing=${player.playWhenReady}")
            assertTrue(player.currentPosition < 5_000)
            stack.removeLast()
        }
        await("second viewer detach") { manager.playerFor(second) == null }
    }

    private fun minimize() {
        click(R.string.media_mini_player)
        await("mini-player") {
            control(R.string.media_mini_player_expand) != null && control(R.string.media_mini_player) == null
        }
    }

    private fun expand(
        video: UiMedia.Video,
        playing: Boolean,
        minimum: Long,
        seekMs: Long? = null,
        muted: Boolean = false,
        toggleMute: Boolean = false,
    ) {
        val originalPlayer = onMain { requireNotNull(manager.playerFor(video)) }
        val started = SystemClock.elapsedRealtime()
        val before =
            onMain {
                val expand = requireNotNull(control(R.string.media_mini_player_expand))
                if (toggleMute) {
                    val toggle = requireNotNull(control(if (muted) R.string.media_mute else R.string.media_unmute))
                    check(toggle[SemanticsActions.OnClick].action?.invoke() == true)
                }
                if (seekMs != null) manager.player.seekTo(seekMs)
                val position = manager.player.currentPosition
                check(expand[SemanticsActions.OnClick].action?.invoke() == true)
                position
            }
        await("viewer") { control(R.string.media_mini_player) != null }
        waitForVideo(video, playing, muted)
        onMain {
            val handoff = requireNotNull((stack.currentKey as Route.Media.RawMedia).videoHandoff)
            assertSame(originalPlayer, manager.playerFor(video))
            assertEquals(1, originalPlayer.mediaItemCount)
            assertTrue(originalPlayer.currentTracks.isTypeSelected(C.TRACK_TYPE_AUDIO))
            val after = manager.player.currentPosition
            Log.i("FlareHandoff", "before=$before click=${handoff.positionMs} after=$after playing=${manager.player.playWhenReady}")
            assertEquals(playing, handoff.playWhenReady)
            assertEquals(muted, handoff.muted)
            assertTrue(before >= minimum)
            assertTrue(handoff.positionMs in before..(before + 100))
            val elapsed = SystemClock.elapsedRealtime() - started
            assertTrue(after in handoff.positionMs..(handoff.positionMs + elapsed + 100))
            if (!playing) assertEquals(before, after)
        }
    }

    private fun waitForVideo(
        video: UiMedia.Video,
        playing: Boolean,
        muted: Boolean = false,
    ) {
        await("ready video playing=$playing") {
            if (!::manager.isInitialized) return@await false
            val player = manager.playerFor(video)
            player != null && player.playbackState == Player.STATE_READY &&
                player.playWhenReady == playing && player.isPlaying == playing && (player.volume == 0f) == muted
        }
    }

    // Keep the app's real main looper: the slider updates every frame and
    // Media3 listeners must be removed on the same thread that attached them.
    private fun control(label: Int): SemanticsConfiguration? {
        val description = activity.getString(label)
        val views = (activity.window.decorView as ViewGroup).descendants
        return views
            .filterIsInstance<RootForTest>()
            .flatMap { it.semanticsOwner.getAllSemanticsNodes(mergingEnabled = true) }
            .map { it.config }
            .firstOrNull { it.getOrNull(SemanticsProperties.ContentDescription)?.contains(description) == true }
    }

    private fun click(label: Int) {
        await(activity.getString(label)) { control(label)?.getOrNull(SemanticsActions.OnClick)?.action?.invoke() == true }
    }

    private fun seekSlider(fraction: Float) {
        await("seek slider") {
            control(R.string.media_playback_position)?.getOrNull(SemanticsActions.SetProgress)?.action?.invoke(fraction) == true
        }
    }

    private fun await(
        description: String,
        condition: () -> Boolean,
    ) {
        val deadline = SystemClock.elapsedRealtime() + 20_000
        while (!onMain(condition)) {
            check(SystemClock.elapsedRealtime() < deadline) { "Timed out waiting for $description" }
            SystemClock.sleep(30)
        }
    }

    private fun <T> onMain(action: () -> T): T {
        val task = FutureTask(action)
        instrumentation.runOnMainSync(task)
        return task.get()
    }

    private fun video(): UiMedia.Video {
        val file = File.createTempFile("handoff", ".mp4", instrumentation.targetContext.cacheDir)
        val assets = instrumentation.context.assets
        assets.open("handoff.mp4").use { input -> file.outputStream().use(input::copyTo) }
        return UiMedia.Video(
            url = file.toURI().toString(),
            thumbnailUrl = "",
            description = null,
            height = 144f,
            width = 256f,
            proxy = ProxyRef.System,
        )
    }
}

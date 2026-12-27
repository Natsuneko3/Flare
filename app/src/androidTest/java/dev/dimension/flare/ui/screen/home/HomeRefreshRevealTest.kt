package dev.dimension.flare.ui.screen.home

import android.animation.ValueAnimator
import android.util.Log
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import androidx.paging.LoadState
import dev.dimension.flare.ui.component.LocalRefreshWaveHost
import dev.dimension.flare.ui.component.RefreshContainer
import dev.dimension.flare.ui.component.RefreshWaveController
import dev.dimension.flare.ui.component.RefreshWaveHost
import dev.dimension.flare.ui.component.SnapTimelineToTopOnRefreshEffect
import dev.dimension.flare.ui.component.rememberTimelineRefreshTopTracker
import dev.dimension.flare.ui.component.requireDockTestTarget
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class HomeRefreshRevealTest {
    init {
        requireDockTestTarget()
    }

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun delayedPrependRevealsOnlyTheTopAndKeepsTheOldGridScrollable() {
        val grid = LazyStaggeredGridState(4_000, 31)
        val registry = HomeRefreshRegistry()
        val response = CompletableDeferred<Unit>()
        val frames = mutableListOf<Pair<Int, Int>>()
        val waves = mutableSetOf<RefreshWaveController.Wave>()
        var requests = 0
        var commits = 0
        var loading by mutableStateOf(false)
        var updated by mutableStateOf(false)
        lateinit var host: RefreshWaveController
        compose.setContent {
            RefreshWaveHost {
                val waveHost = checkNotNull(LocalRefreshWaveHost.current)
                SideEffect { host = waveHost }
                val scope = rememberCoroutineScope()
                val coordinator = remember { HomeButtonRefreshCoordinator<String>(scope) }
                CompositionLocalProvider(LocalHomeRefreshRegistry provides registry) {
                    RegisterHomeRefreshCallback(
                        isRefreshing = coordinator.isBusy(loading),
                        onRefresh = {
                            coordinator.trigger(
                                sourceKey = "home",
                                grid = grid,
                                currentSourceKey = { "home" },
                                isVisible = { true },
                                isTimelineRefreshing = { loading },
                                executeRefresh = {
                                    requests++
                                    loading = true
                                    response.await()
                                    loading = false
                                    awaitHomeRefreshResult(
                                        previousHead = "old",
                                        head = { if (updated) "new" else "old" },
                                        loadState = { if (loading) LoadState.Loading else LoadState.NotLoading(false) },
                                    )
                                },
                            )
                        },
                    )
                }
                coordinator.CommitRefreshAtTop(grid) { commits++ }
                SnapTimelineToTopOnRefreshEffect(
                    lazyListState = grid,
                    isRefreshing = loading,
                    headItemKey = if (updated) "new" else "old",
                    tracker = rememberTimelineRefreshTopTracker(),
                    suppressSnap = coordinator.suppressInstantSnap,
                )
                Box(Modifier.fillMaxSize().testTag("screen")) {
                    RefreshContainer(
                        isRefreshing = coordinator.isRefreshing || loading,
                        onRefresh = {},
                        programmaticReveal = coordinator.reveal,
                        content = {
                            val fresh = updated && !coordinator.isRefreshing
                            LazyVerticalStaggeredGrid(
                                columns = StaggeredGridCells.Fixed(1),
                                state = grid,
                                modifier =
                                    Modifier.fillMaxSize().testTag("feed").drawWithContent {
                                        if (fresh) {
                                            frames.add(grid.firstVisibleItemIndex to grid.firstVisibleItemScrollOffset)
                                        }
                                        drawContent()
                                    },
                            ) {
                                val prepend = if (fresh) 100 else 0
                                items(6_000 + prepend, key = { it - prepend }) { index ->
                                    val color =
                                        when {
                                            fresh && index < 100 -> Color.Green
                                            fresh -> Color.Magenta
                                            index < 100 -> Color.Yellow
                                            else -> Color.Blue
                                        }
                                    Box(Modifier.fillMaxWidth().height(96.dp).background(color))
                                }
                            }
                        },
                    )
                    Box(
                        Modifier
                            .align(Alignment.BottomEnd)
                            .size(56.dp)
                            .testTag("refresh")
                            .clickable { registry.refresh() },
                    )
                }
            }
        }
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false
        val button = compose.onNodeWithTag("refresh")
        button.performClick()
        compose.mainClock.advanceTimeBy(200)
        compose.runOnIdle { assertEquals(4_000 to 31, grid.firstVisibleItemIndex to grid.firstVisibleItemScrollOffset) }
        button.performClick()
        compose.onNodeWithTag("feed").performTouchInput { swipeUp(durationMillis = 700) }
        compose.mainClock.advanceTimeBy(1_200)
        compose.runOnIdle {
            assertTrue(grid.firstVisibleItemIndex > 4_000)
            assertEquals(1, requests)
            Log.i("FlareRefresh", "loading index=${grid.firstVisibleItemIndex} requests=$requests")
            response.complete(Unit)
        }
        compose.mainClock.advanceTimeBy(160)
        compose.runOnIdle {
            assertTrue(grid.firstVisibleItemIndex > 4_000)
            assertEquals(0, commits)
            updated = true
        }
        var mixed = false
        repeat(100) {
            compose.mainClock.advanceTimeBy(48)
            val seconds =
                compose.runOnIdle {
                    host.active?.let { wave ->
                        waves.add(wave)
                        wave.seconds.value
                    }
                }
            if (!mixed && seconds != null && seconds in 0.55f..1.1f) {
                val pixels = compose.onNodeWithTag("screen").captureToImage().toPixelMap()
                val above = pixels[pixels.width / 2, pixels.height / 6]
                val below = pixels[pixels.width / 2, pixels.height * 5 / 6]
                Log.i("FlareRefresh", "wave seconds=$seconds upper=$above lower=$below")
                mixed = above.green > 0.8f && above.blue < 0.2f && below.blue > 0.8f && below.green < 0.2f
            }
        }
        compose.runOnIdle {
            Log.i("FlareRefresh", "first=${frames.firstOrNull()} all=${frames.toSet()} waves=${waves.size} mixed=$mixed")
            assertEquals(1, commits)
            assertTrue(frames.isNotEmpty())
            assertEquals(0 to 0, frames.first())
            assertEquals(setOf(0 to 0), frames.toSet())
            assertEquals(-100, grid.layoutInfo.visibleItemsInfo[0].key)
            assertEquals(0 to 0, grid.firstVisibleItemIndex to grid.firstVisibleItemScrollOffset)
            if (ValueAnimator.areAnimatorsEnabled()) {
                assertEquals(1, waves.size)
                assertTrue("Expected new green cards above old blue cards during the wave", mixed)
            } else {
                assertTrue(waves.isEmpty())
            }
        }
    }
}

package dev.dimension.flare.ui.screen.home

import android.util.Log
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Text
import androidx.compose.material3.adaptive.navigationsuite.ExperimentalMaterial3AdaptiveNavigationSuiteApi
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteType
import androidx.compose.material3.rememberWideNavigationRailState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.ComposeUiFlags
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.paging.LoadState
import androidx.test.platform.app.InstrumentationRegistry
import dev.dimension.flare.R
import dev.dimension.flare.ui.FlareApp
import dev.dimension.flare.ui.component.NavigationSuiteScaffold2
import dev.dimension.flare.ui.component.RefreshContainer
import dev.dimension.flare.ui.component.RefreshWaveHost
import dev.dimension.flare.ui.component.requireDockTestTarget
import dev.dimension.flare.ui.route.Route
import dev.dimension.flare.ui.theme.FlareTheme
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource

@OptIn(
    ExperimentalMaterial3AdaptiveNavigationSuiteApi::class,
    ExperimentalMaterial3ExpressiveApi::class,
    ExperimentalComposeUiApi::class,
)
class HomeRefreshFailureTest {
    init {
        requireDockTestTarget()
    }

    // Match MainActivity before the Compose rule launches the host.
    @get:Rule(order = 0)
    val mediaQueries: ExternalResource =
        object : ExternalResource() {
            private val previous = ComposeUiFlags.isMediaQueryIntegrationEnabled

            override fun before() {
                ComposeUiFlags.isMediaQueryIntegrationEnabled = true
            }

            override fun after() {
                ComposeUiFlags.isMediaQueryIntegrationEnabled = previous
            }
        }

    @get:Rule(order = 1)
    val compose = createComposeRule()

    @Test
    fun failedRefreshKeepsReadingPositionAndBothBottomActionsUsable() {
        val grid = LazyStaggeredGridState(4_000, 31)
        val registry = HomeRefreshRegistry()
        val response = CompletableDeferred<Unit>()
        var requests = 0
        var destination: Route? = null
        var commits = 0
        compose.setContent {
            FlareApp {
                FlareTheme {
                    val scope = rememberCoroutineScope()
                    val coordinator = remember { HomeButtonRefreshCoordinator<String>(scope) }
                    CompositionLocalProvider(LocalHomeRefreshRegistry provides registry) {
                        RegisterHomeRefreshCallback(
                            isRefreshing = coordinator.isBusy(false),
                            onRefresh = {
                                coordinator.trigger(
                                    sourceKey = "home",
                                    currentSourceKey = { "home" },
                                    isVisible = { true },
                                    isTimelineRefreshing = { false },
                                    grid = grid,
                                    executeRefresh = {
                                        requests++
                                        response.await()
                                        awaitHomeRefreshResult("old", { "old" }) {
                                            LoadState.Error(IllegalStateException("offline"))
                                        }
                                    },
                                )
                            },
                        )
                    }
                    coordinator.CommitRefreshAtTop(grid) { commits++ }
                    NavigationSuiteScaffold2(
                        wideNavigationRailState = rememberWideNavigationRailState(),
                        layoutType = NavigationSuiteType.NavigationBar,
                        navigationSuiteItems = {
                            item(selected = true, onClick = {}, icon = { Text("Home") })
                            composeMenuItem { destination = it }
                        },
                        secondaryItems = {},
                        showFab = registry.hasTarget,
                        isFabRefreshing = registry.isRefreshing,
                        onFabClicked = registry::refresh,
                    ) {
                        RefreshWaveHost {
                            RefreshContainer(
                                isRefreshing = coordinator.isRefreshing,
                                refreshWaveEnabled = !coordinator.skipWave,
                                programmaticReveal = coordinator.reveal,
                                onRefresh = {},
                                content = {
                                    LazyVerticalStaggeredGrid(
                                        columns = StaggeredGridCells.Fixed(1),
                                        state = grid,
                                        modifier = Modifier.fillMaxSize(),
                                    ) {
                                        items(6_000) { Box(Modifier.height(96.dp)) { Text("Card $it") } }
                                    }
                                },
                            )
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val refresh = compose.onNodeWithContentDescription(context.getString(R.string.refresh))
        val post = compose.onNodeWithContentDescription(context.getString(R.string.compose_title))
        val screen = compose.onRoot().fetchSemanticsNode().boundsInRoot
        val button = refresh.fetchSemanticsNode().boundsInRoot
        assertTrue(button.center.x > screen.center.x && button.center.y > screen.center.y)
        val postButton = post.fetchSemanticsNode().boundsInRoot
        assertTrue(postButton.center.x < button.center.x)
        compose.mainClock.autoAdvance = false
        refresh.performClick()
        compose.mainClock.advanceTimeBy(300)
        refresh.performClick()
        compose.runOnIdle {
            assertEquals(1, requests)
            assertTrue(registry.isRefreshing)
            response.complete(Unit)
        }
        compose.mainClock.advanceTimeBy(2_000)
        compose.runOnIdle {
            assertTrue(!registry.isRefreshing)
            assertEquals(4_000 to 31, grid.firstVisibleItemIndex to grid.firstVisibleItemScrollOffset)
            assertEquals(0, commits)
        }
        refresh.performClick()
        compose.mainClock.advanceTimeBy(500)
        post.performClick()
        compose.runOnIdle {
            assertEquals(2, requests)
            assertEquals(Route.Compose.New, destination)
            assertEquals(0, commits)
            Log.i("FlareRefresh", "offline grid=4000+31 duplicate blocked retry ok compose route ok refresh=$button")
        }
    }
}

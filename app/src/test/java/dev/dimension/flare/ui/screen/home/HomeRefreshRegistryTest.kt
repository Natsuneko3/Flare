package dev.dimension.flare.ui.screen.home

import androidx.compose.ui.unit.Constraints
import androidx.paging.LoadState
import dev.dimension.flare.common.PagingItems
import dev.dimension.flare.common.PagingState
import dev.dimension.flare.common.refreshLoadState
import dev.dimension.flare.common.toPagingState
import dev.dimension.flare.ui.component.calculateFloatingBottomBarItemMaxWidths
import dev.dimension.flare.ui.model.UiState
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
class HomeRefreshRegistryTest {
    @Test
    fun refresh_invokesActiveTargetAndBlocksDuplicateTriggerWhileRefreshing() {
        val registry = HomeRefreshRegistry()
        assertFalse(registry.hasTarget)
        assertFalse(registry.isRefreshing)

        var triggerCount = 0
        lateinit var target: HomeRefreshTarget
        target =
            HomeRefreshTarget(
                onRefresh = {
                    triggerCount += 1
                    target.isRefreshing = true
                },
            )
        registry.register(target)
        assertTrue(registry.hasTarget)
        assertFalse(registry.isRefreshing)

        registry.refresh()
        assertEquals(1, triggerCount)
        assertTrue(registry.isRefreshing)

        registry.refresh()
        assertEquals(1, triggerCount)

        target.isRefreshing = false
        assertFalse(registry.isRefreshing)

        registry.refresh()
        assertEquals(2, triggerCount)

        registry.unregister(target)
        assertFalse(registry.hasTarget)
    }

    @Test
    fun refresh_supportsSwitchingActiveTimelineTarget() {
        val registry = HomeRefreshRegistry()
        var firstCalls = 0
        var secondCalls = 0
        val first = HomeRefreshTarget(onRefresh = { firstCalls += 1 })
        val second = HomeRefreshTarget(onRefresh = { secondCalls += 1 })

        registry.register(first)
        registry.refresh()
        assertEquals(1, firstCalls)
        assertEquals(0, secondCalls)

        registry.unregister(first)
        registry.register(second)
        registry.refresh()
        assertEquals(1, firstCalls)
        assertEquals(1, secondCalls)
    }

    @Test
    fun buttonRefresh_staysInPlaceOnClickAndAnimatesToTopOnlyAfterRefreshCompletes() =
        runTest {
            val coordinator = HomeButtonRefreshCoordinator<String>(this)
            val registry = HomeRefreshRegistry()
            val armGate = CompletableDeferred<Unit>()
            val refreshGate = CompletableDeferred<Unit>()
            var scrollIndex = 14
            var timelineRefreshing = false
            var changeLogDismissed = 0
            var refreshCalls = 0
            var preparedForScroll = 0
            var animatedScrollCalls = 0
            val events = mutableListOf<String>()

            lateinit var target: HomeRefreshTarget

            fun syncTargetState() {
                target.isRefreshing = timelineRefreshing || coordinator.isRefreshing
            }

            target =
                HomeRefreshTarget(
                    onRefresh = {
                        coordinator.trigger(
                            sourceKey = "tab-home",
                            currentSourceKey = { "tab-home" },
                            isVisible = { true },
                            isTimelineRefreshing = { timelineRefreshing },
                            onDismissChangeLog = {
                                changeLogDismissed += 1
                                events += "dismiss_changelog"
                            },
                            armProgrammaticWave = {
                                events += "arm_wave"
                                armGate.await()
                            },
                            executeRefresh = {
                                refreshCalls += 1
                                timelineRefreshing = true
                                coordinator.onTimelineRefreshingChanged(true)
                                syncTargetState()
                                events += "refresh_started"
                                refreshGate.await()
                                timelineRefreshing = false
                                coordinator.onTimelineRefreshingChanged(false)
                                syncTargetState()
                                events += "refresh_completed"
                                HomeButtonRefreshResult.Completed
                            },
                            prepareForScrollToTop = {
                                preparedForScroll += 1
                                events += "prepare_scroll"
                            },
                            animateScrollToTop = {
                                animatedScrollCalls += 1
                                scrollIndex = 0
                                events += "animate_scroll_to_top"
                            },
                        )
                        syncTargetState()
                    },
                    onCancelPending = {
                        coordinator.cancelPending(isTimelineCurrentlyRefreshing = timelineRefreshing)
                        syncTargetState()
                    },
                )
            registry.register(target)

            // Click refresh FAB: must NOT jump or scroll to top immediately.
            registry.refresh()
            assertEquals(14, scrollIndex)
            assertEquals(0, animatedScrollCalls)
            assertEquals(1, changeLogDismissed)
            assertTrue(registry.isRefreshing)
            assertTrue(coordinator.hasPendingScrollToTop)
            assertTrue(coordinator.suppressInstantSnap)

            // Enter programmatic wave arming window: still at current scroll position.
            runCurrent()
            assertTrue(coordinator.isProgrammaticWaveArming)
            assertEquals(14, scrollIndex)
            assertEquals(0, animatedScrollCalls)

            // Start actual timeline refresh: still at current scroll position while refreshing.
            armGate.complete(Unit)
            runCurrent()
            assertFalse(coordinator.isProgrammaticWaveArming)
            assertEquals(1, refreshCalls)
            assertTrue(timelineRefreshing)
            assertEquals(14, scrollIndex)
            assertEquals(0, animatedScrollCalls)
            assertTrue(coordinator.suppressInstantSnap)

            // Complete timeline refresh: only now should smooth animated scroll-to-top run.
            refreshGate.complete(Unit)
            runCurrent()
            assertFalse(coordinator.isRefreshing)
            syncTargetState()
            assertEquals(1, preparedForScroll)
            assertEquals(1, animatedScrollCalls)
            assertEquals(0, scrollIndex)
            assertFalse(registry.isRefreshing)
            assertFalse(coordinator.hasPendingScrollToTop)
            assertFalse(coordinator.isAnimatingScrollToTop)
            assertFalse(coordinator.suppressInstantSnap)
            assertFalse(coordinator.isBusy(timelineRefreshing))
            assertEquals(
                listOf(
                    "dismiss_changelog",
                    "arm_wave",
                    "refresh_started",
                    "refresh_completed",
                    "prepare_scroll",
                    "animate_scroll_to_top",
                ),
                events,
            )
        }

    @Test
    fun buttonRefresh_handlesFastSynchronousRefreshWithoutSamplingLoadingState() =
        runTest {
            val coordinator = HomeButtonRefreshCoordinator<String>(this)
            var scrollIndex = 9
            var waveArmed = false
            var refreshExecuted = false
            var animatedScrollCalls = 0

            val accepted =
                coordinator.trigger(
                    sourceKey = "tab-fast",
                    currentSourceKey = { "tab-fast" },
                    isVisible = { true },
                    isTimelineRefreshing = { false },
                    armProgrammaticWave = { waveArmed = true },
                    executeRefresh = {
                        refreshExecuted = true
                        val refreshState: LoadState = LoadState.NotLoading(endOfPaginationReached = false)
                        if (refreshState is LoadState.Error) {
                            HomeButtonRefreshResult.Failed
                        } else {
                            HomeButtonRefreshResult.Completed
                        }
                    },
                    animateScrollToTop = {
                        // Must still be at index 9 until refresh has finished.
                        assertTrue(waveArmed)
                        assertTrue(refreshExecuted)
                        assertEquals(9, scrollIndex)
                        animatedScrollCalls += 1
                        scrollIndex = 0
                    },
                )

            assertTrue(accepted)
            // Before coroutine body runs, click itself never mutates scrollIndex.
            assertEquals(9, scrollIndex)
            assertEquals(0, animatedScrollCalls)

            runCurrent()
            assertEquals(1, animatedScrollCalls)
            assertEquals(0, scrollIndex)
            assertFalse(coordinator.hasPendingScrollToTop)
            assertFalse(coordinator.isBusy(false))
        }

    @Test
    fun buttonRefresh_blocksReentrancyAcrossWaveArmingLoadingAndScrollAnimation() =
        runTest {
            val coordinator = HomeButtonRefreshCoordinator<String>(this)
            val armGate = CompletableDeferred<Unit>()
            val refreshGate = CompletableDeferred<Unit>()
            val scrollGate = CompletableDeferred<Unit>()
            var timelineRefreshing = false
            var refreshCount = 0
            var animateScrollCount = 0

            fun tryTrigger(): Boolean =
                coordinator.trigger(
                    sourceKey = "tab-1",
                    currentSourceKey = { "tab-1" },
                    isVisible = { true },
                    isTimelineRefreshing = { timelineRefreshing },
                    armProgrammaticWave = { armGate.await() },
                    executeRefresh = {
                        refreshCount += 1
                        timelineRefreshing = true
                        coordinator.onTimelineRefreshingChanged(true)
                        refreshGate.await()
                        timelineRefreshing = false
                        coordinator.onTimelineRefreshingChanged(false)
                        HomeButtonRefreshResult.Completed
                    },
                    animateScrollToTop = {
                        animateScrollCount += 1
                        scrollGate.await()
                    },
                )

            assertTrue(tryTrigger())
            // Immediate synchronous double-tap before coroutine dispatch is blocked.
            assertFalse(tryTrigger())

            // Duplicate tap during programmatic wave pre-warm window is blocked.
            runCurrent()
            assertTrue(coordinator.isProgrammaticWaveArming)
            assertFalse(tryTrigger())
            assertEquals(0, refreshCount)

            // Duplicate tap during active refresh is blocked.
            armGate.complete(Unit)
            runCurrent()
            assertEquals(1, refreshCount)
            assertFalse(tryTrigger())

            // Duplicate tap while post-refresh smooth scroll animation is still running is blocked.
            refreshGate.complete(Unit)
            runCurrent()
            assertTrue(coordinator.isAnimatingScrollToTop)
            assertEquals(1, animateScrollCount)
            assertFalse(tryTrigger())

            // Once scroll animation completes, state is completely unlocked for the next refresh.
            scrollGate.complete(Unit)
            runCurrent()
            assertFalse(coordinator.isAnimatingScrollToTop)
            assertFalse(coordinator.isBusy(timelineRefreshing))

            assertTrue(tryTrigger())
            runCurrent()
            assertEquals(2, refreshCount)
            assertEquals(2, animateScrollCount)
        }

    @Test
    fun buttonRefresh_cleansUpPendingAndSkipsScrollOnLoadStateErrorOrException() =
        runTest {
            val coordinator = HomeButtonRefreshCoordinator<String>(this)
            var scrollIndex = 22
            var animateScrollCount = 0

            // 1. Paging3 LoadState.Error outcome must not scroll to top and must reset pending state.
            val errorPagingState: PagingState<String> =
                UiState.Error<PagingItems<String>>(IOException("offline")).toPagingState()
            assertTrue(errorPagingState.refreshLoadState is LoadState.Error)

            assertTrue(
                coordinator.trigger(
                    sourceKey = "tab-err",
                    currentSourceKey = { "tab-err" },
                    isVisible = { true },
                    isTimelineRefreshing = { false },
                    executeRefresh = {
                        if (errorPagingState.refreshLoadState is LoadState.Error) {
                            HomeButtonRefreshResult.Failed
                        } else {
                            HomeButtonRefreshResult.Completed
                        }
                    },
                    animateScrollToTop = {
                        animateScrollCount += 1
                        scrollIndex = 0
                    },
                ),
            )
            runCurrent()
            assertEquals(0, animateScrollCount)
            assertEquals(22, scrollIndex)
            assertFalse(coordinator.hasPendingScrollToTop)
            assertFalse(coordinator.isBusy(false))
            assertFalse(coordinator.suppressInstantSnap)

            // 2. Unexpected thrown exception during refresh must also clean up without locking state.
            assertTrue(
                coordinator.trigger(
                    sourceKey = "tab-err",
                    currentSourceKey = { "tab-err" },
                    isVisible = { true },
                    isTimelineRefreshing = { false },
                    executeRefresh = {
                        throw IllegalStateException("network failure")
                    },
                    animateScrollToTop = {
                        animateScrollCount += 1
                        scrollIndex = 0
                    },
                ),
            )
            runCurrent()
            assertEquals(0, animateScrollCount)
            assertEquals(22, scrollIndex)
            assertFalse(coordinator.hasPendingScrollToTop)
            assertFalse(coordinator.isBusy(false))

            // 3. Subsequent healthy refresh still works and animates to top.
            assertTrue(
                coordinator.trigger(
                    sourceKey = "tab-err",
                    currentSourceKey = { "tab-err" },
                    isVisible = { true },
                    isTimelineRefreshing = { false },
                    executeRefresh = { HomeButtonRefreshResult.Completed },
                    animateScrollToTop = {
                        animateScrollCount += 1
                        scrollIndex = 0
                    },
                ),
            )
            runCurrent()
            assertEquals(1, animateScrollCount)
            assertEquals(0, scrollIndex)
        }

    @Test
    fun buttonRefresh_cleansUpOnTabSwitchRouteExitOrScopeCancelWithoutRetroactiveJump() =
        runTest {
            val coordinatorA = HomeButtonRefreshCoordinator<String>(this)
            val registry = HomeRefreshRegistry()
            val refreshGateA = CompletableDeferred<Unit>()
            var visibleA = true
            var timelineRefreshingA = false
            var scrollIndexA = 18
            var animatedScrollCallsA = 0

            lateinit var targetA: HomeRefreshTarget

            fun syncTargetA() {
                targetA.isRefreshing = timelineRefreshingA || coordinatorA.isRefreshing
            }

            targetA =
                HomeRefreshTarget(
                    onRefresh = {
                        coordinatorA.trigger(
                            sourceKey = "tab-a",
                            currentSourceKey = { "tab-a" },
                            isVisible = { visibleA },
                            isTimelineRefreshing = { timelineRefreshingA },
                            executeRefresh = {
                                timelineRefreshingA = true
                                coordinatorA.onTimelineRefreshingChanged(true)
                                syncTargetA()
                                refreshGateA.await()
                                timelineRefreshingA = false
                                coordinatorA.onTimelineRefreshingChanged(false)
                                syncTargetA()
                                HomeButtonRefreshResult.Completed
                            },
                            animateScrollToTop = {
                                animatedScrollCallsA += 1
                                scrollIndexA = 0
                            },
                        )
                        syncTargetA()
                    },
                    onCancelPending = {
                        coordinatorA.cancelPending(isTimelineCurrentlyRefreshing = timelineRefreshingA)
                        syncTargetA()
                    },
                )

            registry.register(targetA)
            registry.refresh()
            runCurrent()
            assertTrue(timelineRefreshingA)
            assertTrue(coordinatorA.hasPendingScrollToTop)
            assertEquals(18, scrollIndexA)

            // User switches away from Tab A (unregistering targetA) while background refresh is still running.
            visibleA = false
            registry.unregister(targetA)
            assertFalse(coordinatorA.hasPendingScrollToTop)
            assertFalse(coordinatorA.isRefreshing)
            // Keep instant-snap suppressed until the abandoned background refresh cycle ends.
            assertTrue(coordinatorA.suppressInstantSnap)

            // User switches back to Tab A BEFORE background refresh finishes, then background refresh finishes.
            visibleA = true
            registry.register(targetA)
            timelineRefreshingA = false
            coordinatorA.onTimelineRefreshingChanged(false)
            syncTargetA()
            refreshGateA.complete(Unit)
            runCurrent()

            // Must NOT retroactively animate or snap to top on Tab A.
            assertEquals(0, animatedScrollCallsA)
            assertEquals(18, scrollIndexA)
            assertFalse(coordinatorA.hasPendingScrollToTop)
            assertFalse(coordinatorA.suppressInstantSnap)
            assertFalse(coordinatorA.isBusy(timelineRefreshingA))

            // Leaving Route.Home (registry.cancelPending) during a new refresh also cancels pending scroll cleanly.
            val refreshGateHomeExit = CompletableDeferred<Unit>()
            targetA.onRefresh = {
                coordinatorA.trigger(
                    sourceKey = "tab-a",
                    currentSourceKey = { "tab-a" },
                    isVisible = { visibleA },
                    isTimelineRefreshing = { timelineRefreshingA },
                    executeRefresh = {
                        refreshGateHomeExit.await()
                        HomeButtonRefreshResult.Completed
                    },
                    animateScrollToTop = {
                        animatedScrollCallsA += 1
                        scrollIndexA = 0
                    },
                )
                syncTargetA()
            }
            registry.refresh()
            runCurrent()
            assertTrue(coordinatorA.hasPendingScrollToTop)

            registry.cancelPending()
            refreshGateHomeExit.complete(Unit)
            runCurrent()
            assertEquals(0, animatedScrollCallsA)
            assertEquals(18, scrollIndexA)
            assertFalse(coordinatorA.hasPendingScrollToTop)
            assertFalse(registry.isRefreshing)

            // Coroutine scope cancellation also leaves clean state.
            val childScope = TestScope(StandardTestDispatcher(testScheduler))
            val childCoordinator = HomeButtonRefreshCoordinator<String>(childScope)
            val neverCompletes = CompletableDeferred<Unit>()
            assertTrue(
                childCoordinator.trigger(
                    sourceKey = "tab-child",
                    currentSourceKey = { "tab-child" },
                    isVisible = { true },
                    isTimelineRefreshing = { false },
                    executeRefresh = {
                        neverCompletes.await()
                        HomeButtonRefreshResult.Completed
                    },
                    animateScrollToTop = {
                        animatedScrollCallsA += 1
                    },
                ),
            )
            childScope.runCurrent()
            assertTrue(childCoordinator.hasPendingScrollToTop)
            childScope.cancel()
            childScope.runCurrent()
            assertFalse(childCoordinator.hasPendingScrollToTop)
            assertFalse(childCoordinator.isRefreshing)
            assertEquals(0, animatedScrollCallsA)
        }

    @Test
    fun externalPullToRefresh_clearsPendingAndDoesNotSuppressPullSnap() =
        runTest {
            val coordinator = HomeButtonRefreshCoordinator<String>(this)
            val gate = CompletableDeferred<Unit>()
            var animatedScrollCalls = 0

            coordinator.trigger(
                sourceKey = "tab-pull",
                currentSourceKey = { "tab-pull" },
                isVisible = { true },
                isTimelineRefreshing = { false },
                executeRefresh = {
                    gate.await()
                    HomeButtonRefreshResult.Completed
                },
                animateScrollToTop = { animatedScrollCalls += 1 },
            )
            runCurrent()
            assertTrue(coordinator.hasPendingScrollToTop)

            coordinator.onExternalRefreshStarted()
            gate.complete(Unit)
            runCurrent()

            assertEquals(0, animatedScrollCalls)
            assertFalse(coordinator.hasPendingScrollToTop)
            assertFalse(coordinator.suppressInstantSnap)
            assertFalse(coordinator.isBusy(false))
        }

    @Test
    fun floatingBottomBarWidths_returnsNullWhenNaturalItemsFit() {
        val capped =
            calculateFloatingBottomBarItemMaxWidths(
                intrinsicWidths = listOf(64, 64, 64, 64),
                availableWidth = 292,
                spacingPx = 4,
            )
        assertNull(capped)
        assertNull(
            calculateFloatingBottomBarItemMaxWidths(
                intrinsicWidths = listOf(64, 64, 64, 64),
                availableWidth = Constraints.Infinity,
                spacingPx = 4,
            ),
        )
    }

    @Test
    fun floatingBottomBarWidths_capsItemsWithoutOverflowOnNarrowWidth() {
        val capped =
            calculateFloatingBottomBarItemMaxWidths(
                intrinsicWidths = listOf(64, 120, 64, 64),
                availableWidth = 260,
                spacingPx = 4,
            )
        assertEquals(listOf(62, 62, 62, 62), capped)
        val total = requireNotNull(capped).sum() + 4 * 3
        assertEquals(260, total)
    }

    @Test
    fun floatingBottomBarWidths_preservesCompactItemsAndHandlesTinyBudget() {
        val capped =
            calculateFloatingBottomBarItemMaxWidths(
                intrinsicWidths = listOf(48, 120, 52, 50),
                availableWidth = 248,
                spacingPx = 4,
            )
        assertEquals(listOf(48, 86, 52, 50), capped)
        assertEquals(248, requireNotNull(capped).sum() + 4 * 3)

        val tiny =
            calculateFloatingBottomBarItemMaxWidths(
                intrinsicWidths = listOf(56, 76, 56, 56),
                availableWidth = 8,
                spacingPx = 4,
            )
        assertEquals(listOf(0, 0, 0, 0), tiny)
    }
}

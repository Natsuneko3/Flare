package dev.dimension.flare.ui.screen.home

import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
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
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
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
    fun buttonRefresh_staysInPlaceOnClickAndRevealsTopOnlyAfterRefreshCompletes() =
        runTest {
            val coordinator = HomeButtonRefreshCoordinator<String>(this)
            val registry = HomeRefreshRegistry()
            val armGate = CompletableDeferred<Unit>()
            val refreshGate = CompletableDeferred<Unit>()
            var scrollIndex = 14
            var timelineRefreshing = false
            var refreshCalls = 0
            var revealCalls = 0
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
                            revealAtTop = {
                                revealCalls += 1
                                scrollIndex = 0
                                events += "reveal_at_top"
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
            assertEquals(0, revealCalls)
            assertTrue(registry.isRefreshing)
            assertTrue(coordinator.isRefreshing)
            assertTrue(coordinator.suppressInstantSnap)

            // Enter programmatic wave arming window: still at current scroll position.
            runCurrent()
            assertTrue(coordinator.isRefreshing)
            assertEquals(14, scrollIndex)
            assertEquals(0, revealCalls)

            // Start actual timeline refresh: still at current scroll position while refreshing.
            armGate.complete(Unit)
            runCurrent()
            assertTrue(coordinator.isRefreshing)
            assertEquals(1, refreshCalls)
            assertTrue(timelineRefreshing)
            assertEquals(14, scrollIndex)
            assertEquals(0, revealCalls)
            assertTrue(coordinator.suppressInstantSnap)

            // Swiping through the old cards while waiting must not affect completion.
            scrollIndex = 4_096
            registry.refresh()
            assertEquals(4_096, scrollIndex)
            assertEquals(1, refreshCalls)

            // Complete timeline refresh: only now should content reveal run.
            refreshGate.complete(Unit)
            runCurrent()
            syncTargetState()
            assertEquals(1, revealCalls)
            assertEquals(0, scrollIndex)
            assertFalse(registry.isRefreshing)
            assertFalse(coordinator.isRefreshing)
            assertFalse(coordinator.isRevealing)
            assertFalse(coordinator.suppressInstantSnap)
            assertFalse(coordinator.isBusy(timelineRefreshing))
            assertEquals(
                listOf(
                    "arm_wave",
                    "refresh_started",
                    "refresh_completed",
                    "reveal_at_top",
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
            var revealCalls = 0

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
                    revealAtTop = {
                        // Must still be at index 9 until refresh has finished.
                        assertTrue(waveArmed)
                        assertTrue(refreshExecuted)
                        assertEquals(9, scrollIndex)
                        revealCalls += 1
                        scrollIndex = 0
                    },
                )

            assertTrue(accepted)
            // Before coroutine body runs, click itself never mutates scrollIndex.
            assertEquals(9, scrollIndex)
            assertEquals(0, revealCalls)

            runCurrent()
            assertEquals(1, revealCalls)
            assertEquals(0, scrollIndex)
            assertFalse(coordinator.isRefreshing)
            assertFalse(coordinator.isBusy(false))
        }

    @Test
    fun buttonRefresh_blocksReentrancyAcrossWaveArmingLoadingAndReveal() =
        runTest {
            val coordinator = HomeButtonRefreshCoordinator<String>(this)
            val armGate = CompletableDeferred<Unit>()
            val refreshGate = CompletableDeferred<Unit>()
            val revealGate = CompletableDeferred<Unit>()
            var timelineRefreshing = false
            var refreshCount = 0
            var revealCount = 0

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
                    revealAtTop = {
                        revealCount += 1
                        revealGate.await()
                    },
                )

            assertTrue(tryTrigger())
            // Immediate synchronous double-tap before coroutine dispatch is blocked.
            assertFalse(tryTrigger())

            // Duplicate tap during programmatic wave pre-warm window is blocked.
            runCurrent()
            assertTrue(coordinator.isRefreshing)
            assertFalse(tryTrigger())
            assertEquals(0, refreshCount)

            // Duplicate tap during active refresh is blocked.
            armGate.complete(Unit)
            runCurrent()
            assertEquals(1, refreshCount)
            assertFalse(tryTrigger())

            // Duplicate tap while post-refresh content reveal is still running is blocked.
            refreshGate.complete(Unit)
            runCurrent()
            assertTrue(coordinator.isRevealing)
            assertEquals(1, revealCount)
            assertFalse(tryTrigger())

            // Once content reveal completes, state is completely unlocked for the next refresh.
            revealGate.complete(Unit)
            runCurrent()
            assertFalse(coordinator.isRevealing)
            assertFalse(coordinator.isBusy(timelineRefreshing))

            assertTrue(tryTrigger())
            runCurrent()
            assertEquals(2, refreshCount)
            assertEquals(2, revealCount)
        }

    @Test
    fun buttonRefresh_cleansUpPendingAndSkipsScrollOnLoadStateErrorOrException() =
        runTest {
            val coordinator = HomeButtonRefreshCoordinator<String>(this)
            var scrollIndex = 22
            var revealCount = 0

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
                    armProgrammaticWave = {},
                    executeRefresh = {
                        if (errorPagingState.refreshLoadState is LoadState.Error) {
                            HomeButtonRefreshResult.Failed
                        } else {
                            HomeButtonRefreshResult.Completed
                        }
                    },
                    revealAtTop = {
                        revealCount += 1
                        scrollIndex = 0
                    },
                ),
            )
            runCurrent()
            assertEquals(0, revealCount)
            assertEquals(22, scrollIndex)
            assertFalse(coordinator.isRefreshing)
            assertFalse(coordinator.isBusy(false))
            assertFalse(coordinator.suppressInstantSnap)

            // 2. Unexpected thrown exception during refresh must also clean up without locking state.
            assertTrue(
                coordinator.trigger(
                    sourceKey = "tab-err",
                    currentSourceKey = { "tab-err" },
                    isVisible = { true },
                    isTimelineRefreshing = { false },
                    armProgrammaticWave = {},
                    executeRefresh = {
                        throw IllegalStateException("network failure")
                    },
                    revealAtTop = {
                        revealCount += 1
                        scrollIndex = 0
                    },
                ),
            )
            runCurrent()
            assertEquals(0, revealCount)
            assertEquals(22, scrollIndex)
            assertFalse(coordinator.isRefreshing)
            assertFalse(coordinator.isBusy(false))

            // 3. Subsequent healthy refresh still works and reveals the top.
            assertTrue(
                coordinator.trigger(
                    sourceKey = "tab-err",
                    currentSourceKey = { "tab-err" },
                    isVisible = { true },
                    isTimelineRefreshing = { false },
                    armProgrammaticWave = {},
                    executeRefresh = { HomeButtonRefreshResult.Completed },
                    revealAtTop = {
                        revealCount += 1
                        scrollIndex = 0
                    },
                ),
            )
            runCurrent()
            assertEquals(1, revealCount)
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
            var revealCallsA = 0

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
                            armProgrammaticWave = {},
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
                            revealAtTop = {
                                revealCallsA += 1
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
            assertTrue(coordinatorA.isRefreshing)
            assertEquals(18, scrollIndexA)

            // User switches away from Tab A (unregistering targetA) while background refresh is still running.
            visibleA = false
            registry.unregister(targetA)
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
            assertEquals(0, revealCallsA)
            assertEquals(18, scrollIndexA)
            assertFalse(coordinatorA.isRefreshing)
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
                    armProgrammaticWave = {},
                    executeRefresh = {
                        refreshGateHomeExit.await()
                        HomeButtonRefreshResult.Completed
                    },
                    revealAtTop = {
                        revealCallsA += 1
                        scrollIndexA = 0
                    },
                )
                syncTargetA()
            }
            registry.refresh()
            runCurrent()
            assertTrue(coordinatorA.isRefreshing)

            registry.cancelPending()
            refreshGateHomeExit.complete(Unit)
            runCurrent()
            assertEquals(0, revealCallsA)
            assertEquals(18, scrollIndexA)
            assertFalse(coordinatorA.isRefreshing)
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
                    armProgrammaticWave = {},
                    executeRefresh = {
                        neverCompletes.await()
                        HomeButtonRefreshResult.Completed
                    },
                    revealAtTop = {
                        revealCallsA += 1
                    },
                ),
            )
            childScope.runCurrent()
            assertTrue(childCoordinator.isRefreshing)
            childScope.cancel()
            childScope.runCurrent()
            assertFalse(childCoordinator.isRefreshing)
            assertEquals(0, revealCallsA)
        }

    @Test
    fun externalPullToRefresh_clearsPendingAndDoesNotSuppressPullSnap() =
        runTest {
            val coordinator = HomeButtonRefreshCoordinator<String>(this)
            val gate = CompletableDeferred<Unit>()
            var revealCalls = 0

            coordinator.trigger(
                sourceKey = "tab-pull",
                currentSourceKey = { "tab-pull" },
                isVisible = { true },
                isTimelineRefreshing = { false },
                armProgrammaticWave = {},
                executeRefresh = {
                    gate.await()
                    HomeButtonRefreshResult.Completed
                },
                revealAtTop = { revealCalls += 1 },
            )
            runCurrent()
            assertTrue(coordinator.isRefreshing)

            coordinator.onExternalRefreshStarted()
            gate.complete(Unit)
            runCurrent()

            assertEquals(0, revealCalls)
            assertFalse(coordinator.isRefreshing)
            assertFalse(coordinator.suppressInstantSnap)
            assertFalse(coordinator.isBusy(false))
        }

    @Test
    fun lateLoadingKeepsTheReadingSnapshotUntilTheNewHeadIsReady() = checkLateLoading(HomeButtonRefreshResult.Completed)

    @Test
    fun lateLoadingReportsItsTerminalErrorInsteadOfNoNew() = checkLateLoading(HomeButtonRefreshResult.Failed)

    @Test
    fun lateLoadingRestartsTheQuietPeriodForAnUnchangedHead() = checkLateLoading(HomeButtonRefreshResult.NoNew)

    private fun checkLateLoading(expected: HomeButtonRefreshResult) =
        runTest {
            val coordinator = HomeButtonRefreshCoordinator<String>(this)
            val head = mutableStateOf("old")
            val load = mutableStateOf<LoadState>(LoadState.NotLoading(false))
            var result: HomeButtonRefreshResult? = null
            var reveals = 0
            coordinator.trigger(
                sourceKey = "home",
                currentSourceKey = { "home" },
                isVisible = { true },
                isTimelineRefreshing = { load.value is LoadState.Loading },
                armProgrammaticWave = {},
                executeRefresh = {
                    awaitHomeRefreshResult("old", { head.value }, { load.value }).also { result = it }
                },
                revealAtTop = { reveals++ },
            )
            runCurrent()
            advanceTimeBy(100)
            Snapshot.withMutableSnapshot {
                if (expected != HomeButtonRefreshResult.NoNew) head.value = "new"
                load.value = LoadState.Loading
            }
            advanceTimeBy(1_300)
            assertTrue(coordinator.isRefreshing)
            assertNull(result)
            assertEquals(0, reveals)
            Snapshot.withMutableSnapshot {
                load.value = if (expected == HomeButtonRefreshResult.Failed) LoadState.Error(IOException()) else LoadState.NotLoading(false)
            }
            runCurrent()
            if (expected == HomeButtonRefreshResult.NoNew) {
                advanceTimeBy(999)
                assertNull(result)
                advanceTimeBy(1)
                runCurrent()
            }
            assertEquals(expected, result)
            assertEquals(if (expected == HomeButtonRefreshResult.Completed) 1 else 0, reveals)
            assertFalse(coordinator.isBusy(false))
        }

    @Test
    fun newHeadAfterRepeatedSourceInvalidationsCommitsOnlyAfterTheLastLoad() =
        runTest {
            val head = mutableStateOf("old")
            val load = mutableStateOf<LoadState>(LoadState.NotLoading(false))
            val result = async { awaitHomeRefreshResult("old", { head.value }, { load.value }) }
            repeat(2) {
                advanceTimeBy(900)
                Snapshot.withMutableSnapshot { load.value = LoadState.Loading }
                advanceTimeBy(1_300)
                assertFalse(result.isCompleted)
                Snapshot.withMutableSnapshot { load.value = LoadState.NotLoading(false) }
            }
            advanceTimeBy(800)
            Snapshot.withMutableSnapshot { head.value = "late" }
            assertEquals(HomeButtonRefreshResult.Completed, result.await())
        }

    @Test
    fun repeatedLoadingStillHonoursTheOverallDeadline() =
        runTest {
            val coordinator = HomeButtonRefreshCoordinator<String>(this)
            val load = mutableStateOf<LoadState>(LoadState.NotLoading(false))
            var reveals = 0
            coordinator.trigger(
                sourceKey = "home",
                currentSourceKey = { "home" },
                isVisible = { true },
                isTimelineRefreshing = { load.value is LoadState.Loading },
                armProgrammaticWave = {},
                executeRefresh = { awaitHomeRefreshResult("old", { "old" }, { load.value }) },
                revealAtTop = { reveals++ },
            )
            advanceTimeBy(100)
            Snapshot.withMutableSnapshot { load.value = LoadState.Loading }
            advanceTimeBy(59_899)
            assertTrue(coordinator.isRefreshing)
            advanceTimeBy(1)
            runCurrent()
            assertFalse(coordinator.isRefreshing)
            assertEquals(0, reveals)
            coordinator.onTimelineRefreshingChanged(false)
            assertFalse(coordinator.isBusy(false))
        }

    @Test
    fun lateHeadMustAlsoFinishSourceLoadingAndSurfaceErrors() =
        runTest {
            val head = mutableStateOf("old")
            val load = mutableStateOf<LoadState>(LoadState.NotLoading(false))
            val result = async { awaitHomeRefreshResult("old", { head.value }, { load.value }) }
            runCurrent()
            assertFalse(result.isCompleted)
            Snapshot.withMutableSnapshot {
                head.value = "replacement"
                load.value = LoadState.Loading
            }
            runCurrent()
            assertFalse(result.isCompleted)
            Snapshot.withMutableSnapshot { load.value = LoadState.Error(IOException("offline")) }
            assertEquals(HomeButtonRefreshResult.Failed, result.await())
        }

    @Test
    fun unchangedOrMissingHeadCannotCommitEvenAfterTimeout() =
        runTest {
            for (head in listOf("old", null)) {
                val result = awaitHomeRefreshResult(head, { head }) { LoadState.NotLoading(false) }
                assertEquals(HomeButtonRefreshResult.NoNew, result)
            }
            assertEquals(HomeButtonRefreshResult.Failed, awaitHomeRefreshResult("old", { "new" }) { LoadState.Error(IOException()) })
        }

    @Test
    fun synchronousReplacementDoesNotWaitForAnotherLoadOrHeadChange() =
        runTest {
            val result = awaitHomeRefreshResult("old", { "new" }, { LoadState.NotLoading(false) })
            assertEquals(HomeButtonRefreshResult.Completed, result)
            assertEquals(0L, testScheduler.currentTime)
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

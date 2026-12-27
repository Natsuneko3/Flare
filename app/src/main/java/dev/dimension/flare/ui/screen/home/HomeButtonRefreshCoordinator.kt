package dev.dimension.flare.ui.screen.home

import androidx.compose.foundation.MutatePriority
import androidx.compose.foundation.gestures.stopScroll
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.paging.LoadState
import dev.dimension.flare.ui.component.RefreshRevealState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

internal enum class HomeButtonRefreshResult {
    Completed,
    NoNew,
    Failed,
    Cancelled,
}

internal class HomeButtonRefreshCoordinator<K>(
    private val scope: CoroutineScope,
) {
    private var activeJob: Job? = null
    private var generation = 0
    private var suppressUntilRefreshEnds by mutableStateOf(false)
    val reveal = RefreshRevealState()
    private var topCommitted by mutableStateOf(false)

    var isRefreshing by mutableStateOf(false)
        private set
    var isRevealing by mutableStateOf(false)
        private set
    var skipWave by mutableStateOf(false)
        private set

    val suppressInstantSnap: Boolean
        get() = isRefreshing || isRevealing || suppressUntilRefreshEnds

    fun isBusy(isTimelineRefreshing: Boolean): Boolean = isTimelineRefreshing || suppressInstantSnap

    fun onTimelineRefreshingChanged(isTimelineRefreshing: Boolean) {
        if (!isTimelineRefreshing) {
            suppressUntilRefreshEnds = false
        } else if (!suppressUntilRefreshEnds) {
            skipWave = false
        }
    }

    fun onExternalRefreshStarted() {
        cancelPending()
        skipWave = false
    }

    fun cancelPending(isTimelineCurrentlyRefreshing: Boolean = false) {
        if (suppressInstantSnap) {
            suppressUntilRefreshEnds = isTimelineCurrentlyRefreshing
            skipWave = true
        }
        generation++
        isRefreshing = false
        isRevealing = false
        activeJob?.cancel()
        activeJob = null
    }

    // Run once after the replacement items have been applied, before the grid's first
    // measure. Requesting the index here also overrides stable-key anchoring on prepend.
    @Composable
    fun CommitRefreshAtTop(
        grid: LazyStaggeredGridState,
        onCommitted: () -> Unit,
    ) {
        if (isRevealing && !topCommitted) {
            SideEffect {
                if (isRevealing && !topCommitted) {
                    onCommitted()
                    grid.requestScrollToItem(0, 0)
                    topCommitted = true
                }
            }
        }
    }

    fun trigger(
        sourceKey: K,
        currentSourceKey: () -> K,
        isVisible: () -> Boolean,
        isTimelineRefreshing: () -> Boolean,
        grid: LazyStaggeredGridState? = null,
        armProgrammaticWave: suspend () -> Unit = {
            // Commit the live reading snapshot and indicator even for a synchronous cache hit.
            withFrameNanos { }
            withFrameNanos { }
        },
        executeRefresh: suspend () -> HomeButtonRefreshResult,
        revealAtTop: suspend () -> Unit = { snapshotFlow { topCommitted && !reveal.pending }.first { it } },
    ): Boolean {
        if (!isVisible() || isBusy(isTimelineRefreshing())) return false
        val token = ++generation

        fun current() = generation == token && isVisible() && currentSourceKey() == sourceKey

        topCommitted = false
        skipWave = false
        isRefreshing = true
        activeJob =
            scope.launch {
                try {
                    if (!current()) return@launch
                    armProgrammaticWave()
                    if (!current()) return@launch
                    val result = withTimeoutOrNull(60_000L) { executeRefresh() } ?: return@launch
                    if (!current() || result != HomeButtonRefreshResult.Completed) return@launch

                    // Finish a drag or fling only at handoff, never during the request.
                    if (grid?.isScrollInProgress == true) grid.stopScroll(MutatePriority.PreventUserInput)
                    if (!current()) return@launch
                    reveal.capture?.invoke()
                    if (!current()) return@launch
                    // Drop the held items and retract the indicator in the same composition.
                    isRefreshing = false
                    isRevealing = true
                    revealAtTop()
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    // A failed refresh must leave the reader in place.
                } finally {
                    if (generation == token) {
                        if (isRefreshing) {
                            skipWave = true
                            suppressUntilRefreshEnds = isTimelineRefreshing()
                        }
                        isRefreshing = false
                        isRevealing = false
                        activeJob = null
                    }
                }
            }
        return true
    }
}

// Room may publish the invalidated source after the mediator reports NotLoading.
// Keep the old cards interactive during the existing late-head window, never scroll twice.
internal suspend fun awaitHomeRefreshResult(
    previousHead: String?,
    head: () -> String?,
    loadState: () -> LoadState,
): HomeButtonRefreshResult {
    val initial = snapshotFlow { loadState() }.first { it !is LoadState.Loading }
    if (initial is LoadState.Error) return HomeButtonRefreshResult.Failed
    return withTimeoutOrNull(1_000L) {
        snapshotFlow {
            when (loadState()) {
                is LoadState.Error -> HomeButtonRefreshResult.Failed
                is LoadState.Loading -> null
                is LoadState.NotLoading -> head()?.takeIf { it != previousHead }?.let { HomeButtonRefreshResult.Completed }
            }
        }.first { it != null }
    } ?: HomeButtonRefreshResult.NoNew
}

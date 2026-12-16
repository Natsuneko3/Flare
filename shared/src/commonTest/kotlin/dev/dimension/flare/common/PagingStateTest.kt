package dev.dimension.flare.common

import androidx.paging.LoadState
import androidx.paging.LoadStates
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PagingStateTest {
    @Test
    fun emptyPagingStateCanBeRefreshed() =
        runTest {
            var refreshed = false
            val state = PagingState.Empty<Any> { refreshed = true }

            state.refreshSuspend()

            assertTrue(refreshed)
        }

    @Test
    fun onlySuccessfulPagingStateCanBeRefreshing() {
        assertFalse(PagingState.Loading<Any>().isRefreshing)
        assertFalse(
            PagingState.Success
                .ImmutableSuccess(
                    data = persistentListOf(Unit),
                    isRefreshing = false,
                ).isRefreshing,
        )
        assertTrue(
            PagingState.Success
                .ImmutableSuccess(
                    data = persistentListOf(Unit),
                    isRefreshing = true,
                ).isRefreshing,
        )
    }

    @Test
    fun unresolvedEmptySnapshotIsNotResolvedEmpty() {
        val snapshot =
            createSnapshot(
                refresh = LoadState.NotLoading(endOfPaginationReached = false),
                prepend = LoadState.NotLoading(endOfPaginationReached = false),
                append = LoadState.NotLoading(endOfPaginationReached = false),
                sourceRefresh = LoadState.NotLoading(endOfPaginationReached = false),
                sourcePrepend = LoadState.NotLoading(endOfPaginationReached = false),
                sourceAppend = LoadState.NotLoading(endOfPaginationReached = false),
            )

        assertFalse(snapshot.isResolvedEmpty())
        assertTrue(snapshot.initialErrorOrNull() == null)
        assertFalse(snapshot.hasPendingRefresh())
    }

    @Test
    fun terminalEmptySnapshotIsResolvedEmpty() {
        val snapshot =
            createSnapshot(
                refresh = LoadState.NotLoading(endOfPaginationReached = false),
                prepend = LoadState.NotLoading(endOfPaginationReached = true),
                append = LoadState.NotLoading(endOfPaginationReached = true),
                sourceRefresh = LoadState.NotLoading(endOfPaginationReached = false),
                sourcePrepend = LoadState.NotLoading(endOfPaginationReached = true),
                sourceAppend = LoadState.NotLoading(endOfPaginationReached = true),
            )

        assertTrue(snapshot.isResolvedEmpty())
        assertNull(snapshot.initialErrorOrNull())
    }

    @Test
    fun refreshErrorIsExposedAsInitialError() {
        val error = IllegalStateException("boom")
        val snapshot =
            createSnapshot(
                refresh = LoadState.Error(error),
                prepend = LoadState.NotLoading(endOfPaginationReached = false),
                append = LoadState.NotLoading(endOfPaginationReached = false),
                sourceRefresh = LoadState.NotLoading(endOfPaginationReached = false),
                sourcePrepend = LoadState.NotLoading(endOfPaginationReached = false),
                sourceAppend = LoadState.NotLoading(endOfPaginationReached = false),
            )

        assertIs<IllegalStateException>(snapshot.initialErrorOrNull())
        assertFalse(snapshot.isResolvedEmpty())
    }

    @Test
    fun sourceRefreshLoadingCountsAsPendingRefresh() {
        val snapshot =
            createSnapshot(
                refresh = LoadState.NotLoading(endOfPaginationReached = false),
                prepend = LoadState.NotLoading(endOfPaginationReached = false),
                append = LoadState.NotLoading(endOfPaginationReached = false),
                sourceRefresh = LoadState.Loading,
                sourcePrepend = LoadState.NotLoading(endOfPaginationReached = false),
                sourceAppend = LoadState.NotLoading(endOfPaginationReached = false),
            )

        assertTrue(snapshot.hasPendingRefresh())
        assertFalse(snapshot.isResolvedEmpty())
    }

    @Test
    fun refreshLoadStateSurfacesMediatorAndSourceErrorsOnCachedSuccess() {
        val mediatorFailure = IllegalStateException("mediator refresh failed")
        val mediatorErrorSnapshot =
            createSnapshot(
                refresh = LoadState.NotLoading(endOfPaginationReached = false),
                prepend = LoadState.NotLoading(endOfPaginationReached = false),
                append = LoadState.NotLoading(endOfPaginationReached = false),
                sourceRefresh = LoadState.NotLoading(endOfPaginationReached = false),
                sourcePrepend = LoadState.NotLoading(endOfPaginationReached = false),
                sourceAppend = LoadState.NotLoading(endOfPaginationReached = false),
                mediator =
                    LoadStates(
                        refresh = LoadState.Error(mediatorFailure),
                        prepend = LoadState.NotLoading(endOfPaginationReached = false),
                        append = LoadState.NotLoading(endOfPaginationReached = false),
                    ),
            )
        assertIs<LoadState.Error>(mediatorErrorSnapshot.effectiveRefreshLoadState())

        assertIs<LoadState.Loading>(PagingState.Loading<Any>().refreshLoadState)
        assertIs<LoadState.Error>(PagingState.Error<Any>(mediatorFailure, {}).refreshLoadState)
        assertIs<LoadState.NotLoading>(PagingState.Empty<Any> {}.refreshLoadState)
        assertIs<LoadState.Error>(
            PagingState.Success
                .ImmutableSuccess(
                    data = persistentListOf(Unit),
                    refreshState = LoadState.Error(mediatorFailure),
                ).refreshLoadState,
        )

        val reloadingOverStaleMediatorError =
            createSnapshot(
                refresh = LoadState.Loading,
                prepend = LoadState.NotLoading(endOfPaginationReached = false),
                append = LoadState.NotLoading(endOfPaginationReached = false),
                sourceRefresh = LoadState.Loading,
                sourcePrepend = LoadState.NotLoading(endOfPaginationReached = false),
                sourceAppend = LoadState.NotLoading(endOfPaginationReached = false),
                mediator =
                    LoadStates(
                        refresh = LoadState.Error(mediatorFailure),
                        prepend = LoadState.NotLoading(endOfPaginationReached = false),
                        append = LoadState.NotLoading(endOfPaginationReached = false),
                    ),
            )
        assertIs<LoadState.Loading>(reloadingOverStaleMediatorError.effectiveRefreshLoadState())
    }
}

private fun createSnapshot(
    refresh: LoadState,
    prepend: LoadState,
    append: LoadState,
    sourceRefresh: LoadState,
    sourcePrepend: LoadState,
    sourceAppend: LoadState,
    mediator: LoadStates? = null,
): PagingSnapshot =
    PagingSnapshot(
        itemCount = 0,
        refresh = refresh,
        prepend = prepend,
        append = append,
        source =
            LoadStates(
                refresh = sourceRefresh,
                prepend = sourcePrepend,
                append = sourceAppend,
            ),
        mediator = mediator,
    )

package dev.dimension.flare.ui.presenter

import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import dev.dimension.flare.common.PagingState
import dev.dimension.flare.common.isRefreshing
import dev.dimension.flare.data.model.tab.TimelinePresenterFactory
import dev.dimension.flare.data.model.tab.TimelineResolver
import dev.dimension.flare.data.model.tab.UiTimelineTabItem
import dev.dimension.flare.di.koinInject
import dev.dimension.flare.ui.model.UiTimelineV2
import kotlinx.coroutines.launch

public class TimelineItemPresenter(
    private val timelineTabItem: UiTimelineTabItem,
    private val isHomeTimeline: Boolean = false,
) : PresenterBase<TimelineItemPresenter.State>() {
    public constructor(timelineTabItem: UiTimelineTabItem) : this(timelineTabItem, isHomeTimeline = false)

    private val timelinePresenterFactory by koinInject<TimelinePresenterFactory>()

    public interface State {
        public val refreshOwner: Any? get() = null
        public val listState: PagingState<UiTimelineV2>
        public val reading: TimelineReadingState? get() = null
        public val supportsRecommendationRefresh: Boolean get() = false

        public suspend fun refreshForPull(): dev.dimension.flare.ui.presenter.home.RecommendationRefreshOutcome? {
            refreshSuspend()
            return null
        }

        public fun markRecommendationsViewed(items: List<UiTimelineV2>) { }

        public fun refreshSync()

        public suspend fun refreshSuspend()

        public val isRefreshing: Boolean
    }

    private val timelinePresenter by lazy {
        timelinePresenterFactory.create(timelineTabItem, isHomeTimeline)
    }

    @Composable
    override fun body(): State {
        val state = timelinePresenter.body()
        val scope = rememberCoroutineScope()
        return object : State {
            override val refreshOwner = state.refreshOwner
            override val listState = state.listState
            override val reading = state.reading
            override val isRefreshing = listState.isRefreshing || state.isRecommendationRefreshing
            override val supportsRecommendationRefresh = state.supportsRecommendationRefresh

            override suspend fun refreshForPull() = state.refreshForPull()

            override fun markRecommendationsViewed(items: List<UiTimelineV2>) = state.markRecommendationsViewed(items)

            override fun refreshSync() {
                scope.launch {
                    state.refresh()
                }
            }

            override suspend fun refreshSuspend() {
                state.refresh()
            }
        }
    }
}

public class WebTimelineItemPresenter(
    private val loaderKey: String,
) : PresenterBase<TimelineItemPresenter.State>() {
    private val timelineResolver by koinInject<TimelineResolver>()

    private val delegate by lazy {
        TimelineItemPresenter(timelineResolver.toTabItem(loaderKey))
    }

    @Composable
    override fun body(): TimelineItemPresenter.State = delegate.body()
}

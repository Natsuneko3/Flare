package dev.dimension.flare.data.model.tab

import dev.dimension.flare.data.datasource.microblog.paging.RecommendationBatchLoader
import dev.dimension.flare.data.datasource.microblog.paging.RecommendationRefreshSource
import dev.dimension.flare.data.datasource.microblog.paging.RemoteLoader
import dev.dimension.flare.ui.model.UiTimelineV2

private val recommendationRefreshSpecIds =
    setOf(
        TimelineSpecIds.XQT_FEATURED,
        "pinterest.home",
    )

internal fun UiTimelineTabItem.withRecommendationRefresh(loader: RemoteLoader<UiTimelineV2>): RemoteLoader<UiTimelineV2> =
    if (
        this is UiSourceTimelineTabItem &&
        loader is RecommendationRefreshSource &&
        (
            source?.specId in recommendationRefreshSpecIds ||
                (source?.specId == TimelineSpecIds.COMMON_HOME && source.ownerAccountKey?.host.equals("www.pinterest.com", ignoreCase = true))
        )
    ) {
        RecommendationBatchLoader(loader, id)
    } else {
        loader
    }

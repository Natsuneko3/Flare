package dev.dimension.flare.data.model.tab

import dev.dimension.flare.data.datasource.microblog.paging.CacheableRemoteLoader
import dev.dimension.flare.data.datasource.microblog.paging.PagingRequest
import dev.dimension.flare.data.datasource.microblog.paging.PagingResult
import dev.dimension.flare.data.datasource.microblog.paging.RecommendationBatchLoader
import dev.dimension.flare.data.datasource.microblog.paging.RecommendationRefreshSource
import dev.dimension.flare.data.model.IconType
import dev.dimension.flare.data.model.TimelineDisplayMode
import dev.dimension.flare.data.model.appearance.AppearanceKeys
import dev.dimension.flare.data.model.appearance.AppearancePatch
import dev.dimension.flare.data.model.appearance.TimelineAppearance
import dev.dimension.flare.model.MicroBlogKey
import dev.dimension.flare.ui.model.UiText
import dev.dimension.flare.ui.model.UiTimelineV2
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue

class RecommendationTimelineRoutingTest {
    private val source =
        object : RecommendationRefreshSource {
            override val pagingKey = "featured_account@x.com"

            override suspend fun load(
                pageSize: Int,
                request: PagingRequest,
            ) = PagingResult<UiTimelineV2>()

            override suspend fun loadRecommendations(
                pageSize: Int,
                cursor: String?,
                seenPostIds: List<String>,
            ) = PagingResult<UiTimelineV2>()
        }

    @Test fun aStandaloneFeaturedPageGetsItsOwnSessionRegardlessOfDisplayTitle() {
        val routed =
            assertIs<RecommendationBatchLoader>(tab(TimelineSpecIds.XQT_FEATURED, title = "Custom title").withRecommendationRefresh(source))
        assertNotEquals(source.pagingKey, routed.pagingKey)
    }

    @Test fun pinterestHomeTabsGetRecommendationRefreshSessions() {
        val pinterestSpecRouted =
            assertIs<RecommendationBatchLoader>(tab("pinterest.home", id = "pin-1", title = "Pinterest").withRecommendationRefresh(source))
        val pinterestCommonRouted =
            assertIs<RecommendationBatchLoader>(
                tab(
                    spec = TimelineSpecIds.COMMON_HOME,
                    id = "pin-2",
                    title = "Pinterest",
                    ownerAccountKey = MicroBlogKey("12345", "www.pinterest.com"),
                ).withRecommendationRefresh(source),
            )
        assertNotEquals(source.pagingKey, pinterestSpecRouted.pagingKey)
        assertNotEquals(pinterestSpecRouted.pagingKey, pinterestCommonRouted.pagingKey)
    }

    @Test fun followingAndOtherSourcesKeepTheirOriginalLoaderEvenWithForYouTitle() {
        for (id in listOf(TimelineSpecIds.COMMON_HOME, "xqt.popular", "mastodon.public")) {
            assertSame(source, tab(id, title = "For You").withRecommendationRefresh(source))
        }
    }

    @Test fun groupsKeepTheirOriginalLoaderEvenIfTheyContainOnlyForYou() {
        val child = tab(TimelineSpecIds.XQT_FEATURED)
        val group =
            UiGroupTimelineTabItem(
                "group",
                listOf(child),
                TimelineMergePolicy.Time,
                GroupSource.Manual,
                TimelinePresentation(),
                UiText.Raw("For You"),
                IconType.FavIcon("x.com"),
                null,
                true,
            )
        assertSame(source, group.withRecommendationRefresh(source))
    }

    @Test fun twoPagesForOneAccountDoNotShareBatchCaches() {
        val first = assertIs<RecommendationBatchLoader>(tab(TimelineSpecIds.XQT_FEATURED, "first").withRecommendationRefresh(source))
        val second = assertIs<RecommendationBatchLoader>(tab(TimelineSpecIds.XQT_FEATURED, "second").withRecommendationRefresh(source))
        assertNotEquals(first.pagingKey, second.pagingKey)
    }

    @Test fun aSourceWithoutTheCapabilityKeepsNormalPaging() {
        val ordinary =
            object : CacheableRemoteLoader<UiTimelineV2> {
                override val pagingKey = "ordinary"

                override suspend fun load(
                    pageSize: Int,
                    request: PagingRequest,
                ) = PagingResult<UiTimelineV2>()
            }
        assertSame(ordinary, tab(TimelineSpecIds.XQT_FEATURED).withRecommendationRefresh(ordinary))
    }

    @Test fun persistedPinterestStandaloneTabsDefaultToGalleryWithoutAffectingMixedOrOtherPlatforms() {
        val baseAppearance = TimelineAppearance(timelineDisplayMode = TimelineDisplayMode.Plain)
        val persistedPinterestHome =
            tab(
                spec = "pinterest.home",
                id = "pinterest.home:84210987654321@www.pinterest.com",
                title = "Pinterest",
                ownerAccountKey = MicroBlogKey("84210987654321", "www.pinterest.com"),
            )
        val persistedPinterestFollowing =
            tab(
                spec = "pinterest.following",
                id = "pinterest.following:84210987654321@www.pinterest.com",
                title = "Following",
                ownerAccountKey = MicroBlogKey("84210987654321", "www.pinterest.com"),
            )
        val persistedPinterestBoard =
            tab(
                spec = "pinterest.board",
                id = "pinterest.board:84210987654321@www.pinterest.com:550011",
                title = "Anime Backgrounds",
                ownerAccountKey = MicroBlogKey("84210987654321", "www.pinterest.com"),
            )
        val persistedPinterestCommonHome =
            tab(
                spec = TimelineSpecIds.COMMON_HOME,
                id = "common.home:84210987654321@www.pinterest.com",
                title = "Pinterest",
                ownerAccountKey = MicroBlogKey("84210987654321", "www.pinterest.com"),
            )

        for (pinTab in listOf(persistedPinterestHome, persistedPinterestFollowing, persistedPinterestBoard, persistedPinterestCommonHome)) {
            assertTrue(pinTab.isPinterestStandaloneTimeline)
            assertEquals(
                TimelineDisplayMode.Gallery,
                pinTab.resolveTimelineAppearance(baseAppearance).timelineDisplayMode,
            )
        }

        // Explicit user override on a Pinterest tab (e.g. switching to Card mode) is still respected
        val cardOverridePatch = AppearancePatch.EMPTY.set(AppearanceKeys.TimelineDisplayMode, TimelineDisplayMode.Card)
        val overriddenPinterestTab =
            persistedPinterestHome.withPresentationOverrides(
                title = "Pinterest",
                icon = IconType.FavIcon("www.pinterest.com"),
                appearancePatch = cardOverridePatch,
            )
        assertTrue(overriddenPinterestTab.isPinterestStandaloneTimeline)
        assertEquals(
            TimelineDisplayMode.Card,
            overriddenPinterestTab.resolveTimelineAppearance(baseAppearance).timelineDisplayMode,
        )

        // X and Weibo tabs remain completely unaffected
        val xTab =
            tab(
                spec = TimelineSpecIds.XQT_FEATURED,
                id = "xqt.featured:1001@x.com",
                title = "For You",
                ownerAccountKey = MicroBlogKey("1001", "x.com"),
            )
        val weiboTab =
            tab(
                spec = TimelineSpecIds.COMMON_HOME,
                id = "common.home:2002@weibo.com",
                title = "Weibo",
                ownerAccountKey = MicroBlogKey("2002", "weibo.com"),
            )
        assertFalse(xTab.isPinterestStandaloneTimeline)
        assertFalse(weiboTab.isPinterestStandaloneTimeline)
        assertEquals(TimelineDisplayMode.Plain, xTab.resolveTimelineAppearance(baseAppearance).timelineDisplayMode)
        assertEquals(TimelineDisplayMode.Plain, weiboTab.resolveTimelineAppearance(baseAppearance).timelineDisplayMode)

        // System Home Mixed timeline containing Pinterest + X + Weibo must NEVER enter Pinterest standalone gallery mode
        val tabsWithMixed =
            listOf(persistedPinterestHome, xTab, weiboTab)
                .withSystemHomeMixedTimelineEnabled(enabled = true)
        val mixedTab = tabsWithMixed.first { it.isSystemHomeMixedTimeline }
        assertFalse(mixedTab.isPinterestStandaloneTimeline)
        assertEquals(
            TimelineDisplayMode.Plain,
            mixedTab.resolveTimelineAppearance(baseAppearance).timelineDisplayMode,
        )
    }

    private fun tab(
        spec: String,
        id: String = "tab",
        title: String = "For You",
        ownerAccountKey: MicroBlogKey? = null,
    ) = UiSourceTimelineTabItem(
        id,
        TimelineSourceRef("source", spec, UiText.Raw(title), IconType.FavIcon("x.com"), "{}", ownerAccountKey = ownerAccountKey),
        null,
        UiText.Raw(title),
        IconType.FavIcon("x.com"),
        null,
        true,
    )
}

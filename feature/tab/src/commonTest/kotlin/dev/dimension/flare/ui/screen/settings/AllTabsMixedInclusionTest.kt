package dev.dimension.flare.ui.screen.settings

import dev.dimension.flare.data.database.app.model.SubscriptionType
import dev.dimension.flare.data.model.IconType
import dev.dimension.flare.data.model.tab.AllRssTimelineData
import dev.dimension.flare.data.model.tab.isSystemHomeMixedTimeline
import dev.dimension.flare.data.model.tab.toUiTimelineTabItem
import dev.dimension.flare.data.model.tab.withSystemHomeMixedTimelineEnabled
import dev.dimension.flare.data.platform.RssTimelineSpecs
import dev.dimension.flare.ui.model.UiIcon
import dev.dimension.flare.ui.model.UiText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AllTabsMixedInclusionTest {
    @Test
    fun candidateTabsDefaultToIncludedInMixedAndSupportIndependentToggle() {
        val allRssTab = RssTimelineSpecs.allRss.candidate(data = AllRssTimelineData).toUiTimelineTabItem()
        val feedTab =
            RssTimelineSpecs
                .candidate(
                    url = "https://example.com/feed.xml",
                    type = SubscriptionType.RSS,
                    title = UiText.Raw("Example Feed"),
                    icon = IconType.Material(UiIcon.Rss),
                ).toUiTimelineTabItem()

        assertTrue(allRssTab.enabled)
        assertTrue(allRssTab.includeInMixedTimeline)
        assertTrue(feedTab.enabled)
        assertTrue(feedTab.includeInMixedTimeline)

        val toggledFeedTab = feedTab.withIncludeInMixedTimeline(false)
        assertFalse(toggledFeedTab.includeInMixedTimeline)
        assertTrue(toggledFeedTab.enabled)
        assertEquals(feedTab.id, toggledFeedTab.id)
        assertEquals(feedTab.contentSourceKey, toggledFeedTab.contentSourceKey)

        val homeTabs = listOf(allRssTab, toggledFeedTab).withSystemHomeMixedTimelineEnabled(enabled = true)
        assertEquals(3, homeTabs.size)
        assertTrue(homeTabs[0].isSystemHomeMixedTimeline)
        assertTrue(homeTabs[1].includeInMixedTimeline)
        assertFalse(homeTabs[2].includeInMixedTimeline)
    }
}

package dev.dimension.flare.ui.screen.manga

import androidx.compose.ui.unit.dp
import dev.dimension.flare.model.AccountType
import dev.dimension.flare.model.MicroBlogKey
import dev.dimension.flare.ui.model.ClickEvent
import dev.dimension.flare.ui.model.MangaReadingDirection
import dev.dimension.flare.ui.model.UiMangaChapter
import dev.dimension.flare.ui.model.UiMangaDetail
import dev.dimension.flare.ui.presenter.manga.UiMangaChapterItem
import dev.dimension.flare.ui.render.RenderContent
import dev.dimension.flare.ui.render.UiRichText
import dev.dimension.flare.ui.render.toUiPlainText
import dev.dimension.flare.ui.render.uiRichTextOf
import kotlinx.collections.immutable.persistentListOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MangaDetailScreenTest {
    @Test
    fun resolveMangaReadProgressSummarySuppressesEmptyZeroReadAndSingleChapter() {
        fun chapterItem(
            id: String,
            isRead: Boolean,
        ): UiMangaChapterItem =
            UiMangaChapterItem(
                chapter = UiMangaChapter(id, "Ch $id", null, null, false, null),
                isRead = isRead,
                isCurrent = false,
                lastPageIndex = 0,
                pageCount = 0,
            )

        assertFalse(resolveMangaReadProgressSummary(emptyList()).shouldDisplay)
        assertFalse(resolveMangaReadProgressSummary(listOf(chapterItem("1", true))).shouldDisplay)
        assertFalse(
            resolveMangaReadProgressSummary(listOf(chapterItem("1", false), chapterItem("2", false))).shouldDisplay,
        )

        val multi =
            resolveMangaReadProgressSummary(
                listOf(chapterItem("1", true), chapterItem("2", true), chapterItem("3", false)),
            )
        assertEquals(MangaReadProgressSummary(readCount = 2, totalCount = 3), multi)
        assertTrue(multi.shouldDisplay)
    }

    @Test
    fun usesAndroidWideChapterGridSwitchesAt560DpThreshold() {
        assertFalse(usesAndroidWideChapterGrid(559.dp))
        assertTrue(usesAndroidWideChapterGrid(560.dp))
        assertTrue(usesAndroidWideChapterGrid(720.dp))
    }

    @Test
    fun computeAndroidMangaTopBarAlphaGuardsZeroMaxOffsetAndClampsOverscroll() {
        assertEquals(0f, computeAndroidMangaTopBarAlpha(offset = 0f, maxOffset = 0f), 0.0001f)
        assertEquals(0f, computeAndroidMangaTopBarAlpha(offset = Float.NaN, maxOffset = 200f), 0.0001f)
        assertEquals(0f, computeAndroidMangaTopBarAlpha(offset = 50f, maxOffset = -10f), 0.0001f)
        assertEquals(0f, computeAndroidMangaTopBarAlpha(offset = -80f, maxOffset = 200f), 0.0001f)
        assertEquals(0.5f, computeAndroidMangaTopBarAlpha(offset = 100f, maxOffset = 200f), 0.0001f)
        assertEquals(1f, computeAndroidMangaTopBarAlpha(offset = 260f, maxOffset = 200f), 0.0001f)
        // NestedScrollViewState uses negative bounds (offset in maxOffset..0f, maxOffset <= 0f)
        assertEquals(0f, computeAndroidMangaTopBarAlpha(offset = 0f, maxOffset = -200f), 0.0001f)
        assertEquals(0.5f, computeAndroidMangaTopBarAlpha(offset = -100f, maxOffset = -200f), 0.0001f)
        assertEquals(1f, computeAndroidMangaTopBarAlpha(offset = -260f, maxOffset = -200f), 0.0001f)
    }

    @Test
    fun buildAndroidMangaTabsAndClampSelectionHandlesCapabilityChanges() {
        assertEquals(listOf(AndroidMangaTab.Chapters), buildAndroidMangaTabs(false, false))
        assertEquals(
            listOf(AndroidMangaTab.Chapters, AndroidMangaTab.Comments),
            buildAndroidMangaTabs(true, false),
        )
        assertEquals(
            listOf(AndroidMangaTab.Chapters, AndroidMangaTab.Recommendations),
            buildAndroidMangaTabs(false, true),
        )
        assertEquals(
            listOf(AndroidMangaTab.Chapters, AndroidMangaTab.Comments, AndroidMangaTab.Recommendations),
            buildAndroidMangaTabs(true, true),
        )
        assertEquals(0, resolveActiveAndroidMangaTabIndex(currentPage = 0, tabCount = 0))
        assertEquals(0, resolveActiveAndroidMangaTabIndex(currentPage = -1, tabCount = 3))
        assertEquals(0, resolveActiveAndroidMangaTabIndex(currentPage = 2, tabCount = 1))
        assertEquals(1, resolveActiveAndroidMangaTabIndex(currentPage = 1, tabCount = 2))
        assertEquals(1, resolveActiveAndroidMangaTabIndex(currentPage = 2, tabCount = 2))
    }

    @Test
    fun resolveAndroidMangaTabAfterCapabilityChangeResetsRemovedTabToChaptersAndPreservesSurvivingTab() {
        val chaptersAndRecommendations = buildAndroidMangaTabs(supportsComments = false, supportsRecommendations = true)
        val chaptersAndComments = buildAndroidMangaTabs(supportsComments = true, supportsRecommendations = false)
        val chaptersOnly = buildAndroidMangaTabs(supportsComments = false, supportsRecommendations = false)
        val allThreeTabs = buildAndroidMangaTabs(supportsComments = true, supportsRecommendations = true)

        // 3-to-2 transitions when the removed tab was active -> must clamp back to Chapters (index 0)
        assertEquals(
            0,
            resolveAndroidMangaTabAfterCapabilityChange(
                selectedTab = AndroidMangaTab.Comments,
                availableTabs = chaptersAndRecommendations,
            ),
        )
        assertEquals(
            0,
            resolveAndroidMangaTabAfterCapabilityChange(
                selectedTab = AndroidMangaTab.Recommendations,
                availableTabs = chaptersAndComments,
            ),
        )

        // 3-to-2 transitions when an unaffected tab was active -> must preserve that tab's new index
        assertEquals(
            1,
            resolveAndroidMangaTabAfterCapabilityChange(
                selectedTab = AndroidMangaTab.Recommendations,
                availableTabs = chaptersAndRecommendations,
            ),
        )
        assertEquals(
            1,
            resolveAndroidMangaTabAfterCapabilityChange(
                selectedTab = AndroidMangaTab.Comments,
                availableTabs = chaptersAndComments,
            ),
        )
        assertEquals(
            0,
            resolveAndroidMangaTabAfterCapabilityChange(
                selectedTab = AndroidMangaTab.Chapters,
                availableTabs = chaptersAndRecommendations,
            ),
        )

        // 3-to-1 and 2-to-3 transitions
        assertEquals(
            0,
            resolveAndroidMangaTabAfterCapabilityChange(
                selectedTab = AndroidMangaTab.Comments,
                availableTabs = chaptersOnly,
            ),
        )
        assertEquals(
            2,
            resolveAndroidMangaTabAfterCapabilityChange(
                selectedTab = AndroidMangaTab.Recommendations,
                availableTabs = allThreeTabs,
            ),
        )
    }

    @Test
    fun resolveAndroidPagerActivePageTracksLiveSwipeAndClampsCapabilityTransitions() {
        val allThreeTabs = buildAndroidMangaTabs(supportsComments = true, supportsRecommendations = true)
        val chaptersAndRecommendations = buildAndroidMangaTabs(supportsComments = false, supportsRecommendations = true)

        // When capabilities are unchanged, activePage tracks pagerState.currentPage immediately during swipes
        assertEquals(
            1,
            resolveAndroidPagerActivePage(
                selectedTab = AndroidMangaTab.Chapters,
                availableTabs = allThreeTabs,
                previousTabs = allThreeTabs,
                pagerCurrentPage = 1,
            ),
        )
        assertEquals(
            2,
            resolveAndroidPagerActivePage(
                selectedTab = AndroidMangaTab.Chapters,
                availableTabs = allThreeTabs,
                previousTabs = allThreeTabs,
                pagerCurrentPage = 2,
            ),
        )

        // When capabilities change before pager settles, activePage resolves from selectedTab in new availableTabs
        assertEquals(
            0,
            resolveAndroidPagerActivePage(
                selectedTab = AndroidMangaTab.Comments,
                availableTabs = chaptersAndRecommendations,
                previousTabs = allThreeTabs,
                pagerCurrentPage = 1,
            ),
        )
        assertEquals(
            1,
            resolveAndroidPagerActivePage(
                selectedTab = AndroidMangaTab.Recommendations,
                availableTabs = chaptersAndRecommendations,
                previousTabs = allThreeTabs,
                pagerCurrentPage = 2,
            ),
        )
    }

    @Test
    fun hasRenderableSynopsisRejectsNullEmptyAndWhitespaceOnlyRichText() {
        fun detailWithSynopsis(content: UiRichText?): UiMangaDetail =
            UiMangaDetail(
                pluginId = "plugin.manga",
                platformId = "manga-plat",
                mangaKey = MicroBlogKey("m-1", "manga.example"),
                accountType = AccountType.GuestPlugin(platformId = "manga-plat", host = "manga.example"),
                title = "Sample Manga",
                altTitles = persistentListOf(),
                cover = null,
                author = null,
                authors = persistentListOf(),
                artists = persistentListOf(),
                status = null,
                content = content,
                url = null,
                updatedAt = null,
                readingDirection = MangaReadingDirection.Rtl,
                tagGroups = persistentListOf(),
                chapterGroups = persistentListOf(),
                isBookmarked = false,
                bookmarkAction = ClickEvent.Noop,
                actions = persistentListOf(),
                sourceLanguages = persistentListOf(),
            )

        assertFalse(detailWithSynopsis(null).hasRenderableSynopsis())
        assertFalse(detailWithSynopsis("".toUiPlainText()).hasRenderableSynopsis())
        assertFalse(detailWithSynopsis("   \n\t  ".toUiPlainText()).hasRenderableSynopsis())
        assertTrue(detailWithSynopsis("A hero rises.".toUiPlainText()).hasRenderableSynopsis())
        assertTrue(
            detailWithSynopsis(
                uiRichTextOf(
                    renderRuns = listOf(RenderContent.BlockImage(url = "https://manga.example/banner.png", href = null)),
                ),
            ).hasRenderableSynopsis(),
        )
    }
}

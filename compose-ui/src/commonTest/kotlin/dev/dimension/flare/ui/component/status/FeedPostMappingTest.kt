package dev.dimension.flare.ui.component.status

import dev.dimension.flare.model.AccountType
import dev.dimension.flare.ui.model.ClickEvent
import dev.dimension.flare.ui.model.UiMedia
import dev.dimension.flare.ui.model.UiTimelineV2
import dev.dimension.flare.ui.render.RenderContent
import dev.dimension.flare.ui.render.RenderRun
import dev.dimension.flare.ui.render.toUi
import dev.dimension.flare.ui.route.DeeplinkRoute
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

class FeedPostMappingTest {
    private fun feed(
        title: String? = "Title",
        description: String? = "Body",
        url: String = "https://www.example.com/articles/1",
        icon: String? = "https://www.example.com/icon.png",
        descriptionHtml: String? = null,
        epochSeconds: Long = 1_700_000_000L,
        media: UiMedia.Image? = null,
    ) = UiTimelineV2.Feed(
        title = title,
        description = description,
        descriptionHtml = descriptionHtml,
        url = url,
        createdAt = Instant.fromEpochSeconds(epochSeconds).toUi(),
        source = UiTimelineV2.Feed.Source(name = "Example Feed", icon = icon),
        media = media,
        accountType = AccountType.Guest,
    )

    @Test
    fun headerMapsSourceNameIconAndHost() {
        val post = feed().toDisplayPost()
        val user = assertNotNull(post.user)
        assertEquals("Example Feed", user.name.raw)
        assertEquals("https://www.example.com/icon.png", user.avatar?.url)
        assertEquals("example.com", post.authorSubtitle)
    }

    @Test
    fun missingIconFallsBackToSiteFavicon() {
        val post = feed(icon = null).toDisplayPost()
        assertEquals("https://www.example.com/favicon.ico", post.user?.avatar?.url)
    }

    @Test
    fun bodyUsesBoldTitleThenDescription() {
        val content = feed().toDisplayPost().content.original
        val blocks = content.renderRuns.map { (it as RenderContent.Text).runs.single() as RenderRun.Text }
        assertEquals(listOf("Title", "Body"), blocks.map { it.text })
        assertTrue(blocks[0].style.bold)
        assertFalse(blocks[1].style.bold)
    }

    @Test
    fun descriptionEqualToTitleIsNotRepeated() {
        val content = feed(title = "Same", description = "Same").toDisplayPost().content.original
        assertEquals(1, content.renderRuns.size)
    }

    @Test
    fun emptyTitleAndDescriptionProduceEmptyBody() {
        assertTrue(feed(title = null, description = " ").toDisplayPost().content.original.isEmpty)
    }

    @Test
    fun singleMediaIsExposedAsPostImage() {
        val image = UiMedia.Image("https://img.example.com/a.jpg", "https://img.example.com/a.jpg", null, 100f, 50f, false)
        val post = feed(media = image).toDisplayPost()
        assertEquals(listOf<UiMedia>(image), post.images)
    }

    @Test
    fun nogizakaBlogHtmlImagesBecomeMediaGrid() {
        val post =
            feed(
                url = "https://www.nogizaka46.com/s/n46/diary/detail/100",
                descriptionHtml = "<p>hi</p><img src=\"https://img.example.com/1.jpg\"><img src=\"https://img.example.com/2.jpg\">",
            ).toDisplayPost()
        assertEquals(listOf("https://img.example.com/1.jpg", "https://img.example.com/2.jpg"), post.images.map { it.url })
    }

    @Test
    fun taniguchiBlogReplacesRelativeCoverWithOrderedPhotos() {
        val first = "/files/14/diary/s46/blog/moblog/202612/mobn8qrc0grdkis3nZuTlf.jpg"
        val second = "/files/14/diary/s46/blog/moblog/202612/mobi3qjirrrqi7cck8ibcC.jpg"
        val post =
            feed(
                url = "https://sakurazaka46.com/s/s46/diary/detail/72342?ima=0000&cd=blog",
                descriptionHtml = """<img  src="$first"/><br><img  src="$second"/>""",
                media = UiMedia.Image(first, first, null, 0f, 0f, false),
            ).toDisplayPost()
        assertEquals(listOf(first, second).map { "https://sakurazaka46.com$it" }, post.images.map { it.url })
        assertEquals("https://sakurazaka46.com/", post.images.first().customHeaders?.get("Referer"))
    }

    @Test
    fun clickKeepsFeedEventAndNeverPointsToStatusRoute() {
        val custom = ClickEvent.Deeplink(DeeplinkRoute.Rss.Detail(url = "https://www.example.com/articles/1", title = "Title"))
        val source = feed().copy(clickEvent = custom)
        val post = source.toDisplayPost()
        assertEquals(custom, post.clickEvent)
        assertEquals(UiTimelineV2.Post.MediaClickPolicy.OpenPostClickEvent, post.mediaClickPolicy)
        assertTrue(post.actions.isEmpty())
        assertNull(post.poll)
        assertNull(post.card)
    }

    @Test
    fun unknownCreationTimeDoesNotLeakEpochZero() {
        val post = feed(epochSeconds = 0L).toDisplayPost()
        assertEquals(0L, post.createdAt.value.toEpochMilliseconds())
        assertTrue(post.images.isEmpty())
    }

    @Test
    fun hostParsingHandlesPortsQueriesAndCredentials() {
        assertEquals("example.com", feedHost("https://user@example.com:8080/a?b=c"))
        assertEquals("example.com", feedHost("https://example.com?x=1"))
        assertNull(feedHost("not a url"))
    }
}

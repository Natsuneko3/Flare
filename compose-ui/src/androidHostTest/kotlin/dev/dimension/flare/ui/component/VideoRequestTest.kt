package dev.dimension.flare.ui.component

import dev.dimension.flare.data.model.ProxyRef
import dev.dimension.flare.model.MicroBlogKey
import dev.dimension.flare.ui.model.UiMedia
import kotlinx.collections.immutable.persistentMapOf
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class VideoRequestTest {
    @Test
    fun advancingTransfersDoNotRewindButUserSeeksAndPauseAreExact() {
        val advancing = VideoPlaybackHandoff("key", 1234L, true, muted = true, exactSeek = false)
        assertTrue(advancing.muted)
        assertFalse(advancing.shouldSeek(1400L))
        assertTrue(advancing.shouldSeek(700L))
        assertTrue(VideoPlaybackHandoff("key", 1234L, false, exactSeek = false).shouldSeek(1400L))
        assertTrue(VideoPlaybackHandoff("key", 1234L, true).shouldSeek(1400L))
    }

    private val video =
        UiMedia.Video(
            url = "https://example.org/video",
            thumbnailUrl = "https://example.org/thumbnail",
            description = null,
            height = 720f,
            width = 1280f,
            proxy = ProxyRef.Account(MicroBlogKey("alice", "example.org")),
            customHeaders = persistentMapOf("X-Media" to "fixture"),
        )
    private val prepared = VideoRequest(video, "route")

    @Test
    fun presentationChangesDoNotRequirePreparingTheSourceAgain() {
        val viewer = video.copy(description = "viewer", thumbnailUrl = "", durationMillis = 9000L, width = 1920f, height = 1080f)
        assertTrue(VideoRequest(viewer, "route").canReuseSource(prepared))
        assertTrue(prepared.canReuseSource(prepared))
    }

    @Test
    fun reuseRequiresTheSameRouteAccountHeadersAndUrls() {
        assertFalse(prepared.canReuseSource(null))
        assertFalse(prepared.canReuseSource(prepared.copy(routeKey = "replacement")))
        val changes =
            listOf(
                video.copy(url = "https://example.org/other"),
                video.copy(downloadUrl = "https://cdn.example.org/original"),
                video.copy(proxy = ProxyRef.Account(MicroBlogKey("bob", "example.org"))),
                video.copy(customHeaders = persistentMapOf("X-Media" to "changed")),
                video.copy(customHeaders = null),
            )
        changes.forEach { assertFalse(VideoRequest(it, "route").canReuseSource(prepared)) }
    }
}

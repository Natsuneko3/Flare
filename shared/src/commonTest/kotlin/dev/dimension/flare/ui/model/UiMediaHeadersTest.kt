package dev.dimension.flare.ui.model

import dev.dimension.flare.data.model.ProxyRef
import dev.dimension.flare.model.MicroBlogKey
import kotlinx.collections.immutable.persistentMapOf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull

class UiMediaHeadersTest {
    @Test
    fun customTokenCachesArePartitionedByHeadersAndViewingAccount() {
        val image =
            UiMedia.Image(
                "https://cdn.example/image",
                "https://cdn.example/preview",
                null,
                1f,
                1f,
                false,
                customHeaders = persistentMapOf("X-Media-Token" to "fixture-token", "Referer" to "https://example.com/"),
                proxy = ProxyRef.Account(MicroBlogKey("alice", "example.com")),
            )
        assertNotEquals(image.cacheKey, image.copy(proxy = ProxyRef.Account(MicroBlogKey("bob", "example.com"))).cacheKey)
        assertNotEquals(image.cacheKey, image.copy(customHeaders = persistentMapOf("X-Media-Token" to "other-token")).cacheKey)
        assertEquals(
            image.cacheKey,
            image
                .copy(
                    customHeaders =
                        persistentMapOf(
                            "referer" to "https://example.com/",
                            "x-media-token" to "fixture-token",
                        ),
                ).cacheKey,
        )
        assertFalse(image.cacheKey.contains("fixture-token"))
        assertEquals(image.customHeaders, assertNotNull(image.preview).customHeaders)
    }
    @Test
    fun noHeaderAccountsAreIsolatedEvenForSignedUrlsAndLivePhotos() {
        val url = "https://example.org/image?signature=private"
        val first = ProxyRef.Account(MicroBlogKey("alice", "example.org"))
        val second = ProxyRef.Account(MicroBlogKey("bob", "example.org"))
        val video = UiMedia.Video(url, url, null, 1f, 1f, proxy = first, kind = UiMedia.Video.Kind.LivePhoto, livePhotoCoverUrl = url)
        assertNotEquals(video.cacheKey, video.copy(proxy = second).cacheKey)
        assertNotEquals(video.cacheKeyFor("segment"), video.copy(proxy = second).cacheKeyFor("segment"))
        assertEquals(video.cacheKey, video.livePhotoCover?.cacheKey)
        assertFalse(video.cacheKey.contains("alice"))
        assertFalse(video.cacheKey.contains("private"))
        assertEquals("file:///video", video.copy(url = "file:///video", proxy = ProxyRef.System).cacheKey)
    }
}

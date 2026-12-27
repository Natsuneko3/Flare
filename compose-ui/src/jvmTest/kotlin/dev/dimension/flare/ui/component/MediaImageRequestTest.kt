package dev.dimension.flare.ui.component

import coil3.PlatformContext
import coil3.network.httpHeaders
import coil3.request.ImageRequest
import dev.dimension.flare.data.model.ProxyRef
import dev.dimension.flare.model.MicroBlogKey
import dev.dimension.flare.ui.model.UiMedia
import kotlinx.collections.immutable.ImmutableMap
import kotlinx.collections.immutable.persistentMapOf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

class MediaImageRequestTest {
    private class Headers(
        private val valuesMap: ImmutableMap<String, String> = persistentMapOf("Referer" to "https://www.pinterest.com/"),
    ) : ImmutableMap<String, String> by valuesMap {
        var reads = 0
        override val entries
            get() = valuesMap.entries.also { reads++ }
    }

    private val url = "https://example.org/image.jpg"
    private val image = UiMedia.Image(url, url, null, 640f, 480f, false, Headers())

    private fun request(media: UiMedia) = ImageRequest.Builder(PlatformContext.INSTANCE).media(media, null).build()

    @Test
    fun sameUrlHashesOnceAndForwardsHeaders() {
        val headers = Headers()
        val built = request(image.copy(customHeaders = headers))
        assertEquals("|" + image.cacheKey, built.memoryCacheKey)
        assertEquals(built.memoryCacheKey, built.placeholderMemoryCacheKey?.key)
        assertEquals(image.cacheKey, built.diskCacheKey)
        assertEquals("https://www.pinterest.com/", built.httpHeaders["Referer"])
        assertEquals(2, headers.reads, "Read the headers once for the key and once for the HTTP request")
    }

    @Test
    fun separatePreviewAndRequestIdentitiesStayDistinct() {
        val headers = Headers()
        val original =
            image.copy(
                previewUrl = url + "?small",
                customHeaders = headers,
                proxy = ProxyRef.Account(MicroBlogKey("a", "example.org")),
            )
        val built = request(original)
        assertEquals(3, headers.reads)
        assertEquals("|" + original.preview!!.cacheKey, built.placeholderMemoryCacheKey?.key)
        assertNotEquals(built.memoryCacheKey, built.placeholderMemoryCacheKey?.key)
        val otherAccount = original.copy(proxy = ProxyRef.Account(MicroBlogKey("b", "example.org")))
        val otherHeaders = original.copy(customHeaders = persistentMapOf("Referer" to "other"))
        assertNotEquals(built.diskCacheKey, request(otherAccount).diskCacheKey)
        assertNotEquals(built.diskCacheKey, request(otherHeaders).diskCacheKey)
        assertEquals(url, request(original.copy(customHeaders = null)).diskCacheKey)
    }
}

@file:OptIn(coil3.annotation.ExperimentalCoilApi::class)

package dev.dimension.flare.ui.component

import androidx.datastore.core.DataStore
import coil3.PlatformContext
import coil3.network.httpHeaders
import coil3.request.ImageRequest
import dev.dimension.flare.data.model.ProxyMode
import dev.dimension.flare.data.model.ProxyPolicy
import dev.dimension.flare.data.model.ProxyRef
import dev.dimension.flare.data.model.ProxySettings
import dev.dimension.flare.data.repository.ProxyRepository
import dev.dimension.flare.model.MicroBlogKey
import dev.dimension.flare.ui.model.UiMedia
import kotlinx.collections.immutable.persistentMapOf
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.yield
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.dsl.module
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertSame

class MediaImageRequestTest {
    private val alice = ProxyRef.Account(MicroBlogKey("alice", "example.org"))
    private val bob = ProxyRef.Account(MicroBlogKey("bob", "example.org"))

    @Test
    fun requestKeepsAccountHeadersAndMatchingOrDistinctPreviewKeys() {
        val media =
            UiMedia.Image(
                url = "https://example.org/image",
                previewUrl = "https://example.org/preview",
                description = null,
                width = 100f,
                height = 100f,
                sensitive = false,
                customHeaders = persistentMapOf("X-Media" to "fixture"),
                proxy = alice,
            )

        fun request(image: UiMedia.Image) = ImageRequest.Builder(PlatformContext.INSTANCE).media(image, null).build()

        val original = request(media)
        val publicImage = media.copy(proxy = ProxyRef.Global, customHeaders = null)
        assertEquals(publicImage.url, request(publicImage).data)
        assertNotEquals(media.url, request(media.copy(customHeaders = null)).data)
        assertNotEquals(media.url, original.data)
        assertFalse(original.memoryCachePolicy.readEnabled)
        assertFalse(original.diskCachePolicy.readEnabled)
        assertEquals(media.cacheKey, original.diskCacheKey)
        assertEquals("|${media.cacheKey}", original.memoryCacheKey)
        assertEquals("|${media.preview?.cacheKey}", original.placeholderMemoryCacheKey?.key)
        assertEquals("fixture", original.httpHeaders["X-Media"])
        assertNotEquals(original.diskCacheKey, request(media.copy(proxy = bob)).diskCacheKey)
        assertNotEquals(original.memoryCacheKey, request(media.copy(customHeaders = persistentMapOf("X-Media" to "other"))).memoryCacheKey)
        val same = request(media.copy(previewUrl = media.url))
        assertEquals(same.memoryCacheKey, same.placeholderMemoryCacheKey?.key)
    }

    @Test
    fun concurrentThumbnailsReadSettingsOnceAndRejectRetiredSnapshots() =
        runTest {
            var reads = 0
            val store =
                object : DataStore<ProxySettings> {
                    private var current = ProxySettings()
                    override val data =
                        flow {
                            reads++
                            yield()
                            emit(current)
                        }

                    override suspend fun updateData(transform: suspend (ProxySettings) -> ProxySettings): ProxySettings =
                        transform(current).also { current = it }
                }
            val repository = ProxyRepository(store)
            val snapshots = MediaProxySnapshots()
            startKoin { modules(module { single { repository } }) }
            try {
                repository.selectGlobal(ProxyPolicy(ProxyMode.DIRECT))
                val results = List(12) { async { snapshots.resolve(alice) } }.awaitAll()
                assertEquals(1, reads)
                results.forEach { assertSame(results.first(), it) }
                assertSame(results.first(), snapshots.peek(alice))
                assertNotEquals(results.first().key, snapshots.resolve(bob).key)

                repository.selectGlobal(ProxyPolicy(ProxyMode.SYSTEM))
                assertFalse(results.first().isValid)
                assertNull(snapshots.peek(alice))
                assertNotEquals(results.first().key, snapshots.resolve(alice).key)
                snapshots.clear()
                assertNull(snapshots.peek(alice))
            } finally {
                stopKoin()
            }
        }
}

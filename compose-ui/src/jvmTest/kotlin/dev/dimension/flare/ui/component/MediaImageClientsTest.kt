@file:OptIn(coil3.annotation.ExperimentalCoilApi::class)

package dev.dimension.flare.ui.component

import dev.dimension.flare.data.model.ProxyRef
import dev.dimension.flare.data.network.mediaHttpClient
import dev.dimension.flare.model.MicroBlogKey
import io.ktor.client.HttpClient
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotSame
import kotlin.test.assertSame
import kotlin.test.assertTrue

class MediaImageClientsTest {
    private val alice = ProxyRef.Account(MicroBlogKey("alice", "example.org"))
    private val bob = ProxyRef.Account(MicroBlogKey("bob", "example.org"))
    private val created = mutableListOf<HttpClient>()
    private val clients = MediaImageClients(maxIdle = 1) { proxy -> mediaHttpClient(proxy).also(created::add) }

    private val HttpClient.engineActive: Boolean get() = engine.coroutineContext.job.isActive

    @Test
    fun concurrentReadersShareTheirOwnAccountAndEvictOnlyIdleClients() =
        runTest {
            try {
                clients.use(alice) { first ->
                    clients.use(alice) { assertSame(first, it) }
                    clients.use(bob) { assertNotSame(first, it) }
                    assertEquals(2, created.size)
                    assertTrue(created.first().engineActive)
                }
                assertFalse(created.last().engineActive)
                clients.use(alice) { }
                assertEquals(2, created.size)
            } finally {
                clients.clear()
            }
            assertTrue(created.none { it.engineActive })
        }

    @Test
    fun trimAndCancellationRetireTheRightGenerationAfterTheLastReader() =
        runTest {
            val reader = launch(start = CoroutineStart.UNDISPATCHED) { clients.use(alice) { awaitCancellation() } }
            try {
                clients.clear()
                assertTrue(created.single().engineActive)
                clients.use(alice) {
                    reader.cancelAndJoin()
                    assertEquals(2, created.size)
                    assertFalse(created.first().engineActive)
                    assertTrue(created.last().engineActive)
                }
                clients.use(alice) { }
                assertEquals(2, created.size)
            } finally {
                reader.cancelAndJoin()
                clients.clear()
            }
            assertTrue(created.none { it.engineActive })
        }
}

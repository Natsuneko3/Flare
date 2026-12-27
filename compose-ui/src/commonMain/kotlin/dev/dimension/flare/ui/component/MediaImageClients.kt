@file:OptIn(coil3.annotation.ExperimentalCoilApi::class)

package dev.dimension.flare.ui.component

import coil3.network.NetworkClient
import coil3.network.ktor3.asNetworkClient
import dev.dimension.flare.data.model.ProxyRef
import dev.dimension.flare.data.network.ProxyNetwork
import dev.dimension.flare.data.network.ProxySnapshot
import dev.dimension.flare.data.network.mediaHttpClient
import io.ktor.client.HttpClient
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

internal val mediaImageClients = MediaImageClients()
internal val mediaProxySnapshots = MediaProxySnapshots()

public suspend fun trimMediaImageResources() {
    mediaProxySnapshots.clear()
    mediaImageClients.clear()
}

// Only share the routing client. ProxyRoutingEngine still resolves the current connection
// and authentication for every request, including redirects.
internal class MediaImageClients(
    private val maxIdle: Int = 4,
    private val create: (ProxyRef) -> HttpClient = ::mediaHttpClient,
) {
    private class Entry(
        val client: HttpClient,
    ) {
        val network = client.asNetworkClient()
        var users = 0

        fun close() {
            try {
                client.close()
            } finally {
                client.engine.close()
            }
        }
    }

    private val mutex = Mutex()
    private val clients = linkedMapOf<ProxyRef, Entry>()

    suspend fun <T> use(
        proxy: ProxyRef,
        block: suspend (NetworkClient) -> T,
    ): T {
        val entry =
            mutex.withLock {
                clients.getOrPut(proxy) { Entry(create(proxy)) }.also { it.users++ }
            }
        try {
            return block(entry.network)
        } finally {
            withContext(NonCancellable) { release(proxy, entry)?.close() }
        }
    }

    private suspend fun release(
        proxy: ProxyRef,
        entry: Entry,
    ): Entry? =
        mutex.withLock {
            if (--entry.users != 0) return@withLock null
            // Trim may have retired this client while its response body was in use.
            if (clients[proxy] !== entry) return@withLock entry
            clients.remove(proxy)
            clients[proxy] = entry
            if (clients.values.count { it.users == 0 } <= maxIdle) return@withLock null
            clients.remove(clients.entries.first { it.value.users == 0 }.key)
        }

    suspend fun clear() {
        val idle =
            mutex.withLock {
                clients.values.filter { it.users == 0 }.also { clients.clear() }
            }
        idle.forEach { it.close() }
    }
}

// Avoid queuing a DataStore read for every thumbnail in a row. Only ProxyNetwork can
// create a snapshot and its invalidation signal remains authoritative.
internal class MediaProxySnapshots {
    private companion object {
        const val MAX_SNAPSHOTS = 8
    }

    private val mutex = Mutex()
    private val snapshots = MutableStateFlow<Map<ProxyRef, ProxySnapshot>>(emptyMap())

    fun peek(proxy: ProxyRef): ProxySnapshot? = snapshots.value[proxy]?.takeIf { it.isValid }

    suspend fun resolve(proxy: ProxyRef): ProxySnapshot =
        mutex.withLock {
            peek(proxy) ?: ProxyNetwork.snapshot(proxy).also { snapshot ->
                val current = snapshots.value.filterValues { it.isValid }
                val retained = if (current.size >= MAX_SNAPSHOTS) current - current.keys.first() else current
                snapshots.value = retained + (proxy to snapshot)
            }
        }

    suspend fun clear() {
        mutex.withLock { snapshots.value = emptyMap() }
    }
}

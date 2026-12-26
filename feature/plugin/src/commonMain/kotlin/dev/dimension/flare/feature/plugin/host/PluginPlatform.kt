package dev.dimension.flare.feature.plugin.host

import dev.dimension.flare.data.model.ProxyRef
import dev.dimension.flare.data.network.proxyHttpClientEngine

internal expect fun platformUuid(): String

internal expect fun platformSecureRandom(size: Int): ByteArray

internal expect val supportsPluginSettingsPage: Boolean

public fun createKtorPluginHttpTransport(): KtorPluginHttpTransport =
    KtorPluginHttpTransport(proxyHttpClientEngine(ProxyRef.Global, plugin = true))

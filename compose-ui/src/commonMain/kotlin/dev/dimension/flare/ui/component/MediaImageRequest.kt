@file:OptIn(coil3.annotation.ExperimentalCoilApi::class)

package dev.dimension.flare.ui.component

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import coil3.Extras
import coil3.compose.LocalPlatformContext
import coil3.network.NetworkClient
import coil3.network.NetworkFetcher
import coil3.network.NetworkHeaders
import coil3.network.NetworkRequest
import coil3.network.NetworkResponse
import coil3.network.NetworkResponseBody
import coil3.network.httpHeaders
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.crossfade
import dev.dimension.flare.data.model.ProxyRef
import dev.dimension.flare.data.network.ProxyNetwork
import dev.dimension.flare.data.network.ProxySnapshot
import dev.dimension.flare.ui.model.UiMedia
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.job
import okio.Buffer
import okio.BufferedSink
import okio.FileSystem
import okio.ForwardingSink
import okio.Path
import okio.buffer

private val routeFailure = Extras.Key<Boolean>(false)
public val ImageRequest.mediaRouteFailed: Boolean get() = extras[routeFailure] == true
private val imageRoute = Extras.Key<ProxySnapshot?>(null)

public suspend fun <T> ImageRequest.withActiveMediaRoute(block: suspend () -> T): T {
    val snapshot = extras[imageRoute] ?: return block()
    return coroutineScope {
        val job = coroutineContext.job
        val dispose = snapshot.onInvalidated { job.cancel() }
        try {
            job.ensureActive()
            block().also { job.ensureActive() }
        } finally {
            dispose()
        }
    }
}

private val imageProxy = Extras.Key<ProxyRef>(ProxyRef.Unbound)
private val downloadProgressListener = Extras.Key<((Float?) -> Unit)?>(null)

/** Reports the fraction of the response body received, or null until its size is known. */
public fun ImageRequest.Builder.onMediaDownloadProgress(listener: (Float?) -> Unit): ImageRequest.Builder =
    apply { extras[downloadProgressListener] = listener }

public val ImageRequest.mediaDownloadProgressListener: ((Float?) -> Unit)?
    get() = extras[downloadProgressListener]

public fun proxyImageFetcherFactory(): NetworkFetcher.Factory =
    NetworkFetcher.Factory(
        networkClient = {
            object : NetworkClient {
                override suspend fun <T> executeRequest(
                    request: NetworkRequest,
                    block: suspend (NetworkResponse) -> T,
                ): T =
                    mediaImageClients.use(request.extras[imageProxy] ?: ProxyRef.Unbound) { client ->
                        val onProgress = request.extras[downloadProgressListener]
                        onProgress?.invoke(null)
                        client.executeRequest(request) { response ->
                            block(if (onProgress == null) response else response.reportingProgress(onProgress))
                        }
                    }
            }
        },
    )

internal fun NetworkResponse.reportingProgress(onProgress: (Float) -> Unit): NetworkResponse {
    val source = body ?: return this
    val length = headers["Content-Length"]?.toLongOrNull() ?: return this
    val encoding = headers["Content-Encoding"]
    if (code != 200 || length <= 0 || headers["Transfer-Encoding"] != null ||
        (encoding != null && !encoding.equals("identity", ignoreCase = true))
    ) {
        return this
    }

    onProgress(0f)
    return copy(
        body =
            object : NetworkResponseBody by source {
                override suspend fun writeTo(sink: BufferedSink) {
                    var received = 0L
                    var last = 0f
                    val counting =
                        object : ForwardingSink(sink) {
                            override fun write(
                                source: Buffer,
                                byteCount: Long,
                            ) {
                                super.write(source, byteCount)
                                received += byteCount
                                val fraction = (received.toDouble() / length).toFloat().coerceIn(0f, 1f)
                                if (fraction - last >= 0.01f || (fraction == 1f && last != 1f)) {
                                    last = fraction
                                    onProgress(fraction)
                                }
                            }
                        }.buffer()
                    source.writeTo(counting)
                    counting.emit()
                }

                override suspend fun writeTo(
                    fileSystem: FileSystem,
                    path: Path,
                ) {
                    fileSystem.sink(path).buffer().use { writeTo(it) }
                }
            },
    )
}

public fun ImageRequest.Builder.media(
    data: UiMedia,
    snapshot: ProxySnapshot?,
): ImageRequest.Builder =
    apply {
        // Public icons can still use the local image loader. Their actual network requests
        // always go through imageProxy. Never apply this exception to a retired snapshot.
        val publicAsset =
            snapshot == null && data.customHeaders.isNullOrEmpty() &&
                (data.proxy == ProxyRef.Global || data.proxy == ProxyRef.System)
        if (data.isRemote && !publicAsset && snapshot?.isValid != true) {
            extras[routeFailure] = true
            // A null model cannot hit Coil or its network fetcher.
            data(null)
            memoryCachePolicy(CachePolicy.DISABLED)
            diskCachePolicy(CachePolicy.DISABLED)
        } else {
            data(data.url)
        }
        extras[imageProxy] = data.proxy
        extras[imageRoute] = snapshot
        val cacheKey = data.cacheKey
        val prefix = snapshot?.key.orEmpty() + "|"
        val previewKey = data.preview?.let { if (it.url == data.url) cacheKey else it.cacheKey }
        val animated = data is UiMedia.Gif
        memoryCacheKey(prefix + (if (animated) "gif|" else "") + cacheKey)
        placeholderMemoryCacheKey(previewKey?.let { prefix + it })
        diskCacheKey(cacheKey)
        httpHeaders(
            NetworkHeaders
                .Builder()
                .apply {
                    data.customHeaders?.forEach { (key, value) -> set(key, value) }
                }.build(),
        )
    }

@Composable
public fun rememberMediaProxySnapshot(
    media: UiMedia?,
    retry: Int = 0,
): Result<ProxySnapshot>? {
    if (media?.isRemote != true) return null
    val proxy = media.proxy
    // An unrelated route change or a trim must not retire a valid in-use player.
    val route by key(proxy, retry) {
        produceState<Result<ProxySnapshot>?>(mediaProxySnapshots.peek(proxy)?.let { Result.success(it) }) {
            ProxyNetwork.changes.collect {
                if (value?.getOrNull()?.isValid == true) return@collect
                value = null
                value =
                    try {
                        Result.success(mediaProxySnapshots.resolve(proxy))
                    } catch (error: CancellationException) {
                        throw error
                    } catch (error: Exception) {
                        Result.failure(error)
                    }
            }
        }
    }
    return route
}

@Composable
public fun rememberMediaImageRequest(
    media: UiMedia?,
    crossfade: Boolean = true,
    retry: Int = 0,
): ImageRequest {
    val context = LocalPlatformContext.current
    val route = rememberMediaProxySnapshot(media, retry)
    val allowHardware = LocalNetworkImageAllowHardware.current
    return remember(media, route, context, allowHardware, crossfade) {
        ImageRequest
            .Builder(context)
            .apply {
                if (media != null && (!media.isRemote || route != null)) media(media, route?.getOrNull())
            }.crossfade(crossfade && allowHardware)
            .applyAllowHardware(allowHardware)
            .build()
    }
}

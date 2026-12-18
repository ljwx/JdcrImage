package com.jdcr.image

import coil3.ImageLoader
import coil3.PlatformContext
import coil3.decode.DataSource
import coil3.fetch.Fetcher
import coil3.fetch.SourceFetchResult
import coil3.memory.MemoryCache
import coil3.network.HttpException
import coil3.network.NetworkHeaders
import coil3.network.httpHeaders
import coil3.network.ktor3.KtorNetworkFetcherFactory
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.crossfade
import coil3.request.maxBitmapSize
import coil3.serviceLoaderEnabled
import coil3.size.Size
import io.ktor.client.HttpClient
import kotlinx.coroutines.CancellationException
import okio.Buffer
import okio.buffer

internal class Engine(private val context: PlatformContext, memoryBytes: Long) {
    private val client = lazy { HttpClient { followRedirects = false } }
    val loader = ImageLoader.Builder(context)
        .serviceLoaderEnabled(false)
        .components {
            add(KtorNetworkFetcherFactory(httpClient = { client.value }))
            add(Fetcher.Factory<ImageSource.Platform> { source, _, _ ->
                Fetcher { readSource { source.fetchImage() } }
            })
            add(Fetcher.Factory<ImageSource.Stream> { source, options, _ ->
                Fetcher {
                    val stream = readSource { source.open() }
                    SourceFetchResult(
                        source = coil3.decode.ImageSource(stream.buffer(), options.fileSystem),
                        mimeType = null,
                        dataSource = DataSource.MEMORY,
                    )
                }
            })
            add(Fetcher.Factory<ImageSource.Custom> { source, options, _ ->
                Fetcher {
                    val data = readSource { source.read() }
                    SourceFetchResult(
                        source = coil3.decode.ImageSource(Buffer().write(data), options.fileSystem),
                        mimeType = null,
                        dataSource = DataSource.MEMORY,
                    )
                }
            })
        }
        .memoryCache {
            if (memoryBytes == 0L) null else MemoryCache.Builder().maxSizeBytes(memoryBytes).build()
        }
        .build()

    fun request(input: JdcrImageRequest, fadeMillis: Int): ImageRequest {
        val builder = ImageRequest.Builder(context)
        val model: Any = when (val source = input.source) {
            is ImageSource.Url -> {
                val headers = NetworkHeaders.Builder()
                source.headers.forEach { (key, value) -> headers[key] = value }
                builder.httpHeaders(headers.build())
                source.url
            }
            is ImageSource.Local -> source.location
            is ImageSource.Bytes -> ImageSource.Custom { source.read() }
            is ImageSource.Custom, is ImageSource.Stream, is ImageSource.Platform -> source
        }
        val cache = input.effectiveCache()
        if (cache != ImageCache.Default) builder.diskCachePolicy(CachePolicy.DISABLED)
        if (cache == ImageCache.None) builder.memoryCachePolicy(CachePolicy.DISABLED)
        if (cache != ImageCache.None && input.cacheKey != null) {
            builder.memoryCacheKey("jdcr:" + input.cacheKey)
            if (cache == ImageCache.Default) builder.diskCacheKey("jdcr:" + input.cacheKey)
        }
        input.size?.let { builder.size(it.width, it.height).maxBitmapSize(Size(it.width, it.height)) }
        return builder.data(model).crossfade(fadeMillis.coerceIn(0, 1000)).build()
    }

    fun close() {
        loader.shutdown()
        if (client.isInitialized()) client.value.close()
    }
}

internal expect suspend fun ImageSource.Platform.fetchImage(): coil3.fetch.ImageFetchResult?

private class ReadFailed : Exception()

private inline fun <T : Any> readSource(read: () -> T?): T = try {
    read() ?: throw ReadFailed()
} catch (cancel: CancellationException) {
    throw cancel
} catch (_: Exception) {
    throw ReadFailed()
}

internal fun classify(error: Throwable, source: ImageSource): ImageFailure = when (error) {
    is CancellationException -> throw error
    is ReadFailed -> ImageFailure.Read
    is HttpException -> when (error.response.code) {
        401, 403 -> ImageFailure.AccessDenied
        404, 410 -> ImageFailure.NotFound
        else -> ImageFailure.Network
    }
    is okio.IOException -> if (source is ImageSource.Url) ImageFailure.Network else ImageFailure.Read
    else -> ImageFailure.Decode
}

package com.jdcr.image

enum class ImageCache { Default, Memory, None }

data class ImageSize(val width: Int, val height: Int)

enum class ImageFailure { InvalidRequest, AccessDenied, NotFound, Network, Read, Decode }

sealed interface ImageState {
    data object Loading : ImageState
    data class Ready(val size: ImageSize, val memoryHit: Boolean) : ImageState
    data class Failed(val reason: ImageFailure) : ImageState
}

/** size 以像素计，默认跟随组件约束。cacheKey 应包含资源版本，不得包含凭据。 */
data class JdcrImageRequest(
    val source: ImageSource,
    val size: ImageSize? = null,
    val cache: ImageCache = ImageCache.Default,
    val cacheKey: String? = null,
) {
    fun isValid(): Boolean {
        if (size != null && (size.width !in 1..8192 || size.height !in 1..8192)) return false
        if (cacheKey != null && cacheKey.isBlank()) return false
        return when (source) {
            is ImageSource.Url -> source.isValid()
            is ImageSource.Local -> source.location.startsWith("/") ||
                listOf("file:", "content:", "android.resource:", "jar:").any { source.location.startsWith(it) }
            else -> true
        }
    }

    /** 含请求头或签名参数的内容只供当前请求使用。 */
    fun effectiveCache(): ImageCache = when {
        cache == ImageCache.None -> ImageCache.None
        source is ImageSource.Url ->
            if (source.headers.isNotEmpty() || '?' in source.url || '#' in source.url) ImageCache.None else cache
        source is ImageSource.Local || cacheKey != null -> ImageCache.Memory
        else -> ImageCache.None
    }

    override fun toString() = "JdcrImageRequest(size=$size, cache=$cache)"
}

private fun ImageSource.Url.isValid(): Boolean {
    val scheme = url.substringBefore("://")
    val host = url.substringAfter("://", "").takeWhile { it !in "/?#" }
    if (scheme !in setOf("https", "http") || host.isBlank() || '@' in host) return false
    if (url.any { it.isWhitespace() || it.isISOControl() || it == '\\' }) return false
    if (headers.isNotEmpty() && scheme != "https") return false
    return headers.all { (key, value) ->
        key.isNotEmpty() && key.all { it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' || it == '-' } &&
            key.lowercase() !in setOf("host", "content-length", "transfer-encoding") &&
            value.none { it.isISOControl() }
    }
}

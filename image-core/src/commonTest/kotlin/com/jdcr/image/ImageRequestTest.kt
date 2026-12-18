package com.jdcr.image

import kotlin.test.*

class ImageRequestTest {
    @Test fun privateUrlsCannotEnableCoilCache() {
        val url = "https://images.example/one"
        val headers = mutableMapOf("Authorization" to "Bearer secret")
        val source = ImageSource.Url(url, headers)
        headers.clear()
        val request = JdcrImageRequest(source, cacheKey = "private")
        assertTrue(request.isValid())
        assertEquals("Bearer secret", source.headers["Authorization"])
        assertEquals(ImageCache.None, request.effectiveCache())
        assertEquals(ImageCache.None, request.copy(source = ImageSource.Url("$url?sig=secret")).effectiveCache())
        assertFalse(request.toString().contains("private"))
        assertFalse(source.toString().contains("secret"))
    }

    @Test fun rejectUnsafeInputBeforeDispatch() {
        for (url in listOf("file:///secret", "https://", "https://a b/c", "https://a@b.com/x")) {
            assertFalse(JdcrImageRequest(ImageSource.Url(url)).isValid())
        }
        fun valid(url: String, value: String) =
            JdcrImageRequest(ImageSource.Url(url, mapOf("X-Key" to value))).isValid()
        assertFalse(valid("http://example.com", "token"))
        assertFalse(valid("https://example.com", "a\r\nInjected: 1"))
        assertFalse(JdcrImageRequest(ImageSource.Local("https://example.com")).isValid())
        assertFalse(JdcrImageRequest(ImageSource.Local("/photo"), ImageSize(0, 12)).isValid())
        assertFalse(JdcrImageRequest(ImageSource.Local("/photo"), cacheKey = " " ).isValid())
    }

    @Test fun customSourceRequiresAnExplicitCacheIdentity() {
        val request = JdcrImageRequest(ImageSource.Custom { byteArrayOf() })
        assertEquals(ImageCache.None, request.effectiveCache())
        assertEquals(ImageCache.Memory, request.copy(cacheKey = "v1").effectiveCache())
        assertEquals(ImageCache.None, request.copy(cache = ImageCache.None, cacheKey = "v1").effectiveCache())
        assertEquals(ImageCache.Memory, request.copy(source = ImageSource.Local("file:///photo")).effectiveCache())
        val public = request.copy(source = ImageSource.Url("https://a.example/x"))
        assertEquals(ImageCache.Default, public.effectiveCache())
        assertEquals(ImageCache.Memory, public.copy(cache = ImageCache.Memory).effectiveCache())
    }

    @Test fun byteSourceOwnsItsSnapshot() {
        val data = byteArrayOf(9)
        val source = ImageSource.Bytes(data)
        data[0] = 5
        source.read()[0] = 0
        assertEquals(9, source.read().single().toInt())
    }
}

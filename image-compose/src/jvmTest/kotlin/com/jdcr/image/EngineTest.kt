package com.jdcr.image

import coil3.network.httpHeaders
import coil3.PlatformContext
import coil3.decode.DataSource
import coil3.request.ErrorResult
import coil3.request.SuccessResult
import com.sun.net.httpserver.HttpServer
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.net.InetSocketAddress
import java.util.concurrent.atomic.AtomicInteger
import javax.imageio.ImageIO
import kotlinx.coroutines.*
import kotlin.test.*

internal fun samplePng() = ByteArrayOutputStream().also {
    ImageIO.write(BufferedImage(48, 24, BufferedImage.TYPE_INT_RGB), "png", it)
}.toByteArray()

class EngineTest {
    private val engine = Engine(PlatformContext.INSTANCE, 4_000_000)
    @AfterTest fun close() = engine.close()

    private suspend fun execute(request: JdcrImageRequest) =
        engine.loader.execute(engine.request(request, 0))

    @Test fun privateHeadersStayOnRequestAndDisableBothCaches() {
        val source = ImageSource.Url("https://example.com/img", mapOf("Authorization" to "test"))
        val request = engine.request(JdcrImageRequest(source, ImageSize(80, 60), cacheKey = "v1"), 0)
        assertEquals("test", request.httpHeaders["Authorization"])
        assertEquals(coil3.request.CachePolicy.DISABLED, request.memoryCachePolicy)
        assertEquals(coil3.request.CachePolicy.DISABLED, request.diskCachePolicy)
        assertNull(request.memoryCacheKey)
    }

    @Test fun bytesAndFileDecode() = runBlocking {
        val file = kotlin.io.path.createTempFile(suffix = ".png").toFile()
        try {
            file.writeBytes(samplePng())
            for (source in listOf(ImageSource.Local(file.absolutePath), ImageSource.Bytes(file.readBytes()))) {
                val result = assertIs<SuccessResult>(execute(JdcrImageRequest(source)))
                assertEquals(48, result.image.width)
                assertEquals(24, result.image.height)
            }
        } finally {
            file.delete()
        }
        Unit
    }

    @Test fun customFetchCanFailThenHitMemory() = runBlocking {
        var reads = 0
        val source = ImageSource.Custom { if (++reads == 1) error("offline") else samplePng() }
        val request = JdcrImageRequest(source, cacheKey = "sample")
        val error = assertIs<ErrorResult>(execute(request))
        assertEquals(ImageFailure.Read, classify(error.throwable, source))
        assertIs<SuccessResult>(execute(request))
        assertEquals(DataSource.MEMORY_CACHE, assertIs<SuccessResult>(execute(request)).dataSource)
        assertEquals(2, reads)
    }

    @Test fun repeatedRequestsRespectCachePolicy() = runBlocking {
        var reads = 0
        val data = samplePng()
        val source = ImageSource.Custom { reads++; data }
        val request = JdcrImageRequest(source, cacheKey = "repeat")
        assertIs<SuccessResult>(execute(request))
        repeat(100) {
            assertEquals(DataSource.MEMORY_CACHE, assertIs<SuccessResult>(execute(request)).dataSource)
        }
        assertEquals(1, reads)
        repeat(100) {
            assertIs<SuccessResult>(execute(request.copy(cache = ImageCache.None)))
        }
        assertEquals(101, reads)
    }

    @Test fun cancellationStopsRead() = runBlocking {
        val started = CompletableDeferred<Unit>()
        val closed = CompletableDeferred<Unit>()
        val operation = launch {
            execute(JdcrImageRequest(ImageSource.Custom {
                started.complete(Unit)
                try { awaitCancellation() } finally { closed.complete(Unit) }
            }))
        }
        withTimeout(5000) { started.await(); operation.cancelAndJoin(); closed.await() }
        assertTrue(operation.isCancelled)
    }

    @Test fun networkHandlesErrorsAndBypassesPrivateCache() = runBlocking {
        val hits = AtomicInteger()
        val data = samplePng()
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { call ->
            hits.incrementAndGet()
            call.sendResponseHeaders(call.requestURI.path.drop(1).toInt(), data.size.toLong())
            call.responseBody.use { it.write(data) }
        }
        server.start()
        try {
            val root = "http://127.0.0.1:${server.address.port}"
            for ((code, reason) in mapOf(401 to ImageFailure.AccessDenied, 404 to ImageFailure.NotFound, 500 to ImageFailure.Network)) {
                val source = ImageSource.Url("$root/$code")
                val error = assertIs<ErrorResult>(execute(JdcrImageRequest(source, cache = ImageCache.None)))
                assertEquals(reason, classify(error.throwable, source))
            }
            val private = JdcrImageRequest(ImageSource.Url("$root/200?sig=test"))
            repeat(2) { assertIs<SuccessResult>(execute(private)) }
            assertEquals(5, hits.get())
        } finally {
            server.stop(0)
        }
    }
}

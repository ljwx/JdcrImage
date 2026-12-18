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

    @Test fun streamOwnershipOnDecodeCacheFailureAndCancellation() = runBlocking {
        var opened = 0
        var closed = 0
        fun stream(bytes: ByteArray) = ImageSource.Stream {
            opened++
            object : okio.ForwardingSource(okio.Buffer().write(bytes)) {
                override fun close() {
                    closed++
                    super.close()
                }
            }
        }
        val input = JdcrImageRequest(stream(samplePng()), cacheKey = "stream")
        assertIs<SuccessResult>(execute(input))
        assertEquals(1, closed)
        assertEquals(DataSource.MEMORY_CACHE, assertIs<SuccessResult>(execute(input)).dataSource)
        assertEquals(1, opened)
        assertIs<ErrorResult>(execute(JdcrImageRequest(stream(byteArrayOf(0)))))
        assertEquals(2, closed)
        val source = ImageSource.Stream { error("offline") }
        val failure = assertIs<ErrorResult>(execute(JdcrImageRequest(source)))
        assertEquals(ImageFailure.Read, classify(failure.throwable, source))

        val started = CompletableDeferred<Unit>()
        val finished = CompletableDeferred<Unit>()
        val job = launch {
            execute(JdcrImageRequest(ImageSource.Stream {
                started.complete(Unit)
                try { awaitCancellation() } finally { finished.complete(Unit) }
            }))
        }
        withTimeout(5000) { started.await(); job.cancelAndJoin(); finished.await() }
        assertTrue(job.isCancelled)
    }

    @Test fun cancellationDuringDecodeClosesOpenedStream() = runBlocking {
        val started = CompletableDeferred<Unit>()
        val release = java.util.concurrent.CountDownLatch(1)
        val closed = AtomicInteger()
        val source = ImageSource.Stream {
            object : okio.ForwardingSource(okio.Buffer().write(samplePng())) {
                override fun read(sink: okio.Buffer, byteCount: Long): Long {
                    started.complete(Unit)
                    release.await(5, java.util.concurrent.TimeUnit.SECONDS)
                    return super.read(sink, byteCount)
                }

                override fun close() {
                    closed.incrementAndGet()
                    super.close()
                }
            }
        }
        val job = launch { execute(JdcrImageRequest(source)) }
        try {
            withTimeout(5000) { started.await() }
            job.cancel()
        } finally {
            release.countDown()
        }
        withTimeout(5000) { job.join() }
        assertTrue(job.isCancelled)
        assertEquals(1, closed.get())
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

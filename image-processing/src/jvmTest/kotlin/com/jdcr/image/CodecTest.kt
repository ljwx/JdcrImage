package com.jdcr.image

import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import javax.imageio.ImageIO
import kotlinx.coroutines.runBlocking
import kotlin.test.*

class CodecTest {
    private val png = ByteArrayOutputStream().also { out ->
        val image = BufferedImage(80, 40, BufferedImage.TYPE_INT_ARGB)
        for (y in 0 until 40) for (x in 20 until 60) image.setRGB(x, y, 0xff339922.toInt())
        ImageIO.write(image, "png", out)
    }.toByteArray()

    @Test fun fitPreservesAlphaAndAspect() = runBlocking {
        val edit = ImageEdit(40, 40, format = ImageFormat.Png)
        val output = assertIs<EditResult.Success>(processImage(png, edit)).image
        val bitmap = ImageIO.read(output.bytes.inputStream())
        assertEquals(40, bitmap.width)
        assertEquals(20, bitmap.height)
        assertEquals(0, bitmap.getRGB(1, 1) ushr 24)
        assertEquals(output.height, bitmap.height)
    }

    @Test fun croppedJpegUsesCenterPixels() = runBlocking {
        val edit = ImageEdit(24, 24, centerCrop = true, quality = 96)
        val output = assertIs<EditResult.Success>(processImage(png, edit)).image
        val bitmap = ImageIO.read(output.bytes.inputStream())
        assertEquals(24, output.width)
        assertEquals(24, bitmap.height)
        assertEquals(0xff, output.bytes.first().toInt() and 255)
        assertTrue((bitmap.getRGB(1, 12) shr 8 and 255) in 145..160)
    }

    @Test fun portraitJpegHasRequestedPixelDimensions() = runBlocking {
        val jpeg = ByteArrayOutputStream().also {
            ImageIO.write(BufferedImage(4000, 3000, BufferedImage.TYPE_INT_RGB), "jpeg", it)
        }.toByteArray()
        val edit = ImageEdit(1080, 1920, centerCrop = true)
        val output = assertIs<EditResult.Success>(processImage(jpeg, edit)).image
        val bitmap = ImageIO.read(output.bytes.inputStream())
        assertEquals(1080, bitmap.width)
        assertEquals(1920, bitmap.height)
        assertEquals(bitmap.width, output.width)
        assertEquals(bitmap.height, output.height)
    }

    @Test fun fullHdThumbnailBaseline() = runBlocking {
        val jpeg = ByteArrayOutputStream().also { stream ->
            val image = BufferedImage(1920, 1080, BufferedImage.TYPE_INT_RGB)
            for (y in 0 until image.height) for (x in 0 until image.width) {
                image.setRGB(x, y, ((x and 255) shl 16) or ((y and 255) shl 8) or ((x xor y) and 255))
            }
            ImageIO.write(image, "jpeg", stream)
        }.toByteArray()
        val edit = ImageEdit(320, 180)
        suspend fun thumbnail(): Long {
            val start = System.nanoTime()
            val result = processImage(jpeg, edit)
            val elapsed = System.nanoTime() - start
            val output = assertIs<EditResult.Success>(result).image
            assertEquals(320, output.width)
            assertEquals(180, output.height)
            return elapsed
        }
        repeat(4) { thumbnail() }
        val times = List(20) { thumbnail() }.sorted()
        println("JPEG 1920x1080 -> 320x180, median=${(times[9] + times[10]) / 2e6} ms, p95=${times[18] / 1e6} ms")
    }

    @Test fun badInputIsRecoverable() = runBlocking {
        val edit = ImageEdit(10, 10)
        assertEquals(EditResult.Failure(EditFailure.InvalidImage), processImage(byteArrayOf(1, 2), edit))
        assertEquals(EditResult.Failure(EditFailure.InvalidOptions), processImage(png, edit.copy(quality = 101)))
        assertEquals(EditResult.Failure(EditFailure.InvalidOptions), processImage(png, edit.copy(maxWidth = -1)))
    }
}

package com.jdcr.image

import org.jetbrains.skia.*
import org.jetbrains.skia.impl.use

internal actual fun transform(bytes: ByteArray, edit: ImageEdit): EditResult {
    val info = Data.makeFromBytes(bytes).use { data -> Codec.makeFromData(data).use { it.imageInfo } }
    return edit.withPlan(info.width, info.height) { p ->
        val jpeg = edit.format == ImageFormat.Jpeg
        val format = if (jpeg) EncodedImageFormat.JPEG else EncodedImageFormat.PNG
        Image.makeFromEncoded(bytes).use { image ->
            Surface.makeRasterN32Premul(p.outW, p.outH).use { surface ->
                surface.canvas.clear(if (jpeg) Color.WHITE else Color.TRANSPARENT)
                val source = Rect.makeXYWH(p.left.toFloat(), p.top.toFloat(), p.width.toFloat(), p.height.toFloat())
                val dst = Rect.makeWH(p.outW.toFloat(), p.outH.toFloat())
                surface.canvas.drawImageRect(image, source, dst, SamplingMode.LINEAR, null, true)
                surface.makeImageSnapshot().use { it.encodeToData(format, edit.quality)?.use { data -> data.bytes } }
            }
        }
    }
}

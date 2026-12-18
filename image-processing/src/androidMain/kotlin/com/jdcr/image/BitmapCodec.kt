package com.jdcr.image

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import java.io.ByteArrayOutputStream

internal actual fun transform(bytes: ByteArray, edit: ImageEdit): EditResult {
    val info = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, info)
    return edit.withPlan(info.outWidth, info.outHeight) { p ->
        val options = BitmapFactory.Options().apply { inSampleSize = p.sampleSize }
        val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
            ?: return EditResult.Failure(EditFailure.InvalidImage)
        try {
            val output = Bitmap.createBitmap(p.outW, p.outH, Bitmap.Config.ARGB_8888)
            try {
                val canvas = Canvas(output)
                val jpeg = edit.format == ImageFormat.Jpeg
                if (jpeg) canvas.drawColor(Color.WHITE)
                val crop = p.sampled(info.outWidth, info.outHeight, bitmap.width, bitmap.height)
                val source = Rect(crop.left, crop.top, crop.left + crop.width, crop.top + crop.height)
                canvas.drawBitmap(bitmap, source, Rect(0, 0, p.outW, p.outH), Paint(Paint.FILTER_BITMAP_FLAG))
                val format = if (jpeg) Bitmap.CompressFormat.JPEG else Bitmap.CompressFormat.PNG
                val buffer = ByteArrayOutputStream()
                if (output.compress(format, edit.quality, buffer)) buffer.toByteArray() else null
            } finally {
                output.recycle()
            }
        } finally {
            bitmap.recycle()
        }
    }
}

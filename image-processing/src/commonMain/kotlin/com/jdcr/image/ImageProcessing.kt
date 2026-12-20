package com.jdcr.image

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlin.math.min
import kotlin.math.roundToInt

enum class ImageFormat { Jpeg, Png }

/** 中心裁剪且原图两边足够时输出指定尺寸，原图不足时只裁剪，不放大。 */
data class ImageEdit(
    val maxWidth: Int,
    val maxHeight: Int,
    val centerCrop: Boolean = false,
    val format: ImageFormat = ImageFormat.Jpeg,
    val quality: Int = 85,
)

class EncodedImage internal constructor(val bytes: ByteArray, val width: Int, val height: Int)

enum class EditFailure { InvalidOptions, TooLarge, InvalidImage, EncodeFailed }

sealed interface EditResult {
    class Success(val image: EncodedImage) : EditResult
    data class Failure(val reason: EditFailure) : EditResult
}

private val processingDispatcher = Dispatchers.Default.limitedParallelism(2)

/** 单帧处理，输出遵守尺寸上限，不放大。调用方在返回前不得改写输入。 */
suspend fun processImage(bytes: ByteArray, edit: ImageEdit): EditResult = withContext(processingDispatcher) {
    when {
        edit.maxWidth <= 0 || edit.maxHeight <= 0 || edit.quality !in 0..100 ->
            EditResult.Failure(EditFailure.InvalidOptions)
        bytes.isEmpty() -> EditResult.Failure(EditFailure.InvalidImage)
        bytes.size > 32 * 1024 * 1024 -> EditResult.Failure(EditFailure.TooLarge)
        else -> try {
            transform(bytes, edit).also { ensureActive() }
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Exception) {
            ensureActive()
            EditResult.Failure(EditFailure.InvalidImage)
        }
    }
}

internal data class Plan(val left: Int, val top: Int, val width: Int, val height: Int, val outW: Int, val outH: Int) {
    // 按裁剪后仍需保留的像素选择采样倍率。
    val sampleSize: Int get() = min(width / outW, height / outH).takeHighestOneBit().coerceAtLeast(1)

    fun sampled(fullW: Int, fullH: Int, actualW: Int, actualH: Int): Plan {
        if (fullW == actualW && fullH == actualH) return this
        val w = (width.toDouble() * actualW / fullW).roundToInt().coerceIn(1, actualW)
        val h = (height.toDouble() * actualH / fullH).roundToInt().coerceIn(1, actualH)
        return Plan((actualW - w) / 2, (actualH - h) / 2, w, h, outW, outH)
    }
}

internal inline fun ImageEdit.withPlan(w: Int, h: Int, encode: (Plan) -> ByteArray?): EditResult {
    if (w <= 0 || h <= 0) return EditResult.Failure(EditFailure.InvalidImage)
    if (w.toLong() * h > 16_000_000 || w > 16384 || h > 16384) return EditResult.Failure(EditFailure.TooLarge)
    val ratio = maxWidth.toDouble() / maxHeight
    val width = if (centerCrop) (h * ratio).roundToInt().coerceIn(1, w) else w
    val height = if (centerCrop) (w / ratio).roundToInt().coerceIn(1, h) else h
    val outW: Int
    val outH: Int
    if (centerCrop) {
        // 裁剪框已经按目标比例取整，用取整后的比例再缩放会让成品少一行或一列。
        outW = min(width, maxWidth)
        outH = min(height, maxHeight)
    } else {
        val scale = min(maxWidth.toDouble() / w, maxHeight.toDouble() / h).coerceAtMost(1.0)
        outW = (w * scale).roundToInt().coerceAtLeast(1)
        outH = (h * scale).roundToInt().coerceAtLeast(1)
    }
    val result = encode(Plan((w - width) / 2, (h - height) / 2, width, height, outW, outH))
    if (result == null || result.isEmpty()) return EditResult.Failure(EditFailure.EncodeFailed)
    return EditResult.Success(EncodedImage(result, outW, outH))
}

internal expect fun transform(bytes: ByteArray, edit: ImageEdit): EditResult

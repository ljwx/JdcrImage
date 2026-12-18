package com.jdcr.image.demo

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import com.jdcr.image.*
import kotlin.math.roundToInt

@Composable
internal fun Editor(bytes: ByteArray) {
    var square by remember { mutableStateOf(true) }
    var jpeg by remember { mutableStateOf(true) }
    var quality by remember { mutableFloatStateOf(80f) }
    val options = ImageEdit(480, 480, square, if (jpeg) ImageFormat.Jpeg else ImageFormat.Png,
        if (jpeg) quality.roundToInt() else 100)
    Text("原图 960 × 600 px · ${bytes.size} 字节")
    Surface(shape = shape) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row {
                Text("居中裁成方图", Modifier.weight(1f).padding(top = 12.dp))
                Switch(square, { square = it })
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                FilterChip(jpeg, { jpeg = true }, { Text("JPEG") })
                FilterChip(!jpeg, { jpeg = false }, { Text("PNG") })
            }
            if (jpeg) {
                Text("压缩质量  ${options.quality}")
                Slider(quality, { quality = it }, valueRange = 10f..100f, steps = 8)
            } else Text("PNG 使用无损编码")
        }
    }
    Text("预计输出 " + if (square) "480 × 480 px" else "480 × 300 px")
    key(options) {
        val result by produceState<EditResult?>(null, options) {
            kotlinx.coroutines.delay(140)
            value = processImage(bytes, options)
        }
        when (val output = result) {
            null -> LinearProgressIndicator(Modifier.fillMaxWidth())
            is EditResult.Failure -> Text("生成失败 · ${output.reason}")
            is EditResult.Success -> {
                val image = output.image
                val request = remember(image) { JdcrImageRequest(ImageSource.Bytes(image.bytes)) }
                JdcrImage(request, "输出预览", Modifier.fillMaxWidth().aspectRatio(if (square) 1f else 1.6f),
                    contentScale = ContentScale.Fit)
                Text("实际输出 ${image.width} × ${image.height} px · ${image.bytes.size} 字节")
            }
        }
    }
    Text("结果仅在页面中预览，不会改写原图。", style = MaterialTheme.typography.bodySmall)
}

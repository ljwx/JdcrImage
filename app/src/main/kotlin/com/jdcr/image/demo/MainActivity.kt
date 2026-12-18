package com.jdcr.image.demo

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.jdcr.image.*
import java.util.concurrent.atomic.AtomicInteger
import okio.source
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val ink = Color(0xFF172F32)
private val accent = Color(0xFF126B62)
private val paper = Color(0xFFF3F6F5)
internal val shape = RoundedCornerShape(16.dp)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = lightColorScheme(primary = accent, onSurface = ink)) {
                ProvideJdcrImages {
                    Surface(color = paper, modifier = Modifier.fillMaxSize()) { Studio() }
                }
            }
        }
    }
}

@Composable
private fun Studio() {
    val context = LocalContext.current
    val sample by produceState<ByteArray?>(null) {
        value = withContext(Dispatchers.IO) { context.assets.open("fjord.png").use { it.readBytes() } }
    }
    val bytes = sample
    if (bytes == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        return
    }
    var edit by remember { mutableStateOf(false) }
    Column(Modifier.safeDrawingPadding().padding(horizontal = 20.dp).widthIn(max = 660.dp)
        .verticalScroll(rememberScrollState()).padding(vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text("图片工作台", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            FilterChip(!edit, { edit = false }, { Text("浏览与重试") })
            FilterChip(edit, { edit = true }, { Text("裁剪与压缩") })
        }
        if (edit) Editor(bytes) else Gallery(bytes)
    }
}

@Composable
private fun Gallery(bytes: ByteArray) {
    val assets = LocalContext.current.assets
    val sample = remember(bytes) { JdcrImageRequest(ImageSource.Bytes(bytes), cacheKey = "fjord-v1") }
    var request by remember { mutableStateOf(sample) }
    var revision by remember { mutableIntStateOf(0) }
    var title by remember { mutableStateOf("晨雾 · 内置样图") }
    var address by remember { mutableStateOf("") }
    var state by remember { mutableStateOf<ImageState>(ImageState.Loading) }
    var retries by remember { mutableIntStateOf(0) }
    fun open(name: String, input: JdcrImageRequest) {
        state = ImageState.Loading
        request = input
        title = name
        retries = 0
        revision++
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) open("设备图片", JdcrImageRequest(ImageSource.Local(uri.toString()), cache = ImageCache.None))
    }
    Surface(shape = shape, color = Color.White) {
        Column {
            key(revision) {
                JdcrImage(
                    request, title, Modifier.fillMaxWidth().aspectRatio(1.6f).background(Color(0xFFE1ECEA)),
                    contentScale = ContentScale.Fit,
                    placeholder = ColorPainter(Color(0xFFE1ECEA)),
                    error = ColorPainter(Color(0xFFEFF3F3)),
                    onState = { state = it },
                    onRetry = { retries++ },
                )
            }
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(title, fontWeight = FontWeight.SemiBold)
                Text(state.describe() + if (retries > 0) " · 已重试 $retries 次" else "",
                    style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Button({ picker.launch("image/*") }, shape = shape) { Text("从设备选择") }
        OutlinedButton({ open("晨雾 · 再次打开", sample) }, shape = shape) { Text("重开样图") }
    }
    Text("重开样图可查看是否命中内存缓存。选择设备图片只在本机预览。")
    HorizontalDivider()
    Text("网络图片", fontWeight = FontWeight.SemiBold)
    OutlinedTextField(address, { address = it }, Modifier.fillMaxWidth(), singleLine = true,
        placeholder = { Text("粘贴 HTTPS 图片直链") }, shape = shape)
    Button({
        open("网络图片", JdcrImageRequest(ImageSource.Url(address.trim()), cache = ImageCache.None))
    }, enabled = address.trim().startsWith("https://"), shape = shape) { Text("加载链接") }
    HorizontalDivider()
    Text("验证恢复", fontWeight = FontWeight.SemiBold)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton({
            open("资源流", JdcrImageRequest(ImageSource.Stream { assets.open("fjord.png").source() }))
        }, shape = shape) { Text("流式读取") }
        OutlinedButton({
            open("原生位图", JdcrImageRequest(BitmapSource {
                android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            }, cacheKey = "bitmap-v1"))
        }, shape = shape) { Text("直接显示位图") }
    }
    Text("自定义数据源首次读取会失败。点图中的重新加载，第二次应恢复晨雾图。")
    OutlinedButton({
        val reads = AtomicInteger()
        open("自定义来源", JdcrImageRequest(ImageSource.Custom {
            if (reads.incrementAndGet() == 1) error("演示首次读取失败")
            bytes
        }))
    }, shape = shape) { Text("体验一次读取失败") }
}

private fun ImageState.describe() = when (this) {
    ImageState.Loading -> "正在加载…"
    is ImageState.Ready -> "${size.width} × ${size.height} px · " + if (memoryHit) "已命中内存" else "已加载"
    is ImageState.Failed -> when (reason) {
        ImageFailure.AccessDenied -> "没有访问权限"
        ImageFailure.InvalidRequest -> "请检查图片地址"
        ImageFailure.Network -> "请检查连接或使用直链"
        ImageFailure.NotFound -> "没有找到图片"
        ImageFailure.Read -> "读取失败"
        ImageFailure.Decode -> "无法解码这张图片"
    }
}

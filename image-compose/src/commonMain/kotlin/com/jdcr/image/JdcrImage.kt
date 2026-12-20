package com.jdcr.image

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.intl.Locale
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import coil3.decode.DataSource

private const val DefaultMemory = 32L * 1024 * 1024
private val LocalEngine = staticCompositionLocalOf<Engine?> { null }

/** 放在应用或页面根部，子项共享内存缓存和网络连接。 */
@Composable
fun ProvideJdcrImages(
    memoryBytes: Long = DefaultMemory,
    content: @Composable () -> Unit,
) {
    val engine = rememberEngine(memoryBytes)
    CompositionLocalProvider(LocalEngine provides engine, content = content)
}

@Composable
private fun rememberEngine(memoryBytes: Long): Engine {
    val context = LocalPlatformContext.current
    val engine = remember(context, memoryBytes) { Engine(context, memoryBytes.coerceAtLeast(0)) }
    DisposableEffect(engine) { onDispose { engine.close() } }
    return engine
}

internal fun retryLabel(locale: Locale): String = when (locale.language) {
    "zh" -> "重新加载"
    else -> "Retry"
}

/** 请通过 Modifier 指定展示区域。重试由组件执行，onRetry 用于通知宿主。 */
@Composable
fun JdcrImage(
    request: JdcrImageRequest,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Fit,
    placeholder: Painter? = null,
    error: Painter? = null,
    fadeMillis: Int = 160,
    onState: (ImageState) -> Unit = {},
    onRetry: () -> Unit = {},
    failure: @Composable (ImageFailure, retry: () -> Unit) -> Unit = { _, retry ->
        Box(
            Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                .background(Color.Black.copy(alpha = 0.8f), RoundedCornerShape(8.dp))
                .clickable(role = Role.Button, onClick = retry)
                .padding(8.dp),
            contentAlignment = Alignment.Center,
        ) {
            BasicText(retryLabel(Locale.current), style = TextStyle(color = Color.White))
        }
    },
) {
    val engine = LocalEngine.current ?: rememberEngine(DefaultMemory)
    val notify by rememberUpdatedState(onState)
    val retry by rememberUpdatedState(onRetry)
    var attempt by remember(request) { mutableIntStateOf(0) }
    Box(modifier, contentAlignment = Alignment.Center) {
        // 请求头变化也必须重建节点，避免旧图片或回调在新会话中继续使用。
        key(engine, request, attempt) {
            var active by remember { mutableStateOf(true) }
            DisposableEffect(Unit) { onDispose { active = false } }
            var state by remember { mutableStateOf<ImageState>(ImageState.Loading) }
            val model = remember(fadeMillis) {
                if (request.isValid()) engine.request(request, fadeMillis) else null
            }
            LaunchedEffect(state) { notify(state) }
            if (model == null) {
                LaunchedEffect(Unit) { state = ImageState.Failed(ImageFailure.InvalidRequest) }
            } else {
                AsyncImage(
                    model, contentDescription, engine.loader, Modifier.matchParentSize(),
                    placeholder = placeholder, error = error, contentScale = contentScale,
                    onLoading = { state = ImageState.Loading },
                    onSuccess = {
                        val image = it.result.image
                        state = ImageState.Ready(
                            ImageSize(image.width, image.height),
                            it.result.dataSource == DataSource.MEMORY_CACHE,
                        )
                    },
                    onError = { state = ImageState.Failed(classify(it.result.throwable, request.source)) },
                )
            }
            val failed = state as? ImageState.Failed
            if (failed != null) {
                failure(failed.reason) {
                    if (active && state is ImageState.Failed) {
                        state = ImageState.Loading
                        attempt++
                        retry()
                    }
                }
            }
        }
    }
}

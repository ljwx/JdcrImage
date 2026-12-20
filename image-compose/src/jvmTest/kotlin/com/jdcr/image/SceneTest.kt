package com.jdcr.image

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.text.intl.Locale
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.*

@OptIn(ExperimentalComposeUiApi::class)
class SceneTest {
    @Test fun retryLabelSupportsChineseAndFallback() {
        assertEquals("重新加载", retryLabel(Locale("zh-CN")))
        assertEquals("Retry", retryLabel(Locale("en-US")))
        assertEquals("Retry", retryLabel(Locale("fr-FR")))
    }

    @Test fun changingDescriptionDoesNotReloadImage() {
        val reads = AtomicInteger()
        val data = samplePng()
        val request = JdcrImageRequest(ImageSource.Custom { reads.incrementAndGet(); data })
        val label = mutableStateOf(0)
        var rendered = -1
        val states = mutableListOf<ImageState>()
        val scene = ImageComposeScene(120, 60) {
            ProvideJdcrImages(memoryBytes = 0) {
                val index = label.value
                androidx.compose.runtime.SideEffect { rendered = index }
                JdcrImage(request, "封面 $index", Modifier.fillMaxSize(), fadeMillis = 0, onState = { states.add(it) })
            }
        }
        try {
            for (i in 0 until 150) {
                scene.render().close()
                if (states.lastOrNull() is ImageState.Ready) break
                Thread.sleep(10)
            }
            assertIs<ImageState.Ready>(states.lastOrNull())
            for (i in 1..50) {
                label.value = i
                scene.render().close()
                assertEquals(i, rendered)
            }
            assertEquals(1, reads.get())
            assertIs<ImageState.Ready>(states.last())
        } finally {
            scene.close()
        }
    }

    @Test fun staleRetryAfterDisposalDoesNotRefreshNewImage() {
        var retry: (() -> Unit)? = null
        var calls = 0
        val scene = ImageComposeScene(100, 100) {
            JdcrImage(JdcrImageRequest(ImageSource.Url("invalid")), null,
                onRetry = { calls++ }, failure = { _, action -> retry = action })
        }
        try {
            repeat(5) { scene.render().close() }
        } finally {
            scene.close()
        }
        assertNotNull(retry).invoke()
        assertEquals(0, calls)
    }

    @Test fun failedLoadCanBeRetriedThenReplaced() {
        val attempts = AtomicInteger()
        val png = samplePng()
        val source = ImageSource.Custom {
            if (attempts.incrementAndGet() == 1) error("offline")
            png
        }
        val request = mutableStateOf(JdcrImageRequest(source))
        val states = mutableListOf<ImageState>()
        var retries = 0
        val scene = ImageComposeScene(300, 180) {
            ProvideJdcrImages {
                JdcrImage(request.value, "sample", Modifier.fillMaxSize(),
                    fadeMillis = 0, onState = { states.add(it) }, onRetry = { retries++ })
            }
        }
        try {
            fun renderUntil(done: () -> Boolean) {
                repeat(150) {
                    scene.render().close()
                    if (done()) return
                    Thread.sleep(10)
                }
                fail("渲染超时，状态 $states")
            }
            renderUntil { states.lastOrNull() == ImageState.Failed(ImageFailure.Read) }
            scene.sendPointerEvent(PointerEventType.Press, Offset(150f, 90f))
            scene.sendPointerEvent(PointerEventType.Release, Offset(150f, 90f))
            renderUntil { states.lastOrNull() is ImageState.Ready }
            assertEquals(1, retries)
            assertEquals(2, attempts.get())
            request.value = JdcrImageRequest(ImageSource.Url("invalid"))
            renderUntil { states.lastOrNull() == ImageState.Failed(ImageFailure.InvalidRequest) }
            assertEquals(2, attempts.get())
        } finally {
            scene.close()
        }
    }
}

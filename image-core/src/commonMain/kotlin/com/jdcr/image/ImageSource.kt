package com.jdcr.image

/** 值中可能带有私密地址，不在默认字符串中输出。 */
sealed class ImageSource {
    class Url(val url: String, headers: Map<String, String> = emptyMap()) : ImageSource() {
        private val snapshot = headers.toMap()
        val headers: Map<String, String> get() = snapshot.toMap()

        override fun equals(other: Any?) = other is Url && url == other.url && snapshot == other.snapshot
        override fun hashCode() = 31 * url.hashCode() + snapshot.hashCode()
    }

    /** 绝对路径、file URI 或平台支持的本地资源 URI。 */
    data class Local(val location: String) : ImageSource()

    /** 构造时复制一次，调用端可复用原始缓冲区。 */
    class Bytes(bytes: ByteArray) : ImageSource() {
        private val content = bytes.copyOf()
        fun read(): ByteArray = content.copyOf()
    }

    /** 每次未命中都重新读取，宿主负责关闭自己打开的流。 */
    class Custom(val read: suspend () -> ByteArray) : ImageSource()

    /** 每次返回新流，返回后由加载器关闭。打开失败时由提供方清理。 */
    class Stream(val open: suspend () -> okio.Source) : ImageSource()

    /** 平台专有来源只在对应平台创建。 */
    abstract class Platform internal constructor() : ImageSource()

    final override fun toString(): String = "ImageSource"
}

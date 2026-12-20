# JdcrImage

Kotlin Multiplatform 图片库。用同一个 CMP 组件展示网络、设备、内存、流、Android 原生位图或自定义来源的图片，也能独立调用等比缩放、居中裁剪和 JPEG / PNG 编码。在列表根部使用 `ProvideJdcrImages` 共享缓存和连接。单帧处理最多并行两项，Android 缩略图按目标尺寸采样。

| 按需依赖 | 适用场景 |
| --- | --- |
| `image-core` | 只构建请求、查询缓存策略或处理状态 |
| `image-compose` | 展示、占位、失败与重试。传递引入 core |
| `image-processing` | 无界面的单帧处理，独立于 Coil 和 Compose |

## 快速体验

用 JDK 17 和 Android SDK 37.1 打开项目。运行 `./gradlew :app:assembleDebug`，在 Android Studio 选择 app。样图内置，首次体验无需提供图片链接。Demo 的两个页面分别演示读取恢复与输出尺寸对照。

- [使用指南](docs/使用指南.md) · [架构与实现](docs/架构设计与演进.md) · [自测与评分](docs/自测与评分.md)
- [离线开发百科](docs/开发百科.html) 下载后用浏览器打开，支持搜索接口、实现和测试。
- [升级与平台限制](docs/升级与行为变更.md) · [文档导航](docs/文档导航.md)

当前为首版源码。Maven 本地发布命令见使用指南，未发布远程 Maven 版本。许可证见 [Apache 2.0](LICENSE)。

## 本地集成版

[使用指南](docs/使用指南.md) 给出 `2026.12.20.1` 的最小依赖。应用只需要已发布的项目 Maven 目录。

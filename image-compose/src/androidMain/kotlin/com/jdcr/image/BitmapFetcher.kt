package com.jdcr.image

import coil3.asImage
import coil3.decode.DataSource
import coil3.fetch.ImageFetchResult

internal actual suspend fun ImageSource.Platform.fetchImage(): ImageFetchResult? {
    val bitmap = (this as? BitmapSource)?.read()?.takeUnless { it.isRecycled } ?: return null
    return ImageFetchResult(bitmap.asImage(), isSampled = false, dataSource = DataSource.MEMORY)
}

package com.jdcr.image

import coil3.fetch.ImageFetchResult

internal actual suspend fun ImageSource.Platform.fetchImage(): ImageFetchResult? = null

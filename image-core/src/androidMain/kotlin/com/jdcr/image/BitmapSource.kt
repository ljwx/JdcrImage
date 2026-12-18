package com.jdcr.image

import android.graphics.Bitmap

/** 交付已缩放的可共享位图。加载器可能缓存，交付后请勿修改或回收。 */
class BitmapSource(val read: suspend () -> Bitmap?) : ImageSource.Platform()

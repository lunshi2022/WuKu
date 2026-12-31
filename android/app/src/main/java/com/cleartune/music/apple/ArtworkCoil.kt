package com.cleartune.music.apple

import android.content.Context
import android.graphics.Bitmap
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.size.Precision
import coil3.toBitmap
import kotlinx.coroutines.CancellationException

/**
 * Loads a small software bitmap through the shared Coil loader for work that
 * must read pixels (hue sampling, blurred backdrop). Visible artwork stays on
 * the normal Compose path so it keeps its memory/disk cache keys and fades.
 */
internal suspend fun loadSoftwareArtwork(context: Context, url: String, sizePx: Int): Bitmap? {
    if (!url.startsWith("http")) return null
    val app = context.applicationContext
    val variantUrl = KugouArtworkSizePolicy.rewrite(url, sizePx) ?: url
    val request = ImageRequest.Builder(app)
        .data(url)
        .size(sizePx, sizePx)
        .apply {
            if (variantUrl != url) {
                memoryCacheKey(variantUrl)
                diskCacheKey(variantUrl)
            }
        }
        .precision(Precision.INEXACT)
        .allowHardware(false)
        .build()
    return try {
        val result = SingletonImageLoader.get(app).execute(request)
        if (result is SuccessResult) runCatching { result.image.toBitmap() }.getOrNull() else null
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        null
    }
}

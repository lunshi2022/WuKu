package com.cleartune.music.apple

import android.content.Context
import android.graphics.Bitmap
import coil3.BitmapImage
import coil3.SingletonImageLoader
import coil3.memory.MemoryCache
import coil3.request.ImageRequest

/**
 * Starts cover loads before the cards that will draw them enter composition.
 *
 * Decoding, downsampling, memory/disk caching and request cancellation are
 * owned by the shared Coil loader configured in ClearTuneApplication. A
 * prefetched bitmap lands in Coil's caches, so the card's own request joins
 * the same cache entry instead of fetching the cover again.
 */
object AppleArtLoader {
    const val PREFETCH_SIZE = 400
    const val PREFETCH_SMALL_SIZE = 160

    @Volatile
    private var appContext: Context? = null

    /** Called once from the activity before the first composition. */
    fun install(context: Context) {
        appContext = context.applicationContext
    }

    private val recentPrefetches = object : LinkedHashMap<String, Long>(64, 0.75f, true) {}

    fun prefetch(urls: Iterable<String>, sizePx: Int = PREFETCH_SIZE) {
        val app = appContext ?: return
        val loader = SingletonImageLoader.get(app)
        val variantPx = KugouArtworkSizePolicy.targetVariant(sizePx) ?: sizePx
        val now = android.os.SystemClock.uptimeMillis()
        urls.forEach { url ->
            if (!url.startsWith("http")) return@forEach
            val finalUrl = KugouArtworkSizePolicy.rewrite(url, sizePx) ?: url
            val key = "$finalUrl@$variantPx"
            val duplicate = synchronized(recentPrefetches) {
                val cutoff = now - 30_000L
                val iterator = recentPrefetches.entries.iterator()
                while (iterator.hasNext()) {
                    if (iterator.next().value < cutoff) iterator.remove()
                }
                if (recentPrefetches.containsKey(key)) {
                    true
                } else {
                    recentPrefetches[key] = now
                    false
                }
            }
            if (duplicate) return@forEach
            if (cachedBitmap(app, url, variantPx) != null) return@forEach
            loader.enqueue(
                ImageRequest.Builder(app)
                    .data(url)
                    .size(variantPx, variantPx)
                    .apply {
                        if (finalUrl != url) {
                            memoryCacheKey(finalUrl)
                            diskCacheKey(finalUrl)
                        }
                    }
                    .build(),
            )
        }
    }

    /**
     * Reads an already-decoded cover synchronously from Coil's memory cache so
     * a freshly composed surface can paint the real image on its very first
     * frame instead of flashing the gradient/note placeholder. The shared
     * loader rewrites CDN URLs to a 150/400 variant before caching, so the
     * lookup checks the requested variant first and falls back to the other
     * variant (e.g. the row thumbnail already on screen) while a sharper
     * request finishes in the background.
     */
    fun cachedBitmap(context: Context, url: String, requestedPx: Int): Bitmap? {
        if (!url.startsWith("http")) return null
        val cache = SingletonImageLoader.get(context.applicationContext).memoryCache ?: return null
        val keys = buildList {
            add(KugouArtworkSizePolicy.rewrite(url, requestedPx) ?: url)
            add(url)
            add(KugouArtworkSizePolicy.rewrite(url, KugouArtworkSizePolicy.LARGE_VARIANT_PX) ?: url)
            add(KugouArtworkSizePolicy.rewrite(url, KugouArtworkSizePolicy.SMALL_VARIANT_PX) ?: url)
        }.distinct()
        for (key in keys) {
            val image = cache.get(MemoryCache.Key(key))?.image
            if (image is BitmapImage) return image.bitmap
        }
        return null
    }
}

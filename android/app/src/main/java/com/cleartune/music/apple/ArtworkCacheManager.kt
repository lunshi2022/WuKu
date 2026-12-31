package com.cleartune.music.apple

import android.content.Context
import coil3.SingletonImageLoader
import java.io.File

/**
 * Owns the one on-device cover cache 无酷 shows in Settings → 存储.
 * Only the shared Coil loader's public-artwork memory/disk caches are touched;
 * the upstream credential vault, playlists, archive and playback checkpoint
 * live elsewhere and are never cleared from here.
 */
internal object ArtworkCacheManager {
    const val DIR_NAME = "image_cache"

    fun directory(context: Context): File = context.applicationContext.cacheDir.resolve(DIR_NAME)

    /** Real Coil disk-cache bytes; falls back to walking the directory only if no loader exists. */
    fun diskBytes(context: Context): Long {
        val tracked = runCatching {
            SingletonImageLoader.get(context.applicationContext).diskCache?.size
        }.getOrNull()
        if (tracked != null) return tracked.coerceAtLeast(0L)
        return directoryBytes(directory(context))
    }

    internal fun directoryBytes(dir: File): Long = runCatching {
        if (!dir.exists()) 0L else dir.walkBottomUp().filter { it.isFile }.sumOf { it.length() }
    }.getOrDefault(0L)

    fun clear(context: Context) {
        val app = context.applicationContext
        runCatching { SingletonImageLoader.get(app).memoryCache?.clear() }
        runCatching { SingletonImageLoader.get(app).diskCache?.clear() }
    }
}

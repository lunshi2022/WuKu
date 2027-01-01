package com.cleartune.music.apple

import android.content.Context
import coil3.SingletonImageLoader
import java.io.File
import java.util.concurrent.Executors

/**
 * Owns the on-device cover-image cache shown in Settings → 存储.
 * Only the shared Coil loader's public-artwork memory/disk caches and the
 * retired pre-Coil artwork directory are touched; the upstream credential
 * vault, playlists, archive and playback checkpoint live elsewhere and are
 * never cleared from here.
 */
internal object ArtworkCacheManager {
    const val DIR_NAME = "image_cache"

    /** Cache directory written by the retired pre-Coil loader (2.7.x); only deleted now. */
    internal const val LEGACY_DIR_NAME = "artwork-v1"

    /** Obsolete preference backup from an early build; no longer read anywhere. */
    internal const val LEGACY_PREFS = "glass_backup_mumu"

    private val cleanupExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "artwork-legacy-cleanup").apply { isDaemon = true }
    }

    fun directory(context: Context): File = context.applicationContext.cacheDir.resolve(DIR_NAME)

    internal fun legacyDirectory(context: Context): File =
        context.applicationContext.cacheDir.resolve(LEGACY_DIR_NAME)

    /**
     * Real disk bytes of all cover caches the app owns: the tracked Coil disk
     * cache plus any retired [LEGACY_DIR_NAME] directory a previous version
     * left behind before the startup sweep removes it.
     */
    fun diskBytes(context: Context): Long {
        val app = context.applicationContext
        val tracked = runCatching {
            SingletonImageLoader.get(app).diskCache?.size
        }.getOrNull()
        val current = tracked?.coerceAtLeast(0L) ?: directoryBytes(directory(app))
        return current + directoryBytes(legacyDirectory(app))
    }

    internal fun directoryBytes(dir: File): Long = runCatching {
        if (!dir.exists()) 0L else dir.walkBottomUp().filter { it.isFile }.sumOf { it.length() }
    }.getOrDefault(0L)

    fun clear(context: Context) {
        val app = context.applicationContext
        runCatching { SingletonImageLoader.get(app).memoryCache?.clear() }
        runCatching { SingletonImageLoader.get(app).diskCache?.clear() }
        runCatching { legacyDirectory(app).deleteRecursively() }
    }

    /** One-time background sweep of storage left behind by earlier builds. */
    fun cleanupLegacyAsync(context: Context) {
        val app = context.applicationContext
        cleanupExecutor.execute {
            runCatching { legacyDirectory(app).deleteRecursively() }
            runCatching { app.deleteSharedPreferences(LEGACY_PREFS) }
        }
    }
}

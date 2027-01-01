package com.cleartune.music

import android.app.Application
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.disk.DiskCache
import coil3.disk.directory
import coil3.memory.MemoryCache
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.crossfade
import com.cleartune.music.apple.ArtworkCacheManager
import com.cleartune.music.apple.KugouArtworkSizeInterceptor
import okhttp3.Dispatcher
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

/**
 * Owns the one shared image loader for cover art and avatars.
 *
 * Coil keeps decoded bitmaps in a memory cache and the compressed bytes in a
 * disk cache, downsamples to the requested composable size, deduplicates
 * in-flight requests and cancels them when a row scrolls away. Covers live on
 * a public image CDN, so caching their bytes is safe; signed media URLs are
 * never requested through this loader.
 */
class ClearTuneApplication : Application(), SingletonImageLoader.Factory {
    override fun onCreate() {
        super.onCreate()
        ArtworkCacheManager.cleanupLegacyAsync(this)
    }

    override fun newImageLoader(context: PlatformContext): ImageLoader {
        val imageClient = OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(18, TimeUnit.SECONDS)
            .dispatcher(
                Dispatcher().apply {
                    maxRequests = 96
                    maxRequestsPerHost = 32
                },
            )
            .build()
        return ImageLoader.Builder(context)
            .memoryCache {
                MemoryCache.Builder()
                    .maxSizePercent(context, 0.22)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve("image_cache"))
                    .maxSizeBytes(160L * 1024 * 1024)
                    .build()
            }
            .components {
                add(KugouArtworkSizeInterceptor())
                add(OkHttpNetworkFetcherFactory(callFactory = { imageClient }))
            }
            .crossfade(180)
            .build()
    }
}

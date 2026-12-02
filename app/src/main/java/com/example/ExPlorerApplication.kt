package com.example

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.example.data.LargeStorageCache
import java.io.File

/**
 * Application entry point that initializes the multi-tier LargeStorageCache,
 * configures a high-capacity Coil ImageLoader (25% RAM + 150 MB disk thumbnail cache)
 * for smoothly scrolling huge media folders, and trims caches cleanly under OS memory pressure.
 */
class ExPlorerApplication : Application(), ImageLoaderFactory {

    override fun onCreate() {
        super.onCreate()
        LargeStorageCache.initPersistent(this)
    }

    override fun newImageLoader(): ImageLoader {
        return ImageLoader.Builder(this)
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizePercent(0.25)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(File(cacheDir, "coil_thumb_cache"))
                    .maxSizeBytes(150L * 1024L * 1024L) // 150 MB thumbnail disk cache
                    .build()
            }
            .allowRgb565(true)
            .respectCacheHeaders(false)
            .crossfade(false)
            .build()
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        LargeStorageCache.onTrimMemory(level)
    }

    override fun onLowMemory() {
        super.onLowMemory()
        LargeStorageCache.clearAllMemory()
    }
}

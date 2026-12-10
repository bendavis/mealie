package io.mealie.mise

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache

/**
 * Supplies the process-wide Coil [ImageLoader] (used by every AsyncImage and by MiseSyncWorker's pre-warm).
 * Recipe photos are versioned in the URL (`?version=`), so ignoring server cache headers is safe and keeps
 * them on disk for offline use instead of revalidating against the server on every scroll.
 */
class MiseApplication : Application(), ImageLoaderFactory {
    override fun newImageLoader(): ImageLoader =
        ImageLoader.Builder(this)
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizePercent(0.25)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve("recipe_image_cache"))
                    .maxSizeBytes(150L * 1024 * 1024)
                    .build()
            }
            .respectCacheHeaders(false)
            .build()
}

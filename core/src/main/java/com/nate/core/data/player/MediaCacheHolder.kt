package com.nate.core.data.player

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import java.io.File

/**
 * Process-wide singleton Media3 SimpleCache (capped strictly at 60 MB for Android TV flash safety).
 * Reuses cached HLS playlists & initial segments so replay/seek/resume starts near-instantly.
 */
@OptIn(UnstableApi::class)
object MediaCacheHolder {

    private const val MAX_CACHE_BYTES = 60L * 1024L * 1024L // 60 MB

    @Volatile
    private var simpleCache: SimpleCache? = null

    fun getCache(context: Context): SimpleCache? {
        simpleCache?.let { return it }
        return synchronized(this) {
            simpleCache ?: runCatching {
                val cacheDir = File(context.applicationContext.cacheDir, "media_stream_cache")
                val evictor = LeastRecentlyUsedCacheEvictor(MAX_CACHE_BYTES)
                val dbProvider = StandaloneDatabaseProvider(context.applicationContext)
                SimpleCache(cacheDir, evictor, dbProvider)
            }.getOrNull()?.also { simpleCache = it }
        }
    }

    fun release() {
        synchronized(this) {
            runCatching { simpleCache?.release() }
            simpleCache = null
        }
    }
}

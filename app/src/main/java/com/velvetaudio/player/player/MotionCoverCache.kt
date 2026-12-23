package com.velvetaudio.player.player

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import okhttp3.OkHttpClient
import java.io.File

/**
 * Shared 64 MB disk cache backed by OkHttpStreamDataSource so looped motion covers and short
 * music-video canvas clips replay cleanly from disk without re-downloading chunks or hitting 403.
 */
@OptIn(UnstableApi::class)
object MotionCoverCache {
    private const val MAX_CACHE_BYTES = 150L * 1024L * 1024L

    @Volatile
    private var cache: SimpleCache? = null

    private fun getCache(context: Context): SimpleCache {
        return cache ?: synchronized(this) {
            cache ?: run {
                val dir = File(context.applicationContext.cacheDir, "motion_cover_cache").apply { mkdirs() }
                SimpleCache(
                    dir,
                    LeastRecentlyUsedCacheEvictor(MAX_CACHE_BYTES),
                    StandaloneDatabaseProvider(context.applicationContext)
                ).also { cache = it }
            }
        }
    }

    fun buildMediaSourceFactory(
        context: Context,
        clientProvider: () -> OkHttpClient,
        userAgent: String,
        headers: Map<String, String>
    ): MediaSource.Factory {
        val effectiveUa = userAgent.ifBlank {
            "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/18.0 Safari/605.1.15"
        }
        val upstream = OkHttpStreamDataSource.Factory(
            clientProvider = clientProvider,
            userAgent = effectiveUa,
            defaultRequestProperties = headers
        )
        val cachedFactory = CacheDataSource.Factory()
            .setCache(getCache(context))
            .setUpstreamDataSourceFactory(upstream)
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
        return DefaultMediaSourceFactory(cachedFactory)
    }
}

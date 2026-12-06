package com.aritxonly.bdfun.infra.playback

import android.content.Context
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.database.StandaloneDatabaseProvider
import java.io.File

/**
 * 进程级播放磁盘缓存。
 *
 * SimpleCache 对同一目录只允许一个实例（目录内有锁文件），多个播放器必须共享同一实例；
 * 不随单个播放器 release 关闭，生命周期跟进程走。容量设上限 + LRU 淘汰，避免长时间
 * 看视频把内部存储吃满。
 */
internal object PlaybackDiskCache {
    private const val MAX_CACHE_BYTES = 1024L * 1024 * 1024
    private const val CACHE_DIR = "media3-playback"

    @Volatile
    private var instance: SimpleCache? = null

    fun get(context: Context): SimpleCache {
        instance?.let { return it }
        return synchronized(this) {
            instance ?: SimpleCache(
                File(context.applicationContext.cacheDir, CACHE_DIR),
                LeastRecentlyUsedCacheEvictor(MAX_CACHE_BYTES),
                StandaloneDatabaseProvider(context.applicationContext),
            ).also { instance = it }
        }
    }
}

/** 只有网络源才进播放缓存；本地 file:// 是已下载的视频，交给 upstream 直读。 */
internal fun isCacheableUrl(url: String): Boolean =
    url.startsWith("http://", ignoreCase = true) || url.startsWith("https://", ignoreCase = true)

/**
 * 给播放源套上磁盘缓存：边播边落盘，进度条拖回已播片段时命中本地数据，不必重发网络请求。
 * FLAG_IGNORE_CACHE_ON_ERROR 让缓存读写故障（目录被清、磁盘满）回退到网络，不打断播放。
 */
internal fun cachedDataSourceFactory(context: Context, upstream: DataSource.Factory): CacheDataSource.Factory =
    CacheDataSource.Factory()
        .setCache(PlaybackDiskCache.get(context))
        .setUpstreamDataSourceFactory(upstream)
        .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)

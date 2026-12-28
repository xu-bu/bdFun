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
 * 不随单个播放器 release 关闭，生命周期跟进程走。容量设上限 + LRU 淘汰：10 GB 大约能放
 * 几十个 1080P 视频，当天看过的第二天回看仍能命中；超出后先淘汰最久没看的。
 */
internal object PlaybackDiskCache {
    private const val MAX_CACHE_BYTES = 10L * 1024 * 1024 * 1024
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
        // 播放层给了显式键（cid+轨道+清晰度/编码）就用它；否则按地址里的分轨文件名推断。
        .setCacheKeyFactory { spec -> spec.key ?: playbackCacheKey(spec.uri.toString()) }
        .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)

/** B 站 DASH 分轨文件名：`<cid>-<序号>-<流 id>.m4s`，同一 P 同一清晰度/编码的文件名不随签名和 CDN 节点变化。 */
private val BILI_STREAM_FILE = Regex("""^\d+-\d+-\d+\.m4s$""")

/**
 * 缓存键：B 站直链带会过期的签名（deadline/upsig…），每天拿到的地址都不同，按完整地址做键会导致
 * 第二天回看必然不命中。分轨文件名符合固定格式时只用文件名做键（换节点、换签名都命中同一份缓存）；
 * 其它地址（格式不认识的节点、非 B 站来源）仍用完整地址，宁可不命中也不串内容。
 */
internal fun playbackCacheKey(url: String): String {
    val path = url.substringBefore('?').substringBefore('#')
    val file = path.substringAfterLast('/')
    return if (BILI_STREAM_FILE.matches(file)) "bili-stream:$file" else url
}

/**
 * 「无限向后缓冲」：播放开始后在后台把整条音轨、视频轨按顺序下载进磁盘缓存（先音轨，体积小）。
 * 已在缓存里的片段会跳过；只听音频（视频轨关闭）时不下载视频轨。
 */
internal fun prefetchUrls(videoUrl: String, audioUrl: String?, videoDisabled: Boolean): List<String> =
    listOfNotNull(audioUrl?.takeIf(::isCacheableUrl), videoUrl.takeIf { isCacheableUrl(it) && !videoDisabled })

/** 少于 1 MiB 不算命中（只缓存了起播的一小段）；返回已缓存百分比，总长未知时 -1。 */
internal fun cacheHitPercent(cachedBytes: Long, contentLength: Long): Int? = when {
    cachedBytes < 1024L * 1024 -> null
    contentLength <= 0L -> -1
    else -> (cachedBytes * 100 / contentLength).toInt().coerceIn(1, 100)
}

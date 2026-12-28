package com.aritxonly.bdfun.core.domain

import com.aritxonly.bdfun.core.model.video.PlayInfo
import com.aritxonly.bdfun.core.model.video.Quality

data class PlaybackSourceUrls(val videoUrl: String, val audioUrl: String?)
enum class PlaybackRecoveryAction { RetryOriginal, RetryFallback, Fail }

/** 保留旧播放器的null/空串区别与原始地址优先级，不额外清洗返回字段。 */
fun resolvePlaybackSourceUrls(
    quality: Quality?, info: PlayInfo?, usingOriginal: Boolean, usingFallback: Boolean,
): PlaybackSourceUrls? {
    val video = when {
        usingFallback -> info?.fallbackUrl
        usingOriginal -> quality?.rawVideoUrl?.takeIf { it.isNotBlank() }
            ?: info?.rawFallbackUrl?.takeIf { it.isNotBlank() }
            ?: quality?.videoUrl
            ?: info?.fallbackUrl
        else -> quality?.videoUrl ?: info?.fallbackUrl
    } ?: return null
    val audio = when {
        usingFallback -> null
        usingOriginal -> info?.rawAudioUrl?.takeIf { it.isNotBlank() } ?: info?.audioUrl
        else -> info?.audioUrl
    }
    return PlaybackSourceUrls(video, audio)
}

/** 403先试原视频/音轨地址，再试durl；仅有rawFallback不会触发第一步。 */
fun selectPlaybackRecovery(
    quality: Quality?, info: PlayInfo?, usingOriginal: Boolean, usingFallback: Boolean,
): PlaybackRecoveryAction = when {
    !usingOriginal && (!quality?.rawVideoUrl.isNullOrBlank() || !info?.rawAudioUrl.isNullOrBlank()) ->
        PlaybackRecoveryAction.RetryOriginal
    !usingFallback && !info?.fallbackUrl.isNullOrBlank() -> PlaybackRecoveryAction.RetryFallback
    else -> PlaybackRecoveryAction.Fail
}

/** 磁盘缓存键（null 表示交给地址推断）：按内容定位，换签名、换 CDN 节点、隔天回看都命中同一份。 */
data class PlaybackCacheKeys(val video: String?, val audio: String?)

/**
 * 缓存键必须唯一对应一个文件：同一 BV 的不同分 P、清晰度、编码、音视频轨都是不同文件，
 * 所以用 cid（已区分 BV 与分 P）+ 轨道 + 清晰度/编码。与 [resolvePlaybackSourceUrls] 选同一条路：
 * 走 DASH 分轨时有显式键；走 durl 整段兜底时清晰度不确定，不给显式键，宁可不命中也不串内容。
 */
fun playbackCacheKeys(cid: Long, quality: Quality?, info: PlayInfo?, usingOriginal: Boolean, usingFallback: Boolean): PlaybackCacheKeys {
    if (cid <= 0L || usingFallback) return PlaybackCacheKeys(null, null)
    val dash = when {
        quality == null -> false
        usingOriginal -> quality.rawVideoUrl.isNotBlank() || info?.rawFallbackUrl.isNullOrBlank()
        else -> true
    }
    val video = if (dash && quality != null) "bili:$cid:video:${quality.id}:${quality.codec}" else null
    val audio = info?.audioId?.takeIf { it > 0 }?.let { "bili:$cid:audio:$it" }
    return PlaybackCacheKeys(video, audio)
}

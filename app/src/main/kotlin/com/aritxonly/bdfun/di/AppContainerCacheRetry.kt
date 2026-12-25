package com.aritxonly.bdfun.di

import com.aritxonly.bdfun.core.common.AppError
import com.aritxonly.bdfun.core.common.Outcome
import com.aritxonly.bdfun.core.application.CacheResolvedVideo
import com.aritxonly.bdfun.core.application.CacheRetryUrls
import com.aritxonly.bdfun.core.domain.selectCacheQuality
import com.aritxonly.bdfun.core.domain.VideoStreamRequest

/** 缓存失败项重试：B 站直链有时效，必须现取 videoDetail + playInfo 才能重新下载。 */
internal fun AppContainer.configureCacheRetry() {
    val cache = videoCache ?: return
    // 缓存时一并保存弹幕，离线播放直接读本地文件。
    cache.setDanmakuSource { cid, durationSec ->
        (videoPlaybackRepository.danmaku(cid, durationSec) as? Outcome.Success)?.value
    }
    cache.setRetryResolver { entry ->
        val detail = when (val r = videoRepository.videoDetail(entry.bvid)) {
            is Outcome.Success -> r.value
            is Outcome.Failure -> return@setRetryResolver Outcome.Failure(r.error)
        }
        // 等待网络的占位条目还没有 cid/清晰度：cid 取详情，清晰度按列表缓存同样的规则挑。
        val pending = entry.cid <= 0L || entry.qualityId <= 0
        val cid = entry.cid.takeIf { it > 0L } ?: detail.cid
        val duration = entry.durationSec.takeIf { it > 0 } ?: detail.duration
        val wanted = entry.qualityId.takeIf { it > 0 } ?: settings.dynamicAutoPlayQuality
        val play = when (val r = videoPlaybackRepository.playInfo(
            VideoStreamRequest(detail, wanted, cid, duration, settings.codecPreference, settings.cdnService))) {
            is Outcome.Success -> r.value
            is Outcome.Failure -> return@setRetryResolver Outcome.Failure(r.error)
        }
        val quality = if (pending) selectCacheQuality(play) else play.qualities.firstOrNull { it.id == entry.qualityId }
        val videoUrl = quality?.videoUrl ?: play.fallbackUrl
        val audioUrl = play.audioUrl
        if (videoUrl.isNullOrBlank() || audioUrl.isNullOrBlank() || (pending && quality == null)) {
            return@setRetryResolver Outcome.Failure(AppError.Parsing("该清晰度暂无可用下载地址"))
        }
        val videoFallbacks = quality?.let { it.backupVideoUrls + it.rawVideoUrl } ?: listOfNotNull(play.rawFallbackUrl)
        val resolved = if (pending && quality != null) CacheResolvedVideo(detail.aid, cid, duration, detail.title,
            detail.cover, detail.ownerName, detail.ownerMid, quality.id, quality.label) else null
        Outcome.Success(CacheRetryUrls(videoUrl, audioUrl, videoFallbacks,
            play.audioBackupUrls + listOfNotNull(play.rawAudioUrl), resolved))
    }
}

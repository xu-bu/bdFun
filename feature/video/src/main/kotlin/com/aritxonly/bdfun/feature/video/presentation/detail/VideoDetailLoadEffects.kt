package com.aritxonly.bdfun.ui

import kotlinx.coroutines.launch

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.aritxonly.bdfun.core.model.video.VideoDetail
import com.aritxonly.bdfun.core.model.video.VideoItem
import kotlinx.coroutines.delay
import com.aritxonly.bdfun.feature.video.application.VideoCacheEntry
import com.aritxonly.bdfun.feature.video.application.forPlaybackPart

private const val ONLINE_REFRESH_MS = 60_000L

@Composable
fun LoadInitialVideo(
    video: VideoItem, defaultQuality: Int, controllers: VideoDetailControllers, ui: VideoDetailUiStateHolder,
    ports: VideoDetailLoadPorts,
) {
    val settings = ports.settings
    val readCache = controllers.readCache
    val detailController = controllers.detail
    val selectionController = controllers.selection
    LaunchedEffect(video.bvid) {
        ui.metaReady.value = false
        // 离线缓存优先：直接从本地视频轨 + 音轨起播，不再请求播放地址。
        // 缓存页「详情」要按普通在线视频打开（在线播放、最新弹幕、相关推荐），不走本地文件。
        val offline = if (ports.preferOnline()) null else ports.downloads().findPlayable(video.bvid, video.cid)
        if (offline != null) {
            val offlinePlay = ports.downloads().playInfo(offline)
            ports.log(
                "VIDEO",
                "source=offline bvid=${video.bvid} qualities=${offlinePlay.qualities.size} " +
                    "audio=${offlinePlay.audioUrl != null}",
            )
            // 弹幕：优先用缓存时保存的文件；旧缓存没有文件时联网补（原来这里直接给空列表，离线视频永远没弹幕）。
            val savedDanmaku = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { ports.downloads().danmaku(offline) }
            detailController.restore(ports.downloads().detail(offline), offlinePlay, savedDanmaku.orEmpty(), emptyList())
            selectionController.restoreCid(offline.cid, video.cid)
            // 离线缓存没存相关推荐：与普通打开一样联网补上（与弹幕并行）；没网保持空，不影响离线播放。
            launch { loadOfflineRelated(video.bvid, readCache, detailController) }
            if (savedDanmaku == null) detailController.reloadDanmaku(offline.cid, offline.durationSec)
            // 有网就换成最新弹幕并写回缓存；没网请求失败，继续用缓存时保存的弹幕。
            else detailController.refreshDanmaku(offline.cid, offline.durationSec)?.let { fresh ->
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { ports.downloads().updateDanmaku(offline, fresh) }
            }
            return@LaunchedEffect
        }
        // 从相关推荐点进去再返回：直接用缓存，不再重新请求
        val cached = readCache.video(video.bvid)?.takeIf { it.matchesPart(video.cid) }
        if (cached != null) {
            ports.log(
                "VIDEO",
                "source=memory-cache bvid=${video.bvid} " +
                    "qualities=${cached.playInfo?.qualities?.size} " +
                    "audio=${cached.playInfo?.audioUrl != null}",
            )
            detailController.restore(cached.detail, cached.playInfo, cached.danmaku,
                cached.related.ifEmpty { readCache.related(video.bvid).orEmpty() })
            val part = cached.detail.forPlaybackPart(video.cid)
            selectionController.restoreCid(part.cid, video.cid)
            if (settings.resumePlayback && selectionController.state.value.resumePositionMs <= 0L) {
                selectionController.offerCloudResume(detailController.resumePosition(part))
            }
            return@LaunchedEffect
        }
        val loadedSuccessfully = detailController.load(
            video.bvid, defaultQuality, settings.codecPreference, settings.cdnService,
            resume = { settings.resumePlayback && selectionController.state.value.resumePositionMs <= 0L },
            onPartSelected = { selectionController.restoreCid(it, video.cid) },
            requestedCid = video.cid,
            onReady = { position ->
                selectionController.offerCloudResume(position)
                val ready = detailController.state.value
                ports.log(
                    "VIDEO",
                    "source=network bvid=${video.bvid} hasInfo=${ready.playInfo != null} " +
                        "qualities=${ready.playInfo?.qualities?.size} audio=${ready.playInfo?.audioUrl != null} " +
                        "err=${ready.playError}",
                )
            },
        )
        if (!loadedSuccessfully) return@LaunchedEffect
        val loaded = detailController.state.value
        loaded.detail?.let { d ->
            if (loaded.related.isNotEmpty()) readCache.putRelated(video.bvid, loaded.related)
            val part = d.forPlaybackPart(video.cid)
            val selected = selectionController.state.value
            if (selected.bvid == video.bvid && selected.cid == part.cid) {
                readCache.putVideo(video.bvid, VideoCacheEntry(d, loaded.playInfo, loaded.danmaku, loaded.related, part.cid))
            }
        }
    }

}

@Composable
fun BindVideoAuthor(
    detail: VideoDetail?, loggedIn: Boolean,
    metadataController: com.aritxonly.bdfun.feature.video.application.VideoMetadataStateHolder,
    interactionController: com.aritxonly.bdfun.feature.video.application.VideoInteractionStateHolder,
    ui: VideoDetailUiStateHolder, description: VideoDescriptionStateHolder,
) {
    LaunchedEffect(detail?.bvid) {
        val d = detail ?: return@LaunchedEffect
        interactionController.bind(d)
        description.reset()
    }

    // UP 粉丝数 / 投稿数 / 当前关注状态
    LaunchedEffect(detail?.ownerMid) {
        val mid = detail?.ownerMid ?: 0L
        if (mid <= 0) return@LaunchedEffect
        val relationToken = interactionController.relationToken()
        metadataController.loadAuthor(mid, loggedIn, detail?.isFollowed == true) {
            interactionController.restoreFollowed(it, relationToken)
        }
        ui.metaReady.value = true
    }

    LaunchedEffect(detail?.ownerMid) { metadataController.loadAuthorLocation(detail?.ownerMid ?: 0L) }

    // 粉丝接口偶发很慢时，最多等一小会儿就让下方信息一起出现，避免页面长时间空着。
    LaunchedEffect(detail?.bvid) {
        if (detail == null) {
            ui.metaReady.value = false
            return@LaunchedEffect
        }
        delay(175)
        ui.metaReady.value = true
    }

}

@Composable
fun BindVideoPageMetadata(
    detail: VideoDetail?, currentCid: Long, loggedIn: Boolean,
    metadataController: com.aritxonly.bdfun.feature.video.application.VideoMetadataStateHolder,
    interactionController: com.aritxonly.bdfun.feature.video.application.VideoInteractionStateHolder,
    ui: VideoDetailUiStateHolder,
) {
    // 当前同时观看人数：页面可见时每分钟更新，切到后台就停。
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    LaunchedEffect(detail?.aid, currentCid, lifecycleOwner) {
        val d = detail ?: return@LaunchedEffect
        if (d.aid <= 0 || currentCid <= 0) return@LaunchedEffect
        metadataController.loadOnline(d.aid, currentCid)
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                delay(ONLINE_REFRESH_MS)
                metadataController.loadOnline(d.aid, currentCid, refresh = true)
            }
        }
    }

    // 官方字幕轨：切分 P 后重新拉，默认关闭。
    LaunchedEffect(detail?.aid, currentCid) {
        val d = detail ?: return@LaunchedEffect
        if (d.aid > 0 && currentCid > 0) metadataController.loadSubtitles(d.aid, currentCid)
    }

    // 详情一到位就预取收藏夹，点「收藏」时直接出内容，不再转圈
    LaunchedEffect(detail?.aid) {
        val d = detail ?: return@LaunchedEffect
        if (d.aid <= 0 || !loggedIn) return@LaunchedEffect
        interactionController.bind(d)
        interactionController.loadFavorites()
    }

    // 合集订阅态：跟随当前单集读取，未登录或读取失败保持未订阅，不阻断页面。
    LaunchedEffect(detail?.bvid, detail?.aid, loggedIn) {
        val d = detail ?: return@LaunchedEffect
        if (loggedIn && d.collectionSeasonId > 0L) interactionController.loadSeasonFav()
    }

    // 预取失败时打开面板补齐，保持现有面板与提示方式。
    LaunchedEffect(ui.favSheet.value) {
        if (ui.favSheet.value && !interactionController.state.value.favoritesLoaded) interactionController.loadFavorites()
    }

}

/** 已下载视频的相关推荐：先用进程内缓存，没有再请求；拿到后写回缓存，相关推荐来回切换不重复请求。 */
private suspend fun loadOfflineRelated(
    bvid: String,
    readCache: com.aritxonly.bdfun.feature.video.application.VideoReadCacheScope,
    detailController: com.aritxonly.bdfun.feature.video.application.VideoDetailStateHolder,
) {
    val related = readCache.related(bvid)?.takeIf { it.isNotEmpty() } ?: detailController.fetchRelated(bvid)
    if (related.isEmpty()) return
    readCache.putRelated(bvid, related)
    detailController.restoreRelated(related)
}

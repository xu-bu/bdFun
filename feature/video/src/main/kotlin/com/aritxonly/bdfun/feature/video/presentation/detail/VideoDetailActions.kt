package com.aritxonly.bdfun.ui

import com.aritxonly.bdfun.core.domain.VideoStreamRequest
import com.aritxonly.bdfun.core.domain.selectCacheQuality
import com.aritxonly.bdfun.core.model.video.Quality
import com.aritxonly.bdfun.core.model.video.VideoItem
import com.aritxonly.bdfun.core.model.video.VideoPage
import kotlinx.coroutines.launch
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import kotlinx.coroutines.CoroutineScope


/** 页面动作只接线提示、系统入口和已有应用层控制器，不持有业务状态副本。 */
class VideoDetailViewActions(
    private val host: VideoDetailActionHost, private val scope: kotlinx.coroutines.CoroutineScope,
    private val video: VideoItem, controllers: VideoDetailControllers, private val ui: VideoDetailUiStateHolder,
    private val loggedIn: () -> Boolean,
    private val openedFromVideoPage: Boolean, private val onBack: () -> Unit,
) {
    private val settings get() = host.settings
    private val readCache = controllers.readCache
    private val detailController = controllers.detail
    private val interactionController = controllers.interaction
    private val selectionController = controllers.selection
    private val detail get() = detailController.state.value.detail
    val allowTwoCoins: Boolean get() = detail?.copyright != 2
    private val playInfo get() = detailController.state.value.playInfo
    private val currentCid get() = selectionController.state.value.cid
    private val qualityId get() = selectionController.state.value.quality
    private val activeBvid get() = selectionController.state.value.bvid
    private val favorited get() = interactionController.state.value.favorited
    private var coinSheet: Boolean
        get() = ui.coinSheet.value
        set(value) { ui.coinSheet.value = value }
    private var favSheet: Boolean
        get() = ui.favSheet.value
        set(value) { ui.favSheet.value = value }
    fun ensureLogin(): Boolean {
        if (!loggedIn()) {
            host.showToast("请先登录")
            return false
        }
        return true
    }

    /** 视图层只负责登录提示、面板开关与操作结果提示。 */
    fun ensureFavoritesLoaded() {
        if (!ensureLogin()) return
        scope.launch { interactionController.loadFavorites() }
    }

    fun performInteraction(action: suspend () -> String?) {
        if (!ensureLogin()) return
        scope.launch { action()?.let { host.showToast(it) } }
    }

    fun addWatchLater() = performInteraction { interactionController.watchLater() }

    fun toggleFollow() {
        val mid = detail?.ownerMid ?: video.ownerMid
        if (mid > 0) performInteraction { interactionController.toggleFollow(mid) }
    }
    fun toggleLike() = performInteraction { interactionController.toggleLike() }
    fun toggleDislike() = performInteraction { interactionController.toggleDislike() }
    fun giveCoin() {
        if (detail != null && ensureLogin()) coinSheet = true
    }
    fun doCoin(count: Int, alsoLike: Boolean = false) {
        coinSheet = false
        performInteraction { interactionController.coin(count, alsoLike) }
    }
    fun toggleFavorite() {
        if (detail == null || !ensureLogin()) return
        if (!favorited) favSheet = true
        else performInteraction { interactionController.removeFavorites() }
    }
    fun tripleAction() = performInteraction { interactionController.tripleAction() }
    fun toggleFolder(folderId: Long) = performInteraction { interactionController.toggleFolder(folderId) }

    /** 合集订阅：未登录先提示，写失败由控制器回滚乐观状态。 */
    fun toggleSeasonFav() = performInteraction { interactionController.toggleSeasonFav() }

    fun switchQuality(id: Int) {
        val d = detail ?: return
        if (!selectionController.selectQuality(id, host.progressMs)) return
        if (id == 0) return
        scope.launch {
            detailController.switchStream(
                VideoStreamRequest(d, id, currentCid, d.duration,
                    settings.codecPreference, settings.cdnService),
                reloadDanmaku = false,
            )
        }
    }

    /** 切到多 P 视频的某一集：换 cid、重置进度、重新拉播放流。 */
    fun switchPage(page: com.aritxonly.bdfun.core.model.video.VideoPage) {
        val d = detail ?: return
        if (page.cid == currentCid) return
        // 合集里的跨 bvid 单集：在当前播放器内切换，不跳新 Activity
        val episode = d.episodes.firstOrNull { it.cid == page.cid }
        if (episode != null && episode.bvid.isNotBlank() && episode.bvid != d.bvid) {
            scope.launch {
                val switched = detailController.switchEpisode(
                    episode.bvid,
                    VideoStreamRequest(d, qualityId, page.cid, page.duration,
                        settings.codecPreference, settings.cdnService),
                ) { loaded ->
                    selectionController.selectPage(page.cid, loaded.bvid)
                    host.progressMs = 0L
                }
                if (switched) {
                    val state = detailController.state.value
                    if (state.related.isNotEmpty()) readCache.putRelated(episode.bvid, state.related)
                }
            }
            return
        }
        selectionController.selectPage(page.cid)
        host.progressMs = 0L
        scope.launch {
            detailController.switchStream(
                VideoStreamRequest(d, qualityId, page.cid, page.duration,
                    settings.codecPreference, settings.cdnService),
                reloadDanmaku = true,
            )
        }
    }

    /** 详情页缓存按钮：沿用播放器「更多-缓存」的清晰度选择与入队链路。 */
    fun cacheCurrentVideo() {
        val info = playInfo
        if (info == null) {
            host.showToast("暂无可用清晰度")
            return
        }
        val quality = selectCacheQuality(info)
        if (quality == null) {
            host.showToast("暂无可用清晰度")
            return
        }
        cacheVideo(quality)
    }

    /** 缓存当前视频当前 P 的指定清晰度（视频轨 + 音轨）。 */
    fun cacheVideo(quality: Quality) {
        val d = detail ?: return
        if (host.downloads.findPlayable(activeBvid, currentCid) != null) {
            host.showToast("已缓存")
            return
        }
        val audio = playInfo?.audioUrl
        if (audio.isNullOrBlank()) {
            host.showToast("该清晰度暂时无法缓存")
            return
        }
        val seconds = playInfo?.durationMs?.div(1000L)?.toInt()?.takeIf { it > 0 }
            ?: d.duration
        val queued = host.downloads.enqueue(
            detail = d,
            quality = quality,
            cid = currentCid,
            audioUrl = audio,
            durationSec = seconds,
            audioFallbacks = playInfo?.let { it.audioBackupUrls + listOfNotNull(it.rawAudioUrl) }.orEmpty(),
        )
        host.showToast(if (queued) "已加入缓存" else "该清晰度已在缓存中")
    }

    /** 下一集：先走完当前视频的分 P，再进入合集的下一集。 */
    fun nextEpisode() {
        val d = detail ?: return
        val pageIndex = d.pages.indexOfFirst { it.cid == currentCid }
        val next = if (pageIndex >= 0 && pageIndex < d.pages.lastIndex) {
            d.pages[pageIndex + 1]
        } else {
            val episodeIndex = d.episodes.indexOfFirst {
                it.cid == currentCid || it.bvid == activeBvid
            }
            if (episodeIndex >= 0 && episodeIndex < d.episodes.lastIndex) {
                val ep = d.episodes[episodeIndex + 1]
                com.aritxonly.bdfun.core.model.video.VideoPage(
                    cid = ep.cid,
                    page = episodeIndex + 2,
                    part = ep.title,
                    duration = ep.duration,
                )
            } else {
                null
            }
        }
        if (next == null) {
            host.showToast("已经是最后一集")
        } else {
            switchPage(next)
        }
    }

    fun shareVideo() {
        host.share("${detail?.title ?: video.title} https://www.bilibili.com/video/${video.bvid}")
        interactionController.recordShare()
    }

    /** 退出播放器：开启后台播放时先交棒，再正常关闭页面，保留一镜到底退出动画。 */
    fun leaveVideo() {
        handOffIfNeeded()
        onBack()
    }

    /** 收起态的回首页键：同样先交棒，再由宿主把主界面拉回推荐页。 */
    fun openHome() {
        handOffIfNeeded()
        host.openHome()
    }

    private fun handOffIfNeeded() {
        // 从相关推荐进来、返回是回到上一个视频页时，不交棒给后台：
        // 上一页会自己续播，交棒只会造成两路声音。
        if (settings.continuePlaybackAfterVideo && !settings.stopOnVideoPageExit && !openedFromVideoPage) {
            host.requestHandOff()
        }
    }

}

@Composable
fun rememberVideoDetailActions(
    isLoggedIn: () -> Boolean, request: VideoScreenRequest, holders: VideoScreenStateHolders,
    scope: CoroutineScope, onBack: () -> Unit, host: VideoDetailActionHost,
): VideoDetailViewActions {
    val latestOnBack by rememberUpdatedState(onBack)
    val controllers = holders.controllers
    return remember(request.video.bvid, controllers.detail, controllers.interaction, controllers.selection, scope) {
        VideoDetailViewActions(host, scope, request.video, controllers, holders.ui,
            isLoggedIn, request.openedFromVideoPage, { latestOnBack() })
    }
}

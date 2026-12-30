package com.aritxonly.bdfun.ui

import androidx.compose.runtime.*
import androidx.compose.ui.graphics.ImageBitmap
import com.aritxonly.bdfun.core.application.VideoPageStateHolder
import com.aritxonly.bdfun.core.application.PlaybackPauseRegistry
import kotlinx.coroutines.*

internal val LocalVideoPageState = staticCompositionLocalOf<VideoPagePresentationState> {
    error("视频与评论页面必须提供自己的 VideoPagePresentationState")
}

/** Compose 只投影页面 StateFlow；图片与短生命周期回调留在表现层。 */
internal class VideoPagePresentationState(
    scope: CoroutineScope,
    private val pauses: PlaybackPauseRegistry,
    val readCache: com.aritxonly.bdfun.feature.video.application.VideoReadCacheScope,
    val automaticQuality: com.aritxonly.bdfun.core.domain.AutomaticVideoQualitySelector,
    val settings: com.aritxonly.bdfun.core.domain.SettingsRepository,
    val dependencies: VideoPageDependencies,
    private val holder: VideoPageStateHolder = VideoPageStateHolder(),
) : PlayerPageHost, VideoDetailDanmakuHost, VideoPageOverlayHost {
    private var snapshot by mutableStateOf(holder.state.value)
    /** 由 VideoActivity 按系统小窗 UI 状态写入；只是页面瞬时窗口状态，不进 VideoPageState。 */
    override var pictureInPictureStashed by mutableStateOf(false)
    /**
     * 打开页面时要求先不播放（缓存页「详情」）：在用户自己按播放之前，所有播放源准备都不自动播放——
     * 缓存视频会先用本地文件、再换在线地址，只拦第一次会被第二次准备带着自动播放。
     * 用户按过播放后由 [releaseAutoPlayHold] 解除，之后换集/清晰度照常按设置。
     */
    var holdFirstAutoPlay = false
    /** 本地有下载也按在线视频加载（缓存页「详情」）；整个页面有效。 */
    var preferOnline = false
    /** 打开后直接横屏全屏（缓存页点已下载视频）；取用一次即清，页面内重建状态时不再强制全屏。 */
    var startFullscreen = false
    fun consumeStartFullscreen(): Boolean = startFullscreen.also { startFullscreen = false }
    /** 已按「先不播放」准备过播放源；在这之前看到的播放状态可能是上一个页面残留的。 */
    var heldSourcePrepared = false
        private set
    fun consumeAutoPlay(setting: Boolean): Boolean {
        if (!holdFirstAutoPlay) return setting
        heldSourcePrepared = true
        return false
    }
    fun releaseAutoPlayHold() { holdFirstAutoPlay = false }
    init { scope.launch(start = CoroutineStart.UNDISPATCHED) { holder.state.collect { snapshot = holder.state.value } } }
    private fun update(transform: (com.aritxonly.bdfun.core.application.VideoPageState) -> com.aritxonly.bdfun.core.application.VideoPageState) {
        holder.update(transform)
        snapshot = holder.state.value
    }
    override var aid: Long
        get() = snapshot.aid
        set(value) = update { it.copy(
            identity = it.identity.copy(
                aid = value,
            ),
        ) }
    override var cid: Long
        get() = snapshot.cid
        set(value) = update { it.copy(
            identity = it.identity.copy(
                cid = value,
            ),
        ) }
    var currentBvid: String
        get() = snapshot.currentBvid
        set(value) = update { it.copy(
            identity = it.identity.copy(
                currentBvid = value,
            ),
        ) }
    var autoNextRequest: Int
        get() = snapshot.autoNextRequest
        set(value) = update { it.copy(
            requests = it.requests.copy(
                autoNextRequest = value,
            ),
        ) }
    var danmakuOn: Boolean
        get() = snapshot.danmakuOn
        set(value) = update { it.copy(
            player = it.player.copy(
                danmakuOn = value,
            ),
        ) }
    var playerLiftPx: Float
        get() = snapshot.playerLiftPx
        set(value) = update { it.copy(
            player = it.player.copy(
                playerLiftPx = value,
            ),
        ) }
    var playerBottomPx: Float
        get() = snapshot.playerBottomPx
        set(value) = update { it.copy(
            player = it.player.copy(
                playerBottomPx = value,
            ),
        ) }
    override var danmakuInputClose: Int
        get() = snapshot.danmakuInputClose
        set(value) = update { it.copy(
            requests = it.requests.copy(
                danmakuInputClose = value,
            ),
        ) }
    override var danmakuProgressMs: Long
        get() = snapshot.danmakuProgressMs
        set(value) = update { it.copy(
            player = it.player.copy(
                danmakuProgressMs = value,
            ),
        ) }
    override var replyEditing: Boolean
        get() = snapshot.replyEditing
        set(value) = update { it.copy(
            reply = it.reply.copy(
                replyEditing = value,
            ),
        ) }
    var requestReplyFocus: Int
        get() = snapshot.requestReplyFocus
        set(value) = update { it.copy(
            requests = it.requests.copy(
                requestReplyFocus = value,
            ),
        ) }
    var consumedReplyFocus: Int
        get() = snapshot.consumedReplyFocus
        set(value) = update { it.copy(
            requests = it.requests.copy(
                consumedReplyFocus = value,
            ),
        ) }
    override var dismissReply: Int
        get() = snapshot.dismissReply
        set(value) = update { it.copy(
            requests = it.requests.copy(
                dismissReply = value,
            ),
        ) }
    var consumedDismissReply: Int
        get() = snapshot.consumedDismissReply
        set(value) = update { it.copy(
            requests = it.requests.copy(
                consumedDismissReply = value,
            ),
        ) }
    var commentThreadVisible: Boolean
        get() = snapshot.commentThreadVisible
        set(value) = update { it.copy(
            reply = it.reply.copy(
                commentThreadVisible = value,
            ),
        ) }
    var fullscreen: Boolean
        get() = snapshot.fullscreen
        set(value) = update { it.copy(
            player = it.player.copy(
                fullscreen = value,
            ),
        ) }
    override var controlsVisible: Boolean
        get() = snapshot.controlsVisible
        set(value) = update { it.copy(
            player = it.player.copy(
                controlsVisible = value,
            ),
        ) }
    override var danmakuPanelOpen: Boolean
        get() = snapshot.danmakuPanelOpen
        set(value) = update { it.copy(
            player = it.player.copy(
                danmakuPanelOpen = value,
            ),
        ) }
    override var danmakuInteract: Int
        get() = snapshot.danmakuInteract
        set(value) = update { it.copy(
            requests = it.requests.copy(
                danmakuInteract = value,
            ),
        ) }
    override var orientationLocked: Boolean
        get() = snapshot.orientationLocked
        set(value) = update { it.copy(
            player = it.player.copy(
                orientationLocked = value,
            ),
        ) }
    var replyName: String?
        get() = snapshot.replyName
        set(value) = update { it.copy(
            reply = it.reply.copy(
                replyName = value,
            ),
        ) }
    var replyRoot: Long
        get() = snapshot.replyRoot
        set(value) = update { it.copy(
            reply = it.reply.copy(
                replyRoot = value,
            ),
        ) }
    var replyParent: Long
        get() = snapshot.replyParent
        set(value) = update { it.copy(
            reply = it.reply.copy(
                replyParent = value,
            ),
        ) }
    override var panelBackdrop by mutableStateOf<ImageBitmap?>(null)
    var commentSender: (suspend (String, String?) -> Boolean)? = null
    var pendingDanmakuAction by mutableStateOf<DanmakuActionRequest?>(null)
    override var danmakuOwnerMid by mutableLongStateOf(0L)
    override var styledDanmakuSender: StyledDanmakuSender? = null
    override var danmakuModeration: com.aritxonly.bdfun.feature.video.application.DanmakuModerationStateHolder? by mutableStateOf(null)
    override var danmakuReporter: (suspend (Long, com.aritxonly.bdfun.core.domain.DanmakuReportReason, String) -> Boolean)? = null
    override var danmakuVoteLoader: (suspend (List<Long>) -> Unit)? = null
    override var danmakuVotes: kotlinx.coroutines.flow.StateFlow<Map<Pair<Long, Long>, com.aritxonly.bdfun.core.domain.DanmakuVote>>? by mutableStateOf(null)
    override var danmakuLiker: (suspend (Long) -> Boolean)? = null
    override var danmakuSender: (suspend (String, Int, Int, Int) -> Boolean)? = null
    var playerCollapseScroll: ((Float) -> Float)? = null
    val playerUi get() = this
    val orientation get() = Orientation(this)
    val replyTarget get() = Reply(this)
    override fun requestAutoNext() { autoNextRequest++ }
    override fun registerPause(owner: Any?, hook: (Boolean) -> Unit) = pauses.register(owner, hook)
    override fun unregisterPause(hook: (Boolean) -> Unit) = pauses.unregister(hook)
    fun pauseFor(owner: Any) = pauses.pauseFor(owner)
    fun pauseAll(allowResume: Boolean = true) = pauses.pauseAll(allowResume)

    class Orientation(private val page: VideoPagePresentationState) {
        var locked: Boolean
            get() = page.orientationLocked
            set(value) { page.orientationLocked = value }
    }
    class Reply(private val page: VideoPagePresentationState) {
        var name: String?
            get() = page.replyName
            set(value) { page.replyName = value }
        var root: Long
            get() = page.replyRoot
            set(value) { page.replyRoot = value }
        var parent: Long
            get() = page.replyParent
            set(value) { page.replyParent = value }
        fun set(name: String, root: Long, parent: Long) {
            page.update { it.copy(
                reply = it.reply.copy(
                    replyName = name,
                    replyRoot = root,
                    replyParent = parent,
                ),
            ) }
        }
        fun clear() { page.update { it.copy(
            reply = it.reply.copy(
                replyName = null,
                replyRoot = 0L,
                replyParent = 0L,
            ),
        ) } }
    }
}

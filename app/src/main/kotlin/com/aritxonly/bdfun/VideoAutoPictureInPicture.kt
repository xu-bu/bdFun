package com.aritxonly.bdfun

import androidx.activity.ComponentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.aritxonly.bdfun.core.application.PlaybackPhase
import com.aritxonly.bdfun.core.application.PlaybackSnapshot
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** 现在能否进小窗：退出视频页与离开 App 共用同一判断（正在播、没在缓冲、没播完、设置允许）。 */
internal fun canEnterVideoPictureInPicture(snapshot: PlaybackSnapshot): Boolean {
    val s = AppGraph.settings
    // 用户主动暂停不进小窗；playWhenReady=false 表示暂停（缓冲中仍为 true）。
    // 例外：播放源还没准备好时播放器空闲、playWhenReady 仍是默认 false，按自动播放设置判断。
    val stillLoading = snapshot.phase == PlaybackPhase.Idle && !snapshot.ready && snapshot.error == null
    return com.aritxonly.bdfun.core.domain.shouldEnterPipOnExit(
        s.continuePlaybackAfterVideo, snapshot.playWhenReady, stillLoading, s.autoPlay,
        buffering = snapshot.phase == PlaybackPhase.Buffering,
        ended = snapshot.phase == PlaybackPhase.Ended || snapshot.ended)
}

/**
 * 最小化 App（上滑回桌面、切到别的应用）时自动进小窗，两条路一起走：
 * 1. 页面可见期间持续把系统的「自动进入画中画」设成当前能不能进（原生桌面最顺滑）；
 * 2. 部分厂商桌面不认这个开关：收到「用户离开」时自己进小窗（[onUserLeaving]）。
 * 「用户离开」在 App 内跳转（相关推荐、UP 主空间、分享面板）时也会触发，所以自己发起跳转前要
 * [markInAppLaunch]，回到页面再清掉。进不了小窗时不进，随后由
 * [com.aritxonly.bdfun.di.configureHiddenPlaybackGuard] 暂停，不留看不见的后台播放。
 */
internal class VideoAutoPictureInPicture(private val activity: ComponentActivity, private val inPip: () -> Boolean) {
    private var launchingInApp = false

    fun markInAppLaunch() { launchingInApp = true }

    fun onResumed() { launchingInApp = false }

    /** 上滑回桌面/切应用：系统已经自动进了（或正在进）小窗就不重复；App 内跳转不进。 */
    fun onUserLeaving(enter: () -> Boolean) {
        if (launchingInApp || inPip() || activity.isInPictureInPictureMode) return
        enter()
    }

    fun bind() {
        activity.lifecycleScope.launch {
            activity.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                com.aritxonly.bdfun.ui.BackgroundPlayback.state
                    .map { canEnterVideoPictureInPicture(it.playback) to it.playback.playWhenReady }
                    .distinctUntilChanged()
                    .collect { (allowed, playing) ->
                        if (inPip()) return@collect
                        runCatching {
                            activity.setPictureInPictureParams(com.aritxonly.bdfun.ui.videoPictureInPictureParams(
                                activity, playing, com.aritxonly.bdfun.ui.pipSourceRect(activity), autoEnter = allowed))
                        }
                    }
            }
        }
    }
}

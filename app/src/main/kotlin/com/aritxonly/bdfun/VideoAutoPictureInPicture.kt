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
 * 最小化 App（上滑回桌面、切到别的应用）时自动进小窗：页面可见期间持续把系统的「自动进入画中画」
 * 设成当前能不能进。进不了时不进，随后 App 整体隐藏由 [com.aritxonly.bdfun.di.configureHiddenPlaybackGuard] 暂停。
 */
internal class VideoAutoPictureInPicture(private val activity: ComponentActivity, private val inPip: () -> Boolean) {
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

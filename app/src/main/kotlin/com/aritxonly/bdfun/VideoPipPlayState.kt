package com.aritxonly.bdfun

import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import com.aritxonly.bdfun.ui.BackgroundPlayback
import com.aritxonly.bdfun.ui.pipSourceRect
import com.aritxonly.bdfun.ui.videoPictureInPictureParams
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** 视频页小窗：正在播放时进入，并让小窗里的播放/暂停按钮跟随实际播放状态。 */
internal class VideoPipPlayState(private val activity: ComponentActivity) {
    private var followJob: Job? = null

    /** 正在播放（未暂停、未缓冲、未播完）且允许继续播放时进入画中画；返回是否成功。 */
    fun enterIfPlaying(): Boolean {
        if (!canEnterVideoPictureInPicture(BackgroundPlayback.playbackSnapshot)) return false
        return runCatching {
            activity.enterPictureInPictureMode(videoPictureInPictureParams(
                activity, BackgroundPlayback.state.value.playback.playWhenReady, pipSourceRect(activity)))
        }.getOrDefault(false)
    }

    /** 在小窗、通知栏或耳机上切换播放后都要更新小窗按钮图标。 */
    fun follow() {
        followJob?.cancel()
        followJob = activity.lifecycleScope.launch {
            BackgroundPlayback.state
                .map { it.playback.playWhenReady }.distinctUntilChanged()
                .collect { playing ->
                    // 进 PiP 后不再传 sourceRectHint：这里拿到的是小窗自身矩形，
                    // 会覆盖入口矩形，并让系统重入状态随播放/暂停反复变化。
                    runCatching { activity.setPictureInPictureParams(videoPictureInPictureParams(activity, playing)) }
                }
        }
    }

    fun stop() {
        followJob?.cancel()
        followJob = null
    }
}

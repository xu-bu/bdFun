package com.aritxonly.bdfun

import android.app.KeyguardManager
import android.os.PowerManager
import androidx.activity.ComponentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.aritxonly.bdfun.core.application.PlaybackPhase
import com.aritxonly.bdfun.core.application.PlaybackSnapshot
import com.aritxonly.bdfun.core.domain.PipLeaveGate
import com.aritxonly.bdfun.core.domain.shouldEnterPipWhenLeavingApp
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
 * 最小化 App（上滑回桌面、切到别的应用）时自动进小窗，三条路一起走：
 * 1. 页面可见期间持续把系统的「自动进入画中画」设成当前能不能进（原生桌面最顺滑）；
 * 2. 部分厂商桌面不认这个开关：收到 [android.app.Activity.onUserLeaveHint] 时自己进小窗；
 * 3. 最近任务切换 / 快速切换应用时系统可能不发 onUserLeaveHint：在窗口还可见的 onPause 兜底进小窗。
 * 「用户离开」在 App 内跳转（相关推荐、UP 主空间、分享面板）时也会触发，所以自己发起跳转前要
 * [markInAppLaunch]，回到页面再清掉。三条路的成功进入由 [PipLeaveGate] 去重。
 * 进不了小窗时不进，随后由 [com.aritxonly.bdfun.di.configureHiddenPlaybackGuard] 暂停，
 * 不留看不见的后台播放。
 */
internal class VideoAutoPictureInPicture(private val activity: ComponentActivity, private val inPip: () -> Boolean) {
    private val gate = PipLeaveGate()

    fun markInAppLaunch() = gate.markInAppLaunch()

    fun onResumed() = gate.onResumed()

    /** 上滑回桌面/切应用：系统已经自动进了（或正在进）小窗就不重复；App 内跳转不进。 */
    fun onUserLeaving(enter: () -> Boolean) =
        gate.onLeaving(inPip() || activity.isInPictureInPictureMode, enter)

    /**
     * onPause 兜底：最近任务切换 / 快速切换应用时系统不保证回调 onUserLeaveHint。
     * 锁屏/熄屏留给锁屏听视频；App 内跳转由 [markInAppLaunch] 屏蔽；旋转和退出页面不进。
     */
    fun onBackgrounding(enter: () -> Boolean) {
        if (activity.isFinishing || activity.isChangingConfigurations || activity.isInMultiWindowMode) return
        val power = activity.getSystemService(PowerManager::class.java)
        val keyguard = activity.getSystemService(KeyguardManager::class.java)
        if (!shouldEnterPipWhenLeavingApp(
                screenInteractive = power?.isInteractive != false,
                keyguardLocked = keyguard?.isKeyguardLocked == true,
            )) return
        onUserLeaving(enter)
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

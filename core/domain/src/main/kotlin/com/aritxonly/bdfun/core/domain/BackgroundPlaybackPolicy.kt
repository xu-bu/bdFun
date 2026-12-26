package com.aritxonly.bdfun.core.domain

/** 缓冲时 isPlaying=false，但用户仍希望续播，必须按播放意图保活。 */
fun shouldKeepPlaybackAlive(backgroundEnabled: Boolean, active: Boolean, playWhenReady: Boolean): Boolean =
    backgroundEnabled && active && playWhenReady

/**
 * App 整体不可见（没有任何页面、也没有画中画小窗）时是否暂停所有播放：
 * 只有锁屏允许继续（锁屏听视频）；屏幕亮着却看不到 bdFun（回桌面没进小窗、小窗被划走、切到别的应用）
 * 一律暂停，不留看不见的后台播放。
 */
fun shouldPauseWhenAppHidden(screenInteractive: Boolean, keyguardLocked: Boolean): Boolean =
    screenInteractive && !keyguardLocked

/**
 * 离开 App（回桌面、最近任务切换、快速切换应用）时是否允许尝试自动进小窗：
 * 锁屏或熄屏留给「锁屏听视频」，不弹小窗。
 */
fun shouldEnterPipWhenLeavingApp(screenInteractive: Boolean, keyguardLocked: Boolean): Boolean =
    screenInteractive && !keyguardLocked

/** 页面退出偏好只约束真正关闭页面，不能把失去可见性当作退出。 */
fun shouldPauseForVideoPageExit(stopOnExit: Boolean, finishing: Boolean, changingConfiguration: Boolean): Boolean =
    stopOnExit && finishing && !changingConfiguration

/**
 * 退出视频页是否进入画中画：仅在设置允许、且还有画面可续播时进入。
 * playWhenReady 只代表播放意图——缓冲和播完时它仍为 true，但小窗只会转圈或停着，不放行。
 */
fun shouldEnterPipOnExit(
    continuePlaybackAfterVideo: Boolean, playWhenReady: Boolean,
    /** 播放源还没准备好（详情/播放地址还在加载，界面在转圈）：播放器空闲，playWhenReady 仍是默认的 false。 */
    stillLoading: Boolean = false,
    /** 加载完成后会自动开播；加载中退出时用它代替尚未生效的 playWhenReady。 */
    autoPlay: Boolean = false,
    /** 正在缓冲：没有可显示的帧，进小窗只会继续转圈。 */
    buffering: Boolean = false,
    /** 已播完（含 auto-next 正在切下一集）：当前没有续播画面。 */
    ended: Boolean = false,
): Boolean = continuePlaybackAfterVideo && !buffering && !ended &&
    (playWhenReady || (stillLoading && autoPlay))

/**
 * 看不到画面时是否只加载音频（省流量）：
 * - 页面不可见（锁屏、回桌面）：继续在后台播放才有意义；
 * - 画中画小窗贴边收起：只露出一条边，画面看不到，但仍在播放，与后台播放设置无关。
 * 用户已手动开了「听视频」时视频轨本来就关着，不由这里接管，恢复时也不要替用户打开画面。
 * 小窗正常显示时仍可见，不会走到不可见状态，所以不受影响。
 */
fun shouldUseAudioOnlyWhileHidden(
    backgroundPlay: Boolean, manualAudioOnly: Boolean,
    pageStopped: Boolean = true, pipStashed: Boolean = false,
): Boolean = !manualAudioOnly && ((pageStopped && backgroundPlay) || pipStashed)

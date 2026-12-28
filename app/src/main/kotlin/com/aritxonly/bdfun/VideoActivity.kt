package com.aritxonly.bdfun

import com.aritxonly.bdfun.navigation.readRouteIntent
import com.aritxonly.bdfun.navigation.finishForMissingRoute
import com.aritxonly.bdfun.navigateToVideo
import android.content.pm.ActivityInfo
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import com.aritxonly.bdfun.ui.LocalVideoPageState
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

/** 视频详情：独立 Activity；评论页留在本 Activity 内，避免播放器被销毁。 */
class VideoActivity : ComponentActivity() {
    private val pageState by lazy { AppGraph.videoPageState(lifecycleScope) }
    private val VideoPageBus get() = pageState
    private val PlayerUiState get() = pageState.playerUi
    private val VideoOrientationLock get() = pageState.orientation


    // ---- 自己监听传感器决定横竖屏 ----
    private var splitSystemBars = false
    private val windowState = com.aritxonly.bdfun.ui.VideoActivityWindowStateHolder()
    private var pipMode by windowState.pipMode

    private fun syncVideoSystemBars(split: Boolean = splitSystemBars) {
        splitSystemBars = split
        val dark = when (AppGraph.settings.darkMode) {
            1 -> false
            2 -> true
            else -> resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK ==
                android.content.res.Configuration.UI_MODE_NIGHT_YES
        }
        androidx.core.view.WindowCompat.getInsetsController(window, window.decorView)
            .isAppearanceLightStatusBars = split && !dark
    }

    private var orientationListener: android.view.OrientationEventListener? = null
    private var pendingLandscape: Boolean? = null
    private var pendingSince = 0L

    private val handler = android.os.Handler(android.os.Looper.getMainLooper())

    /**
     * 系统是否锁定了方向（下拉快捷开关里的「方向锁定」/ 设置里的「自动旋转屏幕」关闭）。
     * 锁定后即使 App 内的「自动旋转」是开的也不能转。
     */
    private fun systemRotationLocked(): Boolean = runCatching {
        Settings.System.getInt(
            contentResolver,
            Settings.System.ACCELEROMETER_ROTATION,
            1,
        ) == 0
    }.getOrDefault(false)

    private fun autoRotateAllowed(): Boolean =
        AppGraph.settings.autoRotate && !systemRotationLocked()

    /** 上一次真正生效的设备姿态（0 竖屏 / 1 横屏）：只有姿态真的翻转才驱动转屏。 */
    private var lastQuadrant: Int = -1

    private fun startOrientationTracking() {
        if (orientationListener != null) return
        lastQuadrant = if (
            resources.configuration.orientation ==
            android.content.res.Configuration.ORIENTATION_LANDSCAPE
        ) 1 else 0
        orientationListener = object : android.view.OrientationEventListener(
            this,
            android.hardware.SensorManager.SENSOR_DELAY_UI,
        ) {
            override fun onOrientationChanged(orientation: Int) {
                if (orientation == ORIENTATION_UNKNOWN) return
                // 每次方向变化都重新读：用户可能中途打开 / 关闭了方向锁定
                if (!PlayerUiState.fullscreen || !autoRotateAllowed() || VideoOrientationLock.locked) return
                // 判定：横屏要转到离水平 12° 以内（比上一版 18° 更严格）
                val landscape = orientation in 78..102 || orientation in 258..282
                val portrait =
                    orientation in 0..24 || orientation in 156..204 || orientation in 336..359
                val quadrant = when {
                    landscape -> 1
                    portrait -> 0
                    else -> return
                }
                // 姿态没变就不动：这样「竖屏时点全屏按钮」不会被传感器立刻扳回竖屏
                if (quadrant == lastQuadrant) {
                    pendingLandscape = null
                    return
                }
                val target = quadrant == 1
                if (pendingLandscape != target) {
                    pendingLandscape = target
                    pendingSince = System.currentTimeMillis()
                    return
                }
                // 姿态稳定保持 220ms 就转屏：再长会让「手机转过去 App 半天不跟」
                if (System.currentTimeMillis() - pendingSince < 220) return
                lastQuadrant = quadrant
                val wanted = if (target) {
                    ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
                } else {
                    ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                }
                if (requestedOrientation != wanted) {
                    if (BuildConfig.DEBUG) {
                        android.util.Log.d(
                            "ROTDBG",
                            "apply requestedOrientation=$wanted (angle=$orientation)",
                        )
                    }
                    requestedOrientation = wanted
                }
            }
        }.also { it.enable() }
        if (BuildConfig.DEBUG) {
            android.util.Log.d("ROTDBG", "orientation listener enabled")
        }
    }

    private fun stopOrientationTracking() {
        orientationListener?.disable()
        orientationListener = null
        pendingLandscape = null
    }

    override fun onResume() {
        super.onResume()
        autoPictureInPicture.onResumed()
        com.aritxonly.bdfun.ui.BackgroundPlayback.stopKeepAlive()
        // Split panes use the page theme under system bars; stacked/fullscreen video uses light icons.
        runCatching {
            syncVideoSystemBars()
        }
        if (!PlayerUiState.fullscreen) requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_USER
        if (autoRotateAllowed()) {
            startOrientationTracking()
        } else {
            stopOrientationTracking()

        }
    }

    override fun onPause() {
        // 在窗口仍可见的 onPause 启动，避免等 onStop 后触发后台启动限制。
        val background = com.aritxonly.bdfun.ui.BackgroundPlayback
        val playback = background.state.value
        if (com.aritxonly.bdfun.core.domain.shouldKeepPlaybackAlive(
                AppGraph.settings.backgroundPlay, playback.active, playback.playback.playWhenReady)) {
            background.startKeepAlive(this)
        }
        autoPictureInPicture.onBackgrounding(::enterPictureInPictureIfPlaying)
        super.onPause()
        stopOrientationTracking()
    }

    private fun openedFromVideoPage() = intent?.getBooleanExtra("fromVideoPage", false) == true

    /** 退出视频：若设置允许继续播放，先进入系统画中画；否则正常关闭。 */
    private fun exitVideoPage() {
        // 从相关推荐进来的页面，返回的是上一个视频页，上一页会自己续播。这一页再进小窗就是
        // 两个视频同时播放（上一页恢复与小窗并存时会直接崩回主页），所以只停掉这一页并关闭。
        if (AppGraph.settings.stopOnVideoPageExit || openedFromVideoPage()) {
            com.aritxonly.bdfun.ui.BackgroundPlayback.cancelHandOff()
            VideoPageBus.pauseFor(this)
            finish()
            return
        }
        if (!enterPictureInPictureIfPlaying()) finish()
    }

    /** 正在播放（未暂停、未缓冲、未播完）且允许继续播放时进入画中画；返回是否成功。 */
    private fun enterPictureInPictureIfPlaying(): Boolean {
        if (!canEnterVideoPictureInPicture(com.aritxonly.bdfun.ui.BackgroundPlayback.playbackSnapshot)) return false
        return runCatching {
            enterPictureInPictureMode(com.aritxonly.bdfun.ui.videoPictureInPictureParams(
                this, currentlyPlaying(), com.aritxonly.bdfun.ui.pipSourceRect(this)))
        }.getOrDefault(false)
    }

    private val spaceHandOff = VideoPipSpaceHandOff(this)
    private val autoPictureInPicture = VideoAutoPictureInPicture(this) { pipMode }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        autoPictureInPicture.onUserLeaving(::enterPictureInPictureIfPlaying)
    }

    // 所有 startActivity 最终都走这里：标记为 App 内跳转，避免把「打开相关推荐/空间页」当成离开 App 进小窗。
    @Deprecated("Activity API")
    override fun startActivityForResult(intent: android.content.Intent, requestCode: Int, options: Bundle?) {
        autoPictureInPicture.markInAppLaunch()
        @Suppress("DEPRECATION") super.startActivityForResult(intent, requestCode, options)
    }

    /**
     * 看视频时点进 UP 主空间：视频进小窗继续播，空间页开在下面的主界面任务里。
     * 进不了小窗（暂停、缓冲、关了继续播放、下面没有别的页面、从相关推荐进来）时返回 false，
     * 由调用方按原来的方式暂停后跳转。
     */
    fun openSpaceKeepingVideo(mid: Long): Boolean {
        if (mid <= 0 || isTaskRoot || openedFromVideoPage() || AppGraph.settings.stopOnVideoPageExit) return false
        spaceHandOff.arm(mid, taskId)
        if (enterPictureInPictureIfPlaying()) return true
        spaceHandOff.cancel()
        return false
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: android.content.res.Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        pipMode = isInPictureInPictureMode
        val pages = AppGraph.pictureInPicturePages
        if (isInPictureInPictureMode) {
            pages.enter(this) { closePictureInPicturePage(removeTask = false) }
            followPictureInPicturePlayState()
            spaceHandOff.launchPending()
            return
        }
        spaceHandOff.cancel()
        pageState.pictureInPictureStashed = false
        pipPlayStateJob?.cancel(); pipPlayStateJob = null
        pages.exit(this)
        // 离开画中画时页面已 stop：用户点了小窗的关闭（展开回全屏时页面仍是 STARTED）。
        // 关闭小窗应当停止播放并移除小窗所在的独立任务，而不是让它在后台继续响。
        if (lifecycle.currentState == androidx.lifecycle.Lifecycle.State.CREATED) {
            closePictureInPicturePage(removeTask = true)
        }
    }

    /** 小窗贴边收起时只露出一条边、看不到画面：播放器只播音频省流量，拉出来再恢复画面。 */
    override fun onPictureInPictureUiStateChanged(pipState: android.app.PictureInPictureUiState) {
        super.onPictureInPictureUiStateChanged(pipState)
        pageState.pictureInPictureStashed = pipMode && pipState.isStashed
    }

    private var pipPlayStateJob: kotlinx.coroutines.Job? = null
    private fun currentlyPlaying() = com.aritxonly.bdfun.ui.BackgroundPlayback.state.value.playback.playWhenReady

    /** 小窗里的播放/暂停按钮跟随实际播放状态（在小窗、通知栏或耳机上切换后都要更新图标）。 */
    private fun followPictureInPicturePlayState() {
        pipPlayStateJob?.cancel()
        pipPlayStateJob = lifecycleScope.launch {
            com.aritxonly.bdfun.ui.BackgroundPlayback.state
                .map { it.playback.playWhenReady }.distinctUntilChanged()
                .collect { playing ->
                    // 进 PiP 后不再传 sourceRectHint：这里拿到的是小窗自身矩形，
                    // 会覆盖入口矩形，并让系统重入状态随播放/暂停反复变化。
                    runCatching {
                        setPictureInPictureParams(
                            com.aritxonly.bdfun.ui.videoPictureInPictureParams(this@VideoActivity, playing))
                    }
                }
        }
    }

    /**
     * 关闭画中画页面：先取消离开时登记的后台交接并暂停，再结束页面。
     * 不取消交接的话，页面销毁时播放器会被交给后台，声音继续（关闭小窗后仍在播 / 与新视频叠在一起）。
     * 被新视频页替换时只 finish：新页面可能与它同任务，不能连任务一起移除。
     */
    private fun closePictureInPicturePage(removeTask: Boolean) {
        if (isFinishing || isDestroyed) return
        com.aritxonly.bdfun.ui.BackgroundPlayback.cancelHandOff()
        VideoPageBus.pauseFor(this)
        if (removeTask) finishAndRemoveTask() else finish()
    }

    override fun onStop() {
        // 不可见不等于退出视频页；Home、锁屏与隐藏画中画由后台播放设置控制。
        if (com.aritxonly.bdfun.core.domain.shouldPauseForVideoPageExit(
                AppGraph.settings.stopOnVideoPageExit, isFinishing, isChangingConfigurations)) {
            com.aritxonly.bdfun.ui.BackgroundPlayback.cancelHandOff()
            VideoPageBus.pauseFor(this)
        }
        super.onStop()
    }

    override fun onDestroy() {
        AppGraph.pictureInPicturePages.exit(this)
        // 只有真正退出这个视频页才清相关推荐；从相关推荐进另一个视频时
        // 这个 Activity 只是 stop、不会 finish，所以返回时不会重载。
        pageState.readCache.close(if (isFinishing) VideoPageBus.currentBvid else null)
        super.onDestroy()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            // 从评论/空间等页面返回或转场结束时，补一次图标明暗同步。
            runCatching {
                syncVideoSystemBars()
            }
        }
    }

    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        if (!PlayerUiState.fullscreen) requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_USER
        if (BuildConfig.DEBUG) {
            android.util.Log.d(
                "ROTDBG",
                "onConfigChanged orientation=${newConfig.orientation} rotation=${display?.rotation} " +
                    "size=${resources.displayMetrics.widthPixels}x${resources.displayMetrics.heightPixels} " +
                    "reqOri=$requestedOrientation",
            )
        }
    }

    /**
     * 视频页的状态栏样式：
     * - 沉浸：状态栏透明，视频才真正铺到状态栏下面
     * - 非沉浸：状态栏保持黑色（与旧版一致）
     */
    private fun applyStatusBarStyle(immersive: Boolean) {
        enableEdgeToEdge(
            // Content paints each pane to the window edges; system bars must not add a solid strip.
            statusBarStyle = androidx.activity.SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = androidx.activity.SystemBarStyle.auto(
                android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT,
            ) { resources ->
                when (AppGraph.settings.darkMode) {
                    1 -> false
                    2 -> true
                    else -> resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK ==
                        android.content.res.Configuration.UI_MODE_NIGHT_YES
                }
            },
        )
        window.isNavigationBarContrastEnforced = false
    }

    @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AppGraph.ensure(applicationContext)
        // 任何方式新开视频页，都先停掉后台播放器，避免两路声音。
        com.aritxonly.bdfun.ui.BackgroundPlayback.stopDetached()
        // 同理：旧视频页若还在画中画小窗里，新视频页打开时把它关掉。
        AppGraph.pictureInPicturePages.closeOthers(this)
        autoPictureInPicture.bind()
        applyStatusBarStyle(AppGraph.settings.videoImmersiveStatusBar)
        if (android.os.Build.VERSION.SDK_INT >= 33 && !AppGraph.settings.notifAsked) {
            val granted = checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) ==
                android.content.pm.PackageManager.PERMISSION_GRANTED
            if (!granted) {
                AppGraph.settings.notifAsked = true
                runCatching {
                    requestPermissions(
                        arrayOf(android.Manifest.permission.POST_NOTIFICATIONS),
                        1001,
                    )
                }
            }
        }
        val isLoggedIn = AppGraph.loginStatus::isLoggedIn
        val settings = AppGraph.settings
        val route = readRouteIntent(intent) as? com.aritxonly.bdfun.core.navigation.Route.Video
        val requestedBvid = route?.bvid?.takeIf { it.isNotBlank() } ?: intent?.getStringExtra("bvid")
        val requestedAid = route?.aid ?: intent?.getLongExtra("aid", 0L) ?: 0L
        if (route?.snapshot == null && requestedBvid.isNullOrBlank() && requestedAid <= 0L) {
            finishForMissingRoute("视频标识")
            return
        }
        pageState.holdFirstAutoPlay = route?.autoPlay == false
        if (pageState.holdFirstAutoPlay) lifecycleScope.launch {
            // 用户按了播放（播放意图变为 true）才解除，之后换集/清晰度恢复按设置自动播放。
            com.aritxonly.bdfun.ui.BackgroundPlayback.state.first { pageState.heldSourcePrepared && it.playback.playWhenReady }
            pageState.releaseAutoPlayHold()
        }
        setContent {
            com.aritxonly.bdfun.ui.PhotoViewerRoot(animationsEnabled = settings.animationsEnabled) {
            androidx.compose.runtime.CompositionLocalProvider(LocalVideoPageState provides pageState,
                com.aritxonly.bdfun.feature.settings.presentation.LocalSettingsBindings provides settings,
                com.aritxonly.bdfun.ui.LocalRichTextDependencies provides AppGraph.richTextDependencies,
                com.aritxonly.bdfun.ui.LocalWatchRecords provides AppGraph.watchRecords) {
            com.aritxonly.bdfun.ui.VideoActivityContent(isLoggedIn, settings, route, requestedBvid, requestedAid, pipMode,
                com.aritxonly.bdfun.ui.VideoActivityHostActions(
                    onBack = ::exitVideoPage,
                    finish = ::finish,
                    applyStatusBarStyle = ::applyStatusBarStyle,
                    resyncSystemBars = { syncVideoSystemBars() },
                    syncSystemBars = { syncVideoSystemBars(it) },
                    openVideo = { navigateToVideo(this@VideoActivity, it) },
                    openedFromVideoPage = { intent?.getBooleanExtra("fromVideoPage", false) == true },
                    hasWindow = { window != null },
                ))
            }
            }
        }
    }
}

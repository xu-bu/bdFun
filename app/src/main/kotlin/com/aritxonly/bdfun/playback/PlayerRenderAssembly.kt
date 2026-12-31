package com.aritxonly.bdfun.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.aritxonly.bdfun.BrandPink
import com.aritxonly.bdfun.feature.video.presentation.VideoPlaybackPlatform

/** 平台动作/资源按原页面装配；各getter与slot保留原条件分支中的读取时机。 */
@Composable
internal fun rememberPlayerRenderPorts(
    playback: VideoPlaybackPlatform, media: VideoMediaInput, presentation: VideoPlayerPresentation,
    actions: VideoPlayerActions, ui: VideoPlayerUiStateHolder,
): PlayerRenderPorts {
    val context = LocalContext.current
    val page = LocalVideoPageState.current
    val settings = page.settings
    // 全屏播放 60 / 全屏操作 120；半屏不锁，避免评论列表被压到 60。
    BindPlayerWindowRefreshRate(playback, ui, presentation.fullscreen)
    val viewer = com.aritxonly.bdfun.AppGraph.session.value
    // 把手机播放器交给进程级投屏会话：投屏后静音、拖进度同步电视都靠它。
    DisposableEffect(playback) {
        val session = com.aritxonly.bdfun.AppGraph.castSession
        session.attachPhonePlayback(playback)
        onDispose { session.detachPhonePlayback(playback) }
    }
    val fsActions = VideoFullscreenActionBindings(context, playback, presentation.fullscreenInfo, actions, ui, page,
        com.aritxonly.bdfun.AppGraph.castSession).create()
    return PlayerRenderPorts(
        page = page,
        gestures = PlayerGestureOptions({ settings.gestureBrightnessVolume }, { settings.boostDefaultSpeed },
            { settings.gestureCenterFullscreen }, { settings.gestureBoostSwipe },
            { settings.vibrationEnabled }),
        fullscreenActions = fsActions,
        picture = VideoPictureSettings(
            settings.progressBarMode,
            settings.hotDanmakuEnabled,
            BrandPink,
            settings.danmakuStroke,
            hotDanmakuTextScale = if (presentation.fullscreen) settings.danmakuScaleFullscreen else settings.danmakuScaleInline,
            danmakuOpacity = settings.danmakuOpacity,
            showViewerCount = settings.showViewerCount,
        ),
        surface = rememberPlayerSurfaceSlots(),
        buffering = PlayerBufferingPorts(
            indicator = { modifier -> TvBuffering(modifier = modifier, tvSize = 26.4.dp) },
            // 与打开相关推荐一致：先暂停，返回本页时自动续播。
            openCache = { page.pauseAll(); com.aritxonly.bdfun.navigateToCache(context) },
        ),
        cover = { cover, modifier -> InlinePlayerCover(cover, modifier) },
        inlineAppearance = ::inlinePlayerAppearance,
        fullscreenVisuals = {
            val chrome = rememberFullscreenChromeAssembly()
            PlayerFullscreenVisuals(chrome.appearance, chrome.slots, settings.danmakuOn, settings.backgroundPlay)
        },
        danmakuComposer = PlayerDanmakuComposePorts(
            { page.styledDanmakuSender },
            allowVipColor = viewer?.vip == true,
            allowUpIdentity = viewer != null && viewer.mid > 0 && viewer.mid == page.danmakuOwnerMid,
        ),
        danmakuOverlays = { visible ->
            if (visible && !settings.danmakuBlockAdvanced && !ui.fsAudioOnly.value) {
                SpecialVideoDanmakuOverlay(media.danmaku, playback, ui, page.aid, presentation.fullscreenInfo.currentCid)
            }
            DanmakuSelectionActions(playback, presentation.fullscreenInfo.currentCid)
        },
        inlineMore = { PlayerInlineMore(playback, media, presentation, actions, fsActions, ui) },
    )
}

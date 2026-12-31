package com.aritxonly.bdfun.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateRotation
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.viewinterop.AndroidView
import com.aritxonly.bdfun.core.domain.VIDEO_ZOOM_MAX
import com.aritxonly.bdfun.core.domain.VIDEO_ZOOM_MIN
import com.aritxonly.bdfun.core.model.video.SponsorSegment
import com.aritxonly.bdfun.feature.video.presentation.VideoPlaybackPlatform

@Composable
fun PlayerSurface(
    playback: VideoPlaybackPlatform,
    media: VideoMediaInput,
    presentation: VideoPlayerPresentation,
    ui: VideoPlayerUiStateHolder,
    danmakuVisible: Boolean,
    btLatencyMs: Int,
    sponsor: SponsorSegment?,
    picture: VideoPictureSettings, slots: PlayerSurfaceSlots,
    onSkip: (SponsorSegment) -> Unit,
) {
    val state = playback.state.collectAsState()
    val playing by remember(playback) { derivedStateOf { state.value.playing } }
    // 不在这里读位置/弹幕帧时间：它们每秒变化数次到 60 次，读了整个画面层都会跟着重组。
    // 弹幕在自己的时钟回调里读 frameMs，常显进度条在绘制阶段读。
    var playerViewRef by ui.playerViewRef
    val fullscreen = presentation.fullscreen
    val danmaku = media.danmaku
    val boosting by ui.boosting
    val boostSpeed by ui.boostSpeed
    val speed by ui.speed
    Box(
        modifier = playerPictureTransform(ui),
    ) {
        AndroidView(
            factory = { ctx ->
                playback.createOutput(ctx).also { playerViewRef = it }.view
            },
            modifier = Modifier.fillMaxSize(),
        )

        if (danmakuVisible) {
            val hot = if (picture.hotDanmakuEnabled && !ui.fsAudioOnly.value) ui.danmakuHit.hotPresentation.value
                else HotDanmakuPresentation()
            slots.danmaku(danmaku, { ui.frameMs.longValue - btLatencyMs }, playing,
                if (boosting) boostSpeed else speed, Modifier.fillMaxSize(), fullscreen, hot, ui.danmakuHit)
        }

        // 小窗里改由 PlayerPipProgressBar 显示，避免叠两条。
        if (!presentation.pictureInPicture) {
            PlayerAlwaysProgress(ui, fullscreen, picture.progressBarMode, picture.accentColor)
        }
        PlayerHotDanmakuOverlay(ui, fullscreen, picture, danmakuVisible)
        if (sponsor != null) {
            PlayerSponsorOverlay(sponsor, fullscreen, picture.accentColor) { segment ->
                onSkip(segment)
            }
        }

    }

}

private fun playerPictureTransform(ui: VideoPlayerUiStateHolder): Modifier {
    val fsMirror by ui.fsMirror
    var videoScale by ui.videoScale
    var videoRotation by ui.videoRotation
    var videoOffset by ui.videoOffset
    val fsColorAssist by ui.fsColorAssist
    return Modifier
        .fillMaxSize()
        .graphicsLayer {
            scaleX = (if (fsMirror) -1f else 1f) * videoScale
            scaleY = videoScale
            rotationZ = videoRotation
            translationX = videoOffset.x * size.width
            translationY = videoOffset.y * size.height
        }
        .pointerInput(Unit) {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false)
                while (true) {
                    val event = awaitPointerEvent()
                    if (event.changes.count { it.pressed } >= 2) {
                        val zoom = event.calculateZoom()
                        val pan = event.calculatePan()
                        val rotation = event.calculateRotation()
                        videoScale = (videoScale * zoom).coerceIn(VIDEO_ZOOM_MIN, VIDEO_ZOOM_MAX)
                        videoRotation += rotation
                        videoOffset += Offset(pan.x / size.width, pan.y / size.height)
                        event.changes.forEach { it.consume() }
                    }
                    if (event.changes.none { it.pressed }) break
                }
            }
        }
        .drawWithContent {
            drawContent()
            when (fsColorAssist) {
                1 -> drawRect(Color.Gray, blendMode = BlendMode.Saturation)
                2 -> drawRect(Color(0x3300A8FF), blendMode = BlendMode.Color)
            }
        }
}

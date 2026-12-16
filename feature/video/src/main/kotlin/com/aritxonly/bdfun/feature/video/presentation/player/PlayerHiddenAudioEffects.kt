package com.aritxonly.bdfun.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.aritxonly.bdfun.core.domain.shouldUseAudioOnlyWhileHidden
import com.aritxonly.bdfun.feature.video.presentation.VideoPlaybackPlatform

/**
 * 看不到画面时自动「听视频」：关掉视频轨，只下载和解码音频；能看到画面时再打开视频轨
 * （播放器会先补一小段画面缓冲）。两种情况：
 * - 锁屏/回桌面：页面 ON_STOP 且继续后台播放；
 * - 画中画小窗贴边收起：只露出一条边，拉出来就恢复。
 * 与手动「听视频」用同一个开关，但不改 fsAudioOnly，恢复后界面保持原样。
 */
@Composable
fun BindPlayerHiddenAudioOnly(
    playback: VideoPlaybackPlatform, ui: VideoPlayerUiStateHolder, page: PlayerPageHost, backgroundPlay: () -> Boolean,
) {
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    val currentBackgroundPlay by rememberUpdatedState(backgroundPlay)
    val gate = remember(playback) { HiddenVideoGate(playback, ui) }
    DisposableEffect(lifecycleOwner, gate) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> gate.update(stopped = true, backgroundPlay = currentBackgroundPlay())
                Lifecycle.Event.ON_START -> gate.update(stopped = false, backgroundPlay = currentBackgroundPlay())
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        // 页面关闭（交给唱片继续播放）时不恢复画面：后台播放器本来就看不到画面，继续只加载音频。
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(gate, page) {
        snapshotFlow { page.pictureInPictureStashed }.collect { stashed ->
            gate.update(stashed = stashed, backgroundPlay = currentBackgroundPlay())
        }
    }
}

/** 记住是谁关的视频轨：只有自己关掉的才由自己恢复，避免覆盖手动「听视频」。 */
private class HiddenVideoGate(private val playback: VideoPlaybackPlatform, private val ui: VideoPlayerUiStateHolder) {
    private var stopped = false
    private var stashed = false
    private var videoOff = false

    fun update(stopped: Boolean = this.stopped, stashed: Boolean = this.stashed, backgroundPlay: Boolean) {
        this.stopped = stopped
        this.stashed = stashed
        val manual = ui.fsAudioOnly.value
        val hidden = shouldUseAudioOnlyWhileHidden(backgroundPlay, manual, pageStopped = stopped, pipStashed = stashed)
        when {
            hidden && !videoOff -> { videoOff = true; playback.setVideoEnabled(false) }
            !stopped && !stashed && videoOff -> { videoOff = false; playback.setVideoEnabled(!manual) }
        }
    }
}

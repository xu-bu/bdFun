package com.aritxonly.bdfun.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import com.aritxonly.bdfun.core.application.PlaybackController
import com.aritxonly.bdfun.core.application.PlaybackPhase
import com.aritxonly.bdfun.feature.video.application.PlaybackTrackingStateHolder
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun BindPlayerProgressTracking(
    playback: PlaybackController,
    bvid: String,
    ui: VideoPlayerUiStateHolder,
    trackingController: PlaybackTrackingStateHolder, page: PlayerPageHost,
    progress: com.aritxonly.bdfun.core.domain.PlaybackProgressRepository, resumePlayback: () -> Boolean,
) {
    val state = playback.state.collectAsState()
    val playing by remember(playback) { derivedStateOf { state.value.playing } }
    val ready by remember(playback) { derivedStateOf { state.value.ready } }
    val buffering by remember(playback) {
        derivedStateOf { state.value.phase == PlaybackPhase.Buffering || state.value.phase == PlaybackPhase.Idle }
    }
    var lastProgressSaveAt by ui.lastProgressSaveAt
    val mediaSession by ui.mediaSession
    val speed by ui.speed
    val historyScope = rememberCoroutineScope()
    LaunchedEffect(playing, ready) {
        while (ready) {
            val tick = playback.refresh()
            val positionMs = tick.positionMs
            val bufferedMs = tick.bufferedMs
            val durationMs = tick.durationMs
            val playing = tick.playing
            val ended = tick.ended
            page.danmakuProgressMs = positionMs
            ui.progressPositionMs.longValue = positionMs
            ui.progressDurationMs.longValue = durationMs
            // 上报官方历史记录：首次 3 秒后，之后每 15 秒一次；播放结束时补一次
            val now = System.currentTimeMillis()
            if (now - lastProgressSaveAt >= 10_000L) {
                lastProgressSaveAt = now
                // 时长未解析（如起播瞬间的 00:00）或播放出错时的位置不可信，
                // 写进去会成为下次起播的越界续播位置，导致根本播不了。
                if (durationMs > 0L && tick.error == null) {
                    ui.preparedMediaKey.value?.split(":")?.let { key ->
                        val cid = key.getOrNull(1)?.toLongOrNull() ?: 0L
                        // 观看记录（封面进度条/合集定位）不受「继续播放」开关影响；续播进度仍按原开关保存。
                        progress.recordWatch(key[0], cid, positionMs, durationMs)
                        if (resumePlayback()) progress.save(key[0], cid, positionMs, durationMs)
                    }
                }
            }
            // 独立协程保持原 300ms 轮询节奏，节流与 busy 由纯状态容器处理。
            historyScope.launch { trackingController.reportIfDue(page.aid, page.cid, tick, now) }
            mediaSession?.onPlayerState(
                playing = playing,
                buffering = buffering,
                positionMs = positionMs,
                durationMs = durationMs,
                speed = speed,
            )
            delay(if (playing) 300 else 700)
        }
    }

}

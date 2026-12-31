package com.aritxonly.bdfun.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.geometry.Offset
import com.aritxonly.bdfun.core.domain.VideoZoom
import com.aritxonly.bdfun.core.domain.VideoZoomStorage
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.drop

/** 双指停下多久后才写盘：缩放过程中每帧都在变。 */
private const val ZOOM_SAVE_DELAY_MS = 400L

/**
 * 全屏时按视频恢复上次的手动缩放，并记住新的调整；「取消缩放」会连记录一起清掉。
 * 半屏和小窗显示完整画面，不套用全屏的缩放。只记缩放和位置，不记双指带出来的旋转。
 * 要放在换视频重置缩放的 effect 之后：这里读到的当前值不会是上一个视频的。
 */
@Composable
internal fun BindPlayerZoomMemory(
    bvid: String, cid: Long, fullscreen: Boolean, ui: VideoPlayerUiStateHolder, storage: VideoZoomStorage,
) {
    LaunchedEffect(bvid, cid, fullscreen) {
        val current = ui.currentZoom()
        if (!fullscreen) {
            ui.applyZoom(VideoZoom())
            return@LaunchedEffect
        }
        // 半屏时已经缩放过就带进全屏，并作为新的记录。
        if (current.isDefault) ui.applyZoom(storage.read(bvid)) else storage.write(bvid, current)
        var pending: VideoZoom? = null
        try {
            snapshotFlow { ui.currentZoom() }.drop(1).collectLatest { zoom ->
                pending = zoom
                delay(ZOOM_SAVE_DELAY_MS)
                storage.write(bvid, zoom)
                pending = null
            }
        } finally {
            // 刚缩放完就退出全屏或关掉页面，也不能丢。
            pending?.let { storage.write(bvid, it) }
        }
    }
}

private fun VideoPlayerUiStateHolder.currentZoom() =
    VideoZoom(videoScale.floatValue, videoOffset.value.x, videoOffset.value.y)

private fun VideoPlayerUiStateHolder.applyZoom(zoom: VideoZoom) {
    videoScale.floatValue = zoom.scale
    videoRotation.floatValue = 0f
    videoOffset.value = Offset(zoom.offsetX, zoom.offsetY)
}

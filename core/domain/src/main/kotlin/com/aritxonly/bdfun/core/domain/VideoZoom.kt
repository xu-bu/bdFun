package com.aritxonly.bdfun.core.domain

import kotlin.math.abs

/** 手动缩放视频用的位置：偏移按画面宽高的比例存，换屏幕方向或换设备后仍对得上。 */
data class VideoZoom(val scale: Float = 1f, val offsetX: Float = 0f, val offsetY: Float = 0f) {
    /** 几乎没缩放就当作没调过：此时界面也不显示「取消缩放」，单独留着偏移会没法复原。 */
    val isDefault: Boolean get() = abs(scale - 1f) <= 0.01f
}

/** 按视频记住全屏时的手动缩放（多用于裁掉自带黑边）；写入默认值等于删除。 */
interface VideoZoomStorage {
    fun read(bvid: String): VideoZoom
    fun write(bvid: String, zoom: VideoZoom)
}

const val VIDEO_ZOOM_MIN = 0.4f
const val VIDEO_ZOOM_MAX = 3f

fun encodeVideoZoom(zoom: VideoZoom, timestampMs: Long): String =
    "${zoom.scale},${zoom.offsetX},${zoom.offsetY},$timestampMs"

/** 读不懂的记录按没缩放处理；数值收进手势允许的范围，避免画面被移出屏幕。 */
fun decodeVideoZoom(raw: String?): VideoZoom {
    val values = raw?.split(",")?.take(3)?.mapNotNull { it.toFloatOrNull()?.takeIf(Float::isFinite) }
    if (values == null || values.size < 3) return VideoZoom()
    return VideoZoom(values[0].coerceIn(VIDEO_ZOOM_MIN, VIDEO_ZOOM_MAX), values[1].coerceIn(-1f, 1f), values[2].coerceIn(-1f, 1f))
}

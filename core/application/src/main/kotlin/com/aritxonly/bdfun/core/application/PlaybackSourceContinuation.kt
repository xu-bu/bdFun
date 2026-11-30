package com.aritxonly.bdfun.core.application

/** 仅同一视频/分 P 换源继承实时位置；新条目仍使用入口提供的恢复位置。 */
fun continuePlaybackSource(
    previousKey: String?, source: PlaybackSource, current: PlaybackSnapshot,
): PlaybackSource = if (source.mediaKey != null && source.mediaKey == previousKey) {
    source.copy(resumePositionMs = current.positionMs.coerceAtLeast(0),
        autoPlay = current.playWhenReady, speed = current.speed)
} else source

/** 结尾保护区：位置落进最后 2 秒等于马上播完，直接从头播。 */
private const val RESUME_TAIL_GUARD_MS = 2_000L

/**
 * 起播位置必须在媒体时长内。越界位置会让 Media3 的 progressive/DASH 合并源直接
 * seek 失败（表现为「一直缓冲到播放失败」，而非慢速加载）。时长未知时不猜，
 * 交回播放器与回退重试处理。
 */
fun clampResumePositionMs(positionMs: Long, durationMs: Long): Long {
    val safe = positionMs.coerceAtLeast(0L)
    if (durationMs <= 0L) return safe
    val limit = durationMs - RESUME_TAIL_GUARD_MS
    return if (limit <= 0L || safe >= limit) 0L else safe
}

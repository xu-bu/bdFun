package com.aritxonly.bdfun.core.domain

/** 保留 1500ms 静止门槛和 0/1/60Hz 请求值，窗口能力由 Android 适配层处理。 */
fun targetPlaybackRefreshRate(enabled: Boolean, idleMs: Long, playing: Boolean, fullscreen: Boolean): Float = when {
    !enabled || idleMs < 1500L -> 0f
    playing || fullscreen -> 60f
    else -> 1f
}

/** 全屏操作播放器控件时临时放宽到的帧率：拖进度条、划面板在 120Hz 面板上要跟手。 */
const val INTERACTION_REFRESH_HZ = 120f

/** 非 1 倍速全屏播放时请求的帧率；面板不支持 120 时系统会就近选择。 */
const val SPEED_CHANGED_REFRESH_HZ = 120f

/** 松手后继续保留操作帧率的时间，避免刚停手就切刷新率、动画正好卡在切换那一拍。 */
const val INTERACTION_LINGER_MS = 1_200L

/**
 * 播放器窗口刷新率：
 * - 半屏 → 0（一律不请求）：详情页还要刷评论，整页压到 60 会让列表明显变钝；
 *   弹幕本身有独立限帧，不需要靠窗口帧率兜底。
 * - 全屏操作中 → 120：控件/面板/拖动需要跟手；
 * - 全屏播放且静止 → 60：1 倍速时视频本身 ≤60 帧，弹幕按 60 限帧，够用且省电；
 * - 全屏非 1 倍速播放 → 120：倍速后每秒要显示的帧数 = 原帧率 × 倍速。30 帧 1.5 倍是 45 帧、
 *   60 帧 2 倍是 120 帧，60Hz 下前者间隔不均匀（一顿一顿）、后者丢一半帧；120Hz 下明显更均匀；
 * - 全屏暂停且静止 → 0：交还系统，避免进度条和弹幕被锁在低帧率上像卡住。
 *
 * 0 在 Android 适配层表示「不请求」，不是 0Hz。
 */
fun playerWindowRefreshRateHz(
    playing: Boolean, interacting: Boolean, fullscreen: Boolean, speed: Float = 1f,
): Float = when {
    !fullscreen -> 0f
    interacting -> INTERACTION_REFRESH_HZ
    playing && kotlin.math.abs(speed - 1f) > 0.01f -> SPEED_CHANGED_REFRESH_HZ
    playing -> 60f
    else -> 0f
}

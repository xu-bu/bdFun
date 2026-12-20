package com.aritxonly.bdfun.core.domain

/**
 * 两种 seek 手势的敏感度刻意拉开：进度条是绝对定位（拖到哪跳到哪），
 * 适合一次跳 25% 这样的大跨度；画面横拖是相对微调，适合 ±5 秒。
 */
object SeekGesturePolicy {
    /** 进度条：拖过 swipeSpan 的多少比例让 seekLook 满格；越小反馈越快。 */
    const val SEEK_LOOK_SPAN = 0.05f

    /** 画面横拖：拖满屏宽占时长的比例；越小越适合秒级微调。 */
    const val WINDOW_DRAG_SPAN = 0.08f

    /** 画面横拖的 seekLook：拖过屏宽多少比例满格；比进度条大，反馈更缓。 */
    const val WINDOW_LOOK_SPAN = 0.06f

    fun windowDragDelta(fraction: Float, durationMs: Long): Long =
        (fraction * durationMs * WINDOW_DRAG_SPAN).toLong()

    fun seekLook(fraction: Float, span: Float): Float = (fraction / span).coerceIn(-1f, 1f)
}

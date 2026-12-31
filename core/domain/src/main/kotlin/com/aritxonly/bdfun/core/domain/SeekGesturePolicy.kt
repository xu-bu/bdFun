package com.aritxonly.bdfun.core.domain

/**
 * 两种 seek 手势的敏感度刻意拉开：进度条是绝对定位（拖到哪跳到哪），
 * 适合一次跳 25% 这样的大跨度；画面横拖是相对微调，适合 ±5 秒。
 */
object SeekGesturePolicy {
    /** 进度条：拖过 swipeSpan 的多少比例让 seekLook 满格；越小反馈越快。 */
    const val SEEK_LOOK_SPAN = 0.05f

    /** 画面横拖：拖满屏宽占时长的比例；越小越适合秒级微调。0.08、0.12 都嫌慢，再放大到 1.5 倍。 */
    const val WINDOW_DRAG_SPAN = 0.18f

    /** 画面横拖的 seekLook：拖过屏宽多少比例满格；比进度条大，反馈更缓。 */
    const val WINDOW_LOOK_SPAN = 0.06f

    fun windowDragDelta(fraction: Float, durationMs: Long): Long =
        (fraction * durationMs * WINDOW_DRAG_SPAN).toLong()

    fun seekLook(fraction: Float, span: Float): Float = (fraction / span).coerceIn(-1f, 1f)

    /** 按住进度条拖动的倍率：手指移过进度条宽度的 10%，进度挪 20%。 */
    const val SCRUB_SPEED = 2f

    /**
     * 按住进度条拖动：从按下时的播放位置出发，按手指位移的 [SCRUB_SPEED] 倍挪动，
     * 不会因为按在别处而先跳过去。
     */
    fun scrubRatio(startRatio: Float, dragFraction: Float): Float =
        (startRatio + dragFraction * SCRUB_SPEED).coerceIn(0f, 1f)

    /**
     * 松手时跳到哪（null = 不跳）：
     * - 拖动过：跳到拖到的位置；
     * - 没拖、很快抬起（轻点）：跳到点的位置；
     * - 没拖、按住超过长按时间：只是「抓住」了进度条，松手什么也不做。
     */
    fun releaseRatio(moved: Boolean, heldMs: Long, longPressMs: Long, tapRatio: Float, dragRatio: Float): Float? = when {
        moved -> dragRatio
        heldMs < longPressMs -> tapRatio.coerceIn(0f, 1f)
        else -> null
    }
}

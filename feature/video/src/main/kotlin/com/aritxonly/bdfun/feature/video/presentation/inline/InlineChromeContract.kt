package com.aritxonly.bdfun.ui

data class InlineChromeState(
    val playing: Boolean,
    val positionMs: Long,
    val durationMs: Long,
    val bufferedMs: Long,
    val scrubbing: Boolean,
    val seekLook: Float,
    val immersiveStatusBar: Boolean,
    /** 视频原始宽高比；竖屏全屏按钮已常驻，此字段仅供兼容投影层使用。 */
    val portraitVideo: Boolean = false,
)

data class InlineChromeActions(
    val onBack: () -> Unit,
    val onHome: () -> Unit,
    val onRewind6: () -> Unit,
    val onPlayPause: () -> Unit,
    val onSeek: (Long) -> Unit,
    val onScrubStart: () -> Unit,
    val onScrubEnd: () -> Unit,
    val onScrubLook: (Float) -> Unit,
    /** 进入全屏；portrait=true 为竖屏视频的竖屏全屏（窗口不转成横屏）。 */
    val onFullscreen: (portrait: Boolean) -> Unit,
    val onListen: () -> Unit,
    val onCast: () -> Unit,
    val onMore: () -> Unit,
)

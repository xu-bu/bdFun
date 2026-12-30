package com.aritxonly.bdfun.core.domain

/**
 * 旋转只为紧凑设备自动进入全屏；展开的大屏保留分栏和手动全屏选择。
 * 竖屏全屏本来就是竖着的：转到竖屏不能把它当成「退出全屏」。
 * [openingFullscreen]：打开即全屏、窗口还没转到横屏；这时的竖屏只是起始状态，也不能退出全屏。
 */
fun fullscreenAfterVideoRotation(
    landscape: Boolean, smallestWidthDp: Int, autoRotate: Boolean, portraitFullscreen: Boolean = false,
    openingFullscreen: Boolean = false,
): Boolean? = when {
    !landscape -> if (portraitFullscreen || openingFullscreen) null else false
    autoRotate && smallestWidthDp in 1 until 600 -> true
    else -> null
}

/** 竖屏视频（宽小于高）：只有这类视频才提供竖屏全屏。读不到宽高时按横屏视频处理。 */
fun isPortraitVideo(width: Int, height: Int): Boolean = width > 0 && height > 0 && width < height

package com.aritxonly.bdfun.ui

import androidx.compose.runtime.mutableStateOf

/** 页面瞬时控制；真实播放、请求和互动状态仍由各应用层容器发布。 */
class VideoDetailUiStateHolder(startFullscreen: Boolean = false) {
    val fullscreen = mutableStateOf(startFullscreen)
    /** 打开即全屏时，窗口第一次转到横屏之前为 true。 */
    var openingFullscreen = startFullscreen
    /** 竖屏视频以竖屏方式全屏（阔折叠/平板竖握时不强制横过来）；退出全屏即复位。 */
    val portraitFullscreen = mutableStateOf(false)
    val playing = mutableStateOf(true)
    val metaReady = mutableStateOf(false)
    val coinSheet = mutableStateOf(false)
    val favSheet = mutableStateOf(false)
}

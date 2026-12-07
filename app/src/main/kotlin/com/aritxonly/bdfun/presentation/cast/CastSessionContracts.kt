package com.aritxonly.bdfun.presentation.cast

/** 投屏遥控的瞬时状态，内嵌在 CastSessionState 里避免主构造参数超过 12 个。 */
data class CastRemoteState(
    /** 电视端音量 0..100；手机端保持静音，遥控只改电视音量。 */
    val volume: Int = -1,
    /** 被动断线后的重连中状态：UI 保留"投屏中"并提示，别显示断开。 */
    val reconnecting: Boolean = false,
)

/** 与 Android 保活实现解耦，测试可以不依赖 Context。 */
interface CastKeepAlivePort {
    fun acquire()
    fun release()
}

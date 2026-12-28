package com.aritxonly.bdfun.core.domain

/** 单次缓冲持续这么久，就认为网络不好。 */
const val WEAK_NETWORK_STALL_MS = 4_000L

/** 最近已经连续卡过几次时，不必再等满 4 秒。 */
const val WEAK_NETWORK_REPEAT_STALL_MS = 1_000L

/** 恢复播放后提示再留一会儿，来得及点；随后自动消失。 */
const val WEAK_NETWORK_HINT_LINGER_MS = 6_000L

private const val RECENT_WINDOW_MS = 60_000L
private const val REPEAT_COUNT = 2

/**
 * 弱网判定：一次长缓冲，或一分钟内反复短缓冲。
 * 不到 1 秒的缓冲（拖进度、切清晰度常见）不计入次数。时间由调用方传入，按视频各建一份。
 */
class WeakNetworkDetector {
    private val recentStallEnds = ArrayDeque<Long>()
    private var stallStartedAtMs: Long? = null

    /** 缓冲开始；返回本次还要持续多久才提示。 */
    fun onStallStarted(nowMs: Long): Long {
        stallStartedAtMs = nowMs
        while (recentStallEnds.isNotEmpty() && nowMs - recentStallEnds.first() > RECENT_WINDOW_MS) {
            recentStallEnds.removeFirst()
        }
        return if (recentStallEnds.size >= REPEAT_COUNT) WEAK_NETWORK_REPEAT_STALL_MS else WEAK_NETWORK_STALL_MS
    }

    fun onStallEnded(nowMs: Long) {
        val startedAt = stallStartedAtMs ?: return
        stallStartedAtMs = null
        if (nowMs - startedAt >= WEAK_NETWORK_REPEAT_STALL_MS) recentStallEnds.addLast(nowMs)
    }
}

/** 已下载的视频走本地文件，卡顿与网络无关，不提示。 */
fun isNetworkMediaUrl(url: String?): Boolean =
    url != null && (url.startsWith("http://", ignoreCase = true) || url.startsWith("https://", ignoreCase = true))

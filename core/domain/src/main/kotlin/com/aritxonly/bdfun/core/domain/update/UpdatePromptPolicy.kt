package com.aritxonly.bdfun.core.domain.update

/**
 * 更新检查的触发策略。请求节流和提示去重是两件事：
 * - 请求节流只挡频繁切屏时的网络请求，窗口要短，否则当天发布的新版本当天看不到；
 * - 提示去重按版本号，同一版本只提示一次，升级后不再提示旧版本。
 */
object UpdatePromptPolicy {
    /** 回前台时最短请求间隔：挡住视频页返回等高频 onResume，又不至于漏掉当天的新版本。 */
    const val REQUEST_INTERVAL_MS = 15 * 60_000L

    fun shouldRequest(now: Long, lastCheckAt: Long): Boolean =
        now - lastCheckAt >= REQUEST_INTERVAL_MS

    /**
     * 是否弹窗提示：清单版本比当前新，且比已提示过的版本新。
     * [lastAnnouncedCode] 为 0 表示从未提示过。
     */
    fun shouldAnnounce(currentCode: Int, latestCode: Int, lastAnnouncedCode: Long): Boolean =
        latestCode > currentCode && latestCode.toLong() > lastAnnouncedCode
}

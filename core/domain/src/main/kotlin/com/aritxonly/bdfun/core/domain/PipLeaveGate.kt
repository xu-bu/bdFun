package com.aritxonly.bdfun.core.domain

/**
 * 离开 App 时是否允许尝试进入画中画，负责两件事：
 * 1. 屏蔽本页主动发起的 App 内跳转（相关推荐、UP 主空间、分享面板）；
 * 2. onUserLeaveHint 与 onPause 兜底可能同一次离开都触发，成功进入后去重，避免重复调用。
 */
class PipLeaveGate {
    private var launchingInApp = false
    private var handled = false

    fun markInAppLaunch() { launchingInApp = true }

    fun onResumed() {
        launchingInApp = false
        handled = false
    }

    /** @return 调用方本次是否真的进入了小窗；只有成功进入才记去重。 */
    fun onLeaving(inPip: Boolean, enter: () -> Boolean): Boolean {
        if (launchingInApp || handled || inPip) return false
        val entered = enter()
        if (entered) handled = true
        return entered
    }
}

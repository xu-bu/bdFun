package com.aritxonly.bdfun.core.application

/**
 * 统计 App 当前可见（已 start）的页面数。全部页面都不可见、且不是旋转重建时，
 * 报告一次「App 已整体隐藏」。画中画小窗里的视频页仍是 started，所以小窗在时不算隐藏。
 */
class AppVisibilityTracker {
    private var visible = 0

    fun started() { visible++ }

    /** @return true 表示这次 stop 之后 App 没有任何可见页面了（旋转重建期间的短暂 0 不算）。 */
    fun stopped(changingConfigurations: Boolean): Boolean {
        visible = (visible - 1).coerceAtLeast(0)
        return visible == 0 && !changingConfigurations
    }
}

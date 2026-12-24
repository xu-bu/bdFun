package com.aritxonly.bdfun.core.application

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppVisibilityTrackerTest {
    @Test fun reportsHiddenOnlyWhenLastPageStops() {
        val tracker = AppVisibilityTracker()
        tracker.started()               // 主界面
        tracker.started()               // 视频页盖在上面
        assertFalse(tracker.stopped(false)) // 主界面被盖住，视频页仍可见
        assertTrue(tracker.stopped(false))  // 视频页也不可见：回桌面
    }

    @Test fun rotationIsNotHidden() {
        val tracker = AppVisibilityTracker()
        tracker.started()
        assertFalse(tracker.stopped(changingConfigurations = true))
        tracker.started()               // 重建后的新页面
        assertTrue(tracker.stopped(false))
    }

    @Test fun pageSwitchKeepsAppVisible() {
        val tracker = AppVisibilityTracker()
        tracker.started()
        tracker.started()               // 新页面先 start，旧页面后 stop
        assertFalse(tracker.stopped(false))
    }

    @Test fun extraStopNeverGoesNegative() {
        val tracker = AppVisibilityTracker()
        assertTrue(tracker.stopped(false)) // 登记前就 start 的页面：计数不变负
        tracker.started()
        assertTrue(tracker.stopped(false))
    }
}

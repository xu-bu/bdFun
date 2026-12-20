package com.aritxonly.bdfun.core.domain

import org.junit.Assert.*
import org.junit.Test

class SeekGesturePolicyTest {
    @Test fun progressBarIsFasterThanWindowDrag() {
        assertTrue(SeekGesturePolicy.SEEK_LOOK_SPAN < SeekGesturePolicy.WINDOW_LOOK_SPAN)
    }

    @Test fun windowDragIsFineEnoughForFiveSecondAdjustment() {
        val duration = 600_000L // 10 分钟
        val fullWindow = SeekGesturePolicy.windowDragDelta(1f, duration)
        assertEquals(48_000L, fullWindow)
        // 五秒只需拖过约 10% 屏宽。
        val fiveSeconds = 5_000L
        val fraction = fiveSeconds.toFloat() / fullWindow
        assertTrue(fraction in 0.09f..0.11f)
    }

    @Test fun seekLookClampsAndDirectionFollowsDrag() {
        assertEquals(1f, SeekGesturePolicy.seekLook(0.1f, SeekGesturePolicy.SEEK_LOOK_SPAN))
        assertEquals(-1f, SeekGesturePolicy.seekLook(-0.1f, SeekGesturePolicy.SEEK_LOOK_SPAN))
        assertEquals(0f, SeekGesturePolicy.seekLook(0f, SeekGesturePolicy.SEEK_LOOK_SPAN))
    }
}

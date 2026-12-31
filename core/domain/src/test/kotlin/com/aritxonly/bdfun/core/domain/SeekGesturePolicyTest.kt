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
        assertEquals(108_000L, fullWindow)
        // 五秒约拖过 4.6% 屏宽，仍够秒级微调。
        val fiveSeconds = 5_000L
        val fraction = fiveSeconds.toFloat() / fullWindow
        assertTrue(fraction in 0.04f..0.06f)
    }

    @Test fun seekLookClampsAndDirectionFollowsDrag() {
        assertEquals(1f, SeekGesturePolicy.seekLook(0.1f, SeekGesturePolicy.SEEK_LOOK_SPAN))
        assertEquals(-1f, SeekGesturePolicy.seekLook(-0.1f, SeekGesturePolicy.SEEK_LOOK_SPAN))
        assertEquals(0f, SeekGesturePolicy.seekLook(0f, SeekGesturePolicy.SEEK_LOOK_SPAN))
    }

    @Test fun scrubMovesRelativeToStartNotToTouchPoint() {
        // 播放到 30%，按在 80% 处往右拖 10%：两倍速落在 50%，不是 90%。
        assertEquals(0.5f, SeekGesturePolicy.scrubRatio(0.3f, 0.1f), 1e-6f)
        assertEquals(0.2f, SeekGesturePolicy.scrubRatio(0.3f, -0.05f), 1e-6f)
        assertEquals(0f, SeekGesturePolicy.scrubRatio(0.05f, -0.2f), 1e-6f)
        assertEquals(1f, SeekGesturePolicy.scrubRatio(0.95f, 0.2f), 1e-6f)
    }

    @Test fun releaseSeeksOnlyAfterDragOrQuickTap() {
        // 拖过：跳到拖到的位置。
        assertEquals(0.4f, SeekGesturePolicy.releaseRatio(true, 900, 400, 0.8f, 0.4f)!!, 1e-6f)
        // 轻点：跳到点的位置。
        assertEquals(0.8f, SeekGesturePolicy.releaseRatio(false, 120, 400, 0.8f, 0.3f)!!, 1e-6f)
        // 按住不动再松手：不跳。
        assertNull(SeekGesturePolicy.releaseRatio(false, 900, 400, 0.8f, 0.3f))
    }
}

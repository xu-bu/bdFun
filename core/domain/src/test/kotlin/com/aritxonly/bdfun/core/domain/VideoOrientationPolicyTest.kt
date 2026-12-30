package com.aritxonly.bdfun.core.domain

import org.junit.Assert.*
import org.junit.Test

class VideoOrientationPolicyTest {
    @Test fun compactPhoneLandscapeEntersFullscreen() {
        assertEquals(true, fullscreenAfterVideoRotation(true, 393, true))
        assertEquals(true, fullscreenAfterVideoRotation(true, 599, true))
    }
    @Test fun expandedFoldableKeepsLandscapePageAndManualFullscreen() {
        assertNull(fullscreenAfterVideoRotation(true, 600, true))
        assertNull(fullscreenAfterVideoRotation(true, 840, true))
    }
    @Test fun disabledRotationAndUnknownSizeDoNotForceFullscreen() {
        assertNull(fullscreenAfterVideoRotation(true, 393, false))
        assertNull(fullscreenAfterVideoRotation(true, 0, true))
    }
    @Test fun portraitLeavesFullscreenOnEitherDevice() {
        assertEquals(false, fullscreenAfterVideoRotation(false, 393, true))
        assertEquals(false, fullscreenAfterVideoRotation(false, 840, false))
    }
    @Test fun portraitFullscreenIsNotExitedByBeingUpright() {
        // 竖屏全屏会把窗口钉到竖屏；从横握进入时窗口转成竖屏，不能被当成「转回竖屏 → 退出全屏」。
        assertNull(fullscreenAfterVideoRotation(false, 393, true, portraitFullscreen = true))
        assertNull(fullscreenAfterVideoRotation(false, 840, false, portraitFullscreen = true))
    }
    @Test fun openingStraightIntoFullscreenSurvivesTheInitialPortraitWindow() {
        // 缓存页打开时窗口还是竖屏，等它转到横屏前不能退出全屏；转过去之后竖回来照常退出。
        assertNull(fullscreenAfterVideoRotation(false, 393, true, openingFullscreen = true))
        assertEquals(true, fullscreenAfterVideoRotation(true, 393, true))
        assertEquals(false, fullscreenAfterVideoRotation(false, 393, true))
    }
    @Test fun portraitVideoMeansNarrowerThanTall() {
        assertTrue(isPortraitVideo(1080, 1920))
        assertFalse(isPortraitVideo(1920, 1080))
        assertFalse(isPortraitVideo(1080, 1080))
        assertFalse(isPortraitVideo(0, 1920))
    }
}

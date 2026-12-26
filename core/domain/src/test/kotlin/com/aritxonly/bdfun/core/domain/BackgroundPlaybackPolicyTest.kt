package com.aritxonly.bdfun.core.domain

import org.junit.Assert.*
import org.junit.Test

class BackgroundPlaybackPolicyTest {
    @Test fun invisiblePageDoesNotTriggerExitPreference() {
        // Home、锁屏、画中画被遮住均只改变可见性，页面没有 finish。
        assertFalse(shouldPauseForVideoPageExit(true, false, false))
        assertTrue(shouldPauseForVideoPageExit(true, true, false))
        assertFalse(shouldPauseForVideoPageExit(false, true, false))
        assertFalse(shouldPauseForVideoPageExit(true, true, true))
    }

    @Test fun playingOrBufferingWithPlaybackIntentNeedsService() {
        assertTrue(shouldKeepPlaybackAlive(true, true, true))
    }

    @Test fun userPauseDisabledBackgroundAndMissingSessionDoNotStartService() {
        assertFalse(shouldKeepPlaybackAlive(true, true, false))
        assertFalse(shouldKeepPlaybackAlive(false, true, true))
        assertFalse(shouldKeepPlaybackAlive(true, false, true))
    }

    @Test fun pausedVideoDoesNotEnterPipOnExit() {
        // 设置允许画中画，但用户主动暂停后退出不应进小窗。
        assertFalse(shouldEnterPipOnExit(true, false))
        assertTrue(shouldEnterPipOnExit(true, true))
        assertFalse(shouldEnterPipOnExit(false, true))
    }

    @Test fun hiddenPageLoadsAudioOnlyWhenPlaybackContinues() {
        assertTrue(shouldUseAudioOnlyWhileHidden(backgroundPlay = true, manualAudioOnly = false))
        // 后台不播放：页面隐藏时本来就暂停，不用改视频轨。
        assertFalse(shouldUseAudioOnlyWhileHidden(backgroundPlay = false, manualAudioOnly = false))
        // 已手动听视频：视频轨已关，回前台也不能替用户打开画面。
        assertFalse(shouldUseAudioOnlyWhileHidden(backgroundPlay = true, manualAudioOnly = true))
    }

    @Test fun hiddenAppPausesUnlessScreenIsLocked() {
        assertTrue(shouldPauseWhenAppHidden(screenInteractive = true, keyguardLocked = false))
        // 锁屏听视频：熄屏或停在锁屏界面都继续。
        assertFalse(shouldPauseWhenAppHidden(screenInteractive = false, keyguardLocked = true))
        assertFalse(shouldPauseWhenAppHidden(screenInteractive = true, keyguardLocked = true))
        assertFalse(shouldPauseWhenAppHidden(screenInteractive = false, keyguardLocked = false))
    }

    @Test fun stashedPipUsesAudioOnlyEvenWithoutBackgroundPlay() {
        // 小窗贴边收起：页面没 stop，后台播放设置关着也照样省流量。
        assertTrue(shouldUseAudioOnlyWhileHidden(backgroundPlay = false, manualAudioOnly = false,
            pageStopped = false, pipStashed = true))
        // 小窗拉出来（未收起、页面可见）恢复画面。
        assertFalse(shouldUseAudioOnlyWhileHidden(backgroundPlay = true, manualAudioOnly = false,
            pageStopped = false, pipStashed = false))
        // 手动「听视频」时不接管。
        assertFalse(shouldUseAudioOnlyWhileHidden(backgroundPlay = true, manualAudioOnly = true,
            pageStopped = false, pipStashed = true))
    }

    @Test fun bufferingOrEndedVideoDoesNotEnterPipOnExit() {
        // 缓冲和播完时 playWhenReady 仍为 true，但小窗没有可续播的画面。
        assertFalse(shouldEnterPipOnExit(true, true, buffering = true))
        assertFalse(shouldEnterPipOnExit(true, true, ended = true))
        assertFalse(shouldEnterPipOnExit(true, false, stillLoading = true,
            autoPlay = true, buffering = true))
        assertTrue(shouldEnterPipOnExit(true, true))
    }

    @Test fun loadingVideoEntersPipWhenItWillAutoPlay() {
        // 详情/播放地址还在加载时播放器空闲、playWhenReady 为默认 false，不能当成用户暂停。
        assertTrue(shouldEnterPipOnExit(true, false, stillLoading = true, autoPlay = true))
        assertFalse(shouldEnterPipOnExit(true, false, stillLoading = true, autoPlay = false))
        assertFalse(shouldEnterPipOnExit(true, false, stillLoading = false, autoPlay = true))
        assertFalse(shouldEnterPipOnExit(false, false, stillLoading = true, autoPlay = true))
    }

    @Test fun leavingAppAllowsPipOnlyWhenScreenIsUsable() {
        assertTrue(shouldEnterPipWhenLeavingApp(screenInteractive = true, keyguardLocked = false))
        assertFalse(shouldEnterPipWhenLeavingApp(screenInteractive = false, keyguardLocked = true))
        assertFalse(shouldEnterPipWhenLeavingApp(screenInteractive = true, keyguardLocked = true))
        assertFalse(shouldEnterPipWhenLeavingApp(screenInteractive = false, keyguardLocked = false))
    }
}

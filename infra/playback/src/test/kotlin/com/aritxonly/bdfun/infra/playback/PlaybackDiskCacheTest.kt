package com.aritxonly.bdfun.infra.playback

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackDiskCacheTest {
    @Test fun cachesOnlyNetworkSources() {
        assertTrue(isCacheableUrl("https://example.com/video.m4s"))
        assertTrue(isCacheableUrl("HTTP://example.com/audio.m4s"))
        assertFalse(isCacheableUrl("file:///storage/emulated/0/cached/video.mp4"))
        assertFalse(isCacheableUrl("content://media/external/video/media/1"))
        assertFalse(isCacheableUrl(""))
    }
}

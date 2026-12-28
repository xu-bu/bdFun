package com.aritxonly.bdfun.infra.playback

import org.junit.Assert.*
import org.junit.Test

class PlaybackDiskCacheTest {
    @Test fun cachesOnlyNetworkSources() {
        assertTrue(isCacheableUrl("https://example.com/video.m4s"))
        assertTrue(isCacheableUrl("HTTP://example.com/audio.m4s"))
        assertFalse(isCacheableUrl("file:///storage/emulated/0/cached/video.mp4"))
        assertFalse(isCacheableUrl("content://media/external/video/media/1"))
        assertFalse(isCacheableUrl(""))
    }

    @Test fun biliStreamKeyIgnoresSignatureAndCdnHost() {
        // 今天和明天拿到的地址：签名、过期时间、CDN 节点都不同，但同一个分轨文件。
        val today = "https://upos-sz-mirrorcos.bilivideo.com/upgcxcode/12/34/5678/5678-1-30080.m4s?deadline=1&upsig=a"
        val tomorrow = "https://cn-gdfs-ct-01-12.bilivideo.com/upgcxcode/12/34/5678/5678-1-30080.m4s?deadline=2&upsig=b&os=bcache"
        assertEquals(playbackCacheKey(today), playbackCacheKey(tomorrow))
        // 不同清晰度/音轨是不同文件。
        assertNotEquals(playbackCacheKey(today), playbackCacheKey(today.replace("30080", "30280")))
        // 不认识的地址形状仍按完整地址，宁可不命中也不串内容。
        val unknown = "https://xy1x2x3x4xy.mcdn.bilivideo.cn:4483/v1/resource?file=abc&deadline=1"
        assertEquals(unknown, playbackCacheKey(unknown))
    }

    @Test fun prefetchAudioFirstAndSkipsVideoWhenListening() {
        assertEquals(listOf("https://a/audio.m4s", "https://a/video.m4s"),
            prefetchUrls("https://a/video.m4s", "https://a/audio.m4s", videoDisabled = false))
        assertEquals(listOf("https://a/audio.m4s"), prefetchUrls("https://a/video.m4s", "https://a/audio.m4s", videoDisabled = true))
        // 本地已下载的视频不预下载。
        assertTrue(prefetchUrls("file:///x/video.m4s", null, videoDisabled = false).isEmpty())
    }

    @Test fun cacheHitNeedsAtLeastOneMegabyte() {
        val mib = 1024L * 1024
        assertNull(cacheHitPercent(512 * 1024, 100 * mib))
        assertEquals(30, cacheHitPercent(30 * mib, 100 * mib))
        assertEquals(100, cacheHitPercent(100 * mib, 100 * mib))
        assertEquals(-1, cacheHitPercent(5 * mib, -1))
    }
}

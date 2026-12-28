package com.aritxonly.bdfun.core.domain

import com.aritxonly.bdfun.core.model.video.PlayInfo
import com.aritxonly.bdfun.core.model.video.Quality
import org.junit.Assert.*
import org.junit.Test

class PlaybackCacheKeysTest {
    private val q1080 = Quality(80, "1080P", 1920, 1080, "30", "avc1.640032", "https://cdn/v.m4s?sig=1", "https://raw/v.m4s?sig=2")
    private val info = PlayInfo(listOf(q1080), "https://cdn/a.m4s", "https://cdn/durl.mp4", 1000, listOf(80), audioId = 30280)

    @Test fun keyIdentifiesTheFileNotTheAddress() {
        val keys = playbackCacheKeys(5678, q1080, info, usingOriginal = false, usingFallback = false)
        assertEquals("bili:5678:video:80:avc1.640032", keys.video)
        assertEquals("bili:5678:audio:30280", keys.audio)
        // 换成原始地址（不同节点/签名）是同一个文件：键不变。
        assertEquals(keys, playbackCacheKeys(5678, q1080, info, usingOriginal = true, usingFallback = false))
    }

    @Test fun differentPartQualityOrCodecAreDifferentFiles() {
        val base = playbackCacheKeys(5678, q1080, info, false, false).video
        assertNotEquals(base, playbackCacheKeys(5679, q1080, info, false, false).video)
        assertNotEquals(base, playbackCacheKeys(5678, q1080.copy(id = 64), info, false, false).video)
        assertNotEquals(base, playbackCacheKeys(5678, q1080.copy(codec = "hev1.1.6.L120"), info, false, false).video)
    }

    @Test fun progressiveFallbackAndUnknownAudioGetNoExplicitKey() {
        assertEquals(PlaybackCacheKeys(null, null), playbackCacheKeys(5678, q1080, info, false, usingFallback = true))
        assertNull(playbackCacheKeys(5678, q1080, info.copy(audioId = 0), false, false).audio)
        assertEquals(PlaybackCacheKeys(null, null), playbackCacheKeys(0, q1080, info, false, false))
        // 原始视频地址为空、改走原始 durl：不是分轨文件，不给显式键。
        assertNull(playbackCacheKeys(5678, q1080.copy(rawVideoUrl = ""), info.copy(rawFallbackUrl = "https://raw/durl.mp4"),
            usingOriginal = true, usingFallback = false).video)
    }
}

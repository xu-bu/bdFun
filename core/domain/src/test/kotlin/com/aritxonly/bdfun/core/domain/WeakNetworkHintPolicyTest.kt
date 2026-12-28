package com.aritxonly.bdfun.core.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WeakNetworkHintPolicyTest {
    private fun WeakNetworkDetector.stall(startMs: Long, durationMs: Long): Long =
        onStallStarted(startMs).also { onStallEnded(startMs + durationMs) }

    @Test fun firstStallWaitsForTheFullThreshold() {
        assertEquals(WEAK_NETWORK_STALL_MS, WeakNetworkDetector().onStallStarted(0))
    }

    @Test fun thirdStallWithinAMinuteHintsSooner() {
        val detector = WeakNetworkDetector()
        assertEquals(WEAK_NETWORK_STALL_MS, detector.stall(0, 2_000))
        assertEquals(WEAK_NETWORK_STALL_MS, detector.stall(10_000, 2_000))
        assertEquals(WEAK_NETWORK_REPEAT_STALL_MS, detector.onStallStarted(20_000))
    }

    @Test fun briefStallsFromSeekingAreNotCounted() {
        val detector = WeakNetworkDetector()
        repeat(5) { detector.stall(it * 2_000L, 999) }
        assertEquals(WEAK_NETWORK_STALL_MS, detector.onStallStarted(12_000))
    }

    @Test fun stallsOlderThanAMinuteAreForgotten() {
        val detector = WeakNetworkDetector()
        detector.stall(0, 2_000)
        detector.stall(5_000, 2_000)
        assertEquals(WEAK_NETWORK_STALL_MS, detector.onStallStarted(67_001))
    }

    @Test fun endWithoutStartIsIgnored() {
        val detector = WeakNetworkDetector()
        repeat(3) { detector.onStallEnded(5_000) }
        assertEquals(WEAK_NETWORK_STALL_MS, detector.onStallStarted(6_000))
    }

    @Test fun onlyRemoteMediaCountsAsNetwork() {
        assertTrue(isNetworkMediaUrl("https://upos.example/video.m4s"))
        assertTrue(isNetworkMediaUrl("HTTP://upos.example/video.m4s"))
        assertFalse(isNetworkMediaUrl("file:///data/user/0/app/files/video.m4s"))
        assertFalse(isNetworkMediaUrl(""))
        assertFalse(isNetworkMediaUrl(null))
    }
}

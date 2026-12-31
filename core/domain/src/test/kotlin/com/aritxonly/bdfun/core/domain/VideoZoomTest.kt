package com.aritxonly.bdfun.core.domain

import org.junit.Assert.*
import org.junit.Test

class VideoZoomTest {
    @Test fun savedZoomSurvivesARoundTrip() {
        val zoom = VideoZoom(1.33f, -0.05f, 0.1f)
        assertEquals(zoom, decodeVideoZoom(encodeVideoZoom(zoom, 1_000L)))
    }

    @Test fun missingOrBrokenRecordsMeanNoZoom() {
        listOf(null, "", "abc", "1.3", "1.3,0", "NaN,0,0,1", "1.3,x,0,1").forEach {
            assertEquals("$it", VideoZoom(), decodeVideoZoom(it))
        }
    }

    @Test fun outOfRangeValuesCannotPushThePictureOffScreen() {
        assertEquals(VideoZoom(3f, 1f, -1f), decodeVideoZoom("99,8,-8,1"))
    }

    @Test fun nearlyUnscaledCountsAsNotZoomed() {
        assertTrue(VideoZoom(1.005f, 0.2f, 0f).isDefault)
        assertFalse(VideoZoom(1.05f).isDefault)
        assertFalse(VideoZoom(0.9f).isDefault)
    }

    @Test fun oldestZoomRecordsAreEvictedByTheirOwnTimestamp() {
        val entries = (1..501).associate { "BV$it" to encodeVideoZoom(VideoZoom(1.3f), it.toLong()) }
        val evicted = playbackProgressEvictions(entries, timestampIndex = 3)
        assertEquals(101, evicted.size)
        assertTrue("BV1" in evicted)
        assertFalse("BV501" in evicted)
    }
}

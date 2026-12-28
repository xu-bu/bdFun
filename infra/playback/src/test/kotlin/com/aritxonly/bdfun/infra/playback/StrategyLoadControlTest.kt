package com.aritxonly.bdfun.infra.playback

import com.aritxonly.bdfun.core.domain.buffering.BufferHistoryStore
import com.aritxonly.bdfun.core.domain.buffering.BufferSession
import com.aritxonly.bdfun.core.domain.buffering.WatchHistory
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], manifest = Config.NONE)
class StrategyLoadControlTest {
    private fun session(enabled: Boolean): BufferSession {
        val store = object : BufferHistoryStore {
            override fun read(account: String) = WatchHistory()
            override fun observe(account: String, watchedMs: Long, abandoned: Boolean) = Unit
        }
        return BufferSession(store).also { it.configure("test", enabled) }
    }

    @Test fun highDemandIsBoundedByHeapAndPressure() {
        val mib = 1024 * 1024
        assertEquals(64 * mib, playbackByteLimit(768, false, 4_000_000))
        assertEquals(192 * mib, playbackByteLimit(768, false, 24_000_000))
        assertEquals(96 * mib, playbackByteLimit(384, false, 24_000_000))
        assertEquals(48 * mib, playbackByteLimit(768, true, 24_000_000))
    }

    @Test fun fixedModeConstructsRealMedia3LoadControl() {
        assertNotNull(StrategyLoadControl(session(false)).allocator)
    }

    @Test fun adaptiveModeConstructsRealMedia3LoadControl() {
        assertNotNull(StrategyLoadControl(session(true)).allocator)
    }
}

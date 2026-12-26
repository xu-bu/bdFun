package com.aritxonly.bdfun.core.domain

import org.junit.Assert.*
import org.junit.Test

class PipLeaveGateTest {
    @Test fun allowsFirstLeaveAndDeduplicatesHintAndPauseFallback() {
        val gate = PipLeaveGate()
        var enterCalls = 0
        assertTrue(gate.onLeaving(inPip = false) { enterCalls++; true })
        // onUserLeaveHint 与 onPause 兜底在同一次离开里都可能触发。
        assertFalse(gate.onLeaving(inPip = false) { enterCalls++; true })
        assertEquals(1, enterCalls)
        gate.onResumed()
        assertTrue(gate.onLeaving(inPip = false) { enterCalls++; true })
        assertEquals(2, enterCalls)
    }

    @Test fun failedEnterIsNotRecordedSoFallbackCanRetry() {
        val gate = PipLeaveGate()
        var enterCalls = 0
        assertFalse(gate.onLeaving(inPip = false) { enterCalls++; false })
        assertTrue(gate.onLeaving(inPip = false) { enterCalls++; true })
        assertEquals(2, enterCalls)
    }

    @Test fun inAppLaunchAndAlreadyInPipBlockEntering() {
        val gate = PipLeaveGate()
        var enterCalls = 0
        gate.markInAppLaunch()
        assertFalse(gate.onLeaving(inPip = false) { enterCalls++; true })
        gate.onResumed()
        assertFalse(gate.onLeaving(inPip = true) { enterCalls++; true })
        assertEquals(0, enterCalls)
    }
}

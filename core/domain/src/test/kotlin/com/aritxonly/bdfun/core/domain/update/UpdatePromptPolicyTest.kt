package com.aritxonly.bdfun.core.domain.update

import org.junit.Assert.*
import org.junit.Test

class UpdatePromptPolicyTest {
    @Test fun `short interval blocks repeated request`() {
        assertFalse(UpdatePromptPolicy.shouldRequest(10_000L, 9_000L))
        assertFalse(UpdatePromptPolicy.shouldRequest(
            UpdatePromptPolicy.REQUEST_INTERVAL_MS - 1, 0))
    }

    @Test fun `interval elapsed allows request`() {
        assertTrue(UpdatePromptPolicy.shouldRequest(UpdatePromptPolicy.REQUEST_INTERVAL_MS, 0))
        assertTrue(UpdatePromptPolicy.shouldRequest(1_000_000L, 0))
        assertTrue(UpdatePromptPolicy.shouldRequest(1_000_000L, 50_000L))
    }

    @Test fun `newer version announces once`() {
        assertTrue(UpdatePromptPolicy.shouldAnnounce(730, 731, 0))
        assertTrue(UpdatePromptPolicy.shouldAnnounce(730, 731, 730))
    }

    @Test fun `already announced version stays silent`() {
        assertFalse(UpdatePromptPolicy.shouldAnnounce(730, 731, 731))
        assertFalse(UpdatePromptPolicy.shouldAnnounce(730, 731, 732))
    }

    @Test fun `same or older version stays silent`() {
        assertFalse(UpdatePromptPolicy.shouldAnnounce(731, 731, 0))
        assertFalse(UpdatePromptPolicy.shouldAnnounce(731, 730, 0))
    }

    @Test fun `each newer version announces again`() {
        assertTrue(UpdatePromptPolicy.shouldAnnounce(730, 732, 731))
    }
}

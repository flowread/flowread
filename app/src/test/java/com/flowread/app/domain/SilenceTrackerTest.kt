package com.flowread.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SilenceTrackerTest {

    @Test
    fun `stops after five seconds without any voice`() {
        val tracker = SilenceTracker()
        tracker.reset(now = 1_000)

        assertFalse(tracker.shouldStop(now = 5_999))
        assertTrue(tracker.shouldStop(now = 6_000))
        assertTrue(tracker.shouldStop(now = 9_000))
    }

    @Test
    fun `voice resets the silence deadline`() {
        val tracker = SilenceTracker()
        tracker.reset(now = 0)

        tracker.onVoice(now = 4_000)
        assertFalse(tracker.shouldStop(now = 8_999))
        assertTrue(tracker.shouldStop(now = 9_000))
    }

    @Test
    fun `continuous voice never stops the recording`() {
        val tracker = SilenceTracker()
        tracker.reset(now = 0)

        var now = 0L
        repeat(30) {
            now += 2_000
            tracker.onVoice(now)
            assertFalse(tracker.shouldStop(now))
        }
    }

    @Test
    fun `reset starts a fresh listening window`() {
        val tracker = SilenceTracker()
        tracker.reset(now = 0)
        tracker.onVoice(now = 4_000)

        tracker.reset(now = 20_000)
        assertFalse(tracker.shouldStop(now = 24_999))
        assertTrue(tracker.shouldStop(now = 25_000))
    }

    @Test
    fun `silence is clamped and late timestamps do not rewind the marker`() {
        val tracker = SilenceTracker()
        tracker.reset(now = 10_000)
        tracker.onVoice(now = 9_000)

        assertEquals(10_000, tracker.lastVoiceAt)
        assertEquals(0, tracker.silenceFor(now = 9_000))
    }
}

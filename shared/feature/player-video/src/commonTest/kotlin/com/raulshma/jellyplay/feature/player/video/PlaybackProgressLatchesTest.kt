package com.raulshma.jellyplay.feature.player.video

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Field-by-field pin of the two asymmetric resets on [PlaybackProgressLatches].
 *
 * The field sets mirror the reporter code they were extracted from — do not
 * "symmetrize" them without updating this test AND the reporter-level pins in
 * `PlaybackProgressReporterTest` (cancel→teardown reads):
 * - [PlaybackProgressLatches.resetForLoad] clears every latch.
 * - [PlaybackProgressLatches.cancelJobs] preserves `errorLatch` and
 *   `stalledStopReportedSessionId` (read by the session teardown after cancel).
 * - `stalledLastAdvancedAtMs` is cleared by NEITHER (safe via the -1 sentinel
 *   on `stalledLastPositionMs` forcing a re-stamp on the next in-window tick).
 */
class PlaybackProgressLatchesTest {

    /** A holder with every field driven off its initial value. */
    private fun armedLatches() = PlaybackProgressLatches().apply {
        endedNoNextTriggered = true
        watchedThresholdTriggered = true
        errorLatch = true
        stalledFinishTriggered = true
        stalledLastPositionMs = 99_000L
        stalledLastAdvancedAtMs = 123_456L
        stalledStopReportedSessionId = "session-1"
    }

    @Test
    fun resetForLoad_clearsEveryLatchExceptAdvancedAt() {
        val latches = armedLatches()

        latches.resetForLoad()

        assertFalse(latches.endedNoNextTriggered)
        assertFalse(latches.watchedThresholdTriggered)
        assertFalse(latches.errorLatch)
        assertFalse(latches.isErrorLatched())
        assertFalse(latches.stalledFinishTriggered)
        assertEquals(-1L, latches.stalledLastPositionMs)
        assertNull(latches.stalledStopReportedSessionId)
        assertFalse(latches.hasReportedStopFor("session-1"))
        // Deliberately untouched: the -1 sentinel above forces a re-stamp on
        // the next in-window tick before any stalled duration is computed.
        assertEquals(123_456L, latches.stalledLastAdvancedAtMs)
    }

    @Test
    fun cancelJobs_clearsProgressionLatchesButPreservesTeardownReads() {
        val latches = armedLatches()

        latches.cancelJobs()

        assertFalse(latches.endedNoNextTriggered)
        assertFalse(latches.watchedThresholdTriggered)
        assertFalse(latches.stalledFinishTriggered)
        assertEquals(-1L, latches.stalledLastPositionMs)
        // Deliberately preserved: read by the session AFTER cancelJobs for the
        // teardown stop's `failed` flag and its stop dedup.
        assertTrue(latches.errorLatch)
        assertTrue(latches.isErrorLatched())
        assertEquals("session-1", latches.stalledStopReportedSessionId)
        assertTrue(latches.hasReportedStopFor("session-1"))
        // Deliberately untouched, as in resetForLoad.
        assertEquals(123_456L, latches.stalledLastAdvancedAtMs)
    }

    @Test
    fun initialState_isUnlatchedWithSentinelBaseline() {
        val latches = PlaybackProgressLatches()

        assertFalse(latches.endedNoNextTriggered)
        assertFalse(latches.watchedThresholdTriggered)
        assertFalse(latches.errorLatch)
        assertFalse(latches.stalledFinishTriggered)
        assertEquals(-1L, latches.stalledLastPositionMs)
        assertEquals(0L, latches.stalledLastAdvancedAtMs)
        assertNull(latches.stalledStopReportedSessionId)
    }

    @Test
    fun markErrorLatched_setsErrorLatch() {
        val latches = PlaybackProgressLatches()

        latches.markErrorLatched()

        assertTrue(latches.errorLatch)
        assertTrue(latches.isErrorLatched())
    }

    @Test
    fun hasReportedStopFor_matchesOnlyTheRecordedSession() {
        val latches = PlaybackProgressLatches()

        assertFalse(latches.hasReportedStopFor("session-1"))

        latches.stalledStopReportedSessionId = "session-1"

        assertTrue(latches.hasReportedStopFor("session-1"))
        assertFalse(latches.hasReportedStopFor("session-2"))
    }
}

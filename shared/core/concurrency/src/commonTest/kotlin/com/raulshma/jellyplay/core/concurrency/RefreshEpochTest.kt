package com.raulshma.jellyplay.core.concurrency

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Pins the [RefreshEpoch] contract UpcomingCalendarViewModel and
 * ArrQueueViewModel ride: a token reads current until the next [bump],
 * [capture] never mints (two captures in one window share a token), and a
 * stale token stays stale across later bumps.
 */
class RefreshEpochTest {

    @Test
    fun capture_starts_at_zero_and_reads_current() {
        val epoch = RefreshEpoch()

        val token = epoch.capture()

        assertEquals(0, token)
        assertTrue(epoch.isCurrent(token))
    }

    @Test
    fun bump_mints_a_new_current_and_supersedes_the_old_token() {
        val epoch = RefreshEpoch()
        val first = epoch.capture()

        val second = epoch.bump()

        assertEquals(first + 1, second)
        assertFalse(epoch.isCurrent(first), "a superseded refresh must not land")
        assertTrue(epoch.isCurrent(second))
    }

    @Test
    fun capture_never_mints_so_captures_in_one_window_share_a_token() {
        val epoch = RefreshEpoch()
        epoch.bump()

        assertEquals(epoch.capture(), epoch.capture())
        assertTrue(epoch.isCurrent(epoch.capture()))
    }

    @Test
    fun a_stale_token_stays_stale_across_later_bumps() {
        val epoch = RefreshEpoch()
        val stale = epoch.bump()
        epoch.bump()
        val newest = epoch.bump()

        assertFalse(epoch.isCurrent(stale))
        assertTrue(epoch.isCurrent(newest))
    }

    @Test
    fun instances_are_independent() {
        val first = RefreshEpoch()
        val second = RefreshEpoch()

        first.bump()

        assertEquals(1, first.capture())
        assertEquals(0, second.capture())
        assertFalse(first.isCurrent(0))
        assertTrue(second.isCurrent(0))
    }
}

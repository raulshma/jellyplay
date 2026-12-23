package com.raulshma.jellyplay.feature.book

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ReaderStatsActivityPolicyTest {

    @Test
    fun `baseline on last page or mid chapter never credits turn or completion`() {
        assertEquals(PageStatsStep(0, false), pageStatsStep(null, 9, 10, isComic = true))
        assertEquals(PageStatsStep(0, false), pageStatsStep(null, 3, 10, isComic = true))
    }

    @Test
    fun `forward turn credits one page and reaching last page completes comic`() {
        assertEquals(PageStatsStep(1, false), pageStatsStep(3, 4, 10, isComic = true))
        assertEquals(PageStatsStep(1, true), pageStatsStep(8, 9, 10, isComic = true))
        // Slider jump forward several pages still credits one transition.
        assertEquals(PageStatsStep(1, false), pageStatsStep(1, 5, 10, isComic = true))
    }

    @Test
    fun `backward turn credits zero pages and non-comic last page does not complete here`() {
        assertEquals(PageStatsStep(0, false), pageStatsStep(5, 4, 10, isComic = true))
        assertEquals(PageStatsStep(1, false), pageStatsStep(8, 9, 10, isComic = false))
    }

    @Test
    fun `webtoon activity throttle reports first event then every interval boundary`() {
        val throttle = 10_000L
        assertTrue(webtoonActivityThrottleAllows(lastReportMs = -1L, nowMs = 1_000L, throttleMs = throttle))
        assertFalse(webtoonActivityThrottleAllows(lastReportMs = 1_000L, nowMs = 5_000L, throttleMs = throttle))
        assertFalse(webtoonActivityThrottleAllows(lastReportMs = 1_000L, nowMs = 10_999L, throttleMs = throttle))
        assertTrue(webtoonActivityThrottleAllows(lastReportMs = 1_000L, nowMs = 11_000L, throttleMs = throttle))
    }
}

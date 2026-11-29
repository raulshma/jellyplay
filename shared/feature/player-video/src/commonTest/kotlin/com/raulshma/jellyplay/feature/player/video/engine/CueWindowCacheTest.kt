package com.raulshma.jellyplay.feature.player.video.engine

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CueWindowCacheTest {

    private val trackEn = CueTrackKey(
        id = "side.srt",
        mimeType = "application/x-subrip",
        language = "en",
        label = "English",
    )

    private val trackFr = CueTrackKey(
        id = "3",
        mimeType = "application/x-subrip",
        language = "fr",
        label = "French",
    )

    @Test
    fun activeAt_returnsPayloadInsideWindow_andRespectsHalfOpenBounds() {
        val cache = CueWindowCache<String>()
        cache.record(trackEn, startTimeUs = 10_000_000L, durationUs = 4_000_000L, payload = "line-1")

        assertNull(cache.activeAt(trackEn, 9_999_999L))
        assertEquals(
            ActiveCueWindowMatch(listOf("line-1"), earliestEndTimeUs = 14_000_000L),
            cache.activeAt(trackEn, 10_000_000L),
        )
        assertEquals(
            ActiveCueWindowMatch(listOf("line-1"), earliestEndTimeUs = 14_000_000L),
            cache.activeAt(trackEn, 12_500_000L),
        )
        assertNull(cache.activeAt(trackEn, 14_000_000L))
    }

    @Test
    fun activeAt_mergesSimultaneousWindows_andReportsEarliestExpiry() {
        val cache = CueWindowCache<String>()
        cache.record(trackEn, startTimeUs = 10_000_000L, durationUs = 6_000_000L, payload = "CAROL")
        cache.record(trackEn, startTimeUs = 12_000_000L, durationUs = 3_000_000L, payload = "DAVID")
        cache.record(trackEn, startTimeUs = 14_000_000L, durationUs = 4_000_000L, payload = "ELENA")

        val at145 = cache.activeAt(trackEn, 14_500_000L)
        assertEquals(
            ActiveCueWindowMatch(
                payloads = listOf("CAROL", "DAVID", "ELENA"),
                earliestEndTimeUs = 15_000_000L,
            ),
            at145,
        )

        val at150 = cache.activeAt(trackEn, 15_000_000L)
        assertEquals(
            ActiveCueWindowMatch(
                payloads = listOf("CAROL", "ELENA"),
                earliestEndTimeUs = 16_000_000L,
            ),
            at150,
        )
    }

    @Test
    fun activeAt_matchesMergedMedia3TrackIdPrefixes_andNeverLeaksAcrossLanguages() {
        val cache = CueWindowCache<String>()
        cache.record(trackEn, startTimeUs = 5_000_000L, durationUs = 2_000_000L, payload = "English line")
        cache.record(trackFr, startTimeUs = 5_000_000L, durationUs = 2_000_000L, payload = "Ligne francaise")

        val mergedEnQuery = CueTrackKey(
            id = "1:side.srt",
            mimeType = "application/x-subrip",
            language = "en",
            label = "English",
        )
        assertEquals(listOf("English line"), cache.activeAt(mergedEnQuery, 6_000_000L)?.payloads)

        val mergedFrQuery = CueTrackKey(
            id = "0:3",
            mimeType = "application/x-subrip",
            language = "fr",
            label = "French",
        )
        assertEquals(listOf("Ligne francaise"), cache.activeAt(mergedFrQuery, 6_000_000L)?.payloads)

        val esQuery = CueTrackKey(
            id = "99",
            mimeType = "application/x-subrip",
            language = "es",
            label = "Spanish",
        )
        assertNull(cache.activeAt(esQuery, 6_000_000L))
    }

    @Test
    fun record_deduplicatesIdenticalWindows_andIgnoresUnsetOrNonPositiveDurations() {
        val cache = CueWindowCache<String>()
        cache.record(trackEn, CueWindowCache.CUE_TIME_UNSET, 2_000_000L, "unset-start")
        cache.record(trackEn, 1_000_000L, CueWindowCache.CUE_TIME_UNSET, "unset-duration")
        cache.record(trackEn, 1_000_000L, 0L, "zero-duration")
        cache.record(trackEn, 1_000_000L, 2_000_000L, "real-line")
        cache.record(trackEn, 1_000_000L, 2_000_000L, "real-line")

        assertEquals(listOf("real-line"), cache.activeAt(trackEn, 2_000_000L)?.payloads)

        cache.clear()
        assertNull(cache.activeAt(trackEn, 2_000_000L))
    }

    @Test
    fun record_supportsNegativeOffsetAdjustedStartTimes() {
        val cache = CueWindowCache<String>()
        cache.record(trackEn, startTimeUs = -200_000L, durationUs = 1_000_000L, payload = "early")

        assertEquals(
            ActiveCueWindowMatch(listOf("early"), earliestEndTimeUs = 800_000L),
            cache.activeAt(trackEn, 100_000L),
        )
    }

    @Test
    fun activeAt_reportsNextStartTimeAndNextReevaluationTimeUs() {
        val cache = CueWindowCache<String>()
        cache.record(trackEn, startTimeUs = 5_000_000L, durationUs = 135_000_000L, payload = "ALICE")
        cache.record(trackEn, startTimeUs = 20_000_000L, durationUs = 120_000_000L, payload = "BOB")
        cache.record(trackEn, startTimeUs = 150_000_000L, durationUs = 140_000_000L, payload = "CAROL")

        val at10 = cache.activeAt(trackEn, 10_000_000L)
        assertEquals(
            ActiveCueWindowMatch(
                payloads = listOf("ALICE"),
                earliestEndTimeUs = 140_000_000L,
                nextStartTimeUs = 20_000_000L,
            ),
            at10,
        )
        assertEquals(20_000_000L, at10?.nextReevaluationTimeUs)

        val at60 = cache.activeAt(trackEn, 60_000_000L)
        assertEquals(
            ActiveCueWindowMatch(
                payloads = listOf("ALICE", "BOB"),
                earliestEndTimeUs = 140_000_000L,
                nextStartTimeUs = 150_000_000L,
            ),
            at60,
        )
        assertEquals(140_000_000L, at60?.nextReevaluationTimeUs)

        val at155 = cache.activeAt(trackEn, 155_000_000L)
        assertEquals(
            ActiveCueWindowMatch(
                payloads = listOf("CAROL"),
                earliestEndTimeUs = 290_000_000L,
                nextStartTimeUs = null,
            ),
            at155,
        )
        assertEquals(290_000_000L, at155?.nextReevaluationTimeUs)
    }

    @Test
    fun hasTrack_identifyRecordedTrackPayloads() {
        val cache = CueWindowCache<String>()
        cache.record(trackEn, startTimeUs = 5_000_000L, durationUs = 135_000_000L, payload = "ALICE")
        cache.record(trackEn, startTimeUs = 150_000_000L, durationUs = 140_000_000L, payload = "CAROL")

        assertTrue(cache.hasTrack(trackEn))
        assertFalse(cache.hasTrack(trackFr))
    }
}

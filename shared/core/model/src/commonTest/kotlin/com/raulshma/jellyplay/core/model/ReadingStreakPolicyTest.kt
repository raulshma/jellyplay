package com.raulshma.jellyplay.core.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlinx.datetime.TimeZone

class ReadingStreakPolicyTest {

    private fun utcMs(isoInstant: String): Long = Instant.parse(isoInstant).toEpochMilliseconds()

    private fun session(
        id: String,
        dayKey: Int,
        durationMs: Long,
        bookKey: String = "book-$id",
        seriesKey: String? = null,
        title: String = "Title $id",
        format: String = "CBZ",
        sourceKind: ReadingSourceKind = ReadingSourceKind.LOCAL,
        startedAtMs: Long = 0L,
        endedAtMs: Long = startedAtMs + durationMs,
        pages: Int = 0,
        completed: Boolean = false,
    ) = ReadingSession(
        id = id,
        bookKey = bookKey,
        sourceKind = sourceKind,
        seriesKey = seriesKey,
        titleSnapshot = title,
        format = format,
        startedAtMs = startedAtMs,
        endedAtMs = endedAtMs,
        activeDurationMs = durationMs,
        localDayKey = dayKey,
        pagesTurned = pages,
        completedChapter = completed,
    )

    @Test
    fun dayKeySteppingHandlesLeapYearYearRolloverAndCenturyRules() {
        assertEquals(20240228, ReadingStreakPolicy.previousDayKey(20240229))
        assertEquals(20240229, ReadingStreakPolicy.nextDayKey(20240228))
        assertEquals(20240229, ReadingStreakPolicy.previousDayKey(20240301))
        assertEquals(20240301, ReadingStreakPolicy.nextDayKey(20240229))

        assertEquals(20230228, ReadingStreakPolicy.previousDayKey(20230301))
        assertEquals(20230301, ReadingStreakPolicy.nextDayKey(20230228))
        assertEquals(20000229, ReadingStreakPolicy.nextDayKey(20000228))
        assertEquals(21000228, ReadingStreakPolicy.nextDayKey(21000227))
        assertEquals(21000301, ReadingStreakPolicy.nextDayKey(21000228))

        assertEquals(20251231, ReadingStreakPolicy.previousDayKey(20260101))
        assertEquals(20260101, ReadingStreakPolicy.nextDayKey(20251231))
    }

    @Test
    fun dayKeySteppingMatchesKotlinxDatetimeAcrossSamples() {
        val startMs = utcMs("2024-02-20T12:00:00Z")
        var key = ReadingDayKeys.keyFor(startMs, TimeZone.UTC)
        assertEquals(20240220, key)
        repeat(400) { index ->
            key = ReadingStreakPolicy.nextDayKey(key)
            val expectedMs = startMs + (index + 1) * 86_400_000L
            assertEquals(ReadingDayKeys.keyFor(expectedMs, TimeZone.UTC), key)
            assertEquals(index + 1, daysBetween(20240220, key))
        }
        var walkBack = key
        repeat(400) { walkBack = ReadingStreakPolicy.previousDayKey(walkBack) }
        assertEquals(20240220, walkBack)
    }

    private fun daysBetween(fromDayKey: Int, toDayKey: Int): Int {
        var cursor = fromDayKey
        var count = 0
        while (cursor != toDayKey && count < 1000) {
            cursor = ReadingStreakPolicy.nextDayKey(cursor)
            count++
        }
        return if (cursor == toDayKey) count else -1
    }

    @Test
    fun weekAndMonthStartsFollowIsoWeekAndCalendarMonth() {
        // 2026-12-23 is a Wednesday; 2026-12-21 is Monday; 2026-12-27 is Sunday.
        assertEquals(20261221, ReadingStreakPolicy.weekStartDayKey(20261223))
        assertEquals(20261221, ReadingStreakPolicy.weekStartDayKey(20261221))
        assertEquals(20261221, ReadingStreakPolicy.weekStartDayKey(20261227))
        assertEquals(20251229, ReadingStreakPolicy.weekStartDayKey(20260104))
        assertEquals(20261201, ReadingStreakPolicy.monthStartDayKey(20261223))
        assertEquals(20261201, ReadingStreakPolicy.monthStartDayKey(20261201))
    }

    @Test
    fun localDayKeysRespectTimeZoneAndNextMidnight() {
        val instantMs = utcMs("2026-01-01T15:30:00Z") // 00:30 Jan 2 in Tokyo (UTC+9)
        assertEquals(20260101, ReadingDayKeys.keyFor(instantMs, TimeZone.UTC))
        assertEquals(20260102, ReadingDayKeys.keyFor(instantMs, TimeZone.of("Asia/Tokyo")))
        assertEquals(
            utcMs("2026-01-02T15:00:00Z"),
            ReadingDayKeys.nextDayStartEpochMs(instantMs, TimeZone.of("Asia/Tokyo")),
        )
        assertEquals(
            utcMs("2026-01-02T00:00:00Z"),
            ReadingDayKeys.nextDayStartEpochMs(instantMs, TimeZone.UTC),
        )
    }

    @Test
    fun emptyHistoryProducesZeroSummaryAndZeroStreaks() {
        assertEquals(0 to 0, ReadingStreakPolicy.computeStreaks(emptyMap(), 20261223))
        val summary = ReadingStreakPolicy.summarize(emptyList(), 20261223)
        assertEquals(ReadingStatsSummary.Empty, summary)
        assertTrue(summary.isEmpty)
    }

    @Test
    fun streaksExcludeSubMinuteDaysAndApplyYesterdayGrace() {
        val byDay = mapOf(
            20261218 to 90_000L,
            20261219 to 120_000L,
            20261220 to 59_999L, // sub-minute break
            20261221 to 60_000L, // exact threshold qualifies
            20261222 to 300_000L,
            20261223 to 20_000L, // today in progress (< 60 s)
        )
        // Today under 60s: current counts back from yesterday (Dec 22 -> Dec 21 = 2 days).
        assertEquals(2 to 2, ReadingStreakPolicy.computeStreaks(byDay, 20261223))
        // Once today crosses 60s, current extends to today (3 days).
        assertEquals(3 to 3, ReadingStreakPolicy.computeStreaks(byDay + (20261223 to 60_000L), 20261223))

        // Sub-minute yesterday with no today activity breaks current to 0.
        val broken = mapOf(20261221 to 90_000L, 20261222 to 10_000L)
        assertEquals(0 to 1, ReadingStreakPolicy.computeStreaks(broken, 20261223))
    }

    @Test
    fun longestStreakTracksBestRunIndependentlyOfCurrentRun() {
        val byDay = mapOf(
            20261201 to 120_000L,
            20261202 to 120_000L,
            20261203 to 120_000L,
            20261204 to 120_000L,
            20261205 to 120_000L,
            // gap on Dec 6
            20261222 to 120_000L,
            20261223 to 120_000L,
        )
        assertEquals(2 to 5, ReadingStreakPolicy.computeStreaks(byDay, 20261223))
        // Consecutive runs spanning Feb 28 -> Mar 1 across leap year stay contiguous.
        val leapRun = mapOf(
            20280228 to 120_000L,
            20280229 to 120_000L,
            20280301 to 120_000L,
        )
        assertEquals(3 to 3, ReadingStreakPolicy.computeStreaks(leapRun, 20280301))
    }

    @Test
    fun summarizeAggregatesWindowsFormatsAndTopSeries() {
        // Week: Mon 2026-12-21 .. Wed 2026-12-23. Month: Dec 1 .. Dec 23.
        val today = 20261223
        val sessions = listOf(
            session("s1", 20261130, 100_000L, seriesKey = "nov", title = "Nov", pages = 10, completed = true),
            session("s2", 20261201, 200_000L, seriesKey = "dec", title = "Dec Early", pages = 5),
            session("s3", 20261220, 300_000L, seriesKey = "sun", title = "Sunday Prev Week", pages = 7, format = "EPUB"),
            session("s4", 20261221, 400_000L, bookKey = "local:ch1", seriesKey = "local:seriesA", title = "Series A Ch1", format = "CBZ", pages = 20, completed = true, startedAtMs = 1_000_000L),
            session("s5", 20261223, 150_000L, bookKey = "local:ch2", seriesKey = "local:seriesA", title = "Series A Ch2", format = "CBZ", pages = 15, completed = true, startedAtMs = 2_000_000L),
            session("s6", 20261223, 260_000L, bookKey = "jfin-book-9", seriesKey = null, title = "Standalone PDF", format = "PDF", sourceKind = ReadingSourceKind.JELLYFIN, startedAtMs = 3_000_000L),
            session("s7", 20261223, 40_000L, bookKey = "jfin-book-9", seriesKey = null, title = "Standalone PDF Renamed", format = "PDF", sourceKind = ReadingSourceKind.JELLYFIN, startedAtMs = 4_000_000L, pages = 3),
        )
        val summary = ReadingStreakPolicy.summarize(sessions, today, topSeriesLimit = 2)

        // Total = 100 + 200 + 300 + 400 + 150 + 260 + 40 (thousands).
        assertEquals(1_450_000L, summary.totalDurationMs)
        assertEquals(450_000L, summary.todayDurationMs)
        // Week-to-date: Mon 21 (400k) + Wed 23 (450k); Sunday 20 belongs to the previous ISO week.
        assertEquals(850_000L, summary.weekDurationMs)
        // Month-to-date excludes Nov 30 (100k).
        assertEquals(1_350_000L, summary.monthDurationMs)
        // Qualifying days (>=60s): Nov30, Dec1 (run 2), Dec20, Dec21 (run 2), Dec23 (run 1).
        assertEquals(1, summary.currentStreakDays)
        assertEquals(2, summary.longestStreakDays)
        assertEquals(60, summary.totalPagesTurned)
        assertEquals(3, summary.totalChaptersCompleted)

        assertEquals(
            listOf(20261130, 20261201, 20261220, 20261221, 20261223),
            summary.dailyBuckets.map { it.localDayKey },
        )
        assertEquals(450_000L, summary.dailyBuckets.last().activeDurationMs)
        assertEquals(1, summary.dailyBuckets.last().chaptersCompleted)

        assertEquals(listOf("CBZ", "EPUB", "PDF"), summary.byFormat.map { it.format })
        assertEquals(850_000L, summary.byFormat[0].activeDurationMs)
        assertEquals(4, summary.byFormat[0].sessions)
        assertEquals(300_000L, summary.byFormat[1].activeDurationMs)
        assertEquals(1, summary.byFormat[1].sessions)
        assertEquals(300_000L, summary.byFormat[2].activeDurationMs)
        assertEquals(2, summary.byFormat[2].sessions)

        assertEquals(2, summary.topSeries.size)
        assertEquals("local:seriesA", summary.topSeries[0].seriesKey)
        assertEquals("Series A Ch2", summary.topSeries[0].titleSnapshot)
        assertEquals(ReadingSourceKind.LOCAL, summary.topSeries[0].sourceKind)
        assertEquals(550_000L, summary.topSeries[0].activeDurationMs)
        assertEquals(2, summary.topSeries[0].chaptersCompleted)

        // Standalone PDF falls back to bookKey grouping and latest titleSnapshot.
        assertEquals("jfin-book-9", summary.topSeries[1].seriesKey)
        assertEquals("Standalone PDF Renamed", summary.topSeries[1].titleSnapshot)
        assertEquals(ReadingSourceKind.JELLYFIN, summary.topSeries[1].sourceKind)
        assertEquals(300_000L, summary.topSeries[1].activeDurationMs)

        assertFalse(summary.isEmpty)
        assertEquals(emptyList(), ReadingStreakPolicy.summarize(sessions, today, topSeriesLimit = 0).topSeries)
    }
}

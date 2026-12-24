package com.raulshma.jellyplay.feature.book

import com.raulshma.jellyplay.core.data.local.ReadingStatsRepository
import com.raulshma.jellyplay.core.model.BookFormat
import com.raulshma.jellyplay.core.model.BookSource
import com.raulshma.jellyplay.core.model.ReadingSession
import com.raulshma.jellyplay.core.model.ReadingSourceKind
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

class ReadingSessionTrackerTest {

    private class FakeStatsRepository : ReadingStatsRepository {
        val rowsById = LinkedHashMap<String, ReadingSession>()
        var recordCalls: Int = 0

        override suspend fun recordSession(session: ReadingSession) {
            if (session.activeDurationMs < ReadingStatsRepository.MIN_RECORDED_SESSION_DURATION_MS) return
            recordCalls++
            rowsById[session.id] = session
        }

        override fun observeAll(): Flow<List<ReadingSession>> = flowOf(rowsById.values.toList())

        override fun observeByDayRange(startDayKey: Int, endDayKey: Int): Flow<List<ReadingSession>> =
            flowOf(rowsById.values.filter { it.localDayKey in startDayKey..endDayKey })

        override fun observeTotalDurationMs(): Flow<Long> =
            flowOf(rowsById.values.sumOf { it.activeDurationMs })

        override fun observeActiveDays(): Flow<List<Int>> =
            flowOf(rowsById.values.map { it.localDayKey }.distinct().sorted())

        override suspend fun clearAll() {
            rowsById.clear()
        }
    }

    private class Harness(
        val repo: FakeStatsRepository = FakeStatsRepository(),
        var nowMs: Long = utcMs("2026-12-23T10:00:00Z"),
    ) {
        private var uuidCounter = 0
        val tz: TimeZone = TimeZone.UTC

        val tracker: ReadingSessionTracker = ReadingSessionTracker(
            repository = repo,
            clock = { nowMs },
            localDayKeyProvider = { epochMs ->
                val d = Instant.fromEpochMilliseconds(epochMs).toLocalDateTime(tz).date
                d.year * 10_000 + (d.month.ordinal + 1) * 100 + d.day
            },
            nextDayStartMsProvider = { epochMs ->
                com.raulshma.jellyplay.core.model.ReadingDayKeys.nextDayStartEpochMs(epochMs, tz)
            },
            uuidProvider = { "uuid-${++uuidCounter}" },
        )

        fun advance(ms: Long) {
            nowMs += ms
        }

        companion object {
            fun utcMs(iso: String): Long = Instant.parse(iso).toEpochMilliseconds()
        }
    }

    private fun startSample(tracker: ReadingSessionTracker, source: BookSource = BookSource.LocalChapter("ch-1")) {
        tracker.start(source = source, seriesKey = "series-a", title = "Series A", format = BookFormat.CBZ)
    }

    @Test
    fun twoMinuteIdleTimeoutCapsActiveTimeAndUserActivityResumes() = runBlocking {
        val h = Harness()
        startSample(h.tracker)

        h.advance(30_000L)
        h.tracker.onUserActivity(pagesTurnedDelta = 2)
        h.tracker.flush()
        assertEquals(30_000L, h.repo.rowsById.values.single().activeDurationMs)
        assertEquals(2, h.repo.rowsById.values.single().pagesTurned)

        // Idle for 10 minutes: only 2 minutes after the last activity (t=30s..150s) count.
        h.advance(600_000L)
        h.tracker.flush()
        val capped = h.repo.rowsById.values.single()
        assertEquals(150_000L, capped.activeDurationMs)
        assertEquals("ch-1".let { com.raulshma.jellyplay.core.model.LocalBookKeys.forChapter(it) }, capped.bookKey)
        assertEquals(ReadingSourceKind.LOCAL, capped.sourceKind)

        // User returns at t=630s: idle gap is not backfilled; next minute counts normally.
        h.tracker.onUserActivity(pagesTurnedDelta = 1)
        h.advance(60_000L)
        h.tracker.flush(endNow = true)
        val resumed = h.repo.rowsById.values.single()
        assertEquals(210_000L, resumed.activeDurationMs)
        assertEquals(3, resumed.pagesTurned)
    }

    @Test
    fun lifecycleBackgroundPauseExcludesBackgroundDuration() = runBlocking {
        val h = Harness()
        startSample(h.tracker, BookSource.Jellyfin("jf-book-9"))

        h.advance(45_000L)
        h.tracker.onLifecyclePaused()
        h.tracker.flush()
        assertEquals(45_000L, h.repo.rowsById.values.single().activeDurationMs)

        // Backgrounded for 30 minutes; user activity while paused is ignored.
        h.advance(1_800_000L)
        h.tracker.onUserActivity(pagesTurnedDelta = 5)
        h.tracker.onLifecycleResumed()
        h.advance(15_000L)
        h.tracker.onUserActivity(pagesTurnedDelta = 1)
        h.advance(15_000L)
        h.tracker.flush(endNow = true)

        val row = h.repo.rowsById.values.single()
        assertEquals(75_000L, row.activeDurationMs)
        assertEquals(1, row.pagesTurned)
        assertEquals("jf-book-9", row.bookKey)
        assertEquals(ReadingSourceKind.JELLYFIN, row.sourceKind)
    }

    @Test
    fun repeatedCheckpointFlushesUpsertSameUuidWithoutDuplicatingRows() = runBlocking {
        val h = Harness()
        startSample(h.tracker)

        h.advance(20_000L)
        h.tracker.onUserActivity(pagesTurnedDelta = 1)
        h.tracker.flush()
        h.tracker.flush()
        assertEquals(1, h.repo.rowsById.size)
        assertEquals(setOf("uuid-1"), h.repo.rowsById.keys)

        h.advance(20_000L)
        h.tracker.onUserActivity(pagesTurnedDelta = 1)
        h.tracker.flush()
        assertEquals(1, h.repo.rowsById.size)
        val row = h.repo.rowsById.getValue("uuid-1")
        assertEquals(40_000L, row.activeDurationMs)
        assertEquals(2, row.pagesTurned)

        // Flushing with no new activity performs zero new writes.
        val callsBefore = h.repo.recordCalls
        h.tracker.flush()
        assertEquals(callsBefore, h.repo.recordCalls)
    }

    @Test
    fun midnightCrossingSplitsRowsPerLocalDayWithExactBoundaryAndDistinctIds() = runBlocking {
        val startMs = Harness.utcMs("2026-12-23T23:59:30Z")
        val h = Harness(nowMs = startMs)
        startSample(h.tracker)

        h.advance(120_000L) // 23:59:30 -> 00:01:30 next day
        h.tracker.onUserActivity(pagesTurnedDelta = 3)
        h.tracker.flush(endNow = true)

        assertEquals(2, h.repo.rowsById.size)
        val first = h.repo.rowsById.getValue("uuid-1")
        val second = h.repo.rowsById.getValue("uuid-1-20261224")

        assertEquals(20261223, first.localDayKey)
        assertEquals(30_000L, first.activeDurationMs)
        assertEquals(startMs, first.startedAtMs)
        assertEquals(startMs + 30_000L, first.endedAtMs)

        assertEquals(20261224, second.localDayKey)
        assertEquals(90_000L, second.activeDurationMs)
        assertEquals(startMs + 30_000L, second.startedAtMs)
        assertEquals(startMs + 120_000L, second.endedAtMs)

        // Page-turn activity after midnight lands on the new day's row.
        assertEquals(3, second.pagesTurned)
        assertEquals(120_000L, first.activeDurationMs + second.activeDurationMs)

        // Later flushes with endNow=true do not accrue further time or change row ids.
        h.advance(60_000L)
        h.tracker.onUserActivity(pagesTurnedDelta = 10)
        h.tracker.flush(endNow = true)
        assertEquals(2, h.repo.rowsById.size)
        assertEquals(120_000L, h.repo.rowsById.values.sumOf { it.activeDurationMs })
    }

    @Test
    fun chapterCompletionAndSourceMetadataArePersistedAndResetOnNewStart() = runBlocking {
        val h = Harness()
        startSample(h.tracker)

        h.advance(65_000L)
        h.tracker.onChapterCompleted()
        h.tracker.flush()

        val row = h.repo.rowsById.values.single()
        assertTrue(row.completedChapter)
        assertEquals("Series A", row.titleSnapshot)
        assertEquals("series-a", row.seriesKey)
        assertEquals("CBZ", row.format)

        h.tracker.flush(endNow = true)
        assertFalse(row.id.isEmpty())
        startSample(h.tracker, BookSource.LocalChapter("ch-2"))
        h.advance(5_000L)
        h.tracker.flush(endNow = true)
        assertEquals(2, h.repo.rowsById.size)
        val nextRow = h.repo.rowsById.getValue("uuid-2")
        assertFalse(nextRow.completedChapter)
        assertEquals(5_000L, nextRow.activeDurationMs)
        assertTrue(h.repo.rowsById.getValue("uuid-1").completedChapter)
    }

    @Test
    fun onChapterCompletedFiresAtMostOncePerChapterStart() = runBlocking {
        val h = Harness()
        startSample(h.tracker)

        h.advance(65_000L)
        h.tracker.onChapterCompleted()
        h.tracker.onChapterCompleted()
        h.advance(65_000L)
        h.tracker.onChapterCompleted()
        h.tracker.flush(endNow = true)

        // Only the single completion segment is marked complete; no later-day segment spawns.
        assertEquals(1, h.repo.rowsById.size)
        assertTrue(h.repo.rowsById.values.single().completedChapter)

        startSample(h.tracker, BookSource.LocalChapter("ch-2"))
        h.advance(65_000L)
        h.tracker.onChapterCompleted()
        h.tracker.flush(endNow = true)
        assertEquals(2, h.repo.rowsById.values.count { it.completedChapter })
    }

    @Test
    fun subSecondZeroProgressSessionsAreNotWrittenToRepository() = runBlocking {
        val h = Harness()
        startSample(h.tracker)
        h.advance(500L)
        h.tracker.flush(endNow = true)
        assertTrue(h.repo.rowsById.isEmpty())
        assertEquals(0, h.repo.recordCalls)
    }
}

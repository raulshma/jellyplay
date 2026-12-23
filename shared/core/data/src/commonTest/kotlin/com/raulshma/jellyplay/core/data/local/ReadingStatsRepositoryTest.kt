package com.raulshma.jellyplay.core.data.local

import com.raulshma.jellyplay.core.database.dao.ReadingSessionDao
import com.raulshma.jellyplay.core.database.entity.ReadingSessionEntity
import com.raulshma.jellyplay.core.model.ReadingSession
import com.raulshma.jellyplay.core.model.ReadingSourceKind
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ReadingStatsRepositoryTest {

    private class FakeReadingSessionDao : ReadingSessionDao {
        private val rows = MutableStateFlow<Map<String, ReadingSessionEntity>>(emptyMap())

        override suspend fun upsert(session: ReadingSessionEntity) {
            rows.value = rows.value + (session.id to session)
        }

        override fun observeAll(): Flow<List<ReadingSessionEntity>> =
            rows.map { map -> map.values.sortedWith(compareBy({ it.startedAtMs }, { it.id })) }

        override fun observeByDayRange(startDayKey: Int, endDayKey: Int): Flow<List<ReadingSessionEntity>> =
            rows.map { map ->
                map.values
                    .filter { it.localDayKey in startDayKey..endDayKey }
                    .sortedWith(compareBy({ it.startedAtMs }, { it.id }))
            }

        override fun observeTotalDurationMs(): Flow<Long> =
            rows.map { map -> map.values.sumOf { it.activeDurationMs } }

        override fun observeActiveDays(): Flow<List<Int>> =
            rows.map { map ->
                map.values.filter { it.activeDurationMs > 0 }.map { it.localDayKey }.distinct().sorted()
            }

        override suspend fun clear() {
            rows.value = emptyMap()
        }
    }

    private fun session(
        id: String,
        dayKey: Int = 20261223,
        durationMs: Long = 5_000L,
        bookKey: String = "local:ch1",
        sourceKind: ReadingSourceKind = ReadingSourceKind.LOCAL,
        pages: Int = 4,
        completed: Boolean = false,
    ) = ReadingSession(
        id = id,
        bookKey = bookKey,
        sourceKind = sourceKind,
        seriesKey = "series-1",
        titleSnapshot = "Title $id",
        format = "CBZ",
        startedAtMs = dayKey * 1000L,
        endedAtMs = dayKey * 1000L + durationMs,
        activeDurationMs = durationMs,
        localDayKey = dayKey,
        pagesTurned = pages,
        completedChapter = completed,
    )

    @Test
    fun ignoresSessionsUnderOneSecond() = runTest {
        val dao = FakeReadingSessionDao()
        val repo = ReadingStatsRepositoryImpl(dao)

        repo.recordSession(session("tiny", durationMs = 999L))
        assertTrue(repo.observeAll().first().isEmpty())

        repo.recordSession(session("exact-floor", durationMs = 1_000L))
        assertEquals(listOf("exact-floor"), repo.observeAll().first().map { it.id })
    }

    @Test
    fun sameIdUpsertReplacesRowWithoutDuplicatingTotals() = runTest {
        val repo = ReadingStatsRepositoryImpl(FakeReadingSessionDao())
        repo.recordSession(session("s1", durationMs = 10_000L, pages = 2))
        repo.recordSession(session("s1", durationMs = 45_000L, pages = 9, completed = true))

        val all = repo.observeAll().first()
        assertEquals(1, all.size)
        assertEquals(45_000L, all.single().activeDurationMs)
        assertEquals(9, all.single().pagesTurned)
        assertTrue(all.single().completedChapter)
        assertEquals(45_000L, repo.observeTotalDurationMs().first())
        assertEquals(listOf(20261223), repo.observeActiveDays().first())
    }

    @Test
    fun rangeQueryMapsEntitiesBackToDomainAndClearAllWipes() = runTest {
        val repo = ReadingStatsRepositoryImpl(FakeReadingSessionDao())
        repo.recordSession(session("d1", dayKey = 20261220, durationMs = 3_000L))
        repo.recordSession(
            session(
                "d2",
                dayKey = 20261222,
                durationMs = 7_000L,
                bookKey = "jf-item",
                sourceKind = ReadingSourceKind.JELLYFIN,
            ),
        )
        repo.recordSession(session("d3", dayKey = 20261225, durationMs = 2_000L))

        val range = repo.observeByDayRange(20261221, 20261223).first()
        assertEquals(listOf("d2"), range.map { it.id })
        assertEquals(ReadingSourceKind.JELLYFIN, range.single().sourceKind)
        assertEquals("jf-item", range.single().bookKey)
        assertEquals("series-1", range.single().seriesKey)
        assertEquals("CBZ", range.single().format)

        assertEquals(listOf(20261220, 20261222, 20261225), repo.observeActiveDays().first())
        assertEquals(12_000L, repo.observeTotalDurationMs().first())

        repo.clearAll()
        assertTrue(repo.observeAll().first().isEmpty())
        assertEquals(0L, repo.observeTotalDurationMs().first())
        assertTrue(repo.observeActiveDays().first().isEmpty())
    }
}

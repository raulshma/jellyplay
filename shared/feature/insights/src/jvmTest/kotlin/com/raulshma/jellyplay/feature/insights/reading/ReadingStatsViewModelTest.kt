package com.raulshma.jellyplay.feature.insights.reading

import com.raulshma.jellyplay.core.data.local.ReadingStatsRepository
import com.raulshma.jellyplay.core.model.ReadingSession
import com.raulshma.jellyplay.core.model.ReadingSourceKind
import com.raulshma.jellyplay.core.testfixtures.MainDispatcherRule
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import org.junit.Rule

@OptIn(ExperimentalCoroutinesApi::class)
class ReadingStatsViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule(testDispatcher)

    @Test
    fun `empty repository settles loaded with empty summary and today key`() = runTest(testDispatcher) {
        val repo = FakeReadingStatsRepository(emptyList())
        val vm = ReadingStatsViewModel(repository = repo, todayDayKeyProvider = { TODAY })

        assertFalse(vm.uiState.value.isLoaded)
        advanceUntilIdle()

        val state = vm.uiState.value
        assertTrue(state.isLoaded)
        assertEquals(TODAY, state.todayDayKey)
        assertTrue(state.summary.isEmpty)
        assertEquals(0L, state.summary.totalDurationMs)
    }

    @Test
    fun `cross source sessions summarize kpis streaks formats and top series badges`() = runTest(testDispatcher) {
        val rows = listOf(
            session(
                id = "s1", day = 20261221, durationMs = 90_000L, format = "CBZ",
                source = ReadingSourceKind.LOCAL, seriesKey = "local-1", title = "Local Comic",
                pages = 12, completed = true, endedAt = 100L,
            ),
            session(
                id = "s2", day = 20261222, durationMs = 120_000L, format = "EPUB",
                source = ReadingSourceKind.JELLYFIN, seriesKey = null, title = "Server Book",
                bookKey = "book-9", pages = 20, completed = false, endedAt = 200L,
            ),
            session(
                id = "s3", day = TODAY, durationMs = 180_000L, format = "CBZ",
                source = ReadingSourceKind.LOCAL, seriesKey = "local-1", title = "Local Comic",
                pages = 18, completed = true, endedAt = 300L,
            ),
            session(
                id = "s4", day = TODAY, durationMs = 60_000L, format = "PDF",
                source = ReadingSourceKind.LOCAL, seriesKey = "local-1", title = "Local Comic",
                pages = 5, completed = false, endedAt = 400L,
            ),
        )
        val vm = ReadingStatsViewModel(repository = FakeReadingStatsRepository(rows), todayDayKeyProvider = { TODAY })
        advanceUntilIdle()

        val summary = vm.uiState.value.summary
        assertEquals(450_000L, summary.totalDurationMs)
        assertEquals(240_000L, summary.todayDurationMs)
        assertEquals(450_000L, summary.weekDurationMs)
        assertEquals(450_000L, summary.monthDurationMs)
        assertEquals(3, summary.currentStreakDays)
        assertEquals(3, summary.longestStreakDays)
        assertEquals(55, summary.totalPagesTurned)
        assertEquals(2, summary.totalChaptersCompleted)

        assertEquals(listOf("CBZ", "EPUB", "PDF"), summary.byFormat.map { it.format })

        assertEquals(2, summary.topSeries.size)
        val top = summary.topSeries.first()
        assertEquals("local-1", top.seriesKey)
        assertEquals("Local Comic", top.titleSnapshot)
        assertEquals(ReadingSourceKind.LOCAL, top.sourceKind)
        assertEquals(330_000L, top.activeDurationMs)
        assertEquals(2, top.chaptersCompleted)

        val second = summary.topSeries.last()
        assertEquals("book-9", second.seriesKey)
        assertEquals(ReadingSourceKind.JELLYFIN, second.sourceKind)
        assertEquals(0, second.chaptersCompleted)
    }

    @Test
    fun `reacts to repository updates without manual refresh`() = runTest(testDispatcher) {
        val repo = FakeReadingStatsRepository(
            listOf(
                session(id = "a", day = TODAY, durationMs = 30_000L, format = "EPUB", source = ReadingSourceKind.JELLYFIN),
            ),
        )
        val vm = ReadingStatsViewModel(repository = repo, todayDayKeyProvider = { TODAY })
        advanceUntilIdle()
        assertEquals(30_000L, vm.uiState.value.summary.todayDurationMs)
        assertEquals(0, vm.uiState.value.summary.currentStreakDays)

        repo.sessionsFlow.value = repo.sessionsFlow.value + session(
            id = "b", day = TODAY, durationMs = 45_000L, format = "CBR", source = ReadingSourceKind.LOCAL,
        )
        advanceUntilIdle()

        val summary = vm.uiState.value.summary
        assertEquals(75_000L, summary.todayDurationMs)
        assertEquals(75_000L, summary.totalDurationMs)
        assertEquals(1, summary.currentStreakDays)
        assertEquals(2, summary.byFormat.size)
    }

    @Test
    fun `day tick rolls today key and today duration over midnight without repository writes`() = runTest(testDispatcher) {
        val nextDay = TODAY + 1
        val repo = FakeReadingStatsRepository(
            listOf(
                session(id = "d1", day = TODAY, durationMs = 120_000L, format = "CBZ", source = ReadingSourceKind.LOCAL),
                session(id = "d2", day = nextDay, durationMs = 45_000L, format = "CBZ", source = ReadingSourceKind.LOCAL),
            ),
        )
        val dayTick = MutableStateFlow(TODAY)
        val vm = ReadingStatsViewModel(
            repository = repo,
            todayDayKeyProvider = { TODAY },
            dayTick = dayTick,
        )
        advanceUntilIdle()

        assertEquals(TODAY, vm.uiState.value.todayDayKey)
        assertEquals(120_000L, vm.uiState.value.summary.todayDurationMs)

        dayTick.value = nextDay
        advanceUntilIdle()

        assertEquals(nextDay, vm.uiState.value.todayDayKey)
        assertEquals(45_000L, vm.uiState.value.summary.todayDurationMs)
        assertEquals(165_000L, vm.uiState.value.summary.totalDurationMs)
    }

    @Test
    fun `default day tick emits today provider value without hanging test scheduler`() = runTest(testDispatcher) {
        val repo = FakeReadingStatsRepository(emptyList())
        val vm = ReadingStatsViewModel(repository = repo, todayDayKeyProvider = { TODAY })
        advanceUntilIdle()

        assertTrue(vm.uiState.value.isLoaded)
        assertEquals(TODAY, vm.uiState.value.todayDayKey)
    }

    private fun session(
        id: String,
        day: Int,
        durationMs: Long,
        format: String,
        source: ReadingSourceKind,
        seriesKey: String? = null,
        title: String = "Title $id",
        bookKey: String = "book-$id",
        pages: Int = 0,
        completed: Boolean = false,
        endedAt: Long = 1_000L,
    ) = ReadingSession(
        id = id,
        bookKey = bookKey,
        sourceKind = source,
        seriesKey = seriesKey,
        titleSnapshot = title,
        format = format,
        startedAtMs = endedAt - durationMs,
        endedAtMs = endedAt,
        activeDurationMs = durationMs,
        localDayKey = day,
        pagesTurned = pages,
        completedChapter = completed,
    )

    private class FakeReadingStatsRepository(initial: List<ReadingSession>) : ReadingStatsRepository {
        val sessionsFlow = MutableStateFlow(initial)

        override suspend fun recordSession(session: ReadingSession) {
            sessionsFlow.value = sessionsFlow.value.filterNot { it.id == session.id } + session
        }

        override fun observeAll(): Flow<List<ReadingSession>> = sessionsFlow

        override fun observeByDayRange(startDayKey: Int, endDayKey: Int): Flow<List<ReadingSession>> =
            sessionsFlow.map { rows -> rows.filter { it.localDayKey in startDayKey..endDayKey } }

        override fun observeTotalDurationMs(): Flow<Long> =
            sessionsFlow.map { rows -> rows.sumOf { it.activeDurationMs } }

        override fun observeActiveDays(): Flow<List<Int>> =
            sessionsFlow.map { rows -> rows.map { it.localDayKey }.distinct() }

        override suspend fun clearAll() {
            sessionsFlow.value = emptyList()
        }
    }

    private companion object {
        const val TODAY = 20261223
    }
}

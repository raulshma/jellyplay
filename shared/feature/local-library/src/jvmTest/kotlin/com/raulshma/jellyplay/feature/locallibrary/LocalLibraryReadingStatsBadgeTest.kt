package com.raulshma.jellyplay.feature.locallibrary

import com.raulshma.jellyplay.core.data.local.LocalLibraryRepository
import com.raulshma.jellyplay.core.data.local.LocalLibraryScanner
import com.raulshma.jellyplay.core.data.local.LocalScanState
import com.raulshma.jellyplay.core.data.local.ReadingStatsRepository
import com.raulshma.jellyplay.core.model.ReadingSession
import com.raulshma.jellyplay.core.model.ReadingSourceKind
import com.raulshma.jellyplay.core.testfixtures.MainDispatcherRule
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import org.junit.Rule

@OptIn(ExperimentalCoroutinesApi::class)
class LocalLibraryReadingStatsBadgeTest {

    private val testDispatcher = StandardTestDispatcher()

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule(testDispatcher)

    @Test
    fun `badge stays null when no reading stats repository is supplied`() = runTest(testDispatcher) {
        val vm = LocalLibraryViewModel(
            repository = fakeLibraryRepository(),
            scanner = fakeScanner(),
            ioDispatcher = testDispatcher,
        )
        advanceUntilIdle()
        assertNull(vm.uiState.value.readingStatsBadge)
    }

    @Test
    fun `badge projects today duration streak and chapters and follows session updates`() = runTest(testDispatcher) {
        val statsRepo = FakeReadingStatsRepository(
            listOf(
                session(id = "y", day = YESTERDAY, durationMs = 90_000L, completed = false),
                session(id = "t1", day = TODAY, durationMs = 120_000L, completed = true),
            ),
        )
        val vm = LocalLibraryViewModel(
            repository = fakeLibraryRepository(),
            scanner = fakeScanner(),
            ioDispatcher = testDispatcher,
            readingStatsRepository = statsRepo,
            todayDayKeyProvider = { TODAY },
        )
        advanceUntilIdle()

        assertEquals(
            ReadingStatsBadge(todayDurationMs = 120_000L, currentStreakDays = 2, chaptersCompleted = 1),
            vm.uiState.value.readingStatsBadge,
        )

        statsRepo.sessionsFlow.value = statsRepo.sessionsFlow.value +
            session(id = "t2", day = TODAY, durationMs = 30_000L, completed = true)
        advanceUntilIdle()

        assertEquals(
            ReadingStatsBadge(todayDurationMs = 150_000L, currentStreakDays = 2, chaptersCompleted = 2),
            vm.uiState.value.readingStatsBadge,
        )
    }

    private fun fakeLibraryRepository(): LocalLibraryRepository = mockk {
        every { observeSeries() } returns MutableStateFlow(emptyList())
        every { observeRoots() } returns MutableStateFlow(emptyList())
    }

    private fun fakeScanner(): LocalLibraryScanner = mockk {
        every { scanState } returns MutableStateFlow(LocalScanState.Idle)
    }

    private fun session(id: String, day: Int, durationMs: Long, completed: Boolean) = ReadingSession(
        id = id,
        bookKey = "local-book-$id",
        sourceKind = ReadingSourceKind.LOCAL,
        seriesKey = "series-1",
        titleSnapshot = "Series",
        format = "CBZ",
        startedAtMs = 0L,
        endedAtMs = durationMs,
        activeDurationMs = durationMs,
        localDayKey = day,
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
        const val YESTERDAY = 20261222
        const val TODAY = 20261223
    }
}

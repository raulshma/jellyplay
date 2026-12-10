package com.raulshma.jellyplay.feature.calendar

import com.raulshma.jellyplay.core.data.repository.ArrRepository
import com.raulshma.jellyplay.core.data.repository.SeerrRepository
import com.raulshma.jellyplay.core.model.arr.ArrCalendarItem
import com.raulshma.jellyplay.core.model.arr.ArrServiceSummary
import com.raulshma.jellyplay.core.model.arr.ArrMediaType
import com.raulshma.jellyplay.core.testfixtures.MainDispatcherRule
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlinx.datetime.YearMonth
import kotlinx.datetime.onDay
import kotlinx.datetime.yearMonth
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.Rule

/**
 * Month-navigation and transient-state gaps in [UpcomingCalendarViewModel] NOT
 * pinned by [UpcomingCalendarViewModelTest] (which covers changeMonth/goToDate
 * windows, the server gate and the enrichment):
 *
 * 1. [UpcomingCalendarViewModel.goToToday] — the third nav entry was untested:
 *    - already on the current month → no-op (no collector restart, no refresh);
 *    - on another month → resets the window, restarts the collector on the
 *      current month and refreshes.
 * 2. A month swap clears a previously surfaced refresh error (both
 *    [UpcomingCalendarViewModel.changeMonth] and [UpcomingCalendarViewModel.goToDate]
 *    copy `error = null` — the main suite never observes the error path).
 * 3. The stale-emission guard in the month collector: items arriving after the
 *    visible month moved on are dropped, not mirrored into state.
 * 4. [UpcomingCalendarViewModel.setFilter] keeps items intact (pure state).
 * 5. The refresh epoch guard: a refresh issued for a superseded window (or a
 *    collector restart over the same window) landing late writes neither its
 *    error nor its tail settle into the new window.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class UpcomingCalendarViewModelMonthNavGapsTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private lateinit var arr: ArrRepository
    private lateinit var seerr: SeerrRepository

    /** Backing flow behind ArrRepository.calendar; reseated per window. */
    private lateinit var calendarFlow: MutableStateFlow<List<ArrCalendarItem>>
    private val calendarWindows = mutableListOf<Pair<LocalDate, LocalDate>>()
    private val refreshCalls = mutableListOf<Pair<LocalDate, LocalDate>>()

    @BeforeTest
    fun setUp() {
        arr = mockk()
        seerr = mockk(relaxed = true)
        calendarFlow = MutableStateFlow(emptyList())
        every { arr.calendar(any(), any()) } answers {
            calendarWindows += firstArg<LocalDate>() to secondArg<LocalDate>()
            calendarFlow
        }
        coEvery { arr.refreshCalendar(any(), any()) } answers {
            refreshCalls += firstArg<LocalDate>() to secondArg<LocalDate>()
            Result.success(Unit)
        }
        coEvery { arr.resolveServers() } returns Result.success(ArrServiceSummary())
        // The enrichment watcher must never fire during these tests: no items
        // carry a tmdbId, and even if they did the seerr mock is relaxed.
    }

    private fun newViewModel() = UpcomingCalendarViewModel(
        arrRepository = arr,
        seerrRepository = seerr,
    )

    private fun item(title: String) = ArrCalendarItem(
        tmdbId = null,
        title = title,
        mediaType = ArrMediaType.MOVIE,
        airDateUtc = "2026-07-14T00:00:00Z",
    )

    private fun windowOf(month: YearMonth) = month.onDay(1) to month.lastDay

    @Test
    fun goToToday_onTheCurrentMonth_isANoop() = runTest {
        val vm = newViewModel()
        advanceUntilIdle()
        val windowsBefore = calendarWindows.size
        val refreshesBefore = refreshCalls.size

        vm.goToToday()
        advanceUntilIdle()

        assertEquals(windowsBefore, calendarWindows.size, "no collector restart on the current month")
        assertEquals(refreshesBefore, refreshCalls.size, "no refresh on the current month")
        assertEquals(CalendarFilter.ALL, vm.state.value.filter)
    }

    @Test
    fun goToToday_fromAnotherMonth_resetsTheWindowAndRefreshes() = runTest {
        val vm = newViewModel()
        advanceUntilIdle()
        vm.changeMonth(-1)
        advanceUntilIdle()
        val currentMonth = today().yearMonth
        assertTrue(vm.state.value.visibleMonth != currentMonth)

        vm.goToToday()
        advanceUntilIdle()

        assertEquals(currentMonth, vm.state.value.visibleMonth)
        assertEquals(windowOf(currentMonth), calendarWindows.last(), "collector restarted on the current month")
        assertEquals(windowOf(currentMonth), refreshCalls.last(), "refresh ran for the current month")
    }

    @Test
    fun changeMonth_clearsAPreviouslySurfacedRefreshError() = runTest {
        coEvery { arr.refreshCalendar(any(), any()) } coAnswers {
            refreshCalls += firstArg<LocalDate>() to secondArg<LocalDate>()
            Result.failure(RuntimeException("boom"))
        }
        val vm = newViewModel()
        advanceUntilIdle()
        vm.refresh()
        advanceUntilIdle()
        assertEquals(UpcomingCalendarLoadPhase.Failed("boom"), vm.state.value.loadPhase)

        // The swap clears the stale error SYNCHRONOUSLY, before the new
        // month's refresh launch runs.
        vm.changeMonth(1)
        assertEquals(UpcomingCalendarLoadPhase.Ready, vm.state.value.loadPhase, "the month swap must clear the stale error immediately")
        assertTrue(vm.state.value.items.isEmpty())

        // The new month's refresh then runs (and fails again with the stub).
        advanceUntilIdle()
        assertEquals(UpcomingCalendarLoadPhase.Failed("boom"), vm.state.value.loadPhase)
    }

    @Test
    fun collector_dropsEmissionsFromAStaleMonthWindow() = runTest {
        // A fresh flow per calendar() call, each starting EMPTY so only
        // explicit emissions can populate state: each collector window gets
        // its own flow, so a late emission into the OLD flow can only travel
        // through the OLD collector.
        val flows = mutableListOf<MutableStateFlow<List<ArrCalendarItem>>>()
        every { arr.calendar(any(), any()) } answers {
            calendarWindows += firstArg<LocalDate>() to secondArg<LocalDate>()
            MutableStateFlow<List<ArrCalendarItem>>(emptyList())
                .also { flows += it }
        }
        val vm = newViewModel()
        advanceUntilIdle()
        assertEquals(1, flows.size)
        flows[0].value = listOf(item("month row"))
        advanceUntilIdle()
        assertTrue(vm.state.value.items.isNotEmpty(), "the current window's emission lands")

        // Navigate away: collector 1 is cancelled and a new one attaches to a
        // fresh flow for the new window.
        vm.changeMonth(1)
        advanceUntilIdle()
        assertEquals(2, flows.size)
        assertTrue(vm.state.value.items.isEmpty())

        // A late emission into the OLD month's flow must never land.
        flows[0].value = listOf(item("late arrival from the old month"))
        advanceUntilIdle()

        assertTrue(
            vm.state.value.items.isEmpty(),
            "a stale-window emission must not land after the month changed",
        )
    }

    @Test
    fun refreshFailureFromThePreviousMonth_neverLandsInTheNewWindow() = runTest {
        val gate = CompletableDeferred<Unit>()
        val monthA = windowOf(today().yearMonth)
        coEvery { arr.refreshCalendar(any(), any()) } coAnswers {
            val window = firstArg<LocalDate>() to secondArg<LocalDate>()
            refreshCalls += window
            if (window == monthA) {
                // The init refresh for month A parks here until released.
                gate.await()
                Result.failure(RuntimeException("stale boom"))
            } else {
                Result.success(Unit)
            }
        }
        val vm = newViewModel()
        advanceUntilIdle()
        assertEquals(UpcomingCalendarLoadPhase.Loading, vm.state.value.loadPhase, "month A's refresh is parked in flight")

        // Swap to month B: its refresh completes and settles immediately.
        vm.changeMonth(1)
        advanceUntilIdle()
        assertEquals(UpcomingCalendarLoadPhase.Ready, vm.state.value.loadPhase)
        assertTrue(vm.state.value.noServers, "month B settled against the empty server summary")

        // Arm the tail's server summary to disagree with B's settled gate, so
        // a stale tail settle is observable rather than a same-value rewrite.
        coEvery { arr.resolveServers() } returns
            Result.success(ArrServiceSummary(sonarrServers = listOf(mockk())))

        // Month A's refresh now fails, late.
        gate.complete(Unit)
        advanceUntilIdle()

        assertEquals(UpcomingCalendarLoadPhase.Ready, vm.state.value.loadPhase, "a stale refresh failure must not land in month B, nor leave it stuck (or re-settled) loading")
        assertTrue(vm.state.value.noServers, "a stale refresh tail must not overwrite month B's settle")
    }

    @Test
    fun refreshSuccessFromThePreviousMonth_neverSettlesTheNewWindow() = runTest {
        val gate = CompletableDeferred<Unit>()
        val monthA = windowOf(today().yearMonth)
        coEvery { arr.refreshCalendar(any(), any()) } coAnswers {
            val window = firstArg<LocalDate>() to secondArg<LocalDate>()
            refreshCalls += window
            if (window == monthA) {
                gate.await()
                Result.success(Unit)
            } else {
                Result.success(Unit)
            }
        }
        val vm = newViewModel()
        advanceUntilIdle()
        assertEquals(UpcomingCalendarLoadPhase.Loading, vm.state.value.loadPhase, "month A's refresh is parked in flight")

        vm.changeMonth(1)
        advanceUntilIdle()
        assertEquals(UpcomingCalendarLoadPhase.Ready, vm.state.value.loadPhase)
        assertTrue(vm.state.value.noServers, "month B settled against the empty server summary")

        coEvery { arr.resolveServers() } returns
            Result.success(ArrServiceSummary(sonarrServers = listOf(mockk())))

        // Month A's refresh now succeeds, late: its tail settle is the only
        // write it could make, and it must not reach month B either.
        gate.complete(Unit)
        advanceUntilIdle()

        assertEquals(UpcomingCalendarLoadPhase.Ready, vm.state.value.loadPhase)
        assertTrue(vm.state.value.noServers, "a stale refresh tail must not overwrite month B's settle")
    }

    @Test
    fun refreshFailureFromBeforeASameWindowRestart_neverLandsAfterIt() = runTest {
        // A collector restart over the SAME window (setShowShoko) bumps the
        // epoch without changing the window, so only the epoch guard can
        // keep the superseded refresh out. Call order separates the two
        // refreshes: the init refresh parks, the restart's completes.
        val gate = CompletableDeferred<Unit>()
        coEvery { arr.refreshCalendar(any(), any()) } coAnswers {
            refreshCalls += firstArg<LocalDate>() to secondArg<LocalDate>()
            if (refreshCalls.size == 1) {
                gate.await()
                Result.failure(RuntimeException("stale boom"))
            } else {
                Result.success(Unit)
            }
        }
        val vm = newViewModel()
        advanceUntilIdle()
        assertEquals(UpcomingCalendarLoadPhase.Loading, vm.state.value.loadPhase, "the init refresh is parked in flight")

        vm.setShowShoko(false)
        advanceUntilIdle()
        assertEquals(UpcomingCalendarLoadPhase.Ready, vm.state.value.loadPhase)
        assertTrue(vm.state.value.noServers, "the restart's refresh settled against the empty summary")

        coEvery { arr.resolveServers() } returns
            Result.success(ArrServiceSummary(sonarrServers = listOf(mockk())))

        gate.complete(Unit)
        advanceUntilIdle()

        assertEquals(UpcomingCalendarLoadPhase.Ready, vm.state.value.loadPhase, "a superseded refresh failure must not land after the restart")
        assertTrue(vm.state.value.noServers, "a superseded refresh tail must not overwrite the restart's settle")
    }

    @Test
    fun setFilter_keepsTheLoadedItemsIntact() = runTest {
        val vm = newViewModel()
        advanceUntilIdle()
        calendarFlow.value = listOf(item("kept"))
        advanceUntilIdle()
        assertTrue(vm.state.value.items.isNotEmpty())

        vm.setFilter(CalendarFilter.MOVIES)

        assertEquals(CalendarFilter.MOVIES, vm.state.value.filter)
        assertTrue(vm.state.value.items.isNotEmpty(), "the pure filter switch never touches the item list")
        assertEquals(UpcomingCalendarLoadPhase.Ready, vm.state.value.loadPhase)
    }
}

package com.raulshma.jellyplay.feature.calendar

import com.raulshma.jellyplay.core.data.repository.ArrCalendarUnmonitoredRefresher
import com.raulshma.jellyplay.core.data.repository.ArrRepository
import com.raulshma.jellyplay.core.data.repository.SeerrRepository
import com.raulshma.jellyplay.core.model.CalendarFirstDayOfWeek
import com.raulshma.jellyplay.core.model.CalendarPresentationMode
import com.raulshma.jellyplay.core.model.CalendarViewMode
import com.raulshma.jellyplay.core.model.MediaType
import com.raulshma.jellyplay.core.model.arr.ArrCalendarItem
import com.raulshma.jellyplay.core.model.arr.ArrMediaType
import com.raulshma.jellyplay.core.model.arr.ArrServiceSummary
import com.raulshma.jellyplay.core.model.seerr.SeerrMovieDetails
import com.raulshma.jellyplay.core.model.seerr.SeerrPreferences
import com.raulshma.jellyplay.core.model.seerr.SeerrTvDetails
import com.raulshma.jellyplay.core.testfixtures.MainDispatcherRule
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.YearMonth
import org.junit.Rule
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class CalendarMultiViewTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @Test
    fun combinableFilters_respectOrAndAndExcludeSemantics() {
        val watchedFavorite = ArrCalendarItem(
            tmdbId = 1,
            title = "Watched Fav",
            mediaType = ArrMediaType.MOVIE,
            monitored = true,
            hasFile = true,
        )
        val watchlistUnwatched = ArrCalendarItem(
            tmdbId = 2,
            title = "Watchlist Only",
            mediaType = ArrMediaType.MOVIE,
            monitored = true,
            hasFile = false,
        )
        val unmonitoredSeries = ArrCalendarItem(
            tmdbId = 3,
            title = "Unmonitored Show",
            mediaType = ArrMediaType.SERIES,
            monitored = false,
            hasFile = false,
        )
        val flags = mapOf(
            watchedFavorite.rowKey() to CalendarItemFlags(isWatchlist = true, isWatched = true, isInLibrary = true),
            watchlistUnwatched.rowKey() to CalendarItemFlags(isWatchlist = true, isWatched = false),
            unmonitoredSeries.rowKey() to CalendarItemFlags(isRequested = true),
        )

        // OR: WATCHLIST or REQUESTED includes all 3
        val orState = CalendarFilterState(
            matchMode = CalendarFilterMatchMode.OR,
            tagRules = mapOf(
                CalendarFilterTag.WATCHLIST to CalendarTagRule.INCLUDE,
                CalendarFilterTag.REQUESTED to CalendarTagRule.INCLUDE,
            ),
        )
        assertTrue(matchesCalendarFilters(watchedFavorite, flags.getValue(watchedFavorite.rowKey()), CalendarFilter.ALL, orState))
        assertTrue(matchesCalendarFilters(watchlistUnwatched, flags.getValue(watchlistUnwatched.rowKey()), CalendarFilter.ALL, orState))
        assertTrue(matchesCalendarFilters(unmonitoredSeries, flags.getValue(unmonitoredSeries.rowKey()), CalendarFilter.ALL, orState))

        // AND: WATCHLIST + NOT WATCHED excludes watchedFavorite and unmonitoredSeries
        val andNotState = CalendarFilterState(
            matchMode = CalendarFilterMatchMode.AND,
            tagRules = mapOf(
                CalendarFilterTag.WATCHLIST to CalendarTagRule.INCLUDE,
                CalendarFilterTag.WATCHED to CalendarTagRule.EXCLUDE,
            ),
        )
        assertFalse(matchesCalendarFilters(watchedFavorite, flags.getValue(watchedFavorite.rowKey()), CalendarFilter.ALL, andNotState))
        assertTrue(matchesCalendarFilters(watchlistUnwatched, flags.getValue(watchlistUnwatched.rowKey()), CalendarFilter.ALL, andNotState))
        assertFalse(matchesCalendarFilters(unmonitoredSeries, flags.getValue(unmonitoredSeries.rowKey()), CalendarFilter.ALL, andNotState))

        // Global includeUnmonitored = false drops unmonitored item
        assertFalse(
            matchesCalendarFilters(
                unmonitoredSeries,
                flags.getValue(unmonitoredSeries.rowKey()),
                CalendarFilter.ALL,
                CalendarFilterState(),
                includeUnmonitored = false,
            ),
        )
    }

    @Test
    fun calendarFlagsIndex_matchesByTmdbTvdbAndNormalizedTitle() {
        val index = CalendarFlagsIndex(
            watchlistTmdbIds = setOf(100),
            watchedTvdbIds = setOf(200),
            inLibraryTitleKeys = setOf(CalendarFlagsIndex.mediaTitleMatchKey(MediaType.MOVIE, "Dune (2024)")!!),
            requestedTmdbIds = setOf(300),
        )
        val movieByTmdb = ArrCalendarItem(tmdbId = 100, title = "Any", mediaType = ArrMediaType.MOVIE)
        val seriesByTvdb = ArrCalendarItem(tvdbId = 200, title = "Show", mediaType = ArrMediaType.SERIES)
        val movieByTitle = ArrCalendarItem(tmdbId = 300, title = "Dune", mediaType = ArrMediaType.MOVIE)

        assertTrue(index.resolve(movieByTmdb).isWatchlist)
        assertTrue(index.resolve(seriesByTvdb).isWatched)
        val duneFlags = index.resolve(movieByTitle)
        assertTrue(duneFlags.isInLibrary)
        assertTrue(duneFlags.isRequested)
    }

    @Test
    fun weekAndMonthGridMath_alignToFirstDayOfWeek() {
        val anchor = LocalDate(2026, 7, 15) // Wednesday
        assertEquals(
            LocalDate(2026, 7, 13) to LocalDate(2026, 7, 19),
            weekWindow(anchor, CalendarFirstDayOfWeek.MONDAY),
        )
        assertEquals(
            LocalDate(2026, 7, 12) to LocalDate(2026, 7, 18),
            weekWindow(anchor, CalendarFirstDayOfWeek.SUNDAY),
        )
        assertEquals(
            LocalDate(2026, 7, 11) to LocalDate(2026, 7, 17),
            weekWindow(anchor, CalendarFirstDayOfWeek.SATURDAY),
        )

        // July 2026 starts on Wednesday (index 2 if Monday=0).
        val monGrid = monthGridCells(YearMonth(2026, 7), CalendarFirstDayOfWeek.MONDAY)
        assertEquals(0, monGrid.size % 7)
        assertNull(monGrid[0])
        assertNull(monGrid[1])
        assertEquals(LocalDate(2026, 7, 1), monGrid[2])

        val sunOrder = orderedWeekdays(CalendarFirstDayOfWeek.SUNDAY)
        assertEquals(DayOfWeek.SUNDAY, sunOrder.first())
    }

    @Test
    fun airTimeAndAgendaWindowFormatDeterministically() {
        assertEquals(
            LocalDate(2026, 7, 1) to LocalDate(2026, 7, 30),
            agendaWindow(LocalDate(2026, 7, 1)),
        )
        assertNull(formatAirTimeLabel("2026-07-14", use24h = false, timeZone = TimeZone.UTC))
        assertEquals("8:30 PM", formatAirTimeLabel("2026-07-14T20:30:00Z", use24h = false, timeZone = TimeZone.UTC))
        assertEquals("20:30", formatAirTimeLabel("2026-07-14T20:30:00Z", use24h = true, timeZone = TimeZone.UTC))
        assertEquals("12:05 AM", formatAirTimeLabel("2026-07-14T00:05:00Z", use24h = false, timeZone = TimeZone.UTC))
    }

    @Test
    fun viewModel_switchesViewsPresentationsFiltersAndCallsUnmonitoredRefresher() = runTest {
        val arr = mockk<ArrRepository>(
            moreInterfaces = arrayOf(ArrCalendarUnmonitoredRefresher::class),
        )
        every { arr.calendar(any(), any()) } returns MutableStateFlow(emptyList())
        coEvery { arr.refreshCalendar(any(), any()) } returns Result.success(Unit)
        coEvery { (arr as ArrCalendarUnmonitoredRefresher).refreshCalendar(any(), any(), any()) } returns Result.success(Unit)
        coEvery { arr.resolveServers() } returns Result.success(ArrServiceSummary())

        val seerr = mockk<SeerrRepository>(relaxed = true)
        every { seerr.preferences } returns MutableStateFlow(SeerrPreferences())
        coEvery { seerr.getMovieDetails(10) } returns Result.success(SeerrMovieDetails(id = 10, backdropPath = "/bd.jpg"))
        coEvery { seerr.getTvDetails(any()) } returns Result.success(SeerrTvDetails(id = 1))

        val vm = UpcomingCalendarViewModel(arr, seerr)
        advanceUntilIdle()

        coVerify(atLeast = 1) {
            (arr as ArrCalendarUnmonitoredRefresher).refreshCalendar(any(), any(), true)
        }

        vm.setPresentationMode(CalendarPresentationMode.BACKDROP)
        assertEquals(CalendarPresentationMode.BACKDROP, vm.state.value.presentationMode)

        vm.setUse24hTime(true)
        assertTrue(vm.state.value.use24hTime)

        vm.setFirstDayOfWeek(CalendarFirstDayOfWeek.SUNDAY)
        assertEquals(CalendarFirstDayOfWeek.SUNDAY, vm.state.value.firstDayOfWeek)

        vm.cycleFilterTag(CalendarFilterTag.WATCHLIST)
        assertEquals(CalendarTagRule.INCLUDE, vm.state.value.filterState.ruleFor(CalendarFilterTag.WATCHLIST))
        vm.cycleFilterTag(CalendarFilterTag.WATCHLIST)
        assertEquals(CalendarTagRule.EXCLUDE, vm.state.value.filterState.ruleFor(CalendarFilterTag.WATCHLIST))
        vm.toggleFilterMatchMode()
        assertEquals(CalendarFilterMatchMode.AND, vm.state.value.filterState.matchMode)
        vm.clearAdvancedFilters()
        assertFalse(vm.state.value.filterState.hasActiveRules)

        vm.setViewMode(CalendarViewMode.AGENDA)
        advanceUntilIdle()
        assertEquals(CalendarViewMode.AGENDA, vm.state.value.viewMode)
        coVerify(atLeast = 1) {
            (arr as ArrCalendarUnmonitoredRefresher).refreshCalendar(
                vm.state.value.selectedDate,
                agendaWindow(vm.state.value.selectedDate).second,
                true,
            )
        }

        vm.setIncludeUnmonitored(false)
        advanceUntilIdle()
        assertFalse(vm.state.value.includeUnmonitored)
        coVerify(atLeast = 1) {
            (arr as ArrCalendarUnmonitoredRefresher).refreshCalendar(any(), any(), false)
        }
    }
}

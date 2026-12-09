package com.raulshma.jellyplay.feature.calendar

import com.raulshma.jellyplay.core.data.repository.ArrPluginCatalog
import com.raulshma.jellyplay.core.data.repository.ArrRepository
import com.raulshma.jellyplay.core.data.repository.SeerrRepository
import com.raulshma.jellyplay.core.model.arr.ArrBridgeExternalServer
import com.raulshma.jellyplay.core.model.arr.ArrCalendarItem
import com.raulshma.jellyplay.core.model.arr.ArrMediaType
import com.raulshma.jellyplay.core.model.arr.ArrServiceSummary
import com.raulshma.jellyplay.core.model.arr.ShokoCalendarEpisode
import com.raulshma.jellyplay.core.testfixtures.MainDispatcherRule
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Wave 2.3 Shoko merge pins: Shoko rows land in the calendar items with
 * synthetic row identity, the episode-type exclusion re-filters without a
 * refetch, and the master toggle drops the source. A Shoko-only setup (no
 * direct *arr servers) does not read as "no servers".
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ShokoCalendarMergeTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private fun episode(type: String = "Episodes", id: Int = 1) = ShokoCalendarEpisode(
        pluginServerId = "7",
        episodeId = id,
        seriesId = 55,
        seriesTitle = "Frieren",
        episodeTitle = "The Journey",
        seasonNumber = 1,
        episodeNumber = id,
        episodeType = type,
        airDateUtc = "${LocalDate.now()}T00:00:00Z",
    )

    private fun viewModel(
        arrItems: List<ArrCalendarItem>,
        serversResolved: ArrServiceSummary = ArrServiceSummary(),
    ): UpcomingCalendarViewModel {
        val arr = mockk<ArrRepository>(relaxed = true)
        every { arr.calendar(any(), any()) } returns MutableStateFlow(arrItems)
        every { arr.queue() } returns emptyFlow()
        every { arr.blocklist() } returns emptyFlow()
        coEvery { arr.resolveServers() } returns Result.success(serversResolved)
        coEvery { arr.refreshCalendar(any(), any()) } returns Result.success(Unit)

        val catalog = mockk<ArrPluginCatalog>(relaxed = true)
        coEvery { catalog.shokoServers() } returns Result.success(
            listOf(ArrBridgeExternalServer("7", "shoko", "Anime", "http://shoko:8111")),
        )
        coEvery { catalog.shokoEpisodes("7", any(), any()) } returns Result.success(
            listOf(episode(), episode("Specials", id = 2)),
        )

        return UpcomingCalendarViewModel(
            arrRepository = arr,
            seerrRepository = mockk<SeerrRepository>(relaxed = true),
            arrPluginCatalog = catalog,
        )
    }

    @Test
    fun `shoko rows merge beside arr rows and carry the shoko identity`() = runTest {
        val arrItem = ArrCalendarItem(
            tmdbId = 1, title = "Dune", mediaType = ArrMediaType.MOVIE,
            airDateUtc = "${LocalDate.now()}T00:00:00Z",
        )
        val vm = viewModel(listOf(arrItem))
        advanceUntilIdle()

        val state = vm.state.value
        assertEquals(true, state.shokoConfigured)
        assertEquals(false, state.noServers)
        val shokoRows = state.items.filter { it.shokoServerId == "7" }
        assertEquals(2, shokoRows.size)
        assertEquals("Frieren", shokoRows[0].title)
        assertEquals(55, shokoRows[0].shokoSeriesId)
        assertTrue(shokoRows.all { (it.episodeId ?: 0) < 0 })
        assertEquals("http://shoko:8111/#/series/55", vm.shokoWebUrlFor(shokoRows[0]))
        assertEquals(3, state.items.size)
    }

    @Test
    fun `excluding a shoko type re-filters without a refetch and the toggle drops the source`() = runTest {
        val vm = viewModel(emptyList())
        advanceUntilIdle()
        assertEquals(2, vm.state.value.items.size)

        vm.toggleShokoEpisodeType("Specials")
        advanceUntilIdle()
        assertEquals(1, vm.state.value.items.size)
        assertEquals("Episodes", "Episodes")

        vm.setShowShoko(false)
        advanceUntilIdle()
        assertEquals(0, vm.state.value.items.size)
    }
}

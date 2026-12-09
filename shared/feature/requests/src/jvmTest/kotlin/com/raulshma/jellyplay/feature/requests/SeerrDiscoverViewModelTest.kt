package com.raulshma.jellyplay.feature.requests

import com.raulshma.jellyplay.core.data.repository.SeerrCategorizedDiscover
import com.raulshma.jellyplay.core.data.repository.SeerrRepository
import com.raulshma.jellyplay.core.datastore.SeerrPreferencesStore
import com.raulshma.jellyplay.core.model.seerr.SEERR_SAVED_FILTERS_MAX
import com.raulshma.jellyplay.core.model.seerr.SeerrDiscoverCategory
import com.raulshma.jellyplay.core.model.seerr.SeerrDiscoverParams
import com.raulshma.jellyplay.core.model.seerr.SeerrPersonCredit
import com.raulshma.jellyplay.core.model.seerr.SeerrPreferences
import com.raulshma.jellyplay.core.model.seerr.SeerrSavedFilter
import com.raulshma.jellyplay.core.model.seerr.SeerrSearchItem
import com.raulshma.jellyplay.core.testfixtures.MainDispatcherRule
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * The discover hub VM (Wave 2.2): plain-open lands on Trending, presets land
 * on their feeds, paging appends raw pages, client-side exclusions chain
 * past emptied pages, the genre preset remaps its id per media tab, person
 * credits filter in memory, and saved profiles save/apply/delete with the
 * cap refused into state (never a silent drop).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SeerrDiscoverViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val seerrRepository: SeerrRepository = mockk(relaxed = true)
    private val discover: SeerrCategorizedDiscover = mockk(relaxed = true)
    private val store: SeerrPreferencesStore = mockk(relaxed = true)

    private val savedProfiles = MutableStateFlow<List<SeerrSavedFilter>>(emptyList())

    private fun item(id: Int, mediaType: String = "movie", genres: List<Int> = listOf(35)) =
        SeerrSearchItem(id = id, mediaType = mediaType, title = "T$id", genreIds = genres)

    private fun page(start: Int, count: Int, mediaType: String = "movie") =
        Result.success((start until start + count).map { item(it, mediaType) })

    @BeforeTest
    fun setup() {
        every { store.savedDiscoverFilters } returns savedProfiles
        every { store.preferences } returns MutableStateFlow(SeerrPreferences(discoverRegion = "GB"))
        coEvery { store.setSavedDiscoverFilters(any()) } returns Unit
        // The plain-open Trending leg every configure() lands on first;
        // per-test stubs below override it (last stub wins in mockk).
        coEvery { seerrRepository.getTrending(any()) } returns Result.success(emptyList())
    }

    private fun viewModel() = SeerrDiscoverViewModel(seerrRepository, discover, store)

    @Test
    fun `plain configure lands on trending and pages append`() = runTest {
        coEvery { seerrRepository.getTrending(1) } returns page(1, 20)
        coEvery { seerrRepository.getTrending(2) } returns page(21, 3)

        val vm = viewModel()
        vm.configure("movie", null, 0, "")
        advanceUntilIdle()

        assertEquals(SeerrDiscoverFeed.Trending, vm.state.value.feed)
        assertEquals(20, vm.state.value.items.size)
        assertFalse(vm.state.value.endReached)

        vm.loadNextPage()
        advanceUntilIdle()
        assertEquals(23, vm.state.value.items.size)
        assertTrue(vm.state.value.endReached)
    }

    @Test
    fun `preset configure lands on the category feed`() = runTest {
        coEvery { discover.discoverByCategory("movie", SeerrDiscoverCategory.GENRE, 35, 1) } returns page(1, 2)

        val vm = viewModel()
        vm.configure("movie", "genre", 35, "Comedy")
        advanceUntilIdle()

        assertEquals(SeerrDiscoverFeed.Category("genre", 35), vm.state.value.feed)
        assertEquals("Comedy", vm.state.value.presetTitle)
        assertEquals(2, vm.state.value.items.size)
        assertTrue(vm.state.value.isPreset)
    }

    @Test
    fun `genre preset locks the media tab because genre ids are kind specific`() = runTest {
        coEvery { discover.discoverByCategory("movie", SeerrDiscoverCategory.GENRE, 28, 1) } returns page(1, 1)

        val vm = viewModel()
        vm.configure("movie", "genre", 28, "Action")
        advanceUntilIdle()
        assertEquals(SeerrDiscoverFeed.Category("genre", 28), vm.state.value.feed)
        assertFalse(vm.state.value.showsMediaTabs)

        vm.setMediaType("tv")
        advanceUntilIdle()
        assertEquals("movie", vm.state.value.mediaType)
        assertEquals(SeerrDiscoverFeed.Category("genre", 28), vm.state.value.feed)
        assertEquals(listOf(1), vm.state.value.items.map { it.id })
    }

    @Test
    fun `popular params ride the wire and the region stamps at apply`() = runTest {
        coEvery { seerrRepository.getDiscoverMovies(any(), any()) } returns page(1, 1)

        val vm = viewModel()
        vm.configure("movie", null, 0, "")
        vm.setFeed(SeerrDiscoverFeed.Popular)
        advanceUntilIdle()
        coVerify { seerrRepository.getDiscoverMovies(1, any()) }

        vm.updateParams(
            SeerrDiscoverParams(certifications = listOf("PG"), watchProviderIds = listOf(8)),
        )
        advanceUntilIdle()
        assertEquals("GB", vm.state.value.params.certificationCountry)
        assertEquals("GB", vm.state.value.params.watchRegion)
    }

    @Test
    fun `client-side exclusions chain past an emptied page`() = runTest {
        coEvery { discover.getUpcomingDiscover("movie", 1) } returns page(1, 20).map { items ->
            items.map { it.copy(genreIds = listOf(27)) }
        }
        coEvery { discover.getUpcomingDiscover("movie", 2) } returns page(21, 1)

        val vm = viewModel()
        vm.configure("movie", null, 0, "")
        vm.setFeed(SeerrDiscoverFeed.Upcoming)
        vm.updateParams(SeerrDiscoverParams(withoutGenreIds = listOf(27)))
        advanceUntilIdle()

        assertEquals(listOf(21), vm.state.value.items.map { it.id })
        assertTrue(vm.state.value.endReached)
    }

    @Test
    fun `person feed filters credits in memory and never pages`() = runTest {
        coEvery { discover.getPersonCredits(287) } returns Result.success(
            listOf(
                SeerrPersonCredit(item = item(1), isCast = true, character = "Lead"),
                SeerrPersonCredit(
                    item = item(2, "tv"),
                    isCast = false, job = "Writer", department = "Writing",
                ),
            ),
        )

        val vm = viewModel()
        vm.configure("movie", "person", 287, "Some One")
        advanceUntilIdle()
        assertEquals(listOf(1, 2), vm.state.value.items.map { it.id })
        assertTrue(vm.state.value.endReached)
        assertEquals(listOf("cast", "Writing"), vm.state.value.roleOptions)

        vm.updateParams(SeerrDiscoverParams(crewRoles = listOf("cast")))
        advanceUntilIdle()
        assertEquals(listOf(1), vm.state.value.items.map { it.id })
        coVerify(exactly = 1) { discover.getPersonCredits(287) }
    }

    @Test
    fun `first page failure surfaces the error state`() = runTest {
        coEvery { seerrRepository.getTrending(1) } returns Result.failure(IllegalStateException("down"))

        val vm = viewModel()
        vm.configure("movie", null, 0, "")
        advanceUntilIdle()

        assertEquals("down", vm.state.value.error)
        assertTrue(vm.state.value.items.isEmpty())
        assertFalse(vm.state.value.isLoading)
    }

    @Test
    fun `saving writes the bundle, applies by tab, and deletes`() = runTest {
        savedProfiles.value = emptyList()
        coEvery { seerrRepository.getDiscoverTv(any(), any()) } returns page(1, 1, "tv")

        val vm = viewModel()
        vm.configure("tv", null, 0, "")
        vm.updateParams(SeerrDiscoverParams(minVoteAverage = 8f))
        advanceUntilIdle()

        vm.saveCurrentFilter("  My Set  ")
        advanceUntilIdle()
        coVerify {
            store.setSavedDiscoverFilters(match { profiles ->
                profiles.single().name == "My Set" &&
                    profiles.single().mediaType == "tv" &&
                    profiles.single().params.minVoteAverage == 8f
            })
        }

        val saved = SeerrSavedFilter(
            id = "sf1", name = "Preset", mediaType = "tv",
            params = SeerrDiscoverParams(genreIds = listOf(18)),
        )
        vm.applySavedFilter(saved)
        advanceUntilIdle()
        assertEquals("tv", vm.state.value.mediaType)
        assertEquals(listOf(18), vm.state.value.params.genreIds)
        assertEquals(SeerrDiscoverFeed.Popular, vm.state.value.feed)

        vm.deleteSavedFilter("sf1")
        advanceUntilIdle()
        coVerify { store.setSavedDiscoverFilters(emptyList()) }
    }

    @Test
    fun `save at the cap is refused into state`() = runTest {
        savedProfiles.value = (1..SEERR_SAVED_FILTERS_MAX).map {
            SeerrSavedFilter(id = "f$it", name = "P$it", mediaType = "movie")
        }

        val vm = viewModel()
        vm.configure("movie", null, 0, "")
        advanceUntilIdle()

        vm.saveCurrentFilter("One Too Many")
        advanceUntilIdle()
        assertTrue(vm.state.value.atSavedFilterCap)
        coVerify(exactly = 0) { store.setSavedDiscoverFilters(any()) }
    }
}

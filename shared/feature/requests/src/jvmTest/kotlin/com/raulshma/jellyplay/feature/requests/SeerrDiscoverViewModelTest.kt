package com.raulshma.jellyplay.feature.requests

import com.raulshma.jellyplay.core.concurrency.RefreshEpoch
import com.raulshma.jellyplay.core.data.repository.SeerrCategorizedDiscover
import com.raulshma.jellyplay.core.data.repository.SeerrRepository
import com.raulshma.jellyplay.core.datastore.SeerrPreferencesStore
import com.raulshma.jellyplay.core.model.seerr.SEERR_SAVED_FILTERS_MAX
import com.raulshma.jellyplay.core.model.seerr.SeerrCertificationOption
import com.raulshma.jellyplay.core.model.seerr.SeerrDiscoverCategory
import com.raulshma.jellyplay.core.model.seerr.SeerrDiscoverParams
import com.raulshma.jellyplay.core.model.seerr.SeerrKeywordRef
import com.raulshma.jellyplay.core.model.seerr.SeerrLanguageOption
import com.raulshma.jellyplay.core.model.seerr.SeerrPersonCredit
import com.raulshma.jellyplay.core.model.seerr.SeerrPreferences
import com.raulshma.jellyplay.core.model.seerr.SeerrSavedFilter
import com.raulshma.jellyplay.core.model.seerr.SeerrSearchItem
import com.raulshma.jellyplay.core.model.seerr.SeerrWatchProviderOption
import com.raulshma.jellyplay.core.testfixtures.MainDispatcherRule
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * The discover hub VM: plain-open lands on Trending, presets land
 * on their feeds, paging appends raw pages, client-side exclusions chain
 * past emptied pages, the genre preset remaps its id per media tab, person
 * credits filter in memory, and saved profiles save/apply/delete with the
 * cap refused into state (never a silent drop). The U2 pins: a superseded
 * append landing neither appends nor commits the page counter
 * ([RefreshEpoch]), the append guard suppresses a double-fire, the keyword
 * typeahead debounces a keystroke burst and a slow earlier read never
 * overwrites newer results (blank clears), and filter options load once
 * per kind behind tracked in-flight jobs.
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

    // ── epoch-guarded paging (RefreshEpoch + PageAppender guard) ───────────

    @Test
    fun `superseded append landing does not append or advance paging`() =
        runTest(mainDispatcherRule.testDispatcher) {
            coEvery { seerrRepository.getTrending(1) } returns page(1, 20)
            val gate = CompletableDeferred<Unit>()
            coEvery { seerrRepository.getTrending(2) } coAnswers {
                gate.await()
                page(21, 3)
            }
            // A stale page-commit would fetch this instead of page 2 below.
            coEvery { seerrRepository.getTrending(3) } returns page(91, 1)

            val vm = viewModel()
            vm.configure("movie", null, 0, "")
            advanceUntilIdle()
            assertEquals((1..20).toList(), vm.state.value.items.map { it.id })

            vm.loadNextPage()
            advanceUntilIdle() // the append is parked on the page-2 gate
            assertTrue(vm.state.value.isLoadingMore)

            vm.refresh() // bumps the RefreshEpoch and reloads page 1
            advanceUntilIdle()
            assertEquals((1..20).toList(), vm.state.value.items.map { it.id })

            gate.complete(Unit)
            advanceUntilIdle()
            assertEquals(
                (1..20).toList(),
                vm.state.value.items.map { it.id },
                "the superseded append must not land over the reload",
            )
            assertFalse(vm.state.value.endReached)
            assertFalse(vm.state.value.isLoadingMore)

            // The stale landing committed no page counter: paging re-reads page 2.
            vm.loadNextPage()
            advanceUntilIdle()
            assertEquals((1..23).toList(), vm.state.value.items.map { it.id })
            assertTrue(vm.state.value.endReached)
        }

    @Test
    fun `loadNextPage while an append is in flight is suppressed`() =
        runTest(mainDispatcherRule.testDispatcher) {
            coEvery { seerrRepository.getTrending(1) } returns page(1, 20)
            val gate = CompletableDeferred<Unit>()
            coEvery { seerrRepository.getTrending(2) } coAnswers {
                gate.await()
                page(21, 3)
            }

            val vm = viewModel()
            vm.configure("movie", null, 0, "")
            advanceUntilIdle()

            vm.loadNextPage()
            advanceUntilIdle() // append parked in flight
            vm.loadNextPage()
            vm.loadNextPage()
            advanceUntilIdle()
            coVerify(exactly = 1) { seerrRepository.getTrending(2) }

            gate.complete(Unit)
            advanceUntilIdle()
            assertEquals((1..23).toList(), vm.state.value.items.map { it.id })
        }

    // ── keyword typeahead (tracked-job debounce + supersession) ────────────

    @Test
    fun `keyword search is debounced and coalesces a keystroke burst into one query`() =
        runTest(mainDispatcherRule.testDispatcher) {
            coEvery { discover.searchKeywords(any()) } coAnswers {
                val query = firstArg<String>()
                Result.success(listOf(SeerrKeywordRef(id = query.length, name = query)))
            }

            val vm = viewModel()
            vm.configure("movie", null, 0, "")
            advanceUntilIdle()

            vm.searchKeywords("a")
            vm.searchKeywords("al")
            vm.searchKeywords("alien")
            advanceTimeBy(299)
            coVerify(exactly = 0) { discover.searchKeywords(any()) }

            advanceUntilIdle()
            coVerify(exactly = 1) { discover.searchKeywords("alien") }
            assertEquals(
                listOf(SeerrKeywordRef(id = 5, name = "alien")),
                vm.state.value.keywordResults,
            )
        }

    @Test
    fun `slow earlier keyword search never overwrites newer results`() =
        runTest(mainDispatcherRule.testDispatcher) {
            val gate = CompletableDeferred<Unit>()
            coEvery { discover.searchKeywords("slow") } coAnswers {
                try {
                    gate.await()
                } catch (cancelled: CancellationException) {
                    // A repository that swallows cancellation into a Result:
                    // only the search epoch keeps this landing stale.
                }
                Result.success(listOf(SeerrKeywordRef(id = 1, name = "slow")))
            }
            coEvery { discover.searchKeywords("fast") } returns
                Result.success(listOf(SeerrKeywordRef(id = 2, name = "fast")))

            val vm = viewModel()
            vm.configure("movie", null, 0, "")
            advanceUntilIdle()

            vm.searchKeywords("slow")
            advanceTimeBy(300) // the debounce elapses and the slow read fires
            runCurrent()
            assertTrue(vm.state.value.keywordResults.isEmpty(), "the slow read is parked in flight")

            vm.searchKeywords("fast") // supersedes: cancels the slow job, bumps the epoch
            advanceUntilIdle()
            assertEquals(
                listOf(SeerrKeywordRef(id = 2, name = "fast")),
                vm.state.value.keywordResults,
            )

            gate.complete(Unit)
            advanceUntilIdle()
            assertEquals(
                listOf(SeerrKeywordRef(id = 2, name = "fast")),
                vm.state.value.keywordResults,
                "a superseded slow landing must not overwrite the newer results",
            )
        }

    @Test
    fun `blank keyword query clears results and cancels the pending search`() =
        runTest(mainDispatcherRule.testDispatcher) {
            coEvery { discover.searchKeywords("alien") } returns
                Result.success(listOf(SeerrKeywordRef(id = 1, name = "alien")))
            coEvery { discover.searchKeywords("dune") } returns
                Result.success(listOf(SeerrKeywordRef(id = 2, name = "dune")))

            val vm = viewModel()
            vm.configure("movie", null, 0, "")
            advanceUntilIdle()

            vm.searchKeywords("alien")
            advanceUntilIdle()
            assertEquals(
                listOf(SeerrKeywordRef(id = 1, name = "alien")),
                vm.state.value.keywordResults,
            )

            vm.searchKeywords("")
            assertTrue(vm.state.value.keywordResults.isEmpty(), "a blank query clears immediately")

            vm.searchKeywords("dune")
            vm.searchKeywords("   ")
            advanceUntilIdle()
            coVerify(exactly = 0) { discover.searchKeywords("dune") }
            assertTrue(vm.state.value.keywordResults.isEmpty())
        }

    // ── filter options (tracked in-flight jobs) ────────────────────────────

    @Test
    fun `ensureFilterOptions issues each option load once while in flight and after landing`() =
        runTest(mainDispatcherRule.testDispatcher) {
            val gate = CompletableDeferred<Unit>()
            coEvery { discover.getDiscoverLanguages() } returns
                Result.success(listOf(SeerrLanguageOption(iso = "en", name = "English")))
            coEvery { discover.getCertifications("movie", "GB") } coAnswers {
                gate.await()
                Result.success(listOf(SeerrCertificationOption(certification = "PG")))
            }
            coEvery { discover.getWatchProviderOptions("movie", "GB") } returns
                Result.success(listOf(SeerrWatchProviderOption(id = 8, name = "Netflix")))

            val vm = viewModel()
            vm.configure("movie", null, 0, "")
            advanceUntilIdle()

            vm.ensureFilterOptions()
            vm.ensureFilterOptions()
            advanceUntilIdle() // languages + providers land; certifications stay parked
            coVerify(exactly = 1) { discover.getDiscoverLanguages() }
            coVerify(exactly = 1) { discover.getCertifications("movie", "GB") }
            coVerify(exactly = 1) { discover.getWatchProviderOptions("movie", "GB") }
            assertEquals(
                listOf(SeerrLanguageOption(iso = "en", name = "English")),
                vm.state.value.languageOptions,
            )
            assertEquals(
                listOf(SeerrWatchProviderOption(id = 8, name = "Netflix")),
                vm.state.value.watchProviderOptions,
            )

            gate.complete(Unit)
            advanceUntilIdle()
            assertEquals(
                listOf(SeerrCertificationOption(certification = "PG")),
                vm.state.value.certificationOptions,
            )

            vm.ensureFilterOptions()
            advanceUntilIdle()
            coVerify(exactly = 1) { discover.getDiscoverLanguages() }
            coVerify(exactly = 1) { discover.getCertifications("movie", "GB") }
            coVerify(exactly = 1) { discover.getWatchProviderOptions("movie", "GB") }
        }

    @Test
    fun `ensureFilterOptions retries a failed load of each kind on the next call`() =
        runTest(mainDispatcherRule.testDispatcher) {
            var languageAttempts = 0
            var certificationAttempts = 0
            var watchProviderAttempts = 0
            coEvery { discover.getDiscoverLanguages() } coAnswers {
                languageAttempts++
                if (languageAttempts == 1) {
                    Result.failure(IllegalStateException("boom languages"))
                } else {
                    Result.success(listOf(SeerrLanguageOption(iso = "en", name = "English")))
                }
            }
            coEvery { discover.getCertifications("movie", "GB") } coAnswers {
                certificationAttempts++
                if (certificationAttempts == 1) {
                    Result.failure(IllegalStateException("boom certifications"))
                } else {
                    Result.success(listOf(SeerrCertificationOption(certification = "PG")))
                }
            }
            coEvery { discover.getWatchProviderOptions("movie", "GB") } coAnswers {
                watchProviderAttempts++
                if (watchProviderAttempts == 1) {
                    Result.failure(IllegalStateException("boom watch providers"))
                } else {
                    Result.success(listOf(SeerrWatchProviderOption(id = 8, name = "Netflix")))
                }
            }

            val vm = viewModel()
            vm.configure("movie", null, 0, "")
            advanceUntilIdle()

            // First open: every kind fails, nothing lands, nothing is
            // marked loaded.
            vm.ensureFilterOptions()
            advanceUntilIdle()
            coVerify(exactly = 1) { discover.getDiscoverLanguages() }
            coVerify(exactly = 1) { discover.getCertifications("movie", "GB") }
            coVerify(exactly = 1) { discover.getWatchProviderOptions("movie", "GB") }
            assertTrue(vm.state.value.languageOptions.isEmpty())
            assertTrue(vm.state.value.certificationOptions.isEmpty())
            assertTrue(vm.state.value.watchProviderOptions.isEmpty())

            // Next open: each failed kind re-issues its fetch (per-kind
            // retry, not a sheet-lifetime latch) and the successes land.
            vm.ensureFilterOptions()
            advanceUntilIdle()
            coVerify(exactly = 2) { discover.getDiscoverLanguages() }
            coVerify(exactly = 2) { discover.getCertifications("movie", "GB") }
            coVerify(exactly = 2) { discover.getWatchProviderOptions("movie", "GB") }
            assertEquals(
                listOf(SeerrLanguageOption(iso = "en", name = "English")),
                vm.state.value.languageOptions,
            )
            assertEquals(
                listOf(SeerrCertificationOption(certification = "PG")),
                vm.state.value.certificationOptions,
            )
            assertEquals(
                listOf(SeerrWatchProviderOption(id = 8, name = "Netflix")),
                vm.state.value.watchProviderOptions,
            )

            // Once landed, a further open stays idempotent (no retry storm).
            vm.ensureFilterOptions()
            advanceUntilIdle()
            coVerify(exactly = 2) { discover.getDiscoverLanguages() }
            coVerify(exactly = 2) { discover.getCertifications("movie", "GB") }
            coVerify(exactly = 2) { discover.getWatchProviderOptions("movie", "GB") }
        }
}

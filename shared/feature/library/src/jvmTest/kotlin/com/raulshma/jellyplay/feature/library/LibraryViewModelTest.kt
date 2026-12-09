@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)

package com.raulshma.jellyplay.feature.library

import androidx.paging.LoadState
import androidx.paging.LoadStates
import androidx.paging.PagingData
import androidx.paging.PagingDataEvent
import androidx.paging.PagingDataPresenter
import com.raulshma.jellyplay.core.data.download.DownloadOutcomeMessenger
import com.raulshma.jellyplay.core.data.download.DownloadRequestResult
import com.raulshma.jellyplay.core.data.repository.MediaCatalogueEnrichments
import com.raulshma.jellyplay.core.data.repository.LibraryFeed
import com.raulshma.jellyplay.core.data.repository.UserDataChanges
import com.raulshma.jellyplay.core.data.repository.UserDataMutator
import com.raulshma.jellyplay.core.data.util.ArtworkUrls
import com.raulshma.jellyplay.core.data.util.ImageUrlProvider
import com.raulshma.jellyplay.core.data.util.PhotoFolderPrefetcher
import com.raulshma.jellyplay.core.testfixtures.MainDispatcherRule
import com.raulshma.jellyplay.feature.library.generated.resources.data_download_started
import com.raulshma.jellyplay.core.datastore.library.LibrarySlice
import com.raulshma.jellyplay.core.datastore.library.LibraryStore
import com.raulshma.jellyplay.core.model.GroupBy
import com.raulshma.jellyplay.core.model.LibraryFilters
import com.raulshma.jellyplay.core.model.LibraryFolder
import com.raulshma.jellyplay.core.model.LibrarySectionContext
import com.raulshma.jellyplay.core.model.LibraryViewMode
import com.raulshma.jellyplay.core.model.MediaItem
import com.raulshma.jellyplay.core.model.MediaType
import com.raulshma.jellyplay.core.model.OfflineMediaItem
import com.raulshma.jellyplay.core.model.OfflineMode
import com.raulshma.jellyplay.core.model.SortOption
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import org.junit.Rule

class LibraryViewModelTest {

    // The browse-catalogue enrichments seam — the filter sheets' tag facet
    // reads this seam (off the wide repository surface); the fake records the
    // call count the tests pin.
    private val catalogueEnrichments = object : MediaCatalogueEnrichments {
        var tagsResult: Result<List<String>> = Result.success(emptyList())
        var tagsCalls: Int = 0
        override suspend fun getTags(parentId: String?): Result<List<String>> {
            tagsCalls++
            return tagsResult
        }
        override suspend fun getBoxSetsContaining(itemId: String) =
            Result.success(emptyList<com.raulshma.jellyplay.core.model.CollectionSummary>())
    }

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private lateinit var libraryFeed: LibraryFeed
    private lateinit var userDataChanges: UserDataChanges
    private lateinit var offlineRepository: com.raulshma.jellyplay.core.data.repository.OfflineRepository
    private lateinit var quickDownloadActions: com.raulshma.jellyplay.core.data.download.QuickDownloadActions
    private lateinit var offlineModeManager: com.raulshma.jellyplay.core.data.offline.OfflineModeManager
    private lateinit var userDataMutator: UserDataMutator
    private lateinit var imageUrlProvider: ImageUrlProvider
    private lateinit var photoFolderPrefetcher: PhotoFolderPrefetcher
    private lateinit var libraryStore: LibraryStore

    /** Real flow behind offlineModeManager.offlineMode — tests drive offline
     *  transitions by setting its value. */
    private val offlineModeFlow =
        MutableStateFlow(com.raulshma.jellyplay.core.model.OfflineMode.ONLINE)

    /** Driven by the deferred-refresh test; collected by the VM for its lifetime. */
    private val userDataEvents =
        kotlinx.coroutines.flow.MutableSharedFlow<com.raulshma.jellyplay.core.model.UserDataChange>(
            extraBufferCapacity = 16,
        )

    /** The catalog-structure half of the same deferred-refresh pairing (ADR-0022). */
    private val catalogChanges = FakeCatalogChanges()

    @BeforeTest
    fun setUp() {
        libraryFeed = mockk(relaxed = true)
        userDataChanges = mockk(relaxed = true)
        offlineRepository = mockk(relaxed = true)
        quickDownloadActions = mockk(relaxed = true)
        offlineModeManager = mockk(relaxed = true)
        userDataMutator = mockk(relaxed = true)
        imageUrlProvider = mockk(relaxed = true)
        photoFolderPrefetcher = mockk(relaxed = true)
        libraryStore = mockk(relaxed = true)

        every { imageUrlProvider.getImageUrl(any(), any()) } returns "https://example.com/image.jpg"
        every { libraryStore.library } returns MutableStateFlow(LibrarySlice())
        every { offlineModeManager.offlineMode } returns offlineModeFlow
        // The VM re-exposes this for quick-action download gating.
        every { quickDownloadActions.downloadedIds } returns MutableStateFlow(emptySet())
        // The VM folds download outcomes through downloadAndReport (the shared
        // cascade, with this host's series-sheet-prepresented routing); mirror
        // the real fold so the per-test download(item) stubs keep driving it.
        coEvery {
            quickDownloadActions.downloadAndReport(any(), any(), any(), any())
        } coAnswers {
            val onOpenDetail = secondArg<(String, Boolean) -> Unit>()
            val seriesOpensSheet = thirdArg<Boolean?>()
            val messenger = arg<DownloadOutcomeMessenger?>(3)
            when (val result = quickDownloadActions.download(firstArg())) {
                DownloadRequestResult.Started -> messenger?.downloadStarted()
                is DownloadRequestResult.SeriesSelectionRequired ->
                    if (seriesOpensSheet != null) onOpenDetail(result.seriesId, seriesOpensSheet)
                is DownloadRequestResult.NeedsDetailScreen -> onOpenDetail(result.itemId, false)
                is DownloadRequestResult.Failed -> messenger?.downloadStartFailed()
            }
        }

        // Stub the init-block repository calls with real Result/Flow values so
        // the relaxed mock's default Result mock doesn't ClassCast inside the
        // VM's loadFolders()/loadGenres()/loadTags() collectors. The matchers
        // must cover BOTH argument shapes the VM uses: the init block's cached
        // read (force = false) and refresh()'s force = true read — an
        // unmatched call falls through to the relaxed mock whose Result mock
        // ClassCasts inside the inline onSuccess/onFailure.
        coEvery { libraryFeed.getLibraryFolders(any()) } returns Result.success(emptyList<LibraryFolder>())
        coEvery { libraryFeed.getGenres(any(), any()) } returns Result.success(emptyList())
        catalogueEnrichments.tagsResult = Result.success(emptyList())
        // The deferred refresher collects this for the whole VM lifetime.
        every { userDataChanges.userDataChanges } returns userDataEvents
    }

    // Download-started/failed feedback posts through the shared (commonMain)
    // UserMessageBus — a plain bus instance by default; the download-routing
    // tests inject their own so they can collect the posted messages.
    private fun createViewModel(
        userMessageBus: com.raulshma.jellyplay.core.ui.message.UserMessageBus =
            com.raulshma.jellyplay.core.ui.message.UserMessageBus(),
    ): LibraryViewModel = LibraryViewModel(
        libraryFeed = libraryFeed,
        userDataChanges = userDataChanges,
        catalogChanges = catalogChanges,
        mediaCatalogueEnrichments = catalogueEnrichments,
        offlineRepository = offlineRepository,
        quickDownloadActions = quickDownloadActions,
        offlineModeManager = offlineModeManager,
        userMessageBus = userMessageBus,
        userDataMutator = userDataMutator,
        imageUrlProvider = imageUrlProvider,
        artworkUrls = ArtworkUrls.EMPTY,
        photoFolderPrefetcher = photoFolderPrefetcher,
        libraryStore = libraryStore,
        computeDispatcher = mainDispatcherRule.testDispatcher,
        discover = mockk(relaxed = true),
        requestSupport = mockk(relaxed = true),
        tmdbApiClient = mockk(relaxed = true),
    )

    /** Browser-state snapshot, the single source of truth post-refactor. */
    private fun LibraryViewModel.state() = browserState.value

    @Test
    fun `userData change while inactive defers the refresh to the next entry`() = runTest {
        val vm = createViewModel()
        advanceUntilIdle()
        // Only the init-block load so far.
        coVerify(exactly = 1) { libraryFeed.getLibraryFolders(any()) }

        // A write confirmed while the library screen is NOT resumed only
        // marks the grid stale.
        vm.deferredRefresher.onScreenActiveChanged(false)
        userDataEvents.emit(com.raulshma.jellyplay.core.model.UserDataChange("user-1", listOf("m1")))
        advanceUntilIdle()
        coVerify(exactly = 1) { libraryFeed.getLibraryFolders(any()) }

        // Re-entry regenerates the item pager only — watched/favorite flips
        // never change folders, so the deferred path skips refresh()'s
        // cache-bypassing folder/genre refetches (those serve manual
        // pull-to-refresh).
        vm.deferredRefresher.onScreenActiveChanged(true)
        advanceUntilIdle()
        coVerify(exactly = 1) { libraryFeed.getLibraryFolders(any()) }
    }

    @Test
    fun `a catalog write while inactive regenerates the item pager on the next entry`() = runTest {
        val idleStates = LoadStates(
            refresh = LoadState.NotLoading(endOfPaginationReached = false),
            prepend = LoadState.NotLoading(endOfPaginationReached = false),
            append = LoadState.NotLoading(endOfPaginationReached = false),
        )
        every {
            libraryFeed.getMediaItemsPaged(any(), any(), any(), any())
        } answers { flowOf(PagingData.from(emptyList<MediaItem>(), idleStates)) }

        val vm = createViewModel()
        backgroundScope.launch { vm.pagedItems.collect {} }
        advanceUntilIdle()
        verify(exactly = 1) { libraryFeed.getMediaItemsPaged(any(), any(), any(), any()) }

        // A playlist deleted from its detail screen while the library grid
        // is underneath only marks the pager stale …
        vm.deferredRefresher.onScreenActiveChanged(false)
        catalogChanges.write("/Items/pl-1")
        advanceUntilIdle()
        verify(exactly = 1) { libraryFeed.getMediaItemsPaged(any(), any(), any(), any()) }

        // … and popping back regenerates it, so the deleted row is gone.
        vm.deferredRefresher.onScreenActiveChanged(true)
        advanceUntilIdle()
        verify(exactly = 2) { libraryFeed.getMediaItemsPaged(any(), any(), any(), any()) }
    }

    @Test
    fun `configureSection scopes selectedFolder to parentId and pre-applies Date Added sort`() = runTest {
        val vm = createViewModel()
        vm.onEvent(LibraryUiEvent.ConfigureSection(
            LibrarySectionContext(
                title = "Latest Movies",
                parentId = "lib-movies",
                collectionType = "movies",
                sortBy = SortOption.DATE_ADDED.apiValue,
            )
        ))

        val state = vm.state()
        assertEquals("lib-movies", state.folder?.id)
        assertEquals("Latest Movies", state.title)
        assertEquals(SortOption.DATE_ADDED, state.filters.sortBy)
    }

    @Test
    fun `configureSection with null parentId leaves global scope and still applies sort`() = runTest {
        val vm = createViewModel()
        vm.onEvent(LibraryUiEvent.ConfigureSection(
            LibrarySectionContext(
                title = "Recently Added",
                parentId = null,
                sortBy = SortOption.DATE_ADDED.apiValue,
            )
        ))

        val state = vm.state()
        assertNull(state.folder)
        assertEquals(SortOption.DATE_ADDED, state.filters.sortBy)
    }

    @Test
    fun `configureSection for tvshows mirrors the default library view with no mediaType scoping`() = runTest {
        // "See All" from a home Latest row should mirror the default
        // library tab (top-level series), sorted by latest — NOT scope to flat
        // episodes. mediaTypes stays empty so pagedItems queries TOP_LEVEL items.
        val vm = createViewModel()
        vm.onEvent(LibraryUiEvent.ConfigureSection(
            LibrarySectionContext(
                title = "Latest Shows",
                parentId = "lib-tv",
                collectionType = "tvshows",
                sortBy = SortOption.DATE_ADDED.apiValue,
            )
        ))

        val state = vm.state()
        assertEquals(emptyList<MediaType>(), state.filters.mediaTypes)
        assertEquals(SortOption.DATE_ADDED, state.filters.sortBy)
    }

    @Test
    fun `configureSection for movies mirrors the default library view with no mediaType scoping`() = runTest {
        val vm = createViewModel()
        vm.onEvent(LibraryUiEvent.ConfigureSection(
            LibrarySectionContext(
                title = "Latest Movies",
                parentId = "lib-movies",
                collectionType = "movies",
                sortBy = SortOption.DATE_ADDED.apiValue,
            )
        ))

        assertEquals(emptyList<MediaType>(), vm.state().filters.mediaTypes)
    }

    @Test
    fun `configureSection for untyped collectionType leaves mediaTypes empty`() = runTest {
        val vm = createViewModel()
        vm.onEvent(LibraryUiEvent.ConfigureSection(
            LibrarySectionContext(
                title = "Latest Misc",
                parentId = "lib-misc",
                collectionType = "unknown",
                sortBy = SortOption.DATE_ADDED.apiValue,
            )
        ))

        assertEquals(emptyList<MediaType>(), vm.state().filters.mediaTypes)
    }

    @Test
    fun `configureSection honors explicitly-passed mediaTypes over the default`() = runTest {
        // Explicit ctx.mediaTypes still win (e.g. a future home row that targets
        // a specific leaf type).
        val vm = createViewModel()
        vm.onEvent(LibraryUiEvent.ConfigureSection(
            LibrarySectionContext(
                title = "Latest Shows",
                parentId = "lib-tv",
                collectionType = "tvshows",
                sortBy = SortOption.DATE_ADDED.apiValue,
                mediaTypes = listOf(MediaType.MOVIE),
            )
        ))

        assertEquals(listOf(MediaType.MOVIE), vm.state().filters.mediaTypes)
    }

    @Test
    fun `clearSectionMode resets section state so the Library tab shows its default view`() = runTest {
        // The VM is shared across the Library tab and the section
        // deep-link. After a "See All" visit, clearing section mode must restore
        // the default browsing view (no synthetic folder, no leftover filters).
        val vm = createViewModel()
        vm.onEvent(LibraryUiEvent.ConfigureSection(
            LibrarySectionContext(
                title = "Latest Shows",
                parentId = "lib-tv",
                collectionType = "tvshows",
                sortBy = SortOption.DATE_ADDED.apiValue,
            )
        ))
        assertNotNull(vm.state().sectionContext)
        assertEquals("Latest Shows", vm.state().title)
        assertNotNull(vm.state().folder)

        vm.onEvent(LibraryUiEvent.ClearSectionMode)

        val state = vm.state()
        assertNull(state.sectionContext)
        assertNull(state.title)
        assertNull(state.folder)
        assertEquals(LibraryFilters(), state.filters)
    }

    @Test
    fun `clearSectionMode is a no-op when not in section mode`() = runTest {
        val vm = createViewModel()
        // Not in section mode — clearing should be a safe no-op.
        vm.onEvent(LibraryUiEvent.ClearSectionMode)
        val state = vm.state()
        assertNull(state.sectionContext)
        assertEquals(LibraryFilters(), state.filters)
    }

    @Test
    fun `updateFilters does not persist in section mode`() = runTest {
        coEvery { libraryStore.setLibraryFilters(any(), any()) } returns Unit
        coEvery { libraryStore.setDefaultLibrarySortOrder(any(), any()) } returns Unit

        val vm = createViewModel()
        vm.onEvent(LibraryUiEvent.ConfigureSection(LibrarySectionContext(title = "Section", parentId = "lib-1")))
        vm.onEvent(LibraryUiEvent.UpdateFilters(LibraryFilters(sortBy = SortOption.RATING)))
        // The persistence call runs in a viewModelScope.launch; advance the test
        // scheduler so it would complete before we verify it did NOT fire.
        advanceUntilIdle()

        // No persistence calls should fire for a synthetic (section) folder.
        coVerify(exactly = 0) { libraryStore.setLibraryFilters(any(), any()) }
        coVerify(exactly = 0) { libraryStore.setDefaultLibrarySortOrder(any(), any()) }
        assertEquals(SortOption.RATING, vm.state().filters.sortBy)
    }

    @Test
    fun `setGroupBy persists via store`() = runTest {
        coEvery { libraryStore.setLibraryGroupBy(any()) } returns Unit

        val vm = createViewModel()
        vm.onEvent(LibraryUiEvent.SetGroupBy(GroupBy.GENRE))
        // The persistence call runs in a viewModelScope.launch; advance the test
        // scheduler so it completes before we verify.
        advanceUntilIdle()

        coVerify { libraryStore.setLibraryGroupBy(GroupBy.GENRE) }
    }

    @Test
    fun `selectFolder decodes saved filters from store`() = runTest {
        // Persisted-blob shape the store holds (enums by .name).
        val savedBlob = """
            {"mediaTypes":["MOVIE"],"genres":[],"years":[],
             "sortBy":"RATING","playedStatus":"UNPLAYED",
             "tags":["fav"],"minRating":4.0}
        """.trimIndent()
        every { libraryStore.library } returns MutableStateFlow(
            LibrarySlice(libraryFilters = mapOf("lib-1" to savedBlob)),
        )

        val vm = createViewModel()
        vm.onEvent(LibraryUiEvent.SelectFolder(LibraryFolder(id = "lib-1", name = "Movies")))

        val filters = vm.state().filters
        assertEquals(listOf(MediaType.MOVIE), filters.mediaTypes)
        assertEquals(SortOption.RATING, filters.sortBy)
        assertEquals(com.raulshma.jellyplay.core.model.PlayedStatus.UNPLAYED, filters.playedStatus)
        assertEquals(listOf("fav"), filters.tags)
    }

    @Test
    fun `selectFolder applies collectionType default view mode with no saved override`() = runTest {
        // Regression for the divergence the refactor fixes: the old sync
        // selectFolder() path omitted defaultViewMode(), so a music folder with
        // no saved view-mode override rendered as a grid instead of a list.
        every { libraryStore.library } returns MutableStateFlow(
            LibrarySlice(libraryViewMode = LibraryViewMode.GRID),
        )
        val vm = createViewModel()
        vm.onEvent(LibraryUiEvent.SelectFolder(LibraryFolder(id = "lib-music", name = "Music", collectionType = "music")))
        assertEquals(LibraryViewMode.LIST, vm.state().viewMode)
    }

    @Test
    fun `setPosterSize updates memory only and persistPosterSize writes the store`() = runTest {
        coEvery { libraryStore.setLibraryPosterSize(any()) } returns Unit

        val vm = createViewModel()
        advanceUntilIdle()
        vm.onEvent(LibraryUiEvent.SetPosterSize(1.2f))
        advanceUntilIdle()

        assertEquals(1.2f, vm.state().posterSize)
        coVerify(exactly = 0) { libraryStore.setLibraryPosterSize(any()) }

        vm.onEvent(LibraryUiEvent.PersistPosterSize)
        advanceUntilIdle()

        coVerify(exactly = 1) { libraryStore.setLibraryPosterSize(1.2f) }
    }

    @Test
    fun `default tab mode has null title`() = runTest {
        val vm = createViewModel()
        val state = vm.state()
        assertNull(state.title)
        assertNull(state.sectionContext)
    }

    @Test
    fun `resetToDefault clears filters folder and layout and persists the defaults`() = runTest {
        coEvery { libraryStore.setLibraryFilters(any(), any()) } returns Unit
        coEvery { libraryStore.setDefaultLibrarySortOrder(any(), any()) } returns Unit
        coEvery { libraryStore.setLibraryPosterSize(any()) } returns Unit
        coEvery { libraryStore.setLibraryGroupBy(any()) } returns Unit

        val vm = createViewModel()
        vm.onEvent(LibraryUiEvent.SelectFolder(LibraryFolder(id = "lib-1", name = "TV")))
        vm.onEvent(LibraryUiEvent.UpdateFilters(LibraryFilters(mediaTypes = listOf(MediaType.MOVIE), sortBy = SortOption.RATING)))
        vm.onEvent(LibraryUiEvent.SetPosterSize(1.3f))
        vm.onEvent(LibraryUiEvent.SetGroupBy(GroupBy.GENRE))
        vm.onEvent(LibraryUiEvent.SetViewMode(LibraryViewMode.LIST))
        advanceUntilIdle()

        vm.onEvent(LibraryUiEvent.ConfirmResetAll(dontShowAgain = false))
        advanceUntilIdle()

        val state = vm.state()
        assertNull(state.folder)
        assertEquals(LibraryFilters(), state.filters)
        assertEquals(1.0f, state.posterSize)
        assertEquals(GroupBy.NONE, state.groupBy)
        // Folder is null, so the view mode derives back to the global default.
        assertEquals(LibraryViewMode.GRID, state.viewMode)

        coVerify { libraryStore.setLibraryPosterSize(1.0f) }
        coVerify { libraryStore.setLibraryGroupBy(GroupBy.NONE) }
        // The already-selected folder's stale saved filters are overwritten.
        coVerify { libraryStore.setLibraryFilters("lib-1", any()) }
        coVerify { libraryStore.setDefaultLibrarySortOrder("lib-1", SortOption.YEAR_DESC.name) }
    }

    @Test
    fun `resetToDefault does not persist folder filters in section mode`() = runTest {
        coEvery { libraryStore.setLibraryPosterSize(any()) } returns Unit
        coEvery { libraryStore.setLibraryGroupBy(any()) } returns Unit

        val vm = createViewModel()
        vm.onEvent(LibraryUiEvent.ConfigureSection(
            LibrarySectionContext(
                title = "Latest Shows",
                parentId = "lib-tv",
                collectionType = "tvshows",
                sortBy = SortOption.DATE_ADDED.apiValue,
            )
        ))
        advanceUntilIdle()

        vm.onEvent(LibraryUiEvent.ConfirmResetAll(dontShowAgain = false))
        advanceUntilIdle()

        coVerify(exactly = 0) { libraryStore.setLibraryFilters(any(), any()) }
        coVerify(exactly = 0) { libraryStore.setDefaultLibrarySortOrder(any(), any()) }
        val state = vm.state()
        assertNull(state.folder)
        assertEquals(LibraryFilters(), state.filters)
    }

    @Test
    fun `section view-mode mutation does not leak into real library prefs`() = runTest {
        // Enter a section ("See All" deep-link), mutate
        // the view mode while inside it, leave the section, and assert the real
        // library's per-folder view-mode prefs were never written (the section's
        // synthetic parentId must never be persisted as a library key).
        coEvery { libraryStore.setLibraryViewMode(any()) } returns Unit
        coEvery { libraryStore.setLibraryViewMode(any(), any()) } returns Unit

        val vm = createViewModel()
        vm.onEvent(LibraryUiEvent.ConfigureSection(
            LibrarySectionContext(
                title = "Latest Shows",
                parentId = "lib-tv",
                collectionType = "tvshows",
                sortBy = SortOption.DATE_ADDED.apiValue,
            )
        ))
        // Mutate view mode while inside the section.
        vm.onEvent(LibraryUiEvent.SetViewMode(LibraryViewMode.LIST))
        advanceUntilIdle()

        // The global default write is fine; the per-folder write for the
        // section's synthetic parentId must NOT happen.
        coVerify(exactly = 0) { libraryStore.setLibraryViewMode("lib-tv", any()) }

        // Leaving the section restores the default browsing view.
        vm.onEvent(LibraryUiEvent.ClearSectionMode)
        assertNull(vm.state().sectionContext)
    }

    /** Delegation one-liner: silent grid mutations route through the mutator. */
    @Test
    fun `markItemPlayed delegates to the mutator silently`() = runTest {
        val vm = createViewModel()
        val item = MediaItem(id = "m1", name = "Movie", mediaType = MediaType.MOVIE)

        vm.onEvent(LibraryUiEvent.MarkItemPlayed(item, played = true))
        advanceUntilIdle()

        coVerify {
            userDataMutator.setPlayed("m1", true, UserDataMutator.FlipMode.Silent, emptyList(), null)
        }
    }

    /** Quick-action favorite toggle: same silent delegation as markItemPlayed. */
    @Test
    fun `toggleFavorite delegates to the mutator silently`() = runTest {
        val vm = createViewModel()
        val item = MediaItem(id = "m1", name = "Movie", mediaType = MediaType.MOVIE)

        vm.onEvent(LibraryUiEvent.ToggleFavorite(item))
        advanceUntilIdle()

        coVerify {
            userDataMutator.setFavorite("m1", UserDataMutator.FlipMode.Silent, emptyList(), null)
        }
    }

    // ── Offline auto downloaded filter ───────────────────────────────────────

    @Test
    fun `offline static paging settles refresh load state so pull-to-refresh spinner clears`() = runTest {
        // Offline BEFORE the tab opens: the VM's first (and only) paging
        // generation is the static offline PagingData.from(...) path.
        offlineModeFlow.value = OfflineMode.OFFLINE_MANUAL
        every {
            offlineRepository.getOfflineLibrary()
        } returns flowOf(
            listOf(
                OfflineMediaItem(
                    id = "dl-1",
                    name = "Downloaded Movie",
                    mediaType = MediaType.MOVIE,
                )
            )
        )
        val vm = createViewModel()

        // Same construction LazyPagingItems performs in LibraryScreen: a fresh
        // presenter with no cached paging data, whose initial load state is
        // refresh = Loading.
        val presenter = object : PagingDataPresenter<MediaItem>(
            mainContext = UnconfinedTestDispatcher(testScheduler),
        ) {
            override suspend fun presentPagingDataEvent(event: PagingDataEvent<MediaItem>) {}
        }

        val collectJob = backgroundScope.launch {
            vm.pagedItems.collect { presenter.collectFrom(it) }
        }
        advanceUntilIdle()

        // The grid renders the offline item (mirrors pagedItems.itemCount > 0)…
        assertEquals(1, presenter.snapshot().items.size)
        // …but PullToRefreshBox stays spinning unless loadState.refresh leaves
        // Loading — a static PagingData.from without explicit source load states
        // never dispatches them (dispatchLoadStates = false).
        val refreshState = presenter.loadStateFlow.value?.refresh
        assertTrue(
            refreshState is LoadState.NotLoading,
            "refresh stuck at $refreshState — pull-to-refresh spinner would never clear",
        )

        collectJob.cancel()
    }

    @Test
    fun `offlineAutoFilter mirrors offline mode transitions`() = runTest {
        val vm = createViewModel()
        backgroundScope.launch(kotlinx.coroutines.test.UnconfinedTestDispatcher(testScheduler)) {
            vm.offlineAutoFilter.collect { }
        }
        assertFalse(vm.offlineAutoFilter.value)

        offlineModeFlow.value = com.raulshma.jellyplay.core.model.OfflineMode.OFFLINE_AUTO
        advanceUntilIdle()
        assertTrue(vm.offlineAutoFilter.value)

        offlineModeFlow.value = com.raulshma.jellyplay.core.model.OfflineMode.ONLINE
        advanceUntilIdle()
        assertFalse(vm.offlineAutoFilter.value)
    }

    @Test
    fun `offline mode serves the grid from the offline store without server paging`() = runTest {
        every {
            offlineRepository.getOfflineLibrary()
        } returns kotlinx.coroutines.flow.flowOf(
            listOf(
                com.raulshma.jellyplay.core.model.OfflineMediaItem(
                    id = "dl-1",
                    name = "Downloaded Movie",
                    mediaType = MediaType.MOVIE,
                )
            )
        )

        val vm = createViewModel()
        offlineModeFlow.value = com.raulshma.jellyplay.core.model.OfflineMode.OFFLINE_MANUAL

        val firstPage = backgroundScope.async { vm.pagedItems.first() }
        advanceUntilIdle()

        assertTrue(firstPage.isCompleted)
        // The local store is the source, the server pager is never touched…
        verify(exactly = 0) { libraryFeed.getMediaItemsPaged(any(), any(), any(), any()) }
        // …and the auto filter never mutated the user's filters.
        assertNull(vm.state().filters.isDownloaded)
    }

    /** Same construction LazyPagingItems performs in LibraryScreen: a fresh
     *  presenter with no cached paging data, collected for the rest of the
     *  test in backgroundScope. */
    private fun TestScope.present(vm: LibraryViewModel): PagingDataPresenter<MediaItem> {
        val presenter = object : PagingDataPresenter<MediaItem>(
            mainContext = UnconfinedTestDispatcher(testScheduler),
        ) {
            override suspend fun presentPagingDataEvent(event: PagingDataEvent<MediaItem>) {}
        }
        backgroundScope.launch { vm.pagedItems.collect { presenter.collectFrom(it) } }
        return presenter
    }

    private val downloadedMovie =
        OfflineMediaItem(id = "dl-1", name = "Downloaded Movie", mediaType = MediaType.MOVIE)
    private val downloadedPlaylist =
        OfflineMediaItem(id = "pl-1", name = "Road Trip", mediaType = MediaType.PLAYLIST)

    @Test
    fun `offline playlists view lists the playlist copies by type`() = runTest {
        // Offline BEFORE the tab opens: the VM's first (and only) paging
        // generation is the static offline PagingData.from(...) path.
        offlineModeFlow.value = OfflineMode.OFFLINE_MANUAL
        every {
            offlineRepository.getOfflineLibrary()
        } returns flowOf(listOf(downloadedMovie, downloadedPlaylist))
        val vm = createViewModel()
        vm.onEvent(
            LibraryUiEvent.SelectFolder(
                LibraryFolder(id = "lib-playlists", name = "Playlists", collectionType = "playlists")
            )
        )

        val presenter = present(vm)
        advanceUntilIdle()

        // A playlist copy's parent is never the virtual playlists view, so the
        // folder-membership query comes back empty ("No downloads yet") while
        // the copy lists under "All" — the view reads the whole offline
        // library instead and narrows it to the copies.
        verify(exactly = 0) { offlineRepository.getOfflineLibraryInFolder(any()) }
        verify(exactly = 0) { libraryFeed.getMediaItemsPaged(any(), any(), any(), any()) }
        assertEquals(listOf("pl-1"), presenter.snapshot().items.map { it.id })
    }

    @Test
    fun `downloaded filter in the playlists view lists the playlist copies by type`() = runTest {
        every {
            offlineRepository.getOfflineLibrary()
        } returns flowOf(listOf(downloadedMovie, downloadedPlaylist))
        val vm = createViewModel()
        vm.onEvent(
            LibraryUiEvent.SelectFolder(
                LibraryFolder(id = "lib-playlists", name = "Playlists", collectionType = "playlists")
            )
        )
        // Online, through the chip the user can toggle themselves.
        vm.onEvent(LibraryUiEvent.UpdateFilters(LibraryFilters(isDownloaded = true)))

        val presenter = present(vm)
        advanceUntilIdle()

        verify(exactly = 0) { offlineRepository.getOfflineLibraryInFolder(any()) }
        assertEquals(listOf("pl-1"), presenter.snapshot().items.map { it.id })
    }

    @Test
    fun `offline library tabs keep reading the downloads saved under that folder`() = runTest {
        offlineModeFlow.value = OfflineMode.OFFLINE_MANUAL
        every {
            offlineRepository.getOfflineLibraryInFolder("lib-movies")
        } returns flowOf(listOf(downloadedMovie))
        val vm = createViewModel()
        vm.onEvent(
            LibraryUiEvent.SelectFolder(
                LibraryFolder(id = "lib-movies", name = "Movies", collectionType = "movies")
            )
        )

        val presenter = present(vm)
        advanceUntilIdle()

        // Only the playlists view takes the whole-library detour; every other
        // tab stays scoped to its folder's rows.
        verify(exactly = 0) { offlineRepository.getOfflineLibrary() }
        assertEquals(listOf("dl-1"), presenter.snapshot().items.map { it.id })
    }

    @Test
    fun `online paging queries top-level items scoped to the selected folder`() = runTest {
        // The server pager must ask for TOP_LEVEL items
        // (series for TV, movies for movies) so section "See All" and the tab
        // render the same card grid.
        val idleStates = LoadStates(
            refresh = LoadState.NotLoading(endOfPaginationReached = false),
            prepend = LoadState.NotLoading(endOfPaginationReached = false),
            append = LoadState.NotLoading(endOfPaginationReached = false),
        )
        every {
            libraryFeed.getMediaItemsPaged(any(), any(), any(), any())
        } answers { flowOf(PagingData.from(emptyList<MediaItem>(), idleStates)) }

        val vm = createViewModel()
        vm.onEvent(LibraryUiEvent.SelectFolder(LibraryFolder(id = "lib-tv", name = "TV")))
        val firstPage = backgroundScope.async { vm.pagedItems.first() }
        advanceUntilIdle()

        assertTrue(firstPage.isCompleted)
        verify(exactly = 1) {
            libraryFeed.getMediaItemsPaged(
                parentId = "lib-tv",
                filters = LibraryFilters(),
                studioIds = any(),
                kindFilter = com.raulshma.jellyplay.core.model.ItemKindFilter.TOP_LEVEL,
            )
        }
    }

    // ── Download quick actions (library grid) ────────────────────────────────

    /** Collects the bus so one-shot (Channel, no-replay) messages are captured.
     *  backgroundScope is auto-cancelled at test end — the bus's receiveAsFlow
     *  collector never completes, so a plain `launch` child would trip
     *  runTest's UncompletedCoroutinesError. */
    private fun TestScope.collectBus(
        bus: com.raulshma.jellyplay.core.ui.message.UserMessageBus,
    ): MutableList<com.raulshma.jellyplay.core.ui.message.UserMessage> {
        val received =
            mutableListOf<com.raulshma.jellyplay.core.ui.message.UserMessage>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            bus.messages.collect { received.add(it) }
        }
        return received
    }

    @Test
    fun `downloadItem with Started posts the started info message and never routes`() = runTest {
        val item = MediaItem(id = "m1", name = "Movie", mediaType = MediaType.MOVIE)
        coEvery { quickDownloadActions.download(item) } returns DownloadRequestResult.Started
        val bus = com.raulshma.jellyplay.core.ui.message.UserMessageBus()
        val received = collectBus(bus)
        val vm = createViewModel(userMessageBus = bus)

        var routedTo: Pair<String, Boolean>? = null
        vm.onEvent(LibraryUiEvent.DownloadItem(item) { itemId, openSheet -> routedTo = itemId to openSheet })
        advanceUntilIdle()

        assertEquals(1, received.size)
        assertTrue(received[0] is com.raulshma.jellyplay.core.ui.message.UserMessage.Info)
        assertEquals(
            com.raulshma.jellyplay.core.ui.message.UiText.Resource(
                com.raulshma.jellyplay.feature.library.generated.resources.Res.string.data_download_started
            ),
            received[0].text,
        )
        assertNull(routedTo)
    }

    @Test
    fun `downloadItem for a series routes to the detail screen with the sheet pre-presented`() = runTest {
        val series = MediaItem(id = "s1", name = "Show", mediaType = MediaType.SERIES)
        coEvery { quickDownloadActions.download(series) } returns
            DownloadRequestResult.SeriesSelectionRequired(seriesId = "s1")
        val vm = createViewModel()

        var routedTo: Pair<String, Boolean>? = null
        vm.onEvent(LibraryUiEvent.DownloadItem(series) { itemId, openSheet -> routedTo = itemId to openSheet })
        advanceUntilIdle()

        assertEquals("s1" to true, routedTo)
    }

    @Test
    fun `downloadItem needing the detail screen routes plainly without the sheet`() = runTest {
        val album = MediaItem(id = "al-1", name = "Album", mediaType = MediaType.MUSIC)
        coEvery { quickDownloadActions.download(album) } returns
            DownloadRequestResult.NeedsDetailScreen(itemId = "al-1")
        val vm = createViewModel()

        var routedTo: Pair<String, Boolean>? = null
        vm.onEvent(LibraryUiEvent.DownloadItem(album) { itemId, openSheet -> routedTo = itemId to openSheet })
        advanceUntilIdle()

        assertEquals("al-1" to false, routedTo)
    }

    @Test
    fun `downloadItem failure posts the failed error message and never routes`() = runTest {
        val item = MediaItem(id = "m1", name = "Movie", mediaType = MediaType.MOVIE)
        coEvery { quickDownloadActions.download(item) } returns
            DownloadRequestResult.Failed(message = "no space")
        val bus = com.raulshma.jellyplay.core.ui.message.UserMessageBus()
        val received = collectBus(bus)
        val vm = createViewModel(userMessageBus = bus)

        var routedTo: Pair<String, Boolean>? = null
        vm.onEvent(LibraryUiEvent.DownloadItem(item) { itemId, openSheet -> routedTo = itemId to openSheet })
        advanceUntilIdle()

        assertEquals(1, received.size)
        assertTrue(received[0] is com.raulshma.jellyplay.core.ui.message.UserMessage.Error)
        assertNull(routedTo)
    }

    @Test
    fun `removeItemDownload routes through the shared delete actions without touching the server`() = runTest {
        val vm = createViewModel()
        val item = MediaItem(id = "m1", name = "Movie", mediaType = MediaType.MOVIE)

        vm.onEvent(LibraryUiEvent.RemoveItemDownload(item))

        verify(exactly = 1) { quickDownloadActions.removeDownload(item) }
    }

    // ── Reset-all confirmation dialog ────────────────────────────────────────

    @Test
    fun `onResetClick shows the dialog while confirmations are enabled`() = runTest {
        val vm = createViewModel()
        advanceUntilIdle() // let loadResetConfirmPref apply the persisted true

        vm.onEvent(LibraryUiEvent.ResetClicked)

        assertTrue(vm.resetDialogVisible.value)
        // Nothing was reset yet — the dialog is a gate, not the action.
        assertNull(vm.state().folder)
    }

    @Test
    fun `dismissResetDialog hides the dialog without resetting anything`() = runTest {
        coEvery { libraryStore.setLibraryFilters(any(), any()) } returns Unit
        val vm = createViewModel()
        vm.onEvent(LibraryUiEvent.SelectFolder(LibraryFolder(id = "lib-1", name = "TV")))
        vm.onEvent(LibraryUiEvent.UpdateFilters(LibraryFilters(mediaTypes = listOf(MediaType.MOVIE))))
        vm.onEvent(LibraryUiEvent.ResetClicked)
        assertTrue(vm.resetDialogVisible.value)

        vm.onEvent(LibraryUiEvent.DismissResetDialog)

        assertFalse(vm.resetDialogVisible.value)
        // Filters untouched by the dismissal.
        assertEquals(listOf(MediaType.MOVIE), vm.state().filters.mediaTypes)
    }

    @Test
    fun `confirmResetAll resets and persists the don't-show-again opt-out`() = runTest {
        coEvery { libraryStore.setConfirmLibraryReset(any()) } returns Unit
        coEvery { libraryStore.setLibraryFilters(any(), any()) } returns Unit
        coEvery { libraryStore.setDefaultLibrarySortOrder(any(), any()) } returns Unit
        coEvery { libraryStore.setLibraryPosterSize(any()) } returns Unit
        coEvery { libraryStore.setLibraryGroupBy(any()) } returns Unit
        val vm = createViewModel()
        vm.onEvent(LibraryUiEvent.SelectFolder(LibraryFolder(id = "lib-1", name = "TV")))
        vm.onEvent(LibraryUiEvent.UpdateFilters(LibraryFilters(mediaTypes = listOf(MediaType.MOVIE))))

        vm.onEvent(LibraryUiEvent.ConfirmResetAll(dontShowAgain = true))
        advanceUntilIdle()

        assertFalse(vm.resetDialogVisible.value)
        assertEquals(LibraryFilters(), vm.state().filters)
        coVerify(exactly = 1) { libraryStore.setConfirmLibraryReset(false) }

        // The real store would re-emit the flipped pref; simulate it and the
        // next reset tap must skip the dialog entirely.
        val prefsFlow = libraryStore.library as MutableStateFlow<LibrarySlice>
        prefsFlow.value = prefsFlow.value.copy(confirmLibraryReset = false)
        advanceUntilIdle()
        vm.onEvent(LibraryUiEvent.ResetClicked)
        assertFalse(vm.resetDialogVisible.value)
    }

    @Test
    fun `confirmResetAll without opt-out keeps future confirmations enabled`() = runTest {
        coEvery { libraryStore.setConfirmLibraryReset(any()) } returns Unit
        val vm = createViewModel()

        vm.onEvent(LibraryUiEvent.ConfirmResetAll(dontShowAgain = false))
        advanceUntilIdle()

        coVerify(exactly = 0) { libraryStore.setConfirmLibraryReset(any()) }
        // The dialog is gone but the gate stays armed.
        vm.onEvent(LibraryUiEvent.ResetClicked)
        assertTrue(vm.resetDialogVisible.value)
    }

    @Test
    fun `onResetClick resets immediately when the persisted pref disabled confirmations`() = runTest {
        coEvery { libraryStore.setLibraryFilters(any(), any()) } returns Unit
        coEvery { libraryStore.setDefaultLibrarySortOrder(any(), any()) } returns Unit
        coEvery { libraryStore.setLibraryPosterSize(any()) } returns Unit
        coEvery { libraryStore.setLibraryGroupBy(any()) } returns Unit
        every { libraryStore.library } returns MutableStateFlow(
            LibrarySlice(confirmLibraryReset = false),
        )

        val vm = createViewModel()
        vm.onEvent(LibraryUiEvent.SelectFolder(LibraryFolder(id = "lib-1", name = "TV")))
        vm.onEvent(LibraryUiEvent.UpdateFilters(LibraryFilters(mediaTypes = listOf(MediaType.MOVIE))))
        advanceUntilIdle()

        vm.onEvent(LibraryUiEvent.ResetClicked)
        advanceUntilIdle()

        assertFalse(vm.resetDialogVisible.value)
        assertEquals(LibraryFilters(), vm.state().filters)
        assertNull(vm.state().folder)
    }

    // ── Transient filter actions ─────────────────────────────────────────────

    @Test
    fun `shuffleLibrary applies RANDOM in memory only and keeps the saved sort`() = runTest {
        coEvery { libraryStore.setLibraryFilters(any(), any()) } returns Unit
        coEvery { libraryStore.setDefaultLibrarySortOrder(any(), any()) } returns Unit
        val vm = createViewModel()
        vm.onEvent(LibraryUiEvent.SelectFolder(LibraryFolder(id = "lib-1", name = "TV")))
        vm.onEvent(LibraryUiEvent.UpdateFilters(LibraryFilters(sortBy = SortOption.RATING)))
        advanceUntilIdle()

        vm.onEvent(LibraryUiEvent.ShuffleLibrary)
        advanceUntilIdle()

        assertEquals(SortOption.RANDOM, vm.state().filters.sortBy)
        // Shuffle is transient: the ONLY persistence is the updateFilters setup
        // call above (RATING) — the shuffle itself writes nothing, so the saved
        // sort order is never overwritten with RANDOM and the next visit
        // restores the user's chosen sort.
        coVerify(exactly = 1) { libraryStore.setLibraryFilters(any(), any()) }
        coVerify(exactly = 1) { libraryStore.setDefaultLibrarySortOrder("lib-1", SortOption.RATING.name) }
        coVerify(exactly = 0) { libraryStore.setDefaultLibrarySortOrder("lib-1", SortOption.RANDOM.name) }
    }

    @Test
    fun `clearFilters restores default filters`() = runTest {
        coEvery { libraryStore.setLibraryFilters(any(), any()) } returns Unit
        val vm = createViewModel()
        vm.onEvent(LibraryUiEvent.UpdateFilters(
            LibraryFilters(mediaTypes = listOf(MediaType.MOVIE), sortBy = SortOption.RATING),
        ))

        vm.onEvent(LibraryUiEvent.ClearFilters)

        assertEquals(LibraryFilters(), vm.state().filters)
    }

    @Test
    fun `toggleShowFilters flips the sheet visibility`() = runTest {
        val vm = createViewModel()
        assertFalse(vm.showFilters.value)

        vm.onEvent(LibraryUiEvent.ToggleFilters)
        assertTrue(vm.showFilters.value)

        vm.onEvent(LibraryUiEvent.ToggleFilters)
        assertFalse(vm.showFilters.value)
    }

    @Test
    fun `onEvent funnel routes the pure-forwarding intents`() = runTest {
        coEvery { libraryStore.setLibraryPosterSize(any()) } returns Unit
        val vm = createViewModel()
        advanceUntilIdle()

        vm.onEvent(LibraryUiEvent.ToggleFilters)
        assertTrue(vm.showFilters.value)

        vm.onEvent(LibraryUiEvent.SetPosterSize(1.25f))
        assertEquals(1.25f, vm.state().posterSize)
        coVerify(exactly = 0) { libraryStore.setLibraryPosterSize(any()) }

        vm.onEvent(LibraryUiEvent.PersistPosterSize)
        advanceUntilIdle()
        coVerify(exactly = 1) { libraryStore.setLibraryPosterSize(1.25f) }
    }

    // ── Folder loading failure semantics ─────────────────────────────────────
    // Post sealed-phase migration these read the [LibraryLoadPhase] flow; the
    // former `vm.error.value` reads became Failed-phase message reads and the
    // former `vm.isLoading.value` reads became phase-identity reads (Loading
    // in flight, Ready/Failed landed — "clears loading" is structural now:
    // Failed is not Loading).

    /** Transition 3: failure with EMPTY folders → Failed (the error-screen path). */
    @Test
    fun `loadFolders failure with no cached folders surfaces the error and clears loading`() = runTest {
        coEvery { libraryFeed.getLibraryFolders(any()) } returns
            Result.failure(RuntimeException("boom"))

        val vm = createViewModel()
        advanceUntilIdle()

        assertEquals("boom", (vm.loadPhase.value as LibraryLoadPhase.Failed).message)
        assertTrue(vm.folders.value.isEmpty())
    }

    @Test
    fun `loadFolders failure with a null message falls back to the exception class name`() = runTest {
        coEvery { libraryFeed.getLibraryFolders(any()) } returns Result.failure(RuntimeException())

        val vm = createViewModel()
        advanceUntilIdle()

        assertEquals("RuntimeException", (vm.loadPhase.value as LibraryLoadPhase.Failed).message)
    }

    /** Transition 4 (the conditional-failure pin): failure with folders present stays Ready. */
    @Test
    fun `loadFolders failure after success keeps the stale folders and stays Ready`() = runTest {
        // A transient 403 mid-session must not blank the library: already
        // loaded folders stay browsable and the phase returns to Ready — the
        // preserved conditional (Failed is reserved for a failure with
        // NOTHING loaded).
        coEvery { libraryFeed.getLibraryFolders(any()) } returnsMany listOf(
            Result.success(listOf(LibraryFolder(id = "lib-1", name = "Movies"))),
            Result.failure(RuntimeException("403")),
        )

        val vm = createViewModel()
        advanceUntilIdle()
        assertEquals(1, vm.folders.value.size)
        assertEquals(LibraryLoadPhase.Ready, vm.loadPhase.value)

        vm.onEvent(LibraryUiEvent.Refresh)
        advanceUntilIdle()

        // Folders survive and the phase is Ready (not Failed) even though the
        // refresh failed.
        assertEquals(1, vm.folders.value.size)
        assertEquals(LibraryLoadPhase.Ready, vm.loadPhase.value)
    }

    @Test
    fun `loadFolders success after failure clears the stale error`() = runTest {
        coEvery { libraryFeed.getLibraryFolders(any()) } returnsMany listOf(
            Result.failure(RuntimeException("boom")),
            Result.success(listOf(LibraryFolder(id = "lib-1", name = "Movies"))),
        )

        val vm = createViewModel()
        advanceUntilIdle()
        assertEquals("boom", (vm.loadPhase.value as LibraryLoadPhase.Failed).message)

        vm.onEvent(LibraryUiEvent.Refresh)
        advanceUntilIdle()

        assertEquals(LibraryLoadPhase.Ready, vm.loadPhase.value)
        assertEquals("lib-1", vm.folders.value.single().id)
    }

    /**
     * Transitions 1 + 2 of the [LibraryLoadPhase] ladder: the initial value
     * is Loading and stays observable-Loading while the first fetch is parked
     * mid-flight; a success lands Ready with the folders beside the phase
     * (the former `_isLoading` initial-true / success-false reads).
     */
    @Test
    fun `initial load is Loading while the fetch is parked then lands Ready on success`() = runTest {
        val firstFetch = CompletableDeferred<Result<List<LibraryFolder>>>()
        coEvery { libraryFeed.getLibraryFolders(any()) } coAnswers { firstFetch.await() }

        val vm = createViewModel()
        advanceUntilIdle() // parked at the gate — Loading is the observable phase

        assertEquals(LibraryLoadPhase.Loading, vm.loadPhase.value)

        firstFetch.complete(Result.success(listOf(LibraryFolder(id = "lib-1", name = "Movies"))))
        advanceUntilIdle()

        assertEquals(LibraryLoadPhase.Ready, vm.loadPhase.value)
        assertEquals("lib-1", vm.folders.value.single().id)
    }

    /**
     * The refresh-serialization pin: fetch A (older, forced) is parked
     * mid-flight, fetch B fires and supersedes it via the cancel-and-replace
     * slot, B lands, THEN A is released — A's folders must NOT land. The
     * pre-slot machine interleaved the two fetches' writes and let the slow
     * stale fetch repaint newer data (last-writer-wins, no epoch).
     */
    @Test
    fun `a stale fetch landing after a newer one never repaints the folders`() = runTest {
        val staleGate = CompletableDeferred<Result<List<LibraryFolder>>>()
        var call = 0
        coEvery { libraryFeed.getLibraryFolders(any()) } coAnswers {
            when (++call) {
                1 -> Result.success(listOf(LibraryFolder(id = "lib-1", name = "Movies"))) // init load
                2 -> staleGate.await() // refresh A — parked mid-flight
                else -> Result.success(listOf(LibraryFolder(id = "lib-2", name = "Shows"))) // refresh B
            }
        }

        val vm = createViewModel()
        advanceUntilIdle()
        assertEquals("lib-1", vm.folders.value.single().id)

        vm.onEvent(LibraryUiEvent.Refresh) // fetch A — parks on the gate
        advanceUntilIdle()
        assertEquals(LibraryLoadPhase.Loading, vm.loadPhase.value)

        vm.onEvent(LibraryUiEvent.Refresh) // fetch B — cancels A, lands immediately
        advanceUntilIdle()
        assertEquals(LibraryLoadPhase.Ready, vm.loadPhase.value)
        assertEquals("lib-2", vm.folders.value.single().id)

        staleGate.complete(Result.success(listOf(LibraryFolder(id = "lib-stale", name = "Old"))))
        advanceUntilIdle()

        // A never landed: B's folders are still the published truth and the
        // phase did not flicker.
        assertEquals("lib-2", vm.folders.value.single().id)
        assertEquals(LibraryLoadPhase.Ready, vm.loadPhase.value)
    }

    // ── Refresh ──────────────────────────────────────────────────────────────

    @Test
    fun `refresh reloads folders and genres bypassing the caches`() = runTest {
        val vm = createViewModel()
        advanceUntilIdle()

        vm.onEvent(LibraryUiEvent.Refresh)
        advanceUntilIdle()

        // Initial load is cached; the manual pull-to-refresh is not.
        coVerify(exactly = 1) { libraryFeed.getLibraryFolders(force = true) }
        coVerify(exactly = 1) { libraryFeed.getGenres(parentId = any(), force = true) }
        // Both loads run (the tag cache lives beneath the mocked repository).
        assertEquals(2, catalogueEnrichments.tagsCalls)
    }

    // ── Saved sort fallbacks ─────────────────────────────────────────────────

    @Test
    fun `selectFolder with corrupt saved filters falls back to defaults`() = runTest {
        every { libraryStore.library } returns MutableStateFlow(
            LibrarySlice(libraryFilters = mapOf("lib-1" to "{not json!!!")),
        )

        val vm = createViewModel()
        vm.onEvent(LibraryUiEvent.SelectFolder(LibraryFolder(id = "lib-1", name = "Movies")))

        assertEquals(LibraryFilters(), vm.state().filters)
    }

    @Test
    fun `selectFolder with an unknown saved sort name falls back to YEAR_DESC`() = runTest {
        every { libraryStore.library } returns MutableStateFlow(
            LibrarySlice(defaultLibrarySortOrders = mapOf("lib-1" to "NotARealSort")),
        )

        val vm = createViewModel()
        vm.onEvent(LibraryUiEvent.SelectFolder(LibraryFolder(id = "lib-1", name = "Movies")))

        assertEquals(SortOption.YEAR_DESC, vm.state().filters.sortBy)
    }

    @Test
    fun `selectFolder accepts the saved sort by apiValue`() = runTest {
        every { libraryStore.library } returns MutableStateFlow(
            LibrarySlice(defaultLibrarySortOrders = mapOf("lib-1" to SortOption.DATE_ADDED.apiValue)),
        )

        val vm = createViewModel()
        vm.onEvent(LibraryUiEvent.SelectFolder(LibraryFolder(id = "lib-1", name = "Movies")))

        assertEquals(SortOption.DATE_ADDED, vm.state().filters.sortBy)
    }

    // ── View-mode precedence: user tap wins over async store re-emission ─────

    @Test
    fun `setViewMode write survives a stale store re-emission until the folder changes`() = runTest {
        val prefsFlow = MutableStateFlow(LibrarySlice(libraryViewMode = LibraryViewMode.GRID))
        every { libraryStore.library } returns prefsFlow
        coEvery { libraryStore.setLibraryViewMode(any()) } returns Unit

        val vm = createViewModel()
        advanceUntilIdle() // initial derived mode = GRID
        assertEquals(LibraryViewMode.GRID, vm.state().viewMode)

        vm.onEvent(LibraryUiEvent.SetViewMode(LibraryViewMode.LIST))
        advanceUntilIdle()
        assertEquals(LibraryViewMode.LIST, vm.state().viewMode)

        // The async store write re-emits the stale persisted value — the tap
        // must not snap back (the "changes then switches back" bug).
        prefsFlow.value = prefsFlow.value.copy(libraryViewMode = LibraryViewMode.GRID)
        advanceUntilIdle()
        assertEquals(LibraryViewMode.LIST, vm.state().viewMode)

        // A folder/section change clears the guard so the new folder loads
        // its own derived mode again (music defaults to LIST).
        vm.onEvent(LibraryUiEvent.SelectFolder(
            LibraryFolder(id = "lib-music", name = "Music", collectionType = "music"),
        ))
        advanceUntilIdle()
        assertEquals(LibraryViewMode.LIST, vm.state().viewMode)
    }

    @Test
    fun `setViewMode persists the per-folder override for a real folder`() = runTest {
        coEvery { libraryStore.setLibraryViewMode(any()) } returns Unit
        coEvery { libraryStore.setLibraryViewMode(any(), any()) } returns Unit

        val vm = createViewModel()
        vm.onEvent(LibraryUiEvent.SelectFolder(LibraryFolder(id = "lib-1", name = "TV")))
        vm.onEvent(LibraryUiEvent.SetViewMode(LibraryViewMode.LIST))
        advanceUntilIdle()

        coVerify(exactly = 1) { libraryStore.setLibraryViewMode(LibraryViewMode.LIST) }
        coVerify(exactly = 1) { libraryStore.setLibraryViewMode("lib-1", "LIST") }
    }

    // ── Photo-folder child-url prefetch ──────────────────────────────────────

    @Test
    fun `prefetchPhotoFolderChildUrls merges results and skips already-fetched folders`() = runTest {
        val folder1 = MediaItem(id = "pf-1", name = "Folder 1", mediaType = MediaType.PHOTO_FOLDER)
        val folder2 = MediaItem(id = "pf-2", name = "Folder 2", mediaType = MediaType.PHOTO_FOLDER)
        val movie = MediaItem(id = "m1", name = "Movie", mediaType = MediaType.MOVIE)
        coEvery { photoFolderPrefetcher.prefetch(any(), any()) } returnsMany listOf(
            mapOf("pf-1" to listOf("u1", "u2")),
            emptyMap<String, List<String>>(),
        )

        val vm = createViewModel()
        vm.onEvent(LibraryUiEvent.PrefetchPhotoFolderChildUrls(listOf(folder1, folder2, movie)))
        advanceUntilIdle()

        assertEquals(listOf("u1", "u2"), vm.photoFolderChildUrlsFor("pf-1").first())

        // Recomposition re-fires with the same items: the already-fetched
        // folder is in alreadyFetched this time, and an empty result never
        // clobbers the merged state.
        vm.onEvent(LibraryUiEvent.PrefetchPhotoFolderChildUrls(listOf(folder1, folder2, movie)))
        advanceUntilIdle()
        coVerify {
            photoFolderPrefetcher.prefetch(listOf(folder1, folder2, movie), alreadyFetched = emptySet())
        }
        coVerify {
            photoFolderPrefetcher.prefetch(listOf(folder1, folder2, movie), alreadyFetched = setOf("pf-1"))
        }
        assertEquals(listOf("u1", "u2"), vm.photoFolderChildUrlsFor("pf-1").first())
    }

    @Test
    fun `photoFolderChildUrlsFor emits only the folder's own urls`() = runTest {
        coEvery { photoFolderPrefetcher.prefetch(any(), any()) } returns
            mapOf("pf-1" to listOf("u1"), "pf-2" to listOf("u2", "u3"))
        val vm = createViewModel()
        vm.onEvent(LibraryUiEvent.PrefetchPhotoFolderChildUrls(
            listOf(
                MediaItem(id = "pf-1", name = "F1", mediaType = MediaType.PHOTO_FOLDER),
                MediaItem(id = "pf-2", name = "F2", mediaType = MediaType.PHOTO_FOLDER),
            ),
        ))
        advanceUntilIdle()

        assertEquals(listOf("u1"), vm.photoFolderChildUrlsFor("pf-1").first())
        assertEquals(listOf("u2", "u3"), vm.photoFolderChildUrlsFor("pf-2").first())
        // Unknown ids see an empty list, never a crash.
        assertEquals(emptyList(), vm.photoFolderChildUrlsFor("nope").first())
    }

    // ── Image url delegation ─────────────────────────────────────────────────

    @Test
    fun `getImageUrl and getBackdropUrl delegate to the provider`() {
        every { imageUrlProvider.getImageUrl("i1") } returns "img"
        every { imageUrlProvider.getBackdropUrl("i1") } returns "bd"

        val vm = createViewModel()

        assertEquals("img", vm.getImageUrl("i1"))
        assertEquals("bd", vm.getBackdropUrl("i1"))
    }
}

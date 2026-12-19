package com.raulshma.jellyplay.feature.details

import com.raulshma.jellyplay.core.data.download.DownloadIntake
import com.raulshma.jellyplay.core.data.download.MediaDownloadActions
import com.raulshma.jellyplay.core.data.offline.OfflineModeManager
import com.raulshma.jellyplay.core.data.playback.AudioQueueFacade
import com.raulshma.jellyplay.core.data.playback.AudioQueueOutcome
import com.raulshma.jellyplay.core.data.repository.ArrRepository
import com.raulshma.jellyplay.core.data.repository.AuthRepository
import com.raulshma.jellyplay.core.data.repository.CollectionOperations
import com.raulshma.jellyplay.core.data.repository.DetailFeed
import com.raulshma.jellyplay.core.data.repository.DetailLoadState
import com.raulshma.jellyplay.core.data.repository.MediaCatalogueEnrichments
import com.raulshma.jellyplay.core.data.repository.MediaDetailProvider
import com.raulshma.jellyplay.core.data.repository.MetadataEditorRepository
import com.raulshma.jellyplay.core.data.repository.OfflinePlaylistEntries
import com.raulshma.jellyplay.core.data.repository.OfflineRepository
import com.raulshma.jellyplay.core.data.repository.PlaybackRepository
import com.raulshma.jellyplay.core.data.repository.PlaylistEntriesReader
import com.raulshma.jellyplay.core.data.repository.PlaylistRepository
import com.raulshma.jellyplay.core.data.repository.SeerrRepository
import com.raulshma.jellyplay.core.data.repository.SeriesDownloadPolicyStore
import com.raulshma.jellyplay.core.data.repository.SyncPlayRepository
import com.raulshma.jellyplay.core.data.repository.UserDataChanges
import com.raulshma.jellyplay.core.data.seerr.SeerrRequestDelegate
import com.raulshma.jellyplay.core.data.sync.OfflineSyncManager
import com.raulshma.jellyplay.core.data.syncplay.SyncPlayManager
import com.raulshma.jellyplay.core.data.util.ArtworkUrls
import com.raulshma.jellyplay.core.data.util.ImageUrlProvider
import com.raulshma.jellyplay.core.datastore.downloads.DownloadsStore
import com.raulshma.jellyplay.core.datastore.engine.PlayerEngineSlice
import com.raulshma.jellyplay.core.datastore.engine.PlayerEngineStore
import com.raulshma.jellyplay.core.datastore.experimental.ExperimentalSlice
import com.raulshma.jellyplay.core.datastore.experimental.ExperimentalStore
import com.raulshma.jellyplay.core.datastore.home.HomeDiscoverySlice
import com.raulshma.jellyplay.core.datastore.home.HomeDiscoveryStore
import com.raulshma.jellyplay.core.datastore.library.LibrarySlice
import com.raulshma.jellyplay.core.datastore.library.LibraryStore
import com.raulshma.jellyplay.core.datastore.notification.NotificationSlice
import com.raulshma.jellyplay.core.datastore.notification.NotificationStore
import com.raulshma.jellyplay.core.datastore.runtime.AppRuntimeStateStore
import com.raulshma.jellyplay.core.datastore.settings.PreferenceProjections
import com.raulshma.jellyplay.core.model.DetailAssets
import com.raulshma.jellyplay.core.model.DetailCapabilities
import com.raulshma.jellyplay.core.model.DetailContext
import com.raulshma.jellyplay.core.model.DetailOrigin
import com.raulshma.jellyplay.core.model.DetailPreferences
import com.raulshma.jellyplay.core.model.MediaDetail
import com.raulshma.jellyplay.core.model.MediaDetailSnapshot
import com.raulshma.jellyplay.core.model.MediaItem
import com.raulshma.jellyplay.core.model.MediaType
import com.raulshma.jellyplay.core.model.NetworkStatus
import com.raulshma.jellyplay.core.model.PlaylistEntriesPage
import com.raulshma.jellyplay.core.model.PlaylistEntry
import com.raulshma.jellyplay.core.model.RemoteConnectivity
import com.raulshma.jellyplay.core.model.seerr.SeerrPreferences
import com.raulshma.jellyplay.core.network.api.CollectionApiClient
import com.raulshma.jellyplay.core.network.api.LibraryApiClient
import com.raulshma.jellyplay.core.testfixtures.FakeUserDataMutator
import com.raulshma.jellyplay.core.testfixtures.MainDispatcherRule
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class PlaylistDetailActionsTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private lateinit var mediaDetailProvider: MediaDetailProvider
    private lateinit var playlistEntriesReader: PlaylistEntriesReader
    private lateinit var offlinePlaylistEntries: OfflinePlaylistEntries
    private lateinit var playlistRepository: PlaylistRepository
    private lateinit var audioQueueFacade: AudioQueueFacade
    private lateinit var mediaDownloadActions: MediaDownloadActions
    private lateinit var viewModel: DetailViewModel

    @BeforeTest
    fun setUp() {
        mediaDetailProvider = mockk(relaxed = true)
        playlistEntriesReader = mockk()
        offlinePlaylistEntries = mockk()
        playlistRepository = mockk()
        audioQueueFacade = mockk(relaxed = true)
        mediaDownloadActions = mockk(relaxed = true)

        val projections = mockk<PreferenceProjections>(relaxed = true).also {
            every { it.detailPreferences } returns MutableStateFlow(DetailPreferences())
        }
        val seerrRepository = mockk<SeerrRepository>(relaxed = true).also {
            every { it.preferences } returns MutableStateFlow(SeerrPreferences())
            coEvery { it.getTmdbVideos(any(), any()) } returns Result.success(emptyList())
            coEvery { it.getTmdbReviews(any(), any()) } returns Result.success(emptyList())
            coEvery { it.getRatings(any(), any()) } returns
                Result.success(com.raulshma.jellyplay.core.model.seerr.SeerrRatings())
        }
        val playbackRepository = mockk<PlaybackRepository>(relaxed = true).also {
            coEvery { it.getMediaSegments(any()) } returns Result.success(emptyList())
        }
        val themeMusicPlayer = mockk<DetailThemeMusic>(relaxed = true).also {
            every { it.isPlaying } returns MutableStateFlow(false)
        }
        val libraryApiClient = mockk<LibraryApiClient>(relaxed = true).also {
            coEvery { it.getSpecialFeatures(any()) } returns Result.success(emptyList())
            coEvery { it.getUpcoming(any(), any(), any()) } returns Result.success(emptyList())
            coEvery { it.getLocalTrailers(any()) } returns Result.success(emptyList())
            coEvery { it.getThemeVideos(any()) } returns Result.success(emptyList())
        }
        val detailFeed = mockk<DetailFeed>(relaxed = true).also {
            coEvery { it.getSimilarItems(any(), any()) } returns Result.success(emptyList())
        }
        val userDataChanges = mockk<UserDataChanges>(relaxed = true).also {
            every { it.userDataChanges } returns MutableSharedFlow()
        }

        viewModel = DetailViewModel(
            storageProbe = mockk(relaxed = true),
            strings = fakeDetailStrings(),
            detailFeed = detailFeed,
            collectionOperations = mockk(relaxed = true),
            userDataChanges = userDataChanges,
            mediaCatalogueEnrichments = mockk(relaxed = true),
            libraryApiClient = libraryApiClient,
            collectionApiClient = mockk<CollectionApiClient>(relaxed = true),
            userDataMutator = FakeUserDataMutator(mediaDetailProvider),
            mediaDetailProvider = mediaDetailProvider,
            playbackRepository = playbackRepository,
            imageUrlProvider = mockk<ImageUrlProvider>(relaxed = true),
            artworkUrls = ArtworkUrls.EMPTY,
            offlineRepository = mockk(relaxed = true),
            stores = DetailStores(
                projections = projections,
                libraryStore = mockk<LibraryStore>(relaxed = true).also {
                    every { it.library } returns MutableStateFlow(LibrarySlice())
                },
                homeDiscoveryStore = mockk<HomeDiscoveryStore>(relaxed = true).also {
                    every { it.homeDiscovery } returns MutableStateFlow(HomeDiscoverySlice())
                },
                experimentalStore = mockk<ExperimentalStore>(relaxed = true).also {
                    every { it.experimental } returns MutableStateFlow(ExperimentalSlice())
                },
                engineStore = mockk<PlayerEngineStore>(relaxed = true).also {
                    every { it.playerEngine } returns MutableStateFlow(PlayerEngineSlice())
                },
                notificationStore = mockk<NotificationStore>(relaxed = true).also {
                    every { it.notification } returns MutableStateFlow(NotificationSlice())
                },
            ),
            remoteDiscovery = RemoteDiscoveryClients(
                seerrRepository = seerrRepository,
                seerrRequestDelegate = mockk<SeerrRequestDelegate>(relaxed = true),
                arrRepository = mockk<ArrRepository>(relaxed = true),
                offlineModeManager = mockk<OfflineModeManager>(relaxed = true).also {
                    every { it.networkStatus } returns MutableStateFlow(NetworkStatus.Online)
                },
            ),
            audioQueueFacade = audioQueueFacade,
            themeMusicPlayer = themeMusicPlayer,
            actionFactories = DetailActionFactories(
                downloads = DownloadLifecycleActions.Factory(
                    downloadIntake = mockk<DownloadIntake>(relaxed = true),
                    downloadsStore = mockk<DownloadsStore>(relaxed = true),
                    adaptiveBitrateManager = mockk(relaxed = true),
                    downloadRepository = mockk(relaxed = true),
                    downloadWriter = mockk(relaxed = true),
                    policyStore = mockk<SeriesDownloadPolicyStore>(relaxed = true),
                    autoDownloadScheduler = mockk(relaxed = true),
                ),
                resync = ResyncActions.Factory(
                    offlineSyncManager = mockk<OfflineSyncManager>(relaxed = true),
                    downloadIntake = mockk<DownloadIntake>(relaxed = true),
                ),
                playlists = PlaylistTargets.Factory(
                    playlistRepository = playlistRepository,
                    appRuntimeStateStore = mockk<AppRuntimeStateStore>(relaxed = true),
                ),
                watchParty = WatchPartyActions.Factory(
                    syncPlayRepository = mockk<SyncPlayRepository>(relaxed = true),
                    syncPlayManager = mockk<SyncPlayManager>(relaxed = true),
                ),
                metadataAdmin = MetadataAdminActions.Factory(
                    editorRepository = mockk<MetadataEditorRepository>(relaxed = true),
                    libraryFeed = mockk(relaxed = true),
                    authRepository = mockk<AuthRepository>(relaxed = true),
                ),
            ),
            mediaDownloadActions = mediaDownloadActions,
            smartPlayDispatcher = mainDispatcherRule.testDispatcher,
            playlistEntriesReader = playlistEntriesReader,
            offlinePlaylistEntries = offlinePlaylistEntries,
            playlistRepository = playlistRepository,
        )
    }

    private fun stubPlaylistLoaded(id: String = "pl-1", name: String = "Watchlist"): List<PlaylistEntry> {
        val entries = listOf(
            PlaylistEntry(MediaItem(id = "m1", name = "Movie 1", mediaType = MediaType.MOVIE), playlistItemId = "e1"),
            PlaylistEntry(MediaItem(id = "ep1", name = "Ep 1", mediaType = MediaType.EPISODE), playlistItemId = "e2"),
        )
        val snapshot = MediaDetailSnapshot(
            detail = MediaDetail(item = MediaItem(id = id, name = name, mediaType = MediaType.PLAYLIST), canDelete = true),
            context = DetailContext(DetailOrigin.REMOTE, RemoteConnectivity.AVAILABLE, null, null, null),
            capabilities = DetailCapabilities(
                remoteDiscovery = true,
                remoteStreamSelection = true,
                localSubtitleSelection = false,
                localStreamInfo = false,
                personNavigation = true,
                studioNavigation = true,
                smartPlay = true,
                remoteWorkAllowed = true,
                localDownloadManagement = false,
                tagNavigation = true,
                chapters = false,
            ),
            assets = DetailAssets(),
        )
        every { mediaDetailProvider.observe(id) } returns MutableStateFlow(DetailLoadState.Loaded(snapshot))
        return entries
    }

    /** A downloaded playlist opened offline: local origin, discovery off, saved list readable. */
    private fun stubPlaylistOffline(id: String = "pl-1", name: String = "Watchlist") {
        val snapshot = MediaDetailSnapshot(
            detail = MediaDetail(item = MediaItem(id = id, name = name, mediaType = MediaType.PLAYLIST), canDelete = false),
            context = DetailContext(DetailOrigin.LOCAL_OFFLINE_MODE, RemoteConnectivity.BLOCKED, null, null, null),
            capabilities = DetailCapabilities(
                remoteDiscovery = false,
                remoteStreamSelection = false,
                localSubtitleSelection = true,
                localStreamInfo = true,
                personNavigation = false,
                studioNavigation = false,
                smartPlay = false,
                remoteWorkAllowed = false,
                localDownloadManagement = true,
                tagNavigation = false,
                chapters = false,
            ),
            assets = DetailAssets(),
        )
        every { mediaDetailProvider.observe(id) } returns MutableStateFlow(DetailLoadState.Loaded(snapshot))
    }

    private fun entry(id: String, playlistItemId: String) =
        PlaylistEntry(MediaItem(id = id, name = "Item $id", mediaType = MediaType.MOVIE), playlistItemId = playlistItemId)

    private fun playlistIds() = viewModel.uiState.value.playlistState.entries.map { it.item.id }

    private fun selectionAt(index: Int): PlaylistEditSelection =
        viewModel.uiState.value.playlistState.editSelection(index)
            ?: error("No playlist row at index $index")

    /**
     * A two-page playlist whose second page hangs on the returned gate: page 1
     * lands now, [secondPage] (read against the pre-mutation rows) on release,
     * and [afterMutation] answering every later read from page 0 — the re-sweep
     * a superseding mutation owes. Also returns the read offsets.
     */
    private fun stubGatedSecondPage(
        page1: List<PlaylistEntry>,
        secondPage: PlaylistEntriesPage,
        afterMutation: List<PlaylistEntry>,
    ): Pair<CompletableDeferred<Unit>, MutableList<Int>> {
        val page2Gate = CompletableDeferred<Unit>()
        val reads = mutableListOf<Int>()
        coEvery { playlistEntriesReader.getPlaylistEntries("pl-1", startIndex = 0, limit = PLAYLIST_ITEMS_PAGE_SIZE) } coAnswers {
            reads += 0
            Result.success(
                if (reads.size == 1) PlaylistEntriesPage(entries = page1, totalRecordCount = 4)
                else PlaylistEntriesPage(entries = afterMutation, totalRecordCount = afterMutation.size),
            )
        }
        coEvery { playlistEntriesReader.getPlaylistEntries("pl-1", startIndex = 2, limit = PLAYLIST_ITEMS_PAGE_SIZE) } coAnswers {
            reads += 2
            page2Gate.await()
            Result.success(secondPage)
        }
        return page2Gate to reads
    }

    @Test
    fun loadsPlaylistEntries_andSweepsEveryPageOnOpen() = runTest(mainDispatcherRule.testDispatcher) {
        backgroundScope.launch { viewModel.uiState.collect {} }
        val page1 = stubPlaylistLoaded()
        val page2 = listOf(
            PlaylistEntry(MediaItem(id = "m2", name = "Movie 2", mediaType = MediaType.MOVIE), playlistItemId = "e3"),
        )
        coEvery { playlistEntriesReader.getPlaylistEntries("pl-1", startIndex = 0, limit = PLAYLIST_ITEMS_PAGE_SIZE) } returns
            Result.success(PlaylistEntriesPage(entries = page1, totalRecordCount = 3))
        coEvery { playlistEntriesReader.getPlaylistEntries("pl-1", startIndex = 2, limit = PLAYLIST_ITEMS_PAGE_SIZE) } returns
            Result.success(PlaylistEntriesPage(entries = page2, totalRecordCount = 3))

        viewModel.onEvent(DetailUiEvent.LoadItem("pl-1"))
        advanceUntilIdle()

        // One load: every page, in order, no "Load more" step in between.
        assertEquals(listOf("m1", "ep1", "m2"), viewModel.uiState.value.playlistState.entries.map { it.item.id })
        assertFalse(viewModel.uiState.value.playlistState.hasMore)
        assertEquals(PlaylistEntriesPhase.Loaded, viewModel.uiState.value.playlistState.phase)
    }

    @Test
    fun aPageFailingMidSweepKeepsTheRowsThatLanded_andRetryResweeps() = runTest(mainDispatcherRule.testDispatcher) {
        backgroundScope.launch { viewModel.uiState.collect {} }
        val page1 = stubPlaylistLoaded()
        coEvery { playlistEntriesReader.getPlaylistEntries("pl-1", startIndex = 0, limit = PLAYLIST_ITEMS_PAGE_SIZE) } returns
            Result.success(PlaylistEntriesPage(entries = page1, totalRecordCount = 3))
        coEvery { playlistEntriesReader.getPlaylistEntries("pl-1", startIndex = 2, limit = PLAYLIST_ITEMS_PAGE_SIZE) } returns
            Result.failure(RuntimeException("connection lost"))

        viewModel.onEvent(DetailUiEvent.LoadItem("pl-1"))
        advanceUntilIdle()

        assertEquals(listOf("m1", "ep1"), viewModel.uiState.value.playlistState.entries.map { it.item.id })
        assertTrue(viewModel.uiState.value.playlistState.hasMore)
        assertTrue(viewModel.uiState.value.playlistState.phase is PlaylistEntriesPhase.Failed)

        coEvery { playlistEntriesReader.getPlaylistEntries("pl-1", startIndex = 2, limit = PLAYLIST_ITEMS_PAGE_SIZE) } returns
            Result.success(
                PlaylistEntriesPage(
                    entries = listOf(PlaylistEntry(MediaItem(id = "m2", name = "Movie 2", mediaType = MediaType.MOVIE), playlistItemId = "e3")),
                    totalRecordCount = 3,
                ),
            )
        viewModel.onEvent(DetailUiEvent.RetryPlaylistEntries)
        advanceUntilIdle()

        assertEquals(listOf("m1", "ep1", "m2"), viewModel.uiState.value.playlistState.entries.map { it.item.id })
        assertFalse(viewModel.uiState.value.playlistState.hasMore)
        assertEquals(PlaylistEntriesPhase.Loaded, viewModel.uiState.value.playlistState.phase)
    }

    @Test
    fun moveFailure_rollsBackToServerOrderAndEmitsError() = runTest(mainDispatcherRule.testDispatcher) {
        backgroundScope.launch { viewModel.uiState.collect {} }
        val messages = mutableListOf<DetailMessage>()
        backgroundScope.launch { viewModel.messages.collect { messages += it } }
        val entries = stubPlaylistLoaded()
        coEvery { playlistEntriesReader.getPlaylistEntries("pl-1", startIndex = 0, limit = PLAYLIST_ITEMS_PAGE_SIZE) } returns
            Result.success(PlaylistEntriesPage(entries = entries, totalRecordCount = 2))
        coEvery { playlistRepository.movePlaylistItem("pl-1", "e1", 1) } returns Result.failure(RuntimeException("boom"))

        viewModel.onEvent(DetailUiEvent.LoadItem("pl-1"))
        advanceUntilIdle()

        viewModel.onEvent(DetailUiEvent.MovePlaylistEntry(selectionAt(0), 1))
        advanceUntilIdle()

        assertEquals(listOf("m1", "ep1"), viewModel.uiState.value.playlistState.entries.map { it.item.id })
        assertTrue(messages.any { it is DetailMessage.Text && it.text == "boom" })
    }

    @Test
    fun removeEmitsUndoAndRestoreReAddsAndReloads() = runTest(mainDispatcherRule.testDispatcher) {
        backgroundScope.launch { viewModel.uiState.collect {} }
        val messages = mutableListOf<DetailMessage>()
        backgroundScope.launch { viewModel.messages.collect { messages += it } }
        val entries = stubPlaylistLoaded()
        coEvery { playlistEntriesReader.getPlaylistEntries("pl-1", startIndex = 0, limit = PLAYLIST_ITEMS_PAGE_SIZE) } returnsMany listOf(
            Result.success(PlaylistEntriesPage(entries = entries, totalRecordCount = 2)),
            Result.success(PlaylistEntriesPage(entries = entries, totalRecordCount = 2)),
        )
        coEvery { playlistRepository.removeItemsFromPlaylist("pl-1", listOf("e1")) } returns Result.success(Unit)
        coEvery { playlistRepository.addItemsToPlaylist("pl-1", listOf("m1")) } returns Result.success(Unit)

        viewModel.onEvent(DetailUiEvent.LoadItem("pl-1"))
        advanceUntilIdle()

        viewModel.onEvent(DetailUiEvent.RemovePlaylistEntry(selectionAt(0)))
        advanceUntilIdle()

        assertEquals(listOf("ep1"), viewModel.uiState.value.playlistState.entries.map { it.item.id })
        val removedMsg = messages.filterIsInstance<DetailMessage.PlaylistItemRemoved>().single()
        assertEquals("m1", removedMsg.itemId)

        viewModel.onEvent(DetailUiEvent.RestorePlaylistEntry(removedMsg.itemId))
        advanceUntilIdle()

        coVerify { playlistRepository.addItemsToPlaylist("pl-1", listOf("m1")) }
        assertEquals(listOf("m1", "ep1"), viewModel.uiState.value.playlistState.entries.map { it.item.id })
    }

    @Test
    fun thePhaseStaysLoadingUntilTheLastPageLands() = runTest(mainDispatcherRule.testDispatcher) {
        backgroundScope.launch { viewModel.uiState.collect {} }
        val page1 = stubPlaylistLoaded()
        val page2 = PlaylistEntriesPage(entries = listOf(entry("m2", "e3")), totalRecordCount = 3)
        val (page2Gate, _) = stubGatedSecondPage(page1, secondPage = page2, afterMutation = page1 + page2.entries)

        viewModel.onEvent(DetailUiEvent.LoadItem("pl-1"))
        advanceUntilIdle()

        // Page two is still owed, so the sweep is in flight whatever the rows on screen say.
        assertEquals(listOf("m1", "ep1"), playlistIds())
        assertTrue(viewModel.uiState.value.playlistState.phase is PlaylistEntriesPhase.Loading)

        page2Gate.complete(Unit)
        advanceUntilIdle()

        assertEquals(listOf("m1", "ep1", "m2"), playlistIds())
        assertEquals(PlaylistEntriesPhase.Loaded, viewModel.uiState.value.playlistState.phase)
    }

    @Test
    fun aRemoveOnAPartialSweepIsRejected_andTheSweepCompletes() = runTest(mainDispatcherRule.testDispatcher) {
        backgroundScope.launch { viewModel.uiState.collect {} }
        val page1 = stubPlaylistLoaded()
        val page2 = listOf(entry("m2", "e3"), entry("m3", "e4"))
        val (page2Gate, reads) = stubGatedSecondPage(
            page1,
            secondPage = PlaylistEntriesPage(entries = page2, totalRecordCount = 4),
            afterMutation = page1 + page2,
        )

        viewModel.onEvent(DetailUiEvent.LoadItem("pl-1"))
        advanceUntilIdle()

        assertEquals(PlaylistEntriesPhase.Loading, viewModel.uiState.value.playlistState.phase)
        assertFalse(viewModel.uiState.value.playlistState.isCompleteSnapshot)
        viewModel.onEvent(DetailUiEvent.RemovePlaylistEntry(selectionAt(0)))
        advanceUntilIdle()

        coVerify(exactly = 0) { playlistRepository.removeItemsFromPlaylist("pl-1", any()) }
        assertEquals(listOf("m1", "ep1"), playlistIds())
        assertEquals(PlaylistEntriesPhase.Loading, viewModel.uiState.value.playlistState.phase)

        page2Gate.complete(Unit)
        advanceUntilIdle()

        assertEquals(listOf("m1", "ep1", "m2", "m3"), playlistIds())
        assertTrue(viewModel.uiState.value.playlistState.isCompleteSnapshot)
        assertEquals(PlaylistEntriesPhase.Loaded, viewModel.uiState.value.playlistState.phase)
        assertEquals(listOf(0, 2), reads)
    }

    @Test
    fun aMoveOnAPartialSweepIsRejected_andTheSweepCompletes() = runTest(mainDispatcherRule.testDispatcher) {
        backgroundScope.launch { viewModel.uiState.collect {} }
        val page1 = stubPlaylistLoaded()
        val page2 = listOf(entry("m2", "e3"), entry("m3", "e4"))
        val (page2Gate, reads) = stubGatedSecondPage(
            page1,
            secondPage = PlaylistEntriesPage(entries = page2, totalRecordCount = 4),
            afterMutation = page1 + page2,
        )

        viewModel.onEvent(DetailUiEvent.LoadItem("pl-1"))
        advanceUntilIdle()

        assertEquals(PlaylistEntriesPhase.Loading, viewModel.uiState.value.playlistState.phase)
        assertFalse(viewModel.uiState.value.playlistState.isCompleteSnapshot)
        viewModel.onEvent(DetailUiEvent.MovePlaylistEntry(selectionAt(0), 1))
        advanceUntilIdle()

        coVerify(exactly = 0) { playlistRepository.movePlaylistItem(any(), any(), any()) }
        assertEquals(listOf("m1", "ep1"), playlistIds())
        assertEquals(PlaylistEntriesPhase.Loading, viewModel.uiState.value.playlistState.phase)

        page2Gate.complete(Unit)
        advanceUntilIdle()

        assertEquals(listOf("m1", "ep1", "m2", "m3"), playlistIds())
        assertTrue(viewModel.uiState.value.playlistState.isCompleteSnapshot)
        assertEquals(PlaylistEntriesPhase.Loaded, viewModel.uiState.value.playlistState.phase)
        assertEquals(listOf(0, 2), reads)
    }

    @Test
    fun aRemoveOnACompleteListIsOwedNoResweep() = runTest(mainDispatcherRule.testDispatcher) {
        backgroundScope.launch { viewModel.uiState.collect {} }
        val entries = stubPlaylistLoaded()
        val reads = mutableListOf<Int>()
        coEvery { playlistEntriesReader.getPlaylistEntries("pl-1", startIndex = 0, limit = PLAYLIST_ITEMS_PAGE_SIZE) } coAnswers {
            reads += 0
            Result.success(PlaylistEntriesPage(entries = entries, totalRecordCount = 2))
        }
        coEvery { playlistRepository.removeItemsFromPlaylist("pl-1", listOf("e1")) } returns Result.success(Unit)

        viewModel.onEvent(DetailUiEvent.LoadItem("pl-1"))
        advanceUntilIdle()
        viewModel.onEvent(DetailUiEvent.RemovePlaylistEntry(selectionAt(0)))
        advanceUntilIdle()

        assertEquals(listOf("ep1"), playlistIds())
        assertEquals(PlaylistEntriesPhase.Loaded, viewModel.uiState.value.playlistState.phase)
        // No sweep was in flight to supersede: the open sweep's read is the only one.
        assertEquals(listOf(0), reads)
    }

    @Test
    fun aRemoveDuringAReloadOverACompleteListSupersedesIt() = runTest(mainDispatcherRule.testDispatcher) {
        backgroundScope.launch { viewModel.uiState.collect {} }
        val page1 = stubPlaylistLoaded()
        val m2 = entry("m2", "e3")
        val complete = page1 + m2
        val reloadGate = CompletableDeferred<Unit>()
        val reads = mutableListOf<Int>()
        coEvery { playlistEntriesReader.getPlaylistEntries("pl-1", startIndex = 0, limit = PLAYLIST_ITEMS_PAGE_SIZE) } coAnswers {
            val read = reads.size
            reads += 0
            Result.success(
                when (read) {
                    0 -> PlaylistEntriesPage(entries = complete, totalRecordCount = 3)
                    // The undo's reload: in flight, over a list that is already whole.
                    1 -> {
                        reloadGate.await()
                        PlaylistEntriesPage(entries = complete, totalRecordCount = 3)
                    }
                    // The re-sweep the second remove owes.
                    else -> PlaylistEntriesPage(entries = listOf(m2), totalRecordCount = 1)
                },
            )
        }
        coEvery { playlistRepository.removeItemsFromPlaylist("pl-1", listOf("e1")) } returns Result.success(Unit)
        coEvery { playlistRepository.removeItemsFromPlaylist("pl-1", listOf("e2")) } returns Result.success(Unit)
        coEvery { playlistRepository.addItemsToPlaylist("pl-1", listOf("m1")) } returns Result.success(Unit)

        viewModel.onEvent(DetailUiEvent.LoadItem("pl-1"))
        advanceUntilIdle()
        viewModel.onEvent(DetailUiEvent.RemovePlaylistEntry(selectionAt(0)))
        advanceUntilIdle()
        viewModel.onEvent(DetailUiEvent.RestorePlaylistEntry("m1"))
        advanceUntilIdle()

        assertEquals(listOf("ep1", "m2"), playlistIds())
        assertTrue(viewModel.uiState.value.playlistState.isCompleteSnapshot)
        assertEquals(listOf(0, 0), reads)

        viewModel.onEvent(DetailUiEvent.RemovePlaylistEntry(selectionAt(0)))
        advanceUntilIdle()

        assertEquals(listOf("m2"), playlistIds())
        assertEquals(PlaylistEntriesPhase.Loaded, viewModel.uiState.value.playlistState.phase)

        reloadGate.complete(Unit)
        advanceUntilIdle()

        // The superseded reload lands nothing: the removed entry stays removed.
        assertEquals(listOf("m2"), playlistIds())
        assertEquals(listOf(0, 0, 0), reads)
    }

    @Test
    fun aLatePageOfARefreshOverCompleteRowsCannotLandOverAReread() = runTest(mainDispatcherRule.testDispatcher) {
        backgroundScope.launch { viewModel.uiState.collect {} }
        val page1 = stubPlaylistLoaded()
        val page2Gate = CompletableDeferred<Unit>()
        val reads = mutableListOf<Int>()
        var zeroRead = 0
        coEvery { playlistEntriesReader.getPlaylistEntries("pl-1", startIndex = 0, limit = PLAYLIST_ITEMS_PAGE_SIZE) } coAnswers {
            reads += 0
            Result.success(
                when (zeroRead++) {
                    0 -> PlaylistEntriesPage(entries = page1, totalRecordCount = 2)
                    1 -> PlaylistEntriesPage(entries = page1, totalRecordCount = 4)
                    else -> PlaylistEntriesPage(entries = page1 + entry("m3", "e4"), totalRecordCount = 3)
                },
            )
        }
        coEvery { playlistEntriesReader.getPlaylistEntries("pl-1", startIndex = 2, limit = PLAYLIST_ITEMS_PAGE_SIZE) } coAnswers {
            reads += 2
            page2Gate.await()
            Result.success(
                PlaylistEntriesPage(entries = listOf(entry("m2", "e3"), entry("m3", "e4")), totalRecordCount = 4),
            )
        }
        coEvery { playlistRepository.movePlaylistItem("pl-1", "e1", 1) } returns Result.failure(RuntimeException("boom"))

        viewModel.onEvent(DetailUiEvent.LoadItem("pl-1"))
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value.playlistState.isCompleteSnapshot)

        viewModel.onEvent(DetailUiEvent.RetryPlaylistEntries)
        advanceUntilIdle()

        // A refresh over complete rows keeps them editable while page two is in flight.
        assertEquals(PlaylistEntriesPhase.Loading, viewModel.uiState.value.playlistState.phase)
        assertTrue(viewModel.uiState.value.playlistState.isCompleteSnapshot)
        assertEquals(listOf("m1", "ep1"), playlistIds())

        viewModel.onEvent(DetailUiEvent.MovePlaylistEntry(selectionAt(0), 1))
        advanceUntilIdle()

        // The failed move rereads: another client removed m2, the reload sees the newer list.
        assertEquals(listOf("m1", "ep1", "m3"), playlistIds())
        assertTrue(viewModel.uiState.value.playlistState.isCompleteSnapshot)
        assertEquals(PlaylistEntriesPhase.Loaded, viewModel.uiState.value.playlistState.phase)
        assertEquals(listOf(0, 0, 2, 0), reads)

        page2Gate.complete(Unit)
        advanceUntilIdle()

        assertEquals(listOf("m1", "ep1", "m3"), playlistIds())
        assertTrue(viewModel.uiState.value.playlistState.isCompleteSnapshot)
        assertFalse(viewModel.uiState.value.playlistState.hasMore)
        assertEquals(listOf(0, 0, 2, 0), reads)
    }

    @Test
    fun duplicateTokenRowsAreNotEditable_butAUniqueRowWritesOnce() = runTest(mainDispatcherRule.testDispatcher) {
        backgroundScope.launch { viewModel.uiState.collect {} }
        stubPlaylistLoaded()
        val rows = listOf(
            entry("m1", "shared"),
            entry("m2", "unique"),
            entry("m1", "shared"),
        )
        coEvery { playlistEntriesReader.getPlaylistEntries("pl-1", startIndex = 0, limit = PLAYLIST_ITEMS_PAGE_SIZE) } returns
            Result.success(PlaylistEntriesPage(entries = rows, totalRecordCount = 3))
        coEvery { playlistRepository.removeItemsFromPlaylist("pl-1", listOf("unique")) } returns Result.success(Unit)

        viewModel.onEvent(DetailUiEvent.LoadItem("pl-1"))
        advanceUntilIdle()

        viewModel.onEvent(DetailUiEvent.RemovePlaylistEntry(selectionAt(0)))
        advanceUntilIdle()
        coVerify(exactly = 0) { playlistRepository.removeItemsFromPlaylist("pl-1", any()) }

        viewModel.onEvent(DetailUiEvent.MovePlaylistEntry(selectionAt(2), 0))
        advanceUntilIdle()
        coVerify(exactly = 0) { playlistRepository.movePlaylistItem(any(), any(), any()) }

        viewModel.onEvent(DetailUiEvent.RemovePlaylistEntry(selectionAt(1)))
        advanceUntilIdle()

        coVerify(exactly = 1) { playlistRepository.removeItemsFromPlaylist("pl-1", listOf("unique")) }
        assertEquals(listOf("m1", "m1"), playlistIds())
        assertEquals(listOf("shared", "shared"), viewModel.uiState.value.playlistState.entries.map { it.playlistItemId })
    }

    @Test
    fun duplicateMediaIdsWithDistinctTokensSelectAndRemoveTheirOwnOccurrence() = runTest(mainDispatcherRule.testDispatcher) {
        backgroundScope.launch { viewModel.uiState.collect {} }
        stubPlaylistLoaded()
        val rows = listOf(
            PlaylistEntry(MediaItem(id = "m1", name = "Movie 1", mediaType = MediaType.MOVIE), playlistItemId = "e1"),
            PlaylistEntry(MediaItem(id = "m1", name = "Movie 1", mediaType = MediaType.MOVIE), playlistItemId = "e2"),
        )
        coEvery { playlistEntriesReader.getPlaylistEntries("pl-1", startIndex = 0, limit = PLAYLIST_ITEMS_PAGE_SIZE) } returns
            Result.success(PlaylistEntriesPage(entries = rows, totalRecordCount = 2))
        coEvery { playlistRepository.removeItemsFromPlaylist("pl-1", listOf("e2")) } returns Result.success(Unit)

        viewModel.onEvent(DetailUiEvent.LoadItem("pl-1"))
        advanceUntilIdle()

        val first = selectionAt(0)
        val second = selectionAt(1)
        assertEquals("e1", first.entry.playlistItemId)
        assertEquals("e2", second.entry.playlistItemId)
        assertTrue(first != second)

        viewModel.onEvent(DetailUiEvent.RemovePlaylistEntry(second))
        advanceUntilIdle()

        coVerify(exactly = 1) { playlistRepository.removeItemsFromPlaylist("pl-1", listOf("e2")) }
        assertEquals(listOf("m1"), playlistIds())
        assertEquals(listOf("e1"), viewModel.uiState.value.playlistState.entries.map { it.playlistItemId })
    }

    @Test
    fun aSelectionFromBeforeAnEditIsRejected() = runTest(mainDispatcherRule.testDispatcher) {
        backgroundScope.launch { viewModel.uiState.collect {} }
        stubPlaylistLoaded()
        val entries = listOf(entry("m1", "e1"), entry("ep1", "e2"))
        coEvery { playlistEntriesReader.getPlaylistEntries("pl-1", startIndex = 0, limit = PLAYLIST_ITEMS_PAGE_SIZE) } returns
            Result.success(PlaylistEntriesPage(entries = entries, totalRecordCount = 2))
        coEvery { playlistRepository.movePlaylistItem("pl-1", "e1", 1) } returns Result.success(Unit)

        viewModel.onEvent(DetailUiEvent.LoadItem("pl-1"))
        advanceUntilIdle()

        val stale = selectionAt(0)
        viewModel.onEvent(DetailUiEvent.MovePlaylistEntry(stale, 1))
        advanceUntilIdle()
        assertEquals(listOf("ep1", "m1"), playlistIds())

        viewModel.onEvent(DetailUiEvent.MovePlaylistEntry(stale, 1))
        advanceUntilIdle()

        coVerify(exactly = 1) { playlistRepository.movePlaylistItem("pl-1", "e1", 1) }
        assertEquals(listOf("ep1", "m1"), playlistIds())
    }

    @Test
    fun dragAndTvMoveUseTheChosenOccurrenceIdentity() = runTest(mainDispatcherRule.testDispatcher) {
        backgroundScope.launch { viewModel.uiState.collect {} }
        stubPlaylistLoaded()
        val rows = listOf(
            PlaylistEntry(MediaItem(id = "m1", name = "Movie 1", mediaType = MediaType.MOVIE), playlistItemId = "e1"),
            PlaylistEntry(MediaItem(id = "m1", name = "Movie 1", mediaType = MediaType.MOVIE), playlistItemId = "e2"),
            entry("m2", "e3"),
        )
        coEvery { playlistEntriesReader.getPlaylistEntries("pl-1", startIndex = 0, limit = PLAYLIST_ITEMS_PAGE_SIZE) } returns
            Result.success(PlaylistEntriesPage(entries = rows, totalRecordCount = 3))
        coEvery { playlistRepository.movePlaylistItem("pl-1", "e2", 0) } returns Result.success(Unit)
        coEvery { playlistRepository.movePlaylistItem("pl-1", "e2", 1) } returns Result.success(Unit)

        viewModel.onEvent(DetailUiEvent.LoadItem("pl-1"))
        advanceUntilIdle()

        val dragged = selectionAt(1)
        val finalOrder = listOf(rows[1], rows[0], rows[2])
        val destination = finalOrder.destinationIndexFor(dragged)
        assertEquals(0, destination)
        viewModel.onEvent(DetailUiEvent.MovePlaylistEntry(dragged, destination!!))
        advanceUntilIdle()

        coVerify(exactly = 1) { playlistRepository.movePlaylistItem("pl-1", "e2", 0) }
        assertEquals(listOf("e2", "e1", "e3"), viewModel.uiState.value.playlistState.entries.map { it.playlistItemId })

        val tvSelection = selectionAt(0)
        viewModel.onEvent(DetailUiEvent.MovePlaylistEntry(tvSelection, tvSelection.index + 1))
        advanceUntilIdle()

        coVerify(exactly = 1) { playlistRepository.movePlaylistItem("pl-1", "e2", 1) }
        assertEquals(listOf("e1", "e2", "e3"), viewModel.uiState.value.playlistState.entries.map { it.playlistItemId })
    }

    @Test
    fun aSecondEditWhileOneIsInFlightIsRejected_andBusySettles() = runTest(mainDispatcherRule.testDispatcher) {
        backgroundScope.launch { viewModel.uiState.collect {} }
        stubPlaylistLoaded()
        val entries = listOf(entry("m1", "e1"), entry("ep1", "e2"))
        coEvery { playlistEntriesReader.getPlaylistEntries("pl-1", startIndex = 0, limit = PLAYLIST_ITEMS_PAGE_SIZE) } returns
            Result.success(PlaylistEntriesPage(entries = entries, totalRecordCount = 2))
        val gate = CompletableDeferred<Unit>()
        coEvery { playlistRepository.movePlaylistItem("pl-1", "e1", 1) } coAnswers {
            gate.await()
            Result.success(Unit)
        }

        viewModel.onEvent(DetailUiEvent.LoadItem("pl-1"))
        advanceUntilIdle()

        viewModel.onEvent(DetailUiEvent.MovePlaylistEntry(selectionAt(0), 1))
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value.playlistState.isMutating)

        viewModel.onEvent(DetailUiEvent.RemovePlaylistEntry(selectionAt(0)))
        advanceUntilIdle()
        coVerify(exactly = 0) { playlistRepository.removeItemsFromPlaylist(any(), any()) }

        gate.complete(Unit)
        advanceUntilIdle()

        assertFalse(viewModel.uiState.value.playlistState.isMutating)
        assertEquals(listOf("ep1", "m1"), playlistIds())
    }

    @Test
    fun renameAndDeletePlaylistUpdateStateAndEmitDeletedMessage() = runTest(mainDispatcherRule.testDispatcher) {
        backgroundScope.launch { viewModel.uiState.collect {} }
        val messages = mutableListOf<DetailMessage>()
        backgroundScope.launch { viewModel.messages.collect { messages += it } }
        val entries = stubPlaylistLoaded()
        coEvery { playlistEntriesReader.getPlaylistEntries("pl-1", startIndex = 0, limit = PLAYLIST_ITEMS_PAGE_SIZE) } returns
            Result.success(PlaylistEntriesPage(entries = entries, totalRecordCount = 2))
        coEvery { playlistRepository.updatePlaylist("pl-1", "Renamed", "New desc") } returns Result.success(Unit)
        coEvery { playlistRepository.deletePlaylist("pl-1") } returns Result.success(Unit)

        viewModel.onEvent(DetailUiEvent.LoadItem("pl-1"))
        advanceUntilIdle()

        viewModel.onEvent(DetailUiEvent.RenamePlaylist("  Renamed  ", "  New desc  "))
        advanceUntilIdle()
        assertEquals("Renamed", viewModel.uiState.value.detail?.item?.name)
        assertEquals("New desc", viewModel.uiState.value.detail?.item?.overview)

        viewModel.onEvent(DetailUiEvent.DeletePlaylist)
        advanceUntilIdle()
        assertTrue(messages.any { it is DetailMessage.PlaylistDeleted })
    }

    // The saved order the screen's Shuffle permutes: t2 lands before t1.
    private val savedAudioPlaylist = listOf(
        PlaylistEntry(MediaItem(id = "m1", name = "Movie", mediaType = MediaType.MOVIE), "e1"),
        PlaylistEntry(MediaItem(id = "t1", name = "Track 1", mediaType = MediaType.AUDIO), "e2"),
        PlaylistEntry(MediaItem(id = "t2", name = "Track 2", mediaType = MediaType.AUDIO), "e3"),
    )

    private val track1 = MediaItem(id = "t1", name = "Track 1", mediaType = MediaType.AUDIO)
    private val track2 = MediaItem(id = "t2", name = "Track 2", mediaType = MediaType.AUDIO)

    @Test
    fun playPlaylistAudioQueuesTheTracksTheScreenBuiltInTheirOrder() = runTest(mainDispatcherRule.testDispatcher) {
        backgroundScope.launch { viewModel.uiState.collect {} }
        stubPlaylistLoaded()
        coEvery { playlistEntriesReader.getPlaylistEntries("pl-1", startIndex = 0, limit = PLAYLIST_ITEMS_PAGE_SIZE) } returns
            Result.success(PlaylistEntriesPage(entries = savedAudioPlaylist, totalRecordCount = 3))
        coEvery { audioQueueFacade.playTracks(any<List<MediaItem>>(), any(), any(), any(), any()) } returns
            AudioQueueOutcome.Started(emptyList(), startIndex = 0)

        viewModel.onEvent(DetailUiEvent.LoadItem("pl-1"))
        advanceUntilIdle()

        // Shuffle's dispatch list is t2 then t1. The VM queues it as given: a
        // queue rebuilt here from the saved list would play Shuffle in order.
        viewModel.onEvent(DetailUiEvent.PlayPlaylistAudio(tracks = listOf(track2, track1), startIndex = 0))
        advanceUntilIdle()

        coVerify {
            audioQueueFacade.playTracks(
                tracks = match { it.map(MediaItem::id) == listOf("t2", "t1") },
                startIndex = 0,
                shuffled = false,
                albumFallback = "Watchlist",
                imageMaxWidth = any(),
            )
        }
    }

    @Test
    fun playPlaylistAudioClampsAStartIndexPastTheQueueToItsLastTrack() = runTest(mainDispatcherRule.testDispatcher) {
        backgroundScope.launch { viewModel.uiState.collect {} }
        stubPlaylistLoaded()
        coEvery { playlistEntriesReader.getPlaylistEntries("pl-1", startIndex = 0, limit = PLAYLIST_ITEMS_PAGE_SIZE) } returns
            Result.success(PlaylistEntriesPage(entries = savedAudioPlaylist, totalRecordCount = 3))
        coEvery { audioQueueFacade.playTracks(any<List<MediaItem>>(), any(), any(), any(), any()) } returns
            AudioQueueOutcome.Started(emptyList(), startIndex = 0)

        viewModel.onEvent(DetailUiEvent.LoadItem("pl-1"))
        advanceUntilIdle()

        viewModel.onEvent(DetailUiEvent.PlayPlaylistAudio(tracks = listOf(track1, track2), startIndex = 9))
        advanceUntilIdle()

        coVerify {
            audioQueueFacade.playTracks(
                tracks = match { it.map(MediaItem::id) == listOf("t1", "t2") },
                startIndex = 1,
                shuffled = false,
                albumFallback = "Watchlist",
                imageMaxWidth = any(),
            )
        }
    }

    // ── the offline copy: the saved entry list ─────────────────────────

    @Test
    fun offlinePlaylist_readsTheSavedEntryList_andNeverTheServer() = runTest(mainDispatcherRule.testDispatcher) {
        backgroundScope.launch { viewModel.uiState.collect {} }
        val saved = listOf(
            PlaylistEntry(MediaItem(id = "m1", name = "Movie 1", mediaType = MediaType.MOVIE), playlistItemId = "e1"),
            PlaylistEntry(MediaItem(id = "ep1", name = "Ep 1", mediaType = MediaType.EPISODE), playlistItemId = "e2"),
        )
        stubPlaylistOffline()
        coEvery { offlinePlaylistEntries.getPlaylistEntries("pl-1", startIndex = 0, limit = PLAYLIST_ITEMS_PAGE_SIZE) } returns
            PlaylistEntriesPage(entries = saved, totalRecordCount = 2)

        viewModel.onEvent(DetailUiEvent.LoadItem("pl-1"))
        advanceUntilIdle()

        assertEquals(listOf("m1", "ep1"), viewModel.uiState.value.playlistState.entries.map { it.item.id })
        assertEquals(PlaylistEntriesPhase.Loaded, viewModel.uiState.value.playlistState.phase)
        assertFalse(viewModel.uiState.value.playlistState.hasMore)
        coVerify(exactly = 0) { playlistEntriesReader.getPlaylistEntries(any(), any(), any()) }
    }

    @Test
    fun serverPlaylist_neverReadsTheSavedEntryList() = runTest(mainDispatcherRule.testDispatcher) {
        backgroundScope.launch { viewModel.uiState.collect {} }
        val entries = stubPlaylistLoaded()
        coEvery { playlistEntriesReader.getPlaylistEntries("pl-1", startIndex = 0, limit = PLAYLIST_ITEMS_PAGE_SIZE) } returns
            Result.success(PlaylistEntriesPage(entries = entries, totalRecordCount = 2))

        viewModel.onEvent(DetailUiEvent.LoadItem("pl-1"))
        advanceUntilIdle()

        assertEquals(listOf("m1", "ep1"), viewModel.uiState.value.playlistState.entries.map { it.item.id })
        coVerify(exactly = 0) { offlinePlaylistEntries.getPlaylistEntries(any(), any(), any()) }
    }

    @Test
    fun offlinePlaylist_retryRereadsTheSavedListWithDiscoveryOff() = runTest(mainDispatcherRule.testDispatcher) {
        backgroundScope.launch { viewModel.uiState.collect {} }
        val saved = listOf(
            PlaylistEntry(MediaItem(id = "m1", name = "Movie 1", mediaType = MediaType.MOVIE), playlistItemId = "e1"),
        )
        stubPlaylistOffline()
        coEvery { offlinePlaylistEntries.getPlaylistEntries("pl-1", startIndex = 0, limit = PLAYLIST_ITEMS_PAGE_SIZE) } throws
            IllegalStateException("database closed")

        viewModel.onEvent(DetailUiEvent.LoadItem("pl-1"))
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value.playlistState.phase is PlaylistEntriesPhase.Failed)

        coEvery { offlinePlaylistEntries.getPlaylistEntries("pl-1", startIndex = 0, limit = PLAYLIST_ITEMS_PAGE_SIZE) } returns
            PlaylistEntriesPage(entries = saved, totalRecordCount = 1)

        viewModel.onEvent(DetailUiEvent.RetryPlaylistEntries)
        advanceUntilIdle()

        assertEquals(listOf("m1"), viewModel.uiState.value.playlistState.entries.map { it.item.id })
        assertEquals(PlaylistEntriesPhase.Loaded, viewModel.uiState.value.playlistState.phase)
        coVerify(exactly = 0) { playlistEntriesReader.getPlaylistEntries(any(), any(), any()) }
    }

    @Test
    fun playPlaylistAudioStartsNothingForAnEmptyQueue() = runTest(mainDispatcherRule.testDispatcher) {
        // The offline copy with no track on the device: the screen's Play set
        // is empty, and an empty queue starts nothing.
        backgroundScope.launch { viewModel.uiState.collect {} }
        stubPlaylistOffline()
        val saved = listOf(
            PlaylistEntry(MediaItem(id = "t1", name = "Track 1", mediaType = MediaType.AUDIO), playlistItemId = "e1"),
        )
        coEvery { offlinePlaylistEntries.getPlaylistEntries("pl-1", startIndex = 0, limit = PLAYLIST_ITEMS_PAGE_SIZE) } returns
            PlaylistEntriesPage(entries = saved, totalRecordCount = 1)
        every { mediaDownloadActions.downloadedIds } returns MutableStateFlow(emptySet())

        viewModel.onEvent(DetailUiEvent.LoadItem("pl-1"))
        advanceUntilIdle()

        viewModel.onEvent(DetailUiEvent.PlayPlaylistAudio(tracks = emptyList(), startIndex = 0))
        advanceUntilIdle()

        coVerify(exactly = 0) { audioQueueFacade.playTracks(any(), any(), any(), any(), any()) }
    }
}

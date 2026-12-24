package com.raulshma.jellyplay.feature.details

import com.raulshma.jellyplay.core.data.offline.OfflineModeManager
import com.raulshma.jellyplay.core.data.playback.AudioQueueFacade
import com.raulshma.jellyplay.core.data.playback.AudioQueueOutcome
import com.raulshma.jellyplay.core.data.playback.AdaptiveBitrateManager
import com.raulshma.jellyplay.core.data.repository.ArrRepository
import com.raulshma.jellyplay.core.data.repository.AppliedMutation
import com.raulshma.jellyplay.core.data.repository.AuthRepository
import com.raulshma.jellyplay.core.data.repository.DetailLoadState
import com.raulshma.jellyplay.core.data.repository.DetailLoadError
import com.raulshma.jellyplay.core.data.repository.DownloadRepository
import com.raulshma.jellyplay.core.data.repository.MediaDetailProvider
import com.raulshma.jellyplay.core.data.repository.MetadataEditorRepository
import com.raulshma.jellyplay.core.network.api.LibraryApiClient
import com.raulshma.jellyplay.core.data.repository.MediaCatalogueEnrichments
import com.raulshma.jellyplay.core.data.repository.DetailFeed
import com.raulshma.jellyplay.core.data.repository.UserDataChanges
import com.raulshma.jellyplay.core.data.repository.PlaylistRepository
import com.raulshma.jellyplay.core.data.repository.OfflineRepository
import com.raulshma.jellyplay.core.data.repository.PlaybackRepository
import com.raulshma.jellyplay.core.data.repository.SeerrRepository
import com.raulshma.jellyplay.core.data.repository.SeriesDownloadPolicyStore
import com.raulshma.jellyplay.core.data.repository.SyncPlayRepository
import com.raulshma.jellyplay.core.data.download.DownloadIntake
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
import com.raulshma.jellyplay.core.model.MediaSegment
import com.raulshma.jellyplay.core.model.MediaSegmentType
import com.raulshma.jellyplay.core.model.MediaType
import com.raulshma.jellyplay.core.model.NetworkStatus
import com.raulshma.jellyplay.core.model.RemoteConnectivity
import com.raulshma.jellyplay.core.model.UserDataChange
import com.raulshma.jellyplay.core.model.seerr.SeerrPreferences
import com.raulshma.jellyplay.core.testfixtures.FakeUserDataMutator
import com.raulshma.jellyplay.core.testfixtures.MainDispatcherRule
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.Runs
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.BeforeTest
import kotlin.test.Test
import com.raulshma.jellyplay.feature.details.generated.resources.Res
import com.raulshma.jellyplay.feature.details.generated.resources.detail_error_access_denied
import com.raulshma.jellyplay.feature.details.generated.resources.detail_error_unavailable_offline
import com.raulshma.jellyplay.feature.details.generated.resources.detail_instant_mix_empty
import com.raulshma.jellyplay.feature.details.generated.resources.detail_instant_mix_failed
import com.raulshma.jellyplay.feature.details.generated.resources.detail_msg_couldnt_update_favorite
import org.junit.Rule

@OptIn(ExperimentalCoroutinesApi::class)
class DetailViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()


    private val strings = fakeDetailStrings()

    // Only the collaborators the tests actually stub or verify stay as fields;
    // ctor-only collaborators are built inline in [buildViewModel], and the
    // download/playlist/collection/resync/offline-delete collaborators never
    // appear at all (they live behind DetailActionFactories as un-stubbed
    // relaxed mocks — no VM test exercises those helpers directly; their own
    // suites do).
    private lateinit var detailFeed: DetailFeed
    private lateinit var userDataChanges: UserDataChanges
    private lateinit var libraryApiClient: LibraryApiClient
    private lateinit var mediaDetailProvider: MediaDetailProvider
    private lateinit var userDataMutator: FakeUserDataMutator
    private lateinit var playbackRepository: PlaybackRepository
    private lateinit var offlineRepository: OfflineRepository
    private lateinit var libraryStore: LibraryStore
    private lateinit var offlineModeManager: OfflineModeManager
    private lateinit var seerrRepository: SeerrRepository
    private lateinit var audioQueueFacade: AudioQueueFacade
    private lateinit var themeMusicPlayer: DetailThemeMusic

    private lateinit var viewModel: DetailViewModel

    /** Per-item provider flow, so tests can emit Loaded/Error/attachment ticks. */
    private val providerFlows = mutableMapOf<String, MutableStateFlow<DetailLoadState>>()

    /** Hot flow behind userDataChanges.userDataChanges; tests emit into it. */
    private val userDataEvents = MutableSharedFlow<UserDataChange>(extraBufferCapacity = 64)

    @BeforeTest
    fun setUp() {
        detailFeed = mockk(relaxed = true)
        userDataChanges = mockk(relaxed = true)

        libraryApiClient = mockk(relaxed = true)
        mediaDetailProvider = mockk(relaxed = false)
        playbackRepository = mockk(relaxed = true)
        offlineRepository = mockk(relaxed = true)
        libraryStore = mockk(relaxed = true)
        every { libraryStore.library } returns MutableStateFlow(LibrarySlice())
        offlineModeManager = mockk(relaxed = true)
        seerrRepository = mockk(relaxed = true)
        audioQueueFacade = mockk()
        themeMusicPlayer = mockk(relaxed = true)
        // The VM folds the seam's playing flow into uiState — a real
        // StateFlow, not a relaxed mock.
        every { themeMusicPlayer.isPlaying } returns MutableStateFlow(false)

        every { seerrRepository.preferences } returns MutableStateFlow(SeerrPreferences())
        // Default: online. Prevents the Seerr Local-skip from falsely firing on
        // a relaxed-mock NetworkStatus when a REMOTE snapshot triggers discovery.
        every { offlineModeManager.networkStatus } returns MutableStateFlow(NetworkStatus.Online)
        // Default stub for the similar-items fetch so the REMOTE side-effect launch
        // doesn't crash casting the relaxed-mock default.
        coEvery { detailFeed.getSimilarItems(any(), any()) } returns Result.success(emptyList())
        // Default stub for the special-features fetch so its REMOTE side-effect
        // launch doesn't crash casting the relaxed-mock Result default. Individual
        // tests override this to drive the specialFeatures list.
        coEvery { libraryApiClient.getSpecialFeatures(any()) } returns Result.success(emptyList())
        // The "Airing next" strip fetch — empty keeps the strip absent.
        // Individual tests override.
        coEvery { libraryApiClient.getUpcoming(any(), any(), any()) } returns Result.success(emptyList())
        // The merged trailer list's local leg — empty keeps the list
        // remote-only (the remote-only shape). Individual tests override.
        coEvery { libraryApiClient.getLocalTrailers(any()) } returns Result.success(emptyList())
        // The ambient ThemeVideo leg — empty keeps the hero on the
        // embed/static (every embed/static shape). Individual tests override.
        coEvery { libraryApiClient.getThemeVideos(any()) } returns Result.success(emptyList())
        // Default stub for the media-segments pre-warm fetch so its REMOTE
        // side-effect launch doesn't crash casting the relaxed-mock Result default.
        // Individual tests override this to drive the availability booleans.
        coEvery { playbackRepository.getMediaSegments(any()) } returns Result.success(emptyList())
        // Default stubs for the TMDB straight-fetches (trailers/reviews; these run
        // even with Seerr disconnected) so the discovery launch doesn't crash
        // casting the relaxed-mock Result default. Individual tests override these.
        coEvery { seerrRepository.getTmdbVideos(any(), any()) } returns Result.success(emptyList())
        coEvery { seerrRepository.getTmdbReviews(any(), any()) } returns Result.success(emptyList())
        // The externalRatings enrichment's Seerr leg — an empty payload
        // keeps every fallback behavior (the strip falls through to the TMDB
        // seam, unwired in this harness, and stays absent).
        coEvery { seerrRepository.getRatings(any(), any()) } returns
            Result.success(com.raulshma.jellyplay.core.model.seerr.SeerrRatings())
        // Provider refresh is a no-op by default; tests that drive refresh override.
        coEvery { mediaDetailProvider.refresh(any()) } returns Unit
        every { userDataChanges.userDataChanges } returns userDataEvents
        // Successful user-data mutations update the provider's active replay
        // snapshot in production; most tests only exercise the ViewModel state.
        coEvery { mediaDetailProvider.applyOptimisticItemState(any(), any(), any()) } returns Unit
        // loadItemInternal invalidates the previous series through the provider on
        // re-entry; stub it as a no-op so strict-mock calls don't throw.
        every { mediaDetailProvider.invalidate(any()) } just Runs

        // Behavior fake (see FakeUserDataMutator): mirrors the real module's
        // success path so mutation tests drive the same observable sequence.
        userDataMutator = FakeUserDataMutator(mediaDetailProvider)

        buildViewModel()
    }

    /**
     * Constructs (or reconstructs) the [DetailViewModel] under test. Tests that
     * need to flip a stub the uiState combine captures at construction time
     * override the stub first, then call this to rebuild. Ctor-only
     * collaborators (and the helper factories' download/playlist/collection/
     * resync/watch-party dependencies) are inline relaxed mocks — they take no
     * stubs because no VM test drives them.
     */
    private fun buildViewModel() {
        val projections = mockk<PreferenceProjections>(relaxed = true)
        every { projections.detailPreferences } returns MutableStateFlow(DetailPreferences())
        val homeDiscoveryStore = mockk<HomeDiscoveryStore>(relaxed = true)
        every { homeDiscoveryStore.homeDiscovery } returns MutableStateFlow(HomeDiscoverySlice())
        val experimentalStore = mockk<ExperimentalStore>(relaxed = true)
        every { experimentalStore.experimental } returns MutableStateFlow(ExperimentalSlice())
        val engineStore = mockk<PlayerEngineStore>(relaxed = true)
        every { engineStore.playerEngine } returns MutableStateFlow(PlayerEngineSlice())
        val actionFactories = DetailActionFactories(
            downloads = DownloadLifecycleActions.Factory(
                downloadIntake = mockk(relaxed = true),
                downloadsStore = mockk(relaxed = true),
                adaptiveBitrateManager = mockk(relaxed = true),
                downloadRepository = mockk(relaxed = true),
                downloadWriter = mockk(relaxed = true),
                policyStore = mockk<SeriesDownloadPolicyStore>(relaxed = true),
                autoDownloadScheduler = mockk(relaxed = true),
            ),
            resync = ResyncActions.Factory(
                offlineSyncManager = mockk(relaxed = true),
                downloadIntake = mockk(relaxed = true),
            ),
            playlists = PlaylistTargets.Factory(
                playlistRepository = mockk<PlaylistRepository>(relaxed = true),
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
        )
        viewModel = DetailViewModel(
            storageProbe = mockk<DetailStorageProbe>(relaxed = true),
            strings = strings,
            detailFeed = detailFeed,
            collectionOperations = mockk(relaxed = true),
            userDataChanges = userDataChanges,
            mediaCatalogueEnrichments = object : MediaCatalogueEnrichments {
                override suspend fun getTags(parentId: String?) = Result.success(emptyList<String>())
                override suspend fun getBoxSetsContaining(itemId: String) =
                    Result.success(emptyList<com.raulshma.jellyplay.core.model.CollectionSummary>())
            },
            libraryApiClient = libraryApiClient,
            collectionApiClient = mockk<com.raulshma.jellyplay.core.network.api.CollectionApiClient>(relaxed = true),
            userDataMutator = userDataMutator,
            mediaDetailProvider = mediaDetailProvider,
            playbackRepository = playbackRepository,
            imageUrlProvider = mockk<ImageUrlProvider>(relaxed = true),
            artworkUrls = ArtworkUrls.EMPTY,
            offlineRepository = offlineRepository,
            stores = DetailStores(
                projections = projections,
                libraryStore = libraryStore,
                homeDiscoveryStore = homeDiscoveryStore,
                experimentalStore = experimentalStore,
                engineStore = engineStore,
                notificationStore = mockk<com.raulshma.jellyplay.core.datastore.notification.NotificationStore>(relaxed = true).also {
                    every { it.notification } returns MutableStateFlow(
                        com.raulshma.jellyplay.core.datastore.notification.NotificationSlice(),
                    )
                },
            ),
            remoteDiscovery = RemoteDiscoveryClients(
                seerrRepository = seerrRepository,
                seerrRequestDelegate = mockk<SeerrRequestDelegate>(relaxed = true),
                arrRepository = mockk<ArrRepository>(relaxed = true) {
                    coEvery { resolveServers() } returns
                        Result.success(com.raulshma.jellyplay.core.model.arr.ArrServiceSummary())
                },
                offlineModeManager = offlineModeManager,
            ),
            audioQueueFacade = audioQueueFacade,
            themeMusicPlayer = themeMusicPlayer,
            actionFactories = actionFactories,
            mediaDownloadActions = mockk<com.raulshma.jellyplay.core.data.download.MediaDownloadActions>(relaxed = true),
            // Smart-play resolution rides the test scheduler: the production
            // Default-dispatcher launch races `advanceUntilIdle` (the flake in
            // smartPlay_resumeTakesPrecedenceOverNextUp), the injected
            // dispatcher makes the post-load uiState read deterministic.
            smartPlayDispatcher = mainDispatcherRule.testDispatcher,
        )
    }

    /**
     * Creates (or fetches) the controllable [MutableStateFlow] the fake provider
     * emits for [itemId], and wires `mediaDetailProvider.observe(itemId)` to it.
     */
    private fun stubProvider(
        itemId: String,
        initial: DetailLoadState = DetailLoadState.Loading,
    ): MutableStateFlow<DetailLoadState> {
        val flow = MutableStateFlow(initial)
        providerFlows[itemId] = flow
        every { mediaDetailProvider.observe(itemId) } returns flow
        return flow
    }

    /** Mirrors the provider's optimistic item rewrite for re-entry tests. */
    private fun stubOptimisticItemState(
        itemId: String,
        flow: MutableStateFlow<DetailLoadState>,
    ) {
        coEvery {
            mediaDetailProvider.applyOptimisticItemState(itemId, any(), any())
        } coAnswers {
            val isFavorite = args[1] as Boolean?
            val isPlayed = args[2] as Boolean?
            val current = (flow.value as DetailLoadState.Loaded).snapshot
            val currentItem = current.detail.item
            val updateItem: (MediaItem) -> MediaItem = { item ->
                if (item.id == itemId) {
                    item.copy(
                        isFavorite = isFavorite ?: item.isFavorite,
                        isPlayed = isPlayed ?: item.isPlayed,
                        playbackPositionTicks = if (isPlayed != null) 0L else item.playbackPositionTicks,
                    )
                } else item
            }
            flow.value = DetailLoadState.Loaded(
                current.copy(
                    detail = current.detail.copy(
                        item = if (currentItem.id == itemId) updateItem(currentItem) else currentItem,
                    ),
                    episodesBySeason = current.episodesBySeason.mapValues { (_, episodes) ->
                        episodes.map { episode ->
                            if (episode.id == itemId) updateItem(episode) else episode
                        }
                    },
                    sortedEpisodes = current.sortedEpisodes.map { episode ->
                        if (episode.id == itemId) updateItem(episode) else episode
                    },
                ),
            )
        }
    }

    // ── Snapshot builders ────────────────────────────────────────────────

    /** A REMOTE-origin Loaded snapshot with discovery/stream capabilities on. */
    private fun remoteSnapshot(
        detail: MediaDetail,
        seasons: List<MediaItem> = emptyList(),
        episodesBySeason: Map<String, List<MediaItem>> = emptyMap(),
        fetchedSeasonIds: Set<String> = emptySet(),
        sortedEpisodes: List<MediaItem> = episodesBySeason.values.flatten(),
        albumTracks: List<MediaItem> = emptyList(),
        contentGeneration: Long = 0L,
        download: com.raulshma.jellyplay.core.model.DownloadAttachment? = null,
    ): DetailLoadState.Loaded = DetailLoadState.Loaded(
        MediaDetailSnapshot(
            detail = detail,
            context = DetailContext(
                origin = DetailOrigin.REMOTE,
                connectivity = RemoteConnectivity.AVAILABLE,
                download = download,
                syncState = null,
                seriesAggregate = null,
            ),
            capabilities = DetailCapabilities(
                remoteDiscovery = true,
                remoteStreamSelection = true,
                localSubtitleSelection = false,
                localStreamInfo = false,
                personNavigation = true,
                studioNavigation = detail.studios.isNotEmpty(),
                smartPlay = true,
                remoteWorkAllowed = true,
                localDownloadManagement = download?.isCompleted == true,
                tagNavigation = true,
                chapters = detail.chapters.isNotEmpty(),
            ),
            assets = DetailAssets(),
            seasons = seasons,
            episodesBySeason = episodesBySeason,
            fetchedSeasonIds = fetchedSeasonIds,
            sortedEpisodes = sortedEpisodes,
            albumTracks = albumTracks,
            localSubtitles = emptyList(),
            contentGeneration = contentGeneration,
        ),
    )

    /** A LOCAL-origin Loaded snapshot (offline mode fallback). Discovery off. */
    private fun localSnapshot(
        detail: MediaDetail,
        seasons: List<MediaItem> = emptyList(),
        episodesBySeason: Map<String, List<MediaItem>> = emptyMap(),
        fetchedSeasonIds: Set<String> = emptySet(),
        sortedEpisodes: List<MediaItem> = episodesBySeason.values.flatten(),
        albumTracks: List<MediaItem> = emptyList(),
        localSubtitles: List<com.raulshma.jellyplay.core.model.LocalSubtitleOption> = emptyList(),
        contentGeneration: Long = 0L,
    ): DetailLoadState.Loaded = DetailLoadState.Loaded(
        MediaDetailSnapshot(
            detail = detail,
            context = DetailContext(
                origin = DetailOrigin.LOCAL_OFFLINE_MODE,
                connectivity = RemoteConnectivity.BLOCKED,
                download = null,
                syncState = null,
                seriesAggregate = null,
            ),
            capabilities = DetailCapabilities(
                remoteDiscovery = false,
                remoteStreamSelection = false,
                localSubtitleSelection = localSubtitles.isNotEmpty(),
                localStreamInfo = false,
                personNavigation = false,
                studioNavigation = false,
                smartPlay = false,
                remoteWorkAllowed = false,
                localDownloadManagement = false,
                tagNavigation = false,
                chapters = false,
            ),
            assets = DetailAssets(),
            seasons = seasons,
            episodesBySeason = episodesBySeason,
            fetchedSeasonIds = fetchedSeasonIds,
            sortedEpisodes = sortedEpisodes,
            albumTracks = albumTracks,
            localSubtitles = localSubtitles,
            contentGeneration = contentGeneration,
        ),
    )

    // ── Load state ───────────────────────────────────────────────────────

    @Test
    fun loadItem_failure_setsErrorMessage() = runTest(mainDispatcherRule.testDispatcher) {
        backgroundScope.launch { viewModel.uiState.collect { /* warm */ } }
        val flow = stubProvider("m1", DetailLoadState.Error(DetailLoadError("boom")))

        viewModel.onEvent(DetailUiEvent.LoadItem("m1"))
        advanceUntilIdle()

        val err = viewModel.uiState.value.loadState
        assertTrue(err is DetailUiLoadState.Error)
        assertEquals("boom", (err as DetailUiLoadState.Error).message)
        assertFalse((err as DetailUiLoadState.Error).unavailableOffline)
        assertNull(viewModel.uiState.value.detail)
        // The flow was consumed.
        assertNotNull(flow)
    }

    @Test
    fun loadItem_unavailableOffline_setsUnavailableMessage() = runTest(mainDispatcherRule.testDispatcher) {
        backgroundScope.launch { viewModel.uiState.collect { /* warm */ } }
        stubProvider("m1", DetailLoadState.Error(DetailLoadError("x", isUnavailableOffline = true)))

        viewModel.onEvent(DetailUiEvent.LoadItem("m1"))
        advanceUntilIdle()

        val err = viewModel.uiState.value.loadState as DetailUiLoadState.Error
        assertEquals(strings.get(Res.string.detail_error_unavailable_offline), err.message)
        assertFalse(err.accessDenied)
        assertTrue(err.unavailableOffline)
    }

    @Test
    fun loadItem_accessDenied_setsAccessDeniedFlag() = runTest(mainDispatcherRule.testDispatcher) {
        backgroundScope.launch { viewModel.uiState.collect { /* warm */ } }
        stubProvider(
            "m1",
            DetailLoadState.Error(DetailLoadError("x", isAccessDenied = true)),
        )

        viewModel.onEvent(DetailUiEvent.LoadItem("m1"))
        advanceUntilIdle()

        val err = viewModel.uiState.value.loadState as DetailUiLoadState.Error
        assertTrue(err.accessDenied)
        assertEquals(strings.get(Res.string.detail_error_access_denied), err.message)
        assertFalse(err.unavailableOffline)
    }

    @Test
    fun loadItem_movie_clearsSmartPlayTarget() = runTest(mainDispatcherRule.testDispatcher) {
        backgroundScope.launch { viewModel.uiState.collect { /* warm */ } }
        stubProvider(
            "m1",
            remoteSnapshot(MediaDetail(item = MediaItem(id = "m1", name = "Movie", mediaType = MediaType.MOVIE))),
        )

        viewModel.onEvent(DetailUiEvent.LoadItem("m1"))
        advanceUntilIdle()

        assertNotNull(viewModel.uiState.value.detail)
        assertNull(viewModel.uiState.value.late.smartPlayTarget)
    }

    // ---- Navigation reset (DetailUiState.clearedForReload) -----------------
    // Pins the episodes-family bug fix: the former inline reset cleared
    // seasons/episodes/fetchedSeasonIds but NOT sortedEpisodes, so the
    // previous series' canonical episode list survived navigation (and fed
    // smart-play resolution for the next item).

    @Test
    fun navigation_clearsSortedEpisodesFromPreviousItem() = runTest(mainDispatcherRule.testDispatcher) {
        backgroundScope.launch { viewModel.uiState.collect { /* warm */ } }
        val season = MediaItem(id = "season1", name = "Season 1", mediaType = MediaType.SEASON, indexNumber = 1)
        val ep1 = episode("e1", 1, 1, isPlayed = false)
        val ep2 = episode("e2", 1, 2, isPlayed = false)
        stubSeries("s1", season, listOf(ep1, ep2))

        viewModel.onEvent(DetailUiEvent.LoadItem("s1"))
        advanceUntilIdle()
        // Precondition: the series screen holds the sorted episode list.
        assertEquals(listOf("e1", "e2"), viewModel.uiState.value.sortedEpisodes.map { it.id })

        // Navigate to a new item whose provider flow never emits Loaded, so
        // the post-reset state (not a subsequent reduction) is observed.
        stubProvider("m2")
        viewModel.onEvent(DetailUiEvent.LoadItem("m2"))
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertTrue(state.sortedEpisodes.isEmpty(), "previous item's sortedEpisodes must not survive navigation")
        assertTrue(state.seasons.isEmpty())
        assertTrue(state.episodes.isEmpty())
        assertNull(state.detail)
        assertTrue(state.loadState is DetailUiLoadState.Loading)
    }

    @Test
    fun forceRefresh_clearsSortedEpisodesButKeepsDetailVisible() = runTest(mainDispatcherRule.testDispatcher) {
        backgroundScope.launch { viewModel.uiState.collect { /* warm */ } }
        val season = MediaItem(id = "season1", name = "Season 1", mediaType = MediaType.SEASON, indexNumber = 1)
        val ep1 = episode("e1", 1, 1, isPlayed = false)
        stubSeries("s1", season, listOf(ep1))

        viewModel.onEvent(DetailUiEvent.LoadItem("s1"))
        advanceUntilIdle()
        assertEquals(listOf("e1"), viewModel.uiState.value.sortedEpisodes.map { it.id })

        // Hold the provider's refresh open so the in-flight state is observable.
        val gate = CompletableDeferred<Unit>()
        coEvery { mediaDetailProvider.refresh("s1") } coAnswers { gate.await() }

        viewModel.onEvent(DetailUiEvent.ForceRefresh)
        advanceUntilIdle()

        // Declared survivors: the detail stays visible under Refreshing; the
        // content slices (sortedEpisodes included) clear so fresh data
        // replaces them wholesale.
        val state = viewModel.uiState.value
        assertNotNull(state.detail)
        assertTrue(state.loadState is DetailUiLoadState.Refreshing)
        assertTrue(state.sortedEpisodes.isEmpty())
        assertTrue(state.episodes.isEmpty())

        gate.complete(Unit)
        advanceUntilIdle()
    }

    // ---- Pull-to-refresh ---------------------------------------------------
    // The VM now delegates cache invalidation + refetch to MediaDetailProvider.refresh;
    // per-type invalidation is owned by the provider (covered by
    // UnifiedMediaDetailProviderImplTest). These tests assert the VM-level
    // delegation, content-visibility, and error-surfacing behaviour.

    @Test
    fun forceRefresh_withoutLoadedDetail_isNoOp() = runTest(mainDispatcherRule.testDispatcher) {
        backgroundScope.launch { viewModel.uiState.collect { /* warm */ } }

        viewModel.onEvent(DetailUiEvent.ForceRefresh)
        advanceUntilIdle()

        coVerify(exactly = 0) { mediaDetailProvider.refresh(any()) }
        assertFalse(viewModel.uiState.value.loadState is DetailUiLoadState.Refreshing)
    }

    @Test
    fun forceRefresh_keepsContentVisibleWhileRefetching() = runTest(mainDispatcherRule.testDispatcher) {
        backgroundScope.launch { viewModel.uiState.collect { /* warm */ } }
        val flow = stubProvider("m1")
        flow.value = remoteSnapshot(
            MediaDetail(item = MediaItem(id = "m1", name = "Movie", mediaType = MediaType.MOVIE)),
        )

        viewModel.onEvent(DetailUiEvent.LoadItem("m1"))
        advanceUntilIdle()

        // Hold the provider's refresh open so the in-flight state is observable.
        val gate = CompletableDeferred<Unit>()
        coEvery { mediaDetailProvider.refresh("m1") } coAnswers { gate.await() }

        viewModel.onEvent(DetailUiEvent.ForceRefresh)
        advanceUntilIdle()

        // Unlike loadItem, the detail must stay on screen during the refresh —
        // no full-screen loading state, just the pull-to-refresh indicator.
        assertNotNull(viewModel.uiState.value.detail)
        assertTrue(viewModel.uiState.value.loadState is DetailUiLoadState.Refreshing)
        assertFalse(viewModel.uiState.value.loadState is DetailUiLoadState.Loading)

        gate.complete(Unit)
        advanceUntilIdle()
        assertFalse(viewModel.uiState.value.loadState is DetailUiLoadState.Refreshing)
        assertEquals("m1", viewModel.uiState.value.detail?.item?.id)
    }

    @Test
    fun forceRefresh_delegatesToProviderRefresh() = runTest(mainDispatcherRule.testDispatcher) {
        backgroundScope.launch { viewModel.uiState.collect { /* warm */ } }
        val flow = stubProvider("m1")
        flow.value = remoteSnapshot(
            MediaDetail(item = MediaItem(id = "m1", name = "Movie", mediaType = MediaType.MOVIE)),
        )

        viewModel.onEvent(DetailUiEvent.LoadItem("m1"))
        advanceUntilIdle()

        viewModel.onEvent(DetailUiEvent.ForceRefresh)
        advanceUntilIdle()

        // The VM delegates invalidation + refetch to the provider (called once).
        coVerify(exactly = 1) { mediaDetailProvider.refresh("m1") }
        assertFalse(viewModel.uiState.value.loadState is DetailUiLoadState.Refreshing)
    }

    @Test
    fun forceRefresh_series_dropsCatalogueSnapshotForReEntry() = runTest(mainDispatcherRule.testDispatcher) {
        backgroundScope.launch { viewModel.uiState.collect { /* warm */ } }
        val season = MediaItem(id = "season1", name = "Season 1", mediaType = MediaType.SEASON, indexNumber = 1)
        stubSeries("s1", season, listOf(episode("e1", 1, 1, isPlayed = false)))

        viewModel.onEvent(DetailUiEvent.LoadItem("s1"))
        advanceUntilIdle()

        viewModel.onEvent(DetailUiEvent.ForceRefresh)
        advanceUntilIdle()

        // The reset invalidates the current series through the provider so
        // re-entry reloads rather than serving a stale snapshot.
        io.mockk.verify(atLeast = 1) { mediaDetailProvider.invalidate("s1") }
        coVerify(exactly = 1) { mediaDetailProvider.refresh("s1") }
    }

    @Test
    fun forceRefresh_refetchFailure_surfacesErrorAndClearsIndicator() = runTest(mainDispatcherRule.testDispatcher) {
        backgroundScope.launch { viewModel.uiState.collect { /* warm */ } }
        val flow = stubProvider("m1")
        flow.value = remoteSnapshot(
            MediaDetail(item = MediaItem(id = "m1", name = "Movie", mediaType = MediaType.MOVIE)),
        )
        viewModel.onEvent(DetailUiEvent.LoadItem("m1"))
        advanceUntilIdle()

        // The provider's re-resolution fails: emit Error.
        flow.value = DetailLoadState.Error(DetailLoadError("boom"))
        viewModel.onEvent(DetailUiEvent.ForceRefresh)
        advanceUntilIdle()

        assertFalse(viewModel.uiState.value.loadState is DetailUiLoadState.Refreshing)
        val err = viewModel.uiState.value.loadState as DetailUiLoadState.Error
        assertEquals("boom", err.message)
    }

    @Test
    fun smartPlay_seriesWithUnplayedFirstEpisode_showsPlayLabel() = runTest(mainDispatcherRule.testDispatcher) {
        backgroundScope.launch { viewModel.uiState.collect { /* warm */ } }
        val season = MediaItem(id = "season1", name = "Season 1", mediaType = MediaType.SEASON, indexNumber = 1)
        val ep1 = episode("e1", 1, 1, isPlayed = false)
        val ep2 = episode("e2", 1, 2, isPlayed = false)
        stubSeries("s1", season, listOf(ep1, ep2))

        viewModel.onEvent(DetailUiEvent.LoadItem("s1"))
        advanceUntilIdle()

        val target = viewModel.uiState.value.late.smartPlayTarget
        assertNotNull(target)
        assertEquals("Play S1:E1", target!!.label)
        assertEquals("e1", target.episode.id)
        assertEquals(0L, target.startPositionTicks)
    }

    @Test
    fun smartPlay_seriesWithResumeProgress_showsResumeLabel() = runTest(mainDispatcherRule.testDispatcher) {
        backgroundScope.launch { viewModel.uiState.collect { /* warm */ } }
        val season = MediaItem(id = "season1", name = "Season 1", mediaType = MediaType.SEASON, indexNumber = 1)
        val ep1 = episode("e1", 1, 1, isPlayed = false)
        val ep2 = episode("e2", 1, 2, isPlayed = false, positionTicks = 50_000_000L)
        stubSeries("s1", season, listOf(ep1, ep2))

        viewModel.onEvent(DetailUiEvent.LoadItem("s1"))
        advanceUntilIdle()

        val target = viewModel.uiState.value.late.smartPlayTarget!!
        assertEquals("Resume S1:E2", target.label)
        assertEquals("e2", target.episode.id)
        assertEquals(50_000_000L, target.startPositionTicks)
    }

    @Test
    fun smartPlay_seriesWhereEarlierEpisodePlayed_showsNextUpLabel() = runTest(mainDispatcherRule.testDispatcher) {
        backgroundScope.launch { viewModel.uiState.collect { /* warm */ } }
        val season = MediaItem(id = "season1", name = "Season 1", mediaType = MediaType.SEASON, indexNumber = 1)
        val ep1 = episode("e1", 1, 1, isPlayed = true)
        val ep2 = episode("e2", 1, 2, isPlayed = false)
        stubSeries("s1", season, listOf(ep1, ep2))

        viewModel.onEvent(DetailUiEvent.LoadItem("s1"))
        advanceUntilIdle()

        val target = viewModel.uiState.value.late.smartPlayTarget!!
        assertEquals("NextUp S1:E2", target.label)
    }

    @Test
    fun smartPlay_allPlayed_showsReplayLabel() = runTest(mainDispatcherRule.testDispatcher) {
        backgroundScope.launch { viewModel.uiState.collect { /* warm */ } }
        val season = MediaItem(id = "season1", name = "Season 1", mediaType = MediaType.SEASON, indexNumber = 1)
        val ep1 = episode("e1", 1, 1, isPlayed = true)
        val ep2 = episode("e2", 1, 2, isPlayed = true)
        stubSeries("s1", season, listOf(ep1, ep2))

        viewModel.onEvent(DetailUiEvent.LoadItem("s1"))
        advanceUntilIdle()

        val target = viewModel.uiState.value.late.smartPlayTarget!!
        assertEquals("Replay S1:E1", target.label)
        assertEquals("e1", target.episode.id)
    }

    @Test
    fun smartPlay_resumeTakesPrecedenceOverNextUp() = runTest(mainDispatcherRule.testDispatcher) {
        backgroundScope.launch { viewModel.uiState.collect { /* warm */ } }
        val season = MediaItem(id = "season1", name = "Season 1", mediaType = MediaType.SEASON, indexNumber = 1)
        val ep1 = episode("e1", 1, 1, isPlayed = false, positionTicks = 10_000_000L)
        val ep2 = episode("e2", 1, 2, isPlayed = false)
        stubSeries("s1", season, listOf(ep1, ep2))

        viewModel.onEvent(DetailUiEvent.LoadItem("s1"))
        advanceUntilIdle()

        val target = viewModel.uiState.value.late.smartPlayTarget!!
        assertEquals("Resume S1:E1", target.label)
    }

    @Test
    fun smartPlay_episodesUnsortedInResponse_areSortedBeforeSelection() = runTest(mainDispatcherRule.testDispatcher) {
        backgroundScope.launch { viewModel.uiState.collect { /* warm */ } }
        val season = MediaItem(id = "season1", name = "Season 1", mediaType = MediaType.SEASON, indexNumber = 1)
        val ep2 = episode("e2", 1, 2, isPlayed = false)
        val ep1 = episode("e1", 1, 1, isPlayed = false)
        stubSeries("s1", season, listOf(ep2, ep1))

        viewModel.onEvent(DetailUiEvent.LoadItem("s1"))
        advanceUntilIdle()

        val target = viewModel.uiState.value.late.smartPlayTarget!!
        assertEquals("e1", target.episode.id)
    }

    @Test
    fun smartPlay_seriesWithPendingOrEmptySeason_stillResolvesSmartPlayTarget() = runTest(mainDispatcherRule.testDispatcher) {
        backgroundScope.launch { viewModel.uiState.collect { /* warm */ } }
        val s0 = MediaItem(id = "season0", name = "Specials", mediaType = MediaType.SEASON, indexNumber = 0)
        val s1 = MediaItem(id = "season1", name = "Season 1", mediaType = MediaType.SEASON, indexNumber = 1)
        val ep1 = episode("e1", 1, 1, isPlayed = false)
        val detail = MediaDetail(item = MediaItem(id = "s1", name = "Show", mediaType = MediaType.SERIES))
        val comparator = playbackOrderComparator()
        val sorted = listOf(ep1).sortedWith(comparator)
        // season0 is in seasons, but NOT in fetchedSeasonIds (e.g. empty or not yet fetched)
        stubProvider(
            "s1",
            remoteSnapshot(
                detail = detail,
                seasons = listOf(s0, s1),
                episodesBySeason = mapOf(s1.id to listOf(ep1)),
                fetchedSeasonIds = setOf(s1.id),
                sortedEpisodes = sorted,
            ),
        )

        viewModel.onEvent(DetailUiEvent.LoadItem("s1"))
        advanceUntilIdle()

        val target = viewModel.uiState.value.late.smartPlayTarget
        assertNotNull(target, "SmartPlayTarget must not be null even if some season is pending/empty")
        assertEquals("Play S1:E1", target!!.label)
        assertEquals("e1", target.episode.id)
    }

    // ---- SEASON detail entries (#168) --------------------------------------
    // A season opened from the home rows carries the parent series' catalogue
    // snapshot; the smart target must scope to the entry season and the
    // season-scope mutations must route through the parent series.

    /** An episode bound to an arbitrary series/season (the [episode] helper pins s1/season1). */
    private fun episodeIn(
        seriesId: String,
        seasonId: String,
        id: String,
        season: Int,
        ep: Int,
        isPlayed: Boolean = false,
        positionTicks: Long? = null,
    ) = MediaItem(
        id = id,
        name = "Episode $ep",
        mediaType = MediaType.EPISODE,
        seasonNumber = season,
        episodeNumber = ep,
        indexNumber = ep,
        isPlayed = isPlayed,
        playbackPositionTicks = positionTicks,
        seriesId = seriesId,
        seasonId = seasonId,
    )

    /** Stubs a SEASON detail entry: `seasonId` of series s1, snapshot carrying both seasons' episodes. */
    private fun stubSeasonEntry(
        seasonId: String,
        entryEpisodes: List<MediaItem>,
        otherSeasonId: String = "season1",
        otherEpisodes: List<MediaItem> = emptyList(),
    ): MutableStateFlow<DetailLoadState> {
        val seasons = listOf(
            MediaItem(id = otherSeasonId, name = "Season 1", mediaType = MediaType.SEASON, indexNumber = 1, seriesId = "s1"),
            MediaItem(id = seasonId, name = "Season 2", mediaType = MediaType.SEASON, indexNumber = 2, seriesId = "s1"),
        )
        val detail = MediaDetail(
            item = MediaItem(
                id = seasonId,
                name = "Season 2",
                mediaType = MediaType.SEASON,
                seriesId = "s1",
                seriesName = "Show",
            ),
        )
        val comparator = playbackOrderComparator()
        return stubProvider(
            seasonId,
            remoteSnapshot(
                detail = detail,
                seasons = seasons,
                episodesBySeason = mapOf(otherSeasonId to otherEpisodes, seasonId to entryEpisodes),
                fetchedSeasonIds = setOf(otherSeasonId, seasonId),
                sortedEpisodes = (otherEpisodes + entryEpisodes).sortedWith(comparator),
            ),
        )
    }

    @Test
    fun smartPlay_seasonEntry_resolvesWithinThatSeason() = runTest(mainDispatcherRule.testDispatcher) {
        backgroundScope.launch { viewModel.uiState.collect { /* warm */ } }
        // S1 has an unplayed episode; S2 has a resume candidate. The entry is
        // S2 — S1's unplayed episode must not win the target.
        stubSeasonEntry(
            seasonId = "season2",
            entryEpisodes = listOf(
                episodeIn("s1", "season2", "s2e1", 2, 1, isPlayed = true),
                episodeIn("s1", "season2", "s2e2", 2, 2, positionTicks = 50_000_000L),
            ),
            otherEpisodes = listOf(episodeIn("s1", "season1", "s1e1", 1, 1)),
        )

        viewModel.onEvent(DetailUiEvent.LoadItem("season2"))
        advanceUntilIdle()

        val target = viewModel.uiState.value.late.smartPlayTarget
        assertNotNull(target)
        assertEquals("s2e2", target!!.episode.id)
        assertEquals("Resume S2:E2", target.label)
    }

    @Test
    fun smartPlay_seasonEntryWithNoPlayableEpisodes_clearsTarget() = runTest(mainDispatcherRule.testDispatcher) {
        backgroundScope.launch { viewModel.uiState.collect { /* warm */ } }
        // The entry season has only a virtual (unaired) episode — nothing the
        // resolver may pick; the other season's playable episode must not leak
        // into the entry season's target either.
        stubSeasonEntry(
            seasonId = "season2",
            entryEpisodes = listOf(
                episodeIn("s1", "season2", "s2e1", 2, 1).copy(
                    isVirtual = true,
                    missingReason = com.raulshma.jellyplay.core.model.MissingEpisodeReason.UNAIRED,
                ),
            ),
            otherEpisodes = listOf(episodeIn("s1", "season1", "s1e1", 1, 1)),
        )

        viewModel.onEvent(DetailUiEvent.LoadItem("season2"))
        advanceUntilIdle()

        assertNull(viewModel.uiState.value.late.smartPlayTarget)
    }

    @Test
    fun markSeasonPlayed_onSeasonEntry_routesThroughParentSeries() = runTest(mainDispatcherRule.testDispatcher) {
        backgroundScope.launch { viewModel.uiState.collect { /* warm */ } }
        val entryEpisodes = listOf(
            episodeIn("s1", "season2", "s2e1", 2, 1),
            episodeIn("s1", "season2", "s2e2", 2, 2),
        )
        val flow = stubSeasonEntry("season2", entryEpisodes)
        coEvery { mediaDetailProvider.applyOptimisticSeasonRewrite("s1", "season2", any()) } answers {
            val transform = thirdArg<(List<MediaItem>) -> List<MediaItem>>()
            val current = (flow.value as DetailLoadState.Loaded).snapshot
            flow.value = DetailLoadState.Loaded(
                current.copy(
                    episodesBySeason = mapOf("season2" to transform(entryEpisodes)),
                    sortedEpisodes = transform(entryEpisodes).sortedWith(playbackOrderComparator()),
                    contentGeneration = current.contentGeneration + 1,
                ),
            )
        }

        viewModel.onEvent(DetailUiEvent.LoadItem("season2"))
        advanceUntilIdle()

        viewModel.onEvent(DetailUiEvent.MarkSeasonPlayed("season2"))
        advanceUntilIdle()

        // The screen's series scope (seriesIdForDetail) drives the mutator, not
        // the season id — the optimistic rewrite matches the season-entry session.
        assertEquals(listOf(Triple("s1", "season2", true)), userDataMutator.seasonCalls)
        assertTrue(viewModel.uiState.value.episodes["season2"]!!.all { it.isPlayed })
    }

    // ---- Item-level mark played / unplayed ----------------------------------

    @Test
    fun markPlayed_clearsResumePositionInDetailUi() = runTest(mainDispatcherRule.testDispatcher) {
        backgroundScope.launch { viewModel.uiState.collect { /* warm */ } }
        val item = MediaItem(
            id = "movie-1",
            name = "Movie",
            mediaType = MediaType.MOVIE,
            playbackPositionTicks = 5_000_000_000L,
        )
        stubProvider("movie-1", remoteSnapshot(MediaDetail(item = item)))

        viewModel.onEvent(DetailUiEvent.LoadItem("movie-1"))
        advanceUntilIdle()
        viewModel.onEvent(DetailUiEvent.MarkPlayed)
        advanceUntilIdle()

        val updated = viewModel.uiState.value.detail!!.item
        assertTrue(updated.isPlayed)
        assertEquals(0L, updated.playbackPositionTicks)
    }

    @Test
    fun markUnplayed_clearsResumePositionInDetailUi() = runTest(mainDispatcherRule.testDispatcher) {
        backgroundScope.launch { viewModel.uiState.collect { /* warm */ } }
        val item = MediaItem(
            id = "movie-1",
            name = "Movie",
            mediaType = MediaType.MOVIE,
            isPlayed = true,
            playbackPositionTicks = 5_000_000_000L,
        )
        stubProvider("movie-1", remoteSnapshot(MediaDetail(item = item)))

        viewModel.onEvent(DetailUiEvent.LoadItem("movie-1"))
        advanceUntilIdle()
        viewModel.onEvent(DetailUiEvent.MarkUnplayed)
        advanceUntilIdle()

        val updated = viewModel.uiState.value.detail!!.item
        assertFalse(updated.isPlayed)
        assertEquals(0L, updated.playbackPositionTicks)
    }

    @Test
    fun toggleFavorite_reentryKeepsTheNewFavoriteState() = runTest(mainDispatcherRule.testDispatcher) {
        backgroundScope.launch { viewModel.uiState.collect { /* warm */ } }
        val item = MediaItem(
            id = "movie-1",
            name = "Movie",
            mediaType = MediaType.MOVIE,
            isFavorite = true,
        )
        val flow = stubProvider("movie-1", remoteSnapshot(MediaDetail(item = item)))
        userDataMutator.favoriteResult = { Result.success(AppliedMutation("movie-1", favorite = false)) }
        stubOptimisticItemState("movie-1", flow)

        viewModel.onEvent(DetailUiEvent.LoadItem("movie-1"))
        advanceUntilIdle()
        viewModel.onEvent(DetailUiEvent.ToggleFavorite)
        advanceUntilIdle()
        assertFalse(viewModel.uiState.value.detail!!.item.isFavorite)

        // Re-entry replays the provider's source snapshot, just as a real
        // detail screen does after navigating home and opening the item again.
        viewModel.onEvent(DetailUiEvent.LoadItem("movie-1"))
        advanceUntilIdle()

        assertFalse(viewModel.uiState.value.detail!!.item.isFavorite)
        assertEquals(false, (flow.value as DetailLoadState.Loaded).snapshot.detail.item.isFavorite)
    }

    @Test
    fun toggleFavorite_rapidTapsApplyAuthoritativeTargetsInOrder() =
        runTest(mainDispatcherRule.testDispatcher) {
            backgroundScope.launch { viewModel.uiState.collect { /* warm */ } }
            val item = MediaItem(
                id = "movie-1",
                name = "Movie",
                mediaType = MediaType.MOVIE,
                isFavorite = true,
            )
            stubProvider("movie-1", remoteSnapshot(MediaDetail(item = item)))
            var calls = 0
            userDataMutator.favoriteResult = {
                calls += 1
                Result.success(AppliedMutation("movie-1", favorite = calls == 2))
            }

            viewModel.onEvent(DetailUiEvent.LoadItem("movie-1"))
            advanceUntilIdle()
            viewModel.onEvent(DetailUiEvent.ToggleFavorite)
            viewModel.onEvent(DetailUiEvent.ToggleFavorite)
            advanceUntilIdle()

            // Two toggles return to the original server state; the second
            // result must not be overwritten by a stale captured boolean.
            assertTrue(viewModel.uiState.value.detail!!.item.isFavorite)
            assertEquals(2, calls)
            // Both taps routed through the mutator in order.
            assertEquals(listOf("movie-1" to null as String?, "movie-1" to null as String?), userDataMutator.favoriteCalls)
        }

    // Item-level failure must surface the localized snackbar and leave every
    // projection untouched (no flip without a successful write).
    @Test
    fun toggleFavorite_failure_emitsMessageAndLeavesStateIntact() =
        runTest(mainDispatcherRule.testDispatcher) {
            backgroundScope.launch { viewModel.uiState.collect { /* warm */ } }
            val item = MediaItem(
                id = "movie-1",
                name = "Movie",
                mediaType = MediaType.MOVIE,
                isFavorite = true,
            )
            stubProvider("movie-1", remoteSnapshot(MediaDetail(item = item)))
            userDataMutator.favoriteResult = { Result.failure(RuntimeException("boom")) }

            viewModel.onEvent(DetailUiEvent.LoadItem("movie-1"))
            advanceUntilIdle()

            viewModel.onEvent(DetailUiEvent.ToggleFavorite)

            val message = withTimeout(1_000) { viewModel.messages.first() }
            assertTrue(message is DetailMessage.Text)
            assertEquals(
                strings.get(Res.string.detail_msg_couldnt_update_favorite),
                (message as DetailMessage.Text).text,
            )
            advanceUntilIdle()
            assertTrue(viewModel.uiState.value.detail!!.item.isFavorite)
        }

    @Test
    fun markPlayed_reentryKeepsTheNewWatchedState() = runTest(mainDispatcherRule.testDispatcher) {
        backgroundScope.launch { viewModel.uiState.collect { /* warm */ } }
        val item = MediaItem(id = "movie-1", name = "Movie", mediaType = MediaType.MOVIE)
        val flow = stubProvider("movie-1", remoteSnapshot(MediaDetail(item = item)))
        stubOptimisticItemState("movie-1", flow)

        viewModel.onEvent(DetailUiEvent.LoadItem("movie-1"))
        advanceUntilIdle()
        viewModel.onEvent(DetailUiEvent.MarkPlayed)
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value.detail!!.item.isPlayed)

        viewModel.onEvent(DetailUiEvent.LoadItem("movie-1"))
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value.detail!!.item.isPlayed)
        assertTrue((flow.value as DetailLoadState.Loaded).snapshot.detail.item.isPlayed)
    }

    @Test
    fun markUnplayed_reentryKeepsTheNewUnwatchedState() = runTest(mainDispatcherRule.testDispatcher) {
        backgroundScope.launch { viewModel.uiState.collect { /* warm */ } }
        val item = MediaItem(
            id = "movie-1",
            name = "Movie",
            mediaType = MediaType.MOVIE,
            isPlayed = true,
        )
        val flow = stubProvider("movie-1", remoteSnapshot(MediaDetail(item = item)))
        stubOptimisticItemState("movie-1", flow)

        viewModel.onEvent(DetailUiEvent.LoadItem("movie-1"))
        advanceUntilIdle()
        viewModel.onEvent(DetailUiEvent.MarkUnplayed)
        advanceUntilIdle()
        assertFalse(viewModel.uiState.value.detail!!.item.isPlayed)

        viewModel.onEvent(DetailUiEvent.LoadItem("movie-1"))
        advanceUntilIdle()

        assertFalse(viewModel.uiState.value.detail!!.item.isPlayed)
        assertFalse((flow.value as DetailLoadState.Loaded).snapshot.detail.item.isPlayed)
    }

    @Test
    fun markRowItemPlayed_reentryKeepsTheNewWatchedState() = runTest(mainDispatcherRule.testDispatcher) {
        backgroundScope.launch { viewModel.uiState.collect { /* warm */ } }
        val season = MediaItem(id = "season-1", name = "Season", mediaType = MediaType.SEASON)
        val item = episode("episode-1", 1, 1, isPlayed = false)
        val flow = stubProvider(
            "series-1",
            remoteSnapshot(
                detail = MediaDetail(
                    item = MediaItem(id = "series-1", name = "Series", mediaType = MediaType.SERIES),
                ),
                seasons = listOf(season),
                episodesBySeason = mapOf("season-1" to listOf(item)),
                fetchedSeasonIds = setOf("season-1"),
            ),
        )
        stubOptimisticItemState("episode-1", flow)

        viewModel.onEvent(DetailUiEvent.LoadItem("series-1"))
        advanceUntilIdle()
        // The row action is fed directly with the card item, as MediaDetailScreen does.
        viewModel.onEvent(DetailUiEvent.MarkRowItemPlayed(item, played = true))
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value.episodes["season-1"]!!.single().isPlayed)
        viewModel.onEvent(DetailUiEvent.LoadItem("series-1"))
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value.episodes["season-1"]!!.single().isPlayed)
        assertTrue((flow.value as DetailLoadState.Loaded).snapshot.sortedEpisodes.single().isPlayed)
        // Routed through the mutator with the row item's series scope.
        assertEquals(listOf(Triple("episode-1", true, "s1" as String?)), userDataMutator.playedCalls)
    }

    // ---- Season-level mark played / unplayed --------------------------------
    // The reactor-level protocol (idempotence guard, series scope, failure
    // message) is pinned by MarkSeasonReactorTest; these two VM tests pin the
    // reducer-side adoption: the optimistic season rewrite re-emits through the
    // provider, the reducer adopts the new generation, and smart-play retargets.

    @Test
    fun markSeasonPlayed_flipsAllEpisodesAndRecomputesSmartPlay() =
        runTest(mainDispatcherRule.testDispatcher) {
            backgroundScope.launch { viewModel.uiState.collect { /* warm */ } }
            val season = MediaItem(id = "season1", name = "Season 1", mediaType = MediaType.SEASON, indexNumber = 1)
            val ep1 = episode("e1", 1, 1, isPlayed = false)
            val ep2 = episode("e2", 1, 2, isPlayed = false)
            stubSeries("s1", season, listOf(ep1, ep2))

            viewModel.onEvent(DetailUiEvent.LoadItem("s1"))
            advanceUntilIdle()
            // Sanity: before the action, smart-play points at the first unplayed ep.
            assertEquals("e1", viewModel.uiState.value.late.smartPlayTarget!!.episode.id)

            viewModel.onEvent(DetailUiEvent.MarkSeasonPlayed("season1"))
            advanceUntilIdle()

            val episodes = viewModel.uiState.value.episodes["season1"]!!
            assertTrue(episodes.all { it.isPlayed })
            // Position is cleared server-side on mark-played; mirror locally.
            assertEquals(0L, episodes.first().playbackPositionTicks)
            // markSeason routes the optimistic flip through the provider
            // (applyOptimisticSeasonRewrite re-emits; no server refetch). Verify
            // no getMediaDetail refetch either.
            io.mockk.coVerify(exactly = 0) { detailFeed.getMediaDetail("s1", any()) }
            // Every episode now played → smart-play falls back to a replay of S1:E1.
            val target = awaitSmartPlayTarget { it.label == "Replay S1:E1" }
            assertEquals("Replay S1:E1", target.label)
            // The reactor delegated to the mutator's season variant with the
            // screen's series scope.
            assertEquals(listOf(Triple("s1", "season1", true)), userDataMutator.seasonCalls)
        }

    // Regression for the user-reported re-entry bug: the mark-unplayed path
    // must NOT issue a refetch that writes a stale pre-cascade snapshot back.
    // The optimistic flip keeps the current screen correct; the invalidateSeries
    // call forces re-entry to miss the cache and re-hit the server.
    @Test
    fun markSeasonUnplayed_doesNotRefetchSoReEntryNeverServesStaleWatchedState() =
        runTest(mainDispatcherRule.testDispatcher) {
            backgroundScope.launch { viewModel.uiState.collect { /* warm */ } }
            val season = MediaItem(id = "season1", name = "Season 1", mediaType = MediaType.SEASON, indexNumber = 1)
            val ep1 = episode("e1", 1, 1, isPlayed = true)
            val ep2 = episode("e2", 1, 2, isPlayed = true)
            stubSeries("s1", season, listOf(ep1, ep2))

            viewModel.onEvent(DetailUiEvent.LoadItem("s1"))
            advanceUntilIdle()

            viewModel.onEvent(DetailUiEvent.MarkSeasonUnplayed("season1"))
            advanceUntilIdle()

            // No post-mutation refetch from the VM.
            io.mockk.coVerify(exactly = 0) { detailFeed.getMediaDetail("s1", any()) }
            val episodes = viewModel.uiState.value.episodes["season1"]!!
            assertTrue(episodes.none { it.isPlayed })
        }

    // Regression: loadSeerrData must read isSeerrConnected/isSeerrRecommendationsEnabled
    // from the PUBLISHED uiState (where the seerr-flags combine folds them in),
    // not from _uiState. When connected+enabled, the Seerr recommendation/similar/video
    // fetches must actually run. The VM now fires this internally on a REMOTE resolution.
    @Test
    fun loadSeerrData_whenConnectedAndEnabled_fetchesSeerrRecommendations() =
        runTest(mainDispatcherRule.testDispatcher) {
            // Flip the connection-flag stubs BEFORE constructing the ViewModel:
            // the uiState combine captures the preferences flow at construction
            // time, so a stub flipped after construction has no effect.
            every { seerrRepository.preferences } returns MutableStateFlow(
                SeerrPreferences(serverUrl = "https://seerr.example.com", recommendationsEnabled = true),
            )
            every { offlineModeManager.networkStatus } returns MutableStateFlow(NetworkStatus.Online)
            buildViewModel()

            backgroundScope.launch { viewModel.uiState.collect { /* warm */ } }

            stubProvider(
                "m1",
                remoteSnapshot(
                    MediaDetail(
                        item = MediaItem(id = "m1", name = "Movie", mediaType = MediaType.MOVIE),
                        providerIds = mapOf("tmdb" to "123"),
                    ),
                ),
            )
            val recItem = com.raulshma.jellyplay.core.model.seerr.SeerrSearchItem(id = 99, title = "Rec")
            coEvery { seerrRepository.getMovieDetails(123) } returns Result.success(
                com.raulshma.jellyplay.core.model.seerr.SeerrMovieDetails(),
            )
            coEvery { seerrRepository.getRecommendations(123, MediaType.MOVIE) } returns Result.success(
                listOf(recItem),
            )
            coEvery { seerrRepository.getSimilar(123, MediaType.MOVIE) } returns Result.success(
                listOf(recItem),
            )

            viewModel.onEvent(DetailUiEvent.LoadItem("m1"))
            advanceUntilIdle()

            assertEquals(listOf(recItem), viewModel.uiState.value.late.seerrRecommendations)
            assertEquals(listOf(recItem), viewModel.uiState.value.late.seerrSimilar)
        }

    // Reviews come straight from TMDB, so the fetch must run even while Seerr
    // is DISCONNECTED and recommendations are disabled — proving the reviews
    // path is not gated on the Seerr connection or recommendations preference.
    @Test
    fun loadSeerrData_fetchesTmdbReviews() =
        runTest(mainDispatcherRule.testDispatcher) {
            every { seerrRepository.preferences } returns MutableStateFlow(SeerrPreferences())
            every { offlineModeManager.networkStatus } returns MutableStateFlow(NetworkStatus.Online)
            buildViewModel()

            backgroundScope.launch { viewModel.uiState.collect { /* warm */ } }

            stubProvider(
                "m1",
                remoteSnapshot(
                    MediaDetail(
                        item = MediaItem(id = "m1", name = "Movie", mediaType = MediaType.MOVIE),
                        providerIds = mapOf("tmdb" to "123"),
                    ),
                ),
            )
            val review = com.raulshma.jellyplay.core.model.seerr.TmdbReview(
                id = "r1",
                author = "Reviewer",
                content = "Great movie.",
            )
            coEvery { seerrRepository.getTmdbReviews(123, MediaType.MOVIE) } returns Result.success(listOf(review))

            viewModel.onEvent(DetailUiEvent.LoadItem("m1"))
            advanceUntilIdle()

            assertEquals(listOf(review), viewModel.uiState.value.late.tmdbReviews)
        }

    // ── Staleness guard (DetailLoadGuard) ─────────────────────────────────
    // The VM is shared across detail navigations. A Seerr fetch that resolves
    // after the user navigated on must drop its write at the post-suspension
    // epoch re-check instead of painting the previous item's videos onto the
    // new screen.

    @Test
    fun loadSeerrData_inFlightFetchLandingAfterNavigation_isDiscarded() =
        runTest(mainDispatcherRule.testDispatcher) {
            backgroundScope.launch { viewModel.uiState.collect { /* warm */ } }

            stubProvider(
                "m1",
                remoteSnapshot(
                    MediaDetail(
                        item = MediaItem(id = "m1", name = "Movie", mediaType = MediaType.MOVIE),
                        providerIds = mapOf("tmdb" to "123"),
                    ),
                ),
            )
            // Park m1's TMDB videos fetch so it stays in flight across the
            // navigation below; it eventually resolves with data that belongs
            // to the PREVIOUS item's screen.
            val gate = CompletableDeferred<Unit>()
            val staleVideo = com.raulshma.jellyplay.core.model.seerr.SeerrRelatedVideo(key = "stale")
            coEvery { seerrRepository.getTmdbVideos(123, MediaType.MOVIE) } coAnswers {
                gate.await()
                Result.success(listOf(staleVideo))
            }

            viewModel.onEvent(DetailUiEvent.LoadItem("m1"))
            advanceUntilIdle()

            // Navigate to a second movie. No tmdb provider id, so its own
            // Seerr load exits at the tmdbId gate and cannot overwrite the
            // assertion below with a fresh fetch of its own.
            stubProvider(
                "m2",
                remoteSnapshot(
                    MediaDetail(item = MediaItem(id = "m2", name = "Other", mediaType = MediaType.MOVIE)),
                ),
            )
            viewModel.onEvent(DetailUiEvent.LoadItem("m2"))
            advanceUntilIdle()
            assertEquals("m2", viewModel.uiState.value.detail?.item?.id)

            // The stale fetch resolves now — the epoch it captured is no
            // longer current, so its write must be discarded.
            gate.complete(Unit)
            advanceUntilIdle()

            assertTrue(viewModel.uiState.value.late.relatedVideos.isEmpty())
        }

    // ── Live refresh on server UserDataChanged pushes ─────────────────────
    // The init-block collector debounces bursts but must accumulate item ids
    // across the window — the server emits one change per item, so keeping
    // only the last change of a burst would miss earlier items.

    @Test
    fun userDataChange_forCurrentItem_refreshesDetail() =
        runTest(mainDispatcherRule.testDispatcher) {
            backgroundScope.launch { viewModel.uiState.collect { /* warm */ } }
            stubProvider(
                "m1",
                remoteSnapshot(MediaDetail(item = MediaItem(id = "m1", name = "Movie", mediaType = MediaType.MOVIE))),
            )
            viewModel.onEvent(DetailUiEvent.LoadItem("m1"))
            advanceUntilIdle()

            userDataEvents.tryEmit(UserDataChange(userId = "u1", itemIds = listOf("m1")))
            advanceUntilIdle()

            coVerify(exactly = 1) { mediaDetailProvider.refresh("m1") }
        }

    @Test
    fun userDataChange_forOtherItems_doesNotRefreshDetail() =
        runTest(mainDispatcherRule.testDispatcher) {
            backgroundScope.launch { viewModel.uiState.collect { /* warm */ } }
            stubProvider(
                "m1",
                remoteSnapshot(MediaDetail(item = MediaItem(id = "m1", name = "Movie", mediaType = MediaType.MOVIE))),
            )
            viewModel.onEvent(DetailUiEvent.LoadItem("m1"))
            advanceUntilIdle()

            userDataEvents.tryEmit(UserDataChange(userId = "u1", itemIds = listOf("other-1", "other-2")))
            advanceUntilIdle()

            coVerify(exactly = 0) { mediaDetailProvider.refresh(any()) }
        }

    // Regression for the drain-set fix: the current item arrives in the FIRST
    // push of a burst; a later push for other items restarts the debounce
    // window. Only the merged id set may be consulted at the drain, so the
    // refresh must still fire.
    @Test
    fun userDataChange_burstKeepsEarlierItemIdAfterWindowRestart() =
        runTest(mainDispatcherRule.testDispatcher) {
            backgroundScope.launch { viewModel.uiState.collect { /* warm */ } }
            stubProvider(
                "m1",
                remoteSnapshot(MediaDetail(item = MediaItem(id = "m1", name = "Movie", mediaType = MediaType.MOVIE))),
            )
            viewModel.onEvent(DetailUiEvent.LoadItem("m1"))
            advanceUntilIdle()

            userDataEvents.tryEmit(UserDataChange(userId = "u1", itemIds = listOf("m1")))
            advanceTimeBy(500)
            userDataEvents.tryEmit(UserDataChange(userId = "u1", itemIds = listOf("other")))
            advanceUntilIdle()

            coVerify(exactly = 1) { mediaDetailProvider.refresh("m1") }
        }

    // Regression: when the provider snapshot groups episodes under a key that
    // does NOT match any season id, the affected season must NOT be marked
    // fetched — otherwise loadEpisodesForSeason short-circuits and the season is
    // pinned empty. The per-season refetch must still fire and populate it.
    @Test
    fun episodes_batchReturnsMismatchedSeasonKey_leavesSeasonUnfetchedForRefetch() =
        runTest(mainDispatcherRule.testDispatcher) {
            backgroundScope.launch { viewModel.uiState.collect { /* warm */ } }
            val season = MediaItem(id = "season1", name = "Season 1", mediaType = MediaType.SEASON, indexNumber = 1)
            val eps = listOf(episode("e1", 1, 1), episode("e2", 1, 2))
            // The provider snapshot groups under "" (null seasonId on the server),
            // so season1 is absent from fetchedSeasonIds — the on-demand per-season
            // refetch must still fire and populate it.
            val flow = stubProvider(
                "s1",
                remoteSnapshot(
                    MediaDetail(item = MediaItem(id = "s1", name = "Show", mediaType = MediaType.SERIES)),
                    seasons = listOf(season),
                    episodesBySeason = mapOf("" to listOf(episode("e1", 1, 1))),
                    fetchedSeasonIds = emptySet(),
                ),
            )
            // expandSeason mirrors the real provider: fetches the season, merges
            // it into the snapshot, bumps the generation, re-emits via the flow.
            coEvery { mediaDetailProvider.expandSeason("s1", "season1") } answers {
                val current = (flow.value as DetailLoadState.Loaded).snapshot
                flow.value = DetailLoadState.Loaded(
                    current.copy(
                        episodesBySeason = current.episodesBySeason + ("season1" to eps),
                        fetchedSeasonIds = current.fetchedSeasonIds + "season1",
                        contentGeneration = current.contentGeneration + 1,
                    ),
                )
                eps
            }

            viewModel.onEvent(DetailUiEvent.LoadItem("s1"))
            advanceUntilIdle()

            // season1 was not in the snapshot, so it must NOT be marked fetched.
            assertEquals(false, viewModel.uiState.value.fetchedSeasonIds.contains("season1"))
            // On-demand load for season1 must fire the per-season refetch.
            viewModel.onEvent(DetailUiEvent.LoadEpisodesForSeason("s1", "season1"))
            advanceUntilIdle()

            assertEquals(setOf("season1"), viewModel.uiState.value.fetchedSeasonIds)
            assertEquals(eps, viewModel.uiState.value.episodes["season1"])
        }

    @Test
    fun episodes_emptySeason_updatesFetchedSeasonIdsAndEmptyList() =
        runTest(mainDispatcherRule.testDispatcher) {
            backgroundScope.launch { viewModel.uiState.collect { /* warm */ } }
            val season = MediaItem(id = "season1", name = "Season 1", mediaType = MediaType.SEASON, indexNumber = 1)
            val flow = stubProvider(
                "s1",
                remoteSnapshot(
                    MediaDetail(item = MediaItem(id = "s1", name = "Show", mediaType = MediaType.SERIES)),
                    seasons = listOf(season),
                    episodesBySeason = emptyMap(),
                    fetchedSeasonIds = emptySet(),
                ),
            )
            coEvery { mediaDetailProvider.expandSeason("s1", "season1") } answers {
                val current = (flow.value as DetailLoadState.Loaded).snapshot
                flow.value = DetailLoadState.Loaded(
                    current.copy(
                        episodesBySeason = current.episodesBySeason + ("season1" to emptyList()),
                        fetchedSeasonIds = current.fetchedSeasonIds + "season1",
                        contentGeneration = current.contentGeneration + 1,
                    ),
                )
                emptyList()
            }

            viewModel.onEvent(DetailUiEvent.LoadItem("s1"))
            advanceUntilIdle()

            assertEquals(false, viewModel.uiState.value.fetchedSeasonIds.contains("season1"))

            viewModel.onEvent(DetailUiEvent.LoadEpisodesForSeason("s1", "season1"))
            advanceUntilIdle()

            assertEquals(setOf("season1"), viewModel.uiState.value.fetchedSeasonIds)
            assertEquals(emptyList<MediaItem>(), viewModel.uiState.value.episodes["season1"])
        }

    // ── LOCAL-origin snapshot computes smart-play but suppresses remote discovery ──

    @Test
    fun localSnapshot_computesSmartPlayButSuppressesRemoteDiscovery() = runTest(mainDispatcherRule.testDispatcher) {
        backgroundScope.launch { viewModel.uiState.collect { /* warm */ } }
        val season = MediaItem(id = "season1", name = "Season 1", mediaType = MediaType.SEASON, indexNumber = 1)
        val ep1 = episode("e1", 1, 1, isPlayed = false)
        val ep2 = episode("e2", 1, 2, isPlayed = false)
        val detail = MediaDetail(item = MediaItem(id = "s1", name = "Show", mediaType = MediaType.SERIES))
        stubProvider(
            "s1",
            localSnapshot(
                detail,
                seasons = listOf(season),
                episodesBySeason = mapOf(season.id to listOf(ep1, ep2)),
                fetchedSeasonIds = setOf(season.id),
            ),
        )

        viewModel.onEvent(DetailUiEvent.LoadItem("s1"))
        advanceUntilIdle()

        // LOCAL origin now resolves the smart-play target from downloaded
        // episodes, matching the online play button + Up Next behavior.
        // The recompute dispatches to Dispatchers.Default, so poll instead of
        // reading once (awaitSmartPlayTarget).
        val target = awaitSmartPlayTarget { it.episode.id == "e1" }
        assertEquals(DetailOrigin.LOCAL_OFFLINE_MODE, viewModel.uiState.value.origin)
        // Remote-only discovery coroutines still never fire for a local origin.
        io.mockk.coVerify(exactly = 0) { detailFeed.getSimilarItems(any(), any()) }
        io.mockk.verify(exactly = 0) { themeMusicPlayer.playThemeFor(any()) }
        io.mockk.coVerify(exactly = 0) { seerrRepository.getMovieDetails(any()) }
        io.mockk.coVerify(exactly = 0) { seerrRepository.getTvDetails(any()) }
    }

    // ── Intro/credits segment pre-warm + detail-side availability chip ─────
    // A REMOTE load fires playbackRepository.getMediaSegments to (a) pre-warm the
    // player's segment TTL cache so its first skip is instant and (b) project the
    // intro/credits availability onto uiState for the chip near the Play button.

    @Test
    fun loadItem_remote_fetchesMediaSegmentsAndSurfacesAvailability() =
        runTest(mainDispatcherRule.testDispatcher) {
            backgroundScope.launch { viewModel.uiState.collect { /* warm */ } }
            stubProvider(
                "m1",
                remoteSnapshot(MediaDetail(item = MediaItem(id = "m1", name = "Movie", mediaType = MediaType.MOVIE))),
            )
            val introSegment = MediaSegment(
                id = "intro-1",
                itemId = "m1",
                type = MediaSegmentType.INTRO,
                startTicks = 0L,
                endTicks = 5_000_000L,
            )
            coEvery { playbackRepository.getMediaSegments("m1") } returns Result.success(listOf(introSegment))

            viewModel.onEvent(DetailUiEvent.LoadItem("m1"))
            advanceUntilIdle()

            // The pre-warm fetch fired (and warmed the player's segment cache).
            coVerify(exactly = 1) { playbackRepository.getMediaSegments("m1") }
            // The intro segment landed on uiState for the detail chip.
            assertTrue(viewModel.uiState.value.late.hasIntroSegment)
            assertFalse(viewModel.uiState.value.late.hasCreditSegment)
        }

    @Test
    fun loadItem_local_doesNotFetchMediaSegments() =
        runTest(mainDispatcherRule.testDispatcher) {
            backgroundScope.launch { viewModel.uiState.collect { /* warm */ } }
            val season = MediaItem(id = "season1", name = "Season 1", mediaType = MediaType.SEASON, indexNumber = 1)
            val ep1 = episode("e1", 1, 1, isPlayed = false)
            val detail = MediaDetail(item = MediaItem(id = "s1", name = "Show", mediaType = MediaType.SERIES))
            stubProvider(
                "s1",
                localSnapshot(
                    detail,
                    seasons = listOf(season),
                    episodesBySeason = mapOf(season.id to listOf(ep1)),
                    fetchedSeasonIds = setOf(season.id),
                ),
            )

            viewModel.onEvent(DetailUiEvent.LoadItem("s1"))
            advanceUntilIdle()

            // A LOCAL origin short-circuits remote side effects — no segment
            // pre-warm fetch, and the chip booleans stay false.
            coVerify(exactly = 0) { playbackRepository.getMediaSegments(any()) }
            assertFalse(viewModel.uiState.value.late.hasIntroSegment)
            assertFalse(viewModel.uiState.value.late.hasCreditSegment)
        }

    // ── LOCAL-origin "More like this" mined from the on-device library ──────
    // A LOCAL load with genres/studios asks OfflineRepository.getLocalRelated
    // for on-device titles sharing a genre/studio and surfaces them as
    // localRelatedItems (excluding the item itself), so offline browsing isn't
    // an island.

    @Test
    fun loadItem_local_surfacesLocalRelatedFromGenresOrStudios() =
        runTest(mainDispatcherRule.testDispatcher) {
            backgroundScope.launch { viewModel.uiState.collect { /* warm */ } }
            val detail = MediaDetail(
                item = MediaItem(
                    id = "m1",
                    name = "Movie",
                    mediaType = MediaType.MOVIE,
                    genres = listOf("Sci-Fi"),
                    studios = listOf("Studio Ghibli"),
                ),
            )
            stubProvider("m1", localSnapshot(detail))
            coEvery {
                offlineRepository.getLocalRelated(
                    currentId = "m1",
                    genres = listOf("Sci-Fi"),
                    studios = listOf("Studio Ghibli"),
                    limit = 12,
                )
            } returns listOf(
                MediaItem(id = "m2", name = "Related Movie", mediaType = MediaType.MOVIE),
                // The current item must be filtered out of the surfaced row.
                MediaItem(id = "m1", name = "Movie", mediaType = MediaType.MOVIE),
            )

            viewModel.onEvent(DetailUiEvent.LoadItem("m1"))
            advanceUntilIdle()

            // The on-device mining fired for the LOCAL origin's genres/studios…
            coVerify(exactly = 1) {
                offlineRepository.getLocalRelated(
                    currentId = "m1",
                    genres = listOf("Sci-Fi"),
                    studios = listOf("Studio Ghibli"),
                    limit = 12,
                )
            }
            // …and the surfaced row excludes the item itself.
            assertEquals(
                listOf("m2"),
                viewModel.uiState.value.late.localRelatedItems.map { it.id },
            )
        }

    @Test
    fun loadItem_localWithoutGenresOrStudios_skipsLocalRelatedFetch() =
        runTest(mainDispatcherRule.testDispatcher) {
            backgroundScope.launch { viewModel.uiState.collect { /* warm */ } }
            // No genres or studios: triggerLocalSideEffects early-returns, so the
            // on-device mining never fires and the row stays empty.
            val detail = MediaDetail(
                item = MediaItem(id = "m1", name = "Movie", mediaType = MediaType.MOVIE),
            )
            stubProvider("m1", localSnapshot(detail))

            viewModel.onEvent(DetailUiEvent.LoadItem("m1"))
            advanceUntilIdle()

            coVerify(exactly = 0) { offlineRepository.getLocalRelated(any(), any(), any(), any()) }
            assertTrue(viewModel.uiState.value.late.localRelatedItems.isEmpty())
        }

    @Test
    fun loadItem_remoteThenLocal_clearsSegmentAvailabilityOnNavigation() =
        runTest(mainDispatcherRule.testDispatcher) {
            backgroundScope.launch { viewModel.uiState.collect { /* warm */ } }
            // First: a REMOTE item whose intro segment sets the chip booleans.
            stubProvider(
                "m1",
                remoteSnapshot(MediaDetail(item = MediaItem(id = "m1", name = "Movie", mediaType = MediaType.MOVIE))),
            )
            val introSegment = MediaSegment(
                id = "intro-1",
                itemId = "m1",
                type = MediaSegmentType.INTRO,
                startTicks = 0L,
                endTicks = 5_000_000L,
            )
            coEvery { playbackRepository.getMediaSegments("m1") } returns Result.success(listOf(introSegment))
            viewModel.onEvent(DetailUiEvent.LoadItem("m1"))
            advanceUntilIdle()
            assertTrue(viewModel.uiState.value.late.hasIntroSegment)

            // Then: navigate to a LOCAL item. The atomic reset in loadItem must
            // clear the prior item's segment availability so the chip can't
            // advertise "skip available" for an item with no segments.
            val season = MediaItem(id = "season1", name = "Season 1", mediaType = MediaType.SEASON, indexNumber = 1)
            val ep1 = episode("e1", 1, 1, isPlayed = false)
            val detail = MediaDetail(item = MediaItem(id = "s1", name = "Show", mediaType = MediaType.SERIES))
            stubProvider(
                "s1",
                localSnapshot(
                    detail,
                    seasons = listOf(season),
                    episodesBySeason = mapOf(season.id to listOf(ep1)),
                    fetchedSeasonIds = setOf(season.id),
                ),
            )
            viewModel.onEvent(DetailUiEvent.LoadItem("s1"))
            advanceUntilIdle()

            assertFalse(viewModel.uiState.value.late.hasIntroSegment)
            assertFalse(viewModel.uiState.value.late.hasCreditSegment)
        }

    // ── Special features / extras ───────────────────────────────────────────
    // A REMOTE load fires libraryApiClient.getSpecialFeatures (sourced from
    // Jellyfin's /Items/{id}/SpecialFeatures) and projects the result onto
    // uiState.specialFeatures so the "Special Features" row can render.

    @Test
    fun loadItem_remote_fetchesSpecialFeaturesAndSurfacesExtras() =
        runTest(mainDispatcherRule.testDispatcher) {
            backgroundScope.launch { viewModel.uiState.collect { /* warm */ } }
            stubProvider(
                "m1",
                remoteSnapshot(MediaDetail(item = MediaItem(id = "m1", name = "Movie", mediaType = MediaType.MOVIE))),
            )
            val extras = listOf(
                MediaItem(id = "extra-1", name = "Making Of", mediaType = MediaType.MOVIE),
                MediaItem(id = "extra-2", name = "Deleted Scenes", mediaType = MediaType.MOVIE),
            )
            coEvery { libraryApiClient.getSpecialFeatures("m1") } returns Result.success(extras)

            viewModel.onEvent(DetailUiEvent.LoadItem("m1"))
            advanceUntilIdle()

            // The fetch fired exactly once for the resolved item.
            coVerify(exactly = 1) { libraryApiClient.getSpecialFeatures("m1") }
            // The extras landed on uiState for the detail row.
            assertEquals(extras, viewModel.uiState.value.late.specialFeatures)
        }

    @Test
    fun loadItem_remoteThenLocal_clearsSpecialFeaturesOnNavigation() =
        runTest(mainDispatcherRule.testDispatcher) {
            backgroundScope.launch { viewModel.uiState.collect { /* warm */ } }
            // First: a REMOTE item whose special features populate the row.
            stubProvider(
                "m1",
                remoteSnapshot(MediaDetail(item = MediaItem(id = "m1", name = "Movie", mediaType = MediaType.MOVIE))),
            )
            val extras = listOf(MediaItem(id = "extra-1", name = "Making Of", mediaType = MediaType.MOVIE))
            coEvery { libraryApiClient.getSpecialFeatures("m1") } returns Result.success(extras)
            viewModel.onEvent(DetailUiEvent.LoadItem("m1"))
            advanceUntilIdle()
            assertEquals(extras, viewModel.uiState.value.late.specialFeatures)

            // Then: navigate to a LOCAL item. The atomic reset in loadItem must
            // clear the prior item's extras so the row can't render a stale
            // special-feature set for an item that has none.
            val season = MediaItem(id = "season1", name = "Season 1", mediaType = MediaType.SEASON, indexNumber = 1)
            val ep1 = episode("e1", 1, 1, isPlayed = false)
            val detail = MediaDetail(item = MediaItem(id = "s1", name = "Show", mediaType = MediaType.SERIES))
            stubProvider(
                "s1",
                localSnapshot(
                    detail,
                    seasons = listOf(season),
                    episodesBySeason = mapOf(season.id to listOf(ep1)),
                    fetchedSeasonIds = setOf(season.id),
                ),
            )
            viewModel.onEvent(DetailUiEvent.LoadItem("s1"))
            advanceUntilIdle()

            assertTrue(viewModel.uiState.value.late.specialFeatures.isEmpty())
            // A LOCAL origin short-circuits remote discovery — no extras fetch.
            coVerify(exactly = 0) { libraryApiClient.getSpecialFeatures("s1") }
        }

    // ── Instant Mix ───────────────────────────────────────────────────────
    // startInstantMix delegates the whole concern (mix fetch, queue build,
    // dispatcher hop, navigation-drift guard) to AudioQueueFacade; these tests
    // pin the VM-side contract only: the seed/fallback arguments, the guard,
    // and the outcome → DetailMessage mapping.

    @Test
    fun startInstantMix_success_delegatesToFacadeWithSeedAndFallback() =
        runTest(mainDispatcherRule.testDispatcher) {
            backgroundScope.launch { viewModel.uiState.collect { /* warm */ } }
            val album = MediaItem(
                id = "album1",
                name = "Album",
                mediaType = MediaType.ALBUM,
                album = "Album",
            )
            stubProvider("album1", remoteSnapshot(MediaDetail(item = album)))
            coEvery { audioQueueFacade.startInstantMix(any(), any(), any()) } returns
                AudioQueueOutcome.Started(emptyList(), 0)

            viewModel.onEvent(DetailUiEvent.LoadItem("album1"))
            advanceUntilIdle()

            viewModel.onEvent(DetailUiEvent.StartInstantMix)
            advanceUntilIdle()

            coVerify(exactly = 1) { audioQueueFacade.startInstantMix("album1", "Album", any()) }
        }

    @Test
    fun startInstantMix_success_fallsBackToItemNameWhenAlbumMissing() =
        runTest(mainDispatcherRule.testDispatcher) {
            backgroundScope.launch { viewModel.uiState.collect { /* warm */ } }
            val track = MediaItem(id = "t1", name = "Track", mediaType = MediaType.AUDIO)
            stubProvider("t1", remoteSnapshot(MediaDetail(item = track)))
            coEvery { audioQueueFacade.startInstantMix(any(), any(), any()) } returns
                AudioQueueOutcome.Started(emptyList(), 0)

            viewModel.onEvent(DetailUiEvent.LoadItem("t1"))
            advanceUntilIdle()

            viewModel.onEvent(DetailUiEvent.StartInstantMix)
            advanceUntilIdle()

            coVerify(exactly = 1) { audioQueueFacade.startInstantMix("t1", "Track", any()) }
        }

    @Test
    fun startInstantMix_emptyMix_emitsEmptyMessageAndDoesNotPlay() =
        runTest(mainDispatcherRule.testDispatcher) {
            backgroundScope.launch { viewModel.uiState.collect { /* warm */ } }
            val album = MediaItem(id = "album1", name = "Album", mediaType = MediaType.ALBUM)
            stubProvider("album1", remoteSnapshot(MediaDetail(item = album)))
            coEvery { audioQueueFacade.startInstantMix(any(), any(), any()) } returns AudioQueueOutcome.Empty
            val firstMessage = CompletableDeferred<DetailMessage>()
            // Unconfined so the collector subscribes immediately (replay = 0 — an
            // emission before subscription is dropped); backgroundScope so the
            // never-completing collector is cancelled when the test body ends.
            backgroundScope.launch(UnconfinedTestDispatcher(mainDispatcherRule.testDispatcher.scheduler)) {
                viewModel.messages.collect { firstMessage.complete(it) }
            }

            viewModel.onEvent(DetailUiEvent.LoadItem("album1"))
            advanceUntilIdle()

            viewModel.onEvent(DetailUiEvent.StartInstantMix)
            advanceUntilIdle()

            assertTrue(firstMessage.isCompleted, "instant mix empty message was not emitted")
            assertEquals(
                strings.get(Res.string.detail_instant_mix_empty),
                (firstMessage.await() as DetailMessage.Text).text,
            )
        }

    @Test
    fun startInstantMix_failure_emitsFailureMessageAndDoesNotPlay() =
        runTest(mainDispatcherRule.testDispatcher) {
            backgroundScope.launch { viewModel.uiState.collect { /* warm */ } }
            val album = MediaItem(id = "album1", name = "Album", mediaType = MediaType.ALBUM)
            stubProvider("album1", remoteSnapshot(MediaDetail(item = album)))
            coEvery { audioQueueFacade.startInstantMix(any(), any(), any()) } returns
                AudioQueueOutcome.Failed(RuntimeException("boom"))
            val firstMessage = CompletableDeferred<DetailMessage>()
            // Unconfined so the collector subscribes immediately (replay = 0); see
            // the empty-mix test above for the pattern rationale.
            backgroundScope.launch(UnconfinedTestDispatcher(mainDispatcherRule.testDispatcher.scheduler)) {
                viewModel.messages.collect { firstMessage.complete(it) }
            }

            viewModel.onEvent(DetailUiEvent.LoadItem("album1"))
            advanceUntilIdle()

            viewModel.onEvent(DetailUiEvent.StartInstantMix)
            advanceUntilIdle()

            assertTrue(firstMessage.isCompleted, "instant mix failure message was not emitted")
            assertEquals(
                strings.get(Res.string.detail_instant_mix_failed),
                (firstMessage.await() as DetailMessage.Text).text,
            )
        }

    @Test
    fun startInstantMix_suppressedByGuard_emitsNoMessage() =
        runTest(mainDispatcherRule.testDispatcher) {
            backgroundScope.launch { viewModel.uiState.collect { /* warm */ } }
            val album = MediaItem(id = "album1", name = "Album", mediaType = MediaType.ALBUM)
            stubProvider("album1", remoteSnapshot(MediaDetail(item = album)))
            coEvery { audioQueueFacade.startInstantMix(any(), any(), any()) } returns AudioQueueOutcome.Suppressed
            val firstMessage = CompletableDeferred<DetailMessage>()
            // Unconfined so the collector subscribes immediately (replay = 0); see
            // the empty-mix test above for the pattern rationale.
            backgroundScope.launch(UnconfinedTestDispatcher(mainDispatcherRule.testDispatcher.scheduler)) {
                viewModel.messages.collect { firstMessage.complete(it) }
            }

            viewModel.onEvent(DetailUiEvent.LoadItem("album1"))
            advanceUntilIdle()

            viewModel.onEvent(DetailUiEvent.StartInstantMix)
            advanceUntilIdle()

            // A suppressed start (navigation drift) is silent by design.
            assertFalse(firstMessage.isCompleted)
        }

    @Test
    fun startInstantMix_nonAudioItem_isNoOp() =
        runTest(mainDispatcherRule.testDispatcher) {
            backgroundScope.launch { viewModel.uiState.collect { /* warm */ } }
            stubProvider(
                "m1",
                remoteSnapshot(MediaDetail(item = MediaItem(id = "m1", name = "Movie", mediaType = MediaType.MOVIE))),
            )

            viewModel.onEvent(DetailUiEvent.LoadItem("m1"))
            advanceUntilIdle()

            viewModel.onEvent(DetailUiEvent.StartInstantMix)
            advanceUntilIdle()

            // Non-audio items short-circuit before the facade is touched.
            coVerify(exactly = 0) { audioQueueFacade.startInstantMix(any(), any(), any()) }
        }

    /**
     * Stubs a single-season REMOTE series snapshot via the fake provider, plus
     * [MediaDetailProvider.applyOptimisticSeasonRewrite] so markSeason's
     * optimistic flip + smart-play recompute resolve. The rewrite stub mirrors
     * the real provider: applies the transform, rebuilds the snapshot's episode
     * sections, bumps the content generation, and pushes a new Loaded through
     * the provider flow so the VM's reducer adopts it. (The real provider also
     * invalidates the catalogue for re-entry; that's covered by the provider's
     * own tests, not asserted here.)
     */
    private fun stubSeries(seriesId: String, season: MediaItem, episodes: List<MediaItem>) {
        val detail = MediaDetail(item = MediaItem(id = seriesId, name = "Show", mediaType = MediaType.SERIES))
        val comparator = playbackOrderComparator()
        val sorted = episodes.sortedWith(comparator)
        val flow = stubProvider(
            seriesId,
            remoteSnapshot(
                detail = detail,
                seasons = listOf(season),
                episodesBySeason = mapOf(season.id to episodes),
                fetchedSeasonIds = setOf(season.id),
                sortedEpisodes = sorted,
            ),
        )
        coEvery { mediaDetailProvider.applyOptimisticSeasonRewrite(seriesId, season.id, any()) } answers {
            val transform = thirdArg<(List<MediaItem>) -> List<MediaItem>>()
            val rewritten = transform(episodes)
            val current = (flow.value as DetailLoadState.Loaded).snapshot
            flow.value = DetailLoadState.Loaded(
                current.copy(
                    episodesBySeason = mapOf(season.id to rewritten),
                    sortedEpisodes = rewritten.sortedWith(comparator),
                    contentGeneration = current.contentGeneration + 1,
                ),
            )
        }
    }

    private fun playbackOrderComparator() = compareBy<MediaItem>(
        { it.seasonNumber ?: Int.MAX_VALUE },
        { it.episodeNumber ?: it.indexNumber ?: Int.MAX_VALUE },
        { it.name },
    )

    private fun episode(
        id: String,
        season: Int,
        episode: Int,
        isPlayed: Boolean = false,
        positionTicks: Long? = null,
    ) = MediaItem(
        id = id,
        name = "Episode $episode",
        mediaType = MediaType.EPISODE,
        seasonNumber = season,
        episodeNumber = episode,
        indexNumber = episode,
        isPlayed = isPlayed,
        playbackPositionTicks = positionTicks,
        seriesId = "s1",
        seasonId = "season1",
    )

    @Test
    fun setShowDetailUpNext_delegatesToLibraryStore() = runTest(mainDispatcherRule.testDispatcher) {
        viewModel.onEvent(DetailUiEvent.SetShowDetailUpNext(false))
        advanceUntilIdle()
        coVerify { libraryStore.setShowDetailUpNext(false) }

        viewModel.onEvent(DetailUiEvent.SetShowDetailUpNext(true))
        advanceUntilIdle()
        coVerify { libraryStore.setShowDetailUpNext(true) }
    }

    /**
     * Awaits a [DetailUiState.SmartPlayTarget] matching [predicate].
     *
     * The smart-play recompute launches on `Dispatchers.Default`, which is NOT
     * driven by the test dispatcher — so `advanceUntilIdle()` alone can return
     * before that launch posts its update. Yielding the test coroutine lets the
     * Default thread actually run; we poll up to a hard cap so a genuine logic
     * failure still fails the test instead of hanging.
     */
    private suspend fun TestScope.awaitSmartPlayTarget(
        predicate: (DetailUiState.SmartPlayTarget) -> Boolean,
    ): DetailUiState.SmartPlayTarget {
        val deadline = System.currentTimeMillis() + 2_000
        while (System.currentTimeMillis() < deadline) {
            val target = viewModel.uiState.value.late.smartPlayTarget
            if (target != null && predicate(target)) return target
            // Let the Dispatchers.Default recompute make progress before re-checking.
            delay(10)
            advanceUntilIdle()
        }
        error(
            "smartPlayTarget never matched within timeout. " +
                "Last value: ${viewModel.uiState.value.late.smartPlayTarget}",
        )
    }
}

package com.raulshma.jellyplay.feature.details

import com.raulshma.jellyplay.core.data.offline.OfflineModeManager
import com.raulshma.jellyplay.core.data.playback.AudioQueueFacade
import com.raulshma.jellyplay.core.data.repository.ArrProgressStore
import com.raulshma.jellyplay.core.data.repository.ArrRepository
import com.raulshma.jellyplay.core.data.repository.AuthRepository
import com.raulshma.jellyplay.core.data.repository.DetailLoadState
import com.raulshma.jellyplay.core.data.repository.MediaDetailProvider
import com.raulshma.jellyplay.core.network.api.LibraryApiClient
import com.raulshma.jellyplay.core.model.JellyPlayEpisodeScore
import com.raulshma.jellyplay.core.model.JellyPlayPluginOmdbAwards
import com.raulshma.jellyplay.core.model.JellyPlayPluginRating
import com.raulshma.jellyplay.core.network.api.JellyPlayRatingsRoutes
import com.raulshma.jellyplay.core.data.repository.MediaCatalogueEnrichments
import com.raulshma.jellyplay.core.data.repository.CollectionOperations
import com.raulshma.jellyplay.core.data.repository.DetailFeed
import com.raulshma.jellyplay.core.data.repository.UserDataChanges
import com.raulshma.jellyplay.core.data.repository.MetadataEditorRepository
import com.raulshma.jellyplay.core.data.repository.OfflineRepository
import com.raulshma.jellyplay.core.data.repository.PlaybackRepository
import com.raulshma.jellyplay.core.data.repository.PlaylistRepository
import com.raulshma.jellyplay.core.data.repository.SeerrRepository
import com.raulshma.jellyplay.core.data.repository.SeriesDownloadPolicyStore
import com.raulshma.jellyplay.core.data.repository.SyncPlayRepository
import com.raulshma.jellyplay.core.data.download.DownloadIntake
import com.raulshma.jellyplay.core.data.download.MediaDownloadActions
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
import com.raulshma.jellyplay.core.model.JellyPlayPluginFeatures
import com.raulshma.jellyplay.core.model.MediaDetail
import com.raulshma.jellyplay.core.model.MediaDetailSnapshot
import com.raulshma.jellyplay.core.model.MediaItem
import com.raulshma.jellyplay.core.model.MediaSegment
import com.raulshma.jellyplay.core.model.MediaSegmentType
import com.raulshma.jellyplay.core.model.MediaType
import com.raulshma.jellyplay.core.model.NetworkStatus
import com.raulshma.jellyplay.core.model.RemoteConnectivity
import com.raulshma.jellyplay.core.model.SearchResult
import com.raulshma.jellyplay.core.model.UserDataChange
import com.raulshma.jellyplay.core.model.arr.ArrDownloadStatus
import com.raulshma.jellyplay.core.model.arr.ArrQueueItem
import com.raulshma.jellyplay.core.model.arr.ArrServiceSummary
import com.raulshma.jellyplay.core.model.seerr.SeerrPreferences
import com.raulshma.jellyplay.core.testfixtures.FakeUserDataMutator
import com.raulshma.jellyplay.core.testfixtures.MainDispatcherRule
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.BeforeTest
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.Test
import org.junit.Rule

/**
 * The declared enrichment fan-out ([DetailViewModel.enrichments] evaluated by
 * [DetailViewModel.runEnrichments]) pinned end-to-end: given a resolved
 * snapshot of type X with capabilities Y, the gated enrichments fire — and
 * NOT the others. Observable firing is each declaration's uiState write
 * (relatedItems / specialFeatures / segment booleans / sonarrServersResolved /
 * localRelatedItems / collectionItems) plus the theme-music and Arr seams.
 *
 * The harness mirrors [DetailViewModelTest] (MockK collaborators, fake
 * provider per item, Main test dispatcher); bodies are the former
 * hand-launched blocks verbatim, so the assertions are the same observable
 * behavior the screen saw before the fan-out became data.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class DetailViewModelEnrichmentsTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()


    private val strings = fakeDetailStrings()

    private lateinit var detailFeed: DetailFeed
    private lateinit var collectionOperations: CollectionOperations
    private lateinit var userDataChanges: UserDataChanges

    // The browse-catalogue enrichments fake (the franchise row's source read).
    // Defaults to success/empty; tests override via boxSetResults and assert
    // reachability via boxSetCalls.
    private val catalogueEnrichments = object : MediaCatalogueEnrichments {
        val boxSetResults = HashMap<String, Result<List<com.raulshma.jellyplay.core.model.CollectionSummary>>>()
        val boxSetCalls = mutableListOf<String>()
        override suspend fun getTags(parentId: String?): Result<List<String>> =
            Result.success(emptyList())
        override suspend fun getBoxSetsContaining(itemId: String): Result<List<com.raulshma.jellyplay.core.model.CollectionSummary>> {
            boxSetCalls += itemId
            return boxSetResults[itemId] ?: Result.success(emptyList())
        }
    }
    private lateinit var libraryApiClient: LibraryApiClient
    private lateinit var mediaDetailProvider: MediaDetailProvider
    private lateinit var playbackRepository: PlaybackRepository
    private lateinit var offlineRepository: OfflineRepository
    private lateinit var seerrRepository: SeerrRepository
    private lateinit var arrRepository: ArrRepository
    private lateinit var themeMusicPlayer: DetailThemeMusic
    private lateinit var projections: PreferenceProjections

    private val providerFlows = mutableMapOf<String, MutableStateFlow<DetailLoadState>>()
    private val userDataEvents = MutableSharedFlow<UserDataChange>(extraBufferCapacity = 64)

    private lateinit var viewModel: DetailViewModel

    @BeforeTest
    fun setUp() {
        detailFeed = mockk(relaxed = true)
        collectionOperations = mockk(relaxed = true)
        userDataChanges = mockk(relaxed = true)
        libraryApiClient = mockk(relaxed = true)
        mediaDetailProvider = mockk(relaxed = false)
        playbackRepository = mockk(relaxed = true)
        offlineRepository = mockk(relaxed = true)
        seerrRepository = mockk(relaxed = true)
        arrRepository = mockk(relaxed = true)
        themeMusicPlayer = mockk(relaxed = true)
        // The VM folds the seam's playing flow into uiState — a real
        // StateFlow, not a relaxed mock.
        every { themeMusicPlayer.isPlaying } returns MutableStateFlow(false)

        every { seerrRepository.preferences } returns MutableStateFlow(SeerrPreferences())
        val offlineModeManager = mockk<OfflineModeManager>(relaxed = true)
        every { offlineModeManager.networkStatus } returns MutableStateFlow(NetworkStatus.Online)
        coEvery { detailFeed.getSimilarItems(any(), any()) } returns Result.success(emptyList())
        coEvery { libraryApiClient.getSpecialFeatures(any()) } returns Result.success(emptyList())
        // The franchise rows' BoxSet-ancestor read — the injected
        // [catalogueEnrichments] fake defaults to success/empty (no ancestor
        // → no rows). Individual tests override via boxSetResults.
        // The "Airing next" strip fetch — empty keeps the strip absent.
        // Individual tests override.
        coEvery { libraryApiClient.getUpcoming(any(), any(), any()) } returns Result.success(emptyList())
        // The merged trailer list's local leg — empty keeps the list
        // remote-only (the remote-only shape). Individual tests override.
        coEvery { libraryApiClient.getLocalTrailers(any()) } returns Result.success(emptyList())
        // The ambient ThemeVideo leg — empty keeps the hero on the
        // embed/static (every embed/static shape). Individual tests override.
        coEvery { libraryApiClient.getThemeVideos(any()) } returns Result.success(emptyList())
        coEvery { playbackRepository.getMediaSegments(any()) } returns Result.success(emptyList())
        coEvery { seerrRepository.getTmdbVideos(any(), any()) } returns Result.success(emptyList())
        coEvery { seerrRepository.getTmdbReviews(any(), any()) } returns Result.success(emptyList())
        // The externalRatings enrichment's Seerr leg — an empty payload
        // keeps every fallback behavior (the strip falls through to the TMDB
        // seam, unwired unless a test injects it, and stays absent).
        coEvery { seerrRepository.getRatings(any(), any()) } returns
            Result.success(com.raulshma.jellyplay.core.model.seerr.SeerrRatings())
        coEvery { mediaDetailProvider.refresh(any()) } returns Unit
        every { userDataChanges.userDataChanges } returns userDataEvents
        coEvery { mediaDetailProvider.applyOptimisticItemState(any(), any(), any()) } returns Unit
        every { mediaDetailProvider.invalidate(any()) } returns Unit
        coEvery { arrRepository.resolveServers() } returns Result.success(ArrServiceSummary())
        coEvery { offlineRepository.getLocalRelated(any(), any(), any(), any()) } returns emptyList()

        projections = mockk(relaxed = true)
        every { projections.detailPreferences } returns MutableStateFlow(DetailPreferences())
        val homeDiscoveryStore = mockk<HomeDiscoveryStore>(relaxed = true)
        every { homeDiscoveryStore.homeDiscovery } returns MutableStateFlow(HomeDiscoverySlice())
        val experimentalStore = mockk<ExperimentalStore>(relaxed = true)
        every { experimentalStore.experimental } returns MutableStateFlow(ExperimentalSlice())
        val engineStore = mockk<PlayerEngineStore>(relaxed = true)
        every { engineStore.playerEngine } returns MutableStateFlow(PlayerEngineSlice())
        val libraryStore = mockk<LibraryStore>(relaxed = true)
        every { libraryStore.library } returns MutableStateFlow(LibrarySlice())

        viewModel = buildViewModel()
    }

    /**
     * The setUp construction, extractable so a single test can flip a
     * pre-construction stub (the Seerr connection flags — the combine captures
     * the preferences flow at construction time) or inject the TMDB
     * fallback / plugin-arm seams before building.
     */
    private fun buildViewModel(
        tmdbApiClient: com.raulshma.jellyplay.core.network.api.TmdbApiClient? = null,
        pluginArms: DetailPluginArms = DetailPluginArms(),
        appearanceStore: com.raulshma.jellyplay.core.datastore.appearance.AppearanceStore? = null,
        arrProgressStore: ArrProgressStore? = null,
    ): DetailViewModel = DetailViewModel(
        storageProbe = mockk<DetailStorageProbe>(relaxed = true),
        strings = strings,
        detailFeed = detailFeed,
        collectionOperations = collectionOperations,
        userDataChanges = userDataChanges,
        mediaCatalogueEnrichments = catalogueEnrichments,
        libraryApiClient = libraryApiClient,
        collectionApiClient = mockk<com.raulshma.jellyplay.core.network.api.CollectionApiClient>(relaxed = true),
        userDataMutator = FakeUserDataMutator(mediaDetailProvider),
        mediaDetailProvider = mediaDetailProvider,
        playbackRepository = playbackRepository,
        imageUrlProvider = mockk<ImageUrlProvider>(relaxed = true),
        artworkUrls = ArtworkUrls.EMPTY,
        offlineRepository = offlineRepository,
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
            arrRepository = arrRepository,
            offlineModeManager = mockk<OfflineModeManager>(relaxed = true).also {
                every { it.networkStatus } returns MutableStateFlow(NetworkStatus.Online)
            },
        ),
        audioQueueFacade = mockk<AudioQueueFacade>(),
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
        ),
        mediaDownloadActions = mockk<MediaDownloadActions>(relaxed = true),
        smartPlayDispatcher = mainDispatcherRule.testDispatcher,
        tmdbApiClient = tmdbApiClient,
        pluginArms = pluginArms,
        appearanceStore = appearanceStore,
        arrProgressStore = arrProgressStore,
    ).also { it.onEvent(DetailUiEvent.Resumed) }

    private fun stubProvider(
        itemId: String,
        initial: DetailLoadState = DetailLoadState.Loading,
    ): MutableStateFlow<DetailLoadState> {
        val flow = MutableStateFlow(initial)
        providerFlows[itemId] = flow
        every { mediaDetailProvider.observe(itemId) } returns flow
        return flow
    }

    private fun snapshot(
        origin: DetailOrigin,
        detail: MediaDetail,
        remoteDiscoveryAllowed: Boolean,
        contentGeneration: Long = 0L,
        seasons: List<MediaItem> = emptyList(),
    ): DetailLoadState.Loaded = DetailLoadState.Loaded(
        MediaDetailSnapshot(
            detail = detail,
            context = DetailContext(
                origin = origin,
                connectivity = if (origin == DetailOrigin.REMOTE) {
                    RemoteConnectivity.AVAILABLE
                } else {
                    RemoteConnectivity.BLOCKED
                },
                download = null,
                syncState = null,
                seriesAggregate = null,
            ),
            capabilities = DetailCapabilities(
                remoteDiscovery = remoteDiscoveryAllowed,
                remoteStreamSelection = remoteDiscoveryAllowed,
                localSubtitleSelection = false,
                localStreamInfo = false,
                personNavigation = remoteDiscoveryAllowed,
                studioNavigation = remoteDiscoveryAllowed,
                smartPlay = remoteDiscoveryAllowed,
                remoteWorkAllowed = remoteDiscoveryAllowed,
                localDownloadManagement = false,
                tagNavigation = remoteDiscoveryAllowed,
                chapters = false,
            ),
            assets = DetailAssets(),
            seasons = seasons,
            episodesBySeason = emptyMap(),
            fetchedSeasonIds = emptySet(),
            sortedEpisodes = emptyList(),
            albumTracks = emptyList(),
            localSubtitles = emptyList(),
            contentGeneration = contentGeneration,
        ),
    )

    private fun loadAndSettle(itemId: String, loaded: DetailLoadState.Loaded) = runTest(mainDispatcherRule.testDispatcher) {
        backgroundScope.launch { viewModel.uiState.collect { /* warm */ } }
        stubProvider(itemId, loaded)
        viewModel.onEvent(DetailUiEvent.LoadItem(itemId))
        advanceUntilIdle()
    }

    // ── The gate table ───────────────────────────────────────────────────

    @Test
    fun remoteMovieWithDiscovery_firesAllRemoteEnrichments_andNoneOfTheLocalOnes() = runTest(mainDispatcherRule.testDispatcher) {
        backgroundScope.launch { viewModel.uiState.collect { /* warm */ } }
        coEvery { detailFeed.getSimilarItems("m1", limit = 12) } returns
            Result.success(listOf(MediaItem(id = "other", name = "Other", mediaType = MediaType.MOVIE)))
        coEvery { libraryApiClient.getSpecialFeatures("m1") } returns
            Result.success(listOf(MediaItem(id = "extra1", name = "Extra", mediaType = MediaType.MOVIE)))
        coEvery { playbackRepository.getMediaSegments("m1") } returns Result.success(
            listOf(
                MediaSegment(id = "seg1", itemId = "m1", type = MediaSegmentType.INTRO, startTicks = 0L, endTicks = 10L),
                MediaSegment(id = "seg2", itemId = "m1", type = MediaSegmentType.OUTRO, startTicks = 20L, endTicks = 30L),
            ),
        )
        stubProvider(
            "m1",
            snapshot(
                origin = DetailOrigin.REMOTE,
                detail = MediaDetail(item = MediaItem(id = "m1", name = "Movie", mediaType = MediaType.MOVIE)),
                remoteDiscoveryAllowed = true,
            ),
        )

        viewModel.onEvent(DetailUiEvent.LoadItem("m1"))
        advanceUntilIdle()

        val state = viewModel.uiState.value
        // remote-only enrichments fired…
        assertTrue(state.late.relatedItems.map { it.id } == listOf("other"), "similarItems wrote relatedItems (self-filtered)")
        assertTrue(state.late.specialFeatures.map { it.id } == listOf("extra1"), "specialFeatures fired")
        assertTrue(state.late.hasIntroSegment && state.late.hasCreditSegment, "mediaSegments fired")
        verify { themeMusicPlayer.playThemeFor("m1") }
        // …and the local/collection/arr ones did NOT.
        assertTrue(state.late.localRelatedItems.isEmpty())
        assertTrue(state.late.collectionItems.isEmpty())
        assertFalse(state.sonarrServersResolved)
        coVerify(exactly = 0) { offlineRepository.getLocalRelated(any(), any(), any(), any()) }
        coVerify(exactly = 0) { collectionOperations.getCollectionItems(any(), any(), any(), any()) }
        coVerify(exactly = 0) { arrRepository.resolveServers() }
    }

    @Test
    fun remoteSeriesWithTvdb_resolvesArrServers_forCanManageSeries() = runTest(mainDispatcherRule.testDispatcher) {
        backgroundScope.launch { viewModel.uiState.collect { /* warm */ } }
        coEvery { arrRepository.resolveServers() } returns Result.success(
            ArrServiceSummary(sonarrServers = listOf(mockk(relaxed = true))),
        )
        stubProvider(
            "s1",
            snapshot(
                origin = DetailOrigin.REMOTE,
                detail = MediaDetail(
                    item = MediaItem(id = "s1", name = "Series", mediaType = MediaType.SERIES),
                    providerIds = mapOf("tvdb" to "12345"),
                ),
                remoteDiscoveryAllowed = true,
            ),
        )

        viewModel.onEvent(DetailUiEvent.LoadItem("s1"))
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value.sonarrServersResolved, "arrServerResolve fired for SERIES with tvdb")
    }

    @Test
    fun remoteEpisodeWithoutTvdb_skipsArrResolve() = runTest(mainDispatcherRule.testDispatcher) {
        backgroundScope.launch { viewModel.uiState.collect { /* warm */ } }
        stubProvider(
            "e1",
            snapshot(
                origin = DetailOrigin.REMOTE,
                detail = MediaDetail(
                    item = MediaItem(
                        id = "e1",
                        name = "Episode",
                        mediaType = MediaType.EPISODE,
                        seriesId = "s1",
                    ),
                    providerIds = mapOf("tvdb" to "not-a-number"),
                ),
                remoteDiscoveryAllowed = true,
            ),
        )

        viewModel.onEvent(DetailUiEvent.LoadItem("e1"))
        advanceUntilIdle()

        coVerify(exactly = 0) { arrRepository.resolveServers() }
        assertFalse(viewModel.uiState.value.sonarrServersResolved)
    }

    @Test
    fun localSnapshot_firesOnlyLocalRelated_andNoRemoteEnrichment() = runTest(mainDispatcherRule.testDispatcher) {
        backgroundScope.launch { viewModel.uiState.collect { /* warm */ } }
        coEvery { offlineRepository.getLocalRelated(any(), any(), any(), any()) } returns
            listOf(MediaItem(id = "local1", name = "Local", mediaType = MediaType.MOVIE))
        stubProvider(
            "dl1",
            snapshot(
                origin = DetailOrigin.LOCAL_OFFLINE_MODE,
                detail = MediaDetail(
                    item = MediaItem(
                        id = "dl1",
                        name = "Downloaded",
                        mediaType = MediaType.MOVIE,
                        genres = listOf("Drama"),
                    ),
                ),
                remoteDiscoveryAllowed = false,
            ),
        )

        viewModel.onEvent(DetailUiEvent.LoadItem("dl1"))
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertTrue(state.late.localRelatedItems.map { it.id } == listOf("local1"), "localRelatedItems fired")
        // Every remote-only enrichment stayed cold.
        assertTrue(state.late.relatedItems.isEmpty())
        assertTrue(state.late.specialFeatures.isEmpty())
        assertFalse(state.late.hasIntroSegment)
        assertFalse(state.late.hasCreditSegment)
        assertTrue(state.late.collectionItems.isEmpty())
        coVerify(exactly = 0) { detailFeed.getSimilarItems(any(), any()) }
        coVerify(exactly = 0) { libraryApiClient.getSpecialFeatures(any()) }
        coVerify(exactly = 0) { playbackRepository.getMediaSegments(any()) }
        coVerify(exactly = 0) { collectionOperations.getCollectionItems(any(), any(), any(), any()) }
        coVerify(exactly = 0) { arrRepository.resolveServers() }
    }

    @Test
    fun localSnapshotWithoutGenresOrStudios_skipsEvenLocalRelated() = runTest(mainDispatcherRule.testDispatcher) {
        backgroundScope.launch { viewModel.uiState.collect { /* warm */ } }
        stubProvider(
            "dl2",
            snapshot(
                origin = DetailOrigin.LOCAL_OFFLINE_MODE,
                detail = MediaDetail(
                    item = MediaItem(id = "dl2", name = "Bare", mediaType = MediaType.MOVIE),
                ),
                remoteDiscoveryAllowed = false,
            ),
        )

        viewModel.onEvent(DetailUiEvent.LoadItem("dl2"))
        advanceUntilIdle()

        coVerify(exactly = 0) { offlineRepository.getLocalRelated(any(), any(), any(), any()) }
        assertTrue(viewModel.uiState.value.late.localRelatedItems.isEmpty())
    }

    @Test
    fun remoteCollection_firesCollectionItems_onTopOfTheRemoteSet() = runTest(mainDispatcherRule.testDispatcher) {
        backgroundScope.launch { viewModel.uiState.collect { /* warm */ } }
        coEvery { collectionOperations.getCollectionItems("c1", any(), any(), any()) } returns
            Result.success(
                SearchResult(
                    items = listOf(MediaItem(id = "ci1", name = "Member", mediaType = MediaType.MOVIE)),
                    totalRecordCount = 1,
                    startIndex = 0,
                ),
            )
        stubProvider(
            "c1",
            snapshot(
                origin = DetailOrigin.REMOTE,
                detail = MediaDetail(item = MediaItem(id = "c1", name = "Collection", mediaType = MediaType.COLLECTION)),
                remoteDiscoveryAllowed = true,
            ),
        )

        viewModel.onEvent(DetailUiEvent.LoadItem("c1"))
        advanceUntilIdle()

        assertEquals(listOf("ci1"), viewModel.uiState.value.late.collectionItems.map { it.id })
    }

    @Test
    fun remoteSnapshotWithoutDiscoveryCapability_startsNoRemoteEnrichment() = runTest(mainDispatcherRule.testDispatcher) {
        backgroundScope.launch { viewModel.uiState.collect { /* warm */ } }
        // Remote ORIGIN but the capability flip off: the single authority for
        // whether discovery may run.
        stubProvider(
            "m2",
            snapshot(
                origin = DetailOrigin.REMOTE,
                detail = MediaDetail(item = MediaItem(id = "m2", name = "Movie", mediaType = MediaType.MOVIE)),
                remoteDiscoveryAllowed = false,
            ),
        )

        viewModel.onEvent(DetailUiEvent.LoadItem("m2"))
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertTrue(state.late.relatedItems.isEmpty())
        assertTrue(state.late.specialFeatures.isEmpty())
        assertFalse(state.late.hasIntroSegment)
        coVerify(exactly = 0) { detailFeed.getSimilarItems(any(), any()) }
        coVerify(exactly = 0) { libraryApiClient.getSpecialFeatures(any()) }
        coVerify(exactly = 0) { playbackRepository.getMediaSegments(any()) }
        verify(exactly = 0) { themeMusicPlayer.playThemeFor(any()) }
    }

    @Test
    fun attachmentTick_doesNotRefireAnyEnrichment() = runTest(mainDispatcherRule.testDispatcher) {
        backgroundScope.launch { viewModel.uiState.collect { /* warm */ } }
        val flow = stubProvider(
            "m3",
            snapshot(
                origin = DetailOrigin.REMOTE,
                detail = MediaDetail(item = MediaItem(id = "m3", name = "Movie", mediaType = MediaType.MOVIE)),
                remoteDiscoveryAllowed = true,
            ),
        )
        viewModel.onEvent(DetailUiEvent.LoadItem("m3"))
        advanceUntilIdle()

        // Same contentGeneration re-emission (a download-completion attachment
        // tick from the still-collecting provider stream — capabilities flip,
        // generation does not): the reducer adopts only
        // context/capabilities/assets and the enrichment fan-out must not
        // re-run.
        flow.value = (flow.value as DetailLoadState.Loaded).let { loaded ->
            val capabilities = loaded.snapshot.capabilities.copy(localDownloadManagement = true)
            loaded.copy(snapshot = loaded.snapshot.copy(capabilities = capabilities))
        }
        advanceUntilIdle()

        // The similar-items fetch ran exactly once across both emissions —
        // the tick adopted the same generation and skipped the fan-out.
        coVerify(exactly = 1) { detailFeed.getSimilarItems("m3", limit = 12) }
        verify(exactly = 1) { themeMusicPlayer.playThemeFor(any()) }
    }

    @Test
    fun nestedDetailRestartsParentThemeWithoutReloadingItsRows() = runTest(mainDispatcherRule.testDispatcher) {
        for (id in listOf("parent", "child")) {
            stubProvider(
                id,
                snapshot(
                    origin = DetailOrigin.REMOTE,
                    detail = MediaDetail(item = MediaItem(id = id, name = id, mediaType = MediaType.MOVIE)),
                    remoteDiscoveryAllowed = true,
                ),
            )
        }
        viewModel.onEvent(DetailUiEvent.LoadItem("parent"))
        advanceUntilIdle()
        viewModel.onEvent(DetailUiEvent.Paused)
        val child = buildViewModel()
        child.onEvent(DetailUiEvent.LoadItem("child"))
        advanceUntilIdle()
        child.onEvent(DetailUiEvent.Paused)
        viewModel.onEvent(DetailUiEvent.LoadItem("parent"))
        viewModel.onEvent(DetailUiEvent.Resumed)
        advanceUntilIdle()
        child.onEvent(DetailUiEvent.Paused) // A late disposal must leave the restored parent alone.

        io.mockk.verifyOrder {
            themeMusicPlayer.playThemeFor("parent")
            themeMusicPlayer.stop()
            themeMusicPlayer.playThemeFor("child")
            themeMusicPlayer.stop()
            themeMusicPlayer.playThemeFor("parent")
        }
        verify(exactly = 2) { themeMusicPlayer.stop() }
        coVerify(exactly = 1) { detailFeed.getSimilarItems("parent", limit = 12) }
    }

    // ── the themeMusic enrichment gate — the pref/mute matrix ────────

    @Test
    fun themeMusic_gate_respectsGlobalPrefAndPerSeriesMute() = runTest(mainDispatcherRule.testDispatcher) {
        backgroundScope.launch { viewModel.uiState.collect { /* warm */ } }
        val prefs = MutableStateFlow(DetailPreferences())
        every { projections.detailPreferences } returns prefs
        viewModel = buildViewModel()

        fun stubSeries(id: String) {
            stubProvider(
                id,
                snapshot(
                    origin = DetailOrigin.REMOTE,
                    detail = MediaDetail(item = MediaItem(id = id, name = "Series", mediaType = MediaType.SERIES)),
                    remoteDiscoveryAllowed = true,
                ),
            )
        }

        // (a) defaults (pref ON, nothing muted) → plays.
        stubSeries("g1")
        viewModel.onEvent(DetailUiEvent.LoadItem("g1"))
        advanceUntilIdle()
        verify(exactly = 1) { themeMusicPlayer.playThemeFor("g1") }

        // (b) global pref OFF → no series plays at all.
        prefs.value = prefs.value.copy(playThemeMusic = false)
        stubSeries("g2")
        viewModel.onEvent(DetailUiEvent.LoadItem("g2"))
        advanceUntilIdle()
        verify(exactly = 0) { themeMusicPlayer.playThemeFor("g2") }

        // (c) pref back ON but THIS series muted → still no play.
        prefs.value = DetailPreferences(themeMusicMutedSeriesIds = setOf("g3"))
        stubSeries("g3")
        viewModel.onEvent(DetailUiEvent.LoadItem("g3"))
        advanceUntilIdle()
        verify(exactly = 0) { themeMusicPlayer.playThemeFor("g3") }

        // (d) pref ON and a DIFFERENT series muted → plays.
        stubSeries("g4")
        viewModel.onEvent(DetailUiEvent.LoadItem("g4"))
        advanceUntilIdle()
        verify(exactly = 1) { themeMusicPlayer.playThemeFor("g4") }
    }

    // ── external-ratings: the externalRatings enrichment — source-fallback matrix ──────

    private fun tmdbRatedMovie(itemId: String = "er1") =
        MediaDetail(
            item = MediaItem(id = itemId, name = "Movie", mediaType = MediaType.MOVIE),
            providerIds = mapOf("tmdb" to "123"),
        )

    @Test
    fun externalRatings_seerrConnected_mapsTheSeerrPayload_andSkipsTmdb() = runTest(mainDispatcherRule.testDispatcher) {
        // Flip the connection-flag stub BEFORE constructing the ViewModel:
        // the uiState combine captures the preferences flow at construction
        // time (the loadSeerrData regression test's convention).
        every { seerrRepository.preferences } returns MutableStateFlow(
            SeerrPreferences(serverUrl = "https://seerr.example.com"),
        )
        val tmdbApiClient = mockk<com.raulshma.jellyplay.core.network.api.TmdbApiClient>(relaxed = true)
        viewModel = buildViewModel(tmdbApiClient = tmdbApiClient)
        backgroundScope.launch { viewModel.uiState.collect { /* warm */ } }
        // Settle the seerr-flags combine BEFORE the load: the enrichment reads
        // the published isSeerrConnected at fan-out time, so the connection
        // flag must already be folded into uiState (runTest's single
        // advanceUntilIdle at the end races it against the enrichment).
        advanceUntilIdle()
        coEvery { seerrRepository.getMovieDetails(123) } returns
            Result.success(com.raulshma.jellyplay.core.model.seerr.SeerrMovieDetails())
        coEvery { seerrRepository.getRatings(123, "movie") } returns Result.success(
            com.raulshma.jellyplay.core.model.seerr.SeerrRatings(
                rt = com.raulshma.jellyplay.core.model.seerr.SeerrRtRating(criticsScore = 96, audienceScore = 88),
                imdb = com.raulshma.jellyplay.core.model.seerr.SeerrImdbRating(rating = 8.4f),
                tmdb = com.raulshma.jellyplay.core.model.seerr.SeerrTmdbRating(rating = 7.7f),
            ),
        )
        stubProvider("er1", snapshot(DetailOrigin.REMOTE, tmdbRatedMovie(), remoteDiscoveryAllowed = true))

        viewModel.onEvent(DetailUiEvent.LoadItem("er1"))
        advanceUntilIdle()

        val ratings = viewModel.uiState.value.late.externalRatings
        assertEquals(96, ratings.critics)
        assertEquals(88, ratings.audience)
        assertEquals(8.4f, ratings.imdb)
        assertEquals(7.7f, ratings.tmdb)
        // Seerr answered — the TMDB fallback never ran.
        coVerify(exactly = 0) { tmdbApiClient.getDetails(any(), any()) }
    }

    @Test
    fun externalRatings_seerrDisconnected_fallsBackToTheTmdbVoteAggregate() = runTest(mainDispatcherRule.testDispatcher) {
        backgroundScope.launch { viewModel.uiState.collect { /* warm */ } }
        val tmdbApiClient = mockk<com.raulshma.jellyplay.core.network.api.TmdbApiClient>(relaxed = true)
        viewModel = buildViewModel(tmdbApiClient = tmdbApiClient)
        coEvery { tmdbApiClient.getDetails(123, MediaType.MOVIE) } returns Result.success(
            com.raulshma.jellyplay.core.model.seerr.TmdbDetails(voteAverage = 7.456, voteCount = 12),
        )
        stubProvider("er2", snapshot(DetailOrigin.REMOTE, tmdbRatedMovie("er2"), remoteDiscoveryAllowed = true))

        viewModel.onEvent(DetailUiEvent.LoadItem("er2"))
        advanceUntilIdle()

        val ratings = viewModel.uiState.value.late.externalRatings
        assertEquals(7.456f, ratings.tmdb)
        assertEquals("https://www.themoviedb.org/movie/123", ratings.tmdbUrl)
        // Disconnected — the Seerr ratings fetch never started.
        coVerify(exactly = 0) { seerrRepository.getRatings(any(), any()) }
    }

    @Test
    fun externalRatings_seerrFetchFailure_fallsBackToTmdb() = runTest(mainDispatcherRule.testDispatcher) {
        every { seerrRepository.preferences } returns MutableStateFlow(
            SeerrPreferences(serverUrl = "https://seerr.example.com"),
        )
        val tmdbApiClient = mockk<com.raulshma.jellyplay.core.network.api.TmdbApiClient>(relaxed = true)
        viewModel = buildViewModel(tmdbApiClient = tmdbApiClient)
        backgroundScope.launch { viewModel.uiState.collect { /* warm */ } }
        coEvery { seerrRepository.getMovieDetails(123) } returns
            Result.success(com.raulshma.jellyplay.core.model.seerr.SeerrMovieDetails())
        coEvery { seerrRepository.getRatings(123, "movie") } returns Result.failure(RuntimeException("seerr down"))
        coEvery { tmdbApiClient.getDetails(123, MediaType.MOVIE) } returns Result.success(
            com.raulshma.jellyplay.core.model.seerr.TmdbDetails(voteAverage = 6.0),
        )
        stubProvider("er3", snapshot(DetailOrigin.REMOTE, tmdbRatedMovie("er3"), remoteDiscoveryAllowed = true))

        viewModel.onEvent(DetailUiEvent.LoadItem("er3"))
        advanceUntilIdle()

        val ratings = viewModel.uiState.value.late.externalRatings
        assertEquals(6.0f, ratings.tmdb)
        assertNull(ratings.critics)
        assertFalse(viewModel.uiState.value.late.externalRatingsSuppressedByPlugin)
    }

    @Test
    fun externalRatings_preferenceOff_startsNoFetch() = runTest(mainDispatcherRule.testDispatcher) {
        every { projections.detailPreferences } returns
            MutableStateFlow(DetailPreferences(showExternalRatings = false))
        val tmdbApiClient = mockk<com.raulshma.jellyplay.core.network.api.TmdbApiClient>(relaxed = true)
        viewModel = buildViewModel(tmdbApiClient = tmdbApiClient)
        backgroundScope.launch { viewModel.uiState.collect { /* warm */ } }
        stubProvider("er4", snapshot(DetailOrigin.REMOTE, tmdbRatedMovie("er4"), remoteDiscoveryAllowed = true))

        viewModel.onEvent(DetailUiEvent.LoadItem("er4"))
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value.late.externalRatings.isEmpty)
        coVerify(exactly = 0) { seerrRepository.getRatings(any(), any()) }
        coVerify(exactly = 0) { tmdbApiClient.getDetails(any(), any()) }
    }

    @Test
    fun externalRatings_pluginRatingsLive_setsTheDedupeSuppressionFlag() = runTest(mainDispatcherRule.testDispatcher) {
        val tmdbApiClient = mockk<com.raulshma.jellyplay.core.network.api.TmdbApiClient>(relaxed = true)
        val pluginStatusStore =
            mockk<com.raulshma.jellyplay.core.data.session.JellyPlayPluginStatusStore>(relaxed = true)
        val featureGate = mockk<com.raulshma.jellyplay.core.data.session.JellyPlayFeatureGate>(relaxed = true)
        // The catch-all must be registered FIRST: a later matching stub wins,
        // and the Ratings feature must answer true.
        coEvery { featureGate.isAvailableNow(any()) } returns false
        coEvery { featureGate.isAvailableNow(JellyPlayPluginFeatures.Ratings) } returns true
        viewModel = buildViewModel(
            tmdbApiClient = tmdbApiClient,
            pluginArms = DetailPluginArms(
                statusStore = pluginStatusStore,
                featureGate = featureGate,
            ),
        )
        backgroundScope.launch { viewModel.uiState.collect { /* warm */ } }
        coEvery { tmdbApiClient.getDetails(123, MediaType.MOVIE) } returns Result.success(
            com.raulshma.jellyplay.core.model.seerr.TmdbDetails(voteAverage = 7.0),
        )
        stubProvider("er5", snapshot(DetailOrigin.REMOTE, tmdbRatedMovie("er5"), remoteDiscoveryAllowed = true))

        viewModel.onEvent(DetailUiEvent.LoadItem("er5"))
        advanceUntilIdle()

        // The chips resolved (TMDB fallback — the fetch still runs so a live
        // probe against an EMPTY plugin row never loses the strip), and the
        // dedupe flag rode the same write.
        assertEquals(7.0f, viewModel.uiState.value.late.externalRatings.tmdb)
        assertTrue(viewModel.uiState.value.late.externalRatingsSuppressedByPlugin)
        // …which stands the chips down exactly while the plugin row renders:
        // merged into the plugin row when it has content...
        assertFalse(
            externalRatingsMergedIntoPluginRow(
                hasPluginRatings = true,
                external = viewModel.uiState.value.late.externalRatings,
                externalSuppressedByPlugin = viewModel.uiState.value.late.externalRatingsSuppressedByPlugin,
            ),
        )
        // ...and never lost when the plugin row is empty/absent — there the
        // strip stands alone in the header (the placement contract: merge
        // only "while the plugin row renders").
        assertTrue(
            externalRatingsStandaloneInHeader(
                showExternalRatings = true,
                hasPluginRatings = false,
                external = viewModel.uiState.value.late.externalRatings,
            ),
        )
    }

    // (The franchise and upcoming enrichment arms moved to their
    // section modules — their case suites live on in
    // DetailSectionEnrichmentArmsTest, the registry fake-host style where the
    // DetailSectionEnrichmentHost interface is the test surface. The VM-level
    // fan-out pins above still cover the arms firing through the registry
    // splice: the movie matrix's specialFeatures write, the collection
    // members write above, and the discovery-capped cold-start assertions.)

    // ── pluginSeasonRatings: the bounded-parallel per-season TMDB fetch ──

    /**
     * The ratings role's minimal counting fake: per-season canned results
     * (missing seasons degrade to the plugin-404 null payload) plus a
     * per-season-number call log the merge assertions read — a re-run that
     * re-fetches a settled season shows up here immediately.
     */
    private class CountingSeasonRatingsApi(
        private val resultsBySeasonNumber: Map<Int, Result<Map<Int, JellyPlayEpisodeScore>?>> = emptyMap(),
    ) : JellyPlayRatingsRoutes {
        val callsBySeasonNumber = mutableMapOf<Int, Int>()

        override suspend fun getMdbListRatings(imdbId: String): Result<List<JellyPlayPluginRating>?> =
            Result.success(null)

        override suspend fun getTmdbSeasonRatings(
            tmdbId: String,
            seasonNumber: Int,
        ): Result<Map<Int, JellyPlayEpisodeScore>?> {
            callsBySeasonNumber[seasonNumber] = (callsBySeasonNumber[seasonNumber] ?: 0) + 1
            return resultsBySeasonNumber[seasonNumber] ?: Result.success(null)
        }

        override suspend fun getOmdbAwards(imdbId: String): Result<JellyPlayPluginOmdbAwards?> =
            Result.success(null)
    }

    private fun tmdbRatedSeries(itemId: String) =
        MediaDetail(
            item = MediaItem(id = itemId, name = "Series", mediaType = MediaType.SERIES),
            providerIds = mapOf("tmdb" to "123"),
        )

    private fun season(id: String, indexNumber: Int?) =
        MediaItem(id = id, name = "Season", mediaType = MediaType.SEASON, indexNumber = indexNumber)

    /** The plugin wiring the season-ratings enrichment needs: the status
     *  store probe plus a feature gate whose catch-all answers first so only
     *  the `Ratings` feature is live. */
    private fun ratingsFeatureWiredViewModel(ratingsApi: JellyPlayRatingsRoutes): DetailViewModel {
        val pluginStatusStore =
            mockk<com.raulshma.jellyplay.core.data.session.JellyPlayPluginStatusStore>(relaxed = true)
        val featureGate = mockk<com.raulshma.jellyplay.core.data.session.JellyPlayFeatureGate>(relaxed = true)
        // The catch-all must be registered FIRST: a later matching stub wins,
        // and only Ratings may answer true (the externalRatings test's convention).
        coEvery { featureGate.isAvailableNow(any()) } returns false
        coEvery { featureGate.isAvailableNow(JellyPlayPluginFeatures.Ratings) } returns true
        return buildViewModel(
            pluginArms = DetailPluginArms(
                statusStore = pluginStatusStore,
                featureGate = featureGate,
                ratingsApi = ratingsApi,
            ),
        )
    }

    @Test
    fun seasonRatings_multipleSeasons_mapsEveryScoredSeasonById() = runTest(mainDispatcherRule.testDispatcher) {
        val ratingsApi = CountingSeasonRatingsApi(
            mapOf(
                1 to Result.success(mapOf(1 to JellyPlayEpisodeScore(tmdbScore = 7.5, tmdbVotes = 120))),
                2 to Result.success(
                    mapOf(
                        3 to JellyPlayEpisodeScore(tmdbScore = 8.0, tmdbVotes = 90),
                        4 to JellyPlayEpisodeScore(tmdbScore = 6.5, tmdbVotes = 70),
                    ),
                ),
                // An empty payload drops its season (the serial loop's
                // `isEmpty → continue` leg).
                3 to Result.success(emptyMap()),
            ),
        )
        viewModel = ratingsFeatureWiredViewModel(ratingsApi)
        backgroundScope.launch { viewModel.uiState.collect { /* warm */ } }
        stubProvider(
            "sr1",
            snapshot(
                origin = DetailOrigin.REMOTE,
                detail = tmdbRatedSeries("sr1"),
                remoteDiscoveryAllowed = true,
                seasons = listOf(
                    season("season1", 1),
                    season("season2", 2),
                    season("season3", 3),
                    // Numberless seasons never fetch (the `?: continue` leg).
                    season("seasonUnnumbered", null),
                ),
            ),
        )

        viewModel.onEvent(DetailUiEvent.LoadItem("sr1"))
        advanceUntilIdle()

        val seasonRatings = viewModel.uiState.value.late.seasonRatings
        assertEquals(setOf("season1", "season2"), seasonRatings.keys)
        assertEquals(7.5, seasonRatings["season1"]?.get(1)?.tmdbScore)
        assertEquals(120, seasonRatings["season1"]?.get(1)?.tmdbVotes)
        assertEquals(8.0, seasonRatings["season2"]?.get(3)?.tmdbScore)
        assertEquals(6.5, seasonRatings["season2"]?.get(4)?.tmdbScore)
    }

    @Test
    fun seasonRatings_perSeasonFailure_dropsOnlyTheFailedSeason() = runTest(mainDispatcherRule.testDispatcher) {
        val ratingsApi = CountingSeasonRatingsApi(
            mapOf(
                1 to Result.success(mapOf(1 to JellyPlayEpisodeScore(tmdbScore = 7.0))),
                2 to Result.failure(RuntimeException("season 2 down")),
            ),
        )
        viewModel = ratingsFeatureWiredViewModel(ratingsApi)
        backgroundScope.launch { viewModel.uiState.collect { /* warm */ } }
        stubProvider(
            "sr2",
            snapshot(
                origin = DetailOrigin.REMOTE,
                detail = tmdbRatedSeries("sr2"),
                remoteDiscoveryAllowed = true,
                seasons = listOf(season("season1", 1), season("season2", 2)),
            ),
        )

        viewModel.onEvent(DetailUiEvent.LoadItem("sr2"))
        advanceUntilIdle()

        // The failed season drops alone — the survivors keep their scores
        // and no error surfaces.
        val seasonRatings = viewModel.uiState.value.late.seasonRatings
        assertEquals(setOf("season1"), seasonRatings.keys)
        assertEquals(7.0, seasonRatings["season1"]?.get(1)?.tmdbScore)
    }

    @Test
    fun seasonRatings_lazySeasonExpansion_rerunFetchesOnlyTheNewSeason() = runTest(mainDispatcherRule.testDispatcher) {
        val ratingsApi = CountingSeasonRatingsApi(
            mapOf(
                1 to Result.success(mapOf(1 to JellyPlayEpisodeScore(tmdbScore = 7.5))),
                2 to Result.success(mapOf(2 to JellyPlayEpisodeScore(tmdbScore = 8.0))),
            ),
        )
        viewModel = ratingsFeatureWiredViewModel(ratingsApi)
        backgroundScope.launch { viewModel.uiState.collect { /* warm */ } }
        val flow = stubProvider(
            "sr3",
            snapshot(
                origin = DetailOrigin.REMOTE,
                detail = tmdbRatedSeries("sr3"),
                remoteDiscoveryAllowed = true,
                contentGeneration = 0L,
                seasons = listOf(season("season1", 1)),
            ),
        )

        viewModel.onEvent(DetailUiEvent.LoadItem("sr3"))
        advanceUntilIdle()
        assertEquals(setOf("season1"), viewModel.uiState.value.late.seasonRatings.keys)

        // The lazily-expanded season re-emits a NEW contentGeneration, the
        // fan-out re-runs, and the merge must fetch (and change) only the
        // new arrival — season 1's entry survives from the previous
        // generation untouched.
        flow.value = (flow.value as DetailLoadState.Loaded).let { loaded ->
            loaded.copy(
                snapshot = loaded.snapshot.copy(
                    seasons = loaded.snapshot.seasons + season("season2", 2),
                    contentGeneration = 1L,
                ),
            )
        }
        advanceUntilIdle()

        assertEquals(1, ratingsApi.callsBySeasonNumber[1])
        assertEquals(1, ratingsApi.callsBySeasonNumber[2])
        val seasonRatings = viewModel.uiState.value.late.seasonRatings
        assertEquals(setOf("season1", "season2"), seasonRatings.keys)
        assertEquals(7.5, seasonRatings["season1"]?.get(1)?.tmdbScore)
        assertEquals(8.0, seasonRatings["season2"]?.get(2)?.tmdbScore)
    }

    @Test
    fun seasonRatings_gateOffOrWhollyFailingFetch_leavesTheFieldEmpty() = runTest(mainDispatcherRule.testDispatcher) {
        // (a) The Ratings feature toggled off: the enrichment never reaches
        // the fetch (the franchise preferenceOff convention).
        val gatedApi = CountingSeasonRatingsApi(
            mapOf(1 to Result.success(mapOf(1 to JellyPlayEpisodeScore(tmdbScore = 7.0)))),
        )
        val featureGate = mockk<com.raulshma.jellyplay.core.data.session.JellyPlayFeatureGate>(relaxed = true)
        coEvery { featureGate.isAvailableNow(any()) } returns false
        viewModel = buildViewModel(
            pluginArms = DetailPluginArms(
                statusStore = mockk(relaxed = true),
                featureGate = featureGate,
                ratingsApi = gatedApi,
            ),
        )
        backgroundScope.launch { viewModel.uiState.collect { /* warm */ } }
        stubProvider(
            "sr4",
            snapshot(
                origin = DetailOrigin.REMOTE,
                detail = tmdbRatedSeries("sr4"),
                remoteDiscoveryAllowed = true,
                seasons = listOf(season("season1", 1)),
            ),
        )

        viewModel.onEvent(DetailUiEvent.LoadItem("sr4"))
        advanceUntilIdle()

        assertTrue(gatedApi.callsBySeasonNumber.isEmpty())
        assertTrue(viewModel.uiState.value.late.seasonRatings.isEmpty())

        // (b) Default prefs again so the wholly-failing fetch exercises the
        // fetch, not the gate: every season drops, the fold comes up empty,
        // and the field stays empty — silent absence, never an error.
        val failingApi = CountingSeasonRatingsApi(
            mapOf(1 to Result.failure(RuntimeException("plugin down"))),
        )
        viewModel = ratingsFeatureWiredViewModel(failingApi)
        backgroundScope.launch { viewModel.uiState.collect { /* warm */ } }
        stubProvider(
            "sr5",
            snapshot(
                origin = DetailOrigin.REMOTE,
                detail = tmdbRatedSeries("sr5"),
                remoteDiscoveryAllowed = true,
                seasons = listOf(season("season1", 1)),
            ),
        )
        viewModel.onEvent(DetailUiEvent.LoadItem("sr5"))
        advanceUntilIdle()

        assertEquals(1, failingApi.callsBySeasonNumber[1])
        assertTrue(viewModel.uiState.value.late.seasonRatings.isEmpty())
    }

    // ── externalRatings' OMDb awards leg — the gate matrix ──────────────

    /**
     * The ratings role's awards-counting fake: one canned OMDb payload plus
     * the call log the suppression assertions read.
     */
    private class AwardsRatingsApi(
        private val awards: JellyPlayPluginOmdbAwards?,
    ) : JellyPlayRatingsRoutes {
        var omdbCalls: Int = 0
            private set

        override suspend fun getMdbListRatings(imdbId: String): Result<List<JellyPlayPluginRating>?> =
            Result.success(null)

        override suspend fun getTmdbSeasonRatings(
            tmdbId: String,
            seasonNumber: Int,
        ): Result<Map<Int, JellyPlayEpisodeScore>?> = Result.success(null)

        override suspend fun getOmdbAwards(imdbId: String): Result<JellyPlayPluginOmdbAwards?> {
            omdbCalls++
            return Result.success(awards)
        }
    }

    /** The tmdb-rated movie with the IMDb id the OMDb probe keys on. */
    private fun imdbRatedMovie(itemId: String) = MediaDetail(
        item = MediaItem(id = itemId, name = "Movie", mediaType = MediaType.MOVIE),
        providerIds = mapOf("tmdb" to "123", "imdb" to "tt0111161"),
    )

    /**
     * The OMDb wiring: the feature gate answers true for `omdb-awards` only,
     * the appearance store carries the given toggle, and the TMDB fallback
     * resolves the strip so the awards leg has something to enrich.
     */
    private fun omdbAwardsWiredViewModel(
        ratingsApi: JellyPlayRatingsRoutes,
        awardsBadgesEnabled: Boolean = true,
        tmdbApiClient: com.raulshma.jellyplay.core.network.api.TmdbApiClient? = null,
    ): DetailViewModel {
        val pluginStatusStore =
            mockk<com.raulshma.jellyplay.core.data.session.JellyPlayPluginStatusStore>(relaxed = true)
        val featureGate = mockk<com.raulshma.jellyplay.core.data.session.JellyPlayFeatureGate>(relaxed = true)
        // The catch-all must be registered FIRST: a later matching stub wins,
        // and only `omdb-awards` may answer true (the ratingsFeature convention).
        coEvery { featureGate.isAvailableNow(any()) } returns false
        coEvery { featureGate.isAvailableNow(JellyPlayPluginFeatures.OmdbAwards) } returns true
        val appearanceStore = mockk<com.raulshma.jellyplay.core.datastore.appearance.AppearanceStore>(relaxed = true)
        every { appearanceStore.appearance } returns MutableStateFlow(
            com.raulshma.jellyplay.core.datastore.appearance.AppearanceSlice(
                detailsAwardsBadgesEnabled = awardsBadgesEnabled,
            ),
        )
        return buildViewModel(
            tmdbApiClient = tmdbApiClient,
            pluginArms = DetailPluginArms(
                statusStore = pluginStatusStore,
                featureGate = featureGate,
                ratingsApi = ratingsApi,
            ),
            appearanceStore = appearanceStore,
        )
    }

    private fun stubTmdbFallback(tmdbApiClient: com.raulshma.jellyplay.core.network.api.TmdbApiClient, itemId: String) {
        coEvery { tmdbApiClient.getDetails(123, MediaType.MOVIE) } returns Result.success(
            com.raulshma.jellyplay.core.model.seerr.TmdbDetails(voteAverage = 7.0),
        )
    }

    @Test
    fun externalRatings_omdbAwardsLive_enrichesTheStripWithTheAwardsLine() = runTest(mainDispatcherRule.testDispatcher) {
        val tmdbApiClient = mockk<com.raulshma.jellyplay.core.network.api.TmdbApiClient>(relaxed = true)
        stubTmdbFallback(tmdbApiClient, "oa1")
        val ratingsApi = AwardsRatingsApi(
            JellyPlayPluginOmdbAwards(awards = "Won 4 Oscars. 101 wins.", boxOffice = "$683,571,865", imdbRating = "9.3"),
        )
        viewModel = omdbAwardsWiredViewModel(ratingsApi, tmdbApiClient = tmdbApiClient)
        backgroundScope.launch { viewModel.uiState.collect { /* warm */ } }
        stubProvider("oa1", snapshot(DetailOrigin.REMOTE, imdbRatedMovie("oa1"), remoteDiscoveryAllowed = true))

        viewModel.onEvent(DetailUiEvent.LoadItem("oa1"))
        advanceUntilIdle()

        val ratings = viewModel.uiState.value.late.externalRatings
        // The strip resolved (TMDB fallback) AND the awards leg enriched it.
        assertEquals(7.0f, ratings.tmdb)
        assertEquals("Won 4 Oscars. 101 wins.", ratings.awards)
        assertEquals(1, ratingsApi.omdbCalls)
    }

    @Test
    fun externalRatings_omdbAwardsPluginUnavailable_neverFetchesNorRenders() = runTest(mainDispatcherRule.testDispatcher) {
        val tmdbApiClient = mockk<com.raulshma.jellyplay.core.network.api.TmdbApiClient>(relaxed = true)
        stubTmdbFallback(tmdbApiClient, "oa2")
        val ratingsApi = AwardsRatingsApi(JellyPlayPluginOmdbAwards(awards = "Won 4 Oscars."))
        // The DEFAULT wiring: no plugin status store → the pluginFeature gate
        // answers false without consulting the fetch role.
        viewModel = buildViewModel(
            tmdbApiClient = tmdbApiClient,
            pluginArms = DetailPluginArms(ratingsApi = ratingsApi),
        )
        backgroundScope.launch { viewModel.uiState.collect { /* warm */ } }
        stubProvider("oa2", snapshot(DetailOrigin.REMOTE, imdbRatedMovie("oa2"), remoteDiscoveryAllowed = true))

        viewModel.onEvent(DetailUiEvent.LoadItem("oa2"))
        advanceUntilIdle()

        // The strip renders; the awards badge never does and the fetch never ran.
        assertEquals(7.0f, viewModel.uiState.value.late.externalRatings.tmdb)
        assertNull(viewModel.uiState.value.late.externalRatings.awards)
        assertEquals(0, ratingsApi.omdbCalls)
    }

    @Test
    fun externalRatings_awardsPrefOff_suppressesTheBadgeAndTheFetch() = runTest(mainDispatcherRule.testDispatcher) {
        val tmdbApiClient = mockk<com.raulshma.jellyplay.core.network.api.TmdbApiClient>(relaxed = true)
        stubTmdbFallback(tmdbApiClient, "oa3")
        val ratingsApi = AwardsRatingsApi(JellyPlayPluginOmdbAwards(awards = "Won 4 Oscars."))
        viewModel = omdbAwardsWiredViewModel(
            ratingsApi = ratingsApi,
            awardsBadgesEnabled = false,
            tmdbApiClient = tmdbApiClient,
        )
        backgroundScope.launch { viewModel.uiState.collect { /* warm */ } }
        stubProvider("oa3", snapshot(DetailOrigin.REMOTE, imdbRatedMovie("oa3"), remoteDiscoveryAllowed = true))

        viewModel.onEvent(DetailUiEvent.LoadItem("oa3"))
        advanceUntilIdle()

        assertEquals(7.0f, viewModel.uiState.value.late.externalRatings.tmdb)
        assertNull(viewModel.uiState.value.late.externalRatings.awards)
        assertEquals(0, ratingsApi.omdbCalls)
    }

    // ── Direct-queue arr progress ────────────────────────────────────────────

    @Test
    fun directQueueRow_lightsFractionAndTimeLeft_andClearsWhenTheRowLeaves() =
        runTest(mainDispatcherRule.testDispatcher) {
            val queue = MutableStateFlow(
                listOf(
                    ArrQueueItem(
                        queueId = 1,
                        tmdbId = 693134,
                        title = "Dune: Part Two",
                        status = ArrDownloadStatus.DOWNLOADING,
                        progress = 0.42f,
                        timeLeft = "00:01:00",
                    ),
                ),
            )
            every { arrRepository.queue() } returns queue
            var refreshes = 0
            coEvery { arrRepository.refreshQueue() } answers {
                refreshes++
                Result.success(Unit)
            }
            val emptyStore = object : ArrProgressStore {
                override val progress = MutableStateFlow(
                    emptyMap<String, com.raulshma.jellyplay.core.model.ArrItemProgress>(),
                )
                override val arrivals = MutableStateFlow<com.raulshma.jellyplay.core.model.ArrArrival?>(null)
                override suspend fun refresh(keys: Collection<String>) = Unit
            }
            val vm = buildViewModel(arrProgressStore = emptyStore)
            backgroundScope.launch { vm.uiState.collect { /* warm */ } }
            stubProvider(
                "m1",
                snapshot(
                    origin = DetailOrigin.REMOTE,
                    detail = MediaDetail(
                        item = MediaItem(id = "m1", name = "Dune: Part Two", mediaType = MediaType.MOVIE),
                        providerIds = mapOf("tmdb" to "693134"),
                    ),
                    remoteDiscoveryAllowed = true,
                ),
            )

            vm.onEvent(DetailUiEvent.LoadItem("m1"))
            // runCurrent, not advanceUntilIdle: the VM's direct-queue repoll
            // is a recurring 15s delay loop while the row is active.
            runCurrent()
            runCurrent()

            assertEquals(0.42f, vm.uiState.value.arrProgressFraction)
            assertEquals("00:01:00", vm.uiState.value.arrProgressTimeLeft)
            advanceTimeBy(15_001)
            val beforePause = refreshes

            vm.onEvent(DetailUiEvent.Paused)
            advanceTimeBy(45_000)
            val whilePaused = refreshes

            vm.onEvent(DetailUiEvent.Resumed)
            vm.onEvent(DetailUiEvent.Resumed)
            advanceTimeBy(15_001)
            val afterResume = refreshes

            queue.value = emptyList()
            runCurrent()
            runCurrent()

            advanceTimeBy(30_000)
            assertEquals(2, beforePause)
            assertEquals(beforePause, whilePaused)
            assertEquals(4, afterResume)
            assertEquals(afterResume, refreshes)
            assertNull(vm.uiState.value.arrProgressFraction)
            assertNull(vm.uiState.value.arrProgressTimeLeft)
        }

}
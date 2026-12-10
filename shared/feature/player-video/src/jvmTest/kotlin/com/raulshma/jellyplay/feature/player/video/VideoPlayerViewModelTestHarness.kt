package com.raulshma.jellyplay.feature.player.video

import com.raulshma.jellyplay.core.data.util.DefaultArtworkUrls
import com.raulshma.jellyplay.core.data.playback.PlaybackIdentity
import com.raulshma.jellyplay.core.data.playback.PlayerLifecycleManager
import com.raulshma.jellyplay.core.data.playback.SleepCountdown
import com.raulshma.jellyplay.core.data.playback.SleepCountdownClock
import com.raulshma.jellyplay.core.data.syncplay.SyncPlayManager
import com.raulshma.jellyplay.core.datastore.appearance.AppearanceStore
import com.raulshma.jellyplay.core.datastore.audio.AudioStore
import com.raulshma.jellyplay.core.datastore.audioeffects.AudioEffectsStore
import com.raulshma.jellyplay.core.datastore.downloads.DownloadsStore
import com.raulshma.jellyplay.core.datastore.engine.PlayerEngineStore
import com.raulshma.jellyplay.core.datastore.network.NetworkOfflineStore
import com.raulshma.jellyplay.core.datastore.playback.PlaybackSlice
import com.raulshma.jellyplay.core.datastore.playback.PlaybackStore
import com.raulshma.jellyplay.core.datastore.security.SecurityStore
import com.raulshma.jellyplay.core.datastore.subtitle.SubtitleLanguageStore
import com.raulshma.jellyplay.core.datastore.syncplaycast.SyncPlayCastStore
import com.raulshma.jellyplay.core.datastore.videoplayer.VideoPlayerAggregate
import com.raulshma.jellyplay.core.datastore.videoplayer.VideoPlayerAggregateStore
import com.raulshma.jellyplay.core.datastore.videoplayer.VideoPlayerStore
import com.raulshma.jellyplay.core.datastore.volume.VolumeProfileSlice
import com.raulshma.jellyplay.core.datastore.volume.VolumeProfileStore
import com.raulshma.jellyplay.core.model.MediaDetail
import com.raulshma.jellyplay.feature.player.video.trickplay.TrickplayController
import com.raulshma.jellyplay.core.model.MediaItem
import com.raulshma.jellyplay.core.model.MediaType
import com.raulshma.jellyplay.core.model.PlayerType
import com.raulshma.jellyplay.feature.player.video.engine.MediaEngine
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before

/**
 * The shared construction harness for the reinstated ViewModel suites
 * (VideoPlayerViewModelTest / VideoPlayerResetEquivalenceTest — the
 * pre-KMP `feature/player/video` tree's suites, ported to the KMP VM's
 * seam-shaped constructor): relaxed mocks at every repository/store seam
 * with REAL StateFlows wherever the collaborator graph collects one, the
 * EXTERNAL preferred-player short-circuit as the engine-free load path,
 * and a [FakePlatform] whose factory members return the jvmMain no-ops.
 */
@OptIn(ExperimentalCoroutinesApi::class)
open class VideoPlayerViewModelHarness {

    val testDispatcher = UnconfinedTestDispatcher()

    lateinit var detailFeed: com.raulshma.jellyplay.core.data.repository.DetailFeed
    lateinit var playbackRepository: com.raulshma.jellyplay.core.data.repository.PlaybackRepository
    lateinit var aggregateStore: VideoPlayerAggregateStore
    lateinit var aggregateFlow: MutableStateFlow<VideoPlayerAggregate>
    lateinit var jellyfinRemotePlayCastStrategy: JellyfinRemotePlayCastStrategy
    lateinit var userDataMutator: com.raulshma.jellyplay.core.data.repository.UserDataMutator
    lateinit var episodeCatalogue: com.raulshma.jellyplay.core.data.catalogue.EpisodeCatalogue
    lateinit var playbackSourceResolver: com.raulshma.jellyplay.core.data.playback.PlaybackSourceResolver
    lateinit var syncPlayManager: SyncPlayManager
    lateinit var viewModel: VideoPlayerViewModel

    /**
     * The stub resolver (issue #186): retained so suites can read
     * [VideoPerformanceResolver.detection] beside the VM's passthrough, and
     * re-publish through [resolvedProfileFlow].
     */
    lateinit var performanceResolver: com.raulshma.jellyplay.core.data.playback.VideoPerformanceResolver

    /**
     * The stub resolver's published-resolution flow (issue #186): a suite
     * re-publishes into it to drive the §5.11 step-4 uiPrefs mirror — the
     * same [testVideoPerformanceResolver] instance the stores and session
     * sources carry, so every consumer sees the same resolution.
     */
    val resolvedProfileFlow = MutableStateFlow(
        com.raulshma.jellyplay.core.model.ResolvedPerformanceProfile(
            requested = com.raulshma.jellyplay.core.model.VideoPerformanceProfile.HIGH,
            tier = com.raulshma.jellyplay.core.model.DevicePerformanceTier.HIGH,
            tuning = com.raulshma.jellyplay.core.model.VideoPerformanceMatrix.forTier(
                com.raulshma.jellyplay.core.model.DevicePerformanceTier.HIGH,
            ),
            detection = null,
        ),
    )

    /**
     * The castManager seam mock, hoisted out of the construction call so the
     * background-cast handoff suite can stub the latch BEFORE the VM
     * constructor runs — the defensive-clear pin reads construction-time
     * behavior, and a subclass @Before runs only after [setUpHarness] has
     * already built the VM. Stub it from [preConstructStubs]. Internal (not
     * protected) so the handoff suite's verify blocks can read it without
     * extending the harness.
     */
    internal val castManager: CastManager = mockk(relaxed = true)

    /**
     * Subclass hook for stubs that must be in place BEFORE the VM is
     * constructed. Runs at the top of [setUpHarness], ahead of the
     * [VideoPlayerViewModel] construction. Default: nothing.
     */
    protected open fun preConstructStubs() {}

    @Before
    fun setUpHarness() {
        Dispatchers.setMain(testDispatcher)
        preConstructStubs()

        detailFeed = mockk(relaxed = true)
        playbackRepository = mockk(relaxed = true)
        val itemPlaybackPreferenceRepository =
            mockk<com.raulshma.jellyplay.core.data.repository.ItemPlaybackPreferenceRepository>(relaxed = true)
        // Resolve to "no stored preference": a relaxed mock would return a
        // mocked ItemPlaybackPreference whose enum props clobber the dialogue
        // boost under test.
        coEvery { itemPlaybackPreferenceRepository.get(any(), any()) } returns null
        userDataMutator = mockk(relaxed = true)
        episodeCatalogue = mockk(relaxed = true)
        coEvery { episodeCatalogue.loadSeasonEpisodes(any(), any(), any()) } returns Result.success(emptyList())
        coEvery { episodeCatalogue.loadSeriesEpisodes(any(), any()) } returns
            Result.success(com.raulshma.jellyplay.core.data.catalogue.EpisodeCatalogueSnapshot.empty("series-1"))
        playbackSourceResolver = mockk(relaxed = true)
        // A relaxed mock would hand back a fake DownloadItem and route every
        // load into the offline path (whose vanished-file gate then fail-
        // loads the session before the duration seed). Resolve to "no local
        // download" so loads take the online path.
        coEvery { playbackSourceResolver.resolveUsableDownload(any()) } returns null
        // The load-sidecar refresh uses the TWO-ARG overload; left to the
        // relaxed mock it returns a mocked MediaDetail whose flows explode
        // inside a fire-and-forget launch — an uncaught exception that
        // poisons whichever sibling test class runs next (the
        // SyncPlayTestSupport precedent). Resolve to failure: the sidecar's
        // null guard skips the work entirely.
        coEvery { detailFeed.getMediaDetail(any(), any()) } returns
            Result.failure(RuntimeException("no sidecar refresh in the harness"))

        // Every store: relaxed mock over REAL slice flows — the collaborator
        // graph collects these at arm time, so a mocked flow would poison the
        // Main dispatcher with cast exceptions.
        val engineStore = mockk<PlayerEngineStore>(relaxed = true)
        val subtitleStore = mockk<SubtitleLanguageStore>(relaxed = true)
        val securityStore = mockk<SecurityStore>(relaxed = true)
        val syncPlayCastStore = mockk<SyncPlayCastStore>(relaxed = true)
        val playbackStore = mockk<PlaybackStore>(relaxed = true)
        val audioStore = mockk<AudioStore>(relaxed = true)
        val audioEffectsStore = mockk<AudioEffectsStore>(relaxed = true)
        val videoPlayerStore = mockk<VideoPlayerStore>(relaxed = true)
        val downloadsStore = mockk<DownloadsStore>(relaxed = true)
        val appearanceStore = mockk<AppearanceStore>(relaxed = true)
        val networkOfflineStore = mockk<NetworkOfflineStore>(relaxed = true)
        val volumeProfileStore = mockk<VolumeProfileStore>(relaxed = true)

        aggregateFlow = MutableStateFlow(VideoPlayerAggregate())
        aggregateStore = mockk(relaxed = true)
        every { aggregateStore.aggregate } returns aggregateFlow
        // aggregateRaw must track the SAME flow: the session's load spine
        // reads `aggregateRaw.first()` to resolve the preferred player — a
        // stale flowOf() snapshot would defeat the EXTERNAL short-circuit.
        every { aggregateStore.aggregateRaw } returns aggregateFlow
        every { engineStore.playerEngine } returns MutableStateFlow(com.raulshma.jellyplay.core.datastore.engine.PlayerEngineSlice())
        every { subtitleStore.subtitle } returns MutableStateFlow(com.raulshma.jellyplay.core.datastore.subtitle.SubtitleSlice())
        every { securityStore.security } returns MutableStateFlow(com.raulshma.jellyplay.core.datastore.security.SecuritySlice())
        every { syncPlayCastStore.syncPlayCast } returns MutableStateFlow(com.raulshma.jellyplay.core.datastore.syncplaycast.SyncPlayCastSlice())
        every { playbackStore.playback } returns MutableStateFlow(PlaybackSlice())
        every { audioStore.audio } returns MutableStateFlow(com.raulshma.jellyplay.core.datastore.audio.AudioSlice())
        every { audioEffectsStore.audioEffects } returns MutableStateFlow(com.raulshma.jellyplay.core.datastore.audioeffects.AudioEffectsSlice())
        every { videoPlayerStore.videoPlayer } returns MutableStateFlow(com.raulshma.jellyplay.core.datastore.videoplayer.VideoPlayerSlice())
        every { downloadsStore.downloads } returns MutableStateFlow(com.raulshma.jellyplay.core.datastore.downloads.DownloadsSlice())
        every { appearanceStore.appearance } returns MutableStateFlow(com.raulshma.jellyplay.core.datastore.appearance.AppearanceSlice())
        every { networkOfflineStore.networkOffline } returns MutableStateFlow(com.raulshma.jellyplay.core.datastore.network.NetworkOfflineSlice())
        every { volumeProfileStore.volumeProfile } returns MutableStateFlow(VolumeProfileSlice())

        // Relaxed mock's StateFlow<Boolean>.value returns an Object that
        // won't cast to Boolean — stub the "Play On" routing check away.
        jellyfinRemotePlayCastStrategy = mockk(relaxed = true)
        every { jellyfinRemotePlayCastStrategy.isConnected } returns MutableStateFlow<Boolean>(false)
        syncPlayManager = mockk(relaxed = true)
        every { syncPlayManager.isInSyncPlaySession } returns false
        every { syncPlayManager.currentGroup } returns null
        syncPlayManager.stubEmptyEvents()

        val networkMonitor = mockk<com.raulshma.jellyplay.core.data.network.NetworkMonitor>(relaxed = true)
        every { networkMonitor.isMetered } returns MutableStateFlow(false)
        val activePlayerController = mockk<ActivePlayerController>(relaxed = true)
        every { activePlayerController.engine } returns null
        every { activePlayerController.screenshotRequests } returns MutableSharedFlow()
        val videoMiniPlayerState = mockk<com.raulshma.jellyplay.core.data.playback.VideoMiniPlayerState>(relaxed = true)
        every { videoMiniPlayerState.tryReclaimMediaEngine(any()) } returns null
        val pipController = mockk<com.raulshma.jellyplay.core.data.playback.PipController>(relaxed = true)
        every { pipController.isInPipMode } returns MutableStateFlow(false)
        every { pipController.pipDismissed } returns MutableStateFlow(false)

        val offlineModeManager = mockk<com.raulshma.jellyplay.core.data.offline.OfflineModeManager>(relaxed = true)
        every { offlineModeManager.isOffline } returns false
        every { offlineModeManager.networkStatus } returns
            MutableStateFlow(com.raulshma.jellyplay.core.model.NetworkStatus.Online)

        val imageUrlProviderMock = mockk<com.raulshma.jellyplay.core.data.util.ImageUrlProvider>(relaxed = true)

        // Issue #186: the HIGH default is the no-caps no-op — the resolve
        // requests and engine configs these suites pin keep their pre-profile
        // values; the LOW/MEDIUM folds are pinned in the §5.14 suites. The
        // suite-retained [resolvedProfileFlow] backs `resolved` so a test can
        // re-publish and watch the §5.11 collector mirror it.
        val performanceResolver = testVideoPerformanceResolver(resolvedFlow = resolvedProfileFlow)
        this.performanceResolver = performanceResolver
        val playbackCapResolver = com.raulshma.jellyplay.core.data.playback.PlaybackCapResolver(
            adaptiveBitrateManager = mockk(relaxed = true),
            performanceResolver = performanceResolver,
            playbackStore = playbackStore,
        )

        viewModel = VideoPlayerViewModel(
            platform = FakePlatform(),
            stores = PlayerStores(
                aggregateStore = aggregateStore,
                engine = engineStore,
                subtitleLanguage = subtitleStore,
                playback = playbackStore,
                audio = audioStore,
                audioEffects = audioEffectsStore,
                videoPlayer = videoPlayerStore,
                security = securityStore,
                syncPlayCast = syncPlayCastStore,
                downloads = downloadsStore,
                appearance = appearanceStore,
                networkOffline = networkOfflineStore,
                volumeProfile = volumeProfileStore,
                performanceResolver = performanceResolver,
                playbackCapResolver = playbackCapResolver,
            ),
            subtitleSources = PlayerSubtitleSources(
                subtitleProviderRepository = mockk(relaxed = true),
                streamingSubtitleStore = noOpStreamingSubtitleStore(),
                subtitlePreviewRepository = mockk(relaxed = true),
                fontProvider = NoOpFontProvider,
            ),
            offlineSources = PlayerOfflineSources(
                downloadRepository = mockk(relaxed = true),
                downloadWriter = mockk(relaxed = true),
                offlineRepository = mockk(relaxed = true),
                offlineModeManager = offlineModeManager,
            ),
            sessionStack = PlayerSessionStackSources(
                playbackIdentity = mockk<PlaybackIdentity>(relaxed = true).apply {
                    every { serverUrl() } returns "https://jellyfin.test"
                    every { accessToken() } returns "token"
                },
                playerLifecycleManager = PlayerLifecycleManager(playbackStore),
                playerEngineFactory = object : com.raulshma.jellyplay.feature.player.video.engine.PlayerEngineFactory {
                    override suspend fun create(playerType: PlayerType): MediaEngine =
                        com.raulshma.jellyplay.feature.player.video.JvmNoOpEngine()
                },
                mediaSessionFactory = NoOpMediaSessionFactory,
            ),
            itemContent = PlayerItemContentSources(
                libraryApiClient = mockk(relaxed = true),
                episodeCatalogue = episodeCatalogue,
                lyricsRepository = mockk(relaxed = true),
            ),
            sessionSources = PlayerSessionSources(
                detailFeed = detailFeed,
                playbackRepository = playbackRepository,
                offlinePlaybackFacade = mockk(relaxed = true),
                playbackSourceResolver = playbackSourceResolver,
                itemPlaybackPreferenceRepository = itemPlaybackPreferenceRepository,
                jellyfinRemotePlayCastStrategy = jellyfinRemotePlayCastStrategy,
                adaptiveBitrateManager = mockk(relaxed = true),
                performanceResolver = performanceResolver,
                playbackCapResolver = playbackCapResolver,
                networkMonitor = networkMonitor,
                userDataMutator = userDataMutator,
                nowPlayingReporter = mockk(relaxed = true),
                sleepCountdown = SleepCountdown(SleepCountdownClock.perTick(1_000L)),
                videoMiniPlayerState = videoMiniPlayerState,
                syncPlayManager = syncPlayManager,
            ),
            imageUrlProvider = imageUrlProviderMock,
            // The real resolver over the same relaxed provider mock — its
            // getImageUrl answers "" (mockk's relaxed String default), the
            // exact URL shape the pre-tag seams produced.
            artworkUrls = DefaultArtworkUrls(imageUrlProviderMock),
            castManager = castManager,
            activePlayerController = activePlayerController,
            pipController = pipController,
            fontProvider = NoOpFontProvider,
            userMessageBus = NoOpPlayerVideoMessageBus,
            savedStateHandle = androidx.lifecycle.SavedStateHandle(),
        )
    }

    @After
    fun tearDownHarness() {
        // Full teardown before resetMain: cancels the session's load task and
        // stops the sleep-timer/countdown ticker (its own Main scope would
        // otherwise resume after resetMain and poison a sibling test class
        // with an uncaught exception).
        runCatching { viewModel.release() }
        Dispatchers.resetMain()
    }

    /** EXTERNAL short-circuits engine creation — the engine-free load path. */
    fun setExternalPlayer() {
        aggregateFlow.value = VideoPlayerAggregate(
            playback = PlaybackSlice(preferredPlayer = PlayerType.EXTERNAL),
        )
    }

    fun itemDetail(itemId: String, name: String = "Item", runTimeTicks: Long = 0L): MediaDetail =
        MediaDetail(item = MediaItem(id = itemId, name = name, mediaType = MediaType.MOVIE, runTimeTicks = runTimeTicks))

    /**
     * The harness's [VideoPlayerPlatform]: every factory member returns the
     * jvmMain no-ops the desktop target ships; the content-URI gateway reads
     * nothing (no subtitle-upload IO in these suites).
     */
    private class FakePlatform : VideoPlayerPlatform {
        override fun isLowRamDevice(): Boolean = false
        override fun queryFileSizeBytes(uri: String): Long = 0L
        override fun readBytes(uri: String): ByteArray = ByteArray(0)
        override val offlineMediaProbe: OfflineMediaProbe = object : OfflineMediaProbe {
            override fun extractDurationMs(path: String): Long? = null
            override fun mapContainerToMime(container: String?): String? = null
        }
        override fun createTrickplayController(playbackRepository: com.raulshma.jellyplay.core.data.repository.PlaybackRepository): TrickplayController =
            NoOpTrickplayController
        override fun createCastController(
            playbackRepository: com.raulshma.jellyplay.core.data.repository.PlaybackRepository,
            imageUrlProvider: com.raulshma.jellyplay.core.data.util.ImageUrlProvider,
            adaptiveBitrateManager: com.raulshma.jellyplay.core.data.playback.AdaptiveBitrateManager,
            syncPlayCastStore: com.raulshma.jellyplay.core.datastore.syncplaycast.SyncPlayCastStore,
            getEngine: () -> MediaEngine?,
            getCurrentPlaybackMode: () -> com.raulshma.jellyplay.core.model.PlaybackMode,
            getSessionState: () -> PlayerSessionState,
        ): PlayerCastController = NoOpPlayerCastController()
        override fun createBecomingNoisy(getEngine: () -> MediaEngine?, isResumeOnPlugEnabled: () -> Boolean): VideoPlayerAudio = NoOpVideoPlayerAudio
    }
}

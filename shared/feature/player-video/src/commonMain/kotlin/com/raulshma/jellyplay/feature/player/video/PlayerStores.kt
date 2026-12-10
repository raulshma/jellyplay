package com.raulshma.jellyplay.feature.player.video

import com.raulshma.jellyplay.core.data.catalogue.EpisodeCatalogue
import com.raulshma.jellyplay.core.data.network.NetworkMonitor
import com.raulshma.jellyplay.core.data.offline.OfflineModeManager
import com.raulshma.jellyplay.core.data.playback.AdaptiveBitrateManager
import com.raulshma.jellyplay.core.data.playback.NowPlayingReporter
import com.raulshma.jellyplay.core.data.playback.PlaybackCapResolver
import com.raulshma.jellyplay.core.data.playback.PlaybackIdentity
import com.raulshma.jellyplay.core.data.playback.PlaybackSourceResolver
import com.raulshma.jellyplay.core.data.playback.PlayerLifecycleManager
import com.raulshma.jellyplay.core.data.playback.SleepCountdown
import com.raulshma.jellyplay.core.data.playback.VideoMiniPlayerState
import com.raulshma.jellyplay.core.data.playback.VideoPerformanceResolver
import com.raulshma.jellyplay.core.data.syncplay.SyncPlayManager
import com.raulshma.jellyplay.core.data.repository.DetailFeed
import com.raulshma.jellyplay.core.data.repository.DownloadRepository
import com.raulshma.jellyplay.core.data.repository.ItemPlaybackPreferenceRepository
import com.raulshma.jellyplay.core.data.repository.OfflineDownloadWriter
import com.raulshma.jellyplay.core.data.repository.LyricsRepository
import com.raulshma.jellyplay.core.data.repository.OfflinePlaybackFacade
import com.raulshma.jellyplay.core.data.repository.OfflineRepository
import com.raulshma.jellyplay.core.data.repository.PlaybackRepository
import com.raulshma.jellyplay.core.data.repository.StreamingSubtitleStore
import com.raulshma.jellyplay.core.data.repository.SubtitleProviderRepository
import com.raulshma.jellyplay.core.data.repository.UserDataMutator
import com.raulshma.jellyplay.core.data.util.ImageUrlProvider
import com.raulshma.jellyplay.core.datastore.appearance.AppearanceStore
import com.raulshma.jellyplay.core.datastore.audio.AudioStore
import com.raulshma.jellyplay.core.datastore.audioeffects.AudioEffectsStore
import com.raulshma.jellyplay.core.datastore.downloads.DownloadsStore
import com.raulshma.jellyplay.core.datastore.engine.PlayerEngineStore
import com.raulshma.jellyplay.core.datastore.network.NetworkOfflineStore
import com.raulshma.jellyplay.core.datastore.playback.PlaybackStore
import com.raulshma.jellyplay.core.datastore.security.SecurityStore
import com.raulshma.jellyplay.core.datastore.subtitle.SubtitleLanguageStore
import com.raulshma.jellyplay.core.datastore.syncplaycast.SyncPlayCastStore
import com.raulshma.jellyplay.core.datastore.videoplayer.VideoPlayerAggregateStore
import com.raulshma.jellyplay.core.datastore.videoplayer.VideoPlayerStore
import com.raulshma.jellyplay.core.datastore.volume.VolumeProfileStore
import com.raulshma.jellyplay.core.network.api.LibraryApiClient
import com.raulshma.jellyplay.core.ui.viewmodel.StateFlowHandle
import com.raulshma.jellyplay.feature.player.video.engine.EngineVideoStats
import com.raulshma.jellyplay.feature.player.video.engine.PlayerEngineFactory
import com.raulshma.jellyplay.feature.player.video.subtitle.FontProvider
import com.raulshma.jellyplay.feature.player.video.subtitle.SubtitlePreviewRepository
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Construction-time bundle of the player feature's datastore stores (plus the
 * two playback-performance resolvers that ride it — see
 * [performanceResolver]) — [VideoPlayerViewModel]'s constructor takes this one
 * bundle instead of a store parameter per store (the same construction seam as
 * home's HomeStores/HomeRefresherFactory precedent: a new store dependency
 * widens this bundle and the DI definitions, not the VM's interface).
 *
 * NOT a read-only narrowing: the VM keeps using the stores exactly as before,
 * including the command writes (subtitle style/delay, playback-mode/quality
 * persistence, equalizer settings, mute/autoplay/frame-rate mirrors) — and it
 * still hands individual members through to the internally-built deep modules
 * ([PlayerSessionManager]'s aggregate store, [PlaybackSession]'s playback
 * store, [TrackSelectionHelper]'s engine/subtitle stores, the
 * [SleepTimerController]/[VideoEffectsController]/cast-controller wiring).
 *
 * Public (unlike home's internal HomeStores) because [VideoPlayerViewModel]
 * itself is public — a private-val constructor parameter cannot expose an
 * internal type.
 */
class PlayerStores(
    val aggregateStore: VideoPlayerAggregateStore,
    val engine: PlayerEngineStore,
    val subtitleLanguage: SubtitleLanguageStore,
    val playback: PlaybackStore,
    val audio: AudioStore,
    val audioEffects: AudioEffectsStore,
    val videoPlayer: VideoPlayerStore,
    val security: SecurityStore,
    val syncPlayCast: SyncPlayCastStore,
    val downloads: DownloadsStore,
    val appearance: AppearanceStore,
    val networkOffline: NetworkOfflineStore,
    /** per-content-type volume memory (desktop video apply/capture). */
    val volumeProfile: VolumeProfileStore,
    /**
     * The playback-performance resolver pair (issue #186 §5.5/§5.7) — NOT
     * stores, but they ride THIS bundle because it is the one construction
     * bundle the ViewModel forwards WHOLESALE to [PlaybackSession]
     * ([PlayerSessionSources] is unpacked member-by-member at the same call
     * site): the session hands them to [PlayerSessionManager] (the §5.7
     * caps) and [SessionLoadPipeline] (the §5.8 seed). The same Koin singles
     * behind [PlayerSessionSources.performanceResolver] /
     * [PlayerSessionSources.playbackCapResolver].
     */
    val performanceResolver: VideoPerformanceResolver,
    /** See [performanceResolver] — the profile-ceiling fold over the stream caps. */
    val playbackCapResolver: PlaybackCapResolver,
)

/**
 * Construction-time bundles for the session stack (the [PlayerStores] pattern:
 * a flat bundle widens here and at the DI/call site, never the session's or
 * the ViewModel's constructor). Each groups the collaborators that existed
 * only to construct ONE internally-built module cluster — the session body
 * shows each member flowing to its single consumer under its original
 * receiving name. The ViewModel's constructor takes these bundles and
 * forwards them to [PlaybackSession].
 *
 * Public (like [PlayerStores]) because [VideoPlayerViewModel] itself is
 * public — even a private-val constructor parameter exposes its type through
 * the public constructor signature.
 *
 * These lived on the deleted `PlayerWiring` composition builder before the
 * builder dissolved into the session; they are the same
 * bundles at the same construction sites, re-homed beside [PlayerStores].
 */

/** The subtitle/track content sources (subtitle search, side-load store, cue preview, user fonts). */
data class PlayerSubtitleSources(
    val subtitleProviderRepository: SubtitleProviderRepository,
    val streamingSubtitleStore: StreamingSubtitleStore,
    val subtitlePreviewRepository: SubtitlePreviewRepository,
    val fontProvider: FontProvider,
)

/** The offline/download availability trio the session stack and subtitle gate read. */
data class PlayerOfflineSources(
    val downloadRepository: DownloadRepository,
    /** The artifact-write port (the session's offline-subtitle manifest read rides it). */
    val downloadWriter: OfflineDownloadWriter,
    val offlineRepository: OfflineRepository,
    val offlineModeManager: OfflineModeManager,
)

/** What the session stack is built from: identity, lifecycle, and the two engine/media-session factories. */
data class PlayerSessionStackSources(
    val playbackIdentity: PlaybackIdentity,
    val playerLifecycleManager: PlayerLifecycleManager,
    val playerEngineFactory: PlayerEngineFactory,
    val mediaSessionFactory: VideoMediaSessionFactory,
)

/** The item-attached content reads the player's modules consume: cinema intros, episodes, companion lyrics. */
data class PlayerItemContentSources(
    val libraryApiClient: LibraryApiClient,
    val episodeCatalogue: EpisodeCatalogue,
    val lyricsRepository: LyricsRepository,
)

/** The ViewModel state holders the session's lambdas write through. */
internal data class PlayerStateHandles(
    val uiState: StateFlowHandle<VideoPlayerUiState>,
    val positionMs: MutableStateFlow<Long>,
    val durationMs: MutableStateFlow<Long>,
    val videoStats: MutableStateFlow<EngineVideoStats>,
    val resumeReminder: MutableSharedFlow<Long>,
    val closePlayer: Channel<Unit>,
    val passOutEvents: Channel<String>,
)

/**
 * The session's direct engine-room collaborators that no module-cluster bundle
 * claims (the detail-read seam, the playback telemetry + offline mirrors, the
 * preference repository, the "Play On" strategy, the network/bitrate monitors,
 * the user-data mutator, the now-playing seam, the sleep countdown and the
 * mini-player state): the [PlayerStores] pattern's pass-through bundle — every
 * member's ONLY consumer is [PlaybackSession] itself, so a new collaborator
 * widens this bundle and the DI definitions, not the ViewModel's constructor.
 */
data class PlayerSessionSources(
    /** The detail-read family seam (the session's media-detail fetches). */
    val detailFeed: DetailFeed,
    /** Server playback telemetry (the session-owned Stop/Start reports). */
    val playbackRepository: PlaybackRepository,
    /** Offline-mirror writes for the seek-coalesced + throttled position persists. */
    val offlinePlaybackFacade: OfflinePlaybackFacade,
    /** The completed-download predicate's single owner (the load spine + the manager gate). */
    val playbackSourceResolver: PlaybackSourceResolver,
    /** The per-item/series playback preference repository (the resolver + writer's store). */
    val itemPlaybackPreferenceRepository: ItemPlaybackPreferenceRepository,
    /** The "Play On" routing strategy — the load's remote-play early-return reads it. */
    val jellyfinRemotePlayCastStrategy: JellyfinRemotePlayCastStrategy,
    /** The bitrate cap the manager resolves the stream quality against. */
    val adaptiveBitrateManager: AdaptiveBitrateManager,
    /**
     * The AUTO-detection/effective-tier resolver (issue #186 §5.5): the
     * session manager's bounded §5.7 resolve calls and the load pipeline's
     * §5.8 prefs seed read it.
     */
    val performanceResolver: VideoPerformanceResolver,
    /**
     * The single profile-ceiling layer over the stream caps (§5.7) — the
     * manager's persisted-quality / user-quality cap entry points.
     */
    val playbackCapResolver: PlaybackCapResolver,
    /** The metered-network feed the session mirrors into the uiState. */
    val networkMonitor: NetworkMonitor,
    /** The watched-flip mutator the reporter's watched-threshold arm drives. */
    val userDataMutator: UserDataMutator,
    /** The app-wide now-playing seam (feature 4.2). */
    val nowPlayingReporter: NowPlayingReporter,
    /** The sleep-timer countdown ticker the [SleepTimerController] polls through. */
    val sleepCountdown: SleepCountdown,
    /** The mini-player state the load spine's reclaim gate probes. */
    val videoMiniPlayerState: VideoMiniPlayerState,
    /**
     * The SyncPlay manager the session owns outright: the bridge, the load
     * pipeline's reconcile and the group repeat/shuffle mode verbs
     * ([PlaybackSession.setSyncPlayRepeatMode] /
     * [PlaybackSession.setSyncPlayShuffleMode]) all draw it from here — the
     * former ViewModel constructor slot retired with the session verbs.
     */
    val syncPlayManager: SyncPlayManager,
)

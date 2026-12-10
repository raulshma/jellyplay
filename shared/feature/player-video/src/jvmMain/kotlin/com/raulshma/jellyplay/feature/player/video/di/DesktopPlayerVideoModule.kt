package com.raulshma.jellyplay.feature.player.video.di

import com.raulshma.jellyplay.core.data.playback.PipController
import com.raulshma.jellyplay.feature.player.video.ActivePlayerController
import com.raulshma.jellyplay.feature.player.video.CastManager
import com.raulshma.jellyplay.feature.player.video.DesktopActivePlayerController
import com.raulshma.jellyplay.feature.player.video.DesktopPipController
import com.raulshma.jellyplay.feature.player.video.DesktopPipHostBridge
import com.raulshma.jellyplay.feature.player.video.DesktopVideoPlayerPlatform
import com.raulshma.jellyplay.feature.player.video.JellyfinRemotePlayCastStrategy
import com.raulshma.jellyplay.feature.player.video.NoOpCastManager
import com.raulshma.jellyplay.feature.player.video.NoOpFontProvider
import com.raulshma.jellyplay.feature.player.video.NoOpJellyfinRemotePlayCastStrategy
import com.raulshma.jellyplay.feature.player.video.NoOpMediaSessionFactory
import com.raulshma.jellyplay.feature.player.video.NoOpPipController
import com.raulshma.jellyplay.feature.player.video.NoOpPlayerVideoMessageBus
import com.raulshma.jellyplay.feature.player.video.PlayerItemContentSources
import com.raulshma.jellyplay.feature.player.video.PlayerOfflineSources
import com.raulshma.jellyplay.feature.player.video.PlayerSessionSources
import com.raulshma.jellyplay.feature.player.video.PlayerSessionStackSources
import com.raulshma.jellyplay.feature.player.video.PlayerStores
import com.raulshma.jellyplay.feature.player.video.PlayerSubtitleSources
import com.raulshma.jellyplay.feature.player.video.PlayerVideoMessageBus
import com.raulshma.jellyplay.feature.player.video.PostPlaybackDeleteSources
import com.raulshma.jellyplay.feature.player.video.VideoBookmarkPlayerModule
import com.raulshma.jellyplay.feature.player.video.VideoMediaSessionFactory
import com.raulshma.jellyplay.feature.player.video.VideoPlayerPlatform
import com.raulshma.jellyplay.feature.player.video.VideoPlayerViewModel
import com.raulshma.jellyplay.core.data.repository.AuthRepository
import com.raulshma.jellyplay.core.data.repository.MediaRepositoryCacheInvalidation
import com.raulshma.jellyplay.core.network.api.MediaInfoApiClient
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import com.raulshma.jellyplay.feature.player.video.engine.PlayerEngineFactory
import com.raulshma.jellyplay.feature.player.video.subtitle.FontProvider
import com.raulshma.jellyplay.feature.player.video.subtitle.JellyfinSubtitleCueRepository
import com.raulshma.jellyplay.feature.player.video.subtitle.SubtitlePreviewRepository
import org.koin.compose.viewmodel.dsl.viewModel
import org.koin.core.module.Module
import org.koin.dsl.module

/**
 * Desktop wiring for the video player: the VideoPlayerViewModel is
 * commonMain and live-resolvable here. Every repository/DataStore dep
 * resolves from the shared modules the desktop root already loads
 * (dataJvmModule / datastoreCommonModule / desktopDataModule) — including
 * [StreamingSubtitleStore], the real file-backed store in desktopDataModule
 * since the jvmShared promotion of its impl (it was a throwing
 * empty-store stub before that).
 *
 * the desktop playback host is live (SwingPanel/HWND surface +
 * Route.VideoPlayer unguarded on Windows), and the per-session engine
 * factory is NOT bound here — [PlayerEngineFactory] must return an mpv
 * engine carrying the composing surface's HWND, wired with the app layer's
 * engine/input-conf providers (PlayerEngineStore, DesktopPaths …), so
 * apps/desktop's DesktopPlayerModule owns that binding and delegates
 * EXTERNAL picks to the public NoOpPlayerEngineFactory.  no-op seam
 * bindings stay here;
 * they still cover non-Windows JVMs where the route stays guarded. The
 * jvmTest suite never resolves Koin — it builds its own fakes.
 */
val desktopPlayerVideoModule: Module = module {
    single<VideoPlayerPlatform> {
        DesktopVideoPlayerPlatform(
            // The video focus slice: the desktop graph binds
            // DefaultPlaybackFocus (DesktopPlayerModule) — VIDEO claims ride
            // the wiring's play edge through it. No video surface is bound
            // here (the desktop executor's surface list registers only the
            // music one): the displaced-holder self-pause rides the wiring's
            // claimState observer.
            playbackFocus = get(),
        )
    }
    single<VideoMediaSessionFactory> { NoOpMediaSessionFactory }
    single<CastManager> { NoOpCastManager }
    single<JellyfinRemotePlayCastStrategy> { NoOpJellyfinRemotePlayCastStrategy }
    // desktop receiver port: the REAL registry adapter over the shared
    // core:data ActivePlayerController single (dataJvmModule) — remote
    // playstate/volume/screenshot commands reach the per-session mpv engine,
    // and the player screen binds/unbinds through the same registry Android
    // uses. The no-op object stays for any headless consumer.
    single<ActivePlayerController> { DesktopActivePlayerController(get()) }
    single {
        DesktopPipController().also { DesktopPipHostBridge.controller = it }
    }
    single<PipController> { get<DesktopPipController>() }
    single<PlayerVideoMessageBus> { NoOpPlayerVideoMessageBus }
    // "Play (with pre-rolls)": the one-shot Cinema Mode override the
    // detail screen arms before the play dispatch (core:player-contract).
    single { com.raulshma.jellyplay.core.data.playback.CinemaModeOverride() }
    single<FontProvider> { NoOpFontProvider }
    single<SubtitlePreviewRepository> { JellyfinSubtitleCueRepository() }
    viewModel { params ->
        VideoPlayerViewModel(
            platform = get(),
            // The construction bundles (the PlayerStores pattern): each built
            // once here — a new session collaborator widens its bundle and
            // this definition, not the ViewModel's constructor.
            stores = PlayerStores(
                aggregateStore = get(),
                engine = get(),
                subtitleLanguage = get(),
                playback = get(),
                audio = get(),
                audioEffects = get(),
                videoPlayer = get(),
                security = get(),
                syncPlayCast = get(),
                downloads = get(),
                appearance = get(),
                networkOffline = get(),
                volumeProfile = get(),
                // Issue #186: the performance-profile pair (the §5.7 caps /
                // §5.8 seed seam) rides the wholesale-forwarded stores bundle.
                performanceResolver = get(),
                playbackCapResolver = get(),
            ),
            subtitleSources = PlayerSubtitleSources(
                subtitleProviderRepository = get(),
                streamingSubtitleStore = get(),
                subtitlePreviewRepository = get(),
                fontProvider = get(),
            ),
            offlineSources = PlayerOfflineSources(
                downloadRepository = get(),
                downloadWriter = get(),
                offlineRepository = get(),
                offlineModeManager = get(),
            ),
            sessionStack = PlayerSessionStackSources(
                playbackIdentity = get(),
                playerLifecycleManager = get(),
                playerEngineFactory = get(),
                mediaSessionFactory = get(),
            ),
            itemContent = PlayerItemContentSources(
                libraryApiClient = get(),
                episodeCatalogue = get(),
                lyricsRepository = get(),
            ),
            sessionSources = PlayerSessionSources(
                detailFeed = get(),
                playbackRepository = get(),
                offlinePlaybackFacade = get(),
                playbackSourceResolver = get(),
                itemPlaybackPreferenceRepository = get(),
                jellyfinRemotePlayCastStrategy = get(),
                adaptiveBitrateManager = get(),
                performanceResolver = get(),
                playbackCapResolver = get(),
                networkMonitor = get(),
                userDataMutator = get(),
                nowPlayingReporter = get(),
                sleepCountdown = get(),
                videoMiniPlayerState = get(),
                syncPlayManager = get(),
            ),
            imageUrlProvider = get(),
            artworkUrls = get(),
            castManager = get(),
            activePlayerController = get(),
            pipController = get(),
            fontProvider = get(),
            userMessageBus = get(),
            savedStateHandle = params.get(),
            videoQueue = get(),
            cinemaModeOverride = get(),
            // #14 offer-delete-after-playback: the existing server delete
            // path (MediaInfoApiClient.deleteItem), the signed-in user's
            // delete permission, and the repository's cache invalidation.
            postPlaybackDeleteSources = PostPlaybackDeleteSources(
                canDeleteContent = get<AuthRepository>().currentUser
                    .map { it?.canDeleteContent == true }
                    .distinctUntilChanged(),
                deleteItem = { itemId -> get<MediaInfoApiClient>().deleteItem(itemId) },
                invalidateAfterDelete = { itemId, seriesIdHint ->
                    get<MediaRepositoryCacheInvalidation>().invalidateForUserDataChange(itemId, seriesIdHint)
                },
            ),
            // Video bookmarks: extracted player module over the
            // core:data repository single + the detail-read seam.
            videoBookmarkModule = VideoBookmarkPlayerModule(
                repository = get(),
                detailFeed = get(),
                scope = get(com.raulshma.jellyplay.core.datastore.di.DatastoreQualifiers.applicationScope),
            ),
        )
    }
}

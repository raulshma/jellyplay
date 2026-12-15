package com.raulshma.jellyplay.di

import android.app.Application
import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.raulshma.jellyplay.MainViewModel
import com.raulshma.jellyplay.PlayOnViewModel
import com.raulshma.jellyplay.shared.core.data.R
import com.raulshma.jellyplay.core.data.cast.CastManager
import com.raulshma.jellyplay.core.data.download.DownloadOutcomeMessenger
import com.raulshma.jellyplay.core.data.playback.AudioPlaybackManager
import com.raulshma.jellyplay.core.data.playback.ThemeMusicPlayer
import com.raulshma.jellyplay.core.data.playback.VideoPerformanceResolver
import com.raulshma.jellyplay.core.data.repository.AuthRepository
import com.raulshma.jellyplay.core.data.repository.JellyPlayLiveResyncConnector
import com.raulshma.jellyplay.core.data.session.JellyPlayEventsSessionController
import com.raulshma.jellyplay.core.data.update.AppUpdateRepository
import com.raulshma.jellyplay.core.data.widget.ContinueWatchingBroadcaster
import com.raulshma.jellyplay.core.data.widget.LibrarySyncHook
import com.raulshma.jellyplay.core.data.worker.AutoDownloadScheduler
import com.raulshma.jellyplay.core.data.worker.DownloadReconnectListener
import com.raulshma.jellyplay.core.data.worker.DownloadSummarySurface
import com.raulshma.jellyplay.core.data.worker.PlaybackSyncReconnectListener
import com.raulshma.jellyplay.core.data.worker.PlaybackSyncScheduler
import com.raulshma.jellyplay.core.data.worker.SettingsSyncBackgroundTrigger
import com.raulshma.jellyplay.core.data.worker.UserDataSyncScheduler
import com.raulshma.jellyplay.core.datastore.ArrSecureCredentialsStore
import com.raulshma.jellyplay.core.datastore.SeerrPreferencesStore
import com.raulshma.jellyplay.core.datastore.SeerrSecureCredentialsStore
import com.raulshma.jellyplay.core.datastore.SubtitleProviderSecureCredentialsStore
import com.raulshma.jellyplay.core.datastore.di.DatastoreQualifiers
import com.raulshma.jellyplay.core.datastore.identity.ServerIdentityStore
import com.raulshma.jellyplay.core.datastore.network.NetworkOfflineStore
import com.raulshma.jellyplay.core.datastore.security.SecurityStore
import com.raulshma.jellyplay.core.model.deeplink.ExternalUrlConfig
import com.raulshma.jellyplay.core.notification.scheduler.NotificationReconnectListener
import com.raulshma.jellyplay.core.notification.scheduler.NotificationScheduler
import com.raulshma.jellyplay.core.ui.message.UserMessageBus
import com.raulshma.jellyplay.deeplink.AndroidDeepLinkComponentController
import com.raulshma.jellyplay.deeplink.DeepLinkHandler
import com.raulshma.jellyplay.feature.details.DetailThemeMusic
import com.raulshma.jellyplay.feature.music.feedback.MusicMessageBus
import com.raulshma.jellyplay.feature.player.audio.AudioPlayerCast
import com.raulshma.jellyplay.feature.player.video.engine.VideoStreamCache
import com.raulshma.jellyplay.feature.player.video.subtitle.FontProvider
import com.raulshma.jellyplay.floating.FloatingPlayerState
import com.raulshma.jellyplay.navigation.playbackhost.ExternalPlayerReports
import com.raulshma.jellyplay.shell.AppLockState
import com.raulshma.jellyplay.shell.AppUpdateCoordinator
import com.raulshma.jellyplay.shell.SessionCoordinator
import com.raulshma.jellyplay.shell.SyncPlayOpenCoordinator
import com.raulshma.jellyplay.shell.WhatsNewCoordinator
import com.raulshma.jellyplay.startup.AppStartupPrewarms
import com.raulshma.jellyplay.startup.CacheMaintenanceInitializer
import com.raulshma.jellyplay.startup.DownloadRecoveryInitializer
import com.raulshma.jellyplay.widget.ContinueWatchingBroadcasterImpl
import com.raulshma.jellyplay.widget.LibrarySyncHookImpl
import com.raulshma.jellyplay.widget.NowPlayingWidgetUpdater
import com.raulshma.jellyplay.widget.WidgetWorkScheduler
import com.raulshma.jellyplay.widget.WidgetWorkSchedulerImpl
import com.raulshma.jellyplay.widget.config.WidgetConfigViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import okhttp3.OkHttpClient
import org.koin.core.module.Module
import org.koin.compose.viewmodel.dsl.viewModelOf
import org.koin.dsl.module
import org.koin.mp.KoinPlatform

/**
 * App-side Koin graph: the :app classes that need DI construct here. Context
 * params are the application context, and the application [CoroutineScope] is
 * the shared DatastoreQualifiers single.
 *
 * Data-layer deps (AuthRepository, RealtimeConnection, the schedulers, ...)
 * resolve from the core graphs: androidCoreDataModule/androidNotificationModule
 * and the shared stores from datastoreCommonModule/androidDatastoreModule - one
 * framework per type, this module owns only :app classes.
 */
fun androidAppModule(context: Context): Module = module {
    single { AndroidDeepLinkComponentController(context) }

    single {
        val securityStore: SecurityStore = get()
        val seerrPreferencesStore: SeerrPreferencesStore = get()
        val authRepository: AuthRepository = get()
        DeepLinkHandler(
            internalPackageName = context.packageName,
            isDeepLinksEnabled = { securityStore.firstPersistedSecurity().deepLinksEnabled },
            isExternalWebDeepLinksEnabled = { securityStore.firstPersistedSecurity().externalWebDeepLinksEnabled },
            externalUrlConfig = {
                val seerrUrl = seerrPreferencesStore.preferences.first().serverUrl
                val jellyfinUrls = authRepository.servers.first()
                    .flatMap { server -> listOf(server.address) + server.alternateAddresses }
                    .filter { it.isNotBlank() }
                ExternalUrlConfig(
                    allowTmdb = true,
                    seerrBaseUrls = listOfNotNull(seerrUrl.takeIf { it.isNotBlank() }),
                    jellyfinBaseUrls = jellyfinUrls,
                )
            },
        )
    }

    // App-scoped PIN/biometric lock flag: the single source of truth for
    // "unlocked" that MainActivity's compose gate renders AND PlayerActivity's
    // locked-redirect check reads, so the media-notification class-name
    // PendingIntent cannot reach playback without a challenge (see AppLockState
    // KDoc).
    single { AppLockState() }

    // Floating overlay bridge: both deps resolve from the core graphs
    // (ActivePlayerController from androidCoreDataModule, VideoMiniPlayerState
    // from the shared playback state module).
    single {
        FloatingPlayerState(
            activePlayerController = get(),
            miniPlayerState = get(),
        )
    }

    // Shell coordinators started on the activity-scoped MainViewModel's scope.
    single {
        SessionCoordinator(
            context = context,
            authRepository = get(),
            realtimeConnection = get(),
            experimentalStore = get(),
            serverIdentityStore = get(),
            serverHealthMonitor = get(),
            remoteControlReceiver = get(),
            widgetWorkScheduler = get(),
            cacheMaintenanceInitializer = get(),
            libraryFeed = get(),
        )
    }
    // NOTE: the shell's self-update coordinator (UpdateCoordinator) is bound
    // by the DISTRIBUTION flavor module — DistributionPlatform.koinModules
    // (store binds the GitHub-release coordinator + its core:data update
    // bindings; fdroid binds a permanently-idle noop). Not here.

    single {
        WhatsNewCoordinator(
            whatsNewRepository = get(),
            experimentalStore = get(),
            appRuntimeStateStore = get(),
            currentVersionName = { installedVersionName(context) },
        )
    }
    single { SyncPlayOpenCoordinator(syncPlayManager = get()) }

    // External-player reporting contract (navigation/playbackhost): launch
    // resolution + the server start/stop report pair, over the class's own
    // fire-and-forget scope (reports may outlive the shell activity — see
    // the class KDoc). Resolved through ShellInfra's
    // externalPlayerReportsLazy at the shell's external-player host wiring.
    single {
        ExternalPlayerReports(
            playbackRepository = get(),
            userDataWrites = get(),
            playbackSourceResolver = get(),
            playbackStore = get(),
        )
    }

    // Startup initializers (formerly field-injected into the Application and
    // driven off the @ApplicationScope coroutine scope).
    single {
        // The recovery policy lives in core:data (DownloadRecoveryPort,
        // dataDownloadsConveyorModule); this shell only fires it at startup.
        DownloadRecoveryInitializer(
            recovery = get(),
        )
    }
    single {
        CacheMaintenanceInitializer(
            lyricsRepository = get(),
            offlineRepository = get(),
            applicationScope = get(DatastoreQualifiers.applicationScope),
        )
    }

    // Cold-start prewarm choreography (formerly ~15 inline `by lazyFromKoin`
    // Application fields + the launch blocks in onCreate). Every collaborator
    // arrives as a memoizing kotlin.Lazy over this container — `lazy { get() }`
    // — so construction still defers to the IO launch block that first touches
    // it, exactly like the former Application fields; only the DataStore
    // application scope single resolves eagerly, and it was constructed at
    // container start anyway.
    single {
        AppStartupPrewarms(
            applicationScope = get(DatastoreQualifiers.applicationScope),
            networkOfflineStore = lazy { get<NetworkOfflineStore>() },
            serverIdentityStore = lazy { get<ServerIdentityStore>() },
            securityStore = lazy { get<SecurityStore>() },
            fontProvider = lazy { get<FontProvider>() },
            videoStreamCache = lazy { get<VideoStreamCache>() },
            performanceResolver = lazy { get<VideoPerformanceResolver>() },
            audioPlaybackManager = lazy { get<AudioPlaybackManager>() },
            nowPlayingWidgetUpdater = lazy { get<NowPlayingWidgetUpdater>() },
            widgetWorkScheduler = lazy { get<WidgetWorkScheduler>() },
            userDataSyncScheduler = lazy { get<UserDataSyncScheduler>() },
            playbackSyncScheduler = lazy { get<PlaybackSyncScheduler>() },
            playbackSyncReconnectListener = lazy { get<PlaybackSyncReconnectListener>() },
            settingsSyncBackgroundTrigger = lazy { get<SettingsSyncBackgroundTrigger>() },
            downloadReconnectListener = lazy { get<DownloadReconnectListener>() },
            notificationReconnectListener = lazy { get<NotificationReconnectListener>() },
            autoDownloadScheduler = lazy { get<AutoDownloadScheduler>() },
            notificationScheduler = lazy { get<NotificationScheduler>() },
            downloadRecoveryInitializer = lazy { get<DownloadRecoveryInitializer>() },
            // Nullable: bound by the store distribution module only — fdroid
            // has no download path, the sweep resolves to null there.
            appUpdateRepository = lazy { getOrNull<AppUpdateRepository>() },
            eventsSessionController = lazy { get<JellyPlayEventsSessionController>() },
            liveResyncConnector = lazy { get<JellyPlayLiveResyncConnector>() },
            downloadSummarySurface = lazy { get<DownloadSummarySurface>() },
            okHttpClient = lazy { get<OkHttpClient>() },
            authRepository = lazy { get<AuthRepository>() },
            sessionCoordinator = lazy { get<SessionCoordinator>() },
            updateCoordinator = lazy { get<AppUpdateCoordinator>() },
            whatsNewCoordinator = lazy { get<WhatsNewCoordinator>() },
            syncPlayOpenCoordinator = lazy { get<SyncPlayOpenCoordinator>() },
            seerrSecureCredentialsStore = lazy { get<SeerrSecureCredentialsStore>() },
            arrSecureCredentialsStore = lazy { get<ArrSecureCredentialsStore>() },
            subtitleProviderSecureCredentialsStore = lazy { get<SubtitleProviderSecureCredentialsStore>() },
        )
    }

    // Widgets: the Now Playing push engine plus the three interface bindings
    // the shared home feature consumes (former WidgetModule @Binds pairs).
    single {
        NowPlayingWidgetUpdater(
            context = context,
            audioPlaybackManager = get(),
            nowPlayingVerdict = get(),
            applicationScope = get(DatastoreQualifiers.applicationScope),
        )
    }
    single<WidgetWorkScheduler> {
        WidgetWorkSchedulerImpl(context = context)
    }
    single<ContinueWatchingBroadcaster> {
        ContinueWatchingBroadcasterImpl(
            context = context,
            widgetDataStore = get(),
            imageUrlProvider = get(),
        )
    }
    single<LibrarySyncHook> {
        LibrarySyncHookImpl(
            autoDownloadScheduler = get(),
            widgetWorkScheduler = get(),
        )
    }
}

/**
 * App-shell ViewModels. All three are `viewModelOf` one-liners - every ctor
 * param is a plain Koin-bound type (no getOrNull seams, no function-typed
 * defaults), so nothing needs a hand-written def (same two documented reasons
 * SettingsKoinModule keeps its hand-written half). The Activity sites resolve
 * them through the AndroidX ViewModelStore (see [KoinViewModelFactory] below),
 * so per-owner instance semantics - not Koin's own scoping - decide sharing.
 * Registration totality (exactly one def per app-module ViewModel) is pinned
 * by AppKoinModuleViewModelTotalityGuardTest (app/src/test).
 */
val androidAppViewModelsModule: Module = module {
    viewModelOf(::MainViewModel)
    viewModelOf(::PlayOnViewModel)
    viewModelOf(::WidgetConfigViewModel)
}

/**
 * Shared-feature seam adapters over the core data singletons. The
 * CastManager/UserMessageBus/ThemeMusicPlayer targets are Koin-owned by the
 * core graphs, so the adapters resolve them directly with no EntryPoint
 * bridge. Desktop halves are the no-op defs in each shared module's jvmMain.
 *
 * AudioPlayerEngine is NOT bridged here: the contract lives in core/data
 * (beside AudioQueueManager/AudioEffectsManager) and the media3 manager
 * implements it directly - androidCoreDataModule holds the alias.
 */
fun androidAppInteropAdaptersModule(application: Application): Module = module {
    single<MusicMessageBus> { AppMusicMessageBus(bus = get()) }
    single<DetailThemeMusic> { AppDetailThemeMusic(player = get()) }
    single<AudioPlayerCast> { AppAudioPlayerCast(castManager = get(), application = application) }
    // Dev v0.10.7 quick-action flow: core/data's download-outcome seam
    // (MediaDownloadActions.downloadAndReport) bridged to the shared
    // core:ui UserMessageBus single — the app graph is the only one that
    // sees both (shared:core:data cannot depend on core/ui; desktop ships
    // its own def in desktopDataModule). The two legacy androidMain res
    // strings have no compose-resources entries (string files stay
    // untouched), so the adapter resolves them through the application
    // context at POST time instead of the bus resolving a UiText.Resource
    // at render time — the same one-shot cadence either way.
    single<DownloadOutcomeMessenger> {
        AppDownloadOutcomeMessenger(userMessageBus = get(), application = application)
    }
}

/** Bridges the shared music module's [MusicMessageBus] seam to the core bus. */
private class AppMusicMessageBus(
    private val bus: UserMessageBus,
) : MusicMessageBus {
    override fun error(message: String) = bus.error(message)
}

/** core/data download-outcome seam: exact info/error toasts over the core bus. */
private class AppDownloadOutcomeMessenger(
    private val userMessageBus: UserMessageBus,
    private val application: Application,
) : DownloadOutcomeMessenger {
    override fun downloadStarted() {
        userMessageBus.info(application.getString(R.string.data_download_started))
    }

    override fun downloadStartFailed() {
        userMessageBus.error(application.getString(R.string.data_download_start_failed))
    }
}

/** Details feature seam: ambient theme music over the shared player. */
private class AppDetailThemeMusic(
    private val player: ThemeMusicPlayer,
) : DetailThemeMusic {
    override fun playThemeFor(itemId: String) = player.playThemeFor(itemId)
    override fun stop() = player.stop()
    override fun setMuted(muted: Boolean) = player.setMuted(muted)
    override val isPlaying: StateFlow<Boolean> get() = player.isPlaying
}

/**
 * Audio-player feature seam: the cast half over the core CastManager. Holds
 * the application context the legacy discovery/connect calls need and hides
 * the media3 MediaItem/Player.Listener construction the player VM used to
 * build inline (audio casts carry no subtitle/quality variants, so
 * CastMediaOptions stays the empty default). Devices surface as display
 * names only, exactly like the legacy dialog's devices[which].
 */
private class AppAudioPlayerCast(
    private val castManager: CastManager,
    application: Application,
) : AudioPlayerCast {
    private val appContext = application
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    override val isConnected get() = castManager.isConnectedFlow
    // WhileSubscribed: the only consumers are screens (the audio cast
    // picker), collected via collectAsStateWithLifecycle — so the
    // Main-dispatcher collector runs only while a picker is open, not for
    // the whole process from singleton construction. 5 s stop timeout rides
    // out configuration changes.
    override val discoveredDeviceNames = castManager.discoveredDevices
        .map { devices -> devices.map { it.name } }
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), emptyList())
    override fun startDiscovery() = castManager.startDiscovery(appContext)
    override fun stopDiscovery() = castManager.stopDiscovery()
    override fun connect(deviceName: String) {
        castManager.discoveredDevices.value
            .firstOrNull { it.name == deviceName }
            ?.let { castManager.connect(appContext, it) }
    }
    override fun disconnect() = castManager.disconnect(appContext)
    override fun acquireConsumer() = castManager.acquireConsumer()
    override fun releaseConsumer() = castManager.releaseConsumer()
    override fun loadMedia(itemId: String, startPositionMs: Long) {
        castManager.loadMedia(
            mediaItem = androidx.media3.common.MediaItem.Builder().setMediaId(itemId).build(),
            startPositionMs = startPositionMs,
            listener = object : androidx.media3.common.Player.Listener {},
            options = com.raulshma.jellyplay.core.data.cast.CastMediaOptions(),
        )
    }
    override fun play() = castManager.play()
    override fun pause() = castManager.pause()
    override fun seekTo(positionMs: Long) = castManager.seekTo(positionMs)
    override fun setVolume(volume: Float) = castManager.setVolume(volume)
}

/**
 * The installed version name for the What's New coordinator's show-once
 * comparison — a twin of core:data AndroidDataModule's update-check probe
 * (same PackageManager read, same versionName-first preference). Kept here
 * because that seam is module-private and update-flow-local; when a third
 * consumer appears, hoist both into one shared Koin single.
 */
private fun installedVersionName(context: Context): String {
    val pm = context.packageManager
    val info = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
        pm.getPackageInfo(
            context.packageName,
            android.content.pm.PackageManager.PackageInfoFlags.of(0),
        )
    } else {
        @Suppress("DEPRECATION")
        pm.getPackageInfo(context.packageName, 0)
    }
    @Suppress("DEPRECATION")
    return info.versionName ?: androidx.core.content.pm.PackageInfoCompat.getLongVersionCode(info).toString()
}

/**
 * [ViewModelProvider.Factory] that constructs ViewModels from the Koin
 * container while leaving ownership — instance caching, config-change
 * survival, onCleared — to the AndroidX ViewModelStore it is handed to.
 *
 * This is the explicit "bind to the Activity ViewModelStore" decision for the
 * two resolution sites that MUST observe one shared activity-scoped
 * MainViewModel instance (MainActivity's `by viewModels` delegate and the
 * MainNavDisplay admin gate in JellyPlayApp): both go through
 * ViewModelProvider with the default canonical-name key, so they resolve the
 * same store entry, which is the androidx ViewModel contract.
 * (koinViewModel()'s Koin-scoped store keying cannot be reached from the
 * pre-composition splash-gate path, so the ViewModelProvider contract is the
 * deterministic single mechanism for this VM.)
 */
object KoinViewModelFactory : ViewModelProvider.Factory {
    override fun <T : ViewModel> create(modelClass: Class<T>): T =
        KoinPlatform.getKoin().get(modelClass.kotlin, null)
}

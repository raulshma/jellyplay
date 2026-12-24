package com.raulshma.jellyplay.core.data.di

import com.raulshma.jellyplay.core.data.book.BookSeriesSiblings
import com.raulshma.jellyplay.core.data.book.JellyfinBookSeriesSiblings
import com.raulshma.jellyplay.core.data.local.ComicInfoParser
import com.raulshma.jellyplay.core.data.local.LocalLibraryRepository
import com.raulshma.jellyplay.core.data.local.LocalLibraryRepositoryImpl
import com.raulshma.jellyplay.core.data.local.LocalLibraryScanner
import com.raulshma.jellyplay.core.data.local.LocalPageMetricsRepository
import com.raulshma.jellyplay.core.data.local.LocalPageMetricsRepositoryImpl
import com.raulshma.jellyplay.core.data.local.ReadingStatsRepository
import com.raulshma.jellyplay.core.data.local.ReadingStatsRepositoryImpl
import com.raulshma.jellyplay.core.data.random.RandomPickerController
import com.raulshma.jellyplay.core.data.random.RandomPickerControllerImpl
import com.raulshma.jellyplay.core.data.repository.AuthRepository
import com.raulshma.jellyplay.core.data.repository.AuthRepositoryImpl
import com.raulshma.jellyplay.core.data.repository.BookTocCacheRepository
import com.raulshma.jellyplay.core.data.repository.BookTocCacheRepositoryImpl
import com.raulshma.jellyplay.core.data.repository.BookmarksSyncRepository
import com.raulshma.jellyplay.core.data.repository.BookmarksSyncRepositoryImpl
import com.raulshma.jellyplay.core.data.repository.ClientCertificateRepository
import com.raulshma.jellyplay.core.data.repository.ClientCertificateRepositoryImpl
import com.raulshma.jellyplay.core.data.repository.ItemPlaybackPreferenceRepository
import com.raulshma.jellyplay.core.data.repository.ItemPlaybackPreferenceRepositoryImpl
import com.raulshma.jellyplay.core.data.repository.MetadataEditorRepository
import com.raulshma.jellyplay.core.data.repository.CatchUpRepository
import com.raulshma.jellyplay.core.data.repository.CatchUpRepositoryImpl
import com.raulshma.jellyplay.core.data.repository.ActiveStreamsRepository
import com.raulshma.jellyplay.core.data.repository.ActiveStreamsRepositoryImpl
import com.raulshma.jellyplay.core.data.repository.BrandingRepository
import com.raulshma.jellyplay.core.data.repository.BrandingRepositoryImpl
import com.raulshma.jellyplay.core.data.repository.CacheInvalidationCoordinator
import com.raulshma.jellyplay.core.data.repository.LeavingSoonRepository
import com.raulshma.jellyplay.core.data.repository.LeavingSoonRepositoryImpl
import com.raulshma.jellyplay.core.data.repository.OpsRepository
import com.raulshma.jellyplay.core.data.repository.OpsRepositoryImpl
import com.raulshma.jellyplay.core.data.repository.MediaTagStore
import com.raulshma.jellyplay.core.data.repository.MediaTagStoreImpl
import com.raulshma.jellyplay.core.data.repository.MetadataEditorRepositoryImpl
import com.raulshma.jellyplay.core.data.repository.MoodPlaylistRepository
import com.raulshma.jellyplay.core.data.repository.OfflineRepository
import com.raulshma.jellyplay.core.data.repository.OfflineRepositoryImpl
import com.raulshma.jellyplay.core.data.repository.OfflineWatchedReads
import com.raulshma.jellyplay.core.data.repository.SeriesArtReads
import com.raulshma.jellyplay.core.data.repository.SeriesDownloadPolicyStore
import com.raulshma.jellyplay.core.data.repository.PlaybackOutboxAttemptWrites
import com.raulshma.jellyplay.core.data.repository.PlaybackOutboxIntentReads
import com.raulshma.jellyplay.core.data.repository.PlaybackOutboxRepository
import com.raulshma.jellyplay.core.data.repository.PlaybackOutboxRepositoryImpl
import com.raulshma.jellyplay.core.data.repository.PublicUserDirectory
import com.raulshma.jellyplay.core.data.repository.PublicUserDirectoryImpl
import com.raulshma.jellyplay.core.data.repository.RealtimeConnection
import com.raulshma.jellyplay.core.data.repository.ReaderAnnotationsRepository
import com.raulshma.jellyplay.core.data.repository.ReaderAnnotationsRepositoryImpl
import com.raulshma.jellyplay.core.data.repository.SearchHistoryRepository
import com.raulshma.jellyplay.core.data.repository.SearchHistoryRepositoryImpl
import com.raulshma.jellyplay.core.data.repository.SeenMediaRepository
import com.raulshma.jellyplay.core.data.repository.SeenMediaRepositoryImpl
import com.raulshma.jellyplay.core.data.repository.SelfSignedTrustRepository
import com.raulshma.jellyplay.core.data.repository.SelfSignedTrustRepositoryImpl
import com.raulshma.jellyplay.core.data.repository.ServerBackupMetadataStore
import com.raulshma.jellyplay.core.data.repository.ServerDiscoveryRepository
import com.raulshma.jellyplay.core.data.repository.ServerDiscoveryRepositoryImpl
import com.raulshma.jellyplay.core.data.repository.HiddenContentRepository
import com.raulshma.jellyplay.core.data.repository.HiddenContentRepositoryImpl
import com.raulshma.jellyplay.core.data.repository.ArrProgressStore
import com.raulshma.jellyplay.core.data.repository.ArrProgressStoreImpl
import com.raulshma.jellyplay.core.data.repository.MaintenanceRepository
import com.raulshma.jellyplay.core.data.repository.MaintenanceRepositoryImpl
import com.raulshma.jellyplay.core.data.repository.SmartPlaylistRepository
import com.raulshma.jellyplay.core.data.repository.SocialRepository
import com.raulshma.jellyplay.core.data.repository.SocialRepositoryImpl
import com.raulshma.jellyplay.core.data.repository.VideoBookmarksRepository
import com.raulshma.jellyplay.core.data.repository.VideoBookmarksRepositoryImpl
import com.raulshma.jellyplay.core.data.repository.SpoilerGuardRepository
import com.raulshma.jellyplay.core.data.repository.SpoilerGuardRepositoryImpl
import com.raulshma.jellyplay.core.data.repository.StoragePolicy
import com.raulshma.jellyplay.core.data.repository.WatchHistoryRepository
import com.raulshma.jellyplay.core.data.repository.WatchHistoryRepositoryImpl
import com.raulshma.jellyplay.core.data.session.PlaybackReportingStatusStore
import com.raulshma.jellyplay.core.data.worker.SettingsSyncScheduler
import com.raulshma.jellyplay.core.datastore.di.DatastoreQualifiers
import com.raulshma.jellyplay.core.database.dao.DownloadDao
import com.raulshma.jellyplay.core.network.websocket.JellyfinWebSocketClient
import org.koin.core.module.Module
import org.koin.dsl.module
import org.koin.mp.KoinPlatformTools

/**
 * The repository-layer family of the dataJvmModule split (C4 part 2, batch
 * 2 — see [dataJvmModule] for the construction-owner rules): the
 * early-moved single-purpose repositories plus the StoragePolicy byte-cap
 * rule. Binding bodies moved verbatim from the pre-split single-module
 * layout.
 */
internal val dataRepositoriesModule: Module = module {
    // ── Repository layer (C4 part 2, batch 2) ─────────────────────────────
    // DAOs resolve from :shared:core:database's databaseDaosModule, stores from
    // shared:core:datastore's modules, API clients from networkJvmModule.
    // Constructors are mirrored verbatim from the moved impls.

    single {
        AuthRepositoryImpl(
            authApiClient = get(),
            userApiClient = get(),
            webSocketClient = get<JellyfinWebSocketClient>(),
            database = get(),
            serverDao = get(),
            userDao = get(),
            serverIdentityStore = get(),
            tokenCipher = get(),
            json = get(),
            externalScope = get(DatastoreQualifiers.applicationScope),
            timeSource = get(),
        )
    }
    single<AuthRepository> { get<AuthRepositoryImpl>() }
    // The realtime-socket view of the same AuthRepositoryImpl singleton (the
    // legacy bindRealtimeConnection @Binds, one instance — not a second socket).
    single<RealtimeConnection> { get<AuthRepositoryImpl>() }

    // The settings-backup server-list seam (the AuthRepositorySurfaceTest
    // ratchet's narrow-collaborator rule): gathers server rows + user names
    // and upserts token-free server rows for the secrets block restore —
    // never a token path (see the class KDoc).
    single {
        ServerBackupMetadataStore(
            database = get(),
            serverDao = get(),
            userDao = get(),
            json = get(),
        )
    }

    // Auth-cluster narrow seam (the AuthRepositorySurfaceTest ratchet's named
    // escape hatch for a genuinely new auth capability): the self-signed
    // trust DECISION the Server Management screen renders, delegating to
    // core:network's matcher behind this module boundary. Stateless — the
    // granted set arrives per call — so the impl single takes no deps.
    single { SelfSignedTrustRepositoryImpl() }
    single<SelfSignedTrustRepository> { get<SelfSignedTrustRepositoryImpl>() }

    // Another auth-cluster narrow seam (the same ratchet escape hatch): the
    // anonymous public-user directory behind the login screen's avatar strip.
    // One delegate over AuthApiClient's token-less client — the anonymous
    // client rule is the network client's to keep — and no own state.
    single { PublicUserDirectoryImpl(authApiClient = get()) }
    single<PublicUserDirectory> { get<PublicUserDirectoryImpl>() }

    // The client-certificate half of the same Server Management screen: the
    // feature-visible seam over core:network's ClientCertificateManager (the
    // ClientCertificateFacade single bound by the network DI modules). One
    // delegate, no own state — the manager owns the status flow.
    single { ClientCertificateRepositoryImpl(facade = get()) }
    single<ClientCertificateRepository> { get<ClientCertificateRepositoryImpl>() }

    single { ServerDiscoveryRepositoryImpl(get()) }
    single<ServerDiscoveryRepository> { get<ServerDiscoveryRepositoryImpl>() }

    // The dirty-write flush signal resolves the platform SettingsSyncScheduler
    // (WorkManager on Android, the in-process desktop scheduler on desktop) —
    // getKoin() captured here, the resolution deferred to each write (the
    // JellyPlayHomeSectionSourcesImpl idiom: the single's own scope is gone by
    // call time). Graphs without the scheduler (tests, bare constructions)
    // resolve null and simply never enqueue a flush; the background triggers
    // still cover those writes.
    fun settingsSyncFlush(): suspend () -> Unit = {
        // The global container resolved at WRITE time (the single's own scope
        // is long gone by then, and module-registration time may precede
        // context registration) — the JellyPlayHomeSectionSourcesImpl
        // captured-container idiom, deferred all the way to the call.
        runCatching { KoinPlatformTools.defaultContext().get() }.getOrNull()
            ?.getOrNull<SettingsSyncScheduler>()
            ?.enqueueNow()
    }
    single {
        SearchHistoryRepositoryImpl(
            dao = get(),
            timeSource = get(),
            onDirty = settingsSyncFlush(),
        )
    }
    single<SearchHistoryRepository> { get<SearchHistoryRepositoryImpl>() }

    single { ItemPlaybackPreferenceRepositoryImpl(get(), get(), get()) }
    single<ItemPlaybackPreferenceRepository> { get<ItemPlaybackPreferenceRepositoryImpl>() }

    // Manual up-next queue for video playback: process-wide so the details
    // screen's "play next/last" entries feed the same list the player drains.
    // Session-scoped by design (no persistence) — see VideoQueueController.
    single { com.raulshma.jellyplay.core.data.playback.VideoQueueController() }

    single { MetadataEditorRepositoryImpl(get(), get(), get(), get()) }
    single<MetadataEditorRepository> { get<MetadataEditorRepositoryImpl>() }

    single { SeenMediaRepositoryImpl(get()) }
    single<SeenMediaRepository> { get<SeenMediaRepositoryImpl>() }

    single {
        ReaderAnnotationsRepositoryImpl(
            bookmarkDao = get(),
            annotationDao = get(),
            timeSource = get(),
            onDirty = settingsSyncFlush(),
        )
    }
    single<ReaderAnnotationsRepository> { get<ReaderAnnotationsRepositoryImpl>() }

    // Companion-plugin bookmark sync (ADR 0010, `bookmarks` feature) over the
    // SAME book_bookmarks rows the marks repo owns — shares the BookBookmarkDao
    // single. The status store resolves from dataProfileSyncModule (one
    // graph); the network api client from the network modules.
    single {
        BookmarksSyncRepositoryImpl(
            bookmarkDao = get(),
            apiClient = get(),
            statusStore = get(),
            // The per-feature gate (probe AND the user's `bookmarks` toggle
            // — JellyPlayFeatureGate) on top of the probe store.
            featureGate = get(),
        )
    }
    single<BookmarksSyncRepository> { get<BookmarksSyncRepositoryImpl>() }

    // Spoiler Guard state (`spoiler-guard` feature): server-owned
    // protections/pending/overrides mirrored into the shared user-preferences
    // DataStore (offline fallback) — the JellyPushRepository precedent.
    single {
        SpoilerGuardRepositoryImpl(
            routes = get(),
            statusStore = get(),
            featureGate = get(),
            dataStore = get(com.raulshma.jellyplay.core.datastore.di.DatastoreQualifiers.userPreferencesDataStore),
            scope = get(com.raulshma.jellyplay.core.datastore.di.DatastoreQualifiers.applicationScope),
        )
    }
    single<SpoilerGuardRepository> { get<SpoilerGuardRepositoryImpl>() }

    // Hidden Content state (`hidden-content` feature): server-owned
    // suppressions mirrored into the shared preferences DataStore, with the
    // one-time legacy migration off the home-discovery store.
    single {
        HiddenContentRepositoryImpl(
            routes = get(),
            statusStore = get(),
            featureGate = get(),
            dataStore = get(com.raulshma.jellyplay.core.datastore.di.DatastoreQualifiers.userPreferencesDataStore),
            scope = get(com.raulshma.jellyplay.core.datastore.di.DatastoreQualifiers.applicationScope),
            homeDiscoveryStore = get(),
            preferencesEditor = get(),
        )
    }
    single<HiddenContentRepository> { get<HiddenContentRepositoryImpl>() }

    // Video bookmarks (`video-bookmarks` feature): server pins
    // mirrored into the shared preferences DataStore (offline playback pins).
    single {
        VideoBookmarksRepositoryImpl(
            routes = get(),
            statusStore = get(),
            featureGate = get(),
            dataStore = get(com.raulshma.jellyplay.core.datastore.di.DatastoreQualifiers.userPreferencesDataStore),
            scope = get(com.raulshma.jellyplay.core.datastore.di.DatastoreQualifiers.applicationScope),
        )
    }
    single<VideoBookmarksRepository> { get<VideoBookmarksRepositoryImpl>() }

    // Household social: reviews + activity feed over the plugin
    // routes, gated per feature (user-reviews / activity-feed).
    single {
        SocialRepositoryImpl(
            routes = get(),
            statusStore = get(),
            featureGate = get(),
        )
    }
    single<SocialRepository> { get<SocialRepositoryImpl>() }

    // Maintenance Mode: window state mirror refreshed by SSE
    // transitions + a 60s countdown tick (events face from the profile-sync
    // module graph — same instance the session coordinator starts).
    single {
        MaintenanceRepositoryImpl(
            routes = get(),
            statusStore = get(),
            featureGate = get(),
            eventsRepository = getOrNull(),
            scope = get(com.raulshma.jellyplay.core.datastore.di.DatastoreQualifiers.applicationScope),
        )
    }
    single<MaintenanceRepository> { get<MaintenanceRepositoryImpl>() }

    // Arr progress + import pickup: the hoisted ring store over
    // the arr-bridge routes; arrivals stream off the events repository.
    single {
        ArrProgressStoreImpl(
            routes = get(),
            statusStore = get(),
            featureGate = get(),
            eventsRepository = getOrNull(),
            scope = get(com.raulshma.jellyplay.core.datastore.di.DatastoreQualifiers.applicationScope),
        )
    }
    single<ArrProgressStore> { get<ArrProgressStoreImpl>() }

    // Extended media tags: the hoisted tag-cache store over the
    // tag-cache routes; config rides the library slice, identity comes from
    // the server-identity store, and deltas mirror into user preferences.
    single {
        MediaTagStoreImpl(
            routes = get(),
            statusStore = get(),
            featureGate = get(),
            identityStore = get(),
            libraryStore = get(),
            dataStore = get(com.raulshma.jellyplay.core.datastore.di.DatastoreQualifiers.userPreferencesDataStore),
            scope = get(com.raulshma.jellyplay.core.datastore.di.DatastoreQualifiers.applicationScope),
            playbackClient = get(),
        )
    }
    single<MediaTagStore> { get<MediaTagStoreImpl>() }

    // Catch Up triage: deck-action log + dismissed mirror + sampling.
    single {
        CatchUpRepositoryImpl(
            routes = get(),
            statusStore = get(),
            featureGate = get(),
            libraryApiClient = get(),
            dataStore = get(com.raulshma.jellyplay.core.datastore.di.DatastoreQualifiers.userPreferencesDataStore),
            scope = get(com.raulshma.jellyplay.core.datastore.di.DatastoreQualifiers.applicationScope),
        )
    }
    single<CatchUpRepository> { get<CatchUpRepositoryImpl>() }

    // Leaving Soon: snapshot + provider actions over the plugin routes.
    single {
        LeavingSoonRepositoryImpl(
            routes = get(),
            statusStore = get(),
            featureGate = get(),
        )
    }
    single<LeavingSoonRepository> { get<LeavingSoonRepositoryImpl>() }

    // Server ops: branding mirror, active-streams reads, admin ops.
    single {
        BrandingRepositoryImpl(routes = get(), statusStore = get(), featureGate = get())
    }
    single<BrandingRepository> { get<BrandingRepositoryImpl>() }
    single {
        ActiveStreamsRepositoryImpl(routes = get(), statusStore = get(), featureGate = get())
    }
    single<ActiveStreamsRepository> { get<ActiveStreamsRepositoryImpl>() }
    single {
        OpsRepositoryImpl(routes = get(), statusStore = get(), featureGate = get())
    }
    single<OpsRepository> { get<OpsRepositoryImpl>() }

    // Cache wipe coordinator: epoch compare at start + live
    // broadcasts; started by construction on the application scope.
    single {
        CacheInvalidationCoordinator(
            opsRepository = get(),
            invalidator = get(),
            events = getOrNull<com.raulshma.jellyplay.core.data.repository.JellyPlayEventsRepository>()?.events,
            dataStore = get(com.raulshma.jellyplay.core.datastore.di.DatastoreQualifiers.userPreferencesDataStore),
            scope = get(com.raulshma.jellyplay.core.datastore.di.DatastoreQualifiers.applicationScope),
        )
    }

    single { BookTocCacheRepositoryImpl(dao = get(), timeSource = get()) }
    single<BookTocCacheRepository> { get<BookTocCacheRepositoryImpl>() }

    // ADR-0027 Phase 1 local library — device-global, keyed under `local:<chapterId>`.
    // SAF/archive/cover seams bind in platform modules (`androidCoreDataModule`,
    // `player-book`); on desktop they are absent and `getOrNull()` keeps the
    // graph resolving while scans simply no-op until a tree seam exists.
    single<LocalLibraryRepository> {
        LocalLibraryRepositoryImpl(
            database = get(),
            timeSource = get(),
            readerStore = getOrNull(),
            coverCache = getOrNull(),
        )
    }
    single<LocalPageMetricsRepository> {
        LocalPageMetricsRepositoryImpl(dao = get(), timeSource = get())
    }
    single<ReadingStatsRepository> {
        ReadingStatsRepositoryImpl(dao = get())
    }
    single<BookSeriesSiblings> {
        JellyfinBookSeriesSiblings(libraryApiClient = get())
    }
    single {
        LocalLibraryScanner(
            repository = get(),
            treeEnumerator = getOrNull(),
            fileOpener = getOrNull(),
            archiveMetadataReader = getOrNull(),
            coverCache = getOrNull(),
            comicInfoParser = { bytes -> ComicInfoParser.parse(bytes) },
            timeSource = get(),
            coverScope = get(DatastoreQualifiers.applicationScope),
        )
    }

    // ONE owner of the Playback Reporting plugin status — the admin
    // statistics half and the watch-history (insights heatmap) half used to
    // each hold their own StateFlow + refresh of the same server check (two
    // independently stale answers to one question). Both repositories now
    // inject this single. Registered with SessionCacheRegistry inside the
    // store (owner "playback-reporting-status") so identity transitions
    // reset it. Declared BEFORE both consumer singles below.
    single { PlaybackReportingStatusStore(get(), get()) }

    single { WatchHistoryRepositoryImpl(get(), get(), get(), get()) }
    single<WatchHistoryRepository> { get<WatchHistoryRepositoryImpl>() }

    // The un-arm edge is a LAZY store resolution (the DesktopDownloadManager's
    // Lazy<DownloadRepository> cycle-break precedent): the store single IS
    // DownloadRepositoryImpl, whose graph reaches OfflineRepositoryImpl through
    // EpisodeCatalogueImpl — eager, the two definitions recurse to stack
    // overflow; deferred to the first delete, both singles are constructed.
    single { OfflineRepositoryImpl(get(), get(), get(), get(), get(), timeSource = get(), policyStore = lazy { get<SeriesDownloadPolicyStore>() }) }
    single<OfflineRepository> { get<OfflineRepositoryImpl>() }
    single<SeriesArtReads> { get<OfflineRepositoryImpl>() }
    single<OfflineWatchedReads> { get<OfflineRepositoryImpl>() }

    single { PlaybackOutboxRepositoryImpl(get(), get()) }
    single<PlaybackOutboxRepository> { get<PlaybackOutboxRepositoryImpl>() }
    single<PlaybackOutboxIntentReads> { get<PlaybackOutboxRepositoryImpl>() }
    single<PlaybackOutboxAttemptWrites> { get<PlaybackOutboxRepositoryImpl>() }

    single { SmartPlaylistRepository(get(), get()) }

    single { MoodPlaylistRepository(get(), get(), get()) }

    single {
        RandomPickerControllerImpl(
            libraryApiClient = get(),
            collectionApiClient = get(),
            playlistApiClient = get(),
            playlistEntriesApiClient = get(),
            libraryStore = get(),
        )
    }
    single<RandomPickerController> { get<RandomPickerControllerImpl>() }

    // The byte-cap rule previously built by DataModule.provideStoragePolicy —
    // same stores, same DAO-backed suspend aggregate.
    single {
        StoragePolicy(
            networkOfflineStore = get(),
            downloadsStore = get(),
            currentBytesProvider = { get<DownloadDao>().getTotalDownloadedBytes() },
        )
    }
}

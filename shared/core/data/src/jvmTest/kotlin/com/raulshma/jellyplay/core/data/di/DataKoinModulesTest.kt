package com.raulshma.jellyplay.core.data.di

import com.raulshma.jellyplay.core.data.catalogue.EpisodeCatalogue
import com.raulshma.jellyplay.core.data.download.DownloadIntake
import com.raulshma.jellyplay.core.data.network.NetworkMonitor
import com.raulshma.jellyplay.core.data.network.OkHttpConfigProviderImpl
import com.raulshma.jellyplay.core.data.offline.OfflineModeManager
import com.raulshma.jellyplay.core.data.repository.ArrReleaseOperations
import com.raulshma.jellyplay.core.data.repository.ArrRepository
import com.raulshma.jellyplay.core.data.repository.SonarrSeriesOperations
import com.raulshma.jellyplay.core.data.repository.AdminRepository
import com.raulshma.jellyplay.core.data.repository.AdminStatisticsRepository
import com.raulshma.jellyplay.core.data.repository.AuthRepository
import com.raulshma.jellyplay.core.data.repository.DownloadEnqueueCoordinator
import com.raulshma.jellyplay.core.data.repository.DownloadRepository
import com.raulshma.jellyplay.core.data.repository.SeriesDownloadPolicyStore
import com.raulshma.jellyplay.core.data.repository.DownloadStorageLayoutContract
import com.raulshma.jellyplay.core.data.repository.HomeFeed
import com.raulshma.jellyplay.core.data.repository.LibraryFeed
import com.raulshma.jellyplay.core.data.repository.LyricsRepository
import com.raulshma.jellyplay.core.data.repository.LyricsRepositoryImpl
import com.raulshma.jellyplay.core.data.repository.LocalStreamProbe
import com.raulshma.jellyplay.core.data.repository.MediaDetailProvider
import com.raulshma.jellyplay.core.data.repository.MediaRepositoryImpl
import com.raulshma.jellyplay.core.data.repository.MediaRepositoryAccess
import com.raulshma.jellyplay.core.data.repository.MediaRepositoryCacheInvalidation
import com.raulshma.jellyplay.core.data.repository.MusicCatalogue
import com.raulshma.jellyplay.core.data.repository.PhotoFolderReads
import com.raulshma.jellyplay.core.data.repository.SeerrAuthenticator
import com.raulshma.jellyplay.core.data.repository.SeerrIssueTracker
import com.raulshma.jellyplay.core.data.repository.SeerrRequestLifecycle
import com.raulshma.jellyplay.core.data.repository.SeerrRequestSupport
import com.raulshma.jellyplay.core.data.repository.SeerrServiceDirectory
import com.raulshma.jellyplay.core.data.repository.UserDataWriteOperations
import com.raulshma.jellyplay.core.data.repository.OfflineDownloadWriter
import com.raulshma.jellyplay.core.data.repository.OfflineDownloadWriterCore
import com.raulshma.jellyplay.core.data.repository.OfflineFirstItemResolver
import com.raulshma.jellyplay.core.data.repository.OfflinePlaybackFacade
import com.raulshma.jellyplay.core.data.repository.OfflineRepository
import com.raulshma.jellyplay.core.data.repository.PlaybackRepository
import com.raulshma.jellyplay.core.data.repository.PluginAdminRepository
import com.raulshma.jellyplay.core.data.repository.PlayedStateSync
import com.raulshma.jellyplay.core.data.repository.RealtimeConnection
import com.raulshma.jellyplay.core.data.repository.SeerrRepository
import com.raulshma.jellyplay.core.data.repository.SelfSignedTrustRepository
import com.raulshma.jellyplay.core.data.repository.StoragePolicy
import com.raulshma.jellyplay.core.data.repository.UnifiedMediaDetailProviderImpl
import com.raulshma.jellyplay.core.data.repository.UserDataChanges
import com.raulshma.jellyplay.core.data.repository.CollectionOperations
import com.raulshma.jellyplay.core.data.repository.DetailFeed
import com.raulshma.jellyplay.core.data.repository.UserDataMutator
import com.raulshma.jellyplay.core.data.search.MediaSearchEngine
import com.raulshma.jellyplay.core.data.seerr.ArrDownloadHistoryReader
import com.raulshma.jellyplay.core.data.seerr.SeerrProcessingBoardLoader
import com.raulshma.jellyplay.core.data.seerr.SeerrQuotaReader
import com.raulshma.jellyplay.core.data.seerr.SeerrRequestApprover
import com.raulshma.jellyplay.core.data.session.HomeSession
import com.raulshma.jellyplay.core.data.session.SessionCacheRegistry
import com.raulshma.jellyplay.core.data.syncplay.SyncPlayManager
import com.raulshma.jellyplay.core.data.util.DownloadDelegate
import com.raulshma.jellyplay.core.data.util.ArtworkUrls
import com.raulshma.jellyplay.core.data.util.ImageUrlProvider
import com.raulshma.jellyplay.core.model.TimeSource
import com.raulshma.jellyplay.core.data.widget.ContinueWatchingBroadcaster
import com.raulshma.jellyplay.core.data.widget.LibrarySyncHook
import com.raulshma.jellyplay.core.data.worker.AutoDownloadScheduler
import com.raulshma.jellyplay.core.data.worker.DesktopAutoDownloadScheduler
import com.raulshma.jellyplay.core.data.worker.DesktopDownloadManager
import com.raulshma.jellyplay.core.data.worker.PlaybackSyncScheduler
import com.raulshma.jellyplay.core.data.worker.TvWatchNextScheduler
import com.raulshma.jellyplay.core.database.JellyPlayDatabase
import com.raulshma.jellyplay.core.database.di.databaseDaosModule
import com.raulshma.jellyplay.core.database.di.desktopDatabaseModule
import com.raulshma.jellyplay.core.datastore.di.datastoreCommonModule
import com.raulshma.jellyplay.core.datastore.di.desktopDatastoreModule
import com.raulshma.jellyplay.core.model.subtitle.SubtitleProviderKind
import com.raulshma.jellyplay.core.network.config.OkHttpConfigProvider
import com.raulshma.jellyplay.core.network.di.desktopNetworkModule
import com.raulshma.jellyplay.core.network.di.networkJvmModule
import com.raulshma.jellyplay.core.network.subtitle.SubtitleProvider
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import okio.Path.Companion.toPath
import org.koin.core.Koin
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin

/**
 * Smoke test for the C4 part-2 data construction owner: loads the full
 * desktop graph (datastore + database + network + data, common plus desktop
 * platform picks) and resolves the shapes downstream consumers depend on — the
 * repository facades, the OkHttpConfigProvider whose definition moved here
 * from the app composition root (DI-finalize stage), the shared-single alias
 * contracts, the session / syncplay cluster, and the subtitle-provider map
 * flipped from @IntoMap.
 *
 * DownloadRepository (and with the V3 downloads conveyor, the whole download
 * engine — delegate, transfer machinery, in-process manager, auto-download
 * loop) IS resolved since the conveyor moved it into this module; the
 * MediaRepository edge was a documented throwing-lazy on desktop until the
 *  cluster flip made it real.
 *
 * The MediaRepository cluster flip moved the last Hilt-owned cluster
 * here — MediaRepository(+ its PlayedStateSync / cache-invalidation /
 * LyricsRepository views), UserDataMutator, MediaSearchEngine,
 * OfflineFirstItemResolver and OfflinePlaybackFacade all resolve on desktop.
 * MediaDetailProvider was the one holdout until the playback flips moved
 * PlaybackSourceResolverImpl into this module Uri-free (`File.toURI()`), so
 * the provider and its concrete impl resolve on desktop too.
 *
 * The admin flip followed: AdminRepository and
 * AdminStatisticsRepository (label seam satisfied by the desktop
 * English-literals actual) resolve on desktop too — the desktop settings +
 * admin nav sections ride on that.
 */
class DataKoinModulesTest {

    @Test
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    fun fullDesktopGraphResolvesDataSingles() {
        // SyncPlayPlaybackCore constructs its scope on Dispatchers.Main.immediate;
        // plain JVM has no Main dispatcher module, so stand one up for the
        // test (nothing launches on it — construction only).
        Dispatchers.setMain(StandardTestDispatcher())
        val dataDir = createTempDirectory("jellyplay-data-test-data").toString().toPath()
        val dbDir = createTempDirectory("jellyplay-data-test-db")
        val dbPath = dbDir.resolve("jellyplay.db").toString().toPath()
        val configDir = createTempDirectory("jellyplay-data-test-config").toString().toPath()
        val app = startKoin {
            modules(
                datastoreCommonModule,
                desktopDatastoreModule(dataDir),
                databaseDaosModule,
                desktopDatabaseModule(dbPath),
                networkJvmModule,
                desktopNetworkModule(configDir),
                dataJvmModule,
                desktopDataModule(dbDir),
            )
        }
        val database = app.koin.get<JellyPlayDatabase>()
        try {
            val koin = app.koin

            // The definition relocated from the app's appNetworkConfigModule:
            // networkJvmModule's base OkHttpClient resolves it cross-module.
            val configProvider = koin.get<OkHttpConfigProvider>()
            assertTrue(configProvider is OkHttpConfigProviderImpl)

            // Repository facades resolve to the shared AuthRepositoryImpl
            // single: the RealtimeConnection alias is the same socket, not a
            // second connection (the legacy bindRealtimeConnection @Binds).
            val auth = koin.get<AuthRepository>()
            assertTrue(
                koin.get<RealtimeConnection>() === auth,
                "RealtimeConnection must alias the AuthRepository single (one socket, not two)",
            )

            // Representative set across the moved cluster — each resolution
            // walks the full ctor graph (DAOs, stores, API clients, scope).
            assertResolves<PlaybackRepository>(koin)
            assertResolves<com.raulshma.jellyplay.core.data.local.LocalLibraryRepository>(koin)
            assertResolves<com.raulshma.jellyplay.core.data.local.LocalPageMetricsRepository>(koin)
            assertResolves<com.raulshma.jellyplay.core.data.local.ReadingStatsRepository>(koin)
            assertResolves<com.raulshma.jellyplay.core.data.local.LocalLibraryScanner>(koin)
            assertResolves<com.raulshma.jellyplay.core.data.playback.PlaybackIdentity>(koin)
            assertResolves<OfflineRepository>(koin)
            assertResolves<SeerrRepository>(koin)
            assertResolves<ArrRepository>(koin)
            // The Manage-Series Sonarr series-management seam must resolve to
            // the SAME ArrRepositoryImpl single as the aggregate — one impl,
            // two seams (the RealtimeConnection alias precedent).
            assertTrue(
                koin.get<SonarrSeriesOperations>() === koin.get<ArrRepository>(),
                "SonarrSeriesOperations must alias the ArrRepositoryImpl single (one impl, two seams)",
            )
            // The release sheet's search & grab seam — same alias contract
            // (one impl, three seams over the ArrRepositoryImpl single).
            assertTrue(
                koin.get<ArrReleaseOperations>() === koin.get<ArrRepository>(),
                "ArrReleaseOperations must alias the ArrRepositoryImpl single (one impl, three seams)",
            )
            // The family seams of the two widest repository impls follow the
            // same alias contract: the media repository's music-catalogue /
            // user-data-write / home-feed / user-data-change / browse /
            // detail / collection families (every member of the former
            // MediaRepository union — the union itself is gone), and
            // SeerrRepository's service-directory / request-lifecycle / auth
            // families — each resolves to the SAME impl single, never a
            // second repository instance.
            val mediaImpl = koin.get<MediaRepositoryImpl>()
            assertTrue(
                koin.get<MusicCatalogue>() === mediaImpl,
                "MusicCatalogue must alias the MediaRepositoryImpl single (one impl, two seams)",
            )
            assertTrue(
                koin.get<UserDataWriteOperations>() === mediaImpl,
                "UserDataWriteOperations must alias the MediaRepositoryImpl single (one impl, two seams)",
            )
            assertTrue(
                koin.get<HomeFeed>() === mediaImpl,
                "HomeFeed must alias the MediaRepositoryImpl single (one impl, two seams)",
            )
            assertTrue(
                koin.get<LibraryFeed>() === mediaImpl,
                "LibraryFeed must alias the MediaRepositoryImpl single (one impl, two seams)",
            )
            assertTrue(
                koin.get<UserDataChanges>() === mediaImpl,
                "UserDataChanges must alias the MediaRepositoryImpl single (one impl, two seams)",
            )
            assertTrue(
                koin.get<DetailFeed>() === mediaImpl,
                "DetailFeed must alias the MediaRepositoryImpl single (one impl, two seams)",
            )
            assertTrue(
                koin.get<CollectionOperations>() === mediaImpl,
                "CollectionOperations must alias the MediaRepositoryImpl single (one impl, two seams)",
            )
            assertTrue(
                koin.get<PhotoFolderReads>() === mediaImpl,
                "PhotoFolderReads must alias the MediaRepositoryImpl single (one impl, two seams)",
            )
            assertTrue(
                koin.get<SeerrServiceDirectory>() === koin.get<SeerrRepository>(),
                "SeerrServiceDirectory must alias the SeerrRepositoryImpl single (one impl, two seams)",
            )
            assertTrue(
                koin.get<SeerrRequestLifecycle>() === koin.get<SeerrRepository>(),
                "SeerrRequestLifecycle must alias the SeerrRepositoryImpl single (one impl, two seams)",
            )
            assertTrue(
                koin.get<SeerrAuthenticator>() === koin.get<SeerrRepository>(),
                "SeerrAuthenticator must alias the SeerrRepositoryImpl single (one impl, two seams)",
            )
            // The issue and request-support families — the same alias contract
            // (the Issues tab, the quota chip and the batch collection request
            // all ride the one repository single).
            assertTrue(
                koin.get<SeerrIssueTracker>() === koin.get<SeerrRepository>(),
                "SeerrIssueTracker must alias the SeerrRepositoryImpl single (one impl, two seams)",
            )
            assertTrue(
                koin.get<SeerrRequestSupport>() === koin.get<SeerrRepository>(),
                "SeerrRequestSupport must alias the SeerrRepositoryImpl single (one impl, two seams)",
            )
            // The Processing split, the quota read, the merged *arr history and
            // edit-before-approve resolve over that single + the *arr pair.
            assertResolves<SeerrProcessingBoardLoader>(koin)
            assertResolves<SeerrQuotaReader>(koin)
            assertResolves<ArrDownloadHistoryReader>(koin)
            assertResolves<SeerrRequestApprover>(koin)
            // The home cache-maintenance port resolves to the dedicated
            // HomeSectionsCachePortAdapter (the family split's small adapter
            // over the engine + fetcher) — the write/roll paths' verb seam,
            // resolved from the network module over the same engine single.
            assertResolves<com.raulshma.jellyplay.core.network.library.HomeSectionsCachePort>(koin)
            assertResolves<StoragePolicy>(koin)
            assertResolves<TimeSource>(koin)
            assertResolves<HomeSession>(koin)
            assertResolves<SessionCacheRegistry>(koin)
            assertResolves<SyncPlayManager>(koin)
            assertResolves<EpisodeCatalogue>(koin)
            // The auth-cluster narrow seam the Server Management screen's
            // trust toggle resolves (stateless impl single — no ctor graph).
            assertResolves<SelfSignedTrustRepository>(koin)
            // The login avatar strip's anonymous public-user directory — the
            // same narrow-collaborator route, over AuthApiClient.
            assertResolves<com.raulshma.jellyplay.core.data.repository.PublicUserDirectory>(koin)
            // The certificate half of the same screen: delegates to the
            // ClientCertificateFacade single the desktop network module binds.
            assertResolves<com.raulshma.jellyplay.core.data.repository.ClientCertificateRepository>(koin)

            // The @IntoMap subtitle fan-out flipped to Koin: same two keys the
            // legacy SubtitleProviderModule built, values wrapped resilient.
            val subtitleMap = koin.get<Map<SubtitleProviderKind, SubtitleProvider>>()
            assertEquals(
                setOf(SubtitleProviderKind.WYZIE, SubtitleProviderKind.OPENSUBTITLES),
                subtitleMap.keys,
            )

            // Platform picks exist on desktop too — every type dataJvmModule
            // consumes via get() has a desktopDataModule counterpart.
            assertResolves<NetworkMonitor>(koin)
            assertResolves<OfflineModeManager>(koin)
            assertResolves<ImageUrlProvider>(koin)
            assertResolves<ArtworkUrls>(koin)
            assertResolves<LocalStreamProbe>(koin)

            // V3 downloads conveyor: the download engine resolves on desktop —
            // the repository single (seams satisfied by desktopDataModule's
            // actuals), the per-item delegate, and the in-process
            // manager/scheduler behind the enqueue-coordinator seam. The
            // OfflineDownloadWriter view is the standalone writer core single
            // (the artifact-write cluster extracted out of the repository),
            // NOT the repository — DownloadRepository no longer extends the
            // port and forwards nothing, so the graph is a straight line
            // with no construction cycle. The
            // MediaRepositoryAccess desktop def is REAL since the
            // downloads-cluster flip (DesktopDownloadsSeamsKoinModule owns
            // it now) — constructed eagerly here (cheap), only invoked on
            // the series paths.
            val repository = koin.get<DownloadRepository>()
            val writer = koin.get<OfflineDownloadWriter>()
            assertTrue(
                writer is OfflineDownloadWriterCore,
                "OfflineDownloadWriter must resolve to the extracted OfflineDownloadWriterCore single",
            )
            assertTrue(
                writer::class == OfflineDownloadWriterCore::class,
                "OfflineDownloadWriter must not alias the DownloadRepository single anymore (standalone writer)",
            )
            assertResolves<DownloadRepository>(koin)
            assertResolves<SeriesDownloadPolicyStore>(koin)
            assertResolves<DownloadDelegate>(koin)
            assertResolves<DownloadEnqueueCoordinator>(koin)
            assertResolves<DownloadIntake>(koin)
            assertResolves<DownloadStorageLayoutContract>(koin)
            assertResolves<MediaRepositoryAccess>(koin)
            assertResolves<DesktopDownloadManager>(koin)
            assertResolves<DesktopAutoDownloadScheduler>(koin)
            assertResolves<AutoDownloadScheduler>(koin)

            // ── Home conveyor desktop actuals ────────────────────
            // The four WorkManager/widget-backed HomeViewModel ctor deps are
            // honest no-ops on desktop (see desktopDataModule); assert each
            // resolves so the desktop home wiring never rides on a missing
            // definition again.
            assertResolves<PlaybackSyncScheduler>(koin)
            assertResolves<TvWatchNextScheduler>(koin)
            assertResolves<ContinueWatchingBroadcaster>(koin)
            assertResolves<LibrarySyncHook>(koin)

            // MediaRepository cluster: Koin-owned on both platforms.
            // MediaDetailProvider and its concrete impl resolve through
            // PlaybackSourceResolverImpl, which lives in dataJvmModule
            // (Uri-free).
            assertTrue(
                koin.get<MediaRepositoryCacheInvalidation>() === mediaImpl,
                "MediaRepositoryCacheInvalidation must alias the MediaRepositoryImpl single (one cache set, not two)",
            )
            assertTrue(
                koin.get<LyricsRepository>() is LyricsRepositoryImpl,
                "LyricsRepository resolves to the extracted lyrics engine (no longer a MediaRepository view)",
            )
            assertResolves<PlayedStateSync>(koin)
            assertResolves<UserDataMutator>(koin)
            assertResolves<MediaSearchEngine>(koin)
            assertResolves<OfflineFirstItemResolver>(koin)
            assertResolves<OfflinePlaybackFacade>(koin)
            assertResolves<com.raulshma.jellyplay.core.data.playback.AudioLyricsManager>(koin)
            assertResolves<MediaDetailProvider>(koin)
            assertResolves<UnifiedMediaDetailProviderImpl>(koin)

            // ── Admin flip ──────────────────────────────────────
            // Both admin repositories resolve on desktop: every ctor dep is
            // Koin-native (API client/engine + realtime channels from
            // networkJvmModule, DAOs from databaseDaosModule, Json from
            // networkJvmModule, application scope from DatastoreQualifiers,
            // and the label seam's desktop actual — English literals — from
            // desktopDataModule).
            assertResolves<AdminRepository>(koin)
            assertResolves<AdminStatisticsRepository>(koin)
            assertResolves<PluginAdminRepository>(koin)

            // ── Companion-plugin bookmark sync ───────────────────
            // The reader-marks sync binding shares the BookBookmarkDao single
            // and its ctor deps cross this aggregate (api client from
            // networkJvmModule, status store from dataSessionPlaybackModule).
            assertResolves<com.raulshma.jellyplay.core.data.repository.BookmarksSyncRepository>(koin)

            // ── AppUpdate split ──────────────────────────────────
            // NOT asserted anymore: core:data's desktop data module ships no
            // update family. The desktop AppUpdateRepository definition is
            // apps/desktop's desktopAppUpdateModule — the installed version
            // it compares against (desktop-build.properties) is a
            // desktop-shell input core:data cannot see
            // (docs/adr/desktop-auto-update.md). The shared seams it
            // consumes (GitHubReleasesApi via WhatsNewRepository below, the
            // qualified download HTTP client, TimeSource) still resolve in
            // this graph.

            // ── What's-New family module ────────────────────────
            // The release-notes feed repository: GitHubReleasesApi from
            // networkJvmModule (same source as the update check),
            // ExperimentalStore from datastoreCommonModule, and the shared
            // application scope.
            assertResolves<com.raulshma.jellyplay.core.data.whatsnew.WhatsNewRepository>(koin)

            // ── batch-2 settings-backup slice sources ────────────
            // The four ExternalBackupSlice impls (integrations / itemprefs /
            // playlists / widget) resolve as a set from
            // dataSettingsBackupSlicesModule, and the UserPreferencesStore
            // single (datastoreCommonModule) folds them in via getAll — the
            // core:data → core:datastore backup crossing, verified end to end
            // in the production graph shape.
            assertEquals(
                4,
                koin.getAll<com.raulshma.jellyplay.core.datastore.settings.ExternalBackupSlice>().size,
                "the four backup slice sources must resolve as one set",
            )
            assertResolves<com.raulshma.jellyplay.core.datastore.UserPreferencesStore>(koin)

            // ── Companion-plugin sync adapters ──────────────────
            // The nine ProfileSyncAdapter registrations multi-bind their
            // commonMain interface (dataProfileSyncModule), and the sync
            // engine consumes them sorted by the engine's REGISTRATION_ORDER
            // (Koin's `getAll` on secondary binds returns them in
            // index-allocation order, not declaration order — the engine
            // sorts, the DI comment records why). Pinned through the REAL
            // definition — ProfileSyncRepository.activeNamespaces IS the
            // cycle's adapter order and the settings screen's namespace row
            // order; each resolution also walks the adapter's full ctor
            // graph (Room DAOs + the shared user-prefs mirror store).
            val adapterNamespaces = koin
                .getAll<com.raulshma.jellyplay.core.data.repository.ProfileSyncAdapter>()
                .map { it.namespace }
            assertEquals(
                9,
                adapterNamespaces.size,
                "exactly nine sync adapters must multi-bind",
            )
            assertEquals(
                adapterNamespaces.distinct().sorted(),
                adapterNamespaces.sorted(),
                "each namespace binds exactly once",
            )
            assertEquals(
                com.raulshma.jellyplay.core.data.repository.ProfileSyncRepository.REGISTRATION_ORDER,
                koin.get<com.raulshma.jellyplay.core.data.repository.ProfileSyncRepository>()
                    .activeNamespaces,
                "the sync cycle must run the adapters in the engine's registration order",
            )
        } finally {
            database.close()
            stopKoin()
            Dispatchers.resetMain()
            dataDir.toFile().deleteRecursively()
            dbDir.toFile().deleteRecursively()
            configDir.toFile().deleteRecursively()
        }
    }

    private inline fun <reified T : Any> assertResolves(koin: Koin) {
        assertTrue(koin.get<T>() is T, "Koin could not resolve ${T::class.simpleName}")
    }
}

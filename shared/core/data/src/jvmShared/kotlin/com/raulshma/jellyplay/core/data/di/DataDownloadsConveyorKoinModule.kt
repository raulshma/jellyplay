package com.raulshma.jellyplay.core.data.di

import com.raulshma.jellyplay.core.data.download.ArrAutoArmSync
import com.raulshma.jellyplay.core.data.download.BatchDownloadCore
import com.raulshma.jellyplay.core.data.download.DownloadIntake
import com.raulshma.jellyplay.core.data.download.MediaDownloadActions
import com.raulshma.jellyplay.core.data.download.PlaylistDownloadCore
import com.raulshma.jellyplay.core.data.download.QuickDownloadActions
import com.raulshma.jellyplay.core.data.repository.DownloadEnqueueCoordinator
import com.raulshma.jellyplay.core.data.repository.DownloadProgressNotifier
import com.raulshma.jellyplay.core.data.repository.DownloadRecoveryCore
import com.raulshma.jellyplay.core.data.repository.DownloadRecoveryPort
import com.raulshma.jellyplay.core.data.repository.DownloadRepository
import com.raulshma.jellyplay.core.data.repository.DownloadRepositoryImpl
import com.raulshma.jellyplay.core.data.repository.SeriesDownloadPolicyCore
import com.raulshma.jellyplay.core.data.repository.SeriesDownloadPolicyStore
import com.raulshma.jellyplay.core.data.repository.DownloadStorageLayoutContract
import com.raulshma.jellyplay.core.data.repository.MediaRepositoryAccess
import com.raulshma.jellyplay.core.data.repository.OfflineDownloadWriter
import com.raulshma.jellyplay.core.data.repository.OfflineDownloadWriterCore
import com.raulshma.jellyplay.core.data.repository.OfflineImagePreloader
import com.raulshma.jellyplay.core.data.repository.OfflinePlaylistEntries
import com.raulshma.jellyplay.core.data.repository.OfflinePlaylistStore
import com.raulshma.jellyplay.core.data.util.DownloadDelegate
import com.raulshma.jellyplay.core.data.worker.DownloadSummarySurface
import com.raulshma.jellyplay.core.datastore.di.DatastoreQualifiers
import com.raulshma.jellyplay.core.database.dao.DownloadDao
import org.koin.core.module.Module
import org.koin.dsl.module

/**
 * The V3 downloads-conveyor family of the dataJvmModule split (C4-part-2
 * notes, fifth conveyor item — see [dataJvmModule] for the
 * construction-owner rules): the portable download engine and its
 * quick-action delegates. Binding bodies moved verbatim from the pre-split
 * single-module layout.
 */
internal val dataDownloadsConveyorModule: Module = module {
    // ── V3 downloads conveyor: the portable download engine ────────────────
    // DownloadRepositoryImpl moved from the legacy :core:data shim with its
    // Android surfaces behind seams: enqueue/cancel → DownloadEnqueueCoordinator
    // (Android: WorkManager DownloadEnqueuer via androidDownloadsSeamsModule;
    // desktop: the in-process DesktopDownloadManager),
    // storage layout → DownloadStorageLayoutContract (Android: Context/StatFs
    // impl via androidDownloadsSeamsModule; desktop: appdata-based impl in
    // desktopDataModule),
    // notification summary + Coil preloading → platform no-op-able fun
    // interfaces, and MediaRepository behind the deferred MediaRepositoryAccess
    // (both platform defs forward to this module's own MediaRepositoryImpl
    // single since the cluster flip — Android in androidDataModule,
    // desktop in desktopDataModule). Consumers (PlayedStateSyncImpl,
    // OfflinePlaybackFacade, AudioLibraryBrowser, workers, feature modules)
    // resolve this single from Koin directly.
    //
    // The artifact-write half lives in the OfflineDownloadWriterCore
    // single below — over its own DAOs and seams with NO back-reference to
    // the repository — so the graph is a straight line (writer → delegate →
    // repo, writer → repo) and the repository's former Lazy<DownloadDelegate>
    // deferral is gone.
    //
    // The series-policy leaf is bound first in spirit: the writer and the
    // repository both ride this one core instance — the writer for its
    // implicit-arm funnel, the repository for its internal un-arm call —
    // and the SeriesDownloadPolicyStore surface binds it directly, so no
    // repository forwarding shell remains. The core depends only on DAOs,
    // the database and the clock, so injecting it into the writer stays
    // cycle-free (never the store interface over the repository).
    single {
        SeriesDownloadPolicyCore(
            downloadPolicyDao = get(),
            downloadDao = get(),
            database = get(),
            timeSource = get(),
        )
    }
    single<SeriesDownloadPolicyStore> { get<SeriesDownloadPolicyCore>() }

    single {
        OfflineDownloadWriterCore(
            downloadDao = get(),
            offlineMediaDao = get(),
            playbackStateDao = get(),
            syncBaselineDao = get(),
            policyCore = get<SeriesDownloadPolicyCore>(),
            database = get(),
            downloadsStore = get(),
            storagePolicy = get(),
            storageLayout = get<DownloadStorageLayoutContract>(),
            syncComparator = get(),
            downloadEnqueuer = get<DownloadEnqueueCoordinator>(),
            imagePreloader = get<OfflineImagePreloader>(),
            playbackRepository = get(),
            imageUrlProvider = get(),
            playbackIdentity = get(),
            httpClient = get(),
            json = get(),
            timeSource = get(),
            mediaRepository = get<MediaRepositoryAccess>(),
        )
    }

    // The narrow write surface DownloadDelegate depends on — the former
    // bindOfflineDownloadWriter @Binds. No longer an alias of the repository:
    // the standalone writer core IS the implementation, and DownloadRepository
    // no longer extends this port, so nothing forwards to it from there.
    single<OfflineDownloadWriter> { get<OfflineDownloadWriterCore>() }

    // Per-item download recipe (prepare + execute + artifact bundle). The
    // writer edge resolves to the writer-core single above; no construction
    // cycle remains, so the repository receives the delegate eagerly.
    single {
        DownloadDelegate(
            writer = get<OfflineDownloadWriterCore>(),
            playbackRepository = get(),
            imageUrlProvider = get(),
        )
    }

    // The shared multi-item enqueue fan-out (series batch, playlist batch):
    // a leaf over the delegate, the deferred detail seam, the downloads
    // store, and the storage policy. ONE single on purpose — its permit set
    // is per instance, so overlapping batches share the same width instead
    // of doubling it. It resolves MediaRepositoryAccess (not DetailFeed) so
    // the DownloadRepository ↔ MediaRepository construction cycle stays
    // broken.
    single {
        val mediaRepository = get<MediaRepositoryAccess>()
        BatchDownloadCore(
            resolveDetail = { itemId -> mediaRepository().getMediaDetail(itemId, force = false).getOrNull() },
            delegate = get(),
            downloadsStore = get(),
            storagePolicy = get(),
        )
    }

    // The offline playlist's saved entry list: the OfflinePlaylistEntries seam
    // the detail screen reads a downloaded playlist through, and the table's
    // one write edge (replaceAll) for the playlist batch below.
    single { OfflinePlaylistStore(entryDao = get()) }
    single<OfflinePlaylistEntries> { get<OfflinePlaylistStore>() }

    // The playlist batch verb behind DownloadIntake.startPlaylist. A leaf over
    // the fan-out single above, the playlist entries reader, the deferred
    // detail seam (MediaRepositoryAccess, for the playlist's own row — same
    // cycle-breaker as the fan-out), the writer core's metadata write, and the
    // saved-entry store.
    single {
        PlaylistDownloadCore(
            playlistEntriesReader = get(),
            mediaRepository = get(),
            imageUrlProvider = get(),
            writer = get(),
            offlinePlaylistStore = get(),
            downloadBatch = get(),
        )
    }

    single {
        DownloadRepositoryImpl(
            downloadDao = get(),
            offlineMediaDao = get(),
            playbackStateDao = get(),
            syncBaselineDao = get(),
            database = get(),
            mediaRepository = get<MediaRepositoryAccess>(),
            episodeCatalogue = get(),
            imageUrlProvider = get(),
            downloadsStore = get(),
            storagePolicy = get(),
            downloadEnqueuer = get<DownloadEnqueueCoordinator>(),
            timeSource = get(),
            writer = get(),
            downloadDelegate = get(),
            downloadBatch = get(),
            policyCore = get<SeriesDownloadPolicyCore>(),
        )
    }
    single<DownloadRepository> { get<DownloadRepositoryImpl>() }

    // The arr auto-arm stage (gh-225 follow-up) the auto-download check runs
    // between its retention sweep and universe derivation. A leaf over the
    // graph's existing seams: dataSeerrArrModule's ArrRepository, the network
    // SonarrApiClient/MediaInfoApiClient/AuthApiClient singles, and the
    // policy-store binding above. No MediaRepositoryAccess edge: the
    // stage's match index builds from the enumeration rows themselves
    // (getItemsWithUserData projects ProviderIds), so there is no DetailFeed
    // read — and no construction cycle with MediaRepositoryImpl to defer.
    single {
        ArrAutoArmSync(
            arrRepository = get(),
            sonarrApiClient = get(),
            policyStore = get<SeriesDownloadPolicyStore>(),
            authApiClient = get(),
            mediaInfoApiClient = get(),
        )
    }

    // The download summary surface (glossary: Download summary surface) — ONE
    // collector over the in-flight count flow, posting through the
    // DownloadProgressNotifier port on transitions only. LAZY on purpose: the
    // registration here would otherwise resolve DownloadDao → open Room and
    // start the invalidation tracker on the main thread inside startKoin. The
    // shells' background prewarm groups call the idempotent start() (desktop
    // DesktopStartup's Dispatchers.Default block, Android AppStartupPrewarms'
    // background-scheduler group); the summary tracks the pipeline whether or
    // not anything resolves the surface (download lifecycles span screens and
    // workers); the application scope is the MediaDownloadActions precedent
    // for a process-lifetime coroutine home.
    single {
        DownloadSummarySurface(
            inFlightCount = get<DownloadDao>().getInFlightDownloadCountFlow(),
            notifier = get<DownloadProgressNotifier>(),
            scope = get(DatastoreQualifiers.applicationScope),
        )
    }

    // The unified quick-action download/remove delegate every host surface
    // shares (library, favorites, search, detail rows). Koin-owned
    // construction per the jvmShared convention (see MediaDownloadActions'
    // kdoc): the scope is the DatastoreQualifiers application scope,
    // DownloadRepository/OfflineRepository are this module's own singles, and
    // DownloadIntake resolves from the platform data modules (Android:
    // AndroidCoreDataKoinModule's DownloadIntakeImpl; desktop:
    // desktopDataModule's DesktopDownloadIntake). The DownloadOutcomeMessenger
    // binding is platform-owned too — androidAppInteropAdaptersModule bridges
    // it to core/ui's UserMessageBus on Android, desktopDataModule provides a
    // desktop definition — because core/data must not depend on core/ui.
    single {
        MediaDownloadActions(
            scope = get(DatastoreQualifiers.applicationScope),
            downloadRepository = get<DownloadRepository>(),
            downloadIntake = get<DownloadIntake>(),
            offlineRepository = get(),
            messenger = get(),
            offlinePlaylistEntries = get(),
        )
    }

    // The quick-download seam the library/favorites/studio/search hosts
    // inject. Since the promoted-interface pass its JVM actual IS the
    // MediaDownloadActions single (the class implements QuickDownloadActions
    // directly — the DownloadIntake precedent, no verbatim-forward adapter).
    single<QuickDownloadActions> { get<MediaDownloadActions>() }

    // The cold-start row-state recovery policy moved here from the app
    // module's DownloadRecoveryInitializer (which injected DownloadDao
    // directly — the one non-test DAO consumer above core:data). The app's
    // startup shell now resolves this port and only fires recover(); the
    // three passes' bodies are verbatim. The enqueue edge goes through the
    // coordinator seam like every other engine collaborator: Android's
    // actual (DownloadEnqueuer) bypasses the schedule/network gate for
    // recovered rows; desktop's default delegates to the plain kick. Desktop
    // does not invoke the port — its DesktopDownloadManager.start() keeps
    // its own narrower cold-start recovery — so the definition is inert
    // there (Koin definitions are lazy).
    single<DownloadRecoveryPort> {
        DownloadRecoveryCore(
            downloadDao = get(),
            downloadEnqueuer = get<DownloadEnqueueCoordinator>(),
        )
    }
}

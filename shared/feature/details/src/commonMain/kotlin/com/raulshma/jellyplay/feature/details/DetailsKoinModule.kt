package com.raulshma.jellyplay.feature.details

import com.raulshma.jellyplay.core.data.repository.ArrRepository
import com.raulshma.jellyplay.core.data.repository.DetailFeed
import com.raulshma.jellyplay.core.data.repository.PlaybackRepository
import com.raulshma.jellyplay.core.data.repository.SeerrRepository
import com.raulshma.jellyplay.core.data.repository.UserDataMutator
import com.raulshma.jellyplay.core.data.repository.MediaDetailProvider
import com.raulshma.jellyplay.core.data.repository.OfflineRepository
import com.raulshma.jellyplay.core.data.seerr.SeerrRequestDelegate
import com.raulshma.jellyplay.core.data.util.ImageUrlProvider
import com.raulshma.jellyplay.core.datastore.SeerrPreferencesStore
import com.raulshma.jellyplay.core.datastore.settings.PreferenceProjections
import org.koin.compose.viewmodel.dsl.viewModel
import org.koin.core.module.Module
import org.koin.dsl.module

/**
 * Koin module for the details feature (V3/ conveyor move; one
 * framework per type — every Hilt annotation was stripped at the move).
 *
 * Everything whose dependency closure reaches the
 * jvmShared halves of core:data (AudioQueueFacade, DownloadIntake,
 * OfflineSyncManager, SyncPlayManager — Room/downloads/sync) moved OUT of
 * commonMain together with [DetailViewModel] and its action-factory bundle;
 * those defs now live in the per-platform registration modules
 * (`androidDetailsModule(context)` in androidMain /
 * `desktopDetailsPlatformModule(dataDir)` in jvmMain — the
 * player-video androidPlayerVideoModule/desktopPlayerVideoModule precedent).
 * This common module holds exactly the defs whose closure stays common-side.
 *
 * Data-layer ctor deps resolve from the shared core graph on BOTH platforms
 * (dataJvmModule + datastoreCommonModule); the platform seams are registered
 * per platform:
 * - Android: `androidDetailsModule(context)` (storage probe + the jvm-only
 *   VM/factory defs) + the app composition root's Koin seam adapter for
 *   [DetailThemeMusic] (androidAppInteropAdapters module, over the core-data
 *   Koin single).
 * - Desktop: `desktopDetailsPlatformModule(dataDir)` (no-op theme music +
 *   appdata storage probe + the same jvm-only VM/factory defs) — the desktop
 *   registration is fully live: DesktopAppRoot wires detailsSection behind
 *   every shared screen that pushes a detail route.
 */
val detailsModule: Module = module {
    single<DetailStrings> { detailStrings() }
    single { DetailStores(get(), get(), get(), get(), get(), get()) }
    single {
        RemoteDiscoveryClients(
            seerrRepository = get(),
            seerrRequestDelegate = get(),
            arrRepository = get(),
            offlineModeManager = get(),
            seerrQuotaReader = get(),
            seerrRequestSupport = get(),
            seerrIssueTracker = get(),
            // Wave 2.3 *arr manage/add/release/title-status seams (same
            // ArrRepositoryImpl single family, bound in core:data).
            radarrMovieOperations = get(),
            sonarrSeriesOperations = get(),
            arrAddOperations = get(),
            arrItemReleaseOperations = get(),
            arrTitleStatusOperations = get(),
            arrPluginCatalog = get(),
        )
    }
    single { PlaylistTargets.Factory(get(), get()) }

    // The #147 download quick-actions merge: the
    // Collection/Person detail VMs gained MediaDownloadActions (core:data
    // jvmShared) ctor deps, so both moved to jvmShared with their screens and
    // their defs moved to the per-platform registration modules — same
    // treatment as DetailViewModel above.
    // The detail-read family seam (the same MediaRepositoryImpl single the
    // union exposes — the family-seam aliasing): the four detail-read-only
    // VMs inject it instead of the union.
    viewModel {
        CastAndCrewViewModel(
            detailFeed = get(),
            imageUrlProvider = get(),
            artworkUrls = get(),
            projections = get(),
        )
    }
    viewModel {
        ReviewsViewModel(
            detailFeed = get(),
            seerrRepository = get(),
            // Household reviews (Wave 3.4) — the core:data single.
            socialRepository = get(),
            // AniList + translation (Wave 4.3) — the plugin family single.
            reviewsExtraRoutes = get(),
            projections = get(),
        )
    }
    viewModel {
        ManageSeriesViewModel(
            strings = get(),
            detailFeed = get(),
            // The Sonarr series-management seam — resolved as the
            // ArrRepositoryImpl single (dataSeerrArrModule binds
            // SonarrSeriesOperations over it, the same over-the-impl pattern
            // as ArrRepository itself).
            sonarr = get(),
        )
    }
    viewModel {
        ManageMovieViewModel(
            strings = get(),
            detailFeed = get(),
            // The Radarr twin seam (same over-the-impl binding family).
            radarr = get(),
            arrAddOperations = get(),
        )
    }
    viewModel {
        MediaInfoViewModel(
            detailFeed = get(),
        )
    }
    viewModel {
        SeerrDetailViewModel(
            seerrRepository = get(),
            seerrRequestDelegate = get(),
            projections = get(),
            seerrPreferencesStore = get(),
            libraryApiClient = get(),
            quotaReader = get(),
            requestSupport = get(),
            // Spoiler Guard pending pre-arms (Wave 3.1) — the core:data single.
            spoilerGuardRepository = get(),
        )
    }
    viewModel {
        VideoBookmarksViewModel(
            bookmarksRepository = get(),
            detailFeed = get(),
            libraryFeed = get(),
            artworkUrls = get(),
        )
    }
}

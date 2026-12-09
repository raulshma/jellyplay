package com.raulshma.jellyplay.core.data.di

import com.raulshma.jellyplay.core.data.repository.ArrAddOperations
import com.raulshma.jellyplay.core.data.repository.ArrItemReleaseOperations
import com.raulshma.jellyplay.core.data.repository.ArrPluginCatalog
import com.raulshma.jellyplay.core.data.repository.ArrReleaseOperations
import com.raulshma.jellyplay.core.data.repository.ArrRepository
import com.raulshma.jellyplay.core.data.repository.ArrRepositoryImpl
import com.raulshma.jellyplay.core.data.repository.ArrTitleStatusOperations
import com.raulshma.jellyplay.core.data.repository.RadarrMovieOperations
import com.raulshma.jellyplay.core.data.repository.SeerrAuthenticator
import com.raulshma.jellyplay.core.data.repository.SeerrCategorizedDiscover
import com.raulshma.jellyplay.core.data.repository.SeerrIssueTracker
import com.raulshma.jellyplay.core.data.repository.SeerrRepository
import com.raulshma.jellyplay.core.data.repository.SeerrRepositoryImpl
import com.raulshma.jellyplay.core.data.repository.SeerrRequestLifecycle
import com.raulshma.jellyplay.core.data.repository.SeerrRequestSupport
import com.raulshma.jellyplay.core.data.repository.SeerrServiceDirectory
import com.raulshma.jellyplay.core.data.repository.SonarrSeriesOperations
import com.raulshma.jellyplay.core.data.seerr.ArrDownloadHistoryReader
import com.raulshma.jellyplay.core.data.session.JellyPlayCapabilityGate
import com.raulshma.jellyplay.core.data.session.JellyPlayPluginStatusStore
import com.raulshma.jellyplay.core.data.seerr.SeerrProcessingBoardLoader
import com.raulshma.jellyplay.core.data.seerr.SeerrQuotaReader
import com.raulshma.jellyplay.core.data.seerr.SeerrRequestApprover
import com.raulshma.jellyplay.core.data.seerr.SeerrRequestDelegate
import com.raulshma.jellyplay.core.datastore.di.DatastoreQualifiers
import org.koin.core.module.Module
import org.koin.dsl.module

/**
 * The seerr/arr family of the dataJvmModule split — the discovery-stack half
 * of the former mixed download-actions section (see [dataJvmModule] for the
 * construction-owner rules). Binding bodies moved verbatim from the
 * pre-split single-module layout.
 */
internal val dataSeerrArrModule: Module = module {
    // ── seerr / arr family ───────────────────────────────────────────────
    single {
        SeerrRepositoryImpl(
            seerrApiClient = get(),
            tmdbApiClient = get(),
            seerrPreferencesStore = get(),
            secureCredentialsStore = get(),
            sessionIdentity = get(),
            sessionCacheRegistry = get(),
            cacheScope = get(DatastoreQualifiers.applicationScope),
            // The poll loop's offline gate — the same platform
            // OfflineModeManager binding every other jvmShared consumer
            // (PlaybackRepositoryImpl, OfflineSyncManager, …) resolves.
            offlineModeManager = get(),
            // The bridge arm's per-feature gate (probe AND the user's
            // `seerr-bridge` toggle — JellyPlayFeatureGate).
            featureGate = get(),
        )
    }
    single<SeerrRepository> { get<SeerrRepositoryImpl>() }
    // Family seams over the same impl single (the SonarrSeriesOperations
    // over-the-impl pattern): the *arr service-discovery family (consumed by
    // ArrRepositoryImpl below — its only pair of calls into Seerr), the
    // request-lifecycle family (the requests feature's moderation commands;
    // still mixed with badge/read members there, so nothing injects it YET —
    // the seam is the declared migration target), the auth family (the
    // Seerr settings screen's connection probe, its clean sole consumer), the
    // issue family (the Issues tab and the per-title report/badge) and the
    // request-support family (the request dialog's quota chip, edit-before-
    // approve, the batch collection request and the manual TVDB match).
    single<SeerrServiceDirectory> { get<SeerrRepositoryImpl>() }
    single<SeerrRequestLifecycle> { get<SeerrRepositoryImpl>() }
    single<SeerrAuthenticator> { get<SeerrRepositoryImpl>() }
    single<SeerrIssueTracker> { get<SeerrRepositoryImpl>() }
    single<SeerrRequestSupport> { get<SeerrRepositoryImpl>() }
    single<SeerrCategorizedDiscover> { get<SeerrRepositoryImpl>() }

    single { SeerrRequestDelegate(get()) }
    // "Approve with options": the edit-before-approve choreography over the
    // wide read + the lifecycle seam's edit member.
    single { SeerrRequestApprover(get(), get()) }
    // The Processing tab's Coming Soon / Processing split, and the quota
    // read with its derived reset times.
    single {
        SeerrProcessingBoardLoader(
            seerrRepository = get(),
            arrRepository = get(),
            sonarrApiClient = get(),
            radarrApiClient = get(),
            clock = get(),
        )
    }
    single { SeerrQuotaReader(get(), get(), get()) }
    // The merged *arr Download History window — over the resolved servers
    // (ArrRepository) and the two typed clients, not the dispatch seam: the
    // history read is not a member the queue/calendar ladder shares.
    single { ArrDownloadHistoryReader(get(), get(), get(), get()) }

    single {
        ArrRepositoryImpl(
            radarrApiClient = get(),
            sonarrApiClient = get(),
            seerrServiceDirectory = get(),
            arrPreferencesStore = get(),
            cacheScope = get(DatastoreQualifiers.applicationScope),
            // The *arr bridge (Wave 2.3): plugin-brokered servers merge ahead
            // of the direct sources in resolveServers; the gate is the
            // probe-only capability verdict over the singleton status store.
            pluginArrRoutes = get(),
            bridgeGate = JellyPlayCapabilityGate(
                get<JellyPlayPluginStatusStore>(),
                get(DatastoreQualifiers.applicationScope),
            ),
        )
    }
    single<ArrRepository> { get<ArrRepositoryImpl>() }
    // The Manage-Series screen's Sonarr series-management seam — the same
    // ArrRepositoryImpl single as the aggregate above implements it (the
    // family moved off ArrRepository because this one feature is its only
    // consumer), so the binding follows the exact over-the-impl pattern.
    single<SonarrSeriesOperations> { get<ArrRepositoryImpl>() }
    // The release sheet's search & grab seam — the same one-consumer
    // over-the-impl pattern (the arrqueue release sheet is its only consumer,
    // and the aggregate's surface ratchet pins ArrRepository's member count).
    single<ArrReleaseOperations> { get<ArrRepositoryImpl>() }
    // The bridge catalog seam (Wave 2.3): path mappings, Bazarr/Shoko
    // listings, the Shoko calendar read and the admin probe — same single.
    single<ArrPluginCatalog> { get<ArrRepositoryImpl>() }
    // Wave 2.3 manage/add/item-release/title-status seams — same single each
    // (the over-the-impl pattern; the aggregate's member-count ratchet keeps
    // these families off ArrRepository itself).
    single<RadarrMovieOperations> { get<ArrRepositoryImpl>() }
    single<ArrAddOperations> { get<ArrRepositoryImpl>() }
    single<ArrItemReleaseOperations> { get<ArrRepositoryImpl>() }
    single<ArrTitleStatusOperations> { get<ArrRepositoryImpl>() }
}

package com.raulshma.jellyplay.feature.details

import com.raulshma.jellyplay.core.data.offline.OfflineModeManager
import com.raulshma.jellyplay.core.data.repository.ArrAddOperations
import com.raulshma.jellyplay.core.data.repository.ArrItemReleaseOperations
import com.raulshma.jellyplay.core.data.repository.ArrPluginCatalog
import com.raulshma.jellyplay.core.data.repository.ArrRepository
import com.raulshma.jellyplay.core.data.repository.ArrTitleStatusOperations
import com.raulshma.jellyplay.core.data.repository.RadarrMovieOperations
import com.raulshma.jellyplay.core.data.repository.SeerrIssueTracker
import com.raulshma.jellyplay.core.data.repository.SeerrRepository
import com.raulshma.jellyplay.core.data.repository.SeerrRequestSupport
import com.raulshma.jellyplay.core.data.repository.SonarrSeriesOperations
import com.raulshma.jellyplay.core.data.seerr.SeerrQuotaReader
import com.raulshma.jellyplay.core.data.seerr.SeerrRequestDelegate

/**
 * Bundles the remote-discovery family — Seerr search/requests (incl. the
 * TMDB trailer fallback), Arr (Sonarr/Radarr) server resolution, and the
 * offline-mode gate
 * that fences them off on local connections — into a single constructor
 * parameter for [DetailViewModel], following the [DetailActionFactories]
 * aggregation pattern. Pure DI aggregation — no behaviour.
 */
internal class RemoteDiscoveryClients constructor(
    val seerrRepository: SeerrRepository,
    val seerrRequestDelegate: SeerrRequestDelegate,
    val arrRepository: ArrRepository,
    val offlineModeManager: OfflineModeManager,
    /**
     * The request dialog's quota read and Sonarr's manual-TVDB candidates,
     * plus the per-title issue tracker behind the report-issue surface —
     * defaulted null so the direct-construction test harnesses keep
     * compiling (the bundle precedent); production passes the singles and
     * the VM degrades to silent absence when a seam is null.
     */
    val seerrQuotaReader: SeerrQuotaReader? = null,
    val seerrRequestSupport: SeerrRequestSupport? = null,
    val seerrIssueTracker: SeerrIssueTracker? = null,
    /**
     * The Wave 2.3 *arr manage/add/release/title-status seams (defaulted null
     * like the bundle's other late members; production passes the singles and
     * the VM degrades to hidden menu entries when a seam is null).
     */
    val radarrMovieOperations: RadarrMovieOperations? = null,
    val sonarrSeriesOperations: SonarrSeriesOperations? = null,
    val arrAddOperations: ArrAddOperations? = null,
    val arrItemReleaseOperations: ArrItemReleaseOperations? = null,
    val arrTitleStatusOperations: ArrTitleStatusOperations? = null,
    val arrPluginCatalog: ArrPluginCatalog? = null,
)

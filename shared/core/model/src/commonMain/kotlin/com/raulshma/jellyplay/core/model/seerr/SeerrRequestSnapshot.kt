package com.raulshma.jellyplay.core.model.seerr

import androidx.compose.runtime.Immutable

/**
 * One emission bundling every piece of the Seerr request holder's state
 * (core:data's `SeerrRequestStateHolder`), so consumers fold a single flow
 * into their ui state instead of re-deriving a nested combine over the
 * individual flows (which a new holder flow would otherwise force every
 * consumer to re-write). It lives here, with the other Seerr models, so core/ui can
 * see it — `SeerrRequestDialog` folds it into dialog fields in one place.
 *
 * Deliberately NO dialog field: WHICH item the dialog is open for is
 * presentation state owned by core/ui's `SeerrRequestDialogHolder`, so
 * snapshot consumers without a dialog don't carry dialog vocabulary.
 */
@Immutable
data class SeerrRequestSnapshot(
    val requestResult: SeerrRequestResult? = null,
    val radarrServers: List<SeerrRadarrServiceDetail> = emptyList(),
    val sonarrServers: List<SeerrSonarrServiceDetail> = emptyList(),
    val isLoadingServices: Boolean = false,
    val tvSeasons: List<SeerrSeason> = emptyList(),
    val tvIsAnime: Boolean = false,
    /** The viewer's rolling-window request quota, with derived reset times; null until read (or when unreadable). */
    val quota: SeerrQuota? = null,
    /** Whether the dialog shows the quota chip (the `showQuotaInfo` preference). */
    val showQuotaInfo: Boolean = true,
    /** Whether partial TV requests are capped at one season (the `singleSeasonRequestOnly` preference). */
    val singleSeasonRequestOnly: Boolean = false,
    /** Sonarr's series candidates for a manual TVDB match; empty when none were offered. */
    val tvdbCandidates: List<SeerrTvdbCandidate> = emptyList(),
    /** Whether the opened TV item still needs a manual TVDB match (Seerr knows no TVDB id for it). */
    val needsTvdbMatch: Boolean = false,
)

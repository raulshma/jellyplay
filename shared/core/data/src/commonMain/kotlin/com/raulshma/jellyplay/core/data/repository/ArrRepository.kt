package com.raulshma.jellyplay.core.data.repository

import com.raulshma.jellyplay.core.model.arr.ArrAddMovieRequest
import com.raulshma.jellyplay.core.model.arr.ArrAddSeriesRequest
import com.raulshma.jellyplay.core.model.arr.ArrBlocklistItem
import com.raulshma.jellyplay.core.model.arr.ArrBridgeExternalServer
import com.raulshma.jellyplay.core.model.arr.ArrCalendarItem
import com.raulshma.jellyplay.core.model.arr.ArrCommand
import com.raulshma.jellyplay.core.model.arr.ArrCommandName
import com.raulshma.jellyplay.core.model.arr.ArrDownloadSummary
import com.raulshma.jellyplay.core.model.arr.ArrQueueDeleteOptions
import com.raulshma.jellyplay.core.model.arr.ArrRedownloadResult
import com.raulshma.jellyplay.core.model.arr.ArrMinimumAvailability
import com.raulshma.jellyplay.core.model.arr.ArrMovieResolution
import com.raulshma.jellyplay.core.model.arr.ArrPathMapping
import com.raulshma.jellyplay.core.model.arr.ArrQueueItem
import com.raulshma.jellyplay.core.model.arr.ArrRelease
import com.raulshma.jellyplay.core.model.arr.ArrReleaseHistoryStatus
import com.raulshma.jellyplay.core.model.arr.ArrSeriesEpisode
import com.raulshma.jellyplay.core.model.arr.ArrSeriesResolution
import com.raulshma.jellyplay.core.model.arr.ArrServerConfig
import com.raulshma.jellyplay.core.model.arr.ArrServerOptions
import com.raulshma.jellyplay.core.model.arr.ArrServiceKind
import com.raulshma.jellyplay.core.model.arr.ArrServiceSummary
import com.raulshma.jellyplay.core.model.arr.ArrTitleStatusRow
import com.raulshma.jellyplay.core.model.arr.ArrWantedItem
import com.raulshma.jellyplay.core.model.arr.ShokoCalendarEpisode
import kotlinx.coroutines.flow.Flow
import kotlinx.datetime.LocalDate

/**
 * Aggregates Radarr + Sonarr into a single read + management surface for the
 * direct *arr features (queue / calendar / requests enrichment / series
 * management). Gated on configured servers alone (ADR-0019).
 *
 * Server credentials are resolved once (via [resolveServers]) by merging
 * Seerr's auto-discovered servers with the manual override list, then cached
 * for [SERVER_CACHE_TTL_MS]. All queue/calendar/blocklist reads fan out across
 * every resolved server concurrently; per-server failures are swallowed and
 * the remaining servers' results merged, so a single misconfigured instance
 * never blanks the entire feature.
 *
 * Management actions ([deleteQueueItem], [grabQueueItem], [importQueueItem],
 * [deleteBlocklistItem], [searchForTmdb]) route to the owning server using the
 * `serverId` + `serverKind` fields tagged onto each row by [refreshQueue] /
 * [refreshBlocklist]. They return [Result]; failures do not throw but the UI
 * is responsible for surfacing the error message.
 *
 * Refresh is **pull-based** (ViewModels call [refreshQueue] /
 * [refreshCalendar] / [refreshBlocklist]); there is no background singleton
 * poller, mirroring the `SeerrRepository.startPolling` doc rationale — the
 * reads hit the user's own hosts and are battery-sensitive.
 *
 * promoted from jvmShared to commonMain, so the calendar window
 * takes `kotlinx.datetime.LocalDate` (the JVM `java.time.LocalDate` in these
 * signatures was the one JVM leak). JVM callers convert at the boundary with
 * kotlinx-datetime's `toKotlinLocalDate()`; the string forms (`yyyy-MM-dd`,
 * both API query params and [windowKey] equivalents) are byte-identical to
 * the old `ISO_LOCAL_DATE` formatting because `LocalDate.toString()` emits
 * the same ISO-8601 shape.
 *
 * Every read method is safe to call when no server is configured: queue/
 * calendar flows simply emit empty lists, and [resolveServers] returns an
 * empty [ArrServiceSummary].
 *
 * The Sonarr series-management family this interface used to carry
 * (resolve/get/monitor/delete/search/refresh/rescan per tvdb id) moved to its
 * own consumer seam, [SonarrSeriesOperations] — it serves exactly one screen
 * (feature:details' Manage Series) that otherwise injects nothing else from
 * here, so keeping it on the aggregate taught every requests/arrqueue/
 * calendar/settings consumer about a surface it never calls.
 */
interface ArrRepository {

    /**
     * Resolves the current set of Radarr + Sonarr servers (auto-discovered via
     * Seerr when enabled + manual overrides). Cached for
     * [SERVER_CACHE_TTL_MS]; callers should not cache further. Use
     * [invalidateServers] to force a fresh resolution after mutating the
     * server set or the Seerr-discovery toggle.
     */
    suspend fun resolveServers(): Result<ArrServiceSummary>

    /**
     * Drops the resolved-servers cache so the next [resolveServers] re-merges
     * Seerr discovery + manual overrides from scratch. Call after mutating the
     * manual server list or the Seerr-discovery toggle so the UI reflects the
     * change immediately instead of waiting for the TTL to expire.
     */
    fun invalidateServers()

    /**
     * Hot stream of the current download queue across all resolved servers.
     * Empty until [refreshQueue] succeeds at least once.
     */
    fun queue(): Flow<List<ArrQueueItem>>

    /**
     * Hot stream of calendar items (upcoming/recently-released) across all
     * resolved servers, filtered to `[from, to]`. Empty until
     * [refreshCalendar] succeeds at least once with matching bounds.
     */
    fun calendar(from: LocalDate, to: LocalDate): Flow<List<ArrCalendarItem>>

    /**
     * Hot stream of blocklist entries across all resolved servers. Empty until
     * [refreshBlocklist] succeeds at least once.
     */
    fun blocklist(): Flow<List<ArrBlocklistItem>>

    /** Re-fetches the queue from every resolved server. Never throws. */
    suspend fun refreshQueue(): Result<Unit>

    /** Re-fetches the calendar window from every resolved server. Never throws. */
    suspend fun refreshCalendar(from: LocalDate, to: LocalDate): Result<Unit>

    /** Re-fetches the blocklist from every resolved server. Never throws. */
    suspend fun refreshBlocklist(): Result<Unit>

    /**
     * Returns the queue item (if any) currently downloading for [tmdbId]
     * across all resolved servers. Used by Requests to enrich a single
     * request's row without forcing a full queue refresh.
     */
    suspend fun getQueueForTmdb(tmdbId: Int): ArrQueueItem?

    /**
     * Convenience wrapper producing the display-oriented [ArrDownloadSummary]
     * for a single tmdbId. Null when no queue item exists.
     */
    suspend fun getDownloadSummaryForTmdb(tmdbId: Int): ArrDownloadSummary?

    /**
     * Probes a single server's reachability via `GET /api/v3/system/status`.
     * Routes to Radarr or Sonarr by [ArrServerConfig.kind]. Succeeds iff 2xx;
     * failure carries a friendly [com.raulshma.jellyplay.core.network.api.ApiException]
     * message (DNS / connect / timeout / HTTP) suitable for direct UI display.
     *
     * Does not mutate any cache or flow — pure one-shot probe. Safe to call on
     * servers from a freshly resolved [ArrServiceSummary] regardless of
     * `isManual` (both discovered + manual entries expose `baseUrl` + `apiKey`).
     */
    suspend fun testServer(server: ArrServerConfig): Result<Unit>

    // ── Management actions ────────────────────────────────────────────────

    /**
     * Removes a single queue row from its owning server. [options] controls
     * whether the download is removed from the client, added to the blocklist,
     * and whether *arr searches for a replacement.
     */
    suspend fun deleteQueueItem(item: ArrQueueItem, options: ArrQueueDeleteOptions): Result<Unit>

    /**
     * Removes multiple queue rows in one bulk call, grouped by owning server.
     */
    suspend fun deleteQueueItems(items: List<ArrQueueItem>, options: ArrQueueDeleteOptions): Result<Unit>

    /**
     * The ONE deep queue-row delete both queue surfaces (requests' detail
     * sheet, arrqueue's row screen) share — the former per-ViewModel
     * copy-paste choreography, owned once here: maps the two confirm-dialog
     * booleans onto [ArrQueueDeleteOptions] (`removeFromClient` is always
     * true — both surfaces remove from the download client), deletes through
     * the owning server with the same routing + hot-queue-feed refresh as
     * [deleteQueueItem], then — only when [searchAgain] is set AND the row
     * carries a tmdb id — queues the replacement [searchForTmdb] follow-up.
     *
     * INVARIANT: the follow-up's own failure never fails the returned
     * [Result] — both surfaces treat a failed replacement search as silent
     * (the delete itself succeeded); only the delete's result surfaces.
     */
    suspend fun deleteQueueRow(item: ArrQueueItem, blocklist: Boolean, searchAgain: Boolean): Result<Unit>

    /** Force-sends a queued release to its download client. */
    suspend fun grabQueueItem(item: ArrQueueItem): Result<Unit>

    /**
     * Forces an already-importable release to import now via the *arr
     * `manualimport` flow (GET candidate rows by download-client guid, then
     * POST them back). Requires [ArrQueueItem.downloadId]; rows without one
     * cannot be force-imported through this path.
     */
    suspend fun importQueueItem(item: ArrQueueItem): Result<Unit>

    /** Removes a blocklist entry from its owning server (re-enables search). */
    suspend fun deleteBlocklistItem(item: ArrBlocklistItem): Result<Unit>

    /**
     * Triggers a search for [tmdbId] across the relevant servers. Movies →
     * Radarr `SearchMovie` (resolving tmdbId → Radarr internal id first, with
     * a global `MissingMoviesSearch` fallback when the movie isn't tracked);
     * series → Sonarr `MissingEpisodesSearch` (a tmdb→seriesId lookup is a
     * future enhancement). Returns the queued commands (one per matching
     * server) so the UI can show "search started." Empty list when no server
     * is configured.
     */
    suspend fun searchForTmdb(tmdbId: Int, kind: ArrServiceKind): Result<List<ArrCommand>>

    /**
     * The delete & re-download flow: deletes the file through the *arr file-
     * delete API (same as the web UI "Manage Files" → delete), verifies the
     * deletion, re-monitors if needed, then queues a search — so *arr re-grabs
     * a fresh copy. This is the correct flow; deleting only from Jellyfin
     * leaves *arr's `hasFile` stale and the search no-ops.
     *
     * Runs a 4-step sequence ([com.raulshma.jellyplay.core.model.arr.ArrRedownloadStep]):
     * 1. **DELETE_FILE** — resolve the file id (`episodeFileId`/`movieFileId`)
     *    then `DELETE /episodeFile|movieFile/{id}`. Skipped (not failed) when
     *    there's no file. A hard failure here aborts the flow.
     * 2. **VERIFY_DELETED** — re-query, assert `hasFile == false`.
     * 3. **MONITOR** — re-monitor only when not already monitored (idempotent).
     * 4. **SEARCH** — `EpisodeSearch` / `SearchMovie`.
     *
     * Returns [ArrRedownloadResult] with one [com.raulshma.jellyplay.core.model.arr.ArrRedownloadStepResult]
     * per step, in order. Fans out across resolved servers; the first server to
     * succeed on a step wins (per-server failures swallowed). [tmdbId] is
     * required for RADARR; [tvdbId]+[seasonNumber]+[episodeNumber] for SONARR.
     */
    suspend fun redownloadMedia(
        tmdbId: Int,
        kind: ArrServiceKind,
        tvdbId: Int? = null,
        seasonNumber: Int? = null,
        episodeNumber: Int? = null,
    ): Result<ArrRedownloadResult>

    companion object {
        /** TTL for the resolved-servers cache. */
        const val SERVER_CACHE_TTL_MS = 60_000L
    }
}

/**
 * Narrow calendar extension allowing [ArrRepositoryImpl] to request unmonitored
 * calendar entries without expanding the pinned 19-member [ArrRepository] surface.
 */
interface ArrCalendarUnmonitoredRefresher {
    suspend fun refreshCalendar(
        from: LocalDate,
        to: LocalDate,
        includeUnmonitored: Boolean,
    ): Result<Unit>
}

/**
 * The Sonarr series-management family the "Manage Series" screen
 * (feature:details' ManageSeriesViewModel) consumes — split out of
 * [ArrRepository] because it serves exactly that one screen while every other
 * ArrRepository consumer (requests / arrqueue / calendar / settings) never
 * touches it, so the aggregate interface was teaching all of them about a
 * surface they don't use. The JVM actual is the same
 * [ArrRepositoryImpl] single (dataJvmModule binds this seam over it, exactly
 * the `[ArrRepository]`-over-the-impl pattern), so server resolution + the
 * `withResolvedSonarrSeries` guard cluster stay shared with the aggregate's
 * queue/calendar/blocklist paths.
 *
 * All members are keyed by the series' tvdb id (the same identity Jellyfin
 * exposes in MediaDetail.providerIds). Each member resolves the owning Sonarr
 * server + internal series id internally via [resolveSonarrSeries], so the UI
 * never needs to know which server tracks the series.
 */
interface SonarrSeriesOperations {

    /**
     * Resolves the Sonarr server + internal series id for [tvdbId]. Returns the
     * [ArrSeriesResolution] (serverId, seriesId, title, monitored) on success;
     * fails when no configured Sonarr instance tracks the series, or when
     * server resolution itself fails.
     */
    suspend fun resolveSonarrSeries(tvdbId: Int): Result<ArrSeriesResolution>

    /**
     * Fetches every episode for the series tracked at [tvdbId], mapped to the
     * rich [ArrSeriesEpisode] projection the management UI renders.
     */
    suspend fun getSonarrEpisodes(tvdbId: Int): Result<List<ArrSeriesEpisode>>

    /** Toggles the monitored flag on one or more episodes (`PUT /episode/monitor`). */
    suspend fun monitorSonarrEpisodes(tvdbId: Int, episodeIds: List<Int>, monitored: Boolean): Result<Unit>

    /** Deletes an episode file (`DELETE /episodeFile/{episodeFileId}`). */
    suspend fun deleteSonarrEpisodeFile(tvdbId: Int, episodeFileId: Int): Result<Unit>

    /** Queues an `EpisodeSearch` for the given episode ids (`POST /command`). */
    suspend fun searchSonarrEpisodes(tvdbId: Int, episodeIds: List<Int>): Result<Unit>

    /** Queues a `SeasonSearch` for monitored episodes in [seasonNumber] (`POST /command`). */
    suspend fun searchMonitoredSonarrSeason(tvdbId: Int, seasonNumber: Int): Result<Unit>

    /** Queues a `RefreshSeries` — refresh metadata from the source (`POST /command`). */
    suspend fun refreshSonarrSeries(tvdbId: Int): Result<Unit>

    /** Queues a `RescanSeries` — scan the disk for files (`POST /command`). */
    suspend fun rescanSonarrSeries(tvdbId: Int): Result<Unit>

    /** Queues a `SeriesSearch` — search all monitored missing episodes (`POST /command`). */
    suspend fun searchSonarrSeries(tvdbId: Int): Result<Unit>
}

/**
 * The interactive release search & grab family the arrqueue screen's release
 * sheet consumes — split from [ArrRepository] for the same one-consumer
 * reason as [SonarrSeriesOperations] (the aggregate's surface ratchet pins
 * its member count; this family serves exactly one UI while every other
 * [ArrRepository] consumer never touches it). The JVM actual is the same
 * [ArrRepositoryImpl] single (dataSeerrArrModule binds this seam over it —
 * the over-the-impl pattern), so server routing via `findServer`, the
 * on-demand id fallbacks, and the queue-refresh-after-mutation stay shared
 * with the aggregate's management actions.
 *
 * All members are keyed by the [ArrQueueItem] the sheet was opened from: its
 * `serverId`/`serverKind` route to the owning server and its arr-internal
 * ids ([ArrQueueItem.arrMovieId] / [ArrQueueItem.arrSeriesId] /
 * [ArrQueueItem.arrEpisodeId]) key the search and the grab identities. Rows
 * fetched before those ids landed (older in-memory snapshots) fall back to
 * the tmdb/tvdb lookups on demand; a row where no lookup can produce the
 * required id fails with an actionable message (refresh the queue).
 */

/**
 * The typed failure [ArrReleaseOperations.searchReleases] reports when the
 * owning server's ~30-minute interactive-search decision cache has no rows
 * (server restart, TTL expiry, or the search command never ran). The
 * data-seam fold of the network layer's wire-level cache-miss marker: the
 * release sheet branches on THIS type and never sees a network-module
 * exception class.
 */
class ArrReleaseCacheUnavailable(
    /** The service that answered ("Radarr" / "Sonarr"), for UI copy. */
    val serviceName: String,
    cause: Throwable? = null,
) : Exception(
    "The cached release results on $serviceName expired. Search again to refresh them.",
    cause,
)

interface ArrReleaseOperations {
    /**
     * Runs the interactive release search for [item] against its owning
     * server (`GET /release?movieId=` on Radarr, `?episodeId=` on Sonarr —
     * the queue row always carries the episode id). Fails with
     * [ArrReleaseCacheUnavailable] when the server's ~30-minute decision
     * cache has no rows (the search command must run first) — the UI offers
     * "Search again" on that failure.
     */
    suspend fun searchReleases(item: ArrQueueItem): Result<List<ArrRelease>>

    /**
     * Grabs [release] on [item]'s owning server (`POST /release`). When
     * [override] is set the grab sends `shouldOverride` + the identity fields
     * (Radarr movie id, Sonarr series/episode ids — via the same on-demand
     * fallbacks as [searchReleases]) with the release's own quality prefilled,
     * so a rejected release can be grabbed anyway. The queue refreshes on
     * success so the new download row appears in the hot feed.
     */
    suspend fun grabRelease(item: ArrQueueItem, release: ArrRelease, override: Boolean): Result<Unit>

    /**
     * Matches the owning server's recent `/history` rows against release
     * guids (the grabbed/failed events carry the release guid in their
     * `data` map) so the sheet can badge rows "previously grabbed / failed"
     * client-side. Returns guid → status; FAILED outranks GRABBED when both
     * events exist. Best-effort: callers treat a failure as "no badges".
     */
    suspend fun releaseHistoryStatuses(item: ArrQueueItem): Result<Map<String, ArrReleaseHistoryStatus>>
}

/**
 * The plugin-brokered catalog face of the *arr bridge (Wave 2.3): the
 * key-free external-instance listings (Bazarr / Shoko), the per-instance
 * path mappings, the Shoko calendar read, and the admin reachability
 * probe — everything the typed *arr clients cannot express because those
 * instances exist only behind the plugin proxy. Split from the aggregate
 * for the same one-consumer-family reason as [SonarrSeriesOperations];
 * the JVM actual is the same [ArrRepositoryImpl] single. Every member
 * gates on its capability (`arr-bridge` / `shoko`) and degrades to an
 * empty success when the bridge is absent — callers never special-case
 * the plugin's presence.
 */
interface ArrPluginCatalog {

    /** Every path mapping across bridge servers (empty when unconfigured). */
    suspend fun pathMappings(): Result<List<ArrPathMapping>>

    /** The enabled Bazarr instances (key-free refs) for the admin status dropdown. */
    suspend fun bazarrServers(): Result<List<ArrBridgeExternalServer>>

    /** The enabled Shoko instances (key-free refs) feeding the calendar source. */
    suspend fun shokoServers(): Result<List<ArrBridgeExternalServer>>

    /** One Shoko instance's episodes inside `[from]..[to]` for the calendar merge. */
    suspend fun shokoEpisodes(
        pluginServerId: String,
        from: LocalDate,
        to: LocalDate,
    ): Result<List<ShokoCalendarEpisode>>

    /**
     * Admin reachability probe for one bridge server (the dropdown's
     * green/amber/gray dot source for Bazarr rows). [com.raulshma.jellyplay.core.network.api.JellyPlayArrProbe]
     * `reachable` is true when the instance answered at all.
     */
    suspend fun probeBridgeServer(pluginServerId: String): Result<com.raulshma.jellyplay.core.network.api.JellyPlayArrProbe>
}

/**
 * The Radarr movie-management family the "Manage Movie" screen (feature:
 * details' ManageMovieViewModel) consumes — the [SonarrSeriesOperations]
 * mirror for movies, keyed by tmdb id. Each member resolves the owning
 * Radarr server + internal movie id internally, so the UI never knows
 * which instance tracks the movie.
 */
interface RadarrMovieOperations {

    /**
     * Resolves the Radarr server + full manage projection for [tmdbId];
     * fails when no configured Radarr instance tracks the movie.
     */
    suspend fun resolveRadarrMovie(tmdbId: Int): Result<ArrMovieResolution>

    /**
     * Applies the non-null edits (monitored / quality profile / minimum
     * availability) to the tracked movie and returns the re-read resolution.
     */
    suspend fun updateRadarrMovie(
        tmdbId: Int,
        monitored: Boolean? = null,
        qualityProfileId: Int? = null,
        minimumAvailability: ArrMinimumAvailability? = null,
    ): Result<ArrMovieResolution>

    /** Queues a `RefreshMovie` (metadata refresh from TMDB). */
    suspend fun refreshRadarrMovie(tmdbId: Int): Result<Unit>

    /** Queues a `RescanMovie` (disk scan for the movie file). */
    suspend fun rescanRadarrMovie(tmdbId: Int): Result<Unit>

    /** Queues a `SearchMovie` (auto-search the monitored movie). */
    suspend fun searchRadarrMovie(tmdbId: Int): Result<Unit>
}

/**
 * The add-to-*arr family (Wave 2.3): server picker inputs (root folders +
 * quality profiles per instance) and the two add verbs the details Add
 * sheet confirms. Keyed by the Jellyfin provider ids the detail carries.
 */
interface ArrAddOperations {

    /**
     * The picker vocabulary per resolved server of [kind] (or only
     * [serverId] when given): root folders with free space + quality
     * profiles. Per-server fetch failures degrade that server to empty
     * lists rather than failing the sheet.
     */
    suspend fun serverOptions(
        kind: ArrServiceKind,
        serverId: String? = null,
    ): Result<List<ArrServerOptions>>

    /** Adds the movie to its target Radarr instance; returns the created resolution. */
    suspend fun addMovie(request: ArrAddMovieRequest): Result<ArrMovieResolution>

    /** Adds the series to its target Sonarr instance; returns the created series' resolution. */
    suspend fun addSeries(request: ArrAddSeriesRequest): Result<ArrSeriesResolution>
}

/**
 * The media-keyed release family (Wave 2.3): the item-menu counterpart of
 * the queue-keyed [ArrReleaseOperations]. Each member resolves the owning
 * server + *arr-internal ids from the title's provider ids, so a Movie /
 * Series / Season / Episode detail can open the release sheet without a
 * queue row ever existing. Failures mirror the queue-keyed seam's shapes
 * (404 actionable messages; [ArrReleaseCacheUnavailable] on cache miss).
 */
interface ArrItemReleaseOperations {

    /** `GET /release?movieId=` for the movie [tmdbId] tracks on some Radarr instance. */
    suspend fun searchReleasesForMovie(tmdbId: Int): Result<List<ArrRelease>>

    /** `GET /release?episodeId=` for tvdb [tvdbId] S[seasonNumber]E[episodeNumber]. */
    suspend fun searchReleasesForEpisode(tvdbId: Int, seasonNumber: Int, episodeNumber: Int): Result<List<ArrRelease>>

    /** `GET /release?seriesId=&seasonNumber=` — the whole-season pack search. */
    suspend fun searchReleasesForSeason(tvdbId: Int, seasonNumber: Int): Result<List<ArrRelease>>

    /** Grabs [release] for the movie [tmdbId] (override carries the movie identity). */
    suspend fun grabReleaseForMovie(tmdbId: Int, release: ArrRelease, override: Boolean): Result<Unit>

    /** Grabs [release] for one episode (override carries series + episode identities). */
    suspend fun grabReleaseForEpisode(
        tvdbId: Int,
        seasonNumber: Int,
        episodeNumber: Int,
        release: ArrRelease,
        override: Boolean,
    ): Result<Unit>

    /** Grabs a season-pack [release] (override resolves the pack's episode ids). */
    suspend fun grabReleaseForSeason(
        tvdbId: Int,
        seasonNumber: Int,
        release: ArrRelease,
        override: Boolean,
    ): Result<Unit>

    /** History guid badges for the movie [tmdbId]'s owning server (best-effort, like the queue-keyed twin). */
    suspend fun releaseHistoryStatusesForMovie(tmdbId: Int): Result<Map<String, ArrReleaseHistoryStatus>>

    /** History guid badges for the series [tvdbId]'s owning server. */
    suspend fun releaseHistoryStatusesForSeries(tvdbId: Int): Result<Map<String, ArrReleaseHistoryStatus>>
}

/**
 * The per-instance title-standing family behind the admin *arr status
 * dropdown on details: one row per resolved server of the title's kind.
 */
interface ArrTitleStatusOperations {

    /**
     * The title's standing on every resolved server of [kind]: tracked rows
     * carry downloaded/missing state + counts + (path-mapping-folded) path;
     * untracked and unreachable servers still row (gray dot) so the
     * dropdown lists the whole fleet.
     */
    suspend fun titleStatus(
        kind: ArrServiceKind,
        tmdbId: Int? = null,
        tvdbId: Int? = null,
    ): Result<List<ArrTitleStatusRow>>
}


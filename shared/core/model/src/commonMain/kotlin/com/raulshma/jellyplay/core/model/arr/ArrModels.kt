package com.raulshma.jellyplay.core.model.arr

import androidx.compose.runtime.Immutable
import com.raulshma.jellyplay.core.model.seerr.SeerrSearchItem
import com.raulshma.jellyplay.core.model.seerr.TmdbImageUrls
import kotlinx.datetime.LocalDate
import kotlinx.serialization.Serializable

/**
 * Which *arr service a [ArrServerConfig] targets. Radarr manages movies,
 * Sonarr manages series. Kept as a pure identifier in `core/model` so it can be
 * reused across the network, datastore, and feature layers without pulling
 * Android or OkHttp dependencies.
 */
@Immutable
@Serializable
enum class ArrServiceKind {
    RADARR,
    SONARR,
}

/**
 * Connection configuration for a single Radarr or Sonarr instance.
 *
 * Auto-discovered entries (sourced from Seerr's `/service/{radarr,sonarr}`
 * endpoints) carry [isManual] = false; manually-entered entries carry
 * [isManual] = true. The two lists are merged by [ArrRepository] and de-duped
 * by [baseUrl] so a server configured in both Seerr and the manual override
 * screen does not double-fetch.
 *
 * Stored verbatim (manual entries only) inside [ArrSecureCredentialsStore]'s
 * encrypted preferences, hence [Serializable].
 */
@Immutable
@Serializable
data class ArrServerConfig(
    /** Stable identifier; auto-discovered servers use their Seerr id ("radarr-3"), manual ones use a UUID-like slug. */
    val id: String,
    val baseUrl: String,
    val apiKey: String,
    val name: String,
    val kind: ArrServiceKind,
    val isManual: Boolean = false,
    /**
     * The plugin bridge server id (`arr_servers.Id` as a string) when this
     * instance is brokered by jellyfin-plugin-jellyplay (`arr-bridge`):
     * requests route through `jellyplay/arr/{viaPluginServerId}/…` with the
     * Jellyfin token and [apiKey] stays empty (the key never leaves the
     * server). Null for direct connections (manual + Seerr-discovered),
     * which [baseUrl]/[apiKey] address directly.
     */
    val viaPluginServerId: String? = null,
)

/**
 * Aggregated view of all configured Radarr + Sonarr servers, produced by
 * [com.raulshma.jellyplay.core.data.repository.ArrRepository.resolveServers].
 *
 * [discoveryError] is non-null when Seerr auto-discovery failed for a reason
 * the user can act on (most importantly, the Seerr account lacking Admin
 * permission — `/settings/...` is admin-only, unlike `/service/...`). It is null
 * when discovery succeeded (including the "Seerr has no servers configured"
 * case, which is a successful empty result rather than an error).
 */
@Immutable
data class ArrServiceSummary(
    val radarrServers: List<ArrServerConfig> = emptyList(),
    val sonarrServers: List<ArrServerConfig> = emptyList(),
    val discoveryError: ArrDiscoveryError? = null,
) {
    val isEmpty: Boolean get() = radarrServers.isEmpty() && sonarrServers.isEmpty()
}

/**
 * Why Seerr auto-discovery could not resolve servers. Surfaced verbatim in the
 * settings UI so users can tell an auth/permission problem apart from "Seerr
 * has nothing configured".
 */
@Immutable
sealed class ArrDiscoveryError {
    /**
     * The Seerr account JellyPlay uses lacks Admin permission. `/settings/radarr`
     * and `/settings/sonarr` (the only endpoints returning the real apiKey +
     * hostname) require Admin in Seerr; `/service/...` is non-sensitive and won't
     * do. Detected via HTTP 401/403.
     */
    data object NoAdminPermission : ArrDiscoveryError()

    /**
     * Any other discovery failure (network, 5xx, parse). [message] is the
     * friendly ApiException text.
     */
    data class Other(val message: String) : ArrDiscoveryError()
}

@Immutable
@Serializable
enum class ArrMediaType {
    MOVIE,
    SERIES,
}

/**
 * Collapses Radarr/Sonarr's multi-field download state into a single
 * render-friendly enum.
 *
 * Radarr and Sonarr each expose a download client status string ("queued",
 * "downloading", "paused", "completed", "failed", "warning"), a
 * `trackedDownloadStatus` ("ok" / "warning" / "error"), and an
 * `trackedDownloadState` ("importPending" / "imported" / "importBlocked").
 * [fromApi] reduces the three to one value the UI can switch on.
 */
@Immutable
enum class ArrDownloadStatus {
    QUEUED,
    DOWNLOADING,
    PAUSED,
    COMPLETED,
    FAILED,
    WARNING,
    IMPORTED,
    UNKNOWN;

    companion object {
        fun fromApi(
            status: String?,
            trackedDownloadStatus: String? = null,
            trackedDownloadState: String? = null,
        ): ArrDownloadStatus {
            // Import state takes priority: a download that has finished but is
            // blocked from importing is the state users most need to see.
            val lower = status?.lowercase()?.trim().orEmpty()
            val tracked = trackedDownloadStatus?.lowercase()?.trim().orEmpty()
            val state = trackedDownloadState?.lowercase()?.trim().orEmpty()

            if (state == "imported" || lower == "imported") return IMPORTED
            if (tracked == "error" || lower == "failed") return FAILED
            if (tracked == "warning" || lower == "warning") return WARNING

            return when (lower) {
                "queued" -> QUEUED
                "downloading", "leeching" -> DOWNLOADING
                "paused" -> PAUSED
                "completed", "seeding" -> COMPLETED
                else -> UNKNOWN
            }
        }
    }
}

/**
 * A single row from the `/api/v3/queue` endpoint of either *arr, mapped to the
 * shared model. [progress] is a 0..1 fraction; UIs multiply by 100 for display.
 *
 * Carries the full set of fields surfaced by Sonarr v4 / Radarr v3 queue
 * resources: quality, languages, custom formats, download client, indexer,
 * estimated output path, and the `statusMessages` array the *arr UI shows when
 * a download is stuck / blocked.
 */
@Immutable
@Serializable
data class ArrQueueItem(
    /**
     * The *arr queue row's primary key (`id` on the `/queue` resource). Used
     * for delete / grab / import paths. NOT the download-client guid
     * (Radarr/Sonarr also expose a `downloadId`/`downloadGuid` field for that);
     * the name `queueId` avoids the ambiguity that led to a previous footgun.
     */
    val queueId: Int,
    /**
     * The download-client guid (`downloadId` on the *arr `QueueResource`).
     * Distinct from [queueId]: this is the id the download client (qBittorrent
     * / SABnzbd / etc.) uses, and it's what the *arr `GET /manualimport` and
     * `POST /manualimport` endpoints key off when forcing an import. Null when
     * the queue row lacks one (rare; legacy/untracked rows).
     */
    val downloadId: String? = null,
    val tmdbId: Int? = null,
    val tvdbId: Int? = null,
    /**
     * Radarr's internal movie id (the queue row's `movie.id`) — the key the
     * interactive release search (`GET /release?movieId=`) and the override
     * grab arm require. Null on rows fetched before the field landed (older
     * in-memory snapshots); callers fall back to the tmdbId lookup on demand.
     */
    val arrMovieId: Int? = null,
    /**
     * Sonarr's internal series id (the queue row's `series.id`) — the Sonarr
     * override grab's identity field. Same null-on-old-snapshots caveat as
     * [arrMovieId]; falls back to the tvdbId resolution.
     */
    val arrSeriesId: Int? = null,
    /**
     * Sonarr's internal episode id (the queue row's `episode.id`) — the key
     * the interactive release search (`GET /release?episodeId=`) requires.
     */
    val arrEpisodeId: Int? = null,
    val title: String,
    val status: ArrDownloadStatus,
    val trackedDownloadStatus: String? = null,
    val trackedDownloadState: String? = null,
    val progress: Float = 0f,
    val sizeBytes: Long? = null,
    val sizeLeft: Long? = null,
    val timeLeft: String? = null,
    val protocol: String? = null,
    val downloadClient: String? = null,
    val indexer: String? = null,
    val outputPath: String? = null,
    val quality: String? = null,
    val languages: List<String> = emptyList(),
    val customFormats: List<String> = emptyList(),
    val messages: List<ArrQueueMessage> = emptyList(),
    /**
     * Stable id of the [ArrServerConfig] this row originated from, set by
     * [com.raulshma.jellyplay.core.data.repository.ArrRepositoryImpl] when it
     * fans out across servers. Lets management actions (delete / grab / import)
     * route to the owning server without re-querying every instance.
     */
    val serverId: String = "",
    /** Which service kind owns this row (Radarr = movie, Sonarr = series). */
    val serverKind: ArrServiceKind = ArrServiceKind.RADARR,
) {
    /** Bytes already downloaded, derived for convenience. Null when either input is null. */
    val downloadedBytes: Long?
        get() = if (sizeBytes != null && sizeLeft != null) sizeBytes - sizeLeft else null

    /** Whole-number percentage for direct UI display. */
    val percent: Int get() = (progress * 100f).toInt().coerceIn(0, 100)

    /** True when the row is stuck and needs user intervention (warning/error state + messages). */
    val needsAttention: Boolean
        get() = status == ArrDownloadStatus.WARNING ||
            status == ArrDownloadStatus.FAILED ||
            messages.isNotEmpty()
}

/** A single status message from a queue resource (Sonarr v4 / Radarr v3). */
@Immutable
@Serializable
data class ArrQueueMessage(
    val title: String? = null,
    val message: String,
    val type: String? = null,
)

/**
 * A single row from the `/api/v3/calendar` endpoint. Radarr yields one per
 * movie; Sonarr yields one per airing episode. [toSeerrSearchItem] maps it into
 * the existing TMDB-keyed card model so Home renders it through [SeerrMediaCard]
 * with no new card composable.
 */
@Immutable
@Serializable
data class ArrCalendarItem(
    val tmdbId: Int? = null,
    val tvdbId: Int? = null,
    // Sonarr-only: the airing episode's own id. Series-level fields (tvdbId,
    // title) are shared by every episode of one series, so a double premiere
    // — two episodes in one air slot — is otherwise indistinguishable row
    // from row, which both crashed LazyColumn duplicate keys and defeated
    // cross-server de-duplication.
    val episodeId: Int? = null,
    val title: String,
    val mediaType: ArrMediaType,
    val airDateUtc: String? = null,
    val hasFile: Boolean = false,
    val monitored: Boolean = true,
    val overview: String? = null,
    val posterPath: String? = null,
    val backdropPath: String? = null,
    val seasonNumber: Int? = null,
    val episodeNumber: Int? = null,
    val episodeTitle: String? = null,
    /** The Shoko bridge server id when this row came from the Shoko calendar source (null on *arr rows). */
    val shokoServerId: String? = null,
    /** The Shoko series id for the row's "Open in Shoko" link; null on *arr rows. */
    val shokoSeriesId: Int? = null,
) {
    /**
     * The row-identity tuple shared by every consumer that must tell rows
     * apart: the Upcoming calendar's LazyColumn keys (via the view model's
     * `stableRowId`) and the repository's cross-server merge, which
     * de-duplicates rows fetched byte-identical from two *arr instances.
     * Both read this one method so the two can never drift apart.
     */
    fun rowKey(): String =
        "$mediaType|${tvdbId ?: "_"}|${tmdbId ?: "_"}|${episodeId ?: "_"}|$title|${airDateUtc ?: "_"}"

    /**
     * The item's effective release DAY — the single home of the `airDateUtc`
     * parse shared by the Upcoming calendar's day grouping and the
     * repository's calendar window filter. `airDateUtc` is a full ISO-8601
     * UTC timestamp; only the leading `yyyy-MM-dd` is meaningful for day
     * grouping, so the parse takes the 10-char prefix and hands it to
     * [LocalDate.parse] — strict ISO-8601 (the calendar's ISO format), so a
     * malformed prefix throws [kotlinx.datetime.DateTimeFormatException] and
     * the runCatching degrades to null — exactly the old
     * `DateTimeFormatter.ISO_LOCAL_DATE` + `DateTimeParseException` contract
     * both consumers carried as hand copies.
     */
    fun airDateDay(): LocalDate? =
        airDateUtc?.take(10)?.let { runCatching { LocalDate.parse(it) }.getOrNull() }

    /**
     * Adapts to [SeerrSearchItem] so Home's calendar row reuses the existing
     * TMDB-image rendering. Fields absent from *arr (voteAverage, genreIds)
     * are left null — [SeerrMediaCard] already handles nulls gracefully.
     */
    fun toSeerrSearchItem(): SeerrSearchItem = SeerrSearchItem(
        // tmdbId is the natural key when present. When absent (common for
        // Sonarr episodes whose series has no tvdb mapping), synthesize a
        // stable non-zero id from the media kind + tvdbId + title so multiple
        // id-less rows don't collapse onto id = 0 (which would crash Compose
        // LazyRow items(key=...) with a duplicate key). The negative range
        // keeps synthetic ids out of the TMDB id space.
        id = tmdbId ?: syntheticId(),
        mediaType = if (mediaType == ArrMediaType.MOVIE) "movie" else "tv",
        // SeerrSearchItem exposes both title/name; populate the one matching mediaType
        // so displayName picks the right field.
        title = if (mediaType == ArrMediaType.MOVIE) title else null,
        name = if (mediaType == ArrMediaType.SERIES) title else null,
        overview = overview,
        posterPath = posterPath?.let { if (it.startsWith("/")) it else "/$it" },
        releaseDate = if (mediaType == ArrMediaType.MOVIE) airDateUtc else null,
        firstAirDate = if (mediaType == ArrMediaType.SERIES) airDateUtc else null,
    )

    /**
     * Stable synthetic id for rows with no tmdbId. tvdbId alone may collide
     * (multiple episodes share one series tvdbId), and `tvdbId ?: 0` collapses
     * every id-less row onto 0. Hashing kind + tvdbId + episodeId + title
     * gives a stable, distinct value — the episodeId is what keeps a series'
     * same-slot double premiere from collapsing onto one Home row id;
     * mapping off zero avoids the all-zero collision.
     */
    private fun syntheticId(): Int {
        val raw = "$mediaType|$tvdbId|$episodeId|$title".hashCode()
        return if (raw == 0) -1 else if (raw > 0) -raw else raw
    }
}

/**
 * History entry from `/api/v3/history` — used to surface "recently grabbed"
 * status (grabbed but not yet imported). Currently a thin carrier; kept in the
 * model so the repository can return a typed list rather than raw DTOs.
 */
@Immutable
@Serializable
data class ArrHistoryItem(
    val historyId: Int,
    val eventType: String,
    val tmdbId: Int? = null,
    val tvdbId: Int? = null,
    val title: String,
    val dateUtc: String? = null,
    val data: Map<String, String> = emptyMap(),
)

/**
 * One row from `/api/v3/blocklist` (both Radarr + Sonarr). Blocklist entries
 * are releases that were rejected (manual delete-with-blocklist, or automatic
 * failure). Removing one re-enables searching for that release again.
 */
@Immutable
@Serializable
data class ArrBlocklistItem(
    val id: Int,
    val tmdbId: Int? = null,
    val tvdbId: Int? = null,
    val title: String,
    val dateUtc: String? = null,
    val protocol: String? = null,
    val indexer: String? = null,
    val message: String? = null,
    /** Owning server id (see [ArrQueueItem.serverId]). */
    val serverId: String = "",
    val serverKind: ArrServiceKind = ArrServiceKind.RADARR,
)

/**
 * One language entry on a release row — the override grab echoes `{id, name}`
 * pairs back (both services require a non-null `Languages` list there), so
 * the id travels WITH its name instead of in a parallel list a null could
 * silently misalign. [id] is null only when the server row carried none.
 */
@Immutable
@Serializable
data class ArrReleaseLanguage(
    val name: String,
    val id: Int? = null,
)

/**
 * Sonarr's identity bundle for a release grab: [seriesId] + [episodeIds]
 * are REQUIRED on the override arm, [episodeId] is the plain arm's
 * fallback key. One type so the three ids travel client → impl →
 * repository as a single resolved fact instead of loose parallel params.
 */
@Immutable
@Serializable
data class SonarrReleaseIdentity(
    val seriesId: Int? = null,
    val episodeIds: List<Int> = emptyList(),
    val episodeId: Int? = null,
)

/**
 * One candidate release from the interactive release search (`GET /release`
 * on either *arr service), mapped to the shared model. The two services'
 * row shapes are the same core with per-service extras, so ONE model carries
 * both: Radarr rows populate [movieTitles] (+ [edition]), Sonarr rows the
 * season/episode quartet — the other group stays null/empty per row.
 *
 * [guid] + [indexerId] are the grab body's required identity; [qualityId] +
 * [quality] ride along so an override ("grab anyway") can prefill the
 * release's own quality (the *arr services key the override off the numeric
 * quality id). [serverId]/[serverKind] are tagged by the repository (same
 * contract as [ArrQueueItem]).
 */
@Immutable
@Serializable
data class ArrRelease(
    val guid: String,
    val indexerId: Int,
    val indexer: String? = null,
    val title: String,
    /** Display name of the row's quality (e.g. "WEBDL-1080p"). */
    val quality: String? = null,
    /** Numeric quality id behind [quality] — the override grab's prefill key. */
    val qualityId: Int? = null,
    /** Language entries (name + numeric id pairs) — see [ArrReleaseLanguage]. */
    val languages: List<ArrReleaseLanguage> = emptyList(),
    val size: Long? = null,
    val ageHours: Double? = null,
    val seeders: Int? = null,
    val leechers: Int? = null,
    val protocol: String? = null,
    val releaseGroup: String? = null,
    val customFormats: List<String> = emptyList(),
    val customFormatScore: Int = 0,
    /**
     * True when the release passed the *arr quality-profile checks. False
     * means the server rejected it ([rejections] carry the reasons) — such
     * rows need a `shouldOverride` grab ("grab anyway").
     */
    val approved: Boolean = false,
    val temporarilyRejected: Boolean = false,
    val rejections: List<String> = emptyList(),
    val publishDate: String? = null,
    val downloadUrl: String? = null,
    val magnetUrl: String? = null,
    val infoUrl: String? = null,
    val edition: String? = null,
    // Sonarr-only extras.
    val fullSeason: Boolean = false,
    val seasonNumber: Int? = null,
    val episodeNumbers: List<Int> = emptyList(),
    val mappedEpisodeInfo: String? = null,
    // Radarr-only extras.
    val movieTitles: List<String> = emptyList(),
    /** Owning server id (see [ArrQueueItem.serverId]). */
    val serverId: String = "",
    val serverKind: ArrServiceKind = ArrServiceKind.RADARR,
)

/**
 * What the owning *arr server's `/history` says about one release guid — the
 * client-side "previously grabbed / failed" badge source. FAILED outranks
 * GRABBED when both events exist (a grabbed-then-failed release should read
 * as failed).
 */
@Immutable
enum class ArrReleaseHistoryStatus {
    GRABBED,
    FAILED,
}

/**
 * Identifies a command queued/executed against the *arr `/api/v3/command`
 * endpoint. The *arr command runner processes these asynchronously; [status]
 * reflects the latest known state (queued / started / completed / failed).
 */
@Immutable
@Serializable
data class ArrCommand(
    val id: Int,
    val name: String,
    val status: String,
    val message: String? = null,
    val dateUtc: String? = null,
) {
    val isCompleted: Boolean get() = status.equals("completed", ignoreCase = true)
    val isFailed: Boolean get() = status.equals("failed", ignoreCase = true)
}

/**
 * One row from `/api/v3/wanted/missing` (Sonarr) or `/api/v3/wanted/missing`
 * (Radarr) — episodes/movies that are monitored but have no file. Surfaced as
 * "Missing" in the *arr UI; JellyPlay can offer a "Search again" action.
 */
@Immutable
@Serializable
data class ArrWantedItem(
    val id: Int,
    val tmdbId: Int? = null,
    val tvdbId: Int? = null,
    val title: String,
    val airDateUtc: String? = null,
    val hasFile: Boolean = false,
    val monitored: Boolean = true,
    val overview: String? = null,
    val posterPath: String? = null,
    val mediaType: ArrMediaType = ArrMediaType.MOVIE,
)

/**
 * Options for removing a queue item, mirroring the query params the *arr
 * `DELETE /queue/{id}` and `DELETE /queue/bulk` endpoints accept.
 *
 * - [removeFromClient]: also delete the download from the download client
 *   (qBittorrent / SABnzbd / etc.). When false, only the *arr queue row is
 *   removed and the download keeps running in the client.
 * - [blocklist]: add the release to the blocklist so *arr won't grab it again.
 * - [skipRedownload]: when true, *arr won't immediately search for a
 *   replacement. Default false — matches the *arr web UI default behaviour
 *   where removing + blocklisting triggers a fresh search.
 */
@Immutable
data class ArrQueueDeleteOptions(
    val removeFromClient: Boolean = true,
    val blocklist: Boolean = false,
    val skipRedownload: Boolean = false,
)

/**
 * Known asynchronous commands both *arr services accept via
 * `POST /api/v3/command`. The [serialName] is the exact value the *arr command
 * runner expects in the `name` field of the POST body.
 */
@Immutable
enum class ArrCommandName(val serialName: String) {
    /** Global "search all monitored missing movies" trigger; ignores movieId. */
    SEARCH_MOVIES("MoviesSearch"),
    /**
     * Single-movie search; keys off the Radarr internal `movieId` (not tmdbId).
     * Radarr's command class is `MoviesSearchCommand`, so the wire name is
     * `MoviesSearch` (the `movieIds` list scopes it) — the former `SearchMovie`
     * spelling matched no command type and Radarr answered HTTP 500
     * ("Sequence contains no matching element") from its by-name lookup.
     */
    SEARCH_MOVIE("MoviesSearch"),
    REFRESH_MOVIE("RefreshMovie"),
    RESCAN_MOVIE("RescanMovie"),
    SEARCH_SERIES("SeriesSearch"),
    SEARCH_EPISODES("EpisodeSearch"),
    SEASON_SEARCH("SeasonSearch"),
    REFRESH_SERIES("RefreshSeries"),
    RESCAN_SERIES("RescanSeries"),
    RSS_SYNC("RssSync"),
    MISSING_SEARCH("MissingMoviesSearch"),
    /** Sonarr's `MissingEpisodeSearchCommand` — the wire name is singular "Episode". */
    MISSING_EPISODES("MissingEpisodeSearch"),
}

/**
 * The phases of a delete & re-download flow, in execution order. Each phase
 * produces an [ArrRedownloadStepResult] surfaced to the UI so the user sees
 * live progress. [DELETE_FILE] is the hard gate — a failure there aborts the
 * whole flow (the file wasn't removed, so search would no-op). Subsequent
 * steps are best-effort: a non-DELETE failure continues.
 */
@Immutable
enum class ArrRedownloadStep {
    /** Delete the file via the *arr file-delete API (`DELETE /episodeFile|movieFile`). */
    DELETE_FILE,
    /** Re-query the resource and confirm `hasFile == false`. */
    VERIFY_DELETED,
    /** Re-mark the item monitored if it isn't already. */
    MONITOR,
    /** Queue a search command (`EpisodeSearch` / `MoviesSearch`). */
    SEARCH,
}

/**
 * Status of a single [ArrRedownloadStep]. Drives the per-step icon in the UI
 * (spinner → check → dash → alert).
 */
@Immutable
enum class ArrRedownloadStepStatus {
    /** Step not yet started (or in-flight, depending on UI context). */
    PENDING,
    /** Step completed successfully. */
    SUCCESS,
    /** Step deliberately skipped (e.g. monitor when already monitored, or no file to delete). */
    SKIPPED,
    /** Step finished but with an inconclusive result (e.g. verify-deleted couldn't re-query the episode). */
    WARNING,
    /** Step failed. [ArrRedownloadStepResult.message] carries the reason. */
    FAILED,
}

/**
 * Result of a single [ArrRedownloadStep]. [message] carries a success note,
 * skip reason, or failure explanation for the UI.
 */
@Immutable
data class ArrRedownloadStepResult(
    val step: ArrRedownloadStep,
    val status: ArrRedownloadStepStatus,
    val message: String? = null,
)

/**
 * Outcome of a delete & re-download flow: the ordered list of per-step
 * results plus whether the flow ran to completion (no hard-gate failure).
 *
 * Best-effort across servers: when multiple servers resolve, the first server
 * to succeed on a step determines that step's result; failures on other
 * servers are swallowed (mirroring [com.raulshma.jellyplay.core.data.repository.ArrRepository.searchForTmdb]'s
 * fan-out contract). [steps] always has exactly one entry per [ArrRedownloadStep],
 * in execution order, so the UI can render a fixed 4-row progress list.
 */
@Immutable
data class ArrRedownloadResult(
    val steps: List<ArrRedownloadStepResult> = emptyList(),
    val isComplete: Boolean = false,
)

/**
 * Lightweight display-oriented summary written into RequestsUiState so the
 * bottom sheet does not need to carry the full [ArrQueueItem] (which exposes
 * raw client status strings used nowhere else in the UI).
 */
@Immutable
data class ArrDownloadSummary(
    val status: ArrDownloadStatus,
    val percent: Int,
    val sizeLeft: Long?,
    val timeLeft: String?,
)

/**
 * A resolved Sonarr series for the "Manage Series" screen: the owning server
 * plus the Sonarr-internal series id needed by all episode/season/series
 * operations. Produced by
 * [com.raulshma.jellyplay.core.data.repository.SonarrSeriesOperations.resolveSonarrSeries]
 * by probing each configured Sonarr server for a tvdb match.
 */
@Immutable
data class ArrSeriesResolution(
    /** The [ArrServerConfig.id] of the Sonarr instance that tracks this series. */
    val serverId: String,
    /** Sonarr's internal series id (the `id` on the `/series` resource). */
    val seriesId: Int,
    val title: String,
    val monitored: Boolean,
    /** On-disk root folder for the series (Sonarr `path`). Null when absent. */
    val path: String? = null,
)

/**
 * A single episode for the "Manage Series" screen — the rich projection of
 * Sonarr's `/episode?seriesId=` rows, carrying enough to render a Sonarr-style
 * episode row (status badge, monitor toggle, file size/quality) and to act on
 * it (search by [id], delete by [episodeFileId], monitor by [id]).
 */
@Immutable
data class ArrSeriesEpisode(
    val id: Int,
    val seasonNumber: Int,
    val episodeNumber: Int,
    val absoluteEpisodeNumber: Int? = null,
    val title: String,
    val airDateUtc: String? = null,
    val overview: String? = null,
    val hasFile: Boolean = false,
    val monitored: Boolean = false,
    /** 0 when there is no file; drives the delete-file action. */
    val episodeFileId: Int = 0,
    val fileSizeBytes: Long? = null,
    val quality: String? = null,
) {
    /** True when a downloadable file is present (hasFile + a file id to delete). */
    val hasDownload: Boolean get() = hasFile && episodeFileId != 0
}

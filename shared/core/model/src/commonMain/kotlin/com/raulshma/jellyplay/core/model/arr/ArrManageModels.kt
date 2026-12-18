package com.raulshma.jellyplay.core.model.arr

import androidx.compose.runtime.Immutable

/** One root folder on an *arr instance (`GET /rootfolder`): a candidate library root with its free space. */
@Immutable
data class ArrRootFolderOption(
    val path: String,
    /** Bytes free on the folder's volume; null when the instance did not report it. */
    val freeSpaceBytes: Long? = null,
    val accessible: Boolean = true,
)

/** One quality profile on an *arr instance (`GET /qualityprofile`). */
@Immutable
data class ArrQualityProfileOption(
    val id: Int,
    val name: String,
)

/**
 * Radarr's minimum-availability gate for a movie (the `minimumAvailability`
 * wire enum). [fromWire] is the lenient parse — unknown spellings read null
 * (display keeps the raw server word out of the UI entirely).
 */
@Immutable
enum class ArrMinimumAvailability(val wire: String) {
    ANNOUNCED("announced"),
    IN_CINEMAS("inCinemas"),
    RELEASED("released"),
    PRE_RELEASE("preRelease");

    companion object {
        fun fromWire(value: String?): ArrMinimumAvailability? =
            entries.firstOrNull { it.wire.equals(value, ignoreCase = true) }
    }
}

/** Sonarr's series-type spelling (`seriesType` on the resource + add body). */
@Immutable
enum class ArrSeriesType(val wire: String) {
    STANDARD("standard"),
    DAILY("daily"),
    ANIME("anime");

    companion object {
        fun fromWire(value: String?): ArrSeriesType? =
            entries.firstOrNull { it.wire.equals(value, ignoreCase = true) }
    }
}

/**
 * A resolved Radarr movie for the "Manage Movie" screen: the owning server
 * plus every field the management UI renders or edits. Produced by
 * `RadarrMovieOperations.resolveRadarrMovie` by probing each configured
 * Radarr server for a tmdb match (the [ArrSeriesResolution] mirror).
 */
@Immutable
data class ArrMovieResolution(
    /** The [ArrServerConfig.id] of the Radarr instance that tracks this movie. */
    val serverId: String,
    /** Radarr's internal movie id (the `id` on the `/movie` resource). */
    val movieId: Int,
    val title: String,
    val monitored: Boolean,
    val hasFile: Boolean,
    /** On-disk file id; 0 when no file exists. */
    val movieFileId: Int = 0,
    /** Linked file's size in bytes; null without a file. */
    val fileSizeBytes: Long? = null,
    /** Linked file's quality display name (e.g. "WEBDL-1080p"); null without a file. */
    val quality: String? = null,
    /** The assigned quality profile id; null when the instance did not report one. */
    val qualityProfileId: Int? = null,
    /** On-disk movie folder (Radarr `path`); null when absent. */
    val path: String? = null,
    val minimumAvailability: ArrMinimumAvailability? = null,
)

/** The add-to-Radarr verb's inputs (the Manage/Add sheet's confirm payload). */
@Immutable
data class ArrAddMovieRequest(
    val tmdbId: Int,
    /** Target server id; null = the first resolved Radarr server. */
    val serverId: String? = null,
    val qualityProfileId: Int,
    val rootFolderPath: String,
    val monitored: Boolean = true,
    val minimumAvailability: ArrMinimumAvailability = ArrMinimumAvailability.RELEASED,
    /** Queue a `MoviesSearch` right after adding (Radarr's `addOptions.searchForMovie`). */
    val searchForMovie: Boolean = true,
)

/** The add-to-Sonarr verb's inputs (the Manage/Add sheet's confirm payload). */
@Immutable
data class ArrAddSeriesRequest(
    val tvdbId: Int,
    /** Target server id; null = the first resolved Sonarr server. */
    val serverId: String? = null,
    val qualityProfileId: Int,
    val rootFolderPath: String,
    val monitored: Boolean = true,
    val seasonFolder: Boolean = true,
    val seriesType: ArrSeriesType = ArrSeriesType.STANDARD,
    /** Queue a `SeriesSearch` right after adding (Sonarr's `addOptions.searchForMissingEpisodes`). */
    val searchForMissingEpisodes: Boolean = true,
)

/**
 * The picker inputs for one *arr instance (root folders + quality profiles),
 * fetched per server so the Add sheet can offer the chosen instance's real
 * vocabulary. [kind] rides along so one list can serve both sheets.
 */
@Immutable
data class ArrServerOptions(
    val serverId: String,
    val serverName: String,
    val kind: ArrServiceKind,
    val rootFolders: List<ArrRootFolderOption> = emptyList(),
    val qualityProfiles: List<ArrQualityProfileOption> = emptyList(),
)

/**
 * One title's standing on one *arr instance — the admin status dropdown's
 * row model (green/amber/gray dot + counts + size + mapped path).
 */
@Immutable
data class ArrTitleStatusRow(
    val serverId: String,
    val serverName: String,
    val kind: ArrServiceKind,
    val state: ArrTitleStatus,
    /** Linked file size (movie) or summed episode-file size (series); null when no file/stateless. */
    val fileSizeBytes: Long? = null,
    /** Series downloaded-episode count; null on movie rows. */
    val downloadedEpisodes: Int? = null,
    /** Series monitored-episode count; null on movie rows. */
    val totalEpisodes: Int? = null,
    /** The instance's on-disk path (mapped through path mappings when one covers it). */
    val path: String? = null,
    /** The *arr web UI path for this title (`/movie/{id}` / `/series/{id}`); null untracked. */
    val webPath: String? = null,
)

/** The dropdown dot's three verdicts plus the could-not-ask state. */
@Immutable
enum class ArrTitleStatus {
    /** Tracked with a file (movie hasFile / series episodes downloaded). */
    DOWNLOADED,

    /** Tracked but missing its file(s) — also a series with some-but-not-all episodes. */
    MISSING,

    /** The instance does not track this title. */
    UNTRACKED,

    /** The instance could not be asked (resolution/transport failure). */
    UNREACHABLE,
}

/**
 * What an item-menu release search targets — the media-keyed identity the
 * details sheet opens with (the queue sheet's `ArrQueueItem` mirror for
 * titles that may have no queue row at all).
 */
@Immutable
data class ArrReleaseTarget(
    val kind: ArrServiceKind,
    /** Display title (the menu's item name) — the sheet header's fallback. */
    val title: String,
    val tmdbId: Int? = null,
    /** The SERIES tvdb id (Sonarr's resolution key) — null on episode/season targets until the holder resolves it from [seriesId]. */
    val tvdbId: Int? = null,
    /** Jellyfin parent-series id for episode/season targets (the tvdb resolver's input). */
    val seriesId: String? = null,
    val seasonNumber: Int? = null,
    val episodeNumber: Int? = null,
) {
    /** The `S{n}` season-pack label; null outside season targets. */
    val seasonLabel: String? get() = seasonNumber?.let { "S$it" }
}

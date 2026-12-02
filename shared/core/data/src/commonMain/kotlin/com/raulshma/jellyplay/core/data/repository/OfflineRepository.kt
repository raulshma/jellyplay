package com.raulshma.jellyplay.core.data.repository

import com.raulshma.jellyplay.core.model.OfflineMediaItem
import com.raulshma.jellyplay.core.model.MediaItem
import com.raulshma.jellyplay.core.model.OfflineSyncState
import com.raulshma.jellyplay.core.model.OfflineSyncUpdate
import kotlinx.coroutines.flow.Flow

interface OfflineRepository {
    fun getOfflineLibrary(): Flow<List<OfflineMediaItem>>

    /**
     * Every downloaded episode in one reactive query (season/index ordered per
     * series), with download rows joined and local artwork resolved — the data
     * source behind the offline home's Continue Watching / Next Up rows.
     * Episodes are excluded from [getOfflineLibrary] by design (top-level
     * browse shows series, not loose episodes).
     */
    fun getOfflineEpisodes(): Flow<List<OfflineMediaItem>>

    /**
     * The [getOfflineLibrary] subset that belongs to one server library folder
     * ([folderId] matched against the offline row's `parentId` — see
     * [com.raulshma.jellyplay.core.database.dao.OfflineMediaDao.getTopLevelItemsInLibrary]
     * for the matching semantics). Data source behind the library screen's
     * "Downloaded" filter.
     */
    fun getOfflineLibraryInFolder(folderId: String): Flow<List<OfflineMediaItem>>

    fun getSeasonsForSeries(seriesId: String): Flow<List<OfflineMediaItem>>
    fun getEpisodesForSeason(seasonId: String): Flow<List<OfflineMediaItem>>

    /**
     * Every episode under [seriesId] in one query (season/index ordered — the
     * same order the per-season [getEpisodesForSeason] flows produce when
     * concatenated), with download rows joined and local artwork resolved.
     * One-shot for detail/catalogue paths that previously materialized one
     * flow chain per season.
     */
    suspend fun getEpisodesForSeries(seriesId: String): List<OfflineMediaItem>

    /**
     * Returns the single offline item for [id] as a reactive flow, with the
     * matching download row joined (status/bytes/size/path). Used by the
     * offline detail screen so it reflects download progress live.
     */
    fun getOfflineDetail(id: String): Flow<OfflineMediaItem?>

    /**
     * Returns the direct children of [parentId] (e.g. album tracks), with the
     * matching download rows joined. Ordered by `indexNumber` ascending.
     */
    fun getChildren(parentId: String): Flow<List<OfflineMediaItem>>

    suspend fun getOfflineItem(id: String): OfflineMediaItem?

    fun getOfflineItemCount(): Flow<Int>
    suspend fun deleteOfflineItem(id: String)
    suspend fun deleteOfflineSeries(seriesId: String)
    suspend fun deleteOfflineSeason(seasonId: String)
    suspend fun cleanupOrphans()

    /**
     * Records playback progress for a downloaded item so it can be shown on the
     * downloads UI and resumed while offline. Independent of the
     * server sync path (which continues when online). No-op if the item isn't
     * in the offline store.
     *
     * @param itemId the downloaded media item id.
     * @param positionTicks the current playback position in Jellyfin ticks, or
     *   null to leave the existing position untouched.
     * @param percentage 0–100 played fraction. When `>=` the watched threshold
     *   the item is marked played.
     * @param isPlayed when true, marks the item as fully watched.
     */
    suspend fun updatePlaybackProgress(
        itemId: String,
        positionTicks: Long?,
        percentage: Double,
        isPlayed: Boolean,
    )

    /**
     * Applies a played/unplayed flip to [itemId] and every offline row in its
     * hierarchy (its children, seasons, and episodes). Mirrors the Jellyfin
     * `markPlayedItem` / `markUnplayedItem` endpoint cascade into the local
     * offline store so the offline screens stay consistent with server state
     * when the user marks a season or series played/unplayed online.
     *
     * No-op if the item (and its hierarchy) isn't in the offline store — the
     * underlying UPDATE matches zero rows.
     *
     * @param itemId the item id (episode, season, or series).
     * @param isPlayed when true, marks the hierarchy as fully watched; when
     *   false, resets position/percentage and clears lastPlayedDate.
     */
    suspend fun applyPlayedState(itemId: String, isPlayed: Boolean)

    /**
     * Applies a favorite / unfavorite flip to [itemId] in the local offline
     * store. Favorite is per-item (no hierarchy cascade), mirroring the
     * Jellyfin favorite endpoints' single-item scope. No-op if the item isn't
     * in the offline store — the underlying UPDATE matches zero rows.
     *
     * @param itemId the item id.
     * @param isFavorite when true, marks the item as a favorite; when false,
     *   clears the favorite flag.
     */
    suspend fun applyFavoriteState(itemId: String, isFavorite: Boolean)

    /**
     * Search the on-device downloaded library by free-text query. Matches
     * against [OfflineMediaItem.name], [OfflineMediaItem.seriesName] and
     * [OfflineMediaItem.seasonName] (case-insensitive substring). Returns
     * up to [limit] results ordered with prefix matches first then
     * alphabetically. Returns an empty list for blank or too-short queries.
     */
    suspend fun searchOffline(query: String, limit: Int = 20): List<OfflineMediaItem>

    /**
     * Offline "More like this": on-device titles sharing a genre (then studio)
     * with [currentId], for a LOCAL-origin detail screen so offline browsing
     * isn't an island. De-duplicated by id, capped at [limit], returned as
     * [MediaItem]s (local artwork resolved) so the detail screen's existing
     * related-items row renders them unchanged. Empty when nothing matches.
     */
    suspend fun getLocalRelated(
        currentId: String,
        genres: List<String>,
        studios: List<String>,
        limit: Int = 12,
    ): List<MediaItem>

    /**
     * Reactive freshness state for an offline item, projected from the persisted
     * sync-baseline columns. Drives the offline-detail "update available" badge
     * with zero network — the flags are written by [OfflineSyncManager]'s check
     * / resync paths and re-emit here as they flip.
     */
    fun getOfflineSyncState(id: String): Flow<OfflineSyncState?>

    /** Reactive count of items flagged for a metadata/image resync. */
    fun getUpdatesCount(): Flow<Int>

    /** Reactive list of items flagged for resync, for the downloads resync sheet. */
    fun getItemsWithUpdates(): Flow<List<OfflineSyncUpdate>>

    /** Snapshot ids of all offline items (top-level + episodes), for batch checks. */
    suspend fun getDownloadedItemIds(): List<String>
}

/**
 * The downloads screen's series-artwork read family: one batched projection
 * read instead of a [OfflineRepository.getOfflineItem] round-trip per series.
 * A narrow collaborator beside [OfflineRepository] (its surface ratchet keeps
 * the offline-library seam closed), implemented by the same
 * [OfflineRepositoryImpl] single.
 */
interface SeriesArtReads {
    /**
     * The resolved series-artwork values behind the downloads screen's group
     * headers, keyed by raw series id. Rows whose persisted
     * poster is blank or a remote URL still ride the artwork resolver's
     * fallback ladder (the series artifact beside a downloaded episode's dir,
     * the original value preserved when no artifact exists), so an entry
     * carries exactly what [OfflineRepository.getOfflineItem] would render; a
     * series with no offline row is simply absent.
     */
    suspend fun getSeriesArt(seriesIds: List<String>): Map<String, ResolvedSeriesArt>
}

/**
 * The resolved artwork values for one series row — the repository-boundary
 * shape behind [SeriesArtReads.getSeriesArt]: [posterPath] as the artwork
 * resolver leaves it (a local path when the row or its artifact fallback has
 * one, the row's original value — possibly a still-working remote URL —
 * preserved otherwise) and the row's [blurHashPrimary], which resolution
 * never touches.
 */
data class ResolvedSeriesArt(
    val posterPath: String?,
    val blurHashPrimary: String?,
)

/**
 * Narrow watched-predicate batch read beside [OfflineRepository] (whose surface
 * ratchet keeps the offline-library seam closed), implemented by the same
 * [OfflineRepositoryImpl] single. Used by `PlaybackOutboxDrainerImpl` so
 * deriving played flips skips full metadata blob decodes and artwork resolution.
 */
interface OfflineWatchedReads {
    /**
     * Returns the subset of [itemIds] whose offline mirror row currently reads
     * as watched (`isPlayed || isWatchedPercentage(playedPercentage)`).
     */
    suspend fun getWatchedItemIds(itemIds: List<String>): Set<String>
}

package com.raulshma.jellyplay.core.data.repository

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import com.raulshma.jellyplay.core.concurrency.DEFAULT_FANOUT_PARALLELISM
import com.raulshma.jellyplay.core.concurrency.mapConcurrent
import com.raulshma.jellyplay.core.data.sync.toOfflineSyncState
import com.raulshma.jellyplay.core.data.sync.toOfflineSyncUpdate
import com.raulshma.jellyplay.core.data.util.SQLITE_HOST_VARIABLE_CHUNK_SIZE
import com.raulshma.jellyplay.core.model.TimeSource
import com.raulshma.jellyplay.core.datastore.toEnumOrNull
import com.raulshma.jellyplay.core.database.JellyPlayDatabase
import com.raulshma.jellyplay.core.database.dao.DownloadDao
import com.raulshma.jellyplay.core.database.dao.OfflineDownloadJoinRow
import com.raulshma.jellyplay.core.database.dao.OfflineMediaDao
import com.raulshma.jellyplay.core.database.dao.OfflineMediaListWithPlayback
import com.raulshma.jellyplay.core.database.dao.PlaybackStateDao
import com.raulshma.jellyplay.core.database.dao.SeriesSizeAggregate
import com.raulshma.jellyplay.core.database.dao.SyncBaselineDao
import com.raulshma.jellyplay.core.database.dao.UnplayedCountRow
import com.raulshma.jellyplay.core.database.entity.DownloadEntity
import com.raulshma.jellyplay.core.model.ExternalUrl
import com.raulshma.jellyplay.core.model.ChapterInfo
import com.raulshma.jellyplay.core.model.MediaType
import com.raulshma.jellyplay.core.model.OfflineMediaItem
import com.raulshma.jellyplay.core.model.MediaItem
import com.raulshma.jellyplay.core.model.OFFLINE_WATCHED_THRESHOLD_PERCENT
import com.raulshma.jellyplay.core.model.isWatchedPercentage
import com.raulshma.jellyplay.core.model.toMediaItem
import com.raulshma.jellyplay.core.model.OfflinePersonInfo
import com.raulshma.jellyplay.core.model.OfflineSyncState
import com.raulshma.jellyplay.core.model.OfflineSyncUpdate
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneId
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.serializer
import androidx.collection.LruCache

/**
 * Minimum query length (in characters) before offline search is performed.
 * Anything shorter would match too many unrelated items.
 */
const val MIN_OFFLINE_SEARCH_LENGTH: Int = 2

/**
 * Joins a metadata row's model with its `downloads` row (null when absent) —
 * the shape every download-aware read path projects: path + status + byte
 * counters, all defaulting when there is no download.
 */
private fun OfflineMediaItem.withDownload(download: DownloadEntity?): OfflineMediaItem = copy(
    downloadPath = download?.downloadPath,
    downloadStatus = download?.status.toEnumOrNull(),
    downloadedBytes = download?.downloadedBytes ?: 0L,
    totalSizeBytes = download?.totalSizeBytes ?: 0L,
)

private fun OfflineMediaItem.withDownload(download: OfflineDownloadJoinRow?): OfflineMediaItem = copy(
    downloadPath = download?.downloadPath,
    downloadStatus = download?.status.toEnumOrNull(),
    downloadedBytes = download?.downloadedBytes ?: 0L,
    totalSizeBytes = download?.totalSizeBytes ?: 0L,
)

@OptIn(ExperimentalCoroutinesApi::class)
class OfflineRepositoryImpl constructor(
    private val offlineMediaDao: OfflineMediaDao,
    private val playbackStateDao: PlaybackStateDao,
    private val syncBaselineDao: SyncBaselineDao,
    private val downloadDao: DownloadDao,
    private val database: JellyPlayDatabase,
    /** Clock seam for the `lastPlayedDate` stamps (updatePlaybackProgress / applyPlayedState). */
    private val timeSource: TimeSource,
    /**
     * The ADR-0015 un-arm edge: the three delete scopes below are
     * LIST-MANAGEMENT deletions (offline-library item/series/season remove —
     * the OfflineDeleteActions fan-in), so they run the zero-rows clear through
     * the store's single member ([SeriesDownloadPolicyStore.clearSeriesArmIfNoDownloads]
     * — the rule's one body), unlike the watch-boundary deletion funnels which
     * never do. LAZY to break the construction cycle this edge sits inside
     * (the DesktopDownloadManager's Lazy<DownloadRepository> precedent): the
     * store binding resolves DownloadRepositoryImpl, whose construction graph
     * reaches back into this repository through EpisodeCatalogueImpl — an
     * eager store edge recursed Koin single resolution to stack overflow.
     * Memoizing kotlin.Lazy defers resolution to the first delete, when both
     * process-lifetime singles are long constructed.
     */
    private val policyStore: Lazy<SeriesDownloadPolicyStore>,
    /**
     * Dispatcher running downstream mapping, download joins, and
     * `distinctUntilChanged` transforms on reactive offline flows off the UI
     * collector thread.
     */
    private val computeDispatcher: CoroutineDispatcher = Dispatchers.Default,
) : OfflineRepository, SeriesArtReads, OfflineWatchedReads {

    /**
     * The shared deletion choreography (see the class KDoc for the six-step
     * ordering spec) — the one implementation behind this repo's three delete
     * scopes and DownloadRepositoryImpl.cleanupDownloadFiles. Only the DAO
     * query + metadata delete targets differ per scope, so they stay at the
     * call sites.
     */
    private val deletionCore = OfflineDeletionCore(
        database = database,
        downloadDao = downloadDao,
        offlineMediaDao = offlineMediaDao,
        playbackStateDao = playbackStateDao,
        syncBaselineDao = syncBaselineDao,
    )

    /**
     * The disk-backed artwork-resolution subsystem (poster/backdrop/cast with
     * its memo cache and series prefetch ladders) — extracted verbatim so this
     * repo keeps only the flow choreography (see [OfflineArtworkResolver]).
     * Constructed from this class's own constructor dependencies (the
     * [OfflineDeletionCore] precedent), so the public constructor is unchanged.
     * The delete scopes below hand [OfflineArtworkResolver.evictMemo] to the
     * deletion core as their `evictArtworkMemo` hook.
     */
    private val artworkResolver = OfflineArtworkResolver(
        offlineMediaDao = offlineMediaDao,
        downloadDao = downloadDao,
    )

    override fun getOfflineDetail(id: String): Flow<OfflineMediaItem?> =
        offlineMediaDao.getByIdWithPlaybackFlow(id).flatMapLatest { row ->
            if (row == null) {
                flowOf(null)
            } else {
                downloadDao.getDownloadByMediaItemIdFlow(id).flatMapLatest { download ->
                    val item = row.toOfflineMediaItem().withDownload(download)
                    // Resolve disk-backed local artwork for every media type so
                    // the offline detail hero/poster render without network.
                    // Covers legacy rows (remote URLs written before local-file
                    // persistence) and image-write-failure fallbacks — the
                    // resolver substitutes an existing local file when one is
                    // beside the download, else preserves the original value.
                    flow<OfflineMediaItem?> { emit(withContext(Dispatchers.IO) { artworkResolver.resolveItemArtwork(item) }) }
                }.distinctUntilChanged()
            }
        }.distinctUntilChanged()
            .flowOn(computeDispatcher)

    override fun getChildren(parentId: String): Flow<List<OfflineMediaItem>> =
        offlineMediaDao.getChildrenByParent(parentId).flatMapLatest { rows ->
            rowsWithDownloadsAndArtwork(rows)
        }.distinctUntilChanged()
            .flowOn(computeDispatcher)

    override fun getOfflineLibrary(): Flow<List<OfflineMediaItem>> =
        offlineMediaDao.getTopLevelItems().flatMapLatest { rows ->
            buildOfflineLibrary(rows)
        }.distinctUntilChanged()
            .flowOn(computeDispatcher)

    override fun getOfflineLibraryInFolder(folderId: String): Flow<List<OfflineMediaItem>> =
        offlineMediaDao.getTopLevelItemsInLibrary(folderId).flatMapLatest { rows ->
            buildOfflineLibrary(rows)
        }.distinctUntilChanged()
            .flowOn(computeDispatcher)

    override fun getOfflineEpisodes(): Flow<List<OfflineMediaItem>> =
        offlineMediaDao.getDownloadedEpisodes().flatMapLatest { rows ->
            // No series-backdrop substitution here (issue #147 image parity):
            // this flow feeds ONLY the offline home's Continue Watching / Next
            // Up rows, whose online counterparts ask the server for the
            // EPISODE's backdrop and fall back to its primary thumb. Keeping
            // the episode's own backdrop (or null) makes the offline wide card
            // fall back to the episode primary through the same chain, instead
            // of showing the series backdrop the online row never shows. The
            // detail hero keeps the substitution — see resolveEpisodeArtwork.
            rowsWithDownloadsAndArtwork(rows, episodeSeriesArtworkFallback = false)
        }.distinctUntilChanged()
            .flowOn(computeDispatcher)

    /**
     * Assembles the browsable offline library (download rows joined, series
     * sizes aggregated from episodes, local artwork resolved) from a set of
     * top-level metadata rows. Shared by the whole-library and per-library-folder
     * variants — only the row source differs.
     */
    private fun buildOfflineLibrary(rows: List<OfflineMediaListWithPlayback>): Flow<List<OfflineMediaItem>> {
        if (rows.isEmpty()) {
            return kotlinx.coroutines.flow.flowOf(emptyList())
        }
        // Partition top-level ids by type: SERIES has no `downloads`
        // row of its own (episodes are downloaded individually, each
        // carrying `seriesId`), so its size must be aggregated from its
        // episodes. Movies/standalone audio keep the direct per-row
        // join. Querying each partition only by the ids it can match
        // avoids a wasted left-join against every series id.
        val seriesIds = rows.asSequence()
            .filter { it.mediaType == MediaType.SERIES.name }
            .map { it.id }
            .toList()
        val directIds = rows.asSequence()
            .filter { it.mediaType != MediaType.SERIES.name }
            .map { it.id }
            .toList()
        // Map metadata rows to models once per metadata emission: the
        // mapping depends solely on offline_media/playback_state
        // columns, so re-running it inside the combine below would only
        // repeat the CSV splits on every downloads re-emission
        // (2 s progress ticks during transfers). The combine instead
        // projects just the download-derived fields onto these items
        // via cheap data-class copies.
        val baseItems = rows.map { it.toOfflineMediaItem() }
        val directDownloadsFlow: Flow<Map<String, OfflineDownloadJoinRow>> =
            downloadsByItemIdsFlow(directIds)
        val seriesAggregatesFlow: Flow<Map<String, SeriesSizeAggregate>> =
            if (seriesIds.isEmpty()) {
                flowOf(emptyMap())
            } else {
                downloadDao.getSeriesSizeAggregatesFlow(seriesIds)
                    .map { it.associateBy { a -> a.seriesId } }
            }
        // Unwatched downloaded-episode count per series — feeds the series
        // cards' unwatched-count badge (the offline stand-in for the server's
        // `userData.unplayedItemCount`, which is never persisted). Reactive on
        // playback_state writes, so the badge follows offline watching. The
        // same counting rule grouped by season feeds the detail seasons list
        // (see [getSeasonsForSeries]).
        val unplayedBySeries: Flow<Map<String, Int>> =
            unplayedCountsFlow(seriesIds, offlineMediaDao::getUnplayedEpisodeCountsBySeriesFlow)
        // Combine the maps so the summary re-emits as episode
        // downloads progress (Room re-emits each Flow on writes to its
        // tables). SERIES rows take their bytes from the aggregate;
        // everything else from its direct download row. Both branches
        // are cheap copies over the pre-mapped items — only the
        // download-derived fields are re-projected.
        return combine(directDownloadsFlow, seriesAggregatesFlow, unplayedBySeries) { downloadMap, aggregateMap, unplayedMap ->
            baseItems.map { item ->
                if (item.mediaType == MediaType.SERIES) {
                    val agg = aggregateMap[item.id]
                    item.copy(
                        downloadedBytes = agg?.downloadedBytes ?: 0L,
                        totalSizeBytes = agg?.totalSizeBytes ?: 0L,
                        unplayedEpisodeCount = unplayedMap[item.id],
                        downloadedEpisodeCount = agg?.episodeCount?.takeIf { it > 0 },
                    )
                } else {
                    item.withDownload(downloadMap[item.id])
                }
            }
        }.distinctUntilChanged()
            .flatMapLatest { items -> flow { emit(artworkResolver.resolveArtworkList(items)) } }
    }

    /**
     * Rows → items with downloads joined and local artwork resolved — the one
     * shape behind every reactive offline browse flow (whole library, per-folder,
     * episodes, children). The downloads lookup is chunked: SQLite on Android
     * < 12 caps host variables at 999, and the episode paths can exceed that
     * on long-running libraries.
     *
     * [episodeSeriesArtworkFallback] toggles the episode→series artwork
     * substitution (see [resolveEpisodeArtwork]); only the offline home's
     * episodes flow passes false — see [getOfflineEpisodes].
     */
    private fun rowsWithDownloadsAndArtwork(
        rows: List<OfflineMediaListWithPlayback>,
        episodeSeriesArtworkFallback: Boolean = true,
    ): Flow<List<OfflineMediaItem>> {
        val baseItems = rows.map { it.toOfflineMediaItem() }
        if (baseItems.isEmpty()) return flowOf(emptyList())
        return downloadsByItemIdsFlow(baseItems.map { it.id })
            .map { downloadMap -> baseItems.map { it.withDownload(downloadMap[it.id]) } }
            .distinctUntilChanged()
            .flatMapLatest { items ->
                flow { emit(artworkResolver.resolveArtworkList(items, episodeSeriesArtworkFallback)) }
            }
    }

    private fun downloadsByItemIdsFlow(ids: List<String>): Flow<Map<String, OfflineDownloadJoinRow>> =
        if (ids.isEmpty()) {
            flowOf(emptyMap())
        } else {
            combine(ids.chunked(SQLITE_HOST_VARIABLE_CHUNK_SIZE).map { chunk ->
                downloadDao.getDownloadJoinRowsByMediaItemIdsFlow(chunk)
                    .map { list -> list.associateBy { it.mediaItemId } }
            }) { maps -> maps.reduce { acc, map -> acc + map } }
        }

    /**
     * Unwatched downloaded-episode counts keyed by the query's grouped id —
     * shared by the per-series ([buildOfflineLibrary]) and per-season
     * ([getSeasonsForSeries]) badge projections. Empty map when [ids] is
     * empty (no query at all). Chunked like [downloadsByItemIdsFlow]: a whole
     * library of downloaded series can exceed SQLite's host-variable cap.
     */
    private fun unplayedCountsFlow(
        ids: List<String>,
        query: (List<String>, Double) -> Flow<List<UnplayedCountRow>>,
    ): Flow<Map<String, Int>> =
        if (ids.isEmpty()) {
            flowOf(emptyMap())
        } else {
            combine(ids.chunked(SQLITE_HOST_VARIABLE_CHUNK_SIZE).map { chunk ->
                query(chunk, OFFLINE_WATCHED_THRESHOLD_PERCENT)
                    .map { rows -> rows.associate { it.groupedId to it.unplayedCount } }
            }) { maps -> maps.reduce { acc, map -> acc + map } }
        }

    private suspend fun downloadsByItemIds(ids: List<String>): Map<String, OfflineDownloadJoinRow> =
        ids.chunked(SQLITE_HOST_VARIABLE_CHUNK_SIZE)
            .flatMap { downloadDao.getDownloadJoinRowsByMediaItemIds(it) }
            .associateBy { it.mediaItemId }

    override fun getSeasonsForSeries(seriesId: String): Flow<List<OfflineMediaItem>> =
        offlineMediaDao.getSeasonsForSeries(seriesId).flatMapLatest { rows ->
            val baseItems = rows.map { it.toOfflineMediaItem() }
            // Per-season unwatched counts — the season rows' offline stand-in
            // for the server's `userData.unplayedItemCount` (never persisted),
            // so the offline detail screen's season rows badge like the online
            // ones. The seasons query reads the same ⟕ view, so it re-emits on
            // playback_state writes either way; the counts flow re-emits too.
            seasonUnplayedCountsFlow(baseItems).map { unplayedMap ->
                baseItems.map { item ->
                    if (item.mediaType == MediaType.SEASON) {
                        item.copy(unplayedEpisodeCount = unplayedMap[item.id])
                    } else {
                        item
                    }
                }
            }.flatMapLatest { items -> flow { emit(artworkResolver.resolveArtworkList(items)) } }
        }.distinctUntilChanged()
            .flowOn(computeDispatcher)

    /**
     * Unwatched downloaded-episode count per SEASON row — empty map when the
     * list has no seasons (no query at all). Same counting rule as the
     * per-series projection in [buildOfflineLibrary], keyed by season.
     */
    private fun seasonUnplayedCountsFlow(items: List<OfflineMediaItem>): Flow<Map<String, Int>> {
        val seasonIds = items.asSequence()
            .filter { it.mediaType == MediaType.SEASON }
            .map { it.id }
            .toList()
        return unplayedCountsFlow(seasonIds, offlineMediaDao::getUnplayedEpisodeCountsBySeasonFlow)
    }

    override fun getEpisodesForSeason(seasonId: String): Flow<List<OfflineMediaItem>> =
        offlineMediaDao.getEpisodesForSeason(seasonId).flatMapLatest { rows ->
            rowsWithDownloadsAndArtwork(rows)
        }.distinctUntilChanged()
            .flowOn(computeDispatcher)

    override suspend fun getEpisodesForSeries(seriesId: String): List<OfflineMediaItem> {
        val rows = offlineMediaDao.getEpisodesForSeries(seriesId)
        if (rows.isEmpty()) return emptyList()
        val downloadMap = downloadsByItemIds(rows.map { it.id })
        return artworkResolver.resolveArtworkList(rows.map { row ->
            row.toOfflineMediaItem().withDownload(downloadMap[row.id])
        })
    }

    override suspend fun getOfflineItem(id: String): OfflineMediaItem? =
        offlineMediaDao.getByIdWithPlayback(id)?.toOfflineMediaItem()
            ?.let { withContext(Dispatchers.IO) { artworkResolver.resolveItemArtwork(it) } }

    override suspend fun getSeriesArt(seriesIds: List<String>): Map<String, ResolvedSeriesArt> {
        if (seriesIds.isEmpty()) return emptyMap()
        return buildMap {
            // Chunked like downloadsByItemIds: a whole library of downloaded
            // series can exceed SQLite's host-variable cap.
            for (row in seriesIds.chunked(SQLITE_HOST_VARIABLE_CHUNK_SIZE)
                .flatMap { offlineMediaDao.getSeriesArtRows(it) }
            ) {
                val poster = row.posterPath
                val art = if (artworkResolver.needsArtworkResolution(poster)) {
                    // The blank/remote rows keep the per-item resolution step
                    // (the series artifact beside a downloaded episode's dir,
                    // the original value preserved when none exists) — the
                    // batched read narrows the N round-trips to exactly them.
                    getOfflineItem(row.id)?.let {
                        ResolvedSeriesArt(it.posterPath, it.blurHashPrimary)
                    }
                } else {
                    ResolvedSeriesArt(poster, row.blurHashPrimary)
                }
                if (art != null) put(row.id, art)
            }
        }
    }

    override suspend fun getWatchedItemIds(itemIds: List<String>): Set<String> {
        if (itemIds.isEmpty()) return emptySet()
        return buildSet {
            for (chunk in itemIds.distinct().chunked(SQLITE_HOST_VARIABLE_CHUNK_SIZE)) {
                for (row in offlineMediaDao.getWatchedProjectionRows(chunk)) {
                    val isPlayed = row.isPlayed ?: false
                    val playedPercentage = row.playedPercentage ?: 0.0
                    if (isPlayed || isWatchedPercentage(playedPercentage)) {
                        add(row.id)
                    }
                }
            }
        }
    }

    override fun getOfflineItemCount(): Flow<Int> =
        offlineMediaDao.getOfflineItemCount()

    override suspend fun deleteOfflineItem(id: String) {
        val download = downloadDao.getDownloadByMediaItemId(id)
        deletionCore.delete(
            downloads = listOfNotNull(download),
            deleteMetadataRows = {
                offlineMediaDao.deleteById(id)
                playbackStateDao.deleteById(id)
                syncBaselineDao.deleteById(id)
            },
            evictArtworkMemo = { artworkResolver.evictMemo() },
        )
        // List-management scope (ADR-0015 decision 5): an episode remove that
        // empties its series un-arms it.
        download?.seriesId?.let { policyStore.value.clearSeriesArmIfNoDownloads(it) }
    }

    override suspend fun deleteOfflineSeries(seriesId: String) {
        // Union the direct seriesId lookup with the offline_media join so legacy
        // episode downloads (whose downloads.seriesId was never populated before
        // the series link was propagated at download time) are recovered and
        // cleaned up rather than orphaned alongside a deleted series.
        val downloads = (
            downloadDao.getDownloadsForSeries(seriesId) +
            downloadDao.getDownloadsForSeriesViaOfflineMedia(seriesId)
        ).distinctBy { it.id }
        deletionCore.delete(
            downloads = downloads,
            deleteMetadataRows = {
                offlineMediaDao.deleteBySeriesId(seriesId)
                playbackStateDao.deleteBySeriesId(seriesId)
                syncBaselineDao.deleteBySeriesId(seriesId)
            },
            evictArtworkMemo = { artworkResolver.evictMemo() },
            // Series-scoped artwork (${seriesId}_poster.jpg / _backdrop.jpg) lives
            // beside each downloaded episode; prune it from every episode dir now
            // that no row references the series anymore.
            cleanupSeriesArtwork = { dirs -> dirs.forEach { DownloadArtifacts.cleanupSeriesArtwork(it, seriesId) } },
        )
        // List-management scope (ADR-0015 decision 5): removing a series from
        // the offline library is the user revoking the whole series' intent —
        // the zero-rows check inside the clear is trivially true here, the
        // call just keeps every delete scope on the one un-arm rule.
        policyStore.value.clearSeriesArmIfNoDownloads(seriesId)
    }

    override suspend fun deleteOfflineSeason(seasonId: String) {
        // Same recovery join as the series scope, per season — see deleteOfflineSeries.
        val downloads = (
            downloadDao.getDownloadsForSeason(seasonId) +
            downloadDao.getDownloadsForSeasonViaOfflineMedia(seasonId)
        ).distinctBy { it.id }
        deletionCore.delete(
            downloads = downloads,
            deleteMetadataRows = {
                offlineMediaDao.deleteBySeasonId(seasonId)
                playbackStateDao.deleteBySeasonId(seasonId)
                syncBaselineDao.deleteBySeasonId(seasonId)
            },
            evictArtworkMemo = { artworkResolver.evictMemo() },
        )
        // List-management scope (ADR-0015 decision 5): the season's series stay
        // armed only if other seasons still have rows.
        downloads.mapNotNull { it.seriesId }.distinct().forEach { seriesId ->
            policyStore.value.clearSeriesArmIfNoDownloads(seriesId)
        }
    }

    override suspend fun cleanupOrphans() = deletionCore.pruneOrphans()

    /** Wall-clock `lastPlayedDate` stamp: the injected [timeSource]'s instant rendered in the
     *  system zone — the exact `OffsetDateTime.now()` shape the column has always carried. */
    private fun offsetNow(): OffsetDateTime =
        OffsetDateTime.ofInstant(Instant.ofEpochMilli(timeSource.nowEpochMillis()), ZoneId.systemDefault())

    override suspend fun updatePlaybackProgress(
        itemId: String,
        positionTicks: Long?,
        percentage: Double,
        isPlayed: Boolean,
    ) {
        // The targeted UPSERT's `WHERE id` matches nothing for a server-only
        // item (no playback row), so there is no existence guard here — the
        // INSERT branch is harmless because the repository only calls this for
        // items it has seeded.
        playbackStateDao.updatePlaybackProgress(
            itemId = itemId,
            positionTicks = positionTicks,
            percentage = percentage.coerceIn(0.0, 100.0),
            isPlayed = isPlayed,
            lastPlayedDate = offsetNow().toString(),
        )
    }

    override suspend fun applyPlayedState(itemId: String, isPlayed: Boolean) {
        // The batch UPSERT matches the item and every row in its hierarchy
        // (parentId / seasonId / seriesId resolved against offline_media),
        // mirroring Jellyfin's server-side cascade for markPlayedItem /
        // markUnplayedItem. Zero rows match for a non-downloaded item, so there
        // is no existence guard here. Stamp lastPlayedDate on mark-played
        // (matches server UserData semantics) and clear it on mark-unplayed so
        // the offline row reflects the reset.
        playbackStateDao.applyPlayedStateToHierarchy(
            itemId = itemId,
            isPlayed = isPlayed,
            lastPlayedDate = if (isPlayed) offsetNow().toString() else null,
        )
    }

    override suspend fun applyFavoriteState(itemId: String, isFavorite: Boolean) {
        // Favorite is per-item (no hierarchy cascade — the Jellyfin favorite
        // endpoints act on one item only), so this is a single-row UPSERT. Zero
        // rows match for a non-downloaded item, so there is no existence guard.
        playbackStateDao.applyFavoriteState(
            itemId = itemId,
            isFavorite = isFavorite,
        )
    }

    override suspend fun searchOffline(query: String, limit: Int): List<OfflineMediaItem> {
        val trimmed = query.trim()
        if (trimmed.length < MIN_OFFLINE_SEARCH_LENGTH || limit <= 0) return emptyList()
        // Escape LIKE wildcards in the user-supplied query so characters like
        // `%` and `_` are treated as literals. SQLite LIKE uses `\` as the
        // default escape character when the ESCAPE clause is supplied.
        val escaped = trimmed
            .replace("\\", "\\\\")
            .replace("%", "\\%")
            .replace("_", "\\_")
        val pattern = "%$escaped%"
        val prefixPattern = "$escaped%"
        return offlineMediaDao
            .search(pattern = pattern, prefixPattern = prefixPattern, limit = limit)
            .map { it.toOfflineMediaItem() }
    }

    override suspend fun getLocalRelated(
        currentId: String,
        genres: List<String>,
        studios: List<String>,
        limit: Int,
    ): List<MediaItem> {
        if (limit <= 0) return emptyList()
        val seen = HashSet<String>()
        val matches = ArrayList<OfflineMediaItem>()

        suspend fun addAll(rows: List<OfflineMediaListWithPlayback>) {
            for (row in rows) {
                val item = row.toOfflineMediaItem()
                if (seen.add(item.id)) {
                    matches.add(item)
                    if (matches.size >= limit) return
                }
            }
        }

        // Genre matches first (strongest signal); one query per genre because
        // Room cannot expand a list bind into multiple LIKE OR clauses. The
        // probes run CONCURRENTLY and merge in GENRE order, so the
        // dedup/limit walk below sees exactly the sequence the serial loop
        // produced — only the wall time shrinks. A early-limit leaves a few
        // extra local queries in flight; Room-local LIKE probes are cheap.
        val genreRows = Semaphore(DEFAULT_FANOUT_PARALLELISM).mapConcurrent(genres) { genre ->
            offlineMediaDao.getRelatedByGenre(currentId, genre, limit)
        }
        for (rows in genreRows) {
            if (matches.size >= limit) break
            addAll(rows)
        }
        // Studio fallback only when genre matches were sparse.
        if (matches.size < limit && studios.isNotEmpty()) {
            val studioRows = Semaphore(DEFAULT_FANOUT_PARALLELISM).mapConcurrent(studios) { studio ->
                offlineMediaDao.getRelatedByStudio(currentId, studio, limit)
            }
            for (rows in studioRows) {
                if (matches.size >= limit) break
                addAll(rows)
            }
        }
        if (matches.isEmpty()) return emptyList()
        return artworkResolver.resolveArtworkList(matches).map { it.toMediaItem() }
    }

    /**
     * Freshness reads project straight from the `sync_baseline` table via the
     * shared, lossless [toOfflineSyncState] / [toOfflineSyncUpdate] functions.
     * The decision + write persistence lives in `OfflineSyncManager`; the
     * projection is a single pure function shared by the read path (here, the
     * reactive DB-driven badge) and the write path's TTL / error short-circuits,
     * so the two can no longer drift. The repository surface is preserved so
     * existing consumers keep a stable seam.
     */
    override fun getOfflineSyncState(id: String): Flow<OfflineSyncState?> =
        syncBaselineDao.getBaselineFlow(id).map { row -> row?.toOfflineSyncState() }

    override fun getUpdatesCount(): Flow<Int> = syncBaselineDao.getUpdatesCount()

    override fun getItemsWithUpdates(): Flow<List<OfflineSyncUpdate>> =
        syncBaselineDao.getItemsWithUpdates().map { rows -> rows.map { it.toOfflineSyncUpdate() } }

    override suspend fun getDownloadedItemIds(): List<String> =
        offlineMediaDao.getDownloadedItemIds()

    // The entity → domain read mapper this class used to carry as a private
    // member (OfflineMediaWithPlayback → OfflineMediaItem) and its
    // safeMediaTypeOf helper live in OfflineMediaMappers.kt — the single owner
    // of the offline_media column semantics, shared with the write side in
    // [DownloadRepositoryImpl].
}

/** Reusable lenient Json for (de)serializing the offline JSON-blob columns. */
// Visibility: was `internal` in the legacy module; public since the move — the
// staying-legacy download paths (DownloadRepositoryImpl) + tests still call it.
public val offlineJson: Json = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
}

/**
 * Memoized encode/decode codec for one offline_media JSON-blob column.
 *
 * Single home for the null/garbage-tolerant decode + memo-cache shape every
 * blob column shares (cast, provider ids, external urls, chapters): the
 * library/episodes/season flows re-map every row on each Room re-emission
 * (2 s progress ticks during transfers), and the decodes are deterministic,
 * so equal inputs always yield equal outputs.
 */
internal class JsonBlobCodec<T : Any>(
    private val serializer: KSerializer<T>,
    private val fallback: T,
) {
    private val cache = LruCache<String, T>(512)
    /** Encodes [value] into the persisted JSON column form. */
    fun encode(value: T): String = offlineJson.encodeToString(serializer, value)

    /** Decodes [blob], tolerating null/blank/garbage by yielding [fallback]. */
    fun decode(blob: String?): T {
        if (blob.isNullOrBlank()) return fallback
        cache.get(blob)?.let { return it }
        val value = runCatching { offlineJson.decodeFromString(serializer, blob) }
            .getOrDefault(fallback)
        cache.put(blob, value)
        return value
    }
}

private inline fun <reified T : Any> jsonBlobCodec(fallback: T): JsonBlobCodec<T> =
    JsonBlobCodec(serializer(), fallback)

private val castCodec = jsonBlobCodec<List<OfflinePersonInfo>>(emptyList())
private val providerIdsCodec = jsonBlobCodec<Map<String, String>>(emptyMap())
private val externalUrlsCodec = jsonBlobCodec<List<ExternalUrl>>(emptyList())
private val chaptersCodec = jsonBlobCodec<List<ChapterInfo>>(emptyList())

/** Decodes a [peopleJson] blob into a cast list, tolerating null/garbage rows. */
internal fun decodeCast(peopleJson: String?): List<OfflinePersonInfo> =
    castCodec.decode(peopleJson)

/** Encodes a cast list into the persisted JSON column form. */
public fun encodeCast(people: List<OfflinePersonInfo>): String =
    castCodec.encode(people)

/** Encodes provider ids into the persisted JSON column form. */
public fun encodeProviderIds(providerIds: Map<String, String>): String =
    providerIdsCodec.encode(providerIds)

/** Decodes a [providerIdsJson] blob into a map, tolerating null/garbage. */
// Visibility: internal — OfflineMediaMappers' read side decodes the same column.
internal fun decodeProviderIds(providerIdsJson: String?): Map<String, String> =
    providerIdsCodec.decode(providerIdsJson)

/** Encodes external URLs into the persisted JSON column form. */
internal fun encodeExternalUrls(urls: List<ExternalUrl>): String =
    externalUrlsCodec.encode(urls)

/** Decodes a [externalUrlsJson] blob into a URL list, tolerating null/garbage. */
// Visibility: internal — OfflineMediaMappers' read side decodes the same column.
internal fun decodeExternalUrls(externalUrlsJson: String?): List<ExternalUrl> =
    externalUrlsCodec.decode(externalUrlsJson)

/** Encodes a chapter list into the persisted JSON column form. */
// Visibility: public since the move — the staying-legacy download paths + tests
// (e.g. legacy OfflineChaptersColumnTest) still call it cross-module.
public fun encodeChapters(chapters: List<ChapterInfo>): String =
    chaptersCodec.encode(chapters)

/** Decodes a [chaptersJson] blob into a chapter list, tolerating null/garbage. */
public fun decodeChapters(chaptersJson: String?): List<ChapterInfo> =
    chaptersCodec.decode(chaptersJson)

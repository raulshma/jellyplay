package com.raulshma.jellyplay.core.database.dao

import androidx.room3.Dao
import androidx.room3.Delete
import androidx.room3.Insert
import androidx.room3.OnConflictStrategy
import androidx.room3.Query
import androidx.room3.Update
import com.raulshma.jellyplay.core.database.entity.DownloadEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface DownloadDao {

    @Query("SELECT * FROM downloads ORDER BY createdAt DESC LIMIT :limit")
    fun getAllDownloads(limit: Int = 500): Flow<List<DownloadEntity>>

    /**
     * One-shot read of every download row, newest first — deliberately uncapped,
     * unlike [getAllDownloads]' 500-row UI window. The force-resync picker uses
     * this so a library larger than the UI window still offers all of its
     * downloaded items for resync.
     */
    @Query("SELECT * FROM downloads ORDER BY createdAt DESC")
    suspend fun getAllDownloadsSnapshot(): List<DownloadEntity>

    /**
     * One page of `COMPLETED` audio (`MUSIC`/`AUDIO`) downloads, newest
     * first. Resolves the page's filter, order, and window in one query
     * instead of fetching [getAllDownloads]' full 500-row window and
     * filtering/slicing it in Kotlin per request.
     */
    @Query("SELECT * FROM downloads WHERE status = 'COMPLETED' AND mediaType IN ('MUSIC', 'AUDIO') ORDER BY createdAt DESC LIMIT :limit OFFSET :offset")
    suspend fun getCompletedAudioDownloads(limit: Int, offset: Int): List<DownloadEntity>

    /** One page of `COMPLETED` book downloads, newest first — the audio ([getCompletedAudioDownloads]) precedent scoped to the reader's shelf. */
    @Query("SELECT * FROM downloads WHERE status = 'COMPLETED' AND mediaType = 'BOOK' ORDER BY createdAt DESC LIMIT :limit OFFSET :offset")
    suspend fun getCompletedBookDownloads(limit: Int, offset: Int): List<DownloadEntity>

    @Query("SELECT * FROM downloads WHERE id = :id")
    suspend fun getDownloadById(id: String): DownloadEntity?

    /**
     * Targeted single-column read of a download's status. The per-2-s progress
     * loop in DownloadWorker needs only this column to detect a pause/cancel
     * transition, not a full `SELECT *` (23 cols incl. downloadUrl /
     * errorMessage).
     */
    @Query("SELECT status FROM downloads WHERE id = :id")
    suspend fun getStatus(id: String): String?

    @Query("SELECT * FROM downloads WHERE mediaItemId = :mediaItemId")
    suspend fun getDownloadByMediaItemId(mediaItemId: String): DownloadEntity?

    @Query("SELECT * FROM downloads WHERE mediaItemId = :mediaItemId LIMIT 1")
    fun getDownloadByMediaItemIdFlow(mediaItemId: String): Flow<DownloadEntity?>

    @Query("SELECT COUNT(*) FROM downloads WHERE status IN ('PENDING', 'QUEUED', 'DOWNLOADING', 'PAUSED')")
    fun getActiveDownloadCount(): Flow<Int>

    /**
     * Count of downloads actively in flight — `PENDING`/`QUEUED`/`DOWNLOADING`
     * only (excludes `PAUSED`, which the summary counts as resolved). Used by the
     * download notification group summary so it collapses to one shade item and
     * dismisses itself when the last transfer finishes. Every other status set in
     * this DAO is deliberately different (e.g. [getActiveDownloadCount] also
     * counts `PAUSED`).
     */
    @Query("SELECT COUNT(*) FROM downloads WHERE status IN ('PENDING', 'QUEUED', 'DOWNLOADING')")
    suspend fun getInFlightDownloadCount(): Int

    /**
     * Reactive [getInFlightDownloadCount] — the same status set as a Flow. The
     * one observation seam of the download summary surface
     * ([com.raulshma.jellyplay.core.data.worker.DownloadSummarySurface]): Room
     * invalidation is table-level, so every progress write re-runs the COUNT and
     * the surface's `distinctUntilChanged` collapses same-count re-emissions —
     * callers must not re-issue [getInFlightDownloadCount] per tick.
     */
    @Query("SELECT COUNT(*) FROM downloads WHERE status IN ('PENDING', 'QUEUED', 'DOWNLOADING')")
    fun getInFlightDownloadCountFlow(): Flow<Int>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertDownload(download: DownloadEntity)

    @Update
    suspend fun updateDownload(download: DownloadEntity)

    @Delete
    suspend fun deleteDownload(download: DownloadEntity)

    @Query("DELETE FROM downloads WHERE id = :id")
    suspend fun deleteDownloadById(id: String)

    @Query("DELETE FROM downloads WHERE id IN (:ids)")
    suspend fun deleteDownloadsByIds(ids: List<String>)

    @Query("SELECT COALESCE(SUM(downloadedBytes), 0) FROM downloads WHERE status = 'COMPLETED'")
    suspend fun getTotalDownloadedBytes(): Long

    /**
     * Completed rows whose [DownloadEntity.completedAt] is older than
     * [cutoffMs] — the keep-days retention sweep's candidate read. The
     * `completedAt > 0` guard keeps never-completed rows (column default 0,
     * which every cutoff excludes anyway) out of the result explicitly. Full
     * rows: the caller deletes through the shared deletion choreography, which
     * needs the paths + ids. Served by the (status, completedAt) index.
     */
    @Query("SELECT * FROM downloads WHERE status = 'COMPLETED' AND completedAt > 0 AND completedAt < :cutoffMs")
    suspend fun getCompletedOlderThan(cutoffMs: Long): List<DownloadEntity>

    /**
     * Sum of [DownloadEntity.totalSizeBytes] over exactly [ids] — the
     * retention sweep's reclaimed-bytes read, taken before the rows are
     * deleted so the summary reports what the pass freed.
     */
    @Query("SELECT COALESCE(SUM(totalSizeBytes), 0) FROM downloads WHERE id IN (:ids)")
    suspend fun getTotalBytesFor(ids: List<String>): Long

    /**
     * One-statement completion write: final bytes + `COMPLETED` + the
     * completion timestamp the keep-days retention sweep ages on, with the
     * speed column zeroed, `retryCount` reset to 0, and `errorMessage` cleared
     * (folding the former `updateErrorMessage(null)` + `markCompleted` +
     * `resetRetryCount` writes into one commit and one Room invalidation). Both
     * completion points (single-connection transfer runner and multi-connection
     * strategy) write through this.
     */
    @Query("UPDATE downloads SET downloadedBytes = :bytes, status = 'COMPLETED', speedBytesPerSec = 0, completedAt = :completedAt, retryCount = 0, errorMessage = NULL WHERE id = :id")
    suspend fun markCompleted(id: String, bytes: Long, completedAt: Long)

    @Query("UPDATE downloads SET downloadedBytes = :bytes, status = :status WHERE id = :id")
    suspend fun updateProgress(id: String, bytes: Long, status: String)

    @Query("UPDATE downloads SET downloadedBytes = :bytes, status = :status, speedBytesPerSec = :speedBytesPerSec WHERE id = :id")
    suspend fun updateProgressWithSpeed(id: String, bytes: Long, status: String, speedBytesPerSec: Long)

    @Query("UPDATE downloads SET errorMessage = :message WHERE id = :id")
    suspend fun updateErrorMessage(id: String, message: String?)

    @Query("UPDATE downloads SET totalSizeBytes = :totalSize WHERE id = :id")
    suspend fun updateTotalSize(id: String, totalSize: Long)

    @Query("SELECT * FROM downloads WHERE seriesId = :seriesId AND status = 'COMPLETED'")
    fun getCompletedDownloadsForSeries(seriesId: String): Flow<List<DownloadEntity>>

    @Query("SELECT * FROM downloads WHERE seasonId = :seasonId AND status = 'COMPLETED'")
    fun getCompletedDownloadsForSeason(seasonId: String): Flow<List<DownloadEntity>>

    @Query("SELECT * FROM downloads WHERE mediaItemId = :mediaItemId AND status = 'COMPLETED'")
    suspend fun getCompletedDownloadByMediaItemId(mediaItemId: String): DownloadEntity?

    /**
     * Reactive id set of everything download-complete, for quick-action gating
     * on the online home/library (an item offers "Download" or "Remove
     * download", never both). Leaf ids come straight from [downloads]; series
     * and season ids are unioned in via their episodes' linkage, since those
     * parents have no `downloads` row of their own. Room re-emits on progress
     * writes to the table, so callers must [kotlinx.coroutines.flow.distinctUntilChanged]
     * the mapped set (the repository does this).
     */
    @Query(
        """
        SELECT DISTINCT mediaItemId FROM downloads WHERE status = 'COMPLETED'
        UNION
        SELECT om.id FROM offline_media om
        WHERE om.mediaType IN ('SERIES', 'SEASON')
          AND EXISTS (
              SELECT 1 FROM downloads d
              WHERE d.status = 'COMPLETED' AND (d.seriesId = om.id OR d.seasonId = om.id)
          )
        """
    )
    fun getCompletedDownloadedItemIds(): Flow<List<String>>

    /**
     * Cold-start recovery projection. The recovery initializer on every app
     * launch consumes only [RecoveryRow.id] (and `downloadedBytes` when
     * rewriting a stuck DOWNLOADING row back to PENDING). Materialising up to
     * 500 full 23-column entities — incl. `downloadUrl`, `errorMessage`,
     * `container`, `imageBlurHash` — was pure overhead on the cold-start path.
     */
    @Query("SELECT id, downloadedBytes FROM downloads WHERE status = :status LIMIT 500")
    suspend fun getRecoveryRows(status: String): List<RecoveryRow>

    /**
     * Narrow live-progress projection of the in-flight rows (`PENDING`/
     * `QUEUED`/`DOWNLOADING` — the [getInFlightDownloadCount] status set; the
     * 2 s ticker writes land on `DOWNLOADING` rows, the other two statuses
     * only sit in the window around transitions). Room
     * invalidation is table-level, so every [updateProgressWithSpeed] tick
     * re-ran the downloads screen's full 23-column [getAllDownloads] window
     * and re-executed the whole screen per event; the screen now takes its
     * moving bytes/speed from this narrow projection keyed by id instead.
     * Same narrow-projection rationale as [getRecoveryRows] / [getStatus].
     * Served by the `status` index.
     *
     * The projection also carries `mediaItemId` + `totalSizeBytes` so
     * the detail screen can join the live progress onto its episode rows:
     * the repository-boundary [DownloadProgress] re-keys by item and derives
     * the 0..1 fraction from the same two columns the ⋮ menu's
     * "Downloading N%" label divides.
     */
    @Query(
        """
        SELECT id, mediaItemId, downloadedBytes, speedBytesPerSec, totalSizeBytes
        FROM downloads WHERE status IN ('PENDING', 'QUEUED', 'DOWNLOADING')
        """
    )
    fun getActiveDownloadProgress(): Flow<List<DownloadProgressRow>>

    /**
     * Lightweight rows for downloads whose [status] is in [statuses], used by the
     * network-reconnect path to enumerate interrupted (`PAUSED`/`FAILED`)
     * downloads for bulk resume. Carries `status` and `pausedReason` so the
     * caller can skip user-paused rows (only network interruptions auto-resume)
     * and `retryCount` so it can dead-letter rows past the auto-retry budget.
     * Same projection rationale as [getRecoveryRows].
     */
    @Query(
        """
        SELECT id, downloadedBytes, status, pausedReason, retryCount
        FROM downloads
        WHERE status IN (:statuses)
        LIMIT 500
        """
    )
    suspend fun getInterruptedResumeRows(statuses: List<String>): List<InterruptedResumeRow>

    /**
     * Projected `COMPLETED` rows for the cold-start reconciliation pass, which
     * re-validates each completed download's file against the persisted
     * [totalSizeBytes] and resets truncated/missing files to `PENDING` so they
     * re-download. Carries only the columns the pass needs. Capped at 500 like
     * [getRecoveryRows] so a large offline library doesn't pay an unbounded
     * `File.exists()`/`length()` syscall burst every cold start.
     */
    @Query("SELECT id, downloadPath, totalSizeBytes FROM downloads WHERE status = 'COMPLETED' LIMIT 500")
    suspend fun getCompletedForReconciliation(): List<ReconciliationRow>

    @Query("SELECT * FROM downloads WHERE seriesId = :seriesId")
    suspend fun getDownloadsForSeries(seriesId: String): List<DownloadEntity>

    @Query("SELECT * FROM downloads WHERE seasonId = :seasonId")
    suspend fun getDownloadsForSeason(seasonId: String): List<DownloadEntity>

    /**
     * Download rows for episodes belonging to [seriesId], resolved by joining
     * `offline_media` on `mediaItemId`. Catches legacy orphan rows whose
     * `downloads.seriesId` is NULL (single-episode downloads queued before the
     * series link was propagated at download time). The episode's
     * `offline_media` row still carries the correct `seriesId`, so the join
     * recovers them so [com.raulshma.jellyplay.core.data.repository.OfflineRepositoryImpl.deleteOfflineSeries]
     * can clean up their files + rows.
     */
    @Query(
        """
        SELECT d.* FROM downloads d
        INNER JOIN offline_media m ON m.id = d.mediaItemId
        WHERE m.seriesId = :seriesId
        """
    )
    suspend fun getDownloadsForSeriesViaOfflineMedia(seriesId: String): List<DownloadEntity>

    /** Same recovery join as [getDownloadsForSeriesViaOfflineMedia], scoped to a season. */
    @Query(
        """
        SELECT d.* FROM downloads d
        INNER JOIN offline_media m ON m.id = d.mediaItemId
        WHERE m.seasonId = :seasonId
        """
    )
    suspend fun getDownloadsForSeasonViaOfflineMedia(seasonId: String): List<DownloadEntity>

    @Query("SELECT * FROM downloads WHERE mediaItemId IN (:mediaItemIds)")
    fun getDownloadsByMediaItemIdsFlow(mediaItemIds: List<String>): Flow<List<DownloadEntity>>

    /** One-shot variant of [getDownloadsByMediaItemIdsFlow] for suspend callers. */
    @Query("SELECT * FROM downloads WHERE mediaItemId IN (:mediaItemIds)")
    suspend fun getDownloadsByMediaItemIds(mediaItemIds: List<String>): List<DownloadEntity>

    /**
     * Narrow 5-column projection for the offline library/episodes download-row
     * join (`OfflineRepositoryImpl.withDownload`). Reads only the columns the
     * join consumes (`mediaItemId`, `downloadPath`, `status`, `downloadedBytes`,
     * `totalSizeBytes`) instead of full 23-column [DownloadEntity] rows on
     * every Room emission.
     */
    @Query("SELECT mediaItemId, downloadPath, status, downloadedBytes, totalSizeBytes FROM downloads WHERE mediaItemId IN (:mediaItemIds)")
    fun getDownloadJoinRowsByMediaItemIdsFlow(mediaItemIds: List<String>): Flow<List<OfflineDownloadJoinRow>>

    /** One-shot variant of [getDownloadJoinRowsByMediaItemIdsFlow] for suspend callers. */
    @Query("SELECT mediaItemId, downloadPath, status, downloadedBytes, totalSizeBytes FROM downloads WHERE mediaItemId IN (:mediaItemIds)")
    suspend fun getDownloadJoinRowsByMediaItemIds(mediaItemIds: List<String>): List<OfflineDownloadJoinRow>

    @Query("UPDATE downloads SET status = 'PENDING' WHERE status IN ('DOWNLOADING', 'QUEUED')")
    suspend fun resetStuckDownloading()

    @Query("SELECT * FROM downloads WHERE status = 'FAILED' LIMIT 100")
    suspend fun getFailedDownloads(): List<DownloadEntity>

    /** Highest priority across all rows (0 when the table is empty) for queue move-to-front. */
    @Query("SELECT COALESCE(MAX(priority), 0) FROM downloads")
    suspend fun getMaxPriority(): Int

    /** Lowest priority across all rows (0 when the table is empty) for queue move-to-back. */
    @Query("SELECT COALESCE(MIN(priority), 0) FROM downloads")
    suspend fun getMinPriority(): Int

    @Query("UPDATE downloads SET priority = :priority WHERE id = :id")
    suspend fun updatePriority(id: String, priority: Int)

    @Query("UPDATE downloads SET pausedReason = :reason WHERE id = :id")
    suspend fun updatePausedReason(id: String, reason: String?)

    /**
     * Single-statement status transition that also writes the pause reason
     * (user pause / reconnect auto-resume). Replaces the former
     * updateProgress + updatePausedReason pair — same end state, one commit and
     * one invalidation per action instead of two.
     */
    @Query("UPDATE downloads SET downloadedBytes = :bytes, status = :status, pausedReason = :reason WHERE id = :id")
    suspend fun updateProgressWithPausedReason(id: String, bytes: Long, status: String, reason: String?)

    /**
     * Batch auto-resume for interrupted `PAUSED` rows whose byte offset survives
     * ([com.raulshma.jellyplay.core.data.repository.DownloadStates.resumeByteOffset]
     * keeps a paused row's contiguous prefix, so the bytes column is untouched —
     * the reconnect path's former per-row [updateProgressWithPausedReason] loop
     * wrote each row's own bytes back, i.e. changed nothing but status/reason).
     */
    @Query("UPDATE downloads SET status = :status, pausedReason = :reason WHERE id IN (:ids)")
    suspend fun updateStatusWithPausedReasonForIds(ids: List<String>, status: String, reason: String?)

    /**
     * Batch auto-resume for interrupted `FAILED` rows, which always resume from
     * 0 (a partial multi-connection body cannot be appended to) — the batched
     * form of `updateProgressWithPausedReason(id, 0, status, reason)`.
     */
    @Query("UPDATE downloads SET downloadedBytes = 0, status = :status, pausedReason = :reason WHERE id IN (:ids)")
    suspend fun markResumedFromZeroForIds(ids: List<String>, status: String, reason: String?)

    /**
     * Batch stale-row recovery: re-kicks stuck `DOWNLOADING`/`QUEUED` rows back
     * to `PENDING` without touching their byte offsets (the per-row
     * [updateProgress] loop wrote each row's own bytes back unchanged).
     */
    @Query("UPDATE downloads SET status = :status WHERE id IN (:ids)")
    suspend fun updateStatusForIds(ids: List<String>, status: String)

    /**
     * Manual resume/retry in one statement: status back to `PENDING`, pause
     * reason cleared, auto-retry budget reset — the exact end state of the
     * former updateProgress + updatePausedReason + resetRetryCount triple.
     */
    @Query("UPDATE downloads SET downloadedBytes = :bytes, status = 'PENDING', pausedReason = NULL, retryCount = 0 WHERE id = :id")
    suspend fun markPendingForManualResume(id: String, bytes: Long)

    @Query("UPDATE downloads SET retryCount = retryCount + 1 WHERE id = :id")
    suspend fun incrementRetryCount(id: String)

    @Query("UPDATE downloads SET retryCount = 0 WHERE id = :id")
    suspend fun resetRetryCount(id: String)

    /**
     * Reactive ids of the rows the desktop downloads conveyor re-kicks: the
     * pending query narrowed to the one column its only consumer reads, and to
     * the `PENDING` rows it actually kicked (the former full-row
     * `IN ('PENDING', 'PAUSED')` query had its `PAUSED` half filtered out in
     * Kotlin — a paused row must never re-kick). The `priority DESC,
     * createdAt ASC` order is kept so multi-row kick order is unchanged. Room
     * invalidation is table-level, so every [updateProgressWithSpeed] tick
     * re-ran the full 23-column read; same narrow-projection rationale as
     * [getRecoveryRows] / [getActiveDownloadProgress]. Served by the `status`
     * index.
     */
    @Query("SELECT id FROM downloads WHERE status = 'PENDING' ORDER BY priority DESC, createdAt ASC")
    fun getPendingDownloadIds(): Flow<List<String>>

    @Query("SELECT DISTINCT seriesId FROM downloads WHERE seriesId IS NOT NULL")
    suspend fun getDownloadedSeriesIds(): List<String>

    /** Reactive [getDownloadedSeriesIds] for UI surfaces that observe it (home's quick actions). */
    @Query("SELECT DISTINCT seriesId FROM downloads WHERE seriesId IS NOT NULL")
    fun observeDownloadedSeriesIds(): Flow<List<String>>

    /**
     * Single projected read of every `(seriesId, mediaItemId)` pair in the
     * table, intended for the periodic [com.raulshma.jellyplay.core.data.worker.AutoDownloadWorker]
     * which otherwise issues N per-series queries (N+1) each decoding all 23
     * columns when only `mediaItemId` is consumed. Returning every series's
     * rows in one round-trip lets the worker build an in-memory index once and
     * look it up per series. Movies/standalone items (seriesId IS NULL) are
     * excluded since they are irrelevant to the auto-download check.
     */
    @Query("SELECT seriesId, mediaItemId FROM downloads WHERE seriesId IS NOT NULL")
    suspend fun getDownloadedEpisodeIdsBySeries(): List<EpisodeSeriesRow>

    /**
     * `(seriesId, downloadPath)` projection of [getDownloadsForSeries] for
     * every series in [seriesIds] at once. The offline library's artwork
     * resolution only needs each SERIES item's first downloaded-episode dir;
     * resolving it per series cost one full-row query per series on every
     * Room emission during downloads. Same table order as the per-series
     * query, so "first row per series" picks the same dir.
     */
    @Query("SELECT seriesId, downloadPath FROM downloads WHERE seriesId IN (:seriesIds)")
    suspend fun getDownloadPathsForSeries(seriesIds: List<String>): List<SeriesDownloadPathRow>

    /**
     * Aggregated `(totalSizeBytes, downloadedBytes)` per series, summing every
     * downloaded episode that belongs to each series id in [seriesIds] — one
     * GROUP BY pass instead of the former two correlated SUM subqueries per
     * series row.
     *
     * A SERIES row has no `downloads` entry of its own — episodes are
     * downloaded individually (each row carries `seriesId`). Joining via
     * `offline_media.seriesId` (instead of `downloads.seriesId`) recovers
     * legacy orphan rows whose `downloads.seriesId` is NULL but whose
     * `offline_media` episode row still carries the correct link — the same
     * recovery join used by [getDownloadsForSeriesViaOfflineMedia]. A series
     * with no joined download rows produces no row here; the repository maps a
     * missing aggregate row to 0.
     *
     * Reactive so storage summaries update as episode downloads progress;
     * Room re-emits on any write to `downloads` or `offline_media`.
     */
    @Query(
        """
        SELECT m.seriesId AS seriesId,
            COALESCE(SUM(d.totalSizeBytes), 0) AS totalSizeBytes,
            COALESCE(SUM(d.downloadedBytes), 0) AS downloadedBytes,
            COUNT(*) AS episodeCount
        FROM downloads d
        INNER JOIN offline_media m ON m.id = d.mediaItemId
        WHERE m.seriesId IN (:seriesIds)
        GROUP BY m.seriesId
        """
    )
    fun getSeriesSizeAggregatesFlow(seriesIds: List<String>): Flow<List<SeriesSizeAggregate>>
}

/**
 * Lightweight row projected out of `downloads` for the cold-start recovery
 * path — see [DownloadDao.getRecoveryRows]. Carries only the columns the
 * recovery initializer actually consumes.
 */
data class RecoveryRow(
    val id: String,
    val downloadedBytes: Long,
)

/**
 * Lightweight row projected out of `downloads` for the reconnect auto-resume
 * path — see [DownloadDao.getInterruptedResumeRows]. Carries the status/reason/
 * retry-count fields the caller needs to decide whether a row is eligible to
 * auto-resume (skip user-paused rows, dead-letter exhausted retries).
 */
data class InterruptedResumeRow(
    val id: String,
    val downloadedBytes: Long,
    val status: String,
    val pausedReason: String?,
    val retryCount: Int,
)

/**
 * Lightweight row projected out of `downloads` for the cold-start
 * reconciliation pass — see [DownloadDao.getCompletedForReconciliation].
 * Carries only the columns needed to validate a completed download's file.
 */
data class ReconciliationRow(
    val id: String,
    val downloadPath: String,
    val totalSizeBytes: Long,
)

/**
 * `(seriesId, mediaItemId)` projection used by
 * [DownloadDao.getDownloadedEpisodeIdsBySeries] so the periodic auto-download
 * worker can fetch all series' episode ids in a single 2-column query instead
 * of N full-row queries.
 */
data class EpisodeSeriesRow(
    val seriesId: String,
    val mediaItemId: String,
)

/**
 * `(seriesId, downloadPath)` projection used by
 * [DownloadDao.getDownloadPathsForSeries] so the offline library resolves
 * every series' artifact dir in one 2-column query.
 */
data class SeriesDownloadPathRow(
    val seriesId: String,
    val downloadPath: String,
)

/**
 * Per-series aggregated size used by the offline library/home summary.
 * [episodeCount] is the number of downloaded episode rows for the series —
 * the offline library series cards' "N episodes" chip. See
 * [DownloadDao.getSeriesSizeAggregatesFlow].
 */
data class SeriesSizeAggregate(
    val seriesId: String,
    val totalSizeBytes: Long,
    val downloadedBytes: Long,
    val episodeCount: Int,
)

/**
 * Narrow per-row live-progress projection for the downloads screen's hot
 * path — see [DownloadDao.getActiveDownloadProgress]. Carries only the
 * columns that move on a 2 s progress tick, plus the item join pair
 * (`mediaItemId` + the `totalSizeBytes` denominator) the detail screen's
 * episode rows need to re-key the map by item and derive a 0..1 fraction.
 */
data class DownloadProgressRow(
    val id: String,
    val mediaItemId: String? = null,
    val downloadedBytes: Long,
    val speedBytesPerSec: Long,
    val totalSizeBytes: Long = 0,
)

/**
 * Narrow 5-column download projection used by `OfflineRepositoryImpl` to join
 * download path, status, and byte counters onto offline browse/episode rows
 * without materializing full 23-column [DownloadEntity] rows.
 */
data class OfflineDownloadJoinRow(
    val mediaItemId: String,
    val downloadPath: String,
    val status: String,
    val downloadedBytes: Long,
    val totalSizeBytes: Long,
)

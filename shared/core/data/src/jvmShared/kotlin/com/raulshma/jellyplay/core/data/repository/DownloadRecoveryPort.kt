package com.raulshma.jellyplay.core.data.repository

import com.raulshma.jellyplay.core.data.log.Log
import com.raulshma.jellyplay.core.data.util.SQLITE_HOST_VARIABLE_CHUNK_SIZE
import com.raulshma.jellyplay.core.database.dao.DownloadDao
import com.raulshma.jellyplay.core.model.DownloadStatus
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope

/**
 * Cold-start download row-state recovery — the port the platform startup
 * choreography invokes so the recovery policy stays owned by the download
 * engine (this package's state machine) instead of leaking above the data
 * module. The former app-module `DownloadRecoveryInitializer` injected
 * [DownloadDao] directly; the app shell now resolves this port from Koin and
 * only fires [recover] on its application scope.
 */
interface DownloadRecoveryPort {

    /**
     * Runs the three recovery passes. Returns only once all of them are done
     * (see [DownloadRecoveryCore.recover]); each pass swallows its own
     * failures, so the whole call is best-effort by contract.
     */
    suspend fun recover()
}

/**
 * The portable recovery engine behind [DownloadRecoveryPort]. Moved verbatim
 * from the app module's `DownloadRecoveryInitializer` (itself extracted out of
 * `JellyPlayApplication` so the Application class *composes* startup steps
 * rather than *containing* them) — the only mechanical changes are the log
 * facade (`android.util.Log` → [Log], signature-for-signature identical) and
 * the enqueue seam (the concrete Android `DownloadEnqueuer` →
 * [DownloadEnqueueCoordinator.enqueueForRecovery], which the Android actual
 * implements as the same `honorScheduleAndNetwork = false` enqueue).
 *
 * Re-enqueues `PENDING` downloads and resets `DOWNLOADING` rows back to
 * `PENDING` on every cold start, and deletes orphaned partial bytes for
 * `FAILED` rows (that cleanup pass overlaps only the reconciliation pass and
 * is joined before the recovery pass snapshots rows — see [recover]). Both
 * enqueues use `ExistingWorkPolicy.KEEP` so an
 * in-flight worker is never cancelled by a process restart.
 */
internal class DownloadRecoveryCore(
    private val downloadDao: DownloadDao,
    private val downloadEnqueuer: DownloadEnqueueCoordinator,
) : DownloadRecoveryPort {

    override suspend fun recover() {
        // The three passes used to run strictly
        // sequentially at every cold start. The reconcile→recover order stays
        // exactly as written below (load-bearing); the cleanup pass is independent —
        // its FAILED-row file deletes touch a disjoint row set, and its bulk
        // resetStuckDownloading() writes the same DOWNLOADING/QUEUED→PENDING
        // transition (bytes untouched) recoverPendingDownloads() applies
        // per-row, so any interleaving converges on identical row states —
        // so it overlaps reconcile (the slow file-I/O pass) instead of
        // serializing behind it. It is joined before recover() snapshots
        // rows: a resetStuckDownloading() flip landing between recover's
        // PENDING and DOWNLOADING queries would leave that row PENDING with
        // no worker until the next cold start. The supervisorScope still
        // joins it: recover() returns only once all three passes are done.
        supervisorScope {
            // Each pass swallows its own Exceptions, but an escaping Error
            // from this launched child must not cancel the concurrently-running
            // reconcile — the sequential predecessor never let cleanup's fate
            // gate the other passes. A CoroutineExceptionHandler is only
            // consulted for failures the parent Job doesn't absorb, so the
            // containment needs supervisorScope: a child Error there neither
            // cancels the sibling passes nor escapes recover(), and the
            // handler logs it.
            val cleanup = launch(CoroutineExceptionHandler { _, e ->
                Log.w(TAG, "Cleanup pass failed", e)
            }) {
                cleanupStuckDownloads()
            }
            // Must run first: reconciliation resets truncated/missing completed
            // downloads to PENDING so recoverPendingDownloads() re-enqueues them
            // (KEEP policy) on the same pass, self-healing the offline library.
            reconcileCompletedDownloads()
            cleanup.join()
            recoverPendingDownloads()
        }
    }

    /**
     * Re-validates every `COMPLETED` download against the filesystem. A
     * transcoded/chunked stream that closed early (without throwing) could
     * previously be marked COMPLETED short of its true size; a file later
     * removed by Android media eviction or cache clearing would also leave a
     * stale COMPLETED row. Reset such rows to `PENDING` so they re-download.
     * Rows with an unknown size (`totalSizeBytes == 0`) and an existing file
     * are left untouched — we cannot verify them and they pre-date size
     * tracking, so resetting them would force needless re-downloads.
     */
    private suspend fun reconcileCompletedDownloads() {
        try {
            val completed = downloadDao.getCompletedForReconciliation()
            for (download in completed) {
                if (download.downloadPath.isBlank()) {
                    // No path recorded — nothing to verify against. Leave it;
                    // playback will fall back to streaming.
                    continue
                }
                val file = File(download.downloadPath)
                val actualSize = if (file.exists()) file.length() else 0L
                val expected = download.totalSizeBytes
                val truncatedOrMissing = expected > 0L && actualSize < expected
                if (truncatedOrMissing) {
                    if (file.exists()) file.delete()
                    downloadDao.updateProgress(download.id, 0L, DownloadStatus.PENDING.name)
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Log.w(TAG, "Failed to reconcile completed downloads", e)
        }
    }

    private suspend fun recoverPendingDownloads() {
        try {
            // KEEP (not REPLACE): the unique-work name is stable across process
            // restarts, so if the previous worker is still in-flight WorkManager
            // will keep it. Replacing here would cancel an active download and
            // risk orphaned partial bytes between the cancel and the new
            // worker's setForeground call.
            val pending = downloadDao.getRecoveryRows(DownloadStatus.PENDING.name)
            for (download in pending) {
                // honorScheduleAndNetwork = false: these rows were already
                // PENDING before the restart (so they had cleared the schedule
                // gate once), and a process restart must not strand downloads
                // by re-applying the gate. KEEP ensures an in-flight worker is
                // never cancelled. The shared backoff/tag/unique-work recipe
                // lives in DownloadEnqueuer.
                downloadEnqueuer.enqueueForRecovery(download.id)
            }
            // Both DOWNLOADING and QUEUED rows belong to workers that were
            // interrupted mid-flight (transferring or waiting on a concurrency
            // slot). Batch-reset them to PENDING (leaving their persisted byte
            // offsets intact) and re-enqueue so they resume from disk.
            val stale = downloadDao.getRecoveryRows(DownloadStatus.DOWNLOADING.name) +
                downloadDao.getRecoveryRows(DownloadStatus.QUEUED.name)
            stale.map { it.id }
                .chunked(SQLITE_HOST_VARIABLE_CHUNK_SIZE)
                .forEach { ids ->
                    downloadDao.updateStatusForIds(ids, DownloadStatus.PENDING.name)
                }
            for (download in stale) {
                downloadEnqueuer.enqueueForRecovery(download.id)
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Log.w(TAG, "Failed to recover pending downloads", e)
        }
    }

    private suspend fun cleanupStuckDownloads() {
        try {
            downloadDao.resetStuckDownloading()
            val failed = downloadDao.getFailedDownloads()
            for (download in failed) {
                if (download.downloadPath.isNotBlank()) {
                    val file = File(download.downloadPath)
                    // Delete partial files unconditionally. Multi-connection
                    // downloads use RandomAccessFile scattered writes that
                    // cannot be resumed (DownloadWorker deletes the partial
                    // file on cancel/failure for the same reason), so a non-
                    // zero FAILED file is wasted storage. The DB row stays
                    // FAILED so the user sees the failure in the UI and can
                    // retry manually. Previously only 0-byte files were
                    // deleted, which left e.g. a 50 MB file that failed at
                    // 80 % sitting on disk forever.
                    if (file.exists()) {
                        file.delete()
                    }
                    // Reset the byte offset to 0 so a later resume/retry can't
                    // send `Range: bytes=N-` against the now-deleted (or, for
                    // a multi-connection row, gapped) partial. The worker
                    // resumes solely on `downloadedBytes > 0`, so leaving the
                    // stale count would corrupt the output.
                    if (download.downloadedBytes > 0L) {
                        downloadDao.updateProgress(download.id, 0L, DownloadStatus.FAILED.name)
                    }
                }
            }
        } catch (ce: CancellationException) {
            // Child-local under supervisorScope (see recover()): this rethrow
            // cancels only the cleanup child — it does not propagate out of
            // recover() (join() returns normally and the remaining passes
            // run). Its job here is to keep a shutdown cancellation from
            // logging as a cleanup failure; the passes above are the ones
            // that surface genuine caller cancellation.
            throw ce
        } catch (e: Exception) {
            Log.w(TAG, "Failed to cleanup stuck downloads", e)
        }
    }

    companion object {
        private const val TAG = "DownloadRecovery"
    }
}

package com.raulshma.jellyplay.core.data.download

import com.raulshma.jellyplay.core.concurrency.mapConcurrent
import com.raulshma.jellyplay.core.data.log.Log
import com.raulshma.jellyplay.core.data.repository.StoragePolicy
import com.raulshma.jellyplay.core.data.util.DownloadDelegate
import com.raulshma.jellyplay.core.datastore.downloads.DownloadsStore
import com.raulshma.jellyplay.core.model.DownloadItem
import com.raulshma.jellyplay.core.model.DownloadQuality
import com.raulshma.jellyplay.core.model.MediaDetail
import com.raulshma.jellyplay.core.model.MediaItem
import com.raulshma.jellyplay.core.model.maxBitrate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/**
 * One item's outcome from a [BatchDownloadCore] fan-out.
 */
sealed interface BatchItemStart {
    /**
     * A live download row sits behind the item. Its status separates a fresh
     * queue from one the writer's dedupe handed back — an item that was
     * already downloaded returns its COMPLETED row.
     */
    data class Started(val item: MediaItem, val download: DownloadItem) : BatchItemStart

    /**
     * Nothing was queued: the detail did not resolve, no source was
     * startable, or the start threw (logged).
     */
    data class Unavailable(val item: MediaItem) : BatchItemStart
}

/**
 * The ONE multi-item enqueue fan-out. A batch (series, playlist) opens with
 * [openBatch] — the storage cap checked ONCE for the whole run, plus the
 * quality every item starts at — then hands each item list to [startAll],
 * which resolves the item's detail and starts it through
 * [DownloadDelegate.startOne], the same per-item recipe the single-item
 * intake rides, at most four at a time.
 *
 * Lifted out of `DownloadRepositoryImpl.downloadSeries`, which inlined the
 * permit ladder, the budget hint, and the quality read beside the
 * series-shaped work (catalogue snapshot, season rows, series artwork). The
 * series path keeps that work and calls here; a second batch verb does not
 * have to hand-copy the ladder — two copies would share neither the permit
 * set nor the failure policy.
 *
 * One instance is one permit set: Koin binds a single, so batches that
 * overlap (a series download still queueing while a playlist starts) share
 * the same width instead of doubling it. The playlist sheet's byte estimate
 * rides [resolveDetails] over this same permit set and the same detail
 * resolve — one width for the whole downloads conveyor, never a second
 * hand-rolled fan-out beside it.
 *
 * Batches bundle every external subtitle (null selection); the per-item
 * subtitle picker lives only on the single-item `DownloadIntake.start` path.
 */
class BatchDownloadCore(
    /**
     * The detail-read family seam (`DetailFeed`); null marks the item
     * [BatchItemStart.Unavailable]. A function rather than the seam itself so
     * the caller can keep the deferred `MediaRepositoryAccess` shape that
     * breaks the DownloadRepository ↔ MediaRepository construction cycle
     * (see `DownloadEngineSeams`).
     */
    private val resolveDetail: suspend (itemId: String) -> MediaDetail?,
    private val delegate: DownloadDelegate,
    private val downloadsStore: DownloadsStore,
    private val storagePolicy: StoragePolicy,
) {
    // Caps the number of items processed concurrently when queueing a batch
    // download. Avoids launching 20+ parallel OkHttp calls + Coil decodes at
    // once.
    private val permits = Semaphore(permits = 4)

    /**
     * What [openBatch] resolved for one batch run: the max bitrate (bits/s,
     * null = original quality) every item starts at, and the current-bytes
     * value the cap check compared — handed to each per-item start as a
     * precomputed hint so `startDownload` skips its own SUM(downloadedBytes)
     * aggregate. Null when neither ceiling is set.
     */
    class Batch(
        internal val qualityMaxBitrate: Int?,
        internal val budgetHint: Long?,
    )

    /**
     * The storage cap only needs to be evaluated once for the whole enqueue
     * batch: no bytes are transferred here (the worker runs later), so every
     * per-item SUM(downloadedBytes) would return an identical value.
     * [StoragePolicy.enforce] reads the current bytes once (via its injected
     * provider) and compares against both ceilings — a reached ceiling throws
     * here, so call this BEFORE the batch's own writes: a refused batch must
     * leave no row behind.
     *
     * [quality] overrides the stored default for this batch only (the
     * playlist sheet's chip pick); null — the series sheet and every other
     * batch — starts at the stored default as before.
     */
    suspend fun openBatch(quality: DownloadQuality? = null): Batch {
        val prefs = downloadsStore.downloads.first()
        val batchCurrentBytes = storagePolicy.enforce()
        return Batch(
            qualityMaxBitrate = (quality ?: prefs.downloadQuality).maxBitrate,
            budgetHint = if (batchCurrentBytes >= 0) batchCurrentBytes else null,
        )
    }

    /**
     * Resolves and starts every item of [items] and reports one outcome per
     * item, in input order. A failing item never aborts its siblings; a
     * cancelled caller cancels the whole map.
     */
    suspend fun startAll(items: List<MediaItem>, batch: Batch): List<BatchItemStart> =
        permits.mapConcurrent(items) { item ->
            try {
                val detail = resolveDetail(item.id)
                // Single per-item recipe shared with DownloadIntake.start via
                // DownloadDelegate.startOne — no inline prepare/execute to
                // drift out of sync. Batches bundle every external subtitle
                // (null selection).
                detail
                    ?.let { delegate.startOne(it, batch.qualityMaxBitrate, null, batch.budgetHint) }
                    ?.downloadItem
                    ?.let { BatchItemStart.Started(item, it) }
                    ?: BatchItemStart.Unavailable(item)
            } catch (ce: CancellationException) {
                // Preserve structured concurrency: if the parent scope (e.g.
                // user navigated away) is cancelled, the cancellation must
                // propagate instead of being silently turned into a dropped
                // result.
                throw ce
            } catch (e: Exception) {
                // Surface the per-item failure so the user has a clue why an
                // item is missing from the queue. What the dropped count
                // means to the user is the caller's call.
                Log.w(TAG, "Failed to queue ${item.id} (${item.name})", e)
                BatchItemStart.Unavailable(item)
            }
        }

    /**
     * Resolves every item's detail through the same [permits] width and the
     * same [resolveDetail] the batch start rides, emitting one
     * `(item, detail)` pair per item AS IT LANDS (completion order, not
     * input order — the playlist estimate sums what it has and shows the
     * rest as pending). A resolve that throws (non-cancellation) emits a
     * null detail for that item, never a failure of the flow — the
     * estimate's "unknown size is advisory" contract. Cancelling the
     * collector cancels the whole fan-out.
     *
     * No dedup here: [startAll]'s callers distinct their own lists (the
     * playlist estimate distincts by id before calling), so this verb
     * resolves exactly the list it is handed, item for item.
     */
    fun resolveDetails(items: List<MediaItem>): Flow<Pair<MediaItem, MediaDetail?>> = channelFlow {
        for (item in items) {
            launch {
                permits.withPermit {
                    val detail = try {
                        resolveDetail(item.id)
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (e: Exception) {
                        Log.w(TAG, "Failed to resolve ${item.id} (${item.name})", e)
                        null
                    }
                    send(item to detail)
                }
            }
        }
    }

    private companion object {
        const val TAG = "BatchDownloadCore"
    }
}

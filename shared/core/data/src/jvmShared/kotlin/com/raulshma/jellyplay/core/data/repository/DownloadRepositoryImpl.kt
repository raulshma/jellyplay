package com.raulshma.jellyplay.core.data.repository

import com.raulshma.jellyplay.core.concurrency.mapConcurrentCatching
import com.raulshma.jellyplay.core.concurrency.runCatchingRethrowingCancellation
import com.raulshma.jellyplay.core.data.catalogue.EpisodeCatalogue
import com.raulshma.jellyplay.core.data.catalogue.EpisodeCatalogueSnapshot
import com.raulshma.jellyplay.core.data.download.ActiveDownloadCount
import com.raulshma.jellyplay.core.data.download.DownloadQueue
import com.raulshma.jellyplay.core.data.download.SeriesEpisodeDownloads
import com.raulshma.jellyplay.core.data.download.TrackDownloadStatusWindow
import com.raulshma.jellyplay.core.data.log.Log
import com.raulshma.jellyplay.core.data.util.DownloadDelegate
import com.raulshma.jellyplay.core.data.util.ImageUrlProvider
import com.raulshma.jellyplay.core.data.util.SQLITE_HOST_VARIABLE_CHUNK_SIZE
import com.raulshma.jellyplay.core.datastore.downloads.DownloadsStore
import com.raulshma.jellyplay.core.datastore.toEnumOrNull
import com.raulshma.jellyplay.core.database.JellyPlayDatabase
import com.raulshma.jellyplay.core.database.dao.DownloadDao
import com.raulshma.jellyplay.core.database.dao.DownloadPolicyDao
import com.raulshma.jellyplay.core.database.dao.OfflineMediaDao
import com.raulshma.jellyplay.core.database.dao.PlaybackStateDao
import com.raulshma.jellyplay.core.database.dao.PlayedFlagRow
import com.raulshma.jellyplay.core.database.dao.SyncBaselineDao
import com.raulshma.jellyplay.core.database.entity.DownloadEntity
import com.raulshma.jellyplay.core.database.entity.SeriesDownloadPolicyEntity
import com.raulshma.jellyplay.core.model.AutoDownloadMode
import com.raulshma.jellyplay.core.model.AutoDownloadSuggestion
import com.raulshma.jellyplay.core.model.maxBitrate
import com.raulshma.jellyplay.core.model.DownloadFileInventory
import com.raulshma.jellyplay.core.model.DownloadItem
import com.raulshma.jellyplay.core.model.DownloadQuality
import com.raulshma.jellyplay.core.model.DownloadStatus
import com.raulshma.jellyplay.core.model.MediaDetail
import com.raulshma.jellyplay.core.model.MediaItem
import com.raulshma.jellyplay.core.model.MediaSegment
import com.raulshma.jellyplay.core.model.MediaStream
import com.raulshma.jellyplay.core.model.OfflineSubtitleManifest
import com.raulshma.jellyplay.core.model.TimeSource
import com.raulshma.jellyplay.core.model.TrickplayInfo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.withContext
import java.io.File

// V3 downloads conveyor. This repository takes constructor seams instead of
// Android handles, and no method body calls a platform API directly
// (documented inline):
//  - WorkManager enqueue/cancel -> [DownloadEnqueueCoordinator]; Coil
//    preloading -> [OfflineImagePreloader] (on [OfflineDownloadWriterCore]
//    with the offline-metadata cluster). The notification group summary is
//    not a dependency at all: the summary surface (DownloadSummarySurface)
//    observes the in-flight count flow and posts on transitions, so this
//    repository's state changes reach the shade through its own DAO writes.
//  - `DownloadStorageLayout` -> the [DownloadStorageLayoutContract]
//    interface (Android impl keeps its Context/StatFs logic); the contract is
//    a dependency of the writer core only.
//  - `mediaRepository: MediaRepository` -> a deferred [MediaRepositoryAccess]
//    provider: every use sits on the series paths (downloadSeries + episode
//    series-seeding in the writer core); startDownload never touches it, so
//    desktop single-item downloads work with a throwing provider.
//  - [DownloadDelegate] is a plain dependency (no `dagger.Lazy`): the
//    artifact-write half lives in [OfflineDownloadWriterCore], a standalone
//    single over the same DAOs and seams with NO back-reference to this
//    repository. This class keeps the [DownloadRepository] surface (which
//    extends [OfflineDownloadWriter]) and forwards those members one-to-one
//    to the same writer-core single the delegate writes through.
//  - `android.util.Log` -> the module's Log facade.
// Koin (dataJvmModule) owns construction; the legacy DataModule bridges the
// remaining Hilt injectors via koin().get().

class DownloadRepositoryImpl(
    private val downloadDao: DownloadDao,
    private val offlineMediaDao: OfflineMediaDao,
    private val playbackStateDao: PlaybackStateDao,
    private val syncBaselineDao: SyncBaselineDao,
    private val database: JellyPlayDatabase,
    private val mediaRepository: MediaRepositoryAccess,
    /**
     * The consolidated series seasons/episodes snapshot. [downloadSeries] uses
     * it in place of the retired per-series seasons + per-season episodes
     * repository reads — one load per series. Online-only path, so `offline`
     * defaults to `false`.
     */
    private val episodeCatalogue: EpisodeCatalogue,
    /** Series poster/backdrop URLs persisted with the offline metadata rows. */
    private val imageUrlProvider: ImageUrlProvider,
    private val downloadsStore: DownloadsStore,
    private val storagePolicy: StoragePolicy,
    private val downloadEnqueuer: DownloadEnqueueCoordinator,
    /**
     * The one injected clock (the sibling repositories' seam): the retention
     * sweep computes its keep-days cutoff from it instead of reading the
     * process wall clock directly, so the boundary is fake-clock testable.
     */
    private val timeSource: TimeSource,
    /**
     * The artifact-write cluster ([OfflineDownloadWriterCore]): row
     * creation, offline metadata + baseline seeding, parent hierarchy seeding,
     * worker enqueue, and the sidecar/artifact surface — over its own DAO and
     * seam dependencies, with no reference back to this repository. The
     * inherited [OfflineDownloadWriter] members (and the local manifest /
     * segments / inventory reads) forward to it one-to-one; [downloadSeries]
     * reuses its metadata + series-artwork helpers.
     */
    private val writer: OfflineDownloadWriterCore,
    /**
     * The per-item download recipe (prepare + execute + artifact bundle).
     */
    private val downloadDelegate: DownloadDelegate,
    /**
     * Dispatcher running downstream mapping / `distinctUntilChanged` transforms
     * on reactive download flows off the UI collector thread.
     */
    private val computeDispatcher: CoroutineDispatcher = Dispatchers.Default,
) : DownloadRepository,
    // The promoted feature-facing read seams (DownloadQueue,
    // TrackDownloadStatusWindow, ActiveDownloadCount, SeriesEpisodeDownloads)
    // - the DownloadIntake precedent: their surfaces cross commonMain
    // verbatim, so the engine implements them DIRECTLY instead of behind
    // per-read adapters. Their members carry this class's own repository
    // vocabulary, so the repository overrides in this file ARE the seam
    // implementations; only [isSupported], which no repository member spells,
    // is declared down with the seam section.
    DownloadQueue,
    TrackDownloadStatusWindow,
    ActiveDownloadCount,
    SeriesEpisodeDownloads,
    SeriesDownloadPolicyStore {

    // Caps the number of episodes processed concurrently when queueing a series
    // download. Avoids launching 20+ parallel OkHttp calls + Coil decodes at once.
    private val downloadPermits = Semaphore(permits = 4)

    // The shared deletion choreography (see the class KDoc for the six-step
    // ordering spec) — the same collaborator OfflineRepositoryImpl's three
    // delete scopes run. This repo owns no artwork memo, so it passes no
    // evictArtworkMemo hook.
    private val deletionCore = OfflineDeletionCore(
        database = database,
        downloadDao = downloadDao,
        offlineMediaDao = offlineMediaDao,
        playbackStateDao = playbackStateDao,
        syncBaselineDao = syncBaselineDao,
    )

    // The gh-181 policy + suggestion tables, resolved from the already-injected
    // database handle so the constructor surface (and every test/Koin call
    // site) stays put.
    private val downloadPolicyDao: DownloadPolicyDao = database.downloadPolicyDao()

    // Room re-runs download queries on every 2 s progress tick, and a full
    // structural `distinctUntilChanged` over up to 500 x ~25-field items is
    // always unequal while bytes move — so it never suppresses anything on
    // that path. Compare only the fields the rendered lists depend on
    // (id order, per-item downloadedBytes, status, totalSizeBytes); emissions
    // differing in other fields alone (e.g. a speed update) no longer re-emit
    // downstream. The total is in the key because the engine's
    // `updateTotalSize` write lands with no concurrent status/byte change
    // (probe + response headers after the DOWNLOADING flip) — suppressing it
    // froze the fraction denominators at the insert-time 0 for the whole
    // transfer (the v0.11.6 downloads-progress regression).
    private fun List<DownloadItem>.rendersSameAs(other: List<DownloadItem>): Boolean {
        if (size != other.size) return false
        return zip(other).all { (o, n) ->
            o.id == n.id && o.downloadedBytes == n.downloadedBytes &&
                o.status == n.status && o.totalSizeBytes == n.totalSizeBytes
        }
    }

    override fun getAllDownloads(): Flow<List<DownloadItem>> =
        downloadDao.getAllDownloads().map { entities ->
            entities.map { it.toDownloadItem() }
        }.distinctUntilChanged { old, new -> old.rendersSameAs(new) }
            .flowOn(computeDispatcher)

    override fun getActiveDownloadProgress(): Flow<Map<String, DownloadProgress>> =
        downloadDao.getActiveDownloadProgress()
            .map { rows -> rows.associate { row -> row.id to row.toDownloadProgress() } }
            // The map is structurally compared, so invalidations that didn't
            // move an active row's bytes/speed (e.g. a COMPLETED flip on some
            // other row) collapse to nothing downstream.
            .distinctUntilChanged()
            .flowOn(computeDispatcher)

    override suspend fun getAllDownloadsSnapshot(): List<DownloadItem> =
        downloadDao.getAllDownloadsSnapshot().map { it.toDownloadItem() }

    override suspend fun getCompletedAudioDownloads(limit: Int, offset: Int): List<DownloadItem> =
        downloadDao.getCompletedAudioDownloads(limit, offset).map { it.toDownloadItem() }

    override fun getDownloadByMediaItemIdFlow(mediaItemId: String): Flow<DownloadItem?> =
        downloadDao.getDownloadByMediaItemIdFlow(mediaItemId).map { it?.toDownloadItem() }

    override fun getDownloadsByMediaItemIdsFlow(mediaItemIds: List<String>): Flow<List<DownloadItem>> =
        downloadDao.getDownloadsByMediaItemIdsFlow(mediaItemIds).map { entities ->
            entities.map { it.toDownloadItem() }
        }.distinctUntilChanged { old, new -> old.rendersSameAs(new) }
            .flowOn(computeDispatcher)

    override fun getActiveDownloadCount(): Flow<Int> =
        downloadDao.getActiveDownloadCount()

    // ── promoted read seams (see the supertype list above) ────────────────
    // The seam members are the repository overrides above and below under
    // their primary names (dataJvmModule binds each interface over this
    // single). The window read deliberately IS the single
    // getDownloadsByMediaItemIdsFlow IN-query — not the N combined per-id
    // flows the deleted JvmTrackDownloadStatusWindow adapter re-expressed
    // (reverted divergence: same rows, one narrow query).

    override val isSupported: Boolean = true

    override fun observeCompletedDownloadedIds(): Flow<Set<String>> =
        downloadDao.getCompletedDownloadedItemIds()
            .map(List<String>::toSet)
            .distinctUntilChanged()
            .flowOn(computeDispatcher)

    override suspend fun getDownloadByMediaItemId(mediaItemId: String): DownloadItem? =
        downloadDao.getDownloadByMediaItemId(mediaItemId)?.toDownloadItem()

    override suspend fun getDownloadName(id: String): String? =
        downloadDao.getDownloadById(id)?.name

    /**
     * Creates (or dedupes to) the PENDING downloads row for [request] — the
     * write body lives in [OfflineDownloadWriterCore.startDownload]; the
     * repository only carries the inherited [OfflineDownloadWriter] surface.
     */
    override suspend fun startDownload(request: DownloadStartRequest): Result<DownloadItem> =
        writer.startDownload(request)

    override suspend fun cancelDownload(id: String): Result<Unit> = runCatchingRethrowingCancellation {
        val entity = downloadDao.getDownloadById(id) ?: return@runCatchingRethrowingCancellation
        // Cancel any in-flight background work first so the executing transfer
        // stops promptly and stops polling DB status. Without this, the
        // transfer keeps running until its next 2-second poll tick discovers
        // the row is gone.
        downloadEnqueuer.cancelWork(id)
        // Cancel is user-initiated list management (the Downloads screen's
        // "stop and remove"), so it un-arms at zero rows exactly like
        // deleteDownload (ADR-0015 decision 5) — the default keepSeriesArm
        // carries that intent.
        cleanupDownloadFiles(entity)
    }

    override suspend fun pauseDownload(id: String): Result<Unit> = runCatchingRethrowingCancellation {
        val entity = downloadDao.getDownloadById(id) ?: return@runCatchingRethrowingCancellation
        if (DownloadStates.isActive(entity.status)) {
            // Cancel the in-flight transfer first so the executing engine stops
            // promptly. Without this it keeps polling DB status until its next
            // tick discovers the row is PAUSED.
            downloadEnqueuer.cancelWork(id)
            // Status + user-initiated reason in one UPDATE — mark as
            // user-initiated so the reconnect auto-resume leaves it alone; only
            // NETWORK interruptions auto-resume.
            downloadDao.updateProgressWithPausedReason(
                id, entity.downloadedBytes, DownloadStatus.PAUSED.name, DownloadPauseReason.USER.persistedValue,
            )
        }
    }

    // The resume/retry verbs are COMPOSITES (mark PENDING, then enqueue — see
    // the interface KDoc): the enqueue follow-up lives here, inside the one
    // implementation both control surfaces share, so the DownloadsViewModel and
    // DownloadActionReceiver dispatch a single verb instead of each hand-pairing
    // the same two calls. Deliberately enqueue-inside rather than a new
    // composite member on [DownloadQueue]: it changes no interface size (the
    // surface ratchet forbids growth), and every production caller already
    // paired the two calls unconditionally — the fold is behavior-identical on
    // every success path where the row exists (the enqueue of a missing row
    // was, and stays, a worker no-op). The only divergence is the failure
    // path, where the old per-caller pairing enqueued even when the status
    // flip threw; the folded order adopts resumeInterruptedDownloads' invariant
    // instead — a row is only enqueued once its status flip succeeded.
    override suspend fun resumeDownload(id: String): Result<Unit> = runCatchingRethrowingCancellation {
        val entity = downloadDao.getDownloadById(id) ?: return@runCatchingRethrowingCancellation
        if (DownloadStates.isPausedOrFailed(entity.status)) {
            // Manual resume/retry clears both the pause reason and the
            // auto-retry budget — the user has taken ownership of this row.
            downloadDao.markPendingForManualResume(id, entity.downloadedBytes)
        }
        enqueueDownload(id)
    }

    // The DownloadRepository KDoc owns the ADR-0015 verb split and is the
    // ONLY supertype carrying the default (Kotlin forbids one override
    // inheriting defaults from several supertypes — DownloadQueue and
    // TrackDownloadStatusWindow declare the param required, pushing the
    // classification to their call sites). This override never re-declares
    // it: false (the list-management half the Downloads screen's single/bulk
    // delete and the offline-library remove scopes ride) is inherited; only
    // the watch-boundary callers (auto-delete-after-watch, smart downloads,
    // the #14 post-playback offer) pass `keepSeriesArm = true`.
    override suspend fun deleteDownload(id: String, keepSeriesArm: Boolean): Result<Unit> = runCatchingRethrowingCancellation {
        val entity = downloadDao.getDownloadById(id) ?: return@runCatchingRethrowingCancellation
        downloadEnqueuer.cancelWork(id)
        cleanupDownloadFiles(entity, keepSeriesArm)
    }

    // The mutation sites never re-issue a COUNT query: the summary surface
    // observes the in-flight count as a flow, so the DAO writes above ARE
    // the summary trigger.

    override suspend fun retryDownload(id: String): Result<Unit> = runCatchingRethrowingCancellation {
        // A manual retry starts fresh — reset the bytes, clear the auto-retry
        // budget and reason, all in one UPDATE.
        downloadDao.markPendingForManualResume(id, 0L)
        // Composite verb: the enqueue follow-up rides inside (see resumeDownload).
        enqueueDownload(id)
    }

    override suspend fun resumeInterruptedDownloads() {
        val candidates = try {
            downloadDao.getInterruptedResumeRows(
                listOf(DownloadStatus.PAUSED.name, DownloadStatus.FAILED.name)
            )
        } catch (e: Exception) {
            Log.w(TAG, "Failed to enumerate interrupted downloads for resume", e)
            return
        }
        // Eligible rows resume in two batched UPDATEs (one per byte-offset rule,
        // see [DownloadStates.keepsResumeBytes]) instead of a per-row loop.
        val keepBytesIds = mutableListOf<String>()
        val fromZeroIds = mutableListOf<String>()
        for (row in candidates) {
            // A user-paused download stays paused until the user resumes it.
            if (DownloadStates.isUserPaused(row.status, row.pausedReason)) continue
            // Exhausted the auto-retry budget — leave it FAILED for a manual
            // retry rather than spinning on every reconnect.
            if (DownloadStates.isExhausted(row.retryCount)) continue
            if (DownloadStates.keepsResumeBytes(row.status)) keepBytesIds += row.id else fromZeroIds += row.id
        }
        // Rows are only enqueued once their status flip succeeded — a failed
        // batch UPDATE must not leave FAILED/PAUSED rows enqueued. The two
        // batches are isolated: one failing must not abort the other (the old
        // per-row resume loop let every independent row proceed).
        suspend fun resumeBatch(
            ids: List<String>,
            label: String,
            update: suspend (List<String>) -> Unit,
        ): List<String> = try {
            update(ids)
            ids
        } catch (e: Exception) {
            Log.w(TAG, "Failed to resume $label", e)
            emptyList()
        }

        // Paused rows keep their contiguous byte prefix (untouched here);
        // FAILED partials were deleted by cleanupStuckDownloads (multi-
        // connection scattered writes can't be appended to) and resume
        // from 0. Status + cleared pause reason in one UPDATE each; the
        // retry budget is deliberately preserved (the eligibility checks
        // above already dead-lettered exhausted rows).
        val resumedIds = buildList {
            if (keepBytesIds.isNotEmpty()) addAll(
                resumeBatch(keepBytesIds, "paused downloads") {
                    downloadDao.updateStatusWithPausedReasonForIds(it, DownloadStatus.PENDING.name, null)
                },
            )
            if (fromZeroIds.isNotEmpty()) addAll(
                resumeBatch(fromZeroIds, "failed downloads") {
                    downloadDao.markResumedFromZeroForIds(it, DownloadStatus.PENDING.name, null)
                },
            )
        }
        for (id in resumedIds) {
            try {
                enqueueDownload(id)
            } catch (e: Exception) {
                // One bad enqueue must not abort the whole batch — the other
                // interrupted downloads still resume this pass.
                Log.w(TAG, "Failed to resume interrupted download $id", e)
            }
        }
    }

    override suspend fun getTotalDownloadedBytes(): Long =
        downloadDao.getTotalDownloadedBytes()

    /**
     * Persists the lightweight [MediaItem] form for an offline row (no chapters,
     * cast, or other [MediaDetail]-only fields). Item-only downloads therefore
     * remain chapter-less by design — callers that have a full [MediaDetail]
     * (download worker, resync) must use [saveOfflineMediaDetail] so
     * `chaptersJson` and other rich blobs are encoded. The write body lives in
     * [OfflineDownloadWriterCore.saveOfflineMediaItem].
     */
    override suspend fun saveOfflineMediaItem(item: MediaItem, imageUrl: String?, backdropUrl: String?, downloadPath: String?) =
        writer.saveOfflineMediaItem(item, imageUrl, backdropUrl, downloadPath)

    /**
     * Persist full metadata (overview, genres, ratings, cast, studios, …) for
     * a downloaded item from a [MediaDetail], seeding the parent series/season
     * rows for episodes — the write body lives in
     * [OfflineDownloadWriterCore.saveOfflineMediaDetail].
     */
    override suspend fun saveOfflineMediaDetail(detail: MediaDetail, imageUrl: String?, backdropUrl: String?) =
        writer.saveOfflineMediaDetail(detail, imageUrl, backdropUrl)

    override suspend fun episodeIdsForSeries(seriesId: String): Set<String> =
        // Room suspend functions already switch to the Room query executor, so
        // the wrapping `withContext(Dispatchers.IO)` was an unnecessary thread-
        // pool handoff. (The withContext(Dispatchers.IO) calls that wrap actual
        // File/FileOutputStream I/O elsewhere in this file are correct and stay.)
        downloadDao.getDownloadsForSeries(seriesId)
            .mapNotNull { it.mediaItemId }
            .toSet()

    override suspend fun getDownloadedEpisodeIdsBySeries(): Map<String, Set<String>> =
        // Single 2-column query over the whole table; grouped in memory into a
        // per-series index. Preferred over calling episodeIdsForSeries
        // per series from the periodic auto-download worker, which would issue N
        // full-row (23-col) queries when only mediaItemId is consumed.
        downloadDao.getDownloadedEpisodeIdsBySeries()
            .groupBy({ it.seriesId }, { it.mediaItemId })
            .mapValues { (_, ids) -> ids.toSet() }

    override fun downloadCoverage(): Flow<DownloadCoverage> =
        combine(
            observeCompletedDownloadedIds(),
            // The series half — same DAO query the deleted
            // getDownloadedSeriesIds/observeDownloadedSeriesIds members ran;
            // folded into the coverage union (its only consumers).
            downloadDao.observeDownloadedSeriesIds().map(List<String>::toSet).distinctUntilChanged(),
        ) { itemIds, seriesIds -> DownloadCoverage(itemIds, seriesIds) }
            .distinctUntilChanged()

    override suspend fun downloadSeries(
        seriesId: String,
        episodeIds: Map<String, List<String>>?,
    ): Result<List<String>> = runCatchingRethrowingCancellation {
        withContext(Dispatchers.IO) {
            val prefs = downloadsStore.downloads.first()
            // The storage cap only needs to be evaluated once for the whole
            // enqueue batch: no bytes are actually downloaded here (the
            // DownloadWorker runs later), so every per-episode SUM(downloadedBytes)
            // would return an identical value. StoragePolicy.enforce reads the
            // current bytes once (via its injected provider) and compares
            // against both ceilings. The returned currentBytes is handed to
            // each per-episode start as a precomputed hint so the cap check
            // inside startDownload skips its own aggregate query.
            val batchCurrentBytes = storagePolicy.enforce()

            // Detail fetch and episode catalogue are independent round-trips —
            // start both before awaiting either so series download setup pays
            // max(detail, catalogue) instead of detail + catalogue.
            val detailDeferred = async { mediaRepository().getMediaDetail(seriesId, force = false).getOrThrow() }
            val snapshotDeferred = async { episodeCatalogue.loadSeriesEpisodes(seriesId) }

            val detail = detailDeferred.await()
            val imageUrl = imageUrlProvider.getImageUrl(seriesId, maxWidth = 300)
            val backdropUrl = imageUrlProvider.getBackdropUrl(seriesId, maxWidth = 1280)

            // Persist full series metadata (cast, studios, ratings, …) from the
            // fetched detail so the offline series screen is as rich as online.
            writer.saveOfflineMetadataForDetail(detail, imageUrl, backdropUrl)

            // One consolidated seasons + episodes load (single round-trip via
            // the catalogue) replaces the former getSeasons + per-season
            // getEpisodes fan-out. On failure, fall back to an empty snapshot so
            // the series metadata is still persisted and the run doesn't abort.
            val snapshot = snapshotDeferred.await()
                .getOrElse { EpisodeCatalogueSnapshot(seriesId, emptyList(), emptyMap(), emptySet(), emptyList(), 0L) }
            val seasons = snapshot.seasons
            val targetSeasons = if (episodeIds != null) {
                seasons.filter { it.id in episodeIds.keys }
            } else {
                seasons
            }

            // Per-episode artifact bundle (local poster/backdrop, trickplay,
            // external subtitles, intro/outro segments, rich offline metadata)
            // is delegated to DownloadDelegate — the same code path the single-
            // item intake uses (DownloadIntakeImpl.start). This is deliberate:
            // the series path must not re-implement the bundle recipe and risk
            // silently dropping an artifact (see DownloadIntake kdoc). Only the
            // series/season metadata + budget guard + concurrency permit live
            // here; everything else is DownloadDelegate.executeDownload.
            val delegate = downloadDelegate
            val qualityMaxBitrate = qualityToMaxBitrate(prefs.downloadQuality)
            val budgetHint = if (batchCurrentBytes >= 0) batchCurrentBytes else null
            val downloadIds = mutableListOf<String>()

            for (season in targetSeasons) {
                writer.saveOfflineMetadataForItem(season, null, null)

                val allEpisodes = snapshot.seasonEpisodes(season.id)
                val selectedEpisodeIds = episodeIds?.get(season.id)?.toSet()
                val episodes = if (selectedEpisodeIds != null) {
                    allEpisodes.filter { it.id in selectedEpisodeIds }
                } else {
                    allEpisodes
                }

                // The catching map drops the FAILED episodes (the transform
                // logs each one before yielding null); the trailing
                // filterNotNull narrows the nullable-completion type the
                // surviving list still carries.
                val episodeResults = downloadPermits.mapConcurrentCatching(episodes) { episode ->
                    try {
                        val episodeDetail = mediaRepository().getMediaDetail(episode.id, force = false).getOrNull()
                        // Single per-episode recipe shared with DownloadIntake.start
                        // via DownloadDelegate.startOne — no inline prepare/execute to
                        // drift out of sync. Series downloads bundle every external
                        // subtitle (null selection); per-item picker selection lives
                        // only on the single-item DownloadIntake.start path.
                        val result = episodeDetail?.let {
                            delegate.startOne(it, qualityMaxBitrate, null, budgetHint)
                        }
                        result?.downloadItem?.let { it.id to it.downloadPath }
                    } catch (ce: CancellationException) {
                        // Preserve structured concurrency: if the parent
                        // scope (e.g. user navigated away) is cancelled,
                        // the cancellation must propagate instead of
                        // being silently turned into a dropped result.
                        throw ce
                    } catch (e: Exception) {
                        // Surface the per-episode failure so the user
                        // has a clue why an episode is missing from the
                        // queue. Future: aggregate a failure count and
                        // expose it through the Result/uiState.
                        Log.w(TAG, "Failed to queue episode ${episode.id} (${episode.name})", e)
                        null
                    }
                }

                val enqueued = episodeResults.filterNotNull()
                enqueued.map { it.first }.forEach { downloadIds.add(it) }

                // The series row was seeded above with REMOTE poster/backdrop
                // URLs (so the per-episode saves don't each re-download the
                // series artwork). Persist the artwork as local files now, next
                // to the first enqueued episode, and re-upsert the series row
                // with those paths — otherwise the offline series screen's hero
                // and poster depend on Coil's cache and degrade to blurHash
                // whenever the preload raced or was evicted.
                val firstEpisodeDir = enqueued
                    .asSequence()
                    .mapNotNull { it.second?.takeIf { p -> p.isNotBlank() } }
                    .mapNotNull { File(it).parentFile }
                    .firstOrNull()
                if (firstEpisodeDir != null) {
                    val seriesArtwork = writer.downloadSeriesArtwork(seriesId, firstEpisodeDir)
                    if (seriesArtwork.posterPath != null || seriesArtwork.backdropPath != null) {
                        // Re-persist without re-preloading cast images: the
                        // preloads already ran for the seed above. This only
                        // swaps the artwork columns to the local files.
                        offlineMediaDao.upsert(
                            detail.toOfflineMediaEntity(
                                seriesArtwork.posterPath ?: imageUrl,
                                seriesArtwork.backdropPath ?: backdropUrl,
                            )
                        )
                    }
                }
            }

            downloadIds
        }
    }

    // ── Sidecar/artifact + write surface (forwards one-to-one) ─────────────
    // The inherited OfflineDownloadWriter members and the local reads forward
    // to [writer], the OfflineDownloadWriterCore single the DownloadDelegate
    // also writes through. The behavioral contracts are pinned by
    // DownloadRepositoryImplSubtitlesTest (androidHostTest),
    // OfflineDownloadWriterCoreTest and DownloadSidecarCoreTest (jvmTest).

    override suspend fun downloadTrickplayData(
        itemId: String,
        trickplayInfo: TrickplayInfo,
        downloadPath: String,
    ): Boolean = writer.downloadTrickplayData(itemId, trickplayInfo, downloadPath)

    override suspend fun downloadExternalSubtitles(
        itemId: String,
        mediaSourceId: String,
        mediaStreams: List<MediaStream>,
        downloadPath: String,
    ): Boolean = writer.downloadExternalSubtitles(itemId, mediaSourceId, mediaStreams, downloadPath)

    override suspend fun markSubtitlesPending(itemId: String) {
        writer.markSubtitlesPending(itemId)
    }

    override suspend fun downloadMediaSegments(itemId: String, downloadPath: String): Boolean =
        writer.downloadMediaSegments(itemId, downloadPath)

    override suspend fun downloadOfflineImage(
        itemId: String,
        imageType: String,
        maxWidth: Int,
        parentDir: File,
        fileName: String,
    ): String? = writer.downloadOfflineImage(itemId, imageType, maxWidth, parentDir, fileName)

    override suspend fun loadLocalSubtitleManifest(
        downloadPath: String,
        itemId: String?,
    ): OfflineSubtitleManifest? = writer.loadLocalSubtitleManifest(downloadPath, itemId)

    override suspend fun loadLocalSegments(itemId: String): List<MediaSegment>? =
        writer.loadLocalSegments(itemId)

    override suspend fun getDownloadFileInventory(itemId: String): DownloadFileInventory =
        writer.getDownloadFileInventory(itemId)

    override fun enqueueDownload(downloadId: String) = writer.enqueueDownload(downloadId)

    override suspend fun setDownloadPriority(id: String, priority: Int): Result<Unit> = runCatchingRethrowingCancellation {
        downloadDao.updatePriority(id, priority)
    }

    // The placement composites (the downloads screen's move-to-front /
    // lower-priority row actions — see the DownloadQueue KDoc): the placement
    // number is computed HERE, over the authoritative DAO snapshot, so a
    // concurrent queue change (the DownloadsViewModel's uiState list copy can
    // be stale) is seen before the write — the same arithmetic the ViewModel
    // computed over its possibly-stale list before this moved into the queue.
    // The persistence/notify path is the same updatePriority write
    // [setDownloadPriority] runs: Room re-emits getAllDownloads on the UPDATE,
    // so the write is the notify (no count re-issue — see the mutation-sites
    // note above resumeInterruptedDownloads).
    override suspend fun moveToFront(id: String): Result<Unit> = runCatchingRethrowingCancellation {
        val front = downloadDao.getMaxPriority()
        downloadDao.updatePriority(id, front + 1)
    }

    override suspend fun moveToBack(id: String): Result<Unit> = runCatchingRethrowingCancellation {
        val back = downloadDao.getMinPriority()
        downloadDao.updatePriority(id, back - 1)
    }

    /**
     * The keep-days retention sweep (see the interface KDoc). `playback_state`
     * is the played-state surface [PlayedStateSyncImpl] mirrors on every
     * watched flip (both the offline and the confirmed-online paths route
     * through `OfflineRepository.applyPlayedState` → this DAO), so
     * `isPlayed == true` is the "safe to reclaim" signal; an item with no
     * playback row (never written — a legacy download) is treated as
     * unwatched and protected.
     */
    override suspend fun sweepExpiredAutoDownloads(): AutoDownloadSweepResult {
        /**
         * One sweep step: any failure (except cancellation) logs [step]'s
         * context and abandons the whole sweep as EMPTY — a partial sweep
         * must never report or half-delete.
         */
        suspend fun <T> step(step: String, block: suspend () -> T): T? =
            runCatchingRethrowingCancellation { block() }
                .onFailure { Log.w(TAG, "Retention sweep $step failed", it) }
                .getOrNull()

        val keepDays = step("keep-days preference read") {
            downloadsStore.downloads.first().autoDownloadKeepDays
        } ?: return AutoDownloadSweepResult.EMPTY
        // 0 = off — the sweep is a no-op unless the user opted into a window.
        if (keepDays <= 0) return AutoDownloadSweepResult.EMPTY

        val cutoffMs = timeSource.nowEpochMillis() - keepDays.toLong() * MILLIS_PER_DAY
        val candidates = step("age query") {
            downloadDao.getCompletedOlderThan(cutoffMs)
        } ?: return AutoDownloadSweepResult.EMPTY
        if (candidates.isEmpty()) return AutoDownloadSweepResult.EMPTY

        val deletable = step("played-state lookup") {
            val playedById = playbackStateDao.getPlayedFlagsFor(candidates.map { it.mediaItemId })
                .associateBy(PlayedFlagRow::id)
            candidates.filter { playedById[it.mediaItemId]?.isPlayed == true }
        } ?: return AutoDownloadSweepResult.EMPTY
        if (deletable.isEmpty()) return AutoDownloadSweepResult.EMPTY

        // Reclaimed bytes are read before the rows are gone (the deletion
        // cascade removes them inside its transaction). A failed read is
        // tolerated — the count still reports, bytes just read zero.
        val bytesReclaimed = runCatchingRethrowingCancellation {
            downloadDao.getTotalBytesFor(deletable.map { it.id })
        }.getOrDefault(0L)
        step("deletion of ${deletable.size} downloads") {
            deletionCore.delete(
                downloads = deletable,
                deleteMetadataRows = {
                    deletable.map { it.mediaItemId }
                        .distinct()
                        .chunked(SQLITE_HOST_VARIABLE_CHUNK_SIZE)
                        .forEach { ids ->
                            offlineMediaDao.deleteByIds(ids)
                            playbackStateDao.deleteByIds(ids)
                            syncBaselineDao.deleteByIds(ids)
                        }
                },
            )
        } ?: return AutoDownloadSweepResult.EMPTY
        // Deliberately NO un-arm here (ADR-0015 decision 5): the sweep is
        // retention hygiene — a watch-boundary deletion — so a series swept to
        // zero rows keeps its arm and stays in the check's universe; its
        // pending Ask prompts survive too.
        return AutoDownloadSweepResult(deletable.size, bytesReclaimed).also {
            Log.i(TAG, "Retention sweep deleted ${it.deletedCount} downloads (${it.bytesReclaimed} bytes)")
        }
    }

    override suspend fun seriesPolicy(seriesId: String): AutoDownloadMode? =
        downloadPolicyDao.getPolicyBySeriesId(seriesId)?.mode?.toEnumOrNull()

    override suspend fun hasSeriesPolicies(): Boolean = downloadPolicyDao.countPolicies() > 0

    override suspend fun armedSeriesIds(): List<String> =
        // Parseable arms only (see the interface KDoc's fail-safe note): an
        // unknown mode name is inert by the downloads.status convention, so it
        // joins neither the universe nor the armed list.
        observeArmedSeries().first().map(SeriesDownloadArm::seriesId)

    override fun observeArmedSeries(): Flow<List<SeriesDownloadArm>> =
        downloadPolicyDao.observePolicies().map { rows ->
            rows.mapNotNull { row ->
                row.mode.toEnumOrNull<AutoDownloadMode>()?.let { mode ->
                    SeriesDownloadArm(seriesId = row.seriesId, mode = mode, seriesName = row.seriesName)
                }
            }
        }

    override suspend fun armSeries(seriesId: String, seriesName: String) {
        // Arm without downloading — the arr auto-arm sync's add-only write
        // (gh-225 follow-up). The OfflineDownloadWriterCore implicit-arm
        // pattern: insert-if-absent never clobbers an existing row (an
        // explicit INSTANT/ASK/NEVER sheet override, or an earlier arm), and
        // a blank display name is backfilled without overwriting a set one.
        val existingArm = downloadPolicyDao.getPolicyBySeriesId(seriesId)
        if (existingArm == null) {
            downloadPolicyDao.insertPolicyIfAbsent(
                SeriesDownloadPolicyEntity(
                    seriesId = seriesId,
                    mode = AutoDownloadMode.FOLLOW_GLOBAL.name,
                    seriesName = seriesName,
                ),
            )
        } else if (existingArm.seriesName.isBlank() && seriesName.isNotBlank()) {
            downloadPolicyDao.updatePolicySeriesName(seriesId, seriesName)
        }
    }

    override suspend fun manualArmSeries(seriesId: String, seriesName: String) {
        // The manual entries' verb: a raw NEVER tombstone flips back to
        // FOLLOW_GLOBAL through the one upsert body (setSeriesPolicy), then
        // armSeries runs insert-if-absent — a no-op on the now-existing row
        // except the blank-name backfill. Any other row state rides
        // armSeries alone, so an explicit override is never demoted. The arr
        // sync keeps calling armSeries directly: only a user action re-arms
        // a tombstone. One write transaction so a concurrent sweep/pass
        // cannot interleave between the read, the flip and the insert.
        database.withTransaction {
            if (downloadPolicyDao.getPolicyBySeriesId(seriesId).isNeverTombstone()) {
                setSeriesPolicy(seriesId, AutoDownloadMode.FOLLOW_GLOBAL)
            }
            armSeries(seriesId, seriesName)
        }
    }

    override suspend fun clearSeriesArmIfNoDownloads(seriesId: String) {
        // One write transaction (the manualArmSeries shape): the download
        // check, the tombstone check and the deletions must be atomic against
        // a concurrent setSeriesPolicy(NEVER) — a read-then-delete outside a
        // transaction could erase a tombstone that landed between the two,
        // and the follow-up arr auto-arm sync would resurrect it.
        database.withTransaction {
            if (downloadDao.getDownloadsForSeries(seriesId).isNotEmpty()) return@withTransaction
            // An explicit NEVER row is the "never auto-download" tombstone,
            // not a live arm: it must survive the zero-rows clear, because the
            // follow-up arr auto-arm sync re-arms any series with NO policy
            // row — an erased tombstone would be resurrected (re-arming a
            // series the user explicitly barred). Unparseable rows stay
            // deletable as before. The ROW survives, but its pending Ask
            // prompts die exactly like a setSeriesPolicy(NEVER): prompts
            // recorded under a policy that no longer wants them are dead.
            if (downloadPolicyDao.getPolicyBySeriesId(seriesId).isNeverTombstone()) {
                downloadPolicyDao.deleteSuggestionsBySeriesId(seriesId)
                return@withTransaction
            }
            downloadPolicyDao.deletePolicyBySeriesId(seriesId)
            downloadPolicyDao.deleteSuggestionsBySeriesId(seriesId)
        }
    }

    // The raw-mode tombstone fold shared by the manual re-arm and the
    // zero-rows clear: decode through the same toEnumOrNull helper the
    // armed reads use, never the resolved mode.
    private fun SeriesDownloadPolicyEntity?.isNeverTombstone(): Boolean =
        this?.mode.toEnumOrNull<AutoDownloadMode>() == AutoDownloadMode.NEVER

    override suspend fun seriesPolicies(seriesIds: List<String>): Map<String, AutoDownloadMode> =
        if (seriesIds.isEmpty()) {
            emptyMap()
        } else {
            val policies = mutableMapOf<String, AutoDownloadMode>()
            downloadPolicyDao.getPoliciesBySeriesIds(seriesIds).forEach { row ->
                val mode: AutoDownloadMode? = row.mode.toEnumOrNull()
                if (mode != null) policies[row.seriesId] = mode
            }
            policies
        }

    override suspend fun setSeriesPolicy(seriesId: String, mode: AutoDownloadMode?) {
        if (mode == null) {
            downloadPolicyDao.deletePolicyBySeriesId(seriesId)
        } else {
            // An upsert replaces the whole row, so re-confirming a sheet chip
            // would blank the arm display name a download backfilled — carry
            // the cached name over (blank for a genuinely new row; the next
            // download re-backfills either way).
            val cachedName = downloadPolicyDao.getPolicyBySeriesId(seriesId)?.seriesName.orEmpty()
            downloadPolicyDao.upsertPolicy(
                SeriesDownloadPolicyEntity(seriesId = seriesId, mode = mode.name, seriesName = cachedName),
            )
        }
        // NEVER and disarm both invalidate the series' pending prompts — they
        // were recorded under a policy that no longer wants them. FOLLOW_GLOBAL
        // keeps them (ADR-0015): it is an ARM — the sheet's "Default" — whose
        // prompts stay answerable at zero rows.
        if (mode == null || mode == AutoDownloadMode.NEVER) {
            downloadPolicyDao.deleteSuggestionsBySeriesId(seriesId)
        }
    }

    override fun observeAutoDownloadSuggestions(): Flow<List<AutoDownloadSuggestion>> =
        downloadPolicyDao.observePendingSuggestions().map { rows -> rows.map { it.toSuggestion() } }

    override suspend fun recordAutoDownloadSuggestions(suggestions: List<AutoDownloadSuggestion>): Int {
        if (suggestions.isEmpty()) return 0
        val knownIds = downloadPolicyDao.getKnownSuggestionIds(suggestions.map { it.episodeId }).toSet()
        val fresh = suggestions.filter { it.episodeId !in knownIds }
        if (fresh.isNotEmpty()) {
            downloadPolicyDao.upsertSuggestions(fresh.map { it.toEntity() })
        }
        return fresh.size
    }

    override suspend fun autoDownloadSuggestionsByIds(episodeIds: List<String>): List<AutoDownloadSuggestion> =
        if (episodeIds.isEmpty()) {
            emptyList()
        } else {
            downloadPolicyDao.getPendingSuggestionsByIds(episodeIds).map { it.toSuggestion() }
        }

    override suspend fun dismissAutoDownloadSuggestions(episodeIds: List<String>) {
        if (episodeIds.isNotEmpty()) {
            downloadPolicyDao.dismissSuggestions(episodeIds, timeSource.nowEpochMillis())
        }
    }

    // The entity/domain mappers (MediaItem/MediaDetail to OfflineMediaEntity,
    // MediaItem to PlaybackStateEntity, DownloadEntity to DownloadItem,
    // DownloadProgressRow to DownloadProgress) live in OfflineMediaMappers.kt -
    // the single owner of the offline/download column semantics, shared with
    // OfflineRepositoryImpl's read side.

    /**
     * The orphan prune runs as the core's post-transaction step (transiently
     * un-pruned orphan rows are observable between the two transactions), and
     * the cast-image prune runs too - its reference scan only deletes files no
     * surviving offline row references, so it never removes a referenced cast
     * image.
     *
     * [keepSeriesArm] encodes ADR-0015's un-arm verb split: the default false
     * (list-management deletion) runs the zero-rows clear; the watch-boundary
     * callers pass true and leave the arm standing.
     */
    private suspend fun cleanupDownloadFiles(entity: DownloadEntity, keepSeriesArm: Boolean = false) {
        deletionCore.delete(
            downloads = listOf(entity),
            deleteMetadataRows = {
                offlineMediaDao.deleteById(entity.mediaItemId)
                playbackStateDao.deleteById(entity.mediaItemId)
                syncBaselineDao.deleteById(entity.mediaItemId)
            },
        )
        if (!keepSeriesArm) entity.seriesId?.let { clearSeriesArmIfNoDownloads(it) }
    }

    /**
     * Maps a [DownloadQuality] preference to the max bitrate (bits/s) passed
     * to the stream-URL builder. `null` means "no cap" → original quality.
     * Values are aligned with [AdaptiveBitrateManager] streaming presets so
     * the downloaded file matches what the user would see streamed at the
     * equivalent quality.
     */
    private fun qualityToMaxBitrate(quality: DownloadQuality): Int? = quality.maxBitrate

    companion object {
        private const val TAG = "DownloadRepository"

        /** Keep-days → cutoff conversion (the retention sweep's day unit). */
        private const val MILLIS_PER_DAY = 24L * 60 * 60 * 1000

        // Exponential backoff base delay applied to every DownloadWorker
        // request so a flaky server is not hammered by concurrent retries.
        // Mirrored by DownloadRecoveryInitializer so cold-start re-enqueues
        // back off identically. WorkManager caps each retry delay at 5h.
        const val DOWNLOAD_BACKOFF_DELAY_MS = 30_000L
    }
}

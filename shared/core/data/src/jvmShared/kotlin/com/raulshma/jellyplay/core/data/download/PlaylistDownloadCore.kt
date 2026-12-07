package com.raulshma.jellyplay.core.data.download

import com.raulshma.jellyplay.core.concurrency.runCatchingRethrowingCancellation
import com.raulshma.jellyplay.core.data.repository.MediaRepositoryAccess
import com.raulshma.jellyplay.core.data.repository.OfflineDownloadWriterCore
import com.raulshma.jellyplay.core.data.repository.OfflinePlaylistStore
import com.raulshma.jellyplay.core.data.repository.PlaylistEntriesReader
import com.raulshma.jellyplay.core.data.util.ImageUrlProvider
import com.raulshma.jellyplay.core.model.DownloadQuality
import com.raulshma.jellyplay.core.model.DownloadStatus
import com.raulshma.jellyplay.core.model.MediaItem
import com.raulshma.jellyplay.core.model.PlaylistEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

/** The page size the playlist batch enumerates the server's entry list in. */
private const val PLAYLIST_SCAN_PAGE_SIZE = 200

/** How many entry details the estimate fan-out resolves at once (the batch's own width). */
private const val ESTIMATE_WIDTH = 4

/**
 * The playlist batch verb behind [DownloadIntake.startPlaylist] — the
 * playlist-shaped sibling of `DownloadRepositoryImpl.downloadSeries`. It
 * shares that path's [BatchDownloadCore] (one storage-cap check, the
 * quality every entry starts at, all external subtitles, the 4-wide resolve →
 * start fan-out), so a playlist entry downloads exactly the way the same
 * item would from its own detail screen.
 *
 * Three things are the playlist's own:
 *  - the entry list is read in full first (every page), because the saved
 *    list below is the playlist's content, loaded page or not;
 *  - the sheet's [entryItemIds] narrows what is QUEUED (distinct item ids;
 *    null = every entry) and never what is SAVED — the copy is the playlist;
 *  - the playlist's offline copy — its `offline_media` row plus the saved
 *    entry list (`offline_playlist_entries`) — is written here, and only
 *    here, after the fan-out. Nothing is written when the batch cannot start
 *    (a fetch or the storage policy refuses) or when no selected entry ended
 *    up queued or on the device, so the shelf never carries an empty shell.
 *    Writing the copy last also means a prune that runs mid-batch cannot
 *    delete a copy that does not exist yet.
 *
 * Episode entries arm their series like any episode download (the writer's
 * implicit-arm funnel); already-downloaded entries come back COMPLETED from
 * the writer's dedupe and are counted, not restarted.
 */
class PlaylistDownloadCore(
    private val playlistEntriesReader: PlaylistEntriesReader,
    private val mediaRepository: MediaRepositoryAccess,
    private val imageUrlProvider: ImageUrlProvider,
    private val writer: OfflineDownloadWriterCore,
    private val offlinePlaylistStore: OfflinePlaylistStore,
    private val downloadBatch: BatchDownloadCore,
) {
    // Shared across initial and late-page estimate() collectors so concurrent
    // detail reads never exceed ESTIMATE_WIDTH while the sheet is open.
    private val estimatePermits = Semaphore(ESTIMATE_WIDTH)

    suspend fun startPlaylist(
        playlistId: String,
        entryItemIds: Set<String>? = null,
        quality: DownloadQuality? = null,
        saveOnly: Boolean = false,
    ): Result<PlaylistDownloadResult> =
        runCatchingRethrowingCancellation {
            withContext(Dispatchers.IO) {
                // The cap check is the batch's first act when queueing media:
                // a refused batch leaves no row behind. Save-only batches never
                // enqueue media transfers.
                val batch = if (saveOnly) null else downloadBatch.openBatch(quality)

                // The playlist's own row and its entry pages are independent
                // round-trips — start the detail read before enumerating.
                val detailDeferred = async {
                    mediaRepository().getMediaDetail(playlistId, force = false).getOrThrow()
                }
                val entries = readAllEntries(playlistId)
                val detail = detailDeferred.await()

                // One start per distinct item: an item listed twice is one
                // download row behind two positions, and the counts are of
                // downloads, not positions. The selection filters what is
                // queued; the saved list below stays every entry.
                val distinct = entries.distinctBy { it.item.id }.map { it.item }
                val targets = if (entryItemIds == null) distinct else distinct.filter { it.id in entryItemIds }

                var queued = 0
                var alreadyDownloaded = 0
                var unavailable = 0
                if (batch == null) {
                    // Save-only mode: verify each target is still available
                    // locally without starting a transfer if retention deleted
                    // it or its file went missing.
                    for (target in targets) {
                        if (writer.isLocallyAvailable(target.id)) {
                            alreadyDownloaded++
                        } else {
                            unavailable++
                        }
                    }
                } else {
                    val starts = downloadBatch.startAll(targets, batch)
                    for (start in starts) {
                        when (start) {
                            is BatchItemStart.Unavailable -> unavailable++
                            is BatchItemStart.Started ->
                                if (start.download.status == DownloadStatus.COMPLETED) alreadyDownloaded++ else queued++
                        }
                    }
                }

                if (queued + alreadyDownloaded == 0) {
                    return@withContext PlaylistDownloadResult(queued, alreadyDownloaded, unavailable)
                }

                writer.saveOfflineMetadataForDetail(
                    detail,
                    imageUrlProvider.getImageUrlOrNull(detail.item.id, detail.posterImageTag),
                    detail.backdropImageTag?.let { imageUrlProvider.getBackdropUrl(detail.item.id, maxWidth = 1280, tag = it) },
                )
                offlinePlaylistStore.replaceAll(playlistId, entries)

                PlaylistDownloadResult(queued, alreadyDownloaded, unavailable)
            }
        }

    /**
     * The pre-download sheet's byte estimate: resolves each entry's detail
     * (the same cached read the batch's own resolve takes, so nothing is
     * fetched twice) [ESTIMATE_WIDTH] at a time and emits one
     * [PlaylistItemFootprint] per entry as it lands — the sheet sums what it
     * has and shows the rest as pending. An entry whose detail does not
     * resolve emits a null footprint (size unknown, never a failure: an
     * estimate is advisory). Collecting the flow runs it; cancelling the
     * collector (sheet dismissed) stops the fan-out.
     */
    fun estimate(items: List<MediaItem>): Flow<PlaylistItemFootprint> = channelFlow {
        for (item in items.distinctBy { it.id }) {
            launch {
                estimatePermits.withPermit {
                    val size = mediaRepository()
                        .getMediaDetail(item.id, force = false)
                        .getOrNull()
                        ?.mediaSources
                        ?.firstOrNull()
                        ?.size
                    send(PlaylistItemFootprint(itemId = item.id, sizeBytes = size))
                }
            }
        }
    }

    /**
     * Every entry of the playlist, in order, across every page. Stops at the
     * server's total or at an empty page — whichever comes first — so a
     * server that under-reports its total cannot loop this. Steps by the
     * server's own page count, never by the rows the parental rating filter
     * left (a withheld entry would otherwise be read around, and its
     * neighbours twice).
     */
    private suspend fun readAllEntries(playlistId: String): List<PlaylistEntry> {
        val entries = mutableListOf<PlaylistEntry>()
        var startIndex = 0
        while (true) {
            val page = playlistEntriesReader
                .getPlaylistEntries(playlistId, startIndex = startIndex, limit = PLAYLIST_SCAN_PAGE_SIZE)
                .getOrThrow()
            entries += page.entries
            startIndex += page.serverPageCount
            if (page.serverPageCount == 0 || startIndex >= page.totalRecordCount) break
        }
        return entries
    }
}

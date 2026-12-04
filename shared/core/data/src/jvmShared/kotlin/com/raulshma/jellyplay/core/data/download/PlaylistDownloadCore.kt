package com.raulshma.jellyplay.core.data.download

import com.raulshma.jellyplay.core.concurrency.runCatchingRethrowingCancellation
import com.raulshma.jellyplay.core.data.repository.MediaRepositoryAccess
import com.raulshma.jellyplay.core.data.repository.OfflineDownloadWriterCore
import com.raulshma.jellyplay.core.data.repository.OfflinePlaylistStore
import com.raulshma.jellyplay.core.data.repository.PlaylistEntriesReader
import com.raulshma.jellyplay.core.data.util.ImageUrlProvider
import com.raulshma.jellyplay.core.model.DownloadStatus
import com.raulshma.jellyplay.core.model.PlaylistEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.withContext

/** The page size the playlist batch enumerates the server's entry list in. */
private const val PLAYLIST_SCAN_PAGE_SIZE = 200

/**
 * The playlist batch verb behind [DownloadIntake.startPlaylist] — the
 * playlist-shaped sibling of `DownloadRepositoryImpl.downloadSeries`. It
 * shares that path's [BatchDownloadCore] (one storage-cap check, the default
 * quality, all external subtitles, the 4-wide resolve → start fan-out), so a
 * playlist entry downloads exactly the way the same item would from its own
 * detail screen.
 *
 * Two things are the playlist's own:
 *  - the entry list is read in full first (every page), because the saved
 *    list below is the playlist's content, loaded page or not;
 *  - the playlist's offline copy — its `offline_media` row plus the saved
 *    entry list (`offline_playlist_entries`) — is written here, and only
 *    here, after the fan-out. Nothing is written when the batch cannot start
 *    (a fetch or the storage policy refuses) or when no entry ended up
 *    queued or on the device, so the shelf never carries an empty shell.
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
    suspend fun startPlaylist(playlistId: String): Result<PlaylistDownloadResult> =
        runCatchingRethrowingCancellation {
            withContext(Dispatchers.IO) {
                // The cap check is the batch's first act: a refused batch
                // leaves no row behind.
                val batch = downloadBatch.openBatch()

                // The playlist's own row and its entry pages are independent
                // round-trips — start the detail read before enumerating.
                val detailDeferred = async {
                    mediaRepository().getMediaDetail(playlistId, force = false).getOrThrow()
                }
                val entries = readAllEntries(playlistId)
                val detail = detailDeferred.await()

                // One start per distinct item: an item listed twice is one
                // download row behind two positions, and the counts are of
                // downloads, not positions.
                val starts = downloadBatch.startAll(entries.distinctBy { it.item.id }.map { it.item }, batch)

                var queued = 0
                var alreadyDownloaded = 0
                var unavailable = 0
                for (start in starts) {
                    when (start) {
                        is BatchItemStart.Unavailable -> unavailable++
                        is BatchItemStart.Started ->
                            if (start.download.status == DownloadStatus.COMPLETED) alreadyDownloaded++ else queued++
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
     * Every entry of the playlist, in order, across every page. Stops at the
     * server's total or at an empty page — whichever comes first — so a
     * server that under-reports its total cannot loop this.
     */
    private suspend fun readAllEntries(playlistId: String): List<PlaylistEntry> {
        val entries = mutableListOf<PlaylistEntry>()
        var startIndex = 0
        while (true) {
            val page = playlistEntriesReader
                .getPlaylistEntries(playlistId, startIndex = startIndex, limit = PLAYLIST_SCAN_PAGE_SIZE)
                .getOrThrow()
            entries += page.entries
            startIndex += page.entries.size
            if (page.entries.isEmpty() || startIndex >= page.totalRecordCount) break
        }
        return entries
    }
}

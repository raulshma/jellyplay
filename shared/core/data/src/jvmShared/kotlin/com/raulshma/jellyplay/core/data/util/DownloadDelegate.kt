package com.raulshma.jellyplay.core.data.util

import com.raulshma.jellyplay.core.data.log.Log
import com.raulshma.jellyplay.core.data.repository.DownloadStartRequest
import com.raulshma.jellyplay.core.data.repository.OfflineDownloadWriter
import com.raulshma.jellyplay.core.data.repository.PlaybackRepository
import com.raulshma.jellyplay.core.model.DownloadItem
import com.raulshma.jellyplay.core.model.MediaDetail
import com.raulshma.jellyplay.core.model.MediaStream
import com.raulshma.jellyplay.core.model.MediaType
import com.raulshma.jellyplay.core.model.pathExtension
import com.raulshma.jellyplay.core.model.StreamType
import kotlinx.coroutines.CancellationException

// V3 downloads conveyor: moved verbatim from the legacy :core:data shim
// (same package). The `@ApplicationContext Context` ctor param was removed —
// it was only ever touched by `android.util.Log`, which now routes through
// the module's Log facade — and the `@Singleton`/`@Inject` annotations were
// stripped: Koin (dataJvmModule) owns construction, and the legacy DataModule
// bridges Hilt injectors (DownloadIntakeImpl) to the single via koin().get().

data class DownloadRequest(
    val mediaItemId: String,
    val name: String,
    val mediaType: String,
    val mediaSourceId: String,
    val downloadUrl: String,
    val imageUrl: String,
    val imageBlurHash: String?,
    val trickplayInfo: com.raulshma.jellyplay.core.model.TrickplayInfo? = null,
    val mediaStreams: List<MediaStream> = emptyList(),
    // Full server detail for the item being downloaded. Persisted into the
    // offline store so the redesigned offline detail screens can show cast,
    // studios, ratings, overview, etc. — instead of the bare stub used before.
    val detail: MediaDetail? = null,
    // Original container format from the Jellyfin MediaSource ("mkv", "mp4",
    // "ts", ...). Used to derive the on-disk file extension and to attach the
    // correct MIME type to the player engine at playback time.
    val container: String? = null,
    // Subset of SUBTITLE stream indices (by [MediaStream.index]) to bundle for
    // offline use. Null means "every external/deliverable subtitle" (the
    // historical default). When non-null, [executeDownload] pre-filters the
    // streams handed to the writer so only the user's selection is fetched and
    // recorded in the subtitle manifest. Non-subtitle streams are always passed
    // through unchanged.
    val selectedSubtitleIndices: Set<Int>? = null,
)

// DownloadResult lives in shared/core/data commonMain (same package,
// re-exported) so feature modules in shared/ can consume it.

class DownloadDelegate(
    // Narrowed to the write surface only — pause/resume/cancel, series-batch
    // orchestration, and status queries live on DownloadRepository but the
    // per-item recipe never touches them. Depending on OfflineDownloadWriter
    // (not the 25-method DownloadRepository) keeps this module's seam honest
    // and lets the recipe be tested with a fake writer.
    private val writer: OfflineDownloadWriter,
    private val playbackRepository: PlaybackRepository,
    /** Poster/backdrop URLs for the request + the offline artwork rows. */
    private val imageUrlProvider: ImageUrlProvider,
) {

    /**
     * Builds a [DownloadRequest] from [detail]. [maxBitrate] (bits per second)
     * is applied to the stream URL so the server transcodes to the user's
     * chosen download quality; pass null for original quality. [selectedSubtitleIndices]
     * narrows the external subtitles bundled offline to the given stream indices
     * (null = all external/deliverable subtitles).
     */
    suspend fun prepareDownloadRequest(
        detail: MediaDetail,
        maxBitrate: Int? = null,
        selectedSubtitleIndices: Set<Int>? = null,
    ): DownloadRequest? {
        val item = detail.item
        // Books have no MediaSources at all — the transfer URL is the
        // direct-download endpoint so the original file lands on disk
        // byte-for-byte (the reader paginates the file itself). The fork must
        // precede the source resolution or every real book no-ops here.
        val isBook = item.mediaType == MediaType.BOOK
        val source = detail.mediaSources.firstOrNull()
        if (!isBook && source == null) return null
        val downloadUrl = when {
            isBook -> playbackRepository.getBookDownloadUrl(item.id)
            else -> playbackRepository.getStreamUrl(
                itemId = item.id,
                mediaSourceId = source?.id ?: item.id,
                maxBitrate = maxBitrate,
            )
        }
        if (downloadUrl.isBlank()) return null
        val imageUrl = imageUrlProvider.getImageUrl(item.id, maxWidth = 300)
        val mediaType = when (item.mediaType) {
            MediaType.AUDIO, MediaType.MUSIC -> MediaType.AUDIO.name
            else -> item.mediaType.name
        }
        return DownloadRequest(
            mediaItemId = item.id,
            name = item.name,
            mediaType = mediaType,
            mediaSourceId = source?.id ?: item.id,
            downloadUrl = downloadUrl,
            imageUrl = imageUrl,
            imageBlurHash = item.blurHashes.primary,
            trickplayInfo = source?.trickplayInfo,
            mediaStreams = source?.mediaStreams ?: emptyList(),
            detail = detail,
            container = source?.container
                // Books: the extension rides the file Path (their only format carrier).
                ?: detail.path?.pathExtension()?.ifBlank { null },
            selectedSubtitleIndices = selectedSubtitleIndices,
        )
    }

    /**
     * The single per-item download recipe — prepare + execute in one call.
     *
     * **Why this exists.** Single-item intake (`DownloadIntake.start`) and the
     * batch fan-out (`BatchDownloadCore`, riding every multi-item download —
     * the series batch's per-episode loop) both need the same "build a
     * request, run it" sequence. Previously each inlined
     * `prepareDownloadRequest` + `executeDownload`, kept in sync only by
     * comments — a future change to one (a new pre-step, a retry) would silently
     * miss the other. Folding the recipe here means both paths call the same
     * code; the only thing they disagree on (the budget hint) is a parameter.
     *
     * Returns null when [prepareDownloadRequest] yields no request (no media
     * source / blank URL) so callers can decide whether that's an error
     * (single-item intake reports it) or a skip (the batch fan-out reports
     * the item as unavailable).
     */
    suspend fun startOne(
        detail: MediaDetail,
        maxBitrate: Int? = null,
        selectedSubtitleIndices: Set<Int>? = null,
        precomputedCurrentBytes: Long? = null,
    ): DownloadResult? {
        val request = prepareDownloadRequest(detail, maxBitrate, selectedSubtitleIndices) ?: return null
        return executeDownload(request, precomputedCurrentBytes)
    }

    suspend fun executeDownload(
        request: DownloadRequest,
        /**
         * Pre-fetched `SUM(downloadedBytes)` to skip the per-call budget query.
         * Series batches pass the value computed once up-front (see
         * `DownloadRepositoryImpl.downloadSeries`); single-item callers leave
         * this null and let `startDownload` query the DAO normally.
         */
        precomputedCurrentBytes: Long? = null,
    ): DownloadResult {
        // For episodes, propagate the parent series/season ids so the downloads
        // row is linked to its series. Without these, deleteOfflineSeries
        // (WHERE seriesId = :seriesId) finds no rows and leaves episode files +
        // download rows orphaned behind a deleted series. THE single episode
        // guard (the former six per-field if-checks): the linkage fields are
        // non-null only when the originating detail item is an episode — the
        // writer consumes them verbatim.
        val episode = request.detail?.item?.takeIf { it.mediaType == MediaType.EPISODE }
        val result = writer.startDownload(
            DownloadStartRequest(
                mediaItemId = request.mediaItemId,
                name = request.name,
                mediaType = request.mediaType,
                mediaSourceId = request.mediaSourceId,
                downloadUrl = request.downloadUrl,
                imageUrl = request.imageUrl,
                imageBlurHash = request.imageBlurHash,
                container = request.container,
                seriesId = episode?.seriesId,
                seasonId = episode?.seasonId,
                seriesName = episode?.seriesName,
                seasonName = episode?.seasonName,
                episodeNumber = episode?.episodeNumber,
                seasonNumber = episode?.seasonNumber,
                precomputedCurrentBytes = precomputedCurrentBytes,
            )
        )
        return result.fold(
            onSuccess = { downloadItem ->
                if (downloadItem.status == com.raulshma.jellyplay.core.model.DownloadStatus.PENDING) {
                    writer.enqueueDownload(downloadItem.id)
                    try {
                        // Download poster + backdrop to local files so they render
                        // offline; fall back to the remote URL if a download fails.
                        // Filenames are keyed by mediaItemId so items sharing the
                        // flat downloads dir don't overwrite each other.
                        //
                        // Episodes attempt their own Backdrop too (issue #147
                        // image parity): the online Continue Watching row asks
                        // the server for the episode's Backdrop and falls back
                        // to its Primary thumb, so the offline CW row must be
                        // able to resolve the same episode-level backdrop. When
                        // the server has none (the common case — Jellyfin rarely
                        // carries a backdrop per episode) the fetch returns null
                        // and the row's backdropPath STAYS null: the offline home
                        // episodes flow then skips the series-backdrop
                        // substitution (see OfflineRepositoryImpl.getOfflineEpisodes)
                        // so the wide card falls back to the episode's own
                        // primary, matching the online fallback chain. The
                        // offline DETAIL hero still substitutes the series
                        // backdrop via resolveEpisodeArtwork — the same
                        // image the online detail hero resolves to.
                        val parentDir = java.io.File(downloadItem.downloadPath).parentFile
                        val localPoster = if (parentDir != null) {
                            writer.downloadOfflineImage(
                                request.mediaItemId, "Primary", 300, parentDir,
                                com.raulshma.jellyplay.core.data.repository.DownloadArtifacts.posterFile(request.mediaItemId),
                            ) ?: request.imageUrl
                        } else {
                            request.imageUrl
                        }
                        val localBackdrop = if (parentDir != null) {
                            val backdropUrl = imageUrlProvider.getBackdropUrl(request.mediaItemId, maxWidth = 1280)
                            writer.downloadOfflineImage(
                                request.mediaItemId, "Backdrop", 1280, parentDir,
                                com.raulshma.jellyplay.core.data.repository.DownloadArtifacts.backdropFile(request.mediaItemId),
                            ) ?: if (episode != null) null else backdropUrl
                        } else {
                            null
                        }
                        // Persist full metadata when the originating MediaDetail
                        // is available (overview, cast, studios, ratings, …);
                        // otherwise fall back to the minimal item path so we
                        // never leave the download without an offline row.
                        val detail = request.detail
                        // Download up to 10 cast/person images to disk (keyed by
                        // personId) so the offline detail cast row renders without
                        // network even after Coil's memory cache evicts the entries
                        // (memory pressure, app restart, or rows downloaded before
                        // cast preloading existed). Best-effort: failures are
                        // swallowed per-image and never block the download. The
                        // shared flat downloads dir + personId-keyed filenames mean
                        // the same image satisfies every item referencing that id.
                        if (detail != null && parentDir != null) {
                            detail.people
                                .filter { it.hasCastImage() }
                                .take(CAST_IMAGE_MAX_COUNT)
                                .forEach { person ->
                                    try {
                                        writer.downloadOfflineImage(
                                            person.id, "Primary", CAST_IMAGE_WIDTH, parentDir,
                                            com.raulshma.jellyplay.core.data.repository.DownloadArtifacts.personImageFile(person.id),
                                        )
                                    } catch (ce: CancellationException) {
                                        throw ce
                                    } catch (_: Exception) {
                                        // Best-effort: a failed cast image must not
                                        // abort the download or other metadata writes.
                                    }
                                }
                        }
                        if (detail != null) {
                            writer.saveOfflineMediaDetail(
                                detail,
                                localPoster,
                                localBackdrop,
                            )
                        } else {
                            val minimalItem = com.raulshma.jellyplay.core.model.MediaItem(
                                id = request.mediaItemId,
                                name = request.name,
                                mediaType = com.raulshma.jellyplay.core.model.MediaType.MOVIE,
                            )
                            writer.saveOfflineMediaItem(
                                minimalItem,
                                localPoster,
                                localBackdrop,
                            )
                        }
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (e: Exception) {
                        Log.d(TAG, "Failed to persist offline images for ${request.mediaItemId}", e)
                    }
                    request.trickplayInfo?.let { info ->
                        try {
                            if (!writer.downloadTrickplayData(request.mediaItemId, info, downloadItem.downloadPath)) {
                                Log.d(TAG, "Trickplay sync failed for ${request.mediaItemId}")
                            }
                        } catch (ce: CancellationException) {
                            throw ce
                        } catch (_: Exception) {}
                    }
                    // Bundle external subtitles + intro/outro segments for offline use.
                    // When the request carries a selected-subtitle set, narrow the
                    // streams to that subset first so the writer (and the manifest it
                    // writes) only record the user's pick; non-subtitle streams pass
                    // through unchanged since the writer filters to subtitles itself.
                    val subtitleStreams = when (request.selectedSubtitleIndices) {
                        null -> request.mediaStreams
                        else -> request.mediaStreams.filter { stream ->
                            stream.type != StreamType.SUBTITLE ||
                                stream.index in request.selectedSubtitleIndices
                        }
                    }
                    if (subtitleStreams.isNotEmpty()) {
                        // saveOfflineMediaDetail above already seeded the
                        // freshness baseline with THIS detail's subtitle
                        // signature. If the bundle now fails, that seed would
                        // mask the failure forever: the next check compares
                        // identical signatures, never flags, and the item
                        // plays offline with no subtitles. Marking the axis
                        // pending forces the next check/resync to retry until
                        // a fetch actually lands.
                        val subtitlesOk = try {
                            writer.downloadExternalSubtitles(
                                request.mediaItemId,
                                request.mediaSourceId,
                                subtitleStreams,
                                downloadItem.downloadPath,
                            )
                        } catch (ce: CancellationException) {
                            throw ce
                        } catch (e: Exception) {
                            Log.d(TAG, "Subtitles sync threw for ${request.mediaItemId}", e)
                            false
                        }
                        if (!subtitlesOk) {
                            Log.d(TAG, "Subtitles sync failed for ${request.mediaItemId}")
                            try {
                                writer.markSubtitlesPending(request.mediaItemId)
                            } catch (ce: CancellationException) {
                                throw ce
                            } catch (e: Exception) {
                                Log.d(TAG, "Failed to mark subtitles pending for ${request.mediaItemId}", e)
                            }
                        }
                    }
                    try {
                        if (!writer.downloadMediaSegments(request.mediaItemId, downloadItem.downloadPath)) {
                            Log.d(TAG, "Segments sync failed for ${request.mediaItemId}")
                        }
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (_: Exception) {}
                }
                DownloadResult(downloadItem = downloadItem, error = null)
            },
            onFailure = { error ->
                DownloadResult(downloadItem = null, error = error.message ?: "Download failed")
            },
        )
    }

    private companion object {
        private const val TAG = "DownloadDelegate"

        // Max number of cast/person images persisted to disk per item. Caps the
        // per-download image-fetch cost; the cast row rarely needs more than the
        // top-billed handful, and the rest fall back to the remote URL/blurhash.
        const val CAST_IMAGE_MAX_COUNT = 10

        // Pixel width requested for each cast portrait. Cast thumbnails render
        // small, so 200px is ample and keeps disk + bandwidth low (matches the
        // width the online cast row requests via ImageUrlProvider).
        const val CAST_IMAGE_WIDTH = 200
    }
}

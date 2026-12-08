package com.raulshma.jellyplay.core.data.download

import com.raulshma.jellyplay.core.data.repository.DownloadRepository
import com.raulshma.jellyplay.core.data.repository.DetailFeed
import com.raulshma.jellyplay.core.data.repository.SeriesDownloadPolicyStore
import com.raulshma.jellyplay.core.data.download.DownloadIntake.SeriesPolicyChoice
import com.raulshma.jellyplay.core.data.util.DownloadDelegate
import com.raulshma.jellyplay.core.data.util.DownloadResult
import com.raulshma.jellyplay.core.datastore.downloads.DownloadsStore
import com.raulshma.jellyplay.core.model.AutoDownloadMode
import com.raulshma.jellyplay.core.model.DownloadQuality
import com.raulshma.jellyplay.core.model.MediaDetail
import com.raulshma.jellyplay.core.model.MediaItem
import com.raulshma.jellyplay.core.model.MediaType
import com.raulshma.jellyplay.core.model.isMusicTrack
import com.raulshma.jellyplay.core.model.isVideoType
import com.raulshma.jellyplay.core.model.maxBitrate
import kotlinx.coroutines.flow.Flow

/**
 * The one JVM body of the [DownloadIntake] seam (V3 downloads conveyor) —
 * the I1 fold of the platform hand-twins. Before this, the Android
 * `DownloadIntakeImpl` and the desktop `DesktopDownloadIntake` restated
 * start/startSeries/startFromItem line-for-line, the ONLY delta being the
 * no-source error string (Android resolves `R.string.data_no_media_source_download`
 * via Context; desktop emits the base-locale literal — see its KDoc for the
 * accepted locale-delta rationale). Per the OfflineResync /
 * QuickDownloadActions / TrackDownloadStatusWindow fold precedent, the
 * shared body lives here in jvmShared beside the [DownloadDelegate] /
 * [DownloadRepository] machinery it drives, and both platform classes
 * shrink to constructors supplying [noSourceError] — their names, packages
 * and constructor signatures stay (Koin binds both: androidIntakeStorageModule
 * / desktopDownloadsSeamsModule), so this fold changes no public surface.
 */
open class DownloadIntakeBody(
    private val delegate: DownloadDelegate,
    private val downloadRepository: DownloadRepository,
    private val policyStore: SeriesDownloadPolicyStore,
    /** The detail-read family seam. */
    private val detailFeed: DetailFeed,
    private val downloadsStore: DownloadsStore,
    /** The playlist batch verb's core — the one path that writes a playlist's offline copy. */
    private val playlistDownloads: PlaylistDownloadCore,
    /** Resolved no-source error copy — the twins' single real platform delta. */
    private val noSourceError: () -> String,
) : DownloadIntake {

    override suspend fun start(
        detail: MediaDetail,
        maxBitrate: Int?,
        selectedSubtitleIndices: Set<Int>?,
    ): DownloadResult {
        // The per-item recipe (prepare + execute) lives in DownloadDelegate.startOne
        // so single-item intake and the series-batch loop share one code path.
        return delegate.startOne(detail, maxBitrate, selectedSubtitleIndices)
            ?: DownloadResult(
                downloadItem = null,
                error = noSourceError(),
            )
    }

    override suspend fun seriesPolicy(seriesId: String): AutoDownloadMode? =
        policyStore.seriesPolicy(seriesId)

    override suspend fun startSeries(
        seriesId: String,
        episodeIds: Map<String, List<String>>?,
        policyChoice: SeriesPolicyChoice,
    ): Result<List<String>> {
        // The policy row is written before the batch: a failed series lookup
        // must not swallow the user's policy choice (the downloads they
        // picked may already exist — the policy is about future episodes).
        when (policyChoice) {
            is SeriesPolicyChoice.Set -> policyStore.setSeriesPolicy(seriesId, policyChoice.mode)
            // ADR-0015: the sheet's "Default" ARMS the series as
            // follow-global (the row survives watched-deletion hygiene and
            // keeps the series in the check's universe at zero rows); only
            // the Downloads screen's un-arm action writes the disarm verb
            // (a null row).
            SeriesPolicyChoice.Inherit -> policyStore.setSeriesPolicy(seriesId, AutoDownloadMode.FOLLOW_GLOBAL)
            SeriesPolicyChoice.LeaveUnchanged -> Unit
        }
        return downloadRepository.downloadSeries(seriesId, episodeIds)
    }

    override suspend fun startPlaylist(
        playlistId: String,
        entryItemIds: Set<String>?,
        quality: DownloadQuality?,
        saveOnly: Boolean,
    ): Result<PlaylistDownloadResult> =
        playlistDownloads.startPlaylist(playlistId, entryItemIds, quality, saveOnly)

    override fun estimatePlaylist(items: List<MediaItem>): Flow<PlaylistItemFootprint> =
        playlistDownloads.estimate(items)

    override suspend fun startFromItem(item: MediaItem): DownloadRequestResult {
        val inline = item.mediaType.isVideoType || item.mediaType.isMusicTrack
        if (!inline) {
            return when (item.mediaType) {
                MediaType.SERIES -> DownloadRequestResult.SeriesSelectionRequired(item.id)
                else -> DownloadRequestResult.NeedsDetailScreen(item.id)
            }
        }
        val detail = detailFeed.getMediaDetail(item.id, force = false)
            .getOrElse { return DownloadRequestResult.Failed(it.message) }
        val result = start(detail, downloadsStore.downloads.value.downloadQuality.maxBitrate)
        return if (result.error == null) {
            DownloadRequestResult.Started
        } else {
            DownloadRequestResult.Failed(result.error)
        }
    }
}

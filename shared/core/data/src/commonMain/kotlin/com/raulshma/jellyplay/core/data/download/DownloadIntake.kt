package com.raulshma.jellyplay.core.data.download

import com.raulshma.jellyplay.core.data.util.DownloadResult
import com.raulshma.jellyplay.core.model.AutoDownloadMode
import com.raulshma.jellyplay.core.model.DownloadQuality
import com.raulshma.jellyplay.core.model.MediaDetail
import com.raulshma.jellyplay.core.model.MediaItem
import com.raulshma.jellyplay.core.model.MediaType
import kotlinx.coroutines.flow.Flow

/**
 * The series download sheet's (AutoDownloadMode?, confirmed) pair folded
 * into the intake's [DownloadIntake.SeriesPolicyChoice]: `null` is an
 * explicit Default (an ADR-0015 follow-global arm — NOT a disarm), a mode is
 * a Set. A [AutoDownloadMode.FOLLOW_GLOBAL] read (the stored implicit arm)
 * must map back to the sheet's Default chip the same way a `null` read
 * does — treat it as `null` here.
 */
fun AutoDownloadMode?.toSeriesPolicyChoice(): DownloadIntake.SeriesPolicyChoice =
    this?.takeIf { it != AutoDownloadMode.FOLLOW_GLOBAL }
        ?.let { DownloadIntake.SeriesPolicyChoice.Set(it) }
        ?: DownloadIntake.SeriesPolicyChoice.Inherit

/**
 * Feature-facing intake seam for offline downloads.
 *
 * Every caller that wants to start a download — a single movie/episode/audio
 * item from a detail screen, a track row's id-only flip, an album batch, a
 * whole series from the download sheet, or the periodic auto-download
 * worker — goes through this interface. It routes single-item downloads through [DownloadDelegate]-style
 * artifact bundling (local poster/backdrop, trickplay, external subtitles,
 * intro/outro segments, rich offline metadata) so no call site can
 * re-implement the recipe and silently drop one of the artifacts. Series
 * batches delegate to [DownloadRepository.downloadSeries], which performs the
 * same bundle per episode; playlist batches ([startPlaylist]) ride the same
 * fan-out and add the playlist's own offline copy.
 *
 * The low-level [DownloadRepository] API (startDownload, enqueueDownload,
 * saveOfflineMediaItem, downloadOfflineImage, ...) stays available for
 * lifecycle actions (pause/resume/cancel/delete) and status queries, but is
 * no longer the intake entry point for feature modules.
 *
 * **Depth**: the implementation absorbs the single-vs-batch-vs-browse routing
 * decision so callers don't branch on it. The bundle policy itself lives one
 * layer down in the download delegate.
 *
 * promotion from jvmShared: the interface's surface is core:model +
 * DownloadResult only, so it crosses verbatim (its implementors stay
 * platform-bound — AndroidCoreDataKoinModule's DownloadIntakeImpl /
 * desktopDataModule's DesktopDownloadIntake).
 */
interface DownloadIntake {

    /**
     * Starts a download for a single item. Builds a download request from
     * [detail], starts the transfer, enqueues the background job, and
     * bundles all offline artifacts (local images, trickplay, subtitles,
     * segments, offline metadata row).
     *
     * [maxBitrate] (bits per second) is applied to the stream URL so the
     * server transcodes to the user's chosen download quality; pass null for
     * original quality.
     *
     * [selectedSubtitleIndices] narrows the external subtitles bundled offline
     * to the given stream indices (by [com.raulshma.jellyplay.core.model.MediaStream.index]);
     * pass null to bundle every external/deliverable subtitle (the default).
     *
     * Returns a [DownloadResult] with either the started [DownloadItem] or
     * an error message. A null request (no media source / blank stream URL)
     * yields a result with a descriptive error rather than throwing.
     */
    suspend fun start(
        detail: MediaDetail,
        maxBitrate: Int? = null,
        selectedSubtitleIndices: Set<Int>? = null,
    ): DownloadResult

    /**
     * The sheet's per-series new-episode policy outcome (gh-181; ADR-0015).
     * A sealed type because "do nothing" and "explicitly reset to the global
     * default" are different user intents that `AutoDownloadMode?` cannot
     * spell.
     */
    sealed interface SeriesPolicyChoice {
        /** No policy intent — the caller (e.g. the auto-download check) never touches the stored row. */
        data object LeaveUnchanged : SeriesPolicyChoice

        /**
         * The user picked "Default": store the ADR-0015 follow-global ARM —
         * the series stays armed (in the check's universe, surviving
         * watched-deletion hygiene) with its effective mode resolved against
         * the global preference. This is deliberately NOT the disarm verb:
         * only the Downloads screen's un-arm action writes a null row.
         */
        data object Inherit : SeriesPolicyChoice

        /** The user picked a mode: store it as this series' override. */
        data class Set(val mode: AutoDownloadMode) : SeriesPolicyChoice
    }

    /**
     * The series' stored policy row for the download sheet's pre-load read,
     * so its chips open on the stored choice instead of always on Default.
     * A [AutoDownloadMode.FOLLOW_GLOBAL] return is the implicit arm
     * (ADR-0015) — the sheet must display it as the Default chip selected
     * ([toSeriesPolicyChoice] already folds it there); never render the
     * sentinel as its own chip or offer it in the picker.
     */
    suspend fun seriesPolicy(seriesId: String): AutoDownloadMode?

    /**
     * Starts a batch download for the given episodes of a series. If
     * [episodeIds] is null, every episode of every season of [seriesId] is
     * downloaded; otherwise only the listed episode ids per season id are.
     *
     * [policyChoice] persists the series' new-episode auto-download outcome
     * (gh-181) alongside the batch. The sheet always sends an explicit arm —
     * its chips pre-load the stored choice, so re-confirming re-stores the
     * same value harmlessly.
     *
     * Returns the list of started download ids (may be empty if nothing
     * matched), or a failure if the series lookup or per-episode start
     * failed irrecoverably.
     */
    suspend fun startSeries(
        seriesId: String,
        episodeIds: Map<String, List<String>>? = null,
        policyChoice: SeriesPolicyChoice = SeriesPolicyChoice.LeaveUnchanged,
    ): Result<List<String>>

    /**
     * Downloads a playlist for offline: the selected entries of every page
     * ([entryItemIds] = the sheet's checked distinct item ids; null = every
     * entry) at [quality] (null = the stored default) with all external
     * subtitles (episodes included, each arming its series), plus the
     * playlist's own offline copy — its shelf row and its saved entry list,
     * EVERY entry in order whatever was selected, so it opens offline as that
     * playlist. Entries already on the device are skipped; a failed or
     * cancelled earlier attempt restarts.
     *
     * Returns the outcome counts over the selected entries for the caller to
     * format ("Downloading N · M already downloaded · K unavailable"), or a
     * failure when the batch could not start (the playlist or its pages did
     * not fetch, or the storage policy refused) — in which case nothing was
     * written. The saved list is refreshed on every run, which is the only
     * way a server-side edit of the playlist reaches the device.
     */
    suspend fun startPlaylist(
        playlistId: String,
        entryItemIds: Set<String>? = null,
        quality: DownloadQuality? = null,
        saveOnly: Boolean = false,
    ): Result<PlaylistDownloadResult>

    /**
     * The playlist download sheet's byte estimate ([PlaylistItemFootprint]
     * per entry, emitted as each entry's detail resolves, 4-wide, through the
     * cached read the batch's own resolve takes). Advisory: an entry whose
     * detail does not resolve emits a null footprint. The sheet sums with
     * [playlistEstimateBytes]; cancelling the collection stops the fan-out.
     */
    fun estimatePlaylist(items: List<MediaItem>): Flow<PlaylistItemFootprint>

    /**
     * Starts a download straight from a browse [item] (card long-press), with
     * no detail screen in between. Single-stream types (movie, episode, music
     * track) resolve their detail via the detail-read family seam
     * ([com.raulshma.jellyplay.core.data.repository.DetailFeed])
     * and start immediately at the user's default download quality. Types that
     * need the detail screen's richer flows — series (season/episode selection
     * sheet), seasons, albums, artists — return a navigation outcome instead so
     * the host routes there; nothing is enqueued for them.
     */
    suspend fun startFromItem(item: MediaItem): DownloadRequestResult

    /**
     * Starts a download for a music track straight from its [itemId] alone —
     * the track-flip leg behind [TrackDownloadActions] (the audio player's
     * download CTA and the album screen's per-track/bulk starts). The item's
     * detail is resolved internally and started at the user's default
     * download quality — exactly the single-stream branch of [startFromItem]
     * (the interface's one resolve→start path, reused here via a
     * [DownloadRequestResult]; the item is synthesized as a music track
     * because that branch reads nothing but the id and the type).
     *
     * The coarse [TrackFlipResult] is deliberate: a track row has no error
     * surface, so an unresolvable detail or a start with no usable media
     * source SKIPS silently instead of reporting a failure.
     */
    suspend fun flipTrack(itemId: String): TrackFlipResult =
        when (startFromItem(MediaItem(id = itemId, name = itemId, mediaType = MediaType.AUDIO))) {
            is DownloadRequestResult.Started -> TrackFlipResult.Started
            else -> TrackFlipResult.Skipped
        }
}

/**
 * Outcome of [DownloadIntake.flipTrack] — the deliberately coarse track-flip
 * result. There is no failure variant: a track row has no error surface, so
 * everything that did not start folds into [TrackFlipResult.Skipped].
 */
sealed interface TrackFlipResult {
    /** The transfer was enqueued. */
    data object Started : TrackFlipResult

    /**
     * Nothing was enqueued — the detail did not resolve (fetch failure) or
     * the resolved detail had no startable media source. Silent by design.
     */
    data object Skipped : TrackFlipResult
}

/**
 * Outcome counts of [DownloadIntake.startPlaylist]. The caller owns the
 * wording, so the intake carries no copy; every entry of the playlist lands
 * in exactly one of the three.
 */
data class PlaylistDownloadResult(
    /** Entries whose transfer was queued — a fresh download, or a failed / cancelled one restarted. */
    val queued: Int,

    /** Entries already on the device; the writer's dedupe handed them back untouched. */
    val alreadyDownloaded: Int,

    /** Entries that could not be queued: their detail did not resolve, or nothing was startable. */
    val unavailable: Int,
)

/**
 * Outcome of [DownloadIntake.startFromItem] — either the transfer started or
 * the host must route somewhere / surface a failure.
 */
sealed interface DownloadRequestResult {
    /** The transfer (or whole-season batch) was enqueued. */
    data object Started : DownloadRequestResult

    /**
     * The item is a series: enqueueing needs the user's season/episode
     * selection. Hosts open the detail screen for [seriesId] with the series
     * download sheet pre-presented.
     */
    data class SeriesSelectionRequired(val seriesId: String) : DownloadRequestResult

    /**
     * The item's download flow lives on its detail screen (season, album,
     * artist, ...). Hosts open the detail screen for [itemId]; no sheet needs
     * pre-presenting.
     */
    data class NeedsDetailScreen(val itemId: String) : DownloadRequestResult

    /** Nothing was enqueued; [message] is a displayable error, when known. */
    data class Failed(val message: String?) : DownloadRequestResult
}

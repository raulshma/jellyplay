package com.raulshma.jellyplay.feature.details

import androidx.compose.runtime.Immutable
import com.raulshma.jellyplay.core.data.download.DownloadIntake
import com.raulshma.jellyplay.core.data.download.PlaylistItemFootprint
import com.raulshma.jellyplay.core.data.download.playlistEstimateBytes
import com.raulshma.jellyplay.core.data.error.UserErrorMessages
import com.raulshma.jellyplay.core.data.playback.AdaptiveBitrateManager
import com.raulshma.jellyplay.core.data.repository.DownloadProgress
import com.raulshma.jellyplay.core.data.repository.DownloadRepository
import com.raulshma.jellyplay.core.data.repository.OfflineDownloadWriter
import com.raulshma.jellyplay.core.data.repository.MediaDetailProvider
import com.raulshma.jellyplay.core.data.repository.SeriesDownloadPolicyStore
import com.raulshma.jellyplay.core.data.worker.AutoDownloadScheduler
import com.raulshma.jellyplay.core.datastore.downloads.DownloadsStore
import com.raulshma.jellyplay.core.model.AutoDownloadMode
import com.raulshma.jellyplay.core.model.DownloadFileInventory
import com.raulshma.jellyplay.core.model.DownloadItem
import com.raulshma.jellyplay.core.model.DownloadQuality
import com.raulshma.jellyplay.core.model.maxBitrate
import com.raulshma.jellyplay.core.model.MediaItem
import com.raulshma.jellyplay.core.model.MediaSource
import com.raulshma.jellyplay.core.model.MediaType
import com.raulshma.jellyplay.core.model.PlaylistEntry
import com.raulshma.jellyplay.core.model.seriesIdForDetail
import com.raulshma.jellyplay.core.ui.viewmodel.runBusyAction
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import com.raulshma.jellyplay.feature.details.generated.resources.Res
import com.raulshma.jellyplay.feature.details.generated.resources.detail_download_series_armed
import com.raulshma.jellyplay.feature.details.generated.resources.detail_error_arm_failed
import com.raulshma.jellyplay.feature.details.generated.resources.detail_error_details_not_loaded
import com.raulshma.jellyplay.feature.details.generated.resources.detail_error_download_failed
import com.raulshma.jellyplay.feature.details.generated.resources.detail_error_no_source
import com.raulshma.jellyplay.feature.details.generated.resources.detail_error_not_a_series
import com.raulshma.jellyplay.feature.details.generated.resources.detail_error_queue_failed

/**
 * Observable slice of the download-lifecycle concern owned by
 * [DownloadLifecycleActions]. Mirrors the fields the detail screen reads to
 * drive the download button spinner, the cellular-size confirmation dialog,
 * the series-download spinner, the download sheet's per-season cache, and the
 * download-details sheet's on-disk file inventory.
 */
@Immutable
internal data class DownloadLifecycleState(
    val isDownloading: Boolean = false,
    val cellularDownloadWarningMb: Int? = null,
    val isDownloadingSeries: Boolean = false,
    // True while the playlist batch verb is starting ([startPlaylistBatch]) — the
    // sheet's Confirm and the ⋮ entry read "Downloading…" under it.
    val isDownloadingPlaylist: Boolean = false,
    val downloadSheetEpisodes: Map<String, List<MediaItem>> = emptyMap(),
    val downloadSheetLoadingSeasons: Set<String> = emptySet(),
    val downloadedEpisodeIds: Set<String> = emptySet(),
    // Per-download picker (quality + external-subtitle selection). Folded into
    // [DownloadPickerState] so sheet visibility, quality, and subtitle selection
    // travel as one unit through the holder instead of three loose fields.
    val downloadPicker: DownloadPickerState = DownloadPickerState(),
    // The playlist download sheet (entry checklist + quality + lazy estimate).
    val playlistSheet: PlaylistDownloadSheetState = PlaylistDownloadSheetState(),
    // Download-details bottom sheet: on-disk file inventory (media + sidecars)
    // with live byte sizes. Null until the sheet is opened and the inventory
    // is loaded; empty once loaded if no files resolved on disk.
    val downloadFileInventory: DownloadFileInventory? = null,
    val isLoadingDownloadFiles: Boolean = false,
    // Live in-flight download fraction per EPISODE id (0..1) — the
    // seasons section's per-row determinate bar + percent chip. Re-keyed from
    // the repository's download-id-keyed [DownloadProgress] map via the
    // mediaItemId join; rows drop out on their own when a download leaves the
    // in-flight status window (completes/fails/cancelled), so the map is a
    // live global projection that needs no per-navigation reset.
    val episodeDownloadProgress: Map<String, Float> = emptyMap(),
)

/**
 * The playlist download sheet's state (ADR-0022's sibling: the sheet the
 * batch verb used to skip). The checklist reads as "selected unless
 * deselected" ([deselectedItemIds]): the detail screen sweeps the entry list
 * while the sheet may already be open, and an entry appended by a later page
 * joins the selection by default instead of needing a merge. Downloaded
 * entries are the sheet's locked rows and never count toward the batch.
 *
 * [footprints] is the lazy estimate's resolved tail — one
 * [PlaylistItemFootprint] per distinct entry on screen as its detail lands,
 * a page that lands after the open included; the byte total is a pure fold
 * over the queued entries' footprints ([playlistSheetEstimateBytes]), so a
 * checklist toggle re-estimates without another fetch. An entry with no
 * footprint yet is still resolving ([playlistSheetQueueResolved]).
 */
@Immutable
internal data class PlaylistDownloadSheetState(
    val visible: Boolean = false,
    val deselectedItemIds: Set<String> = emptySet(),
    /**
     * The batch's quality; seeded from the stored default, null never reaches
     * the sheet. A chip pick rides to the batch verb only — it does not move
     * the estimate, since a download is the original file at every quality.
     */
    val quality: DownloadQuality = DownloadQuality.ORIGINAL,
    val footprints: List<PlaylistItemFootprint> = emptyList(),
)

/**
 * The sheet's queue set over the swept [entries]: every distinct item id not
 * deselected and not already on the device ([downloadedIds]) — the batch's
 * `entryItemIds`. Pure so the seeding, the toggles and the confirm agree.
 */
internal fun playlistSheetQueueIds(
    entries: List<PlaylistEntry>,
    deselectedItemIds: Set<String>,
    downloadedIds: Set<String>,
): Set<String> = entries.asSequence()
    .map { it.item.id }
    .filter { it !in deselectedItemIds && it !in downloadedIds }
    .toSet()

/**
 * The selection the batch verb receives: the queue ([playlistSheetQueueIds])
 * — or, when the queue is empty only because EVERY entry is already on the
 * device, every distinct entry. Nothing downloads then, and the batch still
 * runs, because it writes the playlist's offline copy — the only way a
 * server-side edit of the playlist reaches the device. Empty when nothing is
 * selected.
 */
internal fun playlistSheetBatchIds(
    entries: List<PlaylistEntry>,
    deselectedItemIds: Set<String>,
    downloadedIds: Set<String>,
): Set<String> {
    val queue = playlistSheetQueueIds(entries, deselectedItemIds, downloadedIds)
    if (queue.isNotEmpty()) return queue
    val every = entries.asSequence().map { it.item.id }.toSet()
    return if (every.isNotEmpty() && downloadedIds.containsAll(every)) every else emptySet()
}

/**
 * Whether every queued entry's footprint has resolved. The sheet's Confirm
 * gate before the metered-network warning prices the queue: an unresolved
 * entry reads as no bytes ([playlistSheetEstimateBytes] skips it), so a
 * confirm taken while one is still resolving would price the queue short —
 * and skip the warning it owed. Pure so the sheet and the confirm agree.
 */
internal fun playlistSheetQueueResolved(sheet: PlaylistDownloadSheetState, queueIds: Set<String>): Boolean {
    val resolved = sheet.footprints.asSequence().map { it.itemId }.toSet()
    return queueIds.all { it in resolved }
}

/**
 * The sheet's byte estimate: [playlistEstimateBytes] over the QUEUED entries'
 * footprints only ([queueIds] from [playlistSheetQueueIds]) — the storage
 * line, its gate and the confirm's metered-network warning price what
 * Confirm will queue, never the whole list. An empty queue is 0, not
 * unknown: nothing will be written. Null only while no queued entry's
 * footprint knows a size. Pure so the three agree.
 */
internal fun playlistSheetEstimateBytes(
    sheet: PlaylistDownloadSheetState,
    queueIds: Set<String>,
): Long? {
    if (queueIds.isEmpty()) return 0L
    return playlistEstimateBytes(sheet.footprints.filter { it.itemId in queueIds })
}

private fun MediaType.isAudioDestination(): Boolean =
    this == MediaType.AUDIO || this == MediaType.MUSIC

private fun partitionQueuedDestinations(
    entries: List<PlaylistEntry>,
    queueIds: Set<String>,
): Pair<Set<String>, Set<String>> {
    if (queueIds.isEmpty()) return emptySet<String>() to emptySet()
    val audioIds = LinkedHashSet<String>()
    val videoIds = LinkedHashSet<String>()
    for (entry in entries) {
        val id = entry.item.id
        if (id !in queueIds) continue
        if (entry.item.mediaType.isAudioDestination()) audioIds += id else videoIds += id
    }
    return audioIds to videoIds
}

/**
 * Available free space on the destination volume(s) for [queueIds]: audio
 * entries route to the Music directory (which can fall back to another volume
 * when Music cannot be created on the selected one), while video/book entries
 * route to the Movies/default volume.
 */
internal fun playlistSheetAvailableStorageBytes(
    entries: List<PlaylistEntry>,
    queueIds: Set<String>,
    audioStorage: StorageVolumeReading,
    videoStorage: StorageVolumeReading,
): Long {
    val (audioIds, videoIds) = partitionQueuedDestinations(entries, queueIds)
    return when {
        audioIds.isNotEmpty() && videoIds.isEmpty() -> audioStorage.availableBytes
        audioIds.isEmpty() -> videoStorage.availableBytes
        else -> minOf(audioStorage.availableBytes, videoStorage.availableBytes)
    }
}

/**
 * Whether the queued entries fit on their actual destination volume(s).
 */
internal fun playlistSheetHasEnoughStorage(
    entries: List<PlaylistEntry>,
    sheet: PlaylistDownloadSheetState,
    queueIds: Set<String>,
    audioStorage: StorageVolumeReading,
    videoStorage: StorageVolumeReading,
): Boolean {
    val totalEstimate = playlistSheetEstimateBytes(sheet, queueIds) ?: return true
    val (audioIds, videoIds) = partitionQueuedDestinations(entries, queueIds)
    return when {
        audioIds.isNotEmpty() && videoIds.isEmpty() -> totalEstimate <= audioStorage.availableBytes
        audioIds.isEmpty() -> totalEstimate <= videoStorage.availableBytes
        audioStorage.volumeId == videoStorage.volumeId ->
            totalEstimate <= minOf(audioStorage.availableBytes, videoStorage.availableBytes)
        else -> {
            val audioBytes = playlistSheetEstimateBytes(sheet, audioIds) ?: 0L
            val videoBytes = playlistSheetEstimateBytes(sheet, videoIds) ?: 0L
            audioBytes <= audioStorage.availableBytes && videoBytes <= videoStorage.availableBytes
        }
    }
}

/**
 * The slim, low-frequency slice of [DownloadLifecycleState] the
 * ALWAYS-composed detail screen root collects — spinner booleans, picker,
 * downloaded-ids and the cellular warning. Deliberately excludes
 * [DownloadLifecycleState.episodeDownloadProgress] (the ~2 s transfer-tick
 * map) and the sheet-scoped caches: without this projection every tick's
 * `copy(...)` recomposed the ~1,300-line root scope and re-ran the ~60-field
 * `DetailContentState` construction. The per-tick map reaches the rows
 * through the narrow [EpisodeDownloadProgressProvider] scope instead; the
 * sheets collect the full [DownloadLifecycleActions.state] themselves while
 * open.
 */
@Immutable
internal data class DownloadRootState(
    val isDownloading: Boolean = false,
    val isDownloadingSeries: Boolean = false,
    val isDownloadingPlaylist: Boolean = false,
    val downloadedEpisodeIds: Set<String> = emptySet(),
    val downloadPicker: DownloadPickerState = DownloadPickerState(),
    val cellularDownloadWarningMb: Int? = null,
)

/**
 * Owns the download-lifecycle concern extracted from [DetailViewModel]:
 * single-item download (with the cellular size warning), series download,
 * the download sheet's per-season on-demand cache, and the download-details
 * sheet's file inventory.
 *
 * Plain class constructed by the VM via [Factory], mirroring the
 * [com.raulshma.jellyplay.core.data.seerr.SeerrRequestStateHolder] template:
 * takes [scope], owns its coroutines via [scope.launch], and publishes
 * [state]. Item context arrives through the [DetailSession] flow; one-shot
 * messages flow through the shared [messages] channel; localized strings
 * arrive via [strings]; per-season expansion rides the deep
 * [MediaDetailProvider] seam instead of a bare function pointer.
 */
internal class DownloadLifecycleActions(
    private val scope: CoroutineScope,
    private val session: StateFlow<DetailSession?>,
    private val messages: MutableSharedFlow<DetailMessage>,
    private val strings: DetailStrings,
    private val downloadIntake: DownloadIntake,
    private val downloadsStore: DownloadsStore,
    private val adaptiveBitrateManager: AdaptiveBitrateManager,
    private val downloadRepository: DownloadRepository,
    /** The artifact-write port (the download-details inventory read rides it). */
    private val downloadWriter: OfflineDownloadWriter,
    private val mediaDetailProvider: MediaDetailProvider,
    /**
     * The manual arm's write seam (gh-225 follow-up): the policy store's
     * insert-if-absent arm ([SeriesDownloadPolicyStore.armSeries]) behind the
     * sheet's arm-without-enqueueing action. The sheet's POLICY-CHIP flow
     * deliberately keeps riding [downloadIntake]'s [DownloadIntake.seriesPolicy]
     * + [startSeries] — this store is only the arm toggle's write, never a
     * second home for the chip path.
     */
    private val policyStore: SeriesDownloadPolicyStore,
    /**
     * The manual arm's schedule reconcile: the first arm row is itself a
     * keep-alive term (`hasSeriesPolicies`), so with the global mode off and
     * `autoArmFromArr` off the periodic pass that this arm exists for is NOT
     * scheduled until [AutoDownloadScheduler.sync] runs — the arm write pokes
     * it in the same launch.
     */
    private val autoDownloadScheduler: AutoDownloadScheduler,
) {
    /**
     * Hilt factory bundling this helper's exclusive collaborators so they
     * never appear in the [DetailViewModel] constructor. The VM supplies only
     * the screen-scoped inputs in [create].
     */
    class Factory constructor(
        private val downloadIntake: DownloadIntake,
        private val downloadsStore: DownloadsStore,
        private val adaptiveBitrateManager: AdaptiveBitrateManager,
        private val downloadRepository: DownloadRepository,
        private val downloadWriter: OfflineDownloadWriter,
        private val policyStore: SeriesDownloadPolicyStore,
        private val autoDownloadScheduler: AutoDownloadScheduler,
    ) {
        fun create(
            scope: CoroutineScope,
            session: StateFlow<DetailSession?>,
            messages: MutableSharedFlow<DetailMessage>,
            strings: DetailStrings,
            mediaDetailProvider: MediaDetailProvider,
        ): DownloadLifecycleActions = DownloadLifecycleActions(
            scope = scope,
            session = session,
            messages = messages,
            strings = strings,
            downloadIntake = downloadIntake,
            downloadsStore = downloadsStore,
            adaptiveBitrateManager = adaptiveBitrateManager,
            downloadRepository = downloadRepository,
            downloadWriter = downloadWriter,
            mediaDetailProvider = mediaDetailProvider,
            policyStore = policyStore,
            autoDownloadScheduler = autoDownloadScheduler,
        )
    }

    private val _state = MutableStateFlow(DownloadLifecycleState())
    val state: StateFlow<DownloadLifecycleState> = _state.asStateFlow()

    /**
     * The [DownloadRootState] projection, deduped so only an actual
     * root-field change reaches the screen root. Eagerly (not
     * WhileSubscribed): the mapping is five scalar fields per emission —
     * trivial next to a recomposition — and the always-live contract mirrors
     * [state]'s `asStateFlow`, so direct `.value` reads (tests) never see a
     * stale initial.
     */
    val rootState: StateFlow<DownloadRootState> = _state
        .map {
            DownloadRootState(
                isDownloading = it.isDownloading,
                isDownloadingSeries = it.isDownloadingSeries,
                isDownloadingPlaylist = it.isDownloadingPlaylist,
                downloadedEpisodeIds = it.downloadedEpisodeIds,
                downloadPicker = it.downloadPicker,
                cellularDownloadWarningMb = it.cellularDownloadWarningMb,
            )
        }
        .distinctUntilChanged()
        .stateIn(scope, SharingStarted.Eagerly, DownloadRootState())

    /**
     * Whether the session series currently carries a live arm row — the
     * download sheet's "Auto-download" row state ([SeriesArmActionRow]'s
     * `armed`). Reactive over the policy store's
     * [SeriesDownloadPolicyStore.observeArmedSeries], so the row flips the
     * moment the [armSeries] write lands — no manual refresh. A raw NEVER
     * tombstone reads NOT armed: the series is deliberately stopped, and the
     * row offers the arm action again (the sheet's Never chip below says the
     * same thing). Keys on the RAW row mode, never the resolved mode — a
     * FOLLOW_GLOBAL arm under a global NEVER is still armed. The guard
     * mirrors [armSeries]'s: only a series-scoped session (SERIES itself, or
     * a SEASON/EPISODE page resolving to its parent series) can be armed, so
     * a movie session reads false even with arm rows present.
     */
    val seriesArmed: StateFlow<Boolean> =
        combine(session, policyStore.observeArmedSeries()) { session, arms ->
            val seriesId = session?.detail?.item?.seriesIdForDetail
            seriesId != null &&
                arms.any { it.seriesId == seriesId && it.mode != AutoDownloadMode.NEVER }
        }.stateIn(scope, SharingStarted.WhileSubscribed(5_000), false)

    init {
        // Live in-flight download progress: one collector for the screen's
        // lifetime, re-keying the repository's download-id-keyed projection onto
        // episode ids so the seasons section renders bars without a per-row
        // subscription. The upstream map is structurally deduped by the
        // repository (Room re-emits per table write; equal maps collapse), and
        // rows self-remove when their status leaves the in-flight window, so
        // no navigation reset is needed below.
        scope.launch {
            downloadRepository.getActiveDownloadProgress().collect { progressById ->
                _state.update {
                    it.copy(episodeDownloadProgress = episodeDownloadProgress(progressById.values))
                }
            }
        }
    }

    /**
     * Opens the pre-download picker, seeding the pending quality from the user's
     * stored preference and resetting the subtitle selection to "all" so a prior
     * session's pick never leaks into a new one.
     */
    fun openDownloadPicker() {
        val prefs = downloadsStore.downloads.value
        _state.update {
            it.copy(
                downloadPicker = DownloadPickerState(
                    visible = true,
                    quality = prefs.downloadQuality,
                ),
            )
        }
    }

    fun dismissDownloadPicker() {
        _state.update { it.copy(downloadPicker = it.downloadPicker.copy(visible = false)) }
    }

    fun setPendingQuality(quality: DownloadQuality) {
        _state.update { it.copy(downloadPicker = it.downloadPicker.copy(quality = quality)) }
    }

    /**
     * Replaces the external-subtitle selection for the next download. The picker
     * UI hands the toggled [SubtitleSelection] here; [SubtitleSelection.All]
     * bundles every deliverable subtitle, [SubtitleSelection.Subset] an explicit
     * set (possibly empty — a valid "no subtitles" choice).
     */
    fun setPendingSubtitleSelection(selection: SubtitleSelection) {
        _state.update { it.copy(downloadPicker = it.downloadPicker.copy(subtitleSelection = selection)) }
    }

    // Per-season on-demand cache for the download sheet (the sheet fetches
    // seasons lazily, independent of the main display). These are internal
    // caches, not observable state — they are projected into
    // [DownloadLifecycleState.downloadSheetEpisodes] /
    // [DownloadLifecycleState.downloadSheetLoadingSeasons].
    private val downloadSheetEpisodesMap = mutableMapOf<String, List<MediaItem>>()
    private var downloadSheetFetchedSeasonIds: Set<String> = emptySet()

    fun startDownload() {
        val detail = session.value?.detail ?: run {
            scope.launch { messages.tryEmit(DetailMessage.Text(strings.get(Res.string.detail_error_details_not_loaded))) }
            return
        }
        val source = detail.mediaSources.firstOrNull() ?: run {
            scope.launch { messages.tryEmit(DetailMessage.Text(strings.get(Res.string.detail_error_no_source))) }
            return
        }

        // The picker (if open) has handed off to the download; close it so the
        // cellular-warning dialog / spinner can take over. The pending quality
        // + subtitle selection persist in state so [performDownload] and a
        // follow-up [confirmCellularDownload] resolve identically.
        _state.update { it.copy(downloadPicker = it.downloadPicker.copy(visible = false)) }

        // Cellular download size warning: when on a metered network and the
        // user has configured a warning threshold (MB), surface a
        // confirmation dialog instead of silently consuming data.
        val prefs = downloadsStore.downloads.value
        val thresholdMb = prefs.cellularDownloadSizeWarningMb
        if (thresholdMb > 0 && !adaptiveBitrateManager.isUnmeteredConnection()) {
            val sizeBytes = source.size ?: 0L
            val sizeMb = (sizeBytes / (1024L * 1024L)).toInt()
            if (sizeMb >= thresholdMb) {
                _state.update { it.copy(cellularDownloadWarningMb = sizeMb) }
                return
            }
        }

        performDownload(detail.item, source)
    }

    /**
     * Called from the UI after the user explicitly confirms a cellular
     * download that exceeded the cellular warning threshold. Clears the
     * warning state and proceeds with the download — the playlist batch a
     * sheet confirm parked here, or the single item's.
     */
    fun confirmCellularDownload() {
        val detail = session.value?.detail ?: return
        _state.update { it.copy(cellularDownloadWarningMb = null) }
        val batch = pendingPlaylistBatch
        pendingPlaylistBatch = null
        if (batch != null) {
            startPlaylistBatch(batch.entryItemIds, batch.quality, batch.saveOnly)
            return
        }
        val source = detail.mediaSources.firstOrNull() ?: return
        performDownload(detail.item, source)
    }

    fun dismissCellularDownloadWarning() {
        pendingPlaylistBatch = null
        _state.update { it.copy(cellularDownloadWarningMb = null) }
    }

    private fun performDownload(
        item: MediaItem,
        source: MediaSource,
    ) {
        val detail = session.value?.detail ?: return
        scope.launch {
            _state.update { it.copy(isDownloading = true) }
            try {
                // Apply the pending download quality (seeded from the user's
                // preference when the picker opens) when building the stream URL
                // so the server transcodes to the requested ceiling, and narrow
                // the bundled subtitles to the picker's selection
                // (SubtitleSelection.All = every deliverable subtitle). The intake
                // seam owns the full bundle (local images, trickplay, subtitles,
                // segments, offline metadata row).
                val picker = _state.value.downloadPicker
                val maxBitrate = qualityToMaxBitrate(picker.quality)
                val result = downloadIntake.start(detail, maxBitrate, picker.subtitleSelection.toIndexSet())
                if (result.downloadItem == null) {
                    val message = result.error
                        ?: strings.get(Res.string.detail_error_download_failed)
                    messages.tryEmit(DetailMessage.Text(message))
                } else {
                    messages.tryEmit(DetailMessage.DownloadStarted())
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                messages.tryEmit(
                    DetailMessage.Text(UserErrorMessages.resolve(e, strings.get(Res.string.detail_error_download_failed))),
                )
            }
            _state.update { it.copy(isDownloading = false) }
        }
    }

    fun downloadSeries(
        episodeIds: Map<String, List<String>>? = null,
        policyChoice: DownloadIntake.SeriesPolicyChoice = DownloadIntake.SeriesPolicyChoice.LeaveUnchanged,
    ) {
        val detail = session.value?.detail ?: run {
            scope.launch { messages.tryEmit(DetailMessage.SeriesDownload(queuedCount = 0, error = strings.get(Res.string.detail_error_details_not_loaded))) }
            return
        }
        val item = detail.item
        // Series-scoped resolution (SERIES itself, or a SEASON/EPISODE page's
        // parent series): the sheet opened from a season page queues against
        // the parent series id, never the season's own id.
        val seriesId = item.seriesIdForDetail
        if (seriesId == null) {
            scope.launch { messages.tryEmit(DetailMessage.SeriesDownload(queuedCount = 0, error = strings.get(Res.string.detail_error_not_a_series))) }
            return
        }

        scope.launch {
            runBusyAction(
                start = { _state.update { it.copy(isDownloadingSeries = true) } },
                action = { downloadIntake.startSeries(seriesId, episodeIds, policyChoice) },
                onSuccess = { downloadIds ->
                    messages.tryEmit(DetailMessage.SeriesDownload(queuedCount = downloadIds.size, error = null))
                },
                onFailure = { error ->
                    messages.tryEmit(
                        DetailMessage.SeriesDownload(
                            queuedCount = 0,
                            error = UserErrorMessages.resolve(error, strings.get(Res.string.detail_error_queue_failed)),
                        ),
                    )
                },
                settle = { _state.update { it.copy(isDownloadingSeries = false) } },
            )
        }
    }

    // The playlist sheet's lazy estimate collector — the parent of every
    // resolve the open sheet starts; cancelled on dismiss, navigation reset
    // and re-open (a fresh open re-resolves; the detail reads it repeats are
    // cache hits).
    private var playlistEstimateJob: Job? = null

    // A sheet confirm parked behind the cellular warning dialog; consumed by
    // confirmCellularDownload, dropped by dismiss.
    private var pendingPlaylistBatch: PendingPlaylistBatch? = null

    private data class PendingPlaylistBatch(
        val entryItemIds: Set<String>,
        val quality: DownloadQuality,
        val saveOnly: Boolean = false,
    )

    /**
     * Opens the playlist download sheet over the swept [entries]: every entry
     * selected by default, the quality seeded from the stored default, and
     * the lazy estimate started — [DownloadIntake.estimatePlaylist] resolves each
     * distinct entry's detail (4-wide, through the cached read the batch's own
     * resolve takes) and lands one footprint in state as it does.
     *
     * [liveEntries] is the same list as it keeps landing while the sheet is
     * open (the sweep may still be reading pages). A later page joins the
     * checklist selected, so its entries are estimated like the rest.
     */
    fun openPlaylistDownloadSheet(
        entries: List<PlaylistEntry>,
        liveEntries: Flow<List<PlaylistEntry>> = emptyFlow(),
    ) {
        val detail = session.value?.detail ?: return
        if (detail.item.mediaType != MediaType.PLAYLIST || entries.isEmpty()) return
        playlistEstimateJob?.cancel()
        val prefs = downloadsStore.downloads.value
        _state.update {
            it.copy(
                playlistSheet = PlaylistDownloadSheetState(
                    visible = true,
                    quality = prefs.downloadQuality,
                ),
            )
        }
        playlistEstimateJob = scope.launch {
            // What this open has asked about, so a list re-delivered with rows
            // already on screen resolves nothing twice.
            var requested = emptySet<String>()
            (merge(flowOf(entries), liveEntries)).collect { list ->
                val fresh = list.asSequence().map { it.item }.distinctBy { it.id }.filter { it.id !in requested }.toList()
                requested = requested + fresh.map { it.id }
                if (fresh.isEmpty()) return@collect
                launch {
                    downloadIntake.estimatePlaylist(fresh).collect { footprint ->
                        _state.update { state ->
                            state.copy(playlistSheet = state.playlistSheet.copy(footprints = state.playlistSheet.footprints + footprint))
                        }
                    }
                }
            }
        }
    }

    fun dismissPlaylistDownloadSheet() {
        playlistEstimateJob?.cancel()
        _state.update { it.copy(playlistSheet = PlaylistDownloadSheetState()) }
    }

    /** Toggles one entry in or out of the sheet's selection (downloaded rows are the sheet's locked rows and never toggle). */
    fun togglePlaylistEntry(itemId: String) {
        _state.update { state ->
            val sheet = state.playlistSheet
            state.copy(
                playlistSheet = sheet.copy(
                    deselectedItemIds = if (itemId in sheet.deselectedItemIds) {
                        sheet.deselectedItemIds - itemId
                    } else {
                        sheet.deselectedItemIds + itemId
                    },
                ),
            )
        }
    }

    /** "Select all": every entry joins the batch (the locked downloaded rows still never queue). */
    fun selectAllPlaylistEntries() {
        _state.update { it.copy(playlistSheet = it.playlistSheet.copy(deselectedItemIds = emptySet())) }
    }

    /** "Deselect all": every entry on screen leaves the batch. */
    fun deselectAllPlaylistEntries(entries: List<PlaylistEntry>) {
        _state.update {
            it.copy(playlistSheet = it.playlistSheet.copy(deselectedItemIds = entries.map { e -> e.item.id }.toSet()))
        }
    }

    /** The sheet's quality chip pick: the batch's quality. The estimate does not move — a download is the original file at every quality. */
    fun setPlaylistSheetQuality(quality: DownloadQuality) {
        _state.update { it.copy(playlistSheet = it.playlistSheet.copy(quality = quality)) }
    }

    /**
     * The sheet's Confirm: the batch's selection over [entries]
     * ([playlistSheetBatchIds] — the queue, or every entry when all of them
     * are already on the device), gated by the cellular warning when the
     * metered-network threshold is set and the estimate for the QUEUED entries
     * reaches it (the single-item path's rule, applied to the batch); the
     * dialog's confirm resumes through [confirmCellularDownload]. Nothing
     * selected, or a queued entry still resolving, is a no-op — the sheet's
     * Confirm is off in both, and an unresolved entry would price the warning
     * short.
     */
    fun confirmPlaylistDownload(entries: List<PlaylistEntry>, downloadedIds: Set<String>) {
        val detail = session.value?.detail ?: return
        if (detail.item.mediaType != MediaType.PLAYLIST) return
        val sheet = _state.value.playlistSheet
        val batchIds = playlistSheetBatchIds(entries, sheet.deselectedItemIds, downloadedIds)
        val queueIds = playlistSheetQueueIds(entries, sheet.deselectedItemIds, downloadedIds)
        if (batchIds.isEmpty() || !playlistSheetQueueResolved(sheet, queueIds)) return
        val savesOnly = queueIds.isEmpty()
        val prefs = downloadsStore.downloads.value
        val thresholdMb = prefs.cellularDownloadSizeWarningMb
        if (!savesOnly && thresholdMb > 0 && !adaptiveBitrateManager.isUnmeteredConnection()) {
            val estimateBytes = playlistSheetEstimateBytes(sheet, queueIds) ?: 0L
            val estimateMb = (estimateBytes / (1024L * 1024L)).toInt()
            if (estimateMb >= thresholdMb) {
                pendingPlaylistBatch = PendingPlaylistBatch(batchIds, sheet.quality, saveOnly = false)
                _state.update { it.copy(cellularDownloadWarningMb = estimateMb) }
                return
            }
        }
        startPlaylistBatch(batchIds, sheet.quality, saveOnly = savesOnly)
    }

    /**
     * The playlist batch verb ([DownloadIntake.startPlaylist]) behind the
     * sheet's Confirm: the selected entries at the picked quality, behind ONE
     * storage-policy check — the batch core owns admission. The result's three
     * counts travel on [DetailMessage.PlaylistDownload] for the screen to
     * format; a batch that cannot start reports its error there with nothing
     * written.
     */
    internal fun startPlaylistBatch(
        entryItemIds: Set<String>,
        quality: DownloadQuality,
        saveOnly: Boolean = false,
    ) {
        val detail = session.value?.detail ?: run {
            scope.launch {
                messages.tryEmit(
                    DetailMessage.PlaylistDownload(
                        queuedCount = 0,
                        alreadyDownloaded = 0,
                        unavailable = 0,
                        error = strings.get(Res.string.detail_error_details_not_loaded),
                    ),
                )
            }
            return
        }
        val item = detail.item
        if (item.mediaType != MediaType.PLAYLIST) return

        dismissPlaylistDownloadSheet()
        scope.launch {
            runBusyAction(
                start = { _state.update { it.copy(isDownloadingPlaylist = true) } },
                action = { downloadIntake.startPlaylist(item.id, entryItemIds, quality, saveOnly = saveOnly) },
                onSuccess = { result ->
                    messages.tryEmit(
                        DetailMessage.PlaylistDownload(
                            queuedCount = result.queued,
                            alreadyDownloaded = result.alreadyDownloaded,
                            unavailable = result.unavailable,
                            error = null,
                        ),
                    )
                },
                onFailure = { error ->
                    messages.tryEmit(
                        DetailMessage.PlaylistDownload(
                            queuedCount = 0,
                            alreadyDownloaded = 0,
                            unavailable = 0,
                            error = UserErrorMessages.resolve(error, strings.get(Res.string.detail_error_download_failed)),
                        ),
                    )
                },
                settle = { _state.update { it.copy(isDownloadingPlaylist = false) } },
            )
        }
    }

    /**
     * The series download sheet's "Auto-download" arm action (gh-225
     * follow-up): arms the session series WITHOUT enqueueing anything — the
     * policy store's [SeriesDownloadPolicyStore.manualArmSeries] with the
     * detail screen's series name (the armed list's display cache). An
     * absent row gets the insert-if-absent follow-global arm; a raw NEVER
     * tombstone flips back to the arm (the sheet doubles as a re-arm entry
     * for a stopped series); an explicit INSTANT/ASK override is never
     * demoted. The sheet's policy-chip flow ([downloadSeries] with the
     * confirmed [DownloadIntake.SeriesPolicyChoice]) is untouched — this
     * action never sends a policy choice with a batch.
     *
     * [onArmed] runs in the same launch once the write has landed — the
     * sheet host re-seeds its policy chips from the stored row so a
     * confirm-after-arm rides the refreshed selection (a tombstone the arm
     * just flipped must not confirm its dead NEVER). Default no-op keeps
     * non-sheet callers unchanged.
     */
    fun armSeries(onArmed: suspend () -> Unit = {}) {
        val detail = session.value?.detail ?: run {
            scope.launch { messages.tryEmit(DetailMessage.Text(strings.get(Res.string.detail_error_details_not_loaded))) }
            return
        }
        val item = detail.item
        val seriesId = item.seriesIdForDetail
        if (seriesId == null) {
            scope.launch { messages.tryEmit(DetailMessage.Text(strings.get(Res.string.detail_error_not_a_series))) }
            return
        }
        scope.launch {
            try {
                // The armed list's display name is the SERIES name — on a
                // season page item.name is the season's own label.
                policyStore.manualArmSeries(seriesId, item.seriesName ?: item.name)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // The arm write failed — report it the way the queue path
                // reports its failures and stop before onArmed(): the sheet
                // host must not re-seed its policy chips from a write that
                // never landed.
                messages.tryEmit(
                    DetailMessage.Text(
                        UserErrorMessages.resolve(e, strings.get(Res.string.detail_error_arm_failed)),
                    ),
                )
                return@launch
            }
            // The FIRST arm row is a keep-alive term on its own: with the
            // global mode off and autoArmFromArr off, the periodic pass this
            // arm exists for is unscheduled until this reconcile runs.
            // Guarded separately from the write: a reconcile failure must not
            // eat onArmed() or the armed confirmation — the arm has landed.
            try {
                autoDownloadScheduler.sync()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // The pass may stay unscheduled until the next sync poke; the
                // arm itself is safe and must still be reported.
            }
            onArmed()
            messages.tryEmit(DetailMessage.Text(strings.get(Res.string.detail_download_series_armed)))
        }
    }

    /**
     * The session series' stored policy override (null = Default) — the
     * download sheet's pre-load read so its chips open on the stored choice.
     * A FOLLOW_GLOBAL row (the ADR-0015 implicit arm) DISPLAYS as Default —
     * the sentinel is never a chip
     * ([com.raulshma.jellyplay.core.data.download.toSeriesPolicyChoice] folds
     * it back to
     * Inherit on confirm).
     */
    suspend fun seriesPolicy(): AutoDownloadMode? {
        val seriesId = session.value?.seriesId ?: return null
        return downloadIntake.seriesPolicy(seriesId)
            ?.takeIf { it != AutoDownloadMode.FOLLOW_GLOBAL }
    }

    fun prepareDownloadSheetEpisodes() {
        val seriesId = session.value?.seriesId ?: return
        val itemId = session.value?.itemId ?: return
        val seasons = session.value?.seasons ?: emptyList()
        if (seasons.isEmpty()) return
        val seasonIds = seasons.map { it.id }.toSet()

        downloadSheetEpisodesMap.clear()
        downloadSheetFetchedSeasonIds = emptySet()
        _state.update { it.copy(downloadSheetLoadingSeasons = seasonIds) }

        scope.launch {
            // MediaDetailProvider.expandSeason is idempotent (returns the
            // cached episodes without re-emitting when the season is already
            // present + fetched) and only fetches seasons not yet in the
            // snapshot (e.g. the mismatched-season-key edge).
            if (session.value?.seriesId != seriesId) return@launch
            seasons.forEach { season ->
                downloadSheetEpisodesMap[season.id] = mediaDetailProvider.expandSeason(itemId, season.id)
            }
            if (session.value?.seriesId != seriesId) return@launch

            downloadSheetFetchedSeasonIds = seasonIds
            _state.update {
                it.copy(
                    downloadSheetEpisodes = downloadSheetEpisodesMap.toMap(),
                    downloadSheetLoadingSeasons = emptySet(),
                )
            }
        }
    }

    fun loadDownloadSheetEpisodes(seasonId: String) {
        if (seasonId in downloadSheetFetchedSeasonIds) return
        val itemId = session.value?.itemId ?: return
        _state.update { it.copy(downloadSheetLoadingSeasons = it.downloadSheetLoadingSeasons + seasonId) }
        scope.launch {
            // expandSeason serves from the cached snapshot when present, else
            // fetches the one season and merges it in. Avoids a duplicate
            // round-trip and a second in-memory copy.
            val episodes = mediaDetailProvider.expandSeason(itemId, seasonId)
            downloadSheetEpisodesMap[seasonId] = episodes
            _state.update { it.copy(downloadSheetEpisodes = downloadSheetEpisodesMap.toMap()) }
            downloadSheetFetchedSeasonIds = downloadSheetFetchedSeasonIds + seasonId
            _state.update { it.copy(downloadSheetLoadingSeasons = it.downloadSheetLoadingSeasons - seasonId) }
        }
    }

    fun loadDownloadedEpisodeIds() {
        val seriesId = session.value?.seriesId ?: return
        scope.launch {
            val ids = downloadRepository.episodeIdsForSeries(seriesId)
            _state.update { it.copy(downloadedEpisodeIds = ids) }
        }
    }

    fun resetDownloadSheetState() {
        downloadSheetEpisodesMap.clear()
        downloadSheetFetchedSeasonIds = emptySet()
        _state.update {
            it.copy(
                downloadSheetEpisodes = emptyMap(),
                downloadSheetLoadingSeasons = emptySet(),
                downloadedEpisodeIds = emptySet(),
            )
        }
    }

    /**
     * Loads the on-disk file inventory (media + sidecar artifacts) for the
     * download-details sheet. Runs only when the sheet opens — sidecar sizes
     * aren't persisted, so this is the one place the filesystem walk executes.
     * Resolves the item id from the current session (detail snapshot first,
     * bare item id fallback so a not-yet-snapshotted download still
     * inventories).
     */
    fun loadDownloadFileInventory() {
        val itemId = session.value?.detail?.item?.id ?: session.value?.itemId ?: return
        _state.update { it.copy(isLoadingDownloadFiles = true) }
        scope.launch {
            val inventory = downloadWriter.getDownloadFileInventory(itemId)
            _state.update {
                it.copy(downloadFileInventory = inventory, isLoadingDownloadFiles = false)
            }
        }
    }

    /** Clears the loaded inventory so the next sheet open re-reads fresh sizes. */
    fun clearDownloadFileInventory() {
        _state.update {
            it.copy(downloadFileInventory = null, isLoadingDownloadFiles = false)
        }
    }

    /** Reactive download row for the current item (drives the download-info card). */
    fun downloadFlow(itemId: String): Flow<DownloadItem?> =
        downloadRepository.getDownloadByMediaItemIdFlow(itemId)

    /** Clears isDownloading/isDownloadingSeries + the sheet caches. Called by the
     *  VM on screen-entry reset (loadItemInternal). */
    fun resetForNavigation() {
        downloadSheetEpisodesMap.clear()
        downloadSheetFetchedSeasonIds = emptySet()
        playlistEstimateJob?.cancel()
        pendingPlaylistBatch = null
        _state.update {
            it.copy(
                isDownloading = false,
                isDownloadingSeries = false,
                isDownloadingPlaylist = false,
                cellularDownloadWarningMb = null,
                downloadPicker = DownloadPickerState(),
                playlistSheet = PlaylistDownloadSheetState(),
                downloadSheetEpisodes = emptyMap(),
                downloadSheetLoadingSeasons = emptySet(),
                downloadedEpisodeIds = emptySet(),
                downloadFileInventory = null,
                isLoadingDownloadFiles = false,
            )
        }
    }

    private fun qualityToMaxBitrate(quality: DownloadQuality): Int? = quality.maxBitrate
}

/**
 * Re-keys the repository's download-id-keyed live [DownloadProgress] rows onto
 * episode (item) ids as 0..1 fractions — the [DownloadLifecycleState.episodeDownloadProgress]
 * shape the seasons section's rows render. Rows without an item join or
 * with an unknown total size (a PENDING row before its size probe — the same
 * `totalSizeBytes > 0` guard the ⋮ menu's percent label applies) drop out;
 * two in-flight rows for one item resolve to their latest fraction (last wins).
 * Pure so the in-flight/absent/unknown-total merge has a direct test surface.
 */
internal fun episodeDownloadProgress(
    progress: Collection<DownloadProgress>,
): Map<String, Float> = buildMap {
    for (row in progress) {
        val itemId = row.mediaItemId?.takeIf(String::isNotEmpty) ?: continue
        val fraction = row.progressFraction ?: continue
        put(itemId, fraction)
    }
}

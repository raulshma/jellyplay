package com.raulshma.jellyplay.feature.music.albumdetail

import com.raulshma.jellyplay.core.data.cast.projected
import com.raulshma.jellyplay.core.data.download.DownloadIntake
import com.raulshma.jellyplay.core.data.download.TrackDownloadActions
import com.raulshma.jellyplay.core.data.download.TrackDownloadStatusWindow
import com.raulshma.jellyplay.core.data.playback.InstantMixState
import com.raulshma.jellyplay.core.data.playback.toInstantMixOutcome
import com.raulshma.jellyplay.core.data.repository.DetailFeed
import com.raulshma.jellyplay.core.data.repository.UserDataChanges
import com.raulshma.jellyplay.core.data.repository.MusicCatalogue
import com.raulshma.jellyplay.core.data.util.ArtworkUrls
import com.raulshma.jellyplay.core.data.util.ImageUrlProvider
import com.raulshma.jellyplay.core.model.DownloadItem
import com.raulshma.jellyplay.core.model.DownloadStatus
import com.raulshma.jellyplay.core.model.MediaDetail
import com.raulshma.jellyplay.core.model.MediaItem
import com.raulshma.jellyplay.core.ui.viewmodel.DeferredUserDataRefresher
import com.raulshma.jellyplay.core.ui.viewmodel.JellyPlayViewModel
import com.raulshma.jellyplay.feature.music.MixErrorMessage
import com.raulshma.jellyplay.feature.music.MusicDetailHost
import com.raulshma.jellyplay.feature.music.MusicQueuePlayer
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/** The album screen's all-or-nothing content aggregate (the detail+tracks pair). */
private data class AlbumContent(
    val detail: MediaDetail,
    val tracks: List<MediaItem>,
)

class AlbumDetailViewModel(
    /** The album's detail read (the detail-read family seam). */
    private val detailFeed: DetailFeed,
    /** The server user-data change feed (the deferred reload arming). */
    private val userDataChanges: UserDataChanges,
    /**
     * The album's track list read — the repository's narrow music family
     * seam (the getAlbumTracks force lever included).
     */
    private val musicCatalogue: MusicCatalogue,
    private val imageUrlProvider: ImageUrlProvider,
    /** The item-based artwork accessor set the album hero + track rows render through. */
    val artworkUrls: ArtworkUrls,
    private val audioQueueFacade: MusicQueuePlayer,
    private val downloads: TrackDownloadStatusWindow,
    private val downloadIntake: DownloadIntake,
) : JellyPlayViewModel() {

    /**
     * The shared album/artist detail chassis (see [MusicDetailHost]):
     * user-data changes while another screen is up only mark the track list
     * stale; the single silent forced reload fires when the album screen is
     * next entered (see [DeferredUserDataRefresher]) — never mid-scroll.
     * This host supplies only the album divergences: the detail+tracks
     * fetch, its load-error label, and the instant-mix fallback (the loaded
     * detail item's name, resolved from the host's current content at
     * mix-start time).
     */
    private val host = MusicDetailHost(
        scope = scope,
        userDataChanges = userDataChanges.userDataChanges,
        fetch = ::fetchAlbumData,
        loadErrorLabel = "Failed to load album",
        startMix = { seedItemId, fallbackName ->
            audioQueueFacade.startInstantMix(seedItemId, albumFallback = fallbackName).toInstantMixOutcome()
        },
        mixFallbackName = { content -> content?.detail?.item?.name },
    )

    val deferredRefresher: DeferredUserDataRefresher get() = host.deferredRefresher

    val detail: MediaDetail? get() = host.content?.detail

    // Read-through projection of the host's content flow (not
    // `stateIn(Eagerly)`): `trackDownloads` below observes the loaded track
    // ids to scope its downloads query, and synchronous `.value` readers
    // see the current tracks with zero dispatch latency — the host writes
    // `contentFlow` in the same collector iteration that publishes the
    // detail, exactly where the hand-rolled `_tracks.set(...)` sat.
    private val _tracks: StateFlow<List<MediaItem>> =
        host.contentFlow.projected { it?.tracks ?: emptyList() }
    val tracks: List<MediaItem> get() = _tracks.value

    val isLoading: Boolean get() = host.isLoading

    // The screen's one error field (load half / mix half folded in the
    // host — a mix error can only land over successfully loaded content,
    // and a load error never coexists with a mix error).
    val error: MixErrorMessage? get() = host.error

    val mixState: StateFlow<InstantMixState> get() = host.mixState

    val isStartingMix: Boolean get() = host.isStartingMix
    val mixFirstTrackId: String? get() = host.mixFirstTrackId

    /**
     * The loud entry — the screen's `LaunchedEffect`, the error screen's
     * retry. The back-stack re-entry guard (an already-loaded album with no
     * failed loud load behind it no-ops; a failed one re-arms) lives in the
     * host's coordinator; [force] is pull-to-refresh.
     */
    fun loadAlbum(albumId: String, force: Boolean = false) {
        host.load(albumId, force)
    }

    fun refreshAlbum(albumId: String) {
        host.refresh(albumId)
    }

    /**
     * The fetch behind both load paths, returning the whole detail+tracks
     * pair and throwing on any failed half so the host's coordinator owns
     * the publish policy and failure re-arm: all-or-nothing holds for BOTH
     * modes (never one fresh half beside one stale half), and the deferred
     * silent regeneration keeps the last pair on failure
     * (serve-stale-while-revalidate, same philosophy as the detail screens).
     */
    private suspend fun fetchAlbumData(albumId: String, force: Boolean): AlbumContent {
        return coroutineScope {
            val detailDeferred = async { detailFeed.getMediaDetail(albumId, force = force) }
            val tracksDeferred = async { musicCatalogue.getAlbumTracks(albumId, force = force) }
            val detailResult = detailDeferred.await()
            val tracksResult = tracksDeferred.await()

            // The tracks error wins when both halves fail (the half whose
            // failure the screen renders last).
            (tracksResult.exceptionOrNull() ?: detailResult.exceptionOrNull())?.let { throw it }
            AlbumContent(
                detail = detailResult.getOrThrow(),
                tracks = tracksResult.getOrThrow(),
            )
        }
    }

    fun playAlbum(tracks: List<MediaItem>, startIndex: Int = 0) {
        launch {
            audioQueueFacade.playTracks(tracks, startIndex = startIndex, albumFallback = detail?.item?.name)
        }
    }

    fun addToQueue(track: MediaItem) {
        launch {
            audioQueueFacade.enqueueTrack(track, albumFallback = detail?.item?.name)
        }
    }

    fun startInstantMix(albumId: String) {
        // The album-name fallback is resolved by the host from its current
        // content (the loaded detail item's name) at mix-start time.
        host.startInstantMix(albumId)
    }

    fun consumeMixEvent() {
        host.consumeMixEvent()
    }

    fun getImageUrl(itemId: String): String =
        imageUrlProvider.getImageUrl(itemId)

    fun getBackdropUrl(itemId: String): String =
        imageUrlProvider.getBackdropUrl(itemId)

    // Scoped to the loaded tracks' ids instead of observing the full downloads
    // window: Room re-emits on every 2 s progress tick, and this screen only
    // ever looks up its ~10-20 tracks, so the IN-scoped query re-reads a
    // handful of rows per tick rather than the whole table.
    @OptIn(ExperimentalCoroutinesApi::class)
    val trackDownloads: StateFlow<Map<String, DownloadItem>> = _tracks
        .flatMapLatest { tracks ->
            if (tracks.isEmpty()) {
                flowOf(emptyMap())
            } else {
                downloads.getDownloadsByMediaItemIdsFlow(tracks.map { it.id })
                    .map { rows -> rows.associateBy { it.mediaItemId } }
            }
        }
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    // ── Track downloads (scoped per-track lifecycle) ─────────────────────────
    // The shared core:data TrackDownloadActions choreography (detail fetch →
    // intake start, bulk admission under a semaphore) over core:data's own
    // TrackDownloadStatusWindow (the seam the former feature-local
    // MusicTrackDownloads interface was folded onto). The REMOVE decisions
    // stay at the call sites — they genuinely differ: the track row removes
    // a COMPLETED download directly (no confirm), downloadAlbum skips such
    // rows, and deleteAlbumDownloads removes every existing row.

    private val trackDownloadActions = TrackDownloadActions(
        scope = scope,
        intake = downloadIntake,
        statusWindow = downloads,
    )

    fun downloadTrack(track: MediaItem) {
        val existing = trackDownloads.value[track.id]
        if (existing != null && existing.status == DownloadStatus.COMPLETED) {
            launch {
                // Music rows carry no seriesId — the ADR-0015 un-arm rule can
                // never fire for them; explicit false says so (required param
                // on the window seam).
                downloads.deleteDownload(existing.id, keepSeriesArm = false)
            }
            return
        }
        trackDownloadActions.flip(track.id)
    }

    fun downloadAlbum() {
        val albumTracks = tracks
        if (albumTracks.isEmpty()) return
        trackDownloadActions.bulk(albumTracks)
    }

    fun deleteAlbumDownloads() {
        val albumTracks = tracks
        if (albumTracks.isEmpty()) return
        val currentDownloads = trackDownloads.value
        launch {
            albumTracks.forEach { track ->
                val existing = currentDownloads[track.id]
                if (existing != null) {
                    launch {
                        downloads.deleteDownload(existing.id, keepSeriesArm = false)
                    }
                }
            }
        }
    }
}

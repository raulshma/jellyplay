package com.raulshma.jellyplay.feature.music.artistdetail

import com.raulshma.jellyplay.core.data.playback.InstantMixState
import com.raulshma.jellyplay.core.data.playback.toInstantMixOutcome
import com.raulshma.jellyplay.core.data.repository.DetailFeed
import com.raulshma.jellyplay.core.data.repository.UserDataChanges
import com.raulshma.jellyplay.core.data.util.ArtworkUrls
import com.raulshma.jellyplay.core.data.util.ImageUrlProvider
import com.raulshma.jellyplay.core.model.MediaItem
import com.raulshma.jellyplay.core.ui.viewmodel.DeferredUserDataRefresher
import com.raulshma.jellyplay.core.ui.viewmodel.JellyPlayViewModel
import com.raulshma.jellyplay.feature.music.MixErrorMessage
import com.raulshma.jellyplay.feature.music.MusicDetailHost
import com.raulshma.jellyplay.feature.music.MusicQueuePlayer
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.StateFlow

/** The artist screen's all-or-nothing content aggregate (the artist name + albums row). */
private data class ArtistContent(
    val name: String,
    val albums: List<MediaItem>,
)

class ArtistDetailViewModel(
    /** The artist's detail read (the detail-read family seam). */
    private val detailFeed: DetailFeed,
    /** The server user-data change feed (the deferred reload arming). */
    private val userDataChanges: UserDataChanges,
    /**
     * The artist's album row — the catalogue's uncached client read.
     */
    private val libraryApiClient: com.raulshma.jellyplay.core.network.api.LibraryApiClient,
    private val imageUrlProvider: ImageUrlProvider,
    /** The item-based artwork accessor set the album row renders through. */
    val artworkUrls: ArtworkUrls,
    private val audioQueueFacade: MusicQueuePlayer,
) : JellyPlayViewModel() {

    /**
     * The shared album/artist detail chassis (see [MusicDetailHost], same
     * chassis as the album host): user-data changes while another screen is
     * up only mark the artist stale; the single silent forced reload fires
     * when the artist screen is next entered (see
     * [DeferredUserDataRefresher]) — never mid-scroll. This host supplies
     * only the artist divergences: the name+albums fetch, its load-error
     * label, and the instant-mix seam with no album fallback (see
     * [startInstantMix]).
     */
    private val host = MusicDetailHost(
        scope = scope,
        userDataChanges = userDataChanges.userDataChanges,
        fetch = ::fetchArtistData,
        loadErrorLabel = "Failed to load artist",
        startMix = { seedItemId, _ ->
            audioQueueFacade.startInstantMix(seedItemId).toInstantMixOutcome()
        },
        mixFallbackName = { null },
    )

    val deferredRefresher: DeferredUserDataRefresher get() = host.deferredRefresher

    val artistName: String get() = host.content?.name ?: ""

    val albums: List<MediaItem> get() = host.content?.albums ?: emptyList()

    val isLoading: Boolean get() = host.isLoading

    // The screen's one error field (load half / mix half folded in the
    // host — the album host's split).
    val error: MixErrorMessage? get() = host.error

    val mixState: StateFlow<InstantMixState> get() = host.mixState

    val isStartingMix: Boolean get() = host.isStartingMix
    val mixFirstTrackId: String? get() = host.mixFirstTrackId

    /**
     * The loud entry — the screen's `LaunchedEffect`, the error screen's
     * retry. The back-stack re-entry guard (an already-loaded artist with no
     * failed loud load behind it no-ops; a failed one re-arms) lives in the
     * host's coordinator; [force] is pull-to-refresh.
     */
    fun loadArtist(artistId: String, force: Boolean = false) {
        host.load(artistId, force)
    }

    fun refreshArtist(artistId: String) {
        host.refresh(artistId)
    }

    /**
     * The fetch behind both load paths, returning the whole name+albums
     * aggregate and throwing on any failed half so the host's coordinator
     * owns the publish policy and failure re-arm: all-or-nothing holds for
     * BOTH modes (never one fresh half beside one stale half), and the
     * deferred silent regeneration keeps the last pair on failure
     * (serve-stale-while-revalidate, same philosophy as the album host).
     *
     * All-or-nothing: the fetch publishes both halves or neither. The
     * screen's `when` collapses to Loading / ErrorScreen / content, so a
     * half-failure would render an artist that looks to have no albums, with
     * no retry path. Publishing the error instead keeps the error screen as
     * the one failure surface and makes the albums failure retryable; the
     * detail half's error wins when both fail (the half whose failure the
     * screen renders). `getArtistAlbums` has no force flag, so [force]
     * reaches the detail read only.
     */
    private suspend fun fetchArtistData(artistId: String, force: Boolean): ArtistContent {
        return coroutineScope {
            val detailDeferred = async { detailFeed.getMediaDetail(artistId, force = force) }
            val albumsDeferred = async { libraryApiClient.getArtistAlbums(artistId, limit = 50) }
            val detailResult = detailDeferred.await()
            val albumsResult = albumsDeferred.await()

            // The artist-name error wins when both halves fail (the half
            // whose failure the screen renders).
            (detailResult.exceptionOrNull() ?: albumsResult.exceptionOrNull())?.let { throw it }
            ArtistContent(
                name = detailResult.getOrThrow().item.name,
                albums = albumsResult.getOrThrow(),
            )
        }
    }

    fun getImageUrl(itemId: String): String =
        imageUrlProvider.getImageUrl(itemId)

    fun getBackdropUrl(itemId: String): String =
        imageUrlProvider.getBackdropUrl(itemId)

    fun startInstantMix(artistId: String) {
        // No album fallback: the former `track.album` fallback was a no-op
        // (the mapper keeps the track's own album whenever it is set) — the
        // host's `mixFallbackName = { null }` and the seam above ignoring
        // its fallback argument keep it exactly null.
        host.startInstantMix(artistId)
    }

    fun consumeMixEvent() {
        host.consumeMixEvent()
    }
}

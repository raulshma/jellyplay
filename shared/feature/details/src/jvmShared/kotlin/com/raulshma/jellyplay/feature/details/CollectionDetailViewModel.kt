package com.raulshma.jellyplay.feature.details

import com.raulshma.jellyplay.core.data.download.MediaDownloadActions
import com.raulshma.jellyplay.core.data.error.UserErrorMessages
import com.raulshma.jellyplay.core.data.repository.CollectionOperations
import com.raulshma.jellyplay.core.data.repository.DetailFeed
import com.raulshma.jellyplay.core.data.repository.SeerrCategorizedDiscover
import com.raulshma.jellyplay.core.data.repository.SeerrRequestSupport
import com.raulshma.jellyplay.core.data.repository.UserDataChanges
import com.raulshma.jellyplay.core.data.repository.UserDataContainer
import com.raulshma.jellyplay.core.data.repository.UserDataMutator
import com.raulshma.jellyplay.core.data.seerr.SeerrMoreFromStrip
import com.raulshma.jellyplay.core.data.util.ArtworkUrls
import com.raulshma.jellyplay.core.data.util.ImageUrlProvider
import com.raulshma.jellyplay.core.model.MediaDetail
import com.raulshma.jellyplay.core.model.MediaItem
import com.raulshma.jellyplay.core.model.seerr.SeerrMoreFromFeed
import com.raulshma.jellyplay.core.model.seerr.SeerrMoreFromState
import com.raulshma.jellyplay.core.network.api.TmdbApiClient
import com.raulshma.jellyplay.core.ui.viewmodel.DeferredFetchCoordinator
import com.raulshma.jellyplay.core.ui.viewmodel.DeferredFetchState
import com.raulshma.jellyplay.core.ui.viewmodel.DeferredUserDataRefresher
import com.raulshma.jellyplay.core.ui.viewmodel.JellyPlayViewModel
import com.raulshma.jellyplay.core.ui.viewmodel.wholeScreenPhase
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/** The collection detail's all-or-nothing content aggregate ([CollectionDetailUiState.Success]'s pair). */
private data class CollectionDetailContent(
    val detail: MediaDetail,
    val items: List<MediaItem>,
)

class CollectionDetailViewModel constructor(
    /** The collection's own detail read (the detail-read family seam). */
    private val detailFeed: DetailFeed,
    /** The member page read (the collection-verbs family seam). */
    private val collectionOperations: CollectionOperations,
    /** The server user-data change feed (the deferred reload arming). */
    private val userDataChanges: UserDataChanges,
    private val userDataMutator: UserDataMutator,
    private val imageUrlProvider: ImageUrlProvider,
    private val artworkUrls: ArtworkUrls,
    private val mediaDownloadActions: MediaDownloadActions,
    /** The categorized-discover family seam — the "Missing from this collection" strip's reads (Wave 2.2). */
    private val discover: SeerrCategorizedDiscover,
    /** The request-support seam — the strip's TMDB collection read. */
    private val requestSupport: SeerrRequestSupport,
    /** TMDB name search — the strip holder's name-resolution leg (unused by the collection feed, one holder shape). */
    private val tmdbApiClient: TmdbApiClient,
) : JellyPlayViewModel() {

    /**
     * The "Missing from this collection" strip (Wave 2.2): bound per
     * successful fetch off the collection's TMDB id (provider ids) and the
     * library items' own TMDB ids when they carry them. Degrades hidden.
     */
    private val moreFrom = SeerrMoreFromStrip(scope, discover, requestSupport, tmdbApiClient)

    /** The strip state the screen renders (cold until collected). */
    val moreFromState: StateFlow<SeerrMoreFromState> = moreFrom.state

    private val fetchCoordinator = DeferredFetchCoordinator<String, CollectionDetailContent>(
        userDataChanges = userDataChanges.userDataChanges,
        scope = scope,
        fetch = ::fetchCollection,
    )

    /**
     * The screen state as a projection of the coordinator's load lifecycle
     * through [wholeScreenPhase] — this screen's loud phase is a whole
     * Loading/Error screen, so the last content is never read while a load
     * is in flight or has failed. Shared eagerly so bare `.value` reads
     * (error-screen retry checks, tests) stay total; the projection trails
     * the coordinator's state by one collection hop (the MutableStateFlow
     * it replaced was written synchronously inside load), so a read in the
     * same dispatch as [loadCollection] may still see the previous frame.
     */
    val uiState: StateFlow<CollectionDetailUiState> = fetchCoordinator.state
        .map { it.toUiState() }
        .stateIn(scope, SharingStarted.Eagerly, CollectionDetailUiState.Loading)

    private fun DeferredFetchState<CollectionDetailContent>.toUiState(): CollectionDetailUiState =
        wholeScreenPhase(
            loading = { CollectionDetailUiState.Loading },
            error = { CollectionDetailUiState.Error(UserErrorMessages.resolve(it, "Failed to load collection")) },
            content = { CollectionDetailUiState.Success(detail = it.detail, items = it.items) },
        )

    /**
     * User-data changes while another screen is up (watched flip elsewhere,
     * outbox drain landing) only mark this list stale; the single silent
     * reload fires when the screen is next entered (see
     * [DeferredUserDataRefresher]) — never mid-scroll. The whole load
     * lifecycle — publish policy, back-stack re-entry guard (an
     * already-showing Success no-ops; an Error re-arms) included — lives in
     * [DeferredFetchCoordinator].
     */
    val deferredRefresher: DeferredUserDataRefresher get() = fetchCoordinator.deferredRefresher

    /** The loud entry — the screen's `LaunchedEffect` and the error screen's retry. */
    fun loadCollection(collectionId: String) {
        fetchCoordinator.load(collectionId)
    }

    /**
     * (Re)fetches the collection's detail + items, returning the whole
     * pair and throwing on any failed half so
     * [DeferredFetchCoordinator] owns the publish policy and failure
     * re-arm. Forcing both halves is the coordinator's silent-regeneration
     * rule in action: the announce heals now — a member flip's badges via
     * the items read (the flip evicts the member's detail, never this
     * collection's page key), and a write touching the collection item
     * itself (favorite from elsewhere) via the detail read.
     */
    private suspend fun fetchCollection(collectionId: String, force: Boolean): CollectionDetailContent {
        return coroutineScope {
            val detailDeferred = async { detailFeed.getMediaDetail(collectionId, force = force) }
            val itemsDeferred = async {
                collectionOperations.getCollectionItems(
                    collectionId,
                    startIndex = 0,
                    limit = 100,
                    force = force,
                )
            }

            val detailResult = detailDeferred.await()
            val itemsResult = itemsDeferred.await()

            // All-or-nothing: a failed half fails the whole fetch (the
            // detail error wins when both fail), keeping whatever pair is
            // on screen whole instead of mixing fresh and stale halves.
            (detailResult.exceptionOrNull() ?: itemsResult.exceptionOrNull())?.let { throw it }
            val detail = detailResult.getOrThrow()
            val items = itemsResult.getOrThrow().items
            // The missing-parts strip binds off the landed pair: the
            // collection's TMDB id from its provider ids, and the items'
            // TMDB ids where their reads projected them.
            moreFrom.bind(
                SeerrMoreFromFeed.Collection(
                    tmdbCollectionId = resolveTmdbId(detail),
                    libraryTmdbIds = items.mapNotNull { it.tmdbIdOrNull() }.toSet(),
                ),
            )
            CollectionDetailContent(detail = detail, items = items)
        }
    }

    fun getImageUrl(itemId: String): String =
        imageUrlProvider.getImageUrl(itemId)

    fun getBackdropUrl(itemId: String): String =
        imageUrlProvider.getBackdropUrl(itemId)

    fun poster(item: MediaItem): String =
        artworkUrls.poster(item)

    fun backdrop(item: MediaItem): String =
        artworkUrls.backdrop(item)

    /**
     * The screen's container adapter: where the collection's exposed items
     * live. Everything else about the mutation (write, ordering, resume rule)
     * is owned by [UserDataMutator]; the next load reconciles the server truth.
     */
    private val itemContainer = UserDataContainer { itemId, patch ->
        // In-place optimistic flip of the shown aggregate; the projection
        // carries it into the Success state the screen renders.
        fetchCoordinator.updateValue { content ->
            content.copy(
                items = content.items.map { if (it.id == itemId) patch(it) else it },
            )
        }
    }

    /**
     * Marks a collection row item played/unplayed and flips it in-place in
     * [CollectionDetailUiState.Success.items] so the card's badge updates
     * immediately.
     */
    fun markItemPlayed(item: MediaItem, played: Boolean) {
        launch {
            userDataMutator.setPlayed(
                itemId = item.id,
                played = played,
                mode = UserDataMutator.FlipMode.Optimistic,
                containers = listOf(itemContainer),
            )
        }
    }

    /** Ids whose quick actions flip to "Remove download" — see [MediaDownloadActions.downloadedIds]. */
    val downloadedIds = mediaDownloadActions.downloadedIds

    /**
     * Long-press Download from a collection row card (#147): inline start for
     * single-stream items; series selection and richer flows open the detail
     * screen plainly — this host's navigation cannot pre-present the series
     * sheet (unlike the library grid).
     */
    fun downloadItem(item: MediaItem, onOpenDetail: (itemId: String) -> Unit) {
        launch { mediaDownloadActions.downloadAndReport(item, { id, _ -> onOpenDetail(id) }) }
    }

    /** Long-press Remove download — deletes the local copy only. */
    fun removeItemDownload(item: MediaItem) {
        mediaDownloadActions.removeDownload(item)
    }
}

/**
 * The item's TMDB id from its provider ids (the `resolveTmdbId` keys), when
 * the read that produced it projected them — the missing-parts strip's
 * library-side set. Null when unprojected.
 */
private fun MediaItem.tmdbIdOrNull(): Int? {
    val ids = providerIds ?: return null
    return ids["tmdb"]?.toIntOrNull() ?: ids["tmdbid"]?.toIntOrNull()
}

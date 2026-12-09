package com.raulshma.jellyplay.feature.library

import androidx.lifecycle.SavedStateHandle
import androidx.paging.PagingData
import com.raulshma.jellyplay.core.data.download.QuickDownloadActions
import com.raulshma.jellyplay.core.data.download.pagedGridQuickActions
import com.raulshma.jellyplay.core.data.repository.CatalogChanges
import com.raulshma.jellyplay.core.data.repository.LibraryFeed
import com.raulshma.jellyplay.core.data.repository.SeerrCategorizedDiscover
import com.raulshma.jellyplay.core.data.repository.SeerrRequestSupport
import com.raulshma.jellyplay.core.data.repository.UserDataChanges
import com.raulshma.jellyplay.core.data.repository.UserDataMutator
import com.raulshma.jellyplay.core.data.seerr.SeerrMoreFromStrip
import com.raulshma.jellyplay.core.data.util.ArtworkUrls
import com.raulshma.jellyplay.core.data.util.ImageUrlProvider
import com.raulshma.jellyplay.core.model.ItemKindFilter
import com.raulshma.jellyplay.core.model.MediaItem
import com.raulshma.jellyplay.core.model.seerr.SeerrMoreFromFeed
import com.raulshma.jellyplay.core.model.seerr.SeerrMoreFromState
import com.raulshma.jellyplay.core.network.api.TmdbApiClient
import com.raulshma.jellyplay.core.ui.components.DeferredRefreshHost
import com.raulshma.jellyplay.core.ui.navigation.Route
import com.raulshma.jellyplay.core.ui.viewmodel.JellyPlayViewModel
import com.raulshma.jellyplay.core.ui.viewmodel.PagedMediaGridHost
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest

internal class StudioDetailViewModel(
    savedStateHandle: SavedStateHandle,
    /** The studio's paged filmography (the library/browse family seam). */
    private val libraryFeed: LibraryFeed,
    /** The server user-data change feed (the grid's deferred-refresh arming). */
    private val userDataChanges: UserDataChanges,
    /** The catalog structure feed (ADR-0022) — a deleted or renamed title leaves the studio grid on return. */
    private val catalogChanges: CatalogChanges,
    private val userDataMutator: UserDataMutator,
    private val imageUrlProvider: ImageUrlProvider,
    /** The item-based artwork accessor set the studio grid renders through. */
    val artworkUrls: ArtworkUrls,
    private val quickDownloadActions: QuickDownloadActions,
    /** The categorized-discover family seam — the "More from…" strip's reads (Wave 2.2). */
    private val discover: SeerrCategorizedDiscover,
    /** The request-support seam — the strip holder's collection leg (unused by the studio feed, one holder shape). */
    private val requestSupport: SeerrRequestSupport,
    /** TMDB name search — resolves the studio name to a company/network id. */
    private val tmdbApiClient: TmdbApiClient,
) : JellyPlayViewModel() {

    private val studioId: String = savedStateHandle[Route.StudioDetail::studioId.name] ?: ""
    private val studioName: String = savedStateHandle[Route.StudioDetail::studioName.name] ?: ""

    /**
     * The "More from this studio" strip (Wave 2.2): bound once at
     * construction off the studio name (the holder resolves TMDB
     * company/network ids). Degrades hidden.
     */
    private val moreFrom = SeerrMoreFromStrip(scope, discover, requestSupport, tmdbApiClient)

    /** The strip state the screen renders (cold until collected). */
    val moreFromState: StateFlow<SeerrMoreFromState> = moreFrom.state

    init {
        if (studioName.isNotBlank()) {
            moreFrom.bind(SeerrMoreFromFeed.Studio(studioName))
        }
    }

    /**
     * The six quick-action seams, wired once by the shared core:data factory
     * ([pagedGridQuickActions]) — no messenger here: failures toast the
     * platform-default strings. Spread into the [pagedGrid] host verbatim;
     * this VM keeps only its name-sorted studio paged source.
     */
    private val quickActions = pagedGridQuickActions(
        userDataChanges = userDataChanges.userDataChanges,
        userDataMutator = userDataMutator,
        quickDownloadActions = quickDownloadActions,
    )

    /**
     * The studio grid, wired through the shared [PagedMediaGridHost]: the
     * host owns the deferred-refresh generation counter + refresher pairing,
     * the cachedIn sharing and the quick-action forwarding; this source keeps
     * the name-sorted studio query.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    private val pagedGrid = PagedMediaGridHost(
        scope = scope,
        userDataChanges = quickActions.userDataChanges,
        structureChanges = catalogChanges.catalogChanges,
        downloadedIds = quickActions.downloadedIds,
        downloadSupported = quickActions.downloadSupported,
        setPlayedSilently = quickActions.setPlayedSilently,
        requestDownload = quickActions.requestDownload,
        removeDownloadItem = quickActions.removeDownloadItem,
        source = { trigger ->
            trigger.flatMapLatest {
                libraryFeed.getMediaItemsPaged(
                    parentId = null,
                    filters = com.raulshma.jellyplay.core.model.LibraryFilters(
                        sortBy = com.raulshma.jellyplay.core.model.SortOption.SORT_NAME,
                    ),
                    studioIds = listOf(studioId),
                    kindFilter = ItemKindFilter.TOP_LEVEL,
                )
            }
        },
    )

    val items: Flow<PagingData<MediaItem>> get() = pagedGrid.items

    /**
     * User-data changes while another screen is up only mark the grid stale;
     * the single regeneration fires when the studio screen is next entered
     * (the [DeferredUserDataRefresher] the [PagedMediaGridHost] owns) — never
     * mid-scroll.
     */
    val deferredRefresher: DeferredRefreshHost get() = pagedGrid

    fun getImageUrl(itemId: String): String =
        imageUrlProvider.getImageUrl(itemId)

    /**
     * Marks the item played/unplayed. Intentionally silent (the mutator's
     * default): the paged grid is left untouched so the user keeps their scroll
     * position — the badge updates on the next natural data refresh.
     */
    fun markItemPlayed(item: MediaItem, played: Boolean) {
        pagedGrid.markPlayed(item, played)
    }

    /** Ids whose quick actions flip to "Remove download" — see [QuickDownloadActions.downloadedIds]. */
    // Whether this platform has a download pipeline — screens gate the
    // download CTA on it (hidden rather than Failed-toasting).
    val downloadSupported get() = pagedGrid.downloadSupported

    val downloadedIds get() = quickDownloadActions.downloadedIds

    /**
     * Long-press Download from a studio card: inline start for
     * single-stream items; series selection and richer flows open the detail
     * screen plainly — this host's navigation cannot pre-present the series
     * sheet (unlike the library grid).
     */
    fun downloadItem(item: MediaItem, onOpenDetail: (itemId: String) -> Unit) {
        pagedGrid.download(item, { id, _ -> onOpenDetail(id) })
    }

    /** Long-press Remove download — deletes the local copy only. */
    fun removeItemDownload(item: MediaItem) {
        pagedGrid.removeDownload(item)
    }
}

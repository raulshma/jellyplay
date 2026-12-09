package com.raulshma.jellyplay.feature.library

import androidx.paging.LoadState
import androidx.paging.LoadStates
import androidx.paging.PagingData
import com.raulshma.jellyplay.core.data.download.DownloadOutcomeMessenger
import com.raulshma.jellyplay.core.data.download.QuickDownloadActions
import com.raulshma.jellyplay.core.data.download.pagedGridQuickActions
import com.raulshma.jellyplay.core.data.error.UserErrorMessages
import com.raulshma.jellyplay.core.data.offline.OfflineModeManager
import com.raulshma.jellyplay.core.data.repository.CatalogChanges
import com.raulshma.jellyplay.core.data.repository.MediaCatalogueEnrichments
import com.raulshma.jellyplay.core.data.repository.LibraryFeed
import com.raulshma.jellyplay.core.data.repository.UserDataChanges
import com.raulshma.jellyplay.core.data.repository.OfflineRepository
import com.raulshma.jellyplay.core.data.repository.SeerrCategorizedDiscover
import com.raulshma.jellyplay.core.data.repository.SeerrRequestSupport
import com.raulshma.jellyplay.core.data.repository.UserDataMutator
import com.raulshma.jellyplay.core.data.seerr.SeerrMoreFromStrip
import com.raulshma.jellyplay.core.network.api.TmdbApiClient
import com.raulshma.jellyplay.core.data.util.ArtworkUrls
import com.raulshma.jellyplay.core.data.util.FilterDimensionsHolder
import com.raulshma.jellyplay.core.data.util.ImageUrlProvider
import com.raulshma.jellyplay.core.data.util.PhotoFolderChildUrlsStore
import com.raulshma.jellyplay.core.data.util.PhotoFolderPrefetcher
import com.raulshma.jellyplay.core.datastore.library.LibraryStore
import com.raulshma.jellyplay.core.model.Genre
import com.raulshma.jellyplay.core.model.ItemKindFilter
import com.raulshma.jellyplay.core.model.LibraryBrowserReducer
import com.raulshma.jellyplay.core.model.LibraryBrowserState
import com.raulshma.jellyplay.core.model.LibraryFilters
import com.raulshma.jellyplay.core.model.LibraryFolder
import com.raulshma.jellyplay.core.model.LibrarySectionContext
import com.raulshma.jellyplay.core.model.LibraryViewMode
import com.raulshma.jellyplay.core.model.MediaItem
import com.raulshma.jellyplay.core.model.MediaType
import com.raulshma.jellyplay.core.model.OfflineMode
import com.raulshma.jellyplay.core.model.SortOption
import com.raulshma.jellyplay.core.model.seerr.SeerrMoreFromFeed
import com.raulshma.jellyplay.core.model.seerr.SeerrMoreFromState
import com.raulshma.jellyplay.core.model.toFilteredLibraryItems
import com.raulshma.jellyplay.core.ui.components.DeferredRefreshHost
import com.raulshma.jellyplay.core.ui.message.UiText
import com.raulshma.jellyplay.core.ui.message.UserMessageBus
import com.raulshma.jellyplay.feature.library.generated.resources.Res
import com.raulshma.jellyplay.feature.library.generated.resources.data_download_start_failed
import com.raulshma.jellyplay.feature.library.generated.resources.data_download_started
import com.raulshma.jellyplay.core.ui.viewmodel.JellyPlayViewModel
import com.raulshma.jellyplay.core.ui.viewmodel.PagedMediaGridHost
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import com.raulshma.jellyplay.core.data.util.FilterCodec
import com.raulshma.jellyplay.core.data.util.loadListWithRetry
import com.raulshma.jellyplay.core.concurrency.RestartableJob

/** Projected slice used to derive the active library view mode. */
private data class ViewModePrefs(
    val libraryViewMode: LibraryViewMode,
    val libraryViewModes: Map<String, String>,
)

/**
 * Identity of the paged query: folder, filters, offline mode, refresh trigger.
 * Deduped before the pager is built so browser-state re-emissions that leave
 * the query untouched (view mode, poster size, grouping) don't tear it down,
 * while [LibraryViewModel.refresh] always does — the trigger is part of the key.
 */
private data class PagedQueryKey(
    val folder: LibraryFolder?,
    val filters: LibraryFilters,
    val servingOffline: Boolean,
    val refreshTrigger: Int,
)

internal class LibraryViewModel(
    /** The browse reads (folders, genres, paged items) of the library/browse family seam. */
    private val libraryFeed: LibraryFeed,
    /** The server user-data change feed (the grid's deferred-refresh arming). */
    private val userDataChanges: UserDataChanges,
    /**
     * The catalog structure feed (ADR-0022): a playlist/collection created or
     * deleted, an item removed or renamed while this grid was off-screen
     * marks it stale like a user-data change does, so returning from the
     * detail screen regenerates the pages instead of showing the deleted row.
     */
    private val catalogChanges: CatalogChanges,
    private val mediaCatalogueEnrichments: MediaCatalogueEnrichments,
    private val offlineRepository: OfflineRepository,
    private val quickDownloadActions: QuickDownloadActions,
    private val offlineModeManager: OfflineModeManager,
    private val userMessageBus: UserMessageBus,
    private val userDataMutator: UserDataMutator,
    private val imageUrlProvider: ImageUrlProvider,
    /** The item-based artwork accessor set the view-mode contents render through. */
    val artworkUrls: ArtworkUrls,
    private val photoFolderPrefetcher: PhotoFolderPrefetcher,
    private val libraryStore: com.raulshma.jellyplay.core.datastore.library.LibraryStore,
    // Off-main filter/sort dispatcher (the LogsViewModel.parseDispatcher seam):
    // production omits it; tests pin the test scheduler.
    private val computeDispatcher: CoroutineDispatcher = Dispatchers.Default,
    /** The categorized-discover family seam — the genre/tag "More from…" strip's reads (Wave 2.2). */
    private val discover: SeerrCategorizedDiscover,
    /** The request-support seam — the strip holder's collection leg (unused by genre/tag feeds, one holder shape). */
    private val requestSupport: SeerrRequestSupport,
    /** TMDB name search — the strip holder's name-resolution leg (unused by genre/tag feeds, one holder shape). */
    private val tmdbApiClient: TmdbApiClient,
) : JellyPlayViewModel() {

    /**
     * The genre/tag section's "More from…" strip (Wave 2.2): bound by
     * [configureSection] when the section carries a genre/tag name, unbound
     * otherwise. Degrades hidden — never an error surface.
     */
    private val moreFrom = SeerrMoreFromStrip(scope, discover, requestSupport, tmdbApiClient)

    /** The strip state the screen renders (cold until collected). */
    val moreFromState: StateFlow<SeerrMoreFromState> = moreFrom.state

    // ---- Browser state: one value type owning {folder, filters, viewMode, ----
    // ---- groupBy, posterSize, sectionContext, title} as a consistent unit. --
    // The value type owns the invariants (view-mode precedence, "don't
    // persist synthetic section folders"); the reducer is the single source
    // rather than hand-scattered guards.
    private val _browserState = stateFlow(LibraryBrowserState())
    val browserState = _browserState.flow

    // ---- Non-browser flows that genuinely stay separate ----
    private val _folders = stateFlow<List<LibraryFolder>>(emptyList())
    val folders = _folders.flow

    /**
     * The folder fetch's load phase ([LibraryLoadPhase]) — the sealed successor
     * of the former `_isLoading: StateFlow<Boolean>` + `_error: StateFlow<String?>`
     * pair, whose flags could coexist and whose error write was conditional on
     * the folder list being empty. One owner flow now; the four transition
     * rules (initial → Loading, success → Ready, failure-with-empty-folders →
     * Failed, failure-with-folders → stays Ready) are documented and pinned on
     * the phase type.
     */
    private val _loadPhase = stateFlow<LibraryLoadPhase>(LibraryLoadPhase.Loading)
    val loadPhase = _loadPhase.flow

    /**
     * The folder fetch's cancel-and-replace slot ([RestartableJob]) — the
     * serialization the former bare `launch` in [loadFolders] lacked: two
     * concurrent loadFolders calls used to interleave their `_isLoading`
     * writes, and a slow STALE fetch (a forced refresh answered after a newer
     * trigger) could repaint older folders over newer ones — last-writer-wins
     * with no epoch. A newer trigger now cancels the older in-flight fetch, so
     * a superseded fetch never lands at all.
     */
    private val folderFetch = RestartableJob()

    // Genre/tag filter dimensions live on the shared core:data holder (the
    // library/search/editor triple); the public exposure shape is unchanged.
    private val filterDimensions = FilterDimensionsHolder(
        scope = scope,
        getGenres = { force -> libraryFeed.getGenres(parentId = null, force = force) },
        getTags = { mediaCatalogueEnrichments.getTags(null) },
    )
    val genres: StateFlow<List<Genre>> = filterDimensions.genres
    val tags: StateFlow<List<String>> = filterDimensions.tags

    private val _showFilters = stateFlow(false)
    val showFilters = _showFilters.flow

    /**
     * Ids whose quick actions offer "Remove download" instead of "Download":
     * completed downloads ∪ series ids (a series card flips once any episode
     * of it is downloaded). Re-exposes the shared quick-action delegate's
     * eagerly-started flow — the same instance the [PagedMediaGridHost] holds.
     */
    // Whether this platform has a download pipeline — screens gate the
    // download CTA on it (hidden rather than Failed-toasting).
    val downloadSupported get() = pagedGrid.downloadSupported

    val downloadedIds get() = quickDownloadActions.downloadedIds

    /**
     * The photo-folder child-URL cache (see [PhotoFolderChildUrlsStore]) —
     * adopted from the home feature's store instead of this class's former
     * cap-less inline map, so the cache is now bounded (oldest-first eviction
     * beyond the store's cap) exactly like home's. Exposed only as the
     * per-item slice [photoFolderChildUrlsFor].
     */
    private val photoFolderChildUrlsStore = PhotoFolderChildUrlsStore(scope, photoFolderPrefetcher)

    /**
     * Whether the reset-all confirmation dialog is currently visible. Mirrors
     * [_confirmResetEnabled]: the dialog only ever appears while the user opted
     * to keep confirmations on.
     */
    private val _resetDialogVisible = stateFlow(false)
    val resetDialogVisible = _resetDialogVisible.flow

    /**
     * Whether the reset-all confirmation is enabled. Persisted via
     * [com.raulshma.jellyplay.core.datastore.library.LibraryStore] so a
     * "Don't show again" choice survives navigation and restarts.
     */
    private val _confirmResetEnabled = stateFlow(true)

    /**
     * True once the user has taken an explicit [setViewMode] action this session.
     * While set, the [loadViewMode] async collector refuses to overwrite the
     * browser state's viewMode — closing the race where the async store write
     * re-emits the stale persisted value and snaps the grid back moments after a
     * tap. Reset on folder/section change so the new folder loads its own mode.
     *
     * One flag with one meaning, replacing the old `_userViewModeOverride`
     * StateFlow (which conflated "the user touched it" with "here is the value").
     *
     * DELIBERATE as-is (declared during the sealed-phase migration): this
     * stays a plain boolean latch — it is the documented race patch for the
     * async store re-emission, not a load lifecycle, so the sealed-phase rule
     * does not apply to it. Do not redesign it while the patch holds.
     */
    private var userTouchedViewMode: Boolean = false

    /**
     * Per-item slice of [photoFolderChildUrls] — the fold lives on the store
     * ([PhotoFolderChildUrlsStore.childUrlsFor]). Lets each photo-folder card
     * collect only its own urls so a prefetch merge (which produces a new Map
     * reference) doesn't invalidate the entire [LibraryScreen] — only the one
     * card whose urls changed.
     */
    fun photoFolderChildUrlsFor(itemId: String): kotlinx.coroutines.flow.Flow<List<String>> =
        photoFolderChildUrlsStore.childUrlsFor(itemId)

    /**
     * The single command funnel (the HomeViewModel `onEvent` precedent): every
     * user intent arrives as a [LibraryUiEvent] and is routed once. Pure
     * forwarding events write their holder/state directly in the `when`;
     * intents with VM-side logic keep a private handler. There is no
     * per-action command method to keep in sync with the screen.
     */
    fun onEvent(event: LibraryUiEvent) {
        when (event) {
            is LibraryUiEvent.Refresh -> refresh()
            is LibraryUiEvent.ConfigureSection -> configureSection(event.ctx)
            is LibraryUiEvent.ClearSectionMode -> clearSectionMode()
            is LibraryUiEvent.SelectFolder -> selectFolder(event.folder)
            is LibraryUiEvent.UpdateFilters -> updateFilters(event.filters)
            is LibraryUiEvent.SetViewMode -> setViewMode(event.mode)
            is LibraryUiEvent.SetPosterSize ->
                _browserState.set(LibraryBrowserReducer.setPosterSize(_browserState.value, event.size))
            is LibraryUiEvent.PersistPosterSize ->
                launch { libraryStore.setLibraryPosterSize(_browserState.value.posterSize) }
            is LibraryUiEvent.SetGroupBy -> {
                _browserState.set(LibraryBrowserReducer.setGroupBy(_browserState.value, event.groupBy))
                launch { libraryStore.setLibraryGroupBy(event.groupBy) }
            }
            is LibraryUiEvent.ToggleFilters -> _showFilters.set(!_showFilters.value)
            is LibraryUiEvent.ShuffleLibrary ->
                // Shuffle is a transient action: apply RANDOM sort in-memory
                // only so we don't overwrite the folder's saved default sort
                // order. On the next visit the user's chosen sort is restored.
                _browserState.set(
                    _browserState.value.copy(
                        filters = _browserState.value.filters.withSortBy(SortOption.RANDOM),
                    ),
                )
            is LibraryUiEvent.ClearFilters ->
                _browserState.set(
                    LibraryBrowserReducer.updateFilters(
                        _browserState.value,
                        _browserState.value.filters.cleared(),
                    ),
                )
            is LibraryUiEvent.ResetClicked -> onResetClick()
            is LibraryUiEvent.ConfirmResetAll -> confirmResetAll(event.dontShowAgain)
            is LibraryUiEvent.DismissResetDialog -> _resetDialogVisible.set(false)
            is LibraryUiEvent.MarkItemPlayed ->
                // Intentionally silent (the mutator's default): the paged grid
                // is left untouched so the user keeps their scroll position.
                pagedGrid.markPlayed(event.item, event.played)
            is LibraryUiEvent.ToggleFavorite -> launch {
                // Same silent contract as MarkItemPlayed: the mutator resolves
                // the toggle target (server/local) and writes it; the paged
                // grid is left untouched so the user keeps their position.
                userDataMutator.setFavorite(event.item.id)
            }
            is LibraryUiEvent.DownloadItem -> downloadItem(event)
            is LibraryUiEvent.RemoveItemDownload -> pagedGrid.removeDownload(event.item)
            is LibraryUiEvent.PrefetchPhotoFolderChildUrls -> photoFolderChildUrlsStore.prefetch(event.items)
        }
    }

    /**
     * Long-press Download from a browse card. The outcome cascade is the
     * shared [QuickDownloadActions.downloadAndReport] fold — inline start for
     * single-stream items, failures via [downloadOutcomeSink]'s library
     * strings on the bus, richer flows to the detail screen — and this host
     * is the one whose navigation CAN pre-present the series selection sheet,
     * hence `seriesOpensSheet = true`.
     */
    private fun downloadItem(event: LibraryUiEvent.DownloadItem) {
        pagedGrid.download(
            event.item,
            event.onOpenDetail,
            seriesOpensSheet = true,
        )
    }

    /** The fold's message sink: this host's exact library strings on the bus. */
    private val downloadOutcomeSink = object : DownloadOutcomeMessenger {
        override fun downloadStarted() {
            userMessageBus.info(UiText.Resource(Res.string.data_download_started))
        }

        override fun downloadStartFailed() {
            userMessageBus.error(UiText.Resource(Res.string.data_download_start_failed))
        }
    }

    /**
     * The six quick-action seams, wired once by the shared core:data factory
     * ([pagedGridQuickActions]) — the repository's change feed, the silent
     * mutator, and the shared quick actions with this host's message sink
     * pre-bound. Spread into the [pagedGrid] host verbatim; this VM keeps
     * only its paged source and its per-screen deltas (`seriesOpensSheet`
     * routing, the sink).
     */
    private val quickActions = pagedGridQuickActions(
        userDataChanges = userDataChanges.userDataChanges,
        userDataMutator = userDataMutator,
        quickDownloadActions = quickDownloadActions,
        messenger = downloadOutcomeSink,
    )

    /**
     * The item grid, wired through the shared [PagedMediaGridHost]: the host
     * owns the deferred-refresh generation counter + refresher pairing, the
     * cachedIn sharing and the quick-action forwarding; this source splices
     * the generation into the browser-state key (folder, filters, offline
     * mode — the `PagedQueryKey` dedup) and keeps the offline/static-paging
     * fork.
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
            combine(
                _browserState.flow,
                trigger,
                offlineModeManager.offlineMode,
            ) { browser, refreshTrigger, mode ->
                PagedQueryKey(browser.folder, browser.filters, mode != OfflineMode.ONLINE, refreshTrigger)
            }.distinctUntilChanged().flatMapLatest { (folder, filters, servingOffline) ->
                if (filters.isDownloaded == true || servingOffline) {
                    // "Downloaded" filter — or offline mode, which pins it on
                    // automatically: serve the grid from the local offline
                    // store — instant, no server paging, and the same projection
                    // offline playback uses. Folder membership matches the offline
                    // row's parentId; with no folder selected ("All") the whole
                    // offline library is shown. Filter dimensions and sort are
                    // re-applied client-side over the stored fields (see
                    // toFilteredLibraryItems).
                    //
                    // A playlist copy is the exception: the server's playlists
                    // view is virtual and is not the copy's parent, so a
                    // parentId query never returns it. That view reads the
                    // whole offline library instead and narrows it to the
                    // copies by type — every one on the shelf has at least one
                    // downloaded entry (the orphan hygiene's own rule).
                    val playlistsView = folder?.collectionType == "playlists"
                    val items = if (folder != null && !playlistsView) {
                        offlineRepository.getOfflineLibraryInFolder(folder.id)
                    } else {
                        offlineRepository.getOfflineLibrary()
                    }
                    // Static paging only dispatches load states when explicit source
                    // states are provided — without them a fresh LazyPagingItems keeps
                    // its initial refresh = Loading forever, leaving the pull-to-refresh
                    // spinner stuck on while offline content renders fine.
                    val idleStates = LoadStates(
                        refresh = LoadState.NotLoading(endOfPaginationReached = false),
                        prepend = LoadState.NotLoading(endOfPaginationReached = false),
                        append = LoadState.NotLoading(endOfPaginationReached = false),
                    )
                    items.map { list ->
                        withContext(computeDispatcher) {
                            // The playlists view's membership rides the type dimension
                            // of the shared fold: its only top-level entries are playlists.
                            val scopedFilters =
                                if (playlistsView) filters.copy(mediaTypes = listOf(MediaType.PLAYLIST)) else filters
                            PagingData.from(list.toFilteredLibraryItems(scopedFilters), idleStates)
                        }
                    }
                } else {
                    libraryFeed.getMediaItemsPaged(
                        parentId = folder?.id,
                        filters = filters,
                        studioIds = null,
                        // Section mode ("See All" from a home Latest row) shows the same
                        // top-level items as the default library tab — series for a TV library,
                        // movies for a movie library — just sorted by latest. Leaf episodes
                        // would stack flat episode blocks. Filtering to a specific leaf type
                        // is still possible via the Media Type filter.
                        kindFilter = ItemKindFilter.TOP_LEVEL,
                    )
                }
            }
        },
    )

    val pagedItems: Flow<PagingData<MediaItem>> get() = pagedGrid.items

    /**
     * User-data changes while another screen is up only mark the grid stale;
     * the single regeneration fires when the library screen is next entered
     * (the [DeferredUserDataRefresher] the [PagedMediaGridHost] owns) — never
     * mid-scroll. Only the item pager regenerates: watched/favorite flips
     * never change folders, genres or tags, so the cache-bypassing refetches
     * [refresh] does (the manual pull-to-refresh path) are skipped here.
     */
    val deferredRefresher: DeferredRefreshHost get() = pagedGrid

    /**
     * True while the app is offline (manual toggle or auto network loss): the
     * grid auto-switches to the downloaded-only local source and the
     * Downloaded chip renders pinned on — the library's share of the "auto
     * filter for downloaded stuff" the offline home already applies. The
     * user's real filters are never mutated, so going back online restores
     * them untouched.
     */
    val offlineAutoFilter: kotlinx.coroutines.flow.StateFlow<Boolean> = stateIn(
        initial = false,
        flow = offlineModeManager.offlineMode.map { it != OfflineMode.ONLINE },
    )

    init {
        loadFolders()
        filterDimensions.load()
        loadViewMode()
        loadLayoutPrefs()
        loadResetConfirmPref()
    }

    /**
     * Section-mode entry point: called once from [LibraryScreen] when opened via
     * [Route.LibrarySection]. Scopes the paged query to the section's library,
     * pre-applies the section's sort / media-type filter, hides the folder chips
     * (the section is already scoped), and skips the folder fetch.
     */
    private fun configureSection(ctx: LibrarySectionContext) {
        if (_browserState.value.sectionContext == ctx) return
        userTouchedViewMode = false
        _browserState.set(LibraryBrowserReducer.configureSection(_browserState.value, ctx))
        // The genre/tag strip binds off the section's name (TMDB genre table
        // / Seerr keyword search resolve it inside the holder); a section
        // without either unbinds.
        val genre = ctx.genre
        val tag = ctx.tag
        when {
            !genre.isNullOrBlank() -> moreFrom.bind(SeerrMoreFromFeed.Genre(genre))
            !tag.isNullOrBlank() -> moreFrom.bind(SeerrMoreFromFeed.Tag(tag))
            else -> moreFrom.unbind()
        }
    }

    /**
     * Resets all section-mode state so the Library tab renders its default
     * browsing view. Called when the tab entry ([Route.Library]) is shown after a
     * section deep-link, because the VM is shared across both entries (see the
     * note on [browserState]). Idempotent: a no-op when not in section mode,
     * so repeated recompositions are safe.
     */
    private fun clearSectionMode() {
        userTouchedViewMode = false
        _browserState.set(LibraryBrowserReducer.clearSectionMode(_browserState.value))
        moreFrom.unbind()
    }

    private fun loadLayoutPrefs() {
        launch {
            libraryStore.library
                .map { it.libraryPosterSize to it.libraryGroupBy }
                .distinctUntilChanged()
                .collect { (posterSize, groupBy) ->
                    _browserState.set(_browserState.value.copy(posterSize = posterSize, groupBy = groupBy))
                }
        }
    }

    private fun loadResetConfirmPref() {
        launch {
            libraryStore.library
                .map { it.confirmLibraryReset }
                .distinctUntilChanged()
                .collect { _confirmResetEnabled.set(it) }
        }
    }

    private fun loadViewMode() {
        // Re-derive the view mode whenever the persisted view-mode prefs or the
        // selected folder change, via the reducer's single precedence rule:
        // per-folder override > collectionType default (defaultViewMode) > global.
        //
        // This makes the layout server-driven by default — a music library shows
        // as a list, a movies library as a poster grid — while still letting the
        // user override per-folder via the toolbar toggle.
        launch {
            combine(
                libraryStore.library
                    .map { ViewModePrefs(it.libraryViewMode, it.libraryViewModes) }
                    .distinctUntilChanged(),
                _browserState.flow.map { it.folder }.distinctUntilChanged(),
            ) { viewModePrefs, folder ->
                val perLibrary = folder?.id?.let { id ->
                    viewModePrefs.libraryViewModes[id]?.let { modeName ->
                        runCatching { LibraryViewMode.valueOf(modeName) }.getOrNull()
                    }
                }
                LibraryBrowserReducer.resolveViewMode(
                    current = _browserState.value,
                    perFolderOverride = perLibrary,
                    globalDefault = viewModePrefs.libraryViewMode,
                )
            }.collect { mode ->
                // Don't clobber an explicit user choice. A view-mode tap writes
                // the store asynchronously; that store re-emission lands here and
                // would otherwise snap the grid back to the stale/derived value
                // (the "changes then switches back" bug). The flag is cleared on
                // folder/section change so each folder still loads its saved mode.
                if (!userTouchedViewMode) {
                    _browserState.set(_browserState.value.copy(viewMode = mode))
                }
            }
        }
    }

    private fun setViewMode(mode: LibraryViewMode) {
        userTouchedViewMode = true
        _browserState.set(LibraryBrowserReducer.setViewMode(_browserState.value, mode))
        launch {
            libraryStore.setLibraryViewMode(mode)
            val state = _browserState.value
            // Only persist a per-folder override for a real folder — a section's
            // synthetic parentId must never be written as a library key.
            if (LibraryBrowserReducer.shouldPersistPerFolder(state)) {
                libraryStore.setLibraryViewMode(state.folder!!.id, mode.name)
            }
        }
    }

    private fun loadFolders(force: Boolean = false) {
        folderFetch.launchIn(scope) {
            _loadPhase.set(LibraryLoadPhase.Loading)
            libraryFeed.getLibraryFolders(force = force)
                .onSuccess { folders ->
                    _folders.set(folders)
                    // Success is terminal: Ready clears any Failed phase, the
                    // same way the former `_error.set(null)` did.
                    _loadPhase.set(LibraryLoadPhase.Ready)
                }
                .onFailure { error ->
                    // The preserved conditional: a failure only becomes the
                    // Failed (error-screen) phase when there is nothing to
                    // browse. With folders already loaded the failure is
                    // non-blocking — the phase returns to Ready and the stale
                    // folders stay up (the screen shows ErrorScreen only when
                    // there are also zero items). This stops a single failed
                    // fetch — e.g. a transient 403 — from making the app unusable.
                    if (_folders.value.isEmpty()) {
                        _loadPhase.set(
                            LibraryLoadPhase.Failed(UserErrorMessages.resolve(error, "${error::class.simpleName}")),
                        )
                    } else {
                        _loadPhase.set(LibraryLoadPhase.Ready)
                    }
                }
            // No trailing "not loading" write: every terminal arm above lands
            // a non-Loading phase (the former `_isLoading.set(false)` tail
            // existed only because the flag was separate from the outcome).
        }
    }

    private fun selectFolder(folder: LibraryFolder?) {
        userTouchedViewMode = false
        val prefs = libraryStore.library.value
        // Decode saved filters/sort for the folder (or fall back to defaults).
        var newFilters = LibraryFilters()
        if (folder != null) {
            val savedOrder = prefs.defaultLibrarySortOrders[folder.id]
            val savedFiltersJson = prefs.libraryFilters[folder.id]
            if (savedFiltersJson != null) {
                try {
                    newFilters = FilterCodec.decodeFromString<LibraryFilters>(savedFiltersJson)
                } catch (_: Exception) {
                    newFilters = LibraryFilters()
                }
            } else if (savedOrder != null) {
                val option = SortOption.entries.find { it.name == savedOrder || it.apiValue == savedOrder } ?: SortOption.YEAR_DESC
                newFilters = LibraryFilters(sortBy = option)
            }
        }
        // Single view-mode precedence rule via the reducer — fixes the old
        // divergence where this sync path omitted the collectionType default.
        val perFolderOverride = folder?.id?.let { id ->
            prefs.libraryViewModes[id]?.let { modeName ->
                runCatching { LibraryViewMode.valueOf(modeName) }.getOrNull()
            }
        }
        _browserState.set(
            LibraryBrowserReducer.selectFolder(
                current = _browserState.value,
                folder = folder,
                filters = newFilters,
                perFolderOverride = perFolderOverride,
                globalDefault = prefs.libraryViewMode,
            )
        )
    }

    private fun updateFilters(newFilters: LibraryFilters) {
        _browserState.set(LibraryBrowserReducer.updateFilters(_browserState.value, newFilters))
        // Skip persistence for a synthetic section folder: its id is a section
        // parentId and persisting there would leak section state into the user's
        // real per-library filter overrides. The reducer owns that gate.
        val state = _browserState.value
        if (LibraryBrowserReducer.shouldPersistPerFolder(state)) {
            val folderId = state.folder!!.id
            launch {
                libraryStore.setDefaultLibrarySortOrder(folderId, newFilters.sortBy.name)
                libraryStore.setLibraryFilters(folderId, FilterCodec.encodeToString(newFilters))
            }
        }
    }

    /**
     * Entry point for the top-bar Reset pill. Shows the confirmation dialog while
     * the user hasn't opted out; otherwise resets immediately so the pill stays a
     * one-tap action for users who dismissed the confirmation.
     */
    private fun onResetClick() {
        if (_confirmResetEnabled.value) {
            _resetDialogVisible.set(true)
        } else {
            resetToDefault()
        }
    }

    /**
     * Confirmed reset-all. Optionally persists "don't show again" so future
     * reset taps skip the dialog and reset immediately.
     */
    private fun confirmResetAll(dontShowAgain: Boolean) {
        _resetDialogVisible.set(false)
        if (dontShowAgain) {
            launch {
                libraryStore.setConfirmLibraryReset(false)
                _confirmResetEnabled.set(false)
            }
        }
        resetToDefault()
    }

    /**
     * Resets the whole library screen to defaults: clears all filters, returns to
     * the "All" folder chip, restores the default view mode, resets poster size
     * and grouping, and persists the reset so it survives navigation. Any stale
     * per-folder saved filters for the currently selected folder are overwritten
     * with the defaults so re-selecting the folder shows a clean slate.
     *
     * In section mode ("See All" deep-link) the Reset pill is hidden from the
     * UI, but this method stays defensive: the reducer tears down the section
     * context so the synthetic folder/title can't linger, and the returned
     * `realFolderIdToClean` (captured *before* the clear, not the post-clear
     * state) gates per-folder persistence — the section's parentId must never be
     * written as a real library's saved filters.
     */
    private fun resetToDefault() {
        userTouchedViewMode = false
        val globalDefault = libraryStore.library.value.libraryViewMode
        val result = LibraryBrowserReducer.resetToDefault(_browserState.value, globalDefault)
        _browserState.set(result.state)
        launch {
            result.realFolderIdToClean?.let { folderId ->
                libraryStore.setLibraryFilters(folderId, FilterCodec.encodeToString(LibraryFilters()))
                libraryStore.setDefaultLibrarySortOrder(folderId, SortOption.YEAR_DESC.name)
            }
            libraryStore.setLibraryPosterSize(result.state.posterSize)
            libraryStore.setLibraryGroupBy(result.state.groupBy)
        }
    }

    private fun refresh() {
        launch {
            // Manual refresh bypasses the caches for the queries this screen
            // shows (folders + genres); tags are an uncached passthrough.
            // The folder fetch itself rides the cancel-and-replace slot
            // ([folderFetch]), so two back-to-back refreshes serialize: the
            // newer fetch supersedes the older in-flight one instead of
            // interleaving with it.
            loadFolders(force = true)
            filterDimensions.load(force = true)
            // Bump the pager generation (the host restarts the flatMapLatest
            // pager fresh), which avoids the duplicate-key crash that occurs
            // when pagedItems.refresh() is called concurrently on a cachedIn
            // flow.
            pagedGrid.refresh()
        }
    }

    fun getImageUrl(itemId: String): String =
        imageUrlProvider.getImageUrl(itemId)

    fun getBackdropUrl(itemId: String): String =
        imageUrlProvider.getBackdropUrl(itemId)
}

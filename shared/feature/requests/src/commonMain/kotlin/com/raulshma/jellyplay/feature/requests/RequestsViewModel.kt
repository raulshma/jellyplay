package com.raulshma.jellyplay.feature.requests

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.State
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.Snapshot
import com.raulshma.jellyplay.core.concurrency.mapConcurrent
import com.raulshma.jellyplay.core.data.repository.ArrRepository
import com.raulshma.jellyplay.core.data.repository.SeerrIssueTracker
import com.raulshma.jellyplay.core.data.repository.SeerrRepository
import com.raulshma.jellyplay.core.data.repository.SeerrRequestSupport
import com.raulshma.jellyplay.core.data.seerr.ArrDownloadHistoryReader
import com.raulshma.jellyplay.core.data.seerr.SeerrIssueStateHolder
import com.raulshma.jellyplay.core.data.seerr.SeerrProcessingBoardLoader
import com.raulshma.jellyplay.core.data.seerr.SeerrProcessingQuery
import com.raulshma.jellyplay.core.data.seerr.SeerrProcessingRow
import com.raulshma.jellyplay.core.data.seerr.SeerrRequestApprover
import com.raulshma.jellyplay.core.data.seerr.SeerrRequestDelegate
import com.raulshma.jellyplay.core.model.SelectionState
import com.raulshma.jellyplay.core.model.arr.ArrDownloadSummary
import com.raulshma.jellyplay.core.model.arr.ArrQueueItem
import com.raulshma.jellyplay.core.model.arr.ArrServiceKind
import com.raulshma.jellyplay.core.model.seerr.IssueThread
import com.raulshma.jellyplay.core.model.seerr.SeerrApproveOptions
import com.raulshma.jellyplay.core.model.seerr.SeerrCurrentUser
import com.raulshma.jellyplay.core.model.seerr.SeerrIssue
import com.raulshma.jellyplay.core.model.seerr.SeerrMediaKind
import com.raulshma.jellyplay.core.model.seerr.SeerrRequestFilter
import com.raulshma.jellyplay.core.model.seerr.SeerrRequestItem
import com.raulshma.jellyplay.core.model.seerr.SeerrRequestSort
import com.raulshma.jellyplay.core.model.seerr.kind
import com.raulshma.jellyplay.core.model.seerr.pick
import com.raulshma.jellyplay.core.ui.viewmodel.JellyPlayViewModel
import com.raulshma.jellyplay.core.ui.viewmodel.IdEnricher
import com.raulshma.jellyplay.core.ui.viewmodel.PageAppender
import com.raulshma.jellyplay.core.ui.viewmodel.loadInto
import com.raulshma.jellyplay.core.ui.viewmodel.runBusyAction
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Semaphore

data class RequestMediaInfo(
    val title: String?,
    val posterUrl: String?,
    val overview: String?,
    val year: Int?,
)

/**
 * The main list's load status as ONE slot beside the lists themselves
 * (status-slot phase: the four lists, the pager totals and the enrichment
 * maps are shared orthogonal state, so no payload rides here — the former
 * `isLoading`/`error` pair, whose render precedence every site re-derived).
 *
 * [Loading] is a load in flight over an empty list, [Refreshing] one over
 * rows already on screen (the rows stay; the pull indicator raises),
 * [Ready] settled, and [Failed] settled with the filtered/board read's
 * failure. A [Failed] over live rows is deliberately representable and
 * renders as the rows (the former silent failure over content — surfacing
 * it is a separate declared fix); over an empty list it is the error rung.
 * A failure whose exception carries NO message mints no [Failed] — the
 * former `error = null` fell through to the empty/rows face, so a
 * null-message failure settles [Ready] (see [listPhase]'s fold, which
 * reads a message-less [Failed] the same way).
 *
 * The section loaders settle this slot [Ready] on either outcome: an
 * issues/history failure rides its own section phase (`IssuesPhase.Failed`
 * / `HistoryPhase.Failed`), so switching sections cannot resurrect it on
 * the filtered list.
 */
@Immutable
sealed interface RequestsLoadPhase {
    /** A load is in flight over an empty list — the full-screen spinner rung. */
    data object Loading : RequestsLoadPhase

    /** A reload is in flight over rows on screen — the rows stay, the pull indicator raises. */
    data object Refreshing : RequestsLoadPhase

    /** The last load settled — the lists render (an empty showing list is the empty rung). */
    data object Ready : RequestsLoadPhase

    /** The filtered/board load failed; [message] rides here until the next load's start replaces it. */
    data class Failed(val message: String?) : RequestsLoadPhase
}

@Immutable
data class RequestsUiState(
    val requests: List<SeerrRequestItem> = emptyList(),
    val loadPhase: RequestsLoadPhase = RequestsLoadPhase.Ready,
    val currentPage: Int = 1,
    val totalPages: Int = 1,
    val totalResults: Int = 0,
    val pageSize: Int = 10,
    val filter: SeerrRequestFilter = SeerrRequestFilter.PENDING,
    val sort: SeerrRequestSort = SeerrRequestSort.ADDED,
    val sortDirection: RequestsSortDirection = RequestsSortDirection.DESC,
    val mediaType: String? = null,
    val showMyRequestsOnly: Boolean = false,
    /** Free-text search term forwarded to the Seerr `search` query param. */
    val searchQuery: String = "",
    val actionInProgress: Boolean = false,
    /**
     * Selection-mode state for bulk approve/decline. The ids are only
     * meaningful against the CURRENT [requests] list: filter writes clear
     * the selection ([withFilterState], visible-set axes only) and the bulk
     * dispatch re-resolves ([liveSelectedIds]) — a stale id can neither
     * inflate the count bar nor reach the server.
     */
    val selection: SelectionState<Int> = SelectionState(),
    val actionError: String? = null,
    /** The moderation section showing; null is the request list under [filter]. */
    val section: RequestsSection? = null,
    /** The Issues section's rows, or its read's failure. */
    val issues: IssuesPhase = IssuesPhase.Ready(),
    /** The History section's window, or its read's failure. */
    val history: HistoryPhase = HistoryPhase.Ready(),
    /** Moderation marks for the request rows on screen, by request id ([RequestNote]). */
    val notes: Map<Int, RequestNote> = emptyMap(),
    /** The approve-with-options sheet's slot. */
    val approveOptions: ApproveOptionsSlot = ApproveOptionsSlot.Closed,
) {
    /** Selection reads, delegated from the shared [SelectionState] algebra. */
    val selectedRequestIds: Set<Int>
        get() = selection.ids

    val selectionMode: Boolean
        get() = selection.active

    /** True while any list load is in flight — the one-load-at-a-time guard's read (the loaders and the pager). */
    val loadInFlight: Boolean
        get() = loadPhase is RequestsLoadPhase.Loading || loadPhase is RequestsLoadPhase.Refreshing

    /** The filter-axis fields, bundled for hand-off to [RequestsFilterBar]. */
    val filters: RequestsFilterState
        get() = RequestsFilterState(
            filter = filter,
            mediaType = mediaType,
            sort = sort,
            sortDirection = sortDirection,
            showMyRequestsOnly = showMyRequestsOnly,
            searchQuery = searchQuery,
        )
}

/**
 * The bulk selection re-resolved against the CURRENTLY rendered
 * [RequestsUiState.requests] — the dispatch-time half of the declared
 * "bulk approve can no longer approve invisible requests" fix. Filter
 * writes clear the selection up front ([withFilterState]), but a list
 * refresh that drops a selected row WITHOUT any filter write (the poll /
 * pull-to-refresh / post-action reloads replace [RequestsUiState.requests]
 * wholesale) can still drift ids stale between pick and dispatch; this
 * fold drops the misses, preserving the selection's tap order so a
 * fully-live selection fans out exactly as before. Pure, so the rule is
 * pinnable without the VM.
 */
internal fun RequestsUiState.liveSelectedIds(): List<Int> {
    if (selectedRequestIds.isEmpty()) return emptyList()
    val listed = requests.mapTo(HashSet()) { it.id }
    return selectedRequestIds.filter { it in listed }
}

@OptIn(FlowPreview::class)
class RequestsViewModel(
    private val seerrRepository: SeerrRepository,
    private val arrRepository: ArrRepository,
    private val issueTracker: SeerrIssueTracker,
    private val requestSupport: SeerrRequestSupport,
    private val requestDelegate: SeerrRequestDelegate,
    private val requestApprover: SeerrRequestApprover,
    private val boardLoader: SeerrProcessingBoardLoader,
    private val historyReader: ArrDownloadHistoryReader,
) : JellyPlayViewModel() {

    private val _state = composeState(RequestsUiState())
    val state: State<RequestsUiState> = _state.asState()

    /**
     * The issue thread — one open at a time (null = closed). Constructed over
     * this VM's scope, not Koin's (the [com.raulshma.jellyplay.core.data.seerr.SeerrRequestStateHolder]
     * shape); a comment or a status change reloads the list it was opened from.
     */
    private val issueHolder = SeerrIssueStateHolder(scope, issueTracker) { loadRequests(refresh = true) }

    /** The open issue thread; null while none is showing. */
    val issueThread: StateFlow<IssueThread?> = issueHolder.thread

    /** The board halves as last read — what the Processing and Coming Soon pages slice. */
    private var processingRows: List<SeerrProcessingRow> = emptyList()
    private var comingSoonRows: List<SeerrProcessingRow> = emptyList()

    // The hot enrichment maps live OUTSIDE the ui state (the
    // DownloadsViewModel split): one settled fetch per id used to copy the
    // whole-screen ui state per network-paced completion — N sequential
    // emissions = N whole-screen recompositions during load. Rows now read
    // their moving values from these flows; the ui state carries only the
    // structural list.
    private val _mediaInfo = MutableStateFlow<Map<Int, RequestMediaInfo>>(emptyMap())
    val mediaInfo: StateFlow<Map<Int, RequestMediaInfo>> = _mediaInfo.asStateFlow()
    /** Direct *arr download progress, keyed by Seerr request `media.tmdbId`. Empty when no *arr server is configured. */
    private val _downloadProgress = MutableStateFlow<Map<Int, ArrDownloadSummary>>(emptyMap())
    val downloadProgress: StateFlow<Map<Int, ArrDownloadSummary>> = _downloadProgress.asStateFlow()
    /** Full queue items (for management actions), keyed by tmdbId. */
    private val _queueItems = MutableStateFlow<Map<Int, ArrQueueItem>>(emptyMap())
    val queueItems: StateFlow<Map<Int, ArrQueueItem>> = _queueItems.asStateFlow()

    /**
     * Per-request slice of [mediaInfo] — map lookup + `distinctUntilChanged`
     * (the [PhotoFolderChildUrlsStore.childUrlsFor] fold): each row collects
     * only its own slice, so an enrichment merge — which produces a new Map
     * reference — invalidates only the one row whose info changed, not the
     * whole screen body re-collecting the map at its root.
     */
    fun mediaInfoFor(tmdbId: Int): Flow<RequestMediaInfo?> =
        mediaInfo.map { it[tmdbId] }.distinctUntilChanged()

    /** Per-request slice of [downloadProgress] — same rationale as [mediaInfoFor]. */
    fun downloadProgressFor(tmdbId: Int): Flow<ArrDownloadSummary?> =
        downloadProgress.map { it[tmdbId] }.distinctUntilChanged()

    /** Shared permit bound for both enrichment fan-outs (the former enrichEach semaphore). */
    private val fanOutSemaphore = Semaphore(4)

    /**
     * Media-details enrichment: one fetch per distinct (tmdbId, kind) pair.
     * The kind is the model-level [SeerrRequestItem.kind] (the wire `type`
     * parsed once in core/model, case-insensitively).
     */
    private val mediaEnricher = IdEnricher<Pair<Int, SeerrMediaKind>, RequestMediaInfo>(
        scope = scope,
        semaphore = fanOutSemaphore,
        fetch = { (tmdbId, kind) ->
            // The movie/TV fetch fork reads the model's [SeerrMediaKind.pick]
            // — UNKNOWN rides the tv leg, exactly like the former
            // `if (isMovie) … else …`.
            kind.pick(
                movie = {
                    seerrRepository.getMovieDetails(tmdbId).getOrNull()?.let {
                        RequestMediaInfo(
                            title = it.title,
                            posterUrl = it.posterUrl,
                            overview = it.overview,
                            year = it.releaseDate?.take(4)?.toIntOrNull(),
                        )
                    }
                },
                tv = {
                    seerrRepository.getTvDetails(tmdbId).getOrNull()?.let {
                        RequestMediaInfo(
                            title = it.name,
                            posterUrl = it.posterUrl,
                            overview = it.overview,
                            year = it.firstAirDate?.take(4)?.toIntOrNull(),
                        )
                    }
                },
            )
        },
        merge = { (tmdbId, _), info ->
            _mediaInfo.update { it + (tmdbId to info) }
        },
    )

    /** Direct *arr download-progress + queue-row enrichment, keyed by tmdbId. */
    private val downloadEnricher = IdEnricher<Int, ArrQueueItem>(
        scope = scope,
        semaphore = fanOutSemaphore,
        fetch = { tmdbId -> arrRepository.getQueueForTmdb(tmdbId) },
        merge = { tmdbId, item ->
            _downloadProgress.update {
                it + (
                    tmdbId to ArrDownloadSummary(
                        status = item.status,
                        percent = item.percent,
                        sizeLeft = item.sizeLeft,
                        timeLeft = item.timeLeft,
                    )
                    )
            }
            _queueItems.update { it + (tmdbId to item) }
        },
    )

    // Eagerly shared (not `WhileSubscribed`): [loadRequests] reads it via
    // `.value` without holding a collector (under `WhileSubscribed` the
    // upstream flow would never start) and no
    // screen collects it — under `WhileSubscribed` the value would stay
    // `null` forever and "My Requests" would never filter.
    val currentUser: StateFlow<SeerrCurrentUser?> = seerrRepository.currentUser
        .stateIn(scope, SharingStarted.Eagerly, null)

    /**
     * The moderation gate, derived from the shared [currentUser] flow — the
     * same `canManageRequests == true` map the repository's retired
     * `isAdmin()` lens carried (folded onto `preferences`/`currentUser` with
     * the rest of the preference lenses).
     */
    val isAdmin: StateFlow<Boolean> = seerrRepository.currentUser
        .map { it?.canManageRequests == true }
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), false)

    val pendingRequestCount: StateFlow<Int> = seerrRepository.pendingRequestCount
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), 0)

    init {
        // The repository's background poll is NOT started here anymore: the
        // requests screen binds it to visibility via
        // [startBackgroundPolling]/[stopBackgroundPolling] (the refresh cycle
        // module's binding discipline), so a back-stacked Requests screen no
        // longer keeps the shared loop alive — the VM-lifetime pair this init
        // used to run (start here, stop in onCleared) retained the poll
        // across the whole back-stack stay.
        launch {
            seerrRepository.getRequestCount().onSuccess { count ->
                if (count.pending == 0 && _state.value.filter == SeerrRequestFilter.PENDING) {
                    // Reset path: nothing pending → land on ALL (same write
                    // algebra as the setters; page is still at 1 pre-first-load).
                    _state.value = _state.value.withFilterState { it.withFilter(SeerrRequestFilter.ALL) }
                }
            }
            loadRequests(refresh = true)
        }
        // Debounced search: re-runs the query 400ms after the user stops typing,
        // so each keystroke doesn't hit the Seerr API.
        launch {
            snapshotFlow { _state.value.searchQuery }
                .distinctUntilChanged()
                .debounce(400)
                .collect { loadRequests(refresh = true) }
        }
    }

    /**
     * Starts the repository's shared background poll (the pending-count badge
     * and current-user freshness loop) — the requests screen's
     * LifecycleStartEffect calls this on STARTED. The loop's cadence and its
     * own gates (fast/slow collector cadence, offline skip) live in
     * [SeerrRepository.startPolling]; the repository refcounts starters, so
     * this pairing is per binding.
     */
    fun startBackgroundPolling() {
        seerrRepository.startPolling()
    }

    /** The binding's stop half — see [startBackgroundPolling]. */
    fun stopBackgroundPolling() {
        seerrRepository.stopPolling()
    }

    /**
     * Reads the list showing — one of four loaders, by [source]: the request
     * list under its filter (server-paged), the Processing board (either
     * half), the issue list (server-paged) or the history window. One list
     * load runs at a time behind [RequestsUiState.loadInFlight].
     */
    fun loadRequests(refresh: Boolean = false) {
        when (_state.value.source()) {
            RequestsSource.FILTERED -> loadFiltered(refresh)
            RequestsSource.PROCESSING, RequestsSource.COMING_SOON -> loadBoard()
            RequestsSource.ISSUES -> loadIssues(refresh)
            RequestsSource.HISTORY -> loadHistory()
        }
    }

    /**
     * Whether a read asked for under [key] still answers the screen.
     *
     * DECLARED FIX: a read that lands after the selection moved is discarded
     * and the CURRENT selection reloaded. The loading guard drops the load a
     * chip, tab or page change asks for while another is in flight, and the
     * in-flight one used to land regardless — the previous selection's rows
     * sat under the new chip until the next refresh, and on a moderation tab
     * they would have stayed for good. A stale landing now settles its own
     * phase and replays the dropped load the way it was asked: a chip, tab or
     * filter write refreshes, a page turn reads the page it landed on. The
     * guard still dedups a load already running for the selection showing.
     */
    private fun settle(key: RequestsReadKey): Boolean {
        val showing = _state.value.readKey()
        if (showing == key) return true
        // The stale path settles the phase — but a standing Failed is
        // preserved (the former settle-never-touched-error shape: only the
        // replayed load's start replaces it), not discarded to Ready.
        updateState {
            if (it.loadPhase is RequestsLoadPhase.Failed) it
            else it.copy(loadPhase = RequestsLoadPhase.Ready)
        }
        loadRequests(refresh = showing.copy(page = key.page) != key)
        return false
    }

    /**
     * The phase a load start enters: [RequestsLoadPhase.Loading] over an
     * empty showing list (the spinner rung), [RequestsLoadPhase.Refreshing]
     * over rows already on screen (the rows stay under the reload) — the
     * fold every render site used to re-derive from the loading flag and
     * the row count, decided once at the start arm.
     */
    private fun RequestsUiState.startLoadPhase(): RequestsLoadPhase =
        if (rowCount() == 0) RequestsLoadPhase.Loading else RequestsLoadPhase.Refreshing

    /**
     * The request list under its filter — server-paged. A refresh lands on
     * page 1: it always showed page 1's rows (`skip = 0`), and the pager used
     * to keep the page it was left on.
     */
    private fun loadFiltered(refresh: Boolean) {
        launch {
            val s = _state.value
            if (s.loadInFlight) return@launch
            val requestedBy = if (s.showMyRequestsOnly) currentUser.value?.id else null
            val page = if (refresh) 1 else s.currentPage
            val skip = if (refresh) 0 else PageAppender.skipForPage(page, s.pageSize)
            // Keyed on the page being read, not the one showing: a refresh
            // lands the pager on 1 before this read returns.
            val key = s.readKey().copy(page = page)

            loadInto(
                start = { _state.value = s.copy(loadPhase = s.startLoadPhase(), currentPage = page) },
                fetch = {
                    seerrRepository.getRequests(
                        take = s.pageSize,
                        skip = skip,
                        filter = s.filter.value,
                        sort = s.sort.value,
                        sortDirection = s.sortDirection.value,
                        requestedBy = requestedBy,
                        mediaType = s.mediaType,
                        search = s.searchQuery.takeIf { it.isNotBlank() },
                    )
                },
                onSuccess = { loaded ->
                    if (settle(key)) {
                        _state.value = _state.value.copy(
                            requests = loaded.items,
                            totalResults = loaded.totalResults,
                            totalPages = loaded.totalPages,
                            loadPhase = RequestsLoadPhase.Ready,
                            notes = emptyMap(),
                        )
                        enrichRequests(loaded.items)
                        // Direct *arr download progress (no-op when no server is configured).
                        enrichDownloadProgress(loaded.items)
                        markOrphans(loaded.items, key)
                    }
                },
                onFailure = {
                    if (settle(key)) {
                        _state.value = _state.value.copy(
                            // A null-message failure mints no Failed — the
                            // former `error = null` fell through to the
                            // empty/rows face (Ready over whatever rows the
                            // list already holds).
                            loadPhase = it.message?.let { message -> RequestsLoadPhase.Failed(message) }
                                ?: RequestsLoadPhase.Ready,
                        )
                    }
                },
            )
        }
    }

    /**
     * The Processing board: one Seerr `processing` read split into Processing
     * and Coming Soon, both halves cached here and paged in memory. Every
     * entry into either half and every refresh re-reads it — and keeps the
     * page showing, since the page is sliced after the read. The list's
     * search, sort, media type and "mine" axes ride the read.
     */
    private fun loadBoard() {
        launch {
            val s = _state.value
            if (s.loadInFlight) return@launch
            val key = s.readKey()
            _state.value = s.copy(loadPhase = s.startLoadPhase())
            boardLoader.load(
                SeerrProcessingQuery(
                    requestedBy = if (s.showMyRequestsOnly) currentUser.value?.id else null,
                    mediaType = s.mediaType,
                    search = s.searchQuery.takeIf { it.isNotBlank() },
                    sort = s.sort.value,
                    sortDirection = s.sortDirection.value,
                ),
            ).onSuccess { board ->
                if (!settle(key)) return@onSuccess
                processingRows = board.processing
                comingSoonRows = board.comingSoon
                updateState { it.copy(loadPhase = RequestsLoadPhase.Ready) }
                projectBoardPage()
            }.onFailure {
                if (!settle(key)) return@onFailure
                // Null message: no Failed minted (the former `error = null`
                // fall-through to the empty/rows face) — Ready.
                _state.value = _state.value.copy(
                    loadPhase = it.message?.let { message -> RequestsLoadPhase.Failed(message) }
                        ?: RequestsLoadPhase.Ready,
                )
            }
        }
    }

    /** Re-slices the cached board half for the page showing — what every board landing and page turn renders. */
    private fun projectBoardPage() {
        updateState { s ->
            val comingSoon = s.source() == RequestsSource.COMING_SOON
            val rows = if (comingSoon) comingSoonRows else processingRows
            val page = s.currentPage.coerceIn(1, pageCount(rows.size, s.pageSize))
            val slice = rows.pageAt(page, s.pageSize)
            s.copy(
                currentPage = page,
                requests = slice.map { it.request },
                notes = if (comingSoon) slice.releaseNotes() else emptyMap(),
                totalResults = rows.size,
                totalPages = pageCount(rows.size, s.pageSize),
            )
        }
        enrichRequests(_state.value.requests)
        enrichDownloadProgress(_state.value.requests)
    }

    /** The issue list — server-paged; a refresh starts over at page 1. */
    private fun loadIssues(refresh: Boolean) {
        // An account known to lack the view-issues permission never reads the
        // endpoint (the tab hides for it too); an unknown account reads as today.
        if (currentUser.value?.canViewIssues == false) return
        launch {
            val s = _state.value
            if (s.loadInFlight) return@launch
            val section = s.section as? RequestsSection.Issues ?: return@launch
            val page = if (refresh) 1 else s.currentPage
            val key = s.readKey().copy(page = page)
            _state.value = s.copy(loadPhase = s.startLoadPhase(), currentPage = page)
            issueTracker.getIssues(
                take = s.pageSize,
                skip = PageAppender.skipForPage(page, s.pageSize),
                filter = if (section.open) ISSUE_FILTER_OPEN else ISSUE_FILTER_RESOLVED,
                sort = SeerrRequestSort.ADDED.value,
            ).onSuccess { loaded ->
                if (!settle(key)) return@onSuccess
                _state.value = _state.value.copy(
                    loadPhase = RequestsLoadPhase.Ready,
                    issues = IssuesPhase.Ready(loaded.items),
                    totalResults = loaded.totalResults,
                    totalPages = maxOf(1, loaded.totalPages),
                )
                enrichIssues(loaded.items)
            }.onFailure {
                if (!settle(key)) return@onFailure
                // The failure rides the section phase; the main slot settles
                // Ready (see [RequestsLoadPhase]) so it cannot resurrect on
                // the filtered list after a section switch.
                _state.value = _state.value.copy(
                    loadPhase = RequestsLoadPhase.Ready,
                    issues = IssuesPhase.Failed(it.message ?: ISSUES_LOAD_FAILED),
                )
            }
        }
    }

    /** The history window — read whole and paged in memory, so a refresh keeps the page showing. */
    private fun loadHistory() {
        launch {
            val s = _state.value
            if (s.loadInFlight) return@launch
            val key = s.readKey()
            _state.value = s.copy(loadPhase = s.startLoadPhase())
            historyReader.load().onSuccess { rows ->
                if (!settle(key)) return@onSuccess
                val pages = pageCount(rows.size, s.pageSize)
                _state.value = _state.value.copy(
                    loadPhase = RequestsLoadPhase.Ready,
                    history = HistoryPhase.Ready(rows),
                    totalResults = rows.size,
                    totalPages = pages,
                    currentPage = s.currentPage.coerceIn(1, pages),
                )
            }.onFailure {
                if (!settle(key)) return@onFailure
                _state.value = _state.value.copy(
                    loadPhase = RequestsLoadPhase.Ready,
                    history = HistoryPhase.Failed(it.message ?: HISTORY_LOAD_FAILED),
                )
            }
        }
    }

    /**
     * The orphaned mark for the rows of a filtered list (the split lists
     * leave orphaned rows out instead): approved past the grace period and
     * missing from every *arr instance. Best-effort — nothing is marked
     * while no *arr instance is configured or one cannot answer — and
     * dropped when the selection moved while it was looked up.
     */
    private fun markOrphans(items: List<SeerrRequestItem>, key: RequestsReadKey) {
        if (items.isEmpty()) return
        launch {
            val orphaned = boardLoader.orphanedIds(items)
            if (orphaned.isEmpty() || _state.value.readKey() != key) return@launch
            updateState { it.copy(notes = it.notes + orphaned.associateWith { RequestNote.Orphaned }) }
        }
    }

    /** Per-request media-details enrichment; rides the shared [mediaEnricher]. */
    private fun enrichRequests(requests: List<SeerrRequestItem>) {
        // tmdb ids collide across the movie/tv namespaces (movie 603 ≠ tv 603),
        // so the fan-out key is the (tmdbId, kind) pair — one fetch per
        // distinct pair, each hitting its OWN endpoint. mediaInfo stays
        // tmdbId-keyed (the read side's shape), so same-id-different-type
        // requests still overwrite one another on the write — the pre-fold
        // behaviour, now at least fed by both correct fetches.
        val distinctPairs = requests
            .map { it.media.tmdbId to it.kind }
            .distinct()
        mediaEnricher.enrich(
            ids = distinctPairs,
            skip = { (tmdbId, _) -> tmdbId in _mediaInfo.value },
        )
    }

    /** Media-details enrichment for issue rows — the request rows' fan-out, keyed by (tmdbId, kind). */
    private fun enrichIssues(items: List<SeerrIssue>) {
        val pairs = items.mapNotNull { issue ->
            val media = issue.media ?: return@mapNotNull null
            media.tmdbId.takeIf { it > 0 }?.let { it to SeerrMediaKind.fromWire(media.mediaType) }
        }.distinct()
        mediaEnricher.enrich(
            ids = pairs,
            skip = { (tmdbId, _) -> tmdbId in _mediaInfo.value },
        )
    }

    /**
     * Atomic read-modify-write of the ui state: the whole [transform] runs in
     * a single mutable snapshot, so two completions interleaving between
     * another writer's read and write both land — the bare
     * `_state.value = _state.value.copy(...)` this replaces silently dropped
     * whichever completion lost that race. [removeQueueItem]'s two-key
     * eviction rides the same path. (The enrichment fan-outs' merges run
     * through [IdEnricher]'s built-in snapshot instead of this helper.)
     */
    private fun updateState(transform: (RequestsUiState) -> RequestsUiState) {
        Snapshot.withMutableSnapshot { _state.value = transform(_state.value) }
    }

    /**
     * Enriches each distinct request tmdbId with its direct *arr download
     * progress + full queue row. With no Radarr/Sonarr server configured
     * (Seerr-discovered or manual — the only gate, ADR-0019) the repository
     * resolves nothing, so every lookup degrades to null. Per-tmdb
     * failures are swallowed (the *arr repository already degrades to null);
     * a missing download simply leaves the maps untouched and the bottom
     * sheet falls back to Seerr's raw `downloadStatus` text.
     */
    private fun enrichDownloadProgress(requests: List<SeerrRequestItem>) {
        val distinctTmdbIds = requests.mapNotNull { it.media.tmdbId.takeIf { id -> id != 0 } }.distinct()
        if (distinctTmdbIds.isEmpty()) return
        downloadEnricher.enrich(ids = distinctTmdbIds)
    }

    /**
     * Removes the *arr queue row for [tmdbId]. When [blocklist] is true the
     * release is added to the *arr blocklist (won't be grabbed again). When
     * [searchAgain] is true a fresh search command is queued after removal —
     * the option mapping, replacement search and queue refresh are the
     * repository's [ArrRepository.deleteQueueRow] deep member (the former
     * hand-copied choreography); this side owns only the requests-screen
     * state: drop the cached enrichment and refresh the list on success.
     */
    fun removeQueueItem(tmdbId: Int, blocklist: Boolean, searchAgain: Boolean) {
        val item = _queueItems.value[tmdbId] ?: return
        launch {
            runBusyAction(
                start = { _state.value = _state.value.copy(actionInProgress = true, actionError = null) },
                action = { arrRepository.deleteQueueRow(item, blocklist, searchAgain) },
                onSuccess = {
                    // Drop the cached progress + item; refresh re-populates if still present.
                    _downloadProgress.update { it - tmdbId }
                    _queueItems.update { it - tmdbId }
                    loadRequests(refresh = true)
                },
                onFailure = { _state.value = _state.value.copy(actionError = it.message) },
                settle = { _state.value = _state.value.copy(actionInProgress = false) },
            )
        }
    }

    /** Queues a fresh search for [tmdbId] without removing anything. */
    fun searchAgainForTmdb(tmdbId: Int, kind: ArrServiceKind) {
        launch {
            runBusyAction(
                start = { _state.value = _state.value.copy(actionInProgress = true, actionError = null) },
                action = { arrRepository.searchForTmdb(tmdbId, kind) },
                onFailure = { _state.value = _state.value.copy(actionError = it.message) },
                settle = { _state.value = _state.value.copy(actionInProgress = false) },
            )
        }
    }

    /**
     * Single write path for the filter axes: applies [transform] through the
     * [RequestsFilterState] algebra (which carries the page-1 reset and — for
     * a visible-set axis change — the selection clear, see
     * [withFilterState]) and — unless [refresh] is suppressed — reloads
     * immediately. [setSearchQuery] passes refresh=false; its reload rides
     * the 400 ms debounce in [init] (the clear itself lands on the write,
     * immediately).
     */
    private fun updateFilters(
        refresh: Boolean = true,
        transform: (RequestsFilterState) -> RequestsFilterState,
    ) {
        _state.value = _state.value.withFilterState(transform)
        if (refresh) loadRequests(refresh = true)
    }

    /**
     * A filter chip always lands on the request list: it leaves whatever
     * section is showing (the sections list no requests under a filter).
     */
    fun setFilter(filter: SeerrRequestFilter) {
        _state.value = _state.value.withSection(null).withFilterState { it.withFilter(filter) }
        loadRequests(refresh = true)
    }

    fun setSort(sort: SeerrRequestSort) = updateFilters { it.withSort(sort) }

    fun toggleSortDirection() = updateFilters { it.withSortDirectionToggled() }

    fun setMediaType(mediaType: String?) = updateFilters { it.withMediaType(mediaType) }

    fun toggleMyRequestsOnly() = updateFilters { it.withMyRequestsOnlyToggled() }

    /**
     * Updates the free-text [query]. The actual request is fired on a
     * 400ms debounce (collected in [init]) so each keystroke doesn't hit the
     * Seerr API. Clears back to page 1.
     */
    fun setSearchQuery(query: String) = updateFilters(refresh = false) { it.withSearchQuery(query) }

    fun clearSearch() {
        if (_state.value.searchQuery.isBlank()) return
        updateFilters { it.withSearchQuery("") }
    }

    // ── Moderation sections ──────────────────────────────────────────────────

    /**
     * Lands on [section] (null = the request list) and reads it: page 1, the
     * bulk selection cleared. Leaving a section for the list reloads the list
     * under the filter it was left on.
     */
    fun showSection(section: RequestsSection?) {
        _state.value = _state.value.withSection(section)
        loadRequests(refresh = true)
    }

    /**
     * Opens the approve-with-options sheet for [request] and reads what it
     * offers: the *arr services for the request's kind and — for a Seerr
     * administrator only — the users a request may be filed under. A read
     * landing after the sheet closed, or moved to another request, is dropped.
     */
    fun openApproveOptions(request: SeerrRequestItem) {
        updateState { it.copy(approveOptions = ApproveOptionsSlot.Loading(request)) }
        launch {
            val services = requestDelegate.fetchServiceDetails(request.type)
            val users = if (currentUser.value?.isAdmin == true) {
                requestSupport.getUsers(USERS_TAKE).getOrDefault(emptyList())
            } else {
                emptyList()
            }
            updateState { state ->
                val loading = state.approveOptions as? ApproveOptionsSlot.Loading
                if (loading?.request?.id != request.id) {
                    state
                } else {
                    state.copy(
                        approveOptions = ApproveOptionsSlot.Ready(
                            request = request,
                            radarrServers = services.radarrServers,
                            sonarrServers = services.sonarrServers,
                            users = users,
                        ),
                    )
                }
            }
        }
    }

    fun dismissApproveOptions() {
        updateState { it.copy(approveOptions = ApproveOptionsSlot.Closed) }
    }

    /**
     * Approves [request] with [options] laid over it first — server, quality
     * profile, root folder, tags, the user it is filed under; nothing set
     * approves it as it stands. The sheet closes before the command
     * dispatches; a failure surfaces on [RequestsUiState.actionError].
     */
    fun approveWithOptions(request: SeerrRequestItem, options: SeerrApproveOptions) {
        updateState { it.copy(approveOptions = ApproveOptionsSlot.Closed) }
        runRequestAction { requestApprover.approve(request.id, options) }
    }

    // ── Issue thread ─────────────────────────────────────────────────────────

    /** Opens the issue thread for [issue] — a list row — and reads its comments. */
    fun openIssue(issue: SeerrIssue) {
        enrichIssues(listOf(issue))
        issueHolder.open(issue)
    }

    fun dismissIssue() = issueHolder.dismiss()

    /** Posts [text] on the open issue; blank text posts nothing. */
    fun commentOnIssue(text: String) = issueHolder.comment(text)

    /** Resolves (`open = false`) or reopens the open issue — posting [comment] first when it is not blank. */
    fun setIssueOpen(open: Boolean, comment: String = "") = issueHolder.setOpen(open, comment)

    fun retryIssueThread() = issueHolder.retry()

    // ── Bulk selection ──────────────────────────────────────────────────────

    /** Toggles [request]'s membership in the selection; enters selection mode on first pick. */
    fun toggleSelection(request: SeerrRequestItem) {
        _state.value = _state.value.copy(selection = _state.value.selection.toggled(request.id))
    }

    fun selectAll() {
        _state.value = _state.value.copy(
            selection = _state.value.selection.selectAll(_state.value.requests.map { it.id }),
        )
    }

    fun clearSelection() {
        _state.value = _state.value.copy(selection = _state.value.selection.cleared())
    }

    /** Approves every selected request; clears selection + refreshes on completion. */
    fun approveSelected() = runBulk { id -> seerrRepository.approveRequest(id) }

    /** Declines every selected request; clears selection + refreshes on completion. */
    fun declineSelected() = runBulk { id -> seerrRepository.declineRequest(id) }

    /**
     * Shared body for [approveSelected] / [declineSelected]: flips
     * [actionInProgress], runs [action] against each selected id — a bounded
     * [Semaphore.mapConcurrent] fan-out (the same ladder the id enrichment
     * uses) instead of one sequential round-trip per request — then clears
     * selection and refreshes the list. Per-item failures are surfaced inside
     * the Seerr result by the repository; here we only drive the fan-out.
     *
     * DECLARED FIX: bulk approve/decline can no longer approve invisible
     * requests. The raw selected set used to fire as-is, so ids drifted
     * stale by a filter/search/mediaType write or a list refresh dropping a
     * selected row approved requests that were no longer on screen —
     * server-side, invisibly to the user. The fan-out now runs over
     * [liveSelectedIds] (the selection re-resolved against the current
     * [RequestsUiState.requests]; misses dropped): zero live targets is a
     * full no-op — no repository calls, no busy flip, no state write — and
     * the completion path (clear + refresh) is unchanged.
     */
    private fun runBulk(action: suspend (Int) -> Unit) {
        val ids = _state.value.liveSelectedIds()
        if (ids.isEmpty()) return
        launch {
            _state.value = _state.value.copy(actionInProgress = true, actionError = null)
            try {
                fanOutSemaphore.mapConcurrent(ids) { id -> action(id) }
                _state.value = _state.value.copy(
                    actionInProgress = false,
                    selection = _state.value.selection.cleared(),
                )
                loadRequests(refresh = true)
            } finally {
                _state.value = _state.value.copy(actionInProgress = false)
            }
        }
    }

    /**
     * Advances to the next page through the [PageAppender] guard: the tap is
     * suppressed entirely while a load is in flight (declared delta — it
     * used to bump the page field while the suppressed fetch left the rows a
     * page behind, silently desyncing the pager) and once the pager is
     * terminal at [RequestsUiState.totalPages].
     */
    fun nextPage() {
        val s = _state.value
        val page = PageAppender.nextPageOrNull(
            currentPage = s.currentPage,
            inFlight = s.loadInFlight,
            hasMore = s.currentPage < s.totalPages,
        ) ?: return
        _state.value = s.copy(currentPage = page)
        turnPage()
    }

    fun prevPage() {
        val s = _state.value
        if (s.currentPage > 1) {
            _state.value = s.copy(currentPage = s.currentPage - 1)
            turnPage()
        }
    }

    /**
     * Reads the page a turn landed on: fetched for the server-paged lists
     * (the request list, the issues), sliced from memory for the board
     * halves; the history window's page is read off the state where it
     * renders and needs nothing.
     */
    private fun turnPage() {
        when (_state.value.source()) {
            RequestsSource.PROCESSING, RequestsSource.COMING_SOON -> projectBoardPage()
            RequestsSource.HISTORY -> Unit
            RequestsSource.FILTERED, RequestsSource.ISSUES -> loadRequests()
        }
    }

    /**
     * Shared body for the five single-request actions (the one-request
     * generalization of [runBulk]'s shape): flips [RequestsUiState.actionInProgress],
     * runs [action], refreshes the list on success and surfaces the failure
     * message on [RequestsUiState.actionError]; the busy flag drops in the
     * runner's finally — after either outcome, and also on a throw or
     * cancellation. The success payload (e.g. the approved request) is
     * deliberately ignored.
     */
    private fun runRequestAction(action: suspend () -> Result<*>) {
        launch {
            runBusyAction(
                start = { _state.value = _state.value.copy(actionInProgress = true, actionError = null) },
                action = action,
                onSuccess = { loadRequests(refresh = true) },
                onFailure = { _state.value = _state.value.copy(actionError = it.message) },
                settle = { _state.value = _state.value.copy(actionInProgress = false) },
            )
        }
    }

    fun approveRequest(requestId: Int) = runRequestAction { seerrRepository.approveRequest(requestId) }

    fun declineRequest(requestId: Int) = runRequestAction { seerrRepository.declineRequest(requestId) }

    fun retryRequest(requestId: Int) = runRequestAction { seerrRepository.retryRequest(requestId) }

    fun deleteRequest(requestId: Int) = runRequestAction { seerrRepository.deleteRequest(requestId) }

    fun removeFromService(mediaId: Int, is4k: Boolean) = runRequestAction { seerrRepository.deleteMedia(mediaId, is4k) }

    fun clearActionError() {
        _state.value = _state.value.copy(actionError = null)
    }
}

/** Seerr's `GET /issue` filters; `all` is never asked for (a tab is open or resolved). */
private const val ISSUE_FILTER_OPEN = "open"
private const val ISSUE_FILTER_RESOLVED = "resolved"

/** The reference's whole-user-list read behind the sheet's "filed under" picker. */
private const val USERS_TAKE = 1000

/** What a section shows when its read failed without a message of its own. */
private const val ISSUES_LOAD_FAILED = "Failed to load issues"
private const val HISTORY_LOAD_FAILED = "Failed to load history"

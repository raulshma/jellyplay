package com.raulshma.jellyplay.feature.requests

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import com.raulshma.jellyplay.core.ui.components.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.composables.icons.tabler.Tabler
import com.composables.icons.tabler.outline.AlertTriangle
import com.composables.icons.tabler.outline.ChevronLeft
import com.composables.icons.tabler.outline.ChevronRight
import com.composables.icons.tabler.outline.Clock
import com.composables.icons.tabler.outline.Compass
import com.composables.icons.tabler.outline.History
import com.composables.icons.tabler.outline.Inbox
import com.raulshma.jellyplay.core.designsystem.theme.ShapeCache
import com.raulshma.jellyplay.core.model.seerr.SeerrRequestItem
import com.raulshma.jellyplay.core.ui.animation.FadeThroughAnimatedContent
import com.raulshma.jellyplay.core.ui.components.ErrorScreen
import com.raulshma.jellyplay.core.ui.components.ScreenEmptyState
import com.raulshma.jellyplay.core.ui.components.ScreenLoadingState
import com.raulshma.jellyplay.core.ui.components.SelectionActionBar
import com.raulshma.jellyplay.core.ui.components.focusIndicator
import com.raulshma.jellyplay.core.ui.components.JellyPlayScreenScaffold
import com.raulshma.jellyplay.core.ui.components.seerr.SeerrApproveOptionsSheet
import com.raulshma.jellyplay.core.ui.components.seerr.SeerrIssueThreadSheet
import com.raulshma.jellyplay.core.ui.generated.resources.Res as CoreUiRes
import com.raulshma.jellyplay.core.ui.generated.resources.core_cancel
import com.raulshma.jellyplay.core.ui.tv.TvGrabInitialFocus
import com.raulshma.jellyplay.core.ui.tv.tvFocusGroupRestorer
import com.raulshma.jellyplay.feature.requests.generated.resources.Res
import com.raulshma.jellyplay.feature.requests.generated.resources.requests_action_approve
import com.raulshma.jellyplay.feature.requests.generated.resources.requests_discover_title
import com.raulshma.jellyplay.feature.requests.generated.resources.requests_action_decline
import com.raulshma.jellyplay.feature.requests.generated.resources.requests_error_unknown
import com.raulshma.jellyplay.feature.requests.generated.resources.requests_fallback_title
import com.raulshma.jellyplay.feature.requests.generated.resources.requests_issue_fallback_title
import com.raulshma.jellyplay.feature.requests.generated.resources.requests_pagination_label
import com.raulshma.jellyplay.feature.requests.generated.resources.requests_pagination_next
import com.raulshma.jellyplay.feature.requests.generated.resources.requests_pagination_prev
import com.raulshma.jellyplay.feature.requests.generated.resources.requests_select_all
import com.raulshma.jellyplay.feature.requests.generated.resources.requests_selected_count
import com.raulshma.jellyplay.feature.requests.generated.resources.requests_title
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

private const val REQUEST_ROW = "request"
private const val ISSUE_ROW = "issue"
private const val HISTORY_ROW = "history"

/**
 * The detail-sheet slot's projection: the parked [selectedRequestId] read
 * against the CURRENT request list. Returns the live [SeerrRequestItem]
 * while that request is still listed — the sheet tracks the VM's refreshed
 * object instead of the tap-time snapshot — and null when the slot is
 * closed OR the request has left the list. Pure so the slot's rules are
 * pinnable without composition.
 *
 * The sheet used to park the whole tap-time OBJECT; the VM's refreshes
 * (filter writes, debounced search, pull-to-refresh, post-action reloads)
 * produce fresh item objects, so the sheet rendered the stale copy
 * indefinitely — including offering Approve on a request that had left the
 * list. Absent-id CLOSES the sheet (documented choice over a last-known
 * snapshot fallback: the slot keeps ONE meaning — id = "the user opened
 * this request", null = closed — with no second snapshot holder, and a
 * refresh that drops the open request stops offering actions on it); the
 * happy path (request still listed) is pixel-identical.
 */
internal fun projectSheetRequest(
    selectedRequestId: Int?,
    requests: List<SeerrRequestItem>,
): SeerrRequestItem? =
    selectedRequestId?.let { id -> requests.firstOrNull { it.id == id } }

/**
 * The orphaned-slot rule for the detail-sheet slot: a parked [selectedRequestId]
 * whose request no longer projects ([projectSheetRequest] returned null) must
 * be CLEARED, not just rendered closed. Nothing else nulls the id when the
 * sheet unrenders (the dismiss/approve callbacks can't fire while
 * unrendered), so an id that left the list on a pull-to-refresh reload would
 * stay parked — and a later re-insert of an item with the same id
 * (paginating back, filter restore, poll re-add) would RE-OPEN the sheet
 * with no user action. Pure so the rule is pinnable without composition.
 */
internal fun isSheetSlotOrphaned(
    selectedRequestId: Int?,
    requests: List<SeerrRequestItem>,
): Boolean =
    selectedRequestId != null && projectSheetRequest(selectedRequestId, requests) == null

/** The empty state's icon, by the list that has nothing to show. */
private fun emptyIcon(source: RequestsSource): ImageVector = when (source) {
    RequestsSource.COMING_SOON -> Tabler.Outline.Clock
    RequestsSource.ISSUES -> Tabler.Outline.AlertTriangle
    RequestsSource.HISTORY -> Tabler.Outline.History
    RequestsSource.FILTERED, RequestsSource.PROCESSING -> Tabler.Outline.Inbox
}

/**
 * The requests screen: the request list under its filter, or one of the
 * moderation sections ([RequestsSection] — Coming Soon, Issues, History).
 * The list area reads one phase off the state for every list
 * ([RequestsUiState.listPhase]); the sheets — the request detail, an issue
 * thread, "Approve with options" — are one open slot each.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RequestsScreen(
    onBack: () -> Unit,
    onNavigateToDetail: (tmdbId: Int, mediaType: String) -> Unit = { _, _ -> },
    onNavigateToDiscover: () -> Unit = {},
    viewModel: RequestsViewModel = koinViewModel(),
) {
    val state by viewModel.state
    val isAdmin by viewModel.isAdmin.collectAsStateWithLifecycle()
    val currentUser by viewModel.currentUser.collectAsStateWithLifecycle()
    val issueThread by viewModel.issueThread.collectAsStateWithLifecycle()
    // The hot enrichment maps are NOT collected here: each row collects its
    // own slice through the VM's per-request flows (the
    // photoFolderChildUrlsFor pattern), so an enrichment merge — which
    // produces a new Map reference — invalidates only the one row whose
    // info changed, not the whole screen body.

    // The detail sheet parks the tap-time ID, not the item object — the
    // live item is projected from state.requests each recomposition
    // ([projectSheetRequest]; absent id closes the sheet, see its KDoc).
    var selectedRequestId by remember { mutableStateOf<Int?>(null) }
    val selectedRequest = projectSheetRequest(selectedRequestId, state.requests)

    // An orphaned slot (the id's request left the list on a reload) must be
    // cleared, not just rendered closed — otherwise a later re-insert of the
    // same id (pagination, filter restore, poll re-add) re-opens the sheet
    // uninvited ([isSheetSlotOrphaned]).
    LaunchedEffect(selectedRequestId, state.requests) {
        if (isSheetSlotOrphaned(selectedRequestId, state.requests)) {
            selectedRequestId = null
        }
    }

    // TV focus-on-launch: focus the first row once data arrives so D-pad input lands on
    // content, not the navigation drawer.
    val listFocusRequester = remember { FocusRequester() }
    val rowCount = state.rowCount()
    TvGrabInitialFocus(
        focusRequester = listFocusRequester,
        itemCount = if (state.listPhase() == RequestsListPhase.LOADING) 0 else rowCount,
        tag = "requests_init",
    )

    // The repository's shared background poll (badge + current user) is bound
    // to screen visibility: it runs only while Requests is foregrounded, not
    // for the VM's whole lifetime in the back stack (the refresh cycle
    // module's binding discipline; the loop itself lives behind the
    // repository's refcounted start/stop).
    LifecycleStartEffect(Unit) {
        viewModel.startBackgroundPolling()
        onStopOrDispose { viewModel.stopBackgroundPolling() }
    }

    JellyPlayScreenScaffold(
        title = stringResource(Res.string.requests_title),
        onBack = onBack,
        actions = {
            androidx.compose.material3.IconButton(onClick = onNavigateToDiscover) {
                androidx.compose.material3.Icon(
                    Tabler.Outline.Compass,
                    contentDescription = stringResource(Res.string.requests_discover_title),
                )
            }
        },
    ) { paddingValues ->
        val bottomPadding = paddingValues.calculateBottomPadding()

        Box(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .imePadding(),
            ) {
                RequestsFilterBar(
                    filters = state.filters,
                    isAdmin = isAdmin,
                    section = state.section,
                    onSectionChange = { viewModel.showSection(it) },
                    onFilterChange = { viewModel.setFilter(it) },
                    onMediaTypeChange = { viewModel.setMediaType(it) },
                    onSortChange = { viewModel.setSort(it) },
                    onSortDirectionToggle = { viewModel.toggleSortDirection() },
                    onMyRequestsToggle = { viewModel.toggleMyRequestsOnly() },
                    onSearchChange = { viewModel.setSearchQuery(it) },
                    showIssuesTab = currentUser?.canViewIssues != false,
                )

                PullToRefreshBox(
                    isRefreshing = state.pullRefreshing(),
                    onRefresh = { viewModel.loadRequests(refresh = true) },
                    modifier = Modifier.weight(1f),
                ) {
                    FadeThroughAnimatedContent(
                        targetState = state.listPhase(),
                        label = "requests",
                    ) { face ->
                    when (face) {
                        RequestsListPhase.LOADING -> ScreenLoadingState()
                        RequestsListPhase.FAILED -> ErrorScreen(
                            message = state.listFailure() ?: stringResource(Res.string.requests_error_unknown),
                            onRetry = { viewModel.loadRequests(refresh = true) },
                        )
                        RequestsListPhase.EMPTY -> {
                            val emptyCopy = state.emptyCopy()
                            ScreenEmptyState(
                                icon = emptyIcon(state.source()),
                                title = stringResource(emptyCopy.title),
                                description = stringResource(emptyCopy.subtitle),
                            )
                        }
                        RequestsListPhase.ROWS -> RequestsList(
                            state = state,
                            viewModel = viewModel,
                            isAdmin = isAdmin,
                            listFocusRequester = listFocusRequester,
                            bottomPadding = bottomPadding,
                            onOpenRequest = { selectedRequestId = it },
                        )
                    }
                    }
                }
            }

            selectedRequest?.let { request ->
                // Same per-slice discipline as the rows: the open sheet
                // subscribes only to the selected request's slices (seeded
                // from the maps' current values, so opening is synchronous).
                val sheetMediaInfo by remember(request.media.tmdbId) {
                    viewModel.mediaInfoFor(request.media.tmdbId)
                }.collectAsStateWithLifecycle(
                    viewModel.mediaInfo.value[request.media.tmdbId],
                )
                val sheetDownloadProgress by remember(request.media.tmdbId) {
                    viewModel.downloadProgressFor(request.media.tmdbId)
                }.collectAsStateWithLifecycle(
                    viewModel.downloadProgress.value[request.media.tmdbId],
                )
                RequestDetailBottomSheet(
                    request = request,
                    mediaInfo = sheetMediaInfo,
                    isAdmin = isAdmin,
                    downloadProgress = sheetDownloadProgress,
                    onRemoveFromQueue = { b, s ->
                        viewModel.removeQueueItem(request.media.tmdbId, b, s)
                    },
                    onDismiss = { selectedRequestId = null },
                    onApprove = {
                        viewModel.approveRequest(request.id)
                        selectedRequestId = null
                    },
                    onDecline = {
                        viewModel.declineRequest(request.id)
                        selectedRequestId = null
                    },
                    onRetry = {
                        viewModel.retryRequest(request.id)
                        selectedRequestId = null
                    },
                    onDelete = {
                        viewModel.deleteRequest(request.id)
                        selectedRequestId = null
                    },
                    onRemoveFromService = {
                        viewModel.removeFromService(request.media.id, request.is4k)
                        selectedRequestId = null
                    },
                    onApproveWithOptions = {
                        // The detail sheet clears before the options sheet opens.
                        selectedRequestId = null
                        viewModel.openApproveOptions(request)
                    },
                    onNavigateToDetail = { tmdbId, mediaType ->
                        onNavigateToDetail(tmdbId, mediaType)
                        selectedRequestId = null
                    },
                )
            }

            // An issue thread — one at a time, titled and illustrated by the
            // same media slice its row reads. Who may comment and who may
            // close are two permissions; each shows its own control.
            issueThread?.let { thread ->
                val issue = thread.issue
                val threadTmdbId = issue.media?.tmdbId?.takeIf { it > 0 } ?: 0
                val threadMediaInfo by remember(issue.id) {
                    viewModel.mediaInfoFor(threadTmdbId)
                }.collectAsStateWithLifecycle(
                    viewModel.mediaInfo.value[threadTmdbId],
                )
                SeerrIssueThreadSheet(
                    thread = thread,
                    title = threadMediaInfo?.title
                        ?: stringResource(Res.string.requests_issue_fallback_title, issue.id),
                    canComment = currentUser?.canCreateIssues == true,
                    canManage = currentUser?.canManageIssues == true,
                    onComment = { viewModel.commentOnIssue(it) },
                    onSetOpen = { viewModel.setIssueOpen(it) },
                    onSetOpenWithComment = { open, comment -> viewModel.setIssueOpen(open, comment) },
                    onRetry = { viewModel.retryIssueThread() },
                    onDismiss = { viewModel.dismissIssue() },
                    posterUrl = threadMediaInfo?.posterUrl,
                    onOpenMedia = issue.media
                        ?.takeIf { it.tmdbId > 0 && it.mediaType.isNotBlank() }
                        ?.let { media ->
                            {
                                // The thread clears before the screen navigates away.
                                viewModel.dismissIssue()
                                onNavigateToDetail(media.tmdbId, media.mediaType)
                            }
                        },
                )
            }

            // "Approve with options": the slot carries the request, and the
            // lists it offers only once read (a spinner until then).
            val approveSlot = state.approveOptions
            if (approveSlot is ApproveOptionsSlot.Open) {
                val slotRequest = approveSlot.request
                val slotTmdbId = slotRequest.media.tmdbId
                val slotMediaInfo by remember(slotRequest) {
                    viewModel.mediaInfoFor(slotTmdbId)
                }.collectAsStateWithLifecycle(
                    viewModel.mediaInfo.value[slotTmdbId],
                )
                val ready = approveSlot as? ApproveOptionsSlot.Ready
                SeerrApproveOptionsSheet(
                    request = slotRequest,
                    title = slotMediaInfo?.title
                        ?: stringResource(Res.string.requests_fallback_title, slotTmdbId),
                    radarrServers = ready?.radarrServers.orEmpty(),
                    sonarrServers = ready?.sonarrServers.orEmpty(),
                    users = ready?.users.orEmpty(),
                    isLoading = approveSlot is ApproveOptionsSlot.Loading,
                    onApprove = { viewModel.approveWithOptions(slotRequest, it) },
                    onDismiss = { viewModel.dismissApproveOptions() },
                )
            }

            // Bulk-selection action bar.
            if (state.selectionMode) {
                SelectionActionBar(
                    countLabel = stringResource(Res.string.requests_selected_count, state.selectedRequestIds.size),
                    selectedCount = state.selectedRequestIds.size,
                    selectAllLabel = stringResource(Res.string.requests_select_all),
                    clearLabel = stringResource(CoreUiRes.string.core_cancel),
                    onSelectAll = { viewModel.selectAll() },
                    onClear = { viewModel.clearSelection() },
                    actionInProgress = state.actionInProgress,
                    actions = { actionsEnabled ->
                        androidx.compose.material3.FilledTonalButton(
                            onClick = { viewModel.approveSelected() },
                            enabled = actionsEnabled,
                        ) {
                            Text(stringResource(Res.string.requests_action_approve))
                        }
                        androidx.compose.material3.FilledTonalButton(
                            onClick = { viewModel.declineSelected() },
                            enabled = actionsEnabled,
                            colors = androidx.compose.material3.ButtonDefaults.filledTonalButtonColors(
                                containerColor = MaterialTheme.colorScheme.errorContainer,
                                contentColor = MaterialTheme.colorScheme.onErrorContainer,
                            ),
                        ) {
                            Text(stringResource(Res.string.requests_action_decline))
                        }
                    },
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(16.dp),
                )
            }
        }
    }
}

/**
 * The rows of the list showing, by [RequestsSource]: the request rows (the
 * filtered list, Processing, Coming Soon — the last two sliced from the
 * board, their rows carrying a [RequestNote]), the issue rows or the history
 * page. Each list keys and tags its own rows; the action error stays on the
 * request lists it reports against, and the pager follows the list's pages.
 */
@Composable
private fun RequestsList(
    state: RequestsUiState,
    viewModel: RequestsViewModel,
    isAdmin: Boolean,
    listFocusRequester: FocusRequester,
    bottomPadding: Dp,
    onOpenRequest: (Int) -> Unit,
) {
    val source = state.source()
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .tvFocusGroupRestorer()
            .focusRequester(listFocusRequester),
        contentPadding = PaddingValues(
            start = 16.dp,
            top = 8.dp,
            end = 16.dp,
            bottom = 8.dp + bottomPadding,
        ),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        when (source) {
            RequestsSource.ISSUES -> {
                val issues = (state.issues as? IssuesPhase.Ready)?.items.orEmpty()
                items(issues, key = { "$ISSUE_ROW-${it.id}" }, contentType = { ISSUE_ROW }) { issue ->
                    val tmdbId = issue.media?.tmdbId?.takeIf { it > 0 } ?: 0
                    val issueMediaInfo by remember(tmdbId) {
                        viewModel.mediaInfoFor(tmdbId)
                    }.collectAsStateWithLifecycle(
                        viewModel.mediaInfo.value[tmdbId],
                    )
                    val onClick = remember(issue) { { viewModel.openIssue(issue) } }
                    IssueListItem(issue = issue, mediaInfo = issueMediaInfo, onClick = onClick)
                }
            }

            RequestsSource.HISTORY -> {
                // The window is read whole; the page is its slice.
                val page = state.historyPage()
                items(page, key = { "$HISTORY_ROW-${it.key}" }, contentType = { HISTORY_ROW }) { entry ->
                    HistoryListItem(entry = entry)
                }
            }

            RequestsSource.FILTERED, RequestsSource.PROCESSING, RequestsSource.COMING_SOON -> {
                items(state.requests, key = { "$REQUEST_ROW-${it.id}" }, contentType = { REQUEST_ROW }) { request ->
                    // Per-row slice collection: the row subscribes
                    // only to its own media-info slice (seeded from
                    // the map's current value so first composition
                    // renders synchronously, exactly as the old
                    // root-map read did). An enrichment merge now
                    // recomposes only the one row whose info changed.
                    val requestMediaInfo by remember(request.media.tmdbId) {
                        viewModel.mediaInfoFor(request.media.tmdbId)
                    }.collectAsStateWithLifecycle(
                        viewModel.mediaInfo.value[request.media.tmdbId],
                    )
                    // Action lambdas remembered so unchanged rows skip:
                    // SeerrRequestItem is @Immutable and every other
                    // parameter is a stable value, so fresh lambdas were
                    // the only thing forcing each visible row to
                    // recompose on screen-level state churn (selection
                    // toggles, action-in-progress flips).
                    val onApprove = remember(request) { { viewModel.approveRequest(request.id) } }
                    val onDecline = remember(request) { { viewModel.declineRequest(request.id) } }
                    val onRetry = remember(request) { { viewModel.retryRequest(request.id) } }
                    val onDelete = remember(request) { { viewModel.deleteRequest(request.id) } }
                    val selectionMode = state.selectionMode
                    val onClick = remember(request, selectionMode) {
                        {
                            if (selectionMode) viewModel.toggleSelection(request)
                            else onOpenRequest(request.id)
                        }
                    }
                    val onLongClick = remember(request) { { viewModel.toggleSelection(request) } }
                    RequestListItem(
                        request = request,
                        mediaInfo = requestMediaInfo,
                        isAdmin = isAdmin,
                        actionInProgress = state.actionInProgress,
                        selectionMode = selectionMode,
                        isSelected = request.id in state.selectedRequestIds,
                        note = state.notes[request.id],
                        onApprove = onApprove,
                        onDecline = onDecline,
                        onRetry = onRetry,
                        onDelete = onDelete,
                        onClick = onClick,
                        onLongClick = onLongClick,
                    )
                }
            }
        }
        if (source.listsRequests) {
            item {
                androidx.compose.animation.AnimatedVisibility(
                    visible = state.actionError != null,
                    enter = fadeIn(MaterialTheme.motionScheme.defaultEffectsSpec()),
                    exit = fadeOut(MaterialTheme.motionScheme.fastEffectsSpec()),
                ) {
                    state.actionError?.let { error ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 8.dp),
                            horizontalArrangement = Arrangement.Center,
                        ) {
                            Text(
                                text = error,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                }
            }
        }
        if (state.totalPages > 1) {
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 16.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    androidx.compose.material3.OutlinedButton(
                        onClick = { viewModel.prevPage() },
                        enabled = state.currentPage > 1,
                        shape = ShapeCache.smooth12,
                        modifier = Modifier.focusIndicator(),
                    ) {
                        Icon(
                            Tabler.Outline.ChevronLeft,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(stringResource(Res.string.requests_pagination_prev))
                    }
                    Spacer(Modifier.width(16.dp))
                    Text(
                        stringResource(Res.string.requests_pagination_label, state.currentPage, state.totalPages),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.width(16.dp))
                    androidx.compose.material3.OutlinedButton(
                        onClick = { viewModel.nextPage() },
                        enabled = state.currentPage < state.totalPages,
                        shape = ShapeCache.smooth12,
                        modifier = Modifier.focusIndicator(),
                    ) {
                        Text(stringResource(Res.string.requests_pagination_next))
                        Spacer(Modifier.width(4.dp))
                        Icon(
                            Tabler.Outline.ChevronRight,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }
    }
}

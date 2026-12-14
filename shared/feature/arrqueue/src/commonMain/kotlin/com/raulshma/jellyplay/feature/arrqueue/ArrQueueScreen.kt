package com.raulshma.jellyplay.feature.arrqueue

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.composables.icons.tabler.Tabler
import com.composables.icons.tabler.outline.ArrowLeft
import com.composables.icons.tabler.outline.DotsVertical
import com.composables.icons.tabler.outline.Download
import com.composables.icons.tabler.outline.PlayerPlay
import com.composables.icons.tabler.outline.Refresh
import com.composables.icons.tabler.outline.Search
import com.composables.icons.tabler.outline.Trash
import com.raulshma.jellyplay.core.designsystem.theme.ShapeCache
import com.raulshma.jellyplay.core.ui.tv.LocalTvMode
import com.raulshma.jellyplay.core.ui.tv.TvGrabInitialFocus
import com.raulshma.jellyplay.core.ui.tv.rememberTvFocusState
import com.raulshma.jellyplay.core.ui.tv.tvFocusGroupRestorer
import com.raulshma.jellyplay.core.ui.tv.tvFocusIndicator
import com.raulshma.jellyplay.core.designsystem.theme.StatusColors
import com.raulshma.jellyplay.core.model.arr.ArrDownloadStatus
import com.raulshma.jellyplay.core.model.arr.ArrQueueItem
import com.raulshma.jellyplay.core.model.arr.ArrServiceKind
import com.raulshma.jellyplay.core.model.formatBytes
import com.raulshma.jellyplay.core.ui.animation.FadeThroughAnimatedContent
import com.raulshma.jellyplay.core.ui.components.ConfirmDialog
import com.raulshma.jellyplay.core.ui.components.ConfirmTone
import com.raulshma.jellyplay.core.ui.components.ErrorScreen
import com.raulshma.jellyplay.core.ui.components.FeatureDisabledState
import com.raulshma.jellyplay.core.ui.components.JellyPlayScreenScaffold
import com.raulshma.jellyplay.core.ui.components.ScreenEmptyState
import com.raulshma.jellyplay.core.ui.components.ScreenLoadingState
import com.raulshma.jellyplay.core.ui.components.SelectionActionBar
import com.raulshma.jellyplay.core.ui.components.StatusPill
import com.raulshma.jellyplay.core.ui.components.arr.ReleaseSearchSheet
import com.raulshma.jellyplay.core.ui.components.downloads.QueueDeleteConfirmActions
import com.raulshma.jellyplay.core.ui.message.LocalUserMessageBus
import com.raulshma.jellyplay.feature.arrqueue.generated.resources.Res
import com.raulshma.jellyplay.feature.arrqueue.generated.resources.arrqueue_blocklist_search
import com.raulshma.jellyplay.feature.arrqueue.generated.resources.arrqueue_cancel
import com.raulshma.jellyplay.feature.arrqueue.generated.resources.arrqueue_clear_selection
import com.raulshma.jellyplay.feature.arrqueue.generated.resources.arrqueue_delete
import com.raulshma.jellyplay.feature.arrqueue.generated.resources.arrqueue_row_options
import com.raulshma.jellyplay.feature.arrqueue.generated.resources.arrqueue_no_servers_body
import com.raulshma.jellyplay.feature.arrqueue.generated.resources.arrqueue_no_servers_title
import com.raulshma.jellyplay.feature.arrqueue.generated.resources.arrqueue_empty_body
import com.raulshma.jellyplay.feature.arrqueue.generated.resources.arrqueue_empty_title
import com.raulshma.jellyplay.feature.arrqueue.generated.resources.arrqueue_grab
import com.raulshma.jellyplay.feature.arrqueue.generated.resources.arrqueue_grab_message
import com.raulshma.jellyplay.feature.arrqueue.generated.resources.arrqueue_grab_title
import com.raulshma.jellyplay.feature.arrqueue.generated.resources.arrqueue_import
import com.raulshma.jellyplay.feature.arrqueue.generated.resources.arrqueue_import_message
import com.raulshma.jellyplay.feature.arrqueue.generated.resources.arrqueue_import_title
import com.raulshma.jellyplay.feature.arrqueue.generated.resources.arrqueue_open_settings
import com.raulshma.jellyplay.feature.arrqueue.generated.resources.arrqueue_refresh
import com.raulshma.jellyplay.feature.arrqueue.generated.resources.arrqueue_remove_body_bulk
import com.raulshma.jellyplay.feature.arrqueue.generated.resources.arrqueue_remove_body_single
import com.raulshma.jellyplay.feature.arrqueue.generated.resources.arrqueue_remove_item_title
import com.raulshma.jellyplay.feature.arrqueue.generated.resources.arrqueue_remove_only
import com.raulshma.jellyplay.feature.arrqueue.generated.resources.arrqueue_remove_search
import com.raulshma.jellyplay.feature.arrqueue.generated.resources.arrqueue_remove_selected_title
import com.raulshma.jellyplay.feature.arrqueue.generated.resources.arrqueue_select_all
import com.raulshma.jellyplay.feature.arrqueue.generated.resources.arrqueue_selected_count
import com.raulshma.jellyplay.feature.arrqueue.generated.resources.arrqueue_title
import com.raulshma.jellyplay.core.ui.generated.resources.Res as CoreUiRes
import com.raulshma.jellyplay.core.ui.generated.resources.releaseSearch_title
import kotlinx.coroutines.flow.merge
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun ArrQueueScreen(
    onBack: () -> Unit,
    onOpenArrSettings: () -> Unit = {},
    viewModel: ArrQueueViewModel = koinViewModel(),
    releaseSearchViewModel: ReleaseSearchViewModel = koinViewModel(),
) {
    val state by viewModel.state
    val releaseSearchState by releaseSearchViewModel.state
    val isTv = LocalTvMode.current

    // One-shot action feedback (livetv screen-forward pattern): the VM emits
    // unresolved ArrQueueMessage values; this collector resolves them with the
    // suspend compose-resources getString — the args-bearing acks (release
    // title) can't be pre-resolved in composition the way livetv's two fixed
    // strings were — and posts through the app-wide UserMessageBus (the
    // drop-by-default local simply discards the message when no host provides
    // a bus). Collector is screen-scoped, so an ack emitted just before a
    // quick-back is dropped (livetv-documented accepted delta). Both VMs'
    // channels feed this one collector (the release sheet's grab ack rides
    // the same unresolved seal).
    val bus = LocalUserMessageBus.current
    LaunchedEffect(bus) {
        merge(viewModel.messages, releaseSearchViewModel.messages).collect { message ->
            when (message) {
                is ArrQueueMessage.Info -> bus.info(getString(message.res, *message.args.toTypedArray()))
                is ArrQueueMessage.Error -> bus.error(getString(message.res, *message.args.toTypedArray()))
                is ArrQueueMessage.Raw -> bus.error(message.text)
            }
        }
    }

    // TV focus-on-launch: focus the first queue card once data arrives so D-pad
    // input lands on content, not the navigation drawer.
    val listFocusRequester = remember { FocusRequester() }
    TvGrabInitialFocus(
        focusRequester = listFocusRequester,
        itemCount = when (state.loadPhase) {
            ArrQueueLoadPhase.Loading,
            is ArrQueueLoadPhase.Failed,
            -> 0
            else -> if (state.noServers) 0 else state.queue.size
        },
        tag = "arrqueue_init",
    )

    JellyPlayScreenScaffold(
        title = stringResource(Res.string.arrqueue_title),
        onBack = onBack,
        actions = {
            val focusState = rememberTvFocusState()
            IconButton(
                onClick = { viewModel.refresh() },
                enabled = state.loadPhase !is ArrQueueLoadPhase.Loading,
                modifier = Modifier
                    .then(focusState.focusModifier)
                    .tvFocusIndicator(focusState, CircleShape),
            ) {
                Icon(Tabler.Outline.Refresh, contentDescription = stringResource(Res.string.arrqueue_refresh))
            }
        },
    ) { paddingValues ->
        val bottomPadding = paddingValues.calculateBottomPadding()

        Box(modifier = Modifier.fillMaxSize()) {
            // The no-servers gate outranks every load face (its former
            // first rung); below it, the phase decides — folded with the
            // beside-list's emptiness exactly as the former fields were.
            if (state.noServers) {
                FeatureDisabledState(
                    title = stringResource(Res.string.arrqueue_no_servers_title),
                    body = stringResource(Res.string.arrqueue_no_servers_body),
                    ctaLabel = stringResource(Res.string.arrqueue_open_settings),
                    onOpenSettings = onOpenArrSettings,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                // Empty-payload faces keep their rung precedence via the
                // guarded arms; every populated-queue phase flows through
                // the SINGLE list call site (the indicator from the phase),
                // so a refresh never remounts the list.
                val phase = state.loadPhase
FadeThroughAnimatedContent(
    targetState = when {
        phase is ArrQueueLoadPhase.Loading && state.queue.isEmpty() -> "loading"
        phase is ArrQueueLoadPhase.Failed && state.queue.isEmpty() -> "error"
        phase is ArrQueueLoadPhase.Ready && state.queue.isEmpty() -> "empty"
        else -> "content"
    },
    label = "arrQueue",
) { extracted ->
when {
                    phase is ArrQueueLoadPhase.Loading && state.queue.isEmpty() -> {
                        ScreenLoadingState()
                    }
                    phase is ArrQueueLoadPhase.Failed && state.queue.isEmpty() -> {
                        ErrorScreen(
                            message = phase.message,
                            onRetry = { viewModel.refresh() },
                        )
                    }
                    phase is ArrQueueLoadPhase.Ready && state.queue.isEmpty() -> {
                        ScreenEmptyState(
                            icon = Tabler.Outline.Download,
                            title = stringResource(Res.string.arrqueue_empty_title),
                            description = stringResource(Res.string.arrqueue_empty_body),
                        )
                    }
                    else -> ArrQueueListContent(
                        state = state,
                        isRefreshing = phase is ArrQueueLoadPhase.Loading,
                        viewModel = viewModel,
                        releaseSearchViewModel = releaseSearchViewModel,
                        listFocusRequester = listFocusRequester,
                        bottomPadding = bottomPadding,
                        isTv = isTv,
                    )
                }
}
            }

            // Selection-mode bottom action bar.
            if (state.selectionMode) {
                SelectionActionBar(
                    countLabel = stringResource(Res.string.arrqueue_selected_count, state.selectedIds.size),
                    selectedCount = state.selectedIds.size,
                    selectAllLabel = stringResource(Res.string.arrqueue_select_all),
                    clearLabel = stringResource(Res.string.arrqueue_clear_selection),
                    onSelectAll = { viewModel.selectAll() },
                    onClear = { viewModel.clearSelection() },
                    actionInProgress = state.actionInProgress,
                    actions = { actionsEnabled ->
                        // Surface the same 3-option delete dialog the single-row
                        // path uses, so a bulk delete isn't forced into "remove only"
                        // without the blocklist / search-again choices.
                        FilledTonalButton(
                            onClick = { viewModel.showBulkDeleteDialog() },
                            enabled = actionsEnabled,
                            shape = ShapeCache.smooth12,
                            colors = ButtonDefaults.filledTonalButtonColors(
                                contentColor = MaterialTheme.colorScheme.error,
                            ),
                        ) {
                            Icon(Tabler.Outline.Trash, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(Res.string.arrqueue_delete))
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

    // Inline action dialogs.
    state.pendingAction?.let { action ->
        when (action) {
            is ArrQueueAction.Delete -> DeleteActionDialog(
                item = action.item,
                bulk = false,
                onDismiss = { viewModel.dismissAction() },
                onConfirm = { blocklist, searchAgain ->
                    viewModel.deleteItem(action.item, blocklist, searchAgain)
                },
            )
            ArrQueueAction.BulkDelete -> DeleteActionDialog(
                item = null,
                bulk = true,
                onDismiss = { viewModel.dismissAction() },
                onConfirm = { blocklist, searchAgain ->
                    viewModel.deleteSelected(blocklist = blocklist, searchAgain = searchAgain)
                },
            )
            is ArrQueueAction.Grab -> ConfirmDialog(
                title = stringResource(Res.string.arrqueue_grab_title),
                message = stringResource(Res.string.arrqueue_grab_message, action.item.title),
                confirmText = stringResource(Res.string.arrqueue_grab),
                onConfirm = { viewModel.grabItem(action.item) },
                onDismiss = { viewModel.dismissAction() },
                dismissText = stringResource(Res.string.arrqueue_cancel),
                tone = ConfirmTone.NEUTRAL,
            )
            is ArrQueueAction.Import -> ConfirmDialog(
                title = stringResource(Res.string.arrqueue_import_title),
                message = stringResource(
                    Res.string.arrqueue_import_message,
                    action.item.title,
                    stringResource(ArrQueuePresentation.serviceName(action.item.serverKind)),
                ),
                confirmText = stringResource(Res.string.arrqueue_import),
                onConfirm = { viewModel.importItem(action.item) },
                onDismiss = { viewModel.dismissAction() },
                dismissText = stringResource(Res.string.arrqueue_cancel),
                tone = ConfirmTone.NEUTRAL,
            )
        }
    }

    // The interactive release-search sheet (the queue row's overflow action).
    releaseSearchState.item?.let { openItem ->
        ReleaseSearchSheet(
            subtitle = openItem.title,
            sheet = releaseSearchState.sheet,
            onDismiss = { releaseSearchViewModel.dismiss() },
            onSearchAgain = { releaseSearchViewModel.searchAgain() },
            onSortSelected = { releaseSearchViewModel.selectSort(it) },
            onToggleInfo = { releaseSearchViewModel.toggleInfo(it) },
            onRequestGrab = { releaseSearchViewModel.requestGrab(it) },
            onDismissGrabDialog = { releaseSearchViewModel.dismissGrabDialog() },
            onConfirmGrab = { releaseSearchViewModel.confirmGrab() },
            onDismissGrabError = { releaseSearchViewModel.dismissGrabError() },
        )
    }
}

/**
 * The populated-queue list face: the status-slot phase beside [state]'s
 * queue decides only whether the pull-to-refresh indicator spins
 * ([isRefreshing]); the rows themselves render identically under Loading,
 * Failed and Ready, exactly as the former ladder's fall-through did.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ArrQueueListContent(
    state: ArrQueueUiState,
    isRefreshing: Boolean,
    viewModel: ArrQueueViewModel,
    releaseSearchViewModel: ReleaseSearchViewModel,
    listFocusRequester: FocusRequester,
    bottomPadding: Dp,
    isTv: Boolean,
) {
    PullToRefreshBox(
        isRefreshing = isRefreshing,
        onRefresh = { viewModel.refresh() },
        enabled = !isTv,
        modifier = Modifier.fillMaxSize(),
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .tvFocusGroupRestorer()
                .focusRequester(listFocusRequester),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(
                start = 16.dp,
                top = 8.dp,
                end = 16.dp,
                bottom = if (state.selectionMode) 88.dp else (16.dp + bottomPadding),
            ),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(state.queue, key = { "${it.serverKind}|${it.queueId}|${it.serverId}" }) { item ->
                QueueRow(
                    item = item,
                    selected = item.rowKey in state.selectedIds,
                    selectionMode = state.selectionMode,
                    actionInProgress = state.actionInProgress,
                    onClick = {
                        if (state.selectionMode) viewModel.toggleSelection(item)
                    },
                    onLongClick = { viewModel.toggleSelection(item) },
                    onDelete = { viewModel.showDeleteDialog(item) },
                    onGrab = { viewModel.showGrabDialog(item) },
                    onImport = { viewModel.showImportDialog(item) },
                    onSearchReleases = { releaseSearchViewModel.open(item) },
                )
            }
        }
    }
}

// ── Rows ──────────────────────────────────────────────────────────────────

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun QueueRow(
    item: ArrQueueItem,
    selected: Boolean,
    selectionMode: Boolean,
    actionInProgress: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onDelete: () -> Unit,
    onGrab: () -> Unit,
    onImport: () -> Unit,
    onSearchReleases: () -> Unit,
) {
    val focusState = rememberTvFocusState()
    val isTv = LocalTvMode.current
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .then(focusState.focusModifier)
            .tvFocusIndicator(focusState, ShapeCache.smooth12)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
        shape = ShapeCache.smooth12,
        colors = CardDefaults.cardColors(
            containerColor = if (selected) {
                MaterialTheme.colorScheme.primaryContainer
            } else {
                MaterialTheme.colorScheme.surfaceContainerLow
            },
        ),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (selectionMode) {
                    // TV: the card row is the single focus target; the nested
                    // checkbox mirrors selection state instead of competing for
                    // D-pad focus (the row handles the interaction).
                    Checkbox(
                        checked = selected,
                        onCheckedChange = { onClick() },
                        modifier = if (isTv) Modifier.focusProperties { canFocus = false } else Modifier,
                    )
                    Spacer(Modifier.width(8.dp))
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(4.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        ServiceBadge(kind = item.serverKind)
                        Spacer(Modifier.width(8.dp))
                        StatusChip(status = item.status)
                    }
                }
                // Row overflow — "Search releases" (the interactive release
                // search lives behind it, not on the three-button action row,
                // which stays delete/grab/import).
                if (!selectionMode) {
                    QueueRowOverflowMenu(
                        enabled = !actionInProgress,
                        onSearchReleases = onSearchReleases,
                    )
                }
            }

            Spacer(Modifier.height(12.dp))

            // Progress bar — shown for every item so the list stays visually
            // consistent. Queued items show an empty track, failed/warning
            // items show how far they got, completed/imported show full.
            LinearProgressIndicator(
                progress = { item.percent / 100f },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp),
                color = ArrQueuePresentation.progressColor(item.status),
                trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
            )
            Spacer(Modifier.height(6.dp))

            // Subtitle: percent · size left · time left · quality.
            val subtitle = buildString {
                if (item.percent in 1..100) append("${item.percent}%")
                item.sizeLeft?.formatBytes()?.let { if (isNotEmpty()) append(" · "); append(it) }
                item.timeLeft?.takeIf { it.isNotBlank() }?.let { if (isNotEmpty()) append(" · "); append(it) }
                item.quality?.takeIf { it.isNotBlank() }?.let { if (isNotEmpty()) append(" · "); append(it) }
            }
            if (subtitle.isNotBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            // Attention messages (stuck/import warnings).
            if (item.messages.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                item.messages.take(2).forEach { msg ->
                    Text(
                        text = msg.message,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (item.needsAttention) StatusColors.error else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            if (!selectionMode) {
                Spacer(Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    // Compact content padding + single-line labels (V-47):
                    // at the default 24dp button padding the icon+label
                    // overflowed each third-of-row share and wrapped
                    // MID-WORD ("Delet/e", "Impo/rt").
                    OutlinedButton(
                        onClick = onDelete,
                        enabled = !actionInProgress,
                        modifier = Modifier.weight(1f),
                        shape = ShapeCache.smooth12,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = MaterialTheme.colorScheme.error,
                        ),
                    ) {
                        Icon(Tabler.Outline.Trash, contentDescription = null, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(
                            stringResource(Res.string.arrqueue_delete),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    OutlinedButton(
                        onClick = onGrab,
                        enabled = !actionInProgress,
                        modifier = Modifier.weight(1f),
                        shape = ShapeCache.smooth12,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                    ) {
                        Icon(Tabler.Outline.PlayerPlay, contentDescription = null, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(
                            stringResource(Res.string.arrqueue_grab),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    OutlinedButton(
                        onClick = onImport,
                        enabled = !actionInProgress,
                        modifier = Modifier.weight(1f),
                        shape = ShapeCache.smooth12,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                    ) {
                        Icon(Tabler.Outline.Download, contentDescription = null, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(
                            stringResource(Res.string.arrqueue_import),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ServiceBadge(kind: ArrServiceKind) {
    val (label, color) = ArrQueuePresentation.serviceBadge(kind)
    StatusPill(
        text = stringResource(label),
        color = color,
        fontWeight = FontWeight.Medium,
    )
}

/** The queue row's overflow menu — currently just the release-search entry. */
@Composable
private fun QueueRowOverflowMenu(
    enabled: Boolean,
    onSearchReleases: () -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    IconButton(onClick = { expanded = true }, enabled = enabled, modifier = Modifier.size(32.dp)) {
        Icon(
            Tabler.Outline.DotsVertical,
            // Labeled (V-47 adjacent): was a bare unlabeled glyph.
            contentDescription = stringResource(Res.string.arrqueue_row_options),
            modifier = Modifier.size(16.dp),
        )
    }
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = { expanded = false },
    ) {
        DropdownMenuItem(
            text = { Text(stringResource(CoreUiRes.string.releaseSearch_title)) },
            leadingIcon = {
                Icon(Tabler.Outline.Search, contentDescription = null, modifier = Modifier.size(18.dp))
            },
            onClick = {
                expanded = false
                onSearchReleases()
            },
        )
    }
}

@Composable
private fun StatusChip(status: ArrDownloadStatus) {
    val (label, color) = ArrQueuePresentation.statusChip(status)
    StatusPill(text = stringResource(label), color = color)
}

// ── Dialogs ───────────────────────────────────────────────────────────────

@Composable
private fun DeleteActionDialog(
    item: ArrQueueItem?,
    bulk: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (blocklist: Boolean, searchAgain: Boolean) -> Unit,
) {
    // Three-way choice (remove-only / remove + search / blocklist + search): this
    // is a selection dialog, not a binary confirm. The real actions live in the
    // `content` slot as full-width buttons; `confirmText` is omitted so no primary
    // confirm button renders, and Cancel lives in the dismiss slot. The legs
    // themselves are core:ui's shared QueueDeleteConfirmActions cluster (the
    // requests detail sheet renders the same cluster inline) — labels only.
    ConfirmDialog(
        title = if (bulk) {
            stringResource(Res.string.arrqueue_remove_selected_title)
        } else {
            stringResource(Res.string.arrqueue_remove_item_title, item?.title ?: "")
        },
        message = if (bulk) {
            stringResource(Res.string.arrqueue_remove_body_bulk)
        } else {
            stringResource(Res.string.arrqueue_remove_body_single)
        },
        onDismiss = onDismiss,
        dismissText = stringResource(Res.string.arrqueue_cancel),
        tone = ConfirmTone.DESTRUCTIVE,
        icon = Tabler.Outline.Trash,
        content = {
            QueueDeleteConfirmActions(
                onChoose = { blocklist, searchAgain ->
                    onConfirm(blocklist, searchAgain)
                    onDismiss()
                },
                removeOnlyLabel = stringResource(Res.string.arrqueue_remove_only),
                removeSearchLabel = stringResource(Res.string.arrqueue_remove_search),
                blocklistSearchLabel = stringResource(Res.string.arrqueue_blocklist_search),
            )
        },
    )
}

// ── Helpers ───────────────────────────────────────────────────────────────

private val ArrQueueItem.rowKey: String
    get() = "${serverKind.name}|$queueId|${serverId.ifEmpty { "_" }}"

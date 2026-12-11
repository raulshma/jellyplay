package com.raulshma.jellyplay.feature.arrqueue

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.State
import com.raulshma.jellyplay.core.concurrency.DEFAULT_FANOUT_PARALLELISM
import com.raulshma.jellyplay.core.concurrency.RefreshEpoch
import com.raulshma.jellyplay.core.concurrency.mapConcurrent
import com.raulshma.jellyplay.core.data.repository.ArrRepository
import com.raulshma.jellyplay.core.model.PendingConfirmation
import com.raulshma.jellyplay.core.model.SelectionState
import com.raulshma.jellyplay.core.model.arr.ArrQueueDeleteOptions
import com.raulshma.jellyplay.core.model.arr.ArrQueueItem
import com.raulshma.jellyplay.core.model.arr.ArrServiceSummary
import com.raulshma.jellyplay.core.model.arr.ArrServiceKind
import com.raulshma.jellyplay.core.ui.viewmodel.JellyPlayViewModel
import com.raulshma.jellyplay.core.ui.viewmodel.loadInto
import com.raulshma.jellyplay.core.ui.viewmodel.runBusyAction
import com.raulshma.jellyplay.feature.arrqueue.generated.resources.Res
import com.raulshma.jellyplay.feature.arrqueue.generated.resources.arrqueue_grab_sent
import com.raulshma.jellyplay.feature.arrqueue.generated.resources.arrqueue_import_sent
import com.raulshma.jellyplay.feature.arrqueue.generated.resources.arrqueue_unknown_error
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.sync.Semaphore

/**
 * Inline action dialog shown for a queue row. Drives a small confirmation
 * sheet offering "Remove" vs "Blocklist & Search".
 */
sealed interface ArrQueueAction {
    val item: ArrQueueItem?
    data class Delete(override val item: ArrQueueItem) : ArrQueueAction
    data class Grab(override val item: ArrQueueItem) : ArrQueueAction
    data class Import(override val item: ArrQueueItem) : ArrQueueAction
    /** Bulk delete: no single item; the dialog renders in bulk mode. */
    data object BulkDelete : ArrQueueAction {
        override val item: ArrQueueItem? = null
    }
}

/**
 * The arr-queue load STATUS — the sealed slot that replaced the former
 * `isLoading` / `error` pair (convention §1). A status slot BESIDE the
 * `queue` list, deliberately not payload-carrying: the repository queue
 * collector is a second writer of the list (it mirrors every emission,
 * including pre-load ones), so the payload cannot live on the phase
 * without breaking that mirror. The phase decides only which face renders
 * (spinner / error / empty / list — the screen folds in the beside-list's
 * emptiness exactly as the former fields were folded); the list itself
 * stays [ArrQueueUiState.queue] under every arm.
 *
 * Declared encodings, pinned in ArrQueueViewModelTest /
 * ArrQueueViewModelBulkFailureGapsTest:
 *
 *  - A failure whose exception carries NO message mints no [Failed] arm —
 *    the former `error = null` fell through to the empty/list face, so a
 *    null-message failure settles [Ready] (the message is not invented).
 *  - [Failed] is minted only at the settle, after the server-resolution
 *    tail — the former precedence (`isLoading` rung before the error) kept
 *    the spinner up BESIDE the parked error until that settle dropped the
 *    flag. The failure is held locally through [ArrQueueViewModel.refresh]
 *    so the phase stays [Loading] across the tail, exactly as the former
 *    ladder rendered it; minting instantly would flip the face to the
 *    error for that window.
 */
@Immutable
sealed interface ArrQueueLoadPhase {
    /** A refresh is in flight — spinner over an empty queue, pull-to-refresh over a populated one. */
    data object Loading : ArrQueueLoadPhase

    /** The last refresh settled — the empty face over an empty queue, the list over a populated one. */
    data object Ready : ArrQueueLoadPhase

    /** The last refresh failed with a message — the error face over an empty queue; invisible over a populated one, as the former stranded `error` was. */
    data class Failed(val message: String) : ArrQueueLoadPhase
}

@Immutable
data class ArrQueueUiState(
    val queue: List<ArrQueueItem> = emptyList(),
    val loadPhase: ArrQueueLoadPhase = ArrQueueLoadPhase.Ready,
    /**
     * No Radarr/Sonarr server resolved (neither Seerr-discovered nor manual) —
     * the feature's only gate (ADR-0019). False until the first resolution
     * lands, so a cold start never flashes the disabled state.
     */
    val noServers: Boolean = false,
    /** Stable row keys currently in selection mode. */
    val selection: SelectionState<String> = SelectionState(),
    val actionInProgress: Boolean = false,
    /** Inline action-confirmation machine behind [pendingAction]. */
    val actionConfirmation: PendingConfirmation<ArrQueueAction> = PendingConfirmation(),
) {
    /** Selection reads, delegated from the shared [SelectionState] algebra. */
    val selectedIds: Set<String>
        get() = selection.ids

    val selectionMode: Boolean
        get() = selection.active

    /** Inline action dialog to show, if any. */
    val pendingAction: ArrQueueAction?
        get() = actionConfirmation.item
}

class ArrQueueViewModel(
    private val arrRepository: ArrRepository,
) : JellyPlayViewModel() {

    private val _state = composeState(ArrQueueUiState())
    val state: State<ArrQueueUiState> = _state.asState()

    /**
     * One-shot action ack/failure feedback, screen-forward seam. Buffered,
     * single collector, never replayed — [ArrQueueScreen] resolves the
     * resource text (compose-resources suspend getString, args included) and
     * posts it to the shared UserMessageBus.
     */
    private val messageChannel = Channel<ArrQueueMessage>(Channel.BUFFERED)
    val messages: Flow<ArrQueueMessage> = messageChannel.receiveAsFlow()

    /**
     * The refresh poke's epoch. Every [refresh] bumps it synchronously at
     * entry, so a refresh still in flight when a newer one is issued is
     * stale: neither its failure arm nor its settle may land over the
     * newer refresh's state (the registry's R-FEAT-9 — formerly the stale
     * failure wrote its error into whatever list was current and its
     * settle read `isLoading = false` over the newer refresh). The
     * UpcomingCalendar guard, on the shared [RefreshEpoch] holder.
     *
     * Declared ABOVE the init block on purpose: the init refresh reads it,
     * and a property declared after an init block is still null while that
     * block runs (the FetchGovernor init-order trap).
     */
    private val refreshEpoch = RefreshEpoch()

    init {
        // Mirror the repository's queue flow into UI state. Empty until the
        // first successful refresh; safe to collect regardless of flag state.
        launch {
            arrRepository.queue().collect { items ->
                _state.value = _state.value.copy(queue = items)
            }
        }
        refresh()
    }

    fun refresh() {
        // Mint this poke's epoch BEFORE launching (the calendar capture):
        // a coroutine that runs only after a newer refresh bumped the
        // epoch finds itself stale at every write below, start included.
        val epoch = refreshEpoch.bump()
        launch {
            // The failure is held LOCAL to this refresh and minted as
            // Failed only at the settle below (still epoch-current): the
            // phase rides Loading through the server-resolution tail, as
            // the former isLoading-rung-before-error precedence rendered
            // it. A null message holds nothing (no Failed minted).
            var heldFailureText: String? = null
            loadInto(
                start = {
                    if (refreshEpoch.isCurrent(epoch)) {
                        _state.value = _state.value.copy(loadPhase = ArrQueueLoadPhase.Loading)
                    }
                },
                // The success arm is deliberately empty (the queue arrives
                // through the repository collector above); the failure arm
                // only records its message locally. The server gate settles
                // once after the ladder (the refresh already resolved the
                // servers, so this read rides the repository's cache).
                fetch = { arrRepository.refreshQueue() },
                onSuccess = { },
                onFailure = { e ->
                    if (refreshEpoch.isCurrent(epoch)) {
                        heldFailureText = e.message
                    }
                },
            )
            val summary = arrRepository.resolveServers().getOrDefault(ArrServiceSummary())
            if (refreshEpoch.isCurrent(epoch)) {
                _state.value = _state.value.copy(
                    // The settle mints the held failure as Failed; without
                    // one it folds Loading to Ready (a phase a concurrent
                    // writer moved past Loading stands, as the former
                    // flag-drop settle left it).
                    loadPhase = heldFailureText?.let { ArrQueueLoadPhase.Failed(it) }
                        ?: if (_state.value.loadPhase is ArrQueueLoadPhase.Loading) {
                            ArrQueueLoadPhase.Ready
                        } else {
                            _state.value.loadPhase
                        },
                    noServers = summary.isEmpty,
                )
            }
        }
    }

    // ── Selection ────────────────────────────────────────────────────────

    fun toggleSelection(item: ArrQueueItem) {
        _state.value = _state.value.copy(selection = _state.value.selection.toggled(item.rowKey))
    }

    fun clearSelection() {
        _state.value = _state.value.copy(selection = _state.value.selection.cleared())
    }

    fun selectAll() {
        _state.value = _state.value.copy(
            selection = _state.value.selection.selectAll(_state.value.queue.map { it.rowKey }),
        )
    }

    // ── Per-row actions ──────────────────────────────────────────────────

    fun showDeleteDialog(item: ArrQueueItem) {
        _state.value = _state.value.copy(actionConfirmation = _state.value.actionConfirmation.hold(ArrQueueAction.Delete(item)))
    }

    fun showBulkDeleteDialog() {
        _state.value = _state.value.copy(actionConfirmation = _state.value.actionConfirmation.hold(ArrQueueAction.BulkDelete))
    }

    fun showGrabDialog(item: ArrQueueItem) {
        _state.value = _state.value.copy(actionConfirmation = _state.value.actionConfirmation.hold(ArrQueueAction.Grab(item)))
    }

    fun showImportDialog(item: ArrQueueItem) {
        _state.value = _state.value.copy(actionConfirmation = _state.value.actionConfirmation.hold(ArrQueueAction.Import(item)))
    }

    /** Dismiss fold: the machine's in-flight guard, fed the site's [ArrQueueUiState.actionInProgress] flag. */
    fun dismissAction() {
        _state.value = _state.value.copy(actionConfirmation = _state.value.actionConfirmation.dismiss(_state.value.actionInProgress))
    }

    /**
     * The four queue commands' one guard ladder: raise
     * [ArrQueueUiState.actionInProgress] and clear the pending confirmation
     * BEFORE the repository call (clear-before-action — failure surfaces
     * through the message channel and never reopens the dialog), run the
     * single command, and dispatch its [Result] to EXACTLY ONE arm — the
     * caller's (optional) success arm, or the collapsed failure arm (Raw when
     * the exception carries a message, the unknown-error resource otherwise).
     * The busy flag settles in the runner's finally — after either arm, and
     * also on a throw or cancellation. The success arm defaults
     * to empty: the single-row delete's follow-up choreography lives in the
     * repository's deep [ArrRepository.deleteQueueRow], so the ladder call
     * has nothing to run on success.
     */
    private fun runQueueAction(
        action: suspend () -> Result<Unit>,
        onSuccess: suspend () -> Unit = {},
    ) {
        launch {
            runBusyAction(
                start = {
                    _state.value = _state.value.copy(actionInProgress = true, actionConfirmation = _state.value.actionConfirmation.clear())
                },
                action = action,
                onSuccess = { onSuccess() },
                onFailure = { e ->
                    messageChannel.trySend(e.message?.let { ArrQueueMessage.Raw(it) } ?: ArrQueueMessage.Error(Res.string.arrqueue_unknown_error))
                },
                settle = { _state.value = _state.value.copy(actionInProgress = false) },
            )
        }
    }

    /**
     * Deletes a single queue row. [blocklist] adds the release to the *arr
     * blocklist; [searchAgain] triggers a fresh search for a replacement —
     * the option mapping, replacement search and queue refresh are all the
     * repository's [ArrRepository.deleteQueueRow] deep member (the former
     * hand-copied choreography), so the guard ladder has no success arm left.
     */
    fun deleteItem(item: ArrQueueItem, blocklist: Boolean, searchAgain: Boolean) {
        runQueueAction(
            action = { arrRepository.deleteQueueRow(item, blocklist, searchAgain) },
        )
    }

    /**
     * Bounds [deleteSelected]'s search-again fan-out — same idiom and width
     * ([DEFAULT_FANOUT_PARALLELISM]) as WatchProgressHeatmapViewModel's
     * resolveSemaphore and MusicHomeViewModel's fetchSemaphore.
     */
    private val searchSemaphore = Semaphore(DEFAULT_FANOUT_PARALLELISM)

    /** Bulk-delete every selected row (same clear-before-action settle arm as [deleteItem]). */
    fun deleteSelected(blocklist: Boolean, searchAgain: Boolean) {
        val selected = _state.value.queue.filter { it.rowKey in _state.value.selectedIds }
        if (selected.isEmpty()) return
        runQueueAction(
            action = {
                arrRepository.deleteQueueItems(
                    selected,
                    ArrQueueDeleteOptions(
                        removeFromClient = true,
                        blocklist = blocklist,
                        skipRedownload = !searchAgain,
                    ),
                )
            },
            onSuccess = {
                if (searchAgain) {
                    // Per-item searches at bounded parallelism — a
                    // 30-row selection would otherwise pay 30 sequential
                    // round-trips while actionInProgress blocks
                    // further actions. mapConcurrent awaits every
                    // search before returning, so clearSelection()
                    // stays behind the whole fan-out; each searchForTmdb
                    // Result is discarded per item (a failed search never
                    // aborts the rest) and rows without a tmdbId are
                    // skipped. Grouped bulk search is not exposed by the
                    // repository.
                    searchSemaphore.mapConcurrent(selected) { item ->
                        item.tmdbId?.let { arrRepository.searchForTmdb(it, item.serverKind) }
                    }
                }
                clearSelection()
            },
        )
    }

    /** Grabs a failed queue row (same clear-before-action settle arm as [deleteItem]). */
    fun grabItem(item: ArrQueueItem) {
        runQueueAction(
            action = { arrRepository.grabQueueItem(item) },
            onSuccess = {
                messageChannel.trySend(ArrQueueMessage.Info(Res.string.arrqueue_grab_sent, listOf(item.title)))
                refresh()
            },
        )
    }

    /** Imports a queue row (same clear-before-action settle arm as [deleteItem]). */
    fun importItem(item: ArrQueueItem) {
        runQueueAction(
            action = { arrRepository.importQueueItem(item) },
            onSuccess = {
                messageChannel.trySend(ArrQueueMessage.Info(Res.string.arrqueue_import_sent, listOf(item.title)))
                refresh()
            },
        )
    }

    private val ArrQueueItem.rowKey: String
        get() = "${serverKind.name}|$queueId|${serverId.ifEmpty { "_" }}"
}

package com.raulshma.jellyplay.feature.admin.tasks

import androidx.compose.runtime.Immutable
import com.raulshma.jellyplay.core.data.log.Log
import com.raulshma.jellyplay.core.data.repository.AdminRepository
import com.raulshma.jellyplay.core.model.ScheduledTaskInfo
import com.raulshma.jellyplay.core.model.TaskState
import com.raulshma.jellyplay.core.ui.viewmodel.JellyPlayViewModel
import com.raulshma.jellyplay.core.ui.viewmodel.loadInto
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * The scheduled-tasks load STATUS — the sealed slot that replaced the former
 * `isLoading` / `isRefreshing` / `error` flag trio (convention §1). A status
 * slot BESIDE the `tasks` list, deliberately not payload-carrying: the
 * WebSocket collector below is a second writer of the list (it merges pushes
 * onto the REST snapshot, including pre-load ones), so the payload cannot
 * live on the phase without breaking that merge. The phase decides only
 * which face renders (spinner / error / list); the list itself stays
 * [ScheduledTasksState.tasks] under every arm, exactly as the former fields
 * coexisted.
 */
@Immutable
sealed interface ScheduledTasksLoadPhase {
    /** The cold (re)load is in flight — the full-screen spinner. */
    data object Loading : ScheduledTasksLoadPhase

    /**
     * A refresh burst was just requested — the PullToRefresh indicator over
     * the current [ScheduledTasksState.tasks]. DECLARED timing preserved
     * verbatim: [ScheduledTasksViewModel.refresh] raises this only
     * transiently — the underlying fetch is fire-and-forget (a freshly
     * launched coroutine) and the phase settles back to its prior arm before
     * the fetch lands (pinned in ScheduledTasksViewModelTest; fixing the
     * timing is a separate change).
     */
    data object Refreshing : ScheduledTasksLoadPhase

    /** The last cold load settled — the list face over [ScheduledTasksState.tasks]. */
    data object Ready : ScheduledTasksLoadPhase

    /** A load/fetch failed — the full-screen error ([message]); the task list stays beside the phase, unrendered. */
    data class Failed(val message: String?) : ScheduledTasksLoadPhase
}

data class ScheduledTasksState(
    val loadPhase: ScheduledTasksLoadPhase = ScheduledTasksLoadPhase.Loading,
    val tasks: List<ScheduledTaskInfo> = emptyList(),
)

class ScheduledTasksViewModel(
    private val adminRepository: AdminRepository,
) : JellyPlayViewModel() {

    private val _state = composeState(ScheduledTasksState())
    val state: ScheduledTasksState get() = _state.value

    private val hasRunningTasks = MutableStateFlow(false)

    init {
        loadTasks()
        observeRealtimeTasks()
    }

    fun loadTasks() {
        launch {
            // The arms settle the phase (the former final-update isLoading
            // settle folded into the arms; declared timing unification — see
            // loadInto: the old ladder fired the fetch fire-and-forget, so
            // the flag cleared before the fetch landed; the folded ladder
            // awaits it). Start raises Loading and drops any shown error
            // (the phase has no error arm to carry).
            loadTasksLadder(
                start = { _state.value = _state.value.copy(loadPhase = ScheduledTasksLoadPhase.Loading) },
                onSuccess = { tasks ->
                    applyTasks(tasks)
                    _state.value = _state.value.copy(loadPhase = ScheduledTasksLoadPhase.Ready)
                },
                onFailure = { e ->
                    logTasksFailure(e)
                    _state.value = _state.value.copy(
                        // A null-message failure mints no Failed — the former
                        // `error = null` fell through to the list face (the
                        // task list stays beside the phase either way).
                        loadPhase = e.message?.let { ScheduledTasksLoadPhase.Failed(it) }
                            ?: ScheduledTasksLoadPhase.Ready,
                    )
                },
            )
        }
    }

    fun refresh() {
        launch {
            val priorPhase = _state.value.loadPhase
            _state.value = _state.value.copy(loadPhase = ScheduledTasksLoadPhase.Refreshing)
            fetchTasks()
            // Fire-and-forget timing PRESERVED verbatim (declared): the
            // fetch above was launched, not awaited, so the phase settles
            // back to its prior arm before the fetch lands — the former
            // `isRefreshing = false` right after the fetchTasks() call
            // (pinned in ScheduledTasksViewModelTest). The settle is guarded
            // so an eagerly-run fetch that already moved the phase past
            // Refreshing is not rewound.
            _state.value = _state.value.copy(
                loadPhase = if (_state.value.loadPhase is ScheduledTasksLoadPhase.Refreshing) {
                    priorPhase
                } else {
                    _state.value.loadPhase
                },
            )
        }
    }

    private fun fetchTasks() {
        launch {
            // No start flags: refresh raises its own Refreshing around this
            // call (and awaits nothing — its legacy fire-and-forget shape).
            // Settle rules mirror the former field writes exactly: a success
            // lands the list but never clears a shown error (Ready stays
            // Ready, Failed keeps its face; Loading/Refreshing settle Ready
            // as the fetch's own in-flight phase ends), a failure raises
            // Failed over whatever face was showing — except under Loading,
            // where the former parked error sat invisible under the spinner
            // and the cold load's own settle decided the face, and except a
            // null-message failure, whose former `error = null` write
            // cleared to the list face (Ready) rather than minting Failed.
            loadTasksLadder(
                start = { },
                onSuccess = { tasks ->
                    applyTasks(tasks)
                    _state.value = _state.value.copy(
                        loadPhase = when (_state.value.loadPhase) {
                            ScheduledTasksLoadPhase.Loading,
                            ScheduledTasksLoadPhase.Refreshing,
                            -> ScheduledTasksLoadPhase.Ready
                            else -> _state.value.loadPhase
                        },
                    )
                },
                onFailure = { e ->
                    logTasksFailure(e)
                    if (_state.value.loadPhase !is ScheduledTasksLoadPhase.Loading) {
                        _state.value = _state.value.copy(
                            // Null message: the former `error = null` write
                            // cleared any shown failure to the list face —
                            // Ready, no Failed minted.
                            loadPhase = e.message?.let { ScheduledTasksLoadPhase.Failed(it) }
                                ?: ScheduledTasksLoadPhase.Ready,
                        )
                    }
                },
            )
        }
    }

    /** The shared (fetch, arms) pair both task ladders dispatch. */
    private suspend fun loadTasksLadder(
        start: () -> Unit,
        onSuccess: suspend (List<ScheduledTaskInfo>) -> Unit,
        onFailure: suspend (Throwable) -> Unit,
    ) {
        loadInto(
            start = start,
            fetch = { adminRepository.getScheduledTasks(isHidden = false) },
            onSuccess = onSuccess,
            onFailure = onFailure,
        )
    }

    private fun applyTasks(tasks: List<ScheduledTaskInfo>) {
        _state.value = _state.value.copy(tasks = tasks)
        hasRunningTasks.value = tasks.any { it.state == TaskState.RUNNING }
    }

    private fun logTasksFailure(e: Throwable) {
        Log.e("ScheduledTasks", "Failed to fetch tasks", e)
    }

    /**
     * Live task updates over WebSocket (`ScheduledTasksInfo` push). Replaces the
     * prior REST polling loop, which could not deliver progress faster than its
     * 2s interval.
     *
     * Rather than wholesale-replacing the task list (which would discard fields
     * a given server build may omit from the WS payload, causing the "last run"
     * row and trigger chips to flicker off), each WS push is merged onto the
     * REST-loaded snapshot by [ScheduledTaskInfo.key]: WS values win for the
     * live fields (state, progress), and REST values are retained for any field
     * the WS push leaves blank. This mirrors how jellyfin-web's cache behaves
     * in practice — the server's WS TaskInfo is normally complete, but merging
     * is robust against partial pushes across server versions.
     *
     * Hidden tasks are filtered out to match the REST `isHidden = false` fetch.
     */
    private fun observeRealtimeTasks() {
        launch {
            adminRepository.scheduledTasks.collect { stamped ->
                val wsTasks = stamped.value
                val existingByKey = _state.value.tasks.associateBy { it.key }
                val merged = wsTasks
                    .filter { !it.isHidden }
                    .map { ws ->
                        val rest = existingByKey[ws.key]
                        if (rest == null) {
                            ws
                        } else {
                            rest.copy(
                                state = ws.state,
                                currentProgressPercentage = ws.currentProgressPercentage,
                                // Refresh last-run + name/description/category only when
                                // the WS push actually carries a value; otherwise keep
                                // the REST snapshot's richer data.
                                lastExecutionResult = ws.lastExecutionResult ?: rest.lastExecutionResult,
                                name = ws.name.ifBlank { rest.name },
                                description = ws.description ?: rest.description,
                                category = ws.category ?: rest.category,
                                triggers = ws.triggers.ifEmpty { rest.triggers },
                            )
                        }
                    }
                _state.value = _state.value.copy(tasks = merged)
                hasRunningTasks.value = merged.any { it.state == TaskState.RUNNING }
            }
        }
    }

    fun startTask(taskId: String) {
        launch {
            adminRepository.startTask(taskId)
            // The WS push overlays the new state within ~1s; refresh once to
            // populate immediately rather than waiting for the next push.
            fetchTasks()
        }
    }

    fun cancelTask(taskId: String) {
        launch {
            adminRepository.cancelTask(taskId)
            fetchTasks()
        }
    }
}


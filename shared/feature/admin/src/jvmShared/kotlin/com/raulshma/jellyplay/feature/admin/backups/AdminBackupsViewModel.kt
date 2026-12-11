package com.raulshma.jellyplay.feature.admin.backups

import androidx.compose.runtime.Immutable
import com.raulshma.jellyplay.core.concurrency.PollSpec
import com.raulshma.jellyplay.core.concurrency.boundedPoll
import com.raulshma.jellyplay.core.concurrency.runCatchingRethrowingCancellation
import com.raulshma.jellyplay.core.data.error.UserErrorMessages
import com.raulshma.jellyplay.core.data.repository.AdminBackupRepository
import com.raulshma.jellyplay.core.data.repository.AuthRepository
import com.raulshma.jellyplay.core.model.BackupComponentOptions
import com.raulshma.jellyplay.core.model.ServerBackup
import com.raulshma.jellyplay.core.ui.viewmodel.JellyPlayViewModel
import com.raulshma.jellyplay.core.ui.viewmodel.loadInto
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.StateFlow

/**
 * The backups screen's phases between "restore fired" and "usable session
 * again". The restore endpoint answers 204 and the server restarts
 * immediately with no progress payload — [Restoring] covers the downtime
 * poll, [Reconnecting] the standard session-recovery pass once the server
 * answers again, and the terminal outcomes [Complete] / [ServerUnreachable]
 * are phase variants (v0.11.10 cohort: they used to be two one-shot
 * Booleans beside the phase, so `Restoring && restoreComplete` was
 * representable and readers had to 3-way-combine).
 */
@Immutable
sealed interface RestorePhase {
    data object Idle : RestorePhase
    data object Restoring : RestorePhase
    data object Reconnecting : RestorePhase

    /** One-shot success feedback after the poll-and-reconnect ladder completes. */
    data object Complete : RestorePhase

    /**
     * The restore fired but the server never answered the health probe
     * again — the screen renders the localized unreachable-server message
     * (the VM carries no user-facing text). Cleared by the error screen's
     * retry ([AdminBackupsViewModel.loadBackups]) or the next restore.
     */
    data object ServerUnreachable : RestorePhase
}

/**
 * The backups list-load STATUS — the sealed slot that replaced the former
 * `isLoading` / `isRefreshing` / `error` trio (convention §1), beside the
 * already-sealed [RestorePhase] (this slot does not merge or migrate the
 * restore machine; the two are orthogonal lifecycles the screen reads in
 * rung order). A status slot BESIDE the `backups` list, not
 * payload-carrying: [AdminBackupsViewModel.fetchSnapshot] is shared by
 * the load, create and restore ladders, and its arms historically never
 * touched the loading flags or cleared a shown error — the list and the
 * supported-gate settle beside the phase under every arm, so a stranded
 * [Failed] survives a shared-fetch success exactly as the former
 * stranded `error` did.
 *
 * Declared encodings, pinned in AdminBackupsViewModelTest:
 *
 *  - **Restore interplay preserved verbatim:** the load start clears
 *    [RestorePhase.ServerUnreachable] to Idle but pins
 *    [RestorePhase.Complete] standing (the success banner waits for the
 *    next restore) across the whole reload.
 *  - [Refreshing] is raised only from [Ready] (the Devices precedent):
 *    a refresh issued over [Failed] keeps the error face until the fetch
 *    settles, matching the former behavior where the unread
 *    `isRefreshing` never displaced a shown error. Because the shared
 *    fetch's success arm never cleared the error, no delta arises on
 *    settle — [Failed] simply stands.
 *  - A shared-fetch failure under [Loading] parks invisibly (the
 *    ScheduledTasks fold): the cold load's own settle decides the face.
 *  - A failure whose exception carries NO message mints no [Failed] —
 *    the former `error = null` fell through to the content/unsupported
 *    face, so a null-message load failure settles [Ready] and a
 *    null-message shared-fetch failure clears to [Ready].
 */
@Immutable
sealed interface AdminBackupsLoadPhase {
    /** A cold (re)load is in flight — the full-screen spinner (below the restore ladder's rung). */
    data object Loading : AdminBackupsLoadPhase

    /** A refresh is in flight over a settled list — raised only from [Ready]; the content face stands beneath it, as the former unread `isRefreshing` left it. */
    data object Refreshing : AdminBackupsLoadPhase

    /** The last load settled — the content / unsupported / unreachable faces over the fields beside the phase. */
    data object Ready : AdminBackupsLoadPhase

    /** A load or shared fetch failed with a message — the error face (below the restore ladder and the unsupported gate, as the former `error` was). */
    data class Failed(val message: String) : AdminBackupsLoadPhase
}

/**
 * The former `error = null` writes, as one fold: a shown [Failed] clears
 * to [Ready]; every other phase is preserved (those writes never touched
 * the loading flags).
 */
private fun AdminBackupsState.errorCleared(): AdminBackupsState =
    if (loadPhase is AdminBackupsLoadPhase.Failed) {
        copy(loadPhase = AdminBackupsLoadPhase.Ready)
    } else {
        this
    }

@Immutable
data class AdminBackupsState(
    val loadPhase: AdminBackupsLoadPhase = AdminBackupsLoadPhase.Loading,
    val backups: List<ServerBackup> = emptyList(),
    /** False when the server has no backup service (GET /Backup 404) — the feature hides. */
    val isSupported: Boolean = true,
    /** Create request in flight (create is synchronous: the response is the manifest). */
    val isCreating: Boolean = false,
    val restorePhase: RestorePhase = RestorePhase.Idle,
)

class AdminBackupsViewModel(
    private val backupRepository: AdminBackupRepository,
    private val authRepository: AuthRepository,
) : JellyPlayViewModel() {

    private val _state = stateFlow(AdminBackupsState())
    val state: StateFlow<AdminBackupsState> = _state.flow

    init {
        loadBackups()
    }

    fun loadBackups() {
        launch {
            loadInto(
                start = {
                    // The unreachable-server outcome clears here too: the
                    // error screen's retry lands on this ladder, and a stale
                    // outcome would otherwise own the UI forever (the restore
                    // ladder is unreachable behind the error screen).
                    // Complete deliberately survives (legacy behavior — the
                    // success banner waits for the next restore).
                    _state.update {
                        it.copy(
                            loadPhase = AdminBackupsLoadPhase.Loading,
                            restorePhase = if (it.restorePhase == RestorePhase.ServerUnreachable) {
                                RestorePhase.Idle
                            } else {
                                it.restorePhase
                            },
                        )
                    }
                },
                fetch = { runCatchingRethrowingCancellation { backupRepository.getBackupsSnapshot().getOrThrow() } },
                onSuccess = { snapshot ->
                    _state.update {
                        it.copy(
                            loadPhase = AdminBackupsLoadPhase.Ready,
                            backups = snapshot.backups,
                            isSupported = snapshot.supportsBackups,
                        )
                    }
                },
                onFailure = { e ->
                    _state.update {
                        it.copy(
                            loadPhase = e.message?.let { AdminBackupsLoadPhase.Failed(it) }
                                ?: AdminBackupsLoadPhase.Ready,
                        )
                    }
                },
            )
        }
    }

    fun refresh() {
        launch {
            // Raised only from Ready (the Devices fold): over Failed the
            // error face stands for the flight, over Loading the cold
            // load keeps the spinner — in both cases the shared fetch
            // below still runs and settles beside the standing phase.
            val priorPhase = _state.value.loadPhase
            if (priorPhase is AdminBackupsLoadPhase.Ready) {
                _state.update { it.copy(loadPhase = AdminBackupsLoadPhase.Refreshing) }
            }
            fetchSnapshot()
            // The settle folds a still-standing Refreshing back to its
            // prior arm (Ready); a Failed/Ready the fetch's own failure
            // arm minted stands, as the former flag-drop did.
            _state.update {
                it.copy(
                    loadPhase = if (it.loadPhase is AdminBackupsLoadPhase.Refreshing) {
                        priorPhase
                    } else {
                        it.loadPhase
                    },
                )
            }
        }
    }

    /** The shared fetch both list ladders dispatch (ScheduledTasksViewModel's shape). */
    private suspend fun fetchSnapshot() {
        loadInto(
            start = { },
            fetch = { runCatchingRethrowingCancellation { backupRepository.getBackupsSnapshot().getOrThrow() } },
            // Success lands the snapshot BESIDE the phase and never clears
            // a shown failure — the former arms wrote only the list fields.
            onSuccess = { snapshot ->
                _state.update {
                    it.copy(backups = snapshot.backups, isSupported = snapshot.supportsBackups)
                }
            },
            onFailure = { e ->
                val message = e.message
                _state.update {
                    it.copy(
                        loadPhase = when {
                            // Under Loading the failure parks invisibly —
                            // the cold load's own settle decides the face
                            // (the ScheduledTasks fold, phase KDoc).
                            it.loadPhase is AdminBackupsLoadPhase.Loading -> it.loadPhase
                            message != null -> AdminBackupsLoadPhase.Failed(message)
                            // A null message wrote `error = null` formerly,
                            // clearing any shown failure.
                            else -> AdminBackupsLoadPhase.Ready
                        },
                    )
                }
            },
        )
    }

    /**
     * Runs a backup with the dialog's component selection. Create is
     * synchronous — the response IS the new archive's manifest — so the only
     * follow-up is a list refresh.
     */
    fun createBackup(options: BackupComponentOptions) {
        if (_state.value.isCreating) return
        launch {
            _state.update { it.errorCleared().copy(isCreating = true) }
            val result = backupRepository.createBackup(options)
            if (result.isSuccess) {
                _state.update { it.copy(isCreating = false) }
                fetchSnapshot()
            } else {
                _state.update {
                    it.copy(
                        isCreating = false,
                        loadPhase = AdminBackupsLoadPhase.Failed(
                            UserErrorMessages.resolve(result, "unknown error"),
                        ),
                    )
                }
            }
        }
    }

    /**
     * The restore ladder: fire-and-forget 204 → poll `/System/Info/Public`
     * (the address-failover health probe) until the server answers again →
     * re-auth/reconnect via the standard session-restore path → refresh the
     * list. The phase gates re-entry: a restore in flight refuses a second.
     */
    fun restoreBackup(archiveFileName: String) {
        if (_state.value.restorePhase != RestorePhase.Idle &&
            _state.value.restorePhase != RestorePhase.ServerUnreachable
        ) return
        launch {
            _state.update { it.errorCleared().copy(restorePhase = RestorePhase.Restoring) }
            val fired = backupRepository.restoreBackup(archiveFileName)
            if (fired.isFailure) {
                _state.update {
                    it.copy(
                        restorePhase = RestorePhase.Idle,
                        loadPhase = AdminBackupsLoadPhase.Failed(
                            UserErrorMessages.resolve(fired, "unknown error"),
                        ),
                    )
                }
                return@launch
            }
            if (awaitServerRestart()) {
                _state.update { it.copy(restorePhase = RestorePhase.Reconnecting) }
                authRepository.restoreSession()
                fetchSnapshot()
                _state.update { it.copy(restorePhase = RestorePhase.Complete) }
            } else {
                _state.update { it.copy(restorePhase = RestorePhase.ServerUnreachable) }
            }
        }
    }

    /**
     * Polls the health probe until the restarting server answers again. The
     * probe is the address-failover machinery's reachability check
     * (`GET /System/Info/Public` against the exact address — never rerouted
     * to an alternate while the server is down). One [boundedPoll]
     * registration: [PollSpec.initialDelayMs] keeps the downtime gap
     * BEFORE the first probe (the server needs its 3s to restart — probing
     * straight after the 204 is known-useless), the round cap is the
     * downtime budget.
     */
    private suspend fun awaitServerRestart(): Boolean {
        val address = authRepository.currentServer.first()?.address ?: return false
        return boundedPoll(
            PollSpec(
                intervalMs = RESTORE_POLL_INTERVAL_MS,
                maxAttempts = RESTORE_POLL_ATTEMPTS,
                initialDelayMs = RESTORE_POLL_INTERVAL_MS,
            ),
        ) { if (authRepository.probeServer(address).isSuccess) true else null } == true
    }

    private companion object {
        /** Restore downtime budget: 60 probes × 3 s ≈ 3 minutes of restart. */
        const val RESTORE_POLL_ATTEMPTS = 60
        const val RESTORE_POLL_INTERVAL_MS = 3_000L
    }
}

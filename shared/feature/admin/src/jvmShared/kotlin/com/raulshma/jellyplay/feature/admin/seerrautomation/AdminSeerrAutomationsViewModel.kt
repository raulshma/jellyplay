package com.raulshma.jellyplay.feature.admin.seerrautomation

import androidx.compose.runtime.Immutable
import com.raulshma.jellyplay.core.network.api.JellyPlaySeerrAuditEntry
import com.raulshma.jellyplay.core.network.api.JellyPlaySeerrAutomationsRoutes
import com.raulshma.jellyplay.core.ui.viewmodel.JellyPlayViewModel
import com.raulshma.jellyplay.core.ui.viewmodel.loadInto
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** The automations admin snapshot (audit rows + last run tally). */
@Immutable
data class AdminSeerrAutomationsUiState(
    val audit: List<JellyPlaySeerrAuditEntry> = emptyList(),
    val loading: Boolean = false,
    val lastRunSummary: String? = null,
)

/**
 * Admin Seerr automations: loads the permission audit and runs
 * the import/sync cores on demand (the scheduled tasks run them daily).
 */
class AdminSeerrAutomationsViewModel(
    private val automationsRoutes: JellyPlaySeerrAutomationsRoutes,
) : JellyPlayViewModel() {

    private val _state = MutableStateFlow(AdminSeerrAutomationsUiState(loading = true))
    val state: StateFlow<AdminSeerrAutomationsUiState> = _state.asStateFlow()

    init {
        refreshAudit()
    }

    fun refreshAudit() {
        launch {
            // Canonical per-arm settle: the former ladder's single update
            // after `getOrNull().orEmpty()` published the rows (or an empty
            // list on failure) and dropped the flag in one write.
            loadInto(
                start = { _state.update { it.copy(loading = true) } },
                fetch = { automationsRoutes.getSeerrPermissionAudit() },
                onSuccess = { rows ->
                    _state.update { it.copy(audit = rows, loading = false) }
                },
                onFailure = {
                    _state.update { it.copy(audit = emptyList(), loading = false) }
                },
            )
        }
    }

    fun importUsers() {
        launch {
            // Per-arm settle as in refreshAudit: a failure's `getOrNull()`
            // settled with a null summary (clearing any prior one), and the
            // nested refreshAudit() re-raised the flag on either outcome —
            // preserved here as the post-ladder call both arms fall through to.
            loadInto(
                start = { _state.update { it.copy(loading = true) } },
                fetch = { automationsRoutes.importSeerrUsers() },
                onSuccess = { created ->
                    _state.update {
                        it.copy(
                            loading = false,
                            lastRunSummary = "import:$created",
                        )
                    }
                },
                onFailure = {
                    _state.update {
                        it.copy(
                            loading = false,
                            lastRunSummary = null,
                        )
                    }
                },
            )
            refreshAudit()
        }
    }

    fun syncWatchlist() {
        launch {
            loadInto(
                start = { _state.update { it.copy(loading = true) } },
                fetch = { automationsRoutes.syncSeerrWatchlist() },
                onSuccess = { (added, removed) ->
                    _state.update {
                        it.copy(
                            loading = false,
                            lastRunSummary = "sync:$added/$removed",
                        )
                    }
                },
                onFailure = {
                    _state.update {
                        it.copy(
                            loading = false,
                            lastRunSummary = null,
                        )
                    }
                },
            )
        }
    }
}

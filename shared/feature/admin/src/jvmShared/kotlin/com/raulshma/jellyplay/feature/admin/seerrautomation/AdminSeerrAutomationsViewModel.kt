package com.raulshma.jellyplay.feature.admin.seerrautomation

import androidx.compose.runtime.Immutable
import com.raulshma.jellyplay.core.network.api.JellyPlaySeerrAuditEntry
import com.raulshma.jellyplay.core.network.api.JellyPlaySeerrAutomationsRoutes
import com.raulshma.jellyplay.core.ui.viewmodel.JellyPlayViewModel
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
 * Admin Seerr automations (Wave 3.6): loads the permission audit and runs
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
            _state.update { it.copy(loading = true) }
            val rows = automationsRoutes.getSeerrPermissionAudit().getOrNull().orEmpty()
            _state.update { it.copy(audit = rows, loading = false) }
        }
    }

    fun importUsers() {
        launch {
            _state.update { it.copy(loading = true) }
            val created = automationsRoutes.importSeerrUsers().getOrNull()
            _state.update {
                it.copy(
                    loading = false,
                    lastRunSummary = created?.let { count -> "import:$count" },
                )
            }
            refreshAudit()
        }
    }

    fun syncWatchlist() {
        launch {
            _state.update { it.copy(loading = true) }
            val result = automationsRoutes.syncSeerrWatchlist().getOrNull()
            _state.update {
                it.copy(
                    loading = false,
                    lastRunSummary = result?.let { (added, removed) -> "sync:$added/$removed" },
                )
            }
        }
    }
}

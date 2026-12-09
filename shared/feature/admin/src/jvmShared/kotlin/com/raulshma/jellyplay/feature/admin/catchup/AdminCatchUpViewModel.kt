package com.raulshma.jellyplay.feature.admin.catchup

import androidx.compose.runtime.Immutable
import com.raulshma.jellyplay.core.data.repository.CatchUpRepository
import com.raulshma.jellyplay.core.model.CatchUpAction
import com.raulshma.jellyplay.core.model.CatchUpEntry
import com.raulshma.jellyplay.core.model.CatchUpSummary
import com.raulshma.jellyplay.core.ui.viewmodel.JellyPlayViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Admin Catch Up snapshot: the filtered feed + the summary fences. */
@Immutable
data class AdminCatchUpUiState(
    val entries: List<CatchUpEntry> = emptyList(),
    val summary: CatchUpSummary? = null,
    val actionFilter: CatchUpAction? = null,
    val search: String = "",
)

/**
 * Admin Catch Up feed + summary (Wave 4.3): reads the plugin log through
 * [CatchUpRepository] with action/search filters (admin sees every user).
 */
class AdminCatchUpViewModel(
    private val catchUpRepository: CatchUpRepository,
) : JellyPlayViewModel() {

    private val _state = MutableStateFlow(AdminCatchUpUiState())
    val state: StateFlow<AdminCatchUpUiState> = _state.asStateFlow()

    init {
        refresh()
    }

    fun setActionFilter(action: CatchUpAction?) {
        _state.value = _state.value.copy(actionFilter = action)
        refreshFeed()
    }

    fun setSearch(search: String) {
        _state.value = _state.value.copy(search = search)
        refreshFeed()
    }

    fun refresh() {
        scope.launch {
            _state.value = _state.value.copy(summary = catchUpRepository.summary())
        }
        refreshFeed()
    }

    private fun refreshFeed() {
        val current = _state.value
        scope.launch {
            val entries = catchUpRepository.feed(
                action = current.actionFilter,
                search = current.search.takeIf { it.isNotBlank() },
                limit = 200,
            )
            // Guard against a slower earlier pull overwriting the latest filters.
            if (_state.value.actionFilter == current.actionFilter && _state.value.search == current.search) {
                _state.value = _state.value.copy(entries = entries)
            }
        }
    }
}

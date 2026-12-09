package com.raulshma.jellyplay.feature.admin.hiddencontent

import androidx.compose.runtime.Immutable
import com.raulshma.jellyplay.core.data.repository.AdminRepository
import com.raulshma.jellyplay.core.data.repository.DetailFeed
import com.raulshma.jellyplay.core.data.repository.HiddenContentRepository
import com.raulshma.jellyplay.core.data.repository.LibraryFeed
import com.raulshma.jellyplay.core.model.HiddenContentEntry
import com.raulshma.jellyplay.core.model.HiddenScope
import com.raulshma.jellyplay.core.model.HiddenTargetType
import com.raulshma.jellyplay.core.model.LibraryFilters
import com.raulshma.jellyplay.core.model.ManagedUser
import com.raulshma.jellyplay.core.model.MediaItem
import com.raulshma.jellyplay.core.model.hiddenTargetTypeFor
import com.raulshma.jellyplay.core.ui.viewmodel.JellyPlayViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** The admin cross-user editor snapshot (Wave 3.2). */
@Immutable
data class AdminHiddenUiState(
    val users: List<ManagedUser> = emptyList(),
    val selectedUserId: String? = null,
    val entries: List<HiddenContentEntry> = emptyList(),
    val items: Map<String, MediaItem> = emptyMap(),
    val editUnlocked: Boolean = false,
    val searchQuery: String = "",
    val searchResults: List<MediaItem> = emptyList(),
    val loading: Boolean = false,
    /** The clear-all confirmation slot (cleared before the write dispatches). */
    val clearConfirmPending: Boolean = false,
)

/**
 * Admin cross-user Hidden Content editor (Wave 3.2): pick a user, review
 * their hidden list (read-only until Edit is unlocked), unhide/clear, or
 * hide a library title for them via search. All writes ride the plugin's
 * admin routes through [HiddenContentRepository]; a null list (gated off /
 * old plugin) renders the empty state, never an error.
 */
class AdminHiddenContentViewModel(
    private val adminRepository: AdminRepository,
    private val hiddenRepository: HiddenContentRepository,
    private val detailFeed: DetailFeed,
    private val libraryFeed: LibraryFeed,
) : JellyPlayViewModel() {

    private val _state = MutableStateFlow(AdminHiddenUiState())
    val state: StateFlow<AdminHiddenUiState> = _state.asStateFlow()

    init {
        loadUsers()
    }

    private fun loadUsers() {
        scope.launch {
            _state.update { it.copy(loading = true) }
            val users = adminRepository.getUsersOverview().getOrNull()?.users.orEmpty()
            _state.update { it.copy(users = users, loading = false) }
        }
    }

    fun selectUser(userId: String) {
        _state.update { it.copy(selectedUserId = userId, editUnlocked = false, searchResults = emptyList(), searchQuery = "") }
        loadEntries(userId)
    }

    fun setEditUnlocked(unlocked: Boolean) {
        _state.update { it.copy(editUnlocked = unlocked) }
    }

    fun setSearchQuery(query: String) {
        _state.update { it.copy(searchQuery = query) }
        if (query.isBlank()) {
            _state.update { it.copy(searchResults = emptyList()) }
            return
        }
        scope.launch {
            val results = libraryFeed.search(query.trim(), LibraryFilters(), limit = 20, startIndex = 0)
                .getOrNull()?.items.orEmpty()
            // A newer keystroke superseded this search — only the latest lands.
            if (_state.value.searchQuery == query) {
                _state.update { it.copy(searchResults = results) }
            }
        }
    }

    fun hideForSelected(item: MediaItem) {
        val userId = _state.value.selectedUserId ?: return
        if (!_state.value.editUnlocked) return
        val type = hiddenTargetTypeFor(item.mediaType) ?: HiddenTargetType.ITEM
        scope.launch {
            hiddenRepository.adminHide(userId, item.id, type, HiddenScope.GLOBAL, item.seriesId)
            loadEntries(userId)
        }
    }

    fun unhide(entry: HiddenContentEntry) {
        val userId = _state.value.selectedUserId ?: return
        if (!_state.value.editUnlocked) return
        scope.launch {
            hiddenRepository.adminUnhide(userId, entry.itemId, entry.scope)
            loadEntries(userId)
        }
    }

    fun openClearConfirm() {
        if (_state.value.editUnlocked) _state.update { it.copy(clearConfirmPending = true) }
    }

    fun dismissClearConfirm() {
        _state.update { it.copy(clearConfirmPending = false) }
    }

    fun clearAll() {
        // The visibility slot clears BEFORE the write dispatches.
        _state.update { it.copy(clearConfirmPending = false) }
        val userId = _state.value.selectedUserId ?: return
        if (!_state.value.editUnlocked) return
        scope.launch {
            hiddenRepository.adminClear(userId)
            loadEntries(userId)
        }
    }

    private fun loadEntries(userId: String) {
        scope.launch {
            _state.update { it.copy(loading = true) }
            val entries = hiddenRepository.adminList(userId).orEmpty()
            val items = mutableMapOf<String, MediaItem>()
            for (entry in entries) {
                detailFeed.getMediaDetail(entry.itemId, force = false)
                    .getOrNull()?.item?.let { items[entry.itemId] = it }
            }
            if (_state.value.selectedUserId == userId) {
                _state.update { it.copy(entries = entries, items = items, loading = false) }
            }
        }
    }
}

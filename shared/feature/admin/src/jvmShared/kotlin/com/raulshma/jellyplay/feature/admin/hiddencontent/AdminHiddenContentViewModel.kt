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
import com.raulshma.jellyplay.core.ui.viewmodel.IdEnricher
import com.raulshma.jellyplay.core.ui.viewmodel.JellyPlayViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** The admin cross-user editor snapshot. */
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
 * Admin cross-user Hidden Content editor: pick a user, review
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

    /**
     * Metadata resolved so far, id → item, cached across [loadEntries] calls
     * (pruned to the selected user's current entries on every reconcile).
     *
     * Declared delta (the cross-call cache): pre-adoption every load —
     * including each unhide/hide/clear mutation's reload — re-fetched every
     * entry's detail fresh, so server-side metadata changes surfaced on the
     * next load. Now an id's metadata is fetched once for this ViewModel's
     * lifetime (until the id leaves the list and returns), trading that
     * per-call freshness for no repeated fetches.
     */
    private val resolvedItems = mutableMapOf<String, MediaItem>()

    /** The entries of the latest landed load — the rows the publish renders. */
    private var publishedEntries: List<HiddenContentEntry> = emptyList()
    private var hydrateJob: Job? = null
    private var loadJob: Job? = null

    /**
     * The hydration pass — the HiddenContentViewModel template: one detail
     * fetch at a time (concurrency 1; the pre-adoption loop was sequential
     * too), the [IdEnricher.Retry.NEVER] failed-id latch, and a cancel of
     * the previous pass on every reconcile supersession.
     *
     * Loading is deliberately first-settle (the twin
     * HiddenContentViewModel's semantics, unlike VideoBookmarksViewModel's
     * settle-counted fall): reconcile publishes the entries at once (with
     * cache-resolved items only), raises loading while missing ids
     * hydrate, and the FIRST settle — a merge or a swallowed failure —
     * drops it via merge/onSettled even while later ids of the pass are
     * still pending.
     */
    private val hydrater = IdEnricher<String, MediaItem>(
        scope = scope,
        concurrency = 1,
        retry = IdEnricher.Retry.NEVER,
        fetch = { id -> detailFeed.getMediaDetail(id, force = false).getOrNull()?.item },
        merge = { id, item ->
            resolvedItems[id] = item
            publish(loading = false)
        },
    )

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
        // Supersession: a newer load cancels the previous load coroutine (its
        // entries fetch included), and reconcile cancels the previous
        // hydration pass — replacing the pre-adoption end-of-loop stale
        // guard on the publish. The selection check below remains for the
        // entries phase only: a mutation reload can land after the admin
        // has switched users, and must not reconcile the old user's entries
        // under the new selection.
        loadJob?.cancel()
        loadJob = scope.launch {
            _state.update { it.copy(loading = true) }
            val entries = hiddenRepository.adminList(userId).orEmpty()
            if (_state.value.selectedUserId == userId) {
                reconcile(entries)
            }
        }
    }

    private fun reconcile(entries: List<HiddenContentEntry>) {
        prune(entries.map { it.itemId }.toSet())
        publishedEntries = entries
        publish(loading = false)
        val missing = entries.map { it.itemId }.distinct()
            .filter { it !in resolvedItems && !hydrater.hasFailed(it) }
        if (missing.isEmpty()) return
        publish(loading = true)
        hydrateJob?.cancel()
        hydrateJob = hydrater.enrich(
            ids = missing,
            onSettled = { publish(loading = false) },
        )
    }

    private fun prune(ids: Set<String>) {
        resolvedItems.keys.retainAll(ids)
        hydrater.pruneFailures(ids)
    }

    private fun publish(loading: Boolean) {
        _state.update { current ->
            current.copy(
                entries = publishedEntries,
                items = resolvedItems.toMap(),
                loading = loading,
            )
        }
    }
}

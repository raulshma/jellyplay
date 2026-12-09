package com.raulshma.jellyplay.feature.home

import androidx.compose.runtime.Immutable
import com.raulshma.jellyplay.core.data.repository.DetailFeed
import com.raulshma.jellyplay.core.data.repository.LeavingSoonRepository
import com.raulshma.jellyplay.core.data.repository.MediaTagStore
import com.raulshma.jellyplay.core.model.LeavingSoonEntry
import com.raulshma.jellyplay.core.model.MediaItem
import com.raulshma.jellyplay.core.ui.viewmodel.JellyPlayViewModel
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/** One hydrated leaving-soon row (entry + library item when resolved). */
@Immutable
data class LeavingSoonRow(
    val entry: LeavingSoonEntry,
    val item: MediaItem? = null,
)

/** Leaving Soon screen phases (sealed — no parked flags). */
@Immutable
sealed interface LeavingSoonUiState {
    @Immutable
    data object Loading : LeavingSoonUiState

    @Immutable
    data class Ready(
        val rows: List<LeavingSoonRow>,
        val totalReclaimableBytes: Long,
    ) : LeavingSoonUiState

    @Immutable
    data object Empty : LeavingSoonUiState
}

/**
 * Leaving Soon screen (Wave 4.3): the dated-removal snapshot soonest-first
 * with the total reclaimable size; watched entries hide when the
 * `leavingSoonHideWatched` config is on. Actions ride the repository.
 */
class LeavingSoonViewModel(
    private val leavingSoonRepository: LeavingSoonRepository,
    private val detailFeed: DetailFeed,
    private val mediaTagStore: MediaTagStore,
) : JellyPlayViewModel() {

    private val _state = MutableStateFlow<LeavingSoonUiState>(LeavingSoonUiState.Loading)
    val state: StateFlow<LeavingSoonUiState> = _state.asStateFlow()

    init {
        scope.launch { load(refresh = false) }
        scope.launch {
            mediaTagStore.config.collectLatest { config ->
                val current = _state.value as? LeavingSoonUiState.Ready ?: return@collectLatest
                if (config.leavingSoonHideWatched) {
                    _state.value = current.copy(rows = current.rows.filterNot { it.item?.isPlayed == true })
                }
            }
        }
    }

    fun refresh() {
        scope.launch { load(refresh = true) }
    }

    fun keep(jellyfinItemId: String) {
        scope.launch {
            leavingSoonRepository.keep(jellyfinItemId)
            load(refresh = false)
        }
    }

    fun postpone(jellyfinItemId: String, days: Int?) {
        scope.launch {
            leavingSoonRepository.postpone(jellyfinItemId, days)
            load(refresh = false)
        }
    }

    fun requestRemoval(jellyfinItemId: String) {
        scope.launch {
            leavingSoonRepository.requestRemoval(jellyfinItemId, null)
            load(refresh = false)
        }
    }

    private suspend fun load(refresh: Boolean) {
        var snapshot = if (refresh) {
            leavingSoonRepository.refresh()
        } else {
            leavingSoonRepository.snapshot()
        }
        if (snapshot == null || snapshot.entries.isEmpty()) {
            // A cold snapshot may simply not have been refreshed yet — one
            // refresh attempt before declaring empty (server-side sweep
            // also runs daily).
            if (!refresh) {
                snapshot = leavingSoonRepository.refresh()
            }
        }
        if (snapshot == null || snapshot.entries.isEmpty()) {
            _state.value = LeavingSoonUiState.Empty
            return
        }
        publish(snapshot.entries, snapshot.totalReclaimableBytes)
    }

    private suspend fun publish(
        entries: List<com.raulshma.jellyplay.core.model.LeavingSoonEntry>,
        totalBytes: Long,
    ) {
        val hideWatched = mediaTagStore.config.value.leavingSoonHideWatched
        val rows = coroutineScope {
            entries.map { entry ->
                async {
                    val item = entry.jellyfinItemId?.let { id ->
                        detailFeed.getMediaDetail(id, force = false).getOrNull()?.item
                    }
                    LeavingSoonRow(entry, item)
                }
            }.awaitAll()
        }
        val visible = if (hideWatched) rows.filterNot { it.item?.isPlayed == true } else rows
        _state.value = if (visible.isEmpty()) {
            LeavingSoonUiState.Empty
        } else {
            LeavingSoonUiState.Ready(visible, totalBytes)
        }
    }
}

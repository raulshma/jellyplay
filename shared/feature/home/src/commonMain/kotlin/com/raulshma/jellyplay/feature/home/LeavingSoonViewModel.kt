package com.raulshma.jellyplay.feature.home

import androidx.compose.runtime.Immutable
import com.raulshma.jellyplay.core.data.repository.DetailFeed
import com.raulshma.jellyplay.core.data.repository.LeavingSoonRepository
import com.raulshma.jellyplay.core.data.repository.MediaTagStore
import com.raulshma.jellyplay.core.model.LeavingSoonEntry
import com.raulshma.jellyplay.core.model.MediaItem
import com.raulshma.jellyplay.core.ui.viewmodel.IdEnricher
import com.raulshma.jellyplay.core.ui.viewmodel.JellyPlayViewModel
import kotlinx.coroutines.Job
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
 * Leaving Soon screen: the dated-removal snapshot soonest-first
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

    /**
     * Metadata resolved so far, id → item, cached across [load] passes
     * (pruned to the current snapshot's ids on every reconcile), so the
     * reload after each keep/postpone/remove verb refetches only ids it has
     * never seen (or whose failure latch a prune released).
     */
    private val resolvedItems = mutableMapOf<String, MediaItem>()

    /** The latest landed snapshot — the rows the publish renders. */
    private var publishedEntries: List<LeavingSoonEntry> = emptyList()
    private var publishedTotalBytes: Long = 0L
    private var hydrateJob: Job? = null

    /**
     * The hydration pass — the HiddenContentViewModel template, with the
     * chassis bound: concurrency 4 (the pre-adoption publish fanned out
     * unbounded async/awaitAll; 4 keeps the parallelism bounded), the
     * [IdEnricher.Retry.NEVER] failed-id latch (a failed detail no longer
     * refetches on every reload), and a cancel of the previous pass so a
     * superseded hydration cannot land. Rows publish progressively as ids
     * settle (pending ids render from their entry until hydrated) instead
     * of only after every fetch completed.
     */
    private val hydrater = IdEnricher<String, MediaItem>(
        scope = scope,
        concurrency = 4,
        retry = IdEnricher.Retry.NEVER,
        fetch = { id -> detailFeed.getMediaDetail(id, force = false).getOrNull()?.item },
        merge = { id, item ->
            resolvedItems[id] = item
            publish()
        },
    )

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
            prune(emptySet())
            _state.value = LeavingSoonUiState.Empty
            return
        }
        reconcile(snapshot.entries, snapshot.totalReclaimableBytes)
    }

    private fun reconcile(
        entries: List<LeavingSoonEntry>,
        totalBytes: Long,
    ) {
        val ids = entries.mapNotNull { it.jellyfinItemId }.toSet()
        prune(ids)
        publishedEntries = entries
        publishedTotalBytes = totalBytes
        publish()
        val missing = entries.mapNotNull { it.jellyfinItemId }.distinct()
            .filter { it !in resolvedItems && !hydrater.hasFailed(it) }
        if (missing.isEmpty()) return
        hydrateJob?.cancel()
        hydrateJob = hydrater.enrich(
            ids = missing,
            onSettled = { publish() },
        )
    }

    private fun prune(ids: Set<String>) {
        resolvedItems.keys.retainAll(ids)
        hydrater.pruneFailures(ids)
    }

    private fun publish() {
        val hideWatched = mediaTagStore.config.value.leavingSoonHideWatched
        val rows = publishedEntries.map { entry ->
            LeavingSoonRow(entry, entry.jellyfinItemId?.let { resolvedItems[it] })
        }
        val visible = if (hideWatched) rows.filterNot { it.item?.isPlayed == true } else rows
        _state.value = if (visible.isEmpty()) {
            LeavingSoonUiState.Empty
        } else {
            LeavingSoonUiState.Ready(visible, publishedTotalBytes)
        }
    }
}

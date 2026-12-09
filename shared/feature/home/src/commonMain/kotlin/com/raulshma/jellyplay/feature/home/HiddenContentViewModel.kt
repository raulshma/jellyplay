package com.raulshma.jellyplay.feature.home

import androidx.compose.runtime.Immutable
import com.raulshma.jellyplay.core.data.repository.DetailFeed
import com.raulshma.jellyplay.core.data.repository.HiddenContentRepository
import com.raulshma.jellyplay.core.data.util.ArtworkUrls
import com.raulshma.jellyplay.core.model.HiddenContentEntry
import com.raulshma.jellyplay.core.model.HiddenScope
import com.raulshma.jellyplay.core.model.HiddenTargetType
import com.raulshma.jellyplay.core.model.MediaItem
import com.raulshma.jellyplay.core.model.MediaType
import com.raulshma.jellyplay.core.ui.viewmodel.IdEnricher
import com.raulshma.jellyplay.core.ui.viewmodel.JellyPlayViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** One hidden row: the entry plus its hydrated metadata (null item = placeholder row, still unhideable). */
@Immutable
data class HiddenContentRowState(
    val entry: HiddenContentEntry,
    val item: MediaItem? = null,
) {
    val itemId: String get() = entry.itemId
    val displayName: String get() = item?.name?.takeIf { it.isNotBlank() } ?: entry.itemId
}

/** A series row with its hidden season/episode children (expanded on demand). */
@Immutable
data class HiddenSeriesRowState(
    val row: HiddenContentRowState,
    val children: List<HiddenContentRowState> = emptyList(),
)

/** The unified screen's sections (JE anatomy: Movies / expandable Series / Cast / Others). */
@Immutable
enum class HiddenSectionKind { MOVIES, SERIES, CAST, OTHERS }

/** One section: flat rows for movies/cast/others, series rows (with children) for the series section. */
@Immutable
data class HiddenContentSectionState(
    val kind: HiddenSectionKind,
    val rows: List<HiddenContentRowState> = emptyList(),
    val seriesRows: List<HiddenSeriesRowState> = emptyList(),
) {
    val isEmpty: Boolean get() = rows.isEmpty() && seriesRows.isEmpty()
}

/**
 * The unified Hidden Content screen's snapshot. Filter/expand state lives
 * here (not in the composition) so the grouping fold is unit-testable;
 * [pendingUndo] is the just-unhidden entry the snackbar offers to restore.
 */
@Immutable
data class HiddenContentUiState(
    val sections: List<HiddenContentSectionState> = emptyList(),
    val loading: Boolean = false,
    val searchQuery: String = "",
    val scopedOnly: Boolean = false,
    val expandedSeriesIds: Set<String> = emptySet(),
    val pendingUndo: HiddenContentEntry? = null,
    val totalCount: Int = 0,
)

/**
 * ViewModel for the unified Hidden Content screen (Route.NextUpExcluded —
 * the route keeps its persisted name; this screen absorbs the former
 * Next-Up-only manager): collects the repository snapshot, hydrates each
 * entry's metadata through the cached detail read (failed ids latch as
 * placeholder rows), groups entries into Movies / expandable Series /
 * Cast / Others, and routes unhide/undo/unhide-all through the repository.
 */
class HiddenContentViewModel(
    private val hiddenRepository: HiddenContentRepository,
    private val detailFeed: DetailFeed,
    private val artworkUrls: ArtworkUrls,
) : JellyPlayViewModel() {

    /** Row poster URL from the hydrated item (etag-tagged) or the raw id. */
    fun posterUrl(itemId: String): String =
        artworkUrls.posterFor(resolvedItems[itemId], itemId)

    private val _state = MutableStateFlow(HiddenContentUiState())
    val state: StateFlow<HiddenContentUiState> = _state.asStateFlow()

    private val resolvedItems = mutableMapOf<String, MediaItem>()
    private var publishedEntries: List<HiddenContentEntry> = emptyList()
    private var hydrateJob: Job? = null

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
        scope.launch { hiddenRepository.refresh() }
        scope.launch {
            hiddenRepository.snapshot.collect { snapshot ->
                reconcile(snapshot.entries)
            }
        }
    }

    // ── commands ──────────────────────────────────────────────────────────

    fun setSearchQuery(query: String) {
        _state.update { it.copy(searchQuery = query) }
        publish(loading = _state.value.loading)
    }

    fun setScopedOnly(scopedOnly: Boolean) {
        _state.update { it.copy(scopedOnly = scopedOnly) }
        publish(loading = _state.value.loading)
    }

    fun toggleExpanded(seriesId: String) {
        _state.update { state ->
            state.copy(
                expandedSeriesIds = if (seriesId in state.expandedSeriesIds) {
                    state.expandedSeriesIds - seriesId
                } else {
                    state.expandedSeriesIds + seriesId
                },
            )
        }
        publish(loading = _state.value.loading)
    }

    fun expandAll() {
        _state.update { it.copy(expandedSeriesIds = publishedEntries.map { it.itemId }.toSet()) }
        publish(loading = _state.value.loading)
    }

    fun collapseAll() {
        _state.update { it.copy(expandedSeriesIds = emptySet()) }
        publish(loading = _state.value.loading)
    }

    /** Unhides one row's scope; the entry is parked for the snackbar Undo. */
    fun unhide(entry: HiddenContentEntry) {
        _state.update { it.copy(pendingUndo = entry) }
        scope.launch { hiddenRepository.unhide(entry.itemId, entry.scope) }
    }

    /** Restores the just-unhidden entry (the snackbar action). */
    fun undoUnhide() {
        val entry = _state.value.pendingUndo ?: return
        _state.update { it.copy(pendingUndo = null) }
        scope.launch {
            hiddenRepository.hide(entry.itemId, entry.targetType, entry.scope, entry.seriesId)
        }
    }

    /** Drops the parked undo entry (snackbar timed out / dismissed). */
    fun clearUndo() {
        _state.update { it.copy(pendingUndo = null) }
    }

    /** Unhides everything (all scopes) — behind the screen's confirmation. */
    fun unhideAll() {
        _state.update { it.copy(pendingUndo = null) }
        scope.launch { hiddenRepository.clear() }
    }

    // ── publish pipeline ──────────────────────────────────────────────────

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
        val current = _state.value
        _state.value = current.copy(
            sections = groupSections(publishedEntries, current),
            loading = loading,
            totalCount = publishedEntries.size,
        )
    }

    /**
     * The grouping fold: filter (scoped-only, then search over hydrated
     * names / raw ids), then Movies / Series(+children) / Cast / Others in
     * that fixed order, empty sections dropped. Children (season/episode
     * rows whose seriesId names a hidden series) nest under their series.
     */
    private fun groupSections(
        entries: List<HiddenContentEntry>,
        state: HiddenContentUiState,
    ): List<HiddenContentSectionState> {
        val filtered = entries.filter { entry ->
            (!state.scopedOnly || entry.scope != HiddenScope.GLOBAL) &&
                matchesQuery(entry, state.searchQuery)
        }
        val seriesIds = filtered
            .filter { it.targetType == HiddenTargetType.SERIES }
            .map { it.itemId }
            .toSet()
        val movies = mutableListOf<HiddenContentRowState>()
        val cast = mutableListOf<HiddenContentRowState>()
        val others = mutableListOf<HiddenContentRowState>()
        val seriesRows = mutableMapOf<String, MutableList<HiddenContentRowState>>()

        for (entry in filtered) {
            val row = HiddenContentRowState(entry = entry, item = resolvedItems[entry.itemId])
            val parentSeriesId = entry.seriesId
            when {
                entry.targetType == HiddenTargetType.SERIES -> seriesRows.getOrPut(entry.itemId) { mutableListOf() }
                entry.targetType == HiddenTargetType.PERSON -> cast += row
                parentSeriesId != null && parentSeriesId in seriesIds &&
                    entry.targetType in CHILD_TYPES -> seriesRows.getValue(parentSeriesId) += row
                entry.targetType == HiddenTargetType.MOVIE -> movies += row
                entry.targetType == HiddenTargetType.ITEM &&
                    row.item?.mediaType == MediaType.MOVIE -> movies += row
                entry.targetType == HiddenTargetType.ITEM &&
                    row.item?.mediaType == MediaType.SERIES -> seriesRows.getOrPut(entry.itemId) { mutableListOf() }
                else -> others += row
            }
        }

        val seriesEntriesById = filtered
            .filter { it.targetType == HiddenTargetType.SERIES }
            .associateBy { it.itemId }
        // Hydrated ITEM rows that resolved to series join the series section too.
        val hydratedSeriesRows = filtered.filter { entry ->
            entry.targetType == HiddenTargetType.ITEM && resolvedItems[entry.itemId]?.mediaType == MediaType.SERIES
        }

        val sections = mutableListOf<HiddenContentSectionState>()
        if (movies.isNotEmpty()) sections += HiddenContentSectionState(HiddenSectionKind.MOVIES, rows = movies)
        val seriesSectionRows = (seriesEntriesById.keys + hydratedSeriesRows.map { it.itemId })
            .distinct()
            .map { seriesId ->
                val entry = seriesEntriesById[seriesId]
                    ?: hydratedSeriesRows.first { it.itemId == seriesId }
                HiddenSeriesRowState(
                    row = HiddenContentRowState(entry = entry, item = resolvedItems[entry.itemId]),
                    children = seriesRows[seriesId].orEmpty().sortedBy { it.entry.createdAt },
                )
            }
            .sortedBy { it.row.entry.createdAt }
        if (seriesSectionRows.isNotEmpty()) {
            sections += HiddenContentSectionState(HiddenSectionKind.SERIES, seriesRows = seriesSectionRows)
        }
        if (cast.isNotEmpty()) sections += HiddenContentSectionState(HiddenSectionKind.CAST, rows = cast)
        if (others.isNotEmpty()) sections += HiddenContentSectionState(HiddenSectionKind.OTHERS, rows = others)
        return sections
    }

    private fun matchesQuery(entry: HiddenContentEntry, query: String): Boolean {
        val needle = query.trim()
        if (needle.isEmpty()) return true
        val name = resolvedItems[entry.itemId]?.name
        return (name != null && name.contains(needle, ignoreCase = true)) ||
            entry.itemId.contains(needle, ignoreCase = true)
    }

    private companion object {
        val CHILD_TYPES = setOf(HiddenTargetType.SEASON, HiddenTargetType.EPISODE)
    }
}

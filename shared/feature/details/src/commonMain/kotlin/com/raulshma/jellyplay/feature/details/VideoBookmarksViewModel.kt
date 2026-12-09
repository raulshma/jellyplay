package com.raulshma.jellyplay.feature.details

import androidx.compose.runtime.Immutable
import com.raulshma.jellyplay.core.data.repository.DetailFeed
import com.raulshma.jellyplay.core.data.repository.LibraryFeed
import com.raulshma.jellyplay.core.data.repository.VideoBookmarksRepository
import com.raulshma.jellyplay.core.data.util.ArtworkUrls
import com.raulshma.jellyplay.core.model.LibraryFilters
import com.raulshma.jellyplay.core.model.MediaItem
import com.raulshma.jellyplay.core.model.MediaType
import com.raulshma.jellyplay.core.model.VideoBookmark
import com.raulshma.jellyplay.core.model.duplicateVideoBookmarkGroups
import com.raulshma.jellyplay.core.ui.viewmodel.JellyPlayViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Management tabs (Wave 3.3): hydrated media type decides the shelf. */
@Immutable
enum class VideoBookmarkTab { MOVIES, SERIES, OTHERS }

/** One management row: the pin plus its hydrated item (null = orphaned/unresolved). */
@Immutable
data class VideoBookmarkRowState(
    val bookmark: VideoBookmark,
    val item: MediaItem? = null,
) {
    val isOrphan: Boolean get() = item == null
}

/** The video-bookmarks library snapshot. */
@Immutable
data class VideoBookmarksUiState(
    val rowsByTab: Map<VideoBookmarkTab, List<VideoBookmarkRowState>> = emptyMap(),
    val selectedTab: VideoBookmarkTab = VideoBookmarkTab.MOVIES,
    val searchQuery: String = "",
    val selectedIds: Set<String> = emptySet(),
    val duplicateGroupCount: Int = 0,
    val orphanCount: Int = 0,
    val loading: Boolean = false,
) {
    val visibleRows: List<VideoBookmarkRowState> get() = rowsByTab[selectedTab].orEmpty()
    val totalCount: Int get() = rowsByTab.values.sumOf { it.size }
}

/**
 * ViewModel for the cross-item video-bookmarks library (Route.VideoBookmarks):
 * collects the repository mirror, hydrates each pin's item through the
 * cached detail read (failed hydrations latch as orphans — still editable,
 * re-linkable, deletable), groups by hydrated type, and drives the
 * management verbs (edit, merge duplicates, batch offset, orphan relink,
 * delete). Selection lives in state so batch ops read one snapshot.
 */
class VideoBookmarksViewModel(
    private val bookmarksRepository: VideoBookmarksRepository,
    private val detailFeed: DetailFeed,
    private val libraryFeed: LibraryFeed,
    private val artworkUrls: ArtworkUrls,
) : JellyPlayViewModel() {

    /** Row poster URL (etag-tagged once hydrated). */
    fun posterUrl(itemId: String): String =
        artworkUrls.posterFor(resolvedItems[itemId], itemId)

    private val _state = MutableStateFlow(VideoBookmarksUiState())
    val state: StateFlow<VideoBookmarksUiState> = _state.asStateFlow()

    private val resolvedItems = mutableMapOf<String, MediaItem>()
    private val failedIds = mutableSetOf<String>()
    private var hydrateJob: Job? = null

    init {
        scope.launch { bookmarksRepository.refresh() }
        scope.launch {
            bookmarksRepository.bookmarks.collect { publish(it) }
        }
    }

    // ── filter/selection commands ─────────────────────────────────────────

    fun selectTab(tab: VideoBookmarkTab) {
        _state.update { it.copy(selectedTab = tab) }
    }

    fun setSearchQuery(query: String) {
        _state.update { it.copy(searchQuery = query) }
        scope.launch { publish(bookmarksRepository.bookmarks.value) }
    }

    fun toggleSelected(id: String) {
        _state.update { state ->
            state.copy(
                selectedIds = if (id in state.selectedIds) state.selectedIds - id else state.selectedIds + id,
            )
        }
    }

    fun clearSelection() {
        _state.update { it.copy(selectedIds = emptySet()) }
    }

    // ── management verbs ──────────────────────────────────────────────────

    /** Inline edit (label + rewritten timestamp) — the write rides the repository upsert. */
    fun updateBookmark(bookmark: VideoBookmark, label: String, timestampTicks: Long) {
        scope.launch {
            bookmarksRepository.upsert(
                id = bookmark.id,
                itemId = bookmark.itemId,
                timestampTicks = timestampTicks,
                label = label,
                tmdbId = bookmark.tmdbId,
                tvdbId = bookmark.tvdbId,
                seasonNumber = bookmark.seasonNumber,
                episodeNumber = bookmark.episodeNumber,
            )
        }
    }

    fun deleteBookmark(id: String) {
        scope.launch {
            bookmarksRepository.delete(id)
            _state.update { it.copy(selectedIds = it.selectedIds - id) }
        }
    }

    /** Merges every duplicate group to its earliest-created primary. */
    fun mergeAllDuplicates() {
        val groups = duplicateVideoBookmarkGroups(bookmarksRepository.bookmarks.value)
        if (groups.isEmpty()) return
        scope.launch {
            for (group in groups) {
                bookmarksRepository.mergeDuplicates(group.map { it.id })
            }
        }
    }

    /** Batch time offset over the current selection (seconds → ticks at the fold). */
    fun shiftSelected(deltaTicks: Long) {
        val ids = _state.value.selectedIds.toList()
        if (ids.isEmpty()) return
        scope.launch { bookmarksRepository.shift(ids, itemId = null, deltaTicks = deltaTicks) }
    }

    /** Orphan recovery: re-points a pin at the replacement item the admin picked. */
    fun relink(bookmarkId: String, replacement: MediaItem) {
        scope.launch {
            bookmarksRepository.relink(
                id = bookmarkId,
                newItemId = replacement.id,
                tmdbId = replacement.providerIds?.get("tmdb"),
                tvdbId = replacement.providerIds?.get("tvdb"),
            )
        }
    }

    /** Library search for the relink picker (a pure read — the screen drives it). */
    suspend fun searchRelinkTargets(query: String): List<MediaItem> {
        if (query.isBlank()) return emptyList()
        return libraryFeed.search(query.trim(), LibraryFilters(), limit = 20, startIndex = 0)
            .getOrNull()?.items.orEmpty()
    }

    // ── publish pipeline ──────────────────────────────────────────────────

    private suspend fun publish(bookmarks: List<VideoBookmark>) {
        prune(bookmarks.map { it.itemId }.toSet())
        _state.update { it.copy(loading = true) }
        publishRows(bookmarks)
        val missing = bookmarks.map { it.itemId }.distinct()
            .filter { it !in resolvedItems && it !in failedIds }
        if (missing.isEmpty()) {
            _state.update { it.copy(loading = false) }
            return
        }
        hydrateJob?.cancel()
        hydrateJob = scope.launch {
            for (id in missing) {
                val item = detailFeed.getMediaDetail(id, force = false).getOrNull()?.item
                if (item != null) {
                    resolvedItems[id] = item
                } else {
                    failedIds += id
                }
                publishRows(bookmarksRepository.bookmarks.value)
            }
            _state.update { it.copy(loading = false) }
        }
    }

    private fun prune(ids: Set<String>) {
        resolvedItems.keys.retainAll(ids)
        failedIds.retainAll(ids)
    }

    private fun publishRows(bookmarks: List<VideoBookmark>) {
        val query = _state.value.searchQuery.trim()
        val rows = bookmarks
            .map { bookmark -> VideoBookmarkRowState(bookmark = bookmark, item = resolvedItems[bookmark.itemId]) }
            .filter { row ->
                query.isEmpty() ||
                    row.item?.name?.contains(query, ignoreCase = true) == true ||
                    row.bookmark.label.contains(query, ignoreCase = true) ||
                    row.bookmark.itemId.contains(query, ignoreCase = true)
            }
        val byTab = mutableMapOf<VideoBookmarkTab, MutableList<VideoBookmarkRowState>>()
        for (row in rows) {
            byTab.getOrPut(tabOf(row)) { mutableListOf() } += row
        }
        val orphans = rows.count { it.isOrphan }
        _state.update { state ->
            state.copy(
                rowsByTab = byTab,
                duplicateGroupCount = duplicateVideoBookmarkGroups(bookmarks).size,
                orphanCount = orphans,
            )
        }
    }

    private fun tabOf(row: VideoBookmarkRowState): VideoBookmarkTab = when (row.item?.mediaType) {
        MediaType.MOVIE -> VideoBookmarkTab.MOVIES
        MediaType.SERIES, MediaType.SEASON, MediaType.EPISODE -> VideoBookmarkTab.SERIES
        else -> VideoBookmarkTab.OTHERS
    }
}

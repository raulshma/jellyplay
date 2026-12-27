package com.raulshma.jellyplay.feature.locallibrary

import com.raulshma.jellyplay.core.model.BookProgressPolicy
import com.raulshma.jellyplay.core.model.LocalChapter
import com.raulshma.jellyplay.core.model.LocalEntryFormat
import com.raulshma.jellyplay.core.model.LocalSeries

enum class LocalReadingStatusFilter {
    ALL,
    UNREAD,
    IN_PROGRESS,
    COMPLETED,
}

enum class LocalLibrarySort {
    TITLE,
    RECENTLY_READ,
    RECENTLY_ADDED,
    UNREAD_COUNT,
}

enum class LocalLibraryViewMode {
    GRID,
    LIST,
}

enum class LocalPosterDensity {
    SMALL,
    MEDIUM,
    LARGE,
}

data class LocalLibraryQuery(
    val searchText: String = "",
    val statusFilter: LocalReadingStatusFilter = LocalReadingStatusFilter.ALL,
    val sourceFilter: String? = null,
    val sort: LocalLibrarySort = LocalLibrarySort.TITLE,
    val groupBySource: Boolean = false,
    val rootAddedAtMs: Map<String, Long> = emptyMap(),
)

/**
 * Pure series filter/sort and Continue Reading policy (ADR-0027 D7).
 *
 * Status buckets partition non-missing, non-empty series disjointly:
 * - [LocalReadingStatusFilter.ALL] keeps everything, including `missing`
 *   series rows (rendered with an Unavailable badge so users can re-link or
 *   clean them up rather than having titles silently vanish).
 * - [LocalReadingStatusFilter.UNREAD]: nothing read (`unreadCount == chapterCount > 0`).
 * - [LocalReadingStatusFilter.IN_PROGRESS]: some chapters read and some still
 *   unread (`unreadCount in 1 until chapterCount`).
 * - [LocalReadingStatusFilter.COMPLETED]: every present chapter is read
 *   (`chapterCount > 0 && unreadCount == 0`).
 */
object LocalLibraryFilterPolicy {

    fun filterAndSortSeries(
        series: List<LocalSeries>,
        query: LocalLibraryQuery,
    ): List<LocalSeries> {
        val needle = query.searchText.trim().lowercase()
        val filtered = series.filter { item ->
            matchesStatus(item, query.statusFilter) &&
                matchesSource(item, query) &&
                matchesSearch(item, needle)
        }
        val base = when (query.sort) {
            LocalLibrarySort.TITLE -> compareBy<LocalSeries> { it.title.lowercase() }
                .thenBy { it.title }.thenBy { it.id }
            LocalLibrarySort.RECENTLY_READ -> compareByDescending<LocalSeries> { it.lastReadAtMs ?: 0L }
                .thenBy { it.title.lowercase() }.thenBy { it.id }
            LocalLibrarySort.RECENTLY_ADDED ->
                compareByDescending<LocalSeries> { query.rootAddedAtMs[it.rootId] ?: 0L }
                    .thenBy { it.title.lowercase() }.thenBy { it.id }
            LocalLibrarySort.UNREAD_COUNT -> compareByDescending<LocalSeries> { it.unreadCount }
                .thenBy { it.title.lowercase() }.thenBy { it.id }
        }
        if (!query.groupBySource) return filtered.sortedWith(base)
        // Grouped: source (case-insensitive, blank/null last) primary, the
        // chosen sort within each source — the sections the UI renders.
        val bySource = compareBy<LocalSeries> { if (it.sourceName.isNullOrBlank()) 1 else 0 }
            .thenBy { it.sourceName?.lowercase() ?: "" }
        return filtered.sortedWith(bySource.then(base))
    }

    /**
     * Per-status counts for the filter chips, scoped to the active search +
     * source (the status filter itself ignored, so tapping a chip previews
     * its result size). The [ALL] count includes missing series, mirroring
     * [filterAndSortSeries]; the other buckets exclude them via
     * [matchesStatus].
     */
    fun statusCounts(
        series: List<LocalSeries>,
        query: LocalLibraryQuery,
    ): Map<LocalReadingStatusFilter, Int> {
        val needle = query.searchText.trim().lowercase()
        val scoped = series.filter { matchesSource(it, query) && matchesSearch(it, needle) }
        return LocalReadingStatusFilter.entries.associateWith { filter ->
            scoped.count { matchesStatus(it, filter) }
        }
    }

    /**
     * Per-source counts for the source menu, scoped to the active search +
     * status (the source filter itself ignored). Missing series excluded,
     * names trimmed and de-duplicated case-insensitively like
     * [availableSources], sorted by lowercase name.
     */
    fun sourceCounts(
        series: List<LocalSeries>,
        query: LocalLibraryQuery,
    ): List<LocalSourceCount> {
        val needle = query.searchText.trim().lowercase()
        val byLower = LinkedHashMap<String, LocalSourceCount>()
        for (item in series) {
            if (item.missing || !matchesStatus(item, query.statusFilter) || !matchesSearch(item, needle)) continue
            val name = item.sourceName?.trim()?.takeIf { it.isNotEmpty() } ?: continue
            val key = name.lowercase()
            val current = byLower[key]
            byLower[key] = if (current == null) {
                LocalSourceCount(name, 1)
            } else {
                current.copy(count = current.count + 1)
            }
        }
        return byLower.values.sortedBy { it.name.lowercase() }
    }

    /**
     * The Continue Reading rail shows only for the unfiltered library view:
     * any search text, status, or source filter hides it (its items then
     * stay reachable through the filtered grid).
     */
    fun continueReadingVisible(query: LocalLibraryQuery): Boolean =
        query.searchText.isBlank() &&
            query.statusFilter == LocalReadingStatusFilter.ALL &&
            query.sourceFilter == null

    /** [visible] minus the rail items, order preserved (the rail owns its cards). */
    fun visibleWithoutContinue(
        visible: List<LocalSeries>,
        continueItems: List<LocalSeries>,
    ): List<LocalSeries> {
        if (continueItems.isEmpty()) return visible
        val railIds = continueItems.map { it.id }.toSet()
        return visible.filterNot { it.id in railIds }
    }

    /**
     * Splits an already source-sorted list into consecutive runs sharing a
     * source (case-insensitive; blank and null share the trailing run),
     * keeping the first-seen casing as the section label.
     */
    fun groupIntoSections(series: List<LocalSeries>): List<LocalSeriesSection> {
        if (series.isEmpty()) return emptyList()
        val sections = mutableListOf<LocalSeriesSection>()
        for (item in series) {
            val key = item.sourceName?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
            val last = sections.lastOrNull()
            val lastKey = last?.sourceName?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
            if (last != null && lastKey == key) {
                sections[sections.lastIndex] = last.copy(series = last.series + item)
            } else {
                sections += LocalSeriesSection(item.sourceName, listOf(item))
            }
        }
        return sections
    }

    // ── Persisted-token reconcile (unknown token -> shipped default) ───────

    private fun <E : Enum<E>> enumFromToken(entries: List<E>, token: String?, default: E): E =
        entries.firstOrNull { it.name == token } ?: default

    fun sortFromToken(token: String?): LocalLibrarySort =
        enumFromToken(LocalLibrarySort.entries, token, LocalLibrarySort.TITLE)

    fun statusFromToken(token: String?): LocalReadingStatusFilter =
        enumFromToken(LocalReadingStatusFilter.entries, token, LocalReadingStatusFilter.ALL)

    fun viewModeFromToken(token: String?): LocalLibraryViewMode =
        enumFromToken(LocalLibraryViewMode.entries, token, LocalLibraryViewMode.GRID)

    fun densityFromToken(token: String?): LocalPosterDensity =
        enumFromToken(LocalPosterDensity.entries, token, LocalPosterDensity.MEDIUM)

    fun continueReadingItems(series: List<LocalSeries>, limit: Int = 12): List<LocalSeries> {
        if (limit <= 0) return emptyList()
        return series.asSequence()
            .filter { it.lastReadAtMs != null && it.unreadCount > 0 && !it.missing }
            .sortedWith(
                compareByDescending<LocalSeries> { it.lastReadAtMs ?: 0L }
                    .thenBy { it.title.lowercase() },
            )
            .take(limit)
            .toList()
    }

    fun availableSources(series: List<LocalSeries>): List<String> =
        series.asSequence()
            .filterNot { it.missing }
            .mapNotNull { item -> item.sourceName?.trim()?.takeIf { it.isNotEmpty() } }
            .distinctBy { it.lowercase() }
            .sortedBy { it.lowercase() }
            .toList()

    /**
     * Next chapter to open from the primary CTA. Input may arrive in any
     * display order (`observeChapters` reverses for descending series); the
     * narrative order is always `sortOrder` ascending.
     */
    fun nextChapterToRead(
        series: LocalSeries,
        chaptersAsc: List<LocalChapter>,
    ): LocalChapter? {
        val present = presentInNarrativeOrder(chaptersAsc)
        val lastReadId = series.lastReadChapterId
        if (lastReadId != null) {
            val resume = present.firstOrNull { it.id == lastReadId && !it.isRead }
            if (resume != null) return resume
        }
        return present.firstOrNull { !it.isRead } ?: present.firstOrNull()
    }

    /**
     * Wake predicate for jump-to-current: the lazy-list layout must hold
     * items past the target row before `scrollToItem` is safe (against a
     * shorter layout the scroll clamps and strands the jump). Pinned by
     * boundary cases in `LocalLibraryFilterPolicyTest`.
     */
    fun isJumpTargetLaidOut(totalItemsCount: Int, listIndex: Int): Boolean =
        totalItemsCount > listIndex

    /**
     * Chapter the primary CTA opens: the next-unread chapter when it is
     * readable, otherwise the first readable present chapter in narrative
     * order (covers an unavailable next chapter and the all-read restart).
     * Null when no present chapter is readable, so the CTA disables only
     * when there is genuinely nothing to open.
     */
    fun readableResumeChapter(
        series: LocalSeries,
        chaptersAsc: List<LocalChapter>,
    ): LocalChapter? {
        val next = nextChapterToRead(series, chaptersAsc)
        if (next != null && next.format.isReadable) return next
        return presentInNarrativeOrder(chaptersAsc).firstOrNull { it.format.isReadable }
    }

    /** Present (non-missing) chapters in narrative order — the one fold both resume reads share. */
    private fun presentInNarrativeOrder(chaptersAsc: List<LocalChapter>): List<LocalChapter> =
        chaptersAsc.asSequence()
            .filterNot { it.missing }
            .sortedWith(compareBy({ it.sortOrder }, { it.rawFileName }))
            .toList()

    /** Fraction of a chapter read (0..1) from stored ticks; read chapters report 1. */
    fun chapterProgressFraction(chapter: LocalChapter): Float {
        if (chapter.isRead) return 1f
        return when (chapter.format) {
            LocalEntryFormat.EPUB -> BookProgressPolicy.ticksToPercent(chapter.positionTicks).toFloat()
            else -> {
                if (chapter.pageCount <= 0) {
                    0f
                } else {
                    val pageIndex = BookProgressPolicy.ticksToPage(chapter.positionTicks)
                    (pageIndex.toFloat() / chapter.pageCount).coerceIn(0f, 1f)
                }
            }
        }
    }

    /** Series-level read fraction from chapter counts for Continue Reading cards. */
    fun seriesReadFraction(series: LocalSeries): Float {
        if (series.chapterCount <= 0) return 0f
        val readCount = (series.chapterCount - series.unreadCount).coerceIn(0, series.chapterCount)
        return readCount.toFloat() / series.chapterCount
    }

    /**
     * Formatted chapter number for the detail screen's Continue button
     * ("Continue Ch. 12"), or null when the chapter carries no number (the
     * button then falls back to the plain Continue label).
     */
    fun continueChapterLabel(chapter: LocalChapter?): String? =
        chapter?.chapterNumber?.let { formatDecimalCompact(it) }

    /** Renders `1.0` as `"1"` and `1.5` as `"1.5"` without locale decimal commas. */
    fun formatDecimalCompact(value: Double): String {
        val rounded = value.toLong()
        return if (value == rounded.toDouble()) {
            rounded.toString()
        } else {
            value.toString()
        }
    }

    private fun matchesSearch(item: LocalSeries, needle: String): Boolean =
        needle.isEmpty() ||
            item.title.lowercase().contains(needle) ||
            item.authors?.lowercase()?.contains(needle) == true

    private fun matchesSource(item: LocalSeries, query: LocalLibraryQuery): Boolean =
        query.sourceFilter == null || item.sourceName == query.sourceFilter

    private fun matchesStatus(item: LocalSeries, filter: LocalReadingStatusFilter): Boolean =
        when (filter) {
            LocalReadingStatusFilter.ALL -> true
            LocalReadingStatusFilter.UNREAD ->
                !item.missing && item.chapterCount > 0 && item.unreadCount == item.chapterCount
            LocalReadingStatusFilter.IN_PROGRESS ->
                !item.missing && item.chapterCount > 0 && item.unreadCount in 1 until item.chapterCount
            LocalReadingStatusFilter.COMPLETED ->
                !item.missing && item.chapterCount > 0 && item.unreadCount == 0
        }
}

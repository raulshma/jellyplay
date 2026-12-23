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

data class LocalLibraryQuery(
    val searchText: String = "",
    val statusFilter: LocalReadingStatusFilter = LocalReadingStatusFilter.ALL,
    val sourceFilter: String? = null,
    val sort: LocalLibrarySort = LocalLibrarySort.TITLE,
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
                (query.sourceFilter == null || item.sourceName == query.sourceFilter) &&
                (needle.isEmpty() ||
                    item.title.lowercase().contains(needle) ||
                    item.authors?.lowercase()?.contains(needle) == true)
        }
        return when (query.sort) {
            LocalLibrarySort.TITLE -> filtered.sortedWith(
                compareBy<LocalSeries> { it.title.lowercase() }.thenBy { it.title }.thenBy { it.id },
            )
            LocalLibrarySort.RECENTLY_READ -> filtered.sortedWith(
                compareByDescending<LocalSeries> { it.lastReadAtMs ?: 0L }
                    .thenBy { it.title.lowercase() }.thenBy { it.id },
            )
            LocalLibrarySort.RECENTLY_ADDED -> filtered.sortedWith(
                compareByDescending<LocalSeries> { query.rootAddedAtMs[it.rootId] ?: 0L }
                    .thenBy { it.title.lowercase() }.thenBy { it.id },
            )
            LocalLibrarySort.UNREAD_COUNT -> filtered.sortedWith(
                compareByDescending<LocalSeries> { it.unreadCount }
                    .thenBy { it.title.lowercase() }.thenBy { it.id },
            )
        }
    }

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
        val present = chaptersAsc.asSequence()
            .filterNot { it.missing }
            .sortedWith(compareBy({ it.sortOrder }, { it.rawFileName }))
            .toList()
        val lastReadId = series.lastReadChapterId
        if (lastReadId != null) {
            val resume = present.firstOrNull { it.id == lastReadId && !it.isRead }
            if (resume != null) return resume
        }
        return present.firstOrNull { !it.isRead } ?: present.firstOrNull()
    }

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

package com.raulshma.jellyplay.feature.locallibrary

import androidx.compose.runtime.Immutable
import com.raulshma.jellyplay.core.data.local.LocalScanState
import com.raulshma.jellyplay.core.datastore.reader.SeriesReaderProfile
import com.raulshma.jellyplay.core.model.LocalChapter
import com.raulshma.jellyplay.core.model.LocalLibraryRoot
import com.raulshma.jellyplay.core.model.LocalSeries

@Immutable
data class ReadingStatsBadge(
    val todayDurationMs: Long,
    val currentStreakDays: Int,
    val chaptersCompleted: Int,
)

/** One source's slice of the grouped grid/list (consecutive same-source run). */
@Immutable
data class LocalSeriesSection(
    val sourceName: String?,
    val series: List<LocalSeries>,
)

/** A source filter entry with its match count (scoped to search + status). */
@Immutable
data class LocalSourceCount(
    val name: String,
    val count: Int,
)

@Immutable
data class LocalLibraryUiState(
    val series: List<LocalSeries> = emptyList(),
    /** The full filtered+sorted result set (Continue items included). */
    val visibleSeries: List<LocalSeries> = emptyList(),
    /** [visibleSeries] minus the Continue Reading rail items (the grid/list body). */
    val gridSeries: List<LocalSeries> = emptyList(),
    /** The Continue Reading rail items; empty whenever a search/filter hides the rail. */
    val continueReading: List<LocalSeries> = emptyList(),
    val roots: List<LocalLibraryRoot> = emptyList(),
    val sources: List<String> = emptyList(),
    /** Per-status match counts scoped to the active search + source (see the policy). */
    val statusCounts: Map<LocalReadingStatusFilter, Int> = emptyMap(),
    /** Per-source match counts scoped to the active search + status. */
    val sourceCounts: List<LocalSourceCount> = emptyList(),
    val query: LocalLibraryQuery = LocalLibraryQuery(),
    val viewMode: LocalLibraryViewMode = LocalLibraryViewMode.GRID,
    val posterDensity: LocalPosterDensity = LocalPosterDensity.MEDIUM,
    /** [gridSeries] split into source sections; populated only when grouping is on. */
    val sections: List<LocalSeriesSection> = emptyList(),
    val scanState: LocalScanState = LocalScanState.Idle,
    val readingStatsBadge: ReadingStatsBadge? = null,
)

@Immutable
data class LocalSeriesDetailUiState(
    val series: LocalSeries? = null,
    val chapters: List<LocalChapter> = emptyList(),
    val selectedChapterIds: Set<String> = emptySet(),
    val scanState: LocalScanState = LocalScanState.Idle,
    val seriesResolved: Boolean = false,
    val seriesReaderProfile: SeriesReaderProfile? = null,
) {
    val selectionActive: Boolean get() = selectedChapterIds.isNotEmpty()
}

@Immutable
data class RootCacheSummary(
    val coverCacheBytes: Long = 0L,
    val extractionCacheBytes: Long = 0L,
) {
    val totalCacheBytes: Long get() = coverCacheBytes + extractionCacheBytes
}

@Immutable
data class LocalLibrarySettingsUiState(
    val roots: List<LocalLibraryRoot> = emptyList(),
    val scanState: LocalScanState = LocalScanState.Idle,
    val cacheSummary: RootCacheSummary = RootCacheSummary(),
    val pendingRemoveRoot: LocalLibraryRoot? = null,
)

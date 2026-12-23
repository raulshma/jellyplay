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

@Immutable
data class LocalLibraryUiState(
    val series: List<LocalSeries> = emptyList(),
    val visibleSeries: List<LocalSeries> = emptyList(),
    val continueReading: List<LocalSeries> = emptyList(),
    val roots: List<LocalLibraryRoot> = emptyList(),
    val sources: List<String> = emptyList(),
    val query: LocalLibraryQuery = LocalLibraryQuery(),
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

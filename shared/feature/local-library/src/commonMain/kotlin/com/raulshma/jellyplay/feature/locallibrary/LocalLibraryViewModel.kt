package com.raulshma.jellyplay.feature.locallibrary

import com.raulshma.jellyplay.core.concurrency.runCatchingRethrowingCancellation
import com.raulshma.jellyplay.core.data.local.LocalCoverCache
import com.raulshma.jellyplay.core.data.local.LocalLibraryRepository
import com.raulshma.jellyplay.core.data.local.LocalLibraryScanner
import com.raulshma.jellyplay.core.data.local.ReadingStatsRepository
import com.raulshma.jellyplay.core.model.ReadingDayKeys
import com.raulshma.jellyplay.core.model.ReadingSession
import com.raulshma.jellyplay.core.model.ReadingStreakPolicy
import com.raulshma.jellyplay.core.model.RootLayoutMode
import com.raulshma.jellyplay.core.ui.viewmodel.JellyPlayViewModel
import kotlin.time.Clock
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext

class LocalLibraryViewModel(
    private val repository: LocalLibraryRepository,
    private val scanner: LocalLibraryScanner,
    private val coverCache: LocalCoverCache? = null,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val readingStatsRepository: ReadingStatsRepository? = null,
    private val todayDayKeyProvider: () -> Int = { ReadingDayKeys.keyFor(Clock.System.now().toEpochMilliseconds()) },
    dayTick: Flow<Int> = defaultLocalMidnightDayTickFlow(todayDayKeyProvider),
) : JellyPlayViewModel() {

    private val queryState = MutableStateFlow(LocalLibraryQuery())

    private val readingBadgeFlow: Flow<ReadingStatsBadge?> =
        readingStatsRepository?.let { statsRepo ->
            combine(statsRepo.observeAll(), dayTick) { sessions, todayDayKey ->
                val summary = ReadingStreakPolicy.summarize(sessions, todayDayKey)
                ReadingStatsBadge(
                    todayDurationMs = summary.todayDurationMs,
                    currentStreakDays = summary.currentStreakDays,
                    chaptersCompleted = summary.totalChaptersCompleted,
                )
            }
        } ?: flowOf(null)

    val uiState: StateFlow<LocalLibraryUiState> = stateIn(
        initial = LocalLibraryUiState(),
        started = SharingStarted.Eagerly,
        flow = combine(
            repository.observeSeries(),
            repository.observeRoots(),
            scanner.scanState,
            queryState,
            readingBadgeFlow,
        ) { allSeries, roots, scanState, query, badge ->
            val effectiveQuery = query.copy(
                rootAddedAtMs = roots.associate { it.id to it.addedAtMs },
            )
            LocalLibraryUiState(
                series = allSeries,
                visibleSeries = LocalLibraryFilterPolicy.filterAndSortSeries(allSeries, effectiveQuery),
                continueReading = LocalLibraryFilterPolicy.continueReadingItems(allSeries),
                roots = roots,
                sources = LocalLibraryFilterPolicy.availableSources(allSeries),
                query = effectiveQuery,
                scanState = scanState,
                readingStatsBadge = badge,
            )
        },
    )

    fun setSearchQuery(text: String) {
        queryState.update { it.copy(searchText = text) }
    }

    fun setStatusFilter(filter: LocalReadingStatusFilter) {
        queryState.update { it.copy(statusFilter = filter) }
    }

    fun setSourceFilter(source: String?) {
        queryState.update { it.copy(sourceFilter = source) }
    }

    fun setSort(sort: LocalLibrarySort) {
        queryState.update { it.copy(sort = sort) }
    }

    fun refresh() {
        launch {
            withContext(ioDispatcher) {
                runCatchingRethrowingCancellation { scanner.scanAllRoots() }
            }
        }
    }

    fun addFolder(
        treeUri: String,
        displayName: String,
        layoutMode: RootLayoutMode = RootLayoutMode.AUTO,
    ) {
        if (treeUri.isBlank()) return
        launch {
            withContext(ioDispatcher) {
                runCatchingRethrowingCancellation {
                    val root = repository.addOrRelinkRoot(treeUri, displayName, layoutMode)
                    scanner.scanRoot(root.id)
                }
            }
        }
    }

    fun coverPath(coverCacheKey: String?): String? =
        coverCacheKey?.let { key -> coverCache?.coverFilePath(key) }
}

/**
 * Emits the current local day key immediately and again at each local midnight
 * so [readingBadgeFlow] rolls over even with zero Room writes. Only the timer
 * suspension runs on [Dispatchers.Default] (test schedulers never chase it).
 */
private fun defaultLocalMidnightDayTickFlow(todayDayKeyProvider: () -> Int): Flow<Int> = flow {
    while (currentCoroutineContext().isActive) {
        emit(todayDayKeyProvider())
        val nowMs = Clock.System.now().toEpochMilliseconds()
        val waitMs = (ReadingDayKeys.nextDayStartEpochMs(nowMs) - nowMs).coerceAtLeast(1_000L)
        withContext(Dispatchers.Default) { delay(waitMs) }
    }
}

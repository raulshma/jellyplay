package com.raulshma.jellyplay.feature.locallibrary

import com.raulshma.jellyplay.core.concurrency.runCatchingRethrowingCancellation
import com.raulshma.jellyplay.core.data.local.LocalCoverCache
import com.raulshma.jellyplay.core.data.local.LocalLibraryRepository
import com.raulshma.jellyplay.core.data.local.LocalLibraryScanner
import com.raulshma.jellyplay.core.data.local.ReadingStatsRepository
import com.raulshma.jellyplay.core.datastore.library.LibraryStore
import com.raulshma.jellyplay.core.model.LocalLibraryViewPrefs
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
import kotlinx.coroutines.isActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

class LocalLibraryViewModel(
    private val repository: LocalLibraryRepository,
    private val scanner: LocalLibraryScanner,
    private val coverCache: LocalCoverCache? = null,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val readingStatsRepository: ReadingStatsRepository? = null,
    private val todayDayKeyProvider: () -> Int = { ReadingDayKeys.keyFor(Clock.System.now().toEpochMilliseconds()) },
    dayTick: Flow<Int> = defaultLocalMidnightDayTickFlow(todayDayKeyProvider),
    private val libraryStore: LibraryStore? = null,
) : JellyPlayViewModel() {

    /** Persisted browse prefs (sort/status/source/view/density/grouping); local truth when no store is wired (tests). */
    private val prefsState = MutableStateFlow(LocalLibraryViewPrefs())

    /** Session-only search text — deliberately not persisted with [prefsState]. */
    private val searchState = MutableStateFlow("")

    private val prefsWriteMutex = Mutex()

    init {
        libraryStore?.let { store ->
            launch {
                store.library.collect { prefsState.value = it.localLibraryViewPrefs }
            }
        }
    }

    private data class BrowseState(
        val query: LocalLibraryQuery,
        val viewMode: LocalLibraryViewMode,
        val posterDensity: LocalPosterDensity,
    )

    private val browseFlow: Flow<BrowseState> = combine(prefsState, searchState) { prefs, search ->
        BrowseState(
            query = LocalLibraryQuery(
                searchText = search,
                statusFilter = LocalLibraryFilterPolicy.statusFromToken(prefs.statusToken),
                sourceFilter = prefs.source,
                sort = LocalLibraryFilterPolicy.sortFromToken(prefs.sortToken),
                groupBySource = prefs.groupBySource,
            ),
            viewMode = LocalLibraryFilterPolicy.viewModeFromToken(prefs.viewModeToken),
            posterDensity = LocalLibraryFilterPolicy.densityFromToken(prefs.posterDensityToken),
        )
    }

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
            browseFlow,
            readingBadgeFlow,
        ) { allSeries, roots, scanState, browse, badge ->
            val effectiveQuery = browse.query.copy(
                rootAddedAtMs = roots.associate { it.id to it.addedAtMs },
            )
            val visibleSeries = LocalLibraryFilterPolicy.filterAndSortSeries(allSeries, effectiveQuery)
            val continueItems = if (LocalLibraryFilterPolicy.continueReadingVisible(effectiveQuery)) {
                LocalLibraryFilterPolicy.continueReadingItems(allSeries)
            } else {
                emptyList()
            }
            val gridSeries = LocalLibraryFilterPolicy.visibleWithoutContinue(visibleSeries, continueItems)
            LocalLibraryUiState(
                series = allSeries,
                visibleSeries = visibleSeries,
                gridSeries = gridSeries,
                continueReading = continueItems,
                roots = roots,
                sources = LocalLibraryFilterPolicy.availableSources(allSeries),
                statusCounts = LocalLibraryFilterPolicy.statusCounts(allSeries, effectiveQuery),
                sourceCounts = LocalLibraryFilterPolicy.sourceCounts(allSeries, effectiveQuery),
                query = effectiveQuery,
                viewMode = browse.viewMode,
                posterDensity = browse.posterDensity,
                sections = if (effectiveQuery.groupBySource) {
                    LocalLibraryFilterPolicy.groupIntoSections(gridSeries)
                } else {
                    emptyList()
                },
                scanState = scanState,
                readingStatsBadge = badge,
            )
        },
    )

    fun setSearchQuery(text: String) {
        searchState.value = text
    }

    fun setStatusFilter(filter: LocalReadingStatusFilter) {
        updatePrefs { it.copy(statusToken = filter.name) }
    }

    fun setSourceFilter(source: String?) {
        updatePrefs { it.copy(source = source) }
    }

    fun setSort(sort: LocalLibrarySort) {
        updatePrefs { it.copy(sortToken = sort.name) }
    }

    /** One fold for every "Clear filters" surface (tag row, empty state). */
    fun clearFilters() {
        setSearchQuery("")
        setStatusFilter(LocalReadingStatusFilter.ALL)
        setSourceFilter(null)
        setSort(LocalLibrarySort.TITLE)
    }

    fun setViewMode(viewMode: LocalLibraryViewMode) {
        updatePrefs { it.copy(viewModeToken = viewMode.name) }
    }

    fun setPosterDensity(density: LocalPosterDensity) {
        updatePrefs { it.copy(posterDensityToken = density.name) }
    }

    fun setGroupBySource(groupBySource: Boolean) {
        updatePrefs { it.copy(groupBySource = groupBySource) }
    }

    /** Optimistic local update first, then the serialized persisted write. */
    private fun updatePrefs(transform: (LocalLibraryViewPrefs) -> LocalLibraryViewPrefs) {
        val updated = transform(prefsState.value)
        prefsState.value = updated
        val store = libraryStore ?: return
        launch {
            prefsWriteMutex.withLock {
                runCatchingRethrowingCancellation { store.setLocalLibraryViewPrefs(updated) }
            }
        }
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

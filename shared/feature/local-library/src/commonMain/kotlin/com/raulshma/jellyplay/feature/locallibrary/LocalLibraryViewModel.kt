package com.raulshma.jellyplay.feature.locallibrary

import com.raulshma.jellyplay.core.concurrency.runCatchingRethrowingCancellation
import com.raulshma.jellyplay.core.data.local.LocalCoverCache
import com.raulshma.jellyplay.core.data.local.LocalLibraryRepository
import com.raulshma.jellyplay.core.data.local.LocalLibraryScanner
import com.raulshma.jellyplay.core.model.RootLayoutMode
import com.raulshma.jellyplay.core.ui.viewmodel.JellyPlayViewModel
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext

class LocalLibraryViewModel(
    private val repository: LocalLibraryRepository,
    private val scanner: LocalLibraryScanner,
    private val coverCache: LocalCoverCache? = null,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : JellyPlayViewModel() {

    private val queryState = MutableStateFlow(LocalLibraryQuery())

    val uiState: StateFlow<LocalLibraryUiState> = stateIn(
        initial = LocalLibraryUiState(),
        started = SharingStarted.Eagerly,
        flow = combine(
            repository.observeSeries(),
            repository.observeRoots(),
            scanner.scanState,
            queryState,
        ) { allSeries, roots, scanState, query ->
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

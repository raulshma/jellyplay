package com.raulshma.jellyplay.feature.locallibrary

import com.raulshma.jellyplay.core.concurrency.runCatchingRethrowingCancellation
import com.raulshma.jellyplay.core.data.local.LocalCoverCache
import com.raulshma.jellyplay.core.data.local.LocalLibraryRepository
import com.raulshma.jellyplay.core.data.local.LocalLibraryScanner
import com.raulshma.jellyplay.core.datastore.reader.ComicReadingMode
import com.raulshma.jellyplay.core.datastore.reader.ReaderStore
import com.raulshma.jellyplay.core.datastore.reader.SeriesReaderProfile
import com.raulshma.jellyplay.core.model.LocalChapter
import com.raulshma.jellyplay.core.model.LocalSeries
import com.raulshma.jellyplay.core.ui.viewmodel.JellyPlayViewModel
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext

@OptIn(ExperimentalCoroutinesApi::class)
class LocalSeriesDetailViewModel(
    private val repository: LocalLibraryRepository,
    private val scanner: LocalLibraryScanner,
    private val coverCache: LocalCoverCache? = null,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val readerStore: ReaderStore? = null,
) : JellyPlayViewModel() {

    private val seriesIdState = MutableStateFlow<String?>(null)
    private val selectedIdsState = MutableStateFlow<Set<String>>(emptySet())

    @Volatile
    private var loadedSeriesId: String? = null

    @Volatile
    private var latestSeries: LocalSeries? = null

    @Volatile
    private var latestChapters: List<LocalChapter> = emptyList()

    private val seriesFlow = seriesIdState.filterNotNull().flatMapLatest { id ->
        repository.observeSeries().map { list ->
            val match = list.firstOrNull { it.id == id }
            latestSeries = if (loadedSeriesId == id) match else latestSeries
            id to match
        }
    }

    private val chaptersFlow = seriesIdState.filterNotNull().flatMapLatest { id ->
        repository.observeChapters(id).map { chapters ->
            if (loadedSeriesId == id) latestChapters = chapters
            id to chapters
        }
    }

    private val baseUiStateFlow: Flow<LocalSeriesDetailUiState> = combine(
        seriesIdState,
        seriesFlow,
        chaptersFlow,
        selectedIdsState,
        scanner.scanState,
    ) { activeId, seriesPair, chaptersPair, selected, scanState ->
        val currentSeries = seriesPair.second.takeIf { seriesPair.first == activeId }
        val scopedChapters = chaptersPair.second.takeIf { chaptersPair.first == activeId }.orEmpty()
        val presentIds = scopedChapters.mapTo(mutableSetOf()) { it.id }
        LocalSeriesDetailUiState(
            series = currentSeries,
            chapters = scopedChapters,
            selectedChapterIds = selected.filterTo(mutableSetOf()) { it in presentIds },
            scanState = scanState,
            seriesResolved = activeId != null && seriesPair.first == activeId,
        )
    }

    private val seriesProfileFlow: Flow<SeriesReaderProfile?> = seriesIdState.flatMapLatest { id ->
        readerStore?.reader?.map { slice -> slice.seriesProfiles[id] } ?: flowOf(null)
    }

    val uiState: StateFlow<LocalSeriesDetailUiState> = stateIn(
        initial = LocalSeriesDetailUiState(),
        started = SharingStarted.Eagerly,
        flow = combine(baseUiStateFlow, seriesProfileFlow) { state, profile ->
            state.copy(seriesReaderProfile = profile)
        },
    )

    fun load(seriesId: String) {
        if (seriesId.isBlank() || loadedSeriesId == seriesId) return
        loadedSeriesId = seriesId
        latestSeries = null
        latestChapters = emptyList()
        selectedIdsState.value = emptySet()
        seriesIdState.value = seriesId
    }

    fun toggleSortOrder() {
        val current = latestSeries ?: return
        launch {
            withContext(ioDispatcher) {
                runCatchingRethrowingCancellation {
                    repository.setSeriesSortDescending(current.id, !current.sortDescending)
                }
            }
        }
    }

    fun toggleChapterSelection(chapterId: String) {
        selectedIdsState.update { selected ->
            if (chapterId in selected) selected - chapterId else selected + chapterId
        }
    }

    fun selectAll() {
        selectedIdsState.value = latestChapters
            .filterNot { it.missing }
            .mapTo(mutableSetOf()) { it.id }
    }

    fun clearSelection() {
        selectedIdsState.value = emptySet()
    }

    fun markSelectedRead(isRead: Boolean) {
        val ids = selectedIdsState.value.toList()
        if (ids.isEmpty()) return
        selectedIdsState.value = emptySet()
        setChaptersReadInternal(ids, isRead)
    }

    fun markChapterRead(chapterId: String, isRead: Boolean) {
        setChaptersReadInternal(listOf(chapterId), isRead)
    }

    fun markAllRead(isRead: Boolean) {
        val ids = latestChapters.filterNot { it.missing }.map { it.id }
        if (ids.isEmpty()) return
        setChaptersReadInternal(ids, isRead)
    }

    fun rescanSeriesRoot() {
        val rootId = latestSeries?.rootId ?: return
        launch {
            withContext(ioDispatcher) {
                runCatchingRethrowingCancellation { scanner.scanRoot(rootId) }
            }
        }
    }

    fun setSeriesReadingMode(mode: ComicReadingMode?) {
        val sid = loadedSeriesId ?: return
        val store = readerStore ?: return
        launch {
            withContext(ioDispatcher) {
                runCatchingRethrowingCancellation {
                    val updated = seriesProfileWithReadingMode(store.reader.value.seriesProfiles[sid], mode)
                    store.setSeriesReaderProfile(sid, updated)
                }
            }
        }
    }

    fun coverPath(coverCacheKey: String?): String? =
        coverCacheKey?.let { key -> coverCache?.coverFilePath(key) }

    private fun setChaptersReadInternal(ids: List<String>, isRead: Boolean) {
        launch {
            withContext(ioDispatcher) {
                runCatchingRethrowingCancellation { repository.setChaptersRead(ids, isRead) }
            }
        }
    }
}

/**
 * Updates only the `mode` axis of a sparse series profile so unrelated axes
 * (color filter, crop, webtoon gap, …) survive a shortcut-chip tap. Returns
 * `null` when clearing `mode` would leave an empty profile, which removes the key.
 */
internal fun seriesProfileWithReadingMode(
    current: SeriesReaderProfile?,
    mode: ComicReadingMode?,
): SeriesReaderProfile? {
    if (mode == null) {
        val cleared = (current ?: return null).copy(mode = null)
        return if (cleared.isEmpty) null else cleared
    }
    return (current ?: SeriesReaderProfile()).copy(mode = mode)
}

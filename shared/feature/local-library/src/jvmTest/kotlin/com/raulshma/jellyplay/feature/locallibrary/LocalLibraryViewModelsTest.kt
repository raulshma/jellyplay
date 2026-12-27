package com.raulshma.jellyplay.feature.locallibrary

import com.raulshma.jellyplay.core.data.local.LocalArchiveExtractionCacheControl
import com.raulshma.jellyplay.core.data.local.LocalCoverCache
import com.raulshma.jellyplay.core.data.local.LocalLibraryRepository
import com.raulshma.jellyplay.core.data.local.LocalLibraryScanner
import com.raulshma.jellyplay.core.data.local.LocalPageMetricsRepository
import com.raulshma.jellyplay.core.data.local.LocalScanState
import com.raulshma.jellyplay.core.datastore.library.LibrarySlice
import com.raulshma.jellyplay.core.datastore.library.LibraryStore
import com.raulshma.jellyplay.core.model.LocalChapter
import com.raulshma.jellyplay.core.model.LocalLibraryViewPrefs
import com.raulshma.jellyplay.core.model.LocalEntryFormat
import com.raulshma.jellyplay.core.model.LocalLibraryRoot
import com.raulshma.jellyplay.core.model.LocalPageMetrics
import com.raulshma.jellyplay.core.model.LocalRootStatus
import com.raulshma.jellyplay.core.model.LocalSeries
import com.raulshma.jellyplay.core.model.RootLayoutMode
import com.raulshma.jellyplay.core.testfixtures.MainDispatcherRule
import io.mockk.Runs
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class LocalLibraryViewModelsTest {

    private val testDispatcher = StandardTestDispatcher()

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule(testDispatcher)

    private lateinit var repository: FakeLocalLibraryRepository
    private lateinit var coverCache: FakeLocalCoverCache
    private lateinit var metricsRepository: FakeLocalPageMetricsRepository
    private lateinit var scanner: LocalLibraryScanner
    private lateinit var scanStateFlow: MutableStateFlow<LocalScanState>

    @BeforeTest
    fun setUp() {
        repository = FakeLocalLibraryRepository()
        coverCache = FakeLocalCoverCache(bytes = 4096L)
        metricsRepository = FakeLocalPageMetricsRepository()
        scanStateFlow = MutableStateFlow(LocalScanState.Idle)
        scanner = mockk(relaxed = false) {
            every { scanState } returns scanStateFlow
            coEvery { scanAllRoots() } just Runs
            coEvery { scanRoot(any()) } just Runs
        }
    }

    private fun TestScope.advance() {
        advanceUntilIdle()
    }

    private fun seedBasicLibrary(): List<LocalChapter> {
        val root1 = root("root-1", "Folder One", addedAtMs = 1_000L)
        val root2 = root("root-2", "Folder Two", addedAtMs = 2_000L)
        repository.rootsFlow.value = listOf(root1, root2)
        repository.seriesFlow.value = listOf(
            series("s-unread", "Alpha", "root-1", chapterCount = 3, unreadCount = 3, sourceName = "SourceA"),
            series("s-progress", "Beta", "root-2", chapterCount = 4, unreadCount = 2, sourceName = "SourceB", lastReadAtMs = 500L, lastReadChapterId = "c1"),
            series("s-done", "Gamma", "root-1", chapterCount = 2, unreadCount = 0, sourceName = "SourceA", lastReadAtMs = 900L),
        )
        val chapters = listOf(
            chapter("c1", "s-progress", sortOrder = 1, isRead = true),
            chapter("c2", "s-progress", sortOrder = 2, isRead = false, positionTicks = 10_000L, pageCount = 20),
            chapter("c3", "s-progress", sortOrder = 3, isRead = false, missing = true),
            chapter("u1", "s-unread", sortOrder = 1, isRead = false),
            chapter("u2", "s-unread", sortOrder = 2, isRead = false),
            chapter("u3", "s-unread", sortOrder = 3, isRead = false),
            chapter("d1", "s-done", sortOrder = 1, isRead = true),
            chapter("d2", "s-done", sortOrder = 2, isRead = true),
        )
        repository.chaptersFlow.value = chapters
        return chapters
    }

    // ── LocalLibraryViewModel ──────────────────────────────────────────────

    @Test
    fun libraryUiState_derivesVisibleContinueReadingSourcesAndRootTimestamps() = runTest(testDispatcher) {
        seedBasicLibrary()
        val vm = LocalLibraryViewModel(
            repository = repository,
            scanner = scanner,
            coverCache = coverCache,
            ioDispatcher = testDispatcher,
        )
        advance()

        val state = vm.uiState.value
        assertEquals(3, state.series.size)
        assertEquals(3, state.visibleSeries.size)
        assertEquals(mapOf("root-1" to 1_000L, "root-2" to 2_000L), state.query.rootAddedAtMs)
        assertEquals(listOf("SourceA", "SourceB"), state.sources)
        assertEquals(listOf("s-progress"), state.continueReading.map { it.id })
        assertEquals(LocalScanState.Idle, state.scanState)
    }

    @Test
    fun libraryUiState_gridExcludesContinue_andContinueHidesWhenFiltered() = runTest(testDispatcher) {
        seedBasicLibrary()
        val vm = LocalLibraryViewModel(repository, scanner, coverCache, testDispatcher)
        advance()

        assertEquals(listOf("s-progress"), vm.uiState.value.continueReading.map { it.id })
        assertEquals(listOf("s-unread", "s-done"), vm.uiState.value.gridSeries.map { it.id })
        assertEquals(3, vm.uiState.value.statusCounts[LocalReadingStatusFilter.ALL])
        assertEquals(1, vm.uiState.value.statusCounts[LocalReadingStatusFilter.UNREAD])
        assertEquals(1, vm.uiState.value.statusCounts[LocalReadingStatusFilter.IN_PROGRESS])
        assertEquals(1, vm.uiState.value.statusCounts[LocalReadingStatusFilter.COMPLETED])

        vm.setSearchQuery("beta")
        advance()
        assertTrue(vm.uiState.value.continueReading.isEmpty())
        assertEquals(listOf("s-progress"), vm.uiState.value.gridSeries.map { it.id })
    }

    @Test
    fun persistedViewPrefs_seedUiState_andSettersWriteThrough() = runTest(testDispatcher) {
        seedBasicLibrary()
        val captured = slot<LocalLibraryViewPrefs>()
        val prefsFlow = MutableStateFlow(
            LibrarySlice(
                localLibraryViewPrefs = LocalLibraryViewPrefs(
                    sortToken = "RECENTLY_READ",
                    viewModeToken = "LIST",
                    posterDensityToken = "LARGE",
                    groupBySource = true,
                ),
            ),
        )
        val store = mockk<LibraryStore> {
            every { library } returns prefsFlow
            coEvery { setLocalLibraryViewPrefs(capture(captured)) } just Runs
        }
        val vm = LocalLibraryViewModel(
            repository = repository,
            scanner = scanner,
            coverCache = coverCache,
            ioDispatcher = testDispatcher,
            libraryStore = store,
        )
        advance()

        assertEquals(LocalLibrarySort.RECENTLY_READ, vm.uiState.value.query.sort)
        assertEquals(LocalLibraryViewMode.LIST, vm.uiState.value.viewMode)
        assertEquals(LocalPosterDensity.LARGE, vm.uiState.value.posterDensity)
        assertTrue(vm.uiState.value.query.groupBySource)

        vm.setStatusFilter(LocalReadingStatusFilter.IN_PROGRESS)
        advance()
        assertEquals(LocalReadingStatusFilter.IN_PROGRESS, vm.uiState.value.query.statusFilter)
        assertEquals("IN_PROGRESS", captured.captured.statusToken)
    }

    @Test
    fun libraryQuerySetters_updateFiltersSortAndSearch() = runTest(testDispatcher) {
        seedBasicLibrary()
        val vm = LocalLibraryViewModel(repository, scanner, coverCache, testDispatcher)
        advance()

        vm.setStatusFilter(LocalReadingStatusFilter.UNREAD)
        advance()
        assertEquals(listOf("s-unread"), vm.uiState.value.visibleSeries.map { it.id })

        vm.setStatusFilter(LocalReadingStatusFilter.ALL)
        vm.setSourceFilter("SourceB")
        advance()
        assertEquals(listOf("s-progress"), vm.uiState.value.visibleSeries.map { it.id })

        vm.setSourceFilter(null)
        vm.setSearchQuery("beta")
        advance()
        assertEquals(listOf("s-progress"), vm.uiState.value.visibleSeries.map { it.id })

        vm.setSearchQuery("")
        vm.setSort(LocalLibrarySort.RECENTLY_ADDED)
        advance()
        assertEquals(LocalLibrarySort.RECENTLY_ADDED, vm.uiState.value.query.sort)
        assertEquals("s-progress", vm.uiState.value.visibleSeries.first().id)

        vm.setSort(LocalLibrarySort.TITLE)
        advance()
        assertEquals(listOf("Alpha", "Beta", "Gamma"), vm.uiState.value.visibleSeries.map { it.title })
    }

    @Test
    fun libraryClearFilters_resetsSearchStatusSourceAndSort() = runTest(testDispatcher) {
        seedBasicLibrary()
        val vm = LocalLibraryViewModel(repository, scanner, coverCache, testDispatcher)
        advance()

        vm.setSearchQuery("beta")
        vm.setStatusFilter(LocalReadingStatusFilter.UNREAD)
        vm.setSourceFilter("SourceB")
        vm.setSort(LocalLibrarySort.UNREAD_COUNT)
        advance()
        assertTrue(vm.uiState.value.visibleSeries.isEmpty())

        vm.clearFilters()
        advance()
        val query = vm.uiState.value.query
        assertEquals("", query.searchText)
        assertEquals(LocalReadingStatusFilter.ALL, query.statusFilter)
        assertEquals(null, query.sourceFilter)
        assertEquals(LocalLibrarySort.TITLE, query.sort)
        assertEquals(listOf("Alpha", "Beta", "Gamma"), vm.uiState.value.visibleSeries.map { it.title })
    }

    @Test
    fun addFolder_persistsRootAndScansIt_blankUriIgnored_andRefreshScansAll() = runTest(testDispatcher) {
        seedBasicLibrary()
        val vm = LocalLibraryViewModel(repository, scanner, coverCache, testDispatcher)
        advance()

        vm.addFolder("", "Blank")
        advance()
        assertEquals(2, repository.rootsFlow.value.size)

        vm.addFolder("content://tree/new", "New Folder", RootLayoutMode.GENERIC)
        advance()

        val newRoot = repository.rootsFlow.value.firstOrNull { it.treeUri == "content://tree/new" }
        assertNotNull(newRoot)
        assertEquals(RootLayoutMode.GENERIC, newRoot.layoutMode)
        assertEquals(3, vm.uiState.value.roots.size)
        coVerify(exactly = 1) { scanner.scanRoot(newRoot.id) }

        vm.refresh()
        advance()
        coVerify(exactly = 1) { scanner.scanAllRoots() }
    }

    @Test
    fun libraryUiState_reflectsScannerScanStateFlow() = runTest(testDispatcher) {
        seedBasicLibrary()
        val vm = LocalLibraryViewModel(repository, scanner, coverCache, testDispatcher)
        advance()

        val scanning = LocalScanState.Scanning("root-1", "Folder One", 1, 4)
        scanStateFlow.value = scanning
        advance()
        assertEquals(scanning, vm.uiState.value.scanState)

        val error = LocalScanState.Error("root-1", "disk offline")
        scanStateFlow.value = error
        advance()
        assertEquals(error, vm.uiState.value.scanState)
    }

    @Test
    fun coverPath_delegatesToCoverCacheWhenPresent() {
        coverCache.paths["cover.webp"] = "/tmp/covers/cover.webp"
        val vmWithCache = LocalLibraryViewModel(repository, scanner, coverCache, testDispatcher)
        assertEquals("/tmp/covers/cover.webp", vmWithCache.coverPath("cover.webp"))
        assertNull(vmWithCache.coverPath(null))

        val vmWithoutCache = LocalLibraryViewModel(repository, scanner, null, testDispatcher)
        assertNull(vmWithoutCache.coverPath("cover.webp"))
    }

    // ── LocalSeriesDetailViewModel ─────────────────────────────────────────

    @Test
    fun detailLoad_observesRequestedSeriesAndChapters_withoutBleedingAcrossIds() = runTest(testDispatcher) {
        seedBasicLibrary()
        val vm = LocalSeriesDetailViewModel(repository, scanner, coverCache, testDispatcher)
        advance()
        assertFalse(vm.uiState.value.seriesResolved)
        assertNull(vm.uiState.value.series)

        vm.load("s-progress")
        advance()
        assertEquals("s-progress", vm.uiState.value.series?.id)
        assertTrue(vm.uiState.value.seriesResolved)
        assertTrue(vm.uiState.value.chapters.all { it.seriesId == "s-progress" })

        vm.toggleChapterSelection("c2")
        advance()
        assertEquals(setOf("c2"), vm.uiState.value.selectedChapterIds)

        vm.load("s-unread")
        advance()
        assertEquals("s-unread", vm.uiState.value.series?.id)
        assertTrue(vm.uiState.value.chapters.isNotEmpty())
        assertTrue(vm.uiState.value.chapters.all { it.seriesId == "s-unread" })
        assertTrue(vm.uiState.value.selectedChapterIds.isEmpty())

        vm.load("does-not-exist")
        advance()
        assertTrue(vm.uiState.value.seriesResolved)
        assertNull(vm.uiState.value.series)
        assertTrue(vm.uiState.value.chapters.isEmpty())
    }

    @Test
    fun detailSortToggle_flipsSeriesSortDescendingAndReordersChapters() = runTest(testDispatcher) {
        seedBasicLibrary()
        val vm = LocalSeriesDetailViewModel(repository, scanner, coverCache, testDispatcher)
        vm.load("s-progress")
        advance()
        assertEquals(listOf("c1", "c2", "c3"), vm.uiState.value.chapters.map { it.id })

        vm.toggleSortOrder()
        advance()
        assertEquals(listOf("s-progress" to true), repository.sortUpdates)
        assertEquals(listOf("c3", "c2", "c1"), vm.uiState.value.chapters.map { it.id })
        assertEquals(true, vm.uiState.value.series?.sortDescending)
    }

    @Test
    fun detailSelection_selectAllSkipsMissing_toggleClearAndPruneDisappearedIds() = runTest(testDispatcher) {
        seedBasicLibrary()
        val vm = LocalSeriesDetailViewModel(repository, scanner, coverCache, testDispatcher)
        vm.load("s-progress")
        advance()

        vm.selectAll()
        advance()
        assertEquals(setOf("c1", "c2"), vm.uiState.value.selectedChapterIds)

        vm.toggleChapterSelection("c1")
        advance()
        assertEquals(setOf("c2"), vm.uiState.value.selectedChapterIds)

        vm.toggleChapterSelection("c3")
        advance()
        assertEquals(setOf("c2", "c3"), vm.uiState.value.selectedChapterIds)

        repository.chaptersFlow.value = repository.chaptersFlow.value.filterNot { it.id == "c3" }
        advance()
        assertEquals(setOf("c2"), vm.uiState.value.selectedChapterIds)

        vm.clearSelection()
        advance()
        assertTrue(vm.uiState.value.selectedChapterIds.isEmpty())
        assertFalse(vm.uiState.value.selectionActive)
    }

    @Test
    fun detailMarkSelectedRead_clearsSelectionBeforeDispatchingAndMarksChapters() = runTest(testDispatcher) {
        seedBasicLibrary()
        val vm = LocalSeriesDetailViewModel(repository, scanner, coverCache, testDispatcher)
        vm.load("s-unread")
        advance()

        vm.selectAll()
        advance()
        assertEquals(setOf("u1", "u2", "u3"), vm.uiState.value.selectedChapterIds)

        val gate = CompletableDeferred<Unit>()
        repository.beforeSetChaptersRead = { gate.await() }
        vm.markSelectedRead(true)
        advance()

        assertTrue(vm.uiState.value.selectedChapterIds.isEmpty())
        assertTrue(repository.readMarks.isEmpty())

        gate.complete(Unit)
        advance()

        assertEquals(listOf(setOf("u1", "u2", "u3") to true), repository.readMarks.map { it.first.toSet() to it.second })
        assertTrue(repository.chaptersFlow.value.filter { it.seriesId == "s-unread" }.all { it.isRead })

        vm.markChapterRead("u1", false)
        advance()
        assertFalse(repository.chaptersFlow.value.first { it.id == "u1" }.isRead)
    }

    @Test
    fun detailMarkAllRead_skipsMissingChapters_andRescanUsesSeriesRoot() = runTest(testDispatcher) {
        seedBasicLibrary()
        val vm = LocalSeriesDetailViewModel(repository, scanner, coverCache, testDispatcher)
        vm.load("s-progress")
        advance()

        vm.markAllRead(true)
        advance()

        val progressChapters = repository.chaptersFlow.value.filter { it.seriesId == "s-progress" }
        assertTrue(progressChapters.first { it.id == "c2" }.isRead)
        assertFalse(progressChapters.first { it.id == "c3" }.isRead)

        vm.rescanSeriesRoot()
        advance()
        coVerify(exactly = 1) { scanner.scanRoot("root-2") }
    }

    @Test
    fun detailRescanBeforeLoad_isNoOp() = runTest(testDispatcher) {
        seedBasicLibrary()
        val vm = LocalSeriesDetailViewModel(repository, scanner, coverCache, testDispatcher)
        advance()
        vm.rescanSeriesRoot()
        advance()
        coVerify(exactly = 0) { scanner.scanRoot(any()) }
    }

    // ── LocalLibrarySettingsViewModel ──────────────────────────────────────

    @Test
    fun settingsUiState_emitsRootsAndInitialCoverCacheSize() = runTest(testDispatcher) {
        seedBasicLibrary()
        val vm = LocalLibrarySettingsViewModel(
            repository = repository,
            scanner = scanner,
            coverCache = coverCache,
            metricsRepository = metricsRepository,
            ioDispatcher = testDispatcher,
        )
        advance()

        assertEquals(2, vm.uiState.value.roots.size)
        assertEquals(4096L, vm.uiState.value.cacheSummary.coverCacheBytes)
        assertNull(vm.uiState.value.pendingRemoveRoot)
    }

    @Test
    fun settingsAddOrRelink_persistsAndScans_updateLayout_updatesAndScans() = runTest(testDispatcher) {
        seedBasicLibrary()
        val vm = LocalLibrarySettingsViewModel(repository, scanner, coverCache, metricsRepository, testDispatcher)
        advance()

        vm.addOrRelinkRoot("content://tree/extra", "Extra", RootLayoutMode.LOCAL_BY_SERIES)
        advance()
        val added = repository.rootsFlow.value.first { it.treeUri == "content://tree/extra" }
        assertEquals(RootLayoutMode.LOCAL_BY_SERIES, added.layoutMode)
        coVerify(exactly = 1) { scanner.scanRoot(added.id) }

        vm.updateLayoutMode("root-1", RootLayoutMode.DOWNLOADS_BY_SOURCE)
        advance()
        assertEquals(RootLayoutMode.DOWNLOADS_BY_SOURCE, repository.getRoot("root-1")?.layoutMode)
        coVerify(exactly = 1) { scanner.scanRoot("root-1") }
    }

    @Test
    fun settingsReindex_triggersRootAndFullScans() = runTest(testDispatcher) {
        seedBasicLibrary()
        val vm = LocalLibrarySettingsViewModel(repository, scanner, coverCache, metricsRepository, testDispatcher)
        advance()

        vm.reindexRoot("root-2")
        advance()
        coVerify(exactly = 1) { scanner.scanRoot("root-2") }

        vm.reindexAll()
        advance()
        coVerify(exactly = 1) { scanner.scanAllRoots() }
    }

    @Test
    fun settingsRemove_requestAndDismissDoesNotRemove_keepHistoryKeepsRows() = runTest(testDispatcher) {
        seedBasicLibrary()
        val vm = LocalLibrarySettingsViewModel(repository, scanner, coverCache, metricsRepository, testDispatcher)
        advance()

        val root1 = repository.getRoot("root-1")!!
        vm.requestRemoveRoot(root1)
        advance()
        assertEquals("root-1", vm.uiState.value.pendingRemoveRoot?.id)

        vm.dismissRemoveRoot()
        advance()
        assertNull(vm.uiState.value.pendingRemoveRoot)
        assertEquals(2, repository.rootsFlow.value.size)
        assertTrue(repository.removeRootCalls.isEmpty())

        val gate = CompletableDeferred<Unit>()
        repository.beforeRemoveRoot = { gate.await() }
        vm.requestRemoveRoot(root1)
        advance()
        vm.confirmRemoveRoot(deleteProgressAndBookmarks = false)
        advance()

        assertNull(vm.uiState.value.pendingRemoveRoot)
        assertTrue(repository.removeRootCalls.isEmpty())

        gate.complete(Unit)
        advance()

        assertEquals(listOf("root-1" to false), repository.removeRootCalls)
        assertEquals(listOf("root-2"), vm.uiState.value.roots.map { it.id })
        assertTrue(repository.seriesFlow.value.any { it.rootId == "root-1" })
        assertTrue(vm.uiState.value.roots.none { it.id == "root-1" })
    }

    @Test
    fun settingsConfirmRemove_deleteProgressRemovesSeriesAndChapters_forThatRootOnly() = runTest(testDispatcher) {
        seedBasicLibrary()
        val vm = LocalLibrarySettingsViewModel(repository, scanner, coverCache, metricsRepository, testDispatcher)
        advance()

        val root1 = repository.getRoot("root-1")!!
        vm.requestRemoveRoot(root1)
        vm.confirmRemoveRoot(deleteProgressAndBookmarks = true)
        advance()

        assertEquals(listOf("root-1" to true), repository.removeRootCalls)
        assertTrue(repository.seriesFlow.value.none { it.rootId == "root-1" })
        assertTrue(repository.seriesFlow.value.any { it.rootId == "root-2" })
        assertTrue(repository.chaptersFlow.value.none { it.seriesId == "s-unread" })
        assertTrue(repository.chaptersFlow.value.any { it.seriesId == "s-progress" })
    }

    @Test
    fun settingsConfirmRemove_withoutTarget_isNoOp() = runTest(testDispatcher) {
        seedBasicLibrary()
        val vm = LocalLibrarySettingsViewModel(repository, scanner, coverCache, metricsRepository, testDispatcher)
        advance()

        vm.confirmRemoveRoot(deleteProgressAndBookmarks = true)
        advance()
        assertTrue(repository.removeRootCalls.isEmpty())
        assertEquals(2, repository.rootsFlow.value.size)
    }

    @Test
    fun settingsClearCaches_clearsCoverAndMetricsAndRefreshesSize() = runTest(testDispatcher) {
        seedBasicLibrary()
        val vm = LocalLibrarySettingsViewModel(repository, scanner, coverCache, metricsRepository, testDispatcher)
        advance()
        assertEquals(4096L, vm.uiState.value.cacheSummary.coverCacheBytes)

        vm.clearCaches()
        advance()

        assertEquals(1, coverCache.clearAllCalls)
        assertEquals(1, metricsRepository.clearCalls)
        assertTrue(repository.clearAllCoverRefsCalled)
        assertEquals(0L, vm.uiState.value.cacheSummary.coverCacheBytes)
    }

    @Test
    fun settingsClearCaches_clearsRoomCoverRefsSoScansCanRegenerateCovers() = runTest(testDispatcher) {
        seedBasicLibrary()
        repository.seriesFlow.value = repository.seriesFlow.value.mapIndexed { index, s ->
            s.copy(coverCacheKey = "cover-$index.webp", coverFingerprint = "fp-$index")
        }
        coverCache.storeCover("s-unread", "fp-0", byteArrayOf(1, 2, 3))
        assertTrue(coverCache.paths.isNotEmpty())
        assertTrue(repository.seriesFlow.value.all { it.coverCacheKey != null && it.coverFingerprint != null })

        val vm = LocalLibrarySettingsViewModel(repository, scanner, coverCache, metricsRepository, testDispatcher)
        advance()
        vm.clearCaches()
        advance()

        assertEquals(1, coverCache.clearAllCalls)
        assertEquals(1, metricsRepository.clearCalls)
        assertTrue(repository.clearAllCoverRefsCalled)
        assertTrue(coverCache.paths.isEmpty())
        assertFalse(coverCache.coverExists("cover-0.webp"))
        assertTrue(repository.seriesFlow.value.all { it.coverCacheKey == null && it.coverFingerprint == null })
        assertEquals(3, repository.seriesFlow.value.size)
    }

    @Test
    fun settingsClearCaches_alsoClearsExtractionCacheAndShowsCombinedBytes() = runTest(testDispatcher) {
        seedBasicLibrary()
        val extractionCache = FakeExtractionCacheControl(bytes = 8192L)
        val vm = LocalLibrarySettingsViewModel(
            repository = repository,
            scanner = scanner,
            coverCache = coverCache,
            metricsRepository = metricsRepository,
            ioDispatcher = testDispatcher,
            extractionCache = extractionCache,
        )
        advance()

        assertEquals(4096L, vm.uiState.value.cacheSummary.coverCacheBytes)
        assertEquals(8192L, vm.uiState.value.cacheSummary.extractionCacheBytes)
        assertEquals(12288L, vm.uiState.value.cacheSummary.totalCacheBytes)

        vm.clearCaches()
        advance()

        assertEquals(1, coverCache.clearAllCalls)
        assertEquals(1, metricsRepository.clearCalls)
        assertEquals(1, extractionCache.clearAllCalls)
        assertEquals(0L, vm.uiState.value.cacheSummary.coverCacheBytes)
        assertEquals(0L, vm.uiState.value.cacheSummary.extractionCacheBytes)
        assertEquals(0L, vm.uiState.value.cacheSummary.totalCacheBytes)
    }

    private class FakeExtractionCacheControl(
        private var bytes: Long,
    ) : LocalArchiveExtractionCacheControl {
        var clearAllCalls: Int = 0

        override suspend fun clearAll() {
            clearAllCalls++
            bytes = 0L
        }

        override suspend fun cacheSizeBytes(): Long = bytes
    }

    // ── Fixtures & fakes ───────────────────────────────────────────────────

    private fun root(
        id: String,
        displayName: String,
        addedAtMs: Long = 1_000L,
        layoutMode: RootLayoutMode = RootLayoutMode.AUTO,
    ) = LocalLibraryRoot(
        id = id,
        treeUri = "content://tree/$id",
        displayName = displayName,
        layoutMode = layoutMode,
        status = LocalRootStatus.AVAILABLE,
        lastIndexedAtMs = null,
        addedAtMs = addedAtMs,
    )

    private fun series(
        id: String,
        title: String,
        rootId: String,
        chapterCount: Int,
        unreadCount: Int,
        sourceName: String? = null,
        lastReadAtMs: Long? = null,
        lastReadChapterId: String? = null,
    ) = LocalSeries(
        id = id,
        rootId = rootId,
        relativePath = title,
        sourceName = sourceName,
        title = title,
        lastReadAtMs = lastReadAtMs,
        lastReadChapterId = lastReadChapterId,
        unreadCount = unreadCount,
        chapterCount = chapterCount,
    )

    private fun chapter(
        id: String,
        seriesId: String,
        sortOrder: Int,
        isRead: Boolean,
        positionTicks: Long = 0L,
        pageCount: Int = 10,
        missing: Boolean = false,
    ) = LocalChapter(
        id = id,
        seriesId = seriesId,
        relativePath = "$id.cbz",
        documentUri = "content://doc/$id",
        format = LocalEntryFormat.CBZ,
        rawFileName = "$id.cbz",
        displayTitle = id,
        sortOrder = sortOrder,
        pageCount = pageCount,
        positionTicks = positionTicks,
        isRead = isRead,
        missing = missing,
    )

    private class FakeLocalCoverCache(
        private var bytes: Long,
    ) : LocalCoverCache {
        val paths = mutableMapOf<String, String>()
        var clearAllCalls: Int = 0

        override suspend fun storeCover(seriesId: String, fingerprint: String, rawBytes: ByteArray): String? {
            val key = "$seriesId.webp"
            paths[key] = "/fake/$key"
            return key
        }

        override suspend fun deleteCover(seriesId: String) {
            paths.remove("$seriesId.webp")
        }

        override suspend fun clearAll() {
            clearAllCalls++
            bytes = 0L
            paths.clear()
        }

        override suspend fun cacheSizeBytes(): Long = bytes

        override fun coverFilePath(coverCacheKey: String): String? = paths[coverCacheKey]

        override suspend fun coverExists(coverCacheKey: String): Boolean = paths.containsKey(coverCacheKey)
    }

    private class FakeLocalPageMetricsRepository : LocalPageMetricsRepository {
        var clearCalls: Int = 0

        override suspend fun getForBook(bookKey: String, fingerprint: String): List<LocalPageMetrics> = emptyList()

        override suspend fun putAll(rows: List<LocalPageMetrics>) = Unit

        override suspend fun updateCropRect(
            bookKey: String,
            fingerprint: String,
            pageIndex: Int,
            cropLeft: Int?,
            cropTop: Int?,
            cropRight: Int?,
            cropBottom: Int?,
        ) = Unit

        override suspend fun deleteForBook(bookKey: String) = Unit

        override suspend fun deleteForBooks(bookKeys: List<String>) = Unit

        override suspend fun evictOldest(keepCount: Int) = Unit

        override suspend fun clear() {
            clearCalls++
        }
    }

    private class FakeLocalLibraryRepository : LocalLibraryRepository {
        val rootsFlow = MutableStateFlow<List<LocalLibraryRoot>>(emptyList())
        val seriesFlow = MutableStateFlow<List<LocalSeries>>(emptyList())
        val chaptersFlow = MutableStateFlow<List<LocalChapter>>(emptyList())

        val removeRootCalls = mutableListOf<Pair<String, Boolean>>()
        val readMarks = mutableListOf<Pair<List<String>, Boolean>>()
        var beforeSetChaptersRead: (suspend () -> Unit)? = null
        var beforeRemoveRoot: (suspend () -> Unit)? = null
        val sortUpdates = mutableListOf<Pair<String, Boolean>>()
        var clearAllCoverRefsCalled: Boolean = false

        private var nextId = 100L

        override fun observeRoots(): Flow<List<LocalLibraryRoot>> =
            rootsFlow.map { list -> list.filterNot { it.detached } }

        override fun observeHasConfiguredRoots(): Flow<Boolean> =
            rootsFlow.map { list -> list.any { !it.detached } }

        override fun observeSeries(): Flow<List<LocalSeries>> =
            combine(seriesFlow, rootsFlow) { allSeries, roots ->
                val activeRootIds = roots.filterNot { it.detached }.mapTo(mutableSetOf()) { it.id }
                allSeries.filter { it.rootId in activeRootIds }
            }

        override fun observeChapters(seriesId: String): Flow<List<LocalChapter>> =
            combine(chaptersFlow, seriesFlow) { chapters, seriesList ->
                val descending = seriesList.firstOrNull { it.id == seriesId }?.sortDescending == true
                val ordered = chapters
                    .filter { it.seriesId == seriesId }
                    .sortedWith(compareBy({ it.sortOrder }, { it.rawFileName }))
                if (descending) ordered.reversed() else ordered
            }

        override suspend fun getChapter(chapterId: String): LocalChapter? =
            chaptersFlow.value.firstOrNull { it.id == chapterId }

        override suspend fun getSeries(seriesId: String): LocalSeries? =
            seriesFlow.value.firstOrNull { it.id == seriesId }

        override suspend fun getRoot(rootId: String): LocalLibraryRoot? =
            rootsFlow.value.firstOrNull { it.id == rootId }

        override suspend fun getActiveRoots(): List<LocalLibraryRoot> =
            rootsFlow.value.filter { !it.detached && it.status == LocalRootStatus.AVAILABLE }

        override suspend fun addOrRelinkRoot(
            treeUri: String,
            displayName: String,
            layoutMode: RootLayoutMode,
        ): LocalLibraryRoot {
            val existing = rootsFlow.value.firstOrNull { it.treeUri == treeUri }
            val root = if (existing != null) {
                existing.copy(
                    displayName = displayName,
                    layoutMode = layoutMode,
                    detached = false,
                    status = LocalRootStatus.AVAILABLE,
                )
            } else {
                LocalLibraryRoot(
                    id = "root-added-${++nextId}",
                    treeUri = treeUri,
                    displayName = displayName,
                    layoutMode = layoutMode,
                    status = LocalRootStatus.AVAILABLE,
                    lastIndexedAtMs = null,
                    addedAtMs = 10_000L + nextId,
                )
            }
            rootsFlow.value = rootsFlow.value.filterNot { it.id == root.id } + root
            return root
        }

        override suspend fun updateRootLayoutMode(rootId: String, layoutMode: RootLayoutMode) {
            rootsFlow.value = rootsFlow.value.map { root ->
                if (root.id == rootId) root.copy(layoutMode = layoutMode) else root
            }
        }

        override suspend fun setRootStatus(rootId: String, status: LocalRootStatus) {
            rootsFlow.value = rootsFlow.value.map { root ->
                if (root.id == rootId) root.copy(status = status) else root
            }
        }

        override suspend fun removeRoot(rootId: String, deleteProgressAndBookmarks: Boolean) {
            beforeRemoveRoot?.invoke()
            removeRootCalls += rootId to deleteProgressAndBookmarks
            if (deleteProgressAndBookmarks) {
                val removedSeriesIds = seriesFlow.value.filter { it.rootId == rootId }.mapTo(mutableSetOf()) { it.id }
                rootsFlow.value = rootsFlow.value.filterNot { it.id == rootId }
                seriesFlow.value = seriesFlow.value.filterNot { it.rootId == rootId }
                chaptersFlow.value = chaptersFlow.value.filterNot { it.seriesId in removedSeriesIds }
            } else {
                rootsFlow.value = rootsFlow.value.map { root ->
                    if (root.id == rootId) root.copy(detached = true) else root
                }
            }
        }

        override suspend fun updateChapterProgress(chapterId: String, positionTicks: Long, pageCount: Int) {
            chaptersFlow.value = chaptersFlow.value.map { chapter ->
                if (chapter.id == chapterId) chapter.copy(positionTicks = positionTicks, pageCount = pageCount) else chapter
            }
        }

        override suspend fun setChaptersRead(chapterIds: List<String>, isRead: Boolean) {
            beforeSetChaptersRead?.invoke()
            readMarks += chapterIds to isRead
            val ids = chapterIds.toSet()
            chaptersFlow.value = chaptersFlow.value.map { chapter ->
                if (chapter.id in ids) chapter.copy(isRead = isRead) else chapter
            }
        }

        override suspend fun setSeriesSortDescending(seriesId: String, descending: Boolean) {
            sortUpdates += seriesId to descending
            seriesFlow.value = seriesFlow.value.map { item ->
                if (item.id == seriesId) item.copy(sortDescending = descending) else item
            }
        }

        override suspend fun getExistingSeries(rootId: String): List<LocalSeries> =
            seriesFlow.value.filter { it.rootId == rootId }

        override suspend fun getExistingChapters(rootId: String): List<LocalChapter> {
            val seriesIds = seriesFlow.value.filter { it.rootId == rootId }.mapTo(mutableSetOf()) { it.id }
            return chaptersFlow.value.filter { it.seriesId in seriesIds }
        }

        override suspend fun upsertScannedRows(
            rootId: String,
            series: List<LocalSeries>,
            chapters: List<LocalChapter>,
        ) {
            val newSeriesIds = series.mapTo(mutableSetOf()) { it.id }
            val incomingChaptersById = chapters.associateBy { it.id }
            seriesFlow.value = seriesFlow.value.filterNot { it.id in newSeriesIds } + series
            chaptersFlow.value = chaptersFlow.value.filterNot { it.id in incomingChaptersById.keys } + chapters
        }

        override suspend fun finishRootScan(
            rootId: String,
            presentSeriesIds: List<String>,
            seenChapterIdsBySeries: Map<String, List<String>>,
            status: LocalRootStatus,
            indexedAtMs: Long,
            detectedLayout: RootLayoutMode?,
        ) {
            rootsFlow.value = rootsFlow.value.map { root ->
                if (root.id == rootId) {
                    root.copy(
                        lastIndexedAtMs = indexedAtMs,
                        status = status,
                        detectedLayout = detectedLayout,
                    )
                } else {
                    root
                }
            }
        }

        override suspend fun markRootUnavailable(rootId: String, status: LocalRootStatus) {
            rootsFlow.value = rootsFlow.value.map { root ->
                if (root.id == rootId) root.copy(status = status) else root
            }
        }

        override suspend fun updateSeriesCover(seriesId: String, coverCacheKey: String?, coverFingerprint: String?) {
            seriesFlow.value = seriesFlow.value.map { item ->
                if (item.id == seriesId) item.copy(coverCacheKey = coverCacheKey, coverFingerprint = coverFingerprint) else item
            }
        }

        override suspend fun clearAllCoverRefs() {
            clearAllCoverRefsCalled = true
            seriesFlow.value = seriesFlow.value.map { item ->
                item.copy(coverCacheKey = null, coverFingerprint = null)
            }
        }
    }
}

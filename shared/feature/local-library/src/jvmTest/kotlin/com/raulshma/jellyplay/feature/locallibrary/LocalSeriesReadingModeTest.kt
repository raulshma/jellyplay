package com.raulshma.jellyplay.feature.locallibrary

import com.raulshma.jellyplay.core.data.local.LocalLibraryRepository
import com.raulshma.jellyplay.core.data.local.LocalLibraryScanner
import com.raulshma.jellyplay.core.data.local.LocalScanState
import com.raulshma.jellyplay.core.datastore.reader.ColorFilterPreset
import com.raulshma.jellyplay.core.datastore.reader.ComicReadingMode
import com.raulshma.jellyplay.core.datastore.reader.ReaderSlice
import com.raulshma.jellyplay.core.datastore.reader.ReaderStore
import com.raulshma.jellyplay.core.datastore.reader.SeriesReaderProfile
import com.raulshma.jellyplay.core.model.LocalChapter
import com.raulshma.jellyplay.core.model.LocalEntryFormat
import com.raulshma.jellyplay.core.model.LocalSeries
import com.raulshma.jellyplay.core.testfixtures.MainDispatcherRule
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

@OptIn(ExperimentalCoroutinesApi::class)
class LocalSeriesReadingModeTest {

    private val testDispatcher = StandardTestDispatcher()

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule(testDispatcher)

    @Test
    fun `seriesProfileWithReadingMode only touches mode axis and drops empty profile`() {
        assertNull(seriesProfileWithReadingMode(null, null))
        assertNull(seriesProfileWithReadingMode(SeriesReaderProfile(mode = ComicReadingMode.PAGED_RTL), null))

        val otherAxes = SeriesReaderProfile(
            mode = ComicReadingMode.PAGED_RTL,
            autoCropBorders = true,
            colorFilterPreset = ColorFilterPreset.SEPIA,
        )
        assertEquals(
            otherAxes.copy(mode = null),
            seriesProfileWithReadingMode(otherAxes, null),
        )

        assertEquals(
            SeriesReaderProfile(mode = ComicReadingMode.PAGED_RTL),
            seriesProfileWithReadingMode(null, ComicReadingMode.PAGED_RTL),
        )
        assertEquals(
            otherAxes.copy(mode = ComicReadingMode.WEBTOON),
            seriesProfileWithReadingMode(otherAxes, ComicReadingMode.WEBTOON),
        )
        val untouched = seriesProfileWithReadingMode(otherAxes, ComicReadingMode.PAGED_RTL)
        assertNull(untouched?.autoSpread)
        assertNull(untouched?.layout)
    }

    @Test
    fun `shortcut writes series profile to ReaderStore and reflects store updates without cross-series bleed`() =
        runTest(testDispatcher) {
            val sliceFlow = MutableStateFlow(
                ReaderSlice(
                    seriesProfiles = mapOf(
                        "other-series" to SeriesReaderProfile(mode = ComicReadingMode.WEBTOON),
                    ),
                ),
            )
            val readerStore = readerStoreMock(sliceFlow)
            val vm = viewModel(readerStore = readerStore)
            advance()

            assertNull(vm.uiState.value.seriesReaderProfile)
            vm.setSeriesReadingMode(ComicReadingMode.PAGED_RTL)
            advance()
            coVerify(exactly = 0) { readerStore.setSeriesReaderProfile(any(), any()) }

            vm.load("s-progress")
            advance()
            vm.setSeriesReadingMode(ComicReadingMode.PAGED_RTL)
            advance()

            coVerify(exactly = 1) {
                readerStore.setSeriesReaderProfile("s-progress", SeriesReaderProfile(mode = ComicReadingMode.PAGED_RTL))
            }
            assertEquals(ComicReadingMode.PAGED_RTL, vm.uiState.value.seriesReaderProfile?.mode)

            sliceFlow.value = sliceFlow.value.copy(
                seriesProfiles = sliceFlow.value.seriesProfiles +
                    ("s-progress" to SeriesReaderProfile(mode = ComicReadingMode.WEBTOON_GAPS, webtoonGapDp = 12)),
            )
            advance()
            assertEquals(ComicReadingMode.WEBTOON_GAPS, vm.uiState.value.seriesReaderProfile?.mode)

            vm.setSeriesReadingMode(null)
            advance()
            coVerify(exactly = 1) {
                readerStore.setSeriesReaderProfile("s-progress", SeriesReaderProfile(webtoonGapDp = 12))
            }
            assertEquals(12, vm.uiState.value.seriesReaderProfile?.webtoonGapDp)
            assertNull(vm.uiState.value.seriesReaderProfile?.mode)

            sliceFlow.value = sliceFlow.value.copy(
                seriesProfiles = sliceFlow.value.seriesProfiles +
                    ("s-progress" to SeriesReaderProfile(mode = ComicReadingMode.WEBTOON)),
            )
            advance()
            vm.setSeriesReadingMode(null)
            advance()
            coVerify(exactly = 1) { readerStore.setSeriesReaderProfile("s-progress", null) }
            assertNull(vm.uiState.value.seriesReaderProfile)
            assertEquals(ComicReadingMode.WEBTOON, sliceFlow.value.seriesProfiles["other-series"]?.mode)
        }

    @Test
    fun `shortcut clearing mode keeps non-mode series axes and only removes key when profile becomes empty`() =
        runTest(testDispatcher) {
            val sliceFlow = MutableStateFlow(
                ReaderSlice(
                    seriesProfiles = mapOf(
                        "s-progress" to SeriesReaderProfile(
                            mode = ComicReadingMode.PAGED_RTL,
                            autoCropBorders = true,
                        ),
                    ),
                ),
            )
            val readerStore = readerStoreMock(sliceFlow)
            val vm = viewModel(readerStore = readerStore)
            vm.load("s-progress")
            advance()

            vm.setSeriesReadingMode(null)
            advance()

            coVerify(exactly = 1) {
                readerStore.setSeriesReaderProfile(
                    "s-progress",
                    SeriesReaderProfile(mode = null, autoCropBorders = true),
                )
            }
            assertEquals(true, vm.uiState.value.seriesReaderProfile?.autoCropBorders)
            assertNull(vm.uiState.value.seriesReaderProfile?.mode)

            sliceFlow.value = sliceFlow.value.copy(
                seriesProfiles = mapOf("s-progress" to SeriesReaderProfile(mode = ComicReadingMode.PAGED_LTR)),
            )
            advance()
            vm.setSeriesReadingMode(null)
            advance()

            coVerify(exactly = 1) { readerStore.setSeriesReaderProfile("s-progress", null) }
            assertNull(vm.uiState.value.seriesReaderProfile)
        }

    @Test
    fun `null reader store leaves series detail working and profile null`() = runTest(testDispatcher) {
        val vm = viewModel(readerStore = null)
        vm.load("s-progress")
        advance()
        vm.setSeriesReadingMode(ComicReadingMode.WEBTOON)
        advance()

        assertEquals("s-progress", vm.uiState.value.series?.id)
        assertNull(vm.uiState.value.seriesReaderProfile)
    }

    private fun TestScope.advance() = advanceUntilIdle()

    private fun readerStoreMock(sliceFlow: MutableStateFlow<ReaderSlice>): ReaderStore {
        val store: ReaderStore = mockk(relaxed = true)
        every { store.reader } returns sliceFlow
        coEvery { store.setSeriesReaderProfile(any(), any()) } coAnswers {
            val key = firstArg<String>()
            val profile = secondArg<SeriesReaderProfile?>()
            sliceFlow.value = sliceFlow.value.copy(
                seriesProfiles = if (profile == null) {
                    sliceFlow.value.seriesProfiles - key
                } else {
                    sliceFlow.value.seriesProfiles + (key to profile)
                },
            )
        }
        return store
    }

    private fun viewModel(readerStore: ReaderStore?): LocalSeriesDetailViewModel {
        val series = LocalSeries(
            id = "s-progress",
            rootId = "root-1",
            relativePath = "Beta",
            title = "Beta",
        )
        val chapters = listOf(
            LocalChapter(
                id = "c1",
                seriesId = "s-progress",
                relativePath = "01.cbz",
                documentUri = "content://doc/c1",
                format = LocalEntryFormat.CBZ,
                rawFileName = "01.cbz",
                displayTitle = "Chapter 1",
                sortOrder = 1,
            ),
        )
        val repository: LocalLibraryRepository = mockk(relaxed = true) {
            every { observeSeries() } returns MutableStateFlow(listOf(series))
            every { observeChapters("s-progress") } returns MutableStateFlow(chapters)
        }
        val scanner: LocalLibraryScanner = mockk(relaxed = true) {
            every { scanState } returns MutableStateFlow(LocalScanState.Idle)
        }
        return LocalSeriesDetailViewModel(
            repository = repository,
            scanner = scanner,
            coverCache = null,
            ioDispatcher = testDispatcher,
            readerStore = readerStore,
        )
    }
}

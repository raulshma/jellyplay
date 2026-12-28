package com.raulshma.jellyplay.feature.book

import androidx.compose.ui.graphics.ImageBitmap
import com.raulshma.jellyplay.core.data.local.LocalLibraryRepository
import com.raulshma.jellyplay.core.data.playback.PlaybackIdentity
import com.raulshma.jellyplay.core.data.repository.BookmarksSyncRepository
import com.raulshma.jellyplay.core.data.repository.DetailFeed
import com.raulshma.jellyplay.core.data.repository.PlaybackRepository
import com.raulshma.jellyplay.core.data.repository.ReaderAnnotation
import com.raulshma.jellyplay.core.data.repository.ReaderAnnotationColor
import com.raulshma.jellyplay.core.data.repository.ReaderAnnotationStyle
import com.raulshma.jellyplay.core.data.repository.ReaderAnnotationsRepository
import com.raulshma.jellyplay.core.data.repository.ReaderBookmark
import com.raulshma.jellyplay.core.datastore.reader.ReaderSlice
import com.raulshma.jellyplay.core.datastore.reader.ReaderStore
import com.raulshma.jellyplay.core.model.BookFormat
import com.raulshma.jellyplay.core.model.BookProgressPolicy
import com.raulshma.jellyplay.core.model.LocalChapter
import com.raulshma.jellyplay.core.model.LocalEntryFormat
import com.raulshma.jellyplay.core.model.MediaDetail
import com.raulshma.jellyplay.core.model.MediaItem
import com.raulshma.jellyplay.core.model.MediaType
import com.raulshma.jellyplay.core.testfixtures.MainDispatcherRule
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import okio.Path
import okio.Path.Companion.toPath
import org.junit.Rule

/**
 * ADR-0027 D2/D15 pins for [BookReaderViewModel] with a local-library chapter:
 * marks, TOC and prefs key on `local:<chapterId>`, progress writes go to
 * [LocalLibraryRepository.updateChapterProgress] and NEVER to
 * `PlaybackRepository.reportBookProgress` (or its outbox), and companion-plugin
 * bookmark sync is never called.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class BookReaderLocalSourceTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private lateinit var detailFeed: DetailFeed
    private lateinit var playbackRepository: PlaybackRepository
    private lateinit var playbackIdentity: PlaybackIdentity
    private lateinit var bookmarksSyncRepository: BookmarksSyncRepository
    private lateinit var localLibraryRepository: LocalLibraryRepository
    private lateinit var readerStore: ReaderStore
    private lateinit var readerPreferences: ReaderPreferences
    private lateinit var annotations: RecordingMarksRepository
    private lateinit var contentResolver: CountingContentResolver
    private val readerSlice = MutableStateFlow(ReaderSlice())

    @BeforeTest
    fun setUp() {
        detailFeed = mockk()
        playbackRepository = mockk()
        playbackIdentity = mockk()
        bookmarksSyncRepository = mockk(relaxed = true)
        localLibraryRepository = mockk()
        readerStore = mockk()
        every { readerStore.reader } returns readerSlice
        every { readerStore.perBookAppearance(any()) } returns null
        every { readerStore.lastCfi(any()) } returns null
        coEvery { readerStore.setLastCfi(any(), any()) } returns Unit
        every { playbackRepository.getBookDownloadUrl(any()) } returns "https://server/download"
        every { playbackIdentity.accessToken() } returns "token"
        coEvery { playbackRepository.reportBookProgress(any(), any(), any()) } returns Result.success(Unit)
        coEvery { localLibraryRepository.updateChapterProgress(any(), any(), any()) } returns Unit
        annotations = RecordingMarksRepository()
        contentResolver = CountingContentResolver()
        readerPreferences = ReaderPreferences(
            store = readerStore,
            scope = CoroutineScope(StandardTestDispatcher(mainDispatcherRule.testDispatcher.scheduler)),
        )
    }

    private fun localChapter(
        id: String = "ch-local",
        format: LocalEntryFormat = LocalEntryFormat.CBZ,
        positionTicks: Long = 0L,
    ) = LocalChapter(
        id = id,
        seriesId = "series-1",
        relativePath = "Series/$id.${format.extension ?: "dir"}",
        documentUri = "content://media/chapters/$id",
        format = format,
        rawFileName = "$id.${format.extension ?: "dir"}",
        displayTitle = "Chapter $id",
        positionTicks = positionTicks,
    )

    private fun viewModel(pageCount: Int = 5): BookReaderViewModel = BookReaderViewModel(
        detailFeed = detailFeed,
        playbackRepository = playbackRepository,
        playbackIdentity = playbackIdentity,
        preferences = readerPreferences,
        annotationsRepository = annotations,
        bookmarksSyncRepository = bookmarksSyncRepository,
        contentResolver = contentResolver,
        documentOpener = LocalFakeOpener(pageCount),
        pdfOutlineParser = PdfOutlineParser(),
        flushScope = CoroutineScope(UnconfinedTestDispatcher(mainDispatcherRule.testDispatcher.scheduler)),
        localLibraryRepository = localLibraryRepository,
    )

    @Test
    fun `local route chapter opens under local book key and skips detail plugin pull`() = runTest(mainDispatcherRule.testDispatcher) {
        coEvery { localLibraryRepository.getChapter("ch-local") } returns
            localChapter(positionTicks = BookProgressPolicy.pageToTicks(2))

        val vm = viewModel()
        vm.load(itemId = "", localChapterId = "ch-local")
        advanceUntilIdle()

        val ready = assertIs<BookReaderUiState.Ready>(vm.uiState.value)
        assertEquals("Chapter ch-local", ready.title)
        val paged = assertIs<ReadyContent.Paged>(ready.content)
        assertEquals(BookFormat.CBZ, paged.format)
        assertEquals(2, paged.currentPage)

        advanceUntilIdle()
        assertTrue(annotations.observedBookmarkIds.contains("local:ch-local"))
        assertTrue(annotations.observedAnnotationIds.contains("local:ch-local"))
        coVerify(exactly = 0) { bookmarksSyncRepository.pullBookmarks(any()) }
        coVerify(exactly = 0) { detailFeed.getMediaDetail(any(), any()) }
        assertEquals(0, contentResolver.calls)
    }

    @Test
    fun `local prefixed route itemId resolves to the same local chapter`() = runTest(mainDispatcherRule.testDispatcher) {
        coEvery { localLibraryRepository.getChapter("ch-local") } returns localChapter()

        val vm = viewModel()
        vm.load("local:ch-local")
        advanceUntilIdle()

        assertIs<BookReaderUiState.Ready>(vm.uiState.value)
        coVerify(exactly = 1) { localLibraryRepository.getChapter("ch-local") }
        coVerify(exactly = 0) { detailFeed.getMediaDetail(any(), any()) }
        coVerify(exactly = 0) { bookmarksSyncRepository.pullBookmarks(any()) }
    }

    @Test
    fun `chapter bookmark stays independent of the first page and never syncs`() = runTest(mainDispatcherRule.testDispatcher) {
        coEvery { localLibraryRepository.getChapter("ch-local") } returns localChapter()
        val vm = viewModel(pageCount = 5)
        vm.load(itemId = "", localChapterId = "ch-local")
        advanceUntilIdle()
        vm.onPageChanged(0)
        vm.toggleBookmarkAtCurrentPosition()
        advanceUntilIdle()
        vm.onPageChanged(3)
        vm.toggleBookmarkAtCurrentPosition(wholeChapter = true)
        advanceUntilIdle()
        assertEquals(2, vm.bookmarks.value.size)
        val chapter = vm.bookmarks.value.single(ReaderBookmarkCodec::isChapter)
        vm.jumpToBookmark(chapter)
        advanceUntilIdle()
        assertTrue(vm.hasBookmarkAtCurrentPosition())
        vm.toggleBookmarkAtCurrentPosition(wholeChapter = true)
        advanceUntilIdle()
        assertEquals(1, vm.bookmarks.value.size)
        assertTrue(vm.hasBookmarkAtCurrentPosition())
        coVerify(exactly = 0) { bookmarksSyncRepository.pushBookmark(any(), any(), any()) }
        coVerify(exactly = 0) { bookmarksSyncRepository.pushBookmarkDeleted(any(), any()) }
    }

    @Test
    fun `local page turn and bookmark write local namespace and never playback or sync`() = runTest(mainDispatcherRule.testDispatcher) {
        coEvery { localLibraryRepository.getChapter("ch-local") } returns localChapter()

        val vm = viewModel(pageCount = 5)
        vm.load(itemId = "", localChapterId = "ch-local")
        advanceUntilIdle()

        vm.onPageChanged(3)
        vm.reportNow(final = false)
        advanceUntilIdle()

        coVerify(atLeast = 1) {
            localLibraryRepository.updateChapterProgress("ch-local", BookProgressPolicy.pageToTicks(3), 5)
        }
        coVerify(exactly = 0) { playbackRepository.reportBookProgress(any(), any(), any()) }

        vm.toggleBookmarkAtCurrentPosition()
        advanceUntilIdle()

        val bookmark = annotations.addedBookmarks.single()
        assertEquals("local:ch-local", bookmark.itemId)
        assertEquals(BookProgressPolicy.pageToTicks(3), bookmark.positionTicks)
        coVerify(exactly = 0) { bookmarksSyncRepository.pushBookmark(any(), any(), any()) }
        coVerify(exactly = 0) { bookmarksSyncRepository.pushBookmarkDeleted(any(), any()) }

        // Exit flush also stays on the local writer (never Jellyfin's outbox).
        vm.reportNow(final = true)
        advanceUntilIdle()
        coVerify(exactly = 0) { playbackRepository.reportBookProgress(any(), any(), any()) }
        assertTrue(vm.prefs.value.itemId == "local:ch-local")
    }

    @Test
    fun `local EPUB progress writes zero page count to local repo and local cfi to store`() = runTest(mainDispatcherRule.testDispatcher) {
        coEvery { localLibraryRepository.getChapter("ep-local") } returns
            localChapter(id = "ep-local", format = LocalEntryFormat.EPUB)
        every { readerStore.lastCfi("local:ep-local") } returns null

        val vm = viewModel()
        vm.load(itemId = "", localChapterId = "ep-local")
        advanceUntilIdle()
        assertIs<ReadyContent.Reflowable>(assertIs<BookReaderUiState.Ready>(vm.uiState.value).content)

        vm.onEpubEvent(
            com.raulshma.jellyplay.feature.book.epub.EpubEvent.Relocated(
                com.raulshma.jellyplay.feature.book.epub.EpubRelocation(
                    percent = 0.5,
                    chapterLabel = "One",
                    remainingPages = 2,
                    cfi = "epubcfi(/6/6!/4/2)",
                ),
            ),
        )
        advanceUntilIdle()
        vm.reportNow(final = false)
        advanceUntilIdle()

        coVerify(atLeast = 1) {
            localLibraryRepository.updateChapterProgress("ep-local", BookProgressPolicy.percentToTicks(0.5), 0)
        }
        coVerify(atLeast = 1) { readerStore.setLastCfi("local:ep-local", "epubcfi(/6/6!/4/2)") }
        coVerify(exactly = 0) { playbackRepository.reportBookProgress(any(), any(), any()) }
    }

    @Test
    fun `local SAF PDF Ready exposes non-blank source fingerprint`() = runTest(mainDispatcherRule.testDispatcher) {
        coEvery { localLibraryRepository.getChapter("ch-pdf") } returns
            localChapter(id = "ch-pdf", format = LocalEntryFormat.PDF)

        val vm = viewModel()
        vm.load(itemId = "", localChapterId = "ch-pdf")
        advanceUntilIdle()

        val paged = assertIs<ReadyContent.Paged>(assertIs<BookReaderUiState.Ready>(vm.uiState.value).content)
        assertEquals(BookFormat.PDF, paged.format)
        assertTrue(paged.sourceFingerprint.isNotBlank(), "SAF PDF fingerprint must never be blank")
    }

    @Test
    fun `Jellyfin load keeps reporting to playback repository and never to local writer`() = runTest(mainDispatcherRule.testDispatcher) {
        coEvery { detailFeed.getMediaDetail("item-1", force = false) } returns Result.success(
            MediaDetail(
                item = MediaItem(id = "item-1", name = "A Book", mediaType = MediaType.BOOK),
                path = "comic.cbz",
                playbackPositionTicks = 0L,
            ),
        )

        val vm = viewModel(pageCount = 5)
        vm.load("item-1")
        advanceUntilIdle()
        assertIs<BookReaderUiState.Ready>(vm.uiState.value)

        vm.onPageChanged(2)
        vm.reportNow(final = false)
        advanceUntilIdle()

        coVerify(atLeast = 1) { playbackRepository.reportBookProgress("item-1", BookProgressPolicy.pageToTicks(2), false) }
        coVerify(exactly = 0) { localLibraryRepository.updateChapterProgress(any(), any(), any()) }
        coVerify(exactly = 1) { bookmarksSyncRepository.pullBookmarks("item-1") }
        assertTrue(contentResolver.calls > 0, "Jellyfin item still resolves through content resolver")
    }

    private class LocalFakeOpener(private val pageCount: Int) : BookDocumentOpener {
        override suspend fun open(path: Path, format: BookFormat): BookDocument = fakeDoc()
        override suspend fun openLocal(chapter: LocalChapter): BookDocument = fakeDoc()
        override suspend fun resolveLocalReflowable(chapter: LocalChapter): Path = "cache/local.epub".toPath()

        private fun fakeDoc() = object : BookDocument {
            override val pageCount: Int = this@LocalFakeOpener.pageCount
            override suspend fun renderPage(pageIndex: Int, widthPx: Int): ImageBitmap? = null
            override fun close() = Unit
        }
    }

    private class CountingContentResolver : BookContentResolver {
        var calls = 0
        override suspend fun resolve(
            itemId: String,
            fileName: String?,
            format: BookFormat,
            downloadUrl: String,
            accessToken: String?,
            onProgress: (BookDownloadProgress) -> Unit,
        ): ResolvedBook {
            calls++
            return ResolvedBook.ReaderCache("cache/jellyfin.cbz".toPath(), downloadedNow = false)
        }
    }

    private class RecordingMarksRepository : ReaderAnnotationsRepository {
        val observedBookmarkIds = mutableListOf<String>()
        val observedAnnotationIds = mutableListOf<String>()
        val addedBookmarks = mutableListOf<ReaderBookmark>()
        private val bookmarks = MutableStateFlow<List<ReaderBookmark>>(emptyList())
        private var nextId = 1L

        override fun observeBookmarks(itemId: String): Flow<List<ReaderBookmark>> {
            observedBookmarkIds += itemId
            return bookmarks
        }

        override fun observeAnnotations(itemId: String): Flow<List<ReaderAnnotation>> {
            observedAnnotationIds += itemId
            return flowOf(emptyList())
        }

        override suspend fun addBookmark(itemId: String, positionTicks: Long, cfi: String?, chapterLabel: String) {
            val row = ReaderBookmark(nextId++, itemId, positionTicks, cfi, chapterLabel, createdAt = 0L)
            addedBookmarks += row
            bookmarks.value = bookmarks.value + row
        }

        override suspend fun removeBookmark(id: Long) {
            bookmarks.value = bookmarks.value.filterNot { it.id == id }
        }

        override suspend fun addAnnotation(
            itemId: String,
            cfi: String,
            style: ReaderAnnotationStyle,
            color: ReaderAnnotationColor,
            anchorText: String,
            note: String?,
            chapterLabel: String,
        ) = Unit

        override suspend fun updateAnnotation(
            id: Long,
            note: String?,
            color: ReaderAnnotationColor?,
            style: ReaderAnnotationStyle?,
        ) = Unit

        override suspend fun deleteAnnotation(id: Long) = Unit

        override suspend fun deleteAllForItem(itemId: String) = Unit

        override fun exportMarkdown(
            itemId: String?,
            title: String,
            bookmarks: List<ReaderBookmark>,
            annotations: List<ReaderAnnotation>,
        ): String = ""

        override fun exportJson(
            itemId: String?,
            title: String,
            bookmarks: List<ReaderBookmark>,
            annotations: List<ReaderAnnotation>,
        ): String = "{}"
    }
}

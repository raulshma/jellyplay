package com.raulshma.jellyplay.feature.book

import com.raulshma.jellyplay.core.data.book.BookSeriesSiblings
import com.raulshma.jellyplay.core.data.local.LocalLibraryRepository
import com.raulshma.jellyplay.core.data.repository.DetailFeed
import com.raulshma.jellyplay.core.model.BookFormat
import com.raulshma.jellyplay.core.model.BookSource
import com.raulshma.jellyplay.core.model.LocalChapter
import com.raulshma.jellyplay.core.model.LocalEntryFormat
import com.raulshma.jellyplay.core.model.MediaDetail
import com.raulshma.jellyplay.core.model.MediaItem
import com.raulshma.jellyplay.core.model.MediaType
import com.raulshma.jellyplay.core.testfixtures.MainDispatcherRule
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Rule

@OptIn(ExperimentalCoroutinesApi::class)
class ChapterSequenceProviderTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val localRepo: LocalLibraryRepository = mockk()
    private val detailFeed: DetailFeed = mockk()
    private val siblings: BookSeriesSiblings = mockk()

    private fun localChapter(
        id: String,
        sortOrder: Int,
        format: LocalEntryFormat = LocalEntryFormat.CBZ,
        chapterNumber: Double? = sortOrder.toDouble(),
        volumeNumber: Double? = null,
        missing: Boolean = false,
    ) = LocalChapter(
        id = id,
        seriesId = "series-1",
        relativePath = "$id.cbz",
        documentUri = "content://doc/$id",
        format = format,
        rawFileName = "$id.cbz",
        displayTitle = "Title $id",
        volumeNumber = volumeNumber,
        chapterNumber = chapterNumber,
        sortOrder = sortOrder,
        missing = missing,
    )

    private fun jellyItem(id: String, container: String? = "cbz") = MediaItem(
        id = id,
        name = "Book $id",
        mediaType = MediaType.BOOK,
        container = container,
        indexNumber = null,
    )

    @Test
    fun `local sequence uses ascending story order ignoring shuffled repo order and skipping missing`() = runTest {
        val target = localChapter("c2", sortOrder = 2, chapterNumber = 2.5)
        val c1 = localChapter("c1", sortOrder = 1, chapterNumber = 1.0)
        val c3 = localChapter("c3", sortOrder = 3)
        val c4 = localChapter("c4", sortOrder = 4)
        val cb7Tail = localChapter("cb7", sortOrder = 5, format = LocalEntryFormat.CB7)
        val missing = localChapter("missing", sortOrder = 1, missing = true)
        coEvery { localRepo.getChapter("c2") } returns target
        coEvery { localRepo.observeChapters("series-1") } returns flowOf(
            listOf(c4, cb7Tail, c3, missing, target, c1),
        )

        val seq = LocalChapterSequenceProvider(localRepo).resolve(BookSource.LocalChapter("c2"))

        assertEquals(BookSource.LocalChapter("c1"), seq.previous?.source)
        assertEquals(BookSource.LocalChapter("c3"), seq.next?.source)
        assertEquals("#2.5", seq.current?.chapterLabel)
        assertEquals("Title c2", seq.current?.title)
    }

    @Test
    fun `local first and last chapters clamp neighbor ends`() = runTest {
        val c1 = localChapter("c1", sortOrder = 10)
        val c2 = localChapter("c2", sortOrder = 20)
        coEvery { localRepo.getChapter("c1") } returns c1
        coEvery { localRepo.observeChapters("series-1") } returns flowOf(listOf(c2, c1))
        val provider = LocalChapterSequenceProvider(localRepo)

        val first = provider.resolve(BookSource.LocalChapter("c1"))
        assertNull(first.previous)
        assertEquals("c2", (first.next?.source as BookSource.LocalChapter).chapterId)
        assertEquals("#10", first.current?.chapterLabel)

        coEvery { localRepo.getChapter("c2") } returns c2
        val last = provider.resolve(BookSource.LocalChapter("c2"))
        assertNull(last.next)
        assertEquals("c1", (last.previous?.source as BookSource.LocalChapter).chapterId)
    }

    @Test
    fun `local missing chapter returns fully empty sequence`() = runTest {
        coEvery { localRepo.getChapter("nope") } returns null
        val seq = LocalChapterSequenceProvider(localRepo).resolve(BookSource.LocalChapter("nope"))
        assertEquals(EMPTY_CHAPTER_SEQUENCE, seq)
        coVerify(exactly = 0) { localRepo.observeChapters(any()) }
    }

    @Test
    fun `local cb7 cbt and raw dir chapters chain neighbors`() = runTest {
        val cb7 = localChapter("cb7", sortOrder = 2, format = LocalEntryFormat.CB7, chapterNumber = null, volumeNumber = 3.0)
        val cbz = localChapter("cbz", sortOrder = 1)
        val cbt = localChapter("cbt", sortOrder = 3, format = LocalEntryFormat.CBT)
        val raw = localChapter("raw", sortOrder = 4, format = LocalEntryFormat.RAW_DIR)
        coEvery { localRepo.getChapter("cb7") } returns cb7
        coEvery { localRepo.getChapter("raw") } returns raw
        coEvery { localRepo.observeChapters("series-1") } returns flowOf(listOf(raw, cbz, cbt, cb7))

        val seq = LocalChapterSequenceProvider(localRepo).resolve(BookSource.LocalChapter("cb7"))
        assertEquals("V3", seq.current?.chapterLabel)
        assertEquals(BookSource.LocalChapter("cbz"), seq.previous?.source)
        assertEquals(BookSource.LocalChapter("cbt"), seq.next?.source)

        val rawSeq = LocalChapterSequenceProvider(localRepo).resolve(BookSource.LocalChapter("raw"))
        assertEquals(BookSource.LocalChapter("cbt"), rawSeq.previous?.source)
        assertNull(rawSeq.next)
    }

    @Test
    fun `local repository failure degrades cleanly and rethrows cancellation`() = runTest {
        coEvery { localRepo.getChapter("io") } throws IOException("disk gone")
        assertEquals(EMPTY_CHAPTER_SEQUENCE, LocalChapterSequenceProvider(localRepo).resolve(BookSource.LocalChapter("io")))

        coEvery { localRepo.getChapter("cancel") } throws CancellationException("cancelled")
        assertFailsWith<CancellationException> {
            LocalChapterSequenceProvider(localRepo).resolve(BookSource.LocalChapter("cancel"))
        }
    }

    @Test
    fun `jellyfin series with parentId chains chainable siblings skipping epub`() = runTest {
        val detail = MediaDetail(item = jellyItem("c3").copy(parentId = "parent-9"))
        coEvery { detailFeed.getMediaDetail("c3", force = false) } returns Result.success(detail)
        coEvery { siblings.getSiblingBooks("parent-9") } returns Result.success(
            listOf(
                jellyItem("epub0", container = "epub"),
                jellyItem("c1", container = "cbz"),
                jellyItem("c2", container = "zip"),
                jellyItem("c3", container = "cbr"),
                jellyItem("epub4", container = "epub"),
                jellyItem("c4", container = "pdf"),
                jellyItem("c5", container = null),
            ),
        )

        val seq = JellyfinChapterSequenceProvider(detailFeed, siblings).resolve(BookSource.Jellyfin("c3"))

        assertEquals("Book c3", seq.current?.title)
        assertEquals("c2", (seq.previous?.source as BookSource.Jellyfin).itemId)
        assertEquals("c4", (seq.next?.source as BookSource.Jellyfin).itemId)
        assertEquals("Book c4", seq.next?.title)
    }

    @Test
    fun `jellyfin sibling order follows indexNumber ascending not lexicographic server name order`() = runTest {
        coEvery { detailFeed.getMediaDetail("ch10", force = false) } returns Result.success(
            MediaDetail(item = jellyItem("ch10").copy(name = "Chapter 10", indexNumber = 10, parentId = "p")),
        )
        coEvery { siblings.getSiblingBooks("p") } returns Result.success(
            // SORT_NAME server order: "Chapter 1", "Chapter 10", "Chapter 2", "Chapter 3".
            listOf(
                jellyItem("ch1").copy(name = "Chapter 1", indexNumber = 1),
                jellyItem("ch10").copy(name = "Chapter 10", indexNumber = 10),
                jellyItem("ch2").copy(name = "Chapter 2", indexNumber = 2),
                jellyItem("ch3").copy(name = "Chapter 3", indexNumber = 3),
            ),
        )
        val provider = JellyfinChapterSequenceProvider(detailFeed, siblings)
        val ch10 = provider.resolve(BookSource.Jellyfin("ch10"))
        assertEquals("ch3", (ch10.previous?.source as BookSource.Jellyfin).itemId)
        assertNull(ch10.next)

        coEvery { detailFeed.getMediaDetail("ch2", force = false) } returns Result.success(
            MediaDetail(item = jellyItem("ch2").copy(name = "Chapter 2", indexNumber = 2, parentId = "p")),
        )
        val ch2 = provider.resolve(BookSource.Jellyfin("ch2"))
        assertEquals("ch1", (ch2.previous?.source as BookSource.Jellyfin).itemId)
        assertEquals("ch3", (ch2.next?.source as BookSource.Jellyfin).itemId)
    }

    @Test
    fun `jellyfin sibling order puts null indexNumber last with natural title tiebreak and skips non chainable`() = runTest {
        coEvery { detailFeed.getMediaDetail("unb", force = false) } returns Result.success(
            MediaDetail(item = jellyItem("unb").copy(name = "Chapter 10b", indexNumber = null, parentId = "p")),
        )
        coEvery { siblings.getSiblingBooks("p") } returns Result.success(
            listOf(
                jellyItem("unb").copy(name = "Chapter 10b", indexNumber = null),
                jellyItem("ch2", container = "cbz").copy(name = "Chapter 2", indexNumber = 2),
                jellyItem("una").copy(name = "Chapter 10a", indexNumber = null, container = "cbz"),
                jellyItem("epub", container = "epub").copy(name = "Aaa EPUB", indexNumber = 1),
                jellyItem("un10").copy(name = "Chapter 10", indexNumber = null),
                jellyItem("ch2b", container = "cbz").copy(name = "Chapter 2 alt", indexNumber = 2),
            ),
        )
        // Expected chain order:
        // index 2: "Chapter 2" (ch2), then "Chapter 2 alt" (ch2b) by natural title;
        // null indexNumbers after numbered: "Chapter 10", "Chapter 10a", "Chapter 10b".
        // (ch2 container defaults to "cbz" from jellyItem helper.)
        val provider = JellyfinChapterSequenceProvider(detailFeed, siblings)

        val unb = provider.resolve(BookSource.Jellyfin("unb"))
        assertEquals("una", (unb.previous?.source as BookSource.Jellyfin).itemId)
        assertNull(unb.next)

        coEvery { detailFeed.getMediaDetail("ch2b", force = false) } returns Result.success(
            MediaDetail(item = jellyItem("ch2b").copy(name = "Chapter 2 alt", indexNumber = 2, parentId = "p")),
        )
        val ch2b = provider.resolve(BookSource.Jellyfin("ch2b"))
        assertEquals("ch2", (ch2b.previous?.source as BookSource.Jellyfin).itemId)
        assertEquals("un10", (ch2b.next?.source as BookSource.Jellyfin).itemId)
    }

    @Test
    fun `jellyfin sibling order also reorders unsorted indexNumber server list`() = runTest {
        coEvery { detailFeed.getMediaDetail("c2", force = false) } returns Result.success(
            MediaDetail(item = jellyItem("c2").copy(indexNumber = 2, parentId = "p")),
        )
        coEvery { siblings.getSiblingBooks("p") } returns Result.success(
            listOf(
                jellyItem("c3").copy(indexNumber = 3),
                jellyItem("c1").copy(indexNumber = 1),
                jellyItem("c2").copy(indexNumber = 2),
            ),
        )
        val seq = JellyfinChapterSequenceProvider(detailFeed, siblings).resolve(BookSource.Jellyfin("c2"))
        assertEquals("c1", (seq.previous?.source as BookSource.Jellyfin).itemId)
        assertEquals("c3", (seq.next?.source as BookSource.Jellyfin).itemId)
    }

    @Test
    fun `jellyfin flat book without parentId returns null neighbors and never queries siblings`() = runTest {
        coEvery { detailFeed.getMediaDetail("solo", force = false) } returns Result.success(
            MediaDetail(item = jellyItem("solo").copy(parentId = null)),
        )
        val seq = JellyfinChapterSequenceProvider(detailFeed, siblings).resolve(BookSource.Jellyfin("solo"))
        assertNull(seq.previous)
        assertNull(seq.next)
        assertEquals("Book solo", seq.current?.title)
        coVerify(exactly = 0) { siblings.getSiblingBooks(any()) }
    }

    @Test
    fun `jellyfin missing current id in sibling list yields null neighbors`() = runTest {
        coEvery { detailFeed.getMediaDetail("absent", force = false) } returns Result.success(
            MediaDetail(item = jellyItem("absent").copy(parentId = "p")),
        )
        coEvery { siblings.getSiblingBooks("p") } returns Result.success(listOf(jellyItem("other")))
        val seq = JellyfinChapterSequenceProvider(detailFeed, siblings).resolve(BookSource.Jellyfin("absent"))
        assertNull(seq.previous)
        assertNull(seq.next)
    }

    @Test
    fun `jellyfin failed detail returns empty sequence without sibling query`() = runTest {
        coEvery { detailFeed.getMediaDetail("err", force = false) } returns Result.failure(IOException("net"))
        val seq = JellyfinChapterSequenceProvider(detailFeed, siblings).resolve(BookSource.Jellyfin("err"))
        assertEquals(EMPTY_CHAPTER_SEQUENCE, seq)
        coVerify(exactly = 0) { siblings.getSiblingBooks(any()) }
    }

    @Test
    fun `container book format and chainability mapping`() {
        assertEquals(BookFormat.CBZ, jellyfinContainerBookFormat("cbz"))
        assertEquals(BookFormat.CBZ, jellyfinContainerBookFormat("zip"))
        assertEquals(BookFormat.CBR, jellyfinContainerBookFormat("rar"))
        assertEquals(BookFormat.CB7, jellyfinContainerBookFormat("cb7"))
        assertEquals(BookFormat.CB7, jellyfinContainerBookFormat("7z"))
        assertEquals(BookFormat.CBT, jellyfinContainerBookFormat("cbt"))
        assertEquals(BookFormat.CBT, jellyfinContainerBookFormat("tar"))
        assertEquals(BookFormat.PDF, jellyfinContainerBookFormat("application/pdf"))
        assertEquals(BookFormat.EPUB, jellyfinContainerBookFormat("epub"))

        assertEquals(true, isChainableBookContainer(null))
        assertEquals(true, isChainableBookContainer("cbz"))
        assertEquals(true, isChainableBookContainer("cb7"))
        assertEquals(true, isChainableBookContainer("7z"))
        assertEquals(true, isChainableBookContainer("cbt"))
        assertEquals(true, isChainableBookContainer("tar"))
        assertEquals(true, isChainableBookContainer("pdf"))
        assertEquals(false, isChainableBookContainer("epub"))
        assertEquals(false, isChainableBookContainer("mkv"))
    }

    @Test
    fun `default provider routes by source type`() = runTest {
        val localP: ChapterSequenceProvider = mockk()
        val jellyP: ChapterSequenceProvider = mockk()
        val localSource = BookSource.LocalChapter("lc")
        val jellySource = BookSource.Jellyfin("jc")
        coEvery { localP.resolve(localSource) } returns ChapterSequence(ChapterLink(localSource, "L"), null, null)
        coEvery { jellyP.resolve(jellySource) } returns ChapterSequence(ChapterLink(jellySource, "J"), null, null)

        val combined = DefaultChapterSequenceProvider(localP, jellyP)
        assertEquals("L", combined.resolve(localSource).current!!.title)
        assertEquals("J", combined.resolve(jellySource).current!!.title)
    }
}

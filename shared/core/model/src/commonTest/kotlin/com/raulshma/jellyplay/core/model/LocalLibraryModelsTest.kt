package com.raulshma.jellyplay.core.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LocalLibraryModelsTest {

    @Test
    fun `LocalBookKeys round-trips chapter ids and rejects empty suffix`() {
        val key = LocalBookKeys.forChapter("ch-123")
        assertEquals("local:ch-123", key)
        assertTrue(LocalBookKeys.isLocal(key))
        assertEquals("ch-123", LocalBookKeys.chapterIdOrNull(key))
        assertFalse(LocalBookKeys.isLocal("jf-guid"))
        assertNull(LocalBookKeys.chapterIdOrNull("jf-guid"))
        assertNull(LocalBookKeys.chapterIdOrNull("local:"))
    }

    @Test
    fun `BookSource fromRoute prefers explicit localChapterId then local prefix then Jellyfin`() {
        assertEquals(BookSource.Jellyfin("jf-1"), BookSource.fromRoute("jf-1"))
        assertEquals(BookSource.Jellyfin("jf-1").bookKey, "jf-1")
        assertEquals(BookSource.LocalChapter("c1"), BookSource.fromRoute("ignored", localChapterId = "c1"))
        assertEquals("local:c1", BookSource.LocalChapter("c1").bookKey)
        assertEquals(BookSource.LocalChapter("c2"), BookSource.fromRoute("local:c2"))
        assertEquals(BookSource.Jellyfin("jf-2"), BookSource.fromRoute("jf-2", localChapterId = ""))
        assertEquals(BookSource.LocalChapter(""), BookSource.fromRoute("local:"))
    }

    @Test
    fun `LocalEntryFormat maps extensions and every format to its BookFormat`() {
        assertEquals(LocalEntryFormat.CBZ, LocalEntryFormat.fromFileName("Ch.1.CBZ"))
        assertEquals(LocalEntryFormat.RAW_DIR, LocalEntryFormat.RAW_DIR.takeIf { it.extension == null })
        assertNull(LocalEntryFormat.fromFileName("book.mobi"))
        assertNull(LocalEntryFormat.fromFileName("Vol.02"))
        assertEquals(BookFormat.CBZ, LocalEntryFormat.CBZ.toBookFormatOrNull())
        assertEquals(BookFormat.EPUB, LocalEntryFormat.EPUB.toBookFormatOrNull())
        assertEquals(BookFormat.CB7, LocalEntryFormat.CB7.toBookFormatOrNull())
        assertEquals(BookFormat.CBT, LocalEntryFormat.CBT.toBookFormatOrNull())
        assertEquals(BookFormat.DIRECTORY, LocalEntryFormat.RAW_DIR.toBookFormatOrNull())
        for (format in LocalEntryFormat.entries) {
            assertTrue(format.isReadable, "$format should be readable")
            assertTrue(format.toBookFormatOrNull() != null)
        }
    }

    @Test
    fun `stripSourceHash strips hash but keeps numeric suffixes`() {
        val p = LocalChapterNameParser
        assertEquals("Vol.02 Ch.0014", p.stripSourceHash("Vol.02 Ch.0014_a1b2c3"))
        assertEquals("Chapter 12", p.stripSourceHash("Chapter 12_ABCDEF"))
        assertEquals("Chapter 12_01", p.stripSourceHash("Chapter 12_01"))
        assertEquals("Series_000123", p.stripSourceHash("Series_000123"))
        assertEquals("Series_12345", p.stripSourceHash("Series_12345"))
        assertEquals("Plain Title", p.stripSourceHash("Plain Title"))
    }

    @Test
    fun `parseChapterMetadata handles decimals hashes and ComicInfo precedence`() {
        val p = LocalChapterNameParser
        val sourceGrouped = p.parseChapterMetadata("Vol.02 Ch.0014_a1b2c3.cbz", stripHash = true, comicInfo = null)
        assertEquals("Vol.02 Ch.0014", sourceGrouped.displayTitle)
        assertEquals(2.0, sourceGrouped.volumeNumber)
        assertEquals(14.0, sourceGrouped.chapterNumber)

        val decimal = p.parseChapterMetadata("Series Ch.12.5.cbz", stripHash = false, comicInfo = null)
        assertEquals(12.5, decimal.chapterNumber)

        val ci = p.parseChapterMetadata(
            "Series Ch.99.cbz",
            stripHash = false,
            comicInfo = ComicInfo(title = "The Real Title", volume = "3", number = "5.5"),
            seriesTitle = "Series",
        )
        assertEquals("The Real Title", ci.displayTitle)
        assertEquals(3.0, ci.volumeNumber)
        assertEquals(5.5, ci.chapterNumber)

        // Every chapter carrying the series name in <Title> falls back to filename.
        val seriesTitled = p.parseChapterMetadata(
            "Ch. 12.cbz",
            stripHash = false,
            comicInfo = ComicInfo(title = "One Piece"),
            seriesTitle = "One Piece",
        )
        assertEquals("Ch. 12", seriesTitled.displayTitle)

        val trailing = p.parseChapterMetadata("One Piece 101.cbz", stripHash = false, comicInfo = null)
        assertEquals(101.0, trailing.chapterNumber)

        val volOnly = p.parseChapterMetadata("My Series Vol 3", stripHash = false, comicInfo = null)
        assertEquals(3.0, volOnly.volumeNumber)
        assertNull(volOnly.chapterNumber)
    }

    @Test
    fun `compareChapters sorts volume then chapter then natural filename with nulls last`() {
        fun ch(id: String, name: String, vol: Double? = null, num: Double? = null) = LocalChapter(
            id = id,
            seriesId = "s1",
            relativePath = name,
            documentUri = "content://$name",
            format = LocalEntryFormat.CBZ,
            rawFileName = name,
            displayTitle = name,
            volumeNumber = vol,
            chapterNumber = num,
        )
        val c10 = ch("1", "Ch.10.cbz", vol = 1.0, num = 10.0)
        val c2 = ch("2", "Ch.2.cbz", vol = 1.0, num = 2.0)
        val c2dot5 = ch("3", "Ch.2.5.cbz", vol = 1.0, num = 2.5)
        val vol2c1 = ch("4", "Vol2 Ch1.cbz", vol = 2.0, num = 1.0)
        val unnumberedB = ch("5", "special-b.cbz")
        val unnumberedA = ch("6", "special-a.cbz")

        val sorted = listOf(unnumberedB, c10, vol2c1, c2, unnumberedA, c2dot5)
            .sortedWith { a, b -> LocalChapterNameParser.compareChapters(a, b) }
        assertEquals(listOf(c2.id, c2dot5.id, c10.id, vol2c1.id, unnumberedA.id, unnumberedB.id), sorted.map { it.id })

        assertTrue(LocalChapterNameParser.naturalCompare("page2.jpg", "page10.jpg") < 0)
        assertEquals(0, LocalChapterNameParser.naturalCompare("a2", "a2"))
    }

    @Test
    fun `ComicInfo helpers format web flag and authors`() {
        val ci = ComicInfo(web = "Yes", writer = "A, B", penciller = "B", inker = "C")
        assertTrue(ci.isWebYes)
        assertEquals("A, B, C", ci.authorsText())
        assertFalse(ComicInfo(web = "No").isWebYes)
    }

    @Test
    fun `stableLocalId is deterministic and collision-free per input tuple`() {
        assertEquals(stableLocalId("root", "a/b"), stableLocalId("root", "a/b"))
        assertTrue(stableLocalId("root", "a/b") != stableLocalId("root", "a-b"))
        assertEquals(32, stableLocalId("x").length)
    }
}

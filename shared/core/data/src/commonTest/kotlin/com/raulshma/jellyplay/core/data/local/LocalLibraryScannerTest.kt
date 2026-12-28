package com.raulshma.jellyplay.core.data.local

import com.raulshma.jellyplay.core.model.BookFormat
import com.raulshma.jellyplay.core.model.ComicInfo
import com.raulshma.jellyplay.core.model.EpochMillisSource
import com.raulshma.jellyplay.core.model.LocalChapter
import com.raulshma.jellyplay.core.model.LocalEntryFormat
import com.raulshma.jellyplay.core.model.LocalLibraryRoot
import com.raulshma.jellyplay.core.model.LocalRootStatus
import com.raulshma.jellyplay.core.model.LocalSeries
import com.raulshma.jellyplay.core.model.RootLayoutMode
import com.raulshma.jellyplay.core.model.stableLocalId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class LocalLibraryScannerTest {

    @Test
    fun previouslyPrefixedFolderLayoutsStillResolve() {
        assertEquals(RootLayoutMode.SOURCE_DOWNLOADS, storedLayout("LEGACY_DOWNLOADS"))
        assertEquals(RootLayoutMode.SERIES_FOLDERS, storedLayout("LEGACY_LOCAL"))
        assertNull(storedLayout("UNKNOWN"))
        RootLayoutMode.entries.forEach { assertEquals(it, storedLayout(it.name)) }
    }

    private var nowMs = 10_000L
    private val timeSource = EpochMillisSource { nowMs++ }

    private val roots = mutableMapOf<String, LocalLibraryRoot>()
    private val seriesRows = mutableMapOf<String, LocalSeries>()
    private val chapterRows = mutableMapOf<String, LocalChapter>()

    private val treeEntries = mutableMapOf<String, List<LocalTreeEntry>>()
    private val treeEntryMap = mutableMapOf<String, LocalTreeEntry>()
    private val accessibleStatus = mutableMapOf<String, LocalRootStatus>()
    private val throwingAccessibility = mutableSetOf<String>()
    private val nullListingParents = mutableSetOf<String>()
    private val listChildrenCalls = mutableListOf<Pair<String, String>>()

    private val xmlByUri = mutableMapOf<String, ByteArray>()
    private val fileReadUris = mutableListOf<String>()
    private val inspectUris = mutableListOf<String>()
    private val metaByUri = mutableMapOf<String, ArchiveMetadata>()

    private val storedCovers = mutableListOf<Triple<String, String, ByteArray>>()
    private val deletedCovers = mutableListOf<String>()

    private val repo = FakeRepo()

    private fun scanner(
        coverScope: CoroutineScope? = null,
        includeCoverCache: Boolean = true,
    ) = LocalLibraryScanner(
        repository = repo,
        treeEnumerator = enumerator,
        fileOpener = fileOpener,
        archiveMetadataReader = archiveReader,
        coverCache = if (includeCoverCache) coverCache else null,
        comicInfoParser = { bytes -> parseTestComicInfo(bytes.decodeToString()) },
        timeSource = timeSource,
        coverScope = coverScope,
    )

    private val enumerator = object : LocalTreeEnumerator {
        override suspend fun listChildren(treeUri: String, parentUri: String): List<LocalTreeEntry>? {
            listChildrenCalls += treeUri to parentUri
            if (parentUri in nullListingParents) return null
            return treeEntries[parentUri]
        }

        override suspend fun isAccessible(treeUri: String): LocalRootStatus {
            if (treeUri in throwingAccessibility) throw SecurityException("grant revoked")
            return accessibleStatus[treeUri] ?: LocalRootStatus.AVAILABLE
        }
    }

    private val fileOpener = object : LocalFileOpener {
        override suspend fun readBytes(uri: String, maxBytes: Int): ByteArray? {
            fileReadUris += uri
            return xmlByUri[uri]?.takeIf { it.size <= maxBytes }
        }
    }

    private val archiveReader = object : LocalArchiveMetadataReader {
        override suspend fun inspect(uri: String, format: LocalEntryFormat): ArchiveMetadata? {
            inspectUris += uri
            return metaByUri[uri] ?: ArchiveMetadata(
                comicInfoXml = null,
                pageCount = 10,
                firstPageBytes = byteArrayOf(1, 2, 3),
            )
        }
    }

    private val coverCache = FakeCoverCache()

    private inner class FakeCoverCache : LocalCoverCache {
        val storedKeys = mutableSetOf<String>()
        private val bytesByKey = mutableMapOf<String, ByteArray>()

        override suspend fun storeCover(seriesId: String, fingerprint: String, rawBytes: ByteArray): String? {
            val key = "$seriesId.webp"
            storedCovers += Triple(seriesId, fingerprint, rawBytes)
            storedKeys += key
            bytesByKey[key] = rawBytes
            return key
        }

        override suspend fun coverExists(coverCacheKey: String): Boolean = coverCacheKey in storedKeys

        override suspend fun deleteCover(seriesId: String) {
            deletedCovers += seriesId
            val key = "$seriesId.webp"
            storedKeys.remove(key)
            bytesByKey.remove(key)
        }

        override suspend fun clearAll() {
            storedCovers.clear()
            storedKeys.clear()
            bytesByKey.clear()
        }

        override suspend fun cacheSizeBytes(): Long = bytesByKey.values.sumOf { it.size.toLong() }
    }

    // ── tree helpers ─────────────────────────────────────────────────────

    private fun dir(parentUri: String, name: String, mtime: Long = 1_000L): String {
        val uri = "$parentUri/$name"
        val entry = LocalTreeEntry(uri, name, name, true, 0L, mtime)
        treeEntries[uri] = emptyList()
        treeEntryMap[uri] = entry
        addChild(parentUri, entry)
        return uri
    }

    private fun file(
        parentUri: String,
        name: String,
        size: Long = 2_000L,
        mtime: Long = 1_000L,
        bytes: ByteArray? = null,
    ): String {
        val uri = "$parentUri/$name"
        val entry = LocalTreeEntry(uri, name, name, false, size, mtime)
        treeEntryMap[uri] = entry
        if (bytes != null) xmlByUri[uri] = bytes
        addChild(parentUri, entry)
        return uri
    }

    private fun addChild(parentUri: String, entry: LocalTreeEntry) {
        val current = treeEntries[parentUri].orEmpty().toMutableList()
        current.removeAll { it.name == entry.name }
        current += entry
        treeEntries[parentUri] = current
    }

    private fun removeDirRecursively(uri: String) {
        val kids = treeEntries.remove(uri).orEmpty()
        treeEntryMap.remove(uri)
        for ((parent, children) in treeEntries.toMap()) {
            treeEntries[parent] = children.filterNot { it.documentUri == uri }
        }
        for (k in kids) {
            if (k.isDirectory) removeDirRecursively(k.documentUri)
            else {
                xmlByUri.remove(k.documentUri)
                metaByUri.remove(k.documentUri)
            }
        }
    }

    private fun removeFile(parentUri: String, name: String) {
        val uri = "$parentUri/$name"
        treeEntries[parentUri] = treeEntries[parentUri].orEmpty().filterNot { it.name == name }
        treeEntryMap.remove(uri)
        xmlByUri.remove(uri)
        metaByUri.remove(uri)
    }

    private fun cbzBytes(comicInfoXml: String? = null, pageCount: Int = 10, firstPage: ByteArray = byteArrayOf(1, 2, 3)): ArchiveMetadata =
        ArchiveMetadata(
            comicInfoXml = comicInfoXml?.encodeToByteArray(),
            pageCount = pageCount,
            firstPageBytes = firstPage,
        )

    // ── tests ────────────────────────────────────────────────────────────

    @Test
    fun `source downloads layout separates sources strips hashes and sorts chapters naturally`() = runTest {
        val rootUri = "tree:downloads"
        val root = addRoot(rootUri, "downloads", RootLayoutMode.AUTO)
        val sourceA = dir(rootUri, "WebtoonSourceA")
        val seriesA = dir(sourceA, "One Piece")
        file(seriesA, "Ch. 10_zz99zz.cbz")
        file(seriesA, "Ch. 2_abc123.cbz")
        file(seriesA, "Ch. 1_q1w2e3.cbz")
        val sourceB = dir(rootUri, "MangaSourceB")
        val seriesB = dir(sourceB, "One Piece")
        file(seriesB, "Chapter 5_x8y7z6.cbz")
        file(seriesA, "notes.txt")
        file(seriesA, "Series A_tmp", size = 10L)
        val tmpDir = dir(sourceA, "Naruto_tmp")
        file(tmpDir, "01.cbz")

        scanner().scanRoot(root.id)

        assertEquals(RootLayoutMode.SOURCE_DOWNLOADS, repo.getRoot(root.id)?.detectedLayout)
        val allSeries = repo.observeSeries().first().filter { !it.missing }
        assertEquals(2, allSeries.size)
        val a = allSeries.first { it.sourceName == "WebtoonSourceA" }
        val b = allSeries.first { it.sourceName == "MangaSourceB" }
        assertEquals("WebtoonSourceA", a.sourceName)
        assertEquals("MangaSourceB", b.sourceName)
        assertEquals("One Piece", a.title)
        assertEquals("One Piece", b.title)
        assertEquals("WebtoonSourceA/One Piece", a.relativePath)
        assertEquals("MangaSourceB/One Piece", b.relativePath)
        assertEquals(3, a.chapterCount)
        assertEquals(1, b.chapterCount)

        val aChapters = chapterRows.values.filter { it.seriesId == a.id && !it.missing }.sortedBy { it.sortOrder }
        assertEquals(listOf("Ch. 1", "Ch. 2", "Ch. 10"), aChapters.map { it.displayTitle })
        assertEquals(listOf(1.0, 2.0, 10.0), aChapters.map { it.chapterNumber })
        assertEquals(listOf(0, 1, 2), aChapters.map { it.sortOrder })
        assertTrue(aChapters.all { it.format == LocalEntryFormat.CBZ && it.format.toBookFormatOrNull() != null })
        assertEquals("Ch. 1_q1w2e3.cbz", aChapters[0].rawFileName)
        assertEquals(LocalScanState.Idle, scanner().scanState.value)
    }

    @Test
    fun `series layout uses series root ComicInfo and cover file and groups standalone books`() = runTest {
        val rootUri = "tree:local"
        val root = addRoot(rootUri, "local", RootLayoutMode.AUTO)
        val manga = dir(rootUri, "My Manga")
        val coverUri = file(manga, "cover.jpg", size = 5_000L, mtime = 77L, bytes = "COVER_JPEG_BYTES".encodeToByteArray())
        file(
            manga,
            "ComicInfo.xml",
            size = 400L,
            bytes = "<ComicInfo><Series>Root Series Title</Series><Writer>A. Writer</Writer><Genre>Action</Genre><Web>yes</Web><Summary>Root summary</Summary></ComicInfo>".encodeToByteArray(),
        )
        val ch1 = file(manga, "01.cbz")
        file(manga, "02.cbz")
        metaByUri[ch1] = cbzBytes(
            comicInfoXml = "<ComicInfo><Series>Chapter Fallback Series</Series><Title>First Chapter</Title><Number>1</Number></ComicInfo>",
            pageCount = 42,
            firstPage = byteArrayOf(9, 9, 9),
        )
        file(rootUri, "Standalone Novel.cbz")

        val s = scanner()
        s.scanRoot(root.id)

        assertEquals(RootLayoutMode.SERIES_FOLDERS, repo.getRoot(root.id)?.detectedLayout)
        val mangaSeries = seriesRows.values.first { it.title == "Root Series Title" }
        assertEquals("A. Writer", mangaSeries.authors)
        assertEquals("Action", mangaSeries.genres)
        assertEquals("Root summary", mangaSeries.summary)
        assertTrue(mangaSeries.comicInfoWeb)
        assertNull(mangaSeries.sourceName)
        assertEquals("${mangaSeries.id}.webp", mangaSeries.coverCacheKey)
        assertEquals("cover:5000:77", mangaSeries.coverFingerprint)
        assertEquals(2, storedCovers.size)
        assertEquals("COVER_JPEG_BYTES", storedCovers.first { it.first == mangaSeries.id }.third.decodeToString())

        val chapters = chapterRows.values.filter { it.seriesId == mangaSeries.id }.sortedBy { it.sortOrder }
        assertEquals(2, chapters.size)
        assertEquals("First Chapter", chapters[0].displayTitle)
        assertEquals(42, chapters[0].pageCount)
        assertEquals(1.0, chapters[0].chapterNumber)
        assertEquals("02", chapters[1].displayTitle)

        // Standalone .cbz at depth 1 becomes its own implicit single-book series.
        val standalone = seriesRows.values.single { it.title.startsWith("Standalone") || it.relativePath == "Standalone Novel.cbz" }
        assertEquals(1, seriesRows.values.count { it.relativePath == "Standalone Novel.cbz" })
        assertEquals(1, chapterRows.values.count { it.seriesId == standalone.id })
    }

    @Test
    fun `chapter 0 ComicInfo supplies fallback series metadata and cover bytes`() = runTest {
        val rootUri = "tree:series-fallback"
        val root = addRoot(rootUri, "comics", RootLayoutMode.SERIES_FOLDERS)
        val folder = dir(rootUri, "Folder Name")
        val ch1 = file(folder, "ch1.cbz")
        val ch2 = file(folder, "ch2.cbz")
        metaByUri[ch1] = cbzBytes(
            comicInfoXml = "<ComicInfo><Series>Canonical Webtoon</Series><Title>Episode One</Title><Genre>Romance</Genre><Web>YES</Web><LanguageISO>en</LanguageISO></ComicInfo>",
            pageCount = 30,
            firstPage = byteArrayOf(7, 7, 7),
        )
        metaByUri[ch2] = cbzBytes(
            comicInfoXml = "<ComicInfo><Series>Canonical Webtoon</Series><Title>Episode Two</Title></ComicInfo>",
            pageCount = 31,
            firstPage = byteArrayOf(8, 8, 8),
        )

        scanner().scanRoot(root.id)

        val s = seriesRows.values.single { !it.missing }
        assertEquals("Canonical Webtoon", s.title)
        assertEquals("Romance", s.genres)
        assertTrue(s.comicInfoWeb)
        assertEquals("en", s.languageIso)
        assertTrue(s.coverFingerprint!!.startsWith("ch0:"))
        assertTrue(storedCovers.single().third.contentEquals(byteArrayOf(7, 7, 7)))

        val chapters = chapterRows.values.filter { it.seriesId == s.id }.sortedBy { it.sortOrder }
        assertEquals(listOf("Episode One", "Episode Two"), chapters.map { it.displayTitle })
    }

    @Test
    fun `blank chapter 0 ComicInfo does not shadow later chapter series metadata`() = runTest {
        val rootUri = "tree:blank-ch0-ci"
        val root = addRoot(rootUri, "comics", RootLayoutMode.SERIES_FOLDERS)
        val folder = dir(rootUri, "Folder Name")
        val ch1 = file(folder, "ch1.cbz")
        val ch2 = file(folder, "ch2.cbz")
        // Chapter 0 carries a valid but metadata-empty ComicInfo.xml: it parses
        // to a non-null ComicInfo with no Series/Title, which must not stop the
        // scan from reaching chapter 1's real series metadata.
        metaByUri[ch1] = cbzBytes(comicInfoXml = "<ComicInfo><Number>1</Number></ComicInfo>")
        metaByUri[ch2] = cbzBytes(
            comicInfoXml = "<ComicInfo><Series>Later Real Series</Series><Title>Episode Two</Title></ComicInfo>",
        )

        scanner().scanRoot(root.id)

        val s = seriesRows.values.single { !it.missing }
        assertEquals("Later Real Series", s.title)
    }

    @Test
    fun `incremental chapter 0 without ComicInfo falls through to later chapter metadata`() = runTest {
        val rootUri = "tree:incremental-later-ci"
        val root = addRoot(rootUri, "comics", RootLayoutMode.SERIES_FOLDERS)
        val folder = dir(rootUri, "Folder Name")
        val ch1 = file(folder, "ch1.cbz", size = 1_000L, mtime = 100L)
        val ch2 = file(folder, "ch2.cbz", size = 1_000L, mtime = 100L)
        metaByUri[ch1] = cbzBytes()
        metaByUri[ch2] = cbzBytes()

        val s = scanner()
        s.scanRoot(root.id)
        assertEquals("Folder Name", seriesRows.values.single { !it.missing }.title)

        // Chapter 0 stays unchanged (incremental: no fresh ComicInfo read);
        // chapter 1 is replaced by a version carrying ComicInfo metadata.
        val touched = treeEntryMap[ch2]!!.copy(lastModifiedMs = 200L)
        treeEntryMap[ch2] = touched
        treeEntries[folder] = treeEntries[folder]!!.map { if (it.name == "ch2.cbz") touched else it }
        metaByUri[ch2] = cbzBytes(
            comicInfoXml = "<ComicInfo><Series>Discovered Later</Series><Title>Episode Two</Title></ComicInfo>",
        )

        s.scanRoot(root.id)

        assertEquals("Discovered Later", seriesRows.values.single { !it.missing }.title)
    }

    @Test
    fun `generic walk handles root as series nested volumes and raw image dirs without fromFileName on dirs`() = runTest {
        val rootUri = "tree:comics-generic"
        val root = addRoot(rootUri, "Comics", RootLayoutMode.AUTO)
        file(rootUri, "Root Book.cbz")

        val seriesA = dir(rootUri, "Series A")
        val vol1 = dir(seriesA, "Vol 1")
        file(vol1, "c1.cbz")
        file(vol1, "c2.cbz")
        val vol2 = dir(seriesA, "Vol 2")
        file(vol2, "c1.cbz")

        val seriesB = dir(rootUri, "Series B")
        val rawCh1 = dir(seriesB, "Chapter 1.cbz", mtime = 400L) // dotted dir name is a RAW_DIR, not CBZ
        file(rawCh1, "2.jpg", size = 100L, mtime = 500L)
        file(rawCh1, "10.png", size = 200L, mtime = 600L)
        file(rawCh1, ".DS_Store", size = 1L)
        file(seriesB, "Chapter 2.cbz")
        file(rootUri, ".hidden.cbz")
        file(rootUri, "partial.cbz_tmp")
        file(rootUri, "notes.txt")
        val hiddenDir = dir(rootUri, ".hiddenDir")
        file(hiddenDir, "inside.cbz")

        scanner().scanRoot(root.id)

        assertEquals(RootLayoutMode.GENERIC, repo.getRoot(root.id)?.detectedLayout)
        val present = seriesRows.values.filter { !it.missing }.associateBy { it.relativePath }
        assertEquals(setOf("", "Series A/Vol 1", "Series A/Vol 2", "Series B"), present.keys)
        assertEquals("Comics", present[""]!!.title)
        assertEquals(listOf("c1", "c2"), chapterRows.values.filter { it.seriesId == present["Series A/Vol 1"]!!.id }.sortedBy { it.sortOrder }.map { it.displayTitle })
        assertTrue(chapterRows.values.filter { it.seriesId == present["Series A/Vol 1"]!!.id }.all { it.volumeNumber == 1.0 })
        assertTrue(chapterRows.values.filter { it.seriesId == present["Series A/Vol 2"]!!.id }.all { it.volumeNumber == 2.0 })

        val bChapters = chapterRows.values.filter { it.seriesId == present["Series B"]!!.id && !it.missing }.sortedBy { it.sortOrder }
        assertEquals(2, bChapters.size)
        val raw = bChapters.first { it.format == LocalEntryFormat.RAW_DIR }
        assertEquals("Series B/Chapter 1.cbz", raw.relativePath)
        assertEquals(2, raw.pageCount)
        assertEquals(300L, raw.sizeBytes)
        assertEquals("Chapter 2.cbz", bChapters.first { it.format == LocalEntryFormat.CBZ }.rawFileName)
        assertEquals(600L, raw.lastModifiedMs)
        assertEquals(BookFormat.DIRECTORY, raw.format.toBookFormatOrNull())
        assertTrue(rawCh1 !in inspectUris, "RAW_DIR chapter directory must never go to archive inspect")
        assertTrue(inspectUris.none { it.startsWith(rawCh1 + "/") }, "raw page images must never go to archive inspect")
    }

    @Test
    fun `generic walk treats series folder with cover image and chapter subfolders as series not raw chapter`() = runTest {
        val rootUri = "tree:comics-cover-series"
        val root = addRoot(rootUri, "Comics", RootLayoutMode.GENERIC)
        val series = dir(rootUri, "Series")
        val coverBytes = byteArrayOf(9, 8, 7)
        file(series, "cover.jpg", size = 300L, mtime = 900L, bytes = coverBytes)
        val ch1 = dir(series, "Chapter 1")
        file(ch1, "001.jpg", size = 100L, mtime = 500L)
        file(ch1, "002.jpg", size = 150L, mtime = 600L)
        val ch2 = dir(series, "Chapter 2")
        file(ch2, "001.png", size = 120L, mtime = 700L)

        scanner().scanRoot(root.id)

        val present = seriesRows.values.filter { !it.missing }.associateBy { it.relativePath }
        assertEquals(setOf("Series"), present.keys)
        val seriesId = present.getValue("Series").id
        val chapters = chapterRows.values.filter { it.seriesId == seriesId && !it.missing }.sortedBy { it.sortOrder }
        assertEquals(listOf("Chapter 1", "Chapter 2"), chapters.map { it.displayTitle })
        assertTrue(chapters.all { it.format == LocalEntryFormat.RAW_DIR })
        assertEquals(listOf(2, 1), chapters.map { it.pageCount })
        assertTrue(storedCovers.any { (id, _, bytes) -> id == seriesId && bytes.contentEquals(coverBytes) },
            "series cover.jpg must become the series cover, not a one-page chapter")
    }

    @Test
    fun `generic walk keeps raw chapters with unrelated side folders and survives rescan`() = runTest {
        val rootUri = "tree:comics-raw-side-folders"
        val root = addRoot(rootUri, "Comics", RootLayoutMode.GENERIC)
        val series = dir(rootUri, "Series")
        val ch1 = dir(series, "Chapter 1")
        file(ch1, "001.jpg", size = 100L, mtime = 500L)
        file(ch1, "002.jpg", size = 150L, mtime = 600L)
        dir(ch1, "metadata")
        val ch2 = dir(series, "Chapter 2")
        file(ch2, "001.png", size = 120L, mtime = 700L)
        val meta2 = dir(ch2, "meta")
        file(meta2, "info.txt", size = 10L)

        val s = scanner()
        s.scanRoot(root.id)

        val present = seriesRows.values.filter { !it.missing }.associateBy { it.relativePath }
        assertEquals(setOf("Series"), present.keys)
        val seriesId = present.getValue("Series").id
        val chapters = chapterRows.values.filter { it.seriesId == seriesId && !it.missing }.sortedBy { it.sortOrder }
        assertEquals(listOf("Chapter 1", "Chapter 2"), chapters.map { it.displayTitle })
        assertTrue(chapters.all { it.format == LocalEntryFormat.RAW_DIR })
        assertEquals(listOf(2, 1), chapters.map { it.pageCount })
        val idsBefore = chapters.map { it.id }

        s.scanRoot(root.id)

        val rescanned = chapterRows.values.filter { it.seriesId == seriesId && !it.missing }.sortedBy { it.sortOrder }
        assertEquals(idsBefore, rescanned.map { it.id })
        assertTrue(rescanned.all { it.format == LocalEntryFormat.RAW_DIR })
    }

    @Test
    fun `cb7 cbt and archive formats all map to readable BookFormats`() = runTest {
        val rootUri = "tree:formats"
        val root = addRoot(rootUri, "Formats", RootLayoutMode.GENERIC)
        file(rootUri, "archive.cb7")
        file(rootUri, "tape.cbt")
        file(rootUri, "comic.cbr")
        file(rootUri, "doc.pdf")
        file(rootUri, "book.epub")

        scanner().scanRoot(root.id)

        val chapters = chapterRows.values.filter { !it.missing }
        assertEquals(5, chapters.size)
        val byFormat = chapters.associateBy { it.format }
        assertEquals(BookFormat.CB7, byFormat[LocalEntryFormat.CB7]?.format?.toBookFormatOrNull())
        assertEquals(BookFormat.CBT, byFormat[LocalEntryFormat.CBT]?.format?.toBookFormatOrNull())
        assertTrue(byFormat[LocalEntryFormat.CB7]!!.format.isReadable)
        assertTrue(byFormat[LocalEntryFormat.CBT]!!.format.isReadable)
        assertTrue(byFormat[LocalEntryFormat.CBR]!!.format.isReadable)
        assertTrue(byFormat[LocalEntryFormat.PDF]!!.format.isReadable)
        assertTrue(byFormat[LocalEntryFormat.EPUB]!!.format.isReadable)
    }

    @Test
    fun `incremental rescan skips archive open xml parse and cover write and preserves progress`() = runTest {
        val rootUri = "tree:incremental"
        val root = addRoot(rootUri, "Manga", RootLayoutMode.GENERIC)
        val folder = dir(rootUri, "Series")
        file(folder, "ComicInfo.xml", size = 100L, bytes = "<ComicInfo><Series>Incremental Series</Series></ComicInfo>".encodeToByteArray())
        val c1 = file(folder, "01.cbz", size = 1_000L, mtime = 100L)
        val c2 = file(folder, "02.cbz", size = 1_000L, mtime = 100L)
        metaByUri[c1] = cbzBytes(pageCount = 11)
        metaByUri[c2] = cbzBytes(pageCount = 12)

        val s = scanner()
        s.scanRoot(root.id)
        assertEquals(2, inspectUris.size)
        assertEquals(1, storedCovers.size)

        val firstScanChapters = chapterRows.values.filter { !it.missing }.sortedBy { it.sortOrder }
        val ch1Id = firstScanChapters[0].id
        repo.updateChapterProgress(ch1Id, 5_000L, 5)
        repo.setChaptersRead(listOf(firstScanChapters[1].id), true)

        inspectUris.clear()
        fileReadUris.clear()
        storedCovers.clear()
        nowMs += 10_000L

        s.scanRoot(root.id)
        assertTrue(inspectUris.isEmpty(), "unchanged chapters must skip inspect")
        assertTrue(fileReadUris.isEmpty(), "unchanged series XML must skip file read via cache")
        assertTrue(storedCovers.isEmpty(), "unchanged cover fingerprint must skip storeCover")

        val after = chapterRows.values.filter { !it.missing }.sortedBy { it.sortOrder }
        assertEquals(firstScanChapters.map { it.id }, after.map { it.id })
        assertEquals(5_000L, after[0].positionTicks)
        assertEquals(5, after[0].pageCount)
        assertTrue(after[1].isRead)
        assertTrue(after.all { !it.missing })

        // Touch only c2: only c2 re-inspected; c1 progress still untouched.
        val touched = treeEntryMap[c2]!!.copy(lastModifiedMs = 200L)
        treeEntryMap[c2] = touched
        treeEntries[folder] = treeEntries[folder]!!.map {
            if (it.name == "02.cbz") touched else it
        }
        inspectUris.clear()
        s.scanRoot(root.id)
        assertEquals(listOf(c2), inspectUris)
        assertEquals(5_000L, repo.getChapter(ch1Id)?.positionTicks)
    }

    @Test
    fun `unchanged rescan skips cover write when cached file exists and self heals after eviction`() = runTest {
        val rootUri = "tree:cover-self-heal"
        val root = addRoot(rootUri, "Manga", RootLayoutMode.GENERIC)
        val folder = dir(rootUri, "Series")
        file(folder, "cover.jpg", size = 5_000L, mtime = 77L, bytes = "COVER_JPEG_BYTES".encodeToByteArray())
        file(folder, "01.cbz", size = 1_000L, mtime = 100L)

        val s = scanner()
        s.scanRoot(root.id)
        val series = seriesRows.values.single { it.title == "Series" }
        val key = "${series.id}.webp"
        assertEquals(key, series.coverCacheKey)
        assertEquals("cover:5000:77", series.coverFingerprint)
        assertEquals(1, storedCovers.size)
        assertTrue(key in coverCache.storedKeys)

        storedCovers.clear()
        s.scanRoot(root.id)
        assertTrue(storedCovers.isEmpty(), "present cover file with matching fingerprint must skip storeCover")
        assertEquals(key, seriesRows[series.id]?.coverCacheKey)
        assertEquals("cover:5000:77", seriesRows[series.id]?.coverFingerprint)

        seriesRows[series.id] = series.copy(coverFingerprint = "selected:chapter:4")
        s.scanRoot(root.id)
        assertTrue(storedCovers.isEmpty(), "rescan should preserve a user-selected cover")
        assertEquals("selected:chapter:4", seriesRows[series.id]?.coverFingerprint)

        coverCache.storedKeys.remove(key)
        assertEquals(key, seriesRows[series.id]?.coverCacheKey, "eviction must leave Room cover key populated")
        assertEquals("selected:chapter:4", seriesRows[series.id]?.coverFingerprint)

        s.scanRoot(root.id)
        assertEquals(1, storedCovers.size, "evicted cover file with unchanged fingerprint must re-extract")
        assertEquals(series.id, storedCovers.single().first)
        assertTrue(key in coverCache.storedKeys)
        assertEquals(key, seriesRows[series.id]?.coverCacheKey)
        assertEquals("cover:5000:77", seriesRows[series.id]?.coverFingerprint)
    }

    @Test
    fun `rescan after clearAllCoverRefs regenerates cover with unchanged source`() = runTest {
        val rootUri = "tree:cover-clear-refs"
        val root = addRoot(rootUri, "Manga", RootLayoutMode.GENERIC)
        val folder = dir(rootUri, "Series")
        file(folder, "cover.jpg", size = 4_000L, mtime = 55L, bytes = "COVER_JPEG_BYTES".encodeToByteArray())
        file(folder, "01.cbz", size = 1_000L, mtime = 100L)

        val s = scanner()
        s.scanRoot(root.id)
        val series = seriesRows.values.single { it.title == "Series" }
        assertEquals("cover:4000:55", seriesRows[series.id]?.coverFingerprint)

        coverCache.clearAll()
        repo.clearAllCoverRefs()
        assertNull(seriesRows[series.id]?.coverCacheKey)
        assertNull(seriesRows[series.id]?.coverFingerprint)

        s.scanRoot(root.id)
        assertEquals("${series.id}.webp", seriesRows[series.id]?.coverCacheKey)
        assertEquals("cover:4000:55", seriesRows[series.id]?.coverFingerprint)
        assertTrue("${series.id}.webp" in coverCache.storedKeys)
    }

    @Test
    fun `unseen chapters and series marked missing without deletion and revive on return`() = runTest {
        val rootUri = "tree:missing"
        val root = addRoot(rootUri, "Manga", RootLayoutMode.GENERIC)
        val sa = dir(rootUri, "Alpha")
        val ca1 = file(sa, "01.cbz")
        file(sa, "02.cbz")
        val sb = dir(rootUri, "Beta")
        file(sb, "01.cbz")

        scanner().scanRoot(root.id)
        val alpha = seriesRows.values.single { it.title == "Alpha" }
        val alpha1 = chapterRows.values.first { it.documentUri == ca1 }
        repo.updateChapterProgress(alpha1.id, 3_300L, 4)

        removeFile(sa, "02.cbz")
        removeDirRecursively(sb)
        scanner().scanRoot(root.id)

        assertEquals(2, chapterRows.values.count { it.seriesId == alpha.id })
        assertEquals(3, chapterRows.values.size, "missing rows are never deleted")
        val alphaChapters = chapterRows.values.filter { it.seriesId == alpha.id }.sortedBy { it.rawFileName }
        assertFalse(alphaChapters[0].missing)
        assertTrue(alphaChapters[1].missing)
        assertEquals(3_300L, alphaChapters[0].positionTicks)
        assertFalse(seriesRows.values.single { it.id == alpha.id }.missing)
        assertTrue(seriesRows.values.single { it.relativePath == "Beta" }.missing)

        // Put them back: rows revive with same ids and intact progress.
        file(sa, "02.cbz")
        val sbBack = dir(rootUri, "Beta")
        file(sbBack, "01.cbz")
        scanner().scanRoot(root.id)
        assertTrue(chapterRows.values.none { it.missing })
        assertTrue(seriesRows.values.none { it.missing })
        assertEquals(3_300L, repo.getChapter(alpha1.id)?.positionTicks)
    }

    @Test
    fun `detach option A hides root and marks children missing and relink restores progress`() = runTest {
        val rootUri = "tree:detach"
        val root = addRoot(rootUri, "Manga", RootLayoutMode.GENERIC)
        val folder = dir(rootUri, "Series")
        file(folder, "01.cbz")

        val s = scanner()
        s.scanRoot(root.id)
        val ch = chapterRows.values.single()
        repo.updateChapterProgress(ch.id, 9_999L, 7)

        repo.removeRoot(root.id, deleteProgressAndBookmarks = false)
        assertTrue(repo.getRoot(root.id)!!.detached)
        assertEquals(LocalRootStatus.UNAVAILABLE, repo.getRoot(root.id)!!.status)
        assertTrue(chapterRows.values.single().missing)
        assertTrue(repo.getActiveRoots().isEmpty())

        // Detached roots are not scanned by scanAllRoots.
        s.scanAllRoots()
        assertEquals(9_999L, repo.getChapter(ch.id)?.positionTicks)
        assertTrue(chapterRows.values.single().missing)

        val relinked = repo.addOrRelinkRoot(rootUri, "Manga", RootLayoutMode.AUTO)
        assertEquals(root.id, relinked.id)
        assertFalse(relinked.detached)
        s.scanRoot(root.id)
        val after = repo.getChapter(ch.id)!!
        assertEquals(9_999L, after.positionTicks)
        assertEquals(7, after.pageCount)
        assertFalse(after.missing)
    }

    @Test
    fun `permission revoked unavailable and throwing roots mark status and children missing without detaching`() = runTest {
        val scenarios: List<Pair<String, (String) -> Unit>> = listOf(
            "revoked-status" to { uri: String -> accessibleStatus[uri] = LocalRootStatus.PERMISSION_REVOKED },
            "null-root-listing" to { uri: String -> nullListingParents += uri },
            "throwing-access" to { uri: String -> throwingAccessibility += uri },
        )
        for ((label, configure) in scenarios) {
            val rootUri = "tree:fail-$label"
            val root = addRoot(rootUri, "Manga-$label", RootLayoutMode.GENERIC)
            val folder = dir(rootUri, "Series")
            file(folder, "01.cbz")
            val s = scanner()
            s.scanRoot(root.id)
            val ch = chapterRows.values.first { it.documentUri.startsWith("$rootUri/") }
            repo.updateChapterProgress(ch.id, 777L, 2)

            configure(rootUri)
            s.scanRoot(root.id)

            val r = repo.getRoot(root.id)!!
            assertFalse(r.detached, "detached must stay false for $label")
            val expected = if (label == "revoked-status") LocalRootStatus.PERMISSION_REVOKED else LocalRootStatus.UNAVAILABLE
            assertEquals(expected, r.status, "status mismatch for $label")
            val rootSeriesIds = seriesRows.values.filter { sr -> sr.rootId == root.id }.map { sr -> sr.id }.toSet()
            assertTrue(chapterRows.values.filter { ch -> ch.seriesId in rootSeriesIds }.all { ch -> ch.missing })
            assertEquals(777L, repo.getChapter(ch.id)?.positionTicks)
        }
    }

    @Test
    fun `rows publish before covers run on background cover scope and bad root in scanAll does not abort others`() = runTest {
        val rootA = addRoot("tree:root-a", "AlphaRoot", RootLayoutMode.GENERIC)
        val fa = dir(rootA.treeUri, "SeriesA")
        file(fa, "01.cbz")
        val rootB = addRoot("tree:root-b", "BetaRoot", RootLayoutMode.GENERIC)
        val fb = dir(rootB.treeUri, "SeriesB")
        file(fb, "01.cbz")

        val coverScope = CoroutineScope(SupervisorJob() + StandardTestDispatcher(testScheduler))
        val s = scanner(coverScope = coverScope)

        s.scanRoot(rootA.id)
        assertTrue(repo.getExistingSeries(rootA.id).isNotEmpty(), "rows visible before covers")
        assertTrue(storedCovers.isEmpty(), "cover scope task not executed yet")
        assertEquals(LocalScanState.Idle, s.scanState.value)
        advanceUntilIdle()
        assertEquals(1, storedCovers.size)

        // Root B fails in finishRootScan (one-shot) — root A still scans and final state reports Error.
        repo.failNextFinishForRootId = rootB.id
        s.scanAllRoots()
        assertTrue(repo.getExistingChapters(rootB.id).isNotEmpty(), "root B published rows before finish failure")
        assertEquals(LocalScanState.Error(rootB.id, "boom"), s.scanState.value)
        assertFalse(repo.getExistingChapters(rootA.id).isEmpty())

        // Healthy scan clears Error back to Idle.
        s.scanRoot(rootA.id)
        assertEquals(LocalScanState.Idle, s.scanState.value)
        coverScope.cancel()
    }

    private suspend fun addRoot(treeUri: String, displayName: String, mode: RootLayoutMode): LocalLibraryRoot {
        treeEntries[treeUri] = emptyList()
        return repo.addOrRelinkRoot(treeUri, displayName, mode)
    }

    private fun parseTestComicInfo(xml: String): ComicInfo? {
        if (!xml.contains("<ComicInfo")) return null
        fun tag(name: String): String? = Regex("""<$name>([^<]*)</$name>""").find(xml)?.groupValues?.get(1)?.trim()?.takeIf { it.isNotEmpty() }
        return ComicInfo(
            title = tag("Title"),
            series = tag("Series"),
            summary = tag("Summary"),
            writer = tag("Writer"),
            genre = tag("Genre"),
            number = tag("Number"),
            web = tag("Web"),
            languageIso = tag("LanguageISO"),
        )
    }

    private inner class FakeRepo : LocalLibraryRepository {
        private val flowsTick = MutableStateFlow(0)
        var failNextFinishForRootId: String? = null

        private fun tick() { flowsTick.value = flowsTick.value + 1 }

        override fun observeRoots(): Flow<List<LocalLibraryRoot>> = flowsTick.map {
            roots.values.filter { r -> !r.detached }.sortedBy { it.addedAtMs }
        }

        override fun observeHasConfiguredRoots(): Flow<Boolean> = flowsTick.map { f -> roots.values.any { !it.detached } }

        override fun observeSeries(): Flow<List<LocalSeries>> = flowsTick.map {
            seriesRows.values.filter { s -> roots[s.rootId]?.detached != true }.map { s ->
                val ch = chapterRows.values.filter { it.seriesId == s.id && !it.missing }
                s.copy(unreadCount = ch.count { !it.isRead }, chapterCount = ch.size)
            }
        }

        override fun observeChapters(seriesId: String): Flow<List<LocalChapter>> = flowsTick.map {
            val desc = seriesRows[seriesId]?.sortDescending == true
            val list = chapterRows.values.filter { it.seriesId == seriesId }.sortedWith(
                compareBy<LocalChapter> { it.sortOrder }.thenBy { it.rawFileName },
            )
            if (desc) list.asReversed() else list
        }

        override suspend fun getChapter(chapterId: String): LocalChapter? = chapterRows[chapterId]

        override suspend fun getSeries(seriesId: String): LocalSeries? {
            val s = seriesRows[seriesId] ?: return null
            val ch = chapterRows.values.filter { it.seriesId == seriesId && !it.missing }
            return s.copy(unreadCount = ch.count { !it.isRead }, chapterCount = ch.size)
        }

        override suspend fun getRoot(rootId: String): LocalLibraryRoot? = roots[rootId]

        override suspend fun getActiveRoots(): List<LocalLibraryRoot> = roots.values.filter { !it.detached }

        override suspend fun addOrRelinkRoot(treeUri: String, displayName: String, layoutMode: RootLayoutMode): LocalLibraryRoot {
            val existing = roots.values.firstOrNull { it.treeUri == treeUri }
            if (existing != null) {
                val updated = existing.copy(displayName = displayName, layoutMode = layoutMode, detached = false, status = LocalRootStatus.AVAILABLE)
                roots[existing.id] = updated
                if (existing.detached) {
                    for ((id, s) in seriesRows) if (s.rootId == existing.id) seriesRows[id] = s.copy(missing = false)
                    for ((id, c) in chapterRows) if (seriesRows[c.seriesId]?.rootId == existing.id) chapterRows[id] = c.copy(missing = false)
                }
                tick()
                return updated
            }
            val created = LocalLibraryRoot(
                id = stableLocalId(treeUri),
                treeUri = treeUri,
                displayName = displayName,
                layoutMode = layoutMode,
                status = LocalRootStatus.AVAILABLE,
                detached = false,
                addedAtMs = timeSource.nowEpochMillis(),
            )
            roots[created.id] = created
            tick()
            return created
        }

        override suspend fun updateRootLayoutMode(rootId: String, layoutMode: RootLayoutMode) {
            roots[rootId]?.let { roots[rootId] = it.copy(layoutMode = layoutMode) }
            tick()
        }

        override suspend fun setRootStatus(rootId: String, status: LocalRootStatus) {
            roots[rootId]?.let { roots[rootId] = it.copy(status = status) }
            tick()
        }

        override suspend fun removeRoot(rootId: String, deleteProgressAndBookmarks: Boolean) {
            if (!deleteProgressAndBookmarks) {
                roots[rootId]?.let { roots[rootId] = it.copy(detached = true, status = LocalRootStatus.UNAVAILABLE) }
                for ((id, s) in seriesRows) if (s.rootId == rootId) seriesRows[id] = s.copy(missing = true)
                for ((id, c) in chapterRows) if (seriesRows[c.seriesId]?.rootId == rootId) chapterRows[id] = c.copy(missing = true)
            } else {
                roots.remove(rootId)
                val sids = seriesRows.values.filter { it.rootId == rootId }.map { it.id }.toSet()
                seriesRows.entries.removeAll { it.value.rootId == rootId }
                chapterRows.entries.removeAll { it.value.seriesId in sids }
            }
            tick()
        }

        override suspend fun updateChapterProgress(chapterId: String, positionTicks: Long, pageCount: Int) {
            chapterRows[chapterId]?.let { c ->
                chapterRows[chapterId] = c.copy(
                    positionTicks = positionTicks,
                    pageCount = if (pageCount > 0) pageCount else c.pageCount,
                    lastReadAtMs = timeSource.nowEpochMillis(),
                )
            }
            tick()
        }

        override suspend fun setChaptersRead(chapterIds: List<String>, isRead: Boolean) {
            for (id in chapterIds) chapterRows[id]?.let { chapterRows[id] = it.copy(isRead = isRead) }
            tick()
        }

        override suspend fun setSeriesSortDescending(seriesId: String, descending: Boolean) {
            seriesRows[seriesId]?.let { seriesRows[seriesId] = it.copy(sortDescending = descending) }
            tick()
        }

        override suspend fun getExistingSeries(rootId: String): List<LocalSeries> =
            seriesRows.values.filter { it.rootId == rootId }

        override suspend fun getExistingChapters(rootId: String): List<LocalChapter> =
            chapterRows.values.filter { seriesRows[it.seriesId]?.rootId == rootId }

        override suspend fun upsertScannedRows(rootId: String, series: List<LocalSeries>, chapters: List<LocalChapter>) {
            val idRemap = mutableMapOf<String, String>()
            for (s in series) {
                val existing = seriesRows.values.firstOrNull { it.rootId == rootId && it.relativePath == s.relativePath }
                val targetId = existing?.id ?: s.id
                if (targetId != s.id) idRemap[s.id] = targetId
                seriesRows[targetId] = if (existing != null) {
                    s.copy(
                        id = targetId,
                        sortDescending = existing.sortDescending,
                        lastReadAtMs = existing.lastReadAtMs ?: s.lastReadAtMs,
                        lastReadChapterId = existing.lastReadChapterId ?: s.lastReadChapterId,
                        coverCacheKey = s.coverCacheKey ?: existing.coverCacheKey,
                        coverFingerprint = s.coverFingerprint ?: existing.coverFingerprint,
                        missing = false,
                    )
                } else {
                    s.copy(id = targetId, missing = false)
                }
            }
            for (c in chapters) {
                val sid = idRemap[c.seriesId] ?: c.seriesId
                val existing = chapterRows.values.firstOrNull { it.seriesId == sid && it.relativePath == c.relativePath }
                if (existing != null) {
                    chapterRows[existing.id] = c.copy(
                        id = existing.id,
                        seriesId = existing.seriesId,
                        positionTicks = existing.positionTicks,
                        isRead = existing.isRead,
                        pageCount = if (c.pageCount > 0) c.pageCount else existing.pageCount,
                        lastReadAtMs = existing.lastReadAtMs,
                        readAtMs = existing.readAtMs,
                        missing = false,
                    )
                } else {
                    chapterRows[c.id] = c.copy(seriesId = sid, missing = false)
                }
            }
            tick()
        }

        override suspend fun finishRootScan(
            rootId: String,
            presentSeriesIds: List<String>,
            seenChapterIdsBySeries: Map<String, List<String>>,
            status: LocalRootStatus,
            indexedAtMs: Long,
            detectedLayout: RootLayoutMode?,
        ) {
            if (failNextFinishForRootId == rootId) {
                failNextFinishForRootId = null
                throw IllegalStateException("boom")
            }
            val present = presentSeriesIds.toSet()
            for ((id, s) in seriesRows.toMap()) {
                if (s.rootId == rootId) seriesRows[id] = s.copy(missing = s.id !in present)
            }
            val rootSeriesIds = seriesRows.values.filter { it.rootId == rootId }.map { it.id }.toSet()
            for ((id, c) in chapterRows.toMap()) {
                if (c.seriesId in rootSeriesIds) {
                    val keep = seenChapterIdsBySeries[c.seriesId].orEmpty().toSet()
                    chapterRows[id] = c.copy(missing = c.id !in keep)
                }
            }
            roots[rootId]?.let {
                roots[rootId] = it.copy(status = status, lastIndexedAtMs = indexedAtMs, detectedLayout = detectedLayout)
            }
            tick()
        }

        override suspend fun markRootUnavailable(rootId: String, status: LocalRootStatus) {
            roots[rootId]?.let { roots[rootId] = it.copy(status = status) }
            val rootSeriesIds = seriesRows.values.filter { it.rootId == rootId }.map { it.id }.toSet()
            for ((id, s) in seriesRows.toMap()) if (s.rootId == rootId) seriesRows[id] = s.copy(missing = true)
            for ((id, c) in chapterRows.toMap()) if (c.seriesId in rootSeriesIds) chapterRows[id] = c.copy(missing = true)
            tick()
        }

        override suspend fun updateSeriesCover(seriesId: String, coverCacheKey: String?, coverFingerprint: String?) {
            seriesRows[seriesId]?.let { seriesRows[seriesId] = it.copy(coverCacheKey = coverCacheKey, coverFingerprint = coverFingerprint) }
            tick()
        }

        override suspend fun clearAllCoverRefs() {
            for ((id, s) in seriesRows) {
                seriesRows[id] = s.copy(coverCacheKey = null, coverFingerprint = null)
            }
            tick()
        }
    }
}

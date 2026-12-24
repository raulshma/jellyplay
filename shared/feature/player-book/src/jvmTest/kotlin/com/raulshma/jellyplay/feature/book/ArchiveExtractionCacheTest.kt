package com.raulshma.jellyplay.feature.book

import com.raulshma.jellyplay.core.model.LocalChapterNameParser
import java.io.ByteArrayInputStream
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlin.coroutines.CoroutineContext

@OptIn(ExperimentalCoroutinesApi::class)
class ArchiveExtractionCacheTest {

    private val tempDirs = mutableListOf<File>()

    @AfterTest
    fun tearDown() {
        tempDirs.forEach { it.deleteRecursively() }
        tempDirs.clear()
    }

    private fun newTempDir(prefix: String = "extract-cache"): File =
        Files.createTempDirectory(prefix).toFile().also { tempDirs.add(it) }

    private fun slotDir(cache: ArchiveExtractionCache, key: String, fp: String) =
        File(cache.rootDir, ArchiveExtractionCache.slotKeyFor(key, fp))

    private fun dirSize(dir: File): Long =
        dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }

    @Test
    fun `promote writes flat numbered files manifest and complete marker and openExisting reopens`() {
        val root = newTempDir()
        val cache = ArchiveExtractionCache(root)
        val key = "content://chapter/1"
        val fp = "123:456"
        val comicInfo = "<ComicInfo><Series>Cache</Series></ComicInfo>".toByteArray()
        val payloads = mapOf(
            "../evil.webp" to byteArrayOf(1, 2, 3),
            "1.png" to byteArrayOf(4, 5, 6, 7),
            "sub/2.jpg" to byteArrayOf(8, 9),
            "sub/10.jpg" to byteArrayOf(10, 11, 12, 13, 14),
        )
        val expectedOrder = listOf("../evil.webp", "1.png", "sub/2.jpg", "sub/10.jpg")

        val session = cache.beginWrite(key, fp)
        val tmpDir = session.tmpDir
        assertTrue(tmpDir.isDirectory)
        // Insert in scrambled order to prove promote sorts by original name.
        session.addImageBytes("sub/10.jpg", payloads.getValue("sub/10.jpg"))
        session.addImageBytes("sub/2.jpg", payloads.getValue("sub/2.jpg"))
        session.addComicInfo(comicInfo.inputStream(), comicInfo.size.toLong())
        session.addImageBytes("../evil.webp", payloads.getValue("../evil.webp"))
        session.addImageBytes("1.png", payloads.getValue("1.png"))

        val handle = session.promote()
        try {
            assertFalse(tmpDir.exists(), "staging .tmp dir must be moved away on promote")
            assertEquals(listOf(ArchiveExtractionCache.slotKeyFor(key, fp)), root.list()!!.toList())
            val dir = slotDir(cache, key, fp)
            assertTrue(File(dir, ".complete").isFile)
            assertTrue(File(dir, "manifest.json").isFile)
            assertTrue(File(dir, "comicinfo.xml").isFile)
            assertEquals(4, handle.pageCount)
            assertEquals(expectedOrder, handle.manifest.originalNames)
            assertEquals(listOf("00000.webp", "00001.png", "00002.jpg", "00003.jpg"), handle.manifest.fileNames)
            assertTrue(handle.manifest.hasComicInfo)
            assertFalse(dir.listFiles()!!.any { it.isDirectory }, "slot files must be flat (no nested dirs)")
            expectedOrder.forEachIndexed { index, original ->
                assertEquals(
                    payloads.getValue(original).toList(),
                    handle.pageFile(index)!!.readBytes().toList(),
                )
            }
        } finally {
            handle.close()
        }
        handle.close() // idempotent

        val reopened = assertNotNull(cache.openExisting(key, fp))
        try {
            val source = ExtractedDirPageSource(reopened)
            assertEquals(4, source.pageCount)
            assertEquals(expectedOrder, source.pageEntryNames)
            assertEquals(payloads.getValue("sub/2.jpg").toList(), source.readBytes(2)!!.toList())
            assertTrue(comicInfo.contentEquals(source.readComicInfoXml()))
            val stream = assertNotNull(source.openEntryStream(0))
            assertEquals(payloads.getValue("../evil.webp").toList(), stream.readBytes().toList())
            stream.close()
        } finally {
            reopened.close()
        }
    }

    @Test
    fun `abort and short reads never leave partial pages on disk`() {
        val cache = ArchiveExtractionCache(newTempDir())

        val session = cache.beginWrite("k", "fp")
        assertTrue(session.addImageBytes("1.jpg", byteArrayOf(1, 2, 3)))
        assertFalse(session.addImage("short.jpg", ByteArrayInputStream(byteArrayOf(1, 2)), expectedSize = 100))
        session.abort()
        session.abort() // idempotent

        assertNull(cache.openExisting("k", "fp"))
        assertEquals(0L, cache.cacheSizeBytesBlocking())
        assertTrue(cache.rootDir.listFiles().orEmpty().isEmpty())

        // Oversized ComicInfo.xml is skipped cleanly without failing image extraction.
        val bigSession = cache.beginWrite("k2", "fp")
        val xmlSize = (ArchiveExtractionCache.MAX_COMIC_INFO_BYTES + 1).toInt()
        assertTrue(bigSession.addComicInfo(ByteArrayInputStream(ByteArray(xmlSize)), xmlSize.toLong()))
        assertFalse(bigSession.hasComicInfo())
        assertTrue(bigSession.addImageBytes("only.jpg", ByteArray(64) { 7 }))
        val handle = bigSession.promote()
        try {
            assertFalse(handle.manifest.hasComicInfo)
            assertNull(ExtractedDirPageSource(handle).readComicInfoXml())
            assertEquals(1, handle.pageCount)
        } finally {
            handle.close()
        }
    }

    @Test
    fun `prune evicts oldest unpinned complete slots above byte cap and protects promoted slot`() {
        val root = newTempDir()
        val seedCache = ArchiveExtractionCache(root)
        val pageBytes = ByteArray(20_000) { (it % 251).toByte() }

        fun promoteInto(cache: ArchiveExtractionCache, key: String) =
            cache.beginWrite(key, "fp").let { s ->
                check(s.addImageBytes("1.jpg", pageBytes))
                check(s.addImageBytes("2.jpg", pageBytes))
                s.promote()
            }

        val hA = promoteInto(seedCache, "A")
        val slotA = hA.directory
        hA.close()
        val hB = promoteInto(seedCache, "B")
        val slotB = hB.directory
        hB.close()

        val oneSlotBytes = dirSize(slotA)
        assertEquals(oneSlotBytes, dirSize(slotB))
        slotA.setLastModified(System.currentTimeMillis() - 30_000L)
        slotB.setLastModified(System.currentTimeMillis() - 20_000L)

        val budgetCache = ArchiveExtractionCache(root, maxBytes = oneSlotBytes * 2)
        // Touch B so it is newer than A (budget = 2 slots; promote C must evict A, not B).
        budgetCache.openExisting("B", "fp")!!.close()
        slotA.setLastModified(System.currentTimeMillis() - 30_000L)
        slotB.setLastModified(System.currentTimeMillis() - 10_000L)

        val hC = budgetCache.promoteCForTest("C", pageBytes)
        val slotC = hC.directory
        try {
            assertFalse(slotA.exists(), "oldest unpinned slot A must be evicted")
            assertTrue(slotB.isDirectory, "newer unpinned slot B must survive")
            assertTrue(slotC.isDirectory, "protected freshly promoted slot C must survive")
            assertEquals(2, hC.pageCount)
            assertTrue(hC.pageFile(0)!!.isFile)
        } finally {
            hC.close()
        }
        assertTrue(slotB.isDirectory && slotC.isDirectory, "size is at budget so close-triggered prune must evict nothing")
        assertTrue(slotC.listFiles()!!.none { it.name.endsWith(".tmp") })
        assertTrue(root.listFiles()!!.none { it.name.endsWith(".tmp") })
    }

    private fun ArchiveExtractionCache.promoteCForTest(key: String, pageBytes: ByteArray) =
        beginWrite(key, "fp").let { s ->
            check(s.addImageBytes("1.jpg", pageBytes))
            check(s.addImageBytes("2.jpg", pageBytes))
            s.promote()
        }

    @Test
    fun `active pin protects open chapter from eviction beyond budget and from clearAll`() = runTest {
        val root = newTempDir()
        val seed = ArchiveExtractionCache(root, maxBytes = Long.MAX_VALUE)
        val pageBytes = ByteArray(15_000) { (it % 127).toByte() }
        val sessionA = seed.beginWrite("A", "fp")
        sessionA.addImageBytes("1.jpg", pageBytes)
        val slotA = sessionA.promote().let { h -> h.close(); h.directory }
        slotA.setLastModified(1_000L)
        val singleSlotBytes = dirSize(slotA)

        val cache = ArchiveExtractionCache(
            root,
            maxBytes = singleSlotBytes,
            ioDispatcher = StandardTestDispatcher(testScheduler),
        )
        val hA = assertNotNull(cache.openExisting("A", "fp"))
        assertEquals(singleSlotBytes, dirSize(slotA))

        // Promote B while A is pinned and keep B open (pinned too) with budget for one
        // slot: neither pinned slot can be evicted, so cache exceeds maxBytes.
        val sB = cache.beginWrite("B", "fp")
        sB.addImageBytes("1.jpg", pageBytes)
        val hB = sB.promote()
        val slotB = hB.directory
        assertTrue(hB.pageFile(0)!!.isFile)

        assertTrue(slotA.isDirectory, "pinned slot A must not be evicted on B promote")
        assertTrue(slotB.isDirectory, "open slot B must not be evicted on its own promote")
        assertTrue(cache.cacheSizeBytesBlocking() > singleSlotBytes)

        cache.clearAll()
        assertTrue(slotA.isDirectory, "clearAll must skip pinned slot A")
        assertTrue(slotB.isDirectory, "clearAll must skip open slot B")
        assertTrue(pageBytes.contentEquals(hA.pageFile(0)!!.readBytes()))

        // Once B is closed and unpinned, budget pressure evicts B while A stays
        // pinned — scheduled on the injected I/O dispatcher, never inline in close().
        hB.close()
        assertTrue(slotB.isDirectory, "close must not block the caller with prune disk work")
        assertTrue(slotA.isDirectory, "still-pinned A must survive B close prune")
        advanceUntilIdle()
        assertTrue(slotA.isDirectory, "still-pinned A must survive B close prune")
        assertFalse(slotB.isDirectory, "unpinned B must be evicted when over budget")

        // Re-pin B alongside A, then clearAll keeps both while pinned.
        val sB2 = cache.beginWrite("B", "fp")
        sB2.addImageBytes("1.jpg", pageBytes)
        val hB2 = sB2.promote()
        cache.clearAll()
        assertTrue(slotA.isDirectory && hB2.directory.isDirectory)
        assertTrue(pageBytes.contentEquals(hB2.pageFile(0)!!.readBytes()))

        hB2.close()
        hA.close()
        cache.clearAll()
        assertEquals(0L, cache.cacheSizeBytes())
        assertEquals(0L, cache.cacheSizeBytesBlocking())
    }

    @Test
    fun `pin release enqueues prune on injected io dispatcher without running inline`() = runTest {
        val root = newTempDir()
        val seed = ArchiveExtractionCache(root, maxBytes = Long.MAX_VALUE)
        val pageBytes = ByteArray(8_000) { (it % 97).toByte() }
        val sA = seed.beginWrite("A", "fp")
        check(sA.addImageBytes("1.jpg", pageBytes))
        val slotA = sA.promote().let { h -> h.close(); h.directory }
        slotA.setLastModified(1_000L)
        val sB = seed.beginWrite("B", "fp")
        check(sB.addImageBytes("1.jpg", pageBytes))
        val slotB = sB.promote().let { h -> h.close(); h.directory }
        val slotBytes = dirSize(slotA)

        val queued = mutableListOf<Runnable>()
        val manualDispatcher = object : CoroutineDispatcher() {
            override fun dispatch(context: CoroutineContext, block: Runnable) {
                queued += block
            }
        }
        val cache = ArchiveExtractionCache(root, maxBytes = slotBytes, ioDispatcher = manualDispatcher)
        val handleB = assertNotNull(cache.openExisting("B", "fp"))
        handleB.close()

        assertTrue(slotA.isDirectory && slotB.isDirectory, "close must not prune inline")
        assertTrue(queued.isNotEmpty(), "releasing the last pin must schedule prune on ioDispatcher")
        while (queued.isNotEmpty()) queued.removeAt(0).run()
        assertFalse(slotA.exists(), "queued prune must evict the oldest unpinned slot above budget")
        assertTrue(slotB.isDirectory, "the newest slot survives the budget eviction")
    }

    @Test
    fun `extraction limits reject oversized entries and session totals before writing`() = runTest {
        val root = newTempDir()
        val cache = ArchiveExtractionCache(root, maxEntryBytes = 100L, maxSessionBytes = 150L)
        val session = cache.beginWrite("k", "fp")

        assertFalse(session.addImageBytes("too-big.jpg", ByteArray(101)), "entry above maxEntryBytes must be rejected")
        assertTrue(session.tmpDir.listFiles().orEmpty().isEmpty(), "rejected entry must not create a part file")

        assertTrue(session.addImageBytes("1.jpg", ByteArray(80)))
        assertFalse(session.addImageBytes("2.jpg", ByteArray(80)), "session total above maxSessionBytes must be rejected")
        assertEquals(
            1,
            session.tmpDir.listFiles().orEmpty().count { it.isFile },
            "rejected session entry must not create a part file",
        )
        assertTrue(session.addImageBytes("2.jpg", ByteArray(70)), "exact remaining session budget must be allowed")
        assertEquals(2, session.tmpDir.listFiles().orEmpty().count { it.isFile })

        val handle = session.promote()
        try {
            assertEquals(2, handle.pageCount)
            assertTrue(pageFilesBytes(handle).any { it == 80L })
            assertTrue(pageFilesBytes(handle).any { it == 70L })
        } finally {
            handle.close()
        }

        // Overflow-safe session math: huge expected sizes reject without wrapping.
        val overflow = ArchiveExtractionCache(newTempDir(), maxEntryBytes = Long.MAX_VALUE, maxSessionBytes = 150L)
        val overflowSession = overflow.beginWrite("k", "fp")
        assertFalse(overflowSession.addImage("huge.jpg", ByteArrayInputStream(byteArrayOf(1)), expectedSize = Long.MAX_VALUE))
        assertTrue(overflowSession.tmpDir.listFiles().orEmpty().isEmpty())

        assertEquals(64L * 1024L * 1024L, ArchiveExtractionCache.DEFAULT_MAX_ENTRY_BYTES)
        assertEquals(1024L * 1024L * 1024L, ArchiveExtractionCache.DEFAULT_MAX_SESSION_BYTES)
    }

    private fun pageFilesBytes(handle: ArchiveExtractionCache.ExtractionHandle): List<Long> =
        (0 until handle.pageCount).mapNotNull { handle.pageFile(it)?.length() }

    @Test
    fun `staged extensions use a fixed literal allowlist and manifest keeps original entry names`() {
        val cache = ArchiveExtractionCache(newTempDir())
        val names = listOf(
            "../evil.jpg.exe",
            "noext",
            "photo.JPEG",
            "x.PnG",
            "long.extension.here",
            "z.webp",
        )
        val session = cache.beginWrite("k", "fp")
        names.forEachIndexed { index, name ->
            assertTrue(session.addImageBytes(name, byteArrayOf(index.toByte())), "add $name")
        }
        val handle = session.promote()
        try {
            assertEquals(names.toSet(), handle.manifest.originalNames.toSet(), "manifest keeps original archive entry names")
            assertEquals(names.size, handle.manifest.fileNames.size)
            val nameToStaged = handle.manifest.originalNames.zip(handle.manifest.fileNames).toMap()
            assertEquals("img", stagedExtension(nameToStaged.getValue("../evil.jpg.exe")))
            assertEquals("img", stagedExtension(nameToStaged.getValue("noext")))
            assertEquals("jpeg", stagedExtension(nameToStaged.getValue("photo.JPEG")))
            assertEquals("png", stagedExtension(nameToStaged.getValue("x.PnG")))
            assertEquals("img", stagedExtension(nameToStaged.getValue("long.extension.here")))
            assertEquals("webp", stagedExtension(nameToStaged.getValue("z.webp")))
            assertTrue(handle.manifest.fileNames.all { Regex("\\d+\\.(jpg|jpeg|png|gif|bmp|webp|img)").matches(it) })
            assertTrue(handle.manifest.fileNames.none { ".." in it || "/" in it || "evil" in it })
        } finally {
            handle.close()
        }
    }

    private fun stagedExtension(fileName: String): String = fileName.substringAfterLast('.')

    @Test
    fun `clearAll removes orphan tmp dirs`() {
        val cache = ArchiveExtractionCache(newTempDir())
        val session = cache.beginWrite("orphan", "fp")
        session.addImageBytes("1.jpg", ByteArray(500) { 1 })
        assertTrue(session.tmpDir.exists())
        assertTrue(cache.cacheSizeBytesBlocking() > 0L)

        cache.clearAllBlocking()

        assertFalse(session.tmpDir.exists())
        assertEquals(0L, cache.cacheSizeBytesBlocking())
    }

    @Test
    fun `manifest json round trips special characters and rejects corrupt manifests`() {
        val cache = ArchiveExtractionCache(newTempDir())
        val key = "k"
        val fp = "fp"
        val names = listOf(
            "quote\"name.jpg",
            "back\\slash.png",
            "日本語_01.jpg",
            "café_2.webp",
            "line\nbreak.jpg",
            "tab\tchar.png",
            "ctrl\u0001bell.jpg",
            "form\u000Cfeed.jpg",
        )
        val expectedSorted = names.sortedWith { a, b -> LocalChapterNameParser.naturalCompare(a, b) }
        val session = cache.beginWrite(key, fp)
        names.forEachIndexed { index, name ->
            assertTrue(session.addImageBytes(name, byteArrayOf(index.toByte())))
        }
        val h = session.promote()
        val dir = h.directory
        h.close()

        val reopened = assertNotNull(cache.openExisting(key, fp))
        try {
            assertEquals(expectedSorted, reopened.manifest.originalNames)
            assertEquals(expectedSorted.size, reopened.manifest.fileNames.size)
        } finally {
            reopened.close()
        }

        val manifestFile = File(dir, ArchiveExtractionCache.MANIFEST_FILE)
        val validJson = manifestFile.readText(Charsets.UTF_8)
        manifestFile.writeText("{\"originalNames\":[\"a\"],broken", Charsets.UTF_8)
        assertNull(cache.openExisting(key, fp))

        manifestFile.writeText(validJson, Charsets.UTF_8)
        assertNotNull(cache.openExisting(key, fp)).close()

        // Traversal paths inside manifest fileNames must never be honored.
        manifestFile.writeText(
            "{\"originalNames\":[\"a\"],\"fileNames\":[\"../escape.jpg\"],\"hasComicInfo\":false}",
            Charsets.UTF_8,
        )
        assertNull(cache.openExisting(key, fp))

        manifestFile.writeText(validJson, Charsets.UTF_8)
        val victim = assertNotNull(cache.openExisting(key, fp)).let {
            val f = it.pageFile(0)
            it.close()
            f!!
        }
        assertTrue(victim.delete())
        assertNull(cache.openExisting(key, fp), "slot missing a referenced page file must be treated as invalid")
    }

    @Test
    fun `cacheSizeBytes sums recursive files and slot keys separate fingerprints`() {
        val cache = ArchiveExtractionCache(newTempDir())
        assertEquals(0L, cache.cacheSizeBytesBlocking())
        assertEquals(ArchiveExtractionCache.DEFAULT_MAX_BYTES, 512L * 1024L * 1024L)
        val key1 = ArchiveExtractionCache.slotKeyFor("k", "fp1")
        assertEquals(24, key1.length)
        assertTrue(key1.all { it in "0123456789abcdef" })
        assertEquals(key1, ArchiveExtractionCache.slotKeyFor("k", "fp1"))
        assertTrue(key1 != ArchiveExtractionCache.slotKeyFor("k", "fp2"))

        val s1 = cache.beginWrite("k", "fp1")
        s1.addImageBytes("1.jpg", ByteArray(1000) { 3 })
        val h1 = s1.promote()
        assertEquals(1, h1.pageCount)
        h1.close()

        val expectedBytes = cache.rootDir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
        assertEquals(expectedBytes, cache.cacheSizeBytesBlocking())

        assertFailsWith<Exception> { s1.promote() }

        // Same key with a new fingerprint is a distinct slot and does not disturb fp1.
        val s2 = cache.beginWrite("k", "fp2")
        s2.addImageBytes("1.jpg", ByteArray(500) { 5 })
        s2.addImageBytes("2.jpg", ByteArray(500) { 6 })
        s2.promote().close()

        assertNull(cache.openExisting("missing", "fp1"))
        assertEquals(1, assertNotNull(cache.openExisting("k", "fp1")).let { it.pageCount.also { _ -> it.close() } })
        assertEquals(2, assertNotNull(cache.openExisting("k", "fp2")).let { it.pageCount.also { _ -> it.close() } })
    }

    @Test
    fun `suspend clearAll and cacheSizeBytes dispatch on injected ioDispatcher`() = runTest {
        val root = newTempDir()
        val session = ArchiveExtractionCache(root).beginWrite("k", "fp")
        session.addImageBytes("1.jpg", ByteArray(64) { 1 })
        session.promote().close()

        var dispatches = 0
        val recording = object : CoroutineDispatcher() {
            override fun dispatch(context: CoroutineContext, block: Runnable) {
                dispatches++
                Dispatchers.IO.dispatch(context, block)
            }
        }
        val cache = ArchiveExtractionCache(root, ioDispatcher = recording)
        assertTrue(cache.cacheSizeBytes() > 0L)
        assertTrue(dispatches >= 1, "cacheSizeBytes must go through ioDispatcher")
        val beforeClear = dispatches
        cache.clearAll()
        assertTrue(dispatches > beforeClear, "clearAll must go through ioDispatcher")
        assertEquals(0L, cache.cacheSizeBytesBlocking())
    }

    @Test
    fun `concurrent open and prune never evicts a pinned slot`() = runTest {
        val root = newTempDir()
        val seed = ArchiveExtractionCache(root, maxBytes = Long.MAX_VALUE)
        val payload = ByteArray(4_000) { (it % 113).toByte() }
        val sA = seed.beginWrite("A", "fp")
        sA.addImageBytes("1.jpg", payload)
        val slotA = sA.promote().let { h -> h.close(); h.directory }
        val sB = seed.beginWrite("B", "fp")
        sB.addImageBytes("1.jpg", payload)
        sB.promote().close()

        val tinyBudget = ArchiveExtractionCache(root, maxBytes = 1L)
        val hA = assertNotNull(tinyBudget.openExisting("A", "fp"))
        val workers = (0 until 4).map {
            async(Dispatchers.IO) {
                repeat(50) {
                    val h = tinyBudget.openExisting("A", "fp") ?: return@async false
                    val bytes = h.pageFile(0)?.readBytes() ?: return@async false
                    if (!payload.contentEquals(bytes)) return@async false
                    h.close()
                    // Opening/closing unpinned slot B drives real pin 0->1->0 prune passes
                    // concurrently while hA keeps slot A continuously pinned.
                    tinyBudget.openExisting("B", "fp")?.close()
                }
                true
            }
        }
        try {
            assertTrue(workers.awaitAll().all { it })
            assertTrue(slotA.isDirectory)
            assertTrue(payload.contentEquals(hA.pageFile(0)!!.readBytes()))
        } finally {
            hA.close()
        }
    }
}

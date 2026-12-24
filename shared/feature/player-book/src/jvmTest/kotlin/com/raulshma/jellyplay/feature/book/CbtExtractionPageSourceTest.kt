package com.raulshma.jellyplay.feature.book

import java.awt.Color
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import javax.imageio.ImageIO
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import org.apache.commons.compress.archivers.tar.TarArchiveEntry
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream

class CbtExtractionPageSourceTest {

    private val tempDirs = mutableListOf<File>()

    @AfterTest
    fun tearDown() {
        tempDirs.forEach { it.deleteRecursively() }
        tempDirs.clear()
    }

    private fun newTempDir(prefix: String = "cbt-test"): File =
        Files.createTempDirectory(prefix).toFile().also { tempDirs.add(it) }

    private fun pngBytes(color: Int): ByteArray {
        val image = BufferedImage(8, 12, BufferedImage.TYPE_INT_RGB)
        image.setRGB(0, 0, color)
        for (x in 0 until 8) {
            for (y in 0 until 12) image.setRGB(x, y, color)
        }
        val out = ByteArrayOutputStream()
        ImageIO.write(image, "png", out)
        return out.toByteArray()
    }

    private fun writeTar(file: File, entries: List<Pair<String, ByteArray>>): File {
        TarArchiveOutputStream(file.outputStream().buffered()).use { tar ->
            for ((name, bytes) in entries) {
                val entry = TarArchiveEntry(name)
                entry.size = bytes.size.toLong()
                tar.putArchiveEntry(entry)
                if (bytes.isNotEmpty()) tar.write(bytes)
                tar.closeArchiveEntry()
            }
            tar.finish()
        }
        return file
    }

    @Test
    fun `cold extract sorts naturally flattens zip slip and serves pages and root ComicInfo`() = runTest {
        val workDir = newTempDir()
        val cacheDir = File(workDir, "cache").apply { mkdirs() }
        val archiveDir = File(workDir, "archives").apply { mkdirs() }
        val rootXml = "<ComicInfo><Series>CBT Series</Series></ComicInfo>".toByteArray()
        val nestedXml = "<ComicInfo><Series>Wrong</Series></ComicInfo>".toByteArray()

        val blue = pngBytes(Color.BLUE.rgb)
        val red = pngBytes(Color.RED.rgb)
        val green = pngBytes(Color.GREEN.rgb)
        val yellow = pngBytes(Color.YELLOW.rgb)

        val tarFile = writeTar(
            File(archiveDir, "vol.cbt"),
            listOf(
                "sub/ComicInfo.xml" to nestedXml,
                "z-last.jpg" to yellow,
                "nested/10.png" to green,
                "readme.txt" to "not an image".toByteArray(),
                "folder/" to ByteArray(0),
                "../evil.jpg" to blue,
                "nested/2.png" to red,
                "comicinfo.xml" to rootXml,
            ),
        )

        val cache = ArchiveExtractionCache(cacheDir)
        val source = assertNotNull(CbtExtractionPageSource.open(tarFile, cache))
        val expectedNames = listOf("../evil.jpg", "nested/2.png", "nested/10.png", "z-last.jpg")

        assertEquals(4, source.pageCount)
        assertEquals(expectedNames, source.pageEntryNames)
        assertTrue(blue.contentEquals(source.readBytes(0)))
        assertTrue(red.contentEquals(source.readBytes(1)))
        assertTrue(green.contentEquals(source.readBytes(2)))
        assertTrue(yellow.contentEquals(source.readBytes(3)))
        assertTrue(rootXml.contentEquals(source.readComicInfoXml()))

        // Zip-slip & nested names never touch filesystem paths: flat numbered files only.
        val slotDirs = cacheDir.listFiles()!!.filter { it.isDirectory }
        assertEquals(1, slotDirs.size)
        val slotFiles = slotDirs.single().listFiles()!!
        assertTrue(slotFiles.none { it.isDirectory }, "extracted slot must be flat")
        assertEquals(
            setOf("00000.jpg", "00001.png", "00002.png", "00003.jpg", "comicinfo.xml", "manifest.json", ".complete"),
            slotFiles.map { it.name }.toSet(),
        )
        assertEquals(listOf(tarFile.name), archiveDir.list()!!.toList(), "no traversal files next to archive")
        assertEquals(listOf("archives", "cache"), workDir.list()!!.sorted())

        val doc = assertNotNull(ComicArchiveDocument.openSource(source))
        try {
            assertEquals(4, doc.pageCount)
            assertEquals(expectedNames, doc.pageEntryNames)
            assertNotNull(doc.renderPage(1, 200))
            assertNotNull(doc.renderPage(0, 200))
        } finally {
            doc.close()
        }
    }

    @Test
    fun `warm open never invokes openStream again and survives source deletion`() {
        val dir = newTempDir()
        val bytesOut = ByteArrayOutputStream()
        TarArchiveOutputStream(bytesOut).use { tar ->
            for ((name, bytes) in listOf("2.jpg" to byteArrayOf(2, 2), "10.jpg" to byteArrayOf(10, 10))) {
                val e = TarArchiveEntry(name)
                e.size = bytes.size.toLong()
                tar.putArchiveEntry(e)
                tar.write(bytes)
                tar.closeArchiveEntry()
            }
            tar.finish()
        }
        val tarBytes = bytesOut.toByteArray()
        val cache = ArchiveExtractionCache(File(dir, "extract"))

        var streamOpens = 0
        val first = assertNotNull(
            CbtExtractionPageSource.open(
                openStream = { streamOpens++; ByteArrayInputStream(tarBytes) },
                cacheKey = "content://doc/cbt-1",
                fingerprint = "100:200",
                extractionCache = cache,
            ),
        )
        first.close()
        assertEquals(1, streamOpens)

        val second = assertNotNull(
            CbtExtractionPageSource.open(
                openStream = { streamOpens++; ByteArrayInputStream(tarBytes) },
                cacheKey = "content://doc/cbt-1",
                fingerprint = "100:200",
                extractionCache = cache,
            ),
        )
        try {
            assertEquals(listOf("2.jpg", "10.jpg"), second.pageEntryNames)
            assertEquals(listOf(10, 10).map(Int::toByte), second.readBytes(1)!!.toList())
        } finally {
            second.close()
        }
        assertEquals(1, streamOpens, "warm open must reuse promoted slot without reopening the stream")
    }

    @Test
    fun `cold inspect writes zero disk files and warm inspect reuses slot`() {
        val dir = newTempDir()
        val p0 = byteArrayOf(0, 1, 2, 3)
        val p1 = byteArrayOf(9, 8, 7)
        val rootXml = "<ComicInfo><Title>Cover</Title></ComicInfo>".toByteArray()
        val tarFile = writeTar(
            File(dir, "book.cbt"),
            listOf("10.jpg" to p1, "2.jpg" to p0, "ComicInfo.xml" to rootXml),
        )
        val cache = ArchiveExtractionCache(File(dir, "cache-root"))

        val coldMeta = assertNotNull(
            CbtExtractionPageSource.inspectStream(
                openStream = { tarFile.inputStream() },
                cacheKey = tarFile.absolutePath,
                fingerprint = extractionFileFingerprint(tarFile),
                extractionCache = cache,
            ),
        )
        assertEquals(2, coldMeta.pageCount)
        assertTrue(p0.contentEquals(coldMeta.firstPageBytes))
        assertTrue(rootXml.contentEquals(coldMeta.comicInfoXml))
        assertEquals(0L, cache.cacheSizeBytesBlocking(), "cold inspect must not write anything to disk")
        assertFalseOrAbsent(cache.rootDir)

        val opened = assertNotNull(CbtExtractionPageSource.open(tarFile, cache))
        assertEquals(2, opened.pageCount)
        assertEquals(listOf("2.jpg", "10.jpg"), opened.pageEntryNames)
        opened.close()

        var streamOpens = 0
        val warmMeta = assertNotNull(
            CbtExtractionPageSource.inspectStream(
                openStream = { streamOpens++; tarFile.inputStream() },
                cacheKey = tarFile.absolutePath,
                fingerprint = extractionFileFingerprint(tarFile),
                extractionCache = cache,
            ),
        )
        assertEquals(2, warmMeta.pageCount)
        assertTrue(p0.contentEquals(warmMeta.firstPageBytes))
        assertEquals(0, streamOpens, "warm inspect must read from cache without touching archive stream")

        // Inspect with no cache instance also works purely in memory.
        val noCacheMeta = assertNotNull(CbtExtractionPageSource.inspectStream(openStream = { tarFile.inputStream() }))
        assertEquals(2, noCacheMeta.pageCount)
        assertTrue(p0.contentEquals(noCacheMeta.firstPageBytes))
    }

    private fun assertFalseOrAbsent(root: File) {
        val entries = root.listFiles().orEmpty()
        assertEquals(0, entries.size, "extraction cache root must have no slot or .tmp dirs after cold inspect")
    }

    @Test
    fun `corrupt truncated and imageless tars return null and leave no staging dirs`() {
        val dir = newTempDir()
        val cache = ArchiveExtractionCache(File(dir, "cache"))

        // 1. Garbage header (checksum mismatch).
        val garbage = File(dir, "garbage.cbt").apply { writeBytes(ByteArray(2048) { 0x55 }) }
        assertNull(CbtExtractionPageSource.open(garbage, cache))
        assertEquals(0L, cache.cacheSizeBytesBlocking())

        // 2. Valid header + large first image truncated mid-data.
        val fullTar = writeTar(
            File(dir, "full.cbt"),
            listOf("1.jpg" to ByteArray(100_000) { 7 }, "2.jpg" to ByteArray(100_000) { 8 }),
        )
        val truncated = File(dir, "truncated.cbt").apply {
            writeBytes(fullTar.readBytes().copyOf(700))
        }
        assertNull(CbtExtractionPageSource.open(truncated, cache))
        assertNull(CbtExtractionPageSource.inspectStream(openStream = { truncated.inputStream() }))
        assertEquals(0L, cache.cacheSizeBytesBlocking())

        // 3. Valid tar with no image entries.
        val imageless = writeTar(File(dir, "text.cbt"), listOf("notes.txt" to "hello".toByteArray()))
        assertNull(CbtExtractionPageSource.open(imageless, cache))
        assertNull(CbtExtractionPageSource.inspectStream(openStream = { imageless.inputStream() }))
        assertEquals(0L, cache.cacheSizeBytesBlocking())

        assertTrue(cache.rootDir.listFiles().orEmpty().none { it.name.endsWith(".tmp") })
        assertEquals(0, cache.rootDir.listFiles().orEmpty().size)
    }

    @Test
    fun `openFileZeroCopy opens cbt and tar extensions and comic features source contract`() = runTest {
        val dir = newTempDir()
        val cache = ArchiveExtractionCache(File(dir, "extract"))
        val entries = listOf(
            "p10.png" to pngBytes(Color.MAGENTA.rgb),
            "p2.png" to pngBytes(Color.CYAN.rgb),
        )
        val cbt = writeTar(File(dir, "comic.cbt"), entries)
        val tar = writeTar(File(dir, "comic.tar"), entries)

        for (file in listOf(cbt, tar)) {
            val doc = assertNotNull(ComicArchiveDocument.openFileZeroCopy(file = file, extractionCache = cache))
            try {
                assertEquals(2, doc.pageCount)
                assertEquals(listOf("p2.png", "p10.png"), doc.pageEntryNames)
                assertNotNull(doc.renderPage(0, 128))
            } finally {
                doc.close()
            }
        }

        // Without an extraction cache a raw .cbt/.tar falls through and returns null cleanly.
        assertNull(ComicArchiveDocument.openFileZeroCopy(file = cbt, extractionCache = null))
    }
}

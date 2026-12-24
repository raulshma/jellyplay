package com.raulshma.jellyplay.feature.book

import java.awt.Color
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.channels.SeekableByteChannel
import java.nio.file.Files
import java.nio.file.StandardOpenOption
import javax.imageio.ImageIO
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import org.apache.commons.compress.archivers.sevenz.SevenZArchiveEntry
import org.apache.commons.compress.archivers.sevenz.SevenZMethod
import org.apache.commons.compress.archivers.sevenz.SevenZOutputFile

class Cb7ExtractionPageSourceTest {

    private val tempDirs = mutableListOf<File>()

    @AfterTest
    fun tearDown() {
        tempDirs.forEach { it.deleteRecursively() }
        tempDirs.clear()
    }

    private fun newTempDir(prefix: String = "cb7-test"): File =
        Files.createTempDirectory(prefix).toFile().also { tempDirs.add(it) }

    private fun pngBytes(color: Int): ByteArray {
        val image = BufferedImage(10, 14, BufferedImage.TYPE_INT_RGB)
        for (x in 0 until 10) {
            for (y in 0 until 14) image.setRGB(x, y, color)
        }
        val out = ByteArrayOutputStream()
        ImageIO.write(image, "png", out)
        return out.toByteArray()
    }

    private fun writeSevenZ(
        file: File,
        entries: List<Pair<String, ByteArray>>,
        password: CharArray? = null,
    ): File {
        val out = if (password != null) SevenZOutputFile(file, password) else SevenZOutputFile(file)
        out.use { sz ->
            // AES256SHA256 with setContentCompression drops AES256Options; password ctor
            // already wraps LZMA2 entries in AES256SHA256 with proper options.
            sz.setContentCompression(SevenZMethod.LZMA2)
            for ((name, bytes) in entries) {
                val entry = SevenZArchiveEntry()
                entry.name = name
                entry.size = bytes.size.toLong()
                sz.putArchiveEntry(entry)
                if (bytes.isNotEmpty()) sz.write(bytes)
                sz.closeArchiveEntry()
            }
            sz.finish()
        }
        return file
    }

    private class TrackingChannel(private val delegate: SeekableByteChannel) : SeekableByteChannel by delegate {
        var closeCalls = 0
            private set

        override fun close() {
            closeCalls++
            delegate.close()
        }

        override fun isOpen(): Boolean = delegate.isOpen()
    }

    @Test
    fun `hasSevenZMagic matches exact six byte signature`() {
        val magic = byteArrayOf(0x37, 0x7A, 0xBC.toByte(), 0xAF.toByte(), 0x27, 0x1C)
        assertTrue(Cb7ExtractionPageSource.hasSevenZMagic(magic))
        assertTrue(Cb7ExtractionPageSource.hasSevenZMagic(magic + byteArrayOf(9, 9), length = 6))
        assertFalse(Cb7ExtractionPageSource.hasSevenZMagic(magic, length = 5))
        assertFalse(Cb7ExtractionPageSource.hasSevenZMagic(byteArrayOf(0x50, 0x4B, 3, 4)))
    }

    @Test
    fun `solid multi entry extraction streams entries once decodes all pages and closes channel`() {
        val dir = newTempDir()
        val cache = ArchiveExtractionCache(File(dir, "extract"))
        val rootXml = "<ComicInfo><Series>Solid</Series></ComicInfo>".toByteArray()
        val nestedXml = "<ComicInfo><Series>Nested</Series></ComicInfo>".toByteArray()

        // Many patterned entries inside one LZMA2 solid block + large non-image entries skipped mid-block.
        val imagePayloads = linkedMapOf(
            "ch/2.jpg" to pngBytes(Color.RED.rgb),
            "ch/10.jpg" to pngBytes(Color.GREEN.rgb),
            "ch/11.jpg" to pngBytes(Color.BLUE.rgb),
            "top.png" to pngBytes(Color.YELLOW.rgb),
            "a-first.jpg" to pngBytes(Color.CYAN.rgb),
        )
        val entries = mutableListOf<Pair<String, ByteArray>>()
        entries += "sub/ComicInfo.xml" to nestedXml
        entries += "notes/skip-large.bin" to ByteArray(120_000) { (it % 13).toByte() }
        for ((name, bytes) in imagePayloads) {
            entries += name to bytes
            entries += "skip-$name.txt" to ByteArray(30_000) { (it % 7).toByte() }
        }
        entries += "ComicInfo.xml" to rootXml
        val cb7 = writeSevenZ(File(dir, "solid.cb7"), entries)

        var channelsOpened = 0
        var lastChannel: TrackingChannel? = null
        val openChannel: () -> SeekableByteChannel = {
            channelsOpened++
            TrackingChannel(Files.newByteChannel(cb7.toPath(), StandardOpenOption.READ)).also { lastChannel = it }
        }

        val source = assertNotNull(
            Cb7ExtractionPageSource.open(
                openChannel = openChannel,
                cacheKey = cb7.absolutePath,
                fingerprint = extractionFileFingerprint(cb7),
                extractionCache = cache,
            ),
        )
        // Case-sensitive natural sort: 'a' (97), 'c' (99), 't' (116).
        val expectedNames = listOf("a-first.jpg", "ch/2.jpg", "ch/10.jpg", "ch/11.jpg", "top.png")
        assertEquals(expectedNames, source.pageEntryNames)
        assertEquals(expectedNames.size, source.pageCount)
        assertTrue(pngBytes(Color.CYAN.rgb).contentEquals(source.readBytes(0)))
        assertTrue(imagePayloads.getValue("ch/2.jpg").contentEquals(source.readBytes(1)))
        assertTrue(imagePayloads.getValue("ch/10.jpg").contentEquals(source.readBytes(2)))
        assertTrue(imagePayloads.getValue("ch/11.jpg").contentEquals(source.readBytes(3)))
        assertTrue(imagePayloads.getValue("top.png").contentEquals(source.readBytes(4)))
        assertTrue(rootXml.contentEquals(source.readComicInfoXml()))

        assertEquals(1, channelsOpened, "extraction must open the channel at most once")
        assertFalse(lastChannel!!.isOpen(), "channel must be closed immediately after extraction")

        // Page reads continue after the source archive is gone (all pages served from disk).
        val fingerprint = extractionFileFingerprint(cb7)
        assertTrue(cb7.delete())
        assertTrue(imagePayloads.getValue("ch/10.jpg").contentEquals(source.readBytes(2)))
        source.close()

        // Warm open: source file is deleted — warm cache hit still succeeds without opening a channel.
        val warm = assertNotNull(
            Cb7ExtractionPageSource.open(
                openChannel = { error("warm open must not open channel") },
                cacheKey = cb7.absolutePath,
                fingerprint = fingerprint,
                extractionCache = cache,
            ),
        )
        assertEquals(expectedNames, warm.pageEntryNames)
        assertTrue(imagePayloads.getValue("ch/10.jpg").contentEquals(warm.readBytes(2)))
        warm.close()
    }

    @Test
    fun `warm open never invokes openChannel`() {
        val dir = newTempDir()
        val cache = ArchiveExtractionCache(File(dir, "extract"))
        val cb7 = writeSevenZ(
            File(dir, "warm.cb7"),
            listOf("2.jpg" to byteArrayOf(2), "10.jpg" to byteArrayOf(10)),
        )
        var opens = 0
        val first = assertNotNull(
            Cb7ExtractionPageSource.open(
                openChannel = {
                    opens++
                    Files.newByteChannel(cb7.toPath(), StandardOpenOption.READ)
                },
                cacheKey = "content://doc/cb7",
                fingerprint = "fp-1",
                extractionCache = cache,
            ),
        )
        assertEquals(listOf("2.jpg", "10.jpg"), first.pageEntryNames)
        first.close()
        assertEquals(1, opens)

        val second = assertNotNull(
            Cb7ExtractionPageSource.open(
                openChannel = { opens++; null },
                cacheKey = "content://doc/cb7",
                fingerprint = "fp-1",
                extractionCache = cache,
            ),
        )
        second.close()
        assertEquals(1, opens, "warm open must not invoke openChannel")
    }

    @Test
    fun `cold inspect returns metadata with zero disk writes and channel closed`() {
        val dir = newTempDir()
        val cache = ArchiveExtractionCache(File(dir, "extract-cache"))
        val p0 = byteArrayOf(4, 5, 6)
        val p1 = byteArrayOf(1, 2, 3)
        val rootXml = "<ComicInfo><Series>Peek</Series></ComicInfo>".toByteArray()
        val cb7 = writeSevenZ(
            File(dir, "peek.cb7"),
            listOf("10.jpg" to p1, "2.jpg" to p0, "sub/ComicInfo.xml" to "bad".toByteArray(), "ComicInfo.xml" to rootXml),
        )

        var tracked: TrackingChannel? = null
        val meta = assertNotNull(
            Cb7ExtractionPageSource.inspect(
                openChannel = {
                    TrackingChannel(Files.newByteChannel(cb7.toPath(), StandardOpenOption.READ)).also { tracked = it }
                },
                cacheKey = cb7.absolutePath,
                fingerprint = extractionFileFingerprint(cb7),
                extractionCache = cache,
            ),
        )
        assertEquals(2, meta.pageCount)
        assertTrue(p0.contentEquals(meta.firstPageBytes))
        assertTrue(rootXml.contentEquals(meta.comicInfoXml))
        assertFalse(tracked!!.isOpen(), "inspect must close the channel")
        assertEquals(0L, cache.cacheSizeBytesBlocking(), "cold inspect must not extract anything to disk")

        val noCache = assertNotNull(Cb7ExtractionPageSource.inspect(openChannel = { Files.newByteChannel(cb7.toPath(), StandardOpenOption.READ) }))
        assertEquals(2, noCache.pageCount)
        assertTrue(p0.contentEquals(noCache.firstPageBytes))
    }

    @Test
    fun `corrupt truncated and encrypted 7z return null close channels and leave no tmp dirs`() {
        val dir = newTempDir()
        val cache = ArchiveExtractionCache(File(dir, "extract"))

        // 1. Bad magic garbage.
        val garbage = File(dir, "garbage.cb7").apply { writeBytes(ByteArray(1024) { 0x33 }) }
        val garbageChannel = TrackingChannel(Files.newByteChannel(garbage.toPath(), StandardOpenOption.READ))
        assertNull(
            Cb7ExtractionPageSource.open(
                openChannel = { garbageChannel },
                cacheKey = "g",
                fingerprint = "fp",
                extractionCache = cache,
            ),
        )
        assertFalse(garbageChannel.isOpen())
        assertNull(Cb7ExtractionPageSource.inspect(openChannel = { Files.newByteChannel(garbage.toPath(), StandardOpenOption.READ) }))

        // 2. Valid 7z header + truncated body (partial solid block).
        val full = writeSevenZ(
            File(dir, "full.cb7"),
            listOf("1.jpg" to ByteArray(200_000) { (it % 251).toByte() }, "2.jpg" to ByteArray(200_000) { 3 }),
        )
        val truncated = File(dir, "truncated.cb7").apply {
            writeBytes(full.readBytes().copyOf(full.length().toInt() / 2))
        }
        val truncatedChannel = TrackingChannel(Files.newByteChannel(truncated.toPath(), StandardOpenOption.READ))
        assertNull(
            Cb7ExtractionPageSource.open(
                openChannel = { truncatedChannel },
                cacheKey = "t",
                fingerprint = "fp",
                extractionCache = cache,
            ),
        )
        assertFalse(truncatedChannel.isOpen(), "channel must be closed on failed extraction too")

        // 3. Password-protected AES-256 7z without password → clean null.
        val encrypted = writeSevenZ(
            File(dir, "locked.cb7"),
            listOf("1.jpg" to byteArrayOf(1, 2, 3), "2.jpg" to byteArrayOf(4, 5, 6)),
            password = "hunter2".toCharArray(),
        )
        assertNull(Cb7ExtractionPageSource.open(encrypted, cache))

        assertEquals(0L, cache.cacheSizeBytesBlocking(), "failed extractions must abort and delete staged files")
        assertEquals(0, cache.rootDir.listFiles().orEmpty().size)
    }

    @Test
    fun `openFileZeroCopy sniffs cb7 by extension and magic and rejects corrupt without throwing`() = runTest {
        val dir = newTempDir()
        val cache = ArchiveExtractionCache(File(dir, "cache"))
        val red = pngBytes(Color.RED.rgb)
        val blue = pngBytes(Color.BLUE.rgb)

        val cb7 = writeSevenZ(File(dir, "book.cb7"), listOf("10.png" to blue, "2.png" to red, "ComicInfo.xml" to "<ComicInfo/>".toByteArray()))
        val viaExt = assertNotNull(ComicArchiveDocument.openFileZeroCopy(file = cb7, extractionCache = cache))
        try {
            assertEquals(2, viaExt.pageCount)
            assertEquals(listOf("2.png", "10.png"), viaExt.pageEntryNames)
            assertNotNull(viaExt.renderPage(0, 100))
        } finally {
            viaExt.close()
        }

        // Magic sniffing when extension is generic (.7z or arbitrary).
        val sevenZExt = writeSevenZ(File(dir, "archive.7z"), listOf("a.png" to red, "b.png" to blue))
        assertEquals(2, assertNotNull(ComicArchiveDocument.openFileZeroCopy(file = sevenZExt, extractionCache = cache)).let { d -> d.pageCount.also { d.close() } })

        val noExt = writeSevenZ(File(dir, "payload.bin"), listOf("a.png" to red))
        val magicDoc = assertNotNull(ComicArchiveDocument.openFileZeroCopy(file = noExt, extractionCache = cache))
        assertEquals(1, magicDoc.pageCount)
        magicDoc.close()

        val corrupt = File(dir, "broken.cb7").apply { writeBytes(byteArrayOf(0x37, 0x7A, 0xBC.toByte(), 0xAF.toByte(), 0x27, 0x1C, 0, 1, 2)) }
        assertNull(ComicArchiveDocument.openFileZeroCopy(file = corrupt, extractionCache = cache))
        assertTrue(cache.rootDir.listFiles().orEmpty().none { it.name.endsWith(".tmp") })
    }
}

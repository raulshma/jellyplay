package com.raulshma.jellyplay.feature.book

import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.File
import java.nio.channels.SeekableByteChannel
import java.nio.file.Files
import java.nio.file.StandardOpenOption
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import java.awt.Color
import java.awt.image.BufferedImage
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CbzChannelPageSourceTest {

    private fun buildArchive(entries: List<Pair<String, ByteArray>>): File {
        val file = File.createTempFile("cbz-channel-test", ".cbz")
        file.deleteOnExit()
        ZipOutputStream(file.outputStream().buffered()).use { zip ->
            entries.forEach { (name, bytes) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(bytes)
                zip.closeEntry()
            }
        }
        return file
    }

    private fun pngBytes(width: Int, height: Int, color: Color): ByteArray {
        val image = BufferedImage(width, height, BufferedImage.TYPE_INT_RGB)
        val g = image.createGraphics()
        try {
            g.color = color
            g.fillRect(0, 0, width, height)
        } finally {
            g.dispose()
        }
        val out = ByteArrayOutputStream()
        ImageIO.write(image, "png", out)
        return out.toByteArray()
    }

    @Test
    fun `mixed image extensions filter and sort naturally`() {
        val file = buildArchive(
            listOf(
                "10.jpg" to byteArrayOf(10),
                "cover.txt" to byteArrayOf(1),
                "2.jpg" to byteArrayOf(2),
                "META-INF/container.xml" to byteArrayOf(3),
                "artwork.WEBP" to byteArrayOf(4),
                "page1.PNG" to byteArrayOf(5),
                "b.gif" to byteArrayOf(6),
                "a.bmp" to byteArrayOf(7),
                "c.jpeg" to byteArrayOf(8),
            ),
        )
        val source = assertNotNull(CbzChannelPageSource.open(file))
        try {
            assertEquals(
                listOf("2.jpg", "10.jpg", "a.bmp", "artwork.WEBP", "b.gif", "c.jpeg", "page1.PNG"),
                source.pageEntryNames,
            )
            assertEquals(7, source.pageCount)
            assertEquals(listOf(2.toByte()), source.readBytes(0)?.toList())
        } finally {
            source.close()
        }
    }

    @Test
    fun `root ComicInfo xml matches case insensitively and ignores subfolder copies`() {
        val rootXml = "<ComicInfo><Series>Root Series</Series></ComicInfo>".toByteArray()
        val nestedXml = "<ComicInfo><Series>Nested</Series></ComicInfo>".toByteArray()
        val file = buildArchive(
            listOf(
                "sub/ComicInfo.xml" to nestedXml,
                "001.jpg" to byteArrayOf(1),
                "CoMiCnFo-X.xml" to byteArrayOf(9),
                "COMICINFO.XML" to rootXml,
            ),
        )
        val source = assertNotNull(CbzChannelPageSource.open(file))
        try {
            assertEquals(rootXml.toList(), source.readComicInfoXml()?.toList())
            assertEquals(1, source.pageCount)
        } finally {
            source.close()
        }
    }

    @Test
    fun `subfolder ComicInfo xml alone is not surfaced as root metadata`() {
        val file = buildArchive(
            listOf(
                "sub/ComicInfo.xml" to "<ComicInfo/>".toByteArray(),
                "1.jpg" to byteArrayOf(1),
            ),
        )
        val source = assertNotNull(CbzChannelPageSource.open(file))
        try {
            assertNull(source.readComicInfoXml())
        } finally {
            source.close()
        }
    }

    @Test
    fun `concurrent readBytes and openEntryStream never cross channel positions`() {
        val payloads = (0 until 16).map { index ->
            ByteArray(8 * 1024 + index * 37) { pos -> ((index * 31 + pos * 7) and 0xFF).toByte() }
        }
        val file = buildArchive(payloads.mapIndexed { i, bytes -> "${i.toString().padStart(2, '0')}.png" to bytes })
        val source = assertNotNull(CbzChannelPageSource.open(file))
        val pool = Executors.newFixedThreadPool(8)
        try {
            val tasks = (0 until 400).map { task ->
                Callable {
                    val index = (task * 7 + 3) % payloads.size
                    val direct = source.readBytes(index)
                    check(direct != null && direct.contentEquals(payloads[index])) {
                        "readBytes mismatch at page $index"
                    }
                    val streamBytes = source.openEntryStream(index)?.use { it.readBytes() }
                    check(streamBytes != null && streamBytes.contentEquals(payloads[index])) {
                        "openEntryStream mismatch at page $index"
                    }
                    true
                }
            }
            val results = pool.invokeAll(tasks)
            assertTrue(results.all { it.get() })
        } finally {
            pool.shutdownNow()
            source.close()
        }
    }

    @Test
    fun `corrupt archive returns null and closes channel and closeables`() {
        val file = File.createTempFile("cbz-corrupt-test", ".cbz")
        file.deleteOnExit()
        file.writeBytes(ByteArray(512) { 0x42 })
        val channel = Files.newByteChannel(file.toPath(), StandardOpenOption.READ)
        var closed = 0
        val tracker = Closeable { closed++ }

        val source = CbzChannelPageSource.open(channel, closeables = listOf(tracker))

        assertNull(source)
        assertFalse(channel.isOpen, "channel must be closed when archive open fails")
        assertEquals(1, closed, "extra closeable must be closed exactly once on failure")
        channel.close()
    }

    @Test
    fun `archive with no image entries returns null and closes channel`() {
        val file = buildArchive(
            listOf(
                "ComicInfo.xml" to "<ComicInfo/>".toByteArray(),
                "readme.txt" to byteArrayOf(1),
            ),
        )
        val channel = Files.newByteChannel(file.toPath(), StandardOpenOption.READ)
        val closeCalls = AtomicInteger(0)

        val source = CbzChannelPageSource.open(channel, closeables = listOf(Closeable { closeCalls.incrementAndGet() }))

        assertNull(source)
        assertFalse(channel.isOpen)
        assertEquals(1, closeCalls.get())
    }

    @Test
    fun `close is idempotent and closes zip channel and closeables once`() {
        val file = buildArchive(
            listOf(
                "ComicInfo.xml" to "<ComicInfo/>".toByteArray(),
                "1.jpg" to byteArrayOf(1, 2, 3),
            ),
        )
        val channel = Files.newByteChannel(file.toPath(), StandardOpenOption.READ)
        val closeCalls = AtomicInteger(0)
        val source = assertNotNull(
            CbzChannelPageSource.open(channel, closeables = listOf(Closeable { closeCalls.incrementAndGet() })),
        )

        source.close()
        source.close()

        assertFalse(channel.isOpen)
        assertEquals(1, closeCalls.get())
        assertNull(source.readBytes(0))
        assertNull(source.openEntryStream(0))
        assertNull(source.readHeaderBytes(0, 64))
        assertNull(source.readComicInfoXml())
    }

    @Test
    fun `readHeaderBytes returns only leading bytes without corrupting full reads`() {
        val full = ByteArray(100_000) { i -> (i and 0xFF).toByte() }
        val file = buildArchive(listOf("01.bin" to full))
        val channel = Files.newByteChannel(file.toPath(), StandardOpenOption.READ)
        val source = assertNotNull(CbzChannelPageSource.open(channel, imageExtensions = setOf("bin")))
        try {
            val header = assertNotNull(source.readHeaderBytes(0, 256))
            assertEquals(256, header.size)
            assertTrue(header.contentEquals(full.copyOf(256)))

            val reread = assertNotNull(source.readBytes(0))
            assertTrue(reread.contentEquals(full))
        } finally {
            source.close()
        }
    }

    @Test
    fun `openFileZeroCopy opens real cbz pages and falls back cleanly on non zip`() {
        val page0 = pngBytes(20, 30, Color.RED)
        val page1 = pngBytes(30, 20, Color.BLUE)
        val cbz = buildArchive(listOf("p10.png" to page1, "p2.png" to page0))
        val doc = assertNotNull(ComicArchiveDocument.openFileZeroCopy(cbz))
        try {
            assertEquals(2, doc.pageCount)
            assertEquals(listOf("p2.png", "p10.png"), doc.pageEntryNames)
            val bitmap = kotlinx.coroutines.runBlocking { doc.renderPage(0, 100) }
            assertNotNull(bitmap, "page 0 must decode its PNG bytes through the comic pipeline")
        } finally {
            doc.close()
        }

        val garbage = File.createTempFile("cbz-not-archive", ".cbz")
        garbage.deleteOnExit()
        garbage.writeBytes("not an archive".toByteArray())
        assertNull(ComicArchiveDocument.openFileZeroCopy(garbage))
        val failingChannel = SeekableByteChannelStub()
        assertNull(CbzChannelPageSource.open(failingChannel))
        assertFalse(failingChannel.isOpen())
    }

    private class SeekableByteChannelStub : SeekableByteChannel {
        private var open = true
        override fun read(dst: java.nio.ByteBuffer): Int = throw java.io.IOException("boom")
        override fun write(src: java.nio.ByteBuffer): Int = 0
        override fun position(): Long = 0L
        override fun position(newPosition: Long): SeekableByteChannel = this
        override fun size(): Long = 128L
        override fun truncate(newSize: Long): SeekableByteChannel = this
        override fun isOpen(): Boolean = open
        override fun close() {
            open = false
        }
    }
}

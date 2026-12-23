package com.raulshma.jellyplay.feature.book

import java.awt.Color
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking

class DesktopPageRegionDecoderTest {

    private fun encodeImage(w: Int, h: Int, format: String, paint: (BufferedImage) -> Unit = {}): ByteArray {
        val bi = BufferedImage(w, h, BufferedImage.TYPE_INT_RGB)
        val g = bi.createGraphics()
        try {
            g.color = Color.DARK_GRAY
            g.fillRect(0, 0, w, h)
            g.color = Color.WHITE
            g.fillRect(0, 0, 20, h)
            g.fillRect(w - 20, 0, 20, h)
            g.fillRect(0, 0, w, 20)
            g.fillRect(0, h - 20, w, 20)
            paint(bi)
        } finally {
            g.dispose()
        }
        val out = ByteArrayOutputStream()
        ImageIO.write(bi, format, out)
        return out.toByteArray()
    }

    private fun buildZip(entries: List<Pair<String, ByteArray>>): File {
        val file = File.createTempFile("desktop-region", ".cbz")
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

    @Test
    fun `region decode matches sub-rect on png and jpeg and falls back on gif and bmp`() = runBlocking {
        val file = buildZip(
            listOf(
                "01.png" to encodeImage(800, 1200, "png"),
                "02.jpg" to encodeImage(800, 1200, "jpg"),
                "03.gif" to encodeImage(800, 1200, "gif"),
                "04.bmp" to encodeImage(800, 1200, "bmp"),
            ),
        )
        val doc = ComicArchiveDocument.openFileZeroCopy(file) ?: error("expected archive to open")
        try {
            val decoder = DesktopPageRegionDecoder(doc.pageSource, Dispatchers.IO)
            assertTrue(decoder.supportsRegionDecode(0))
            assertTrue(decoder.supportsRegionDecode(1))
            assertFalse(decoder.supportsRegionDecode(2))
            assertFalse(decoder.supportsRegionDecode(3))

            val srcRect = PageSrcRect(100, 200, 500, 800)
            for (page in 0..3) {
                val tile = decoder.decodeRegion(page, srcRect, sampleSize = 2)
                assertNotNull(tile, "page $page failed to decode region")
                val expectedRatio = srcRect.width.toDouble() / srcRect.height
                val actualRatio = tile.width.toDouble() / tile.height
                assertEquals(expectedRatio, actualRatio, 0.08, "page $page aspect mismatch")
            }

            val bounded = decoder.decodeFullBounded(0, maxEdge = 400)
            assertNotNull(bounded)
            assertTrue(maxOf(bounded.width, bounded.height) <= 400)

            val argb = decoder.decodeSampledArgb(0, maxEdge = 320)
            assertNotNull(argb)
            val (pixels, dims) = argb
            assertEquals(dims.first * dims.second, pixels.size)
            val crop = BorderCropScanner.detect(argb, intrinsicWidth = 800, intrinsicHeight = 1200)
            assertNotNull(crop)
            assertTrue(crop.left in 15..25, "unexpected crop.left ${crop.left}")
            assertTrue(crop.right in 775..785, "unexpected crop.right ${crop.right}")

            assertNull(decoder.decodeRegion(99, srcRect, 1))
        } finally {
            doc.close()
        }
    }

    @Test
    fun `full bounded never exceeds requested cap`() = runBlocking {
        val file = buildZip(listOf("wide.jpg" to encodeImage(3000, 1500, "jpg")))
        val doc = ComicArchiveDocument.openFileZeroCopy(file) ?: error("expected archive")
        try {
            val decoder = DesktopPageRegionDecoder(doc.pageSource)
            val bmp = decoder.decodeFullBounded(0, maxEdge = 4095)
            assertNotNull(bmp)
            assertEquals(3000, bmp.width)
            val small = decoder.decodeFullBounded(0, maxEdge = 600)
            assertNotNull(small)
            assertTrue(maxOf(small.width, small.height) <= 600)
        } finally {
            doc.close()
        }
    }
}

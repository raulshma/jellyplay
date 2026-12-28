package com.raulshma.jellyplay.feature.book

import android.app.Application
import android.graphics.Bitmap
import androidx.test.core.app.ApplicationProvider
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.runBlocking
import okio.Path.Companion.toPath
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AndroidPageRegionDecoderTest {

    private fun encodePng(w: Int, h: Int, bordered: Boolean = false): ByteArray {
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(0xFF303030.toInt())
        if (bordered) {
            val canvas = android.graphics.Canvas(bmp)
            val paint = android.graphics.Paint().apply { color = 0xFFFFFFFF.toInt() }
            val m = (w * 0.1).toInt()
            canvas.drawRect(0f, 0f, w.toFloat(), m.toFloat(), paint)
            canvas.drawRect(0f, (h - m).toFloat(), w.toFloat(), h.toFloat(), paint)
            canvas.drawRect(0f, 0f, m.toFloat(), h.toFloat(), paint)
            canvas.drawRect((w - m).toFloat(), 0f, w.toFloat(), h.toFloat(), paint)
        } else {
            val canvas = android.graphics.Canvas(bmp)
            val paint = android.graphics.Paint().apply { color = 0xFFFF0000.toInt() }
            canvas.drawRect(0f, 0f, (w / 2).toFloat(), h.toFloat(), paint)
            paint.color = 0xFF0000FF.toInt()
            canvas.drawRect((w / 2).toFloat(), 0f, w.toFloat(), h.toFloat(), paint)
        }
        val out = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
        bmp.recycle()
        return out.toByteArray()
    }

    private fun buildZip(context: android.content.Context, entries: List<Pair<String, ByteArray>>): File {
        val file = File(context.cacheDir, "android-region-${System.nanoTime()}.cbz")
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
    fun `regionOptions requests HARDWARE config and sampleSize`() {
        val opts = AndroidPageRegionDecoder.regionOptions(2)
        assertEquals(Bitmap.Config.HARDWARE, opts.inPreferredConfig)
        assertEquals(2, opts.inSampleSize)
        assertEquals(1, AndroidPageRegionDecoder.regionOptions(0).inSampleSize)
    }

    @Test
    fun `region decode and non-region fallback return sub-rect bitmaps`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val png = encodePng(800, 1200)
        val file = buildZip(
            context,
            listOf(
                "01.png" to png,
                "02.gif" to png,
            ),
        )
        val doc = ComicArchiveDocument.open(file.absolutePath.toPath())
            ?: error("archive should open")
        try {
            val decoder = AndroidPageRegionDecoder(doc.pageSource, Dispatchers.IO)
            assertTrue(decoder.supportsRegionDecode(0))
            assertFalse(decoder.supportsRegionDecode(1))

            val srcRect = PageSrcRect(100, 200, 500, 800)
            val regionTile = decoder.decodeRegion(0, srcRect, sampleSize = 2)
            assertNotNull(regionTile)
            assertEquals(200, regionTile.width)
            assertEquals(300, regionTile.height)

            val gifFallback = decoder.decodeRegion(1, srcRect, sampleSize = 2)
            assertNotNull(gifFallback)
            assertEquals(400, gifFallback.width)
            assertEquals(600, gifFallback.height)
            // GIF extension never opens a BitmapRegionDecoder at all.
            assertEquals(1, decoder.decoderOpenAttempts)

            val bounded = decoder.decodeFullBounded(0, maxEdge = 400)
            assertNotNull(bounded)
            assertTrue(maxOf(bounded.width, bounded.height) <= 400)
        } finally {
            doc.close()
        }
    }

    @Test
    fun `decoder LRU evicts at the configured page cap and caches negative decoder results`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val png = encodePng(600, 900)
        val corruptPng = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 1, 2, 3, 4)
        val entries = (0 until 6).map { "p$it.png" to png } + ("zz_corrupt.png" to corruptPng)
        val file = buildZip(context, entries)
        val doc = ComicArchiveDocument.open(file.absolutePath.toPath())
            ?: error("archive should open")
        try {
            val decoder = AndroidPageRegionDecoder(doc.pageSource, Dispatchers.IO, maxCachedPages = 4)
            val rect = PageSrcRect(0, 0, 300, 450)
            for (page in 0 until 4) {
                decoder.decodeRegion(page, rect, 1)
            }
            assertEquals(4, decoder.decoderOpenAttempts)
            assertEquals(0, decoder.decoderEvictionCount)

            // 5th region decode evicts eldest open decoder (page 0).
            decoder.decodeRegion(4, rect, 1)
            assertEquals(5, decoder.decoderOpenAttempts)
            assertEquals(1, decoder.decoderEvictionCount)

            // Re-requesting evicted page 0 reopens its decoder (and evicts page 1).
            decoder.decodeRegion(0, rect, 1)
            assertEquals(6, decoder.decoderOpenAttempts)
            assertEquals(2, decoder.decoderEvictionCount)

            // Corrupt .png fails newInstance once and caches the negative result.
            assertNull(decoder.decodeRegion(6, rect, 1))
            assertNull(decoder.decodeRegion(6, rect, 1))
            assertEquals(7, decoder.decoderOpenAttempts)
        } finally {
            doc.close()
        }
    }

    @Test
    fun `decodeSampledArgb returns software pixels safe for BorderCropScanner`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val file = buildZip(context, listOf("bordered.png" to encodePng(400, 600, bordered = true)))
        val doc = ComicArchiveDocument.open(file.absolutePath.toPath())
            ?: error("archive should open")
        try {
            val decoder = AndroidPageRegionDecoder(doc.pageSource, Dispatchers.IO)
            val sampled = decoder.decodeSampledArgb(0, maxEdge = 200)
            assertNotNull(sampled)
            assertEquals(sampled.second.first * sampled.second.second, sampled.first.size)
            val crop = BorderCropScanner.detect(sampled, intrinsicWidth = 400, intrinsicHeight = 600)
            assertNotNull(crop)
            assertTrue(crop.left in 34..46, "unexpected crop.left ${crop.left}")
            assertTrue(crop.right in 354..366, "unexpected crop.right ${crop.right}")
            assertTrue(crop.top in 34..46, "unexpected crop.top ${crop.top}")
            assertTrue(crop.bottom in 554..566, "unexpected crop.bottom ${crop.bottom}")
        } finally {
            doc.close()
        }
    }

    @Test
    fun `decodeRegion clamps tall sampleSize and handles concurrent multi-page reads safely`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val tallPng = encodePng(200, 4800)
        val normalPng = encodePng(400, 600)
        val file = buildZip(
            context,
            (0 until 6).map { i -> if (i == 0) "p0.png" to tallPng else "p$i.png" to normalPng },
        )
        val doc = ComicArchiveDocument.open(file.absolutePath.toPath())
            ?: error("archive should open")
        try {
            val decoder = AndroidPageRegionDecoder(doc.pageSource, Dispatchers.IO)
            val fullTall = decoder.decodeRegion(0, PageSrcRect(0, 0, 200, 4800), sampleSize = 1)
            assertNotNull(fullTall)
            assertTrue(fullTall.height <= 4095, "decoded height ${fullTall.height} exceeded safe edge cap")

            val results = coroutineScope {
                (0 until 6).map { page ->
                    async(Dispatchers.IO) {
                        val h = if (page == 0) 4800 else 600
                        decoder.decodeRegion(page, PageSrcRect(0, 0, 200, h), sampleSize = 1)
                    }
                }.map { it.await() }
            }
            assertTrue(results.all { it != null }, "concurrent decodes across evicted LRU pages must succeed")
            decoder.close()
        } finally {
            doc.close()
        }
    }
}

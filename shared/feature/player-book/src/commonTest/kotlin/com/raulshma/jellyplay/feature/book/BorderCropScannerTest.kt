package com.raulshma.jellyplay.feature.book

import com.raulshma.jellyplay.core.model.LocalPageMetrics
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BorderCropScannerTest {

    private val white = 0xFFFFFFFF.toInt()
    private val black = 0xFF000000.toInt()
    private val gray = 0xFF808080.toInt()

    private fun canvas(w: Int, h: Int, fill: Int): IntArray = IntArray(w * h) { fill }

    private fun fillRect(
        pixels: IntArray,
        w: Int,
        h: Int,
        x0: Int,
        y0: Int,
        x1: Int,
        y1: Int,
        color: Int,
    ) {
        for (y in y0 until y1) {
            for (x in x0 until x1) {
                if (x in 0 until w && y in 0 until h) pixels[y * w + x] = color
            }
        }
    }

    @Test
    fun `detects white border and scales to intrinsic dimensions`() {
        val w = 200
        val h = 300
        val pixels = canvas(w, h, white)
        fillRect(pixels, w, h, 40, 60, 160, 240, gray)
        val rect = BorderCropScanner.detect(pixels, w, h, 2000, 3000)
        assertEquals(BorderCropRect(400, 600, 1600, 2400), rect)
        assertEquals(1200, rect!!.width)
        assertEquals(1800, rect.height)
    }

    @Test
    fun `detects black border`() {
        val w = 200
        val h = 300
        val pixels = canvas(w, h, black)
        fillRect(pixels, w, h, 20, 30, 180, 270, gray)
        val rect = BorderCropScanner.detect(pixels, w, h, 2000, 3000)
        assertEquals(BorderCropRect(200, 300, 1800, 2700), rect)
    }

    @Test
    fun `caps crop at 30 percent per edge and never collapses tiny content`() {
        val w = 100
        val h = 100
        val pixels = canvas(w, h, white)
        fillRect(pixels, w, h, 80, 80, 90, 90, black)
        val rect = BorderCropScanner.detect(pixels, w, h, 1000, 1000)
        assertEquals(BorderCropRect(300, 300, 900, 900), rect)
        assertTrue(rect!!.width >= 400)
        assertTrue(rect.height >= 400)
    }

    @Test
    fun `uniform blank pages never crop`() {
        assertNull(BorderCropScanner.detect(canvas(100, 150, white), 100, 150, 800, 1200))
        assertNull(BorderCropScanner.detect(canvas(100, 150, black), 100, 150, 800, 1200))
    }

    @Test
    fun `non-border colored background never crops`() {
        val pixels = canvas(100, 100, gray)
        fillRect(pixels, 100, 100, 30, 30, 70, 70, white)
        assertNull(BorderCropScanner.detect(pixels, 100, 100, 800, 800))
    }

    @Test
    fun `full-bleed page with zero margins returns null`() {
        val pixels = canvas(100, 100, white)
        fillRect(pixels, 100, 100, 0, 0, 100, 100, black)
        assertNull(BorderCropScanner.detect(pixels, 100, 100, 800, 800))
    }

    @Test
    fun `degenerate sizes and undersized arrays return null`() {
        assertNull(BorderCropScanner.detect(IntArray(10), 10, 10, 100, 100))
        assertNull(BorderCropScanner.detect(canvas(10, 10, white), 0, 10, 100, 100))
        assertNull(BorderCropScanner.detect(canvas(10, 10, white), 10, 10, 0, 100))
    }

    @Test
    fun `Pair overload and LocalPageMetrics crop helpers agree`() {
        val w = 100
        val h = 100
        val pixels = canvas(w, h, white)
        fillRect(pixels, w, h, 10, 10, 90, 90, gray)
        val rect = BorderCropScanner.detect(Pair(pixels, Pair(w, h)), 1000, 1000)!!
        assertEquals(BorderCropRect(100, 100, 900, 900), rect)
        assertFalse(rect.isFullFrame(1000, 1000))

        val metrics = LocalPageMetrics(
            bookKey = "b",
            fingerprint = "f",
            pageIndex = 0,
            widthPx = 1000,
            heightPx = 1000,
            cropLeft = rect.left,
            cropTop = rect.top,
            cropRight = rect.right,
            cropBottom = rect.bottom,
        )
        assertEquals(rect, effectiveCropRectFor(metrics, autoCropBorders = true))
        assertEquals(BorderCropRect(0, 0, 1000, 1000), effectiveCropRectFor(metrics, autoCropBorders = false))

        val unscanned = metrics.copy(cropLeft = null, cropTop = null, cropRight = null, cropBottom = null)
        assertEquals(BorderCropRect(0, 0, 1000, 1000), effectiveCropRectFor(unscanned, autoCropBorders = true))
    }
}

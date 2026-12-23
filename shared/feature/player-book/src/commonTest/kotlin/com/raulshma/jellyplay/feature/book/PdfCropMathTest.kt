package com.raulshma.jellyplay.feature.book

import com.raulshma.jellyplay.core.model.LocalPageMetrics
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PdfCropMathTest {

    private fun metrics(
        w: Int = 400,
        h: Int = 800,
        l: Int? = 40,
        t: Int? = 80,
        r: Int? = 360,
        b: Int? = 720,
    ) = LocalPageMetrics(
        bookKey = "local:ch-1",
        fingerprint = "fp",
        pageIndex = 0,
        widthPx = w,
        heightPx = h,
        cropLeft = l,
        cropTop = t,
        cropRight = r,
        cropBottom = b,
    )

    @Test
    fun scalesReferenceCropProportionallyToBitmapPixels() {
        val crop = pdfCropInBitmap(metrics(), autoCropBorders = true, bitmapWidth = 800, bitmapHeight = 1600)
        assertEquals(BorderCropRect(80, 160, 720, 1440), crop)
    }

    @Test
    fun returnsNullWhenDisabledUnscannedOrFullFrame() {
        assertNull(pdfCropInBitmap(metrics(), autoCropBorders = false, bitmapWidth = 800, bitmapHeight = 1600))
        assertNull(
            pdfCropInBitmap(
                metrics(l = null, t = null, r = null, b = null),
                autoCropBorders = true,
                bitmapWidth = 800,
                bitmapHeight = 1600,
            ),
        )
        assertNull(
            pdfCropInBitmap(
                metrics(l = 0, t = 0, r = 400, b = 800),
                autoCropBorders = true,
                bitmapWidth = 800,
                bitmapHeight = 1600,
            ),
        )
    }

    @Test
    fun clampsOutOfRangeReferenceBoundsIntoBitmap() {
        val crop = pdfCropInBitmap(
            metrics(w = 400, h = 800, l = -20, t = 0, r = 500, b = 800),
            autoCropBorders = true,
            bitmapWidth = 200,
            bitmapHeight = 400,
        )
        // effectiveCropRect falls back to full frame when out of range -> null.
        assertNull(crop)
    }
}

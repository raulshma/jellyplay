package com.raulshma.jellyplay.feature.book

import com.raulshma.jellyplay.core.datastore.reader.ColorFilterPreset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ReaderColorFilterPolicyTest {

    private fun applyRgb(m: FloatArray, r: Float, g: Float, b: Float): Triple<Float, Float, Float> {
        val outR = m[0] * r + m[1] * g + m[2] * b + m[3] * 1f + m[4]
        val outG = m[5] * r + m[6] * g + m[7] * b + m[8] * 1f + m[9]
        val outB = m[10] * r + m[11] * g + m[12] * b + m[13] * 1f + m[14]
        return Triple(outR, outG, outB)
    }

    @Test
    fun `NONE with neutral warmth and contrast returns null for zero GPU cost`() {
        assertNull(ReaderColorFilterPolicy.colorMatrix(ColorFilterPreset.NONE, 0, 100))
        assertNull(ReaderColorFilterPolicy.matrixValues(ColorFilterPreset.NONE, 0, 100))
    }

    @Test
    fun `NONE with non-neutral warmth or contrast returns a matrix`() {
        assertNotNull(ReaderColorFilterPolicy.matrixValues(ColorFilterPreset.NONE, 40, 100))
        assertNotNull(ReaderColorFilterPolicy.matrixValues(ColorFilterPreset.NONE, 0, 120))
        assertNotNull(ReaderColorFilterPolicy.colorMatrix(ColorFilterPreset.NONE, 0, 120))
    }

    @Test
    fun `grayscale uses Rec709 luma weights equally on all RGB rows`() {
        val m = ReaderColorFilterPolicy.matrixValues(ColorFilterPreset.GRAYSCALE, 0, 100)!!
        assertEquals(0.2126f, m[0], 1e-4f)
        assertEquals(0.7152f, m[1], 1e-4f)
        assertEquals(0.0722f, m[2], 1e-4f)
        for (row in 0 until 3) {
            val sum = m[row * 5] + m[row * 5 + 1] + m[row * 5 + 2]
            assertEquals(1f, sum, 1e-4f)
            assertEquals(0f, m[row * 5 + 4], 1e-5f)
        }
        val (r, g, b) = applyRgb(m, 255f, 0f, 0f)
        assertEquals(r, g, 1e-3f)
        assertEquals(g, b, 1e-3f)
        assertEquals(54.213f, r, 0.1f)
    }

    @Test
    fun `invert maps black to white and white to black with alpha preserved`() {
        val m = ReaderColorFilterPolicy.matrixValues(ColorFilterPreset.INVERT, 0, 100)!!
        val (r0, g0, b0) = applyRgb(m, 0f, 0f, 0f)
        assertEquals(255f, r0, 1e-3f)
        assertEquals(255f, g0, 1e-3f)
        assertEquals(255f, b0, 1e-3f)
        val (r255, _, b255) = applyRgb(m, 255f, 255f, 255f)
        assertEquals(0f, r255, 1e-3f)
        assertEquals(0f, b255, 1e-3f)
        assertEquals(1f, m[18], 1e-5f)
    }

    @Test
    fun `sepia uses classic sepia coefficients`() {
        val m = ReaderColorFilterPolicy.matrixValues(ColorFilterPreset.SEPIA, 0, 100)!!
        assertEquals(0.393f, m[0], 1e-5f)
        assertEquals(0.769f, m[1], 1e-5f)
        assertEquals(0.189f, m[2], 1e-5f)
        assertEquals(0.349f, m[5], 1e-5f)
        assertEquals(0.272f, m[10], 1e-5f)
    }

    @Test
    fun `contrast pivots around 128`() {
        val m = ReaderColorFilterPolicy.matrixValues(ColorFilterPreset.NONE, 0, 150)!!
        val c = 1.5f
        val bias = -64f
        assertEquals(c, m[0], 1e-4f)
        assertEquals(bias, m[4], 1e-3f)
        assertEquals(bias, m[9], 1e-3f)
        assertEquals(bias, m[14], 1e-3f)
        val (rMid, _, _) = applyRgb(m, 128f, 128f, 128f)
        assertEquals(128f, rMid, 1e-2f)
    }

    @Test
    fun `warmth is multiplicative so pure black stays pure black`() {
        val m = ReaderColorFilterPolicy.matrixValues(ColorFilterPreset.NONE, 100, 100)!!
        val (r0, g0, b0) = applyRgb(m, 0f, 0f, 0f)
        assertEquals(0f, r0, 1e-5f)
        assertEquals(0f, g0, 1e-5f)
        assertEquals(0f, b0, 1e-5f)
        val (rW, gW, bW) = applyRgb(m, 255f, 255f, 255f)
        assertTrue(rW > gW)
        assertTrue(gW > bW)
        assertEquals(1f - 0.28f, m[12], 1e-4f)
    }

    @Test
    fun `custom preset applies warmth and contrast over identity base`() {
        val m = ReaderColorFilterPolicy.matrixValues(ColorFilterPreset.CUSTOM, 50, 120)
        assertNotNull(m)
        assertEquals(1.03f * 1.2f, m[0], 1e-3f)
        assertEquals(0.86f * 1.2f, m[12], 1e-4f)
        assertTrue(m[12] < m[0])
    }

    @Test
    fun `warmth and contrast clamp to store bands`() {
        val tooLow = ReaderColorFilterPolicy.matrixValues(ColorFilterPreset.NONE, -50, 10)!!
        val atMin = ReaderColorFilterPolicy.matrixValues(ColorFilterPreset.NONE, 0, 50)!!
        assertTrue(tooLow.contentEquals(atMin))
        val tooHigh = ReaderColorFilterPolicy.matrixValues(ColorFilterPreset.NONE, 999, 999)!!
        val atMax = ReaderColorFilterPolicy.matrixValues(ColorFilterPreset.NONE, 100, 150)!!
        assertTrue(tooHigh.contentEquals(atMax))
    }

    @Test
    fun `ColorMatrix values match matrixValues`() {
        val values = ReaderColorFilterPolicy.matrixValues(ColorFilterPreset.SEPIA, 25, 110)!!
        val cm = ReaderColorFilterPolicy.colorMatrix(ColorFilterPreset.SEPIA, 25, 110)!!
        assertTrue(values.contentEquals(cm.values))
    }
}

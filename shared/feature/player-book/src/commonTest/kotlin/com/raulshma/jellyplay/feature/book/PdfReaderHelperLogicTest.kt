package com.raulshma.jellyplay.feature.book

import okio.Path.Companion.toPath
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PdfReaderHelperLogicTest {

    @Test
    fun `pdfContentUriOrNull round trips okio path built from SAF content uri`() {
        val original = "content://com.android.externalstorage.documents/document/primary%3ABooks%2Fa.pdf"
        val okioPathString = original.toPath().toString()
        assertEquals(original, pdfContentUriOrNull(okioPathString))
        assertEquals(original, pdfContentUriOrNull(original))
        assertEquals(original, pdfContentUriOrNull("/$original"))
    }

    @Test
    fun `pdfContentUriOrNull returns null for plain filesystem paths`() {
        assertNull(pdfContentUriOrNull("/storage/emulated/0/Books/a.pdf"))
        assertNull(pdfContentUriOrNull("cache/book.pdf"))
        assertNull(pdfContentUriOrNull(""))
    }

    @Test
    fun `localPdfFingerprint is non-blank and distinct across SAF documents`() {
        assertEquals("123:456", localPdfFingerprint(123L, 456L, "content://provider/doc/1"))
        assertEquals("0:789", localPdfFingerprint(0L, 789L, "content://provider/doc/1"))
        val fallbackA = localPdfFingerprint(0L, 0L, "content://provider/doc/1")
        val fallbackB = localPdfFingerprint(0L, 0L, "content://provider/doc/2")
        assertTrue(fallbackA.isNotBlank())
        assertTrue(fallbackB.startsWith("uri:content://provider/doc/2"))
        assertTrue(fallbackA != fallbackB)
    }

    @Test
    fun `pdfBorderCropScanOrder prioritizes pages nearest anchor and skips scanned`() {
        val order = pdfBorderCropScanOrder(pageCount = 10, anchorPage = 5, scanned = setOf(4, 5))
        assertEquals(listOf(6, 3, 7, 2, 8, 1, 9, 0), order)
        assertEquals(emptyList(), pdfBorderCropScanOrder(pageCount = 0, anchorPage = 0, scanned = emptySet()))
        assertTrue(pdfBorderCropScanOrder(3, 0, setOf(0, 1, 2)).isEmpty())
        assertNotNull(pdfBorderCropScanOrder(1, 99, emptySet()).singleOrNull())
    }
}

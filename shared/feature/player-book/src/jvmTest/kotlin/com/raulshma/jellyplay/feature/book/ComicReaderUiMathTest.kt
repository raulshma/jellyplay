package com.raulshma.jellyplay.feature.book

import androidx.compose.ui.graphics.Color
import com.raulshma.jellyplay.core.datastore.reader.ReaderBackground
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ComicReaderUiMathTest {

    @Test
    fun `webtoon pan clamp bounds translation to scaled overflow`() {
        assertEquals(0f, clampWebtoonPanX(500f, 1f, 1000))
        assertEquals(500f, clampWebtoonPanX(900f, 2f, 1000))
        assertEquals(-500f, clampWebtoonPanX(-900f, 2f, 1000))
        assertEquals(0f, clampWebtoonPanX(0f, 0.5f, 1000))
        assertEquals(750f, clampWebtoonPanX(2000f, 2.5f, 1000))
    }

    @Test
    fun `webtoon column fraction respects side padding bounds`() {
        assertEquals(1f, webtoonColumnWidthFraction(0))
        assertEquals(0.8f, webtoonColumnWidthFraction(10), 0.0001f)
        assertEquals(0.3f, webtoonColumnWidthFraction(35), 0.0001f)
        assertEquals(0.3f, webtoonColumnWidthFraction(200), 0.0001f)
        assertEquals(1f, webtoonColumnWidthFraction(-10))
    }

    @Test
    fun `webtoon neighbor pages skip out of range and current`() {
        assertEquals(listOf(1, 2, 3), webtoonNeighborPages(0, 5))
        assertEquals(listOf(3, 1, 4), webtoonNeighborPages(2, 5))
        assertEquals(listOf(3), webtoonNeighborPages(4, 5))
        assertTrue(webtoonNeighborPages(0, 0).isEmpty())
    }

    @Test
    fun `paged comic neighbor pages skip out of range and current`() {
        assertEquals(listOf(1, 2), comicPagedNeighborPages(0, 3))
        assertEquals(listOf(2, 0, 3), comicPagedNeighborPages(1, 4))
        assertTrue(comicPagedNeighborPages(0, 0).isEmpty())
    }

    @Test
    fun `reader background color maps presets and auto theme`() {
        val themeBg = Color(0xFF121212)
        assertEquals(Color.Black, readerBackgroundColor(ReaderBackground.BLACK, themeBg))
        assertEquals(Color.DarkGray, readerBackgroundColor(ReaderBackground.DARK_GRAY, themeBg))
        assertEquals(Color.White, readerBackgroundColor(ReaderBackground.WHITE, themeBg))
        assertEquals(themeBg, readerBackgroundColor(ReaderBackground.AUTO, themeBg))
    }
}

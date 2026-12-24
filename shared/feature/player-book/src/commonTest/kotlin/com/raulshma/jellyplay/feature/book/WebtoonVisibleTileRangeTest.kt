package com.raulshma.jellyplay.feature.book

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class WebtoonVisibleTileRangeTest {

    @Test
    fun `empty or invalid layout yields an empty range`() {
        assertTrue(visibleWebtoonTileRange(emptyList(), 1000, 0, 1000, 0).isEmpty())
        assertTrue(visibleWebtoonTileRange(listOf(0.5f), 0, 0, 1000, 0).isEmpty())
        assertTrue(visibleWebtoonTileRange(listOf(0.5f), -10, 0, 1000, 0).isEmpty())
        assertTrue(visibleWebtoonTileRange(listOf(0.5f), 1000, 500, 400, 0).isEmpty())
    }

    @Test
    fun `intersects only slices inside the visible window`() {
        // width 100, aspect 0.5 => 200px slices at [0,200), [200,400), [400,600).
        val aspects = listOf(0.5f, 0.5f, 0.5f)

        assertEquals(0..0, visibleWebtoonTileRange(aspects, 100, 0, 100, 0))
        assertEquals(1..2, visibleWebtoonTileRange(aspects, 100, 250, 450, 0))
        assertEquals(1..1, visibleWebtoonTileRange(aspects, 100, 250, 350, 0))
        // Touching boundary slices both count as intersecting.
        assertEquals(0..1, visibleWebtoonTileRange(aspects, 100, 200, 200, 0))
        // Entirely before or after the page content.
        assertTrue(visibleWebtoonTileRange(aspects, 100, 700, 800, 0).isEmpty())
    }

    @Test
    fun `margin expands the window symmetrically and clamps negatives`() {
        // width 100, aspect 0.5 => 200px slices at [0,200), [200,400), [400,600).
        val aspects = listOf(0.5f, 0.5f, 0.5f)

        assertEquals(1..1, visibleWebtoonTileRange(aspects, 100, 250, 350, 0))
        // margin 60 => [190, 410] touches all three slices.
        assertEquals(0..2, visibleWebtoonTileRange(aspects, 100, 250, 350, 60))
        // Negative margin behaves like zero rather than shrinking the window.
        assertEquals(1..1, visibleWebtoonTileRange(aspects, 100, 250, 350, -50))
    }

    @Test
    fun `degenerate aspect clamps to avoid infinite slice heights`() {
        val range = visibleWebtoonTileRange(listOf(0f, 0.5f), 100, 0, 100, 0)
        assertEquals(0..0, range)
    }
}

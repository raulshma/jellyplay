package com.raulshma.jellyplay.core.designsystem.theme

import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Pins for [lyricEmphasisWeight] (ADR-0025 decision 19): one animated
 * active-line scalar drives every lyric row's draw-phase emphasis, with
 * exact 1 at the active line, 0 at one line away or farther, and linear
 * interpolation between.
 */
class LyricEmphasisWeightTest {

    @Test
    fun activeLine_hasFullWeight() {
        assertEquals(1f, lyricEmphasisWeight(activeIndex = 3f, index = 3))
        assertEquals(1f, lyricEmphasisWeight(activeIndex = 0f, index = 0))
    }

    @Test
    fun adjacentLines_interpolateLinearlyAndClamp() {
        assertEquals(0.75f, lyricEmphasisWeight(activeIndex = 2.25f, index = 2), 0.0001f)
        assertEquals(0.25f, lyricEmphasisWeight(activeIndex = 2.25f, index = 3), 0.0001f)
        assertEquals(0f, lyricEmphasisWeight(activeIndex = 2.25f, index = 4), 0.0001f)
        assertEquals(0f, lyricEmphasisWeight(activeIndex = 2.25f, index = 0), 0.0001f)
    }

    @Test
    fun farAndNegativeIndices_clampToZero() {
        assertEquals(0f, lyricEmphasisWeight(activeIndex = 50f, index = 12))
        assertEquals(0f, lyricEmphasisWeight(activeIndex = -99f, index = 0))
        assertEquals(0f, lyricEmphasisWeight(activeIndex = 0f, index = 50))
    }
}

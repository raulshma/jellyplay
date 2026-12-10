package com.raulshma.jellyplay.core.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * Pins [resolutionLabelFor] — the width-first resolution ladder behind the
 * player's metadata chip, so a letterboxed frame is classified by the tier it
 * was released in rather than by its stored height.
 */
class VideoResolutionTest {

    @Test
    fun `4K is reached by width or height, so a letterboxed remux still counts`() {
        assertEquals("4K", resolutionLabelFor(3840, 2160))
        assertEquals("4K", resolutionLabelFor(3840, 1600))
        assertEquals("4K", resolutionLabelFor(4096, 1716))
        assertEquals("4K", resolutionLabelFor(null, 2160))
    }

    @Test
    fun `1440p, 1080p and 720p accept a letterboxed height`() {
        assertEquals("1440p", resolutionLabelFor(2560, 1440))
        assertEquals("1080p", resolutionLabelFor(1920, 1080))
        assertEquals("1080p", resolutionLabelFor(1920, 800))
        assertEquals("1080p", resolutionLabelFor(1440, 1080))
        assertEquals("720p", resolutionLabelFor(1280, 720))
        assertEquals("720p", resolutionLabelFor(1280, 536))
    }

    @Test
    fun `lower tiers and the raw-height floor`() {
        assertEquals("480p", resolutionLabelFor(720, 480))
        assertEquals("480p", resolutionLabelFor(null, 480))
        assertEquals("360p", resolutionLabelFor(640, 360))
        assertEquals("200p", resolutionLabelFor(null, 200))
    }

    @Test
    fun `a single known dimension is enough and none yields null`() {
        assertEquals("1080p", resolutionLabelFor(1920, null))
        assertEquals("720p", resolutionLabelFor(1200, null))
        assertEquals("4K", resolutionLabelFor(1920, 2400))
        assertNull(resolutionLabelFor(null, null))
        assertNull(resolutionLabelFor(null, 0))
    }
}

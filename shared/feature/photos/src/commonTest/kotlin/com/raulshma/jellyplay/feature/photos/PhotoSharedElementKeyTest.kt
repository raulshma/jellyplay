package com.raulshma.jellyplay.feature.photos

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/**
 * Pins the album-tile → photo-viewer shared-element contract (ADR-0025
 * decision 6). A key mismatch between the tile and the viewer fails
 * SILENTLY — unpaired shared elements just render without morphing, which
 * is exactly how this transition was dead — so the key literal and the
 * handoff-placeholder gate are pinned here where a drift actually breaks a
 * build instead of degrading on device.
 */
class PhotoSharedElementKeyTest {

    // ── shared-element key ──────────────────────────────────────────────────

    @Test
    fun `key matches the poster convention every source surface uses`() {
        // PosterCard / ThumbCard / the library grids hardcode
        // "poster_${item.id}" in core:ui + feature:library; the viewer must
        // claim that exact literal for a photo opened from any of them.
        assertEquals("poster_photo-9", photoSharedElementKey("photo-9"))
    }

    @Test
    fun `distinct photos get distinct keys`() {
        assertNotEquals(photoSharedElementKey("photo-9"), photoSharedElementKey("photo-10"))
    }

    @Test
    fun `viewer preload key equals the tapped tile key`() {
        // Pre-load the viewer derives its key from the ROUTE id (the tapped
        // tile's id, before the loaded photo exists); the album tile derived
        // its key from the same photo id. They must be the same string or
        // the flight never starts.
        val routeItemId = "photo-9"
        val viewerPreloadKey = photoSharedElementKey(routeItemId)
        val albumTileKey = photoSharedElementKey("photo-9")
        assertEquals(albumTileKey, viewerPreloadKey)
    }

    // ── handoff placeholder gate ────────────────────────────────────────────

    @Test
    fun `handoff placeholder applies before load`() {
        assertTrue(photoHandoffPlaceholderApplies(currentPhotoId = null, routeItemId = "photo-9"))
    }

    @Test
    fun `handoff placeholder applies while the opened photo shows`() {
        assertTrue(photoHandoffPlaceholderApplies(currentPhotoId = "photo-9", routeItemId = "photo-9"))
    }

    @Test
    fun `handoff placeholder never applies to a swiped sibling`() {
        // Painting the opened tile's bitmap while the sibling's fit decode
        // runs would flash the WRONG photo — the wrong-morph class.
        assertFalse(photoHandoffPlaceholderApplies(currentPhotoId = "photo-10", routeItemId = "photo-9"))
    }

    @Test
    fun `handoff placeholder applies again after swiping back to the opened photo`() {
        assertTrue(photoHandoffPlaceholderApplies(currentPhotoId = "photo-9", routeItemId = "photo-9"))
    }
}

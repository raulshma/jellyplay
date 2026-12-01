package com.raulshma.jellyplay.core.designsystem.theme

import androidx.compose.ui.graphics.Color
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Ratchet for the Standard (default) brand palette. The logo refresh in
 * `dead41d80` anchors the scheme on blue #43A4F2, cyan #02E1FD and the
 * charcoal tile #13131A; the website mirror (website/scripts/themes.js and
 * website/styles/theme.css) is hand-maintained, so these values are the
 * reference point for keeping app and site in sync.
 *
 * Only the anchors are pinned — full role derivation stays free to evolve.
 */
class StandardBrandPaletteTest {

    @Test
    fun `brand swatch carries the logo anchors`() {
        assertEquals(Color(0xFF43A4F2), Color(AccentColorSwatch.BRAND.lightColor))
        assertEquals(Color(0xFF02E1FD), Color(AccentColorSwatch.BRAND.darkColor))
    }

    @Test
    fun `dark scheme reads as the logo tile`() {
        assertEquals(Color(0xFF13131A), md_theme_dark_background)
        assertEquals(Color(0xFF13131A), md_theme_dark_surface)
        assertEquals(Color(0xFF43A4F2), md_theme_dark_primary)
        assertEquals(Color(0xFF02E1FD), md_theme_dark_tertiary)
    }

    @Test
    fun `light scheme keeps the brand hue with accessible on-colors`() {
        assertEquals(Color(0xFF0C5997), md_theme_light_primary)
        assertEquals(Color(0xFFFFFFFF), md_theme_light_onPrimary)
        assertTrue(
            md_theme_light_primary.value != md_theme_dark_primary.value,
            "light and dark brand primaries must not collapse to the same value",
        )
    }

    @Test
    fun `OLED keeps pure black surfaces while carrying the new brand`() {
        assertEquals(Color(0xFF000000), oled_theme_background)
        assertEquals(Color(0xFF000000), oled_theme_surface)
        assertEquals(Color(0xFF43A4F2), oled_theme_primary)
        assertEquals(Color(0xFF02E1FD), oled_theme_tertiary)
    }
}

package com.raulshma.jellyplay.core.designsystem.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Pins the Minimal variant's registry facts and its T3-derived tokens
 * (ADR-0023):
 *
 *  - the variant round-trips through [ThemeVariant.fromId], is not
 *    dark-locked (both appearances are first-class) and allows OLED (flat,
 *    no gradient, no fixed tints);
 *  - it is a fixed palette — no accent picker, no background brush;
 *  - the tokens ARE T3 Code's shipped unthemed default (the pink `t3-chat`
 *    built-in is deliberately not the source), including the default theme's
 *    own canvas/messageSurface overrides;
 *  - the schemes carry those tokens role-for-role in both appearances, and
 *    carry no surface tint (flat by construction);
 *  - hairline borders apply on cards AND detail cards, solid (not alpha'd);
 *  - typography is the platform sans with zero tracking and Medium display
 *    weights, and the mono token is the platform monospace;
 *  - motion is instant by identity — the same [ReducedMotionScheme] the
 *    reduce-motion posture selects.
 *
 * The zero-elevation posture lives on the `@Composable` helpers
 * (`shadowElevation` / `tonalElevation` / `cardElevation`) and is not pinned
 * here, matching [ExpressiveThemeTest]; the pure border widths are.
 */
class MinimalThemeTest {

    // ── registry facts ───────────────────────────────────────────────────────

    @Test
    fun `minimal round-trips through fromId`() {
        assertEquals(ThemeVariant.MINIMAL, ThemeVariant.fromId("minimal"))
        assertEquals(ThemeVariant.MINIMAL, ThemeVariant.fromId("MINIMAL"))
        assertEquals("Minimal", ThemeVariant.MINIMAL.displayName)
    }

    @Test
    fun `minimal is neither dark-locked nor accent-configurable`() {
        assertFalse(ThemeVariant.MINIMAL.isDarkLocked)
        assertTrue(ThemeVariant.MINIMAL.allowsOled)
        assertNull(ThemeVariant.MINIMAL.accentOptions())
        assertNull(ThemeVariant.MINIMAL.backgroundBrush())
    }

    // ── the tokens are T3 Code's shipped default ─────────────────────────────

    @Test
    fun `tokens are t3 code's unthemed default in both appearances`() {
        // The default theme overrides its own role map's canvas with pure
        // black and lifts messageSurface to #1e1e1e — the variant carries the
        // shipped default, not the raw role map. The ladder/border steps were
        // widened in the 2026-12-20 device-pass lift (see MinimalTheme.kt):
        // surface #171717, messageSurface #282828, border #383838; hues,
        // accent, error and text colours stay T3's.
        assertEquals(Color(0xFF000000), MinimalColors.darkCanvas)
        assertEquals(Color(0xFF171717), MinimalColors.darkSurface)
        assertEquals(Color(0xFF000000), MinimalColors.darkSidebar)
        assertEquals(Color(0xFF282828), MinimalColors.darkMessageSurface)
        assertEquals(Color(0xFF383838), MinimalColors.darkBorder)
        assertEquals(Color(0xFFF5F5F5), MinimalColors.darkText)
        assertEquals(Color(0xFF9A9A9A), MinimalColors.darkMuted)
        assertEquals(Color(0xFF346BF1), MinimalColors.darkAccent)

        assertEquals(Color(0xFFFCFCFC), MinimalColors.lightCanvas)
        assertEquals(Color(0xFFFFFFFF), MinimalColors.lightSurface)
        assertEquals(Color(0xFFF3F3F6), MinimalColors.lightSidebar)
        assertEquals(Color(0xFFDFDFE7), MinimalColors.lightMessageSurface)
        assertEquals(Color(0xFFB9B9C2), MinimalColors.lightBorder)
        assertEquals(Color(0xFF27272A), MinimalColors.lightText)
        assertEquals(Color(0xFF63636E), MinimalColors.lightMuted)
        assertEquals(Color(0xFF1B4ED8), MinimalColors.lightAccent)
    }

    // ── scheme tokens ────────────────────────────────────────────────────────

    @Test
    fun `dark scheme carries the t3 neutral tokens`() {
        val scheme = getMinimalColorScheme(isDark = true)
        assertEquals(MinimalColors.darkCanvas, scheme.background)
        assertEquals(MinimalColors.darkSurface, scheme.surface)
        assertEquals(MinimalColors.darkSidebar, scheme.surfaceContainerLowest)
        assertEquals(MinimalColors.darkChrome, scheme.surfaceContainerLow)
        assertEquals(MinimalColors.darkAccentSurface, scheme.surfaceContainerHigh)
        assertEquals(MinimalColors.darkMessageSurface, scheme.surfaceContainerHighest)
        assertEquals(MinimalColors.darkInput, scheme.surfaceVariant)
        assertEquals(MinimalColors.darkText, scheme.onSurface)
        assertEquals(MinimalColors.darkMuted, scheme.onSurfaceVariant)
        assertEquals(MinimalColors.darkBorder, scheme.outline)
        assertEquals(MinimalColors.darkSidebarBorder, scheme.outlineVariant)
        assertEquals(MinimalColors.darkAccent, scheme.primary)
        assertEquals(MinimalColors.darkUpdateSurface, scheme.primaryContainer)
        assertEquals(MinimalColors.darkUpdateForeground, scheme.onPrimaryContainer)
        assertEquals(MinimalColors.darkError, scheme.error)
        assertEquals(MinimalColors.darkErrorSurface, scheme.errorContainer)
        assertEquals(MinimalColors.darkErrorForeground, scheme.onErrorContainer)
    }

    @Test
    fun `light scheme carries the t3 neutral tokens`() {
        val scheme = getMinimalColorScheme(isDark = false)
        assertEquals(MinimalColors.lightCanvas, scheme.background)
        assertEquals(MinimalColors.lightSurface, scheme.surface)
        assertEquals(MinimalColors.lightSidebar, scheme.surfaceContainerLow)
        assertEquals(MinimalColors.lightAccentSurface, scheme.surfaceContainer)
        assertEquals(MinimalColors.lightMessageSurface, scheme.surfaceContainerHigh)
        assertEquals(MinimalColors.lightInput, scheme.surfaceContainerHighest)
        assertEquals(MinimalColors.lightText, scheme.onSurface)
        assertEquals(MinimalColors.lightMuted, scheme.onSurfaceVariant)
        assertEquals(MinimalColors.lightBorder, scheme.outline)
        assertEquals(MinimalColors.lightBorder, scheme.outlineVariant)
        assertEquals(MinimalColors.lightAccent, scheme.primary)
        assertEquals(MinimalColors.lightUpdateSurface, scheme.primaryContainer)
        assertEquals(MinimalColors.lightError, scheme.error)
        assertEquals(MinimalColors.lightErrorSurface, scheme.errorContainer)
        assertEquals(MinimalColors.lightErrorForeground, scheme.onErrorContainer)
    }

    @Test
    fun `both schemes are flat — no surface tint`() {
        for (isDark in listOf(true, false)) {
            assertEquals(Color.Transparent, getMinimalColorScheme(isDark).surfaceTint, "isDark=$isDark")
        }
    }

    // ── borders ──────────────────────────────────────────────────────────────

    @Test
    fun `minimal borders cards and detail cards alike`() {
        // Expressive's detail cards are borderless (tonal steps carry them);
        // Minimal keeps its hairline everywhere.
        val outline = Color(0xFF888888)
        val card = assertNotNull(ThemeVariant.MINIMAL.cardBorder(outline = outline))
        val detail = assertNotNull(
            ThemeVariant.MINIMAL.detailCardBorder(Color.Unspecified, Color.Unspecified, outline),
        )
        assertEquals(1.dp, card.width)
        assertEquals(1.dp, detail.width)
        // Solid: the scheme's `outline` already IS T3's border colour, so an
        // alpha copy would fade the one line the look depends on.
        val cardColor = (assertNotNull(card.brush) as androidx.compose.ui.graphics.SolidColor).value
        val detailColor = (assertNotNull(detail.brush) as androidx.compose.ui.graphics.SolidColor).value
        assertEquals(outline, cardColor)
        assertEquals(outline, detailColor)
        assertEquals(1f, cardColor.alpha)
        assertEquals(1f, detailColor.alpha)
    }

    // ── typography ───────────────────────────────────────────────────────────

    @Test
    fun `typography is the platform sans with zero tracking`() {
        val t = minimalTypography(androidx.compose.material3.Typography())
        assertEquals(FontFamily.Default, t.displayLarge.fontFamily)
        assertEquals(FontFamily.Default, t.bodyMedium.fontFamily)
        assertEquals(FontFamily.Default, t.labelSmall.fontFamily)
        for (style in listOf(
            t.displayLarge,
            t.displayMedium,
            t.displaySmall,
            t.headlineLarge,
            t.headlineMedium,
            t.headlineSmall,
            t.titleLarge,
            t.titleMedium,
            t.titleSmall,
            t.bodyLarge,
            t.bodyMedium,
            t.bodySmall,
            t.labelLarge,
            t.labelMedium,
            t.labelSmall,
        )) {
            assertEquals(0.sp, style.letterSpacing)
        }
        // The base M3 slots ship Bold/SemiBold display weights — Minimal
        // restrains them to Medium.
        assertEquals(FontWeight.Medium, t.displayLarge.fontWeight)
        assertEquals(FontWeight.Medium, t.displayMedium.fontWeight)
        assertEquals(FontWeight.Medium, t.displaySmall.fontWeight)
        assertEquals(FontWeight.Medium, t.headlineLarge.fontWeight)
        assertEquals(FontWeight.Medium, t.headlineMedium.fontWeight)
        assertEquals(FontWeight.Medium, t.headlineSmall.fontWeight)
    }

    @Test
    fun `mono token is the platform monospace at the shared metrics`() {
        val style = minimalMonoStyle(FontFamily.Monospace)
        assertEquals(FontFamily.Monospace, style.fontFamily)
        assertEquals(FontWeight.Normal, style.fontWeight)
        assertEquals(12.sp, style.fontSize)
        assertEquals(16.sp, style.lineHeight)
        assertEquals(0.sp, style.letterSpacing)
    }

    // ── spacing / motion ─────────────────────────────────────────────────────

    @Test
    fun `spacing tokens match the variant scale`() {
        assertEquals(4.dp, MinimalSpacing.gutterXs)
        assertEquals(8.dp, MinimalSpacing.gutterSm)
        assertEquals(12.dp, MinimalSpacing.gutterMd)
        assertEquals(16.dp, MinimalSpacing.gutterLg)
        assertEquals(24.dp, MinimalSpacing.gutterXl)
        assertEquals(20.dp, MinimalSpacing.section)
        assertEquals(16.dp, MinimalSpacing.pageMargin)
    }

    @Test
    fun `minimal is instant by identity`() {
        assertTrue(
            motionSchemeFor(ThemeVariant.MINIMAL, suppressAnimations = false, reduceMotion = false) ===
                ReducedMotionScheme,
        )
        assertTrue(
            motionSchemeFor(ThemeVariant.MINIMAL, suppressAnimations = true, reduceMotion = false) ===
                ReducedMotionScheme,
        )
        assertTrue(
            motionSchemeFor(ThemeVariant.MINIMAL, suppressAnimations = false, reduceMotion = true) ===
                ReducedMotionScheme,
        )
        // The shared default is untouched.
        assertTrue(
            motionSchemeFor(ThemeVariant.STANDARD, suppressAnimations = false, reduceMotion = false) ===
                RestrainedMotionScheme,
        )
    }

    // ── grouped shape ────────────────────────────────────────────────────────

    @Test
    fun `grouped shape rounds only the outer corners at the medium radius`() {
        val minimal = ThemeVariant.MINIMAL.appearance
        assertEquals(
            RoundedCornerShape(8.dp),
            minimal.groupedShape(index = 0, count = 1),
        )
        assertEquals(
            RoundedCornerShape(
                topStart = 8.dp,
                topEnd = 8.dp,
                bottomEnd = 0.dp,
                bottomStart = 0.dp,
            ),
            minimal.groupedShape(index = 0, count = 3),
        )
        assertEquals(
            RoundedCornerShape(0.dp),
            minimal.groupedShape(index = 1, count = 3),
        )
        assertEquals(
            RoundedCornerShape(
                topStart = 0.dp,
                topEnd = 0.dp,
                bottomEnd = 8.dp,
                bottomStart = 8.dp,
            ),
            minimal.groupedShape(index = 2, count = 3),
        )
        // A custom outer radius carries through the plain fold.
        assertEquals(
            RoundedCornerShape(
                topStart = 12.dp,
                topEnd = 12.dp,
                bottomEnd = 0.dp,
                bottomStart = 0.dp,
            ),
            plainGroupedShape(index = 0, count = 2, outer = 12.dp),
        )
    }

    @Test
    fun `top sheet shape rounds only the top corners at the large radius`() {
        assertEquals(
            RoundedCornerShape(
                topStart = 12.dp,
                topEnd = 12.dp,
                bottomEnd = 0.dp,
                bottomStart = 0.dp,
            ),
            ThemeVariant.MINIMAL.appearance.topSheetShape(fallback = RoundedCornerShape(0.dp)),
        )
    }
}

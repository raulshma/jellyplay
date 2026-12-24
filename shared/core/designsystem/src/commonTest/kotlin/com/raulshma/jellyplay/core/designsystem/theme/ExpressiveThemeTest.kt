package com.raulshma.jellyplay.core.designsystem.theme

import androidx.compose.animation.core.TweenSpec
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Pins the Expressive variant against the design tokens role-for-role:
 * the fixed light/dark schemes, the Radio Canada Big / Plus Jakarta Sans
 * typography metrics, the mono token, spacing, motion durations and the
 * variant's elevation posture. Families are placeholders (Serif/Mono stand-ins) — the pure builders take them as parameters; the metrics are
 * the contract.
 */
class ExpressiveThemeTest {

    // ── identity ─────────────────────────────────────────────────────────────

    @Test
    fun `expressive resolves from its persisted id and is neither dark-locked nor oled`() {
        assertEquals(ThemeVariant.EXPRESSIVE, ThemeVariant.fromId("expressive"))
        assertEquals(ThemeVariant.EXPRESSIVE, ThemeVariant.fromId("EXPRESSIVE"))
        assertTrue(!ThemeVariant.EXPRESSIVE.isDarkLocked)
        assertTrue(!ThemeVariant.EXPRESSIVE.allowsOled)
        assertEquals("Expressive", ThemeVariant.EXPRESSIVE.displayName)
    }

    // ── dark scheme (token-for-token) ────────────────────────────────────────

    @Test
    fun `dark scheme matches the design palette exactly`() {
        val s = getExpressiveColorScheme(isDark = true)
        assertEquals(Color(0xFFB6DFFF), s.primary)
        assertEquals(Color(0xFF00344D), s.onPrimary)
        assertEquals(Color(0xFF8EC4EC), s.primaryContainer)
        assertEquals(Color(0xFF0E5274), s.onPrimaryContainer)
        assertEquals(Color(0xFFB5C9DB), s.secondary)
        assertEquals(Color(0xFF1F3240), s.onSecondary)
        assertEquals(Color(0xFF384B5A), s.secondaryContainer)
        assertEquals(Color(0xFFA7BBCC), s.onSecondaryContainer)
        assertEquals(Color(0xFFE1D4F7), s.tertiary)
        assertEquals(Color(0xFF342C46), s.onTertiary)
        assertEquals(Color(0xFFC4B9DA), s.tertiaryContainer)
        assertEquals(Color(0xFF514864), s.onTertiaryContainer)
        assertEquals(Color(0xFFFFB4AB), s.error)
        assertEquals(Color(0xFF690005), s.onError)
        assertEquals(Color(0xFF93000A), s.errorContainer)
        assertEquals(Color(0xFFFFDAD6), s.onErrorContainer)
        assertEquals(Color(0xFF121314), s.background)
        assertEquals(Color(0xFFE3E2E3), s.onBackground)
        assertEquals(Color(0xFF121314), s.surface)
        assertEquals(Color(0xFFE3E2E3), s.onSurface)
        assertEquals(Color(0xFF41484E), s.surfaceVariant)
        assertEquals(Color(0xFFC1C7CE), s.onSurfaceVariant)
        assertEquals(Color(0xFF121314), s.surfaceDim)
        assertEquals(Color(0xFF38393A), s.surfaceBright)
        assertEquals(Color(0xFF8B9198), s.outline)
        assertEquals(Color(0xFF41484E), s.outlineVariant)
        assertEquals(Color(0xFF0D0E0F), s.surfaceContainerLowest)
        assertEquals(Color(0xFF1B1C1D), s.surfaceContainerLow)
        assertEquals(Color(0xFF1F2021), s.surfaceContainer)
        assertEquals(Color(0xFF292A2B), s.surfaceContainerHigh)
        assertEquals(Color(0xFF343536), s.surfaceContainerHighest)
        assertEquals(Color(0xFFE3E2E3), s.inverseSurface)
        assertEquals(Color(0xFF303031), s.inverseOnSurface)
        assertEquals(Color(0xFF296487), s.inversePrimary)
        assertEquals(Color(0xFF000000), s.scrim)
    }

    @Test
    fun `light scheme matches the design palette exactly`() {
        val s = getExpressiveColorScheme(isDark = false)
        assertEquals(Color(0xFF296487), s.primary)
        assertEquals(Color(0xFFFFFFFF), s.onPrimary)
        assertEquals(Color(0xFF8EC4EC), s.primaryContainer)
        assertEquals(Color(0xFF0E5274), s.onPrimaryContainer)
        assertEquals(Color(0xFF4D6170), s.secondary)
        assertEquals(Color(0xFFFFFFFF), s.onSecondary)
        assertEquals(Color(0xFFCEE2F4), s.secondaryContainer)
        assertEquals(Color(0xFF526574), s.onSecondaryContainer)
        assertEquals(Color(0xFF635A77), s.tertiary)
        assertEquals(Color(0xFFFFFFFF), s.onTertiary)
        assertEquals(Color(0xFFC4B9DA), s.tertiaryContainer)
        assertEquals(Color(0xFF514864), s.onTertiaryContainer)
        assertEquals(Color(0xFFBA1A1A), s.error)
        assertEquals(Color(0xFFFFFFFF), s.onError)
        assertEquals(Color(0xFFFFDAD6), s.errorContainer)
        assertEquals(Color(0xFF93000A), s.onErrorContainer)
        assertEquals(Color(0xFFFAF9FA), s.background)
        assertEquals(Color(0xFF1B1C1D), s.onBackground)
        assertEquals(Color(0xFFFAF9FA), s.surface)
        assertEquals(Color(0xFF1B1C1D), s.onSurface)
        assertEquals(Color(0xFFDDE3EB), s.surfaceVariant)
        assertEquals(Color(0xFF41484E), s.onSurfaceVariant)
        assertEquals(Color(0xFFDBDADB), s.surfaceDim)
        assertEquals(Color(0xFFFAF9FA), s.surfaceBright)
        assertEquals(Color(0xFF6E747A), s.outline)
        assertEquals(Color(0xFFC1C7CE), s.outlineVariant)
        assertEquals(Color(0xFFFFFFFF), s.surfaceContainerLowest)
        assertEquals(Color(0xFFF5F3F4), s.surfaceContainerLow)
        assertEquals(Color(0xFFEFEDEE), s.surfaceContainer)
        assertEquals(Color(0xFFE9E8E9), s.surfaceContainerHigh)
        assertEquals(Color(0xFFE3E2E3), s.surfaceContainerHighest)
        assertEquals(Color(0xFF303031), s.inverseSurface)
        assertEquals(Color(0xFFF2F0F1), s.inverseOnSurface)
        assertEquals(Color(0xFF97CDF5), s.inversePrimary)
        assertEquals(Color(0xFF000000), s.scrim)
    }

    @Test
    fun `extended tokens match the design accent block`() {
        assertEquals(Color(0xFF8EC4EC), ExpressiveColors.accent)
        assertEquals(Color(0xFF0E5274), ExpressiveColors.onAccent)
        assertEquals(Color(0xFFD5D7D8), ExpressiveColors.ctaNeutral)
        assertEquals(Color(0xFF141516), ExpressiveColors.onCtaNeutral)
        assertEquals(Color(0xFF4CAF50), ExpressiveColors.statusOnline)
        assertEquals(Color(0xFF342C46), ExpressiveColors.badgeAdmin)
        assertEquals(Color(0xFFE1D4F7), ExpressiveColors.onBadgeAdmin)
    }

    // ── typography ───────────────────────────────────────────────────────────

    @Test
    fun `typography metrics match the design tokens`() {
        val t = expressiveTypography(androidx.compose.material3.Typography(), FontFamily.Serif, FontFamily.Monospace)
        // Display (Radio Canada Big): display-lg / display-md / display-lg-mobile.
        assertEquals(FontFamily.Serif, t.displayLarge.fontFamily)
        assertEquals(44.sp, t.displayLarge.fontSize)
        assertEquals(48.sp, t.displayLarge.lineHeight)
        assertEquals((-0.5).sp, t.displayLarge.letterSpacing)
        assertEquals(FontWeight.SemiBold, t.displayLarge.fontWeight)
        assertNull(t.displayLarge.textGeometricTransform)
        assertEquals(36.sp, t.displayMedium.fontSize)
        assertEquals(40.sp, t.displayMedium.lineHeight)
        assertEquals((-0.4).sp, t.displayMedium.letterSpacing)
        assertEquals(32.sp, t.displaySmall.fontSize)
        assertEquals(36.sp, t.displaySmall.lineHeight)
        assertEquals((-0.4).sp, t.displaySmall.letterSpacing)
        // Headline (Radio Canada Big, weight 500).
        assertEquals(FontFamily.Serif, t.headlineLarge.fontFamily)
        assertEquals(28.sp, t.headlineLarge.fontSize)
        assertEquals(34.sp, t.headlineLarge.lineHeight)
        assertEquals((-0.2).sp, t.headlineLarge.letterSpacing)
        assertEquals(FontWeight.Medium, t.headlineLarge.fontWeight)
        assertEquals(22.sp, t.headlineMedium.fontSize)
        assertEquals(28.sp, t.headlineMedium.lineHeight)
        assertEquals((-0.15).sp, t.headlineMedium.letterSpacing)
        assertEquals(18.sp, t.headlineSmall.fontSize)
        assertEquals(24.sp, t.headlineSmall.lineHeight)
        assertEquals(0.sp, t.headlineSmall.letterSpacing)
        // Title (Plus Jakarta Sans, weight 600) — body family, not display.
        assertEquals(FontFamily.Monospace, t.titleLarge.fontFamily)
        assertEquals(18.sp, t.titleLarge.fontSize)
        assertEquals(24.sp, t.titleLarge.lineHeight)
        assertEquals(FontWeight.SemiBold, t.titleLarge.fontWeight)
        assertEquals(16.sp, t.titleMedium.fontSize)
        assertEquals(22.sp, t.titleMedium.lineHeight)
        assertEquals(0.sp, t.titleMedium.letterSpacing)
        assertEquals(14.sp, t.titleSmall.fontSize)
        assertEquals(20.sp, t.titleSmall.lineHeight)
        assertEquals(0.1.sp, t.titleSmall.letterSpacing)
        // Body (Plus Jakarta Sans, weight 400).
        assertEquals(FontFamily.Monospace, t.bodyLarge.fontFamily)
        assertEquals(16.sp, t.bodyLarge.fontSize)
        assertEquals(24.sp, t.bodyLarge.lineHeight)
        assertEquals(0.sp, t.bodyLarge.letterSpacing)
        assertEquals(FontWeight.Normal, t.bodyMedium.fontWeight)
        assertEquals(14.sp, t.bodyMedium.fontSize)
        assertEquals(20.sp, t.bodyMedium.lineHeight)
        assertEquals(0.1.sp, t.bodyMedium.letterSpacing)
        assertEquals(12.sp, t.bodySmall.fontSize)
        assertEquals(16.sp, t.bodySmall.lineHeight)
        assertEquals(0.15.sp, t.bodySmall.letterSpacing)
        // Label (Plus Jakarta Sans, weight 500).
        assertEquals(FontWeight.Medium, t.labelLarge.fontWeight)
        assertEquals(14.sp, t.labelLarge.fontSize)
        assertEquals(20.sp, t.labelLarge.lineHeight)
        assertEquals(0.1.sp, t.labelLarge.letterSpacing)
        assertEquals(12.sp, t.labelMedium.fontSize)
        assertEquals(16.sp, t.labelMedium.lineHeight)
        assertEquals(0.2.sp, t.labelMedium.letterSpacing)
        assertEquals(12.sp, t.labelSmall.fontSize)
        assertEquals(0.25.sp, t.labelSmall.letterSpacing)
    }

    @Test
    fun `mono style matches the mono-sm token`() {
        val m = expressiveMonoStyle(FontFamily.Monospace)
        assertEquals(FontFamily.Monospace, m.fontFamily)
        assertEquals(12.sp, m.fontSize)
        assertEquals(16.sp, m.lineHeight)
        assertEquals(FontWeight.Normal, m.fontWeight)
        assertEquals(0.sp, m.letterSpacing)
    }

    // ── spacing / motion / elevation ─────────────────────────────────────────

    @Test
    fun `spacing tokens match the design scale`() {
        assertEquals(4.dp, ExpressiveSpacing.gutterXs)
        assertEquals(8.dp, ExpressiveSpacing.gutterSm)
        assertEquals(12.dp, ExpressiveSpacing.gutterMd)
        assertEquals(16.dp, ExpressiveSpacing.gutterLg)
        assertEquals(24.dp, ExpressiveSpacing.gutterXl)
        assertEquals(28.dp, ExpressiveSpacing.section)
        assertEquals(16.dp, ExpressiveSpacing.pageMargin)
    }

    @Test
    fun `motion tokens and scheme durations match the design`() {
        assertEquals(120, ExpressiveMotionTokens.STATE_CHANGE_MILLIS)
        assertEquals(280, ExpressiveMotionTokens.SURFACE_ENTER_MILLIS)
        assertEquals(180, ExpressiveMotionTokens.SURFACE_EXIT_MILLIS)
        assertEquals(400, ExpressiveMotionTokens.SCRUBBER_WAVE_MILLIS)
        assertEquals(280, (ExpressiveLevelMotionScheme.defaultEffectsSpec<Float>() as TweenSpec<*>).durationMillis)
        assertEquals(120, (ExpressiveLevelMotionScheme.fastEffectsSpec<Float>() as TweenSpec<*>).durationMillis)
        assertEquals(180, (ExpressiveLevelMotionScheme.slowEffectsSpec<Float>() as TweenSpec<*>).durationMillis)
        // Spatial slots are springs on the expressive level (ADR-0025
        // decision 18) — only the effects slots keep the token tweens.
        assertTrue(ExpressiveLevelMotionScheme.defaultSpatialSpec<Float>() is androidx.compose.animation.core.SpringSpec<*>)
        assertTrue(ExpressiveLevelMotionScheme.fastSpatialSpec<Float>() is androidx.compose.animation.core.SpringSpec<*>)
        assertTrue(ExpressiveLevelMotionScheme.slowSpatialSpec<Float>() is androidx.compose.animation.core.SpringSpec<*>)
        // Selection fold: expressive picks the design scheme, reduced still wins.
        assertTrue(motionSchemeFor(ThemeVariant.EXPRESSIVE, suppressAnimations = false, reduceMotion = false) === ExpressiveLevelMotionScheme)
        assertTrue(motionSchemeFor(ThemeVariant.EXPRESSIVE, suppressAnimations = true, reduceMotion = false) === ReducedMotionScheme)
        assertTrue(motionSchemeFor(ThemeVariant.EXPRESSIVE, suppressAnimations = false, reduceMotion = true) === ReducedMotionScheme)
        assertTrue(motionSchemeFor(ThemeVariant.STANDARD, suppressAnimations = false, reduceMotion = false) === RestrainedMotionScheme)
    }
    // Elevation posture (0 shadow/tonal/card) lives on the @Composable
    // helpers; the pure card-border width is pinned in ThemeVariantTest.
}

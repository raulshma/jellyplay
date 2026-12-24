package com.raulshma.jellyplay.core.designsystem.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * The T3 Code unthemed-neutral tokens the Minimal variant is derived from
 * (ADR-0023) — the app's shipped default in both appearances, NOT the pink
 * `t3-chat` built-in. Every hue below is one of T3 Code's own role colours.
 *
 * The two appearance maps are T3 Code's default dark/light role sets, with the
 * default theme's own overrides applied: dark `canvas` is `#000000` (not the
 * raw `#0a0a0a` the role map carries) and `messageSurface` is `#1e1e1e`; light
 * `messageSurface` is `#ebebed`.
 *
 * **2026-12-20 device-pass lift (POCO F1):** the shipped T3 ladder steps
 * collapsed on a phone display — dark `border #191919` hairlines vanished on
 * the `#000000` canvas, and the container steps (`#111111`→`#141414`→
 * `#1e1e1e`) were indistinguishable, so selected chips/tabs and panel edges
 * carried no visible signal. The surface ladder steps and both border roles
 * are widened here (hues, accent, error and text colours unchanged); the
 * light ladder gets the same widening. Scheme role mapping below is
 * unchanged — only the step values moved.
 */
object MinimalColors {
    // T3 dark (ladder/border steps lifted per the device-pass note above).
    val darkCanvas = Color(0xFF000000)
    val darkChrome = Color(0xFF101010)
    val darkSurface = Color(0xFF171717)
    val darkSidebar = Color(0xFF000000)
    val darkSidebarBorder = Color(0xFF2C2C2C)
    val darkAccentSurface = Color(0xFF1E1E1E)
    val darkMessageSurface = Color(0xFF282828)
    val darkInput = Color(0xFF282828)
    val darkText = Color(0xFFF5F5F5)
    val darkMuted = Color(0xFF9A9A9A)
    val darkSidebarMuted = Color(0xFFA3A3A3)
    val darkBorder = Color(0xFF383838)
    val darkAccent = Color(0xFF346BF1)
    val darkAccentForeground = Color(0xFFFFFFFF)
    val darkUpdateSurface = Color(0xFF121B34)
    val darkUpdateForeground = Color(0xFF51A2FF)
    val darkError = Color(0xFFFB414A)
    val darkErrorForeground = Color(0xFFFF6467)
    val darkErrorSurface = Color(0xFF301214)

    // T3 light (ladder/border steps lifted per the device-pass note above).
    val lightCanvas = Color(0xFFFCFCFC)
    val lightSurface = Color(0xFFFFFFFF)
    val lightSidebar = Color(0xFFF3F3F6)
    val lightAccentSurface = Color(0xFFEAEAF0)
    val lightMessageSurface = Color(0xFFDFDFE7)
    val lightInput = Color(0xFFC6C6D0)
    val lightText = Color(0xFF27272A)
    val lightMuted = Color(0xFF63636E)
    val lightAccentSurfaceForeground = Color(0xFF18181B)
    val lightBorder = Color(0xFFB9B9C2)
    val lightAccent = Color(0xFF1B4ED8)
    val lightAccentForeground = Color(0xFFFFFFFF)
    val lightUpdateSurface = Color(0xFFE0E6F7)
    val lightError = Color(0xFFFB2C36)
    val lightErrorForeground = Color(0xFFC10007)
    val lightErrorSurface = Color(0xFFFCEBEC)
}

/** The variant's 4dp-base spacing scale. */
object MinimalSpacing {
    val gutterXs: Dp = 4.dp
    val gutterSm: Dp = 8.dp
    val gutterMd: Dp = 12.dp
    val gutterLg: Dp = 16.dp
    val gutterXl: Dp = 24.dp
    val section: Dp = 20.dp
    val pageMargin: Dp = 16.dp
}

/**
 * The Minimal variant's fixed schemes — T3 Code's neutral default mapped
 * role-for-role onto MD3, no generator and no accent picker. Flat by
 * construction: no `surfaceTint` elevation, and every container step is one of
 * T3's own surface roles rather than an accent-tinted step.
 *
 * The container ladder is T3's surface order — sidebar/chrome/surface/
 * accentSurface/messageSurface/input — so an MD3 call site that asks for a
 * higher container step lands on the same colour T3 would paint.
 */
fun getMinimalColorScheme(isDark: Boolean): ColorScheme = if (isDark) {
    darkColorScheme(
        primary = MinimalColors.darkAccent,
        onPrimary = MinimalColors.darkAccentForeground,
        primaryContainer = MinimalColors.darkUpdateSurface,
        onPrimaryContainer = MinimalColors.darkUpdateForeground,
        secondary = MinimalColors.darkSidebarMuted,
        onSecondary = MinimalColors.darkCanvas,
        secondaryContainer = MinimalColors.darkAccentSurface,
        onSecondaryContainer = MinimalColors.darkText,
        tertiary = MinimalColors.darkSidebarMuted,
        onTertiary = MinimalColors.darkCanvas,
        tertiaryContainer = MinimalColors.darkAccentSurface,
        onTertiaryContainer = MinimalColors.darkText,
        error = MinimalColors.darkError,
        onError = MinimalColors.darkAccentForeground,
        errorContainer = MinimalColors.darkErrorSurface,
        onErrorContainer = MinimalColors.darkErrorForeground,
        background = MinimalColors.darkCanvas,
        onBackground = MinimalColors.darkText,
        surface = MinimalColors.darkSurface,
        onSurface = MinimalColors.darkText,
        surfaceVariant = MinimalColors.darkInput,
        onSurfaceVariant = MinimalColors.darkMuted,
        outline = MinimalColors.darkBorder,
        outlineVariant = MinimalColors.darkSidebarBorder,
        surfaceTint = Color.Transparent,
        surfaceContainerLowest = MinimalColors.darkSidebar,
        surfaceContainerLow = MinimalColors.darkChrome,
        surfaceContainer = MinimalColors.darkSurface,
        surfaceContainerHigh = MinimalColors.darkAccentSurface,
        surfaceContainerHighest = MinimalColors.darkMessageSurface,
        inverseSurface = MinimalColors.darkText,
        inverseOnSurface = MinimalColors.darkSurface,
        inversePrimary = MinimalColors.lightAccent,
        scrim = Color(0xFF000000),
    )
} else {
    lightColorScheme(
        primary = MinimalColors.lightAccent,
        onPrimary = MinimalColors.lightAccentForeground,
        primaryContainer = MinimalColors.lightUpdateSurface,
        onPrimaryContainer = MinimalColors.lightAccent,
        secondary = MinimalColors.lightMuted,
        onSecondary = MinimalColors.lightAccentForeground,
        secondaryContainer = MinimalColors.lightAccentSurface,
        onSecondaryContainer = MinimalColors.lightAccentSurfaceForeground,
        tertiary = MinimalColors.lightMuted,
        onTertiary = MinimalColors.lightAccentForeground,
        tertiaryContainer = MinimalColors.lightAccentSurface,
        onTertiaryContainer = MinimalColors.lightAccentSurfaceForeground,
        error = MinimalColors.lightError,
        onError = MinimalColors.lightAccentForeground,
        errorContainer = MinimalColors.lightErrorSurface,
        onErrorContainer = MinimalColors.lightErrorForeground,
        background = MinimalColors.lightCanvas,
        onBackground = MinimalColors.lightText,
        surface = MinimalColors.lightSurface,
        onSurface = MinimalColors.lightText,
        surfaceVariant = MinimalColors.lightAccentSurface,
        onSurfaceVariant = MinimalColors.lightMuted,
        outline = MinimalColors.lightBorder,
        outlineVariant = MinimalColors.lightBorder,
        surfaceTint = Color.Transparent,
        surfaceContainerLowest = MinimalColors.lightSurface,
        surfaceContainerLow = MinimalColors.lightSidebar,
        surfaceContainer = MinimalColors.lightAccentSurface,
        surfaceContainerHigh = MinimalColors.lightMessageSurface,
        surfaceContainerHighest = MinimalColors.lightInput,
        inverseSurface = MinimalColors.lightText,
        inverseOnSurface = MinimalColors.lightCanvas,
        inversePrimary = MinimalColors.darkAccent,
        scrim = Color(0xFF000000),
    )
}

/**
 * Minimal typography — the platform's own sans for every slot (T3 Code falls
 * back to `-apple-system, …, system-ui` for its chrome), so the variant ships
 * no bundled font and adds no expect/actual family slot. The identity is the
 * absence of tracking and of display shouting: every slot's letter spacing is
 * zeroed and the display/headline slots drop to Medium.
 */
val MinimalTypography: Typography
    @Composable get() = minimalTypography(JellyPlayTypography)

/** The pure builder behind [MinimalTypography] (the [variantTypography] pattern). */
internal fun minimalTypography(base: Typography): Typography =
    variantTypography(base, display = FontFamily.Default, body = FontFamily.Default) {
        copy(
            displayLarge = displayLarge.copy(fontWeight = FontWeight.Medium, letterSpacing = 0.sp),
            displayMedium = displayMedium.copy(fontWeight = FontWeight.Medium, letterSpacing = 0.sp),
            displaySmall = displaySmall.copy(fontWeight = FontWeight.Medium, letterSpacing = 0.sp),
            headlineLarge = headlineLarge.copy(fontWeight = FontWeight.Medium, letterSpacing = 0.sp),
            headlineMedium = headlineMedium.copy(fontWeight = FontWeight.Medium, letterSpacing = 0.sp),
            headlineSmall = headlineSmall.copy(fontWeight = FontWeight.Medium, letterSpacing = 0.sp),
            titleLarge = titleLarge.copy(letterSpacing = 0.sp),
            titleMedium = titleMedium.copy(letterSpacing = 0.sp),
            titleSmall = titleSmall.copy(letterSpacing = 0.sp),
            bodyLarge = bodyLarge.copy(letterSpacing = 0.sp),
            bodyMedium = bodyMedium.copy(letterSpacing = 0.sp),
            bodySmall = bodySmall.copy(letterSpacing = 0.sp),
            labelLarge = labelLarge.copy(letterSpacing = 0.sp),
            labelMedium = labelMedium.copy(letterSpacing = 0.sp),
            labelSmall = labelSmall.copy(letterSpacing = 0.sp),
        )
    }

/**
 * The variant's mono token — stream specs, server URLs and tabular playback
 * timestamps. MD3 has no mono slot, so consumers apply this style under the
 * Minimal variant the way they apply [ExpressiveMonoStyle] under Expressive.
 */
val MinimalMonoStyle: TextStyle
    @Composable get() = minimalMonoStyle(FontFamily.Monospace)

/** The pure builder behind [MinimalMonoStyle] (testable without composition). */
internal fun minimalMonoStyle(family: FontFamily): TextStyle = TextStyle(
    fontFamily = family,
    fontWeight = FontWeight.Normal,
    fontSize = 12.sp,
    lineHeight = 16.sp,
    letterSpacing = 0.sp,
)

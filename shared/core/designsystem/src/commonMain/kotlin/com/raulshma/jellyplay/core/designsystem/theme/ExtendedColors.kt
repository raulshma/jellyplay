package com.raulshma.jellyplay.core.designsystem.theme

import androidx.compose.foundation.border
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SwitchColors
import androidx.compose.material3.SwitchDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.pow

object SyncStatusColors {
    val synced = Color(0xFF4CAF50)
    val syncing = Color(0xFF2196F3)
    val else_ = Color(0xFFFFC107)
}

object StatusColors {
    val available = Color(0xFF4CAF50)
    val availableLight = Color(0xFF81C784)
    val pending = Color(0xFFFFA726)
    val pendingLight = Color(0xFFFFB74D)
    val requested = Color(0xFF42A5F5)
    val success = Color(0xFF4CAF50)
    val warning = Color(0xFFFF9800)
    val error = Color(0xFFEF5350)
    val info = Color(0xFF42A5F5)
    val debug = Color(0xFF78909C)
}

object RatingColors {
    val star = Color(0xFFFFC107)
}

object HdrColors {
    val hdr10Gold = Color(0xFFB8860B)
    val dolbyVisionGold = Color(0xFFFFD700)
}

object AmbientColors {
    val deepIndigo = Color(0xFF1a237e)
    val deepPurple = Color(0xFF4a148c)
    val deepTeal = Color(0xFF004d40)
    val deepRed = Color(0xFFb71c1c)
}

object CastColors {
    val connected = Color(0xFF4285F4)
    val indicator = Color(0xFF2ECC71)
}

val LocalExtendedColors = staticCompositionLocalOf { ExtendedColors() }

data class ExtendedColors(
    val statsOverlayText: Color = Color(0xFF8AB4F8),
    val hdrBadgeBackground: Color = Color(0xFF1A1A1A),
)

fun isLightColor(color: Color): Boolean =
    (color.red * 0.299f + color.green * 0.587f + color.blue * 0.114f) > 0.5f

/** WCAG relative luminance of an sRGB color (alpha ignored — callers blend first). */
internal fun relativeLuminance(color: Color): Double {
    fun linear(channel: Float): Double {
        val c = channel.toDouble()
        return if (c <= 0.04045) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
    }
    return 0.2126 * linear(color.red) + 0.7152 * linear(color.green) + 0.0722 * linear(color.blue)
}

/** WCAG contrast ratio (1.0–21.0) between two opaque sRGB colors. */
internal fun wcagContrastRatio(a: Color, b: Color): Double {
    val l1 = relativeLuminance(a)
    val l2 = relativeLuminance(b)
    return (maxOf(l1, l2) + 0.05) / (minOf(l1, l2) + 0.05)
}

/** Standard source-over compositing of [fg] over opaque [bg]. */
internal fun compositeOver(fg: Color, bg: Color): Color = Color(
    red = fg.red * fg.alpha + bg.red * (1f - fg.alpha),
    green = fg.green * fg.alpha + bg.green * (1f - fg.alpha),
    blue = fg.blue * fg.alpha + bg.blue * (1f - fg.alpha),
)

/** The [candidates] ink with the highest WCAG contrast over [container] composited on [base]. */
internal fun measuredContentColor(container: Color, base: Color, candidates: List<Color>): Color {
    val wash = compositeOver(container, base)
    return candidates.maxByOrNull { wcagContrastRatio(it, wash) } ?: candidates.first()
}

/**
 * Content ink that stays legible on the scheme's `primaryContainer` wash.
 *
 * Neither candidate ink wins universally: `onPrimaryContainer` is the paired
 * ink for opaque containers (Expressive dark's light-sky container needs its
 * dark-blue ink), but schemes whose container is a translucent accent wash
 * pair it with the accent itself (Soothing light ~3.3:1, Synthwave ~4.4:1),
 * where `onSurface` on the same wash passes easily. Both are measured against
 * the wash composited over [base] — the surface actually behind it — and the
 * higher-contrast ink wins.
 *
 * [base] must name that surface: the sheet's `surface` for pickers, or
 * [groupedItemContainerColor] where the wash sits directly on a grouped row.
 * A single fixed base measured the wrong surface at grouped-row call sites.
 */
@Composable
@ReadOnlyComposable
fun primaryContainerContentColor(
    base: Color = MaterialTheme.colorScheme.surface,
): Color = measuredContentColor(
    container = MaterialTheme.colorScheme.primaryContainer,
    base = base,
    candidates = listOf(MaterialTheme.colorScheme.onSurface, MaterialTheme.colorScheme.onPrimaryContainer),
)

/**
 * The `primaryContainer` wash painted as an opaque fill over [base].
 *
 * Painting the composite instead of the translucent token keeps the fill
 * identical to the color [primaryContainerContentColor] measured, so a
 * translucent container can never show ink chosen for a different backdrop.
 */
@Composable
@ReadOnlyComposable
fun primaryContainerFill(
    base: Color = MaterialTheme.colorScheme.surface,
): Color = compositeOver(MaterialTheme.colorScheme.primaryContainer, base)

/**
 * Ink for the group header's selected icon tile: `primary` at [alpha] over
 * [base]. The tile is a bare accent wash rather than `primaryContainer`, so it
 * measures `onSurface` against the accent itself instead of the paired
 * container ink.
 */
@Composable
@ReadOnlyComposable
fun accentWashContentColor(
    alpha: Float = 0.15f,
    base: Color = settingsGroupContainerColor(),
): Color = measuredContentColor(
    container = MaterialTheme.colorScheme.primary.copy(alpha = alpha),
    base = base,
    candidates = listOf(MaterialTheme.colorScheme.onSurface, MaterialTheme.colorScheme.primary),
)

/**
 * The one OFF-state ink for Settings switches.
 *
 * M3's default `outline` thumb collapses onto a track several schemes set to
 * the same hex (Soothing both modes, Minimal, Monochrome, Aurora: ~1.0–1.25:1).
 * The track takes `surfaceContainerHighest` and the thumb `onSurfaceVariant`,
 * which separates in every scheme (pinned by SettingsContainerContrastTest).
 * Every Settings switch must resolve its colors here — a second hand-fold of
 * this triple at a new site is the defect.
 */
@Composable
fun settingsSwitchColors(): SwitchColors = SwitchDefaults.colors(
    uncheckedTrackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
    uncheckedThumbColor = MaterialTheme.colorScheme.onSurfaceVariant,
    uncheckedBorderColor = MaterialTheme.colorScheme.outlineVariant,
)

val MaterialTheme.extendedColors: ExtendedColors
    @Composable
    @ReadOnlyComposable
    get() = LocalExtendedColors.current

val LocalIsLightTheme = staticCompositionLocalOf { false }

/**
 * The scrim color used behind on-video player chrome (control bars, overlays).
 *
 * Material 3's [androidx.compose.material3.ColorScheme.scrim] is always black in both light and
 * dark schemes, which forces a dark look even in light mode. For the player to respect the theme,
 * the scrim base flips: white in light mode (yielding a light translucent gradient behind controls,
 * paired with the dark `onSurface` text the controls already use) and black in dark mode (the
 * classic dark gradient behind light text). Overlay surfaces and pills derive their fills/borders
 * from the *foreground* counterpart — [playerOnScrim] — so they stay cohesive in either theme.
 */
@Composable
@ReadOnlyComposable
fun playerScrimColor(): Color =
    if (LocalIsLightTheme.current) Color.White else Color.Black

/**
 * The foreground color for on-video player chrome that sits on top of a [playerScrimColor] fill.
 * The inverse of the scrim: black-on-white in light mode, white-on-black in dark mode. Use this
 * for overlay text, icon tints, pill borders and translucent chip backgrounds.
 */
@Composable
@ReadOnlyComposable
fun playerOnScrim(): Color =
    if (LocalIsLightTheme.current) Color.Black else Color.White

/**
 * Container fill for grouped list rows, search-result rows, search fields, and similar outlined
 * items.
 *
 * Both modes return SOLID container-ladder steps so a row always separates from whatever sits
 * behind it (group surface, screen background, or a gradient backdrop): dark mode steps UP to
 * `surfaceContainerHigh` over the `surfaceContainerLow` group fill, light mode returns crisp
 * white (`surfaceContainerLowest`) over the `surfaceContainerLow` group fill. The previous
 * translucent `surfaceVariant` wash measured 1.00–1.08:1 against its backdrop in most schemes —
 * and on the gradient variants (Synthwave/Aurora) the separation changed with scroll position
 * as rows crossed the gradient. The solid step also subsumes the former
 * 0.75-alpha search-field callers' intent (never sliced by scrolled content beneath).
 */
@Composable
@ReadOnlyComposable
fun groupedItemContainerColor(): Color =
    if (LocalIsLightTheme.current) MaterialTheme.colorScheme.surfaceContainerLowest
    else MaterialTheme.colorScheme.surfaceContainerHigh

/**
 * Container fill for [com.raulshma.jellyplay.feature.settings.SettingsGroup]. Both modes use
 * `surfaceContainerLow`, one ladder step below the grouped rows' fill in each mode (white rows
 * on the low step in light mode, container-high rows on the low step in dark), paired with a
 * hairline border (and a drop shadow in light mode) at the call site. The previous light value
 * (`surfaceContainerLowest`, white) made rows inside a group the identical color to their
 * container — delineation rested entirely on the 1dp hairline.
 */
@Composable
@ReadOnlyComposable
fun settingsGroupContainerColor(): Color =
    MaterialTheme.colorScheme.surfaceContainerLow

/**
 * Hairline border used by search fields, the profile banner, and similar outlined surfaces.
 *
 * `onSurface` at low alpha reads fine in dark mode but vanishes against light surfaces; there we
 * use the M3 `outlineVariant` token, which is purpose-made for subtle-but-visible dividers against
 * light backgrounds.
 */
@Composable
@ReadOnlyComposable
fun hairlineBorderColor(): Color =
    if (LocalIsLightTheme.current) MaterialTheme.colorScheme.outlineVariant
    else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)

/**
 * A [Modifier.border] of [hairlineBorderColor] at [width] along [shape], applied only in light
 * mode — where grouped rows and outlined surfaces need a visible edge against white surfaces.
 * Dark mode returns the receiver unchanged, since the translucent container fills already read as
 * elevation there. Centralizes the `if (isLight) Modifier.border(1.dp, hairlineBorderColor(), shape)
 * else Modifier` shape that was open-coded at every grouped-row call site.
 */
@Composable
@ReadOnlyComposable
fun Modifier.lightModeHairlineBorder(
    shape: Shape,
    width: Dp = 1.dp,
): Modifier =
    if (LocalIsLightTheme.current) border(width, hairlineBorderColor(), shape) else this

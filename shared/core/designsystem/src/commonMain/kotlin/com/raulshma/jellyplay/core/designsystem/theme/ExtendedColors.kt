package com.raulshma.jellyplay.core.designsystem.theme

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.material3.ButtonColors
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CardColors
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SwitchColors
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.TextFieldColors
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
    /** Deep success green for light surfaces / saturated fills (passes where [success] fails on white). */
    val successDeep = Color(0xFF2E7D32)
    val warning = Color(0xFFFF9800)
    /** Deep warning orange for saturated fills (transcode badges). */
    val warningDeep = Color(0xFFEF6C00)
    val error = Color(0xFFEF5350)
    /** Saturated broadcast red for LIVE pills (white ink on it passes in every theme). */
    val liveRed = Color(0xFFFF0000)
    val info = Color(0xFF42A5F5)
    val debug = Color(0xFF78909C)
}

object RatingColors {
    val star = Color(0xFFFFC107)
    /** Community-score amber drawn over video/artwork (player OSD + pause overlay share it). */
    val starOnMedia = Color(0xFFFFCA28)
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

/**
 * Ink for content drawn directly on an artwork/backdrop gradient: black on a
 * light backdrop tone, white on a dark one. Fixed white is illegible whenever
 * the artwork (or the light-theme fallback) runs pale, and scheme `onSurface`
 * vanishes on the opposite stop — every on-artwork ink fold resolves here.
 */
fun backdropInkColor(base: Color): Color =
    if (isLightColor(base)) Color.Black else Color.White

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
 *
 * Display-only switches (`onCheckedChange = null`) render through their
 * DISABLED palette, so a site whose disabled thumb/track is deliberate
 * passes it through the parameters instead of restating `SwitchDefaults`
 * at the screen (which the switch-colors ratchet arm bans).
 */
@Composable
fun settingsSwitchColors(
    disabledUncheckedThumbColor: Color? = null,
    disabledUncheckedTrackColor: Color? = null,
): SwitchColors {
    val defaults = SwitchDefaults.colors()
    return SwitchDefaults.colors(
        uncheckedTrackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
        uncheckedThumbColor = MaterialTheme.colorScheme.onSurfaceVariant,
        uncheckedBorderColor = MaterialTheme.colorScheme.outlineVariant,
        disabledUncheckedThumbColor =
            disabledUncheckedThumbColor ?: defaults.disabledUncheckedThumbColor,
        disabledUncheckedTrackColor =
            disabledUncheckedTrackColor ?: defaults.disabledUncheckedTrackColor,
    )
}

/**
 * The one primary-action button paint: [primaryActionColor] fill with its
 * paired content ink (neutral CTA on Expressive, pinned or surface-step
 * elsewhere), so a screen never hand-folds the pair per button.
 */
@Composable
fun primaryButtonColors(): ButtonColors = ButtonDefaults.buttonColors(
    containerColor = LocalThemeAppearance.current.primaryActionColor(),
    contentColor = LocalThemeAppearance.current.primaryActionContentColor(),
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
 * The one house card paint: the [settingsGroupContainerColor] panel step.
 * Cards that need a custom content ink pass it through their own
 * `CardDefaults.cardColors(...)` instead.
 */
@Composable
fun settingsGroupCardColors(): CardColors = CardDefaults.cardColors(
    containerColor = settingsGroupContainerColor(),
)

/**
 * The translucent glass wash behind resting chips/pills/tags on themed surfaces:
 * black at 6% in light mode, white at 12% in dark mode. The fold behind the
 * standard chip resting fill — a second hand-fold of this pair at a new site
 * is the defect (GLOSSARY "Appearance tokens"). Sites whose legacy wash
 * differs (e.g. `onSurface` at 8%, Black 5%/White 10%) pass their own pair
 * explicitly as `legacyUnselected`; silently canonicalising them here would
 * restyle those sites (ADR-0024 decision 3).
 */
@Composable
@ReadOnlyComposable
fun glassChipWashColor(): Color = glassChipWashColorFor(LocalIsLightTheme.current)

/** Pure twin of [glassChipWashColor] for tests. */
fun glassChipWashColorFor(isLight: Boolean): Color =
    if (isLight) Color.Black.copy(alpha = 0.06f)
    else Color.White.copy(alpha = 0.12f)

/**
 * The one house filter-chip paint: container/content resolved through the
 * chip appearance tokens with the [glassChipWashColor] wash as the legacy
 * ACCENT resting fill, so a screen never hand-folds the four-part
 * `chipContainerColor`/`chipContentColor` quartet per chip. Sites whose
 * selected fill or content departs from the defaults (transparent resting
 * fills, custom selected washes) keep their explicit long form.
 */
@Composable
fun houseFilterChipColors(
    legacyUnselected: Color = glassChipWashColor(),
) = FilterChipDefaults.filterChipColors(
    containerColor = LocalThemeAppearance.current.chipContainerColor(
        selected = false,
        legacyUnselected = legacyUnselected,
    ),
    labelColor = LocalThemeAppearance.current.chipContentColor(selected = false),
    selectedContainerColor = LocalThemeAppearance.current.chipContainerColor(
        selected = true,
        legacyUnselected = legacyUnselected,
    ),
    selectedLabelColor = LocalThemeAppearance.current.chipContentColor(selected = true),
)

/**
 * The legacy accent paint shared by the player picker chips (quality,
 * speed, aspect, render, decoder, HDR, playback-mode, subtitle-style,
 * audio-effects, equalizer, live-option): a transparent resting fill,
 * the scheme primary at 18% when selected, primary label ink, and a
 * primary-at-40% selected border — every value resolved through the chip
 * appearance tokens so SURFACE_STEP rows restyle while ACCENT rows keep
 * the pre-token paints byte-for-byte. Sites whose legacy wash differs
 * (the Seerr sheets' `onSurface` at 8% / primary at 20%) keep their
 * explicit long form, as with [houseFilterChipColors].
 */
@Composable
fun legacyAccentFilterChipColors() = FilterChipDefaults.filterChipColors(
    selectedContainerColor = LocalThemeAppearance.current.chipContainerColor(
        selected = true,
        legacyUnselected = Color.Transparent,
        legacySelected = MaterialTheme.colorScheme.primary.copy(alpha = 0.18f),
    ),
    selectedLabelColor = LocalThemeAppearance.current.chipContentColor(
        selected = true,
        legacySelectedContent = MaterialTheme.colorScheme.primary,
    ),
)

/** The selected border paired with [legacyAccentFilterChipColors]. */
@Composable
fun legacyAccentFilterChipBorder(
    selected: Boolean,
    enabled: Boolean = true,
): BorderStroke = FilterChipDefaults.filterChipBorder(
    borderColor = Color.Transparent,
    selectedBorderColor = LocalThemeAppearance.current.chipSelectedBorderColor(
        MaterialTheme.colorScheme.primary.copy(alpha = 0.4f),
    ),
    enabled = enabled,
    selected = selected,
)

/**
 * M3's disabled-content alpha (`onSurface` at 38%) — [disabledContentColor]'s
 * pair constant, named so alpha-only consumers (a disabled tile's background
 * tint) never recover it by constructing a throwaway [Color].
 */
const val DISABLED_CONTENT_ALPHA: Float = 0.38f

/**
 * The one house text-field paint: focused/unfocused borders resolved through
 * the field appearance tokens, so a screen never repeats the two-resolver
 * pair per field. Sites with container paints keep their explicit long form;
 * a site whose only departure is the legacy unfocused wash passes it as
 * [legacyUnfocused]; null (the default) delegates to
 * `fieldUnfocusedBorderColor`'s own default — the historical
 * `outlineVariant` at 50% — so the wash value lives in exactly one fold.
 */
@Composable
fun houseTextFieldColors(
    legacyUnfocused: Color? = null,
): TextFieldColors = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = LocalThemeAppearance.current.fieldFocusedBorderColor(),
    unfocusedBorderColor = if (legacyUnfocused != null) {
        LocalThemeAppearance.current.fieldUnfocusedBorderColor(legacyUnfocused)
    } else {
        LocalThemeAppearance.current.fieldUnfocusedBorderColor()
    },
)

/**
 * The one disabled-content ink: `onSurface` at M3's 38% disabled alpha.
 * Every disabled row, label and tint resolves here — a second hand-fold of
 * the 0.38f pair at a new site is the defect.
 */
@Composable
@ReadOnlyComposable
fun disabledContentColor(): Color =
    MaterialTheme.colorScheme.onSurface.copy(alpha = DISABLED_CONTENT_ALPHA)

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
 * The faded outline-variant ink: `outlineVariant` at 30% — sheet section
 * dividers and hairline chip/tag borders both resolve here (a divider-named
 * fold governing a chip border would silently retune with divider tuning).
 * Divider sites whose legacy alpha differs (0.4f/0.5f) keep their explicit
 * pair under the faded-divider census instead of canonicalising to 30%.
 */
@Composable
@ReadOnlyComposable
fun fadedOutlineVariantColor(): Color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f)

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

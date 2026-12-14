package com.raulshma.jellyplay.core.designsystem.theme

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * @param previewColor a representative swatch for picker rows (V-57): each
 * variant's DEFAULT accent dark tone (Standard = the M3 baseline seed,
 * Monochrome a mid grey that reads on either theme), so the ten variants
 * are distinguishable without tapping each one.
 */
enum class ThemeVariant(val displayName: String, val previewColor: Color) {
    STANDARD("Standard", Color(0xFF6750A4)),
    SYNTHWAVE("Synthwave", Color(0xFFFF007F)),
    SOOTHING("Soothing", Color(0xFF6CACDE)),
    MONOCHROME("Monochrome", Color(0xFF9E9E9E)),
    VIVID("Vivid", Color(0xFFFF6B9D)),
    AURORA("Aurora", Color(0xFF6EE7B7)),
    SAKURA("Sakura", Color(0xFFF2A3BC)),
    VECTOR_POP("Vector Pop", Color(0xFF5B8DEF)),
    EXPRESSIVE("Expressive", Color(0xFF8EC4EC)),
    MINIMAL("Minimal", Color(0xFF346BF1));

    companion object {
        /** Parses a persisted variant string ("standard", "vector_pop", …), defaulting to [STANDARD]. */
        fun fromId(id: String?): ThemeVariant =
            entries.find { it.name.lowercase() == id?.lowercase() } ?: STANDARD
    }

    /**
     * Variants whose palettes and gradient backgrounds only read against dark
     * tones. They force the dark theme, making the light/dark picker inert —
     * every "is this variant dark no matter what" check should read this
     * instead of re-listing the members.
     */
    val isDarkLocked: Boolean get() = appearance.facts.isDarkLocked

    /**
     * Whether the OLED pure-black surface treatment may apply on top of this
     * variant — declared per variant in the appearance registry
     * ([ThemeAppearance.facts]); suppressed for the dark-locked gradients
     * (their backgrounds aren't pure black), for Soothing / Expressive (own
     * fixed tints) and for Monochrome (already implies OLED by itself).
     */
    val allowsOled: Boolean get() = appearance.facts.allowsOled

    /** Whether OLED surfaces are force-applied regardless of the OLED pref (Monochrome). */
    val forcesOled: Boolean get() = appearance.facts.forcesOled

    /**
     * Whether the stored OLED preference is actually applied for this
     * variant: forced rows always apply it; rows that disallow OLED never
     * do. Summary folds read this instead of the raw pref so a hub subtitle
     * never claims "OLED" on a variant that ignores the toggle.
     */
    fun oledApplied(oledMode: Boolean): Boolean = forcesOled || (oledMode && allowsOled)

    /** Whether changing the Contrast level alters this variant's scheme (see [AppearanceFacts.supportsContrastLevel]). */
    val supportsContrastLevel: Boolean get() = appearance.facts.supportsContrastLevel
}

/**
 * The daily theme rotation pick (the `daily_theme_rotation_enabled` pref):
 * while [rotationEnabled] is on, the effective variant is a deterministic
 * function of the local calendar day ([epochDay]) over every [ThemeVariant];
 * off, the [stored] variant applies. Pure and stateless — the same day
 * yields the same pick on every launch and every recomposition (no flicker,
 * no persisted pick to drift), and the splitmix64 day hash spreads the picks
 * so no variant is starved (`ThemeVariantTest` pins the window that covers
 * every variant). Callers own the clock: the shell
 * feeds `LocalDate.now().toEpochDay()` (the [com.raulshma.jellyplay.core.ui
 * .components.epochDayAt] seam) and both halves of the theme root — the
 * dark-locked derivation and the scheme pick — MUST read this one fold, so
 * a dark-locked daily pick forces the dark theme the same frame it paints.
 */
fun dailyThemeVariant(rotationEnabled: Boolean, stored: ThemeVariant, epochDay: Long): ThemeVariant {
    if (!rotationEnabled) return stored
    val variants = ThemeVariant.entries
    return variants[(splitmix64(epochDay) ushr 1).rem(variants.size.toLong()).toInt()]
}

/** splitmix64's finalizer over the day — the one hash the rotation uses. */
private fun splitmix64(seed: Long): Long {
    var z = seed - 0x61C8864680B583EBL
    z = (z xor (z shr 30)) * -0x40A7B892E31B1A47L
    z = (z xor (z shr 27)) * -0x6B2FB644ECCEEE15L
    return z xor (z shr 31)
}

/**
 * One selectable accent for a themed variant. Persisted as [id]; [lightColor]/
 * [darkColor] are swatch previews (and the seed roles the scheme builder uses).
 */
data class VariantAccent(
    val id: String,
    val label: String,
    val lightColor: Color,
    val darkColor: Color,
)

/**
 * The accent swatches selectable for this variant, or null when the variant has
 * no accent picker (Standard uses the global accent swatch; Monochrome,
 * Expressive and Minimal are fixed palettes). Synthwave/Soothing keep their
 * historical accent palettes; the four new variants own theirs in their theme
 * files.
 */
fun ThemeVariant.accentOptions(): List<VariantAccent>? = when (this) {
    ThemeVariant.SYNTHWAVE -> listOf(
        VariantAccent("magenta", "Magenta", Color(0xFFFF007F), Color(0xFFFF007F)),
        VariantAccent("cyan", "Cyan", Color(0xFF00F0FF), Color(0xFF00F0FF)),
        VariantAccent("violet", "Violet", Color(0xFF9D00FF), Color(0xFF9D00FF)),
        VariantAccent("orange", "Orange", Color(0xFFFF5E00), Color(0xFFFF5E00)),
    )
    ThemeVariant.SOOTHING -> listOf(
        VariantAccent("ocean", "Ocean", Color(0xFF1877F2), Color(0xFF6CACDE)),
        VariantAccent("lavender", "Lavender", Color(0xFF8B7FE8), Color(0xFFB4A7FF)),
        VariantAccent("sage", "Sage", Color(0xFF4CAF6E), Color(0xFF7ECFA0)),
        VariantAccent("coral", "Coral", Color(0xFFE85D5D), Color(0xFFFF8A80)),
        VariantAccent("amber", "Amber", Color(0xFFE8A43A), Color(0xFFFFD180)),
        VariantAccent("rose", "Rose", Color(0xFFE85A8A), Color(0xFFFF80AB)),
    )
    ThemeVariant.VIVID -> VividAccents
    ThemeVariant.AURORA -> AuroraAccents
    ThemeVariant.SAKURA -> SakuraAccents
    ThemeVariant.VECTOR_POP -> VectorPopAccents
    ThemeVariant.STANDARD, ThemeVariant.MONOCHROME, ThemeVariant.EXPRESSIVE, ThemeVariant.MINIMAL -> null
}

object ThemeVariantColors {
    val SYNTHWAVE_BACKGROUND = Color(0xFF0D061A)
    val SYNTHWAVE_BACKGROUND_END = Color(0xFF1B0B3A)
    val SYNTHWAVE_TINT = Color(0xFF160C2D).copy(alpha = 0.82f)
    val SYNTHWAVE_NAV_TINT = Color(0xFF160C2D).copy(alpha = 0.92f)
    val SYNTHWAVE_DETAIL_BG = Color(0xFF0C061A)

    val AURORA_BACKGROUND = Color(0xFF040A18)
    val AURORA_BACKGROUND_END = Color(0xFF0A2A33)
    val AURORA_TINT = Color(0xFF0C1B2E).copy(alpha = 0.82f)
    val AURORA_NAV_TINT = Color(0xFF0C1B2E).copy(alpha = 0.92f)
    val AURORA_DETAIL_BG = Color(0xFF050D1C)

    val SOOTHING_DARK_TINT = Color(0xFF161B22).copy(alpha = 0.88f)
    val SOOTHING_LIGHT_TINT = Color(0xFFFFFFFF).copy(alpha = 0.88f)
}

/**
 * The vertical gradient used as the synthwave app/detail background. Exposed
 * here so every caller (JellyPlayApp, MediaDetailScreen, SeerrDetailScreen,
 * ...) paints the same gradient without re-typing the hex tokens. Callers
 * should gate this on `ThemeVariant.SYNTHWAVE` and fall back to the M3
 * background colour otherwise.
 */
private val SynthwaveBackgroundBrush = Brush.verticalGradient(
    colors = listOf(ThemeVariantColors.SYNTHWAVE_BACKGROUND, ThemeVariantColors.SYNTHWAVE_BACKGROUND_END),
)

fun synthwaveBackgroundBrush(): Brush = SynthwaveBackgroundBrush

/**
 * The vertical gradient used as the Aurora app/detail background — a calm
 * night-sky blend from deep indigo to teal. Pair with
 * [ThemeVariant.backgroundBrush] so callers don't special-case variants by
 * name.
 */
private val AuroraBackgroundBrush = Brush.verticalGradient(
    colors = listOf(ThemeVariantColors.AURORA_BACKGROUND, ThemeVariantColors.AURORA_BACKGROUND_END),
)

fun auroraBackgroundBrush(): Brush = AuroraBackgroundBrush

/**
 * The full-bleed background brush for gradient variants (Synthwave, Aurora),
 * or null when the variant paints a plain M3 background colour. Callers should
 * paint this when non-null and fall back to `colorScheme.background` otherwise.
 */
fun ThemeVariant.backgroundBrush(): Brush? = appearance.backgroundBrush()

/**
 * GitHub-style five-step activity palette for the watch-progress heatmap.
 * Index 0 is the empty/lowest cell; index 4 is the most-active cell. The dark
 * and light variants mirror GitHub's own dark/light heatmap colours so the
 * heatmap stays legible in either theme.
 */
object HeatmapPalette {
    val dark: Array<Color> = arrayOf(
        Color(0xFF161B22),
        Color(0xFF0E4429),
        Color(0xFF006D32),
        Color(0xFF26A641),
        Color(0xFF39D353),
    )
    val light: Array<Color> = arrayOf(
        Color(0xFFEBEDF0),
        Color(0xFF9BE9A8),
        Color(0xFF40C463),
        Color(0xFF30A14E),
        Color(0xFF216E39),
    )
}

fun ThemeVariant.cardBorder(
    primary: Color = Color.Unspecified,
    secondary: Color = Color.Unspecified,
    outline: Color = Color.Unspecified,
): BorderStroke? = appearance.cardBorder(primary, secondary, outline)


/**
 * The detail-screens subset of [ThemeVariant.cardBorder], resolved from the
 * appearance row's detail specs (see [ThemeAppearance.detailCardBorder]):
 * Synthwave's gradient stroke, Soothing's hairline, Aurora's glow only when
 * [includeAurora] is set, Minimal's hairline — every other variant renders
 * no border, which is why detail surfaces can't call [ThemeVariant.cardBorder]
 * directly (that one borders all ten variants). The three detail sites that
 * pass `includeAurora = false` keep their historical no-border Aurora look.
 */
fun ThemeVariant.detailCardBorder(
    primary: Color,
    secondary: Color,
    outline: Color,
    includeAurora: Boolean = true,
): BorderStroke? = appearance.detailCardBorder(primary, secondary, outline, includeAurora)

@Composable
@ReadOnlyComposable
fun ThemeVariant.containerTint(defaultTint: Color): Color =
    appearance.containerTint(defaultTint)

@Composable
@ReadOnlyComposable
fun ThemeVariant.scaffoldContainerColor(defaultColor: Color): Color =
    appearance.scaffoldContainerColor(defaultColor)

@Composable
@ReadOnlyComposable
fun ThemeVariant.shadowElevation(defaultElevation: Dp = 8.dp): Dp =
    appearance.elevation.shadow ?: defaultElevation

@Composable
@ReadOnlyComposable
fun ThemeVariant.tonalElevation(defaultElevation: Dp = 4.dp): Dp =
    appearance.elevation.tonal ?: defaultElevation

@Composable
@ReadOnlyComposable
fun ThemeVariant.cardElevation(
    isPressed: Boolean = false,
    isTvFocused: Boolean = false,
    isTv: Boolean = false,
): Dp = when {
    isPressed -> 12.dp
    isTvFocused -> 16.dp
    isTv -> 12.dp
    else -> appearance.elevation.card ?: 4.dp
}
// NOTE: per-card drop shadows were removed from Home section cards for GPU
// performance; cards now rely on a 1px border (see cardBorder) instead. This
// helper is kept only for non-home callers that still want an elevation value.

package com.raulshma.jellyplay.core.model

import androidx.compose.runtime.Immutable
import kotlinx.serialization.Serializable

/**
 * The user's advanced appearance customization (Settings → Appearance →
 * Theme & display → Advanced customization, Power User gated): per-characteristic
 * overrides applied OVER the active variant's appearance row
 * (`ThemeAppearance.applyCustomization`, ADR-0024 amendment). Every field
 * defaults to [VariantDefault] — the shipped variant design — so an untouched
 * customization renders exactly the registry row. Persistence is the enum
 * NAME per field (the AppearancePreferenceSpecs rows).
 *
 * This supersedes ADR-0024's "no persisted key per characteristic" for these
 * nine bundle-level characteristics only: they are explicit user appearance
 * preferences composing over the variant (the chrome-floor rule now reads:
 * the variant sets the baseline, customization prefs restyle it on request,
 * and "Variant default" always returns to the row). Cards/radii literals,
 * colours beyond chip/primary fill kind, and per-site treatments stay
 * code-level tokens.
 */
@Immutable
@Serializable
data class AppearanceCustomization(
    val cornerRadius: CornerRadiusPreference = CornerRadiusPreference.VARIANT_DEFAULT,
    val borderStyle: BorderStylePreference = BorderStylePreference.VARIANT_DEFAULT,
    /** Flat-panel chrome bundle (hairline panels + opaque flat chrome). */
    val panelStyle: PanelStylePreference = PanelStylePreference.VARIANT_DEFAULT,
    val spacingScale: SpacingScalePreference = SpacingScalePreference.VARIANT_DEFAULT,
    val elevation: ElevationPreference = ElevationPreference.VARIANT_DEFAULT,
    val chipSelection: ChipSelectionPreference = ChipSelectionPreference.VARIANT_DEFAULT,
    val motionStyle: MotionStylePreference = MotionStylePreference.VARIANT_DEFAULT,
    val monoValues: MonoValuesPreference = MonoValuesPreference.VARIANT_DEFAULT,
    val titleWeight: TitleWeightPreference = TitleWeightPreference.VARIANT_DEFAULT,
    val primaryFill: PrimaryFillPreference = PrimaryFillPreference.VARIANT_DEFAULT,
) {
    /** Count of customized (non-variant-default) characteristics — the settings summary's number. */
    val customizedFieldCount: Int
        get() = listOf(
            cornerRadius != CornerRadiusPreference.VARIANT_DEFAULT,
            borderStyle != BorderStylePreference.VARIANT_DEFAULT,
            panelStyle != PanelStylePreference.VARIANT_DEFAULT,
            spacingScale != SpacingScalePreference.VARIANT_DEFAULT,
            elevation != ElevationPreference.VARIANT_DEFAULT,
            chipSelection != ChipSelectionPreference.VARIANT_DEFAULT,
            motionStyle != MotionStylePreference.VARIANT_DEFAULT,
            monoValues != MonoValuesPreference.VARIANT_DEFAULT,
            titleWeight != TitleWeightPreference.VARIANT_DEFAULT,
            primaryFill != PrimaryFillPreference.VARIANT_DEFAULT,
        ).count { it }

    /** True when every characteristic inherits the variant row (the shipped look). */
    val isVariantDefault: Boolean
        get() = customizedFieldCount == 0

    companion object {
        /** The all-inherit customization (every field at its variant default). */
        val VariantDefault = AppearanceCustomization()
    }
}

/** Corner radius bundle: construction style + the five radii + shape-scale opt-in. */
@Serializable
enum class CornerRadiusPreference(val displayName: String) {
    VARIANT_DEFAULT("Variant default"),
    SQUARE("Square"),
    TIGHT("Tight (4–16)"),
    BALANCED("Balanced (8–28)"),
    STANDARD("Standard (12–36)"),
    ROOMY("Roomy (16–44)"),
}

/** Card/detail/panel border bundle. */
@Serializable
enum class BorderStylePreference(val displayName: String) {
    VARIANT_DEFAULT("Variant default"),
    NONE("No borders"),
    SOFT("Soft"),
    HAIRLINE("Hairline"),
    STRONG("Strong"),
}

/**
 * Flat-panel bundle: the solid-hairline panel treatment (Minimal's look).
 * FLAT also forces the panel hairline on; LEGACY_CHROME removes it (site
 * legacy borders/elevation return).
 */
@Serializable
enum class PanelStylePreference(val displayName: String) {
    VARIANT_DEFAULT("Variant default"),
    FLAT("Flat panels"),
    LEGACY_CHROME("Legacy chrome"),
}

/** Spacing scale multiplier bundle over the variant's spacing tokens. */
@Serializable
enum class SpacingScalePreference(val displayName: String) {
    VARIANT_DEFAULT("Variant default"),
    COMPACT("Compact"),
    DEFAULT("Default"),
    ROOMY("Roomy"),
}

/** Elevation bundle (shadow/tonal/card tokens + flat-capsule chrome). */
@Serializable
enum class ElevationPreference(val displayName: String) {
    VARIANT_DEFAULT("Variant default"),
    FLAT("Flat"),
    SOFT("Soft"),
    RAISED("Raised"),
}

/** Selected-chip fill bundle. */
@Serializable
enum class ChipSelectionPreference(val displayName: String) {
    VARIANT_DEFAULT("Variant default"),
    ACCENT("Accent"),
    SURFACE_STEP("Surface"),
}

/** Motion posture bundle (independent of the Reduce Motion accessibility pref). */
@Serializable
enum class MotionStylePreference(val displayName: String) {
    VARIANT_DEFAULT("Variant default"),
    INSTANT("Instant"),
    STANDARD("Standard"),
    EXPRESSIVE("Expressive"),
}

/** Mono face for spec values/timestamps. */
@Serializable
enum class MonoValuesPreference(val displayName: String) {
    VARIANT_DEFAULT("Variant default"),
    ON("Mono"),
    OFF("System"),
}

/** Screen/section title weight bundle. */
@Serializable
enum class TitleWeightPreference(val displayName: String) {
    VARIANT_DEFAULT("Variant default"),
    MEDIUM("Medium"),
    BOLD("Bold"),
}

/** Primary Play-action fill bundle. */
@Serializable
enum class PrimaryFillPreference(val displayName: String) {
    VARIANT_DEFAULT("Variant default"),
    ACCENT("Accent"),
    NEUTRAL("Neutral"),
    FLAT_PANEL("Flat panel"),
}

package com.raulshma.jellyplay.core.designsystem.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.raulshma.jellyplay.core.model.AppearanceCustomization
import com.raulshma.jellyplay.core.model.BorderStylePreference
import com.raulshma.jellyplay.core.model.ChipSelectionPreference
import com.raulshma.jellyplay.core.model.CornerRadiusPreference
import com.raulshma.jellyplay.core.model.ElevationPreference
import com.raulshma.jellyplay.core.model.MonoValuesPreference
import com.raulshma.jellyplay.core.model.MotionStylePreference
import com.raulshma.jellyplay.core.model.PanelStylePreference
import com.raulshma.jellyplay.core.model.PrimaryFillPreference
import com.raulshma.jellyplay.core.model.SpacingScalePreference
import com.raulshma.jellyplay.core.model.TitleWeightPreference
import racra.compose.smooth_corner_rect_library.AbsoluteSmoothCornerShape

/**
 * Folds the user's advanced appearance customization OVER this variant row
 * (ADR-0024 amendment): each non-default field replaces its token bundle;
 * [AppearanceCustomization.VARIANT_DEFAULT] fields keep the row's shipped
 * values, so an all-default customization returns this row by identity.
 *
 * Bundle order matters where bundles overlap: borders first, then the
 * elevation bundle (FLAT ensures a panel hairline), then the explicit
 * panel-style choice last — an explicit panel choice always wins over the
 * elevation bundle's ensure. Spacing scale multiplies every spacing token
 * (scale steps and role overrides alike).
 *
 * The result is a fresh row (new corner-shape instances when radii change);
 * JellyPlayTheme remembers it on (variant, customization) so an untouched
 * customization costs one identity comparison.
 */
fun ThemeAppearance.applyCustomization(
    customization: AppearanceCustomization,
): ThemeAppearance {
    if (customization.isVariantDefault) return this

    // Poster corners follow the bundle's medium slot even off the shape
    // scale: cardFallbackShape is the poster shape on SMOOTH/SQUARE bundles,
    // so it must move with the bundle (square 0, standard smooth-20, roomy
    // smooth-28) instead of keeping the base row's legacy poster corner.
    val newCorners = when (customization.cornerRadius) {
        CornerRadiusPreference.VARIANT_DEFAULT -> corners
        CornerRadiusPreference.SQUARE -> CornerTokens(
            style = CornerStyle.SQUARE,
            radii = CornerRadii.Square,
            useShapeScale = false,
            customized = true,
            cardFallbackShape = RoundedCornerShape(0.dp),
            miniPlayerFallbackShape = corners.miniPlayerFallbackShape,
        )
        CornerRadiusPreference.TIGHT -> CornerTokens(
            style = CornerStyle.PLAIN,
            radii = CornerRadii(4.dp, 6.dp, 8.dp, 12.dp, 16.dp),
            useShapeScale = true,
            customized = true,
            cardFallbackShape = RoundedCornerShape(8.dp),
            miniPlayerFallbackShape = corners.miniPlayerFallbackShape,
        )
        CornerRadiusPreference.BALANCED -> CornerTokens(
            style = CornerStyle.PLAIN,
            radii = CornerRadii(8.dp, 12.dp, 16.dp, 24.dp, 28.dp),
            useShapeScale = true,
            customized = true,
            cardFallbackShape = RoundedCornerShape(16.dp),
            miniPlayerFallbackShape = corners.miniPlayerFallbackShape,
        )
        CornerRadiusPreference.STANDARD -> CornerTokens(
            style = CornerStyle.SMOOTH,
            radii = CornerRadii.Standard,
            useShapeScale = false,
            customized = true,
            // Direct construction, not the ShapeCache getter: the getter is
            // corner-style-aware and would capture the PREVIOUS row's square
            // mirror when a bundle flip recomputes mid-composition.
            cardFallbackShape = AbsoluteSmoothCornerShape(20.dp, 60),
            miniPlayerFallbackShape = corners.miniPlayerFallbackShape,
        )
        CornerRadiusPreference.ROOMY -> CornerTokens(
            style = CornerStyle.SMOOTH,
            radii = CornerRadii(16.dp, 20.dp, 28.dp, 36.dp, 44.dp),
            useShapeScale = false,
            customized = true,
            cardFallbackShape = AbsoluteSmoothCornerShape(28.dp, 60),
            miniPlayerFallbackShape = corners.miniPlayerFallbackShape,
        )
    }

    var newFloatingChrome = floatingChrome
    val hairline = CardBorderSpec(1.dp, BorderColorKind.OUTLINE)
    var newBorders = when (customization.borderStyle) {
        BorderStylePreference.VARIANT_DEFAULT -> borders
        BorderStylePreference.NONE -> {
            newFloatingChrome = newFloatingChrome.copy(borderKind = ChromeBorderKind.NONE)
            borders.copy(
                card = null,
                detailCard = null,
                auroraDetailCard = null,
                authCard = null,
                panelHairlineWidth = null,
                panelHairlineExplicitNone = true,
                fieldUnfocusedKind = FieldUnfocusedKind.NONE,
            )
        }
        BorderStylePreference.SOFT -> {
            newFloatingChrome = newFloatingChrome.copy(borderKind = ChromeBorderKind.GHOST, borderWidth = null)
            borders.copy(
                card = CardBorderSpec(1.dp, BorderColorKind.OUTLINE, alpha = 0.3f),
                detailCard = null,
                auroraDetailCard = null,
                authCard = null,
                panelHairlineWidth = null,
                panelHairlineExplicitNone = false,
            )
        }
        BorderStylePreference.HAIRLINE -> {
            newFloatingChrome = newFloatingChrome.copy(
                borderKind = ChromeBorderKind.HAIRLINE_SOLID,
                borderWidth = 1.dp,
            )
            borders.copy(
                card = hairline,
                detailCard = hairline,
                auroraDetailCard = hairline,
                authCard = hairline,
                panelHairlineWidth = 1.dp,
                panelHairlineAlpha = 1f,
                panelHairlineExplicitNone = false,
                fieldUnfocusedKind = FieldUnfocusedKind.HAIRLINE_SOLID,
            )
        }
        BorderStylePreference.STRONG -> {
            newFloatingChrome = newFloatingChrome.copy(
                borderKind = ChromeBorderKind.HAIRLINE_SOLID,
                borderWidth = 2.dp,
            )
            borders.copy(
                card = CardBorderSpec(2.dp, BorderColorKind.OUTLINE),
                detailCard = CardBorderSpec(2.dp, BorderColorKind.OUTLINE),
                auroraDetailCard = CardBorderSpec(2.dp, BorderColorKind.OUTLINE),
                authCard = CardBorderSpec(2.dp, BorderColorKind.OUTLINE),
                panelHairlineWidth = 1.dp,
                panelHairlineAlpha = 1f,
                panelHairlineExplicitNone = false,
                fieldUnfocusedKind = FieldUnfocusedKind.HAIRLINE_SOLID,
            )
        }
    }

    var newElevation = elevation
    when (customization.elevation) {
        ElevationPreference.VARIANT_DEFAULT -> Unit
        ElevationPreference.FLAT -> {
            newElevation = ElevationTokens(shadow = 0.dp, tonal = 0.dp, card = 0.dp)
            newFloatingChrome = newFloatingChrome.copy(flatCapsules = true)
            if (newBorders.panelHairlineWidth == null) {
                newBorders = newBorders.copy(
                    panelHairlineWidth = 1.dp,
                    panelHairlineAlpha = 1f,
                    panelHairlineExplicitNone = false,
                )
            }
        }
        ElevationPreference.SOFT -> {
            newElevation = ElevationTokens(shadow = 4.dp, tonal = 2.dp, card = 2.dp)
            newFloatingChrome = newFloatingChrome.copy(flatCapsules = false)
        }
        ElevationPreference.RAISED -> {
            newElevation = ElevationTokens(shadow = 8.dp, tonal = 4.dp, card = 6.dp)
            newFloatingChrome = newFloatingChrome.copy(flatCapsules = false)
        }
    }

    // The explicit panel choice wins over the bundles above.
    newBorders = when (customization.panelStyle) {
        PanelStylePreference.VARIANT_DEFAULT -> newBorders
        PanelStylePreference.FLAT -> newBorders.copy(
            panelHairlineWidth = 1.dp,
            panelHairlineAlpha = 1f,
            panelHairlineExplicitNone = false,
        )
        PanelStylePreference.LEGACY_CHROME -> newBorders.copy(panelHairlineWidth = null)
    }
    if (customization.panelStyle == PanelStylePreference.LEGACY_CHROME) {
        newFloatingChrome = newFloatingChrome.copy(flatCapsules = false)
    }

    val spacingFactor = when (customization.spacingScale) {
        SpacingScalePreference.VARIANT_DEFAULT,
        SpacingScalePreference.DEFAULT -> 1f
        SpacingScalePreference.COMPACT -> 0.875f
        SpacingScalePreference.ROOMY -> 1.25f
    }
    val newSpacing = if (spacingFactor == 1f) {
        spacing
    } else {
        fun Dp.scaled(): Dp = this * spacingFactor
        SpacingTokens(
            xs = spacing.xs.scaled(),
            sm = spacing.sm.scaled(),
            md = spacing.md.scaled(),
            lg = spacing.lg.scaled(),
            xl = spacing.xl.scaled(),
            section = spacing.section.scaled(),
            pageMargin = spacing.pageMargin.scaled(),
            itemSpacingOverride = spacing.itemSpacingOverride?.scaled(),
            dockTopPadding = spacing.dockTopPadding?.scaled(),
            playerInset = spacing.playerInset?.scaled(),
            sheetHeaderInset = spacing.sheetHeaderInset?.scaled(),
            groupPaddingHorizontal = spacing.groupPaddingHorizontal?.scaled(),
            groupPaddingVertical = spacing.groupPaddingVertical?.scaled(),
            dialogPadding = spacing.dialogPadding?.scaled(),
        )
    }

    val newChips = when (customization.chipSelection) {
        ChipSelectionPreference.VARIANT_DEFAULT -> chips
        ChipSelectionPreference.ACCENT -> chips.copy(selectionFill = SelectionFillKind.ACCENT)
        ChipSelectionPreference.SURFACE_STEP -> chips.copy(selectionFill = SelectionFillKind.SURFACE_STEP)
    }

    val newMotion = when (customization.motionStyle) {
        MotionStylePreference.VARIANT_DEFAULT -> motion
        MotionStylePreference.INSTANT -> MotionTokens(MotionLevel.INSTANT)
        // An INSTANT row (Minimal) cannot opt back into motion: the variant
        // IS the instant look (ADR-0023 §5). Customization may make a row
        // instant, never the reverse.
        MotionStylePreference.STANDARD -> if (motion.instant) motion else MotionTokens(MotionLevel.RESTRAINED)
        // EXPRESSIVE is the dial's upper level (ADR-0025 decision 18): any
        // non-instant row may opt up; an INSTANT row stays instant.
        MotionStylePreference.EXPRESSIVE -> if (motion.instant) motion else MotionTokens(MotionLevel.EXPRESSIVE)
    }

    val newTypography = typography.copy(
        monoKind = when (customization.monoValues) {
            MonoValuesPreference.VARIANT_DEFAULT -> typography.monoKind
            MonoValuesPreference.ON -> MonoKind.MINIMAL
            MonoValuesPreference.OFF -> MonoKind.NONE
        },
        screenTitleWeight = when (customization.titleWeight) {
            TitleWeightPreference.VARIANT_DEFAULT -> typography.screenTitleWeight
            TitleWeightPreference.MEDIUM -> FontWeight.Medium
            TitleWeightPreference.BOLD -> FontWeight.Bold
        },
        sectionTitleWeight = when (customization.titleWeight) {
            TitleWeightPreference.VARIANT_DEFAULT -> typography.sectionTitleWeight
            TitleWeightPreference.MEDIUM -> FontWeight.Medium
            TitleWeightPreference.BOLD -> FontWeight.SemiBold
        },
    )

    val newPrimaryAction = primaryAction.copy(
        kind = when (customization.primaryFill) {
            PrimaryFillPreference.VARIANT_DEFAULT -> primaryAction.kind
            PrimaryFillPreference.ACCENT -> PrimaryActionKind.SCHEME
            PrimaryFillPreference.NEUTRAL -> PrimaryActionKind.NEUTRAL_CTA
            PrimaryFillPreference.FLAT_PANEL -> PrimaryActionKind.SURFACE_STEP
        },
    )

    return ThemeAppearance(
        variant = variant,
        facts = facts,
        corners = newCorners,
        borders = newBorders,
        elevation = newElevation,
        spacing = newSpacing,
        chips = newChips,
        floatingChrome = newFloatingChrome,
        typography = newTypography,
        primaryAction = newPrimaryAction,
        player = player,
        chromeExtras = chromeExtras,
        motion = newMotion,
        backdropBrushKind = backdropBrushKind,
        detailBackdropKind = detailBackdropKind,
        tintKind = tintKind,
        scaffoldTransparent = scaffoldTransparent,
        oledEligible = oledEligible,
        fixedDarkScheme = fixedDarkScheme,
        pinnedScheme = pinnedScheme,
        colorSchemeBuilder = colorSchemeBuilder,
        typographyBuilder = typographyBuilder,
    )
}

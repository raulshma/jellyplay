package com.raulshma.jellyplay.core.designsystem.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.text.font.FontWeight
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
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import racra.compose.smooth_corner_rect_library.AbsoluteSmoothCornerShape

/**
 * Pins the customization fold (ADR-0024 amendment): variant-default fields
 * keep the registry row byte-for-byte (identity for the all-default bundle),
 * each bundle replaces exactly its token group, and the overlap order is
 * borders → elevation → explicit panel style.
 */
class AppearanceCustomizationApplyTest {

    private val minimal = ThemeVariant.MINIMAL.appearance
    private val standard = ThemeVariant.STANDARD.appearance

    @Test
    fun `all-default customization returns the row by identity`() {
        ThemeVariant.entries.forEach { variant ->
            assertSame(variant.appearance, variant.appearance.applyCustomization(AppearanceCustomization()))
        }
    }

    @Test
    fun `corner radius bundles replace style radii and scale opt-in`() {
        // Base rows are not customized: the home card-radius pref may compose.
        assertFalse(standard.corners.customized)
        assertFalse(minimal.corners.customized)

        val square = standard.applyCustomization(
            AppearanceCustomization(cornerRadius = CornerRadiusPreference.SQUARE),
        )
        assertEquals(CornerStyle.SQUARE, square.corners.style)
        assertEquals(CornerRadii.Square, square.corners.radii)
        assertFalse(square.corners.useShapeScale)
        assertTrue(square.corners.customized)
        // Posters square off through the bundle's card fallback.
        assertEquals(RoundedCornerShape(0.dp), square.corners.cardFallbackShape)
        assertEquals(
            square.corners.cardFallbackShape,
            square.shape(AppearanceShape.MEDIUM, square.corners.cardFallbackShape),
        )

        val tight = standard.applyCustomization(
            AppearanceCustomization(cornerRadius = CornerRadiusPreference.TIGHT),
        )
        assertEquals(CornerStyle.PLAIN, tight.corners.style)
        assertEquals(CornerRadii(4.dp, 6.dp, 8.dp, 12.dp, 16.dp), tight.corners.radii)
        assertTrue(tight.corners.useShapeScale)
        assertTrue(tight.corners.customized)
        assertEquals(tight.corners.smallShape, tight.shape(AppearanceShape.SMALL, tight.corners.cardFallbackShape))
        // Poster corner is the bundle's medium slot.
        assertEquals(tight.corners.mediumShape, tight.shape(AppearanceShape.MEDIUM, tight.corners.cardFallbackShape))

        val balanced = minimal.applyCustomization(
            AppearanceCustomization(cornerRadius = CornerRadiusPreference.BALANCED),
        )
        assertEquals(CornerRadii(8.dp, 12.dp, 16.dp, 24.dp, 28.dp), balanced.corners.radii)
        assertTrue(balanced.corners.customized)
        assertEquals(balanced.corners.mediumShape, balanced.shape(AppearanceShape.MEDIUM, balanced.corners.cardFallbackShape))

        val standardBundle = standard.applyCustomization(
            AppearanceCustomization(cornerRadius = CornerRadiusPreference.STANDARD),
        )
        assertTrue(standardBundle.corners.customized)
        // Off the shape scale the poster follows the bundle's medium (20dp smooth).
        assertEquals(AbsoluteSmoothCornerShape(20.dp, 60), standardBundle.corners.cardFallbackShape)

        val roomy = minimal.applyCustomization(
            AppearanceCustomization(cornerRadius = CornerRadiusPreference.ROOMY),
        )
        assertEquals(CornerStyle.SMOOTH, roomy.corners.style)
        assertFalse(roomy.corners.useShapeScale)
        assertTrue(roomy.corners.customized)
        assertEquals(AbsoluteSmoothCornerShape(28.dp, 60), roomy.corners.cardFallbackShape)
        // Off the shape scale, component shape() calls fall back to legacy.
        assertEquals(
            roomy.corners.cardFallbackShape,
            roomy.shape(AppearanceShape.SMALL, roomy.corners.cardFallbackShape),
        )
    }

    @Test
    fun `border bundles replace card detail and hairline specs`() {
        val none = minimal.applyCustomization(
            AppearanceCustomization(borderStyle = BorderStylePreference.NONE),
        )
        assertNull(none.borders.card)
        assertNull(none.borders.detailCard)
        assertNull(none.borders.auroraDetailCard)
        assertNull(none.borders.authCard)
        assertNull(none.borders.panelHairlineWidth)
        assertTrue(none.borders.panelHairlineExplicitNone)
        assertEquals(FieldUnfocusedKind.NONE, none.borders.fieldUnfocusedKind)
        assertEquals(ChromeBorderKind.NONE, none.floatingChrome.borderKind)
        assertFalse(none.flatPanels)

        val soft = minimal.applyCustomization(
            AppearanceCustomization(borderStyle = BorderStylePreference.SOFT),
        )
        assertEquals(CardBorderSpec(1.dp, BorderColorKind.OUTLINE, alpha = 0.3f), soft.borders.card)
        assertNull(soft.borders.panelHairlineWidth)

        val hairline = standard.applyCustomization(
            AppearanceCustomization(borderStyle = BorderStylePreference.HAIRLINE),
        )
        assertEquals(CardBorderSpec(1.dp, BorderColorKind.OUTLINE), hairline.borders.card)
        assertEquals(CardBorderSpec(1.dp, BorderColorKind.OUTLINE), hairline.borders.detailCard)
        assertEquals(1.dp, hairline.borders.panelHairlineWidth)
        assertTrue(hairline.flatPanels)
        assertFalse(hairline.borders.panelHairlineExplicitNone)
        assertEquals(CardBorderSpec(1.dp, BorderColorKind.OUTLINE), hairline.borders.authCard)
        assertEquals(FieldUnfocusedKind.HAIRLINE_SOLID, hairline.borders.fieldUnfocusedKind)
        assertEquals(ChromeBorderKind.HAIRLINE_SOLID, hairline.floatingChrome.borderKind)
        assertEquals(1.dp, hairline.floatingChrome.borderWidth)

        val strong = standard.applyCustomization(
            AppearanceCustomization(borderStyle = BorderStylePreference.STRONG),
        )
        assertEquals(2.dp, strong.borders.card?.width)
        assertEquals(2.dp, strong.borders.detailCard?.width)
        assertEquals(2.dp, strong.borders.auroraDetailCard?.width)
        assertEquals(2.dp, strong.borders.authCard?.width)
        assertEquals(ChromeBorderKind.HAIRLINE_SOLID, strong.floatingChrome.borderKind)
        assertEquals(2.dp, strong.floatingChrome.borderWidth)
        // Soft drops panel hairlines to legacy (no explicit-none), ghost chrome.
        val softChrome = minimal.applyCustomization(
            AppearanceCustomization(borderStyle = BorderStylePreference.SOFT),
        )
        assertFalse(softChrome.borders.panelHairlineExplicitNone)
        assertEquals(ChromeBorderKind.GHOST, softChrome.floatingChrome.borderKind)
    }

    @Test
    fun `bundleBorder removes under none, normalizes width under solid rows, keeps legacy elsewhere`() {
        val legacy = androidx.compose.foundation.BorderStroke(3.dp, androidx.compose.ui.graphics.Color.Red)
        // Untouched STANDARD row: legacy passes through by identity.
        assertSame(legacy, standard.bundleBorder(legacy))
        // Minimal's shipped row is HAIRLINE_SOLID: its width normalizes to 1dp hairline.
        val minimalStroke = minimal.bundleBorder(legacy)
        assertEquals(1.dp, minimalStroke?.width)
        assertEquals(legacy.brush, minimalStroke?.brush)
        // Hairline bundle on STANDARD: same 1dp normalization.
        val hairline = standard.applyCustomization(
            AppearanceCustomization(borderStyle = BorderStylePreference.HAIRLINE),
        )
        assertEquals(1.dp, hairline.bundleBorder(legacy)?.width)
        // Strong bundle: 2dp.
        val strong = standard.applyCustomization(
            AppearanceCustomization(borderStyle = BorderStylePreference.STRONG),
        )
        assertEquals(2.dp, strong.bundleBorder(legacy)?.width)
        // None bundle: no stroke at all.
        val none = minimal.applyCustomization(
            AppearanceCustomization(borderStyle = BorderStylePreference.NONE),
        )
        assertNull(none.bundleBorder(legacy))
    }

    @Test
    fun `elevation flat bundle takes hairline and flat capsules, panel choice wins last`() {
        val flat = standard.applyCustomization(
            AppearanceCustomization(elevation = ElevationPreference.FLAT),
        )
        assertEquals(ElevationTokens(0.dp, 0.dp, 0.dp), flat.elevation)
        assertTrue(flat.floatingChrome.flatCapsules)
        assertEquals(1.dp, flat.borders.panelHairlineWidth)
        assertTrue(flat.flatPanels)

        // Explicit LEGACY_CHROME beats the FLAT bundle's ensure (documented order).
        val flatLegacy = standard.applyCustomization(
            AppearanceCustomization(
                elevation = ElevationPreference.FLAT,
                panelStyle = PanelStylePreference.LEGACY_CHROME,
            ),
        )
        assertNull(flatLegacy.borders.panelHairlineWidth)
        assertFalse(flatLegacy.floatingChrome.flatCapsules)
        assertEquals(ElevationTokens(0.dp, 0.dp, 0.dp), flatLegacy.elevation)

        val raised = minimal.applyCustomization(
            AppearanceCustomization(elevation = ElevationPreference.RAISED),
        )
        assertEquals(ElevationTokens(8.dp, 4.dp, 6.dp), raised.elevation)
        assertFalse(raised.floatingChrome.flatCapsules)
    }

    @Test
    fun `border bundle chrome survives elevation bundles`() {
        // HAIRLINE + FLAT: flat capsules, but the hairline chrome stays.
        val hairlineFlat = standard.applyCustomization(
            AppearanceCustomization(
                borderStyle = BorderStylePreference.HAIRLINE,
                elevation = ElevationPreference.FLAT,
            ),
        )
        assertTrue(hairlineFlat.floatingChrome.flatCapsules)
        assertEquals(ChromeBorderKind.HAIRLINE_SOLID, hairlineFlat.floatingChrome.borderKind)
        assertEquals(1.dp, hairlineFlat.floatingChrome.borderWidth)

        // STRONG + RAISED: raised capsules keep the 2dp solid chrome.
        val strongRaised = standard.applyCustomization(
            AppearanceCustomization(
                borderStyle = BorderStylePreference.STRONG,
                elevation = ElevationPreference.RAISED,
            ),
        )
        assertFalse(strongRaised.floatingChrome.flatCapsules)
        assertEquals(ChromeBorderKind.HAIRLINE_SOLID, strongRaised.floatingChrome.borderKind)
        assertEquals(2.dp, strongRaised.floatingChrome.borderWidth)

        // NONE + SOFT: none chrome is not resurrected by the elevation fold.
        val noneSoft = minimal.applyCustomization(
            AppearanceCustomization(
                borderStyle = BorderStylePreference.NONE,
                elevation = ElevationPreference.SOFT,
            ),
        )
        assertEquals(ChromeBorderKind.NONE, noneSoft.floatingChrome.borderKind)
    }

    @Test
    fun `panel flat forces the hairline on a soft-border row`() {
        val applied = standard.applyCustomization(
            AppearanceCustomization(
                borderStyle = BorderStylePreference.SOFT,
                panelStyle = PanelStylePreference.FLAT,
            ),
        )
        assertEquals(1.dp, applied.borders.panelHairlineWidth)
        assertTrue(applied.flatPanels)
        assertEquals(0.3f, applied.borders.card?.alpha)
    }

    @Test
    fun `spacing scale multiplies scale steps and role overrides`() {
        val roomy = minimal.applyCustomization(
            AppearanceCustomization(spacingScale = SpacingScalePreference.ROOMY),
        )
        assertEquals(minimal.spacing.section * 1.25f, roomy.spacing.section)
        assertEquals(minimal.spacing.pageMargin * 1.25f, roomy.spacing.pageMargin)
        assertEquals(minimal.spacing.itemSpacingOverride!! * 1.25f, roomy.spacing.itemSpacingOverride)
        assertEquals(minimal.spacing.dialogPadding!! * 1.25f, roomy.spacing.dialogPadding)

        val compact = minimal.applyCustomization(
            AppearanceCustomization(spacingScale = SpacingScalePreference.COMPACT),
        )
        assertEquals(minimal.spacing.section * 0.875f, compact.spacing.section)

        // Other token groups untouched by the spacing bundle.
        assertEquals(minimal.corners.radii, compact.corners.radii)
        assertEquals(minimal.chips, compact.chips)
    }

    @Test
    fun `chip mono title motion and primary bundles replace only their group`() {
        val applied = standard.applyCustomization(
            AppearanceCustomization(
                chipSelection = ChipSelectionPreference.SURFACE_STEP,
                monoValues = MonoValuesPreference.ON,
                titleWeight = TitleWeightPreference.MEDIUM,
                motionStyle = MotionStylePreference.INSTANT,
                primaryFill = PrimaryFillPreference.FLAT_PANEL,
            ),
        )
        assertEquals(SelectionFillKind.SURFACE_STEP, applied.chips.selectionFill)
        assertEquals(MonoKind.MINIMAL, applied.typography.monoKind)
        assertEquals(FontWeight.Medium, applied.typography.screenTitleWeight)
        assertEquals(FontWeight.Medium, applied.typography.sectionTitleWeight)
        assertEquals(MotionLevel.INSTANT, applied.motion.level)
        assertTrue(applied.motion.instant)
        assertEquals(PrimaryActionKind.SURFACE_STEP, applied.primaryAction.kind)
        // Base-row values the bundles do not name survive.
        assertEquals(standard.corners.radii, applied.corners.radii)
        assertEquals(standard.player, applied.player)
        assertEquals(standard.facts, applied.facts)

        val bold = minimal.applyCustomization(
            AppearanceCustomization(titleWeight = TitleWeightPreference.BOLD),
        )
        assertEquals(FontWeight.Bold, bold.typography.screenTitleWeight)
        assertEquals(FontWeight.SemiBold, bold.typography.sectionTitleWeight)

        val neutral = minimal.applyCustomization(
            AppearanceCustomization(primaryFill = PrimaryFillPreference.NEUTRAL),
        )
        assertEquals(PrimaryActionKind.NEUTRAL_CTA, neutral.primaryAction.kind)
    }

    @Test
    fun `standard motion cannot un-instant an instant row`() {
        // Minimal IS the instant look (ADR-0023 §5): the STANDARD bundle
        // must not opt it back into motion.
        val minimalStandard = minimal.applyCustomization(
            AppearanceCustomization(motionStyle = MotionStylePreference.STANDARD),
        )
        assertEquals(MotionLevel.INSTANT, minimalStandard.motion.level)
        assertTrue(minimalStandard.motion.instant)

        // A DEFAULT-motion row still takes the STANDARD bundle.
        val standardStandard = standard.applyCustomization(
            AppearanceCustomization(motionStyle = MotionStylePreference.STANDARD),
        )
        assertEquals(MotionLevel.RESTRAINED, standardStandard.motion.level)
    }

    @Test
    fun `expressive motion opts a restrained row up but never un-instants minimal`() {
        // ADR-0025 decision 18: the dial's upper level.
        val standardExpressive = standard.applyCustomization(
            AppearanceCustomization(motionStyle = MotionStylePreference.EXPRESSIVE),
        )
        assertEquals(MotionLevel.EXPRESSIVE, standardExpressive.motion.level)

        val minimalExpressive = minimal.applyCustomization(
            AppearanceCustomization(motionStyle = MotionStylePreference.EXPRESSIVE),
        )
        assertEquals(MotionLevel.INSTANT, minimalExpressive.motion.level)
        assertTrue(minimalExpressive.motion.instant)
    }
}

package com.raulshma.jellyplay.core.designsystem.theme

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * Pins the appearance token table (ADR-0024): every variant declares its
 * characteristics — corners, borders, elevation, spacing, chips, floating
 * chrome, typography extras, primary actions, player chrome, motion — in
 * its single registry row, and components read tokens instead of the enum.
 *
 *  - registry completeness: every variant resolves to a row that names
 *    itself, rows are stable singletons, and adding a variant without a
 *    row is a compile error (the exhaustive `when`), not a silent default;
 *  - Minimal's full look (T3 Code's unthemed default, ADR-0023) as tokens;
 *  - Expressive's design tokens as tokens;
 *  - STANDARD defaults reproduce the legacy component behaviour, and the
 *    accent variants (Synthwave…Vector Pop) declare only what differs from
 *    them — everything else inherits the legacy defaults by construction;
 *  - the pure resolver folds (shape slots, grouped shapes, transport,
 *    border specs) match the pre-token per-site branches role-for-role.
 *
 * Composable resolvers without pure twins (mono style, primary-action
 * fill) are exercised through the features' jvmTest lanes, not here;
 * resolvers with pure twins (chip folds, transport folds, flat-panel
 * elevation) are pinned here through those twins.
 */
class ThemeAppearanceTest {

    // ── registry completeness ───────────────────────────────────────────────

    @Test
    fun `every variant resolves to a row naming itself`() {
        ThemeVariant.entries.forEach { variant ->
            assertEquals(variant, variant.appearance.variant)
        }
    }

    @Test
    fun `rows are stable singletons`() {
        ThemeVariant.entries.forEach { variant ->
            assertSame(variant.appearance, variant.appearance)
        }
        assertEquals(10, ThemeVariant.entries.size)
    }

    // ── Minimal row (ADR-0023 look as tokens) ───────────────────────────────

    @Test
    fun `minimal corners are the plain T3 radius scale on the shape scale`() {
        val corners = ThemeVariant.MINIMAL.appearance.corners
        assertEquals(CornerStyle.PLAIN, corners.style)
        assertTrue(corners.useShapeScale)
        assertEquals(
            CornerRadii(4.dp, 6.dp, 8.dp, 12.dp, 16.dp),
            corners.radii,
        )
        // Shape slots resolve to the plain shapes; the fallback is ignored.
        val appearance = ThemeVariant.MINIMAL.appearance
        assertEquals(
            RoundedCornerShape(6.dp),
            appearance.shape(AppearanceShape.SMALL, CircleShape),
        )
        assertEquals(
            RoundedCornerShape(8.dp),
            appearance.shape(AppearanceShape.MEDIUM, CircleShape),
        )
    }

    @Test
    fun `minimal borders are solid hairlines everywhere`() {
        val borders = ThemeVariant.MINIMAL.appearance.borders
        assertEquals(CardBorderSpec(1.dp, BorderColorKind.OUTLINE), borders.card)
        assertEquals(CardBorderSpec(1.dp, BorderColorKind.OUTLINE), borders.detailCard)
        assertEquals(1.dp, borders.panelHairlineWidth)
        assertEquals(1f, borders.panelHairlineAlpha)
        assertEquals(FieldFocusKind.NEUTRAL, borders.fieldFocusKind)
        assertEquals(FieldUnfocusedKind.HAIRLINE_SOLID, borders.fieldUnfocusedKind)
        assertTrue(ThemeVariant.MINIMAL.appearance.flatPanels)
    }

    @Test
    fun `minimal spacing, chips, chrome, type, motion tokens`() {
        val a = ThemeVariant.MINIMAL.appearance
        assertEquals(MinimalSpacing.section, a.spacing.section)
        assertEquals(MinimalSpacing.gutterMd, a.spacing.itemSpacingOverride)
        assertEquals(MinimalSpacing.gutterSm, a.spacing.dockTopPadding)
        assertEquals(MinimalSpacing.gutterLg, a.spacing.playerInset)
        assertEquals(MinimalSpacing.pageMargin, a.spacing.sheetHeaderInset)
        assertEquals(MinimalSpacing.gutterMd, a.spacing.groupPaddingHorizontal)
        assertEquals(MinimalSpacing.section, a.spacing.dialogPadding)

        assertEquals(SelectionFillKind.SURFACE_STEP, a.chips.selectionFill)
        assertFalse(a.chips.emphasizeSelectedWithBold)
        assertEquals(12.dp, a.chips.horizontalPadding)
        assertEquals(8.dp, a.chips.verticalPadding)
        assertEquals(10.dp, a.chips.badgeHorizontalPadding)
        assertEquals(4.dp, a.chips.badgeVerticalPadding)
        assertEquals(ChipTextKind.LABEL_LARGE, a.chips.textKind)

        assertEquals(1f, a.floatingChrome.surfaceAlpha)
        assertEquals(ChromeBorderKind.HAIRLINE_SOLID, a.floatingChrome.borderKind)
        assertEquals(ChromeActiveContainerKind.SURFACE_STEP, a.floatingChrome.activeContainerKind)
        assertEquals(ChromeActiveContentKind.ON_SURFACE, a.floatingChrome.activeContentKind)
        assertEquals(20.dp, a.floatingChrome.iconSize)
        assertEquals(FontWeight.SemiBold, a.floatingChrome.selectedLabelWeight)
        assertTrue(a.floatingChrome.flatCapsules)
        assertEquals(52.dp, a.floatingChrome.capsuleHeight)
        assertEquals(12.dp, a.floatingChrome.itemHorizontalPadding)
        assertEquals(8.dp, a.floatingChrome.itemVerticalPadding)
        assertEquals(44.dp, a.floatingChrome.utilityButtonSize)

        assertEquals(MonoKind.MINIMAL, a.typography.monoKind)
        assertEquals(FontWeight.Medium, a.typography.screenTitleWeight)
        assertEquals(FontWeight.Medium, a.typography.sectionTitleWeight)
        assertEquals(HeroTitleKind.MINIMAL_HEADLINE, a.typography.heroTitleKind)
        assertEquals(CardTitleKind.BODY_MEDIUM_MEDIUM, a.typography.cardTitleKind)
        assertEquals(SecondaryLabelKind.LABEL_MEDIUM, a.typography.secondaryLabelKind)

        assertEquals(PrimaryActionKind.VARIANT_PINNED, a.primaryAction.kind)
        assertEquals(44.dp, a.primaryAction.heroButtonHeight)
        assertEquals(56.dp, a.primaryAction.playButtonHeight)
        assertEquals(16.dp, a.primaryAction.horizontalPadding)
        assertEquals(56.dp, a.primaryAction.secondaryTileSize)
        assertTrue(a.primaryAction.flatGradient)
        assertEquals(PlayLabelKind.LABEL_MEDIUM, a.primaryAction.playLabelKind)

        assertEquals(TransportKind.ACCENT_ROUNDED, a.player.transportKind)
        assertEquals(SeekTrackKind.HAIRLINE, a.player.seekTrackKind)
        assertEquals(DirectPlayBadgeKind.HAIRLINE_ACCENT, a.player.directPlayBadgeKind)

        assertEquals(MiniPlayerKind.SURFACE_STEP, a.chromeExtras.miniPlayerKind)
        assertFalse(a.chromeExtras.spotlightDecorations)
        assertFalse(a.chromeExtras.accentBanner)
        assertFalse(a.chromeExtras.albumClover)

        assertEquals(MotionLevel.INSTANT, a.motion.level)
        assertTrue(a.motion.instant)
        assertEquals(ElevationTokens(0.dp, 0.dp, 0.dp), a.elevation)
        assertTrue(a.oledEligible)
        assertTrue(a.facts.allowsOled)
        assertFalse(a.facts.isDarkLocked)
    }

    // ── Expressive row ──────────────────────────────────────────────────────

    @Test
    fun `expressive tokens`() {
        val a = ThemeVariant.EXPRESSIVE.appearance
        assertEquals(CornerStyle.SMOOTH, a.corners.style)
        assertFalse(a.corners.useShapeScale)
        assertEquals(ShapeCache.smooth16, a.corners.cardFallbackShape)
        assertEquals(ExpressiveSpacing.section, a.spacing.section)
        assertEquals(ExpressiveSpacing.gutterMd, a.spacing.itemSpacingOverride)
        assertEquals(ExpressiveSpacing.gutterLg, a.spacing.dockTopPadding)
        assertEquals(ExpressiveSpacing.gutterXl, a.spacing.playerInset)
        assertNull(a.spacing.dialogPadding)

        assertEquals(0.94f, a.floatingChrome.surfaceAlpha)
        assertEquals(0.8f, a.floatingChrome.translucentAlpha)
        assertEquals(ChromeBorderKind.GHOST, a.floatingChrome.borderKind)
        assertEquals(ChromeActiveContainerKind.SECONDARY_CONTAINER, a.floatingChrome.activeContainerKind)
        assertEquals(FontWeight.SemiBold, a.floatingChrome.selectedLabelWeight)
        assertTrue(a.floatingChrome.showModeSwitch)
        assertTrue(a.floatingChrome.flatCapsules)
        assertFalse(a.flatPanels)

        assertEquals(MonoKind.EXPRESSIVE, a.typography.monoKind)
        assertEquals(HeroTitleKind.EXPRESSIVE_DISPLAY, a.typography.heroTitleKind)
        assertEquals(PrimaryActionKind.NEUTRAL_CTA, a.primaryAction.kind)
        assertTrue(a.primaryAction.flatGradient)
        assertEquals(PlayLabelKind.LABEL_SEMIBOLD, a.primaryAction.playLabelKind)

        assertEquals(TransportKind.PRIMARY_CONTAINER_MORPH, a.player.transportKind)
        assertEquals(36.dp, a.player.transportIconSize)
        assertEquals(SeekTrackKind.SURFACE_STEP, a.player.seekTrackKind)
        assertEquals(SeekActiveKind.PRIMARY_CONTAINER, a.player.seekActiveKind)
        assertEquals(DirectPlayBadgeKind.ADMIN, a.player.directPlayBadgeKind)
        assertEquals(MotionLevel.EXPRESSIVE, a.motion.level)
        assertFalse(a.oledEligible)
    }

    // ── STANDARD defaults = legacy behaviour ────────────────────────────────

    @Test
    fun `standard row carries the legacy defaults`() {
        val a = ThemeVariant.STANDARD.appearance
        assertEquals(CornerStyle.SMOOTH, a.corners.style)
        assertFalse(a.corners.useShapeScale)
        assertEquals(CornerRadii.Standard, a.corners.radii)
        assertEquals(ShapeCache.smooth12, a.corners.cardFallbackShape)
        assertEquals(ShapeCache.smoothPill, a.corners.miniPlayerFallbackShape)
        assertEquals(
            CardBorderSpec(1.dp, BorderColorKind.OUTLINE, alpha = 0.3f),
            a.borders.card,
        )
        assertNull(a.borders.detailCard)
        assertNull(a.borders.panelHairlineWidth)
        assertEquals(ElevationTokens(), a.elevation)
        assertEquals(24.dp, a.spacing.section)
        assertNull(a.spacing.itemSpacingOverride)
        assertEquals(SelectionFillKind.ACCENT, a.chips.selectionFill)
        assertTrue(a.chips.emphasizeSelectedWithBold)
        assertEquals(MonoKind.NONE, a.typography.monoKind)
        assertEquals(FontWeight.Bold, a.typography.screenTitleWeight)
        assertEquals(FontWeight.SemiBold, a.typography.sectionTitleWeight)
        assertEquals(PrimaryActionKind.SCHEME, a.primaryAction.kind)
        assertEquals(TransportKind.LEGACY_CIRCLE, a.player.transportKind)
        assertEquals(MotionLevel.RESTRAINED, a.motion.level)
        assertFalse(a.motion.instant)
        assertFalse(a.flatPanels)
        assertFalse(a.floatingChrome.flatCapsules)
        assertNull(a.colorSchemeBuilder)
        assertNull(a.typographyBuilder)
        assertNull(a.fixedDarkScheme)
    }

    @Test
    fun `accent variants declare only their deltas`() {
        // Synthwave: square corners, gradient borders, dark-locked.
        val synth = ThemeVariant.SYNTHWAVE.appearance
        assertEquals(CornerStyle.SQUARE, synth.corners.style)
        assertEquals(CornerRadii.Square, synth.corners.radii)
        assertEquals(
            CardBorderSpec(1.5.dp, BorderColorKind.PRIMARY_SECONDARY_GRADIENT),
            synth.borders.card,
        )
        assertEquals(BackdropBrushKind.SYNTHWAVE, synth.backdropBrushKind)
        assertEquals(DetailBackdropKind.SYNTHWAVE, synth.detailBackdropKind)
        assertTrue(synth.facts.isDarkLocked)
        assertFalse(synth.facts.allowsOled)
        assertTrue(synth.scaffoldTransparent)

        // Soothing: plain radii, hairline borders, scheme detail backdrop.
        val soothing = ThemeVariant.SOOTHING.appearance
        assertEquals(CornerStyle.PLAIN, soothing.corners.style)
        assertFalse(soothing.corners.useShapeScale)
        assertEquals(CornerRadii(10.dp, 12.dp, 16.dp, 22.dp, 28.dp), soothing.corners.radii)
        assertEquals(ElevationTokens(4.dp, 0.dp, 1.5.dp), soothing.elevation)
        assertEquals(DetailBackdropKind.SCHEME_BACKGROUND, soothing.detailBackdropKind)
        assertEquals(ShapeCache.smooth16, soothing.corners.miniPlayerFallbackShape)

        // Monochrome forces OLED; Aurora is dark-locked with a gated glow.
        assertTrue(ThemeVariant.MONOCHROME.appearance.facts.forcesOled)
        val aurora = ThemeVariant.AURORA.appearance
        assertTrue(aurora.facts.isDarkLocked)
        assertNull(aurora.borders.detailCard)
        assertEquals(
            CardBorderSpec(1.dp, BorderColorKind.PRIMARY, alpha = 0.25f),
            aurora.borders.auroraDetailCard,
        )
        assertEquals(BackdropBrushKind.AURORA, aurora.backdropBrushKind)

        // OLED-eligible set matches the pre-token withOledSurfaces wrapping.
        val oled = ThemeVariant.entries.filter { it.appearance.oledEligible }.toSet()
        assertEquals(
            setOf(
                ThemeVariant.VIVID, ThemeVariant.SAKURA,
                ThemeVariant.VECTOR_POP, ThemeVariant.MINIMAL,
            ),
            oled,
        )
        // Dark-locked set matches the pre-token facts.
        val locked = ThemeVariant.entries.filter { it.isDarkLocked }.toSet()
        assertEquals(setOf(ThemeVariant.SYNTHWAVE, ThemeVariant.AURORA), locked)
    }

    // ── pure resolver folds ─────────────────────────────────────────────────

    @Test
    fun `shape slot falls back off the shape scale`() {
        val fallback = RoundedCornerShape(99.dp)
        ThemeVariant.entries
            .filter { !it.appearance.corners.useShapeScale }
            .forEach { variant ->
                assertEquals(
                    fallback,
                    variant.appearance.shape(AppearanceShape.SMALL, fallback),
                    variant.name,
                )
            }
    }

    @Test
    fun `grouped shape resolves plain on the shape scale and legacy elsewhere`() {
        val minimal = ThemeVariant.MINIMAL.appearance
        assertEquals(
            RoundedCornerShape(8.dp),
            minimal.groupedShape(0, 1),
        )
        assertEquals(
            RoundedCornerShape(
                topStart = 8.dp, topEnd = 8.dp, bottomEnd = 0.dp, bottomStart = 0.dp,
            ),
            minimal.groupedShape(0, 3),
        )
        assertEquals(RoundedCornerShape(0.dp), minimal.groupedShape(1, 3))
        // Off the shape scale the legacy expressiveListShape fold applies
        // (identical to MinimalTheme's pre-token split by construction).
        val standard = ThemeVariant.STANDARD.appearance
        assertEquals(
            expressiveListShape(0, 3, 22.dp, 0.dp),
            standard.groupedShape(0, 3, innerRadius = 0.dp),
        )
    }

    @Test
    fun `top sheet shape takes the large radius on flat rows`() {
        val fallback = RoundedCornerShape(99.dp)
        assertEquals(
            RoundedCornerShape(
                topStart = 12.dp, topEnd = 12.dp, bottomEnd = 0.dp, bottomStart = 0.dp,
            ),
            ThemeVariant.MINIMAL.appearance.topSheetShape(fallback),
        )
        assertEquals(
            fallback,
            ThemeVariant.STANDARD.appearance.topSheetShape(fallback),
        )
    }

    @Test
    fun `transport shape folds per kind`() {
        assertEquals(
            CircleShape,
            ThemeVariant.STANDARD.appearance.transportShape(isPlaying = false),
        )
        val expressive = ThemeVariant.EXPRESSIVE.appearance
        assertEquals(RoundedCornerShape(24.dp), expressive.transportShape(isPlaying = false))
        assertEquals(CircleShape, expressive.transportShape(isPlaying = true))
        assertEquals(
            RoundedCornerShape(16.dp),
            ThemeVariant.MINIMAL.appearance.transportShape(isPlaying = false),
        )
        assertEquals(
            RoundedCornerShape(16.dp),
            ThemeVariant.MINIMAL.appearance.transportShape(isPlaying = true),
        )
    }

    @Test
    fun `detail card border matrix`() {
        val primary = Color(0xFF000001)
        val secondary = Color(0xFF000002)
        val outline = Color(0xFF000003)

        fun stroke(variant: ThemeVariant, includeAurora: Boolean = true): BorderStroke? =
            variant.appearance.detailCardBorder(primary, secondary, outline, includeAurora)

        // Synthwave keeps its gradient stroke on detail surfaces.
        assertEquals(1.5.dp, stroke(ThemeVariant.SYNTHWAVE)?.width)
        // Soothing hairline.
        assertEquals(
            BorderStroke(0.8.dp, outline.copy(alpha = 0.35f)),
            stroke(ThemeVariant.SOOTHING),
        )
        // Aurora glows only where the site opts in.
        assertEquals(
            BorderStroke(1.dp, primary.copy(alpha = 0.25f)),
            stroke(ThemeVariant.AURORA),
        )
        assertNull(stroke(ThemeVariant.AURORA, includeAurora = false))
        // Minimal solid hairline; the rest borderless.
        assertEquals(BorderStroke(1.dp, outline), stroke(ThemeVariant.MINIMAL))
        listOf(
            ThemeVariant.STANDARD, ThemeVariant.MONOCHROME, ThemeVariant.VIVID,
            ThemeVariant.SAKURA, ThemeVariant.VECTOR_POP, ThemeVariant.EXPRESSIVE,
        ).forEach { variant -> assertNull(stroke(variant), variant.name) }
    }

    @Test
    fun `card border specs match the shipped table`() {
        val primary = Color(0xFF000001)
        val secondary = Color(0xFF000002)
        val outline = Color(0xFF000003)

        fun width(variant: ThemeVariant, isDark: Boolean): Float =
            variant.appearance.cardBorder(primary, secondary, outline)?.width?.value
                ?: 0f

        // Widths pin the pre-token ThemeVariant.cardBorder table role-for-role.
        val expected = mapOf(
            ThemeVariant.STANDARD to 1f,
            ThemeVariant.SYNTHWAVE to 1.5f,
            ThemeVariant.SOOTHING to 0.8f,
            ThemeVariant.MONOCHROME to 1f,
            ThemeVariant.VIVID to 1.25f,
            ThemeVariant.AURORA to 1f,
            ThemeVariant.SAKURA to 0.8f,
            ThemeVariant.VECTOR_POP to 2f,
            ThemeVariant.EXPRESSIVE to 1f,
            ThemeVariant.MINIMAL to 1f,
        )
        expected.forEach { (variant, w) ->
            assertEquals(w, width(variant, isDark = true), variant.name)
            assertEquals(w, width(variant, isDark = false), variant.name)
        }
        // Minimal + Vector Pop outlines are solid (no alpha wash).
        assertEquals(
            BorderStroke(1.dp, outline),
            ThemeVariant.MINIMAL.appearance.cardBorder(primary, secondary, outline),
        )
        assertEquals(
            BorderStroke(2.dp, outline),
            ThemeVariant.VECTOR_POP.appearance.cardBorder(primary, secondary, outline),
        )
    }

    @Test
    fun `background brush kinds resolve null off the gradient rows`() {
        assertNull(ThemeVariant.STANDARD.appearance.backgroundBrush())
        assertNull(ThemeVariant.MINIMAL.appearance.backgroundBrush())
        assertNull(ThemeVariant.EXPRESSIVE.appearance.backgroundBrush())
        assertTrue(ThemeVariant.SYNTHWAVE.appearance.backgroundBrush() != null)
        assertTrue(ThemeVariant.AURORA.appearance.backgroundBrush() != null)
    }

    @Test
    fun `chip folds resolve per selection fill kind`() {
        val legacyUnselected = Color(0xFF000001)
        val legacySelected = Color(0xFF000002)
        val legacyUnselectedContent = Color(0xFF000003)
        val legacySelectedContent = Color(0xFF000004)
        val surfaceContainer = Color(0xFF000005)
        val surfaceContainerHighest = Color(0xFF000006)
        val onSurface = Color(0xFF000007)

        // STANDARD is the ACCENT row: legacy values pass through untouched.
        val standard = ThemeVariant.STANDARD.appearance
        assertEquals(
            legacySelected,
            standard.chipContainerColorFor(true, legacyUnselected, legacySelected, surfaceContainer, surfaceContainerHighest),
        )
        assertEquals(
            legacyUnselected,
            standard.chipContainerColorFor(false, legacyUnselected, legacySelected, surfaceContainer, surfaceContainerHighest),
        )
        assertEquals(
            legacySelectedContent,
            standard.chipContentColorFor(true, legacyUnselectedContent, legacySelectedContent, onSurface),
        )
        assertEquals(
            legacyUnselectedContent,
            standard.chipContentColorFor(false, legacyUnselectedContent, legacySelectedContent, onSurface),
        )
        assertEquals(legacySelected, standard.chipSelectedBorderColor(legacySelected))
        assertEquals(
            legacySelected,
            standard.selectionWashColorFor(true, legacyUnselected, legacySelected, surfaceContainerHighest),
        )
        assertEquals(
            legacyUnselected,
            standard.selectionWashColorFor(false, legacyUnselected, legacySelected, surfaceContainerHighest),
        )

        // Minimal is the SURFACE_STEP row: scheme steps win, legacy fills rest.
        val minimal = ThemeVariant.MINIMAL.appearance
        assertEquals(
            surfaceContainerHighest,
            minimal.chipContainerColorFor(true, legacyUnselected, legacySelected, surfaceContainer, surfaceContainerHighest),
        )
        assertEquals(
            surfaceContainer,
            minimal.chipContainerColorFor(false, legacyUnselected, legacySelected, surfaceContainer, surfaceContainerHighest),
        )
        assertEquals(
            onSurface,
            minimal.chipContentColorFor(true, legacyUnselectedContent, legacySelectedContent, onSurface),
        )
        assertEquals(
            onSurface,
            minimal.chipContentColorFor(false, legacyUnselectedContent, legacySelectedContent, onSurface),
        )
        assertEquals(Color.Transparent, minimal.chipSelectedBorderColor(legacySelected))
        assertEquals(
            surfaceContainerHighest,
            minimal.selectionWashColorFor(true, legacyUnselected, legacySelected, surfaceContainerHighest),
        )
        assertEquals(
            legacyUnselected,
            minimal.selectionWashColorFor(false, legacyUnselected, legacySelected, surfaceContainerHighest),
        )
    }

    @Test
    fun `transport folds resolve per transport kind`() {
        val primary = Color(0xFF000001)
        val primaryContainer = Color(0xFF000002)
        val onPrimary = Color(0xFF000003)
        val onPrimaryContainer = Color(0xFF000004)

        // Expressive morphs to the container pair; STANDARD (legacy circle)
        // and Minimal (accent rounded) stay on the scheme primary pair.
        val expressive = ThemeVariant.EXPRESSIVE.appearance
        assertEquals(primaryContainer, expressive.transportFillColorFor(primaryContainer, primary))
        assertEquals(
            onPrimaryContainer,
            expressive.transportContentColorFor(onPrimaryContainer, onPrimary),
        )
        val standard = ThemeVariant.STANDARD.appearance
        assertEquals(primary, standard.transportFillColorFor(primaryContainer, primary))
        assertEquals(onPrimary, standard.transportContentColorFor(onPrimaryContainer, onPrimary))
        val minimal = ThemeVariant.MINIMAL.appearance
        assertEquals(primary, minimal.transportFillColorFor(primaryContainer, primary))
        assertEquals(onPrimary, minimal.transportContentColorFor(onPrimaryContainer, onPrimary))
    }

    @Test
    fun `flat panel elevation folds to zero only on flat rows`() {
        assertEquals(0.dp, ThemeVariant.MINIMAL.appearance.flatPanelElevationFor(1.dp))
        assertEquals(1.dp, ThemeVariant.STANDARD.appearance.flatPanelElevationFor(1.dp))
        assertEquals(1.dp, ThemeVariant.EXPRESSIVE.appearance.flatPanelElevationFor(1.dp))
        // Customized row: a non-Minimal appearance whose border bundle sets
        // a panel hairline flattens too (flatPanels derives from the token).
        val customized = ThemeAppearance(
            variant = ThemeVariant.STANDARD,
            borders = BorderTokens(panelHairlineWidth = 1.dp),
        )
        assertEquals(0.dp, customized.flatPanelElevationFor(1.dp))
    }

    @Test
    fun `backdrop ink contrasts the base tone`() {
        assertEquals(Color.Black, backdropInkColor(Color.White))
        assertEquals(Color.White, backdropInkColor(Color.Black))
    }

    @Test
    fun `glass chip wash resolves per light posture`() {
        assertEquals(Color.Black.copy(alpha = 0.06f), glassChipWashColorFor(isLight = true))
        assertEquals(Color.White.copy(alpha = 0.12f), glassChipWashColorFor(isLight = false))
    }

    @Test
    fun `panel shadow shows only for light non-flat rows`() {
        assertTrue(panelShadowVisibleFor(isLightTheme = true, flatPanels = false))
        assertTrue(!panelShadowVisibleFor(isLightTheme = true, flatPanels = true))
        assertTrue(!panelShadowVisibleFor(isLightTheme = false, flatPanels = false))
        assertTrue(!panelShadowVisibleFor(isLightTheme = false, flatPanels = true))
    }
}

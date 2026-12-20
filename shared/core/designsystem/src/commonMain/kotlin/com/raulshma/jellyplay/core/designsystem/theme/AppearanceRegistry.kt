package com.raulshma.jellyplay.core.designsystem.theme

import androidx.compose.ui.unit.dp

/**
 * THE variant registry (ADR-0024): one [ThemeAppearance] row per
 * [ThemeVariant], declaring every appearance characteristic — corners,
 * borders, elevation, spacing, chips, floating chrome, typography extras,
 * primary actions, player chrome, motion, backdrop — in one place.
 *
 * **Adding a variant = adding one row here (+ its colour-scheme/typography
 * builders in its theme file, referenced from the row).** The exhaustive
 * `when` below refuses to compile until the new variant declares a row, and
 * components need no edits: they read tokens, not the enum. Tuning an
 * existing variant's border/radius/spacing/etc. is editing its row here.
 *
 * Rows that declare nothing new inherit the STANDARD defaults declared on
 * the token classes, which reproduce the legacy component behaviour.
 */
val ThemeVariant.appearance: ThemeAppearance
    get() = when (this) {
        ThemeVariant.STANDARD -> StandardAppearance
        ThemeVariant.SYNTHWAVE -> SynthwaveAppearance
        ThemeVariant.SOOTHING -> SoothingAppearance
        ThemeVariant.MONOCHROME -> MonochromeAppearance
        ThemeVariant.VIVID -> VividAppearance
        ThemeVariant.AURORA -> AuroraAppearance
        ThemeVariant.SAKURA -> SakuraAppearance
        ThemeVariant.VECTOR_POP -> VectorPopAppearance
        ThemeVariant.EXPRESSIVE -> ExpressiveAppearance
        ThemeVariant.MINIMAL -> MinimalAppearance
    }

private val StandardAppearance = ThemeAppearance(
    variant = ThemeVariant.STANDARD,
    // The STANDARD cascade branches on ContrastLevel itself (builder null),
    // so the preference is live here even though no builder receives it.
    facts = AppearanceFacts(supportsContrastLevel = true),
    // All other token defaults: dynamic/brand schemes, smooth Standard
    // corners, 1dp outline@0.3 card border.
)

private val SynthwaveAppearance = ThemeAppearance(
    variant = ThemeVariant.SYNTHWAVE,
    facts = AppearanceFacts(isDarkLocked = true, allowsOled = false),
    corners = CornerTokens(style = CornerStyle.SQUARE, radii = CornerRadii.Square),
    borders = BorderTokens(
        card = CardBorderSpec(1.5.dp, BorderColorKind.PRIMARY_SECONDARY_GRADIENT),
        detailCard = CardBorderSpec(1.5.dp, BorderColorKind.PRIMARY_SECONDARY_GRADIENT),
        authCard = CardBorderSpec(1.5.dp, BorderColorKind.PRIMARY_SECONDARY_GRADIENT),
    ),
    elevation = ElevationTokens(shadow = 0.dp),
    backdropBrushKind = BackdropBrushKind.SYNTHWAVE,
    detailBackdropKind = DetailBackdropKind.SYNTHWAVE,
    tintKind = ContainerTintKind.SYNTHWAVE,
    scaffoldTransparent = true,
    colorSchemeBuilder = { _, accent, _ -> getSynthwaveColorScheme(accent) },
    typographyBuilder = { SynthwaveTypography },
)

private val SoothingAppearance = ThemeAppearance(
    variant = ThemeVariant.SOOTHING,
    facts = AppearanceFacts(allowsOled = false),
    corners = CornerTokens(
        style = CornerStyle.PLAIN,
        radii = CornerRadii(10.dp, 12.dp, 16.dp, 22.dp, 28.dp),
        miniPlayerFallbackShape = ShapeCache.smooth16,
    ),
    borders = BorderTokens(
        card = CardBorderSpec(0.8.dp, BorderColorKind.OUTLINE, alpha = 0.35f),
        detailCard = CardBorderSpec(0.8.dp, BorderColorKind.OUTLINE, alpha = 0.35f),
        authCard = CardBorderSpec(0.8.dp, BorderColorKind.OUTLINE, alpha = 0.35f),
    ),
    elevation = ElevationTokens(shadow = 4.dp, tonal = 0.dp, card = 1.5.dp),
    detailBackdropKind = DetailBackdropKind.SCHEME_BACKGROUND,
    tintKind = ContainerTintKind.SOOTHING,
    colorSchemeBuilder = { dark, accent, _ -> getSoothingColorScheme(accent, dark) },
    typographyBuilder = { SoothingTypography },
)

private val MonochromeAppearance = ThemeAppearance(
    variant = ThemeVariant.MONOCHROME,
    facts = AppearanceFacts(allowsOled = false, forcesOled = true),
    corners = CornerTokens(
        style = CornerStyle.PLAIN,
        radii = CornerRadii(8.dp, 12.dp, 16.dp, 24.dp, 32.dp),
        miniPlayerFallbackShape = ShapeCache.smooth16,
    ),
    borders = BorderTokens(
        card = CardBorderSpec(1.dp, BorderColorKind.OUTLINE, alpha = 0.45f),
    ),
    tintKind = ContainerTintKind.MONOCHROME,
    colorSchemeBuilder = { dark, _, _ -> getMonochromeColorScheme(dark) },
    typographyBuilder = { MonochromeTypography },
)

private val VividAppearance = ThemeAppearance(
    variant = ThemeVariant.VIVID,
    facts = AppearanceFacts(supportsContrastLevel = true),
    corners = CornerTokens(
        style = CornerStyle.SMOOTH,
        radii = CornerRadii(14.dp, 18.dp, 24.dp, 30.dp, 36.dp),
    ),
    borders = BorderTokens(
        card = CardBorderSpec(1.25.dp, BorderColorKind.PRIMARY, alpha = 0.4f),
    ),
    oledEligible = true,
    colorSchemeBuilder = { dark, accent, contrast -> getVividColorScheme(accent, dark, contrast) },
    typographyBuilder = { VividTypography },
)

private val AuroraAppearance = ThemeAppearance(
    variant = ThemeVariant.AURORA,
    facts = AppearanceFacts(isDarkLocked = true, allowsOled = false, supportsContrastLevel = true),
    corners = CornerTokens(
        style = CornerStyle.SMOOTH,
        radii = CornerRadii(12.dp, 16.dp, 22.dp, 30.dp, 38.dp),
    ),
    borders = BorderTokens(
        card = CardBorderSpec(1.dp, BorderColorKind.PRIMARY, alpha = 0.25f),
        // Detail surfaces glow only where the site opts in (includeAurora):
        // the resolver checks the variant, this row just declares the spec.
        auroraDetailCard = CardBorderSpec(1.dp, BorderColorKind.PRIMARY, alpha = 0.25f),
    ),
    elevation = ElevationTokens(shadow = 0.dp),
    backdropBrushKind = BackdropBrushKind.AURORA,
    detailBackdropKind = DetailBackdropKind.AURORA,
    tintKind = ContainerTintKind.AURORA,
    scaffoldTransparent = true,
    colorSchemeBuilder = { _, accent, contrast -> getAuroraColorScheme(accent, contrast) },
    typographyBuilder = { AuroraTypography },
)

private val SakuraAppearance = ThemeAppearance(
    variant = ThemeVariant.SAKURA,
    facts = AppearanceFacts(supportsContrastLevel = true),
    corners = CornerTokens(
        style = CornerStyle.PLAIN,
        radii = CornerRadii(12.dp, 16.dp, 20.dp, 26.dp, 32.dp),
    ),
    borders = BorderTokens(
        card = CardBorderSpec(0.8.dp, BorderColorKind.OUTLINE, alpha = 0.4f),
    ),
    elevation = ElevationTokens(shadow = 4.dp, card = 1.5.dp),
    oledEligible = true,
    colorSchemeBuilder = { dark, accent, contrast -> getSakuraColorScheme(accent, dark, contrast) },
    typographyBuilder = { SakuraTypography },
)

private val VectorPopAppearance = ThemeAppearance(
    variant = ThemeVariant.VECTOR_POP,
    facts = AppearanceFacts(supportsContrastLevel = true),
    corners = CornerTokens(
        style = CornerStyle.PLAIN,
        radii = CornerRadii(6.dp, 8.dp, 10.dp, 12.dp, 16.dp),
    ),
    borders = BorderTokens(
        // The thick flat ink outline is the variant's signature (the scheme's
        // `outline` IS the ink, so no dark branch).
        card = CardBorderSpec(2.dp, BorderColorKind.OUTLINE),
    ),
    elevation = ElevationTokens(shadow = 0.dp, tonal = 0.dp, card = 0.dp),
    oledEligible = true,
    colorSchemeBuilder = { dark, accent, contrast -> getVectorPopColorScheme(accent, dark, contrast) },
    typographyBuilder = { VectorPopTypography },
)

private val ExpressiveAppearance = ThemeAppearance(
    variant = ThemeVariant.EXPRESSIVE,
    facts = AppearanceFacts(allowsOled = false),
    corners = CornerTokens(
        style = CornerStyle.SMOOTH,
        radii = CornerRadii(8.dp, 12.dp, 16.dp, 24.dp, 28.dp),
        cardFallbackShape = ShapeCache.smooth16,
    ),
    borders = BorderTokens(
        // 0.55 alpha (device-pass lift): the design's 0.4 ghost edge vanished
        // over dark artwork on phone displays.
        card = CardBorderSpec(1.dp, BorderColorKind.OUTLINE, alpha = 0.55f),
        // Detail surfaces stay borderless: tonal steps carry them.
    ),
    elevation = ElevationTokens(shadow = 0.dp, tonal = 0.dp, card = 0.dp),
    spacing = SpacingTokens(
        section = ExpressiveSpacing.section,
        itemSpacingOverride = ExpressiveSpacing.gutterMd,
        dockTopPadding = ExpressiveSpacing.gutterLg,
        playerInset = ExpressiveSpacing.gutterXl,
    ),
    floatingChrome = FloatingChromeTokens(
        // 0.94 (device-pass lift): at 0.90 the shadowless capsule dissolved
        // into dark posters; the extra opacity keeps it findable.
        surfaceAlpha = 0.94f,
        translucentAlpha = 0.8f,
        borderKind = ChromeBorderKind.GHOST,
        activeContainerKind = ChromeActiveContainerKind.SECONDARY_CONTAINER,
        activeContentKind = ChromeActiveContentKind.PRIMARY,
        utilityContentMuted = true,
        iconSize = 22.dp,
        selectedLabelWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
        showModeSwitch = true,
        flatCapsules = true,
    ),
    typography = TypographyTokens(
        monoKind = MonoKind.EXPRESSIVE,
        heroTitleKind = HeroTitleKind.EXPRESSIVE_DISPLAY,
        sectionHeaderKind = SectionHeaderKind.EXPRESSIVE_HEADLINE,
        cardTitleKind = CardTitleKind.TITLE_SMALL,
    ),
    primaryAction = PrimaryActionTokens(
        kind = PrimaryActionKind.NEUTRAL_CTA,
        // +4dp each (device-pass lift): at 44/48dp the primary actions read
        // undersized beside their secondary pills.
        heroButtonHeight = 48.dp,
        playButtonHeight = 52.dp,
        iconSize = 20.dp,
        horizontalPadding = 24.dp,
        flatGradient = true,
        playLabelKind = PlayLabelKind.LABEL_SEMIBOLD,
    ),
    player = PlayerTokens(
        transportKind = TransportKind.PRIMARY_CONTAINER_MORPH,
        transportIconSize = 36.dp,
        seekTrackKind = SeekTrackKind.SURFACE_STEP,
        seekActiveKind = SeekActiveKind.PRIMARY_CONTAINER,
        directPlayBadgeKind = DirectPlayBadgeKind.ADMIN,
    ),
    motion = MotionTokens(MotionLevel.EXPRESSIVE),
    fixedDarkScheme = { getExpressiveColorScheme(isDark = true) },
    colorSchemeBuilder = { dark, _, _ -> getExpressiveColorScheme(dark) },
    typographyBuilder = { ExpressiveTypography },
)

private val MinimalAppearance = ThemeAppearance(
    variant = ThemeVariant.MINIMAL,
    // allowsOled/dark-lock defaults hold: flat, no gradient, no fixed tints.
    corners = CornerTokens(
        style = CornerStyle.PLAIN,
        radii = CornerRadii(4.dp, 6.dp, 8.dp, 12.dp, 16.dp),
        useShapeScale = true,
    ),
    borders = BorderTokens(
        // Solid (not alpha'd): the scheme's `outline` IS T3's border colour.
        card = CardBorderSpec(1.dp, BorderColorKind.OUTLINE),
        detailCard = CardBorderSpec(1.dp, BorderColorKind.OUTLINE),
        panelHairlineWidth = 1.dp,
        panelHairlineAlpha = 1f,
        fieldFocusKind = FieldFocusKind.NEUTRAL,
        fieldUnfocusedKind = FieldUnfocusedKind.HAIRLINE_SOLID,
    ),
    elevation = ElevationTokens(shadow = 0.dp, tonal = 0.dp, card = 0.dp),
    spacing = SpacingTokens(
        section = MinimalSpacing.section,
        itemSpacingOverride = MinimalSpacing.gutterMd,
        dockTopPadding = MinimalSpacing.gutterSm,
        playerInset = MinimalSpacing.gutterLg,
        sheetHeaderInset = MinimalSpacing.pageMargin,
        groupPaddingHorizontal = MinimalSpacing.gutterMd,
        groupPaddingVertical = MinimalSpacing.gutterMd,
        dialogPadding = MinimalSpacing.section,
    ),
    chips = ChipTokens(
        selectionFill = SelectionFillKind.SURFACE_STEP,
        emphasizeSelectedWithBold = false,
        horizontalPadding = 12.dp,
        // Device-pass lift: 6dp vertical / 2dp badge padding read cramped at
        // phone density; 8/4dp keeps the compact look with breathing room.
        verticalPadding = 8.dp,
        badgeHorizontalPadding = 10.dp,
        badgeVerticalPadding = 4.dp,
        textKind = ChipTextKind.LABEL_LARGE,
    ),
    floatingChrome = FloatingChromeTokens(
        surfaceAlpha = 1f,
        borderKind = ChromeBorderKind.HAIRLINE_SOLID,
        activeContainerKind = ChromeActiveContainerKind.SURFACE_STEP,
        activeContentKind = ChromeActiveContentKind.ON_SURFACE,
        utilityContentMuted = true,
        iconSize = 20.dp,
        // SemiBold selected (device-pass lift): at Medium/Medium the current
        // tab was carried by the label's presence alone — invisible on
        // icon-only tabs. The lifted ladder step now backs the weight cue.
        selectedLabelWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
        unselectedLabelWeight = androidx.compose.ui.text.font.FontWeight.Medium,
        flatCapsules = true,
        // 52dp capsule / 44dp utilities (device-pass lift): 48dp capsules
        // with 40dp utility targets sat under the 48dp touch-target floor.
        capsuleHeight = 52.dp,
        itemHorizontalPadding = 12.dp,
        itemVerticalPadding = 8.dp,
        utilityButtonSize = 44.dp,
    ),
    typography = TypographyTokens(
        monoKind = MonoKind.MINIMAL,
        screenTitleWeight = androidx.compose.ui.text.font.FontWeight.Medium,
        sectionTitleWeight = androidx.compose.ui.text.font.FontWeight.Medium,
        heroTitleKind = HeroTitleKind.MINIMAL_HEADLINE,
        sectionHeaderKind = SectionHeaderKind.MINIMAL_TITLE_MEDIUM,
        cardTitleKind = CardTitleKind.BODY_MEDIUM_MEDIUM,
        secondaryLabelKind = SecondaryLabelKind.LABEL_MEDIUM,
    ),
    primaryAction = PrimaryActionTokens(
        kind = PrimaryActionKind.VARIANT_PINNED,
        // 44dp (device-pass lift): the 40dp hero Play read undersized and
        // sat under the touch-target floor beside its 56dp detail row.
        heroButtonHeight = 44.dp,
        // Detail row keeps the tall legacy height: Play and its beside-tiles
        // are 56dp matched, not compacted down to the tiles.
        playButtonHeight = 56.dp,
        iconSize = 20.dp,
        horizontalPadding = 16.dp,
        secondaryTileSize = 56.dp,
        flatGradient = true,
        playLabelKind = PlayLabelKind.LABEL_MEDIUM,
    ),
    player = PlayerTokens(
        transportKind = TransportKind.ACCENT_ROUNDED,
        seekTrackKind = SeekTrackKind.HAIRLINE,
        directPlayBadgeKind = DirectPlayBadgeKind.HAIRLINE_ACCENT,
    ),
    chromeExtras = ChromeExtrasTokens(
        miniPlayerKind = MiniPlayerKind.SURFACE_STEP,
        spotlightDecorations = false,
        accentBanner = false,
        compactBanner = true,
        albumClover = false,
    ),
    motion = MotionTokens(MotionLevel.INSTANT),
    oledEligible = true,
    fixedDarkScheme = { getMinimalColorScheme(isDark = true) },
    pinnedScheme = { isDark -> getMinimalColorScheme(isDark) },
    colorSchemeBuilder = { dark, _, _ -> getMinimalColorScheme(dark) },
    typographyBuilder = { MinimalTypography },
)

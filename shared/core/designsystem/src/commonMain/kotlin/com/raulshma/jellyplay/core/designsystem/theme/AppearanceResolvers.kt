package com.raulshma.jellyplay.core.designsystem.theme

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Token resolvers (ADR-0024): the pure/composable folds components call
 * INSTEAD of branching on the variant. Each resolver owns one characteristic's
 * per-kind switch exactly once — the copies that used to live at every call
 * site (chip selection in three files, section spacing in three files, the
 * ambient-primary pin in six files) are deleted in favour of one read here.
 *
 * Legacy-behaviour parameters: where the pre-token code had a site-specific
 * legacy value, the resolver takes it (`legacyUnselected`, `fallback`, …) so
 * rows that declare no treatment render byte-identically to before.
 */

/**
 * The shape for [slot]: the variant's plain MD3-scale shape when the row
 * opts into the shape scale ([CornerTokens.useShapeScale] — Minimal), else
 * the call site's legacy [fallback] shape (ShapeCache smooth corners, pills,
 * circles, clover morphs). This one fold replaces every
 * `if (minimal) MaterialTheme.shapes.X else ShapeCache.smoothY` site.
 */
fun ThemeAppearance.shape(slot: AppearanceShape, fallback: Shape): Shape =
    if (corners.useShapeScale) corners.plainShape(slot) else fallback

/**
 * The scheme border colours resolve against: the variant's pinned scheme
 * when the row declares one (Minimal — border/outline colours are part of
 * the variant's identity, ADR-0023), else the ambient/current scheme.
 * Without the pin, artwork-wrapped subtrees (home hero, detail backdrop)
 * tint hairlines with the artwork's colours — a bright floating outline
 * that matches nothing on screen.
 */
@Composable
@ReadOnlyComposable
fun ThemeAppearance.borderScheme(): ColorScheme =
    pinnedScheme?.invoke(!LocalIsLightTheme.current) ?: MaterialTheme.colorScheme

/** Shared zero-corner shape for squared-off variants. */
internal val ZeroCornerShape: Shape = RoundedCornerShape(0.dp)

/**
 * Grouped-list shape: plain outer corners + square joins on the shape scale
 * (Minimal), else the legacy [expressiveListShape] (which itself squares off
 * under SQUARE variants via ShapeCache's active-corner mirror).
 *
 * The join default is square ([innerRadius] 0): only the first/last rows of
 * a group carry outer corners (a lone row carries all four) — a rounded
 * join on a between row reads as a stray floating card inside the group.
 */
fun ThemeAppearance.groupedShape(
    index: Int,
    count: Int,
    outerRadius: Dp = 22.dp,
    innerRadius: Dp = 0.dp,
): Shape = if (corners.useShapeScale) {
    plainGroupedShape(index, count, corners.radii.medium)
} else {
    expressiveListShape(index, count, outerRadius, innerRadius)
}

/** Minimal's plain grouped-list shape (outer corners rounded, joins square). */
fun plainGroupedShape(index: Int, count: Int, outer: Dp): Shape = when {
    count <= 1 -> RoundedCornerShape(outer)
    index <= 0 -> RoundedCornerShape(
        topStart = outer, topEnd = outer, bottomEnd = 0.dp, bottomStart = 0.dp,
    )
    index >= count - 1 -> RoundedCornerShape(
        topStart = 0.dp, topEnd = 0.dp, bottomEnd = outer, bottomStart = outer,
    )
    else -> RoundedCornerShape(0.dp)
}

/** Bottom-sheet top shape: the variant's large radius on top corners only, else [fallback]. */
fun ThemeAppearance.topSheetShape(fallback: Shape): Shape =
    if (corners.useShapeScale) {
        RoundedCornerShape(
            topStart = corners.radii.large,
            topEnd = corners.radii.large,
            bottomEnd = 0.dp,
            bottomStart = 0.dp,
        )
    } else {
        fallback
    }

/** Resolves a [CardBorderSpec] against scheme colours (gradient/solid/alpha per kind). */
fun borderStrokeFor(spec: CardBorderSpec, primary: Color, secondary: Color, outline: Color): BorderStroke =
    when (spec.colorKind) {
        BorderColorKind.OUTLINE -> BorderStroke(spec.width, outline.copy(alpha = spec.alpha))
        BorderColorKind.PRIMARY -> BorderStroke(spec.width, primary.copy(alpha = spec.alpha))
        BorderColorKind.PRIMARY_SECONDARY_GRADIENT -> BorderStroke(
            width = spec.width,
            brush = Brush.linearGradient(colors = listOf(primary, secondary)),
        )
    }

/** The row's card border (null = borderless cards). Pure twin of the composable remember below. */
fun ThemeAppearance.cardBorder(primary: Color, secondary: Color, outline: Color): BorderStroke? =
    borders.card?.let { borderStrokeFor(it, primary, secondary, outline) }

/**
 * The row's detail-card border: Synthwave/Soothing/Minimal specs always;
 * Aurora's glow only when [includeAurora] (the historical opt-out three
 * detail sites keep); every other variant borderless.
 */
fun ThemeAppearance.detailCardBorder(
    primary: Color,
    secondary: Color,
    outline: Color,
    includeAurora: Boolean = true,
): BorderStroke? {
    val spec = if (variant == ThemeVariant.AURORA) {
        if (includeAurora) borders.auroraDetailCard else null
    } else {
        borders.detailCard
    }
    return spec?.let { borderStrokeFor(it, primary, secondary, outline) }
}

/** The remembered card border against the current scheme (the standard site fetch). */
@Composable
fun ThemeAppearance.rememberCardBorder(): BorderStroke? {
    val scheme = borderScheme()
    return remember(this, scheme.primary, scheme.secondary, scheme.outline) {
        cardBorder(scheme.primary, scheme.secondary, scheme.outline)
    }
}

/** The remembered detail-card border against the current scheme. */
@Composable
fun ThemeAppearance.rememberDetailCardBorder(includeAurora: Boolean = true): BorderStroke? {
    val scheme = borderScheme()
    return remember(this, includeAurora, scheme.primary, scheme.secondary, scheme.outline) {
        detailCardBorder(scheme.primary, scheme.secondary, scheme.outline, includeAurora)
    }
}

/**
 * The row's panel hairline (Minimal's solid `outline` stroke around
 * sheets/panels/tiles), or null when the row declares no component hairline.
 * Memoized against the scheme + row so scroll-driven rows keep one instance.
 */
@Composable
fun ThemeAppearance.panelHairline(): BorderStroke? {
    val outline = borderScheme().outline
    val width = borders.panelHairlineWidth
    if (width == null) {
        // Explicit customization NONE: a transparent stroke (non-null) so
        // legacy-fallback sites honour it instead of redrawing their border.
        if (!borders.panelHairlineExplicitNone) return null
        return remember { BorderStroke(0.dp, Color.Transparent) }
    }
    val alpha = borders.panelHairlineAlpha
    return remember(width, outline, alpha) {
        BorderStroke(width, if (alpha >= 1f) outline else outline.copy(alpha = alpha))
    }
}

/**
 * The one elevation fold for flat-panel rows: 0.dp where the appearance
 * declares flat panels (Minimal), else the site's [legacy] elevation.
 * Spelling `if (flatPanels) 0.dp else N.dp` at each elevation repeats the
 * decision per site; sites whose flat condition combines with other state
 * (a selection OR) keep their explicit form.
 */
@Composable
@ReadOnlyComposable
fun flatPanelElevation(legacy: Dp): Dp =
    LocalThemeAppearance.current.flatPanelElevationFor(legacy)

/** Pure twin of [flatPanelElevation] for tests. */
fun ThemeAppearance.flatPanelElevationFor(legacy: Dp): Dp =
    if (flatPanels) 0.dp else legacy

/** The row's pre-login (auth) card border; null = borderless auth cards. Pure twin of the remembered fold below. */
fun ThemeAppearance.authCardBorder(primary: Color, secondary: Color, outline: Color): BorderStroke? =
    borders.authCard?.let { borderStrokeFor(it, primary, secondary, outline) }

/** The remembered auth-card border against the current scheme. */
@Composable
fun ThemeAppearance.rememberAuthCardBorder(): BorderStroke? {
    val scheme = borderScheme()
    return remember(this, scheme.primary, scheme.secondary, scheme.outline) {
        authCardBorder(scheme.primary, scheme.secondary, scheme.outline)
    }
}

/**
 * Applies [stroke] with [shape] when non-null, else leaves the modifier
 * untouched — the `Modifier.border(...)`-or-nothing fold Minimal sites used
 * to hand-roll (`if (minimal) Modifier.border(...) else Modifier`).
 */
fun Modifier.appearanceBorder(stroke: BorderStroke?, shape: Shape): Modifier =
    if (stroke == null) this else border(stroke, shape)

/** The row's full-bleed background brush, or null for a flat scheme background. */
fun ThemeAppearance.backgroundBrush(): Brush? = when (backdropBrushKind) {
    BackdropBrushKind.NONE -> null
    BackdropBrushKind.SYNTHWAVE -> synthwaveBackgroundBrush()
    BackdropBrushKind.AURORA -> auroraBackgroundBrush()
}

/** Aurora's soft accent-glow border (the Aurora row's detail spec, kept as a named fold). */
fun auroraCardBorder(primary: Color): BorderStroke =
    BorderStroke(width = 1.dp, color = primary.copy(alpha = 0.25f))

/** Floating-chrome tint over artwork, by the row's [ContainerTintKind]. */
@Composable
@ReadOnlyComposable
fun ThemeAppearance.containerTint(defaultTint: Color): Color = when (tintKind) {
    ContainerTintKind.SYNTHWAVE -> ThemeVariantColors.SYNTHWAVE_TINT
    ContainerTintKind.AURORA -> ThemeVariantColors.AURORA_TINT
    ContainerTintKind.SOOTHING -> if (isSystemInDarkTheme()) {
        ThemeVariantColors.SOOTHING_DARK_TINT
    } else {
        ThemeVariantColors.SOOTHING_LIGHT_TINT
    }
    ContainerTintKind.MONOCHROME -> if (isSystemInDarkTheme()) {
        Color.Black.copy(alpha = 0.95f)
    } else {
        Color.White.copy(alpha = 0.95f)
    }
    ContainerTintKind.DEFAULT -> defaultTint
}

/** Scaffold container colour: transparent on the gradient-backdrop rows. */
@Composable
@ReadOnlyComposable
fun ThemeAppearance.scaffoldContainerColor(defaultColor: Color): Color =
    if (scaffoldTransparent) Color.Transparent else defaultColor

/**
 * Detail-screen resting backdrop colour, by [DetailBackdropKind]: the
 * variant detail colours, the scheme background (Soothing), or the legacy
 * artwork lerp toward black (light themes keep the scheme background).
 */
fun ThemeAppearance.detailBackdropColor(
    baseOverlayColor: Color,
    schemeBackground: Color,
    isLightTheme: Boolean,
): Color = when (detailBackdropKind) {
    DetailBackdropKind.SYNTHWAVE -> ThemeVariantColors.SYNTHWAVE_DETAIL_BG
    DetailBackdropKind.AURORA -> ThemeVariantColors.AURORA_DETAIL_BG
    DetailBackdropKind.SCHEME_BACKGROUND -> schemeBackground
    DetailBackdropKind.ARTWORK_LERP ->
        if (isLightTheme) schemeBackground else lerpColor(baseOverlayColor, Color.Black, 0.65f)
}

/** Float lerp kept beside its only consumer (DetailScrollState's artwork fold). */
internal fun lerpColor(a: Color, b: Color, fraction: Float): Color =
    androidx.compose.ui.graphics.lerp(a, b, fraction)

/**
 * Filter-chip container colour: the lighter surface step ladder on
 * SURFACE_STEP rows (selected = highest, else container), the solid accent
 * when selected on ACCENT rows, else the site's legacy translucent wash.
 * The one fold behind GlassFilterChip/FilterOptionChip/GlassPill.
 */
@Composable
@ReadOnlyComposable
fun ThemeAppearance.chipContainerColor(
    selected: Boolean,
    legacyUnselected: Color,
    legacySelected: Color = MaterialTheme.colorScheme.primary,
): Color {
    val scheme = MaterialTheme.colorScheme
    return chipContainerColorFor(
        selected = selected,
        legacyUnselected = legacyUnselected,
        legacySelected = legacySelected,
        surfaceContainer = scheme.surfaceContainer,
        surfaceContainerHighest = scheme.surfaceContainerHighest,
    )
}

/** Pure twin of [chipContainerColor] for tests. */
fun ThemeAppearance.chipContainerColorFor(
    selected: Boolean,
    legacyUnselected: Color,
    legacySelected: Color,
    surfaceContainer: Color,
    surfaceContainerHighest: Color,
): Color = when (chips.selectionFill) {
    SelectionFillKind.SURFACE_STEP ->
        if (selected) surfaceContainerHighest else surfaceContainer
    SelectionFillKind.ACCENT ->
        if (selected) legacySelected else legacyUnselected
}

/**
 * Filter-chip content colour: onSurface on the surface step; the legacy
 * selected ink when accent-selected; the site's [legacyUnselectedContent]
 * (default onSurface — sites whose resting label ink was onSurfaceVariant
 * pass it, or the ACCENT arm silently restyles them).
 */
@Composable
@ReadOnlyComposable
fun ThemeAppearance.chipContentColor(
    selected: Boolean,
    legacyUnselectedContent: Color = MaterialTheme.colorScheme.onSurface,
    legacySelectedContent: Color = MaterialTheme.colorScheme.onPrimary,
): Color {
    val scheme = MaterialTheme.colorScheme
    return chipContentColorFor(
        selected = selected,
        legacyUnselectedContent = legacyUnselectedContent,
        legacySelectedContent = legacySelectedContent,
        onSurface = scheme.onSurface,
    )
}

/** Pure twin of [chipContentColor] for tests. */
fun ThemeAppearance.chipContentColorFor(
    selected: Boolean,
    legacyUnselectedContent: Color,
    legacySelectedContent: Color,
    onSurface: Color,
): Color = when (chips.selectionFill) {
    SelectionFillKind.SURFACE_STEP -> onSurface
    SelectionFillKind.ACCENT ->
        if (selected) legacySelectedContent else legacyUnselectedContent
}

/**
 * Selected filter-chip border: none on the surface step (the fill step alone
 * signals selection), the site's legacy accent border on ACCENT rows.
 */
fun ThemeAppearance.chipSelectedBorderColor(legacy: Color): Color = when (chips.selectionFill) {
    SelectionFillKind.SURFACE_STEP -> Color.Transparent
    SelectionFillKind.ACCENT -> legacy
}

/** Count-badge ink: onSurface on the surface step; onPrimary when accent-active; else the legacy accent ink. */
@Composable
@ReadOnlyComposable
fun ThemeAppearance.chipBadgeColor(selected: Boolean, legacyInactive: Color): Color {
    val scheme = MaterialTheme.colorScheme
    return when (chips.selectionFill) {
        SelectionFillKind.SURFACE_STEP -> scheme.onSurface
        SelectionFillKind.ACCENT -> if (selected) scheme.onPrimary else legacyInactive
    }
}

/**
 * Selected-row wash for picker-style rows (not FilterChips): on SURFACE_STEP
 * rows the selected row takes the highest surface step while the resting row
 * keeps the site's [legacyUnselected] tint; on ACCENT rows the site's
 * [legacySelected] wash applies. Chips use [chipContainerColor] instead —
 * a chip's resting step is a fill, a row's is a tint.
 */
@Composable
@ReadOnlyComposable
fun ThemeAppearance.selectionWashColor(
    selected: Boolean,
    legacyUnselected: Color,
    legacySelected: Color,
): Color = selectionWashColorFor(
    selected = selected,
    legacyUnselected = legacyUnselected,
    legacySelected = legacySelected,
    surfaceContainerHighest = MaterialTheme.colorScheme.surfaceContainerHighest,
)

/** Pure twin of [selectionWashColor] for tests. */
fun ThemeAppearance.selectionWashColorFor(
    selected: Boolean,
    legacyUnselected: Color,
    legacySelected: Color,
    surfaceContainerHighest: Color,
): Color = when (chips.selectionFill) {
    SelectionFillKind.SURFACE_STEP ->
        if (selected) surfaceContainerHighest else legacyUnselected
    SelectionFillKind.ACCENT ->
        if (selected) legacySelected else legacyUnselected
}

/**
 * Settings tile (icon chip inside a group/card row) colours: on SURFACE_STEP
 * rows the tile always sits on the highest step with variant ink; on ACCENT
 * rows the active wash/tint applies. Returns (background, tint).
 */
@Composable
@ReadOnlyComposable
fun ThemeAppearance.selectionTileColors(
    active: Boolean,
    legacyActiveBg: Color,
    legacyInactiveBg: Color,
    legacyActiveTint: Color,
    legacyInactiveTint: Color,
): Pair<Color, Color> {
    val scheme = MaterialTheme.colorScheme
    return when (chips.selectionFill) {
        SelectionFillKind.SURFACE_STEP ->
            scheme.surfaceContainerHighest to scheme.onSurfaceVariant
        SelectionFillKind.ACCENT ->
            if (active) legacyActiveBg to legacyActiveTint else legacyInactiveBg to legacyInactiveTint
    }
}

/** Floating nav/dock border colour: solid outline hairline, ghost outlineVariant@0.4, transparent (customization NONE), or [legacy]. */
@Composable
@ReadOnlyComposable
fun ThemeAppearance.chromeBorderColor(legacy: Color): Color {
    val scheme = borderScheme()
    return when (floatingChrome.borderKind) {
        ChromeBorderKind.LEGACY -> legacy
        ChromeBorderKind.GHOST -> scheme.outlineVariant.copy(alpha = 0.4f)
        ChromeBorderKind.HAIRLINE_SOLID -> scheme.outline
        ChromeBorderKind.NONE -> Color.Transparent
    }
}

/**
 * The bundle fold for a site's own decorative [legacy] border (hero chips,
 * on-scrim player chrome, status/selection rings, misc panels): presence
 * and width follow the border bundle — NONE removes the stroke entirely,
 * HAIRLINE_SOLID rows (Minimal, Hairline/Strong bundles) normalize the
 * width to the chrome width (1dp hairline; Strong 2dp) — while the site's
 * colour/brush (semantic state, on-scrim legibility) is preserved.
 * LEGACY/GHOST rows (every untouched variant) render [legacy] unchanged.
 */
fun ThemeAppearance.bundleBorder(legacy: BorderStroke): BorderStroke? = when {
    borders.panelHairlineExplicitNone || floatingChrome.borderKind == ChromeBorderKind.NONE -> null
    floatingChrome.borderKind == ChromeBorderKind.HAIRLINE_SOLID ->
        BorderStroke(floatingChrome.borderWidth ?: 1.dp, legacy.brush)
    else -> legacy
}

/** Floating nav/dock border stroke: [chromeBorderColor] at the row's chrome width (1dp legacy; Strong bundle 2dp). */
@Composable
@ReadOnlyComposable
fun ThemeAppearance.chromeBorder(legacy: Color): BorderStroke =
    BorderStroke(floatingChrome.borderWidth ?: 1.dp, chromeBorderColor(legacy))

/** Floating nav active-item container: surface step, secondary container, or [legacy]. */
@Composable
@ReadOnlyComposable
fun ThemeAppearance.chromeActiveContainerColor(legacy: Color): Color {
    val scheme = MaterialTheme.colorScheme
    return when (floatingChrome.activeContainerKind) {
        ChromeActiveContainerKind.PRIMARY_CONTAINER -> legacy
        ChromeActiveContainerKind.SECONDARY_CONTAINER -> scheme.secondaryContainer
        ChromeActiveContainerKind.SURFACE_STEP -> scheme.surfaceContainerHigh
    }
}

/** Floating nav active-item content colour, or [legacy] on the legacy kind. */
@Composable
@ReadOnlyComposable
fun ThemeAppearance.chromeActiveContentColor(legacy: Color): Color {
    val scheme = MaterialTheme.colorScheme
    return when (floatingChrome.activeContentKind) {
        ChromeActiveContentKind.ON_PRIMARY_CONTAINER -> legacy
        ChromeActiveContentKind.PRIMARY -> scheme.primary
        ChromeActiveContentKind.ON_SURFACE -> scheme.onSurface
    }
}

/** Focused text-field border: NEUTRAL rows pin onSurfaceVariant, ACCENT rows use the accent. */
@Composable
@ReadOnlyComposable
fun ThemeAppearance.fieldFocusedBorderColor(): Color {
    val scheme = MaterialTheme.colorScheme
    return when (borders.fieldFocusKind) {
        FieldFocusKind.ACCENT -> scheme.primary
        FieldFocusKind.NEUTRAL -> scheme.onSurfaceVariant
    }
}

/**
 * Unfocused text-field border: the solid hairline colour, transparent
 * (customization NONE), or the [legacy] wash. The default legacy is the
 * one historical wash — `outlineVariant` at 50% — folded here so call
 * sites never repeat the pair; wrapper sites with their own legacy value
 * still pass it explicitly.
 */
@Composable
@ReadOnlyComposable
fun ThemeAppearance.fieldUnfocusedBorderColor(
    legacy: Color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
): Color =
    when (borders.fieldUnfocusedKind) {
        FieldUnfocusedKind.LEGACY -> legacy
        FieldUnfocusedKind.HAIRLINE_SOLID -> borderScheme().outline
        FieldUnfocusedKind.NONE -> Color.Transparent
    }

/**
 * The panel shadow paired with `settingsGroupContainerColor()` groups: a
 * 2dp drop shadow only in light mode on non-flat rows — light panels need
 * the lift dark panels get from their translucent fills, and flat-panel
 * rows (Minimal) draw hairlines instead of shadows. The one fold behind
 * the settings group/banner/card sites; a second hand-fold of
 * `if (isLight && !flatPanels) Modifier.shadow(2.dp, shape)` is the defect.
 */
@Composable
@ReadOnlyComposable
fun Modifier.lightModePanelShadow(shape: Shape): Modifier =
    if (panelShadowVisibleFor(LocalIsLightTheme.current, LocalThemeAppearance.current.flatPanels)) {
        shadow(2.dp, shape)
    } else {
        this
    }

/** Pure twin of the [lightModePanelShadow] gate for tests. */
internal fun panelShadowVisibleFor(isLightTheme: Boolean, flatPanels: Boolean): Boolean =
    isLightTheme && !flatPanels

/**
 * Primary Play-style action fill. VARIANT_PINNED rows (Minimal) pin to the
 * variant's own scheme primary for the current appearance — the ambient/
 * artwork-derived scheme in home/detail/audio/music subtrees must not
 * recolour the accent (ADR-0023). NEUTRAL_CTA rows (Expressive) use the
 * design's constant neutral in light; in dark the neutral pill read as a
 * second secondary action beside the dark Details pill on device (POCO F1
 * pass, 2026-12-20), so the dark arm fills with the sky accent — the same
 * primaryContainer fill the player's transport already uses. SCHEME rows
 * read the ambient primary.
 */
@Composable
@ReadOnlyComposable
fun ThemeAppearance.primaryActionColor(): Color {
    val scheme = MaterialTheme.colorScheme
    return when (primaryAction.kind) {
        PrimaryActionKind.SCHEME -> scheme.primary
        PrimaryActionKind.NEUTRAL_CTA ->
            if (LocalIsLightTheme.current) ExpressiveColors.ctaNeutral else ExpressiveColors.accent
        PrimaryActionKind.VARIANT_PINNED ->
            pinnedScheme?.invoke(!LocalIsLightTheme.current)?.primary ?: scheme.primary
        PrimaryActionKind.SURFACE_STEP -> scheme.surfaceContainerHigh
    }
}

/** Content ink on [primaryActionColor] (onPrimary of the same source). */
@Composable
@ReadOnlyComposable
fun ThemeAppearance.primaryActionContentColor(): Color {
    val scheme = MaterialTheme.colorScheme
    return when (primaryAction.kind) {
        PrimaryActionKind.SCHEME -> scheme.onPrimary
        PrimaryActionKind.NEUTRAL_CTA ->
            if (LocalIsLightTheme.current) ExpressiveColors.onCtaNeutral else ExpressiveColors.onAccent
        PrimaryActionKind.VARIANT_PINNED ->
            pinnedScheme?.invoke(!LocalIsLightTheme.current)?.onPrimary ?: scheme.onPrimary
        PrimaryActionKind.SURFACE_STEP -> scheme.onSurface
    }
}

/**
 * The mono text style for spec chips/timestamps, or [fallback] on rows with
 * no mono treatment. The one fold behind every
 * `if (expressive) ExpressiveMonoStyle else if (minimal) MinimalMonoStyle`.
 */
@Composable
fun ThemeAppearance.monoStyleOr(fallback: TextStyle): TextStyle = when (typography.monoKind) {
    MonoKind.NONE -> fallback
    MonoKind.EXPRESSIVE -> ExpressiveMonoStyle
    MonoKind.MINIMAL -> MinimalMonoStyle
}

/** Compact fixed-width text for logs and diagnostic output. */
@Composable
fun ThemeAppearance.diagnosticMonoStyle(): TextStyle =
    monoStyleOr(MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace))

/** Hero title style with the site's legibility [shadow] stamped on the variant slot. */
@Composable
@ReadOnlyComposable
fun ThemeAppearance.heroTitleStyle(legacy: TextStyle, shadow: Shadow): TextStyle {
    val type = MaterialTheme.typography
    return when (typography.heroTitleKind) {
        HeroTitleKind.LEGACY -> legacy
        HeroTitleKind.EXPRESSIVE_DISPLAY -> type.displaySmall.copy(shadow = shadow)
        HeroTitleKind.MINIMAL_HEADLINE -> type.headlineLarge.copy(shadow = shadow)
    }
}

/** Media-card title style (the site's TV arm stays at the site). */
@Composable
@ReadOnlyComposable
fun ThemeAppearance.cardTitleStyle(legacy: TextStyle): TextStyle {
    val type = MaterialTheme.typography
    return when (typography.cardTitleKind) {
        CardTitleKind.LEGACY -> legacy
        CardTitleKind.TITLE_SMALL -> type.titleSmall
        CardTitleKind.BODY_MEDIUM_MEDIUM -> type.bodyMedium.copy(fontWeight = FontWeight.Medium)
    }
}

/** Seek-bar track colour, or the site's [legacy] wash on LEGACY rows. */
@Composable
@ReadOnlyComposable
fun ThemeAppearance.seekTrackColor(legacy: Color): Color {
    val scheme = MaterialTheme.colorScheme
    return when (player.seekTrackKind) {
        SeekTrackKind.LEGACY -> legacy
        SeekTrackKind.SURFACE_STEP -> scheme.surfaceContainerHighest
        SeekTrackKind.HAIRLINE -> scheme.outline
    }
}

/** Seek-bar active colour (accent progress thumb/track fill). */
@Composable
@ReadOnlyComposable
fun ThemeAppearance.seekActiveColor(): Color {
    val scheme = MaterialTheme.colorScheme
    return when (player.seekActiveKind) {
        SeekActiveKind.PRIMARY -> scheme.primary
        SeekActiveKind.PRIMARY_CONTAINER -> scheme.primaryContainer
    }
}

/** Video transport fill: primaryContainer on the morph rows, scheme primary elsewhere. */
@Composable
@ReadOnlyComposable
fun ThemeAppearance.transportFillColor(): Color {
    val scheme = MaterialTheme.colorScheme
    return transportFillColorFor(
        primaryContainer = scheme.primaryContainer,
        primary = scheme.primary,
    )
}

/** Pure twin of [transportFillColor] for tests. */
fun ThemeAppearance.transportFillColorFor(primaryContainer: Color, primary: Color): Color =
    when (player.transportKind) {
        TransportKind.PRIMARY_CONTAINER_MORPH -> primaryContainer
        TransportKind.LEGACY_CIRCLE, TransportKind.ACCENT_ROUNDED -> primary
    }

/** Content ink paired with [transportFillColor]. */
@Composable
@ReadOnlyComposable
fun ThemeAppearance.transportContentColor(): Color {
    val scheme = MaterialTheme.colorScheme
    return transportContentColorFor(
        onPrimaryContainer = scheme.onPrimaryContainer,
        onPrimary = scheme.onPrimary,
    )
}

/** Pure twin of [transportContentColor] for tests. */
fun ThemeAppearance.transportContentColorFor(
    onPrimaryContainer: Color,
    onPrimary: Color,
): Color = when (player.transportKind) {
    TransportKind.PRIMARY_CONTAINER_MORPH -> onPrimaryContainer
    TransportKind.LEGACY_CIRCLE, TransportKind.ACCENT_ROUNDED -> onPrimary
}

/**
 * Video transport shape: circle legacy; Expressive morphs the paused state
 * to a 24dp squircle; Minimal takes the variant's extraLarge radius (16dp).
 */
fun ThemeAppearance.transportShape(isPlaying: Boolean): Shape = when (player.transportKind) {
    TransportKind.LEGACY_CIRCLE -> androidx.compose.foundation.shape.CircleShape
    TransportKind.PRIMARY_CONTAINER_MORPH ->
        if (isPlaying) androidx.compose.foundation.shape.CircleShape else RoundedCornerShape(24.dp)
    TransportKind.ACCENT_ROUNDED -> RoundedCornerShape(corners.radii.extraLarge)
}

/**
 * True on rows that draw flat hairline panels (Minimal today): opaque,
 * elevation-free chrome. The predicate behind the former `minimalDock` /
 * `minimal` booleans at dock/sheet sites whose legacy arm also covers
 * Expressive differently — those sites must NOT read the elevation tokens
 * (Expressive's helper elevations are 0, but its legacy site literals are
 * not), so they test this instead.
 */
val ThemeAppearance.flatPanels: Boolean
    get() = borders.panelHairlineWidth != null

/**
 * Home dock capsule alpha: flat-panel rows are fully opaque; rows with a
 * translucent alpha (Expressive dock) use it while the opaque-dock pref is
 * off; otherwise the legacy scrim alpha.
 */
fun ThemeAppearance.dockAlpha(opaquePref: Boolean, legacyScrimAlpha: Float): Float = when {
    flatPanels -> floatingChrome.surfaceAlpha ?: 1f
    floatingChrome.translucentAlpha != null && !opaquePref -> floatingChrome.translucentAlpha
    else -> legacyScrimAlpha
}

/** Play-button label: the label slot at the row's weight, or the site's [legacy] title style. */
@Composable
@ReadOnlyComposable
fun ThemeAppearance.playLabelStyle(legacy: TextStyle): TextStyle {
    val type = MaterialTheme.typography
    return when (primaryAction.playLabelKind) {
        PlayLabelKind.LEGACY -> legacy
        PlayLabelKind.LABEL_SEMIBOLD -> type.labelLarge.copy(fontWeight = FontWeight.SemiBold)
        PlayLabelKind.LABEL_MEDIUM -> type.labelLarge.copy(fontWeight = FontWeight.Medium)
    }
}

/** Secondary-button label (hero Details): the flat label slot at Medium, or [legacy]. */
@Composable
@ReadOnlyComposable
fun ThemeAppearance.secondaryLabelStyle(legacy: TextStyle): TextStyle =
    if (typography.secondaryLabelKind == SecondaryLabelKind.LABEL_MEDIUM) {
        MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Medium)
    } else {
        legacy
    }

/**
 * Home section-header title style. The TV arm (headlineSmall SemiBold on a
 * non-standalone header) is appearance-independent and stays first-class
 * here so the site keeps a single read.
 */
@Composable
@ReadOnlyComposable
fun ThemeAppearance.sectionHeaderStyle(isTv: Boolean, standalone: Boolean): TextStyle {
    val type = MaterialTheme.typography
    return when {
        !isTv && typography.sectionHeaderKind == SectionHeaderKind.EXPRESSIVE_HEADLINE ->
            type.headlineMedium
        !isTv && typography.sectionHeaderKind == SectionHeaderKind.MINIMAL_TITLE_MEDIUM ->
            type.titleMedium.copy(fontWeight = FontWeight.Medium)
        isTv && !standalone -> type.headlineSmall.copy(fontWeight = FontWeight.SemiBold)
        else -> type.titleLarge.copy(fontWeight = FontWeight.SemiBold)
    }
}

/**
 * Primary fill for own-paint sites whose legacy code pinned ONLY Minimal
 * (the clover play badge, the audio play/pause box — sites that build
 * their own paint instead of carrying a `Button`'s): VARIANT_PINNED rows use the variant
 * scheme; every other row — including NEUTRAL_CTA rows, whose legacy sites
 * read the scheme primary — uses the ambient scheme primary.
 */
@Composable
@ReadOnlyComposable
fun ThemeAppearance.pinnedOrSchemePrimary(): Color {
    val scheme = MaterialTheme.colorScheme
    return if (primaryAction.kind == PrimaryActionKind.VARIANT_PINNED) {
        pinnedScheme?.invoke(!LocalIsLightTheme.current)?.primary ?: scheme.primary
    } else {
        scheme.primary
    }
}

/** Content ink paired with [pinnedOrSchemePrimary]. */
@Composable
@ReadOnlyComposable
fun ThemeAppearance.pinnedOrSchemeOnPrimary(): Color {
    val scheme = MaterialTheme.colorScheme
    return if (primaryAction.kind == PrimaryActionKind.VARIANT_PINNED) {
        pinnedScheme?.invoke(!LocalIsLightTheme.current)?.onPrimary ?: scheme.onPrimary
    } else {
        scheme.onPrimary
    }
}

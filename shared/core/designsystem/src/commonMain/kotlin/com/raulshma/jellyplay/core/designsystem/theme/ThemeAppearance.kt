package com.raulshma.jellyplay.core.designsystem.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.raulshma.jellyplay.core.model.ContrastLevel
import racra.compose.smooth_corner_rect_library.AbsoluteSmoothCornerShape

/**
 * The appearance token model (ADR-0024): every visual characteristic a
 * [ThemeVariant] used to smuggle into call sites as `variant == X` branches —
 * corner style and radii, borders, elevation, spacing, chip selection,
 * floating-chrome colours, title weights, mono face, primary-action fill,
 * player transport, motion posture — declared ONCE, per variant, in
 * [ThemeVariant.appearance] (AppearanceRegistry.kt).
 *
 * Components never ask which variant is active. They read the named token
 * (`appearance.corners.shape(...)`, `appearance.spacing.section`,
 * `appearance.chips.selectionFill`, …) or a resolver beside it
 * (AppearanceResolvers.kt). Adding a variant is therefore ONE new registry
 * row in ONE file — the exhaustive `when` refuses to compile until the row
 * declares every characteristic — and zero component edits. Tuning a
 * characteristic (Minimal's border width, radius scale, section spacing, …)
 * is editing that variant's row, never hunting `if (minimal)` sites.
 *
 * Defaults reproduce the STANDARD (legacy) behaviour at every resolver site,
 * so a variant that overrides nothing new renders exactly as the pre-token
 * `else` branches did. Nullable fields mean "no variant treatment — the call
 * site's legacy value applies"; resolvers take that legacy value as a
 * parameter (`appearance.spacing.playerInsetWide ?: 8.dp`).
 *
 * This is the code-level configuration surface for appearance. Variants
 * stay fixed designs on the one variant axis (ADR-0023 chrome floor);
 * users restyle ten bundle-level characteristics over the row from
 * Settings → Advanced customization (`AppearanceCustomizationApply.kt`,
 * ADR-0024 amendment) — finer characteristics stay code-level here.
 */

/** How a variant's corners are constructed: analytic smooth, plain rounded, or squared off. */
enum class CornerStyle { SMOOTH, PLAIN, SQUARE }

/** The five MD3 shape slots a component can ask [ThemeAppearance.corners] to resolve. */
enum class AppearanceShape { EXTRA_SMALL, SMALL, MEDIUM, LARGE, EXTRA_LARGE }

/** Which scheme role a [CardBorderSpec] paints with. GRADIENT blends primary→secondary. */
enum class BorderColorKind { OUTLINE, PRIMARY, PRIMARY_SECONDARY_GRADIENT }

/** One card/detail border: width + colour role + alpha (1f = the role colour unmodified). */
data class CardBorderSpec(
    val width: Dp,
    val colorKind: BorderColorKind,
    val alpha: Float = 1f,
)

/** Focused text-field border: the accent, or a quiet neutral (Minimal). */
enum class FieldFocusKind { ACCENT, NEUTRAL }

/** Unfocused text-field border: the legacy translucent variant, the solid hairline, or none (customization). */
enum class FieldUnfocusedKind { LEGACY, HAIRLINE_SOLID, NONE }

/** How a selected chip/tile fills: solid accent (legacy) or the lighter surface step (Minimal). */
enum class SelectionFillKind { ACCENT, SURFACE_STEP }

/** Which labelled chip text slot a variant pairs with its fill (GlassPill). */
enum class ChipTextKind { TITLE_SMALL, LABEL_LARGE }

/** Floating nav/dock border: legacy translucent, Expressive ghost, the solid hairline, or none (customization). */
enum class ChromeBorderKind { LEGACY, GHOST, HAIRLINE_SOLID, NONE }

/** Floating nav active-item container: primary container, secondary container, or surface step. */
enum class ChromeActiveContainerKind { PRIMARY_CONTAINER, SECONDARY_CONTAINER, SURFACE_STEP }

/** Floating nav active-item content: on-primary-container, primary, or on-surface. */
enum class ChromeActiveContentKind { ON_PRIMARY_CONTAINER, PRIMARY, ON_SURFACE }

/** Which mono face a variant stamps on spec chips/timestamps; NONE keeps the legacy labels. */
enum class MonoKind { NONE, EXPRESSIVE, MINIMAL }

/** Hero title treatment: legacy slot, Expressive display-small, or Minimal headline-large. */
enum class HeroTitleKind { LEGACY, EXPRESSIVE_DISPLAY, MINIMAL_HEADLINE }

/** Media-card title treatment: legacy body-small, Expressive title-small, Minimal 14/20 Medium (bodyMedium slot). */
enum class CardTitleKind { LEGACY, TITLE_SMALL, BODY_MEDIUM_MEDIUM }

/** Home section-header title: legacy title-large, Expressive headline-medium, or Minimal title-medium at Medium. */
enum class SectionHeaderKind { LEGACY, EXPRESSIVE_HEADLINE, MINIMAL_TITLE_MEDIUM }

/** Secondary-button label treatment: legacy title-medium, or the flat label slot at Medium. */
enum class SecondaryLabelKind { LEGACY, LABEL_MEDIUM }

/** Detail Play label treatment: legacy title-medium, or the label slot at SemiBold/Medium. */
enum class PlayLabelKind { LEGACY, LABEL_SEMIBOLD, LABEL_MEDIUM }

/** What fills a primary Play-style action: the ambient scheme primary, the variant's own pinned primary, the neutral CTA, or the flat surface step (customization bundle). */
enum class PrimaryActionKind { SCHEME, VARIANT_PINNED, NEUTRAL_CTA, SURFACE_STEP }

/** Video play/pause transport shape+fill family (the audio shell's Play reads [PrimaryActionKind] instead). */
enum class TransportKind { LEGACY_CIRCLE, PRIMARY_CONTAINER_MORPH, ACCENT_ROUNDED }

/** Seek-bar track: legacy translucent wash, the highest surface step, or the flat hairline colour. */
enum class SeekTrackKind { LEGACY, SURFACE_STEP, HAIRLINE }

/** Seek-bar active colour: scheme primary, or primaryContainer (Expressive). */
enum class SeekActiveKind { PRIMARY, PRIMARY_CONTAINER }

/** Direct Play badge: legacy primary wash, Expressive admin plum, or the hairline accent badge (Minimal). */
enum class DirectPlayBadgeKind { LEGACY, ADMIN, HAIRLINE_ACCENT }

/**
 * Motion expressiveness level (ADR-0025 decision 18): RESTRAINED rows keep
 * the calm scheme character, EXPRESSIVE rows get bounce-capable spatial
 * springs + emphasized effects, INSTANT rows pin the reduced scheme by
 * identity (Minimal — a user cannot customize out of it).
 */
enum class MotionLevel { RESTRAINED, EXPRESSIVE, INSTANT }

/** Full-bleed app background: flat scheme colour, or one of the two gradient variants. */
enum class BackdropBrushKind { NONE, SYNTHWAVE, AURORA }

/** Detail-screen backdrop at rest: artwork-lerped (legacy), scheme background (Soothing), or a variant detail colour. */
enum class DetailBackdropKind { ARTWORK_LERP, SCHEME_BACKGROUND, SYNTHWAVE, AURORA }

/** `containerTint` family for floating chrome over artwork. */
enum class ContainerTintKind { DEFAULT, SYNTHWAVE, AURORA, SOOTHING, MONOCHROME }

/** Mini-player bar fill: the artwork-tinted pill (legacy) or the flat surface step (Minimal). */
enum class MiniPlayerKind { ARTWORK_TINT, SURFACE_STEP }

/** The five corner radii (dp) behind the MD3 shape slots, in slot order. */
data class CornerRadii(
    val extraSmall: Dp,
    val small: Dp,
    val medium: Dp,
    val large: Dp,
    val extraLarge: Dp,
) {
    fun radius(slot: AppearanceShape): Dp = when (slot) {
        AppearanceShape.EXTRA_SMALL -> extraSmall
        AppearanceShape.SMALL -> small
        AppearanceShape.MEDIUM -> medium
        AppearanceShape.LARGE -> large
        AppearanceShape.EXTRA_LARGE -> extraLarge
    }

    companion object {
        /** STANDARD's shipped smooth scale (DefaultShapes). */
        val Standard = CornerRadii(12.dp, 14.dp, 20.dp, 28.dp, 36.dp)
        val Square = CornerRadii(0.dp, 0.dp, 0.dp, 0.dp, 0.dp)
    }
}

/**
 * Corner construction for a variant. [useShapeScale] is the opt-in that makes
 * components resolve shapes through the MD3 slots ([ThemeAppearance.shape])
 * instead of their legacy ShapeCache smooth corners — Minimal only today.
 * It is deliberately separate from [style]: Soothing is PLAIN-cornered but
 * keeps legacy smooth shapes at component sites, and conflating the two
 * would silently re-skin it.
 */
class CornerTokens(
    val style: CornerStyle = CornerStyle.SMOOTH,
    val radii: CornerRadii = CornerRadii.Standard,
    val useShapeScale: Boolean = false,
    /**
     * True when the user's corner-radius customization bundle replaced this
     * row's corners (ADR-0024 amendment). The customization is the explicit
     * Appearance config, so it outranks the older home card-radius pref at
     * poster sites: the home `LocalCardShape` override yields to it.
     */
    val customized: Boolean = false,
    /** Legacy poster-card corner when not on the shape scale (Expressive smooth16; else smooth12). */
    val cardFallbackShape: Shape = ShapeCache.smooth12,
    /** Legacy mini-player corner off the shape scale (Soothing/Monochrome smooth16; else the pill). */
    val miniPlayerFallbackShape: Shape = ShapeCache.smoothPill,
) {
    // Prebuilt plain shapes per slot (body props: excluded from equality,
    // built once per registry row — the rows are process-lifetime singletons).
    val extraSmallShape: RoundedCornerShape = RoundedCornerShape(radii.extraSmall)
    val smallShape: RoundedCornerShape = RoundedCornerShape(radii.small)
    val mediumShape: RoundedCornerShape = RoundedCornerShape(radii.medium)
    val largeShape: RoundedCornerShape = RoundedCornerShape(radii.large)
    val extraLargeShape: RoundedCornerShape = RoundedCornerShape(radii.extraLarge)

    fun plainShape(slot: AppearanceShape): Shape = when (slot) {
        AppearanceShape.EXTRA_SMALL -> extraSmallShape
        AppearanceShape.SMALL -> smallShape
        AppearanceShape.MEDIUM -> mediumShape
        AppearanceShape.LARGE -> largeShape
        AppearanceShape.EXTRA_LARGE -> extraLargeShape
    }

    /** The MD3 [androidx.compose.material3.Shapes] this row builds in JellyPlayTheme. */
    fun materialShapes(): androidx.compose.material3.Shapes = when (style) {
        CornerStyle.SQUARE -> androidx.compose.material3.Shapes(
            extraSmall = RoundedCornerShape(0.dp),
            small = RoundedCornerShape(0.dp),
            medium = RoundedCornerShape(0.dp),
            large = RoundedCornerShape(0.dp),
            extraLarge = RoundedCornerShape(0.dp),
        )
        CornerStyle.PLAIN -> androidx.compose.material3.Shapes(
            extraSmall = extraSmallShape,
            small = smallShape,
            medium = mediumShape,
            large = largeShape,
            extraLarge = extraLargeShape,
        )
        CornerStyle.SMOOTH -> androidx.compose.material3.Shapes(
            extraSmall = AbsoluteSmoothCornerShape(radii.extraSmall, 60),
            small = AbsoluteSmoothCornerShape(radii.small, 60),
            medium = AbsoluteSmoothCornerShape(radii.medium, 60),
            large = AbsoluteSmoothCornerShape(radii.large, 60),
            extraLarge = AbsoluteSmoothCornerShape(radii.extraLarge, 60),
        )
    }
}

/**
 * Border declarations. [card]/[detailCard] are the per-variant specs behind
 * `ThemeVariant.cardBorder`/`detailCardBorder` (null detail = borderless
 * detail surfaces). [panelHairlineWidth] is the component hairline Minimal
 * draws around panels/sheets/tiles (null = components draw none).
 */
data class BorderTokens(
    val card: CardBorderSpec? = CardBorderSpec(1.dp, BorderColorKind.OUTLINE, alpha = 0.3f),
    val detailCard: CardBorderSpec? = null,
    val auroraDetailCard: CardBorderSpec? = null,
    /** Pre-login account/server card border (Synthwave gradient / Soothing soft; null elsewhere). */
    val authCard: CardBorderSpec? = null,
    val panelHairlineWidth: Dp? = null,
    val panelHairlineAlpha: Float = 1f,
    /**
     * The customization bundle explicitly removed panel hairlines (vs. the
     * variant row simply declaring none): `panelHairline()` then resolves to
     * a transparent stroke instead of null, so sites with a legacy fallback
     * (`panelStroke ?: BorderStroke(hairlineBorderColor())`) honour the
     * choice instead of redrawing the legacy border.
     */
    val panelHairlineExplicitNone: Boolean = false,
    val fieldFocusKind: FieldFocusKind = FieldFocusKind.ACCENT,
    val fieldUnfocusedKind: FieldUnfocusedKind = FieldUnfocusedKind.LEGACY,
)

/** Elevation declarations; null = the legacy helper default at the call site.
 * These serve the `ThemeVariant` elevation helpers only — ad-hoc site
 * literals (dialog/dock 0-vs-legacy) read [flatPanels] / flatCapsules
 * instead, because their legacy arms cover variants (Expressive) whose
 * helper elevations differ from the site literal. */
data class ElevationTokens(
    val shadow: Dp? = null,
    val tonal: Dp? = null,
    val card: Dp? = null,
)

/**
 * The variant's spacing scale (4dp-base steps + section rhythm) plus the
 * role-specific overrides sites used to branch on. Null override = the
 * site's legacy literal applies. Defaults are STANDARD's shipped values
 * (ExpressiveSpacing/MinimalSpacing steps coincide except `section`).
 */
data class SpacingTokens(
    val xs: Dp = 4.dp,
    val sm: Dp = 8.dp,
    val md: Dp = 12.dp,
    val lg: Dp = 16.dp,
    val xl: Dp = 24.dp,
    val section: Dp = 24.dp,
    val pageMargin: Dp = 16.dp,
    /** Fixed carousel item spacing (Expressive/Minimal 12dp); null = adaptive info spacing. */
    val itemSpacingOverride: Dp? = null,
    /** Home dock top clearance (Expressive 16dp, Minimal 8dp); null = 4dp legacy. */
    val dockTopPadding: Dp? = null,
    /** Player chrome inset (Expressive 24dp, Minimal 16dp); null = each site's legacy inset. */
    val playerInset: Dp? = null,
    /** Sheet header start inset (Minimal 16dp); null = 24dp legacy. */
    val sheetHeaderInset: Dp? = null,
    /** Settings-group/content padding (Minimal 12/12dp); null = 16/14dp legacy. */
    val groupPaddingHorizontal: Dp? = null,
    val groupPaddingVertical: Dp? = null,
    /** Confirm-dialog content padding (Minimal 20dp); null = 24dp legacy on every other row. */
    val dialogPadding: Dp? = null,
)

/** Chip/pill declarations shared by the three filter-chip implementations. */
data class ChipTokens(
    val selectionFill: SelectionFillKind = SelectionFillKind.ACCENT,
    /** Selected chips emphasise with Bold (legacy); Minimal stays at the base weight. */
    val emphasizeSelectedWithBold: Boolean = true,
    /** GlassPill compact padding (Minimal 12/6dp); null = 16/10dp legacy. */
    val horizontalPadding: Dp? = null,
    val verticalPadding: Dp? = null,
    /**
     * Meta-badge padding (hero year/runtime/rating pills, genre chips, detail
     * facet chips); null = each site's legacy literal (8/3 hero pills, 12/4
     * genre chips, 14/7 facet chips). Minimal's compact 8/2dp replaces all.
     */
    val badgeHorizontalPadding: Dp? = null,
    val badgeVerticalPadding: Dp? = null,
    val textKind: ChipTextKind = ChipTextKind.TITLE_SMALL,
)

/** Floating navigation/dock chrome declarations (nav bar + home dock capsules). */
data class FloatingChromeTokens(
    /** Fully-opaque chrome alpha override (Minimal 1f); null = legacy translucent/pref logic. */
    val surfaceAlpha: Float? = null,
    /** Translucent alpha while the opaque-dock pref is off (Expressive dock 0.8f); null = legacy scrim fn. */
    val translucentAlpha: Float? = null,
    val borderKind: ChromeBorderKind = ChromeBorderKind.LEGACY,
    /** Floating-chrome border width; null = 1dp legacy (Strong bundle: 2dp). */
    val borderWidth: Dp? = null,
    val activeContainerKind: ChromeActiveContainerKind = ChromeActiveContainerKind.PRIMARY_CONTAINER,
    val activeContentKind: ChromeActiveContentKind = ChromeActiveContentKind.ON_PRIMARY_CONTAINER,
    val utilityContentMuted: Boolean = false,
    /** Nav icon size; null = 24dp legacy (Expressive/Minimal reserve 20dp). */
    val iconSize: Dp? = null,
    /** Selected nav label weight; null = Bold legacy (Expressive SemiBold, Minimal Medium). */
    val selectedLabelWeight: FontWeight? = null,
    /** Unselected nav label weight; null = Medium legacy (Minimal Medium). */
    val unselectedLabelWeight: FontWeight? = null,
    /** Home dock shows the mode-switch pill (Expressive only). */
    val showModeSwitch: Boolean = false,
    /**
     * Floating capsules (nav bar, home dock) drop shadow/tonal elevation
     * (Expressive + Minimal); everywhere else the legacy 6/2dp literals
     * apply. Distinct from the elevation helper tokens, whose per-variant
     * values serve the card helpers, not these site literals.
     */
    val flatCapsules: Boolean = false,
    /** Floating-capsule height (nav bar + home dock); null = 56dp nav / 52dp dock legacy. Minimal 48dp. */
    val capsuleHeight: Dp? = null,
    /** Bottom-nav item horizontal padding (labelled); null = 14dp legacy. Minimal 12dp (unlabelled derives −4dp). */
    val itemHorizontalPadding: Dp? = null,
    /** Bottom-nav item vertical padding; null = 10dp legacy. Minimal 6dp. */
    val itemVerticalPadding: Dp? = null,
    /** Home-dock utility IconButton size; null = 44dp legacy. Minimal 40dp. */
    val utilityButtonSize: Dp? = null,
)

/** Typography extras MD3 slots cannot express: mono face + title treatments. */
data class TypographyTokens(
    val monoKind: MonoKind = MonoKind.NONE,
    val screenTitleWeight: FontWeight = FontWeight.Bold,
    val sectionTitleWeight: FontWeight = FontWeight.SemiBold,
    val heroTitleKind: HeroTitleKind = HeroTitleKind.LEGACY,
    val sectionHeaderKind: SectionHeaderKind = SectionHeaderKind.LEGACY,
    val cardTitleKind: CardTitleKind = CardTitleKind.LEGACY,
    val secondaryLabelKind: SecondaryLabelKind = SecondaryLabelKind.LEGACY,
)

/** Primary Play-style action declarations (hero/detail/audio/music Plays). */
data class PrimaryActionTokens(
    val kind: PrimaryActionKind = PrimaryActionKind.SCHEME,
    /** Hero Play height (Expressive 44dp, Minimal 40dp); null = 48dp legacy. */
    val heroButtonHeight: Dp? = null,
    /** Detail Play height (Expressive 48dp, Minimal 56dp tall legacy); null = site legacy (52/56dp). */
    val playButtonHeight: Dp? = null,
    /** Play icon size (Expressive/Minimal hero 20dp); null = site legacy. */
    val iconSize: Dp? = null,
    /** Hero Play horizontal padding (Expressive 24dp, Minimal 16dp); null = 28dp legacy. */
    val horizontalPadding: Dp? = null,
    /**
     * Detail secondary-tile size/height beside Play; null falls back to
     * [playButtonHeight] (so tiles always match Play's height), then to the
     * 56dp square / 48dp vertical legacy. Minimal declares 56dp, matching
     * its tall detail Play row.
     */
    val secondaryTileSize: Dp? = null,
    /** Play fill is one flat colour instead of the legacy same-colour vertical gradient brush. */
    val flatGradient: Boolean = false,
    val playLabelKind: PlayLabelKind = PlayLabelKind.LEGACY,
)

/** Player-chrome declarations (video transport/seek/badges). */
data class PlayerTokens(
    val transportKind: TransportKind = TransportKind.LEGACY_CIRCLE,
    /** Transport glyph size (Expressive 36dp); null = 40dp legacy. */
    val transportIconSize: Dp? = null,
    val seekTrackKind: SeekTrackKind = SeekTrackKind.LEGACY,
    val seekActiveKind: SeekActiveKind = SeekActiveKind.PRIMARY,
    val directPlayBadgeKind: DirectPlayBadgeKind = DirectPlayBadgeKind.LEGACY,
)

/** One-off surface treatments that used to be variant branches at their single site. */
data class ChromeExtrasTokens(
    val miniPlayerKind: MiniPlayerKind = MiniPlayerKind.ARTWORK_TINT,
    /** Music spotlight renders its decorative glow layers (Minimal drops them). */
    val spotlightDecorations: Boolean = true,
    /** Newsletter banner paints the accent brush (Minimal sits on the flat surface + hairline). */
    val accentBanner: Boolean = true,
    /**
     * Newsletter banner uses the compact, symmetric rhythm (6dp outer pad,
     * 16dp/12dp inner pad, 36dp icon tile); false keeps the legacy
     * 8dp / 20dp+16dp / 40dp banner exactly.
     */
    val compactBanner: Boolean = false,
    /** Album artwork morphs through the clover shape (Minimal keeps plain corners). */
    val albumClover: Boolean = true,
)

/** Motion posture declaration; INSTANT is the ReducedMotionScheme pinned by identity. */
data class MotionTokens(
    val level: MotionLevel = MotionLevel.RESTRAINED,
) {
    /** Panels open immediately (T3 Code's default): zeroed cascade delays/durations. */
    val instant: Boolean get() = level == MotionLevel.INSTANT
}

/** Registry facts about a variant (the former ThemeVariant computed props). */
data class AppearanceFacts(
    val isDarkLocked: Boolean = false,
    val allowsOled: Boolean = true,
    /** Monochrome forces OLED surfaces on even without the OLED pref. */
    val forcesOled: Boolean = false,
    /**
     * Whether the user's Contrast level preference actually changes this
     * variant's scheme: true for STANDARD (the cascade branches on it) and
     * the generator-backed variants (the builder forwards it), false for the
     * hand-pinned schemes whose identity is a fixed palette. The Theme leaf
     * disables the Contrast row where this is false instead of letting taps
     * silently no-op.
     */
    val supportsContrastLevel: Boolean = false,
)

/**
 * One variant's complete appearance declaration — the registry row. Built
 * once per variant in AppearanceRegistry.kt and provided through
 * [LocalThemeAppearance] by JellyPlayTheme.
 *
 * The last three builders are the scheme-level characteristics that cannot
 * be plain values (they need the theme's inputs, or composition for font
 * families). [colorSchemeBuilder] null = the STANDARD dynamic/brand cascade
 * in JellyPlayTheme; [typographyBuilder] null = STANDARD (Tv-aware).
 * [fixedDarkScheme] is the variant's own fixed dark scheme for player chrome
 * and ambient-primary pinning (Expressive/Minimal); [oledEligible] wraps the
 * built scheme with OLED surfaces where the variant's background allows it.
 * Not a data class: the builder lambdas make structural equality meaningless,
 * and rows are singletons compared by identity.
 */
class ThemeAppearance(
    // Internal: components must never read the enum (ADR-0024) — only the
    // registry/plumbing and tests in this module may.
    internal val variant: ThemeVariant,
    val facts: AppearanceFacts = AppearanceFacts(),
    val corners: CornerTokens = CornerTokens(),
    val borders: BorderTokens = BorderTokens(),
    val elevation: ElevationTokens = ElevationTokens(),
    val spacing: SpacingTokens = SpacingTokens(),
    val chips: ChipTokens = ChipTokens(),
    val floatingChrome: FloatingChromeTokens = FloatingChromeTokens(),
    val typography: TypographyTokens = TypographyTokens(),
    val primaryAction: PrimaryActionTokens = PrimaryActionTokens(),
    val player: PlayerTokens = PlayerTokens(),
    val chromeExtras: ChromeExtrasTokens = ChromeExtrasTokens(),
    val motion: MotionTokens = MotionTokens(),
    val backdropBrushKind: BackdropBrushKind = BackdropBrushKind.NONE,
    val detailBackdropKind: DetailBackdropKind = DetailBackdropKind.ARTWORK_LERP,
    val tintKind: ContainerTintKind = ContainerTintKind.DEFAULT,
    val scaffoldTransparent: Boolean = false,
    val oledEligible: Boolean = false,
    val fixedDarkScheme: (() -> ColorScheme)? = null,
    val pinnedScheme: ((isDark: Boolean) -> ColorScheme)? = null,
    val colorSchemeBuilder: ((dark: Boolean, accentId: String, contrastLevel: ContrastLevel) -> ColorScheme)? = null,
    val typographyBuilder: (@Composable () -> Typography)? = null,
)

/**
 * The active variant's appearance row. Standard default so previews and
 * shells that skip JellyPlayTheme keep the legacy look. Components read
 * TOKENS from this local — never the variant enum (the picker and the
 * registry itself are the only legitimate enum readers left).
 */
val LocalThemeAppearance = staticCompositionLocalOf {
    ThemeVariant.STANDARD.appearance
}

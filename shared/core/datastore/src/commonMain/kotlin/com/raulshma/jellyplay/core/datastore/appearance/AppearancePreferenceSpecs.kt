package com.raulshma.jellyplay.core.datastore.appearance

import androidx.datastore.preferences.core.Preferences
import com.raulshma.jellyplay.core.datastore.spec.PreferenceSearchSpec
import com.raulshma.jellyplay.core.datastore.spec.PreferenceSpec
import com.raulshma.jellyplay.core.datastore.toEnumOrNull
import com.raulshma.jellyplay.core.model.AppearanceCustomization
import com.raulshma.jellyplay.core.model.AppFontScale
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
import com.raulshma.jellyplay.core.model.BackdropDimLevel
import com.raulshma.jellyplay.core.model.ColorBlindMode
import com.raulshma.jellyplay.core.model.ColorStyle
import com.raulshma.jellyplay.core.model.ContrastLevel
import com.raulshma.jellyplay.core.model.DateFormatPreference
import com.raulshma.jellyplay.core.model.HandMode
import com.raulshma.jellyplay.core.model.HapticsIntensity
import com.raulshma.jellyplay.core.model.IconStyle
import com.raulshma.jellyplay.core.model.ImageDecodeCap
import com.raulshma.jellyplay.core.model.ImageQualityPreset
import com.raulshma.jellyplay.core.model.LayoutMode
import com.raulshma.jellyplay.core.model.ListDensity
import com.raulshma.jellyplay.core.model.OverscrollStyle
import com.raulshma.jellyplay.core.model.PerformanceLevel
import com.raulshma.jellyplay.core.model.PerformanceOverride
import com.raulshma.jellyplay.core.model.PreferenceResetCategory
import com.raulshma.jellyplay.core.model.PressEffectStyle
import com.raulshma.jellyplay.core.model.ThemeMode
import com.raulshma.jellyplay.core.model.TvOverscan
import com.raulshma.jellyplay.core.model.TvUiScale
import com.raulshma.jellyplay.core.datastore.spec.PreferencePlatformRule

/**
 * The appearance &amp; accessibility domain's single preference declaration:
 * one [PreferenceSpec] row per key `AppearanceStore` owns — the canonical
 * persisted key name (which is ALSO the legacy pre-typed-era wire name,
 * declared exactly once), the default, the reset category, and the read/write
 * encoding ([PreferenceSpec.plainBoolean] / [plainInt] / [plainFloat] /
 * [enumRow] / [derived]).
 *
 * `AppearanceStore` is derived from these rows: the `Keys` members rebuild
 * each row's typed key from its wire name, the `read` projection delegates
 * each slice field to its row encoding, the single-key setters and `restore`
 * delegate to the rows' derived writes, and `resetKeysFor` filters the rows by
 * reset category — so a row cannot drift from the machinery that reads or
 * writes it. The migration-carrying reads — `theme_variant`'s legacy
 * synthwave/soothing/monochrome boolean fallback and `performance_level`'s
 * legacy `performance_mode` boolean fallback — live in the [THEME_VARIANT] /
 * [PERFORMANCE_LEVEL] rows' derived lambdas, documented in place below.
 *
 * Not derivable by design (the accepted residuals, the videoplayer/playback
 * precedent):
 *  - the lowercase normalization of `theme_variant` writes stays at the
 *    setter/restore call sites — the setter is the clamp owner (the
 *    `plainFloat` transform precedent: the derived write stores the raw
 *    value, the row's [THEME_VARIANT] encode is the identity);
 *  - the variant-name → accent-row dispatch in `setVariantAccent` stays
 *    hand-written in the store (a cross-row routing table, not a row
 *    encoding).
 *
 * Adding a preference: one row here, one [AppearanceSlice] property, one
 * `read()` row, one `restore()` row (and its setter) — plus one write-through
 * test line; the derivation covers key identity, encodings and reset lists,
 * not the slice plumbing or its coverage.
 *
 * Public (the [com.raulshma.jellyplay.core.datastore.experimental
 * .ExperimentalPreferenceSpecs] precedent): the settings feature derives its
 * spec-backed catalog rows from [searchEntries], so the object must cross the
 * module boundary even though the store itself stays internal.
 */
object AppearancePreferenceSpecs {

    /**
     * Route kind of the theme & display rows (ADR-0017's appearance split):
     * the plain id the feature layer maps to `Route.ThemeSettings()` — the
     * theme mode/style/accent cluster, the display & accessibility knobs, the
     * TV overscan pair, Reduce Motion and the Eye care pair
     * ([Route.AppearanceSettings] is the domain hub).
     */
    const val ROUTE_THEME_SETTINGS = "theme_settings"

    /**
     * Route kind of the library/card browsing rows (ADR-0017): the plain id
     * the feature layer maps to `Route.LibraryDisplaySettings()`.
     */
    const val ROUTE_LIBRARY_DISPLAY_SETTINGS = "library_display_settings"

    /**
     * Route kind of the media-detail presentation rows (ADR-0017): the plain
     * id the feature layer maps to `Route.DetailDisplaySettings()`.
     */
    const val ROUTE_DETAIL_DISPLAY_SETTINGS = "detail_display_settings"

    /**
     * Route kind of the Poster & Media Tags studio rows: the
     * plain id the feature layer maps to `Route.MediaTagSettings()`.
     */
    const val ROUTE_MEDIA_TAG_SETTINGS = "media_tag_settings"

    /**
     * Route kind of the navigation/global-chrome rows (ADR-0017): the plain
     * id the feature layer maps to `Route.NavigationDisplaySettings()`.
     */
    const val ROUTE_NAVIGATION_DISPLAY_SETTINGS = "navigation_display_settings"

    /**
     * Route kind shared by every settings-search row that deep-links into the
     * Performance hub (the master level dial + the granular effect/buffer
     * overrides) — the plain id the feature layer maps to
     * `Route.PerformanceSettings()`. Declared beside the appearance leaf
     * kinds because the hub's appearance-side rows are declared in this
     * object; the playback domain's buffer rows cross-reference the same
     * constant (the `ss_cat_playback` rows carry it too), so both domains'
     * catalogs map one route kind to one hub route.
     */
    const val ROUTE_PERFORMANCE_SETTINGS = "performance_settings"

    // ------------------------------------------------------------------
    // Theme engine
    // ------------------------------------------------------------------

    val THEME_MODE: PreferenceSpec<ThemeMode> = PreferenceSpec.enumRow(
        keyName = "theme_mode",
        default = ThemeMode.SYSTEM,
        resetCategory = PreferenceResetCategory.APPEARANCE,
        search = PreferenceSearchSpec(
            id = "theme_mode",
            titleKey = "ss_theme_mode_title",
            subtitleKey = "ss_theme_mode_subtitle",
            categoryKey = "ss_cat_appearance",
            keywords = listOf("theme", "mode", "light", "dark", "system", "black"),
            routeKind = ROUTE_THEME_SETTINGS,
        ),
    )

    val CONTRAST_LEVEL: PreferenceSpec<ContrastLevel> = PreferenceSpec.enumRow(
        keyName = "contrast_level",
        default = ContrastLevel.DEFAULT,
        resetCategory = PreferenceResetCategory.APPEARANCE,
        search = PreferenceSearchSpec(
            id = "contrast",
            titleKey = "ss_contrast_title",
            subtitleKey = "ss_contrast_subtitle",
            categoryKey = "ss_cat_appearance",
            keywords = listOf("contrast", "accessibility", "legibility", "readability"),
            routeKind = ROUTE_THEME_SETTINGS,
            isAdvanced = true,
        ),
    )

    val DYNAMIC_THEMING: PreferenceSpec<Boolean> = PreferenceSpec.plainBoolean(
        keyName = "dynamic_theming",
        default = true,
        resetCategory = PreferenceResetCategory.APPEARANCE,
        search = PreferenceSearchSpec(
            id = "dynamic_theming",
            titleKey = "ss_dynamic_theming_title",
            subtitleKey = "ss_dynamic_theming_subtitle",
            categoryKey = "ss_cat_appearance",
            keywords = listOf("dynamic", "artwork", "colors", "theme", "wallpaper"),
            routeKind = ROUTE_THEME_SETTINGS,
        ),
    )

    val OLED_MODE: PreferenceSpec<Boolean> = PreferenceSpec.plainBoolean(
        keyName = "oled_mode",
        default = false,
        resetCategory = PreferenceResetCategory.APPEARANCE,
        search = PreferenceSearchSpec(
            id = "oled_mode",
            titleKey = "ss_oled_mode_title",
            subtitleKey = "ss_oled_mode_subtitle",
            categoryKey = "ss_cat_appearance",
            keywords = listOf("oled", "black", "amoled", "pure black", "battery"),
            routeKind = ROUTE_THEME_SETTINGS,
        ),
    )

    /*
     * The master UI performance level (the one dial over the app's
     * decorative-effect budget) — the spec-backed successor of the flat
     * `performance_mode` boolean beside it. The row is a derived STRING slot
     * persisting the [PerformanceLevel] NAME: absent key falls back to the
     * legacy boolean (true → PERFORMANCE, false → STANDARD — the
     * [THEME_VARIANT] legacy-boolean migration pattern), so existing installs
     * and old backups keep their posture with no migration write; an invalid
     * stored name serves the default. `setPerformanceLevel` mirrors the
     * legacy boolean (`level == PERFORMANCE`) on every write so raw legacy
     * readers and old-app downgrades stay coherent — the boolean row is
     * therefore never written by its own derived write, only through the
     * level setter / restore.
     *
     * The search entry KEEPS the old row's id ("performance_mode") and its
     * ss_* title/subtitle keys so the existing search index, deep links and
     * search strings stay valid; its route kind points at the Performance
     * hub ([ROUTE_PERFORMANCE_SETTINGS]) — the hub renders the master dial
     * (the appearance screen keeps a quick picker beside a Customize
     * deep-link).
     */
    val PERFORMANCE_LEVEL: PreferenceSpec<PerformanceLevel> = PreferenceSpec.derived(
        keyName = "performance_level",
        default = PerformanceLevel.STANDARD,
        resetCategory = PreferenceResetCategory.APPEARANCE,
        read = { prefs, raw ->
            when {
                raw == null -> when {
                    PERFORMANCE_MODE.readFrom(prefs) -> PerformanceLevel.PERFORMANCE
                    else -> PerformanceLevel.STANDARD
                }
                // Corruption (an unparseable name) serves the default — same
                // stance as the enumRow rows; it does NOT re-enter the legacy
                // fallback (a present-but-garbage slot is not an upgrade).
                else -> raw.toEnumOrNull<PerformanceLevel>() ?: PerformanceLevel.STANDARD
            }
        },
        encode = { it.name },
        search = PreferenceSearchSpec(
            id = "performance_mode",
            titleKey = "ss_performance_mode_title",
            subtitleKey = "ss_performance_mode_subtitle",
            categoryKey = "ss_cat_appearance",
            keywords = listOf("performance", "speed", "lag", "battery", "animations", "level", "balanced", "tuning"),
            routeKind = ROUTE_PERFORMANCE_SETTINGS,
            isAdvanced = true,
        ),
    )

    /**
     * The legacy `performance_mode` boolean surface. Not projected as a slice
     * field of its own — the slice's `performanceMode` boolean is DERIVED off
     * the [PERFORMANCE_LEVEL] row's read. This key is written only by the
     * level setter / restore (the legacy mirror) and read only by the
     * [PERFORMANCE_LEVEL] row's migration (and reset with the rest of the
     * appearance keys); declared so its wire name, default and reset
     * participation live with the rows instead of as magic literals (the
     * playback domain's FORCE_DIRECT_PLAY precedent).
     */
    val PERFORMANCE_MODE: PreferenceSpec<Boolean> = PreferenceSpec.plainBoolean(
        keyName = "performance_mode",
        default = false,
        resetCategory = PreferenceResetCategory.APPEARANCE,
    )

    // ------------------------------------------------------------------
    // Performance overrides: the granular tri-state rows (AUTO follows the
    // master level's default; ON/OFF win over every level default) plus the
    // image memory-cache percent (0 = AUTO, RAM-tiered; else an explicit
    // percent the owning setter clamps into 5..35).
    // ------------------------------------------------------------------

    val PERF_ANIMATIONS: PreferenceSpec<PerformanceOverride> = PreferenceSpec.enumRow(
        keyName = "perf_animations",
        default = PerformanceOverride.AUTO,
        resetCategory = PreferenceResetCategory.APPEARANCE,
        search = PreferenceSearchSpec(
            id = "perf_animations",
            titleKey = "ss_perf_animations_title",
            subtitleKey = "ss_perf_animations_subtitle",
            categoryKey = "ss_cat_appearance",
            keywords = listOf("animations", "motion", "suppress"),
            routeKind = ROUTE_PERFORMANCE_SETTINGS,
            isAdvanced = true,
        ),
    )

    val PERF_SHARED_ELEMENTS: PreferenceSpec<PerformanceOverride> = PreferenceSpec.enumRow(
        keyName = "perf_shared_elements",
        default = PerformanceOverride.AUTO,
        resetCategory = PreferenceResetCategory.APPEARANCE,
        search = PreferenceSearchSpec(
            id = "perf_shared_elements",
            titleKey = "ss_perf_shared_elements_title",
            subtitleKey = "ss_perf_shared_elements_subtitle",
            categoryKey = "ss_cat_appearance",
            keywords = listOf("shared element", "transition", "container"),
            routeKind = ROUTE_PERFORMANCE_SETTINGS,
            isAdvanced = true,
        ),
    )

    val PERF_NAV_TRANSITIONS: PreferenceSpec<PerformanceOverride> = PreferenceSpec.enumRow(
        keyName = "perf_nav_transitions",
        default = PerformanceOverride.AUTO,
        resetCategory = PreferenceResetCategory.APPEARANCE,
        search = PreferenceSearchSpec(
            id = "perf_nav_transitions",
            titleKey = "ss_perf_nav_transitions_title",
            subtitleKey = "ss_perf_nav_transitions_subtitle",
            categoryKey = "ss_cat_appearance",
            keywords = listOf("transitions", "navigation", "instant"),
            routeKind = ROUTE_PERFORMANCE_SETTINGS,
            isAdvanced = true,
        ),
    )

    val PERF_IMAGE_DECODE_CAP: PreferenceSpec<ImageDecodeCap> = PreferenceSpec.enumRow(
        keyName = "perf_image_decode_cap",
        default = ImageDecodeCap.AUTO,
        resetCategory = PreferenceResetCategory.APPEARANCE,
        search = PreferenceSearchSpec(
            id = "perf_image_decode_cap",
            titleKey = "ss_perf_image_decode_cap_title",
            subtitleKey = "ss_perf_image_decode_cap_subtitle",
            categoryKey = "ss_cat_appearance",
            keywords = listOf("decode", "resolution", "image quality"),
            routeKind = ROUTE_PERFORMANCE_SETTINGS,
            isAdvanced = true,
        ),
    )

    val PERF_IMAGE_CROSSFADE: PreferenceSpec<PerformanceOverride> = PreferenceSpec.enumRow(
        keyName = "perf_image_crossfade",
        default = PerformanceOverride.AUTO,
        resetCategory = PreferenceResetCategory.APPEARANCE,
        search = PreferenceSearchSpec(
            id = "perf_image_crossfade",
            titleKey = "ss_perf_image_crossfade_title",
            subtitleKey = "ss_perf_image_crossfade_subtitle",
            categoryKey = "ss_cat_appearance",
            keywords = listOf("crossfade", "fade"),
            routeKind = ROUTE_PERFORMANCE_SETTINGS,
            isAdvanced = true,
        ),
    )

    val PERF_BLURHASH: PreferenceSpec<PerformanceOverride> = PreferenceSpec.enumRow(
        keyName = "perf_blurhash",
        default = PerformanceOverride.AUTO,
        resetCategory = PreferenceResetCategory.APPEARANCE,
        search = PreferenceSearchSpec(
            id = "perf_blurhash",
            titleKey = "ss_perf_blurhash_title",
            subtitleKey = "ss_perf_blurhash_subtitle",
            categoryKey = "ss_cat_appearance",
            keywords = listOf("blurhash", "placeholder"),
            routeKind = ROUTE_PERFORMANCE_SETTINGS,
            isAdvanced = true,
        ),
    )

    val PERF_QUALITY_BADGES: PreferenceSpec<PerformanceOverride> = PreferenceSpec.enumRow(
        keyName = "perf_quality_badges",
        default = PerformanceOverride.AUTO,
        resetCategory = PreferenceResetCategory.APPEARANCE,
        search = PreferenceSearchSpec(
            id = "perf_quality_badges",
            titleKey = "ss_perf_quality_badges_title",
            subtitleKey = "ss_perf_quality_badges_subtitle",
            categoryKey = "ss_cat_appearance",
            keywords = listOf("badges", "quality"),
            routeKind = ROUTE_PERFORMANCE_SETTINGS,
            isAdvanced = true,
        ),
    )

    val PERF_AMBIENT_HERO_VIDEO: PreferenceSpec<PerformanceOverride> = PreferenceSpec.enumRow(
        keyName = "perf_ambient_hero_video",
        default = PerformanceOverride.AUTO,
        resetCategory = PreferenceResetCategory.APPEARANCE,
        search = PreferenceSearchSpec(
            id = "perf_ambient_hero_video",
            titleKey = "ss_perf_ambient_hero_video_title",
            subtitleKey = "ss_perf_ambient_hero_video_subtitle",
            categoryKey = "ss_cat_appearance",
            keywords = listOf("ambient", "hero", "video"),
            routeKind = ROUTE_PERFORMANCE_SETTINGS,
            isAdvanced = true,
        ),
    )

    val PERF_BACKDROP_BLUR: PreferenceSpec<PerformanceOverride> = PreferenceSpec.enumRow(
        keyName = "perf_backdrop_blur",
        default = PerformanceOverride.AUTO,
        resetCategory = PreferenceResetCategory.APPEARANCE,
        search = PreferenceSearchSpec(
            id = "perf_backdrop_blur",
            titleKey = "ss_perf_backdrop_blur_title",
            subtitleKey = "ss_perf_backdrop_blur_subtitle",
            categoryKey = "ss_cat_appearance",
            keywords = listOf("blur", "backdrop"),
            routeKind = ROUTE_PERFORMANCE_SETTINGS,
            isAdvanced = true,
        ),
    )

    val PERF_SCREENSAVER_MOTION: PreferenceSpec<PerformanceOverride> = PreferenceSpec.enumRow(
        keyName = "perf_screensaver_motion",
        default = PerformanceOverride.AUTO,
        resetCategory = PreferenceResetCategory.APPEARANCE,
        search = PreferenceSearchSpec(
            id = "perf_screensaver_motion",
            titleKey = "ss_perf_screensaver_motion_title",
            subtitleKey = "ss_perf_screensaver_motion_subtitle",
            categoryKey = "ss_cat_appearance",
            keywords = listOf("screensaver", "ken burns", "motion"),
            routeKind = ROUTE_PERFORMANCE_SETTINGS,
            isAdvanced = true,
        ),
    )

    /**
     * The image memory-cache size override, in percent of the heap.
     * `0` = AUTO (the RAM-tiered default: 12% on small heaps, 20% otherwise);
     * any explicit value is clamped into 5..35 by the owning setter (the
     * clamp owner — the [com.raulshma.jellyplay.core.datastore.playback
     * .PlaybackPreferenceSpecs.FORCE_TRANSCODE_ABOVE_HEIGHT] precedent), so
     * no min/max bounds are declared here (the 0-sentinel + band shape is
     * not expressible as a contiguous range).
     */
    val IMAGE_MEMORY_CACHE_PERCENT: PreferenceSpec<Int> = PreferenceSpec.plainInt(
        keyName = "image_memory_cache_percent",
        default = 0,
        resetCategory = PreferenceResetCategory.APPEARANCE,
        search = PreferenceSearchSpec(
            id = "image_memory_cache_percent",
            titleKey = "ss_image_memory_cache_title",
            subtitleKey = "ss_image_memory_cache_subtitle",
            categoryKey = "ss_cat_appearance",
            keywords = listOf("memory cache", "ram", "image cache"),
            routeKind = ROUTE_PERFORMANCE_SETTINGS,
            isAdvanced = true,
        ),
    )

    /**
     * The performance rows as one group (the master level + the granular
     * overrides beside their legacy boolean), concatenated into [all] — the
     * reset derivation and the derivation-integrity test iterate the group
     * exactly like the rest of the declaration.
     */
    private val performanceRows: List<PreferenceSpec<*>> = listOf(
        PERFORMANCE_MODE,
        PERFORMANCE_LEVEL,
        PERF_ANIMATIONS,
        PERF_SHARED_ELEMENTS,
        PERF_NAV_TRANSITIONS,
        PERF_IMAGE_DECODE_CAP,
        PERF_IMAGE_CROSSFADE,
        PERF_BLURHASH,
        PERF_QUALITY_BADGES,
        PERF_AMBIENT_HERO_VIDEO,
        PERF_BACKDROP_BLUR,
        PERF_SCREENSAVER_MOTION,
        IMAGE_MEMORY_CACHE_PERCENT,
    )

    // ------------------------------------------------------------------
    // Accents + theme style variant (with the legacy boolean pairing)
    // ------------------------------------------------------------------

    val ACCENT_COLOR_SWATCH: PreferenceSpec<String> = PreferenceSpec.derived(
        keyName = "accent_color_swatch",
        default = "dynamic",
        resetCategory = PreferenceResetCategory.APPEARANCE,
        read = { _, raw -> raw ?: "dynamic" },
        encode = { it },
        search = PreferenceSearchSpec(
            // The search hit reuses the enum's core_ui_* faces (the fold):
            // the catalog row declares no ss_*_title twin.
            titleKey = "core_ui_accent_color_title",
            id = "accent_color",
            subtitleKey = "core_ui_accent_color_subtitle",
            categoryKey = "ss_cat_appearance",
            keywords = listOf("accent", "color", "theme", "swatch", "palette", "customize"),
            routeKind = ROUTE_THEME_SETTINGS,
        ),
    )

    val COLOR_STYLE: PreferenceSpec<ColorStyle> = PreferenceSpec.enumRow(
        keyName = "color_style",
        default = ColorStyle.TONAL_SPOT,
        resetCategory = PreferenceResetCategory.APPEARANCE,
        search = PreferenceSearchSpec(
            // The search hit reuses the enum's core_ui_* faces (the fold):
            // the catalog row declares no ss_*_title twin.
            titleKey = "core_ui_color_style_title",
            id = "color_style",
            subtitleKey = "core_ui_color_style_subtitle",
            categoryKey = "ss_cat_appearance",
            keywords = listOf("color style", "palette", "vibe", "generated", "mood", "theme"),
            routeKind = ROUTE_THEME_SETTINGS,
        ),
    )

    /**
     * The active theme style (a raw lowercase [com.raulshma.jellyplay.core
     * .designsystem.theme.ThemeVariant] name — the picker offers literal
     * variant strings, not an enum). Reads the stored name; on absence falls
     * back to the legacy single-purpose booleans ([SYNTHWAVE_MODE] /
     * [SOOTHING_MODE] / [MONOCHROME_MODE], declared beside this row) so
     * upgrades and old backups keep the user's theme with no migration
     * write. The legacy booleans are never written again; they remain in the
     * APPEARANCE reset list.
     *
     * The derived write is the identity — the lowercase normalization of
     * `setThemeVariant` / `restore` stays at those call sites (the setter is
     * the clamp owner; the persisted canonical form must stay lowercase for
     * the raw-string comparisons downstream).
     */
    val THEME_VARIANT: PreferenceSpec<String> = PreferenceSpec.derived(
        keyName = "theme_variant",
        default = "standard",
        resetCategory = PreferenceResetCategory.APPEARANCE,
        read = { prefs, raw ->
            raw ?: when {
                SYNTHWAVE_MODE.readFrom(prefs) -> "synthwave"
                SOOTHING_MODE.readFrom(prefs) -> "soothing"
                MONOCHROME_MODE.readFrom(prefs) -> "monochrome"
                else -> "standard"
            }
        },
        encode = { it },
        search = PreferenceSearchSpec(
            // The search hit restates the row's screen title (the fold): the
            // catalog row declares no ss_*_title twin.
            titleKey = "settings_theme_style",
            id = "theme_style",
            subtitleKey = "ss_theme_style_subtitle",
            categoryKey = "ss_cat_appearance",
            keywords = listOf("theme", "style", "variant", "synthwave", "soothing", "monochrome", "vivid", "aurora", "sakura", "vector", "pop", "expressive", "minimal", "flat", "pastel", "neon", "retro", "look"),
            routeKind = ROUTE_THEME_SETTINGS,
        ),
    )

    /**
     * The legacy `synthwave_mode` boolean surface. Not an [AppearanceSlice]
     * field — since the [THEME_VARIANT] raw string owns the projection, this
     * key is read only by the [THEME_VARIANT] row's migration (and reset with
     * the rest of the appearance keys); declared so its wire name, default
     * and reset participation live with the rows instead of as magic literals
     * (the playback domain's FORCE_DIRECT_PLAY precedent).
     */
    val SYNTHWAVE_MODE: PreferenceSpec<Boolean> = PreferenceSpec.plainBoolean(
        keyName = "synthwave_mode",
        default = false,
        resetCategory = PreferenceResetCategory.APPEARANCE,
    )

    val SYNTHWAVE_ACCENT: PreferenceSpec<String> = PreferenceSpec.derived(
        keyName = "synthwave_accent",
        default = "magenta",
        resetCategory = PreferenceResetCategory.APPEARANCE,
        read = { _, raw -> raw ?: "magenta" },
        encode = { it },
    )

    /** Legacy single-purpose boolean — see [SYNTHWAVE_MODE]. */
    val SOOTHING_MODE: PreferenceSpec<Boolean> = PreferenceSpec.plainBoolean(
        keyName = "soothing_mode",
        default = false,
        resetCategory = PreferenceResetCategory.APPEARANCE,
    )

    val SOOTHING_ACCENT: PreferenceSpec<String> = PreferenceSpec.derived(
        keyName = "soothing_accent",
        default = "ocean",
        resetCategory = PreferenceResetCategory.APPEARANCE,
        read = { _, raw -> raw ?: "ocean" },
        encode = { it },
    )

    /** Legacy single-purpose boolean — see [SYNTHWAVE_MODE]. */
    val MONOCHROME_MODE: PreferenceSpec<Boolean> = PreferenceSpec.plainBoolean(
        keyName = "monochrome_mode",
        default = false,
        resetCategory = PreferenceResetCategory.APPEARANCE,
    )

    val VIVID_ACCENT: PreferenceSpec<String> = PreferenceSpec.derived(
        keyName = "vivid_accent",
        default = "punch",
        resetCategory = PreferenceResetCategory.APPEARANCE,
        read = { _, raw -> raw ?: "punch" },
        encode = { it },
    )

    val AURORA_ACCENT: PreferenceSpec<String> = PreferenceSpec.derived(
        keyName = "aurora_accent",
        default = "emerald",
        resetCategory = PreferenceResetCategory.APPEARANCE,
        read = { _, raw -> raw ?: "emerald" },
        encode = { it },
    )

    val SAKURA_ACCENT: PreferenceSpec<String> = PreferenceSpec.derived(
        keyName = "sakura_accent",
        default = "rose",
        resetCategory = PreferenceResetCategory.APPEARANCE,
        read = { _, raw -> raw ?: "rose" },
        encode = { it },
    )

    val VECTOR_POP_ACCENT: PreferenceSpec<String> = PreferenceSpec.derived(
        keyName = "vector_pop_accent",
        default = "cobalt",
        resetCategory = PreferenceResetCategory.APPEARANCE,
        read = { _, raw -> raw ?: "cobalt" },
        encode = { it },
    )

    // ------------------------------------------------------------------
    // Theme polish: colored rating pills, the daily theme
    // rotation and the scoped icon style — the three rows the Theme & display
    // leaf's advanced section renders beside the variant cluster.
    // ------------------------------------------------------------------

    /**
     * Board-aware parental-rating pills (`ParentalRatingPalette`) on details
     * and player overlays. Default on — the pills shipped colored, so the
     * toggle only adds the quiet neutral chrome as the opt-out.
     */
    val COLORED_RATINGS_ENABLED: PreferenceSpec<Boolean> = PreferenceSpec.plainBoolean(
        keyName = "colored_ratings_enabled",
        default = true,
        resetCategory = PreferenceResetCategory.APPEARANCE,
        search = PreferenceSearchSpec(
            id = "colored_ratings",
            titleKey = "ss_colored_ratings_title",
            subtitleKey = "ss_colored_ratings_subtitle",
            categoryKey = "ss_cat_appearance",
            keywords = listOf("rating", "parental", "age", "pill", "color", "board", "fsk", "classified", "certificate"),
            routeKind = ROUTE_THEME_SETTINGS,
            isAdvanced = true,
        ),
    )

    /**
     * Opt-in daily random theme rotation: while on, the effective theme
     * variant is a deterministic pick seeded by the local calendar day (the
     * `dailyThemeVariant` fold in core:designsystem) over the stored variant.
     * Default off — the stored variant applies.
     */
    val DAILY_THEME_ROTATION_ENABLED: PreferenceSpec<Boolean> = PreferenceSpec.plainBoolean(
        keyName = "daily_theme_rotation_enabled",
        default = false,
        resetCategory = PreferenceResetCategory.APPEARANCE,
        search = PreferenceSearchSpec(
            id = "daily_theme_rotation",
            titleKey = "ss_daily_theme_rotation_title",
            subtitleKey = "ss_daily_theme_rotation_subtitle",
            categoryKey = "ss_cat_appearance",
            keywords = listOf("theme", "daily", "random", "rotate", "rotation", "shuffle", "auto", "variant", "surprise"),
            routeKind = ROUTE_THEME_SETTINGS,
            isAdvanced = true,
        ),
    )

    /** The scoped icon style (tags / badges / detail chips / activity icons). Persistence is the enum NAME. */
    val ICON_STYLE: PreferenceSpec<IconStyle> = PreferenceSpec.enumRow(
        keyName = "icon_style",
        default = IconStyle.LUCIDE,
        resetCategory = PreferenceResetCategory.APPEARANCE,
        search = PreferenceSearchSpec(
            id = "icon_style",
            titleKey = "ss_icon_style_title",
            subtitleKey = "ss_icon_style_subtitle",
            categoryKey = "ss_cat_appearance",
            keywords = listOf("icon", "style", "emoji", "lucide", "material", "glyph", "badge", "chip", "tag"),
            routeKind = ROUTE_THEME_SETTINGS,
            isAdvanced = true,
        ),
    )

    // ------------------------------------------------------------------
    // Accessibility + comfort toggles
    // ------------------------------------------------------------------

    val REDUCE_MOTION_ENABLED: PreferenceSpec<Boolean> = PreferenceSpec.plainBoolean(
        keyName = "reduce_motion_enabled",
        default = false,
        resetCategory = PreferenceResetCategory.APPEARANCE,
        search = PreferenceSearchSpec(
            id = "reduce_motion",
            titleKey = "ss_reduce_motion_title",
            subtitleKey = "ss_reduce_motion_subtitle",
            categoryKey = "ss_cat_appearance",
            keywords = listOf("motion", "reduce", "animations", "parallax", "effects"),
            routeKind = ROUTE_THEME_SETTINGS,
            isAdvanced = true,
        ),
    )

    val BLUE_LIGHT_FILTER_ENABLED: PreferenceSpec<Boolean> = PreferenceSpec.plainBoolean(
        keyName = "blue_light_filter_enabled",
        default = false,
        resetCategory = PreferenceResetCategory.APPEARANCE,
        search = PreferenceSearchSpec(
            id = "blue_light_filter",
            titleKey = "ss_blue_light_filter_title",
            subtitleKey = "ss_blue_light_filter_subtitle",
            categoryKey = "ss_cat_appearance",
            keywords = listOf("blue light", "amber", "eye care", "night", "filter", "tint"),
            routeKind = ROUTE_THEME_SETTINGS,
            isAdvanced = true,
        ),
    )

    val BLUE_LIGHT_FILTER_STRENGTH: PreferenceSpec<Float> = PreferenceSpec.plainFloat(
        keyName = "blue_light_filter_strength",
        default = 0.3f,
        resetCategory = PreferenceResetCategory.APPEARANCE,
        search = PreferenceSearchSpec(
            id = "blue_light_strength",
            titleKey = "ss_blue_light_strength_title",
            subtitleKey = "ss_blue_light_strength_subtitle",
            categoryKey = "ss_cat_appearance",
            keywords = listOf("blue light", "strength", "amber", "intensity", "overlay"),
            routeKind = ROUTE_THEME_SETTINGS,
            isAdvanced = true,
        ),
    )

    val BACKDROP_THEME_MUSIC_ENABLED: PreferenceSpec<Boolean> = PreferenceSpec.plainBoolean(
        keyName = "backdrop_theme_music_enabled",
        default = false,
        resetCategory = PreferenceResetCategory.APPEARANCE,
        search = PreferenceSearchSpec(
            id = "theme_music",
            titleKey = "ss_theme_music_title",
            subtitleKey = "ss_theme_music_subtitle",
            categoryKey = "ss_cat_appearance",
            keywords = listOf("theme", "music", "backdrop", "ambience", "song", "score"),
            routeKind = ROUTE_THEME_SETTINGS,
            isAdvanced = true,
        ),
    )

    /**
     * The details screen's external-award badges (OMDb/oscars-derived): show
     * the award/rating badge row under the title. Default on.
     */
    val DETAILS_AWARDS_BADGES_ENABLED: PreferenceSpec<Boolean> = PreferenceSpec.plainBoolean(
        keyName = "details_awards_badges_enabled",
        default = true,
        resetCategory = PreferenceResetCategory.APPEARANCE,
        search = PreferenceSearchSpec(
            id = "awards_badges",
            titleKey = "ss_awards_badges_title",
            subtitleKey = "ss_awards_badges_subtitle",
            categoryKey = "ss_cat_appearance",
            keywords = listOf("awards", "omdb", "oscars", "ratings", "badge"),
            routeKind = ROUTE_LIBRARY_DISPLAY_SETTINGS,
        ),
    )

    /**
     * Haptics reset under `MISC_APP`, not `APPEARANCE` — the one row of this
     * store in another category (the drift the row declaration pins: the
     * pre-spec hand-written reset list had already lost it once).
     */
    val HAPTICS_ENABLED: PreferenceSpec<Boolean> = PreferenceSpec.plainBoolean(
        keyName = "haptics_enabled",
        default = true,
        resetCategory = PreferenceResetCategory.MISC_APP,
        search = PreferenceSearchSpec(
            id = "haptics_enabled",
            titleKey = "ss_haptics_enabled_title",
            subtitleKey = "ss_haptics_enabled_subtitle",
            categoryKey = "ss_cat_appearance",
            keywords = listOf("haptic", "vibration", "feedback", "vibrate", "touch"),
            routeKind = ROUTE_LIBRARY_DISPLAY_SETTINGS,
            isAdvanced = true,
        ),
    )

    /**
     * Not an APPEARANCE reset row — deliberately declared with a `null` reset
     * category: the EXPERIMENTAL reset LIST entry for this key is owned by
     * `ExperimentalStore` (the reset-owner ledger; the
     * `ExperimentalPreferenceSpecs.APP_LANGUAGE` split precedent). This store
     * owns the key's read/write surface; its reset contribution stays empty,
     * exactly as the hand-written predecessor's category lists did.
     */
    val SHOW_ADVANCED_SETTINGS: PreferenceSpec<Boolean> = PreferenceSpec.plainBoolean(
        keyName = "show_advanced_settings",
        default = false,
        resetCategory = null,
    )

    // ------------------------------------------------------------------
    // Locale-facing + layout knobs
    // ------------------------------------------------------------------

    val DATE_FORMAT_PREFERENCE: PreferenceSpec<DateFormatPreference> = PreferenceSpec.enumRow(
        keyName = "date_format_preference",
        default = DateFormatPreference.SYSTEM,
        resetCategory = PreferenceResetCategory.APPEARANCE,
        search = PreferenceSearchSpec(
            id = "date_format",
            titleKey = "ss_date_format_title",
            subtitleKey = "ss_date_format_subtitle",
            categoryKey = "ss_cat_appearance",
            keywords = listOf("date", "format", "time", "calendar", "day", "month", "year", "display"),
            routeKind = ROUTE_THEME_SETTINGS,
            isAdvanced = true,
        ),
    )

    val APP_FONT_SCALE: PreferenceSpec<AppFontScale> = PreferenceSpec.enumRow(
        keyName = "app_font_scale",
        default = AppFontScale.DEFAULT,
        resetCategory = PreferenceResetCategory.APPEARANCE,
        search = PreferenceSearchSpec(
            id = "font_scale",
            titleKey = "ss_font_scale_title",
            subtitleKey = "ss_font_scale_subtitle",
            categoryKey = "ss_cat_appearance",
            keywords = listOf("font", "size", "text", "scale", "accessibility", "readability", "large", "small"),
            routeKind = ROUTE_THEME_SETTINGS,
            isAdvanced = true,
        ),
    )

    val SCHEDULED_THEME_START_HOUR: PreferenceSpec<Int> = PreferenceSpec.plainInt(
        keyName = "scheduled_theme_start_hour",
        default = 22,
        resetCategory = PreferenceResetCategory.APPEARANCE,
        search = PreferenceSearchSpec(
            id = "scheduled_start",
            titleKey = "ss_scheduled_start_title",
            subtitleKey = "ss_scheduled_start_subtitle",
            categoryKey = "ss_cat_appearance",
            keywords = listOf("theme", "schedule", "start", "hour", "day", "auto"),
            routeKind = ROUTE_THEME_SETTINGS,
            isAdvanced = true,
        ),
    )

    val SCHEDULED_THEME_END_HOUR: PreferenceSpec<Int> = PreferenceSpec.plainInt(
        keyName = "scheduled_theme_end_hour",
        default = 7,
        resetCategory = PreferenceResetCategory.APPEARANCE,
        search = PreferenceSearchSpec(
            id = "scheduled_end",
            titleKey = "ss_scheduled_end_title",
            subtitleKey = "ss_scheduled_end_subtitle",
            categoryKey = "ss_cat_appearance",
            keywords = listOf("theme", "schedule", "end", "hour", "night", "auto"),
            routeKind = ROUTE_THEME_SETTINGS,
            isAdvanced = true,
        ),
    )

    val COLOR_BLIND_MODE: PreferenceSpec<ColorBlindMode> = PreferenceSpec.enumRow(
        keyName = "color_blind_mode",
        default = ColorBlindMode.NONE,
        resetCategory = PreferenceResetCategory.APPEARANCE,
        search = PreferenceSearchSpec(
            id = "color_blind_mode",
            titleKey = "ss_color_blind_mode_title",
            subtitleKey = "ss_color_blind_mode_subtitle",
            categoryKey = "ss_cat_appearance",
            keywords = listOf("color", "blind", "daltonize", "accessibility", "protanopia", "deuteranopia", "tritanopia", "vision"),
            routeKind = ROUTE_THEME_SETTINGS,
            isAdvanced = true,
        ),
    )

    val HAND_MODE: PreferenceSpec<HandMode> = PreferenceSpec.enumRow(
        keyName = "hand_mode",
        default = HandMode.RIGHT,
        resetCategory = PreferenceResetCategory.APPEARANCE,
        search = PreferenceSearchSpec(
            id = "hand_mode",
            titleKey = "ss_hand_mode_title",
            subtitleKey = "ss_hand_mode_subtitle",
            categoryKey = "ss_cat_appearance",
            keywords = listOf("hand", "left", "right", "handed", "accessibility", "mirror", "one-handed"),
            routeKind = ROUTE_THEME_SETTINGS,
            isAdvanced = true,
        ),
    )

    val LAYOUT_MODE: PreferenceSpec<LayoutMode> = PreferenceSpec.enumRow(
        keyName = "layout_mode",
        default = LayoutMode.AUTO,
        resetCategory = PreferenceResetCategory.APPEARANCE,
        search = PreferenceSearchSpec(
            id = "layout_mode",
            // One-key family: a single screen-face key.
            titleKey = "settings_layout_mode",
            subtitleKey = "ss_layout_mode_subtitle",
            categoryKey = "ss_cat_appearance",
            keywords = listOf("layout", "tablet", "phone", "adaptive", "two pane", "window", "compact", "expanded"),
            routeKind = ROUTE_THEME_SETTINGS,
            isAdvanced = true,
        ),
    )

    /**
     * The TV overscan safe-area calibration — the layout-override's
     * form-factor twin: a TV-only display knob, so its search entry is tagged
     * [PreferencePlatformRule.ANDROID_ONLY] (form factor is the runtime
     * `LocalTvMode` axis, not a platform) while the row's screen-side gate is
     * the feature layer's `RowAdmission.Tv`. The default is the guideline 5%.
     */
    val TV_OVERSCAN: PreferenceSpec<TvOverscan> = PreferenceSpec.enumRow(
        keyName = "tv_overscan",
        default = TvOverscan.FIVE,
        resetCategory = PreferenceResetCategory.APPEARANCE,
        search = PreferenceSearchSpec(
            id = "screen_fit",
            // One-key family: a single screen-face key.
            titleKey = "settings_screen_fit",
            subtitleKey = "ss_screen_fit_subtitle",
            categoryKey = "ss_cat_appearance",
            keywords = listOf("screen fit", "overscan", "safe area", "tv", "edge", "cut off", "calibration", "display", "border"),
            routeKind = ROUTE_THEME_SETTINGS,
            platformRule = PreferencePlatformRule.ANDROID_ONLY,
        ),
    )

    /**
     * The TV shell's UI scale — the density multiplier over the whole TV
     * composition (cards, rows, padding, text shrink together). The
     * overscan calibration's sibling: a TV-only display knob, so its search
     * entry is tagged [PreferencePlatformRule.ANDROID_ONLY] (form factor is
     * the runtime `LocalTvMode` axis) while the row's screen-side gate is
     * the feature layer's `RowAdmission.Tv`. The default [TvUiScale.SMALL]
     * shrinks the stock-TV oversized layout; [TvUiScale.DEFAULT] restores it.
     */
    val TV_UI_SCALE: PreferenceSpec<TvUiScale> = PreferenceSpec.enumRow(
        keyName = "tv_ui_scale",
        default = TvUiScale.SMALL,
        resetCategory = PreferenceResetCategory.APPEARANCE,
        search = PreferenceSearchSpec(
            id = "tv_ui_scale",
            // One-key family: a single screen-face key.
            titleKey = "settings_tv_ui_scale",
            subtitleKey = "ss_tv_ui_scale_subtitle",
            categoryKey = "ss_cat_appearance",
            keywords = listOf("ui scale", "density", "size", "tv", "too big", "zoom", "compact", "smaller", "display"),
            routeKind = ROUTE_THEME_SETTINGS,
            platformRule = PreferencePlatformRule.ANDROID_ONLY,
        ),
    )

    // ------------------------------------------------------------------
    // Global display & interaction QoL (opt-in; defaults = shipped behavior)
    // ------------------------------------------------------------------

    /** The app-wide 24-hour clock override (null-system via the `false`/`true` switch; default false = follow system). */
    val TIME_USE_24H: PreferenceSpec<Boolean> = PreferenceSpec.plainBoolean(
        keyName = "time_use_24h",
        default = false,
        resetCategory = PreferenceResetCategory.APPEARANCE,
        search = PreferenceSearchSpec(
            id = "time_use_24h",
            titleKey = "ss_time_use_24h_title",
            subtitleKey = "ss_time_use_24h_subtitle",
            categoryKey = "ss_cat_appearance",
            keywords = listOf("24 hour", "24h", "clock", "time", "format", "am", "pm"),
            routeKind = ROUTE_NAVIGATION_DISPLAY_SETTINGS,
        ),
    )

    /** The media cards' animated press-scale. Default on. */
    val CARD_PRESS_ANIMATIONS: PreferenceSpec<Boolean> = PreferenceSpec.plainBoolean(
        keyName = "card_press_animations",
        default = true,
        resetCategory = PreferenceResetCategory.APPEARANCE,
        search = PreferenceSearchSpec(
            id = "card_press_animations",
            titleKey = "ss_card_press_animations_title",
            subtitleKey = "ss_card_press_animations_subtitle",
            categoryKey = "ss_cat_appearance",
            keywords = listOf("press", "animation", "scale", "cards", "touch", "effect"),
            routeKind = ROUTE_NAVIGATION_DISPLAY_SETTINGS,
        ),
    )

    /** The pull-to-refresh gesture master toggle (home + detail surfaces). Default on. */
    val PULL_TO_REFRESH_ENABLED: PreferenceSpec<Boolean> = PreferenceSpec.plainBoolean(
        keyName = "pull_to_refresh_enabled",
        default = true,
        resetCategory = PreferenceResetCategory.MISC_APP,
        search = PreferenceSearchSpec(
            id = "pull_to_refresh_enabled",
            titleKey = "ss_pull_to_refresh_title",
            subtitleKey = "ss_pull_to_refresh_subtitle",
            categoryKey = "ss_cat_appearance",
            keywords = listOf("pull", "refresh", "swipe", "gesture", "edge"),
            routeKind = ROUTE_NAVIGATION_DISPLAY_SETTINGS,
        ),
    )

    /** The app-wide backdrop dim level (a multiplier over each surface's own scrim). Default = shipped look. */
    val APP_BACKDROP_DIM: PreferenceSpec<BackdropDimLevel> = PreferenceSpec.enumRow(
        keyName = "app_backdrop_dim",
        default = BackdropDimLevel.DEFAULT,
        resetCategory = PreferenceResetCategory.APPEARANCE,
        search = PreferenceSearchSpec(
            id = "app_backdrop_dim",
            titleKey = "ss_app_backdrop_dim_title",
            subtitleKey = "ss_app_backdrop_dim_subtitle",
            categoryKey = "ss_cat_appearance",
            keywords = listOf("backdrop", "dim", "scrim", "darken", "brightness", "overlay"),
            routeKind = ROUTE_NAVIGATION_DISPLAY_SETTINGS,
        ),
    )

    /** The confirmation-haptic strength remap. Default = shipped mapping. */
    val HAPTICS_INTENSITY: PreferenceSpec<HapticsIntensity> = PreferenceSpec.enumRow(
        keyName = "haptics_intensity",
        default = HapticsIntensity.MEDIUM,
        resetCategory = PreferenceResetCategory.APPEARANCE,
        search = PreferenceSearchSpec(
            id = "haptics_intensity",
            titleKey = "ss_haptics_intensity_title",
            subtitleKey = "ss_haptics_intensity_subtitle",
            categoryKey = "ss_cat_appearance",
            keywords = listOf("haptic", "vibration", "intensity", "feedback", "strength", "buzz"),
            routeKind = ROUTE_NAVIGATION_DISPLAY_SETTINGS,
        ),
    )

    /** The server image-request quality override. Default = original (no parameter). */
    val IMAGE_QUALITY_PRESET: PreferenceSpec<ImageQualityPreset> = PreferenceSpec.enumRow(
        keyName = "image_quality_preset",
        default = ImageQualityPreset.ORIGINAL,
        resetCategory = PreferenceResetCategory.APPEARANCE,
        search = PreferenceSearchSpec(
            id = "image_quality_preset",
            titleKey = "ss_image_quality_title",
            subtitleKey = "ss_image_quality_subtitle",
            categoryKey = "ss_cat_appearance",
            keywords = listOf("image", "quality", "poster", "resolution", "bandwidth", "compression", "jpeg"),
            routeKind = ROUTE_NAVIGATION_DISPLAY_SETTINGS,
        ),
    )

    /** Settings/list row density. Default = shipped spacing. */
    val APP_LIST_DENSITY: PreferenceSpec<ListDensity> = PreferenceSpec.enumRow(
        keyName = "app_list_density",
        default = ListDensity.DEFAULT,
        resetCategory = PreferenceResetCategory.APPEARANCE,
        search = PreferenceSearchSpec(
            id = "app_list_density",
            titleKey = "ss_app_list_density_title",
            subtitleKey = "ss_app_list_density_subtitle",
            categoryKey = "ss_cat_appearance",
            keywords = listOf("list", "density", "compact", "roomy", "spacing", "row", "padding"),
            routeKind = ROUTE_NAVIGATION_DISPLAY_SETTINGS,
        ),
    )

    /** The press-feedback style for clickable surfaces. Default = Material ripple. */
    val APP_PRESS_EFFECT: PreferenceSpec<PressEffectStyle> = PreferenceSpec.enumRow(
        keyName = "app_press_effect",
        default = PressEffectStyle.DEFAULT,
        resetCategory = PreferenceResetCategory.APPEARANCE,
        search = PreferenceSearchSpec(
            id = "app_press_effect",
            titleKey = "ss_app_press_effect_title",
            subtitleKey = "ss_app_press_effect_subtitle",
            categoryKey = "ss_cat_appearance",
            keywords = listOf("ripple", "press", "effect", "touch", "feedback", "indication", "click"),
            routeKind = ROUTE_NAVIGATION_DISPLAY_SETTINGS,
        ),
    )

    /** Flat cards: remove the card shells' elevation/shadow. Default off. */
    val APP_FLAT_CARDS: PreferenceSpec<Boolean> = PreferenceSpec.plainBoolean(
        keyName = "app_flat_cards",
        default = false,
        resetCategory = PreferenceResetCategory.APPEARANCE,
        search = PreferenceSearchSpec(
            id = "app_flat_cards",
            titleKey = "ss_app_flat_cards_title",
            subtitleKey = "ss_app_flat_cards_subtitle",
            categoryKey = "ss_cat_appearance",
            keywords = listOf("flat", "cards", "elevation", "shadow", "depth", "borderless"),
            routeKind = ROUTE_NAVIGATION_DISPLAY_SETTINGS,
        ),
    )

    // ── Advanced appearance customization (ADR-0024 amendment): the ten
    // bundle-level characteristics the user restyles over the active
    // variant row. Every row defaults to its VARIANT_DEFAULT (the shipped
    // variant design); the rows are advanced-gated search entries on the
    // Theme & display leaf.

    val APPEARANCE_CORNER_RADIUS: PreferenceSpec<CornerRadiusPreference> = PreferenceSpec.enumRow(
        keyName = "appearance_corner_radius",
        default = CornerRadiusPreference.VARIANT_DEFAULT,
        resetCategory = PreferenceResetCategory.APPEARANCE,
        search = PreferenceSearchSpec(
            id = "appearance_corner_radius",
            titleKey = "ss_appearance_corner_radius_title",
            subtitleKey = "ss_appearance_corner_radius_subtitle",
            categoryKey = "ss_cat_appearance",
            keywords = listOf("corner", "radius", "rounded", "square", "curved"),
            routeKind = ROUTE_THEME_SETTINGS,
            isAdvanced = true,
        ),
    )

    val APPEARANCE_BORDER_STYLE: PreferenceSpec<BorderStylePreference> = PreferenceSpec.enumRow(
        keyName = "appearance_border_style",
        default = BorderStylePreference.VARIANT_DEFAULT,
        resetCategory = PreferenceResetCategory.APPEARANCE,
        search = PreferenceSearchSpec(
            id = "appearance_border_style",
            titleKey = "ss_appearance_border_style_title",
            subtitleKey = "ss_appearance_border_style_subtitle",
            categoryKey = "ss_cat_appearance",
            keywords = listOf("border", "outline", "stroke", "hairline", "edge"),
            routeKind = ROUTE_THEME_SETTINGS,
            isAdvanced = true,
        ),
    )

    val APPEARANCE_PANEL_STYLE: PreferenceSpec<PanelStylePreference> = PreferenceSpec.enumRow(
        keyName = "appearance_panel_style",
        default = PanelStylePreference.VARIANT_DEFAULT,
        resetCategory = PreferenceResetCategory.APPEARANCE,
        search = PreferenceSearchSpec(
            id = "appearance_panel_style",
            titleKey = "ss_appearance_panel_style_title",
            subtitleKey = "ss_appearance_panel_style_subtitle",
            categoryKey = "ss_cat_appearance",
            keywords = listOf("panel", "flat", "hairline", "chrome", "surface"),
            routeKind = ROUTE_THEME_SETTINGS,
            isAdvanced = true,
        ),
    )

    val APPEARANCE_SPACING_SCALE: PreferenceSpec<SpacingScalePreference> = PreferenceSpec.enumRow(
        keyName = "appearance_spacing_scale",
        default = SpacingScalePreference.VARIANT_DEFAULT,
        resetCategory = PreferenceResetCategory.APPEARANCE,
        search = PreferenceSearchSpec(
            id = "appearance_spacing_scale",
            titleKey = "ss_appearance_spacing_scale_title",
            subtitleKey = "ss_appearance_spacing_scale_subtitle",
            categoryKey = "ss_cat_appearance",
            keywords = listOf("spacing", "padding", "density", "margins", "roomy", "compact"),
            routeKind = ROUTE_THEME_SETTINGS,
            isAdvanced = true,
        ),
    )

    val APPEARANCE_ELEVATION: PreferenceSpec<ElevationPreference> = PreferenceSpec.enumRow(
        keyName = "appearance_elevation",
        default = ElevationPreference.VARIANT_DEFAULT,
        resetCategory = PreferenceResetCategory.APPEARANCE,
        search = PreferenceSearchSpec(
            id = "appearance_elevation",
            titleKey = "ss_appearance_elevation_title",
            subtitleKey = "ss_appearance_elevation_subtitle",
            categoryKey = "ss_cat_appearance",
            keywords = listOf("elevation", "shadow", "depth", "flat", "raised"),
            routeKind = ROUTE_THEME_SETTINGS,
            isAdvanced = true,
        ),
    )

    val APPEARANCE_CHIP_SELECTION: PreferenceSpec<ChipSelectionPreference> = PreferenceSpec.enumRow(
        keyName = "appearance_chip_selection",
        default = ChipSelectionPreference.VARIANT_DEFAULT,
        resetCategory = PreferenceResetCategory.APPEARANCE,
        search = PreferenceSearchSpec(
            id = "appearance_chip_selection",
            titleKey = "ss_appearance_chip_selection_title",
            subtitleKey = "ss_appearance_chip_selection_subtitle",
            categoryKey = "ss_cat_appearance",
            keywords = listOf("chip", "selection", "selected", "filter", "pill"),
            routeKind = ROUTE_THEME_SETTINGS,
            isAdvanced = true,
        ),
    )

    val APPEARANCE_MOTION_STYLE: PreferenceSpec<MotionStylePreference> = PreferenceSpec.enumRow(
        keyName = "appearance_motion_style",
        default = MotionStylePreference.VARIANT_DEFAULT,
        resetCategory = PreferenceResetCategory.APPEARANCE,
        search = PreferenceSearchSpec(
            id = "appearance_motion_style",
            titleKey = "ss_appearance_motion_style_title",
            subtitleKey = "ss_appearance_motion_style_subtitle",
            categoryKey = "ss_cat_appearance",
            keywords = listOf("motion", "animation", "instant", "transition"),
            routeKind = ROUTE_THEME_SETTINGS,
            isAdvanced = true,
        ),
    )

    val APPEARANCE_MONO_VALUES: PreferenceSpec<MonoValuesPreference> = PreferenceSpec.enumRow(
        keyName = "appearance_mono_values",
        default = MonoValuesPreference.VARIANT_DEFAULT,
        resetCategory = PreferenceResetCategory.APPEARANCE,
        search = PreferenceSearchSpec(
            id = "appearance_mono_values",
            titleKey = "ss_appearance_mono_values_title",
            subtitleKey = "ss_appearance_mono_values_subtitle",
            categoryKey = "ss_cat_appearance",
            keywords = listOf("mono", "monospace", "numbers", "values", "font"),
            routeKind = ROUTE_THEME_SETTINGS,
            isAdvanced = true,
        ),
    )

    val APPEARANCE_TITLE_WEIGHT: PreferenceSpec<TitleWeightPreference> = PreferenceSpec.enumRow(
        keyName = "appearance_title_weight",
        default = TitleWeightPreference.VARIANT_DEFAULT,
        resetCategory = PreferenceResetCategory.APPEARANCE,
        search = PreferenceSearchSpec(
            id = "appearance_title_weight",
            titleKey = "ss_appearance_title_weight_title",
            subtitleKey = "ss_appearance_title_weight_subtitle",
            categoryKey = "ss_cat_appearance",
            keywords = listOf("title", "weight", "bold", "heading", "font"),
            routeKind = ROUTE_THEME_SETTINGS,
            isAdvanced = true,
        ),
    )

    val APPEARANCE_PRIMARY_FILL: PreferenceSpec<PrimaryFillPreference> = PreferenceSpec.enumRow(
        keyName = "appearance_primary_fill",
        default = PrimaryFillPreference.VARIANT_DEFAULT,
        resetCategory = PreferenceResetCategory.APPEARANCE,
        search = PreferenceSearchSpec(
            id = "appearance_primary_fill",
            titleKey = "ss_appearance_primary_fill_title",
            subtitleKey = "ss_appearance_primary_fill_subtitle",
            categoryKey = "ss_cat_appearance",
            keywords = listOf("primary", "play", "button", "fill", "accent"),
            routeKind = ROUTE_THEME_SETTINGS,
            isAdvanced = true,
        ),
    )

    /** The scrollable containers' overscroll effect. Default = platform. */
    val APP_OVERSCROLL_STYLE: PreferenceSpec<OverscrollStyle> = PreferenceSpec.enumRow(
        keyName = "app_overscroll_style",
        default = OverscrollStyle.PLATFORM,
        resetCategory = PreferenceResetCategory.APPEARANCE,
        search = PreferenceSearchSpec(
            id = "app_overscroll_style",
            titleKey = "ss_app_overscroll_title",
            subtitleKey = "ss_app_overscroll_subtitle",
            categoryKey = "ss_cat_appearance",
            keywords = listOf("overscroll", "scroll", "glow", "stretch", "bounce", "edge"),
            routeKind = ROUTE_NAVIGATION_DISPLAY_SETTINGS,
        ),
    )

    // ------------------------------------------------------------------
    // Settings-search standalone entries: catalog facts without a single
    // backing knob of this store.
    // ------------------------------------------------------------------

    /**
     * The theme-scheduler highlight-alias row: its screen face IS the
     * theme_mode row (the deep-link highlights through the feature's
     * alias table), so this is a catalog fact, not a knob declaration.
     */
    private val searchThemeScheduler = PreferenceSearchSpec(
        id = "theme_scheduler",
        titleKey = "ss_theme_scheduler_title",
        subtitleKey = "ss_theme_scheduler_subtitle",
        categoryKey = "ss_cat_appearance",
        keywords = listOf("theme", "scheduler", "day", "night", "auto", "time", "scheduled", "dark", "light"),
        routeKind = ROUTE_THEME_SETTINGS,
        isAdvanced = true,
    )

    /**
     * The per-variant accent picker row: it dispatches to the active
     * variant's accent row ([SYNTHWAVE_ACCENT] / [SOOTHING_ACCENT] /
     * [VIVID_ACCENT] / …) — a cross-row routing owned by the store, not a
     * knob of its own.
     */
    private val searchStyleAccent = PreferenceSearchSpec(
        id = "style_accent",
        titleKey = "ss_style_accent_title",
        subtitleKey = "ss_style_accent_subtitle",
        categoryKey = "ss_cat_appearance",
        keywords = listOf("accent", "color", "swatch", "synthwave", "soothing", "vivid", "aurora", "sakura", "vector", "neon", "theme"),
        routeKind = ROUTE_THEME_SETTINGS,
        isAdvanced = true,
    )

    /**
     * Every row this store declares, in [AppearanceSlice] property order
     * (with the legacy-only boolean rows beside the [THEME_VARIANT] row that
     * reads them). The reset derivation below and the derivation-integrity
     * test both iterate this — a row declared but forgotten here falls out of
     * reset coverage and is caught by the JVM reset-coverage guard.
     */
    val all: List<PreferenceSpec<*>> = listOf(
        DYNAMIC_THEMING,
        THEME_MODE,
        CONTRAST_LEVEL,
        OLED_MODE,
        *performanceRows.toTypedArray(),
        ACCENT_COLOR_SWATCH,
        COLOR_STYLE,
        THEME_VARIANT,
        SYNTHWAVE_MODE,
        SYNTHWAVE_ACCENT,
        SOOTHING_MODE,
        SOOTHING_ACCENT,
        MONOCHROME_MODE,
        VIVID_ACCENT,
        AURORA_ACCENT,
        SAKURA_ACCENT,
        VECTOR_POP_ACCENT,
        COLORED_RATINGS_ENABLED,
        DAILY_THEME_ROTATION_ENABLED,
        ICON_STYLE,
        SHOW_ADVANCED_SETTINGS,
        REDUCE_MOTION_ENABLED,
        BLUE_LIGHT_FILTER_ENABLED,
        BLUE_LIGHT_FILTER_STRENGTH,
        BACKDROP_THEME_MUSIC_ENABLED,
        DETAILS_AWARDS_BADGES_ENABLED,
        HAPTICS_ENABLED,
        DATE_FORMAT_PREFERENCE,
        APP_FONT_SCALE,
        SCHEDULED_THEME_START_HOUR,
        SCHEDULED_THEME_END_HOUR,
        COLOR_BLIND_MODE,
        HAND_MODE,
        LAYOUT_MODE,
        TV_OVERSCAN,
        TV_UI_SCALE,
        TIME_USE_24H,
        CARD_PRESS_ANIMATIONS,
        PULL_TO_REFRESH_ENABLED,
        APP_BACKDROP_DIM,
        HAPTICS_INTENSITY,
        IMAGE_QUALITY_PRESET,
        APP_LIST_DENSITY,
        APP_PRESS_EFFECT,
        APP_FLAT_CARDS,
        APP_OVERSCROLL_STYLE,
        APPEARANCE_CORNER_RADIUS,
        APPEARANCE_BORDER_STYLE,
        APPEARANCE_PANEL_STYLE,
        APPEARANCE_SPACING_SCALE,
        APPEARANCE_ELEVATION,
        APPEARANCE_CHIP_SELECTION,
        APPEARANCE_MOTION_STYLE,
        APPEARANCE_MONO_VALUES,
        APPEARANCE_TITLE_WEIGHT,
        APPEARANCE_PRIMARY_FILL,
    )

    /**
     * Category reset participation, derived as the rows whose declared
     * [PreferenceSpec.resetCategory] is [category] — `APPEARANCE` for every
     * key but [HAPTICS_ENABLED] (`MISC_APP`), while [SHOW_ADVANCED_SETTINGS]
     * carries no category here (its EXPERIMENTAL list entry is
     * `ExperimentalStore`'s — see that row's KDoc). The facade aggregates
     * these lists instead of a central `when` switch.
     */
    internal fun resetKeysFor(category: PreferenceResetCategory): List<Preferences.Key<*>> =
        all.filter { it.resetCategory == category }.map { it.typedKey() }

    /**
     * The domain's settings-search declarations, in the settings feature's
     * catalog order: every row
     * above that carries a [PreferenceSearchSpec], plus the two standalone
     * entries ([searchThemeScheduler], [searchStyleAccent]). The settings
     * feature derives its spec-backed catalog rows from this list over its
     * ordered record spine; the theme group's order here is the theme
     * group's catalog order (library_view_mode and nav_labels stay
     * feature-side residuals — their knobs live in stores without spec
     * machinery).
     */
    val searchEntries: List<PreferenceSearchSpec> = listOf(
        DATE_FORMAT_PREFERENCE.searchEntry(),
        APP_FONT_SCALE.searchEntry(),
        COLOR_BLIND_MODE.searchEntry(),
        HAND_MODE.searchEntry(),
        searchThemeScheduler,
        THEME_MODE.searchEntry(),
        THEME_VARIANT.searchEntry(),
        searchStyleAccent,
        COLORED_RATINGS_ENABLED.searchEntry(),
        DAILY_THEME_ROTATION_ENABLED.searchEntry(),
        ICON_STYLE.searchEntry(),
        DYNAMIC_THEMING.searchEntry(),
        OLED_MODE.searchEntry(),
        CONTRAST_LEVEL.searchEntry(),
        LAYOUT_MODE.searchEntry(),
        TV_OVERSCAN.searchEntry(),
        TV_UI_SCALE.searchEntry(),
        BACKDROP_THEME_MUSIC_ENABLED.searchEntry(),
        DETAILS_AWARDS_BADGES_ENABLED.searchEntry(),
        ACCENT_COLOR_SWATCH.searchEntry(),
        COLOR_STYLE.searchEntry(),
        SCHEDULED_THEME_START_HOUR.searchEntry(),
        SCHEDULED_THEME_END_HOUR.searchEntry(),
        HAPTICS_ENABLED.searchEntry(),
        PERFORMANCE_LEVEL.searchEntry(),
        PERF_ANIMATIONS.searchEntry(),
        PERF_SHARED_ELEMENTS.searchEntry(),
        PERF_NAV_TRANSITIONS.searchEntry(),
        PERF_IMAGE_DECODE_CAP.searchEntry(),
        PERF_IMAGE_CROSSFADE.searchEntry(),
        PERF_BLURHASH.searchEntry(),
        PERF_QUALITY_BADGES.searchEntry(),
        PERF_AMBIENT_HERO_VIDEO.searchEntry(),
        PERF_BACKDROP_BLUR.searchEntry(),
        PERF_SCREENSAVER_MOTION.searchEntry(),
        IMAGE_MEMORY_CACHE_PERCENT.searchEntry(),
        REDUCE_MOTION_ENABLED.searchEntry(),
        BLUE_LIGHT_FILTER_ENABLED.searchEntry(),
        BLUE_LIGHT_FILTER_STRENGTH.searchEntry(),
        TIME_USE_24H.searchEntry(),
        CARD_PRESS_ANIMATIONS.searchEntry(),
        PULL_TO_REFRESH_ENABLED.searchEntry(),
        APP_BACKDROP_DIM.searchEntry(),
        HAPTICS_INTENSITY.searchEntry(),
        IMAGE_QUALITY_PRESET.searchEntry(),
        APP_LIST_DENSITY.searchEntry(),
        APP_PRESS_EFFECT.searchEntry(),
        APP_FLAT_CARDS.searchEntry(),
        APP_OVERSCROLL_STYLE.searchEntry(),
        APPEARANCE_CORNER_RADIUS.searchEntry(),
        APPEARANCE_BORDER_STYLE.searchEntry(),
        APPEARANCE_PANEL_STYLE.searchEntry(),
        APPEARANCE_SPACING_SCALE.searchEntry(),
        APPEARANCE_ELEVATION.searchEntry(),
        APPEARANCE_CHIP_SELECTION.searchEntry(),
        APPEARANCE_MOTION_STYLE.searchEntry(),
        APPEARANCE_MONO_VALUES.searchEntry(),
        APPEARANCE_TITLE_WEIGHT.searchEntry(),
        APPEARANCE_PRIMARY_FILL.searchEntry(),
    )

    /** The projection hook for [searchEntries]: a row's declared search entry. */
    private fun PreferenceSpec<*>.searchEntry(): PreferenceSearchSpec =
        requireNotNull(search) { "row '$keyName' declares no search entry" }
}

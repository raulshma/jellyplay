package com.raulshma.jellyplay.core.datastore.appearance

import androidx.compose.runtime.Immutable
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.raulshma.jellyplay.core.datastore.sliceStateFlow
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
import com.raulshma.jellyplay.core.model.PerformancePosture
import com.raulshma.jellyplay.core.model.PreferenceResetCategory
import com.raulshma.jellyplay.core.model.PressEffectStyle
import com.raulshma.jellyplay.core.model.ThemeMode
import com.raulshma.jellyplay.core.model.TvOverscan
import com.raulshma.jellyplay.core.model.TvUiScale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.serialization.Serializable

/**
 * Deep module owning the **appearance &amp; accessibility** preference domain:
 * theme/contrast/oled/dynamic/accent/color-style, the theme style variant
 * (standard/synthwave/soothing/monochrome/vivid/aurora/sakura/vector_pop/expressive) with
 * its per-variant accents, reduce-motion, blue-light filter,
 * font scale, date format, colour-blind mode, hand mode, haptics, scheduled
 * theme hours, backdrop theme music, the master performance level with its
 * granular override rows, and the advanced-settings toggle.
 *
 * Extracted from the `UserPreferencesStore` god object so this concern owns its
 * keys, setters, read projection, and reset list end-to-end. Mirrors the
 * `PlaybackStore` / `ServerIdentityStore` shape.
 *
 * **Spec derivation**: every key this store owns is declared exactly once as a row in
 * [AppearancePreferenceSpecs] (wire name, default, reset category, read/write
 * encoding) and the machinery below is derived from those rows — each [Keys]
 * member rebuilds its row's typed key from the row's wire name, each [read]
 * projection row delegates to its row encoding, the single-key setters and
 * [restore] delegate to the rows' derived writes, and [resetKeysFor] filters
 * the rows by reset category. The migration semantics (the legacy
 * synthwave/soothing/monochrome booleans → [AppearanceSlice.themeVariant]
 * fallback) live in the [AppearancePreferenceSpecs.THEME_VARIANT] row's
 * encoding now, next to the key it applies to.
 *
 * **Cross-key invariants owned here (hand-written by decision):**
 *  - [setThemeVariant] / `restore` normalize the variant to lowercase before
 *    writing the raw slot (the setter is the clamp owner).
 *  - [setVariantAccent] routes a variant name to the right accent row — a
 *    cross-row dispatch table, not a row encoding.
 *  - [setPerformanceLevel] / `restore` mirror the legacy `performance_mode`
 *    boolean (`level == PERFORMANCE`) beside the level, and `restore`
 *    reconciles old backup JSON that carries only the boolean (see
 *    [resolvedPerformanceLevel]).
 *
 * **Theme style invariant:** a single `theme_variant` key selects the active
 * variant — variants are inherently mutually exclusive. The legacy
 * `synthwave_mode` / `soothing_mode` / `monochrome_mode` booleans are not
 * written but still drive the `themeVariant` derivation so existing installs
 * (and old backups) keep their theme; they remain in the reset list.
 *
 * **Storage:** reuses the shared `"user_prefs"` DataStore; key strings match the
 * legacy `UserPreferencesStore.Keys` names — no migration file.
 *
 * **Residual (accepted):** the slice plumbing stays hand-written by the
 * no-reflection rule — adding a preference still means one
 * [AppearancePreferenceSpecs] row + one [AppearanceSlice] property + one
 * [read] / [restore] row (and its setter) + one write-through test line. See
 * the spec KDoc.
 */
class AppearanceStore constructor(
    private val dataStore: DataStore<Preferences>,
    private val externalScope: CoroutineScope,
) {
    private val scope = externalScope

    /**
     * The store's DataStore keys, each derived from its
     * [AppearancePreferenceSpecs] row — the member rebuilds the row's typed
     * key from the row's single-declared wire name (`Preferences.Key`
     * equality is name-based, so these interoperate with any hand-built key
     * of the same name). Kept as a plain object rather than folded into the
     * rows because it is the reflection anchor for the JVM reset-coverage
     * guard.
     */
    internal object Keys {
        val THEME_MODE = stringPreferencesKey(AppearancePreferenceSpecs.THEME_MODE.keyName)
        val CONTRAST_LEVEL = stringPreferencesKey(AppearancePreferenceSpecs.CONTRAST_LEVEL.keyName)
        val DYNAMIC_THEMING = booleanPreferencesKey(AppearancePreferenceSpecs.DYNAMIC_THEMING.keyName)
        val OLED_MODE = booleanPreferencesKey(AppearancePreferenceSpecs.OLED_MODE.keyName)
        val ACCENT_COLOR_SWATCH = stringPreferencesKey(AppearancePreferenceSpecs.ACCENT_COLOR_SWATCH.keyName)
        val COLOR_STYLE = stringPreferencesKey(AppearancePreferenceSpecs.COLOR_STYLE.keyName)
        val PERFORMANCE_MODE = booleanPreferencesKey(AppearancePreferenceSpecs.PERFORMANCE_MODE.keyName)
        val PERFORMANCE_LEVEL = stringPreferencesKey(AppearancePreferenceSpecs.PERFORMANCE_LEVEL.keyName)
        val PERF_ANIMATIONS = stringPreferencesKey(AppearancePreferenceSpecs.PERF_ANIMATIONS.keyName)
        val PERF_SHARED_ELEMENTS = stringPreferencesKey(AppearancePreferenceSpecs.PERF_SHARED_ELEMENTS.keyName)
        val PERF_NAV_TRANSITIONS = stringPreferencesKey(AppearancePreferenceSpecs.PERF_NAV_TRANSITIONS.keyName)
        val PERF_IMAGE_DECODE_CAP = stringPreferencesKey(AppearancePreferenceSpecs.PERF_IMAGE_DECODE_CAP.keyName)
        val PERF_IMAGE_CROSSFADE = stringPreferencesKey(AppearancePreferenceSpecs.PERF_IMAGE_CROSSFADE.keyName)
        val PERF_BLURHASH = stringPreferencesKey(AppearancePreferenceSpecs.PERF_BLURHASH.keyName)
        val PERF_QUALITY_BADGES = stringPreferencesKey(AppearancePreferenceSpecs.PERF_QUALITY_BADGES.keyName)
        val PERF_AMBIENT_HERO_VIDEO = stringPreferencesKey(AppearancePreferenceSpecs.PERF_AMBIENT_HERO_VIDEO.keyName)
        val PERF_BACKDROP_BLUR = stringPreferencesKey(AppearancePreferenceSpecs.PERF_BACKDROP_BLUR.keyName)
        val PERF_SCREENSAVER_MOTION = stringPreferencesKey(AppearancePreferenceSpecs.PERF_SCREENSAVER_MOTION.keyName)
        val IMAGE_MEMORY_CACHE_PERCENT = intPreferencesKey(AppearancePreferenceSpecs.IMAGE_MEMORY_CACHE_PERCENT.keyName)
        val REDUCE_MOTION_ENABLED = booleanPreferencesKey(AppearancePreferenceSpecs.REDUCE_MOTION_ENABLED.keyName)
        val THEME_VARIANT = stringPreferencesKey(AppearancePreferenceSpecs.THEME_VARIANT.keyName)
        val SYNTHWAVE_MODE = booleanPreferencesKey(AppearancePreferenceSpecs.SYNTHWAVE_MODE.keyName)
        val SYNTHWAVE_ACCENT = stringPreferencesKey(AppearancePreferenceSpecs.SYNTHWAVE_ACCENT.keyName)
        val SOOTHING_MODE = booleanPreferencesKey(AppearancePreferenceSpecs.SOOTHING_MODE.keyName)
        val SOOTHING_ACCENT = stringPreferencesKey(AppearancePreferenceSpecs.SOOTHING_ACCENT.keyName)
        val MONOCHROME_MODE = booleanPreferencesKey(AppearancePreferenceSpecs.MONOCHROME_MODE.keyName)
        val VIVID_ACCENT = stringPreferencesKey(AppearancePreferenceSpecs.VIVID_ACCENT.keyName)
        val AURORA_ACCENT = stringPreferencesKey(AppearancePreferenceSpecs.AURORA_ACCENT.keyName)
        val SAKURA_ACCENT = stringPreferencesKey(AppearancePreferenceSpecs.SAKURA_ACCENT.keyName)
        val VECTOR_POP_ACCENT = stringPreferencesKey(AppearancePreferenceSpecs.VECTOR_POP_ACCENT.keyName)
        val COLORED_RATINGS_ENABLED = booleanPreferencesKey(AppearancePreferenceSpecs.COLORED_RATINGS_ENABLED.keyName)
        val DAILY_THEME_ROTATION_ENABLED = booleanPreferencesKey(AppearancePreferenceSpecs.DAILY_THEME_ROTATION_ENABLED.keyName)
        val ICON_STYLE = stringPreferencesKey(AppearancePreferenceSpecs.ICON_STYLE.keyName)
        val BACKDROP_THEME_MUSIC_ENABLED = booleanPreferencesKey(AppearancePreferenceSpecs.BACKDROP_THEME_MUSIC_ENABLED.keyName)
        val DETAILS_AWARDS_BADGES_ENABLED = booleanPreferencesKey(AppearancePreferenceSpecs.DETAILS_AWARDS_BADGES_ENABLED.keyName)
        val BLUE_LIGHT_FILTER_ENABLED = booleanPreferencesKey(AppearancePreferenceSpecs.BLUE_LIGHT_FILTER_ENABLED.keyName)
        val BLUE_LIGHT_FILTER_STRENGTH = floatPreferencesKey(AppearancePreferenceSpecs.BLUE_LIGHT_FILTER_STRENGTH.keyName)
        val DATE_FORMAT_PREFERENCE = stringPreferencesKey(AppearancePreferenceSpecs.DATE_FORMAT_PREFERENCE.keyName)
        val APP_FONT_SCALE = stringPreferencesKey(AppearancePreferenceSpecs.APP_FONT_SCALE.keyName)
        val SCHEDULED_THEME_START_HOUR = intPreferencesKey(AppearancePreferenceSpecs.SCHEDULED_THEME_START_HOUR.keyName)
        val SCHEDULED_THEME_END_HOUR = intPreferencesKey(AppearancePreferenceSpecs.SCHEDULED_THEME_END_HOUR.keyName)
        val COLOR_BLIND_MODE = stringPreferencesKey(AppearancePreferenceSpecs.COLOR_BLIND_MODE.keyName)
        val HAND_MODE = stringPreferencesKey(AppearancePreferenceSpecs.HAND_MODE.keyName)
        val LAYOUT_MODE = stringPreferencesKey(AppearancePreferenceSpecs.LAYOUT_MODE.keyName)
        val TV_OVERSCAN = stringPreferencesKey(AppearancePreferenceSpecs.TV_OVERSCAN.keyName)
        val TV_UI_SCALE = stringPreferencesKey(AppearancePreferenceSpecs.TV_UI_SCALE.keyName)
        val TIME_USE_24H = booleanPreferencesKey(AppearancePreferenceSpecs.TIME_USE_24H.keyName)
        val CARD_PRESS_ANIMATIONS = booleanPreferencesKey(AppearancePreferenceSpecs.CARD_PRESS_ANIMATIONS.keyName)
        val PULL_TO_REFRESH_ENABLED = booleanPreferencesKey(AppearancePreferenceSpecs.PULL_TO_REFRESH_ENABLED.keyName)
        val APP_BACKDROP_DIM = stringPreferencesKey(AppearancePreferenceSpecs.APP_BACKDROP_DIM.keyName)
        val HAPTICS_INTENSITY = stringPreferencesKey(AppearancePreferenceSpecs.HAPTICS_INTENSITY.keyName)
        val IMAGE_QUALITY_PRESET = stringPreferencesKey(AppearancePreferenceSpecs.IMAGE_QUALITY_PRESET.keyName)
        val APP_LIST_DENSITY = stringPreferencesKey(AppearancePreferenceSpecs.APP_LIST_DENSITY.keyName)
        val APP_PRESS_EFFECT = stringPreferencesKey(AppearancePreferenceSpecs.APP_PRESS_EFFECT.keyName)
        val APP_FLAT_CARDS = booleanPreferencesKey(AppearancePreferenceSpecs.APP_FLAT_CARDS.keyName)
        val APP_OVERSCROLL_STYLE = stringPreferencesKey(AppearancePreferenceSpecs.APP_OVERSCROLL_STYLE.keyName)
        val HAPTICS_ENABLED = booleanPreferencesKey(AppearancePreferenceSpecs.HAPTICS_ENABLED.keyName)
        val SHOW_ADVANCED_SETTINGS = booleanPreferencesKey(AppearancePreferenceSpecs.SHOW_ADVANCED_SETTINGS.keyName)
        val APPEARANCE_CORNER_RADIUS = stringPreferencesKey(AppearancePreferenceSpecs.APPEARANCE_CORNER_RADIUS.keyName)
        val APPEARANCE_BORDER_STYLE = stringPreferencesKey(AppearancePreferenceSpecs.APPEARANCE_BORDER_STYLE.keyName)
        val APPEARANCE_PANEL_STYLE = stringPreferencesKey(AppearancePreferenceSpecs.APPEARANCE_PANEL_STYLE.keyName)
        val APPEARANCE_SPACING_SCALE = stringPreferencesKey(AppearancePreferenceSpecs.APPEARANCE_SPACING_SCALE.keyName)
        val APPEARANCE_ELEVATION = stringPreferencesKey(AppearancePreferenceSpecs.APPEARANCE_ELEVATION.keyName)
        val APPEARANCE_CHIP_SELECTION = stringPreferencesKey(AppearancePreferenceSpecs.APPEARANCE_CHIP_SELECTION.keyName)
        val APPEARANCE_MOTION_STYLE = stringPreferencesKey(AppearancePreferenceSpecs.APPEARANCE_MOTION_STYLE.keyName)
        val APPEARANCE_MONO_VALUES = stringPreferencesKey(AppearancePreferenceSpecs.APPEARANCE_MONO_VALUES.keyName)
        val APPEARANCE_TITLE_WEIGHT = stringPreferencesKey(AppearancePreferenceSpecs.APPEARANCE_TITLE_WEIGHT.keyName)
        val APPEARANCE_PRIMARY_FILL = stringPreferencesKey(AppearancePreferenceSpecs.APPEARANCE_PRIMARY_FILL.keyName)
    }

    val appearance: StateFlow<AppearanceSlice> =
        dataStore.sliceStateFlow(scope, seed = AppearanceSlice(), read = ::read)

    /**
     * Whether the settings screens expose their advanced sections. An
     * appearance-domain field surfaced independently so settings sub-screens
     * can read it without collecting the whole preference aggregate.
     */
    val showAdvancedSettings: StateFlow<Boolean> = appearance
        .map { it.showAdvancedSettings }
        .distinctUntilChanged()
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), false)

    /**
     * The manual layout override. Surfaced independently so the
     * desktop shell can rewire its adaptive locals without collecting (and
     * recomposing on) the whole appearance aggregate.
     */
    val layoutMode: StateFlow<LayoutMode> = appearance
        .map { it.layoutMode }
        .distinctUntilChanged()
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), LayoutMode.AUTO)

    /**
     * Pure read of the appearance fields from a raw [Preferences] snapshot,
     * each field delegated to its [AppearancePreferenceSpecs] row encoding
     * (including the theme-variant legacy-boolean fallback and the
     * performance-level legacy fallback — the rows' derived reads). The
     * legacy `performanceMode` boolean is not read from a key of its own: it
     * is derived off [PerformanceLevel] (`level == PERFORMANCE`) so every
     * existing boolean consumer keeps its exact semantics. Exposed so the
     * facade can fold these into the whole preference projection without
     * duplicating the read logic.
     */
    internal fun read(prefs: Preferences): AppearanceSlice {
        // The legacy performanceMode boolean is DERIVED off the level row's
        // read (which carries the performance_mode legacy fallback itself) —
        // every existing boolean consumer keeps its exact semantics.
        val performanceLevel = AppearancePreferenceSpecs.PERFORMANCE_LEVEL.readFrom(prefs)
        return AppearanceSlice(
            dynamicTheming = AppearancePreferenceSpecs.DYNAMIC_THEMING.readFrom(prefs),
            themeMode = AppearancePreferenceSpecs.THEME_MODE.readFrom(prefs),
            contrastLevel = AppearancePreferenceSpecs.CONTRAST_LEVEL.readFrom(prefs),
            oledMode = AppearancePreferenceSpecs.OLED_MODE.readFrom(prefs),
            performanceLevel = performanceLevel,
            performanceMode = performanceLevel == PerformanceLevel.PERFORMANCE,
            perfAnimations = AppearancePreferenceSpecs.PERF_ANIMATIONS.readFrom(prefs),
            perfSharedElements = AppearancePreferenceSpecs.PERF_SHARED_ELEMENTS.readFrom(prefs),
            perfNavTransitions = AppearancePreferenceSpecs.PERF_NAV_TRANSITIONS.readFrom(prefs),
            perfImageDecodeCap = AppearancePreferenceSpecs.PERF_IMAGE_DECODE_CAP.readFrom(prefs),
            perfImageCrossfade = AppearancePreferenceSpecs.PERF_IMAGE_CROSSFADE.readFrom(prefs),
            perfBlurhash = AppearancePreferenceSpecs.PERF_BLURHASH.readFrom(prefs),
            perfQualityBadges = AppearancePreferenceSpecs.PERF_QUALITY_BADGES.readFrom(prefs),
            perfAmbientHeroVideo = AppearancePreferenceSpecs.PERF_AMBIENT_HERO_VIDEO.readFrom(prefs),
            perfBackdropBlur = AppearancePreferenceSpecs.PERF_BACKDROP_BLUR.readFrom(prefs),
            perfScreensaverMotion = AppearancePreferenceSpecs.PERF_SCREENSAVER_MOTION.readFrom(prefs),
            imageMemoryCachePercent = AppearancePreferenceSpecs.IMAGE_MEMORY_CACHE_PERCENT.readFrom(prefs),
            accentColorSwatch = AppearancePreferenceSpecs.ACCENT_COLOR_SWATCH.readFrom(prefs),
            colorStyle = AppearancePreferenceSpecs.COLOR_STYLE.readFrom(prefs),
            synthwaveAccent = AppearancePreferenceSpecs.SYNTHWAVE_ACCENT.readFrom(prefs),
            soothingAccent = AppearancePreferenceSpecs.SOOTHING_ACCENT.readFrom(prefs),
            themeVariant = AppearancePreferenceSpecs.THEME_VARIANT.readFrom(prefs),
            vividAccent = AppearancePreferenceSpecs.VIVID_ACCENT.readFrom(prefs),
            auroraAccent = AppearancePreferenceSpecs.AURORA_ACCENT.readFrom(prefs),
            sakuraAccent = AppearancePreferenceSpecs.SAKURA_ACCENT.readFrom(prefs),
            vectorPopAccent = AppearancePreferenceSpecs.VECTOR_POP_ACCENT.readFrom(prefs),
            coloredRatingsEnabled = AppearancePreferenceSpecs.COLORED_RATINGS_ENABLED.readFrom(prefs),
            dailyThemeRotationEnabled = AppearancePreferenceSpecs.DAILY_THEME_ROTATION_ENABLED.readFrom(prefs),
            iconStyle = AppearancePreferenceSpecs.ICON_STYLE.readFrom(prefs),
            showAdvancedSettings = AppearancePreferenceSpecs.SHOW_ADVANCED_SETTINGS.readFrom(prefs),
            reduceMotionEnabled = AppearancePreferenceSpecs.REDUCE_MOTION_ENABLED.readFrom(prefs),
            blueLightFilterEnabled = AppearancePreferenceSpecs.BLUE_LIGHT_FILTER_ENABLED.readFrom(prefs),
            blueLightFilterStrength = AppearancePreferenceSpecs.BLUE_LIGHT_FILTER_STRENGTH.readFrom(prefs),
            backdropThemeMusicEnabled = AppearancePreferenceSpecs.BACKDROP_THEME_MUSIC_ENABLED.readFrom(prefs),
            detailsAwardsBadgesEnabled = AppearancePreferenceSpecs.DETAILS_AWARDS_BADGES_ENABLED.readFrom(prefs),
            hapticsEnabled = AppearancePreferenceSpecs.HAPTICS_ENABLED.readFrom(prefs),
            dateFormatPreference = AppearancePreferenceSpecs.DATE_FORMAT_PREFERENCE.readFrom(prefs),
            appFontScale = AppearancePreferenceSpecs.APP_FONT_SCALE.readFrom(prefs),
            scheduledThemeStartHour = AppearancePreferenceSpecs.SCHEDULED_THEME_START_HOUR.readFrom(prefs),
            scheduledThemeEndHour = AppearancePreferenceSpecs.SCHEDULED_THEME_END_HOUR.readFrom(prefs),
            colorBlindMode = AppearancePreferenceSpecs.COLOR_BLIND_MODE.readFrom(prefs),
            handMode = AppearancePreferenceSpecs.HAND_MODE.readFrom(prefs),
            layoutMode = AppearancePreferenceSpecs.LAYOUT_MODE.readFrom(prefs),
            tvOverscan = AppearancePreferenceSpecs.TV_OVERSCAN.readFrom(prefs),
            tvUiScale = AppearancePreferenceSpecs.TV_UI_SCALE.readFrom(prefs),
            timeUse24h = AppearancePreferenceSpecs.TIME_USE_24H.readFrom(prefs),
            cardPressAnimations = AppearancePreferenceSpecs.CARD_PRESS_ANIMATIONS.readFrom(prefs),
            pullToRefreshEnabled = AppearancePreferenceSpecs.PULL_TO_REFRESH_ENABLED.readFrom(prefs),
            appBackdropDim = AppearancePreferenceSpecs.APP_BACKDROP_DIM.readFrom(prefs),
            hapticsIntensity = AppearancePreferenceSpecs.HAPTICS_INTENSITY.readFrom(prefs),
            imageQualityPreset = AppearancePreferenceSpecs.IMAGE_QUALITY_PRESET.readFrom(prefs),
            appListDensity = AppearancePreferenceSpecs.APP_LIST_DENSITY.readFrom(prefs),
            appPressEffect = AppearancePreferenceSpecs.APP_PRESS_EFFECT.readFrom(prefs),
            appFlatCards = AppearancePreferenceSpecs.APP_FLAT_CARDS.readFrom(prefs),
            appOverscrollStyle = AppearancePreferenceSpecs.APP_OVERSCROLL_STYLE.readFrom(prefs),
            appearanceCornerRadius = AppearancePreferenceSpecs.APPEARANCE_CORNER_RADIUS.readFrom(prefs),
            appearanceBorderStyle = AppearancePreferenceSpecs.APPEARANCE_BORDER_STYLE.readFrom(prefs),
            appearancePanelStyle = AppearancePreferenceSpecs.APPEARANCE_PANEL_STYLE.readFrom(prefs),
            appearanceSpacingScale = AppearancePreferenceSpecs.APPEARANCE_SPACING_SCALE.readFrom(prefs),
            appearanceElevation = AppearancePreferenceSpecs.APPEARANCE_ELEVATION.readFrom(prefs),
            appearanceChipSelection = AppearancePreferenceSpecs.APPEARANCE_CHIP_SELECTION.readFrom(prefs),
            appearanceMotionStyle = AppearancePreferenceSpecs.APPEARANCE_MOTION_STYLE.readFrom(prefs),
            appearanceMonoValues = AppearancePreferenceSpecs.APPEARANCE_MONO_VALUES.readFrom(prefs),
            appearanceTitleWeight = AppearancePreferenceSpecs.APPEARANCE_TITLE_WEIGHT.readFrom(prefs),
            appearancePrimaryFill = AppearancePreferenceSpecs.APPEARANCE_PRIMARY_FILL.readFrom(prefs),
        )
    }

    // ------------------------------------------------------------------
    // Setters — single-key setters delegate to their row's derived write
    // (the encoding is the row's, not re-declared here); the lowercase
    // normalization and the per-variant accent routing live below,
    // hand-written.
    // ------------------------------------------------------------------

    suspend fun setDynamicTheming(enabled: Boolean) {
        dataStore.edit { AppearancePreferenceSpecs.DYNAMIC_THEMING.writeTo(it, enabled) }
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        dataStore.edit { AppearancePreferenceSpecs.THEME_MODE.writeTo(it, mode) }
    }

    suspend fun setContrastLevel(level: ContrastLevel) {
        dataStore.edit { AppearancePreferenceSpecs.CONTRAST_LEVEL.writeTo(it, level) }
    }

    suspend fun setOledMode(enabled: Boolean) {
        dataStore.edit { AppearancePreferenceSpecs.OLED_MODE.writeTo(it, enabled) }
    }

    suspend fun setAccentColorSwatch(swatch: String) {
        dataStore.edit { AppearancePreferenceSpecs.ACCENT_COLOR_SWATCH.writeTo(it, swatch) }
    }

    suspend fun setColorStyle(style: ColorStyle) {
        dataStore.edit { AppearancePreferenceSpecs.COLOR_STYLE.writeTo(it, style) }
    }

    /**
     * The legacy single-boolean write surface, kept so every existing caller
     * compiles and behaves identically: `true` = today's performance mode ON
     * ([PerformanceLevel.PERFORMANCE]), `false` = today's OFF
     * ([PerformanceLevel.STANDARD]). New call sites should prefer
     * [setPerformanceLevel].
     */
    suspend fun setPerformanceMode(enabled: Boolean) {
        setPerformanceLevel(if (enabled) PerformanceLevel.PERFORMANCE else PerformanceLevel.STANDARD)
    }

    /**
     * Writes the master performance level to `performance_level` AND mirrors
     * the legacy `performance_mode` boolean (`level == PERFORMANCE`) in the
     * same edit — the pairing write keeps raw legacy readers and old-app
     * downgrades coherent with the level (the cross-key invariant this store
     * owns; the granular override rows need no mirror — nothing legacy reads
     * them).
     */
    suspend fun setPerformanceLevel(level: PerformanceLevel) {
        dataStore.edit { prefs ->
            AppearancePreferenceSpecs.PERFORMANCE_LEVEL.writeTo(prefs, level)
            AppearancePreferenceSpecs.PERFORMANCE_MODE.writeTo(prefs, level == PerformanceLevel.PERFORMANCE)
        }
    }

    /** The granular animation-suppression override (AUTO follows the level). */
    suspend fun setPerfAnimations(override: PerformanceOverride) {
        dataStore.edit { AppearancePreferenceSpecs.PERF_ANIMATIONS.writeTo(it, override) }
    }

    /** The granular shared-element transitions override (AUTO follows the level). */
    suspend fun setPerfSharedElements(override: PerformanceOverride) {
        dataStore.edit { AppearancePreferenceSpecs.PERF_SHARED_ELEMENTS.writeTo(it, override) }
    }

    /** The granular navigation-transitions override (AUTO follows the level). */
    suspend fun setPerfNavTransitions(override: PerformanceOverride) {
        dataStore.edit { AppearancePreferenceSpecs.PERF_NAV_TRANSITIONS.writeTo(it, override) }
    }

    /** The granular image decode-cap choice (AUTO follows the level's policy). */
    suspend fun setPerfImageDecodeCap(cap: ImageDecodeCap) {
        dataStore.edit { AppearancePreferenceSpecs.PERF_IMAGE_DECODE_CAP.writeTo(it, cap) }
    }

    /** The granular image-crossfade override (AUTO follows the level). */
    suspend fun setPerfImageCrossfade(override: PerformanceOverride) {
        dataStore.edit { AppearancePreferenceSpecs.PERF_IMAGE_CROSSFADE.writeTo(it, override) }
    }

    /** The granular BlurHash-placeholder override (AUTO follows the level). */
    suspend fun setPerfBlurhash(override: PerformanceOverride) {
        dataStore.edit { AppearancePreferenceSpecs.PERF_BLURHASH.writeTo(it, override) }
    }

    /** The granular quality-badges override (AUTO follows the level). */
    suspend fun setPerfQualityBadges(override: PerformanceOverride) {
        dataStore.edit { AppearancePreferenceSpecs.PERF_QUALITY_BADGES.writeTo(it, override) }
    }

    /** The granular ambient-hero-video override (AUTO follows the level). */
    suspend fun setPerfAmbientHeroVideo(override: PerformanceOverride) {
        dataStore.edit { AppearancePreferenceSpecs.PERF_AMBIENT_HERO_VIDEO.writeTo(it, override) }
    }

    /** The granular backdrop-blur override (AUTO follows the level). */
    suspend fun setPerfBackdropBlur(override: PerformanceOverride) {
        dataStore.edit { AppearancePreferenceSpecs.PERF_BACKDROP_BLUR.writeTo(it, override) }
    }

    /** The granular screensaver-motion override (AUTO follows the level). */
    suspend fun setPerfScreensaverMotion(override: PerformanceOverride) {
        dataStore.edit { AppearancePreferenceSpecs.PERF_SCREENSAVER_MOTION.writeTo(it, override) }
    }

    /**
     * The image memory-cache size override, in percent of the heap. The
     * setter is the clamp owner (the
     * `PlaybackStore.setForceTranscodeAboveHeight` precedent): `0` passes
     * through (the AUTO sentinel — RAM-tiered 12%/20%), anything else clamps
     * into 5..35.
     */
    suspend fun setImageMemoryCachePercent(percent: Int) {
        val clamped = when {
            percent == 0 -> 0
            percent < 5 -> 5
            percent > 35 -> 35
            else -> percent
        }
        dataStore.edit { AppearancePreferenceSpecs.IMAGE_MEMORY_CACHE_PERCENT.writeTo(it, clamped) }
    }

    suspend fun setReduceMotionEnabled(enabled: Boolean) {
        dataStore.edit { AppearancePreferenceSpecs.REDUCE_MOTION_ENABLED.writeTo(it, enabled) }
    }

    /**
     * Selects the active theme style (a [com.raulshma.jellyplay.core.designsystem.theme.ThemeVariant]
     * name in lowercase: "standard", "synthwave", "soothing", "monochrome",
     * "vivid", "aurora", "sakura", "vector_pop", "expressive"). A single key — variants are
     * inherently mutually exclusive. Normalizes to lowercase so the persisted
     * canonical form stays stable for the raw-string comparisons downstream.
     */
    suspend fun setThemeVariant(variant: String) {
        dataStore.edit { AppearancePreferenceSpecs.THEME_VARIANT.writeTo(it, variant.lowercase()) }
    }

    suspend fun setSynthwaveAccent(accent: String) {
        dataStore.edit { AppearancePreferenceSpecs.SYNTHWAVE_ACCENT.writeTo(it, accent) }
    }

    suspend fun setSoothingAccent(accent: String) {
        dataStore.edit { AppearancePreferenceSpecs.SOOTHING_ACCENT.writeTo(it, accent) }
    }

    /** Persists the accent for the given themed variant; unknown variants are ignored. */
    suspend fun setVariantAccent(variant: String, accent: String) {
        val row = when (variant.lowercase()) {
            "synthwave" -> AppearancePreferenceSpecs.SYNTHWAVE_ACCENT
            "soothing" -> AppearancePreferenceSpecs.SOOTHING_ACCENT
            "vivid" -> AppearancePreferenceSpecs.VIVID_ACCENT
            "aurora" -> AppearancePreferenceSpecs.AURORA_ACCENT
            "sakura" -> AppearancePreferenceSpecs.SAKURA_ACCENT
            "vector_pop" -> AppearancePreferenceSpecs.VECTOR_POP_ACCENT
            else -> return
        }
        dataStore.edit { row.writeTo(it, accent) }
    }

    /** Board-aware colored parental-rating pills on details and player overlays. Default on. */
    suspend fun setColoredRatingsEnabled(enabled: Boolean) {
        dataStore.edit { AppearancePreferenceSpecs.COLORED_RATINGS_ENABLED.writeTo(it, enabled) }
    }

    /** Opt-in deterministic daily theme rotation over the theme variants. Default off. */
    suspend fun setDailyThemeRotationEnabled(enabled: Boolean) {
        dataStore.edit { AppearancePreferenceSpecs.DAILY_THEME_ROTATION_ENABLED.writeTo(it, enabled) }
    }

    /** The scoped icon style (tags / badges / detail chips / activity icons). */
    suspend fun setIconStyle(style: IconStyle) {
        dataStore.edit { AppearancePreferenceSpecs.ICON_STYLE.writeTo(it, style) }
    }

    suspend fun setShowAdvancedSettings(enabled: Boolean) {
        dataStore.edit { AppearancePreferenceSpecs.SHOW_ADVANCED_SETTINGS.writeTo(it, enabled) }
    }

    suspend fun setBlueLightFilterEnabled(enabled: Boolean) {
        dataStore.edit { AppearancePreferenceSpecs.BLUE_LIGHT_FILTER_ENABLED.writeTo(it, enabled) }
    }

    suspend fun setBlueLightFilterStrength(strength: Float) {
        dataStore.edit { AppearancePreferenceSpecs.BLUE_LIGHT_FILTER_STRENGTH.writeTo(it, strength) }
    }

    suspend fun setBackdropThemeMusicEnabled(enabled: Boolean) {
        dataStore.edit { AppearancePreferenceSpecs.BACKDROP_THEME_MUSIC_ENABLED.writeTo(it, enabled) }
    }

    /** The details screen's external-award badges (OMDb/oscars-derived). Default on. */
    suspend fun setDetailsAwardsBadgesEnabled(enabled: Boolean) {
        dataStore.edit { AppearancePreferenceSpecs.DETAILS_AWARDS_BADGES_ENABLED.writeTo(it, enabled) }
    }

    suspend fun setHapticsEnabled(enabled: Boolean) {
        dataStore.edit { AppearancePreferenceSpecs.HAPTICS_ENABLED.writeTo(it, enabled) }
    }

    suspend fun setDateFormatPreference(preference: DateFormatPreference) {
        dataStore.edit { AppearancePreferenceSpecs.DATE_FORMAT_PREFERENCE.writeTo(it, preference) }
    }

    suspend fun setAppFontScale(scale: AppFontScale) {
        dataStore.edit { AppearancePreferenceSpecs.APP_FONT_SCALE.writeTo(it, scale) }
    }

    suspend fun setScheduledThemeStartHour(hour: Int) {
        dataStore.edit { AppearancePreferenceSpecs.SCHEDULED_THEME_START_HOUR.writeTo(it, hour) }
    }

    suspend fun setScheduledThemeEndHour(hour: Int) {
        dataStore.edit { AppearancePreferenceSpecs.SCHEDULED_THEME_END_HOUR.writeTo(it, hour) }
    }

    suspend fun setColorBlindMode(mode: ColorBlindMode) {
        dataStore.edit { AppearancePreferenceSpecs.COLOR_BLIND_MODE.writeTo(it, mode) }
    }

    suspend fun setHandMode(mode: HandMode) {
        dataStore.edit { AppearancePreferenceSpecs.HAND_MODE.writeTo(it, mode) }
    }

    suspend fun setLayoutMode(mode: LayoutMode) {
        dataStore.edit { AppearancePreferenceSpecs.LAYOUT_MODE.writeTo(it, mode) }
    }

    /** The TV overscan safe-area calibration; inert off the TV form factor. */
    suspend fun setTvOverscan(overscan: TvOverscan) {
        dataStore.edit { AppearancePreferenceSpecs.TV_OVERSCAN.writeTo(it, overscan) }
    }

    /** The TV shell's UI-scale density multiplier; inert off the TV form factor. */
    suspend fun setTvUiScale(scale: TvUiScale) {
        dataStore.edit { AppearancePreferenceSpecs.TV_UI_SCALE.writeTo(it, scale) }
    }

    /** The app-wide 24-hour clock override. Default off (follow system). */
    suspend fun setTimeUse24h(enabled: Boolean) {
        dataStore.edit { AppearancePreferenceSpecs.TIME_USE_24H.writeTo(it, enabled) }
    }

    /** The media cards' animated press-scale. Default on. */
    suspend fun setCardPressAnimations(enabled: Boolean) {
        dataStore.edit { AppearancePreferenceSpecs.CARD_PRESS_ANIMATIONS.writeTo(it, enabled) }
    }

    /** The pull-to-refresh gesture master toggle. Default on. */
    suspend fun setPullToRefreshEnabled(enabled: Boolean) {
        dataStore.edit { AppearancePreferenceSpecs.PULL_TO_REFRESH_ENABLED.writeTo(it, enabled) }
    }

    /** The app-wide backdrop dim level. Default = shipped look. */
    suspend fun setAppBackdropDim(level: BackdropDimLevel) {
        dataStore.edit { AppearancePreferenceSpecs.APP_BACKDROP_DIM.writeTo(it, level) }
    }

    /** The confirmation-haptic strength remap. Default = shipped mapping. */
    suspend fun setHapticsIntensity(intensity: HapticsIntensity) {
        dataStore.edit { AppearancePreferenceSpecs.HAPTICS_INTENSITY.writeTo(it, intensity) }
    }

    /** The server image-request quality override. Default = original. */
    suspend fun setImageQualityPreset(preset: ImageQualityPreset) {
        dataStore.edit { AppearancePreferenceSpecs.IMAGE_QUALITY_PRESET.writeTo(it, preset) }
    }

    /** Settings/list row density. Default = shipped spacing. */
    suspend fun setAppListDensity(density: ListDensity) {
        dataStore.edit { AppearancePreferenceSpecs.APP_LIST_DENSITY.writeTo(it, density) }
    }

    /** Data-saver imagery gating reads the NETWORK domain's data_saver_enabled — no appearance-side setter. */

    /** The press-feedback style. Default = Material ripple. */
    suspend fun setAppPressEffect(style: PressEffectStyle) {
        dataStore.edit { AppearancePreferenceSpecs.APP_PRESS_EFFECT.writeTo(it, style) }
    }

    /** Flat cards. Default off. */
    suspend fun setAppFlatCards(enabled: Boolean) {
        dataStore.edit { AppearancePreferenceSpecs.APP_FLAT_CARDS.writeTo(it, enabled) }
    }

    /** The scrollable containers' overscroll effect. Default = platform. */
    suspend fun setAppOverscrollStyle(style: OverscrollStyle) {
        dataStore.edit { AppearancePreferenceSpecs.APP_OVERSCROLL_STYLE.writeTo(it, style) }
    }

    /**
     * The advanced appearance customization bundle (ADR-0024 amendment):
     * one atomic write of all ten characteristic rows — the picker rows
     * always carry the full bundle (copy-and-write), so the ten keys can
     * never diverge mid-edit. Every field defaults to its variant default.
     */
    suspend fun setAppearanceCustomization(customization: AppearanceCustomization) {
        dataStore.edit {
            AppearancePreferenceSpecs.APPEARANCE_CORNER_RADIUS.writeTo(it, customization.cornerRadius)
            AppearancePreferenceSpecs.APPEARANCE_BORDER_STYLE.writeTo(it, customization.borderStyle)
            AppearancePreferenceSpecs.APPEARANCE_PANEL_STYLE.writeTo(it, customization.panelStyle)
            AppearancePreferenceSpecs.APPEARANCE_SPACING_SCALE.writeTo(it, customization.spacingScale)
            AppearancePreferenceSpecs.APPEARANCE_ELEVATION.writeTo(it, customization.elevation)
            AppearancePreferenceSpecs.APPEARANCE_CHIP_SELECTION.writeTo(it, customization.chipSelection)
            AppearancePreferenceSpecs.APPEARANCE_MOTION_STYLE.writeTo(it, customization.motionStyle)
            AppearancePreferenceSpecs.APPEARANCE_MONO_VALUES.writeTo(it, customization.monoValues)
            AppearancePreferenceSpecs.APPEARANCE_TITLE_WEIGHT.writeTo(it, customization.titleWeight)
            AppearancePreferenceSpecs.APPEARANCE_PRIMARY_FILL.writeTo(it, customization.primaryFill)
        }
    }

    /**
     * Keys owned by this store, for factory-reset participation. Derived as the
     * union of the [resetKeysFor] category lists (in enum declaration order) —
     * those lists are what the facade actually resets, so deriving from them
     * keeps this list from drifting (the hand-written predecessor had already
     * lost [Keys.HAPTICS_ENABLED], which resets under `MISC_APP`).
     * [Keys.SHOW_ADVANCED_SETTINGS] is not in this store's category lists — it
     * resets under `EXPERIMENTAL` via ExperimentalStore's list instead (see the
     * spec row's KDoc).
     */
    internal val resetKeys: List<Preferences.Key<*>> =
        PreferenceResetCategory.entries.flatMap(::resetKeysFor)

    /**
     * Category reset participation: the subset of [resetKeys] that belongs to
     * [category] — the [AppearancePreferenceSpecs] rows whose declared reset
     * category matches, mapped to their derived keys. `APPEARANCE` for every
     * key but the haptics row (`MISC_APP`), while the advanced-settings row
     * deliberately contributes to no category here. The facade aggregates
     * these lists instead of a central `when` switch.
     */
    internal fun resetKeysFor(category: PreferenceResetCategory): List<Preferences.Key<*>> =
        AppearancePreferenceSpecs.resetKeysFor(category)

    /**
     * Faithful inverse of [read]: writes every field of [slice] back to the
     * DataStore via its row's derived write (the same encoding the row reads
     * with) — including the gap keys a flat preference restore
     * misses (the theme-variant + accent keys, haptics,
     * date format, font scale, scheduled-theme hours, and color-blind/hand
     * mode).
     *
     * The performance master is the one reconciling write: a slice decoded
     * from an OLD backup JSON carries only the `performanceMode` boolean
     * (with `performanceLevel` at its STANDARD default), while a new backup
     * carries both coherently (the export always writes `level ==
     * PERFORMANCE`). `resolvedPerformanceLevel` maps the old shape up —
     * STANDARD + `performanceMode = true` is only producible by an old
     * backup, so it reads as PERFORMANCE — and passes coherent new slices
     * through untouched. Both keys (level + legacy mirror) are written so a
     * restored install reads the same posture through either surface.
     */
    suspend fun restore(slice: AppearanceSlice) {
        val restoredLevel = slice.resolvedPerformanceLevel()
        dataStore.edit { prefs ->
            AppearancePreferenceSpecs.DYNAMIC_THEMING.writeTo(prefs, slice.dynamicTheming)
            AppearancePreferenceSpecs.THEME_MODE.writeTo(prefs, slice.themeMode)
            AppearancePreferenceSpecs.CONTRAST_LEVEL.writeTo(prefs, slice.contrastLevel)
            AppearancePreferenceSpecs.OLED_MODE.writeTo(prefs, slice.oledMode)
            AppearancePreferenceSpecs.ACCENT_COLOR_SWATCH.writeTo(prefs, slice.accentColorSwatch)
            AppearancePreferenceSpecs.COLOR_STYLE.writeTo(prefs, slice.colorStyle)
            AppearancePreferenceSpecs.PERFORMANCE_LEVEL.writeTo(prefs, restoredLevel)
            AppearancePreferenceSpecs.PERFORMANCE_MODE.writeTo(prefs, restoredLevel == PerformanceLevel.PERFORMANCE)
            AppearancePreferenceSpecs.PERF_ANIMATIONS.writeTo(prefs, slice.perfAnimations)
            AppearancePreferenceSpecs.PERF_SHARED_ELEMENTS.writeTo(prefs, slice.perfSharedElements)
            AppearancePreferenceSpecs.PERF_NAV_TRANSITIONS.writeTo(prefs, slice.perfNavTransitions)
            AppearancePreferenceSpecs.PERF_IMAGE_DECODE_CAP.writeTo(prefs, slice.perfImageDecodeCap)
            AppearancePreferenceSpecs.PERF_IMAGE_CROSSFADE.writeTo(prefs, slice.perfImageCrossfade)
            AppearancePreferenceSpecs.PERF_BLURHASH.writeTo(prefs, slice.perfBlurhash)
            AppearancePreferenceSpecs.PERF_QUALITY_BADGES.writeTo(prefs, slice.perfQualityBadges)
            AppearancePreferenceSpecs.PERF_AMBIENT_HERO_VIDEO.writeTo(prefs, slice.perfAmbientHeroVideo)
            AppearancePreferenceSpecs.PERF_BACKDROP_BLUR.writeTo(prefs, slice.perfBackdropBlur)
            AppearancePreferenceSpecs.PERF_SCREENSAVER_MOTION.writeTo(prefs, slice.perfScreensaverMotion)
            AppearancePreferenceSpecs.IMAGE_MEMORY_CACHE_PERCENT.writeTo(prefs, slice.imageMemoryCachePercent)
            AppearancePreferenceSpecs.SHOW_ADVANCED_SETTINGS.writeTo(prefs, slice.showAdvancedSettings)
            AppearancePreferenceSpecs.REDUCE_MOTION_ENABLED.writeTo(prefs, slice.reduceMotionEnabled)
            AppearancePreferenceSpecs.BLUE_LIGHT_FILTER_ENABLED.writeTo(prefs, slice.blueLightFilterEnabled)
            AppearancePreferenceSpecs.BLUE_LIGHT_FILTER_STRENGTH.writeTo(prefs, slice.blueLightFilterStrength)
            AppearancePreferenceSpecs.BACKDROP_THEME_MUSIC_ENABLED.writeTo(prefs, slice.backdropThemeMusicEnabled)
            AppearancePreferenceSpecs.DETAILS_AWARDS_BADGES_ENABLED.writeTo(prefs, slice.detailsAwardsBadgesEnabled)
            AppearancePreferenceSpecs.SYNTHWAVE_ACCENT.writeTo(prefs, slice.synthwaveAccent)
            AppearancePreferenceSpecs.SOOTHING_ACCENT.writeTo(prefs, slice.soothingAccent)
            // Same normalization as setThemeVariant: backup JSON can carry any
            // casing, and downstream legacy-boolean derivation compares raw
            // lowercase strings.
            AppearancePreferenceSpecs.THEME_VARIANT.writeTo(prefs, slice.themeVariant.lowercase())
            AppearancePreferenceSpecs.VIVID_ACCENT.writeTo(prefs, slice.vividAccent)
            AppearancePreferenceSpecs.AURORA_ACCENT.writeTo(prefs, slice.auroraAccent)
            AppearancePreferenceSpecs.SAKURA_ACCENT.writeTo(prefs, slice.sakuraAccent)
            AppearancePreferenceSpecs.VECTOR_POP_ACCENT.writeTo(prefs, slice.vectorPopAccent)
            AppearancePreferenceSpecs.COLORED_RATINGS_ENABLED.writeTo(prefs, slice.coloredRatingsEnabled)
            AppearancePreferenceSpecs.DAILY_THEME_ROTATION_ENABLED.writeTo(prefs, slice.dailyThemeRotationEnabled)
            AppearancePreferenceSpecs.ICON_STYLE.writeTo(prefs, slice.iconStyle)
            AppearancePreferenceSpecs.HAPTICS_ENABLED.writeTo(prefs, slice.hapticsEnabled)
            AppearancePreferenceSpecs.DATE_FORMAT_PREFERENCE.writeTo(prefs, slice.dateFormatPreference)
            AppearancePreferenceSpecs.APP_FONT_SCALE.writeTo(prefs, slice.appFontScale)
            AppearancePreferenceSpecs.SCHEDULED_THEME_START_HOUR.writeTo(prefs, slice.scheduledThemeStartHour)
            AppearancePreferenceSpecs.SCHEDULED_THEME_END_HOUR.writeTo(prefs, slice.scheduledThemeEndHour)
            AppearancePreferenceSpecs.COLOR_BLIND_MODE.writeTo(prefs, slice.colorBlindMode)
            AppearancePreferenceSpecs.HAND_MODE.writeTo(prefs, slice.handMode)
            AppearancePreferenceSpecs.LAYOUT_MODE.writeTo(prefs, slice.layoutMode)
            AppearancePreferenceSpecs.TV_OVERSCAN.writeTo(prefs, slice.tvOverscan)
            AppearancePreferenceSpecs.TV_UI_SCALE.writeTo(prefs, slice.tvUiScale)
            AppearancePreferenceSpecs.TIME_USE_24H.writeTo(prefs, slice.timeUse24h)
            AppearancePreferenceSpecs.CARD_PRESS_ANIMATIONS.writeTo(prefs, slice.cardPressAnimations)
            AppearancePreferenceSpecs.PULL_TO_REFRESH_ENABLED.writeTo(prefs, slice.pullToRefreshEnabled)
            AppearancePreferenceSpecs.APP_BACKDROP_DIM.writeTo(prefs, slice.appBackdropDim)
            AppearancePreferenceSpecs.HAPTICS_INTENSITY.writeTo(prefs, slice.hapticsIntensity)
            AppearancePreferenceSpecs.IMAGE_QUALITY_PRESET.writeTo(prefs, slice.imageQualityPreset)
            AppearancePreferenceSpecs.APP_LIST_DENSITY.writeTo(prefs, slice.appListDensity)
            AppearancePreferenceSpecs.APP_PRESS_EFFECT.writeTo(prefs, slice.appPressEffect)
            AppearancePreferenceSpecs.APP_FLAT_CARDS.writeTo(prefs, slice.appFlatCards)
            AppearancePreferenceSpecs.APP_OVERSCROLL_STYLE.writeTo(prefs, slice.appOverscrollStyle)
            AppearancePreferenceSpecs.APPEARANCE_CORNER_RADIUS.writeTo(prefs, slice.appearanceCornerRadius)
            AppearancePreferenceSpecs.APPEARANCE_BORDER_STYLE.writeTo(prefs, slice.appearanceBorderStyle)
            AppearancePreferenceSpecs.APPEARANCE_PANEL_STYLE.writeTo(prefs, slice.appearancePanelStyle)
            AppearancePreferenceSpecs.APPEARANCE_SPACING_SCALE.writeTo(prefs, slice.appearanceSpacingScale)
            AppearancePreferenceSpecs.APPEARANCE_ELEVATION.writeTo(prefs, slice.appearanceElevation)
            AppearancePreferenceSpecs.APPEARANCE_CHIP_SELECTION.writeTo(prefs, slice.appearanceChipSelection)
            AppearancePreferenceSpecs.APPEARANCE_MOTION_STYLE.writeTo(prefs, slice.appearanceMotionStyle)
            AppearancePreferenceSpecs.APPEARANCE_MONO_VALUES.writeTo(prefs, slice.appearanceMonoValues)
            AppearancePreferenceSpecs.APPEARANCE_TITLE_WEIGHT.writeTo(prefs, slice.appearanceTitleWeight)
            AppearancePreferenceSpecs.APPEARANCE_PRIMARY_FILL.writeTo(prefs, slice.appearancePrimaryFill)
        }
    }
}

/**
 * The appearance &amp; accessibility preference slice. Plain data class.
 * Defaults mirror the projection defaults in [AppearanceStore.read] (declared
 * on the [AppearancePreferenceSpecs] rows).
 *
 * The performance master rides as [performanceLevel] plus the derived
 * [performanceMode] boolean; the granular rows are the `perf*` fields, whose
 * names and set are pinned by the [PerformancePosture] seam this class
 * implements (the clump's one declaration + the one
 * `performanceOverrides()` fold). Every
 * field keeps a default so the backup JSON of an OLD install (missing the
 * new fields) still deserializes, and the import config ignores unknown keys
 * so old apps tolerate new backups.
 */
@Immutable
@Serializable
data class AppearanceSlice(
    val dynamicTheming: Boolean = true,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val contrastLevel: ContrastLevel = ContrastLevel.DEFAULT,
    val oledMode: Boolean = false,
    /** The master UI performance level (the one dial; see [PerformanceLevel]). */
    override val performanceLevel: PerformanceLevel = PerformanceLevel.STANDARD,
    /**
     * The historical performance-mode boolean, DERIVED off
     * [performanceLevel] (`level == PERFORMANCE`) — kept so every existing
     * boolean consumer keeps compiling with identical runtime behavior. Do
     * not set it by hand outside tests: [AppearanceStore.restore] reconciles
     * it with the level (old backups carry only this field).
     */
    val performanceMode: Boolean = false,
    /** The granular animation-suppression override (AUTO follows the level). */
    override val perfAnimations: PerformanceOverride = PerformanceOverride.AUTO,
    /** The granular shared-element transitions override. */
    override val perfSharedElements: PerformanceOverride = PerformanceOverride.AUTO,
    /** The granular navigation-transitions override. */
    override val perfNavTransitions: PerformanceOverride = PerformanceOverride.AUTO,
    /** The granular image decode-size cap (AUTO follows the level's policy). */
    override val perfImageDecodeCap: ImageDecodeCap = ImageDecodeCap.AUTO,
    /** The granular image-crossfade override. */
    override val perfImageCrossfade: PerformanceOverride = PerformanceOverride.AUTO,
    /** The granular BlurHash-placeholder override. */
    override val perfBlurhash: PerformanceOverride = PerformanceOverride.AUTO,
    /** The granular quality-badges override. */
    override val perfQualityBadges: PerformanceOverride = PerformanceOverride.AUTO,
    /** The granular ambient-hero-video override. */
    override val perfAmbientHeroVideo: PerformanceOverride = PerformanceOverride.AUTO,
    /** The granular backdrop-blur override. */
    override val perfBackdropBlur: PerformanceOverride = PerformanceOverride.AUTO,
    /** The granular screensaver-motion override. */
    override val perfScreensaverMotion: PerformanceOverride = PerformanceOverride.AUTO,
    /**
     * The image memory-cache size, in percent of the heap: `0` = AUTO (the
     * RAM-tiered 12%/20% default), else an explicit 5..35 percent (the
     * setter clamps).
     */
    val imageMemoryCachePercent: Int = 0,
    val accentColorSwatch: String = "dynamic",
    val colorStyle: ColorStyle = ColorStyle.TONAL_SPOT,
    val themeVariant: String = "standard",
    val synthwaveAccent: String = "magenta",
    val soothingAccent: String = "ocean",
    val vividAccent: String = "punch",
    val auroraAccent: String = "emerald",
    val sakuraAccent: String = "rose",
    val vectorPopAccent: String = "cobalt",
    val showAdvancedSettings: Boolean = false,
    val reduceMotionEnabled: Boolean = false,
    val blueLightFilterEnabled: Boolean = false,
    val blueLightFilterStrength: Float = 0.3f,
    val backdropThemeMusicEnabled: Boolean = false,
    /** The details screen's external-award badges (OMDb/oscars-derived). Default on. */
    val detailsAwardsBadgesEnabled: Boolean = true,
    val hapticsEnabled: Boolean = true,
    val dateFormatPreference: DateFormatPreference = DateFormatPreference.SYSTEM,
    val appFontScale: AppFontScale = AppFontScale.DEFAULT,
    val scheduledThemeStartHour: Int = 22,
    val scheduledThemeEndHour: Int = 7,
    val colorBlindMode: ColorBlindMode = ColorBlindMode.NONE,
    val handMode: HandMode = HandMode.RIGHT,
    val layoutMode: LayoutMode = LayoutMode.AUTO,
    val tvOverscan: TvOverscan = TvOverscan.FIVE,
    val tvUiScale: TvUiScale = TvUiScale.SMALL,
    /** The app-wide 24-hour clock override. Default off (follow system). */
    val timeUse24h: Boolean = false,
    /** The media cards' animated press-scale. Default on. */
    val cardPressAnimations: Boolean = true,
    /** The pull-to-refresh gesture master toggle. Default on. */
    val pullToRefreshEnabled: Boolean = true,
    /** The app-wide backdrop dim level. Default = shipped look. */
    val appBackdropDim: BackdropDimLevel = BackdropDimLevel.DEFAULT,
    /** The confirmation-haptic strength remap. Default = shipped mapping. */
    val hapticsIntensity: HapticsIntensity = HapticsIntensity.MEDIUM,
    /** The server image-request quality override. Default = original. */
    val imageQualityPreset: ImageQualityPreset = ImageQualityPreset.ORIGINAL,
    /** Settings/list row density. Default = shipped spacing. */
    val appListDensity: ListDensity = ListDensity.DEFAULT,
    /** The press-feedback style for clickable surfaces. Default = Material ripple. */
    val appPressEffect: PressEffectStyle = PressEffectStyle.DEFAULT,
    /** Flat cards: remove the card shells' elevation/shadow. Default off. */
    val appFlatCards: Boolean = false,
    /** The scrollable containers' overscroll effect. Default = platform. */
    val appOverscrollStyle: OverscrollStyle = OverscrollStyle.PLATFORM,
    /** Board-aware colored parental-rating pills on details and player overlays. Default on. */
    val coloredRatingsEnabled: Boolean = true,
    /** Opt-in deterministic daily theme rotation over the theme variants. Default off. */
    val dailyThemeRotationEnabled: Boolean = false,
    /** The scoped icon style for tags / badges / detail chips / activity icons. */
    val iconStyle: IconStyle = IconStyle.LUCIDE,
    // ── Advanced appearance customization (ADR-0024 amendment): ten
    // bundle-level characteristics restyled over the variant row. Every
    // field defaults to its variant default (the shipped variant design).
    val appearanceCornerRadius: CornerRadiusPreference = CornerRadiusPreference.VARIANT_DEFAULT,
    val appearanceBorderStyle: BorderStylePreference = BorderStylePreference.VARIANT_DEFAULT,
    val appearancePanelStyle: PanelStylePreference = PanelStylePreference.VARIANT_DEFAULT,
    val appearanceSpacingScale: SpacingScalePreference = SpacingScalePreference.VARIANT_DEFAULT,
    val appearanceElevation: ElevationPreference = ElevationPreference.VARIANT_DEFAULT,
    val appearanceChipSelection: ChipSelectionPreference = ChipSelectionPreference.VARIANT_DEFAULT,
    val appearanceMotionStyle: MotionStylePreference = MotionStylePreference.VARIANT_DEFAULT,
    val appearanceMonoValues: MonoValuesPreference = MonoValuesPreference.VARIANT_DEFAULT,
    val appearanceTitleWeight: TitleWeightPreference = TitleWeightPreference.VARIANT_DEFAULT,
    val appearancePrimaryFill: PrimaryFillPreference = PrimaryFillPreference.VARIANT_DEFAULT,
) : PerformancePosture

/**
 * The backup-shape reconciliation for the performance master: a coherent
 * slice (anything this app's [AppearanceStore.read] produced, or an old
 * backup decoded on this app version) passes through unchanged, while the
 * OLD backup shape — `performanceMode: true` with [performanceLevel] still
 * at its STANDARD default, producible only by a backup JSON that predates
 * the level field — maps up to [PerformanceLevel.PERFORMANCE]. Shared by
 * [AppearanceStore.restore] and the settings package's category mergers so
 * both entry points agree on the old-shape interpretation.
 */
/** The customization bundle off this slice — the ONE assembly both projections call. */
internal fun AppearanceSlice.appearanceCustomization(): AppearanceCustomization = AppearanceCustomization(
    cornerRadius = appearanceCornerRadius,
    borderStyle = appearanceBorderStyle,
    panelStyle = appearancePanelStyle,
    spacingScale = appearanceSpacingScale,
    elevation = appearanceElevation,
    chipSelection = appearanceChipSelection,
    motionStyle = appearanceMotionStyle,
    monoValues = appearanceMonoValues,
    titleWeight = appearanceTitleWeight,
    primaryFill = appearancePrimaryFill,
)

internal fun AppearanceSlice.resolvedPerformanceLevel(): PerformanceLevel = when {
    performanceLevel != PerformanceLevel.STANDARD -> performanceLevel
    performanceMode -> PerformanceLevel.PERFORMANCE
    else -> PerformanceLevel.STANDARD
}

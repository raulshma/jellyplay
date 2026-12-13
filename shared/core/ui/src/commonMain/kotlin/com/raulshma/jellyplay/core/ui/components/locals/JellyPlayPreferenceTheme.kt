package com.raulshma.jellyplay.core.ui.components

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.LocalOverscrollFactory
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import com.raulshma.jellyplay.core.designsystem.theme.JellyPlayTheme
import com.raulshma.jellyplay.core.designsystem.theme.ThemeVariant
import com.raulshma.jellyplay.core.designsystem.theme.dailyThemeVariant
import com.raulshma.jellyplay.core.model.MainPreferences
import com.raulshma.jellyplay.core.model.PerformanceConfigResolver
import com.raulshma.jellyplay.core.model.performanceOverrides
import com.raulshma.jellyplay.core.model.OverscrollStyle
import com.raulshma.jellyplay.core.model.ThemeMode
import com.raulshma.jellyplay.core.model.TvUiScale
import com.raulshma.jellyplay.core.model.wallNowMillis
import kotlinx.coroutines.delay

/**
 * The theme variant the theme root paints: the stored one, or — while the
 * daily rotation pref is on — the deterministic day pick ([dailyThemeVariant]).
 * Re-evaluates on a 60 s tick while the rotation is on (the SCHEDULED theme
 * precedent) so a session left open across midnight re-rolls without a
 * relaunch; the derived state notifies readers only when the PICK changes,
 * so the minute tick never rebuilds the theme. Both halves of the theme
 * root — [rememberPreferenceDarkTheme] and [JellyPlayPreferenceTheme] — read
 * this one fold, so the dark-locked derivation and the scheme pick cannot
 * disagree about which variant is active.
 */
@Composable
fun rememberEffectiveThemeVariant(preferences: MainPreferences): ThemeVariant {
    val stored = ThemeVariant.fromId(preferences.themeVariant)
    val rotation = preferences.dailyThemeRotationEnabled
    var dayTick by remember { mutableLongStateOf(0L) }
    LaunchedEffect(rotation) {
        if (rotation) {
            while (true) {
                dayTick = wallNowMillis()
                delay(60_000L)
            }
        }
    }
    return remember(stored, rotation) {
        derivedStateOf { dailyThemeVariant(rotation, stored, epochDayAt(if (dayTick > 0) dayTick else null)) }
    }.value
}

/**
 * Derives the effective dark-theme flag from [preferences] honouring the user's
 * [ThemeMode] (DARK / LIGHT / SYSTEM / SCHEDULED) and the synthwave override.
 *
 * SCHEDULED re-evaluates on a 60s tick (the [LaunchedEffect] below) so a crossing
 * of the configured hour boundary flips the theme without a relaunch.
 *
 * Extracted from `MainActivity` so the dedicated `PlayerActivity` (fullscreen
 * video host) resolves dark mode identically. Read once and pass the result to
 * [JellyPlayPreferenceTheme] (and to any window-chrome call site that needs it,
 * e.g. `enableEdgeToEdge`), so the derivation runs a single time per recomposition.
 */
@Composable
fun rememberPreferenceDarkTheme(preferences: MainPreferences): Boolean {
    val isSystemDark = isSystemInDarkTheme()
    val themeVariant = rememberEffectiveThemeVariant(preferences)
    var themeClockTick by remember { mutableLongStateOf(0L) }
    LaunchedEffect(preferences.themeMode) {
        if (preferences.themeMode == ThemeMode.SCHEDULED) {
            while (true) {
                delay(60_000L)
                themeClockTick = wallNowMillis()
            }
        }
    }
    return remember(preferences, isSystemDark, themeVariant) {
        derivedStateOf {
            // Dark-locked variants (synthwave, aurora) only read against dark tones.
            // The effective variant — the stored one or the daily rotation's
            // pick — is the one the theme root paints this frame.
            themeVariant.isDarkLocked || when (preferences.themeMode) {
                ThemeMode.DARK -> true
                ThemeMode.LIGHT -> false
                ThemeMode.SYSTEM -> isSystemDark
                ThemeMode.SCHEDULED -> {
                    // Reading themeClockTick here makes derivedStateOf recompute
                    // on the 60s tick above, so an hour-boundary crossing flips
                    // the theme without a relaunch. Base the hour on the tick's
                    // captured time so the read is both tracked and used (and
                    // non-scheduled modes don't recompute every tick). The null
                    // branch reproduces Calendar's "now" default pre-seam.
                    val hour = hourOfDayAt(if (themeClockTick > 0) themeClockTick else null)
                    val start = preferences.scheduledThemeStartHour
                    val end = preferences.scheduledThemeEndHour
                    if (start > end) {
                        hour >= start || hour < end
                    } else {
                        hour >= start && hour < end
                    }
                }
            }
        }.value
    }
}

/**
 * The full preference-driven UI theme stack used by the app's Activities:
 * motion/performance [CompositionLocalProvider] (the ONE channel — the resolved
 * [com.raulshma.jellyplay.core.model.ResolvedPerformanceConfig] on
 * `LocalPerformanceConfig`, with the legacy boolean locals as its compat
 * projections — feeding both [JellyPlayTheme]'s MotionScheme derivation and
 * every migrated behavior gate) → [JellyPlayTheme] (Material colors/motion/
 * typography from the user's appearance prefs) → [HandModeProvider] →
 * [BlueLightFilterBox] → [colorBlindFilter] modifier → [content].
 *
 * Extracted from `MainActivity`'s inline stack so the separate `PlayerActivity`
 * (fullscreen video host) themes the player identically without duplicating the
 * ~40-line wrapper. [darkTheme] is computed by the caller via
 * [rememberPreferenceDarkTheme] so it can also feed window-chrome setup.
 */
@Composable
fun JellyPlayPreferenceTheme(
    preferences: MainPreferences,
    darkTheme: Boolean,
    isTv: Boolean = false,
    content: @Composable () -> Unit,
) {
    // Provide the motion/performance flags OUTSIDE JellyPlayTheme: the theme now
    // derives its MotionScheme from these very locals (designsystem's
    // LocalMotionFlags.kt), so this is the single channel carrying the flags —
    // scheme selection and every LocalReducedMotion call-site guard read the same
    // values and cannot drift apart.
    // The resolved posture (LocalPerformanceConfig) is folded ONCE here — the
    // PerformanceConfigResolver's output feeds the theme's scheme derivation
    // and every migrated behavior gate; the legacy boolean locals are compat
    // projections of it (LocalPerformanceMode = suppressAnimations, so at
    // all-AUTO they carry exactly the legacy `level == PERFORMANCE` boolean).
    // Remembered on the level + every override row + reduce-motion so an
    // unrelated preference write (theme variant, nav order, ...) doesn't
    // re-run the fold.
    // The global-chrome locals ride the same channel (backdrop dim, haptic
    // strength, image quality, list density, data saver, press effect, flat
    // cards, overscroll, colored rating pills, the scoped icon style) — all
    // defaulting to the shipped behavior, so a shell that skips this provider
    // changes nothing. The press effect overrides LocalIndication only when
    // the user left the Material ripple.
    val pressIndication = pressEffectIndication(preferences.appPressEffect)
    val overscrollDisabled = preferences.appOverscrollStyle == OverscrollStyle.NONE
    val themeVariant = rememberEffectiveThemeVariant(preferences)
    val perfConfig = remember(
        preferences.performanceLevel,
        preferences.perfAnimations,
        preferences.perfSharedElements,
        preferences.perfNavTransitions,
        preferences.perfImageDecodeCap,
        preferences.perfImageCrossfade,
        preferences.perfBlurhash,
        preferences.perfQualityBadges,
        preferences.perfAmbientHeroVideo,
        preferences.perfBackdropBlur,
        preferences.perfScreensaverMotion,
        preferences.reduceMotionEnabled,
    ) {
        PerformanceConfigResolver.resolve(
            level = preferences.performanceLevel,
            reduceMotionEnabled = preferences.reduceMotionEnabled,
            overrides = preferences.performanceOverrides(),
        )
    }
    // The TV UI scale: density normalization over the whole composition —
    // the single channel both activity hosts (Main + Player) share, so every
    // dp-sized surface (cards, rows, padding, chrome) and every sp-sized text
    // scales by the SAME factor (fontScale rides along unmultiplied: text px
    // = sp * density * fontScale, so multiplying density alone scales text
    // and layout together). Inert off the TV form factor and at DEFAULT —
    // phones, tablets, and desktop never see an override.
    val density = LocalDensity.current
    val tvUiScale = preferences.tvUiScale
    val scaledDensity = if (isTv && tvUiScale != TvUiScale.DEFAULT) {
        Density(
            density = density.density * tvUiScale.factor,
            fontScale = density.fontScale,
        )
    } else {
        density
    }
    CompositionLocalProvider(
        LocalDensity provides scaledDensity,
        LocalPerformanceConfig provides perfConfig,
        LocalPerformanceMode provides perfConfig.suppressAnimations,
        LocalReduceMotionEnabled provides preferences.reduceMotionEnabled,
        LocalReducedMotion provides perfConfig.reducedMotion,
        LocalBackdropDim provides preferences.appBackdropDim,
        LocalHapticsIntensity provides preferences.hapticsIntensity,
        LocalImageQualityCap provides preferences.imageQualityPreset.quality,
        LocalListDensity provides preferences.appListDensity,
        LocalImagesDataSaver provides preferences.dataSaverEnabled,
        LocalFlatCards provides preferences.appFlatCards,
        LocalPressEffectStyle provides preferences.appPressEffect,
        LocalColoredRatingsEnabled provides preferences.coloredRatingsEnabled,
        LocalIconStyle provides preferences.iconStyle,
    ) {
        CompositionLocalProvider(
            *(if (pressIndication != null) arrayOf(LocalIndication provides pressIndication) else emptyArray()),
            *(if (overscrollDisabled) arrayOf(LocalOverscrollFactory provides DisabledOverscrollFactory) else emptyArray()),
        ) {
        JellyPlayTheme(
            darkTheme = darkTheme,
            dynamicColor = preferences.theme.dynamicTheming,
            oledMode = preferences.theme.oledMode,
            contrastLevel = preferences.contrastLevel,
            isTv = isTv,
            accentColorSwatch = preferences.theme.accentColorSwatch,
            colorStyle = preferences.theme.colorStyle,
            // The effective variant — the stored one, or the daily rotation's
            // day pick — so the scheme, the dark-lock and every LocalThemeVariant
            // reader agree on one variant this frame.
            themeVariant = themeVariant.name.lowercase(),
            synthwaveAccent = preferences.synthwaveAccent,
            soothingAccent = preferences.soothingAccent,
            vividAccent = preferences.vividAccent,
            auroraAccent = preferences.auroraAccent,
            sakuraAccent = preferences.sakuraAccent,
            vectorPopAccent = preferences.vectorPopAccent,
            appFontScale = preferences.appFontScale,
            appearanceCustomization = preferences.appearanceCustomization,
        ) {
            HandModeProvider(mode = preferences.handMode) {
                BlueLightFilterBox(
                    enabled = preferences.blueLightFilterEnabled,
                    strength = preferences.blueLightFilterStrength,
                ) {
                    Box(modifier = Modifier.colorBlindFilter(preferences.colorBlindMode)) {
                        content()
                    }
                }
            }
        }
        }
    }
}

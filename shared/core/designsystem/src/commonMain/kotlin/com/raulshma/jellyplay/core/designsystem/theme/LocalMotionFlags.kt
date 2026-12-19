package com.raulshma.jellyplay.core.designsystem.theme

import androidx.compose.material3.MotionScheme
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.compositionLocalOf
import com.raulshma.jellyplay.core.model.ResolvedPerformanceConfig

/**
 * The ONE home of the motion/performance flags. These locals are the single
 * source of truth for the fold: [JellyPlayTheme] derives its
 * `MotionScheme` from them directly (see [motionSchemeFor]), so the scheme and
 * every call-site guard cannot disagree — there is exactly one channel
 * carrying the flags. `JellyPlayPreferenceTheme` (core/ui) provides them once,
 * above [JellyPlayTheme]; everything below reads them.
 *
 * core/ui's `LocalPerformanceMode.kt` re-surfaces these same vals as
 * import-compatibility aliases — the underlying composition-local instances
 * are these, never copies.
 */

/**
 * The fully folded performance posture ([ResolvedPerformanceConfig] — level +
 * overrides + reduce-motion, resolved once by `PerformanceConfigResolver` at
 * the provision seam). This is the ONE channel every behavior gate should
 * read: the historical boolean locals ([LocalPerformanceMode],
 * [LocalReducedMotion]) are compat projections of it, so a gate reading a
 * projection can never disagree with one reading the config. Default is
 * [ResolvedPerformanceConfig.DEFAULT] — the fresh-install posture, so a shell
 * that skips the provider keeps the shipped performance-mode-OFF behavior.
 */
val LocalPerformanceConfig: ProvidableCompositionLocal<ResolvedPerformanceConfig> =
    compositionLocalOf { ResolvedPerformanceConfig.DEFAULT }

/**
 * Whether the user enabled the performance/battery-saver mode.
 * When true, animations and decorative effects should be suppressed to save power.
 *
 * COMPAT projection: provided as the resolved config's `suppressAnimations`
 * (the level's suppression choice with the granular override applied) — at
 * all-AUTO that is exactly the legacy `level == PERFORMANCE` boolean. Prefer
 * reading [LocalPerformanceConfig] at new call sites; this local stays for
 * the unmigrated `LocalReducedMotion` guards.
 */
val LocalPerformanceMode: ProvidableCompositionLocal<Boolean> =
    compositionLocalOf { false }

/**
 * Whether the user enabled the reduce-motion accessibility setting.
 * When true, motion should be reduced or eliminated for accessibility.
 *
 * Input to the one suppression fold: route behavior through the motion scheme
 * or core/ui's `isMotionSuppressed()` (which also covers the reduced posture
 * and INSTANT level), never a hand-rolled call-site gate.
 */
val LocalReduceMotionEnabled: ProvidableCompositionLocal<Boolean> =
    compositionLocalOf { false }

/**
 * The unified "reduce motion" flag: `true` when *either* [LocalPerformanceMode]
 * or [LocalReduceMotionEnabled] is on. This is the reduced-posture projection
 * consumed by the designsystem's own folds ([JellyPlayTheme]'s scheme
 * selection, shared-element bounds, image crossfade); call-site suppression
 * gates use core/ui's `isMotionSuppressed()` so the INSTANT level collapses
 * with the reduced posture (ADR-0025 decision 17).
 */
val LocalReducedMotion: ProvidableCompositionLocal<Boolean> =
    compositionLocalOf { false }

/**
 * TV form-factor mode (ADR-0025 decision 15: same motion system, tempered
 * execution — no stagger, no container morph, no press scale). Provided by
 * [JellyPlayTheme] from its `isTv` flag; core/ui's `LocalTvMode` is an
 * import-compatibility alias for this same instance.
 */
val LocalTvMode: ProvidableCompositionLocal<Boolean> =
    compositionLocalOf { false }

/**
 * The ONE scheme-selection fold, applied by [JellyPlayTheme]: the reduced
 * scheme wins whenever the resolved posture suppresses animations OR the
 * reduce-motion accessibility flag is on (the same two inputs the resolved
 * config's `reducedMotion` field folds — passed here as the raw pair so the
 * selection cannot double-count the fold). Extracted as a pure function so
 * the selection (not just the scheme contents) is pinned by
 * MotionSchemeSelectionTest.
 */
internal fun motionSchemeFor(
    suppressAnimations: Boolean,
    reduceMotion: Boolean,
): MotionScheme = motionSchemeFor(
    level = MotionLevel.RESTRAINED,
    suppressAnimations = suppressAnimations,
    reduceMotion = reduceMotion,
)

/**
 * The variant-aware fold: the reduced scheme still wins first; then the
 * row's [MotionLevel] decides (ADR-0025 decision 18) — EXPRESSIVE rows
 * paint [ExpressiveLevelMotionScheme], INSTANT rows (Minimal) ride the
 * [ReducedMotionScheme] by identity (a Minimal user cannot opt back into
 * motion), and RESTRAINED rows keep [RestrainedMotionScheme].
 */
internal fun motionSchemeFor(
    variant: ThemeVariant,
    suppressAnimations: Boolean,
    reduceMotion: Boolean,
): MotionScheme = motionSchemeFor(
    level = variant.appearance.motion.level,
    suppressAnimations = suppressAnimations,
    reduceMotion = reduceMotion,
)

/**
 * The level-based fold behind [motionSchemeFor] — reads the APPLIED row's
 * motion level, so a customization INSTANT/STANDARD/EXPRESSIVE override
 * rides the same derivation (the applied row is what JellyPlayTheme folds).
 */
internal fun motionSchemeFor(
    level: MotionLevel,
    suppressAnimations: Boolean,
    reduceMotion: Boolean,
): MotionScheme = when {
    suppressAnimations || reduceMotion -> ReducedMotionScheme
    level == MotionLevel.EXPRESSIVE -> ExpressiveLevelMotionScheme
    level == MotionLevel.INSTANT -> ReducedMotionScheme
    else -> RestrainedMotionScheme
}

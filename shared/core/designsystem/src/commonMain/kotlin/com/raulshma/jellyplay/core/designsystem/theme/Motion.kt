package com.raulshma.jellyplay.core.designsystem.theme

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.DurationBasedAnimationSpec
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize

/**
 * The six-slot [MotionScheme] plumbing shared by every level scheme
 * below: each scheme declares its six specs once and this class only
 * casts them to the requested type parameter (the canonical
 * `spring<Any>`/`tween<Any>` sharing idiom).
 */
@Suppress("UNCHECKED_CAST")
private class DelegatingMotionScheme(
    private val defaultSpatial: FiniteAnimationSpec<Any>,
    private val fastSpatial: FiniteAnimationSpec<Any>,
    private val slowSpatial: FiniteAnimationSpec<Any>,
    private val defaultEffects: FiniteAnimationSpec<Any>,
    private val fastEffects: FiniteAnimationSpec<Any>,
    private val slowEffects: FiniteAnimationSpec<Any>,
) : MotionScheme {

    override fun <T> defaultSpatialSpec(): FiniteAnimationSpec<T> =
        defaultSpatial as FiniteAnimationSpec<T>

    override fun <T> fastSpatialSpec(): FiniteAnimationSpec<T> =
        fastSpatial as FiniteAnimationSpec<T>

    override fun <T> slowSpatialSpec(): FiniteAnimationSpec<T> =
        slowSpatial as FiniteAnimationSpec<T>

    override fun <T> defaultEffectsSpec(): FiniteAnimationSpec<T> =
        defaultEffects as FiniteAnimationSpec<T>

    override fun <T> fastEffectsSpec(): FiniteAnimationSpec<T> =
        fastEffects as FiniteAnimationSpec<T>

    override fun <T> slowEffectsSpec(): FiniteAnimationSpec<T> =
        slowEffects as FiniteAnimationSpec<T>
}

/**
 * RESTRAINED level scheme (ADR-0025 decision 18): the pre-dial shared
 * scheme character — NoBouncy spatial springs, 350/250/500 ms effects.
 * Eight of ten variant rows paint this; behavior is byte-identical to the
 * former default scheme.
 */
internal val RestrainedMotionScheme: MotionScheme = DelegatingMotionScheme(
    defaultSpatial = spring<Any>(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = Spring.StiffnessMedium,
    ),
    fastSpatial = spring<Any>(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = Spring.StiffnessHigh,
    ),
    slowSpatial = spring<Any>(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = Spring.StiffnessMediumLow,
    ),
    defaultEffects = tween<Any>(
        durationMillis = 350,
        easing = FancyTransitionEasing,
    ),
    fastEffects = tween<Any>(
        durationMillis = 250,
        easing = FastInvokeEasing,
    ),
    slowEffects = tween<Any>(
        durationMillis = 500,
        easing = FancyTransitionEasing,
    ),
)

/**
 * EXPRESSIVE level scheme (ADR-0025 decisions 2+18): bounce-capable spatial
 * springs on the restrained stiffness ladder, and the design-system token
 * durations with emphasized easings on effects (the former
 * `DesignSystemMotionScheme` durations, folded in here).
 */
internal val ExpressiveLevelMotionScheme: MotionScheme = DelegatingMotionScheme(
    defaultSpatial = spring<Any>(
        dampingRatio = Spring.DampingRatioLowBouncy,
        stiffness = Spring.StiffnessMedium,
    ),
    fastSpatial = spring<Any>(
        dampingRatio = Spring.DampingRatioLowBouncy,
        stiffness = Spring.StiffnessHigh,
    ),
    slowSpatial = spring<Any>(
        dampingRatio = Spring.DampingRatioLowBouncy,
        stiffness = Spring.StiffnessMediumLow,
    ),
    defaultEffects = tween<Any>(
        durationMillis = ExpressiveMotionTokens.SURFACE_ENTER_MILLIS,
        easing = ExpressiveEmphasizedEasing,
    ),
    fastEffects = tween<Any>(
        durationMillis = ExpressiveMotionTokens.STATE_CHANGE_MILLIS,
        easing = ExpressiveEmphasizedEasing,
    ),
    slowEffects = tween<Any>(
        durationMillis = ExpressiveMotionTokens.SURFACE_EXIT_MILLIS,
        easing = ExpressiveEmphasizedExitEasing,
    ),
)

internal val ReducedMotionScheme: MotionScheme = DelegatingMotionScheme(
    defaultSpatial = snap<Any>(),
    fastSpatial = snap<Any>(),
    slowSpatial = snap<Any>(),
    defaultEffects = tween<Any>(durationMillis = 0),
    fastEffects = tween<Any>(durationMillis = 0),
    slowEffects = tween<Any>(durationMillis = 0),
)

@Composable
fun defaultSpatialSpring() = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()

@Composable
fun fastSpatialSpring() = MaterialTheme.motionScheme.fastSpatialSpec<Float>()

@Composable
fun slowSpatialSpring() = MaterialTheme.motionScheme.slowSpatialSpec<Float>()

@Composable
fun defaultEffectsTween() = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()

@Composable
fun fastEffectsTween() = MaterialTheme.motionScheme.fastEffectsSpec<Float>()

@Composable
fun slowEffectsTween() = MaterialTheme.motionScheme.slowEffectsSpec<Float>()

@Composable
fun defaultSpatialSpringDp() = MaterialTheme.motionScheme.defaultSpatialSpec<Dp>()

@Composable
fun fastSpatialSpringDp() = MaterialTheme.motionScheme.fastSpatialSpec<Dp>()

@Composable
fun defaultContentSizeSpec() = MaterialTheme.motionScheme.defaultSpatialSpec<IntSize>()

// ---------------------------------------------------------------------------
// Expressive spec helpers.
//
// MotionScheme is a fixed Material 3 interface (6 methods) and cannot be
// extended with new tokens. These standalone helpers provide the richer specs
// the NavTransitionPolicy mapper needs. They are only reached in the expressive
// (non-reduced-motion) path — the policy returns INSTANT otherwise — so they do
// not need their own reduce-motion guard.
// ---------------------------------------------------------------------------

/**
 * Canonical shared-axis X slide spec (ADR-0025 decisions 3–4): the named
 * role token the navigation mapper consumes per dial level. RESTRAINED
 * keeps the former deliberate overslide curve; EXPRESSIVE lengthens it on
 * the emphasized easing; INSTANT snaps.
 */
fun sharedAxisSpec(level: MotionLevel): FiniteAnimationSpec<IntOffset> = sharedAxisTravel(level)

/**
 * Navigation artwork travels on the screen's clock. A spring can overshoot
 * the edge of a row and keep the image above the screen after the slide ends.
 * Standalone transforms (e.g. the audio player) retain the spring below.
 */
fun sharedArtworkBoundsSpec(level: MotionLevel): FiniteAnimationSpec<androidx.compose.ui.geometry.Rect> =
    sharedAxisTravel(level)

/** Keep the outgoing tile legible until the incoming image has moved under it. */
fun sharedArtworkExitSpec(level: MotionLevel): FiniteAnimationSpec<Float> =
    sharedAxisTravel(level, FastOutSlowInEasing)

private fun <T> sharedAxisTravel(level: MotionLevel, easing: Easing? = null): FiniteAnimationSpec<T> =
    when (level) {
        MotionLevel.INSTANT -> snap()
        MotionLevel.RESTRAINED -> tween(durationMillis = 300, easing = easing ?: OverslideEasing)
        MotionLevel.EXPRESSIVE -> tween(durationMillis = 380, easing = easing ?: ExpressiveEmphasizedEasing)
    }

/**
 * Spring for the modal vertical slide (ADR-0025 decision 8): calm settle
 * on RESTRAINED, visible medium-bouncy settle on EXPRESSIVE.
 */
fun modalSpringSpec(level: MotionLevel): FiniteAnimationSpec<IntOffset> = when (level) {
    MotionLevel.INSTANT -> snap()
    MotionLevel.RESTRAINED -> spring(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = Spring.StiffnessMediumLow,
    )
    MotionLevel.EXPRESSIVE -> spring(
        dampingRatio = Spring.DampingRatioMediumBouncy,
        stiffness = Spring.StiffnessMediumLow,
    )
}

/**
 * Float-offset twin of [modalSpringSpec] for tier-2 sheets that drive an
 * `Animatable<Float>` pixel offset (the in-window player sheet): same
 * settle character per dial level, INSTANT snaps.
 */
fun modalSheetSpec(level: MotionLevel): FiniteAnimationSpec<Float> = when (level) {
    MotionLevel.INSTANT -> snap()
    MotionLevel.RESTRAINED -> spring(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = Spring.StiffnessMediumLow,
    )
    MotionLevel.EXPRESSIVE -> spring(
        dampingRatio = Spring.DampingRatioMediumBouncy,
        stiffness = Spring.StiffnessMediumLow,
    )
}

/** Composable modal-sheet fold: dial spec, snapping under the reduced posture. */
@Composable
fun modalSheetSpec(): FiniteAnimationSpec<Float> = modalSheetSpec(
    if (LocalReducedMotion.current) MotionLevel.INSTANT
    else LocalThemeAppearance.current.motion.level,
)

/**
 * Settle spec for video-player chrome and overlay entrances (ADR-0025
 * video-player amendment P2/P3/P5): the spatial leg of a chrome slide
 * or an overlay scale-in. Values track each level scheme's default
 * spatial spring (RESTRAINED NoBouncy/Medium, EXPRESSIVE
 * LowBouncy/Medium) — pinned by `PlayerMotionTokensTest` — so routing
 * chrome through this token changes nothing visually today; the token
 * exists so the player's expressive settle is a named, pinned role
 * instead of a raw scheme-slot read. INSTANT snaps.
 */
@Suppress("UNCHECKED_CAST")
fun <T> playerSettleSpec(level: MotionLevel): FiniteAnimationSpec<T> = when (level) {
    MotionLevel.INSTANT -> snap()
    MotionLevel.RESTRAINED -> spring<Any>(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = Spring.StiffnessMedium,
    ) as FiniteAnimationSpec<T>
    MotionLevel.EXPRESSIVE -> spring<Any>(
        dampingRatio = Spring.DampingRatioLowBouncy,
        stiffness = Spring.StiffnessMedium,
    ) as FiniteAnimationSpec<T>
}

/** Composable settle fold: dial spec, snapping under the reduced posture. */
@Composable
fun <T> playerSettleSpec(): FiniteAnimationSpec<T> = playerSettleSpec(
    if (LocalReducedMotion.current) MotionLevel.INSTANT
    else LocalThemeAppearance.current.motion.level,
)

/**
 * Press-feedback spec for video-player transport controls (amendment
 * P2/P5): a fast-effects tween at every level — never the bouncy
 * spatial springs — snapping under INSTANT/reduced posture. Values
 * track each level scheme's fast-effects slot (pinned by
 * `PlayerMotionTokensTest`).
 */
fun playerPressSpec(level: MotionLevel): FiniteAnimationSpec<Float> = when (level) {
    MotionLevel.INSTANT -> snap()
    MotionLevel.RESTRAINED -> tween(
        durationMillis = 250,
        easing = FastInvokeEasing,
    )
    MotionLevel.EXPRESSIVE -> tween(
        durationMillis = ExpressiveMotionTokens.STATE_CHANGE_MILLIS,
        easing = ExpressiveEmphasizedEasing,
    )
}

/** Composable press fold: dial spec, snapping under the reduced posture. */
@Composable
fun playerPressSpec(): FiniteAnimationSpec<Float> = playerPressSpec(
    if (LocalReducedMotion.current) MotionLevel.INSTANT
    else LocalThemeAppearance.current.motion.level,
)

/**
 * Spring for shared-element bounds transforms (ADR-0025 decisions 3+6):
 * physical match on EXPRESSIVE (the former behavior), calm no-bounce
 * glide on RESTRAINED. Use as
 * [androidx.compose.animation.SharedTransitionScope.BoundsTransform].
 */
fun sharedElementBoundsSpec(level: MotionLevel): FiniteAnimationSpec<androidx.compose.ui.geometry.Rect> =
    when (level) {
        MotionLevel.INSTANT -> snap()
        MotionLevel.RESTRAINED -> spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMedium,
        )
        MotionLevel.EXPRESSIVE -> spring(
            dampingRatio = Spring.DampingRatioLowBouncy,
            stiffness = Spring.StiffnessMediumLow,
        )
    }

/**
 * Composable bounds-spec fold (decisions 6+17): the dial's bounds spec,
 * collapsing to snap under the reduced posture. Capture in a val at the
 * shared-element call site and pass it to `boundsTransform`.
 */
@Composable
fun sharedElementBoundsSpec(): FiniteAnimationSpec<androidx.compose.ui.geometry.Rect> =
    sharedElementBoundsSpec(
        if (LocalReducedMotion.current) MotionLevel.INSTANT
        else LocalThemeAppearance.current.motion.level,
    )

/**
 * Named durations for infinite/ambient loops (ADR-0025 decision 13):
 * every `rememberInfiniteTransition` loop consumes one of these tokens
 * with its declared static fallback under suppression, instead of a
 * call-site duration literal. Values preserve the pre-token sites.
 */
object LoopMotionTokens {
    /** Cast-connected pulse (informational — degrades to a static dot). */
    const val CAST_PULSE_MILLIS: Int = 1500

    /** Pause-idle breathing overlay (decorative — freezes static). */
    const val PAUSE_IDLE_MILLIS: Int = 2800

    /** Vinyl record rotation in music peek (decorative). */
    const val VINYL_ROTATION_MILLIS: Int = 4000

    /** Artist-card ambient drift (decorative). */
    const val ARTIST_CARD_DRIFT_MILLIS: Int = 6000

    /** Artist-card glow pulse (decorative). */
    const val ARTIST_CARD_PULSE_MILLIS: Int = 2000

    /** Home hero breathing scale loop (decorative). */
    const val HERO_BREATH_MILLIS: Int = 12000

    /** Home hero play-pulse loop (decorative). */
    const val HERO_PLAY_PULSE_MILLIS: Int = 1800

    /** Home hero rating pulse loop (decorative). */
    const val HERO_RATING_PULSE_MILLIS: Int = 2000

    /** Home app-bar rotating glyph (decorative). */
    const val HOME_APP_BAR_ROTATION_MILLIS: Int = 1200

    /** Home dice-roll tumble while a re-fetch runs (functional feedback). */
    const val DICE_TUMBLE_MILLIS: Int = 900

    /** Seek-scrub ripple (decorative — freezes to a static ring). */
    const val SEEK_RIPPLE_MILLIS: Int = 900

    /** Dream slideshow dim-scrim crossfade (decorative). */
    const val DREAM_DIM_CROSSFADE_MILLIS: Int = 2000

    /** Now-playing equalizer bars (decorative — freeze at mid heights). */
    const val NOW_PLAYING_BAR_1_MILLIS: Int = 400
    const val NOW_PLAYING_BAR_2_MILLIS: Int = 350
    const val NOW_PLAYING_BAR_3_MILLIS: Int = 450

    /** TV focus breathing glow (decorative — skipped under suppression). */
    const val FOCUS_BREATHING_MILLIS: Int = 1200

    /** Admin server-status pulse dot (informational). */
    const val SERVER_STATUS_PULSE_MILLIS: Int = 900

    /** Quick-connect code pulse (decorative). */
    const val QUICK_CONNECT_PULSE_MILLIS: Int = 1500

    /** Live-channel on-air dot pulse (informational). */
    const val LIVE_DOT_PULSE_MILLIS: Int = 900

    /** Book reader double-tap zoom settle. */
    const val BOOK_DOUBLE_TAP_ZOOM_MILLIS: Int = 220

    /** Onboarding welcome halo loop (decorative). */
    const val ONBOARDING_HALO_MILLIS: Int = 2500

    /** Onboarding welcome glow loop (decorative). */
    const val WELCOME_GLOW_MILLIS: Int = 3000

    /** Onboarding completion pulse loop (decorative). */
    const val COMPLETION_PULSE_MILLIS: Int = 1500

    /** Audio waveform scroll phase period (decorative — freezes static). */
    const val WAVEFORM_PHASE_MILLIS: Float = 2000f
}

/**
 * Overflow dock-menu durations (ADR-0025 decisions 3+8; formerly consts in
 * the app navigation components). The dock easings live in `Easing.kt`.
 */
object OverflowMenuMotionTokens {
    const val ENTER_MILLIS: Int = 280
    const val EXIT_MILLIS: Int = 180
    const val FADE_MILLIS: Int = 200
    const val ENTER_DELAY_STEP_MILLIS: Int = 35
    const val EXIT_DELAY_STEP_MILLIS: Int = 25
    const val INITIAL_SCALE: Float = 0.2f
    const val EXIT_SCALE: Float = 0.2f
}

/** Onboarding entrance durations/delays (ADR-0025 decision 13 tokens). */
object OnboardingEntranceTokens {
    const val WELCOME_TITLE_MILLIS: Int = 500
    const val WELCOME_SUBTITLE_MILLIS: Int = 600
    const val FEATURE_TILE_MILLIS: Int = 300
    const val COMPLETION_TITLE_MILLIS: Int = 400
    const val COMPLETION_SUBTITLE_MILLIS: Int = 500
    const val COMPLETION_BUTTON_MILLIS: Int = 300
    const val STAGGER_DELAY_100_MILLIS: Int = 100
    const val STAGGER_DELAY_200_MILLIS: Int = 200
}

/** Navigation mapper constants (ADR-0025 decisions 3–4); consumed by core:ui's policy. */
object NavTransitionTokens {
    /** Slight scale for fade-through (canonical non-hierarchical change). */
    const val FADE_THROUGH_SCALE: Float = 0.92f
}

/**
 * Scale constants for in-screen swaps (ADR-0025 decisions 8+10): the
 * fade-through state swap consumed by core:ui's `FadeThroughAnimatedContent`,
 * detail-backdrop and home-hero crossfades, confirmation-dialog
 * entrance/exit and the favorite-heart swap. Specs still come from the
 * motion scheme. The fade-through scale-in is barely perceptible — smaller
 * than navigation's [NavTransitionTokens.FADE_THROUGH_SCALE] because an
 * in-screen swap has no shell context to re-anchor against.
 */
object InScreenTransitionTokens {
    const val FADE_THROUGH_SCALE: Float = 0.98f

    /** Detail backdrop crossfade scale (enter slightly enlarged, exit slightly shrunk). */
    const val BACKDROP_ENTER_SCALE: Float = 1.035f
    const val BACKDROP_EXIT_SCALE: Float = 0.99f

    /** Home hero rotation crossfade scale. */
    const val HERO_ROTATION_ENTER_SCALE: Float = 1.02f
    const val HERO_ROTATION_EXIT_SCALE: Float = 0.985f

    /** Confirmation dialog entrance/exit scale. */
    const val DIALOG_ENTER_SCALE: Float = 0.92f
    const val DIALOG_EXIT_SCALE: Float = 0.96f

    /** Favorite heart icon swap through-scale. */
    const val HEART_SWAP_SCALE: Float = 0.7f
}

/**
 * Active-line emphasis scales for lyric rows (karaoke, companion dashboard,
 * audio overlay). Each row derives its scale in draw phase as
 * `1 + (ACTIVE_SCALE - 1) * [lyricEmphasisWeight]`.
 */
object LyricEmphasisTokens {
    const val KARAOKE_ACTIVE_SCALE: Float = 1.04f
    const val COMPANION_LYRIC_ACTIVE_SCALE: Float = 1.15f
    const val AUDIO_LYRIC_ACTIVE_SCALE: Float = 1.08f
}

/**
 * Player-overlay transition scales (ADR-0025 decision 12 tempered zone).
 * These are the fixed scales for chrome/button/gesture entrances and exits;
 * the animation specs still come from the motion scheme.
 */
object PlayerOverlayTokens {
    const val PLAY_BUTTON_SCALE: Float = 0.85f
    const val SKIP_BUTTON_SCALE: Float = 0.8f
    const val GESTURE_FEEDBACK_ENTER_SCALE: Float = 0.7f
    const val GESTURE_FEEDBACK_EXIT_SCALE: Float = 0.8f
    const val EDGE_BAR_SCALE: Float = 0.85f
    const val STILL_WATCHING_SCALE: Float = 0.92f
    const val BUFFERING_SCALE: Float = 0.8f
    const val SEGMENT_SKIP_SCALE: Float = 0.85f
}

/**
 * Linear emphasis weight for a lyric line against the animated active-line
 * index (ADR-0025 decision 19: one scalar per list, read in draw phase).
 * 1 at the active line, 0 one line away or farther.
 */
fun lyricEmphasisWeight(activeIndex: Float, index: Int): Float =
    (1f - kotlin.math.abs(index - activeIndex)).coerceIn(0f, 1f)

/** Home hero media crossfade duration (preserves the former call-site const). */
object HeroMediaTokens {
    const val CROSSFADE_MILLIS: Int = 4_000
}

/**
 * Artwork crossfade duration (ADR-0025 decisions 10+17): skeleton/image
 * swaps crossfade on the fast-effects token, folded per dial level —
 * RESTRAINED keeps its 250 ms fast-effects duration
 * ([com.raulshma.jellyplay.core.model.ImageCrossfadeTokens.RESTRAINED_MILLIS],
 * the token the process-fixed Coil loader also carries), EXPRESSIVE rides
 * its state-change token, INSTANT and the reduced posture snap (0).
 */

/** Pure level/posture fold behind [imageCrossfadeMillis]; pinned by tests. */
fun imageCrossfadeMillis(level: MotionLevel, reducedMotion: Boolean): Int = when {
    reducedMotion -> 0
    level == MotionLevel.EXPRESSIVE -> ExpressiveMotionTokens.STATE_CHANGE_MILLIS
    level == MotionLevel.INSTANT -> 0
    else -> com.raulshma.jellyplay.core.model.ImageCrossfadeTokens.RESTRAINED_MILLIS
}

/** Composable crossfade duration: the one fold every image site reads. */
@Composable
fun imageCrossfadeMillis(): Int = imageCrossfadeMillis(
    level = LocalThemeAppearance.current.motion.level,
    reducedMotion = LocalReducedMotion.current,
)

/**
 * Pull-to-refresh settle springs (gesture physics, deliberately off the
 * scheme slots): the drag-follow release glides home slightly lively,
 * the trigger settle is calm, and the done-hide lands softly. Declared
 * here so no call site constructs a `spring(` (decision 3).
 */
val PullRefreshReleaseSpec: FiniteAnimationSpec<Float> = spring(
    dampingRatio = 0.8f,
    stiffness = 350f,
)

val PullRefreshSettleSpec: FiniteAnimationSpec<Float> = spring(
    dampingRatio = Spring.DampingRatioNoBouncy,
    stiffness = Spring.StiffnessMediumLow,
)

val PullRefreshHideSpec: FiniteAnimationSpec<Float> = spring(
    dampingRatio = 0.85f,
    stiffness = 300f,
)

/**
 * Header status-indicator size spring for the entering/leaving-None
 * morph (lively in every row); callers fall back to the scheme spec
 * under suppression.
 */
val HeaderStatusSizeSpringSpec: FiniteAnimationSpec<IntSize> = spring(
    dampingRatio = Spring.DampingRatioLowBouncy,
    stiffness = Spring.StiffnessMedium,
)

/** `detailEntrance` stagger fractions (ADR-0025 decision 9). */
object DetailEntranceTokens {
    /** Rise distance as a fraction of the cell's own height (default). */
    const val SLIDE_DIVISOR: Float = 8f

    /** Gentler rise for tall list rows (downloads, syncplay groups). */
    const val ROW_SLIDE_DIVISOR: Float = 10f

    /** Per-index delay as a fraction of the shared entrance scalar. */
    const val STAGGER_STEP_FRACTION: Float = 0.05f

    /** Cap on the per-index offset: only the first batch staggers. */
    const val STAGGER_MAX_OFFSET_FRACTION: Float = 0.30f
}

/**
 * Preference/caller-driven fade spec (ADR-0025 decisions 3+17): the one
 * token-home constructor for sites whose duration is a value, not a
 * literal — a pause-fade preference. The [motionScheme] argument is the
 * suppression contract: under the reduced (instant-collapsed) scheme the
 * fade snaps, so no caller can bypass the one-fold suppression by mixing
 * a hand duration with a non-collapsing path. Zero (or negative)
 * durations snap.
 */
fun fadeTweenSpec(
    motionScheme: MotionScheme,
    durationMillis: Int,
    easing: Easing,
): DurationBasedAnimationSpec<Float> =
    if (durationMillis <= 0 || motionScheme === ReducedMotionScheme) {
        snap()
    } else {
        tween(durationMillis = durationMillis, easing = easing)
    }

/**
 * Functional-progress tween (ADR-0025 decision 12): countdowns and other
 * information-carrying progress keep moving under every dial and under
 * suppression — snapping them would falsify the value they display. This
 * is the ONLY non-collapsing constructor; entrances, settles, and loops
 * use [fadeTweenSpec]/[delayedTweenSpec]/[loopTweenSpec] instead.
 */
fun functionalTweenSpec(durationMillis: Int, easing: Easing): DurationBasedAnimationSpec<Float> =
    if (durationMillis <= 0) snap() else tween(durationMillis = durationMillis, easing = easing)

/** Infinite-loop spec constructor (decision 13): duration is a [LoopMotionTokens] value. */
fun loopTweenSpec(durationMillis: Int, easing: Easing): TweenSpec<Float> =
    tween(durationMillis = durationMillis, easing = easing)

/**
 * Delayed tween constructor for staggered entrances (decisions 3+9+17).
 * Like [fadeTweenSpec], it takes the scheme so suppression collapses the
 * entrance (duration and delay) instead of leaving call sites to
 * hand-roll `if (reducedMotion) snap()` guards.
 */
fun <T> delayedTweenSpec(
    motionScheme: MotionScheme,
    durationMillis: Int,
    delayMillis: Int = 0,
    easing: Easing = FastOutSlowInEasing,
): TweenSpec<T> =
    if (motionScheme === ReducedMotionScheme) {
        tween(durationMillis = 0, delayMillis = 0, easing = easing)
    } else {
        tween(durationMillis = durationMillis, delayMillis = delayMillis, easing = easing)
    }

/**
 * Default content-size spring for no-clip container morphs (decisions
 * 3+11): the dial sets the settle character — calm no-bounce on
 * RESTRAINED, visible low-bounce on EXPRESSIVE, snap on INSTANT.
 */
fun contentSizeSpringSpec(level: MotionLevel): FiniteAnimationSpec<IntSize> = when (level) {
    MotionLevel.INSTANT -> snap()
    MotionLevel.RESTRAINED -> spring(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = Spring.StiffnessMediumLow,
    )
    MotionLevel.EXPRESSIVE -> spring(
        dampingRatio = Spring.DampingRatioLowBouncy,
        stiffness = Spring.StiffnessMediumLow,
    )
}

/**
 * Settings search-highlight pulse keyframes (2.5 s decay with the
 * historical waypoints) — the token-home constructor for the one
 * keyframed spec in the tree (decision 3).
 */
fun highlightPulseSpec(): FiniteAnimationSpec<Float> = keyframes {
    durationMillis = 2500
    1f at 0 using FastOutSlowInEasing
    0.65f at 600 using FastOutSlowInEasing
    0.9f at 1200 using FastOutSlowInEasing
    0.4f at 1800 using FastOutSlowInEasing
    0f at 2500
}

/**
 * Maps the shared entrance scalar to one item's local reveal progress
 * (ADR-0025 decision 9): RESTRAINED/INSTANT reveal synchronously; the
 * EXPRESSIVE dial remaps the same scalar with a capped per-index offset
 * ([DetailEntranceTokens]) so only the first batch staggers and later
 * items — composed after the scalar settles — render fully revealed.
 * TV reveals synchronously under every dial (decision 15: no stagger).
 * Pure; pinned by tests.
 */
fun detailStaggerProgress(
    progress: Float,
    itemIndex: Int,
    level: MotionLevel,
    stepFraction: Float = DetailEntranceTokens.STAGGER_STEP_FRACTION,
    isTv: Boolean = false,
): Float {
    if (isTv || level != MotionLevel.EXPRESSIVE) return progress
    val offset = (itemIndex.coerceAtLeast(0) * stepFraction)
        .coerceAtMost(DetailEntranceTokens.STAGGER_MAX_OFFSET_FRACTION)
    val span = 1f - DetailEntranceTokens.STAGGER_MAX_OFFSET_FRACTION
    return ((progress - offset) / span).coerceIn(0f, 1f)
}

/**
 * Entrance reveal driven by a shared progress scalar: alpha follows [progress]
 * and the element slides up from 1/[slideDivisor] of its own height.
 *
 * [progress] is a read lambda so the value is read inside the graphicsLayer
 * block (draw phase) — cells composed later during scroll just see the
 * settled `1f` and render immediately, with no per-element state, coroutine,
 * or extra recomposition. The progress itself comes from ONE `Animatable`
 * shared by the whole list/grid — see [rememberDetailEntrance]. On the
 * EXPRESSIVE dial the scalar is remapped per [itemIndex] through
 * [detailStaggerProgress] (capped stagger, first batch only); other
 * levels and TV reveal synchronously. Screen-level callers (one element wrapping
 * the whole list) pass no index and reveal as one.
 */
@Composable
fun Modifier.detailEntrance(
    progress: () -> Float,
    slideDivisor: Float = DetailEntranceTokens.SLIDE_DIVISOR,
    itemIndex: Int = 0,
    stepFraction: Float = DetailEntranceTokens.STAGGER_STEP_FRACTION,
): Modifier {
    val level = LocalThemeAppearance.current.motion.level
    val isTv = LocalTvMode.current
    return graphicsLayer {
        val value = detailStaggerProgress(progress(), itemIndex, level, stepFraction, isTv)
        alpha = value
        translationY = (1f - value) * size.height / slideDivisor
    }
}

/**
 * Creates and drives the ONE [Animatable] behind a screen-level
 * [Modifier.detailEntrance] reveal: starts at 0f and animates to 1f with the
 * default spatial spring once [start] is (or becomes) true, replacing the
 * per-cell `mutableStateOf + LaunchedEffect + AnimatedVisibility` triple
 * (per-cell state, coroutine, and animation node; two recompositions per
 * cell) with a single shared scalar. Call once per screen/list — not per
 * cell — and pass `{ it.value }` into [Modifier.detailEntrance].
 *
 * [start] gates the reveal on data arrival (e.g. only once the loaded state
 * is non-null); the default animates as soon as the call site composes, so
 * re-mounting the branch (empty -> non-empty) gets a fresh reveal.
 */
@Composable
fun rememberDetailEntrance(start: Boolean = true): Animatable<Float, AnimationVector1D> {
    val entrance = remember { Animatable(0f) }
    // Read the spec in composable scope — the effect lambda below is not
    // composable. TV tempers the entrance onto the fast spatial token.
    val spec = if (LocalTvMode.current) {
        MaterialTheme.motionScheme.fastSpatialSpec<Float>()
    } else {
        MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
    }
    LaunchedEffect(start, spec) {
        if (start) {
            // One scalar drives both alpha and translationY; the spatial spec
            // matches the original slide component (the fade rides along).
            entrance.animateTo(1f, spec)
        }
    }
    return entrance
}

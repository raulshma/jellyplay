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
 * RESTRAINED level scheme (ADR-0025 decision 18): the pre-dial shared
 * scheme character — NoBouncy spatial springs, 350/250/500 ms effects.
 * Eight of ten variant rows paint this; behavior is byte-identical to the
 * former default scheme.
 */
@Suppress("UNCHECKED_CAST")
internal val RestrainedMotionScheme: MotionScheme = object : MotionScheme {
    private val defaultSpatialSpec = spring<Any>(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = Spring.StiffnessMedium
    )

    private val fastSpatialSpec = spring<Any>(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = Spring.StiffnessHigh
    )

    private val slowSpatialSpec = spring<Any>(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = Spring.StiffnessMediumLow
    )

    private val defaultEffectsSpec = tween<Any>(
        durationMillis = 350,
        easing = FancyTransitionEasing
    )

    private val fastEffectsSpec = tween<Any>(
        durationMillis = 250,
        easing = FastInvokeEasing
    )

    private val slowEffectsSpec = tween<Any>(
        durationMillis = 500,
        easing = FancyTransitionEasing
    )

    override fun <T> defaultSpatialSpec(): FiniteAnimationSpec<T> =
        defaultSpatialSpec as FiniteAnimationSpec<T>

    override fun <T> fastSpatialSpec(): FiniteAnimationSpec<T> =
        fastSpatialSpec as FiniteAnimationSpec<T>

    override fun <T> slowSpatialSpec(): FiniteAnimationSpec<T> =
        slowSpatialSpec as FiniteAnimationSpec<T>

    override fun <T> defaultEffectsSpec(): FiniteAnimationSpec<T> =
        defaultEffectsSpec as FiniteAnimationSpec<T>

    override fun <T> fastEffectsSpec(): FiniteAnimationSpec<T> =
        fastEffectsSpec as FiniteAnimationSpec<T>

    override fun <T> slowEffectsSpec(): FiniteAnimationSpec<T> =
        slowEffectsSpec as FiniteAnimationSpec<T>
}

/**
 * EXPRESSIVE level scheme (ADR-0025 decisions 2+18): bounce-capable spatial
 * springs on the restrained stiffness ladder, and the design-system token
 * durations with emphasized easings on effects (the former
 * `DesignSystemMotionScheme` durations, folded in here).
 */
@Suppress("UNCHECKED_CAST")
internal val ExpressiveLevelMotionScheme: MotionScheme = object : MotionScheme {
    private val defaultSpatialSpec = spring<Any>(
        dampingRatio = Spring.DampingRatioLowBouncy,
        stiffness = Spring.StiffnessMedium
    )

    private val fastSpatialSpec = spring<Any>(
        dampingRatio = Spring.DampingRatioLowBouncy,
        stiffness = Spring.StiffnessHigh
    )

    private val slowSpatialSpec = spring<Any>(
        dampingRatio = Spring.DampingRatioLowBouncy,
        stiffness = Spring.StiffnessMediumLow
    )

    private val defaultEffectsSpec = tween<Any>(
        durationMillis = ExpressiveMotionTokens.SURFACE_ENTER_MILLIS,
        easing = ExpressiveEmphasizedEasing
    )

    private val fastEffectsSpec = tween<Any>(
        durationMillis = ExpressiveMotionTokens.STATE_CHANGE_MILLIS,
        easing = ExpressiveEmphasizedEasing
    )

    private val slowEffectsSpec = tween<Any>(
        durationMillis = ExpressiveMotionTokens.SURFACE_EXIT_MILLIS,
        easing = ExpressiveEmphasizedExitEasing
    )

    override fun <T> defaultSpatialSpec(): FiniteAnimationSpec<T> =
        defaultSpatialSpec as FiniteAnimationSpec<T>

    override fun <T> fastSpatialSpec(): FiniteAnimationSpec<T> =
        fastSpatialSpec as FiniteAnimationSpec<T>

    override fun <T> slowSpatialSpec(): FiniteAnimationSpec<T> =
        slowSpatialSpec as FiniteAnimationSpec<T>

    override fun <T> defaultEffectsSpec(): FiniteAnimationSpec<T> =
        defaultEffectsSpec as FiniteAnimationSpec<T>

    override fun <T> fastEffectsSpec(): FiniteAnimationSpec<T> =
        fastEffectsSpec as FiniteAnimationSpec<T>

    override fun <T> slowEffectsSpec(): FiniteAnimationSpec<T> =
        slowEffectsSpec as FiniteAnimationSpec<T>
}

@Suppress("UNCHECKED_CAST")
internal val ReducedMotionScheme: MotionScheme = object : MotionScheme {
    private val instantSpec = snap<Any>()

    override fun <T> defaultSpatialSpec(): FiniteAnimationSpec<T> =
        instantSpec as FiniteAnimationSpec<T>

    override fun <T> fastSpatialSpec(): FiniteAnimationSpec<T> =
        instantSpec as FiniteAnimationSpec<T>

    override fun <T> slowSpatialSpec(): FiniteAnimationSpec<T> =
        instantSpec as FiniteAnimationSpec<T>

    override fun <T> defaultEffectsSpec(): FiniteAnimationSpec<T> =
        tween<Any>(durationMillis = 0) as FiniteAnimationSpec<T>

    override fun <T> fastEffectsSpec(): FiniteAnimationSpec<T> =
        tween<Any>(durationMillis = 0) as FiniteAnimationSpec<T>

    override fun <T> slowEffectsSpec(): FiniteAnimationSpec<T> =
        tween<Any>(durationMillis = 0) as FiniteAnimationSpec<T>
}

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
fun sharedAxisSpec(level: MotionLevel): FiniteAnimationSpec<IntOffset> = when (level) {
    MotionLevel.INSTANT -> snap()
    MotionLevel.RESTRAINED -> tween(durationMillis = 300, easing = OverslideEasing)
    MotionLevel.EXPRESSIVE -> tween(durationMillis = 380, easing = ExpressiveEmphasizedEasing)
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

/**
 * Preference/caller-driven fade spec (ADR-0025 decision 3): the one
 * token-home constructor for sites whose duration is a value, not a
 * literal — a pause-fade preference, a countdown remainder. Zero (or
 * negative) durations snap.
 */
fun fadeTweenSpec(durationMillis: Int, easing: Easing): DurationBasedAnimationSpec<Float> =
    if (durationMillis <= 0) snap() else tween(durationMillis = durationMillis, easing = easing)

/** Infinite-loop spec constructor (decision 13): duration is a [LoopMotionTokens] value. */
fun loopTweenSpec(durationMillis: Int, easing: Easing): TweenSpec<Float> =
    tween(durationMillis = durationMillis, easing = easing)

/** Delayed tween constructor for staggered entrances (decisions 3+9). */
fun <T> delayedTweenSpec(
    durationMillis: Int,
    delayMillis: Int = 0,
    easing: Easing = FastOutSlowInEasing,
): TweenSpec<T> =
    tween(durationMillis = durationMillis, delayMillis = delayMillis, easing = easing)

/**
 * Default content-size spring for no-clip container morphs (decision 11)
 * when a caller passes no spec: the restrained character (no-bounce,
 * medium-low stiffness). Level-aware callers pass a scheme spec instead.
 */
fun contentSizeSpringSpec(): FiniteAnimationSpec<IntSize> = spring(
    dampingRatio = Spring.DampingRatioNoBouncy,
    stiffness = Spring.StiffnessMediumLow,
)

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
 * Entrance reveal driven by a shared progress scalar: alpha follows [progress]
 * and the element slides up from 1/[slideDivisor] of its own height.
 *
 * [progress] is a read lambda so the value is read inside the graphicsLayer
 * block (draw phase) — cells composed later during scroll just see the
 * settled `1f` and render immediately, with no per-element state, coroutine,
 * or extra recomposition. The progress itself comes from ONE `Animatable`
 * shared by the whole list/grid — see [rememberDetailEntrance].
 */
fun Modifier.detailEntrance(
    progress: () -> Float,
    slideDivisor: Float = 8f,
): Modifier = graphicsLayer {
    val value = progress()
    alpha = value
    translationY = (1f - value) * size.height / slideDivisor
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
    // composable.
    val spec = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
    LaunchedEffect(start) {
        if (start) {
            // One scalar drives both alpha and translationY; the spatial spec
            // matches the original slide component (the fade rides along).
            entrance.animateTo(1f, spec)
        }
    }
    return entrance
}

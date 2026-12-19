package com.raulshma.jellyplay.core.ui.animation

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.core.snap
import androidx.compose.animation.slideOutVertically
import androidx.compose.material3.MotionScheme
import com.raulshma.jellyplay.core.designsystem.theme.MotionLevel
import com.raulshma.jellyplay.core.designsystem.theme.NavTransitionTokens
import com.raulshma.jellyplay.core.designsystem.theme.modalSpringSpec
import com.raulshma.jellyplay.core.designsystem.theme.sharedAxisSpec

/**
 * Coarse classification of a destination route, used purely to pick a transition.
 * Derived from the [com.raulshma.jellyplay.core.ui.navigation.Route] classification
 * members (per-route metadata declared on each route) by
 * [com.raulshma.jellyplay.core.ui.navigation.toNavRouteClass].
 */
enum class NavRouteClass {
    AMBIENT,
    FULLSCREEN,
    MODAL,
    DETAIL,
    TOP_LEVEL_TAB,
    DEFAULT,
}

/** Which direction the navigation is flowing. */
enum class NavDirection {
    FORWARD,
    POP,
    PREDICTIVE_POP,
}

/**
 * The intended transition for a navigation event (ADR-0025 decision 4):
 * Google's canonical Material 3 vocabulary — emphasized shared-axis X for
 * hierarchical push/pop, fade-through for non-hierarchical destination
 * changes (tabs), vertical shared-axis for modals, plain fade for
 * immersive hosts, instant under suppression. Pure enum so the decision
 * logic ([NavTransitionPolicy.kind]) is unit-testable without constructing
 * Compose [EnterTransition]/[ExitTransition] objects or loading the Route
 * hierarchy; [kindToTransition] maps each kind to a concrete transition pair.
 */
enum class NavTransitionKind {
    /** Fade in/out — ambient & fullscreen (immersive, no spatial distraction). */
    FADE,
    /** Hierarchical push: emphasized shared-axis X enter, partial-axis exit. */
    SHARED_AXIS_PUSH,
    /** Hierarchical pop: reverse shared-axis X. */
    SHARED_AXIS_POP,
    /** Non-hierarchical change (tab switch): fade-through with a slight scale. */
    FADE_THROUGH,
    /** Modal push: vertical shared-axis slide up + fade. */
    MODAL_PUSH,
    /** Modal pop: vertical slide down + fade. */
    MODAL_POP,
    /** Reduced motion: instant, no animation. */
    INSTANT,
}

/**
 * All inputs the transition decision needs, with Compose/Route types already
 * flattened to plain enums/booleans. This keeps [NavTransitionPolicy] pure and
 * unit-testable.
 *
 * [isReducedMotion] is the CALLER'S fold of "transitions must be instant":
 * the reduced-motion posture (`ResolvedPerformanceConfig.reducedMotion` =
 * animation suppression OR the accessibility flag) OR the resolved
 * `navTransitionsInstant` override. The policy stays a pure consumer — the
 * config fold happens once at the read site (MainNavDisplay).
 *
 * [supportsPredictivePop] is false on TV and desktop (ADR-0025 decisions
 * 15–16: no predictive pop — remote back / Esc / Alt+Left commit): a
 * predictive-pop request then resolves as the committed POP transition.
 */
data class NavTransitionContext(
    val targetClass: NavRouteClass,
    val initialClass: NavRouteClass,
    val direction: NavDirection,
    val isReducedMotion: Boolean,
    val supportsPredictivePop: Boolean = true,
)

/** A resolved enter/exit pair for a NavDisplay transition spec. */
data class NavTransition(
    val enter: EnterTransition,
    val exit: ExitTransition,
)

/**
 * Maps navigation context to a [NavTransitionKind]. Pure — no Compose, no side
 * effects. The single decision function all three NavDisplay spec lambdas
 * funnel through, so reduce-motion and route classification are enforced in one
 * place.
 */
interface NavTransitionPolicy {
    fun kind(context: NavTransitionContext): NavTransitionKind
}

/**
 * The default (and currently only) policy. Shared by phone and TV since both
 * use the same [MainNavDisplay] (TV tempers durations in the mapper, ADR-0025
 * decision 15); desktop maps the same kinds in its rail scaffold (decision 16).
 */
object DefaultNavTransitionPolicy : NavTransitionPolicy {

    override fun kind(context: NavTransitionContext): NavTransitionKind {
        // The caller's instant-fold (reduced-motion posture OR the resolved
        // navTransitionsInstant override) flattens everything to instant,
        // regardless of route.
        if (context.isReducedMotion) return NavTransitionKind.INSTANT

        val target = context.targetClass
        val initial = context.initialClass

        // Ambient always fades — immersive, no spatial motion.
        if (target == NavRouteClass.AMBIENT || initial == NavRouteClass.AMBIENT) {
            return NavTransitionKind.FADE
        }

        // Fullscreen (player/onboarding/photo) always fades.
        if (target == NavRouteClass.FULLSCREEN) {
            return NavTransitionKind.FADE
        }

        // Surfaces without predictive pop (TV, desktop) treat a predictive
        // request as the committed pop — remote back / Esc / Alt+Left commit.
        val direction = if (context.direction == NavDirection.PREDICTIVE_POP && !context.supportsPredictivePop) {
            NavDirection.POP
        } else {
            context.direction
        }

        return when (direction) {
            NavDirection.FORWARD -> forwardKind(target, initial)
            NavDirection.POP -> popKind(target, initial)
            NavDirection.PREDICTIVE_POP -> predictivePopKind(target, initial)
        }
    }

    private fun forwardKind(target: NavRouteClass, initial: NavRouteClass): NavTransitionKind = when {
        target == NavRouteClass.MODAL -> NavTransitionKind.MODAL_PUSH
        // Tab switch: both endpoints are top-level tabs — a
        // non-hierarchical change, so fade-through (no spatial claim).
        target == NavRouteClass.TOP_LEVEL_TAB && initial == NavRouteClass.TOP_LEVEL_TAB ->
            NavTransitionKind.FADE_THROUGH
        // Detail and default pushes share the one canonical axis — the
        // bespoke per-class fractions are retired (ADR-0025 decision 4).
        else -> NavTransitionKind.SHARED_AXIS_PUSH
    }

    private fun popKind(target: NavRouteClass, initial: NavRouteClass): NavTransitionKind = when {
        // Popping away from a modal: modal slides down.
        initial == NavRouteClass.MODAL -> NavTransitionKind.MODAL_POP
        target == NavRouteClass.TOP_LEVEL_TAB && initial == NavRouteClass.TOP_LEVEL_TAB ->
            NavTransitionKind.FADE_THROUGH
        else -> NavTransitionKind.SHARED_AXIS_POP
    }

    /**
     * Predictive pop (ADR-0025 decision 5): hierarchical pops return the
     * spatial pop transform Nav3 scrubs by gesture progress; tab switches
     * return plain FADE — non-hierarchical hosts do not scrub, and the
     * fade-through scale must not become a finger-driven spatial claim.
     * (Ambient/fullscreen already flattened to FADE above.)
     */
    private fun predictivePopKind(target: NavRouteClass, initial: NavRouteClass): NavTransitionKind =
        if (target == NavRouteClass.TOP_LEVEL_TAB && initial == NavRouteClass.TOP_LEVEL_TAB) {
            NavTransitionKind.FADE
        } else {
            popKind(target, initial)
        }
}

// ---------------------------------------------------------------------------
// Canonical mapper (ADR-0025 decisions 3–5, 15–16).
//
// Specs resolve from the designsystem token home, parameterized by the
// dial [MotionLevel]: fades ride the scheme's effects slots, the X axis
// rides [sharedAxisSpec], the modal axis rides [modalSpringSpec].
// [temperFast] swaps both axes to the scheme's fast spatial slot and
// fades to the fast effects slot — the TV execution tempering (decision
// 15). Predictive pop returns the same shared-axis pop transform: Nav3
// scrubs the returned transform by gesture progress (its own default
// predictive spec ignores the progress Int the same way), so commit and
// cancel fall out of the platform mechanism (decision 5).
// ---------------------------------------------------------------------------

/**
 * Converts a [NavTransitionKind] to a concrete [NavTransition]. Thin and
 * deterministic — all decision logic lives in the policy. INSTANT snaps
 * unconditionally: the kind already means the caller's instant fold
 * fired (reduced posture OR the `navTransitionsInstant` override), and
 * the override leg does not reduce the scheme — routing INSTANT through
 * scheme specs would animate fades for override-only users.
 */
fun NavTransitionKind.toTransition(
    motionScheme: MotionScheme,
    level: MotionLevel,
    temperFast: Boolean = false,
): NavTransition {
    val enterFade = if (temperFast) {
        motionScheme.fastEffectsSpec<Float>()
    } else {
        motionScheme.defaultEffectsSpec<Float>()
    }
    val exitFade = motionScheme.fastEffectsSpec<Float>()
    val axisSpec = if (temperFast) {
        motionScheme.fastSpatialSpec()
    } else {
        sharedAxisSpec(level)
    }
    val modalSpec = if (temperFast) {
        motionScheme.fastSpatialSpec()
    } else {
        modalSpringSpec(level)
    }

    return when (this) {
        NavTransitionKind.INSTANT -> NavTransition(
            enter = fadeIn(snap()),
            exit = fadeOut(snap()),
        )
        NavTransitionKind.FADE -> NavTransition(
            enter = fadeIn(enterFade),
            exit = fadeOut(exitFade),
        )
        NavTransitionKind.FADE_THROUGH -> NavTransition(
            enter = fadeIn(enterFade) + scaleIn(
                initialScale = NavTransitionTokens.FADE_THROUGH_SCALE,
                animationSpec = enterFade,
            ),
            exit = fadeOut(exitFade) + scaleOut(
                targetScale = NavTransitionTokens.FADE_THROUGH_SCALE,
                animationSpec = exitFade,
            ),
        )
        NavTransitionKind.SHARED_AXIS_PUSH -> NavTransition(
            enter = fadeIn(enterFade) + slideInHorizontally(
                initialOffsetX = { it },
                animationSpec = axisSpec,
            ),
            exit = fadeOut(exitFade) + slideOutHorizontally(
                targetOffsetX = { -it / 3 },
                animationSpec = axisSpec,
            ),
        )
        NavTransitionKind.SHARED_AXIS_POP -> NavTransition(
            enter = fadeIn(enterFade) + slideInHorizontally(
                initialOffsetX = { -it / 3 },
                animationSpec = axisSpec,
            ),
            exit = fadeOut(exitFade) + slideOutHorizontally(
                targetOffsetX = { it },
                animationSpec = axisSpec,
            ),
        )
        NavTransitionKind.MODAL_PUSH -> NavTransition(
            enter = fadeIn(enterFade) + slideInVertically(
                initialOffsetY = { it / 3 },
                animationSpec = modalSpec,
            ),
            exit = fadeOut(exitFade),
        )
        NavTransitionKind.MODAL_POP -> NavTransition(
            enter = fadeIn(enterFade),
            exit = fadeOut(exitFade) + slideOutVertically(
                targetOffsetY = { it / 3 },
                animationSpec = modalSpec,
            ),
        )
    }
}

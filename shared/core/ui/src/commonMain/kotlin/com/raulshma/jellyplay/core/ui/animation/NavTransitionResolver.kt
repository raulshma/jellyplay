package com.raulshma.jellyplay.core.ui.animation

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.togetherWith
import androidx.compose.material3.MotionScheme
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.scene.Scene
import com.raulshma.jellyplay.core.designsystem.theme.MotionLevel
import com.raulshma.jellyplay.core.ui.navigation.Route
import com.raulshma.jellyplay.core.ui.navigation.toNavRouteClass

/**
 * The ONE [ContentTransform] resolver for every NavDisplay transition spec
 * (forward, pop and predictive pop differ only in [NavDirection]) — the
 * shared seam the phone/TV shell, the desktop shell and the signed-out
 * auth host all funnel through (ADR-0025 decisions 4, 5, 15–17).
 *
 * This replaces the three pasted per-host copies (app `MainNavDisplay`,
 * desktop `DesktopNavScaffold`, and the previously unwired
 * `SignedOutAuthHost`, which ran Nav3's library defaults — a second,
 * untokenized motion path). Per-shell differences arrive as plain inputs,
 * never as forked logic:
 *
 * - [temperFast] — TV tempers nav execution to the fast tokens
 *   (decision 15): the phone/TV shell passes its TV flag (true on TV),
 *   desktop passes false.
 * - [supportsPredictivePop] — false on TV and desktop (decisions 15–16:
 *   remote back / Esc commit, so a predictive request resolves as the
 *   committed pop); true on phone, where Nav3 scrubs the returned
 *   transform by gesture progress.
 * - [reducedMotion] — the caller's instant fold (suppression posture OR
 *   the `navTransitionsInstant` override; see [NavTransitionContext]).
 *
 * It only uses the passed values, so it is safe to call from the
 * non-composable spec lambdas — callers read the composable values once
 * in their composable body, exactly as the former per-host resolvers did.
 * No animation spec is constructed here: decision and specs come from
 * [DefaultNavTransitionPolicy] / [NavTransitionKind.toTransition], so the
 * MotionTokenRatchet's tokens-only rule holds by construction.
 */
fun AnimatedContentTransitionScope<Scene<NavKey>>.resolveNavTransition(
    motionScheme: MotionScheme,
    level: MotionLevel,
    temperFast: Boolean,
    reducedMotion: Boolean,
    supportsPredictivePop: Boolean,
    direction: NavDirection,
): ContentTransform {
    val targetRoute = targetState.entries.lastOrNull()?.contentKey as? Route
    val initialRoute = initialState.entries.lastOrNull()?.contentKey as? Route
    val context = NavTransitionContext(
        targetClass = targetRoute.toNavRouteClass,
        initialClass = initialRoute.toNavRouteClass,
        direction = direction,
        isReducedMotion = reducedMotion,
        supportsPredictivePop = supportsPredictivePop,
    )
    val kind = DefaultNavTransitionPolicy.kind(context)
    val transition = kind.toTransition(motionScheme, level, temperFast)
    return transition.enter togetherWith transition.exit
}

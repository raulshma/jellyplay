package com.raulshma.jellyplay.core.ui.animation

import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.unit.IntOffset
import com.raulshma.jellyplay.core.designsystem.theme.LocalThemeAppearance
import com.raulshma.jellyplay.core.designsystem.theme.MotionLevel
import com.raulshma.jellyplay.core.designsystem.theme.lazyPlacementSpec
import com.raulshma.jellyplay.core.ui.components.LocalReducedMotion
import com.raulshma.jellyplay.core.ui.tv.LocalTvMode

/**
 * The full suppression fold for target-gating code that cannot route
 * through the motion scheme (ADR-0025 decision 17 precedence): the
 * reduced posture (performance suppression OR reduce-motion) OR an
 * INSTANT appearance level. Scheme-reading sites get INSTANT free (the
 * theme paints the reduced scheme for INSTANT rows); hand-rolled target
 * values (press scales, loops) must read this fold or an INSTANT-row
 * user still gets an instant pop to the pressed endpoint.
 */
@Composable
@ReadOnlyComposable
fun isMotionSuppressed(): Boolean =
    LocalReducedMotion.current || LocalThemeAppearance.current.motion.level == MotionLevel.INSTANT

/**
 * The interaction-scale gate: the full suppression fold ([isMotionSuppressed])
 * OR TV (decision 15: no press scale on TV). Press, hover and card press
 * targets all read this one spelling, so the TV arm cannot drift from the
 * suppression arm — never a parallel `|| LocalTvMode.current` at a call site.
 * Focus feedback deliberately stays off it: decision 15 keeps scale/border/
 * glow focus feedback on TV, so focus scales gate on [isMotionSuppressed] alone.
 */
@Composable
@ReadOnlyComposable
fun isInteractionScaleSuppressed(): Boolean = isMotionSuppressed() || LocalTvMode.current

@Composable
fun performanceAwareScale(default: Float): Float {
    return if (isMotionSuppressed()) 1f else default
}

@Composable
fun performanceAwareStaggerDelay(defaultMs: Int): Int {
    return if (isMotionSuppressed()) 0 else defaultMs
}

/**
 * Placement spec for `LazyItemScope.animateItem` (ADR-0025 decisions 3+9):
 * delegates to the designsystem token, which resolves through the active
 * motion scheme — dial-shaped normally, snap under suppression. Hoist the
 * result into a local val inside the `items { }` lambda and pass it by
 * name to `animateItem(placementSpec = ...)` — unambiguous and
 * version-portable (a @Composable default arg is not reliably supported).
 */
@Composable
@ReadOnlyComposable
fun lazyItemPlacementSpec(): FiniteAnimationSpec<IntOffset> = lazyPlacementSpec()

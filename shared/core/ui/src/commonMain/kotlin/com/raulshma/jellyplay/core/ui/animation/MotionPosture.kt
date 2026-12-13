package com.raulshma.jellyplay.core.ui.animation

import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.unit.IntOffset
import com.raulshma.jellyplay.core.designsystem.theme.lazyPlacementSpec
import com.raulshma.jellyplay.core.ui.components.LocalReducedMotion

/**
 * True when motion should be reduced — either Performance Mode or Reduce Motion
 * is enabled. Prefer this over checking a single flag so both settings are honored.
 *
 * Animations that resolve their spec through `MaterialTheme.motionScheme.*` already
 * honor both flags (the theme switches to `ReducedMotionScheme` when either is on);
 * this is for code that cannot route through the scheme — primarily
 * `rememberInfiniteTransition`/`Animatable` loops and bespoke effects.
 */
@Composable
@ReadOnlyComposable
fun isReducedMotion(): Boolean = LocalReducedMotion.current

@Composable
fun performanceAwareScale(default: Float): Float {
    return if (LocalReducedMotion.current) 1f else default
}

@Composable
fun performanceAwareStaggerDelay(defaultMs: Int): Int {
    return if (LocalReducedMotion.current) 0 else defaultMs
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

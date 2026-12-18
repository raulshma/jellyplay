package com.raulshma.jellyplay.core.designsystem.theme

import androidx.compose.animation.core.CubicBezierEasing

val FancyTransitionEasing = CubicBezierEasing(0.4f, 0.0f, 0.2f, 1.0f)

val AlphaEasing = CubicBezierEasing(0.42f, 0.0f, 0.58f, 1.0f)

val PointToPointEasing = CubicBezierEasing(0.08f, 0.0f, 0.2f, 1.0f)

val FastInvokeEasing = CubicBezierEasing(0.4f, 0.0f, 0.6f, 1.0f)

val OverslideEasing = CubicBezierEasing(0.16f, 0.0f, 0.2f, 1.0f)

val RotationEasing = CubicBezierEasing(0.3f, 0.0f, 0.2f, 1.0f)

/**
 * macOS-dock overflow-menu curves (ADR-0025 decision 3 token home;
 * formerly declared in the app navigation components):
 * - Enter scale: subtle overshoot mimicking dock magnification.
 * - Enter slide: fluid deceleration.
 * - Exit: accelerated retreat minimizing back into the anchor icon.
 */
val MacOsDockScaleEnterEasing = CubicBezierEasing(0.34f, 1.35f, 0.64f, 1f)
val MacOsDockSlideEnterEasing = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)
val MacOsDockExitEasing = CubicBezierEasing(0.4f, 0f, 0.2f, 1f)

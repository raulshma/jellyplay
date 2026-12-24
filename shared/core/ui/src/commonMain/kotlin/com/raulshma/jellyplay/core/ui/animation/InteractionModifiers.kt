package com.raulshma.jellyplay.core.ui.animation

import com.raulshma.jellyplay.core.designsystem.theme.AnimationTokens

import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer

/**
 * Pure (non-composable) press-scale value. Unit-testable. Returns [defaultScale]
 * when pressed, 1f otherwise — or 1f always when [suppressed] is true.
 *
 * Suppression posture (settled): press scales FLATTEN under reduced motion,
 * performance mode, INSTANT rows and TV (decision 15: no press scale on TV) —
 * composable callers pass [isInteractionScaleSuppressed]. Under suppression
 * this returns 1f so the [Modifier.pressScale] [graphicsLayer] becomes a
 * visual no-op while still attached — micro-movement is exactly what the
 * posture opts out of. [pressScaleTarget] and `rememberCardChrome`'s press
 * arm share this contract; there is no per-card override.
 */
fun pressScaleValueForLogic(
    isPressed: Boolean,
    suppressed: Boolean,
    defaultScale: Float = AnimationTokens.CardPressScale,
): Float = when {
    suppressed -> 1f
    isPressed -> defaultScale
    else -> 1f
}

/**
 * Pure scale interpolation for a 0..1 press progress state, so custom tier-2
 * components that read press progress in draw phase get the same token-derived
 * scale contract as [Modifier.pressScale] without re-deriving the formula.
 */
fun pressScaleProgressValue(progress: Float, pressedScale: Float): Float =
    1f + (pressedScale - 1f) * progress.coerceIn(0f, 1f)

/**
 * Composable press-target fold: [pressScaleValueForLogic] gated on the
 * interaction-scale gate ([isInteractionScaleSuppressed] — the full
 * suppression fold OR TV, decisions 17/15). The one spelling every
 * hand-rolled `animateFloatAsState` press target uses, so an INSTANT-row
 * or TV user never gets an instant pop to the pressed scale.
 */
@Composable
fun pressScaleTarget(
    isPressed: Boolean,
    defaultScale: Float = AnimationTokens.CardPressScale,
): Float = pressScaleValueForLogic(
    isPressed = isPressed,
    suppressed = isInteractionScaleSuppressed(),
    defaultScale = defaultScale,
)

/**
 * The ONE press-feedback modifier: scale (optionally alpha dim) via
 * [graphicsLayer] (draw phase — no recomposition). Reads press state from
 * [interactionSource] — pass the SAME source the site's click/long-press uses,
 * never a new one. Animates through [MaterialTheme.motionScheme] so reduced
 * motion / performance mode flatten the transition via the theme's
 * [ReducedMotionScheme].
 *
 * Reduced-motion posture: the SCALE flattens to 1f (see
 * [pressScaleValueForLogic]) — the modifier stays attached, the [graphicsLayer]
 * simply resolving to scale 1f. A supplied [pressedAlpha] still dims while
 * pressed: an opacity change is not motion (matches the historical alpha arm).
 *
 * @param defaultScale pressed scale value — the settings/list-row idiom is
 *   0.97f; the card family uses [AnimationTokens.CardPressScale].
 * @param spec scale-transition spec. Defaults to the theme's default spatial
 *   spec; pass the site's historical `fastSpatialSpec()`/`fastEffectsSpec()` to
 *   keep its exact motion.
 * @param pressedAlpha pressed alpha dim (e.g. 0.7f) animated with the theme's
 *   fast effects spec, or null for no alpha arm.
 * @param suppressed gate for the scale arm; defaults to the interaction-scale
 *   gate (suppression fold OR TV) — the scale stays 1f while true.
 */
@Composable
fun Modifier.pressScale(
    interactionSource: InteractionSource,
    defaultScale: Float = AnimationTokens.CardPressScale,
    spec: AnimationSpec<Float> = MaterialTheme.motionScheme.defaultSpatialSpec(),
    pressedAlpha: Float? = null,
    suppressed: Boolean = isInteractionScaleSuppressed(),
): Modifier {
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale = pressScaleValueForLogic(
        isPressed = isPressed,
        suppressed = suppressed,
        defaultScale = defaultScale,
    )
    val animatedScale = animateFloatAsState(
        targetValue = scale,
        animationSpec = spec,
        label = "pressScale",
    )
    val animatedAlphaState = if (pressedAlpha != null) {
        animateFloatAsState(
            targetValue = if (isPressed) pressedAlpha else 1f,
            animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
            label = "pressScaleAlpha",
        )
    } else {
        null
    }
    return this.graphicsLayer {
        scaleX = animatedScale.value
        scaleY = animatedScale.value
        if (animatedAlphaState != null) this.alpha = animatedAlphaState.value
    }
}

/**
 * TV focus-feedback scale via [graphicsLayer]. Scales up to [focusScale] when
 * the element has focus — essential DPAD-navigation feedback. No-op when
 * [suppressed] is true (still attaches the [graphicsLayer] as a visual
 * no-op). Cheap to leave attached on phone where [isFocused] is never true.
 * Gates on [isMotionSuppressed] alone, not the interaction-scale gate: TV
 * keeps focus feedback (decision 15).
 */
@Composable
fun Modifier.focusScale(
    isFocused: Boolean,
    focusScale: Float = 1.05f,
    suppressed: Boolean = isMotionSuppressed(),
): Modifier {
    val target = if (suppressed) 1f else if (isFocused) focusScale else 1f
    val animatedScale = animateFloatAsState(
        targetValue = target,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "focusScale",
    )
    return this.graphicsLayer {
        scaleX = animatedScale.value
        scaleY = animatedScale.value
    }
}

/**
 * Animated 0..1 press progress for custom tier-2 components (music cards,
 * rows, chips) that cannot use the plain [pressScale] modifier because they
 * also drive shape morph, press tint or rotation. Full suppression
 * (reduced posture OR INSTANT level) and TV (decision 15: no press scale)
 * snap the target to 0, and the caller reads the returned state inside
 * `graphicsLayer`/`drawWithContent` — never in composition — so per-frame
 * ticks only invalidate draw.
 */
@Composable
fun rememberPressProgress(
    interactionSource: InteractionSource,
    animationSpec: AnimationSpec<Float> = MaterialTheme.motionScheme.fastSpatialSpec(),
    enabled: Boolean = true,
): State<Float> {
    val isPressed by interactionSource.collectIsPressedAsState()
    val suppressed = isInteractionScaleSuppressed()
    val target = if (enabled && isPressed && !suppressed) 1f else 0f
    return animateFloatAsState(
        targetValue = target,
        animationSpec = animationSpec,
        label = "pressProgress",
    )
}

/**
 * Desktop hover affordance: a small scale rise while the pointer hovers,
 * mirroring [pressScale]'s feedback for mouse-first surfaces. Hover
 * interactions never fire on touch, so the scale stays at 1f on touch devices.
 * Flattens to 1f under motion suppression and on TV
 * ([isInteractionScaleSuppressed]).
 */
@Composable
fun rememberHoverScale(
    interactionSource: InteractionSource,
    hoverScale: Float = AnimationTokens.HoverScale,
    suppressed: Boolean = isInteractionScaleSuppressed(),
): State<Float> {
    val isHovered by interactionSource.collectIsHoveredAsState()
    val target = if (suppressed) 1f else if (isHovered) hoverScale else 1f
    return animateFloatAsState(
        targetValue = target,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "hoverScale",
    )
}

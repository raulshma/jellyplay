package com.raulshma.jellyplay.feature.player.video.components

import com.raulshma.jellyplay.core.designsystem.theme.loopTweenSpec

import com.raulshma.jellyplay.core.designsystem.theme.LoopMotionTokens

import com.raulshma.jellyplay.feature.player.video.generated.resources.Res
import com.raulshma.jellyplay.feature.player.video.generated.resources.a11y_brightness_decrease
import com.raulshma.jellyplay.feature.player.video.generated.resources.a11y_brightness_increase
import com.raulshma.jellyplay.feature.player.video.generated.resources.a11y_gesture_controls
import com.raulshma.jellyplay.feature.player.video.generated.resources.a11y_volume_decrease
import com.raulshma.jellyplay.feature.player.video.generated.resources.a11y_volume_increase





import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateFloat
import com.raulshma.jellyplay.core.designsystem.theme.playerOnScrim
import com.raulshma.jellyplay.core.designsystem.theme.ShapeCache
import com.raulshma.jellyplay.core.ui.components.LocalReducedMotion
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.raulshma.jellyplay.core.model.PlayerSwipeSensitivity
import com.raulshma.jellyplay.core.model.monotonicNowMillis
import com.raulshma.jellyplay.core.ui.tv.components.DpadSeekState
import kotlinx.coroutines.flow.StateFlow
import org.jetbrains.compose.resources.stringResource
import kotlin.math.abs
import kotlin.math.pow
import com.composables.icons.tabler.Tabler
import com.composables.icons.tabler.outline.*
import com.raulshma.jellyplay.core.model.GestureIndicatorSide
import com.raulshma.jellyplay.core.model.PlayerAction
import com.raulshma.jellyplay.core.model.SwipeEdge
import com.raulshma.jellyplay.core.model.SwipeSide
import com.raulshma.jellyplay.feature.player.video.playerSystemGestureTopInsetPx

private fun brightnessIcon(value: Float) = when {
    value <= 0f -> Tabler.Outline.BrightnessDown
    value < 0.3f -> Tabler.Outline.BrightnessHalf
    else -> Tabler.Outline.BrightnessUp
}

private fun volumeIcon(value: Float) = when {
    value <= 0f -> Tabler.Outline.VolumeOff
    else -> Tabler.Outline.Volume
}

/**
 * The brightness/volume swipe sensitivity curve: the drag's normalized travel
 * mapped through a power curve whose exponent the [PlayerSwipeSensitivity]
 * pref picks — RELAXED → 1.0 (linear, slower), DEFAULT → 0.8 (the long-standing
 * value), SENSITIVE → 0.6 (faster). Pure so the mapping stays testable.
 */
internal fun applySensitivityCurve(rawDelta: Float, exponent: Float): Float {
    val sign = if (rawDelta >= 0) 1f else -1f
    val magnitude = abs(rawDelta)
    val curved = (magnitude / 0.5f).pow(exponent) * 0.5f
    return sign * curved.coerceIn(0f, 0.5f)
}

/** The [PlayerSwipeSensitivity] → curve-exponent fold (the pref's storage is the enum NAME). */
internal fun swipeSensitivityExponent(sensitivity: PlayerSwipeSensitivity): Float = when (sensitivity) {
    PlayerSwipeSensitivity.RELAXED -> 1.0f
    PlayerSwipeSensitivity.DEFAULT -> 0.8f
    PlayerSwipeSensitivity.SENSITIVE -> 0.6f
}

// a11y step magnitude for the brightness/volume custom actions. Brightness and
// volume are both normalized 0f..1f, and the drag handler feeds the curved delta
// straight to the gesture callbacks; a fixed ~10% step matches a moderate drag
// and gives TalkBack/Switch Access users a predictable increment per invocation.
// Shared with the rebound BRIGHTNESS_UP/DOWN / VOLUME arms in the screen's
// executor so a discrete step and one a11y invocation move the same distance.
internal const val A11Y_STEP_DELTA = 0.1f

/**
 * The overlay's five swipe-arm switches, pre-ANDed with the screen lock by
 * the caller ([PlayerInputGates] arms × `!isScreenLocked`). One immutable
 * bundle so the composable's signature and the drag `pointerInput` key
 * stay one value instead of five loose booleans.
 */
internal data class GestureSwipeGates(
    val brightnessSwipe: Boolean,
    val volumeSwipe: Boolean,
    val seekSwipe: Boolean,
    val edgeSwipeLeft: Boolean,
    val edgeSwipeRight: Boolean,
) {
    /** Any arm on — the drag `pointerInput` attaches when this holds. */
    val anyOn: Boolean
        get() = brightnessSwipe || volumeSwipe || seekSwipe || edgeSwipeLeft || edgeSwipeRight
}

@Composable
internal fun GestureOverlay(
    seekState: DpadSeekState,
    brightnessFlow: StateFlow<Float>,
    volumeFlow: StateFlow<Float>,
    indicatorSide: GestureIndicatorSide = GestureIndicatorSide.OPPOSITE,
    /**
     * Per-arm swipe gates (the input mapping resolved; per-arm split),
     * pre-ANDed with the screen lock — one immutable bundle key instead of
     * five loose booleans.
     */
    gates: GestureSwipeGates,
    swipeSeekMaxMs: Long,
    /** The brightness/volume swipe-curve sensitivity (the curve-exponent pref). */
    swipeSensitivity: PlayerSwipeSensitivity = PlayerSwipeSensitivity.DEFAULT,
    showControls: Boolean,
    onSeekGesture: (Long) -> Unit,
    onBrightnessGesture: (Float) -> Unit,
    onVolumeGesture: (Float) -> Unit,
    onClearOverlays: () -> Unit,
    /** Edge-swipe decision, carrying the edge so the caller resolves THAT row's binding. */
    onEdgeSwipe: (SwipeEdge) -> Unit,
    /**
     * Vertical-swipe decision, carrying the SIDE so the caller resolves THAT
     * half's binding — the side→action pairing is config, not fixed (the
     * sides are swappable in the persisted input map). Null = the half is
     * unbound/disabled/NONE and stays inert.
     */
    resolveVerticalAction: (SwipeSide) -> PlayerAction?,
    onHapticPulse: () -> Unit = {},
    overlayDismissDelayMs: Long = 800L,
    onStartGesture: () -> Unit = {},
    onCancelOverlays: () -> Unit = {},
) {
    val currentOnSeekGesture by rememberUpdatedState(onSeekGesture)
    val currentOnBrightnessGesture by rememberUpdatedState(onBrightnessGesture)
    val currentOnVolumeGesture by rememberUpdatedState(onVolumeGesture)
    val currentOnClearOverlays by rememberUpdatedState(onClearOverlays)
    val currentOnEdgeSwipe by rememberUpdatedState(onEdgeSwipe)
    val currentResolveVerticalAction by rememberUpdatedState(resolveVerticalAction)
    val currentOnHapticPulse by rememberUpdatedState(onHapticPulse)
    val currentOnStartGesture by rememberUpdatedState(onStartGesture)
    val currentOnCancelOverlays by rememberUpdatedState(onCancelOverlays)

    // The overlay's streams (brightness/volume bars, D-pad seek indicator) are
    // collected/read here, at their only consumer, so per-pointer-change-frame
    // drag and key-repeat updates recompose the overlay alone instead of the
    // player screen scope that hosts the engine surface.
    val brightnessValue by brightnessFlow.collectAsStateWithLifecycle()
    val volumeValue by volumeFlow.collectAsStateWithLifecycle()

    // Bound-haptic checks below must see the live values, but adding them as
    // pointerInput keys would restart the handler mid-gesture — read through
    // remembered state like the callbacks, same pattern.
    val currentVolumeValue by rememberUpdatedState(volumeValue)
    val currentBrightnessValue by rememberUpdatedState(brightnessValue)
    // The swipe curve's exponent: the pref read resolves per recomposition,
    // but the pointerInput block below freezes its captures — the live-read
    // delegate (the callbacks' pattern) keeps a mid-session pref flip
    // applying to the NEXT drag.
    val currentSensitivityExponent by rememberUpdatedState(swipeSensitivityExponent(swipeSensitivity))


    // Resolved eagerly: the semantics {} block below is not a composable
    // context, so stringResource cannot be called inside it (KMP move note:
    // was context.getString in the semantics lambda).
    val a11yGestureControlsLabel = stringResource(Res.string.a11y_gesture_controls)
    val a11yBrightnessIncreaseLabel = stringResource(Res.string.a11y_brightness_increase)
    val a11yBrightnessDecreaseLabel = stringResource(Res.string.a11y_brightness_decrease)
    val a11yVolumeIncreaseLabel = stringResource(Res.string.a11y_volume_increase)
    val a11yVolumeDecreaseLabel = stringResource(Res.string.a11y_volume_decrease)
    val edgeThresholdPx = with(LocalDensity.current) { 40.dp.toPx() }
    val deadZonePx = with(LocalDensity.current) { 30.dp.toPx() }
    val topSystemGestureInsetPx = playerSystemGestureTopInsetPx()

    var lastBrightnessBoundHaptic by remember { mutableLongStateOf(0L) }
    var lastVolumeBoundHaptic by remember { mutableLongStateOf(0L) }
    val hapticMinInterval = 300L

    Box(
        modifier = Modifier
            .fillMaxSize()
            // a11y + drag surface gate per arm now: the semantics attach when
            // EITHER vertical arm is on (the custom actions individually),
            // the drag detector when ANY arm is on — with an arm disabled its
            // callbacks never fire and its half of the surface stays inert.
            .then(
                if (gates.brightnessSwipe || gates.volumeSwipe) {
                    Modifier
                        // a11y: the vertical-drag gesture surface previously
                        // carried no semantics, so TalkBack/Switch Access
                        // users could not adjust brightness (left half) or
                        // volume (right half). Two adjustable values share one
                        // surface, so setProgress alone is ambiguous — expose
                        // four custom actions (increase/decrease per value)
                        // that drive the same gesture callbacks the drag uses.
                        // Each action applies a fixed ~10% step
                        // (A11Y_STEP_DELTA). The pointerInput gesture handling
                        // below is left intact; semantics are additive.
                        .semantics {
                            contentDescription = a11yGestureControlsLabel
                            customActions = buildList {
                                if (gates.brightnessSwipe) {
                                    add(
                                        CustomAccessibilityAction(
                                            label = a11yBrightnessIncreaseLabel,
                                        ) {
                                            currentOnBrightnessGesture(A11Y_STEP_DELTA); true
                                        },
                                    )
                                    add(
                                        CustomAccessibilityAction(
                                            label = a11yBrightnessDecreaseLabel,
                                        ) {
                                            currentOnBrightnessGesture(-A11Y_STEP_DELTA); true
                                        },
                                    )
                                }
                                if (gates.volumeSwipe) {
                                    add(
                                        CustomAccessibilityAction(
                                            label = a11yVolumeIncreaseLabel,
                                        ) {
                                            currentOnVolumeGesture(A11Y_STEP_DELTA); true
                                        },
                                    )
                                    add(
                                        CustomAccessibilityAction(
                                            label = a11yVolumeDecreaseLabel,
                                        ) {
                                            currentOnVolumeGesture(-A11Y_STEP_DELTA); true
                                        },
                                    )
                                }
                            }
                        }
                } else Modifier
            )
            .then(
                if (gates.anyOn) {
                    Modifier.pointerInput(
                        gates,
                        swipeSeekMaxMs,
                        showControls,
                        edgeThresholdPx,
                        deadZonePx,
                        topSystemGestureInsetPx,
                    ) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            // Decide from the initial down, before any callbacks.
                            // awaitEachGesture waits for release without consuming
                            // the stream, even after the finger leaves this band.
                            if (down.type == PointerType.Touch && down.position.y < topSystemGestureInsetPx) {
                                return@awaitEachGesture
                            }
                            val startX = down.position.x
                            val startY = down.position.y
                            var decided = false
                            var isHorizontal = false
                            var isEdgeSwipeGesture = false
                            var edgeSide = SwipeEdge.LEFT
                            var edgeSwipeConsumed = false
                            var prevBrightnessBoundHapticTime = 0L
                            var prevVolumeBoundHapticTime = 0L
                            var wasMultiTouchCancelled = false
                            currentOnStartGesture()
                            do {
                                val event = awaitPointerEvent()
                                // A second finger means the user is pinching to
                                // zoom/reframe the video surface. Abort this
                                // single-finger gesture (seek/brightness/volume)
                                // so it doesn't fight the pinch detector, and leave
                                // the changes unconsumed so the surface's pinch
                                // handler can take over.
                                if (event.changes.count { it.pressed } >= 2) {
                                    wasMultiTouchCancelled = true
                                    break
                                }
                                val change = event.changes.firstOrNull() ?: break
                                if (!change.pressed) break
                                val totalDx = change.position.x - startX
                                val totalDy = change.position.y - startY
                                if (!decided && (abs(totalDx) > deadZonePx || abs(totalDy) > deadZonePx)) {
                                    decided = true
                                    isHorizontal = abs(totalDx) > abs(totalDy)
                                    val startEdge =
                                        startX < edgeThresholdPx || startX > size.width - edgeThresholdPx
                                    // A disabled edge row demotes the gesture to an
                                    // ordinary swipe on that side (seek if the seek
                                    // arm is on) — the edge band stops being special
                                    // exactly when the user unbinds it.
                                    isEdgeSwipeGesture = isHorizontal && startEdge &&
                                        (if (startX < size.width / 2f) gates.edgeSwipeLeft else gates.edgeSwipeRight)
                                    edgeSide = if (startX < size.width / 2f) SwipeEdge.LEFT else SwipeEdge.RIGHT
                                }
                                if (decided) {
                                    var acted = false
                                    if (isEdgeSwipeGesture) {
                                        if (!edgeSwipeConsumed) {
                                            edgeSwipeConsumed = true
                                            currentOnEdgeSwipe(edgeSide)
                                            acted = true
                                        }
                                    } else if (isHorizontal) {
                                        if (gates.seekSwipe) {
                                            val seekDeltaMs = ((totalDx / size.width) * swipeSeekMaxMs).toLong()
                                            currentOnSeekGesture(seekDeltaMs)
                                            acted = true
                                        }
                                    } else {
                                        val halfWidth = size.width / 2f
                                        val dy = change.position.y - change.previousPosition.y
                                        val rawDelta = -(dy / size.height) * 0.5f
                                        val delta = applySensitivityCurve(rawDelta, currentSensitivityExponent)
                                        // Monotonic clock — avoids the wall-clock syscall of
                                        // System.currentTimeMillis() per move event and is immune
                                        // to wall-clock jumps. Gesture timing is duration-based
                                        // (hapticMinInterval), so this is strictly more correct.
                                        val now = monotonicNowMillis()
                                        // The half routes through its CONFIGURED action, not a
                                        // fixed pairing — a swapped map (left = volume) fires
                                        // the volume arm from the left half, and a disabled or
                                        // rebound-to-discrete row leaves its half inert.
                                        when (
                                            currentResolveVerticalAction(
                                                if (change.position.x > halfWidth) SwipeSide.RIGHT else SwipeSide.LEFT,
                                            )
                                        ) {
                                            PlayerAction.SWIPE_VOLUME -> {
                                                currentOnVolumeGesture(delta)
                                                if ((currentVolumeValue <= 0f && delta < 0f) || (currentVolumeValue >= 1f && delta > 0f)) {
                                                    if (now - prevVolumeBoundHapticTime > hapticMinInterval) {
                                                        prevVolumeBoundHapticTime = now
                                                        currentOnHapticPulse()
                                                    }
                                                }
                                                acted = true
                                            }
                                            PlayerAction.SWIPE_BRIGHTNESS -> {
                                                currentOnBrightnessGesture(delta)
                                                if ((currentBrightnessValue <= 0f && delta < 0f) || (currentBrightnessValue >= 1f && delta > 0f)) {
                                                    if (now - prevBrightnessBoundHapticTime > hapticMinInterval) {
                                                        prevBrightnessBoundHapticTime = now
                                                        currentOnHapticPulse()
                                                    }
                                                }
                                                acted = true
                                            }
                                            else -> {}
                                        }
                                    }
                                    // Consume only when an arm actually acted: a
                                    // gesture on a fully-unbound direction stays
                                    // unconsumed (nothing above it wants drags on
                                    // the video surface, but an unbound swipe must
                                    // not suppress future detectors either).
                                    if (acted) change.consume()
                                }
                            } while (true)
                            if (wasMultiTouchCancelled) {
                                currentOnCancelOverlays()
                            } else {
                                currentOnClearOverlays()
                            }
                        }
                    }
                } else Modifier
            ),
    ) {
        if (seekState.direction != 0 && seekState.offsetMs > 0) {
            val isLeft = seekState.direction < 0
            SeekCircleOverlay(
                isLeft = isLeft,
                seekOffsetMs = seekState.offsetMs,
                modifier = Modifier.fillMaxSize(),
            )
        }

        // The bars are VALUE-keyed (brightness vs volume — whichever side the
        // persisted mapping binds them to); each renders on the opposite side
        // of the screen (default) or the same side as its gesture. OPPOSITE is
        // the default so the bar doesn't sit under the user's dragging thumb.
        val opposite = indicatorSide == GestureIndicatorSide.OPPOSITE
        val brightnessAlignment =
            if (opposite) Alignment.CenterEnd else Alignment.CenterStart
        val volumeAlignment =
            if (opposite) Alignment.CenterStart else Alignment.CenterEnd

        if (brightnessValue >= 0f) {
            EdgeBarOverlay(
                value = brightnessValue,
                icon = brightnessIcon(brightnessValue),
                label = "${(brightnessValue * 100).toInt()}%",
                isAtBound = brightnessValue <= 0.01f || brightnessValue >= 0.99f,
                modifier = Modifier
                    .align(brightnessAlignment)
                    .then(
                        if (opposite) Modifier.padding(end = 24.dp)
                        else Modifier.padding(start = 24.dp)
                    ),
            )
        }

        if (volumeValue >= 0f) {
            EdgeBarOverlay(
                value = volumeValue,
                icon = volumeIcon(volumeValue),
                label = "${(volumeValue * 100).toInt()}%",
                isAtBound = volumeValue <= 0.01f || volumeValue >= 0.99f,
                modifier = Modifier
                    .align(volumeAlignment)
                    .then(
                        if (opposite) Modifier.padding(start = 24.dp)
                        else Modifier.padding(end = 24.dp)
                    ),
            )
        }
    }
}

@Composable
private fun SeekCircleOverlay(
    isLeft: Boolean,
    seekOffsetMs: Long,
    modifier: Modifier = Modifier,
) {
    val primaryColor = MaterialTheme.colorScheme.primary
    val reducedMotion = LocalReducedMotion.current

    // Seek-scrub ripple. Only visible mid-gesture, but still spins a redraw
    // coroutine. Freeze at a single ring in performance/reduced-motion mode.
    // The animated value is read INSIDE the draw phase below (a State read
    // there invalidates only the draw, not composition), so the overlay stops
    // recomposing at display frame rate for the whole gesture.
    val rippleState = if (!reducedMotion) {
        rememberInfiniteTransition(label = "seek_ripple").animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = loopTweenSpec(LoopMotionTokens.SEEK_RIPPLE_MILLIS, FastOutSlowInEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "seek_ripple_progress",
        )
    } else {
        null
    }

    AnimatedVisibility(
        visible = true,
        enter = playerGestureFeedbackEnter(),
        exit = playerGestureFeedbackExit(),
        modifier = modifier,
    ) {
        Box(
            modifier = Modifier.fillMaxSize(),
        ) {
            Box(
                modifier = Modifier
                    .align(if (isLeft) Alignment.CenterStart else Alignment.CenterEnd)
                    .padding(horizontal = 48.dp)
                    .drawBehind {
                        val rippleAnim = rippleState?.value ?: 0.5f
                        val center = Offset(size.width / 2f, size.height / 2f)
                        val maxRadius = size.minDimension * 0.9f
                        for (i in 0..2) {
                            val phase = (rippleAnim + i * 0.33f) % 1f
                            val radius = maxRadius * phase
                            val alpha = (1f - phase) * 0.35f
                            if (radius > 0f && alpha > 0f) {
                                drawCircle(
                                    color = primaryColor.copy(alpha = alpha),
                                    radius = radius,
                                    center = center,
                                )
                            }
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    if (isLeft) {
                        Icon(
                            imageVector = Tabler.Outline.PlayerTrackPrev,
                            contentDescription = null,
                            tint = primaryColor,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "-${seekOffsetMs / 1000}s",
                            color = playerOnScrim(),
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    } else {
                        Text(
                            text = "+${seekOffsetMs / 1000}s",
                            color = playerOnScrim(),
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Icon(
                            imageVector = Tabler.Outline.PlayerTrackNext,
                            contentDescription = null,
                            tint = primaryColor,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun EdgeBarOverlay(
    value: Float,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    isAtBound: Boolean,
    modifier: Modifier = Modifier,
) {
    val boundGlowAlpha = remember { Animatable(0f) }
    val glowSpec = MaterialTheme.motionScheme.fastEffectsSpec<Float>()

    LaunchedEffect(isAtBound) {
        if (isAtBound) {
            boundGlowAlpha.animateTo(
                targetValue = 1f,
                animationSpec = glowSpec,
            )
        } else {
            boundGlowAlpha.snapTo(0f)
        }
    }

    val primaryColor = MaterialTheme.colorScheme.primary
    // The glow Animatable's value is read INSIDE the two drawBehind blocks
    // below (a State read there invalidates only the draw, not composition),
    // so the glow fade no longer recomposes the overlay per animation frame.
    // The > 0.01f gate moved in with it — identical visuals, zero composition
    // reads.

    // Fill wash rebuilt only when the theme primary colour changes (the
    // remembered-fadeBrush pattern); this overlay recomposes per pointer-move
    // frame during an edge drag.
    val fillBrush = remember(primaryColor) {
        Brush.verticalGradient(
            colors = listOf(
                primaryColor,
                primaryColor.copy(alpha = 0.7f),
            )
        )
    }

    AnimatedVisibility(
        visible = true,
        enter = playerEdgeBarEnter(),
        exit = playerEdgeBarExit(),
        modifier = modifier,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(playerOnScrim().copy(alpha = 0.1f))
                    .drawBehind {
                        val glowAlpha = boundGlowAlpha.value
                        if (glowAlpha > 0.01f) {
                            drawCircle(
                                color = primaryColor.copy(alpha = glowAlpha * 0.4f),
                                radius = size.minDimension * 0.8f,
                                center = Offset(size.width / 2f, size.height / 2f),
                            )
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    icon,
                    contentDescription = null,
                    tint = if (isAtBound) primaryColor else playerOnScrim(),
                    modifier = Modifier.size(18.dp),
                )
            }
            Box(
                modifier = Modifier
                    .width(5.dp)
                    .height(160.dp)
                    .clip(ShapeCache.smoothPill)
                    .background(playerOnScrim().copy(alpha = 0.15f))
                    .drawBehind {
                        val glowAlpha = boundGlowAlpha.value
                        if (glowAlpha > 0.01f) {
                            drawRoundRect(
                                color = primaryColor.copy(alpha = glowAlpha * 0.4f),
                                cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.minDimension / 2f),
                            )
                        }
                    },
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .fillMaxHeight(value)
                        .clip(ShapeCache.smoothPill)
                        .background(fillBrush)
                        .align(Alignment.BottomCenter),
                )
            }
            Text(
                label,
                color = if (isAtBound) primaryColor else playerOnScrim(),
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = if (isAtBound) FontWeight.Bold else FontWeight.Medium,
                    fontFamily = FontFamily.Monospace,
                ),
            )
        }
    }
}

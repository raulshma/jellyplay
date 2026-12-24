package com.raulshma.jellyplay.feature.player.video.components

import com.raulshma.jellyplay.core.designsystem.theme.PlayerOverlayTokens
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable

/**
 * Motion specs used only inside :feature:player:video (skip buttons, gesture
 * feedback pill, edge bars). The shared top/bottom/play-button specs live in
 * core:ui/player/PlayerMotion.kt.
 */
@Composable
fun playerSkipButtonEnter() = fadeIn(MaterialTheme.motionScheme.fastEffectsSpec()) + scaleIn(
    animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
    initialScale = PlayerOverlayTokens.SKIP_BUTTON_SCALE,
)

@Composable
fun playerSkipButtonExit() = fadeOut(MaterialTheme.motionScheme.fastEffectsSpec()) + scaleOut(
    animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
    targetScale = PlayerOverlayTokens.SKIP_BUTTON_SCALE,
)

@Composable
fun playerGestureFeedbackEnter() = fadeIn(MaterialTheme.motionScheme.fastEffectsSpec()) + scaleIn(
    // Decision 12 (tempered zone): gesture feedback tracks the pointer and
    // must never bounce on the EXPRESSIVE dial — effects tween, not spatial.
    animationSpec = MaterialTheme.motionScheme.fastEffectsSpec<Float>(),
    initialScale = PlayerOverlayTokens.GESTURE_FEEDBACK_ENTER_SCALE,
)

@Composable
fun playerGestureFeedbackExit() = fadeOut(MaterialTheme.motionScheme.fastEffectsSpec()) + scaleOut(
    animationSpec = MaterialTheme.motionScheme.fastEffectsSpec<Float>(),
    targetScale = PlayerOverlayTokens.GESTURE_FEEDBACK_EXIT_SCALE,
)

@Composable
fun playerEdgeBarEnter() = fadeIn(MaterialTheme.motionScheme.fastEffectsSpec()) + scaleIn(
    animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
    initialScale = PlayerOverlayTokens.EDGE_BAR_SCALE,
)

@Composable
fun playerEdgeBarExit() = fadeOut(MaterialTheme.motionScheme.fastEffectsSpec())

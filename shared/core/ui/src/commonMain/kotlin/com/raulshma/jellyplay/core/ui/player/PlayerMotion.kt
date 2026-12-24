package com.raulshma.jellyplay.core.ui.player

import com.raulshma.jellyplay.core.designsystem.theme.PlayerOverlayTokens
import com.raulshma.jellyplay.core.designsystem.theme.playerPressSpec
import com.raulshma.jellyplay.core.designsystem.theme.playerSettleSpec
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.snap
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.Dp

/**
 * Motion specs for player chrome (top bar slide-in, bottom bar slide-in,
 * center play button scale-in, button press, seek bar tweens). Chrome
 * spatial legs ride the designsystem `playerSettleSpec` token
 * (ADR-0025 video-player amendment P3); exits stay on fast scheme slots.
 * Promoted from :feature:player:video so :feature:player:live reuses them.
 *
 * The chrome-transition pair carries an [animated] flag (default true) so the
 * caller can turn the overlay animations off without a pref read seam here —
 * core:ui stays a pure parameter function of the flag (the player passes its
 * pref down). Off, the fade/slide/scale legs snap instead of tweening: the
 * composable surfaces still appear/disappear on the same edges, instantly.
 */
@Composable
fun playerTopControlsEnter(animated: Boolean = true) = fadeIn(
    if (animated) MaterialTheme.motionScheme.defaultEffectsSpec() else snap(),
) + slideInVertically(
    if (animated) playerSettleSpec() else snap(),
) { -it }

@Composable
fun playerTopControlsExit(animated: Boolean = true) = fadeOut(
    if (animated) MaterialTheme.motionScheme.fastEffectsSpec() else snap(),
) + slideOutVertically(
    if (animated) MaterialTheme.motionScheme.fastSpatialSpec() else snap(),
) { -it }

@Composable
fun playerPlayButtonEnter(animated: Boolean = true) = fadeIn(
    if (animated) MaterialTheme.motionScheme.fastEffectsSpec() else snap(),
) + scaleIn(
    animationSpec = if (animated) playerSettleSpec() else snap(),
    initialScale = PlayerOverlayTokens.PLAY_BUTTON_SCALE,
)

@Composable
fun playerPlayButtonExit(animated: Boolean = true) = fadeOut(
    if (animated) MaterialTheme.motionScheme.fastEffectsSpec() else snap(),
) + scaleOut(
    animationSpec = if (animated) MaterialTheme.motionScheme.fastSpatialSpec() else snap(),
    targetScale = PlayerOverlayTokens.PLAY_BUTTON_SCALE,
)

@Composable
fun playerBottomControlsEnter(animated: Boolean = true) = fadeIn(
    if (animated) MaterialTheme.motionScheme.defaultEffectsSpec() else snap(),
) + slideInVertically(
    if (animated) playerSettleSpec() else snap(),
) { it }

@Composable
fun playerBottomControlsExit(animated: Boolean = true) = fadeOut(
    if (animated) MaterialTheme.motionScheme.fastEffectsSpec() else snap(),
) + slideOutVertically(
    if (animated) MaterialTheme.motionScheme.fastSpatialSpec() else snap(),
) { it }

/**
 * Transport press feedback (ADR-0025 video-player amendment P2/P5):
 * rides the fast-effects [playerPressSpec] token at every level —
 * never the bouncy spatial springs — so a press settles without
 * overshoot under the EXPRESSIVE level too.
 */
@Composable
fun playerButtonPressSpec(): AnimationSpec<Float> =
    playerPressSpec()

/**
 * Tempered zone (ADR-0025 decision 12): seek geometry animates in direct
 * response to press/drag/focus while the finger is down, so it must never
 * ride the EXPRESSIVE dial's bouncy spatial springs — a spring-lagged,
 * overshooting thumb/track reads as input lag mid-scrub. The fast-effects
 * slot — the gesture-feedback precedent in player-video — still
 * collapses to zero under reduced motion via the one fold.
 */
@Composable
fun playerSeekbarDpSpec(): AnimationSpec<Dp> =
    MaterialTheme.motionScheme.fastEffectsSpec()

@Composable
fun playerCrossfadeSpec(): AnimationSpec<Float> =
    MaterialTheme.motionScheme.defaultSpatialSpec()

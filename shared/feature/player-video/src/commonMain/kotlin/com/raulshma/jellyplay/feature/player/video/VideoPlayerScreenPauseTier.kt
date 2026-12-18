package com.raulshma.jellyplay.feature.player.video

import androidx.compose.ui.unit.IntOffset

import androidx.compose.material3.MaterialTheme

import com.raulshma.jellyplay.core.designsystem.theme.fadeTweenSpec

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.raulshma.jellyplay.core.designsystem.theme.AlphaEasing
import com.raulshma.jellyplay.core.ui.components.LocalReducedMotion
import com.raulshma.jellyplay.feature.player.video.components.PauseDetailsOverlay
import com.raulshma.jellyplay.feature.player.video.components.PlaybackAdvisoryCard
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow

/** Display duration for the playback-start content advisory card. */
internal const val PLAYBACK_ADVISORY_DISPLAY_MS = 5_000L

/**
 * Screen-side host tier for the Pause Details overlay (with configurable
 * 0–60 s delay yielding to [PauseIdleController]) and the 5-second
 * playback-start content advisory card (respecting [LocalReducedMotion]).
 *
 * Extracted from `VideoPlayerScreen.kt` to keep the root below its line
 * ceiling while keeping high-frequency position collection leaf-scoped inside
 * [PauseDetailsOverlay].
 */
@Composable
internal fun BoxScope.PlayerPauseAndAdvisoryTier(
    uiState: VideoPlayerUiState,
    currentPositionFlow: StateFlow<Long>,
    durationMs: Long,
    playbackSpeed: Float,
    isPlaying: Boolean,
    pauseIdleActive: Boolean,
    isInPipMode: Boolean,
    isScreenLocked: Boolean,
    isCasting: Boolean,
    controlsVisible: Boolean,
    onResume: () -> Unit,
) {
    val isPaused = !isPlaying && !uiState.isInitializing
    val delaySeconds = uiState.uiPrefs.pauseDetailsDelaySeconds.coerceIn(0, 60)
    var pauseDetailsDelayElapsed by remember { mutableStateOf(delaySeconds == 0) }

    LaunchedEffect(
        uiState.uiPrefs.pauseDetailsEnabled,
        isPaused,
        pauseIdleActive,
        delaySeconds,
        uiState.title,
    ) {
        if (!uiState.uiPrefs.pauseDetailsEnabled || !isPaused || pauseIdleActive) {
            pauseDetailsDelayElapsed = false
        } else if (delaySeconds <= 0) {
            pauseDetailsDelayElapsed = true
        } else {
            pauseDetailsDelayElapsed = false
            delay(delaySeconds * 1_000L)
            pauseDetailsDelayElapsed = true
        }
    }

    // Preference-driven fade durations; suppression collapses inside
    // fadeTweenSpec via the scheme (ADR-0025 decision 17).
    val motionScheme = MaterialTheme.motionScheme
    val pauseFadeInDuration = pauseDetailsFadeInMs(uiState.uiPrefs.pauseFadeStyle)
    val pauseFadeOutDuration = pauseDetailsFadeOutMs(uiState.uiPrefs.pauseFadeStyle)

    AnimatedVisibility(
        visible = shouldShowPauseDetails(
            enabled = uiState.uiPrefs.pauseDetailsEnabled && !isInPipMode && !isScreenLocked,
            isPaused = isPaused,
            hasDetails = uiState.title.isNotBlank() || uiState.media.overview.isNotBlank(),
            screensaverActive = pauseIdleActive,
            delayElapsed = pauseDetailsDelayElapsed,
        ),
        enter = fadeIn(fadeTweenSpec(motionScheme, pauseFadeInDuration, AlphaEasing)),
        exit = fadeOut(fadeTweenSpec(motionScheme, pauseFadeOutDuration, AlphaEasing)),
    ) {
        PauseDetailsOverlay(
            title = uiState.title,
            metadataLine = uiState.subtitle,
            synopsis = uiState.media.overview,
            cast = uiState.media.people,
            productionYear = uiState.media.productionYear,
            officialRating = uiState.media.officialRating,
            logoImageUrl = uiState.media.logoImageUrl,
            discImageUrl = uiState.media.discImageUrl,
            communityRating = uiState.media.communityRating,
            criticRating = uiState.media.criticRating,
            genres = uiState.media.genres,
            currentPositionFlow = currentPositionFlow,
            durationMs = durationMs,
            playbackSpeed = playbackSpeed,
            showProgressFooter = pauseDetailsProgressFooterVisible(controlsVisible),
            tapToResume = uiState.uiPrefs.pauseDetailsTapToResume,
            onResume = onResume,
        )
    }

    // ── 5-second playback-start content advisory card ────────────────────────
    val itemIdentity = remember(uiState.title, uiState.subtitle, uiState.media.streamUrl) {
        "${uiState.title}|${uiState.subtitle}|${uiState.media.streamUrl.orEmpty()}"
    }
    var advisoryShownForKey by remember { mutableStateOf<String?>(null) }
    var advisoryVisible by remember { mutableStateOf(false) }
    val advisoryEligible = shouldShowPlaybackAdvisoryCard(
        enabled = uiState.uiPrefs.playbackAdvisoryCardEnabled,
        isPlaying = isPlaying,
        isInitializing = uiState.isInitializing,
        isInPipMode = isInPipMode,
        isScreenLocked = isScreenLocked,
        isCasting = isCasting,
        officialRating = uiState.media.officialRating,
        advisoryTags = uiState.media.advisoryTags,
    )

    LaunchedEffect(itemIdentity, advisoryEligible) {
        if (!advisoryEligible) {
            advisoryVisible = false
            return@LaunchedEffect
        }
        if (advisoryShownForKey == itemIdentity) return@LaunchedEffect
        advisoryShownForKey = itemIdentity
        advisoryVisible = true
        delay(PLAYBACK_ADVISORY_DISPLAY_MS)
        advisoryVisible = false
    }

    // Advisory chrome (decision 12): effects-token fades + spatial-token
    // slide; the scheme collapses both under suppression.
    val advisoryFadeIn = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
    val advisoryFadeOut = MaterialTheme.motionScheme.fastEffectsSpec<Float>()
    val advisoryAxis = MaterialTheme.motionScheme.defaultSpatialSpec<IntOffset>()
    AnimatedVisibility(
        visible = advisoryVisible && advisoryEligible,
        enter = fadeIn(advisoryFadeIn) + slideInHorizontally(advisoryAxis) { -it / 4 },
        exit = fadeOut(advisoryFadeOut) + slideOutHorizontally(advisoryAxis) { -it / 4 },
        modifier = Modifier
            .align(Alignment.TopStart)
            .statusBarsPadding()
            .padding(start = 24.dp, top = 24.dp),
    ) {
        PlaybackAdvisoryCard(
            officialRating = uiState.media.officialRating,
            advisoryTags = uiState.media.advisoryTags,
            genres = uiState.media.genres,
        )
    }
}

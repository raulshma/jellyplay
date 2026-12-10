package com.raulshma.jellyplay.feature.player.video

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.raulshma.jellyplay.core.model.PlayerInputMap
import com.raulshma.jellyplay.feature.player.video.chrome.PlayerChromeController
import com.raulshma.jellyplay.feature.player.video.session.ControlsSessionSlice
import com.raulshma.jellyplay.feature.player.video.state.GestureSeekController
import com.raulshma.jellyplay.feature.player.video.state.PlayerActionExecutor

/**
 * Screen-side host builder for [PlayerActionExecutor] — keeps the constructor
 * wiring (live reader lambdas + session-slice ports) out of [VideoPlayerScreen]
 * so the root composable stays within its line-ceiling ratchet while exposing
 * every discrete action (frame step, seek-undo, percent jumps, segment skip,
 * track cycling, and track-sheet openers) through [ControlsSessionSlice] and
 * [VideoPlayerViewModel.onEvent].
 */
@Composable
internal fun rememberPlayerActionExecutor(
    viewModel: VideoPlayerViewModel,
    controls: ControlsSessionSlice,
    gestureController: GestureSeekController,
    chrome: PlayerChromeController,
    getInputMap: () -> PlayerInputMap,
    getIsPlaying: () -> Boolean,
    getSeekStepMs: () -> Long,
    onSeekCommit: (Long) -> Unit,
    doTogglePlayPause: () -> Unit,
    doPlay: () -> Unit,
    doPause: () -> Unit,
    toggleOrientation: () -> Unit,
    streamVolumeAdjuster: (up: Boolean) -> Unit,
    doSeekForward: () -> Unit,
    doSeekBack: () -> Unit,
    setShowDelayOverlay: (Boolean) -> Unit,
    onBack: () -> Unit,
    onScreenshotClick: () -> Unit,
    performConfirmHaptic: () -> Unit,
    onUserInteraction: () -> Unit,
    openSheet: (PlayerSheet) -> Unit,
): PlayerActionExecutor = remember(gestureController, chrome) {
    PlayerActionExecutor(
        getInputMap = getInputMap,
        chrome = chrome,
        getIsPlaying = getIsPlaying,
        getPlaybackSpeed = { viewModel.uiState.value.playbackSpeed },
        getSubtitleOffsetMs = { viewModel.uiState.value.subtitleStyle.offsetMs },
        getSupportsAudioDelay = { viewModel.uiState.value.engineCapabilities.supportsAudioDelay },
        getAudioDelayMs = { controls.effectsState.value.audioDelayMs },
        getSeekStepMs = getSeekStepMs,
        getSeekPreset = { viewModel.uiState.value.gestures.keyboardSeekPreset },
        getHasNextEpisode = {
            val state = viewModel.uiState.value
            state.episodes.nextEpisode != null || state.hasQueuedNext
        },
        getHasPreviousEpisode = { viewModel.uiState.value.episodes.previousEpisode != null },
        getCurrentPositionMs = { controls.engine?.currentPositionMs ?: 0L },
        getDurationMs = { controls.engine?.durationMs ?: 0L },
        onSeekCommit = onSeekCommit,
        doTogglePlayPause = doTogglePlayPause,
        doPlay = doPlay,
        doPause = doPause,
        toggleOrientation = toggleOrientation,
        streamVolumeAdjuster = streamVolumeAdjuster,
        setAudioDelay = { ms -> controls.setAudioDelay(ms) },
        onUiEvent = { viewModel.onEvent(it) },
        doSeekForward = doSeekForward,
        doSeekBack = doSeekBack,
        setShowDelayOverlay = setShowDelayOverlay,
        onBack = onBack,
        onScreenshotClick = onScreenshotClick,
        performConfirmHaptic = performConfirmHaptic,
        onUserInteraction = onUserInteraction,
        gestureController = gestureController,
        getVideoFrameRate = { viewModel.uiState.value.videoFrameRate },
        getActiveSegment = { viewModel.segmentOverlayState.value.activeSegment },
        doFrameStep = { direction, fps -> controls.frameStep(direction, fps) },
        doJumpLastPosition = { controls.jumpToLastPosition() },
        doJumpPercent = { percent -> controls.jumpToPercent(percent) },
        doCycleSubtitleTrack = { controls.cycleSubtitleTrack() },
        doCycleAudioTrack = { controls.cycleAudioTrack() },
        onOpenSubtitleMenu = { openSheet(PlayerSheet.SubtitleHub) },
        onOpenAudioMenu = { openSheet(PlayerSheet.Audio) },
    )
}

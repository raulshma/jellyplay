package com.raulshma.jellyplay.feature.player.video

import com.raulshma.jellyplay.feature.player.video.state.GesturePrefsState
import com.raulshma.jellyplay.feature.player.video.state.PlayerUiPrefsState
import com.raulshma.jellyplay.feature.player.video.state.SegmentState
import com.raulshma.jellyplay.feature.player.video.state.VideoFxState

/**
 * The item-switch uiState rebuild, declared once: the surviving leaves are
 * exactly the constructor arguments here — everything else resets to its
 * slice default. Each listed slice is rebuilt FRESH (not a `.copy`), so an
 * unlisted leaf can never ride a stale slice object across the switch.
 *
 * Single-writer ordering: this rebuild runs BEFORE
 * [UpNextController.resetForItemSwitch] in the item-switch
 * teardown. It wipes the whole state, the episode slice included; the
 * navigator — the episode slice's single writer — then re-derives that slice
 * through its seam from the post-rebuild state. Resetting the episode slice
 * before this rebuild would write into the outgoing state only for the
 * rebuild to clobber it.
 */
internal fun VideoPlayerUiState.keepAcrossItems(): VideoPlayerUiState = VideoPlayerUiState(
    preferredPlayerType = preferredPlayerType,
    // uiPrefs: the prefs-mirror leaves carry across an item switch
    // (orientation, controls timeout, metadata/clock/time-remaining
    // visibility, keep-screen-on); the per-item / runtime leaves
    // (stats overlay, pass-out hours, trickplay info + toggles,
    // quality, ABR, playback mode, lock/PIN flags) reset to defaults.
    uiPrefs = PlayerUiPrefsState(
        defaultOrientation = uiPrefs.defaultOrientation,
        controlsTimeoutMs = uiPrefs.controlsTimeoutMs,
        skipPromptDurationMs = uiPrefs.skipPromptDurationMs,
        showPlaybackMetadata = uiPrefs.showPlaybackMetadata,
        showClock = uiPrefs.showClock,
        showTimeRemaining = uiPrefs.showTimeRemaining,
        keepScreenOnDuringVideo = uiPrefs.keepScreenOnDuringVideo,
        overlayAnimations = uiPrefs.overlayAnimations,
        resumeChipMs = uiPrefs.resumeChipMs,
        showPrevNextButtons = uiPrefs.showPrevNextButtons,
        pipButtonEnabled = uiPrefs.pipButtonEnabled,
        jumpBackButtonEnabled = uiPrefs.jumpBackButtonEnabled,
        desktopAutoPipOnFocusLoss = uiPrefs.desktopAutoPipOnFocusLoss,
        pauseDetailsDelaySeconds = uiPrefs.pauseDetailsDelaySeconds,
        pauseDetailsTapToResume = uiPrefs.pauseDetailsTapToResume,
        playerOsdRatingsEnabled = uiPrefs.playerOsdRatingsEnabled,
        playbackAdvisoryCardEnabled = uiPrefs.playbackAdvisoryCardEnabled,
        seekBarStyle = uiPrefs.seekBarStyle,
        showBufferedRange = uiPrefs.showBufferedRange,
        showChapterMarkers = uiPrefs.showChapterMarkers,
        hideSeekTimestamps = uiPrefs.hideSeekTimestamps,
        showBufferPercent = uiPrefs.showBufferPercent,
        seekPreviewTime = uiPrefs.seekPreviewTime,
        showEngineBadge = uiPrefs.showEngineBadge,
        episodeBrowserHideWatched = uiPrefs.episodeBrowserHideWatched,
        holdSpeedPillStyle = uiPrefs.holdSpeedPillStyle,
        tvTimeoutScale = uiPrefs.tvTimeoutScale,
        pauseFadeStyle = uiPrefs.pauseFadeStyle,
        controlLayout = uiPrefs.controlLayout,
        maxZoom = uiPrefs.maxZoom,
        pollCadence = uiPrefs.pollCadence,
        sleepConfirmMinutes = uiPrefs.sleepConfirmMinutes,
        ambientUnderFill = uiPrefs.ambientUnderFill,
        bufferingVeil = uiPrefs.bufferingVeil,
        speedPresetSet = uiPrefs.speedPresetSet,
        confirmExit = uiPrefs.confirmExit,
    ),
    // gestures: the prefs-mirror leaves carry across an item switch
    // (seek window, gesture tier flags, default speed, swipe cap,
    // brightness flag + level); the runtime leaves (hold-speed
    // toggle/multiplier/active flag, indicator side, frame-rate
    // matching, refresh-rate mode) reset to defaults. Fresh slice —
    // same tight semantics as uiPrefs above.
    gestures = GesturePrefsState(
        seekDurationMs = gestures.seekDurationMs,
        gestureMode = gestures.gestureMode,
        defaultSpeed = gestures.defaultSpeed,
        swipeSeekMaxMs = gestures.swipeSeekMaxMs,
        rememberBrightness = gestures.rememberBrightness,
        brightnessLevel = gestures.brightnessLevel,
        swipeSensitivity = gestures.swipeSensitivity,
        centerDoubleTapAction = gestures.centerDoubleTapAction,
        doubleTapZoneBias = gestures.doubleTapZoneBias,
        gestureOverlayLingerMs = gestures.gestureOverlayLingerMs,
        holdSeekCadence = gestures.holdSeekCadence,
        speedPillClearance = gestures.speedPillClearance,
        keyboardSeekPreset = gestures.keyboardSeekPreset,
    ),
    // segmentState: the behaviors and per-type skip delays carry across an
    // item switch — the per-item segment list resets to default (empty).
    segmentState = SegmentState(
        segmentBehaviors = segmentState.segmentBehaviors,
        segmentSkipDelaysMs = segmentState.segmentSkipDelaysMs,
    ),
    // episodes resets through the navigator's seam right after this
    // update: only the browser feature toggle carries across an
    // item switch — adjacency, season/episode lists, season id and
    // the loading flag are per-item and reset to defaults.
    // hasQueuedNext carries: the manual up-next queue is PROCESS-scoped
    // (VideoQueueController singleton), so the queue the user built on the
    // details screen survives the item switch — a rebuild that dropped this
    // mirror left the Up Next card / autoplay gate blind to the queue for
    // the rest of the session (the queue flow doesn't re-emit to re-set it).
    hasQueuedNext = hasQueuedNext,
    // videoFx: only the TV zoom carries across an item switch —
    // the per-item effects and both aspect fields reset to defaults.
    videoFx = VideoFxState(tvZoomModePercent = videoFx.tvZoomModePercent),
    subtitleStyle = subtitleStyle,
    // Reset per-item dialogue boost so it doesn't bleed into the next
    // item before the resolver re-applies the per-item rule. Dialogue
    // boost stays resolver-driven session state — see
    // VideoEffectsController's KDoc.
    dialogueBoostEnabled = false,
    dialogueBoostStrength = com.raulshma.jellyplay.core.model.EffectStrength.NONE,
)

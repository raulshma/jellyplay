package com.raulshma.jellyplay.feature.player.video.state

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isShiftPressed
import com.raulshma.jellyplay.core.model.KeyboardSeekPreset
import com.raulshma.jellyplay.core.model.MediaSegment
import com.raulshma.jellyplay.core.model.PlaybackSpeedLadder
import com.raulshma.jellyplay.core.model.PlayerAction
import com.raulshma.jellyplay.core.model.PlayerInputKey
import com.raulshma.jellyplay.core.model.PlayerInputMap
import com.raulshma.jellyplay.core.ui.tv.components.DpadSeekState
import com.raulshma.jellyplay.core.ui.tv.input.DpadSeekAcceleration
import com.raulshma.jellyplay.feature.player.video.KEY_AUDIO_DELAY_STEP_MS
import com.raulshma.jellyplay.feature.player.video.KEY_SUBTITLE_DELAY_STEP_MS
import com.raulshma.jellyplay.feature.player.video.VideoPlayerUiEvent
import com.raulshma.jellyplay.feature.player.video.chrome.PlayerChromeBackVerdict
import com.raulshma.jellyplay.feature.player.video.chrome.PlayerChromeController
import com.raulshma.jellyplay.feature.player.video.chrome.keyboardSeekStepMs
import com.raulshma.jellyplay.feature.player.video.components.A11Y_STEP_DELTA
import com.raulshma.jellyplay.feature.player.video.delayAdjustMs
import com.raulshma.jellyplay.feature.player.video.mediaKeySeek
import com.raulshma.jellyplay.feature.player.video.playerKeyCode
import com.raulshma.jellyplay.feature.player.video.playerKeyCodeOf

/**
 * Owns the player's discrete-input EFFECT layer — the shared action executor
 * every detector tier's rebound arms route to (keyboard keys, TV D-pad arms,
 * tap zones, edge swipes) plus the hardware-key interpreter — extracted out of
 * `VideoPlayerScreen`'s inline `executePlayerAction` / `handleMediaKeyDown`
 * lambdas.
 *
 * Like [GestureSeekController] (and unlike [TrackSelectionHelper],
 * which reads the VM's `_uiState`), this is screen-scoped composable state
 * constructed in the screen via `remember`. It has ZERO `VideoPlayerUiState`
 * in its interface (pinned by `ControllerOwnershipTest`): everything that
 * changes per recomposition arrives as a READER LAMBDA invoked at execution
 * time, every effect is an injected port (the VM's `onEvent` funnel, the
 * play/pause delegates, the window seams), and the screen keeps the lambdas
 * that touch screen-local state (`playbackIntended`, snackbar capture)
 * outside — the executor must not import composition-local state.
 *
 * The chrome surface (visibility writes, the summon policy, the BACK
 * hide-or-exit ladder) is the chrome module's ([PlayerChromeController],
 * injected like any port) — every `show controls` arm here used to inline
 * its own visibility write and each carried the summon/ladder policy by
 * hand.
 *
 * The screen's `rememberDpadSeekState` moved into the construction with the
 * keyboard seek path that shares its chip: [seekState] is the ONE D-pad seek
 * accumulator the D-pad arms, wheel notches, double-tap arms and the keyboard
 * fold all feed, and the screen's overlay UI + debounce collectors read it
 * (and [keyboardSeekStamp] / [lastKeyboardSeekChipTimestamp], now owned here
 * as Compose state) exactly as before.
 *
 * Resolution: a raw key-down maps to the catalog key, candidates go through
 * [PlayerInputPolicy.keyCandidates] (exact modifiers first, then the
 * canonical plain row — seek-family keys skip the exact arm because their
 * modifier steps are event-time semantics), and the bound action executes
 * through [executeAction]. A disabled/absent binding returns false (unmapped
 * key); an explicit NONE row consumes as a no-op. Seek-family bindings fold
 * the per-key STEP out of [mediaKeySeek] (falling back to the shared
 * [keyboardSeekStepMs] ladder) with the DIRECTION from the bound action, so
 * rebinding L to seek-back works with the same step ladder. The continuous
 * class (SWIPE_*, ZOOM, HOLD_SPEED) has no discrete arm — [executeAction]
 * returns false, exactly as the former inline `else -> false` did.
 */
internal class PlayerActionExecutor(
    // ── Live reads (invoked at execution time — the reader-lambda rule) ──
    private val getInputMap: () -> PlayerInputMap,
    private val chrome: PlayerChromeController,
    private val getIsPlaying: () -> Boolean,
    private val getPlaybackSpeed: () -> Float,
    private val getSubtitleOffsetMs: () -> Long,
    private val getSupportsAudioDelay: () -> Boolean,
    private val getAudioDelayMs: () -> Long,
    private val getSeekStepMs: () -> Long,
    /** The keyboard modifier seek-step ladder family (the keyboard-seek-preset pref). */
    private val getSeekPreset: () -> KeyboardSeekPreset = { KeyboardSeekPreset.DEFAULT },
    // Episode-navigation availability (the "where they exist, unmapped
    // otherwise" rule): next folds the sibling + queue mirror (queue-first,
    // incl. movies), previous reads the adjacent-episode snapshot.
    private val getHasNextEpisode: () -> Boolean,
    private val getHasPreviousEpisode: () -> Boolean,
    // ── The D-pad seek chip's engine reads + commit funnel (pass-through) ──
    getCurrentPositionMs: () -> Long,
    getDurationMs: () -> Long,
    onSeekCommit: (Long) -> Unit,
    // ── I/O seams + side-effect ports (real in prod, recording fakes in test) ──
    private val doTogglePlayPause: () -> Unit,
    private val doPlay: () -> Unit,
    private val doPause: () -> Unit,
    private val toggleOrientation: () -> Unit,
    private val streamVolumeAdjuster: (up: Boolean) -> Unit,
    private val setAudioDelay: (Long) -> Unit,
    private val onUiEvent: (VideoPlayerUiEvent) -> Unit,
    private val doSeekForward: () -> Unit,
    private val doSeekBack: () -> Unit,
    private val setShowDelayOverlay: (Boolean) -> Unit,
    private val onBack: () -> Unit,
    private val onScreenshotClick: () -> Unit,
    private val performConfirmHaptic: () -> Unit,
    private val onUserInteraction: () -> Unit,
    private val gestureController: GestureSeekController,
    // ── Discrete frame-step, seek-undo, percent-jump, segment-skip & track ports ──
    private val getVideoFrameRate: () -> Float? = { null },
    private val getActiveSegment: () -> MediaSegment? = { null },
    private val doFrameStep: (direction: Int, fps: Float?) -> Boolean = { _, _ -> false },
    private val doJumpLastPosition: () -> Boolean = { false },
    private val doJumpPercent: (percent: Int) -> Boolean = { false },
    private val doCycleSubtitleTrack: () -> Unit = {},
    private val doCycleAudioTrack: () -> Unit = {},
    private val onOpenSubtitleMenu: () -> Unit = {},
    private val onOpenAudioMenu: () -> Unit = {},
) {
    /**
     * The shared D-pad seek chip. The screen's `rememberDpadSeekState` moved
     * here; the base step is the same live reader the keyboard fold consults.
     */
    val seekState: DpadSeekState = DpadSeekState(
        acceleration = DpadSeekAcceleration.Default,
        getBaseStepMs = getSeekStepMs,
        getCurrentPositionMs = getCurrentPositionMs,
        getDurationMs = getDurationMs,
        onCommit = onSeekCommit,
    )

    // Keyboard seek chip stamp: bumped on EVERY seek key-down, repeats
    // included. The screen's debounced commit collector observes it — the
    // keyboard analogue of the D-pad's commit-on-key-up, which the desktop
    // sink bridge cannot use (it delivers KeyDown only).
    var keyboardSeekStamp: Int by mutableIntStateOf(0)
        private set

    // The chip's seekState.timestamp as of the LAST keyboard contribution: if
    // the chip moved on since (a drag/swipe/double-tap seek inside the commit
    // window), the debounced keyboard commit stands down instead of firing a
    // stale base position over the newer, user-driven seek.
    var lastKeyboardSeekChipTimestamp: Long by mutableLongStateOf(0L)
        private set

    // Raw platform code → catalog key. Built once; the mapping persists
    // NAMES, this is the only place codes meet them. (Mirrors the capture
    // dialog's `playerInputKeyOf` inverse table rather than reusing it —
    // both fold over `playerKeyCodeOf`, so a new catalog key compiles the
    // pair in lockstep.)
    private val keyCodeToInputKey: Map<Int, PlayerInputKey> =
        PlayerInputKey.entries.associate { key -> playerKeyCodeOf(key) to key }

    /**
     * The ONE discrete-action executor every rebound arm routes to. The arms
     * are the screen's former inline `when` verbatim — only the reads go
     * through the constructor's reader lambdas and the effects through the
     * injected ports.
     */
    fun executeAction(action: PlayerAction): Boolean =
        when (action) {
            PlayerAction.TOGGLE_PLAY_PAUSE -> {
                // The summon wants the toggle's DIRECTION — read playing
                // BEFORE the flip, not a post-call snapshot that only works
                // while it lags the state change.
                val pauseDirection = getIsPlaying()
                doTogglePlayPause()
                performConfirmHaptic()
                chrome.summonForPlayPause(isPauseDirection = pauseDirection)
                true
            }
            PlayerAction.PLAY -> {
                doPlay()
                true
            }
            PlayerAction.PAUSE -> {
                doPause()
                true
            }
            PlayerAction.VOLUME_UP -> {
                streamVolumeAdjuster(true)
                chrome.show()
                true
            }
            PlayerAction.VOLUME_DOWN -> {
                streamVolumeAdjuster(false)
                chrome.show()
                true
            }
            PlayerAction.TOGGLE_MUTE -> {
                onUiEvent(VideoPlayerUiEvent.ToggleMute)
                chrome.show()
                true
            }
            PlayerAction.TOGGLE_ORIENTATION -> {
                toggleOrientation()
                chrome.show()
                true
            }
            PlayerAction.TOGGLE_SUBTITLES -> {
                // mpv's subtitle-visibility key: off remembers the
                // last track, on silently restores it — same funnel the
                // hub's Off/track rows and the CC button's long-press
                // drive. No controls change, mirroring the delay arms:
                // the effect is on the video, not the chrome.
                onUiEvent(VideoPlayerUiEvent.ToggleSubtitles)
                true
            }
            PlayerAction.SUBTITLE_DELAY_DECREASE -> {
                // Feedback rides the existing subtitle-delay overlay (the
                // screen's mount reads the live value, so each press
                // steps the shown number). Same event the overlay's own
                // steppers emit.
                setShowDelayOverlay(true)
                onUiEvent(
                    VideoPlayerUiEvent.SetSubtitleDelay(
                        delayAdjustMs(
                            currentMs = getSubtitleOffsetMs(),
                            sign = -1,
                            stepMs = KEY_SUBTITLE_DELAY_STEP_MS,
                        ),
                    ),
                )
                true
            }
            PlayerAction.SUBTITLE_DELAY_INCREASE -> {
                setShowDelayOverlay(true)
                onUiEvent(
                    VideoPlayerUiEvent.SetSubtitleDelay(
                        delayAdjustMs(
                            currentMs = getSubtitleOffsetMs(),
                            sign = 1,
                            stepMs = KEY_SUBTITLE_DELAY_STEP_MS,
                        ),
                    ),
                )
                true
            }
            PlayerAction.AUDIO_DELAY_DECREASE -> {
                // Same funnel the AVSync sheet uses
                // (setAudioDelay), same 100ms step and clamp; gated on
                // the sheet's capability row. No audio overlay exists
                // and the sheet is a modal, so there is no OSD
                // feedback — the change applies directly.
                if (getSupportsAudioDelay()) {
                    setAudioDelay(
                        delayAdjustMs(
                            currentMs = getAudioDelayMs(),
                            sign = -1,
                            stepMs = KEY_AUDIO_DELAY_STEP_MS,
                        ),
                    )
                }
                true
            }
            PlayerAction.AUDIO_DELAY_INCREASE -> {
                if (getSupportsAudioDelay()) {
                    setAudioDelay(
                        delayAdjustMs(
                            currentMs = getAudioDelayMs(),
                            sign = 1,
                            stepMs = KEY_AUDIO_DELAY_STEP_MS,
                        ),
                    )
                }
                true
            }
            PlayerAction.SEEK_FORWARD,
            PlayerAction.SEEK_BACK,
            -> {
                // One configured jump per invocation (the keyboard pipeline's
                // modifier-ladder seek keeps its own arm in [handleMediaKeyDown];
                // this is the D-pad/touch rebound site — the FF/RW legacy
                // arm's shape).
                if (action == PlayerAction.SEEK_FORWARD) {
                    doSeekForward()
                } else {
                    doSeekBack()
                }
                chrome.show()
                performConfirmHaptic()
                true
            }
            PlayerAction.TOGGLE_CONTROLS -> {
                chrome.toggle()
                true
            }
            PlayerAction.BACK_OR_HIDE -> {
                // The ESC/BACK split the retired PlayerKeyAction carried,
                // resolved by the chrome module's ONE ladder policy. The
                // keyboard paths decline while a sheet is open (the modifier
                // branch disarms and the sink declines), so the sheet arm is
                // unreachable here.
                when (chrome.backVerdict(sheetArm = false)) {
                    PlayerChromeBackVerdict.HideControls -> chrome.hide()
                    PlayerChromeBackVerdict.Exit -> onBack()
                    PlayerChromeBackVerdict.CloseSheet,
                    PlayerChromeBackVerdict.SummonControls,
                    -> {}
                }
                true
            }
            PlayerAction.EXIT_PLAYER -> {
                onBack()
                true
            }
            PlayerAction.BRIGHTNESS_UP,
            PlayerAction.BRIGHTNESS_DOWN,
            -> {
                // One discrete step through the swipe controller (the sole
                // brightness writer): the edge-bar overlay flashes feedback
                // and onClearOverlays commits the level + schedules the bar's
                // dismiss, exactly like a short drag.
                val sign = if (action == PlayerAction.BRIGHTNESS_UP) 1 else -1
                gestureController.onStartGesture()
                gestureController.onBrightnessGesture(sign * A11Y_STEP_DELTA)
                gestureController.onClearOverlays()
                true
            }
            PlayerAction.CYCLE_SPEED -> {
                // The shared speed ladder (PlaybackSpeedLadder.fullRungs — the
                // SpeedPickerSheet's chip rungs, read from core:model not the
                // UI components package): next rung above the current speed,
                // wrapping to 1x past the top (an off-ladder speed snaps to
                // the first rung).
                val current = getPlaybackSpeed()
                val next = PlaybackSpeedLadder.fullRungs.firstOrNull { it > current + 0.01f } ?: 1.0f
                onUiEvent(VideoPlayerUiEvent.SetPlaybackSpeed(next))
                chrome.show()
                true
            }
            PlayerAction.LOCK_CONTROLS -> {
                // Same funnel the controls' lock button drives; the input
                // surface dies with the lock, so this is lock-only.
                onUiEvent(VideoPlayerUiEvent.SetScreenLocked(true))
                chrome.hide()
                true
            }
            PlayerAction.SCREENSHOT -> {
                onScreenshotClick()
                true
            }
            PlayerAction.NEXT_EPISODE -> {
                // No next episode (movie with an empty queue, end of season
                // run): the key is UNMAPPED — returning false lets the event
                // fall through instead of being swallowed by a no-op.
                if (getHasNextEpisode()) {
                    onUiEvent(VideoPlayerUiEvent.PlayNextEpisode)
                    true
                } else {
                    false
                }
            }
            PlayerAction.PREVIOUS_EPISODE -> {
                if (getHasPreviousEpisode()) {
                    onUiEvent(VideoPlayerUiEvent.PlayPreviousEpisode)
                    true
                } else {
                    false
                }
            }
            PlayerAction.FRAME_STEP_BACK -> {
                doFrameStep(-1, getVideoFrameRate()).also { stepped ->
                    if (stepped) chrome.show()
                }
            }
            PlayerAction.FRAME_STEP_FORWARD -> {
                doFrameStep(1, getVideoFrameRate()).also { stepped ->
                    if (stepped) chrome.show()
                }
            }
            PlayerAction.JUMP_LAST_POSITION -> {
                doJumpLastPosition().also { jumped ->
                    if (jumped) {
                        chrome.show()
                        performConfirmHaptic()
                    }
                }
            }
            PlayerAction.JUMP_PERCENT_0 -> executePercentJump(0)
            PlayerAction.JUMP_PERCENT_1 -> executePercentJump(10)
            PlayerAction.JUMP_PERCENT_2 -> executePercentJump(20)
            PlayerAction.JUMP_PERCENT_3 -> executePercentJump(30)
            PlayerAction.JUMP_PERCENT_4 -> executePercentJump(40)
            PlayerAction.JUMP_PERCENT_5 -> executePercentJump(50)
            PlayerAction.JUMP_PERCENT_6 -> executePercentJump(60)
            PlayerAction.JUMP_PERCENT_7 -> executePercentJump(70)
            PlayerAction.JUMP_PERCENT_8 -> executePercentJump(80)
            PlayerAction.JUMP_PERCENT_9 -> executePercentJump(90)
            PlayerAction.SKIP_ACTIVE_SEGMENT -> {
                val segment = getActiveSegment() ?: return false
                onUiEvent(VideoPlayerUiEvent.SkipSegment(segment))
                performConfirmHaptic()
                true
            }
            PlayerAction.CYCLE_SUBTITLE_TRACK -> {
                doCycleSubtitleTrack()
                chrome.show()
                true
            }
            PlayerAction.CYCLE_AUDIO_TRACK -> {
                doCycleAudioTrack()
                chrome.show()
                true
            }
            PlayerAction.OPEN_SUBTITLE_MENU -> {
                onOpenSubtitleMenu()
                true
            }
            PlayerAction.OPEN_AUDIO_MENU -> {
                onOpenAudioMenu()
                true
            }
            // The continuous-class behaviors keep their own sites: the
            // swipe-class drags (SWIPE_*) belong to the drag detector, ZOOM
            // to the pinch tier, HOLD_SPEED to the long-press press/release
            // pair — none of them can run from a discrete executor, so
            // binding them to a key is a no-op the editor's picker allows
            // but nothing executes.
            else -> false
        }

    private fun executePercentJump(percent: Int): Boolean =
        doJumpPercent(percent).also { jumped ->
            if (jumped) {
                chrome.show()
                performConfirmHaptic()
            }
        }

    /**
     * The hardware-keyboard layer's whole key-down path — both delivery
     * routes run this ONE method: (a) the normal focused dispatch chain (the
     * surface Box's `onKeyEvent`, when the layer or a descendant holds
     * Compose focus) and (b) the desktop shell's deterministic forward (the
     * bridge sink, called from DesktopNavScaffold.onPreviewKeyEvent when
     * Route.VideoPlayer is current and the layer holds no focus). The screen
     * stays the single interpreter of media-key semantics; the shell
     * forwards raw events.
     */
    fun handleMediaKeyDown(keyEvent: KeyEvent): Boolean {
        onUserInteraction()
        val inputKey = keyCodeToInputKey[keyEvent.playerKeyCode]
        if (inputKey == null) {
            return false
        }
        val binding = PlayerInputPolicy.resolve(
            getInputMap(),
            PlayerInputPolicy.keyCandidates(
                key = inputKey,
                isCtrlPressed = keyEvent.isCtrlPressed,
                isShiftPressed = keyEvent.isShiftPressed,
                isAltPressed = keyEvent.isAltPressed,
            ),
        )
        return when {
            binding == null -> false
            binding.action == PlayerAction.NONE -> true
            // Seek actions: the step comes from the retired mediaKeySeek
            // table's per-key rows (modifier ladder over the configured
            // jump for arrows/J/L/FF/RW, the fixed page/home magnitudes
            // for PgUp/PgDn/Home/End), the DIRECTION from the bound
            // action — so rebinding L to seek-back works with the same
            // step ladder. Each key-down — repeats included —
            // accumulates into the shared D-pad seek chip and re-arms
            // the screen's debounced commit (unchanged).
            binding.action == PlayerAction.SEEK_FORWARD || binding.action == PlayerAction.SEEK_BACK -> {
                val legacyStep = mediaKeySeek(
                    keyCode = keyEvent.playerKeyCode,
                    configuredStepMs = getSeekStepMs(),
                    isShiftPressed = keyEvent.isShiftPressed,
                    isCtrlPressed = keyEvent.isCtrlPressed,
                    isAltPressed = keyEvent.isAltPressed,
                    seekPreset = getSeekPreset(),
                )?.stepMs
                    ?: keyboardSeekStepMs(
                        isShiftPressed = keyEvent.isShiftPressed,
                        isCtrlPressed = keyEvent.isCtrlPressed,
                        isAltPressed = keyEvent.isAltPressed,
                        configuredStepMs = getSeekStepMs(),
                        preset = getSeekPreset(),
                    )
                seekState.addOffset(
                    targetDirection = if (binding.action == PlayerAction.SEEK_FORWARD) 1 else -1,
                    amountMs = legacyStep,
                )
                lastKeyboardSeekChipTimestamp = seekState.timestamp
                keyboardSeekStamp++
                chrome.show()
                true
            }
            else -> executeAction(binding.action)
        }
    }
}

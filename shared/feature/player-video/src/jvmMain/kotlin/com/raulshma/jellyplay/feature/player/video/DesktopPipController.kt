package com.raulshma.jellyplay.feature.player.video

import com.raulshma.jellyplay.core.data.playback.PipAction
import com.raulshma.jellyplay.core.data.playback.PipController
import com.raulshma.jellyplay.core.data.playback.PipTransport
import com.raulshma.jellyplay.feature.player.video.engine.EnginePlaybackState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Live software video-surface binding shared between the main desktop window
 * and the floating [DesktopPipWindow]. Only one Canvas polls [surface] at any
 * time: while [DesktopPipController.isInPipMode] is true, the main window's
 * pane yields frame polling to the floating mini-window.
 */
data class DesktopPipSurfaceBinding(
    val surface: SoftwareFrameVideoSurface,
    val playingFlow: StateFlow<Boolean>,
    val playbackStateFlow: StateFlow<EnginePlaybackState>,
)

/**
 * Process-scoped bridge so jvmMain player composables ([EngineVideoSurface],
 * [SyncDesktopPipAutoEnter]) can reach the singleton [DesktopPipController]
 * without a Koin lookup inside composition (same pattern as
 * [DesktopVideoSurfaceBridge] and [DesktopPlayerKeyBridge]).
 */
object DesktopPipHostBridge {
    @Volatile
    var controller: DesktopPipController? = null
}

/**
 * Desktop implementation of [PipController] driving the always-on-top floating
 * mini-window (`DesktopPipWindow` in `apps/desktop`).
 *
 * Bridges the common player session's [PipTransport] (play/pause/skip/next),
 * aspect ratio, play state, and auto-exit lifecycle to the floating window
 * without restarting mpv or interrupting audio.
 */
class DesktopPipController : PipController {

    private val _isInPipMode = MutableStateFlow(false)
    override val isInPipMode: StateFlow<Boolean> = _isInPipMode.asStateFlow()

    private val _pipDismissed = MutableStateFlow(false)
    override val pipDismissed: StateFlow<Boolean> = _pipDismissed.asStateFlow()

    private val _isPlaying = MutableStateFlow(false)
    val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()

    private val _hasNext = MutableStateFlow(false)
    val hasNext: StateFlow<Boolean> = _hasNext.asStateFlow()

    private val _aspectRatio = MutableStateFlow(DEFAULT_ASPECT_RATIO)
    val aspectRatio: StateFlow<Float> = _aspectRatio.asStateFlow()

    private val _activeSurface = MutableStateFlow<DesktopPipSurfaceBinding?>(null)
    val activeSurface: StateFlow<DesktopPipSurfaceBinding?> = _activeSurface.asStateFlow()

    private val _autoEnterOnFocusLoss = MutableStateFlow(false)
    val autoEnterOnFocusLoss: StateFlow<Boolean> = _autoEnterOnFocusLoss.asStateFlow()

    override var pipTransport: PipTransport? = null

    override var pipHasNext: Boolean
        get() = _hasNext.value
        set(value) {
            _hasNext.value = value
        }

    @Volatile
    private var controlsLocked: Boolean = false

    @Volatile
    private var enteredAutomatically: Boolean = false

    @Volatile
    private var restoreMainWindowHandler: (() -> Unit)? = null

    /** Registers the desktop main-window restore callback (de-iconify + focus). */
    fun setRestoreMainWindowHandler(handler: (() -> Unit)?) {
        restoreMainWindowHandler = handler
    }

    /** Registers the active software-render surface while the video player is mounted. */
    fun registerSurface(binding: DesktopPipSurfaceBinding) {
        _activeSurface.value = binding
    }

    /** Clears the surface binding if it still matches [surface]; exits PiP if detached. */
    fun clearSurface(surface: SoftwareFrameVideoSurface) {
        if (_activeSurface.value?.surface === surface) {
            _activeSurface.value = null
            if (_isInPipMode.value) {
                enteredAutomatically = false
                _isInPipMode.value = false
            }
        }
    }

    /** Mirrors the `desktop_auto_pip_on_focus_loss` preference while a video session is mounted. */
    fun setAutoEnterOnFocusLoss(enabled: Boolean) {
        _autoEnterOnFocusLoss.value = enabled
    }

    /**
     * Opens the floating mini-PiP window when an active software surface is
     * attached and controls are not locked.
     */
    fun enterPip(automatic: Boolean = false): Boolean {
        if (controlsLocked || _activeSurface.value == null) return false
        enteredAutomatically = automatic
        _pipDismissed.value = false
        _isInPipMode.value = true
        return true
    }

    /**
     * Returns playback to the main desktop window without closing the player.
     */
    fun exitPip(restoreMainWindow: Boolean = true) {
        if (!_isInPipMode.value) return
        enteredAutomatically = false
        _isInPipMode.value = false
        if (restoreMainWindow) {
            restoreMainWindowHandler?.invoke()
        }
    }

    /**
     * Closes the floating PiP window and raises [pipDismissed] so the player
     * session pauses/tears down just like dismissing system PiP on Android.
     */
    fun dismissPip() {
        enteredAutomatically = false
        _isInPipMode.value = false
        _pipDismissed.value = true
    }

    /** Dispatches a hover-control click through the active [PipTransport]. */
    fun dispatchAction(action: PipAction) {
        pipTransport?.handle(action)
    }

    /**
     * Called by the desktop main window on focus loss or iconification.
     * Opt-in via `desktop_auto_pip_on_focus_loss` and only triggers while
     * actively playing an unlocked video session.
     */
    fun onMainWindowFocusLost(isMinimized: Boolean) {
        if (!_autoEnterOnFocusLoss.value) return
        if (_isInPipMode.value || controlsLocked) return
        if (!_isPlaying.value || _activeSurface.value == null) return
        // Both minimize and switching to another app window honor the opt-in toggle.
        if (isMinimized || _autoEnterOnFocusLoss.value) {
            enterPip(automatic = true)
        }
    }

    /**
     * Called when the main desktop window regains focus. Only exits PiP
     * automatically when PiP was entered via focus-loss — manually opened PiP
     * remains docked until the user clicks "Return to window" or closes it.
     */
    fun onMainWindowFocusGained() {
        if (_isInPipMode.value && enteredAutomatically) {
            exitPip(restoreMainWindow = false)
        }
    }

    override fun setPlaying(playing: Boolean) {
        _isPlaying.value = playing
    }

    override fun setControlsLocked(locked: Boolean) {
        controlsLocked = locked
    }

    override fun requestAutoEnterPip(shouldEnter: Boolean) {
        // Desktop auto-enter is governed by the explicit desktop_auto_pip_on_focus_loss pref.
    }

    override fun requestAutoExitPip() {
        if (_isInPipMode.value) {
            dismissPip()
        }
    }

    override fun consumeAutoExitPip() {
        _pipDismissed.value = false
    }

    override fun clearPipDismissed() {
        _pipDismissed.value = false
    }

    override fun setPipAspectRatio(aspect: Pair<Int, Int>?) {
        if (aspect == null || aspect.first <= 0 || aspect.second <= 0) {
            _aspectRatio.value = DEFAULT_ASPECT_RATIO
            return
        }
        val ratio = aspect.first.toFloat() / aspect.second.toFloat()
        _aspectRatio.value = ratio.coerceIn(MIN_ASPECT_RATIO, MAX_ASPECT_RATIO)
    }

    override fun updatePipSourceRect(left: Int, top: Int, right: Int, bottom: Int) {
        // Desktop floating PiP manages its own screen-corner geometry.
    }

    override fun reset() {
        enteredAutomatically = false
        _isInPipMode.value = false
        _pipDismissed.value = false
        _isPlaying.value = false
        _hasNext.value = false
        _aspectRatio.value = DEFAULT_ASPECT_RATIO
        controlsLocked = false
        pipTransport = null
    }

    companion object {
        const val DEFAULT_ASPECT_RATIO: Float = 16f / 9f
        const val MIN_ASPECT_RATIO: Float = 0.5f
        const val MAX_ASPECT_RATIO: Float = 3.0f
    }
}

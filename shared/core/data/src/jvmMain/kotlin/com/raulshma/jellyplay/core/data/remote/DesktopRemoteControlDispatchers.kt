package com.raulshma.jellyplay.core.data.remote

import com.raulshma.jellyplay.core.data.log.Log
import com.raulshma.jellyplay.core.data.playback.AudioRemoteControlSurface
import com.raulshma.jellyplay.core.data.repository.DetailFeed

/**
 * Desktop wiring for the ONE shared video remote-control executor
 * ([SharedVideoRemoteControlDispatcher], jvmShared beside
 * [RemoteControlReceiver]): the near-verbatim Android/desktop twins
 * collapsed into that fold, and this class is only its desktop port
 * adapter — the bound-engine read off the commonMain
 * [ActivePlayerController] (the per-session MpvDesktopEngine the player
 * screen registers) plus the plain core-data Log facade logger (the
 * former twin's unconditional `Log.d` lines, tag preserved).
 *
 * The public name/constructor are unchanged (Koin constructs it exactly
 * as before); all routing lives in the shared executor.
 */
class DesktopVideoRemoteControlDispatcher(
    activePlayerController: ActivePlayerController,
    remoteNavigationBridge: RemoteNavigationBridge,
) : VideoRemoteControlDispatcher by SharedVideoRemoteControlDispatcher(
    engineProvider = { activePlayerController.engine },
    remoteNavigationBridge = remoteNavigationBridge,
    log = { message -> Log.d(TAG, message) },
) {
    companion object {
        private const val TAG = "DesktopVideoRemoteCtrl"
    }
}

/**
 * Desktop wiring for the ONE shared audio remote-control executor
 * ([SharedAudioRemoteControlDispatcher], jvmShared beside
 * [RemoteControlReceiver]): only its desktop port adapter —
 * the [AudioRemoteControlSurface] face of the one DesktopAudioQueueManager
 * single (which implements the surface directly since the unification; its
 * `resume()` is the former dispatcher's guarded toggle, so Unpause keeps
 * its byte-identical desktop behavior under the unified verb) and a `null`
 * volume sub-port.
 *
 * Divergence from Android (declared, preserved): the desktop audio core
 * exposes no volume/mute surface, so the volume-family general commands
 * are logged no-ops in the shared executor — desktop audio volume follows
 * the system mixer. The logger is the plain core-data Log facade, tag
 * preserved.
 *
 * Constructor shape changed with the unification (the former twin took
 * the AudioQueueManager/AudioPlayerEngine contracts separately; the one
 * manager now arrives as the single surface face) — the desktop Koin
 * module is the only construction site.
 */
class DesktopAudioRemoteControlDispatcher(
    audioRemoteControlSurface: AudioRemoteControlSurface,
    /** The detail-read family seam. */
    detailFeed: DetailFeed,
    remoteNavigationBridge: RemoteNavigationBridge,
) : AudioRemoteControlDispatcher by SharedAudioRemoteControlDispatcher(
    surface = audioRemoteControlSurface,
    volumeSurface = null,
    detailFeed = detailFeed,
    remoteNavigationBridge = remoteNavigationBridge,
    log = { message -> Log.d(TAG, message) },
) {
    companion object {
        private const val TAG = "DesktopAudioRemoteCtrl"
    }
}

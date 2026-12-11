package com.raulshma.jellyplay.core.data.remote

import android.util.Log
import com.raulshma.jellyplay.core.data.playback.AudioRemoteControlSurface
import com.raulshma.jellyplay.core.data.playback.AudioRemoteVolumeSurface
import com.raulshma.jellyplay.core.data.repository.DetailFeed

/**
 * Android wiring for the ONE shared audio remote-control executor
 * ([SharedAudioRemoteControlDispatcher], jvmShared beside
 * [RemoteControlReceiver]): the near-verbatim Android/desktop twins
 * collapsed into that fold, and this class is only its Android port
 * adapter — the [AudioRemoteControlSurface] face of the audio manager
 * single plus its real [AudioRemoteVolumeSurface] sub-port (the Android
 * USER volume path; desktop passes `null` for the declared logged no-op).
 *
 * The logger is the former twin's plain (unguarded) `android.util.Log.d`
 * — the guard was only ever on the video twin — tag preserved. Only the
 * DI module names the concrete manager; this class reads the two faces.
 */
class AndroidAudioRemoteControlDispatcher(
    audioPlaybackManager: AudioRemoteControlSurface,
    audioRemoteVolumeSurface: AudioRemoteVolumeSurface,
    /** The detail-read family seam. */
    detailFeed: DetailFeed,
    remoteNavigationBridge: RemoteNavigationBridge,
) : AudioRemoteControlDispatcher by SharedAudioRemoteControlDispatcher(
    surface = audioPlaybackManager,
    volumeSurface = audioRemoteVolumeSurface,
    detailFeed = detailFeed,
    remoteNavigationBridge = remoteNavigationBridge,
    log = { message -> Log.d(TAG, message) },
) {
    companion object {
        private const val TAG = "AudioRemoteCtrl"
    }
}

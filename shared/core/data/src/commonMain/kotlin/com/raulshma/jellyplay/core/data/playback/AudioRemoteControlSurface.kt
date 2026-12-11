package com.raulshma.jellyplay.core.data.playback

import kotlinx.coroutines.flow.StateFlow

/**
 * The remote-control face over the audio family — the transport, queue and
 * mode verbs the remote "Play"/"Playstate"/"GeneralCommand" router (the
 * shared jvmShared audio dispatcher, beside [com.raulshma.jellyplay.core.data.remote.RemoteControlReceiver])
 * drives, plus the one position read its Rewind/FastForward arms take. One
 * role per face (the [ShellAudioSurface] role-split idiom): exactly what that
 * dispatcher reads, nothing else.
 *
 * Promoted androidMain → commonMain with the dispatcher unification: the
 * shared dispatcher reads this face on BOTH shells, satisfied directly by
 * each platform's one audio manager single (Android:
 * [AudioPlaybackManager]; desktop: `DesktopAudioQueueManager` — every
 * member is an existing public method or override there, `resume()`
 * included). Nothing here is Android-shaped (StateFlow + the commonMain
 * [AudioQueueItem] / [AudioRepeatMode] only).
 *
 * The volume/mute verbs are deliberately NOT on this face: they are the
 * nullable sub-port [AudioRemoteVolumeSurface]. Android implements it (the
 * USER volume path mirrors the system stream) and passes it to the shared
 * dispatcher; desktop has no audio volume/mute surface (system-mixer
 * territory) and passes `null`, which preserves the desktop twin's declared
 * logged-no-op volume arms byte-for-byte. ONLY the DI module names the
 * concrete classes.
 */
interface AudioRemoteControlSurface {
    /** The published playback position — the Rewind/FastForward offset base. */
    val currentPosition: StateFlow<Long>

    /** Play a single item (single-item remote "Play"). */
    fun play(itemId: String)

    /** Build + start a queue (multi-item remote "Play"). */
    fun playQueue(items: List<AudioQueueItem>, startIndex: Int)

    /** Terminal stop — tear the engine down (Jellyfin's "Stop"). */
    fun stopAndRelease()

    fun pause()

    /**
     * Resume (the Playstate "Unpause" — Android's concrete resume verb;
     * desktop implements it as its guarded toggle, see
     * `DesktopAudioQueueManager.resume`).
     */
    fun resume()

    fun togglePlayPause()

    fun seekTo(positionMs: Long)

    fun skipToNext()

    fun skipToPrevious()

    /** The "SetRepeatMode" payload, mapped to [AudioRepeatMode] by the dispatcher. */
    fun setRepeatMode(mode: AudioRepeatMode)

    fun setShuffleMode(enabled: Boolean)
}

/**
 * The volume/mute sub-port of the remote-control audio face — split out of
 * [AudioRemoteControlSurface] so the desktop shell, whose audio core owns
 * no volume/mute scalar, can drive the ONE shared dispatcher with a `null`
 * volume port (the declared logged no-op) while Android passes its real
 * implementation.
 *
 * Satisfied by the Android manager single beside [AudioRemoteControlSurface]
 * (same Koin alias idiom); no desktop implementation exists.
 */
interface AudioRemoteVolumeSurface {
    /** The USER volume path (mirrors the system stream; the remote "SetVolume"). */
    fun setVolume(volume: Float)

    fun setMuted(muted: Boolean)

    fun increaseVolume()

    fun decreaseVolume()

    fun toggleMute()
}

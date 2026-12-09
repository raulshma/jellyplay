package com.raulshma.jellyplay.feature.player.video

import com.raulshma.jellyplay.core.model.EffectStrength
import com.raulshma.jellyplay.core.model.ExoHdrToneMappingMode
import com.raulshma.jellyplay.core.model.MediaSegment
import com.raulshma.jellyplay.core.model.MpvRenderQuality
import com.raulshma.jellyplay.core.model.MpvShaderPack
import com.raulshma.jellyplay.core.model.MpvToneMapping
import com.raulshma.jellyplay.core.model.PlaybackMode
import com.raulshma.jellyplay.core.model.PlayerType
import com.raulshma.jellyplay.core.model.StreamingQuality
import com.raulshma.jellyplay.core.model.SubtitleStyle
import com.raulshma.jellyplay.core.model.SyncPlayRepeatMode
import com.raulshma.jellyplay.core.model.SyncPlayShuffleMode
import com.raulshma.jellyplay.core.model.VideoEffectsConfig
import com.raulshma.jellyplay.core.model.VideoPerformanceProfile
import com.raulshma.jellyplay.feature.player.video.engine.AspectRatio

/**
 * Every user intent the video player screen can express. [VideoPlayerViewModel.onEvent]
 * is the single command funnel (the player-audio module's AudioPlayerUiEvent
 * precedent): the VM exposes no per-action command methods beyond it and the
 * state flows/sync getters, so new
 * intents are added here (and routed once in the `when`) rather than as new
 * public members on the VM (whose member guard the fold created).
 *
 * Deliberately NOT here:
 *  - controller-slice commands — the screen drives the exposed `cast` /
 *    `syncPlay` / `subtitles` / `sleepTimer` / `abRepeat` / `effects` /
 *    `render` handles directly (the audio funnel's `castController`
 *    carve-out); the VM does not relay slice commands;
 *  - queries with return values — [VideoPlayerViewModel.getImageUrl],
 *    [VideoPlayerViewModel.loadTrickplayThumbnail],
 *    [VideoPlayerViewModel.verifyPlayerLockPin],
 *    [VideoPlayerViewModel.useDownloadedSubtitle] (the hub consumes the
 *    Boolean), the state flows and the sync getters;
 *  - lifecycle — [VideoPlayerViewModel.release] (the screen's dispose hook,
 *    same posture as `onCleared`).
 *
 * Eleven former per-action funs with no production caller died in the fold
 * rather than gaining events: `loadActiveSubtitleCues` / `setPreviewSheetVisible`
 * / `clearActiveSubtitleCues` (the cue-preview sheet drives
 * [SubtitlePreviewController] through [SelectSubtitleTrack] and the aggregate
 * prefs collector only), `setSecondarySubtitleTrack`, `skipCredits`
 * (only the intro button exists in the overlays), `toggleEqualizer` /
 * `setEqualizerSettings` / `setFrameRateMatching` / `setRefreshRateMode`
 * (the settings screens own those preference stores directly) and
 * `setInterpolationTscale` / `setCustomShaderFiles` (the Rendering sheet only
 * exposes the pickers with callers: [SetRenderShaderPack], [SetRenderToneMapping],
 * [SetRenderQuality], [ClearRenderOverride]).
 */
sealed interface VideoPlayerUiEvent {

    /** Starts playback of [itemId], routing remote-play/mini-player reclaim inside the session. */
    data class Initialize(
        val itemId: String,
        val mediaSourceId: String? = null,
        val startPositionTicks: Long = 0L,
        val subtitleStreamIndex: Int? = null,
        val audioStreamIndex: Int? = null,
        /** "Stream instead": resolve Online even when a completed download exists. */
        val forceStream: Boolean = false,
    ) : VideoPlayerUiEvent

    /** Starts playback of a picked episode at its saved position. */
    data class PlayEpisode(val episodeId: String, val startPositionTicks: Long = 0L) : VideoPlayerUiEvent

    /** Restarts the current item from the beginning (the resume-reminder chip). */
    data object RestartPlayback : VideoPlayerUiEvent

    /** Errors: retry on the same engine. */
    data object RetryPlayback : VideoPlayerUiEvent

    /** Errors: retry on a specific [playerType] (the switch-engine button). */
    data class RetryWithEngine(val playerType: PlayerType) : VideoPlayerUiEvent

    /** Switch the current session's engine without changing the saved default. */
    data class SwitchPlayerEngine(val playerType: PlayerType) : VideoPlayerUiEvent

    /** Errors: dismiss the playback-error dialog without retrying. */
    data object DismissPlaybackError : VideoPlayerUiEvent

    /** Arms/disarms the controls auto-hide clock (controls visibility changes). */
    data class SetControlsVisible(val visible: Boolean) : VideoPlayerUiEvent

    /** Installs a user-picked font (SAF/document uri string) and applies it to the subtitle style. */
    data class InstallUserFont(val uri: String) : VideoPlayerUiEvent

    /** Re-binds the media session after background casting returned the player to the foreground. */
    data object ReattachFromBackgroundCast : VideoPlayerUiEvent

    /** Swaps the media-session owner to the cast receiver before backgrounding. */
    data object DetachForBackgroundCast : VideoPlayerUiEvent

    /** Locks/unlocks the screen (the lock button + the PIN overlay's unlock). */
    data class SetScreenLocked(val locked: Boolean) : VideoPlayerUiEvent

    /**
     * The transport play/pause funnel: SyncPlay group first, cast receiver
     * second, local engine last (the routing — the PiP window's
     * PLAY/PAUSE actions land on the same path).
     */
    data class TransportPlay(val play: Boolean) : VideoPlayerUiEvent

    /**
     * The transport seek funnel (the [TransportPlay] companion): SyncPlay
     * group first, cast receiver second, local engine last — the local arm
     * is user-initiated and segment-clamped.
     */
    data class SeekTo(val positionMs: Long) : VideoPlayerUiEvent

    /** Steps the seek by the configured window ([direction] < 0 back, else forward). */
    data class SeekByStep(val direction: Int) : VideoPlayerUiEvent

    /** Toggles mute on the engine (persisted when remember-muted is on). */
    data object ToggleMute : VideoPlayerUiEvent

    /** Resets the pass-out interaction clock (gestures / controls interaction). */
    data object UserInteraction : VideoPlayerUiEvent

    /** The hold-to-speed gesture pressed. */
    data object StartHoldSpeed : VideoPlayerUiEvent

    /** The hold-to-speed gesture released. */
    data object StopHoldSpeed : VideoPlayerUiEvent

    /** Pushes the current subtitle style to the engine (after font/zoom-affecting UI events). */
    data object ApplySubtitleStyle : VideoPlayerUiEvent

    /** Forwards the video surface's window bounds to the PiP window as its source-rect hint. */
    data class UpdatePipSourceRect(val left: Int, val top: Int, val right: Int, val bottom: Int) : VideoPlayerUiEvent

    /** Skips to the previous episode. */
    data object PlayPreviousEpisode : VideoPlayerUiEvent

    /** Skips to the next episode (also the Up Next overlay's play and the PiP NEXT action). */
    data object PlayNextEpisode : VideoPlayerUiEvent

    /** "Mark watched & skip": marks the current item played, then advances (or closes). */
    data object MarkWatchedAndSkip : VideoPlayerUiEvent

    /** "Mark unwatched & exit": clears the played flag and closes the player. */
    data object MarkUnwatchedAndQuit : VideoPlayerUiEvent

    /** Toggles dialogue boost. */
    data object ToggleDialogueBoost : VideoPlayerUiEvent

    /** Sets the dialogue boost strength. */
    data class SetDialogueBoostStrength(val strength: EffectStrength) : VideoPlayerUiEvent

    /** Toggles the video-stats overlay. */
    data object ToggleVideoStats : VideoPlayerUiEvent

    /** Toggles audio-only playback (video surface off). */
    data object ToggleAudioOnly : VideoPlayerUiEvent

    /** Saves a video bookmark at the current playback position (Wave 3.3). */
    data object AddVideoBookmark : VideoPlayerUiEvent

    /** Offsets the subtitle delay (the AV-sync slider — persisted per item). */
    data class SetSubtitleDelay(val ms: Long) : VideoPlayerUiEvent

    /** Skips the active intro segment (the overlay button). */
    data object SkipIntro : VideoPlayerUiEvent

    /** Skips the user-tapped [segment] (the segment overlay's skip button). */
    data class SkipSegment(val segment: MediaSegment) : VideoPlayerUiEvent

    /** Saves the brightness level (persisted when remember-brightness is on). */
    data class SaveBrightness(val level: Float) : VideoPlayerUiEvent

    /**
     * In-player quick toggle (the input-mapping sheet): flips one binding's
     * enabled flag — [bindingId] is the stable row id from the persisted
     * [com.raulshma.jellyplay.core.model.PlayerInputMap]. Updates the live
     * uiState mapping immediately (the detectors resolve through it) and
     * persists the whole map.
     */
    data class SetInputBindingEnabled(val bindingId: String, val enabled: Boolean) : VideoPlayerUiEvent

    /** Changes the playback speed. */
    data class SetPlaybackSpeed(val speed: Float) : VideoPlayerUiEvent

    /** Selects an audio track (the audio picker). */
    data class SelectAudioTrack(val option: TrackOption) : VideoPlayerUiEvent

    /** Selects a subtitle track (the subtitle picker / downloaded-subtitle activation). */
    data class SelectSubtitleTrack(val option: TrackOption) : VideoPlayerUiEvent

    /**
     * Toggles subtitle visibility with memory: off remembers the last
     * non-Off track in-session, on silently restores it. Bound to `V` and the
     * CC button's long-press; distinct from picking the hub's Off row, which
     * does not remember a restore target.
     */
    data object ToggleSubtitles : VideoPlayerUiEvent

    /** Clears the stored audio-track override. */
    data object ResetAudioTrack : VideoPlayerUiEvent

    /** Clears the stored subtitle-track override. */
    data object ResetSubtitleTrack : VideoPlayerUiEvent

    /**
     * Switches the playing version (media source) of the current item. The
     * swap re-resolves playback at the current position via
     * [com.raulshma.jellyplay.feature.player.video.PlayerSessionManager.switchMediaSource].
     */
    data class SelectMediaSource(val mediaSourceId: String) : VideoPlayerUiEvent

    /**
     * Saves/clears the "remember this version" preference for the current
     * item/series. When [remember] is true the CURRENT media source id is
     * pinned (SERIES scope for an episode, ITEM scope otherwise); false
     * forgets both scopes.
     */
    data class SetPreferredMediaVersion(val remember: Boolean) : VideoPlayerUiEvent

    /** Saves/clears the per-series preferred audio language (null forgets). */
    data class SetSeriesAudioLanguagePreference(val language: String?) : VideoPlayerUiEvent

    /** Saves/clears the per-series preferred subtitle descriptor (null language forgets). */
    data class SetSeriesSubtitlePreference(
        val language: String?,
        val forced: Boolean? = null,
        val hearingImpaired: Boolean? = null,
    ) : VideoPlayerUiEvent

    /** Saves/clears the per-series "subtitles off" intent. */
    data class SetSeriesSubtitleDisabled(val disabled: Boolean) : VideoPlayerUiEvent

    /**
     * Saves/clears the per-series audio-description pin. `remember = true`
     * prefers AD narration for every episode of this series; `false` clears
     * the pin (the global setting stands again).
     */
    data class SetSeriesAudioDescriptionPreference(val remember: Boolean) : VideoPlayerUiEvent

    /** Plays the up-next queue row at [index] now (removing it from the queue). */
    data class PlayQueueItem(val index: Int) : VideoPlayerUiEvent

    /** Removes the up-next queue row at [index]. */
    data class RemoveQueueItem(val index: Int) : VideoPlayerUiEvent

    /** Reorders the up-next queue (the queue sheet's move buttons). */
    data class MoveQueueItem(val fromIndex: Int, val toIndex: Int) : VideoPlayerUiEvent

    /** Empties the up-next queue. */
    data object ClearQueue : VideoPlayerUiEvent

    /** Changes the aspect-ratio resize mode. */
    data class SetAspectRatio(val ratio: AspectRatio) : VideoPlayerUiEvent

    /** Applies a subtitle-style edit (mirror + engine sync + global persist). */
    data class SetSubtitleStyle(val style: SubtitleStyle) : VideoPlayerUiEvent

    /** Changes the playback mode (auto/direct/transcode) and reloads. */
    data class SetPlaybackMode(val mode: PlaybackMode) : VideoPlayerUiEvent

    /** Changes the streaming-quality tier and reloads. */
    data class SetStreamingQuality(val quality: StreamingQuality) : VideoPlayerUiEvent

    /**
     * Changes the playback performance profile (issue #186 §5.11 — the
     * Playback Options sheet's Performance section): persists the pref and
     * reloads the running session at the current position with the existing
     * mode/quality (the v1 full-reload semantics, the quality-change path),
     * so both the server request caps and the engine tuning re-resolve.
     */
    data class SetPerformanceProfile(val profile: VideoPerformanceProfile) : VideoPlayerUiEvent

    /** Toggles adaptive bitrate (the AUTO-mode network cap). */
    data class SetAdaptiveBitrateEnabled(val enabled: Boolean) : VideoPlayerUiEvent

    /**
     * Applies a video-effects (filters) config to the session — the LIVE drag
     * leg: uiState + debounced engine sync only, no per-frame disk write.
     * Persist lands via [SetVideoEffectsSettled].
     */
    data class SetVideoEffects(val effects: VideoEffectsConfig) : VideoPlayerUiEvent

    /**
     * The filters sheet's drag-settle leg: same state write, plus the one
     * per-item persist that matters (fire-and-forget DataStore edit of the
     * per-item map). Reset chips and reset-all commit through this directly.
     */
    data class SetVideoEffectsSettled(val effects: VideoEffectsConfig) : VideoPlayerUiEvent

    /** The Rendering sheet's shader-pack pick (persist pins the per-series/item override). */
    data class SetRenderShaderPack(val pack: MpvShaderPack, val persist: Boolean) : VideoPlayerUiEvent

    /** The Rendering sheet's tone-mapping pick (same choreography as [SetRenderShaderPack]). */
    data class SetRenderToneMapping(val mapping: MpvToneMapping, val persist: Boolean) : VideoPlayerUiEvent

    /** The Rendering sheet's render-quality pick (a global mpv preference). */
    data class SetRenderQuality(val quality: MpvRenderQuality) : VideoPlayerUiEvent

    /**
     * The HDR sheet's mpv passthrough toggle (a global mpv preference —
     * global-only-pick choreography: the session lens bridges the pick to the
     * live config rebuild, then the DataStore persist lands).
     */
    data class SetMpvHdrPassthrough(val enabled: Boolean) : VideoPlayerUiEvent

    /**
     * The HDR sheet's ExoPlayer tone-mapping pick (a global exo preference —
     * the output posture is applied on the next playback).
     */
    data class SetExoHdrToneMapping(val mode: ExoHdrToneMappingMode) : VideoPlayerUiEvent

    /** "Inherit (follow global)": clears the persisted render override + the session lens. */
    data object ClearRenderOverride : VideoPlayerUiEvent

    /** Cycles the session-scoped deinterlace override AUTO→ON→OFF→AUTO. */
    data object CycleDeinterlace : VideoPlayerUiEvent

    /** Cancels the pending autoplay countdown (Up Next overlay). */
    data object CancelAutoplay : VideoPlayerUiEvent

    /** Answers the "Still watching?" confirm overlay with "keep going" (feature 1.3). */
    data object StillWatchingContinue : VideoPlayerUiEvent

    /** Answers the "Still watching?" confirm overlay with Stop (or its countdown expired). */
    data object StillWatchingStop : VideoPlayerUiEvent

    /** One second elapsed on the visible confirm overlay (its auto-dismiss tick). */
    data object StillWatchingTick : VideoPlayerUiEvent

    /** Flips the autoplay-next-episode preference (Up Next card toggle). */
    data class SetVideoAutoplayNext(val enabled: Boolean) : VideoPlayerUiEvent

    /** Sets the SyncPlay group repeat mode. */
    data class SetSyncPlayRepeatMode(val mode: SyncPlayRepeatMode) : VideoPlayerUiEvent

    /** Sets the SyncPlay group shuffle mode. */
    data class SetSyncPlayShuffleMode(val mode: SyncPlayShuffleMode) : VideoPlayerUiEvent

    /** Loads one season's episode list (episode sheet season click). */
    data class LoadSeasonEpisodes(val seasonId: String) : VideoPlayerUiEvent
}

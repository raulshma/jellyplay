package com.raulshma.jellyplay.core.model

import androidx.compose.runtime.Immutable
import kotlinx.serialization.Serializable

/**
 * The video-playback preference aggregates: the logical VideoPlayer domain
 * and the playback settings screens' slice (ADR-0017's hub + leaves).
 */

@Immutable
@Serializable
data class VideoPlayerPreferences(
    val preferredPlayer: PlayerType = PlayerType.EXO_PLAYER,
    val decoderMode: DecoderMode = DecoderMode.HW_PREFERRED,
    val audioPassthrough: Boolean = false,
    val frameRateMatching: Boolean = false,
    /**
     * Granular refresh-rate / resolution switching mode. Supersedes
     * [frameRateMatching] (which stays as a legacy boolean alias: `true` ≈
     * [RefreshRateMode.FRAME_RATE_ONLY]). When both are set, this mode wins.
     */
    val refreshRateMode: RefreshRateMode = RefreshRateMode.OFF,
    val videoSeekDurationMs: Long = 10_000L,
    val videoDefaultOrientation: OrientationMode = OrientationMode.SENSOR_LANDSCAPE,
    val videoControlsTimeoutMs: Long = 5_000L,
    val videoGestureMode: GestureMode = GestureMode.ALL,
    val videoHoldSpeedEnabled: Boolean = true,
    val videoHoldSpeedMultiplier: Float = 2.0f,
    val videoDefaultSpeed: Float = 1.0f,
    val videoDefaultAspectRatio: String = "AUTO",
    val videoAutoplayNext: Boolean = true,
    val trailerAutoplay: Boolean = true,
    val videoSwipeSeekMaxMs: Long = 120_000L,
    val videoRememberBrightness: Boolean = true,
    val videoBrightnessLevel: Float = 0.5f,
    val videoGestureIndicatorSide: GestureIndicatorSide = GestureIndicatorSide.OPPOSITE,
    val trickplayEnabled: Boolean = true,
    val trickplayOnSeekGesture: Boolean = true,
    val videoEpisodeBrowserEnabled: Boolean = true,
    val videoShowPlaybackMetadata: Boolean = true,
    val videoPreloadBufferSize: PreloadBufferSize = PreloadBufferSize.MEDIUM,
    val videoCacheSizeMb: Int = 1024,
    val keepScreenOnDuringVideo: Boolean = true,
    val showTimeRemaining: Boolean = false,
    val pauseOnAudioFocusLoss: Boolean = true,
    val volumeBoostEnabled: Boolean = false,
    val volumeBoostGain: Int = 0,
    val backgroundVideoAudioEnabled: Boolean = false,
    val autoPlayCountdownSec: Int = 10,
    val reduceMotionEnabled: Boolean = false,
    val preferAudioDescription: Boolean = false,
    val highContrastSubtitles: Boolean = false,
    val blueLightFilterEnabled: Boolean = false,
    val blueLightFilterStrength: Float = 0.3f,
    val tvZoomModePercent: Float = 0f,
    val mpvConfig: MpvEngineConfig = MpvEngineConfig(),
    val libVlcConfig: LibVlcEngineConfig = LibVlcEngineConfig(),
    val exoPlayerConfig: ExoPlayerEngineConfig = ExoPlayerEngineConfig(),
)

// ---------------------------------------------------------------------------
// Per-screen preference slices.
//
// The logical-domain aggregates group fields by *logical domain* but several
// settings screens read fields that span domains (e.g. the Playback screen
// shows casting + DVR + syncplay + video settings; the Appearance screen shows
// theme + home layout + newsletter settings). Each slice below is the *exact*
// set of fields one settings sub-screen reads, so collecting it recomposes
// only when one of that screen's fields changes. Field names deliberately
// match the legacy `UserPreferences` aggregate these slices were carved from:
// that keeps the screen bodies (`preferences.X`) untouched by the carve-up.
//
// A field that two screens both display (e.g. `dialogueBoostEnabled` appears
// on both Playback and Audio) is projected into both slices. A write to such
// a field legitimately recomposes both screens; `distinctUntilChanged` keeps
// each slice de-duplicated.
// ---------------------------------------------------------------------------

/** Fields read by the playback settings screens (the hub + its leaves, ADR-0017). */
@Immutable
@Serializable
data class PlaybackPreferences(
    val preferredPlayer: PlayerType = PlayerType.EXO_PLAYER,
    /** Which third-party app the EXTERNAL arm hands off to (chooser when unset). */
    val preferredExternalPlayer: ExternalPlayerApp = ExternalPlayerApp.SYSTEM_CHOOSER,
    val decoderMode: DecoderMode = DecoderMode.HW_PREFERRED,
    val audioPassthrough: Boolean = false,
    /**
     * The per-codec passthrough allow-list under the master
     * [audioPassthrough] toggle — a codec left out is neither bitstreamed
     * nor advertised for direct play (the server transcodes it to an
     * allowed codec instead).
     */
    val audioPassthroughCodecs: Set<AudioPassthroughCodec> = AudioPassthroughCodec.ALL,
    /** The speaker-layout cap applied by every engine (`AUTO` = uncapped). */
    val maxAudioChannels: MaxAudioChannelsEnum = MaxAudioChannelsEnum.AUTO,
    /**
     * Stereo-downmix loudness compensation in dB (0–12); 0 = off. Feeds the
     * loudness-enhancer gain on engines that expose one.
     */
    val downmixBoostDb: Float = 0f,
    /**
     * The ADVISORY "allow spatial audio" toggle (Android-only) — see
     * AudioEffectsConfig.spatialAudioEnabled (MediaEngine.kt) for the full
     * rationale. Capability reporting:
     * [com.raulshma.jellyplay.feature.player.video.engine.EngineCapabilities.supportsSpatialAudio].
     */
    val spatialAudioEnabled: Boolean = false,
    /** Qualifies [spatialAudioEnabled] to headphone-class outputs only. */
    val spatialAudioOnlyHeadphones: Boolean = true,
    /**
     * ExoPlayer `DefaultLoadControl` `bufferForPlaybackMs` (250–5 000 ms) —
     * a direct engine input, not a ceiling: a user-explicit value applies
     * verbatim after the store's clamp. Default 1 000 preserves the engine's
     * historical hardcoded value.
     */
    val exoInitialBufferMs: Int = 1_000,
    /** ExoPlayer `bufferForPlaybackAfterRebufferMs` (500–10 000 ms). Default 3 000. */
    val exoRebufferMs: Int = 3_000,
    /** ExoPlayer target buffer in MB; `0` = AUTO (engine default `-1`). Explicit values clamp to 5–512. */
    val exoTargetBufferMb: Int = 0,
    /** Whether the back buffer is retained regardless of keyframe boundaries. Default false. */
    val exoRetainBackBuffer: Boolean = false,
    val frameRateMatching: Boolean = false,
    /**
     * Granular refresh-rate / resolution switching mode. Supersedes
     * [frameRateMatching] (which stays as a legacy boolean alias: `true` ≈
     * [RefreshRateMode.FRAME_RATE_ONLY]). When both are set, this mode wins.
     */
    val refreshRateMode: RefreshRateMode = RefreshRateMode.OFF,
    val videoSeekDurationMs: Long = 10_000L,
    val videoDefaultOrientation: OrientationMode = OrientationMode.SENSOR_LANDSCAPE,
    val videoControlsTimeoutMs: Long = 5_000L,
    /**
     * Pausing must not summon the control overlay. Default **off**; on, only
     * the summons is suppressed (an already-visible overlay keeps its
     * auto-hide timeout).
     */
    val videoHideOsdOnPause: Boolean = false,
    val videoGestureMode: GestureMode = GestureMode.ALL,
    /**
     * The whole player input mapping (touch / wheel / keyboard / D-pad rows)
     * — the binding editor reads it here; the demoted [videoGestureMode] is
     * the mass-preset record beside it.
     */
    val videoInputBindings: PlayerInputMap = PlayerInputDefaults.defaultMap(),
    /**
     * double-tap-and-hold continuous seek in the seek zones
     * (default ON; off = legacy long-press hold-speed everywhere).
     */
    val videoDoubleTapHoldSeekEnabled: Boolean = true,
    val videoHoldSpeedEnabled: Boolean = true,
    val videoHoldSpeedMultiplier: Float = 2.0f,
    val videoDefaultSpeed: Float = 1.0f,
    val videoDefaultAspectRatio: String = "AUTO",
    val videoAutoplayNext: Boolean = true,
    /** Back-to-back autoplay cap; `0` = unlimited. Mirrors `VideoPlayerSlice.autoplayEpisodeLimit`. */
    val autoplayEpisodeLimit: Int = 0,
    /** Show the next-episode details card after an episode finishes (default on). */
    val showNextEpisodeDetailsAfterFinish: Boolean = true,
    val trailerAutoplay: Boolean = true,
    val cinemaModeEnabled: Boolean = false,
    /**
     * Trailer-then-feature (opt-in): for MOVIE plays with a trailer available,
     * the session queue is seeded with the trailer before the feature. Default
     * off — today's feature-first behavior.
     */
    val playTrailerBeforeMovie: Boolean = false,
    /**
     * "Still watching?" confirm prompt: which trigger arms are on
     * (see [StillWatchingMode]). The rows ride the autoplay toggle.
     */
    val stillWatchingMode: StillWatchingMode = StillWatchingMode.OFF,
    /** The episode arm's threshold — consecutive auto-played episodes; 0 = off. */
    val stillWatchingEpisodeThreshold: Int = 0,
    val videoSwipeSeekMaxMs: Long = 120_000L,
    val videoRememberBrightness: Boolean = true,
    val videoBrightnessLevel: Float = 0.5f,
    val videoGestureIndicatorSide: GestureIndicatorSide = GestureIndicatorSide.OPPOSITE,
    val videoSkipBackOnResumeMs: Long = 0L,
    val videoPassOutProtectionHours: Int = 0,
    val trickplayEnabled: Boolean = true,
    val trickplayOnSeekGesture: Boolean = true,
    /** The trickplay preview's presentation: bubble, filmstrip or fullscreen. Default BUBBLE. */
    val trickplayMode: TrickplayMode = TrickplayMode.BUBBLE,
    val segmentBehaviors: Map<MediaSegmentType, SegmentBehavior> = SegmentBehavior.DEFAULT_BEHAVIORS,
    /**
     * Per-type auto-skip delay (ms) added on top of a segment's start before
     * an AUTO_SKIP behavior fires; all zero by default (skip at start).
     * Only consulted for types whose [segmentBehaviors] entry is AUTO_SKIP.
     */
    val segmentSkipDelaysMs: Map<MediaSegmentType, Long> = MediaSegmentType.DEFAULT_SKIP_DELAYS_MS,
    /** Skip-on-forward-seek. Default off — see `VideoPlayerSlice`. */
    val skipSegmentsOnSeek: Boolean = false,
    /** Seconds before item end that the "Next up" button appears (5–120). Default 30. */
    val nextUpButtonPrerollSec: Int = 30,
    /** Player control-overlay enter/exit animations. Default on — see `VideoPlayerSlice`. */
    val videoOverlayAnimations: Boolean = true,
    /** "Restart" resume-chip display duration (0–10 000); 0 = never show. Default 3 000. */
    val videoResumeChipMs: Long = 3_000L,
    /** The center prev/play/next cluster. Default on. */
    val videoShowPrevNextButtons: Boolean = true,
    /** Picture-in-Picture button in the player control bar. Default on. */
    val videoPipButtonEnabled: Boolean = true,
    /** Jump-to-last-position (seek undo) button in the player control bar. Default on. */
    val videoJumpBackButtonEnabled: Boolean = true,
    /** Desktop-only: auto-enter floating mini-PiP when the window loses focus or minimizes during playback. Default off. */
    val desktopAutoPipOnFocusLoss: Boolean = false,
    /** Seconds of continuous pause before the Pause Details overlay fades in (0–60; 0 = immediate). */
    val pauseDetailsDelaySeconds: Int = 0,
    /** When true, tapping anywhere on the Pause Details overlay resumes playback immediately. */
    val pauseDetailsTapToResume: Boolean = false,
    /** Show community and critic rating pills in the player OSD header. Default on. */
    val playerOsdRatingsEnabled: Boolean = true,
    /** Show a 5-second content rating & advisory banner at playback start. Default off. */
    val playbackAdvisoryCardEnabled: Boolean = false,
    /** In-player playback diagnostics telemetry HUD & buffering pill. Default off. */
    val videoPlaybackDiagnostics: Boolean = false,
    /** Brightness/volume swipe-curve sensitivity. Default DEFAULT. */
    val videoSwipeSensitivity: PlayerSwipeSensitivity = PlayerSwipeSensitivity.DEFAULT,
    /** Gesture-overlay dismiss delay (200–2 000). Default 800. */
    val videoGestureOverlayLingerMs: Long = 800L,
    /** The center double-tap zone's action. Default AUTO. */
    val videoCenterDoubleTapAction: PlayerCenterDoubleTapAction = PlayerCenterDoubleTapAction.AUTO,
    /** The left/right double-tap zone split. Default DEFAULT (35/65). */
    val videoDoubleTapZoneBias: PlayerDoubleTapZoneBias = PlayerDoubleTapZoneBias.DEFAULT,
    /** The hold-speed pill's chrome. Default DEFAULT. */
    val videoHoldSpeedPillStyle: PlayerHoldSpeedPillStyle = PlayerHoldSpeedPillStyle.DEFAULT,
    /** The seek bar's thickness. Default DEFAULT. */
    val videoSeekBarStyle: PlayerSeekBarStyle = PlayerSeekBarStyle.DEFAULT,
    /** The seek bar's buffered bands. Default on. */
    val videoShowBufferedRange: Boolean = true,
    /** The seek bar's chapter markers. Default on. */
    val videoShowChapterMarkers: Boolean = true,
    /** Hides the seek bar's elapsed/total labels (minimal mode). Default off. */
    val videoHideSeekTimestamps: Boolean = false,
    /** The buffered-percentage readout beside the seek bar's time row. Default off. */
    val videoShowBufferPercent: Boolean = false,
    /** The seek-scrub preview's target timestamp. Default on. */
    val videoSeekPreviewTime: Boolean = true,
    /** The active-engine chip in the player's top bar. Default off. */
    val videoShowEngineBadge: Boolean = false,
    /** The episode browser filters fully-watched episodes. Default off. */
    val videoEpisodeBrowserHideWatched: Boolean = false,
    // ── The second QoL batch: transport/HUD cadence + preset families. ──
    /** The TV controls-auto-hide timeout multiplier over the base pref. Default X2 (the long-standing fold). */
    val videoTvTimeoutScale: TvTimeoutScale = TvTimeoutScale.X2,
    /** The hardware-keyboard modifier seek-step ladder family. Default DEFAULT (VLC's ladder). */
    val videoKeyboardSeekPreset: KeyboardSeekPreset = KeyboardSeekPreset.DEFAULT,
    /** The double-tap-and-hold repeat cadence family. Default DEFAULT. */
    val videoHoldSeekCadence: HoldSeekCadence = HoldSeekCadence.DEFAULT,
    /** The hold-speed pill's clearance above the bottom controls. Default DEFAULT (180dp). */
    val videoSpeedPillClearance: SpeedPillClearance = SpeedPillClearance.DEFAULT,
    /** The pause-details panel's fade durations. Default DEFAULT (200/300ms). */
    val videoPauseFadeStyle: PauseFadeStyle = PauseFadeStyle.DEFAULT,
    /** The control button clusters' arrangement. Default DEFAULT. */
    val videoControlLayout: ControlLayout = ControlLayout.DEFAULT,
    /** The pinch-zoom ceiling. Default X3 (the long-standing 1..3 clamp). */
    val videoMaxZoom: MaxZoom = MaxZoom.X3,
    /** The engine's position-poll cadence family. Default DEFAULT (250/1000ms). */
    val videoPollCadence: PollCadence = PollCadence.DEFAULT,
    /** Sleep-timer cancel-confirm threshold in minutes (1–30). Default 5. */
    val videoSleepConfirmMinutes: Int = 5,
    /** Allow the ambient backdrop under the FILL aspect override. Default off. */
    val videoAmbientUnderFill: Boolean = false,
    /** The buffering spinner's display rule. Default DEFAULT. */
    val videoBufferingVeil: BufferingVeil = BufferingVeil.DEFAULT,
    /** The speed sheet's chip preset family. Default DEFAULT (the full ladder). */
    val videoSpeedPresetSet: SpeedPresetSet = SpeedPresetSet.DEFAULT,
    /** Skip autoplay-next while the connection is metered. Default off. */
    val videoAutoplayWifiOnly: Boolean = false,
    /** The first BACK shows an in-player exit confirmation. Default off. */
    val videoConfirmExit: Boolean = false,
    /**
     * The skip-intro/segment invitation countdown length (3–30 s), or
     * [SKIP_PROMPT_WHOLE_SEGMENT_MS] to keep the button up for the whole
     * segment (no countdown — the pre-timed-prompt behavior).
     */
    val skipPromptDurationMs: Long = 10_000L,
    val videoEpisodeBrowserEnabled: Boolean = true,
    val videoShowPlaybackMetadata: Boolean = true,
    val videoPreloadBufferSize: PreloadBufferSize = PreloadBufferSize.MEDIUM,
    val videoCacheSizeMb: Int = 1024,
    val keepScreenOnDuringVideo: Boolean = true,
    val showTimeRemaining: Boolean = false,
    val pauseOnAudioFocusLoss: Boolean = true,
    val duckOnTransientFocusLoss: Boolean = false,
    /**
     * (opt-in, Android-only machinery): resume playback when
     * headphones reconnect, but ONLY for the pause the becoming-noisy event
     * itself made, and only within its freshness window (see
     * `HeadsetResumePolicy` in core:data). Default off.
     */
    val videoResumeOnHeadsetPlug: Boolean = false,
    val dialogueBoostEnabled: Boolean = false,
    val dialogueBoostStrength: EffectStrength = EffectStrength.MODERATE,
    val audioDelayMs: Long = 0L,
    val backgroundVideoAudioEnabled: Boolean = false,
    /**
     * Whether leaving the player during playback auto-enters picture-in-picture.
     * Default `true`; off makes Home/recents background the app normally.
     * Manual PiP entry via the controls button is unaffected. Android-only
     * surface (no desktop PiP).
     */
    val autoEnterPip: Boolean = true,
    val autoPlayCountdownSec: Int = 10,
    /** What happens to an interrupted session on cold start (OFF / ASK / AUTO). Default ASK. */
    val sessionRestoreMode: SessionRestoreMode = SessionRestoreMode.ASK,
    /** Offer to delete the watched movie file after playback finishes. Default off. */
    val offerDeleteAfterPlaybackMovies: Boolean = false,
    /** Offer to delete the watched episode file after playback finishes. Default off. */
    val offerDeleteAfterPlaybackEpisodes: Boolean = false,
    /** The user-authored device-profile JSON merged over the server's transcode decision. Empty = nothing. */
    val customDeviceProfileJson: String = "",
    val incognitoModeEnabled: Boolean = false,
    val showClockInPlayer: Boolean = false,
    /** Ambient blur: the paused frame blurs behind the pause surface. Default off. */
    val ambientBlurEnabled: Boolean = false,
    val tvZoomModePercent: Float = 0f,
    /** How bitmap subtitle (PGS/VobSub) planes scale onto the frame. Default FIT. */
    val bitmapSubtitleScaleMode: BitmapSubtitleScaleMode = BitmapSubtitleScaleMode.FIT,
    /** What replaces the video after a long pause. Default OFF (keep the paused frame). */
    val pauseScreensaverMode: PauseScreensaverMode = PauseScreensaverMode.OFF,
    /** Minutes of pause before the pause screensaver arms (1–60). Default 5. */
    val pauseScreensaverAfterMinutes: Int = 5,
    /** Whether the pause surface shows item details. Default off. */
    val pauseDetailsEnabled: Boolean = false,
    val streamingQuality: StreamingQuality = StreamingQuality.AUTO,
    /**
     * The device performance profile — a ceiling layered over the user's
     * explicit quality settings (issue #186): AUTO resolves to the detected
     * device tier, LOW / MEDIUM / HIGH pin it. Profiles never change a saved
     * quality; the stricter of profile and user cap wins. Default AUTO —
     * neutral until detection runs.
     */
    val videoPerformanceProfile: VideoPerformanceProfile = VideoPerformanceProfile.AUTO,
    /**
     * The delivery method (Auto / Force Direct Play / Force Transcode). It
     * governs whether the quality cap applies at all, so the Settings row
     * renders it beside the quality/transcode cluster. Default AUTO — the
     * legacy `force_direct_play` migration no longer forces DIRECT_PLAY on
     * absent keys (Issue #1).
     */
    val playbackMode: PlaybackMode = PlaybackMode.AUTO,
    /** The HDR delivery posture for direct play (which HDR family may reach the display). Default AUTO. */
    val hdrFormatPreference: HdrFormatPreference = HdrFormatPreference.AUTO,
    /** Force transcode for sources taller than this height in px; `0` = off. */
    val forceTranscodeAboveHeight: Int = 0,
    /** The preferred video codec when the server transcodes. Default AUTO (server decides). */
    val preferredTranscodeVideoCodec: TranscodeVideoCodecPreference = TranscodeVideoCodecPreference.AUTO,
    /** The preferred audio codec when the server transcodes. Default AUTO (server decides). */
    val preferredTranscodeAudioCodec: TranscodeAudioCodecPreference = TranscodeAudioCodecPreference.AUTO,
    /**
     * The home-network streaming quality as the persisted enum NAME
     * ([StreamingQuality] vocabulary). Default "AUTO". Stored by
     * `NetworkOfflineStore`; rendered beside the transcode cluster.
     */
    val homeStreamingQuality: String = "AUTO",
    val liveStreamOption: LiveStreamOption = LiveStreamOption.AUTO,
    /** Which copy plays when a download and a reachable server both exist. */
    val offlinePlaybackPreference: OfflinePlaybackPreference = OfflinePlaybackPreference.PREFER_DOWNLOADED,
    /** mpv `tone-mapping` curve family (HDR→SDR). Default AUTO. */
    val mpvToneMappingCurve: MpvToneMappingCurve = MpvToneMappingCurve.AUTO,
    /** mpv deband strength (OFF / LIGHT / MEDIUM / HEAVY). Default OFF. */
    val mpvDebandMode: MpvDebandMode = MpvDebandMode.OFF,
    /** mpv motion interpolation. Default off. */
    val mpvMotionInterpolation: Boolean = false,
    /** Raw `input.conf`-style key bindings text for mpv; empty applies nothing. */
    val mpvInputConf: String = "",
    /** Custom on-screen button definitions; empty applies nothing. */
    val mpvCustomButtons: String = "",
    val mpvConfig: MpvEngineConfig = MpvEngineConfig(),
    val libVlcConfig: LibVlcEngineConfig = LibVlcEngineConfig(),
    val exoPlayerConfig: ExoPlayerEngineConfig = ExoPlayerEngineConfig(),
    val syncPlayJoinBehavior: SyncPlayJoinBehavior = SyncPlayJoinBehavior.ASK,
    val syncPlayToleranceMs: Long = 100L,
    val syncPlayAutoAcceptInvites: Boolean = false,
    val defaultCastingStrategy: CastingStrategy = CastingStrategy.ASK,
    val backgroundCastingEnabled: Boolean = true,
    val preferredRenderer: String? = null,
    val dvrPrePaddingMinutes: Int = 0,
    val dvrPostPaddingMinutes: Int = 0,
    val dvrRecordingQuality: String = "AUTO",
    val androidTvWatchNextEnabled: Boolean = true,
    /**
     * Per-content-type volume memory is on — one remembered level
     * per bucket (video / music / audiobook), applied at item start and
     * written on user-initiated changes. Desktop-video-backed (the app owns
     * mpv's volume scalar there); the row is capability-hidden on Android,
     * whose video volume is the system stream's.
     */
    val rememberVolumePerContentType: Boolean = true,
) {
    companion object {
        /**
         * The [skipPromptDurationMs] sentinel that keeps the skip button
         * visible for the entire segment instead of a timed countdown.
         */
        const val SKIP_PROMPT_WHOLE_SEGMENT_MS = 0L
    }
}

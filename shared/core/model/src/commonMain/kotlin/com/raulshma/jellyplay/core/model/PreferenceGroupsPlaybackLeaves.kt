package com.raulshma.jellyplay.core.model

import androidx.compose.runtime.Immutable
import kotlinx.serialization.Serializable

/**
 * The playback settings leaves' read models (ADR-0017's hub split): one type per leaf
 * screen carrying exactly the fields that leaf's body reads, each behind its own projection
 * lane so a leaf recomposes only on writes to its own fields. The hub (its entrance
 * summaries) and the non-screen readers stay on [PlaybackPreferences], which is assembled
 * from these same families — a field's slice mapping is written once (ADR-0020). Field
 * names, types and defaults match [PlaybackPreferences] on purpose: the leaf bodies keep
 * reading `preferences.X` untouched. Types are listed in the hub's entrance order.
 */

/**
 * Fields read by `PlaybackBasicsScreen`: the general playback, autoplay-next, resume and
 * pause-screensaver rows.
 */
@Immutable
@Serializable
data class PlaybackBasicsPreferences(
    val preferredPlayer: PlayerType = PlayerType.EXO_PLAYER,
    val videoSeekDurationMs: Long = 10_000L,
    val videoControlsTimeoutMs: Long = 5_000L,
    val videoHideOsdOnPause: Boolean = false,
    val videoDefaultSpeed: Float = 1.0f,
    val videoDefaultAspectRatio: String = "AUTO",
    val videoAutoplayNext: Boolean = true,
    val autoplayEpisodeLimit: Int = 0,
    val showNextEpisodeDetailsAfterFinish: Boolean = true,
    val trailerAutoplay: Boolean = true,
    val cinemaModeEnabled: Boolean = false,
    val playTrailerBeforeMovie: Boolean = false,
    val stillWatchingMode: StillWatchingMode = StillWatchingMode.OFF,
    val stillWatchingEpisodeThreshold: Int = 0,
    val videoRememberBrightness: Boolean = true,
    val videoBrightnessLevel: Float = 0.5f,
    val videoSkipBackOnResumeMs: Long = 0L,
    val videoPassOutProtectionHours: Int = 0,
    val trickplayEnabled: Boolean = true,
    val trickplayMode: TrickplayMode = TrickplayMode.BUBBLE,
    val videoAutoplayWifiOnly: Boolean = false,
    val videoConfirmExit: Boolean = false,
    val videoEpisodeBrowserEnabled: Boolean = true,
    val videoShowPlaybackMetadata: Boolean = true,
    val videoPreloadBufferSize: PreloadBufferSize = PreloadBufferSize.MEDIUM,
    val videoCacheSizeMb: Int = 1024,
    val keepScreenOnDuringVideo: Boolean = true,
    val showTimeRemaining: Boolean = false,
    val pauseOnAudioFocusLoss: Boolean = true,
    val duckOnTransientFocusLoss: Boolean = false,
    val videoResumeOnHeadsetPlug: Boolean = false,
    val backgroundVideoAudioEnabled: Boolean = false,
    val autoEnterPip: Boolean = true,
    val autoPlayCountdownSec: Int = 10,
    val sessionRestoreMode: SessionRestoreMode = SessionRestoreMode.ASK,
    val offerDeleteAfterPlaybackMovies: Boolean = false,
    val offerDeleteAfterPlaybackEpisodes: Boolean = false,
    val incognitoModeEnabled: Boolean = false,
    val showClockInPlayer: Boolean = false,
    val ambientBlurEnabled: Boolean = false,
    val pauseScreensaverMode: PauseScreensaverMode = PauseScreensaverMode.OFF,
    val pauseScreensaverAfterMinutes: Int = 5,
    val pauseDetailsEnabled: Boolean = false,
    val androidTvWatchNextEnabled: Boolean = true,
    val rememberVolumePerContentType: Boolean = true,
)

/**
 * Fields read by `PlaybackControlsScreen`: gestures, hold-speed, seek steps and
 * orientation.
 */
@Immutable
@Serializable
data class PlaybackControlsPreferences(
    val videoDefaultOrientation: OrientationMode = OrientationMode.SENSOR_LANDSCAPE,
    val videoGestureMode: GestureMode = GestureMode.ALL,
    val videoDoubleTapHoldSeekEnabled: Boolean = true,
    val videoHoldSpeedEnabled: Boolean = true,
    val videoHoldSpeedMultiplier: Float = 2.0f,
    val videoSwipeSeekMaxMs: Long = 120_000L,
    val videoGestureIndicatorSide: GestureIndicatorSide = GestureIndicatorSide.OPPOSITE,
    val trickplayOnSeekGesture: Boolean = true,
    val videoKeyboardSeekPreset: KeyboardSeekPreset = KeyboardSeekPreset.DEFAULT,
    val videoHoldSeekCadence: HoldSeekCadence = HoldSeekCadence.DEFAULT,
)

/**
 * Fields read by `PlayerChromeSettingsScreen`: the overlay, seek bar, speed pill, zoom and
 * HUD families.
 */
@Immutable
@Serializable
data class PlaybackPlayerChromePreferences(
    val videoOverlayAnimations: Boolean = true,
    val videoResumeChipMs: Long = 3_000L,
    val videoShowPrevNextButtons: Boolean = true,
    val videoPipButtonEnabled: Boolean = true,
    val videoJumpBackButtonEnabled: Boolean = true,
    val desktopAutoPipOnFocusLoss: Boolean = false,
    val pauseDetailsDelaySeconds: Int = 0,
    val pauseDetailsTapToResume: Boolean = false,
    val playerOsdRatingsEnabled: Boolean = true,
    val playbackAdvisoryCardEnabled: Boolean = false,
    val videoPlaybackDiagnostics: Boolean = false,
    val videoSwipeSensitivity: PlayerSwipeSensitivity = PlayerSwipeSensitivity.DEFAULT,
    val videoGestureOverlayLingerMs: Long = 800L,
    val videoCenterDoubleTapAction: PlayerCenterDoubleTapAction = PlayerCenterDoubleTapAction.AUTO,
    val videoDoubleTapZoneBias: PlayerDoubleTapZoneBias = PlayerDoubleTapZoneBias.DEFAULT,
    val videoHoldSpeedPillStyle: PlayerHoldSpeedPillStyle = PlayerHoldSpeedPillStyle.DEFAULT,
    val videoSeekBarStyle: PlayerSeekBarStyle = PlayerSeekBarStyle.DEFAULT,
    val videoShowBufferedRange: Boolean = true,
    val videoShowChapterMarkers: Boolean = true,
    val videoHideSeekTimestamps: Boolean = false,
    val videoShowBufferPercent: Boolean = false,
    val videoSeekPreviewTime: Boolean = true,
    val videoShowEngineBadge: Boolean = false,
    val videoEpisodeBrowserHideWatched: Boolean = false,
    val videoTvTimeoutScale: TvTimeoutScale = TvTimeoutScale.X2,
    val videoSpeedPillClearance: SpeedPillClearance = SpeedPillClearance.DEFAULT,
    val videoPauseFadeStyle: PauseFadeStyle = PauseFadeStyle.DEFAULT,
    val videoControlLayout: ControlLayout = ControlLayout.DEFAULT,
    val videoMaxZoom: MaxZoom = MaxZoom.X3,
    val videoPollCadence: PollCadence = PollCadence.DEFAULT,
    val videoSleepConfirmMinutes: Int = 5,
    val videoAmbientUnderFill: Boolean = false,
    val videoBufferingVeil: BufferingVeil = BufferingVeil.DEFAULT,
    val videoSpeedPresetSet: SpeedPresetSet = SpeedPresetSet.DEFAULT,
    val tvZoomModePercent: Float = 0f,
    val bitmapSubtitleScaleMode: BitmapSubtitleScaleMode = BitmapSubtitleScaleMode.FIT,
)

/**
 * Fields read by `PlaybackVideoQualityScreen`: decoders, passthrough, transcoding,
 * streaming quality and the performance profile.
 */
@Immutable
@Serializable
data class PlaybackVideoQualityPreferences(
    val decoderMode: DecoderMode = DecoderMode.HW_PREFERRED,
    val audioPassthrough: Boolean = false,
    val audioPassthroughCodecs: Set<AudioPassthroughCodec> = AudioPassthroughCodec.ALL,
    val maxAudioChannels: MaxAudioChannelsEnum = MaxAudioChannelsEnum.AUTO,
    val downmixBoostDb: Float = 0f,
    val spatialAudioEnabled: Boolean = false,
    val spatialAudioOnlyHeadphones: Boolean = true,
    val refreshRateMode: RefreshRateMode = RefreshRateMode.OFF,
    val dialogueBoostEnabled: Boolean = false,
    val dialogueBoostStrength: EffectStrength = EffectStrength.MODERATE,
    val audioDelayMs: Long = 0L,
    val customDeviceProfileJson: String = "",
    val streamingQuality: StreamingQuality = StreamingQuality.AUTO,
    val videoPerformanceProfile: VideoPerformanceProfile = VideoPerformanceProfile.AUTO,
    val playbackMode: PlaybackMode = PlaybackMode.AUTO,
    val hdrFormatPreference: HdrFormatPreference = HdrFormatPreference.AUTO,
    val forceTranscodeAboveHeight: Int = 0,
    val preferredTranscodeVideoCodec: TranscodeVideoCodecPreference = TranscodeVideoCodecPreference.AUTO,
    val preferredTranscodeAudioCodec: TranscodeAudioCodecPreference = TranscodeAudioCodecPreference.AUTO,
    val homeStreamingQuality: String = "AUTO",
    val liveStreamOption: LiveStreamOption = LiveStreamOption.AUTO,
    val offlinePlaybackPreference: OfflinePlaybackPreference = OfflinePlaybackPreference.PREFER_DOWNLOADED,
)

/**
 * Fields read by `PlayerEngineSettingsScreen`: the engine picker and the per-engine config
 * fields.
 */
@Immutable
@Serializable
data class PlaybackEnginePreferences(
    val preferredPlayer: PlayerType = PlayerType.EXO_PLAYER,
    val preferredExternalPlayer: ExternalPlayerApp = ExternalPlayerApp.SYSTEM_CHOOSER,
    val mpvToneMappingCurve: MpvToneMappingCurve = MpvToneMappingCurve.AUTO,
    val mpvDebandMode: MpvDebandMode = MpvDebandMode.OFF,
    val mpvMotionInterpolation: Boolean = false,
    val mpvInputConf: String = "",
    val mpvCustomButtons: String = "",
    val mpvConfig: MpvEngineConfig = MpvEngineConfig(),
    val libVlcConfig: LibVlcEngineConfig = LibVlcEngineConfig(),
    val exoPlayerConfig: ExoPlayerEngineConfig = ExoPlayerEngineConfig(),
)

/**
 * Fields read by `MediaSegmentSettingsScreen`: media-segment behaviors, skip delays and the
 * skip prompt.
 */
@Immutable
@Serializable
data class PlaybackSegmentPreferences(
    val segmentBehaviors: Map<MediaSegmentType, SegmentBehavior> = SegmentBehavior.DEFAULT_BEHAVIORS,
    val segmentSkipDelaysMs: Map<MediaSegmentType, Long> = MediaSegmentType.DEFAULT_SKIP_DELAYS_MS,
    val skipSegmentsOnSeek: Boolean = false,
    val nextUpButtonPrerollSec: Int = 30,
    val skipPromptDurationMs: Long = 10_000L,
)

/**
 * Fields read by `SyncPlayCastingSettingsScreen`: the SyncPlay trio and the casting trio.
 */
@Immutable
@Serializable
data class PlaybackSyncPlayCastingPreferences(
    val syncPlayJoinBehavior: SyncPlayJoinBehavior = SyncPlayJoinBehavior.ASK,
    val syncPlayToleranceMs: Long = 100L,
    val syncPlayAutoAcceptInvites: Boolean = false,
    val defaultCastingStrategy: CastingStrategy = CastingStrategy.ASK,
    val backgroundCastingEnabled: Boolean = true,
    val preferredRenderer: String? = null,
)

/**
 * Fields read by `LiveTvDvrSettingsScreen`: the DVR padding and recording-quality trio.
 */
@Immutable
@Serializable
data class PlaybackLiveTvDvrPreferences(
    val dvrPrePaddingMinutes: Int = 0,
    val dvrPostPaddingMinutes: Int = 0,
    val dvrRecordingQuality: String = "AUTO",
)

package com.raulshma.jellyplay.core.datastore.settings

import com.raulshma.jellyplay.core.datastore.appearance.AppearanceSlice
import com.raulshma.jellyplay.core.datastore.audio.AudioSlice
import com.raulshma.jellyplay.core.datastore.audioeffects.AudioEffectsSlice
import com.raulshma.jellyplay.core.datastore.downloads.DownloadsSlice
import com.raulshma.jellyplay.core.datastore.engine.PlayerEngineSlice
import com.raulshma.jellyplay.core.datastore.experimental.ExperimentalSlice
import com.raulshma.jellyplay.core.datastore.home.HomeDiscoverySlice
import com.raulshma.jellyplay.core.datastore.library.LibrarySlice
import com.raulshma.jellyplay.core.datastore.navigation.NavigationSlice
import com.raulshma.jellyplay.core.datastore.network.NetworkOfflineSlice
import com.raulshma.jellyplay.core.datastore.notification.NotificationSlice
import com.raulshma.jellyplay.core.datastore.playback.PlaybackSlice
import com.raulshma.jellyplay.core.datastore.screensaver.ScreensaverSlice
import com.raulshma.jellyplay.core.datastore.security.SecuritySlice
import com.raulshma.jellyplay.core.datastore.subtitle.SubtitleSlice
import com.raulshma.jellyplay.core.datastore.syncplaycast.SyncPlayCastSlice
import com.raulshma.jellyplay.core.datastore.videoplayer.VideoPlayerSlice
import com.raulshma.jellyplay.core.datastore.volume.VolumeProfileSlice
import com.raulshma.jellyplay.core.model.PlaybackPreferences

/**
 * Tuple-carrier data classes for the nested `combine(...)` calls in
 * [PreferenceProjections]. Each bundles the slices one half of a nested
 * combine produces, so a projection that reads more than Flow's 5-arg
 * combine arity can be built in two stages.
 *
 * Extracted into their own file so the "which slices feed which combine
 * half" plumbing — which changes only when a projection's combine shape
 * changes — is separate from the projection field-sets in
 * [PreferenceProjections], which change when a screen's field set changes.
 * That keeps [PreferenceProjections] from being edited for two unrelated
 * reasons (Divergent Change).
 *
 * `internal` rather than `private`: the carriers are implementation details
 * of this package's read layer and are never consumed outside it.
 */
internal data class PlaybackCoreBundle(
    val playback: PlaybackSlice,
    val video: VideoPlayerSlice,
    val effects: AudioEffectsSlice,
    val subtitle: SubtitleSlice,
    val audio: AudioSlice,
    val engine: PlayerEngineSlice,
    /**
     * The network/offline slice — only the home-streaming quality rides it
     * today (the row renders beside the transcode cluster), but it is carried
     * as a slice so a second network knob on the playback screen joins for
     * free.
     */
    val network: NetworkOfflineSlice,
) {
    fun toPlaybackPreferences(sp: SyncPlayCastSlice, volume: VolumeProfileSlice) = PlaybackPreferences(
        preferredPlayer = playback.preferredPlayer,
        preferredExternalPlayer = playback.preferredExternalPlayer,
        decoderMode = playback.decoderMode,
        audioPassthrough = playback.audioPassthrough,
        audioPassthroughCodecs = playback.audioPassthroughCodecs,
        maxAudioChannels = playback.maxAudioChannels,
        downmixBoostDb = playback.downmixBoostDb,
        spatialAudioEnabled = playback.spatialAudioEnabled,
        spatialAudioOnlyHeadphones = playback.spatialAudioOnlyHeadphones,
        exoInitialBufferMs = playback.exoInitialBufferMs,
        exoRebufferMs = playback.exoRebufferMs,
        exoTargetBufferMb = playback.exoTargetBufferMb,
        exoRetainBackBuffer = playback.exoRetainBackBuffer,
        frameRateMatching = playback.frameRateMatching,
        refreshRateMode = playback.refreshRateMode,
        videoSeekDurationMs = video.videoSeekDurationMs,
        videoDefaultOrientation = video.videoDefaultOrientation,
        videoControlsTimeoutMs = video.videoControlsTimeoutMs,
        videoHideOsdOnPause = video.videoHideOsdOnPause,
        videoResumeOnHeadsetPlug = video.videoResumeOnHeadsetPlug,
        videoGestureMode = video.videoGestureMode,
        // The binding editor renders from this projection; omitting the map
        // here read as the factory default on every emission, so every editor
        // toggle snapped back while the write itself landed in the store.
        videoInputBindings = video.videoInputBindings,
        videoDoubleTapHoldSeekEnabled = video.videoDoubleTapHoldSeekEnabled,
        videoHoldSpeedEnabled = video.videoHoldSpeedEnabled,
        videoHoldSpeedMultiplier = video.videoHoldSpeedMultiplier,
        videoDefaultSpeed = video.videoDefaultSpeed,
        videoDefaultAspectRatio = video.videoDefaultAspectRatio,
        videoAutoplayNext = video.videoAutoplayNext,
        autoplayEpisodeLimit = video.autoplayEpisodeLimit,
        showNextEpisodeDetailsAfterFinish = video.showNextEpisodeDetailsAfterFinish,
        stillWatchingMode = video.stillWatchingMode,
        stillWatchingEpisodeThreshold = video.stillWatchingEpisodeThreshold,
        trailerAutoplay = video.trailerAutoplay,
        cinemaModeEnabled = video.cinemaModeEnabled,
        playTrailerBeforeMovie = video.playTrailerBeforeMovie,
        videoSwipeSeekMaxMs = video.videoSwipeSeekMaxMs,
        videoRememberBrightness = video.videoRememberBrightness,
        videoBrightnessLevel = video.videoBrightnessLevel,
        videoGestureIndicatorSide = video.videoGestureIndicatorSide,
        videoSkipBackOnResumeMs = video.videoSkipBackOnResumeMs,
        videoPassOutProtectionHours = video.videoPassOutProtectionHours,
        trickplayEnabled = video.trickplayEnabled,
        trickplayOnSeekGesture = video.trickplayOnSeekGesture,
        trickplayMode = video.trickplayMode,
        segmentBehaviors = video.segmentBehaviors,
        segmentSkipDelaysMs = video.segmentSkipDelaysMs,
        skipSegmentsOnSeek = video.skipSegmentsOnSeek,
        nextUpButtonPrerollSec = video.nextUpButtonPrerollSec,
        videoOverlayAnimations = video.videoOverlayAnimations,
        videoResumeChipMs = video.videoResumeChipMs,
        videoShowPrevNextButtons = video.videoShowPrevNextButtons,
        videoPlaybackDiagnostics = video.videoPlaybackDiagnostics,
        videoSwipeSensitivity = video.videoSwipeSensitivity,
        videoGestureOverlayLingerMs = video.videoGestureOverlayLingerMs,
        videoCenterDoubleTapAction = video.videoCenterDoubleTapAction,
        videoDoubleTapZoneBias = video.videoDoubleTapZoneBias,
        videoHoldSpeedPillStyle = video.videoHoldSpeedPillStyle,
        videoSeekBarStyle = video.videoSeekBarStyle,
        videoShowBufferedRange = video.videoShowBufferedRange,
        videoShowChapterMarkers = video.videoShowChapterMarkers,
        videoHideSeekTimestamps = video.videoHideSeekTimestamps,
        videoShowBufferPercent = video.videoShowBufferPercent,
        videoSeekPreviewTime = video.videoSeekPreviewTime,
        videoShowEngineBadge = video.videoShowEngineBadge,
        videoEpisodeBrowserHideWatched = video.videoEpisodeBrowserHideWatched,
        videoTvTimeoutScale = video.videoTvTimeoutScale,
        videoKeyboardSeekPreset = video.videoKeyboardSeekPreset,
        videoHoldSeekCadence = video.videoHoldSeekCadence,
        videoSpeedPillClearance = video.videoSpeedPillClearance,
        videoPauseFadeStyle = video.videoPauseFadeStyle,
        videoControlLayout = video.videoControlLayout,
        videoMaxZoom = video.videoMaxZoom,
        videoPollCadence = video.videoPollCadence,
        videoSleepConfirmMinutes = video.videoSleepConfirmMinutes,
        videoAmbientUnderFill = video.videoAmbientUnderFill,
        videoBufferingVeil = video.videoBufferingVeil,
        videoSpeedPresetSet = video.videoSpeedPresetSet,
        videoAutoplayWifiOnly = video.videoAutoplayWifiOnly,
        videoConfirmExit = video.videoConfirmExit,
        skipPromptDurationMs = video.skipPromptDurationMs,
        videoEpisodeBrowserEnabled = video.videoEpisodeBrowserEnabled,
        videoShowPlaybackMetadata = video.videoShowPlaybackMetadata,
        videoPreloadBufferSize = video.videoPreloadBufferSize,
        videoCacheSizeMb = video.videoCacheSizeMb,
        keepScreenOnDuringVideo = playback.keepScreenOnDuringVideo,
        showTimeRemaining = video.showTimeRemaining,
        pauseOnAudioFocusLoss = playback.pauseOnAudioFocusLoss,
        duckOnTransientFocusLoss = playback.duckOnTransientFocusLoss,
        dialogueBoostEnabled = effects.dialogueBoostEnabled,
        dialogueBoostStrength = effects.dialogueBoostStrength,
        audioDelayMs = audio.audioDelayMs,
        backgroundVideoAudioEnabled = playback.backgroundVideoAudioEnabled,
        autoEnterPip = playback.autoEnterPip,
        autoPlayCountdownSec = playback.autoPlayCountdownSec,
        sessionRestoreMode = playback.sessionRestoreMode,
        offerDeleteAfterPlaybackMovies = playback.offerDeleteAfterPlaybackMovies,
        offerDeleteAfterPlaybackEpisodes = playback.offerDeleteAfterPlaybackEpisodes,
        customDeviceProfileJson = playback.customDeviceProfileJson,
        incognitoModeEnabled = video.incognitoModeEnabled,
        showClockInPlayer = video.showClockInPlayer,
        ambientBlurEnabled = video.ambientBlurEnabled,
        tvZoomModePercent = video.tvZoomModePercent,
        bitmapSubtitleScaleMode = video.bitmapSubtitleScaleMode,
        pauseScreensaverMode = video.pauseScreensaverMode,
        pauseScreensaverAfterMinutes = video.pauseScreensaverAfterMinutes,
        pauseDetailsEnabled = video.pauseDetailsEnabled,
        streamingQuality = playback.streamingQuality,
        videoPerformanceProfile = playback.videoPerformanceProfile,
        playbackMode = playback.playbackMode,
        hdrFormatPreference = playback.hdrFormatPreference,
        forceTranscodeAboveHeight = playback.forceTranscodeAboveHeight,
        preferredTranscodeVideoCodec = playback.preferredTranscodeVideoCodec,
        preferredTranscodeAudioCodec = playback.preferredTranscodeAudioCodec,
        homeStreamingQuality = network.homeStreamingQuality,
        liveStreamOption = playback.liveStreamOption,
        offlinePlaybackPreference = playback.offlinePlaybackPreference,
        mpvToneMappingCurve = video.mpvToneMappingCurve,
        mpvDebandMode = video.mpvDebandMode,
        mpvMotionInterpolation = video.mpvMotionInterpolation,
        mpvInputConf = video.mpvInputConf,
        mpvCustomButtons = video.mpvCustomButtons,
        mpvConfig = engine.mpvConfig,
        libVlcConfig = engine.libVlcConfig,
        exoPlayerConfig = engine.exoPlayerConfig,
        syncPlayJoinBehavior = sp.syncPlayJoinBehavior,
        syncPlayToleranceMs = sp.syncPlayToleranceMs,
        syncPlayAutoAcceptInvites = sp.syncPlayAutoAcceptInvites,
        defaultCastingStrategy = sp.defaultCastingStrategy,
        backgroundCastingEnabled = sp.backgroundCastingEnabled,
        preferredRenderer = sp.preferredRenderer,
        dvrPrePaddingMinutes = sp.dvrPrePaddingMinutes,
        dvrPostPaddingMinutes = sp.dvrPostPaddingMinutes,
        dvrRecordingQuality = sp.dvrRecordingQuality,
        androidTvWatchNextEnabled = playback.androidTvWatchNextEnabled,
        rememberVolumePerContentType = volume.rememberVolumePerContentType,
    )
}

/** Slices for the nested half of the appearance-screen combine. */
internal data class AppearanceScreenBundle(
    val appearance: AppearanceSlice,
    val navigation: NavigationSlice,
    val home: HomeDiscoverySlice,
    val library: LibrarySlice,
    val experimental: ExperimentalSlice,
)

/** Slices for the nested half of the detail-screen combine. */
internal data class DetailScreenBundle(
    val appearance: AppearanceSlice,
    val video: VideoPlayerSlice,
    val subtitle: SubtitleSlice,
    val experimental: ExperimentalSlice,
)

/** First half of the onboarding combine: appearance + home + nav + playback. */
internal data class OnboardingThemeHomeNavPlaybackBundle(
    val appearance: AppearanceSlice,
    val home: HomeDiscoverySlice,
    val navigation: NavigationSlice,
    val playback: PlaybackSlice,
)

/** Second half of the onboarding combine: player + audio + subtitle + security + downloads. */
internal data class OnboardingPlayerAudioSubSecurityDownloadsBundle(
    val video: VideoPlayerSlice,
    val audio: AudioSlice,
    val subtitle: SubtitleSlice,
    val security: SecuritySlice,
    val downloads: DownloadsSlice,
)

/** Slice half of the settings-screen combine. */
internal data class SettingsCoreBundle(
    val appearance: AppearanceSlice,
    val playback: PlaybackSlice,
    val audio: AudioSlice,
    val subtitle: SubtitleSlice,
    val security: SecuritySlice,
)

/** Experimental + notification + screensaver half of the settings-screen combine. */
internal data class SettingsAuxBundle(
    val experimental: ExperimentalSlice,
    val notification: NotificationSlice,
    val screensaver: ScreensaverSlice,
)

/** Slice half of the main-screen combine. */
internal data class MainScreenBundle(
    val appearance: AppearanceSlice,
    val security: SecuritySlice,
    val home: HomeDiscoverySlice,
    val navigation: NavigationSlice,
    val experimental: ExperimentalSlice,
)

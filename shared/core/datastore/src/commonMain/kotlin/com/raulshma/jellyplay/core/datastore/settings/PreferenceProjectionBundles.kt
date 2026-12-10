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
    /**
     * Carried, not read: no aggregate field takes it. The subscription stays
     * (dropping it is a behaviour change, recorded as noted-not-done in
     * ADR-0020).
     */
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
    fun toPlaybackPreferences(sp: SyncPlayCastSlice, volume: VolumeProfileSlice): PlaybackPreferences {
        // The leaf families, sliced here and once by each leaf's own lane
        // (DeclaredProjectionFields.kt); the fields no leaf reads stay inline.
        val basics = toPlaybackBasicsPreferences(playback, video, volume)
        val controls = toPlaybackControlsPreferences(video)
        val chrome = toPlaybackPlayerChromePreferences(video)
        val videoQuality = toPlaybackVideoQualityPreferences(playback, effects, audio, network)
        val engines = toPlaybackEnginePreferences(playback, video, engine)
        val segments = toPlaybackSegmentPreferences(video)
        val syncPlayCasting = toPlaybackSyncPlayCastingPreferences(sp)
        val liveTvDvr = toPlaybackLiveTvDvrPreferences(sp)
        return PlaybackPreferences(
            preferredPlayer = basics.preferredPlayer,
            preferredExternalPlayer = engines.preferredExternalPlayer,
            decoderMode = videoQuality.decoderMode,
            audioPassthrough = videoQuality.audioPassthrough,
            audioPassthroughCodecs = videoQuality.audioPassthroughCodecs,
            maxAudioChannels = videoQuality.maxAudioChannels,
            downmixBoostDb = videoQuality.downmixBoostDb,
            spatialAudioEnabled = videoQuality.spatialAudioEnabled,
            spatialAudioOnlyHeadphones = videoQuality.spatialAudioOnlyHeadphones,
            exoInitialBufferMs = playback.exoInitialBufferMs,
            exoRebufferMs = playback.exoRebufferMs,
            exoTargetBufferMb = playback.exoTargetBufferMb,
            exoRetainBackBuffer = playback.exoRetainBackBuffer,
            frameRateMatching = playback.frameRateMatching,
            refreshRateMode = videoQuality.refreshRateMode,
            videoSeekDurationMs = basics.videoSeekDurationMs,
            videoDefaultOrientation = controls.videoDefaultOrientation,
            videoControlsTimeoutMs = basics.videoControlsTimeoutMs,
            videoHideOsdOnPause = basics.videoHideOsdOnPause,
            videoResumeOnHeadsetPlug = basics.videoResumeOnHeadsetPlug,
            videoGestureMode = controls.videoGestureMode,
            // The binding editor renders from this projection; omitting the map
            // here read as the factory default on every emission, so every editor
            // toggle snapped back while the write itself landed in the store.
            videoInputBindings = video.videoInputBindings,
            videoDoubleTapHoldSeekEnabled = controls.videoDoubleTapHoldSeekEnabled,
            videoHoldSpeedEnabled = controls.videoHoldSpeedEnabled,
            videoHoldSpeedMultiplier = controls.videoHoldSpeedMultiplier,
            videoDefaultSpeed = basics.videoDefaultSpeed,
            videoDefaultAspectRatio = basics.videoDefaultAspectRatio,
            videoAutoplayNext = basics.videoAutoplayNext,
            autoplayEpisodeLimit = basics.autoplayEpisodeLimit,
            showNextEpisodeDetailsAfterFinish = basics.showNextEpisodeDetailsAfterFinish,
            stillWatchingMode = basics.stillWatchingMode,
            stillWatchingEpisodeThreshold = basics.stillWatchingEpisodeThreshold,
            trailerAutoplay = basics.trailerAutoplay,
            cinemaModeEnabled = basics.cinemaModeEnabled,
            playTrailerBeforeMovie = basics.playTrailerBeforeMovie,
            videoSwipeSeekMaxMs = controls.videoSwipeSeekMaxMs,
            videoRememberBrightness = basics.videoRememberBrightness,
            videoBrightnessLevel = basics.videoBrightnessLevel,
            videoGestureIndicatorSide = controls.videoGestureIndicatorSide,
            videoSkipBackOnResumeMs = basics.videoSkipBackOnResumeMs,
            videoPassOutProtectionHours = basics.videoPassOutProtectionHours,
            trickplayEnabled = basics.trickplayEnabled,
            trickplayOnSeekGesture = controls.trickplayOnSeekGesture,
            trickplayMode = basics.trickplayMode,
            segmentBehaviors = segments.segmentBehaviors,
            segmentSkipDelaysMs = segments.segmentSkipDelaysMs,
            skipSegmentsOnSeek = segments.skipSegmentsOnSeek,
            nextUpButtonPrerollSec = segments.nextUpButtonPrerollSec,
            videoOverlayAnimations = chrome.videoOverlayAnimations,
            videoResumeChipMs = chrome.videoResumeChipMs,
            videoShowPrevNextButtons = chrome.videoShowPrevNextButtons,
            videoPipButtonEnabled = chrome.videoPipButtonEnabled,
            videoJumpBackButtonEnabled = chrome.videoJumpBackButtonEnabled,
            desktopAutoPipOnFocusLoss = chrome.desktopAutoPipOnFocusLoss,
            pauseDetailsDelaySeconds = chrome.pauseDetailsDelaySeconds,
            pauseDetailsTapToResume = chrome.pauseDetailsTapToResume,
            playerOsdRatingsEnabled = chrome.playerOsdRatingsEnabled,
            playbackAdvisoryCardEnabled = chrome.playbackAdvisoryCardEnabled,
            videoPlaybackDiagnostics = chrome.videoPlaybackDiagnostics,
            videoSwipeSensitivity = chrome.videoSwipeSensitivity,
            videoGestureOverlayLingerMs = chrome.videoGestureOverlayLingerMs,
            videoCenterDoubleTapAction = chrome.videoCenterDoubleTapAction,
            videoDoubleTapZoneBias = chrome.videoDoubleTapZoneBias,
            videoHoldSpeedPillStyle = chrome.videoHoldSpeedPillStyle,
            videoSeekBarStyle = chrome.videoSeekBarStyle,
            videoShowBufferedRange = chrome.videoShowBufferedRange,
            videoShowChapterMarkers = chrome.videoShowChapterMarkers,
            videoHideSeekTimestamps = chrome.videoHideSeekTimestamps,
            videoShowBufferPercent = chrome.videoShowBufferPercent,
            videoSeekPreviewTime = chrome.videoSeekPreviewTime,
            videoShowEngineBadge = chrome.videoShowEngineBadge,
            videoEpisodeBrowserHideWatched = chrome.videoEpisodeBrowserHideWatched,
            videoTvTimeoutScale = chrome.videoTvTimeoutScale,
            videoKeyboardSeekPreset = controls.videoKeyboardSeekPreset,
            videoHoldSeekCadence = controls.videoHoldSeekCadence,
            videoSpeedPillClearance = chrome.videoSpeedPillClearance,
            videoPauseFadeStyle = chrome.videoPauseFadeStyle,
            videoControlLayout = chrome.videoControlLayout,
            videoMaxZoom = chrome.videoMaxZoom,
            videoPollCadence = chrome.videoPollCadence,
            videoSleepConfirmMinutes = chrome.videoSleepConfirmMinutes,
            videoAmbientUnderFill = chrome.videoAmbientUnderFill,
            videoBufferingVeil = chrome.videoBufferingVeil,
            videoSpeedPresetSet = chrome.videoSpeedPresetSet,
            videoAutoplayWifiOnly = basics.videoAutoplayWifiOnly,
            videoConfirmExit = basics.videoConfirmExit,
            skipPromptDurationMs = segments.skipPromptDurationMs,
            videoEpisodeBrowserEnabled = basics.videoEpisodeBrowserEnabled,
            videoShowPlaybackMetadata = basics.videoShowPlaybackMetadata,
            videoPreloadBufferSize = basics.videoPreloadBufferSize,
            videoCacheSizeMb = basics.videoCacheSizeMb,
            keepScreenOnDuringVideo = basics.keepScreenOnDuringVideo,
            showTimeRemaining = basics.showTimeRemaining,
            pauseOnAudioFocusLoss = basics.pauseOnAudioFocusLoss,
            duckOnTransientFocusLoss = basics.duckOnTransientFocusLoss,
            dialogueBoostEnabled = videoQuality.dialogueBoostEnabled,
            dialogueBoostStrength = videoQuality.dialogueBoostStrength,
            audioDelayMs = videoQuality.audioDelayMs,
            backgroundVideoAudioEnabled = basics.backgroundVideoAudioEnabled,
            autoEnterPip = basics.autoEnterPip,
            autoPlayCountdownSec = basics.autoPlayCountdownSec,
            sessionRestoreMode = basics.sessionRestoreMode,
            offerDeleteAfterPlaybackMovies = basics.offerDeleteAfterPlaybackMovies,
            offerDeleteAfterPlaybackEpisodes = basics.offerDeleteAfterPlaybackEpisodes,
            customDeviceProfileJson = videoQuality.customDeviceProfileJson,
            incognitoModeEnabled = basics.incognitoModeEnabled,
            showClockInPlayer = basics.showClockInPlayer,
            ambientBlurEnabled = basics.ambientBlurEnabled,
            tvZoomModePercent = chrome.tvZoomModePercent,
            bitmapSubtitleScaleMode = chrome.bitmapSubtitleScaleMode,
            pauseScreensaverMode = basics.pauseScreensaverMode,
            pauseScreensaverAfterMinutes = basics.pauseScreensaverAfterMinutes,
            pauseDetailsEnabled = basics.pauseDetailsEnabled,
            streamingQuality = videoQuality.streamingQuality,
            videoPerformanceProfile = videoQuality.videoPerformanceProfile,
            playbackMode = videoQuality.playbackMode,
            hdrFormatPreference = videoQuality.hdrFormatPreference,
            forceTranscodeAboveHeight = videoQuality.forceTranscodeAboveHeight,
            preferredTranscodeVideoCodec = videoQuality.preferredTranscodeVideoCodec,
            preferredTranscodeAudioCodec = videoQuality.preferredTranscodeAudioCodec,
            homeStreamingQuality = videoQuality.homeStreamingQuality,
            liveStreamOption = videoQuality.liveStreamOption,
            offlinePlaybackPreference = videoQuality.offlinePlaybackPreference,
            mpvToneMappingCurve = engines.mpvToneMappingCurve,
            mpvDebandMode = engines.mpvDebandMode,
            mpvMotionInterpolation = engines.mpvMotionInterpolation,
            mpvInputConf = engines.mpvInputConf,
            mpvCustomButtons = engines.mpvCustomButtons,
            mpvConfig = engines.mpvConfig,
            libVlcConfig = engines.libVlcConfig,
            exoPlayerConfig = engines.exoPlayerConfig,
            syncPlayJoinBehavior = syncPlayCasting.syncPlayJoinBehavior,
            syncPlayToleranceMs = syncPlayCasting.syncPlayToleranceMs,
            syncPlayAutoAcceptInvites = syncPlayCasting.syncPlayAutoAcceptInvites,
            defaultCastingStrategy = syncPlayCasting.defaultCastingStrategy,
            backgroundCastingEnabled = syncPlayCasting.backgroundCastingEnabled,
            preferredRenderer = syncPlayCasting.preferredRenderer,
            dvrPrePaddingMinutes = liveTvDvr.dvrPrePaddingMinutes,
            dvrPostPaddingMinutes = liveTvDvr.dvrPostPaddingMinutes,
            dvrRecordingQuality = liveTvDvr.dvrRecordingQuality,
            androidTvWatchNextEnabled = basics.androidTvWatchNextEnabled,
            rememberVolumePerContentType = basics.rememberVolumePerContentType,
        )
    }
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

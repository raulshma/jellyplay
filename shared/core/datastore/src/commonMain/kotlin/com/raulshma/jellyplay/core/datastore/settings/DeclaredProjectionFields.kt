package com.raulshma.jellyplay.core.datastore.settings

import com.raulshma.jellyplay.core.datastore.appearance.AppearanceSlice
import com.raulshma.jellyplay.core.datastore.appearance.appearanceCustomization
import com.raulshma.jellyplay.core.datastore.audio.AudioSlice
import com.raulshma.jellyplay.core.datastore.audioeffects.AudioEffectsSlice
import com.raulshma.jellyplay.core.datastore.audiocache.AudioCacheSlice
import com.raulshma.jellyplay.core.datastore.experimental.ExperimentalSlice
import com.raulshma.jellyplay.core.datastore.home.HomeDiscoverySlice
import com.raulshma.jellyplay.core.datastore.library.LibrarySlice
import com.raulshma.jellyplay.core.datastore.navigation.NavigationSlice
import com.raulshma.jellyplay.core.datastore.network.NetworkOfflineSlice
import com.raulshma.jellyplay.core.datastore.engine.PlayerEngineSlice
import com.raulshma.jellyplay.core.datastore.notification.NotificationSlice
import com.raulshma.jellyplay.core.datastore.playback.PlaybackSlice
import com.raulshma.jellyplay.core.datastore.security.SecuritySlice
import com.raulshma.jellyplay.core.datastore.syncplaycast.SyncPlayCastSlice
import com.raulshma.jellyplay.core.datastore.videoplayer.VideoPlayerSlice
import com.raulshma.jellyplay.core.datastore.volume.VolumeProfileSlice
import com.raulshma.jellyplay.core.model.AppearancePreferences
import com.raulshma.jellyplay.core.model.AppearanceScreenPreferences
import com.raulshma.jellyplay.core.model.AppearanceTheme
import com.raulshma.jellyplay.core.model.AudioNormalizationMode
import com.raulshma.jellyplay.core.model.AudioPlayerPreferences
import com.raulshma.jellyplay.core.model.AudioPreferences
import com.raulshma.jellyplay.core.model.ChannelMixMode
import com.raulshma.jellyplay.core.model.ColorStyle
import com.raulshma.jellyplay.core.model.ContrastLevel
import com.raulshma.jellyplay.core.model.EffectStrength
import com.raulshma.jellyplay.core.model.EqualizerPreset
import com.raulshma.jellyplay.core.model.EqualizerSettings
import com.raulshma.jellyplay.core.model.LibraryViewMode
import com.raulshma.jellyplay.core.model.MainPreferences
import com.raulshma.jellyplay.core.model.PlaybackBasicsPreferences
import com.raulshma.jellyplay.core.model.PlaybackControlsPreferences
import com.raulshma.jellyplay.core.model.PlaybackEnginePreferences
import com.raulshma.jellyplay.core.model.PlaybackLiveTvDvrPreferences
import com.raulshma.jellyplay.core.model.PlaybackPlayerChromePreferences
import com.raulshma.jellyplay.core.model.PlaybackSegmentPreferences
import com.raulshma.jellyplay.core.model.PlaybackSyncPlayCastingPreferences
import com.raulshma.jellyplay.core.model.PlaybackVideoQualityPreferences
import com.raulshma.jellyplay.core.model.PreloadBufferSize
import com.raulshma.jellyplay.core.model.ReverbPreset
import com.raulshma.jellyplay.core.model.ThemeMode

/**
 * The declared projection field-sets — the ONE home of the field lists that
 * more than one projection lane consumes.
 *
 * Historically each lane hand-copied its field list from the slices: the two
 * audio surfaces re-listed the same ~30 audio/effects fields, the appearance
 * core was re-listed three times (per-domain, appearance screen, main), and
 * the `AppearanceTheme` sub-object was rebuilt five times. Now the shared
 * field set is declared exactly once below — an explicit values holder whose
 * properties ARE the field list, each read off its owning slice by
 * [audioSurfaceValues] / [appearanceCoreValues] — and every lane derives its
 * projection from the declared set. No reflection: plain accessors, R8-safe.
 *
 * Adding a preference to one of these domains means adding one property to the
 * declared holder (plus the slice field itself) and one argument per
 * projection lane that surfaces it — instead of re-copying the source mapping
 * into every lane.
 *
 * Per-lane assembly keeps exact named-argument construction, so every
 * projection's return type and value semantics are unchanged; the whole set
 * is pinned against explicit expected values by `DeclaredProjectionFieldsTest`.
 */

/**
 * The appearance-art theme quad, declared once — the one assembly every
 * consumer (audio-player UI, Seerr detail, media detail, onboarding, main)
 * reads.
 */
internal fun AppearanceSlice.appearanceTheme(): AppearanceTheme = AppearanceTheme(
    dynamicTheming = dynamicTheming,
    oledMode = oledMode,
    colorStyle = colorStyle,
    accentColorSwatch = accentColorSwatch,
)

/**
 * Splits the `detail_section_order` row's stored CSV into the section-order
 * token list (trim, drop empties; duplicates the store setter already
 * prevents are tolerated here). The ONE parse both detail-facing projections
 * (media-detail + appearance screen) share; empty/raw-blank = the empty list
 * (= canonical order at the consumption side).
 */
internal fun splitSectionOrderCsv(raw: String): List<String> =
    raw.split(',').map { it.trim() }.filter { it.isNotEmpty() }

// ---------------------------------------------------------------------------
// Audio surface: the fields one audio surface reads off AudioSlice +
// AudioEffectsSlice, declared once. The audio-player domain lane uses the
// playback subset; the audio settings screen adds the cache/experimental
// fields at assembly.
// ---------------------------------------------------------------------------

internal data class AudioSurfaceValues(
    val audioDefaultSpeed: Float,
    val audioNightModeVolume: Float,
    val audioNightModeGain: Int,
    val audioSkipPreviousThresholdMs: Long,
    val audioAutoplayNext: Boolean,
    val audioPreloadBufferSize: PreloadBufferSize,
    val audioNormalizationMode: AudioNormalizationMode,
    val audioNormalizationEnabled: Boolean,
    val replayGainPreAmpDb: Float,
    val channelMixMode: ChannelMixMode,
    val channelMixEnabled: Boolean,
    val audioGaplessEnabled: Boolean,
    val audioCrossfadeDurationMs: Long,
    val equalizerEnabled: Boolean,
    val equalizerSettings: EqualizerSettings,
    val equalizerPreset: EqualizerPreset,
    val bassBoostEnabled: Boolean,
    val bassBoostStrength: EffectStrength,
    val virtualizerEnabled: Boolean,
    val virtualizerStrength: Int,
    val reverbPreset: ReverbPreset,
    val lrBalance: Float,
    val autoEqByGenre: Boolean,
    val pitchSemitones: Float,
    val audioDelayMs: Long,
    val dialogueBoostEnabled: Boolean,
    val dialogueBoostStrength: EffectStrength,
    val nightModeEnabled: Boolean,
    val nightModeStrength: EffectStrength,
    val audioVisualizerEnabled: Boolean,
    val volumeBoostEnabled: Boolean,
    val volumeBoostGain: Int,
    val sleepTimerDurationMs: Long,
)

/** Declared extraction of the audio-surface field set off its two owning slices. */
internal fun audioSurfaceValues(audio: AudioSlice, effects: AudioEffectsSlice): AudioSurfaceValues =
    AudioSurfaceValues(
        audioDefaultSpeed = audio.audioDefaultSpeed,
        audioNightModeVolume = audio.audioNightModeVolume,
        audioNightModeGain = audio.audioNightModeGain,
        audioSkipPreviousThresholdMs = audio.audioSkipPreviousThresholdMs,
        audioAutoplayNext = audio.audioAutoplayNext,
        audioPreloadBufferSize = audio.audioPreloadBufferSize,
        audioNormalizationMode = audio.audioNormalizationMode,
        audioNormalizationEnabled = audio.audioNormalizationEnabled,
        replayGainPreAmpDb = audio.replayGainPreAmpDb,
        channelMixMode = audio.channelMixMode,
        channelMixEnabled = audio.channelMixEnabled,
        audioGaplessEnabled = audio.audioGaplessEnabled,
        audioCrossfadeDurationMs = audio.audioCrossfadeDurationMs,
        equalizerEnabled = effects.equalizerEnabled,
        equalizerSettings = effects.equalizerSettings,
        equalizerPreset = effects.equalizerPreset,
        bassBoostEnabled = effects.bassBoostEnabled,
        bassBoostStrength = effects.bassBoostStrength,
        virtualizerEnabled = effects.virtualizerEnabled,
        virtualizerStrength = effects.virtualizerStrength,
        reverbPreset = effects.reverbPreset,
        lrBalance = effects.lrBalance,
        autoEqByGenre = effects.autoEqByGenre,
        pitchSemitones = effects.pitchSemitones,
        audioDelayMs = audio.audioDelayMs,
        dialogueBoostEnabled = effects.dialogueBoostEnabled,
        dialogueBoostStrength = effects.dialogueBoostStrength,
        nightModeEnabled = effects.nightModeEnabled,
        nightModeStrength = effects.nightModeStrength,
        audioVisualizerEnabled = audio.audioVisualizerEnabled,
        volumeBoostEnabled = effects.volumeBoostEnabled,
        volumeBoostGain = effects.volumeBoostGain,
        sleepTimerDurationMs = audio.sleepTimerDurationMs,
    )

/** Audio-player domain projection, derived from the declared audio-surface set. */
internal fun AudioSurfaceValues.toAudioPlayerPreferences(): AudioPlayerPreferences =
    AudioPlayerPreferences(
        audioDefaultSpeed = audioDefaultSpeed,
        audioNightModeVolume = audioNightModeVolume,
        audioNightModeGain = audioNightModeGain,
        audioSkipPreviousThresholdMs = audioSkipPreviousThresholdMs,
        audioAutoplayNext = audioAutoplayNext,
        audioPreloadBufferSize = audioPreloadBufferSize,
        audioNormalizationMode = audioNormalizationMode,
        audioNormalizationEnabled = audioNormalizationEnabled,
        replayGainPreAmpDb = replayGainPreAmpDb,
        channelMixMode = channelMixMode,
        channelMixEnabled = channelMixEnabled,
        audioGaplessEnabled = audioGaplessEnabled,
        audioCrossfadeDurationMs = audioCrossfadeDurationMs,
        equalizerEnabled = equalizerEnabled,
        equalizerSettings = equalizerSettings,
        equalizerPreset = equalizerPreset,
        bassBoostEnabled = bassBoostEnabled,
        bassBoostStrength = bassBoostStrength,
        virtualizerEnabled = virtualizerEnabled,
        virtualizerStrength = virtualizerStrength,
        reverbPreset = reverbPreset,
        lrBalance = lrBalance,
        autoEqByGenre = autoEqByGenre,
        pitchSemitones = pitchSemitones,
        audioDelayMs = audioDelayMs,
        dialogueBoostEnabled = dialogueBoostEnabled,
        dialogueBoostStrength = dialogueBoostStrength,
        nightModeEnabled = nightModeEnabled,
        nightModeStrength = nightModeStrength,
        audioVisualizerEnabled = audioVisualizerEnabled,
    )

/** Audio settings screen projection: the declared audio-surface set plus this screen's cache/experimental fields. */
internal fun AudioSurfaceValues.toAudioPreferences(
    cache: AudioCacheSlice,
    experimental: ExperimentalSlice,
): AudioPreferences =
    AudioPreferences(
        audioDefaultSpeed = audioDefaultSpeed,
        audioNightModeVolume = audioNightModeVolume,
        audioNightModeGain = audioNightModeGain,
        audioSkipPreviousThresholdMs = audioSkipPreviousThresholdMs,
        audioAutoplayNext = audioAutoplayNext,
        audioPreloadBufferSize = audioPreloadBufferSize,
        audioNormalizationMode = audioNormalizationMode,
        audioNormalizationEnabled = audioNormalizationEnabled,
        replayGainPreAmpDb = replayGainPreAmpDb,
        channelMixMode = channelMixMode,
        channelMixEnabled = channelMixEnabled,
        audioGaplessEnabled = audioGaplessEnabled,
        audioCrossfadeDurationMs = audioCrossfadeDurationMs,
        equalizerEnabled = equalizerEnabled,
        equalizerSettings = equalizerSettings,
        equalizerPreset = equalizerPreset,
        bassBoostEnabled = bassBoostEnabled,
        bassBoostStrength = bassBoostStrength,
        virtualizerEnabled = virtualizerEnabled,
        virtualizerStrength = virtualizerStrength,
        reverbPreset = reverbPreset,
        lrBalance = lrBalance,
        autoEqByGenre = autoEqByGenre,
        pitchSemitones = pitchSemitones,
        dialogueBoostEnabled = dialogueBoostEnabled,
        dialogueBoostStrength = dialogueBoostStrength,
        nightModeEnabled = nightModeEnabled,
        nightModeStrength = nightModeStrength,
        audioVisualizerEnabled = audioVisualizerEnabled,
        audioCachingEnabled = cache.audioCachingEnabled,
        audioCacheSizeMb = cache.audioCacheSizeMb,
        audioPrefetchLookahead = cache.audioPrefetchLookahead,
        audioPrefetchBackfill = cache.audioPrefetchBackfill,
        audioCacheNetworkPolicy = cache.audioCacheNetworkPolicy,
        sleepTimerDurationMs = sleepTimerDurationMs,
        preferAudioDescription = experimental.preferAudioDescription,
        volumeBoostEnabled = volumeBoostEnabled,
        volumeBoostGain = volumeBoostGain,
    )

// ---------------------------------------------------------------------------
// Appearance core: the theme/accent/layout fields shared by the per-domain
// appearance projection and the appearance settings screen projection,
// declared once off the four slices that own them.
// ---------------------------------------------------------------------------

internal data class AppearanceCoreValues(
    val dynamicTheming: Boolean,
    val themeMode: ThemeMode,
    val contrastLevel: ContrastLevel,
    val oledMode: Boolean,
    val accentColorSwatch: String,
    val colorStyle: ColorStyle,
    val navBarShowLabels: Boolean,
    val homeHeroEnabled: Boolean,
    val homeBackdropEnabled: Boolean,
    val performanceMode: Boolean,
    val themeVariant: String,
    val synthwaveAccent: String,
    val soothingAccent: String,
    val vividAccent: String,
    val auroraAccent: String,
    val sakuraAccent: String,
    val vectorPopAccent: String,
    val libraryViewMode: LibraryViewMode,
)

/** Declared extraction of the appearance-core field set off its four owning slices. */
internal fun appearanceCoreValues(
    appearance: AppearanceSlice,
    navigation: NavigationSlice,
    home: HomeDiscoverySlice,
    library: LibrarySlice,
): AppearanceCoreValues =
    AppearanceCoreValues(
        dynamicTheming = appearance.dynamicTheming,
        themeMode = appearance.themeMode,
        contrastLevel = appearance.contrastLevel,
        oledMode = appearance.oledMode,
        accentColorSwatch = appearance.accentColorSwatch,
        colorStyle = appearance.colorStyle,
        navBarShowLabels = navigation.navBarShowLabels,
        homeHeroEnabled = home.homeHeroEnabled,
        homeBackdropEnabled = home.homeBackdropEnabled,
        performanceMode = appearance.performanceMode,
        themeVariant = appearance.themeVariant,
        synthwaveAccent = appearance.synthwaveAccent,
        soothingAccent = appearance.soothingAccent,
        vividAccent = appearance.vividAccent,
        auroraAccent = appearance.auroraAccent,
        sakuraAccent = appearance.sakuraAccent,
        vectorPopAccent = appearance.vectorPopAccent,
        libraryViewMode = library.libraryViewMode,
    )

/** Declared appearance-core extraction off the appearance-screen combine's bundle half. */
internal fun AppearanceScreenBundle.appearanceCoreValues(): AppearanceCoreValues =
    appearanceCoreValues(
        appearance = appearance,
        navigation = navigation,
        home = home,
        library = library,
    )

/** Per-domain appearance projection, derived from the declared appearance-core set. */
internal fun AppearanceCoreValues.toAppearancePreferences(): AppearancePreferences = AppearancePreferences(
        dynamicTheming = dynamicTheming,
        themeMode = themeMode,
        contrastLevel = contrastLevel,
        oledMode = oledMode,
        accentColorSwatch = accentColorSwatch,
        colorStyle = colorStyle,
        navBarShowLabels = navBarShowLabels,
        homeHeroEnabled = homeHeroEnabled,
        homeBackdropEnabled = homeBackdropEnabled,
        performanceMode = performanceMode,
        themeVariant = themeVariant,
        synthwaveAccent = synthwaveAccent,
        soothingAccent = soothingAccent,
        vividAccent = vividAccent,
        auroraAccent = auroraAccent,
        sakuraAccent = sakuraAccent,
        vectorPopAccent = vectorPopAccent,
        libraryViewMode = libraryViewMode,
    )

/**
 * Appearance settings screen projection: the declared appearance-core set
 * plus this screen's accessibility / layout / library / newsletter fields.
 * (The home-discovery card-display quartet lives in `homeScreenPreferences`
 * with its rows.)
 */
internal fun AppearanceCoreValues.toAppearanceScreenPreferences(
    appearance: AppearanceSlice,
    navigation: NavigationSlice,
    home: HomeDiscoverySlice,
    library: LibrarySlice,
    experimental: ExperimentalSlice,
    notification: NotificationSlice,
): AppearanceScreenPreferences =
    AppearanceScreenPreferences(
        dynamicTheming = dynamicTheming,
        themeMode = themeMode,
        contrastLevel = contrastLevel,
        oledMode = oledMode,
        accentColorSwatch = accentColorSwatch,
        colorStyle = colorStyle,
        navBarShowLabels = navBarShowLabels,
        startTab = navigation.startTab,
        homeHeroEnabled = homeHeroEnabled,
        homeBackdropEnabled = homeBackdropEnabled,
        performanceMode = performanceMode,
        // The screen lane's own slice carries the master level (the core set
        // stays shared with the level-less per-domain projection).
        performanceLevel = appearance.performanceLevel,
        themeVariant = themeVariant,
        synthwaveAccent = synthwaveAccent,
        soothingAccent = soothingAccent,
        vividAccent = vividAccent,
        auroraAccent = auroraAccent,
        sakuraAccent = sakuraAccent,
        vectorPopAccent = vectorPopAccent,
        libraryViewMode = libraryViewMode,
        reduceMotionEnabled = appearance.reduceMotionEnabled,
        blueLightFilterEnabled = appearance.blueLightFilterEnabled,
        blueLightFilterStrength = appearance.blueLightFilterStrength,
        appFontScale = appearance.appFontScale,
        dateFormatPreference = appearance.dateFormatPreference,
        colorBlindMode = appearance.colorBlindMode,
        handMode = appearance.handMode,
        layoutMode = appearance.layoutMode,
        tvOverscan = appearance.tvOverscan,
        tvUiScale = appearance.tvUiScale,
        hapticsEnabled = appearance.hapticsEnabled,
        scheduledThemeStartHour = appearance.scheduledThemeStartHour,
        scheduledThemeEndHour = appearance.scheduledThemeEndHour,
        backdropThemeMusicEnabled = appearance.backdropThemeMusicEnabled,
        detailsAwardsBadgesEnabled = appearance.detailsAwardsBadgesEnabled,
        homeMode = home.homeMode,
        enabledHomeSectionTypes = home.enabledHomeSectionTypes,
        homeSectionOrder = home.homeSectionOrder,
        pinnedHomeSections = home.pinnedHomeSections,
        discoverRows = home.discoverRows,
        homeLayoutPresets = home.homeLayoutPresets,
        libraryHomeSectionOverrides = home.libraryHomeSectionOverrides,
        hiddenCwItemIds = home.hiddenCwItemIds,
        mergeContinueWatchingAndNextUp = home.mergeContinueWatchingAndNextUp,
        nextUpMaxDays = home.nextUpMaxDays,
        nextUpRewatching = home.nextUpRewatching,
        continueWatchingClickBehavior = home.continueWatchingClickBehavior,
        hideEpisodeThumbnails = library.hideEpisodeThumbnails,
        skipSpecials = library.skipSpecials,
        compactEpisodeList = library.compactEpisodeList,
        showMissingEpisodes = library.showMissingEpisodes,
        preferLogos = library.preferLogos,
        showExternalLinks = library.showExternalLinks,
        showTagline = library.showTagline,
        preferLocalTrailers = library.preferLocalTrailers,
        showMoreInCollection = library.showMoreInCollection,
        showUpcomingStrip = library.showUpcomingStrip,
        playThemeMusic = library.playThemeMusic,
        showReviews = library.showReviews,
        showEpisodeStreamBadges = library.showEpisodeStreamBadges,
        showFilmographyRoles = library.showFilmographyRoles,
        showFrequentCostars = library.showFrequentCostars,
        trailerPreviewOnFocus = library.trailerPreviewOnFocus,
        showPromotedActionsLandscape = library.showPromotedActionsLandscape,
        showDownloadProgress = library.showDownloadProgress,
        castItemSize = library.detailCastItemSize,
        castSeeAllLimit = library.detailCastSeeAllLimit,
        backdropParallax = library.detailBackdropParallax,
        overviewCollapseLines = library.detailOverviewCollapseLines,
        hideWatchedEpisodes = library.detailHideWatchedEpisodes,
        confirmMarkPlayed = library.detailConfirmMarkPlayed,
        showStudioChips = library.detailShowStudioChips,
        showGenreChips = library.detailShowGenreChips,
        showTagChips = library.detailShowTagChips,
        showSkipChips = library.detailShowSkipChips,
        seasonTabsArtwork = library.detailSeasonTabsArtwork,
        peopleGridDensity = library.detailPeopleGridDensity,
        showTrailerBadges = library.detailShowTrailerBadges,
        persistSectionHides = library.detailPersistSectionHides,
        similarItemsLimit = library.detailSimilarLimit,
        upcomingEpisodesLimit = library.detailUpcomingLimit,
        sectionOrder = splitSectionOrderCsv(library.detailSectionOrder),
        staggerStyle = library.detailStaggerStyle,
        backdropResolution = library.detailBackdropResolution,
        chapterCardSize = library.detailChapterCardSize,
        reviewsPreviewLines = library.detailReviewsPreviewLines,
        filmographySort = library.detailFilmographySort,
        franchiseBoxLimit = library.detailFranchiseBoxLimit,
        franchiseMemberLimit = library.detailFranchiseMemberLimit,
        smartPlayPriority = library.detailSmartPlayPriority,
        streamFallbackLanguage = library.detailStreamFallbackLanguage,
        promotedRailSource = library.detailPromotedRailSource,
        episodeOverviewPreview = library.detailEpisodeOverviewPreview,
        confirmLibraryReset = library.confirmLibraryReset,
        showShareMediaOption = experimental.showShareMediaOption,
        hideSearchHistory = experimental.hideSearchHistory,
        showClockOnHome = home.showClockOnHome,
        showSettingsInHomeSearch = home.showSettingsInHomeSearch,
        hideTopHeaderOnScroll = home.hideTopHeaderOnScroll,
        // The card-badge toggles read the same home-store prefs the
        // home cards group writes — the appearance screen's rows are a second
        // face on one pref, not a second pref.
        showQualityBadges = home.showQualityBadges,
        showNewBadges = home.showNewBadges,
        newsletterEnabled = notification.newsletterEnabled,
        newsletterDayOfWeek = notification.newsletterDayOfWeek,
        enabledNewsletterSections = notification.enabledNewsletterSections,
        newsletterSectionOrder = notification.newsletterSectionOrder,
        timeUse24h = appearance.timeUse24h,
        cardPressAnimations = appearance.cardPressAnimations,
        pullToRefreshEnabled = appearance.pullToRefreshEnabled,
        appBackdropDim = appearance.appBackdropDim,
        hapticsIntensity = appearance.hapticsIntensity,
        imageQualityPreset = appearance.imageQualityPreset,
        appListDensity = appearance.appListDensity,
        appPressEffect = appearance.appPressEffect,
        appFlatCards = appearance.appFlatCards,
        appOverscrollStyle = appearance.appOverscrollStyle,
        coloredRatingsEnabled = appearance.coloredRatingsEnabled,
        dailyThemeRotationEnabled = appearance.dailyThemeRotationEnabled,
        iconStyle = appearance.iconStyle,
        appearanceCustomization = appearance.appearanceCustomization(),
    )

/**
 * Main-screen projection: the theme/accessibility fields (with the declared
 * [AppearanceTheme]) plus security, home, navigation, playback and
 * experimental runtime fields. Shares the appearance-core's theme fields via
 * [AppearanceSlice.appearanceTheme]; the rest are main-specific.
 */
internal fun mainScreenPreferences(
    appearance: AppearanceSlice,
    security: SecuritySlice,
    home: HomeDiscoverySlice,
    navigation: NavigationSlice,
    experimental: ExperimentalSlice,
    networkOffline: NetworkOfflineSlice,
    playback: PlaybackSlice,
): MainPreferences =
    MainPreferences(
        themeMode = appearance.themeMode,
        theme = appearance.appearanceTheme(),
        contrastLevel = appearance.contrastLevel,
        performanceMode = appearance.performanceMode,
        performanceLevel = appearance.performanceLevel,
        perfAnimations = appearance.perfAnimations,
        perfSharedElements = appearance.perfSharedElements,
        perfNavTransitions = appearance.perfNavTransitions,
        perfImageDecodeCap = appearance.perfImageDecodeCap,
        perfImageCrossfade = appearance.perfImageCrossfade,
        perfBlurhash = appearance.perfBlurhash,
        perfQualityBadges = appearance.perfQualityBadges,
        perfAmbientHeroVideo = appearance.perfAmbientHeroVideo,
        perfBackdropBlur = appearance.perfBackdropBlur,
        perfScreensaverMotion = appearance.perfScreensaverMotion,
        imageMemoryCachePercent = appearance.imageMemoryCachePercent,
        reduceMotionEnabled = appearance.reduceMotionEnabled,
        hapticsEnabled = appearance.hapticsEnabled,
        themeVariant = appearance.themeVariant,
        synthwaveAccent = appearance.synthwaveAccent,
        soothingAccent = appearance.soothingAccent,
        vividAccent = appearance.vividAccent,
        auroraAccent = appearance.auroraAccent,
        sakuraAccent = appearance.sakuraAccent,
        vectorPopAccent = appearance.vectorPopAccent,
        appFontScale = appearance.appFontScale,
        scheduledThemeStartHour = appearance.scheduledThemeStartHour,
        scheduledThemeEndHour = appearance.scheduledThemeEndHour,
        blueLightFilterEnabled = appearance.blueLightFilterEnabled,
        blueLightFilterStrength = appearance.blueLightFilterStrength,
        colorBlindMode = appearance.colorBlindMode,
        handMode = appearance.handMode,
        layoutMode = appearance.layoutMode,
        tvOverscan = appearance.tvOverscan,
        tvUiScale = appearance.tvUiScale,
        pinLockEnabled = security.pinLockEnabled,
        biometricLockEnabled = security.biometricLockEnabled,
        pinHash = security.pinHash,
        autoLockTimerMs = security.autoLockTimerMs,
        homeMode = home.homeMode,
        showUnwatchedBadge = home.showUnwatchedBadge,
        hideWatchedItems = home.hideWatchedItems,
        showWatchedCheckmark = home.showWatchedCheckmark,
        showQualityBadges = home.showQualityBadges,
        showNewBadges = home.showNewBadges,
        antiSpoilerHome = home.antiSpoilerHome,
        hiddenNavItems = navigation.hiddenNavItems,
        navItemOrder = navigation.navItemOrder,
        hideBottomNavOnScroll = navigation.hideBottomNavOnScroll,
        navBarShowLabels = navigation.navBarShowLabels,
        startTab = navigation.startTab,
        timeUse24h = appearance.timeUse24h,
        cardPressAnimations = appearance.cardPressAnimations,
        pullToRefreshEnabled = appearance.pullToRefreshEnabled,
        appBackdropDim = appearance.appBackdropDim,
        hapticsIntensity = appearance.hapticsIntensity,
        imageQualityPreset = appearance.imageQualityPreset,
        appListDensity = appearance.appListDensity,
        appPressEffect = appearance.appPressEffect,
        appFlatCards = appearance.appFlatCards,
        appOverscrollStyle = appearance.appOverscrollStyle,
        coloredRatingsEnabled = appearance.coloredRatingsEnabled,
        dailyThemeRotationEnabled = appearance.dailyThemeRotationEnabled,
        iconStyle = appearance.iconStyle,
        appearanceCustomization = appearance.appearanceCustomization(),
        dataSaverEnabled = networkOffline.dataSaverEnabled,
        preferredPlayer = playback.preferredPlayer,
        preferredExternalPlayer = playback.preferredExternalPlayer,
        enabledExperimentalFeatures = experimental.enabledExperimentalFeatures,
        appLanguage = experimental.appLanguage,
    )

// -------------------------------------------------------------------------
// Playback leaf families (ADR-0020). Each builder slices ONE leaf's fields
// off the stores that own them: that leaf's lane makes exactly this call,
// and the aggregate (`PlaybackCoreBundle.toPlaybackPreferences`) spreads the
// same families, so every slice→field mapping is written once. The families
// do not nest — the one field two leaves display (`preferredPlayer`, on
// Basics and Player engines) is mapped by both.
// -------------------------------------------------------------------------

/** The `PlaybackBasicsScreen` family: its lane's one call, spread into the aggregate. */
internal fun toPlaybackBasicsPreferences(
    playback: PlaybackSlice,
    video: VideoPlayerSlice,
    volume: VolumeProfileSlice,
): PlaybackBasicsPreferences =
    PlaybackBasicsPreferences(
        preferredPlayer = playback.preferredPlayer,
        videoSeekDurationMs = video.videoSeekDurationMs,
        videoControlsTimeoutMs = video.videoControlsTimeoutMs,
        videoHideOsdOnPause = video.videoHideOsdOnPause,
        videoDefaultSpeed = video.videoDefaultSpeed,
        videoDefaultAspectRatio = video.videoDefaultAspectRatio,
        videoAutoplayNext = video.videoAutoplayNext,
        autoplayEpisodeLimit = video.autoplayEpisodeLimit,
        showNextEpisodeDetailsAfterFinish = video.showNextEpisodeDetailsAfterFinish,
        trailerAutoplay = video.trailerAutoplay,
        cinemaModeEnabled = video.cinemaModeEnabled,
        playTrailerBeforeMovie = video.playTrailerBeforeMovie,
        stillWatchingMode = video.stillWatchingMode,
        stillWatchingEpisodeThreshold = video.stillWatchingEpisodeThreshold,
        videoRememberBrightness = video.videoRememberBrightness,
        videoBrightnessLevel = video.videoBrightnessLevel,
        videoSkipBackOnResumeMs = video.videoSkipBackOnResumeMs,
        videoPassOutProtectionHours = video.videoPassOutProtectionHours,
        trickplayEnabled = video.trickplayEnabled,
        trickplayMode = video.trickplayMode,
        videoAutoplayWifiOnly = video.videoAutoplayWifiOnly,
        videoConfirmExit = video.videoConfirmExit,
        videoEpisodeBrowserEnabled = video.videoEpisodeBrowserEnabled,
        videoShowPlaybackMetadata = video.videoShowPlaybackMetadata,
        videoPreloadBufferSize = video.videoPreloadBufferSize,
        videoCacheSizeMb = video.videoCacheSizeMb,
        keepScreenOnDuringVideo = playback.keepScreenOnDuringVideo,
        showTimeRemaining = video.showTimeRemaining,
        pauseOnAudioFocusLoss = playback.pauseOnAudioFocusLoss,
        duckOnTransientFocusLoss = playback.duckOnTransientFocusLoss,
        videoResumeOnHeadsetPlug = video.videoResumeOnHeadsetPlug,
        backgroundVideoAudioEnabled = playback.backgroundVideoAudioEnabled,
        autoEnterPip = playback.autoEnterPip,
        autoPlayCountdownSec = playback.autoPlayCountdownSec,
        sessionRestoreMode = playback.sessionRestoreMode,
        offerDeleteAfterPlaybackMovies = playback.offerDeleteAfterPlaybackMovies,
        offerDeleteAfterPlaybackEpisodes = playback.offerDeleteAfterPlaybackEpisodes,
        incognitoModeEnabled = video.incognitoModeEnabled,
        showClockInPlayer = video.showClockInPlayer,
        ambientBlurEnabled = video.ambientBlurEnabled,
        pauseScreensaverMode = video.pauseScreensaverMode,
        pauseScreensaverAfterMinutes = video.pauseScreensaverAfterMinutes,
        pauseDetailsEnabled = video.pauseDetailsEnabled,
        androidTvWatchNextEnabled = playback.androidTvWatchNextEnabled,
        rememberVolumePerContentType = volume.rememberVolumePerContentType,
    )

/** The `PlaybackControlsScreen` family: its lane's one call, spread into the aggregate. */
internal fun toPlaybackControlsPreferences(video: VideoPlayerSlice): PlaybackControlsPreferences =
    PlaybackControlsPreferences(
        videoDefaultOrientation = video.videoDefaultOrientation,
        videoGestureMode = video.videoGestureMode,
        videoDoubleTapHoldSeekEnabled = video.videoDoubleTapHoldSeekEnabled,
        videoHoldSpeedEnabled = video.videoHoldSpeedEnabled,
        videoHoldSpeedMultiplier = video.videoHoldSpeedMultiplier,
        videoSwipeSeekMaxMs = video.videoSwipeSeekMaxMs,
        videoGestureIndicatorSide = video.videoGestureIndicatorSide,
        trickplayOnSeekGesture = video.trickplayOnSeekGesture,
        videoKeyboardSeekPreset = video.videoKeyboardSeekPreset,
        videoHoldSeekCadence = video.videoHoldSeekCadence,
    )

/** The `PlayerChromeSettingsScreen` family: its lane's one call, spread into the aggregate. */
internal fun toPlaybackPlayerChromePreferences(video: VideoPlayerSlice): PlaybackPlayerChromePreferences =
    PlaybackPlayerChromePreferences(
        videoOverlayAnimations = video.videoOverlayAnimations,
        videoResumeChipMs = video.videoResumeChipMs,
        videoShowPrevNextButtons = video.videoShowPrevNextButtons,
        videoPipButtonEnabled = video.videoPipButtonEnabled,
        videoJumpBackButtonEnabled = video.videoJumpBackButtonEnabled,
        desktopAutoPipOnFocusLoss = video.desktopAutoPipOnFocusLoss,
        pauseDetailsDelaySeconds = video.pauseDetailsDelaySeconds,
        pauseDetailsTapToResume = video.pauseDetailsTapToResume,
        playerOsdRatingsEnabled = video.playerOsdRatingsEnabled,
        playbackAdvisoryCardEnabled = video.playbackAdvisoryCardEnabled,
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
        videoSpeedPillClearance = video.videoSpeedPillClearance,
        videoPauseFadeStyle = video.videoPauseFadeStyle,
        videoControlLayout = video.videoControlLayout,
        videoMaxZoom = video.videoMaxZoom,
        videoPollCadence = video.videoPollCadence,
        videoSleepConfirmMinutes = video.videoSleepConfirmMinutes,
        videoAmbientUnderFill = video.videoAmbientUnderFill,
        videoBufferingVeil = video.videoBufferingVeil,
        videoSpeedPresetSet = video.videoSpeedPresetSet,
        tvZoomModePercent = video.tvZoomModePercent,
        bitmapSubtitleScaleMode = video.bitmapSubtitleScaleMode,
    )

/** The `PlaybackVideoQualityScreen` family: its lane's one call, spread into the aggregate. */
internal fun toPlaybackVideoQualityPreferences(
    playback: PlaybackSlice,
    effects: AudioEffectsSlice,
    audio: AudioSlice,
    network: NetworkOfflineSlice,
): PlaybackVideoQualityPreferences =
    PlaybackVideoQualityPreferences(
        decoderMode = playback.decoderMode,
        audioPassthrough = playback.audioPassthrough,
        audioPassthroughCodecs = playback.audioPassthroughCodecs,
        maxAudioChannels = playback.maxAudioChannels,
        downmixBoostDb = playback.downmixBoostDb,
        spatialAudioEnabled = playback.spatialAudioEnabled,
        spatialAudioOnlyHeadphones = playback.spatialAudioOnlyHeadphones,
        refreshRateMode = playback.refreshRateMode,
        dialogueBoostEnabled = effects.dialogueBoostEnabled,
        dialogueBoostStrength = effects.dialogueBoostStrength,
        audioDelayMs = audio.audioDelayMs,
        customDeviceProfileJson = playback.customDeviceProfileJson,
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
    )

/** The `PlayerEngineSettingsScreen` family: its lane's one call, spread into the aggregate. */
internal fun toPlaybackEnginePreferences(
    playback: PlaybackSlice,
    video: VideoPlayerSlice,
    engine: PlayerEngineSlice,
): PlaybackEnginePreferences =
    PlaybackEnginePreferences(
        preferredPlayer = playback.preferredPlayer,
        preferredExternalPlayer = playback.preferredExternalPlayer,
        mpvToneMappingCurve = video.mpvToneMappingCurve,
        mpvDebandMode = video.mpvDebandMode,
        mpvMotionInterpolation = video.mpvMotionInterpolation,
        mpvInputConf = video.mpvInputConf,
        mpvCustomButtons = video.mpvCustomButtons,
        mpvConfig = engine.mpvConfig,
        libVlcConfig = engine.libVlcConfig,
        exoPlayerConfig = engine.exoPlayerConfig,
    )

/** The `MediaSegmentSettingsScreen` family: its lane's one call, spread into the aggregate. */
internal fun toPlaybackSegmentPreferences(video: VideoPlayerSlice): PlaybackSegmentPreferences =
    PlaybackSegmentPreferences(
        segmentBehaviors = video.segmentBehaviors,
        segmentSkipDelaysMs = video.segmentSkipDelaysMs,
        skipSegmentsOnSeek = video.skipSegmentsOnSeek,
        nextUpButtonPrerollSec = video.nextUpButtonPrerollSec,
        skipPromptDurationMs = video.skipPromptDurationMs,
    )

/** The `SyncPlayCastingSettingsScreen` family: its lane's one call, spread into the aggregate. */
internal fun toPlaybackSyncPlayCastingPreferences(sp: SyncPlayCastSlice): PlaybackSyncPlayCastingPreferences =
    PlaybackSyncPlayCastingPreferences(
        syncPlayJoinBehavior = sp.syncPlayJoinBehavior,
        syncPlayToleranceMs = sp.syncPlayToleranceMs,
        syncPlayAutoAcceptInvites = sp.syncPlayAutoAcceptInvites,
        defaultCastingStrategy = sp.defaultCastingStrategy,
        backgroundCastingEnabled = sp.backgroundCastingEnabled,
        preferredRenderer = sp.preferredRenderer,
    )

/** The `LiveTvDvrSettingsScreen` family: its lane's one call, spread into the aggregate. */
internal fun toPlaybackLiveTvDvrPreferences(sp: SyncPlayCastSlice): PlaybackLiveTvDvrPreferences =
    PlaybackLiveTvDvrPreferences(
        dvrPrePaddingMinutes = sp.dvrPrePaddingMinutes,
        dvrPostPaddingMinutes = sp.dvrPostPaddingMinutes,
        dvrRecordingQuality = sp.dvrRecordingQuality,
    )

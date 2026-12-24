package com.raulshma.jellyplay.feature.onboarding

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.composables.icons.tabler.Tabler
import com.composables.icons.tabler.outline.ArrowRight
import com.raulshma.jellyplay.core.designsystem.theme.AnimationTokens
import com.raulshma.jellyplay.core.designsystem.theme.LocalThemeAppearance
import com.raulshma.jellyplay.core.designsystem.theme.ShapeCache
import com.raulshma.jellyplay.core.designsystem.theme.flatPanelElevation
import com.raulshma.jellyplay.core.designsystem.theme.primaryButtonColors
import com.raulshma.jellyplay.core.designsystem.theme.topSheetShape
import com.raulshma.jellyplay.core.model.GestureMode
import com.raulshma.jellyplay.core.ui.components.JellyPlayBackHandler
import com.raulshma.jellyplay.core.ui.components.biometricPromptAvailable
import com.raulshma.jellyplay.core.ui.tv.LocalTvMode
import com.raulshma.jellyplay.core.ui.tv.input.onDpadKey
import com.raulshma.jellyplay.core.ui.tv.rememberTvFocusState
import com.raulshma.jellyplay.core.ui.tv.tryRequestFocus
import com.raulshma.jellyplay.core.ui.tv.tvFocusIndicator
import com.raulshma.jellyplay.feature.onboarding.components.AppearanceStep
import com.raulshma.jellyplay.feature.onboarding.components.CompletionStep
import com.raulshma.jellyplay.feature.onboarding.components.DownloadsStep
import com.raulshma.jellyplay.feature.onboarding.components.HomeLayoutStep
import com.raulshma.jellyplay.feature.onboarding.components.OnboardingProgressHeader
import com.raulshma.jellyplay.feature.onboarding.components.PlaybackStep
import com.raulshma.jellyplay.feature.onboarding.components.ReviewStep
import com.raulshma.jellyplay.feature.onboarding.components.SecurityStep
import com.raulshma.jellyplay.feature.onboarding.components.SeerrStep
import com.raulshma.jellyplay.feature.onboarding.components.SubtitlesStep
import com.raulshma.jellyplay.feature.onboarding.components.WelcomeStep
import com.raulshma.jellyplay.feature.onboarding.generated.resources.Res
import com.raulshma.jellyplay.feature.onboarding.generated.resources.onboarding_appearance_title
import com.raulshma.jellyplay.feature.onboarding.generated.resources.onboarding_completion_title
import com.raulshma.jellyplay.feature.onboarding.generated.resources.onboarding_downloads_title
import com.raulshma.jellyplay.feature.onboarding.generated.resources.onboarding_get_started
import com.raulshma.jellyplay.feature.onboarding.generated.resources.onboarding_home_layout_title
import com.raulshma.jellyplay.feature.onboarding.generated.resources.onboarding_next
import com.raulshma.jellyplay.feature.onboarding.generated.resources.onboarding_next_finish
import com.raulshma.jellyplay.feature.onboarding.generated.resources.onboarding_playback_title
import com.raulshma.jellyplay.feature.onboarding.generated.resources.onboarding_review_title
import com.raulshma.jellyplay.feature.onboarding.generated.resources.onboarding_security_title
import com.raulshma.jellyplay.feature.onboarding.generated.resources.onboarding_seerr_title
import com.raulshma.jellyplay.feature.onboarding.generated.resources.onboarding_subtitles_title
import com.raulshma.jellyplay.feature.onboarding.generated.resources.onboarding_up_next
import com.raulshma.jellyplay.feature.onboarding.generated.resources.onboarding_welcome_title
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun OnboardingScreen(
    onComplete: () -> Unit,
    viewModel: OnboardingViewModel = koinViewModel(),
) {
    val preferences by viewModel.preferences.collectAsStateWithLifecycle()
    // The ViewModel owns page truth — the pager below only mirrors it and
    // reports drag-settled turns back. The wizard chrome (header position,
    // bottom bar, D-pad bounds) reads this one page so every control agrees.
    val currentPage by viewModel.currentPage.collectAsStateWithLifecycle()
    val pagerState = rememberPagerState(pageCount = { OnboardingStep.count })
    val lastPage = OnboardingStep.count - 1
    var bottomBarVisible by remember { mutableStateOf(false) }
    // A forced rewind jumps the pager; those intermediate pages must not be
    // reported back as user turns (they would move page truth off WELCOME).
    var suppressSettle by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        // The VM is activity-scoped (nav3 has no per-entry owner), so a wizard
        // re-opened from Settings must explicitly start a new visit at page 0.
        viewModel.startFresh()
        bottomBarVisible = true
    }

    // Pager <-> ViewModel two-way sync. Each direction acts only on a
    // difference, so the pair cannot feed each other a loop: a ViewModel
    // turn animates the pager, whose settle is then a same-page ack (no-op);
    // a user drag settles the pager somewhere the ViewModel doesn't know
    // yet — the only case the ack acts on.
    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.currentPage }
            .collect { page ->
                if (!suppressSettle) viewModel.onPageSettled(page)
            }
    }

    // A new visit (or an exit rewind) lands the pager on WELCOME immediately.
    LaunchedEffect(viewModel) {
        viewModel.entryEpoch.collect {
            if (pagerState.currentPage != 0) {
                suppressSettle = true
                pagerState.scrollToPage(0)
                suppressSettle = false
            }
        }
    }
    LaunchedEffect(pagerState) {
        viewModel.currentPage.collect { page ->
            if (pagerState.currentPage != page) pagerState.animateScrollToPage(page)
        }
    }

    // One-shot wizard exits pop the nav route. Both variants leave the
    // screen; Complete additionally persisted the completion flag on the
    // ViewModel side before this fires (the gate never re-fires for a
    // completer), Abandon closed without it.
    LaunchedEffect(viewModel) {
        viewModel.exits.collect { exit ->
            when (exit) {
                WizardExit.Complete -> onComplete()
                WizardExit.Abandon -> onComplete()
            }
        }
    }

    // Wizard Back: one page up, or — on the first page — leave the wizard
    // without completing. Always enabled so remote/system BACK is never a
    // bare nav pop: the ViewModel flushes a pending debounced Seerr write
    // before either arm (WELCOME has no fields today, so the flush is a
    // no-op there — the invariant is load-bearing the day fields land on
    // the first page).
    JellyPlayBackHandler(enabled = true) {
        viewModel.onBack()
    }

    Surface(
        color = MaterialTheme.colorScheme.background,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.statusBars),
        ) {
            OnboardingProgressHeader(
                currentPage = currentPage,
                pageCount = OnboardingStep.count,
                onBack = { viewModel.onBack() },
                onSkip = {
                    // Skip exits onboarding from any page — flush, the
                    // completion write, and the exit signal all live in
                    // exitWizard; the wizard can be re-run from Settings →
                    // Setup wizard.
                    viewModel.exitWizard(markComplete = true)
                },
            )

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            ) {
                HorizontalPager(
                    state = pagerState,
                    modifier = Modifier
                        .fillMaxSize()
                        .onDpadKey(
                            onRight = {
                                if (currentPage < lastPage) {
                                    viewModel.navigateToPage(currentPage + 1)
                                    true
                                } else false
                            },
                            onLeft = {
                                if (currentPage > 0) {
                                    viewModel.onBack()
                                    true
                                } else false
                            },
                        ),
                    beyondViewportPageCount = 1,
                ) { page ->
                    when (OnboardingStep.entries[page]) {
                        OnboardingStep.WELCOME -> {
                            WelcomeStep(
                                modifier = Modifier.imePadding().verticalScroll(rememberScrollState()),
                            )
                        }

                        OnboardingStep.APPEARANCE -> {
                            AppearanceStep(
                                themeMode = preferences.themeMode,
                                dynamicTheming = preferences.theme.dynamicTheming,
                                oledMode = preferences.theme.oledMode,
                                contrastLevel = preferences.contrastLevel,
                                accentColorSwatch = preferences.theme.accentColorSwatch,
                                colorStyle = preferences.theme.colorStyle,
                                homeHeroEnabled = preferences.homeHeroEnabled,
                                performanceMode = preferences.performanceMode,
                                onThemeModeChange = { mode -> viewModel.edit { it.appearance.setThemeMode(mode) } },
                                onDynamicThemingChange = { enabled -> viewModel.edit { it.appearance.setDynamicTheming(enabled) } },
                                onOledModeChange = { enabled -> viewModel.edit { it.appearance.setOledMode(enabled) } },
                                onContrastLevelChange = { level -> viewModel.edit { it.appearance.setContrastLevel(level) } },
                                onAccentColorSwatchChange = { swatch -> viewModel.edit { it.appearance.setAccentColorSwatch(swatch) } },
                                onColorStyleChange = { style -> viewModel.edit { it.appearance.setColorStyle(style) } },
                                onHomeHeroEnabledChange = { enabled -> viewModel.edit { it.homeDiscovery.setHomeHeroEnabled(enabled) } },
                                onPerformanceModeChange = { enabled -> viewModel.edit { it.appearance.setPerformanceMode(enabled) } },
                                modifier = Modifier.imePadding().verticalScroll(rememberScrollState()),
                            )
                        }

                        OnboardingStep.HOME_LAYOUT -> {
                            HomeLayoutStep(
                                homeMode = preferences.homeMode,
                                navBarShowLabels = preferences.navBarShowLabels,
                                enabledHomeSectionTypes = preferences.enabledHomeSectionTypes,
                                onHomeModeChange = { mode -> viewModel.edit { it.homeDiscovery.setHomeMode(mode) } },
                                onNavBarShowLabelsChange = { show -> viewModel.edit { it.navigation.setNavBarShowLabels(show) } },
                                onEnabledHomeSectionTypesChange = { types -> viewModel.edit { it.homeDiscovery.setEnabledHomeSectionTypes(types) } },
                                modifier = Modifier.imePadding().verticalScroll(rememberScrollState()),
                            )
                        }

                        OnboardingStep.PLAYBACK -> {
                            // One binary switch can't express GestureMode's three
                            // states: re-enabling must restore the user's prior
                            // choice, not silently upgrade them to ALL.
                            var lastEnabledGestureMode by remember {
                                mutableStateOf(preferences.videoGestureMode.takeIf { it != GestureMode.NONE })
                            }
                            PlaybackStep(
                                preferredPlayer = preferences.preferredPlayer,
                                streamingQuality = preferences.streamingQuality,
                                seekDurationMs = preferences.videoSeekDurationMs,
                                gesturesEnabled = preferences.videoGestureMode.tapsEnabled,
                                defaultOrientation = preferences.videoDefaultOrientation,
                                videoAutoplayNext = preferences.videoAutoplayNext,
                                defaultSpeed = preferences.audioDefaultSpeed,
                                gaplessEnabled = preferences.audioGaplessEnabled,
                                crossfadeDurationMs = preferences.audioCrossfadeDurationMs,
                                normalizationEnabled = preferences.audioNormalizationEnabled,
                                audioAutoplayNext = preferences.audioAutoplayNext,
                                onPreferredPlayerChange = { playerType -> viewModel.edit { it.playback.setPreferredPlayer(playerType) } },
                                onStreamingQualityChange = { quality -> viewModel.edit { it.playback.setStreamingQuality(quality) } },
                                onSeekDurationChange = { ms -> viewModel.edit { it.videoPlayer.setVideoSeekDurationMs(ms) } },
                                onGesturesEnabledChange = { enabled ->
                                    if (preferences.videoGestureMode != GestureMode.NONE) {
                                        lastEnabledGestureMode = preferences.videoGestureMode
                                    }
                                    viewModel.edit {
                                        it.videoPlayer.setVideoGestureMode(
                                            if (enabled) lastEnabledGestureMode ?: GestureMode.ALL else GestureMode.NONE,
                                        )
                                    }
                                },
                                onDefaultOrientationChange = { mode -> viewModel.edit { it.videoPlayer.setVideoDefaultOrientation(mode) } },
                                onVideoAutoplayNextChange = { enabled -> viewModel.edit { it.videoPlayer.setVideoAutoplayNext(enabled) } },
                                onDefaultSpeedChange = { speed -> viewModel.edit { it.audio.setAudioDefaultSpeed(speed) } },
                                onGaplessEnabledChange = { enabled -> viewModel.edit { it.audio.setAudioGaplessEnabled(enabled) } },
                                onCrossfadeDurationChange = { ms -> viewModel.edit { it.audio.setAudioCrossfadeDurationMs(ms) } },
                                onNormalizationEnabledChange = { enabled -> viewModel.edit { it.audio.setAudioNormalizationEnabled(enabled) } },
                                onAudioAutoplayNextChange = { enabled -> viewModel.edit { it.audio.setAudioAutoplayNext(enabled) } },
                                modifier = Modifier.imePadding().verticalScroll(rememberScrollState()),
                            )
                        }

                        OnboardingStep.SUBTITLES -> {
                            SubtitlesStep(
                                subtitleStyle = preferences.subtitleStyle,
                                onSubtitleStyleChange = { style -> viewModel.edit { it.subtitle.setSubtitleStyle(style) } },
                                modifier = Modifier.imePadding().verticalScroll(rememberScrollState()),
                            )
                        }

                        OnboardingStep.DOWNLOADS -> {
                            DownloadsStep(
                                wifiOnlyDownloads = preferences.wifiOnlyDownloads,
                                downloadQuality = preferences.downloadQuality,
                                smartDownloadsEnabled = preferences.smartDownloadsEnabled,
                                autoDownloadMode = preferences.autoDownloadMode,
                                onWifiOnlyDownloadsChange = { enabled -> viewModel.edit { it.downloads.setWifiOnlyDownloads(enabled) } },
                                onDownloadQualityChange = { quality -> viewModel.edit { it.downloads.setDownloadQuality(quality) } },
                                onSmartDownloadsChange = { enabled -> viewModel.edit { it.downloads.setSmartDownloadsEnabled(enabled) } },
                                onAutoDownloadModeChange = { mode -> viewModel.edit { it.downloads.setAutoDownloadMode(mode) } },
                                modifier = Modifier.imePadding().verticalScroll(rememberScrollState()),
                            )
                        }

                        OnboardingStep.SECURITY -> {
                            val biometricAvailable = biometricPromptAvailable()
                            SecurityStep(
                                pinLockEnabled = preferences.pinLockEnabled,
                                biometricLockEnabled = preferences.biometricLockEnabled,
                                autoLockTimerMs = preferences.autoLockTimerMs,
                                onPinLockEnabledChange = { enabled -> viewModel.edit { it.security.setPinLockEnabled(enabled) } },
                                onPinHashSet = { hash -> viewModel.edit { it.security.setPinHash(hash) } },
                                biometricAvailable = biometricAvailable,
                                onBiometricLockEnabledChange = { enabled -> viewModel.edit { it.security.setBiometricLockEnabled(enabled) } },
                                onAutoLockTimerMsChange = { ms -> viewModel.edit { it.security.setAutoLockTimerMs(ms) } },
                                hashPin = viewModel::hashPin,
                                modifier = Modifier.imePadding().verticalScroll(rememberScrollState()),
                            )
                        }

                        OnboardingStep.SEERR -> {
                            val seerrPrefs by viewModel.seerrPreferences.collectAsStateWithLifecycle()
                            SeerrStep(
                                seerrPreferences = seerrPrefs,
                                actions = viewModel.seerrEditActions,
                                onSkipStep = { viewModel.navigateToPage(OnboardingStep.REVIEW.index) },
                                modifier = Modifier.imePadding().verticalScroll(rememberScrollState()),
                            )
                        }

                        OnboardingStep.REVIEW -> {
                            val seerrPrefs by viewModel.seerrPreferences.collectAsStateWithLifecycle()
                            ReviewStep(
                                preferences = preferences,
                                seerrConnected = seerrPrefs.serverUrl.isNotBlank(),
                                onEdit = { step -> viewModel.navigateToPage(step.index) },
                                modifier = Modifier.imePadding().verticalScroll(rememberScrollState()),
                            )
                        }

                        OnboardingStep.COMPLETION -> {
                            CompletionStep(
                                onStartWatching = { viewModel.exitWizard(markComplete = true) },
                                modifier = Modifier.imePadding().verticalScroll(rememberScrollState()),
                            )
                        }
                    }
                }
            }

            // Flow affordance: name where the primary action lands. The review
            // page is the last actionable step (Completion has its own button),
            // so its primary action is "Finish setup" instead of "Next".
            val nextStep = OnboardingStep.nextStepAfter(currentPage)
            val upNextHint = if (nextStep != null && nextStep != OnboardingStep.COMPLETION) {
                stringResource(Res.string.onboarding_up_next, stepTitle(nextStep))
            } else {
                null
            }
            val nextLabel = when (currentPage) {
                // The welcome page promises nothing to "continue" past — its
                // action is the invitation itself.
                OnboardingStep.WELCOME.index -> stringResource(Res.string.onboarding_get_started)
                OnboardingStep.REVIEW.index -> stringResource(Res.string.onboarding_next_finish)
                else -> stringResource(Res.string.onboarding_next)
            }

            AnimatedVisibility(
                visible = bottomBarVisible && currentPage < lastPage,
                enter = slideInVertically(
                    animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
                    initialOffsetY = { it },
                ) + fadeIn(MaterialTheme.motionScheme.defaultEffectsSpec()),
                exit = slideOutVertically(
                    animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
                    targetOffsetY = { it },
                ) + fadeOut(MaterialTheme.motionScheme.fastEffectsSpec()),
            ) {
                OnboardingBottomBar(
                    onNext = { viewModel.navigateToPage(currentPage + 1) },
                    label = nextLabel,
                    hint = upNextHint,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

/**
 * Sticky primary action: one full-width button, matching the completion step's
 * Start Watching button. Back and skip live in [OnboardingProgressHeader] so
 * the bottom bar never splits attention between competing controls. An "Up
 * next" line tells the user where the tap lands before they commit to it.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun OnboardingBottomBar(
    onNext: () -> Unit,
    label: String,
    hint: String?,
    modifier: Modifier = Modifier,
) {
    val isTv = LocalTvMode.current
    val nextFocusRequester = remember { FocusRequester() }
    val nextFocusState = rememberTvFocusState(focusedScale = AnimationTokens.TvFocusScaleCard)

    LaunchedEffect(Unit) {
        if (isTv) nextFocusRequester.tryRequestFocus("onboarding_next")
    }

    Surface(
        modifier = modifier,
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.95f),
        tonalElevation = flatPanelElevation(3.dp),
        // Only the top is rounded: the bar meets the screen edge, so bottom
        // rounding would expose slivers of the background underneath.
        shape = LocalThemeAppearance.current.topSheetShape(ShapeCache.smoothTop24),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                // max(nav bar, IME) so the action rises above the keyboard too
                .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime))
                .padding(horizontal = 24.dp, vertical = 16.dp),
        ) {
            if (hint != null) {
                // Centered under the button's own axis so the two read as one
                // announcement ("where this tap lands" + the tap target).
                Text(
                    text = hint,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(10.dp))
            }
            Button(
                colors = primaryButtonColors(),
                onClick = onNext,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp)
                    .focusRequester(nextFocusRequester)
                    .then(nextFocusState.focusModifier)
                    .tvFocusIndicator(nextFocusState, ShapeCache.smooth16),
                shape = ShapeCache.smooth16,
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.width(8.dp))
                Icon(
                    imageVector = Tabler.Outline.ArrowRight,
                    contentDescription = null,
                )
            }
        }
    }
}

/** Step names for the bottom bar's "Up next" line — read from the one step axis. */
@Composable
private fun stepTitle(step: OnboardingStep): String = when (step) {
    OnboardingStep.WELCOME -> stringResource(Res.string.onboarding_welcome_title).replace('\n', ' ')
    OnboardingStep.APPEARANCE -> stringResource(Res.string.onboarding_appearance_title)
    OnboardingStep.HOME_LAYOUT -> stringResource(Res.string.onboarding_home_layout_title)
    OnboardingStep.PLAYBACK -> stringResource(Res.string.onboarding_playback_title)
    OnboardingStep.SUBTITLES -> stringResource(Res.string.onboarding_subtitles_title)
    OnboardingStep.DOWNLOADS -> stringResource(Res.string.onboarding_downloads_title)
    OnboardingStep.SECURITY -> stringResource(Res.string.onboarding_security_title)
    OnboardingStep.SEERR -> stringResource(Res.string.onboarding_seerr_title)
    OnboardingStep.REVIEW -> stringResource(Res.string.onboarding_review_title)
    OnboardingStep.COMPLETION -> stringResource(Res.string.onboarding_completion_title)
}

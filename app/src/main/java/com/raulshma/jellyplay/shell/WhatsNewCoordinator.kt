package com.raulshma.jellyplay.shell

import com.raulshma.jellyplay.core.data.whatsnew.WhatsNewRepository
import com.raulshma.jellyplay.core.datastore.experimental.ExperimentalStore
import com.raulshma.jellyplay.core.datastore.runtime.AppRuntimeStateStore
import com.raulshma.jellyplay.core.model.WhatsNewRelease
import com.raulshma.jellyplay.whatsnew.WhatsNewDecision
import com.raulshma.jellyplay.whatsnew.WhatsNewState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Owns the post-update What's New prompt behind a small seam (the twin of
 * [AppUpdateCoordinator] for the release-notes feed): one [state] flow the shell
 * renders, plus the dismiss command the sheet issues. The seen-version stamp,
 * the show-once policy, and the offline-first content lookup are private to
 * this module; the pure policy lives in [WhatsNewDecision].
 *
 * Launch flow ([onSessionRestored], after session restore):
 *  1. Decide the phase from seen-version + onboarding state.
 *  2. Present cached release notes only. Opening the Settings archive
 *     explicitly refreshes the feed. A launch never contacts GitHub for notes.
 *
 * The sheet is rendered by the shell only while the update sheet is Idle —
 * an available self-update outranks the What's New presentation; this
 * coordinator never needs to know that.
 *
 * Content is the release body (same artifact the update sheet shows): the
 * `## What's New` table becomes the guided cards, and a body without the
 * table still presents as markdown, so "content exists" means the release
 * carries either.
 */
class WhatsNewCoordinator(
    private val whatsNewRepository: WhatsNewRepository,
    private val experimentalStore: ExperimentalStore,
    private val appRuntimeStateStore: AppRuntimeStateStore,
    private val currentVersionName: () -> String,
) : ShellCoordinator() {

    private val _state = MutableStateFlow<WhatsNewState>(WhatsNewState.Idle)
    val state: StateFlow<WhatsNewState> = _state.asStateFlow()

    /**
     * Launch-time hook, called once session restore completes (the same
     * callback that drives [AppUpdateCoordinator.onSessionRestored]).
     */
    fun onSessionRestored() {
        commandScope.launch {
            val installed = currentVersionName()
            val seen = experimentalStore.whatsNewSeenVersion.first()
            val onboardingCompleted = appRuntimeStateStore.isOnboardingCompleted()

            when (WhatsNewDecision.launchPhase(installed, seen, onboardingCompleted)) {
                WhatsNewDecision.Phase.NONE -> {
                    // Steady-state launch: no prompt, and no network call —
                    // the Settings archive refreshes itself when opened.
                }
                WhatsNewDecision.Phase.STAMP_SILENTLY -> {
                    experimentalStore.setWhatsNewSeenVersion(installed)
                }
                WhatsNewDecision.Phase.SHOW_IF_CONTENT -> presentOrUpdateStamp(installed)
            }
        }
    }

    private suspend fun presentOrUpdateStamp(installed: String) {
        val cached = WhatsNewDecision.releaseToShow(installed, whatsNewRepository.releasesSnapshot())
        if (cached != null) {
            _state.value = WhatsNewState.Show(cached)
        } else {
            experimentalStore.setWhatsNewSeenVersion(installed)
        }
    }

    /**
     * Closes the sheet and stamps the shown version seen — the single exit
     * path (explicit dismiss AND deep-link navigation both land here), which
     * is what makes the presentation once-per-release.
     */
    fun dismiss() {
        val shown = (_state.value as? WhatsNewState.Show)?.release
        _state.value = WhatsNewState.Idle
        if (shown != null) {
            commandScope.launch {
                experimentalStore.setWhatsNewSeenVersion(
                    WhatsNewRelease.normalizeVersion(shown.version),
                )
            }
        }
    }
}

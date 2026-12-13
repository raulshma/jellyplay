package com.raulshma.jellyplay.feature.player.video

import com.raulshma.jellyplay.core.model.MaxZoom
import com.raulshma.jellyplay.core.model.MediaSegment
import com.raulshma.jellyplay.core.model.MediaSegmentType
import com.raulshma.jellyplay.core.model.OrientationMode
import com.raulshma.jellyplay.core.model.PauseFadeStyle
import com.raulshma.jellyplay.core.model.SegmentBehavior
import com.raulshma.jellyplay.feature.player.video.engine.AspectRatio

/**
 * Pure decision logic extracted verbatim from `VideoPlayerScreen` so it is
 * reachable by the JVM tests instead of living inline in composition (the
 * Home-feature `homeQuickActionEffect` precedent). The screen keeps only the
 * effect shells — delay/timing, engine/viewModel dispatch — and reduces each
 * decision to a one-line call here. No Compose types in these signatures.
 */

/**
 * Resume-skip target behind the ViewModel's `applyResumeSkip` funnel — the
 * `videoSkipBackOnResumeMs` rewind shared by the audio-focus regain path and
 * `resumePlayback`. A non-positive [skipMs] means the preference is disabled
 * and the position passes through unchanged; otherwise the target is the
 * position rewound by [skipMs], floored at zero (no upper clamp — the seek
 * always lands at or before the current position).
 */
internal fun resumeSkipTargetMs(currentPositionMs: Long, skipMs: Long): Long =
    if (skipMs <= 0L) {
        currentPositionMs
    } else {
        (currentPositionMs - skipMs).coerceAtLeast(0L)
    }


/**
 * What the player's entry orientation lock MEANS, as data: TV and cast paths
 * lock immediately, the per-preference path applies only after the screen's
 * `delay(400)` race guard (the timing shell stays in the LaunchedEffect).
 */
internal sealed interface OrientationLockDecision {
    /** The lock both variants carry; only the settle timing differs. */
    val lock: PlayerOrientationLock

    /** Lock now — no settle delay. */
    data class Immediate(override val lock: PlayerOrientationLock) : OrientationLockDecision

    /** Lock only after the screen's settle delay elapses. */
    data class SettleFirst(override val lock: PlayerOrientationLock) : OrientationLockDecision
}

/**
 * The player's entry orientation fold: TV wins (always sensor-landscape for
 * TV), then cast (follow the user), otherwise the user's orientation
 * preference mapped to its platform-neutral lock.
 */
internal fun orientationLockDecision(
    isTv: Boolean,
    isCastConnected: Boolean,
    preference: OrientationMode,
): OrientationLockDecision = when {
    isTv -> OrientationLockDecision.Immediate(PlayerOrientationLock.TV_LANDSCAPE)
    isCastConnected -> OrientationLockDecision.Immediate(PlayerOrientationLock.USER)
    else -> OrientationLockDecision.SettleFirst(preference.toPlayerOrientationLock())
}

private fun OrientationMode.toPlayerOrientationLock(): PlayerOrientationLock = when (this) {
    OrientationMode.SENSOR_LANDSCAPE -> PlayerOrientationLock.SENSOR_LANDSCAPE
    OrientationMode.SENSOR_PORTRAIT -> PlayerOrientationLock.SENSOR_PORTRAIT
    OrientationMode.SENSOR -> PlayerOrientationLock.SENSOR
    OrientationMode.LOCKED_LANDSCAPE -> PlayerOrientationLock.LOCKED_LANDSCAPE
    OrientationMode.LOCKED_PORTRAIT -> PlayerOrientationLock.LOCKED_PORTRAIT
}

/**
 * AUTO ladder: an explicit selection wins; AUTO resolves to the detected
 * content ratio, falling back to FIT when nothing was detected yet.
 */
internal fun effectiveAspectRatio(selected: AspectRatio, detected: AspectRatio?): AspectRatio =
    if (selected == AspectRatio.AUTO) detected ?: AspectRatio.FIT else selected

/**
 * Skip-segment button AVAILABILITY precedence: a segment must exist and its
 * configured behavior must ask for a button, and the button is suppressed by
 * the cinema-intro overlay. During an OUTRO the up-next overlay wins (its own
 * play affordance replaces the skip button); up-next does not suppress
 * non-OUTRO segments. PiP/controls visibility gate the prompt's SHOWING (the
 * timed-skip pipeline owns that), not its availability.
 */
internal fun isSkipSegmentButtonVisible(
    activeSegment: MediaSegment?,
    segmentBehavior: SegmentBehavior,
    isInPipMode: Boolean,
    isCinemaIntroVisible: Boolean,
    shouldShowUpNext: Boolean,
    areControlsVisible: Boolean,
): Boolean =
    areControlsVisible && activeSegment != null &&
        segmentBehavior == SegmentBehavior.SHOW_BUTTON &&
        !isInPipMode &&
        !isCinemaIntroVisible &&
        !(activeSegment.type == MediaSegmentType.OUTRO && shouldShowUpNext)

/**
 * Skip-prompt SHOWING precedence: the timed pipeline's verdict
 * ([timedVisible]) normally rules, but the `skip_prompt_duration_ms`
 * whole-segment sentinel bypasses it — the invitation stays up for the entire
 * segment (the pre-timed-prompt behavior), with no countdown, no
 * controls-visibility gate and no interaction requirement. Both modes share
 * the hard suppression arms (sheet / lock / PiP via [canShow]); in
 * whole-segment mode a cinema-intro pre-roll counts as "something to skip"
 * on its own, since the segment button itself is suppressed while it plays.
 */
internal fun isSkipPromptShown(
    wholeSegmentMode: Boolean,
    cinemaIntroActive: Boolean,
    segmentAvailable: Boolean,
    canShow: Boolean,
    timedVisible: Boolean,
): Boolean = canShow && if (wholeSegmentMode) {
    cinemaIntroActive || segmentAvailable
} else {
    timedVisible
}

// The player-chrome policies shared with the live player's screen moved to
// the shared player-contract home
// (com.raulshma.jellyplay.feature.player.video.chrome.PlayerChromePolicies)
// so both screens cite the same ONE policy instead of byte-identical copies:
// `controlsAutoHideTimeoutMs` (first to move), then the step-seek family
// (`seekBackTargetMs` / `seekForwardTargetMs` / `stepSeekTargetMs`), the
// auto-hide gate (`shouldScheduleControlsAutoHide`) and the PiP-transition
// teardown gate (`shouldRestoreHostWindowOnDispose`). `resumeSkipTargetMs`
// stays here — it is VOD resume policy.

/**
 * User-supplied font gate: the picked file must be TrueType or OpenType
 * (case-insensitive match on the display name's extension).
 */
internal fun isSupportedUserFontFile(displayName: String?): Boolean {
    val name = displayName?.lowercase().orEmpty()
    return name.endsWith(".ttf") || name.endsWith(".otf")
}

// ── Mark-watched-and-skip / mark-unwatched-and-quit ────────────────

/**
 * How a played-mark reaches the item — the same two arms the watched-threshold
 * callback uses (`PlaybackProgressReporter`'s `onWatchedThresholdReached`):
 * the server round-trip through `UserDataMutator.setPlayed` (via
 * `PlayedStateSync`, outbox when offline) or the local-only offline mark
 * (`OfflinePlaybackFacade.recordPlayed`). `SeenMediaRepository` is notification
 * de-dup — deliberately NOT one of these.
 */
internal enum class WatchedMarkPath { SERVER, OFFLINE_LOCAL }

/**
 * The mark-and-then decisions behind the two overflow actions, as data. The
 * ViewModel keeps only the effect shells (the mark dispatch, the
 * advance-vs-close verbs) and reduces each press to the fields here:
 *
 *  - [watchedMarkPath] — incognito routes "mark watched" to the offline-local
 *    mark exactly like the threshold callback (never the server, never an
 *    outbox row);
 *  - [watchedAdvancesToNext] — "mark watched & skip" advances to the next
 *    episode when one is known. A SyncPlay session advances even without a
 *    locally-resolved sibling: `EpisodeNavigator.next` resolves the sibling
 *    itself and routes through the group queue when it holds the item, so
 *    reusing the verb keeps the group in step (an absent sibling is the
 *    navigator's no-op, not a close);
 *  - [unwatchedMarkApplied] — "mark unwatched & exit" is a no-op mark in
 *    incognito (the whole point of incognito is leaving no watch state); the
 *    exit still happens on both paths.
 */
internal data class WatchedActionDecision(
    val watchedMarkPath: WatchedMarkPath,
    val watchedAdvancesToNext: Boolean,
    val unwatchedMarkApplied: Boolean,
)

/**
 * The pause-details overlay's gate (#13): when the pref is on and playback is
 * paused, the player renders a quiet item-details panel (title, metadata
 * line, synopsis, cast ribbon — all data already in the uiState projection).
 * [hasDetails] means the session actually carries displayable content (a
 * title or a synopsis); [screensaverActive] is the #11 paused-idle
 * screensaver's live state — the details YIELD to it (the screensaver covers
 * the whole surface; a details panel under a clock would be unreadable
 * twice). Pure so the precedence stays pinned by [PauseDetailsPolicyTest]
 * instead of living inline in the overlay stack.
 */
internal fun shouldShowPauseDetails(
    enabled: Boolean,
    isPaused: Boolean,
    hasDetails: Boolean,
    screensaverActive: Boolean,
    delayElapsed: Boolean = true,
): Boolean = enabled && isPaused && hasDetails && !screensaverActive && delayElapsed

/**
 * Whether the pause-details progress footer (bar + `% watched` + Ends at)
 * renders: only while the player chrome is HIDDEN. With controls up, the
 * real seekbar + header clock already show both, and a second full-width
 * bar reads as a duplicate, interactive slider (device-pass confusion).
 * Chrome still auto-hides while paused, so the footer keeps its long-pause
 * readout role exactly when nothing else shows progress.
 */
internal fun pauseDetailsProgressFooterVisible(controlsVisible: Boolean): Boolean = !controlsVisible

/**
 * Gate for the 5-second playback-start content advisory card: shown only when
 * the pref is enabled, playback is actively running past initialization, no
 * PiP/lock/cast surface covers the player, and the item carries either an
 * official rating or advisory tags.
 */
internal fun shouldShowPlaybackAdvisoryCard(
    enabled: Boolean,
    isPlaying: Boolean,
    isInitializing: Boolean,
    isInPipMode: Boolean,
    isScreenLocked: Boolean,
    isCasting: Boolean,
    officialRating: String?,
    advisoryTags: List<String>,
): Boolean = enabled &&
    isPlaying &&
    !isInitializing &&
    !isInPipMode &&
    !isScreenLocked &&
    !isCasting &&
    (!officialRating.isNullOrBlank() || advisoryTags.isNotEmpty())

/**
 * The decision matrix for the two mark-and-exit overflow actions. Pure so the
 * incognito/SyncPlay/has-next combinations stay pinned by the JVM matrix test
 * instead of living inline in the ViewModel.
 */
internal fun decideWatchedActions(
    hasNext: Boolean,
    incognito: Boolean,
    isInSyncPlay: Boolean,
): WatchedActionDecision = WatchedActionDecision(
    watchedMarkPath = if (incognito) WatchedMarkPath.OFFLINE_LOCAL else WatchedMarkPath.SERVER,
    watchedAdvancesToNext = hasNext || isInSyncPlay,
    unwatchedMarkApplied = !incognito,
)
// ── The second QoL batch's pref folds (pure; consumed by the screen root) ──

/** The ambient-backdrop gate: the pref AND the aspect rule (CROP always excluded; FILL admits via the under-fill pref). */
internal fun ambientBackdropGate(enabled: Boolean, effective: AspectRatio, allowUnderFill: Boolean): Boolean =
    enabled && effective != AspectRatio.CROP && (allowUnderFill || effective != AspectRatio.FILL)

/** The pinch-zoom ceiling (the max-zoom pref's arm; X3 keeps the long-standing 1..3 clamp). */
internal fun maxZoomScale(maxZoom: MaxZoom): Float = when (maxZoom) {
    MaxZoom.X2 -> 2f
    MaxZoom.X3 -> 3f
    MaxZoom.X4 -> 4f
}

/** The pause-details panel's fade-IN duration (the pause-fade-style pref's family). */
internal fun pauseDetailsFadeInMs(style: PauseFadeStyle): Int = when (style) {
    PauseFadeStyle.FAST -> 100
    PauseFadeStyle.DEFAULT -> 200
    PauseFadeStyle.SLOW -> 400
}

/** The pause-details panel's fade-OUT duration (the pause-fade-style pref's family). */
internal fun pauseDetailsFadeOutMs(style: PauseFadeStyle): Int = when (style) {
    PauseFadeStyle.FAST -> 150
    PauseFadeStyle.DEFAULT -> 300
    PauseFadeStyle.SLOW -> 500
}

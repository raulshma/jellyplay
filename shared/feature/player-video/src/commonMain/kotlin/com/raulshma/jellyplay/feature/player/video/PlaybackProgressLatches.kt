package com.raulshma.jellyplay.feature.player.video

import kotlin.concurrent.Volatile

/**
 * The one-shot latches of [PlaybackProgressReporter], extracted as a holder so
 * the reporter's tick/check logic reads them through one delegation seam.
 *
 * These are ORTHOGONAL one-shots, not stages of one lifecycle: the watched
 * threshold can fire and *then* the error latch can be set (a decode error
 * after 95 % still must not flip the teardown stop's `failed` flag), the
 * ended-no-next latch is independent of both, and the stalled-finish latch
 * carries its own baseline pair. That is why this is a struct with fields +
 * reset verbs, not a phase enum.
 *
 * The two resets are deliberately ASYMMETRIC — mirror them field-by-field,
 * do not "symmetrize":
 * - [resetForLoad] (a successful (re)load / new item, via the reporter's
 *   `startPositionTracking`) clears EVERY latch, including [errorLatch] and
 *   [stalledStopReportedSessionId]: playback actually resuming is the only
 *   recovery point that re-arms the watched threshold after an error.
 * - [cancelJobs] (teardown) clears only the per-item progression latches. It
 *   deliberately preserves [errorLatch] (the session reads it for the
 *   teardown stop's `failed` flag *after* cancelling — an errored item must
 *   never mark watched, and the stop must say so) and
 *   [stalledStopReportedSessionId] (the teardown dedup read happens after
 *   cancelling too, or the session's own stop would downgrade the position
 *   the stalled-finish path already reported at the full duration).
 *
 * [stalledLastAdvancedAtMs] is touched by NEITHER reset (nor ever cleared
 * anywhere): both resets put [stalledLastPositionMs] back to the -1 sentinel,
 * so the next in-window tick mismatches it and re-stamps
 * [stalledLastAdvancedAtMs] through the position-change branch before any
 * stalled-duration is computed. Resetting it would be dead work; leaving it
 * is the pinned behavior.
 */
internal class PlaybackProgressLatches {

    /** One-shot: the tick-path "ended with nothing next" safety net fired. */
    var endedNoNextTriggered = false

    /** One-shot: the watched-threshold callback fired for this item. */
    var watchedThresholdTriggered = false

    /**
     * Error latch: set the moment the engine enters ERROR or an
     * [com.raulshma.jellyplay.feature.player.video.engine.EngineDecision.ShowError]
     * fired for the current item (the session forwards those via the
     * reporter's `onEngineError`); cleared only by [resetForLoad] — a load
     * that actually succeeds and restarts tracking (the funnel every retry /
     * transcode-fallback / new-item path goes through). While latched the
     * watched-threshold callback stays suppressed for the remainder of the
     * item, so a decode error at 99 % cannot mark the episode watched, and
     * the session's teardown stop-report carries `failed = true` so the
     * server skips its own "≥X % = played" rule on the aborted session.
     *
     * @Volatile: written from the position tick / the session's decision
     * fan-out (main), read by `PlaybackSession.release` off-main.
     */
    @Volatile
    var errorLatch = false

    /** One-shot latch for the stalled-finish completion. */
    var stalledFinishTriggered = false

    /** Last position seen inside the end window; -1 while outside it. */
    var stalledLastPositionMs = -1L

    /** Clock reading at which [stalledLastPositionMs] was first seen. Never reset (see class doc). */
    var stalledLastAdvancedAtMs = 0L

    /**
     * Session id the stalled-finish path already stop-reported (at the FULL
     * duration). `PlaybackSession` consults [hasReportedStopFor] so its own
     * teardown stop for the same session is deduped away instead of
     * downgrading the server-side position below the reported end.
     *
     * @Volatile: written from the tick, read by the session's teardown paths.
     */
    @Volatile
    var stalledStopReportedSessionId: String? = null

    /** Latch the error state (engine ERROR tick or a forwarded ShowError). */
    fun markErrorLatched() {
        errorLatch = true
    }

    /** Read seam for the session's teardown stop-report (`failed` flag). */
    fun isErrorLatched(): Boolean = errorLatch

    /**
     * Whether the stalled-finish path already stop-reported [sessionId] (at
     * the full duration) — the session's own stop for that session would be
     * a duplicate and is suppressed.
     */
    fun hasReportedStopFor(sessionId: String): Boolean =
        stalledStopReportedSessionId == sessionId

    /**
     * Successful (re)load: clear ALL latches. A load that actually resumes
     * playback is the recovery point that re-arms the watched-threshold
     * callback after an error — the retry / transcode-fallback / next-item
     * paths all restart tracking here. [stalledLastAdvancedAtMs] stays
     * untouched (see class doc).
     */
    fun resetForLoad() {
        endedNoNextTriggered = false
        watchedThresholdTriggered = false
        errorLatch = false
        stalledFinishTriggered = false
        stalledLastPositionMs = -1L
        stalledStopReportedSessionId = null
    }

    /**
     * Job teardown: clear the per-item progression latches ONLY.
     * [errorLatch] and [stalledStopReportedSessionId] deliberately survive —
     * the session reads both *after* cancelling (teardown `failed` flag and
     * stop dedup). [stalledLastAdvancedAtMs] stays untouched (see class doc).
     */
    fun cancelJobs() {
        endedNoNextTriggered = false
        watchedThresholdTriggered = false
        stalledFinishTriggered = false
        stalledLastPositionMs = -1L
    }
}

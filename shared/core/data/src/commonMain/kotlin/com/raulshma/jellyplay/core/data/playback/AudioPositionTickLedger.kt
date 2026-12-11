package com.raulshma.jellyplay.core.data.playback

/**
 * The shared position-tick EXECUTION ladder of both audio adapters — the
 * Android media3 `AudioPlaybackManager` and the desktop
 * `DesktopAudioQueueManager` ticker bodies previously ran byte-identical
 * after building the same [AudioQueuePolicy.positionTickPlan]:
 *
 * 1. A–B enforcement seek ([AudioQueuePolicy.PositionTickPlan.seekToMs]) —
 *    through the caller's per-tick seek lambda (the one load-bearing
 *    difference between the adapters: `ExoPlayer.seekTo` vs the mpv
 *    engine's `seekTo`).
 * 2. The display publish ([publishTick] — the chassis core's
 *    `publishTick`, supplied as a lambda so this ledger stays testable
 *    with no state core and no engine).
 * 3. The last-published position/duration bookkeeping below — the dedup
 *    inputs the NEXT tick's plan is built from.
 * 4. The lyric-index refresh, gated on
 *    [AudioQueuePolicy.PositionTickPlan.updateLyricIndex] and run through
 *    the caller's lambda (which re-reads the just-published position flow
 *    at call time, exactly as the inlined bodies did).
 *
 * What this ledger deliberately does NOT own: plan construction (the
 * adapters still read their engine position/duration and build the plan
 * through [AudioQueuePolicy.positionTickPlan] with this ledger's lasts)
 * and the Android-only tick tail (crossfade trigger + bandwidth sampling),
 * which stays in the Android manager after the [execute] call.
 *
 * One instance per position-tracking START (like the Android bandwidth
 * sampler beside it): a fresh ledger's lasts are 0, preserving the
 * per-start reset the adapters' former tick-local `lastPosition`/
 * `lastDuration` locals had. The publish already carries the PRE-seek
 * position when an A–B loop fires (the plan pins that order); this ladder
 * must not reorder step 1 ahead of step 2.
 *
 * Main-thread confined by contract (the adapters' tick bodies are).
 */
internal class AudioPositionTickLedger(
    /** The display publish — the chassis core's tick write, as a lambda. */
    private val publishTick: (AudioQueuePolicy.PositionTickPlan) -> Unit,
) {
    /** Last position this ledger published (0 until the first publish). */
    var lastPublishedPositionMs: Long = 0L
        private set

    /** Last duration this ledger published (0 until the first publish). */
    var lastPublishedDurationMs: Long = 0L
        private set

    /**
     * Executes one tick's [plan] in the adapters' pinned order: seek →
     * publish → lasts update → lyric-index refresh (gated). [seekTo] runs
     * only when the plan carries an A–B enforcement target;
     * [refreshLyricIndex] runs only when the plan gates the lyric scan on.
     */
    fun execute(
        plan: AudioQueuePolicy.PositionTickPlan,
        seekTo: (Long) -> Unit,
        refreshLyricIndex: () -> Unit,
    ) {
        plan.seekToMs?.let(seekTo)
        publishTick(plan)
        plan.publishPositionMs?.let { lastPublishedPositionMs = it }
        plan.publishDurationMs?.let { lastPublishedDurationMs = it }
        if (plan.updateLyricIndex) refreshLyricIndex()
    }
}

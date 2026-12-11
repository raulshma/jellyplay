package com.raulshma.jellyplay.core.concurrency

import java.util.concurrent.atomic.AtomicInteger

/**
 * The epoch guard every collector-fed refresh poke spells by hand — one
 * monotonic counter whose current value IS the identity of the newest
 * refresh window:
 *
 *  - [bump] (or [capture] after a bump) mints the caller's epoch token;
 *  - [isCurrent] answers whether that token still owns the window.
 *
 * A refresh captured against an older epoch is stale: its error/settle
 * writes must not land in the newer window — even when the newer window
 * spans the same dates or the same servers, which a state-match check
 * alone would let through (the UpcomingCalendar same-window-restart pin).
 *
 * This is the shared home for the counter UpcomingCalendarViewModel used
 * to hand-roll as a bare `Int` beside five raw `epoch == refreshEpoch`
 * compares, and the guard ArrQueueViewModel gained with it (the
 * state-machine registry's R-FEAT-9: a stale refresh failure writing its
 * error + loading settle over the newer refresh's state). A future poke
 * site reaches for this holder instead of minting its own counter — **a
 * hand-rolled epoch counter beside a refresh poke is the defect shape**.
 *
 * Thread-safe: the counter is an [AtomicInteger] (the module's
 * `java.util.concurrent` precedent — [SingleFlight]'s ConcurrentHashMap
 * rides commonMain the same way, all targets compiling it as JVM
 * bytecode). Capture and bump are single atomic reads/steps, so a poke
 * on one dispatcher is judged correctly against a settle on another.
 *
 * Tokens are plain [Int]s: [capture] never mints, so two captures without
 * an intervening [bump] return the same token and both read current —
 * capture-then-guard within one window is the caller's own sequencing.
 * The counter wraps on overflow; equality still discriminates every
 * realistic window (a stale token would have to survive 2^32 bumps to
 * read current again).
 */
class RefreshEpoch {

    private val counter = AtomicInteger(0)

    /** The current epoch token, without advancing the counter. */
    fun capture(): Int = counter.get()

    /** Advances the counter and returns the new epoch token — the minting poke. */
    fun bump(): Int = counter.incrementAndGet()

    /** True while [epoch] is still the newest token — the stale-write guard. */
    fun isCurrent(epoch: Int): Boolean = counter.get() == epoch
}

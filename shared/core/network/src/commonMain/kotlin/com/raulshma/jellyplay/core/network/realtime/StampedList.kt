package com.raulshma.jellyplay.core.network.realtime

/**
 * One realtime list push with its push time, emitted atomically.
 *
 * The stamp is taken at the channel's parse site for the exact payload in
 * [value], so a consumer can judge recency from [pushedAtMs] carried by the
 * same emission it paints — never from collection time (the shared flow
 * replays its last emission to every new collector, and that replay can be
 * arbitrarily old) and never from a side-channel stamp that may have
 * advanced past the replayed list.
 *
 * [pushedAtMs] is wall-clock millis ([System.currentTimeMillis] at the parse
 * site); 0 is the never-pushed sentinel (only test doubles construct it —
 * channels stamp every emission they produce).
 */
data class StampedList<T>(
    val value: List<T>,
    val pushedAtMs: Long,
)

package com.raulshma.jellyplay.core.data.playback

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Execution-ladder pin for [AudioPositionTickLedger] — the shared
 * seek → publish → lasts → lyric-refresh order both audio adapters
 * previously hand-rolled identically after building the same
 * [AudioQueuePolicy.positionTickPlan] (the plan DECISIONS stay pinned by
 * `AudioQueuePolicyTest`; this suite pins what EXECUTING a plan does):
 *
 *  - an A–B seek fires BEFORE the publish, and the publish precedes the
 *    lasts update, which precedes the lyric refresh (proven by reading
 *    the lasts from inside the refresh lambda);
 *  - absent plan fields are true skips: no seek target → no seek call,
 *    lyric gate off → no refresh call, null publishes leave the lasts;
 *  - the lasts start at 0 (the per-tracking-start reset both adapters'
 *    former tick locals had).
 *
 * The publish port is a recording lambda — no state core, no engine.
 */
class AudioPositionTickLedgerTest {

    /** Records the ladder traffic; captures the lasts at lyric-refresh time. */
    private inner class Harness {
        val events = mutableListOf<String>()
        var lastsAtLyricRefresh: Pair<Long, Long>? = null

        val ledger = AudioPositionTickLedger(
            publishTick = { plan ->
                events += "publish:${plan.publishPositionMs}/${plan.publishDurationMs}"
            },
        )

        fun execute(plan: AudioQueuePolicy.PositionTickPlan) {
            ledger.execute(
                plan = plan,
                seekTo = { events += "seek:$it" },
                refreshLyricIndex = {
                    events += "lyric"
                    lastsAtLyricRefresh =
                        ledger.lastPublishedPositionMs to ledger.lastPublishedDurationMs
                },
            )
        }
    }

    private fun plan(
        seekToMs: Long? = null,
        publishPositionMs: Long? = null,
        publishDurationMs: Long? = null,
        updateLyricIndex: Boolean = false,
    ) = AudioQueuePolicy.PositionTickPlan(
        seekToMs = seekToMs,
        publishPositionMs = publishPositionMs,
        publishDurationMs = publishDurationMs,
        updateLyricIndex = updateLyricIndex,
    )

    @Test
    fun `lasts start at zero - the per-tracking-start reset`() {
        val h = Harness()
        assertEquals(0L, h.ledger.lastPublishedPositionMs)
        assertEquals(0L, h.ledger.lastPublishedDurationMs)
    }

    @Test
    fun `ladder runs seek before publish before lasts before lyric refresh`() {
        val h = Harness()

        h.execute(
            plan(
                seekToMs = 12_000L,
                publishPositionMs = 30_000L,
                publishDurationMs = 60_000L,
                updateLyricIndex = true,
            ),
        )

        assertEquals(
            listOf("seek:12000", "publish:30000/60000", "lyric"),
            h.events,
            "seek first, then the publish, then the lyric refresh",
        )
        assertEquals(
            30_000L to 60_000L,
            h.lastsAtLyricRefresh,
            "the lasts were already updated when the lyric refresh ran",
        )
        assertEquals(30_000L, h.ledger.lastPublishedPositionMs)
        assertEquals(60_000L, h.ledger.lastPublishedDurationMs)
    }

    @Test
    fun `null plan fields skip their ladder steps and leave the lasts untouched`() {
        val h = Harness()
        h.execute(plan(publishPositionMs = 5_000L, publishDurationMs = 60_000L))
        h.events.clear()

        h.execute(plan())

        assertEquals(
            listOf("publish:null/null"),
            h.events,
            "no seek target and no lyric gate — only the (null-carrying) publish runs",
        )
        assertEquals(5_000L, h.ledger.lastPublishedPositionMs, "a null position publish leaves the last")
        assertEquals(60_000L, h.ledger.lastPublishedDurationMs, "a null duration publish leaves the last")
    }

    @Test
    fun `each publish updates only the last it carries`() {
        val h = Harness()

        h.execute(plan(publishPositionMs = 5_000L))
        assertEquals(5_000L, h.ledger.lastPublishedPositionMs)
        assertEquals(0L, h.ledger.lastPublishedDurationMs)

        h.execute(plan(publishDurationMs = 60_000L))
        assertEquals(5_000L, h.ledger.lastPublishedPositionMs, "position last survives a duration-only publish")
        assertEquals(60_000L, h.ledger.lastPublishedDurationMs)

        h.execute(plan(publishPositionMs = 9_000L, publishDurationMs = 61_000L))
        assertEquals(9_000L, h.ledger.lastPublishedPositionMs)
        assertEquals(61_000L, h.ledger.lastPublishedDurationMs)
    }

    @Test
    fun `lyric refresh is gated on the plan flag`() {
        val h = Harness()

        h.execute(plan(publishPositionMs = 1_000L, updateLyricIndex = false))
        assertTrue(h.events.none { it == "lyric" }, "gate off → no lyric scan")
        assertEquals(null, h.lastsAtLyricRefresh)

        h.execute(plan(publishPositionMs = 2_000L, updateLyricIndex = true))
        assertEquals(1, h.events.count { it == "lyric" }, "gate on → exactly one refresh")
    }
}

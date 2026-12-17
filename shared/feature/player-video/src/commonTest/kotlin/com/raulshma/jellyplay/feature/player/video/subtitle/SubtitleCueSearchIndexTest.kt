package com.raulshma.jellyplay.feature.player.video.subtitle

import com.raulshma.jellyplay.feature.player.video.engine.TimedCue
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Pins [SubtitleCueSearch.Index]: lazy first-meaningful-query normalization,
 * exact legacy search parity (NFKD, original offsets, duplicates, blank), and
 * per-instance state across track replacement. Pure commonMain logic, so the
 * common lane per ADR-0006 rule 1.
 */
class SubtitleCueSearchIndexTest {

    @Test
    fun `Index search matches legacy search results for blank and multi-word queries`() {
        val cues = listOf(
            TimedCue(1_000_000L, 2_000_000L, "Meet me at the Café — résumé ready!"),
            TimedCue(3_000_000L, 4_000_000L, "Just coffee at the café."),
            TimedCue(1_000_000L, 2_000_000L, "Meet me at the Café — résumé ready!"),
        )
        val index = SubtitleCueSearch.Index(cues)

        listOf("", "   ", "cafe", "  cafe   RESUME ", "missing").forEach { query ->
            assertEquals(SubtitleCueSearch.search(cues, query), index.search(query))
        }
        assertTrue(SubtitleCueSearch.Index(emptyList()).search("cafe").isEmpty())
    }

    @Test
    fun `Index search preserves original offsets, duplicates and blank ordering`() {
        val cues = listOf(
            TimedCue(1_000_000L, 2_000_000L, "Café line"),
            TimedCue(3_000_000L, 4_000_000L, "Unrelated"),
            TimedCue(1_000_000L, 2_000_000L, "Café line"),
            TimedCue(5_000_000L, 6_000_000L, "CAFE line again"),
            TimedCue(7_000_000L, 8_000_000L, "Cafe\u0301 decomposed"),
        )
        val index = SubtitleCueSearch.Index(cues)

        val blank = index.search("  \t")
        assertEquals(listOf(0, 1, 2, 3, 4), blank.map { it.index })
        assertEquals(cues, blank.map { it.cue })

        val matches = index.search("cafe")
        assertEquals(listOf(0, 2, 3, 4), matches.map { it.index })
        assertEquals(cues[0], matches[0].cue)
        assertEquals(cues[2], matches[1].cue)
        assertEquals(cues[3], matches[2].cue)
        assertEquals(cues[4], matches[3].cue)
        assertEquals(listOf(1_000L, 1_000L, 5_000L, 7_000L), matches.map { it.startMs })

        assertEquals(listOf(4), index.search("CAFÉ decomposed").map { it.index })
    }

    @Test
    fun `Index defers cue normalization until the first meaningful query`() {
        var normalizationReads = 0
        fun countedCue(text: String, startMs: Long): TimedCue {
            val counted = object : CharSequence {
                override val length: Int = text.length
                override fun get(index: Int): Char = text[index]
                override fun subSequence(startIndex: Int, endIndex: Int): CharSequence =
                    text.subSequence(startIndex, endIndex)
                override fun toString(): String {
                    normalizationReads++
                    return text
                }
            }
            return TimedCue(
                startTimeUs = startMs * 1_000L,
                endTimeUs = (startMs + 1L) * 1_000L,
                text = counted,
            )
        }
        val cues = listOf(
            countedCue("Meet me at the Café", 1L),
            countedCue("Send the RESUME tomorrow", 3L),
        )
        val index = SubtitleCueSearch.Index(cues)
        assertEquals(0, normalizationReads)

        assertEquals(listOf(0, 1), index.search("   ").map { it.index })
        assertEquals(listOf(0, 1), index.search("— !?").map { it.index })
        assertEquals(0, normalizationReads)

        assertEquals(listOf(1), index.search("  resume! ").map { it.index })
        assertEquals(2, normalizationReads)

        assertEquals(listOf(0), index.search("cafe").map { it.index })
        assertEquals(2, normalizationReads)
    }

    @Test
    fun `Index instances keep normalized state sheet-local across track replacement`() {
        var oldTrackReads = 0
        var newTrackReads = 0
        fun countedCue(text: String, onRead: () -> Unit): TimedCue {
            val counted = object : CharSequence {
                override val length: Int = text.length
                override fun get(index: Int): Char = text[index]
                override fun subSequence(startIndex: Int, endIndex: Int): CharSequence =
                    text.subSequence(startIndex, endIndex)
                override fun toString(): String {
                    onRead()
                    return text
                }
            }
            return TimedCue(
                startTimeUs = 0L,
                endTimeUs = 1_000_000L,
                text = counted,
            )
        }
        val oldIndex = SubtitleCueSearch.Index(listOf(countedCue("Old café line") { oldTrackReads++ }))
        val newIndex = SubtitleCueSearch.Index(listOf(countedCue("New café line") { newTrackReads++ }))

        assertEquals(listOf(0), oldIndex.search("cafe").map { it.index })
        assertEquals(1, oldTrackReads)
        assertEquals(0, newTrackReads)

        assertEquals(listOf(0), newIndex.search("cafe").map { it.index })
        assertEquals(1, oldTrackReads)
        assertEquals(1, newTrackReads)

        assertTrue(newIndex.search("old").isEmpty())
        assertTrue(oldIndex.search("new").isEmpty())
        assertEquals(1, oldTrackReads)
        assertEquals(1, newTrackReads)
    }
}

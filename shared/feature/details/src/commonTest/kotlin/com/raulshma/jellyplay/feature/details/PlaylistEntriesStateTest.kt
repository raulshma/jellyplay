package com.raulshma.jellyplay.feature.details

import com.raulshma.jellyplay.core.model.MediaItem
import com.raulshma.jellyplay.core.model.MediaType
import com.raulshma.jellyplay.core.model.PlaylistEntry
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * Pins the playlist rows' two-writer rule ([PlaylistEntriesState.sweepEpoch]):
 * a sweep's writes land only while it is the current one, and whatever
 * supersedes a sweep — a newer sweep, an optimistic move/remove — has its
 * pages refused from then on.
 */
class PlaylistEntriesStateTest {

    private fun entry(id: String) =
        PlaylistEntry(MediaItem(id = id, name = id, mediaType = MediaType.MOVIE), playlistItemId = "pli-$id")

    @Test
    fun `an open sweep is Loading on a fresh epoch and its writes land while it is the current one`() {
        val before = PlaylistEntriesState(entries = listOf(entry("a")), phase = PlaylistEntriesPhase.Failed("boom"))
        val sweep = before.openSweep()

        assertIs<PlaylistEntriesPhase.Loading>(sweep.phase)
        assertEquals(before.sweepEpoch + 1, sweep.sweepEpoch)
        // Rows already on screen stay rendered while the sweep runs.
        assertEquals(listOf("a"), sweep.entries.map { it.item.id })

        val page = sweep.landSweep(sweep.sweepEpoch) { it.copy(entries = listOf(entry("a"), entry("b")), totalCount = 2) }
        assertEquals(listOf("a", "b"), page.entries.map { it.item.id })

        val closed = page.landSweep(sweep.sweepEpoch) { it.copy(phase = PlaylistEntriesPhase.Loaded) }
        assertEquals(PlaylistEntriesPhase.Loaded, closed.phase)
    }

    @Test
    fun `a page from a sweep an optimistic remove superseded is refused, and the removed row stays removed`() {
        val sweep = PlaylistEntriesState().openSweep()
        val afterRemove = sweep
            .landSweep(sweep.sweepEpoch) { it.copy(entries = listOf(entry("a"), entry("b")), totalCount = 2) }
            .let { it.copy(entries = it.entries.drop(1), totalCount = 1, isMutating = true).supersedeSweep() }

        // The page was requested before the remove, so it still carries the row.
        val latePage = afterRemove.landSweep(sweep.sweepEpoch) { it.copy(entries = listOf(entry("a"), entry("b")), totalCount = 2) }

        assertSame(afterRemove, latePage)
        assertEquals(listOf("b"), latePage.entries.map { it.item.id })
    }

    @Test
    fun `a superseded sweep closes nothing - Loaded and Failed are refused alike and the phase stays the superseder's`() {
        val sweep = PlaylistEntriesState().openSweep()
        val superseded = sweep.supersedeSweep()

        assertIs<PlaylistEntriesPhase.Loading>(superseded.phase)
        assertSame(superseded, superseded.landSweep(sweep.sweepEpoch) { it.copy(phase = PlaylistEntriesPhase.Loaded) })
        assertSame(superseded, superseded.landSweep(sweep.sweepEpoch) { it.copy(phase = PlaylistEntriesPhase.Failed("boom")) })
    }

    @Test
    fun `a newer sweep supersedes the one in flight`() {
        val older = PlaylistEntriesState().openSweep()
        val newer = older.openSweep()

        assertSame(newer, newer.landSweep(older.sweepEpoch) { it.copy(entries = listOf(entry("stale"))) })
        val landed = newer.landSweep(newer.sweepEpoch) { it.copy(entries = listOf(entry("fresh"))) }
        assertEquals(listOf("fresh"), landed.entries.map { it.item.id })
    }

    @Test
    fun `hasMore reads the phase, so a complete sweep holding fewer rows than the server total has nothing more coming`() {
        // The total is the server's; rows the parental rating withheld never
        // arrive. Counted against the total, this list would read unfinished
        // for good.
        val withheld = PlaylistEntriesState(entries = listOf(entry("a")), totalCount = 3, phase = PlaylistEntriesPhase.Loaded)

        assertFalse(withheld.hasMore)
        assertTrue(withheld.copy(phase = PlaylistEntriesPhase.Loading).hasMore)
        assertTrue(withheld.copy(phase = PlaylistEntriesPhase.Failed("boom")).hasMore, "a failed page leaves rows unread")
        assertFalse(PlaylistEntriesState().hasMore)
    }
}

package com.raulshma.jellyplay.feature.details

import com.raulshma.jellyplay.core.model.MediaItem
import com.raulshma.jellyplay.core.model.MediaType
import com.raulshma.jellyplay.core.model.PlaylistEntry
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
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

    @Test
    fun `completeness is earned only by a Loaded sweep with every server row`() {
        val sweep = PlaylistEntriesState().openSweep()
        val epoch = sweep.sweepEpoch
        val patched = sweep.landSweepPage(epoch, listOf(entry("a")), totalCount = 2)
        assertEquals(1, patched.snapshotRevision)
        assertFalse(patched.isCompleteSnapshot)

        val partial = patched.closeSweep(epoch, failure = null, entries = listOf(entry("a")), totalCount = 2)
        assertEquals(PlaylistEntriesPhase.Loaded, partial.phase)
        assertFalse(partial.isCompleteSnapshot)

        val resweep = partial.openSweep()
        val complete = resweep
            .landSweepPage(resweep.sweepEpoch, listOf(entry("a"), entry("b")), totalCount = 2)
            .closeSweep(resweep.sweepEpoch, failure = null, entries = listOf(entry("a"), entry("b")), totalCount = 2)
        assertEquals(PlaylistEntriesPhase.Loaded, complete.phase)
        assertTrue(complete.isCompleteSnapshot)
    }

    @Test
    fun `a refresh over complete rows keeps them editable and only changed rows bump the revision`() {
        val complete = PlaylistEntriesState(
            entries = listOf(entry("a"), entry("b")),
            totalCount = 2,
            phase = PlaylistEntriesPhase.Loaded,
            snapshotRevision = 4,
            isCompleteSnapshot = true,
        )
        val refresh = complete.openSweep()
        assertTrue(refresh.isCompleteSnapshot)
        assertEquals(complete.entries, refresh.entries)
        assertEquals(4, refresh.snapshotRevision)

        // A refresh page does not replace the complete rows while the sweep is in flight.
        assertSame(
            refresh,
            refresh.landSweepPage(refresh.sweepEpoch, listOf(entry("a")), totalCount = 3),
        )

        val same = refresh.closeSweep(
            refresh.sweepEpoch,
            failure = null,
            entries = complete.entries,
            totalCount = complete.totalCount,
        )
        assertEquals(4, same.snapshotRevision)
        assertTrue(same.isCompleteSnapshot)

        val changed = refresh.closeSweep(
            refresh.sweepEpoch,
            failure = null,
            entries = listOf(entry("a"), entry("b"), entry("c")),
            totalCount = 3,
        )
        assertEquals(5, changed.snapshotRevision)
        assertEquals(listOf("a", "b", "c"), changed.entries.map { it.item.id })
        assertTrue(changed.isCompleteSnapshot)

        val failed = refresh.closeSweep(refresh.sweepEpoch, RuntimeException("boom"), emptyList(), 0)
        assertIs<PlaylistEntriesPhase.Failed>(failed.phase)
        assertEquals(complete.entries, failed.entries)
        assertTrue(failed.isCompleteSnapshot)
    }

    @Test
    fun `patching an entry invalidates selections captured before it`() {
        val base = PlaylistEntriesState(
            entries = listOf(entry("a"), entry("b")),
            totalCount = 2,
            phase = PlaylistEntriesPhase.Loaded,
            isCompleteSnapshot = true,
        )
        val selection = base.editSelection(0)!!
        assertSame(base, base.patchEntries { it })

        val patched = base.patchEntries { rows ->
            rows.mapIndexed { index, row ->
                if (index == 0) row.copy(item = row.item.copy(name = "Renamed")) else row
            }
        }
        assertEquals(base.snapshotRevision + 1, patched.snapshotRevision)
        assertNull(patched.planMove(selection, 1))
        assertTrue(patched.planMove(patched.editSelection(0)!!, 1) != null)
    }

    @Test
    fun `edit eligibility rejects pending filtered busy and ambiguous rows`() {
        val pending = PlaylistEntriesState(entries = listOf(entry("a")), phase = PlaylistEntriesPhase.Loading)
        assertEquals(PlaylistEditBlockReason.SnapshotPending, pending.editBlock(0))

        val filtered = pending.copy(phase = PlaylistEntriesPhase.Loaded, isCompleteSnapshot = false)
        assertEquals(PlaylistEditBlockReason.FilteredSnapshot, filtered.editBlock(0))

        val complete = filtered.copy(isCompleteSnapshot = true)
        assertNull(complete.editBlock(0))
        assertEquals(PlaylistEditBlockReason.Busy, complete.copy(isMutating = true).editBlock(0))

        val missing = complete.copy(entries = listOf(entry("a").copy(playlistItemId = "  ")))
        assertEquals(PlaylistEditBlockReason.MissingToken, missing.editBlock(0))

        val shared = complete.copy(
            entries = listOf(
                entry("a").copy(playlistItemId = "t"),
                entry("b").copy(playlistItemId = "t"),
                entry("c"),
            ),
        )
        assertEquals(PlaylistEditBlockReason.SharedToken, shared.editBlock(0))
        assertEquals(PlaylistEditBlockReason.SharedToken, shared.editBlock(1))
        assertNull(shared.editBlock(2))
    }

    @Test
    fun `destination lookup resolves a unique occurrence and refuses equal duplicates`() {
        val row = entry("a")
        val distinct = listOf(
            row.copy(playlistItemId = "t1"),
            row.copy(playlistItemId = "t2"),
            entry("b"),
        )
        val state = PlaylistEntriesState(
            entries = distinct,
            totalCount = 3,
            phase = PlaylistEntriesPhase.Loaded,
            isCompleteSnapshot = true,
        )
        val selection = state.editSelection(1)!!
        assertEquals(0, listOf(distinct[1], distinct[0], distinct[2]).destinationIndexFor(selection))

        val equalDuplicates = listOf(row, row, entry("b"))
        val duplicateSelection = PlaylistEntriesState(
            entries = equalDuplicates,
            totalCount = 3,
            phase = PlaylistEntriesPhase.Loaded,
            isCompleteSnapshot = true,
        ).editSelection(0)!!
        assertNull(equalDuplicates.destinationIndexFor(duplicateSelection))
    }
}

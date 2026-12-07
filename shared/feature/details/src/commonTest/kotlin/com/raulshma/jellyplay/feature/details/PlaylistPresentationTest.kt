package com.raulshma.jellyplay.feature.details

import com.raulshma.jellyplay.core.model.MediaItem
import com.raulshma.jellyplay.core.model.MediaType
import com.raulshma.jellyplay.core.model.PlaylistEntry
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Pins the playlist detail's presentation folds: the header's count·runtime
 * stats over the swept list, and Shuffle's entry set (the Play set, permuted).
 */
class PlaylistPresentationTest {

    private fun movie(id: String, runtimeTicks: Long? = null) =
        PlaylistEntry(MediaItem(id = id, name = id, mediaType = MediaType.MOVIE, runTimeTicks = runtimeTicks), playlistItemId = "pli-$id")

    @Test
    fun `count is the server total from the first page and the runtime waits for the sweep`() {
        val sweeping = PlaylistEntriesState(entries = listOf(movie("a", 100L)), totalCount = 3, phase = PlaylistEntriesPhase.Loading)
        val stats = playlistStats(sweeping)
        assertEquals(3, stats.itemCount)
        assertNull(stats.runtimeTicks, "a runtime over a prefix would read as the playlist's")
    }

    @Test
    fun `runtime is the sum once the sweep completes and null when no entry carries one`() {
        val complete = PlaylistEntriesState(
            entries = listOf(movie("a", 100L), movie("b", 250L), movie("c")),
            totalCount = 3,
            phase = PlaylistEntriesPhase.Loaded,
        )
        assertEquals(PlaylistStats(itemCount = 3, runtimeTicks = 350L), playlistStats(complete))

        val noRuntime = PlaylistEntriesState(entries = listOf(movie("a"), movie("b")), totalCount = 2)
        assertNull(playlistStats(noRuntime).runtimeTicks)
    }

    @Test
    fun `shuffle is the Play set in a seeded permutation`() {
        val entries = (1..8).map { movie("m$it") }
        val shuffled = shuffledPlaylistPlaybackEntries(entries, isLocal = false, downloadedIds = emptySet(), random = Random(7))

        assertEquals(entries.map { it.item.id }.toSet(), shuffled.map { it.item.id }.toSet())
        assertTrue(shuffled.map { it.item.id } != entries.map { it.item.id }, "a seeded shuffle of 8 is not the identity")
        assertEquals(
            shuffledPlaylistPlaybackEntries(entries, false, emptySet(), Random(7)).map { it.item.id },
            shuffled.map { it.item.id },
            "the same seed yields the same order",
        )
    }

    @Test
    fun `shuffle on the offline copy keeps only the downloaded entries`() {
        val entries = listOf(movie("a"), movie("b"), movie("c"))
        val shuffled = shuffledPlaylistPlaybackEntries(entries, isLocal = true, downloadedIds = setOf("b", "c"), random = Random(1))
        assertEquals(setOf("b", "c"), shuffled.map { it.item.id }.toSet())
    }
}

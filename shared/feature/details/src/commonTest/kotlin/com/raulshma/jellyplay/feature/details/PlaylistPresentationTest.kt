package com.raulshma.jellyplay.feature.details

import com.raulshma.jellyplay.core.model.MediaItem
import com.raulshma.jellyplay.core.model.MediaType
import com.raulshma.jellyplay.core.model.PlaylistEntry
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Pins the playlist detail's presentation folds: the header's count·runtime
 * stats over the swept list, Shuffle's entry set (the Play set, permuted), and
 * the audio queue a dispatch starts (the tracks in the dispatch list's order).
 */
class PlaylistPresentationTest {

    private fun movie(id: String, runtimeTicks: Long? = null) =
        PlaylistEntry(MediaItem(id = id, name = id, mediaType = MediaType.MOVIE, runTimeTicks = runtimeTicks), playlistItemId = "pli-$id")

    private fun track(id: String) =
        PlaylistEntry(MediaItem(id = id, name = id, mediaType = MediaType.AUDIO), playlistItemId = "pli-$id")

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

    @Test
    fun `the audio queue is the dispatch list's tracks in its order - Shuffle's permutation is the queue`() {
        // The shuffled dispatch list: a video row between two tracks that the
        // saved order puts the other way round.
        val shuffledDispatch = listOf(track("t2"), movie("m1"), track("t1"))
        val queue = assertNotNull(playlistAudioQueue(shuffledDispatch, startIndex = 0))

        assertEquals(listOf("t2", "t1"), queue.tracks.map { it.id }, "the queue is not rebuilt from the saved order")
        assertEquals(0, queue.startIndex)

        // Starting further down counts the start's seat among the tracks only.
        val fromThird = assertNotNull(playlistAudioQueue(shuffledDispatch, startIndex = 2))
        assertEquals(listOf("t2", "t1"), fromThird.tracks.map { it.id })
        assertEquals(1, fromThird.startIndex)
    }

    @Test
    fun `no audio queue when the start entry is not a track or the list is empty`() {
        assertNull(playlistAudioQueue(listOf(track("t1"), movie("m1")), startIndex = 1), "a video start queues nothing here")
        assertNull(playlistAudioQueue(emptyList(), startIndex = 0))
    }
}

package com.raulshma.jellyplay.core.data.download

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * Pins the playlist sheet's byte estimate ([playlistEstimateBytes]): a
 * download is the original file, so a footprint is its source size — a 20 GB
 * file reads 20 GB whatever quality is picked — and nothing known is
 * "unknown", never zero.
 */
class PlaylistDownloadEstimateTest {

    @Test
    fun `a footprint is its source size - a low quality pick does not shrink a download`() {
        // The URL a download uses is `stream?static=true`: the server sends
        // the file itself, so a 480p pick moves the same 20 GB.
        val remux = PlaylistItemFootprint("a", sizeBytes = 20_000_000_000L)

        assertEquals(20_000_000_000L, playlistEstimateBytes(listOf(remux)))
    }

    @Test
    fun `the total sums what is known, skips what the server withheld, and stays null while nothing is`() {
        val footprints = listOf(
            PlaylistItemFootprint("a", sizeBytes = 1_000L),
            PlaylistItemFootprint("b", sizeBytes = null),
            PlaylistItemFootprint("c", sizeBytes = 2_000L),
        )

        assertEquals(3_000L, playlistEstimateBytes(footprints), "a lower bound: the withheld entry adds nothing")
        assertNull(playlistEstimateBytes(listOf(PlaylistItemFootprint("b", sizeBytes = null))))
        assertNull(playlistEstimateBytes(emptyList()))
    }
}

package com.raulshma.jellyplay.core.data.download

import com.raulshma.jellyplay.core.model.DownloadQuality
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * Pins the playlist sheet's byte estimate ([playlistEstimateBytes] /
 * [PlaylistItemFootprint.estimatedBytesAt]): original quality reads the
 * source size, a capped quality reads the smaller of source size and
 * cap × runtime, and nothing known is "unknown", never zero.
 */
class PlaylistDownloadEstimateTest {

    private val ticks90Min = 90L * 60 * 10_000_000L

    @Test
    fun `original quality reads the source size`() {
        val remux = PlaylistItemFootprint("a", sizeBytes = 20_000_000_000L, runTimeTicks = ticks90Min)
        assertEquals(20_000_000_000L, remux.estimatedBytesAt(DownloadQuality.ORIGINAL))
    }

    @Test
    fun `a capped quality is bounded by cap times runtime`() {
        val remux = PlaylistItemFootprint("a", sizeBytes = 20_000_000_000L, runTimeTicks = ticks90Min)
        // 8 Mbps × 90 min = 5.4 GB — under the 20 GB source.
        assertEquals(5_400_000_000L, remux.estimatedBytesAt(DownloadQuality.HIGH_1080P))
    }

    @Test
    fun `a source under the cap keeps its size`() {
        val small = PlaylistItemFootprint("a", sizeBytes = 900_000_000L, runTimeTicks = ticks90Min)
        assertEquals(900_000_000L, small.estimatedBytesAt(DownloadQuality.HIGH_1080P))
    }

    @Test
    fun `unknown size falls back to the cap bound and unknown runtime to the size`() {
        val noSize = PlaylistItemFootprint("a", sizeBytes = null, runTimeTicks = ticks90Min)
        assertEquals(2_025_000_000L, noSize.estimatedBytesAt(DownloadQuality.MEDIUM_720P))
        val noRuntime = PlaylistItemFootprint("b", sizeBytes = 3_000_000_000L, runTimeTicks = null)
        assertEquals(3_000_000_000L, noRuntime.estimatedBytesAt(DownloadQuality.LOW_480P))
        assertNull(PlaylistItemFootprint("c", sizeBytes = null, runTimeTicks = null).estimatedBytesAt(DownloadQuality.LOW_480P))
    }

    @Test
    fun `the total sums what is known and stays null while nothing is`() {
        val footprints = listOf(
            PlaylistItemFootprint("a", sizeBytes = 1_000L, runTimeTicks = ticks90Min),
            PlaylistItemFootprint("b", sizeBytes = null, runTimeTicks = null),
            PlaylistItemFootprint("c", sizeBytes = 2_000L, runTimeTicks = null),
        )
        assertEquals(3_000L, playlistEstimateBytes(footprints, DownloadQuality.ORIGINAL))
        assertNull(playlistEstimateBytes(emptyList(), DownloadQuality.ORIGINAL))
        assertNull(
            playlistEstimateBytes(
                listOf(PlaylistItemFootprint("b", sizeBytes = null, runTimeTicks = null)),
                DownloadQuality.HIGH_1080P,
            ),
        )
    }
}

package com.raulshma.jellyplay.feature.details

import com.raulshma.jellyplay.core.model.MediaItem
import com.raulshma.jellyplay.core.model.MediaType
import com.raulshma.jellyplay.core.model.PlaylistEntriesPage
import com.raulshma.jellyplay.core.model.PlaylistEntry
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame

/**
 * Pins [sweepPlaylistEntries]: pages read to the server's total, each page
 * handed up as it lands (rows render progressively), an empty page ending the
 * scan under an over-reported total, a mid-sweep failure surfacing after the
 * pages that landed, and a page the caller refuses ending the scan.
 */
class PlaylistEntriesSweepTest {

    private fun entry(id: String) =
        PlaylistEntry(MediaItem(id = id, name = id, mediaType = MediaType.MOVIE), playlistItemId = "pli-$id")

    @Test
    fun `reads every page and hands the accumulated list up per page`() = runTest {
        val pages = mapOf(
            0 to PlaylistEntriesPage(listOf(entry("a"), entry("b")), totalRecordCount = 3),
            2 to PlaylistEntriesPage(listOf(entry("c")), totalRecordCount = 3),
        )
        val reads = mutableListOf<Int>()
        val delivered = mutableListOf<List<String>>()

        val failure = sweepPlaylistEntries(
            read = { startIndex, limit ->
                reads += startIndex
                assertEquals(PLAYLIST_ITEMS_PAGE_SIZE, limit)
                Result.success(pages.getValue(startIndex))
            },
            onPage = { accumulated, total ->
                delivered += accumulated.map { it.item.id }
                assertEquals(3, total)
                true
            },
        )

        assertEquals(null, failure)
        // The second page is requested right after the entries the first carried.
        assertEquals(listOf(0, 2), reads)
        assertEquals(listOf(listOf("a", "b"), listOf("a", "b", "c")), delivered)
    }

    @Test
    fun `an empty page ends the scan under an over-reported total`() = runTest {
        var calls = 0

        val failure = sweepPlaylistEntries(
            read = { startIndex, _ ->
                calls++
                Result.success(
                    if (startIndex == 0) PlaylistEntriesPage(listOf(entry("a")), totalRecordCount = 1_000)
                    else PlaylistEntriesPage(emptyList(), totalRecordCount = 1_000),
                )
            },
            onPage = { _, _ -> true },
        )

        assertEquals(null, failure)
        assertEquals(2, calls)
    }

    @Test
    fun `a page that fails mid-sweep returns the failure after the pages that landed`() = runTest {
        val boom = IllegalStateException("connection lost")
        val delivered = mutableListOf<List<String>>()

        val failure = sweepPlaylistEntries(
            read = { startIndex, _ ->
                if (startIndex == 0) Result.success(PlaylistEntriesPage(listOf(entry("a")), totalRecordCount = 2))
                else Result.failure(boom)
            },
            onPage = { accumulated, _ ->
                delivered += accumulated.map { it.item.id }
                true
            },
        )

        assertSame(boom, failure)
        assertEquals(listOf(listOf("a")), delivered)
    }

    @Test
    fun `a page the caller refuses ends the sweep without reading further`() = runTest {
        val reads = mutableListOf<Int>()
        var landed = 0

        val failure = sweepPlaylistEntries(
            read = { startIndex, _ ->
                reads += startIndex
                Result.success(PlaylistEntriesPage(listOf(entry("a"), entry("b")), totalRecordCount = 1_000))
            },
            onPage = { _, _ -> ++landed < 2 },
        )

        // The first page lands, the second is refused: the sweep lets go of the
        // list instead of reading 500 more pages nobody will show.
        assertEquals(null, failure)
        assertEquals(listOf(0, 2), reads)
    }

    @Test
    fun `a page holding a withheld entry steps by the server count, so its tail is never read twice`() = runTest {
        // The server sent three rows and the parental rating kept one back:
        // the page carries two and says three. Stepping by the rows would ask
        // for the third row again and list it beside its first copy.
        val reads = mutableListOf<Int>()

        val failure = sweepPlaylistEntries(
            read = { startIndex, _ ->
                reads += startIndex
                Result.success(PlaylistEntriesPage(listOf(entry("a"), entry("b")), totalRecordCount = 3, serverPageCount = 3))
            },
            onPage = { _, _ -> true },
        )

        assertEquals(null, failure)
        assertEquals(listOf(0), reads)
    }

    @Test
    fun `a page whose every row is withheld does not end the sweep`() = runTest {
        val reads = mutableListOf<Int>()

        val failure = sweepPlaylistEntries(
            read = { startIndex, _ ->
                reads += startIndex
                Result.success(
                    if (startIndex == 0) {
                        PlaylistEntriesPage(emptyList(), totalRecordCount = 2, serverPageCount = 1)
                    } else {
                        PlaylistEntriesPage(listOf(entry("a")), totalRecordCount = 2, serverPageCount = 1)
                    },
                )
            },
            onPage = { _, _ -> true },
        )

        assertEquals(null, failure)
        assertEquals(listOf(0, 1), reads)
    }
}

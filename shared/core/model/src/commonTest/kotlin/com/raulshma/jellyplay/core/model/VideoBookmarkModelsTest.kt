package com.raulshma.jellyplay.core.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Wave 3.3 folds: resolution, pins, duplicates, shift, label clamp, time parse/format. */
class VideoBookmarkModelsTest {

    private fun bookmark(
        id: String,
        itemId: String,
        ticks: Long,
        label: String = "",
        tmdbId: String? = null,
        tvdbId: String? = null,
        season: Int? = null,
        episode: Int? = null,
        createdAt: Long = 0,
    ) = VideoBookmark(
        id = id,
        itemId = itemId,
        timestampTicks = ticks,
        label = label,
        tmdbId = tmdbId,
        tvdbId = tvdbId,
        seasonNumber = season,
        episodeNumber = episode,
        createdAt = createdAt,
    )

    @Test
    fun resolve_ExactFirstThenProviderFallback_Narrowed() {
        val bookmarks = listOf(
            bookmark("a", "item-1", 100, tmdbId = "111"),
            bookmark("b", "item-old", 200, tmdbId = "111", season = 1, episode = 2),
            bookmark("c", "item-old-2", 300, tmdbId = "111", season = 1, episode = 3),
            bookmark("d", "item-other", 400, tmdbId = "999"),
        )
        val resolved = resolveVideoBookmarks(
            bookmarks, itemId = "item-1", tmdbId = "111", seasonNumber = 1, episodeNumber = 2,
        )
        assertEquals(listOf("a", "b"), resolved.map { it.id })
        assertEquals(VideoBookmarkMatchKind.EXACT, resolved[0].matchKind)
        assertEquals(VideoBookmarkMatchKind.PROVIDER_FALLBACK, resolved[1].matchKind)

        // Bare coordinates: every provider row falls back.
        val bare = resolveVideoBookmarks(bookmarks, itemId = "item-new", tmdbId = "111")
        assertEquals(listOf("a", "b", "c"), bare.map { it.id })
    }

    @Test
    fun pins_ProjectExactVersusFallback() {
        val bookmarks = listOf(
            bookmark("a", "item-1", 100, tmdbId = "111"),
            bookmark("b", "item-old", 200, tmdbId = "111"),
        )
        val pins = videoBookmarkPinsFor(bookmarks, itemId = "item-1", tmdbId = "111")
        assertEquals(
            listOf(VideoBookmarkPin(100, exact = true), VideoBookmarkPin(200, exact = false)),
            pins,
        )
    }

    @Test
    fun duplicates_GroupByItemAndTicks_EarliestFirst() {
        val groups = duplicateVideoBookmarkGroups(
            listOf(
                bookmark("late", "item-1", 100, createdAt = 30),
                bookmark("early", "item-1", 100, createdAt = 10),
                bookmark("solo", "item-1", 200, createdAt = 20),
                bookmark("other-item", "item-2", 100, createdAt = 40),
            ),
        )
        assertEquals(1, groups.size)
        assertEquals(listOf("early", "late"), groups.single().map { it.id })
    }

    @Test
    fun shift_ClampsAtZero() {
        val shifted = shiftVideoBookmarks(
            listOf(bookmark("a", "i", 1_000), bookmark("b", "i", 5_000)),
            deltaTicks = -2_000,
        )
        assertEquals(listOf(0L, 3_000L), shifted.map { it.timestampTicks })
    }

    @Test
    fun labelClamp_AndTimeRoundTrip() {
        assertEquals(100, clampVideoBookmarkLabel("x".repeat(150)).length)
        assertEquals("abc", clampVideoBookmarkLabel("abc"))

        val ticks = 1_500_000_000L // 150 seconds
        assertEquals("00:02:30", formatVideoBookmarkTimestamp(ticks))
        assertEquals(ticks, parseVideoBookmarkTimestamp("00:02:30"))
        assertEquals(ticks, parseVideoBookmarkTimestamp("2:30"))
        assertEquals(ticks, parseVideoBookmarkTimestamp("150"))
        assertEquals(37_230_000_000L, parseVideoBookmarkTimestamp("1:02:03"))
        assertNull(parseVideoBookmarkTimestamp("1:99"))
        assertNull(parseVideoBookmarkTimestamp("abc"))
        assertNull(parseVideoBookmarkTimestamp("1:2:3:4"))
        assertEquals("01:02:03", formatVideoBookmarkTimestamp(37_230_000_000L))
    }

    @Test
    fun msConversion_RoundTrips() {
        assertEquals(1_500_000_000L, videoBookmarkTicksFromMs(150_000))
        assertEquals(150_000L, videoBookmarkMsFromTicks(1_500_000_000L))
        assertTrue(VideoBookmarkMatchKind.fromWireKey("provider") == VideoBookmarkMatchKind.PROVIDER_FALLBACK)
        assertTrue(VideoBookmarkMatchKind.fromWireKey("bogus") == VideoBookmarkMatchKind.EXACT)
    }
}

package com.raulshma.jellyplay.core.ui.components

import coil3.size.Size as CoilSize
import com.raulshma.jellyplay.core.model.MediaImageTags
import com.raulshma.jellyplay.core.model.MediaItem
import com.raulshma.jellyplay.core.model.MediaType
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class SharedArtworkHandoffTest {

    @AfterTest
    fun tearDown() {
        SharedArtworkHandoff.clearAll()
    }

    private fun entry(url: String = "https://x/poster.jpg") =
        SharedArtworkHandoff.Entry(url = url, decodeSize = CoilSize(360, 540))

    @Test
    fun `peek returns the tapped entry and misses unknown ids`() {
        val expected = entry()
        SharedArtworkHandoff.put("item-1", expected)

        assertSame(expected, SharedArtworkHandoff.peek("item-1"))
        assertNull(SharedArtworkHandoff.peek("item-2"))
    }

    @Test
    fun `put replaces a previous entry for the same item`() {
        SharedArtworkHandoff.put("item-1", entry("https://x/old.jpg"))
        val replacement = entry("https://x/new.jpg")

        SharedArtworkHandoff.put("item-1", replacement)

        assertSame(replacement, SharedArtworkHandoff.peek("item-1"))
        assertEquals(1, SharedArtworkHandoff.size)
    }

    @Test
    fun `blank id or url never enters the handoff`() {
        SharedArtworkHandoff.put("", entry())
        SharedArtworkHandoff.put("item-1", entry(url = ""))

        assertEquals(0, SharedArtworkHandoff.size)
        assertNull(SharedArtworkHandoff.peek("item-1"))
    }

    @Test
    fun `handoff stays bounded and evicts the eldest tap`() {
        repeat(6) { index ->
            SharedArtworkHandoff.put("item-$index", entry("https://x/$index.jpg"))
        }

        assertEquals(4, SharedArtworkHandoff.size)
        assertNull(SharedArtworkHandoff.peek("item-0"))
        assertNull(SharedArtworkHandoff.peek("item-1"))
        assertEquals("https://x/5.jpg", SharedArtworkHandoff.peek("item-5")?.url)
    }

    @Test
    fun `re-putting an item refreshes its recency`() {
        SharedArtworkHandoff.put("item-1", entry("https://x/1.jpg"))
        SharedArtworkHandoff.put("item-2", entry("https://x/2.jpg"))
        SharedArtworkHandoff.put("item-3", entry("https://x/3.jpg"))
        SharedArtworkHandoff.put("item-4", entry("https://x/4.jpg"))
        SharedArtworkHandoff.put("item-1", entry("https://x/1b.jpg"))
        SharedArtworkHandoff.put("item-5", entry("https://x/5.jpg"))

        assertEquals("https://x/1b.jpg", SharedArtworkHandoff.peek("item-1")?.url)
        assertNull(SharedArtworkHandoff.peek("item-2"))
    }

    @Test
    fun `clear drops only the named item`() {
        SharedArtworkHandoff.put("item-1", entry())
        SharedArtworkHandoff.put("item-2", entry())

        SharedArtworkHandoff.clear("item-1")

        assertNull(SharedArtworkHandoff.peek("item-1"))
        assertEquals(1, SharedArtworkHandoff.size)
    }

    @Test
    fun `the same movie in different sections only pairs with the tapped card`() {
        val item = MediaItem(id = "m1", name = "Movie", mediaType = MediaType.MOVIE)
        val first = homeArtworkKey("recent", item.id)
        val second = homeArtworkKey("next_up", item.id)
        assertNotEquals(first, second)
        var clicks = 0
        val poster = CardArtwork(item.id, first, "poster")
        poster.onClick(CoilSize(360, 540), item) { clicks++ }
        assertEquals(1, clicks)
        assertNull(SharedArtworkHandoff.peek(item.id))
        poster.onDisplayedUrlChanged("poster")
        poster.onClick(CoilSize(360, 540), item) { clicks++ }
        assertEquals(2, clicks)
        assertEquals(first, SharedArtworkHandoff.peek(item.id)?.sharedElementKey)
        val wide = CardArtwork(item.id, second, "backdrop")
        wide.onDisplayedUrlChanged("actual-fallback")
        wide.onClick(CoilSize(520, 292), item, SharedArtworkHandoff.Target.BACKDROP, matchesBackdrop = true) {
            clicks++
        }
        assertEquals(3, clicks)
        val tapped = SharedArtworkHandoff.peek(item.id)!!
        assertEquals(second, tapped.sharedElementKey)
        assertEquals("actual-fallback", tapped.url)
        assertFalse(tapped.matchesBackdrop)
        assertEquals(1, SharedArtworkHandoff.size)
        wide.onDisplayedUrlChanged(null)
        wide.onClick(CoilSize(520, 292), item, SharedArtworkHandoff.Target.BACKDROP) { clicks++ }
        assertEquals(4, clicks)
        assertNull(SharedArtworkHandoff.peek(item.id))
    }

    @Test
    fun `a tap without eligible displayed art clears the previous entry and still clicks once`() {
        val item = MediaItem(id = "m1", name = "Movie", mediaType = MediaType.MOVIE)
        SharedArtworkHandoff.put(item.id, entry("https://x/previous.jpg"))

        // Returning placeholder is registered but not yet displayed: tapping
        // must not treat the placeholder URL as ready artwork.
        val returning = CardArtwork(item.id, "poster_m1", "poster", returningUrl = "poster")
        var clicks = 0
        returning.onClick(CoilSize(360, 540), item) { clicks++ }
        assertEquals(1, clicks)
        assertNull(SharedArtworkHandoff.peek(item.id))

        // A backdrop-only thumb has no shared key: even a successful decode
        // must never reuse the previous tap.
        SharedArtworkHandoff.put(item.id, entry("https://x/previous.jpg"))
        val ineligible = CardArtwork(item.id, null, "backdrop")
        ineligible.onDisplayedUrlChanged("backdrop")
        ineligible.onClick(CoilSize(320, 180), item) { clicks++ }
        assertEquals(2, clicks)
        assertNull(SharedArtworkHandoff.peek(item.id))
    }

    @Test
    fun `wideCardHandoffUrl selects backdrop for tagged or local items and primary fallback for untagged episodes`() {
        val movieWithBackdrop = MediaItem(
            id = "m1",
            name = "Movie",
            mediaType = MediaType.MOVIE,
            imageTags = MediaImageTags(primary = "p1", backdrop = "b1"),
        )
        assertEquals(
            "https://s/Items/m1/Images/Backdrop?tag=b1",
            wideCardHandoffUrl(
                item = movieWithBackdrop,
                backdropUrl = "https://s/Items/m1/Images/Backdrop?tag=b1",
                imageUrl = "https://s/Items/m1/Images/Primary?tag=p1",
            ),
        )

        val episodeWithoutBackdrop = MediaItem(
            id = "e1",
            name = "Episode",
            mediaType = MediaType.EPISODE,
            imageTags = MediaImageTags(primary = "p2", backdrop = null),
        )
        assertEquals(
            "https://s/Items/e1/Images/Primary?tag=p2",
            wideCardHandoffUrl(
                item = episodeWithoutBackdrop,
                backdropUrl = "https://s/Items/e1/Images/Backdrop",
                imageUrl = "https://s/Items/e1/Images/Primary?tag=p2",
            ),
        )

        assertEquals(
            "/data/offline/e1/backdrop.jpg",
            wideCardHandoffUrl(
                item = episodeWithoutBackdrop,
                backdropUrl = "/data/offline/e1/backdrop.jpg",
                imageUrl = "/data/offline/e1/poster.jpg",
            ),
        )

        assertEquals(
            "/data/offline/e1/poster.jpg",
            wideCardHandoffUrl(
                item = episodeWithoutBackdrop,
                backdropUrl = "",
                imageUrl = "/data/offline/e1/poster.jpg",
            ),
        )
    }

    @Test
    fun `wideCardFallbackUrls keeps the chain only when the backdrop stays primary`() {
        // Tagged movie / offline local path: primary is still the backdrop
        // URL, so the Primary still remains the fallback (today's chain).
        assertEquals(
            listOf("https://s/Items/m1/Images/Primary?tag=p1"),
            wideCardFallbackUrls(
                backdropUrl = "https://s/Items/m1/Images/Backdrop?tag=b1",
                imageUrl = "https://s/Items/m1/Images/Primary?tag=p1",
                handoffUrl = "https://s/Items/m1/Images/Backdrop?tag=b1",
            ),
        )
        assertEquals(
            listOf("/data/offline/e1/poster.jpg"),
            wideCardFallbackUrls(
                backdropUrl = "/data/offline/e1/backdrop.jpg",
                imageUrl = "/data/offline/e1/poster.jpg",
                handoffUrl = "/data/offline/e1/backdrop.jpg",
            ),
        )

        // Untagged remote episode: the Primary still IS the primary request,
        // so the 404 backdrop URL must not ride along as a fallback hop.
        assertEquals(
            emptyList(),
            wideCardFallbackUrls(
                backdropUrl = "https://s/Items/e1/Images/Backdrop",
                imageUrl = "https://s/Items/e1/Images/Primary?tag=p2",
                handoffUrl = "https://s/Items/e1/Images/Primary?tag=p2",
            ),
        )

        // Blank image URL never enters the chain either way.
        assertEquals(
            emptyList(),
            wideCardFallbackUrls(backdropUrl = "https://s/b.jpg", imageUrl = "", handoffUrl = "https://s/b.jpg"),
        )
    }

    @Test
    fun `seerrPosterSharedElementKey normalizes media types and scopes duplicate cards`() {
        assertEquals(
            seerrPosterSharedElementKey(550, "MOVIE"),
            seerrPosterSharedElementKey(550, "movie"),
        )
        assertEquals(
            seerrPosterSharedElementKey(1399, "TV"),
            seerrPosterSharedElementKey(1399, "tv"),
        )

        val scopedRow0 = seerrPosterSharedElementKey(550, "movie", scope = "discover_0")
        val scopedRow3 = seerrPosterSharedElementKey(550, "movie", scope = "discover_3")
        assertNotEquals(scopedRow0, scopedRow3)

        val handoffKey = seerrPosterSharedElementKey(550, "movie")
        SharedArtworkHandoff.put(
            handoffKey,
            SharedArtworkHandoff.Entry(
                url = "https://image.tmdb.org/t/p/w500/p.jpg",
                decodeSize = CoilSize(360, 540),
                sharedElementKey = scopedRow3,
            ),
        )
        assertEquals(scopedRow3, SharedArtworkHandoff.peek(handoffKey)?.sharedElementKey)
    }

    @Test
    fun `wideCardMatchesDetailBackdrop is true only when card and detail backdrop show the same artwork`() {
        val movieWithBackdrop = MediaItem(
            id = "m1",
            name = "Movie",
            mediaType = MediaType.MOVIE,
            imageTags = MediaImageTags(primary = "p1", backdrop = "b1"),
        )
        assertTrue(
            wideCardMatchesDetailBackdrop(movieWithBackdrop, "https://s/Items/m1/Images/Backdrop?tag=b1"),
        )

        val movieWithoutBackdrop = MediaItem(
            id = "m2",
            name = "Movie No Backdrop",
            mediaType = MediaType.MOVIE,
            imageTags = MediaImageTags(primary = "p2", backdrop = null),
        )
        assertFalse(
            wideCardMatchesDetailBackdrop(movieWithoutBackdrop, "https://s/Items/m2/Images/Backdrop"),
        )

        val episodeWithSeries = MediaItem(
            id = "e1",
            name = "Episode",
            mediaType = MediaType.EPISODE,
            seriesId = "s1",
            imageTags = MediaImageTags(primary = "p3", backdrop = null),
        )
        assertFalse(
            wideCardMatchesDetailBackdrop(episodeWithSeries, "https://s/Items/e1/Images/Backdrop"),
        )

        // Even if an episode carries its own backdrop tag, DetailContent uses seriesId's backdrop.
        val episodeWithOwnBackdropTag = episodeWithSeries.copy(
            imageTags = MediaImageTags(primary = "p3", backdrop = "b3"),
        )
        assertFalse(
            wideCardMatchesDetailBackdrop(episodeWithOwnBackdropTag, "https://s/Items/e1/Images/Backdrop?tag=b3"),
        )

        val seasonWithSeries = MediaItem(
            id = "se1",
            name = "Season 1",
            mediaType = MediaType.SEASON,
            seriesId = "s1",
            imageTags = MediaImageTags(primary = "p4", backdrop = "b4"),
        )
        assertFalse(
            wideCardMatchesDetailBackdrop(seasonWithSeries, "https://s/Items/se1/Images/Backdrop?tag=b4"),
        )

        val standaloneEpisodeWithBackdrop = MediaItem(
            id = "e2",
            name = "Standalone Episode",
            mediaType = MediaType.EPISODE,
            seriesId = null,
            imageTags = MediaImageTags(primary = "p5", backdrop = "b5"),
        )
        assertTrue(
            wideCardMatchesDetailBackdrop(standaloneEpisodeWithBackdrop, "https://s/Items/e2/Images/Backdrop?tag=b5"),
        )

        val book = MediaItem(
            id = "b1",
            name = "Book",
            mediaType = MediaType.BOOK,
            imageTags = MediaImageTags(primary = "p6", backdrop = "b6"),
        )
        assertFalse(
            wideCardMatchesDetailBackdrop(book, "https://s/Items/b1/Images/Backdrop?tag=b6"),
        )
        assertFalse(
            wideCardMatchesDetailBackdrop(book, "/data/offline/b1/backdrop.jpg"),
        )

        // Offline local backdrop path matches DetailAssets.backdropPath directly.
        assertTrue(
            wideCardMatchesDetailBackdrop(episodeWithSeries, "/data/offline/e1/backdrop.jpg"),
        )
        assertFalse(
            wideCardMatchesDetailBackdrop(episodeWithSeries, ""),
        )
    }
}

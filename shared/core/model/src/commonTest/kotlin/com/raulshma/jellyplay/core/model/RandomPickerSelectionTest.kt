package com.raulshma.jellyplay.core.model

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The Random Picker's pure selection algebra: the movies/shows/unwatched
 * candidate filter, the both-untoggled fallback, and the no-immediate-repeat
 * pick.
 */
class RandomPickerSelectionTest {

    private fun item(id: String, type: MediaType = MediaType.MOVIE, played: Boolean = false) =
        MediaItem(id = id, name = id, mediaType = type, isPlayed = played)

    private val candidates = listOf(
        item("movie-unplayed"),
        item("movie-played", played = true),
        item("show-unplayed", MediaType.SERIES),
        item("show-played", MediaType.SERIES, played = true),
        item("episode", MediaType.EPISODE),
    )

    // ── effective media types ──────────────────────────────────────────

    @Test
    fun `both enabled by default, either alone, and both-untoggled falls back to both`() {
        assertEquals(listOf(MediaType.MOVIE, MediaType.SERIES), RandomPickerConfig().effectiveMediaTypes)
        assertEquals(
            listOf(MediaType.MOVIE),
            RandomPickerConfig(includeShows = false).effectiveMediaTypes,
        )
        assertEquals(
            listOf(MediaType.SERIES),
            RandomPickerConfig(includeMovies = false).effectiveMediaTypes,
        )
        assertEquals(
            listOf(MediaType.MOVIE, MediaType.SERIES),
            RandomPickerConfig(includeMovies = false, includeShows = false).effectiveMediaTypes,
        )
    }

    // ── candidate filtering ────────────────────────────────────────────

    @Test
    fun `default config keeps movies and shows and drops other types`() {
        val ids = RandomPickerSelection.filterCandidates(candidates, RandomPickerConfig()).map { it.id }
        assertEquals(listOf("movie-unplayed", "movie-played", "show-unplayed", "show-played"), ids)
    }

    @Test
    fun `unwatched only drops played items`() {
        val ids = RandomPickerSelection
            .filterCandidates(candidates, RandomPickerConfig(unwatchedOnly = true))
            .map { it.id }
        assertEquals(listOf("movie-unplayed", "show-unplayed"), ids)
    }

    @Test
    fun `shows only keeps unplayed shows under unwatched`() {
        val ids = RandomPickerSelection
            .filterCandidates(
                candidates,
                RandomPickerConfig(includeMovies = false, unwatchedOnly = true),
            )
            .map { it.id }
        assertEquals(listOf("show-unplayed"), ids)
    }

    // ── picking ────────────────────────────────────────────────────────

    @Test
    fun `empty candidates pick nothing`() {
        assertNull(RandomPickerSelection.pick(emptyList(), random = Random(1)))
    }

    @Test
    fun `pick always lands on a candidate`() {
        repeat(50) { seed ->
            val picked = RandomPickerSelection.pick(candidates, random = Random(seed))
            assertNotNull(picked)
            assertTrue(picked in candidates)
        }
    }

    @Test
    fun `exclude removes the item when another candidate exists`() {
        repeat(50) { seed ->
            val picked = RandomPickerSelection.pick(candidates, excludeItemId = "movie-unplayed", random = Random(seed))
            assertEquals(false, picked?.id == "movie-unplayed")
        }
    }

    @Test
    fun `exclude falls back to the single candidate rather than nothing`() {
        val only = listOf(item("solo"))
        assertEquals("solo", RandomPickerSelection.pick(only, excludeItemId = "solo", random = Random(1))?.id)
    }

    @Test
    fun `exclusion never narrows to an empty pool`() {
        val two = listOf(item("a"), item("b"))
        repeat(20) { seed ->
            assertNotNull(RandomPickerSelection.pick(two, excludeItemId = "a", random = Random(seed)))
        }
        assertFalse(RandomPickerSelection.filterCandidates(candidates, RandomPickerConfig()).isEmpty())
    }
}

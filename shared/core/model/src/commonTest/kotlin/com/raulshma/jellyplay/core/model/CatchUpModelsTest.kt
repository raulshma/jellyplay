package com.raulshma.jellyplay.core.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Wave 4.3 deck folds: candidate filtering + season picker predicates. */
class CatchUpModelsTest {

    private fun item(
        id: String,
        type: MediaType = MediaType.MOVIE,
        played: Boolean = false,
        primary: String? = "tag",
    ) = MediaItem(
        id = id,
        name = id,
        mediaType = type,
        isPlayed = played,
        imageTags = MediaImageTags(primary = primary),
    )

    @Test
    fun `candidates exclude dismissed played imageless and filtered kinds`() {
        val items = listOf(
            item("keep"),
            item("dismissed"),
            item("played", played = true),
            item("imageless", primary = null),
            item("show", type = MediaType.SERIES),
        )
        val result = catchUpDeckCandidates(
            items,
            dismissedIds = setOf("dismissed"),
            filters = CatchUpDeckFilters(),
        )
        assertEquals(listOf("keep", "show"), result.map { it.id })

        val moviesOnly = catchUpDeckCandidates(
            items,
            dismissedIds = emptySet(),
            filters = CatchUpDeckFilters(includeShows = false, unwatchedOnly = false),
        )
        assertEquals(listOf("keep", "dismissed", "played"), moviesOnly.map { it.id })
    }

    @Test
    fun `season picker needs a series with two regular seasons`() {
        val series = item("s", type = MediaType.SERIES)
        assertTrue(!catchUpNeedsSeasonPicker(series, 1))
        assertTrue(catchUpNeedsSeasonPicker(series, 2))
        assertTrue(!catchUpNeedsSeasonPicker(item("m"), 5))
        assertEquals(listOf(1, 2, 3), catchUpSeasonSelection(3))
        assertEquals(emptyList(), catchUpSeasonSelection(0))
    }

    @Test
    fun `action wire keys round trip leniently`() {
        assertEquals(CatchUpAction.WATCHED, CatchUpAction.fromWireKey("Watched"))
        assertEquals(CatchUpAction.DISMISSED, CatchUpAction.fromWireKey(" dismissed "))
        assertNull(CatchUpAction.fromWireKey("bogus"))
        assertNull(CatchUpAction.fromWireKey(null))
    }
}

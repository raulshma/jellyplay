package com.raulshma.jellyplay.core.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Wave 3.2 folds: scope sets, series inheritance, list filtering, wire round-trips. */
class HiddenContentModelsTest {

    private val snapshot = HiddenContentSnapshot(
        entries = listOf(
            HiddenContentEntry("series-1", HiddenTargetType.SERIES, HiddenScope.GLOBAL),
            HiddenContentEntry("movie-2", HiddenTargetType.MOVIE, HiddenScope.NEXT_UP),
            HiddenContentEntry("person-1", HiddenTargetType.PERSON, HiddenScope.GLOBAL),
            HiddenContentEntry("ep-9", HiddenTargetType.EPISODE, HiddenScope.CONTINUE_WATCHING, seriesId = "series-9"),
        ),
    )

    @Test
    fun scopeSets_GlobalPlusSurfaceOnly() {
        val nextUp = snapshot.hiddenItemIds(HiddenScope.NEXT_UP)
        assertTrue("series-1" in nextUp)
        assertTrue("movie-2" in nextUp)
        assertFalse("ep-9" in nextUp)
        assertFalse("person-1" in nextUp)

        val cw = snapshot.hiddenItemIds(HiddenScope.CONTINUE_WATCHING)
        assertTrue("ep-9" in cw)
        assertFalse("movie-2" in cw)

        assertEquals(setOf("person-1"), snapshot.hiddenPersonIds(HiddenScope.GLOBAL))
        assertTrue("series-1" in snapshot.hiddenSeriesIds(HiddenScope.GLOBAL))
        assertTrue("series-9" in snapshot.hiddenSeriesIds(HiddenScope.CONTINUE_WATCHING))
    }

    @Test
    fun isHidden_SeriesInheritance() {
        assertTrue(snapshot.isHidden(itemId = "ep-1", seriesId = "series-1"))
        assertTrue(snapshot.isHidden(itemId = "ep-9", seriesId = "series-9", scope = HiddenScope.CONTINUE_WATCHING))
        // The CW-scoped episode row does not hide on the global surface by series alone.
        assertFalse(snapshot.isHidden(itemId = "ep-10", seriesId = "series-9"))
        assertFalse(snapshot.isHidden(itemId = "other"))
        assertFalse(snapshot.isHidden(itemId = null))
        assertTrue(snapshot.isPersonHidden("person-1"))
        assertFalse(snapshot.isPersonHidden("person-2"))
    }

    @Test
    fun filterHidden_DropsItemsAndSeriesChildren() {
        val items = listOf(
            MediaItem(id = "keep-1", name = "Keep", mediaType = MediaType.MOVIE),
            MediaItem(id = "movie-2", name = "Scoped", mediaType = MediaType.MOVIE),
            MediaItem(id = "ep-1", name = "Child", mediaType = MediaType.EPISODE, seriesId = "series-1"),
            MediaItem(id = "series-1", name = "Show", mediaType = MediaType.SERIES),
        )
        assertEquals(
            listOf("keep-1", "movie-2"),
            items.filterHidden(snapshot, HiddenScope.GLOBAL).map { it.id },
        )
        assertEquals(
            listOf("keep-1"),
            items.filterHidden(snapshot, HiddenScope.NEXT_UP).map { it.id },
        )
        assertEquals(items, items.filterHidden(HiddenContentSnapshot(), HiddenScope.GLOBAL))
    }

    @Test
    fun wireKeysAndTargetFold() {
        assertEquals(HiddenScope.CONTINUE_WATCHING, HiddenScope.fromWireKey("continuewatching"))
        assertEquals(HiddenTargetType.PERSON, HiddenTargetType.fromWireKey("Person"))
        assertNull(HiddenScope.fromWireKey("bogus"))
        assertEquals(HiddenTargetType.MOVIE, hiddenTargetTypeFor(MediaType.MOVIE))
        assertEquals(HiddenTargetType.EPISODE, hiddenTargetTypeFor(MediaType.EPISODE))
        assertEquals(HiddenTargetType.LIBRARY, hiddenTargetTypeFor(MediaType.FOLDER))
        assertNull(hiddenTargetTypeFor(MediaType.AUDIO))
    }
}

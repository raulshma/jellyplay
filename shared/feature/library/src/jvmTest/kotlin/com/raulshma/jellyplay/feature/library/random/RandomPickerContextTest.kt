package com.raulshma.jellyplay.feature.library.random

import com.raulshma.jellyplay.core.model.RandomPickerContainerKind
import com.raulshma.jellyplay.core.ui.navigation.Route
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * Pins route → active-container extraction for [RandomPickerSheetHost]:
 * collections match directly from [Route.CollectionDetail], while playlists
 * (which open on [Route.MediaDetail]) pass their item id for container lookup.
 */
class RandomPickerContextTest {

    @Test
    fun `collection detail route yields collection active context`() {
        val ref = randomPickerActiveContext(Route.CollectionDetail("col-7"))
        assertEquals("col-7", ref?.id)
        assertEquals(RandomPickerContainerKind.COLLECTION, ref?.kind)
        assertNull(randomPickerActiveItemId(Route.CollectionDetail("col-7")))
    }

    @Test
    fun `media detail route yields active item id for playlist resolution`() {
        val route = Route.MediaDetail("pl-11")
        assertNull(randomPickerActiveContext(route))
        assertEquals("pl-11", randomPickerActiveItemId(route))
    }

    @Test
    fun `other routes yield neither context nor item id`() {
        assertNull(randomPickerActiveContext(Route.Home))
        assertNull(randomPickerActiveItemId(Route.Home))
        assertNull(randomPickerActiveContext(null))
        assertNull(randomPickerActiveItemId(null))
    }
}

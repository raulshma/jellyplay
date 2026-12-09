package com.raulshma.jellyplay.core.model

import kotlin.test.Test
import kotlin.test.assertEquals

/** Wave 4.3 leaving-soon ordering fold. */
class LeavingSoonModelsTest {

    @Test
    fun `entries sort soonest first then by title`() {
        val entries = listOf(
            LeavingSoonEntry("tmdb:2", title = "Beta", leavesAtMs = 200),
            LeavingSoonEntry("tmdb:1", title = "alpha", leavesAtMs = 100),
            LeavingSoonEntry("tmdb:3", title = "Alpha", leavesAtMs = 100),
        )
        assertEquals(
            listOf("tmdb:1", "tmdb:3", "tmdb:2"),
            entries.sortedForLeavingSoon().map { it.itemKey },
        )
    }
}

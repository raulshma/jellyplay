package com.raulshma.jellyplay.feature.settings

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class AppLogFilterTest {
    private val lines = listOf(
        "2026-12-25T16:00:00.000Z I/App: Started",
        "2026-12-25T16:00:01.000Z W/HomeSections: Partial failure",
        "2026-12-25T16:00:02.000Z E/HomeRefresher: Boom",
        "\tat com.raulshma.jellyplay.HomeRefresher.refresh(HomeRefresher.kt:476)",
    )

    @Test
    fun filterKeepsStackTraceContinuationUnderMatchingError() {
        val warnPlus = filterAppLogLines(lines, AppLogFilter.WARN_PLUS, "")
        assertEquals(3, warnPlus.size)
        assertTrue(warnPlus[0].contains("W/HomeSections"))
        assertTrue(warnPlus[1].contains("E/HomeRefresher"))
        assertTrue(warnPlus[2].contains("at com.raulshma.jellyplay"))

        val errors = filterAppLogLines(lines, AppLogFilter.ERROR, "")
        assertEquals(2, errors.size)
        assertTrue(errors[0].contains("E/HomeRefresher"))
        assertTrue(errors[1].contains("at com.raulshma.jellyplay"))

        val searched = filterAppLogLines(lines, AppLogFilter.ALL, "partial")
        assertEquals(1, searched.size)
        assertTrue(searched[0].contains("Partial failure"))
    }
}

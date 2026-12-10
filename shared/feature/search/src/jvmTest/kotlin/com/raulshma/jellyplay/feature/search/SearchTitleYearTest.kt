package com.raulshma.jellyplay.feature.search

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class SearchTitleYearTest {

    @Test
    fun `a Title (YYYY) query strips the year suffix and carries the filter`() {
        assertEquals(
            ParsedTitleQuery(text = "Dune", year = 2021),
            parseSeerrTitleYear("Dune (2021)"),
        )
    }

    @Test
    fun `inner padding and trailing space still parse`() {
        assertEquals(
            ParsedTitleQuery(text = "Dune Part Two", year = 2024),
            parseSeerrTitleYear("Dune Part Two ( 2024 ) "),
        )
    }

    @Test
    fun `a plain query passes through untouched`() {
        assertEquals(ParsedTitleQuery(text = "Dune", year = null), parseSeerrTitleYear("Dune"))
        assertEquals(ParsedTitleQuery(text = "", year = null), parseSeerrTitleYear(""))
    }

    @Test
    fun `a bare year is a literal query, not a filter`() {
        assertEquals(ParsedTitleQuery(text = "(2021)", year = null), parseSeerrTitleYear("(2021)"))
    }

    @Test
    fun `a year that is not four digits stays literal`() {
        assertEquals(
            ParsedTitleQuery(text = "Movie (21)", year = null),
            parseSeerrTitleYear("Movie (21)"),
        )
        assertEquals(
            ParsedTitleQuery(text = "Movie (20211)", year = null),
            parseSeerrTitleYear("Movie (20211)"),
        )
    }

    @Test
    fun `parentheses inside the title survive when the suffix is the year`() {
        val parsed = parseSeerrTitleYear("Movie (Director's Cut) (2020)")
        assertEquals("Movie (Director's Cut)", parsed.text)
        assertEquals(2020, parsed.year)
    }

    @Test
    fun `a non-year parenthesized suffix stays literal`() {
        assertEquals(
            ParsedTitleQuery(text = "Movie (2021 reel)", year = null),
            parseSeerrTitleYear("Movie (2021 reel)"),
        )
        assertNull(parseSeerrTitleYear("Movie (2021 reel)").year)
    }
}

package com.raulshma.jellyplay.core.model.seerr

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Pins the discover hub's client-side decisions (Wave 2.2): the
 * without-exclusions read what a title says of itself, the keep-by-filters
 * pass over loaded titles (undated = outside every period, missing values
 * under every minimum), crew-role filtering + ordering, the person-feed
 * sort vocabulary, and the saved-filter write algebra with its cap.
 */
class SeerrDiscoverDecisionsTest {

    private fun item(
        id: Int,
        genres: List<Int> = listOf(35),
        language: String? = "en",
        date: String? = "2001-05-01",
        voteAverage: Float? = 8f,
        voteCount: Int? = 500,
    ) = SeerrSearchItem(
        id = id,
        mediaType = "movie",
        title = "Title $id",
        genreIds = genres,
        originalLanguage = language,
        releaseDate = date,
        voteAverage = voteAverage,
        voteCount = voteCount,
    )

    // ── keep / exclusions ────────────────────────────────────────────────────

    @Test
    fun `without genres drops any title carrying one`() {
        val params = SeerrDiscoverParams(withoutGenreIds = listOf(27))
        assertFalse(seerrDiscoverKeep(item(1, genres = listOf(35, 27)), params))
        assertTrue(seerrDiscoverKeep(item(2, genres = listOf(35)), params))
        assertTrue(seerrDiscoverKeep(item(3, genres = emptyList()), params))
    }

    @Test
    fun `without languages drops matches but keeps unknown-language titles`() {
        val params = SeerrDiscoverParams(withoutOriginalLanguages = listOf("ja"))
        assertFalse(seerrDiscoverKeep(item(1, language = "ja"), params))
        assertTrue(seerrDiscoverKeep(item(2, language = "en"), params))
        assertTrue(seerrDiscoverKeep(item(3, language = null), params))
    }

    @Test
    fun `kept is the identity when nothing is excluded`() {
        val items = listOf(item(1), item(2))
        assertEquals(items, items.seerrDiscoverKept(SeerrDiscoverParams()))
    }

    // ── keep-by-filters ──────────────────────────────────────────────────────

    @Test
    fun `year window folds to Jan 1 Dec 31 and undated is outside`() {
        val params = SeerrDiscoverParams(yearFrom = 2000, yearTo = 2002)
        assertTrue(seerrDiscoverItemMatches(item(1, date = "2000-01-01"), params))
        assertTrue(seerrDiscoverItemMatches(item(2, date = "2002-12-31"), params))
        assertFalse(seerrDiscoverItemMatches(item(3, date = "1999-12-31"), params))
        assertFalse(seerrDiscoverItemMatches(item(4, date = "2003-01-01"), params))
        assertFalse(seerrDiscoverItemMatches(item(5, date = null), params))
    }

    @Test
    fun `score and vote bounds read missing values as zero`() {
        val params = SeerrDiscoverParams(minVoteAverage = 7f, minVoteCount = 100)
        assertTrue(seerrDiscoverItemMatches(item(1), params))
        assertFalse(seerrDiscoverItemMatches(item(2, voteAverage = null), params))
        assertFalse(seerrDiscoverItemMatches(item(3, voteCount = null), params))
        assertFalse(seerrDiscoverItemMatches(item(4, voteAverage = 6.9f), params))
    }

    @Test
    fun `maxima cap from above`() {
        val params = SeerrDiscoverParams(maxVoteAverage = 9f, maxVoteCount = 400)
        assertFalse(seerrDiscoverItemMatches(item(1, voteAverage = 9.5f), params))
        assertFalse(seerrDiscoverItemMatches(item(2, voteCount = 401), params))
        assertTrue(seerrDiscoverItemMatches(item(3, voteAverage = 9f, voteCount = 400), params))
    }

    @Test
    fun `genres are all-of and language inclusion needs a known match`() {
        val params = SeerrDiscoverParams(genreIds = listOf(35, 18), originalLanguages = listOf("fr"))
        assertFalse(seerrDiscoverItemMatches(item(1), params))
        assertTrue(
            seerrDiscoverItemMatches(
                item(2, genres = listOf(35, 18, 27), language = "fr"),
                params,
            ),
        )
        assertFalse(
            seerrDiscoverItemMatches(item(3, genres = listOf(35, 18), language = null), params),
        )
    }

    @Test
    fun `hasActiveFilters sees every dimension`() {
        assertFalse(SeerrDiscoverParams().hasActiveFilters())
        assertTrue(SeerrDiscoverParams(withoutGenreIds = listOf(1)).hasActiveFilters())
        assertTrue(SeerrDiscoverParams(maxVoteAverage = 8f).hasActiveFilters())
        assertTrue(SeerrDiscoverParams(certifications = listOf("PG")).hasActiveFilters())
        assertTrue(SeerrDiscoverParams(keywordRefs = listOf(SeerrKeywordRef(1, "x"))).hasActiveFilters())
        assertTrue(SeerrDiscoverParams(crewRoles = listOf(SEERR_CAST_ROLE)).hasActiveFilters())
        assertFalse(SeerrDiscoverParams(sortBy = "popularity.desc").hasActiveFilters())
    }

    // ── person credits ───────────────────────────────────────────────────────

    private fun credit(
        id: Int,
        cast: Boolean = true,
        department: String? = null,
        date: String? = "2010-01-01",
        genres: List<Int> = listOf(35),
    ) = SeerrPersonCredit(
        item = item(id, genres = genres, date = date),
        isCast = cast,
        character = if (cast) "Hero" else null,
        department = department,
    )

    @Test
    fun `crew roles filter cast against departments`() {
        val cast = credit(1)
        val directing = credit(2, cast = false, department = "Directing")
        val writing = credit(3, cast = false, department = "Writing")
        val credits = listOf(cast, directing, writing)
        assertEquals(
            listOf(cast),
            credits.seerrPersonCreditsKept(SeerrDiscoverParams(crewRoles = listOf(SEERR_CAST_ROLE))),
        )
        assertEquals(
            listOf(directing, writing),
            credits.seerrPersonCreditsKept(
                SeerrDiscoverParams(crewRoles = listOf("Directing", "Writing")),
            ),
        )
        assertEquals(3, credits.seerrPersonCreditsKept(SeerrDiscoverParams()).size)
    }

    @Test
    fun `person keep applies the shared item pass under the role gate`() {
        val params = SeerrDiscoverParams(genreIds = listOf(18), yearFrom = 2000)
        assertFalse(seerrPersonCreditKeep(credit(1), params))
        assertTrue(seerrPersonCreditKeep(credit(2, genres = listOf(18, 35)), params))
    }

    @Test
    fun `crew roles of orders cast first then departments by count with Crew last`() {
        val credits = listOf(
            credit(1),
            credit(2, cast = false, department = "Writing"),
            credit(3, cast = false, department = "Directing"),
            credit(4, cast = false, department = "Directing"),
            credit(5, cast = false, department = "Crew"),
            credit(6, cast = false, department = "Crew"),
            credit(7, cast = false, department = "Crew"),
        )
        assertEquals(
            listOf(SEERR_CAST_ROLE, "Directing", "Writing", "Crew"),
            seerrCrewRolesOf(credits),
        )
        assertEquals(emptyList(), seerrCrewRolesOf(emptyList()))
        assertEquals(
            listOf("Directing"),
            seerrCrewRolesOf(listOf(credit(1, cast = false, department = "Directing"))),
        )
    }

    @Test
    fun `person sort vocabulary orders by score votes and date`() {
        val a = credit(1, date = "2001-01-01").copy(
            item = item(1, date = "2001-01-01", voteAverage = 5f, voteCount = 10),
        )
        val b = credit(2, date = "2005-01-01").copy(
            item = item(2, date = "2005-01-01", voteAverage = 9f, voteCount = 900),
        )
        val credits = listOf(a, b)
        assertEquals(listOf(b, a), credits.seerrPersonCreditsSorted("vote_average.desc"))
        assertEquals(listOf(a, b), credits.seerrPersonCreditsSorted("vote_average.asc"))
        assertEquals(listOf(b, a), credits.seerrPersonCreditsSorted("vote_count.desc"))
        assertEquals(listOf(b, a), credits.seerrPersonCreditsSorted("release_date.desc"))
        assertEquals(listOf(a, b), credits.seerrPersonCreditsSorted("first_air_date.asc"))
        assertEquals(credits, credits.seerrPersonCreditsSorted(null))
        assertEquals(credits, credits.seerrPersonCreditsSorted("popularity.desc"))
    }

    // ── saved-filter algebra ─────────────────────────────────────────────────

    private fun saved(id: String) = SeerrSavedFilter(id = id, name = id, mediaType = "movie")

    @Test
    fun `save appends replaces in place and deletes by id`() {
        val one = emptyList<SeerrSavedFilter>().withSavedFilter(saved("a"))
        assertEquals(listOf("a"), one?.map { it.id })
        val replaced = one?.withSavedFilter(saved("a").copy(name = "renamed"))
        assertEquals(listOf("renamed"), replaced?.map { it.name })
        val two = replaced?.withSavedFilter(saved("b"))
        assertEquals(listOf("renamed", "b"), two?.map { it.name })
        assertEquals(listOf("b"), two?.withoutSavedFilter("a")?.map { it.name })
        assertEquals(two, two?.withoutSavedFilter("missing"))
    }

    @Test
    fun `save refuses the 31st profile but still replaces at cap`() {
        var list = emptyList<SeerrSavedFilter>()
        repeat(SEERR_SAVED_FILTERS_MAX) { i ->
            list = list.withSavedFilter(saved("f$i")) ?: error("cap hit early at $i")
        }
        assertEquals(SEERR_SAVED_FILTERS_MAX, list.size)
        assertNull(list.withSavedFilter(saved("overflow")))
        val replaced = list.withSavedFilter(saved("f0").copy(name = "still fine"))
        assertEquals("still fine", replaced?.first()?.name)
    }
}

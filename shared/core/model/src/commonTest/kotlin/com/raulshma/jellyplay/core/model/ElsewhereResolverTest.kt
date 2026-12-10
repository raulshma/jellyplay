package com.raulshma.jellyplay.core.model

import com.raulshma.jellyplay.core.model.seerr.SeerrWatchProvider
import com.raulshma.jellyplay.core.model.seerr.SeerrWatchProviderRegion
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Elsewhere's pure resolution: the provider allowlist / ignore-regex filter,
 * the contiguous per-season grouping, and the region normalization behind the
 * library Movie/Series/Season detail section.
 */
class ElsewhereResolverTest {

    private fun provider(id: Int, name: String, priority: Int = 0) =
        SeerrWatchProvider(displayPriority = priority, id = id, name = name)

    private val netflix = provider(8, "Netflix", priority = 1)
    private val hbo = provider(384, "Max", priority = 2)
    private val disney = provider(337, "Disney Plus", priority = 3)
    private val ads = provider(1, "With Ads", priority = 0)

    private fun region(vararg streaming: SeerrWatchProvider, link: String? = "https://tv.apple.com/xyz") =
        SeerrWatchProviderRegion(link = link, streaming = streaming.toList())

    // ── filterProviders ────────────────────────────────────────────────

    @Test
    fun `filters sort by display priority, drop blanks and duplicate ids`() {
        val filtered = ElsewhereResolver.filterProviders(
            listOf(disney, netflix, SeerrWatchProvider(id = 8, name = "Netflix dup", displayPriority = 99), SeerrWatchProvider(id = 9, name = "  ")),
        )
        assertEquals(listOf(netflix, disney), filtered)
    }

    @Test
    fun `allowlist matches trimmed case-insensitive names and hides everything else`() {
        val filtered = ElsewhereResolver.filterProviders(
            listOf(netflix, hbo, disney),
            defaultProviders = listOf("  max ", "NETFLIX"),
        )
        assertEquals(listOf(netflix, hbo), filtered)
    }

    @Test
    fun `ignore regex drops matching providers and an invalid pattern is ignored`() {
        val filtered = ElsewhereResolver.filterProviders(listOf(netflix, ads, hbo), ignoreProvidersRegex = "with ads")
        assertEquals(listOf(ads, netflix, hbo).filterNot { it.id == 1 }, filtered)

        // A broken pattern must never crash the detail page: nothing is dropped.
        assertEquals(
            listOf(ads, netflix, hbo),
            ElsewhereResolver.filterProviders(listOf(netflix, ads, hbo), ignoreProvidersRegex = "([unclosed"),
        )
    }

    @Test
    fun `allowlist and ignore regex compose`() {
        val filtered = ElsewhereResolver.filterProviders(
            listOf(netflix, hbo, ads),
            defaultProviders = listOf("Netflix", "Max", "With Ads"),
            ignoreProvidersRegex = "^max$",
        )
        assertEquals(listOf(ads, netflix), filtered)
    }

    // ── groupSeasonProviders ───────────────────────────────────────────

    @Test
    fun `contiguous seasons with identical provider sets merge and split on change or gap`() {
        val seasons = mapOf(
            1 to mapOf("US" to region(netflix)),
            2 to mapOf("US" to region(netflix)),
            3 to mapOf("US" to region(netflix)),
            4 to mapOf("US" to region(netflix, hbo)),
            5 to mapOf("US" to region(netflix, hbo)),
            // 6 has no US availability at all — a gap.
            7 to mapOf("US" to region(netflix)),
            8 to mapOf("US" to region(disney, hbo)),
        )

        val groups = ElsewhereResolver.groupSeasonProviders(seasons, regionCode = "US")

        assertEquals(listOf(listOf(1, 2, 3), listOf(4, 5), listOf(7), listOf(8)), groups.map { it.seasonNumbers })
        assertEquals(listOf(netflix, hbo), groups[1].providers)
        assertEquals(listOf(hbo, disney), groups[3].providers)
        assertEquals("S1–3", groups[0].rangeLabel)
        assertEquals("S7", groups[2].rangeLabel)
        assertEquals("https://tv.apple.com/xyz", groups[0].link)
    }

    @Test
    fun `seasons without a match after filtering are skipped and specials are excluded`() {
        val seasons = mapOf(
            0 to mapOf("US" to region(netflix)),
            1 to mapOf("US" to region(ads)),
            2 to mapOf("US" to region(netflix)),
            3 to mapOf("GB" to region(netflix)),
        )

        val groups = ElsewhereResolver.groupSeasonProviders(
            seasons,
            regionCode = "US",
            ignoreProvidersRegex = "with ads",
        )

        assertEquals(listOf(listOf(2)), groups.map { it.seasonNumbers })
    }

    @Test
    fun `the region code input is trimmed and uppercased before the map lookup`() {
        // Region-map keys arrive uppercased (the TMDB parser normalizes them);
        // only the requested code needs normalizing.
        val seasons = mapOf(1 to mapOf("US" to region(netflix)))
        assertEquals(1, ElsewhereResolver.groupSeasonProviders(seasons, regionCode = " us ").size)
        assertTrue(ElsewhereResolver.groupSeasonProviders(emptyMap(), regionCode = "US").isEmpty())
    }

    // ── resolve ────────────────────────────────────────────────────────

    @Test
    fun `resolve reads the region entry, applies the config filters and exposes sorted region codes`() {
        val allRegions = mapOf(
            "DE" to region(disney, link = "https://de"),
            "US" to region(netflix, ads, link = "https://us"),
        )

        val availability = ElsewhereResolver.resolve(
            regionCode = "us",
            allRegions = allRegions,
            config = ElsewhereConfig(ignoreProvidersRegex = "with ads"),
        )

        assertEquals("US", availability.activeRegion)
        assertEquals("https://us", availability.link)
        assertEquals(listOf(netflix), availability.providers)
        assertEquals(listOf("DE", "US"), availability.availableRegionCodes)
        assertTrue(availability.seasonGroups.isEmpty())
    }

    @Test
    fun `a blank region falls back to US and an unknown region resolves empty`() {
        val allRegions = mapOf("US" to region(netflix))

        assertEquals("US", ElsewhereResolver.resolve("   ", allRegions).activeRegion)
        val unknown = ElsewhereResolver.resolve("ZZ", allRegions)
        assertEquals("ZZ", unknown.activeRegion)
        assertNull(unknown.link)
        assertTrue(unknown.providers.isEmpty())
    }

    // ── release dates ──────────────────────────────────────────────────

    @Test
    fun `release dates report whether any type is present`() {
        assertFalse(TmdbReleaseDates().hasAny)
        assertFalse(TmdbReleaseDates(cinemaDate = " ", digitalDate = "").hasAny)
        assertTrue(TmdbReleaseDates(physicalDate = "2024-01-02").hasAny)
    }
}

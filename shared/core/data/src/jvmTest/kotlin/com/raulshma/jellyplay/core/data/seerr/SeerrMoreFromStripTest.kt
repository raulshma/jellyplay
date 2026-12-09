package com.raulshma.jellyplay.core.data.seerr

import com.raulshma.jellyplay.core.data.repository.SeerrCategorizedDiscover
import com.raulshma.jellyplay.core.data.repository.SeerrRequestSupport
import com.raulshma.jellyplay.core.model.TmdbNamedRef
import com.raulshma.jellyplay.core.model.seerr.SEERR_PERSON_CATEGORY
import com.raulshma.jellyplay.core.model.seerr.SeerrCollectionDetails
import com.raulshma.jellyplay.core.model.seerr.SeerrDiscoverCategory
import com.raulshma.jellyplay.core.model.seerr.SeerrKeywordRef
import com.raulshma.jellyplay.core.model.seerr.SeerrMediaInfo
import com.raulshma.jellyplay.core.model.seerr.SeerrMediaStatus
import com.raulshma.jellyplay.core.model.seerr.SeerrMoreFromFeed
import com.raulshma.jellyplay.core.model.seerr.SeerrMoreFromRowKind
import com.raulshma.jellyplay.core.model.seerr.SeerrMoreFromState
import com.raulshma.jellyplay.core.model.seerr.SeerrPersonCredit
import com.raulshma.jellyplay.core.model.seerr.SeerrSearchItem
import com.raulshma.jellyplay.core.network.api.TmdbApiClient
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * Pins the "More from…" strip holder (Wave 2.2): genre rows resolve per-kind
 * genre ids by name, studio falls back company→network, tag resolves its
 * keyword, person dedupes its credits, collection shows only missing parts —
 * and every degradation lands Hidden (never an error state).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SeerrMoreFromStripTest {

    private val discover: SeerrCategorizedDiscover = mockk(relaxed = true)
    private val support: SeerrRequestSupport = mockk(relaxed = true)
    private val tmdb: TmdbApiClient = mockk(relaxed = true)

    private fun TestScope.holder() = SeerrMoreFromStrip(this, discover, support, tmdb)

    private fun item(id: Int, mediaType: String = "movie", status: SeerrMediaStatus? = null) =
        SeerrSearchItem(
            id = id,
            mediaType = mediaType,
            title = "Title $id",
            mediaInfo = status?.let { SeerrMediaInfo(id = id, status = it) },
        )

    private fun TestScope.readyOf(holder: SeerrMoreFromStrip): SeerrMoreFromState.Ready {
        advanceUntilIdle()
        return holder.state.value as? SeerrMoreFromState.Ready
            ?: error("strip did not resolve to Ready: ${holder.state.value}")
    }

    @Test
    fun `genre feed resolves both kinds by name and presets the movie leg`() = runTest {
        coEvery { discover.discoverByCategory("movie", SeerrDiscoverCategory.GENRE, 35, 1) } returns
            Result.success(listOf(item(1)))
        coEvery { discover.discoverByCategory("tv", SeerrDiscoverCategory.GENRE, 35, 1) } returns
            Result.success(listOf(item(2, "tv")))

        val holder = holder()
        holder.bind(SeerrMoreFromFeed.Genre("Comedy"))
        val ready = readyOf(holder)

        assertEquals(listOf(SeerrMoreFromRowKind.MOVIES, SeerrMoreFromRowKind.TV), ready.rows.map { it.kind })
        assertEquals(SeerrDiscoverCategory.GENRE.wire, ready.seeAllCategory)
        assertEquals(35, ready.seeAllCategoryId)
        assertEquals("movie", ready.seeAllMediaType)
        assertEquals("Comedy", ready.seeAllTitle)
    }

    @Test
    fun `unknown genre name hides without any read`() = runTest {
        val holder = holder()
        holder.bind(SeerrMoreFromFeed.Genre("Not A Genre"))
        advanceUntilIdle()
        assertEquals(SeerrMoreFromState.Hidden, holder.state.value)
        coVerify(exactly = 0) { discover.discoverByCategory(any(), any(), any(), any()) }
    }

    @Test
    fun `studio feed prefers the company match over the network fallback`() = runTest {
        coEvery { tmdb.searchCompanies("pixar") } returns
            Result.success(listOf(TmdbNamedRef(3, "Pixar"), TmdbNamedRef(9, "Pixar Canada")))
        coEvery { discover.discoverByCategory("movie", SeerrDiscoverCategory.STUDIO, 3, 1) } returns
            Result.success(listOf(item(1)))
        coEvery { discover.discoverByCategory("tv", SeerrDiscoverCategory.STUDIO, 3, 1) } returns
            Result.success(emptyList())

        val holder = holder()
        holder.bind(SeerrMoreFromFeed.Studio("pixar"))
        val ready = readyOf(holder)

        assertEquals(listOf(SeerrMoreFromRowKind.MOVIES), ready.rows.map { it.kind })
        assertEquals(SeerrDiscoverCategory.STUDIO.wire, ready.seeAllCategory)
        assertEquals(3, ready.seeAllCategoryId)
        coVerify(exactly = 0) { tmdb.searchNetworks(any()) }
    }

    @Test
    fun `studio feed falls back to the network leg when no company matches`() = runTest {
        coEvery { tmdb.searchCompanies("HBO") } returns Result.success(emptyList())
        coEvery { tmdb.searchNetworks("HBO") } returns Result.success(listOf(TmdbNamedRef(49, "HBO")))
        coEvery { discover.discoverByCategory("tv", SeerrDiscoverCategory.NETWORK, 49, 1) } returns
            Result.success(listOf(item(5, "tv")))

        val holder = holder()
        holder.bind(SeerrMoreFromFeed.Studio("HBO"))
        val ready = readyOf(holder)

        assertEquals(listOf(SeerrMoreFromRowKind.TV), ready.rows.map { it.kind })
        assertEquals(SeerrDiscoverCategory.NETWORK.wire, ready.seeAllCategory)
        assertEquals("tv", ready.seeAllMediaType)
    }

    @Test
    fun `tag feed resolves its keyword by exact name`() = runTest {
        coEvery { discover.searchKeywords("space") } returns
            Result.success(listOf(SeerrKeywordRef(9, "space station"), SeerrKeywordRef(818, "Space")))
        coEvery { discover.discoverByCategory("movie", SeerrDiscoverCategory.KEYWORD, 818, 1) } returns
            Result.success(listOf(item(1)))
        coEvery { discover.discoverByCategory("tv", SeerrDiscoverCategory.KEYWORD, 818, 1) } returns
            Result.success(emptyList())

        val holder = holder()
        holder.bind(SeerrMoreFromFeed.Tag("space"))
        val ready = readyOf(holder)

        assertEquals(818, ready.seeAllCategoryId)
        assertEquals("Space", ready.seeAllTitle)
    }

    @Test
    fun `person feed dedupes cast-over-crew and presets the person leg`() = runTest {
        coEvery {
            discover.getPersonCredits(287)
        } returns Result.success(
            listOf(
                SeerrPersonCredit(item = item(11), isCast = true, character = "Lead"),
                SeerrPersonCredit(item = item(11), isCast = false, job = "Director", department = "Directing"),
                SeerrPersonCredit(item = item(12, "tv"), isCast = false, job = "Writer", department = "Writing"),
            ),
        )

        val holder = holder()
        holder.bind(SeerrMoreFromFeed.Person(tmdbId = 287, name = "Some One"))
        val ready = readyOf(holder)

        assertEquals(listOf(11, 12), ready.rows.single().items.map { it.id })
        assertEquals(SEERR_PERSON_CATEGORY, ready.seeAllCategory)
        assertEquals(287, ready.seeAllCategoryId)
    }

    @Test
    fun `person feed resolves the id by name search when unmapped`() = runTest {
        coEvery { tmdb.searchPeople("Some One") } returns Result.success(listOf(TmdbNamedRef(287, "Some One")))
        coEvery { discover.getPersonCredits(287) } returns Result.success(
            listOf(SeerrPersonCredit(item = item(11), isCast = true, character = "Lead")),
        )

        val holder = holder()
        holder.bind(SeerrMoreFromFeed.Person(tmdbId = null, name = "Some One"))
        val ready = readyOf(holder)

        assertEquals(287, ready.seeAllCategoryId)
    }

    @Test
    fun `collection feed shows only the missing parts`() = runTest {
        coEvery { support.getCollection(10) } returns Result.success(
            SeerrCollectionDetails(
                id = 10,
                parts = listOf(
                    item(1), // missing — not known-present, not in library
                    item(2, status = SeerrMediaStatus.AVAILABLE), // in library via Seerr
                    item(3, status = SeerrMediaStatus.PENDING), // requested, in flight
                    item(4), // in the page's library items
                ),
            ),
        )

        val holder = holder()
        holder.bind(SeerrMoreFromFeed.Collection(tmdbCollectionId = 10, libraryTmdbIds = setOf(4)))
        val ready = readyOf(holder)

        assertEquals(listOf(1), ready.rows.single().items.map { it.id })
        assertEquals(SeerrMoreFromRowKind.COLLECTION, ready.rows.single().kind)
        assertEquals(null, ready.seeAllCategory)
    }

    @Test
    fun `failed reads and unbind land hidden`() = runTest {
        coEvery { discover.discoverByCategory("movie", SeerrDiscoverCategory.GENRE, 35, 1) } returns
            Result.failure(IllegalStateException("down"))
        coEvery { discover.discoverByCategory("tv", SeerrDiscoverCategory.GENRE, 35, 1) } returns
            Result.failure(IllegalStateException("down"))

        val holder = holder()
        holder.bind(SeerrMoreFromFeed.Genre("Comedy"))
        advanceUntilIdle()
        assertEquals(SeerrMoreFromState.Hidden, holder.state.value)

        holder.bind(SeerrMoreFromFeed.Genre("Drama"))
        holder.unbind()
        advanceUntilIdle()
        assertEquals(SeerrMoreFromState.Hidden, holder.state.value)
        assertTrue(holder.state.value is SeerrMoreFromState.Hidden)
    }
}

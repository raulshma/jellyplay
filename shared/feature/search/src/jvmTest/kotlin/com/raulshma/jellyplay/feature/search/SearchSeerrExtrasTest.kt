package com.raulshma.jellyplay.feature.search

import com.raulshma.jellyplay.core.data.repository.SeerrRepository
import com.raulshma.jellyplay.core.model.seerr.SeerrMediaInfo
import com.raulshma.jellyplay.core.model.seerr.SeerrMediaStatus
import com.raulshma.jellyplay.core.model.seerr.SeerrPreferences
import com.raulshma.jellyplay.core.model.seerr.SeerrSearchItem
import com.raulshma.jellyplay.core.network.api.LibraryApiClient
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class SearchSeerrExtrasTest {

    private val libraryApiClient: LibraryApiClient = mockk(relaxed = true)
    private val seerrRepository: SeerrRepository = mockk(relaxed = true)

    private fun TestScope.extras() = SearchSeerrExtras(
        scope = backgroundScope,
        libraryApiClient = libraryApiClient,
        seerrRepository = seerrRepository,
        collectionRequestsHolder = null,
    )

    private fun item(
        id: Int,
        mediaType: String = "movie",
        releaseDate: String? = "2021-05-01",
        status: SeerrMediaStatus = SeerrMediaStatus.UNKNOWN,
    ) = SeerrSearchItem(
        id = id,
        mediaType = mediaType,
        releaseDate = releaseDate,
        mediaInfo = SeerrMediaInfo(status = status),
    )

    @Test
    fun `the Title (YYYY) year filters Seerr results by release year`() = runTest {
        val extras = extras()
        val items = listOf(
            item(1, releaseDate = "2021-01-01"),
            item(2, releaseDate = "1999-01-01"),
            item(3, releaseDate = null),
        )

        val filtered = extras.filterResults(items, SeerrPreferences(), year = 2021)

        assertEquals(listOf(1), filtered.map { it.id })
    }

    @Test
    fun `blocklisted items hide only when the exclusion is on`() = runTest {
        val extras = extras()
        val items = listOf(
            item(1, status = SeerrMediaStatus.BLOCKLISTED),
            item(2),
        )

        val on = extras.filterResults(
            items,
            SeerrPreferences(searchExcludeBlocklistedItems = true),
            year = null,
        )
        val off = extras.filterResults(items, SeerrPreferences(), year = null)

        assertEquals(listOf(2), on.map { it.id })
        assertEquals(listOf(1, 2), off.map { it.id })
    }

    @Test
    fun `library exclusion resolves by TMDB id and caches across rounds`() = runTest {
        val extras = extras()
        coEvery { libraryApiClient.findItemByProviderId("tmdb", "603") } returns Result.success("jf-603")
        coEvery { libraryApiClient.findItemByProviderId("tmdb", "999") } returns Result.success(null)
        val items = listOf(item(603), item(999))
        val prefs = SeerrPreferences(searchExcludeLibraryItems = true, availablePosterLinksToJellyfin = true)

        val filtered = extras.filterResults(items, prefs, year = null)
        // A second round reuses the cache — no second lookup for either title.
        val again = extras.filterResults(items, prefs, year = null)

        assertEquals(listOf(999), filtered.map { it.id })
        assertEquals(listOf(999), again.map { it.id })
        assertEquals(mapOf(603 to "jf-603"), extras.jellyfinIds.value)
        coVerify(exactly = 1) { libraryApiClient.findItemByProviderId("tmdb", "603") }
        coVerify(exactly = 1) { libraryApiClient.findItemByProviderId("tmdb", "999") }
    }

    @Test
    fun `poster links resolve only available items and only when the pref is on`() = runTest {
        val extras = extras()
        coEvery { libraryApiClient.findItemByProviderId("tmdb", "603") } returns Result.success("jf-603")
        val items = listOf(
            item(603, status = SeerrMediaStatus.AVAILABLE),
            item(604, status = SeerrMediaStatus.PENDING),
        )

        val filtered = extras.filterResults(
            items,
            SeerrPreferences(availablePosterLinksToJellyfin = true),
            year = null,
        )

        assertEquals(listOf(603, 604), filtered.map { it.id })
        assertEquals(mapOf(603 to "jf-603"), extras.jellyfinIds.value)
    }

    @Test
    fun `a failed Jellyfin lookup reads as not in library`() = runTest {
        val extras = extras()
        coEvery { libraryApiClient.findItemByProviderId("tmdb", "603") } returns
            Result.failure(RuntimeException("offline"))
        val items = listOf(item(603, status = SeerrMediaStatus.AVAILABLE))

        val filtered = extras.filterResults(
            items,
            SeerrPreferences(
                searchExcludeLibraryItems = true,
                availablePosterLinksToJellyfin = true,
            ),
            year = null,
        )

        assertEquals(listOf(603), filtered.map { it.id })
        assertTrue(extras.jellyfinIds.value.isEmpty())
    }

    @Test
    fun `only-mode toggles and transients clear`() = runTest {
        val extras = extras()

        extras.setOnlyMode(true)
        assertTrue(extras.onlyMode.value)

        extras.clearTransient()
        assertTrue(extras.collections.value.isEmpty())
        assertTrue(extras.jellyfinIds.value.isEmpty())
        assertTrue(extras.onlyMode.value)
    }
}

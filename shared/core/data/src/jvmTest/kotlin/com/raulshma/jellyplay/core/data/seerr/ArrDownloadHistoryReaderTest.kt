package com.raulshma.jellyplay.core.data.seerr

import com.raulshma.jellyplay.core.data.repository.ArrRepository
import com.raulshma.jellyplay.core.data.repository.SeerrRepository
import com.raulshma.jellyplay.core.model.arr.ARR_EVENT_FAILED
import com.raulshma.jellyplay.core.model.arr.ARR_EVENT_IMPORTED
import com.raulshma.jellyplay.core.model.arr.ArrDownloadEvent
import com.raulshma.jellyplay.core.model.arr.ArrDownloadOutcome
import com.raulshma.jellyplay.core.model.arr.ArrServerConfig
import com.raulshma.jellyplay.core.model.arr.ArrServiceKind
import com.raulshma.jellyplay.core.model.arr.ArrServiceSummary
import com.raulshma.jellyplay.core.model.seerr.SeerrCurrentUser
import com.raulshma.jellyplay.core.model.seerr.SeerrRequestItem
import com.raulshma.jellyplay.core.model.seerr.SeerrRequestMedia
import com.raulshma.jellyplay.core.model.seerr.SeerrRequestPage
import com.raulshma.jellyplay.core.model.seerr.SeerrUser
import com.raulshma.jellyplay.core.network.arr.RadarrApiClient
import com.raulshma.jellyplay.core.network.arr.SonarrApiClient
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Pins the Download History tab's read — every instance's imports and failures merged, then scoped. */
class ArrDownloadHistoryReaderTest {

    private val arrRepository: ArrRepository = mockk(relaxed = true)
    private val sonarrApiClient: SonarrApiClient = mockk(relaxed = true)
    private val radarrApiClient: RadarrApiClient = mockk(relaxed = true)
    private val seerrRepository: SeerrRepository = mockk(relaxed = true)

    private val reader = ArrDownloadHistoryReader(arrRepository, sonarrApiClient, radarrApiClient, seerrRepository)

    private val sonarr = ArrServerConfig(
        id = "s1",
        baseUrl = "https://sonarr.example.com",
        apiKey = "sonarr-key",
        name = "Sonarr",
        kind = ArrServiceKind.SONARR,
    )
    private val radarr = ArrServerConfig(
        id = "r1",
        baseUrl = "https://radarr.example.com",
        apiKey = "radarr-key",
        name = "Radarr",
        kind = ArrServiceKind.RADARR,
    )

    private fun servers(summary: ArrServiceSummary) {
        coEvery { arrRepository.resolveServers() } returns Result.success(summary)
    }

    private fun signedIn(user: SeerrCurrentUser?) {
        every { seerrRepository.currentUser } returns MutableStateFlow(user)
    }

    private fun admin() = SeerrCurrentUser(id = 1, permissions = SeerrCurrentUser.PERMISSION_ADMIN)

    private fun user(id: Int) = SeerrCurrentUser(id = id, permissions = SeerrCurrentUser.PERMISSION_REQUEST_VIEW)

    private fun event(
        id: Int,
        type: String,
        date: String,
        tmdbId: Int,
        title: String,
        downloadId: String? = null,
        episode: Int? = null,
    ) = ArrDownloadEvent(
        historyId = id,
        eventType = type,
        dateUtc = date,
        tmdbId = tmdbId,
        title = title,
        downloadId = downloadId,
        seasonNumber = if (episode != null) 1 else null,
        episodeNumber = episode,
    )

    private fun ownRequests(vararg tmdbIds: Pair<Int, String>) {
        coEvery { seerrRepository.getRequests(take = 500, skip = 0, sort = "added", requestedBy = 5) } returns
            Result.success(
                SeerrRequestPage(
                    items = tmdbIds.map { (tmdbId, type) ->
                        SeerrRequestItem(
                            type = type,
                            requestedBy = SeerrUser(id = 5),
                            media = SeerrRequestMedia(tmdbId = tmdbId),
                        )
                    },
                ),
            )
    }

    private fun packAndSingles(): List<ArrDownloadEvent> = listOf(
        // A three-episode season pack: two imported, one failed.
        event(1, ARR_EVENT_IMPORTED, "2026-03-10T10:00:00Z", 200, "Show", downloadId = "dl-1", episode = 1),
        event(2, ARR_EVENT_IMPORTED, "2026-03-10T10:00:00Z", 200, "Show", downloadId = "dl-1", episode = 2),
        event(3, ARR_EVENT_FAILED, "2026-03-10T10:01:00Z", 200, "Show", downloadId = "dl-1", episode = 3),
        event(9, ARR_EVENT_FAILED, "2026-03-09T08:00:00Z", 200, "Show", episode = 5),
        // A grab is neither an import nor a failure: never reaches the tab.
        event(10, "grabbed", "2026-03-10T09:00:00Z", 200, "Show", downloadId = "dl-1", episode = 1),
    )

    @Test
    fun `no resolved server is an empty window and nothing is asked`() = runTest {
        servers(ArrServiceSummary())

        assertEquals(emptyList(), reader.load().getOrThrow())
        coVerify(exactly = 0) { sonarrApiClient.getDownloadHistory(any()) }
        coVerify(exactly = 0) { radarrApiClient.getDownloadHistory(any()) }
        coVerify(exactly = 0) { seerrRepository.getRequests(any(), any(), any(), any(), any(), any(), any(), any()) }
    }

    @Test
    fun `a failed server resolution fails the read`() = runTest {
        coEvery { arrRepository.resolveServers() } returns Result.failure(RuntimeException("discovery failed"))

        assertEquals("discovery failed", reader.load().exceptionOrNull()?.message)
    }

    @Test
    fun `every instance's imports and failures merge newest first`() = runTest {
        servers(ArrServiceSummary(sonarrServers = listOf(sonarr), radarrServers = listOf(radarr)))
        signedIn(admin())
        coEvery { sonarrApiClient.getDownloadHistory(sonarr) } returns Result.success(packAndSingles())
        coEvery { radarrApiClient.getDownloadHistory(radarr) } returns Result.success(
            listOf(
                event(20, ARR_EVENT_IMPORTED, "2026-03-10T11:00:00Z", 100, "Movie"),
                event(21, ARR_EVENT_FAILED, "2026-03-08T11:00:00Z", 101, "Other Movie"),
            ),
        )

        val rows = reader.load().getOrThrow()

        assertEquals(listOf(100, 200, 200, 101), rows.map { it.tmdbId })
        assertEquals(listOf(ArrServiceKind.RADARR, ArrServiceKind.SONARR, ArrServiceKind.SONARR, ArrServiceKind.RADARR), rows.map { it.service })
        assertEquals(
            listOf(ArrDownloadOutcome.IMPORTED, ArrDownloadOutcome.PARTIAL, ArrDownloadOutcome.FAILED, ArrDownloadOutcome.FAILED),
            rows.map { it.outcome },
        )
        // The pack folds into one row: newest record's date, the whole episode span.
        val pack = rows[1]
        assertEquals("2026-03-10T10:01:00Z", pack.dateUtc)
        assertEquals(3, pack.episodeCount)
        assertEquals(2, pack.importedCount)
        assertEquals(1, pack.failedCount)
        assertEquals(1, pack.firstEpisode)
        assertEquals(3, pack.lastEpisode)
        assertEquals(5, rows[2].episodeNumber)
    }

    @Test
    fun `an instance that fails contributes no rows`() = runTest {
        servers(ArrServiceSummary(sonarrServers = listOf(sonarr), radarrServers = listOf(radarr)))
        signedIn(admin())
        coEvery { sonarrApiClient.getDownloadHistory(sonarr) } returns Result.failure(RuntimeException("unreachable"))
        coEvery { radarrApiClient.getDownloadHistory(radarr) } returns Result.success(
            listOf(event(20, ARR_EVENT_IMPORTED, "2026-03-10T11:00:00Z", 100, "Movie")),
        )

        assertEquals(listOf(100), reader.load().getOrThrow().map { it.tmdbId })
    }

    @Test
    fun `an administrator sees every row and no request is read`() = runTest {
        servers(ArrServiceSummary(radarrServers = listOf(radarr)))
        signedIn(admin())
        coEvery { radarrApiClient.getDownloadHistory(radarr) } returns Result.success(
            listOf(event(20, ARR_EVENT_IMPORTED, "2026-03-10T11:00:00Z", 100, "Movie")),
        )

        assertEquals(1, reader.load().getOrThrow().size)
        coVerify(exactly = 0) { seerrRepository.getRequests(any(), any(), any(), any(), any(), any(), any(), any()) }
    }

    @Test
    fun `anyone else sees only the titles their own requests name`() = runTest {
        servers(ArrServiceSummary(sonarrServers = listOf(sonarr), radarrServers = listOf(radarr)))
        signedIn(user(5))
        coEvery { sonarrApiClient.getDownloadHistory(sonarr) } returns Result.success(packAndSingles())
        coEvery { radarrApiClient.getDownloadHistory(radarr) } returns Result.success(
            listOf(
                event(20, ARR_EVENT_IMPORTED, "2026-03-10T11:00:00Z", 100, "Movie"),
                event(21, ARR_EVENT_FAILED, "2026-03-08T11:00:00Z", 101, "Other Movie"),
            ),
        )
        ownRequests(100 to "movie", 200 to "tv")

        val rows = reader.load().getOrThrow()

        // The requested movie and both rows of the requested show; the other movie is hidden.
        assertEquals(listOf(100, 200, 200), rows.map { it.tmdbId })
    }

    @Test
    fun `a request names titles of its own kind only`() = runTest {
        servers(ArrServiceSummary(sonarrServers = listOf(sonarr), radarrServers = listOf(radarr)))
        signedIn(user(5))
        coEvery { sonarrApiClient.getDownloadHistory(sonarr) } returns
            Result.success(listOf(event(9, ARR_EVENT_FAILED, "2026-03-09T08:00:00Z", 100, "Show")))
        coEvery { radarrApiClient.getDownloadHistory(radarr) } returns
            Result.success(listOf(event(20, ARR_EVENT_IMPORTED, "2026-03-10T11:00:00Z", 100, "Movie")))
        // The user requested the MOVIE with this tmdb id; the series sharing it stays hidden.
        ownRequests(100 to "movie")

        assertEquals(listOf(ArrServiceKind.RADARR), reader.load().getOrThrow().map { it.service })
    }

    @Test
    fun `another user's request on the page does not widen the scope`() = runTest {
        servers(ArrServiceSummary(radarrServers = listOf(radarr)))
        signedIn(user(5))
        coEvery { radarrApiClient.getDownloadHistory(radarr) } returns Result.success(
            listOf(event(20, ARR_EVENT_IMPORTED, "2026-03-10T11:00:00Z", 100, "Movie")),
        )
        coEvery { seerrRepository.getRequests(take = 500, skip = 0, sort = "added", requestedBy = 5) } returns
            Result.success(
                SeerrRequestPage(
                    items = listOf(
                        SeerrRequestItem(type = "movie", requestedBy = SeerrUser(id = 9), media = SeerrRequestMedia(tmdbId = 100)),
                    ),
                ),
            )

        assertTrue(reader.load().getOrThrow().isEmpty())
    }

    @Test
    fun `a user with no request of their own sees nothing`() = runTest {
        servers(ArrServiceSummary(radarrServers = listOf(radarr)))
        signedIn(user(5))
        coEvery { radarrApiClient.getDownloadHistory(radarr) } returns Result.success(
            listOf(event(20, ARR_EVENT_IMPORTED, "2026-03-10T11:00:00Z", 100, "Movie")),
        )
        ownRequests()

        assertTrue(reader.load().getOrThrow().isEmpty())
    }

    @Test
    fun `no linked seerr account sees nothing and no request is read`() = runTest {
        servers(ArrServiceSummary(radarrServers = listOf(radarr)))
        signedIn(null)
        coEvery { seerrRepository.getCurrentUser() } returns Result.failure(RuntimeException("seerr down"))
        coEvery { radarrApiClient.getDownloadHistory(radarr) } returns Result.success(
            listOf(event(20, ARR_EVENT_IMPORTED, "2026-03-10T11:00:00Z", 100, "Movie")),
        )

        assertTrue(reader.load().getOrThrow().isEmpty())
        coVerify(exactly = 0) { seerrRepository.getRequests(any(), any(), any(), any(), any(), any(), any(), any()) }
    }

    @Test
    fun `a cold user flow is resolved with one auth read`() = runTest {
        servers(ArrServiceSummary(radarrServers = listOf(radarr)))
        signedIn(null)
        coEvery { seerrRepository.getCurrentUser() } returns Result.success(admin())
        coEvery { radarrApiClient.getDownloadHistory(radarr) } returns Result.success(
            listOf(event(20, ARR_EVENT_IMPORTED, "2026-03-10T11:00:00Z", 100, "Movie")),
        )

        assertEquals(1, reader.load().getOrThrow().size)
        coVerify(exactly = 1) { seerrRepository.getCurrentUser() }
        coVerify(exactly = 0) { seerrRepository.getRequests(any(), any(), any(), any(), any(), any(), any(), any()) }
    }
}

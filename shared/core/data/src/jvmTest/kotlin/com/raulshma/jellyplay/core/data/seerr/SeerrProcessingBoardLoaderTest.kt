package com.raulshma.jellyplay.core.data.seerr

import com.raulshma.jellyplay.core.data.repository.ArrRepository
import com.raulshma.jellyplay.core.data.repository.SeerrRepository
import com.raulshma.jellyplay.core.model.EpochMillisSource
import com.raulshma.jellyplay.core.model.arr.ArrServerConfig
import com.raulshma.jellyplay.core.model.arr.ArrServiceKind
import com.raulshma.jellyplay.core.model.arr.ArrServiceSummary
import com.raulshma.jellyplay.core.model.seerr.SeerrMediaStatus
import com.raulshma.jellyplay.core.model.seerr.SeerrMovieDetails
import com.raulshma.jellyplay.core.model.seerr.SeerrPreferences
import com.raulshma.jellyplay.core.model.seerr.SeerrReleaseDate
import com.raulshma.jellyplay.core.model.seerr.SeerrReleaseDateRegion
import com.raulshma.jellyplay.core.model.seerr.SeerrReleaseDateType
import com.raulshma.jellyplay.core.model.seerr.SeerrRequestItem
import com.raulshma.jellyplay.core.model.seerr.SeerrRequestMedia
import com.raulshma.jellyplay.core.model.seerr.SeerrRequestPage
import com.raulshma.jellyplay.core.model.seerr.SeerrRequestStatus
import com.raulshma.jellyplay.core.model.seerr.SeerrTvDetails
import com.raulshma.jellyplay.core.network.arr.RadarrApiClient
import com.raulshma.jellyplay.core.network.arr.SonarrApiClient
import com.raulshma.jellyplay.core.network.arr.SonarrSeriesInfo
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlin.time.Instant
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Pins the Processing tab's split — the reference's server-side
 * `splitsProcessing` + `EnrichWithTmdbData` + orphan lookup, computed where
 * JellyPlay reads the rows.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SeerrProcessingBoardLoaderTest {

    private val seerrRepository: SeerrRepository = mockk(relaxed = true)
    private val arrRepository: ArrRepository = mockk(relaxed = true)
    private val sonarrApiClient: SonarrApiClient = mockk(relaxed = true)
    private val radarrApiClient: RadarrApiClient = mockk(relaxed = true)

    /** 2026-03-10T12:00:00Z — the "today" every release date below is set against. */
    private var nowMs: Long = Instant.parse("2026-03-10T12:00:00Z").toEpochMilliseconds()

    private lateinit var loader: SeerrProcessingBoardLoader

    @BeforeTest
    fun setup() {
        loader = SeerrProcessingBoardLoader(
            seerrRepository = seerrRepository,
            arrRepository = arrRepository,
            sonarrApiClient = sonarrApiClient,
            radarrApiClient = radarrApiClient,
            clock = EpochMillisSource { nowMs },
        )
        every { seerrRepository.preferences } returns MutableStateFlow(SeerrPreferences())
        servers()
    }

    private val twoHoursAgo = Instant.parse("2026-03-10T10:00:00Z").toString()
    private val twoMinutesAgo = Instant.parse("2026-03-10T11:58:00Z").toString()

    private fun tvRow(id: Int, tmdbId: Int, tvdbId: Int? = 100 + tmdbId, createdAt: String = twoHoursAgo) =
        SeerrRequestItem(
            id = id,
            status = SeerrRequestStatus.APPROVED,
            type = "tv",
            createdAt = createdAt,
            media = SeerrRequestMedia(tmdbId = tmdbId, tvdbId = tvdbId, status = SeerrMediaStatus.UNKNOWN),
        )

    private fun movieRow(id: Int, tmdbId: Int, createdAt: String = twoHoursAgo) =
        SeerrRequestItem(
            id = id,
            status = SeerrRequestStatus.APPROVED,
            type = "movie",
            createdAt = createdAt,
            media = SeerrRequestMedia(tmdbId = tmdbId, status = SeerrMediaStatus.UNKNOWN),
        )

    private fun server(id: String, kind: ArrServiceKind) = ArrServerConfig(
        id = id,
        baseUrl = "https://$id.example.com",
        apiKey = "key-$id",
        name = id,
        kind = kind,
    )

    private fun servers(
        sonarr: List<ArrServerConfig> = emptyList(),
        radarr: List<ArrServerConfig> = emptyList(),
    ) {
        coEvery { arrRepository.resolveServers() } returns
            Result.success(ArrServiceSummary(sonarrServers = sonarr, radarrServers = radarr))
    }

    private fun serve(vararg items: SeerrRequestItem, requestedBy: Int? = null) {
        coEvery {
            seerrRepository.getRequests(take = 500, skip = 0, filter = "processing", requestedBy = requestedBy)
        } returns Result.success(SeerrRequestPage(items = items.toList(), totalResults = items.size, totalPages = 1))
    }

    private fun tmdbTv(tmdbId: Int, nextAirDate: String?) {
        coEvery { seerrRepository.getTvDetails(tmdbId) } returns Result.success(SeerrTvDetails(id = tmdbId, nextAirDate = nextAirDate))
    }

    private fun tmdbMovie(tmdbId: Int, releaseDate: String?, vararg releases: SeerrReleaseDateRegion) {
        coEvery { seerrRepository.getMovieDetails(tmdbId) } returns
            Result.success(SeerrMovieDetails(id = tmdbId, releaseDate = releaseDate, releases = releases.toList()))
    }

    private fun digital(country: String, date: String) =
        SeerrReleaseDateRegion(iso31661 = country, releaseDates = listOf(SeerrReleaseDate(releaseDate = date, type = SeerrReleaseDateType.DIGITAL)))

    /**
     * A movie long released on both screens. A theatrical date alone is NOT
     * "released" — with no digital date it still reads as in cinemas (the
     * reference's rule), so every fixture meaning an ordinary processing row
     * carries both dates.
     */
    private fun tmdbReleasedMovie(tmdbId: Int) = tmdbMovie(tmdbId, "2020-01-01", digital("US", "2020-06-01"))

    private fun List<SeerrProcessingRow>.ids() = map { it.request.id }

    // ── the read ──────────────────────────────────────────────────────────────

    @Test
    fun `the board reads one five hundred row processing list`() = runTest {
        serve(movieRow(1, 20))
        tmdbReleasedMovie(20)

        loader.load().getOrThrow()

        coVerify(exactly = 1) {
            seerrRepository.getRequests(take = 500, skip = 0, filter = "processing", requestedBy = null)
        }
    }

    @Test
    fun `a caller who may only see their own requests scopes the read`() = runTest {
        serve(movieRow(1, 20), requestedBy = 7)
        tmdbReleasedMovie(20)

        loader.load(SeerrProcessingQuery(requestedBy = 7)).getOrThrow()

        coVerify(exactly = 1) {
            seerrRepository.getRequests(take = 500, skip = 0, filter = "processing", requestedBy = 7)
        }
    }

    @Test
    fun `the list's own axes ride the board read`() = runTest {
        coEvery {
            seerrRepository.getRequests(
                take = 500, skip = 0, filter = "processing", sort = "modified", sortDirection = "asc",
                requestedBy = 7, mediaType = "movie", search = "batman",
            )
        } returns Result.success(SeerrRequestPage())

        val board = loader.load(
            SeerrProcessingQuery(requestedBy = 7, mediaType = "movie", search = "batman", sort = "modified", sortDirection = "asc"),
        ).getOrThrow()

        assertEquals(SeerrProcessingBoard(), board)
    }

    @Test
    fun `a failed request read fails the board without touching tmdb or arr`() = runTest {
        coEvery { seerrRepository.getRequests(any(), any(), any(), any(), any(), any(), any(), any()) } returns
            Result.failure(RuntimeException("seerr down"))

        val result = loader.load()

        assertEquals("seerr down", result.exceptionOrNull()?.message)
        coVerify(exactly = 0) { seerrRepository.getMovieDetails(any()) }
        coVerify(exactly = 0) { seerrRepository.getTvDetails(any()) }
        coVerify(exactly = 0) { arrRepository.resolveServers() }
    }

    @Test
    fun `an empty processing list is an empty board`() = runTest {
        serve()

        val board = loader.load().getOrThrow()

        assertEquals(SeerrProcessingBoard(), board)
        coVerify(exactly = 0) { arrRepository.resolveServers() }
    }

    // ── release dates ─────────────────────────────────────────────────────────

    @Test
    fun `a tv row with a future air date is Coming Soon and a released movie is Processing`() = runTest {
        serve(tvRow(1, tmdbId = 10), movieRow(2, 20))
        tmdbTv(10, "2026-03-20")
        tmdbReleasedMovie(20)

        val board = loader.load().getOrThrow()

        val comingSoon = board.comingSoon.single()
        assertEquals(1, comingSoon.request.id)
        assertEquals(LocalDate.parse("2026-03-20"), comingSoon.sortDate)
        assertEquals("2026-03-20", comingSoon.nextAirDate)
        assertEquals(listOf(2), board.processing.ids())
        assertEquals(null, board.processing.single().sortDate)
    }

    @Test
    fun `an air date of today is already released`() = runTest {
        serve(tvRow(1, tmdbId = 10))
        tmdbTv(10, "2026-03-10")

        assertEquals(listOf(1), loader.load().getOrThrow().processing.ids())
    }

    @Test
    fun `sonarr's own air time outranks tmdb's and spares the tmdb read`() = runTest {
        val sonarr = server("sonarr-1", ArrServiceKind.SONARR)
        val sonarr2 = server("sonarr-2", ArrServiceKind.SONARR)
        servers(sonarr = listOf(sonarr, sonarr2))
        serve(tvRow(1, tmdbId = 10))
        coEvery { sonarrApiClient.getSeriesList(sonarr) } returns Result.success(
            listOf(SonarrSeriesInfo(id = 1, title = "Show", tvdbId = 110, monitored = true, nextAiring = "2026-03-25T01:00:00Z")),
        )
        // Two instances track the series: the earlier air time wins.
        coEvery { sonarrApiClient.getSeriesList(sonarr2) } returns Result.success(
            listOf(SonarrSeriesInfo(id = 9, title = "Show", tvdbId = 110, monitored = true, nextAiring = "2026-03-18T01:00:00Z")),
        )
        // The approved row is asked of both instances.
        coEvery { sonarrApiClient.findSeriesByTvdb(any(), 110) } returns Result.success(1)

        val board = loader.load().getOrThrow()

        assertEquals(LocalDate.parse("2026-03-18"), board.comingSoon.single().sortDate)
        assertEquals("2026-03-18T01:00:00Z", board.comingSoon.single().nextAirDate)
        coVerify(exactly = 0) { seerrRepository.getTvDetails(any()) }
    }

    @Test
    fun `a movie in cinemas with no digital date yet is Coming Soon and sorts last`() = runTest {
        serve(movieRow(1, 20), movieRow(2, 21))
        tmdbMovie(20, "2026-03-01")
        tmdbMovie(21, "2026-06-01")

        val board = loader.load().getOrThrow()

        // The dated movie leads; the one already in cinemas follows undated.
        assertEquals(listOf(2, 1), board.comingSoon.ids())
        assertEquals(LocalDate.parse("2026-06-01"), board.comingSoon.first().sortDate)
        assertEquals(null, board.comingSoon.last().sortDate)
        assertTrue(board.processing.isEmpty())
    }

    @Test
    fun `a movie's digital date is picked for the user's streaming region`() = runTest {
        every { seerrRepository.preferences } returns MutableStateFlow(SeerrPreferences(streamingRegion = "DE"))
        serve(movieRow(1, 20))
        tmdbMovie(20, "2026-01-01", digital("US", "2026-09-01"), digital("DE", "2026-04-01"))

        val row = loader.load().getOrThrow().comingSoon.single()

        assertEquals("2026-04-01", row.digitalReleaseDate)
        // The earlier future date of the two sorts the row.
        assertEquals(LocalDate.parse("2026-04-01"), row.sortDate)
    }

    @Test
    fun `one title is enriched once however many request rows carry it`() = runTest {
        serve(movieRow(1, 20), movieRow(2, 20))
        tmdbReleasedMovie(20)

        val board = loader.load().getOrThrow()

        assertEquals(listOf(1, 2), board.processing.ids())
        coVerify(exactly = 1) { seerrRepository.getMovieDetails(20) }
    }

    @Test
    fun `a failed tmdb read leaves the row on the processing list`() = runTest {
        serve(movieRow(1, 20))
        coEvery { seerrRepository.getMovieDetails(20) } returns Result.failure(RuntimeException("tmdb down"))

        val board = loader.load().getOrThrow()

        assertEquals(listOf(1), board.processing.ids())
    }

    // ── orphaned requests ─────────────────────────────────────────────────────

    @Test
    fun `an approved row no radarr instance tracks is dropped from the board`() = runTest {
        val radarr = server("radarr-1", ArrServiceKind.RADARR)
        servers(radarr = listOf(radarr))
        serve(movieRow(1, 20))
        tmdbMovie(20, "2026-03-20")
        coEvery { radarrApiClient.findMovieIdByTmdb(radarr, 20) } returns Result.success(null)

        val board = loader.load().getOrThrow()

        // Coming Soon by its date, orphaned by the lookup: on neither list.
        assertTrue(board.comingSoon.isEmpty())
        assertTrue(board.processing.isEmpty())
    }

    @Test
    fun `a row any instance still tracks stays`() = runTest {
        val radarr = server("radarr-1", ArrServiceKind.RADARR)
        val radarr2 = server("radarr-2", ArrServiceKind.RADARR)
        servers(radarr = listOf(radarr, radarr2))
        serve(movieRow(1, 20))
        tmdbReleasedMovie(20)
        coEvery { radarrApiClient.findMovieIdByTmdb(radarr, 20) } returns Result.success(null)
        coEvery { radarrApiClient.findMovieIdByTmdb(radarr2, 20) } returns Result.success(55)

        assertEquals(listOf(1), loader.load().getOrThrow().processing.ids())
    }

    @Test
    fun `an instance that errors does not make the row an orphan`() = runTest {
        val radarr = server("radarr-1", ArrServiceKind.RADARR)
        servers(radarr = listOf(radarr))
        serve(movieRow(1, 20))
        tmdbReleasedMovie(20)
        coEvery { radarrApiClient.findMovieIdByTmdb(radarr, 20) } returns Result.failure(RuntimeException("unreachable"))

        assertEquals(listOf(1), loader.load().getOrThrow().processing.ids())
    }

    @Test
    fun `an instance that cannot answer inside the deadline does not make the row an orphan`() = runTest {
        val radarr = server("radarr-1", ArrServiceKind.RADARR)
        servers(radarr = listOf(radarr))
        serve(movieRow(1, 20))
        tmdbReleasedMovie(20)
        coEvery { radarrApiClient.findMovieIdByTmdb(radarr, 20) } coAnswers { awaitCancellation() }

        val load = async { loader.load() }
        advanceTimeBy(16_000)
        runCurrent()

        assertEquals(listOf(1), load.await().getOrThrow().processing.ids())
    }

    @Test
    fun `no instance of the row's kind never orphans it`() = runTest {
        // A movie row with only Sonarr resolved: nothing is asked, nothing is gone.
        servers(sonarr = listOf(server("sonarr-1", ArrServiceKind.SONARR)))
        serve(movieRow(1, 20))
        tmdbReleasedMovie(20)

        assertEquals(listOf(1), loader.load().getOrThrow().processing.ids())
        coVerify(exactly = 0) { radarrApiClient.findMovieIdByTmdb(any(), any()) }
        coVerify(exactly = 0) { sonarrApiClient.findSeriesByTvdb(any(), any()) }
    }

    @Test
    fun `a tv row is asked of sonarr by its tvdb id and a movie of radarr by its tmdb id`() = runTest {
        val sonarr = server("sonarr-1", ArrServiceKind.SONARR)
        val radarr = server("radarr-1", ArrServiceKind.RADARR)
        servers(sonarr = listOf(sonarr), radarr = listOf(radarr))
        serve(tvRow(1, tmdbId = 10, tvdbId = 81189), movieRow(2, 20))
        tmdbTv(10, "2026-03-20")
        tmdbMovie(20, "2026-03-20")
        coEvery { sonarrApiClient.getSeriesList(sonarr) } returns Result.success(emptyList())
        coEvery { sonarrApiClient.findSeriesByTvdb(sonarr, 81189) } returns Result.success(null)
        coEvery { radarrApiClient.findMovieIdByTmdb(radarr, 20) } returns Result.success(null)

        val board = loader.load().getOrThrow()

        assertTrue(board.comingSoon.isEmpty())
        assertTrue(board.processing.isEmpty())
        coVerify(exactly = 0) { radarrApiClient.findMovieIdByTmdb(any(), 10) }
        coVerify(exactly = 0) { sonarrApiClient.findSeriesByTvdb(any(), 20) }
    }

    @Test
    fun `a row inside the ten minute grace is never looked up`() = runTest {
        val radarr = server("radarr-1", ArrServiceKind.RADARR)
        servers(radarr = listOf(radarr))
        serve(movieRow(1, 20, createdAt = twoMinutesAgo))
        tmdbReleasedMovie(20)

        assertEquals(listOf(1), loader.load().getOrThrow().processing.ids())
        coVerify(exactly = 0) { radarrApiClient.findMovieIdByTmdb(any(), any()) }
    }

    @Test
    fun `a pending row is never looked up`() = runTest {
        val radarr = server("radarr-1", ArrServiceKind.RADARR)
        servers(radarr = listOf(radarr))
        serve(
            SeerrRequestItem(
                id = 1,
                status = SeerrRequestStatus.PENDING,
                type = "movie",
                createdAt = twoHoursAgo,
                media = SeerrRequestMedia(tmdbId = 20, status = SeerrMediaStatus.UNKNOWN),
            ),
        )

        assertEquals(listOf(1), loader.load().getOrThrow().processing.ids())
        coVerify(exactly = 0) { radarrApiClient.findMovieIdByTmdb(any(), any()) }
        coVerify(exactly = 0) { seerrRepository.getMovieDetails(any()) }
    }

    @Test
    fun `a tv row without a tvdb id is never looked up`() = runTest {
        servers(sonarr = listOf(server("sonarr-1", ArrServiceKind.SONARR)))
        serve(tvRow(1, tmdbId = 10, tvdbId = null))
        tmdbTv(10, "2026-03-20")
        coEvery { sonarrApiClient.getSeriesList(any()) } returns Result.success(emptyList())

        assertEquals(listOf(1), loader.load().getOrThrow().comingSoon.ids())
        coVerify(exactly = 0) { sonarrApiClient.findSeriesByTvdb(any(), any()) }
    }

    @Test
    fun `a title is asked once per load and its answer stands for five minutes`() = runTest {
        val radarr = server("radarr-1", ArrServiceKind.RADARR)
        servers(radarr = listOf(radarr))
        serve(movieRow(1, 20), movieRow(2, 20))
        tmdbReleasedMovie(20)
        coEvery { radarrApiClient.findMovieIdByTmdb(radarr, 20) } returns Result.success(null)

        // Two rows, one title, one lookup — and the second load reads the cache.
        loader.load().getOrThrow()
        loader.load().getOrThrow()
        coVerify(exactly = 1) { radarrApiClient.findMovieIdByTmdb(radarr, 20) }

        nowMs += 6 * 60_000
        loader.load().getOrThrow()
        coVerify(exactly = 2) { radarrApiClient.findMovieIdByTmdb(radarr, 20) }
    }

    @Test
    fun `a changed instance set asks again`() = runTest {
        val radarr = server("radarr-1", ArrServiceKind.RADARR)
        val radarr2 = server("radarr-2", ArrServiceKind.RADARR)
        serve(movieRow(1, 20))
        tmdbReleasedMovie(20)
        coEvery { radarrApiClient.findMovieIdByTmdb(any(), 20) } returns Result.success(null)

        servers(radarr = listOf(radarr))
        loader.load().getOrThrow()
        // A second instance appears: "not on the first" no longer settles it.
        servers(radarr = listOf(radarr, radarr2))
        loader.load().getOrThrow()

        // Asked once per instance set: again of the first instance (its earlier
        // "not here" answered a narrower question), once of the new one.
        coVerify(exactly = 2) { radarrApiClient.findMovieIdByTmdb(radarr, 20) }
        coVerify(exactly = 1) { radarrApiClient.findMovieIdByTmdb(radarr2, 20) }
    }

    // ── the orphaned mark on the other lists ──────────────────────────────────

    @Test
    fun `a page with no row past the grace is never marked and nothing is asked`() = runTest {
        val marked = loader.orphanedIds(listOf(movieRow(1, 20, createdAt = twoMinutesAgo), pendingMovieRow()))

        assertTrue(marked.isEmpty())
        coVerify(exactly = 0) { arrRepository.resolveServers() }
        coVerify(exactly = 0) { radarrApiClient.findMovieIdByTmdb(any(), any()) }
    }

    @Test
    fun `a row missing from every instance is marked`() = runTest {
        servers(radarr = listOf(server("radarr-1", ArrServiceKind.RADARR)))
        coEvery { radarrApiClient.findMovieIdByTmdb(any(), 20) } returns Result.success(null)

        assertEquals(setOf(1), loader.orphanedIds(listOf(movieRow(1, 20))))
        // The mark reads no release dates.
        coVerify(exactly = 0) { seerrRepository.getMovieDetails(any()) }
    }

    @Test
    fun `a row an instance tracks, or cannot answer for, is not marked`() = runTest {
        val radarr = server("radarr-1", ArrServiceKind.RADARR)
        servers(radarr = listOf(radarr))
        coEvery { radarrApiClient.findMovieIdByTmdb(radarr, 20) } returns Result.success(55)
        coEvery { radarrApiClient.findMovieIdByTmdb(radarr, 21) } returns Result.failure(RuntimeException("unreachable"))

        val rows = listOf(movieRow(1, 20), movieRow(2, 21))

        assertTrue(loader.orphanedIds(rows).isEmpty())
    }

    @Test
    fun `the mark shares the board's five minute answers`() = runTest {
        val radarr = server("radarr-1", ArrServiceKind.RADARR)
        servers(radarr = listOf(radarr))
        coEvery { radarrApiClient.findMovieIdByTmdb(radarr, 20) } returns Result.success(null)
        serve(movieRow(1, 20))
        tmdbReleasedMovie(20)

        loader.load(SeerrProcessingQuery()).getOrThrow()
        loader.orphanedIds(listOf(movieRow(1, 20)))

        coVerify(exactly = 1) { radarrApiClient.findMovieIdByTmdb(radarr, 20) }
    }

    private fun pendingMovieRow() = SeerrRequestItem(
        id = 9,
        status = SeerrRequestStatus.PENDING,
        type = "movie",
        createdAt = twoHoursAgo,
        media = SeerrRequestMedia(tmdbId = 20, status = SeerrMediaStatus.UNKNOWN),
    )
}

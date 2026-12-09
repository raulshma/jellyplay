package com.raulshma.jellyplay.core.network.arr

import com.raulshma.jellyplay.core.model.arr.ArrAddMovieRequest
import com.raulshma.jellyplay.core.model.arr.ArrAddSeriesRequest
import com.raulshma.jellyplay.core.model.arr.ArrMinimumAvailability
import com.raulshma.jellyplay.core.model.arr.ArrServerConfig
import com.raulshma.jellyplay.core.model.arr.ArrSeriesType
import com.raulshma.jellyplay.core.model.arr.ArrServiceKind
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.Buffer
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Wave 2.3 wire pins: the Radarr manage/add arms (full-info read, add via
 * lookup echo, GET-modify-PUT update), the Sonarr lookup-filtered add, the
 * shared root-folder/profile reads, and the plugin-bridge transport rewrite
 * (plugin route + Jellyfin token header, no X-Api-Key) vs the direct arm.
 */
class ArrManageWireTest {

    private lateinit var server: MockWebServer
    private lateinit var radarr: RadarrApiClientImpl
    private lateinit var sonarr: SonarrApiClientImpl
    private lateinit var radarrConn: ArrServerConfig
    private lateinit var sonarrConn: ArrServerConfig

    @BeforeTest
    fun setup() {
        server = MockWebServer()
        server.start()
        radarr = RadarrApiClientImpl(OkHttpClient())
        sonarr = SonarrApiClientImpl(OkHttpClient())
        radarrConn = ArrServerConfig(
            id = "radarr-test",
            baseUrl = server.url("/").toString(),
            apiKey = "key",
            name = "Radarr Test",
            kind = ArrServiceKind.RADARR,
        )
        sonarrConn = radarrConn.copy(
            id = "sonarr-test",
            name = "Sonarr Test",
            kind = ArrServiceKind.SONARR,
        )
    }

    @AfterTest
    fun teardown() {
        server.shutdown()
    }

    private fun enqueueJson(body: String) {
        server.enqueue(MockResponse().setResponseCode(200).setBody(body))
    }

    private fun okhttp3.RequestBody.readUtf8(): String =
        Buffer().also { writeTo(it) }.readUtf8()

    @Test
    fun `radarr full info maps the manage projection`() = runTest {
        enqueueJson(
            """[{"id":7,"title":"Dune","tmdbId":693134,"monitored":true,"hasFile":true,"movieFileId":11,
                "qualityProfileId":4,"path":"/movies/Dune (2021)","minimumAvailability":"released",
                "movieFile":{"id":11,"size":17179869184.0,"quality":{"quality":{"name":"WEBDL-2160p","id":18}}}}]""",
        )

        val movie = radarr.getMovieFullInfo(radarrConn, 693134).getOrThrow()

        assertEquals("/api/v3/movie?tmdbId=693134", server.takeRequest().path)
        assertEquals(7, movie?.movieId)
        assertEquals(true, movie?.monitored)
        assertEquals(4, movie?.qualityProfileId)
        assertEquals("/movies/Dune (2021)", movie?.path)
        assertEquals(ArrMinimumAvailability.RELEASED, movie?.minimumAvailability)
        assertEquals(17179869184L, movie?.fileSizeBytes)
        assertEquals("WEBDL-2160p", movie?.quality)
    }

    @Test
    fun `radarr add posts the lookup row with the caller's choices`() = runTest {
        enqueueJson("""[{"title":"Dune","tmdbId":693134,"year":2021,"images":[{"coverType":"poster","remoteUrl":"http://img/p.jpg"}]}]""")
        enqueueJson("""{"id":9,"title":"Dune","tmdbId":693134,"monitored":true,"qualityProfileId":4,"path":"/movies/Dune (2021)"}""")

        val created = radarr.addMovie(
            radarrConn,
            ArrAddMovieRequest(
                tmdbId = 693134,
                qualityProfileId = 4,
                rootFolderPath = "/movies",
                monitored = true,
                minimumAvailability = ArrMinimumAvailability.IN_CINEMAS,
                searchForMovie = true,
            ),
        ).getOrThrow()

        assertEquals("/api/v3/movie/lookup?tmdbId=693134", server.takeRequest().path)
        val post = server.takeRequest()
        assertEquals("/api/v3/movie", post.path)
        val body = post.body.readUtf8()
        assertTrue(body.contains("\"tmdbId\":693134"), body)
        assertTrue(body.contains("\"qualityProfileId\":4"), body)
        assertTrue(body.contains("\"rootFolderPath\":\"/movies\""), body)
        assertTrue(body.contains("\"minimumAvailability\":\"inCinemas\""), body)
        assertTrue(body.contains("\"searchForMovie\":true"), body)
        assertTrue(body.contains("http://img/p.jpg"), body)
        assertEquals(9, created.movieId)
    }

    @Test
    fun `radarr update GET-modify-PUTs and re-reads`() = runTest {
        enqueueJson("""{"id":7,"title":"Dune","tmdbId":693134,"monitored":false,"qualityProfileId":1,"minimumAvailability":"announced"}""")
        server.enqueue(MockResponse().setResponseCode(200).setBody("{}"))
        enqueueJson("""{"id":7,"title":"Dune","tmdbId":693134,"monitored":true,"qualityProfileId":1,"minimumAvailability":"announced"}""")

        val updated = radarr.updateMovie(
            radarrConn, movieId = 7, monitored = true,
        ).getOrThrow()

        assertEquals("/api/v3/movie/7", server.takeRequest().path)
        val put = server.takeRequest()
        assertEquals("PUT", put.method)
        assertEquals("/api/v3/movie/7", put.path)
        val body = put.body.readUtf8()
        assertTrue(body.contains("\"monitored\":true"), body)
        assertTrue(body.contains("\"qualityProfileId\":1"), body)
        assertEquals("/api/v3/movie/7", server.takeRequest().path)
        assertEquals(true, updated.monitored)
    }

    @Test
    fun `root folders and quality profiles decode`() = runTest {
        enqueueJson("""[{"id":1,"path":"/movies","accessible":true,"freeSpace":500000000000.0},{"id":2,"path":"/movies4k","accessible":false}]""")

        val folders = radarr.getRootFolders(radarrConn).getOrThrow()

        assertEquals("/api/v3/rootfolder", server.takeRequest().path)
        assertEquals(2, folders.size)
        assertEquals("/movies", folders[0].path)
        assertEquals(500000000000L, folders[0].freeSpaceBytes)
        assertEquals(false, folders[1].accessible)

        enqueueJson("""[{"id":4,"name":"HD-1080p"},{"id":5,"name":"Ultra-HD"}]""")
        val profiles = sonarr.getQualityProfiles(sonarrConn).getOrThrow()

        assertEquals("/api/v3/qualityprofile", server.takeRequest().path)
        assertEquals(listOf("HD-1080p", "Ultra-HD"), profiles.map { it.name })
    }

    @Test
    fun `sonarr add filters the lookup by tvdb client-side`() = runTest {
        enqueueJson("""[{"title":"Wrong Show","tvdbId":999},{"title":"Right Show","tvdbId":121361}]""")
        enqueueJson("""{"id":3,"title":"Right Show","tvdbId":121361,"monitored":true,"qualityProfileId":2,"path":"/tv/Right Show","seriesType":"anime"}""")

        val created = sonarr.addSeries(
            sonarrConn,
            ArrAddSeriesRequest(
                tvdbId = 121361,
                qualityProfileId = 2,
                rootFolderPath = "/tv",
                monitored = true,
                seasonFolder = false,
                seriesType = ArrSeriesType.ANIME,
                searchForMissingEpisodes = true,
            ),
        ).getOrThrow()

        assertEquals("/api/v3/series/lookup?tvdbId=121361", server.takeRequest().path)
        val post = server.takeRequest()
        assertEquals("/api/v3/series", post.path)
        val body = post.body.readUtf8()
        assertTrue(body.contains("\"title\":\"Right Show\""), body)
        assertTrue(body.contains("\"seasonFolder\":false"), body)
        assertTrue(body.contains("\"seriesType\":\"anime\""), body)
        assertTrue(body.contains("\"searchForMissingEpisodes\":true"), body)
        assertEquals(3, created.id)
        assertEquals(ArrSeriesType.ANIME, created.seriesType)
    }

    @Test
    fun `bridge-routed server rewrites to the plugin proxy with the jellyfin token`() = runTest {
        val bridge = ArrBridge(
            jellyfinBaseUrl = { server.url("/").toString() },
            jellyfinToken = { "jelly-token" },
        )
        val bridged = RadarrApiClientImpl(OkHttpClient(), bridge)
        val pluginConn = radarrConn.copy(apiKey = "", viaPluginServerId = "3")
        enqueueJson("""{"records":[]}""")

        val result = bridged.getQueue(pluginConn)

        assertTrue(result.isSuccess)
        val request = server.takeRequest()
        assertEquals("/jellyplay/arr/3/queue?includeMovie=true", request.path)
        assertEquals("MediaBrowser Token=\"jelly-token\"", request.getHeader("Authorization"))
        assertNull(request.getHeader("X-Api-Key"))
    }

    @Test
    fun `direct server keeps the api v3 join and api key header`() = runTest {
        val bridge = ArrBridge(
            jellyfinBaseUrl = { server.url("/").toString() },
            jellyfinToken = { "jelly-token" },
        )
        val bridged = RadarrApiClientImpl(OkHttpClient(), bridge)
        enqueueJson("""{"records":[]}""")

        val result = bridged.getQueue(radarrConn)

        assertTrue(result.isSuccess)
        val request = server.takeRequest()
        assertEquals("/api/v3/queue?includeMovie=true", request.path)
        assertEquals("key", request.getHeader("X-Api-Key"))
        assertNull(request.getHeader("Authorization"))
    }
}

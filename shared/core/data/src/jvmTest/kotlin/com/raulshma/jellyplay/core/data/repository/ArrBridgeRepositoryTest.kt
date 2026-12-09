package com.raulshma.jellyplay.core.data.repository

import com.raulshma.jellyplay.core.datastore.ArrPreferencesStore
import com.raulshma.jellyplay.core.model.arr.ArrAddMovieRequest
import com.raulshma.jellyplay.core.model.arr.ArrMinimumAvailability
import com.raulshma.jellyplay.core.model.arr.ArrMovieResolution
import com.raulshma.jellyplay.core.model.arr.ArrPathMapping
import com.raulshma.jellyplay.core.model.arr.ArrPreferences
import com.raulshma.jellyplay.core.model.arr.ArrRelease
import com.raulshma.jellyplay.core.model.arr.ArrServerConfig
import com.raulshma.jellyplay.core.model.arr.ArrServiceKind
import com.raulshma.jellyplay.core.model.arr.ArrTitleStatus
import com.raulshma.jellyplay.core.network.api.JellyPlayArrRoutes
import com.raulshma.jellyplay.core.network.arr.RadarrApiClient
import com.raulshma.jellyplay.core.network.arr.SonarrApiClient
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Wave 2.3 repository pins: the bridge-first server merge (bridge instances
 * shadow their direct twins, distinct direct servers still join), the
 * title-status fold with path-mapping translation, and the media-keyed
 * release resolution's not-tracked failure.
 */
class ArrBridgeRepositoryTest {

    private val radarrApiClient: RadarrApiClient = mockk(relaxed = true)
    private val sonarrApiClient: SonarrApiClient = mockk(relaxed = true)
    private val seerrServiceDirectory: SeerrServiceDirectory = mockk(relaxed = true)
    private val arrPreferencesStore: ArrPreferencesStore = mockk(relaxed = true)
    private val pluginArrRoutes: JellyPlayArrRoutes = mockk(relaxed = true)

    private val testScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @BeforeTest
    fun setup() {
        every { arrPreferencesStore.preferences } returns MutableStateFlow(ArrPreferences(useSeerrDiscovery = false))
        coEvery { pluginArrRoutes.getPluginArrServers() } returns Result.success(emptyList())
        coEvery { pluginArrRoutes.getArrPathMappings() } returns Result.success(emptyList())
    }

    private fun repository() = ArrRepositoryImpl(
        radarrApiClient, sonarrApiClient, seerrServiceDirectory, arrPreferencesStore, testScope,
        pluginArrRoutes = pluginArrRoutes,
    )

    private fun bridgeServer(id: Long, baseUrl: String) = ArrServerConfig(
        id = "plugin:$id",
        baseUrl = baseUrl,
        apiKey = "",
        name = "Bridge Radarr",
        kind = ArrServiceKind.RADARR,
        viaPluginServerId = id.toString(),
    )

    @Test
    fun `bridge servers merge first and shadow their direct twins`() = runTest {
        val bridge = bridgeServer(3, "https://radarr.local:7878")
        val manualTwin = ArrServerConfig(
            id = "manual-x", baseUrl = "https://radarr.local:7878", apiKey = "manual-key",
            name = "Manual Twin", kind = ArrServiceKind.RADARR, isManual = true,
        )
        val manualOther = manualTwin.copy(id = "manual-y", baseUrl = "https://radarr4k.local:7878")
        every { arrPreferencesStore.preferences } returns MutableStateFlow(
            ArrPreferences(useSeerrDiscovery = false, manualServers = listOf(manualTwin, manualOther)),
        )
        coEvery { pluginArrRoutes.getPluginArrServers() } returns Result.success(listOf(bridge))

        val summary = repository().resolveServers().getOrThrow()

        // Bridge instance wins the twin's slot; the distinct manual server still joins.
        assertEquals(listOf("plugin:3", "manual-y"), summary.radarrServers.map { it.id })
        assertEquals("3", summary.radarrServers[0].viaPluginServerId)
    }

    @Test
    fun `bridge fetch failure falls back to the direct merge`() = runTest {
        coEvery { pluginArrRoutes.getPluginArrServers() } returns Result.failure(Exception("plugin down"))
        val manual = ArrServerConfig(
            id = "manual-x", baseUrl = "https://radarr.local:7878", apiKey = "k",
            name = "Manual", kind = ArrServiceKind.RADARR, isManual = true,
        )
        every { arrPreferencesStore.preferences } returns MutableStateFlow(
            ArrPreferences(useSeerrDiscovery = false, manualServers = listOf(manual)),
        )

        val summary = repository().resolveServers().getOrThrow()

        assertEquals(listOf(manual), summary.radarrServers)
    }

    @Test
    fun `title status folds tracked untracked and mapped paths`() = runTest {
        val tracked = bridgeServer(3, "https://radarr.local:7878")
        val untracked = tracked.copy(
            id = "plugin:4", viaPluginServerId = "4", name = "Second",
            baseUrl = "https://radarr2.local:7878",
        )
        coEvery { pluginArrRoutes.getPluginArrServers() } returns Result.success(listOf(tracked, untracked))
        coEvery { pluginArrRoutes.getArrPathMappings() } returns Result.success(
            listOf(ArrPathMapping(serverId = "3", jellyfinPath = "/media/movies", arrPath = "/movies")),
        )
        val movie = ArrMovieResolution(
            serverId = "plugin:3", movieId = 7, title = "Dune", monitored = true,
            hasFile = true, movieFileId = 1, fileSizeBytes = 1000L, path = "/movies/Dune (2021)",
        )
        coEvery { radarrApiClient.getMovieFullInfo(tracked, 693134) } returns Result.success(movie)
        coEvery { radarrApiClient.getMovieFullInfo(untracked, 693134) } returns Result.success(null)

        val rows = repository().titleStatus(ArrServiceKind.RADARR, tmdbId = 693134).getOrThrow()

        assertEquals(2, rows.size)
        assertEquals(ArrTitleStatus.DOWNLOADED, rows[0].state)
        assertEquals("/media/movies/Dune (2021)", rows[0].path)
        assertEquals("/movie/7", rows[0].webPath)
        assertEquals(ArrTitleStatus.UNTRACKED, rows[1].state)
    }

    @Test
    fun `media keyed release search tags rows and fails actionable when untracked`() = runTest {
        val server = bridgeServer(3, "https://radarr.local:7878")
        coEvery { pluginArrRoutes.getPluginArrServers() } returns Result.success(listOf(server))
        val movie = ArrMovieResolution(
            serverId = server.id, movieId = 7, title = "Dune", monitored = true, hasFile = false,
        )
        coEvery { radarrApiClient.getMovieFullInfo(server, 693134) } returns Result.success(movie)
        coEvery { radarrApiClient.searchReleases(server, 7) } returns Result.success(
            listOf(ArrRelease(guid = "g1", indexerId = 1, title = "Dune.2021.1080p.WEBDL")),
        )

        val repo = repository()
        val rows = repo.searchReleasesForMovie(693134).getOrThrow()
        assertEquals("plugin:3", rows[0].serverId)

        coEvery { radarrApiClient.getMovieFullInfo(server, 693134) } returns Result.success(null)
        val failure = repo.searchReleasesForMovie(693134).exceptionOrNull()
        assertTrue(failure?.message?.contains("isn't tracked") == true, "was: ${failure?.message}")
    }

    @Test
    fun `add movie targets the first resolved server and fails without one`() = runTest {
        val request = ArrAddMovieRequest(
            tmdbId = 693134, qualityProfileId = 4, rootFolderPath = "/movies",
            minimumAvailability = ArrMinimumAvailability.RELEASED,
        )
        val missing = repository().addMovie(request)
        assertTrue(missing.isFailure)

        val server = bridgeServer(3, "https://radarr.local:7878")
        coEvery { pluginArrRoutes.getPluginArrServers() } returns Result.success(listOf(server))
        val created = ArrMovieResolution(
            serverId = server.id, movieId = 9, title = "Dune", monitored = true, hasFile = false,
        )
        coEvery { radarrApiClient.addMovie(server, request) } returns Result.success(created)

        assertEquals(created, repository().addMovie(request).getOrThrow())
    }
}

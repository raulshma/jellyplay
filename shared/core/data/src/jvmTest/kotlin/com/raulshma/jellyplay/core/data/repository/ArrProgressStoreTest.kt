package com.raulshma.jellyplay.core.data.repository

import com.raulshma.jellyplay.core.data.session.JellyPlayPluginStatusStore
import com.raulshma.jellyplay.core.model.arr.ArrBridgeExternalServer
import com.raulshma.jellyplay.core.model.ArrItemProgress
import com.raulshma.jellyplay.core.model.arr.ArrPathMapping
import com.raulshma.jellyplay.core.model.arr.ArrServerConfig
import com.raulshma.jellyplay.core.model.JellyPlayPluginStatus
import com.raulshma.jellyplay.core.model.arr.ShokoCalendarEpisode
import com.raulshma.jellyplay.core.model.progressFor
import com.raulshma.jellyplay.core.network.api.JellyPlayArrProbe
import com.raulshma.jellyplay.core.network.api.JellyPlayArrRoutes
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Wave 3.6 store: refresh merges by key, finished downloads leave the map, gate closed = untouched. */
class ArrProgressStoreTest {

    private class FakeArrRoutes(
        var rows: List<ArrItemProgress>,
    ) : JellyPlayArrRoutes {
        var calls = 0

        override suspend fun getArrProgress(keys: List<String>): Result<List<ArrItemProgress>> {
            calls++
            return Result.success(rows.filter { it.key in keys })
        }

        override suspend fun getPluginArrServers(): Result<List<ArrServerConfig>> = Result.success(emptyList())
        override suspend fun getPluginExternalServers(): Result<List<ArrBridgeExternalServer>> = Result.success(emptyList())
        override suspend fun getArrPathMappings(): Result<List<ArrPathMapping>> = Result.success(emptyList())
        override suspend fun getShokoEpisodes(pluginServerId: String, from: String, to: String): Result<List<ShokoCalendarEpisode>> =
            Result.success(emptyList())

        override suspend fun probeArrServer(pluginServerId: String): Result<JellyPlayArrProbe> =
            Result.success(JellyPlayArrProbe(0, reachable = true))
    }

    private fun store(routes: FakeArrRoutes?, available: Boolean = true): ArrProgressStoreImpl {
        val statusStore = mockk<JellyPlayPluginStatusStore> {
            every { status } returns MutableStateFlow(
                if (available) JellyPlayPluginStatus.AVAILABLE else JellyPlayPluginStatus.UNAVAILABLE,
            )
            every { hasFeature(any()) } returns available
            coEvery { ensureAvailable() } returns available
        }
        return ArrProgressStoreImpl(
            routes = routes,
            statusStore = statusStore,
            featureGate = null,
            eventsRepository = null,
            scope = null,
        )
    }

    @Test
    fun refresh_MergesAndDropsFinished() = runBlocking {
        val routes = FakeArrRoutes(
            listOf(
                ArrItemProgress("tmdb:1", fraction = 0.5f, state = "downloading", kind = "radarr"),
                ArrItemProgress("tmdb:2", fraction = 0.9f, state = "downloading", kind = "radarr"),
            ),
        )
        val store = store(routes)
        store.refresh(listOf("tmdb:1", "tmdb:2"))
        assertEquals(0.5f, store.progress.value.progressFor(tmdbId = "1", tvdbId = null)?.fraction)

        // tmdb:1 finishes (absent from the next pull) → leaves the map.
        routes.rows = listOf(ArrItemProgress("tmdb:2", fraction = 0.95f, state = "downloading", kind = "radarr"))
        store.refresh(listOf("tmdb:1", "tmdb:2"))
        assertNull(store.progress.value["tmdb:1"])
        assertEquals(0.95f, store.progress.value["tmdb:2"]?.fraction)
    }

    @Test
    fun refresh_GatedOff_NeverCallsRoutes() = runBlocking {
        val routes = FakeArrRoutes(listOf(ArrItemProgress("tmdb:1", fraction = 0.5f)))
        val store = store(routes, available = false)
        store.refresh(listOf("tmdb:1"))
        assertTrue(store.progress.value.isEmpty())
        assertEquals(0, routes.calls)
    }

    @Test
    fun refresh_EmptyKeys_NoUpstreamCall() = runBlocking {
        val routes = FakeArrRoutes(emptyList())
        val store = store(routes)
        store.refresh(emptyList())
        assertEquals(0, routes.calls)
    }
}

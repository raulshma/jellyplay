package com.raulshma.jellyplay.core.data.repository

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.raulshma.jellyplay.core.data.session.JellyPlayPluginStatusStore
import com.raulshma.jellyplay.core.model.LiveSession
import com.raulshma.jellyplay.core.model.Branding
import com.raulshma.jellyplay.core.model.JellyPlayPluginStatus
import com.raulshma.jellyplay.core.network.api.JellyPlayOpsRoutes
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import java.nio.file.Files
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import okio.Path.Companion.toPath

/** Wave 4.4 repositories + cache coordinator: gated reads, epoch compare/wipe, live broadcast wipe. */
class OpsRepositoriesTest {

    private class FakeRoutes : JellyPlayOpsRoutes {
        var branding = Branding(enabled = true, logoUrl = "https://x/logo.svg", serverName = "Mine")
        var sessions: List<LiveSession>? = listOf(
            LiveSession(userName = "Kai", itemName = "Film", progressPercent = 42),
        )
        var epoch = 3L
        var invalidations = 0
        val recordedEvents = mutableListOf<String>()

        override suspend fun getBranding(): Result<Branding?> = Result.success(branding)
        override suspend fun getPublicBranding(serverAddress: String?): Result<Branding?> = Result.success(branding)
        override suspend fun setBranding(branding: Branding): Result<Branding> {
            this.branding = branding
            return Result.success(branding)
        }
        override suspend fun getLiveSessions(): Result<List<LiveSession>?> = Result.success(sessions)
        override suspend fun getCacheEpoch(): Result<Long?> = Result.success(epoch)
        override suspend fun invalidateCache(): Result<Long> {
            invalidations++
            epoch += 1
            return Result.success(epoch)
        }
        override suspend fun getWhatsNew(): Result<List<com.raulshma.jellyplay.core.model.AdminWhatsNewEntry>> =
            Result.success(emptyList())
        override suspend fun getUsagePreview(): Result<com.raulshma.jellyplay.core.model.UsagePreview?> =
            Result.success(null)
        override suspend fun sendUsage(): Result<Boolean> = Result.success(false)
        override suspend fun recordUsageEvent(name: String): Result<Unit> {
            recordedEvents += name
            return Result.success(Unit)
        }
    }

    private lateinit var scope: CoroutineScope
    private lateinit var dataStoreFile: okio.Path

    private fun statusStore(available: Boolean = true) = mockk<JellyPlayPluginStatusStore> {
        every { status } returns MutableStateFlow(
            if (available) JellyPlayPluginStatus.AVAILABLE else JellyPlayPluginStatus.UNAVAILABLE,
        )
        every { hasFeature(any()) } returns available
        coEvery { ensureAvailable() } returns available
    }

    @Before
    fun setup() {
        scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val tempDir = Files.createTempDirectory("ops-repos-test").toFile()
        dataStoreFile = java.io.File(tempDir, "ops.preferences_pb").absolutePath.toPath()
    }

    @After
    fun teardown() {
        scope.cancel()
        dataStoreFile.toFile().delete()
    }

    @Test
    fun branding_PublicProbeAndAuthedMirror() = runBlocking {
        val routes = FakeRoutes()
        val repo = BrandingRepositoryImpl(routes = routes, statusStore = statusStore())
        val pub = repo.refreshPublic("http://server:8096")
        assertEquals("Mine", pub?.serverName)
        repo.refresh()
        assertEquals("Mine", repo.branding.value.serverName)
        assertTrue(repo.setBranding(Branding(enabled = false)))
        assertFalse(repo.branding.value.enabled)
    }

    @Test
    fun branding_GatedOffAuthedReadsStayDefaultButPublicStillAnswers() = runBlocking {
        val routes = FakeRoutes()
        val repo = BrandingRepositoryImpl(routes = routes, statusStore = statusStore(available = false))
        repo.refresh()
        assertFalse(repo.branding.value.enabled)
        // The anonymous probe is intentionally ungated (login decoration).
        assertEquals("Mine", repo.refreshPublic(null)?.serverName)
    }

    @Test
    fun activeStreams_GatedRead() = runBlocking {
        val routes = FakeRoutes()
        val open = ActiveStreamsRepositoryImpl(routes = routes, statusStore = statusStore())
        assertEquals(1, open.refresh()?.size)
        val closed = ActiveStreamsRepositoryImpl(routes = routes, statusStore = statusStore(available = false))
        assertNull(closed.refresh())
    }

    @Test
    fun coordinator_WipesOnEpochAdvanceAndBroadcast() = runBlocking {
        val routes = FakeRoutes()
        val ops = OpsRepositoryImpl(routes = routes, statusStore = statusStore())
        var wipes = 0
        val invalidator = MediaCacheInvalidator { wipes++ }
        val events = MutableSharedFlow<JellyPlayPluginEvent>(extraBufferCapacity = 4)
        val dataStore = PreferenceDataStoreFactory.createWithPath(
            scope = scope,
            produceFile = { dataStoreFile },
        )
        // Server epoch (3) is ahead of the persisted floor (-1): startup wipe.
        CacheInvalidationCoordinator(
            opsRepository = ops,
            invalidator = invalidator,
            events = events,
            dataStore = dataStore,
            scope = scope,
        )
        repeat(50) {
            if (wipes > 0) return@repeat
            delay(50)
        }
        assertEquals(1, wipes)

        events.emit(JellyPlayPluginEvent.CacheInvalidated(epoch = 4))
        repeat(50) {
            if (wipes > 1) return@repeat
            delay(50)
        }
        assertEquals(2, wipes)

        // Stale broadcasts do not re-wipe.
        events.emit(JellyPlayPluginEvent.CacheInvalidated(epoch = 2))
        delay(150)
        assertEquals(2, wipes)
    }
}

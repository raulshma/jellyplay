package com.raulshma.jellyplay.core.data.repository

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.raulshma.jellyplay.core.data.session.JellyPlayPluginStatusStore
import com.raulshma.jellyplay.core.model.CatchUpAction
import com.raulshma.jellyplay.core.model.CatchUpEntry
import com.raulshma.jellyplay.core.model.CatchUpSummary
import com.raulshma.jellyplay.core.model.JellyPlayPluginStatus
import com.raulshma.jellyplay.core.network.api.JellyPlayCatchUpRoutes
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import java.nio.file.Files
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import okio.Path.Companion.toPath

/**
 * Wave 4.3 repository: local dismissed mirror first, gated server log,
 * union dismissed set, undo pops both tiers.
 */
class CatchUpRepositoryTest {

    private class FakeRoutes : JellyPlayCatchUpRoutes {
        val log = mutableListOf<Triple<String, CatchUpAction, String?>>()

        override suspend fun recordCatchUp(itemId: String, action: CatchUpAction, itemName: String?): Result<Unit> {
            log += Triple(itemId, action, itemName)
            return Result.success(Unit)
        }

        override suspend fun undoCatchUp(): Result<Unit> {
            if (log.isNotEmpty()) log.removeAt(log.lastIndex)
            return Result.success(Unit)
        }

        override suspend fun getCatchUpDismissed(): Result<List<String>?> =
            Result.success(log.filter { it.second == CatchUpAction.DISMISSED }.map { it.first })

        override suspend fun getCatchUpFeed(
            userId: String?,
            action: CatchUpAction?,
            search: String?,
            since: Long?,
            limit: Int,
        ): Result<List<CatchUpEntry>?> = Result.success(emptyList())

        override suspend fun getCatchUpSummary(): Result<CatchUpSummary?> = Result.success(CatchUpSummary())
    }

    private lateinit var scope: CoroutineScope
    private lateinit var dataStoreFile: okio.Path
    private lateinit var dataStore: androidx.datastore.core.DataStore<androidx.datastore.preferences.core.Preferences>
    private lateinit var routes: FakeRoutes
    private lateinit var repo: CatchUpRepositoryImpl

    private fun statusStore(available: Boolean = true) = mockk<JellyPlayPluginStatusStore> {
        every { status } returns MutableStateFlow(
            if (available) JellyPlayPluginStatus.AVAILABLE else JellyPlayPluginStatus.UNAVAILABLE,
        )
        every { hasFeature(any()) } returns available
        coEvery { ensureAvailable() } returns available
    }

    private fun buildRepo(available: Boolean = true): CatchUpRepositoryImpl {
        return CatchUpRepositoryImpl(
            routes = routes,
            statusStore = statusStore(available),
            featureGate = null,
            libraryApiClient = null,
            dataStore = dataStore,
            scope = scope,
        )
    }

    @Before
    fun setup() {
        scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val tempDir = Files.createTempDirectory("catchup-repo-test").toFile()
        dataStoreFile = java.io.File(tempDir, "catchup.preferences_pb").absolutePath.toPath()
        dataStore = PreferenceDataStoreFactory.createWithPath(
            scope = scope,
            produceFile = { dataStoreFile },
        )
        routes = FakeRoutes()
        repo = buildRepo()
    }

    @After
    fun teardown() {
        scope.cancel()
        dataStoreFile.toFile().delete()
    }

    @Test
    fun record_DismissMirrorsLocallyAndLogsServer() = runBlocking {
        assertTrue(repo.record("a", CatchUpAction.DISMISSED, "Film A"))
        assertEquals(listOf("a"), repo.localDismissed.value)
        assertEquals(1, routes.log.size)

        assertTrue(repo.record("b", CatchUpAction.WATCHED, "Film B"))
        assertEquals(listOf("a"), repo.localDismissed.value)

        val dismissed = repo.dismissedIds()
        assertTrue("a" in dismissed)
        assertFalse("b" in dismissed)
    }

    @Test
    fun gatedOff_KeepsLocalMirrorOnly() = runBlocking {
        val gated = buildRepo(available = false)
        assertTrue(gated.record("a", CatchUpAction.DISMISSED, "Film A"))
        assertEquals(listOf("a"), gated.localDismissed.value)
        assertTrue(routes.log.isEmpty())
        assertEquals(setOf("a"), gated.dismissedIds())
    }

    @Test
    fun undo_PopsMirrorAndServer() = runBlocking {
        repo.record("a", CatchUpAction.DISMISSED, "Film A")
        repo.record("b", CatchUpAction.DISMISSED, "Film B")
        assertEquals(listOf("a", "b"), repo.localDismissed.value)

        assertTrue(repo.undo())
        assertEquals(listOf("a"), repo.localDismissed.value)
        assertEquals(1, routes.log.size)

        assertTrue(repo.undo())
        assertTrue(repo.localDismissed.value.isEmpty())
    }

    @Test
    fun persistence_RestoresDismissedMirror() = runBlocking {
        repo.record("a", CatchUpAction.DISMISSED, "Film A")
        repo.record("b", CatchUpAction.DISMISSED, "Film B")

        val restored = buildRepo()
        repeat(50) {
            if (restored.localDismissed.value.isNotEmpty()) return@repeat
            delay(50)
        }
        assertEquals(listOf("a", "b"), restored.localDismissed.value)
    }

    @Test
    fun sampleDeck_NullClientDegradesToEmpty() = runBlocking {
        assertEquals(emptyList<com.raulshma.jellyplay.core.model.MediaItem>(), repo.sampleDeck(
            com.raulshma.jellyplay.core.model.CatchUpDeckFilters(),
        ).getOrDefault(emptyList()))
    }
}

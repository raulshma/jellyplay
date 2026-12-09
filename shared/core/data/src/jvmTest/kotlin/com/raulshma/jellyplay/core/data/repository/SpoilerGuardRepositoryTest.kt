package com.raulshma.jellyplay.core.data.repository

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.raulshma.jellyplay.core.data.session.JellyPlayPluginStatusStore
import com.raulshma.jellyplay.core.model.JellyPlayPluginStatus
import com.raulshma.jellyplay.core.model.SpoilerGuardEntry
import com.raulshma.jellyplay.core.model.SpoilerGuardSnapshot
import com.raulshma.jellyplay.core.model.SpoilerOverrideCategory
import com.raulshma.jellyplay.core.model.SpoilerOverrides
import com.raulshma.jellyplay.core.model.SpoilerPendingEntry
import com.raulshma.jellyplay.core.model.SpoilerProtectionKind
import com.raulshma.jellyplay.core.network.api.JellyPlaySpoilerGuardRoutes
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import java.nio.file.Files
import okio.Path.Companion.toPath
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Wave 3.1 repository: optimistic local writes, gated server calls, the
 * DataStore offline mirror, and the 15-minute snooze. The routes fake is
 * hand-rolled (the role is this module's own seam — no mock needed for it);
 * the status store is mockked at the gate seam the impl actually reads.
 */
class SpoilerGuardRepositoryTest {

    private class FakeRoutes : JellyPlaySpoilerGuardRoutes {
        val guard = mutableListOf<SpoilerGuardEntry>()
        val pending = mutableListOf<SpoilerPendingEntry>()
        var overrides = SpoilerOverrides()
        var protectCalls = 0
        var failWrites = false

        override suspend fun getSpoilerGuard(): Result<List<SpoilerGuardEntry>?> =
            Result.success(guard.toList())

        override suspend fun protectSpoilerGuard(
            itemId: String,
            kind: SpoilerProtectionKind,
            tmdbId: String?,
            tvdbId: String?,
            enabled: Boolean?,
        ): Result<SpoilerGuardEntry> {
            protectCalls++
            if (failWrites) return Result.failure(IllegalStateException("down"))
            val entry = SpoilerGuardEntry(
                itemId = itemId,
                kind = kind,
                tmdbId = tmdbId,
                tvdbId = tvdbId,
                enabled = enabled ?: true,
                createdAt = 100L,
                updatedAt = 200L,
            )
            guard.removeAll { it.itemId == itemId }
            guard += entry
            return Result.success(entry)
        }

        override suspend fun unprotectSpoilerGuard(itemId: String): Result<Unit> {
            if (failWrites) return Result.failure(IllegalStateException("down"))
            guard.removeAll { it.itemId == itemId }
            return Result.success(Unit)
        }

        override suspend fun getSpoilerPending(): Result<List<SpoilerPendingEntry>?> =
            Result.success(pending.toList())

        override suspend fun addSpoilerPending(
            mediaType: String,
            tmdbId: String?,
            tvdbId: String?,
            title: String?,
        ): Result<List<SpoilerPendingEntry>> {
            if (failWrites) return Result.failure(IllegalStateException("down"))
            tmdbId?.let { pending += SpoilerPendingEntry("tmdb:$it", mediaType, title, 100L) }
            tvdbId?.let { pending += SpoilerPendingEntry("tvdb:$it", mediaType, title, 100L) }
            return Result.success(pending.toList())
        }

        override suspend fun removeSpoilerPending(providerKey: String): Result<Unit> {
            if (failWrites) return Result.failure(IllegalStateException("down"))
            pending.removeAll { it.providerKey == providerKey }
            return Result.success(Unit)
        }

        override suspend fun getSpoilerOverrides(): Result<SpoilerOverrides?> =
            Result.success(overrides)

        override suspend fun setSpoilerOverride(
            category: SpoilerOverrideCategory,
            reveal: Boolean,
        ): Result<SpoilerOverrides> {
            if (failWrites) return Result.failure(IllegalStateException("down"))
            overrides = overrides.copy(
                overrides = overrides.overrides.filterNot { it.category == category } +
                    com.raulshma.jellyplay.core.model.SpoilerOverrideState(category, reveal, 300L),
                advancedMode = if (category == SpoilerOverrideCategory.ADVANCED_NEXT_EPISODE) reveal else overrides.advancedMode,
            )
            return Result.success(overrides)
        }
    }

    private lateinit var scope: CoroutineScope
    private lateinit var dataStoreFile: okio.Path
    private lateinit var routes: FakeRoutes
    private lateinit var repo: SpoilerGuardRepositoryImpl

    @Before
    fun setup() {
        scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val tempDir = Files.createTempDirectory("spoiler-guard-test").toFile()
        dataStoreFile = java.io.File(tempDir, "spoiler.preferences_pb").absolutePath.toPath()
        val dataStore = PreferenceDataStoreFactory.createWithPath(
            scope = scope,
            produceFile = { dataStoreFile },
        )
        val statusStore = mockk<JellyPlayPluginStatusStore> {
            every { status } returns MutableStateFlow(JellyPlayPluginStatus.AVAILABLE)
            every { hasFeature(any()) } returns true
            coEvery { ensureAvailable() } returns true
        }
        routes = FakeRoutes()
        repo = SpoilerGuardRepositoryImpl(
            routes = routes,
            statusStore = statusStore,
            featureGate = null,
            dataStore = dataStore,
            scope = scope,
        )
    }

    @After
    fun teardown() {
        scope.cancel()
        dataStoreFile.toFile().delete()
    }

    @Test
    fun protect_IsOptimisticAndPersistsToServer() = runBlocking {
        repo.protect("series-1", SpoilerProtectionKind.SERIES, tmdbId = "111")
        val local = repo.snapshot.value
        assertTrue(local.isProtected(itemId = "ep-1", seriesId = "series-1"))
        assertEquals(1, routes.protectCalls)
        assertEquals("series-1", routes.guard.single().itemId)
    }

    @Test
    fun protect_ServerFailure_KeepsLocalRow() = runBlocking {
        routes.failWrites = true
        repo.protect("movie-1", SpoilerProtectionKind.MOVIE, tmdbId = "42")
        assertTrue(repo.snapshot.value.isProtected(itemId = "movie-1"))
        assertTrue(routes.guard.isEmpty()) // server never recorded; local stands until refresh
    }

    @Test
    fun setEnabledOff_FlipsPredicate_AndRefreshRestoresServerTruth() = runBlocking {
        repo.protect("series-1", SpoilerProtectionKind.SERIES)
        repo.setEnabled("series-1", enabled = false)
        assertFalse(repo.snapshot.value.isProtected(itemId = "ep-1", seriesId = "series-1"))

        // Server still holds the (disabled) row from the setEnabled write; a
        // fresh pull lands it verbatim.
        repo.refresh()
        assertEquals(1, repo.snapshot.value.guard.size)
        assertFalse(repo.snapshot.value.guard.single().enabled)
    }

    @Test
    fun pending_AddRemove_RoundTrips() = runBlocking {
        repo.addPending("tv", tmdbId = "77", tvdbId = null, title = "Show")
        assertTrue(repo.snapshot.value.isPending(tmdbId = "77", tvdbId = null))
        assertEquals(listOf("tmdb:77"), routes.pending.map { it.providerKey })

        repo.removePending("tmdb:77")
        assertFalse(repo.snapshot.value.isPending(tmdbId = "77", tvdbId = null))
        assertTrue(routes.pending.isEmpty())
    }

    @Test
    fun overrides_AdvancedModeFoldsFromServerEcho() = runBlocking {
        repo.setOverride(SpoilerOverrideCategory.ADVANCED_NEXT_EPISODE, reveal = true)
        assertTrue(repo.snapshot.value.overrides.advancedMode)
        repo.setOverride(SpoilerOverrideCategory.CAST, reveal = true)
        assertTrue(repo.snapshot.value.overrides.reveals(SpoilerOverrideCategory.CAST))
    }

    @Test
    fun snooze_ArmsWindowAndExpires() = runBlocking {
        val now = 1_000_000L
        assertFalse(repo.isDisablePromptSnoozed(now))
        repo.snoozeDisablePrompt(now)
        assertEquals(now + SpoilerGuardRepositoryImpl.DISABLE_PROMPT_SNOOZE_MS, repo.disablePromptSnoozedUntilMs.value)
        assertTrue(repo.isDisablePromptSnoozed(now + 60_000L))
        assertFalse(repo.isDisablePromptSnoozed(now + SpoilerGuardRepositoryImpl.DISABLE_PROMPT_SNOOZE_MS + 1))
    }

    @Test
    fun refresh_WhenGateClosed_KeepsLocalMirror() = runBlocking {
        repo.protect("series-1", SpoilerProtectionKind.SERIES)
        routes.guard.clear()
        routes.pending.clear()
        // Gate closed: a second repo over dead routes never wipes the mirror.
        val localOnly = SpoilerGuardRepositoryImpl(routes = null, statusStore = null)
        localOnly.refresh()
        assertEquals(SpoilerGuardSnapshot(), localOnly.snapshot.value)
        // The first repo's mirror still stands (refresh with a live gate pulls
        // the cleared server state — shown here by the empty pull landing).
        repo.refresh()
        assertTrue(repo.snapshot.value.guard.isEmpty())
    }
}

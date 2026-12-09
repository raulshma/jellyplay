package com.raulshma.jellyplay.core.data.repository

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.raulshma.jellyplay.core.data.session.JellyPlayPluginStatusStore
import com.raulshma.jellyplay.core.datastore.home.HomeDiscoverySlice
import com.raulshma.jellyplay.core.datastore.home.HomeDiscoveryStore
import com.raulshma.jellyplay.core.model.JellyPlayPluginStatus
import com.raulshma.jellyplay.core.model.HiddenContentEntry
import com.raulshma.jellyplay.core.model.HiddenScope
import com.raulshma.jellyplay.core.model.HiddenTargetType
import com.raulshma.jellyplay.core.network.api.JellyPlayHiddenContentRoutes
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import java.nio.file.Files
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
import okio.Path.Companion.toPath

/**
 * Wave 3.2 repository: local-first writes, gated server calls, scoped
 * unhide, the snooze window, and the one-time legacy migration
 * (hiddenCwItemIds → CONTINUE_WATCHING ITEM rows,
 * nextUpExcludedSeriesIds → NEXT_UP series rows).
 */
class HiddenContentRepositoryTest {

    private class FakeRoutes : JellyPlayHiddenContentRoutes {
        val entries = mutableListOf<HiddenContentEntry>()
        var failWrites = false

        override suspend fun getHiddenContent(scope: HiddenScope?): Result<List<HiddenContentEntry>?> =
            Result.success(entries.filter { scope == null || it.scope == scope })

        override suspend fun hideContent(
            itemId: String,
            targetType: HiddenTargetType,
            scope: HiddenScope,
            seriesId: String?,
        ): Result<HiddenContentEntry> {
            if (failWrites) return Result.failure(IllegalStateException("down"))
            val entry = HiddenContentEntry(itemId, targetType, scope, seriesId, createdAt = 100L)
            entries.removeAll { it.itemId == itemId && it.scope == scope }
            entries += entry
            return Result.success(entry)
        }

        override suspend fun unhideContent(itemId: String, scope: HiddenScope?): Result<Unit> {
            if (failWrites) return Result.failure(IllegalStateException("down"))
            entries.removeAll { it.itemId == itemId && (scope == null || it.scope == scope) }
            return Result.success(Unit)
        }

        override suspend fun clearHiddenContent(scope: HiddenScope?): Result<Int> {
            if (failWrites) return Result.failure(IllegalStateException("down"))
            val removed = entries.count { scope == null || it.scope == scope }
            entries.removeAll { scope == null || it.scope == scope }
            return Result.success(removed)
        }

        override suspend fun adminGetHiddenContent(userId: String, scope: HiddenScope?) =
            getHiddenContent(scope)

        override suspend fun adminHideContent(
            userId: String,
            itemId: String,
            targetType: HiddenTargetType,
            scope: HiddenScope,
            seriesId: String?,
        ) = hideContent(itemId, targetType, scope, seriesId)

        override suspend fun adminUnhideContent(userId: String, itemId: String, scope: HiddenScope?) =
            unhideContent(itemId, scope)

        override suspend fun adminClearHiddenContent(userId: String, scope: HiddenScope?) =
            clearHiddenContent(scope)
    }

    private lateinit var scope: CoroutineScope
    private lateinit var dataStoreFile: okio.Path
    private lateinit var routes: FakeRoutes
    private val homeSlice = MutableStateFlow(
        HomeDiscoverySlice(
            hiddenCwItemIds = setOf("cw-1", "cw-2"),
            nextUpExcludedSeriesIds = setOf("series-9"),
        ),
    )
    private lateinit var repo: HiddenContentRepositoryImpl

    @Before
    fun setup() {
        scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val tempDir = Files.createTempDirectory("hidden-content-test").toFile()
        dataStoreFile = java.io.File(tempDir, "hidden.preferences_pb").absolutePath.toPath()
        val dataStore = PreferenceDataStoreFactory.createWithPath(
            scope = scope,
            produceFile = { dataStoreFile },
        )
        val statusStore = mockk<JellyPlayPluginStatusStore> {
            every { status } returns MutableStateFlow(JellyPlayPluginStatus.AVAILABLE)
            every { hasFeature(any()) } returns true
            coEvery { ensureAvailable() } returns true
        }
        val homeDiscoveryStore = mockk<HomeDiscoveryStore> {
            every { homeDiscovery } returns homeSlice
        }
        routes = FakeRoutes()
        repo = HiddenContentRepositoryImpl(
            routes = routes,
            statusStore = statusStore,
            featureGate = null,
            dataStore = dataStore,
            scope = scope,
            homeDiscoveryStore = homeDiscoveryStore,
            preferencesEditor = null,
        )
    }

    @After
    fun teardown() {
        scope.cancel()
        dataStoreFile.toFile().delete()
    }

    @Test
    fun refresh_RunsLegacyMigrationOnce() = runBlocking {
        repo.refresh()
        val entries = repo.snapshot.value.entries
        assertEquals(3, entries.size)
        assertTrue(entries.any { it.itemId == "cw-1" && it.scope == HiddenScope.CONTINUE_WATCHING && it.targetType == HiddenTargetType.ITEM })
        assertTrue(entries.any { it.itemId == "series-9" && it.scope == HiddenScope.NEXT_UP && it.targetType == HiddenTargetType.SERIES })
        // Server received the migrated rows too.
        assertEquals(3, routes.entries.size)

        // Second refresh does not duplicate (flag persisted).
        repo.refresh()
        assertEquals(3, repo.snapshot.value.entries.size)
    }

    @Test
    fun hideUnhide_ScopedRoundTrip() = runBlocking {
        // Settle the init migration deterministically (refresh runs it inline).
        repo.refresh()
        repo.hide("movie-1", HiddenTargetType.MOVIE)
        assertTrue(repo.snapshot.value.isHidden(itemId = "movie-1"))
        repo.hide("ep-1", HiddenTargetType.EPISODE, HiddenScope.NEXT_UP, seriesId = "series-1")
        assertTrue(repo.snapshot.value.isHidden(itemId = "ep-1", seriesId = "series-1", scope = HiddenScope.NEXT_UP))
        assertFalse(repo.snapshot.value.isHidden(itemId = "ep-1", seriesId = "series-1"))

        repo.unhide("ep-1", HiddenScope.NEXT_UP)
        assertFalse(repo.snapshot.value.isHidden(itemId = "ep-1", seriesId = "series-1", scope = HiddenScope.NEXT_UP))
        assertTrue(repo.snapshot.value.isHidden(itemId = "movie-1")) // global row untouched

        repo.clear()
        assertTrue(repo.snapshot.value.entries.isEmpty())
        assertTrue(routes.entries.isEmpty())
    }

    @Test
    fun serverFailure_KeepsLocalRow_RefreshMergesLocalOnly() = runBlocking {
        repo.refresh() // settle migration deterministically
        routes.failWrites = true
        repo.hide("movie-9", HiddenTargetType.MOVIE)
        assertTrue(repo.snapshot.value.isHidden(itemId = "movie-9"))
        assertTrue(routes.entries.none { it.itemId == "movie-9" })

        routes.failWrites = false
        repo.refresh()
        // Server pull is empty; the purely-local row survives the merge.
        assertTrue(repo.snapshot.value.isHidden(itemId = "movie-9"))
    }

    @Test
    fun snooze_ArmsWindow() = runBlocking {
        // Settle the init hydration/migration first (it would otherwise
        // clobber the snooze slot with the empty prefs read).
        repo.refresh()
        val now = 2_000_000L
        assertFalse(repo.isHidePromptSnoozed(now))
        repo.snoozeHidePrompt(now)
        assertTrue(repo.isHidePromptSnoozed(now + 60_000L))
        assertFalse(repo.isHidePromptSnoozed(now + HiddenContentRepositoryImpl.HIDE_PROMPT_SNOOZE_MS + 1))
    }
}

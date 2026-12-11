package com.raulshma.jellyplay.core.data.repository

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.raulshma.jellyplay.core.data.session.JellyPlayPluginStatusStore
import com.raulshma.jellyplay.core.model.JellyPlayPluginStatus
import com.raulshma.jellyplay.core.model.VideoBookmark
import com.raulshma.jellyplay.core.model.VideoBookmarkMatchKind
import com.raulshma.jellyplay.core.network.api.JellyPlayVideoBookmarksRoutes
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import okio.Path.Companion.toPath

/**
 * Repository: optimistic writes, label clamp, server-failure
 * locality, merge/shift/relink round-trips against a hand-rolled fake role.
 */
class VideoBookmarksRepositoryTest {

    private class FakeRoutes : JellyPlayVideoBookmarksRoutes {
        val rows = mutableListOf<VideoBookmark>()
        var failWrites = false

        override suspend fun getVideoBookmarks(
            itemId: String?,
            tmdbId: String?,
            tvdbId: String?,
            seasonNumber: Int?,
            episodeNumber: Int?,
        ): Result<List<VideoBookmark>?> =
            Result.success(rows.filter { itemId == null || it.itemId == itemId })

        override suspend fun upsertVideoBookmark(
            id: String?,
            itemId: String,
            timestampTicks: Long,
            label: String,
            tmdbId: String?,
            tvdbId: String?,
            seasonNumber: Int?,
            episodeNumber: Int?,
        ): Result<VideoBookmark> {
            if (failWrites) return Result.failure(IllegalStateException("down"))
            val bookmarkId = id ?: "server-${rows.size + 1}"
            val row = VideoBookmark(
                id = bookmarkId,
                itemId = itemId,
                timestampTicks = timestampTicks,
                label = label,
                tmdbId = tmdbId,
                tvdbId = tvdbId,
                seasonNumber = seasonNumber,
                episodeNumber = episodeNumber,
                createdAt = 100L,
                updatedAt = 200L,
            )
            rows.removeAll { it.id == bookmarkId }
            rows += row
            return Result.success(row)
        }

        override suspend fun deleteVideoBookmark(id: String): Result<Unit> {
            if (failWrites) return Result.failure(IllegalStateException("down"))
            rows.removeAll { it.id == id }
            return Result.success(Unit)
        }

        override suspend fun mergeVideoBookmarks(ids: List<String>): Result<VideoBookmark> {
            if (failWrites) return Result.failure(IllegalStateException("down"))
            val primary = rows.filter { it.id in ids }.minByOrNull { it.createdAt }
                ?: return Result.failure(IllegalStateException("missing"))
            rows.removeAll { it.id in ids && it.id != primary.id }
            return Result.success(primary)
        }

        override suspend fun offsetVideoBookmarks(
            ids: List<String>,
            itemId: String?,
            deltaTicks: Long,
        ): Result<List<VideoBookmark>> {
            if (failWrites) return Result.failure(IllegalStateException("down"))
            val shifted = rows.map { row ->
                if (row.id in ids || (ids.isEmpty() && row.itemId == itemId)) {
                    row.copy(timestampTicks = maxOf(0L, row.timestampTicks + deltaTicks))
                } else {
                    row
                }
            }
            rows.clear()
            rows += shifted
            return Result.success(shifted.filter { it.id in ids || (ids.isEmpty() && it.itemId == itemId) })
        }

        override suspend fun relinkVideoBookmark(
            id: String,
            itemId: String,
            tmdbId: String?,
            tvdbId: String?,
        ): Result<VideoBookmark> {
            if (failWrites) return Result.failure(IllegalStateException("down"))
            val index = rows.indexOfFirst { it.id == id }
            if (index < 0) return Result.failure(IllegalStateException("missing"))
            val moved = rows[index].copy(itemId = itemId, tmdbId = tmdbId ?: rows[index].tmdbId)
            rows[index] = moved
            return Result.success(moved)
        }
    }

    private lateinit var scope: CoroutineScope
    private lateinit var dataStoreFile: okio.Path
    private lateinit var dataStore: androidx.datastore.core.DataStore<androidx.datastore.preferences.core.Preferences>
    private lateinit var routes: FakeRoutes
    private lateinit var repo: VideoBookmarksRepositoryImpl

    private fun statusStore() = mockk<JellyPlayPluginStatusStore> {
        every { status } returns MutableStateFlow(JellyPlayPluginStatus.AVAILABLE)
        every { hasFeature(any()) } returns true
        coEvery { ensureAvailable() } returns true
    }

    private fun buildRepo(repoRoutes: FakeRoutes = FakeRoutes()) = VideoBookmarksRepositoryImpl(
        routes = repoRoutes,
        statusStore = statusStore(),
        featureGate = null,
        dataStore = dataStore,
        scope = scope,
    )

    @Before
    fun setup() {
        scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val tempDir = Files.createTempDirectory("video-bookmarks-test").toFile()
        dataStoreFile = java.io.File(tempDir, "video.preferences_pb").absolutePath.toPath()
        dataStore = PreferenceDataStoreFactory.createWithPath(
            scope = scope,
            produceFile = { dataStoreFile },
        )
        routes = FakeRoutes()
        repo = buildRepo(routes)
    }

    @After
    fun teardown() {
        scope.cancel()
        dataStoreFile.toFile().delete()
    }

    @Test
    fun upsert_ClampsLabelAndRoundTrips() = runBlocking {
        val created = repo.upsert(null, "item-1", 1_000, label = "x".repeat(150), tmdbId = "111")
        assertEquals(100, created.label.length)
        assertEquals(listOf(created.id), repo.bookmarks.value.map { it.id })
        assertEquals(listOf(created.id), routes.rows.map { it.id })

        val resolved = repo.forItem("item-1", tmdbId = "111")
        assertEquals(VideoBookmarkMatchKind.EXACT, resolved.single().matchKind)
    }

    @Test
    fun upsert_ServerFailure_KeepsLocalRow() = runBlocking {
        routes.failWrites = true
        val local = repo.upsert(null, "item-9", 500, label = "Offline pin")
        assertTrue(repo.bookmarks.value.any { it.id == local.id })
        assertTrue(routes.rows.isEmpty())
    }

    @Test
    fun forItem_FallbackResolutionFromMirror() = runBlocking {
        routes.failWrites = true
        repo.upsert(null, "item-old", 2_000, label = "Old", tmdbId = "111", seasonNumber = 1, episodeNumber = 2)
        routes.failWrites = false
        val resolved = repo.forItem("item-new", tmdbId = "111", seasonNumber = 1, episodeNumber = 2)
        assertEquals(1, resolved.size)
        assertEquals(VideoBookmarkMatchKind.PROVIDER_FALLBACK, resolved.single().matchKind)
    }

    @Test
    fun mergeShiftRelinkDelete_RoundTrip() = runBlocking {
        val first = repo.upsert(null, "item-1", 1_000, label = "First")
        val second = repo.upsert(null, "item-1", 1_000, label = "Copy")
        val primary = repo.mergeDuplicates(listOf(second.id, first.id))
        assertEquals(first.id, primary?.id)
        assertEquals(1, repo.bookmarks.value.size)

        repo.shift(listOf(first.id), itemId = null, deltaTicks = 500)
        assertEquals(1_500, repo.bookmarks.value.single().timestampTicks)

        val relinked = repo.relink(first.id, "item-2", tmdbId = "42")
        assertEquals("item-2", relinked?.itemId)

        repo.delete(first.id)
        assertTrue(repo.bookmarks.value.isEmpty())
        assertTrue(routes.rows.isEmpty())
    }

    @Test
    fun upsert_ServerFailure_PersistsLocalRowAcrossRestart() = runBlocking {
        routes.failWrites = true
        val local = repo.upsert(null, "item-1", 1_000, label = "Offline pin")
        assertTrue(routes.rows.isEmpty())

        // Fresh impl over the same file: refresh merges the (empty) server
        // state over the hydrated mirror — the offline row must survive.
        val restored = buildRepo()
        restored.refresh()
        assertEquals(listOf(local.id), restored.bookmarks.value.map { it.id })
        assertEquals("Offline pin", restored.bookmarks.value.single().label)
    }

    @Test
    fun relink_ServerFailure_PersistsLocalRowAcrossRestart() = runBlocking {
        val created = repo.upsert(null, "item-1", 1_000, label = "Pin")

        routes.failWrites = true
        val relinked = repo.relink(created.id, "item-2", tmdbId = "42")
        assertEquals("item-2", relinked?.itemId)

        val restored = buildRepo()
        restored.refresh()
        val row = restored.bookmarks.value.single()
        assertEquals(created.id, row.id)
        assertEquals("item-2", row.itemId)
        assertEquals("42", row.tmdbId)
    }
}

package com.raulshma.jellyplay.core.data.repository

import com.raulshma.jellyplay.core.data.session.JellyPlayPluginStatusStore
import com.raulshma.jellyplay.core.model.JellyPlayPluginStatus
import com.raulshma.jellyplay.core.model.LeavingSoonEntry
import com.raulshma.jellyplay.core.model.LeavingSoonSnapshot
import com.raulshma.jellyplay.core.network.api.JellyPlayLeavingSoonRoutes
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Wave 4.3 repository: gated snapshot sorting + action passthrough. */
class LeavingSoonRepositoryTest {

    private class FakeRoutes : JellyPlayLeavingSoonRoutes {
        var snapshotResult: LeavingSoonSnapshot? = LeavingSoonSnapshot(
            entries = listOf(
                LeavingSoonEntry("tmdb:2", "b", "Beta", leavesAtMs = 200, providerKey = "maintainerr:5"),
                LeavingSoonEntry("tmdb:1", "a", "Alpha", leavesAtMs = 100, providerKey = "maintainerr:5"),
            ),
            totalReclaimableBytes = 42,
        )
        val calls = mutableListOf<String>()

        override suspend fun getLeavingSoon(): Result<LeavingSoonSnapshot?> = Result.success(snapshotResult)
        override suspend fun refreshLeavingSoon(): Result<Int> {
            calls += "refresh"
            return Result.success(2)
        }
        override suspend fun keepLeavingSoon(jellyfinItemId: String): Result<Unit> {
            calls += "keep:$jellyfinItemId"
            return Result.success(Unit)
        }
        override suspend fun postponeLeavingSoon(jellyfinItemId: String, days: Int?): Result<Unit> {
            calls += "postpone:$jellyfinItemId:$days"
            return Result.success(Unit)
        }
        override suspend fun markLeavingSoon(jellyfinItemId: String): Result<Unit> {
            calls += "mark:$jellyfinItemId"
            return Result.success(Unit)
        }
        override suspend fun requestLeavingSoonRemoval(jellyfinItemId: String, reason: String?): Result<Unit> {
            calls += "request:$jellyfinItemId"
            return Result.success(Unit)
        }
    }

    private fun statusStore(available: Boolean = true) = mockk<JellyPlayPluginStatusStore> {
        every { status } returns MutableStateFlow(
            if (available) JellyPlayPluginStatus.AVAILABLE else JellyPlayPluginStatus.UNAVAILABLE,
        )
        every { hasFeature(any()) } returns available
        coEvery { ensureAvailable() } returns available
    }

    @Test
    fun snapshot_SortsSoonestFirst() = runBlocking {
        val repo = LeavingSoonRepositoryImpl(routes = FakeRoutes(), statusStore = statusStore())
        val snapshot = repo.snapshot()
        assertEquals(listOf("tmdb:1", "tmdb:2"), snapshot?.entries?.map { it.itemKey })
        assertEquals(42L, snapshot?.totalReclaimableBytes)
    }

    @Test
    fun gatedOff_ActionsAreSilentNoOps() = runBlocking {
        val routes = FakeRoutes()
        val repo = LeavingSoonRepositoryImpl(routes = routes, statusStore = statusStore(available = false))
        assertNull(repo.snapshot())
        assertFalse(repo.keep("a"))
        assertFalse(repo.postpone("a", 30))
        assertTrue(routes.calls.isEmpty())
    }

    @Test
    fun actions_PassthroughToRoutes() = runBlocking {
        val routes = FakeRoutes()
        val repo = LeavingSoonRepositoryImpl(routes = routes, statusStore = statusStore())
        assertTrue(repo.keep("a"))
        assertTrue(repo.postpone("a", 30))
        assertTrue(repo.markForRemoval("a"))
        assertTrue(repo.requestRemoval("a", null))
        assertEquals(
            listOf("keep:a", "postpone:a:30", "mark:a", "request:a"),
            routes.calls,
        )
    }
}

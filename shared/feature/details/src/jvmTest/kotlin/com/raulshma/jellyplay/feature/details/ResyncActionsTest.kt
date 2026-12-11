package com.raulshma.jellyplay.feature.details

import com.raulshma.jellyplay.core.data.download.DownloadIntake
import com.raulshma.jellyplay.core.data.repository.DetailFeed
import com.raulshma.jellyplay.core.data.repository.OfflineRepository
import com.raulshma.jellyplay.core.data.sync.OfflineSyncManager
import com.raulshma.jellyplay.core.model.MediaDetail
import com.raulshma.jellyplay.core.model.MediaItem
import com.raulshma.jellyplay.core.model.MediaType
import com.raulshma.jellyplay.core.model.ResyncResult
import com.raulshma.jellyplay.core.model.ResyncStep
import com.raulshma.jellyplay.core.model.ResyncStepResult
import com.raulshma.jellyplay.core.data.util.DownloadResult
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ResyncActionsTest {

    private val offlineSyncManager: OfflineSyncManager = mockk(relaxed = true)
    private val detailFeed: DetailFeed = mockk(relaxed = true)
    private val offlineRepository: OfflineRepository = mockk(relaxed = true)
    private val downloadIntake: DownloadIntake = mockk(relaxed = true)

    private fun actions(
        scope: CoroutineScope,
        itemId: String? = "item1",
    ): ResyncActions = ResyncActions(
        scope = scope,
        session = MutableStateFlow(itemId?.let { DetailSession(itemId = it) }),
        offlineSyncManager = offlineSyncManager,
        detailFeed = detailFeed,
        offlineRepository = offlineRepository,
        downloadIntake = downloadIntake,
    )

    private fun ok(itemId: String = "item1") = ResyncResult(
        itemId,
        listOf(ResyncStepResult(itemId, ResyncStep.FETCH_DETAIL, success = true)),
        mediaFileChanged = false,
    )

    private fun failed(itemId: String = "item1", message: String = "boom") = ResyncResult(
        itemId,
        listOf(ResyncStepResult(itemId, ResyncStep.FETCH_DETAIL, success = false, message = message)),
        mediaFileChanged = false,
    )

    // region resync
    @Test
    fun `resync success maps to Done`() = runTest {
        coEvery { offlineSyncManager.resyncItem("item1") } returns ok()
        val actions = actions(this)

        actions.resync()
        advanceUntilIdle()

        val state = actions.state.value
        assertTrue(state is ResyncUiState.Done, "expected Done, was $state")
        assertEquals(ok(), (state as ResyncUiState.Done).result)
    }

    @Test
    fun `resync failure maps to Error`() = runTest {
        coEvery { offlineSyncManager.resyncItem("item1") } returns failed(message = "boom")
        val actions = actions(this)

        actions.resync()
        advanceUntilIdle()

        val state = actions.state.value
        assertTrue(state is ResyncUiState.Error, "expected Error, was $state")
        assertEquals("boom", (state as ResyncUiState.Error).message)
    }

    @Test
    fun `resync with null itemId is a no-op`() = runTest {
        val actions = actions(this, itemId = null)

        actions.resync()
        advanceUntilIdle()

        assertTrue(actions.state.value is ResyncUiState.Idle)
        coVerify(exactly = 0) { offlineSyncManager.resyncItem(any()) }
    }

    @Test
    fun `resync is a no-op while already Working`() = runTest {
        val gate = CompletableDeferred<ResyncResult>()
        coEvery { offlineSyncManager.resyncItem("item1") } coAnswers { gate.await() }
        val actions = actions(this)

        actions.resync()
        advanceUntilIdle()
        // Now in Working (resyncItem suspended on the gate).
        assertTrue(actions.state.value is ResyncUiState.Working)

        actions.resync()
        advanceUntilIdle()
        // Still Working — second call must not kick off a second fetch.
        coVerify(exactly = 1) { offlineSyncManager.resyncItem("item1") }

        gate.complete(ok())
        advanceUntilIdle()
    }

    @Test
    fun `resync thrown exception maps to Error instead of sticking at Working`() = runTest {
        // resyncItem throwing must not leave state latched at Working — resync
        // mirrors redownloadMedia's try/catch and surfaces the message as Error.
        coEvery { offlineSyncManager.resyncItem("item1") } throws RuntimeException("kaboom")
        val actions = actions(this)

        actions.resync()
        advanceUntilIdle()

        val state = actions.state.value
        assertTrue(state is ResyncUiState.Error, "expected Error, was $state")
        assertEquals("kaboom", (state as ResyncUiState.Error).message)
    }

    @Test
    fun `resync thrown exception with no message falls back to Resync failed`() = runTest {
        coEvery { offlineSyncManager.resyncItem("item1") } throws RuntimeException()
        val actions = actions(this)

        actions.resync()
        advanceUntilIdle()

        val state = actions.state.value
        assertTrue(state is ResyncUiState.Error)
        assertEquals("Resync failed", (state as ResyncUiState.Error).message)
    }

    @Test
    fun `resync cancelled mid-flight does not write Error`() = runTest {
        // Cancelling the scope while resyncItem is suspended must propagate:
        // the catch must not convert the cancellation into an Error state.
        val gate = CompletableDeferred<ResyncResult>()
        coEvery { offlineSyncManager.resyncItem("item1") } coAnswers { gate.await() }
        val scope = CoroutineScope(SupervisorJob() + StandardTestDispatcher(testScheduler))
        val actions = actions(scope)

        actions.resync()
        advanceUntilIdle()
        assertTrue(actions.state.value is ResyncUiState.Working)

        scope.cancel()
        advanceUntilIdle()
        gate.complete(ok())
        advanceUntilIdle()

        val state = actions.state.value
        assertTrue(state is ResyncUiState.Working, "expected Working after cancel (no Error write), was $state")
    }
    // endregion

    // region checkForUpdates
    @Test
    fun `checkForUpdates delegates to sync manager with current itemId`() = runTest {
        val actions = actions(this)

        actions.checkForUpdates()
        advanceUntilIdle()

        coVerify { offlineSyncManager.checkForUpdates("item1") }
    }

    @Test
    fun `checkForUpdates with null itemId is a no-op`() = runTest {
        val actions = actions(this, itemId = null)

        actions.checkForUpdates()
        advanceUntilIdle()

        coVerify(exactly = 0) { offlineSyncManager.checkForUpdates(any()) }
    }
    // endregion

    // region clearResyncState
    @Test
    fun `clearResyncState resets Done to Idle`() = runTest {
        coEvery { offlineSyncManager.resyncItem("item1") } returns ok()
        val actions = actions(this)

        actions.resync()
        advanceUntilIdle()
        assertTrue(actions.state.value is ResyncUiState.Done)

        actions.clearResyncState()
        assertEquals(ResyncUiState.Idle, actions.state.value)
    }

    @Test
    fun `clearResyncState resets Error to Idle`() = runTest {
        coEvery { offlineSyncManager.resyncItem("item1") } returns failed()
        val actions = actions(this)

        actions.resync()
        advanceUntilIdle()
        assertTrue(actions.state.value is ResyncUiState.Error)

        actions.clearResyncState()
        assertEquals(ResyncUiState.Idle, actions.state.value)
    }

    @Test
    fun `clearResyncState is a no-op while Working`() = runTest {
        val gate = CompletableDeferred<ResyncResult>()
        coEvery { offlineSyncManager.resyncItem("item1") } coAnswers { gate.await() }
        val actions = actions(this)

        actions.resync()
        advanceUntilIdle()
        assertTrue(actions.state.value is ResyncUiState.Working)

        actions.clearResyncState()
        // Still Working — the guard fired.
        assertTrue(actions.state.value is ResyncUiState.Working)

        gate.complete(ok())
        advanceUntilIdle()
    }
    // endregion

    // region redownloadMedia
    @Test
    fun `redownloadMedia success maps to Done`() = runTest {
        val detail = MediaDetail(item = MediaItem(id = "item1", name = "Movie", mediaType = MediaType.MOVIE))
        coEvery { detailFeed.getMediaDetail("item1", any()) } returns Result.success(detail)
        coEvery { downloadIntake.start(detail) } returns DownloadResult(
            downloadItem = mockk(relaxed = true),
            error = null,
        )
        val actions = actions(this)

        actions.redownloadMedia()
        advanceUntilIdle()

        coVerify { detailFeed.getMediaDetail("item1", force = true) }
        coVerify { offlineRepository.deleteOfflineItem("item1") }
        val state = actions.state.value
        assertTrue(state is ResyncUiState.Done, "expected Done, was $state")
        assertEquals(false, (state as ResyncUiState.Done).result.mediaFileChanged)
    }

    @Test
    fun `redownloadMedia intake error maps to Error`() = runTest {
        val detail = MediaDetail(item = MediaItem(id = "item1", name = "Movie", mediaType = MediaType.MOVIE))
        coEvery { detailFeed.getMediaDetail("item1", any()) } returns Result.success(detail)
        coEvery { downloadIntake.start(detail) } returns DownloadResult(
            downloadItem = null,
            error = "disk full",
        )
        val actions = actions(this)

        actions.redownloadMedia()
        advanceUntilIdle()

        val state = actions.state.value
        assertTrue(state is ResyncUiState.Error)
        assertEquals("disk full", (state as ResyncUiState.Error).message)
    }

    @Test
    fun `redownloadMedia detail fetch failure maps to Error`() = runTest {
        coEvery { detailFeed.getMediaDetail("item1", any()) } returns Result.failure(RuntimeException("network"))
        val actions = actions(this)

        actions.redownloadMedia()
        advanceUntilIdle()

        val state = actions.state.value
        assertTrue(state is ResyncUiState.Error)
        assertEquals("Couldn't load latest details", (state as ResyncUiState.Error).message)
    }

    @Test
    fun `redownloadMedia is a no-op while Working`() = runTest {
        val gate = CompletableDeferred<MediaDetail>()
        coEvery { detailFeed.getMediaDetail("item1", any()) } coAnswers { Result.success(gate.await()) }
        val actions = actions(this)

        actions.redownloadMedia()
        advanceUntilIdle()
        assertTrue(actions.state.value is ResyncUiState.Working)

        actions.redownloadMedia()
        advanceUntilIdle()
        // Second call must not force-fetch again.
        coVerify(exactly = 1) { detailFeed.getMediaDetail("item1", force = true) }

        gate.complete(MediaDetail(item = MediaItem(id = "item1", name = "Movie", mediaType = MediaType.MOVIE)))
        advanceUntilIdle()
    }

    @Test
    fun `redownloadMedia with null itemId is a no-op`() = runTest {
        val actions = actions(this, itemId = null)

        actions.redownloadMedia()
        advanceUntilIdle()

        assertTrue(actions.state.value is ResyncUiState.Idle)
        coVerify(exactly = 0) { detailFeed.getMediaDetail(any(), any()) }
        coVerify(exactly = 0) { offlineRepository.deleteOfflineItem(any()) }
    }

    @Test
    fun `redownloadMedia intake exception surfaces the message as Error`() = runTest {
        // The re-download path guards against thrown exceptions (unlike resync);
        // a failing intake must surface the message, not leave state at Working.
        val detail = MediaDetail(item = MediaItem(id = "item1", name = "Movie", mediaType = MediaType.MOVIE))
        coEvery { detailFeed.getMediaDetail("item1", any()) } returns Result.success(detail)
        coEvery { downloadIntake.start(detail) } throws RuntimeException("disk crash")
        val actions = actions(this)

        actions.redownloadMedia()
        advanceUntilIdle()

        val state = actions.state.value
        assertTrue(state is ResyncUiState.Error)
        assertEquals("disk crash", (state as ResyncUiState.Error).message)
    }

    @Test
    fun `redownloadMedia cancelled mid-flight does not write Error`() = runTest {
        // Cancelling the scope while the forced detail read is suspended must
        // propagate: the catch must not convert it into an Error state.
        val gate = CompletableDeferred<MediaDetail>()
        coEvery { detailFeed.getMediaDetail("item1", any()) } coAnswers { Result.success(gate.await()) }
        val scope = CoroutineScope(SupervisorJob() + StandardTestDispatcher(testScheduler))
        val actions = actions(scope)

        actions.redownloadMedia()
        advanceUntilIdle()
        assertTrue(actions.state.value is ResyncUiState.Working)

        scope.cancel()
        advanceUntilIdle()
        gate.complete(MediaDetail(item = MediaItem(id = "item1", name = "Movie", mediaType = MediaType.MOVIE)))
        advanceUntilIdle()

        val state = actions.state.value
        assertTrue(state is ResyncUiState.Working, "expected Working after cancel (no Error write), was $state")
    }
    // endregion

    // region resync — fallback message when no failed step carries one
    @Test
    fun `resync with empty steps falls back to the generic Resync failed message`() = runTest {
        // succeeded is false (steps empty); no failed step carries a message, so
        // the Error state falls back to the hardcoded "Resync failed".
        coEvery { offlineSyncManager.resyncItem("item1") } returns
            ResyncResult("item1", emptyList(), mediaFileChanged = false)
        val actions = actions(this)

        actions.resync()
        advanceUntilIdle()

        val state = actions.state.value
        assertTrue(state is ResyncUiState.Error)
        assertEquals("Resync failed", (state as ResyncUiState.Error).message)
    }
    // endregion
}

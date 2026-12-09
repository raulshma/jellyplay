package com.raulshma.jellyplay.core.data.seerr

import com.raulshma.jellyplay.core.data.repository.SeerrRepository
import com.raulshma.jellyplay.core.data.repository.SeerrRequestSupport
import com.raulshma.jellyplay.core.model.seerr.CollectionRequestSlot
import com.raulshma.jellyplay.core.model.seerr.SeerrCollectionDetails
import com.raulshma.jellyplay.core.model.seerr.SeerrMediaInfo
import com.raulshma.jellyplay.core.model.seerr.SeerrMediaRequest
import com.raulshma.jellyplay.core.model.seerr.SeerrMediaStatus
import com.raulshma.jellyplay.core.model.seerr.SeerrSearchItem
import com.raulshma.jellyplay.core.network.api.ApiException
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertIs

@OptIn(ExperimentalCoroutinesApi::class)
class SeerrCollectionRequestsTest {

    private val support: SeerrRequestSupport = mockk(relaxed = true)
    private val repository: SeerrRepository = mockk(relaxed = true)

    private fun TestScope.holder() = SeerrCollectionRequests(this, support, SeerrRequestDelegate(repository))

    private fun part(id: Int, status: SeerrMediaStatus? = null) = SeerrSearchItem(
        id = id,
        mediaType = "movie",
        mediaInfo = status?.let { SeerrMediaInfo(status = it) },
    )

    /** Two unrequested members, one available and one already requested. */
    private val collection = SeerrCollectionDetails(
        id = 5,
        name = "Anthology",
        parts = listOf(
            part(11),
            part(12, SeerrMediaStatus.AVAILABLE),
            part(13, SeerrMediaStatus.PENDING),
            part(14, SeerrMediaStatus.BLOCKLISTED),
        ),
    )

    private fun requested(id: Int) = Result.success(SeerrMediaRequest(id = id))

    private suspend fun SeerrCollectionRequests.selection(): Set<Int> {
        val slot = slot.value as? CollectionRequestSlot.Ready ?: return emptySet()
        return slot.selection
    }

    @Test
    fun `opening reads the collection with every pickable member picked`() = runTest {
        coEvery { support.getCollection(5) } returns Result.success(collection)
        val h = holder()

        h.open(5)
        assertEquals(CollectionRequestSlot.Loading(5), h.slot.value)
        advanceUntilIdle()

        val slot = h.slot.value
        assertIs<CollectionRequestSlot.Ready>(slot)
        assertEquals(collection, slot.collection)
        assertEquals(setOf(11, 14), slot.selection)
        // The available and the requested members are listed but not pickable.
        assertEquals(listOf(11, 14), slot.requestable.map { it.id })
    }

    @Test
    fun `a failed read fails the slot with its message`() = runTest {
        coEvery { support.getCollection(5) } returns Result.failure(RuntimeException("gone"))
        val h = holder()

        h.open(5)
        advanceUntilIdle()

        assertEquals(CollectionRequestSlot.Failed(5, "gone"), h.slot.value)
    }

    @Test
    fun `a read landing after the sheet was dismissed is dropped`() = runTest {
        val gate = CompletableDeferred<Result<SeerrCollectionDetails>>()
        coEvery { support.getCollection(5) } coAnswers { gate.await() }
        val h = holder()

        h.open(5)
        runCurrent()
        h.dismiss()
        gate.complete(Result.success(collection))
        advanceUntilIdle()

        assertEquals(CollectionRequestSlot.Closed, h.slot.value)
    }

    @Test
    fun `a disabled member is never picked`() = runTest {
        coEvery { support.getCollection(5) } returns Result.success(collection)
        val h = holder()
        h.open(5)
        advanceUntilIdle()

        h.setPicked(12, true)
        h.setPicked(13, true)

        assertEquals(setOf(11, 14), h.selection())
    }

    @Test
    fun `members are picked and unpicked one at a time or all at once`() = runTest {
        coEvery { support.getCollection(5) } returns Result.success(collection)
        val h = holder()
        h.open(5)
        advanceUntilIdle()

        h.setPicked(11, false)
        assertEquals(setOf(14), h.selection())

        h.setAllPicked(false)
        assertEquals(emptySet(), h.selection())

        h.setAllPicked(true)
        assertEquals(setOf(11, 14), h.selection())
    }

    @Test
    fun `requesting closes the sheet first, then asks for the picked movies in order`() = runTest {
        coEvery { support.getCollection(5) } returns Result.success(collection)
        coEvery { repository.requestMedia(tmdbId = 11, mediaType = "movie") } returns requested(11)
        coEvery { repository.requestMedia(tmdbId = 12, mediaType = "movie") } returns requested(12)
        coEvery { repository.requestMedia(tmdbId = 13, mediaType = "movie") } returns requested(13)
        coEvery { repository.requestMedia(tmdbId = 14, mediaType = "movie") } returns
            Result.failure(RuntimeException("blocklisted"))
        val h = holder()
        h.open(5)
        advanceUntilIdle()

        h.requestPicked(stopOnQuotaExceeded = true)
        assertEquals(CollectionRequestSlot.Closed, h.slot.value)
        advanceUntilIdle()

        assertEquals(SeerrCollectionBatchResult(requested = 1, failed = 1), h.result.value)
        coVerifyOrder {
            repository.requestMedia(tmdbId = 11, mediaType = "movie")
            repository.requestMedia(tmdbId = 14, mediaType = "movie")
        }
        // The available and the requested members are never asked for.
        coVerify(exactly = 0) { repository.requestMedia(tmdbId = 12, mediaType = "movie") }
        coVerify(exactly = 0) { repository.requestMedia(tmdbId = 13, mediaType = "movie") }

        h.clearResult()
        assertNull(h.result.value)
    }

    @Test
    fun `the quota info decides whether a spent quota ends the batch`() = runTest {
        val spent = ApiException.fromHttp(403, "HTTP 403: Movie Quota exceeded.")
        coEvery { support.getCollection(5) } returns Result.success(collection)
        coEvery { repository.requestMedia(tmdbId = 11, mediaType = "movie") } returns
            Result.failure(spent)
        coEvery { repository.requestMedia(tmdbId = 14, mediaType = "movie") } returns requested(14)
        val h = holder()

        // Recognized: the batch stops and the outcome says why.
        h.open(5)
        advanceUntilIdle()
        h.requestPicked(stopOnQuotaExceeded = true)
        advanceUntilIdle()
        assertEquals(SeerrCollectionBatchResult(quotaExceeded = true), h.result.value)
        coVerify(exactly = 0) { repository.requestMedia(tmdbId = 14, mediaType = "movie") }

        // Not recognized: the refusal is one more failure and the batch carries on.
        h.open(5)
        advanceUntilIdle()
        h.requestPicked(stopOnQuotaExceeded = false)
        advanceUntilIdle()
        assertEquals(SeerrCollectionBatchResult(requested = 1, failed = 1), h.result.value)
    }

    @Test
    fun `nothing picked requests nothing`() = runTest {
        coEvery { support.getCollection(5) } returns Result.success(collection.copy(parts = listOf(part(12, SeerrMediaStatus.AVAILABLE))))
        val h = holder()
        h.open(5)
        advanceUntilIdle()

        h.requestPicked(stopOnQuotaExceeded = true)
        advanceUntilIdle()

        assertEquals(emptySet(), h.selection())
        assertNull(h.result.value)
    }

    @Test
    fun `picks and requests with the sheet closed do nothing`() = runTest {
        val h = holder()

        h.setPicked(11, true)
        h.setAllPicked(true)
        h.requestPicked(stopOnQuotaExceeded = true)
        advanceUntilIdle()

        assertEquals(CollectionRequestSlot.Closed, h.slot.value)
        assertNull(h.result.value)
    }
}

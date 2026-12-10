package com.raulshma.jellyplay.core.data.seerr

import com.raulshma.jellyplay.core.data.repository.SeerrRepository
import com.raulshma.jellyplay.core.data.repository.SeerrRequestSupport
import com.raulshma.jellyplay.core.model.EpochMillisSource
import com.raulshma.jellyplay.core.model.seerr.SeerrQuota
import com.raulshma.jellyplay.core.model.seerr.SeerrQuotaSide
import com.raulshma.jellyplay.core.model.seerr.SeerrRequestItem
import com.raulshma.jellyplay.core.model.seerr.SeerrRequestPage
import com.raulshma.jellyplay.core.model.seerr.SeerrRequestStatus
import com.raulshma.jellyplay.core.model.seerr.SeerrUser
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlin.time.Instant
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Pins the quota read with its derived reset times — the reference's `ComputeNextResetAsync`. */
class SeerrQuotaReaderTest {

    private val seerrRepository: SeerrRepository = mockk(relaxed = true)
    private val support: SeerrRequestSupport = mockk(relaxed = true)

    /** 2026-03-10T12:00:00Z. */
    private var nowMs: Long = Instant.parse("2026-03-10T12:00:00Z").toEpochMilliseconds()

    private val reader = SeerrQuotaReader(seerrRepository, support, EpochMillisSource { nowMs })

    private fun daysAgo(days: Long): String =
        Instant.fromEpochMilliseconds(nowMs - days * 86_400_000L).toString()

    private fun daysFromNow(days: Long): String =
        Instant.fromEpochMilliseconds(nowMs + days * 86_400_000L).toString()

    private fun request(id: Int, requester: Int, createdAt: String, status: SeerrRequestStatus = SeerrRequestStatus.APPROVED) =
        SeerrRequestItem(id = id, status = status, type = "movie", createdAt = createdAt, requestedBy = SeerrUser(id = requester))

    private fun serveRequests(mediaType: String, vararg items: SeerrRequestItem) {
        coEvery {
            seerrRepository.getRequests(
                take = 20, skip = 0, sort = "added", sortDirection = "asc", requestedBy = 7, mediaType = mediaType,
            )
        } returns Result.success(SeerrRequestPage(items = items.toList()))
    }

    @Test
    fun `a used side gets the reset derived from the user's oldest in-window request`() = runTest {
        coEvery { support.getUserQuota(7) } returns
            Result.success(SeerrQuota(movie = SeerrQuotaSide(limit = 5, used = 3, days = 7)))
        serveRequests("movie", request(1, 7, daysAgo(6)), request(2, 7, daysAgo(3)))

        val quota = reader.read(7).getOrThrow()

        // Six days ago plus a seven-day window: tomorrow.
        assertEquals(daysFromNow(1), quota.movie?.nextResetAt)
        assertNull(quota.tv)
    }

    @Test
    fun `the tv side is read with the tv media type`() = runTest {
        coEvery { support.getUserQuota(7) } returns
            Result.success(SeerrQuota(tv = SeerrQuotaSide(limit = 2, used = 1, days = 30)))
        serveRequests("tv", request(1, 7, daysAgo(10)))

        // Ten days ago plus a thirty-day window: twenty days out.
        assertEquals(daysFromNow(20), reader.read(7).getOrThrow().tv?.nextResetAt)
        coVerify(exactly = 0) {
            seerrRepository.getRequests(take = 20, skip = 0, sort = "added", sortDirection = "asc", requestedBy = 7, mediaType = "movie")
        }
    }

    @Test
    fun `another user's rows on the page do not set the reset`() = runTest {
        coEvery { support.getUserQuota(7) } returns
            Result.success(SeerrQuota(movie = SeerrQuotaSide(limit = 5, used = 1, days = 7)))
        serveRequests("movie", request(1, 9, daysAgo(6)), request(2, 7, daysAgo(3)))

        // Only the user's own request counts: three days ago plus seven.
        assertEquals(daysFromNow(4), reader.read(7).getOrThrow().movie?.nextResetAt)
    }

    @Test
    fun `an unlimited unused or windowless side is left alone and never read`() = runTest {
        val quota = SeerrQuota(
            movie = SeerrQuotaSide(limit = 0, used = 3, days = 7),
            tv = SeerrQuotaSide(limit = 5, used = 0, days = 7),
        )
        coEvery { support.getUserQuota(7) } returns Result.success(quota)

        assertEquals(quota, reader.read(7).getOrThrow())
        coVerify(exactly = 0) { seerrRepository.getRequests(any(), any(), any(), any(), any(), any(), any(), any()) }
    }

    @Test
    fun `an admin without a quota policy keeps both sides null`() = runTest {
        coEvery { support.getUserQuota(1) } returns Result.success(SeerrQuota())

        assertEquals(SeerrQuota(), reader.read(1).getOrThrow())
        coVerify(exactly = 0) { seerrRepository.getRequests(any(), any(), any(), any(), any(), any(), any(), any()) }
    }

    @Test
    fun `a failed request read keeps the side with no reset`() = runTest {
        val side = SeerrQuotaSide(limit = 5, used = 2, days = 7)
        coEvery { support.getUserQuota(7) } returns Result.success(SeerrQuota(movie = side))
        serveRequests("movie")

        // Nothing in the window to roll off — and a failed read reads the same.
        assertEquals(side, reader.read(7).getOrThrow().movie)

        coEvery {
            seerrRepository.getRequests(take = 20, skip = 0, sort = "added", sortDirection = "asc", requestedBy = 7, mediaType = "movie")
        } returns Result.failure(RuntimeException("seerr down"))

        assertEquals(side, reader.read(7).getOrThrow().movie)
    }

    @Test
    fun `a failed quota read fails the result`() = runTest {
        coEvery { support.getUserQuota(7) } returns Result.failure(RuntimeException("seerr down"))

        assertEquals("seerr down", reader.read(7).exceptionOrNull()?.message)
    }
}

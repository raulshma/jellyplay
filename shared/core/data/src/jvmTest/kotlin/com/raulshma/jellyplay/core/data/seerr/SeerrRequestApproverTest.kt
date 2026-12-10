package com.raulshma.jellyplay.core.data.seerr

import com.raulshma.jellyplay.core.data.repository.SeerrRepository
import com.raulshma.jellyplay.core.data.repository.SeerrRequestLifecycle
import com.raulshma.jellyplay.core.model.seerr.SeerrApproveOptions
import com.raulshma.jellyplay.core.model.seerr.SeerrRequestItem
import com.raulshma.jellyplay.core.model.seerr.SeerrRequestMedia
import com.raulshma.jellyplay.core.model.seerr.SeerrRequestSeason
import com.raulshma.jellyplay.core.model.seerr.SeerrRequestStatus
import com.raulshma.jellyplay.core.model.seerr.SeerrUser
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** Pins "Approve with options" — read the request, apply the edit, then approve. */
class SeerrRequestApproverTest {

    private val seerrRepository: SeerrRepository = mockk(relaxed = true)
    private val lifecycle: SeerrRequestLifecycle = mockk(relaxed = true)

    private val approver = SeerrRequestApprover(seerrRepository, lifecycle)

    private val pending = SeerrRequestItem(
        id = 7,
        status = SeerrRequestStatus.PENDING,
        type = "tv",
        media = SeerrRequestMedia(tmdbId = 1396, tvdbId = 81189),
        requestedBy = SeerrUser(id = 11),
        serverId = 3,
        profileId = 5,
        rootFolder = "/tv",
        seasons = listOf(SeerrRequestSeason(id = 91, seasonNumber = 1), SeerrRequestSeason(id = 92, seasonNumber = 2)),
    )
    private val approved = pending.copy(status = SeerrRequestStatus.APPROVED)

    @Test
    fun `approving with no option set skips the read and the edit`() = runTest {
        coEvery { seerrRepository.approveRequest(7) } returns Result.success(approved)

        approver.approve(7).getOrThrow()

        coVerify(exactly = 0) { seerrRepository.getRequest(any()) }
        coVerify(exactly = 0) {
            lifecycle.editRequest(any(), any(), any(), any(), any(), any(), any(), any(), any(), any())
        }
    }

    @Test
    fun `approving with options reads the request, applies the edit, then approves`() = runTest {
        coEvery { seerrRepository.getRequest(7) } returns Result.success(pending)
        coEvery {
            lifecycle.editRequest(
                id = 7, mediaType = "tv", mediaId = 1396,
                serverId = 3, profileId = 8, rootFolder = "/tv", tags = emptyList(),
                seasons = listOf(1, 2), languageProfileId = null, userId = 11,
            )
        } returns Result.success(pending)
        coEvery { seerrRepository.approveRequest(7) } returns Result.success(approved)

        approver.approve(7, SeerrApproveOptions(profileId = 8)).getOrThrow()

        coVerifyOrder {
            seerrRepository.getRequest(7)
            lifecycle.editRequest(
                id = 7, mediaType = "tv", mediaId = 1396,
                serverId = 3, profileId = 8, rootFolder = "/tv", tags = emptyList(),
                seasons = listOf(1, 2), languageProfileId = null, userId = 11,
            )
            seerrRepository.approveRequest(7)
        }
    }

    @Test
    fun `a failed read never reaches the edit or the approve`() = runTest {
        coEvery { seerrRepository.getRequest(7) } returns Result.failure(RuntimeException("seerr down"))

        val result = approver.approve(7, SeerrApproveOptions(profileId = 8))

        assertEquals("seerr down", result.exceptionOrNull()?.message)
        coVerify(exactly = 0) { lifecycle.editRequest(any(), any(), any(), any(), any(), any(), any(), any(), any(), any()) }
        coVerify(exactly = 0) { seerrRepository.approveRequest(any()) }
    }

    @Test
    fun `a failed edit never reaches the approve`() = runTest {
        coEvery { seerrRepository.getRequest(7) } returns Result.success(pending)
        coEvery { lifecycle.editRequest(any(), any(), any(), any(), any(), any(), any(), any(), any(), any()) } returns
            Result.failure(RuntimeException("profile gone"))

        val result = approver.approve(7, SeerrApproveOptions(profileId = 8))

        assertEquals("profile gone", result.exceptionOrNull()?.message)
        coVerify(exactly = 0) { seerrRepository.approveRequest(any()) }
    }

    @Test
    fun `a failed approve surfaces after a landed edit`() = runTest {
        coEvery { seerrRepository.getRequest(7) } returns Result.success(pending)
        coEvery { lifecycle.editRequest(any(), any(), any(), any(), any(), any(), any(), any(), any(), any()) } returns
            Result.success(pending)
        coEvery { seerrRepository.approveRequest(7) } returns Result.failure(RuntimeException("already approved"))

        assertEquals("already approved", approver.approve(7, SeerrApproveOptions(serverId = 4)).exceptionOrNull()?.message)
    }
}

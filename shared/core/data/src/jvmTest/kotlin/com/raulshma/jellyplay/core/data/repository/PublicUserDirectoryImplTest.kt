package com.raulshma.jellyplay.core.data.repository

import com.raulshma.jellyplay.core.model.PublicUser
import com.raulshma.jellyplay.core.network.api.AuthApiClient
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Pins the delegation contract of [PublicUserDirectoryImpl] — the
 * module-boundary view of `AuthApiClient.getPublicUsers` that the login
 * screen's avatar strip reaches through [PublicUserDirectory]: the asked
 * address is the address the network client is given (byte-for-byte — the
 * token-less client rule and the address normalization both live downstream),
 * and both the success and the failure arms pass through untouched, since the
 * login form degrades on a failure rather than gating on it.
 */
class PublicUserDirectoryImplTest {

    private val authApiClient = mockk<AuthApiClient>()
    private val directory = PublicUserDirectoryImpl(authApiClient)

    @Test
    fun `forwards the asked address and returns the directory`() = runTest {
        val users = listOf(PublicUser(id = "u-1", name = "alice", hasPassword = true))
        coEvery { authApiClient.getPublicUsers("http://server:8096") } returns Result.success(users)

        assertEquals(users, directory.getPublicUsers("http://server:8096").getOrThrow())
        coVerify(exactly = 1) { authApiClient.getPublicUsers("http://server:8096") }
    }

    @Test
    fun `a refused directory stays a failure`() = runTest {
        coEvery { authApiClient.getPublicUsers("http://server:8096") } returns
            Result.failure(IllegalStateException("refused"))

        assertTrue(directory.getPublicUsers("http://server:8096").isFailure)
    }
}

package com.raulshma.jellyplay.core.data.repository

import com.raulshma.jellyplay.core.model.ServerInfo
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ActiveServerTest {

    private fun server(id: String, address: String, alternates: List<String> = emptyList()) = ServerInfo(
        id = id,
        name = id,
        address = address,
        alternateAddresses = alternates,
    )

    @Test
    fun `returns null when no server is active`() = runTest {
        val auth = mockk<AuthRepository>()
        every { auth.currentServer } returns flowOf(null)

        assertNull(auth.activeServer())
    }

    @Test
    fun `freshens active server addresses from its stored row and ignores other saved servers`() = runTest {
        val engineCopy = server("a", "https://a.example.com")
        val storedActive = server("a", "https://a.example.com", listOf("https://a-lan.example.com"))
        val other = server("b", "https://b.example.com")
        val auth = mockk<AuthRepository>()
        every { auth.currentServer } returns flowOf(engineCopy)
        every { auth.servers } returns flowOf(listOf(storedActive, other))

        assertEquals(storedActive, auth.activeServer())
    }

    @Test
    fun `falls back to the engine copy when the stored row is not available`() = runTest {
        val engineCopy = server("a", "https://a.example.com")
        val auth = mockk<AuthRepository>()
        every { auth.currentServer } returns flowOf(engineCopy)
        every { auth.servers } returns flowOf(emptyList())

        assertEquals(engineCopy, auth.activeServer())
    }
}

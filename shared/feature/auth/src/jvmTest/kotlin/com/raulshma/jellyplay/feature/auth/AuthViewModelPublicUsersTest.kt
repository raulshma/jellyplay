package com.raulshma.jellyplay.feature.auth

import com.raulshma.jellyplay.core.data.repository.AuthRepository
import com.raulshma.jellyplay.core.data.repository.PublicUserDirectory
import com.raulshma.jellyplay.core.model.PublicUser
import com.raulshma.jellyplay.core.testfixtures.MainDispatcherRule
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Pins [AuthViewModel.loadPublicUsers] — the [PublicUsersPhase] machine behind
 * the login avatar strip:
 *
 * 1. `null` only until an address is asked for; the ask publishes [Loading]
 *    synchronously, then the answer.
 * 2. A failed Result AND a thrown call both land [Unavailable] (the strip is
 *    decoration the form degrades on) — and an Unavailable answer is
 *    re-attempted on the next ask.
 * 3. A Ready answer (empty list included) is final per address: re-asking the
 *    same address never re-fetches; another address does.
 * 4. An answer that lands after the screen moved to another address is
 *    dropped — the stale round-trip must not overwrite the newer phase.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class AuthViewModelPublicUsersTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private lateinit var authRepository: AuthRepository
    private lateinit var publicUserDirectory: PublicUserDirectory
    private lateinit var viewModel: AuthViewModel

    private val alice = PublicUser(id = "u-1", name = "alice", primaryImageTag = "tag-a", hasPassword = true)
    private val bob = PublicUser(id = "u-2", name = "bob")

    @Before
    fun setUp() {
        authRepository = mockk()
        every { authRepository.servers } returns MutableStateFlow(emptyList())
        every { authRepository.currentServerUsers } returns MutableStateFlow(emptyList())
        publicUserDirectory = mockk()
        viewModel = AuthViewModel(authRepository, publicUserDirectory)
    }

    @Test
    fun phaseIsNullUntilAnAddressIsAskedFor_thenLoadingThenReady() = runTest(mainDispatcherRule.testDispatcher) {
        assertNull(viewModel.publicUsersPhase.value)

        val answer = CompletableDeferred<Result<List<PublicUser>>>()
        coEvery { publicUserDirectory.getPublicUsers("http://server") } coAnswers { answer.await() }

        viewModel.loadPublicUsers("http://server")
        assertEquals(PublicUsersPhase.Loading, viewModel.publicUsersPhase.value)

        answer.complete(Result.success(listOf(alice, bob)))
        advanceUntilIdle()
        assertEquals(PublicUsersPhase.Ready(listOf(alice, bob)), viewModel.publicUsersPhase.value)
    }

    @Test
    fun failedResult_landsUnavailable_andTheNextAskReAttempts() = runTest(mainDispatcherRule.testDispatcher) {
        coEvery { publicUserDirectory.getPublicUsers("http://server") } returns
            Result.failure(IllegalStateException("refused")) andThen
            Result.success(listOf(alice))

        viewModel.loadPublicUsers("http://server")
        advanceUntilIdle()
        assertEquals(PublicUsersPhase.Unavailable, viewModel.publicUsersPhase.value)

        viewModel.loadPublicUsers("http://server")
        advanceUntilIdle()
        assertEquals(PublicUsersPhase.Ready(listOf(alice)), viewModel.publicUsersPhase.value)
        coVerify(exactly = 2) { publicUserDirectory.getPublicUsers("http://server") }
    }

    @Test
    fun thrownCall_landsUnavailable() = runTest(mainDispatcherRule.testDispatcher) {
        coEvery { publicUserDirectory.getPublicUsers("http://server") } throws IllegalStateException("boom")

        viewModel.loadPublicUsers("http://server")
        advanceUntilIdle()

        assertEquals(PublicUsersPhase.Unavailable, viewModel.publicUsersPhase.value)
    }

    @Test
    fun readyAnswer_isFinalPerAddress_evenWhenEmpty() = runTest(mainDispatcherRule.testDispatcher) {
        coEvery { publicUserDirectory.getPublicUsers("http://server") } returns Result.success(emptyList())

        viewModel.loadPublicUsers("http://server")
        advanceUntilIdle()
        assertEquals(PublicUsersPhase.Ready(emptyList()), viewModel.publicUsersPhase.value)

        // Re-entering the screen / a recomposition re-asks: no second fetch.
        viewModel.loadPublicUsers("http://server")
        advanceUntilIdle()
        coVerify(exactly = 1) { publicUserDirectory.getPublicUsers("http://server") }

        // Another address is another directory.
        coEvery { publicUserDirectory.getPublicUsers("http://other") } returns Result.success(listOf(bob))
        viewModel.loadPublicUsers("http://other")
        advanceUntilIdle()
        assertEquals(PublicUsersPhase.Ready(listOf(bob)), viewModel.publicUsersPhase.value)
    }

    @Test
    fun reEntryWhileLoading_doesNotStartASecondRoundTrip() = runTest(mainDispatcherRule.testDispatcher) {
        val answer = CompletableDeferred<Result<List<PublicUser>>>()
        coEvery { publicUserDirectory.getPublicUsers("http://server") } coAnswers { answer.await() }

        viewModel.loadPublicUsers("http://server")
        viewModel.loadPublicUsers("http://server")
        advanceUntilIdle()

        coVerify(exactly = 1) { publicUserDirectory.getPublicUsers("http://server") }
        assertEquals(PublicUsersPhase.Loading, viewModel.publicUsersPhase.value)

        answer.complete(Result.success(listOf(alice)))
        advanceUntilIdle()
        assertEquals(PublicUsersPhase.Ready(listOf(alice)), viewModel.publicUsersPhase.value)
    }

    @Test
    fun staleAnswerForALeftAddress_isDropped() = runTest(mainDispatcherRule.testDispatcher) {
        val staleAnswer = CompletableDeferred<Result<List<PublicUser>>>()
        coEvery { publicUserDirectory.getPublicUsers("http://old") } coAnswers { staleAnswer.await() }
        coEvery { publicUserDirectory.getPublicUsers("http://new") } returns Result.success(listOf(bob))

        viewModel.loadPublicUsers("http://old")
        viewModel.loadPublicUsers("http://new")
        advanceUntilIdle()
        assertEquals(PublicUsersPhase.Ready(listOf(bob)), viewModel.publicUsersPhase.value)

        // The old round-trip finishes last: it must not overwrite the new phase.
        staleAnswer.complete(Result.success(listOf(alice)))
        advanceUntilIdle()
        assertEquals(PublicUsersPhase.Ready(listOf(bob)), viewModel.publicUsersPhase.value)
        assertTrue(staleAnswer.isCompleted)
    }
}

package com.raulshma.jellyplay.feature.auth

import com.raulshma.jellyplay.core.data.repository.AuthRepository
import com.raulshma.jellyplay.core.model.QuickConnectInfo
import com.raulshma.jellyplay.core.model.QuickConnectState
import com.raulshma.jellyplay.core.model.UserInfo
import com.raulshma.jellyplay.core.testfixtures.MainDispatcherRule
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/**
 * The lost-cancel race pins for [QuickConnectSession] (via [AuthViewModel]'s
 * delegating verbs): the flow's enabled/initiate suspends used to run in an
 * untracked outer coroutine while only the inner polling job was stored, so a
 * cancel (or a second start) landing in that window cancelled a null/stale
 * handle and the outer coroutine then resurrected
 * [QuickConnectUiState.WaitingForApproval] + polling over the state the cancel
 * had just set. The session tracks ONE job for the whole sequence and guards
 * every post-suspend state write with `ensureActive()`.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class QuickConnectSessionTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private lateinit var authRepository: AuthRepository
    private lateinit var viewModel: AuthViewModel

    @Before
    fun setUp() {
        authRepository = mockk()
        every { authRepository.servers } returns MutableStateFlow(emptyList())
        every { authRepository.currentServerUsers } returns MutableStateFlow(emptyList())
        viewModel = AuthViewModel(
            authRepository = authRepository,
            publicUserDirectory = mockk(relaxed = true),
        )
    }

    @Test
    fun quickConnect_cancelDuringInitiate_staysIdleAndNeverPollsOrLogsIn() = runTest(mainDispatcherRule.testDispatcher) {
        val gate = CompletableDeferred<Unit>()
        coEvery { authRepository.isQuickConnectEnabled() } returns Result.success(true)
        coEvery { authRepository.initiateQuickConnect() } coAnswers {
            gate.await()
            Result.success(QuickConnectInfo(secret = "secret", code = "CODE"))
        }
        coEvery { authRepository.pollQuickConnect(any()) } returns Result.success(
            QuickConnectState(authenticated = true, secret = "secret")
        )
        coEvery { authRepository.loginWithQuickConnect(any(), any()) } returns
            Result.success(mockk<UserInfo>())

        viewModel.startQuickConnect("http://server")
        advanceUntilIdle()
        assertTrue(viewModel.quickConnectState.value is QuickConnectUiState.Initiating)

        // Cancel lands while initiate is suspended — the old shape lost this
        // (no polling job existed yet) and resurrected WaitingForApproval.
        viewModel.cancelQuickConnect()
        assertTrue(viewModel.quickConnectState.value is QuickConnectUiState.Idle)

        gate.complete(Unit)
        advanceUntilIdle()

        assertTrue(
            "cancelled session resurrected: was ${viewModel.quickConnectState.value}",
            viewModel.quickConnectState.value is QuickConnectUiState.Idle,
        )
        coVerify(exactly = 0) { authRepository.pollQuickConnect(any()) }
        coVerify(exactly = 0) { authRepository.loginWithQuickConnect(any(), any()) }
    }

    @Test
    fun quickConnect_secondStartDuringInitiate_supersedesTheFirst() = runTest(mainDispatcherRule.testDispatcher) {
        val gate = CompletableDeferred<Unit>()
        var initiateCalls = 0
        coEvery { authRepository.isQuickConnectEnabled() } returns Result.success(true)
        coEvery { authRepository.initiateQuickConnect() } coAnswers {
            initiateCalls++
            if (initiateCalls == 1) {
                gate.await()
                Result.success(QuickConnectInfo(secret = "sec-1", code = "ABCD"))
            } else {
                Result.success(QuickConnectInfo(secret = "sec-2", code = "EFGH"))
            }
        }
        coEvery { authRepository.pollQuickConnect("sec-1") } returns Result.success(
            QuickConnectState(authenticated = false, secret = "sec-1")
        )
        coEvery { authRepository.pollQuickConnect("sec-2") } returns Result.success(
            QuickConnectState(authenticated = true, secret = "sec-2")
        )
        coEvery { authRepository.loginWithQuickConnect(any(), any()) } returns
            Result.success(mockk<UserInfo>())

        viewModel.startQuickConnect("http://server")
        advanceUntilIdle()
        assertTrue(viewModel.quickConnectState.value is QuickConnectUiState.Initiating)

        // Restart inside the first session's initiate window: the first
        // session must die, not leak a poller beside the second.
        viewModel.startQuickConnect("http://server")
        advanceUntilIdle()
        assertTrue(
            "expected Success, was ${viewModel.quickConnectState.value}",
            viewModel.quickConnectState.value is QuickConnectUiState.Success,
        )

        gate.complete(Unit)
        advanceUntilIdle()

        assertTrue(
            "first session overwrote the second: was ${viewModel.quickConnectState.value}",
            viewModel.quickConnectState.value is QuickConnectUiState.Success,
        )
        coVerify(exactly = 0) { authRepository.pollQuickConnect("sec-1") }
        coVerify(exactly = 1) { authRepository.loginWithQuickConnect("http://server", "sec-2") }
    }

    @Test
    fun session_cancelDuringInitiate_repoReturningDespiteCancellation_doesNotResurrect() = runTest(mainDispatcherRule.testDispatcher) {
        val gate = CompletableDeferred<Unit>()
        coEvery { authRepository.isQuickConnectEnabled() } returns Result.success(true)
        coEvery { authRepository.initiateQuickConnect() } coAnswers {
            // A non-cooperative repository: cancellation is swallowed and the
            // call still answers. Only the session's ensureActive() guard
            // keeps this answer from resurrecting the session.
            try {
                gate.await()
            } catch (c: CancellationException) {
                // Swallowed on purpose — see the comment above.
            }
            Result.success(QuickConnectInfo(secret = "secret", code = "CODE"))
        }
        coEvery { authRepository.pollQuickConnect(any()) } returns Result.success(
            QuickConnectState(authenticated = true, secret = "secret")
        )
        coEvery { authRepository.loginWithQuickConnect(any(), any()) } returns
            Result.success(mockk<UserInfo>())

        val session = QuickConnectSession(this, authRepository)
        session.start("http://server")
        advanceUntilIdle()
        assertTrue(session.state.value is QuickConnectUiState.Initiating)

        session.cancel()
        assertTrue(session.state.value is QuickConnectUiState.Idle)

        gate.complete(Unit)
        advanceUntilIdle()

        assertTrue(
            "session resurrected after cancel: was ${session.state.value}",
            session.state.value is QuickConnectUiState.Idle,
        )
        coVerify(exactly = 0) { authRepository.pollQuickConnect(any()) }
        coVerify(exactly = 0) { authRepository.loginWithQuickConnect(any(), any()) }
    }
}

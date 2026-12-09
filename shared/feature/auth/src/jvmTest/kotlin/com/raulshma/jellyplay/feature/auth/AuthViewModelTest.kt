package com.raulshma.jellyplay.feature.auth

import com.raulshma.jellyplay.core.data.repository.AuthRepository
import com.raulshma.jellyplay.core.model.QuickConnectInfo
import com.raulshma.jellyplay.core.model.QuickConnectState
import com.raulshma.jellyplay.core.model.UserInfo
import com.raulshma.jellyplay.core.testfixtures.MainDispatcherRule
import com.raulshma.jellyplay.feature.auth.generated.resources.Res
import com.raulshma.jellyplay.feature.auth.generated.resources.auth_error_username_required
import com.raulshma.jellyplay.feature.auth.generated.resources.auth_login_failed
import com.raulshma.jellyplay.feature.auth.generated.resources.auth_qc_error_auth
import com.raulshma.jellyplay.feature.auth.generated.resources.auth_qc_error_check_availability
import com.raulshma.jellyplay.feature.auth.generated.resources.auth_qc_error_not_enabled
import com.raulshma.jellyplay.feature.auth.generated.resources.auth_qc_error_timeout
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import com.raulshma.jellyplay.core.ui.message.UiMessage

/**
 * Covers [AuthViewModel] QuickConnect error mapping and state transitions
 * (junit4 + mockk).
 *
 * Error-message assertions compare exact [UiMessage.Resource] identity against
 * the generated accessors: the message carries the resource unresolved, so the
 * test compares `Res.string` objects instead of resolved text, which also pins
 * the fallback-vs-exception-message choice.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class AuthViewModelTest {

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
    fun quickConnect_disabled_returnsError() = runTest(mainDispatcherRule.testDispatcher) {
        coEvery { authRepository.isQuickConnectEnabled() } returns Result.success(false)

        viewModel.startQuickConnect("http://server")

        advanceUntilIdle()
        val state = viewModel.quickConnectState.value
        assertTrue("expected Error, was $state", state is QuickConnectUiState.Error)
        assertEquals(
            UiMessage.Resource(Res.string.auth_qc_error_not_enabled),
            (state as QuickConnectUiState.Error).message,
        )
    }

    @Test
    fun quickConnect_enabledCheckFails_returnsErrorWithRawExceptionMessage() = runTest(mainDispatcherRule.testDispatcher) {
        coEvery { authRepository.isQuickConnectEnabled() } returns Result.failure(RuntimeException("boom"))

        viewModel.startQuickConnect("http://server")

        advanceUntilIdle()
        val state = viewModel.quickConnectState.value
        assertTrue("expected Error, was $state", state is QuickConnectUiState.Error)
        // A present exception message wins over the localized resource: the
        // string is only a fallback.
        assertEquals(
            UiMessage.Raw("boom"),
            (state as QuickConnectUiState.Error).message,
        )
    }

    @Test
    fun quickConnect_enabledCheckFails_withoutMessage_usesResourceFallback() = runTest(mainDispatcherRule.testDispatcher) {
        coEvery { authRepository.isQuickConnectEnabled() } returns Result.failure(RuntimeException())

        viewModel.startQuickConnect("http://server")

        advanceUntilIdle()
        val state = viewModel.quickConnectState.value
        assertTrue(state is QuickConnectUiState.Error)
        assertEquals(
            UiMessage.Resource(Res.string.auth_qc_error_check_availability),
            (state as QuickConnectUiState.Error).message,
        )
    }

    @Test
    fun quickConnect_initiateFails_returnsError() = runTest(mainDispatcherRule.testDispatcher) {
        coEvery { authRepository.isQuickConnectEnabled() } returns Result.success(true)
        coEvery { authRepository.initiateQuickConnect() } returns Result.failure(RuntimeException("no auth"))

        viewModel.startQuickConnect("http://server")

        advanceUntilIdle()
        val state = viewModel.quickConnectState.value
        assertTrue("expected Error, was $state", state is QuickConnectUiState.Error)
    }

    @Test
    fun quickConnect_pollAuthenticated_completesSuccess() = runTest(mainDispatcherRule.testDispatcher) {
        coEvery { authRepository.isQuickConnectEnabled() } returns Result.success(true)
        coEvery { authRepository.initiateQuickConnect() } returns Result.success(
            QuickConnectInfo(secret = "secret", code = "CODE")
        )
        coEvery { authRepository.pollQuickConnect("secret") } returns Result.success(
            QuickConnectState(authenticated = true, secret = "secret")
        )
        coEvery { authRepository.loginWithQuickConnect("http://server", "secret") } returns
            Result.success(mockk<UserInfo>())

        viewModel.startQuickConnect("http://server")

        advanceUntilIdle()
        assertTrue(
            "expected Success, was ${viewModel.quickConnectState.value}",
            viewModel.quickConnectState.value is QuickConnectUiState.Success
        )
    }

    @Test
    fun quickConnect_pollNeverAuthenticated_timesOut() = runTest(mainDispatcherRule.testDispatcher) {
        coEvery { authRepository.isQuickConnectEnabled() } returns Result.success(true)
        coEvery { authRepository.initiateQuickConnect() } returns Result.success(
            QuickConnectInfo(secret = "secret", code = "CODE")
        )
        coEvery { authRepository.pollQuickConnect("secret") } returns Result.success(
            QuickConnectState(authenticated = false, secret = "secret")
        )

        viewModel.startQuickConnect("http://server")

        advanceUntilIdle()
        val state = viewModel.quickConnectState.value
        assertTrue("expected Error, was $state", state is QuickConnectUiState.Error)
        assertEquals(
            UiMessage.Resource(Res.string.auth_qc_error_timeout),
            (state as QuickConnectUiState.Error).message,
        )
    }

    @Test
    fun quickConnect_pollFails_returnsError() = runTest(mainDispatcherRule.testDispatcher) {
        coEvery { authRepository.isQuickConnectEnabled() } returns Result.success(true)
        coEvery { authRepository.initiateQuickConnect() } returns Result.success(
            QuickConnectInfo(secret = "secret", code = "CODE")
        )
        coEvery { authRepository.pollQuickConnect("secret") } returns Result.failure(RuntimeException("network"))

        viewModel.startQuickConnect("http://server")

        advanceUntilIdle()
        assertTrue(viewModel.quickConnectState.value is QuickConnectUiState.Error)
    }

    @Test
    fun quickConnect_loginFails_returnsAuthError() = runTest(mainDispatcherRule.testDispatcher) {
        coEvery { authRepository.isQuickConnectEnabled() } returns Result.success(true)
        coEvery { authRepository.initiateQuickConnect() } returns Result.success(
            QuickConnectInfo(secret = "secret", code = "CODE")
        )
        coEvery { authRepository.pollQuickConnect("secret") } returns Result.success(
            QuickConnectState(authenticated = true, secret = "secret")
        )
        coEvery { authRepository.loginWithQuickConnect("http://server", "secret") } returns
            Result.failure(RuntimeException())

        viewModel.startQuickConnect("http://server")

        advanceUntilIdle()
        val state = viewModel.quickConnectState.value
        assertTrue("expected Error, was $state", state is QuickConnectUiState.Error)
        // A message-less login failure pins this arm's own resource: the
        // fallback is auth_qc_error_auth — not the polling or timeout strings
        // the neighboring arms use.
        assertEquals(
            UiMessage.Resource(Res.string.auth_qc_error_auth),
            (state as QuickConnectUiState.Error).message,
        )
    }

    @Test
    fun quickConnect_loginThrows_foldsIntoAuthError_insteadOfCrashing() = runTest(mainDispatcherRule.testDispatcher) {
        // The M2 pin (2026-11-17 regression analysis): persistSession throws
        // IllegalStateException through the repo's .onSuccess on a cipher
        // failure (wiped/rotated Keystore) — the network auth visibly
        // succeeded, then the unhandled throw in the polling coroutine would
        // crash the process. Same fold as the password leg: the throw lands
        // in the existing Error arm instead of killing viewModelScope.
        coEvery { authRepository.isQuickConnectEnabled() } returns Result.success(true)
        coEvery { authRepository.initiateQuickConnect() } returns Result.success(
            QuickConnectInfo(secret = "secret", code = "CODE")
        )
        coEvery { authRepository.pollQuickConnect("secret") } returns Result.success(
            QuickConnectState(authenticated = true, secret = "secret")
        )
        coEvery { authRepository.loginWithQuickConnect("http://server", "secret") } throws
            RuntimeException("keystore gone")

        viewModel.startQuickConnect("http://server")

        advanceUntilIdle()
        val state = viewModel.quickConnectState.value
        assertTrue("expected Error, was $state", state is QuickConnectUiState.Error)
        assertEquals(
            UiMessage.Raw("keystore gone"),
            (state as QuickConnectUiState.Error).message,
        )
    }

    @Test
    fun cancelQuickConnect_resetsToIdle() = runTest(mainDispatcherRule.testDispatcher) {
        coEvery { authRepository.isQuickConnectEnabled() } returns Result.success(true)
        coEvery { authRepository.initiateQuickConnect() } returns Result.success(
            QuickConnectInfo(secret = "secret", code = "CODE")
        )
        coEvery { authRepository.pollQuickConnect("secret") } returns Result.success(
            QuickConnectState(authenticated = false, secret = "secret")
        )

        viewModel.startQuickConnect("http://server")
        advanceUntilIdle()

        viewModel.cancelQuickConnect()

        assertTrue(
            "expected Idle, was ${viewModel.quickConnectState.value}",
            viewModel.quickConnectState.value is QuickConnectUiState.Idle
        )
    }

    // ------------------------------------------- login phase machine (LoginScreen)

    /**
     * Pins the VM-owned login machine that replaced LoginScreen's
     * `isLoggingIn` rememberSaveable flag — whose only writer lived in the
     * result callback, so a process death mid-login restored a stuck `true`
     * that disabled the submit button forever (the recorded `pinVerifying`
     * bug shape, worse because saveable PERSISTED it).
     */

    @Test
    fun freshViewModel_constructsIdleWithNoError() {
        // The process-death proxy: a brand-new AuthViewModel is the state a
        // recreated process boots with — never a stuck Submitting.
        assertEquals(LoginPhase.Idle, viewModel.loginPhase.value)
        assertNull(viewModel.loginError.value)
    }

    @Test
    fun login_failure_parksTypedServerError_andSettlesPhaseToIdle() = runTest(mainDispatcherRule.testDispatcher) {
        coEvery { authRepository.login("http://server", "u", "p") } returns
            Result.failure(RuntimeException("bad creds"))
        var result: Result<Unit>? = null

        viewModel.login("http://server", "u", "p") { result = it }
        advanceUntilIdle()

        assertEquals(LoginPhase.Idle, viewModel.loginPhase.value)
        assertEquals(
            LoginError(LoginFieldError.SERVER, UiMessage.Raw("bad creds")),
            viewModel.loginError.value,
        )
        assertTrue("failure must reach the callback", result!!.isFailure)
    }

    @Test
    fun login_failureWithoutMessage_usesLocalizedFallback() = runTest(mainDispatcherRule.testDispatcher) {
        coEvery { authRepository.login("http://server", "u", "p") } returns
            Result.failure(IllegalStateException())

        viewModel.login("http://server", "u", "p") {}
        advanceUntilIdle()

        assertEquals(
            LoginError(LoginFieldError.SERVER, UiMessage.Resource(Res.string.auth_login_failed)),
            viewModel.loginError.value,
        )
    }

    @Test
    fun login_thrownRepositoryRead_foldsToFailure_andSettlesPhase() = runTest(mainDispatcherRule.testDispatcher) {
        // The getUsersForServer eternal-spinner class: a thrown read must not
        // strand the machine in Submitting forever — it folds into the
        // failure path so the phase settles and the error surfaces.
        coEvery { authRepository.login("http://server", "u", "p") } throws RuntimeException("db gone")
        var result: Result<Unit>? = null

        viewModel.login("http://server", "u", "p") { result = it }
        advanceUntilIdle()

        assertEquals(LoginPhase.Idle, viewModel.loginPhase.value)
        assertEquals(
            LoginError(LoginFieldError.SERVER, UiMessage.Raw("db gone")),
            viewModel.loginError.value,
        )
        assertTrue(result!!.isFailure)
    }

    @Test
    fun login_success_settlesPhaseBeforeCallback() = runTest(mainDispatcherRule.testDispatcher) {
        coEvery { authRepository.login("http://server", "u", "p") } returns Result.success(mockk<UserInfo>())
        var phaseAtCallback: LoginPhase? = null
        var errorAtCallback: LoginError? = null

        viewModel.login("http://server", "u", "p") {
            phaseAtCallback = viewModel.loginPhase.value
            errorAtCallback = viewModel.loginError.value
        }
        advanceUntilIdle()

        // The callback's navigation must land with the machine already
        // settled — a fresh screen never mounts mid-spinner.
        assertEquals(LoginPhase.Idle, phaseAtCallback)
        assertNull(errorAtCallback)
    }

    @Test
    fun login_submitWhileSubmitting_isDropped() = runTest(mainDispatcherRule.testDispatcher) {
        val gate = CompletableDeferred<Unit>()
        coEvery { authRepository.login("http://server", "u", "p") } coAnswers {
            gate.await()
            Result.success(mockk<UserInfo>())
        }

        viewModel.login("http://server", "u", "p") {}
        advanceUntilIdle()
        assertEquals(LoginPhase.Submitting, viewModel.loginPhase.value)

        // A second submit while one is in flight: dropped before reaching the
        // repository (the strict mockk would throw on the unstubbed call).
        viewModel.login("http://server", "u", "OTHER") {}
        advanceUntilIdle()

        gate.complete(Unit)
        advanceUntilIdle()

        assertEquals(LoginPhase.Idle, viewModel.loginPhase.value)
        coVerify(exactly = 1) { authRepository.login(any(), any(), any()) }
    }

    @Test
    fun loginError_setAndClear_byScreenIntents() = runTest(mainDispatcherRule.testDispatcher) {
        viewModel.setLoginFieldError(
            LoginFieldError.USERNAME,
            UiMessage.Resource(Res.string.auth_error_username_required),
        )
        assertEquals(
            LoginError(LoginFieldError.USERNAME, UiMessage.Resource(Res.string.auth_error_username_required)),
            viewModel.loginError.value,
        )

        viewModel.clearLoginError()
        assertNull(viewModel.loginError.value)
    }
}

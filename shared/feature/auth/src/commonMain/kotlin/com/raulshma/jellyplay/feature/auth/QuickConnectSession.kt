package com.raulshma.jellyplay.feature.auth

import com.raulshma.jellyplay.core.concurrency.PollSpec
import com.raulshma.jellyplay.core.concurrency.boundedPoll
import com.raulshma.jellyplay.core.data.repository.AuthRepository
import com.raulshma.jellyplay.core.model.QuickConnectState
import com.raulshma.jellyplay.core.ui.message.UiMessage
import com.raulshma.jellyplay.feature.auth.generated.resources.Res
import com.raulshma.jellyplay.feature.auth.generated.resources.auth_qc_error_auth
import com.raulshma.jellyplay.feature.auth.generated.resources.auth_qc_error_check_availability
import com.raulshma.jellyplay.feature.auth.generated.resources.auth_qc_error_initiate
import com.raulshma.jellyplay.feature.auth.generated.resources.auth_qc_error_not_enabled
import com.raulshma.jellyplay.feature.auth.generated.resources.auth_qc_error_polling
import com.raulshma.jellyplay.feature.auth.generated.resources.auth_qc_error_timeout
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed class QuickConnectUiState {
    data object Idle : QuickConnectUiState()
    data object Initiating : QuickConnectUiState()
    data class WaitingForApproval(val code: String, val secret: String) : QuickConnectUiState()
    data object Authenticating : QuickConnectUiState()
    data object Success : QuickConnectUiState()
    data class Error(val message: AuthMessage) : QuickConnectUiState()
}

/**
 * The Quick Connect approval wait behind [AuthViewModel] — one tracked job
 * owns the whole sequence (enabled check → initiate → approval poll → login),
 * so [cancel] and a superseding [start] reach the flow at EVERY point, not
 * only once polling begins. (The former ViewModel shape tracked only the
 * inner polling job: a cancel during the enabled/initiate suspends cancelled
 * a null/stale handle, and the untracked outer coroutine then resurrected
 * [QuickConnectUiState.WaitingForApproval] + polling underneath the Idle the
 * cancel had just set.)
 *
 * [ensureActive] guards every state write after a suspend, so a repository
 * call that returns despite cancellation (a non-cooperative suspend) cannot
 * resurrect a superseded/cancelled session either.
 */
class QuickConnectSession(
    private val scope: CoroutineScope,
    private val authRepository: AuthRepository,
) {
    private val _state = MutableStateFlow<QuickConnectUiState>(QuickConnectUiState.Idle)

    /** Read-through flow: `.value` reads stay synchronous for every collector. */
    val state: StateFlow<QuickConnectUiState> = _state.asStateFlow()

    private var job: Job? = null

    fun start(serverAddress: String) {
        job?.cancel()
        _state.value = QuickConnectUiState.Initiating
        // Assigned synchronously — the handle exists before any suspend, so a
        // cancel in the enabled/initiate window always finds the live job.
        job = scope.launch {
            val enabledResult = authRepository.isQuickConnectEnabled()
            ensureActive()
            if (enabledResult.isFailure) {
                _state.value = QuickConnectUiState.Error(
                    UiMessage.of(enabledResult, Res.string.auth_qc_error_check_availability)
                )
                return@launch
            }
            if (enabledResult.getOrNull() != true) {
                _state.value = QuickConnectUiState.Error(
                    UiMessage.Resource(Res.string.auth_qc_error_not_enabled)
                )
                return@launch
            }

            val initiateResult = authRepository.initiateQuickConnect()
            ensureActive()
            if (initiateResult.isFailure) {
                _state.value = QuickConnectUiState.Error(
                    UiMessage.of(initiateResult, Res.string.auth_qc_error_initiate)
                )
                return@launch
            }

            val qcInfo = initiateResult.getOrNull()!!
            _state.value = QuickConnectUiState.WaitingForApproval(
                code = qcInfo.code,
                secret = qcInfo.secret,
            )

            // The approval wait is a boundedPoll (a bounded
            // wait-for-one-answer): a 3 s head start before the first
            // probe — the user needs to read the code — then one probe
            // per 3 s round, 40 rounds ≈ 2 minutes before the timeout
            // error. Authenticated/Failed stop the poll (non-null); a
            // pending round answers null; exhaustion maps to the timeout
            // error below. Cancellation (cancel/close) unwinds through
            // the poll's gaps.
            val answer = boundedPoll(
                PollSpec(
                    initialDelayMs = 3_000,
                    intervalMs = 3_000,
                    maxAttempts = 40,
                ),
            ) { _ ->
                val pollResult = authRepository.pollQuickConnect(qcInfo.secret)
                when {
                    pollResult.isFailure -> QuickConnectPollAnswer.Failed(pollResult)
                    pollResult.getOrNull()?.authenticated == true ->
                        QuickConnectPollAnswer.Authenticated
                    else -> null
                }
            }
            ensureActive()
            when (answer) {
                null -> _state.value = QuickConnectUiState.Error(
                    UiMessage.Resource(Res.string.auth_qc_error_timeout)
                )
                is QuickConnectPollAnswer.Failed -> _state.value =
                    QuickConnectUiState.Error(
                        UiMessage.of(answer.result, Res.string.auth_qc_error_polling)
                    )
                QuickConnectPollAnswer.Authenticated -> {
                    _state.value = QuickConnectUiState.Authenticating
                    // Same fold as the password leg (login): persistSession
                    // throws through the repo's .onSuccess on a cipher
                    // failure (wiped/rotated Keystore) — an uncaught throw
                    // here would kill the polling coroutine and crash the
                    // process exactly when Quick Connect visibly succeeded.
                    // Cancellation still propagates.
                    val loginResult = try {
                        authRepository.loginWithQuickConnect(
                            serverAddress, qcInfo.secret
                        )
                    } catch (c: CancellationException) {
                        throw c
                    } catch (t: Throwable) {
                        Result.failure(t)
                    }
                    ensureActive()
                    _state.value = if (loginResult.isSuccess) {
                        QuickConnectUiState.Success
                    } else {
                        QuickConnectUiState.Error(
                            UiMessage.of(loginResult, Res.string.auth_qc_error_auth)
                        )
                    }
                }
            }
        }
    }

    /** User cancel/reset: stops the flow at any point and lands [QuickConnectUiState.Idle] unconditionally. */
    fun cancel() {
        job?.cancel()
        job = null
        _state.value = QuickConnectUiState.Idle
    }

    /** Owner-teardown ([AuthViewModel.onCleared]): stops the flow without touching [state]. */
    fun close() {
        job?.cancel()
        job = null
    }
}

/**
 * One round's answer for the QuickConnect approval poll in
 * [QuickConnectSession.start] — the stop-or-wait vocabulary
 * [boundedPoll] asks for, where a pending round is a `null` answer and owns
 * no variant:
 *
 *  - **[QuickConnectPollAnswer.Authenticated]** — the user approved on their
 *    device; the poll stops and the login proceeds.
 *  - **[QuickConnectPollAnswer.Failed]** — the poll call itself errored; the
 *    poll stops too (a failing endpoint is not re-attempted today) and
 *    carries the failed [Result] so the error state keeps the
 *    exception-vs-resource fold ([UiMessage.of]) — distinguishable from the
 *    exhaustion timeout, which carries the bare resource.
 */
private sealed interface QuickConnectPollAnswer {
    data object Authenticated : QuickConnectPollAnswer

    data class Failed(val result: Result<QuickConnectState>) : QuickConnectPollAnswer
}

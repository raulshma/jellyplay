package com.raulshma.jellyplay.feature.settings

import com.raulshma.jellyplay.core.concurrency.PollSpec
import com.raulshma.jellyplay.core.concurrency.boundedPoll
import com.raulshma.jellyplay.core.data.repository.AuthRepository
import com.raulshma.jellyplay.core.network.api.JellyPlaySeerrRoutes
import com.raulshma.jellyplay.core.network.api.JellyPlaySeerrStatus
import com.raulshma.jellyplay.core.ui.viewmodel.MutableComposeState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch

/**
 * The ONE fold from a failed bridge operation's [Throwable] to its
 * [SeerrBridgeFailure]: a usable message renders verbatim ([Reported]),
 * anything else lands the call site's declared [fallback]. Every bridge
 * failure arm routes here — **a second hand-fold of this mapping is a
 * defect** (the five verbatim copies this replaced).
 */
internal fun Throwable.bridgeFailure(fallback: SeerrBridgeFailure.Fallback): SeerrBridgeFailure =
    message?.takeIf { it.isNotBlank() }?.let(SeerrBridgeFailure::Reported)
        ?: SeerrBridgeFailure.Declared(fallback)

/**
 * The via-server bridge lifecycle behind [SeerrSettingsViewModel] — ONE
 * owner for the phase machine ([phase]), the plugin-reported link truth
 * ([bridgeStatus]), and every launch that drives them, so the status
 * fetch, the Quick Connect pairing ([start]) and the logout ([logout])
 * can no longer interleave as unmanaged coroutines (the former shape's
 * retry-fetch landing mid-poll is still absorbed — see the poll's re-arm).
 *
 * State is Compose snapshot state ([MutableComposeState]), deliberately
 * NOT `StateFlow`: the pane reads the ViewModel's plain derived getters
 * synchronously inside composition (`bridgeStatus`, `bridgeBusy`, …),
 * and snapshot reads — unlike `StateFlow.value` — are Compose-observed
 * (the `GeneratedPlaylistState` split). A flow surface would have forced
 * collectAsState rewrites at every read-site, and a `stateIn` mirror
 * would have opened an async stale window for synchronous `.value`
 * readers. The ViewModel's getters delegate straight here, so read
 * semantics are byte-identical to the in-VM fields they replace.
 *
 * The verbs fail CLOSED on the nullable seams (the ViewModel's
 * construction pattern): an unwired plugin route or Auth repository
 * makes its verb a no-op, exactly as the guarded call sites did.
 */
class SeerrBridgeController(
    private val scope: CoroutineScope,
    private val pluginApiClient: JellyPlaySeerrRoutes?,
    private val authRepository: AuthRepository?,
) {
    private val _phase =
        MutableComposeState<SeerrBridgeQuickConnectPhase>(SeerrBridgeQuickConnectPhase.Idle)

    /** The bridge operation/pairing machine — see [SeerrBridgeQuickConnectPhase]. */
    val phase: SeerrBridgeQuickConnectPhase get() = _phase.value

    private val _bridgeStatus = MutableComposeState<JellyPlaySeerrStatus?>(null)

    /** The plugin's last-reported Seerr bridge status (null before the first successful fetch). */
    val bridgeStatus: JellyPlaySeerrStatus? get() = _bridgeStatus.value

    /** The Quick Connect pairing job; cancelled on [cancel]/mode-exit/restart. */
    private var quickConnectJob: Job? = null

    /** The public status re-fetch job ([refreshStatus]); a new fetch supersedes the parked one. */
    private var statusFetchJob: Job? = null

    // No logout job handle: [logout]'s admission guard refuses a second logout
    // while LoggingOut, so there is never a parked logout to supersede or
    // cancel — the launch is scope-owned (dies with the VM) and its nested
    // status fetch rides it, as before.

    /**
     * The ONE admission guard shared by [start] and [logout] (formerly two
     * verbatim copies): only [SeerrBridgeQuickConnectPhase.Idle] and
     * [SeerrBridgeQuickConnectPhase.Failed] admit a new operation — a
     * restart after a failure is the retry path; any live phase refuses.
     */
    private fun admitOperation(): Boolean = when (_phase.value) {
        is SeerrBridgeQuickConnectPhase.Idle,
        is SeerrBridgeQuickConnectPhase.Failed,
            -> true

        else -> false
    }

    /**
     * Public re-fetch of the bridge status (the pane's retry affordance),
     * launched and tracked here so a superseded fetch can no longer land
     * unmanaged over a newer one. A fetch landing mid-pairing still writes
     * its terminal phase — the poll re-arms around it (see
     * [pollBridgeQuickConnect]).
     */
    fun refreshStatus() {
        if (pluginApiClient == null) return
        statusFetchJob?.cancel()
        statusFetchJob = scope.launch { fetchBridgeStatus() }
    }

    /**
     * The status fetch: the pane's linked/unlinked/configured truth comes from
     * the plugin (per-user session state), NOT from any client-side credential
     * store — the bridge session lives server-side. A failure carries the
     * transport text verbatim ([SeerrBridgeFailure.Reported]) or the declared
     * [SeerrBridgeFailure.Fallback.StatusUnreachable] fallback; the previous
     * status stays (a stale link state beats a blank pane) and the failure
     * renders in the pane's banner. Phase exit is [SeerrBridgeQuickConnectPhase.Idle]
     * on success and [SeerrBridgeQuickConnectPhase.Failed] on failure — the
     * finalize path relies on that landing [SeerrBridgeQuickConnectPhase.Idle]
     * (it skips its own terminal write).
     */
    private suspend fun fetchBridgeStatus() {
        val client = pluginApiClient ?: return
        _phase.value = SeerrBridgeQuickConnectPhase.StatusFetch
        val result = client.seerrStatus()
        // A cancelled/superseded fetch whose repo returned anyway must not
        // resurrect its terminal write over the newer operation.
        currentCoroutineContext().ensureActive()
        result.fold(
            onSuccess = { status ->
                _bridgeStatus.value = status
                _phase.value = SeerrBridgeQuickConnectPhase.Idle
            },
            onFailure = { failure ->
                _phase.value = SeerrBridgeQuickConnectPhase.Failed(
                    failure.bridgeFailure(SeerrBridgeFailure.Fallback.StatusUnreachable),
                )
            },
        )
    }

    /**
     * The Quick Connect link flow — the AuthViewModel discipline (availability
     * check → initiate → code display → poll → finalize) with the plugin's
     * `JellyPlaySeerrRoutes.seerrLogin` as the finalize step: the plugin
     * authorizes the JELLYFIN Quick Connect secret server-side and SSOs into
     * Seerr with it, so the client never handles a Seerr credential. Failures
     * land as [SeerrBridgeQuickConnectPhase.Failed]; success re-fetches the
     * status (linked). Admission is [admitOperation]'s.
     */
    fun start() {
        val client = pluginApiClient ?: return
        val repo = authRepository ?: return
        if (!admitOperation()) return
        cancel()
        quickConnectJob = scope.launch {
            _phase.value = SeerrBridgeQuickConnectPhase.Starting
            val qcEnabledResult = repo.isQuickConnectEnabled()
            currentCoroutineContext().ensureActive()
            val qcEnabled = qcEnabledResult.fold(
                onSuccess = { it },
                onFailure = { null },
            )
            if (qcEnabled != true) {
                _phase.value =
                    SeerrBridgeQuickConnectPhase.Failed(SeerrBridgeFailure.Declared(SeerrBridgeFailure.Fallback.QuickConnectDisabled))
                return@launch
            }
            val qcInfoResult = repo.initiateQuickConnect()
            currentCoroutineContext().ensureActive()
            val qcInfo = qcInfoResult.fold(
                onSuccess = { it },
                onFailure = { failure ->
                    _phase.value = SeerrBridgeQuickConnectPhase.Failed(
                        failure.bridgeFailure(SeerrBridgeFailure.Fallback.QuickConnectFailed),
                    )
                    null
                },
            ) ?: return@launch
            _phase.value = SeerrBridgeQuickConnectPhase.WaitingForApproval(qcInfo.code)
            pollBridgeQuickConnect(client, repo, qcInfo.code, qcInfo.secret)
        }
    }

    /**
     * The approval poll (the AuthViewModel cadence: a 3 s head start, then
     * one probe per [QC_POLL_INTERVAL_MS] round, [QC_MAX_ATTEMPTS] total)
     * as a [boundedPoll]: an approved round answers
     * [BridgePollAnswer.Authenticated], a failed probe answers
     * [BridgePollAnswer.Failed], a pending round answers null, and
     * exhaustion maps to the declared timeout below.
     *
     * Each round re-arms [SeerrBridgeQuickConnectPhase.WaitingForApproval]
     * before probing — a status fetch landing mid-poll (the retry button
     * has no pairing guard) writes a terminal phase and would otherwise
     * strand the machine out of the pairing while the loop runs. On
     * approval the finalize runs (`JellyPlaySeerrRoutes.seerrLogin` with
     * the secret) and lands Idle (via the nested status fetch) or Failed;
     * on exhaustion the declared timeout fallback lands as Failed — which
     * also clears the stranded code (declared v0.11.10 fix: the legacy
     * write left the code standing on screen, so the timed-out code stayed
     * visible and the start guard blocked a restart until the user found
     * the cancel button).
     */
    private suspend fun pollBridgeQuickConnect(
        client: JellyPlaySeerrRoutes,
        repo: AuthRepository,
        code: String,
        secret: String,
    ) {
        val answer = boundedPoll(
            PollSpec(
                initialDelayMs = QC_POLL_INTERVAL_MS,
                intervalMs = QC_POLL_INTERVAL_MS,
                maxAttempts = QC_MAX_ATTEMPTS,
            ),
        ) { _ ->
            if (_phase.value !is SeerrBridgeQuickConnectPhase.WaitingForApproval) {
                _phase.value = SeerrBridgeQuickConnectPhase.WaitingForApproval(code)
            }
            repo.pollQuickConnect(secret).fold(
                onSuccess = { if (it.authenticated) BridgePollAnswer.Authenticated else null },
                onFailure = { BridgePollAnswer.Failed(it) },
            )
        }
        currentCoroutineContext().ensureActive()
        when (answer) {
            null -> _phase.value =
                SeerrBridgeQuickConnectPhase.Failed(
                    SeerrBridgeFailure.Declared(SeerrBridgeFailure.Fallback.QuickConnectTimeout),
                )

            is BridgePollAnswer.Failed -> _phase.value = SeerrBridgeQuickConnectPhase.Failed(
                answer.failure.bridgeFailure(SeerrBridgeFailure.Fallback.QuickConnectFailed),
            )

            BridgePollAnswer.Authenticated -> {
                _phase.value = SeerrBridgeQuickConnectPhase.Finalizing
                val loginResult = client.seerrLogin(
                    authType = QC_AUTH_TYPE,
                    username = null,
                    password = null,
                    quickConnectSecret = secret,
                )
                currentCoroutineContext().ensureActive()
                loginResult.fold(
                    onSuccess = { fetchBridgeStatus() },
                    onFailure = { failure ->
                        _phase.value = SeerrBridgeQuickConnectPhase.Failed(
                            failure.bridgeFailure(SeerrBridgeFailure.Fallback.LoginFailed),
                        )
                    },
                )
            }
        }
    }

    /**
     * Cancels an in-flight Quick Connect flow (cancel button, mode exit,
     * restart). The server-side QC request simply expires; nothing to revoke.
     * Every phase whose writer was the just-cancelled job returns to
     * [SeerrBridgeQuickConnectPhase.Idle] (including Finalizing — a dead
     * finalize must not leave the legacy stuck-busy); a
     * [SeerrBridgeQuickConnectPhase.Failed] banner is KEPT (cancel is not
     * the failure's dismissal — pinned quirk, unlike the auth session's
     * cancel-to-Idle). The status fetch is deliberately NOT cancelled here:
     * its terminal landing is the finalize contract and the poll re-arms
     * around a mid-pairing landing; [refreshStatus] supersedes a parked
     * fetch instead.
     */
    fun cancel() {
        quickConnectJob?.cancel()
        quickConnectJob = null
        when (_phase.value) {
            is SeerrBridgeQuickConnectPhase.Starting,
            is SeerrBridgeQuickConnectPhase.WaitingForApproval,
            is SeerrBridgeQuickConnectPhase.Finalizing,
                -> _phase.value = SeerrBridgeQuickConnectPhase.Idle

            else -> Unit
        }
    }

    /**
     * The mode-entry reset: entering via-server mode lands
     * [SeerrBridgeQuickConnectPhase.Idle] unconditionally (the legacy
     * `_bridgeFailure = null` — a fresh entry clears a Failed banner too).
     * The caller runs [cancel] first, then this, then [refreshStatus].
     */
    fun resetToIdle() {
        _phase.value = SeerrBridgeQuickConnectPhase.Idle
    }

    /**
     * Unlinks the server-side Seerr session (the plugin deletes the per-user
     * cookies — the client holds no session to clear) and re-fetches the
     * status so the pane flips to unlinked. Failures surface as
     * [SeerrBridgeQuickConnectPhase.Failed]; the status re-fetch only runs on
     * success (it lands the terminal [SeerrBridgeQuickConnectPhase.Idle]).
     * Admission is [admitOperation]'s.
     */
    fun logout() {
        val client = pluginApiClient ?: return
        if (!admitOperation()) return
        scope.launch {
            _phase.value = SeerrBridgeQuickConnectPhase.LoggingOut
            val result = client.seerrLogout()
            currentCoroutineContext().ensureActive()
            result.fold(
                onSuccess = { fetchBridgeStatus() },
                onFailure = { failure ->
                    _phase.value = SeerrBridgeQuickConnectPhase.Failed(
                        failure.bridgeFailure(SeerrBridgeFailure.Fallback.LogoutFailed),
                    )
                },
            )
        }
    }

    private companion object {
        /** The plugin login route's quick-connect authType (the wire contract's vocabulary). */
        const val QC_AUTH_TYPE = "quickconnect"

        /** The approval poll cadence (the AuthViewModel Quick Connect discipline). */
        const val QC_POLL_INTERVAL_MS = 3_000L

        /** Poll attempts before the declared timeout (~2 minutes of approval window). */
        const val QC_MAX_ATTEMPTS = 40
    }
}

/**
 * One round's answer for the bridge approval poll in
 * [SeerrBridgeController.pollBridgeQuickConnect] — the stop-or-wait
 * vocabulary [boundedPoll] asks for, where a pending round is a `null`
 * answer and owns no variant (the auth `QuickConnectSession` shape):
 *
 *  - **[BridgePollAnswer.Authenticated]** — the user approved on their
 *    device; the poll stops and the plugin login (finalize) proceeds.
 *  - **[BridgePollAnswer.Failed]** — the poll call itself errored; the
 *    poll stops too and carries the [Throwable] so the failure keeps the
 *    reported-vs-declared fold ([bridgeFailure]) — distinguishable from
 *    the exhaustion timeout, which is declared-only.
 */
private sealed interface BridgePollAnswer {
    data object Authenticated : BridgePollAnswer

    data class Failed(val failure: Throwable) : BridgePollAnswer
}

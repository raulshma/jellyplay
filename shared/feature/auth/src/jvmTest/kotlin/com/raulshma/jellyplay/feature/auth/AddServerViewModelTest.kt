package com.raulshma.jellyplay.feature.auth

import com.raulshma.jellyplay.core.data.repository.AuthRepository
import com.raulshma.jellyplay.core.data.repository.ServerDiscoveryRepository
import com.raulshma.jellyplay.core.datastore.network.NetworkOfflineSlice
import com.raulshma.jellyplay.core.datastore.network.NetworkOfflineStore
import com.raulshma.jellyplay.core.model.DiscoveredServer
import com.raulshma.jellyplay.core.model.ServerInfo
import com.raulshma.jellyplay.core.testfixtures.MainDispatcherRule
import com.raulshma.jellyplay.feature.auth.generated.resources.Res
import com.raulshma.jellyplay.feature.auth.generated.resources.auth_error_cleartext
import com.raulshma.jellyplay.feature.auth.generated.resources.auth_error_connection_failed
import com.raulshma.jellyplay.feature.auth.generated.resources.auth_error_local_network_denied
import com.raulshma.jellyplay.feature.auth.generated.resources.auth_error_resolve_address
import com.raulshma.jellyplay.feature.auth.generated.resources.auth_error_server_address_required
import com.raulshma.jellyplay.feature.auth.generated.resources.auth_error_ssl
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import com.raulshma.jellyplay.core.ui.message.UiMessage

/**
 * Pins the connection-failure classifier to its branch table (message identity
 * via [UiMessage.Resource] / [UiMessage.Raw]), the blank-address guard, and the
 * SSDP discovery flow's dedupe/complete/failure behavior. The
 * [LocalNetworkStatus] seam is faked inline (hand-rolled lambda over the fun
 * interface).
 *
 * Also covers the self-signed trust grant flow: TLS-trust failures surface the
 * trust dialog state, and confirm persists the canonical host through
 * [NetworkOfflineStore] and retries the same connect. The store is mockk'd
 * (final DataStore-backed class — the pref→config mapping itself is covered by
 * OkHttpConfigProviderImplTest in core:data).
 *
 * Assertions read the sealed connect/discovery phases
 * ([AddServerConnectPhase] / [AddServerDiscoveryPhase]) through the
 * file-local helpers below; the phase machine's own transition pins live in
 * AddServerViewModelPhaseTest.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class AddServerViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private lateinit var authRepository: AuthRepository
    private lateinit var serverDiscoveryRepository: ServerDiscoveryRepository
    private lateinit var networkOfflineStore: NetworkOfflineStore
    private var blamePermission: Boolean = false
    private lateinit var viewModel: AddServerViewModel

    @Before
    fun setUp() {
        authRepository = mockk(relaxed = true)
        serverDiscoveryRepository = mockk()
        networkOfflineStore = mockk(relaxed = true)
        viewModel = AddServerViewModel(
            authRepository = authRepository,
            serverDiscoveryRepository = serverDiscoveryRepository,
            localNetworkStatus = LocalNetworkStatus { _ -> blamePermission },
            networkOfflineStore = networkOfflineStore,
        )
    }

    // The phase machine replaced the flat flags; these helpers keep the
    // assertions reading like the classifier-identity pins they are.

    private fun connectError(state: AddServerUiState): AuthMessage? =
        when (val phase = state.connectPhase) {
            is AddServerConnectPhase.Failed -> phase.error
            is AddServerConnectPhase.TlsTrustPending -> phase.error
            AddServerConnectPhase.Idle, AddServerConnectPhase.Connecting -> null
        }

    private fun trustAddress(state: AddServerUiState): String? =
        (state.connectPhase as? AddServerConnectPhase.TlsTrustPending)?.address

    private fun isConnecting(state: AddServerUiState): Boolean =
        state.connectPhase is AddServerConnectPhase.Connecting

    // ------------------------------------------------------ connect (manual)

    @Test
    fun connectToServer_blankAddress_setsRequiredError_withoutCallingRepository() = runTest(mainDispatcherRule.testDispatcher) {
        var resultInvoked = false
        viewModel.connectToServer("   ") { resultInvoked = true }

        advanceUntilIdle()
        assertEquals(
            UiMessage.Resource(Res.string.auth_error_server_address_required),
            connectError(viewModel.uiState.value),
        )
        // The blank address returns before launching, so neither the
        // repository nor the callback ever run.
        assertFalse(resultInvoked)
        coVerify(exactly = 0) { authRepository.addServer(any()) }
    }

    @Test
    fun connectToServer_unknownHost_resolvesToLocalResource() = runTest(mainDispatcherRule.testDispatcher) {
        coEvery { authRepository.addServer("http://server") } returns
            Result.failure(java.net.UnknownHostException("server"))

        viewModel.connectToServer("http://server") {}

        advanceUntilIdle()
        assertEquals(
            UiMessage.Resource(Res.string.auth_error_resolve_address),
            connectError(viewModel.uiState.value),
        )
    }

    @Test
    fun connectToServer_wrappedRootCause_classifiesInnermostCause() = runTest(mainDispatcherRule.testDispatcher) {
        // getRootCause walks the chain: the wrapper is a plain RuntimeError,
        // the SSLException at the bottom must win the classification.
        coEvery { authRepository.addServer("https://server") } returns
            Result.failure(RuntimeException("wrapper", javax.net.ssl.SSLException("handshake failed")))

        viewModel.connectToServer("https://server") {}

        advanceUntilIdle()
        assertEquals(
            UiMessage.Resource(Res.string.auth_error_ssl),
            connectError(viewModel.uiState.value),
        )
    }

    @Test
    fun connectToServer_cleartextMessageInRootCause_mapsToCleartextResource() = runTest(mainDispatcherRule.testDispatcher) {
        // Cleartext traffic permitted is surfaced by OkHttp inside a plain
        // IOException message, not an exception type.
        coEvery { authRepository.addServer("http://server") } returns
            Result.failure(java.io.IOException("Cleartext HTTP traffic to server not permitted"))

        viewModel.connectToServer("http://server") {}

        advanceUntilIdle()
        assertEquals(
            UiMessage.Resource(Res.string.auth_error_cleartext),
            connectError(viewModel.uiState.value),
        )
    }

    @Test
    fun connectToServer_permissionBlamedTimeout_mapsToLocalNetworkDenied() = runTest(mainDispatcherRule.testDispatcher) {
        blamePermission = true
        coEvery { authRepository.addServer("http://192.168.1.10:8096") } returns
            Result.failure(java.net.SocketTimeoutException("connect timed out"))

        viewModel.connectToServer("http://192.168.1.10:8096") {}

        advanceUntilIdle()
        assertEquals(
            UiMessage.Resource(Res.string.auth_error_local_network_denied),
            connectError(viewModel.uiState.value),
        )
    }

    @Test
    fun connectToServer_permissionBlameIgnored_forNonPermissionFailures() = runTest(mainDispatcherRule.testDispatcher) {
        // The blame only reclassifies timeout/connect/resolve failures; an
        // SSL failure against a LAN host keeps its specific message.
        blamePermission = true
        coEvery { authRepository.addServer("https://192.168.1.10:8920") } returns
            Result.failure(javax.net.ssl.SSLException("bad cert"))

        viewModel.connectToServer("https://192.168.1.10:8920") {}

        advanceUntilIdle()
        assertEquals(
            UiMessage.Resource(Res.string.auth_error_ssl),
            connectError(viewModel.uiState.value),
        )
    }

    @Test
    fun connectToServer_shortRawMessage_carriedRaw() = runTest(mainDispatcherRule.testDispatcher) {
        coEvery { authRepository.addServer("http://server") } returns
            Result.failure(RuntimeException("boom"))

        viewModel.connectToServer("http://server") {}

        advanceUntilIdle()
        assertEquals(
            UiMessage.Raw("boom"),
            connectError(viewModel.uiState.value),
        )
    }

    @Test
    fun connectToServer_orgPrefixedMessage_fallsBackToGenericResource() = runTest(mainDispatcherRule.testDispatcher) {
        // SDK exception messages starting with "org." are treated as noise —
        // the user gets the generic failure string.
        coEvery { authRepository.addServer("http://server") } returns
            Result.failure(RuntimeException("org.jellyfin.sdk.ApiException: something"))

        viewModel.connectToServer("http://server") {}

        advanceUntilIdle()
        assertEquals(
            UiMessage.Resource(Res.string.auth_error_connection_failed),
            connectError(viewModel.uiState.value),
        )
    }

    @Test
    fun connectToServer_success_reportsResult_andClearsConnecting() = runTest(mainDispatcherRule.testDispatcher) {
        val info = mockk<ServerInfo>()
        coEvery { authRepository.addServer("http://server") } returns Result.success(info)
        var received: Result<ServerInfo>? = null

        viewModel.connectToServer("http://server") { received = it }

        advanceUntilIdle()
        assertTrue(received?.isSuccess == true)
        assertNull(connectError(viewModel.uiState.value))
        assertFalse(isConnecting(viewModel.uiState.value))
    }

    @Test
    fun updateManualAddress_clearsConnectError() = runTest(mainDispatcherRule.testDispatcher) {
        coEvery { authRepository.addServer("http://server") } returns
            Result.failure(RuntimeException("boom"))
        viewModel.connectToServer("http://server") {}
        advanceUntilIdle()
        assertTrue(connectError(viewModel.uiState.value) != null)

        viewModel.updateManualAddress("http://other")

        assertEquals("http://other", viewModel.uiState.value.manualAddress)
        assertNull(connectError(viewModel.uiState.value))
    }

    // ------------------------------------------------------ self-signed trust

    @Test
    fun connectToServer_tlsFailure_onHttps_setsTrustPromptAddress() = runTest(mainDispatcherRule.testDispatcher) {
        coEvery { authRepository.addServer("https://selfsigned.example.com") } returns
            Result.failure(javax.net.ssl.SSLHandshakeException("PKIX path building failed"))

        viewModel.connectToServer("https://selfsigned.example.com") {}

        advanceUntilIdle()
        assertEquals(
            "https://selfsigned.example.com",
            trustAddress(viewModel.uiState.value),
        )
        // The SSL error message is still surfaced alongside the dialog.
        assertEquals(
            UiMessage.Resource(Res.string.auth_error_ssl),
            connectError(viewModel.uiState.value),
        )
    }

    @Test
    fun connectToServer_tlsFailure_withoutScheme_promptsNormalizedHttpsAddress() = runTest(mainDispatcherRule.testDispatcher) {
        coEvery { authRepository.addServer("selfsigned.example.com") } returns
            Result.failure(javax.net.ssl.SSLPeerUnverifiedException("Certificate not trusted"))

        viewModel.connectToServer("selfsigned.example.com") {}

        advanceUntilIdle()
        // kotlin.test form (message-last) — the file's JUnit imports are
        // message-first and this assert needs the explanatory message.
        kotlin.test.assertEquals(
            "https://selfsigned.example.com",
            trustAddress(viewModel.uiState.value),
            "the grant entry must be the normalized canonical form, not the raw input",
        )
    }

    @Test
    fun connectToServer_tlsFailure_onHttpAddress_neverPrompts() = runTest(mainDispatcherRule.testDispatcher) {
        // Cleartext addresses cannot present a certificate — belt-and-braces
        // guard even though an SSLException on http is not expected.
        coEvery { authRepository.addServer("http://server") } returns
            Result.failure(javax.net.ssl.SSLException("handshake"))

        viewModel.connectToServer("http://server") {}

        advanceUntilIdle()
        assertNull(trustAddress(viewModel.uiState.value))
    }

    @Test
    fun connectToServer_nonTlsFailure_neverPrompts() = runTest(mainDispatcherRule.testDispatcher) {
        coEvery { authRepository.addServer("https://server") } returns
            Result.failure(java.net.ConnectException("refused"))

        viewModel.connectToServer("https://server") {}

        advanceUntilIdle()
        assertNull(trustAddress(viewModel.uiState.value))
    }

    @Test
    fun confirmTrustServer_persistsCanonicalHost_andRetriesConnect() = runTest(mainDispatcherRule.testDispatcher) {
        val info = mockk<ServerInfo>()
        coEvery { authRepository.addServer("https://selfsigned.example.com") } returns
            Result.failure(javax.net.ssl.SSLHandshakeException("PKIX")) andThen
            Result.success(info)
        // The store flow already shows the grant (propagation completed).
        every { networkOfflineStore.networkOffline } returns
            MutableStateFlow(NetworkOfflineSlice(selfSignedTrustHosts = setOf("https://selfsigned.example.com")))

        var attempts = 0
        var finalResult: Result<ServerInfo>? = null
        viewModel.connectToServer("https://selfsigned.example.com") { attempts++; finalResult = it }
        advanceUntilIdle()
        assertEquals(1, attempts)

        viewModel.confirmTrustServer()
        advanceUntilIdle()

        coVerify(exactly = 1) { networkOfflineStore.addSelfSignedTrustHost("https://selfsigned.example.com") }
        kotlin.test.assertEquals(2, attempts, "confirm must retry the same connect")
        assertTrue(finalResult?.isSuccess == true)
        assertNull(trustAddress(viewModel.uiState.value))
    }

    @Test
    fun confirmTrustServer_retriesOnlyAfterTheStoreFlowShowsTheEntry() = runTest(mainDispatcherRule.testDispatcher) {
        val info = mockk<ServerInfo>()
        coEvery { authRepository.addServer("https://selfsigned.example.com") } returns
            Result.failure(javax.net.ssl.SSLHandshakeException("PKIX")) andThen
            Result.success(info)
        // Grant NOT visible yet: the test controls when the derived flow
        // republishes the new set (edit-done ≠ flow-propagated — the race the
        // retry must wait out).
        val storeFlow = MutableStateFlow(NetworkOfflineSlice())
        every { networkOfflineStore.networkOffline } returns storeFlow

        var attempts = 0
        viewModel.connectToServer("https://selfsigned.example.com") { attempts++ }
        advanceUntilIdle()
        assertEquals(1, attempts)

        viewModel.confirmTrustServer()
        // The grant write completed but the flow has not republished: the
        // retry must still be parked on the await.
        runCurrent()
        kotlin.test.assertEquals(1, attempts, "the retry must not run before the store flow shows the entry")

        storeFlow.value = NetworkOfflineSlice(selfSignedTrustHosts = setOf("https://selfsigned.example.com"))
        advanceUntilIdle()
        kotlin.test.assertEquals(2, attempts, "the retry runs as soon as the store flow shows the entry")
        assertNull(trustAddress(viewModel.uiState.value))
    }

    @Test
    fun confirmTrustServer_degradesToProceeding_whenPropagationNeverHappens() = runTest(mainDispatcherRule.testDispatcher) {
        val info = mockk<ServerInfo>()
        coEvery { authRepository.addServer("https://selfsigned.example.com") } returns
            Result.failure(javax.net.ssl.SSLHandshakeException("PKIX")) andThen
            Result.success(info)
        // Propagation never lands: the bounded wait (5s, virtual time here)
        // must expire and the retry proceed anyway — a stuck wait must not
        // trap the dialog.
        every { networkOfflineStore.networkOffline } returns MutableStateFlow(NetworkOfflineSlice())

        var attempts = 0
        viewModel.connectToServer("https://selfsigned.example.com") { attempts++ }
        advanceUntilIdle()

        viewModel.confirmTrustServer()
        advanceUntilIdle()

        kotlin.test.assertEquals(2, attempts, "timeout degrades to proceeding with the retry")
        assertNull(trustAddress(viewModel.uiState.value))
    }

    @Test
    fun dismissTrustPrompt_clearsPrompt_withoutPersisting() = runTest(mainDispatcherRule.testDispatcher) {
        coEvery { authRepository.addServer("https://selfsigned.example.com") } returns
            Result.failure(javax.net.ssl.SSLHandshakeException("PKIX"))
        viewModel.connectToServer("https://selfsigned.example.com") {}
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value.connectPhase is AddServerConnectPhase.TlsTrustPending)

        viewModel.dismissTrustPrompt()

        assertNull(trustAddress(viewModel.uiState.value))
        coVerify(exactly = 0) { networkOfflineStore.addSelfSignedTrustHost(any()) }
        coVerify(exactly = 1) { authRepository.addServer(any()) }
    }

    @Test
    fun updateManualAddress_clearsTrustPrompt() = runTest(mainDispatcherRule.testDispatcher) {
        coEvery { authRepository.addServer("https://selfsigned.example.com") } returns
            Result.failure(javax.net.ssl.SSLHandshakeException("PKIX"))
        viewModel.connectToServer("https://selfsigned.example.com") {}
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value.connectPhase is AddServerConnectPhase.TlsTrustPending)

        viewModel.updateManualAddress("https://other")

        assertNull(trustAddress(viewModel.uiState.value))
    }

    @Test
    fun confirmTrustServer_withoutPrompt_isANoOp() = runTest(mainDispatcherRule.testDispatcher) {
        viewModel.confirmTrustServer()
        advanceUntilIdle()

        coVerify(exactly = 0) { networkOfflineStore.addSelfSignedTrustHost(any()) }
    }

    // ------------------------------------------------------------- discovery

    @Test
    fun startDiscovery_collectsServers_dedupes_byIdAndAddress_completes() = runTest(mainDispatcherRule.testDispatcher) {
        val a = DiscoveredServer(id = "1", name = "one", address = "http://192.168.1.10:8096")
        val sameAddress = DiscoveredServer(id = "2", name = "dupe", address = "http://192.168.1.10:8096")
        val b = DiscoveredServer(id = "3", name = "two", address = "http://192.168.1.11:8096")
        every { serverDiscoveryRepository.discoverLocalServers() } returns flowOf(a, sameAddress, b)

        viewModel.startDiscovery()
        advanceUntilIdle()

        val state = viewModel.uiState.value
        // The address-dupe is dropped (dedupe predicate: id OR address).
        assertEquals(listOf(a, b), state.discoveredServers)
        // Completed cleanly: Idle, not Failed (the former
        // `!isDiscovering && !discoveryFailed` pair in one phase value).
        assertEquals(AddServerDiscoveryPhase.Idle, state.discoveryPhase)
    }

    @Test
    fun startDiscovery_failure_setsDiscoveryFailed() = runTest(mainDispatcherRule.testDispatcher) {
        every { serverDiscoveryRepository.discoverLocalServers() } returns
            flow<DiscoveredServer> { throw RuntimeException("multicast lock") }

        viewModel.startDiscovery()
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertEquals(AddServerDiscoveryPhase.Failed, state.discoveryPhase)
    }

    @Test
    fun stopDiscovery_stopsScanning() = runTest(mainDispatcherRule.testDispatcher) {
        every { serverDiscoveryRepository.discoverLocalServers() } returns flowOf()
        viewModel.startDiscovery()

        viewModel.stopDiscovery()

        assertEquals(AddServerDiscoveryPhase.Idle, viewModel.uiState.value.discoveryPhase)
    }

    @Test
    fun stopDiscovery_cancellingTheCollect_doesNotLandInFailedAfterIdle() = runTest(mainDispatcherRule.testDispatcher) {
        // A never-emitting scan: stopDiscovery() cancels the collect job and
        // synchronously writes Idle, so the cancellation must not be caught
        // as a discovery failure landing Failed after that Idle write.
        every { serverDiscoveryRepository.discoverLocalServers() } returns
            flow<DiscoveredServer> { awaitCancellation() }

        viewModel.startDiscovery()
        advanceUntilIdle()
        assertEquals(AddServerDiscoveryPhase.Running, viewModel.uiState.value.discoveryPhase)

        viewModel.stopDiscovery()
        assertEquals(AddServerDiscoveryPhase.Idle, viewModel.uiState.value.discoveryPhase)

        advanceUntilIdle()
        assertEquals(AddServerDiscoveryPhase.Idle, viewModel.uiState.value.discoveryPhase)
    }
}

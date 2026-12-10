package com.raulshma.jellyplay.core.network.api

import com.raulshma.jellyplay.core.model.ActiveSession
import com.raulshma.jellyplay.core.model.PublicUser
import com.raulshma.jellyplay.core.model.ServerInfo
import com.raulshma.jellyplay.core.model.UserInfo
import com.raulshma.jellyplay.core.network.failover.AddressProbeResult
import com.raulshma.jellyplay.core.network.failover.ServerAddressRouter
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import org.jellyfin.sdk.Jellyfin
import org.jellyfin.sdk.api.client.ApiClient
import org.jellyfin.sdk.api.client.Response
import org.jellyfin.sdk.api.client.extensions.userApi
import org.jellyfin.sdk.model.api.UserDto
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class AuthApiClientImplTest {

    private lateinit var engine: JellyfinApiEngine
    private lateinit var authClient: AuthApiClientImpl
    private lateinit var addressRouter: ServerAddressRouter

    private val testServer = ServerInfo(
        id = "server-1",
        name = "Test Server",
        address = "https://test.example.com",
    )

    private val testUser = UserInfo(
        id = "user-1",
        name = "testuser",
        serverAddress = "https://test.example.com",
        accessToken = "token-123",
        serverId = "server-1",
    )

    @BeforeTest
    fun setup() {
        val jellyfin = mockk<Jellyfin>(relaxed = true)
        // Full-arity matchers: partial matchers send mockk's overload auto-
        // hinting down a path that executes the real final createApi. The
        // engine's public multi-write (updateSession) rebuilds the client
        // inside its critical section, so tests that sign the engine in need
        // createApi to answer on the mock.
        every { jellyfin.createApi(any(), any(), any(), any(), any()) } returns mockk(relaxed = true)
        val okHttpClient = OkHttpClient()
        addressRouter = ServerAddressRouter()
        engine = JellyfinApiEngine(
            jellyfinLazy = LazyProvider { jellyfin },
            okHttpClientLazy = LazyProvider { okHttpClient },
            deviceProfileProvider = DeviceProfileProvider(DesktopDeviceCodecCapabilities()),
            addressRouter = addressRouter,
        )
        authClient = AuthApiClientImpl(engine, addressRouter)
    }

    @Test
    fun `initial state has no server`() = runTest {
        assertNull(engine.currentServer.value)
        assertNull(engine.currentUser.value)
    }

    @Test
    fun `setServer updates current server`() = runTest {
        authClient.setServer(testServer)

        assertEquals(testServer, engine.currentServer.value)
    }

    @Test
    fun `setUser updates current user`() = runTest {
        engine.updateSession(testServer, testUser)

        assertEquals(testUser, engine.currentUser.value)
    }

    @Test
    fun `disconnect clears server and user`() = runTest {
        engine.updateSession(testServer, testUser)

        authClient.disconnect()

        assertNull(engine.currentServer.value)
        assertNull(engine.currentUser.value)
        assertNull(engine.api)
    }

    @Test
    fun `getServerUrl returns server address`() = runTest {
        engine.updateSession(testServer, null)

        assertEquals("https://test.example.com", authClient.getServerUrl())
    }

    @Test
    fun `getServerUrl returns null when no server`() = runTest {
        assertNull(authClient.getServerUrl())
    }

    @Test
    fun `getAccessToken returns user token`() = runTest {
        engine.updateSession(null, testUser)

        assertEquals("token-123", authClient.getAccessToken())
    }

    @Test
    fun `getAccessToken returns null when no user`() = runTest {
        assertNull(authClient.getAccessToken())
    }

    @Test
    fun `currentServer flow reflects state changes`() = runTest {
        authClient.setServer(testServer)

        val server = authClient.currentServer.first()
        assertEquals(testServer, server)
    }

    @Test
    fun `currentUser flow reflects state changes`() = runTest {
        engine.updateSession(testServer, testUser)

        val user = authClient.currentUser.first()
        assertEquals(testUser, user)
    }

    @Test
    fun `disconnect then setServer restores server state`() = runTest {
        authClient.setServer(testServer)
        authClient.disconnect()
        assertNull(engine.currentServer.value)

        authClient.setServer(testServer)
        assertEquals(testServer, engine.currentServer.value)
    }

    @Test
    fun `failed authenticateUser restores the previous session`() = runTest {
        // A wrong password (or a dead server) mid-login must not sign the user
        // out of the working session. The pre-auth adopt is skipped while a
        // session is established precisely so the attempt never publishes
        // SignedOut(previousIdentity) — observers treat that transition
        // destructively (cache drop + SWR snapshot clear), which would wipe
        // the signed-in user's cached home on every failed attempt. The
        // session must stay published for the whole round-trip.
        val jellyfin = mockk<Jellyfin>(relaxed = true)
        val unauthenticatedApi = mockk<ApiClient>(relaxed = true)
        // Full-arity matchers: partial matchers send mockk's overload auto-
        // hinting down a path that executes the real final createApi.
        every {
            jellyfin.createApi(any(), any(), any(), any(), any())
        } returns unauthenticatedApi
        coEvery { unauthenticatedApi.userApi.authenticateUserByName(any()) } throws
            java.io.IOException("auth round-trip failed")
        val localEngine = JellyfinApiEngine(
            jellyfinLazy = LazyProvider { jellyfin },
            okHttpClientLazy = LazyProvider { OkHttpClient() },
            deviceProfileProvider = DeviceProfileProvider(DesktopDeviceCodecCapabilities()),
            addressRouter = ServerAddressRouter(),
        )
        val client = AuthApiClientImpl(
            engine = localEngine,
            addressRouter = ServerAddressRouter(),
        )
        localEngine.updateSession(testServer, testUser)
        assertEquals(ActiveSession(testServer, testUser), localEngine.session.value)

        // Observe the session flow for the whole attempt: the invariant is
        // that no SignedOut intermediate is EVER published mid-round-trip
        // (identity observers react destructively to it).
        val sessionsSeen = mutableListOf<ActiveSession?>()
        val sessionCollector = launch { localEngine.session.collect { sessionsSeen.add(it) } }

        val result = client.authenticateUser(testServer, username = "testuser", password = "wrong")

        sessionCollector.cancel()
        assertTrue(result.isFailure)
        assertEquals(
            ActiveSession(testServer, testUser),
            localEngine.session.value,
            "failed login must leave the previous session intact",
        )
        assertEquals(testUser, localEngine.currentUser.value)
        assertTrue(
            sessionsSeen.isNotEmpty() &&
                sessionsSeen.all { it == ActiveSession(testServer, testUser) },
            "no SignedOut intermediate may be published mid-attempt: saw $sessionsSeen",
        )
    }

    @Test
    fun `failed atomic login rollback leaves the captured pair and api client intact`() = runTest {
        // PIN (d): the rollback of a failed atomic write — atomicLogin's
        // capture/restore — must put back BOTH the previous (server, user)
        // pair AND the CAPTURED ApiClient instance (restoreSide restores the
        // capture; a rebuild would mint a different object than the one the
        // session was captured with). Distinct client instances per
        // createApi call make the restore observable: the first call is the
        // multi-write's rebuild (the capture), the second is the round-trip's
        // local client (the one that fails).
        val jellyfin = mockk<Jellyfin>(relaxed = true)
        val capturedApi = mockk<ApiClient>(relaxed = true)
        val roundTripApi = mockk<ApiClient>(relaxed = true)
        every { jellyfin.createApi(any(), any(), any(), any(), any()) } returnsMany listOf(capturedApi, roundTripApi)
        coEvery { roundTripApi.userApi.authenticateUserByName(any()) } throws
            java.io.IOException("auth round-trip failed")
        // The router is a relaxed mock with a permanently-null activeAddress
        // (the suite-wide pattern — see AdminApiClientImplTest's setup note):
        // with a REAL router, updateSession's rebuild leaves `_api` non-null
        // and the engine's rebuild collector races this pin, legitimately
        // retargeting `_api` between the capture and the assert — the
        // captured-instance assertion must observe the spine's restore, not
        // the collector's self-healing retarget.
        val mockRouter = mockk<ServerAddressRouter>(relaxed = true)
        every { mockRouter.activeAddress } returns MutableStateFlow(null)
        val localEngine = JellyfinApiEngine(
            jellyfinLazy = LazyProvider { jellyfin },
            okHttpClientLazy = LazyProvider { OkHttpClient() },
            deviceProfileProvider = DeviceProfileProvider(DesktopDeviceCodecCapabilities()),
            addressRouter = mockRouter,
        )
        val client = AuthApiClientImpl(engine = localEngine, addressRouter = mockRouter)
        localEngine.updateSession(testServer, testUser)

        val result = client.authenticateUser(
            ServerInfo(id = "server-2", name = "Other Server", address = "https://other.example.com"),
            username = "testuser",
            password = "wrong",
        )

        assertTrue(result.isFailure)
        assertEquals(
            ActiveSession(testServer, testUser),
            localEngine.session.value,
            "the failed attempt must leave the previous pair published",
        )
        assertEquals(testUser, localEngine.currentUser.value)
        assertSame(
            capturedApi,
            localEngine.api,
            "the restore must put the CAPTURED client back, not mint a fresh one",
        )
    }


    @Test
    fun `connectToServer while signed in adopts new server and drops user atomically`() = runTest {
        // Settings → Server Management → Add Server reaches connectToServer
        // while a user is signed in. The adopt must be one atomic step — a
        // single-sided updateServer would publish a synthetic
        // (newServer, oldUser) session that HomeSession classifies as a
        // real identity switch, clearing Room under the wrong user.
        val probeRouter = mockk<ServerAddressRouter>(relaxed = true)
        every { probeRouter.activeAddress } returns MutableStateFlow(null)
        coEvery { probeRouter.probe("https://new.example.com") } returns AddressProbeResult(
            reachable = true,
            serverId = "server-2",
            serverName = "New Server",
        )
        // Full-arity createApi stub: the probe engine signs in via the
        // multi-write, which rebuilds the client inside its critical section.
        val probeJellyfin = mockk<Jellyfin>(relaxed = true)
        every { probeJellyfin.createApi(any(), any(), any(), any(), any()) } returns mockk(relaxed = true)
        val probeEngine = JellyfinApiEngine(
            jellyfinLazy = LazyProvider { probeJellyfin },
            okHttpClientLazy = LazyProvider { OkHttpClient() },
            deviceProfileProvider = DeviceProfileProvider(DesktopDeviceCodecCapabilities()),
            addressRouter = probeRouter,
        )
        val client = AuthApiClientImpl(
            engine = probeEngine,
            addressRouter = probeRouter,
        )
        probeEngine.updateSession(testServer, testUser)
        assertEquals(ActiveSession(testServer, testUser), probeEngine.session.value)

        val result = client.connectToServer("new.example.com")

        assertEquals("server-2", result.getOrNull()?.id)
        assertNull(
            probeEngine.currentUser.value,
            "the signed-in user must be dropped with the old session",
        )
        assertNull(
            probeEngine.session.value,
            "no synthetic (newServer, oldUser) session may be published",
        )
    }

    @Test
    fun `connectToServer tls-trust probe failure fails after exactly one attempt`() = runTest {
        // No retry can fix an untrusted certificate —
        // retrying just delayed the Add Server trust dialog by 3 probe
        // rounds. The probe wraps TLS-trust failures into a non-retryable
        // signal; RetryPolicy must stop after attempt 1 while the original
        // cause chain (root-cause walk in the dialog classifier) survives.
        val probeRouter = mockk<ServerAddressRouter>(relaxed = true)
        every { probeRouter.activeAddress } returns MutableStateFlow(null)
        coEvery { probeRouter.probe("https://selfsigned.example.com") } returns AddressProbeResult(
            reachable = false,
            error = javax.net.ssl.SSLHandshakeException("PKIX path building failed"),
        )
        val client = AuthApiClientImpl(
            engine = JellyfinApiEngine(
                jellyfinLazy = LazyProvider { mockk<Jellyfin>(relaxed = true) },
                okHttpClientLazy = LazyProvider { OkHttpClient() },
                deviceProfileProvider = DeviceProfileProvider(DesktopDeviceCodecCapabilities()),
                addressRouter = probeRouter,
            ),
            addressRouter = probeRouter,
        )

        val result = client.connectToServer("selfsigned.example.com")

        assertTrue(result.isFailure)
        io.mockk.coVerify(exactly = 1) { probeRouter.probe(any()) }
        assertTrue(
            result.exceptionOrNull()?.cause is javax.net.ssl.SSLHandshakeException,
            "the wrapped failure must preserve the TLS cause for the root-cause classifier",
        )
    }

    @Test
    fun `connectToServer plain IOException probe failure still retries`() = runTest {
        // The TLS exemption is probe-and-TLS-scoped only: a transient
        // transport failure keeps the pre-existing retry behavior (1 attempt
        // + maxRetries = 3 probes).
        val probeRouter = mockk<ServerAddressRouter>(relaxed = true)
        every { probeRouter.activeAddress } returns MutableStateFlow(null)
        coEvery { probeRouter.probe("https://flaky.example.com") } returns AddressProbeResult(
            reachable = false,
            error = java.io.IOException("connection reset"),
        )
        val client = AuthApiClientImpl(
            engine = JellyfinApiEngine(
                jellyfinLazy = LazyProvider { mockk<Jellyfin>(relaxed = true) },
                okHttpClientLazy = LazyProvider { OkHttpClient() },
                deviceProfileProvider = DeviceProfileProvider(DesktopDeviceCodecCapabilities()),
                addressRouter = probeRouter,
            ),
            addressRouter = probeRouter,
        )

        val result = client.connectToServer("flaky.example.com")

        assertTrue(result.isFailure)
        io.mockk.coVerify(exactly = 3) { probeRouter.probe(any()) }
    }

    @Test
    fun `connectToServer persists the resolved address of a legacy emby address`() = runTest {
        // Jellyfin 12 removed the /emby route prefix; the router's probe
        // retries the bare address and reports it back. The adopted server
        // must carry the RESOLVED address so the next connect and session
        // restore probe the working address directly.
        val probeRouter = mockk<ServerAddressRouter>(relaxed = true)
        every { probeRouter.activeAddress } returns MutableStateFlow(null)
        coEvery { probeRouter.probe("https://legacy.example.com/emby") } returns AddressProbeResult(
            reachable = true,
            serverId = "server-3",
            serverName = "Legacy",
            resolvedAddress = "https://legacy.example.com",
        )
        val probeEngine = JellyfinApiEngine(
            jellyfinLazy = LazyProvider { mockk<Jellyfin>(relaxed = true) },
            okHttpClientLazy = LazyProvider { OkHttpClient() },
            deviceProfileProvider = DeviceProfileProvider(DesktopDeviceCodecCapabilities()),
            addressRouter = probeRouter,
        )
        val client = AuthApiClientImpl(
            engine = probeEngine,
            addressRouter = probeRouter,
        )

        val result = client.connectToServer("legacy.example.com/emby")

        assertEquals("https://legacy.example.com", result.getOrNull()?.address)
        assertEquals("https://legacy.example.com", probeEngine.currentServer.value?.address)
    }

    @Test
    fun `connectToServer probe without id or name falls back to generated id and generic name`() = runTest {
        // Migrated from the deleted commonMain `PublicSystemInfoDto.toServerInfo`
        // copy: the LIVE fallback is probeServerInfo's — a generated UUID id
        // and the generic server name when the probe omits both, with the
        // probed address kept as-is (no resolved rewrite).
        val probeRouter = mockk<ServerAddressRouter>(relaxed = true)
        every { probeRouter.activeAddress } returns MutableStateFlow(null)
        coEvery { probeRouter.probe("https://bare.example.com") } returns AddressProbeResult(
            reachable = true,
        )
        val probeJellyfin = mockk<Jellyfin>(relaxed = true)
        every { probeJellyfin.createApi(any(), any(), any(), any(), any()) } returns mockk(relaxed = true)
        val probeEngine = JellyfinApiEngine(
            jellyfinLazy = LazyProvider { probeJellyfin },
            okHttpClientLazy = LazyProvider { OkHttpClient() },
            deviceProfileProvider = DeviceProfileProvider(DesktopDeviceCodecCapabilities()),
            addressRouter = probeRouter,
        )
        val client = AuthApiClientImpl(
            engine = probeEngine,
            addressRouter = probeRouter,
        )
        probeEngine.updateSession(testServer, testUser)

        val result = client.connectToServer("bare.example.com")

        val server = result.getOrThrow()
        assertEquals("Jellyfin Server", server.name, "missing name uses the generic fallback")
        assertTrue(
            runCatching { java.util.UUID.fromString(server.id) }.isSuccess,
            "missing id uses a generated UUID fallback, was: ${server.id}",
        )
        assertEquals("https://bare.example.com", server.address)
    }

    @Test
    fun `getPublicUsers asks the address anonymously and maps the directory`() = runTest {
        // The login screen is reachable BEHIND a session (Settings → Add
        // Server), where `engine.api` is the signed-in user's client. The
        // directory must be asked of THE address with a null token — never of
        // the session's client (that would list another server's users as the
        // signed-in identity) — and the read must leave the session alone.
        val aliceId = java.util.UUID.fromString("0b0f2a75-5677-4c76-a416-a1c0d9d11111")
        val bobId = java.util.UUID.fromString("0b0f2a75-5677-4c76-a416-a1c0d9d22222")
        val directoryApi = mockk<ApiClient>(relaxed = true)
        coEvery { directoryApi.userApi.getPublicUsers() } returns Response(
            listOf(
                UserDto(
                    name = "alice",
                    serverId = "srv",
                    serverName = "Server",
                    id = aliceId,
                    primaryImageTag = "tag-a",
                    hasPassword = true,
                    hasConfiguredPassword = true,
                    hasConfiguredEasyPassword = false,
                ),
                UserDto(
                    name = "bob",
                    serverId = "srv",
                    serverName = "Server",
                    id = bobId,
                    primaryImageTag = null,
                    hasPassword = false,
                    hasConfiguredPassword = false,
                    hasConfiguredEasyPassword = false,
                ),
            ),
            200,
            emptyMap(),
        )
        val createApiCalls = mutableListOf<Pair<String, String?>>()
        val jellyfin = mockk<Jellyfin>(relaxed = true)
        every { jellyfin.createApi(any(), any(), any(), any(), any()) } answers {
            createApiCalls += firstArg<String>() to secondArg<String?>()
            directoryApi
        }
        // The relaxed-router pattern (see the rollback pin above): a real
        // router's rebuild collector would retarget `_api` under this test.
        val mockRouter = mockk<ServerAddressRouter>(relaxed = true)
        every { mockRouter.activeAddress } returns MutableStateFlow(null)
        val localEngine = JellyfinApiEngine(
            jellyfinLazy = LazyProvider { jellyfin },
            okHttpClientLazy = LazyProvider { OkHttpClient() },
            deviceProfileProvider = DeviceProfileProvider(DesktopDeviceCodecCapabilities()),
            addressRouter = mockRouter,
        )
        val client = AuthApiClientImpl(engine = localEngine, addressRouter = mockRouter)
        localEngine.updateSession(testServer, testUser)
        val sessionApiCallsBefore = createApiCalls.size

        val result = client.getPublicUsers("https://directory.example.com/")

        assertEquals(
            listOf(
                PublicUser(id = aliceId.toString(), name = "alice", primaryImageTag = "tag-a", hasPassword = true),
                PublicUser(id = bobId.toString(), name = "bob", primaryImageTag = null, hasPassword = false),
            ),
            result.getOrThrow(),
        )
        assertEquals(
            listOf("https://directory.example.com" to null),
            createApiCalls.drop(sessionApiCallsBefore),
            "one anonymous client bound to the (normalized) directory address",
        )
        assertEquals(
            ActiveSession(testServer, testUser),
            localEngine.session.value,
            "the anonymous read must not publish a session transition",
        )
        io.mockk.coVerify(exactly = 1) { directoryApi.userApi.getPublicUsers() }
    }

    @Test
    fun `getPublicUsers refused by the server is a Result failure after one attempt`() = runTest {
        val directoryApi = mockk<ApiClient>(relaxed = true)
        coEvery { directoryApi.userApi.getPublicUsers() } throws ApiException.fromHttpResponse(401, "unauthorized", null)
        val jellyfin = mockk<Jellyfin>(relaxed = true)
        every { jellyfin.createApi(any(), any(), any(), any(), any()) } returns directoryApi
        val localEngine = JellyfinApiEngine(
            jellyfinLazy = LazyProvider { jellyfin },
            okHttpClientLazy = LazyProvider { OkHttpClient() },
            deviceProfileProvider = DeviceProfileProvider(DesktopDeviceCodecCapabilities()),
            addressRouter = ServerAddressRouter(),
        )
        val client = AuthApiClientImpl(engine = localEngine, addressRouter = ServerAddressRouter())

        val result = client.getPublicUsers("https://test.example.com")

        assertTrue(result.isFailure)
        assertNull(localEngine.session.value, "a refused anonymous read publishes no session")
        // An access-denied answer is not retried — the login screen degrades.
        io.mockk.coVerify(exactly = 1) { directoryApi.userApi.getPublicUsers() }
    }
}

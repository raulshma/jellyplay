package com.raulshma.jellyplay.core.network.api

import com.raulshma.jellyplay.core.model.ServerInfo
import com.raulshma.jellyplay.core.model.UserInfo
import com.raulshma.jellyplay.core.network.failover.ServerAddressRouter
import io.mockk.every
import io.mockk.mockk
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.jellyfin.sdk.Jellyfin
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/**
 * Pins the IO-dispatcher invariant for [JellyPlayPluginApiClientImpl]:
 * every endpoint delegates to blocking [JellyfinRawRequester] OkHttp calls
 * inside `runCatchingIO`, so the helper must hop onto `ioDispatcher`
 * (defaulting to `Dispatchers.IO`) instead of executing synchronous HTTP
 * calls on the caller's dispatcher (e.g. `Dispatchers.Main` from a ViewModel).
 */
class JellyPlayPluginApiIoDispatcherGuardTest {

    private lateinit var mockWebServer: MockWebServer
    private val ioExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "jellyplay-plugin-io-guard-thread").apply { isDaemon = true }
    }
    private val ioDispatcher = ioExecutor.asCoroutineDispatcher()
    private val observedHttpThread = AtomicReference<String?>(null)
    private lateinit var client: JellyPlayPluginApiClientImpl

    @BeforeTest
    fun setup() {
        mockWebServer = MockWebServer()
        mockWebServer.start()
        val baseUrl = mockWebServer.url("/").toString().trimEnd('/')
        val jellyfin = mockk<Jellyfin>(relaxed = true)
        every { jellyfin.createApi(any(), any(), any(), any(), any()) } returns mockk(relaxed = true)
        val okHttp = OkHttpClient.Builder()
            .addInterceptor { chain ->
                observedHttpThread.set(Thread.currentThread().name)
                chain.proceed(chain.request())
            }
            .build()
        val engine = JellyfinApiEngine(
            jellyfinLazy = LazyProvider { jellyfin },
            okHttpClientLazy = LazyProvider { okHttp },
            deviceProfileProvider = DeviceProfileProvider(DesktopDeviceCodecCapabilities()),
            addressRouter = ServerAddressRouter(),
        )
        runBlocking {
            engine.updateSession(
                ServerInfo(id = "server-1", name = "Test", address = baseUrl),
                UserInfo(id = "user-1", name = "testuser", serverAddress = "", accessToken = "token-123"),
            )
        }
        client = JellyPlayPluginApiClientImpl(engine, ioDispatcher = ioDispatcher)
    }

    @AfterTest
    fun teardown() {
        mockWebServer.shutdown()
        ioExecutor.shutdownNow()
    }

    @Test
    fun `runCatchingIO dispatches blocking raw requests onto ioDispatcher, not the caller thread`() = runBlocking {
        mockWebServer.enqueue(
            MockResponse().setBody("""{"contractVersion":1,"pluginVersion":"0.11.17.0","features":[]}"""),
        )
        val callerThread = Thread.currentThread().name

        val result = client.getCapabilities()

        assertTrue(result.isSuccess, "Expected capabilities decode to succeed, got $result")
        val httpThread = observedHttpThread.get()
        assertTrue(
            httpThread != null && httpThread.startsWith("jellyplay-plugin-io-guard-thread"),
            "Expected HTTP call to execute on ioDispatcher thread, got '$httpThread'",
        )
        assertNotEquals(callerThread, httpThread)
    }
}

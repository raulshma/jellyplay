package com.raulshma.jellyplay.core.network.di

import com.raulshma.jellyplay.core.datastore.di.datastoreCommonModule
import com.raulshma.jellyplay.core.datastore.di.desktopDatastoreModule
import com.raulshma.jellyplay.core.model.NetworkTimeoutPreset
import com.raulshma.jellyplay.core.model.SystemTimeSource
import com.raulshma.jellyplay.core.model.TimeSource
import com.raulshma.jellyplay.core.network.api.AuthApiClient
import com.raulshma.jellyplay.core.network.api.AuthApiClientImpl
import com.raulshma.jellyplay.core.network.config.OkHttpConfig
import com.raulshma.jellyplay.core.network.config.OkHttpConfigProvider
import com.raulshma.jellyplay.core.network.realtime.ActivityLogRealtimeChannel
import com.raulshma.jellyplay.core.network.realtime.ScheduledTasksRealtimeChannel
import com.raulshma.jellyplay.core.network.realtime.UserDataRealtimeChannel
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.MutableStateFlow
import okhttp3.OkHttpClient
import okio.Path.Companion.toPath
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.dsl.module

/**
 * Smoke test for the C4 Koin construction owner: loads [networkJvmModule] +
 * [desktopNetworkModule] against the (concurrently authored) datastore
 * modules and verifies the shapes the app graph depends on — a family seam
 * aliasing its impl, the relocated realtime channels, and the derived
 * streaming/download clients being distinct instances of the base client.
 *
 * The network definitions resolve no database types, so no database module is
 * loaded here.
 */
class NetworkKoinModulesTest {

    private val testConfigProvider = object : OkHttpConfigProvider {
        override val config = MutableStateFlow(
            OkHttpConfig(
                maxCacheSizeMb = 0,
                networkTimeoutPreset = NetworkTimeoutPreset.DEFAULT,
                verboseNetworkLogging = false,
            ),
        )
    }

    @Test
    fun facadeChannelsAndDerivedClientsResolve() {
        val dataDir = createTempDirectory("jellyplay-network-test-data").toString().toPath()
        val configDir = createTempDirectory("jellyplay-network-test-config").toString().toPath()
        val app = startKoin {
            modules(
                module {
                    single<OkHttpConfigProvider> { testConfigProvider }
                    // Library/MediaInfoApiClientImpl read the clock seam;
                    // the app graph supplies dataJvmModule's SystemTimeSource
                    // single — this lane loads only the network family, so the
                    // stub stands in for it.
                    single<TimeSource> { SystemTimeSource() }
                },
                datastoreCommonModule,
                desktopDatastoreModule(dataDir),
                networkJvmModule,
                desktopNetworkModule(configDir),
            )
        }
        try {
            val koin = app.koin

            // A family seam must resolve to the same singleton its concrete
            // impl definition builds (the one-impl-many-seams binding shape).
            val auth = koin.get<AuthApiClient>()
            assertTrue(auth is AuthApiClientImpl)
            assertSame(koin.get<AuthApiClientImpl>(), auth)

            // Relocated realtime channels construct off the shared engine /
            // WebSocket client / application scope.
            assertResolves<ActivityLogRealtimeChannel>(koin)
            assertResolves<ScheduledTasksRealtimeChannel>(koin)
            assertResolves<UserDataRealtimeChannel>(koin)

            // Base + derived clients are three distinct instances (the
            // derived ones are newBuilder() clones sharing the pool).
            val base = koin.get<OkHttpClient>()
            val streaming = koin.get<OkHttpClient>(NetworkQualifiers.streamingHttpClient)
            val download = koin.get<OkHttpClient>(NetworkQualifiers.downloadHttpClient)
            assertTrue(base !== streaming)
            assertTrue(base !== download)
            assertTrue(streaming !== download)
            // Derived-client timeout contract (30s floor / 30-60-30 download).
            assertTrue(streaming.readTimeoutMillis >= 30_000)
            assertTrue(download.connectTimeoutMillis == 30_000)
            assertTrue(download.readTimeoutMillis == 60_000)
            assertTrue(download.writeTimeoutMillis == 30_000)
        } finally {
            stopKoin()
            dataDir.toFile().deleteRecursively()
            configDir.toFile().deleteRecursively()
        }
    }

    @Test
    fun longReadTagFloorsPresetReadTimeout() {
        // *arr release search (120s tag) outlasts every preset incl. Very
        // Relaxed (60s); untagged requests keep the preset untouched.
        assertEquals(120, flooredReadTimeoutSec(presetReadSec = 15, longReadTagSec = 120))
        assertEquals(120, flooredReadTimeoutSec(presetReadSec = 60, longReadTagSec = 120))
        assertEquals(60, flooredReadTimeoutSec(presetReadSec = 60, longReadTagSec = 30))
        assertEquals(15, flooredReadTimeoutSec(presetReadSec = 15, longReadTagSec = null))
    }

    private inline fun <reified T : Any> assertResolves(koin: org.koin.core.Koin) {
        assertTrue(koin.get<T>() is T, "Koin could not resolve ${T::class.simpleName}")
    }
}

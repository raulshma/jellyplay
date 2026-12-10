package com.raulshma.jellyplay.core.data.session

import com.raulshma.jellyplay.core.model.JellyPlayPluginFeatures
import com.raulshma.jellyplay.core.model.JellyPlayPluginStatus
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Pins [JellyPlayPluginGateCall]'s ladder (the ONE imperative gate the
 * eleven plugin-backed repositories share):
 *
 *  - unwired seams short-circuit to the fallback WITHOUT probing — a
 *    null routes object ([call]) or a null status store never issues an
 *    [JellyPlayPluginStatusStore.ensureAvailable] or a feature read;
 *  - UNKNOWN goes through exactly one ensure-probe, after which the
 *    toggle-aware read decides (toggle off / feature absent → fallback,
 *    block never runs; open → the block's value passes through);
 *  - [blockedNow] (the public-read verdict) never probes: UNKNOWN
 *    proceeds (`false`), AVAILABLE+closed blocks (`true`), AVAILABLE+
 *    open does not;
 *  - cancellation from the block propagates (nothing is caught).
 *
 * The doubles follow the per-repository suites' shape: the store is a
 * mockk (final class) whose [JellyPlayPluginStatusStore.ensureAvailable]
 * answer COUNTS the call and lands the simulated probe verdict (status
 * flow + feature presence flip), and the feature gate is a mockk whose
 * `isAvailableNow` is the toggle dial — wired `null` keeps the
 * probe-only registry read ([isAvailableNowOrProbe]'s fallback), which
 * the feature-absent case pins.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class PluginGateCallTest {

    private class Harness(
        initialStatus: JellyPlayPluginStatus,
        featurePresent: Boolean = true,
        probeStatus: JellyPlayPluginStatus = JellyPlayPluginStatus.AVAILABLE,
        probeFeaturePresent: Boolean = featurePresent,
        gateAnswer: Boolean? = null,
    ) {
        var ensureCalls = 0
        var gateCalls = 0

        val statusFlow = MutableStateFlow(initialStatus)
        var present = featurePresent

        private val probeStatusOnEnsure = probeStatus
        private val probePresentOnEnsure = probeFeaturePresent

        val store: JellyPlayPluginStatusStore = mockk {
            every { status } returns statusFlow
            every { hasFeature(any()) } answers { this@Harness.present }
            coEvery { ensureAvailable() } coAnswers {
                this@Harness.ensureCalls++
                statusFlow.value = probeStatusOnEnsure
                this@Harness.present = probePresentOnEnsure
                true
            }
        }

        val featureGate: JellyPlayFeatureGate? = gateAnswer?.let { answer ->
            mockk<JellyPlayFeatureGate> {
                coEvery { isAvailableNow(any()) } coAnswers {
                    this@Harness.gateCalls++
                    answer
                }
            }
        }

        val gateCall = JellyPlayPluginGateCall(store, featureGate)
    }

    // ── unwired seams: fallback, no probe ──

    @Test
    fun routes_null_returns_fallback_without_probing() = runTest {
        val harness = Harness(JellyPlayPluginStatus.AVAILABLE, gateAnswer = true)
        var blockRan = false

        val result = harness.gateCall.call<String, String>(null, FEATURE, "fallback") {
            blockRan = true
            "block"
        }

        assertEquals("fallback", result)
        assertFalse(blockRan)
        assertEquals(0, harness.ensureCalls)
        assertEquals(0, harness.gateCalls)
    }

    @Test
    fun store_null_returns_fallback_without_probing() = runTest {
        var gateCalls = 0
        val featureGate = mockk<JellyPlayFeatureGate> {
            coEvery { isAvailableNow(any()) } coAnswers {
                gateCalls++
                true
            }
        }
        val gateCall = JellyPlayPluginGateCall(null, featureGate)
        var blockRan = false

        val result = gateCall.call("routes", FEATURE, "fallback") {
            blockRan = true
            "block"
        }

        assertEquals("fallback", result)
        assertFalse(blockRan)
        assertEquals(0, gateCalls)
        assertFalse(gateCall.openNow(FEATURE))
        assertEquals(0, gateCalls)
    }

    // ── probe, then the toggle-aware read ──

    @Test
    fun unknown_probes_exactly_once_via_ensureAvailable() = runTest {
        val harness = Harness(
            initialStatus = JellyPlayPluginStatus.UNKNOWN,
            featurePresent = false,
            probeStatus = JellyPlayPluginStatus.AVAILABLE,
            probeFeaturePresent = true,
            gateAnswer = null,
        )

        assertTrue(harness.gateCall.openNow(FEATURE))
        assertEquals(1, harness.ensureCalls)
    }

    @Test
    fun toggle_off_returns_fallback_without_running_the_block() = runTest {
        val harness = Harness(JellyPlayPluginStatus.AVAILABLE, gateAnswer = false)
        var blockRan = false

        val result = harness.gateCall.call("routes", FEATURE, "fallback") {
            blockRan = true
            "block"
        }

        assertEquals("fallback", result)
        assertFalse(blockRan)
        assertEquals(1, harness.ensureCalls)
        assertEquals(1, harness.gateCalls)
    }

    @Test
    fun feature_absent_from_the_registry_returns_fallback() = runTest {
        // Probe-only read (unwired toggle seam): AVAILABLE but the key is
        // absent from the registry — the probe-only fallback reads closed.
        val harness = Harness(
            initialStatus = JellyPlayPluginStatus.AVAILABLE,
            featurePresent = false,
            probeFeaturePresent = false,
            gateAnswer = null,
        )
        var blockRan = false

        val result = harness.gateCall.call("routes", FEATURE, "fallback") {
            blockRan = true
            "block"
        }

        assertEquals("fallback", result)
        assertFalse(blockRan)
        assertEquals(1, harness.ensureCalls)
    }

    @Test
    fun block_value_passes_through_when_open() = runTest {
        val harness = Harness(JellyPlayPluginStatus.AVAILABLE, gateAnswer = true)

        val result = harness.gateCall.call("routes-value", FEATURE, "fallback") { routes ->
            "block:$routes"
        }

        assertEquals("block:routes-value", result)
        assertEquals(1, harness.ensureCalls)
        assertEquals(1, harness.gateCalls)
    }

    // ── blockedNow: the public read never probes ──

    @Test
    fun blockedNow_unknown_proceeds_without_probing() = runTest {
        val harness = Harness(JellyPlayPluginStatus.UNKNOWN, gateAnswer = true)

        assertFalse(harness.gateCall.blockedNow(FEATURE))
        assertEquals(0, harness.ensureCalls)
        assertEquals(0, harness.gateCalls)
    }

    @Test
    fun blockedNow_available_and_closed_blocks_without_probing() = runTest {
        val harness = Harness(JellyPlayPluginStatus.AVAILABLE, gateAnswer = false)

        assertTrue(harness.gateCall.blockedNow(FEATURE))
        assertEquals(0, harness.ensureCalls)
        assertEquals(1, harness.gateCalls)
    }

    @Test
    fun blockedNow_available_and_open_does_not_block_without_probing() = runTest {
        val harness = Harness(JellyPlayPluginStatus.AVAILABLE, gateAnswer = true)

        assertFalse(harness.gateCall.blockedNow(FEATURE))
        assertEquals(0, harness.ensureCalls)
        assertEquals(1, harness.gateCalls)
    }

    @Test
    fun blockedNow_store_null_proceeds() = runTest {
        assertFalse(JellyPlayPluginGateCall(null, null).blockedNow(FEATURE))
    }

    // ── cancellation ──

    @Test
    fun cancellation_from_the_block_propagates() = runTest {
        val harness = Harness(JellyPlayPluginStatus.AVAILABLE, gateAnswer = true)
        var blockRan = false
        var caughtMessage: String? = null

        try {
            harness.gateCall.call("routes", FEATURE, "fallback") {
                blockRan = true
                throw CancellationException("boom")
            }
        } catch (e: CancellationException) {
            caughtMessage = e.message
        }

        assertTrue(blockRan)
        assertEquals("boom", caughtMessage)
    }

    private companion object {
        const val FEATURE = JellyPlayPluginFeatures.Bookmarks
    }
}

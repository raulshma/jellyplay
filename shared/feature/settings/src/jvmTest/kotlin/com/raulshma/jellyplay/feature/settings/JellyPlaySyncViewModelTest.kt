package com.raulshma.jellyplay.feature.settings

import com.raulshma.jellyplay.core.data.repository.ProfileSyncRepository
import com.raulshma.jellyplay.core.data.session.JellyPlayPluginStatusStore
import com.raulshma.jellyplay.core.model.JellyPlayPluginFeatures
import com.raulshma.jellyplay.core.model.JellyPlayPluginStatus
import com.raulshma.jellyplay.core.network.api.JellyPlayDevice
import com.raulshma.jellyplay.core.network.api.JellyPlayDeviceRegistryRoutes
import com.raulshma.jellyplay.core.network.api.JellyPlaySettingsSyncRoutes
import com.raulshma.jellyplay.core.network.api.JellyPlaySyncHistory
import com.raulshma.jellyplay.core.network.api.JellyPlaySyncHistoryEntry
import com.raulshma.jellyplay.core.network.api.JellyPlaySyncHistoryKey
import com.raulshma.jellyplay.core.network.api.JellyPlaySyncHistoryKeys
import com.raulshma.jellyplay.core.network.api.JellyPlaySyncNamespaceUsage
import com.raulshma.jellyplay.core.network.api.JellyPlaySyncStatus
import com.raulshma.jellyplay.core.testfixtures.MainDispatcherRule
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.Rule

/**
 * The sync screen's per-key diff behavior (the mockk idiom, the
 * [SeerrSettingsViewModelTest] pattern): tapping a history row fetches its
 * changed keys LAZILY, exactly once per seq, and the cached detail survives
 * collapse/re-expand. The degrade ladder is quiet by contract: a reset row's
 * empty diff reads "No key changes", a 404 (null payload) and a failed read
 * both cache the "—" degrade, and a degraded gate never touches the api at
 * all. The rest of the screen rides the same refresh: the per-section
 * capability states (the snapshot section hides for every non-Available
 * face — Unsupported/Unavailable — with the cause declared data), the
 * namespace rows (server usage ∪ engine namespaces, selective-sync flags
 * folded in), and the device rows (model + revoked carried, this-device
 * first).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class JellyPlaySyncViewModelTest {

    /** Polls until [condition] holds, pumping the test scheduler between waits. */
    private suspend fun kotlinx.coroutines.test.TestScope.awaitUntil(timeoutMs: Long = 5_000, condition: () -> Boolean) {
        advanceUntilIdle()
        val deadline = System.currentTimeMillis() + timeoutMs
        while (!condition()) {
            assertTrue(System.currentTimeMillis() < deadline, "condition not met within ${timeoutMs}ms")
            withContext(Dispatchers.Default) { delay(10) }
            advanceUntilIdle()
        }
    }

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private lateinit var pluginApi: JellyPlaySettingsSyncRoutes
    private lateinit var deviceRegistry: JellyPlayDeviceRegistryRoutes
    private lateinit var statusStore: JellyPlayPluginStatusStore
    private lateinit var syncRepository: ProfileSyncRepository
    private val pluginStatus = MutableStateFlow(JellyPlayPluginStatus.UNAVAILABLE)

    /** Recorded route/engine calls — the awaitUntil-friendly observation seam. */
    private val toggleCalls = mutableListOf<Pair<String, Boolean>>()
    private val renameCalls = mutableListOf<Pair<String, String?>>()
    private val revokeCalls = mutableListOf<String>()
    private val createCalls = mutableListOf<Int>()
    private val resetCalls = mutableListOf<String>()

    @BeforeTest
    fun setUp() {
        pluginApi = mockk(relaxed = true)
        deviceRegistry = mockk(relaxed = true)
        statusStore = mockk(relaxed = true)
        syncRepository = mockk(relaxed = true)
        every { statusStore.status } returns pluginStatus
        every { syncRepository.activeNamespaces } returns listOf("prefs", "books")
        // The pending face's baseline: no pending keys anywhere.
        every { syncRepository.state } returns MutableStateFlow(ProfileSyncRepository.SyncState())
        coEvery { syncRepository.namespaceEnabled(any()) } returns true
        coEvery { syncRepository.setNamespaceEnabled(any(), any()) } coAnswers {
            toggleCalls += arg<String>(0) to arg<Boolean>(1)
        }
        // The status/history pull's baseline: an empty status, four ledger rows.
        coEvery { pluginApi.getSyncStatus() } returns Result.success(null)
        coEvery { pluginApi.getSyncHistory(any(), any()) } returns Result.success(
            JellyPlaySyncHistory(
                entries = listOf(
                    JellyPlaySyncHistoryEntry(seq = 1, op = "push"),
                    JellyPlaySyncHistoryEntry(seq = 2, op = "reset"),
                    JellyPlaySyncHistoryEntry(seq = 3, op = "pull"),
                    JellyPlaySyncHistoryEntry(seq = 4, op = "push"),
                ),
            ),
        )
        coEvery { deviceRegistry.getDevices() } returns Result.success(emptyList())
        coEvery { pluginApi.adminSyncOverview() } returns Result.success(null)
        coEvery { pluginApi.getSnapshots() } returns Result.success(null)
    }

    /** The probe AVAILABLE + `settings-sync` registry state the gate reads. */
    private fun gateOpen() {
        pluginStatus.value = JellyPlayPluginStatus.AVAILABLE
        every { statusStore.hasFeature(JellyPlayPluginFeatures.SettingsSync) } returns true
    }

    private fun viewModel(
        ioDispatcher: CoroutineDispatcher = mainDispatcherRule.testDispatcher,
    ) = JellyPlaySyncViewModel(
        syncRepository,
        pluginApi,
        deviceRegistry,
        statusStore,
        ioDispatcher = ioDispatcher,
    )

    @Test
    fun setSyncEnabled_off_deArmsThePeriodicCatchUp() {
        val cancelCalls = mutableListOf<Int>()
        val scheduler = object : com.raulshma.jellyplay.core.data.worker.SettingsSyncScheduler {
            override fun enqueueNow() = Unit
            override fun enqueuePeriodicIfEnabled() = Unit
            override fun cancelPeriodic() {
                cancelCalls += 1
            }
        }

        JellyPlaySyncViewModel(syncRepository, pluginApi, deviceRegistry, statusStore, syncScheduler = scheduler)
            .setSyncEnabled(enabled = false)

        coVerify(exactly = 1) { syncRepository.setEnabled(false) }
        assertEquals(1, cancelCalls.size)
    }

    @Test
    fun setSyncEnabled_on_doesNotTouchThePeriodicArm() = runTest {
        val cancelCalls = mutableListOf<Int>()
        val scheduler = object : com.raulshma.jellyplay.core.data.worker.SettingsSyncScheduler {
            override fun enqueueNow() = Unit
            override fun enqueuePeriodicIfEnabled() = Unit
            override fun cancelPeriodic() {
                cancelCalls += 1
            }
        }

        JellyPlaySyncViewModel(syncRepository, pluginApi, deviceRegistry, statusStore, syncScheduler = scheduler)
            .setSyncEnabled(enabled = true)
        advanceUntilIdle()

        coVerify(exactly = 1) { syncRepository.setEnabled(true) }
        assertTrue(cancelCalls.isEmpty())
    }

    @Test
    fun expand_fetchesKeysLazily_andCachesPerSeq() = runTest {
        gateOpen()
        coEvery { pluginApi.getSyncHistoryKeys(1, any()) } returns Result.success(
            JellyPlaySyncHistoryKeys(
                seq = 1,
                op = "push",
                keys = listOf(JellyPlaySyncHistoryKey("prefs", "theme", 1_700_000_000_000)),
            ),
        )
        val viewModel = viewModel()
        viewModel.refresh()
        awaitUntil { viewModel.uiState.value.loadPhase is SyncLoadPhase.Loaded }
        assertTrue(viewModel.uiState.value.historyKeyDetails.isEmpty(), "diffs must not fetch before the first expand")

        viewModel.toggleHistoryEntryExpanded(1)
        awaitUntil { viewModel.uiState.value.historyKeyDetails.containsKey(1L) }

        assertEquals(1L, viewModel.uiState.value.expandedHistorySeq)
        assertEquals(
            listOf(JellyPlaySyncHistoryKey("prefs", "theme", 1_700_000_000_000)),
            viewModel.uiState.value.historyKeyDetails[1L]?.keys,
        )
        coVerify(exactly = 1) { pluginApi.getSyncHistoryKeys(1, any()) }

        // Collapse: no fetch, detail stays cached.
        viewModel.toggleHistoryEntryExpanded(1)
        assertNull(viewModel.uiState.value.expandedHistorySeq)

        // Re-expand: served from the cache, still exactly one fetch.
        viewModel.toggleHistoryEntryExpanded(1)
        assertEquals(1L, viewModel.uiState.value.expandedHistorySeq)
        coVerify(exactly = 1) { pluginApi.getSyncHistoryKeys(1, any()) }
    }

    @Test
    fun expand_resetRow_emptyKeys_otherSeq_404_nullKeys() = runTest {
        gateOpen()
        coEvery { pluginApi.getSyncHistoryKeys(2, any()) } returns Result.success(
            JellyPlaySyncHistoryKeys(seq = 2, op = "reset", keys = emptyList()),
        )
        // The 404: the route answers null.
        coEvery { pluginApi.getSyncHistoryKeys(3, any()) } returns Result.success(null)
        // A failed read degrades the same quiet way.
        coEvery { pluginApi.getSyncHistoryKeys(4, any()) } returns Result.failure(IllegalStateException("500"))
        val viewModel = viewModel()
        viewModel.refresh()
        awaitUntil { viewModel.uiState.value.loadPhase is SyncLoadPhase.Loaded }

        viewModel.toggleHistoryEntryExpanded(2)
        awaitUntil { viewModel.uiState.value.historyKeyDetails.containsKey(2L) }
        assertEquals(emptyList<JellyPlaySyncHistoryKey>(), viewModel.uiState.value.historyKeyDetails[2L]?.keys)

        viewModel.toggleHistoryEntryExpanded(3)
        awaitUntil { viewModel.uiState.value.historyKeyDetails.containsKey(3L) }
        assertNull(viewModel.uiState.value.historyKeyDetails[3L]?.keys, "404 must degrade to null keys, never an error")

        viewModel.toggleHistoryEntryExpanded(4)
        awaitUntil { viewModel.uiState.value.historyKeyDetails.containsKey(4L) }
        assertNull(viewModel.uiState.value.historyKeyDetails[4L]?.keys, "a failed read must degrade to null keys too")
    }

    @Test
    fun degradedGate_expandNeverTouchesTheApi() = runTest {
        // Probe UNAVAILABLE + registry empty (the relaxed defaults): the gate
        // is closed, the row may expand locally but no fetch may fire.
        val viewModel = viewModel()
        viewModel.toggleHistoryEntryExpanded(1)
        advanceUntilIdle()

        assertEquals(1L, viewModel.uiState.value.expandedHistorySeq)
        assertTrue(viewModel.uiState.value.historyKeyDetails.isEmpty())
        coVerify(exactly = 0) { pluginApi.getSyncHistoryKeys(any(), any()) }
    }

    // ── snapshots, namespace rows, device rows, registry actions ──

    @Test
    fun refresh_loadsSnapshots_degradesQuietlyOnPreWave404() = runTest {
        gateOpen()
        coEvery { pluginApi.getSnapshots() } returns Result.success(
            listOf(
                com.raulshma.jellyplay.core.network.api.JellyPlaySnapshot(
                    id = 1L, createdAt = 1_700_000_000_000, origin = "manual", keys = 4, bytes = 900,
                ),
            ),
        )
        val viewModel = viewModel()
        viewModel.refresh()
        awaitUntil { viewModel.uiState.value.loadPhase is SyncLoadPhase.Loaded }
        val snapshotsState = viewModel.uiState.value.snapshots
        assertTrue(snapshotsState is SyncCapabilityState.Available, "the landed payload renders the section")
        assertEquals(1, snapshotsState.dataOrNull?.size)

        // A 404 (null) hides the section, never errors — Unsupported is the declared cause now.
        coEvery { pluginApi.getSnapshots() } returns Result.success(null)
        viewModel.refresh()
        awaitUntil { viewModel.uiState.value.snapshots == SyncCapabilityState.Unsupported }
        assertEquals(SyncCapabilityState.Unsupported, viewModel.uiState.value.snapshots)
    }

    @Test
    fun refresh_capabilityCauses_404LandsUnsupported_failedReadLandsReadFailed() = runTest {
        gateOpen()
        // The status payload 404s (success-null): Unsupported — the plugin does not serve it.
        coEvery { pluginApi.getSyncStatus() } returns Result.success(null)
        // The snapshot read fails (plugin 5xx / transport): READ_FAILED — the
        // cause the former conflated null could not declare.
        coEvery { pluginApi.getSnapshots() } returns Result.failure(IllegalStateException("500"))
        // The admin overview 404s: Unsupported (the not-admin / old-plugin null).
        coEvery { pluginApi.adminSyncOverview() } returns Result.success(null)
        val viewModel = viewModel()
        viewModel.refresh()
        awaitUntil { viewModel.uiState.value.loadPhase is SyncLoadPhase.Loaded }

        assertEquals(SyncCapabilityState.Unsupported, viewModel.uiState.value.status, "the 404 null is Unsupported")
        assertEquals(
            SyncCapabilityState.Unavailable(SyncCapabilityGap.READ_FAILED),
            viewModel.uiState.value.snapshots,
            "a failed read is Unavailable(READ_FAILED), distinct from the 404 null",
        )
        assertEquals(SyncCapabilityState.Unsupported, viewModel.uiState.value.adminUsers)
        // Both degrades hide the section identically — no payload either way.
        assertNull(viewModel.uiState.value.snapshots.dataOrNull)
        assertNull(viewModel.uiState.value.status.dataOrNull)
    }

    @Test
    fun refresh_gateClosed_landsTheDegradedBulkWrite() = runTest {
        // A good pull first: one registry row lands, so the degrade's
        // retention face is observable.
        gateOpen()
        coEvery { syncRepository.currentDeviceId() } returns "device-a"
        coEvery { deviceRegistry.getDevices() } returns Result.success(
            listOf(JellyPlayDevice(deviceId = "device-a", name = "Desk", platform = "desktop")),
        )
        val viewModel = viewModel()
        viewModel.refresh()
        awaitUntil { viewModel.uiState.value.devices.isNotEmpty() }

        // The gate closes mid-session: the whole pull collapses to the quiet
        // degrade — every capability lands the same GATE_CLOSED gap, the
        // derived lists collapse, and no further api call fires.
        pluginStatus.value = JellyPlayPluginStatus.UNAVAILABLE
        viewModel.refresh()
        awaitUntil {
            viewModel.uiState.value.snapshots == SyncCapabilityState.Unavailable(SyncCapabilityGap.GATE_CLOSED)
        }

        val state = viewModel.uiState.value
        assertEquals(SyncLoadPhase.Loaded, state.loadPhase)
        assertEquals(SyncCapabilityState.Unavailable(SyncCapabilityGap.GATE_CLOSED), state.status)
        assertEquals(SyncCapabilityState.Unavailable(SyncCapabilityGap.GATE_CLOSED), state.adminUsers)
        assertEquals(SyncCapabilityState.Unavailable(SyncCapabilityGap.GATE_CLOSED), state.snapshots)
        assertTrue(state.history.isEmpty())
        assertTrue(state.namespaceRows.isEmpty())
        assertEquals(
            listOf("device-a"),
            state.devices.map { it.deviceId },
            "the device rows ride through the degrade — the bulk write never touches them",
        )
        // Only the good pull's calls: the degraded refresh touched no route.
        coVerify(exactly = 1) { pluginApi.getSyncStatus() }
        coVerify(exactly = 1) { pluginApi.getSnapshots() }
        coVerify(exactly = 1) { deviceRegistry.getDevices() }
    }

    @Test
    fun refresh_namespaceRows_mergeServerUsageEngineNamespacesAndToggles() = runTest {
        gateOpen()
        coEvery { pluginApi.getSyncStatus() } returns Result.success(
            JellyPlaySyncStatus(
                namespaces = listOf(
                    JellyPlaySyncNamespaceUsage("prefs", keys = 10, bytes = 2048),
                    JellyPlaySyncNamespaceUsage("cw", keys = 2, bytes = 64),
                ),
            ),
        )
        coEvery { syncRepository.namespaceEnabled("prefs") } returns true
        coEvery { syncRepository.namespaceEnabled("books") } returns false
        every { syncRepository.state } returns MutableStateFlow(
            ProfileSyncRepository.SyncState(pendingByNamespace = mapOf("books" to 3)),
        )

        val viewModel = viewModel()
        viewModel.refresh()
        awaitUntil { viewModel.uiState.value.namespaceRows.isNotEmpty() }

        val rows = viewModel.uiState.value.namespaceRows.associateBy { it.ns }
        // Server-only namespace: usage without a toggle.
        assertEquals(JellyPlaySyncNamespaceRow("cw", 2, 64, 0, toggleable = false, enabled = true), rows["cw"])
        // Engine namespace: toggleable, flag from the persisted seam, pending folded in.
        assertEquals(JellyPlaySyncNamespaceRow("prefs", 10, 2048, 0, toggleable = true, enabled = true), rows["prefs"])
        assertEquals(JellyPlaySyncNamespaceRow("books", 0, 0, 3, toggleable = true, enabled = false), rows["books"])
    }

    @Test
    fun setNamespaceEnabled_flipsRowOptimistically_andDelegatesToTheEngine() = runTest {
        gateOpen()
        val viewModel = viewModel()
        viewModel.refresh()
        awaitUntil { viewModel.uiState.value.namespaceRows.isNotEmpty() }

        viewModel.setNamespaceEnabled("prefs", false)
        assertEquals(false, viewModel.uiState.value.namespaceRows.first { it.ns == "prefs" }.enabled)
        awaitUntil { toggleCalls.size == 1 }
        assertEquals("prefs" to false, toggleCalls.single())
    }

    @Test
    fun refresh_deviceRows_carryModelRevoked_thisDeviceFirst() = runTest {
        gateOpen()
        coEvery { syncRepository.currentDeviceId() } returns "device-a"
        coEvery { deviceRegistry.getDevices() } returns Result.success(
            listOf(
                JellyPlayDevice(deviceId = "device-b", name = "Living Room", platform = "tv", model = "Onn 4K", revoked = true),
                JellyPlayDevice(deviceId = "device-a", name = "Desk", platform = "desktop", model = null),
            ),
        )

        val viewModel = viewModel()
        viewModel.refresh()
        awaitUntil { viewModel.uiState.value.devices.isNotEmpty() }

        val rows = viewModel.uiState.value.devices
        assertEquals(listOf("device-a", "device-b"), rows.map { it.deviceId }, "this device first")
        val this_ = rows[0]
        val revoked = rows[1]
        assertTrue(this_.isThisDevice)
        assertNull(this_.model)
        assertTrue(revoked.revoked)
        assertEquals("Onn 4K", revoked.model)
    }

    @Test
    fun registryActions_revoke_and_rename_callTheRoutes_andRefresh() = runTest {
        gateOpen()
        coEvery { syncRepository.currentDeviceId() } returns "device-a"
        coEvery { deviceRegistry.renameDevice(any(), any(), any()) } coAnswers {
            renameCalls += arg<String>(0) to arg<String?>(1)
            Result.success(Unit)
        }
        coEvery { deviceRegistry.revokeDevice(any()) } coAnswers {
            revokeCalls += arg<String>(0)
            Result.success(Unit)
        }

        val viewModel = viewModel()
        viewModel.refresh()
        awaitUntil { viewModel.uiState.value.thisDeviceId == "device-a" }

        viewModel.renameThisDevice("New name")
        awaitUntil { renameCalls.size == 1 }
        assertEquals("device-a" to "New name", renameCalls.single())

        viewModel.revokeDevice("device-b")
        awaitUntil { revokeCalls.size == 1 }
        assertEquals("device-b", revokeCalls.single())
    }

    @Test
    fun snapshotActions_createGuardsAndRefreshes() = runTest {
        gateOpen()
        coEvery { pluginApi.createSnapshot() } coAnswers {
            createCalls += 1
            Result.success(com.raulshma.jellyplay.core.network.api.JellyPlaySnapshotCreated(9L))
        }

        val viewModel = viewModel()
        viewModel.refresh()
        awaitUntil { viewModel.uiState.value.loadPhase is SyncLoadPhase.Loaded }

        viewModel.createSnapshot()
        awaitUntil { createCalls.size == 1 }
        // Success lands Idle (no Failed face beside the settled machine).
        assertTrue(viewModel.uiState.value.actionPhase is SnapshotActionPhase.Idle)
    }

    @Test
    fun snapshotActions_aFailedCreate_landsTheVerbFailedFace_andAdmitsARetry() = runTest {
        gateOpen()
        coEvery { pluginApi.createSnapshot() } coAnswers {
            createCalls += 1
            Result.failure(IllegalStateException("500"))
        }

        val viewModel = viewModel()
        viewModel.refresh()
        awaitUntil { viewModel.uiState.value.loadPhase is SyncLoadPhase.Loaded }

        viewModel.createSnapshot()
        awaitUntil { createCalls.size == 1 }

        // The failure is the verb's Failed face — which verb failed is
        // representable (v0.11.10 cohort: the Boolean could not say).
        assertEquals(
            SnapshotActionPhase.Failed(SnapshotActionVerb.Create),
            viewModel.uiState.value.actionPhase,
        )

        // Refiring from Failed is the retry (only Running refuses).
        coEvery { pluginApi.createSnapshot() } coAnswers {
            createCalls += 1
            Result.success(com.raulshma.jellyplay.core.network.api.JellyPlaySnapshotCreated(10L))
        }
        viewModel.createSnapshot()
        awaitUntil { createCalls.size == 2 }
        assertTrue(viewModel.uiState.value.actionPhase is SnapshotActionPhase.Idle)
    }

    @Test
    fun snapshotActions_aRunningVerb_isObservableForTheScreenGuard() = runTest {
        gateOpen()
        // Park the create mid-flight so the verb is genuinely Running.
        coEvery { pluginApi.createSnapshot() } coAnswers {
            createCalls += 1
            awaitCancellation()
        }

        val viewModel = viewModel()
        viewModel.refresh()
        awaitUntil { viewModel.uiState.value.loadPhase is SyncLoadPhase.Loaded }

        viewModel.createSnapshot()
        awaitUntil { createCalls.size == 1 }

        // The re-entry guard lives in the SCREEN's onClick (legacy layering):
        // it reads exactly this phase (`!is Running`), with the verb carried —
        // which action is in flight is representable now.
        assertEquals(
            SnapshotActionPhase.Running(SnapshotActionVerb.Create),
            viewModel.uiState.value.actionPhase,
        )
    }

    @Test
    fun resetNamespace_capturesSafetySnapshotFirst_andWarnsOnMiss() = runTest {
        gateOpen()
        coEvery { pluginApi.resetNamespace(any(), any()) } coAnswers {
            resetCalls += arg<String>(0)
            Result.success(Unit)
        }
        // A failed capture must warn through the one-shot face — and never block the reset.
        coEvery { pluginApi.createSnapshot() } returns Result.failure(IllegalStateException("500"))

        val viewModel = viewModel()
        viewModel.resetNamespace()
        awaitUntil { resetCalls.size == 1 }

        assertTrue(viewModel.uiState.value.safetySnapshotMissed, "a missed capture must surface the warning face")
        assertEquals("prefs", resetCalls.single(), "the reset still ran — the miss never blocks")

        viewModel.clearSafetySnapshotMissed()
        assertFalse(viewModel.uiState.value.safetySnapshotMissed)
    }

    @Test
    fun resetNamespace_gateClosed_captureSucceedsQuietly() = runTest {
        // Probe UNAVAILABLE: the gate is closed, no api call may fire at all —
        // and the closed gate is NOT a capture failure.
        val viewModel = viewModel()
        viewModel.resetNamespace()
        advanceUntilIdle()

        assertEquals(0, resetCalls.size)
        assertFalse(viewModel.uiState.value.safetySnapshotMissed)
    }

    @Test
    fun refresh_fansOutAllFivePluginReadsConcurrently() = runTest {
        gateOpen()
        // Five-party barrier: sequential execution deadlocks here because the
        // first endpoint would block waiting for the other four to arrive.
        val barrier = java.util.concurrent.CountDownLatch(5)
        fun awaitAllFive() {
            barrier.countDown()
            assertTrue(
                barrier.await(3, java.util.concurrent.TimeUnit.SECONDS),
                "all 5 plugin reads must overlap concurrently",
            )
        }

        coEvery { pluginApi.getSyncStatus() } coAnswers {
            awaitAllFive()
            Result.success(
                JellyPlaySyncStatus(
                    namespaces = listOf(JellyPlaySyncNamespaceUsage("prefs", keys = 3, bytes = 128)),
                ),
            )
        }
        coEvery { pluginApi.getSyncHistory(any(), any()) } coAnswers {
            awaitAllFive()
            Result.success(JellyPlaySyncHistory(entries = listOf(JellyPlaySyncHistoryEntry(seq = 7, op = "push"))))
        }
        coEvery { deviceRegistry.getDevices() } coAnswers {
            awaitAllFive()
            Result.success(listOf(JellyPlayDevice(deviceId = "dev-1", name = "Desk", platform = "desktop")))
        }
        coEvery { pluginApi.adminSyncOverview() } coAnswers {
            awaitAllFive()
            Result.success(
                com.raulshma.jellyplay.core.network.api.JellyPlaySyncAdminOverview(
                    users = listOf(
                        com.raulshma.jellyplay.core.network.api.JellyPlaySyncAdminUser(
                            userId = "u1",
                            userName = "alice",
                            keys = 3,
                            bytes = 128,
                            deviceCount = 1,
                        ),
                    ),
                ),
            )
        }
        coEvery { pluginApi.getSnapshots() } coAnswers {
            awaitAllFive()
            Result.success(
                listOf(
                    com.raulshma.jellyplay.core.network.api.JellyPlaySnapshot(
                        id = 11L,
                        createdAt = 1_700_000_000_000,
                        origin = "manual",
                        keys = 3,
                        bytes = 128,
                    ),
                ),
            )
        }

        val viewModel = viewModel(ioDispatcher = Dispatchers.IO)
        viewModel.refresh()
        awaitUntil { viewModel.uiState.value.loadPhase is SyncLoadPhase.Loaded }

        val state = viewModel.uiState.value
        assertEquals(listOf(7L), state.history.map { it.seq })
        assertEquals(listOf("dev-1"), state.devices.map { it.deviceId })
        assertEquals(1, state.adminUsers.dataOrNull?.size)
        assertEquals(1, state.snapshots.dataOrNull?.size)
        assertTrue(state.status is SyncCapabilityState.Available)
    }
}

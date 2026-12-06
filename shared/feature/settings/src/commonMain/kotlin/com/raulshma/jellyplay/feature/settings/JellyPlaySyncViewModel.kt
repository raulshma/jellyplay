package com.raulshma.jellyplay.feature.settings

import androidx.compose.runtime.Immutable
import com.raulshma.jellyplay.core.concurrency.runCatchingRethrowingCancellation
import com.raulshma.jellyplay.core.data.repository.ProfileSyncRepository
import com.raulshma.jellyplay.core.data.session.JellyPlayPluginStatusStore
import com.raulshma.jellyplay.core.data.session.settingsSyncGateOpen
import com.raulshma.jellyplay.core.data.worker.SettingsSyncScheduler
import com.raulshma.jellyplay.core.network.api.JellyPlayDeviceRegistryRoutes
import com.raulshma.jellyplay.core.network.api.JellyPlaySettingsSyncRoutes
import com.raulshma.jellyplay.core.network.api.JellyPlaySnapshot
import com.raulshma.jellyplay.core.network.api.JellyPlaySyncAdminUser
import com.raulshma.jellyplay.core.network.api.JellyPlaySyncDeviceStat
import com.raulshma.jellyplay.core.network.api.JellyPlaySyncHistoryEntry
import com.raulshma.jellyplay.core.network.api.JellyPlaySyncHistoryKey
import com.raulshma.jellyplay.core.network.api.JellyPlaySyncHistoryKeys
import com.raulshma.jellyplay.core.network.api.JellyPlaySyncAdminOverview
import com.raulshma.jellyplay.core.network.api.JellyPlaySyncNamespaceUsage
import com.raulshma.jellyplay.core.network.api.JellyPlaySyncStatus
import com.raulshma.jellyplay.core.ui.viewmodel.JellyPlayViewModel
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * One merged "Devices" row: the plugin's device registry ([JellyPlayDevice])
 * enriched with the server-recorded last sync ([JellyPlaySyncDeviceStat]) by
 * [mergeDevices]. Registry-v7 fields ([model], [revoked]) are additive — an
 * empty model and a false revoked read exactly like the pre-registry rows.
 */
@Immutable
data class JellyPlaySyncDeviceRow(
    val deviceId: String,
    val name: String,
    val platform: String,
    val model: String?,
    val lastSyncAt: Long?,
    val lastOp: String,
    val revoked: Boolean,
    val isThisDevice: Boolean,
)

/**
 * One namespace row of the selective-sync + usage face: the server-recorded
 * usage ([keys]/[bytes], 0 when the server's status payload is unavailable)
 beside the device-local state — the pending push count and the per-namespace
 * selective-sync toggle. [toggleable] marks namespaces this engine actually
 * syncs through a registered adapter; server-only namespaces render usage
 * without a toggle.
 */
@Immutable
data class JellyPlaySyncNamespaceRow(
    val ns: String,
    val keys: Int,
    val bytes: Long,
    val pending: Int,
    val toggleable: Boolean,
    val enabled: Boolean,
)

/**
 * One history row's per-key diff detail ([JellyPlaySyncViewModel] fetches it
 * lazily on first expand, cached per seq).
 */
@Immutable
data class JellyPlaySyncHistoryKeyDetail(
    val isLoading: Boolean = false,
    /**
     * The changed keys, `ns`/`key` pairs. Empty = the server holds no diff
     * for the entry (reset rows). null = the server's plugin does not serve the
     * per-key history read (404) — the quiet "—" degrade, never an error.
     */
    val keys: List<JellyPlaySyncHistoryKey>? = null,
)

/** The snapshot-sheet verb a [SnapshotActionPhase] reports. */
enum class SnapshotActionVerb {
    /** The manual restore-point capture. */
    Create,
    /** The settings export bundle read (the screen's share seam). */
    Export,
}

/**
 * The snapshot-sheet action machine: one verb runs at a time, its failure
 * shows as the banner's second face and is cleared by the next action. The
 * re-entry guard is [Running] — refiring from [Failed] is the retry.
 */
sealed interface SnapshotActionPhase {
    data object Idle : SnapshotActionPhase
    data class Running(val verb: SnapshotActionVerb) : SnapshotActionPhase
    data class Failed(val verb: SnapshotActionVerb) : SnapshotActionPhase
}

/**
 * The whole-pull ladder ([JellyPlaySyncViewModel.refresh] is ONE bulk write —
 * there is no per-section loading to observe). Replaces the former
 * `isLoading: Boolean`, which was true only until the first refresh's bulk
 * write landed and never re-entered true afterward.
 */
sealed interface SyncLoadPhase {
    /** Before the first refresh lands. */
    data object Loading : SyncLoadPhase

    /** A refresh's bulk write has landed; later refreshes overwrite in place. */
    data object Loaded : SyncLoadPhase
}

/**
 * Why a server-side capability read has nothing to show. The former nullable
 * sentinels conflated these causes into one null each; they are declared data
 * now — while the screen's hide/show behavior is unchanged (only
 * [SyncCapabilityState.Available] renders).
 */
enum class SyncCapabilityGap {
    /** The sync gate closed — the plugin-gating contract's degrade (the whole pull collapses). */
    GATE_CLOSED,

    /** The read failed (transport error / plugin 5xx) — the section hides quietly, as every failure always did. */
    READ_FAILED,
}

/**
 * One server-side section's capability face: whether the plugin serves the
 * capability at all ([Unsupported] — the 404 null; the admin overview's
 * not-admin/old-plugin null), whether the read failed or the gate closed
 * ([Unavailable], with its [SyncCapabilityGap]), or its data ([Available]).
 * Replaces the former nullable sentinels on `status` / `adminUsers` /
 * `snapshots`, whose nulls each conflated distinct causes the screen could
 * not tell apart and hid the section either way.
 */
sealed interface SyncCapabilityState<out T> {
    /** The payload when [Available], null otherwise (the payload-only readers, e.g. the sync-now line). */
    val dataOrNull: T?

    /** The plugin does not serve this capability — the quiet 404/not-admin degrade. */
    data object Unsupported : SyncCapabilityState<Nothing> {
        override val dataOrNull: Nothing? get() = null
    }

    /** The capability exists but this read has nothing to show — [SyncCapabilityGap] says why. */
    data class Unavailable(val reason: SyncCapabilityGap) : SyncCapabilityState<Nothing> {
        override val dataOrNull: Nothing? get() = null
    }

    /** The read landed — the section renders. */
    data class Available<out T>(val data: T) : SyncCapabilityState<T> {
        override val dataOrNull: T? get() = data
    }
}

/** The sync screen's loaded state. */
@Immutable
data class JellyPlaySyncUiState(
    /** The whole-pull ladder ([SyncLoadPhase]) — replaced the former `isLoading: Boolean`. */
    val loadPhase: SyncLoadPhase = SyncLoadPhase.Loading,
    /**
     * The server's sync usage payload as a [SyncCapabilityState] — Unsupported
     * when the server's plugin does not serve sync status (404); the
     * usage/history sections degrade quietly either way.
     */
    val status: SyncCapabilityState<JellyPlaySyncStatus> = SyncCapabilityState.Unsupported,
    val history: List<JellyPlaySyncHistoryEntry> = emptyList(),
    val devices: List<JellyPlaySyncDeviceRow> = emptyList(),
    /**
     * The admin overview's per-user rows as a [SyncCapabilityState] —
     * Unsupported when the caller is not an admin (or the plugin predates the
     * read) — the card hides.
     */
    val adminUsers: SyncCapabilityState<List<JellyPlaySyncAdminUser>> = SyncCapabilityState.Unsupported,
    /** This device's persisted sync identity — the "This device" badge's match key. */
    val thisDeviceId: String? = null,
    /** The expanded history row (its per-key diff below the row); null = none. */
    val expandedHistorySeq: Long? = null,
    /** Per-seq diff details, fetched lazily on first expand and cached. */
    val historyKeyDetails: Map<Long, JellyPlaySyncHistoryKeyDetail> = emptyMap(),
    /**
     * The server's rolling restore points, newest first, as a
     * [SyncCapabilityState] — Unsupported when the plugin does not serve
     * them, Unavailable on a failed read or a closed gate — the section
     * hides quietly either way.
     */
    val snapshots: SyncCapabilityState<List<JellyPlaySnapshot>> = SyncCapabilityState.Unsupported,
    /** The selective-sync + usage rows (server usage ∪ engine namespaces); built by [refresh]. */
    val namespaceRows: List<JellyPlaySyncNamespaceRow> = emptyList(),
    /**
     * The snapshot-sheet action machine ([SnapshotActionPhase]) — which verb
     * is running/failing is representable, and a failure can no longer ride
     * beside a fresh in-flight run (the v0.11.10 cohort: this replaced the
     * `actionInFlight`/`actionError` Booleans).
     */
    val actionPhase: SnapshotActionPhase = SnapshotActionPhase.Idle,
    /**
     * One-shot warning: the pre-destructive safety restore point could
     * not be captured before the namespace reset (the reset still ran — the
     * miss never blocks). Cleared by [JellyPlaySyncViewModel.clearSafetySnapshotMissed].
     */
    val safetySnapshotMissed: Boolean = false,
)

/**
 * The companion-plugin settings-sync screen's model: the sync
 * engine's toggle + manual cycles ([ProfileSyncRepository]) beside the
 * server-side usage / history / admin-overview reads, the conflict-resolution
 * intents, the selective-sync toggles, the device registry actions
 * (rename/revoke), the restore points (create only — restores route through
 * the unified [RestoreWizardViewModel]), and the JSON export.
 *
 * The destructive namespace reset captures a best-effort safety
 * restore point first ([captureSafetySnapshot] — the same helper the wizard
 * and the factory reset run); a miss surfaces as a one-shot warning face.
 *
 * The screen is reachable ONLY through the settings root's capability-gated
 * "Sync" entry (plugin probe AVAILABLE + the `settings-sync` meta feature key
 * — meta keys carry no user toggle, so the gate is probe-only), but the api
 * calls are STILL gate-checked here — the gate is re-checked at every call,
 * so the api client is never touched without it (the plugin-gating contract;
 * the capabilities contract can degrade mid-session). A degraded gate collapses
 * the loaded state to the quiet "unavailable" shape instead of erroring.
 */
class JellyPlaySyncViewModel(
    private val syncRepository: ProfileSyncRepository,
    private val pluginApiClient: JellyPlaySettingsSyncRoutes,
    private val deviceRegistry: JellyPlayDeviceRegistryRoutes,
    private val statusStore: JellyPlayPluginStatusStore,
    /**
     * The background flush scheduler (the sync-flush contract) — the disable
     * edge of the sync toggle de-arms its 12h catch-up periodic here. Null in
     * direct-construction tests.
     */
    private val syncScheduler: SettingsSyncScheduler? = null,
    private val ioDispatcher: CoroutineDispatcher = settingsIoDispatcher,
) : JellyPlayViewModel() {

    private val _uiState = MutableStateFlow(JellyPlaySyncUiState())
    val uiState: StateFlow<JellyPlaySyncUiState> = _uiState.asStateFlow()

    /** The sync engine's outcome (opt-in toggle, last sync, errors, conflicts, pending). */
    val syncState: StateFlow<ProfileSyncRepository.SyncState> = syncRepository.state

    /** The resolved profile this device syncs under (the informational row). */
    val deviceProfile: String = syncRepository.resolvedProfile

    /** The namespaces this engine's adapters sync — the selective-sync toggle rows. */
    val activeNamespaces: List<String> = syncRepository.activeNamespaces

    /**
     * One pull of every server-side face (usage, history, devices, admin
     * overview, snapshots) plus the device-local selective-sync flags. Fired
     * by the screen on open and after each manual action. The capability
     * reads land as ONE bulk write: a failed read → [SyncCapabilityState.Unavailable]
     * ([SyncCapabilityGap.READ_FAILED]), a 404/null payload →
     * [SyncCapabilityState.Unsupported] (the admin read degrades on 403
     * (non-admin) the same way), a landed payload → [SyncCapabilityState.Available].
     */
    fun refresh() {
        scope.launch {
            if (!syncGateOpen()) {
                _uiState.update {
                    it.copy(
                        loadPhase = SyncLoadPhase.Loaded,
                        status = SyncCapabilityState.Unavailable(SyncCapabilityGap.GATE_CLOSED),
                        history = emptyList(),
                        adminUsers = SyncCapabilityState.Unavailable(SyncCapabilityGap.GATE_CLOSED),
                        snapshots = SyncCapabilityState.Unavailable(SyncCapabilityGap.GATE_CLOSED),
                        namespaceRows = emptyList(),
                    )
                }
                return@launch
            }
            val thisDeviceId = runCatchingRethrowingCancellation { syncRepository.currentDeviceId() }.getOrNull()
                ?: _uiState.value.thisDeviceId
            // Five independent server reads: fan out on ioDispatcher so
            // slow plugin endpoints overlap rather than stacking end-to-end.
            val (statusResult, history, registryDevices, adminResult, snapshotsResult) = coroutineScope {
                val statusDeferred = async(ioDispatcher) { pluginApiClient.getSyncStatus() }
                val historyDeferred = async(ioDispatcher) {
                    pluginApiClient.getSyncHistory(limit = HISTORY_LIMIT).getOrNull()
                }
                val devicesDeferred = async(ioDispatcher) {
                    deviceRegistry.getDevices().getOrNull().orEmpty()
                }
                val adminDeferred = async(ioDispatcher) { pluginApiClient.adminSyncOverview() }
                val snapshotsDeferred = async(ioDispatcher) { pluginApiClient.getSnapshots() }
                RefreshReads(
                    statusResult = statusDeferred.await(),
                    history = historyDeferred.await(),
                    registryDevices = devicesDeferred.await(),
                    adminResult = adminDeferred.await(),
                    snapshotsResult = snapshotsDeferred.await(),
                )
            }
            val status = statusResult.getOrNull()
            val namespaceEnabled = buildMap {
                for (ns in activeNamespaces) {
                    put(ns, runCatchingRethrowingCancellation { syncRepository.namespaceEnabled(ns) }.getOrDefault(true))
                }
            }

            _uiState.update {
                it.copy(
                    loadPhase = SyncLoadPhase.Loaded,
                    thisDeviceId = thisDeviceId,
                    status = statusResult.toCapability { it },
                    history = history?.entries.orEmpty(),
                    devices = mergeDevices(registryDevices, status?.perDevice.orEmpty(), thisDeviceId),
                    adminUsers = adminResult.toCapability { it.users },
                    snapshots = snapshotsResult.toCapability { it },
                    namespaceRows = mergeNamespaces(
                        status?.namespaces.orEmpty(),
                        activeNamespaces,
                        namespaceEnabled,
                        syncRepository.state.value.pendingByNamespace,
                    ),
                )
            }
        }
    }

    /** The opt-in toggle — the same mechanism the old settings-root rows drove. */
    fun setSyncEnabled(enabled: Boolean) {
        syncRepository.setEnabled(enabled)
        if (enabled) {
            // First enable pulls + pushes immediately so the toggle has an effect.
            scope.launch {
                syncRepository.requestSync()
                refresh()
            }
        } else {
            // The periodic catch-up is armed only while sync is enabled — the
            // disable edge de-arms it (a canceled periodic re-arms on the next
            // start or re-enable).
            syncScheduler?.cancelPeriodic()
        }
    }

    /** The manual sync-now cycle; the server faces re-read once it lands. */
    fun syncNow() {
        scope.launch {
            if (!syncGateOpen()) return@launch
            syncRepository.requestSync()
            refresh()
        }
    }

    /** The pull-dominant recovery path: the server's view wins, nothing pushes. */
    fun forceRepull() {
        scope.launch {
            if (!syncGateOpen()) return@launch
            syncRepository.forceRepull()
            refresh()
        }
    }

    /**
     * Wipes the synced `prefs` namespace on the server; every device adopts
     * the tombstone batch on its next cycle and resets the synced prefs to
     * their defaults (the prefs adapter's inbound-tombstone rule). Confirmed
     * by the screen's destructive dialog before reaching here.
     *
     * A best-effort safety restore point is captured first —
     * a miss surfaces as the one-shot warning face, never a blocker.
     */
    fun resetNamespace() {
        scope.launch {
            if (!syncGateOpen()) return@launch
            if (!captureSafetySnapshot(pluginApiClient, statusStore)) {
                _uiState.update { it.copy(safetySnapshotMissed = true) }
            }
            pluginApiClient.resetNamespace(SYNCED_NAMESPACE)
                .onSuccess { refresh() }
        }
    }

    /** Acknowledges the one-shot warning (the screen surfaced it). */
    fun clearSafetySnapshotMissed() {
        _uiState.update { it.copy(safetySnapshotMissed = false) }
    }

    /**
     * Flips the selective-sync toggle for one namespace (the engine persists
     * it device-locally and re-syncs on enable). The local row flips
     * optimistically — the persisted flag re-reads on the next refresh.
     */
    fun setNamespaceEnabled(ns: String, enabled: Boolean) {
        _uiState.update { state ->
            state.copy(
                namespaceRows = state.namespaceRows.map { row ->
                    if (row.ns == ns && row.toggleable) row.copy(enabled = enabled) else row
                },
            )
        }
        scope.launch {
            if (!syncGateOpen()) return@launch
            runCatchingRethrowingCancellation { syncRepository.setNamespaceEnabled(ns, enabled) }
        }
    }

    /** Conflict resolution, "keep mine": re-pushes the key with a fresh timestamp. */
    fun resolveConflictKeepMine(ns: String, key: String) {
        scope.launch {
            if (!syncGateOpen()) return@launch
            syncRepository.resolveConflictKeepMine(ns, key)
            refresh()
        }
    }

    /** Conflict resolution, "take theirs": adopts the server's current value for the key. */
    fun resolveConflictTakeTheirs(ns: String, key: String) {
        scope.launch {
            if (!syncGateOpen()) return@launch
            syncRepository.resolveConflictTakeTheirs(ns, key)
            refresh()
        }
    }

    /** Renames THIS device in the registry (a no-op when the identity is unknown). */
    fun renameThisDevice(name: String) {
        val deviceId = _uiState.value.thisDeviceId ?: return
        scope.launch {
            if (!syncGateOpen()) return@launch
            deviceRegistry.renameDevice(deviceId, name = name)
                .onSuccess { refresh() }
        }
    }

    /**
     * Revokes [deviceId] — the registry-v7 DELETE: revoke + tombstone wipe of
     * every row the device wrote. Confirmed by the screen's destructive
     * dialog before reaching here.
     */
    fun revokeDevice(deviceId: String) {
        scope.launch {
            if (!syncGateOpen()) return@launch
            deviceRegistry.revokeDevice(deviceId)
                .onSuccess { refresh() }
        }
    }

    /** Captures a manual restore point; the list re-reads once it lands. */
    fun createSnapshot() {
        scope.launch { runSnapshotAction(SnapshotActionVerb.Create) { pluginApiClient.createSnapshot() } }
    }

    /**
     * Fetches the settings export bundle and hands the raw JSON to [onReady]
     * (the screen's share seam). A failed read lands the verb's
     * [SnapshotActionPhase.Failed].
     */
    fun exportSettings(onReady: (String) -> Unit) {
        scope.launch {
            if (!syncGateOpen()) return@launch
            _uiState.update { it.copy(actionPhase = SnapshotActionPhase.Running(SnapshotActionVerb.Export)) }
            val bundle = runCatchingRethrowingCancellation { pluginApiClient.exportSettings().getOrNull() }.getOrNull()
            if (bundle == null) {
                _uiState.update { it.copy(actionPhase = SnapshotActionPhase.Failed(SnapshotActionVerb.Export)) }
            } else {
                _uiState.update { it.copy(actionPhase = SnapshotActionPhase.Idle) }
                onReady(bundle)
            }
        }
    }

    /** The shared runner for the snapshot verbs: gate + phase transitions + refresh. */
    private suspend fun runSnapshotAction(verb: SnapshotActionVerb, action: suspend () -> Result<*>) {
        if (!syncGateOpen()) return
        _uiState.update { it.copy(actionPhase = SnapshotActionPhase.Running(verb)) }
        val result = runCatchingRethrowingCancellation { action().getOrNull() }
        val ok = result.isSuccess && result.getOrNull() != null
        _uiState.update {
            it.copy(actionPhase = if (ok) SnapshotActionPhase.Idle else SnapshotActionPhase.Failed(verb))
        }
        if (ok) refresh()
    }

    /**
     * Expands (or collapses) one history row's per-key diff. First expansion
     * of a seq fetches its detail once — the loading placeholder lands
     * SYNCHRONOUSLY with the expand (the state write happens before the
     * launch, not inside it), so a rapid expand/collapse/expand never
     * double-fetches: the second expand already sees the seq in
     * [JellyPlaySyncUiState.historyKeyDetails]. The cache holds it across
     * collapses and refreshes (seqs are server-monotonic). A degraded gate
     * expands the row without a placeholder and without touching the api; a
     * 404 (old plugin) or a failed read caches the quiet "—" degrade, so a
     * broken seq never retries behind the user's back.
     */
    fun toggleHistoryEntryExpanded(seq: Long) {
        if (_uiState.value.expandedHistorySeq == seq) {
            _uiState.update { it.copy(expandedHistorySeq = null) }
            return
        }
        val cached = _uiState.value.historyKeyDetails[seq]
        if (cached != null || !syncGateOpen()) {
            _uiState.update { it.copy(expandedHistorySeq = seq) }
            return
        }
        _uiState.update {
            it.copy(
                expandedHistorySeq = seq,
                historyKeyDetails = it.historyKeyDetails + (seq to JellyPlaySyncHistoryKeyDetail(isLoading = true)),
            )
        }
        scope.launch {
            val detail = pluginApiClient.getSyncHistoryKeys(seq, HISTORY_KEYS_LIMIT)
                .getOrNull()
                ?.let { keys -> JellyPlaySyncHistoryKeyDetail(keys = keys.keys) }
                ?: JellyPlaySyncHistoryKeyDetail(keys = null)
            _uiState.update { it.copy(historyKeyDetails = it.historyKeyDetails + (seq to detail)) }
        }
    }

    /** The sync surface's gate: [settingsSyncGateOpen] — the meta-keyed, probe-only rule. */
    private fun syncGateOpen(): Boolean = statusStore.settingsSyncGateOpen()

    private data class RefreshReads(
        val statusResult: Result<JellyPlaySyncStatus?>,
        val history: com.raulshma.jellyplay.core.network.api.JellyPlaySyncHistory?,
        val registryDevices: List<com.raulshma.jellyplay.core.network.api.JellyPlayDevice>,
        val adminResult: Result<JellyPlaySyncAdminOverview?>,
        val snapshotsResult: Result<List<JellyPlaySnapshot>?>,
    )

    private companion object {
        /** The one namespace the shipped adapter syncs (the data layer's wiring). */
        const val SYNCED_NAMESPACE = "prefs"

        /** The history window the screen shows (the contract's default page). */
        const val HISTORY_LIMIT = 50

        /** The per-key diff page one expanded history row fetches (the contract's default). */
        const val HISTORY_KEYS_LIMIT = 200

        /**
         * The registry joined with the server's per-device last-sync stats on
         * deviceId — registry rows keep their name/platform/model; when the
         * registry read came back EMPTY (the events face never registered this
         * device, or the read failed) the server's own per-device ledger stands
         * in, its rows surfacing under their raw device id. Ledger entries the
         * registry has never heard of are NOT merged beside registry rows —
         * the registry is the authoritative device list.
         * Pure so the merge stays pin-able without a VM.
         */
        fun mergeDevices(
            registry: List<com.raulshma.jellyplay.core.network.api.JellyPlayDevice>,
            perDevice: List<JellyPlaySyncDeviceStat>,
            thisDeviceId: String?,
        ): List<JellyPlaySyncDeviceRow> {
            val statsByDevice = perDevice.associateBy { it.deviceId }
            val rows = registry.map { device ->
                val stat = statsByDevice[device.deviceId]
                JellyPlaySyncDeviceRow(
                    deviceId = device.deviceId,
                    name = device.name.ifBlank { device.platform.ifBlank { device.deviceId } },
                    platform = device.platform,
                    model = device.model?.takeIf { it.isNotBlank() },
                    lastSyncAt = stat?.lastSyncAt?.takeIf { it > 0 },
                    lastOp = stat?.lastOp.orEmpty(),
                    revoked = device.revoked,
                    isThisDevice = device.deviceId == thisDeviceId,
                )
            }.ifEmpty {
                // No registry entries (the events face never registered this
                // device, or the read failed): fall back to the server's own
                // per-device ledger so the section still says something true.
                perDevice.map { stat ->
                    JellyPlaySyncDeviceRow(
                        deviceId = stat.deviceId,
                        name = stat.deviceId,
                        platform = "",
                        model = null,
                        lastSyncAt = stat.lastSyncAt.takeIf { it > 0 },
                        lastOp = stat.lastOp,
                        revoked = false,
                        isThisDevice = stat.deviceId == thisDeviceId,
                    )
                }
            }
            return rows.sortedWith(
                compareByDescending<JellyPlaySyncDeviceRow> { it.isThisDevice }
                    .thenBy { it.revoked }
                    .thenByDescending { it.lastSyncAt ?: Long.MIN_VALUE },
            )
        }

        /**
         * The selective-sync + usage face: one row per namespace this device
         * knows — the engine's adapter namespaces (toggleable, their
         * device-local flag from the persisted toggles) UNION the server
         * status's namespaces (usage numbers, toggle-less). Rows the server
         * doesn't report usage for show zeros. Pure so the merge stays
         * pin-able without a VM.
         */
        fun mergeNamespaces(
            serverNamespaces: List<JellyPlaySyncNamespaceUsage>,
            engineNamespaces: List<String>,
            engineEnabled: Map<String, Boolean>,
            pending: Map<String, Int>,
        ): List<JellyPlaySyncNamespaceRow> {
            val usageByNs = serverNamespaces.associateBy { it.ns }
            val names = (usageByNs.keys + engineNamespaces).sorted()
            return names.map { ns ->
                val usage = usageByNs[ns]
                val toggleable = ns in engineNamespaces
                JellyPlaySyncNamespaceRow(
                    ns = ns,
                    keys = usage?.keys ?: 0,
                    bytes = usage?.bytes ?: 0,
                    pending = pending[ns] ?: 0,
                    toggleable = toggleable,
                    enabled = if (toggleable) engineEnabled[ns] ?: true else true,
                )
            }
        }
    }
}

/**
 * The capability read's one fold: a THROWN/FAILED [Result] lands
 * [SyncCapabilityState.Unavailable] ([SyncCapabilityGap.READ_FAILED]), a
 * success-null payload lands [SyncCapabilityState.Unsupported] (the 404 /
 * not-admin degrade), and a landed payload is [SyncCapabilityState.Available]
 * of [transform]'s projection. Private so the sentinels' meaning stays
 * single-homed beside the state that carries them.
 */
private fun <P, T> Result<P?>.toCapability(transform: (P) -> T): SyncCapabilityState<T> = when {
    isFailure -> SyncCapabilityState.Unavailable(SyncCapabilityGap.READ_FAILED)
    else -> getOrNull()?.let { SyncCapabilityState.Available(transform(it)) } ?: SyncCapabilityState.Unsupported
}

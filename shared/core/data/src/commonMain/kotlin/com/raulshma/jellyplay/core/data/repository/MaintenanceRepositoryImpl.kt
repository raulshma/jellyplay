package com.raulshma.jellyplay.core.data.repository

import com.raulshma.jellyplay.core.concurrency.runCatchingRethrowingCancellation
import com.raulshma.jellyplay.core.data.session.JellyPlayFeatureGate
import com.raulshma.jellyplay.core.data.session.JellyPlayPluginStatusStore
import com.raulshma.jellyplay.core.data.session.isAvailableNowOrProbe
import com.raulshma.jellyplay.core.model.JellyPlayPluginFeatures
import com.raulshma.jellyplay.core.model.MaintenanceLockMode
import com.raulshma.jellyplay.core.model.MaintenanceMode
import com.raulshma.jellyplay.core.model.MaintenanceState
import com.raulshma.jellyplay.core.network.api.JellyPlayMaintenanceRoutes
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/**
 * Plugin-backed [MaintenanceRepository]: SSE transitions from the events
 * stream and a 60-second tick while active both re-pull the authenticated
 * state; the anonymous public pull serves the login screen pre-session.
 * Every call is capability-gated; failures leave the last state standing.
 */
class MaintenanceRepositoryImpl(
    private val routes: JellyPlayMaintenanceRoutes? = null,
    private val statusStore: JellyPlayPluginStatusStore? = null,
    private val featureGate: JellyPlayFeatureGate? = null,
    private val eventsRepository: JellyPlayEventsRepository? = null,
    private val scope: CoroutineScope? = null,
) : MaintenanceRepository {

    private val _state = MutableStateFlow(MaintenanceState())
    override val state: StateFlow<MaintenanceState> = _state

    init {
        val appScope = scope
        val events = eventsRepository
        if (appScope != null && events != null) {
            appScope.launch {
                events.events.collect { event ->
                    when (event) {
                        is JellyPlayPluginEvent.Maintenance,
                        is JellyPlayPluginEvent.MaintenanceReminder,
                        -> runCatchingRethrowingCancellation { refresh() }
                        else -> Unit
                    }
                }
            }
            appScope.launch {
                while (true) {
                    delay(COUNTDOWN_TICK_MS)
                    if (_state.value.active) {
                        runCatchingRethrowingCancellation { refresh() }
                    }
                }
            }
        }
    }

    override suspend fun refresh() {
        val api = routes ?: return
        if (!gate()) return
        val fresh = api.getMaintenance().getOrNull() ?: return
        _state.value = fresh
    }

    override suspend fun refreshPublic(serverAddress: String?): MaintenanceState? {
        val api = routes ?: return null
        // Pre-login there is no probe to gate on; an authenticated session
        // still confirms the feature key first.
        val store = statusStore
        if (store != null && store.status.value == com.raulshma.jellyplay.core.model.JellyPlayPluginStatus.AVAILABLE &&
            !featureGate.isAvailableNowOrProbe(store, JellyPlayPluginFeatures.MaintenanceMode)
        ) {
            return null
        }
        val fresh = api.getPublicMaintenance(serverAddress).getOrNull() ?: return null
        _state.value = fresh
        return fresh
    }

    override suspend fun setWindow(
        enabled: Boolean,
        mode: MaintenanceMode,
        message: String?,
        endsAtMs: Long?,
        dailyStartMinute: Int?,
        dailyEndMinute: Int?,
        lockMode: MaintenanceLockMode?,
        userIds: List<String>,
    ): MaintenanceState? {
        val api = routes ?: return null
        if (!gate()) return null
        val applied = api.setMaintenanceWindow(
            enabled, mode, message, endsAtMs, dailyStartMinute, dailyEndMinute, lockMode, userIds,
        ).getOrNull() ?: return null
        _state.value = applied
        return applied
    }

    override suspend fun clearWindow(): MaintenanceState? {
        val api = routes ?: return null
        if (!gate()) return null
        val cleared = api.clearMaintenanceWindow().getOrNull() ?: return null
        _state.value = cleared
        return cleared
    }

    private suspend fun gate(): Boolean {
        val store = statusStore ?: return false
        if (routes == null) return false
        store.ensureAvailable()
        return featureGate.isAvailableNowOrProbe(store, JellyPlayPluginFeatures.MaintenanceMode)
    }

    companion object {
        private const val COUNTDOWN_TICK_MS: Long = 60_000L
    }
}

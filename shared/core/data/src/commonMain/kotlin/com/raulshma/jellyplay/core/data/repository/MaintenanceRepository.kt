package com.raulshma.jellyplay.core.data.repository

import com.raulshma.jellyplay.core.model.MaintenanceLockMode
import com.raulshma.jellyplay.core.model.MaintenanceMode
import com.raulshma.jellyplay.core.model.MaintenanceState
import kotlinx.coroutines.flow.StateFlow

/**
 * Maintenance Mode state seam (Wave 3.5): the evaluated window mirrored
 * for banners (home + login), refreshed on SSE transitions from the
 * events stream and on a 60s tick while active (countdown freshness).
 * Reads degrade quietly when gated off / the plugin predates the feature.
 */
interface MaintenanceRepository {
    /** The last pulled state (inactive until the first successful refresh). */
    val state: StateFlow<MaintenanceState>

    /** Authenticated pull into [state]; silent no-op when gated off. */
    suspend fun refresh()

    /** Anonymous pull for [serverAddress] (pre-login); also lands in [state]. Null = gated off/unreachable. */
    suspend fun refreshPublic(serverAddress: String?): MaintenanceState?

    /** Admin window write; returns the applied state (null = gated off/rejected). */
    suspend fun setWindow(
        enabled: Boolean,
        mode: MaintenanceMode,
        message: String?,
        endsAtMs: Long?,
        dailyStartMinute: Int?,
        dailyEndMinute: Int?,
        lockMode: MaintenanceLockMode?,
        userIds: List<String>,
    ): MaintenanceState?

    /** Admin clear: disables the window and restores journaled accounts. */
    suspend fun clearWindow(): MaintenanceState?
}

/** No-op seam for graphs constructed without the plugin routes. */
object NoopMaintenanceRepository : MaintenanceRepository {
    override val state: StateFlow<MaintenanceState> =
        kotlinx.coroutines.flow.MutableStateFlow(MaintenanceState())

    override suspend fun refresh() = Unit
    override suspend fun refreshPublic(serverAddress: String?): MaintenanceState? = null
    override suspend fun setWindow(
        enabled: Boolean,
        mode: MaintenanceMode,
        message: String?,
        endsAtMs: Long?,
        dailyStartMinute: Int?,
        dailyEndMinute: Int?,
        lockMode: MaintenanceLockMode?,
        userIds: List<String>,
    ): MaintenanceState? = null

    override suspend fun clearWindow(): MaintenanceState? = null
}

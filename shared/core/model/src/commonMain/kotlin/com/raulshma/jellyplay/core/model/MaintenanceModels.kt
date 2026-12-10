package com.raulshma.jellyplay.core.model

import kotlinx.serialization.Serializable

/** Window modes (wire spellings are the plugin contract's). */
@Serializable
enum class MaintenanceMode(val wireKey: String) {
    MANUAL("manual"),
    DAILY("daily"),
    ;

    companion object {
        fun fromWireKey(wireKey: String?): MaintenanceMode =
            entries.firstOrNull { it.wireKey == wireKey?.lowercase() } ?: MANUAL
    }
}

/** Lock scopes (wire spellings are the contract's). */
@Serializable
enum class MaintenanceLockMode(val wireKey: String) {
    ACCOUNTS("accounts"),
    REMOTE("remote"),
    BOTH("both"),
    ;

    companion object {
        fun fromWireKey(wireKey: String?): MaintenanceLockMode =
            entries.firstOrNull { it.wireKey == wireKey?.lowercase() } ?: BOTH
    }
}

/**
 * The evaluated maintenance state as clients see it. [message] arrives
 * already rendered server-side (countdown/ends_at substituted at publish
 * time); the live countdown refolds locally via [maintenanceCountdownLabel].
 */
@Serializable
data class MaintenanceState(
    val active: Boolean = false,
    val mode: MaintenanceMode = MaintenanceMode.MANUAL,
    val message: String = "",
    val endsAtMs: Long? = null,
    val dailyStartMinute: Int? = null,
    val dailyEndMinute: Int? = null,
    val lockMode: MaintenanceLockMode? = null,
    val lockedCount: Int = 0,
)

/** Human remaining span ("2h 15m" / "45m" / "30s") — client mirror of the server fold. */
fun maintenanceCountdownLabel(endsAtMs: Long?, nowMs: Long): String {
    if (endsAtMs == null) return "indefinite"
    val remainingMs = endsAtMs - nowMs
    if (remainingMs <= 0) return "now"
    val totalSeconds = remainingMs / 1000
    val hours = totalSeconds / 3600
    val minutes = totalSeconds % 3600 / 60
    val seconds = totalSeconds % 60
    return when {
        hours > 0 -> "${hours}h ${minutes}m"
        minutes > 0 -> "${minutes}m"
        else -> "${seconds}s"
    }
}

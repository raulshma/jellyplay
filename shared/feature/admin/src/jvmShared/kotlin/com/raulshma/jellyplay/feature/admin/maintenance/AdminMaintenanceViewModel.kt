package com.raulshma.jellyplay.feature.admin.maintenance

import androidx.compose.runtime.Immutable
import com.raulshma.jellyplay.core.data.repository.MaintenanceRepository
import com.raulshma.jellyplay.core.model.MaintenanceLockMode
import com.raulshma.jellyplay.core.model.MaintenanceMode
import com.raulshma.jellyplay.core.model.MaintenanceState
import com.raulshma.jellyplay.core.model.wallNowMillis
import com.raulshma.jellyplay.core.ui.viewmodel.JellyPlayViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** The admin maintenance snapshot (mirrors the repository state). */
@Immutable
data class AdminMaintenanceUiState(
    val maintenance: MaintenanceState = MaintenanceState(),
)

/**
 * Admin Maintenance Mode controls (Wave 3.5): mirrors the repository
 * state and applies manual/daily windows through it. Duration presets
 * fold to absolute end instants here so the screen stays declarative.
 */
class AdminMaintenanceViewModel(
    private val maintenanceRepository: MaintenanceRepository,
) : JellyPlayViewModel() {

    private val _state = MutableStateFlow(AdminMaintenanceUiState())
    val state: StateFlow<AdminMaintenanceUiState> = _state.asStateFlow()

    init {
        launch { maintenanceRepository.refresh() }
        launch {
            maintenanceRepository.state.collect { maintenance ->
                _state.update { it.copy(maintenance = maintenance) }
            }
        }
    }

    /** Manual window: [durationMinutes] null = open-ended. */
    fun applyManual(message: String, lockMode: MaintenanceLockMode, durationMinutes: Long?) {
        val endsAt = durationMinutes?.let { wallNowMillis() + it * 60_000L }
        launch {
            maintenanceRepository.setWindow(
                enabled = true,
                mode = MaintenanceMode.MANUAL,
                message = message,
                endsAtMs = endsAt,
                dailyStartMinute = null,
                dailyEndMinute = null,
                lockMode = lockMode,
                userIds = emptyList(),
            )
        }
    }

    /** Daily window from HH:MM texts (already minute-parsed by the screen fold). */
    fun applyDaily(message: String, lockMode: MaintenanceLockMode, startMinute: Int, endMinute: Int) {
        launch {
            maintenanceRepository.setWindow(
                enabled = true,
                mode = MaintenanceMode.DAILY,
                message = message,
                endsAtMs = null,
                dailyStartMinute = startMinute,
                dailyEndMinute = endMinute,
                lockMode = lockMode,
                userIds = emptyList(),
            )
        }
    }

    fun clearWindow() {
        launch { maintenanceRepository.clearWindow() }
    }
}

/** "HH:MM" → minute-of-day (null when malformed or out of range). */
fun parseMinuteOfDay(text: String): Int? {
    val parts = text.trim().split(":")
    if (parts.size != 2) return null
    val hours = parts[0].toIntOrNull() ?: return null
    val minutes = parts[1].toIntOrNull() ?: return null
    if (hours !in 0..23 || minutes !in 0..59) return null
    return hours * 60 + minutes
}

/** Minute-of-day → "HH:MM". */
fun formatMinuteOfDay(minuteOfDay: Int): String {
    val clamped = minuteOfDay.coerceIn(0, 1439)
    return "%02d:%02d".format(clamped / 60, clamped % 60)
}

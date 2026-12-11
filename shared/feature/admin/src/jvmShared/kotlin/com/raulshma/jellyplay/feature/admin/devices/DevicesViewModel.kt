package com.raulshma.jellyplay.feature.admin.devices

import androidx.compose.runtime.Immutable
import com.raulshma.jellyplay.core.data.log.Log
import com.raulshma.jellyplay.core.model.DeviceInfo
import com.raulshma.jellyplay.core.data.repository.AdminRepository
import com.raulshma.jellyplay.core.ui.viewmodel.ConfirmationHost
import com.raulshma.jellyplay.core.ui.viewmodel.JellyPlayViewModel
import com.raulshma.jellyplay.core.ui.viewmodel.loadInto

/**
 * The devices admin load phase — the sealed machine that replaced the former
 * `isLoading` / `isRefreshing` / `error` / `devices` boolean-and-nullable soup
 * (convention §1; the Analytics/Transcodes precedent shape): those fields
 * could hold combinations the screen never meant to render (`isLoading`
 * beside a stale list, an `error` stranded under fresh rows after a
 * successful refresh — the refresh success arm never cleared it) and every
 * render site re-derived which one won. One phase, one render decision.
 */
@Immutable
sealed interface DevicesLoadPhase {
    /** The cold (re)load is in flight — the full-screen spinner. */
    data object Loading : DevicesLoadPhase

    /**
     * A manual refresh is in flight — the pre-refresh [staleDevices] stay
     * visible underneath (the refresh-failure idiom: a failed refresh keeps
     * the stale list silently). Raised ONLY from [Loaded]; a retry from
     * [Failed] keeps the error face until the fetch settles, matching the
     * former behavior where `isRefreshing` never displaced a shown error.
     */
    data class Refreshing(val staleDevices: List<DeviceInfo>) : DevicesLoadPhase

    /** The last fetch settled — the cold load or a refresh landed [devices]. */
    data class Loaded(val devices: List<DeviceInfo>) : DevicesLoadPhase

    /**
     * A load failed with a message — the only surfaced error (the screen's
     * error rung outranks the content, exactly as the former
     * `isLoading → error != null → content` ladder ordered them);
     * [DevicesViewModel.loadDevices] retries it. [staleDevices] is the
     * payload the failure retained (the SyncPlay `Failed(message,
     * staleGroups)` precedent): invisible behind the error face, but it is
     * what a refresh-from-Failed settles against — the former refresh
     * success arm wrote the fresh list WITHOUT clearing the stranded
     * `error`, so the error face persisted over fresh rows, and that
     * observable behaviour is preserved here (success-from-Failed lands
     * `Failed(oldMessage, stale = fresh)`); the former refresh FAILURE
     * arm wrote only `isRefreshing = false`, so a failure-from-Failed
     * leaves this phase entirely unchanged — old message AND old stale.
     *
     * A failure whose exception carries NO message mints no [Failed] arm —
     * the former `error = null` fell through to the content face, so a
     * null-message cold-load failure settles [Loaded] over the retained
     * payload and a null-message refresh failure leaves the standing face
     * untouched (see [DevicesViewModel.refresh]).
     */
    data class Failed(
        val message: String?,
        val staleDevices: List<DeviceInfo> = emptyList(),
    ) : DevicesLoadPhase
}

/** The payload the phase currently holds for rendering/retention (Loaded data, Refreshing/Failed stale, empty under Loading). */
internal fun DevicesLoadPhase.payloadOrEmpty(): List<DeviceInfo> = when (val phase = this) {
    is DevicesLoadPhase.Loaded -> phase.devices
    is DevicesLoadPhase.Refreshing -> phase.staleDevices
    is DevicesLoadPhase.Failed -> phase.staleDevices
    DevicesLoadPhase.Loading -> emptyList()
}

data class DevicesState(
    val loadPhase: DevicesLoadPhase = DevicesLoadPhase.Loading,
    /** True while a delete request is in flight — also the dialog's confirmLoading and the delete-confirmation host's in-flight fact. */
    val isDeleting: Boolean = false,
    val showEditNameDialog: Boolean = false,
    val editDeviceId: String = "",
    val editCustomName: String = "",
)

class DevicesViewModel(
    private val adminRepository: AdminRepository,
) : JellyPlayViewModel() {

    private val _state = composeState(DevicesState())
    val state: DevicesState get() = _state.value

    /**
     * Delete-confirmation host (replaces the old showDeleteDialog +
     * selectedDevice state pair). Settle arm: clears on BOTH outcomes — the
     * dialog always closed on delete and the reload stayed unconditional.
     * Guard source: the host's dismiss/confirm rule; [DevicesState.isDeleting]
     * is the caller-owned in-flight fact it reads.
     */
    val deleteConfirmation = ConfirmationHost<DeviceInfo>()

    init {
        loadDevices()
    }

    fun loadDevices() {
        launch {
            // The payload the former `devices` field retained beside the
            // loading flag — captured before the start arm drops it into
            // Loading, so a failure settles against it (the Failed arm's
            // staleDevices, or Loaded(stale) for a null-message failure).
            val priorDevices = _state.value.loadPhase.payloadOrEmpty()
            loadInto(
                start = { _state.value = _state.value.copy(loadPhase = DevicesLoadPhase.Loading) },
                fetch = { adminRepository.getDevices() },
                onSuccess = { devices ->
                    _state.value = _state.value.copy(loadPhase = DevicesLoadPhase.Loaded(devices))
                },
                onFailure = { e ->
                    Log.e("Devices", "Failed to fetch devices", e)
                    val message = e.message
                    _state.value = _state.value.copy(
                        loadPhase = if (message != null) {
                            DevicesLoadPhase.Failed(message, priorDevices)
                        } else {
                            // Former `error = null` fell through to the
                            // content face over the retained list.
                            DevicesLoadPhase.Loaded(priorDevices)
                        },
                    )
                },
            )
        }
    }

    /**
     * Manual refresh (toolbar / pull-to-refresh): SILENT on failure over
     * content — the stale list stays and no error is set (the former
     * failure arm only dropped `isRefreshing`). Raised only from
     * [DevicesLoadPhase.Loaded] as [DevicesLoadPhase.Refreshing]; a retry
     * from [DevicesLoadPhase.Failed] keeps the error face until the fetch
     * settles.
     *
     * Preservation, not a delta: the former refresh success arm wrote the
     * fresh list and `isRefreshing = false` only, leaving the stranded
     * `error` in place — and the former screen's error rung preceded the
     * content, so the error face persisted over the fresh rows. That is
     * encoded here as `Failed(oldMessage, stale = fresh)`: success from
     * [DevicesLoadPhase.Failed] keeps the error face with the fresh payload
     * retained beneath it; failure from Failed leaves the phase entirely
     * unchanged (old message, old stale — null-message or not), because the
     * former failure arm wrote nothing but `isRefreshing = false` and the
     * shown error was never rewritten.
     */
    fun refresh() {
        launch {
            val priorPhase = _state.value.loadPhase
            if (priorPhase is DevicesLoadPhase.Loaded) {
                _state.value = _state.value.copy(loadPhase = DevicesLoadPhase.Refreshing(priorPhase.devices))
            }
            adminRepository.getDevices()
                .onSuccess { devices ->
                    _state.value = _state.value.copy(
                        loadPhase = when (val phase = _state.value.loadPhase) {
                            // Refresh-from-Failed success: the stranded-error
                            // preservation above (fresh rows retained beneath
                            // the persisting error face).
                            is DevicesLoadPhase.Failed -> phase.copy(staleDevices = devices)
                            else -> DevicesLoadPhase.Loaded(devices)
                        },
                    )
                }
                .onFailure {
                    _state.value = _state.value.copy(
                        loadPhase = when (val phase = _state.value.loadPhase) {
                            // The refresh-failure idiom: restore the
                            // pre-refresh face — unless a concurrent writer
                            // already moved the phase past Refreshing.
                            is DevicesLoadPhase.Refreshing -> priorPhase
                            // HEAD's failure arm wrote only `isRefreshing =
                            // false`: from Failed the shown error (and its
                            // stale payload) stands entirely untouched,
                            // whatever the new exception's message.
                            is DevicesLoadPhase.Failed -> phase
                            else -> phase
                        },
                    )
                }
        }
    }

    /** Opens the delete-confirm dialog for [device]. */
    fun showDeleteDialog(device: DeviceInfo) = deleteConfirmation.show(device)

    /**
     * Refused while a delete is in flight (host rule; [DevicesState.isDeleting]
     * is the caller-owned fact) — the dialog stays open until the request settles.
     */
    fun dismissDeleteDialog() = deleteConfirmation.dismiss(inFlight = _state.value.isDeleting)

    /**
     * Deletes the pending device. Settle arm: clears on BOTH outcomes — the
     * dialog always closed on delete (the delete Result is and stays
     * unhandled) and the reload is unconditional. [DevicesState.isDeleting]
     * spans the request so a second confirm and a dismiss are refused.
     */
    fun deleteDevice() {
        val device = deleteConfirmation.confirm(inFlight = _state.value.isDeleting) ?: return
        launch {
            _state.value = _state.value.copy(isDeleting = true)
            adminRepository.deleteDevice(device.id)
            _state.value = _state.value.copy(isDeleting = false)
            deleteConfirmation.clear()
            loadDevices()
        }
    }

    fun showEditNameDialog(device: DeviceInfo) {
        _state.value = _state.value.copy(
            showEditNameDialog = true,
            editDeviceId = device.id,
            editCustomName = device.customName ?: "",
        )
    }

    fun dismissEditNameDialog() {
        _state.value = _state.value.copy(showEditNameDialog = false, editCustomName = "")
    }

    fun updateEditCustomName(name: String) {
        _state.value = _state.value.copy(editCustomName = name)
    }

    fun saveDeviceName() {
        launch {
            adminRepository.renameDevice(_state.value.editDeviceId, _state.value.editCustomName.ifBlank { null })
            _state.value = _state.value.copy(showEditNameDialog = false)
            loadDevices()
        }
    }
}

package com.raulshma.jellyplay.feature.livetv.recordings

import androidx.compose.runtime.Immutable
import com.raulshma.jellyplay.core.network.api.LiveTvApiClient
import com.raulshma.jellyplay.core.network.api.MediaInfoApiClient
import com.raulshma.jellyplay.core.data.util.ImageUrlProvider
import com.raulshma.jellyplay.core.model.LiveTvRecording
import com.raulshma.jellyplay.core.ui.message.UiMessage
import com.raulshma.jellyplay.core.ui.viewmodel.ConfirmationHost
import com.raulshma.jellyplay.core.ui.viewmodel.JellyPlayViewModel
import com.raulshma.jellyplay.core.ui.viewmodel.loadInto
import com.raulshma.jellyplay.feature.livetv.components.LiveTvTabPhase
import com.raulshma.jellyplay.feature.livetv.components.asRefreshingOnContent
import com.raulshma.jellyplay.feature.livetv.components.payloadOrNull
import com.raulshma.jellyplay.feature.livetv.generated.resources.Res
import com.raulshma.jellyplay.feature.livetv.generated.resources.livetv_error_delete_recording
import com.raulshma.jellyplay.feature.livetv.generated.resources.livetv_error_load_recordings

/**
 * The Recordings tab's load state as ONE sealed phase ([LiveTvTabPhase]) —
 * the former `recordings/isLoading/error` triple (idle default: Loaded over
 * an empty list, preserved). [isDeleting] is the delete request's in-flight
 * fact, deliberately outside the load phase (it feeds the confirmation
 * host's guard, not the tab ladder).
 */
@Immutable
data class RecordingsUiState(
    val phase: LiveTvTabPhase<List<LiveTvRecording>> = LiveTvTabPhase.Loaded(emptyList()),
    val isDeleting: Boolean = false,
)

/**
 * Recordings tab — mirrors jellyfin-web `livetvrecordings.js`: fetches the
 * latest recordings list. (Recording folders are intentionally omitted —
 * Jellyfin's web client no longer exposes them.)
 */
class RecordingsViewModel(
    private val mediaRepository: LiveTvApiClient,
    /**
     * Recording deletes ride the generic item delete (Jellyfin has no
     * dedicated LiveTv recording-delete route), which MediaInfoApiClient owns.
     */
    private val mediaInfoApiClient: MediaInfoApiClient,
    private val imageUrlProvider: ImageUrlProvider,
) : JellyPlayViewModel() {

    private val _uiState = stateFlow(RecordingsUiState())
    val uiState get() = _uiState.flow

    /**
     * Delete-confirmation host (moved out of [RecordingsUiState]; the
     * machine's writes go through it instead of uiState copies). Settle arm:
     * success-only [ConfirmationHost.clear] where the reload triggers — a
     * failure keeps the dialog open over the error. The in-flight fact is
     * the state's [RecordingsUiState.isDeleting] flag, fed per call, so the
     * confirm gate and the dismiss are both refused while the request runs.
     */
    val deleteConfirmation = ConfirmationHost<LiveTvRecording>()

    init { load() }

    fun load() {
        launch {
            loadInto(
                // Start arm: reload over live content is Refreshing (stale
                // stays visible); over an empty tab it is Loading.
                start = {
                    _uiState.update { state ->
                        state.copy(phase = state.phase.asRefreshingOnContent { it.isEmpty() })
                    }
                },
                fetch = { mediaRepository.getRecordings(limit = LATEST_LIMIT) },
                onSuccess = { recordings ->
                    _uiState.update { s -> s.copy(phase = LiveTvTabPhase.Loaded(recordings)) }
                },
                onFailure = { e ->
                    // The legacy ladder settled unconditionally with
                    // getOrDefault(emptyList()) — a failure still clears the
                    // previous list, it does not preserve it. The Failed arm
                    // carries no payload, which is exactly that clearing.
                    _uiState.update {
                        s -> s.copy(phase = LiveTvTabPhase.Failed(UiMessage.of(e, Res.string.livetv_error_load_recordings)))
                    }
                },
            )
        }
    }

    fun getImageUrl(itemId: String, imageTag: String?): String =
        imageUrlProvider.getImageUrlOrNull(itemId, imageTag)

    // ── Delete / cancel affordance ──────────────────────────────────────────

    /** Opens the confirm dialog for deleting [recording] (and cancelling its series timer if set). */
    fun showDeleteDialog(recording: LiveTvRecording) = deleteConfirmation.show(recording)

    /** Dismiss fold: the host's in-flight guard, fed the site's [RecordingsUiState.isDeleting] flag. */
    fun dismissDeleteDialog() = deleteConfirmation.dismiss(inFlight = _uiState.value.isDeleting)

    /**
     * Deletes the recording pending confirmation. If it has a [LiveTvRecording.seriesTimerId]
     * the series timer is cancelled first so future episodes aren't recorded,
     * then the recorded item itself is deleted.
     *
     * The deferred confirm arm never clears — the settle arm is success-only:
     * explicit [ConfirmationHost.clear] where the reload triggers; failure
     * keeps the dialog open with the error. The gate refuses a second tap
     * while [RecordingsUiState.isDeleting] is raised.
     */
    fun deleteRecording() {
        val recording = deleteConfirmation.confirm(inFlight = _uiState.value.isDeleting) ?: return
        launch {
            _uiState.update { it.copy(isDeleting = true) }
            // Cancel the series timer (best-effort) if one is attached.
            recording.seriesTimerId?.let { mediaRepository.cancelSeriesTimer(it) }
            val result = mediaInfoApiClient.deleteItem(recording.id)
            if (result.isSuccess) {
                // The former arm cleared the error field beside the kept
                // list; on the phase that is Failed -> Loaded(empty) (the
                // Empty rung it rendered), other arms unchanged. The reload
                // below immediately moves it to Loading/Refreshing.
                _uiState.update { state ->
                    state.copy(
                        isDeleting = false,
                        phase = if (state.phase is LiveTvTabPhase.Failed) LiveTvTabPhase.Loaded(emptyList())
                        else state.phase,
                    )
                }
                deleteConfirmation.clear()
                load()
            } else {
                // The former arm set the error field over the kept list:
                // over non-empty content it never rendered, so settle
                // Loaded(stale); over an empty tab, Failed.
                _uiState.update { state ->
                    val stale = state.phase.payloadOrNull
                    state.copy(
                        isDeleting = false,
                        phase = if (!stale.isNullOrEmpty()) LiveTvTabPhase.Loaded(stale)
                        else LiveTvTabPhase.Failed(UiMessage.of(result, Res.string.livetv_error_delete_recording)),
                    )
                }
            }
        }
    }

    private companion object {
        const val LATEST_LIMIT = 24
    }
}

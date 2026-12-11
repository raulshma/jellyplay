package com.raulshma.jellyplay.feature.livetv.series

import androidx.compose.runtime.Immutable
import com.raulshma.jellyplay.core.network.api.LiveTvApiClient
import com.raulshma.jellyplay.core.model.DvrSeriesTimer
import com.raulshma.jellyplay.core.ui.message.UiMessage
import com.raulshma.jellyplay.core.ui.viewmodel.JellyPlayViewModel
import com.raulshma.jellyplay.core.ui.viewmodel.loadInto
import com.raulshma.jellyplay.feature.livetv.components.LiveTvTabPhase
import com.raulshma.jellyplay.feature.livetv.components.RecordActions
import com.raulshma.jellyplay.feature.livetv.components.asRefreshingOnContent
import com.raulshma.jellyplay.feature.livetv.components.RecordOutcome
import com.raulshma.jellyplay.feature.livetv.components.payloadOrNull
import com.raulshma.jellyplay.feature.livetv.generated.resources.Res
import com.raulshma.jellyplay.feature.livetv.generated.resources.livetv_error_cancel_recording
import com.raulshma.jellyplay.feature.livetv.generated.resources.livetv_error_load_series

/**
 * The Series tab's load state as ONE sealed phase ([LiveTvTabPhase]) — the
 * former `seriesTimers/isLoading/error` triple (idle default: Loaded over an
 * empty list, preserved). [selectedTimer] is the orthogonal detail-sheet
 * slot, deliberately outside the load phase.
 */
@Immutable
data class SeriesUiState(
    val phase: LiveTvTabPhase<List<DvrSeriesTimer>> = LiveTvTabPhase.Loaded(emptyList()),
    val selectedTimer: DvrSeriesTimer? = null,
)

/**
 * Series tab — mirrors jellyfin-web `livetvseriestimers.js`: list series
 * timers sorted by name (`getSeriesTimers(sortBy=SortName)`), with a detail/
 * cancel sheet on tap.
 */
class SeriesViewModel(
    private val mediaRepository: LiveTvApiClient,
) : JellyPlayViewModel() {

    private val _uiState = stateFlow(SeriesUiState())
    val uiState get() = _uiState.flow

    /**
     * The shared record choreography ([RecordActions]) for the cancel action;
     * this tab's adaptation closes the detail sheet and reloads on success,
     * and surfaces the raw failure on the tab's phase (sheet kept open).
     */
    private val recordActions = RecordActions(mediaRepository, scope) { outcome ->
        when (outcome) {
            is RecordOutcome.Success -> {
                _uiState.update { it.copy(selectedTimer = null) }
                load()
            }
            is RecordOutcome.Error ->
                // The former arm set the error field over the kept list (the
                // sheet stays open): over non-empty content that error never
                // rendered, so it settles Loaded(stale); over an empty tab it
                // is the Failed arm. selectedTimer is untouched either way.
                _uiState.update { state ->
                    val stale = state.phase.payloadOrNull
                    state.copy(
                        phase = if (!stale.isNullOrEmpty()) LiveTvTabPhase.Loaded(stale)
                        else LiveTvTabPhase.Failed(UiMessage.of(outcome.message, Res.string.livetv_error_cancel_recording)),
                    )
                }
            is RecordOutcome.Requesting, RecordOutcome.Idle -> Unit
        }
    }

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
                fetch = { mediaRepository.getSeriesTimers(sortBy = "SortName") },
                onSuccess = { timers ->
                    _uiState.update { s -> s.copy(phase = LiveTvTabPhase.Loaded(timers)) }
                },
                onFailure = { e ->
                    // Former arm kept the list beside the error — over
                    // non-empty content the error never rendered, so settle
                    // Loaded(stale) silently; over an empty tab, Failed.
                    _uiState.update { state ->
                        val stale = state.phase.payloadOrNull
                        state.copy(
                            phase = if (!stale.isNullOrEmpty()) LiveTvTabPhase.Loaded(stale)
                            else LiveTvTabPhase.Failed(UiMessage.of(e, Res.string.livetv_error_load_series)),
                        )
                    }
                },
            )
        }
    }

    fun showDetail(timer: DvrSeriesTimer) { _uiState.update { it.copy(selectedTimer = timer) } }
    fun dismissDetail() { _uiState.update { it.copy(selectedTimer = null) } }

    fun cancelSeries(timerId: String) {
        recordActions.cancelSeries(timerId)
    }
}

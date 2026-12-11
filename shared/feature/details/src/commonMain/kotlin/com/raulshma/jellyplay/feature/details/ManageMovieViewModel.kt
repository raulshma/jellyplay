package com.raulshma.jellyplay.feature.details

import com.raulshma.jellyplay.core.concurrency.RefreshEpoch
import com.raulshma.jellyplay.core.data.error.UserErrorMessages
import com.raulshma.jellyplay.core.data.repository.ArrAddOperations
import com.raulshma.jellyplay.core.data.repository.DetailFeed
import com.raulshma.jellyplay.core.data.repository.RadarrMovieOperations
import com.raulshma.jellyplay.core.model.arr.ArrMinimumAvailability
import com.raulshma.jellyplay.core.model.arr.ArrServiceKind
import com.raulshma.jellyplay.core.ui.viewmodel.JellyPlayViewModel
import com.raulshma.jellyplay.core.ui.viewmodel.runBusyAction
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import com.raulshma.jellyplay.feature.details.generated.resources.Res
import com.raulshma.jellyplay.feature.details.generated.resources.detail_manage_movie_load_error
import com.raulshma.jellyplay.feature.details.generated.resources.detail_manage_movie_no_tmdb
import com.raulshma.jellyplay.feature.details.generated.resources.detail_manage_movie_not_tracked

/**
 * ViewModel for the "Manage Movie" screen — the Radarr twin of
 * [ManageSeriesViewModel]: loads the movie's tmdb id from Jellyfin, resolves
 * the owning Radarr instance via [RadarrMovieOperations], then renders/edits
 * the tracked movie (monitored, quality profile, minimum availability,
 * search / refresh+scan commands). Quality-profile options come from the
 * owning instance through [ArrAddOperations.serverOptions].
 *
 * Single [ManageMovieUiEvent] funnel + [messages] Channel, mirroring the
 * series twin exactly.
 */
class ManageMovieViewModel internal constructor(
    private val strings: DetailStrings,
    private val detailFeed: DetailFeed,
    private val radarr: RadarrMovieOperations,
    private val arrAddOperations: ArrAddOperations? = null,
) : JellyPlayViewModel() {

    private val _uiState = MutableStateFlow(ManageMovieUiState())
    val uiState: StateFlow<ManageMovieUiState> = _uiState.asStateFlow()

    /** One-shot action feedback — see [ManageSeriesViewModel.messages]. */
    private val messageChannel = Channel<ManageMovieMessage>(Channel.BUFFERED)
    val messages: Flow<ManageMovieMessage> = messageChannel.receiveAsFlow()

    private var tmdbId: Int? = null
    private var loadedItemId: String? = null
    private var loadJob: kotlinx.coroutines.Job? = null

    /**
     * The load/refresh poke's epoch ([RefreshEpoch]): every non-deduped load
     * and every refresh bumps it synchronously, so a slower earlier landing
     * cannot overwrite the newest window (refresh is an untracked launch, so
     * job identity alone cannot stop it).
     */
    private val refreshEpoch = RefreshEpoch()

    /** The single command funnel — routes each intent to its private handler. */
    fun onEvent(event: ManageMovieUiEvent) {
        when (event) {
            is ManageMovieUiEvent.Load -> load(event.itemId)
            is ManageMovieUiEvent.Refresh -> refresh()
            is ManageMovieUiEvent.ToggleMonitored -> setMonitored(event.monitored)
            is ManageMovieUiEvent.SetQualityProfile -> setQualityProfile(event.qualityProfileId)
            is ManageMovieUiEvent.SetMinimumAvailability -> setMinimumAvailability(event.availability)
            is ManageMovieUiEvent.SearchMovie -> searchMovie()
            is ManageMovieUiEvent.RefreshAndScan -> refreshAndScan()
            is ManageMovieUiEvent.ClearError -> _uiState.update { it.copy(error = null) }
        }
    }

    /** Loads the movie detail (for the tmdb id) then the Radarr resolution + profiles. */
    private fun load(itemId: String) {
        // Dedupe a reload for the same item while one is already in flight.
        // The return comes BEFORE the epoch bump: a deduped reload must not
        // stale the in-flight load it deduped against.
        if (loadedItemId == itemId && loadJob?.isActive == true) return
        val epoch = refreshEpoch.bump()
        loadedItemId = itemId
        _uiState.update { ManageMovieUiState(isLoading = true) }
        loadJob = launch {
            val detailResult = detailFeed.getMediaDetail(itemId, force = false)
            val detail = detailResult.getOrNull()
            if (detailResult.isFailure || detail == null) {
                if (refreshEpoch.isCurrent(epoch)) {
                    _uiState.update {
                        it.copy(isLoading = false, error = strings.get(Res.string.detail_manage_movie_load_error))
                    }
                }
                return@launch
            }
            val resolvedTmdb = resolveTmdbId(detail)
            if (resolvedTmdb == null) {
                if (refreshEpoch.isCurrent(epoch)) {
                    _uiState.update {
                        it.copy(isLoading = false, error = strings.get(Res.string.detail_manage_movie_no_tmdb))
                    }
                }
                return@launch
            }
            // Token-guarded: a superseded load must not overwrite the id the
            // newer load (and refresh()) reads.
            if (refreshEpoch.isCurrent(epoch)) tmdbId = resolvedTmdb

            val resolutionResult = radarr.resolveRadarrMovie(resolvedTmdb)
            val resolution = resolutionResult.getOrNull()
            if (resolutionResult.isFailure || resolution == null) {
                if (refreshEpoch.isCurrent(epoch)) {
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            error = strings.get(Res.string.detail_manage_movie_not_tracked),
                        )
                    }
                }
                return@launch
            }

            if (refreshEpoch.isCurrent(epoch)) {
                _uiState.update { it.copy(isLoading = false, movie = resolution) }
            }
            loadProfiles(resolution.serverId, epoch)
        }
    }

    /** Re-resolves the movie (post-command settle reads go through here too). */
    private fun refresh() {
        val tmdb = tmdbId ?: return
        val epoch = refreshEpoch.bump()
        launch {
            radarr.resolveRadarrMovie(tmdb).onSuccess { movie ->
                if (refreshEpoch.isCurrent(epoch)) {
                    _uiState.update { it.copy(movie = movie, error = null, isLoading = false) }
                }
            }
        }
    }

    /** The owning instance's quality profiles for the picker (best-effort). */
    private suspend fun loadProfiles(serverId: String, epoch: Int) {
        val ops = arrAddOperations ?: return
        val profiles = ops.serverOptions(ArrServiceKind.RADARR, serverId)
            .getOrDefault(emptyList())
            .firstOrNull()
            ?.qualityProfiles
            .orEmpty()
        if (refreshEpoch.isCurrent(epoch)) {
            _uiState.update { it.copy(qualityProfiles = profiles) }
        }
    }

    /**
     * The five commands' one busy ladder (the ArrQueueViewModel.runQueueAction
     * shape): raise [busyAction] synchronously before the launch — composed
     * into the caller's [start] write so an optimistic command's pre-launch
     * write stays the single update it was — run [action], settle
     * `busyAction = null` in the SAME write as the caller's success/failure
     * state transform (so the re-read movie landing and the monitored revert
     * stay atomic with the clear), then the caller's success side-effects, or
     * the failure message resolved against [failureFallback]. Nothing is
     * caught: a throwing [action] settles `busyAction = null` in the runner's
     * finally and then rethrows (Result failures ride the arms above).
     */
    private fun <T> runMovieAction(
        busyAction: MovieAction,
        action: suspend () -> Result<T>,
        start: (ManageMovieUiState) -> ManageMovieUiState = { it },
        successState: (ManageMovieUiState, T) -> ManageMovieUiState = { state, _ -> state },
        failureState: (ManageMovieUiState) -> ManageMovieUiState = { it },
        onSuccessSideEffect: () -> Unit = {},
        failureFallback: String,
    ) {
        _uiState.update { start(it).copy(busyAction = busyAction) }
        launch {
            runBusyAction(
                action = action,
                onSuccess = { updated ->
                    _uiState.update { successState(it, updated).copy(busyAction = null) }
                    onSuccessSideEffect()
                },
                onFailure = { e ->
                    _uiState.update { failureState(it).copy(busyAction = null) }
                    messageChannel.trySend(
                        ManageMovieMessage.Text(UserErrorMessages.resolve(e, failureFallback)),
                    )
                },
                settle = { _uiState.update { it.copy(busyAction = null) } },
            )
        }
    }

    private fun setMonitored(monitored: Boolean) {
        val tmdb = tmdbId ?: return
        val previous = _uiState.value.movie ?: return
        // Optimistic update, reverted on failure (the episode-toggle pattern).
        runMovieAction(
            busyAction = MovieAction.UPDATE,
            action = { radarr.updateRadarrMovie(tmdb, monitored = monitored) },
            start = { it.copy(movie = previous.copy(monitored = monitored)) },
            successState = { state, updated -> state.copy(movie = updated) },
            // Field-restore onto the current row; a null current row (load
            // reset since) keeps state as-is rather than resurrecting the
            // captured snapshot over the newer load.
            failureState = { state ->
                state.movie?.let { state.copy(movie = it.copy(monitored = previous.monitored)) } ?: state
            },
            failureFallback = "Couldn't update monitoring.",
        )
    }

    private fun setQualityProfile(qualityProfileId: Int) {
        val tmdb = tmdbId ?: return
        runMovieAction(
            busyAction = MovieAction.UPDATE,
            action = { radarr.updateRadarrMovie(tmdb, qualityProfileId = qualityProfileId) },
            successState = { state, updated -> state.copy(movie = updated) },
            failureFallback = "Couldn't update the quality profile.",
        )
    }

    private fun setMinimumAvailability(availability: ArrMinimumAvailability) {
        val tmdb = tmdbId ?: return
        runMovieAction(
            busyAction = MovieAction.UPDATE,
            action = { radarr.updateRadarrMovie(tmdb, minimumAvailability = availability) },
            successState = { state, updated -> state.copy(movie = updated) },
            failureFallback = "Couldn't update minimum availability.",
        )
    }

    private fun searchMovie() {
        val tmdb = tmdbId ?: return
        runMovieAction(
            busyAction = MovieAction.SEARCH,
            action = { radarr.searchRadarrMovie(tmdb) },
            onSuccessSideEffect = {
                messageChannel.trySend(ManageMovieMessage.Text("Searching for this movie…"))
            },
            failureFallback = "Search failed.",
        )
    }

    private fun refreshAndScan() {
        val tmdb = tmdbId ?: return
        runMovieAction(
            busyAction = MovieAction.REFRESH_AND_SCAN,
            // Refresh + rescan are separate commands; fire both. The refresh
            // Result stays discarded, as before — only the rescan arms settle.
            action = {
                radarr.refreshRadarrMovie(tmdb)
                radarr.rescanRadarrMovie(tmdb)
            },
            onSuccessSideEffect = {
                messageChannel.trySend(ManageMovieMessage.Text("Refreshing & scanning…"))
                refresh()
            },
            failureFallback = "Scan failed.",
        )
    }
}

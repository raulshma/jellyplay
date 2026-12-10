package com.raulshma.jellyplay.feature.details

import com.raulshma.jellyplay.core.concurrency.RefreshEpoch
import com.raulshma.jellyplay.core.data.error.UserErrorMessages
import com.raulshma.jellyplay.core.data.repository.DetailFeed
import com.raulshma.jellyplay.core.data.repository.SonarrSeriesOperations
import com.raulshma.jellyplay.core.model.arr.ArrSeriesEpisode
import com.raulshma.jellyplay.core.ui.viewmodel.JellyPlayViewModel
import com.raulshma.jellyplay.core.ui.viewmodel.runBusyAction
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import com.raulshma.jellyplay.feature.details.generated.resources.Res
import com.raulshma.jellyplay.feature.details.generated.resources.detail_manage_series_load_error
import com.raulshma.jellyplay.feature.details.generated.resources.detail_manage_series_no_tvdb
import com.raulshma.jellyplay.feature.details.generated.resources.detail_manage_series_not_tracked

/**
 * ViewModel for the "Manage Series" screen — a Sonarr-style episode management
 * surface reached from the series detail overflow menu (shown once a Sonarr
 * server is resolved — ADR-0019).
 *
 * Loads the series' tvdb id from Jellyfin, resolves the owning Sonarr server,
 * then fetches every episode grouped by season. All mutations (monitor toggle,
 * delete file, search, refresh/scan) resolve the owning server internally via
 * the [SonarrSeriesOperations] seam (the Manage-Series-exclusive surface - this
 * screen is its one consumer, so it injects only that narrow surface); the
 * screen only ever deals with tvdb ids.
 *
 * State is a single [MutableStateFlow]<[ManageSeriesUiState]> for atomic
 * snapshots (mirrors the DetailUiState single-state model). One-shot feedback
 * rides the [messages] Channel (the details module's [DetailMessage] /
 * StateManagementConventions §2 idiom) — the former `userMessage` parked
 * field + `ClearUserMessage` consume event replayed the snackbar on state
 * restoration and died. Every user
 * intent arrives as a [ManageSeriesUiEvent] through the single [onEvent]
 * funnel (the home feature's `HomeViewModel` precedent) — the per-action
 * handlers are private, so there is no per-screen command method to keep in
 * sync.
 *
 * The screen's aggregate state — the season-map folds, the delete confirm
 * machine, the stats — lives on [ManageSeriesUiState] (ManageSeriesUiState.kt);
 * this class is the thin async caller that owns the uiState writes.
 */
class ManageSeriesViewModel internal constructor(
    private val strings: DetailStrings,
    private val detailFeed: DetailFeed,
    private val sonarr: SonarrSeriesOperations,
) : JellyPlayViewModel() {

    private val _uiState = MutableStateFlow(ManageSeriesUiState())
    val uiState: StateFlow<ManageSeriesUiState> = _uiState.asStateFlow()

    /**
     * One-shot action feedback ([ManageSeriesMessage]) — the buffered
     * never-replayed Channel that replaced the former `userMessage` parked
     * uiState field + `ClearUserMessage` consume event (a StateFlow replays
     * its current value to every new collector, so the parked field re-fired
     * the snackbar on state restoration for an action that happened once).
     * [ManageSeriesScreen] collects this in a single [LaunchedEffect] and
     * shows the same snackbar it always has.
     */
    private val messageChannel = Channel<ManageSeriesMessage>(Channel.BUFFERED)
    val messages: Flow<ManageSeriesMessage> = messageChannel.receiveAsFlow()

    private var tvdbId: Int? = null
    private var loadedSeriesId: String? = null
    private var loadJob: kotlinx.coroutines.Job? = null

    /**
     * The load/refresh poke's epoch ([RefreshEpoch]): every non-deduped load
     * and every refresh bumps it synchronously, so a slower earlier landing
     * cannot overwrite the newest window's episodes/error/loading writes
     * (refresh is an untracked launch, so job identity alone cannot stop it).
     */
    private val refreshEpoch = RefreshEpoch()

    /** The single command funnel — routes each intent to its private handler. */
    fun onEvent(event: ManageSeriesUiEvent) {
        when (event) {
            is ManageSeriesUiEvent.Load -> load(event.seriesId)
            is ManageSeriesUiEvent.Refresh -> refresh()
            is ManageSeriesUiEvent.ToggleEpisodeMonitored -> toggleEpisodeMonitored(event.episode)
            is ManageSeriesUiEvent.SearchEpisode -> searchEpisode(event.episode)
            is ManageSeriesUiEvent.RequestDeleteEpisode -> requestDeleteEpisode(event.episode)
            is ManageSeriesUiEvent.CancelDeleteEpisode -> cancelDeleteEpisode()
            is ManageSeriesUiEvent.ConfirmDeleteEpisode -> confirmDeleteEpisode()
            is ManageSeriesUiEvent.SearchSeason -> searchSeason(event.seasonNumber)
            is ManageSeriesUiEvent.ToggleSeasonMonitor -> toggleSeasonMonitor(event.seasonNumber)
            is ManageSeriesUiEvent.RefreshSeries -> refreshSeries()
            is ManageSeriesUiEvent.RefreshAndScan -> refreshAndScan()
            is ManageSeriesUiEvent.SearchSeries -> searchSeries()
            is ManageSeriesUiEvent.ToggleSeasonExpanded -> toggleSeasonExpanded(event.seasonNumber)
            is ManageSeriesUiEvent.ClearError -> clearError()
        }
    }

    /** Loads the series detail (for the tvdb id) then the Sonarr episodes. */
    private fun load(seriesId: String) {
        // Dedupe a reload for the same series while one is already in flight.
        // The return comes BEFORE the epoch bump: a deduped reload must not
        // stale the in-flight load it deduped against.
        if (loadedSeriesId == seriesId && loadJob?.isActive == true) return
        val epoch = refreshEpoch.bump()
        loadedSeriesId = seriesId
        _uiState.update { ManageSeriesUiState(isLoading = true) }
        loadJob = launch {
            // 1. Resolve the series tvdb id from Jellyfin.
            val detailResult = detailFeed.getMediaDetail(seriesId, force = false)
            val detail = detailResult.getOrNull()
            if (detailResult.isFailure || detail == null) {
                if (refreshEpoch.isCurrent(epoch)) {
                    _uiState.update {
                        it.copy(isLoading = false, error = strings.get(Res.string.detail_manage_series_load_error))
                    }
                }
                return@launch
            }
            val resolvedTvdb = detail.providerIds["tvdb"]?.toIntOrNull()
            if (resolvedTvdb == null) {
                if (refreshEpoch.isCurrent(epoch)) {
                    _uiState.update {
                        it.copy(isLoading = false, error = strings.get(Res.string.detail_manage_series_no_tvdb))
                    }
                }
                return@launch
            }
            // Token-guarded: a superseded load must not overwrite the id the
            // newer load (and refresh()) reads.
            if (refreshEpoch.isCurrent(epoch)) tvdbId = resolvedTvdb

            // 2. Resolve the owning Sonarr server.
            val resolutionResult = sonarr.resolveSonarrSeries(resolvedTvdb)
            val resolution = resolutionResult.getOrNull()
            if (resolutionResult.isFailure || resolution == null) {
                if (refreshEpoch.isCurrent(epoch)) {
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            error = strings.get(Res.string.detail_manage_series_not_tracked),
                        )
                    }
                }
                return@launch
            }

            // 3. Fetch episodes — inside the load job, so the dedupe above
            // covers this leg while it is in flight.
            if (refreshEpoch.isCurrent(epoch)) {
                _uiState.update { it.copy(series = resolution) }
            }
            loadEpisodesInternal(epoch)
        }
    }

    /** Re-fetches episodes from Sonarr and recomputes the season grouping. */
    private fun refresh() {
        val tvdb = tvdbId ?: return
        val epoch = refreshEpoch.bump()
        launch {
            val result = sonarr.getSonarrEpisodes(tvdb)
            result.onSuccess { episodes ->
                if (refreshEpoch.isCurrent(epoch)) {
                    _uiState.update {
                        it.copy(
                            episodesBySeason = groupBySeason(episodes),
                            error = null,
                            isLoading = false,
                        )
                    }
                }
            }.onFailure { e ->
                if (refreshEpoch.isCurrent(epoch)) {
                    _uiState.update { it.copy(error = UserErrorMessages.resolve(e, "Couldn't load episodes from Sonarr.")) }
                }
            }
        }
    }

    private suspend fun loadEpisodesInternal(epoch: Int) {
        val tvdb = tvdbId ?: return
        val result = sonarr.getSonarrEpisodes(tvdb)
        result.onSuccess { episodes ->
            if (refreshEpoch.isCurrent(epoch)) {
                _uiState.update {
                    val bySeason = groupBySeason(episodes)
                    it.copy(
                        episodesBySeason = bySeason,
                        // Auto-expand the season with the fewest missing downloads, falling back
                        // to the first non-specials season, so the most actionable content is visible.
                        expandedSeasons = it.expandedSeasons.ifEmpty { setOf(defaultExpandedSeason(bySeason)) },
                        isLoading = false,
                        error = null,
                    )
                }
            }
        }.onFailure { e ->
            if (refreshEpoch.isCurrent(epoch)) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        error = UserErrorMessages.resolve(e, "Couldn't load episodes from Sonarr."),
                    )
                }
            }
        }
    }

    private fun toggleEpisodeMonitored(episode: ArrSeriesEpisode) {
        val tvdb = tvdbId ?: return
        val newMonitored = !episode.monitored
        // Optimistic update.
        _uiState.update { it.updateEpisode(episode.copy(monitored = newMonitored)) }
        launch {
            sonarr.monitorSonarrEpisodes(tvdb, listOf(episode.id), newMonitored)
                .onSuccess { refresh() }
                .onFailure { e ->
                    // Field-restore on failure: only the monitored flag reverts,
                    // patched onto the current row so any intervening change to
                    // the row survives.
                    _uiState.update { it.restoreEpisodeMonitored(episode.id, episode.monitored) }
                    messageChannel.trySend(
                        ManageSeriesMessage.Text(UserErrorMessages.resolve(e, "Couldn't update monitoring.")),
                    )
                }
        }
    }

    /**
     * The five actionTarget commands' one ladder (the
     * ArrQueueViewModel.runQueueAction shape): raise [target] synchronously
     * before the launch, run [action], clear it on either arm, then send the
     * command's own [successMessage] or the failure resolved against
     * [failureFallback]. The optimistic monitor toggles (no busy slot —
     * revert-on-failure only) and [confirmDeleteEpisode] (its
     * isDeleting/pendingDelete settle after the arms) deliberately stay
     * hand-written. Nothing is caught: a throwing [action] settles
     * `actionTarget = null` in the runner's finally and then rethrows.
     */
    private fun runSeriesAction(
        target: ActionTarget,
        action: suspend () -> Result<Unit>,
        successMessage: String,
        failureFallback: String,
    ) {
        _uiState.update { it.copy(actionTarget = target) }
        launch {
            runBusyAction(
                action = action,
                onSuccess = {
                    _uiState.update { it.copy(actionTarget = null) }
                    messageChannel.trySend(ManageSeriesMessage.Text(successMessage))
                },
                onFailure = { e ->
                    _uiState.update { it.copy(actionTarget = null) }
                    messageChannel.trySend(
                        ManageSeriesMessage.Text(UserErrorMessages.resolve(e, failureFallback)),
                    )
                },
                settle = { _uiState.update { it.copy(actionTarget = null) } },
            )
        }
    }

    private fun searchEpisode(episode: ArrSeriesEpisode) {
        val tvdb = tvdbId ?: return
        runSeriesAction(
            target = ActionTarget.Episode(episode.id),
            action = { sonarr.searchSonarrEpisodes(tvdb, listOf(episode.id)) },
            successMessage = "Searching for ${episode.title}…",
            failureFallback = "Search failed.",
        )
    }

    /** Stages the episode in the [PendingConfirmation] hold write. */
    private fun requestDeleteEpisode(episode: ArrSeriesEpisode) {
        _uiState.update { it.copy(pendingDelete = it.pendingDelete.hold(episode)) }
    }

    /** The dismiss write — refused while a delete is in flight ([ManageSeriesUiState.isDeleting]). */
    private fun cancelDeleteEpisode() {
        _uiState.update { it.copy(pendingDelete = it.pendingDelete.dismiss(it.isDeleting)) }
    }

    private fun confirmDeleteEpisode() {
        val tvdb = tvdbId ?: return
        val state = _uiState.value
        val pending = state.pendingDelete.confirm(inFlight = state.isDeleting) ?: return
        _uiState.update { it.copy(actionTarget = ActionTarget.Episode(pending.id), isDeleting = true) }
        launch {
            sonarr.deleteSonarrEpisodeFile(tvdb, pending.episodeFileId)
                .onSuccess {
                    _uiState.update { it.copy(actionTarget = null) }
                    messageChannel.trySend(ManageSeriesMessage.Text("Deleted ${pending.title}."))
                    refresh()
                }
                .onFailure { e ->
                    _uiState.update { it.copy(actionTarget = null) }
                    messageChannel.trySend(
                        ManageSeriesMessage.Text(UserErrorMessages.resolve(e, "Couldn't delete the file.")),
                    )
                }
            // Settle arm: the flag and the pending confirmation both clear on
            // BOTH outcomes, so a failure leaves nothing stale behind.
            _uiState.update { it.copy(isDeleting = false, pendingDelete = it.pendingDelete.clear()) }
        }
    }

    private fun searchSeason(seasonNumber: Int) {
        val tvdb = tvdbId ?: return
        runSeriesAction(
            target = ActionTarget.Season(seasonNumber),
            action = { sonarr.searchMonitoredSonarrSeason(tvdb, seasonNumber) },
            successMessage = "Searching monitored episodes in season $seasonNumber…",
            failureFallback = "Search failed.",
        )
    }

    private fun toggleSeasonMonitor(seasonNumber: Int) {
        val tvdb = tvdbId ?: return
        val seasonEps = _uiState.value.episodesBySeason[seasonNumber].orEmpty()
        if (seasonEps.isEmpty()) return
        // Monitor all if any unmonitored; unmonitor all if all monitored.
        val targetMonitored = seasonEps.any { !it.monitored }
        // Per-episode snapshot for the failure revert: restoring by id keeps
        // a mixed season mixed (a blanket flip to !targetMonitored would
        // unmonitor episodes that were already monitored).
        val monitoredSnapshot = seasonEps.associate { it.id to it.monitored }
        _uiState.update {
            it.updateSeason(seasonNumber) { ep -> ep.copy(monitored = targetMonitored) }
        }
        launch {
            sonarr.monitorSonarrEpisodes(tvdb, seasonEps.map { it.id }, targetMonitored)
                .onSuccess { refresh() }
                .onFailure { e ->
                    // Revert each episode to its own pre-toggle monitored flag.
                    _uiState.update {
                        it.updateSeason(seasonNumber) { ep ->
                            ep.copy(monitored = monitoredSnapshot[ep.id] ?: ep.monitored)
                        }
                    }
                    messageChannel.trySend(
                        ManageSeriesMessage.Text(UserErrorMessages.resolve(e, "Couldn't update monitoring.")),
                    )
                }
        }
    }

    private fun refreshSeries() {
        val tvdb = tvdbId ?: return
        runSeriesAction(
            target = ActionTarget.Series(SeriesAction.REFRESH),
            action = { sonarr.refreshSonarrSeries(tvdb) },
            successMessage = "Refreshing series metadata…",
            failureFallback = "Refresh failed.",
        )
    }

    private fun refreshAndScan() {
        val tvdb = tvdbId ?: return
        runSeriesAction(
            target = ActionTarget.Series(SeriesAction.REFRESH_AND_SCAN),
            // Sonarr: refresh + rescan are separate commands; fire both. The
            // refresh Result stays discarded, as before — only the rescan arms.
            action = {
                sonarr.refreshSonarrSeries(tvdb)
                sonarr.rescanSonarrSeries(tvdb)
            },
            successMessage = "Refreshing & scanning series…",
            failureFallback = "Scan failed.",
        )
    }

    private fun searchSeries() {
        val tvdb = tvdbId ?: return
        runSeriesAction(
            target = ActionTarget.Series(SeriesAction.SEARCH),
            action = { sonarr.searchSonarrSeries(tvdb) },
            successMessage = "Searching all monitored missing episodes…",
            failureFallback = "Search failed.",
        )
    }

    private fun toggleSeasonExpanded(seasonNumber: Int) {
        _uiState.update { state ->
            val expanded = if (seasonNumber in state.expandedSeasons) {
                state.expandedSeasons - seasonNumber
            } else {
                state.expandedSeasons + seasonNumber
            }
            state.copy(expandedSeasons = expanded)
        }
    }

    private fun clearError() {
        _uiState.update { it.copy(error = null) }
    }

    // ── Helpers ───────────────────────────────────────────────────────────

    private fun groupBySeason(episodes: List<ArrSeriesEpisode>): Map<Int, List<ArrSeriesEpisode>> {
        //  purification: `toSortedMap` is JVM-stdlib. A sorted-entries
        // LinkedHashMap iterates in exactly the seasonComparator() order the
        // SortedMap had, so consumers see an identical sequence.
        return episodes.groupBy { it.seasonNumber }
            .mapValues { (_, eps) -> eps.sortedWith(compareBy({ it.episodeNumber }, { it.absoluteEpisodeNumber })) }
            .entries.sortedWith(compareBy(seasonComparator()) { it.key })
            .associate { it.key to it.value }
    }

    /**
     * Seasons sorted ascending, but with specials (season 0) pushed to the end —
     * mirroring the Sonarr web UI.
     */
    private fun seasonComparator(): Comparator<Int> = Comparator { a, b ->
        when {
            a == 0 && b != 0 -> 1
            b == 0 && a != 0 -> -1
            else -> a.compareTo(b)
        }
    }

    /**
     * Picks the season to auto-expand on first load: the lowest-numbered
     * non-specials season with at least one missing monitored episode, else the
     * lowest non-specials season, else the first season available.
     */
    private fun defaultExpandedSeason(bySeason: Map<Int, List<ArrSeriesEpisode>>): Int {
        val nonSpecials = bySeason.filterKeys { it > 0 }
        val withMissing = nonSpecials.entries.firstOrNull { (_, eps) ->
            eps.any { it.monitored && !it.hasFile }
        }
        return withMissing?.key
            ?: nonSpecials.keys.minOrNull()
            ?: bySeason.keys.minOrNull()
            ?: 1
    }
}

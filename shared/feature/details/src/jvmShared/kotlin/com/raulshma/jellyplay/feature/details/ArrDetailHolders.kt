package com.raulshma.jellyplay.feature.details

import androidx.compose.runtime.Immutable
import com.raulshma.jellyplay.core.data.error.UserErrorMessages
import com.raulshma.jellyplay.core.data.repository.ArrAddOperations
import com.raulshma.jellyplay.core.data.repository.ArrItemReleaseOperations
import com.raulshma.jellyplay.core.data.repository.ArrReleaseCacheUnavailable
import com.raulshma.jellyplay.core.model.arr.ArrAddMovieRequest
import com.raulshma.jellyplay.core.model.arr.ArrAddSeriesRequest
import com.raulshma.jellyplay.core.model.arr.ArrMinimumAvailability
import com.raulshma.jellyplay.core.model.arr.ArrReleaseTarget
import com.raulshma.jellyplay.core.model.arr.ArrServerOptions
import com.raulshma.jellyplay.core.model.arr.ArrSeriesType
import com.raulshma.jellyplay.core.model.arr.ArrServiceKind
import com.raulshma.jellyplay.core.model.arr.ReleaseSearchEvent
import com.raulshma.jellyplay.core.model.arr.ReleaseSearchState
import com.raulshma.jellyplay.core.model.arr.ReleaseSearchStateMachine
import com.raulshma.jellyplay.core.model.arr.ReleaseSort
import com.raulshma.jellyplay.core.model.arr.needsOverride
import com.raulshma.jellyplay.core.ui.viewmodel.runBusyAction
import com.raulshma.jellyplay.feature.details.generated.resources.Res
import com.raulshma.jellyplay.feature.details.generated.resources.detail_arr_add_failed
import com.raulshma.jellyplay.feature.details.generated.resources.detail_arr_added
import com.raulshma.jellyplay.feature.details.generated.resources.detail_arr_grab_cache_expired
import com.raulshma.jellyplay.feature.details.generated.resources.detail_arr_grab_failed
import com.raulshma.jellyplay.feature.details.generated.resources.detail_arr_grab_sent
import com.raulshma.jellyplay.feature.details.generated.resources.detail_arr_no_servers
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * The item-menu release sheet's state: the opened [target] plus
 * the shared [ReleaseSearchState] machine the queue sheet also drives. The
 * screen renders the core:ui sheet from this snapshot while [target] is
 * non-null.
 */
@Immutable
internal data class ItemReleaseSearchUiState(
    val target: ArrReleaseTarget? = null,
    val sheet: ReleaseSearchState = ReleaseSearchState(),
)

/**
 * Drives the item-menu release sheet — the queue sheet's
 * `ReleaseSearchViewModel` twin keyed by [ArrReleaseTarget] instead of a
 * queue row. Open resolves the series tvdb id for episode/season targets
 * (via [resolveSeriesTvdb], the VM's detailFeed read), then runs the
 * media-keyed search + best-effort history badges over
 * [ArrItemReleaseOperations] with the same RESTART single-flight guard and
 * pure-machine transitions as the queue twin. Grab success acks onto the
 * screen's [DetailMessage] bus and closes (the repository already refreshed
 * the hot queue feed).
 */
internal class ItemReleaseSearchHolder(
    private val scope: CoroutineScope,
    private val ops: ArrItemReleaseOperations?,
    private val resolveSeriesTvdb: suspend (seriesId: String) -> Int?,
    private val messages: MutableSharedFlow<DetailMessage>,
    private val strings: DetailStrings,
    /** Fires after a successful grab (the VM refreshes the progress ring). */
    private val onGrabSucceeded: (ArrReleaseTarget) -> Unit = {},
) {
    private val _state = MutableStateFlow(ItemReleaseSearchUiState())

    /** The sheet snapshot the screen renders (target null = closed). */
    val state: StateFlow<ItemReleaseSearchUiState> = _state.asStateFlow()

    private var searchJob: Job? = null

    /** Opens the sheet for [rawTarget], resolving its series tvdb id first when needed. */
    fun open(rawTarget: ArrReleaseTarget) {
        apply(ReleaseSearchEvent.SearchStarted)
        _state.update { it.copy(target = rawTarget) }
        scope.launch {
            val target = resolveTarget(rawTarget)
            _state.update { it.copy(target = target) }
            runSearch(target)
        }
    }

    /** Closes the sheet and drops its state. */
    fun dismiss() {
        _state.value = ItemReleaseSearchUiState()
    }

    /** The cache-miss affordance: re-run the search for the open target. */
    fun searchAgain() {
        val target = _state.value.target ?: return
        apply(ReleaseSearchEvent.SearchStarted)
        runSearch(target)
    }

    fun selectSort(sort: ReleaseSort) = apply(ReleaseSearchEvent.SortSelected(sort))

    fun toggleInfo(guid: String) = apply(ReleaseSearchEvent.InfoToggled(guid))

    fun requestGrab(release: com.raulshma.jellyplay.core.model.arr.ArrRelease) =
        apply(ReleaseSearchEvent.GrabRequested(release))

    fun dismissGrabDialog() = apply(ReleaseSearchEvent.GrabDismissed)

    fun dismissGrabError() = apply(ReleaseSearchEvent.GrabErrorDismissed)

    /** Confirms the pending grab (rejected rows ride the override arm). */
    fun confirmGrab() {
        val target = _state.value.target ?: return
        val release = _state.value.sheet.confirmGrab ?: return
        val operations = ops ?: return
        apply(ReleaseSearchEvent.GrabStarted)
        scope.launch {
            val tmdbId = target.tmdbId
            val tvdbId = target.tvdbId
            val seasonNumber = target.seasonNumber
            val episodeNumber = target.episodeNumber
            val result = when {
                target.kind == ArrServiceKind.RADARR ->
                    if (tmdbId == null) {
                        Result.failure(IllegalStateException("missing tmdb id"))
                    } else {
                        operations.grabReleaseForMovie(tmdbId, release, release.needsOverride)
                    }
                episodeNumber != null && tvdbId != null && seasonNumber != null ->
                    operations.grabReleaseForEpisode(tvdbId, seasonNumber, episodeNumber, release, release.needsOverride)
                tvdbId != null && seasonNumber != null ->
                    operations.grabReleaseForSeason(tvdbId, seasonNumber, release, release.needsOverride)
                else -> Result.failure(IllegalStateException("missing series identity"))
            }
            result.fold(
                onSuccess = {
                    onGrabSucceeded(target)
                    messages.tryEmit(
                        DetailMessage.Text(strings.get(Res.string.detail_arr_grab_sent, release.title)),
                    )
                    apply(ReleaseSearchEvent.GrabSucceeded(release))
                    dismiss()
                },
                onFailure = { e ->
                    // Cache-expired grabs get the actionable copy (search
                    // again first); every other failure resolves through the
                    // shared resolver so a message-less throwable still
                    // banners instead of silently closing the dialog.
                    val message = if (e is ArrReleaseCacheUnavailable) {
                        strings.get(Res.string.detail_arr_grab_cache_expired)
                    } else {
                        UserErrorMessages.resolve(e, strings.get(Res.string.detail_arr_grab_failed))
                    }
                    apply(ReleaseSearchEvent.GrabFailed(message))
                },
            )
        }
    }

    private suspend fun resolveTarget(target: ArrReleaseTarget): ArrReleaseTarget {
        if (target.kind != ArrServiceKind.SONARR || target.tvdbId != null) return target
        val seriesId = target.seriesId ?: return target
        val tvdbId = resolveSeriesTvdb(seriesId) ?: return target
        return target.copy(tvdbId = tvdbId)
    }

    private fun runSearch(target: ArrReleaseTarget) {
        searchJob?.cancel()
        // LAZY + explicit start: the registration-before-body rule the queue
        // twin documents — an eager launch could settle before registering.
        val job = scope.launch(start = CoroutineStart.LAZY) {
            val self = coroutineContext[Job]
            val operations = ops
            if (operations == null) {
                if (searchJob === self) {
                    apply(ReleaseSearchEvent.SearchFailed("arr release seam unwired"))
                }
                return@launch
            }
            coroutineScope {
                val search = async { dispatchSearch(operations, target) }
                val badges = async { dispatchHistory(operations, target).getOrDefault(emptyMap()) }
                search.await().fold(
                    onSuccess = { rows ->
                        if (searchJob === self) {
                            apply(ReleaseSearchEvent.SearchSucceeded(rows, badges.await()))
                        }
                    },
                    onFailure = { e ->
                        if (searchJob === self) {
                            apply(
                                ReleaseSearchEvent.SearchFailed(
                                    message = e.message,
                                    cacheMiss = e is ArrReleaseCacheUnavailable,
                                ),
                            )
                        }
                    },
                )
            }
        }
        searchJob = job
        job.start()
    }

    private suspend fun dispatchSearch(
        operations: ArrItemReleaseOperations,
        target: ArrReleaseTarget,
    ): Result<List<com.raulshma.jellyplay.core.model.arr.ArrRelease>> {
        val tmdbId = target.tmdbId
        val tvdbId = target.tvdbId
        val seasonNumber = target.seasonNumber
        val episodeNumber = target.episodeNumber
        return when {
            target.kind == ArrServiceKind.RADARR ->
                if (tmdbId == null) {
                    Result.failure(IllegalStateException("missing tmdb id"))
                } else {
                    operations.searchReleasesForMovie(tmdbId)
                }
            episodeNumber != null && seasonNumber != null && tvdbId != null ->
                operations.searchReleasesForEpisode(tvdbId, seasonNumber, episodeNumber)
            seasonNumber != null && tvdbId != null ->
                operations.searchReleasesForSeason(tvdbId, seasonNumber)
            else -> Result.failure(IllegalStateException("missing series identity"))
        }
    }

    private suspend fun dispatchHistory(
        operations: ArrItemReleaseOperations,
        target: ArrReleaseTarget,
    ): Result<Map<String, com.raulshma.jellyplay.core.model.arr.ArrReleaseHistoryStatus>> {
        val tmdbId = target.tmdbId
        val tvdbId = target.tvdbId
        return when {
            target.kind == ArrServiceKind.RADARR && tmdbId != null ->
                operations.releaseHistoryStatusesForMovie(tmdbId)
            target.kind == ArrServiceKind.SONARR && tvdbId != null ->
                operations.releaseHistoryStatusesForSeries(tvdbId)
            else -> Result.failure(IllegalStateException("missing identity"))
        }
    }

    private fun apply(event: ReleaseSearchEvent) {
        _state.update { it.copy(sheet = ReleaseSearchStateMachine.reduce(it.sheet, event)) }
    }
}

/** The Add-to-*arr sheet's snapshot: target + per-server options + the pick state. */
@Immutable
internal data class ArrAddUiState(
    val target: ArrReleaseTarget? = null,
    val isLoading: Boolean = false,
    val options: List<ArrServerOptions> = emptyList(),
    val selectedServerId: String? = null,
    val qualityProfileId: Int? = null,
    val rootFolderPath: String? = null,
    val monitored: Boolean = true,
    val seasonFolder: Boolean = true,
    val seriesType: ArrSeriesType = ArrSeriesType.STANDARD,
    val minimumAvailability: ArrMinimumAvailability = ArrMinimumAvailability.RELEASED,
    val searchAfterAdd: Boolean = true,
    val isAdding: Boolean = false,
    val error: String? = null,
) {
    /** The picked server's options (by [selectedServerId]); null when nothing is picked. */
    val selectedOptions: ArrServerOptions?
        get() = options.firstOrNull { it.serverId == selectedServerId }

    /** Whether Confirm can fire: a server, a profile, and a root are all picked. */
    val canConfirm: Boolean
        get() = !isAdding && !isLoading && selectedServerId != null &&
            qualityProfileId != null && rootFolderPath != null
}

/**
 * Drives the Add-to-*arr sheet: opens for a [ArrReleaseTarget]
 * (kind + provider ids + title), loads the target kind's per-server picker
 * vocabulary, owns the picks, and confirms through [ArrAddOperations] —
 * success acks onto the screen's message bus, fires [onAdded] (the VM flips
 * the tracked flag so the menu swaps Add → Manage), and closes.
 */
internal class ArrAddHolder(
    private val scope: CoroutineScope,
    private val ops: ArrAddOperations?,
    private val messages: MutableSharedFlow<DetailMessage>,
    private val strings: DetailStrings,
    private val onAdded: (ArrReleaseTarget) -> Unit,
) {
    private val _state = MutableStateFlow(ArrAddUiState())

    /** The sheet snapshot the screen renders (target null = closed). */
    val state: StateFlow<ArrAddUiState> = _state.asStateFlow()

    /** Opens the sheet for [target] and loads its kind's server options. */
    fun open(target: ArrReleaseTarget) {
        _state.value = ArrAddUiState(target = target, isLoading = true)
        val operations = ops ?: return
        scope.launch {
            runBusyAction(
                action = { operations.serverOptions(target.kind) },
                onSuccess = { options ->
                    val first = options.firstOrNull()
                    _state.update {
                        it.copy(
                            isLoading = false,
                            options = options,
                            selectedServerId = first?.serverId,
                            qualityProfileId = first?.qualityProfiles?.firstOrNull()?.id,
                            rootFolderPath = first?.rootFolders?.firstOrNull()?.path,
                            error = if (options.isEmpty()) strings.get(Res.string.detail_arr_no_servers) else null,
                        )
                    }
                },
                onFailure = { e ->
                    _state.update {
                        it.copy(isLoading = false, error = e.message ?: strings.get(Res.string.detail_arr_add_failed))
                    }
                },
                settle = { _state.update { it.copy(isLoading = false) } },
            )
        }
    }

    /** Closes the sheet and drops its state. */
    fun dismiss() {
        _state.value = ArrAddUiState()
    }

    /** Server pick: resets the profile/root picks to the new server's firsts. */
    fun selectServer(serverId: String) {
        _state.update { current ->
            val options = current.options.firstOrNull { it.serverId == serverId }
            current.copy(
                selectedServerId = serverId,
                qualityProfileId = options?.qualityProfiles?.firstOrNull()?.id,
                rootFolderPath = options?.rootFolders?.firstOrNull()?.path,
            )
        }
    }

    fun selectQualityProfile(id: Int) = _state.update { it.copy(qualityProfileId = id) }

    fun selectRootFolder(path: String) = _state.update { it.copy(rootFolderPath = path) }

    fun setMonitored(value: Boolean) = _state.update { it.copy(monitored = value) }

    fun setSeasonFolder(value: Boolean) = _state.update { it.copy(seasonFolder = value) }

    fun setSeriesType(value: ArrSeriesType) = _state.update { it.copy(seriesType = value) }

    fun setMinimumAvailability(value: ArrMinimumAvailability) =
        _state.update { it.copy(minimumAvailability = value) }

    fun setSearchAfterAdd(value: Boolean) = _state.update { it.copy(searchAfterAdd = value) }

    /** Confirms the add with the current picks (guarded by [ArrAddUiState.canConfirm]). */
    fun confirm() {
        val current = _state.value
        val target = current.target ?: return
        val operations = ops ?: return
        if (!current.canConfirm) return
        val profileId = current.qualityProfileId ?: return
        val rootFolder = current.rootFolderPath ?: return
        _state.update { it.copy(isAdding = true, error = null) }
        scope.launch {
            runBusyAction(
                action = {
                    if (target.kind == ArrServiceKind.RADARR) {
                        val tmdbId = target.tmdbId
                        if (tmdbId == null) {
                            Result.failure(IllegalStateException("missing tmdb id"))
                        } else {
                            operations.addMovie(
                                ArrAddMovieRequest(
                                    tmdbId = tmdbId,
                                    serverId = current.selectedServerId,
                                    qualityProfileId = profileId,
                                    rootFolderPath = rootFolder,
                                    monitored = current.monitored,
                                    minimumAvailability = current.minimumAvailability,
                                    searchForMovie = current.searchAfterAdd,
                                ),
                            )
                        }
                    } else {
                        val tvdbId = target.tvdbId
                        if (tvdbId == null) {
                            Result.failure(IllegalStateException("missing tvdb id"))
                        } else {
                            operations.addSeries(
                                ArrAddSeriesRequest(
                                    tvdbId = tvdbId,
                                    serverId = current.selectedServerId,
                                    qualityProfileId = profileId,
                                    rootFolderPath = rootFolder,
                                    monitored = current.monitored,
                                    seasonFolder = current.seasonFolder,
                                    seriesType = current.seriesType,
                                    searchForMissingEpisodes = current.searchAfterAdd,
                                ),
                            )
                        }
                    }
                },
                onSuccess = {
                    val serviceName = if (target.kind == ArrServiceKind.RADARR) "Radarr" else "Sonarr"
                    messages.tryEmit(
                        DetailMessage.Text(strings.get(Res.string.detail_arr_added, target.title, serviceName)),
                    )
                    onAdded(target)
                    dismiss()
                },
                onFailure = { e ->
                    _state.update {
                        it.copy(
                            isAdding = false,
                            error = e.message ?: strings.get(Res.string.detail_arr_add_failed),
                        )
                    }
                },
                settle = { _state.update { it.copy(isAdding = false) } },
            )
        }
    }
}

package com.raulshma.jellyplay.feature.details

import com.raulshma.jellyplay.core.concurrency.RefreshEpoch
import com.raulshma.jellyplay.core.data.log.Log
import com.raulshma.jellyplay.core.network.api.LibraryApiClient
import com.raulshma.jellyplay.core.data.repository.SeerrRepository
import com.raulshma.jellyplay.core.data.repository.SeerrRequestSupport
import com.raulshma.jellyplay.core.data.seerr.SeerrCollectionRequests
import com.raulshma.jellyplay.core.data.seerr.SeerrCollectionBatchResult
import com.raulshma.jellyplay.core.data.seerr.SeerrQuotaReader
import com.raulshma.jellyplay.core.data.seerr.SeerrRequestDelegate
import com.raulshma.jellyplay.core.model.seerr.CollectionRequestSlot
import com.raulshma.jellyplay.core.data.seerr.SeerrRequestStateHolder
import com.raulshma.jellyplay.core.data.seerr.TmdbCompanionFetches
import com.raulshma.jellyplay.core.data.seerr.TmdbCompanionLanding
import com.raulshma.jellyplay.core.data.seerr.TmdbCompanionLimits
import com.raulshma.jellyplay.core.data.seerr.TmdbCompanionRequest
import com.raulshma.jellyplay.core.data.seerr.TmdbCompanionStateHolder
import com.raulshma.jellyplay.core.model.seerr.SeerrRequestSnapshot
import com.raulshma.jellyplay.core.datastore.SeerrPreferencesStore
import com.raulshma.jellyplay.core.datastore.settings.PreferenceProjections
import com.raulshma.jellyplay.core.model.SeerrDetailPreferences
import com.raulshma.jellyplay.core.model.seerr.SeerrEpisode
import com.raulshma.jellyplay.core.model.seerr.SeerrMediaKind
import com.raulshma.jellyplay.core.model.seerr.SeerrMediaStatus
import com.raulshma.jellyplay.core.model.seerr.SeerrMovieDetails
import com.raulshma.jellyplay.core.model.seerr.SeerrPreferences
import com.raulshma.jellyplay.core.model.seerr.SeerrRatings
import com.raulshma.jellyplay.core.model.seerr.SeerrSearchItem
import com.raulshma.jellyplay.core.model.seerr.isAvailable
import com.raulshma.jellyplay.core.model.seerr.SeerrTvDetails
import com.raulshma.jellyplay.core.model.seerr.pick
import com.raulshma.jellyplay.core.model.seerr.toMediaType
import com.raulshma.jellyplay.core.model.seerr.withPendingRequest
import com.raulshma.jellyplay.core.ui.components.seerr.SeerrRequestDialogHolder
import com.raulshma.jellyplay.core.ui.viewmodel.JellyPlayViewModel
import com.raulshma.jellyplay.core.model.seerr.buildPosterUrl
import com.raulshma.jellyplay.core.model.seerr.buildBackdropUrl
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update

private const val TAG = "SeerrDetailVM"

class SeerrDetailViewModel constructor(
    private val seerrRepository: SeerrRepository,
    private val seerrRequestDelegate: SeerrRequestDelegate,
    private val projections: PreferenceProjections,
    private val seerrPreferencesStore: SeerrPreferencesStore,
    private val libraryApiClient: LibraryApiClient,
    /** The request dialog's quota chip read; null (unwired tests) hides the chip. */
    private val quotaReader: SeerrQuotaReader? = null,
    /** Sonarr's manual-TVDB-match candidates; null leaves the match to manual entry. */
    private val requestSupport: SeerrRequestSupport? = null,
    /** Spoiler Guard pending pre-arms; null (unwired tests) parks the arm entry hidden. */
    private val spoilerGuardRepository: com.raulshma.jellyplay.core.data.repository.SpoilerGuardRepository? = null,
) : JellyPlayViewModel() {

    /** Artwork theme + inline-trailer autoplay, projected centrally off the store slices. */
    val preferences: StateFlow<SeerrDetailPreferences> = projections.seerrDetailPreferences

    val seerrPreferences: StateFlow<SeerrPreferences> = seerrPreferencesStore.preferences

    // Single source of truth for Seerr-detail state. All mutations funnel
    // through [_uiState.update]. Seerr request state (service details, tv
    // seasons, request result) lives in the holder below and is exposed as
    // its single [seerrSnapshot] — it is not part of the atomic content
    // snapshot.
    private val _uiState = MutableStateFlow(SeerrDetailUiState())

    /**
     * The [loadDetails] poke's epoch ([RefreshEpoch]): every load bumps it
     * synchronously at entry, and each of that load's writes — reset,
     * detail/error landings, ratings, Jellyfin-id resolution, companion
     * landings (through the request's isCurrent seam), and the final
     * settle — lands only while its token is current, so a superseded
     * load never overwrites the showing one (the load is an untracked
     * launch; job cancellation alone cannot stop its landings).
     * [loadSeasonEpisodes] only captures this epoch (never bumps), so an
     * episode fetch cannot invalidate its parent detail load, while a
     * new [loadDetails] does invalidate in-flight episode fetches.
     */
    private val detailsEpoch = RefreshEpoch()

    private val seerrRequestState = SeerrRequestStateHolder(
        scope,
        seerrRequestDelegate,
        quotaReader = quotaReader,
        requestSupport = requestSupport,
        preferences = seerrPreferencesStore.preferences,
    )

    /**
     * The TMDB-companion legs (secondary ratings, recommendations, similar) —
     * the choreography shared with [DetailViewModel]'s screen, formerly
     * hand-copied into [loadDetails]: the holder owns the gate expressions,
     * the bounded fan-out, per-leg error tolerance, and take-limits. This
     * screen shows TMDB rows whole and only ever loads behind a connected
     * Seerr, so it passes the gate facts as constants and [TmdbCompanionLimits.NONE];
     * [loadDetails] passes its [detailsEpoch] token through the request's
     * isCurrent seam, so a superseded load's landings drop at the holder
     * instead of publishing (the DetailLoadOrchestrator precedent).
     */
    private val tmdbCompanion = TmdbCompanionStateHolder(
        scope = scope,
        fetches = TmdbCompanionFetches.of(seerrRepository),
    )

    // The dialog half of the request lifecycle: which item the request dialog
    // is open for (frozen at open) plus the open/dismiss choreography. The
    // data half (service details, seasons, result) stays in the holder above,
    // reached through the two constructor seams.
    private val seerrRequestDialog = SeerrRequestDialogHolder(
        prepare = seerrRequestState::prepare,
        clearRequestResult = seerrRequestState::clearRequestResult,
    )

    /**
     * The batch collection request (the movie detail's collection entry) —
     * null when no request-support seam rides the constructor (the
     * direct-construction harnesses); the sheet then never opens.
     */
    private val collectionRequestsHolder = requestSupport?.let { support ->
        SeerrCollectionRequests(scope, support, seerrRequestDelegate)
    }

    /** The collection sheet's slot (Closed = hidden) — the render gate. */
    val collectionSlot: StateFlow<CollectionRequestSlot> =
        collectionRequestsHolder?.slot ?: MutableStateFlow(CollectionRequestSlot.Closed)

    /** How the last batch ended — the result snackbar's read; null once cleared. */
    val collectionResult: StateFlow<SeerrCollectionBatchResult?> =
        collectionRequestsHolder?.result ?: MutableStateFlow(null)

    /** Opens the batch sheet for [collectionId] and reads its member movies. */
    fun openCollectionRequests(collectionId: Int) = collectionRequestsHolder?.open(collectionId) ?: Unit

    fun dismissCollectionRequests() {
        collectionRequestsHolder?.dismiss()
    }

    fun setCollectionPicked(tmdbId: Int, picked: Boolean) {
        collectionRequestsHolder?.setPicked(tmdbId, picked)
    }

    fun setAllCollectionPicked(picked: Boolean) {
        collectionRequestsHolder?.setAllPicked(picked)
    }

    /** Requests the picked members; a spent quota stops the batch only while quota info is on. */
    fun requestPickedCollection() {
        collectionRequestsHolder?.requestPicked(
            stopOnQuotaExceeded = seerrPreferencesStore.preferences.value.showQuotaInfo,
        )
    }

    fun clearCollectionResult() {
        collectionRequestsHolder?.clearResult()
    }

    /** Atomic snapshot of the Seerr-detail screen content state. */
    val uiState: StateFlow<SeerrDetailUiState> = _uiState
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), SeerrDetailUiState())

    // Seerr request lifecycle state (read by the SeerrRequestDialog). The
    // holder's snapshot is the single interface — commands go through the
    // wrappers below.
    val seerrSnapshot: StateFlow<SeerrRequestSnapshot> = seerrRequestState.snapshotIn(scope)

    /** The item the request dialog is open for (null = closed) — the render gate. */
    val seerrDialogItem: StateFlow<SeerrSearchItem?> = seerrRequestDialog.item

    val isSeerrConnected: StateFlow<Boolean> = seerrRepository.preferences
        .map { it.serverUrl.isNotBlank() }
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), false)

    fun loadDetails(tmdbId: Int, mediaType: String) {
        // Mint this poke's token before launching: a load that only runs
        // after a newer load bumped the epoch finds itself stale at every
        // write below, reset included.
        val epoch = detailsEpoch.bump()
        launch {
            // Spoiler Guard mirror refresh: gated pull so the
            // pending-armed fold below reads fresh server state.
            spoilerGuardRepository?.refresh()
            // The kind folds through the model's SeerrMediaKind — one
            // case-insensitive parse (callers may pass "movie", "Movie", "tv",
            // "TV", …); the fetch fork is the model's pick (UNKNOWN rides the
            // tv leg, exactly like the former `if (isMovie) … else …`).
            val kind = SeerrMediaKind.fromWire(mediaType)
            if (detailsEpoch.isCurrent(epoch)) {
                _uiState.update {
                    it.copy(
                        isLoading = true,
                        error = null,
                        ratings = null,
                        movieDetails = null,
                        tvDetails = null,
                        jellyfinItemId = null,
                        recommendations = emptyList(),
                        similar = emptyList(),
                        selectedSeasonNumber = null,
                        episodesBySeason = emptyMap(),
                        isLoadingEpisodes = false,
                    )
                }
            }

            var hasRatings = false

            try {
                kind.pick(
                    movie = {
                        seerrRepository.getMovieDetails(tmdbId).onSuccess { details ->
                            if (detailsEpoch.isCurrent(epoch)) {
                                _uiState.update { it.copy(movieDetails = details) }
                            }
                            val ratings = details.ratings
                            if (ratings?.rt != null || ratings?.imdb != null) {
                                hasRatings = true
                            }
                            updateRatings(ratings, details.voteAverage, isCurrent = { detailsEpoch.isCurrent(epoch) })
                        }.onFailure {
                            if (detailsEpoch.isCurrent(epoch)) {
                                _uiState.update { state -> state.copy(error = it.message) }
                            }
                        }
                    },
                    tv = {
                        seerrRepository.getTvDetails(tmdbId).onSuccess { details ->
                            if (detailsEpoch.isCurrent(epoch)) {
                                _uiState.update { it.copy(tvDetails = details) }
                            }
                            val ratings = details.ratings
                            if (ratings?.rt != null || ratings?.imdb != null) {
                                hasRatings = true
                            }
                            updateRatings(ratings, details.voteAverage, isCurrent = { detailsEpoch.isCurrent(epoch) })
                        }.onFailure {
                            if (detailsEpoch.isCurrent(epoch)) {
                                _uiState.update { state -> state.copy(error = it.message) }
                            }
                        }
                    },
                )

                val type = kind.toMediaType()

                // The ratings/recommendations/similar legs and the Jellyfin item
                // resolution depend only on the primary detail above, so run
                // them concurrently while keeping isLoading up until both settle.
                coroutineScope {
                    val companionDeferred = async {
                        tmdbCompanion.load(
                            TmdbCompanionRequest(
                                tmdbId = tmdbId,
                                mediaType = type,
                                connected = true,
                                recommendationsEnabled = true,
                                hasRatings = hasRatings,
                                loadRatings = true,
                                loadRecommendations = true,
                                limits = TmdbCompanionLimits.NONE,
                                isCurrent = { detailsEpoch.isCurrent(epoch) },
                                onLanding = ::foldCompanionLanding,
                            ),
                        ).join()
                    }
                    val resolveDeferred = async {
                        resolveJellyfinItemId(tmdbId, mediaType, isCurrent = { detailsEpoch.isCurrent(epoch) })
                    }
                    companionDeferred.await()
                    resolveDeferred.await()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Failed to fetch Seerr details: ${e.message}")
            }

            if (detailsEpoch.isCurrent(epoch)) {
                _uiState.update { state ->
                    val repo = spoilerGuardRepository
                    val tvdbId = (state.movieDetails?.externalIds?.tvdbId ?: state.tvDetails?.externalIds?.tvdbId)?.toString()
                    state.copy(
                        isLoading = false,
                        spoilerGuardAvailable = repo != null,
                        spoilerPendingArmed = repo?.snapshot?.value?.isPending(tmdbId.toString(), tvdbId) ?: false,
                    )
                }
            }
        }
    }

    /**
     * Toggles this title's Spoiler Guard pending pre-arm: arms a
     * provider-keyed intent that auto-promotes when the item arrives in
     * Jellyfin; disarms by removing it. No-op without the seam.
     */
    fun toggleSpoilerPending() {
        val repo = spoilerGuardRepository ?: return
        val state = _uiState.value
        val movie = state.movieDetails
        val tv = state.tvDetails
        val tmdbId = (movie?.id ?: tv?.id)?.toString() ?: return
        val tvdbId = (movie?.externalIds?.tvdbId ?: tv?.externalIds?.tvdbId)?.toString()
        val mediaType = if (movie != null) "movie" else "tv"
        launch {
            if (state.spoilerPendingArmed) {
                val snapshot = repo.snapshot.value
                val key = when {
                    snapshot.isPending(tmdbId, null) -> "tmdb:$tmdbId"
                    tvdbId != null && snapshot.isPending(null, tvdbId) -> "tvdb:$tvdbId"
                    else -> null
                }
                if (key != null) repo.removePending(key)
                _uiState.update { it.copy(spoilerPendingArmed = false) }
            } else {
                repo.addPending(mediaType, tmdbId, tvdbId)
                _uiState.update { it.copy(spoilerPendingArmed = true) }
            }
        }
    }

    /** Maps one holder landing onto this screen's ui state. */
    private fun foldCompanionLanding(landing: TmdbCompanionLanding) {
        when (landing) {
            // The holder's land() already guard-checked isCurrent contiguously
            // in the same dispatcher step before onLanding — explicitly current.
            is TmdbCompanionLanding.Ratings -> updateRatings(landing.ratings, null, isCurrent = { true })
            is TmdbCompanionLanding.Recommendations ->
                _uiState.update { it.copy(recommendations = landing.items) }
            is TmdbCompanionLanding.Similar ->
                _uiState.update { it.copy(similar = landing.items) }
            // This screen never requests the videos/reviews legs.
            is TmdbCompanionLanding.Videos, is TmdbCompanionLanding.Reviews -> Unit
        }
    }

    /**
     * Resolves the Jellyfin item id for the loaded Seerr media by querying the
     * library against provider ids (tmdb first, then tvdb/imdb as fallbacks).
     * Only attempts resolution when the item is reported as available on the
     * server. Updates [SeerrDetailUiState.jellyfinItemId] on success.
     */
    private suspend fun resolveJellyfinItemId(
        tmdbId: Int,
        mediaType: String,
        isCurrent: () -> Boolean,
    ) {
        val kind = SeerrMediaKind.fromWire(mediaType)
        val state = _uiState.value
        val movie = state.movieDetails
        val tv = state.tvDetails
        val mediaInfo = movie?.mediaInfo ?: tv?.mediaInfo
        // Availability folds through core/model's SeerrStatusDecisions
        // (partial availability counts as present), not a hand-rolled pair;
        // the status arrives enum-interpreted from the client seam.
        if (!(mediaInfo?.status ?: SeerrMediaStatus.UNKNOWN).isAvailable) return

        // Provider candidates in priority order. tmdb is the primary id Seerr tracks;
        // tvdb/imdb are fallbacks that may be present on the detail's externalIds.
        val candidates = buildList {
            add("tmdb" to tmdbId.toString())
            val externalIds = kind.pick(movie = { movie?.externalIds }, tv = { tv?.externalIds })
            externalIds?.tvdbId?.let { add("tvdb" to it.toString()) }
            externalIds?.imdbId?.let { add("imdb" to it) }
        }

        for ((provider, id) in candidates) {
            val result = libraryApiClient.findItemByProviderId(provider, id).getOrNull()
            if (!result.isNullOrBlank()) {
                if (isCurrent()) {
                    _uiState.update { it.copy(jellyfinItemId = result) }
                }
                return
            }
        }
    }

    private fun updateRatings(
        newRatings: SeerrRatings?,
        tmdbScore: Float?,
        isCurrent: () -> Boolean,
    ) {
        if (!isCurrent()) return
        _uiState.update { state ->
            val current = state.ratings ?: SeerrRatings()
            val merged = newRatings ?: current
            state.copy(
                ratings = merged.copy(
                    rt = merged.rt ?: current.rt,
                    imdb = merged.imdb ?: current.imdb,
                    tmdb = merged.tmdb ?: current.tmdb ?: tmdbScore?.let {
                        com.raulshma.jellyplay.core.model.seerr.SeerrTmdbRating(rating = it)
                    },
                ),
            )
        }
    }

    /**
     * Opens the Seerr request dialog for [item]: the item lands on
     * [seerrDialogItem] frozen at open time, and the open cascade (service
     * details, TV seasons for tv) fires through the dialog holder's
     * `prepare` seam.
     */
    fun openRequestDialog(item: SeerrSearchItem) = seerrRequestDialog.open(item)

    /** Closes the dialog and clears the last request result (holder-owned ordering). */
    fun dismissRequestDialog() = seerrRequestDialog.dismiss()

    fun toggleSeason(tvId: Int, seasonNumber: Int) {
        if (_uiState.value.selectedSeasonNumber == seasonNumber) {
            _uiState.update { it.copy(selectedSeasonNumber = null) }
            return
        }
        _uiState.update { it.copy(selectedSeasonNumber = seasonNumber) }
        if (!_uiState.value.episodesBySeason.containsKey(seasonNumber)) {
            loadSeasonEpisodes(tvId, seasonNumber)
        }
    }

    private fun loadSeasonEpisodes(tvId: Int, seasonNumber: Int) {
        // Capture (never bump) the details epoch: an episode fetch must not
        // invalidate its parent load, but a new loadDetails bump must drop
        // this fetch's landing instead of repopulating the reset map.
        val epoch = detailsEpoch.capture()
        launch {
            if (detailsEpoch.isCurrent(epoch)) {
                _uiState.update { it.copy(isLoadingEpisodes = true) }
            }
            try {
                seerrRepository.getTvSeasonDetails(tvId, seasonNumber).onSuccess { detail ->
                    if (detailsEpoch.isCurrent(epoch)) {
                        _uiState.update {
                            it.copy(episodesBySeason = it.episodesBySeason + (seasonNumber to detail.episodes))
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
            }
            if (detailsEpoch.isCurrent(epoch)) {
                _uiState.update { it.copy(isLoadingEpisodes = false) }
            }
        }
    }

    /**
     * Requests [item] through the holder, which owns the loading/success/
     * error result choreography. The only screen-local concern is the
     * optimistic PENDING flip on the loaded detail, applied via the
     * holder's `onSuccess` hook (the match-on-detail-id rule lives in the
     * model-level [withPendingRequest] helpers).
     */
    fun requestMedia(
        item: SeerrSearchItem,
        seasons: List<Int>? = null,
        serverId: Int? = null,
        profileId: Int? = null,
        rootFolder: String? = null,
        tags: List<Int>? = null,
        tvdbId: Int? = null,
    ) {
        seerrRequestState.requestMedia(
            item = item,
            seasons = seasons,
            serverId = serverId,
            profileId = profileId,
            rootFolder = rootFolder,
            tags = tags,
            tvdbId = tvdbId,
            onSuccess = {
                _uiState.update { state ->
                    state.copy(
                        movieDetails = state.movieDetails?.withPendingRequest(item),
                        tvDetails = state.tvDetails?.withPendingRequest(item),
                    )
                }
            },
        )
    }

    fun getSeerrPosterUrl(path: String?): String? = buildPosterUrl(path)

    fun getSeerrBackdropUrl(path: String?): String? = buildBackdropUrl(path)

    fun prefetchRelatedDetails(tmdbId: Int, mediaType: String, onDone: () -> Unit) =
        seerrRequestState.prefetchDetails(tmdbId, mediaType, onDone)
}

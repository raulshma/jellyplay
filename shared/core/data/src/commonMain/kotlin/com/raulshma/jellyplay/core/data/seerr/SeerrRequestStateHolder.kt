package com.raulshma.jellyplay.core.data.seerr

import com.raulshma.jellyplay.core.data.repository.SeerrRequestSupport
import com.raulshma.jellyplay.core.model.seerr.SeerrMediaRequest
import com.raulshma.jellyplay.core.model.seerr.SeerrPreferences
import com.raulshma.jellyplay.core.model.seerr.SeerrQuota
import com.raulshma.jellyplay.core.model.seerr.SeerrRadarrServiceDetail
import com.raulshma.jellyplay.core.model.seerr.SeerrRequestSnapshot
import com.raulshma.jellyplay.core.model.seerr.SeerrRequestResult
import com.raulshma.jellyplay.core.model.seerr.SeerrSearchItem
import com.raulshma.jellyplay.core.model.seerr.SeerrSeason
import com.raulshma.jellyplay.core.model.seerr.SeerrSonarrServiceDetail
import com.raulshma.jellyplay.core.model.seerr.SeerrTvdbCandidate
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * Deep module for the Seerr request lifecycle: the ONLY state it exposes is
 * the [snapshot] (per-VM `stateIn`'d via [snapshotIn]) plus the commands
 * that drive it. The individual `MutableStateFlow`s are deliberately private
 * — consumers used to hand-sync six mirror fields out of them, which every
 * new holder field forced them to re-write; the snapshot makes that a single
 * fold. Post-request side effects (e.g. the optimistic PENDING flip on the
 * loaded detail) ride the [requestMedia] [onSuccess] hook instead of a
 * consumer re-implementing the loading/success/error choreography.
 */
class SeerrRequestStateHolder(
    private val scope: CoroutineScope,
    private val delegate: SeerrRequestDelegate,
    /**
     * The quota read behind the dialog's quota chip; null disables the chip
     * (the direct-construction test harnesses). Production passes the single.
     */
    private val quotaReader: SeerrQuotaReader? = null,
    /**
     * Sonarr's manual-TVDB-match candidates; null leaves the match to the
     * dialog's manual-entry field alone.
     */
    private val requestSupport: SeerrRequestSupport? = null,
    /**
     * The Seerr preferences the snapshot's quota/single-season gates read;
     * null folds the model defaults (quota info on, single-season off).
     */
    private val preferences: StateFlow<SeerrPreferences>? = null,
) {
    private val _requestResult = MutableStateFlow<SeerrRequestResult?>(null)

    private val _radarrServers = MutableStateFlow<List<SeerrRadarrServiceDetail>>(emptyList())

    private val _sonarrServers = MutableStateFlow<List<SeerrSonarrServiceDetail>>(emptyList())

    private val _isLoadingServices = MutableStateFlow(false)

    private val _tvSeasons = MutableStateFlow<List<SeerrSeason>>(emptyList())

    /** True when the current TV item is anime (TMDB keyword 210024), driving anime request defaults. */
    private val _tvIsAnime = MutableStateFlow(false)

    /**
     * The current account's quota as read by the last [prepare]; null until
     * then (or unreadable). Wrapped so the snapshot combine carries a
     * non-null element (a null quota element miscasts in combineUnsafe).
     */
    private data class QuotaSlot(val quota: SeerrQuota?)

    private val _quota = MutableStateFlow(QuotaSlot(null))

    /** Sonarr's candidates for the current item's manual TVDB match. */
    private val _tvdbCandidates = MutableStateFlow<List<SeerrTvdbCandidate>>(emptyList())

    /** True while the current item is a TV title Seerr could not match to TheTVDB. */
    private val _needsTvdbMatch = MutableStateFlow(false)

    /**
     * Every state flow combined into one [SeerrRequestSnapshot] emission so
     * a consumer folds ONE flow into its ui state. Concurrent emissions
     * (e.g. loading services + seasons firing together when the request
     * dialog opens) coalesce into a single update instead of six
     * back-to-back ones. Cold on purpose: [stateIn]-ing here would pin a
     * never-ending child coroutine onto whatever scope constructed the
     * holder (breaks `runTest` scopes); consumers [snapshotIn] or collect on
     * their own scope. Data-class equality plus [distinctUntilChanged] dedupes
     * combinations that carry no change.
     */
    val snapshot: Flow<SeerrRequestSnapshot> =
        // Nested combines stay at ≤4 flows per combine (the generated 5-flow
        // combineUnsafe is the fragile path) — pinned by the prepare tests.
        combine(
            combine(
                combine(
                    combine(_requestResult, _radarrServers, _sonarrServers) { result, radarr, sonarr ->
                        Triple(result, radarr, sonarr)
                    },
                    _isLoadingServices,
                    _tvSeasons,
                    _tvIsAnime,
                ) { (result, radarr, sonarr), loading, seasons, isAnime ->
                    SeerrRequestSnapshot(
                        requestResult = result,
                        radarrServers = radarr,
                        sonarrServers = sonarr,
                        isLoadingServices = loading,
                        tvSeasons = seasons,
                        tvIsAnime = isAnime,
                    )
                },
                _quota,
            ) { base, quotaSlot -> base.copy(quota = quotaSlot.quota) },
            _tvdbCandidates,
            _needsTvdbMatch,
        ) { base, candidates, needsMatch ->
            base.copy(tvdbCandidates = candidates, needsTvdbMatch = needsMatch)
        }.let { withTvdb ->
            combine(withTvdb, preferences ?: flowOf(SeerrPreferences())) { base, prefs ->
                base.copy(
                    showQuotaInfo = prefs.showQuotaInfo,
                    singleSeasonRequestOnly = prefs.singleSeasonRequestOnly,
                )
            }
        }.distinctUntilChanged()

    /**
     * The snapshot `stateIn`'d onto [scope] — the shape every ViewModel
     * consumer wants (idle 5 s after the last subscriber, empty
     * [SeerrRequestSnapshot] initial value). See [snapshot] for why the
     * holder itself stays cold.
     */
    fun snapshotIn(scope: CoroutineScope): StateFlow<SeerrRequestSnapshot> =
        snapshot.stateIn(scope, SharingStarted.WhileSubscribed(5_000), SeerrRequestSnapshot())

    /**
     * Requests [item] through the delegate and owns the whole result
     * choreography: loading → success/error [SeerrRequestResult] on the
     * snapshot. [tvdbId] pins TheTVDB id Seerr hands Sonarr for a manual TVDB
     * match; null lets Seerr resolve it. [onSuccess] fires after the success
     * result is set, handing the caller the resolved [SeerrMediaRequest] for
     * post-request side effects (e.g. flipping the loaded detail to PENDING);
     * it is NOT invoked on failure.
     */
    fun requestMedia(
        item: SeerrSearchItem,
        seasons: List<Int>? = null,
        serverId: Int? = null,
        profileId: Int? = null,
        rootFolder: String? = null,
        tags: List<Int>? = null,
        tvdbId: Int? = null,
        onSuccess: ((SeerrMediaRequest) -> Unit)? = null,
    ) {
        scope.launch {
            _requestResult.value = SeerrRequestResult(isLoading = true)
            delegate.requestMedia(
                mediaType = item.mediaType,
                tmdbId = item.id,
                seasons = seasons,
                serverId = serverId,
                profileId = profileId,
                rootFolder = rootFolder,
                tags = tags,
                tvdbId = tvdbId,
            ).onSuccess { request ->
                _requestResult.value = SeerrRequestResult(success = true)
                onSuccess?.invoke(request)
            }.onFailure {
                // A spent quota carries the flag so the dialog opens the quota
                // panel instead of a vanishing error toast.
                _requestResult.value = SeerrRequestResult(
                    error = it.message ?: "Request failed",
                    quotaExceeded = it.isSeerrQuotaExceeded(),
                )
            }
        }
    }

    fun clearRequestResult() {
        _requestResult.value = null
    }

    /**
     * Fires the request-open DATA cascade for [item]: service details for
     * the item's media type, plus the season list for TV only
     * (case-insensitive; Seerr reports "tv" lowercase but the casing is
     * not contractual). What core/ui's `SeerrRequestDialogHolder.open`
     * calls through its `prepare` seam — the dialog cell itself (WHICH item
     * the dialog is open for) is presentation state and lives beside the
     * dialog, not here. Screens used to hand-copy this choreography as
     * LaunchedEffect bodies — reachable by no test.
     */
    fun prepare(item: SeerrSearchItem) {
        loadServiceDetails(item.mediaType)
        loadQuota()
        val isTv = item.mediaType.equals("tv", ignoreCase = true)
        if (isTv) {
            loadTvSeasons(item.id)
            loadTvdbMatch(item)
        } else {
            _needsTvdbMatch.value = false
            _tvdbCandidates.value = emptyList()
        }
    }

    /**
     * Reads the viewer's quota for the dialog chip — only while the quota
     * info preference is on and a reader is wired. A failed read leaves the
     * chip hidden rather than failing the dialog.
     */
    private fun loadQuota() {
        val reader = quotaReader ?: return
        if (preferences?.value?.showQuotaInfo == false) return
        scope.launch {
            val userId = delegate.currentUser()?.id ?: delegate.fetchCurrentUser()?.id ?: return@launch
            _quota.value = QuotaSlot(reader.read(userId).getOrNull())
        }
    }

    /**
     * Resolves the manual TVDB match for a TV item Seerr could not match:
     * [SeerrSearchItem.mediaInfo]'s tvdb id is the trigger, and Sonarr's
     * candidates (when a support seam is wired) fill the picker. A failed
     * lookup leaves the manual-entry field as the only way to pin an id.
     */
    private fun loadTvdbMatch(item: SeerrSearchItem) {
        val needsMatch = item.mediaInfo?.tvdbId == null
        _needsTvdbMatch.value = needsMatch
        _tvdbCandidates.value = emptyList()
        if (!needsMatch) return
        val support = requestSupport ?: return
        scope.launch {
            val candidates = support.lookupSonarrByTmdb(item.id).getOrNull().orEmpty()
            if (_needsTvdbMatch.value) _tvdbCandidates.value = candidates
        }
    }

    fun prefetchDetails(tmdbId: Int, mediaType: String, onDone: () -> Unit = {}) {
        scope.launch {
            delegate.prefetchDetails(tmdbId, mediaType)
            onDone()
        }
    }

    fun loadServiceDetails(mediaType: String) {
        scope.launch {
            _isLoadingServices.value = true
            try {
                val result = delegate.fetchServiceDetails(mediaType)
                _radarrServers.value = result.radarrServers
                _sonarrServers.value = result.sonarrServers
            } finally {
                _isLoadingServices.value = false
            }
        }
    }

    fun loadTvSeasons(tmdbId: Int) {
        scope.launch {
            _tvSeasons.value = emptyList()
            _tvIsAnime.value = false
            val tvDetails = delegate.fetchTvDetails(tmdbId)
            _tvSeasons.value = tvDetails
                ?.seasons?.filter { it.seasonNumber > 0 }
                ?: emptyList()
            _tvIsAnime.value = tvDetails?.isAnime == true
        }
    }
}

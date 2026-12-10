package com.raulshma.jellyplay.feature.requests

import androidx.compose.runtime.Immutable
import com.raulshma.jellyplay.core.concurrency.RefreshEpoch
import com.raulshma.jellyplay.core.data.repository.SeerrCategorizedDiscover
import com.raulshma.jellyplay.core.data.repository.SeerrRepository
import com.raulshma.jellyplay.core.datastore.SeerrPreferencesStore
import com.raulshma.jellyplay.core.model.seerr.SEERR_PERSON_CATEGORY
import com.raulshma.jellyplay.core.model.seerr.SeerrCertificationOption
import com.raulshma.jellyplay.core.model.seerr.SeerrDiscoverCategory
import com.raulshma.jellyplay.core.model.seerr.SeerrDiscoverParams
import com.raulshma.jellyplay.core.model.seerr.SeerrKeywordRef
import com.raulshma.jellyplay.core.model.seerr.SeerrLanguageOption
import com.raulshma.jellyplay.core.model.seerr.SeerrMediaKind
import com.raulshma.jellyplay.core.model.seerr.SeerrPersonCredit
import com.raulshma.jellyplay.core.model.seerr.SeerrSavedFilter
import com.raulshma.jellyplay.core.model.seerr.SeerrSearchItem
import com.raulshma.jellyplay.core.model.seerr.SeerrWatchProviderOption
import com.raulshma.jellyplay.core.model.seerr.newSeerrSavedFilterId
import com.raulshma.jellyplay.core.model.seerr.seerrCrewRolesOf
import com.raulshma.jellyplay.core.model.seerr.seerrDiscoverMatched
import com.raulshma.jellyplay.core.model.seerr.seerrPersonCreditsKept
import com.raulshma.jellyplay.core.model.seerr.seerrPersonCreditsSorted
import com.raulshma.jellyplay.core.model.seerr.withSavedFilter
import com.raulshma.jellyplay.core.model.seerr.withoutSavedFilter
import com.raulshma.jellyplay.core.ui.viewmodel.JellyPlayViewModel
import com.raulshma.jellyplay.core.ui.viewmodel.PageAppender
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** Seerr/TMDB discover page size — a shorter raw page means the feed is exhausted. */
private const val DISCOVER_PAGE_SIZE = 20

/** Bound on the auto-chain that skips fully-filtered pages within one load. */
private const val MAX_CHAINED_PAGES = 5

/**
 * Typing-pause window for the keyword typeahead — the same 300 ms window as
 * the tracked-job debounce in settings' DiscoverRowsViewModel, so a burst of
 * keystrokes costs at most one downstream query.
 */
private const val KEYWORD_SEARCH_DEBOUNCE_MS = 300L

private const val FAILED_TO_LOAD = "Failed to load discover feed"

/**
 * Which feed the hub is paging: the three plain legs (kind from the media
 * tab; trending is mixed-kind), a categorized leg (genre/studio/network/
 * keyword at a TMDB id), or a person's credits.
 */
sealed interface SeerrDiscoverFeed {
    data object Trending : SeerrDiscoverFeed
    data object Popular : SeerrDiscoverFeed
    data object Upcoming : SeerrDiscoverFeed
    data class Category(val wire: String, val id: Int) : SeerrDiscoverFeed
    data class Person(val tmdbId: Int) : SeerrDiscoverFeed
}

@Immutable
data class SeerrDiscoverUiState(
    /** The Movies/TV tab ("movie" / "tv"); ignored by Trending and Person. */
    val mediaType: String = "movie",
    val feed: SeerrDiscoverFeed = SeerrDiscoverFeed.Trending,
    /** The preset's display name (genre/studio/network/keyword/person page title). */
    val presetTitle: String = "",
    val params: SeerrDiscoverParams = SeerrDiscoverParams(),
    val items: List<SeerrSearchItem> = emptyList(),
    val isLoading: Boolean = false,
    val isLoadingMore: Boolean = false,
    val endReached: Boolean = false,
    val error: String? = null,
    val savedFilters: List<SeerrSavedFilter> = emptyList(),
    /** Set when a save was refused at the profile cap; the UI names it. */
    val atSavedFilterCap: Boolean = false,
    /** The languages the filter sheet offers (loaded lazily, once). */
    val languageOptions: List<SeerrLanguageOption> = emptyList(),
    /** The certifications for the current tab's country (loaded lazily per kind). */
    val certificationOptions: List<SeerrCertificationOption> = emptyList(),
    /** The watch providers for the current tab's region (loaded lazily per kind). */
    val watchProviderOptions: List<SeerrWatchProviderOption> = emptyList(),
    /** Keyword typeahead results (the sheet's search box owns the query). */
    val keywordResults: List<SeerrKeywordRef> = emptyList(),
    /** Crew roles the loaded person credits offer (Person feed only). */
    val roleOptions: List<String> = emptyList(),
) {
    /** Whether the feed is a preset (category/person) — the feed chips hide then. */
    val isPreset: Boolean get() = feed is SeerrDiscoverFeed.Category || feed is SeerrDiscoverFeed.Person

    /**
     * Whether the media tab is meaningful (not Trending, not Person, not a
     * network — TV-only — and not a genre preset: TMDB genre ids are
     * kind-specific with non-matching names across kinds, so a genre page
     * is single-kind like the reference's).
     */
    val showsMediaTabs: Boolean
        get() = feed != SeerrDiscoverFeed.Trending &&
            feed !is SeerrDiscoverFeed.Person &&
            (feed as? SeerrDiscoverFeed.Category)?.wire != SeerrDiscoverCategory.NETWORK.wire &&
            (feed as? SeerrDiscoverFeed.Category)?.wire != SeerrDiscoverCategory.GENRE.wire
}

/**
 * The standalone Seerr discover hub's paging/filter/saved-profile engine
 *.
 *
 * Wire-expressible params ride the one bundled [SeerrDiscoverParams] into
 * the discover reads; feeds whose routes take no params (upcoming,
 * categorized, person) apply the same bundle client-side over each loaded
 * page ([seerrDiscoverMatched] / [seerrPersonCreditsKept]). A page the
 * client-side pass empties auto-chains to the next (bounded) so a visible
 * grid never stalls on an empty page. Loads are epoch-guarded (the shared
 * [RefreshEpoch]): a read landing after the feed/params/tab moved is
 * discarded whole.
 */
class SeerrDiscoverViewModel(
    private val seerrRepository: SeerrRepository,
    private val discover: SeerrCategorizedDiscover,
    private val seerrPreferencesStore: SeerrPreferencesStore,
) : JellyPlayViewModel() {

    private val _state = MutableStateFlow(SeerrDiscoverUiState())
    val state: StateFlow<SeerrDiscoverUiState> = _state.asStateFlow()

    /** Raw pages consumed for the current load key; reset by every reload. */
    private var nextPage = 1

    /**
     * The reload poke's epoch, on the shared [RefreshEpoch] holder (the
     * ArrQueue/UpcomingCalendar idiom — a hand-rolled counter beside a
     * refresh poke is the defect shape [RefreshEpoch] names). Every
     * [reload] bumps it synchronously first; a load captured against an
     * older epoch is stale and its landing — items, error, and the
     * load-local page-commit — must not touch the newer window.
     */
    private val refreshEpoch = RefreshEpoch()

    /** The tracked keyword typeahead job (debounce + supersession, below). */
    private var keywordSearchJob: Job? = null

    /**
     * The keyword search's own epoch: every [searchKeywords] call (blank
     * ones included) bumps it, so a landing is judged against the newest
     * keystroke epoch even when the read below swallows the tracked job's
     * cancellation into a `Result` — a slow earlier keyword read can never
     * overwrite (or resurrect over a blank clear) newer results.
     */
    private val keywordSearchEpoch = RefreshEpoch()

    /**
     * Tracked filter-option loads — the in-flight guard for
     * [ensureFilterOptions]. A kind joins its loaded set only when a load
     * lands on that kind's tab, so an in-flight re-entry is suppressed by
     * the job, a landed one by the set, and a failed (or tab-left) load is
     * retried on the next sheet open instead of being marked away.
     */
    private var languagesJob: Job? = null
    private var languagesLoaded = false
    private var certificationsJob: Job? = null
    private var certificationsFor: String? = null
    private val certificationsLoadedFor = mutableSetOf<String>()
    private var watchProvidersJob: Job? = null
    private var watchProvidersFor: String? = null
    private val watchProvidersLoadedFor = mutableSetOf<String>()

    /** The configure() key the current state was built from (re-entry no-ops). */
    private var configuredKey: String? = null

    /** Person credits as read (the client-side pass re-filters these in memory). */
    private var personCredits: List<SeerrPersonCredit> = emptyList()

    /** The person id [personCredits] was read for; a params change re-filters in memory, never re-reads. */
    private var personCreditsForId: Int = -1

    init {
        launch {
            seerrPreferencesStore.savedDiscoverFilters.collect { profiles ->
                _state.update { it.copy(savedFilters = profiles) }
            }
        }
    }

    /**
     * Lands the hub on the route's preset (called once per entry; a
     * re-entry with the same preset keeps the showing feed). A plain open
     * (no category) lands on Trending.
     */
    fun configure(mediaType: String, category: String?, categoryId: Int, title: String) {
        val key = "$mediaType|$category|$categoryId|$title"
        if (configuredKey == key) return
        configuredKey = key
        val feed: SeerrDiscoverFeed = when {
            category == null -> SeerrDiscoverFeed.Trending
            category == SEERR_PERSON_CATEGORY -> SeerrDiscoverFeed.Person(categoryId)
            else -> SeerrDiscoverFeed.Category(category, categoryId)
        }
        val tab = if (category == SeerrDiscoverCategory.NETWORK.wire) "tv" else mediaType
        _state.value = SeerrDiscoverUiState(mediaType = tab, feed = feed, presetTitle = title)
        reload()
    }

    /** Media tab switch (hidden where it is meaningless — see [SeerrDiscoverUiState.showsMediaTabs]). */
    fun setMediaType(mediaType: String) {
        val s = _state.value
        if (s.mediaType == mediaType || !s.showsMediaTabs) return
        _state.update { it.copy(mediaType = mediaType) }
        reload()
    }

    /** Feed chip switch (Trending/Popular/Upcoming) — preset feeds never reach here. */
    fun setFeed(feed: SeerrDiscoverFeed) {
        if (_state.value.isPreset || _state.value.feed == feed) return
        _state.update { it.copy(feed = feed) }
        reload()
    }

    /**
     * Applies a new filter bundle (the sheet's Apply) and reloads from page
     * 1. The certification country / watch region stamp here — they are the
     * discover-region pref's values at apply time, never sheet state (a
     * saved profile re-stamps on its own apply).
     */
    fun updateParams(params: SeerrDiscoverParams) {
        val region = seerrPreferencesStore.preferences.value.discoverRegion
        val stamped = params.copy(
            certificationCountry = params.certifications.takeIf { it.isNotEmpty() }?.let { region },
            watchRegion = params.watchProviderIds.takeIf { it.isNotEmpty() }?.let { region },
        )
        if (_state.value.params == stamped) return
        _state.update { it.copy(params = stamped) }
        reload()
    }

    /** Pull-to-refresh / retry: reloads from page 1 under the current key. */
    fun refresh() = reload()

    /**
     * Pages the next raw page into the grid (no-op while loading or
     * exhausted), through the shared [PageAppender] guard — the
     * suppress-or-proceed decision only, as Logs' skip pager adopted it:
     * the returned ordinal is discarded because the page counter here is
     * load-local, committed by [loadPage] only when a load lands current
     * ("current page" is therefore `nextPage - 1`, so the guard's answer
     * is the page the append will fetch first). The Person refusal stays
     * declared VM-side: that feed is one in-memory read and never pages.
     */
    fun loadNextPage() {
        val s = _state.value
        if (s.feed is SeerrDiscoverFeed.Person) return
        PageAppender.nextPageOrNull(
            currentPage = nextPage - 1,
            inFlight = s.isLoading || s.isLoadingMore,
            hasMore = !s.endReached,
        ) ?: return
        loadPage(append = true)
    }

    private fun reload() {
        refreshEpoch.bump()
        nextPage = 1
        _state.update {
            it.copy(items = emptyList(), isLoading = true, isLoadingMore = false, endReached = false, error = null)
        }
        loadPage(append = false)
    }

    private fun loadPage(append: Boolean) {
        val epoch = refreshEpoch.capture()
        val s = _state.value
        launch {
            if (s.feed is SeerrDiscoverFeed.Person) {
                loadPersonFeed(epoch, s, append)
                return@launch
            }
            _state.update { it.copy(isLoading = !append, isLoadingMore = append) }
            var chained = 0
            var kept: List<SeerrSearchItem> = emptyList()
            var failure: Throwable? = null
            var exhausted = false
            // The page counter is load-local and committed only when the load
            // lands current — a stale load queued ahead of this one must not
            // advance (or be skipped by) this load's paging.
            var page = nextPage
            while (true) {
                val result = fetchPage(s, page)
                val raw = result.getOrNull()
                if (raw == null) {
                    failure = result.exceptionOrNull()
                    break
                }
                page++
                kept = raw.keptBy(s)
                if (raw.size < DISCOVER_PAGE_SIZE) {
                    exhausted = true
                    break
                }
                if (kept.isNotEmpty() || chained >= MAX_CHAINED_PAGES) break
                chained++
            }
            if (!refreshEpoch.isCurrent(epoch)) return@launch
            nextPage = page
            // A failed first page is the error screen; a failed append keeps
            // the showing grid and stops paging (no silent retry loop).
            val showError = failure != null && kept.isEmpty() && !append
            _state.update { current ->
                current.copy(
                    isLoading = false,
                    isLoadingMore = false,
                    items = if (append) current.items + kept else kept,
                    endReached = current.endReached || exhausted || (failure != null && append),
                    error = if (showError) (failure?.message ?: FAILED_TO_LOAD) else current.error,
                )
            }
        }
    }

    private suspend fun loadPersonFeed(epoch: Int, s: SeerrDiscoverUiState, append: Boolean) {
        val feed = s.feed as SeerrDiscoverFeed.Person
        if (personCreditsForId != feed.tmdbId && !append) {
            val read = discover.getPersonCredits(feed.tmdbId)
            if (!refreshEpoch.isCurrent(epoch)) return
            read.onSuccess { credits ->
                personCredits = credits
                personCreditsForId = feed.tmdbId
            }
                .onFailure { error ->
                    _state.update {
                        it.copy(isLoading = false, error = error.message ?: FAILED_TO_LOAD)
                    }
                    return
                }
        }
        if (!refreshEpoch.isCurrent(epoch)) return
        val kept = personCredits
            .seerrPersonCreditsKept(s.params)
            .seerrPersonCreditsSorted(s.params.sortBy)
            .map { it.item }
        _state.update {
            it.copy(
                isLoading = false,
                isLoadingMore = false,
                endReached = true,
                items = kept,
                roleOptions = seerrCrewRolesOf(personCredits),
                error = null,
            )
        }
    }

    /** One raw page for the showing feed (Popular rides the bundled params on the wire). */
    private suspend fun fetchPage(s: SeerrDiscoverUiState, page: Int): Result<List<SeerrSearchItem>> =
        when (val feed = s.feed) {
            is SeerrDiscoverFeed.Trending -> seerrRepository.getTrending(page)
            is SeerrDiscoverFeed.Popular -> if (s.mediaType == "tv") {
                seerrRepository.getDiscoverTv(page, s.params)
            } else {
                seerrRepository.getDiscoverMovies(page, s.params)
            }
            is SeerrDiscoverFeed.Upcoming -> discover.getUpcomingDiscover(s.mediaType, page)
            is SeerrDiscoverFeed.Category -> discover.discoverByCategory(
                mediaType = s.mediaType,
                category = categoryOf(feed.wire),
                id = feed.id,
                page = page,
            )
            is SeerrDiscoverFeed.Person -> Result.success(emptyList())
        }

    /**
     * The client-side pass for one raw page: Popular took the wire-expressible
     * params on the wire (only the without-exclusions check remains — the
     * trimmed copy keeps exactly those); Trending's route takes no params,
     * so the whole bundle checks here, as it does for the param-less
     * upcoming/categorized routes.
     */
    private fun List<SeerrSearchItem>.keptBy(s: SeerrDiscoverUiState): List<SeerrSearchItem> =
        when (s.feed) {
            is SeerrDiscoverFeed.Popular -> seerrDiscoverMatched(s.params.copy(
                genreIds = emptyList(),
                yearFrom = null,
                yearTo = null,
                minVoteAverage = 0f,
                maxVoteAverage = 0f,
                minVoteCount = null,
                maxVoteCount = null,
                originalLanguages = emptyList(),
            ))
            else -> seerrDiscoverMatched(s.params)
        }

    // ── filter options ───────────────────────────────────────────────────────

    /**
     * Loads the option lists the sheet offers (once landed, idempotent
     * per kind; failures leave empty lists and retry on the next open).
     * Every launch is a tracked job behind an in-flight check — the same
     * guard shape as RequestsViewModel's `loadInFlight` gate — so a
     * re-entry while a load is in flight (the sheet fires this on every
     * open) never doubles it, while a load for a different kind is never
     * blocked by this kind's in-flight one. The per-kind
     * certification/provider landings keep their tab-match guard: a read
     * answering a kind the tab has since left never lands (nor marks
     * loaded) on the showing kind's lists.
     */
    fun ensureFilterOptions() {
        val kind = _state.value.mediaType
        if (!languagesLoaded && languagesJob?.isActive != true) {
            languagesJob = launch {
                discover.getDiscoverLanguages().onSuccess { options ->
                    languagesLoaded = true
                    _state.update { it.copy(languageOptions = options) }
                }
            }
        }
        val region = seerrPreferencesStore.preferences.value.discoverRegion
        if (kind !in certificationsLoadedFor &&
            !(certificationsFor == kind && certificationsJob?.isActive == true)
        ) {
            certificationsFor = kind
            certificationsJob = launch {
                discover.getCertifications(kind, region).onSuccess { options ->
                    if (_state.value.mediaType == kind) {
                        certificationsLoadedFor += kind
                        _state.update { it.copy(certificationOptions = options) }
                    }
                }
            }
        }
        if (kind !in watchProvidersLoadedFor &&
            !(watchProvidersFor == kind && watchProvidersJob?.isActive == true)
        ) {
            watchProvidersFor = kind
            watchProvidersJob = launch {
                discover.getWatchProviderOptions(kind, region).onSuccess { options ->
                    if (_state.value.mediaType == kind) {
                        watchProvidersLoadedFor += kind
                        _state.update { it.copy(watchProviderOptions = options) }
                    }
                }
            }
        }
    }

    /**
     * Keyword typeahead for the sheet's pickers — the sheet fires this per
     * keystroke, so it rides the tracked-job debounce (settings'
     * DiscoverRowsViewModel shape): each call cancels the previous job and
     * relaunches after the [KEYWORD_SEARCH_DEBOUNCE_MS] typing pause, so a
     * burst costs at most one query, and the [keywordSearchEpoch] bump
     * supersedes any landing already in flight. A blank query cancels the
     * pending search and clears the results immediately.
     */
    fun searchKeywords(query: String) {
        val epoch = keywordSearchEpoch.bump()
        keywordSearchJob?.cancel()
        if (query.isBlank()) {
            keywordSearchJob = null
            _state.update { it.copy(keywordResults = emptyList()) }
            return
        }
        keywordSearchJob = launch {
            delay(KEYWORD_SEARCH_DEBOUNCE_MS)
            discover.searchKeywords(query).onSuccess { results ->
                if (keywordSearchEpoch.isCurrent(epoch)) {
                    _state.update { it.copy(keywordResults = results) }
                }
            }
        }
    }

    // ── saved filters ─────────────────────────────────────────────────────────

    /**
     * Saves the showing bundle under [name]. Refused (flagged via
     * [SeerrDiscoverUiState.atSavedFilterCap]) when the profile list is
     * already at the cap — the store clamps again on write.
     */
    fun saveCurrentFilter(name: String) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        val s = _state.value
        val profile = SeerrSavedFilter(
            id = newSeerrSavedFilterId(),
            name = trimmed,
            mediaType = s.mediaType,
            params = s.params,
        )
        val updated = s.savedFilters.withSavedFilter(profile)
        if (updated == null) {
            _state.update { it.copy(atSavedFilterCap = true) }
            return
        }
        _state.update { it.copy(atSavedFilterCap = false) }
        launch { seerrPreferencesStore.setSavedDiscoverFilters(updated) }
    }

    /** Applies a saved profile: its media tab + full params bundle, on the Popular leg. */
    fun applySavedFilter(filter: SeerrSavedFilter) {
        _state.update {
            it.copy(mediaType = filter.mediaType, params = filter.params, feed = SeerrDiscoverFeed.Popular)
        }
        reload()
    }

    /** Deletes a saved profile by id. */
    fun deleteSavedFilter(id: String) {
        val updated = _state.value.savedFilters.withoutSavedFilter(id)
        launch { seerrPreferencesStore.setSavedDiscoverFilters(updated) }
    }

    /** Clears the cap flag (the save dialog reopens). */
    fun clearSavedFilterCapFlag() {
        _state.update { it.copy(atSavedFilterCap = false) }
    }

    companion object {
        private fun categoryOf(wire: String): SeerrDiscoverCategory =
            SeerrDiscoverCategory.entries.firstOrNull { it.wire == wire }
                ?: SeerrDiscoverCategory.GENRE
    }
}

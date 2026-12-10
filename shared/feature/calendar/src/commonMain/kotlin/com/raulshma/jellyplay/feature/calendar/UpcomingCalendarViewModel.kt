package com.raulshma.jellyplay.feature.calendar

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.State
import androidx.compose.runtime.snapshotFlow
import com.raulshma.jellyplay.core.concurrency.runCatchingRethrowingCancellation
import com.raulshma.jellyplay.core.data.repository.ArrCalendarUnmonitoredRefresher
import com.raulshma.jellyplay.core.data.repository.ArrPluginCatalog
import com.raulshma.jellyplay.core.data.repository.ArrRepository
import com.raulshma.jellyplay.core.data.repository.SeerrRepository
import com.raulshma.jellyplay.core.data.session.SessionIdentityProvider
import com.raulshma.jellyplay.core.datastore.appearance.AppearanceStore
import com.raulshma.jellyplay.core.datastore.library.LibraryStore
import com.raulshma.jellyplay.core.model.CalendarConfig
import com.raulshma.jellyplay.core.model.CalendarFirstDayOfWeek
import com.raulshma.jellyplay.core.model.CalendarPresentationMode
import com.raulshma.jellyplay.core.model.CalendarViewMode
import com.raulshma.jellyplay.core.model.MediaType
import com.raulshma.jellyplay.core.model.arr.ArrCalendarItem
import com.raulshma.jellyplay.core.model.arr.ArrMediaType
import com.raulshma.jellyplay.core.model.arr.ShokoCalendarEpisode
import com.raulshma.jellyplay.core.model.arr.ArrServiceSummary
import com.raulshma.jellyplay.core.model.seerr.SeerrMediaKind
import com.raulshma.jellyplay.core.model.seerr.buildBackdropUrl
import com.raulshma.jellyplay.core.model.seerr.buildPosterUrl
import com.raulshma.jellyplay.core.model.seerr.pick
import com.raulshma.jellyplay.core.network.api.LibraryApiClient
import com.raulshma.jellyplay.core.network.api.MediaInfoApiClient
import com.raulshma.jellyplay.core.ui.viewmodel.IdEnricher
import com.raulshma.jellyplay.core.ui.viewmodel.JellyPlayViewModel
import com.raulshma.jellyplay.core.ui.viewmodel.loadInto
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.YearMonth
import kotlinx.datetime.minus
import kotlinx.datetime.onDay
import kotlinx.datetime.plus
import kotlinx.datetime.todayIn
import kotlinx.datetime.yearMonth
import kotlin.time.Clock

private data class EnrichedCalendarArt(
    val posterUrl: String?,
    val backdropUrl: String?,
)

/**
 * Whole-screen state for the Upcoming Calendar: view mode, presentation style,
 * active dates, combinable OR/AND/NOT filters, preference toggles (first day of
 * week, 12h/24h time, unmonitored items), and per-item flags (watchlist/watched/
 * requested/library access).
 */
@Immutable
data class UpcomingCalendarUiState(
    val items: List<ArrCalendarItem> = emptyList(),
    val visibleMonth: YearMonth = today().yearMonth,
    val selectedDate: LocalDate = today(),
    val filter: CalendarFilter = CalendarFilter.ALL,
    val filterState: CalendarFilterState = CalendarFilterState(),
    val viewMode: CalendarViewMode = CalendarViewMode.MONTH,
    val presentationMode: CalendarPresentationMode = CalendarPresentationMode.LIST,
    val firstDayOfWeek: CalendarFirstDayOfWeek = CalendarFirstDayOfWeek.MONDAY,
    val use24hTime: Boolean = false,
    val includeUnmonitored: Boolean = true,
    val itemFlags: Map<String, CalendarItemFlags> = emptyMap(),
    val isLoading: Boolean = false,
    val error: String? = null,
    val noServers: Boolean = false,
    // Shoko source: master toggle + excluded episode types, and the
    // configured-instance facts the filter row + row links read.
    val showShoko: Boolean = true,
    val shokoExcludedEpisodeTypes: Set<String> = emptySet(),
    val shokoConfigured: Boolean = false,
    /** Bridge Shoko instance base URLs by plugin server id (the "Open in Shoko" link source). */
    val shokoServers: Map<String, String> = emptyMap(),
)

class UpcomingCalendarViewModel(
    private val arrRepository: ArrRepository,
    private val seerrRepository: SeerrRepository,
    private val libraryApiClient: LibraryApiClient? = null,
    private val mediaInfoApiClient: MediaInfoApiClient? = null,
    private val sessionIdentityProvider: SessionIdentityProvider? = null,
    private val libraryStore: LibraryStore? = null,
    private val appearanceStore: AppearanceStore? = null,
    /** The bridge catalog (Shoko servers + episodes); null = the Shoko source never merges. */
    private val arrPluginCatalog: ArrPluginCatalog? = null,
) : JellyPlayViewModel() {

    /** The latest *arr window snapshot (collector-written; merged with Shoko at publish). */
    private var lastArrItems: List<ArrCalendarItem> = emptyList()

    /** The latest raw Shoko episodes for the active window (type-filtered at publish). */
    private var lastShokoEpisodes: List<ShokoCalendarEpisode> = emptyList()

    private val initialConfig: CalendarConfig = libraryStore?.library?.value?.calendarConfig ?: CalendarConfig()
    private val initialUse24h: Boolean =
        initialConfig.timeFormat24h ?: appearanceStore?.appearance?.value?.timeUse24h ?: false

    private val _state = composeState(
        UpcomingCalendarUiState(
            viewMode = initialConfig.viewMode,
            presentationMode = initialConfig.presentationMode,
            firstDayOfWeek = initialConfig.firstDayOfWeek,
            use24hTime = initialUse24h,
            includeUnmonitored = initialConfig.includeUnmonitored,
            showShoko = initialConfig.showShoko,
            shokoExcludedEpisodeTypes = initialConfig.shokoExcludedEpisodeTypes.toSet(),
        ),
    )
    val state: State<UpcomingCalendarUiState> = _state.asState()

    private val _enrichedPosters = MutableStateFlow<Map<Int, String>>(emptyMap())
    val enrichedPosters: StateFlow<Map<Int, String>> = _enrichedPosters.asStateFlow()

    private val _enrichedBackdrops = MutableStateFlow<Map<Int, String>>(emptyMap())
    val enrichedBackdrops: StateFlow<Map<Int, String>> = _enrichedBackdrops.asStateFlow()

    fun enrichedPosterFor(tmdbId: Int): Flow<String?> =
        enrichedPosters.map { it[tmdbId] }.distinctUntilChanged()

    fun enrichedBackdropFor(tmdbId: Int): Flow<String?> =
        enrichedBackdrops.map { it[tmdbId] }.distinctUntilChanged()

    private val posterEnricher = IdEnricher<Pair<Int, SeerrMediaKind>, EnrichedCalendarArt>(
        scope = scope,
        fetch = { (tmdbId, kind) ->
            var posterPath: String? = null
            var backdropPath: String? = null
            kind.pick(
                movie = {
                    val details = seerrRepository.getMovieDetails(tmdbId).getOrNull()
                    posterPath = details?.posterPath
                    backdropPath = details?.backdropPath
                },
                tv = {
                    val details = seerrRepository.getTvDetails(tmdbId).getOrNull()
                    posterPath = details?.posterPath
                    backdropPath = details?.backdropPath
                },
            )
            val poster = posterPath?.let { buildPosterUrl(it) }
            val backdrop = backdropPath?.let { buildBackdropUrl(it) }
            if (poster == null && backdrop == null) null else EnrichedCalendarArt(poster, backdrop)
        },
        merge = { (tmdbId, _), art ->
            if (art.posterUrl != null) {
                _enrichedPosters.update { current ->
                    if (tmdbId in current) current else current + (tmdbId to art.posterUrl)
                }
            }
            if (art.backdropUrl != null) {
                _enrichedBackdrops.update { current ->
                    if (tmdbId in current) current else current + (tmdbId to art.backdropUrl)
                }
            }
        },
    )

    private var monthCollectorJob: Job? = null

    /**
     * Monotonic window generation, bumped by every [startMonthCollector]
     * restart. A refresh (or collector/Shoko fetch) captured against an older
     * epoch is stale: its error/settle/scratch writes must not land in the new
     * window — even when the restart spans the same dates (e.g. the
     * restart-without-window-change of [setShowShoko]), where a window-match
     * check alone would let the stale write through.
     */
    private var refreshEpoch: Int = 0

    private var flagsIndex: CalendarFlagsIndex = CalendarFlagsIndex()

    init {
        startMonthCollector()
        launch {
            snapshotFlow { _state.value.items }
                .distinctUntilChanged()
                .collect { items ->
                    enrichMissing(items)
                    recomputeFlags(items)
                }
        }
        if (libraryStore != null || appearanceStore != null) {
            launch {
                libraryStore?.library
                    ?.map { it.calendarConfig }
                    ?.distinctUntilChanged()
                    ?.collect { config ->
                        val fallback24 = appearanceStore?.appearance?.value?.timeUse24h ?: false
                        val effective24 = config.timeFormat24h ?: fallback24
                        val old = _state.value
                        val needReload = old.viewMode != config.viewMode ||
                            old.includeUnmonitored != config.includeUnmonitored ||
                            old.showShoko != config.showShoko ||
                            (config.viewMode == CalendarViewMode.WEEK && old.firstDayOfWeek != config.firstDayOfWeek)
                        _state.value = old.copy(
                            viewMode = config.viewMode,
                            presentationMode = config.presentationMode,
                            firstDayOfWeek = config.firstDayOfWeek,
                            use24hTime = effective24,
                            includeUnmonitored = config.includeUnmonitored,
                            showShoko = config.showShoko,
                            shokoExcludedEpisodeTypes = config.shokoExcludedEpisodeTypes.toSet(),
                        )
                        if (old.shokoExcludedEpisodeTypes != config.shokoExcludedEpisodeTypes.toSet()) {
                            publishItems()
                        }
                        if (needReload) {
                            startMonthCollector()
                            refresh()
                        }
                    }
            }
        }
        refresh()
        refreshMetadataSignals()
    }

    /** Computes the inclusive fetch bounds matching the active view mode. */
    private fun activeWindow(s: UpcomingCalendarUiState = _state.value): Pair<LocalDate, LocalDate> {
        val monthStart = s.visibleMonth.onDay(1)
        val monthEnd = s.visibleMonth.lastDay
        return when (s.viewMode) {
            CalendarViewMode.MONTH, CalendarViewMode.DAY -> monthStart to monthEnd
            CalendarViewMode.WEEK -> {
                val (ws, we) = weekWindow(s.selectedDate, s.firstDayOfWeek)
                minOf(ws, monthStart) to maxOf(we, monthEnd)
            }
            CalendarViewMode.AGENDA -> agendaWindow(s.selectedDate)
        }
    }

    private fun startMonthCollector() {
        refreshEpoch++
        monthCollectorJob?.cancel()
        lastArrItems = emptyList()
        lastShokoEpisodes = emptyList()
        val epoch = refreshEpoch
        monthCollectorJob = launch {
            val month = _state.value.visibleMonth
            val (from, to) = activeWindow(_state.value)
            // Shoko window fetch runs alongside the *arr collector:
            // both sides publish through publishItems(), which re-checks the
            // window-still-matches guard before writing state. The epoch
            // check additionally keeps a stale fetch's scratch writes
            // (lastArrItems / lastShokoEpisodes) out of the new window's
            // merge base — publishItems() drops the publish, but the
            // scratch would otherwise contaminate the next publish.
            launch { fetchShokoWindow(from, to, month, epoch) }
            arrRepository.calendar(from, to).collect { items ->
                if (epoch == refreshEpoch) {
                    lastArrItems = items
                    publishItems(from, to, month)
                }
            }
        }
    }

    /** The merged publish: latest *arr window + type-filtered Shoko rows, deduped by rowKey. */
    private fun publishItems(from: LocalDate? = null, to: LocalDate? = null, month: YearMonth? = null) {
        val cur = _state.value
        val stillMatches = when (cur.viewMode) {
            CalendarViewMode.AGENDA -> from == null || activeWindow(cur) == (from to to)
            else -> month == null || cur.visibleMonth == month
        }
        if (!stillMatches) return
        val shokoMapped = if (cur.showShoko) {
            lastShokoEpisodes
                .filter { it.episodeType !in cur.shokoExcludedEpisodeTypes }
                .map { it.toCalendarItem() }
        } else {
            emptyList()
        }
        val merged = (lastArrItems + shokoMapped).distinctBy { it.rowKey() }
        _state.value = cur.copy(items = merged, error = null)
    }

    /**
     * Fetches the Shoko source for one window: server list +
     * per-instance episodes, failures degrade that instance to no rows. The
     * type filter applies at publish, so toggling a type chip never refetches.
     */
    private suspend fun fetchShokoWindow(from: LocalDate, to: LocalDate, month: YearMonth, epoch: Int) {
        val catalog = arrPluginCatalog ?: return
        val servers = catalog.shokoServers().getOrDefault(emptyList())
        // A fetch captured against a superseded epoch must not write the
        // server facts or the episode scratch into the new window.
        if (epoch != refreshEpoch) return
        _state.value = _state.value.copy(
            shokoConfigured = servers.isNotEmpty(),
            shokoServers = servers.associate { it.pluginServerId to it.baseUrl },
        )
        if (!_state.value.showShoko || servers.isEmpty()) {
            if (epoch != refreshEpoch) return
            lastShokoEpisodes = emptyList()
            publishItems(from, to, month)
            return
        }
        val episodes = servers.flatMap { server ->
            catalog.shokoEpisodes(server.pluginServerId, from, to).getOrDefault(emptyList())
        }
        if (epoch != refreshEpoch) return
        lastShokoEpisodes = episodes
        publishItems(from, to, month)
    }

    /** The Shoko row's calendar projection (synthetic negative episode ids keep rowKeys collision-free). */
    private fun ShokoCalendarEpisode.toCalendarItem(): ArrCalendarItem {
        val coordinates = listOfNotNull(
            seasonNumber?.let { "S$it" },
            episodeNumber?.let { "E$it" },
        ).joinToString("")
        return ArrCalendarItem(
            tmdbId = null,
            tvdbId = null,
            episodeId = -(episodeId + 1) - (pluginServerId.hashCode().mod(100_000) * 100_000),
            title = seriesTitle?.takeIf { it.isNotBlank() } ?: episodeTitle ?: coordinates,
            mediaType = ArrMediaType.SERIES,
            airDateUtc = airDateUtc,
            hasFile = false,
            monitored = true,
            seasonNumber = seasonNumber,
            episodeNumber = episodeNumber,
            episodeTitle = episodeTitle,
            shokoServerId = pluginServerId,
            shokoSeriesId = seriesId,
        )
    }

    /** The "Open in Shoko" web URL for a Shoko row, or null for *arr rows / unknown instances. */
    fun shokoWebUrlFor(item: ArrCalendarItem): String? {
        val serverId = item.shokoServerId ?: return null
        val base = _state.value.shokoServers[serverId]?.trimEnd('/') ?: return null
        val seriesId = item.shokoSeriesId
        return if (seriesId != null) "$base/#/series/$seriesId" else base
    }

    private fun enrichMissing(items: List<ArrCalendarItem>) {
        val already = _enrichedPosters.value
        val toEnrich = items
            .mapNotNull { item -> item.tmdbId?.let { it to item.mediaType.toSeerrKind() } }
            .filter { (tmdbId, _) -> tmdbId !in already }
        if (toEnrich.isEmpty()) return
        posterEnricher.enrich(toEnrich)
    }

    private fun recomputeFlags(items: List<ArrCalendarItem>) {
        if (items.isEmpty()) {
            _state.value = _state.value.copy(itemFlags = emptyMap())
            return
        }
        val map = items.associate { it.rowKey() to flagsIndex.resolve(it) }
        _state.value = _state.value.copy(itemFlags = map)
    }

    private fun refreshMetadataSignals() {
        if (mediaInfoApiClient == null && libraryApiClient == null && sessionIdentityProvider == null) return
        launch {
            val watchlistTmdb = mutableSetOf<Int>()
            val watchlistTvdb = mutableSetOf<Int>()
            val watchlistTitles = mutableSetOf<String>()
            val watchedTmdb = mutableSetOf<Int>()
            val watchedTvdb = mutableSetOf<Int>()
            val watchedTitles = mutableSetOf<String>()
            val inLibTmdb = mutableSetOf<Int>()
            val inLibTvdb = mutableSetOf<Int>()
            val inLibTitles = mutableSetOf<String>()
            val requestedTmdb = mutableSetOf<Int>()
            val requestedTvdb = mutableSetOf<Int>()

            val userId = runCatchingRethrowingCancellation {
                sessionIdentityProvider?.currentIdentity()?.userId
            }.getOrNull()

            if (!userId.isNullOrBlank() && mediaInfoApiClient != null) {
                runCatchingRethrowingCancellation {
                    mediaInfoApiClient.getItemsWithUserData(
                        userId = userId,
                        includeItemTypes = listOf("Movie", "Series"),
                        limit = 500,
                    ).getOrNull()?.second.orEmpty()
                }.getOrNull()?.forEach { item ->
                    val tmdb = item.providerIds?.get("tmdb")?.toIntOrNull()
                    val tvdb = item.providerIds?.get("tvdb")?.toIntOrNull()
                    val titleKey = CalendarFlagsIndex.mediaTitleMatchKey(item.mediaType, item.name)
                    if (tmdb != null) inLibTmdb += tmdb
                    if (tvdb != null) inLibTvdb += tvdb
                    if (titleKey != null) inLibTitles += titleKey
                    if (item.isFavorite) {
                        if (tmdb != null) watchlistTmdb += tmdb
                        if (tvdb != null) watchlistTvdb += tvdb
                        if (titleKey != null) watchlistTitles += titleKey
                    }
                    if (item.isPlayed) {
                        if (tmdb != null) watchedTmdb += tmdb
                        if (tvdb != null) watchedTvdb += tvdb
                        if (titleKey != null) watchedTitles += titleKey
                    }
                }
            }

            if (libraryApiClient != null) {
                runCatchingRethrowingCancellation {
                    libraryApiClient.getFavorites(
                        mediaTypes = listOf(MediaType.MOVIE, MediaType.SERIES),
                        limit = 200,
                    ).getOrNull()?.items.orEmpty()
                }.getOrNull()?.forEach { item ->
                    val tmdb = item.providerIds?.get("tmdb")?.toIntOrNull()
                    val tvdb = item.providerIds?.get("tvdb")?.toIntOrNull()
                    val titleKey = CalendarFlagsIndex.mediaTitleMatchKey(item.mediaType, item.name)
                    if (tmdb != null) {
                        watchlistTmdb += tmdb
                        inLibTmdb += tmdb
                    }
                    if (tvdb != null) {
                        watchlistTvdb += tvdb
                        inLibTvdb += tvdb
                    }
                    if (titleKey != null) {
                        watchlistTitles += titleKey
                        inLibTitles += titleKey
                    }
                }
            }

            runCatchingRethrowingCancellation {
                if (seerrRepository.preferences.value.serverUrl.isNotBlank()) {
                    seerrRepository.getRequests(take = 100, skip = 0, filter = "all").getOrNull()?.items.orEmpty()
                } else {
                    emptyList()
                }
            }.getOrNull()?.forEach { req ->
                if (req.media.tmdbId > 0) requestedTmdb += req.media.tmdbId
                req.media.tvdbId?.let { if (it > 0) requestedTvdb += it }
            }

            flagsIndex = CalendarFlagsIndex(
                watchlistTmdbIds = watchlistTmdb,
                watchlistTvdbIds = watchlistTvdb,
                watchlistTitleKeys = watchlistTitles,
                watchedTmdbIds = watchedTmdb,
                watchedTvdbIds = watchedTvdb,
                watchedTitleKeys = watchedTitles,
                inLibraryTmdbIds = inLibTmdb,
                inLibraryTvdbIds = inLibTvdb,
                inLibraryTitleKeys = inLibTitles,
                requestedTmdbIds = requestedTmdb,
                requestedTvdbIds = requestedTvdb,
            )
            recomputeFlags(_state.value.items)
        }
    }

    private fun ArrMediaType.toSeerrKind(): SeerrMediaKind = when (this) {
        ArrMediaType.MOVIE -> SeerrMediaKind.MOVIE
        ArrMediaType.SERIES -> SeerrMediaKind.TV
    }

    /** Re-fetches the calendar for the active window. Never throws. */
    fun refresh() {
        // Capture the fetch identity synchronously, before launching: the
        // coroutine may run after a month/window change, and it must fetch
        // (and be judged against) the window it was issued for, not
        // whatever window is active when it happens to run.
        val epoch = refreshEpoch
        val capturedWindow = activeWindow()
        val capturedIncludeUnmonitored = _state.value.includeUnmonitored
        // The epoch is the stale-write guard: a collector restart bumps it
        // even when the new window spans the same dates, so a window-match
        // check alone would let a superseded refresh land in the new window.
        // The captured window/flag ride along so a refresh-only toggle (the
        // [setIncludeUnmonitored] arm, which restarts no collector) also
        // supersedes the refresh it replaces.
        fun isCurrent(): Boolean =
            epoch == refreshEpoch &&
                capturedWindow == activeWindow() &&
                capturedIncludeUnmonitored == _state.value.includeUnmonitored
        launch {
            loadInto(
                start = {
                    if (isCurrent()) {
                        _state.value = _state.value.copy(isLoading = true, error = null)
                    }
                },
                fetch = {
                    val refresher = arrRepository
                    if (refresher is ArrCalendarUnmonitoredRefresher) {
                        refresher.refreshCalendar(
                            capturedWindow.first,
                            capturedWindow.second,
                            capturedIncludeUnmonitored,
                        )
                    } else {
                        arrRepository.refreshCalendar(capturedWindow.first, capturedWindow.second)
                    }
                },
                onSuccess = { },
                onFailure = { if (isCurrent()) _state.value = _state.value.copy(error = it.message) },
            )
            val summary = arrRepository.resolveServers().getOrDefault(ArrServiceSummary())
            // A Shoko-only setup (bridge-configured, no direct *arr) still has a source.
            val shokoConfigured = _state.value.shokoConfigured ||
                (arrPluginCatalog?.shokoServers()?.getOrDefault(emptyList())?.isNotEmpty() == true)
            if (isCurrent()) {
                _state.value = _state.value.copy(
                    isLoading = false,
                    noServers = summary.isEmpty && !shokoConfigured,
                    shokoConfigured = shokoConfigured,
                )
            }
        }
    }

    /** Shifts the visible month by [delta] months (preserves month-nav behavior). */
    fun changeMonth(delta: Int) {
        val newMonth = _state.value.visibleMonth.plus(delta, DateTimeUnit.MONTH)
        if (newMonth == _state.value.visibleMonth) return
        val newSelected = if (_state.value.selectedDate.yearMonth == newMonth) {
            _state.value.selectedDate
        } else {
            newMonth.onDay(1)
        }
        _state.value = _state.value.copy(
            visibleMonth = newMonth,
            selectedDate = newSelected,
            items = emptyList(),
            error = null,
        )
        startMonthCollector()
        refresh()
    }

    /** Shifts the active Day / Week / Month / Agenda window cleanly by [delta] steps. */
    fun shiftPeriod(delta: Int) {
        when (_state.value.viewMode) {
            CalendarViewMode.DAY -> selectDate(
                if (delta >= 0) {
                    _state.value.selectedDate.plus(delta, DateTimeUnit.DAY)
                } else {
                    _state.value.selectedDate.minus(DatePeriod(days = -delta))
                },
            )
            CalendarViewMode.WEEK -> selectDate(
                if (delta >= 0) {
                    _state.value.selectedDate.plus(delta * 7, DateTimeUnit.DAY)
                } else {
                    _state.value.selectedDate.minus(DatePeriod(days = -delta * 7))
                },
            )
            CalendarViewMode.AGENDA -> {
                val nextDate = if (delta >= 0) {
                    _state.value.selectedDate.plus(delta * 30, DateTimeUnit.DAY)
                } else {
                    _state.value.selectedDate.minus(DatePeriod(days = -delta * 30))
                }
                _state.value = _state.value.copy(
                    selectedDate = nextDate,
                    visibleMonth = nextDate.yearMonth,
                    items = emptyList(),
                    error = null,
                )
                startMonthCollector()
                refresh()
            }
            CalendarViewMode.MONTH -> changeMonth(delta)
        }
    }

    /** Selects a specific [date], swapping the month window if crossing a boundary. */
    fun selectDate(date: LocalDate) {
        val old = _state.value
        val oldWindow = activeWindow(old)
        val newMonth = date.yearMonth
        val updated = old.copy(selectedDate = date, visibleMonth = newMonth)
        val newWindow = activeWindow(updated)
        if (oldWindow != newWindow) {
            _state.value = updated.copy(items = emptyList(), error = null)
            startMonthCollector()
            refresh()
        } else {
            _state.value = updated
        }
    }

    /** Jumps back to today cleanly. */
    fun goToToday() {
        val now = today()
        val nowMonth = now.yearMonth
        val old = _state.value
        if (old.visibleMonth == nowMonth && old.selectedDate == now && old.viewMode != CalendarViewMode.AGENDA) return
        if (old.visibleMonth == nowMonth && old.viewMode == CalendarViewMode.MONTH) return
        val oldWindow = activeWindow(old)
        val updated = old.copy(visibleMonth = nowMonth, selectedDate = now)
        val newWindow = activeWindow(updated)
        if (oldWindow != newWindow || old.visibleMonth != nowMonth) {
            _state.value = updated.copy(items = emptyList(), error = null)
            startMonthCollector()
            refresh()
        } else {
            _state.value = updated
        }
    }

    /** Jumps to [date] from the picker; returns true if the month window changed. */
    fun goToDate(date: LocalDate): Boolean {
        val target = date.yearMonth
        val monthChanged = _state.value.visibleMonth != target
        selectDate(date)
        return monthChanged
    }

    /** Pure client-side filter switch; no network. */
    fun setFilter(filter: CalendarFilter) {
        _state.value = _state.value.copy(filter = filter)
    }

    fun cycleFilterTag(tag: CalendarFilterTag) {
        _state.value = _state.value.copy(filterState = _state.value.filterState.cycled(tag))
    }

    fun toggleFilterMatchMode() {
        val next = _state.value.filterState.matchMode.toggle()
        _state.value = _state.value.copy(
            filterState = _state.value.filterState.copy(matchMode = next),
        )
    }

    fun clearAdvancedFilters() {
        _state.value = _state.value.copy(filterState = _state.value.filterState.cleared())
    }

    fun setViewMode(mode: CalendarViewMode) {
        val old = _state.value
        if (old.viewMode == mode) return
        val oldWindow = activeWindow(old)
        val updated = old.copy(viewMode = mode)
        val newWindow = activeWindow(updated)
        _state.value = if (oldWindow != newWindow) updated.copy(items = emptyList(), error = null) else updated
        persistConfig { it.copy(viewMode = mode) }
        if (oldWindow != newWindow) {
            startMonthCollector()
            refresh()
        }
    }

    fun setPresentationMode(mode: CalendarPresentationMode) {
        _state.value = _state.value.copy(presentationMode = mode)
        persistConfig { it.copy(presentationMode = mode) }
    }

    fun setFirstDayOfWeek(firstDay: CalendarFirstDayOfWeek) {
        val old = _state.value
        if (old.firstDayOfWeek == firstDay) return
        val oldWindow = activeWindow(old)
        val updated = old.copy(firstDayOfWeek = firstDay)
        val newWindow = activeWindow(updated)
        _state.value = updated
        persistConfig { it.copy(firstDayOfWeek = firstDay) }
        if (oldWindow != newWindow) {
            startMonthCollector()
            refresh()
        }
    }

    fun setUse24hTime(use24h: Boolean) {
        _state.value = _state.value.copy(use24hTime = use24h)
        persistConfig { it.copy(timeFormat24h = use24h) }
    }

    fun setIncludeUnmonitored(include: Boolean) {
        if (_state.value.includeUnmonitored == include) return
        _state.value = _state.value.copy(includeUnmonitored = include)
        persistConfig { it.copy(includeUnmonitored = include) }
        refresh()
    }

    /** Shoko source master toggle: turning on re-runs the window fetch via the collector restart. */
    fun setShowShoko(show: Boolean) {
        if (_state.value.showShoko == show) return
        _state.value = _state.value.copy(showShoko = show)
        persistConfig { it.copy(showShoko = show) }
        startMonthCollector()
        refresh()
    }

    /** Toggles one Shoko episode type's exclusion (instant re-filter at publish, no refetch). */
    fun toggleShokoEpisodeType(type: String) {
        val next = _state.value.shokoExcludedEpisodeTypes.toMutableSet()
        if (!next.add(type)) next.remove(type)
        _state.value = _state.value.copy(shokoExcludedEpisodeTypes = next)
        persistConfig { it.copy(shokoExcludedEpisodeTypes = next.toList()) }
        publishItems()
    }

    private fun persistConfig(transform: (CalendarConfig) -> CalendarConfig) {
        val store = libraryStore ?: return
        val next = transform(store.library.value.calendarConfig)
        launch { store.setCalendarConfig(next) }
    }

    fun stableRowId(item: ArrCalendarItem): String = item.rowKey()
}

internal fun today(): LocalDate = Clock.System.todayIn(TimeZone.currentSystemDefault())

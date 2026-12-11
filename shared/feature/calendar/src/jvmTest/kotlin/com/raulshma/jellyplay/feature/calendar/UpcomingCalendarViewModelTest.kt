package com.raulshma.jellyplay.feature.calendar

import androidx.compose.runtime.snapshots.Snapshot
import com.raulshma.jellyplay.core.data.repository.ArrRepository
import com.raulshma.jellyplay.core.data.repository.SeerrRepository
import com.raulshma.jellyplay.core.model.MediaType
import com.raulshma.jellyplay.core.model.arr.ArrBlocklistItem
import com.raulshma.jellyplay.core.model.arr.ArrCalendarItem
import com.raulshma.jellyplay.core.model.arr.ArrCommand
import com.raulshma.jellyplay.core.model.arr.ArrDownloadSummary
import com.raulshma.jellyplay.core.model.arr.ArrQueueDeleteOptions
import com.raulshma.jellyplay.core.model.arr.ArrQueueItem
import com.raulshma.jellyplay.core.model.arr.ArrRedownloadResult
import com.raulshma.jellyplay.core.model.arr.ArrServerConfig
import com.raulshma.jellyplay.core.model.arr.ArrServiceKind
import com.raulshma.jellyplay.core.model.arr.ArrServiceSummary
import com.raulshma.jellyplay.core.model.arr.ArrWantedItem
import com.raulshma.jellyplay.core.model.seerr.SeerrCurrentUser
import com.raulshma.jellyplay.core.model.seerr.SeerrMediaRequest
import com.raulshma.jellyplay.core.model.seerr.SeerrMovieDetails
import com.raulshma.jellyplay.core.model.seerr.SeerrPreferences
import com.raulshma.jellyplay.core.model.seerr.SeerrRatings
import com.raulshma.jellyplay.core.model.seerr.SeerrRadarrServiceDetail
import com.raulshma.jellyplay.core.model.seerr.SeerrRelatedVideo
import com.raulshma.jellyplay.core.model.seerr.SeerrRequestCount
import com.raulshma.jellyplay.core.model.seerr.SeerrRequestItem
import com.raulshma.jellyplay.core.model.seerr.SeerrRequestPage
import com.raulshma.jellyplay.core.model.seerr.SeerrSeasonDetail
import com.raulshma.jellyplay.core.model.seerr.SeerrServiceServer
import com.raulshma.jellyplay.core.model.seerr.SeerrServiceDetail
import com.raulshma.jellyplay.core.model.seerr.SeerrSonarrServiceDetail
import com.raulshma.jellyplay.core.model.seerr.SeerrStatusResponse
import com.raulshma.jellyplay.core.model.seerr.SeerrTvDetails
import com.raulshma.jellyplay.core.model.seerr.TmdbImageUrls
import com.raulshma.jellyplay.core.model.seerr.TmdbReview
import com.raulshma.jellyplay.core.testfixtures.MainDispatcherRule
import io.mockk.mockk
import kotlinx.datetime.LocalDate as KotlinLocalDate
import kotlinx.datetime.toJavaLocalDate
import kotlinx.datetime.toKotlinLocalDate
import java.time.LocalDate
import java.time.YearMonth
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.Rule

/**
 * UpcomingCalendarViewModel coverage (hand-rolled fakes over the repository
 * interfaces — no mocking library): the no-servers refresh gate (ADR-0019: the
 * retired experimental flag's replacement), the month-collector window swap,
 * the enrichment semaphore + append-only poster map, and stableRowId identity.
 *
 * The VM does real work in `init` (month collector + snapshotFlow enrichment
 * watcher + refresh), so Main is a [StandardTestDispatcher] and every
 * construction site is followed by [advanceUntilIdle]. Enrichment fans out on
 * [Dispatchers.Default] (production behavior), so those tests poll on real
 * time via [awaitReal].
 */
@OptIn(ExperimentalCoroutinesApi::class)
class UpcomingCalendarViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private lateinit var arr: FakeArrRepository
    private lateinit var seerr: FakeSeerrRepository

    @BeforeTest
    fun setUp() {
        arr = FakeArrRepository()
        seerr = FakeSeerrRepository()
    }

    private fun newViewModel() = UpcomingCalendarViewModel(
        arrRepository = arr,
        seerrRepository = seerr,
    )

    private fun item(
        tmdbId: Int?,
        title: String = "Item $tmdbId",
        mediaType: com.raulshma.jellyplay.core.model.arr.ArrMediaType =
            com.raulshma.jellyplay.core.model.arr.ArrMediaType.MOVIE,
    ) = ArrCalendarItem(tmdbId = tmdbId, title = title, mediaType = mediaType, airDateUtc = "2026-07-14T00:00:00Z")

    /** Flushes Compose snapshot writes so the snapshotFlow watcher fires. */
    private fun flushSnapshots() {
        Snapshot.sendApplyNotifications()
    }

    /**
     * Polls [cond] on real time — the enrichment path hops to
     * [Dispatchers.Default] (real threads, real delays), invisible to the
     * virtual test scheduler.
     */
    private suspend fun TestScope.awaitReal(timeoutMs: Long = 5_000, cond: () -> Boolean) {
        val start = System.currentTimeMillis()
        while (!cond()) {
            if (System.currentTimeMillis() - start > timeoutMs) {
                error("condition not met within ${timeoutMs}ms")
            }
            advanceUntilIdle()
            flushSnapshots()
            withContext(Dispatchers.Default) { delay(20) }
        }
    }

    // ── server gate ────────────────────────────────────────────────────────

    @Test
    fun noServers_refreshRunsAndMarksTheGateWithoutAColdStartFlash() = runTest {
        val vm = newViewModel()
        // Before the first resolution lands the gate reads "not resolved"
        // (false), never "no servers".
        assertFalse(vm.state.value.noServers)

        advanceUntilIdle()

        assertEquals(1, arr.refreshCalls.size, "refresh is never held back by a flag")
        assertTrue(vm.state.value.noServers)
        assertEquals(UpcomingCalendarLoadPhase.Ready, vm.state.value.loadPhase)
    }

    @Test
    fun configuredServers_keepTheGateOpen() = runTest {
        arr.servers = ArrServiceSummary(sonarrServers = listOf(mockk()))
        val vm = newViewModel()
        advanceUntilIdle()

        assertFalse(vm.state.value.noServers)
    }

    @Test
    fun refreshFetchesTheVisibleMonthWindow() = runTest {
        val vm = newViewModel()
        advanceUntilIdle()
        assertEquals(1, arr.refreshCalls.size, "init refresh")

        vm.refresh()
        advanceUntilIdle()

        val month = YearMonth.now()
        assertEquals(month.atDay(1) to month.atEndOfMonth(), arr.refreshCalls.last())
        assertEquals(UpcomingCalendarLoadPhase.Ready, vm.state.value.loadPhase)
    }

    @Test
    fun refreshFailureSurfacesErrorMessage() = runTest {
        arr.refreshResult = Result.failure(RuntimeException("boom"))
        val vm = newViewModel()
        advanceUntilIdle()

        vm.refresh()
        advanceUntilIdle()

        assertEquals(UpcomingCalendarLoadPhase.Failed("boom"), vm.state.value.loadPhase)
    }

    @Test
    fun refreshFailureHoldsLoadingThroughTheServerResolutionTail() = runTest {
        // The fetch fails at once, but the settle tail (resolveServers) is
        // gated: mid-tail the phase is still Loading (the former
        // loading-rung-before-error precedence); Failed is minted only
        // when the tail settles.
        arr.refreshResult = Result.failure(RuntimeException("boom"))
        val gate = CompletableDeferred<Result<ArrServiceSummary>>()
        arr.resolveGate = gate
        val vm = newViewModel()
        advanceUntilIdle()

        assertEquals(UpcomingCalendarLoadPhase.Loading, vm.state.value.loadPhase)

        gate.complete(Result.success(ArrServiceSummary()))
        advanceUntilIdle()
        assertEquals(UpcomingCalendarLoadPhase.Failed("boom"), vm.state.value.loadPhase)
    }

    @Test
    fun refreshFailureHeldThroughTailIsSuppressedByPublishDuringTheTail() = runTest {
        // Gated tail as above, but the collector publishes mid-tail: at
        // HEAD that publish wrote `error = null` over the parked failure,
        // so the settle's flag drop left no resurrectable error — Ready,
        // with the published items standing.
        arr.refreshResult = Result.failure(RuntimeException("boom"))
        val gate = CompletableDeferred<Result<ArrServiceSummary>>()
        arr.resolveGate = gate
        val vm = newViewModel()
        advanceUntilIdle()

        assertEquals(UpcomingCalendarLoadPhase.Loading, vm.state.value.loadPhase)

        val items = listOf(item(1))
        arr.calendarItems.value = items
        advanceUntilIdle()
        assertEquals(items, vm.state.value.items)
        assertEquals(UpcomingCalendarLoadPhase.Loading, vm.state.value.loadPhase)

        gate.complete(Result.success(ArrServiceSummary()))
        advanceUntilIdle()
        assertEquals(UpcomingCalendarLoadPhase.Ready, vm.state.value.loadPhase)
        assertEquals(items, vm.state.value.items)
    }

    // ── month collector ────────────────────────────────────────────────────

    @Test
    fun calendarFlowItemsMirrorIntoState() = runTest {
        val vm = newViewModel()
        advanceUntilIdle()

        val items = listOf(item(1), item(2))
        arr.calendarItems.value = items
        advanceUntilIdle()

        assertEquals(items, vm.state.value.items)
        assertEquals(UpcomingCalendarLoadPhase.Ready, vm.state.value.loadPhase)
    }

    @Test
    fun changeMonthClearsItemsAndRestartsCollectorOnNewWindow() = runTest {
        arr.calendarItems.value = listOf(item(1))
        val vm = newViewModel()
        advanceUntilIdle()
        assertEquals(1, vm.state.value.items.size)

        val currentMonth = YearMonth.now()
        vm.changeMonth(1)
        // Items clear synchronously so the list doesn't show the stale month.
        assertTrue(vm.state.value.items.isEmpty())
        advanceUntilIdle()

        val nextMonth = currentMonth.plusMonths(1)
        assertEquals(
            nextMonth.atDay(1) to nextMonth.atEndOfMonth(),
            arr.calendarWindows.last(),
            "collector must restart scoped to the new month window",
        )
        assertEquals(
            nextMonth.atDay(1) to nextMonth.atEndOfMonth(),
            arr.refreshCalls.last(),
            "refresh must run for the new month window",
        )
    }

    @Test
    fun goToDateReportsWhetherTheMonthChanged() = runTest {
        val vm = newViewModel()
        advanceUntilIdle()
        val windowsBefore = arr.calendarWindows.size

        // Same month → no-op. (goToDate takes kotlinx.datetime
        // LocalDate now — the java.time `now()` converts at the call.)
        assertFalse(vm.goToDate(LocalDate.now().toKotlinLocalDate()))
        assertEquals(windowsBefore, arr.calendarWindows.size)

        // Different month → swap + collector restart.
        val otherMonth = YearMonth.now().plusMonths(2)
        assertTrue(vm.goToDate(otherMonth.atDay(15).toKotlinLocalDate()))
        advanceUntilIdle()
        assertEquals(
            otherMonth.atDay(1) to otherMonth.atEndOfMonth(),
            arr.calendarWindows.last(),
        )
    }

    @Test
    fun setFilterIsPureClientSideState() = runTest {
        val vm = newViewModel()
        advanceUntilIdle()
        val refreshesBefore = arr.refreshCalls.size

        vm.setFilter(CalendarFilter.SERIES)
        assertEquals(CalendarFilter.SERIES, vm.state.value.filter)
        assertEquals(refreshesBefore, arr.refreshCalls.size)
    }

    // ── enrichment ─────────────────────────────────────────────────────────

    @Test
    fun enrichmentResolvesPostersThroughTheRightDetailsEndpoint() = runTest {
        arr.calendarItems.value = listOf(
            item(101, mediaType = com.raulshma.jellyplay.core.model.arr.ArrMediaType.MOVIE),
            item(202, mediaType = com.raulshma.jellyplay.core.model.arr.ArrMediaType.SERIES),
            item(null, title = "No tmdb id"),
        )
        val vm = newViewModel()
        advanceUntilIdle()
        flushSnapshots()

        awaitReal { vm.enrichedPosters.value.keys == setOf(101, 202) }

        assertEquals(
            "${TmdbImageUrls.POSTER_W500}/movie.jpg",
            vm.enrichedPosters.value[101],
        )
        assertEquals(
            "${TmdbImageUrls.POSTER_W500}/tv.jpg",
            vm.enrichedPosters.value[202],
        )
        // No tmdbId → nothing to enrich.
        assertFalse(vm.enrichedPosters.value.containsKey(0))
    }

    @Test
    fun enrichmentSemaphoreBoundsConcurrentLookups() = runTest {
        seerr.lookupDelayMs = 100
        arr.calendarItems.value = (1..8).map { item(it) }
        val vm = newViewModel()
        advanceUntilIdle()
        flushSnapshots()

        awaitReal { vm.enrichedPosters.value.size == 8 }

        assertEquals(8, vm.enrichedPosters.value.size)
        assertTrue(seerr.maxConcurrent.get() <= 4, "semaphore must cap concurrency at 4, saw ${seerr.maxConcurrent.get()}")
        assertTrue(seerr.maxConcurrent.get() >= 2, "cap must still allow parallel lookups, saw ${seerr.maxConcurrent.get()}")
    }

    @Test
    fun enrichmentIsAppendOnlyAndSkipsAlreadyEnrichedIds() = runTest {
        arr.calendarItems.value = listOf(item(1))
        val vm = newViewModel()
        advanceUntilIdle()
        flushSnapshots()
        awaitReal { vm.enrichedPosters.value.containsKey(1) }
        val served = seerr.servedMovieIds.size

        // Same items re-emit (e.g. collector refresh): nothing re-fetched.
        // awaitReal can't wait on a negative, so settle on real time for a
        // window instead — a regression (re-fetch of enriched ids) fires on
        // the Default fan-out within it.
        arr.calendarItems.value = listOf(item(1))
        val settleStart = System.currentTimeMillis()
        while (System.currentTimeMillis() - settleStart < 300) {
            advanceUntilIdle()
            flushSnapshots()
            withContext(Dispatchers.Default) { delay(20) }
        }
        assertEquals(served, seerr.servedMovieIds.size, "already-enriched ids must not be re-fetched")
    }

    // ── stableRowId ────────────────────────────────────────────────────────

    @Test
    fun stableRowIdIsStableAndDiscriminating() = runTest {
        val vm = newViewModel()
        advanceUntilIdle()

        val a = item(7, title = "Title")
        val same = item(7, title = "Title")
        assertEquals(vm.stableRowId(a), vm.stableRowId(same))

        // Every field participates: differing mediaType / tvdbId / tmdbId /
        // episodeId / title / airDateUtc each shift the id.
        val variants = listOf(
            a.copy(mediaType = com.raulshma.jellyplay.core.model.arr.ArrMediaType.SERIES),
            a.copy(tvdbId = 99),
            a.copy(tmdbId = 8),
            a.copy(episodeId = 77),
            a.copy(title = "Other"),
            a.copy(airDateUtc = null),
        )
        val ids = variants.map { vm.stableRowId(it) } + vm.stableRowId(a)
        assertEquals(ids.size, ids.toSet().size, "row ids must be pairwise distinct across field variations")
    }

    @Test
    fun stableRowIdDistinguishesSameSlotEpisodesOfOneSeries() = runTest {
        val vm = newViewModel()
        advanceUntilIdle()

        // Sonarr double premiere: two episodes of one series share one air
        // slot. The mapper emits series-level tvdbId + title and no tmdbId, so
        // the two rows differ only by episode identity — the exact shape that
        // crashed the Upcoming LazyColumn with duplicate keys mid-scroll.
        val first = ArrCalendarItem(
            tvdbId = 42,
            title = "Series",
            mediaType = com.raulshma.jellyplay.core.model.arr.ArrMediaType.SERIES,
            airDateUtc = "2026-10-26T00:00:00Z",
            episodeId = 1001,
        )
        val second = first.copy(episodeId = 1002)

        assertEquals(2, setOf(vm.stableRowId(first), vm.stableRowId(second)).size)
    }
}

// ── Hand-rolled fakes (interfaces — no mocking library needed) ─────────────

/**
 * [ArrRepository] fake: only the calendar surface is live; every other member
 * fails loudly so an unexpected code path can't pass silently.
 */
private class FakeArrRepository : ArrRepository {
    // Recorded as java.time pairs (converted at record time) so every
    // assertion below keeps comparing the original java.time windows — the
    // ArrRepository surface itself flipped to kotlinx.datetime.LocalDate.
    val calendarWindows = mutableListOf<Pair<LocalDate, LocalDate>>()
    val refreshCalls = mutableListOf<Pair<LocalDate, LocalDate>>()
    val calendarItems = MutableStateFlow(emptyList<ArrCalendarItem>())
    var refreshResult: Result<Unit> = Result.success(Unit)

    override fun calendar(from: KotlinLocalDate, to: KotlinLocalDate): Flow<List<ArrCalendarItem>> {
        calendarWindows += from.toJavaLocalDate() to to.toJavaLocalDate()
        return calendarItems
    }

    override suspend fun refreshCalendar(from: KotlinLocalDate, to: KotlinLocalDate): Result<Unit> {
        refreshCalls += from.toJavaLocalDate() to to.toJavaLocalDate()
        return refreshResult
    }

    /** The resolved server set the gate reads; empty by default (no servers). */
    var servers: ArrServiceSummary = ArrServiceSummary()

    /** When set, [resolveServers] parks on this gate (the refresh settle tail). */
    var resolveGate: CompletableDeferred<Result<ArrServiceSummary>>? = null

    override suspend fun resolveServers(): Result<ArrServiceSummary> =
        resolveGate?.await() ?: Result.success(servers)
    override fun invalidateServers() = unused()
    override fun queue(): Flow<List<ArrQueueItem>> = unused()
    override fun blocklist(): Flow<List<ArrBlocklistItem>> = unused()
    override suspend fun refreshQueue(): Result<Unit> = unused()
    override suspend fun refreshBlocklist(): Result<Unit> = unused()
    override suspend fun getQueueForTmdb(tmdbId: Int): ArrQueueItem? = unused()
    override suspend fun getDownloadSummaryForTmdb(tmdbId: Int): ArrDownloadSummary? = unused()
    override suspend fun testServer(server: ArrServerConfig): Result<Unit> = unused()
    override suspend fun deleteQueueItem(item: ArrQueueItem, options: ArrQueueDeleteOptions): Result<Unit> = unused()
    override suspend fun deleteQueueItems(items: List<ArrQueueItem>, options: ArrQueueDeleteOptions): Result<Unit> = unused()
    override suspend fun deleteQueueRow(item: ArrQueueItem, blocklist: Boolean, searchAgain: Boolean): Result<Unit> = unused()
    override suspend fun grabQueueItem(item: ArrQueueItem): Result<Unit> = unused()
    override suspend fun importQueueItem(item: ArrQueueItem): Result<Unit> = unused()
    override suspend fun deleteBlocklistItem(item: ArrBlocklistItem): Result<Unit> = unused()
    override suspend fun searchForTmdb(tmdbId: Int, kind: ArrServiceKind): Result<List<ArrCommand>> = unused()
    override suspend fun redownloadMedia(
        tmdbId: Int,
        kind: ArrServiceKind,
        tvdbId: Int?,
        seasonNumber: Int?,
        episodeNumber: Int?,
    ): Result<ArrRedownloadResult> = unused()

    private fun unused(): Nothing = error("unused in calendar tests")
}

/**
 * [SeerrRepository] fake: only getMovieDetails/getTvDetails (the poster
 * enrichment endpoints) are live, with concurrency instrumentation for the
 * semaphore test.
 */
private class FakeSeerrRepository : SeerrRepository {
    val servedMovieIds = mutableListOf<Int>()
    val servedTvIds = mutableListOf<Int>()
    var posterForMovie: (Int) -> String? = { "/movie.jpg" }
    var posterForTv: (Int) -> String? = { "/tv.jpg" }
    var lookupDelayMs: Long = 0

    private val active = AtomicInteger(0)
    val maxConcurrent = AtomicInteger(0)

    private suspend fun <T> instrument(block: suspend () -> T): T {
        val now = active.incrementAndGet()
        maxConcurrent.accumulateAndGet(now) { a, b -> maxOf(a, b) }
        try {
            if (lookupDelayMs > 0) delay(lookupDelayMs)
            return block()
        } finally {
            active.decrementAndGet()
        }
    }

    override suspend fun getMovieDetails(tmdbId: Int): Result<SeerrMovieDetails> = instrument {
        servedMovieIds += tmdbId
        Result.success(SeerrMovieDetails(id = tmdbId, posterPath = posterForMovie(tmdbId)))
    }

    override suspend fun getTvDetails(tmdbId: Int): Result<SeerrTvDetails> = instrument {
        servedTvIds += tmdbId
        Result.success(SeerrTvDetails(id = tmdbId, posterPath = posterForTv(tmdbId)))
    }

    override suspend fun testConnection(): Result<SeerrStatusResponse> = unused()
    // (The auth trio, the *arr settings pair and editRequest belong to the
    // SeerrAuthenticator / SeerrServiceDirectory / SeerrRequestLifecycle
    // family seams, so this fake does not implement them.)
    override suspend fun search(query: String, page: Int): Result<List<com.raulshma.jellyplay.core.model.seerr.SeerrSearchItem>> = unused()
    override suspend fun getTvSeasonDetails(tvId: Int, seasonNumber: Int): Result<SeerrSeasonDetail> = unused()
    override suspend fun getRatings(tmdbId: Int, mediaType: String): Result<SeerrRatings> = unused()
    override suspend fun getRecommendations(tmdbId: Int, mediaType: MediaType): Result<List<com.raulshma.jellyplay.core.model.seerr.SeerrSearchItem>> = unused()
    override suspend fun getSimilar(tmdbId: Int, mediaType: MediaType): Result<List<com.raulshma.jellyplay.core.model.seerr.SeerrSearchItem>> = unused()
    override suspend fun getTmdbVideos(tmdbId: Int, mediaType: MediaType): Result<List<SeerrRelatedVideo>> = unused()
    override suspend fun getTmdbReviews(tmdbId: Int, mediaType: MediaType): Result<List<TmdbReview>> = unused()
    override suspend fun getServiceRadarrServers(): Result<List<SeerrServiceServer>> = unused()
    override suspend fun getServiceSonarrServers(): Result<List<SeerrServiceServer>> = unused()
    override suspend fun getServiceDetail(id: Int, kind: ArrServiceKind): Result<SeerrServiceDetail> = unused()
    override suspend fun requestMedia(
        tmdbId: Int,
        mediaType: String,
        seasons: List<Int>?,
        serverId: Int?,
        profileId: Int?,
        rootFolder: String?,
        tags: List<Int>?,
        tvdbId: Int?,
    ): Result<SeerrMediaRequest> = unused()
    override suspend fun getRequests(
        take: Int,
        skip: Int,
        filter: String,
        sort: String,
        sortDirection: String,
        requestedBy: Int?,
        mediaType: String?,
        search: String?,
    ): Result<SeerrRequestPage> = unused()
    override suspend fun getRequest(id: Int): Result<SeerrRequestItem> = unused()
    override suspend fun approveRequest(id: Int): Result<SeerrRequestItem> = unused()
    override suspend fun declineRequest(id: Int): Result<SeerrRequestItem> = unused()
    override suspend fun retryRequest(id: Int): Result<SeerrRequestItem> = unused()
    override suspend fun deleteRequest(id: Int): Result<Unit> = unused()
    override suspend fun deleteMedia(mediaId: Int, is4k: Boolean): Result<Unit> = unused()
    override suspend fun getRequestCount(): Result<SeerrRequestCount> = unused()
    override suspend fun getCurrentUser(): Result<SeerrCurrentUser> = unused()
    // (The preference lenses — isConnected / isEnabled / isSearchEnabled /
    // isRecommendationsEnabled / isDiscoverEnabled / isAdmin — folded onto the
    // single `preferences` flow below; this suite reads none of them.)
    override val preferences: StateFlow<SeerrPreferences> get() = unused()
    override suspend fun getTrending(page: Int): Result<List<com.raulshma.jellyplay.core.model.seerr.SeerrSearchItem>> = unused()
    override suspend fun getDiscoverMovies(
        page: Int,
        params: com.raulshma.jellyplay.core.model.seerr.SeerrDiscoverParams?,
    ): Result<List<com.raulshma.jellyplay.core.model.seerr.SeerrSearchItem>> = unused()
    override suspend fun getDiscoverTv(
        page: Int,
        params: com.raulshma.jellyplay.core.model.seerr.SeerrDiscoverParams?,
    ): Result<List<com.raulshma.jellyplay.core.model.seerr.SeerrSearchItem>> = unused()
    override val currentUser: StateFlow<SeerrCurrentUser?> get() = unused()
    override val pendingRequestCount: StateFlow<Int> get() = unused()
    override fun startPolling() = unused()
    override fun stopPolling() = unused()

    private fun unused(): Nothing = error("unused in calendar tests")
}

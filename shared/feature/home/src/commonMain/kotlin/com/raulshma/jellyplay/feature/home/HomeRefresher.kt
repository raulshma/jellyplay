package com.raulshma.jellyplay.feature.home

import androidx.compose.runtime.Immutable
import com.raulshma.jellyplay.core.concurrency.runCatchingRethrowingCancellation
import com.raulshma.jellyplay.core.concurrency.withDeadlineMs
import com.raulshma.jellyplay.core.data.log.Log
import com.raulshma.jellyplay.core.data.offline.OfflineModeManager
import com.raulshma.jellyplay.core.data.error.UserErrorMessages
import com.raulshma.jellyplay.core.data.repository.BookTocCacheRepository
import com.raulshma.jellyplay.core.data.repository.HomeFeed
import com.raulshma.jellyplay.core.data.repository.NoopBookTocCacheRepository
import com.raulshma.jellyplay.core.data.repository.NoopRecentLocalUserDataWrites
import com.raulshma.jellyplay.core.data.repository.RecentLocalUserDataWrites
import com.raulshma.jellyplay.core.data.repository.UserDataChanges
import com.raulshma.jellyplay.core.data.usecase.OrderHomeSectionsUseCase
import com.raulshma.jellyplay.core.data.widget.ContinueWatchingBroadcaster
import com.raulshma.jellyplay.core.data.widget.LibrarySyncHook
import com.raulshma.jellyplay.core.data.worker.TvWatchNextScheduler
import com.raulshma.jellyplay.core.datastore.widget.WidgetDataStore
import com.raulshma.jellyplay.core.model.DiscoverRowConfig
import com.raulshma.jellyplay.core.model.CuratedHeroEntry
import com.raulshma.jellyplay.core.model.HomeFreshness
import com.raulshma.jellyplay.core.model.HomeSection
import com.raulshma.jellyplay.core.model.HomeSectionPrefs
import com.raulshma.jellyplay.core.model.HomeSectionType
import com.raulshma.jellyplay.core.model.MediaItem
import com.raulshma.jellyplay.core.model.OfflineMode
import com.raulshma.jellyplay.core.model.seerr.DiscoverSectionType
import com.raulshma.jellyplay.core.model.seerr.SeerrSearchItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import kotlin.time.TimeSource

/**
 * Deep module: the Home screen's entire refresh policy behind one small
 * interface — who may fetch, when, how often, and which spinners show while
 * it happens.
 *
 * Holding this policy in one module keeps interleaved machinery — a [Mutex]
 * plus a replaceable refresh [Job], the `lastRefreshTime` clock shared by the
 * throttle/staleness rules, a foreground/background-jittered `while(true)`
 * loop, the debounced server-push reaction (since delegated to
 * [HomeUserDataReactor]), a discover TTL gate, and the
 * `_uiState` writes of the fetch fan-out — from re-spreading across
 * [HomeViewModel]: testing any of it there would need the whole VM
 * (Robolectric, ProcessLifecycleOwner, a `while(true)` loop leaking past test
 * teardown). The bug class the seam kills: split-brain refresh state (two call
 * sites disagreeing about who owns the spinner or the clock) and
 * cadence/throttle changes testable only end-to-end.
 *
 * Division of labour (deliberate):
 *  * The refresher owns WHAT and WHEN: exclusive mutex ownership, the
 *    [HomeRefreshState] writes (it is the SOLE writer of `sections` — item
 *    patches cross the seam through [patchItems], never a direct write),
 *    the refresh clock (one clock, one owner — failed/offline attempts
 *    still count as fresh), job choreography, cadence + jitter, discover
 *    TTL, the fetch arm of the user-data-push reaction, and the
 *    offline transitions (the offline-mode mirror plus the offline→online
 *    reconnect handshake: full-screen loader, outbox drain, capped fetch.
 *    The going-online busy flag itself is NOT here —
 *    [OfflineModeManager.goingOnline] owns it beside the transition that
 *    raises it). The dice-roll MACHINERY is delegated to
 *    [DiscoverRowsCoordinator] (constructed inside — same state store, same
 *    scope, the generation invariant owned beside the roll jobs it orders);
 *    the refresher keeps only the drain CALL SITE inside its fetch. The
 *    discover/arr side-fetch BODIES are delegated to [HomeDiscoverSources]
 *    (a factory-owned collaborator — a new side-effect dependency widens
 *    that class and the factory, not this constructor); the refresher keeps
 *    the fetch-group schedule and await points that call them. The
 *    user-data-push REACTION CHAIN (the debounced collector, the
 *    pending-flush latch, the throttle deferral, the echo/push demotion) is
 *    delegated to [HomeUserDataReactor] (constructed inside — same scope,
 *    change feed and write-log this class already holds; the refresher
 *    keeps the flush's fetch — the replaced refresh job, the epoch bump and
 *    the raced-sync flag the handshake arms — behind the reactor's narrow
 *    port).
 *  * [HomeViewModel] is a flows + `onEvent` facade: it folds [state] into
 *    its single UiState object, resets the scroll anchor on identity
 *    changes and manual refresh (pure VM state the refresher cannot see),
 *    and forwards every user intent as an event — nothing else.
 *  * Per-call inputs (the section plan, Seerr prefs, feature flags) stay
 *    mirrored in the VM and cross the seam as the read-only providers
 *    bundled in [HomeFetchInputs], so a preference change can never
 *    half-apply mid-fetch.
 *
 * Manual-refresh preamble policy — spinner raises, content/error clears,
 * discover-cache invalidation (strictly happens-before the forced fetch) —
 * lives in [request], NOT in the VM. The single preamble piece that stays in
 * the VM is the scroll reset on [RefreshTrigger.Manual]: a pure VM side
 * effect on state the refresher cannot see. The VM resets scroll, then calls
 * `request(RefreshTrigger.Manual)`.
 */
internal class HomeRefresher(
    /** The VM's scope: refresh jobs must die with the VM. */
    private val scope: CoroutineScope,
    private val clock: HomeClock,
    private val homeFeed: HomeFeed,
    /**
     * The user-data change feed (server pushes + this device's confirmed
     * writes) — the refresher's only other repository surface, injected as its
     * own seam ([UserDataChanges]) so the wide union stays out of the
     * refresher entirely.
     */
    private val userDataChanges: UserDataChanges,
    private val orderHomeSections: OrderHomeSectionsUseCase,
    private val widgetDataStore: WidgetDataStore,
    private val continueWatchingBroadcaster: ContinueWatchingBroadcaster,
    private val tvWatchNextScheduler: TvWatchNextScheduler,
    private val librarySyncHook: LibrarySyncHook,
    /**
     * Local TOC cache backing the Continue Reading row's progress bars: a
     * paged book's real page count lives only here (the server item carries
     * ticks, never the page count), so the fractions decode exactly instead
     * of falling back to the percent reading. Best-effort — a miss or a throw
     * degrades that card to the percent fallback. Defaults to the neutral
     * no-op (tests, no-DB platforms); production wiring (factory + Koin)
     * passes the Room-backed single.
     */
    private val bookTocCacheRepository: BookTocCacheRepository = NoopBookTocCacheRepository(),
    /**
     * The write-log of this device's recent user-data writes (the same
     * single MediaRepositoryImpl's local-notify path records into). A
     * `UserDataChanged` push names only user + item ids, so this is what
     * lets the user-data reaction chain ([HomeUserDataReactor]) tell a
     * socket echo of THIS device's own write burst from an external push
     * and run the echo non-forced. Defaults to the neutral no-op (tests, no
     * recorder wired): every echo stays forced, the pre-demotion behavior.
     */
    private val recentLocalWrites: RecentLocalUserDataWrites = NoopRecentLocalUserDataWrites(),
    /** Offline gate consulted inside the fetch (plus the loop's skip check), and the source of the offline-mode mirror below. */
    private val offlineModeManager: OfflineModeManager,
    /**
     * The single refresh-state store, created by the construction surface
     * (factory / test harness) and handed to BOTH this class and
     * [discoverSources] so every writer lands in ONE fold — the same
     * hand-in the roll coordinator gets, one construction seam up. Aliased
     * to [_state] below; all writes go through it.
     */
    private val stateStore: MutableStateFlow<HomeRefreshState>,
    /**
     * The discover/arr side-fetch bodies (the Seerr discover-grid
     * fan-out and the direct *arr "Recently Grabbed" calendar fetch) — WHAT
     * to fetch, kept out of this class; the fetch-group schedule and await
     * points that call them stay here (WHEN). Factory-owned, so a new
     * side-effect repository widens [HomeDiscoverSources], not this
     * constructor.
     */
    private val discoverSources: HomeDiscoverSources,
    /**
     * Lets the playback outbox drain before the going-online fetch so
     * Continue Watching / Next Up reflect the server's post-sync state (the
     * VM hands in its [com.raulshma.jellyplay.core.data.sync.SyncStatusStateHolder]
     * gate; tests hand in a fake). Returns whether the drain actually
     * completed — `false` means the fetch below races a still-pending sync
     * and paints pre-sync data (see [lastFetchRacedPendingSync]).
     */
    private val awaitOutboxDrained: suspend () -> Boolean,
    // Per-call inputs — the VM's mutable preference mirrors stay in the VM
    // and are re-read through these providers (bundled in one
    // [HomeFetchInputs] seam) on every fetch:
    private val fetchInputs: HomeFetchInputs,
) {

    // All cadence/TTL constants live in core:model's HomeFreshness — the one
    // seam for the home freshness policy shared with the cache layers below.

    internal companion object {
        /**
         * Hard deadline on the offline→online fetch, applied with the shared
         * governor vocabulary (core:concurrency FetchGovernor's
         * [com.raulshma.jellyplay.core.concurrency.withDeadlineMs] — same
         * withTimeoutOrNull semantics, declared policy at the call site).
         * The gap it caps has no other bound: there is no deadline anywhere
         * down the getHomeSections /
         * fetchDiscoverSections / fetchRecentlyGrabbed chain — only OkHttp's
         * per-call read timeout (which a half-open socket or a hung Seerr
         * await can defeat). Without this cap a stuck fetch parks on
         * refreshMutex forever and the handshake's full-screen loader never
         * clears, leaving the home stuck until the app is restarted. (The
         * going-online busy flag is not at risk:
         * [OfflineModeManager.goingOnline] owns it and clears it at the ONLINE
         * emission, before this fetch even starts.) The loader
         * MAY legitimately stay up across the handshake's whole bounded
         * sequence — drain wait + capped fetch + drain re-await + capped
         * refetch, the slow-sync path in [observeOfflineMode] — every stage
         * is capped and the finally clears the loader on every exit path.
         */
        private const val GOING_ONLINE_TIMEOUT_MS = 30_000L

        /**
         * Minimum time a single-row edge-pull refresh keeps its per-section
         * spinner up — the display floor, same rationale as the dice roll's
         * [DiscoverRowsCoordinator.ROLL_MIN_SPIN_MS]: a fast local server
         * answering in tens of milliseconds must still show perceptible
         * feedback or the affordance reads as dead.
         */
        private const val SECTION_REFRESH_MIN_SPIN_MS = 500L

        /** Test-visible mirror of [SECTION_REFRESH_MIN_SPIN_MS]. */
        internal const val SECTION_REFRESH_MIN_SPIN_FOR_TEST = SECTION_REFRESH_MIN_SPIN_MS

        /** Logcat/console tag for the edge-pull section refresh's diagnostics. */
        private const val SECTION_REFRESH_TAG = "HomeSectionRefresh"
    }

    private val _state = stateStore
    val state: StateFlow<HomeRefreshState> = _state.asStateFlow()

    /**
     * The dice-roll machinery (registry, roll jobs, in-place patches, the
     * min-spin floor), so the generation invariant lives beside the jobs it
     * orders. Constructed here (not injected) with the refresher's own
     * scope/repository/state so every construction surface that already
     * builds a refresher keeps building a working one.
     */
    private val discoverRows = DiscoverRowsCoordinator(scope, homeFeed, _state)

    private val refreshMutex = Mutex()
    // ── Concurrency plumbing, NOT state ─────────────────────────────────────
    // The four Job holders below (and the [lastRefreshTime] clock,
    // [lastFetchRacedPendingSync] latch, and [identityEpoch] counter that
    // follow) are the refresh machinery's execution plumbing: they order and
    // cancel work, but they are never folded into [HomeRefreshState] and the
    // UI never observes them. The load/refresh lifecycle the UI DOES observe
    // lives in [HomeLoadPhase] (one phase per [HomeRefreshState] emission);
    // these fields exist only to make the phase's transitions happen in the
    // right order and die at the right time.
    private var refreshJob: Job? = null
    // Identity-transition choreography (sign-in / user switch) runs here —
    // NOT in [refreshJob]: its fetch must survive a mid-flight [stop] ([stop]
    // cancels only [refreshJob]). Replaced per request so a back-to-back
    // transition cancels the stale handler, mirroring the collectLatest
    // cancellation semantics the VM's collector applies.
    private var transitionJob: Job? = null
    // Standalone discover fetches (pref-enable trigger) run outside
    // [refreshJob] — replacing the refresh job for them would cancel an
    // in-flight full refresh — but they are still tracked so [stop] and the
    // identity transitions can cancel an abandoned fan-out.
    private var discoverJob: Job? = null
    // In-flight single-row edge-pull refreshes (section id → job): the identity
    // transitions cancel them alongside the dice rolls — a refresh landing
    // after a user switch would patch the previous identity's freshly painted
    // row. Removed by each job's finally (the NonCancellable flag clear).
    private val sectionRefreshJobs = LinkedHashMap<String, Job>()
    private var lastRefreshTime = 0L
    private var isAppInForeground = true
    /**
     * The user-data reaction chain (see [HomeUserDataReactor] for the
     * protocol invariant) — the debounced server-push collector, the
     * pending-flush latch, the throttle deferral and the echo/push
     * demotion, owned in one place so the invariant lives with it.
     * Constructed here (not injected) with this class's own
     * scope/clock/change feed/write-log so every construction surface that
     * already builds a refresher keeps building a working one; the flush's
     * fetch crosses back through the port as [launchUserDataRefresh].
     * Declared ahead of the init block so the collector launches first.
     */
    private val userDataReactor = HomeUserDataReactor(
        scope = scope,
        clock = clock,
        userDataChanges = userDataChanges,
        recentLocalWrites = recentLocalWrites,
        port = object : HomeUserDataReactor.Port {
            override fun isAppInForeground(): Boolean = this@HomeRefresher.isAppInForeground
            override fun isOffline(): Boolean = offlineModeManager.isOffline
            override fun lastRefreshTimeMillis(): Long = this@HomeRefresher.lastRefreshTime
            override fun lastFetchRacedPendingSync(): Boolean = this@HomeRefresher.lastFetchRacedPendingSync
            override fun launchUserDataRefresh(decideForce: () -> Boolean, onLanded: () -> Unit) {
                this@HomeRefresher.launchUserDataRefresh(decideForce, onLanded)
            }
        },
    )
    // Discover-sections TTL gate: lives on [discoverSources] now — this
    // class's WHAT/WHEN voice for the custom Seerr rows is the query it
    // hands to getHomeSections (they ride the home-sections fetch itself;
    // network-layer TTL + last-known-good — see
    // HomeSectionsFetcher.fetchSeerrDiscoverRows).
    private var lastContinueWatchingIds: Set<String> = emptySet()
    /**
     * Set when a fetch painted sections while the outbox drain was still
     * pending (the going-online handshake's drain-wait timed out). The
     * drain's completion echo — the sync-complete signal — must then bypass
     * the [HomeFreshness.USER_DATA_REFRESH_MIN_INTERVAL_MS] throttle: the
     * throttle exists to drop redundant echoes of this device's own playback
     * saves, but this echo is the ONLY prompt notice that the just-painted
     * snapshot is pre-sync and must be refetched.
     *
     * A plain var on purpose: every reader and writer runs on [scope]'s
     * main-confined dispatcher (the offline-mode and user-data collectors,
     * [start], [HomeUserDataReactor.flushPendingUserDataChange] through its
     * port) — there is no cross-thread access.
     *
     * Cleared only when a post-sync fetch runs to completion — the
     * handshake's [cappedForcedFetch] or the flush job's fetch in
     * [launchUserDataRefresh]; a cancelled fetch leaves it armed so the
     * next echo retries. Reset by the identity transitions and
     * [dropOnlineContent], which stop showing the sections that raced — a
     * stale flag must not hand the next identity's echoes a throttle bypass
     * they did not earn (the handshake checks its [identityEpoch] capture
     * before arming, so a transition landing mid-handshake cannot re-arm).
     */
    private var lastFetchRacedPendingSync = false

    /**
     * Bumped by every identity transition ([RefreshTrigger.SignedOut],
     * [refreshForUserSwitch]). The going-online handshake captures it before
     * its drain wait and re-arms [lastFetchRacedPendingSync] only if it is
     * unchanged: a transition that lands while the handshake is parked on
     * the drain resets the flag, and the handshake's fetch — now painting
     * for the new identity — must not re-arm it.
     */
    private var identityEpoch = 0

    init {
        observeOfflineMode()
    }

    /**
     * The mutex-protected fetch core. Called directly — NOT via [refreshJob]
     * — by the paths that must survive a mid-flight [stop]: the identity
     * transitions ([RefreshTrigger.UserSwitched] handler) and the
     * offline→online handshake both need their fetch to finish even if the
     * app backgrounds underneath it ([stop] cancels only [refreshJob]).
     */
    suspend fun fetchOnce(force: Boolean = false) {
        // Do not drop a refresh that arrives while another request is running.
        // In particular, a sign-in can complete while Home's earlier request is
        // still failing with the just-cleared session. Waiting for the lock
        // ensures the authenticated follow-up request runs and clears that
        // transient error without requiring the user to tap Retry.
        refreshMutex.lock()
        // Deferred widget / TV Watch Next side-effects. Captured inside the
        // mutex (where we can detect a Continue-Watching change) but fired
        // after unlock so a slow broadcast IPC or WorkManager enqueue can't
        // hold the refresh lock.
        var pendingCwSideEffect: (() -> Unit)? = null
        try {
            offlineModeManager.checkNetworkAndAutoDetect()

            if (offlineModeManager.isOffline) {
                // Failed/offline attempts still count as fresh: the loop and
                // the onStart staleness check must not hammer the network
                // every tick while offline.
                lastRefreshTime = clock.nowEpochMillis()
                return
            }

            lastRefreshTime = clock.nowEpochMillis()
            val sectionPrefs = fetchInputs.sectionPrefs()

            // Stale-while-revalidate: on a cold open (sections still empty),
            // paint the persisted snapshot from Room instantly so the home
            // screen renders before the network refresh below resolves. The
            // fresh fetch overwrites it on success; if the network fails we
            // keep showing stale rather than an empty screen. Only when
            // empty — a pull-to-refresh or pref change already has sections
            // on screen and flashing stale would feel worse than the brief
            // spinner.
            if (_state.value.sections.isEmpty()) {
                orderedCachedSections(sectionPrefs)?.let { cachedSections ->
                    _state.update { it.copy(sections = cachedSections) }
                }
            }

            // The three fetch groups write independent state fields
            // (sections / discoverSections / recentlyGrabbed), so run them
            // concurrently rather than one after another — cold-open latency
            // becomes the max of the three instead of their sum. The CW
            // widget/TV-Watch-Next side-effect stays tied to the main
            // sections result and is invoked after the mutex releases.
            // Discover/arr are runCatching-wrapped so a failure in either can
            // never cancel the main fetch via coroutineScope's structured
            // concurrency.
            coroutineScope {
                val mainDeferred = async {
                    // force = the home screen's manual refresh /
                    // pull-to-refresh: bypass this query's home-sections
                    // cache rather than dropping every cache in the
                    // repository. The main fetch carries the
                    // custom discover rows of BOTH sources (Jellyfin +
                    // Seerr) — the network layer owns their fan-out, TTL and
                    // ordering; nothing is spliced here anymore.
                    homeFeed.getHomeSections(sectionPrefs.query, force = force)
                }
                val discoverDeferred = if (fetchInputs.discoverEnabled()) {
                    async { runCatchingRethrowingCancellation { discoverSources.fetchDiscoverSections(fetchInputs.seerrPreferences()) } }
                } else null
                // Direct *arr "Recently Grabbed" calendar — rides the same
                // TTL gate as discover sections so it never adds extra
                // round-trips on every refresh. No feature flag (ADR-0019): the
                // repository answers empty when no Radarr/Sonarr server is
                // configured, and the row hides on an empty list.
                val arrDeferred = async { runCatchingRethrowingCancellation { discoverSources.fetchRecentlyGrabbed() } }

                mainDeferred.await()
                    .onSuccess { homeResult ->
                        val fetchedSections = homeResult.sections
                        // Surface a non-blocking notice only when a section
                        // type actually failed to load (403/500/network).
                        // Sections that returned zero items (e.g. no watch
                        // history, no Next Up) are NOT failures — a
                        // size-mismatch heuristic false-positives on new
                        // users and after merges.
                        _state.update { it.copy(partialLoadError = homeResult.failedSectionTypes.isNotEmpty()) }
                        // OrderHomeSectionsUseCase is pure and operates on a
                        // handful of sections (sub-microsecond), so no thread
                        // offload. A withContext(Dispatchers.Default) hop here
                        // would escape the test scheduler and make
                        // isRefreshing/isLoading assertions racy under
                        // StandardTestDispatcher — state writes stay on the
                        // caller's dispatcher.
                        val finalSections = orderHomeSections(
                            sections = fetchedSections,
                            order = sectionPrefs.homeSectionOrder,
                            mergeContinueWatchingAndNextUp = sectionPrefs.mergeContinueWatchingAndNextUp,
                        )

                        // Continue Reading progress bars: books carry no
                        // runTimeTicks, so the video fraction math cannot serve
                        // the row — the shared TOC-cache decode (also the
                        // offline gate's) resolves exact page fractions where
                        // the cache knows the count, percent fallback otherwise.
                        // Local Room reads, ≤20 rows, best-effort per item.
                        // Decoded from the section that is about to be written
                        // and BEFORE the sections write so sections and
                        // fractions land as ONE emission — a two-step write
                        // painted paged-book cards on the percent fallback
                        // until the second update arrived. The decode is also
                        // the fetch's LAST suspension and must stay ahead of
                        // the roll-registry drain below (generation invariant
                        // on [DiscoverRowsCoordinator.rolledRowGenerations]);
                        // it reads only the CONTINUE_READING section, which
                        // discover rolls never touch, so the pre-drain
                        // sections are the right input either way.
                        val bookFractions = decodeBookProgressFractionsFor(finalSections)

                        // The fetch's drain point — its own last word on
                        // sections: re-apply every roll registered before now
                        // over the pre-roll payloads this fetch captured
                        // (generation invariant on the coordinator's
                        // registry). drainRolls is SYNCHRONOUS: no suspension
                        // between this drain and the write below, by
                        // construction.
                        val rolledSections = discoverRows.drainRolls(finalSections)
                        // The batch arm of [applySectionOutcome] — the shared
                        // post-fetch choreography (single-emission write; CW
                        // widget store under the mutex with the broadcast /
                        // Watch-Next side effect captured past it). The
                        // fractions were decoded BEFORE the drain above, per
                        // the helper's pairing contract.
                        pendingCwSideEffect = applySectionOutcome(
                            sections = rolledSections,
                            bookProgressFractions = bookFractions,
                            // The hero billboards ride the SAME
                            // single-emission write as the sections they
                            // rotate with — a partial paint (new rows,
                            // stale hero) never lands.
                            curatedHero = homeResult.curatedHero,
                            continueWatching = rolledSections
                                .find { it.type == HomeSectionType.CONTINUE_WATCHING }
                                ?.items ?: emptyList(),
                        )

                        // The load-phase success rule (see
                        // [HomeLoadPhaseTransitions.succeeded]): clears a
                        // recorded failure so the implicit-offline gate and
                        // the hard-error verdict close — the former
                        // `error = null` write, and the ONLY thing it did
                        // (the spinner clear belongs to the guarded finally
                        // below, as it always did).
                        _state.update {
                            it.copy(loadPhase = HomeLoadPhaseTransitions.succeeded(it.loadPhase))
                        }

                        // A successful foreground library scan is the shared
                        // hook for the auto_download foreground drain and the
                        // widget recommendations refresh. Wrapped in
                        // runCatching (the impl also self-guards) so a
                        // downstream failure can never break the home
                        // refresh.
                        runCatchingRethrowingCancellation { librarySyncHook.onLibraryScanComplete() }
                    }
                    .onFailure { throwable ->
                        // Always record the failure — stale sections stay on
                        // screen, but `fetchFailed` (the [HomeLoadPhase.Failed]
                        // variant) is what opens the implicit-offline gate
                        // downstream, so a server that can't be reached while
                        // content is cached still swaps Continue Watching /
                        // Next Up to the locally derived rows instead of
                        // freezing the pre-offline server snapshot. The
                        // failure REPLACES the active phase, spinner included
                        // ([HomeLoadPhaseTransitions.failed]).
                        _state.update {
                            s ->
                            s.copy(
                                loadPhase = HomeLoadPhaseTransitions.failed(
                                    UserErrorMessages.resolve(throwable, "${throwable::class.simpleName}"),
                                ),
                            )
                        }
                        _state.update { it.copy(partialLoadError = false) }
                    }

                // Await the optional groups so coroutineScope doesn't return
                // before their state writes land. Errors are already
                // swallowed by runCatching above; the results are
                // intentionally ignored.
                discoverDeferred?.await()
                arrDeferred.await()
            }
        } finally {
            // Defensive phase settle — but only if this fetch was NOT
            // cancelled: whoever cancelled it (the user-switch paint, a
            // replaced refresh job, [stop], the going-online timeout) owns
            // the phase now. A cancelled fetch settling it here would
            // land between the user-switch paint and its replacement fetch,
            // exposing sections=empty + phase=Ready — the cold-launch
            // "No Content Available" flash, which this migration makes
            // structurally impossible: the cancelled fetch simply does not
            // write ([HomeLoadPhaseTransitions.settled] runs only under the
            // isActive guard). A fetch that merely raced a CONCURRENT fetch
            // on the mutex still completes under its own power and keeps
            // settling; a Failed phase set by the fetch's own failure arm
            // survives the settle (the former flag clear never touched
            // `error`).
            // (The going-online busy flag is not the fetch's to clear —
            // [OfflineModeManager] owns it and clears it at the ONLINE
            // emission, before this handshake's fetch even starts.)
            if (currentCoroutineContext().isActive) {
                _state.update { it.copy(loadPhase = HomeLoadPhaseTransitions.settled(it.loadPhase)) }
            }
            refreshMutex.unlock()
        }
        // On cancellation the CW side-effect is intentionally skipped: a fetch
        // cancelled mid-flight may have stale CW data — and after an identity
        // switch it would broadcast the PREVIOUS user's Continue Watching over
        // the new identity's widget store. Nothing between the finally and
        // here suspends, so cancellation does not abort this statement on its
        // own — the isActive guard is what skips it.
        if (currentCoroutineContext().isActive) {
            pendingCwSideEffect?.invoke()
        }
    }

    /**
     * Fire-and-forget refresh entry points whose job-replacement policy
     * lives here — the VM's event handlers do nothing but forward the
     * trigger (plus the scroll reset for [RefreshTrigger.Manual], the one
     * preamble piece that is a pure VM side effect).
     *
     *  * [Manual] / [PullToRefresh]: replace [refreshJob] with ONE job that
     *    runs the preamble, a forced fetch, then the periodic loop. Preamble
     *    policy (phase raise, content/error clear, discover-cache
     *    invalidation — the invalidation strictly happens-before the fetch)
     *    is refresher-owned; Manual additionally clears sections and lands in
     *    [HomeLoadPhase.ColdLoading] (the full-screen loader),
     *    PullToRefresh keeps content and lands in
     *    [HomeLoadPhase.InlineRefreshing] only.
     *  * [PrefsChanged]: replace [refreshJob] with a NON-forced fetch (the
     *    new query is what matters, not cache bypass) followed by the loop.
     *    Folding this fetch into the refresh job (rather than running it in
     *    the VM's prefs collector) lets a backgrounding cancel it and aligns
     *    it with every other trigger.
     *  * [UserDataChanged]: throttled silent refresh — forced for external
     *    pushes, non-forced for echoes of this device's own writes —
     *    see [HomeUserDataReactor.refreshAfterUserDataChange].
     *  * [UserSwitched] / [SignedOut]: identity-transition choreography —
     *    the SWR snapshot paint + outside-the-job fetch below, and the
     *    sign-out reset respectively.
     *  * [DiscoverEnabled]: standalone discover-only fetch — see [fetchDiscover].
     *  * [GoingOnline]: user-initiated offline→online transition — toggles
     *    manual offline (arming [OfflineModeManager.goingOnline]); the
     *    drain+fetch handshake itself runs in [observeOfflineMode] when the
     *    ONLINE emission lands.
     */
    fun request(trigger: RefreshTrigger) {
        when (trigger) {
            RefreshTrigger.Manual -> startForcedRefresh {
                _state.update {
                    it.withContentDropped(loadPhase = HomeLoadPhase.ColdLoading)
                }
                invalidateDiscoverCache()
            }
            RefreshTrigger.PullToRefresh -> startForcedRefresh {
                // The inline spinner over live content — the former
                // `isRefreshing = true, error = null` (content kept, the
                // full-screen loader untouched). Clearing the error rides
                // the phase write: a prior Failed variant is replaced. The
                // transition rule keeps a COLD/handshake loader up instead
                // of demoting it to the inline spinner (the phase is a
                // single value; the unconditional write here once flipped
                // isLoading false mid-loader — the R3 drift from the
                // 2026-11-17 regression analysis).
                _state.update {
                    it.copy(loadPhase = HomeLoadPhaseTransitions.onPullToRefresh(it.loadPhase))
                }
                invalidateDiscoverCache()
            }
            RefreshTrigger.PrefsChanged -> replaceRefreshJob {
                fetchOnce()
                periodicRefreshLoop()
            }
            RefreshTrigger.UserDataChanged -> userDataReactor.refreshAfterUserDataChange()
            RefreshTrigger.UserSwitched -> replaceTransitionJob { refreshForUserSwitch() }
            RefreshTrigger.SignedOut -> {
                // Sign-out is synchronous (no fetch): cancel the in-flight
                // transition job first — collectLatest-equivalent semantics
                // for a back-to-back identity change — then reset.
                transitionJob?.cancel()
                transitionJob = null
                refreshJob?.cancel()
                userDataReactor.cancelDeferralTimer()
                discoverJob?.cancel()
                discoverRows.cancelForIdentityChange()
                cancelSectionRefreshes()
                // The raced-sync bypass described sections this reset just
                // dropped — it must not outlive the identity that raced.
                lastFetchRacedPendingSync = false
                identityEpoch++
                _state.update {
                    it.withContentDropped(loadPhase = HomeLoadPhase.ColdLoading)
                }
            }
            RefreshTrigger.DiscoverEnabled -> fetchDiscover()
            RefreshTrigger.GoingOnline -> {
                // Going online is async (preference write → mode flip →
                // drain + fetch); the busy flag is the feedback. Its whole
                // lifecycle lives in the manager: the
                // toggle below arms it (direction: going online), and the
                // mode flow's ONLINE emission — or the manager's own
                // watchdog, if the preference write is lost — clears it.
                // External/auto flips never raise it. This branch only
                // toggles; [observeOfflineMode]'s reconnect handshake
                // (loader, drain, capped fetch) runs when the ONLINE
                // emission lands.
                offlineModeManager.toggleManualOffline()
            }
        }
    }

    /**
     * The single sanctioned way to mutate items inside the cached sections
     * from outside the fetch machinery — the VM's optimistic played/unplayed
     * container forwards here. Checks EVERY section, because the same item
     * can appear in several (e.g. Continue Watching and Latest in X) and
     * every visible card must flip together — but only a section actually
     * containing the id rebuilds (a whole-section remap would allocate the
     * whole home per quick-action toggle).
     * Keeps [HomeRefreshState.sections] single-writer: the VM folds
     * emissions, it never writes them.
     */
    fun patchItems(itemId: String, patch: (MediaItem) -> MediaItem) {
        _state.update { state ->
            state.copy(
                sections = state.sections.map { section ->
                    // The id can repeat WITHIN a section too, not just across
                    // sections — every occurrence must flip. The `none` scan is
                    // allocation-free, so non-containing sections still don't
                    // rebuild.
                    if (section.items.none { it.id == itemId }) {
                        section
                    } else {
                        section.copy(
                            items = section.items.map { item ->
                                if (item.id == itemId) patch(item) else item
                            },
                        )
                    }
                }
            )
        }
    }

    /**
     * Sign-in / user-switch choreography. Cancels any pending refresh job,
     * paints the persisted SWR snapshot, fetches OUTSIDE [refreshJob] — the
     * sign-in fetch must complete even if the app backgrounds mid-fetch
     * ([stop] cancels only [refreshJob]) — then restarts the periodic loop.
     *
     * Stale-while-revalidate paint: show the persisted snapshot (if any)
     * instead of clearing to empty. The empty+isLoading path drives a
     * full-screen loading box (DelayedLoadingScreen) that looks like the
     * splash screen re-appearing — so when cached content exists, show it
     * immediately and drop isLoading; the network fetch below revalidates
     * and overwrites. Only clear+load when there's genuinely nothing to
     * show.
     */
    private suspend fun refreshForUserSwitch() {
        refreshJob?.cancel()
        // Same for the user-data deferral timer — a pending flag armed for the
        // previous identity stays armed for the next start flush.
        userDataReactor.cancelDeferralTimer()
        // The raced-sync bypass is void here too: the snapshot painted below
        // belongs to the incoming identity, not the sections that raced the
        // drain.
        lastFetchRacedPendingSync = false
        identityEpoch++
        // An in-flight standalone discover fetch belongs to the previous
        // identity; letting it land would repopulate the just-cleared
        // discoverSections with the previous user's rows.
        discoverJob?.cancel()
        discoverRows.cancelForIdentityChange()
        // Same for the in-flight single-row refreshes — see
        // [cancelSectionRefreshes].
        cancelSectionRefreshes()
        val sectionPrefs = fetchInputs.sectionPrefs()
        val cachedSections = orderedCachedSections(sectionPrefs)
        // Same single-emission pairing as the fetch write: the SWR paint and
        // its fractions land together, so the painted CR row never flashes
        // the percent fallback ahead of the revalidating fetch.
        val cachedFractions = if (cachedSections != null) decodeBookProgressFractionsFor(cachedSections) else emptyMap()
        _state.update {
            if (cachedSections != null) {
                it.withContentDropped(
                    sections = cachedSections,
                    bookProgressFractions = cachedFractions,
                    // The SWR paint shows content with NOTHING spinning while
                    // the revalidation fetch below runs silently — the former
                    // `isLoading = false` paint (and its `error = null`: the
                    // Ready variant carries no failure).
                    loadPhase = HomeLoadPhase.Ready,
                )
            } else {
                it.withContentDropped(loadPhase = HomeLoadPhase.ColdLoading)
            }
        }
        fetchOnce()
        startPeriodicRefresh()
    }

    /**
     * Online→offline transition: drop the cached ONLINE sections + discover
     * rows + the *arr "Coming Soon" row (the offline home renders the offline
     * library instead). The *arr row rides the same drop as discover — its
     * cards route to Seerr/TMDB, unreachable offline, so a stale row would be
     * dead weight. Touches neither error nor spinners — mirrors the previous
     * inline clear, which also cleared the going-online spinner separately.
     */
    private fun dropOnlineContent() {
        // The raced-sync bypass is void: the pre-sync sections it described
        // are exactly the ones dropped here.
        lastFetchRacedPendingSync = false
        _state.update { it.withContentDropped(dropRecentlyGrabbed = true) }
    }

    /**
     * Raises the full-screen loader for the going-online handshake (the
     * post-toggle fetch renders behind it). Paired with
     * [clearFullScreenLoader], these are the only full-screen-loader phase
     * writes from outside the fetch machinery itself — routing them through
     * here keeps every [HomeLoadPhase.Handshaking] transition inside this
     * class.
     */
    private fun showFullScreenLoader() {
        _state.update { it.copy(loadPhase = HomeLoadPhase.Handshaking) }
    }

    /**
     * Force-clears the full-screen loader raised by [showFullScreenLoader]
     * — the going-online handshake clears it in its `finally` so a hung or
     * cancelled post-toggle fetch cannot leave it stuck on. The clear is the
     * shared settle rule: a [HomeLoadPhase.Failed] phase recorded by the
     * handshake's own fetch survives (the former clear never touched
     * `error`), so the hard-error screen outlives the loader it briefly
     * sat under.
     */
    private fun clearFullScreenLoader() {
        _state.update { it.copy(loadPhase = HomeLoadPhaseTransitions.settled(it.loadPhase)) }
    }

    /**
     * The going-online handshake's fetch: FORCED (the drain just changed
     * server state — a non-forced fetch could serve the 60-second
     * homeSectionsCache entry captured BEFORE the drain, re-showing an
     * episode just marked watched/unwatched offline; force bypasses both the
     * repo cache and the network-layer latest/similar caches) and CAPPED
     * ([GOING_ONLINE_TIMEOUT_MS] — a hung call must not park the handshake's
     * full-screen loader; on timeout we drop the result and the loader's
     * finally clears it). Returns false when the cap dropped the fetch; a
     * normal refresh / pull-to-refresh can still repopulate sections once
     * the network recovers.
     */
    private suspend fun cappedForcedFetch(): Boolean {
        bumpImageReloadEpoch()
        return withDeadlineMs(GOING_ONLINE_TIMEOUT_MS) { fetchOnce(force = true) } != null
    }

    /**
     * onStart: network re-check, stale fetch, periodic-loop start, then the
     * deferred user-data flush — in that ORDER. The stale-check and the loop
     * share ONE [refreshJob] (a bare scope.launch here was invisible to
     * [stop], so a fetch started at onStart kept running after an immediate
     * onStop); the loop continues in the same job once the (possible) stale
     * fetch lands. The deferred flush below REPLACES this job — its fetch
     * supersedes the stale-check.
     */
    fun start() {
        isAppInForeground = true
        replaceRefreshJob {
            offlineModeManager.checkNetworkAndAutoDetect()
            // The `home_refresh_cadence` verdict: MANUAL (null interval) skips
            // the automatic stale fetch too — pull-to-refresh is the only
            // refresh. Every other cadence keeps the shipped stale-on-start
            // check (the 60 s staleness threshold is a "is the painted data
            // cold" question, not a loop-pace question).
            val cadenceInterval = HomeFreshness.intervalMsFor(fetchInputs.refreshCadence())
            val now = clock.nowEpochMillis()
            if (cadenceInterval != null && now - lastRefreshTime >= HomeFreshness.REFRESH_INTERVAL_FOREGROUND_MS) {
                fetchOnce()
            }
            periodicRefreshLoop()
        }
        // A user-data change that arrived while backgrounded refreshes now —
        // bypassing the 60s stale check above, and bypassing the user-data
        // throttle too: the pending change predates the return to the screen
        // and the user is looking at it now. The pending flag is NOT cleared
        // before the fetch lands, so a stop() mid-fetch re-arms the flush for
        // the next onStart. Runs AFTER startPeriodicRefresh so the deferred
        // refresh's job (fetch + loop) replaces the bare periodic loop
        // instead of being cancelled by it. The reactor's flush is
        // latch-gated: without an armed pending change it is a no-op.
        userDataReactor.flushPendingUserDataChange()
    }

    /**
     * onStop: cancel the refresh job (forced fetch and/or loop), the
     * reactor's user-data deferral timer, and the standalone discover fetch,
     * and drop them. The identity-transition job is deliberately NOT
     * cancelled here — the sign-in fetch must survive an immediate
     * backgrounding (see [refreshForUserSwitch]); it dies with the scope /
     * is replaced by the next transition instead.
     */
    fun stop() {
        isAppInForeground = false
        refreshJob?.cancel()
        refreshJob = null
        userDataReactor.cancelDeferralTimer()
        discoverJob?.cancel()
        discoverJob = null
        // stop() cancels with NO replacement fetch, so the cancelled fetch's
        // guarded finally will not settle the phase — settle it here so a
        // backgrounded cold start doesn't sit on a stuck loader. A Failed
        // phase survives (the former clear never touched `error`).
        _state.update { it.copy(loadPhase = HomeLoadPhaseTransitions.settled(it.loadPhase)) }
    }

    /**
     * Resets the discover-sections TTL so the next fetch actually hits the
     * network. Called on user-initiated refresh — the custom Seerr rows ride
     * the forced home-sections fetch instead (the network layer's force acts
     * as their invalidation), and the fixed grid is what the gate
     * covers. WHEN is here (the manual-refresh preamble); the gate
     * itself lives on [HomeDiscoverSources].
     */
    private fun invalidateDiscoverCache() {
        discoverSources.invalidate()
    }

    /**
     * Discover-only fetch (pref- and TTL-gated), used when the user enables
     * Discover so rows appear before the next full refresh would pick them
     * up. Runs in [scope] outside the refresh mutex, but in a tracked,
     * replaceable [discoverJob] so [stop] and the identity transitions cancel
     * an in-flight fan-out instead of letting it run to completion abandoned.
     */
    private fun fetchDiscover() {
        discoverJob?.cancel()
        discoverJob = scope.launch { discoverSources.fetchDiscoverSections(fetchInputs.seerrPreferences()) }
    }

    /**
     * The dice affordance for one RANDOM-sorted Jellyfin discover row —
     * forwarded to [DiscoverRowsCoordinator.roll], which owns the whole roll
     * choreography (the repository's reroll owns the cache half; see the roll
     * protocol on `HomeFeed.rerollDiscoverRow`). Kept as a refresher
     * member so the VM's (and tests') surface is unchanged.
     */
    fun rollDiscoverRow(row: DiscoverRowConfig, onResult: (Boolean) -> Unit = {}) {
        discoverRows.roll(row, onResult)
    }

    /**
     * The edge-pull refresh of ONE section row — the section-scoped sibling of
     * the dice roll: fetch that row's source fresh (see
     * `HomeSectionsFetcher.refreshSection` for the per-type mapping) and patch
     * it in place, no full refresh, sibling rows untouched.
     *
     * Concurrency shape, deliberately different from the roll's: the fetch
     * runs UNDER [refreshMutex] (the roll runs outside it), so a full fetch
     * can never interleave its wholesale sections replace between this
     * refresh's fetch and patch — the single-writer discipline makes the
     * generation registry the rolls need unnecessary here. The cost: an
     * edge-pull arriving mid-full-refresh queues behind it (correct — the full
     * fetch's result supersedes the pre-pull rows this refresh was based on).
     * The in-flight guard is a CAS check-and-set on
     * [HomeRefreshState.refreshingSectionIds] inside `_state.update` (the
     * roll's pattern), so a second pull while the row's spinner is up is a
     * no-op.
     *
     * Outcome policy: a fresh row swaps in place (only `items` moves — the
     * keyed lazy list animates the change); `null` (the row's source emptied)
     * drops the row, matching the batch assembler's zero-items rule; failure
     * keeps the stale row (logged, silent — the user's content must not
     * vanish because a refetch failed). The merge pref rides along
     * (`prefs.mergeContinueWatchingAndNextUp`): a merged Continue Watching
     * row's refetch rebuilds the CW + Next Up fold, so a pull cannot swap
     * away — or drop — the row's Next Up half. A Continue Watching swap
     * updates the widget store under the mutex and defers the
     * broadcast/Watch-Next side effect past it, and a Continue Reading swap
     * or drop decodes its fractions for the same single emission as the
     * batch's — the shared [applySectionOutcome] choreography, the same
     * three rules [fetchOnce]'s write arm applies.
     *
     * Known (accepted) corner: a concurrent [patchItems] landing between this
     * refresh's sections read and write could be reverted by the write —
     * unlike the batch path, the optimistic item patches hold no mutex. The
     * window is one statement wide and the periodic fetch heals it.
     */
    fun refreshSectionRow(sectionId: String) {
        val section = _state.value.sections.firstOrNull { it.id == sectionId } ?: return
        if (offlineModeManager.isOffline) return
        if (!isEdgeRefreshableSection(section)) return
        // Check-and-set inside _state.update's CAS loop (the roll's pattern):
        // a concurrent state writer can't slip a second refresh for the same
        // row between the check and the set. `accepted` is ASSIGNED — not
        // or-ed — on every lambda run: MutableStateFlow.update re-runs the
        // lambda when its CAS fails, and the final run's verdict is the
        // committed outcome, so a stale run's `true` cannot survive a retry
        // that lost the race (two simultaneous pulls → exactly one accepts).
        var accepted = false
        _state.update { current ->
            accepted = sectionId !in current.refreshingSectionIds
            if (accepted) {
                current.copy(refreshingSectionIds = current.refreshingSectionIds + sectionId)
            } else {
                current
            }
        }
        if (!accepted) return
        sectionRefreshJobs[sectionId] = scope.launch {
            val startedAt = TimeSource.Monotonic.markNow()
            // Deferred CW side effect — captured under the mutex (where a CW
            // change is detectable), fired after it, mirroring [fetchOnce].
            var pendingCwSideEffect: (() -> Unit)? = null
            try {
                runCatchingRethrowingCancellation {
                    refreshMutex.lock()
                    try {
                        // Re-check under the lock: an offline flip racing the
                        // pull must not hit the server.
                        if (offlineModeManager.isOffline) return@runCatchingRethrowingCancellation
                        val prefs = fetchInputs.sectionPrefs()
                        homeFeed.refreshHomeSection(
                            section,
                            prefs.query,
                            mergeNextUpIntoContinueWatching = prefs.mergeContinueWatchingAndNextUp,
                            force = true,
                        )
                            .onSuccess { fresh ->
                                if (fresh != null) {
                                    // Single-index replacement — only the
                                    // matching section is rebuilt; the rest
                                    // are reused.
                                    val sections = _state.value.sections
                                    val index = sections.indexOfFirst { it.id == sectionId }
                                    val patched = if (index < 0) sections else sections.toMutableList().also { it[index] = fresh }
                                    // Swap arm of [applySectionOutcome] — the
                                    // batch fetch's single-emission CR pairing
                                    // and CW widget choreography, scoped to
                                    // THIS row: the fractions decode rides only
                                    // a CONTINUE_READING swap, and only a
                                    // swapped CONTINUE_WATCHING row can change
                                    // the widget's item set (a sibling swap
                                    // must not re-read the TOC cache or touch
                                    // the widget store).
                                    pendingCwSideEffect = applySectionOutcome(
                                        sections = patched,
                                        bookProgressFractions =
                                            if (section.type == HomeSectionType.CONTINUE_READING) {
                                                decodeBookProgressFractionsFor(patched)
                                            } else {
                                                null
                                            },
                                        continueWatching =
                                            if (section.type == HomeSectionType.CONTINUE_WATCHING) fresh.items else null,
                                    )
                                } else {
                                    // Drop arm of [applySectionOutcome] — the
                                    // row legitimately emptied (e.g. the
                                    // user finished everything in it), the
                                    // batch assembler renders nothing for an
                                    // empty source either. A CONTINUE_READING
                                    // drop pairs the fractions write with it
                                    // (same single-emission rule as the swap
                                    // above — the dropped books' stale fractions
                                    // must not outlive the row); a dropped
                                    // CONTINUE_WATCHING row deliberately passes
                                    // no items — the batch arm's empty-list
                                    // comparison (widget clear on a vanished
                                    // row) stays batch-only.
                                    // Single-index removal — same principle
                                    // as the swap arm, for the drop.
                                    val sections = _state.value.sections
                                    val index = sections.indexOfFirst { it.id == sectionId }
                                    val remaining = if (index < 0) sections else sections.toMutableList().also { it.removeAt(index) }
                                    applySectionOutcome(
                                        sections = remaining,
                                        bookProgressFractions =
                                            if (section.type == HomeSectionType.CONTINUE_READING) {
                                                decodeBookProgressFractionsFor(remaining)
                                            } else {
                                                null
                                            },
                                    )
                                }
                            }
                            .onFailure { e ->
                                // Keep the stale row: a failed refetch must not
                                // blank content the user is looking at. Silent
                                // (logged) — the edge spinner simply stops.
                                Log.w(
                                    SECTION_REFRESH_TAG,
                                    "Edge-pull refresh failed for ${section.id}: ${e.message}",
                                    e,
                                )
                            }
                    } finally {
                        refreshMutex.unlock()
                    }
                }
            } finally {
                // Flag + job cleanup, with the spin floor (see
                // [SECTION_REFRESH_MIN_SPIN_MS]) — NonCancellable so a cancelled
                // refresh (stop, identity change) still clears the flag: a stuck
                // flag would disable the row's pull forever. The floor itself is
                // skipped when the job WAS cancelled: the cleanup must not park
                // 500ms before the identity transition's fresh paint (or a new
                // pull on the same row) can proceed.
                val cancelled = !currentCoroutineContext().isActive
                withContext(NonCancellable) {
                    if (!cancelled) {
                        val remainingMs = SECTION_REFRESH_MIN_SPIN_MS - startedAt.elapsedNow().inWholeMilliseconds
                        if (remainingMs > 0) delay(remainingMs)
                    }
                    sectionRefreshJobs.remove(sectionId)
                    _state.update { it.copy(refreshingSectionIds = it.refreshingSectionIds - sectionId) }
                }
            }
            // Skipped on cancellation: an identity transition cancelled this
            // refresh precisely so the previous identity's refetch cannot
            // reach the new paint — its deferred CW broadcast must not either
            // (refreshContinueWatching is non-suspending, so cancellation
            // alone would not stop it; the guard does).
            if (currentCoroutineContext().isActive) {
                pendingCwSideEffect?.invoke()
            }
        }
    }

    /**
     * Identity-transition drain of the edge-pull refreshes (see
     * [sectionRefreshJobs]): cancel the in-flight row refreshes — their
     * finally clears the flags via [NonCancellable] — so the previous
     * identity's refetch cannot patch the incoming identity's freshly painted
     * row. Same shape as [DiscoverRowsCoordinator.cancelForIdentityChange].
     */
    private fun cancelSectionRefreshes() {
        sectionRefreshJobs.values.forEach { it.cancel() }
        sectionRefreshJobs.clear()
    }

    /**
     * The offline-mode mirror + transition policy, inlined from the VM's own
     * collector so every offline-shaped field of [HomeRefreshState] has one
     * writer. Reacts to ALL [OfflineModeManager.offlineMode] emissions
     * (app-start and external/auto changes included):
     *  * ONLINE → offline (any flavour): drop the cached online sections —
     *    the offline home renders the offline library instead. (The
     *    going-online busy flag is not this observer's to clear:
     *    [OfflineModeManager.goingOnline] cleared it at the ONLINE emission
     *    that preceded the flip, so there is nothing left to drop here even
     *    if the prior online fetch is still parked on the refresh mutex.)
     *  * offline → ONLINE (any flavour): run the reconnect handshake —
     *    full-screen loader, outbox drain, capped fetch. The user-initiated
     *    [RefreshTrigger.GoingOnline] path raised the manager-owned busy
     *    flag on its toggle, and the manager cleared it at this very ONLINE
     *    emission; external flips (nav ⋮ toggle from the app shell) and
     *    auto-detect reconnects run the same handshake: mirroring the field
     *    alone would leave the home sitting on dropped-empty sections until a
     *    manual refresh or the next periodic tick.
     */
    private fun observeOfflineMode() {
        scope.launch {
            offlineModeManager.offlineMode.collect { mode ->
                // Capture the previous mode before overwriting so transition
                // detection is stable across the rapid manual+auto+network
                // re-emissions a single toggle can produce.
                val previousMode = _state.value.offlineMode
                _state.update { it.copy(offlineMode = mode) }
                when {
                    previousMode == OfflineMode.ONLINE && mode != OfflineMode.ONLINE -> {
                        dropOnlineContent()
                    }
                    previousMode != OfflineMode.ONLINE && mode == OfflineMode.ONLINE -> {
                        // Offline → online: show the full-screen loader
                        // during the post-toggle fetch so the online branch
                        // doesn't flash blank between the mode flip and
                        // sections arriving. The loader MUST clear in
                        // finally — a bare after-the-fetch clear would leave
                        // it stuck on forever (and the user restarting the
                        // app to recover) whenever the handshake throws or is
                        // cancelled. (The busy flag needs no such rescue:
                        // the manager already cleared it at this emission.)
                        val handshakeEpoch = identityEpoch
                        showFullScreenLoader()
                        try {
                            // Let the playback outbox drain before fetching so
                            // Continue Watching / Next Up reflect the server's
                            // post-sync state. Without this the fetch can race
                            // the drain: CW would still list an episode the user
                            // marked unplayed offline, because the server hasn't
                            // processed the mark yet. The drain is fast on
                            // reconnect; on timeout we fetch anyway and the
                            // sync-complete path below re-syncs.
                            val drained = awaitOutboxDrained()
                            // The fetch raced a pending sync: whatever it
                            // paints is the PRE-sync server snapshot. Arm the
                            // throttle bypass so the drain's completion echo
                            // can refresh (see [lastFetchRacedPendingSync])
                            // even though this fetch just stamped the clock —
                            // unless an identity transition landed while we
                            // were parked on the drain: it reset the flag for
                            // the sections it dropped, and this fetch now
                            // paints for the new identity, which raced
                            // nothing.
                            lastFetchRacedPendingSync =
                                !drained && identityEpoch == handshakeEpoch
                            cappedForcedFetch()
                            if (!drained && awaitOutboxDrained()) {
                                // The sync landed while the loader was still
                                // up: refetch so the loader drops on post-sync
                                // content instead of the pre-sync snapshot the
                                // first fetch painted. The bypass flag stays
                                // armed until this refetch RUNS — a dropped
                                // refetch (cap timeout) leaves the painted
                                // sections pre-sync, so the drain's echo must
                                // keep its throttle bypass.
                                if (cappedForcedFetch()) {
                                    lastFetchRacedPendingSync = false
                                }
                            }
                            // On a very slow sync the re-await also times out;
                            // the still-armed bypass flag lets the drain's
                            // completion echo refresh silently when it lands.
                        } finally {
                            clearFullScreenLoader()
                        }
                    }
                }
            }
        }
    }

    /**
     * The port half of the reactor's flush (see
     * [HomeUserDataReactor.Port.launchUserDataRefresh]): replaces
     * [refreshJob] with the silent user-data fetch — the forced-fetch epoch
     * bump, [fetchOnce] with the reactor's at-execution-time force verdict
     * (the echo/push demotion + raced-sync override), the raced-sync bypass
     * clear at land ([lastFetchRacedPendingSync] — land-only, so a
     * cancelled fetch leaves it armed for the next echo), the reactor's
     * latch clears, then the periodic loop — ONE job so [stop] cancels them
     * together.
     */
    private fun launchUserDataRefresh(
        decideForce: () -> Boolean,
        onLanded: () -> Unit,
    ) {
        replaceRefreshJob {
            bumpImageReloadEpoch()
            val force = decideForce()
            fetchOnce(force = force)
            lastFetchRacedPendingSync = false
            onLanded()
            periodicRefreshLoop()
        }
    }

    /**
     * Replaces [refreshJob] with a forced fetch followed by the periodic
     * loop — the shared shape of manual refresh, pull-to-refresh, and the
     * user-data-change refresh. [preamble] runs first inside the new job
     * (spinner/clear state, discover-cache invalidation); fetch and loop
     * stay in ONE job so [stop] cancels them together.
     */
    /**
     * Advances [HomeRefreshState.imageReloadEpoch] — the one re-trigger for
     * visible images whose load failed earlier (MediaImage's reload-epoch
     * contract). Called at every forced-fetch entry point BEFORE the fetch so
     * the recovery never depends on the fetch succeeding; see the state
     * field's KDoc for the entry-point enumeration.
     */
    private fun bumpImageReloadEpoch() {
        _state.update { it.copy(imageReloadEpoch = it.imageReloadEpoch + 1) }
    }

    private fun startForcedRefresh(preamble: suspend () -> Unit = {}) {
        replaceRefreshJob {
            bumpImageReloadEpoch()
            preamble()
            fetchOnce(force = true)
            periodicRefreshLoop()
        }
    }

    private fun startPeriodicRefresh() {
        replaceRefreshJob { periodicRefreshLoop() }
    }

    /**
     * Cancels any in-flight [refreshJob] and replaces it with [block] in
     * [scope] — the one job-replacement choreography every trigger shares,
     * so each entry point below states only its own fetch/loop sequence.
     */
    private fun replaceRefreshJob(block: suspend () -> Unit) {
        refreshJob?.cancel()
        refreshJob = scope.launch { block() }
    }

    /**
     * The identity-transition counterpart of [replaceRefreshJob]: a new
     * [RefreshTrigger.UserSwitched] / [SignedOut] request cancels the
     * previous transition's handler mid-flight — the collectLatest
     * cancellation semantics the VM's HomeSession collector supplies.
     */
    private fun replaceTransitionJob(block: suspend () -> Unit) {
        transitionJob?.cancel()
        transitionJob = scope.launch { block() }
    }

    /**
     * The periodic home-refresh loop: sleep one jittered foreground interval,
     * skip while offline or when a fetch landed recently, then fetch. Runs
     * inside [refreshJob] so lifecycle ([stop]) cancels it together with any
     * forced fetch that preceded it in the same job.
     *
     * Foreground cadence unconditionally: a backgrounded interval once
     * existed here, but [stop] cancels [refreshJob] on backgrounding before
     * the loop ever sleeps through a tick, so the branch was unreachable —
     * and reading it suggested a background cadence policy that is not there.
     */
    private suspend fun periodicRefreshLoop() {
        while (true) {
            // The `home_refresh_cadence` pref, re-read every iteration so a
            // cadence change applies from the next tick: MANUAL (null) parks
            // the loop for good — only a new forced fetch (pull-to-refresh,
            // a trigger request) restarts it.
            val interval = HomeFreshness.intervalMsFor(fetchInputs.refreshCadence()) ?: return
            // ±10% jitter avoids synchronized refresh storms when multiple
            // devices hit the server on the same fixed mark.
            val jitter = (interval * 0.1f * (kotlin.random.Random.nextFloat() * 2f - 1f)).toLong()
            delay(interval + jitter)

            // Skip while device has no network: fetchOnce would no-op after
            // acquiring the refresh mutex anyway, so this avoids the mutex
            // churn and the lastRefreshTime bookkeeping.
            if (offlineModeManager.isOffline) continue

            val now = clock.nowEpochMillis()
            if (now - lastRefreshTime < HomeFreshness.MIN_REFRESH_INTERVAL_MS) continue

            // fetchOnce owns the single lastRefreshTime clock and stamps it on
            // every exit path (including the offline skip), so no re-stamp here.
            fetchOnce()
        }
    }

    /**
     * Reads the persisted SWR snapshot for [sectionPrefs] and orders it
     * for display, or null if nothing is cached / the cached sections are
     * empty. Shared by the user-switch paint ([refreshForUserSwitch]) and
     * the cold-open path in [fetchOnce].
     */
    private suspend fun orderedCachedSections(sectionPrefs: HomeSectionPrefs): List<HomeSection>? =
        runCatchingRethrowingCancellation { homeFeed.getCachedHomeSections(sectionPrefs.query) }
            .getOrNull()
            ?.takeIf { it.sections.isNotEmpty() }
            ?.let { cached ->
                orderHomeSections(
                    sections = cached.sections,
                    order = sectionPrefs.homeSectionOrder,
                    mergeContinueWatchingAndNextUp = sectionPrefs.mergeContinueWatchingAndNextUp,
                )
            }

    /**
     * Decodes the Continue Reading progress fractions for the sections about
     * to be painted — the shared step of the fetch write and the user-switch
     * SWR paint, so a painted CR row renders exact fractions immediately
     * instead of the percent fallback until the fetch's own emission lands.
     */
    private suspend fun decodeBookProgressFractionsFor(sections: List<HomeSection>): Map<String, Float> {
        val continueReading = sections.find { it.type == HomeSectionType.CONTINUE_READING }
            ?: return emptyMap()
        return bookTocCacheRepository.decodeBookProgressFractions(continueReading.items)
    }

    /**
     * The post-fetch choreography shared by [fetchOnce]'s batch arm and
     * [refreshSectionRow]'s single-row arm — one write, three shared rules:
     *  * (a) Continue Watching: a changed item set writes the widget store
     *    UNDER [refreshMutex], with the broadcast / TV Watch-Next refresh
     *    captured into the returned runner for the caller to fire after the
     *    mutex releases (a slow broadcast IPC or WorkManager enqueue must
     *    not hold the refresh lock — both callers' `pendingCwSideEffect`).
     *    The comparison input is the caller's: the batch arm always passes
     *    the row's current items (so a vanished row clears the widget), a
     *    single-row swap only a swapped Continue Watching row's, and a drop
     *    passes `null` — it deliberately leaves the widget store alone.
     *  * (b) Continue Reading: [sections] and their progress fractions land
     *    as ONE emission — never a two-step paint that flashes the percent
     *    fallback. The decode happens at the caller (the batch arm must
     *    decode BEFORE its roll-registry drain — the generation invariant;
     *    the single-row arm only for a CONTINUE_READING swap or drop), so
     *    `null` here leaves the current map untouched: a sibling-row write
     *    doesn't re-pair fractions that didn't change.
     *  * (c) drop-on-empty has no branch here — the batch assembler applies
     *    its zero-items rule upstream — but the single-row drop routes its
     *    write through this helper too, so rule (b) covers it identically.
     *
     * Must run under [refreshMutex] (both call sites hold it). The only
     * suspension point is the widget-store write itself — nothing may
     * separate the paired write from the side-effect capture. Returns the
     * deferred CW side effect, or null when the write has none.
     */
    private suspend fun applySectionOutcome(
        sections: List<HomeSection>,
        bookProgressFractions: Map<String, Float>? = null,
        curatedHero: List<CuratedHeroEntry>? = null,
        continueWatching: List<MediaItem>? = null,
    ): (() -> Unit)? {
        _state.update {
            it.copy(
                sections = sections,
                bookProgressFractions = bookProgressFractions ?: it.bookProgressFractions,
                curatedHero = curatedHero ?: it.curatedHero,
            )
        }
        if (continueWatching == null) return null
        val currentIds = continueWatching.map { it.id }.toSet()
        if (currentIds == lastContinueWatchingIds) return null
        lastContinueWatchingIds = currentIds
        widgetDataStore.setContinueWatching(continueWatching)
        return {
            // Push the CW change to the home-screen widget. The broadcaster
            // owns the explicit-component broadcast so no Android Context is
            // needed here.
            continueWatchingBroadcaster.refreshContinueWatching()
            // Refresh the Android TV "Watch Next" OS row so the system home
            // stays in sync with the user's progress. Worker is a no-op on
            // phones and respects its preference.
            if (fetchInputs.androidTvWatchNextEnabled()) {
                tvWatchNextScheduler.scheduleRefresh()
            }
        }
    }
}

/** What caused a refresh — decides the job-replacement policy in [HomeRefresher.request]. */
internal enum class RefreshTrigger {
    /** Menu refresh: [HomeLoadPhase.ColdLoading] (content dropped for the full-screen loader), discover cache invalidated, forced fetch. */
    Manual,
    /** Swipe-to-refresh: [HomeLoadPhase.InlineRefreshing] only (no content clear), discover cache invalidated, forced fetch. */
    PullToRefresh,
    /** Home-section preference diff: non-forced fetch with the new query, then loop restart. */
    PrefsChanged,
    /** Server UserDataChanged push: debounced, throttled, silent refresh (force per the echo demotion). */
    UserDataChanged,
    /**
     * Sign-in / user switch (from the HomeSession transitions collector):
     * SWR snapshot paint, fetch outside the refresh job, loop restart — see
     * [HomeRefresher.request].
     */
    UserSwitched,
    /** Sign-out: cancel pending refresh work (refresh, discover AND transition jobs) and reset to [HomeLoadPhase.ColdLoading] with the content dropped. */
    SignedOut,
    /** Discover newly enabled in prefs: standalone discover-only fetch outside the refresh mutex. */
    DiscoverEnabled,
    /**
     * User-initiated offline → online transition (the Go Online button):
     * toggles manual offline (arming [OfflineModeManager.goingOnline]);
     * the drain+fetch handshake runs in the offline-mode observer when the
     * ONLINE emission lands.
     */
    GoingOnline,
}

/**
 * The refresh-owned slice of the home UiState: everything the fetch
 * machinery writes. The VM folds this into its single UiState object (same
 * pattern as the SeerrRequestStateHolder fold) so the UI still observes one
 * state object. [loadPhase] starts [HomeLoadPhase.ColdLoading] — a cold home
 * screen shows the loading box until the first fetch resolves.
 */
@Immutable
internal data class HomeRefreshState(
    val sections: List<HomeSection> = emptyList(),
    /**
     * The plugin-curated hero billboards, resolved by the fetcher and
     * merged AHEAD of the local hero candidates at the screen (server order,
     * dedup by item id, curated wins). Cleared wherever the sections clear —
     * server-curated data must never outlive its fetch the way sections
     * don't (the SWR repaint deliberately doesn't restore it; the hero falls
     * back to its local pool until the revalidation lands).
     */
    val curatedHero: List<CuratedHeroEntry> = emptyList(),
    /**
     * Continue Reading progress bars, keyed by item id — decoded from the
     * book ticks encodings (see [com.raulshma.jellyplay.core.model.bookProgressFraction])
     * with exact page fractions where the TOC cache knows the page count.
     * Cleared wherever the sections that own the ids are cleared; a missing id
     * renders the percent fallback in the card.
     */
    val bookProgressFractions: Map<String, Float> = emptyMap(),
    /**
     * The load/refresh lifecycle as ONE mutually-exclusive phase — the sealed
     * migration of the former `isLoading`/`isRefreshing`/`error` flag trio
     * (see [HomeLoadPhase] for the replaced write sites and the
     * No-Content-flash invariant the sealed shape makes structural).
     */
    val loadPhase: HomeLoadPhase = HomeLoadPhase.ColdLoading,
    /** Non-blocking notice shown when some (not all) home sections failed to load. */
    val partialLoadError: Boolean = false,
    val discoverSections: Map<DiscoverSectionType, List<SeerrSearchItem>> = emptyMap(),
    /** Direct *arr "Recently Grabbed / Coming Soon" calendar row. */
    val recentlyGrabbed: List<SeerrSearchItem> = emptyList(),
    /**
     * Custom discover rows with a dice roll in flight (row ids) — drives the
     * dice icon's tumbling animation and the one-roll-per-row tap guard.
     * Cleared on completion AND failure (the finally in [rollDiscoverRow]).
     */
    val rollingDiscoverRowIds: Set<String> = emptySet(),
    /**
     * Section ids with an edge-pull refresh in flight (see
     * [refreshSectionRow]) — drives the row's edge spinner and the
     * one-refresh-per-row pull guard. Cleared on completion AND failure (the
     * finally in [refreshSectionRow]); cancelled wholesale on identity
     * transitions ([cancelSectionRefreshes]).
     */
    val refreshingSectionIds: Set<String> = emptySet(),
    /** Mirror of [OfflineModeManager.offlineMode]; transitions drive the policy in [HomeRefresher.observeOfflineMode]. */
    val offlineMode: OfflineMode = OfflineMode.ONLINE,
    /**
     * Monotonic counter bumped once per forced fetch, BEFORE the fetch runs
     * ([bumpImageReloadEpoch]) — entry points: [startForcedRefresh] (Manual,
     * PullToRefresh), [HomeUserDataReactor.flushPendingUserDataChange]'s
     * fetch (the silent user-data refresh, including the onStart deferred
     * flush) and [cappedForcedFetch]
     * (the going-online handshake). Not the per-row edge pulls, the periodic
     * loop, or the stale checks. The screen mirrors it into
     * [HomeUiState.imageReloadEpoch] and provides it as the core-ui
     * [com.raulshma.jellyplay.core.ui.image.LocalImageReloadEpoch], so image
     * composables whose loads failed earlier re-issue their requests on every
     * forced fetch. Refresh alone doesn't achieve that: a forced fetch of
     * unchanged data re-emits structurally-equal sections that conflate in
     * the state flow, and the image URL (a pure function of item id + width)
     * never changes, so without this counter a failed load has no retrigger.
     */
    val imageReloadEpoch: Long = 0L,
) {
    /**
     * The server fetch failed — the precondition for the implicit-offline
     * fallback (online mode + downloads present). Sections on screen do NOT
     * disqualify the fallback: they are the stale pre-failure snapshot, and
     * keeping them rendered would freeze Continue Watching / Next Up at
     * server data that cannot refresh. The offline collection gate in
     * [com.raulshma.jellyplay.feature.home.HomeViewModel] keys on this, and
     * the same gate folds it into
     * [com.raulshma.jellyplay.feature.home.HomeUiState.renderSource] via
     * [com.raulshma.jellyplay.feature.home.computeHomeRenderSource] — which
     * only keeps the online feed when downloads are confirmed absent (the
     * hard-error screen then owns the empty-sections corner via
     * [com.raulshma.jellyplay.feature.home.homeSurface]).
     */
    val fetchFailed: Boolean
        get() = loadPhase is HomeLoadPhase.Failed
}

/**
 * The narrow, UI-facing projection of [HomeRefreshState]: just the per-row
 * spinner mirrors — the edge-pull in-flight section ids and the dice-roll
 * in-flight row ids. Exposed by [HomeViewModel.refreshSpinners] so the
 * content rows can leaf-collect the two sets WITHOUT the rest of
 * [HomeRefreshState]: collecting the full state would re-invalidate every
 * row on every `sections` emission (in-place item patches included) — the
 * exact churn the leaf-collection split exists to remove. Derivation at the
 * row is set membership on these small sets.
 */
@Immutable
internal data class HomeRefreshSpinnerState(
    /**
     * Section ids with an edge-pull refresh in flight (see
     * [HomeRefresher.refreshSectionRow]) — the matching online row's edge
     * spinner. Mirrors [HomeRefreshState.refreshingSectionIds].
     */
    val refreshingSectionIds: Set<String> = emptySet(),
    /**
     * Custom discover rows with a dice roll in flight — the matching row's
     * dice icon tumbles while the re-fetch runs. Mirrors
     * [HomeRefreshState.rollingDiscoverRowIds].
     */
    val rollingDiscoverRowIds: Set<String> = emptySet(),
)

/**
 * The shared content-drop fold: the sections, the discover rows, and the
 * Continue Reading fractions clear TOGETHER — the fractions key into the
 * dropped sections' item ids, so a site clearing the sections can never
 * leave them behind. Call sites state only what differs: the painted
 * sections (empty on a clear, the SWR snapshot on user switch) and their
 * decoded fractions (empty by default — cleared with the sections; the SWR
 * repaint paints its own), the target load phase (default: the current one
 * untouched — the offline content drop changes neither spinners nor a
 * recorded failure, mirroring the former fold that touched neither flag),
 * and whether the *arr row rides the drop.
 */
private fun HomeRefreshState.withContentDropped(
    sections: List<HomeSection> = emptyList(),
    bookProgressFractions: Map<String, Float> = emptyMap(),
    loadPhase: HomeLoadPhase = this.loadPhase,
    dropRecentlyGrabbed: Boolean = false,
): HomeRefreshState = copy(
    sections = sections,
    discoverSections = emptyMap(),
    bookProgressFractions = bookProgressFractions,
    // Server-curated hero billboards clear with the sections that carry them.
    curatedHero = emptyList(),
    loadPhase = loadPhase,
    recentlyGrabbed = if (dropRecentlyGrabbed) emptyList() else this.recentlyGrabbed,
)

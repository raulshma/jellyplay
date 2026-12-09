package com.raulshma.jellyplay.feature.home

import com.raulshma.jellyplay.core.concurrency.runCatchingRethrowingCancellation
import com.raulshma.jellyplay.core.data.catalogue.EpisodeCatalogue
import com.raulshma.jellyplay.core.data.catalogue.NextEpisode
import com.raulshma.jellyplay.core.data.repository.ResolvedMediaRef
import com.raulshma.jellyplay.core.data.repository.UserDataContainer
import com.raulshma.jellyplay.core.data.repository.UserDataMutator
import com.raulshma.jellyplay.core.data.repository.OfflineRepository
import com.raulshma.jellyplay.core.data.repository.BookTocCacheRepository
import com.raulshma.jellyplay.core.data.repository.NoopBookTocCacheRepository
import com.raulshma.jellyplay.core.data.repository.PlaybackOutboxEntry
import com.raulshma.jellyplay.core.data.repository.HomeFeed
import com.raulshma.jellyplay.core.data.offline.OfflineModeManager
import com.raulshma.jellyplay.core.data.repository.SearchHistoryItem
import com.raulshma.jellyplay.core.data.download.DownloadIntake
import com.raulshma.jellyplay.core.data.download.DownloadOutcomeMessenger
import com.raulshma.jellyplay.core.data.download.QuickDownloadActions
import com.raulshma.jellyplay.core.ui.message.UiText
import com.raulshma.jellyplay.feature.home.generated.resources.Res
import com.raulshma.jellyplay.feature.home.generated.resources.home_discover_reroll_failed
import com.raulshma.jellyplay.feature.home.generated.resources.home_download_started
import com.raulshma.jellyplay.feature.home.generated.resources.home_download_start_failed
import com.raulshma.jellyplay.feature.home.generated.resources.home_series_download_queued
import com.raulshma.jellyplay.feature.home.generated.resources.home_watch_party_join_failed
import com.raulshma.jellyplay.core.ui.message.UserMessageBus
import com.raulshma.jellyplay.core.data.search.MediaSearchEngine
import com.raulshma.jellyplay.core.data.repository.SeerrRequestSupport
import com.raulshma.jellyplay.core.data.seerr.SeerrQuotaReader
import com.raulshma.jellyplay.core.data.seerr.SeerrRequestDelegate
import com.raulshma.jellyplay.core.data.seerr.SeerrRequestStateHolder
import com.raulshma.jellyplay.core.data.session.HomeSessionTransition
import com.raulshma.jellyplay.core.data.session.SessionIdentityProvider
import com.raulshma.jellyplay.core.data.util.ArtworkUrls
import com.raulshma.jellyplay.core.data.util.ImageUrlProvider
import com.raulshma.jellyplay.core.data.util.PhotoFolderChildUrlsStore
import com.raulshma.jellyplay.core.data.util.PhotoFolderPrefetcher
import com.raulshma.jellyplay.core.datastore.PreferencesEditor
import com.raulshma.jellyplay.core.datastore.appearance.AppearanceSlice
import com.raulshma.jellyplay.core.datastore.experimental.ExperimentalSlice
import com.raulshma.jellyplay.core.datastore.home.HomeDiscoverySlice
import com.raulshma.jellyplay.core.datastore.home.toSectionPrefs
import com.raulshma.jellyplay.core.datastore.playback.PlaybackSlice
import com.raulshma.jellyplay.core.data.repository.AuthRepository
import com.raulshma.jellyplay.core.model.UserInfo
import com.raulshma.jellyplay.core.model.ExperimentalFeature
import com.raulshma.jellyplay.core.model.HomeFreshness
import com.raulshma.jellyplay.core.model.HomeSection
import com.raulshma.jellyplay.core.model.HomeSectionPrefs
import com.raulshma.jellyplay.core.model.HomeSectionType
import com.raulshma.jellyplay.core.model.NewsletterBannerWindow
import com.raulshma.jellyplay.core.model.OfflineMediaItem
import com.raulshma.jellyplay.core.model.OfflineMode
import com.raulshma.jellyplay.core.model.MediaItem
import com.raulshma.jellyplay.core.model.PerformanceConfigResolver
import com.raulshma.jellyplay.core.model.performanceOverrides
import com.raulshma.jellyplay.core.model.seerr.SeerrPreferences
import com.raulshma.jellyplay.core.model.seerr.SeerrSearchItem
import com.raulshma.jellyplay.core.model.descriptor
import com.raulshma.jellyplay.core.ui.settingssearch.ResolvedSettingsItem
import com.raulshma.jellyplay.core.ui.settingssearch.SettingsSearchProvider
import com.raulshma.jellyplay.core.ui.settingssearch.settingsSearchResults
import com.raulshma.jellyplay.core.ui.viewmodel.JellyPlayViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.Flow
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.onSubscription
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.receiveAsFlow

/**
 * The dwell threshold: how long the user must sit on a rendered home
 * before the visit counts and [com.raulshma.jellyplay.core.datastore.home.HomeDiscoveryStore.setHomeLastVisitEpochMs]
 * stamps it. Internal so the VM test pins the duration and the virtual-time
 * advance.
 */
internal const val HOME_VISIT_STAMP_DWELL_MS = 10_000L

/** Milliseconds per day — the `home_new_badge_days` window's cutoff arithmetic. */
internal const val HOME_NEW_BADGE_WINDOW_MS_PER_DAY = 86_400_000L

/**
 * The `home_newsletter_window` WEEKENDS verdict, pure over the clock's
 * "today": Saturday or Sunday in the platform zone. The DEFAULT verdict is
 * the plugin gate's own flow, so this is the only new calendar read.
 */
internal fun isNewsletterWeekend(today: kotlinx.datetime.LocalDate): Boolean =
    today.dayOfWeek == kotlinx.datetime.DayOfWeek.SATURDAY ||
        today.dayOfWeek == kotlinx.datetime.DayOfWeek.SUNDAY


internal class HomeViewModel(
    private val episodeCatalogue: EpisodeCatalogue,
    private val userDataMutator: UserDataMutator,
    private val mediaSearchEngine: MediaSearchEngine,
    /** Read here only for the offline home's cached-layout mirror (see [offlineHomeGate]). */
    private val homeFeed: HomeFeed,
    private val imageUrlProvider: ImageUrlProvider,
    /** The item-level artwork resolver ([ArtworkUrls]) exposed read-side as [artwork]. */
    private val artworkUrls: ArtworkUrls,
    private val photoFolderPrefetcher: PhotoFolderPrefetcher,
    private val downloadIntake: DownloadIntake,
    private val quickDownloadActions: QuickDownloadActions,
    private val offlineRepository: OfflineRepository,
    /**
     * Local TOC cache — passed straight through to [offlineHomeGate] for the
     * offline Continue Reading row's page-exact progress bars (the online
     * row's twin lives on the refresher via [homeRefresherFactory]).
     */
    private val bookTocCacheRepository: BookTocCacheRepository = NoopBookTocCacheRepository(),
    private val offlineModeManager: OfflineModeManager,
    private val newsletterTriggerManager: HomeNewsletterGate,
    /**
     * The home feature's clock seam — the dwell timer's time read (the
     * refresher's throttle/TTL clock is the same bean; this VM now owns its
     * own read for the visit stamp, like it owns [offlineModeManager]).
     */
    private val clock: HomeClock,
    /** The five datastore stores bundled at construction — see [HomeStores]. */
    private val prefs: HomeStores,
    private val preferencesEditor: PreferencesEditor,
    private val seerrRequestDelegate: SeerrRequestDelegate,
    private val authRepository: AuthRepository,
    /**
     * The single owner of identity transitions (replaces this VM's own
     * previousUserId mirror). Drives the scroll reset + refresh routing in
     * init; `authRepository.currentUser` is still collected separately below
     * purely as the uiState.currentUser mirror.
     */
    private val homeSession: SessionIdentityProvider,
    private val userMessageBus: UserMessageBus,
    /**
     * The settings-search catalog, injected through the core/ui seam. The
     * binding itself lives in feature/settings (see its `SettingsSearchModule`)
     * and resolves at app level — this module keeps no dependency on
     * feature/settings, only on the core/ui interface.
     */
    private val settingsSearchProvider: SettingsSearchProvider,
    /**
     * The shortcut catalog, injected through the core/ui seam. The binding
     * lives in feature/shortcuts (its `DefaultShortcutCatalog`) and resolves
     * at app level — this module keeps no dependency on feature/shortcuts
     * (the SettingsSearchProvider precedent).
     */
    private val shortcutCatalog: com.raulshma.jellyplay.core.ui.navigation.ShortcutCatalog,
    /**
     * The construction seams for the two big sub-modules below: each factory
     * owns its module's pure-DI collaborators so they never surface on this
     * VM's constructor (otherwise a new refresher or sync-holder dependency
     * widens THIS interface by one parameter, and the test harness with it).
     */
    private val homeRefresherFactory: HomeRefresherFactory,
    private val syncStatusStateHolderFactory: HomeSyncStatusFactory,
    /**
     * The two series sheets' construction seam (see [HomeSheetsFactory]): the
     * holders' pure-DI collaborators land there instead of widening this
     * constructor — [SeriesEpisodeDownloads] lives there; the shared beans
     * ([episodeCatalogue], [downloadIntake], [userMessageBus],
     * [offlineRepository]) stay because this VM's body consumes them too.
     */
    private val homeSheetsFactory: HomeSheetsFactory,
    /**
     * The fetch+fold (see [HomeStatsCardLoader]): the non-admin-safe
     * played/unplayed/capped-runtime reads plus the admin+plugin upgrade.
     * Loaded only while the `home_stats_card` pref is on; a null return
     * hides the card silently.
     */
    private val statsCardLoader: HomeStatsCardLoader,
    /**
     * The TTL-cached genre read (see [HomeGenreRailCache]) — the VM-scoped
     * cache backing the genre rail's TTL mirror.
     */
    private val genreRailCache: HomeGenreRailCache,
    /**
     * The probe-gated presence read (see [HomePresenceChipsController]) —
     * the VM-scoped controller owning the probe-once verdict, the session
     * filter and the per-chip dismiss memory. VM-scoped like
     * [genreRailCache] so the memory dies with the home session.
     */
    private val presenceChipsController: HomePresenceChipsController,
    /** The request dialog's quota chip read; null (unwired tests) hides the chip. */
    private val quotaReader: SeerrQuotaReader? = null,
    /** Sonarr's manual-TVDB-match candidates; null leaves the match to manual entry. */
    private val requestSupport: SeerrRequestSupport? = null,
    /** Maintenance Mode state (Wave 3.5); null (unwired tests) hides the banner. */
    private val maintenanceRepository: com.raulshma.jellyplay.core.data.repository.MaintenanceRepository? = null,
    /** Library slice store — the Leaving Soon hide-watched flag rides the home query (Wave 4.3). */
    private val libraryStore: com.raulshma.jellyplay.core.datastore.library.LibraryStore? = null,
    /** Active-streams reads (Wave 4.4); null (unwired tests) parks the header pill hidden. */
    private val activeStreamsRepository: com.raulshma.jellyplay.core.data.repository.ActiveStreamsRepository? = null,
    /**
     * Resolved for its construction side effect (Wave 4.4): the cache-wipe
     * coordinator starts collecting the events stream + epoch compare on
     * init, so the home VM's construction is its start trigger.
     */
    @Suppress("unused") private val cacheInvalidationCoordinator: com.raulshma.jellyplay.core.data.repository.CacheInvalidationCoordinator? = null,
) : JellyPlayViewModel() {

    private val _uiState = stateFlow(HomeUiState())
    val uiState: StateFlow<HomeUiState> = _uiState.flow

    /**
     * Watch-party presence chips — deliberately OUT of [HomeUiState], the
     * search-query precedent (see [searchQuery]): the controller's poll
     * ([HomePresenceChipsController.poll]) writes this flow on the home
     * refresh cadence, and a whole-state write per tick would copy the
     * ~45-field [HomeUiState] — interleaving with the refresher's emissions
     * on the same StateFlow — for a value one row reads. The chip row
     * collects this flow at its own scope, so a tick that changes nothing
     * (the common case: [MutableStateFlow] dedupes on equality) recomposes
     * nothing and [HomeUiState] emits for real changes only.
     */
    private val _presenceChips = stateFlow<List<HomePresenceChip>>(emptyList())

    /** The presence chips' source of truth — collected at the chip row (see the KDoc for why this is not [HomeUiState]). */
    val presenceChips: StateFlow<List<HomePresenceChip>> get() = _presenceChips.flow

    /** Live sessions for the header Active Streams pill (Wave 4.4) — own flow, presence precedent. */
    private val _activeStreams = stateFlow<List<com.raulshma.jellyplay.core.model.LiveSession>>(emptyList())
    val activeStreams: StateFlow<List<com.raulshma.jellyplay.core.model.LiveSession>> get() = _activeStreams.flow

    /**
     * The header fold's memoized
     * [com.raulshma.jellyplay.core.ui.navigation.ShortcutSurfaceResolver] and
     * the gating snapshot it was built for (admin, offline): construction
     * allocates (the default `activeTopLevelRoutes` set), so the resolver is
     * rebuilt only when a gating fact changes — never per shortcuts emission.
     * The offline fact rides the key because the resolver takes it as a
     * constructor parameter too; both are booleans, so at most four instances
     * ever exist. Written only from the fold's collector (combine invokes its
     * transform sequentially), so plain vars suffice.
     */
    private var headerShortcutsResolver: com.raulshma.jellyplay.core.ui.navigation.ShortcutSurfaceResolver =
        com.raulshma.jellyplay.core.ui.navigation.ShortcutSurfaceResolver(
            catalog = shortcutCatalog,
            isAdmin = false,
            isOffline = false,
        )
    private var headerShortcutsResolverGating: Pair<Boolean, Boolean> = false to false

    private fun shortcutsResolverFor(isAdmin: Boolean, isOffline: Boolean): com.raulshma.jellyplay.core.ui.navigation.ShortcutSurfaceResolver {
        val gating = isAdmin to isOffline
        if (headerShortcutsResolverGating != gating) {
            headerShortcutsResolver = com.raulshma.jellyplay.core.ui.navigation.ShortcutSurfaceResolver(
                catalog = shortcutCatalog,
                isAdmin = isAdmin,
                isOffline = isOffline,
            )
            headerShortcutsResolverGating = gating
        }
        return headerShortcutsResolver
    }

    /**
     * The user's resolved header shortcuts (ordered, admin/offline-gated,
     * icon/label final) — deliberately OUT of [HomeUiState] (the
     * presence-chips precedent): the shortcuts store's slice + the admin flag
     * + the offline mode combine into a list only the dock's end capsule
     * reads, and folding it into the ~45-field state would copy the whole
     * aggregate on every unrelated shortcuts emission. The offline input is
     * narrowed to the boolean the resolver consumes (map + distinct off the
     * bag), so unrelated [HomeUiState] churn never re-runs this fold — the
     * same justification as keeping the fold out of the bag in the first
     * place. The resolution goes through the shared
     * [com.raulshma.jellyplay.core.ui.navigation.ShortcutSurfaceResolver]
     * (one owner for resolved-shortcuts-per-surface, same module as the fold
     * itself): this fold supplies the gating facts it owns — admin, offline —
     * and reads the header surface's list; no reachability input, the header
     * never consults it (the resolver's default models that posture — see
     * [shortcutsResolverFor] for why the resolver is memoized).
     */
    val headerShortcuts: StateFlow<List<com.raulshma.jellyplay.core.ui.navigation.ResolvedShortcut>> =
        combine(
            prefs.shortcuts.shortcuts,
            authRepository.currentUser,
            _uiState.flow
                .map { it.offlineMode != OfflineMode.ONLINE }
                .distinctUntilChanged(),
        ) { slice, user, isOffline ->
            shortcutsResolverFor(isAdmin = user?.isAdmin == true, isOffline = isOffline)
                .resolve(slice.definitions, slice.headerOrder, slice.overflowOrder)
                .header
        }
            .distinctUntilChanged()
            .stateIn(
                scope = scope,
                started = SharingStarted.WhileSubscribed(5_000),
                initialValue = emptyList(),
            )

    /**
     * Ids whose quick actions must flip to "Remove download" — completed
     * downloads ∪ series ids (a series card flips once any episode of it is
     * downloaded; REMOVE_DOWNLOAD then opens the delete-episodes sheet). Read
     * from the shared [QuickDownloadActions.downloadedIds] flow (same union
     * contract on [DownloadRepository.downloadCoverage])
     * that every quick-action host consumes — one eagerly-shared collector
     * serves all screens instead of a per-VM one. Collected unconditionally —
     * unlike [HomeUiState.offlineLibrary], which is gated to offline modes
     * because every download-progress tick re-invalidates it — because the
     * ONLINE home's action sheet needs this set too. The repository collapses
     * equal id sets, so transfers don't churn it.
     */
    val downloadedIds: StateFlow<Set<String>> = quickDownloadActions.downloadedIds

    /**
     * The home screen's pending-sync surface — outbox badge count, sync
     * details sheet entries and per-id metadata, the manual drain trigger and
     * the offline→online drain gate (handed to [HomeRefresher] below as its
     * `awaitOutboxDrained` seam). Core/data holder (see
     * [SyncStatusStateHolder]); re-exposed SearchViewModel-style so the
     * header/sheet call sites observe the same flows as before.
     */
    private val syncStatus = syncStatusStateHolderFactory.create(
        scope = scope,
        offlineModeManager = offlineModeManager,
    )

    /** Count of queued playback events — see [SyncStatusStateHolder.pendingSyncCount]. */
    val pendingSyncCount: StateFlow<Int> get() = syncStatus.pendingSyncCount

    /** Pending outbox rows for the sync details sheet — see [SyncStatusStateHolder.pendingSyncEntries]. */
    val pendingSyncEntries: StateFlow<List<PlaybackOutboxEntry>> get() = syncStatus.pendingSyncEntries

    /** Per-row resolved metadata for the sheet — see [SyncStatusStateHolder.pendingItemDetails]. */
    val pendingItemDetails: StateFlow<Map<String, ResolvedMediaRef>> get() = syncStatus.pendingItemDetails

    /** See [SyncStatusStateHolder.ensurePendingItemDetails]. */
    private fun ensurePendingItemDetails(itemIds: Collection<String>) =
        syncStatus.ensurePendingItemDetails(itemIds)

    /**
     * The section-preference mirrors, bundled in one [HomeSectionPrefs] value
     * so the prefs collector below diffs and adopts each emission with a
     * single comparison/assignment; the refresher consumes the snapshot
     * directly via [HomeFetchInputs.sectionPrefs].
     */
    private var sectionPrefs = HomeSectionPrefs()
    private var androidTvWatchNextEnabled = true
    private var seerrPreferences = SeerrPreferences()

    /**
     * The `home_refresh_cadence` mirror, owned by the prefs collector below
     * and re-read by the refresher per loop iteration through
     * [HomeFetchInputs.refreshCadence] — the same provider posture as the
     * mirrors above (a cadence change applies from the next loop tick
     * without rebuilding anything).
     */
    private var homeRefreshCadence = com.raulshma.jellyplay.core.model.HomeRefreshCadence.DEFAULT

    /**
     * The discover flag the refresher re-reads per fetch. Private mirror
     * owned by the prefs collectors below, like [seerrPreferences] —
     * NOT a read of the render state: `HomeUiState.discoverEnabled` is a
     * render field a screen reads, and letting the
     * refresher consume them made its fetch gating depend on uiState write
     * timing (the mirrors lag no hop and are written exactly where the
     * refresher's input changes).
     */
    private var discoverEnabled = false

    /** Saved home-list scroll anchor (see [ScrollPositionStore]); the VM's get/save/reset methods are delegates. */
    private val scrollPositionStore = ScrollPositionStore()

    /**
     * The home screen's entire refresh policy — fetch cadence, throttles,
     * mutex/job choreography, discover TTL, user-data-push deferral, the
     * offline transitions and the going-online handshake — behind one small
     * interface (see [HomeRefresher]). This VM keeps only the UI-shaped
     * orchestration: folding [HomeRefresher.state] into [HomeUiState] (the
     * collector below, same fold pattern as [SeerrRequestStateHolder]) and
     * the scroll resets on manual refresh and identity changes.
     *
     * Constructed through [homeRefresherFactory] (the construction seam that
     * owns its pure-DI collaborators); the per-call inputs are the preference
     * mirrors above, exposed as the read-only providers bundled in one
     * [HomeFetchInputs] so the mirrors stay owned by the prefs collector
     * in one place.
     */
    private val refresher = homeRefresherFactory.create(
        scope = scope,
        offlineModeManager = offlineModeManager,
        awaitOutboxDrained = syncStatus::awaitOutboxDrained,
        fetchInputs = HomeFetchInputs(
            sectionPrefs = { sectionPrefs },
            seerrPreferences = { seerrPreferences },
            discoverEnabled = { discoverEnabled },
            androidTvWatchNextEnabled = { androidTvWatchNextEnabled },
            refreshCadence = { homeRefreshCadence },
        ),
    )

    /**
     * The refresher's per-row spinner mirrors — the edge-pull
     * ([HomeRefreshState.refreshingSectionIds]) and dice-roll
     * ([HomeRefreshState.rollingDiscoverRowIds]) in-flight sets — narrowed
     * to one small value ([HomeRefreshSpinnerState]) for ROW-SCOPE leaf
     * collection (the `pendingSyncEntries` pattern): the read sites live in
     * the content rows, not the orchestrator, so a single-row refresh's
     * spin-up/data/spin-down emissions recompose only the matching row
     * instead of re-executing the ~510-line MainHomeContent body three
     * times. These two mirrors deliberately stay off the
     * [HomeUiState] fold — its whole-object copy made every spinner flip an
     * orchestrator-wide invalidation. Shared WhileSubscribed(5_000) (the
     * base-class default): the only consumers leaf-collect per row (the
     * spinner read in HomeContentSections), so the mapping needs to run only
     * while rows are composed — not on every refresher emission while home
     * is backgrounded or disposed.
     */
    val refreshSpinners: StateFlow<HomeRefreshSpinnerState> = stateIn(
        initial = HomeRefreshSpinnerState(),
        started = SharingStarted.WhileSubscribed(5_000),
        flow = refresher.state.map {
            HomeRefreshSpinnerState(
                refreshingSectionIds = it.refreshingSectionIds,
                rollingDiscoverRowIds = it.rollingDiscoverRowIds,
            )
        },
    )

    /**
     * The offline collection gate — when the home renders downloads — as one
     * module (see [OfflineHomeGate]): the gate flow, both gated collectors
     * and the render-source fold, behind a single [OfflineHomeGate.state]
     * flow. The refresher's load phase is its only input from the
     * refresh machinery.
     */
    private val offlineHomeGate = OfflineHomeGate(
        scope = scope,
        offlineMode = offlineModeManager.offlineMode,
        offlineRepository = offlineRepository,
        loadPhase = refresher.state.map { it.loadPhase },
        // The offline home's layout mirror: the cached online sections
        // the offline home reproduces filtered to downloads.
        // runCatchingRethrowingCancellation so a corrupt blob degrades to the
        // generic offline rows instead of crashing the gate collector, while a
        // cancelled read still propagates.
        homeLayoutProvider = {
            runCatchingRethrowingCancellation { homeFeed.getOfflineHomeLayout()?.sections.orEmpty() }
                .getOrDefault(emptyList())
        },
        bookTocCacheRepository = bookTocCacheRepository,
    )

    /**
     * The home search bar's entire state surface — live query, results slice,
     * active flag, recent history and the undo channel — behind one holder
     * (see [HomeSearchStateHolder]). The query/results/history/undo flows are
     * re-exposed directly (SearchViewModel style); only
     * [HomeSearchStateHolder.isSearchActive] is folded into [HomeUiState] by
     * the one collector in [init].
     */
    private val searchStateHolder = HomeSearchStateHolder(scope, mediaSearchEngine)

    /**
     * Read-only view of the live search query — see
     * [HomeSearchStateHolder.searchQuery] for why it is NOT part of uiState.
     */
    val searchQuery: StateFlow<String> get() = searchStateHolder.searchQuery

    /**
     * The results slice the search overlay renders — see
     * [HomeSearchStateHolder.searchState] for why it is NOT part of uiState.
     */
    val searchState: StateFlow<HomeSearchState> get() = searchStateHolder.searchState

    /** Recent searches for the active user — see [HomeSearchStateHolder.searchHistory]. */
    val searchHistory: StateFlow<List<SearchHistoryItem>> get() = searchStateHolder.searchHistory

    /** Recoverable-action snackbars — see [HomeSearchStateHolder.undoActions]. */
    val undoActions get() = searchStateHolder.undoActions

    /**
     * The one-shot new-section announcement — a STRUCTURAL event (the
     * union-added sections + the stamp closure), not display text: the VM has
     * no resource access, so the screen resolves the localized message and
     * action label when it maps this onto the undo channel's UndoableAction
     * shape. Emitted at most once per VM lifetime by the prefs collector's
     * announce-once gate ([maybeAnnounceNewSections]); the screen merges it
     * onto the same `UndoSnackbarOverlay` host as [undoActions]. The stamp
     * closures ride the event itself (button tap OR dismissal), so a session
     * that never renders the snackbar never stamps.
     */
    private val _sectionAnnouncements = Channel<HomeSectionAnnouncement>(Channel.BUFFERED)
    val sectionAnnouncements: Flow<HomeSectionAnnouncement> get() = _sectionAnnouncements.receiveAsFlow()

    /**
     * The enabled-set version this VM already announced — the in-memory
     * half of announce-once: the persisted [HomeDiscoverySlice.homeAnnouncedVersion]
     * stamp is the durable half, written by the snackbar's terminal callbacks.
     * Between emit and stamp the prefs flow can re-emit the same gate state
     * (any home pref change re-derives the slice); this guard keeps that burst
     * to ONE snackbar.
     */
    private var announcedSectionVersion: Int? = null

    /**
     * The announce-once gate, run on every home-prefs emission: announce
     * the version bump's union-added sections exactly when the user wants
     * announcements, the read's union actually contributed something, and the
     * persisted stamp hasn't caught up with the stored version yet. Emitting is
     * deliberately NOT stamping — the stamp happens when the snackbar's
     * lifecycle ends (button tapped or dismissed), so a headless session (the
     * snackbar never shown) leaves the gate armed.
     */
    private fun maybeAnnounceNewSections(home: HomeDiscoverySlice) {
        val storedVersion = home.enabledHomeSectionTypesVersion
        if (!home.homeNewSectionAnnouncements) return
        if (home.sectionsAddedByUnion.isEmpty()) return
        if (storedVersion <= home.homeAnnouncedVersion) return
        if (announcedSectionVersion == storedVersion) return
        announcedSectionVersion = storedVersion
        // Names in enum order — the descriptor table's displayNames are
        // joined by the SCREEN (which owns the localized template).
        val addedSections = HomeSectionType.entries.filter { it in home.sectionsAddedByUnion }
        val stampAnnounced: () -> Unit = {
            scope.launch { prefs.homeDiscovery.setHomeAnnouncedVersion(storedVersion) }
        }
        _sectionAnnouncements.trySend(
            HomeSectionAnnouncement(
                addedSections = addedSections,
                stampAnnounced = stampAnnounced,
            ),
        )
    }

    /**
     * Local settings search for the header search bar, delegated to the core/ui
     * pipeline with the injected [SettingsSearchProvider] (the feature/settings
     * catalog). Kept as a VM-exposed function — not a direct call from the
     * screen — so the provider seam is injected in exactly one place and JVM
     * tests can swap in a fake catalog. The pipeline resolves the catalog once
     * per collected subscription (the screen must not re-key its collector on
     * the query) and the internal debounce owns the cadence. The
     * Appearance-level "settings in home search" gate stays with the caller:
     * it simply doesn't collect when off.
     */
    fun settingsSearchResults(
        queries: Flow<String>,
    ): Flow<List<ResolvedSettingsItem>> =
        settingsSearchResults(queries, settingsSearchProvider)

    /**
     * The row id a tapped settings search hit deep-links to: the identity for
     * row items, and the owning group's FIRST MEMBER ROW id for a group-card
     * hit — the id the landing screen's expand/scroll/glow checks declare
     * (the hit's own route bakes the same id; the dispatch injects it through
     * this fold so the generic re-injection cannot clobber it with the group
     * id). VM-exposed like [settingsSearchResults] — the provider seam stays
     * injected in exactly one place.
     */
    fun settingsLandingRowId(itemId: String): String = settingsSearchProvider.landingRowId(itemId)

    /**
     * The photo-folder child-URL cache (see [PhotoFolderChildUrlsStore]).
     */
    private val photoFolderChildUrlsStore = PhotoFolderChildUrlsStore(scope, photoFolderPrefetcher)

    /**
     * Per-item slice of the store's cached folder-id → child-image-URLs map
     * ([PhotoFolderChildUrlsStore.childUrlsFor] — the fold lives on the store
     * now). Lets each photo-folder card collect only its own urls so a
     * prefetch merge (which produces a new Map reference) doesn't invalidate
     * the entire home body — only the one card whose urls changed.
     */
    fun photoFolderChildUrlsFor(itemId: String): Flow<List<String>> =
        photoFolderChildUrlsStore.childUrlsFor(itemId)

    /**
     * All users persisted for the current server. Backs the home app-bar quick
     * user switcher, which collects this flow directly (leaf-collected, like
     * `searchQuery`, rather than mirrored into [HomeUiState] — the mirror was
     * never read by the orchestrator and only churned uiState equality). The
     * underlying flow is DB-backed ([AuthRepository.currentServerUsers]) so
     * it's already populated after login — no extra fetch.
     */
    val currentServerUsers: StateFlow<List<UserInfo>> = authRepository.currentServerUsers

    /**
     * The offline home's advanced "delete downloaded episodes" sheet for a
     * series card — sheet state plus its four actions, behind one holder (see
     * [SeriesDeleteStateHolder]; the snapshot-before-dismiss invariant is
     * documented and pinned there). [onEvent] routes the sheet's events
     * straight to the holder's methods.
     *
     * Both series-sheet holders are constructed through [homeSheetsFactory]
     * (the [HomeRefresherFactory] pattern — see its KDoc).
     */
    private val sheets = homeSheetsFactory.create(scope)
    private val seriesDeleteStateHolder get() = sheets.seriesDelete

    /**
     * The series-delete sheet's state, leaf-collected by the tail-sheets
     * composable at its own scope — deliberately NOT folded into
     * [HomeUiState] (the presence-chips precedent): each sheet emission
     * (open, load sentinel, snapshot, per-season expand) would copy the
     * ~45-field bag and re-run the orchestrator while a modal sheet covers
     * the screen. Dismissal is the holder's own null write — no bag reset.
     */
    val seriesDeleteSheet: StateFlow<HomeSeriesDeleteState?> get() = seriesDeleteStateHolder.state

    /**
     * The series download sheet opened from a series card's quick-action
     * Download — the same `SeriesDownloadSheet` the media-detail screen hosts,
     * fed here from the [EpisodeCatalogue] seam instead of a detail session.
     * [onEvent] routes the sheet's callbacks straight to the holder's methods.
     */
    private val seriesDownloadStateHolder get() = sheets.seriesDownload

    /** The series-download sheet's state — see [seriesDeleteSheet]. */
    val seriesDownloadSheet: StateFlow<HomeSeriesDownloadState?> get() = seriesDownloadStateHolder.state

    /**
     * Encapsulates all Seerr request UI state (result, servers, loading, seasons).
     * SearchViewModel uses the same holder — this avoids Home duplicating that
     * logic inline. The holder's five StateFlows are folded into
     * [HomeUiState.seerrRequestState] below so the UI observes a single object.
     */
    private val seerrRequestStateHolder = SeerrRequestStateHolder(
        scope,
        seerrRequestDelegate,
        quotaReader = quotaReader,
        requestSupport = requestSupport,
        preferences = prefs.seerrPreferences.preferences,
    )

    /**
     * Process-foreground mirror for the presence-chip poll: combined
     * into the poll gate so the /Sessions + SyncPlay cadence stops while the
     * app is backgrounded, and the gate re-emission on re-entry restarts the
     * loop with an immediate poll before the cadence resumes. Defaults to
     * true — the lifecycle seam never fires where the platform has no
     * process lifecycle (JVM tests, desktop), so the poll runs ungated there,
     * exactly as before.
     */
    private val _homeForeground = stateFlow(true)

    /**
     * Removal handle for the process-lifecycle registration below, or null
     * where the platform has no process lifecycle — see
     * [registerHomeProcessLifecycle] (the seam owning the
     * ProcessLifecycleOwner observer).
     */
    private var processLifecycleRemoval: (() -> Unit)? = null

    init {
        // App foreground/background → refresher start/stop. The seam
        // registers against the platform process lifecycle where one exists
        // and silently no-ops otherwise (e.g. JVM unit tests) — best-effort
        // like the runCatching guard, so construction never crashes.
        processLifecycleRemoval = registerHomeProcessLifecycle(
            onStart = {
                _homeForeground.set(true)
                // Order matters inside start(): network check → stale fetch → loop
                // start → deferred user-data flush. See HomeRefresher.start.
                refresher.start()
            },
            onStop = {
                _homeForeground.set(false)
                refresher.stop()
            },
        )

        launch {
            // uiState.currentUser mirror only — the refresh/scroll routing on
            // identity changes moved to the HomeSession collector below.
            authRepository.currentUser.collect { user ->
                _uiState.update { it.copy(currentUser = user) }
            }
        }

        // Maintenance Mode mirror (Wave 3.5): the banner message folds off
        // the repository state; the repository refreshes on SSE transitions.
        maintenanceRepository?.let { maintenance ->
            launch { maintenance.refresh() }
            launch {
                maintenance.state.collect { state ->
                    val message = state.message.takeIf { state.active && it.isNotBlank() }
                    _uiState.update { it.copy(maintenanceBannerText = message) }
                }
            }
        }

        // ── Visit memory ─────────────────────────────────────────────
        // The badge predicate compares arrivals against the PREVIOUS visit,
        // so the pre-stamp value is read exactly once per home session —
        // first() over the store flow, BEFORE the dwell timer below can
        // write its own stamp. A live flow would let this session's stamp
        // (~10s after content-ready) clear every NEW badge it just showed.
        launch {
            val lastVisit = prefs.homeDiscovery.homeDiscovery
                .map { it.homeLastVisitEpochMs }
                .first()
            _uiState.update { it.copy(homeLastVisitEpochMs = lastVisit) }
        }

        // The dwell timer: once home content is actually rendered (sections
        // present, loader down), sit for [HOME_VISIT_STAMP_DWELL_MS], then
        // stamp "visited now". At most once per home session (the collector
        // completes after the stamp); a fresh entry to home is a fresh VM and
        // re-arms it. Leaving home before the dwell elapses cancels the
        // delay — a glance is not a visit, and nothing is stamped.
        launch {
            _uiState.flow
                .map { it.sections.isNotEmpty() && !it.isLoading }
                .distinctUntilChanged()
                .filter { it }
                .first()
            delay(HOME_VISIT_STAMP_DWELL_MS)
            prefs.homeDiscovery.setHomeLastVisitEpochMs(clock.nowEpochMillis())
        }

        launch {
            // Identity-change routing is owned by HomeSession (the single
            // detector; this VM keeps no previousUserId mirror over
            // currentUser).
            //
            // `transitions` replays its latest emission, so a sign-in that
            // happened before this VM existed is delivered to this collector
            // directly. The subscribe-first-then-check handshake below still
            // covers the never-transitioned start state (fresh install /
            // signed out), where nothing exists to replay and reading BEFORE
            // subscribing could miss a transition emitted between the read
            // and the subscription (home stuck on the spinner). The collector
            // signals via [onSubscription] + a [CompletableDeferred] that it
            // is live, and only then does the fallback read run. A sign-in
            // racing the handshake may trigger both the transition handler
            // and the fallback refresh — the refresher coalesces them through
            // its transition-job replacement, so that overlap is benign.
            val subscribed = CompletableDeferred<Unit>()
            launch {
                // collectLatest-shaped routing: the refresher's
                // UserSwitched/SignedOut handlers replace (and cancel) the
                // previous identity transition's in-flight work, so a
                // transition arriving mid-refresh cancels the stale handler
                // instead of queueing behind it.
                homeSession.transitions
                    .onSubscription { subscribed.complete(Unit) }
                    .collectLatest { transition ->
                        when (transition) {
                            HomeSessionTransition.SignedIn,
                            is HomeSessionTransition.UserSwitched,
                            is HomeSessionTransition.ServerSwitched -> {
                                resetHomeScrollPosition()
                                // SWR snapshot paint, sign-in fetch outside
                                // the refresh job, loop restart — all refresh
                                // policy lives in the refresher.
                                refresher.request(RefreshTrigger.UserSwitched)
                            }
                            is HomeSessionTransition.SignedOut -> {
                                resetHomeScrollPosition()
                                refresher.request(RefreshTrigger.SignedOut)
                            }
                        }
                    }
            }
            subscribed.await()
            if (homeSession.currentIdentity() != null) {
                resetHomeScrollPosition()
                refresher.request(RefreshTrigger.UserSwitched)
            }
            // No join() on the collector: it never completes (hot flow for the
            // VM's lifetime), and structured concurrency already keeps this
            // coroutine from completing while the child collector runs.
        }

        // Leaving Soon hide-watched flips re-stamp the query flag and refetch
        // (Wave 4.3); the main collector applies the same flag on its reads.
        libraryStore?.let { store ->
            launch {
                store.library
                    .map { it.mediaTagConfig.leavingSoonHideWatched }
                    .distinctUntilChanged()
                    .collect { hideWatched ->
                        if (sectionPrefs.query.leavingSoonHideWatched != hideWatched) {
                            sectionPrefs = sectionPrefs.copy(
                                query = sectionPrefs.query.copy(leavingSoonHideWatched = hideWatched),
                            )
                            refresh()
                        }
                    }
            }
        }

        launch {
            var hasSeenHomePreferences = false
            var lastNewBadgeDays: Int? = null
            var cachedNewBadgeCutoff = Long.MIN_VALUE
            combine(
                prefs.homeDiscovery.homeDiscovery
                    // homeLastVisitEpochMs is read once at session start (:662);
                    // the 10s dwell stamp writes it back and must not re-fold HomeUiState.
                    .map { it.copy(homeLastVisitEpochMs = 0L) }
                    .distinctUntilChanged(),
                prefs.appearance.appearance
                    .map { appearance ->
                        AppearanceUiState(
                            dynamicTheming = appearance.dynamicTheming,
                            oledMode = appearance.oledMode,
                            colorStyle = appearance.colorStyle,
                            accentColorSwatch = appearance.accentColorSwatch,
                            backdropBlur = PerformanceConfigResolver.resolve(
                                level = appearance.performanceLevel,
                                reduceMotionEnabled = appearance.reduceMotionEnabled,
                                overrides = appearance.performanceOverrides(),
                            ).backdropBlur,
                            pullToRefreshEnabled = appearance.pullToRefreshEnabled,
                        )
                    }
                    .distinctUntilChanged(),
                prefs.experimental.experimental
                    .map { ExperimentalFeature.HOME_CARD_CLIPPING in it.enabledExperimentalFeatures }
                    .distinctUntilChanged(),
                prefs.playback.playback
                    .map { it.androidTvWatchNextEnabled }
                    .distinctUntilChanged(),
            ) { home, appearance, cardClipping, watchNextEnabled ->
                HomePrefs(home, appearance, cardClipping, watchNextEnabled)
            }.collect { prefs ->
                // The shared slice→prefs mapping (the store's commands read
                // through the same function) — no hand-copied field list here.
                val baseSectionPrefs = prefs.home.toSectionPrefs()
                val newSectionPrefs = libraryStore?.let { store ->
                    baseSectionPrefs.copy(
                        query = baseSectionPrefs.query.copy(
                            leavingSoonHideWatched = store.library.value.mediaTagConfig.leavingSoonHideWatched,
                        ),
                    )
                } ?: baseSectionPrefs
                val homeSectionPrefsChanged = hasSeenHomePreferences && newSectionPrefs != sectionPrefs

                hasSeenHomePreferences = true
                sectionPrefs = newSectionPrefs
                androidTvWatchNextEnabled = prefs.androidTvWatchNextEnabled
                homeRefreshCadence = prefs.home.homeRefreshCadence
                // The NEW-badge window cutoff: anchored at session start and
                // recomputed only when homeNewBadgeDays changes, so unrelated
                // preference edits do not churn HomeUiState every millisecond.
                val badgeDays = prefs.home.homeNewBadgeDays
                if (lastNewBadgeDays != badgeDays) {
                    lastNewBadgeDays = badgeDays
                    cachedNewBadgeCutoff = clock.nowEpochMillis() -
                        badgeDays * HOME_NEW_BADGE_WINDOW_MS_PER_DAY
                }
                val newBadgeCutoff = cachedNewBadgeCutoff
                _uiState.update { it.copy(
                    homeMode = prefs.home.homeMode,
                    appearance = prefs.appearance,
                    // The resume-row overlay mirror (quick-action toggle
                    // resolution reads it; the same snapshot the section
                    // query rides).
                    hiddenCwItemIds = prefs.home.hiddenCwItemIds,
                    homeHeroEnabled = prefs.home.homeHeroEnabled,
                    homeHeroStyle = prefs.home.homeHeroStyle,
                    homeHeroSlideshowIntervalSec = prefs.home.homeHeroSlideshowIntervalSec,
                    homeBackdropEnabled = prefs.home.homeBackdropEnabled,
                    showClock = prefs.home.showClockOnHome,
                    showSettingsInHomeSearch = prefs.home.showSettingsInHomeSearch,
                    hideTopHeaderOnScroll = prefs.home.hideTopHeaderOnScroll,
                    homeGreetingEnabled = prefs.home.homeGreetingEnabled,
                    homeHideSeeAll = prefs.home.homeHideSeeAll,
                    homeCardScale = prefs.home.homeCardScale,
                    homeCardCornerRadius = prefs.home.homeCardCornerRadius,
                    homeShowModeSwitch = prefs.home.homeShowModeSwitch,
                    homeClockShowDate = prefs.home.homeClockShowDate,
                    homeAlwaysShowUserSwitcher = prefs.home.homeAlwaysShowUserSwitcher,
                    homeCwProgressStyle = prefs.home.homeCwProgressStyle,
                    homeRowsAnimations = prefs.home.homeRowsAnimations,
                    homeOpaqueDock = prefs.home.homeOpaqueDock,
                    continueWatchingClickBehavior = prefs.home.continueWatchingClickBehavior,
                    // Stats + genre render gates — the same snapshot the fetch collectors below read.
                    statsCardEnabled = prefs.home.homeStatsCard,
                    genreRailEnabled = prefs.home.homeGenreRail,
                    // Focus render gates — the TV focus-backdrop and the
                    // wide-card trickplay peek, same snapshot posture.
                    focusBackdropEnabled = prefs.home.homeFocusBackdrop,
                    trickplayPreviewEnabled = prefs.home.homeTrickplayPreview,
                    // The QoL wave-3 mirrors: the render knobs the screen and
                    // rows read (cadence / newsletter window / presence poll
                    // ride their own collectors below, not the render state).
                    homePreSectionOrder = prefs.home.homePreSectionOrder,
                    homeNewBadgeSections = prefs.home.homeNewBadgeSections,
                    homeHeroIdleRotationMs = prefs.home.homeHeroIdleRotationMs,
                    heroScrollDefer = prefs.home.heroScrollDefer,
                    homeHeroRandomStart = prefs.home.homeHeroRandomStart,
                    homeDiscoverPattern = prefs.home.homeDiscoverPattern,
                    homeMyMediaColumns = prefs.home.homeMyMediaColumns,
                    homeStatsMetrics = prefs.home.homeStatsMetrics,
                    homeNewBadgeCutoffEpochMs = newBadgeCutoff,
                    homeRowUnwatchedCounters = prefs.home.homeRowUnwatchedCounters,
                    homeSearchResultsHeightDp = prefs.home.homeSearchResultsHeightDp,
                    homeTrickplayPeekMs = prefs.home.homeTrickplayPeekMs,
                    experimentalCardClippingEnabled = prefs.experimentalCardClippingEnabled,
                    // The section-config sheet's mirrors, likewise one slice.
                    sectionConfig = SectionConfigState(
                        enabledHomeSectionTypes = prefs.home.enabledHomeSectionTypes,
                        homeSectionOrder = prefs.home.homeSectionOrder,
                        libraryHomeSectionOverrides = prefs.home.libraryHomeSectionOverrides,
                        discoverRows = prefs.home.discoverRows,
                    ),
                    offlineSectionPrefs = OfflineHomeSectionPrefs(
                        continueWatchingEnabled = HomeSectionType.CONTINUE_WATCHING in prefs.home.enabledHomeSectionTypes,
                        continueReadingEnabled = HomeSectionType.CONTINUE_READING in prefs.home.enabledHomeSectionTypes,
                        nextUpEnabled = HomeSectionType.NEXT_UP in prefs.home.enabledHomeSectionTypes,
                        enabledSectionTypes = prefs.home.enabledHomeSectionTypes,
                        libraryOverrides = prefs.home.libraryHomeSectionOverrides,
                        hiddenCwItemIds = prefs.home.hiddenCwItemIds,
                        nextUpExcludedSeriesIds = prefs.home.nextUpExcludedSeriesIds,
                        mergeCwAndNextUp = prefs.home.mergeContinueWatchingAndNextUp,
                        sectionOrder = prefs.home.homeSectionOrder,
                        nextUpRewatching = prefs.home.nextUpRewatching,
                        nextUpMaxDays = prefs.home.nextUpMaxDays,
                    ),
                ) }

                // Run the announce-once gate against the freshly loaded
                // home prefs (after the state fold, so the announcement never
                // races the first render).
                maybeAnnounceNewSections(prefs.home)

                if (homeSectionPrefsChanged) {
                    refresher.request(RefreshTrigger.PrefsChanged)
                }
            }
        }

        launch {
            prefs.seerrPreferences.preferences.collect { seerrPrefs ->
                val wasEnabled = discoverEnabled
                seerrPreferences = seerrPrefs
                val nowEnabled = seerrPrefs.enabled && seerrPrefs.discoverEnabled
                discoverEnabled = nowEnabled
                _uiState.update { it.copy(discoverEnabled = nowEnabled) }
                if (nowEnabled && !wasEnabled) {
                    refresher.request(RefreshTrigger.DiscoverEnabled)
                }
            }
        }

        // Fold the offline gate's state slice into HomeUiState (same fold
        // pattern as the refresher collector below): the render-source
        // decision, the offline library, and the offline episodes. The gate
        // module owns the collectors and the fold's inputs; the VM only
        // mirrors emissions into the single state object.
        launch {
            offlineHomeGate.state.collect { offline ->
                _uiState.update {
                    it.copy(
                        renderSource = offline.renderSource,
                        offlineLibrary = offline.offlineLibrary,
                        offlineEpisodes = offline.offlineEpisodes,
                        offlineLayoutSections = offline.cachedLayout,
                        offlineBookProgressFractions = offline.bookProgressFractions,
                    )
                }
            }
        }

        launch {
            // The banner's own pref ANDs the gate's weekday window logic: the
            // digest stays configurable in notification settings, this hides
            // only the home banner. The `home_newsletter_window` pref
            // qualifies that AND: DEFAULT keeps the gate's weekday verdict,
            // ALWAYS drops it (the banner shows every day the issue is due),
            // WEEKENDS replaces it with a Sat/Sun check off the VM clock.
            combine(
                newsletterTriggerManager.shouldShowBanner(),
                prefs.homeDiscovery.homeDiscovery
                    .map { it.homeNewsletterBannerEnabled to it.homeNewsletterWindow }
                    .distinctUntilChanged(),
            ) { gateAllows, (prefAllows, window) ->
                when (window) {
                    NewsletterBannerWindow.DEFAULT -> gateAllows && prefAllows
                    NewsletterBannerWindow.ALWAYS -> prefAllows
                    NewsletterBannerWindow.WEEKENDS -> prefAllows && isNewsletterWeekend(clock.today())
                }
            }
                .collect { showBanner ->
                    _uiState.update { it.copy(newsletterBannerVisible = showBanner) }
                }
        }

        // ── Personal stats card ──────────────────────────────────────
        // Loaded ONLY while the `home_stats_card` pref is on and a user is
        // signed in (the identity flow re-runs the load on user switches —
        // the user-scoped clients swap underneath). A failed load resolves
        // to null inside the loader: the card hides silently, never errors.
        // The gate spine ([HomeFeatureGate]) owns the dedupe + the
        // cancel-and-restart collector; this site owns only the combine and
        // the load→bag-write effect.
        HomeFeatureGate(
            scope,
            combine(
                prefs.homeDiscovery.homeDiscovery
                    .map { it.homeStatsCard }
                    .distinctUntilChanged(),
                authRepository.currentUser.distinctUntilChanged(),
            ) { enabled, user -> StatsCardTrigger(enabled, user) },
        ) { trigger ->
            val data = if (trigger.enabled && trigger.user != null) {
                statsCardLoader.load(userId = trigger.user.id, isAdmin = trigger.user.isAdmin)
            } else {
                null
            }
            _uiState.update { it.copy(statsCard = data) }
        }

        // ── Genre quick-access rail ──────────────────────────────────
        // Online-only suppression, the home feed's own posture: the chips
        // load only for an online mode with rendered sections, and an
        // offline emission CLEARS them (the online-feed mount gate is the
        // second belt; this keeps the state honest for any reader). The TTL
        // cache answers repeat triggers without refetching; the user id is
        // part of the trigger AND the cache key, so a user switch reloads
        // (the signed-in client bean swaps underneath — the identity-aware
        // TtlCache contract).
        HomeFeatureGate(
            scope,
            combine(
                prefs.homeDiscovery.homeDiscovery
                    .map { it.homeGenreRail }
                    .distinctUntilChanged(),
                _uiState.flow.map { it.sections.isNotEmpty() }.distinctUntilChanged(),
                offlineModeManager.offlineMode
                    .map { it == OfflineMode.ONLINE }
                    .distinctUntilChanged(),
                authRepository.currentUser.map { it?.id }.distinctUntilChanged(),
                prefs.homeDiscovery.homeDiscovery
                    .map { it.homeGenreRailLimit }
                    .distinctUntilChanged(),
            ) { enabled, hasSections, online, userId, limit ->
                GenreRailTrigger(enabled, hasSections, online, userId, limit)
            },
        ) { trigger ->
            val chips = if (
                trigger.enabled && trigger.hasSections && trigger.online && trigger.userId != null
            ) {
                genreRailCache.genres(trigger.userId, limit = trigger.limit)
            } else {
                emptyList()
            }
            _uiState.update { it.copy(genreChips = chips) }
        }

        // ── Watch-party presence chips ───────────────────────────────
        // The gate flows fold into [PresenceGate] here; the poll itself —
        // the cadence loop AND the probe-once/session-filter/dismiss memory
        // it serves — lives on the controller ([HomePresenceChipsController.poll]),
        // so the split-brain (cadence in the VM, policy in the controller)
        // is closed. The websocket `Sessions` push was rejected because the
        // shared socket is connect-on-demand infrastructure (SyncPlay joins,
        // admin dashboard, cast) and is NOT connected while home shows — the
        // controller's KDoc records the decision. The FIRST poll of a
        // session is also the /Sessions capability probe (probe-once,
        // hide-forever — inside the controller). The default-off pref means
        // the loop never runs (and never probes) until the user opts in.
        presenceChipsController.poll(
            scope,
            combine(
                prefs.homeDiscovery.homeDiscovery
                    .map { it.homePresenceChips }
                    .distinctUntilChanged(),
                authRepository.currentUser.map { it?.id }.distinctUntilChanged(),
                offlineModeManager.offlineMode
                    .map { it == OfflineMode.ONLINE }
                    .distinctUntilChanged(),
                _homeForeground.flow,
                prefs.homeDiscovery.homeDiscovery
                    .map { it.homePresenceChipsLimit to it.homePresencePollSeconds }
                    .distinctUntilChanged(),
            ) { enabled, userId, online, foreground, (limit, pollSeconds) ->
                PresenceGate(enabled, userId, online, foreground, limit, pollSeconds)
            },
        ) { chips ->
            // The chips' own flow (see [presenceChips]) — never a
            // whole-[HomeUiState] write per cadence tick.
            _presenceChips.set(chips)
        }

        // Active Streams pill poll (Wave 4.4): probe-once hide-forever per
        // user (a null first read means the endpoint/plugin is absent), then
        // a 30s cadence while online + foreground + signed in.
        activeStreamsRepository?.let { streamsRepo ->
            launch {
                var probedForUserId: String? = null
                var probedAvailable = false
                combine(
                    authRepository.currentUser.map { it?.id }.distinctUntilChanged(),
                    offlineModeManager.offlineMode.map { it == OfflineMode.ONLINE }.distinctUntilChanged(),
                    _homeForeground.flow,
                ) { userId, online, foreground -> Triple(userId, online, foreground) }
                    .collectLatest { (userId, online, foreground) ->
                        if (userId == null || !online || !foreground) {
                            _activeStreams.set(emptyList())
                            return@collectLatest
                        }
                        if (probedForUserId != userId) {
                            probedForUserId = userId
                            probedAvailable = false
                        }
                        while (isActive) {
                            if (probedForUserId == userId && !probedAvailable && _activeStreams.value.isEmpty()) {
                                val first = streamsRepo.refresh()
                                if (first == null) {
                                    // Endpoint absent this session — hide forever for this user.
                                    // (probedForUserId stays set; later ticks short-circuit below.)
                                    break
                                }
                                probedAvailable = true
                                _activeStreams.set(first)
                            } else {
                                streamsRepo.refresh()?.let { _activeStreams.set(it) }
                            }
                            kotlinx.coroutines.delay(30_000)
                        }
                    }
            }
        }

        // Fold the search holder's one UI-shaped slice into HomeUiState (same
        // fold pattern as the Seerr/refresher collectors below) so the UI
        // observes a single state object. The per-keystroke query AND the
        // results slice stay on the holder's own flows (re-exposed as
        // `searchQuery`/`searchState`), NOT in uiState — see
        // HomeSearchStateHolder's KDoc for the recomposition contract. The
        // search kernel itself (debounce, cancel-and-replace, parallel
        // Jellyfin + gated Seerr fetch, history policy) lives in the holder /
        // MediaSearchEngine; this collector only folds emissions.
        launch {
            searchStateHolder.isSearchActive.collect { active ->
                _uiState.update { it.copy(isSearchActive = active) }
            }
        }

        // Fold the shared SeerrRequestStateHolder into HomeUiState so the UI
        // observes a single object: the holder's snapshot flow already
        // coalesces its six sub-flows into one emission, so a dialog-open
        // burst (services + seasons firing together) lands as a single
        // _uiState update. The snapshot is embedded as-is (no per-field
        // mirror); `requestItem` is set separately (selectSeerrRequestItem)
        // and survives the merge because only the snapshot slice changes.
        launch {
            seerrRequestStateHolder.snapshot.collect { snap ->
                _uiState.update {
                    it.copy(seerrRequestState = it.seerrRequestState.copy(snapshot = snap))
                }
            }
        }

        // Fold the refresher's state slice into HomeUiState (same fold
        // pattern as the SeerrRequestStateHolder collector above) so the UI
        // observes a single state object. The refresher is the SOLE writer of
        // these fields — including `sections` (in-place item patches go
        // through HomeRefresher.patchItems, never a direct _uiState write),
        // the full-screen loader, and the offline-mode mirror with its
        // transition policy. The VM only folds emissions; the per-row
        // spinner mirrors are NOT among them — they leaf-collect off
        // [refreshSpinners] at row scope (a single-row refresh's
        // spin-up/data/spin-down emissions must not re-execute this fold,
        // and with it the ~510-line MainHomeContent body, three times).
        launch {
            // `sections` is the one fold field needing a conversion — the
            // refresher holds a plain List ([HomeRefreshState.sections]), rebuilt
            // only when its sections actually change. Refresher emissions that
            // touch spinner/error/partial flags reuse the SAME list instance, so
            // identity-guard the conversion: only a genuinely new list is
            // re-wrapped into the persistent ImmutableList. Converting
            // unconditionally deep-copied the entire home item set on every
            // emission (4-6× per fetch) only to structurally re-equal it inside
            // MutableStateFlow. The guard changes no emission count — equal
            // sections conflate exactly as before.
            var lastFoldedSections: List<HomeSection> = emptyList()
            refresher.state.collect { refresh ->
                val sections = if (refresh.sections !== lastFoldedSections) {
                    lastFoldedSections = refresh.sections
                    refresh.sections.toImmutableList()
                } else {
                    null
                }
                _uiState.update {
                    it.copy(
                        sections = sections ?: it.sections,
                        curatedHero = refresh.curatedHero,
                        bookProgressFractions = refresh.bookProgressFractions,
                        loadPhase = refresh.loadPhase,
                        partialLoadError = refresh.partialLoadError,
                        discoverSections = refresh.discoverSections,
                        recentlyGrabbed = refresh.recentlyGrabbed,
                        offlineMode = refresh.offlineMode,
                        imageReloadEpoch = refresh.imageReloadEpoch,
                    )
                }
            }
        }

        // The going-online busy flag, folded from its single owner —
        // [OfflineModeManager] (armed by the manual toggle when its
        // direction is going online, cleared at the ONLINE emission or by
        // the manager's lost-write watchdog). The VM only mirrors it into
        // UiState; neither this fold nor the refresher may write it.
        launch {
            offlineModeManager.goingOnline.collect { goingOnline ->
                _uiState.update { it.copy(isGoingOnline = goingOnline) }
            }
        }
    }

    /** Intermediate holder for the projected home-preference slices combined above. */
    private data class HomePrefs(
        val home: HomeDiscoverySlice,
        val appearance: AppearanceUiState,
        val experimentalCardClippingEnabled: Boolean,
        val androidTvWatchNextEnabled: Boolean,
    )

    /**
     * The stats-card trigger pair — the `home_stats_card` pref mirror and
     * the signed-in user (the loader's identity + admin gate). One value so
     * the gate spine's distinctUntilChanged compares both atomically.
     */
    private data class StatsCardTrigger(
        val enabled: Boolean,
        val user: UserInfo?,
    )

    /**
     * The genre-rail trigger quad — pref on, rendered sections, online
     * mode, and the signed-in user (the cache's identity key). One value so
     * the combine's distinctUntilChanged compares all four atomically.
     */
    private data class GenreRailTrigger(
        val enabled: Boolean,
        val hasSections: Boolean,
        val online: Boolean,
        val userId: String?,
        /** The rail's chip cap (the `home_genre_rail_limit` pref, clamped 6-36). */
        val limit: Int = HomeGenreRailCache.GENRE_RAIL_LIMIT,
    )

    // The presence gate ([PresenceGate]) lives beside
    // [HomePresenceChipsController] — its poll loop, not this VM, consumes it.

    /**
     * The VM's single command surface: every user intent arrives here as a
     * [HomeUiEvent]. Pure-forwarding intents route straight to their owning
     * holder's method (the series download/delete sheets, the search
     * query/history edits, the sync drain) with no delegate function in
     * between; intents carrying any VM-side logic keep a private handler
     * below. The VM's other public members are flows and sync getters only —
     * there is no per-action command method to keep in sync with the screen.
     */
    fun onEvent(event: HomeUiEvent) {
        when (event) {
            is HomeUiEvent.Refresh -> refresh()
            is HomeUiEvent.PullToRefresh -> pullToRefresh()
            is HomeUiEvent.ToggleOfflineMode -> toggleOfflineMode()
            is HomeUiEvent.SyncNow -> syncStatus.syncNow()
            is HomeUiEvent.UpdateSearchQuery -> searchStateHolder.updateSearchQuery(event.query)
            is HomeUiEvent.ClearSearch -> searchStateHolder.clearSearch()
            is HomeUiEvent.SelectSeerrRequestItem -> selectSeerrRequestItem(event.item)
            is HomeUiEvent.RequestSeerrMedia -> requestSeerrMedia(event)
            is HomeUiEvent.ClearRequestResult -> clearRequestResult()
            is HomeUiEvent.LoadSeerrServiceDetails -> loadSeerrServiceDetails(event.mediaType)
            is HomeUiEvent.LoadTvSeasons -> loadTvSeasons(event.tmdbId)
            is HomeUiEvent.DismissNewsletterBanner -> _uiState.update { it.copy(newsletterBannerVisible = false) }
            is HomeUiEvent.SetContinueWatchingClickBehavior ->
                scope.launch { prefs.homeDiscovery.setContinueWatchingClickBehavior(event.behavior) }
            is HomeUiEvent.SwitchUser -> switchUser(event.userId)
            is HomeUiEvent.MarkItemPlayed -> setItemPlayed(event.item, played = true)
            is HomeUiEvent.MarkItemUnplayed -> setItemPlayed(event.item, played = false)
            is HomeUiEvent.HideFromContinueWatching -> setHiddenFromContinueWatching(event.itemId, hidden = true)
            is HomeUiEvent.ShowFromContinueWatching -> setHiddenFromContinueWatching(event.itemId, hidden = false)
            is HomeUiEvent.DeleteOfflineMedia -> deleteOfflineMedia(event.item)
            is HomeUiEvent.RequestSeriesDownload -> seriesDownloadStateHolder.requestSeriesDownload(event.series)
            is HomeUiEvent.LoadSeriesDownloadEpisodes -> seriesDownloadStateHolder.loadSeasonEpisodes(event.seasonId)
            is HomeUiEvent.DownloadSeries -> seriesDownloadStateHolder.downloadSeries(event.selectedEpisodes, event.policy)
            is HomeUiEvent.DismissSeriesDownload -> seriesDownloadStateHolder.dismiss()
            is HomeUiEvent.RequestSeriesDelete -> seriesDeleteStateHolder.requestSeriesDelete(event.series)
            is HomeUiEvent.DismissSeriesDelete -> seriesDeleteStateHolder.dismiss()
            is HomeUiEvent.DeleteOfflineEpisodes -> seriesDeleteStateHolder.deleteOfflineEpisodes(event.episodeIds)
            is HomeUiEvent.DeleteOfflineSeries -> seriesDeleteStateHolder.deleteOfflineSeries(event.seriesId)
            is HomeUiEvent.PrefetchSeerrDetails -> prefetchSeerrDetails(event.tmdbId, event.mediaType, event.onDone)
            is HomeUiEvent.DeleteSearchHistoryItem -> searchStateHolder.deleteSearchHistoryItem(event.id)
            is HomeUiEvent.ClearSearchHistory -> searchStateHolder.clearSearchHistory()
            is HomeUiEvent.SettingsResultClicked -> onSettingsResultClicked(event.item)
            is HomeUiEvent.SetSectionVisible -> setSectionVisible(event.type, event.visible)
            is HomeUiEvent.MoveSection -> moveSection(event.type, event.up)
            is HomeUiEvent.SetLibrarySectionVisible -> setLibrarySectionVisible(event.libraryId, event.type, event.visible)
            is HomeUiEvent.RollDiscoverRow -> rollDiscoverRow(event.rowId)
            is HomeUiEvent.RefreshSection -> refresher.refreshSectionRow(event.sectionId)
            is HomeUiEvent.PrefetchPhotoFolderChildUrls -> photoFolderChildUrlsStore.prefetch(event.items)
            is HomeUiEvent.EnsurePendingItemDetails -> ensurePendingItemDetails(event.itemIds)
            is HomeUiEvent.PlaySeries -> resolveSeriesPlay(event)
            is HomeUiEvent.DownloadItem -> downloadItem(event)
            is HomeUiEvent.DismissPresenceChip -> dismissPresenceChip(event)
            is HomeUiEvent.JoinPresenceWatchParty -> joinPresenceWatchParty(event)
        }
    }

    /**
     * The RAW untagged backdrop read by item id — the one retained
     * [ImageUrlProvider] getter (the detail VM's retained-getter precedent).
     * It backs the series-backdrop leg of the episode/season cards: a bare
     * series id the screen holds no [MediaItem] for, and the model carries no
     * series backdrop tag, so [ArtworkUrls] cannot resolve it (its slots all
     * select a tag). Every item-backed slot goes through [artwork]; only bare
     * ids land here.
     */
    fun getBackdropUrl(itemId: String): String =
        imageUrlProvider.getBackdropUrl(itemId)

    /**
     * The item/tag-aware artwork resolver (the [ArtworkUrls] seam): one
     * MediaItem in, the URL for the slot it renders with the right image tag
     * already selected — the read-side accessor the screen's rows consume.
     * The detail VM's `artwork` precedent: it replaced this VM's
     * posterUrl/seriesPosterUrl/backdropUrl pass-throughs (whose per-slot
     * wrappers were a transposition waiting to happen) and the raw
     * `getImageUrl` poster read (the fallback chain resolves its bare
     * parent/artist ids through the `posterFor` fold instead).
     */
    internal val artwork: ArtworkUrls get() = artworkUrls

    fun getHomeScrollPosition(): HomeScrollPosition = scrollPositionStore.get()

    fun saveHomeScrollPosition(firstVisibleItemIndex: Int, firstVisibleItemScrollOffset: Int) =
        scrollPositionStore.save(firstVisibleItemIndex, firstVisibleItemScrollOffset)

    /** Single-flight latch for [resolveSeriesPlay] — main-thread only. */
    private var seriesPlayResolveInFlight = false

    /**
     * Resolves which EPISODE of a home section SERIES card's play affordance
     * should start: the shared catalogue-side smart-play decision
     * ([NextEpisode.forSorted] over the playback-sorted snapshot — resume →
     * next unplayed → replay first), i.e. the same rule the detail screen's
     * primary button applies. A series folder must never be handed to the
     * player itself.
     *
     * Cards resolve against the server catalogue; when the screen is
     * rendering downloaded content ([isRenderingDownloads]) the catalogue
     * reads local episodes instead — so an implicit-offline session (fetch
     * failed, downloads shown) never pokes the server that just failed.
     * Single-flight: taps arriving while a resolve is in flight are dropped.
     * [HomeUiEvent.PlaySeries.onResolved] fires on the main thread exactly
     * once per accepted request.
     */
    private fun resolveSeriesPlay(event: HomeUiEvent.PlaySeries) {
        // Single-flight: rapid double-taps must not stack catalogue loads or
        // double-navigate.
        if (seriesPlayResolveInFlight) return
        seriesPlayResolveInFlight = true
        launch {
            try {
                val target = episodeCatalogue.loadSeriesEpisodes(
                    event.series.id,
                    offline = isRenderingDownloads(),
                ).getOrNull()?.let { NextEpisode.forSorted(it.sortedEpisodes) }
                val episode = target?.episode
                event.onResolved(
                    if (episode != null) {
                        SeriesPlayResolution.Episode(episode, target.startPositionTicks)
                    } else {
                        SeriesPlayResolution.Details(event.series)
                    },
                )
            } finally {
                seriesPlayResolveInFlight = false
            }
        }
    }

    /**
     * True when the home screen renders (or would render) downloaded content
     * rather than server content: explicit offline mode, or the implicit one —
     * the online fetch failed leaving only downloads to show. Reads the same
     * [HomeUiState.renderSource] the screen branches on (one fold — see
     * [computeHomeRenderSource]), so it cannot re-derive the predicate with
     * subtly different terms from the screen's copy. The known-empty
     * corner (fetch failed, downloads confirmed absent →
     * [HomeRenderSource.Online], hard-error screen) is deliberately excluded:
     * no series card can fire this while the error screen shows.
     */
    private fun isRenderingDownloads(): Boolean =
        _uiState.value.renderSource != HomeRenderSource.Online

    /**
     * Deletes a downloaded item from the offline home's quick-action menu.
     * Delegates the series-vs-item routing to
     * [QuickDownloadActions.removeDownload] (the shared plumbing every
     * quick-action host uses); the reactive [HomeUiState.offlineLibrary] flow
     * refreshes on its own once the row is gone, so no manual state update is
     * needed here.
     */
    private fun deleteOfflineMedia(item: MediaItem) {
        quickDownloadActions.removeDownload(item)
    }

    /**
     * Long-press Download from an online home card — non-series items only.
     * Series cards never reach this method: [homeQuickActionEffect]
     * intercepts them and emits [HomeQuickActionEffect.OpenSeriesDownloadSheet]
     * (the in-place series sheet) instead of StartDownload. The outcome
     * cascade is the shared [QuickDownloadActions.downloadAndReport] fold —
     * Started/Failed ride [homeDownloadSink]'s home strings, the detail
     * fallback routes plainly, and `seriesOpensSheet = null` keeps the
     * unreachable series branch a silent no-op.
     */
    private fun downloadItem(event: HomeUiEvent.DownloadItem) {
        val (item, onOpenDetail) = event
        launch {
            quickDownloadActions.downloadAndReport(
                item = item,
                onOpenDetail = onOpenDetail,
                seriesOpensSheet = null,
                messenger = homeDownloadSink,
            )
        }
    }

    /** The fold's message sink: this host's exact home strings on the bus. */
    private val homeDownloadSink = object : DownloadOutcomeMessenger {
        override fun downloadStarted() {
            userMessageBus.info(UiText.Resource(Res.string.home_download_started))
        }

        override fun downloadStartFailed() {
            userMessageBus.error(UiText.Resource(Res.string.home_download_start_failed))
        }
    }


    /**
     * The home screen's container adapter: forwards the optimistic mutation
     * to [HomeRefresher.patchItems], the single sanctioned writer of the
     * cached sections — see the fold contract comment in [init].
     * Everything else about the mutation is owned by [UserDataMutator].
     */
    private val sectionItemContainer = UserDataContainer { itemId, patch ->
        refresher.patchItems(itemId, patch)
    }

    /**
     * Marks a home-row item (quick actions) played/unplayed. Flips the item
     * in-place in every section (via [HomeRefresher.patchItems]) so the card
     * badge updates immediately; the next home refresh reconciles the server
     * truth.
     */
    private fun setItemPlayed(item: MediaItem, played: Boolean) {
        launch {
            userDataMutator.setPlayed(
                itemId = item.id,
                played = played,
                mode = UserDataMutator.FlipMode.Optimistic,
                containers = listOf(sectionItemContainer),
            )
        }
    }

    /**
     * Quick-action hide/un-hide of a resume-row item: the home store's own
     * write (the same seam the detail ⋮ menu's toggle uses). The prefs
     * collector above re-filters the rows off the changed snapshot — the
     * card leaves the row without an explicit refresh — and the hidden set
     * roams via the `cw` sync namespace.
     */
    private fun setHiddenFromContinueWatching(itemId: String, hidden: Boolean) {
        launch {
            if (hidden) prefs.homeDiscovery.hideCwItem(itemId) else prefs.homeDiscovery.unhideCwItem(itemId)
        }
    }

    private fun resetHomeScrollPosition() {
        scrollPositionStore.reset()
    }

    /**
     * Manual refresh. The scroll reset is the only preamble piece that lives
     * here — pure VM-owned state the refresher cannot see. Everything else
     * (loader raise, content/error clear, discover-cache invalidation, forced
     * fetch, loop restart) is [RefreshTrigger.Manual] policy inside the
     * refresher; see its KDoc.
     */
    private fun refresh() {
        resetHomeScrollPosition()
        refresher.request(RefreshTrigger.Manual)
    }

    private fun pullToRefresh() {
        refresher.request(RefreshTrigger.PullToRefresh)
    }

    private fun toggleOfflineMode() {
        // Going online is async (preference write → mode flip → drain +
        // fetch) and gives no feedback without help. The whole choreography —
        // mode toggle (which arms the manager-owned
        // [OfflineModeManager.goingOnline] flag), full-screen loader, outbox
        // drain, capped fetch — lives behind [RefreshTrigger.GoingOnline] in
        // the refresher now. Going offline is instantaneous and needs no
        // indicator: toggle the manager directly and let the refresher's
        // offline-mode observer drop the online content.
        if (refresher.state.value.offlineMode != OfflineMode.ONLINE) {
            refresher.request(RefreshTrigger.GoingOnline)
        } else {
            offlineModeManager.toggleManualOffline()
        }
    }

    /**
     * Switches the active user. The atomic session publish this triggers is
     * classified by [HomeSession] as a `UserSwitched` transition, and the
     * `homeSession.transitions` collector in [init] re-runs the home refresh
     * on it — no callback or explicit reload is needed here; the UI observes
     * the flow.
     */
    private fun switchUser(userId: String) {
        launch {
            authRepository.switchUser(userId)
        }
    }

    private fun selectSeerrRequestItem(item: SeerrSearchItem?) {
        _uiState.update { it.copy(seerrRequestState = it.seerrRequestState.copy(requestItem = item)) }
    }

    private fun requestSeerrMedia(event: HomeUiEvent.RequestSeerrMedia) {
        seerrRequestStateHolder.requestMedia(
            item = event.item,
            seasons = event.seasons,
            serverId = event.serverId,
            profileId = event.profileId,
            rootFolder = event.rootFolder,
            tags = event.tags,
            tvdbId = event.tvdbId,
        )
    }

    private fun clearRequestResult() {
        seerrRequestStateHolder.clearRequestResult()
    }

    private fun loadSeerrServiceDetails(mediaType: String) {
        seerrRequestStateHolder.loadServiceDetails(mediaType)
    }

    private fun loadTvSeasons(tmdbId: Int) {
        seerrRequestStateHolder.loadTvSeasons(tmdbId)
    }

    private fun prefetchSeerrDetails(tmdbId: Int, mediaType: String, onDone: () -> Unit) {
        seerrRequestStateHolder.prefetchDetails(tmdbId, mediaType, onDone)
    }

    /**
     * Called when a settings search result is tapped from the home search bar.
     * If the target is an advanced setting that's currently hidden, enable
     * advanced settings first so the deep-linked screen actually shows it —
     * parity with the Settings screen's own search (see SettingsScreen.kt).
     * Navigation to [ResolvedSettingsItem.route] is performed by the caller.
     */
    private fun onSettingsResultClicked(item: ResolvedSettingsItem) {
        if (item.isAdvanced) {
            launch { preferencesEditor.edit { appearance.setShowAdvancedSettings(true) } }
        }
    }

    /**
     * Toggles a home section's visibility from the inline section-config
     * sheet. The write goes through the store's section-prefs command (the
     * shared algebra applied to the CURRENT persisted state) — the same
     * command Settings' Appearance toggle routes through; the prefs collector
     * above then triggers a refresher request so the row appears/disappears
     * with no extra wiring.
     */
    private fun setSectionVisible(type: HomeSectionType, visible: Boolean) {
        launch { prefs.homeDiscovery.setSectionVisible(type, visible) }
    }

    /**
     * Moves a home section up/down within the user's ordering, from the inline
     * section-config sheet. Store command: swap with the neighbour in the
     * persisted order, re-normalized; the prefs collector + ordering use case
     * re-apply it on the next emission.
     */
    private fun moveSection(type: HomeSectionType, up: Boolean) {
        launch { prefs.homeDiscovery.moveSection(type, up) }
    }

    /**
     * Toggles a per-library section (currently LATEST_MEDIA) from the inline
     * section-config sheet, mirroring Settings → Configure Libraries — both
     * route through the same store command.
     */
    private fun setLibrarySectionVisible(libraryId: String, type: HomeSectionType, visible: Boolean) {
        launch { prefs.homeDiscovery.setLibrarySectionVisible(libraryId, type, visible) }
    }

    /**
     * inline dismiss of one presence chip: the session id lands in the
     * controller's session-scoped memory (the next poll re-filters with it)
     * and the row folds the chip out immediately — no waiting for the poll
     * to confirm what the tap already decided.
     */
    private fun dismissPresenceChip(event: HomeUiEvent.DismissPresenceChip) {
        presenceChipsController.dismiss(event.sessionId)
        // The immediate fold-out rides the chips' own flow (see
        // [presenceChips]) — no whole-state write for one row's contents.
        _presenceChips.update { chips ->
            chips.filterNot { chip -> chip.sessionId == event.sessionId }
        }
    }

    /**
     * presence chip's "Join": the controller's SyncPlay seam joins the
     * visible group playing the chip's item; a failure surfaces on the
     * message bus (the tap is never silently dead) and never navigates, a
     * success fires [HomeUiEvent.JoinPresenceWatchParty.onJoined] once with
     * the joined group's position ticks — the caller opens the player, whose
     * SyncPlay bridge attaches to the now-active session (the detail
     * screen's create→open-player shape).
     */
    private fun joinPresenceWatchParty(event: HomeUiEvent.JoinPresenceWatchParty) {
        launch {
            presenceChipsController.join(event.chip.itemId)
                .onSuccess { group -> event.onJoined(group.positionTicks ?: 0L) }
                .onFailure {
                    userMessageBus.error(UiText.Resource(Res.string.home_watch_party_join_failed))
                }
        }
    }

    /**
     * The dice affordance: re-rolls one RANDOM-sorted discover row via the
     * refresher's in-place patch (the repository's rerollDiscoverRow owns the
     * cache choreography; the refresher swaps the row's items in place — no
     * full refresh). The row config is read from the prefs mirror, so a roll
     * for a since-deleted row is a no-op. A failed roll (fetch error or empty
     * result) surfaces on the message bus — the row keeps its current items,
     * but the tap is never silently dead.
     */
    private fun rollDiscoverRow(rowId: String) {
        val row = sectionPrefs.query.discoverRows.find { it.id == rowId }
        if (row == null) {
            userMessageBus.error(UiText.Resource(Res.string.home_discover_reroll_failed))
            return
        }
        refresher.rollDiscoverRow(row) { rolled ->
            if (!rolled) {
                userMessageBus.error(UiText.Resource(Res.string.home_discover_reroll_failed))
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        // Symmetric with the seam-guarded registration in init: the handle is
        // null wherever registration no-op'd, so teardown degrades the same
        // way instead of crashing onCleared.
        processLifecycleRemoval?.invoke()
        refresher.stop()
    }
}

/**
 * The new-section announcement payload (see
 * [HomeViewModel.sectionAnnouncements]): the union-added sections in enum
 * order plus the announce-once stamp closure. Display text is the screen's
 * job — it owns the localized template and action label.
 */
data class HomeSectionAnnouncement(
    val addedSections: List<HomeSectionType>,
    val stampAnnounced: () -> Unit,
)

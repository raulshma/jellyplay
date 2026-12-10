package com.raulshma.jellyplay.core.datastore.home

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.raulshma.jellyplay.core.datastore.TestDataStoreProvider
import com.raulshma.jellyplay.core.datastore.PreferenceCodec
import com.raulshma.jellyplay.core.datastore.cancelGraphInitCollectors
import com.raulshma.jellyplay.core.datastore.createUserPreferencesStore
import com.raulshma.jellyplay.core.datastore.identity.ServerIdentityStore
import com.raulshma.jellyplay.core.model.ContinueWatchingClickBehavior
import com.raulshma.jellyplay.core.model.DiscoverRowConfig
import com.raulshma.jellyplay.core.model.HomeCardScale
import com.raulshma.jellyplay.core.model.HomeCwProgressStyle
import com.raulshma.jellyplay.core.model.HomeDiscoverPattern
import com.raulshma.jellyplay.core.model.HomeLayoutConfig
import com.raulshma.jellyplay.core.model.HomeMode
import com.raulshma.jellyplay.core.model.HomeRefreshCadence
import com.raulshma.jellyplay.core.model.HomeSectionType
import com.raulshma.jellyplay.core.model.NewsletterBannerWindow
import com.raulshma.jellyplay.core.model.PinnedHomeSection
import com.raulshma.jellyplay.core.model.PinnedSectionType
import com.raulshma.jellyplay.core.model.PreferenceResetCategory
import com.raulshma.jellyplay.core.datastore.home.HomeDiscoverySlice
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.test.AfterTest
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.BeforeTest
import kotlin.test.Test

/**
 * Exercises the home-discovery preference store, focusing on the per-user
 * `u_<userId>::` key namespacing (isolation across user switches, the one-time
 * global first-user-claims migration from the legacy flat keys, and the
 * pre-login no-namespace behaviour), the JSON-decoded section-type sets, the
 * one-shot legacy `home_hidden_library_section_ids` migration, factory reset
 * of dynamic namespaced keys, and backup restore into the active user's
 * namespace.
 *
 * Value assertions go through the pure [HomeDiscoveryStore.read] projection
 * over a directly-read snapshot (deterministic); the namespace migration is
 * invoked explicitly the same way the legacy hidden-library test drives its
 * migration (production runs it from the store's init). One bounded-wait test
 * covers the reactive `homeDiscovery` StateFlow re-derivation on user switch.
 */
class HomeDiscoveryStoreTest {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
    private lateinit var store: HomeDiscoveryStore
    private lateinit var identityStore: ServerIdentityStore
    private lateinit var dataStore: DataStore<Preferences>

    @BeforeTest
    fun setup() {
        runBlocking {
            // Robolectric reuses the same DataStore file across tests; start clean.
            dataStore = TestDataStoreProvider.get()
            dataStore.edit { it.clear() }
            identityStore = ServerIdentityStore(dataStore, scope)
            store = HomeDiscoveryStore(dataStore, scope, identityStore)
            // Drain the Eagerly-cached slice so the cleared, signed-out state is
            // observed before each test writes + reads. No active user is set
            // here on purpose: tests activate users explicitly so the migration
            // marker is not claimed before a test seeds its legacy keys.
            store.homeDiscovery.first()
        }
    }

    @AfterTest
    fun tearDown() {
        cancelGraphInitCollectors(scope)
    }

    /** Switches the active user through the production seam (`active_user_id`). */
    private suspend fun activate(userId: String) {
        identityStore.setActiveSession("srv-1", userId)
    }

    /** Deterministic slice read: pure projection over the committed snapshot. */
    private suspend fun slice(): HomeDiscoverySlice = store.read(dataStore.data.first())

    private suspend fun raw(): Preferences = dataStore.data.first()

    @Test
    fun `defaults when empty`() = runTest {
        val slice = slice()
        assertEquals(HomeMode.VIDEO, slice.homeMode)
        assertEquals(HomeSectionType.CONFIGURABLE.toSet(), slice.enabledHomeSectionTypes)
        assertEquals(HomeSectionType.CONFIGURABLE, slice.homeSectionOrder)
        assertTrue(slice.libraryHomeSectionOverrides.isEmpty())
        assertTrue(slice.pinnedHomeSections.isEmpty())
        assertEquals(ContinueWatchingClickBehavior.DETAILS, slice.continueWatchingClickBehavior)
        // Default off — current pinned behaviour until the user opts in.
        assertEquals(false, slice.hideTopHeaderOnScroll)
        // The home feature toggles: opt-ins default off …
        assertEquals(false, slice.excludeActiveSessions)
        assertEquals(false, slice.homeHeroVideoEnabled)
        assertEquals(false, slice.homeHeroVideoTvEnabled)
        assertEquals(false, slice.homeFocusBackdrop)
        assertEquals(false, slice.homeStatsCard)
        assertEquals(false, slice.homeGenreRail)
        assertEquals(false, slice.homePresenceChips)
        assertEquals(false, slice.homeLayoutAutopush)
        assertEquals(false, slice.antiSpoilerHome)
        // … the enhancement toggles default on …
        assertEquals(true, slice.homeNewSectionAnnouncements)
        assertEquals(true, slice.showQualityBadges)
        assertEquals(true, slice.showNewBadges)
        assertEquals(true, slice.homeTrickplayPreview)
        // … and the internal stamps / slices start empty.
        assertEquals(0L, slice.homeLastVisitEpochMs)
        assertEquals(0, slice.homeAnnouncedVersion)
        assertTrue(slice.myMediaHiddenLibraryIds.isEmpty())
        assertTrue(slice.themeMusicMutedSeriesIds.isEmpty())
        // The QoL batch-3 defaults (all opt-in — current behavior).
        assertEquals(listOf("stats_card", "genre_rail", "newsletter_banner"), slice.homePreSectionOrder)
        assertEquals(
            setOf(HomeSectionType.LATEST_MEDIA, HomeSectionType.RECENTLY_ADDED, HomeSectionType.UPCOMING),
            slice.homeNewBadgeSections,
        )
        assertEquals(HomeRefreshCadence.DEFAULT, slice.homeRefreshCadence)
        assertEquals(8000, slice.homeHeroIdleRotationMs)
        assertEquals(true, slice.heroScrollDefer)
        assertEquals(HomeDiscoverPattern.DEFAULT, slice.homeDiscoverPattern)
        assertEquals(NewsletterBannerWindow.DEFAULT, slice.homeNewsletterWindow)
        assertEquals(60, slice.homePresencePollSeconds)
        assertEquals(2500, slice.homeTrickplayPeekMs)
        assertEquals(400, slice.homeSearchResultsHeightDp)
        assertEquals(0, slice.homeMyMediaColumns)
        assertEquals(setOf("played", "unplayed", "minutes"), slice.homeStatsMetrics)
        assertEquals(30, slice.homeNewBadgeDays)
        assertEquals(false, slice.homeRowUnwatchedCounters)
        assertEquals(false, slice.homeHeroRandomStart)
    }

    @Test
    fun `setHideTopHeaderOnScroll round-trips`() = runTest {
        activate("userA")
        store.setHideTopHeaderOnScroll(true)
        assertEquals(true, slice().hideTopHeaderOnScroll)
        store.setHideTopHeaderOnScroll(false)
        assertEquals(false, slice().hideTopHeaderOnScroll)
    }

    @Test
    fun `home-wave toggles round-trip`() = runTest {
        activate("userA")
        // Every new user-facing toggle, on then back off — the spec-backed
        // setters write through the rows' namespaced keys and the read
        // projection picks them up.
        store.setExcludeActiveSessions(true)
        store.setHeroVideoEnabled(true)
        store.setHeroVideoTvEnabled(true)
        store.setFocusBackdrop(true)
        store.setStatsCard(true)
        store.setGenreRail(true)
        store.setPresenceChips(true)
        store.setNewSectionAnnouncements(false) // default-on knob: flip OFF
        store.setLayoutAutopush(true)
        store.setShowQualityBadges(false) // default-on knob: flip OFF
        store.setShowNewBadges(false) // default-on knob: flip OFF
        store.setTrickplayPreview(false) // default-on knob: flip OFF
        store.setAntiSpoilerHome(true)
        val on = slice()
        assertEquals(true, on.excludeActiveSessions)
        assertEquals(true, on.homeHeroVideoEnabled)
        assertEquals(true, on.homeHeroVideoTvEnabled)
        assertEquals(true, on.homeFocusBackdrop)
        assertEquals(true, on.homeStatsCard)
        assertEquals(true, on.homeGenreRail)
        assertEquals(true, on.homePresenceChips)
        assertEquals(false, on.homeNewSectionAnnouncements)
        assertEquals(true, on.homeLayoutAutopush)
        assertEquals(false, on.showQualityBadges)
        assertEquals(false, on.showNewBadges)
        assertEquals(false, on.homeTrickplayPreview)
        assertEquals(true, on.antiSpoilerHome)

        store.setExcludeActiveSessions(false)
        store.setHeroVideoEnabled(false)
        store.setHeroVideoTvEnabled(false)
        store.setFocusBackdrop(false)
        store.setStatsCard(false)
        store.setGenreRail(false)
        store.setPresenceChips(false)
        store.setNewSectionAnnouncements(true)
        store.setLayoutAutopush(false)
        store.setShowQualityBadges(true)
        store.setShowNewBadges(true)
        store.setTrickplayPreview(true)
        store.setAntiSpoilerHome(false)
        val off = slice()
        assertEquals(false, off.excludeActiveSessions)
        assertEquals(false, off.homeHeroVideoEnabled)
        assertEquals(false, off.homeHeroVideoTvEnabled)
        assertEquals(false, off.homeFocusBackdrop)
        assertEquals(false, off.homeStatsCard)
        assertEquals(false, off.homeGenreRail)
        assertEquals(false, off.homePresenceChips)
        assertEquals(true, off.homeNewSectionAnnouncements)
        assertEquals(false, off.homeLayoutAutopush)
        assertEquals(true, off.showQualityBadges)
        assertEquals(true, off.showNewBadges)
        assertEquals(true, off.homeTrickplayPreview)
        assertEquals(false, off.antiSpoilerHome)
    }

    @Test
    fun `home display QoL toggles round-trip`() = runTest {
        activate("userA")
        // The display-QoL batch: opt-ins default off, defaults-on flip OFF.
        store.setHomeGreetingEnabled(true)
        store.setHomeHideSeeAll(true)
        store.setHomeShowModeSwitch(false) // default-on knob: flip OFF
        store.setHomeClockShowDate(true)
        store.setHomeNewsletterBannerEnabled(false) // default-on knob: flip OFF
        store.setHomeAlwaysShowUserSwitcher(true)
        store.setHomeAskContinueRemember(true)
        store.setHomeRowsAnimations(false) // default-on knob: flip OFF
        store.setHomeOpaqueDock(true)
        val on = slice()
        assertEquals(true, on.homeGreetingEnabled)
        assertEquals(true, on.homeHideSeeAll)
        assertEquals(false, on.homeShowModeSwitch)
        assertEquals(true, on.homeClockShowDate)
        assertEquals(false, on.homeNewsletterBannerEnabled)
        assertEquals(true, on.homeAlwaysShowUserSwitcher)
        assertEquals(true, on.homeAskContinueRemember)
        assertEquals(false, on.homeRowsAnimations)
        assertEquals(true, on.homeOpaqueDock)

        store.setHomeGreetingEnabled(false)
        store.setHomeHideSeeAll(false)
        store.setHomeShowModeSwitch(true)
        store.setHomeClockShowDate(false)
        store.setHomeNewsletterBannerEnabled(true)
        store.setHomeAlwaysShowUserSwitcher(false)
        store.setHomeAskContinueRemember(false)
        store.setHomeRowsAnimations(true)
        store.setHomeOpaqueDock(false)
        val off = slice()
        assertEquals(false, off.homeGreetingEnabled)
        assertEquals(false, off.homeHideSeeAll)
        assertEquals(true, off.homeShowModeSwitch)
        assertEquals(false, off.homeClockShowDate)
        assertEquals(true, off.homeNewsletterBannerEnabled)
        assertEquals(false, off.homeAlwaysShowUserSwitcher)
        assertEquals(false, off.homeAskContinueRemember)
        assertEquals(true, off.homeRowsAnimations)
        assertEquals(false, off.homeOpaqueDock)
    }

    @Test
    fun `home QoL wave-3 rows round-trip and clamp`() = runTest {
        activate("userA")
        // The CSV normalizers: lowercase/dedupe/drop-unknown + append-missing
        // (pre-section order), drop-unknown (badge sections), drop-unknown +
        // empty→default (stats metrics).
        store.setHomePreSectionOrder(listOf("Newsletter_Banner", "bogus", "stats_card", "newsletter_banner", "genre_rail"))
        store.setHomeNewBadgeSections(setOf(HomeSectionType.RECENTLY_ADDED, HomeSectionType.LATEST_MEDIA))
        store.setHomeRefreshCadence(HomeRefreshCadence.MANUAL)
        store.setHomeHeroIdleRotationMs(100) // below the 3000..30000 clamp
        store.setHeroScrollDefer(false)
        store.setHomeDiscoverPattern(HomeDiscoverPattern.UNIFORM)
        store.setHomeNewsletterWindow(NewsletterBannerWindow.WEEKENDS)
        store.setHomePresencePollSeconds(1) // below the 15..300 clamp
        store.setHomeTrickplayPeekMs(9000) // above the 1000..5000 clamp
        store.setHomeSearchResultsHeightDp(700) // above the 280..640 clamp
        store.setHomeMyMediaColumns(9) // above the 0..6 clamp
        store.setHomeStatsMetrics(setOf("played", "bogus"))
        store.setHomeNewBadgeDays(0) // below the 1..30 clamp
        store.setHomeRowUnwatchedCounters(true)
        store.setHomeHeroRandomStart(true)
        val on = slice()
        assertEquals(listOf("newsletter_banner", "stats_card", "genre_rail"), on.homePreSectionOrder)
        assertEquals(setOf(HomeSectionType.LATEST_MEDIA, HomeSectionType.RECENTLY_ADDED), on.homeNewBadgeSections)
        assertEquals(HomeRefreshCadence.MANUAL, on.homeRefreshCadence)
        assertEquals(3000, on.homeHeroIdleRotationMs)
        assertEquals(false, on.heroScrollDefer)
        assertEquals(HomeDiscoverPattern.UNIFORM, on.homeDiscoverPattern)
        assertEquals(NewsletterBannerWindow.WEEKENDS, on.homeNewsletterWindow)
        assertEquals(15, on.homePresencePollSeconds)
        assertEquals(5000, on.homeTrickplayPeekMs)
        assertEquals(640, on.homeSearchResultsHeightDp)
        assertEquals(6, on.homeMyMediaColumns)
        assertEquals(setOf("played"), on.homeStatsMetrics)
        assertEquals(1, on.homeNewBadgeDays)
        assertEquals(true, on.homeRowUnwatchedCounters)
        assertEquals(true, on.homeHeroRandomStart)

        // Back to the defaults (the badge trio round-trips through the
        // canonical default; the CSV rows re-join normalized tokens).
        store.setHomePreSectionOrder(emptyList())
        store.setHomeNewBadgeSections(setOf(HomeSectionType.LATEST_MEDIA, HomeSectionType.RECENTLY_ADDED, HomeSectionType.UPCOMING))
        store.setHomeRefreshCadence(HomeRefreshCadence.DEFAULT)
        store.setHomeHeroIdleRotationMs(8000)
        store.setHeroScrollDefer(true)
        store.setHomeDiscoverPattern(HomeDiscoverPattern.DEFAULT)
        store.setHomeNewsletterWindow(NewsletterBannerWindow.DEFAULT)
        store.setHomePresencePollSeconds(60)
        store.setHomeTrickplayPeekMs(2500)
        store.setHomeSearchResultsHeightDp(400)
        store.setHomeMyMediaColumns(0)
        store.setHomeStatsMetrics(setOf("played", "unplayed", "minutes"))
        store.setHomeNewBadgeDays(30)
        store.setHomeRowUnwatchedCounters(false)
        store.setHomeHeroRandomStart(false)
        val off = slice()
        assertEquals(listOf("stats_card", "genre_rail", "newsletter_banner"), off.homePreSectionOrder)
        assertEquals(setOf(HomeSectionType.LATEST_MEDIA, HomeSectionType.RECENTLY_ADDED, HomeSectionType.UPCOMING), off.homeNewBadgeSections)
        assertEquals(HomeRefreshCadence.DEFAULT, off.homeRefreshCadence)
        assertEquals(8000, off.homeHeroIdleRotationMs)
        assertEquals(true, off.heroScrollDefer)
        assertEquals(HomeDiscoverPattern.DEFAULT, off.homeDiscoverPattern)
        assertEquals(NewsletterBannerWindow.DEFAULT, off.homeNewsletterWindow)
        assertEquals(60, off.homePresencePollSeconds)
        assertEquals(2500, off.homeTrickplayPeekMs)
        assertEquals(400, off.homeSearchResultsHeightDp)
        assertEquals(0, off.homeMyMediaColumns)
        assertEquals(setOf("played", "unplayed", "minutes"), off.homeStatsMetrics)
        assertEquals(30, off.homeNewBadgeDays)
        assertEquals(false, off.homeRowUnwatchedCounters)
        assertEquals(false, off.homeHeroRandomStart)
    }

    @Test
    fun `home display QoL enums and ints round-trip and clamp`() = runTest {
        activate("userA")
        store.setHomeCardScale(HomeCardScale.LARGE)
        store.setHomeCwProgressStyle(HomeCwProgressStyle.PERCENT)
        store.setHomeCardCornerRadius(30) // above the 0..28 clamp
        store.setHomePresenceChipsLimit(1) // below the 2..8 clamp
        store.setHomeGenreRailLimit(99) // above the 6..36 clamp
        val clamped = slice()
        assertEquals(HomeCardScale.LARGE, clamped.homeCardScale)
        assertEquals(HomeCwProgressStyle.PERCENT, clamped.homeCwProgressStyle)
        assertEquals(28, clamped.homeCardCornerRadius)
        assertEquals(2, clamped.homePresenceChipsLimit)
        assertEquals(36, clamped.homeGenreRailLimit)

        store.setHomeCardScale(HomeCardScale.SMALL)
        store.setHomeCwProgressStyle(HomeCwProgressStyle.THICK)
        store.setHomeCardCornerRadius(8)
        store.setHomePresenceChipsLimit(6)
        store.setHomeGenreRailLimit(12)
        val back = slice()
        assertEquals(HomeCardScale.SMALL, back.homeCardScale)
        assertEquals(HomeCwProgressStyle.THICK, back.homeCwProgressStyle)
        assertEquals(8, back.homeCardCornerRadius)
        assertEquals(6, back.homePresenceChipsLimit)
        assertEquals(12, back.homeGenreRailLimit)
    }

    @Test
    fun `internal home stamps round-trip and never surface as rows`() = runTest {
        activate("userA")
        store.setHomeLastVisitEpochMs(1_700_000_000_000)
        store.setHomeAnnouncedVersion(3)
        assertEquals(1_700_000_000_000, slice().homeLastVisitEpochMs)
        assertEquals(3, slice().homeAnnouncedVersion)
        // Restamping overwrites (the announce-once gate re-arms per version bump).
        store.setHomeAnnouncedVersion(2)
        assertEquals(2, slice().homeAnnouncedVersion)
        // Internal bookkeeping: declared rows, but no settings-search entry.
        assertTrue(
            HomeDiscoveryPreferenceSpecs.HOME_LAST_VISIT_EPOCH_MS.search == null &&
                HomeDiscoveryPreferenceSpecs.HOME_ANNOUNCED_VERSION.search == null,
            "internal stamps must carry no search entry",
        )
    }

    @Test
    fun `setEnabledHomeSectionTypes round-trips`() = runTest {
        activate("userA")
        val types = setOf(HomeSectionType.CONTINUE_WATCHING, HomeSectionType.NEXT_UP)
        store.setEnabledHomeSectionTypes(types)
        assertEquals(types, slice().enabledHomeSectionTypes)
    }

    // ── section-prefs write commands (the shared toggle/move/override algebra) ──

    @Test
    fun `next up exclusion set and clear round-trips`() = runTest {
        activate("userA")
        // Per-series hide/restore through the read-modify-write pair.
        store.excludeSeriesFromNextUp("seriesA")
        store.excludeSeriesFromNextUp("seriesB")
        assertEquals(setOf("seriesA", "seriesB"), slice().nextUpExcludedSeriesIds)
        store.includeSeriesInNextUp("seriesA")
        assertEquals(setOf("seriesB"), slice().nextUpExcludedSeriesIds)
        // Bulk restore (the management screen's "Restore all"): the key is
        // removed outright, so the read falls back to the empty default.
        store.clearNextUpExclusions()
        assertTrue(slice().nextUpExcludedSeriesIds.isEmpty())
        assertNull(raw()[stringPreferencesKey("u_userA::next_up_excluded_series_ids")])
        // Clearing an already-empty set is a no-op, not an error.
        store.clearNextUpExclusions()
        assertTrue(slice().nextUpExcludedSeriesIds.isEmpty())
    }

    @Test
    fun `setSectionVisible toggles membership in the persisted set`() = runTest {
        activate("userA")
        store.setSectionVisible(HomeSectionType.NEXT_UP, visible = false)
        assertEquals(
            HomeSectionType.CONFIGURABLE.toSet() - HomeSectionType.NEXT_UP,
            slice().enabledHomeSectionTypes,
        )
        store.setSectionVisible(HomeSectionType.NEXT_UP, visible = true)
        assertEquals(HomeSectionType.CONFIGURABLE.toSet(), slice().enabledHomeSectionTypes)
    }

    // ── inline-curation JSON slices (My Media + theme music) ──────────

    @Test
    fun `my media hidden libraries hide show and clear round-trip`() = runTest {
        activate("userA")
        // Per-library hide/show through the read-modify-write pair + the
        // membership helper the inline long-press reads.
        store.hideLibraryFromMyMedia("libA")
        store.hideLibraryFromMyMedia("libB")
        store.hideLibraryFromMyMedia("libA") // idempotent add
        assertEquals(setOf("libA", "libB"), slice().myMediaHiddenLibraryIds)
        assertEquals(true, slice().isLibraryHiddenFromMyMedia("libA"))
        assertEquals(false, slice().isLibraryHiddenFromMyMedia("libC"))
        store.showLibraryInMyMedia("libA")
        assertEquals(setOf("libB"), slice().myMediaHiddenLibraryIds)
        // Wholesale replace (the config sheet's future "restore all").
        store.setMyMediaHiddenLibraryIds(setOf("libX"))
        assertEquals(setOf("libX"), slice().myMediaHiddenLibraryIds)
        // Bulk restore removes the key outright — the read falls back to the
        // empty default.
        store.clearMyMediaHiddenLibraries()
        assertTrue(slice().myMediaHiddenLibraryIds.isEmpty())
        assertNull(raw()[stringPreferencesKey("u_userA::my_media_hidden_library_ids")])
    }

    @Test
    fun `my media hidden libraries persist as JSON and stay per-user`() = runTest {
        activate("userA")
        store.hideLibraryFromMyMedia("libA")
        // The persisted form is the JSON string-set (the nextUpExcludedSeries
        // wire shape), readable by a fresh decoder under the user namespace.
        val decoded = PreferenceCodec.json.decodeFromString<Set<String>>(
            dataStore.data.first()[stringPreferencesKey("u_userA::my_media_hidden_library_ids")]!!,
        )
        assertEquals(setOf("libA"), decoded)
        // A second user starts clean and never inherits the hide.
        activate("userB")
        assertTrue(slice().myMediaHiddenLibraryIds.isEmpty())
        activate("userA")
        assertEquals(setOf("libA"), slice().myMediaHiddenLibraryIds)
    }

    @Test
    fun `theme music muted series mute unmute and membership round-trip`() = runTest {
        activate("userA")
        store.muteThemeMusicForSeries("seriesA")
        store.muteThemeMusicForSeries("seriesB")
        store.muteThemeMusicForSeries("seriesA") // idempotent add
        assertEquals(setOf("seriesA", "seriesB"), slice().themeMusicMutedSeriesIds)
        assertEquals(true, slice().isThemeMusicMutedFor("seriesA"))
        assertEquals(false, slice().isThemeMusicMutedFor("seriesC"))
        store.unmuteThemeMusicForSeries("seriesA")
        assertEquals(setOf("seriesB"), slice().themeMusicMutedSeriesIds)
        // Wholesale replace (backup restore).
        store.setThemeMusicMutedSeriesIds(emptySet())
        assertTrue(slice().themeMusicMutedSeriesIds.isEmpty())
    }

    @Test
    fun `a pre-Continue-Reading persisted order inserts CR at its default slot, not the tail`() = runTest {
        activate("userA")
        // An order persisted before the section shipped: Continue Reading
        // must join its DEFAULT neighbourhood (slot 2, between Continue
        // Watching and Next Up) — the order twin of the enabled-set version
        // union. Appending at the tail would also bake the tail position in
        // on the user's next reorder (moveSection's read-modify-write). The
        // v3 pair slots by the same rule: UPCOMING after NEXT_UP, MY_MEDIA
        // after UPCOMING.
        dataStore.edit {
            it[stringPreferencesKey("u_userA::home_section_order")] =
                """["CONTINUE_WATCHING","NEXT_UP","LATEST_MEDIA","RECENTLY_ADDED","RECOMMENDATIONS"]"""
        }
        assertEquals(
            listOf(
                HomeSectionType.CONTINUE_WATCHING,
                HomeSectionType.CONTINUE_READING,
                HomeSectionType.NEXT_UP,
                HomeSectionType.UPCOMING,
                HomeSectionType.MY_MEDIA,
                HomeSectionType.LATEST_MEDIA,
                HomeSectionType.RECENTLY_ADDED,
                HomeSectionType.RECOMMENDATIONS,
                HomeSectionType.DISCOVER,
                HomeSectionType.LEAVING_SOON,
            ),
            slice().homeSectionOrder,
        )
    }

    @Test
    fun `insertion of missing sections preserves the user's persisted relative order`() = runTest {
        activate("userA")
        // The user deliberately reordered (Recommendations first): the
        // inserted section slots before the first present section whose
        // default index follows it and never reshuffles the persisted entries.
        dataStore.edit {
            it[stringPreferencesKey("u_userA::home_section_order")] =
                """["RECOMMENDATIONS","CONTINUE_WATCHING","RECENTLY_ADDED"]"""
        }
        assertEquals(
            listOf(
                HomeSectionType.RECOMMENDATIONS,
                HomeSectionType.CONTINUE_WATCHING,
                HomeSectionType.CONTINUE_READING,
                HomeSectionType.NEXT_UP,
                HomeSectionType.UPCOMING,
                HomeSectionType.MY_MEDIA,
                HomeSectionType.LATEST_MEDIA,
                HomeSectionType.RECENTLY_ADDED,
                HomeSectionType.DISCOVER,
                HomeSectionType.LEAVING_SOON,
            ),
            slice().homeSectionOrder,
        )
    }

    // ── enabled-set version migration (newly-shipped sections default visible) ──

    @Test
    fun `a pre-Continue-Reading persisted set is unioned with CONTINUE_READING on read`() = runTest {
        activate("userA")
        // A set persisted before the section shipped (no version stamp): the
        // union must surface the new row, and the untouched types must not be
        // re-enabled if the user had disabled them. DISCOVER ships at v2 and
        // unions in for the same reason. The v3 pair (UPCOMING, MY_MEDIA) has
        // no shipped-at entry — upgrading installs meet them through the v3
        // upgrade baseline instead, so a persisted set never gains them here.
        dataStore.edit {
            it[stringPreferencesKey("u_userA::home_enabled_section_types")] =
                """["CONTINUE_WATCHING","LATEST_MEDIA","RECOMMENDATIONS"]"""
        }
        assertEquals(
            setOf(
                HomeSectionType.CONTINUE_WATCHING,
                HomeSectionType.CONTINUE_READING,
                HomeSectionType.DISCOVER,
                HomeSectionType.LATEST_MEDIA,
                HomeSectionType.RECOMMENDATIONS,
            ),
            slice().enabledHomeSectionTypes,
        )
    }

    @Test
    fun `a current-version set without CONTINUE_READING keeps it disabled`() = runTest {
        activate("userA")
        store.setEnabledHomeSectionTypes(
            setOf(HomeSectionType.CONTINUE_WATCHING, HomeSectionType.NEXT_UP),
        )
        // The write stamped the current version — absence is now the user's
        // disabled choice, not a not-yet-shipped section.
        assertEquals(
            setOf(HomeSectionType.CONTINUE_WATCHING, HomeSectionType.NEXT_UP),
            slice().enabledHomeSectionTypes,
        )
    }

    // ── The version-union read exposes what the union contributed ───────────

    @Test
    fun `a pre-version set reports every shipped section as added by the union`() = runTest {
        activate("userA")
        dataStore.edit {
            it[stringPreferencesKey("u_userA::home_enabled_section_types")] =
                """["CONTINUE_WATCHING","LATEST_MEDIA"]"""
        }
        val s = slice()
        // Absent version stamp = predates versioning itself: the union folds
        // in ALL shipped sections (v1–v2), and the read reports exactly those
        // as the union's contribution (the announcement must not name
        // sections the persisted set already carried).
        assertEquals(0, s.enabledHomeSectionTypesVersion)
        assertEquals(
            setOf(
                HomeSectionType.CONTINUE_READING,
                HomeSectionType.DISCOVER,
            ),
            s.sectionsAddedByUnion,
        )
        assertTrue(
            HomeSectionType.CONTINUE_READING in s.enabledHomeSectionTypes &&
                HomeSectionType.DISCOVER in s.enabledHomeSectionTypes,
        )
    }

    @Test
    fun `an older stored version contributes only the sections shipped after it`() = runTest {
        activate("userA")
        dataStore.edit {
            it[stringPreferencesKey("u_userA::home_enabled_section_types")] =
                """["CONTINUE_WATCHING"]"""
            // Stamped v1: CONTINUE_READING (shipped@1) is already covered by
            // the stamp; DISCOVER (shipped@2) unions in.
            it[intPreferencesKey("u_userA::home_enabled_section_types_version")] = 1
        }
        val s = slice()
        assertEquals(1, s.enabledHomeSectionTypesVersion)
        assertEquals(
            setOf(HomeSectionType.DISCOVER),
            s.sectionsAddedByUnion,
        )
    }

    @Test
    fun `a v2-stamped set unions nothing and keeps the v3 pair disabled`() = runTest {
        activate("userA")
        // A set written after DISCOVER shipped but before UPCOMING/My Media:
        // v3 has no shipped-at entries — the pair must NOT union in (they
        // reach upgrading installs through the v3 upgrade baseline, never
        // through the read), so absence stays the effective disabled choice
        // until the baseline or the user writes them.
        dataStore.edit {
            it[stringPreferencesKey("u_userA::home_enabled_section_types")] =
                """["CONTINUE_WATCHING","DISCOVER"]"""
            it[intPreferencesKey("u_userA::home_enabled_section_types_version")] = 2
        }
        val s = slice()
        assertEquals(2, s.enabledHomeSectionTypesVersion)
        assertTrue(s.sectionsAddedByUnion.isEmpty())
        assertEquals(
            setOf(HomeSectionType.CONTINUE_WATCHING, HomeSectionType.DISCOVER),
            s.enabledHomeSectionTypes,
        )
    }

    @Test
    fun `a current-version set contributes nothing to the union`() = runTest {
        activate("userA")
        store.setEnabledHomeSectionTypes(setOf(HomeSectionType.CONTINUE_WATCHING, HomeSectionType.NEXT_UP))
        val s = slice()
        // The write stamped CURRENT: nothing the union contributes, so no
        // announcement may ever fire for this read.
        assertEquals(HomeDiscoveryPreferenceSpecs.HOME_ENABLED_SECTION_TYPES_CURRENT_VERSION, s.enabledHomeSectionTypesVersion)
        assertTrue(s.sectionsAddedByUnion.isEmpty())
    }

    @Test
    fun `the untouched default read contributes nothing to the union`() = runTest {
        activate("userA")
        // No persisted set at all: the read serves the spec default (which is
        // already current) — nothing new to announce.
        val s = slice()
        assertEquals(HomeSectionType.CONFIGURABLE.toSet(), s.enabledHomeSectionTypes)
        assertTrue(s.sectionsAddedByUnion.isEmpty())
    }

    @Test
    fun `setSectionVisible stamps the version so a later disable stays disabled`() = runTest {
        activate("userA")
        // Seed a pre-CR set (a user who had disabled RECENTLY_ADDED and
        // RECOMMENDATIONS), then toggle an unrelated section: the read
        // modified-write must carry the CR union (and NOT resurrect the
        // types the user had disabled) AND stamp the version so a
        // subsequent CR disable is respected.
        dataStore.edit {
            it[stringPreferencesKey("u_userA::home_enabled_section_types")] =
                """["CONTINUE_WATCHING","NEXT_UP"]"""
        }
        store.setSectionVisible(HomeSectionType.LATEST_MEDIA, visible = true)
        assertEquals(
            setOf(
                HomeSectionType.CONTINUE_WATCHING,
                HomeSectionType.CONTINUE_READING,
                HomeSectionType.DISCOVER,
                HomeSectionType.NEXT_UP,
                HomeSectionType.LATEST_MEDIA,
            ),
            slice().enabledHomeSectionTypes,
        )
        store.setSectionVisible(HomeSectionType.CONTINUE_READING, visible = false)
        // DISCOVER survives the rewrite (the pre-version read unioned it in,
        // shipped@2) — same carry-through CONTINUE_READING documented above —
        // the read-modify-write only drops the member being disabled. The v3
        // pair carries nothing: they were never unioned into this set.
        assertEquals(
            setOf(
                HomeSectionType.CONTINUE_WATCHING,
                HomeSectionType.NEXT_UP,
                HomeSectionType.DISCOVER,
                HomeSectionType.LATEST_MEDIA,
            ),
            slice().enabledHomeSectionTypes,
        )
    }

    @Test
    fun `disabling CONTINUE_READING after a pre-version read sticks without a restart`() = runTest {
        activate("userA")
        dataStore.edit {
            it[stringPreferencesKey("u_userA::home_enabled_section_types")] =
                """["CONTINUE_WATCHING","NEXT_UP"]"""
        }
        // First read populates the per-user parse cache with the unioned value.
        assertTrue(HomeSectionType.CONTINUE_READING in slice().enabledHomeSectionTypes)
        // The disable rewrites the SAME encoded set (the write's
        // read-modify-write drops exactly the unioned member) under the new
        // version stamp — the parse cache must key on the stamp too, or it
        // serves the stale unioned value from the first read until restart.
        // DISCOVER (also unioned at this pre-version stamp) carries through.
        store.setSectionVisible(HomeSectionType.CONTINUE_READING, visible = false)
        assertEquals(
            setOf(
                HomeSectionType.CONTINUE_WATCHING,
                HomeSectionType.NEXT_UP,
                HomeSectionType.DISCOVER,
            ),
            slice().enabledHomeSectionTypes,
        )
    }

    @Test
    fun `moveSection swaps with neighbour and stays normalized`() = runTest {
        activate("userA")
        // NEXT_UP's upper neighbour in the default order is CONTINUE_READING.
        store.moveSection(HomeSectionType.NEXT_UP, up = true)
        assertEquals(
            listOf(
                HomeSectionType.CONTINUE_WATCHING,
                HomeSectionType.NEXT_UP,
                HomeSectionType.CONTINUE_READING,
            ) + HomeSectionType.CONFIGURABLE.drop(3),
            slice().homeSectionOrder,
        )
    }

    @Test
    fun `moveSection at edge is a no-op`() = runTest {
        activate("userA")
        store.moveSection(HomeSectionType.CONTINUE_WATCHING, up = true)
        assertEquals(HomeSectionType.CONFIGURABLE, slice().homeSectionOrder)
    }

    @Test
    fun `setLibrarySectionVisible adds override then drops the empty key`() = runTest {
        activate("userA")
        store.setLibrarySectionVisible("movies", HomeSectionType.LATEST_MEDIA, visible = false)
        assertEquals(
            mapOf("movies" to setOf(HomeSectionType.LATEST_MEDIA)),
            slice().libraryHomeSectionOverrides,
        )
        store.setLibrarySectionVisible("movies", HomeSectionType.LATEST_MEDIA, visible = true)
        assertTrue(slice().libraryHomeSectionOverrides.isEmpty())
    }

    @Test
    fun `setLastViewedSeason round-trips two series`() = runTest {
        activate("userA")
        store.setLastViewedSeason("seriesA", "season2")
        store.setLastViewedSeason("seriesB", "season5")
        val map = slice().lastViewedSeasonBySeries
        assertEquals(map["seriesA"], "season2")
        assertEquals(map["seriesB"], "season5")
        assertEquals(2, map.size)
    }

    @Test
    fun `setLastViewedSeason overwrites the same series`() = runTest {
        activate("userA")
        store.setLastViewedSeason("seriesA", "season1")
        store.setLastViewedSeason("seriesA", "season3")
        val map = slice().lastViewedSeasonBySeries
        assertEquals(map["seriesA"], "season3")
        assertEquals(1, map.size)
    }

    @Test
    fun `setLastViewedSeason JSON survives a cold re-read`() = runTest {
        activate("userA")
        store.setLastViewedSeason("seriesA", "season4")
        store.setLastViewedSeason("seriesB", "season1")
        // Read the raw on-disk value straight from the DataStore file (under
        // userA's namespace) and decode it exactly as a fresh store would,
        // proving the persisted JSON format round-trips.
        val raw = dataStore.data.first()[stringPreferencesKey("u_userA::last_viewed_season_by_series")]
        val decoded = PreferenceCodec.json.decodeFromString<Map<String, String>>(raw!!)
        assertEquals(decoded["seriesA"], "season4")
        assertEquals(decoded["seriesB"], "season1")
        assertEquals(2, decoded.size)
    }

    @Test
    fun `lastViewedSeasonBySeries defaults to empty`() = runTest {
        assertTrue(slice().lastViewedSeasonBySeries.isEmpty())
    }

    @Test
    fun `legacy hidden library section ids migrate to overrides under the active user`() = runTest {
        // Seed the legacy all-or-nothing "hide library from home" key, activate
        // a user, then run the one-shot namespace migration explicitly
        // (production runs it from the store's init; calling it directly
        // avoids init/stateIn ordering races). The legacy conversion is folded
        // into that migration, so its output is claimed by the same pass.
        dataStore.edit {
            it[stringPreferencesKey("home_hidden_library_section_ids")] = """["lib_a","lib_b"]"""
        }
        activate("userA")
        store.ensureNamespacedMigration("userA")
        val overrides = slice().libraryHomeSectionOverrides
        assertEquals(setOf("lib_a", "lib_b"), overrides.keys)
        assertEquals(
            setOf(HomeSectionType.LATEST_MEDIA, HomeSectionType.RECENTLY_ADDED),
            overrides["lib_a"],
        )
        // The namespaced copy exists and the legacy source key is dropped.
        assertNotNull(raw()[stringPreferencesKey("u_userA::home_library_section_overrides")])
        assertNull(raw()[stringPreferencesKey("home_hidden_library_section_ids")])
    }

    // ------------------------------------------------------------------
    // v3 upgrade baseline: Upcoming + My Media default visible on fresh
    // installs, baselined OFF on installs updating from v0.11.4.
    // ------------------------------------------------------------------

    @Test
    fun `a fresh install's baseline classifies as fresh and never writes a set`() = runTest {
        activate("userA")
        // No migration marker, no legacy flat keys: a fresh install. The
        // fold claims itself (one-shot) but writes nothing, so the absent
        // set keeps serving the spec default with the v3 pair visible.
        store.ensureV3UpgradeBaseline("userA")
        assertNull(raw()[stringPreferencesKey("u_userA::home_enabled_section_types")])
        assertEquals(HomeSectionType.CONFIGURABLE.toSet(), slice().enabledHomeSectionTypes)
        assertEquals(true, raw()[booleanPreferencesKey("home_v3_upgrade_baseline_done")])
    }

    @Test
    fun `a namespacing-era install baselines the v3 pair off for the first active user`() = runTest {
        // HOME_NS_MIGRATED = true: the install ran a pre-v0.11.5 version.
        // The user never persisted a set, so the fold materializes the
        // default minus the v3 pair, stamped current — home keeps exactly
        // the rows it had.
        dataStore.edit { it[booleanPreferencesKey("home_ns_migrated")] = true }
        activate("userA")
        store.ensureV3UpgradeBaseline("userA")
        assertEquals(
            HomeSectionType.CONFIGURABLE.toSet() -
                setOf(HomeSectionType.UPCOMING, HomeSectionType.MY_MEDIA),
            slice().enabledHomeSectionTypes,
        )
        assertEquals(
            HomeDiscoveryPreferenceSpecs.HOME_ENABLED_SECTION_TYPES_CURRENT_VERSION,
            slice().enabledHomeSectionTypesVersion,
        )
        // The baselined set is a real persisted set: a later toggle is
        // verbatim and never resurrects the pair.
        store.setSectionVisible(HomeSectionType.LATEST_MEDIA, visible = false)
        assertEquals(
            HomeSectionType.CONFIGURABLE.toSet() -
                setOf(HomeSectionType.UPCOMING, HomeSectionType.MY_MEDIA, HomeSectionType.LATEST_MEDIA),
            slice().enabledHomeSectionTypes,
        )
    }

    @Test
    fun `the v3 baseline leaves an already-persisted set verbatim`() = runTest {
        // A user who DID touch section config pre-v0.11.5: their set (which
        // lacks the pair) is respected as-is — the fold must not overwrite
        // it, and the read must not union the pair in either.
        dataStore.edit {
            it[booleanPreferencesKey("home_ns_migrated")] = true
            it[stringPreferencesKey("u_userA::home_enabled_section_types")] =
                """["CONTINUE_WATCHING","DISCOVER"]"""
            it[intPreferencesKey("u_userA::home_enabled_section_types_version")] = 2
        }
        activate("userA")
        store.ensureV3UpgradeBaseline("userA")
        assertEquals(
            setOf(HomeSectionType.CONTINUE_WATCHING, HomeSectionType.DISCOVER),
            slice().enabledHomeSectionTypes,
        )
        // The stamp is untouched — still the v2 write the fold found.
        assertEquals(2, slice().enabledHomeSectionTypesVersion)
    }

    @Test
    fun `a pre-namespacing install is classified by its legacy flat keys`() = runTest {
        // An older install whose marker was never set but whose legacy flat
        // keys are still on disk (the copy fold never deletes them) — the
        // key presence must classify it as updating too.
        dataStore.edit { it[booleanPreferencesKey("home_hero_enabled")] = false }
        activate("userA")
        store.ensureV3UpgradeBaseline("userA")
        assertEquals(
            HomeSectionType.CONFIGURABLE.toSet() -
                setOf(HomeSectionType.UPCOMING, HomeSectionType.MY_MEDIA),
            slice().enabledHomeSectionTypes,
        )
    }

    // ------------------------------------------------------------------
    // Per-user keying
    // ------------------------------------------------------------------

    @Test
    fun `user B does not inherit user A's configuration`() = runTest {
        activate("userA")
        store.setHomeSectionOrder(listOf(HomeSectionType.NEXT_UP))
        store.setNextUpExcludedSeriesIds(setOf("seriesA1"))
        store.hideCwItem("cwA1")
        store.ensureNamespacedMigration("userA")
        val aSlice = slice()
        assertEquals(setOf("seriesA1"), aSlice.nextUpExcludedSeriesIds)
        assertEquals(setOf("cwA1"), aSlice.hiddenCwItemIds)
        assertEquals(HomeSectionType.NEXT_UP, aSlice.homeSectionOrder.first())

        // Switch to B: everything falls back to defaults — B starts clean.
        activate("userB")
        store.ensureNamespacedMigration("userB")
        val bSlice = slice()
        assertTrue(bSlice.nextUpExcludedSeriesIds.isEmpty())
        assertTrue(bSlice.hiddenCwItemIds.isEmpty())
        assertEquals(HomeSectionType.CONFIGURABLE, bSlice.homeSectionOrder)

        // Switch back to A: A's values are intact.
        activate("userA")
        val aAgain = slice()
        assertEquals(setOf("seriesA1"), aAgain.nextUpExcludedSeriesIds)
        assertEquals(setOf("cwA1"), aAgain.hiddenCwItemIds)
        assertEquals(HomeSectionType.NEXT_UP, aAgain.homeSectionOrder.first())
    }

    @Test
    fun `homeDiscovery flow re-derives on user switch`() = runTest {
        // The reactive StateFlow must serve each active user their own slice.
        // Bounded wait: the committed state is asserted separately below.
        activate("userA")
        store.setHomeMode(HomeMode.MUSIC)
        val aFlow = withTimeoutOrNull(10_000) { store.homeDiscovery.first { it.homeMode == HomeMode.MUSIC } }
        assertNotNull(aFlow, "user A's slice never reached homeDiscovery")

        activate("userB")
        val bFlow = withTimeoutOrNull(10_000) { store.homeDiscovery.first { it.homeMode == HomeMode.VIDEO } }
        assertNotNull(bFlow, "user B's default slice never reached homeDiscovery")

        // And the underlying keys are per-user on disk.
        assertEquals(HomeMode.MUSIC.name, raw()[stringPreferencesKey("u_userA::home_mode")])
        assertNull(raw()[stringPreferencesKey("u_userB::home_mode")])
    }

    @Test
    fun `corrupt home_mode falls back to the default, siblings keep real values`() = runTest {
        activate("userA")
        store.setNextUpMaxDays(5)
        dataStore.edit { it[stringPreferencesKey("u_userA::home_mode")] = "nonsense" }
        val corrupt = slice()
        assertEquals(HomeMode.VIDEO, corrupt.homeMode)
        assertEquals(5, corrupt.nextUpMaxDays)

        // A valid value still parses once rewritten through the setter.
        store.setHomeMode(HomeMode.MUSIC)
        assertEquals(HomeMode.MUSIC, slice().homeMode)
    }

    @Test
    fun `legacy flat keys are claimed by the first active user`() = runTest {
        // Legacy (pre-namespacing) install: flat keys, no marker.
        dataStore.edit {
            it[stringPreferencesKey("home_section_order")] = """["NEXT_UP"]"""
            it[stringPreferencesKey("next_up_excluded_series_ids")] = """["legacySeries"]"""
            it[booleanPreferencesKey("home_hero_enabled")] = false
        }
        activate("userA")
        store.ensureNamespacedMigration("userA")
        val aSlice = slice()
        assertEquals(setOf("legacySeries"), aSlice.nextUpExcludedSeriesIds)
        assertEquals(false, aSlice.homeHeroEnabled)
        // The claimed legacy order (NEXT_UP only) re-inserts the missing
        // sections at their default positions around it — the order twin of
        // the enabled-set version union. The claiming itself is proven by
        // the two sibling assertions above; a partial legacy order cannot
        // drag its tail-first spelling into the rebuilt list.
        assertEquals(
            listOf(
                HomeSectionType.CONTINUE_WATCHING,
                HomeSectionType.CONTINUE_READING,
                HomeSectionType.NEXT_UP,
                HomeSectionType.UPCOMING,
                HomeSectionType.MY_MEDIA,
                HomeSectionType.LATEST_MEDIA,
                HomeSectionType.RECENTLY_ADDED,
                HomeSectionType.RECOMMENDATIONS,
                HomeSectionType.DISCOVER,
                HomeSectionType.LEAVING_SOON,
            ),
            aSlice.homeSectionOrder,
        )

        // The u_A:: copies exist and the global marker is set.
        assertEquals(raw()[stringPreferencesKey("u_userA::next_up_excluded_series_ids")], """["legacySeries"]""")
        assertEquals(false, raw()[booleanPreferencesKey("u_userA::home_hero_enabled")])
        assertEquals(true, raw()[booleanPreferencesKey("home_ns_migrated")])

        // A later user does NOT inherit the legacy values.
        activate("userB")
        store.ensureNamespacedMigration("userB")
        val bSlice = slice()
        assertTrue(bSlice.nextUpExcludedSeriesIds.isEmpty())
        assertEquals(HomeSectionType.CONFIGURABLE, bSlice.homeSectionOrder)
        assertEquals(true, bSlice.homeHeroEnabled)
        assertNull(raw()[stringPreferencesKey("u_userB::next_up_excluded_series_ids")])
    }

    @Test
    fun `legacy string-typed bool and int slots are parsed into typed namespaced copies`() = runTest {
        // Pre-typed-migration install: the bool/int home keys still hold their
        // legacy STRING form, and the typed-key migration (an unordered
        // concurrent init launch) has not converted them when the namespace
        // edit runs. The copy must parse the strings into the TYPED namespaced
        // slot — a raw string copy would read as the default once the global
        // typed-migration flag disables the read-side string fallback.
        dataStore.edit {
            it[stringPreferencesKey("home_hero_enabled")] = "false"
            it[stringPreferencesKey("next_up_max_days")] = "14"
        }
        activate("userA")
        store.ensureNamespacedMigration("userA")

        // The slice reflects the legacy values...
        val slice = slice()
        assertEquals(false, slice.homeHeroEnabled)
        assertEquals(14, slice.nextUpMaxDays)
        // ...and the namespaced copies are TYPED, not string (a typed read of a
        // string slot would throw ClassCastException, failing this test).
        assertEquals(false, raw()[booleanPreferencesKey("u_userA::home_hero_enabled")])
        assertEquals(14, raw()[intPreferencesKey("u_userA::next_up_max_days")])
    }

    @Test
    fun `migration is idempotent and never clobbers newer values`() = runTest {
        dataStore.edit {
            it[stringPreferencesKey("next_up_excluded_series_ids")] = """["legacySeries"]"""
        }
        activate("userA")
        store.ensureNamespacedMigration("userA")
        assertEquals(setOf("legacySeries"), slice().nextUpExcludedSeriesIds)

        // A writes a newer value post-migration, then the migration re-runs —
        // it must fast-path on the global marker and keep the newer value.
        store.setNextUpExcludedSeriesIds(setOf("newer"))
        store.ensureNamespacedMigration("userA")
        assertEquals(setOf("newer"), slice().nextUpExcludedSeriesIds)

        // Other users' reads never re-claim either.
        activate("userB")
        store.ensureNamespacedMigration("userB")
        assertTrue(slice().nextUpExcludedSeriesIds.isEmpty())
        activate("userA")
        store.ensureNamespacedMigration("userA")
        assertEquals(setOf("newer"), slice().nextUpExcludedSeriesIds)
        assertEquals(true, raw()[booleanPreferencesKey("home_ns_migrated")])
    }

    @Test
    fun `no active user reads defaults and writes are skipped`() = runTest {
        // Read: the pre-login slice is exactly the default projection.
        assertEquals(HomeDiscoverySlice(), store.homeDiscovery.first())
        assertEquals(HomeDiscoverySlice(), slice())

        // Write: no exception, and nothing lands anywhere (no namespace
        // exists pre-login — home config is unreachable before sign-in).
        store.setHomeMode(HomeMode.MUSIC)
        store.setHomeSectionOrder(listOf(HomeSectionType.NEXT_UP))
        val raw = raw()
        assertTrue(raw.asMap().keys.none { it.name.startsWith("u_") }, "expected no namespaced keys, got: " + raw.asMap().keys.joinToString { it.name })
        assertEquals(HomeMode.VIDEO, slice().homeMode)
    }

    @Test
    fun `factory reset clears both users' namespaced keys, legacy keys and the marker`() = runTest {
        // The constructor-ordering race lived HERE, not in
        // setup: createUserPreferencesStore() builds a fresh HomeDiscoveryStore
        // whose init subscribes an ensureNamespacedMigration collector against
        // the FIRST activeUserId emission it processes. Constructed at the
        // reset (the old shape), that first emission — userB, still active
        // after the reset — could be processed AFTER the reset edit committed
        // under full-suite load; the marker was gone, so the migration
        // legitimately re-ran ("the next user activation retries", by design)
        // and re-set home_ns_migrated from the cleared store, failing the
        // marker assertion below. Building the facade BEFORE any activation
        // makes the collector's first emission the signed-out state; it then
        // migrates during this test's own activations (idempotent, well
        // before the reset). Post-reset safety is the Unconfined-inline
        // resumption + DataStore-actor FIFO ordering: the collector processes
        // the (unchanged) activeUserId chain and goes quiescent before the
        // test's reset edit commits, and distinctUntilChanged merely dedupes
        // what was already processed — no fresh subscription exists on the
        // far side of the reset edit either way.
        val facade = createUserPreferencesStore(scope, dataStore)

        // Two users with namespaced state, plus a leftover legacy flat key.
        activate("userA")
        store.setHomeMode(HomeMode.MUSIC)
        store.setNextUpExcludedSeriesIds(setOf("a1"))
        store.ensureNamespacedMigration("userA")
        activate("userB")
        store.setHomeMode(HomeMode.MUSIC)
        store.ensureNamespacedMigration("userB")
        dataStore.edit { it[stringPreferencesKey("home_mode")] = HomeMode.MUSIC.name }
        // A user id containing "::" (setActiveSession's user-id input is unvalidated) must
        // not defeat the stripping: the canonical suffix sits after the LAST
        // separator, so this key parses as user "a::b" / canonical home_mode.
        dataStore.edit { it[stringPreferencesKey("u_a::b::home_mode")] = HomeMode.MUSIC.name }

        // Factory reset drives the facade's HOME_DISCOVERY category.
        facade.resetCategory(PreferenceResetCategory.HOME_DISCOVERY)

        val raw = raw()
        assertTrue(raw.asMap().keys.none { it.name.startsWith("u_") }, "expected no namespaced keys, got: " + raw.asMap().keys.joinToString { it.name })
        assertNull(raw[stringPreferencesKey("u_a::b::home_mode")])
        assertNull(raw[stringPreferencesKey("home_mode")])
        assertNull(raw[stringPreferencesKey("next_up_excluded_series_ids")])
        assertNull(raw[booleanPreferencesKey("home_ns_migrated")])

        // The still-active user (B) reads defaults again.
        assertEquals(HomeMode.VIDEO, slice().homeMode)
    }

    @Test
    fun `backup restore applies canonical payload into the current user's namespace`() = runTest {
        activate("userA")
        // A backup carries canonical (user-portable) values; restoring it
        // writes into whoever is active — userA here.
        store.restore(
            HomeDiscoverySlice(
                homeMode = HomeMode.MUSIC,
                nextUpExcludedSeriesIds = setOf("fromBackup"),
                antiSpoilerHome = true,
                myMediaHiddenLibraryIds = setOf("hiddenLib"),
                homeAnnouncedVersion = 2,
            ),
        )
        val restored = slice()
        assertEquals(HomeMode.MUSIC, restored.homeMode)
        assertEquals(setOf("fromBackup"), restored.nextUpExcludedSeriesIds)
        assertEquals(true, restored.antiSpoilerHome)
        assertEquals(setOf("hiddenLib"), restored.myMediaHiddenLibraryIds)
        assertEquals(2, restored.homeAnnouncedVersion)
        assertEquals(HomeMode.MUSIC.name, raw()[stringPreferencesKey("u_userA::home_mode")])

        // Another user stays untouched by the restore.
        activate("userB")
        val bSlice = slice()
        assertEquals(HomeMode.VIDEO, bSlice.homeMode)
        assertTrue(bSlice.nextUpExcludedSeriesIds.isEmpty())
        assertNull(raw()[stringPreferencesKey("u_userB::home_mode")])
    }

    // ------------------------------------------------------------------
    // The layoutRevision dirty signal + the applyLayout restore helper
    // ------------------------------------------------------------------

    @Test
    fun `layoutRevision bumps on layout commands only`() = runTest {
        activate("userA")
        assertEquals(0, store.layoutRevision.value)

        // Every command writing a HomeLayoutConfig payload domain bumps once.
        store.setEnabledHomeSectionTypes(setOf(HomeSectionType.NEXT_UP))
        assertEquals(1, store.layoutRevision.value)
        store.moveSection(HomeSectionType.NEXT_UP, up = true)
        assertEquals(2, store.layoutRevision.value)
        store.setSectionVisible(HomeSectionType.RECENTLY_ADDED, visible = false)
        assertEquals(3, store.layoutRevision.value)
        store.setPinnedHomeSections(emptyList())
        assertEquals(4, store.layoutRevision.value)
        store.setDiscoverRows(emptyList())
        assertEquals(5, store.layoutRevision.value)
        store.setLibraryHomeSectionOverrides(emptyMap())
        assertEquals(6, store.layoutRevision.value)
        store.setMergeContinueWatchingAndNextUp(true)
        assertEquals(7, store.layoutRevision.value)
        store.setNextUpMaxDays(14)
        assertEquals(8, store.layoutRevision.value)
        store.setNextUpRewatching(true)
        assertEquals(9, store.layoutRevision.value)
        store.setHomeHeroEnabled(false)
        assertEquals(10, store.layoutRevision.value)
        store.setContinueWatchingClickBehavior(ContinueWatchingClickBehavior.PLAY)
        assertEquals(11, store.layoutRevision.value)
        store.addPinnedHomeSection(PinnedHomeSection(PinnedSectionType.COLLECTION, "col1", "Movies"))
        assertEquals(12, store.layoutRevision.value)
        store.removePinnedHomeSection("COLLECTION_col1")
        assertEquals(13, store.layoutRevision.value)
        store.upsertDiscoverRow(DiscoverRowConfig(id = "dr1", title = "Space"))
        assertEquals(14, store.layoutRevision.value)
        store.setDiscoverRowEnabled("dr1", enabled = false)
        assertEquals(15, store.layoutRevision.value)
        store.moveDiscoverRow("dr1", up = true)
        assertEquals(16, store.layoutRevision.value)
        store.removeDiscoverRow("dr1")
        assertEquals(17, store.layoutRevision.value)

        // Non-layout commands (behavioral knobs outside the payload) never bump.
        store.setHomeMode(HomeMode.MUSIC)
        store.setHideWatchedItems(true)
        store.setNextUpExcludedSeriesIds(setOf("s1"))
        store.setLayoutAutopush(true)
        assertEquals(17, store.layoutRevision.value)

        // The full-slice backup restore touches layout domains — one bump.
        store.restore(HomeDiscoverySlice(homeMode = HomeMode.MUSIC))
        assertEquals(18, store.layoutRevision.value)
    }

    @Test
    fun `layoutRevision never bumps on skipped pre-login writes`() = runTest {
        // No active user: the edit is skipped, so no namespace was written and
        // the dirty signal must stay quiet (the controller would otherwise
        // debounce-push a phantom change on the next sign-in).
        store.setEnabledHomeSectionTypes(setOf(HomeSectionType.NEXT_UP))
        assertEquals(0, store.layoutRevision.value)
    }

    @Test
    fun `applyLayout routes every payload domain through the store commands`() = runTest {
        activate("userA")
        // Seed the opposite values first so every apply is observable.
        store.setMergeContinueWatchingAndNextUp(true)
        store.setNextUpRewatching(true)

        val config = HomeLayoutConfig(
            enabledHomeSectionTypes = setOf(HomeSectionType.NEXT_UP, HomeSectionType.RECENTLY_ADDED),
            homeSectionOrder = listOf(HomeSectionType.RECENTLY_ADDED, HomeSectionType.NEXT_UP),
            libraryHomeSectionOverrides = mapOf("lib1" to setOf(HomeSectionType.LATEST_MEDIA)),
            mergeContinueWatchingAndNextUp = false,
            nextUpMaxDays = 30,
            nextUpRewatching = false,
            pinnedHomeSections = listOf(PinnedHomeSection(PinnedSectionType.COLLECTION, "col1", "Movies")),
            discoverRows = listOf(DiscoverRowConfig(id = "dr1", title = "Space")),
            homeHeroEnabled = false,
            continueWatchingClickBehavior = ContinueWatchingClickBehavior.PLAY,
        )
        val before = store.layoutRevision.value
        store.applyLayout(config)
        // One bump per routed setter — the same dirty signal a hand-tuned
        // layout produces, so the autopush treats a restore like any edit.
        assertEquals(before + 10, store.layoutRevision.value)

        val applied = slice()
        assertEquals(setOf(HomeSectionType.NEXT_UP, HomeSectionType.RECENTLY_ADDED), applied.enabledHomeSectionTypes)
        // The order setter normalizes (missing configurables append), so the
        // two configured sections lead and the configurable set is complete.
        assertEquals(listOf(HomeSectionType.RECENTLY_ADDED, HomeSectionType.NEXT_UP), applied.homeSectionOrder.take(2))
        assertEquals(HomeSectionType.CONFIGURABLE.toSet(), applied.homeSectionOrder.toSet())
        assertEquals(mapOf("lib1" to setOf(HomeSectionType.LATEST_MEDIA)), applied.libraryHomeSectionOverrides)
        assertEquals(false, applied.mergeContinueWatchingAndNextUp)
        assertEquals(30, applied.nextUpMaxDays)
        assertEquals(false, applied.nextUpRewatching)
        assertEquals(listOf(PinnedHomeSection(PinnedSectionType.COLLECTION, "col1", "Movies")), applied.pinnedHomeSections)
        assertEquals(listOf(DiscoverRowConfig(id = "dr1", title = "Space")), applied.discoverRows)
        assertEquals(false, applied.homeHeroEnabled)
        assertEquals(ContinueWatchingClickBehavior.PLAY, applied.continueWatchingClickBehavior)
    }
}

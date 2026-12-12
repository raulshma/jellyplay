package com.raulshma.jellyplay.core.datastore.home

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.raulshma.jellyplay.core.datastore.TestDataStoreProvider
import com.raulshma.jellyplay.core.datastore.UserNamespacedKeys
import com.raulshma.jellyplay.core.datastore.cancelGraphInitCollectors
import com.raulshma.jellyplay.core.datastore.identity.ServerIdentityStore
import com.raulshma.jellyplay.core.model.ContinueWatchingClickBehavior
import com.raulshma.jellyplay.core.model.DiscoverRowConfig
import com.raulshma.jellyplay.core.model.HomeHeroStyle
import com.raulshma.jellyplay.core.model.HomeLayoutConfig
import com.raulshma.jellyplay.core.model.HomeLayoutPreset
import com.raulshma.jellyplay.core.model.HomeMode
import com.raulshma.jellyplay.core.model.HomeSectionType
import com.raulshma.jellyplay.core.model.HomeDiscoveryPreferenceSpecsDefaults
import com.raulshma.jellyplay.core.model.PinnedHomeSection
import com.raulshma.jellyplay.core.model.PinnedSectionType
import com.raulshma.jellyplay.core.model.PreferenceResetCategory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Guards the derivation integrity for the home discovery domain: the
 * [HomeDiscoveryPreferenceSpecs] rows are the single declaration of every
 * key's wire name / storage type / default / reset category, and
 * `HomeDiscoveryStore` derives its `Keys` members, its per-user key set (via
 * the spec-side key-rebuild hook), its migration copy lists, and its reset
 * lists from them — so a wire-name, storage-type or reset-category drift would
 * silently change what is read from disk or wiped on reset. These tests pin
 * the derivation to the exact legacy strings the pre-spec hand-written store
 * carried; the behavioral safety net (namespacing, the first-user-claims
 * migration, section-config commands) stays in [HomeDiscoveryStoreTest].
 */
class HomeDiscoverySpecDerivationTest {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
    private lateinit var store: HomeDiscoveryStore
    private lateinit var identityStore: ServerIdentityStore
    private lateinit var dataStore: DataStore<Preferences>

    @BeforeTest
    fun setup() {
        runBlocking {
            dataStore = TestDataStoreProvider.get()
            dataStore.edit { it.clear() }
            identityStore = ServerIdentityStore(dataStore, scope)
            store = HomeDiscoveryStore(dataStore, scope, identityStore)
            store.homeDiscovery.first()
        }
    }

    @AfterTest
    fun tearDown() {
        cancelGraphInitCollectors(scope)
    }

    private suspend fun activate(userId: String) = identityStore.setActiveSession("srv-1", userId)

    private suspend fun raw(): Preferences = dataStore.data.first()

    /**
     * The legacy wire name → stored value type each slot must keep — the exact
     * expectations the hand-written pre-spec store encoded at every read/write
     * site (the JSON blobs and enum slots are STRING-typed on disk). The
     * home rows follow the same storage spellings: the two JSON
     * string-set slices are STRING, the internal visit stamp is LONG, the
     * announce-once stamp is INT, and the feature toggles are BOOLEAN.
     */
    private val expectedStoredType: Map<String, kotlin.reflect.KClass<*>> = mapOf(
        "home_mode" to String::class,
        "home_hero_enabled" to Boolean::class,
        "home_hero_style" to String::class,
        "home_hero_height" to String::class,
        "home_hero_slideshow_interval_sec" to Int::class,
        "home_hero_video_enabled" to Boolean::class,
        "home_hero_video_tv_enabled" to Boolean::class,
        "home_backdrop_enabled" to Boolean::class,
        "home_focus_backdrop" to Boolean::class,
        "home_stats_card" to Boolean::class,
        "home_genre_rail" to Boolean::class,
        "home_presence_chips" to Boolean::class,
        "home_new_section_announcements" to Boolean::class,
        "home_enabled_section_types" to String::class,
        "home_enabled_section_types_version" to Int::class,
        "home_section_order" to String::class,
        "home_library_section_overrides" to String::class,
        "home_hidden_library_section_ids" to String::class,
        "pinned_home_sections" to String::class,
        "home_discover_rows" to String::class,
        "home_layout_presets" to String::class,
        "home_layout_autopush" to Boolean::class,
        "continue_watching_click_behavior" to String::class,
        "show_unwatched_badge" to Boolean::class,
        "hide_watched_items" to Boolean::class,
        "show_watched_checkmark" to Boolean::class,
        "show_external_ratings" to Boolean::class,
        "show_quality_badges" to Boolean::class,
        "show_new_badges" to Boolean::class,
        "home_trickplay_preview" to Boolean::class,
        "anti_spoiler_home" to Boolean::class,
        "merge_continue_watching_next_up" to Boolean::class,
        "next_up_max_days" to Int::class,
        "next_up_rewatching" to Boolean::class,
        "classic_rows" to Boolean::class,
        "home_cw_exclude_active_sessions" to Boolean::class,
        "next_up_excluded_series_ids" to String::class,
        "hidden_cw_item_ids" to String::class,
        "last_viewed_season_by_series" to String::class,
        "my_media_hidden_library_ids" to String::class,
        "theme_music_muted_series_ids" to String::class,
        "home_last_visit_epoch_ms" to Long::class,
        "home_announced_version" to Int::class,
        "show_clock_on_home" to Boolean::class,
        "show_settings_in_home_search" to Boolean::class,
        "hide_top_header_on_scroll" to Boolean::class,
        "home_greeting_enabled" to Boolean::class,
        "home_hide_see_all" to Boolean::class,
        "home_card_scale" to String::class,
        "home_card_corner_radius" to Int::class,
        "home_show_mode_switch" to Boolean::class,
        "home_clock_show_date" to Boolean::class,
        "home_newsletter_banner_enabled" to Boolean::class,
        "home_always_show_user_switcher" to Boolean::class,
        "home_cw_progress_style" to String::class,
        "home_presence_chips_limit" to Int::class,
        "home_genre_rail_limit" to Int::class,
        "home_ask_continue_remember" to Boolean::class,
        "home_rows_animations" to Boolean::class,
        "home_opaque_dock" to Boolean::class,
        "home_pre_section_order" to String::class,
        "home_new_badge_sections" to String::class,
        "home_refresh_cadence" to String::class,
        "home_hero_idle_rotation_ms" to Int::class,
        "hero_scroll_defer" to Boolean::class,
        "home_discover_pattern" to String::class,
        "home_newsletter_window" to String::class,
        "home_presence_poll_seconds" to Int::class,
        "home_trickplay_peek_ms" to Int::class,
        "home_search_results_height_dp" to Int::class,
        "home_my_media_columns" to Int::class,
        "home_stats_metrics" to String::class,
        "home_new_badge_days" to Int::class,
        "home_row_unwatched_counters" to Boolean::class,
        "home_hero_random_start" to Boolean::class,
        "home_ns_migrated" to Boolean::class,
        "home_v3_upgrade_baseline_done" to Boolean::class,
    )

    private fun expectedKey(name: String, type: kotlin.reflect.KClass<*>): Preferences.Key<*> = when (type) {
        Boolean::class -> booleanPreferencesKey(name)
        Int::class -> intPreferencesKey(name)
        Long::class -> longPreferencesKey(name)
        String::class -> stringPreferencesKey(name)
        else -> error("unexpected storage type for $name")
    }

    @Test
    fun `every spec row's derived key matches the store's declared Keys`() {
        val declared = com.raulshma.jellyplay.core.datastore.reflectKeys(HomeDiscoveryStore.Keys)
            .associateBy { it.name }
        val rows = HomeDiscoveryPreferenceSpecs.all.associateBy { it.keyName }

        // Same key set: a row without a Keys member (or vice versa) means the
        // store and its declaration have drifted.
        assertEquals(expectedStoredType.keys, rows.keys)
        assertEquals(rows.keys, declared.keys)

        rows.forEach { (name, spec) ->
            assertEquals(spec.typedKey(), declared.getValue(name), "key drift on $name")
        }
    }

    @Test
    fun `every row rebuilds its legacy storage type`() {
        // The JSON/enum rows are declaration-only rows (the store's
        // per-user reader supplies their codec), so the write-type pin of the
        // playback test does not apply — the STORAGE pin is the typed key each
        // row rebuilds from its wire name (Preferences.Key equality is
        // class-sensitive, so this pins the slot type per row).
        HomeDiscoveryPreferenceSpecs.all.forEach { spec ->
            assertEquals(
                expectedKey(spec.keyName, expectedStoredType.getValue(spec.keyName)),
                spec.typedKey(),
                "storage drift on ${spec.keyName}",
            )
        }
    }

    @Test
    fun `resetKeysFor returns exactly the HOME_DISCOVERY-category keys`() {
        val storeKeys = store.resetKeysFor(PreferenceResetCategory.HOME_DISCOVERY).map { it.name }
        // The exact keys the declaration carries (the legacy/canonical flat
        // keys — the home rows included — plus the hidden-library
        // migration source and the global namespace marker).
        assertEquals(expectedStoredType.keys.sorted(), storeKeys.sorted())
        PreferenceResetCategory.entries
            .filter { it != PreferenceResetCategory.HOME_DISCOVERY }
            .forEach { category ->
                assertTrue(store.resetKeysFor(category).isEmpty(), "$category unexpectedly non-empty")
            }
    }

    @Test
    fun `the model-side canonical mirrors match the spec's canonical sets`() {
        // HomeDiscoveryPreferenceSpecsDefaults mirrors the spec's canonical
        // CSV token sets core-side (the projection's defaults must not
        // reference the datastore module), so the mirror is pinned against
        // the declaration — a vocabulary change here must move both.
        assertEquals(
            HomeDiscoveryPreferenceSpecs.HOME_PRE_SECTION_ORDER_CANONICAL,
            HomeDiscoveryPreferenceSpecsDefaults.PRE_SECTION_ORDER_CANONICAL,
        )
        assertEquals(
            HomeDiscoveryPreferenceSpecs.HOME_STATS_METRICS_CANONICAL.toSet(),
            HomeDiscoveryPreferenceSpecsDefaults.STATS_METRICS_CANONICAL,
        )
        assertEquals(
            HomeDiscoveryPreferenceSpecs.HOME_NEW_BADGE_SECTIONS_CANONICAL.toSet(),
            HomeDiscoveryPreferenceSpecsDefaults.NEW_BADGE_SECTIONS_CANONICAL,
        )
    }

    @Test
    fun `the namespace migration copy lists derive from the rows by storage`() {
        // legacyKeys: every row except the global markers.
        assertEquals(
            expectedStoredType.keys
                .filter { it != "home_ns_migrated" && it != "home_v3_upgrade_baseline_done" }.sorted(),
            HomeDiscoveryPreferenceSpecs.legacyKeys.map { it.name }.sorted(),
        )

        val migrationNames = HomeDiscoveryPreferenceSpecs.migrationRows.map { it.keyName }
        // The hidden-library key is a migration SOURCE only, and the markers
        // are global — none is ever a copy destination.
        assertFalse("home_hidden_library_section_ids" in migrationNames)
        assertFalse("home_ns_migrated" in migrationNames)
        assertFalse("home_v3_upgrade_baseline_done" in migrationNames)
        assertEquals(expectedStoredType.size - 3, migrationNames.size)

        // The per-type copy lists, exactly the hand-written predecessor's
        // three lists (booleans, ints, strings — enum slots included) plus
        // the home rows. The LONG visit stamp
        // (`home_last_visit_epoch_ms`) rides NO copy list by design: it is a
        // brand-new key with no legacy flat presence to migrate.
        assertEquals(
            listOf(
                "anti_spoiler_home",
                "classic_rows",
                "hide_top_header_on_scroll",
                "hide_watched_items",
                "home_always_show_user_switcher",
                "home_ask_continue_remember",
                "home_backdrop_enabled",
                "home_clock_show_date",
                "home_cw_exclude_active_sessions",
                "home_focus_backdrop",
                "home_genre_rail",
                "home_greeting_enabled",
                "home_hero_enabled",
                "home_hero_video_enabled",
                "home_hero_video_tv_enabled",
                "home_hide_see_all",
                "home_layout_autopush",
                "home_new_section_announcements",
                "home_newsletter_banner_enabled",
                "home_opaque_dock",
                "home_presence_chips",
                "home_rows_animations",
                "home_row_unwatched_counters",
                "home_show_mode_switch",
                "home_stats_card",
                "home_trickplay_preview",
                "hero_scroll_defer",
                "home_hero_random_start",
                "merge_continue_watching_next_up",
                "next_up_rewatching",
                "show_clock_on_home",
                "show_external_ratings",
                "show_new_badges",
                "show_quality_badges",
                "show_settings_in_home_search",
                "show_unwatched_badge",
                "show_watched_checkmark",
            ).sorted(),
            HomeDiscoveryPreferenceSpecs.booleanCopyRows.map { it.keyName }.sorted(),
        )
        assertEquals(
            listOf(
                "home_announced_version",
                "home_card_corner_radius",
                "home_enabled_section_types_version",
                "home_genre_rail_limit",
                "home_hero_idle_rotation_ms",
                "home_hero_slideshow_interval_sec",
                "home_my_media_columns",
                "home_new_badge_days",
                "home_presence_chips_limit",
                "home_presence_poll_seconds",
                "home_search_results_height_dp",
                "home_trickplay_peek_ms",
                "next_up_max_days",
            ).sorted(),
            HomeDiscoveryPreferenceSpecs.intCopyRows.map { it.keyName }.sorted(),
        )
        assertEquals(
            listOf(
                "continue_watching_click_behavior",
                "home_card_scale",
                "home_cw_progress_style",
                "home_discover_pattern",
                "home_discover_rows",
                "home_enabled_section_types",
                "home_hero_height",
                "home_hero_style",
                "home_layout_presets",
                "home_library_section_overrides",
                "home_mode",
                "home_new_badge_sections",
                "home_newsletter_window",
                "home_pre_section_order",
                "home_refresh_cadence",
                "home_section_order",
                "home_stats_metrics",
                "hidden_cw_item_ids",
                "last_viewed_season_by_series",
                "my_media_hidden_library_ids",
                "next_up_excluded_series_ids",
                "pinned_home_sections",
                "theme_music_muted_series_ids",
            ).sorted(),
            HomeDiscoveryPreferenceSpecs.stringCopyRows.map { it.keyName }.sorted(),
        )
    }

    // ------------------------------------------------------------------
    // The per-user key-rebuild hook
    // ------------------------------------------------------------------

    @Test
    fun `the per-user hook rebuilds namespaced keys from the one declared wire name`() {
        val userId = "user7"
        assertEquals("u_user7::home_hero_enabled", HomeDiscoveryPreferenceSpecs.HOME_HERO_ENABLED.userKey(userId).name)
        assertEquals(
            booleanPreferencesKey("u_user7::home_hero_enabled"),
            HomeDiscoveryPreferenceSpecs.HOME_HERO_ENABLED.userKey(userId),
        )
        assertEquals(
            intPreferencesKey("u_user7::next_up_max_days"),
            HomeDiscoveryPreferenceSpecs.NEXT_UP_MAX_DAYS.userKey(userId),
        )
        assertEquals(
            stringPreferencesKey("u_user7::home_section_order"),
            HomeDiscoveryPreferenceSpecs.HOME_SECTION_ORDER.rawUserKey(userId),
        )
        // The grammar is UserNamespacedKeys' — including the last-:: split for
        // ::-bearing user ids.
        assertEquals(
            UserNamespacedKeys.name("a::b", "home_mode"),
            HomeDiscoveryPreferenceSpecs.HOME_MODE.rawUserKey("a::b").name,
        )
    }

    @Test
    fun `readBoolForUser reads the namespaced slot with the namespaced legacy string fallback`() {
        val typed = emptyPreferences().toMutablePreferences()
        typed[booleanPreferencesKey("u_u::show_clock_on_home")] = true
        assertEquals(true, HomeDiscoveryPreferenceSpecs.SHOW_CLOCK_ON_HOME.readBoolForUser(typed, "u"))

        // Absent typed slot, legacy STRING value under the NAMESPACED name —
        // the fallback consults key.name, never the canonical flat name.
        val legacy = emptyPreferences().toMutablePreferences()
        legacy[stringPreferencesKey("u_u::home_hero_enabled")] = "false"
        assertEquals(false, HomeDiscoveryPreferenceSpecs.HOME_HERO_ENABLED.readBoolForUser(legacy, "u"))
        legacy[stringPreferencesKey("u_u::home_hero_enabled")] = "true"
        assertEquals(true, HomeDiscoveryPreferenceSpecs.HOME_HERO_ENABLED.readBoolForUser(legacy, "u"))

        // Absent everywhere → the row default.
        assertEquals(false, HomeDiscoveryPreferenceSpecs.SHOW_CLOCK_ON_HOME.readBoolForUser(emptyPreferences(), "u"))
        assertEquals(true, HomeDiscoveryPreferenceSpecs.HOME_HERO_ENABLED.readBoolForUser(emptyPreferences(), "u"))
    }

    @Test
    fun `readIntForUser and readEnumForUser parse the namespaced slots`() {
        val legacy = emptyPreferences().toMutablePreferences()
        legacy[stringPreferencesKey("u_u::next_up_max_days")] = "14"
        assertEquals(14, HomeDiscoveryPreferenceSpecs.NEXT_UP_MAX_DAYS.readIntForUser(legacy, "u"))
        assertEquals(0, HomeDiscoveryPreferenceSpecs.NEXT_UP_MAX_DAYS.readIntForUser(emptyPreferences(), "u"))

        val enumPrefs = emptyPreferences().toMutablePreferences()
        enumPrefs[stringPreferencesKey("u_u::home_mode")] = "MUSIC"
        assertEquals(HomeMode.MUSIC, HomeDiscoveryPreferenceSpecs.HOME_MODE.readEnumForUser(enumPrefs, "u"))
        // Corrupt or absent falls back to the row default (the enumRow
        // encoding's toEnumOrNull seam).
        val corrupt = emptyPreferences().toMutablePreferences()
        corrupt[stringPreferencesKey("u_u::home_mode")] = "nonsense"
        assertEquals(HomeMode.VIDEO, HomeDiscoveryPreferenceSpecs.HOME_MODE.readEnumForUser(corrupt, "u"))
        assertEquals(HomeMode.VIDEO, HomeDiscoveryPreferenceSpecs.HOME_MODE.readEnumForUser(emptyPreferences(), "u"))
    }

    // ------------------------------------------------------------------
    // The slice rows (the read-projection + restore derivation)
    // ------------------------------------------------------------------

    @Test
    fun `the slice rows are exactly the slice-bound rows, in all order`() {
        // The five rows a per-row fold cannot serve, each documented on its
        // row: the enabled-set pair (the version-union decode and its
        // restore-side stamp read/write BOTH keys as one fold and fill THREE
        // slice fields), the hidden-library migration source, and the two
        // global markers (outside every namespace, never slice fields).
        val nonSliceRows = setOf(
            HomeDiscoveryPreferenceSpecs.HOME_ENABLED_SECTION_TYPES,
            HomeDiscoveryPreferenceSpecs.HOME_ENABLED_SECTION_TYPES_VERSION,
            HomeDiscoveryPreferenceSpecs.HOME_HIDDEN_LIBRARY_SECTION_IDS,
            HomeDiscoveryPreferenceSpecs.HOME_NS_MIGRATED,
            HomeDiscoveryPreferenceSpecs.HOME_V3_UPGRADE_BASELINE_DONE,
        )
        assertEquals(
            HomeDiscoveryPreferenceSpecs.all.filterNot { it in nonSliceRows },
            HomeDiscoveryPreferenceSpecs.sliceRows.map { it.spec },
        )
    }

    @Test
    fun `restore writes and the projection reads every slice row`() = runTest {
        // Whole-derivation pin: restore → re-read must reproduce the slice
        // field-for-field over every derived row (non-default probe values
        // everywhere). The enabled-set stamp fields carry their defaults —
        // restore stamps CURRENT through the write fold, so a re-read serves
        // the persisted set at the current stamp with no union contribution.
        activate("userA")
        val probe = HomeDiscoverySlice(
            homeMode = HomeMode.MUSIC,
            homeHeroEnabled = false,
            homeHeroStyle = HomeHeroStyle.SLIDESHOW,
            homeHeroSlideshowIntervalSec = 42,
            homeHeroVideoEnabled = true,
            homeHeroVideoTvEnabled = true,
            homeBackdropEnabled = false,
            homeFocusBackdrop = true,
            homeStatsCard = true,
            homeGenreRail = true,
            homePresenceChips = true,
            homeNewSectionAnnouncements = false,
            homeSectionOrder = HomeSectionType.CONFIGURABLE.reversed(),
            libraryHomeSectionOverrides = mapOf("lib1" to setOf(HomeSectionType.LATEST_MEDIA)),
            pinnedHomeSections = listOf(PinnedHomeSection(PinnedSectionType.COLLECTION, "col1", "Movies")),
            discoverRows = listOf(DiscoverRowConfig(id = "dr1", title = "Space")),
            homeLayoutPresets = listOf(HomeLayoutPreset(id = "p1", name = "Preset", config = HomeLayoutConfig())),
            homeLayoutAutopush = true,
            continueWatchingClickBehavior = ContinueWatchingClickBehavior.PLAY,
            showUnwatchedBadge = false,
            hideWatchedItems = true,
            showWatchedCheckmark = false,
            showExternalRatings = false,
            showQualityBadges = false,
            showNewBadges = false,
            homeTrickplayPreview = false,
            antiSpoilerHome = true,
            mergeContinueWatchingAndNextUp = true,
            nextUpMaxDays = 7,
            nextUpRewatching = true,
            classicRows = true,
            excludeActiveSessions = true,
            nextUpExcludedSeriesIds = setOf("s1"),
            hiddenCwItemIds = setOf("i1"),
            lastViewedSeasonBySeries = mapOf("se1" to "sn1"),
            myMediaHiddenLibraryIds = setOf("lib1"),
            themeMusicMutedSeriesIds = setOf("se1"),
            homeLastVisitEpochMs = 1234L,
            homeAnnouncedVersion = 2,
            showClockOnHome = true,
            showSettingsInHomeSearch = false,
            hideTopHeaderOnScroll = true,
        )
        store.restore(probe)
        assertEquals(probe, store.read(raw()))
    }

    // ------------------------------------------------------------------
    // One knob's full row, pinned end-to-end through the store
    // ------------------------------------------------------------------

    @Test
    fun `show clock on home full row is derived from its spec`() = runTest {
        val row = HomeDiscoveryPreferenceSpecs.SHOW_CLOCK_ON_HOME

        // Key: the row's rebuilt canonical key IS the store's Keys member, and
        // the per-user hook rebuilds the namespaced slot from the same name.
        assertEquals("show_clock_on_home", row.keyName)
        assertEquals(HomeDiscoveryStore.Keys.SHOW_CLOCK_ON_HOME, row.typedKey())
        assertEquals(
            booleanPreferencesKey(UserNamespacedKeys.name("userA", row.keyName)),
            row.userKey("userA"),
        )
        // Default: served on absence.
        assertEquals(false, row.default)

        // Write-through: the setter writes the row's namespaced slot, the read
        // projection reads it back through the row's per-user encoding.
        activate("userA")
        store.setShowClockOnHome(true)
        assertEquals(true, raw()[booleanPreferencesKey("u_userA::show_clock_on_home")])
        assertEquals(true, store.read(raw()).showClockOnHome)

        // Restore: writes the field back through the same row.
        store.restore(HomeDiscoverySlice(showClockOnHome = false))
        assertEquals(false, raw()[booleanPreferencesKey("u_userA::show_clock_on_home")])

        // Reset: participates in the HOME_DISCOVERY category via its row.
        assertTrue(
            store.resetKeysFor(PreferenceResetCategory.HOME_DISCOVERY).contains(row.typedKey()),
        )
    }
}

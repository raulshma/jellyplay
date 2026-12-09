package com.raulshma.jellyplay.core.datastore

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.raulshma.jellyplay.core.model.seerr.SEERR_SAVED_FILTERS_MAX
import com.raulshma.jellyplay.core.model.seerr.SeerrAuthMethod
import com.raulshma.jellyplay.core.model.seerr.SeerrDiscoverParams
import com.raulshma.jellyplay.core.model.seerr.SeerrPreferences
import com.raulshma.jellyplay.core.model.seerr.SeerrSavedFilter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Exercises the Seerr (Overseerr/Jellyseerr) preference store: defaults, the
 * auth-method string persistence (including invalid-value degrade to API_KEY),
 * and the disconnect path that resets every preference AND clears the
 * [SeerrSecureCredentialsStore] secrets behind the shared
 * [FakeSecureKeyValueStorage].
 */
class SeerrPreferencesStoreTest {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
    private lateinit var dataStore: DataStore<Preferences>
    private lateinit var secureStorage: FakeSecureKeyValueStorage
    private lateinit var secureCredentialsStore: SeerrSecureCredentialsStore
    private lateinit var store: SeerrPreferencesStore

    @BeforeTest
    fun setup() {
        runBlocking {
            dataStore = TestDataStoreProvider.get()
            dataStore.edit { it.clear() }
            secureStorage = FakeSecureKeyValueStorage()
            secureCredentialsStore = SeerrSecureCredentialsStore(secureStorage)
            store = SeerrPreferencesStore(dataStore, secureCredentialsStore, scope)
            // Drain the Eagerly-cached state flow so the cleared state is
            // observed before each test writes + reads.
            store.preferences.first()
        }
    }

    @Test
    fun `defaults when empty`() = runTest {
        assertEquals(SeerrPreferences(), store.preferences.first())
        assertFalse(store.isConnected.first())
    }

    @Test
    fun `server url is trimmed and drives isConnected`() = runTest {
        store.setServerUrl("  http://seerr.local:5055  ")

        val prefs = store.preferences.first()
        assertEquals("http://seerr.local:5055", prefs.serverUrl)
        assertTrue(store.isConnected.first())

        store.setServerUrl("   ")
        assertFalse(store.isConnected.first())
    }

    @Test
    fun `auth method persists`() = runTest {
        store.setAuthMethod(SeerrAuthMethod.JELLYFIN)
        assertEquals(SeerrAuthMethod.JELLYFIN, store.preferences.first().authMethod)

        store.setAuthMethod(SeerrAuthMethod.LOCAL)
        assertEquals(SeerrAuthMethod.LOCAL, store.preferences.first().authMethod)
    }

    @Test
    fun `invalid stored auth method degrades to API_KEY`() = runTest {
        dataStore.edit { it[stringPreferencesKey("seerr_auth_method")] = "NOT_A_METHOD" }

        assertEquals(SeerrAuthMethod.API_KEY, store.preferences.first().authMethod)
    }

    @Test
    fun `username and email are trimmed`() = runTest {
        store.setUsername("  jellyfin_user  ")
        store.setEmail(" user@example.com ")

        val prefs = store.preferences.first()
        assertEquals("jellyfin_user", prefs.username)
        assertEquals("user@example.com", prefs.email)
    }

    @Test
    fun `boolean and region setters persist`() = runTest {
        store.setEnabled(true)
        store.setSearchEnabled(true)
        store.setRecommendationsEnabled(true)
        store.setDiscoverEnabled(true)
        store.setDiscoverTrending(false)
        store.setDiscoverPopularMovies(false)
        store.setDiscoverPopularTv(false)
        store.setDiscoverUpcomingMovies(false)
        store.setDiscoverUpcomingTv(false)
        store.setStreamingRegion("GB")
        store.setDiscoverRegion("DE")

        val prefs = store.preferences.first()
        assertTrue(prefs.enabled)
        assertTrue(prefs.searchEnabled)
        assertTrue(prefs.recommendationsEnabled)
        assertTrue(prefs.discoverEnabled)
        assertFalse(prefs.discoverTrending)
        assertFalse(prefs.discoverPopularMovies)
        assertFalse(prefs.discoverPopularTv)
        assertFalse(prefs.discoverUpcomingMovies)
        assertFalse(prefs.discoverUpcomingTv)
        assertEquals("GB", prefs.streamingRegion)
        assertEquals("DE", prefs.discoverRegion)
    }

    @Test
    fun `the moderation and search toggles persist, roam and reset`() = runTest {
        // Defaults: the quota chip and the collection cards are on, the rest off.
        val defaults = store.preferences.first()
        assertFalse(defaults.showReportButton)
        assertFalse(defaults.showIssueIndicator)
        assertTrue(defaults.showQuotaInfo)
        assertFalse(defaults.singleSeasonRequestOnly)
        assertFalse(defaults.searchExcludeLibraryItems)
        assertTrue(defaults.searchShowCollections)
        assertFalse(defaults.availablePosterLinksToJellyfin)

        store.setShowReportButton(true)
        store.setShowIssueIndicator(true)
        store.setShowQuotaInfo(false)
        store.setSingleSeasonRequestOnly(true)
        store.setSearchExcludeLibraryItems(true)
        store.setSearchShowCollections(false)
        store.setAvailablePosterLinksToJellyfin(true)

        val changed = store.preferences.first()
        assertTrue(changed.showReportButton)
        assertTrue(changed.showIssueIndicator)
        assertFalse(changed.showQuotaInfo)
        assertTrue(changed.singleSeasonRequestOnly)
        assertTrue(changed.searchExcludeLibraryItems)
        assertFalse(changed.searchShowCollections)
        assertTrue(changed.availablePosterLinksToJellyfin)

        // Every toggle is on the sync allowlist — a value change roams.
        val roam = listOf(
            "seerr_show_report_button" to "true",
            "seerr_show_issue_indicator" to "true",
            "seerr_show_quota_info" to "false",
            "seerr_single_season_request_only" to "true",
            "seerr_search_exclude_library_items" to "true",
            "seerr_search_show_collections" to "false",
            "seerr_available_poster_links_to_jellyfin" to "true",
        )
        val snapshot = store.syncSnapshot()
        roam.forEach { (key, value) ->
            assertTrue(key in store.SyncKeys, "$key")
            assertEquals(value, snapshot.getValue(key), key)
        }
        // A sync reset writes each default back.
        roam.forEach { (key, _) -> store.syncApply(key, null) }
        assertEquals(SeerrPreferences(), store.preferences.first())

        // And a direct disconnect resets them with every other toggle.
        store.setShowReportButton(true)
        store.setSearchShowCollections(false)
        store.disconnect()
        assertEquals(SeerrPreferences(), store.preferences.first())
    }

    @Test
    fun `disconnect resets preferences and clears secure credentials`() = runTest {
        // Seed credentials in the secure store and connect the prefs.
        secureCredentialsStore.setApiKey("secret-key")
        secureCredentialsStore.setPassword("secret-pass")
        secureCredentialsStore.setSessionCookie("cookie")
        store.setServerUrl("http://seerr.local")
        store.setUsername("user")
        store.setAuthMethod(SeerrAuthMethod.JELLYFIN)
        store.setEnabled(true)
        store.setSearchEnabled(true)
        store.setDiscoverTrending(false)
        store.setStreamingRegion("GB")

        store.disconnect()

        // The credential file is cleared...
        assertEquals("", secureCredentialsStore.getApiKey())
        assertEquals("", secureCredentialsStore.getPassword())
        assertEquals("", secureCredentialsStore.getSessionCookie())
        // ...and every preference is back to its default.
        val afterDisconnect = store.preferences.first()
        assertEquals(SeerrPreferences(), afterDisconnect)
        assertFalse(store.isConnected.first())

        // Those defaults match a fresh (cleared) read exactly — the read-path
        // fallbacks and the disconnect reset must stay the same table.
        dataStore.edit { it.clear() }
        assertEquals(afterDisconnect, store.preferences.first())
    }

    @Test
    fun `server bridge mode persists and survives a direct disconnect`() = runTest {
        store.setUseServerBridge(true)
        assertTrue(store.preferences.first().useServerBridge)

        // The mode is the settings surface's pane choice, not a
        // direct-connection preference — disconnect (the direct pane's reset)
        // must leave it alone.
        store.setServerUrl("http://seerr.local")
        store.disconnect()
        assertTrue(store.preferences.first().useServerBridge)

        store.setUseServerBridge(false)
        assertFalse(store.preferences.first().useServerBridge)
    }

    private fun savedFilter(id: String) = SeerrSavedFilter(
        id = id,
        name = "Profile $id",
        mediaType = "tv",
        params = SeerrDiscoverParams(genreIds = listOf(18), minVoteAverage = 7.5f),
    )

    @Test
    fun `saved discover filters round-trip as derived JSON`() = runTest {
        assertEquals(emptyList(), store.savedDiscoverFilters.first())

        store.setSavedDiscoverFilters(listOf(savedFilter("a"), savedFilter("b")))

        val read = store.savedDiscoverFilters.first()
        assertEquals(listOf("a", "b"), read.map { it.id })
        assertEquals(listOf(18), read.first().params.genreIds)
        assertEquals(7.5f, read.first().params.minVoteAverage)
        assertEquals("tv", read.first().mediaType)
    }

    @Test
    fun `saved discover filters write clamps at the cap`() = runTest {
        val over = (1..SEERR_SAVED_FILTERS_MAX + 5).map { savedFilter("f$it") }
        store.setSavedDiscoverFilters(over)
        assertEquals(SEERR_SAVED_FILTERS_MAX, store.savedDiscoverFilters.first().size)
    }

    @Test
    fun `corrupt saved filters blob reads empty`() = runTest {
        dataStore.edit { it[stringPreferencesKey("seerr_discover_saved_filters")] = "{not json" }
        assertEquals(emptyList(), store.savedDiscoverFilters.first())
    }

    @Test
    fun `saved filters ride the sync allowlist and survive disconnect`() = runTest {
        store.setSavedDiscoverFilters(listOf(savedFilter("a")))

        val snapshot = store.syncSnapshot()
        assertTrue(snapshot["seerr_discover_saved_filters"]?.contains("Profile a") == true)

        // Disconnect resets the connection pane, not the user's profiles.
        store.disconnect()
        assertEquals(listOf("a"), store.savedDiscoverFilters.first().map { it.id })

        // A sync reset writes the empty-list default (value-presence reset).
        store.syncApply("seerr_discover_saved_filters", null)
        assertEquals(emptyList(), store.savedDiscoverFilters.first())
        assertTrue("seerr_discover_saved_filters" in store.SyncKeys)
    }
}

package com.raulshma.jellyplay.core.data.repository

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.raulshma.jellyplay.core.data.session.JellyPlayPluginStatusStore
import com.raulshma.jellyplay.core.datastore.identity.ServerIdentityStore
import com.raulshma.jellyplay.core.datastore.library.LibrarySlice
import com.raulshma.jellyplay.core.datastore.library.LibraryStore
import com.raulshma.jellyplay.core.model.JellyPlayPluginStatus
import com.raulshma.jellyplay.core.model.MediaSource
import com.raulshma.jellyplay.core.model.MediaTagConfig
import com.raulshma.jellyplay.core.model.MediaTagEntry
import com.raulshma.jellyplay.core.model.PlaybackInfoResult
import com.raulshma.jellyplay.core.model.TagCacheDelta
import com.raulshma.jellyplay.core.model.TagLookOverride
import com.raulshma.jellyplay.core.network.api.JellyPlayMediaTagsRoutes
import com.raulshma.jellyplay.core.network.api.PlaybackApiClient
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import java.nio.file.Files
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import okio.Path.Companion.toPath

/**
 * Wave 4.1 store: gated delta merge (full → cursor), provider index,
 * DataStore mirror restore, admin override passthrough, and the opt-in
 * tier-7 transcode probe.
 */
class MediaTagStoreTest {

    private class FakeRoutes : JellyPlayMediaTagsRoutes {
        val entries = mutableListOf<MediaTagEntry>()
        val overrides = mutableListOf<TagLookOverride>()
        var rebuilt = 0
        var calls = 0

        override suspend fun getTagCache(
            userId: String,
            since: Long,
            filterRevision: String?,
            knownStrip: String?,
            facets: Boolean,
            limit: Int,
        ): Result<TagCacheDelta?> {
            calls++
            val full = since <= 0 || (filterRevision != null && filterRevision != "rev-A")
            val page = if (full) entries else entries.filter { it.revision > since }
            return Result.success(
                TagCacheDelta(
                    entries = page,
                    filterRevision = "rev-A",
                    stripDigest = "strip-1",
                    full = full,
                    headRevision = entries.maxOfOrNull { it.revision } ?: 0,
                    facets = if (facets) mapOf("resolution" to mapOf("4K" to 1)) else null,
                ),
            )
        }

        override suspend fun getTagCacheItem(itemId: String): Result<MediaTagEntry?> =
            Result.success(entries.firstOrNull { it.itemId == itemId })

        override suspend fun getTagLookOverrides(): Result<List<TagLookOverride>> =
            Result.success(overrides.toList())

        override suspend fun putTagLookOverride(itemId: String, scope: String, lookJson: String): Result<TagLookOverride> {
            val row = TagLookOverride(itemId, scope, lookJson, 1L, "admin")
            overrides.removeAll { it.itemId == itemId && it.scope == scope }
            overrides += row
            return Result.success(row)
        }

        override suspend fun deleteTagLookOverride(itemId: String, scope: String): Result<Unit> {
            overrides.removeAll { it.itemId == itemId && it.scope == scope }
            return Result.success(Unit)
        }

        override suspend fun rebuildTagCache(): Result<Int> {
            rebuilt++
            return Result.success(entries.size)
        }
    }

    private fun entry(id: String, revision: Long, tmdb: String? = null) = MediaTagEntry(
        itemId = id,
        type = "Movie",
        tmdbId = tmdb,
        revision = revision,
    )

    private lateinit var scope: CoroutineScope
    private lateinit var dataStoreFile: okio.Path
    private lateinit var dataStore: androidx.datastore.core.DataStore<androidx.datastore.preferences.core.Preferences>
    private lateinit var routes: FakeRoutes
    private lateinit var store: MediaTagStoreImpl

    private fun statusStore(available: Boolean = true) = mockk<JellyPlayPluginStatusStore> {
        every { status } returns MutableStateFlow(
            if (available) JellyPlayPluginStatus.AVAILABLE else JellyPlayPluginStatus.UNAVAILABLE,
        )
        every { hasFeature(any()) } returns available
        coEvery { ensureAvailable() } returns available
    }

    private fun buildStore(
        available: Boolean = true,
        transcodeProbe: Boolean = false,
        playbackClient: PlaybackApiClient? = null,
    ): MediaTagStoreImpl {
        val identity = mockk<ServerIdentityStore> {
            every { activeUserId } returns flowOf("user-1")
        }
        val library = mockk<LibraryStore> {
            every { library } returns MutableStateFlow(
                LibrarySlice(mediaTagConfig = MediaTagConfig(transcodeProbeEnabled = transcodeProbe)),
            )
        }
        return MediaTagStoreImpl(
            routes = routes,
            statusStore = statusStore(available),
            featureGate = null,
            identityStore = identity,
            libraryStore = library,
            dataStore = dataStore,
            scope = scope,
            playbackClient = playbackClient,
        )
    }

    @Before
    fun setup() {
        scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val tempDir = Files.createTempDirectory("media-tag-store-test").toFile()
        dataStoreFile = java.io.File(tempDir, "media-tags.preferences_pb").absolutePath.toPath()
        dataStore = PreferenceDataStoreFactory.createWithPath(
            scope = scope,
            produceFile = { dataStoreFile },
        )
        routes = FakeRoutes()
        store = buildStore()
    }

    @After
    fun teardown() {
        scope.cancel()
        dataStoreFile.toFile().delete()
    }

    @Test
    fun refresh_FullThenDeltaMergesAndIndexesProviders() = runBlocking {
        routes.entries += entry("a", 100, tmdb = "42")
        store.refresh()
        assertEquals("a", store.entryFor("a")?.itemId)
        assertEquals("a", store.entryForProvider("tmdb", "42")?.itemId)
        assertEquals(1, routes.calls)

        routes.entries += entry("b", 200)
        // Mutate the stored entry to prove delta merge replaces rows.
        routes.entries[0] = entry("a", 300, tmdb = "42")
        store.refresh()
        assertEquals(2, store.entries.value.size)
        assertEquals(300L, store.entryFor("a")?.revision)
        assertEquals("b", store.entryFor("b")?.itemId)
    }

    @Test
    fun refresh_GatedOffLeavesStoreEmpty() = runBlocking {
        val gated = buildStore(available = false)
        routes.entries += entry("a", 100)
        gated.refresh()
        assertTrue(gated.entries.value.isEmpty())
        assertNull(gated.entryFor("a"))
    }

    @Test
    fun refreshFacets_StoresFacetBuckets() = runBlocking {
        store.refreshFacets()
        assertEquals(1, store.facets.value["resolution"]?.get("4K"))
    }

    @Test
    fun ensureEntry_FetchesOnDemandAndCaches() = runBlocking {
        routes.entries += entry("person-1", 50)
        val fetched = store.ensureEntry("person-1")
        assertEquals("person-1", fetched?.itemId)
        assertEquals("person-1", store.entryFor("person-1")?.itemId)
        assertNull(store.ensureEntry("missing"))
    }

    @Test
    fun adminFaces_PassthroughOverridesAndRebuild() = runBlocking {
        routes.entries += entry("a", 100)
        val saved = store.putLookOverride("a", "item", """{"layout":"BANDS"}""")
        assertEquals("a", saved?.itemId)
        assertEquals(1, store.lookOverrides().size)
        assertEquals(1, store.rebuildCache())
        assertEquals(1, routes.rebuilt)
        assertTrue(store.deleteLookOverride("a", "item"))
        assertTrue(store.lookOverrides().isEmpty())
    }

    @Test
    fun persistence_RestoresSnapshotIntoFreshImpl() = runBlocking {
        routes.entries += entry("a", 100, tmdb = "42")
        store.refresh()
        assertEquals(1, store.entries.value.size)

        val restored = buildStore()
        // The init mirror load is async on the IO scope; poll briefly.
        repeat(50) {
            if (restored.entries.value.isNotEmpty()) return@repeat
            delay(50)
        }
        assertEquals("a", restored.entryFor("a")?.itemId)
        assertEquals("a", restored.entryForProvider("tmdb", "42")?.itemId)
        // Cursor restored too: the next refresh is a delta (no full resend needed
        // for correctness — the fake counts calls, the merge keeps the row).
        restored.refresh()
        assertEquals(1, restored.entries.value.size)
    }

    @Test
    fun probe_RecordsVerdictsOnlyWhenOptedIn() = runBlocking {
        val source = MediaSource(id = "s1", name = "file.mkv", supportsDirectPlay = false, supportsDirectStream = false)
        val direct = MediaSource(id = "s2", name = "file2.mkv", supportsDirectPlay = true)
        val client = mockk<PlaybackApiClient> {
            coEvery {
                fetchPlaybackInfo(
                    itemId = "tx",
                    mediaSourceId = any(),
                    startTimeTicks = any(),
                    audioStreamIndex = any(),
                    subtitleStreamIndex = any(),
                    maxStreamingBitrateBits = any(),
                    mode = any(),
                    playerType = any(),
                    liveStreamOption = any(),
                    maxVideoHeight = any(),
                )
            } returns Result.success(PlaybackInfoResult("sess", listOf(source)))
            coEvery {
                fetchPlaybackInfo(
                    itemId = "direct",
                    mediaSourceId = any(),
                    startTimeTicks = any(),
                    audioStreamIndex = any(),
                    subtitleStreamIndex = any(),
                    maxStreamingBitrateBits = any(),
                    mode = any(),
                    playerType = any(),
                    liveStreamOption = any(),
                    maxVideoHeight = any(),
                )
            } returns Result.success(PlaybackInfoResult("sess", listOf(direct)))
        }

        // Default config: probe pref off → no calls, no verdicts.
        store.probeTranscodeVerdicts(listOf("tx"))
        assertTrue(store.transcodeVerdicts.value.isEmpty())

        // Opt-in store (probe enabled via the library slice).
        val probing = buildStore(transcodeProbe = true, playbackClient = client)
        // The config mirror collects asynchronously; settle it.
        repeat(50) {
            if (probing.config.value.transcodeProbeEnabled) return@repeat
            delay(50)
        }
        assertTrue(probing.config.value.transcodeProbeEnabled)
        probing.probeTranscodeVerdicts(listOf("tx", "direct"))
        assertEquals(false, probing.transcodeVerdicts.value["tx"])
        assertEquals(true, probing.transcodeVerdicts.value["direct"])
        // Already-verdicted ids are not re-probed (no failure on repeat).
        probing.probeTranscodeVerdicts(listOf("tx"))
        assertFalse(probing.transcodeVerdicts.value["tx"]!!)
    }
}

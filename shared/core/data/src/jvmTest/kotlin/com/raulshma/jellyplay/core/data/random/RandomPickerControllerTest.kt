package com.raulshma.jellyplay.core.data.random

import com.raulshma.jellyplay.core.datastore.library.LibrarySlice
import com.raulshma.jellyplay.core.datastore.library.LibraryStore
import com.raulshma.jellyplay.core.model.CollectionSummary
import com.raulshma.jellyplay.core.model.LibraryFilters
import com.raulshma.jellyplay.core.model.MediaItem
import com.raulshma.jellyplay.core.model.MediaType
import com.raulshma.jellyplay.core.model.PlayedStatus
import com.raulshma.jellyplay.core.model.Playlist
import com.raulshma.jellyplay.core.model.PlaylistEntry
import com.raulshma.jellyplay.core.model.PlaylistEntriesPage
import com.raulshma.jellyplay.core.model.RandomPickerConfig
import com.raulshma.jellyplay.core.model.RandomPickerContainerKind
import com.raulshma.jellyplay.core.model.RandomPickerContainerRef
import com.raulshma.jellyplay.core.model.RandomPickerSource
import com.raulshma.jellyplay.core.model.SearchResult
import com.raulshma.jellyplay.core.model.SortOption
import com.raulshma.jellyplay.core.network.api.CollectionApiClient
import com.raulshma.jellyplay.core.network.api.LibraryApiClient
import com.raulshma.jellyplay.core.network.api.PlaylistApiClient
import com.raulshma.jellyplay.core.network.api.PlaylistEntriesApiClient
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest

/**
 * The Library-Wide Random Picker controller: the source precedence (active
 * context → pinned container → whole library), the query it issues for the
 * library fallback, and the no-immediate-repeat rule. The random is a fixed
 * first-candidate picker so each assertion names the item it expects.
 */
class RandomPickerControllerTest {

    private val library = mockk<LibraryApiClient>()
    private val collections = mockk<CollectionApiClient>()
    private val playlists = mockk<PlaylistApiClient>()
    private val playlistEntries = mockk<PlaylistEntriesApiClient>()
    private val store = mockk<LibraryStore>()
    private val slice = MutableStateFlow(LibrarySlice())

    init {
        every { store.library } returns slice
    }

    private fun controller(
        config: RandomPickerConfig = RandomPickerConfig(),
        random: Random = Random(0),
    ) = RandomPickerControllerImpl(
        libraryApiClient = library,
        collectionApiClient = collections,
        playlistApiClient = playlists,
        playlistEntriesApiClient = playlistEntries,
        libraryStore = store,
        random = random,
    )

    private fun item(id: String, type: MediaType = MediaType.MOVIE, played: Boolean = false) =
        MediaItem(id = id, name = id, mediaType = type, isPlayed = played)

    private fun page(vararg items: MediaItem) = SearchResult(items = items.toList(), totalRecordCount = items.size, startIndex = 0)

    private val activeCollection = RandomPickerContainerRef("col-1", "Bond", RandomPickerContainerKind.COLLECTION)

    private fun stubSlice(config: RandomPickerConfig) {
        slice.value = LibrarySlice(randomPickerConfig = config)
    }

    private fun stubLibrary(vararg items: MediaItem) {
        coEvery { library.getMediaItems(any(), any(), any(), any(), any(), any(), any()) } returns
            Result.success(page(*items))
    }

    /** Always picks the FIRST candidate — the excluded id is the previous pick. */
    private val firstCandidate = object : Random() {
        override fun nextBits(bitCount: Int): Int = 0
    }

    @Test
    fun `whole library source queries the library with random sort and the config filters`() = runTest {
        val filters = slot<LibraryFilters>()
        stubSlice(RandomPickerConfig(source = RandomPickerSource.WHOLE_LIBRARY, includeShows = false, unwatchedOnly = true))
        coEvery { library.getMediaItems(any(), capture(filters), any(), any(), any(), any(), any()) } returns
            Result.success(page(item("m1")))

        val outcome = controller().pickRandom(activeContext = activeCollection).getOrThrow()

        assertEquals("m1", outcome.item.id)
        assertEquals(null, outcome.sourceLabel)
        assertFalse(outcome.fellBackToLibrary)
        assertEquals(listOf(MediaType.MOVIE), filters.captured.mediaTypes)
        assertEquals(SortOption.RANDOM, filters.captured.sortBy)
        assertEquals(PlayedStatus.UNPLAYED, filters.captured.playedStatus)
        // Whole library ignores the viewed container entirely.
        coVerify(exactly = 0) { collections.getCollectionItems(any(), any(), any()) }
    }

    @Test
    fun `current context first picks from the viewed collection before the library`() = runTest {
        stubSlice(RandomPickerConfig())
        coEvery { collections.getCollectionItems("col-1", 0, 100) } returns
            Result.success(page(item("c-movie"), item("other", MediaType.EPISODE)))

        val outcome = controller().pickRandom(activeContext = activeCollection).getOrThrow()

        assertEquals("c-movie", outcome.item.id)
        assertEquals("Bond", outcome.sourceLabel)
        assertFalse(outcome.fellBackToLibrary)
        coVerify(exactly = 0) { library.getMediaItems(any(), any(), any(), any(), any(), any(), any()) }
    }

    @Test
    fun `current context falls back to the library when nothing in it matches`() = runTest {
        stubSlice(RandomPickerConfig(unwatchedOnly = true))
        coEvery { collections.getCollectionItems("col-1", 0, 100) } returns
            Result.success(page(item("watched", played = true)))
        stubLibrary(item("fresh"))

        val outcome = controller().pickRandom(activeContext = activeCollection).getOrThrow()

        assertEquals("fresh", outcome.item.id)
        assertTrue(outcome.fellBackToLibrary)
        assertEquals(null, outcome.sourceLabel)
    }

    @Test
    fun `pinned playlist samples the playlist entries`() = runTest {
        val pinned = RandomPickerContainerRef("pl-9", "Friday", RandomPickerContainerKind.PLAYLIST)
        stubSlice(RandomPickerConfig(source = RandomPickerSource.PINNED_CONTAINER, pinnedContainer = pinned))
        coEvery { playlistEntries.getPlaylistEntries("pl-9", 0, 100) } returns
            Result.success(PlaylistEntriesPage(entries = listOf(PlaylistEntry(item("pl-movie"))), totalRecordCount = 1))

        val outcome = controller().pickRandom().getOrThrow()

        assertEquals("pl-movie", outcome.item.id)
        assertEquals("Friday", outcome.sourceLabel)
        coVerify(exactly = 0) { library.getMediaItems(any(), any(), any(), any(), any(), any(), any()) }
    }

    @Test
    fun `current context wins over the pinned container, which is then skipped when identical`() = runTest {
        stubSlice(RandomPickerConfig(pinnedContainer = activeCollection))
        coEvery { collections.getCollectionItems("col-1", 0, 100) } returns
            Result.success(page(item("c-movie")))

        controller().pickRandom(activeContext = activeCollection).getOrThrow()

        // Same id as the active context — never sampled twice.
        coVerify(exactly = 1) { collections.getCollectionItems("col-1", 0, 100) }
    }

    @Test
    fun `a container read failure degrades to the library`() = runTest {
        stubSlice(RandomPickerConfig(source = RandomPickerSource.PINNED_CONTAINER, pinnedContainer = activeCollection))
        coEvery { collections.getCollectionItems("col-1", 0, 100) } returns
            Result.failure(IllegalStateException("offline"))
        stubLibrary(item("lib"))

        val outcome = controller().pickRandom().getOrThrow()

        assertEquals("lib", outcome.item.id)
        assertTrue(outcome.fellBackToLibrary)
    }

    @Test
    fun `two picks in a row never return the same item while another exists`() = runTest {
        stubSlice(RandomPickerConfig(source = RandomPickerSource.WHOLE_LIBRARY))
        stubLibrary(item("a"), item("b"))

        val controller = controller(random = firstCandidate)
        val first = controller.pickRandom().getOrThrow().item.id
        val second = controller.pickRandom().getOrThrow().item.id

        assertEquals("a", first)
        assertEquals("b", second)
    }

    @Test
    fun `library candidates outside the media filter are dropped, all-filtered keeps the raw sample`() = runTest {
        // Only shows requested; the server page holds one show and one movie.
        stubSlice(RandomPickerConfig(source = RandomPickerSource.WHOLE_LIBRARY, includeMovies = false))
        stubLibrary(item("movie"), item("show", MediaType.SERIES))
        assertEquals("show", controller().pickRandom().getOrThrow().item.id)

        // Nothing matches the type filter at all — the raw sample wins over failing.
        stubLibrary(item("only-movie"))
        assertEquals("only-movie", controller().pickRandom().getOrThrow().item.id)
    }

    @Test
    fun `an empty library fails instead of returning nothing-as-success`() = runTest {
        stubSlice(RandomPickerConfig(source = RandomPickerSource.WHOLE_LIBRARY))
        stubLibrary()

        assertTrue(controller().pickRandom().isFailure)
    }

    @Test
    fun `a failing library query surfaces the failure`() = runTest {
        stubSlice(RandomPickerConfig(source = RandomPickerSource.WHOLE_LIBRARY))
        coEvery { library.getMediaItems(any(), any(), any(), any(), any(), any(), any()) } returns
            Result.failure(IllegalStateException("boom"))

        assertTrue(controller().pickRandom().isFailure)
    }

    @Test
    fun `listContainers merges collections and playlists sorted by name`() = runTest {
        coEvery { collections.getCollections(100) } returns
            Result.success(listOf(CollectionSummary(id = "c1", name = "Zeta"), CollectionSummary(id = "c2", name = "Alpha")))
        coEvery { playlists.getPlaylists(100) } returns
            Result.success(listOf(Playlist(id = "p1", name = "Middle")))

        val refs = controller().listContainers().getOrThrow()

        assertEquals(listOf("c2", "p1", "c1"), refs.map { it.id })
        assertEquals(RandomPickerContainerKind.PLAYLIST, refs[1].kind)
    }

    @Test
    fun `listContainers survives one source failing and fails only when both do`() = runTest {
        coEvery { collections.getCollections(100) } returns Result.failure(IllegalStateException("x"))
        coEvery { playlists.getPlaylists(100) } returns
            Result.success(listOf(Playlist(id = "p1", name = "Only")))

        assertEquals(listOf("p1"), controller().listContainers().getOrThrow().map { it.id })

        coEvery { playlists.getPlaylists(100) } returns Result.failure(IllegalStateException("y"))
        assertTrue(controller().listContainers().isFailure)
    }

    @Test
    fun `updateConfig persists through the store`() = runTest {
        coEvery { store.setRandomPickerConfig(any()) } returns Unit
        val config = RandomPickerConfig(unwatchedOnly = true)

        controller().updateConfig(config)

        coVerify(exactly = 1) { store.setRandomPickerConfig(config) }
    }

    @Test
    fun `activeItemId matching a viewed playlist prioritizes it before the library`() = runTest {
        stubSlice(RandomPickerConfig(source = RandomPickerSource.CURRENT_CONTEXT_FIRST))
        coEvery { collections.getCollections(100) } returns Result.success(emptyList())
        coEvery { playlists.getPlaylists(100) } returns Result.success(listOf(Playlist(id = "pl-42", name = "Sci-Fi")))
        coEvery { playlistEntries.getPlaylistEntries("pl-42", 0, 100) } returns
            Result.success(PlaylistEntriesPage(entries = listOf(PlaylistEntry(item("pl-pick"))), totalRecordCount = 1))

        val outcome = controller().pickRandom(activeItemId = "pl-42").getOrThrow()

        assertEquals("pl-pick", outcome.item.id)
        assertEquals("Sci-Fi", outcome.sourceLabel)
        assertFalse(outcome.fellBackToLibrary)
        coVerify(exactly = 0) { library.getMediaItems(any(), any(), any(), any(), any(), any(), any()) }
    }

    @Test
    fun `activeItemId for a regular movie falls back to whole library`() = runTest {
        stubSlice(RandomPickerConfig(source = RandomPickerSource.CURRENT_CONTEXT_FIRST))
        coEvery { collections.getCollections(100) } returns Result.success(emptyList())
        coEvery { playlists.getPlaylists(100) } returns Result.success(listOf(Playlist(id = "pl-42", name = "Sci-Fi")))
        stubLibrary(item("m-random"))

        val outcome = controller().pickRandom(activeItemId = "movie-99").getOrThrow()

        assertEquals("m-random", outcome.item.id)
        assertFalse(outcome.fellBackToLibrary)
    }

    @Test
    fun `external pick signal arms and consumes cleanly`() {
        val c = controller()
        assertFalse(c.pendingExternalPick.value)
        c.requestExternalPick()
        assertTrue(c.pendingExternalPick.value)
        c.consumeExternalPick()
        assertFalse(c.pendingExternalPick.value)
    }
}

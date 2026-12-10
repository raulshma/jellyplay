package com.raulshma.jellyplay.feature.settings

import com.raulshma.jellyplay.core.network.api.LibraryApiClient
import com.raulshma.jellyplay.core.data.repository.LibraryFeed
import com.raulshma.jellyplay.core.data.repository.PlaylistRepository
import com.raulshma.jellyplay.core.datastore.PreferencesEditor
import com.raulshma.jellyplay.core.datastore.home.HomeDiscoverySlice
import com.raulshma.jellyplay.core.datastore.home.HomeDiscoveryStore
import com.raulshma.jellyplay.core.model.Genre
import com.raulshma.jellyplay.core.model.HomeSectionType
import com.raulshma.jellyplay.core.model.LibraryFolder
import com.raulshma.jellyplay.core.model.PinnedSectionType
import com.raulshma.jellyplay.core.model.Playlist
import com.raulshma.jellyplay.core.testfixtures.MainDispatcherRule
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.Rule

/**
 * The shared MainDispatcherRule fixture installs a StandardTestDispatcher on
 * Main.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class LibraryLayoutViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private lateinit var homeDiscoveryStore: HomeDiscoveryStore
    private lateinit var editor: PreferencesEditor
    private lateinit var libraryFeed: LibraryFeed
    private lateinit var libraryApiClient: LibraryApiClient
    private lateinit var playlistRepository: PlaylistRepository

    @BeforeTest
    fun setUp() {
        homeDiscoveryStore = mockk(relaxed = true)
        editor = mockk(relaxed = true)
        libraryFeed = mockk(relaxed = true)
        libraryApiClient = mockk(relaxed = true)
        playlistRepository = mockk(relaxed = true)
        every { homeDiscoveryStore.homeDiscovery } returns MutableStateFlow(HomeDiscoverySlice())
        coEvery { libraryFeed.getLibraryFolders(force = false) } returns Result.success(emptyList())
    }

    @Test
    fun `loadLibraryFolders exposes non-music libraries`() = runTest {
        coEvery { libraryFeed.getLibraryFolders(force = false) } returns Result.success(
            listOf(
                LibraryFolder(id = "movies", name = "Movies", collectionType = "movies"),
                LibraryFolder(id = "music", name = "Music", collectionType = "music"),
            )
        )
        val viewModel = LibraryLayoutViewModel(homeDiscoveryStore, editor, libraryFeed, libraryApiClient, playlistRepository)
        advanceUntilIdle()

        val loaded = viewModel.libraryFolders.value

        assertEquals(listOf("movies"), loaded.map { it.id })
    }

    @Test
    fun `setLibrarySectionEnabled routes to the store section-prefs command`() = runTest {
        val viewModel = LibraryLayoutViewModel(homeDiscoveryStore, editor, libraryFeed, libraryApiClient, playlistRepository)

        viewModel.setLibrarySectionEnabled("movies", HomeSectionType.LATEST_MEDIA, enabled = false)
        advanceUntilIdle()

        // The toggle/override POLICY lives in the store command (pinned by
        // HomeDiscoveryStoreTest + core/model's HomeSectionPrefsTest); this
        // pins only the routing.
        coVerify {
            homeDiscoveryStore.setLibrarySectionVisible("movies", HomeSectionType.LATEST_MEDIA, false)
        }
    }

    @Test
    fun `a slower earlier pinned-browse type landing after a type switch does not overwrite the showing type`() =
        runTest(mainDispatcherRule.testDispatcher) {
            // Non-cooperative fake: the GENRE fetch parks on the gate, then
            // returns NORMALLY into the already-cancelled job — only the
            // epoch bump on the PLAYLIST poke keeps its landing out.
            val gate = CompletableDeferred<Unit>()
            coEvery { libraryFeed.getGenres(parentId = null, force = false) } coAnswers {
                try {
                    withContext(NonCancellable) { gate.await() }
                } catch (_: CancellationException) {
                    // swallowed at the repository boundary
                }
                Result.success(listOf(Genre(id = "g1", name = "Drama")))
            }
            coEvery { playlistRepository.getPlaylists(limit = 100) } returns Result.success(
                listOf(Playlist(id = "pl1", name = "Chill", itemCount = 3)),
            )
            val viewModel = LibraryLayoutViewModel(homeDiscoveryStore, editor, libraryFeed, libraryApiClient, playlistRepository)
            advanceUntilIdle()

            viewModel.loadPinnableOptions(PinnedSectionType.GENRE)
            advanceUntilIdle() // the GENRE fetch is parked on the gate
            assertTrue(viewModel.pinnedBrowseLoading)

            viewModel.loadPinnableOptions(PinnedSectionType.PLAYLIST)
            advanceUntilIdle() // the PLAYLIST fetch resolves and lands
            val playlistOptions = listOf(PinnableOption(sourceId = "pl1", title = "Chill", subtitle = "3 items"))
            assertEquals(playlistOptions, viewModel.pinnedBrowseOptions)
            assertEquals(false, viewModel.pinnedBrowseLoading)

            gate.complete(Unit) // the older GENRE answer finally lands — after the switch
            advanceUntilIdle()

            assertEquals(playlistOptions, viewModel.pinnedBrowseOptions, "the stale GENRE landing must not overwrite the showing PLAYLIST options")
            assertEquals(false, viewModel.pinnedBrowseLoading)
            assertEquals(null, viewModel.pinnedBrowseError)
        }

    @Test
    fun `exportCurrentLayoutJson snapshots libraryHomeSectionOverrides`() = runTest {
        every { homeDiscoveryStore.homeDiscovery } returns MutableStateFlow(
            HomeDiscoverySlice(libraryHomeSectionOverrides = mapOf("x" to setOf(HomeSectionType.RECENTLY_ADDED)))
        )
        val viewModel = LibraryLayoutViewModel(homeDiscoveryStore, editor, libraryFeed, libraryApiClient, playlistRepository)

        val json = viewModel.exportCurrentLayoutJson()

        assertTrue(json.contains("libraryHomeSectionOverrides"))
        assertTrue(json.contains("RECENTLY_ADDED"))
    }
}

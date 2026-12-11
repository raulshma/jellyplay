package com.raulshma.jellyplay.feature.livetv.channels

import com.raulshma.jellyplay.core.data.playback.VideoMiniPlayerState
import com.raulshma.jellyplay.core.network.api.LiveTvApiClient
import com.raulshma.jellyplay.core.data.util.ImageUrlProvider
import com.raulshma.jellyplay.core.datastore.runtime.AppRuntimeState
import com.raulshma.jellyplay.core.datastore.runtime.AppRuntimeStateStore
import com.raulshma.jellyplay.core.model.LiveTvChannel
import com.raulshma.jellyplay.core.testfixtures.MainDispatcherRule
import com.raulshma.jellyplay.core.ui.message.UiMessage
import com.raulshma.jellyplay.feature.livetv.components.LiveTvTabPhase
import com.raulshma.jellyplay.feature.livetv.components.payloadOrEmpty
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.Rule

@OptIn(ExperimentalCoroutinesApi::class)
class ChannelsViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private lateinit var mediaRepository: LiveTvApiClient
    private lateinit var imageUrlProvider: ImageUrlProvider

    /** Backing flow behind the mocked store's `state` — the fake runtime store. */
    private lateinit var runtimeState: MutableStateFlow<AppRuntimeState>

    /** Backing flow behind the mocked mini-player's `itemId`. */
    private lateinit var miniPlayerItemId: MutableStateFlow<String?>

    private lateinit var appRuntimeStateStore: AppRuntimeStateStore
    private lateinit var videoMiniPlayerState: VideoMiniPlayerState

    @BeforeTest
    fun setUp() {
        mediaRepository = mockk()
        imageUrlProvider = mockk()

        // AppRuntimeStateStore is a final DataStore-backed class, so the fake
        // is a mock whose `state` reads our MutableStateFlow and whose
        // toggleFavoriteChannel flips it — mimicking the real round-trip
        // (the flip command reads inside the edit and returns the new set).
        runtimeState = MutableStateFlow(AppRuntimeState())
        appRuntimeStateStore = mockk()
        every { appRuntimeStateStore.state } returns runtimeState
        coEvery { appRuntimeStateStore.toggleFavoriteChannel(any()) } coAnswers {
            val current = runtimeState.value.favoriteChannels
            val updated = if (firstArg<String>() in current) current - firstArg<String>()
            else current + firstArg<String>()
            runtimeState.value = runtimeState.value.copy(favoriteChannels = updated)
            updated
        }

        // VideoMiniPlayerState's itemId is only mutable through the playback
        // engine path, so the test drives it through a mocked holder backed by
        // the same MutableStateFlow the VM's init collector observes.
        miniPlayerItemId = MutableStateFlow(null)
        videoMiniPlayerState = mockk()
        every { videoMiniPlayerState.itemId } returns miniPlayerItemId

        every { imageUrlProvider.getImageUrlOrNull(any(), any()) } returns "http://img/chan"

        coEvery { mediaRepository.getLiveTvChannels(any(), any(), any(), any(), any()) } returns
            Result.success(sampleChannels())
    }

    private fun sampleChannels() = listOf(
        LiveTvChannel(id = "chan-a", name = "Alpha"),
        LiveTvChannel(id = "chan-b", name = "Bravo"),
        LiveTvChannel(id = "chan-c", name = "Charlie"),
        LiveTvChannel(id = "chan-d", name = "Delta"),
    )

    private fun seedFavorites(favorites: Set<String>) {
        runtimeState.value = AppRuntimeState(favoriteChannels = favorites)
    }

    private fun newViewModel() = ChannelsViewModel(
        mediaRepository = mediaRepository,
        imageUrlProvider = imageUrlProvider,
        appRuntimeStateStore = appRuntimeStateStore,
        videoMiniPlayerState = videoMiniPlayerState,
    )

    /** The phase payload the screen renders (Loaded.data / Refreshing.stale). */
    private val ChannelsUiState.channels: List<LiveTvChannel>
        get() = phase.payloadOrEmpty(emptyList())

    // ── loadChannels: favorites-first ordering ────────────────────────────

    @Test
    fun loadChannels_sorts_favorites_first_keeping_their_relative_order() = runTest(mainDispatcherRule.testDispatcher) {
        // Server order a,b,c,d; favorites {a, c} → a and c lead, in server
        // order (sortedByDescending is stable), then the rest.
        seedFavorites(setOf("chan-c", "chan-a"))
        val viewModel = newViewModel()
        advanceUntilIdle()

        val channels = viewModel.uiState.value.channels
        assertEquals(
            listOf("chan-a", "chan-c", "chan-b", "chan-d"),
            channels.map { it.id },
        )
        assertTrue(viewModel.uiState.value.phase is LiveTvTabPhase.Loaded)
    }

    @Test
    fun loadChannels_without_favorites_keeps_the_server_order() = runTest(mainDispatcherRule.testDispatcher) {
        val viewModel = newViewModel()
        advanceUntilIdle()

        assertEquals(
            listOf("chan-a", "chan-b", "chan-c", "chan-d"),
            viewModel.uiState.value.channels.map { it.id },
        )
    }

    @Test
    fun loadChannels_failure_over_an_empty_tab_is_the_Failed_phase() = runTest(mainDispatcherRule.testDispatcher) {
        coEvery { mediaRepository.getLiveTvChannels(any(), any(), any(), any(), any()) } returns
            Result.failure(RuntimeException("guide offline"))
        val viewModel = newViewModel()
        advanceUntilIdle()

        val phase = viewModel.uiState.value.phase
        assertTrue(phase is LiveTvTabPhase.Failed, "expected Failed, got $phase")
        assertEquals("guide offline", (phase.error as UiMessage.Raw).text)
        assertEquals(null, viewModel.uiState.value.headerError)
        assertTrue(viewModel.uiState.value.channels.isEmpty())
    }

    @Test
    fun loadChannels_failure_over_content_settles_Loaded_with_the_stale_channels() = runTest(mainDispatcherRule.testDispatcher) {
        // The former arm kept the list beside the error; over non-empty
        // content the content rung won in the body, so the phase settles
        // Loaded(stale) — the stale payload is NOT dropped — but the former
        // error DID light the header dot (resolveHeaderStatus over live
        // content), preserved in the orthogonal headerError slot.
        val viewModel = newViewModel()
        advanceUntilIdle()
        val loaded = viewModel.uiState.value.channels
        assertTrue(loaded.isNotEmpty())
        assertEquals(null, viewModel.uiState.value.headerError)

        coEvery { mediaRepository.getLiveTvChannels(any(), any(), any(), any(), any()) } returns
            Result.failure(RuntimeException("guide offline"))
        viewModel.loadChannels()
        advanceUntilIdle()

        val phase = viewModel.uiState.value.phase
        assertTrue(phase is LiveTvTabPhase.Loaded, "expected Loaded(stale), got $phase")
        assertEquals(loaded, viewModel.uiState.value.channels)
        assertEquals("guide offline", (viewModel.uiState.value.headerError as UiMessage.Raw).text)

        // The next load START clears the transient header signal...
        val gate = CompletableDeferred<Result<List<LiveTvChannel>>>()
        coEvery { mediaRepository.getLiveTvChannels(any(), any(), any(), any(), any()) } coAnswers { gate.await() }
        viewModel.loadChannels()
        testScheduler.runCurrent()
        assertEquals(null, viewModel.uiState.value.headerError)

        // ...and a successful settle keeps it cleared.
        gate.complete(Result.success(sampleChannels()))
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value.phase is LiveTvTabPhase.Loaded)
        assertEquals(null, viewModel.uiState.value.headerError)
    }

    @Test
    fun reload_over_content_is_Refreshing_not_Loading() = runTest(mainDispatcherRule.testDispatcher) {
        // Start-arm pin: a reload with live content must ride Refreshing
        // (stale visible) — Loading would blank the tab behind the spinner.
        val viewModel = newViewModel()
        advanceUntilIdle()
        val loadedIds = viewModel.uiState.value.channels.map { it.id }

        val gate = CompletableDeferred<Result<List<LiveTvChannel>>>()
        coEvery { mediaRepository.getLiveTvChannels(any(), any(), any(), any(), any()) } coAnswers { gate.await() }
        viewModel.loadChannels()
        testScheduler.runCurrent() // runs the start arm, parks in the fetch

        val phase = viewModel.uiState.value.phase
        assertTrue(phase is LiveTvTabPhase.Refreshing, "expected Refreshing, got $phase")
        assertEquals(loadedIds, phase.stale.map { it.id })

        gate.complete(Result.success(sampleChannels()))
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value.phase is LiveTvTabPhase.Loaded)
    }

    // ── toggleFavorite: add/remove + resort ───────────────────────────────

    @Test
    fun toggleFavorite_adds_the_channel_resorts_and_persists() = runTest(mainDispatcherRule.testDispatcher) {
        val viewModel = newViewModel()
        advanceUntilIdle()

        viewModel.toggleFavorite("chan-c")
        advanceUntilIdle()

        coVerify { appRuntimeStateStore.toggleFavoriteChannel("chan-c") }
        assertEquals(setOf("chan-c"), runtimeState.value.favoriteChannels)
        assertEquals(
            listOf("chan-c", "chan-a", "chan-b", "chan-d"),
            viewModel.uiState.value.channels.map { it.id },
        )
        // toggleFavorite re-sorts Loaded.data in place — the phase stays Loaded.
        assertTrue(viewModel.uiState.value.phase is LiveTvTabPhase.Loaded)
    }

    @Test
    fun toggleFavorite_removing_the_last_favorite_persists_and_keeps_the_current_order() = runTest(mainDispatcherRule.testDispatcher) {
        seedFavorites(setOf("chan-d"))
        val viewModel = newViewModel()
        advanceUntilIdle()
        assertEquals(
            listOf("chan-d", "chan-a", "chan-b", "chan-c"),
            viewModel.uiState.value.channels.map { it.id },
        )

        viewModel.toggleFavorite("chan-d")
        advanceUntilIdle()

        coVerify { appRuntimeStateStore.toggleFavoriteChannel("chan-d") }
        assertEquals(emptySet(), runtimeState.value.favoriteChannels)
        // The VM only re-sorts while favorites remain non-empty — with none
        // left it keeps the current ordering (it never remembers the server
        // order), so the just-unfavorited channel still leads.
        assertEquals(
            listOf("chan-d", "chan-a", "chan-b", "chan-c"),
            viewModel.uiState.value.channels.map { it.id },
        )
    }

    // ── now-playing mirror of the mini player ─────────────────────────────

    @Test
    fun nowPlayingChannelId_mirrors_the_mini_player_item_id_flow() = runTest(mainDispatcherRule.testDispatcher) {
        val viewModel = newViewModel()
        advanceUntilIdle()
        assertEquals(null, viewModel.nowPlayingChannelId.value)

        miniPlayerItemId.value = "chan-9"
        advanceUntilIdle()
        assertEquals("chan-9", viewModel.nowPlayingChannelId.value)

        miniPlayerItemId.value = null
        advanceUntilIdle()
        assertEquals(null, viewModel.nowPlayingChannelId.value)
    }

    @Test
    fun setNowPlayingChannelId_overrides_the_mirror_directly() = runTest(mainDispatcherRule.testDispatcher) {
        val viewModel = newViewModel()
        advanceUntilIdle()

        viewModel.setNowPlayingChannelId("chan-3")
        assertEquals("chan-3", viewModel.nowPlayingChannelId.value)

        viewModel.setNowPlayingChannelId(null)
        assertEquals(null, viewModel.nowPlayingChannelId.value)
    }

    // ── favoriteChannelIds projection ─────────────────────────────────────

    @Test
    fun favoriteChannelIds_projects_the_runtime_state_favorite_set() = runTest(mainDispatcherRule.testDispatcher) {
        val viewModel = newViewModel()
        val observed = mutableListOf<Set<String>>()
        val collector: Job = launch { viewModel.favoriteChannelIds.collect { observed += it } }
        advanceUntilIdle()
        assertEquals(setOf<String>(), observed.first())

        runtimeState.value = AppRuntimeState(favoriteChannels = setOf("chan-b"))
        advanceUntilIdle()
        assertEquals(setOf("chan-b"), viewModel.favoriteChannelIds.value)
        assertEquals(setOf<String>(), observed.first())
        assertEquals(setOf("chan-b"), observed.last())

        collector.cancel()
    }

    // ── getImageUrl tag quirk ─────────────────────────────────────────────
    // The null-tag policy itself lives on the interface default now (pinned
    // in ImageUrlProviderImplTest); these pin the VM forwarding both tag
    // shapes through it instead of re-deciding the fold.

    @Test
    fun getImageUrl_forwards_the_null_tag_to_the_interface_fold() {
        every { imageUrlProvider.getImageUrlOrNull("chan-a", null) } returns ""
        val viewModel = newViewModel()

        assertEquals("", viewModel.getImageUrl("chan-a", null))
        verify(exactly = 1) { imageUrlProvider.getImageUrlOrNull("chan-a", null) }
    }

    /**
     * Pins the forwarding contract: a non-null tag selects the provider path
     * and the tag rides with it (the interface fold forwards it as the `?tag=`
     * etag cache-buster — pinned end-to-end in ImageUrlProviderImplTest).
     */
    @Test
    fun getImageUrl_forwards_a_present_tag_to_the_interface_fold() {
        val viewModel = newViewModel()

        assertEquals("http://img/chan", viewModel.getImageUrl("chan-a", "tag-xyz"))
        verify(exactly = 1) { imageUrlProvider.getImageUrlOrNull("chan-a", "tag-xyz") }
    }
}

package com.raulshma.jellyplay.feature.details

import com.raulshma.jellyplay.core.data.repository.CollectionOperations
import com.raulshma.jellyplay.core.data.repository.DetailFeed
import com.raulshma.jellyplay.core.data.repository.UserDataChanges
import com.raulshma.jellyplay.core.data.util.ArtworkUrls
import com.raulshma.jellyplay.core.data.util.ImageUrlProvider
import com.raulshma.jellyplay.core.model.MediaDetail
import com.raulshma.jellyplay.core.model.MediaItem
import com.raulshma.jellyplay.core.model.MediaType
import com.raulshma.jellyplay.core.model.SearchResult
import com.raulshma.jellyplay.core.model.UserDataChange
import com.raulshma.jellyplay.core.testfixtures.FakeUserDataMutator
import com.raulshma.jellyplay.core.testfixtures.MainDispatcherRule
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlin.test.assertEquals
import org.junit.Assert.assertSame
import kotlin.test.assertTrue
import kotlin.test.BeforeTest
import kotlin.test.Test
import org.junit.Rule

@OptIn(ExperimentalCoroutinesApi::class)
class CollectionDetailViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private lateinit var detailFeed: DetailFeed
    private lateinit var collectionOperations: CollectionOperations
    private lateinit var userDataChanges: UserDataChanges
    private lateinit var userDataMutator: FakeUserDataMutator
    private lateinit var imageUrlProvider: ImageUrlProvider
    private lateinit var viewModel: CollectionDetailViewModel

    /** Driven by the deferred-refresh tests; collected by the VM for its lifetime. */
    private val userDataEvents = MutableSharedFlow<UserDataChange>(extraBufferCapacity = 16)

    @BeforeTest
    fun setUp() {
        detailFeed = mockk(relaxed = true)
        collectionOperations = mockk(relaxed = true)
        userDataChanges = mockk(relaxed = true)
        userDataMutator = FakeUserDataMutator()
        imageUrlProvider = mockk(relaxed = true)
        every { imageUrlProvider.getImageUrl(any()) } returns "img"
        every { imageUrlProvider.getBackdropUrl(any()) } returns "backdrop"

        viewModel = CollectionDetailViewModel(
            detailFeed,
            collectionOperations,
            userDataChanges,
            userDataMutator,
            imageUrlProvider,
            artworkUrls = ArtworkUrls.EMPTY,
            mediaDownloadActions = mockk<com.raulshma.jellyplay.core.data.download.MediaDownloadActions>(relaxed = true),
            discover = mockk(relaxed = true),
            requestSupport = mockk(relaxed = true),
            tmdbApiClient = mockk(relaxed = true),
        )
    }

    @Test
    fun `loadCollection success emits Success with detail and items`() = runTest(mainDispatcherRule.testDispatcher) {
        backgroundScope.launch { viewModel.uiState.collect { /* warm */ } }
        val detail = MediaDetail(item = MediaItem(id = "c1", name = "Collection", mediaType = MediaType.COLLECTION))
        val items = listOf(
            MediaItem(id = "m1", name = "Movie 1", mediaType = MediaType.MOVIE),
            MediaItem(id = "m2", name = "Movie 2", mediaType = MediaType.MOVIE),
        )
        coEvery { detailFeed.getMediaDetail("c1", force = false) } returns Result.success(detail)
        coEvery { collectionOperations.getCollectionItems("c1", any(), any(), any()) } returns Result.success(
            SearchResult(items = items, totalRecordCount = 2, startIndex = 0),
        )

        viewModel.loadCollection("c1")
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertTrue(state is CollectionDetailUiState.Success)
        val success = state as CollectionDetailUiState.Success
        assertEquals("c1", success.detail.item.id)
        assertEquals(items, success.items)
    }

    @Test
    fun `loadCollection detail failure emits Error`() = runTest(mainDispatcherRule.testDispatcher) {
        backgroundScope.launch { viewModel.uiState.collect { /* warm */ } }
        coEvery { detailFeed.getMediaDetail("c1", force = false) } returns Result.failure(RuntimeException("boom"))
        coEvery { collectionOperations.getCollectionItems("c1", any(), any(), any()) } returns Result.success(
            SearchResult(items = emptyList(), totalRecordCount = 0, startIndex = 0),
        )

        viewModel.loadCollection("c1")
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertTrue(state is CollectionDetailUiState.Error)
        assertEquals("boom", (state as CollectionDetailUiState.Error).message)
    }

    @Test
    fun `loadCollection items failure surfaces error even if detail succeeded`() = runTest(mainDispatcherRule.testDispatcher) {
        backgroundScope.launch { viewModel.uiState.collect { /* warm */ } }
        coEvery { detailFeed.getMediaDetail("c1", force = false) } returns Result.success(
            MediaDetail(item = MediaItem(id = "c1", name = "Collection", mediaType = MediaType.COLLECTION)),
        )
        coEvery { collectionOperations.getCollectionItems("c1", any(), any(), any()) } returns Result.failure(RuntimeException("items boom"))

        viewModel.loadCollection("c1")
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertTrue(state is CollectionDetailUiState.Error)
        assertEquals("items boom", (state as CollectionDetailUiState.Error).message)
    }

    @Test
    fun `loadCollection resets to Loading before resolving`() = runTest(mainDispatcherRule.testDispatcher) {
        backgroundScope.launch { viewModel.uiState.collect { /* warm */ } }
        // No stubs → relaxed mock returns success(null) which getOrThrow would fail;
        // stub a slow-ish path so we can observe the initial Loading emission.
        coEvery { detailFeed.getMediaDetail("c1", force = false) } returns Result.success(
            MediaDetail(item = MediaItem(id = "c1", name = "Collection", mediaType = MediaType.COLLECTION)),
        )
        coEvery { collectionOperations.getCollectionItems("c1", any(), any(), any()) } returns Result.success(
            SearchResult(items = emptyList(), totalRecordCount = 0, startIndex = 0),
        )

        viewModel.loadCollection("c1")

        assertEquals(CollectionDetailUiState.Loading, viewModel.uiState.value)
    }

    @Test
    fun `loadCollection on an already-successful collection is a no-op`() = runTest(mainDispatcherRule.testDispatcher) {
        backgroundScope.launch { viewModel.uiState.collect { /* warm */ } }
        stubCollectionFetch()
        viewModel.loadCollection("c1")
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value is CollectionDetailUiState.Success)

        // Back-stack re-entry re-runs the screen's LaunchedEffect; a second
        // loud load must not refetch (or flash Loading) on top of the deferred
        // refresh's silent regeneration.
        viewModel.loadCollection("c1")
        advanceUntilIdle()

        coVerify(exactly = 1) { detailFeed.getMediaDetail("c1", force = false) }
        coVerify(exactly = 1) { collectionOperations.getCollectionItems("c1", any(), any(), any()) }
        assertTrue(viewModel.uiState.value is CollectionDetailUiState.Success)
    }

    @Test
    fun `getImageUrl and getBackdropUrl delegate to ImageUrlProvider`() {
        viewModel.getImageUrl("x")
        viewModel.getBackdropUrl("y")

        io.mockk.verify(exactly = 1) { imageUrlProvider.getImageUrl("x") }
        io.mockk.verify(exactly = 1) { imageUrlProvider.getBackdropUrl("y") }
    }

    @Test
    fun `initial state is Loading`() {
        assertEquals(CollectionDetailUiState.Loading, viewModel.uiState.value)
    }

    /**
     * The one container-adapter test: a successful optimistic
     * mutation flips ONLY the matching item — resume zeroed by the resolved
     * patch — and leaves non-matching items referentially equal.
     */
    @Test
    fun `markItemPlayed flips only the matching item in the success items`() = runTest(mainDispatcherRule.testDispatcher) {
        backgroundScope.launch { viewModel.uiState.collect { /* warm */ } }
        val withProgress = MediaItem(
            id = "m1",
            name = "Movie 1",
            mediaType = MediaType.MOVIE,
            playbackPositionTicks = 5_000_000_000L,
        )
        val untouched = MediaItem(id = "m2", name = "Movie 2", mediaType = MediaType.MOVIE)
        coEvery { detailFeed.getMediaDetail("c1", force = false) } returns Result.success(
            MediaDetail(item = MediaItem(id = "c1", name = "Collection", mediaType = MediaType.COLLECTION)),
        )
        coEvery { collectionOperations.getCollectionItems("c1", any(), any(), any()) } returns Result.success(
            SearchResult(items = listOf(withProgress, untouched), totalRecordCount = 2, startIndex = 0),
        )
        viewModel.loadCollection("c1")
        advanceUntilIdle()

        viewModel.markItemPlayed(withProgress, played = true)
        advanceUntilIdle()

        assertEquals(listOf(Triple("m1", true, null as String?)), userDataMutator.playedCalls)
        val items = (viewModel.uiState.value as CollectionDetailUiState.Success).items
        assertTrue(items.first { it.id == "m1" }.isPlayed)
        assertEquals(0L, items.first { it.id == "m1" }.playbackPositionTicks)
        assertSame(untouched, items.last())
    }

    @Test
    fun `failure with null message falls back to generic error`() = runTest(mainDispatcherRule.testDispatcher) {
        backgroundScope.launch { viewModel.uiState.collect { /* warm */ } }
        coEvery { detailFeed.getMediaDetail("c1", force = false) } returns Result.failure(RuntimeException())
        coEvery { collectionOperations.getCollectionItems("c1", any(), any(), any()) } returns Result.success(
            SearchResult(items = emptyList(), totalRecordCount = 0, startIndex = 0),
        )

        viewModel.loadCollection("c1")
        advanceUntilIdle()

        val state = viewModel.uiState.value as CollectionDetailUiState.Error
        assertEquals("Failed to load collection", state.message)
    }

    @Test
    fun `a thrown repo failure on the loud load surfaces Error instead of stranding Loading`() = runTest(mainDispatcherRule.testDispatcher) {
        backgroundScope.launch { viewModel.uiState.collect { /* warm */ } }
        coEvery { detailFeed.getMediaDetail("c1", force = false) } throws IllegalStateException("engine blew up")
        coEvery { collectionOperations.getCollectionItems("c1", any(), any(), any()) } returns Result.success(
            SearchResult(items = emptyList(), totalRecordCount = 0, startIndex = 0),
        )

        viewModel.loadCollection("c1")
        advanceUntilIdle()

        // The coordinator swallows the throw (re-arm + no uncaught handler);
        // without the error hook this screen would sit on Loading forever.
        val state = viewModel.uiState.value
        assertTrue(state is CollectionDetailUiState.Error)
        assertEquals("engine blew up", (state as CollectionDetailUiState.Error).message)
    }

    @Test
    fun `a thrown repo failure on the silent reload keeps the last success`() = runTest {
        every { userDataChanges.userDataChanges } returns userDataEvents
        val detail = MediaDetail(item = MediaItem(id = "c1", name = "Collection", mediaType = MediaType.COLLECTION))
        var detailCalls = 0
        coEvery { detailFeed.getMediaDetail("c1", any()) } coAnswers {
            if (++detailCalls == 1) Result.success(detail) else throw IllegalStateException("engine blew up")
        }
        coEvery { collectionOperations.getCollectionItems("c1", any(), any(), any()) } returns Result.success(
            SearchResult(items = emptyList(), totalRecordCount = 0, startIndex = 0),
        )
        val viewModel = collectionViewModel()

        viewModel.loadCollection("c1")
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value is CollectionDetailUiState.Success)

        viewModel.deferredRefresher.onScreenActiveChanged(false)
        userDataEvents.emit(UserDataChange("user-1", listOf("m1")))
        advanceUntilIdle()
        viewModel.deferredRefresher.onScreenActiveChanged(true)
        advanceUntilIdle()

        // The silent regeneration threw — serve-stale-while-revalidate keeps
        // the last Success instead of flashing an Error over it.
        coVerify(exactly = 2) { detailFeed.getMediaDetail("c1", any()) }
        assertTrue(viewModel.uiState.value is CollectionDetailUiState.Success)
    }

    // ── Deferred refresh (user-data changes while off-screen) ───────────────
    //
    // These build a LOCAL ViewModel after stubbing `userDataChanges`: the
    // suite's setUp-built VM starts its refresher collector before this test
    // can stub the flow, and a relaxed-mock Flow's collect completes
    // immediately — killing the collector before the first emit.

    @Test
    fun `userData change while inactive defers a silent reload to the next entry`() = runTest {
        every { userDataChanges.userDataChanges } returns userDataEvents
        stubCollectionFetch()
        val viewModel = collectionViewModel()

        viewModel.loadCollection("c1")
        advanceUntilIdle()
        coVerify(exactly = 1) { collectionOperations.getCollectionItems("c1", any(), any(), any()) }

        // A write confirmed while the screen is NOT on screen only marks stale.
        viewModel.deferredRefresher.onScreenActiveChanged(false)
        userDataEvents.emit(UserDataChange("user-1", listOf("m1")))
        advanceUntilIdle()
        coVerify(exactly = 1) { collectionOperations.getCollectionItems("c1", any(), any(), any()) }

        // Re-entry fires the single deferred reload — silently: Success is
        // never dropped back to Loading on the way.
        viewModel.deferredRefresher.onScreenActiveChanged(true)
        advanceUntilIdle()
        coVerify(exactly = 2) { collectionOperations.getCollectionItems("c1", any(), any(), any()) }
        assertTrue(viewModel.uiState.value is CollectionDetailUiState.Success)
    }

    @Test
    fun `a silent reload failure keeps the last success instead of flashing error`() = runTest {
        every { userDataChanges.userDataChanges } returns userDataEvents
        coEvery { detailFeed.getMediaDetail("c1", force = false) } returns Result.success(
            MediaDetail(item = MediaItem(id = "c1", name = "Collection", mediaType = MediaType.COLLECTION))
        ) andThen Result.failure(RuntimeException("offline blip"))
        coEvery { collectionOperations.getCollectionItems("c1", any(), any(), any()) } returns Result.success(
            SearchResult(items = emptyList(), totalRecordCount = 0, startIndex = 0),
        )
        val viewModel = collectionViewModel()

        viewModel.loadCollection("c1")
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value is CollectionDetailUiState.Success)

        viewModel.deferredRefresher.onScreenActiveChanged(false)
        userDataEvents.emit(UserDataChange("user-1", listOf("m1")))
        advanceUntilIdle()
        viewModel.deferredRefresher.onScreenActiveChanged(true)
        advanceUntilIdle()

        // The silent refresh DID run (second fetch) and its detail read
        // failed — yet serve-stale-while-revalidate keeps the last Success
        // instead of flashing an Error screen over the old content.
        coVerify(exactly = 2) { collectionOperations.getCollectionItems("c1", any(), any(), any()) }
        assertTrue(viewModel.uiState.value is CollectionDetailUiState.Success)
    }

    // The no-stack/skip-re-arm choreography pair this suite used to re-pin
    // (in-flight loud loads holding a gated repo read) is module behaviour
    // now — DeferredFetchCoordinatorTest owns that table. What stays here is
    // the host surface: the guard's failure half, expressed through
    // loadCollection's public state.

    @Test
    fun `loadCollection after an Error reloads instead of no-oping`() = runTest {
        backgroundScope.launch { viewModel.uiState.collect { /* warm */ } }
        every { userDataChanges.userDataChanges } returns userDataEvents
        coEvery { detailFeed.getMediaDetail("c1", force = false) } returns Result.failure(RuntimeException("offline"))
        coEvery { collectionOperations.getCollectionItems("c1", any(), any(), any()) } returns Result.success(
            SearchResult(items = emptyList(), totalRecordCount = 0, startIndex = 0),
        )
        val viewModel = collectionViewModel()

        viewModel.loadCollection("c1")
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value is CollectionDetailUiState.Error)

        // Back-stack re-entry re-runs the screen's LaunchedEffect: a failed
        // loud load re-arms the guard, so re-entry reloads and heals.
        coEvery { detailFeed.getMediaDetail("c1", force = false) } returns Result.success(
            MediaDetail(item = MediaItem(id = "c1", name = "Collection", mediaType = MediaType.COLLECTION))
        )
        viewModel.loadCollection("c1")
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value is CollectionDetailUiState.Success)
        coVerify(exactly = 2) { detailFeed.getMediaDetail("c1", any()) }
    }

    @Test
    fun `deferred silent reload forces both the detail and the items read`() = runTest {
        every { userDataChanges.userDataChanges } returns userDataEvents
        stubCollectionFetch()
        val viewModel = collectionViewModel()

        viewModel.loadCollection("c1")
        advanceUntilIdle()
        viewModel.deferredRefresher.onScreenActiveChanged(false)
        userDataEvents.emit(UserDataChange("user-1", listOf("m1")))
        advanceUntilIdle()
        viewModel.deferredRefresher.onScreenActiveChanged(true)
        advanceUntilIdle()

        // The loud load goes through the cache; the silent regeneration must
        // bypass BOTH halves — a member flip never evicts the collection's
        // page key (items), and a write touching the collection item itself
        // (favorite from elsewhere) never evicts the detail key. Same two
        // levers the album detail's silent refresh uses.
        coVerify(exactly = 1) { detailFeed.getMediaDetail("c1", force = false) }
        coVerify(exactly = 1) { detailFeed.getMediaDetail("c1", force = true) }
        coVerify(exactly = 1) { collectionOperations.getCollectionItems("c1", any(), any(), force = false) }
        coVerify(exactly = 1) { collectionOperations.getCollectionItems("c1", any(), any(), force = true) }
    }

    private fun stubCollectionFetch() {
        coEvery { detailFeed.getMediaDetail("c1", force = false) } returns Result.success(
            MediaDetail(item = MediaItem(id = "c1", name = "Collection", mediaType = MediaType.COLLECTION))
        )
        coEvery { collectionOperations.getCollectionItems("c1", any(), any(), any()) } returns Result.success(
            SearchResult(items = emptyList(), totalRecordCount = 0, startIndex = 0),
        )
    }

    private fun collectionViewModel() = CollectionDetailViewModel(
        detailFeed,
        collectionOperations,
        userDataChanges,
        userDataMutator,
        imageUrlProvider,
        artworkUrls = ArtworkUrls.EMPTY,
        mediaDownloadActions = mockk<com.raulshma.jellyplay.core.data.download.MediaDownloadActions>(relaxed = true),
        discover = mockk(relaxed = true),
        requestSupport = mockk(relaxed = true),
        tmdbApiClient = mockk(relaxed = true),
    )
}

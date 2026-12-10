package com.raulshma.jellyplay.feature.details

import com.raulshma.jellyplay.core.data.repository.DetailFeed
import com.raulshma.jellyplay.core.data.repository.LibraryFeed
import com.raulshma.jellyplay.core.data.repository.VideoBookmarksRepository
import com.raulshma.jellyplay.core.data.util.DefaultArtworkUrls
import com.raulshma.jellyplay.core.data.util.ImageUrlProvider
import com.raulshma.jellyplay.core.model.MediaDetail
import com.raulshma.jellyplay.core.model.MediaItem
import com.raulshma.jellyplay.core.model.MediaType
import com.raulshma.jellyplay.core.model.VideoBookmark
import com.raulshma.jellyplay.core.testfixtures.MainDispatcherRule
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Pins [VideoBookmarksViewModel]'s IdEnricher adoption (the HiddenContent
 * template): concurrency-1 hydration lands rows grouped by hydrated type,
 * the failed-id latch stops refetch loops until a prune releases it, a
 * superseded hydration pass never lands, and loading is settle-counted —
 * it falls only when the last missing id of the pass settles (the
 * pre-adoption loop-end semantics), not at the first settle.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class VideoBookmarksViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private class FakeBookmarksRepository(
        initial: List<VideoBookmark>,
    ) : VideoBookmarksRepository {
        private val _bookmarks = MutableStateFlow(initial)
        override val bookmarks: StateFlow<List<VideoBookmark>> = _bookmarks

        fun set(bookmarks: List<VideoBookmark>) {
            _bookmarks.value = bookmarks
        }

        override suspend fun refresh() = Unit

        override suspend fun forItem(
            itemId: String,
            tmdbId: String?,
            tvdbId: String?,
            seasonNumber: Int?,
            episodeNumber: Int?,
        ): List<VideoBookmark> = _bookmarks.value.filter { it.itemId == itemId }

        override suspend fun upsert(
            id: String?,
            itemId: String,
            timestampTicks: Long,
            label: String,
            tmdbId: String?,
            tvdbId: String?,
            seasonNumber: Int?,
            episodeNumber: Int?,
        ): VideoBookmark {
            val bookmark = VideoBookmark(
                id = id ?: "b-$itemId-$timestampTicks",
                itemId = itemId,
                timestampTicks = timestampTicks,
                label = label,
                tmdbId = tmdbId,
                tvdbId = tvdbId,
                seasonNumber = seasonNumber,
                episodeNumber = episodeNumber,
            )
            _bookmarks.value = _bookmarks.value.filterNot { it.id == bookmark.id } + bookmark
            return bookmark
        }

        override suspend fun delete(id: String) {
            _bookmarks.value = _bookmarks.value.filterNot { it.id == id }
        }

        override suspend fun mergeDuplicates(ids: List<String>): VideoBookmark? =
            _bookmarks.value.firstOrNull { it.id in ids }

        override suspend fun shift(ids: List<String>, itemId: String?, deltaTicks: Long) = Unit

        override suspend fun relink(
            id: String,
            newItemId: String,
            tmdbId: String?,
            tvdbId: String?,
        ): VideoBookmark? = null
    }

    private lateinit var detailFeed: DetailFeed
    private lateinit var libraryFeed: LibraryFeed
    private lateinit var artworkUrls: DefaultArtworkUrls

    /** Detail fetches, in start order (one entry per id, refetches included). */
    private val fetchCalls = mutableListOf<String>()

    /** Ids whose detail fetch parks until the test completes the gate. */
    private val gates = mutableMapOf<String, CompletableDeferred<Unit>>()

    /** Ids whose detail fetch fails. */
    private val failingIds = mutableSetOf<String>()

    @BeforeTest
    fun setUp() {
        detailFeed = mockk(relaxed = true)
        libraryFeed = mockk(relaxed = true)
        val imageUrlProvider = mockk<ImageUrlProvider>(relaxed = true)
        every { imageUrlProvider.getImageUrl(any()) } answers {
            "https://server/Items/${firstArg<String>()}/Images/Primary"
        }
        artworkUrls = DefaultArtworkUrls(imageUrlProvider)

        coEvery { detailFeed.getMediaDetail(any(), force = false) } coAnswers {
            val id = firstArg<String>()
            fetchCalls += id
            gates[id]?.await()
            if (id in failingIds) {
                Result.failure(IllegalStateException("boom $id"))
            } else {
                val type = if (id.startsWith("s-")) MediaType.SERIES else MediaType.MOVIE
                Result.success(
                    MediaDetail(item = MediaItem(id = id, name = "Title $id", mediaType = type)),
                )
            }
        }
    }

    private fun bookmark(itemId: String) = VideoBookmark(
        id = "b-$itemId",
        itemId = itemId,
        timestampTicks = 1_000,
        label = "pin $itemId",
    )

    private fun viewModel(
        initial: List<VideoBookmark>,
    ): Pair<VideoBookmarksViewModel, FakeBookmarksRepository> {
        val repo = FakeBookmarksRepository(initial)
        return VideoBookmarksViewModel(repo, detailFeed, libraryFeed, artworkUrls) to repo
    }

    private fun VideoBookmarksViewModel.rowsIn(tab: VideoBookmarkTab): List<VideoBookmarkRowState> =
        state.value.rowsByTab[tab].orEmpty()

    @Test
    fun hydration_lands_rows_by_tab_and_loading_falls_only_at_last_settle() = runTest(mainDispatcherRule.testDispatcher) {
        gates["m-1"] = CompletableDeferred()
        gates["s-1"] = CompletableDeferred()
        failingIds += "o-1"
        val (vm, _) = viewModel(listOf(bookmark("m-1"), bookmark("s-1"), bookmark("o-1")))
        advanceUntilIdle()

        // Parked on m-1's gate: rows published unhydrated (unhydrated pins
        // tab as OTHERS until their type lands), still loading.
        assertTrue(vm.state.value.loading)
        assertEquals(3, vm.rowsIn(VideoBookmarkTab.OTHERS).size)
        assertTrue(vm.rowsIn(VideoBookmarkTab.MOVIES).isEmpty())

        // First settle (concurrency 1: m-1 lands, s-1 starts and parks) —
        // loading must NOT fall yet: it is settle-counted to the last id.
        gates.getValue("m-1").complete(Unit)
        advanceUntilIdle()
        assertEquals("Title m-1", vm.rowsIn(VideoBookmarkTab.MOVIES).single().item?.name)
        assertTrue(vm.state.value.loading, "loading falls only when the last missing id settles")

        // Last settles: s-1 lands in SERIES, o-1 fails into an orphan row.
        gates.getValue("s-1").complete(Unit)
        advanceUntilIdle()
        assertFalse(vm.state.value.loading)
        assertEquals(listOf("m-1"), vm.rowsIn(VideoBookmarkTab.MOVIES).map { it.bookmark.itemId })
        assertEquals(listOf("s-1"), vm.rowsIn(VideoBookmarkTab.SERIES).map { it.bookmark.itemId })
        assertEquals(1, vm.state.value.orphanCount)
        assertEquals(listOf("o-1"), vm.rowsIn(VideoBookmarkTab.OTHERS).map { it.bookmark.itemId })
        assertTrue(vm.rowsIn(VideoBookmarkTab.OTHERS).single().isOrphan)
    }

    @Test
    fun failure_latches_until_pruned_and_resolved_ids_are_not_refetched() = runTest(mainDispatcherRule.testDispatcher) {
        failingIds += "x-1"
        val (vm, repo) = viewModel(listOf(bookmark("x-1"), bookmark("m-1")))
        advanceUntilIdle()
        assertEquals(1, fetchCalls.count { it == "x-1" })
        assertEquals(1, fetchCalls.count { it == "m-1" })
        assertFalse(vm.state.value.loading)
        assertTrue(vm.rowsIn(VideoBookmarkTab.OTHERS).single().isOrphan)

        // A later emission adding m-2: x-1 stays latched (no refetch loop),
        // m-1 reuses the cache, only m-2 fetches.
        repo.set(listOf(bookmark("x-1"), bookmark("m-1"), bookmark("m-2")))
        advanceUntilIdle()
        assertEquals(1, fetchCalls.count { it == "x-1" }, "latched failure must not refetch")
        assertEquals(1, fetchCalls.count { it == "m-1" }, "resolved id must reuse the cache")
        assertEquals(1, fetchCalls.count { it == "m-2" })

        // Removing x-1 prunes its latch; re-adding it fetches again.
        repo.set(listOf(bookmark("m-1"), bookmark("m-2")))
        advanceUntilIdle()
        repo.set(listOf(bookmark("m-1"), bookmark("m-2"), bookmark("x-1")))
        advanceUntilIdle()
        assertEquals(2, fetchCalls.count { it == "x-1" }, "prune released the latch")
        assertEquals(1, fetchCalls.count { it == "m-1" })
        assertTrue(vm.rowsIn(VideoBookmarkTab.OTHERS).single().isOrphan)
    }

    @Test
    fun superseded_hydration_does_not_land() = runTest(mainDispatcherRule.testDispatcher) {
        gates["a-1"] = CompletableDeferred()
        val (vm, repo) = viewModel(listOf(bookmark("a-1")))
        advanceUntilIdle()
        assertTrue(vm.state.value.loading)
        assertEquals(listOf("a-1"), fetchCalls)

        // The list is replaced while a-1's fetch is parked: the pass is
        // cancelled and b-1 hydrates instead.
        repo.set(listOf(bookmark("b-1")))
        advanceUntilIdle()
        assertEquals("Title b-1", vm.rowsIn(VideoBookmarkTab.MOVIES).single().item?.name)
        assertFalse(vm.state.value.loading)

        // Releasing the superseded gate lands nothing.
        gates.getValue("a-1").complete(Unit)
        advanceUntilIdle()
        val landed = vm.state.value.rowsByTab.values.flatten().mapNotNull { it.item?.id }
        assertEquals(listOf("b-1"), landed)
        assertEquals(1, fetchCalls.count { it == "a-1" })
        assertEquals(1, fetchCalls.count { it == "b-1" })
    }

    @Test
    fun search_refilters_published_rows_without_refetching() = runTest(mainDispatcherRule.testDispatcher) {
        val (vm, _) = viewModel(listOf(bookmark("m-1"), bookmark("m-2")))
        advanceUntilIdle()
        assertEquals(2, fetchCalls.size)

        vm.setSearchQuery("Title m-2")
        advanceUntilIdle()
        assertEquals(listOf("m-2"), vm.rowsIn(VideoBookmarkTab.MOVIES).map { it.bookmark.itemId })
        assertEquals(2, fetchCalls.size, "search is a pure re-filter of the published rows")
    }
}

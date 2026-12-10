package com.raulshma.jellyplay.feature.home

import com.raulshma.jellyplay.core.data.repository.DetailFeed
import com.raulshma.jellyplay.core.data.repository.HiddenContentRepository
import com.raulshma.jellyplay.core.data.util.DefaultArtworkUrls
import com.raulshma.jellyplay.core.data.util.ImageUrlProvider
import com.raulshma.jellyplay.core.model.HiddenContentEntry
import com.raulshma.jellyplay.core.model.HiddenContentSnapshot
import com.raulshma.jellyplay.core.model.HiddenScope
import com.raulshma.jellyplay.core.model.HiddenTargetType
import com.raulshma.jellyplay.core.model.MediaDetail
import com.raulshma.jellyplay.core.model.MediaItem
import com.raulshma.jellyplay.core.model.MediaType
import com.raulshma.jellyplay.core.testfixtures.MainDispatcherRule
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Pins the unified Hidden Content ViewModel: snapshot → grouped sections
 * (Movies / Series with nested children / Cast / Others), scoped-only +
 * search filters, and the unhide → pendingUndo → undoUnhide round-trip.
 * The repository is a hand-rolled fake over a MutableStateFlow (the VM's
 * only read); writes mutate it back like the real impl's mirror would.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class HiddenContentViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private class FakeHiddenRepository(
        initial: List<HiddenContentEntry>,
    ) : HiddenContentRepository {
        private val _snapshot = MutableStateFlow(HiddenContentSnapshot(initial))
        override val snapshot: StateFlow<HiddenContentSnapshot> = _snapshot
        override val hidePromptSnoozedUntilMs = MutableStateFlow(0L)

        override suspend fun refresh() = Unit

        override suspend fun hide(itemId: String, targetType: HiddenTargetType, scope: HiddenScope, seriesId: String?) {
            _snapshot.value = HiddenContentSnapshot(
                entries = _snapshot.value.entries.filterNot { it.itemId == itemId && it.scope == scope } +
                    HiddenContentEntry(itemId, targetType, scope, seriesId),
            )
        }

        override suspend fun unhide(itemId: String, scope: HiddenScope?) {
            _snapshot.value = HiddenContentSnapshot(
                entries = _snapshot.value.entries.filterNot {
                    it.itemId == itemId && (scope == null || it.scope == scope)
                },
            )
        }

        override suspend fun clear(scope: HiddenScope?) {
            _snapshot.value = HiddenContentSnapshot(
                entries = if (scope == null) emptyList() else _snapshot.value.entries.filterNot { it.scope == scope },
            )
        }

        override suspend fun snoozeHidePrompt(nowMs: Long) = Unit
        override suspend fun adminList(userId: String) = _snapshot.value.entries
        override suspend fun adminHide(userId: String, itemId: String, targetType: HiddenTargetType, scope: HiddenScope, seriesId: String?) = hide(itemId, targetType, scope, seriesId)
        override suspend fun adminUnhide(userId: String, itemId: String, scope: HiddenScope?) = unhide(itemId, scope)
        override suspend fun adminClear(userId: String, scope: HiddenScope?) = clear(scope)
    }

    private lateinit var detailFeed: DetailFeed
    private lateinit var imageUrlProvider: ImageUrlProvider

    @BeforeTest
    fun setUp() {
        detailFeed = mockk(relaxed = true)
        imageUrlProvider = mockk(relaxed = true)
        every { imageUrlProvider.getImageUrl(any()) } answers { "https://server/Items/${firstArg<String>()}/Images/Primary" }
        coEvery { detailFeed.getMediaDetail(any(), force = false) } answers {
            val id = firstArg<String>()
            Result.success(MediaDetail(item = MediaItem(id = id, name = "Title $id", mediaType = MediaType.MOVIE)))
        }
    }

    private fun viewModel(entries: List<HiddenContentEntry>): Pair<HiddenContentViewModel, FakeHiddenRepository> {
        val repo = FakeHiddenRepository(entries)
        return HiddenContentViewModel(repo, detailFeed, DefaultArtworkUrls(imageUrlProvider)) to repo
    }

    private val seriesEntry = HiddenContentEntry("series-1", HiddenTargetType.SERIES, HiddenScope.GLOBAL, createdAt = 1)
    private val childEntry = HiddenContentEntry("ep-3", HiddenTargetType.EPISODE, HiddenScope.NEXT_UP, seriesId = "series-1", createdAt = 3)
    private val movieEntry = HiddenContentEntry("movie-1", HiddenTargetType.MOVIE, HiddenScope.GLOBAL, createdAt = 2)
    private val personEntry = HiddenContentEntry("person-1", HiddenTargetType.PERSON, HiddenScope.GLOBAL, createdAt = 4)

    @Test
    fun groupsIntoMoviesSeriesWithChildrenAndCast() = runTest(mainDispatcherRule.testDispatcher) {
        val (vm, _) = viewModel(listOf(seriesEntry, childEntry, movieEntry, personEntry))
        advanceUntilIdle()

        val sections = vm.state.value.sections
        assertEquals(
            listOf(HiddenSectionKind.MOVIES, HiddenSectionKind.SERIES, HiddenSectionKind.CAST),
            sections.map { it.kind },
        )
        val seriesSection = sections.first { it.kind == HiddenSectionKind.SERIES }
        assertEquals(listOf("series-1"), seriesSection.seriesRows.map { it.row.itemId })
        assertEquals(listOf("ep-3"), seriesSection.seriesRows.single().children.map { it.itemId })
        assertEquals(4, vm.state.value.totalCount)
    }

    @Test
    fun scopedOnly_FiltersToNonGlobalRows() = runTest(mainDispatcherRule.testDispatcher) {
        val (vm, _) = viewModel(listOf(seriesEntry, childEntry, movieEntry))
        advanceUntilIdle()

        vm.setScopedOnly(true)
        advanceUntilIdle()

        val sections = vm.state.value.sections
        assertEquals(1, sections.size)
        // The scoped child survives alone (its series row is global-filtered
        // out, so the child lands in Others).
        assertEquals(HiddenSectionKind.OTHERS, sections.single().kind)
        assertEquals(listOf("ep-3"), sections.single().rows.map { it.itemId })
    }

    @Test
    fun search_MatchesHydratedNames() = runTest(mainDispatcherRule.testDispatcher) {
        val (vm, _) = viewModel(listOf(movieEntry, seriesEntry))
        advanceUntilIdle()

        vm.setSearchQuery("Title movie-1")
        advanceUntilIdle()

        val sections = vm.state.value.sections
        assertEquals(listOf("movie-1"), sections.flatMap { it.rows }.map { it.itemId })
    }

    @Test
    fun unhide_ParksUndo_AndUndoRestores() = runTest(mainDispatcherRule.testDispatcher) {
        val (vm, repo) = viewModel(listOf(movieEntry))
        advanceUntilIdle()

        vm.unhide(movieEntry)
        advanceUntilIdle()
        assertEquals(movieEntry, vm.state.value.pendingUndo)
        assertTrue(repo.snapshot.value.entries.isEmpty())

        vm.undoUnhide()
        advanceUntilIdle()
        assertNull(vm.state.value.pendingUndo)
        assertEquals(listOf("movie-1"), repo.snapshot.value.entries.map { it.itemId })
    }

    @Test
    fun unhideAll_ClearsEverything() = runTest(mainDispatcherRule.testDispatcher) {
        val (vm, repo) = viewModel(listOf(movieEntry, seriesEntry))
        advanceUntilIdle()

        vm.unhideAll()
        advanceUntilIdle()

        assertTrue(repo.snapshot.value.entries.isEmpty())
        assertTrue(vm.state.value.sections.isEmpty())
    }

    @Test
    fun expandCollapse_TogglesSeriesExpansion() = runTest(mainDispatcherRule.testDispatcher) {
        val (vm, _) = viewModel(listOf(seriesEntry, childEntry))
        advanceUntilIdle()

        vm.toggleExpanded("series-1")
        assertTrue("series-1" in vm.state.value.expandedSeriesIds)
        vm.collapseAll()
        assertTrue(vm.state.value.expandedSeriesIds.isEmpty())
        vm.expandAll()
        assertTrue("series-1" in vm.state.value.expandedSeriesIds)
    }
}

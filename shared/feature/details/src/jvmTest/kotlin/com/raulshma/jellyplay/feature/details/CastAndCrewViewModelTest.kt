package com.raulshma.jellyplay.feature.details

import com.raulshma.jellyplay.core.data.repository.DetailFeed
import com.raulshma.jellyplay.core.data.util.ArtworkUrls
import com.raulshma.jellyplay.core.data.util.ImageUrlProvider
import com.raulshma.jellyplay.core.datastore.settings.PreferenceProjections
import com.raulshma.jellyplay.core.model.DetailPreferences
import com.raulshma.jellyplay.core.model.MediaDetail
import com.raulshma.jellyplay.core.model.MediaItem
import com.raulshma.jellyplay.core.model.MediaType
import com.raulshma.jellyplay.core.model.PersonInfo
import com.raulshma.jellyplay.core.testfixtures.MainDispatcherRule
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.BeforeTest
import kotlin.test.Test
import org.junit.Rule

@OptIn(ExperimentalCoroutinesApi::class)
class CastAndCrewViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()


    private lateinit var detailFeed: DetailFeed
    private lateinit var imageUrlProvider: ImageUrlProvider
    private lateinit var viewModel: CastAndCrewViewModel

    @BeforeTest
    fun setUp() {
        detailFeed = mockk(relaxed = true)
        imageUrlProvider = mockk(relaxed = true)
        val projections = mockk<PreferenceProjections>(relaxed = true)
        every { projections.detailPreferences } returns MutableStateFlow(DetailPreferences())
        viewModel = CastAndCrewViewModel(detailFeed, imageUrlProvider, ArtworkUrls.EMPTY, projections)
    }

    @Test
    fun `initial state is Loading`() {
        assertEquals(CastAndCrewUiState.Loading, viewModel.uiState.value)
    }

    @Test
    fun `load success partitions cast and crew`() = runTest(mainDispatcherRule.testDispatcher) {
        backgroundScope.launch { viewModel.uiState.collect { /* warm */ } }
        val person = MediaItem(id = "m1", name = "Movie 1", mediaType = MediaType.MOVIE)
        coEvery { detailFeed.getMediaDetail("m1", any()) } returns Result.success(
            MediaDetail(
                item = person,
                people = listOf(
                    PersonInfo(id = "p1", name = "Actor", type = "Actor"),
                    PersonInfo(id = "p2", name = "Director", type = "Director"),
                ),
            ),
        )

        viewModel.load("m1")
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertTrue(state is CastAndCrewUiState.Success)
        val success = state as CastAndCrewUiState.Success
        assertEquals("Movie 1", success.title)
        assertEquals(listOf("p1"), success.cast.map { it.id })
        assertEquals(listOf("p2"), success.crew.map { it.id })
    }

    @Test
    fun `load failure emits Error and calls the repository exactly once`() = runTest(mainDispatcherRule.testDispatcher) {
        backgroundScope.launch { viewModel.uiState.collect { /* warm */ } }
        coEvery { detailFeed.getMediaDetail("m1", any()) } returns Result.failure(RuntimeException("boom"))

        viewModel.load("m1")
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value is CastAndCrewUiState.Error)
        // Retry is owned by the data layer; this layer must not re-issue calls.
        coVerify(exactly = 1) { detailFeed.getMediaDetail("m1", any()) }
    }

    @Test
    fun `load failure with null message falls back to the generic error`() = runTest(mainDispatcherRule.testDispatcher) {
        backgroundScope.launch { viewModel.uiState.collect { /* warm */ } }
        coEvery { detailFeed.getMediaDetail("m1", any()) } returns Result.failure(IllegalStateException())

        viewModel.load("m1")
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertTrue(state is CastAndCrewUiState.Error)
        assertEquals("Failed to load", (state as CastAndCrewUiState.Error).message)
    }

    @Test
    fun `load resets a prior Success state to Loading before resolving`() = runTest(mainDispatcherRule.testDispatcher) {
        backgroundScope.launch { viewModel.uiState.collect { /* warm */ } }
        coEvery { detailFeed.getMediaDetail(any(), any()) } returns Result.success(
            MediaDetail(
                item = MediaItem(id = "m1", name = "Movie 1", mediaType = MediaType.MOVIE),
                people = listOf(PersonInfo(id = "p1", name = "Actor", type = "Actor")),
            ),
        )

        viewModel.load("m1")
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value is CastAndCrewUiState.Success)

        // A second load for another item must flip back to Loading first — the
        // previous title's cast must never bleed into the new screen.
        val gate = kotlinx.coroutines.CompletableDeferred<Result<MediaDetail>>()
        coEvery { detailFeed.getMediaDetail("m2", any()) } coAnswers { gate.await() }
        viewModel.load("m2")
        advanceUntilIdle()

        assertEquals(CastAndCrewUiState.Loading, viewModel.uiState.value)

        gate.complete(
            Result.success(
                MediaDetail(
                    item = MediaItem(id = "m2", name = "Movie 2", mediaType = MediaType.MOVIE),
                    people = emptyList(),
                ),
            ),
        )
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertTrue(state is CastAndCrewUiState.Success)
        assertEquals("Movie 2", (state as CastAndCrewUiState.Success).title)
    }

    @Test
    fun `a slower earlier load landing after a newer load does not overwrite it`() = runTest(mainDispatcherRule.testDispatcher) {
        backgroundScope.launch { viewModel.uiState.collect { /* warm */ } }
        // load() launches are untracked, so nothing cancels the m1 fetch
        // when m2 starts — only the epoch guard drops its late landing.
        val gate = CompletableDeferred<Result<MediaDetail>>()
        coEvery { detailFeed.getMediaDetail("m1", any()) } coAnswers { gate.await() }
        coEvery { detailFeed.getMediaDetail("m2", any()) } returns Result.success(
            MediaDetail(
                item = MediaItem(id = "m2", name = "Movie 2", mediaType = MediaType.MOVIE),
                people = emptyList(),
            ),
        )

        viewModel.load("m1")
        advanceUntilIdle() // the m1 fetch is parked on the gate
        viewModel.load("m2")
        advanceUntilIdle() // m2 lands whole
        assertEquals("Movie 2", (viewModel.uiState.value as CastAndCrewUiState.Success).title)

        gate.complete(
            Result.success(
                MediaDetail(
                    item = MediaItem(id = "m1", name = "Movie 1", mediaType = MediaType.MOVIE),
                    people = emptyList(),
                ),
            ),
        )
        advanceUntilIdle()

        assertEquals(
            "Movie 2",
            (viewModel.uiState.value as CastAndCrewUiState.Success).title,
            "the stale m1 landing must not overwrite the showing m2",
        )
    }

    @Test
    fun `getImageUrl delegates to the injected provider`() {
        every { imageUrlProvider.getImageUrl("p1") } returns "http://img/p1"

        assertEquals("http://img/p1", viewModel.getImageUrl("p1"))
    }
}

package com.raulshma.jellyplay.feature.details

import com.raulshma.jellyplay.core.data.repository.DetailFeed
import com.raulshma.jellyplay.core.model.MediaDetail
import com.raulshma.jellyplay.core.model.MediaItem
import com.raulshma.jellyplay.core.model.MediaType
import com.raulshma.jellyplay.core.testfixtures.MainDispatcherRule
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.BeforeTest
import kotlin.test.Test
import org.junit.Rule

@OptIn(ExperimentalCoroutinesApi::class)
class MediaInfoViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()


    private lateinit var detailFeed: DetailFeed
    private lateinit var viewModel: MediaInfoViewModel

    @BeforeTest
    fun setUp() {
        detailFeed = mockk(relaxed = true)
        viewModel = MediaInfoViewModel(detailFeed)
    }

    @Test
    fun `initial state is Loading`() {
        assertEquals(MediaInfoUiState.Loading, viewModel.uiState.value)
    }

    @Test
    fun `load success emits Success with detail`() = runTest(mainDispatcherRule.testDispatcher) {
        backgroundScope.launch { viewModel.uiState.collect { /* warm */ } }
        val detail = MediaDetail(item = MediaItem(id = "m1", name = "Movie", mediaType = MediaType.MOVIE))
        coEvery { detailFeed.getMediaDetail("m1", any()) } returns Result.success(detail)

        viewModel.load("m1")
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertTrue(state is MediaInfoUiState.Success)
        assertEquals("m1", (state as MediaInfoUiState.Success).detail.item.id)
    }

    @Test
    fun `load failure emits Error with message`() = runTest(mainDispatcherRule.testDispatcher) {
        backgroundScope.launch { viewModel.uiState.collect { /* warm */ } }
        coEvery { detailFeed.getMediaDetail("m1", any()) } returns Result.failure(RuntimeException("boom"))

        viewModel.load("m1")
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertTrue(state is MediaInfoUiState.Error)
        assertEquals("boom", (state as MediaInfoUiState.Error).message)
    }

    @Test
    fun `load failure with null message falls back to generic error`() = runTest(mainDispatcherRule.testDispatcher) {
        backgroundScope.launch { viewModel.uiState.collect { /* warm */ } }
        coEvery { detailFeed.getMediaDetail("m1", any()) } returns Result.failure(RuntimeException())

        viewModel.load("m1")
        advanceUntilIdle()

        val state = viewModel.uiState.value as MediaInfoUiState.Error
        assertEquals("Failed to load media info", state.message)
    }

    @Test
    fun `load resets prior Success state to Loading then resolves`() = runTest(mainDispatcherRule.testDispatcher) {
        backgroundScope.launch { viewModel.uiState.collect { /* warm */ } }
        coEvery { detailFeed.getMediaDetail("m1", any()) } returns Result.success(
            MediaDetail(item = MediaItem(id = "m1", name = "Movie", mediaType = MediaType.MOVIE)),
        )
        coEvery { detailFeed.getMediaDetail("m2", any()) } returns Result.success(
            MediaDetail(item = MediaItem(id = "m2", name = "Movie 2", mediaType = MediaType.MOVIE)),
        )

        viewModel.load("m1")
        advanceUntilIdle()
        assertEquals("m1", (viewModel.uiState.value as MediaInfoUiState.Success).detail.item.id)

        viewModel.load("m2")
        // Synchronously observes the reset before the repo call resolves.
        assertEquals(MediaInfoUiState.Loading, viewModel.uiState.value)
        advanceUntilIdle()
        assertEquals("m2", (viewModel.uiState.value as MediaInfoUiState.Success).detail.item.id)
    }

    @Test
    fun `a slower earlier load landing after a newer load does not overwrite it`() = runTest(mainDispatcherRule.testDispatcher) {
        backgroundScope.launch { viewModel.uiState.collect { /* warm */ } }
        // load() launches are untracked, so nothing cancels the m1 fetch
        // when m2 starts — only the epoch guard drops its late landing.
        val gate = CompletableDeferred<Result<MediaDetail>>()
        coEvery { detailFeed.getMediaDetail("m1", any()) } coAnswers { gate.await() }
        coEvery { detailFeed.getMediaDetail("m2", any()) } returns Result.success(
            MediaDetail(item = MediaItem(id = "m2", name = "Movie 2", mediaType = MediaType.MOVIE)),
        )

        viewModel.load("m1")
        advanceUntilIdle() // the m1 fetch is parked on the gate
        viewModel.load("m2")
        advanceUntilIdle() // m2 lands whole
        assertEquals("m2", (viewModel.uiState.value as MediaInfoUiState.Success).detail.item.id)

        gate.complete(
            Result.success(
                MediaDetail(item = MediaItem(id = "m1", name = "Movie 1", mediaType = MediaType.MOVIE)),
            ),
        )
        advanceUntilIdle()

        assertEquals(
            "m2",
            (viewModel.uiState.value as MediaInfoUiState.Success).detail.item.id,
            "the stale m1 landing must not overwrite the showing m2",
        )
    }
}

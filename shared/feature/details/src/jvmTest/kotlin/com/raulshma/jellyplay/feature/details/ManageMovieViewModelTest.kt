package com.raulshma.jellyplay.feature.details

import com.raulshma.jellyplay.core.data.repository.ArrAddOperations
import com.raulshma.jellyplay.core.data.repository.DetailFeed
import com.raulshma.jellyplay.core.data.repository.RadarrMovieOperations
import com.raulshma.jellyplay.core.model.MediaDetail
import com.raulshma.jellyplay.core.model.MediaItem
import com.raulshma.jellyplay.core.model.MediaType
import com.raulshma.jellyplay.core.model.arr.ArrMinimumAvailability
import com.raulshma.jellyplay.core.model.arr.ArrMovieResolution
import com.raulshma.jellyplay.core.model.arr.ArrQualityProfileOption
import com.raulshma.jellyplay.core.model.arr.ArrServerOptions
import com.raulshma.jellyplay.core.testfixtures.MainDispatcherRule
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import com.raulshma.jellyplay.feature.details.generated.resources.Res
import com.raulshma.jellyplay.feature.details.generated.resources.detail_manage_movie_no_tmdb
import com.raulshma.jellyplay.feature.details.generated.resources.detail_manage_movie_not_tracked

/**
 * ManageMovieViewModel coverage (the ManageSeriesViewModelTest
 * shape): tmdb load + resolution + profile options, the no-tmdb /
 * not-tracked error arms, optimistic monitored toggle with revert, and the
 * profile update landing.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ManageMovieViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private lateinit var strings: DetailStrings
    private lateinit var detailFeed: DetailFeed
    private lateinit var radarr: RadarrMovieOperations
    private lateinit var arrAdd: ArrAddOperations
    private lateinit var viewModel: ManageMovieViewModel

    @BeforeTest
    fun setUp() {
        strings = DetailStrings { res, _ ->
            when (res) {
                Res.string.detail_manage_movie_no_tmdb -> "no tmdb"
                Res.string.detail_manage_movie_not_tracked -> "not tracked"
                else -> "res#$res"
            }
        }
        detailFeed = mockk(relaxed = true)
        radarr = mockk(relaxed = true)
        arrAdd = mockk(relaxed = true)
        viewModel = ManageMovieViewModel(strings, detailFeed, radarr, arrAdd)
    }

    private fun movieDetail(providerIds: Map<String, String> = mapOf("tmdb" to "693134")) =
        MediaDetail(
            item = MediaItem(id = "item-1", name = "Dune", mediaType = MediaType.MOVIE),
            providerIds = providerIds,
        )

    private fun resolution(monitored: Boolean = true) = ArrMovieResolution(
        serverId = "plugin:3",
        movieId = 7,
        title = "Dune",
        monitored = monitored,
        hasFile = true,
        movieFileId = 11,
        qualityProfileId = 4,
        minimumAvailability = ArrMinimumAvailability.RELEASED,
    )

    private fun stubLoaded() {
        coEvery { detailFeed.getMediaDetail("item-1", any()) } returns Result.success(movieDetail())
        coEvery { radarr.resolveRadarrMovie(693134) } returns Result.success(resolution())
        coEvery { arrAdd.serverOptions(any(), any()) } returns Result.success(
            listOf(
                ArrServerOptions(
                    serverId = "plugin:3",
                    serverName = "Radarr",
                    kind = com.raulshma.jellyplay.core.model.arr.ArrServiceKind.RADARR,
                    qualityProfiles = listOf(
                        ArrQualityProfileOption(4, "HD-1080p"),
                        ArrQualityProfileOption(5, "Ultra-HD"),
                    ),
                ),
            ),
        )
    }

    private fun TestScope.sinkMessages(): MutableList<ManageMovieMessage> {
        val received = mutableListOf<ManageMovieMessage>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.messages.collect { received += it }
        }
        return received
    }

    @Test
    fun `load resolves the movie and its quality profiles`() = runTest {
        stubLoaded()

        viewModel.onEvent(ManageMovieUiEvent.Load("item-1"))
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertEquals(7, state.movie?.movieId)
        assertEquals(listOf(4, 5), state.qualityProfiles.map { it.id })
        assertNull(state.error)
    }

    @Test
    fun `load without a tmdb id surfaces the no-tmdb error`() = runTest {
        coEvery { detailFeed.getMediaDetail("item-1", any()) } returns Result.success(movieDetail(emptyMap()))

        viewModel.onEvent(ManageMovieUiEvent.Load("item-1"))
        advanceUntilIdle()

        assertEquals("no tmdb", viewModel.uiState.value.error)
        assertNull(viewModel.uiState.value.movie)
    }

    @Test
    fun `load untracked surfaces the not-tracked error`() = runTest {
        coEvery { detailFeed.getMediaDetail("item-1", any()) } returns Result.success(movieDetail())
        coEvery { radarr.resolveRadarrMovie(693134) } returns Result.failure(Exception("nope"))

        viewModel.onEvent(ManageMovieUiEvent.Load("item-1"))
        advanceUntilIdle()

        assertEquals("not tracked", viewModel.uiState.value.error)
    }

    @Test
    fun `toggle monitored is optimistic and reverts on failure`() = runTest {
        stubLoaded()
        val messages = sinkMessages()
        viewModel.onEvent(ManageMovieUiEvent.Load("item-1"))
        advanceUntilIdle()
        coEvery { radarr.updateRadarrMovie(693134, monitored = false) } returns Result.failure(Exception("boom"))

        viewModel.onEvent(ManageMovieUiEvent.ToggleMonitored(false))
        // Optimistic arm lands before the repository answers settles the state.
        assertEquals(false, viewModel.uiState.value.movie?.monitored)
        advanceUntilIdle()

        assertEquals(true, viewModel.uiState.value.movie?.monitored)
        assertEquals(1, messages.size)
    }

    @Test
    fun `quality profile update lands the re-read resolution`() = runTest {
        stubLoaded()
        viewModel.onEvent(ManageMovieUiEvent.Load("item-1"))
        advanceUntilIdle()
        coEvery { radarr.updateRadarrMovie(693134, qualityProfileId = 5) } returns
            Result.success(resolution().copy(qualityProfileId = 5))

        viewModel.onEvent(ManageMovieUiEvent.SetQualityProfile(5))
        advanceUntilIdle()

        assertEquals(5, viewModel.uiState.value.movie?.qualityProfileId)
        assertNull(viewModel.uiState.value.busyAction)
    }

    @Test
    fun `monitored failure reverts only monitored and retains an intervening quality success`() = runTest {
        stubLoaded()
        sinkMessages()
        viewModel.onEvent(ManageMovieUiEvent.Load("item-1"))
        advanceUntilIdle()
        assertEquals(true, viewModel.uiState.value.movie?.monitored)
        assertEquals(4, viewModel.uiState.value.movie?.qualityProfileId)

        // The monitored update parks, then fails; the quality-profile update
        // succeeds in between and lands monitored=false as currently shown.
        val monitoredGate = CompletableDeferred<Unit>()
        coEvery { radarr.updateRadarrMovie(693134, monitored = false) } coAnswers {
            monitoredGate.await()
            Result.failure(Exception("boom"))
        }
        coEvery { radarr.updateRadarrMovie(693134, qualityProfileId = 5) } returns
            Result.success(resolution(monitored = false).copy(qualityProfileId = 5))

        viewModel.onEvent(ManageMovieUiEvent.ToggleMonitored(false))
        assertEquals(false, viewModel.uiState.value.movie?.monitored)

        viewModel.onEvent(ManageMovieUiEvent.SetQualityProfile(5))
        advanceUntilIdle()
        assertEquals(5, viewModel.uiState.value.movie?.qualityProfileId)
        assertEquals(false, viewModel.uiState.value.movie?.monitored)

        monitoredGate.complete(Unit)
        advanceUntilIdle()

        // Field-restore: monitored reverts to the pre-toggle value while the
        // intervening quality-profile success is retained (a whole-snapshot
        // restore would resurrect qualityProfileId=4).
        assertEquals(true, viewModel.uiState.value.movie?.monitored)
        assertEquals(5, viewModel.uiState.value.movie?.qualityProfileId)
    }

    @Test
    fun `out of order refresh landings keep the latest bump snapshot`() = runTest {
        stubLoaded()
        viewModel.onEvent(ManageMovieUiEvent.Load("item-1"))
        advanceUntilIdle()

        val staleGate = CompletableDeferred<Unit>()
        val latestGate = CompletableDeferred<Unit>()
        var refreshCalls = 0
        coEvery { radarr.resolveRadarrMovie(693134) } coAnswers {
            refreshCalls++
            if (refreshCalls == 1) {
                staleGate.await()
                Result.success(resolution().copy(title = "Stale"))
            } else {
                latestGate.await()
                Result.success(resolution().copy(title = "Latest"))
            }
        }

        viewModel.onEvent(ManageMovieUiEvent.Refresh)
        runCurrent()
        viewModel.onEvent(ManageMovieUiEvent.Refresh)
        runCurrent()

        latestGate.complete(Unit)
        advanceUntilIdle()
        assertEquals("Latest", viewModel.uiState.value.movie?.title)

        staleGate.complete(Unit)
        advanceUntilIdle()
        assertEquals("Latest", viewModel.uiState.value.movie?.title)
        // One resolve for the initial load plus one per refresh.
        coVerify(exactly = 3) { radarr.resolveRadarrMovie(693134) }
    }
}

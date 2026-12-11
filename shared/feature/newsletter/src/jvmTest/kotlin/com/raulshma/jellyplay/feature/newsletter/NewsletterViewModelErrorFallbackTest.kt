package com.raulshma.jellyplay.feature.newsletter

import com.raulshma.jellyplay.core.data.repository.AuthRepository
import com.raulshma.jellyplay.core.network.api.NewsletterApiClient
import com.raulshma.jellyplay.core.data.util.DefaultArtworkUrls
import com.raulshma.jellyplay.core.data.util.ImageUrlProvider
import com.raulshma.jellyplay.core.datastore.notification.NotificationSlice
import com.raulshma.jellyplay.core.datastore.notification.NotificationStore
import com.raulshma.jellyplay.core.model.NewsletterData
import com.raulshma.jellyplay.core.testfixtures.MainDispatcherRule
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import org.junit.Rule

/**
 * Error-copy and in-flight-flag gaps in [NewsletterViewModel] NOT pinned by
 * [NewsletterViewModelTest] / [NewsletterViewModelEventGapsTest]:
 *
 * 1. A load failure whose exception carries NO message falls back to the
 *    "Failed to load newsletter" literal (the message-present branch is
 *    covered in the main suite).
 * 2. The pull-to-refresh in-flight window: the phase reads
 *    [NewsletterLoadPhase.Refreshing] (never [NewsletterLoadPhase.Loading])
 *    WHILE the load is suspended — the main suite can only observe the
 *    settled state.
 * 3. A successful reload clears a previously surfaced load failure.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class NewsletterViewModelErrorFallbackTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private lateinit var mediaRepository: NewsletterApiClient
    private lateinit var imageUrlProvider: ImageUrlProvider
    private lateinit var notificationStore: NotificationStore
    private lateinit var authRepository: AuthRepository
    private lateinit var notificationSlice: MutableStateFlow<NotificationSlice>

    @BeforeTest
    fun setUp() {
        mediaRepository = mockk()
        imageUrlProvider = mockk()
        notificationStore = mockk()
        authRepository = mockk()
        notificationSlice = MutableStateFlow(NotificationSlice())
        every { notificationStore.notification } returns notificationSlice
        coEvery { notificationStore.setNewsletterLastViewed(any()) } returns Unit
        every { authRepository.currentUser } returns MutableStateFlow(null)
        every { imageUrlProvider.getImageUrl(any()) } returns "https://img/item"
        every { imageUrlProvider.getBackdropUrl(any()) } returns "https://img/backdrop"
        coEvery { mediaRepository.getNewsletterData(any()) } returns
            Result.success(NewsletterData(serverName = "TestServer"))
    }

    private fun createViewModel(): NewsletterViewModel = NewsletterViewModel(
        newsletterApiClient = mediaRepository,
        imageUrlProvider = imageUrlProvider,
        artworkUrls = DefaultArtworkUrls(imageUrlProvider),
        notificationStore = notificationStore,
        authRepository = authRepository,
    )

    @Test
    fun `load failure without a message falls back to the literal`() = runTest(mainDispatcherRule.testDispatcher) {
        coEvery { mediaRepository.getNewsletterData(any()) } returns
            Result.failure(RuntimeException(null as String?))

        val vm = createViewModel()
        advanceUntilIdle()

        assertEquals(NewsletterLoadPhase.Failed("Failed to load newsletter"), vm.uiState.value.loadPhase)
    }

    @Test
    fun `pull-to-refresh raises Refreshing while the load is in flight`() = runTest(mainDispatcherRule.testDispatcher) {
        val gate = kotlinx.coroutines.CompletableDeferred<Result<NewsletterData>>()
        coEvery { mediaRepository.getNewsletterData(any()) } coAnswers { gate.await() }

        val vm = createViewModel()
        advanceUntilIdle()

        vm.onEvent(NewsletterUiEvent.PullToRefresh)
        advanceUntilIdle()

        // In flight: the phase reads Refreshing — the full-screen
        // Loading arm is never raised on the pull-to-refresh path.
        assertEquals(NewsletterLoadPhase.Refreshing, vm.uiState.value.loadPhase)

        gate.complete(Result.success(NewsletterData(serverName = "S4")))
        advanceUntilIdle()
        assertEquals(NewsletterLoadPhase.Ready, vm.uiState.value.loadPhase)
        assertEquals("S4", vm.uiState.value.serverName)
    }

    @Test
    fun `a successful reload clears a previously surfaced load error`() = runTest(mainDispatcherRule.testDispatcher) {
        coEvery { mediaRepository.getNewsletterData(any()) } returns
            Result.failure(IllegalStateException("offline"))
        val vm = createViewModel()
        advanceUntilIdle()
        assertEquals(NewsletterLoadPhase.Failed("offline"), vm.uiState.value.loadPhase)

        coEvery { mediaRepository.getNewsletterData(any()) } returns
            Result.success(NewsletterData(serverName = "Back"))
        vm.onEvent(NewsletterUiEvent.Refresh)
        advanceUntilIdle()

        assertEquals(NewsletterLoadPhase.Ready, vm.uiState.value.loadPhase)
        assertEquals("Back", vm.uiState.value.serverName)
    }
}

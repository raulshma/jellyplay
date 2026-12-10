package com.raulshma.jellyplay.feature.newsletter

import com.raulshma.jellyplay.core.data.error.UserErrorMessages
import com.raulshma.jellyplay.core.data.repository.AuthRepository
import com.raulshma.jellyplay.core.network.api.NewsletterApiClient
import com.raulshma.jellyplay.core.data.util.ArtworkUrls
import com.raulshma.jellyplay.core.data.util.ImageUrlProvider
import com.raulshma.jellyplay.core.datastore.notification.NotificationStore
import com.raulshma.jellyplay.core.model.MediaItem
import com.raulshma.jellyplay.core.model.NewsletterSectionType
import com.raulshma.jellyplay.core.ui.viewmodel.JellyPlayViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.receiveAsFlow
import com.raulshma.jellyplay.feature.newsletter.generated.resources.Res
import com.raulshma.jellyplay.feature.newsletter.generated.resources.newsletter_send_failed
import com.raulshma.jellyplay.feature.newsletter.generated.resources.newsletter_send_success
import com.raulshma.jellyplay.feature.newsletter.generated.resources.newsletter_test_sent
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus
import kotlinx.datetime.todayIn
import kotlin.time.Clock

class NewsletterViewModel(
    private val newsletterApiClient: NewsletterApiClient,
    private val imageUrlProvider: ImageUrlProvider,
    private val artworkUrls: ArtworkUrls,
    private val notificationStore: NotificationStore,
    authRepository: AuthRepository,
) : JellyPlayViewModel() {

    private val _uiState = stateFlow(NewsletterUiState())
    val uiState = _uiState.flow

    /**
     * One-shot send-result feedback ([NewsletterMessage]) — the codified
     * one-shot-Channel idiom (core:ui StateManagementConventions §2:
     * buffered, single collector, never replayed). This replaces the former
     * `NewsletterUiState.sendResult` parked field + `DismissSendResult`
     * consume event, which a StateFlow replayed to every new collector —
     * the send snackbar re-fired on process restoration / re-subscription
     * for a send that happened once, long ago. [NewsletterScreen] collects
     * this in a single [LaunchedEffect] and shows the same snackbar it
     * always has, exactly once per send.
     */
    private val _sendResults = Channel<NewsletterMessage>(Channel.BUFFERED)
    val sendResults: Flow<NewsletterMessage> = _sendResults.receiveAsFlow()

    init {
        loadData()
        launch {
            authRepository.currentUser
                .distinctUntilChangedBy { it?.isAdmin }
                .collect { user ->
                    _uiState.update { it.copy(isAdmin = user?.isAdmin == true) }
                }
        }
    }

    fun onEvent(event: NewsletterUiEvent) {
        when (event) {
            NewsletterUiEvent.Refresh -> loadData()
            NewsletterUiEvent.PullToRefresh -> loadData(isPullToRefresh = true)
            NewsletterUiEvent.Dismiss -> markViewed()
            NewsletterUiEvent.SendNow ->
                _uiState.update { it.copy(pendingSendAction = NewsletterSendAction.SEND_NOW) }
            NewsletterUiEvent.SendTest ->
                _uiState.update { it.copy(pendingSendAction = NewsletterSendAction.SEND_TEST) }
            NewsletterUiEvent.ConfirmSend -> performSend()
            NewsletterUiEvent.DismissSendDialog ->
                _uiState.update { it.copy(pendingSendAction = null) }
        }
    }

    fun getImageUrl(itemId: String): String =
        imageUrlProvider.getImageUrl(itemId)

    fun getBackdropUrl(itemId: String): String =
        imageUrlProvider.getBackdropUrl(itemId)

    fun posterUrl(item: MediaItem): String =
        artworkUrls.poster(item)

    fun backdropUrl(item: MediaItem): String =
        artworkUrls.backdrop(item)

    private fun loadData(isPullToRefresh: Boolean = false) {
        launch {
            _uiState.update {
                it.copy(
                    loadPhase = if (isPullToRefresh) {
                        NewsletterLoadPhase.Refreshing
                    } else {
                        NewsletterLoadPhase.Loading
                    },
                )
            }

            // Pull-to-refresh needs no cache bypass: newsletter data
            // is not cached by this repository, so invalidateCaches()
            // would be a no-op for this screen.

            // kotlinx LocalDate prints ISO "yyyy-MM-dd" zero-padded, so the
            // hand-built "T00:00:00" suffix produces the string the server
            // expects ("2026-09-05T00:00:00").
            val sinceDate =
                "${Clock.System.todayIn(TimeZone.currentSystemDefault()).minus(DatePeriod(days = 7))}T00:00:00"

            newsletterApiClient.getNewsletterData(sinceDate)
                .onSuccess { data ->
                    val prefs = notificationStore.notification.value
                    val resolvedOrder = prefs.newsletterSectionOrder
                        .filter { it in prefs.enabledNewsletterSections }
                        .ifEmpty { NewsletterSectionType.DEFAULT_ORDER }
                    _uiState.update {
                        it.copy(
                            serverName = data.serverName,
                            recentlyAdded = data.recentlyAdded,
                            activityDigest = data.activityDigest,
                            libraryStats = data.libraryStats,
                            continueWatching = data.continueWatching,
                            nextUp = data.nextUp,
                            curatedPicks = data.curatedPicks,
                            sectionOrder = resolvedOrder,
                            loadPhase = NewsletterLoadPhase.Ready,
                        )
                    }
                    markViewed()
                }
                .onFailure { e ->
                    _uiState.update {
                        it.copy(
                            loadPhase = NewsletterLoadPhase.Failed(
                                UserErrorMessages.resolve(e, "Failed to load newsletter"),
                            ),
                        )
                    }
                }
        }
    }

    private fun markViewed() {
        launch {
            // Clock.System epoch-millis read — the same value
            // System.currentTimeMillis() produced.
            notificationStore.setNewsletterLastViewed(Clock.System.now().toEpochMilliseconds())
        }
    }

    private fun performSend() {
        val action = _uiState.value.pendingSendAction ?: return
        _uiState.update {
            it.copy(pendingSendAction = null, isSending = true)
        }
        launch {
            val result = when (action) {
                NewsletterSendAction.SEND_NOW -> newsletterApiClient.sendNewsletter()
                NewsletterSendAction.SEND_TEST -> newsletterApiClient.sendTestNewsletter()
            }
            _uiState.update { it.copy(isSending = false) }
            // The settle arm emits the SAME message vocabulary the former
            // sendResult field carried (SendSuccess / TestSent / SendFailed),
            // onto the one-shot [_sendResults] channel — BUFFERED always
            // accepts, so the emission cannot fail or suspend. The failure
            // branch is part of the machine (a failed send must still tell
            // the user once), not a success-only arm.
            _sendResults.trySend(
                if (result.isSuccess) {
                    if (action == NewsletterSendAction.SEND_NOW) {
                        NewsletterMessage.SendSuccess(Res.string.newsletter_send_success)
                    } else {
                        NewsletterMessage.TestSent(Res.string.newsletter_test_sent)
                    }
                } else {
                    NewsletterMessage.SendFailed(Res.string.newsletter_send_failed)
                },
            )
        }
    }
}

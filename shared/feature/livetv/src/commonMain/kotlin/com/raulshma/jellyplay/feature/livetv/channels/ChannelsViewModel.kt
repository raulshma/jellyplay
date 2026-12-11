package com.raulshma.jellyplay.feature.livetv.channels

import androidx.compose.runtime.Immutable
import com.raulshma.jellyplay.core.network.api.LiveTvApiClient
import com.raulshma.jellyplay.core.data.playback.VideoMiniPlayerState
import com.raulshma.jellyplay.core.data.util.ImageUrlProvider
import com.raulshma.jellyplay.core.datastore.runtime.AppRuntimeStateStore
import com.raulshma.jellyplay.core.model.LiveTvChannel
import com.raulshma.jellyplay.core.ui.message.UiMessage
import com.raulshma.jellyplay.core.ui.viewmodel.JellyPlayViewModel
import com.raulshma.jellyplay.core.ui.viewmodel.loadInto
import com.raulshma.jellyplay.feature.livetv.components.LiveTvTabPhase
import com.raulshma.jellyplay.feature.livetv.components.asRefreshingOnContent
import com.raulshma.jellyplay.feature.livetv.components.payloadOrNull
import com.raulshma.jellyplay.feature.livetv.generated.resources.Res
import com.raulshma.jellyplay.feature.livetv.generated.resources.livetv_error_load_channels
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/**
 * The Channels tab's load state as ONE sealed phase ([LiveTvTabPhase]) — the
 * former `channels/isLoading/error` triple, whose idle default was an empty,
 * not-loading, error-free state; the phase default preserves exactly that
 * (Loaded over an empty list) until the init load's start arm runs.
 *
 * [headerError] is the orthogonal transient slot beside the phase: the
 * former `error` field fed the screen's header status dot
 * (`resolveHeaderStatus(hasError = error != null)`) OVER live content, so a
 * refresh failure over content — which settles [LiveTvTabPhase.Loaded] with
 * the stale list, exactly as the former ladder rendered the content rung —
 * still signals the header through this slot. Set on failure-over-content,
 * cleared on load start and on success; over an empty tab the failure is
 * the phase's [LiveTvTabPhase.Failed] arm instead and this slot stays null.
 */
@Immutable
data class ChannelsUiState(
    val phase: LiveTvTabPhase<List<LiveTvChannel>> = LiveTvTabPhase.Loaded(emptyList()),
    val headerError: UiMessage? = null,
)

class ChannelsViewModel(
    private val mediaRepository: LiveTvApiClient,
    private val imageUrlProvider: ImageUrlProvider,
    private val appRuntimeStateStore: AppRuntimeStateStore,
    videoMiniPlayerState: VideoMiniPlayerState,
) : JellyPlayViewModel() {

    private val _uiState = stateFlow(ChannelsUiState())
    val uiState: StateFlow<ChannelsUiState> = _uiState.flow

    private val _nowPlayingChannelId = MutableStateFlow<String?>(null)
    val nowPlayingChannelId: StateFlow<String?> = _nowPlayingChannelId.asStateFlow()

    val favoriteChannelIds: StateFlow<Set<String>> = appRuntimeStateStore.state
        .map { it.favoriteChannels }
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), emptySet())

    init {
        loadChannels()
        launch {
            videoMiniPlayerState.itemId.collect { itemId ->
                _nowPlayingChannelId.value = itemId
            }
        }
    }

    fun loadChannels() {
        launch {
            loadInto(
                // Start arm: a reload over live content is Refreshing (stale
                // stays visible, indicator raised); over an empty tab it is
                // Loading (the spinner rung). Routing a content reload to
                // Loading would blank the tab.
                start = {
                    _uiState.update { state ->
                        state.copy(
                            phase = state.phase.asRefreshingOnContent { it.isEmpty() },
                            // A new load attempt clears the transient header
                            // signal (the former error field's start-arm null
                            // write) — failure-over-content re-sets it below.
                            headerError = null,
                        )
                    }
                },
                fetch = { mediaRepository.getLiveTvChannels(limit = 100) },
                onSuccess = { channels ->
                    val favorites = appRuntimeStateStore.state.value.favoriteChannels
                    _uiState.update {
                        it.copy(
                            phase = LiveTvTabPhase.Loaded(favoritesFirst(channels, favorites)),
                            headerError = null,
                        )
                    }
                },
                onFailure = { e ->
                    // The former failure arm kept the list and set the error;
                    // over non-empty content the content rung won in the body
                    // but the error still lit the header dot — preserved via
                    // the orthogonal headerError slot (see ChannelsUiState).
                    // Over an empty tab it is the Failed arm (error rung).
                    _uiState.update { state ->
                        val stale = state.phase.payloadOrNull
                        if (!stale.isNullOrEmpty()) {
                            state.copy(
                                phase = LiveTvTabPhase.Loaded(stale),
                                headerError = UiMessage.of(e, Res.string.livetv_error_load_channels),
                            )
                        } else {
                            state.copy(
                                phase = LiveTvTabPhase.Failed(
                                    UiMessage.of(e, Res.string.livetv_error_load_channels),
                                ),
                                headerError = null,
                            )
                        }
                    }
                },
            )
        }
    }

    /**
     * The flip lives on the store ([AppRuntimeStateStore.toggleFavoriteChannel]
     * — the same command the live player's favorite toggle uses); this site
     * re-sorts the visible list favorites-first off the returned set.
     */
    fun toggleFavorite(channelId: String) {
        launch {
            val updated = appRuntimeStateStore.toggleFavoriteChannel(channelId)
            _uiState.update { state ->
                state.copy(
                    phase = when (val phase = state.phase) {
                        is LiveTvTabPhase.Loaded ->
                            LiveTvTabPhase.Loaded(favoritesFirst(phase.data, updated))
                        is LiveTvTabPhase.Refreshing ->
                            LiveTvTabPhase.Refreshing(favoritesFirst(phase.stale, updated))
                        is LiveTvTabPhase.Loading, is LiveTvTabPhase.Failed -> phase
                    },
                )
            }
        }
    }

    /**
     * Stable partition, not an O(n log n) sort: favorites lead in server
     * order, then the rest — identical output to the old (stable)
     * `sortedByDescending { it.id in favorites }`, O(n) instead.
     */
    private fun favoritesFirst(
        channels: List<LiveTvChannel>,
        favorites: Set<String>,
    ): List<LiveTvChannel> =
        if (favorites.isEmpty()) channels
        else channels.partition { it.id in favorites }.let { (fav, rest) -> fav + rest }

    fun setNowPlayingChannelId(channelId: String?) {
        _nowPlayingChannelId.value = channelId
    }

    fun getImageUrl(itemId: String, imageTag: String?): String =
        imageUrlProvider.getImageUrlOrNull(itemId, imageTag)
}

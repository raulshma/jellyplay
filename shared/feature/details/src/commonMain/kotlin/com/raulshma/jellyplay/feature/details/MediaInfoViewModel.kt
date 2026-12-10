package com.raulshma.jellyplay.feature.details

import androidx.compose.runtime.Immutable
import androidx.lifecycle.viewModelScope
import com.raulshma.jellyplay.core.concurrency.RefreshEpoch
import com.raulshma.jellyplay.core.data.error.UserErrorMessages
import com.raulshma.jellyplay.core.data.repository.DetailFeed
import com.raulshma.jellyplay.core.model.MediaDetail
import com.raulshma.jellyplay.core.ui.viewmodel.JellyPlayViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * UI state for the technical-info screen.
 *
 * A three-state sealed model avoids the nullable `detail!!` assertions the
 * former implementation used when it shared `DetailViewModel`.
 */
@Immutable
sealed interface MediaInfoUiState {
    data object Loading : MediaInfoUiState
    data class Success(val detail: MediaDetail) : MediaInfoUiState
    data class Error(val message: String) : MediaInfoUiState
}

/**
 * Dedicated ViewModel for the technical-info screen.
 *
 * Decoupled from [DetailViewModel] — injects only [DetailFeed] so the
 * technical-info screen no longer pulls in the detail screen's download /
 * Seerr / *arr orchestration graph.
 */
class MediaInfoViewModel constructor(
    private val detailFeed: DetailFeed,
) : JellyPlayViewModel() {

    private val _uiState = MutableStateFlow<MediaInfoUiState>(MediaInfoUiState.Loading)
    val uiState: StateFlow<MediaInfoUiState> = _uiState.asStateFlow()

    /**
     * The [load] poke's epoch ([RefreshEpoch]): every load bumps it
     * synchronously, so a slower earlier item's landing cannot overwrite
     * the showing item (the load is an untracked launch, so job
     * cancellation alone cannot stop its landing).
     */
    private val loadEpoch = RefreshEpoch()

    fun load(itemId: String) {
        val epoch = loadEpoch.bump()
        _uiState.value = MediaInfoUiState.Loading
        launch {
            detailFeed.getMediaDetail(itemId, force = false)
                .onSuccess { detail ->
                    if (loadEpoch.isCurrent(epoch)) {
                        _uiState.value = MediaInfoUiState.Success(detail)
                    }
                }
                .onFailure { err ->
                    if (loadEpoch.isCurrent(epoch)) {
                        _uiState.value = MediaInfoUiState.Error(UserErrorMessages.resolve(err, "Failed to load media info"))
                    }
                }
        }
    }
}

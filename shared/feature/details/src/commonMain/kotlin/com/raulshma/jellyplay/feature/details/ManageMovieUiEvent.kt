package com.raulshma.jellyplay.feature.details

import com.raulshma.jellyplay.core.model.arr.ArrMinimumAvailability

/**
 * Every user intent the "Manage Movie" screen can express (the
 * [ManageSeriesUiEvent] template). [ManageMovieViewModel.onEvent] is the
 * single entry point.
 */
sealed interface ManageMovieUiEvent {
    /** Loads the movie detail (tmdb id) then the Radarr resolution + profiles. */
    data class Load(val itemId: String) : ManageMovieUiEvent

    /** Re-resolves the movie from Radarr. */
    data object Refresh : ManageMovieUiEvent

    /** Toggles the monitored flag (optimistic, reverted on failure). */
    data class ToggleMonitored(val monitored: Boolean) : ManageMovieUiEvent

    /** Sets the quality profile (applied on success). */
    data class SetQualityProfile(val qualityProfileId: Int) : ManageMovieUiEvent

    /** Sets the minimum-availability gate (applied on success). */
    data class SetMinimumAvailability(val availability: ArrMinimumAvailability) : ManageMovieUiEvent

    /** Queues a `SearchMovie` for the tracked movie. */
    data object SearchMovie : ManageMovieUiEvent

    /** Queues `RefreshMovie` + `RescanMovie`. */
    data object RefreshAndScan : ManageMovieUiEvent

    /** Clears the error banner. */
    data object ClearError : ManageMovieUiEvent
}

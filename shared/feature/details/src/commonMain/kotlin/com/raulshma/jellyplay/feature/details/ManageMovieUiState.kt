package com.raulshma.jellyplay.feature.details

import androidx.compose.runtime.Immutable
import com.raulshma.jellyplay.core.model.arr.ArrMovieResolution
import com.raulshma.jellyplay.core.model.arr.ArrQualityProfileOption

/**
 * The "Manage Movie" screen's snapshot (Wave 2.3): the resolved Radarr movie
 * plus its instance's quality-profile vocabulary. Edits apply optimistically
 * in the VM (the Manage Series episode-toggle pattern); [busyAction] keys
 * the in-flight command spinner.
 */
@Immutable
data class ManageMovieUiState(
    val isLoading: Boolean = true,
    val error: String? = null,
    val movie: ArrMovieResolution? = null,
    val qualityProfiles: List<ArrQualityProfileOption> = emptyList(),
    /** Which command is in flight (search / refresh+scan / a field update), for spinners. */
    val busyAction: MovieAction? = null,
)

/** Which Manage-Movie command is in flight, so only its button shows a spinner. */
@Immutable
enum class MovieAction {
    SEARCH,
    REFRESH_AND_SCAN,
    UPDATE,
}

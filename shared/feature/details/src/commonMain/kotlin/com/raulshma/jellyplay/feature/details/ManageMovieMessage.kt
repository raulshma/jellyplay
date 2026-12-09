package com.raulshma.jellyplay.feature.details

import androidx.compose.runtime.Immutable

/**
 * One-shot feedback from [ManageMovieViewModel] (the [ManageSeriesMessage]
 * twin): resolved text the screen shows in its snackbar exactly once.
 */
@Immutable
sealed interface ManageMovieMessage {
    data class Text(val text: String) : ManageMovieMessage
}

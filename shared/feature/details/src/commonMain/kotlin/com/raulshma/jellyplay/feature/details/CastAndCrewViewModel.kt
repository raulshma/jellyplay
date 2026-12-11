package com.raulshma.jellyplay.feature.details

import com.raulshma.jellyplay.core.concurrency.RefreshEpoch
import com.raulshma.jellyplay.core.data.error.UserErrorMessages
import com.raulshma.jellyplay.core.data.repository.DetailFeed
import com.raulshma.jellyplay.core.data.util.ArtworkUrls
import com.raulshma.jellyplay.core.data.util.ImageUrlProvider
import com.raulshma.jellyplay.core.datastore.settings.PreferenceProjections
import com.raulshma.jellyplay.core.model.DetailPreferences
import com.raulshma.jellyplay.core.model.PersonInfo
import com.raulshma.jellyplay.core.ui.viewmodel.JellyPlayViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Loads + partitions the full cast & crew for an item. Reuses the same cached
 * `getMediaDetail` path the detail screen warms (so opening Cast & Crew from a
 * loaded detail screen is usually a cache hit) and splits the flat `people`
 * list via [partitionCastAndCrew]. Mirrors [PersonDetailViewModel]. Injects
 * only [DetailFeed] — the detail read is this screen's whole repository need
 * (plus the projected preferences the grid-density row reads).
 */
class CastAndCrewViewModel constructor(
    private val detailFeed: DetailFeed,
    private val imageUrlProvider: ImageUrlProvider,
    private val artworkUrls: ArtworkUrls,
    projections: PreferenceProjections,
) : JellyPlayViewModel() {

    private val _uiState = MutableStateFlow<CastAndCrewUiState>(CastAndCrewUiState.Loading)
    val uiState: StateFlow<CastAndCrewUiState> = _uiState.asStateFlow()

    /** The projected detail preferences (the Cast & Crew grid-density read). */
    val preferences: StateFlow<DetailPreferences> = projections.detailPreferences

    /**
     * The [load] poke's epoch ([RefreshEpoch]): every load bumps it
     * synchronously, so a slower earlier item's landing cannot overwrite
     * the showing item (the load is an untracked launch, so job
     * cancellation alone cannot stop its landing).
     */
    private val loadEpoch = RefreshEpoch()

    fun load(itemId: String) {
        val epoch = loadEpoch.bump()
        _uiState.value = CastAndCrewUiState.Loading
        launch {
            // No feature-level retry: the repository path already retries
            // (and coordinates retry with address failover) in the engine.
            val result = detailFeed.getMediaDetail(itemId, force = false)
            if (loadEpoch.isCurrent(epoch)) {
                _uiState.value = result.fold(
                    onSuccess = { detail ->
                        val partition = partitionCastAndCrew(detail.people)
                        CastAndCrewUiState.Success(
                            title = detail.item.name,
                            cast = partition.cast,
                            crew = partition.crew,
                        )
                    },
                    onFailure = { CastAndCrewUiState.Error(UserErrorMessages.resolve(it, "Failed to load")) },
                )
            }
        }
    }

    fun getImageUrl(personId: String): String = imageUrlProvider.getImageUrl(personId)

    fun personPortrait(person: PersonInfo): String = artworkUrls.personPortrait(person)
}

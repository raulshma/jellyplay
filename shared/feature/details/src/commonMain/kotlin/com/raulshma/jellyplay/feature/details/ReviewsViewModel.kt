package com.raulshma.jellyplay.feature.details

import com.raulshma.jellyplay.core.data.error.UserErrorMessages
import com.raulshma.jellyplay.core.data.repository.DetailFeed
import com.raulshma.jellyplay.core.data.repository.SeerrRepository
import com.raulshma.jellyplay.core.data.repository.SocialRepository
import com.raulshma.jellyplay.core.model.MediaType
import com.raulshma.jellyplay.core.model.householdAverageOf
import com.raulshma.jellyplay.core.model.seerr.TmdbReview
import com.raulshma.jellyplay.core.ui.viewmodel.JellyPlayViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Loads the full TMDB review list for the Reviews screen. Follows the
 * [CastAndCrewViewModel] shape — the item resolution rides the same cached
 * `getMediaDetail` path the detail screen warms (usually a cache hit when
 * arriving from a loaded detail screen) — and the reviews themselves ride the
 * SAME seam the detail screen's `loadSeerrData` reviews leg uses
 * ([SeerrRepository.getTmdbReviews], TMDB-direct and detail-cache-backed), so
 * returning here after the detail screen already loaded is a cache hit, not a
 * refetch. Unlike the detail screen's take-limited leg, the full list lands —
 * that is the screen's whole point. Injects only [DetailFeed] — the detail
 * read is this screen's whole repository need.
 */
class ReviewsViewModel constructor(
    private val detailFeed: DetailFeed,
    private val seerrRepository: SeerrRepository,
    /** Household reviews seam (Wave 3.4); null in unwired test graphs parks the section hidden. */
    private val socialRepository: SocialRepository? = null,
    /** AniList reviews + translation seam (Wave 4.3); null in unwired test graphs. */
    private val reviewsExtraRoutes: com.raulshma.jellyplay.core.network.api.JellyPlayReviewsRoutes? = null,
    /** Preference projections — the explicit app-language read behind the translate toggle. */
    private val projections: com.raulshma.jellyplay.core.datastore.settings.PreferenceProjections? = null,
) : JellyPlayViewModel() {

    /**
     * The translation target language code, or null when no toggle should
     * render: an explicit non-English app language only (system-default
     * locales have no commonMain read, and English needs no translation).
     */
    fun translationTarget(): String? {
        val code = projections?.languagePreferences?.value?.appLanguage?.takeIf { it.isNotBlank() }
            ?: return null
        return code.takeIf { it != "en" }
    }

    private val _uiState = MutableStateFlow<ReviewsUiState>(ReviewsUiState.Loading)
    val uiState: StateFlow<ReviewsUiState> = _uiState.asStateFlow()

    private var loadedItemId: String? = null

    fun load(itemId: String) {
        loadedItemId = itemId
        _uiState.value = ReviewsUiState.Loading
        launch {
            // No feature-level retry: the repository paths already retry
            // (and coordinate retry with address failover) in the engine.
            val detail = detailFeed.getMediaDetail(itemId, force = false)
            val resolved = detail.fold(
                onSuccess = { loaded ->
                    val mediaType = loaded.item.mediaType
                    val tmdbId = resolveTmdbId(loaded)
                    if (mediaType != MediaType.MOVIE && mediaType != MediaType.SERIES) {
                        emptyList()
                    } else if (tmdbId == null) {
                        emptyList()
                    } else {
                        // The detail screen tolerates a failed reviews leg
                        // with an empty row (the TmdbCompanion reviews-leg
                        // contract) — so does this screen.
                        seerrRepository.getTmdbReviews(tmdbId, mediaType).getOrElse { emptyList() }
                    }
                },
                onFailure = { null },
            )
            // Household reviews ride beside the TMDB list (ahead of it on
            // screen); a gated-off/absent feature leaves the section hidden.
            val household = socialRepository?.getReviews(itemId)
            // AniList leg (Wave 4.3): keyed on the anilist provider id;
            // absent/unwired/plugin-less leaves the section hidden.
            val anilistId = detail.getOrNull()?.providerIds?.get("anilist")?.toIntOrNull()
            val anilist = if (anilistId != null && reviewsExtraRoutes != null) {
                reviewsExtraRoutes.getAniListReviews(anilistId).getOrNull()
            } else {
                null
            }
            _uiState.value = when {
                resolved == null ->
                    ReviewsUiState.Error(UserErrorMessages.resolve(detail.exceptionOrNull(), "Failed to load"))
                else -> ReviewsUiState.Success(
                    title = detail.getOrNull()?.item?.name.orEmpty(),
                    reviews = resolved,
                    household = household,
                    anilist = anilist?.takeIf { it.reviews.isNotEmpty() },
                )
            }
        }
    }

    /** Upserts the caller's household review, then folds the server row into state. */
    fun saveHouseholdReview(rating: Double?, body: String) {
        val itemId = loadedItemId ?: return
        val repo = socialRepository ?: return
        launch {
            val saved = repo.upsertReview(itemId, rating, body) ?: return@launch
            _uiState.update { state ->
                if (state !is ReviewsUiState.Success) return@update state
                val household = state.household ?: return@update state
                val reviews = household.reviews.filterNot { it.mine } + saved
                state.copy(
                    household = household.copy(
                        reviews = reviews,
                        householdAverage = householdAverageOf(reviews),
                    ),
                )
            }
        }
    }

    /**
     * Toggles one review card's translation (Wave 4.3): showing the
     * original again just drops the cached body; translating rides the
     * plugin's LibreTranslate proxy (failure keeps the original).
     */
    fun toggleTranslation(key: String, originalText: String, target: String) {
        val current = _uiState.value as? ReviewsUiState.Success ?: return
        if (key in current.translatedBodies) {
            _uiState.update { state ->
                if (state !is ReviewsUiState.Success) return@update state
                state.copy(translatedBodies = state.translatedBodies - key)
            }
            return
        }
        val routes = reviewsExtraRoutes ?: return
        launch {
            val translated = routes.translateReview(originalText, target).getOrNull() ?: return@launch
            _uiState.update { state ->
                if (state !is ReviewsUiState.Success) return@update state
                state.copy(translatedBodies = state.translatedBodies + (key to translated))
            }
        }
    }

    /** Deletes the caller's household review. */
    fun deleteHouseholdReview(id: String) {
        val repo = socialRepository ?: return
        launch {
            if (!repo.deleteReview(id)) return@launch
            _uiState.update { state ->
                if (state !is ReviewsUiState.Success) return@update state
                val household = state.household ?: return@update state
                val reviews = household.reviews.filterNot { it.id == id }
                state.copy(
                    household = household.copy(
                        reviews = reviews,
                        householdAverage = householdAverageOf(reviews),
                    ),
                )
            }
        }
    }
}

package com.raulshma.jellyplay.feature.details

import androidx.compose.runtime.Immutable
import com.raulshma.jellyplay.core.model.ElsewhereAvailability
import com.raulshma.jellyplay.core.model.MediaItem
import com.raulshma.jellyplay.core.model.TmdbReleaseDates
import com.raulshma.jellyplay.core.model.seerr.SeerrRelatedVideo
import com.raulshma.jellyplay.core.model.seerr.SeerrSearchItem
import com.raulshma.jellyplay.core.model.seerr.TmdbReview

/**
 * One immutable late-content value inside [DetailUiState] — every enrichment
 * leaf written after the core detail has rendered. Only the body and the
 * backdrop host read it, so enrichment landings never recompose the screen
 * root.
 *
 * Raw [relatedVideos] and the ordered [trailers] merge live side by side:
 * writers change both atomically through [withRelatedVideos] and
 * [withLocalTrailers], so local-first and remote-first arrivals each preserve
 * the other source under the `preferLocalTrailers` pref.
 */
@Immutable
data class DetailLateEnrichments(
    val pluginRatings: List<com.raulshma.jellyplay.core.model.JellyPlayPluginRating> = emptyList(),
    /** DoesTheDogDie warnings for this title; null = section absent. */
    val contentWarnings: com.raulshma.jellyplay.core.model.DtddWarnings? = null,
    /** The user's tracked DTDD trigger names for the green not-reported chips. */
    val dtddTrackedTriggers: List<String> = emptyList(),
    /** Wikidata detailed awards for this title; empty = section absent. */
    val wikidataAwards: List<com.raulshma.jellyplay.core.model.WikidataAward> = emptyList(),
    /** Chart ribbons for this title; null = no ribbons. */
    val awardRibbons: com.raulshma.jellyplay.core.model.AwardRibbons? = null,
    val externalRatings: DetailExternalRatings = DetailExternalRatings(),
    val externalRatingsSuppressedByPlugin: Boolean = false,
    val relatedItems: List<MediaItem> = emptyList(),
    val localRelatedItems: List<MediaItem> = emptyList(),
    val pluginSimilarItems: List<MediaItem> = emptyList(),
    val pluginSimilarSuppressesStock: Boolean = false,
    val specialFeatures: List<MediaItem> = emptyList(),
    val collectionItems: List<MediaItem> = emptyList(),
    val franchiseCollections: List<DetailUiState.FranchiseCollection> = emptyList(),
    val upcomingEpisodes: List<MediaItem> = emptyList(),
    /** Raw remote TMDB/Seerr videos, kept as the re-merge input for trailers. */
    val relatedVideos: List<SeerrRelatedVideo> = emptyList(),
    /**
     * The merged trailer list — server-hosted local trailers wrapped as
     * [DetailUiState.TrailerEntry.Local] plus [relatedVideos] as
     * [DetailUiState.TrailerEntry.Remote], ordered by `preferLocalTrailers`.
     */
    val trailers: List<DetailUiState.TrailerEntry> = emptyList(),
    val themeVideoStreamUrl: String? = null,
    val tmdbReviews: List<TmdbReview> = emptyList(),
    val seerrRecommendations: List<SeerrSearchItem> = emptyList(),
    val seerrSimilar: List<SeerrSearchItem> = emptyList(),
    /** First Seerr companion-leg failure message of the load; null = none. */
    val seerrSectionError: String? = null,
    val animeMarkers: Map<Int, AnimeBadgeKind> = emptyMap(),
    val seasonRatings: Map<String, Map<Int, com.raulshma.jellyplay.core.model.JellyPlayEpisodeScore>> = emptyMap(),
    val hasIntroSegment: Boolean = false,
    val hasCreditSegment: Boolean = false,
    val releaseDates: TmdbReleaseDates? = null,
    val elsewhere: ElsewhereAvailability? = null,
    val smartPlayTarget: DetailUiState.SmartPlayTarget? = null,
    val book: DetailUiState.BookDetailState? = null,
)

/**
 * Replaces the raw remote videos and re-orders the merged trailer list
 * against the local entries already present, preserving the other source.
 */
internal fun DetailLateEnrichments.withRelatedVideos(
    remoteVideos: List<SeerrRelatedVideo>,
    preferLocalTrailers: Boolean,
): DetailLateEnrichments = copy(
    relatedVideos = remoteVideos,
    trailers = mergeTrailerEntries(
        localTrailers = trailers.localTrailerItems(),
        remoteVideos = remoteVideos,
        preferLocalTrailers = preferLocalTrailers,
    ),
)

/**
 * Replaces the local trailers and re-orders the merged trailer list against
 * the raw remote videos already present, preserving the other source.
 */
internal fun DetailLateEnrichments.withLocalTrailers(
    localTrailers: List<MediaItem>,
    preferLocalTrailers: Boolean,
): DetailLateEnrichments = copy(
    trailers = mergeTrailerEntries(
        localTrailers = localTrailers,
        remoteVideos = relatedVideos,
        preferLocalTrailers = preferLocalTrailers,
    ),
)

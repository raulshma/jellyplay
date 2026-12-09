package com.raulshma.jellyplay.core.model.seerr

import androidx.compose.runtime.Immutable
import com.raulshma.jellyplay.core.model.wallNowMillis
import kotlinx.serialization.Serializable

/**
 * One TMDB-sourced search/discover row (the read-model of the wire result
 * item — the wire envelope and the TMDB-only fields live on core/network's
 * internal `SeerrWireDtos`, decoded and mapped at the client seam).
 *
 * Recorded exemption: `mediaType` is the wire's own discriminator string
 * ("movie"/"tv") kept verbatim because every routing consumer branches on
 * it and the endpoint backfill stamps it (SeerrRepositoryImpl).
 */
@Immutable
@Serializable
data class SeerrSearchItem(
    val id: Int,
    val mediaType: String = "",
    val title: String? = null,
    val name: String? = null,
    val overview: String? = null,
    val posterPath: String? = null,
    val backdropPath: String? = null,
    val voteAverage: Float? = null,
    val voteCount: Int? = null,
    /**
     * TMDB genre ids (Wave 2.2): the wire always carried them and the seam
     * dropped them; the discover hub's client-side without-genres filter
     * reads them (Seerr/TMDB discover cannot express "without genre", so —
     * like the reference — the exclusion is checked on loaded titles).
     */
    val genreIds: List<Int> = emptyList(),
    val popularity: Float? = null,
    val originalLanguage: String? = null,
    val originalTitle: String? = null,
    val originalName: String? = null,
    val releaseDate: String? = null,
    val firstAirDate: String? = null,
    val adult: Boolean = false,
    val mediaInfo: SeerrMediaInfo? = null,
) {
    val displayName: String get() = title ?: name ?: ""
    val year: Int?
        get() = try {
            (releaseDate ?: firstAirDate)?.take(4)?.toInt()
        } catch (_: Exception) { null }

    val posterUrl: String? by lazy { buildPosterUrl(posterPath) }
    val backdropUrl: String? by lazy { buildBackdropUrl(backdropPath) }
}

@Immutable
@Serializable
data class SeerrMediaInfo(
    val id: Int = 0,
    val tmdbId: Int = 0,
    val tvdbId: Int? = null,
    /** The availability status, interpreted at the client seam ([SeerrMediaStatus]; unmapped ints fold to UNKNOWN). */
    val status: SeerrMediaStatus = SeerrMediaStatus.UNKNOWN,
    val requests: List<SeerrMediaRequest> = emptyList(),
    val createdAt: String? = null,
    val updatedAt: String? = null,
)

@Immutable
@Serializable
data class SeerrMediaRequest(
    val id: Int = 0,
    /** The request lifecycle state, interpreted at the client seam ([SeerrRequestStatus]; unmapped ints fold to PENDING). */
    val status: SeerrRequestStatus = SeerrRequestStatus.PENDING,
    val media: SeerrMediaInfo? = null,
    val createdAt: String? = null,
    val updatedAt: String? = null,
    val requestedBy: SeerrUser? = null,
    val modifiedBy: SeerrUser? = null,
    val is4k: Boolean = false,
    val serverId: Int? = null,
    val profileId: Int? = null,
    val rootFolder: String? = null,
)

@Immutable
@Serializable
data class SeerrUser(
    val id: Int = 0,
    val email: String = "",
    val username: String? = null,
    val avatar: String? = null,
    val permissions: Long = 0,
)

@Immutable
@Serializable
data class SeerrMovieDetails(
    val id: Int = 0,
    val imdbId: String? = null,
    val adult: Boolean = false,
    val backdropPath: String? = null,
    val posterPath: String? = null,
    val budget: Long? = null,
    val genres: List<SeerrGenre> = emptyList(),
    val homepage: String? = null,
    val originalLanguage: String? = null,
    val originalTitle: String? = null,
    val overview: String? = null,
    val popularity: Float? = null,
    val productionCompanies: List<SeerrProductionCompany> = emptyList(),
    val productionCountries: List<SeerrProductionCountry> = emptyList(),
    val releaseDate: String? = null,
    val digitalReleaseDate: String? = null,
    val revenue: Long? = null,
    val runtime: Int? = null,
    val spokenLanguages: List<SeerrSpokenLanguage> = emptyList(),
    val status: String? = null,
    val tagline: String? = null,
    val title: String = "",
    val video: Boolean = false,
    val voteAverage: Float? = null,
    val voteCount: Int? = null,
    val credits: SeerrCredits? = null,
    val collection: SeerrCollection? = null,
    val externalIds: SeerrExternalIds? = null,
    val mediaInfo: SeerrMediaInfo? = null,
    val relatedVideos: List<SeerrRelatedVideo> = emptyList(),
    val ratings: SeerrRatings? = null,
    val keywords: List<SeerrKeyword> = emptyList(),
    val watchProviders: List<SeerrWatchProviderRegion> = emptyList(),
    /** The release-date regions (the wire's `releases.results` envelope folded). */
    val releases: List<SeerrReleaseDateRegion> = emptyList(),
) {
    val posterUrl: String? by lazy { buildPosterUrl(posterPath) }
    val backdropUrl: String? by lazy { buildBackdropUrl(backdropPath) }
}

@Immutable
@Serializable
data class SeerrTvDetails(
    val id: Int = 0,
    val backdropPath: String? = null,
    val posterPath: String? = null,
    val createdBy: List<SeerrCreator> = emptyList(),
    val episodeRunTime: List<Int> = emptyList(),
    val firstAirDate: String? = null,
    val genres: List<SeerrGenre> = emptyList(),
    val homepage: String? = null,
    val inProduction: Boolean = false,
    val languages: List<String> = emptyList(),
    val lastAirDate: String? = null,
    val name: String = "",
    val numberOfEpisodes: Int = 0,
    val numberOfSeasons: Int = 0,
    val originCountry: List<String> = emptyList(),
    val originalLanguage: String? = null,
    val originalName: String? = null,
    val overview: String? = null,
    val popularity: Float? = null,
    val productionCompanies: List<SeerrProductionCompany> = emptyList(),
    val seasons: List<SeerrSeason> = emptyList(),
    val status: String? = null,
    val tagline: String? = null,
    val voteAverage: Float? = null,
    val voteCount: Int? = null,
    val credits: SeerrCredits? = null,
    val aggregateCredits: SeerrAggregateCredits? = null,
    val externalIds: SeerrExternalIds? = null,
    val mediaInfo: SeerrMediaInfo? = null,
    val networks: List<SeerrProductionCompany> = emptyList(),
    val ratings: SeerrRatings? = null,
    val keywords: List<SeerrKeyword> = emptyList(),
    val relatedVideos: List<SeerrRelatedVideo> = emptyList(),
    val watchProviders: List<SeerrWatchProviderRegion> = emptyList(),
    /** The content ratings (the wire's `contentRatings.results` envelope folded). */
    val contentRatings: List<SeerrContentRating> = emptyList(),
    /**
     * Air date of the next episode to air (TMDB's `nextEpisodeToAir.airDate`),
     * null once the series has no announced episode. The Coming Soon split
     * reads it; Sonarr's own `nextAiring` overrides it where an instance tracks
     * the series.
     */
    val nextAirDate: String? = null,
) {
    val posterUrl: String? by lazy { buildPosterUrl(posterPath) }
    val backdropUrl: String? by lazy { buildBackdropUrl(backdropPath) }

    /**
     * TMDB keyword 210024 ("anime") — the same signal Overseerr/Jellyseerr use
     * to switch request defaults to the per-server anime profile/directory/tags.
     */
    val isAnime: Boolean get() = keywords.any { it.id == SEERR_ANIME_KEYWORD_ID }
}

/** TMDB keyword id Jellyseerr treats as the anime marker. */
const val SEERR_ANIME_KEYWORD_ID = 210024

@Immutable
@Serializable
data class SeerrContentRating(
    val iso31661: String = "",
    val rating: String = "",
)

@Immutable
@Serializable
data class SeerrReleaseDateRegion(
    val iso31661: String = "",
    val releaseDates: List<SeerrReleaseDate> = emptyList(),
)

@Immutable
@Serializable
data class SeerrReleaseDate(
    val certification: String = "",
    val releaseDate: String = "",
    /** The TMDB release-date kind, interpreted at the client seam ([SeerrReleaseDateType]; unmapped ints fold to UNKNOWN). */
    val type: SeerrReleaseDateType = SeerrReleaseDateType.UNKNOWN,
    val note: String? = null,
)

/**
 * The TMDB release-date `type` vocabulary (1 = premiere, 2 = theatrical
 * limited, 3 = theatrical, 4 = digital, 5 = physical, 6 = TV), interpreted at
 * the client seam from the raw wire int; unmapped ints fold to [UNKNOWN].
 */
@Immutable
@Serializable
enum class SeerrReleaseDateType(val value: Int) {
    UNKNOWN(0),
    PREMIERE(1),
    THEATRICAL_LIMITED(2),
    THEATRICAL(3),
    DIGITAL(4),
    PHYSICAL(5),
    TV(6);

    companion object {
        fun fromValue(value: Int): SeerrReleaseDateType =
            entries.find { it.value == value } ?: UNKNOWN
    }
}

@Immutable
@Serializable
data class SeerrKeyword(
    val id: Int = 0,
    val name: String = "",
)

@Immutable
@Serializable
data class SeerrWatchProviderRegion(
    val iso31661: String = "",
    val link: String? = null,
    /** The wire's `flatrate` column — the streaming-availability list. */
    val streaming: List<SeerrWatchProvider> = emptyList(),
    val buy: List<SeerrWatchProvider> = emptyList(),
    val rent: List<SeerrWatchProvider> = emptyList(),
)

@Immutable
@Serializable
data class SeerrWatchProvider(
    val displayPriority: Int = 0,
    val logoPath: String? = null,
    val id: Int = 0,
    val name: String = "",
)

@Immutable
@Serializable
data class SeerrAggregateCredits(
    val cast: List<SeerrAggregateCast> = emptyList(),
    val crew: List<SeerrAggregateCrew> = emptyList(),
)

@Immutable
@Serializable
data class SeerrAggregateCast(
    val id: Int = 0,
    val name: String = "",
    val originalName: String? = null,
    val profilePath: String? = null,
    val roles: List<SeerrRole> = emptyList(),
    val totalEpisodeCount: Int = 0,
    val order: Int = 0,
) {
    val profileUrl: String? by lazy { buildProfileUrl(profilePath) }
}

@Immutable
@Serializable
data class SeerrAggregateCrew(
    val id: Int = 0,
    val name: String = "",
    val originalName: String? = null,
    val profilePath: String? = null,
    val jobs: List<SeerrJob> = emptyList(),
    val totalEpisodeCount: Int = 0,
    val department: String? = null,
) {
    val profileUrl: String? by lazy { buildProfileUrl(profilePath) }
}

@Immutable
@Serializable
data class SeerrRole(
    val creditId: String = "",
    val character: String = "",
    val episodeCount: Int = 0,
)

@Immutable
@Serializable
data class SeerrJob(
    val creditId: String = "",
    val job: String = "",
    val episodeCount: Int = 0,
)

@Immutable
@Serializable
data class SeerrProductionCountry(
    val iso31661: String = "",
    val name: String = "",
)

@Immutable
@Serializable
data class SeerrRatings(
    val imdb: SeerrImdbRating? = null,
    val rt: SeerrRtRating? = null,
    val tmdb: SeerrTmdbRating? = null,
)

@Immutable
@Serializable
data class SeerrTmdbRating(
    val title: String? = null,
    val year: Int? = null,
    val rating: Float? = null,
    val url: String? = null,
)

@Immutable
@Serializable
data class SeerrImdbRating(
    val title: String? = null,
    val year: Int? = null,
    val rating: Float? = null,
    val url: String? = null,
    val criticsScore: Float? = null,
    val criticsScoreCount: Int? = null,
)

@Immutable
@Serializable
data class SeerrRtRating(
    val title: String? = null,
    val criticsRating: String? = null,
    val criticsScore: Int? = null,
    val audienceRating: String? = null,
    val audienceScore: Int? = null,
    val url: String? = null,
)

@Immutable
@Serializable
data class SeerrGenre(
    val id: Int = 0,
    val name: String = "",
)

@Immutable
@Serializable
data class SeerrProductionCompany(
    val id: Int = 0,
    val name: String = "",
    val logoPath: String? = null,
    val originCountry: String? = null,
)

@Immutable
@Serializable
data class SeerrSpokenLanguage(
    val englishName: String? = null,
    val iso6391: String = "",
    val name: String = "",
)

@Immutable
@Serializable
data class SeerrCredits(
    val cast: List<SeerrCast> = emptyList(),
    val crew: List<SeerrCrew> = emptyList(),
)

@Immutable
@Serializable
data class SeerrCast(
    val id: Int = 0,
    val castId: Int = 0,
    val character: String? = null,
    val creditId: String? = null,
    val gender: Int = 0,
    val name: String = "",
    val order: Int = 0,
    val profilePath: String? = null,
) {
    val profileUrl: String? by lazy { buildProfileUrl(profilePath) }
}

@Immutable
@Serializable
data class SeerrCrew(
    val id: Int = 0,
    val creditId: String? = null,
    val gender: Int = 0,
    val name: String = "",
    val job: String? = null,
    val department: String? = null,
    val profilePath: String? = null,
) {
    val profileUrl: String? by lazy { buildProfileUrl(profilePath) }
}

@Immutable
@Serializable
data class SeerrCollection(
    val id: Int = 0,
    val name: String = "",
    val posterPath: String? = null,
    val backdropPath: String? = null,
)

@Immutable
@Serializable
data class SeerrExternalIds(
    val facebookId: String? = null,
    val imdbId: String? = null,
    val instagramId: String? = null,
    val tvdbId: Int? = null,
    val twitterId: String? = null,
)

@Immutable
@Serializable
data class SeerrSeason(
    val id: Int = 0,
    val airDate: String? = null,
    val episodeCount: Int = 0,
    val name: String = "",
    val overview: String? = null,
    val posterPath: String? = null,
    val seasonNumber: Int = 0,
) {
    val posterUrl: String? by lazy { buildPosterUrl(posterPath) }
}

@Immutable
@Serializable
data class SeerrSeasonDetail(
    val id: Int = 0,
    val airDate: String? = null,
    val name: String = "",
    val overview: String? = null,
    val posterPath: String? = null,
    val seasonNumber: Int = 0,
    val episodes: List<SeerrEpisode> = emptyList(),
)

@Immutable
@Serializable
data class SeerrEpisode(
    val id: Int = 0,
    val name: String = "",
    val overview: String? = null,
    val episodeNumber: Int = 0,
    val seasonNumber: Int = 0,
    val airDate: String? = null,
    val stillPath: String? = null,
    val runtime: Int? = null,
    val voteAverage: Float? = null,
    val voteCount: Int = 0,
    val crew: List<SeerrEpisodeCrew> = emptyList(),
    val guestStars: List<SeerrEpisodeGuestStar> = emptyList(),
) {
    val stillUrl: String? get() = buildStillUrl(stillPath)
}

@Immutable
@Serializable
data class SeerrEpisodeCrew(
    val id: Int = 0,
    val name: String = "",
    val job: String? = null,
    val department: String? = null,
    val profilePath: String? = null,
)

@Immutable
@Serializable
data class SeerrEpisodeGuestStar(
    val id: Int = 0,
    val name: String = "",
    val character: String? = null,
    val profilePath: String? = null,
)

@Immutable
@Serializable
data class SeerrCreator(
    val id: Int = 0,
    val name: String = "",
    val gender: Int = 0,
    val profilePath: String? = null,
)

@Immutable
@Serializable
data class SeerrRelatedVideo(
    val url: String? = null,
    val key: String? = null,
    val name: String? = null,
    val size: Int = 0,
    val type: String? = null,
    val site: String? = null,
)

@Immutable
@Serializable
data class SeerrStatusResponse(
    val version: String = "",
    val commitTag: String? = null,
    val updateAvailable: Boolean = false,
    val commitsBehind: Int = 0,
    val restartRequired: Boolean = false,
)

@Immutable
@Serializable
data class SeerrRadarrSettings(
    val id: Int,
    val name: String,
    val hostname: String,
    val port: Int,
    val apiKey: String,
    val useSsl: Boolean = false,
    val baseUrl: String? = null,
    val activeProfileId: Int? = null,
    val activeDirectory: String? = null,
    val is4k: Boolean = false,
    val isDefault: Boolean = false,
    val externalUrl: String? = null,
) {
    fun getFullUrl(): String = arrBaseUrl(externalUrl, useSsl, hostname, port, baseUrl) ?: ""
}

@Immutable
@Serializable
data class SeerrSonarrSettings(
    val id: Int,
    val name: String,
    val hostname: String,
    val port: Int,
    val apiKey: String,
    val useSsl: Boolean = false,
    val baseUrl: String? = null,
    val activeProfileId: Int? = null,
    val activeDirectory: String? = null,
    val is4k: Boolean = false,
    val isDefault: Boolean = false,
    val externalUrl: String? = null,
) {
    fun getFullUrl(): String = arrBaseUrl(externalUrl, useSsl, hostname, port, baseUrl) ?: ""
}

/**
 * The one home for the Radarr/Sonarr base-URL grammar shared by
 * [SeerrRadarrSettings.getFullUrl] and [SeerrSonarrSettings.getFullUrl] (and
 * usable for the `*ServiceDetail` types, which carry the same fields but no
 * `getFullUrl`):
 *
 * 1. A non-blank [externalUrl] wins verbatim (checked first, so even a blank
 *    [hostname] cannot stop it), trailing slashes trimmed.
 * 2. Otherwise the URL is assembled as `http(s)://hostname:port/baseUrl` —
 *    null when [hostname] is null/blank (callers that need a non-null String
 *    fall back to `""`), protocol per [useSsl], [baseUrl] trimmed of
 *    surrounding slashes into a single leading path segment (absent when
 *    empty), and [port] rendered verbatim — including the unset 0, so
 *    `http://host:0` is a real outcome of this grammar (null [port] behaves
 *    as that same unset 0).
 */
fun arrBaseUrl(
    externalUrl: String?,
    useSsl: Boolean,
    hostname: String?,
    port: Int?,
    baseUrl: String?,
): String? {
    if (!externalUrl.isNullOrBlank()) return externalUrl.trimEnd('/')
    if (hostname.isNullOrBlank()) return null
    val protocol = if (useSsl) "https" else "http"
    val base = baseUrl?.trim('/')?.let { if (it.isNotEmpty()) "/$it" else "" } ?: ""
    return "$protocol://$hostname:${port ?: 0}$base"
}

@Immutable
@Serializable
data class SeerrRequestPayload(
    val mediaType: String,
    val mediaId: Int,
    val tvdbId: Int? = null,
    val seasons: List<Int>? = null,
    val is4k: Boolean = false,
    val serverId: Int? = null,
    val profileId: Int? = null,
    val rootFolder: String? = null,
    val tags: List<Int>? = null,
)

@Immutable
@Serializable
data class SeerrServiceProfile(
    val id: Int = 0,
    val name: String = "",
)

@Immutable
@Serializable
data class SeerrServiceRootFolder(
    val id: Int = 0,
    val path: String = "",
    val freeSpace: Long? = null,
    val totalSpace: Long? = null,
)

@Immutable
@Serializable
data class SeerrServiceTag(
    val id: Int = 0,
    val label: String = "",
)

/**
 * The sealed parent of the two `/service/{radarr,sonarr}/{id}` detail
 * payloads: the fields mirror exactly (the endpoints differ only in path),
 * with [SeerrSonarrServiceDetail] the sole divergence — its extra
 * `languageProfiles` (a Sonarr-only concept). Lets the kind-paired
 * Radarr/Sonarr repository + client members fold into one
 * kind-parameterized member returning `Result<SeerrServiceDetail>`.
 *
 * Not `@Serializable` itself: each implementation keeps its own serializer
 * (the wire shape is decoded per concrete endpoint, never polymorphically).
 */
sealed interface SeerrServiceDetail

@Immutable
@Serializable
data class SeerrRadarrServiceDetail(
    val id: Int = 0,
    val name: String = "",
    val hostname: String = "",
    val port: Int = 0,
    val apiKey: String = "",
    val useSsl: Boolean = false,
    val baseUrl: String? = null,
    val activeProfileId: Int? = null,
    val activeDirectory: String? = null,
    val is4k: Boolean = false,
    val isDefault: Boolean = false,
    val externalUrl: String? = null,
    val profiles: List<SeerrServiceProfile> = emptyList(),
    val rootFolders: List<SeerrServiceRootFolder> = emptyList(),
    val tags: List<SeerrServiceTag> = emptyList(),
    /** Nested server object from /service/ endpoint with default settings. */
    val server: SeerrServiceServerDefaults? = null,
) : SeerrServiceDetail

@Immutable
@Serializable
data class SeerrSonarrServiceDetail(
    val id: Int = 0,
    val name: String = "",
    val hostname: String = "",
    val port: Int = 0,
    val apiKey: String = "",
    val useSsl: Boolean = false,
    val baseUrl: String? = null,
    val activeProfileId: Int? = null,
    val activeDirectory: String? = null,
    val is4k: Boolean = false,
    val isDefault: Boolean = false,
    val externalUrl: String? = null,
    val profiles: List<SeerrServiceProfile> = emptyList(),
    val rootFolders: List<SeerrServiceRootFolder> = emptyList(),
    val tags: List<SeerrServiceTag> = emptyList(),
    /** Nested server object from /service/ endpoint with default settings. */
    val server: SeerrServiceServerDefaults? = null,
    val languageProfiles: List<SeerrServiceLanguageProfile> = emptyList(),
) : SeerrServiceDetail

@Immutable
@Serializable
data class SeerrServiceServer(
    val id: Int = 0,
    val name: String = "",
    val isDefault: Boolean = false,
    val is4k: Boolean = false,
)

@Immutable
@Serializable
data class SeerrServiceServerDefaults(
    val id: Int = 0,
    val name: String = "",
    val isDefault: Boolean = false,
    val is4k: Boolean = false,
    val activeProfileId: Int? = null,
    val activeAnimeProfileId: Int? = null,
    val activeDirectory: String? = null,
    val activeAnimeDirectory: String? = null,
    val activeTags: List<Int> = emptyList(),
    val activeAnimeTags: List<Int> = emptyList(),
    val activeLanguageProfileId: Int? = null,
    val activeAnimeLanguageProfileId: Int? = null,
)

@Immutable
@Serializable
data class SeerrServiceLanguageProfile(
    val id: Int = 0,
    val name: String = "",
)

@Immutable
@Serializable
enum class SeerrAuthMethod {
    API_KEY,
    JELLYFIN,
    LOCAL,
}

sealed class SeerrCredentials {
    data class ApiKey(val apiKey: String) : SeerrCredentials()
    data class SessionCookie(val cookie: String) : SeerrCredentials()
}

@Immutable
@Serializable
data class SeerrAuthJellyfinRequest(
    val username: String,
    val password: String,
)

@Immutable
@Serializable
data class SeerrAuthLocalRequest(
    val email: String,
    val password: String,
)

/**
 * The Seerr preference slice. [useServerBridge] selects the connection MODE
 * on the Seerr settings surface (direct server fields vs the jellyfin-plugin-
 * jellyplay Seerr bridge).
 *
 * seam: this flag is the consumer seam for switching the Seerr DATA PATH to
 * the plugin proxy. Today only the settings UI reads it; the follow-up task
 * that rewires `SeerrRepository`/`SeerrApiClient` must read it (reactively,
 * off [SeerrPreferencesStore.preferences]) to point the Seerr request
 * builder at the plugin's `jellyplay/seerr/{**path}` proxy — which serves
 * every Seerr API call with the user's server-side session once linked —
 * instead of the direct `{seerr}/api/v1` base URL. Until that lands, the
 * data path stays direct regardless of this flag.
 */
@Immutable
@Serializable
data class SeerrPreferences(
    val serverUrl: String = "",
    val authMethod: SeerrAuthMethod = SeerrAuthMethod.API_KEY,
    val username: String = "",
    val email: String = "",
    val useServerBridge: Boolean = false,
    val enabled: Boolean = false,
    val searchEnabled: Boolean = false,
    val recommendationsEnabled: Boolean = false,
    val discoverEnabled: Boolean = false,
    val discoverTrending: Boolean = true,
    val discoverPopularMovies: Boolean = true,
    val discoverPopularTv: Boolean = true,
    val discoverUpcomingMovies: Boolean = true,
    val discoverUpcomingTv: Boolean = true,
    val streamingRegion: String = "US",
    val discoverRegion: String = "US",
    /** Adds the report-issue button to eligible library detail pages. */
    val showReportButton: Boolean = false,
    /** Colors the report icon orange and badges its open-issue count; depends on the report button. */
    val showIssueIndicator: Boolean = false,
    /** The request dialog's movie/series quota chip. */
    val showQuotaInfo: Boolean = true,
    /** Removes Select All Seasons and limits each request to one season. */
    val singleSeasonRequestOnly: Boolean = false,
    /** Hides Seerr search results the library already holds. */
    val searchExcludeLibraryItems: Boolean = false,
    /** Hides Seerr search results whose media Seerr has blocklisted. */
    val searchExcludeBlocklistedItems: Boolean = false,
    /** Derives collection cards from the matching movies in Seerr search results. */
    val searchShowCollections: Boolean = true,
    /** An available result's poster links straight to the Jellyfin item. */
    val availablePosterLinksToJellyfin: Boolean = false,
)

@Immutable
@Serializable
enum class DiscoverSectionType {
    TRENDING,
    POPULAR_MOVIES,
    POPULAR_TV,
    UPCOMING_MOVIES,
    UPCOMING_TV,
}

/**
 * The extra query dimensions a custom Seerr discover row adds on top of the
 * fixed [DiscoverSectionType] sections — the Seerr/Overseerr
 * `/api/v1/discover/movies|tv` camelCase vocabulary. Dates are ISO
 * `yyyy-MM-dd`; the year window is folded into the date bounds by the wire
 * path builder (Jan 1 / Dec 31 of the boundary years).
 *
 * Wave 2.2 expands the bundle with the standalone discover hub's filter set.
 * Most fields ride the wire under Seerr's own camelCase names (the path
 * builder owns the vocabulary); three are CLIENT-SIDE ONLY because neither
 * Seerr nor TMDB discover can express them — [withoutGenreIds],
 * [withoutOriginalLanguages] and [crewRoles] are checked against the loaded
 * titles (the reference's `notExcluded`/`keepByFilters` shape), never sent.
 * List joins follow Seerr's convention: comma = all-of (genres, keywords),
 * bar = any-of (languages, certifications, watch providers).
 */
@Immutable
@Serializable
data class SeerrDiscoverParams(
    val genreIds: List<Int> = emptyList(),
    /** Inclusive release-year window; null bounds are open-ended. */
    val yearFrom: Int? = null,
    val yearTo: Int? = null,
    /** Minimum TMDB vote average; 0 = no floor. */
    val minVoteAverage: Float = 0f,
    /** Maximum TMDB vote average; 0 = no cap. */
    val maxVoteAverage: Float = 0f,
    /** TMDB sortBy vocabulary (e.g. "popularity.desc"); null = server default. */
    val sortBy: String? = null,
    /** Release-date lower bound (inclusive), ISO yyyy-MM-dd. */
    val releaseDateGte: String? = null,
    /** Release-date upper bound (inclusive), ISO yyyy-MM-dd. */
    val releaseDateLte: String? = null,
    /** Genres a title must NOT have — client-side only (see the class KDoc). */
    val withoutGenreIds: List<Int> = emptyList(),
    /** Original-language ISO codes to include (`language=a|b` on the wire). */
    val originalLanguages: List<String> = emptyList(),
    /** Original languages a title must NOT be in — client-side only. */
    val withoutOriginalLanguages: List<String> = emptyList(),
    /** TMDB vote-count bounds; null = open-ended. */
    val minVoteCount: Int? = null,
    val maxVoteCount: Int? = null,
    /** Runtime bounds in minutes (`withRuntimeGte/Lte`); null = open-ended. */
    val minRuntimeMinutes: Int? = null,
    val maxRuntimeMinutes: Int? = null,
    /** Content certifications to include (`certification=A|B`), scoped by [certificationCountry]. */
    val certifications: List<String> = emptyList(),
    val certificationCountry: String? = null,
    /** TMDB watch-provider ids to include (`watchProviders=8|337`), scoped by [watchRegion]. */
    val watchProviderIds: List<Int> = emptyList(),
    val watchRegion: String? = null,
    /** Keyword picks (id + name ride together so saved filters can re-render chips). */
    val keywordRefs: List<SeerrKeywordRef> = emptyList(),
    /** Keywords a title must NOT have (`excludeKeywords` on the wire). */
    val withoutKeywordRefs: List<SeerrKeywordRef> = emptyList(),
    /**
     * Person-feed crew roles — client-side only: [SEERR_CAST_ROLE] ("cast")
     * matches acting credits, any other token is a TMDB crew department
     * name ("Directing", "Writing", …). Empty = every credit.
     */
    val crewRoles: List<String> = emptyList(),
) {
    /** Whether any hub filter dimension deviates from the unfiltered bundle. */
    fun hasActiveFilters(): Boolean =
        genreIds.isNotEmpty() || withoutGenreIds.isNotEmpty() ||
            yearFrom != null || yearTo != null ||
            minVoteAverage > 0f || maxVoteAverage > 0f ||
            releaseDateGte != null || releaseDateLte != null ||
            originalLanguages.isNotEmpty() || withoutOriginalLanguages.isNotEmpty() ||
            minVoteCount != null || maxVoteCount != null ||
            minRuntimeMinutes != null || maxRuntimeMinutes != null ||
            certifications.isNotEmpty() || watchProviderIds.isNotEmpty() ||
            keywordRefs.isNotEmpty() || withoutKeywordRefs.isNotEmpty() ||
            crewRoles.isNotEmpty()
}

/** The crew-role token for acting credits in [SeerrDiscoverParams.crewRoles]. */
const val SEERR_CAST_ROLE = "cast"

/** A TMDB keyword pick (id + display name) — the keyword filter's stored shape. */
@Immutable
@Serializable
data class SeerrKeywordRef(
    val id: Int,
    val name: String,
)

/** One certification the filter lists offer (`/certifications/{movie|tv}`, one country). */
@Immutable
@Serializable
data class SeerrCertificationOption(
    val certification: String,
    /** TMDB severity order (ascending = milder); display order only. */
    val order: Int = 0,
)

/** One watch provider the filter lists offer (`/watchproviders/{movies|tv}` for one region). */
@Immutable
@Serializable
data class SeerrWatchProviderOption(
    val id: Int,
    val name: String,
    val logoPath: String? = null,
)

/** One original language the filter lists offer (`/languages`). */
@Immutable
@Serializable
data class SeerrLanguageOption(
    /** ISO 639-1 code — the value the wire `language` param takes. */
    val iso: String,
    val name: String,
)

/**
 * One person credit from Seerr's `/person/{id}/combined_credits`: the card
 * payload plus how the person is credited ([isCast] acting parts carry
 * [character]; crew parts carry [job]/[department] — the crew-role filter's
 * vocabulary).
 */
@Immutable
@Serializable
data class SeerrPersonCredit(
    val item: SeerrSearchItem,
    val isCast: Boolean,
    val character: String? = null,
    val job: String? = null,
    val department: String? = null,
) {
    /** The crew-role token this credit answers to ([SEERR_CAST_ROLE] or its department). */
    val role: String get() = if (isCast) SEERR_CAST_ROLE else department.orEmpty()
}

/** The saved-filter cap (Wave 2.2): at most this many named profiles persist. */
const val SEERR_SAVED_FILTERS_MAX = 30

/**
 * One saved discover-hub filter profile: a name plus the media-kind tab and
 * the full [SeerrDiscoverParams] bundle it was saved from. Persisted as a
 * derived-JSON list (≤ [SEERR_SAVED_FILTERS_MAX]) in the Seerr preferences
 * store — the `input_bindings` shape: one JSON string pref, lenient decode.
 */
@Immutable
@Serializable
data class SeerrSavedFilter(
    val id: String,
    val name: String,
    /** The media tab it applies to ("movie" / "tv"). */
    val mediaType: String,
    val params: SeerrDiscoverParams = SeerrDiscoverParams(),
)

/** Generates a saved-filter id: `sf_<timestamp36>-<random hex>` (the discover-row id shape). */
fun newSeerrSavedFilterId(): String {
    val random = List(6) { "0123456789abcdef"[kotlin.random.Random.nextInt(16)] }.joinToString("")
    return "sf_${wallNowMillis().toString(36)}-$random"
}

/**
 * The saved-filter write algebra: upserts [filter] by id (a same-id save
 * replaces in place) and returns null when the list is already at
 * [SEERR_SAVED_FILTERS_MAX] and [filter] is new — the caller surfaces the cap
 * instead of silently dropping the profile. The store clamps again on write
 * (the visible-clamp rule); this is the pure half the VM/tests pin.
 */
fun List<SeerrSavedFilter>.withSavedFilter(filter: SeerrSavedFilter): List<SeerrSavedFilter>? {
    val index = indexOfFirst { it.id == filter.id }
    if (index >= 0) return toMutableList().apply { set(index, filter) }
    if (size >= SEERR_SAVED_FILTERS_MAX) return null
    return this + filter
}

/** Copy without the saved filter named [id] (unchanged when absent). */
fun List<SeerrSavedFilter>.withoutSavedFilter(id: String): List<SeerrSavedFilter> =
    filterNot { it.id == id }

/**
 * The categorized discover routes — `/discover/{movies|tv}/{category}/{id}`.
 * Genre, studio and keyword serve both kinds; network is TV only.
 */
@Immutable
enum class SeerrDiscoverCategory(val wire: String) {
    GENRE("genre"),
    STUDIO("studio"),
    NETWORK("network"),
    KEYWORD("keyword"),
}

/**
 * The Seerr media-availability vocabulary, interpreted at the client seam from
 * the raw wire int; unmapped ints fold to [UNKNOWN].
 *
 * DECLARED FIX (Wave 2.1): the tail of this enum read one slot off —
 * `DELETED` sat on 6, which is Jellyseerr's BLOCKLISTED, so a blocklisted
 * title rendered as deleted and a deleted one (7) folded to UNKNOWN.
 * Verified against Jellyseerr `server/constants/media.ts`
 * (`AVAILABLE = 5, BLOCKLISTED, DELETED`) and the reference plugin's status
 * rule (`6 = Blocklisted, 7 = Deleted`).
 */
@Immutable
@Serializable
enum class SeerrMediaStatus(val value: Int) {
    UNKNOWN(1),
    PENDING(2),
    PROCESSING(3),
    PARTIALLY_AVAILABLE(4),
    AVAILABLE(5),
    BLOCKLISTED(6),
    DELETED(7);

    companion object {
        fun fromValue(value: Int): SeerrMediaStatus =
            entries.find { it.value == value } ?: UNKNOWN
    }
}

/**
 * Optimistic post-request flip: returns the movie with its [SeerrMediaInfo]
 * status set to [SeerrMediaStatus.PENDING] when it is the detail for [item]
 * — matched on the detail's own `id`, the same value used to build the
 * [SeerrSearchItem] passed into `requestMedia`, rather than
 * `mediaInfo.tmdbId`. Overseerr omits `mediaInfo` entirely from
 * `/movie/{id}` and `/tv/{id}` for media that has never been requested, so
 * `mediaInfo.tmdbId` is 0 there and an id-match on it would never fire,
 * leaving the action button stuck on "Request" even after a successful
 * request. When `mediaInfo` is absent a minimal one is synthesized (carrying
 * the tmdb id) so the PENDING status can flip the button. A non-matching
 * detail is returned untouched.
 */
fun SeerrMovieDetails.withPendingRequest(item: SeerrSearchItem): SeerrMovieDetails =
    if (id == item.id) copy(mediaInfo = mediaInfo.withPendingStatus(item.id)) else this

/** TV counterpart of [withPendingRequest] — same match/synthesize rule. */
fun SeerrTvDetails.withPendingRequest(item: SeerrSearchItem): SeerrTvDetails =
    if (id == item.id) copy(mediaInfo = mediaInfo.withPendingStatus(item.id)) else this

private fun SeerrMediaInfo?.withPendingStatus(tmdbId: Int): SeerrMediaInfo =
    (this ?: SeerrMediaInfo(tmdbId = tmdbId))
        .copy(status = SeerrMediaStatus.PENDING)

/**
 * Adapts the movie detail payload to [SeerrSearchItem] for the request-dialog
 * handoff (the Seerr detail screen's request button): the dialog and the
 * request flow speak the search-item shape, so the detail rides the same card
 * model the search/discover rows render. Only the fields the dialog reads are
 * carried — the detail-only payload (credits, keywords, watch providers) has
 * no counterpart there. The movie shape fills `title`/`releaseDate` (the TV
 * adapter fills `name`/`firstAirDate`), so [SeerrSearchItem.displayName]
 * picks the right column either way.
 */
fun SeerrMovieDetails.toSeerrSearchItem(): SeerrSearchItem = SeerrSearchItem(
    id = id,
    mediaType = "movie",
    title = title,
    overview = overview,
    posterPath = posterPath,
    releaseDate = releaseDate,
    mediaInfo = mediaInfo,
)

/**
 * TV counterpart of [SeerrMovieDetails.toSeerrSearchItem] — same dialog
 * handoff, `name`/`firstAirDate` columns per the TV wire shape.
 */
fun SeerrTvDetails.toSeerrSearchItem(): SeerrSearchItem = SeerrSearchItem(
    id = id,
    mediaType = "tv",
    name = name,
    overview = overview,
    posterPath = posterPath,
    firstAirDate = firstAirDate,
    mediaInfo = mediaInfo,
)

@Immutable
@Serializable
enum class SeerrRequestStatus(val value: Int) {
    PENDING(1),
    APPROVED(2),
    DECLINED(3),
    FAILED(4),
    COMPLETED(5);

    companion object {
        fun fromValue(value: Int): SeerrRequestStatus =
            entries.find { it.value == value } ?: PENDING
    }
}

/**
 * One page of the requests list — the read-model fold of the wire envelope
 * (`{pageInfo:{pages,results}, results:[...]}`): the items plus the two
 * paging totals the infinite-scroll needs, no nested page-info object.
 */
@Immutable
@Serializable
data class SeerrRequestPage(
    val items: List<SeerrRequestItem> = emptyList(),
    /** Total matching requests server-side (the wire `pageInfo.results`). */
    val totalResults: Int = 0,
    /** Total pages server-side (the wire `pageInfo.pages`). */
    val totalPages: Int = 0,
)

@Immutable
@Serializable
data class SeerrRequestItem(
    val id: Int = 0,
    /** The request lifecycle state, interpreted at the client seam ([SeerrRequestStatus]; unmapped ints fold to PENDING). */
    val status: SeerrRequestStatus = SeerrRequestStatus.PENDING,
    val type: String = "",
    val createdAt: String = "",
    val updatedAt: String = "",
    val media: SeerrRequestMedia = SeerrRequestMedia(),
    val requestedBy: SeerrUser = SeerrUser(),
    val modifiedBy: SeerrUser? = null,
    val is4k: Boolean = false,
    val canRemove: Boolean = false,
    val serverId: Int? = null,
    val profileId: Int? = null,
    val profileName: String? = null,
    val rootFolder: String? = null,
    val seasons: List<SeerrRequestSeason> = emptyList(),
    /** TV only — Sonarr's language profile the request asks for; absent on most servers. */
    val languageProfileId: Int? = null,
    /** The request's own tags; absent on most servers (tags usually ride the seasons). */
    val tags: List<Int>? = null,
)

@Immutable
@Serializable
data class SeerrRequestMedia(
    val id: Int = 0,
    val tmdbId: Int = 0,
    val tvdbId: Int? = null,
    /** Availability, interpreted at the client seam ([SeerrMediaStatus]). */
    val status: SeerrMediaStatus = SeerrMediaStatus.UNKNOWN,
    /** The 4K column's availability (same interpretation; often UNKNOWN on non-4K servers). */
    val status4k: SeerrMediaStatus = SeerrMediaStatus.UNKNOWN,
    val mediaUrl: String? = null,
    val serviceUrl: String? = null,
    val downloadStatus: List<SeerrDownloadStatus> = emptyList(),
    val downloadStatus4k: List<SeerrDownloadStatus> = emptyList(),
)

@Immutable
@Serializable
data class SeerrRequestSeason(
    val id: Int = 0,
    val seasonNumber: Int = 0,
)

@Immutable
@Serializable
data class SeerrDownloadStatus(
    val externalId: String? = null,
    val status: String? = null,
)

@Immutable
@Serializable
data class SeerrRequestCount(
    val pending: Int = 0,
    val approved: Int = 0,
    val declined: Int = 0,
    val processing: Int = 0,
    val available: Int = 0,
)

@Immutable
@Serializable
data class SeerrCurrentUser(
    val id: Int = 0,
    val email: String = "",
    val username: String? = null,
    val displayName: String? = null,
    val avatar: String? = null,
    val permissions: Long = 0,
    val userType: Int = 0,
) {
    val canManageRequests: Boolean get() = isAdmin || (permissions and PERMISSION_MANAGE_REQUESTS) != 0L
    val canViewRequests: Boolean get() = isAdmin || (permissions and PERMISSION_REQUEST_VIEW) != 0L
    val canRequestAdvanced: Boolean get() = isAdmin || (permissions and PERMISSION_REQUEST_ADVANCED) != 0L
    val canManageIssues: Boolean get() = isAdmin || (permissions and PERMISSION_MANAGE_ISSUES) != 0L
    val canViewIssues: Boolean get() = canManageIssues || (permissions and PERMISSION_VIEW_ISSUES) != 0L
    val canCreateIssues: Boolean get() = canManageIssues || (permissions and PERMISSION_CREATE_ISSUES) != 0L
    val isAdmin: Boolean get() = (permissions and PERMISSION_ADMIN) != 0L

    companion object {
        const val PERMISSION_ADMIN = 2L
        const val PERMISSION_MANAGE_REQUESTS = 16L
        const val PERMISSION_REQUEST_VIEW = 16384L
        const val PERMISSION_REQUEST_ADVANCED = 8192L
        const val PERMISSION_MANAGE_ISSUES = 1_048_576L
        const val PERMISSION_VIEW_ISSUES = 2_097_152L
        const val PERMISSION_CREATE_ISSUES = 4_194_304L
    }
}

@Immutable
@Serializable
enum class SeerrRequestFilter(val value: String) {
    ALL("all"),
    PENDING("pending"),
    APPROVED("approved"),
    PROCESSING("processing"),
    AVAILABLE("available"),
    UNAVAILABLE("unavailable"),
    FAILED("failed"),
}

@Immutable
data class SeerrRequestResult(
    val isLoading: Boolean = false,
    val success: Boolean? = null,
    val error: String? = null,
    /** The request was refused because the user's Seerr quota is spent ([seerrIsQuotaExceeded]). */
    val quotaExceeded: Boolean = false,
)

@Immutable
@Serializable
enum class SeerrRequestSort(val value: String) {
    ADDED("added"),
    MODIFIED("modified"),
}

@Immutable
@Serializable
data class SeerrEditRequestPayload(
    val mediaType: String,
    val mediaId: Int,
    val is4k: Boolean = false,
    val serverId: Int? = null,
    val profileId: Int? = null,
    val rootFolder: String? = null,
    val tags: List<Int>? = null,
    val seasons: List<Int>? = null,
    /** TV only — Sonarr's language profile. */
    val languageProfileId: Int? = null,
    /** The request's owner; only a manager may move a request to another user. */
    val userId: Int? = null,
)

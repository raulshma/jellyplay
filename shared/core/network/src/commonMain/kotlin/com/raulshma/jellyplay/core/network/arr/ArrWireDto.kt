package com.raulshma.jellyplay.core.network.arr

import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.nullable
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/**
 * Wire DTOs for the Radarr/Sonarr v3 clients — the consolidated *arr v3 wire
 * schema the [ArrV3Client] engine and both client impls decode/encode
 * through. Shapes with byte-identical fields across the two services are
 * shared (`Arr*`); only the genuinely divergent rows keep per-service
 * declarations (Sonarr's `series`/`episode` sub-objects vs Radarr's `movie`,
 * and the two command/monitor request bodies whose field names differ on the
 * wire). Defaults, optionality, and every `@SerialName` value are carried
 * over verbatim from the former private per-impl DTOs, so decode fallbacks
 * and encode bytes are unchanged. Decoding/encoding runs through
 * [arrSeerrWireJson] — the exact config the JVM impls use
 * (`SeerrApiClientImpl.lenientJson`).
 */

// ── Shared *arr v3 shapes (field-identical on Radarr AND Sonarr) ────────────

/** The `{ records: [...] }` page envelope both services wrap list endpoints in. */
@Serializable
internal data class ArrRecords<T>(val records: List<T> = emptyList())

/**
 * The nested `quality.quality.name` walk both services use (same wire shape).
 * The Kotlin property names the JSON fields; the outer wire field is
 * `quality`, hence the [SerialName] repetition.
 */
@Serializable
internal data class ArrQuality(
    @SerialName("quality") val quality: ArrQualityName? = null,
) {
    val name: String? get() = quality?.name
}

/**
 * The inner `quality` object of [ArrQuality]. [id] rides along so a
 * `/release` row's quality can be echoed back into a grab body (the *arr
 * services key quality overrides off the numeric id, not the name).
 */
@Serializable
internal data class ArrQualityName(val name: String? = null, val id: Int? = null)

/**
 * A queue row's language entry. [id] rides along for the same round-trip
 * reason as [ArrQualityName.id].
 */
@Serializable
internal data class ArrLanguage(val name: String? = null, val id: Int? = null)

/** A queue row's custom-format entry. */
@Serializable
internal data class ArrCustomFormat(val name: String? = null)

/** A queue row's status message (`statusMessages` array entries). */
@Serializable
internal data class ArrStatusMessage(
    val title: String? = null,
    val messages: List<String> = emptyList(),
)

/** An image row (`images` array) — identical on series and movie resources. */
@Serializable
internal data class ArrMediaCover(
    @SerialName("coverType") val coverType: String = "",
    @SerialName("url") val url: String? = null,
    @SerialName("remoteUrl") val remoteUrl: String? = null,
)

/**
 * Picks the best available poster URL. `remoteUrl` is absolute and
 * preferred; behind a reverse proxy the *arr services often leave
 * `remoteUrl` null and populate only `url` (a path relative to the service
 * root), so fall back to it rather than rendering no poster.
 */
internal fun ArrMediaCover.posterPreference(): String? = remoteUrl ?: url

/** `POST /command` response — identical shape on both services. */
@Serializable
internal data class ArrCommandResource(
    val id: Int = 0,
    val name: String = "",
    val status: String = "",
    val message: String? = null,
    val queued: String? = null,
    val started: String? = null,
    val ended: String? = null,
)

/**
 * The `DELETE /queue/bulk` AND `DELETE /blocklist/bulk` body — a bare ids
 * object on both services (the four former `*BulkRequest` DTOs were
 * byte-identical).
 */
@Serializable
internal data class ArrIdsBody(val ids: List<Int>)

// ── Radarr v3 (rows carrying the `movie` sub-object) ────────────────────────

/** A Radarr queue row (`GET /queue` record): download state + `movie`. */
@Serializable
internal data class RadarrQueueResource(
    val id: Int = 0,
    val downloadId: String? = null,
    val size: Double? = null,
    val sizeleft: Double? = null,
    val timeleft: String? = null,
    val status: String? = null,
    val trackedDownloadStatus: String? = null,
    val trackedDownloadState: String? = null,
    val protocol: String? = null,
    val downloadClient: String? = null,
    val indexer: String? = null,
    val outputPath: String? = null,
    val quality: ArrQuality? = null,
    val languages: List<ArrLanguage> = emptyList(),
    val customFormats: List<ArrCustomFormat> = emptyList(),
    val statusMessages: List<ArrStatusMessage> = emptyList(),
    val movie: RadarrMovieResource? = null,
)

/**
 * Radarr's movie resource — shared by the queue / calendar / wanted /
 * history / blocklist sub-objects and the `/movie?tmdbId=` lookups. The
 * Sonarr counterpart is [SonarrSeriesResource] (different fields: tvdbId +
 * path vs tmdbId + movieFileId + release dates), which is why the two stay
 * separate.
 */
@Serializable
internal data class RadarrMovieResource(
    val id: Int = 0,
    val title: String = "",
    val tmdbId: Int? = null,
    /** Release year — a history row's subtitle. */
    val year: Int? = null,
    val monitored: Boolean = false,
    val hasFile: Boolean = false,
    val movieFileId: Int = 0,
    val inCinemas: String? = null,
    val digitalRelease: String? = null,
    val physicalRelease: String? = null,
    val overview: String? = null,
    val images: List<ArrMediaCover> = emptyList(),
    // Manage/Add surface: additive reads — older payloads decode null.
    val qualityProfileId: Int? = null,
    val path: String? = null,
    val minimumAvailability: String? = null,
    val movieFile: RadarrMovieFileResource? = null,
)

/** The `movieFile` sub-object of [RadarrMovieResource] (the linked file's size + quality). */
@Serializable
internal data class RadarrMovieFileResource(
    val id: Int = 0,
    val size: Double? = null,
    val quality: ArrQuality? = null,
)

/**
 * `POST /movie` body (add-to-Radarr): the lookup row's identity fields with
 * the caller's profile/root/monitor choices applied. [images] echoes the
 * lookup row's covers (Radarr expects them back on add).
 */
@Serializable
internal data class RadarrMovieAddBody(
    val title: String,
    val tmdbId: Int,
    val year: Int? = null,
    val qualityProfileId: Int,
    val rootFolderPath: String,
    val monitored: Boolean,
    val minimumAvailability: String,
    val images: List<ArrMediaCover> = emptyList(),
    val addOptions: RadarrAddOptions? = null,
)

/** Radarr's post-add options (`addOptions` on the add body). */
@Serializable
internal data class RadarrAddOptions(
    val searchForMovie: Boolean? = null,
)

/** `GET /rootfolder` row — identical on Radarr and Sonarr. */
@Serializable
internal data class ArrRootFolderResource(
    val id: Int = 0,
    val path: String = "",
    val accessible: Boolean = true,
    val freeSpace: Double? = null,
)

/** `GET /qualityprofile` row — identical on Radarr and Sonarr. */
@Serializable
internal data class ArrQualityProfileResource(
    val id: Int = 0,
    val name: String = "",
)

/** A Radarr history row (`GET /history` record): event + `movie`. */
@Serializable
internal data class RadarrHistoryRecord(
    val id: Int = 0,
    val eventType: String? = null,
    val date: String? = null,
    val data: Map<String, String> = emptyMap(),
    val movie: RadarrMovieResource? = null,
)

/** A Radarr blocklist row: rejection metadata + `movie`. */
@Serializable
internal data class RadarrBlocklistRecord(
    val id: Int = 0,
    val date: String? = null,
    val protocol: String? = null,
    val indexer: String? = null,
    val message: String? = null,
    val movie: RadarrMovieResource? = null,
)

/**
 * Radarr `POST /command` body — `movieIds` is the field every Radarr
 * movie command binds (the singular `movieId` no command reads).
 */
@Serializable
internal data class RadarrCommandRequest(
    val name: String,
    val movieIds: List<Int>? = null,
)

/** Radarr `PUT /movie/monitor` body (Sonarr's counterpart keys `episodeIds`). */
@Serializable
internal data class RadarrMovieMonitorRequest(
    val movieIds: List<Int>,
    val monitored: Boolean,
)

// ── Sonarr v3 (rows carrying the `series` / `episode` sub-objects) ──────────

/** A Sonarr queue row (`GET /queue` record): download state + `series` + `episode`. */
@Serializable
internal data class SonarrQueueResource(
    val id: Int = 0,
    val downloadId: String? = null,
    val size: Double? = null,
    val sizeleft: Double? = null,
    val timeleft: String? = null,
    val status: String? = null,
    val trackedDownloadStatus: String? = null,
    val trackedDownloadState: String? = null,
    val protocol: String? = null,
    val downloadClient: String? = null,
    val indexer: String? = null,
    val outputPath: String? = null,
    val quality: ArrQuality? = null,
    val languages: List<ArrLanguage> = emptyList(),
    val customFormats: List<ArrCustomFormat> = emptyList(),
    val statusMessages: List<ArrStatusMessage> = emptyList(),
    val series: SonarrSeriesResource? = null,
    val episode: SonarrEpisodeResource? = null,
)

/**
 * Sonarr's series resource — shared by the queue / calendar / wanted /
 * blocklist / history sub-objects and the `/series` list + `?tvdbId=`
 * lookups. The Radarr counterpart is [RadarrMovieResource] (different
 * fields), which is why the two stay separate.
 */
@Serializable
internal data class SonarrSeriesResource(
    val id: Int = 0,
    val title: String = "",
    val tvdbId: Int? = null,
    val tmdbId: Int? = null,
    val monitored: Boolean = false,
    val path: String? = null,
    /** Sonarr's own next-episode air time (ISO); null with none announced. */
    val nextAiring: String? = null,
    val images: List<ArrMediaCover> = emptyList(),
    // Add/manage surface: additive reads — older payloads decode null.
    val qualityProfileId: Int? = null,
    val seriesType: String? = null,
    val seasonFolder: Boolean? = null,
)

/**
 * `POST /series` body (add-to-Sonarr): the lookup row's title/tvdb identity
 * with the caller's profile/root/monitor choices applied.
 */
@Serializable
internal data class SonarrSeriesAddBody(
    val title: String,
    val tvdbId: Int,
    val qualityProfileId: Int,
    val rootFolderPath: String,
    val monitored: Boolean,
    val seasonFolder: Boolean,
    val seriesType: String,
    val addOptions: SonarrAddOptions? = null,
)

/** Sonarr's post-add options (`addOptions` on the add body). */
@Serializable
internal data class SonarrAddOptions(
    val searchForMissingEpisodes: Boolean? = null,
)

/**
 * Sonarr's episode row — one shape serves three endpoints whose wire rows
 * are field-identical: `GET /calendar` (episode + parent series), `GET
 * /wanted/missing` (the former `SonarrWantedRecord` twin), and the `episode`
 * sub-object of a queue or history row.
 */
@Serializable
internal data class SonarrEpisodeResource(
    val id: Int = 0,
    val title: String = "",
    val airDateUtc: String? = null,
    val hasFile: Boolean = false,
    val monitored: Boolean? = null,
    val seasonNumber: Int? = null,
    val episodeNumber: Int? = null,
    /** The episode's own TVDB id — a history row's episode identity. */
    val tvdbId: Int? = null,
    val overview: String? = null,
    val series: SonarrSeriesResource? = null,
)

/** A Sonarr history row (`GET /history` record): event + `series` + `episode`. */
@Serializable
internal data class SonarrHistoryRecord(
    val id: Int = 0,
    val eventType: String? = null,
    val date: String? = null,
    val data: Map<String, String> = emptyMap(),
    /** The download-client guid every episode of one season-pack grab shares. */
    val downloadId: String? = null,
    val series: SonarrSeriesResource? = null,
    val episode: SonarrEpisodeResource? = null,
)

/** A Sonarr blocklist row: rejection metadata + `series`. */
@Serializable
internal data class SonarrBlocklistRecord(
    val id: Int = 0,
    val date: String? = null,
    val protocol: String? = null,
    val indexer: String? = null,
    val message: String? = null,
    val series: SonarrSeriesResource? = null,
)

/** Sonarr `POST /command` body — the series/episode fields are Sonarr-only wire names. */
@Serializable
internal data class SonarrCommandRequest(
    val name: String,
    val seriesId: Int? = null,
    val episodeIds: List<Int>? = null,
    val seasonNumber: Int? = null,
)

/** Sonarr `PUT /episode/monitor` body (Radarr's counterpart keys `movieIds`). */
@Serializable
internal data class SonarrEpisodeMonitorRequest(
    val episodeIds: List<Int>,
    val monitored: Boolean,
)

/**
 * Sonarr-only `/episode` projections — the series-management surface has no
 * Radarr twin, so these keep Sonarr-scoped declarations.
 */

/**
 * Projection of `/episode` rows used by the delete & re-download flow.
 * Carries the fields that flow needs (id, episodeFileId, hasFile, monitored)
 * plus the season/episode numbers for client-side filtering.
 */
@Serializable
internal data class SonarrEpisodeLookupResource(
    val id: Int = 0,
    val seasonNumber: Int = 0,
    val episodeNumber: Int = 0,
    val episodeFileId: Int = 0,
    val hasFile: Boolean = false,
    val monitored: Boolean = false,
)

/**
 * Rich episode projection for the "Manage Series" screen. Carries every
 * field the management UI needs: season/episode/absolute numbers, title,
 * air date, overview, monitored flag, and (when a file exists) the nested
 * file resource for id + size + quality.
 */
@Serializable
internal data class SonarrManagedEpisodeResource(
    val id: Int = 0,
    val seasonNumber: Int = 0,
    val episodeNumber: Int = 0,
    val absoluteEpisodeNumber: Int? = null,
    val title: String = "",
    val airDateUtc: String? = null,
    val overview: String? = null,
    val hasFile: Boolean = false,
    val monitored: Boolean = false,
    val episodeFileId: Int = 0,
    val episodeFile: SonarrEpisodeFileResource? = null,
)

/** The `episodeFile` sub-object of [SonarrManagedEpisodeResource]. */
@Serializable
internal data class SonarrEpisodeFileResource(
    val id: Int = 0,
    val size: Double? = null,
    val quality: ArrQuality? = null,
)

// ── Interactive release search (`GET/POST /release`) ────────────────────────

/**
 * A `/release` row — one candidate release from the interactive search. The
 * endpoint's row shape is the shared core below on BOTH services (plus
 * per-service extras the other never sends), so ONE declaration decodes both:
 * Radarr rows populate [movieTitles] (+ [edition]), Sonarr rows populate the
 * season/episode quartet — whichever side a row came from, the other group
 * stays at its default. `ignoreUnknownKeys` (the shared lenient JSON) drops
 * the remaining ReleaseResource fields the UI never reads.
 */
/**
 * Sonarr's `mappedEpisodeInfo` release field: the name reads like a display
 * string, but real Sonarr v3/v4 servers answer with an ARRAY of per-episode
 * mapping objects (`{ seasonNumber, episodeNumber, mappedSeasonNumber,
 * mappedEpisodeNumber, mappedTitle, … }`), and a strict `String?` decode
 * fails the ENTIRE release page on them. The serializer accepts both shapes —
 * array entries render to a compact `S2E05 · Title` summary — and folds any
 * other shape to null so one drifted field can never blank the results.
 */
internal object MappedEpisodeInfoSerializer : KSerializer<String?> {
    private val delegate = String.serializer().nullable
    override val descriptor: SerialDescriptor = delegate.descriptor

    override fun serialize(encoder: Encoder, value: String?) = delegate.serialize(encoder, value)

    override fun deserialize(decoder: Decoder): String? {
        val element = (decoder as? JsonDecoder)?.decodeJsonElement() ?: return null
        return when (element) {
            is JsonPrimitive -> element.contentOrNull
            is JsonArray -> element.mapNotNull { entry ->
                (entry as? JsonObject)?.let(::renderMappedEpisode)
            }.takeIf(List<*>::isNotEmpty)?.joinToString(", ")
            else -> null
        }
    }

    /** `S<mappedSeason>E<mappedEpisode> · <mappedTitle>`, skipping missing halves. */
    private fun renderMappedEpisode(entry: JsonObject): String? {
        fun numbers(vararg keys: String): Int? = keys.firstNotNullOfOrNull { key ->
            (entry[key] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.contentOrNull?.toIntOrNull()
        }
        fun texts(vararg keys: String): String? = keys.firstNotNullOfOrNull { key ->
            (entry[key] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.contentOrNull?.takeIf(String::isNotBlank)
        }
        val season = numbers("mappedSeasonNumber", "seasonNumber")
        val episode = numbers("mappedEpisodeNumber", "episodeNumber")
        val title = texts("mappedTitle", "title")
        val tag = if (season != null && season >= 0 && episode != null && episode >= 0) {
            "S${season}E${episode}"
        } else null
        return listOfNotNull(tag, title).takeIf(List<*>::isNotEmpty)?.joinToString(" · ")
    }
}

@Serializable
internal data class ArrReleaseResource(
    /** The release's indexer guid — the grab body's required identity + the history-badge match key. */
    val guid: String = "",
    val indexerId: Int = 0,
    val indexer: String? = null,
    val title: String = "",
    val quality: ArrQuality? = null,
    val languages: List<ArrLanguage> = emptyList(),
    val size: Double? = null,
    val ageHours: Double? = null,
    val seeders: Int? = null,
    val leechers: Int? = null,
    val protocol: String? = null,
    val releaseGroup: String? = null,
    val customFormats: List<ArrCustomFormat> = emptyList(),
    val customFormatScore: Int = 0,
    val approved: Boolean = false,
    val temporarilyRejected: Boolean = false,
    val rejections: List<String> = emptyList(),
    val publishDate: String? = null,
    val downloadUrl: String? = null,
    val magnetUrl: String? = null,
    val infoUrl: String? = null,
    val edition: String? = null,
    // Sonarr-only extras.
    val fullSeason: Boolean = false,
    val seasonNumber: Int? = null,
    val episodeNumbers: List<Int> = emptyList(),
    @Serializable(with = MappedEpisodeInfoSerializer::class)
    val mappedEpisodeInfo: String? = null,
    // Radarr-only extras.
    val movieTitles: List<String> = emptyList(),
)

/**
 * The `POST /release` grab body — `guid` + `indexerId` are the required
 * identity; every other field is an optional refinement the adapters set
 * only when the caller supplied it (with `encodeDefaults = false` the absent
 * refinements stay off the wire byte-identically to a hand-built map).
 * `shouldOverride` + the identity fields (`movieId` on Radarr,
 * `seriesId` + `episodeIds` on Sonarr) + the release's own [quality] prefill
 * form the "grab anyway" arm for a rejected release.
 */
@Serializable
internal data class ArrReleaseGrabBody(
    val guid: String,
    val indexerId: Int,
    val quality: ArrQuality? = null,
    /**
     * Nullable-with-null-default (NOT emptyList): both services require a
     * non-null `Languages` on the override arm, and `encodeDefaults=false`
     * would omit an explicit empty list (it equals the emptyList default),
     * landing as null server-side. Null default + explicit list (even empty)
     * encodes faithfully.
     */
    val languages: List<ArrLanguage>? = null,
    /** Radarr's movie identity (required on the override arm). */
    val movieId: Int? = null,
    /** Sonarr's series identity (required on the override arm). */
    val seriesId: Int? = null,
    /** Sonarr's episode identity (episode releases on the override arm). */
    val episodeIds: List<Int>? = null,
    /** Sonarr's single-episode identity (the plain arm's fallback key). */
    val episodeId: Int? = null,
    val downloadClientId: Int? = null,
    val shouldOverride: Boolean? = null,
)

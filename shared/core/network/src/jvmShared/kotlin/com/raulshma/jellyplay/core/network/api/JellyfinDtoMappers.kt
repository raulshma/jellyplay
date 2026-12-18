package com.raulshma.jellyplay.core.network.api

import com.raulshma.jellyplay.core.model.ActivityLogEntry
import com.raulshma.jellyplay.core.model.ActivityLogSeverity
import com.raulshma.jellyplay.core.model.ChapterInfo
import com.raulshma.jellyplay.core.model.DeviceCapabilities
import com.raulshma.jellyplay.core.model.DeviceInfo
import com.raulshma.jellyplay.core.model.ManagedUser
import com.raulshma.jellyplay.core.model.ManagedUserPolicy
import com.raulshma.jellyplay.core.model.DvrSeriesTimer
import com.raulshma.jellyplay.core.model.DvrTimer
import com.raulshma.jellyplay.core.model.DvrTimerStatus
import com.raulshma.jellyplay.core.model.EpisodeStreamInfo
import com.raulshma.jellyplay.core.model.ImageBlurHashes
import com.raulshma.jellyplay.core.model.MediaImageTags
import com.raulshma.jellyplay.core.model.GuideInfo
import com.raulshma.jellyplay.core.model.ItemCounts
import com.raulshma.jellyplay.core.model.ItemQualityBadge
import com.raulshma.jellyplay.core.model.LiveTvChannel
import com.raulshma.jellyplay.core.model.LiveTvProgram
import com.raulshma.jellyplay.core.model.LiveTvRecording
import com.raulshma.jellyplay.core.model.LogFile
import com.raulshma.jellyplay.core.model.MediaDetail
import com.raulshma.jellyplay.core.model.MediaItem
import com.raulshma.jellyplay.core.model.MediaType
import com.raulshma.jellyplay.core.model.MediaSource
import com.raulshma.jellyplay.core.model.MediaSourceType
import com.raulshma.jellyplay.core.model.MediaStream
import com.raulshma.jellyplay.core.model.MissingEpisodeReason
import com.raulshma.jellyplay.core.model.PersonInfo
import com.raulshma.jellyplay.core.model.PlaylistEntriesPage
import com.raulshma.jellyplay.core.model.PlaylistEntry
import com.raulshma.jellyplay.core.model.ScheduledTaskInfo
import com.raulshma.jellyplay.core.model.SessionInfo
import com.raulshma.jellyplay.core.model.SessionNowPlayingItem
import com.raulshma.jellyplay.core.model.SessionPlayState
import com.raulshma.jellyplay.core.model.StreamType
import com.raulshma.jellyplay.core.model.TaskExecutionInfo
import com.raulshma.jellyplay.core.model.TaskState
import com.raulshma.jellyplay.core.model.TaskTriggerInfo
import com.raulshma.jellyplay.core.model.TrickplayInfo
import com.raulshma.jellyplay.core.network.library.parentalRatingAllowed
import com.raulshma.jellyplay.core.network.library.parseItemSortList as parseItemSortTokens
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.BaseItemDtoQueryResult
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.api.ImageType
import org.jellyfin.sdk.model.api.LocationType
import org.jellyfin.sdk.model.api.MediaSourceInfo
import org.jellyfin.sdk.model.api.MediaStreamType
import org.jellyfin.sdk.model.api.RecordingStatus
import org.jellyfin.sdk.model.api.TrickplayInfoDto
import org.jellyfin.sdk.model.serializer.toUUID
import org.jellyfin.sdk.model.DateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

// The two org.json WebSocket-payload parsers that used to live here
// (toScheduledTaskInfo / toActivityLogEntry + their private helpers) stay in
// the legacy Android shim (core/network/src/main/.../api/WsDtoMappers.kt):
// their consumers — the realtime channels — inject the Hilt-qualified
// @ApplicationScope CoroutineScope whose annotation lives in
// core:datastore shim, so the channels (and thus the org.json mappers)
// could not move into this module.

internal fun BaseItemDto.toMediaItem(now: DateTime = DateTime.now()) = MediaItem(
    id = id.toString(),
    name = name ?: "",
    originalTitle = originalTitle,
    overview = overview,
    mediaType = type?.toMediaType() ?: MediaType.UNKNOWN,
    year = productionYear,
    communityRating = communityRating?.toFloat(),
    officialRating = officialRating,
    runTimeTicks = runTimeTicks,
    playbackPositionTicks = userData?.playbackPositionTicks,
    isPlayed = userData?.played == true,
    isFavorite = userData?.isFavorite == true,
    // Server-computed width/height of the Primary image; drives the masonry
    // view's per-card height. Falls back to the poster 2:3 default when the
    // server omits it.
    posterAspectRatio = primaryImageAspectRatio?.toFloat()?.takeIf { it > 0f } ?: (2f / 3f),
    premiereDate = premiereDate?.toString(),
    genres = genres ?: emptyList(),
    studios = studios?.mapNotNull { it.name } ?: emptyList(),
    tags = tags ?: emptyList(),
    parentId = parentId?.toString(),
    seriesId = seriesId?.toString(),
    seasonId = seasonId?.toString() ?: (if (type == BaseItemKind.EPISODE) parentId?.toString() else null),
    seriesName = seriesName,
    seasonNumber = parentIndexNumber,
    episodeNumber = indexNumber,
    indexNumber = indexNumber,
    childCount = childCount,
    albumArtist = albumArtist,
    album = album,
    blurHashes = ImageBlurHashes(
        primary = imageBlurHashes?.get(ImageType.PRIMARY)?.values?.firstOrNull(),
        backdrop = imageBlurHashes?.get(ImageType.BACKDROP)?.values?.firstOrNull(),
    ),
    // Server image etags — the cache-buster half of every artwork URL (see
    // MediaImageTags). Tags ship in every item payload by default, so no
    // projection change is needed to carry them.
    imageTags = MediaImageTags(
        primary = imageTags?.get(ImageType.PRIMARY),
        backdrop = backdropImageTags?.firstOrNull(),
        logo = imageTags?.get(ImageType.LOGO),
        parentPrimary = parentPrimaryImageTag,
        parentThumb = parentThumbImageTag,
        seriesPrimary = seriesPrimaryImageTag,
        seriesThumb = seriesThumbImageTag,
        album = albumPrimaryImageTag,
    ),
    normalizationGain = normalizationGain,
    playCount = userData?.playCount ?: 0,
    lastPlayedDate = userData?.lastPlayedDate?.toString(),
    unplayedItemCount = userData?.unplayedItemCount,
    isVirtual = locationType == LocationType.VIRTUAL,
    missingReason = deriveMissingEpisodeReason(locationType, premiereDate, now),
    // Stream badges: derived from the item's own MediaStreams when the
    // fetch projected them (the per-season getEpisodes call); every listing
    // without sources (all-episodes, list projections, older servers) has an
    // empty/null mediaSources list → null info → the rows render nothing.
    episodeStreamInfo = mediaSources?.firstOrNull()?.mediaStreams
        ?.takeIf { it.isNotEmpty() }
        ?.let(::toEpisodeStreamInfo),
    // The NEW-badge input: the library-arrival timestamp, carried only where
    // the fetch projected DateCreated (the HOME_ROW_PROJECTION_FIELDS rows).
    dateCreatedEpochMs = dateCreated?.toEpochMillis(),
    // The quality badges: the same projected-streams source as the episode
    // stream info above — listings without MediaStreams map to null and the
    // cards render nothing.
    qualityBadges = mediaSources?.firstOrNull()?.mediaStreams
        ?.takeIf { it.isNotEmpty() }
        ?.let(::toQualityBadges),
    // The credited People, retained only where the fetch projected the
    // People field (getItemsByPerson's filmography rows) — every other
    // listing has a null list → empty → the person screen's role extraction
    // degrades to null. Same projection shape as toMediaDetail.
    people = (people?.map { person ->
        PersonInfo(
            id = person.id.toString(),
            name = person.name ?: "",
            role = person.role,
            type = person.type?.serialName ?: "",
            primaryImageTag = person.primaryImageTag,
        )
    } ?: emptyList()).distinctBy { it.id },
    // The trickplay sprite-sheet summary, carried only where the fetch
    // projected `Trickplay` (the HOME_ROW_PROJECTION_FIELDS resume/next-up
    // rows). The wire element is keyed by media-source id then width variant;
    // a row item previews one source, so the widest variant — toMediaDetail's
    // pick — is the one the preview requests. Listings without the field (and
    // older servers that never generate it) map to null.
    trickplayInfo = trickplay?.values
        ?.asSequence()
        ?.flatMap { it.values }
        ?.maxByOrNull { it.width ?: 0 }
        ?.toTrickplayInfo(),
    // The external-provider-id map, carried only where the fetch projected
    // `ProviderIds` (list projections include it via LIST_PROJECTION_FIELDS,
    // as do the detail projection and the getItemsWithUserData read the arr
    // auto-arm's match index pages). Any unprojected read maps to null — null
    // means "not projected", never "no ids".
    providerIds = providerIds.normalizedProviderIds(),
)

/**
 * The one ProviderIds normalization shared by [toMediaItem] and
 * [toMediaDetail]: keys lowercase (the `["tvdb"]` lookup grammar),
 * null-valued entries dropped. null in → null out ("not projected"); a
 * projected map that normalizes to empty stays empty ("no ids").
 */
private fun Map<String, String?>?.normalizedProviderIds(): Map<String, String>? =
    this?.mapNotNull { (k, v) -> v?.let { k.lowercase() to it } }?.toMap()

/**
 * Derives the episode rows' compact stream summary ([EpisodeStreamInfo])
 * from a projected [org.jellyfin.sdk.model.api.MediaStream] list. Pure so the
 * subtitle/channel-layout/language-count derivations have a direct test
 * surface (JellyfinDtoMappersTest).
 *
 *  - `hasSubtitles` — any SUBTITLE stream present.
 *  - `audioLayout` — from the best (most-channelled, ties → first) AUDIO
 *    stream: "Atmos" when its codec/profile/title advertise Dolby Atmos
 *    (the player's PlaybackMetadataRow detection), else the channel-count
 *    ladder the player already renders ("7.1" ≥ 8 ch, "5.1" ≥ 6 ch); stereo
 *    and below stay null (not badge-worthy on a row).
 *  - `audioLanguageCount` — distinct non-blank audio `language` codes,
 *    case-insensitively (language tags are case-insensitive per BCP-47, so
 *    a server mixing "eng"/"ENG" must not render as two languages).
 *
 * An empty stream list maps to null ("unknown") rather than a badge-less
 * info, so callers cannot distinguish "no subtitles" from "not fetched".
 */
internal fun toEpisodeStreamInfo(
    streams: List<org.jellyfin.sdk.model.api.MediaStream>,
): EpisodeStreamInfo? {
    if (streams.isEmpty()) return null
    val audio = streams.filter { it.type == MediaStreamType.AUDIO }
    val bestAudio = audio.maxByOrNull { it.channels ?: 0 }
    val audioLayout = when {
        hasAtmosAudio(streams) -> "Atmos"
        bestAudio == null -> null
        else -> when (val channels = bestAudio.channels ?: 0) {
            in 8..Int.MAX_VALUE -> "7.1"
            in 6..7 -> "5.1"
            else -> null
        }
    }
    return EpisodeStreamInfo(
        hasSubtitles = streams.any { it.type == MediaStreamType.SUBTITLE },
        audioLayout = audioLayout,
        audioLanguageCount = audio.mapNotNull { it.language?.trim()?.lowercase()?.takeIf(String::isNotEmpty) }
            .distinct()
            .size,
    )
}

/**
 * Derives [MissingEpisodeReason] from the wire `LocationType` + `PremiereDate`:
 * null for every non-virtual location; unaired when the premiere date is in
 * the future relative to [now]; absent file otherwise (including a missing or
 * unparseable premiere date). Kept pure so the unaired-vs-missing split has a
 * direct test surface.
 */
internal fun deriveMissingEpisodeReason(
    locationType: LocationType?,
    premiereDate: DateTime?,
    now: DateTime,
): MissingEpisodeReason? = when {
    locationType != LocationType.VIRTUAL -> null
    premiereDate != null && premiereDate.isAfter(now) -> MissingEpisodeReason.UNAIRED
    else -> MissingEpisodeReason.MISSING_FILE
}

/**
 * The SDK's deserialized [DateTime] is a system-zone `LocalDateTime` (see
 * [toIsoInstantString]) — re-attach the zone and read the epoch millis. The
 * The NEW-badge comparison is always stamp-vs-stamp from this same device
 * clock, so the system-zone anchoring is consistent on both sides.
 */
internal fun DateTime.toEpochMillis(): Long =
    atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

/**
 * Derives the cards' compact quality summary ([ItemQualityBadge]) from a
 * projected [org.jellyfin.sdk.model.api.MediaStream] list. Pure so the
 * resolution/codec/video-range ladder has a direct test surface
 * (JellyfinDtoMappersTest). The list is built in render-priority order — one
 * resolution tier first, then the format badges:
 *
 *  - resolution: 4K when the best video stream is ≥3800 wide or ≥2100 tall,
 *    else HD at ≥1900 wide, else SD — exactly one tier, always present (a
 *    video item always has a size);
 *  - Dolby Vision beats HDR (a DoVi-with-HDR10 stream is DV, never both):
 *    detected from the stream's range/range-type serials ("DoVi…"), its
 *    profile text, or the server's `VideoDoViTitle`;
 *  - HDR: the HDR* video-range types (`HDR10`, `HDR10Plus`), blocked to DV;
 *  - Atmos: the SAME detection [toEpisodeStreamInfo] uses (any audio
 *    stream's profile/title/display-title/codec text advertising it).
 *
 * A stream list with no VIDEO stream (music tracks, audio-only items) maps
 * to null — no resolution ladder exists for it. An empty list maps to null
 * too ("unknown"), same contract as [toEpisodeStreamInfo].
 */
internal fun toQualityBadges(
    streams: List<org.jellyfin.sdk.model.api.MediaStream>,
): List<ItemQualityBadge>? {
    if (streams.isEmpty()) return null
    val video = streams.firstOrNull { it.type == MediaStreamType.VIDEO } ?: return null

    val width = video.width ?: 0
    val height = video.height ?: 0
    val rangeTypeText = video.videoRangeType?.serialName?.lowercase()
    val rangeText = video.videoRange?.serialName?.lowercase()
    val profileText = video.profile?.lowercase().orEmpty()

    val badges = buildList {
        if (width >= FOUR_K_MIN_WIDTH || height >= FOUR_K_MIN_HEIGHT) add(ItemQualityBadge.FOUR_K)
        else if (width >= HD_MIN_WIDTH) add(ItemQualityBadge.HD)
        else add(ItemQualityBadge.SD)

        val isDoVi = rangeTypeText?.contains(DOVI_MARKER) == true ||
            rangeText?.contains(DOVI_MARKER) == true ||
            profileText.contains(DOVI_MARKER) ||
            profileText.contains(DOLBY_VISION_MARKER) ||
            !video.videoDoViTitle.isNullOrBlank()
        when {
            isDoVi -> add(ItemQualityBadge.DOLBY_VISION)
            // HDR* range types (HDR10 / HDR10Plus); the DoVi-with-HDR10
            // variants carry "dovi" in their serial and are blocked above.
            rangeTypeText?.contains(HDR_MARKER) == true || rangeText?.contains(HDR_MARKER) == true ->
                add(ItemQualityBadge.HDR)
        }
        // The Atmos detection is [toEpisodeStreamInfo]'s (any AUDIO stream's
        // profile/title/display-title/codec text advertising it) — one shared
        // predicate, not a copy.
        if (hasAtmosAudio(streams)) add(ItemQualityBadge.ATMOS)
    }
    return badges
}

/** The resolution/format ladder's thresholds — see [toQualityBadges]. */
private const val FOUR_K_MIN_WIDTH = 3800
private const val FOUR_K_MIN_HEIGHT = 2100
private const val HD_MIN_WIDTH = 1900
private const val DOVI_MARKER = "dovi"
private const val DOLBY_VISION_MARKER = "dolby vision"
private const val HDR_MARKER = "hdr"
private const val ATMOS_MARKER = "atmos"

/**
 * Whether any AUDIO stream's profile/title/display-title/codec text advertises
 * Dolby Atmos — ONE predicate for the two consumers ([toEpisodeStreamInfo]'s
 * audio layout and [toQualityBadges]'s badge), not a copied detection.
 */
private fun hasAtmosAudio(streams: List<org.jellyfin.sdk.model.api.MediaStream>): Boolean =
    streams.filter { it.type == MediaStreamType.AUDIO }.any { stream ->
        listOfNotNull(stream.profile, stream.title, stream.displayTitle, stream.codec)
            .joinToString(" ")
            .contains(ATMOS_MARKER, ignoreCase = true)
    }

/**
 * Maps a detail-projection [BaseItemDto] onto the domain [MediaDetail] —
 * formerly the ~60-line inline body of `LibraryApiClientImpl.getMediaDetail`
 * (this is the SDK-typed jvmShared twin,
 * same file as [toMediaItem]). `relatedItems` stays empty: similar items are
 * fetched separately (getSimilarItems) and merged by the caller.
 */
internal fun BaseItemDto.toMediaDetail() = MediaDetail(
    item = toMediaItem(),
    // Clear-logo tag for the "prefer logos" detail title. Poster/backdrop tags
    // stay unset here on purpose: the offline-sync baseline persists those from
    // this same type, and populating them mid-life would flip every downloaded
    // item to "images changed" on its first diff after this ships.
    logoImageTag = imageTags?.get(ImageType.LOGO)?.toString(),
    sortName = forcedSortName,
    customRating = customRating,
    criticRating = criticRating?.toFloat(),
    taglines = taglines ?: emptyList(),
    // Synced tags (the plugin's arr-tag / audio-language metadata tags) ride
    // the same clickable tag-chip row as user tags.
    tagItems = (tags ?: emptyList()).map { com.raulshma.jellyplay.core.model.TagInfo(name = it, id = it) },
    productionLocations = productionLocations ?: emptyList(),
    lockData = lockData ?: false,
    lockedFields = lockedFields?.map { it.toString() } ?: emptyList(),
    status = status?.toString(),
    airDays = airDays?.map { it.toString() } ?: emptyList(),
    airTime = airTime,
    displayOrder = displayOrder,
    preferredMetadataLanguage = preferredMetadataLanguage,
    preferredMetadataCountryCode = preferredMetadataCountryCode,
    dateCreated = dateCreated?.toString(),
    endDate = endDate?.toString(),
    canDelete = canDelete,
    people = (people?.map { person ->
        PersonInfo(
            id = person.id.toString(),
            name = person.name ?: "",
            role = person.role,
            type = person.type?.serialName ?: "",
            primaryImageTag = person.primaryImageTag,
        )
    } ?: emptyList()).distinctBy { it.id },
    relatedItems = emptyList(),
    chapters = chapters?.map { chapter ->
        ChapterInfo(
            name = chapter.name ?: "",
            startPositionTicks = chapter.startPositionTicks ?: 0L,
            imageDateModified = chapter.imageDateModified?.toString(),
            imageTag = chapter.imageTag,
        )
    } ?: emptyList(),
    mediaSources = mediaSources?.map { source ->
        source.toMediaSource(
            trickplayInfo = trickplay
                ?.get(source.id.toString())
                ?.values
                ?.maxByOrNull { it.width ?: 0 }
                ?.toTrickplayInfo(),
        )
    } ?: emptyList(),
    externalUrls = externalUrls?.map { url ->
        com.raulshma.jellyplay.core.model.ExternalUrl(
            name = url.name ?: "",
            url = url.url ?: "",
        )
    } ?: emptyList(),
    providerIds = providerIds.normalizedProviderIds() ?: emptyMap(),
    // Books have no MediaSources — path is their only format carrier;
    // progress is denested from UserData for detail-only surfaces.
    path = path,
    playbackPositionTicks = userData?.playbackPositionTicks ?: 0L,
    isPlayed = userData?.played == true,
)

/**
 * The standard tail of every library listing call: map the DTOs to
 * [MediaItem]s, parental-rated through the commonMain policy (the
 * caller-supplied max, e.g. `JellyfinApiEngine.currentMaxParentalRating`).
 *
 * Two folds over the former `map { toMediaItem() }.
 * filterByParentalRating(..)`: the parental predicate reads the DTO's
 * `officialRating` — the exact value [toMediaItem] carries through — so the
 * check folds into the map pass via [mapNotNull] (no intermediate filtered
 * list, and a filtered-out DTO never pays the mapping at all), and the
 * missing-episode clock read hoists to ONE `DateTime.now()` per list (the
 * `toLiveTvProgram` pattern) instead of one per mapped item.
 */
internal fun List<BaseItemDto>.toFilteredMediaItems(maxParentalRating: Int?): List<MediaItem> {
    val now = DateTime.now()
    return mapNotNull { dto ->
        if (parentalRatingAllowed(dto.officialRating, maxParentalRating)) {
            dto.toMediaItem(now)
        } else {
            null
        }
    }
}

/**
 * Maps a playlist-items query result into rich [PlaylistEntry] rows paired with
 * each server `playlistItemId` and [totalRecordCount], filtering by parental
 * rating with the same single-timestamp clock pass as [toFilteredMediaItems].
 * The page's own count is the server's, taken before that filter: a reader
 * steps by it, never by the rows the filter left.
 */
internal fun BaseItemDtoQueryResult.toPlaylistEntriesPage(maxParentalRating: Int?): PlaylistEntriesPage {
    val now = DateTime.now()
    val entries = items.mapNotNull { dto ->
        if (parentalRatingAllowed(dto.officialRating, maxParentalRating)) {
            PlaylistEntry(
                item = dto.toMediaItem(now),
                playlistItemId = dto.playlistItemId?.toString(),
            )
        } else {
            null
        }
    }
    return PlaylistEntriesPage(
        entries = entries,
        totalRecordCount = totalRecordCount,
        serverPageCount = items.size,
    )
}

internal fun BaseItemKind.toMediaType(): MediaType = when (this) {
    BaseItemKind.MOVIE -> MediaType.MOVIE
    BaseItemKind.SERIES -> MediaType.SERIES
    BaseItemKind.SEASON -> MediaType.SEASON
    BaseItemKind.EPISODE -> MediaType.EPISODE
    BaseItemKind.MUSIC_ALBUM -> MediaType.ALBUM
    BaseItemKind.AUDIO -> MediaType.AUDIO
    BaseItemKind.MUSIC_ARTIST -> MediaType.ARTIST
    BaseItemKind.MUSIC_VIDEO -> MediaType.MUSIC_VIDEO
    BaseItemKind.BOX_SET -> MediaType.COLLECTION
    BaseItemKind.PLAYLIST -> MediaType.PLAYLIST
    BaseItemKind.PHOTO -> MediaType.PHOTO
    BaseItemKind.PHOTO_ALBUM -> MediaType.PHOTO_FOLDER
    BaseItemKind.BOOK -> MediaType.BOOK
    // Container folders inside a library (books-library volume folders etc.);
    // the server has no book-specific folder kind — they serialize as "Folder".
    BaseItemKind.FOLDER -> MediaType.FOLDER
    // Audiobooks are audio files — they ride the audio player.
    BaseItemKind.AUDIO_BOOK -> MediaType.AUDIO
    BaseItemKind.LIVE_TV_CHANNEL, BaseItemKind.TV_CHANNEL -> MediaType.CHANNEL
    BaseItemKind.LIVE_TV_PROGRAM, BaseItemKind.TV_PROGRAM -> MediaType.LIVE_TV
    else -> MediaType.UNKNOWN
}

internal fun MediaType.toBaseItemKind(): BaseItemKind? = when (this) {
    MediaType.MOVIE -> BaseItemKind.MOVIE
    MediaType.SERIES -> BaseItemKind.SERIES
    MediaType.SEASON -> BaseItemKind.SEASON
    MediaType.EPISODE -> BaseItemKind.EPISODE
    MediaType.ALBUM -> BaseItemKind.MUSIC_ALBUM
    MediaType.AUDIO -> BaseItemKind.AUDIO
    MediaType.ARTIST -> BaseItemKind.MUSIC_ARTIST
    MediaType.MUSIC_VIDEO -> BaseItemKind.MUSIC_VIDEO
    MediaType.COLLECTION -> BaseItemKind.BOX_SET
    MediaType.PLAYLIST -> BaseItemKind.PLAYLIST
    MediaType.PHOTO -> BaseItemKind.PHOTO
    MediaType.PHOTO_FOLDER -> BaseItemKind.PHOTO_ALBUM
    MediaType.BOOK -> BaseItemKind.BOOK
    MediaType.FOLDER -> BaseItemKind.FOLDER
    MediaType.CHANNEL -> BaseItemKind.LIVE_TV_CHANNEL
    MediaType.LIVE_TV -> BaseItemKind.LIVE_TV_PROGRAM
    MediaType.MUSIC -> BaseItemKind.AUDIO
    MediaType.UNKNOWN -> null
}

internal fun TrickplayInfoDto.toTrickplayInfo() = TrickplayInfo(
    width = width ?: 320,
    height = height ?: 180,
    tileWidth = tileWidth ?: 10,
    tileHeight = tileHeight ?: 1,
    thumbnailCount = thumbnailCount ?: 0,
    interval = interval ?: 10_000,
    bandwidth = bandwidth ?: 0,
)

/**
 * Maps a Jellyfin [MediaSourceInfo] to the domain [MediaSource]. Shared by
 * the item-detail fetch ([LibraryApiClientImpl]) and the `PlaybackInfo`
 * fetch ([PlaybackApiClientImpl]) so the playability flags and stream list
 * are parsed identically. [trickplayInfo] is item-scoped so callers that
 * have it (detail) pass it in; [PlaybackInfo] callers pass `null`.
 */
internal fun MediaSourceInfo.toMediaSource(
    trickplayInfo: TrickplayInfo? = null,
) = MediaSource(
    id = id.toString(),
    name = name ?: "",
    type = type.toMediaSourceType(),
    container = container,
    size = size,
    bitrate = bitrate?.toLong(),
    runTimeTicks = runTimeTicks,
    supportsTranscoding = supportsTranscoding,
    supportsDirectStream = supportsDirectStream,
    supportsDirectPlay = supportsDirectPlay,
    transcodeUrl = transcodingUrl,
    liveStreamId = liveStreamId,
    requiresOpening = requiresOpening,
    path = path,
    mediaStreams = mediaStreams?.map { it.toMediaStream() } ?: emptyList(),
    trickplayInfo = trickplayInfo,
)

internal fun org.jellyfin.sdk.model.api.MediaStream.toMediaStream() = MediaStream(
    index = index,
    type = when (type) {
        MediaStreamType.VIDEO -> StreamType.VIDEO
        MediaStreamType.AUDIO -> StreamType.AUDIO
        MediaStreamType.SUBTITLE -> StreamType.SUBTITLE
        else -> StreamType.EMBEDDED_IMAGE
    },
    codec = codec,
    language = language,
    title = title,
    displayTitle = displayTitle,
    isDefault = isDefault,
    isForced = isForced,
    isHearingImpaired = isHearingImpaired,
    isExternal = isExternal,
    width = width,
    height = height,
    bitRate = bitRate?.toLong(),
    sampleRate = sampleRate,
    channels = channels,
    deliveryUrl = deliveryUrl,
    videoRange = videoRange?.serialName,
    videoRangeType = videoRangeType?.serialName,
    realFrameRate = realFrameRate,
    videoDoViTitle = videoDoViTitle,
)

/**
 * Maps the wire [org.jellyfin.sdk.model.api.MediaSourceType] onto the domain
 * [MediaSourceType] so the version pickers can label Grouping/Placeholder
 * sources. Unknown/absent degrades to DEFAULT (a playable file) — the safe
 * default the mapper used before the field was carried at all.
 */
internal fun org.jellyfin.sdk.model.api.MediaSourceType?.toMediaSourceType(): MediaSourceType =
    when (this) {
        org.jellyfin.sdk.model.api.MediaSourceType.GROUPING -> MediaSourceType.GROUPING
        org.jellyfin.sdk.model.api.MediaSourceType.PLACEHOLDER -> MediaSourceType.PLACEHOLDER
        else -> MediaSourceType.DEFAULT
    }

internal fun BaseItemDto.toLiveTvChannel() = LiveTvChannel(
    id = id.toString(),
    name = name ?: "",
    number = channelNumber,
    imageTag = imageTags?.get(ImageType.PRIMARY)?.toString(),
    currentProgram = currentProgram?.toLiveTvProgram(),
    mediaType = MediaType.CHANNEL,
    primaryBlurHash = imageBlurHashes?.get(ImageType.PRIMARY)?.values?.firstOrNull(),
)

internal fun BaseItemDto.toLiveTvProgram(now: DateTime = DateTime.now()) = LiveTvProgram(
    id = id.toString(),
    name = name ?: "",
    overview = overview,
    channelId = channelId?.toString() ?: "",
    channelName = channelName,
    startDate = startDate?.toIsoInstantString(),
    endDate = endDate?.toIsoInstantString(),
    durationTicks = runTimeTicks,
    episodeTitle = episodeTitle,
    officialRating = officialRating,
    isMovie = isMovie ?: false,
    isNews = isNews ?: false,
    isSports = isSports ?: false,
    isKids = isKids ?: false,
    isLive = isLive ?: false,
    isPremiere = isPremiere ?: false,
    isSeries = isSeries ?: false,
    isRepeat = isRepeat ?: false,
    hasAired = endDate?.isBefore(now) ?: false,
    indexNumber = indexNumber,
    parentIndexNumber = parentIndexNumber,
    imageTag = imageTags?.get(ImageType.PRIMARY)?.toString(),
    timerId = timerId?.toString(),
    seriesTimerId = seriesTimerId?.toString(),
)

internal fun BaseItemDto.toLiveTvRecording() = LiveTvRecording(
    id = id.toString(),
    name = name ?: "",
    overview = overview,
    channelId = channelId?.toString(),
    channelName = channelName,
    startDate = startDate?.toIsoInstantString(),
    endDate = endDate?.toIsoInstantString(),
    runTimeTicks = runTimeTicks,
    imageTag = imageTags?.get(ImageType.PRIMARY)?.toString(),
    seriesTimerId = seriesTimerId?.toString(),
    status = DvrTimerStatus.COMPLETED,
)

/**
 * Convert a Jellyfin SDK [DateTime] into a zone-carrying ISO-8601 string.
 *
 * The SDK serializes date-times as [ZonedDateTime] but deserializes them into
 * a [DateTime] (a `java.time.LocalDateTime` typealias on JVM) by shifting to
 * the system zone and dropping the offset — see
 * `DateTimeSerializer.deserialize`. A plain `.toString()` therefore emits a
 * bare `LocalDateTime` with no offset, which downstream consumers (e.g. the
 * EPG grid) would misread as UTC, shifting every program by the local offset
 * and dropping most outside the visible window.
 *
 * Re-attach the system zone here so callers get an unambiguous ISO instant
 * (`...Z` / `+HH:MM`) regardless of device timezone.
 */
internal fun DateTime.toIsoInstantString(): String =
    atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ISO_OFFSET_DATE_TIME)

internal fun org.jellyfin.sdk.model.api.TimerInfoDto.toDvrTimer() = DvrTimer(
    id = id?.toString() ?: java.util.UUID.randomUUID().toString(),
    programId = programId?.toString() ?: "",
    programName = name ?: "",
    channelId = channelId?.toString() ?: "",
    channelName = channelName ?: "",
    startDate = startDate?.toIsoInstantString(),
    endDate = endDate?.toIsoInstantString(),
    status = when (status) {
        RecordingStatus.NEW -> DvrTimerStatus.NEW
        RecordingStatus.IN_PROGRESS -> DvrTimerStatus.RECORDING
        RecordingStatus.COMPLETED -> DvrTimerStatus.COMPLETED
        RecordingStatus.CANCELLED -> DvrTimerStatus.CANCELLED
        else -> {
            val name = status?.serialName
            when (name) {
                "SCHEDULED" -> DvrTimerStatus.SCHEDULED
                "RECORDING" -> DvrTimerStatus.RECORDING
                "CONFLICT_OK" -> DvrTimerStatus.CONFLICT_OK
                "CONFLICT_NOT_OK" -> DvrTimerStatus.CONFLICT_NOT_OK
                else -> DvrTimerStatus.NEW
            }
        }
    },
    isPrePaddingRequired = isPrePaddingRequired ?: false,
    isPostPaddingRequired = isPostPaddingRequired ?: false,
    prePaddingSeconds = prePaddingSeconds ?: 0,
    postPaddingSeconds = postPaddingSeconds ?: 0,
    priority = priority ?: 0,
    seriesTimerId = seriesTimerId?.toString(),
)

internal fun org.jellyfin.sdk.model.api.SeriesTimerInfoDto.toDvrSeriesTimer() = DvrSeriesTimer(
    id = id?.toString() ?: java.util.UUID.randomUUID().toString(),
    name = name ?: "",
    channelId = channelId?.toString(),
    channelName = channelName,
    days = days?.map { it.serialName } ?: emptyList(),
    priority = priority ?: 0,
    recordAnyTime = recordAnyTime ?: true,
    recordAnyChannel = recordAnyChannel ?: true,
    keepUpTo = keepUpTo ?: 0,
)

internal fun org.jellyfin.sdk.model.api.TaskInfo.toTaskModel() = ScheduledTaskInfo(
    id = id?.toString() ?: "",
    key = key ?: "",
    name = name ?: "",
    state = when (state) {
        org.jellyfin.sdk.model.api.TaskState.RUNNING -> TaskState.RUNNING
        org.jellyfin.sdk.model.api.TaskState.CANCELLING -> TaskState.CANCELLING
        else -> TaskState.IDLE
    },
    isHidden = isHidden,
    isEnabled = true,
    triggers = triggers?.map { it.toTriggerModel() } ?: emptyList(),
    lastExecutionResult = lastExecutionResult?.toExecutionModel(),
    currentProgressPercentage = currentProgressPercentage,
    description = description,
    category = category,
)

internal fun org.jellyfin.sdk.model.api.TaskTriggerInfo.toTriggerModel() = TaskTriggerInfo(
    type = type.serialName,
    timeOfDayTicks = timeOfDayTicks,
    intervalTicks = intervalTicks,
    dayOfWeek = dayOfWeek?.serialName,
    maxRuntimeTicks = maxRuntimeTicks,
)

internal fun org.jellyfin.sdk.model.api.TaskResult.toExecutionModel() = TaskExecutionInfo(
    name = name ?: "",
    key = key ?: "",
    // The SDK strips the offset during deserialization (see toIsoInstantString),
    // so a plain .toString() yields a bare LocalDateTime that can't be parsed as
    // OffsetDateTime — re-attach the zone here.
    startTimeUtc = startTimeUtc.toIsoInstantString(),
    endTimeUtc = endTimeUtc.toIsoInstantString(),
    status = status.serialName,
    errorMessage = errorMessage,
)

/**
 * Maps the `/Items/Counts` DTO onto the domain [ItemCounts], deriving
 * `totalCount` as the sum of the seven per-library axes. Shared by the admin
 * dashboard (`AdminApiClientImpl.getItemCounts`) and the newsletter's library
 * stats (`MediaInfoApiClientImpl.getNewsletterData`).
 */
internal fun org.jellyfin.sdk.model.api.ItemCounts.toItemCounts() = ItemCounts(
    movieCount = movieCount.toLong(),
    seriesCount = seriesCount.toLong(),
    episodeCount = episodeCount.toLong(),
    albumCount = albumCount.toLong(),
    songCount = songCount.toLong(),
    musicVideoCount = musicVideoCount.toLong(),
    bookCount = bookCount.toLong(),
    totalCount = movieCount.toLong() + seriesCount.toLong() +
            episodeCount.toLong() + albumCount.toLong() +
            songCount.toLong() + musicVideoCount.toLong() +
            bookCount.toLong(),
)

internal fun org.jellyfin.sdk.model.api.DeviceInfoDto.toDeviceModel() = DeviceInfo(
    id = id?.toString() ?: "",
    name = name ?: "",
    customName = customName,
    appName = appName ?: "",
    appVersion = appVersion ?: "",
    lastUserName = lastUserName ?: "",
    lastUserId = lastUserId?.toString() ?: "",
    dateLastActivity = dateLastActivity?.toString() ?: "",
    iconUrl = iconUrl,
    capabilities = capabilities.let { it.toCapabilitiesModel() },
)

internal fun org.jellyfin.sdk.model.api.ClientCapabilitiesDto.toCapabilitiesModel() = DeviceCapabilities(
    playableMediaTypes = playableMediaTypes.map { it.serialName },
    supportedCommands = supportedCommands.map { it.serialName },
    supportsMediaControl = supportsMediaControl,
    supportsContentUploading = false,
)

internal fun org.jellyfin.sdk.model.api.LogFile.toLogFileModel() = LogFile(
    name = name,
    dateModified = dateModified.toString(),
    size = size,
    contentType = "text/plain",
)

internal fun org.jellyfin.sdk.model.api.ActivityLogEntry.toActivityModel() = ActivityLogEntry(
    id = id,
    name = name,
    type = type,
    userId = userId.toString(),
    overview = overview,
    shortOverview = shortOverview,
    itemId = itemId,
    date = date.toString(),
    severity = when (severity) {
        org.jellyfin.sdk.model.api.LogLevel.TRACE -> ActivityLogSeverity.TRACE
        org.jellyfin.sdk.model.api.LogLevel.DEBUG -> ActivityLogSeverity.DEBUG
        org.jellyfin.sdk.model.api.LogLevel.WARNING -> ActivityLogSeverity.WARNING
        org.jellyfin.sdk.model.api.LogLevel.ERROR -> ActivityLogSeverity.ERROR
        org.jellyfin.sdk.model.api.LogLevel.CRITICAL -> ActivityLogSeverity.FATAL
        else -> ActivityLogSeverity.INFORMATION
    },
)

internal fun org.jellyfin.sdk.model.api.SessionInfoDto.toSessionModel() = SessionInfo(
    id = id?.toString() ?: "",
    deviceId = deviceId ?: "",
    userId = userId.toString(),
    userName = userName ?: "",
    client = client ?: "",
    lastActivityDate = lastActivityDate.toString(),
    lastPlaybackCheckIn = lastPlaybackCheckIn?.toString(),
    deviceName = deviceName ?: "",
    deviceType = deviceType ?: "",
    nowPlayingItem = nowPlayingItem?.toSessionItemModel(),
    playState = playState?.toSessionPlayStateModel(),
    isActive = isActive,
    supportsRemoteControl = supportsRemoteControl,
)

internal fun BaseItemDto.toSessionItemModel() = SessionNowPlayingItem(
    id = id?.toString() ?: "",
    name = name ?: "",
    type = type.serialName,
    mediaType = mediaType?.serialName,
    runTimeTicks = runTimeTicks,
    primaryImageTag = imageTags?.entries?.firstOrNull { it.key == ImageType.PRIMARY }?.value ?: imageTags?.entries?.firstOrNull()?.value,
    seriesName = seriesName,
    backdropImageTag = backdropImageTags?.firstOrNull() ?: imageTags?.entries?.firstOrNull { it.key == ImageType.BACKDROP }?.value,
)

internal fun org.jellyfin.sdk.model.api.PlayerStateInfo.toSessionPlayStateModel() = SessionPlayState(
    positionTicks = positionTicks,
    isPaused = isPaused,
    isMuted = isMuted,
    volumeLevel = volumeLevel,
    repeatMode = repeatMode.serialName,
    playMethod = playMethod?.serialName,
)

internal fun parseItemKind(type: String): BaseItemKind? = when (type) {
    "Movie" -> BaseItemKind.MOVIE
    "Series" -> BaseItemKind.SERIES
    "Episode" -> BaseItemKind.EPISODE
    "Audio" -> BaseItemKind.AUDIO
    "MusicVideo" -> BaseItemKind.MUSIC_VIDEO
    "Book" -> BaseItemKind.BOOK
    "BoxSet" -> BaseItemKind.BOX_SET
    else -> null
}

/**
 * Parses a compound sort key ("ProductionYear,SortName") into SDK
 * [ItemSortBy] entries, delegating token parsing to the commonMain wire
 * ([parseItemSortTokens]) and resolving its serial names against the enum —
 * the canonical token table lives there,
 * so the two can never drift.
 */
internal fun parseItemSortList(sortBy: String): List<org.jellyfin.sdk.model.api.ItemSortBy> =
    parseItemSortTokens(sortBy).mapNotNull { serial ->
        org.jellyfin.sdk.model.api.ItemSortBy.entries.firstOrNull { it.serialName == serial }
    }

internal fun parseItemSortBy(sortBy: String): org.jellyfin.sdk.model.api.ItemSortBy? =
    parseItemSortList(sortBy).firstOrNull()

internal fun org.jellyfin.sdk.model.api.UserDto.toManagedUser() = ManagedUser(
    id = id.toString(),
    name = name ?: "",
    primaryImageTag = primaryImageTag,
    hasPassword = hasPassword,
    hasConfiguredPassword = hasConfiguredPassword,
    lastLoginDate = lastLoginDate?.toString(),
    lastActivityDate = lastActivityDate?.toString(),
    policy = policy?.toManagedPolicy() ?: ManagedUserPolicy(),
)

internal fun org.jellyfin.sdk.model.api.UserPolicy.toManagedPolicy() = ManagedUserPolicy(
    isAdministrator = isAdministrator,
    isHidden = isHidden,
    isDisabled = isDisabled,
    enableUserPreferenceAccess = enableUserPreferenceAccess,
    enableAllFolders = enableAllFolders,
    enabledFolders = (enabledFolders ?: emptyList()).map { it.toString() },
    enableMediaPlayback = enableMediaPlayback,
    enableAudioPlaybackTranscoding = enableAudioPlaybackTranscoding,
    enableVideoPlaybackTranscoding = enableVideoPlaybackTranscoding,
    enablePlaybackRemuxing = enablePlaybackRemuxing,
    enableContentDeletion = enableContentDeletion,
    enableContentDownloading = enableContentDownloading,
    enableLiveTvAccess = enableLiveTvAccess,
    enableLiveTvManagement = enableLiveTvManagement,
    enableRemoteControlOfOtherUsers = enableRemoteControlOfOtherUsers,
    enableRemoteAccess = enableRemoteAccess,
    maxParentalRating = maxParentalRating,
    maxParentalSubRating = maxParentalSubRating,
    maxActiveSessions = maxActiveSessions,
    loginAttemptsBeforeLockout = loginAttemptsBeforeLockout,
    enableCollectionManagement = enableCollectionManagement,
    enableSubtitleManagement = enableSubtitleManagement,
    forceRemoteSourceTranscoding = forceRemoteSourceTranscoding,
    enableSharedDeviceControl = enableSharedDeviceControl,
    remoteClientBitrateLimit = remoteClientBitrateLimit,
    syncPlayAccess = syncPlayAccess.toAppOption(),
    enableAllChannels = enableAllChannels,
    enabledChannels = (enabledChannels ?: emptyList()).map { it.toString() },
    enableAllDevices = enableAllDevices,
    enabledDevices = enabledDevices ?: emptyList(),
    enableContentDeletionFromFolders = enableContentDeletionFromFolders ?: emptyList(),
    blockUnratedItems = (blockUnratedItems ?: emptyList()).map { it.toAppOption() },
    allowedTags = allowedTags ?: emptyList(),
    blockedTags = blockedTags ?: emptyList(),
    accessSchedules = (accessSchedules ?: emptyList()).map { it.toAppSchedule() },
)

/**
 * Copies every editable [ManagedUserPolicy] field onto a full SDK
 * [UserPolicy], preserving bookkeeping fields (auth provider ids,
 * invalid-login count, etc.). [userId] is the target user's UUID,
 * required to reconstruct [AccessSchedule]s. Used by
 * [UserApiClientImpl.updateUserPolicy] so non-edited server state is never reset.
 */
internal fun org.jellyfin.sdk.model.api.UserPolicy.overlayWith(
    edited: ManagedUserPolicy,
    userId: String,
): org.jellyfin.sdk.model.api.UserPolicy = copy(
    isAdministrator = edited.isAdministrator,
    isHidden = edited.isHidden,
    isDisabled = edited.isDisabled,
    enableUserPreferenceAccess = edited.enableUserPreferenceAccess,
    enableAllFolders = edited.enableAllFolders,
    enabledFolders = edited.enabledFolders.map { it.toUUID() },
    enableMediaPlayback = edited.enableMediaPlayback,
    enableAudioPlaybackTranscoding = edited.enableAudioPlaybackTranscoding,
    enableVideoPlaybackTranscoding = edited.enableVideoPlaybackTranscoding,
    enablePlaybackRemuxing = edited.enablePlaybackRemuxing,
    enableContentDeletion = edited.enableContentDeletion,
    enableContentDownloading = edited.enableContentDownloading,
    enableLiveTvAccess = edited.enableLiveTvAccess,
    enableLiveTvManagement = edited.enableLiveTvManagement,
    enableRemoteControlOfOtherUsers = edited.enableRemoteControlOfOtherUsers,
    enableRemoteAccess = edited.enableRemoteAccess,
    maxParentalRating = edited.maxParentalRating,
    maxParentalSubRating = edited.maxParentalSubRating,
    maxActiveSessions = edited.maxActiveSessions,
    loginAttemptsBeforeLockout = edited.loginAttemptsBeforeLockout,
    enableCollectionManagement = edited.enableCollectionManagement,
    enableSubtitleManagement = edited.enableSubtitleManagement,
    forceRemoteSourceTranscoding = edited.forceRemoteSourceTranscoding,
    enableSharedDeviceControl = edited.enableSharedDeviceControl,
    remoteClientBitrateLimit = edited.remoteClientBitrateLimit,
    syncPlayAccess = edited.syncPlayAccess.toSdk(),
    enableAllChannels = edited.enableAllChannels,
    enabledChannels = edited.enabledChannels.map { it.toUUID() },
    enableAllDevices = edited.enableAllDevices,
    enabledDevices = edited.enabledDevices,
    enableContentDeletionFromFolders = edited.enableContentDeletionFromFolders,
    blockUnratedItems = edited.blockUnratedItems.map { it.toSdk() },
    allowedTags = edited.allowedTags,
    blockedTags = edited.blockedTags,
    accessSchedules = edited.accessSchedules.map { it.toSdk(userId.toUUID()) },
)

// --- SDK ↔ app enum/model mappers for the extended policy fields ---

private fun org.jellyfin.sdk.model.api.SyncPlayUserAccessType.toAppOption() = when (this) {
    org.jellyfin.sdk.model.api.SyncPlayUserAccessType.CREATE_AND_JOIN_GROUPS ->
        com.raulshma.jellyplay.core.model.SyncPlayAccessOption.CREATE_AND_JOIN
    org.jellyfin.sdk.model.api.SyncPlayUserAccessType.JOIN_GROUPS ->
        com.raulshma.jellyplay.core.model.SyncPlayAccessOption.JOIN_ONLY
    org.jellyfin.sdk.model.api.SyncPlayUserAccessType.NONE ->
        com.raulshma.jellyplay.core.model.SyncPlayAccessOption.NONE
}

private fun com.raulshma.jellyplay.core.model.SyncPlayAccessOption.toSdk() =
    when (this) {
        com.raulshma.jellyplay.core.model.SyncPlayAccessOption.CREATE_AND_JOIN ->
            org.jellyfin.sdk.model.api.SyncPlayUserAccessType.CREATE_AND_JOIN_GROUPS
        com.raulshma.jellyplay.core.model.SyncPlayAccessOption.JOIN_ONLY ->
            org.jellyfin.sdk.model.api.SyncPlayUserAccessType.JOIN_GROUPS
        com.raulshma.jellyplay.core.model.SyncPlayAccessOption.NONE ->
            org.jellyfin.sdk.model.api.SyncPlayUserAccessType.NONE
    }

private fun org.jellyfin.sdk.model.api.UnratedItem.toAppOption():
    com.raulshma.jellyplay.core.model.UnratedItemOption = when (this) {
    org.jellyfin.sdk.model.api.UnratedItem.BOOK -> com.raulshma.jellyplay.core.model.UnratedItemOption.BOOK
    org.jellyfin.sdk.model.api.UnratedItem.CHANNEL_CONTENT -> com.raulshma.jellyplay.core.model.UnratedItemOption.CHANNEL_CONTENT
    org.jellyfin.sdk.model.api.UnratedItem.LIVE_TV_CHANNEL -> com.raulshma.jellyplay.core.model.UnratedItemOption.LIVE_TV_CHANNEL
    org.jellyfin.sdk.model.api.UnratedItem.MOVIE -> com.raulshma.jellyplay.core.model.UnratedItemOption.MOVIE
    org.jellyfin.sdk.model.api.UnratedItem.MUSIC -> com.raulshma.jellyplay.core.model.UnratedItemOption.MUSIC
    org.jellyfin.sdk.model.api.UnratedItem.TRAILER -> com.raulshma.jellyplay.core.model.UnratedItemOption.TRAILER
    org.jellyfin.sdk.model.api.UnratedItem.SERIES -> com.raulshma.jellyplay.core.model.UnratedItemOption.SERIES
    // LIVE_TV_PROGRAM / OTHER are not exposed in the app UI; map to a safe default.
    else -> com.raulshma.jellyplay.core.model.UnratedItemOption.MOVIE
}

private fun com.raulshma.jellyplay.core.model.UnratedItemOption.toSdk(): org.jellyfin.sdk.model.api.UnratedItem =
    when (this) {
        com.raulshma.jellyplay.core.model.UnratedItemOption.BOOK -> org.jellyfin.sdk.model.api.UnratedItem.BOOK
        com.raulshma.jellyplay.core.model.UnratedItemOption.CHANNEL_CONTENT -> org.jellyfin.sdk.model.api.UnratedItem.CHANNEL_CONTENT
        com.raulshma.jellyplay.core.model.UnratedItemOption.LIVE_TV_CHANNEL -> org.jellyfin.sdk.model.api.UnratedItem.LIVE_TV_CHANNEL
        com.raulshma.jellyplay.core.model.UnratedItemOption.MOVIE -> org.jellyfin.sdk.model.api.UnratedItem.MOVIE
        com.raulshma.jellyplay.core.model.UnratedItemOption.MUSIC -> org.jellyfin.sdk.model.api.UnratedItem.MUSIC
        com.raulshma.jellyplay.core.model.UnratedItemOption.TRAILER -> org.jellyfin.sdk.model.api.UnratedItem.TRAILER
        com.raulshma.jellyplay.core.model.UnratedItemOption.SERIES -> org.jellyfin.sdk.model.api.UnratedItem.SERIES
    }

private fun org.jellyfin.sdk.model.api.AccessSchedule.toAppSchedule() =
    com.raulshma.jellyplay.core.model.UserAccessSchedule(
        id = id,
        dayOfWeek = dayOfWeek.serialName,
        startHour = startHour,
        endHour = endHour,
    )

private fun com.raulshma.jellyplay.core.model.UserAccessSchedule.toSdk(
    userId: org.jellyfin.sdk.model.UUID,
) = org.jellyfin.sdk.model.api.AccessSchedule(
    id = id,
    userId = userId,
    dayOfWeek = org.jellyfin.sdk.model.api.DynamicDayOfWeek.fromName(dayOfWeek),
    startHour = startHour,
    endHour = endHour,
)

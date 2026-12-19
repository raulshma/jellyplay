package com.raulshma.jellyplay.core.model.deeplink

import com.raulshma.jellyplay.core.model.normalizeItemIdGuid

/**
 * Canonical grammar for the app's deep links. Pure Kotlin — no Android
 * imports — so every module that emits a link (notifications, TV Watch Next,
 * share sheet) and the :app / desktop routers build/parse through this single
 * source of truth instead of private string literals.
 *
 * Shapes:
 *   jellyplay://media/{itemId}
 *   jellyplay://play/{itemId}?t={seconds}&ticks={ticks}
 *   jellyplay://audio/{itemId}
 *   jellyplay://person/{personId}
 *   jellyplay://collection/{collectionId}
 *   jellyplay://newsletter/{section}
 *   jellyplay://seerr/{tmdbId}/{mediaType}   (mediaType may also ride as
 *                                             ?type= or default to movie at
 *                                             parse time)
 *   jellyplay://seerr/discover/{mediaType}   (or ?type=)
 *   jellyplay://search?q={query}             (or ?query=, query optional)
 *   jellyplay://settings|downloads|library|requests|upcoming|calendar|favorites|livetv
 *   jellyplay://channel/{channelId}
 *   jellyplay://syncplay/{groupId}           (Discord Rich Presence Join secret)
 *   https://{HOST_WEB}/{PATH_PREFIX}/{...}   (https mirror of the same paths)
 *
 * Builders and parsers round-trip; the emitted strings are byte-identical to
 * the literals this grammar replaced.
 */
object DeepLinkGrammar {

    // --- URL furniture ---
    const val SCHEME_CUSTOM = "jellyplay"
    const val SCHEME_HTTPS = "https"
    const val HOST_WEB = "raulshma.github.io"

    /** First path segment of the https mirror, e.g. https://{HOST_WEB}/jellyplay/... */
    const val PATH_PREFIX = "jellyplay"

    // --- destinations ---
    const val HOST_MEDIA = "media"
    const val HOST_PLAY = "play"
    const val HOST_AUDIO = "audio"
    const val HOST_PERSON = "person"
    const val HOST_COLLECTION = "collection"
    const val HOST_NEWSLETTER = "newsletter"
    const val HOST_SEERR = "seerr"
    const val HOST_SEARCH = "search"
    const val HOST_SETTINGS = "settings"
    const val HOST_DOWNLOADS = "downloads"
    const val HOST_LIBRARY = "library"
    const val HOST_REQUESTS = "requests"
    const val HOST_UPCOMING = "upcoming"
    const val HOST_CALENDAR = "calendar"
    const val HOST_FAVORITES = "favorites"
    const val HOST_LIVETV = "livetv"
    const val HOST_CHANNEL = "channel"

    /**
     * The SyncPlay join payload (feature 4.2): `jellyplay://syncplay/{groupId}`.
     * Carried as the Discord Rich Presence activity's Join secret; the shell's
     * join handler decodes it back to the group id and calls
     * `syncPlayManager.joinGroup(groupId)`. Custom-scheme only — the https
     * mirror does not carry it (a watch-party invite only means something
     * inside the app's SyncPlay context).
     */
    const val HOST_SYNCPLAY = "syncplay"

    val supportedHosts: Set<String> = setOf(
        HOST_MEDIA,
        HOST_PLAY,
        HOST_AUDIO,
        HOST_PERSON,
        HOST_COLLECTION,
        HOST_NEWSLETTER,
        HOST_SEERR,
        // Top-level & modal destinations reachable via deep link
        HOST_SEARCH,
        HOST_SETTINGS,
        HOST_DOWNLOADS,
        HOST_LIBRARY,
        HOST_REQUESTS,
        HOST_UPCOMING,
        HOST_CALENDAR,
        HOST_FAVORITES,
        HOST_LIVETV,
        HOST_CHANNEL,
        HOST_SYNCPLAY,
    )

    const val NEWSLETTER_SECTION_CONTINUE_WATCHING = "CONTINUE_WATCHING"

    const val SEERR_DISCOVER_SEGMENT = "discover"
    const val SEERR_TYPE_QUERY_PARAM = "type"
    const val SEERR_DEFAULT_MEDIA_TYPE = "movie"

    const val SEARCH_QUERY_PARAM = "q"
    const val SEARCH_QUERY_ALT_PARAM = "query"

    const val PLAY_SECONDS_QUERY_PARAM = "t"
    const val PLAY_TICKS_QUERY_PARAM = "ticks"
    private const val TICKS_PER_SECOND = 10_000_000L

    /**
     * Intent extra carrying an immutable same-package `PendingIntent` proof on
     * Android so internal widgets and notifications continue to open even when
     * external deep links are disabled in Security settings.
     */
    const val EXTRA_INTERNAL_PROOF = "com.raulshma.jellyplay.extra.INTERNAL_DEEP_LINK_PROOF"

    /**
     * Dedicated Intent action used by Android TV Watch Next items (where
     * `WatchNextProgram` serializes intents via `URI_INTENT_SCHEME` and strips
     * `Parcelable` extras). Paired with an explicit `MainActivity` component.
     * Routing vocabulary only — NOT origin proof: the deep-link handler gates
     * it like any external `ACTION_VIEW` (any app can set the action string),
     * so TV Watch Next stops navigating while the user has disabled external
     * deep links in Security settings.
     */
    const val ACTION_INTERNAL_WATCH_NEXT = "com.raulshma.jellyplay.internal.WATCH_NEXT"

    // --- builders ---

    /** jellyplay://media/{itemId} */
    fun mediaLink(itemId: String): String = "$SCHEME_CUSTOM://$HOST_MEDIA/$itemId"

    /** https://{HOST_WEB}/{PATH_PREFIX}/media/{itemId} */
    fun webMediaLink(itemId: String): String =
        "$SCHEME_HTTPS://$HOST_WEB/$PATH_PREFIX/$HOST_MEDIA/$itemId"

    /** jellyplay://play/{itemId} or jellyplay://play/{itemId}?ticks={startPositionTicks} */
    fun playLink(itemId: String, startPositionTicks: Long = 0L): String {
        val base = "$SCHEME_CUSTOM://$HOST_PLAY/$itemId"
        return if (startPositionTicks > 0L) "$base?$PLAY_TICKS_QUERY_PARAM=$startPositionTicks" else base
    }

    /** jellyplay://audio/{itemId} */
    fun audioLink(itemId: String): String = "$SCHEME_CUSTOM://$HOST_AUDIO/$itemId"

    /** jellyplay://person/{personId} */
    fun personLink(personId: String): String = "$SCHEME_CUSTOM://$HOST_PERSON/$personId"

    /** jellyplay://collection/{collectionId} */
    fun collectionLink(collectionId: String): String = "$SCHEME_CUSTOM://$HOST_COLLECTION/$collectionId"

    /** jellyplay://newsletter/{section} */
    fun newsletterSectionLink(section: String): String =
        "$SCHEME_CUSTOM://$HOST_NEWSLETTER/$section"

    fun continueWatchingLink(): String =
        newsletterSectionLink(NEWSLETTER_SECTION_CONTINUE_WATCHING)

    /** jellyplay://seerr/{tmdbId}/{mediaType} */
    fun seerrLink(tmdbId: Int, mediaType: String): String =
        "$SCHEME_CUSTOM://$HOST_SEERR/$tmdbId/$mediaType"

    /** https://{HOST_WEB}/{PATH_PREFIX}/seerr/{tmdbId}/{mediaType} */
    fun webSeerrLink(tmdbId: Int, mediaType: String): String =
        "$SCHEME_HTTPS://$HOST_WEB/$PATH_PREFIX/$HOST_SEERR/$tmdbId/$mediaType"

    /** jellyplay://seerr/discover/{mediaType} */
    fun seerrDiscoverLink(mediaType: String = SEERR_DEFAULT_MEDIA_TYPE): String =
        "$SCHEME_CUSTOM://$HOST_SEERR/$SEERR_DISCOVER_SEGMENT/$mediaType"

    /** jellyplay://search or jellyplay://search?q={encodedQuery} */
    fun searchLink(query: String? = null): String {
        val clean = query?.trim()?.takeIf { it.isNotEmpty() } ?: return "$SCHEME_CUSTOM://$HOST_SEARCH"
        return "$SCHEME_CUSTOM://$HOST_SEARCH?$SEARCH_QUERY_PARAM=${encodeQueryComponent(clean)}"
    }

    /** https://{HOST_WEB}/{PATH_PREFIX}/search or .../search?q={encodedQuery} */
    fun webSearchLink(query: String? = null): String {
        val base = "$SCHEME_HTTPS://$HOST_WEB/$PATH_PREFIX/$HOST_SEARCH"
        val clean = query?.trim()?.takeIf { it.isNotEmpty() } ?: return base
        return "$base?$SEARCH_QUERY_PARAM=${encodeQueryComponent(clean)}"
    }

    /** Argument-less top-level / modal destinations. */
    fun settingsLink(): String = "$SCHEME_CUSTOM://$HOST_SETTINGS"
    fun downloadsLink(): String = "$SCHEME_CUSTOM://$HOST_DOWNLOADS"
    fun libraryLink(): String = "$SCHEME_CUSTOM://$HOST_LIBRARY"
    fun requestsLink(): String = "$SCHEME_CUSTOM://$HOST_REQUESTS"
    fun upcomingLink(): String = "$SCHEME_CUSTOM://$HOST_UPCOMING"
    fun favoritesLink(): String = "$SCHEME_CUSTOM://$HOST_FAVORITES"
    fun liveTvLink(): String = "$SCHEME_CUSTOM://$HOST_LIVETV"

    /** jellyplay://channel/{channelId} */
    fun channelLink(channelId: String): String = "$SCHEME_CUSTOM://$HOST_CHANNEL/$channelId"

    /** jellyplay://syncplay/{groupId} — the Discord Rich Presence Join secret payload. */
    fun syncPlayJoinLink(groupId: String): String = "$SCHEME_CUSTOM://$HOST_SYNCPLAY/$groupId"

    // --- parsing ---

    // Detail and Up Next compare IDs with the SDK's lowercase, dashed UUIDs.
    // Keep opaque IDs (including non-Jellyfin links) unchanged.
    fun canonicalItemId(id: String): String = normalizeItemIdGuid(id)?.lowercase() ?: id

    /**
     * Parses a custom-scheme link from its encoded path and query. Raw path
     * segments and query pairs are split before UTF-8 decoding, so an encoded
     * slash (`%2F`) stays inside its segment and a literal `+` stays literal.
     * Malformed escapes or invalid UTF-8 reject the link without throwing.
     */
    fun parseEncodedCustom(
        host: String?,
        encodedPath: String?,
        encodedQuery: String?,
    ): DeepLinkTarget? {
        val pathSegments = decodePathSegments(encodedPath) ?: return null
        val queryParameters = decodeQueryParameters(encodedQuery) ?: return null
        return parseCustom(host, pathSegments, queryParameters)
    }

    /**
     * Parses an https-mirror link from its encoded path and query (the caller
     * still verifies the host is [HOST_WEB]). Uses the same single-decode
     * path/query rules as [parseEncodedCustom].
     */
    fun parseEncodedWeb(
        encodedPath: String?,
        encodedQuery: String?,
    ): DeepLinkTarget? {
        val pathSegments = decodePathSegments(encodedPath) ?: return null
        val queryParameters = decodeQueryParameters(encodedQuery) ?: return null
        return parseWeb(pathSegments, queryParameters)
    }

    /**
     * Parses a custom-scheme link from its already-decoded parts: [host],
     * [pathSegments] and decoded [queryParameters]. Production callers hand
     * raw encoded parts to [parseEncodedCustom] instead.
     */
    fun parseCustom(
        host: String?,
        pathSegments: List<String>,
        queryParameters: Map<String, String> = emptyMap(),
    ): DeepLinkTarget? {
        val normalizedHost = host?.lowercase() ?: return null
        if (normalizedHost !in supportedHosts) return null
        return when (normalizedHost) {
            HOST_MEDIA -> pathSegments.firstOrNull()
                ?.takeIf { it.isNotBlank() }
                ?.let { DeepLinkTarget.MediaDetail(canonicalItemId(it)) }
            HOST_PLAY -> {
                val itemId = pathSegments.firstOrNull()?.takeIf { it.isNotBlank() } ?: return null
                DeepLinkTarget.VideoPlayer(canonicalItemId(itemId), parseStartPositionTicks(queryParameters))
            }
            HOST_AUDIO -> pathSegments.firstOrNull()
                ?.takeIf { it.isNotBlank() }
                ?.let(DeepLinkTarget::AudioPlayer)
            HOST_PERSON -> pathSegments.firstOrNull()
                ?.takeIf { it.isNotBlank() }
                ?.let(DeepLinkTarget::PersonDetail)
            HOST_COLLECTION -> pathSegments.firstOrNull()
                ?.takeIf { it.isNotBlank() }
                ?.let(DeepLinkTarget::CollectionDetail)
            HOST_NEWSLETTER -> pathSegments.firstOrNull()
                ?.takeIf { it.isNotBlank() }
                ?.let(DeepLinkTarget::NewsletterSection)
            HOST_SEERR -> parseSeerrSegments(pathSegments, queryParameters)
            HOST_SEARCH -> DeepLinkTarget.Search(extractSearchQuery(queryParameters))
            HOST_SETTINGS -> DeepLinkTarget.Settings
            HOST_DOWNLOADS -> DeepLinkTarget.Downloads
            HOST_LIBRARY -> DeepLinkTarget.Library
            HOST_REQUESTS -> DeepLinkTarget.Requests
            HOST_UPCOMING, HOST_CALENDAR -> DeepLinkTarget.UpcomingCalendar
            HOST_FAVORITES -> DeepLinkTarget.Favorites
            HOST_LIVETV -> DeepLinkTarget.LiveTv
            HOST_CHANNEL -> pathSegments.firstOrNull()
                ?.takeIf { it.isNotBlank() }
                ?.let(DeepLinkTarget::ChannelDetail)
            HOST_SYNCPLAY -> pathSegments.firstOrNull()
                ?.takeIf { it.isNotBlank() }
                ?.let(DeepLinkTarget::SyncPlayJoin)
            else -> null
        }
    }

    /**
     * Parses an https-mirror link from its path segments; the caller must first
     * verify the host is [HOST_WEB]. Only [PATH_PREFIX] + destination type are
     * required: legacy item-bearing routes (`media`/`newsletter`) keep the
     * pinned absent-segment → empty-string behavior, while typed/parameterized
     * routes (`seerr`, `search`, `play`, …) parse their trailing segments and
     * [queryParameters].
     */
    fun parseWeb(
        pathSegments: List<String>,
        queryParameters: Map<String, String> = emptyMap(),
    ): DeepLinkTarget? {
        if (pathSegments.firstOrNull() != PATH_PREFIX) return null
        val type = pathSegments.getOrNull(1)?.lowercase() ?: return null
        val tail = pathSegments.drop(2)
        val itemId = tail.firstOrNull()
        return routeForPath(type, itemId ?: "", tail, queryParameters)
    }

    private fun routeForPath(
        type: String,
        itemId: String,
        tail: List<String>,
        queryParameters: Map<String, String>,
    ): DeepLinkTarget? = when (type) {
        HOST_MEDIA -> DeepLinkTarget.MediaDetail(canonicalItemId(itemId))
        HOST_NEWSLETTER -> DeepLinkTarget.NewsletterSection(itemId)
        HOST_PLAY -> itemId.takeIf { it.isNotBlank() }?.let {
            DeepLinkTarget.VideoPlayer(canonicalItemId(it), parseStartPositionTicks(queryParameters))
        }
        HOST_AUDIO -> itemId.takeIf { it.isNotBlank() }?.let(DeepLinkTarget::AudioPlayer)
        HOST_PERSON -> itemId.takeIf { it.isNotBlank() }?.let(DeepLinkTarget::PersonDetail)
        HOST_COLLECTION -> itemId.takeIf { it.isNotBlank() }?.let(DeepLinkTarget::CollectionDetail)
        HOST_SEERR -> parseSeerrSegments(tail, queryParameters)
        HOST_SEARCH -> DeepLinkTarget.Search(extractSearchQuery(queryParameters))
        HOST_SETTINGS -> DeepLinkTarget.Settings
        HOST_DOWNLOADS -> DeepLinkTarget.Downloads
        HOST_LIBRARY -> DeepLinkTarget.Library
        HOST_REQUESTS -> DeepLinkTarget.Requests
        HOST_UPCOMING, HOST_CALENDAR -> DeepLinkTarget.UpcomingCalendar
        HOST_FAVORITES -> DeepLinkTarget.Favorites
        HOST_LIVETV -> DeepLinkTarget.LiveTv
        HOST_CHANNEL -> itemId.takeIf { it.isNotBlank() }?.let(DeepLinkTarget::ChannelDetail)
        else -> null
    }

    private fun parseSeerrSegments(
        segments: List<String>,
        queryParameters: Map<String, String>,
    ): DeepLinkTarget? {
        val first = segments.getOrNull(0) ?: return null
        if (first.equals(SEERR_DISCOVER_SEGMENT, ignoreCase = true)) {
            val mediaType = segments.getOrNull(1)?.takeIf { it.isNotBlank() }
                ?: queryParameters[SEERR_TYPE_QUERY_PARAM]?.takeIf { it.isNotBlank() }
                ?: SEERR_DEFAULT_MEDIA_TYPE
            return DeepLinkTarget.SeerrDiscover(mediaType)
        }
        val tmdbId = first.toIntOrNull()?.takeIf { it > 0 } ?: return null
        val mediaType = segments.getOrNull(1)?.takeIf { it.isNotBlank() }
            ?: queryParameters[SEERR_TYPE_QUERY_PARAM]?.takeIf { it.isNotBlank() }
            ?: SEERR_DEFAULT_MEDIA_TYPE
        return DeepLinkTarget.SeerrDetail(tmdbId, mediaType)
    }

    private fun extractSearchQuery(queryParameters: Map<String, String>): String? =
        (queryParameters[SEARCH_QUERY_PARAM] ?: queryParameters[SEARCH_QUERY_ALT_PARAM])
            ?.trim()
            ?.takeIf { it.isNotEmpty() }

    private fun parseStartPositionTicks(queryParameters: Map<String, String>): Long {
        val rawTicks = queryParameters[PLAY_TICKS_QUERY_PARAM]?.toLongOrNull()
        if (rawTicks != null) return rawTicks.coerceAtLeast(0L)
        val rawSeconds = queryParameters[PLAY_SECONDS_QUERY_PARAM]?.toLongOrNull()
        if (rawSeconds != null) {
            return rawSeconds.coerceAtLeast(0L).let { seconds ->
                if (seconds > Long.MAX_VALUE / TICKS_PER_SECOND) Long.MAX_VALUE else seconds * TICKS_PER_SECOND
            }
        }
        return 0L
    }

    private fun decodePathSegments(encodedPath: String?): List<String>? {
        if (encodedPath.isNullOrEmpty()) return emptyList()
        val segments = ArrayList<String>()
        for (rawSegment in encodedPath.split('/')) {
            if (rawSegment.isEmpty()) continue
            segments += decodePercentComponent(rawSegment) ?: return null
        }
        return segments
    }

    private fun decodeQueryParameters(encodedQuery: String?): Map<String, String>? {
        if (encodedQuery.isNullOrEmpty()) return emptyMap()
        val parameters = LinkedHashMap<String, String>()
        for (pair in encodedQuery.split('&')) {
            if (pair.isEmpty()) continue
            val separator = pair.indexOf('=')
            val rawName = if (separator >= 0) pair.substring(0, separator) else pair
            if (rawName.isEmpty()) continue
            val rawValue = if (separator >= 0) pair.substring(separator + 1) else ""
            val name = decodePercentComponent(rawName) ?: return null
            val value = decodePercentComponent(rawValue) ?: return null
            if (name !in parameters) parameters[name] = value
        }
        return parameters
    }

    private fun decodePercentComponent(raw: String): String? {
        if ('%' !in raw) return raw
        val bytes = ArrayList<Byte>(raw.length)
        var index = 0
        while (index < raw.length) {
            if (raw[index] == '%') {
                if (index + 2 >= raw.length) return null
                val high = hexDigit(raw[index + 1]) ?: return null
                val low = hexDigit(raw[index + 2]) ?: return null
                bytes += ((high shl 4) or low).toByte()
                index += 3
            } else {
                val start = index
                while (index < raw.length && raw[index] != '%') index++
                for (byte in raw.substring(start, index).encodeToByteArray()) bytes += byte
            }
        }
        return try {
            bytes.toByteArray().decodeToString(throwOnInvalidSequence = true)
        } catch (_: Exception) {
            null
        }
    }

    private fun hexDigit(char: Char): Int? = when (char) {
        in '0'..'9' -> char - '0'
        in 'a'..'f' -> char - 'a' + 10
        in 'A'..'F' -> char - 'A' + 10
        else -> null
    }

    /** RFC 3986 percent-encoding for UTF-8 query components (no java.net dependency). */
    internal fun encodeQueryComponent(value: String): String {
        val bytes = value.encodeToByteArray()
        return buildString(bytes.size) {
            for (byte in bytes) {
                val c = byte.toInt() and 0xFF
                val isUnreserved =
                    (c in 'a'.code..'z'.code) ||
                        (c in 'A'.code..'Z'.code) ||
                        (c in '0'.code..'9'.code) ||
                        c == '-'.code || c == '_'.code || c == '.'.code || c == '~'.code
                if (isUnreserved) {
                    append(c.toChar())
                } else {
                    append('%')
                    append(HEX_DIGITS[c ushr 4])
                    append(HEX_DIGITS[c and 0x0F])
                }
            }
        }
    }

    private const val HEX_DIGITS = "0123456789ABCDEF"
}

/** Destination carried by a deep link, independent of any navigation type. */
sealed class DeepLinkTarget {
    data class MediaDetail(val itemId: String) : DeepLinkTarget()
    data class VideoPlayer(val itemId: String, val startPositionTicks: Long = 0L) : DeepLinkTarget()
    data class AudioPlayer(val itemId: String) : DeepLinkTarget()
    data class PersonDetail(val personId: String) : DeepLinkTarget()
    data class CollectionDetail(val collectionId: String) : DeepLinkTarget()
    data class NewsletterSection(val section: String) : DeepLinkTarget()
    data class SeerrDetail(val tmdbId: Int, val mediaType: String) : DeepLinkTarget()
    data class SeerrDiscover(val mediaType: String = DeepLinkGrammar.SEERR_DEFAULT_MEDIA_TYPE) : DeepLinkTarget()
    data class Search(val query: String? = null) : DeepLinkTarget()
    data object Settings : DeepLinkTarget()
    data object Downloads : DeepLinkTarget()
    data object Library : DeepLinkTarget()
    data object Requests : DeepLinkTarget()
    data object UpcomingCalendar : DeepLinkTarget()
    data object Favorites : DeepLinkTarget()
    data object LiveTv : DeepLinkTarget()
    data class ChannelDetail(val channelId: String) : DeepLinkTarget()

    /** jellyplay://syncplay/{groupId} — join the SyncPlay group with this id. */
    data class SyncPlayJoin(val groupId: String) : DeepLinkTarget()
}

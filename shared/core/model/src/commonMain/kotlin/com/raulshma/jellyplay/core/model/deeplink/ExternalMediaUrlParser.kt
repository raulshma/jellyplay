package com.raulshma.jellyplay.core.model.deeplink

import com.raulshma.jellyplay.core.model.ServerInfo

/**
 * Configuration supplying which external web hosts may resolve to in-app
 * [DeepLinkTarget]s.
 *
 * @property allowTmdb Whether `themoviedb.org` / `www.themoviedb.org` URLs
 *   resolve to [DeepLinkTarget.SeerrDetail] / [DeepLinkTarget.Search].
 * @property seerrBaseUrls Configured Seerr/Jellyseerr/Overseerr server base URLs
 *   (e.g. `seerr_server_url`) whose `/movie/{id}`, `/tv/{id}`, `/discover`,
 *   `/requests`, and `/search` paths map into the app.
 * @property jellyfinBaseUrls Active Jellyfin server base URLs (primary plus
 *   alternates) whose `#/details?id=...` and `#/search?query=...` web routes
 *   map into the app. Only the ACTIVE server belongs here: parsed targets
 *   carry just the item id, not the matched server, so a saved-but-inactive
 *   server's URL would otherwise load that id from the active server. Build
 *   this with [activeServerExternalUrlConfig].
 */
data class ExternalUrlConfig(
    val allowTmdb: Boolean = true,
    val seerrBaseUrls: List<String> = emptyList(),
    val jellyfinBaseUrls: List<String> = emptyList(),
)

/**
 * Builds the [ExternalUrlConfig] for the app's active server.
 *
 * The [jellyfinBaseUrls] carry ONLY [activeServer]'s primary and alternate
 * addresses (blank entries dropped); with no active server no Jellyfin web
 * URL is accepted. Both shells build their config here so the active-server
 * scoping cannot drift. The Seerr URL is a separately configured integration
 * and stays accepted regardless of which Jellyfin server is active.
 */
fun activeServerExternalUrlConfig(
    activeServer: ServerInfo?,
    seerrServerUrl: String?,
    allowTmdb: Boolean = true,
): ExternalUrlConfig = ExternalUrlConfig(
    allowTmdb = allowTmdb,
    seerrBaseUrls = listOfNotNull(seerrServerUrl?.takeIf { it.isNotBlank() }),
    jellyfinBaseUrls = activeServer
        ?.let { server -> listOf(server.address) + server.alternateAddresses }
        .orEmpty()
        .filter { it.isNotBlank() },
)

/**
 * Pure Kotlin parser for external HTTP(S) URLs (TMDB, configured Seerr /
 * Jellyseerr / Overseerr instances, and configured Jellyfin Web URLs) into
 * [DeepLinkTarget].
 *
 * Lives in `core:model` commonMain with zero `android.net.Uri` or
 * `java.net.URI` dependencies so Android, Desktop, and `commonTest` share one
 * implementation.
 */
object ExternalMediaUrlParser {

    private val TMDB_HOSTS = setOf("themoviedb.org", "www.themoviedb.org")
    private val LEADING_NUMERIC_ID = Regex("""^(\d+)(?:-.*)?$""")

    /**
     * Parses [rawUrl] against [config]. Returns `null` when [rawUrl] is not an
     * `http://` or `https://` URL or does not match an allowed host/pattern.
     */
    fun parse(rawUrl: String, config: ExternalUrlConfig = ExternalUrlConfig()): DeepLinkTarget? {
        val parsed = parseHttpUrl(rawUrl) ?: return null
        val host = parsed.host

        if (config.allowTmdb && host in TMDB_HOSTS) {
            return parseSeerrStylePath(parsed.pathSegments, parsed.queryParameters)
        }

        val matchingSeerrPrefix = matchingBasePathPrefix(parsed, config.seerrBaseUrls)
        if (matchingSeerrPrefix != null) {
            val relativeSegments = dropPrefixSegments(parsed.pathSegments, matchingSeerrPrefix)
            parseSeerrStylePath(relativeSegments, parsed.queryParameters)?.let { return it }
        }

        val matchingJellyfinPrefix = matchingBasePathPrefix(parsed, config.jellyfinBaseUrls)
        if (matchingJellyfinPrefix != null) {
            parseJellyfinWebUrl(parsed, matchingJellyfinPrefix)?.let { return it }
        }

        return null
    }

    /**
     * Extracts normalized `(host, basePathSegments)` from a configured server
     * URL or bare hostname (e.g. `"https://seerr.example.com:5055/sub/"` →
     * host `"seerr.example.com"`, base path `["sub"]`).
     */
    fun normalizeHost(rawUrlOrHost: String): String? =
        parseConfiguredEndpoint(rawUrlOrHost)?.host

    private fun parseSeerrStylePath(
        segments: List<String>,
        queryParameters: Map<String, String>,
    ): DeepLinkTarget? {
        val head = segments.firstOrNull()?.lowercase() ?: return null
        return when (head) {
            "movie" -> {
                val id = extractLeadingTmdbId(segments.getOrNull(1)) ?: return null
                DeepLinkTarget.SeerrDetail(tmdbId = id, mediaType = "movie")
            }
            "tv" -> {
                val id = extractLeadingTmdbId(segments.getOrNull(1)) ?: return null
                DeepLinkTarget.SeerrDetail(tmdbId = id, mediaType = "tv")
            }
            "discover" -> {
                val sub = segments.getOrNull(1)?.lowercase()
                val mediaType = when (sub) {
                    "tv", "series" -> "tv"
                    else -> "movie"
                }
                DeepLinkTarget.SeerrDiscover(mediaType)
            }
            "requests" -> DeepLinkTarget.Requests
            "search" -> {
                val query = (queryParameters["query"] ?: queryParameters["q"])
                    ?.trim()
                    ?.takeIf { it.isNotEmpty() }
                DeepLinkTarget.Search(query)
            }
            else -> null
        }
    }

    private fun parseJellyfinWebUrl(
        parsed: ParsedUrl,
        basePrefixSegments: List<String>,
    ): DeepLinkTarget? {
        val relative = dropPrefixSegments(parsed.pathSegments, basePrefixSegments)
        val first = relative.firstOrNull()?.lowercase()
        val isWebPath = first == null || first == "web" || first == "index.html"
        if (!isWebPath) return null

        val fragment = parsed.fragment ?: return null
        // Jellyfin web routes look like "#/details?id=..." or "#!/details?id=..."
        val cleanFrag = fragment.removePrefix("!").removePrefix("/")
        val fragPath = cleanFrag.substringBefore('?').trimEnd('/').lowercase()
        val fragQuery = if ('?' in cleanFrag) parseQueryString(cleanFrag.substringAfter('?')) else emptyMap()

        return when (fragPath) {
            "details", "details.html" -> {
                val itemId = (fragQuery["id"] ?: parsed.queryParameters["id"])
                    ?.trim()
                    ?.takeIf { it.isNotEmpty() }
                    ?: return null
                DeepLinkTarget.MediaDetail(itemId)
            }
            "search", "search.html" -> {
                val query = (fragQuery["query"] ?: fragQuery["q"] ?: parsed.queryParameters["query"] ?: parsed.queryParameters["q"])
                    ?.trim()
                    ?.takeIf { it.isNotEmpty() }
                DeepLinkTarget.Search(query)
            }
            else -> null
        }
    }

    private fun extractLeadingTmdbId(segment: String?): Int? {
        if (segment.isNullOrBlank()) return null
        val match = LEADING_NUMERIC_ID.matchEntire(segment) ?: return null
        return match.groupValues[1].toIntOrNull()?.takeIf { it > 0 }
    }

    private fun matchingBasePathPrefix(parsed: ParsedUrl, baseUrls: List<String>): List<String>? {
        for (raw in baseUrls) {
            val endpoint = parseConfiguredEndpoint(raw) ?: continue
            if (endpoint.host != parsed.host) continue
            if (endpoint.port != null && parsed.port != null && endpoint.port != parsed.port) continue
            if (endpoint.basePathSegments.isEmpty()) return emptyList()
            if (parsed.pathSegments.size >= endpoint.basePathSegments.size &&
                parsed.pathSegments.subList(0, endpoint.basePathSegments.size) == endpoint.basePathSegments
            ) {
                return endpoint.basePathSegments
            }
        }
        return null
    }

    private fun dropPrefixSegments(segments: List<String>, prefix: List<String>): List<String> =
        if (prefix.isEmpty()) segments else segments.drop(prefix.size)

    private data class ConfiguredEndpoint(
        val host: String,
        val port: Int?,
        val basePathSegments: List<String>,
    )

    private data class ParsedUrl(
        val host: String,
        val port: Int?,
        val pathSegments: List<String>,
        val queryParameters: Map<String, String>,
        val fragment: String?,
    )

    private fun parseConfiguredEndpoint(raw: String): ConfiguredEndpoint? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        val withScheme = if ("://" in trimmed) trimmed else "https://$trimmed"
        val parsed = parseHttpUrl(withScheme) ?: return null
        return ConfiguredEndpoint(parsed.host, parsed.port, parsed.pathSegments)
    }

    private fun parseHttpUrl(raw: String): ParsedUrl? {
        val trimmed = raw.trim()
        val schemeEnd = trimmed.indexOf("://")
        if (schemeEnd <= 0) return null
        val scheme = trimmed.substring(0, schemeEnd).lowercase()
        if (scheme != "http" && scheme != "https") return null

        val afterScheme = trimmed.substring(schemeEnd + 3)
        val beforeFragment = afterScheme.substringBefore('#')
        val fragment = if ('#' in afterScheme) afterScheme.substringAfter('#') else null
        val beforeQuery = beforeFragment.substringBefore('?')
        val query = if ('?' in beforeFragment) beforeFragment.substringAfter('?') else null

        val slashIdx = beforeQuery.indexOf('/')
        val authority = if (slashIdx >= 0) beforeQuery.substring(0, slashIdx) else beforeQuery
        val path = if (slashIdx >= 0) beforeQuery.substring(slashIdx) else ""
        if (authority.isBlank()) return null

        val hostPort = authority.substringAfter('@')
        val (host, port) = parseHostPort(hostPort) ?: return null

        val pathSegments = path
            .removePrefix("/")
            .split('/')
            .filter { it.isNotEmpty() }
            .map(::percentDecode)

        val queryParams = query?.let(::parseQueryString).orEmpty()
        return ParsedUrl(host, port, pathSegments, queryParams, fragment)
    }

    private fun parseHostPort(hostPort: String): Pair<String, Int?>? {
        if (hostPort.isBlank()) return null
        if (hostPort.startsWith('[')) {
            val endBracket = hostPort.indexOf(']')
            if (endBracket <= 1) return null
            val host = hostPort.substring(1, endBracket).lowercase()
            val after = hostPort.substring(endBracket + 1)
            val port = if (after.startsWith(':')) after.drop(1).toIntOrNull() else null
            return host to port
        }
        val colonIdx = hostPort.lastIndexOf(':')
        return if (colonIdx > 0) {
            val host = hostPort.substring(0, colonIdx).lowercase()
            val port = hostPort.substring(colonIdx + 1).toIntOrNull()
            host to port
        } else {
            hostPort.lowercase() to null
        }
    }

    private fun parseQueryString(rawQuery: String): Map<String, String> = buildMap {
        for (pair in rawQuery.split('&')) {
            if (pair.isEmpty()) continue
            val name = pair.substringBefore('=', missingDelimiterValue = "").takeIf { it.isNotEmpty() }
                ?: continue
            val value = pair.substringAfter('=', missingDelimiterValue = "")
            put(percentDecode(name), percentDecode(value))
        }
    }

    private fun percentDecode(raw: String): String {
        if ('%' !in raw) return raw
        val out = ArrayList<Byte>(raw.length)
        var i = 0
        while (i < raw.length) {
            val ch = raw[i]
            if (ch == '%' && i + 2 < raw.length) {
                val hi = raw[i + 1].digitToIntOrNull(16)
                val lo = raw[i + 2].digitToIntOrNull(16)
                if (hi != null && lo != null) {
                    out.add(((hi shl 4) or lo).toByte())
                    i += 3
                    continue
                }
            }
            for (b in ch.toString().encodeToByteArray()) {
                out.add(b)
            }
            i++
        }
        return out.toByteArray().decodeToString()
    }
}

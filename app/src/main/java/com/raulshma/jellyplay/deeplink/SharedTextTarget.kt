package com.raulshma.jellyplay.deeplink

import com.raulshma.jellyplay.core.model.deeplink.DeepLinkGrammar
import com.raulshma.jellyplay.core.model.deeplink.DeepLinkTarget
import com.raulshma.jellyplay.core.model.deeplink.ExternalMediaUrlParser
import com.raulshma.jellyplay.core.model.deeplink.ExternalUrlConfig
import java.net.URI

/**
 * What [parseSharedText] decided an ACTION_SEND shared-text payload wants.
 * `Empty` means the payload carries nothing searchable (the shell surfaces a
 * one-shot message); `Search` is the query to run (a bare URL or plain
 * text); `MediaDetail` is a Jellyfin media URL whose item id opens directly;
 * `Target` is a parsed [DeepLinkTarget] from a `jellyplay://`, web-mirror,
 * TMDB, Seerr, or Jellyfin web URL.
 */
internal sealed interface SharedTextTarget {
    data object Empty : SharedTextTarget
    data class Search(val query: String) : SharedTextTarget
    data class MediaDetail(val mediaId: String) : SharedTextTarget
    data class Target(val target: DeepLinkTarget) : SharedTextTarget
}

/**
 * The pure fold over an ACTION_SEND shared-text payload. Arm order is
 * load-bearing:
 *  1. `jellyfin://media/<uuid>` anywhere in the text → [SharedTextTarget.MediaDetail]
 *  2. `jellyplay://...` or `https://raulshma.github.io/jellyplay/...` → [SharedTextTarget.Target]
 *  3. Any `https?://...` URL matching [ExternalMediaUrlParser] (TMDB, configured
 *     Seerr, or configured Jellyfin web URL) when [allowExternalWebUrls] is true →
 *     [SharedTextTarget.Target]
 *  4. Any other `https?://...` URL → [SharedTextTarget.Search]
 *  5. Non-blank plain text → [SharedTextTarget.Search]
 *  6. Blank → [SharedTextTarget.Empty]
 */
internal fun parseSharedText(
    text: String,
    externalUrlConfig: ExternalUrlConfig = ExternalUrlConfig(),
    allowExternalWebUrls: Boolean = false,
): SharedTextTarget {
    val jellyfinUrlMatch = JELLYFIN_MEDIA_URL_REGEX.find(text)
    if (jellyfinUrlMatch != null) {
        return SharedTextTarget.MediaDetail(jellyfinUrlMatch.groupValues[1])
    }
    val jellyplayUrlMatch = JELLYPLAY_URL_REGEX.find(text)
    if (jellyplayUrlMatch != null) {
        parseJellyPlayOrMirrorUri(jellyplayUrlMatch.value)?.let { target ->
            return SharedTextTarget.Target(target)
        }
    }
    val urlMatch = ANY_URL_REGEX.find(text)
    if (urlMatch != null) {
        val url = urlMatch.value
        parseJellyPlayOrMirrorUri(url)?.let { target ->
            return SharedTextTarget.Target(target)
        }
        if (allowExternalWebUrls) {
            ExternalMediaUrlParser.parse(url, externalUrlConfig)?.let { target ->
                return SharedTextTarget.Target(target)
            }
        }
        return SharedTextTarget.Search(url)
    }
    return text.takeIf { it.isNotBlank() }
        ?.let(SharedTextTarget::Search)
        ?: SharedTextTarget.Empty
}

private fun parseJellyPlayOrMirrorUri(rawUrl: String): DeepLinkTarget? {
    val uri = try {
        URI(rawUrl)
    } catch (_: Exception) {
        return null
    }
    val scheme = uri.scheme?.lowercase() ?: return null
    val pathSegments = (uri.path ?: "").removePrefix("/").split('/').filter { it.isNotEmpty() }.map(::percentDecode)
    val queryParams = parseQuery(uri.rawQuery)
    return when {
        scheme == DeepLinkGrammar.SCHEME_CUSTOM ->
            DeepLinkGrammar.parseCustom(uri.host?.lowercase(), pathSegments, queryParams)
        scheme == DeepLinkGrammar.SCHEME_HTTPS && uri.host?.lowercase() == DeepLinkGrammar.HOST_WEB ->
            DeepLinkGrammar.parseWeb(pathSegments, queryParams)
        else -> null
    }
}

private fun parseQuery(rawQuery: String?): Map<String, String> {
    if (rawQuery.isNullOrEmpty()) return emptyMap()
    return buildMap {
        for (pair in rawQuery.split('&')) {
            val name = pair.substringBefore('=', missingDelimiterValue = "").takeIf { it.isNotEmpty() } ?: continue
            val value = pair.substringAfter('=', missingDelimiterValue = "")
            put(percentDecode(name), percentDecode(value))
        }
    }
}

private fun percentDecode(raw: String): String {
    if ('%' !in raw) return raw
    return try {
        java.net.URLDecoder.decode(raw.replace("+", "%2B"), Charsets.UTF_8)
    } catch (_: IllegalArgumentException) {
        raw
    }
}

private val JELLYFIN_MEDIA_URL_REGEX = Regex("""jellyfin://media/([a-f0-9-]+)""")
private val JELLYPLAY_URL_REGEX = Regex("""jellyplay://[^\s]+""")
private val ANY_URL_REGEX = Regex("""https?://[^\s]+""")

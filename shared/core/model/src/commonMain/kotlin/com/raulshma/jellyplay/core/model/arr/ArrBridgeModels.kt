package com.raulshma.jellyplay.core.model.arr

import androidx.compose.runtime.Immutable

/**
 * One per-instance path mapping from the plugin bridge (`arr-bridge`):
 * the Jellyfin library path a file lives under ↔ the path the owning
 * *arr instance sees. Stored server-side (plugin DB v10), managed from the
 * plugin dashboard; clients fetch the list and fold it with
 * [mapArrPathToJellyfinPath] so HD vs 4K copies stored under different
 * roots are told apart.
 */
@Immutable
data class ArrPathMapping(
    /** The owning bridge server's plugin id (matches [ArrServerConfig.viaPluginServerId] for *arr kinds). */
    val serverId: String,
    val jellyfinPath: String,
    val arrPath: String,
)

/**
 * The ONE prefix fold over [ArrPathMapping]s: the longest *arr-path prefix
 * matching [arrPath] (exact, or followed by `/`) wins and is rewritten to
 * its Jellyfin path. Null when no mapping covers the path — callers then
 * show the *arr path verbatim. Pure (model layer) so every surface folds
 * mappings identically; trailing separators are insignificant.
 */
fun List<ArrPathMapping>.mapArrPathToJellyfinPath(arrPath: String): String? {
    val target = arrPath.trimEnd('/')
    if (target.isEmpty()) return null
    val match = filter { mapping ->
        val prefix = mapping.arrPath.trimEnd('/')
        prefix.isNotEmpty() && (target == prefix || target.startsWith("$prefix/"))
    }.maxByOrNull { it.arrPath.trimEnd('/').length } ?: return null
    val prefix = match.arrPath.trimEnd('/')
    return match.jellyfinPath.trimEnd('/') + target.removePrefix(prefix)
}

/**
 * A bridge-configured non-*arr instance (Bazarr / Shoko) as the key-free
 * public projection — everything the admin status dropdown and the Shoko
 * calendar need (identity, display name, web URL); the credential never
 * crosses the wire.
 */
@Immutable
data class ArrBridgeExternalServer(
    /** The plugin `arr_servers.Id` (string form) — the proxy route key. */
    val pluginServerId: String,
    /** Wire kind spelling: "bazarr" | "shoko". */
    val kind: String,
    val name: String,
    val baseUrl: String,
)

/**
 * One Shoko episode row for the calendar source (`shoko` capability),
 * projected from the Shoko v3 Episode resource. [episodeType] rides the
 * wire spelling (`Episodes`/`Specials`/`Credits`/`Trailers`/`Parodies`/
 * `Other`) so the calendar filter chips fold on the server's own word.
 */
@Immutable
data class ShokoCalendarEpisode(
    val pluginServerId: String,
    val episodeId: Int,
    val seriesId: Int,
    /** Series display title when Shoko resolved it; null falls back to episode coordinates. */
    val seriesTitle: String? = null,
    val episodeTitle: String? = null,
    val seasonNumber: Int? = null,
    val episodeNumber: Int? = null,
    val episodeType: String = "Episodes",
    /** ISO-8601 air timestamp (the calendar's day fold reads the date prefix). */
    val airDateUtc: String? = null,
)

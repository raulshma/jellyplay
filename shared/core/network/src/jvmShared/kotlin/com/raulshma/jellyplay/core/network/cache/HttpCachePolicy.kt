package com.raulshma.jellyplay.core.network.cache

import okhttp3.HttpUrl

/**
 * ONE home for the per-path response-cache table the base OkHttp client's
 * network interceptor stamps on successful Jellyfin responses (moved verbatim
 * out of `baseOkHttpClient`'s inline `when`), plus the predicate the
 * write→read seam ([StructureWriteFeed]) needs: which URLs are the cached
 * `/Items` browse list reads a structure write must refresh. Derived from the
 * table, never re-spelled — a URL is a browse list read iff the table hands
 * it the browse max-age.
 */
internal object HttpCachePolicy {

    /**
     * Freshness window (seconds) of the `/Items` browse branch. Also the
     * window a structure write poisons: every browse entry a write can leave
     * stale was stored at or before the write, so it expires on its own
     * within this window after it.
     */
    const val BROWSE_MAX_AGE_SECONDS = 60

    /**
     * The response `max-age` for [url], or null when the response is not
     * cached. Query access stays allocation-free (most responses are image
     * requests no branch inspects queries for): `queryParameter(name)` is
     * CASE-SENSITIVE — the exact-name matching the branches want — and the
     * "Ids" exclusion scans through the indexed querySize/queryParameterName
     * APIs case-insensitively.
     */
    fun responseMaxAgeSeconds(url: HttpUrl): Int? {
        val path = url.encodedPath
        return when {
            path.startsWith("/Items/") && path.contains("/Images/") -> 604800
            path.startsWith("/Genres/") -> 300
            path == "/System/Info/Public" -> 600
            path.startsWith("/Library/MediaFolders") -> 300
            // The library-folder read migrated to GET /Users/{userId}/Views
            // (the MediaFolders branch above now only serves the admin folder
            // editor). Cache keys embed the userId, so no cross-user
            // contamination; folder lists carry no per-item UserData.
            path.startsWith("/Users/") && path.endsWith("/Views") -> 300
            path == "/System/Info" -> 120
            path.startsWith("/Sessions") -> 10
            path.startsWith("/ScheduledTasks") -> 30
            path == "/Shows/NextUp" || url.queryParameter("resume") != null && path == "/Items" -> 120
            path.contains("/Similar") -> 300
            // /Items?Ids=… (detail-by-id) carries per-item UserData; the
            // similar /Shows/.../Episodes and /Shows/.../Seasons reads (now
            // uncached — they fall through to `else`) carry it too. Don't
            // blind-cache them: mark-watched / favorite writes hit different
            // URIs (PlayedItems / FavoriteItems), so OkHttp won't invalidate
            // these entries (RFC 7234 §4.4), and the repo's detailCache /
            // EpisodeCatalogue are the cache layers that DO get invalidated on
            // every write. Library browse (/Items?ParentId=…) keeps the cache.
            path == "/Items" &&
                url.queryParameter("Resume") == null &&
                (0 until url.querySize)
                    .none { url.queryParameterName(it).equals("Ids", ignoreCase = true) } -> BROWSE_MAX_AGE_SECONDS
            else -> null
        }
    }

    /**
     * Whether [url] is a cached browse list read — the table's browse branch
     * (a playlist/collection/parent-folder listing; the detail-by-id and
     * resume reads have their own branches above it).
     */
    fun isBrowseListRead(url: HttpUrl): Boolean =
        responseMaxAgeSeconds(url) == BROWSE_MAX_AGE_SECONDS
}

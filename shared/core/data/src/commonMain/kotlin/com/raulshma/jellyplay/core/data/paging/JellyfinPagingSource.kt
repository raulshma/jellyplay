package com.raulshma.jellyplay.core.data.paging

import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import androidx.paging.PagingSource
import androidx.paging.PagingState
import com.raulshma.jellyplay.core.data.repository.LibraryFeed
import com.raulshma.jellyplay.core.model.LibraryFilters
import com.raulshma.jellyplay.core.model.MediaItem
import com.raulshma.jellyplay.core.model.MediaType
import com.raulshma.jellyplay.core.model.SearchResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow

/**
 * The ONE Jellyfin paging source: all page math lives here exactly once —
 * `params.key ?: 0` becomes the fetch's `startIndex`, `params.loadSize` its
 * `limit`; `nextKey` is `startIndex + items.size` only while more records
 * remain (`< totalRecordCount`, so a boundary-exact last page terminates);
 * `prevKey` is `max(0, startIndex - loadSize)` for any non-zero start, null
 * on the first page; a failing [fetch] (Result.failure or a throw) maps to
 * [PagingSource.LoadResult.Error] instead of crashing the pager — but a
 * CANCELLED fetch rethrows: cancellation is never converted to a load error.
 *
 * [fetch] is the only per-flavor part (library browse / favorites / search);
 * the blank-query guard for search lives in [LibraryFeed.searchPagingSource].
 * Order-preserving: pages carry the items exactly as the repository returned
 * them.
 */
internal class JellyfinPagingSource(
    /**
     * Opt-in within-page dedupe (V-41): when set, each loaded page drops
     * later items whose key repeats an earlier item IN THE SAME PAGE,
     * preferring the duplicate that carries Primary art. Off by default —
     * the music artists/albums queries opt in with [musicDedupeKey]'s
     * verified provider-identity key because the server can repeat one
     * artist/album under several ids (virtual track artists, multi-library
     * scans), which sorts line up adjacently. Names are NOT identity: missing
     * or distinct provider ids never merge. The page's `nextKey` math stays
     * on the RAW item count (server offsets), so a dropped duplicate never
     * shifts the paging windows.
     *
     * Declared BEFORE [fetch] so existing trailing-lambda call sites keep
     * binding their fetch lambda to the last parameter.
     */
    private val dedupeKey: ((MediaItem) -> String?)? = null,
    private val fetch: suspend (startIndex: Int, limit: Int) -> Result<SearchResult>,
) : PagingSource<Int, MediaItem>() {

    override fun getRefreshKey(state: PagingState<Int, MediaItem>): Int? {
        return state.anchorPosition?.let { anchorPosition ->
            state.closestPageToPosition(anchorPosition)?.prevKey?.plus(1)
                ?: state.closestPageToPosition(anchorPosition)?.nextKey?.minus(1)
        }
    }

    override suspend fun load(params: LoadParams<Int>): LoadResult<Int, MediaItem> {
        val startIndex = params.key ?: 0
        val pageSize = params.loadSize

        return try {
            fetch(startIndex, pageSize).fold(
                onSuccess = { searchResult ->
                    val items = searchResult.items
                    val totalRecordCount = searchResult.totalRecordCount

                    val nextKey = if (startIndex + items.size < totalRecordCount) {
                        startIndex + items.size
                    } else {
                        null
                    }

                    val prevKey = if (startIndex > 0) {
                        maxOf(0, startIndex - pageSize)
                    } else {
                        null
                    }

                    LoadResult.Page(
                        data = dedupeKey?.let { keyOf -> dedupePageItems(items, keyOf) } ?: items,
                        prevKey = prevKey,
                        nextKey = nextKey,
                    )
                },
                onFailure = { exception ->
                    LoadResult.Error(exception)
                },
            )
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: Exception) {
            LoadResult.Error(exception)
        }
    }
}

/**
 * Within-page dedupe (V-41): first occurrence per [keyOf] key wins, except
 * a later duplicate carrying Primary art replaces an art-less earlier one
 * in place (position preserved). Null keys never dedupe. Order-preserving;
 * pure → directly unit-testable (the [JellyfinPagingSourceTest] convention).
 */
internal fun dedupePageItems(
    items: List<MediaItem>,
    keyOf: (MediaItem) -> String?,
): List<MediaItem> {
    if (items.size < 2) return items
    val indexByKey = HashMap<String, Int>()
    val out = ArrayList<MediaItem>(items.size)
    for (item in items) {
        val key = keyOf(item)
        if (key == null) {
            out += item
            continue
        }
        val existingIndex = indexByKey[key]
        when {
            existingIndex == null -> {
                indexByKey[key] = out.size
                out += item
            }
            out[existingIndex].imageTags.primary == null && item.imageTags.primary != null ->
                out[existingIndex] = item
            else -> Unit // duplicate: dropped
        }
    }
    return out
}

/**
 * The within-page dedupe key for the music browse queries (V-41), keyed on
 * VERIFIED shared identity: a canonical form of the item's projected
 * [MediaItem.providerIds] (normalized lowercase keys, trimmed values, sorted
 * and encoded so key order never changes the key). Names are deliberately
 * not identity — distinct artists sharing a display name and separate album
 * releases sharing title + album artist must stay separate cards. Items
 * whose provider ids were not projected, are empty, or carry only blank
 * values get a `null` key and are never merged. Only single-type ARTIST and
 * ALBUM queries opt in; any other media-type set (mixed, empty, non-music)
 * never dedupes — the same name is legitimate distinct content there.
 */
internal fun musicDedupeKey(mediaTypes: List<MediaType>): ((MediaItem) -> String?)? =
    when (mediaTypes.singleOrNull()) {
        MediaType.ARTIST, MediaType.ALBUM -> { item -> verifiedProviderIdentity(item) }
        else -> null
    }

private fun verifiedProviderIdentity(item: MediaItem): String? {
    val verified = item.providerIds.orEmpty()
        .mapNotNull { (rawKey, rawValue) ->
            val key = rawKey.trim().lowercase()
            val value = rawValue.trim()
            if (key.isEmpty() || value.isEmpty()) null else key to value
        }
        .sortedWith(compareBy({ it.first }, { it.second }))
    if (verified.isEmpty()) return null
    // Length-prefix each half so delimiters inside a key or value cannot
    // make two different maps encode to the same string.
    return verified.joinToString("") { (key, value) -> "${key.length}:$key=${value.length}:$value" }
}

/**
 * The single [Pager] shape for every paged media flow on [LibraryFeed] —
 * one [PagingConfig] instead of the three hand-copied
 * `Pager(PagingConfig(...))` blocks it replaces. The factory is re-invoked by
 * paging on every invalidation, so each closure must capture its call site's
 * parameters (they do).
 */
internal fun pagedMediaPager(
    pagingSourceFactory: () -> JellyfinPagingSource,
): Flow<PagingData<MediaItem>> = Pager(
    config = PagingConfig(
        pageSize = PAGE_SIZE,
        enablePlaceholders = false,
        prefetchDistance = PREFETCH_DISTANCE,
    ),
    pagingSourceFactory = pagingSourceFactory,
).flow

// Shared by every [pagedMediaPager] consumer — one page-shape policy for the
// whole app (library browse, favorites and search load with the same sizes).
private const val PAGE_SIZE = 50
private const val PREFETCH_DISTANCE = 20

/**
 * Search flavor of [JellyfinPagingSource]: a blank query short-circuits to an
 * empty TERMINAL page (`prevKey`/`nextKey` null) without a repository
 * round-trip — a whitespace-only search bar must not fire network calls on
 * every keystroke-backed pager refresh.
 */
internal fun LibraryFeed.searchPagingSource(
    query: String,
    filters: LibraryFilters = LibraryFilters(),
): JellyfinPagingSource = JellyfinPagingSource { startIndex, limit ->
    if (query.isBlank()) {
        Result.success(SearchResult(items = emptyList(), totalRecordCount = 0, startIndex = 0))
    } else {
        search(query = query, filters = filters, limit = limit, startIndex = startIndex)
    }
}

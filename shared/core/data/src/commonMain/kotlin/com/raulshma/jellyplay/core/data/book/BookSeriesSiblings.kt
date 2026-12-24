package com.raulshma.jellyplay.core.data.book

import com.raulshma.jellyplay.core.model.LibraryFilters
import com.raulshma.jellyplay.core.model.MediaItem
import com.raulshma.jellyplay.core.model.MediaType
import com.raulshma.jellyplay.core.model.SortOption
import com.raulshma.jellyplay.core.network.api.LibraryApiClient

/**
 * ADR-0027 D13 family seam: sibling books of a series folder on Jellyfin
 * servers that group books under a parent item (Jellyfin 12+ book series, or
 * folders whose children are `Book` items).
 *
 * Family-seam rule (GLOSSARY.md): zero default arguments on interface members.
 */
interface BookSeriesSiblings {
    /**
     * Returns sibling book items sharing [parentId] in server order, or empty
     * when the server has no book-series grouping (Jellyfin 10.x / flat folders).
     */
    suspend fun getSiblingBooks(parentId: String): Result<List<MediaItem>>
}

/**
 * Thin adapter over [LibraryApiClient.getMediaItems] (server-side `Book` kind
 * filter, `SortName` ascending server order). Client-side `mediaType == BOOK`
 * filtering guards against `EmptyLibraryFallback` rows (which query `/Items/Latest`
 * unfiltered by type when a folder returns zero items).
 */
class JellyfinBookSeriesSiblings(
    private val libraryApiClient: LibraryApiClient,
) : BookSeriesSiblings {

    override suspend fun getSiblingBooks(parentId: String): Result<List<MediaItem>> {
        if (parentId.isBlank()) return Result.success(emptyList())
        val accumulated = mutableListOf<MediaItem>()
        var startIndex = 0
        while (true) {
            val page = libraryApiClient.getMediaItems(
                parentId = parentId,
                filters = LibraryFilters(
                    mediaTypes = listOf(MediaType.BOOK),
                    sortBy = SortOption.SORT_NAME,
                ),
                studioIds = null,
                startIndex = startIndex,
                limit = SIBLING_LIMIT,
                searchTerm = null,
                kindFilter = com.raulshma.jellyplay.core.model.ItemKindFilter.TOP_LEVEL,
            ).fold(
                onSuccess = { it },
                onFailure = { return Result.failure(it) },
            )
            if (page.serverPageCount <= 0) break
            accumulated += page.items.filter { it.mediaType == MediaType.BOOK && !it.isVirtual }
            if (page.serverPageCount > Int.MAX_VALUE - startIndex) break
            startIndex += page.serverPageCount
            if (startIndex >= page.totalRecordCount) break
        }
        return Result.success(accumulated)
    }

    private companion object {
        const val SIBLING_LIMIT = 500
    }
}

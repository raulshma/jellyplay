package com.raulshma.jellyplay.core.data.book

import com.raulshma.jellyplay.core.model.ItemKindFilter
import com.raulshma.jellyplay.core.model.LibraryFilters
import com.raulshma.jellyplay.core.model.MediaItem
import com.raulshma.jellyplay.core.model.MediaType
import com.raulshma.jellyplay.core.model.SearchResult
import com.raulshma.jellyplay.core.model.SortOption
import com.raulshma.jellyplay.core.network.api.LibraryApiClient
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest

class JellyfinBookSeriesSiblingsTest {

    private val api = mockk<LibraryApiClient>()
    private val siblings = JellyfinBookSeriesSiblings(api)

    private fun item(id: String, type: MediaType = MediaType.BOOK, isVirtual: Boolean = false) = MediaItem(
        id = id,
        name = id,
        mediaType = type,
        isVirtual = isVirtual,
    )

    private fun page(vararg items: MediaItem) = SearchResult(
        items = items.toList(),
        totalRecordCount = items.size,
        startIndex = 0,
    )

    @Test
    fun `blank parentId returns empty without hitting network`() = runTest {
        val result = siblings.getSiblingBooks("  ")
        assertTrue(result.isSuccess)
        assertEquals(emptyList(), result.getOrThrow())
        coVerify(exactly = 0) { api.getMediaItems(any(), any(), any(), any(), any(), any(), any()) }
    }

    @Test
    fun `queries parentId with BOOK filter and SortName in server order and filters out non-books and virtual rows`() = runTest {
        coEvery { api.getMediaItems(any(), any(), any(), any(), any(), any(), any()) } returns Result.success(
            page(
                item("ch-1"),
                item("folder-x", type = MediaType.FOLDER),
                item("virtual-1", isVirtual = true),
                item("ch-2"),
            ),
        )

        val result = siblings.getSiblingBooks("series-42")
        assertEquals(listOf("ch-1", "ch-2"), result.getOrThrow().map { it.id })

        coVerify(exactly = 1) {
            api.getMediaItems(
                parentId = "series-42",
                filters = LibraryFilters(mediaTypes = listOf(MediaType.BOOK), sortBy = SortOption.SORT_NAME),
                studioIds = null,
                startIndex = 0,
                limit = 500,
                searchTerm = null,
                kindFilter = ItemKindFilter.TOP_LEVEL,
            )
        }
    }

    @Test
    fun `paginates beyond first page advancing startIndex by raw unfiltered page size`() = runTest {
        val firstRaw = buildList {
            repeat(498) { add(item("ch-$it")) }
            add(item("folder-x", type = MediaType.FOLDER))
            add(item("virtual-1", isVirtual = true))
        }
        val secondRaw = (498 until 501).map { item("ch-$it") }
        coEvery {
            api.getMediaItems(
                parentId = any(),
                filters = any(),
                studioIds = any(),
                startIndex = 0,
                limit = any(),
                searchTerm = any(),
                kindFilter = any(),
            )
        } returns Result.success(SearchResult(firstRaw, totalRecordCount = 503, startIndex = 0))
        coEvery {
            api.getMediaItems(
                parentId = any(),
                filters = any(),
                studioIds = any(),
                startIndex = 500,
                limit = any(),
                searchTerm = any(),
                kindFilter = any(),
            )
        } returns Result.success(SearchResult(secondRaw, totalRecordCount = 503, startIndex = 500))

        val result = siblings.getSiblingBooks("series-42")

        assertTrue(result.isSuccess)
        assertEquals((0 until 501).map { "ch-$it" }, result.getOrThrow().map { it.id })
        coVerify(exactly = 1) {
            api.getMediaItems(
                parentId = "series-42",
                filters = any(),
                studioIds = null,
                startIndex = 0,
                limit = 500,
                searchTerm = null,
                kindFilter = ItemKindFilter.TOP_LEVEL,
            )
        }
        coVerify(exactly = 1) {
            api.getMediaItems(
                parentId = "series-42",
                filters = any(),
                studioIds = null,
                startIndex = 500,
                limit = 500,
                searchTerm = null,
                kindFilter = ItemKindFilter.TOP_LEVEL,
            )
        }
    }

    @Test
    fun `filtered pages advance by raw server page count and all-filtered pages do not stop the sweep`() = runTest {
        // Page 1: server returned 3 rows, but the client-side parental filter
        // left only 1 book (the rest were filtered out / non-book rows).
        // Page 2: server returned 2 rows that were ALL filtered out -> items is
        // empty while serverPageCount is 2. Page 3: one allowed book.
        // startIndex must step 0 -> 3 -> 5 using serverPageCount, never overlap
        // or stop on the empty filtered page.
        coEvery {
            api.getMediaItems(
                parentId = any(),
                filters = any(),
                studioIds = any(),
                startIndex = 0,
                limit = any(),
                searchTerm = any(),
                kindFilter = any(),
            )
        } returns Result.success(
            SearchResult(
                items = listOf(item("ch-0")),
                totalRecordCount = 6,
                startIndex = 0,
                serverPageCount = 3,
            ),
        )
        coEvery {
            api.getMediaItems(
                parentId = any(),
                filters = any(),
                studioIds = any(),
                startIndex = 3,
                limit = any(),
                searchTerm = any(),
                kindFilter = any(),
            )
        } returns Result.success(
            SearchResult(
                items = emptyList(),
                totalRecordCount = 6,
                startIndex = 3,
                serverPageCount = 2,
            ),
        )
        coEvery {
            api.getMediaItems(
                parentId = any(),
                filters = any(),
                studioIds = any(),
                startIndex = 5,
                limit = any(),
                searchTerm = any(),
                kindFilter = any(),
            )
        } returns Result.success(
            SearchResult(
                items = listOf(item("ch-5")),
                totalRecordCount = 6,
                startIndex = 5,
                serverPageCount = 1,
            ),
        )

        val result = siblings.getSiblingBooks("series-42")

        assertTrue(result.isSuccess)
        assertEquals(listOf("ch-0", "ch-5"), result.getOrThrow().map { it.id })
        listOf(0, 3, 5).forEach { start ->
            coVerify(exactly = 1) {
                api.getMediaItems(
                    parentId = "series-42",
                    filters = any(),
                    studioIds = null,
                    startIndex = start,
                    limit = 500,
                    searchTerm = null,
                    kindFilter = ItemKindFilter.TOP_LEVEL,
                )
            }
        }
    }

    @Test
    fun `failure on a later page propagates unchanged`() = runTest {
        val failure = IllegalStateException("page 2 boom")
        val firstRaw = (0 until 500).map { item("ch-$it") }
        coEvery {
            api.getMediaItems(
                parentId = any(),
                filters = any(),
                studioIds = any(),
                startIndex = 0,
                limit = any(),
                searchTerm = any(),
                kindFilter = any(),
            )
        } returns Result.success(SearchResult(firstRaw, totalRecordCount = 600, startIndex = 0))
        coEvery {
            api.getMediaItems(
                parentId = any(),
                filters = any(),
                studioIds = any(),
                startIndex = 500,
                limit = any(),
                searchTerm = any(),
                kindFilter = any(),
            )
        } returns Result.failure(failure)

        val result = siblings.getSiblingBooks("series-42")

        assertTrue(result.isFailure)
        assertEquals(failure, result.exceptionOrNull())
    }

    @Test
    fun `propagates failure Result unchanged`() = runTest {
        val failure = IllegalStateException("boom")
        coEvery { api.getMediaItems(any(), any(), any(), any(), any(), any(), any()) } returns Result.failure(failure)

        val result = siblings.getSiblingBooks("series-42")
        assertTrue(result.isFailure)
        assertEquals(failure, result.exceptionOrNull())
    }
}

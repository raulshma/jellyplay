package com.raulshma.jellyplay.feature.home

import com.raulshma.jellyplay.core.concurrency.DEFAULT_FANOUT_PARALLELISM
import com.raulshma.jellyplay.core.concurrency.runCatchingRethrowingCancellation
import com.raulshma.jellyplay.core.data.repository.BookTocCache
import com.raulshma.jellyplay.core.data.repository.BookTocCacheRepository
import com.raulshma.jellyplay.core.model.BookFormat
import com.raulshma.jellyplay.core.model.BookProgressPolicy
import com.raulshma.jellyplay.core.model.BookTocEntry
import com.raulshma.jellyplay.core.model.MediaItem
import com.raulshma.jellyplay.core.model.MediaType
import com.raulshma.jellyplay.core.model.bookProgressFraction
import kotlin.coroutines.cancellation.CancellationException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest

/**
 * Pins the shared Continue-Reading fraction decode
 * ([decodeBookProgressFractions]) the online refresher and the offline gate
 * both run: exact page fractions where the TOC cache knows the page count,
 * percent fallback otherwise, and per-item best-effort — a cache miss, a
 * zero pageCount (reflowable/unknown), or a throwing read degrades that one
 * item, never the whole row. Also pins the card-side lookup fold
 * ([bookProgressFractionFor]) both poster rows render through: decoded
 * fraction where the map knows the item, per-item fallback otherwise.
 */
class BookProgressFractionsTest {

    private class FakeTocCache(
        private val caches: Map<String, BookTocCache> = emptyMap(),
        private val throwFor: Set<String> = emptySet(),
    ) : BookTocCacheRepository {
        override fun observeToc(itemId: String) = flowOf(caches[itemId])
        override suspend fun getToc(itemId: String): BookTocCache? {
            if (itemId in throwFor) error("cache read failed")
            return caches[itemId]
        }
        override suspend fun putToc(itemId: String, format: BookFormat, pageCount: Int, entries: List<BookTocEntry>) = Unit
        override suspend fun deleteToc(itemId: String) = Unit
    }

    private fun toc(pageCount: Int) = BookTocCache(
        itemId = "b1",
        format = BookFormat.PDF,
        pageCount = pageCount,
        entries = emptyList(),
        updatedAt = 0L,
    )

    private fun book(id: String, positionTicks: Long?) = MediaItem(
        id = id,
        name = "Book $id",
        mediaType = MediaType.BOOK,
        playbackPositionTicks = positionTicks,
    )

    @Test
    fun `a paged book decodes its exact page fraction from the cached page count`() = runTest {
        // Page index 4 (0-based) of a 200-page book → (4+1)/200.
        val item = book("b1", BookProgressPolicy.pageToTicks(4))
        val fractions = FakeTocCache(mapOf("b1" to toc(200))).decodeBookProgressFractions(listOf(item))
        assertEquals(mapOf("b1" to 5f / 200f), fractions)
    }

    @Test
    fun `a cache miss or unknown page count falls back to the percent reading`() = runTest {
        val pagedWithoutCount = book("b1", BookProgressPolicy.pageToTicks(50))
        val reflowable = book("b2", BookProgressPolicy.percentToTicks(0.35))
        val fractions = FakeTocCache(mapOf("b1" to toc(0)))
            .decodeBookProgressFractions(listOf(pagedWithoutCount, reflowable))
        assertEquals(
            mapOf(
                "b1" to BookProgressPolicy.ticksToPercent(BookProgressPolicy.pageToTicks(50)).toFloat(),
                "b2" to 0.35f,
            ),
            fractions,
        )
    }

    @Test
    fun `an item with no saved position is skipped`() = runTest {
        val fractions = FakeTocCache(mapOf("b1" to toc(200)))
            .decodeBookProgressFractions(listOf(book("b1", null), book("b2", 0L)))
        assertTrue(fractions.isEmpty())
    }

    @Test
    fun `a throwing cache read degrades that item to the percent fallback`() = runTest {
        // b2 has a cached page count (would decode 51/200 exactly) but its
        // read throws — the decode must fall back to b2's percent reading,
        // not skip it and not fail the row.
        val ok = book("b1", BookProgressPolicy.pageToTicks(4))
        val failing = book("b2", BookProgressPolicy.pageToTicks(50))
        val fractions = FakeTocCache(mapOf("b1" to toc(200), "b2" to toc(200)), throwFor = setOf("b2"))
            .decodeBookProgressFractions(listOf(ok, failing))
        assertEquals(
            mapOf(
                "b1" to 5f / 200f,
                "b2" to BookProgressPolicy.ticksToPercent(BookProgressPolicy.pageToTicks(50)).toFloat(),
            ),
            fractions,
        )
    }

    @Test
    fun `cancellation still propagates through the cache read`() = runTest {
        val cache = object : BookTocCacheRepository {
            override fun observeToc(itemId: String) = flowOf(null)
            override suspend fun getToc(itemId: String): BookTocCache = throw CancellationException("cancelled")
            override suspend fun putToc(itemId: String, format: BookFormat, pageCount: Int, entries: List<BookTocEntry>) = Unit
            override suspend fun deleteToc(itemId: String) = Unit
        }
        assertFailsWith<CancellationException> {
            cache.decodeBookProgressFractions(listOf(book("b1", BookProgressPolicy.percentToTicks(0.5))))
        }
    }

    @Test
    fun `an empty row decodes to an empty map`() = runTest {
        assertNull(FakeTocCache().getToc("missing"))
        assertEquals(emptyMap(), FakeTocCache().decodeBookProgressFractions(emptyList()))
    }

    @Test
    fun `decode prefers the batch page-count lookup without reading full toc`() = runTest {
        val cache = object : BookTocCacheRepository {
            override fun observeToc(itemId: String) = flowOf(null)
            override suspend fun getToc(itemId: String): BookTocCache? =
                error("full TOC read must not run when the batch lookup succeeds")
            override suspend fun getPageCounts(itemIds: List<String>) = mapOf("b1" to 200)
            override suspend fun putToc(itemId: String, format: BookFormat, pageCount: Int, entries: List<BookTocEntry>) = Unit
            override suspend fun deleteToc(itemId: String) = Unit
        }
        val items = listOf(
            book("b1", BookProgressPolicy.pageToTicks(4)),
            book("b2", BookProgressPolicy.percentToTicks(0.35)),
        )

        assertEquals(
            mapOf("b1" to 5f / 200f, "b2" to 0.35f),
            cache.decodeBookProgressFractions(items),
        )
    }

    @Test
    fun `a batch lookup failure falls back to guarded per-item toc reads`() = runTest {
        val cache = object : BookTocCacheRepository {
            override fun observeToc(itemId: String) = flowOf(null)
            override suspend fun getToc(itemId: String): BookTocCache? = when (itemId) {
                "b1" -> toc(200)
                "b2" -> error("corrupt row")
                "b3" -> toc(0)
                else -> null
            }
            override suspend fun getPageCounts(itemIds: List<String>): Map<String, Int> =
                error("batch projection failed")
            override suspend fun putToc(itemId: String, format: BookFormat, pageCount: Int, entries: List<BookTocEntry>) = Unit
            override suspend fun deleteToc(itemId: String) = Unit
        }
        val items = listOf(
            book("b1", BookProgressPolicy.pageToTicks(4)),
            book("b2", BookProgressPolicy.pageToTicks(50)),
            book("b3", BookProgressPolicy.percentToTicks(0.35)),
            book("b4", BookProgressPolicy.percentToTicks(0.5)),
        )

        assertEquals(
            mapOf(
                "b1" to 5f / 200f,
                "b2" to BookProgressPolicy.ticksToPercent(BookProgressPolicy.pageToTicks(50)).toFloat(),
                "b3" to 0.35f,
                "b4" to 0.5f,
            ),
            cache.decodeBookProgressFractions(items),
        )
    }

    @Test
    fun `parallel decode matches the sequential reference exactly`() = runTest {
        // The fan-out is an ordering/latency change only: a mixed row (known
        // counts, a miss, a zero count, a throwing read, a no-position item)
        // must decode to exactly what the sequential loop produced.
        val cache = FakeTocCache(
            caches = mapOf(
                "b1" to toc(200),
                "b2" to toc(0), // zero count → percent fallback
                "b4" to toc(200), // throws → percent fallback
            ),
            throwFor = setOf("b4"),
        )
        val items = listOf(
            book("b1", BookProgressPolicy.pageToTicks(4)),
            book("b2", BookProgressPolicy.percentToTicks(0.35)),
            book("b3", BookProgressPolicy.pageToTicks(9)), // cache miss → percent fallback
            book("b4", BookProgressPolicy.pageToTicks(50)),
            book("b5", null), // no position → skipped
        )
        val parallel = cache.decodeBookProgressFractions(items)
        val sequential = buildMap {
            for (item in items) {
                val pageCount = runCatchingRethrowingCancellation {
                    cache.getToc(item.id)?.pageCount?.takeIf { it > 0 }
                }.getOrNull()
                val fraction = item.bookProgressFraction(pageCount) ?: continue
                put(item.id, fraction)
            }
        }
        assertEquals(sequential, parallel)
    }

    @Test
    fun `decode fans out up to DEFAULT_FANOUT_PARALLELISM concurrent cache reads`() = runTest {
        // The whole point: the lookups overlap. Counting entries/exits of the
        // suspending read pins the width at the constant and keeps the
        // semaphore an actual gate (virtual time makes the interleaving
        // deterministic).
        var inFlight = 0
        var maxInFlight = 0
        val cache = object : BookTocCacheRepository {
            override fun observeToc(itemId: String) = flowOf(null)
            override suspend fun getToc(itemId: String): BookTocCache? {
                inFlight++
                maxInFlight = maxOf(maxInFlight, inFlight)
                delay(1)
                inFlight--
                return toc(200)
            }
            override suspend fun putToc(itemId: String, format: BookFormat, pageCount: Int, entries: List<BookTocEntry>) = Unit
            override suspend fun deleteToc(itemId: String) = Unit
        }
        val items = (1..DEFAULT_FANOUT_PARALLELISM * 2).map { book("b$it", BookProgressPolicy.pageToTicks(4)) }

        val fractions = cache.decodeBookProgressFractions(items)

        assertEquals(DEFAULT_FANOUT_PARALLELISM, maxInFlight)
        assertEquals(
            items.associate { it.id to 5f / 200f },
            fractions,
        )
    }

    @Test
    fun `card lookup prefers the decoded map and falls back per item`() {
        val lookup = bookProgressFractionFor<MediaItem>(
            fractions = mapOf("b1" to 0.25f),
            idOf = { it.id },
            fallback = { if (it.id == "b2") 0.5f else null },
        )

        // Decoded fraction wins over any fallback.
        assertEquals(0.25f, lookup(book("b1", null)))
        // Map miss → the item's percent fallback.
        assertEquals(0.5f, lookup(book("b2", null)))
        // Neither map nor fallback knows the item → no bar override (the
        // card renders its own default progress).
        assertNull(lookup(book("b3", null)))
    }
}

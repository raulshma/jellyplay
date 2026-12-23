package com.raulshma.jellyplay.feature.book

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ByteBudgetedTileCacheTest {

    private fun newCache(maxBytes: Long = 100L) =
        ByteBudgetedTileCache<String, Int>(maxBytes = maxBytes, sizeOf = { it.toLong() })

    @Test
    fun `LRU evicts eldest untouched entry on budget overflow`() {
        val cache = newCache(100L)
        cache.put("a", 30)
        cache.put("b", 30)
        cache.put("c", 30)
        assertEquals(90L, cache.currentBytes)
        assertEquals(30, cache.get("a"))
        cache.put("d", 30)
        assertNull(cache.get("b"))
        assertEquals(30, cache.get("a"))
        assertEquals(30, cache.get("c"))
        assertEquals(30, cache.get("d"))
        assertEquals(90L, cache.currentBytes)
        assertEquals(3, cache.entryCount)
    }

    @Test
    fun `get refreshes recency so frequently read keys survive`() {
        val cache = newCache(100L)
        cache.put("old", 40)
        cache.put("mid", 40)
        cache.put("new", 20)
        cache.get("old")
        cache.put("extra", 30)
        assertNull(cache.get("mid"))
        assertEquals(40, cache.get("old"))
        assertEquals(130L - 40L, cache.currentBytes)
    }

    @Test
    fun `oversized single entry is skipped without evicting existing entries`() {
        val cache = newCache(100L)
        cache.put("keep", 60)
        cache.put("huge", 150)
        assertNull(cache.get("huge"))
        assertEquals(60, cache.get("keep"))
        assertEquals(60L, cache.currentBytes)
        assertEquals(1, cache.entryCount)
    }

    @Test
    fun `replacing existing key updates byte total without double counting`() {
        val cache = newCache(100L)
        cache.put("k", 40)
        cache.put("k", 70)
        assertEquals(70L, cache.currentBytes)
        assertEquals(1, cache.entryCount)
        cache.put("k", 120)
        assertEquals(70, cache.get("k"))
        assertEquals(70L, cache.currentBytes)
    }

    @Test
    fun `trim evicts eldest until at or below fraction of prior bytes`() {
        val cache = newCache(500L)
        for (i in 0 until 10) cache.put("k$i", 10)
        assertEquals(100L, cache.currentBytes)
        cache.trim(0.5f)
        assertTrue(cache.currentBytes <= 50L)
        assertEquals(5, cache.entryCount)
        assertNull(cache.get("k0"))
        assertEquals(10, cache.get("k5"))

        cache.trim(1f)
        assertEquals(5, cache.entryCount)
        cache.trim(0f)
        assertEquals(0L, cache.currentBytes)
        assertEquals(0, cache.entryCount)
    }

    @Test
    fun `trim clamps fraction and clear resets byte counter`() {
        val cache = newCache(500L)
        cache.put("a", 40)
        cache.trim(2f)
        assertEquals(1, cache.entryCount)
        cache.trim(-1f)
        assertEquals(0, cache.entryCount)
        cache.put("b", 40)
        cache.clear()
        assertEquals(0L, cache.currentBytes)
        assertEquals(0, cache.entryCount)
    }

    @Test
    fun `updateBudget and evictWhere and remove maintain exact byte accounting`() {
        val cache = newCache(200L)
        cache.put("a", 50)
        cache.put("b", 50)
        cache.put("c", 50)
        cache.updateBudget(90L)
        assertEquals(50L, cache.currentBytes)
        assertEquals(1, cache.entryCount)

        cache.put("d", 40)
        assertEquals(90L, cache.currentBytes)
        cache.evictWhere { it.startsWith("c") }
        assertEquals(40L, cache.currentBytes)
        cache.remove("d")
        assertEquals(0L, cache.currentBytes)
    }

    @Test
    fun `ComicTileKey defaults and registry trim entry points are safe`() {
        val key = ComicTileKey("book", 1, 0, 1024, 800)
        assertEquals(SplitHalf.FULL, key.splitHalf)
        assertEquals(false, key.cropApplied)

        val registry = ComicTileCacheRegistry(maxBytes = 1024L * 1024L)
        registry.onTrimMemory(5)
        registry.onTrimMemory(15)
        registry.onTrimMemory(20)
        registry.onTrimMemory(80)
        registry.trim(0.5f)
        registry.clear()
        assertEquals(0L, registry.tileCache.currentBytes)
    }

    @Test
    fun `trim skips protected keys when budget fraction would evict them first`() {
        val cache = newCache(500L)
        cache.put("visible", 40)
        for (i in 0 until 9) cache.put("off-$i", 10)
        cache.setProtectedKeys(setOf("visible"))
        // Target is 12.8 -> all unprotected evicted, protected 40-byte entry kept.
        cache.trim(0.2f)
        assertEquals(1, cache.entryCount)
        assertEquals(40, cache.get("visible"))
    }
}

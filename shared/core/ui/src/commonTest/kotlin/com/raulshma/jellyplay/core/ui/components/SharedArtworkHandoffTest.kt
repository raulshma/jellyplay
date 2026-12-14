package com.raulshma.jellyplay.core.ui.components

import coil3.size.Size as CoilSize
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame

class SharedArtworkHandoffTest {

    @AfterTest
    fun tearDown() {
        SharedArtworkHandoff.clearAll()
    }

    private fun entry(url: String = "https://x/poster.jpg") =
        SharedArtworkHandoff.Entry(url = url, decodeSize = CoilSize(360, 540))

    @Test
    fun `peek returns the tapped entry and misses unknown ids`() {
        val expected = entry()
        SharedArtworkHandoff.put("item-1", expected)

        assertSame(expected, SharedArtworkHandoff.peek("item-1"))
        assertNull(SharedArtworkHandoff.peek("item-2"))
    }

    @Test
    fun `put replaces a previous entry for the same item`() {
        SharedArtworkHandoff.put("item-1", entry("https://x/old.jpg"))
        val replacement = entry("https://x/new.jpg")

        SharedArtworkHandoff.put("item-1", replacement)

        assertSame(replacement, SharedArtworkHandoff.peek("item-1"))
        assertEquals(1, SharedArtworkHandoff.size)
    }

    @Test
    fun `blank id or url never enters the handoff`() {
        SharedArtworkHandoff.put("", entry())
        SharedArtworkHandoff.put("item-1", entry(url = ""))

        assertEquals(0, SharedArtworkHandoff.size)
        assertNull(SharedArtworkHandoff.peek("item-1"))
    }

    @Test
    fun `handoff stays bounded and evicts the eldest tap`() {
        repeat(6) { index ->
            SharedArtworkHandoff.put("item-$index", entry("https://x/$index.jpg"))
        }

        assertEquals(4, SharedArtworkHandoff.size)
        assertNull(SharedArtworkHandoff.peek("item-0"))
        assertNull(SharedArtworkHandoff.peek("item-1"))
        assertEquals("https://x/5.jpg", SharedArtworkHandoff.peek("item-5")?.url)
    }

    @Test
    fun `re-putting an item refreshes its recency`() {
        SharedArtworkHandoff.put("item-1", entry("https://x/1.jpg"))
        SharedArtworkHandoff.put("item-2", entry("https://x/2.jpg"))
        SharedArtworkHandoff.put("item-3", entry("https://x/3.jpg"))
        SharedArtworkHandoff.put("item-4", entry("https://x/4.jpg"))
        SharedArtworkHandoff.put("item-1", entry("https://x/1b.jpg"))
        SharedArtworkHandoff.put("item-5", entry("https://x/5.jpg"))

        assertEquals("https://x/1b.jpg", SharedArtworkHandoff.peek("item-1")?.url)
        assertNull(SharedArtworkHandoff.peek("item-2"))
    }

    @Test
    fun `clear drops only the named item`() {
        SharedArtworkHandoff.put("item-1", entry())
        SharedArtworkHandoff.put("item-2", entry())

        SharedArtworkHandoff.clear("item-1")

        assertNull(SharedArtworkHandoff.peek("item-1"))
        assertEquals(1, SharedArtworkHandoff.size)
    }
}

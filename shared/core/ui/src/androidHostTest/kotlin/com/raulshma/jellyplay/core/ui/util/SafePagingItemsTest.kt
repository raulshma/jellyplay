package com.raulshma.jellyplay.core.ui.util

import androidx.compose.material3.Text
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.paging.PagingData
import androidx.paging.compose.LazyPagingItems
import androidx.paging.compose.collectAsLazyPagingItems
import androidx.test.platform.app.InstrumentationRegistry
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Rule
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Pins [safeItem] against a REAL [LazyPagingItems] — its constructor is
 * internal, so the only way to hold one is a composition. The lazy layout
 * hands an item lambda an index that was valid at its last measure, so the
 * regression shape is the list shrinking under a composed index: the device
 * crash's `Index: 2, Size: 2` from [LazyPagingItems.get].
 *
 * Reads run on the main thread (the presenter's own): the page store is a
 * plain field the test thread has no happens-before with.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp")
class SafePagingItemsTest {

    @get:Rule
    val composeRule = createComposeRule()

    /** A paged list over a replaceable static source, collected in the rule's composition. */
    private class Harness {
        val source = MutableStateFlow<PagingData<String>>(PagingData.from(emptyList()))
        var items: LazyPagingItems<String>? = null
    }

    private fun Harness.show(initial: List<String>) {
        source.value = PagingData.from(initial)
        composeRule.setContent {
            val collected = source.collectAsLazyPagingItems()
            items = collected
            Text(collected.itemCount.toString())
        }
        awaitCount(initial.size)
    }

    /** Polls the presented count on the main thread, like the layout that measures it. */
    private fun Harness.awaitCount(count: Int) {
        composeRule.waitUntil(5_000) {
            var presented = -1
            InstrumentationRegistry.getInstrumentation().runOnMainSync { presented = requireNotNull(items).itemCount }
            presented == count
        }
    }

    @Test
    fun `a loaded index reads through to the item`() {
        with(Harness()) {
            show(listOf("a", "b", "c"))

            composeRule.runOnIdle {
                val items = requireNotNull(items)
                assertEquals("a", items.safeItem(0))
                assertEquals("c", items.safeItem(2))
            }
        }
    }

    @Test
    fun `an index outside the list reads null where the raw access throws`() {
        with(Harness()) {
            show(listOf("a", "b"))

            composeRule.runOnIdle {
                val items = requireNotNull(items)
                assertFailsWith<IndexOutOfBoundsException> { items[2] }
                assertNull(items.safeItem(2))
                assertNull(items.safeItem(-1))
            }
        }
    }

    @Test
    fun `an index composed against the previous list reads null once the list shrinks`() {
        with(Harness()) {
            show(listOf("a", "b", "c"))

            composeRule.runOnIdle { assertEquals("c", requireNotNull(items).safeItem(2)) }

            source.value = PagingData.from(listOf("a", "b"))
            awaitCount(2)

            composeRule.runOnIdle {
                val items = requireNotNull(items)
                assertFailsWith<IndexOutOfBoundsException> { items[2] }
                assertNull(items.safeItem(2))
                assertEquals("b", items.safeItem(1))
            }
        }
    }
}

package com.raulshma.jellyplay.feature.book

import androidx.compose.ui.graphics.ImageBitmap

/**
 * Identity of one decoded strip/panel slice. `tileTopPx` / `tileHeightPx` are in
 * original (pre-crop, uncropped source) coordinates of the tile slice so cached
 * tiles stay distinct across crop toggles, split halves and target widths.
 * `fingerprint` carries the source revision so a replaced chapter with
 * identical dimensions never serves stale pages from the process-wide cache.
 */
internal data class ComicTileKey(
    val bookKey: String,
    val pageIndex: Int,
    val tileTopPx: Int,
    val tileHeightPx: Int,
    val targetWidthPx: Int,
    val splitHalf: SplitHalf = SplitHalf.FULL,
    val cropApplied: Boolean = false,
    val tileLeftPx: Int = 0,
    val tileWidthPx: Int = 0,
    val fingerprint: String = "",
)

/**
 * Byte-budgeted LRU cache over an access-ordered `LinkedHashMap` (ADR-0027 D11).
 *
 * Every mutation and read holds [lock] so scroll/prefetch coroutines on
 * `Dispatchers.IO`/`Default` and Compose `produceState` readers never race on
 * `LinkedHashMap` rehashing or the running byte counter.
 *
 * Pure JVM/Kotlin collections — pinned by `ByteBudgetedTileCacheTest` in
 * `commonTest`.
 */
internal class ByteBudgetedTileCache<K : Any, V : Any>(
    maxBytes: Long,
    private val sizeOf: (V) -> Long,
) {
    private val lock = Any()
    private val entries = LinkedHashMap<K, V>(16, 0.75f, true)
    private var bytes: Long = 0L
    private var budgetBytes: Long = maxBytes.coerceAtLeast(0L)
    private var protectedKeys: Set<K> = emptySet()

    val currentBytes: Long
        get() = synchronized(lock) { bytes }

    val entryCount: Int
        get() = synchronized(lock) { entries.size }

    val maxBytes: Long
        get() = synchronized(lock) { budgetBytes }

    fun get(key: K): V? = synchronized(lock) { entries[key] }

    fun put(key: K, value: V) {
        val size = sizeOf(value).coerceAtLeast(0L)
        synchronized(lock) {
            if (budgetBytes <= 0L || size > budgetBytes) return@synchronized
            val previous = entries.put(key, value)
            if (previous != null) {
                bytes -= sizeOf(previous).coerceAtLeast(0L)
            }
            bytes += size
            evictEldestUntilFit()
        }
    }

    fun remove(key: K): V? = synchronized(lock) {
        val removed = entries.remove(key)
        if (removed != null) bytes -= sizeOf(removed).coerceAtLeast(0L)
        removed
    }

    /** Sets keys that [trim] and registry memory-pressure trims must keep resident. */
    fun setProtectedKeys(keys: Set<K>) {
        synchronized(lock) { protectedKeys = keys }
    }

    /**
     * Evicts least-recently-used unprotected entries until
     * `currentBytes <= currentBytes * fraction` (fraction clamped to 0..1;
     * protected keys are skipped even if they exceed the target).
     */
    fun trim(fraction: Float) {
        val f = fraction.coerceIn(0f, 1f)
        synchronized(lock) {
            val targetBytes = (bytes * f).toLong()
            val iterator = entries.entries.iterator()
            while (bytes > targetBytes && iterator.hasNext()) {
                val entry = iterator.next()
                if (entry.key in protectedKeys) continue
                bytes -= sizeOf(entry.value).coerceAtLeast(0L)
                iterator.remove()
            }
            if (bytes < 0L) bytes = 0L
        }
    }

    fun evictWhere(predicate: (K) -> Boolean) {
        synchronized(lock) {
            val iterator = entries.entries.iterator()
            while (iterator.hasNext()) {
                val entry = iterator.next()
                if (predicate(entry.key)) {
                    bytes -= sizeOf(entry.value).coerceAtLeast(0L)
                    iterator.remove()
                }
            }
            if (bytes < 0L) bytes = 0L
        }
    }

    fun clear() {
        synchronized(lock) {
            entries.clear()
            bytes = 0L
        }
    }

    fun updateBudget(newMaxBytes: Long) {
        synchronized(lock) {
            budgetBytes = newMaxBytes.coerceAtLeast(0L)
            evictEldestUntilFit()
        }
    }

    private fun evictEldestUntilFit() {
        val iterator = entries.entries.iterator()
        while (bytes > budgetBytes && iterator.hasNext()) {
            val entry = iterator.next()
            bytes -= sizeOf(entry.value).coerceAtLeast(0L)
            iterator.remove()
        }
        if (bytes < 0L) bytes = 0L
    }
}

/**
 * Process-wide singleton registry over the reader's [ByteBudgetedTileCache]
 * (bound per platform in `androidBookPlayerModule` with `memoryClass / 6`
 * capped at 192 MB and `desktopBookPlayerModule` with a JVM-heap budget).
 * `:app`'s `JellyPlayApplication.onTrimMemory` forwards Android
 * `ComponentCallbacks2` trim levels to [onTrimMemory].
 *
 * Public so `:app` can resolve the singleton from Koin and invoke [onTrimMemory].
 */
class ComicTileCacheRegistry(
    maxBytes: Long,
) {
    internal val tileCache: ByteBudgetedTileCache<ComicTileKey, ImageBitmap> =
        ByteBudgetedTileCache(maxBytes = maxBytes) { bitmap -> bitmap.width.toLong() * bitmap.height.toLong() * 4L }

    @Volatile
    private var protectedKeys: Set<ComicTileKey> = emptySet()

    internal fun setProtectedKeys(keys: Set<ComicTileKey>) {
        protectedKeys = keys.toSet()
        tileCache.setProtectedKeys(protectedKeys)
    }

    fun trim(fraction: Float) = tileCache.trim(fraction)

    fun clear() = tileCache.clear()

    /**
     * Android `ComponentCallbacks2` trim-level policy (ADR-0027 D11 / plan §4):
     * - `UI_HIDDEN` (20) / `RUNNING_MODERATE` (5) / `RUNNING_LOW` (10) → trim to 50%.
     * - `RUNNING_CRITICAL` (15) / `BACKGROUND` (40) / `MODERATE` (60) /
     *   `COMPLETE` (80) → evict all off-screen entries (those outside the
     *   visible-viewport protected set).
     * Integer literals mirror `android.content.ComponentCallbacks2` constants
     * so this class stays in `commonMain` and testable without Robolectric.
     */
    fun onTrimMemory(level: Int) {
        when (level) {
            TRIM_MEMORY_RUNNING_MODERATE,
            TRIM_MEMORY_RUNNING_LOW,
            TRIM_MEMORY_UI_HIDDEN,
            -> tileCache.trim(0.5f)

            TRIM_MEMORY_RUNNING_CRITICAL,
            TRIM_MEMORY_BACKGROUND,
            TRIM_MEMORY_MODERATE,
            TRIM_MEMORY_COMPLETE,
            -> {
                val keep = protectedKeys
                tileCache.evictWhere { it !in keep }
            }
        }
    }

    private companion object {
        const val TRIM_MEMORY_RUNNING_MODERATE = 5
        const val TRIM_MEMORY_RUNNING_LOW = 10
        const val TRIM_MEMORY_RUNNING_CRITICAL = 15
        const val TRIM_MEMORY_UI_HIDDEN = 20
        const val TRIM_MEMORY_BACKGROUND = 40
        const val TRIM_MEMORY_MODERATE = 60
        const val TRIM_MEMORY_COMPLETE = 80
    }
}

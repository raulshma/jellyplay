package com.raulshma.jellyplay.feature.book

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapRegionDecoder
import android.graphics.Rect
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.raulshma.jellyplay.core.ui.image.decodeImageBytes
import java.io.ByteArrayInputStream
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

internal actual fun createPageRegionDecoder(
    source: PageSource,
    ioDispatcher: CoroutineDispatcher,
): PageRegionDecoder = AndroidPageRegionDecoder(source, ioDispatcher)

/**
 * Android [PageRegionDecoder]: small access-order LRU (default 4 pages) of
 * compressed entry bytes + open [BitmapRegionDecoder] instances. Negative
 * decoder results (GIF/BMP or unsupported codec — `newInstance` returns null)
 * are cached too, so tiles never re-create decoders for non-region formats and
 * fall straight back to a bounded full decode cropped to the tile rect.
 *
 * Tiles request `Bitmap.Config.HARDWARE` ([regionOptions]); border-crop probes
 * ([decodeSampledArgb]) always decode software `ARGB_8888` so `getPixels` is
 * legal.
 */
internal class AndroidPageRegionDecoder(
    private val source: PageSource,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val maxCachedPages: Int = DEFAULT_MAX_CACHED_PAGES,
) : PageRegionDecoder {

    private class CachedPage(
        val bytes: ByteArray?,
        val decoder: BitmapRegionDecoder?,
        val intrinsicWidth: Int,
        val intrinsicHeight: Int,
    )

    private val lock = Any()
    private val entries = LinkedHashMap<Int, CachedPage>(16, 0.75f, true)
    private val closed = AtomicBoolean(false)

    @Volatile
    internal var decoderOpenAttempts: Int = 0
        private set

    @Volatile
    internal var decoderEvictionCount: Int = 0
        private set

    override fun supportsRegionDecode(pageIndex: Int): Boolean {
        val name = source.pageEntryNames.getOrNull(pageIndex) ?: return false
        return name.substringAfterLast('.', "").lowercase() in REGION_EXTENSIONS
    }

    override suspend fun decodeRegion(pageIndex: Int, srcRect: PageSrcRect, sampleSize: Int): ImageBitmap? =
        withContext(ioDispatcher) { decodeRegionBlocking(pageIndex, srcRect, sampleSize) }

    override suspend fun decodeFullBounded(pageIndex: Int, maxEdge: Int): ImageBitmap? =
        withContext(ioDispatcher) { decodeFullBoundedBlocking(pageIndex, maxEdge) }

    override suspend fun decodeSampledArgb(pageIndex: Int, maxEdge: Int): Pair<IntArray, Pair<Int, Int>>? =
        withContext(ioDispatcher) { decodeSampledArgbBlocking(pageIndex, maxEdge) }

    override fun close() {
        if (closed.compareAndSet(false, true)) {
            synchronized(lock) {
                for (entry in entries.values) {
                    runCatching { entry.decoder?.recycle() }
                }
                entries.clear()
            }
        }
    }

    private fun decodeRegionBlocking(pageIndex: Int, srcRect: PageSrcRect, sampleSize: Int): ImageBitmap? = runCatching {
        if (!srcRect.isValid || closed.get()) return@runCatching null
        val entry = entryFor(pageIndex) ?: return@runCatching null
        val decoder = entry.decoder
        if (decoder != null) {
            val clipped = clipRect(srcRect, decoder.width, decoder.height)
            if (clipped != null) {
                val opts = regionOptions(sampleSize)
                val bmp = synchronized(lock) {
                    if (closed.get() || decoder.isRecycled) null else runCatching { decoder.decodeRegion(clipped, opts) }.getOrNull()
                }
                if (bmp != null) return@runCatching bmp.asImageBitmap()
            }
        }
        // Non-region format (or region miss): bounded full decode cropped to srcRect.
        val bytes = entry.bytes ?: return@runCatching null
        val maxEdge = (maxOf(srcRect.width, srcRect.height) * 2).coerceIn(1024, DEFAULT_MAX_EDGE_PX)
        val full = decodeImageBytes(bytes, maxEdge)?.asAndroidBitmap() ?: return@runCatching null
        cropSoftware(full, srcRect, entry.intrinsicWidth, entry.intrinsicHeight)?.asImageBitmap()
    }.getOrNull()

    private fun decodeFullBoundedBlocking(pageIndex: Int, maxEdge: Int): ImageBitmap? = runCatching {
        if (closed.get()) return@runCatching null
        val entry = entryFor(pageIndex) ?: return@runCatching null
        val bytes = entry.bytes ?: return@runCatching null
        decodeImageBytes(bytes, maxEdge.coerceIn(1, DEFAULT_MAX_EDGE_PX))
    }.getOrNull()

    private fun decodeSampledArgbBlocking(pageIndex: Int, maxEdge: Int): Pair<IntArray, Pair<Int, Int>>? = runCatching {
        if (closed.get()) return@runCatching null
        val entry = entryFor(pageIndex) ?: return@runCatching null
        val bytes = entry.bytes ?: return@runCatching null
        val longest = maxOf(entry.intrinsicWidth, entry.intrinsicHeight)
        if (longest <= 0) return@runCatching null
        val cap = maxEdge.coerceIn(1, DEFAULT_MAX_EDGE_PX)
        var sample = 1
        while (longest / sample > cap && sample < 1024) sample = sample shl 1
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts) ?: return@runCatching null
        if (bmp.config == Bitmap.Config.HARDWARE) {
            bmp.recycle()
            return@runCatching null
        }
        try {
            val w = bmp.width
            val h = bmp.height
            val pixels = IntArray(w * h)
            bmp.getPixels(pixels, 0, w, 0, 0, w, h)
            Pair(pixels, Pair(w, h))
        } finally {
            bmp.recycle()
        }
    }.getOrNull()

    private fun entryFor(pageIndex: Int): CachedPage? {
        if (pageIndex !in 0 until source.pageCount || closed.get()) return null
        synchronized(lock) {
            entries[pageIndex]?.let { return it }
        }
        val bytes = runCatching { source.readBytes(pageIndex) }.getOrNull()
        val intrinsic = bytes?.let(::readIntrinsicBounds)
        val regionDecoder = if (bytes != null && supportsRegionDecode(pageIndex)) {
            synchronized(lock) { decoderOpenAttempts++ }
            openRegionDecoder(bytes)
        } else {
            null
        }
        val entry = CachedPage(
            bytes = bytes,
            decoder = regionDecoder,
            intrinsicWidth = intrinsic?.first ?: 0,
            intrinsicHeight = intrinsic?.second ?: 0,
        )
        synchronized(lock) {
            if (closed.get()) {
                runCatching { entry.decoder?.recycle() }
                return null
            }
            entries[pageIndex]?.let { existing ->
                runCatching { regionDecoder?.recycle() }
                return existing
            }
            entries[pageIndex] = entry
            evictOverflowLocked()
            return entry
        }
    }

    private fun evictOverflowLocked() {
        val limit = maxCachedPages.coerceAtLeast(1)
        val iterator = entries.entries.iterator()
        while (entries.size > limit && iterator.hasNext()) {
            val eldest = iterator.next()
            iterator.remove()
            val decoder = eldest.value.decoder
            if (decoder != null) {
                decoderEvictionCount++
                runCatching { if (!decoder.isRecycled) decoder.recycle() }
            }
        }
    }

    // Two-arg overload is shadowed by Robolectric across API levels (1-arg API 31 overload is not)
    // and delegates to the non-shareable decoder path on real API 31+ runtimes.
    @Suppress("DEPRECATION")
    private fun openRegionDecoder(bytes: ByteArray): BitmapRegionDecoder? = runCatching {
        BitmapRegionDecoder.newInstance(ByteArrayInputStream(bytes), false)
    }.getOrNull()

    private fun readIntrinsicBounds(bytes: ByteArray): Pair<Int, Int>? = runCatching {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
        if (opts.outWidth > 0 && opts.outHeight > 0) Pair(opts.outWidth, opts.outHeight) else null
    }.getOrNull()

    private fun clipRect(srcRect: PageSrcRect, width: Int, height: Int): Rect? {
        val l = srcRect.left.coerceIn(0, width)
        val t = srcRect.top.coerceIn(0, height)
        val r = srcRect.right.coerceIn(0, width)
        val b = srcRect.bottom.coerceIn(0, height)
        return if (r > l && b > t) Rect(l, t, r, b) else null
    }

    private fun cropSoftware(
        full: Bitmap,
        srcRect: PageSrcRect,
        intrinsicWidth: Int,
        intrinsicHeight: Int,
    ): Bitmap? = runCatching {
        val srcW = if (intrinsicWidth > 0) intrinsicWidth else full.width
        val srcH = if (intrinsicHeight > 0) intrinsicHeight else full.height
        val scaleX = full.width.toDouble() / srcW.toDouble()
        val scaleY = full.height.toDouble() / srcH.toDouble()
        val l = (srcRect.left * scaleX).roundToInt().coerceIn(0, full.width)
        val t = (srcRect.top * scaleY).roundToInt().coerceIn(0, full.height)
        val r = (srcRect.right * scaleX).roundToInt().coerceIn(0, full.width)
        val b = (srcRect.bottom * scaleY).roundToInt().coerceIn(0, full.height)
        if (r <= l || b <= t) return@runCatching null
        Bitmap.createBitmap(full, l, t, r - l, b - t)
    }.getOrNull()

    companion object {
        const val DEFAULT_MAX_CACHED_PAGES = 4
        private const val DEFAULT_MAX_EDGE_PX = 4095
        private val REGION_EXTENSIONS = setOf("jpg", "jpeg", "png", "webp")

        /** Tile decode options — HARDWARE config requested so region decodes never allocate app-heap pixel buffers. */
        fun regionOptions(sampleSize: Int): BitmapFactory.Options = BitmapFactory.Options().apply {
            inSampleSize = sampleSize.coerceAtLeast(1)
            inPreferredConfig = Bitmap.Config.HARDWARE
        }
    }
}

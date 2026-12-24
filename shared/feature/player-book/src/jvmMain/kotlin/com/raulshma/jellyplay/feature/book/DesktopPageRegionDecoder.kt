package com.raulshma.jellyplay.feature.book

import androidx.compose.ui.graphics.ImageBitmap
import com.raulshma.jellyplay.core.ui.image.argbPixelsToImageBitmap
import com.raulshma.jellyplay.core.ui.image.decodeImageBytes
import java.awt.Graphics2D
import java.awt.Rectangle
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.util.concurrent.atomic.AtomicBoolean
import javax.imageio.ImageIO
import javax.imageio.ImageReadParam
import javax.imageio.stream.MemoryCacheImageInputStream
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

internal actual fun createPageRegionDecoder(
    source: PageSource,
    ioDispatcher: CoroutineDispatcher,
): PageRegionDecoder = DesktopPageRegionDecoder(source, ioDispatcher)

/**
 * Desktop [PageRegionDecoder] over ImageIO `ImageReadParam.setSourceRegion` +
 * `setSourceSubsampling` for JPEG/PNG, falling back to a bounded full decode
 * cropped to the requested rect for GIF/BMP (and non-power-of-two codec
 * limits). Uses `MemoryCacheImageInputStream` so tile seeks never touch disk
 * cache files.
 */
internal class DesktopPageRegionDecoder(
    private val source: PageSource,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : PageRegionDecoder {

    private val closed = AtomicBoolean(false)

    override fun supportsRegionDecode(pageIndex: Int): Boolean {
        val name = source.pageEntryNames.getOrNull(pageIndex) ?: return false
        return name.substringAfterLast('.', "").lowercase() in REGION_EXTENSIONS
    }

    override suspend fun decodeRegion(pageIndex: Int, srcRect: PageSrcRect, sampleSize: Int): ImageBitmap? =
        withContext(ioDispatcher) { decodeRegionBlocking(pageIndex, srcRect, sampleSize) }

    override suspend fun decodeFullBounded(pageIndex: Int, maxEdge: Int): ImageBitmap? =
        withContext(ioDispatcher) { decodeFullBoundedBlocking(pageIndex, maxEdge) }

    private fun decodeFullBoundedBlocking(pageIndex: Int, maxEdge: Int): ImageBitmap? {
        if (closed.get()) return null
        val bytes = runCatching { source.readBytes(pageIndex) }.getOrNull() ?: return null
        return decodeImageBytes(bytes, maxEdge.coerceIn(1, DEFAULT_MAX_EDGE_PX))
    }

    override suspend fun decodeSampledArgb(pageIndex: Int, maxEdge: Int): Pair<IntArray, Pair<Int, Int>>? =
        withContext(ioDispatcher) { decodeSampledArgbBlocking(pageIndex, maxEdge) }

    override fun close() {
        closed.set(true)
    }

    private fun decodeRegionBlocking(pageIndex: Int, srcRect: PageSrcRect, sampleSize: Int): ImageBitmap? {
        if (!srcRect.isValid || closed.get()) return null
        if (supportsRegionDecode(pageIndex)) {
            val viaRegion = runCatching { decodeRegionImageIo(pageIndex, srcRect, sampleSize) }.getOrNull()
            if (viaRegion != null) return viaRegion
        }
        return runCatching { decodeRegionFallback(pageIndex, srcRect) }.getOrNull()
    }

    private fun decodeRegionImageIo(pageIndex: Int, srcRect: PageSrcRect, sampleSize: Int): ImageBitmap? {
        val stream = source.openEntryStream(pageIndex) ?: return null
        stream.use { s ->
            MemoryCacheImageInputStream(s).use { iis ->
                val readers = ImageIO.getImageReaders(iis)
                if (!readers.hasNext()) return null
                val reader = readers.next()
                try {
                    reader.input = iis
                    val w = reader.getWidth(0)
                    val h = reader.getHeight(0)
                    val rect = clipRectangle(srcRect, w, h) ?: return null
                    val param: ImageReadParam = reader.defaultReadParam
                    param.setSourceRegion(rect)
                    val sample = sampleSize.coerceIn(1, MAX_IIO_SUBSAMPLING)
                    param.setSourceSubsampling(sample, sample, 0, 0)
                    val decoded = reader.read(0, param) ?: return null
                    return decoded.toArgbImageBitmap()
                } finally {
                    runCatching { reader.dispose() }
                }
            }
        }
    }

    private fun decodeRegionFallback(pageIndex: Int, srcRect: PageSrcRect): ImageBitmap? {
        val bytes = source.readBytes(pageIndex) ?: return null
        val full = decodeBoundedBufferedImage(bytes, DEFAULT_MAX_EDGE_PX) ?: return null
        val dims = source.openEntryStream(pageIndex)?.use { stream ->
            runCatching { platformImageBoundsDecoder().readBounds(stream) }.getOrNull()
        }
        val srcW = dims?.widthPx ?: full.width
        val srcH = dims?.heightPx ?: full.height
        val scaleX = full.width.toDouble() / srcW.toDouble()
        val scaleY = full.height.toDouble() / srcH.toDouble()
        val l = (srcRect.left * scaleX).roundToInt().coerceIn(0, full.width)
        val t = (srcRect.top * scaleY).roundToInt().coerceIn(0, full.height)
        val r = (srcRect.right * scaleX).roundToInt().coerceIn(0, full.width)
        val b = (srcRect.bottom * scaleY).roundToInt().coerceIn(0, full.height)
        if (r <= l || b <= t) return null
        val sub = full.getSubimage(l, t, r - l, b - t)
        return sub.toArgbImageBitmap()
    }

    private fun decodeSampledArgbBlocking(pageIndex: Int, maxEdge: Int): Pair<IntArray, Pair<Int, Int>>? = runCatching {
        if (closed.get()) return@runCatching null
        val bytes = source.readBytes(pageIndex) ?: return@runCatching null
        val scaled = decodeBoundedBufferedImage(bytes, maxEdge.coerceIn(1, DEFAULT_MAX_EDGE_PX)) ?: return@runCatching null
        val argb = if (scaled.type == BufferedImage.TYPE_INT_ARGB) scaled else toTypeArgb(scaled)
        val w = argb.width
        val h = argb.height
        val pixels = IntArray(w * h)
        argb.getRGB(0, 0, w, h, pixels, 0, w)
        Pair(pixels, Pair(w, h))
    }.getOrNull()

    private fun decodeBoundedBufferedImage(bytes: ByteArray, maxEdge: Int): BufferedImage? {
        val decoded = ImageIO.read(ByteArrayInputStream(bytes)) ?: return null
        val longest = maxOf(decoded.width, decoded.height)
        if (longest <= 0) return null
        if (longest <= maxEdge) return toTypeArgb(decoded)
        val scale = maxEdge.toDouble() / longest
        val w = (decoded.width * scale).roundToInt().coerceAtLeast(1)
        val h = (decoded.height * scale).roundToInt().coerceAtLeast(1)
        val out = BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB)
        val g: Graphics2D = out.createGraphics()
        try {
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR)
            g.drawImage(decoded, 0, 0, w, h, null)
        } finally {
            g.dispose()
        }
        return out
    }

    private fun toTypeArgb(src: BufferedImage): BufferedImage {
        if (src.type == BufferedImage.TYPE_INT_ARGB) return src
        val out = BufferedImage(src.width, src.height, BufferedImage.TYPE_INT_ARGB)
        val g = out.createGraphics()
        try {
            g.drawImage(src, 0, 0, null)
        } finally {
            g.dispose()
        }
        return out
    }

    private fun BufferedImage.toArgbImageBitmap(): ImageBitmap {
        val w = width
        val h = height
        val pixels = IntArray(w * h)
        getRGB(0, 0, w, h, pixels, 0, w)
        return argbPixelsToImageBitmap(pixels, w, h)
    }

    private fun clipRectangle(srcRect: PageSrcRect, width: Int, height: Int): Rectangle? {
        val l = srcRect.left.coerceIn(0, width)
        val t = srcRect.top.coerceIn(0, height)
        val r = srcRect.right.coerceIn(0, width)
        val b = srcRect.bottom.coerceIn(0, height)
        return if (r > l && b > t) Rectangle(l, t, r - l, b - t) else null
    }

    companion object {
        private const val DEFAULT_MAX_EDGE_PX = 4095
        private const val MAX_IIO_SUBSAMPLING = 8
        private val REGION_EXTENSIONS = setOf("jpg", "jpeg", "png")
    }
}

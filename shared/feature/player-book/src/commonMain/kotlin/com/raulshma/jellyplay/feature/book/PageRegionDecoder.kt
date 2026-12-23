package com.raulshma.jellyplay.feature.book

import androidx.compose.ui.graphics.ImageBitmap
import kotlin.math.roundToInt

/**
 * Exclusive-bottom/right rectangle in original source-image pixel coordinates
 * (ADR-0027 §5.2 region decode seam).
 */
internal data class PageSrcRect(
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
) {
    val width: Int get() = right - left
    val height: Int get() = bottom - top
    val isValid: Boolean get() = left >= 0 && top >= 0 && right > left && bottom > top
}

/**
 * Platform region/subsampling decode seam for comic pages (ADR-0027 D11).
 *
 * [decodeRegion] must return pixels matching [srcRect] (sampled by
 * `sampleSize`): region-capable codecs decode only that sub-rectangle; formats
 * without region support fall back to a bounded full decode cropped to
 * [srcRect] so callers never branch on codec capability for sizing.
 */
internal interface PageRegionDecoder : AutoCloseable {
    fun supportsRegionDecode(pageIndex: Int): Boolean

    suspend fun decodeRegion(pageIndex: Int, srcRect: PageSrcRect, sampleSize: Int): ImageBitmap?

    /** Decodes the whole page with longest edge ≤ `maxEdge` (always `< 4096` or at [maxEdge] when smaller). */
    suspend fun decodeFullBounded(pageIndex: Int, maxEdge: Int): ImageBitmap?

    /**
     * Software ARGB_8888 pixels + `(width, height)` for [BorderCropScanner].
     * Never backed by a HARDWARE bitmap (`getPixels` on HARDWARE throws).
     */
    suspend fun decodeSampledArgb(pageIndex: Int, maxEdge: Int): Pair<IntArray, Pair<Int, Int>>?

    override fun close()
}

/** One vertical strip tile's slice in source pixel coordinates. */
internal data class TileSpan(
    val index: Int,
    val srcTopPx: Int,
    val srcBottomPx: Int,
    val sampleSize: Int,
) {
    val srcHeightPx: Int get() = srcBottomPx - srcTopPx
}

/**
 * Pure vertical-tile + subsample math for Webtoon strips (ADR-0027 §5.2):
 * tiles taller than [TILE_SPLIT_THRESHOLD_PX] source pixels split into
 * balanced slices targeting ~[TARGET_TILE_HEIGHT_PX] logical pixels at the
 * DPR-scaled viewport width (within [MIN_TILE_HEIGHT_PX]..[MAX_TILE_HEIGHT_PX]
 * for uniform strips), fixing 4000 px blur and 20,000 px OOM.
 */
internal object WebtoonTileMath {
    const val MIN_TILE_HEIGHT_PX = 1024
    const val TARGET_TILE_HEIGHT_PX = 1280
    const val MAX_TILE_HEIGHT_PX = 1536
    const val TILE_SPLIT_THRESHOLD_PX = 2048
    const val MAX_SAMPLE_SIZE = 16

    /** Largest power-of-two `inSampleSize` whose ceil-decoded width stays `>= targetWidthPx` (capped at [MAX_SAMPLE_SIZE]). */
    fun sampleSizeFor(sourceWidthPx: Int, targetWidthPx: Int): Int {
        if (sourceWidthPx <= 0 || targetWidthPx <= 0) return 1
        var sample = 1
        while (sample * 2 <= MAX_SAMPLE_SIZE && ceilDiv(sourceWidthPx, sample * 2) >= targetWidthPx) {
            sample *= 2
        }
        return sample
    }

    /**
     * Balanced tile spans in source coordinates. `cropTopPx` offsets spans into
     * original image space so returned `srcTopPx`/`srcBottomPx` feed
     * [PageSrcRect] directly.
     */
    fun tileSpans(cropTopPx: Int, cropWidthPx: Int, cropHeightPx: Int, targetWidthPx: Int): List<TileSpan> {
        if (cropWidthPx <= 0 || cropHeightPx <= 0 || targetWidthPx <= 0) return emptyList()
        val top = cropTopPx.coerceAtLeast(0)
        val sample = sampleSizeFor(cropWidthPx, targetWidthPx)
        if (cropHeightPx <= TILE_SPLIT_THRESHOLD_PX) {
            return listOf(TileSpan(0, top, top + cropHeightPx, sample))
        }
        val srcPerLogical = cropWidthPx.toDouble() / targetWidthPx.toDouble()
        val targetTileSrcHeight = (TARGET_TILE_HEIGHT_PX * srcPerLogical).roundToInt().coerceAtLeast(1)
        val count = ceilDiv(cropHeightPx, targetTileSrcHeight).coerceAtLeast(1)
        return (0 until count).map { i ->
            val start = top + (i.toLong() * cropHeightPx.toLong() / count).toInt()
            val end = top + ((i + 1).toLong() * cropHeightPx.toLong() / count).toInt()
            TileSpan(i, start, end, sample)
        }
    }

    private fun ceilDiv(a: Int, b: Int): Int = ((a.toLong() + b - 1) / b).toInt()
}

/** Half of a source rect for wide-page splitting (SINGLE layout LEFT/RIGHT halves). */
internal fun splitRectForHalf(rect: PageSrcRect, half: SplitHalf): PageSrcRect = when (half) {
    SplitHalf.FULL -> rect
    SplitHalf.LEFT -> PageSrcRect(rect.left, rect.top, rect.left + rect.width / 2, rect.bottom)
    SplitHalf.RIGHT -> PageSrcRect(rect.left + rect.width / 2, rect.top, rect.right, rect.bottom)
}

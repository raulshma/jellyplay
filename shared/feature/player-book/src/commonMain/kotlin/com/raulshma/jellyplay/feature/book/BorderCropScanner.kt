package com.raulshma.jellyplay.feature.book

import com.raulshma.jellyplay.core.model.LocalPageMetrics

/**
 * Exclusive-right/bottom border-crop rectangle in intrinsic source pixels:
 * `left`/`top` inclusive, `right`/`bottom` exclusive — so a full-frame page is
 * `(0, 0, widthPx, heightPx)` and `cropLeft = null` in [LocalPageMetrics]
 * unambiguously means "not yet scanned" (ADR-0027 D11).
 */
internal data class BorderCropRect(
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
) {
    val width: Int get() = (right - left).coerceAtLeast(0)
    val height: Int get() = (bottom - top).coerceAtLeast(0)
    val isValid: Boolean get() = right > left && bottom > top

    fun isFullFrame(intrinsicWidth: Int, intrinsicHeight: Int): Boolean =
        left == 0 && top == 0 && right == intrinsicWidth && bottom == intrinsicHeight
}

/**
 * Pure luminance bounding-box border detector (ADR-0027 D11).
 *
 * Operates on a downsampled ARGB `IntArray` (`maxEdge` 256–400 px via
 * `PageRegionDecoder.decodeSampledArgb`), runs off `Dispatchers.Default`, and
 * scales the detected rect back to intrinsic `(widthPx, heightPx)` for caching
 * in `local_page_metrics_cache`.
 *
 * Safety invariants:
 *  - Border mode chosen from page corners (white luma ≥ 245 or black luma ≤ 12);
 *    pages with neither neutral white nor black borders are never cropped.
 *  - Uniform blank pages (no non-border pixel anywhere) return `null` — never
 *    collapsed to a point.
 *  - Per-edge crop is capped at 30% of the page dimension, so no page can ever
 *    be cropped below 40% of its original width/height.
 *  - Callers scale/run this on `Dispatchers.Default`, never on the main thread.
 */
internal object BorderCropScanner {

    const val WHITE_LUMINANCE_THRESHOLD: Int = 245
    const val BLACK_LUMINANCE_THRESHOLD: Int = 12
    const val MAX_CROP_FRACTION_PER_EDGE: Double = 0.30
    const val DEFAULT_PROBE_MAX_EDGE: Int = 320

    fun detect(
        sampled: Pair<IntArray, Pair<Int, Int>>,
        intrinsicWidth: Int,
        intrinsicHeight: Int,
    ): BorderCropRect? = detect(
        pixels = sampled.first,
        sampleWidth = sampled.second.first,
        sampleHeight = sampled.second.second,
        intrinsicWidth = intrinsicWidth,
        intrinsicHeight = intrinsicHeight,
    )

    fun detect(
        pixels: IntArray,
        sampleWidth: Int,
        sampleHeight: Int,
        intrinsicWidth: Int,
        intrinsicHeight: Int,
    ): BorderCropRect? {
        if (sampleWidth <= 0 || sampleHeight <= 0 ||
            intrinsicWidth <= 0 || intrinsicHeight <= 0 ||
            pixels.size < sampleWidth.toLong() * sampleHeight.toLong()
        ) {
            return null
        }

        val whiteMode = detectWhiteBorderMode(pixels, sampleWidth, sampleHeight) ?: return null

        val firstRow = (0 until sampleHeight).firstOrNull { y ->
            val rowStart = y * sampleWidth
            (0 until sampleWidth).any { x -> !isBorderPixel(pixels[rowStart + x], whiteMode) }
        } ?: return null
        val lastRow = (sampleHeight - 1 downTo firstRow).firstOrNull { y ->
            val rowStart = y * sampleWidth
            (0 until sampleWidth).any { x -> !isBorderPixel(pixels[rowStart + x], whiteMode) }
        } ?: return null

        val firstCol = (0 until sampleWidth).firstOrNull { x ->
            (firstRow..lastRow).any { y -> !isBorderPixel(pixels[y * sampleWidth + x], whiteMode) }
        } ?: return null
        val lastCol = (sampleWidth - 1 downTo firstCol).firstOrNull { x ->
            (firstRow..lastRow).any { y -> !isBorderPixel(pixels[y * sampleWidth + x], whiteMode) }
        } ?: return null

        val maxHorizontalMargin = (sampleWidth * MAX_CROP_FRACTION_PER_EDGE).toInt()
        val maxVerticalMargin = (sampleHeight * MAX_CROP_FRACTION_PER_EDGE).toInt()
        val leftMargin = firstCol.coerceIn(0, maxHorizontalMargin)
        val rightMargin = (sampleWidth - 1 - lastCol).coerceIn(0, maxHorizontalMargin)
        val topMargin = firstRow.coerceIn(0, maxVerticalMargin)
        val bottomMargin = (sampleHeight - 1 - lastRow).coerceIn(0, maxVerticalMargin)

        if (leftMargin == 0 && rightMargin == 0 && topMargin == 0 && bottomMargin == 0) return null

        val cropSampleLeft = leftMargin
        val cropSampleTop = topMargin
        val cropSampleRight = sampleWidth - rightMargin
        val cropSampleBottom = sampleHeight - bottomMargin
        if (cropSampleRight <= cropSampleLeft || cropSampleBottom <= cropSampleTop) return null

        val left = scaleToIntrinsic(cropSampleLeft, intrinsicWidth, sampleWidth)
        val top = scaleToIntrinsic(cropSampleTop, intrinsicHeight, sampleHeight)
        val right = scaleToIntrinsic(cropSampleRight, intrinsicWidth, sampleWidth)
        val bottom = scaleToIntrinsic(cropSampleBottom, intrinsicHeight, sampleHeight)
        if (right <= left || bottom <= top) return null
        return BorderCropRect(left, top, right, bottom)
    }

    private fun detectWhiteBorderMode(pixels: IntArray, width: Int, height: Int): Boolean? {
        val corners = intArrayOf(
            pixels[0],
            pixels[width - 1],
            pixels[(height - 1) * width],
            pixels[height * width - 1],
        )
        var whiteCorners = 0
        var blackCorners = 0
        for (c in corners) {
            val luma = lumaOf(c)
            if (luma >= WHITE_LUMINANCE_THRESHOLD) whiteCorners++
            else if (luma <= BLACK_LUMINANCE_THRESHOLD) blackCorners++
        }
        if (whiteCorners > blackCorners && whiteCorners >= 2) return true
        if (blackCorners > whiteCorners && blackCorners >= 2) return false
        val topLeftLuma = lumaOf(corners[0])
        return when {
            topLeftLuma >= WHITE_LUMINANCE_THRESHOLD -> true
            topLeftLuma <= BLACK_LUMINANCE_THRESHOLD -> false
            else -> null
        }
    }

    private fun isBorderPixel(argb: Int, whiteMode: Boolean): Boolean {
        val luma = lumaOf(argb)
        return if (whiteMode) luma >= WHITE_LUMINANCE_THRESHOLD else luma <= BLACK_LUMINANCE_THRESHOLD
    }

    private fun lumaOf(argb: Int): Int {
        val r = (argb ushr 16) and 0xFF
        val g = (argb ushr 8) and 0xFF
        val b = argb and 0xFF
        return (299 * r + 587 * g + 114 * b) / 1000
    }

    private fun scaleToIntrinsic(sampleCoord: Int, intrinsicDim: Int, sampleDim: Int): Int {
        val scaled = (sampleCoord.toLong() * intrinsicDim.toLong() + sampleDim / 2L) / sampleDim
        return scaled.toInt().coerceIn(0, intrinsicDim)
    }
}

/** Resolves the active crop rect for [metrics] honoring the `autoCropBorders` toggle. */
internal fun effectiveCropRectFor(metrics: LocalPageMetrics, autoCropBorders: Boolean): BorderCropRect =
    if (autoCropBorders) metrics.effectiveCropRect()
    else BorderCropRect(0, 0, metrics.widthPx, metrics.heightPx)

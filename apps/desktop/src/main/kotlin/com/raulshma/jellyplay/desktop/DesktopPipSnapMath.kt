package com.raulshma.jellyplay.desktop

import kotlin.math.hypot
import kotlin.math.roundToInt

/** Screen-space work-area rectangle in logical dp coordinates. */
internal data class PipScreenBounds(
    val x: Int,
    val y: Int,
    val width: Int,
    val height: Int,
)

/** Logical dp size of the floating mini-PiP window. */
internal data class PipWindowSize(
    val width: Int,
    val height: Int,
)

/** Logical dp top-left position of the floating mini-PiP window. */
internal data class PipWindowOrigin(
    val x: Int,
    val y: Int,
)

/**
 * Pure geometry math for the Desktop floating mini-PiP window: aspect-locked
 * sizing, screen work-area clamping, and nearest-corner magnetic snapping.
 */
internal object DesktopPipSnapMath {
    const val MIN_WIDTH_DP: Int = 240
    const val MAX_WIDTH_DP: Int = 720
    const val DEFAULT_WIDTH_DP: Int = 420
    const val MIN_HEIGHT_DP: Int = 135
    const val CORNER_MARGIN_DP: Int = 24

    /**
     * Computes an aspect-locked [PipWindowSize] for [requestedWidth] and
     * [aspectRatio] (`width / height`), honoring width/height bounds.
     */
    fun computeAspectLockedSize(
        requestedWidth: Int,
        aspectRatio: Float,
        minWidth: Int = MIN_WIDTH_DP,
        maxWidth: Int = MAX_WIDTH_DP,
    ): PipWindowSize {
        val safeRatio = aspectRatio.coerceIn(0.5f, 3.0f)
        val clampedWidth = requestedWidth.coerceIn(minWidth, maxWidth)
        val computedHeight = (clampedWidth / safeRatio).roundToInt().coerceAtLeast(MIN_HEIGHT_DP)
        return PipWindowSize(width = clampedWidth, height = computedHeight)
    }

    /**
     * Clamps [origin] so the floating window stays completely inside [screen].
     */
    fun clampToScreen(
        origin: PipWindowOrigin,
        size: PipWindowSize,
        screen: PipScreenBounds,
    ): PipWindowOrigin {
        val maxX = (screen.x + screen.width - size.width).coerceAtLeast(screen.x)
        val maxY = (screen.y + screen.height - size.height).coerceAtLeast(screen.y)
        return PipWindowOrigin(
            x = origin.x.coerceIn(screen.x, maxX),
            y = origin.y.coerceIn(screen.y, maxY),
        )
    }

    /**
     * Default initial anchor: bottom-right corner inset by [margin].
     */
    fun defaultCornerOrigin(
        size: PipWindowSize,
        screen: PipScreenBounds,
        margin: Int = CORNER_MARGIN_DP,
    ): PipWindowOrigin = clampToScreen(
        origin = PipWindowOrigin(
            x = screen.x + screen.width - size.width - margin,
            y = screen.y + screen.height - size.height - margin,
        ),
        size = size,
        screen = screen,
    )

    /**
     * Snaps [origin] to the nearest of the four inset corners of [screen].
     */
    fun snapToNearestCorner(
        origin: PipWindowOrigin,
        size: PipWindowSize,
        screen: PipScreenBounds,
        margin: Int = CORNER_MARGIN_DP,
    ): PipWindowOrigin {
        val leftX = screen.x + margin
        val rightX = (screen.x + screen.width - size.width - margin).coerceAtLeast(screen.x)
        val topY = screen.y + margin
        val bottomY = (screen.y + screen.height - size.height - margin).coerceAtLeast(screen.y)

        val candidates = listOf(
            PipWindowOrigin(leftX, topY),
            PipWindowOrigin(rightX, topY),
            PipWindowOrigin(leftX, bottomY),
            PipWindowOrigin(rightX, bottomY),
        )
        return candidates.minBy { candidate ->
            hypot((candidate.x - origin.x).toDouble(), (candidate.y - origin.y).toDouble())
        }
    }
}

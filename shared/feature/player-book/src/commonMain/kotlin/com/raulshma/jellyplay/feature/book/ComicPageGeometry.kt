package com.raulshma.jellyplay.feature.book

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.raulshma.jellyplay.core.datastore.reader.ReadingDirection
import com.raulshma.jellyplay.core.datastore.reader.WideRotation
import com.raulshma.jellyplay.core.datastore.reader.ZoomStart
import com.raulshma.jellyplay.core.model.LocalPageMetrics
import kotlin.math.roundToInt

internal fun LocalPageMetrics.comicBounds(crop: Boolean): BorderCropRect =
    if (crop) effectiveCropRect() else BorderCropRect(0, 0, widthPx, heightPx)

internal fun comicDisplaySize(view: Size, page: Size, fit: ReaderFitMode): Size {
    if (page.width <= 0 || page.height <= 0) return view
    val x = view.width / page.width
    val y = view.height / page.height
    val ratio = when (fit) {
        ReaderFitMode.STRETCH -> return view
        ReaderFitMode.FIT_HEIGHT -> y
        ReaderFitMode.FIT_WIDTH -> x
        ReaderFitMode.FIT_PAGE -> minOf(x, y)
        ReaderFitMode.ORIGINAL -> 1f
        ReaderFitMode.SMART -> minOf(1f, x, y)
    }
    return Size(page.width * ratio, page.height * ratio)
}

/** Display geometry stays in source coordinates, independent of the current raster sample. */
internal class ComicPan(
    val view: Size,
    val base: Size,
    private val start: ZoomStart,
    private val direction: ReadingDirection,
) {
    var visual by mutableFloatStateOf(1f)
        private set
    val maxX get() = ((base.width * visual - view.width) / 2f).coerceAtLeast(0f)
    val maxY get() = ((base.height * visual - view.height) / 2f).coerceAtLeast(0f)
    private fun origin() = Offset(when (start) {
        ZoomStart.CENTER -> 0f
        ZoomStart.LEFT -> maxX
        ZoomStart.RIGHT -> if (maxX == 0f) 0f else -maxX
        ZoomStart.AUTO -> if (direction == ReadingDirection.RTL && maxX > 0f) -maxX else maxX
    }, maxY)

    var pan by mutableStateOf(origin())
        private set

    fun zoomTo(scale: Float, focus: Offset = Offset.Zero) {
        val old = visual
        visual = scale.coerceIn(1f, MAX_VISUAL_ZOOM_SCALE)
        pan = if (visual == 1f) origin() else clamp(focus + (pan - focus) * (visual / old))
    }

    // Offset equality distinguishes signed zeros. Keep axes with no overflow exactly at +0.
    private fun clamp(offset: Offset) = Offset(
        if (maxX == 0f) 0f else offset.x.coerceIn(-maxX, maxX),
        if (maxY == 0f) 0f else offset.y.coerceIn(-maxY, maxY),
    )

    fun move(delta: Offset): Offset {
        val desired = pan + delta
        pan = clamp(desired)
        return desired - pan
    }

    fun navigate(forward: Boolean): Boolean {
        val before = pan
        val step = if (forward) -0.9f else 0.9f
        move(Offset(0f, view.height * step))
        if (pan == before) {
            move(Offset(view.width * step * if (direction == ReadingDirection.RTL) -1f else 1f, 0f))
            if (pan != before) pan = pan.copy(y = if (forward || maxY == 0f) maxY else -maxY)
        }
        return before != pan
    }
}

internal fun DrawScope.drawComicPage(
    bitmap: ImageBitmap,
    rotation: WideRotation,
    colorFilter: ColorFilter?,
    display: Size = size,
    pan: Offset = Offset.Zero,
    highQuality: Boolean = false,
) {
    val degrees = when (rotation) {
        WideRotation.OFF -> 0f
        WideRotation.CLOCKWISE -> 90f
        WideRotation.COUNTERCLOCKWISE -> -90f
    }
    val w = if (degrees == 0f) display.width else display.height
    val h = if (degrees == 0f) display.height else display.width
    val pivot = center + pan
    rotate(degrees, pivot) {
        drawImage(
            bitmap,
            dstOffset = IntOffset((pivot.x - w / 2).roundToInt(), (pivot.y - h / 2).roundToInt()),
            dstSize = IntSize(w.roundToInt().coerceAtLeast(1), h.roundToInt().coerceAtLeast(1)),
            colorFilter = colorFilter,
            filterQuality = if (highQuality) androidx.compose.ui.graphics.FilterQuality.High
                else androidx.compose.ui.graphics.FilterQuality.Low,
        )
    }
}

/** Slots are already in reading order, including right-to-left spreads. */
internal fun panBeforeTurn(
    cells: List<VirtualPageSlot>,
    forward: Boolean,
    panForPage: (Int) -> ComicPan?,
): Boolean = (if (forward) cells else cells.asReversed()).any {
    panForPage(it.pageIndex)?.navigate(forward) == true
}

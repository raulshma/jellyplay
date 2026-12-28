package com.raulshma.jellyplay.feature.book

import com.raulshma.jellyplay.core.datastore.reader.ReadingDirection
import com.raulshma.jellyplay.core.datastore.reader.TapZonePreset
import com.raulshma.jellyplay.feature.book.epub.EpubTapZone

/**
 * Physical tap-zone geometries + direction/inversion fold into the ONE shared
 * [readerNavDecision] funnel (ADR-0027 D14). Presets pick a physical screen
 * side (`LEFT`, `RIGHT`, `CENTER`, or `null` for guarded-ignore); [direction]
 * maps physical sides to FORWARD/BACKWARD through [readerNavDecision], and
 * [invertTapZones] swaps FORWARD↔BACKWARD without touching swipe direction.
 *
 * Pure — pinned by `TapZonePolicyTest` in `commonTest`.
 */
internal object TapZonePolicy {

    fun resolveTapZoneAction(
        x: Float,
        y: Float,
        width: Float,
        height: Float,
        preset: TapZonePreset,
        direction: ReadingDirection,
        invertTapZones: Boolean,
        sheetOpen: Boolean = false,
        selectionActive: Boolean = false,
        mirrorX: Boolean = false,
        mirrorY: Boolean = false,
    ): ReaderNavDecision {
        if (sheetOpen || selectionActive || width <= 0f || height <= 0f) return ReaderNavDecision.IGNORE
        val nx = (x / width).coerceIn(0f, 1f).let { if (mirrorX) 1f - it else it }
        val ny = (y / height).coerceIn(0f, 1f).let { if (mirrorY) 1f - it else it }

        val physicalZone: EpubTapZone? = when (preset) {
            TapZonePreset.SIDES, TapZonePreset.FRAME, TapZonePreset.CORNER, TapZonePreset.BOOK -> when {
                preset == TapZonePreset.FRAME && ny < 1f / 3 -> EpubTapZone.LEFT
                preset == TapZonePreset.FRAME && ny > 2f / 3 -> EpubTapZone.RIGHT
                preset == TapZonePreset.BOOK && ny < 1f / 3 -> EpubTapZone.CENTER
                nx < 1f / 3 -> EpubTapZone.LEFT
                nx > 2f / 3 || preset == TapZonePreset.BOOK -> EpubTapZone.RIGHT
                preset == TapZonePreset.CORNER && ny > 2f / 3 -> EpubTapZone.RIGHT
                else -> EpubTapZone.CENTER
            }
            TapZonePreset.L_SHAPED -> lShapedZone(nx, ny)
            TapZonePreset.LEFT_HANDED -> lShapedZone(1f - nx, ny)
            TapZonePreset.EDGE -> when {
                nx < 0.25f -> EpubTapZone.LEFT
                nx > 0.75f -> EpubTapZone.RIGHT
                else -> EpubTapZone.CENTER
            }
            TapZonePreset.KINDLISH -> when {
                ny < 0.15f -> EpubTapZone.CENTER
                nx < 0.25f -> EpubTapZone.LEFT
                else -> EpubTapZone.RIGHT
            }
            TapZonePreset.DISABLED -> when {
                nx >= 0.25f && nx <= 0.75f && ny >= 0.25f && ny <= 0.75f -> EpubTapZone.CENTER
                else -> null
            }
        }

        val base = if (physicalZone == null) {
            ReaderNavDecision.IGNORE
        } else {
            readerNavDecision(physicalZone, direction, sheetOpen = false, selectionActive = false)
        }
        if (!invertTapZones) return base
        return when (base) {
            ReaderNavDecision.FORWARD -> ReaderNavDecision.BACKWARD
            ReaderNavDecision.BACKWARD -> ReaderNavDecision.FORWARD
            ReaderNavDecision.TOGGLE_CONTROLS -> ReaderNavDecision.TOGGLE_CONTROLS
            ReaderNavDecision.IGNORE -> ReaderNavDecision.IGNORE
        }
    }

    private fun lShapedZone(nx: Float, ny: Float): EpubTapZone = when {
        nx < 0.25f || ny < 0.25f -> EpubTapZone.LEFT
        nx > 0.75f || ny > 0.75f -> EpubTapZone.RIGHT
        else -> EpubTapZone.CENTER
    }

    /**
     * Pan-to-turn-page decision while zoomed (ADR-0027 D14): overscrolling past
     * the `panX >= maxPanX` clamp with positive overscroll maps to the physical
     * LEFT tap action, and past the `panX <= -maxPanX` clamp with negative
     * overscroll maps to the physical RIGHT tap action (both resolved through
     * [readerNavDecision] so LTR/RTL stay consistent with paging). Only fires
     * when `maxPanX > 0` (actually zoomed/pannable) and beyond [thresholdPx].
     * Never affected by `invertTapZones` (pan/swipe direction is unchanged).
     */
    fun shouldTurnPageOnEdgeOverscroll(
        panX: Float,
        maxPanX: Float,
        overscrollPx: Float,
        direction: ReadingDirection,
        thresholdPx: Float,
    ): ReaderNavDecision? {
        if (maxPanX <= 0f || thresholdPx <= 0f) return null
        return when {
            panX >= maxPanX - 1f && overscrollPx > thresholdPx ->
                readerNavDecision(EpubTapZone.LEFT, direction)
            panX <= -maxPanX + 1f && overscrollPx < -thresholdPx ->
                readerNavDecision(EpubTapZone.RIGHT, direction)
            else -> null
        }
    }
}

/** Top-level delegates matching the plan's function-level naming for tests/callers. */
internal fun resolveTapZoneAction(
    x: Float,
    y: Float,
    width: Float,
    height: Float,
    preset: TapZonePreset,
    direction: ReadingDirection,
    invertTapZones: Boolean,
    sheetOpen: Boolean = false,
    selectionActive: Boolean = false,
): ReaderNavDecision = TapZonePolicy.resolveTapZoneAction(
    x, y, width, height, preset, direction, invertTapZones, sheetOpen, selectionActive,
)

internal fun shouldTurnPageOnEdgeOverscroll(
    panX: Float,
    maxPanX: Float,
    overscrollPx: Float,
    direction: ReadingDirection,
    thresholdPx: Float,
): ReaderNavDecision? = TapZonePolicy.shouldTurnPageOnEdgeOverscroll(
    panX, maxPanX, overscrollPx, direction, thresholdPx,
)

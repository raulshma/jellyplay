package com.raulshma.jellyplay.feature.book

import com.raulshma.jellyplay.core.datastore.reader.ReadingDirection
import com.raulshma.jellyplay.core.datastore.reader.TapZonePreset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class TapZonePolicyTest {

    private fun tap(
        x: Float,
        y: Float,
        preset: TapZonePreset,
        direction: ReadingDirection = ReadingDirection.LTR,
        invert: Boolean = false,
        sheetOpen: Boolean = false,
        selectionActive: Boolean = false,
        width: Float = 1000f,
        height: Float = 1000f,
    ): ReaderNavDecision = resolveTapZoneAction(
        x = x,
        y = y,
        width = width,
        height = height,
        preset = preset,
        direction = direction,
        invertTapZones = invert,
        sheetOpen = sheetOpen,
        selectionActive = selectionActive,
    )

    @Test
    fun `L_SHAPED top and left are back bottom and right are forward center controls in LTR`() {
        assertEquals(ReaderNavDecision.BACKWARD, tap(10f, 500f, TapZonePreset.L_SHAPED))
        assertEquals(ReaderNavDecision.BACKWARD, tap(500f, 10f, TapZonePreset.L_SHAPED))
        assertEquals(ReaderNavDecision.BACKWARD, tap(500f, 120f, TapZonePreset.L_SHAPED))
        assertEquals(ReaderNavDecision.FORWARD, tap(990f, 500f, TapZonePreset.L_SHAPED))
        assertEquals(ReaderNavDecision.FORWARD, tap(500f, 990f, TapZonePreset.L_SHAPED))
        assertEquals(ReaderNavDecision.TOGGLE_CONTROLS, tap(500f, 500f, TapZonePreset.L_SHAPED))
    }

    @Test
    fun `L_SHAPED respects RTL direction`() {
        assertEquals(ReaderNavDecision.FORWARD, tap(10f, 500f, TapZonePreset.L_SHAPED, ReadingDirection.RTL))
        assertEquals(ReaderNavDecision.BACKWARD, tap(990f, 500f, TapZonePreset.L_SHAPED, ReadingDirection.RTL))
        assertEquals(ReaderNavDecision.TOGGLE_CONTROLS, tap(500f, 500f, TapZonePreset.L_SHAPED, ReadingDirection.RTL))
    }

    @Test
    fun `EDGE uses outer 25 percent horizontally regardless of y`() {
        assertEquals(ReaderNavDecision.BACKWARD, tap(100f, 10f, TapZonePreset.EDGE))
        assertEquals(ReaderNavDecision.BACKWARD, tap(100f, 990f, TapZonePreset.EDGE))
        assertEquals(ReaderNavDecision.FORWARD, tap(900f, 10f, TapZonePreset.EDGE))
        assertEquals(ReaderNavDecision.FORWARD, tap(900f, 990f, TapZonePreset.EDGE))
        assertEquals(ReaderNavDecision.TOGGLE_CONTROLS, tap(500f, 10f, TapZonePreset.EDGE))
        assertEquals(ReaderNavDecision.TOGGLE_CONTROLS, tap(250f, 500f, TapZonePreset.EDGE))
        assertEquals(ReaderNavDecision.TOGGLE_CONTROLS, tap(750f, 500f, TapZonePreset.EDGE))
    }

    @Test
    fun `KINDLISH uses top 15 percent for controls narrow left back wide right forward`() {
        assertEquals(ReaderNavDecision.TOGGLE_CONTROLS, tap(100f, 50f, TapZonePreset.KINDLISH))
        assertEquals(ReaderNavDecision.TOGGLE_CONTROLS, tap(900f, 149f, TapZonePreset.KINDLISH))
        assertEquals(ReaderNavDecision.BACKWARD, tap(100f, 160f, TapZonePreset.KINDLISH))
        assertEquals(ReaderNavDecision.FORWARD, tap(400f, 500f, TapZonePreset.KINDLISH))
        assertEquals(ReaderNavDecision.FORWARD, tap(990f, 990f, TapZonePreset.KINDLISH))
    }

    @Test
    fun `LEFT_HANDED mirrors L geometry`() {
        assertEquals(ReaderNavDecision.FORWARD, tap(10f, 500f, TapZonePreset.LEFT_HANDED))
        assertEquals(ReaderNavDecision.BACKWARD, tap(990f, 500f, TapZonePreset.LEFT_HANDED))
        assertEquals(ReaderNavDecision.BACKWARD, tap(500f, 50f, TapZonePreset.LEFT_HANDED))
        assertEquals(ReaderNavDecision.FORWARD, tap(500f, 950f, TapZonePreset.LEFT_HANDED))
        assertEquals(ReaderNavDecision.TOGGLE_CONTROLS, tap(500f, 500f, TapZonePreset.LEFT_HANDED))
    }

    @Test
    fun `DISABLED toggles controls only inside center box and ignores outside`() {
        assertEquals(ReaderNavDecision.TOGGLE_CONTROLS, tap(500f, 500f, TapZonePreset.DISABLED))
        assertEquals(ReaderNavDecision.TOGGLE_CONTROLS, tap(250f, 750f, TapZonePreset.DISABLED))
        assertEquals(ReaderNavDecision.IGNORE, tap(10f, 500f, TapZonePreset.DISABLED))
        assertEquals(ReaderNavDecision.IGNORE, tap(990f, 500f, TapZonePreset.DISABLED))
        assertEquals(ReaderNavDecision.IGNORE, tap(500f, 10f, TapZonePreset.DISABLED))
        assertEquals(ReaderNavDecision.IGNORE, tap(500f, 990f, TapZonePreset.DISABLED))
        assertEquals(ReaderNavDecision.IGNORE, tap(10f, 500f, TapZonePreset.DISABLED, invert = true))
    }

    @Test
    fun `invertTapZones swaps FORWARD and BACKWARD only`() {
        assertEquals(ReaderNavDecision.FORWARD, tap(10f, 500f, TapZonePreset.EDGE, invert = true))
        assertEquals(ReaderNavDecision.BACKWARD, tap(990f, 500f, TapZonePreset.EDGE, invert = true))
        assertEquals(ReaderNavDecision.TOGGLE_CONTROLS, tap(500f, 500f, TapZonePreset.EDGE, invert = true))
        assertEquals(
            ReaderNavDecision.BACKWARD,
            tap(10f, 500f, TapZonePreset.EDGE, direction = ReadingDirection.RTL, invert = true),
        )
    }

    @Test
    fun `sheet open selection active or degenerate size returns IGNORE`() {
        assertEquals(ReaderNavDecision.IGNORE, tap(10f, 500f, TapZonePreset.EDGE, sheetOpen = true))
        assertEquals(ReaderNavDecision.IGNORE, tap(10f, 500f, TapZonePreset.EDGE, selectionActive = true))
        assertEquals(ReaderNavDecision.IGNORE, tap(10f, 500f, TapZonePreset.EDGE, width = 0f))
        assertEquals(ReaderNavDecision.IGNORE, tap(10f, 500f, TapZonePreset.EDGE, height = 0f))
        assertEquals(ReaderNavDecision.IGNORE, tap(10f, 500f, TapZonePreset.EDGE, sheetOpen = true, invert = true))
    }

    @Test
    fun `overscroll turns only past threshold while pannable and never when unzoomed`() {
        assertEquals(
            ReaderNavDecision.BACKWARD,
            shouldTurnPageOnEdgeOverscroll(100f, 100f, 120f, ReadingDirection.LTR, 80f),
        )
        assertEquals(
            ReaderNavDecision.FORWARD,
            shouldTurnPageOnEdgeOverscroll(-100f, 100f, -120f, ReadingDirection.LTR, 80f),
        )
        assertEquals(
            ReaderNavDecision.FORWARD,
            shouldTurnPageOnEdgeOverscroll(100f, 100f, 120f, ReadingDirection.RTL, 80f),
        )
        assertEquals(
            ReaderNavDecision.BACKWARD,
            shouldTurnPageOnEdgeOverscroll(-100f, 100f, -120f, ReadingDirection.RTL, 80f),
        )
        assertNull(shouldTurnPageOnEdgeOverscroll(50f, 100f, 200f, ReadingDirection.LTR, 80f))
        assertNull(shouldTurnPageOnEdgeOverscroll(100f, 100f, 50f, ReadingDirection.LTR, 80f))
        assertNull(shouldTurnPageOnEdgeOverscroll(0f, 0f, 500f, ReadingDirection.LTR, 80f))
        assertNull(shouldTurnPageOnEdgeOverscroll(100f, 100f, 200f, ReadingDirection.LTR, 0f))
    }
}

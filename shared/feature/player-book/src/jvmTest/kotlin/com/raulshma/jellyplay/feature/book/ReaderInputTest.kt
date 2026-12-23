package com.raulshma.jellyplay.feature.book

import androidx.compose.ui.input.key.Key
import com.raulshma.jellyplay.core.datastore.reader.ReadingDirection
import com.raulshma.jellyplay.core.datastore.reader.TapZonePreset
import com.raulshma.jellyplay.feature.book.epub.EpubTapZone
import com.raulshma.jellyplay.feature.book.epub.tapZoneFor
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * Pins the ONE content-input decision ([readerNavDecision]) every input path
 * funnels through — native paged tap zones, JS-reported taps, swipes — plus
 * the shared thirds resolver ([tapZoneFor]) it composes with: direction-aware
 * thirds (physical-left input pages forward under RTL, backward under LTR),
 * the guards (sheet-open / live-selection → ignore), the broken-geometry
 * degrade (center → chrome toggle, never a page turn), the volume-key paging
 * mapping and the animated-turn gating.
 */
class ReaderInputTest {

    @Test
    fun `left zone pages backward under LTR`() {
        assertEquals(ReaderNavDecision.BACKWARD, readerNavDecision(EpubTapZone.LEFT, ReadingDirection.LTR))
    }

    @Test
    fun `right zone pages forward under LTR`() {
        assertEquals(ReaderNavDecision.FORWARD, readerNavDecision(EpubTapZone.RIGHT, ReadingDirection.LTR))
    }

    @Test
    fun `left zone pages forward under RTL (manga mapping)`() {
        assertEquals(ReaderNavDecision.FORWARD, readerNavDecision(EpubTapZone.LEFT, ReadingDirection.RTL))
        assertEquals(ReaderNavDecision.BACKWARD, readerNavDecision(EpubTapZone.RIGHT, ReadingDirection.RTL))
    }

    @Test
    fun `center zone always toggles the chrome`() {
        assertEquals(ReaderNavDecision.TOGGLE_CONTROLS, readerNavDecision(EpubTapZone.CENTER, ReadingDirection.LTR))
        assertEquals(ReaderNavDecision.TOGGLE_CONTROLS, readerNavDecision(EpubTapZone.CENTER, ReadingDirection.RTL))
    }

    @Test
    fun `isForwardFromLeft names the single direction predicate`() {
        assertEquals(true, ReadingDirection.RTL.isForwardFromLeft())
        assertEquals(false, ReadingDirection.LTR.isForwardFromLeft())
    }

    // ------------------------------------------------------------------
    // The composed funnel: gesture thirds → zone → direction-aware action
    // ------------------------------------------------------------------

    @Test
    fun `gesture thirds resolve and map direction-aware through one funnel`() {
        // LTR: leading third backward, trailing third forward, center chrome.
        assertEquals(
            ReaderNavDecision.BACKWARD,
            readerNavDecision(tapZoneFor(40.0, 400.0), ReadingDirection.LTR),
        )
        assertEquals(
            ReaderNavDecision.FORWARD,
            readerNavDecision(tapZoneFor(360.0, 400.0), ReadingDirection.LTR),
        )
        assertEquals(
            ReaderNavDecision.TOGGLE_CONTROLS,
            readerNavDecision(tapZoneFor(200.0, 400.0), ReadingDirection.LTR),
        )
        // RTL (manga): the same thirds flip.
        assertEquals(
            ReaderNavDecision.FORWARD,
            readerNavDecision(tapZoneFor(40.0, 400.0), ReadingDirection.RTL),
        )
        assertEquals(
            ReaderNavDecision.BACKWARD,
            readerNavDecision(tapZoneFor(360.0, 400.0), ReadingDirection.RTL),
        )
    }

    @Test
    fun `broken geometry degrades to the chrome toggle — never a page turn`() {
        // The WebView geometry report failing (width 0/absent, x outside the
        // viewport) must yield the harmless chrome toggle under BOTH
        // directions, not a page turn.
        for (direction in ReadingDirection.entries) {
            assertEquals(ReaderNavDecision.TOGGLE_CONTROLS, readerNavDecision(tapZoneFor(null, 400.0), direction))
            assertEquals(ReaderNavDecision.TOGGLE_CONTROLS, readerNavDecision(tapZoneFor(40.0, null), direction))
            assertEquals(ReaderNavDecision.TOGGLE_CONTROLS, readerNavDecision(tapZoneFor(40.0, 0.0), direction))
            assertEquals(ReaderNavDecision.TOGGLE_CONTROLS, readerNavDecision(tapZoneFor(900.0, 400.0), direction))
            assertEquals(ReaderNavDecision.TOGGLE_CONTROLS, readerNavDecision(tapZoneFor(-5.0, 400.0), direction))
        }
    }

    // ------------------------------------------------------------------
    // The guards (the JS-tap path folds them; native keys/zones never do)
    // ------------------------------------------------------------------

    @Test
    fun `sheet-open and live-selection inputs are ignored`() {
        assertEquals(
            ReaderNavDecision.IGNORE,
            readerNavDecision(EpubTapZone.RIGHT, ReadingDirection.LTR, sheetOpen = true, selectionActive = false),
        )
        assertEquals(
            ReaderNavDecision.IGNORE,
            readerNavDecision(EpubTapZone.RIGHT, ReadingDirection.LTR, sheetOpen = false, selectionActive = true),
        )
    }

    // ------------------------------------------------------------------
    // Volume-key paging (physical mapping, like PageUp/PageDown)
    // ------------------------------------------------------------------

    @Test
    fun `volume down pages forward`() {
        assertEquals(ReaderNavDecision.FORWARD, volumeKeyPagingAction(Key.VolumeDown))
    }

    @Test
    fun `volume up pages backward`() {
        assertEquals(ReaderNavDecision.BACKWARD, volumeKeyPagingAction(Key.VolumeUp))
    }

    @Test
    fun `non-volume keys map to nothing`() {
        assertNull(volumeKeyPagingAction(Key.PageDown))
        assertNull(volumeKeyPagingAction(Key.DirectionLeft))
        assertNull(volumeKeyPagingAction(Key.Escape))
    }

    // ------------------------------------------------------------------
    // Animated page-turn gating
    // ------------------------------------------------------------------

    @Test
    fun `programmatic turns animate only when the preference is on`() {
        assertEquals(PageTurnScroll.ANIMATED, pageTurnScroll(animatedPageTurns = true))
        assertEquals(PageTurnScroll.SNAP, pageTurnScroll(animatedPageTurns = false))
    }

    @Test
    fun `space pages forward and shift space pages backward independent of direction`() {
        assertEquals(ReaderNavDecision.FORWARD, readerKeyAction(Key.Spacebar, shiftPressed = false, direction = ReadingDirection.LTR, volumeKeyPaging = false))
        assertEquals(ReaderNavDecision.BACKWARD, readerKeyAction(Key.Spacebar, shiftPressed = true, direction = ReadingDirection.LTR, volumeKeyPaging = false))
        assertEquals(ReaderNavDecision.FORWARD, readerKeyAction(Key.Spacebar, shiftPressed = false, direction = ReadingDirection.RTL, volumeKeyPaging = false))
        assertEquals(ReaderNavDecision.BACKWARD, readerKeyAction(Key.Spacebar, shiftPressed = true, direction = ReadingDirection.RTL, volumeKeyPaging = false))
    }

    @Test
    fun `readerKeyAction keeps arrows page keys and volume precedence`() {
        assertEquals(ReaderNavDecision.FORWARD, readerKeyAction(Key.DirectionLeft, false, ReadingDirection.RTL, false))
        assertEquals(ReaderNavDecision.BACKWARD, readerKeyAction(Key.DirectionLeft, false, ReadingDirection.LTR, false))
        assertEquals(ReaderNavDecision.FORWARD, readerKeyAction(Key.PageDown, false, ReadingDirection.RTL, false))
        assertNull(readerKeyAction(Key.VolumeDown, false, ReadingDirection.LTR, false))
        assertEquals(ReaderNavDecision.FORWARD, readerKeyAction(Key.VolumeDown, false, ReadingDirection.LTR, true))
        assertEquals(ReaderNavDecision.FORWARD, readerKeyAction(Key.Enter, false, ReadingDirection.LTR, false))
    }

    @Test
    fun `enter pages forward off tv and is left to chrome toggle on tv`() {
        // Non-TV: Enter is a reading-order forward turn (independent of RTL like Space).
        assertEquals(ReaderNavDecision.FORWARD, readerKeyAction(Key.Enter, false, ReadingDirection.LTR, false, isTv = false))
        assertEquals(ReaderNavDecision.FORWARD, readerKeyAction(Key.Enter, false, ReadingDirection.RTL, false, isTv = false))
        // TV: Enter is left unconsumed by paging so bubble chromeToggleKey can toggle chrome.
        assertNull(readerKeyAction(Key.Enter, false, ReadingDirection.LTR, false, isTv = true))
        assertNull(readerKeyAction(Key.Enter, false, ReadingDirection.RTL, false, isTv = true))
        // D-pad center / Menu stay out of readerKeyAction on both form factors.
        assertNull(readerKeyAction(Key.DirectionCenter, false, ReadingDirection.LTR, false, isTv = false))
        assertNull(readerKeyAction(Key.Menu, false, ReadingDirection.LTR, false, isTv = true))
    }

    @Test
    fun `stylus scroll maps vertical axis first and horizontal fallback physically`() {
        assertEquals(ReaderNavDecision.FORWARD, stylusScrollNavDecision(axisVScroll = 1f, axisHScroll = -1f))
        assertEquals(ReaderNavDecision.BACKWARD, stylusScrollNavDecision(axisVScroll = -0.5f, axisHScroll = 1f))
        assertEquals(ReaderNavDecision.FORWARD, stylusScrollNavDecision(axisVScroll = 0f, axisHScroll = 2f))
        assertEquals(ReaderNavDecision.BACKWARD, stylusScrollNavDecision(axisVScroll = 0f, axisHScroll = -2f))
        assertNull(stylusScrollNavDecision(axisVScroll = 0f, axisHScroll = 0f))
    }

    @Test
    fun `stylus scroll debounce consumes first tick then only after window elapses`() {
        val t0 = 10_000L
        assertEquals(t0, stylusScrollDebouncedEventTime(t0, lastConsumedEventTimeMs = -1L))
        assertNull(stylusScrollDebouncedEventTime(t0 + 299L, lastConsumedEventTimeMs = t0))
        assertEquals(t0 + 300L, stylusScrollDebouncedEventTime(t0 + 300L, lastConsumedEventTimeMs = t0))
        assertEquals(t0 + 600L, stylusScrollDebouncedEventTime(t0 + 600L, lastConsumedEventTimeMs = t0 + 300L))
    }

    @Test
    fun `readerTapAction routes presets through TapZonePolicy and null preset through legacy thirds`() {
        // Legacy thirds (preset null) keep the broken-geometry chrome-toggle fallback.
        assertEquals(ReaderNavDecision.TOGGLE_CONTROLS, readerTapAction(0f, 0f, width = 0f, height = 800f, preset = null, direction = ReadingDirection.LTR))
        assertEquals(ReaderNavDecision.BACKWARD, readerTapAction(x = 50f, y = 400f, width = 1000f, height = 800f, preset = null, direction = ReadingDirection.LTR))
        assertEquals(ReaderNavDecision.FORWARD, readerTapAction(x = 50f, y = 400f, width = 1000f, height = 800f, preset = null, direction = ReadingDirection.LTR, invertTapZones = true))

        // EDGE preset ignores 30% zone (center), LEFT at 10%, invert swaps sides not center.
        assertEquals(ReaderNavDecision.BACKWARD, readerTapAction(x = 100f, y = 400f, width = 1000f, height = 800f, preset = TapZonePreset.EDGE, direction = ReadingDirection.LTR))
        assertEquals(ReaderNavDecision.TOGGLE_CONTROLS, readerTapAction(x = 300f, y = 400f, width = 1000f, height = 800f, preset = TapZonePreset.EDGE, direction = ReadingDirection.LTR))
        assertEquals(ReaderNavDecision.FORWARD, readerTapAction(x = 100f, y = 400f, width = 1000f, height = 800f, preset = TapZonePreset.EDGE, direction = ReadingDirection.LTR, invertTapZones = true))
        // Preset non-null degrades broken geometry to IGNORE (TapZonePolicy guard).
        assertEquals(ReaderNavDecision.IGNORE, readerTapAction(x = 0f, y = 0f, width = 0f, height = 0f, preset = TapZonePreset.EDGE, direction = ReadingDirection.LTR))
        // L_SHAPED: top strip is back zone even when x is centered.
        assertEquals(ReaderNavDecision.BACKWARD, readerTapAction(x = 500f, y = 100f, width = 1000f, height = 800f, preset = TapZonePreset.L_SHAPED, direction = ReadingDirection.LTR))
        // LEFT_HANDED mirrors L_SHAPED: right strip back, left side forward in LTR.
        assertEquals(ReaderNavDecision.FORWARD, readerTapAction(x = 100f, y = 600f, width = 1000f, height = 800f, preset = TapZonePreset.LEFT_HANDED, direction = ReadingDirection.LTR))
        // DISABLED: only center toggles, elsewhere ignored.
        assertEquals(ReaderNavDecision.TOGGLE_CONTROLS, readerTapAction(x = 500f, y = 400f, width = 1000f, height = 800f, preset = TapZonePreset.DISABLED, direction = ReadingDirection.LTR))
        assertEquals(ReaderNavDecision.IGNORE, readerTapAction(x = 50f, y = 400f, width = 1000f, height = 800f, preset = TapZonePreset.DISABLED, direction = ReadingDirection.LTR))
    }

    @Test
    fun `stylus button mapping forwards on primary and backs on barrel with invert`() {
        assertEquals(ReaderNavDecision.FORWARD, stylusButtonNavDecision(StylusButton.PRIMARY))
        assertEquals(ReaderNavDecision.BACKWARD, stylusButtonNavDecision(StylusButton.SECONDARY))
        assertEquals(ReaderNavDecision.BACKWARD, stylusButtonNavDecision(StylusButton.PRIMARY, invertTapZones = true))
        assertEquals(ReaderNavDecision.FORWARD, stylusButtonNavDecision(StylusButton.SECONDARY, invertTapZones = true))
    }
}

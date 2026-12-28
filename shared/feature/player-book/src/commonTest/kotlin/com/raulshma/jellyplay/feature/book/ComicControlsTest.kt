package com.raulshma.jellyplay.feature.book

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.key.Key
import com.raulshma.jellyplay.core.datastore.reader.*
import com.raulshma.jellyplay.core.model.BookSource
import com.raulshma.jellyplay.core.model.LocalChapter
import com.raulshma.jellyplay.core.model.LocalEntryFormat
import com.raulshma.jellyplay.core.model.LocalPageMetrics
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ComicControlsTest {
    @Test
    fun scopedSharedValuesBeatLessSpecificStripSettings() {
        val global = ReaderSlice(
            comicMode = ComicReadingMode.WEBTOON_GAPS,
            comicOptions = ComicOptions(stripCrop = true, stripZones = TapZonePreset.FRAME, stripInvert = true),
        )
        val shared = SeriesReaderProfile(autoCropBorders = false, tapZonePreset = TapZonePreset.BOOK, invertTapZones = false)
        val strip = SeriesReaderProfile(stripCrop = true, stripZones = TapZonePreset.FRAME, stripInvert = true)
        val pagerOnly = SeriesReaderProfile().copy(autoCropBorders = false, tapZonePreset = TapZonePreset.BOOK, invertTapZones = false)
        val inherited = resolveEffectiveComicProfile(global, strip, pagerOnly, null, null, null, false)
        assertTrue(inherited.autoCropBorders)
        assertEquals(TapZonePreset.FRAME, inherited.tapZonePreset)
        assertTrue(inherited.invertTapZones)
        for ((series, chapter) in listOf(shared to null, strip to shared)) {
            val result = resolveEffectiveComicProfile(global, series, chapter, null, null, null, false)
            assertFalse(result.autoCropBorders)
            assertEquals(TapZonePreset.BOOK, result.tapZonePreset)
            assertFalse(result.invertTapZones)
        }
    }

    @Test
    fun stripAndPagerPreferencesInheritPerAxis() {
        val global = ReaderSlice(comicOptions = ComicOptions(stripMirrorX = true, fit = ComicFit.SMART))
        val series = SeriesReaderProfile(
            stripRotation = WideRotation.CLOCKWISE, stripCrop = true, stripZones = TapZonePreset.BOOK,
            splitWidePages = true, orientation = OrientationLock.LOCKED_PORTRAIT,
        )
        fun profile(mode: ComicReadingMode) = resolveEffectiveComicProfile(
            global, series, SeriesReaderProfile(mode = mode, stripCrop = false, mirrorY = true),
            null, null, null, false,
        )
        val strip = profile(ComicReadingMode.WEBTOON)
        assertTrue(strip.mirrorX)
        assertFalse(strip.mirrorY)
        assertFalse(strip.autoCropBorders)
        assertEquals(TapZonePreset.BOOK, strip.tapZonePreset)
        assertEquals(WideRotation.CLOCKWISE, strip.rotation)
        val vertical = profile(ComicReadingMode.PAGED_VERTICAL)
        assertFalse(vertical.isWebtoon)
        assertEquals(ReadingDirection.LTR, vertical.direction)
        assertTrue(vertical.mirrorY)
        assertFalse(vertical.mirrorX)
        assertTrue(vertical.splitWidePages)
        assertEquals(ComicFit.SMART, vertical.options.fit)
        assertEquals(OrientationLock.LOCKED_PORTRAIT, vertical.orientationLock)
    }

    @Test
    fun automaticStripMotionFollowsElapsedTimeAndBoundsStalls() {
        assertEquals(1f, stripFrameFraction(20_000_000, 8) * 400, 0.0001f)
        assertEquals(1f, stripFrameFraction(10_000_000, 8) * 800, 0.0001f)
        assertEquals(0.1f, stripFrameFraction(9_000_000_000L, 1))
        assertEquals(0f, stripFrameFraction(-1, 0))
    }

    @Test
    fun fitAndPanRespectIntrinsicDimensions() {
        val view = Size(400f, 600f)
        val page = Size(200f, 900f)
        assertEquals(Size(400f, 1800f), comicDisplaySize(view, page, ComicFit.FIT_WIDTH))
        assertEquals(view, comicDisplaySize(view, page, ComicFit.STRETCH))
        assertEquals(page, comicDisplaySize(view, page, ComicFit.ORIGINAL))
        assertEquals(Size(100f, 100f), comicDisplaySize(view, Size(100f, 100f), ComicFit.SMART))
        assertEquals(1200, computeRenderWidth(ComicFit.FIT_HEIGHT, 400, 600, 800f, 400f))
        val wide = LocalPageMetrics("id", "v1", 0, 1600, 800)
        assertEquals(600, comicBaseTargetWidth(wide, false, SplitHalf.FULL, 400, 600, ComicFit.FIT_PAGE, WideRotation.CLOCKWISE))
        assertEquals(400, comicBaseTargetWidth(wide, false, SplitHalf.FULL, 400, 600, ComicFit.FIT_PAGE))
        assertEquals(0.4f, webtoonColumnWidthFraction(10, 50))
        val pan = ComicPan(view, Size(400f, 1800f), ZoomStart.AUTO, ReadingDirection.LTR)
        assertEquals(600f, pan.pan.y)
        repeat(3) { assertTrue(pan.navigate(true)) }
        assertFalse(pan.navigate(true))
        assertEquals(-600f, pan.pan.y)
        assertTrue(pan.navigate(false))
        val rtl = ComicPan(view, Size(1200f, 600f), ZoomStart.AUTO, ReadingDirection.RTL)
        assertEquals(-400f, rtl.pan.x)
        assertTrue(rtl.navigate(true))
        rtl.zoomTo(3f)
        rtl.move(Offset(10000f, -10000f))
        assertEquals(Offset(1600f, -600f), rtl.pan)
        rtl.zoomTo(1f)
        assertEquals(-400f, rtl.pan.x)
    }

    @Test
    fun spreadPansTrailingPageBeforeTurning() {
        val cells = listOf(VirtualPageSlot(0), VirtualPageSlot(1))
        val view = Size(400f, 600f)
        val pans = listOf(view, Size(400f, 900f)).map { ComicPan(view, it, ZoomStart.AUTO, ReadingDirection.LTR) }
        assertTrue(panBeforeTurn(cells, true, pans::get))
        assertEquals(-150f, pans[1].pan.y)
        assertFalse(panBeforeTurn(cells, true, pans::get))
        assertTrue(panBeforeTurn(cells, false, pans::get))
    }

    @Test
    fun independentMirrorsAndPhysicalKeys() {
        fun tap(x: Float, y: Float, horizontal: Boolean, vertical: Boolean) = readerTapAction(
            x, y, 100f, 100f, TapZonePreset.FRAME, ReadingDirection.LTR,
            mirrorX = horizontal, mirrorY = vertical,
        )
        assertEquals(ReaderNavDecision.FORWARD, tap(5f, 50f, true, false))
        assertEquals(ReaderNavDecision.BACKWARD, tap(5f, 5f, true, false))
        assertEquals(ReaderNavDecision.FORWARD, tap(5f, 5f, false, true))
        assertEquals(ReaderNavDecision.TOGGLE_CONTROLS, tap(50f, 50f, true, true))
        assertEquals(ReaderNavDecision.BACKWARD, volumeKeyPagingAction(Key.VolumeDown, inverted = true))
        assertEquals(ReaderNavDecision.FORWARD, readerKeyAction(Key.DirectionDown, false, ReadingDirection.LTR, false, vertical = true))
        assertEquals(4, railPage(50f, 100, 9))
        assertEquals(0, railPage(-1f, 0, 1))
        assertEquals(8, railPage(110f, 100, 9))
    }

    @Test
    fun reversingHalvesDoesNotReverseSourceOrder() {
        val metrics = mapOf(0 to LocalPageMetrics("id", "v1", 0, 1600, 600))
        val slots = buildPageSlots(2, metrics, ReadingLayout.SINGLE, false, true, ReadingDirection.RTL, true)
        assertEquals(listOf(SplitHalf.LEFT, SplitHalf.RIGHT, SplitHalf.FULL), slots.flatten().map { it.splitHalf })
        assertEquals(listOf(0, 0, 1), slots.flatten().map { it.pageIndex })
    }

    @Test
    fun filteredNeighborsPreserveVolumesAndUnnumberedChapters() {
        fun chapter(id: String, number: Double?, volume: Double = 1.0, read: Boolean = false) = LocalChapter(
            id, "series", id, id, LocalEntryFormat.CBZ, id, id,
            chapterNumber = number, volumeNumber = volume, isRead = read,
        )
        val chapters = listOf(
            chapter("first", null), chapter("read", 1.0, read = true), chapter("current", 2.0),
            chapter("copy", 2.0), chapter("otherVolume", 2.0, volume = 2.0),
        )
        val seq = ChapterSequence(ChapterLink(BookSource.LocalChapter("current"), "Current"), null, null, chapters)
        val filtered = seq.filtered(skipRead = true, skipDuplicates = true)
        assertEquals(BookSource.LocalChapter("first"), filtered.previous?.source)
        assertEquals(BookSource.LocalChapter("otherVolume"), filtered.next?.source)
        assertEquals(BookSource.LocalChapter("copy"), seq.filtered(true, false).next?.source)
    }

    @Test
    fun pageActionsAreModalAndNamesCannotEscapeTheExportDirectory() {
        val sheets = ReaderSheetStack()
        sheets.pageActions = 0
        assertTrue(sheets.open)
        sheets.pageActions = null
        assertFalse(sheets.open)
        assertEquals("___Foo_Bar", safePageName("../Foo:Bar"))
        assertEquals("JellyPlay", safePageName(" "))
    }
}

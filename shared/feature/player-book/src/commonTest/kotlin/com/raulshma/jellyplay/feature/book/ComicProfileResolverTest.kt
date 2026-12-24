package com.raulshma.jellyplay.feature.book

import com.raulshma.jellyplay.core.datastore.reader.AutoSpreadMode
import com.raulshma.jellyplay.core.datastore.reader.ColorFilterPreset
import com.raulshma.jellyplay.core.datastore.reader.ComicReadingMode
import com.raulshma.jellyplay.core.datastore.reader.ReaderBackground
import com.raulshma.jellyplay.core.datastore.reader.ReaderSlice
import com.raulshma.jellyplay.core.datastore.reader.ReaderStore
import com.raulshma.jellyplay.core.datastore.reader.ReadingDirection
import com.raulshma.jellyplay.core.datastore.reader.ReadingLayout
import com.raulshma.jellyplay.core.datastore.reader.SeriesReaderProfile
import com.raulshma.jellyplay.core.datastore.reader.TapZonePreset
import com.raulshma.jellyplay.core.model.ComicInfo
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ComicProfileResolverTest {

    private fun resolve(
        global: ReaderSlice = ReaderSlice(),
        series: SeriesReaderProfile? = null,
        chapter: SeriesReaderProfile? = null,
        legacyDirection: ReadingDirection? = null,
        legacyLayout: ReadingLayout? = null,
        autoHint: AutoDetectedComicHint? = null,
        aspectSuggestsWebtoon: Boolean = false,
    ): EffectiveComicProfile = resolveEffectiveComicProfile(
        global = global,
        seriesProfile = series,
        chapterOverride = chapter,
        legacyDirection = legacyDirection,
        legacyLayout = legacyLayout,
        autoHint = autoHint,
        aspectSuggestsWebtoon = aspectSuggestsWebtoon,
    )

    @Test
    fun `chapter override beats series, legacy, autoHint, aspect and global`() {
        val global = ReaderSlice(
            comicMode = ComicReadingMode.PAGED_LTR,
            colorFilterWarmth = 10,
            coverOffset = true,
        )
        val profile = resolve(
            global = global,
            series = SeriesReaderProfile(mode = ComicReadingMode.PAGED_RTL, colorFilterWarmth = 30, coverOffset = true),
            chapter = SeriesReaderProfile(mode = ComicReadingMode.WEBTOON_GAPS, colorFilterWarmth = 80, coverOffset = false),
            legacyDirection = ReadingDirection.LTR,
            autoHint = AutoDetectedComicHint(ComicReadingMode.PAGED_RTL),
            aspectSuggestsWebtoon = true,
        )
        assertEquals(ComicReadingMode.WEBTOON_GAPS, profile.mode)
        assertEquals(80, profile.colorFilterWarmth)
        assertFalse(profile.coverOffset)
        assertTrue(profile.isWebtoon)
        assertEquals(8, profile.effectiveWebtoonGapDp)
    }

    @Test
    fun `series profile beats legacy direction layout autoHint aspect and global`() {
        val global = ReaderSlice(comicMode = ComicReadingMode.PAGED_LTR, autoSpread = AutoSpreadMode.ALWAYS)
        val profile = resolve(
            global = global,
            series = SeriesReaderProfile(
                mode = ComicReadingMode.WEBTOON,
                layout = ReadingLayout.DOUBLE,
                autoSpread = AutoSpreadMode.OFF,
                background = ReaderBackground.WHITE,
                colorFilterPreset = ColorFilterPreset.SEPIA,
                tapZonePreset = TapZonePreset.KINDLISH,
            ),
            legacyDirection = ReadingDirection.RTL,
            legacyLayout = ReadingLayout.SINGLE,
            autoHint = AutoDetectedComicHint(ComicReadingMode.PAGED_RTL),
            aspectSuggestsWebtoon = true,
        )
        assertEquals(ComicReadingMode.WEBTOON, profile.mode)
        assertEquals(ReadingLayout.DOUBLE, profile.layout)
        assertEquals(AutoSpreadMode.OFF, profile.autoSpread)
        assertEquals(ReaderBackground.WHITE, profile.background)
        assertEquals(ColorFilterPreset.SEPIA, profile.colorFilterPreset)
        assertEquals(TapZonePreset.KINDLISH, profile.tapZonePreset)
    }

    @Test
    fun `legacy chapter maps outrank autoHint aspect and global`() {
        val rtl = resolve(
            legacyDirection = ReadingDirection.RTL,
            legacyLayout = ReadingLayout.DOUBLE,
            autoHint = AutoDetectedComicHint(ComicReadingMode.WEBTOON),
            aspectSuggestsWebtoon = true,
        )
        assertEquals(ComicReadingMode.PAGED_RTL, rtl.mode)
        assertEquals(ReadingDirection.RTL, rtl.direction)
        assertFalse(rtl.isWebtoon)
        assertEquals(ReadingLayout.DOUBLE, rtl.layout)

        val ltr = resolve(
            legacyDirection = ReadingDirection.LTR,
            autoHint = AutoDetectedComicHint(ComicReadingMode.WEBTOON),
        )
        assertEquals(ComicReadingMode.PAGED_LTR, ltr.mode)
    }

    @Test
    fun `autoHint outranks aspect heuristic which outranks global`() {
        val global = ReaderSlice(comicMode = ComicReadingMode.PAGED_LTR)
        val fromHint = resolve(
            global = global,
            autoHint = AutoDetectedComicHint(ComicReadingMode.PAGED_RTL),
            aspectSuggestsWebtoon = true,
        )
        assertEquals(ComicReadingMode.PAGED_RTL, fromHint.mode)

        val fromAspect = resolve(global = global, autoHint = null, aspectSuggestsWebtoon = true)
        assertEquals(ComicReadingMode.WEBTOON, fromAspect.mode)
        assertTrue(fromAspect.isWebtoon)

        val fromGlobal = resolve(global = global, aspectSuggestsWebtoon = false)
        assertEquals(ComicReadingMode.PAGED_LTR, fromGlobal.mode)
    }

    @Test
    fun `global defaults resolve cleanly when all overrides are absent`() {
        val profile = resolve()
        assertEquals(ComicReadingMode.PAGED_LTR, profile.mode)
        assertEquals(ReadingLayout.SINGLE, profile.layout)
        assertEquals(AutoSpreadMode.LANDSCAPE_ONLY, profile.autoSpread)
        assertTrue(profile.coverOffset)
        assertTrue(profile.splitWidePages)
        assertFalse(profile.autoCropBorders)
        assertTrue(profile.gutterShadow)
        assertEquals(ReaderBackground.BLACK, profile.background)
        assertEquals(ColorFilterPreset.NONE, profile.colorFilterPreset)
        assertEquals(0, profile.colorFilterWarmth)
        assertEquals(100, profile.colorFilterContrast)
        assertEquals(TapZonePreset.L_SHAPED, profile.tapZonePreset)
        assertFalse(profile.invertTapZones)
        assertTrue(profile.panToTurnPage)
        assertTrue(profile.webtoonDisableZoomOut)
        assertTrue(profile.autoMarkRead)
        assertEquals(95, profile.autoMarkReadThresholdPct)
        assertTrue(profile.showChapterTransition)
        assertTrue(profile.preloadNextChapter)
        assertTrue(profile.keepScreenOn)
    }

    @Test
    fun `gap dp applies only in WEBTOON_GAPS mode`() {
        val gaps = resolve(
            series = SeriesReaderProfile(mode = ComicReadingMode.WEBTOON_GAPS, webtoonGapDp = 14),
        )
        assertEquals(14, gaps.webtoonGapDp)
        assertEquals(14, gaps.effectiveWebtoonGapDp)

        val seamless = resolve(
            series = SeriesReaderProfile(mode = ComicReadingMode.WEBTOON, webtoonGapDp = 14),
        )
        assertEquals(0, seamless.effectiveWebtoonGapDp)
        assertTrue(seamless.isWebtoon)
    }

    @Test
    fun `profile integer axes clamp to store bands`() {
        val profile = resolve(
            series = SeriesReaderProfile(
                colorFilterWarmth = 500,
                colorFilterContrast = -20,
                webtoonSidePaddingPct = 99,
                webtoonGapDp = 200,
            ),
        )
        assertEquals(ReaderStore.MAX_COLOR_WARMTH, profile.colorFilterWarmth)
        assertEquals(ReaderStore.MIN_COLOR_CONTRAST, profile.colorFilterContrast)
        assertEquals(ReaderStore.MAX_WEBTOON_SIDE_PADDING_PCT, profile.webtoonSidePaddingPct)
        assertEquals(ReaderStore.MAX_WEBTOON_GAP_DP, profile.webtoonGapDp)
    }

    @Test
    fun `ComicInfo manga and web mapping`() {
        assertEquals(AutoDetectedComicHint(ComicReadingMode.WEBTOON), comicInfoAutoHint(ComicInfo(web = "Yes")))
        assertEquals(AutoDetectedComicHint(ComicReadingMode.WEBTOON), comicInfoAutoHint(ComicInfo(web = "yes", manga = "YesAndRightToLeft")))
        assertEquals(AutoDetectedComicHint(ComicReadingMode.PAGED_RTL), comicInfoAutoHint(ComicInfo(manga = "YesAndRightToLeft")))
        assertEquals(AutoDetectedComicHint(ComicReadingMode.PAGED_LTR), comicInfoAutoHint(ComicInfo(manga = "YesAndLeftToRight")))
        assertNull(comicInfoAutoHint(ComicInfo(manga = "Yes")))
        assertNull(comicInfoAutoHint(null))
        assertEquals(AutoDetectedComicHint(ComicReadingMode.PAGED_RTL), comicInfoAutoHint(manga = "YesAndRightToLeft", web = "No"))
    }
}

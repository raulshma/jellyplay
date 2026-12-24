package com.raulshma.jellyplay.feature.book

import com.raulshma.jellyplay.core.datastore.reader.AutoSpreadMode
import com.raulshma.jellyplay.core.datastore.reader.ColorFilterPreset
import com.raulshma.jellyplay.core.datastore.reader.ComicReadingMode
import com.raulshma.jellyplay.core.datastore.reader.OrientationLock
import com.raulshma.jellyplay.core.datastore.reader.ReaderBackground
import com.raulshma.jellyplay.core.datastore.reader.ReaderSlice
import com.raulshma.jellyplay.core.datastore.reader.ReaderStore
import com.raulshma.jellyplay.core.datastore.reader.ReadingDirection
import com.raulshma.jellyplay.core.datastore.reader.ReadingLayout
import com.raulshma.jellyplay.core.datastore.reader.SeriesReaderProfile
import com.raulshma.jellyplay.core.datastore.reader.TapZonePreset
import com.raulshma.jellyplay.core.model.ComicInfo

/** Format-derived reading-mode hint (`ComicInfo.xml` or series metadata), ADR-0027 D12. */
internal data class AutoDetectedComicHint(
    val mode: ComicReadingMode? = null,
)

/**
 * Fully resolved comic reading profile after folding chapter override → series
 * profile → legacy per-book direction/layout → format hint → aspect heuristic →
 * global defaults. Every axis is non-null so renderers read one immutable value
 * per snapshot (ADR-0027 D12).
 */
internal data class EffectiveComicProfile(
    val mode: ComicReadingMode,
    val layout: ReadingLayout,
    val autoSpread: AutoSpreadMode,
    val coverOffset: Boolean,
    val splitWidePages: Boolean,
    val autoCropBorders: Boolean,
    val gutterShadow: Boolean,
    val background: ReaderBackground,
    val colorFilterPreset: ColorFilterPreset,
    val colorFilterWarmth: Int,
    val colorFilterContrast: Int,
    val tapZonePreset: TapZonePreset,
    val invertTapZones: Boolean,
    val webtoonSidePaddingPct: Int,
    val webtoonGapDp: Int,
    val webtoonDisableZoomOut: Boolean,
    val autoMarkRead: Boolean,
    val panToTurnPage: Boolean,
    val volumeKeyPaging: Boolean,
    val orientationLock: OrientationLock,
    val keepScreenOn: Boolean,
    val autoMarkReadThresholdPct: Int,
    val showChapterTransition: Boolean,
    val preloadNextChapter: Boolean,
    val brightnessPct: Int,
    val animatedPageTurns: Boolean,
) {
    val isWebtoon: Boolean
        get() = mode == ComicReadingMode.WEBTOON || mode == ComicReadingMode.WEBTOON_GAPS

    val direction: ReadingDirection
        get() = when (mode) {
            ComicReadingMode.PAGED_RTL -> ReadingDirection.RTL
            ComicReadingMode.PAGED_LTR,
            ComicReadingMode.WEBTOON,
            ComicReadingMode.WEBTOON_GAPS,
            -> ReadingDirection.LTR
        }

    val effectiveWebtoonGapDp: Int
        get() = if (mode == ComicReadingMode.WEBTOON_GAPS) webtoonGapDp else 0
}

/**
 * Maps `<Web>Yes</Web>` / `<Manga>` ComicInfo fields to a [AutoDetectedComicHint].
 * `<Web>Yes</Web>` wins over `<Manga>` (vertical-strip webtoon distribution);
 * plain `<Manga>Yes</Manga>` carries no direction preference so it returns null
 * and lets the aspect heuristic / global default decide.
 */
internal fun comicInfoAutoHint(comicInfo: ComicInfo?): AutoDetectedComicHint? =
    comicInfoAutoHint(manga = comicInfo?.manga, web = if (comicInfo?.isWebYes == true) "yes" else comicInfo?.web)

internal fun comicInfoAutoHint(manga: String?, web: String?): AutoDetectedComicHint? = when {
    web.equals("yes", ignoreCase = true) -> AutoDetectedComicHint(ComicReadingMode.WEBTOON)
    manga.equals("YesAndRightToLeft", ignoreCase = true) -> AutoDetectedComicHint(ComicReadingMode.PAGED_RTL)
    manga.equals("YesAndLeftToRight", ignoreCase = true) -> AutoDetectedComicHint(ComicReadingMode.PAGED_LTR)
    else -> null
}

/**
 * ADR-0027 D12 strict per-axis precedence:
 * `chapterOverride → seriesProfile → legacy chapter override (readingDirections /
 * readingLayouts maps, read-compatible) → autoHint (ComicInfo) →
 * aspectSuggestsWebtoon → globalDefault`.
 *
 * Pass `legacyDirection = global.readingDirections[bookKey]` (NOT the snapshot's
 * defaulted `direction`, which is always non-null LTR) so an unset map row does
 * not masquerade as a legacy chapter override.
 */
internal fun resolveEffectiveComicProfile(
    global: ReaderSlice,
    seriesProfile: SeriesReaderProfile?,
    chapterOverride: SeriesReaderProfile?,
    legacyDirection: ReadingDirection?,
    legacyLayout: ReadingLayout?,
    autoHint: AutoDetectedComicHint?,
    aspectSuggestsWebtoon: Boolean,
): EffectiveComicProfile {
    val legacyMode = legacyDirection?.let {
        if (it == ReadingDirection.RTL) ComicReadingMode.PAGED_RTL else ComicReadingMode.PAGED_LTR
    }
    val aspectMode = if (aspectSuggestsWebtoon) ComicReadingMode.WEBTOON else null
    val resolvedMode = chapterOverride?.mode
        ?: seriesProfile?.mode
        ?: legacyMode
        ?: autoHint?.mode
        ?: aspectMode
        ?: global.comicMode

    return EffectiveComicProfile(
        mode = resolvedMode,
        layout = chapterOverride?.layout
            ?: seriesProfile?.layout
            ?: legacyLayout
            ?: ReadingLayout.SINGLE,
        autoSpread = chapterOverride?.autoSpread ?: seriesProfile?.autoSpread ?: global.autoSpread,
        coverOffset = chapterOverride?.coverOffset ?: seriesProfile?.coverOffset ?: global.coverOffset,
        splitWidePages = chapterOverride?.splitWidePages
            ?: seriesProfile?.splitWidePages
            ?: global.splitWidePages,
        autoCropBorders = chapterOverride?.autoCropBorders
            ?: seriesProfile?.autoCropBorders
            ?: global.autoCropBorders,
        gutterShadow = chapterOverride?.gutterShadow ?: seriesProfile?.gutterShadow ?: global.gutterShadow,
        background = chapterOverride?.background ?: seriesProfile?.background ?: global.readerBackground,
        colorFilterPreset = chapterOverride?.colorFilterPreset
            ?: seriesProfile?.colorFilterPreset
            ?: global.colorFilterPreset,
        colorFilterWarmth = (chapterOverride?.colorFilterWarmth
            ?: seriesProfile?.colorFilterWarmth
            ?: global.colorFilterWarmth)
            .coerceIn(ReaderStore.MIN_COLOR_WARMTH, ReaderStore.MAX_COLOR_WARMTH),
        colorFilterContrast = (chapterOverride?.colorFilterContrast
            ?: seriesProfile?.colorFilterContrast
            ?: global.colorFilterContrast)
            .coerceIn(ReaderStore.MIN_COLOR_CONTRAST, ReaderStore.MAX_COLOR_CONTRAST),
        tapZonePreset = chapterOverride?.tapZonePreset ?: seriesProfile?.tapZonePreset ?: global.tapZonePreset,
        invertTapZones = chapterOverride?.invertTapZones
            ?: seriesProfile?.invertTapZones
            ?: global.invertTapZones,
        webtoonSidePaddingPct = (chapterOverride?.webtoonSidePaddingPct
            ?: seriesProfile?.webtoonSidePaddingPct
            ?: global.webtoonSidePaddingPct)
            .coerceIn(ReaderStore.MIN_WEBTOON_SIDE_PADDING_PCT, ReaderStore.MAX_WEBTOON_SIDE_PADDING_PCT),
        webtoonGapDp = (chapterOverride?.webtoonGapDp ?: seriesProfile?.webtoonGapDp ?: global.webtoonGapDp)
            .coerceIn(ReaderStore.MIN_WEBTOON_GAP_DP, ReaderStore.MAX_WEBTOON_GAP_DP),
        webtoonDisableZoomOut = chapterOverride?.webtoonDisableZoomOut
            ?: seriesProfile?.webtoonDisableZoomOut
            ?: global.webtoonDisableZoomOut,
        autoMarkRead = chapterOverride?.autoMarkRead ?: seriesProfile?.autoMarkRead ?: global.autoMarkRead,
        panToTurnPage = global.panToTurnPage,
        volumeKeyPaging = global.volumeKeyPaging,
        orientationLock = global.orientationLock,
        keepScreenOn = global.keepScreenOn,
        autoMarkReadThresholdPct = global.autoMarkReadThresholdPct.coerceIn(
            ReaderStore.MIN_AUTO_MARK_READ_THRESHOLD_PCT,
            ReaderStore.MAX_AUTO_MARK_READ_THRESHOLD_PCT,
        ),
        showChapterTransition = global.showChapterTransition,
        preloadNextChapter = global.preloadNextChapter,
        brightnessPct = global.brightnessPct,
        animatedPageTurns = global.animatedPageTurns,
    )
}

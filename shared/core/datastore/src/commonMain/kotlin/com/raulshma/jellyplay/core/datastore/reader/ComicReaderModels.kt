package com.raulshma.jellyplay.core.datastore.reader

import kotlinx.serialization.Serializable

/** Page-flow / vertical-strip mode for comics (ADR-0027 D11). */
@Serializable
enum class ComicReadingMode {
    PAGED_LTR,
    PAGED_RTL,
    WEBTOON,
    WEBTOON_GAPS,
}

/** Two-page spread policy in paged mode (ADR-0027 D11). */
@Serializable
enum class AutoSpreadMode {
    OFF,
    LANDSCAPE_ONLY,
    ALWAYS,
}

/** GPU color-filter preset applied without mutating source archives. */
@Serializable
enum class ColorFilterPreset {
    NONE,
    GRAYSCALE,
    SEPIA,
    INVERT,
    CUSTOM,
}

/** Screen tap-zone layout preset (ADR-0027 D14). */
@Serializable
enum class TapZonePreset {
    L_SHAPED,
    EDGE,
    KINDLISH,
    LEFT_HANDED,
    DISABLED,
}

/** Orientation lock while the reader is open. */
@Serializable
enum class OrientationLock {
    FREE,
    PORTRAIT,
    LANDSCAPE,
}

/** Reader canvas background (`BLACK` is AMOLED pure black). */
@Serializable
enum class ReaderBackground {
    BLACK,
    DARK_GRAY,
    WHITE,
    AUTO,
}

/**
 * Sparse comic/manga reader profile carried inside `reader_series_profiles`
 * and `reader_chapter_overrides` (ADR-0027 D12). Every axis is nullable:
 * `null` means "inherit the next tier down", so an older blob missing newer
 * fields decodes cleanly through the shared lenient codec. Integer axes are
 * clamped by [ReaderStore] on write and on slice read.
 */
@Serializable
data class SeriesReaderProfile(
    val mode: ComicReadingMode? = null,
    val layout: ReadingLayout? = null,
    val autoSpread: AutoSpreadMode? = null,
    val coverOffset: Boolean? = null,
    val splitWidePages: Boolean? = null,
    val autoCropBorders: Boolean? = null,
    val gutterShadow: Boolean? = null,
    val background: ReaderBackground? = null,
    val colorFilterPreset: ColorFilterPreset? = null,
    val colorFilterWarmth: Int? = null,
    val colorFilterContrast: Int? = null,
    val tapZonePreset: TapZonePreset? = null,
    val invertTapZones: Boolean? = null,
    val webtoonSidePaddingPct: Int? = null,
    val webtoonGapDp: Int? = null,
    val webtoonDisableZoomOut: Boolean? = null,
    val autoMarkRead: Boolean? = null,
) {
    /** True when every axis inherits from a lower tier. */
    val isEmpty: Boolean
        get() = this == SeriesReaderProfile()
}

package com.raulshma.jellyplay.feature.book

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.raulshma.jellyplay.core.datastore.reader.AutoSpreadMode
import com.raulshma.jellyplay.core.datastore.reader.ColorFilterPreset
import com.raulshma.jellyplay.core.datastore.reader.ComicReadingMode
import com.raulshma.jellyplay.core.datastore.reader.OrientationLock
import com.raulshma.jellyplay.core.datastore.reader.ReaderBackground
import com.raulshma.jellyplay.core.datastore.reader.ReaderStore
import com.raulshma.jellyplay.core.datastore.reader.ReadingDirection
import com.raulshma.jellyplay.core.datastore.reader.ReadingLayout
import com.raulshma.jellyplay.core.datastore.reader.TapZonePreset
import com.raulshma.jellyplay.core.designsystem.theme.ShapeCache
import com.raulshma.jellyplay.core.designsystem.theme.houseFilterChipColors
import com.raulshma.jellyplay.core.ui.components.TvSafeSheet
import com.raulshma.jellyplay.feature.book.generated.resources.Res
import com.raulshma.jellyplay.feature.book.generated.resources.book_reader_animated_turns
import com.raulshma.jellyplay.feature.book.generated.resources.book_reader_auto_mark_read
import com.raulshma.jellyplay.feature.book.generated.resources.book_reader_auto_mark_threshold
import com.raulshma.jellyplay.feature.book.generated.resources.book_reader_background_auto
import com.raulshma.jellyplay.feature.book.generated.resources.book_reader_background_black
import com.raulshma.jellyplay.feature.book.generated.resources.book_reader_background_dark_gray
import com.raulshma.jellyplay.feature.book.generated.resources.book_reader_background_label
import com.raulshma.jellyplay.feature.book.generated.resources.book_reader_background_white
import com.raulshma.jellyplay.feature.book.generated.resources.book_reader_chapter_transition
import com.raulshma.jellyplay.feature.book.generated.resources.book_reader_color_filter_custom
import com.raulshma.jellyplay.feature.book.generated.resources.book_reader_color_filter_grayscale
import com.raulshma.jellyplay.feature.book.generated.resources.book_reader_color_filter_invert
import com.raulshma.jellyplay.feature.book.generated.resources.book_reader_color_filter_label
import com.raulshma.jellyplay.feature.book.generated.resources.book_reader_color_filter_none
import com.raulshma.jellyplay.feature.book.generated.resources.book_reader_color_filter_sepia
import com.raulshma.jellyplay.feature.book.generated.resources.book_reader_comic_mode
import com.raulshma.jellyplay.feature.book.generated.resources.book_reader_comic_settings_title
import com.raulshma.jellyplay.feature.book.generated.resources.book_reader_cover_offset
import com.raulshma.jellyplay.feature.book.generated.resources.book_reader_crop_borders
import com.raulshma.jellyplay.feature.book.generated.resources.book_reader_filter_contrast
import com.raulshma.jellyplay.feature.book.generated.resources.book_reader_filter_warmth
import com.raulshma.jellyplay.feature.book.generated.resources.book_reader_fit_mode
import com.raulshma.jellyplay.feature.book.generated.resources.book_reader_fit_original
import com.raulshma.jellyplay.feature.book.generated.resources.book_reader_fit_page
import com.raulshma.jellyplay.feature.book.generated.resources.book_reader_fit_width
import com.raulshma.jellyplay.feature.book.generated.resources.book_reader_gutter_shadow
import com.raulshma.jellyplay.feature.book.generated.resources.book_reader_invert_tap_zones
import com.raulshma.jellyplay.feature.book.generated.resources.book_reader_keep_screen_on
import com.raulshma.jellyplay.feature.book.generated.resources.book_reader_mode_ltr
import com.raulshma.jellyplay.feature.book.generated.resources.book_reader_mode_rtl
import com.raulshma.jellyplay.feature.book.generated.resources.book_reader_mode_webtoon
import com.raulshma.jellyplay.feature.book.generated.resources.book_reader_mode_webtoon_gaps
import com.raulshma.jellyplay.feature.book.generated.resources.book_reader_orientation_free
import com.raulshma.jellyplay.feature.book.generated.resources.book_reader_orientation_label
import com.raulshma.jellyplay.feature.book.generated.resources.book_reader_orientation_landscape
import com.raulshma.jellyplay.feature.book.generated.resources.book_reader_orientation_portrait
import com.raulshma.jellyplay.feature.book.generated.resources.book_reader_pan_to_turn
import com.raulshma.jellyplay.feature.book.generated.resources.book_reader_preload_next
import com.raulshma.jellyplay.feature.book.generated.resources.book_reader_scope_chapter
import com.raulshma.jellyplay.feature.book.generated.resources.book_reader_scope_global
import com.raulshma.jellyplay.feature.book.generated.resources.book_reader_scope_series
import com.raulshma.jellyplay.feature.book.generated.resources.book_reader_split_wide_pages
import com.raulshma.jellyplay.feature.book.generated.resources.book_reader_spread_auto_landscape
import com.raulshma.jellyplay.feature.book.generated.resources.book_reader_spread_double
import com.raulshma.jellyplay.feature.book.generated.resources.book_reader_spread_mode
import com.raulshma.jellyplay.feature.book.generated.resources.book_reader_spread_single
import com.raulshma.jellyplay.feature.book.generated.resources.book_reader_tap_preset_disabled
import com.raulshma.jellyplay.feature.book.generated.resources.book_reader_tap_preset_edge
import com.raulshma.jellyplay.feature.book.generated.resources.book_reader_tap_preset_kindlish
import com.raulshma.jellyplay.feature.book.generated.resources.book_reader_tap_preset_l_shaped
import com.raulshma.jellyplay.feature.book.generated.resources.book_reader_tap_preset_left_handed
import com.raulshma.jellyplay.feature.book.generated.resources.book_reader_tap_zones_label
import com.raulshma.jellyplay.feature.book.generated.resources.book_reader_volume_keys
import com.raulshma.jellyplay.feature.book.generated.resources.book_reader_webtoon_disable_zoom_out
import com.raulshma.jellyplay.feature.book.generated.resources.book_reader_webtoon_gap
import com.raulshma.jellyplay.feature.book.generated.resources.book_reader_webtoon_section
import com.raulshma.jellyplay.feature.book.generated.resources.book_reader_webtoon_side_padding
import org.jetbrains.compose.resources.stringResource

/**
 * Comic settings sheet (ADR-0027 D12, D14): a three-tier scope switcher
 * (`This chapter` / `This series` / `Global default`) driving scoped
 * `SeriesReaderProfile` writes for profile axes and direct global writes for
 * global-only axes (`panToTurnPage`, `volumeKeyPaging`, `orientationLock`,
 * `keepScreenOn`, `showChapterTransition`, `preloadNextChapter`). Every write
 * delegates to [controller]'s synchronous write-through surface. Image-only
 * toggles that do not apply to the active mode are hidden per section; the
 * tap-zone preview samples [TapZonePolicy] itself so it never drifts from
 * the gesture router's geometry.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ComicReaderSettingsSheet(
    profile: EffectiveComicProfile,
    seriesKey: String?,
    controller: ComicReaderController,
    fitMode: ReaderFitMode?,
    onSetFitMode: ((ReaderFitMode) -> Unit)?,
    onDismissRequest: () -> Unit,
) {
    var scope by remember { mutableStateOf(ProfileScope.CHAPTER) }

    TvSafeSheet(onDismissRequest = onDismissRequest) {
        Column(
            modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
        ) {
            SheetTitle(text = stringResource(Res.string.book_reader_comic_settings_title))

            ComicChipRow {
                ScopeChip(
                    label = stringResource(Res.string.book_reader_scope_chapter),
                    selected = scope == ProfileScope.CHAPTER,
                    enabled = true,
                    onClick = { scope = ProfileScope.CHAPTER },
                )
                ScopeChip(
                    label = stringResource(Res.string.book_reader_scope_series),
                    selected = scope == ProfileScope.SERIES,
                    enabled = seriesKey != null,
                    onClick = { if (seriesKey != null) scope = ProfileScope.SERIES },
                )
                ScopeChip(
                    label = stringResource(Res.string.book_reader_scope_global),
                    selected = scope == ProfileScope.GLOBAL,
                    enabled = true,
                    onClick = { scope = ProfileScope.GLOBAL },
                )
            }

            SectionLabel(text = stringResource(Res.string.book_reader_comic_mode), topPadding = 12.dp)
            ComicChipRow {
                ComicModeChip(ComicReadingMode.PAGED_LTR, profile.mode, stringResource(Res.string.book_reader_mode_ltr)) {
                    controller.setMode(scope, it)
                }
                ComicModeChip(ComicReadingMode.PAGED_RTL, profile.mode, stringResource(Res.string.book_reader_mode_rtl)) {
                    controller.setMode(scope, it)
                }
                ComicModeChip(ComicReadingMode.WEBTOON, profile.mode, stringResource(Res.string.book_reader_mode_webtoon)) {
                    controller.setMode(scope, it)
                }
                ComicModeChip(ComicReadingMode.WEBTOON_GAPS, profile.mode, stringResource(Res.string.book_reader_mode_webtoon_gaps)) {
                    controller.setMode(scope, it)
                }
            }

            if (!profile.isWebtoon) {
                SectionLabel(text = stringResource(Res.string.book_reader_spread_mode), topPadding = 16.dp)
                ComicChipRow {
                    ComicOptionChip(
                        selected = profile.autoSpread == AutoSpreadMode.OFF && profile.layout == ReadingLayout.SINGLE,
                        label = stringResource(Res.string.book_reader_spread_single),
                        onClick = { controller.setLayout(scope, ReadingLayout.SINGLE) },
                    )
                    ComicOptionChip(
                        selected = profile.autoSpread == AutoSpreadMode.ALWAYS ||
                            (profile.autoSpread == AutoSpreadMode.OFF && profile.layout == ReadingLayout.DOUBLE),
                        label = stringResource(Res.string.book_reader_spread_double),
                        onClick = { controller.setLayout(scope, ReadingLayout.DOUBLE) },
                    )
                    ComicOptionChip(
                        selected = profile.autoSpread == AutoSpreadMode.LANDSCAPE_ONLY,
                        label = stringResource(Res.string.book_reader_spread_auto_landscape),
                        onClick = { controller.setAutoSpread(scope, AutoSpreadMode.LANDSCAPE_ONLY) },
                    )
                }
                SettingsSwitchRow(
                    label = stringResource(Res.string.book_reader_cover_offset),
                    checked = profile.coverOffset,
                    onChange = { controller.setCoverOffset(scope, it) },
                )
                SettingsSwitchRow(
                    label = stringResource(Res.string.book_reader_gutter_shadow),
                    checked = profile.gutterShadow,
                    onChange = { controller.setGutterShadow(scope, it) },
                )
            }

            if (fitMode != null && onSetFitMode != null) {
                SectionLabel(text = stringResource(Res.string.book_reader_fit_mode), topPadding = 4.dp)
                ComicChipRow {
                    ComicOptionChip(fitMode == ReaderFitMode.FIT_WIDTH, stringResource(Res.string.book_reader_fit_width)) {
                        onSetFitMode(ReaderFitMode.FIT_WIDTH)
                    }
                    ComicOptionChip(fitMode == ReaderFitMode.FIT_PAGE, stringResource(Res.string.book_reader_fit_page)) {
                        onSetFitMode(ReaderFitMode.FIT_PAGE)
                    }
                    ComicOptionChip(fitMode == ReaderFitMode.ORIGINAL, stringResource(Res.string.book_reader_fit_original)) {
                        onSetFitMode(ReaderFitMode.ORIGINAL)
                    }
                }
            }
            SettingsSwitchRow(
                label = stringResource(Res.string.book_reader_crop_borders),
                checked = profile.autoCropBorders,
                onChange = { controller.setAutoCropBorders(scope, it) },
            )
            if (!profile.isWebtoon) {
                SettingsSwitchRow(
                    label = stringResource(Res.string.book_reader_split_wide_pages),
                    checked = profile.splitWidePages,
                    onChange = { controller.setSplitWidePages(scope, it) },
                )
            }
            SectionLabel(text = stringResource(Res.string.book_reader_background_label), topPadding = 16.dp)
            ComicChipRow {
                ComicOptionChip(profile.background == ReaderBackground.BLACK, stringResource(Res.string.book_reader_background_black)) {
                    controller.setBackground(scope, ReaderBackground.BLACK)
                }
                ComicOptionChip(profile.background == ReaderBackground.DARK_GRAY, stringResource(Res.string.book_reader_background_dark_gray)) {
                    controller.setBackground(scope, ReaderBackground.DARK_GRAY)
                }
                ComicOptionChip(profile.background == ReaderBackground.WHITE, stringResource(Res.string.book_reader_background_white)) {
                    controller.setBackground(scope, ReaderBackground.WHITE)
                }
                ComicOptionChip(profile.background == ReaderBackground.AUTO, stringResource(Res.string.book_reader_background_auto)) {
                    controller.setBackground(scope, ReaderBackground.AUTO)
                }
            }
            SectionLabel(text = stringResource(Res.string.book_reader_color_filter_label), topPadding = 16.dp)
            ComicChipRow {
                ColorFilterChip(ColorFilterPreset.NONE, profile.colorFilterPreset, stringResource(Res.string.book_reader_color_filter_none), controller, scope)
                ColorFilterChip(ColorFilterPreset.GRAYSCALE, profile.colorFilterPreset, stringResource(Res.string.book_reader_color_filter_grayscale), controller, scope)
                ColorFilterChip(ColorFilterPreset.SEPIA, profile.colorFilterPreset, stringResource(Res.string.book_reader_color_filter_sepia), controller, scope)
                ColorFilterChip(ColorFilterPreset.INVERT, profile.colorFilterPreset, stringResource(Res.string.book_reader_color_filter_invert), controller, scope)
                ColorFilterChip(ColorFilterPreset.CUSTOM, profile.colorFilterPreset, stringResource(Res.string.book_reader_color_filter_custom), controller, scope)
            }
            CommitSliderRow(
                label = stringResource(Res.string.book_reader_filter_warmth),
                value = profile.colorFilterWarmth,
                range = ReaderStore.MIN_COLOR_WARMTH..ReaderStore.MAX_COLOR_WARMTH,
                valueCaption = { "$it" },
                onCommit = { controller.setColorFilterWarmth(scope, it) },
            )
            CommitSliderRow(
                label = stringResource(Res.string.book_reader_filter_contrast),
                value = profile.colorFilterContrast,
                range = ReaderStore.MIN_COLOR_CONTRAST..ReaderStore.MAX_COLOR_CONTRAST,
                valueCaption = { "$it" },
                onCommit = { controller.setColorFilterContrast(scope, it) },
            )

            SectionLabel(text = stringResource(Res.string.book_reader_webtoon_section), topPadding = 20.dp)
            CommitSliderRow(
                label = stringResource(Res.string.book_reader_webtoon_side_padding),
                value = profile.webtoonSidePaddingPct,
                range = ReaderStore.MIN_WEBTOON_SIDE_PADDING_PCT..ReaderStore.MAX_WEBTOON_SIDE_PADDING_PCT,
                valueCaption = { "$it%" },
                onCommit = { controller.setWebtoonSidePaddingPct(scope, it) },
            )
            CommitSliderRow(
                label = stringResource(Res.string.book_reader_webtoon_gap),
                value = profile.webtoonGapDp,
                range = ReaderStore.MIN_WEBTOON_GAP_DP..ReaderStore.MAX_WEBTOON_GAP_DP,
                valueCaption = { "$it dp" },
                onCommit = { controller.setWebtoonGapDp(scope, it) },
            )
            SettingsSwitchRow(
                label = stringResource(Res.string.book_reader_webtoon_disable_zoom_out),
                checked = profile.webtoonDisableZoomOut,
                onChange = { controller.setWebtoonDisableZoomOut(scope, it) },
            )

            SectionLabel(text = stringResource(Res.string.book_reader_tap_zones_label), topPadding = 20.dp)
            ComicChipRow {
                TapZoneChip(TapZonePreset.L_SHAPED, profile.tapZonePreset, stringResource(Res.string.book_reader_tap_preset_l_shaped), controller, scope)
                TapZoneChip(TapZonePreset.EDGE, profile.tapZonePreset, stringResource(Res.string.book_reader_tap_preset_edge), controller, scope)
                TapZoneChip(TapZonePreset.KINDLISH, profile.tapZonePreset, stringResource(Res.string.book_reader_tap_preset_kindlish), controller, scope)
                TapZoneChip(TapZonePreset.LEFT_HANDED, profile.tapZonePreset, stringResource(Res.string.book_reader_tap_preset_left_handed), controller, scope)
                TapZoneChip(TapZonePreset.DISABLED, profile.tapZonePreset, stringResource(Res.string.book_reader_tap_preset_disabled), controller, scope)
            }
            Box(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                TapZonePresetPreview(
                    preset = profile.tapZonePreset,
                    direction = profile.direction,
                    invertTapZones = profile.invertTapZones,
                )
            }
            SettingsSwitchRow(
                label = stringResource(Res.string.book_reader_invert_tap_zones),
                checked = profile.invertTapZones,
                onChange = { controller.setInvertTapZones(scope, it) },
            )
            SettingsSwitchRow(
                label = stringResource(Res.string.book_reader_pan_to_turn),
                checked = profile.panToTurnPage,
                onChange = { controller.setPanToTurnPage(it) },
            )
            SettingsSwitchRow(
                label = stringResource(Res.string.book_reader_volume_keys),
                checked = profile.volumeKeyPaging,
                onChange = { controller.setVolumeKeyPaging(it) },
            )
            SettingsSwitchRow(
                label = stringResource(Res.string.book_reader_animated_turns),
                checked = profile.animatedPageTurns,
                onChange = { controller.setAnimatedPageTurns(it) },
            )
            SectionLabel(text = stringResource(Res.string.book_reader_orientation_label), topPadding = 12.dp)
            ComicChipRow {
                ComicOptionChip(profile.orientationLock == OrientationLock.FREE, stringResource(Res.string.book_reader_orientation_free)) {
                    controller.setOrientationLock(OrientationLock.FREE)
                }
                ComicOptionChip(profile.orientationLock == OrientationLock.PORTRAIT, stringResource(Res.string.book_reader_orientation_portrait)) {
                    controller.setOrientationLock(OrientationLock.PORTRAIT)
                }
                ComicOptionChip(profile.orientationLock == OrientationLock.LANDSCAPE, stringResource(Res.string.book_reader_orientation_landscape)) {
                    controller.setOrientationLock(OrientationLock.LANDSCAPE)
                }
            }
            SettingsSwitchRow(
                label = stringResource(Res.string.book_reader_keep_screen_on),
                checked = profile.keepScreenOn,
                onChange = { controller.setKeepScreenOn(it) },
            )
            SettingsSwitchRow(
                label = stringResource(Res.string.book_reader_auto_mark_read),
                checked = profile.autoMarkRead,
                onChange = { controller.setAutoMarkRead(scope, it) },
            )
            if (profile.autoMarkRead) {
                CommitSliderRow(
                    label = stringResource(Res.string.book_reader_auto_mark_threshold),
                    value = profile.autoMarkReadThresholdPct,
                    range = ReaderStore.MIN_AUTO_MARK_READ_THRESHOLD_PCT..ReaderStore.MAX_AUTO_MARK_READ_THRESHOLD_PCT,
                    valueCaption = { "$it%" },
                    onCommit = { controller.setAutoMarkReadThresholdPct(it) },
                )
            }
            SettingsSwitchRow(
                label = stringResource(Res.string.book_reader_chapter_transition),
                checked = profile.showChapterTransition,
                onChange = { controller.setShowChapterTransition(it) },
            )
            SettingsSwitchRow(
                label = stringResource(Res.string.book_reader_preload_next),
                checked = profile.preloadNextChapter,
                onChange = { controller.setPreloadNextChapter(it) },
            )
            Spacer(modifier = Modifier.height(32.dp))
        }
    }
}

@Composable
private fun ComicChipRow(content: @Composable RowScope.() -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        content = content,
    )
}

@Composable
private fun ScopeChip(label: String, selected: Boolean, enabled: Boolean, onClick: () -> Unit) {
    FilterChip(
        colors = houseFilterChipColors(),
        selected = selected,
        enabled = enabled,
        onClick = onClick,
        label = { Text(label) },
    )
}

@Composable
private fun ComicOptionChip(selected: Boolean, label: String, onClick: () -> Unit) {
    FilterChip(
        colors = houseFilterChipColors(),
        selected = selected,
        onClick = onClick,
        label = { Text(label) },
    )
}

@Composable
private fun ComicModeChip(
    mode: ComicReadingMode,
    selectedMode: ComicReadingMode,
    label: String,
    onClick: (ComicReadingMode) -> Unit,
) {
    ComicOptionChip(selected = mode == selectedMode, label = label, onClick = { onClick(mode) })
}

@Composable
private fun ColorFilterChip(
    preset: ColorFilterPreset,
    selectedPreset: ColorFilterPreset,
    label: String,
    controller: ComicReaderController,
    scope: ProfileScope,
) {
    ComicOptionChip(
        selected = preset == selectedPreset,
        label = label,
        onClick = { controller.setColorFilterPreset(scope, preset) },
    )
}

@Composable
private fun TapZoneChip(
    preset: TapZonePreset,
    selectedPreset: TapZonePreset,
    label: String,
    controller: ComicReaderController,
    scope: ProfileScope,
) {
    ComicOptionChip(
        selected = preset == selectedPreset,
        label = label,
        onClick = { controller.setTapZonePreset(scope, preset) },
    )
}

/**
 * Visual mini preview of a tap preset: samples [TapZonePolicy.resolveTapZoneAction]
 * across an 8×10 grid so the preview always mirrors the real gesture router.
 */
@Composable
private fun TapZonePresetPreview(
    preset: TapZonePreset,
    direction: ReadingDirection,
    invertTapZones: Boolean,
) {
    val cols = 8
    val rows = 10
    val forwardColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)
    val backwardColor = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.65f)
    val centerColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.22f)
    val ignoreColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f)
    Column(
        modifier = Modifier
            .width(112.dp)
            .height(140.dp)
            .clip(ShapeCache.smooth12)
            .background(Color.Black.copy(alpha = 0.2f))
            .padding(2.dp),
    ) {
        for (row in 0 until rows) {
            Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
                for (col in 0 until cols) {
                    val decision = TapZonePolicy.resolveTapZoneAction(
                        x = (col + 0.5f) / cols * 1000f,
                        y = (row + 0.5f) / rows * 1000f,
                        width = 1000f,
                        height = 1000f,
                        preset = preset,
                        direction = direction,
                        invertTapZones = invertTapZones,
                    )
                    val color = when (decision) {
                        ReaderNavDecision.FORWARD -> forwardColor
                        ReaderNavDecision.BACKWARD -> backwardColor
                        ReaderNavDecision.TOGGLE_CONTROLS -> centerColor
                        ReaderNavDecision.IGNORE -> ignoreColor
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .padding(1.dp)
                            .clip(ShapeCache.smooth4)
                            .background(color),
                    )
                }
            }
        }
    }
}

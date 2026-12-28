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
import com.raulshma.jellyplay.feature.book.generated.resources.*
import com.raulshma.jellyplay.core.datastore.reader.WideRotation
import com.raulshma.jellyplay.core.datastore.reader.ZoomStart
import com.raulshma.jellyplay.core.datastore.reader.PageFlash
import com.raulshma.jellyplay.core.datastore.reader.PageRail
import com.raulshma.jellyplay.core.datastore.reader.TintBlend
import com.raulshma.jellyplay.core.datastore.reader.TurnEffect
import org.jetbrains.compose.resources.stringResource

/**
 * Comic settings sheet (ADR-0027 D12, D14): a three-tier scope switcher
 * (`This chapter` / `This series` / `Global default`) driving scoped
 * `SeriesReaderProfile` writes for profile axes and direct global writes for
 * global-only axes (`panToTurnPage`, `volumeKeyPaging`,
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
    onDismissRequest: () -> Unit,
) {
    val options = profile.options
    var section by remember { mutableStateOf(ComicSection.LAYOUT) }
    var scope by remember { mutableStateOf(ProfileScope.CHAPTER) }

    TvSafeSheet(onDismissRequest = onDismissRequest) {
        Column(
            modifier = Modifier.fillMaxWidth().verticalScroll(androidx.compose.runtime.key(section) { rememberScrollState() }),
        ) {
            SheetTitle(text = stringResource(Res.string.book_reader_comic_settings_title))

            ComicChipRow {
                ComicSection.entries.forEach { item ->
                    val label = when (item) {
                        ComicSection.LAYOUT -> Res.string.book_reader_layout
                        ComicSection.FILTERS -> Res.string.book_reader_color_filter_label
                        ComicSection.TOUCH -> Res.string.book_reader_tap_zones_label
                        ComicSection.BEHAVIOR -> Res.string.book_reader_behavior
                        ComicSection.DEVICE -> Res.string.comic_device
                    }
                    ComicOptionChip(section == item, stringResource(label)) { section = item }
                }
            }
            if (section != ComicSection.DEVICE) {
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

                if (scope != ProfileScope.GLOBAL) {
                    androidx.compose.material3.TextButton(
                        onClick = { controller.resetScope(scope) },
                        modifier = Modifier.padding(horizontal = 16.dp),
                    ) { Text(stringResource(Res.string.comic_inherit)) }
                }
            }
            when (section) {
                ComicSection.LAYOUT -> {
                    SectionLabel(text = stringResource(Res.string.book_reader_comic_mode), topPadding = 12.dp)
                    ComicChipRow {
                        ComicModeChip(ComicReadingMode.PAGED_LTR, profile.mode, stringResource(Res.string.book_reader_mode_ltr)) {
                            controller.setMode(scope, it)
                        }
                        ComicModeChip(ComicReadingMode.PAGED_RTL, profile.mode, stringResource(Res.string.book_reader_mode_rtl)) {
                            controller.setMode(scope, it)
                        }
                        ComicModeChip(ComicReadingMode.PAGED_VERTICAL, profile.mode, stringResource(Res.string.comic_vertical)) {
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

                    if (fitMode != null) {
                        SectionLabel(text = stringResource(Res.string.book_reader_fit_mode), topPadding = 4.dp)
                        ComicChipRow {
                            ComicOptionChip(fitMode == ReaderFitMode.FIT_WIDTH, stringResource(Res.string.book_reader_fit_width)) {
                                controller.setFit(scope, ReaderFitMode.FIT_WIDTH)
                            }
                            ComicOptionChip(fitMode == ReaderFitMode.FIT_PAGE, stringResource(Res.string.book_reader_fit_page)) {
                                controller.setFit(scope, ReaderFitMode.FIT_PAGE)
                            }
                            ComicOptionChip(fitMode == ReaderFitMode.ORIGINAL, stringResource(Res.string.book_reader_fit_original)) {
                                controller.setFit(scope, ReaderFitMode.ORIGINAL)
                            }
                            ComicOptionChip(fitMode == ReaderFitMode.FIT_HEIGHT, stringResource(Res.string.comic_height)) {
                                controller.setFit(scope, ReaderFitMode.FIT_HEIGHT)
                            }
                            ComicOptionChip(fitMode == ReaderFitMode.STRETCH, stringResource(Res.string.comic_stretch)) {
                                controller.setFit(scope, ReaderFitMode.STRETCH)
                            }
                            ComicOptionChip(fitMode == ReaderFitMode.SMART, stringResource(Res.string.comic_smart)) {
                                controller.setFit(scope, ReaderFitMode.SMART)
                            }
                        }
                        SectionLabel(stringResource(Res.string.comic_origin))
                        ComicChipRow {
                            ZoomStart.entries.forEach { start ->
                                val label = when (start) {
                                    ZoomStart.AUTO -> Res.string.book_reader_background_auto
                                    ZoomStart.LEFT -> Res.string.comic_left
                                    ZoomStart.CENTER -> Res.string.comic_center
                                    ZoomStart.RIGHT -> Res.string.comic_right
                                }
                                ComicOptionChip(options.zoomStart == start, stringResource(label)) { controller.setZoomStart(scope, start) }
                            }
                        }
                    }
                    SettingsSwitchRow(stringResource(Res.string.book_reader_crop_borders), profile.autoCropBorders) {
                        if (profile.isWebtoon) controller.setStripCrop(scope, it) else controller.setAutoCropBorders(scope, it)
                    }
                    SettingsSwitchRow(stringResource(Res.string.book_reader_split_wide_pages), profile.splitWidePages) {
                        if (profile.isWebtoon) controller.setStripSplit(scope, it) else controller.setSplitWidePages(scope, it)
                    }
                    if (profile.splitWidePages) {
                        SettingsSwitchRow(stringResource(Res.string.comic_reverse_split), profile.reverseSplit) {
                            if (profile.isWebtoon) controller.setStripReverse(scope, it) else controller.setReverseSplit(scope, it)
                        }
                    } else {
                        SectionLabel(stringResource(Res.string.comic_rotate))
                        ComicChipRow {
                            WideRotation.entries.forEach { rotation ->
                                val label = when (rotation) {
                                    WideRotation.OFF -> stringResource(Res.string.book_reader_tap_preset_disabled)
                                    WideRotation.CLOCKWISE -> "↻ 90°"
                                    WideRotation.COUNTERCLOCKWISE -> "↺ 90°"
                                }
                                ComicOptionChip(profile.rotation == rotation, label) {
                                    if (profile.isWebtoon) controller.setStripRotation(scope, rotation) else controller.setRotateWide(scope, rotation)
                                }
                            }
                        }
                    }
                    if (profile.isWebtoon) {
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
                    }
                    SectionLabel(text = stringResource(Res.string.book_reader_orientation_label), topPadding = 12.dp)
                    ComicChipRow {
                        ComicOptionChip(profile.orientationLock == OrientationLock.FREE, stringResource(Res.string.book_reader_orientation_free)) {
                            controller.setOrientation(scope, OrientationLock.FREE)
                        }
                        ComicOptionChip(profile.orientationLock == OrientationLock.PORTRAIT, stringResource(Res.string.book_reader_orientation_portrait)) {
                            controller.setOrientation(scope, OrientationLock.PORTRAIT)
                        }
                        ComicOptionChip(profile.orientationLock == OrientationLock.LANDSCAPE, stringResource(Res.string.book_reader_orientation_landscape)) {
                            controller.setOrientation(scope, OrientationLock.LANDSCAPE)
                        }
                        ComicOptionChip(profile.orientationLock == OrientationLock.LOCKED_PORTRAIT, stringResource(Res.string.comic_lock_portrait)) {
                            controller.setOrientation(scope, OrientationLock.LOCKED_PORTRAIT)
                        }
                        ComicOptionChip(profile.orientationLock == OrientationLock.LOCKED_LANDSCAPE, stringResource(Res.string.comic_lock_landscape)) {
                            controller.setOrientation(scope, OrientationLock.LOCKED_LANDSCAPE)
                        }
                        ComicOptionChip(profile.orientationLock == OrientationLock.REVERSE_PORTRAIT, stringResource(Res.string.comic_reverse_portrait)) {
                            controller.setOrientation(scope, OrientationLock.REVERSE_PORTRAIT)
                        }
                    }
                }
                ComicSection.FILTERS -> {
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

                    ComicTintOptions(profile, controller)
                }
                ComicSection.TOUCH -> {
                    SectionLabel(text = stringResource(Res.string.book_reader_tap_zones_label), topPadding = 20.dp)
                    ComicChipRow {
                        TapZoneChip(TapZonePreset.L_SHAPED, profile.tapZonePreset, stringResource(Res.string.book_reader_tap_preset_l_shaped), controller, scope)
                        TapZoneChip(TapZonePreset.EDGE, profile.tapZonePreset, stringResource(Res.string.book_reader_tap_preset_edge), controller, scope)
                        TapZoneChip(TapZonePreset.KINDLISH, profile.tapZonePreset, stringResource(Res.string.book_reader_tap_preset_kindlish), controller, scope)
                        TapZoneChip(TapZonePreset.LEFT_HANDED, profile.tapZonePreset, stringResource(Res.string.book_reader_tap_preset_left_handed), controller, scope)
                        TapZoneChip(TapZonePreset.SIDES, profile.tapZonePreset, stringResource(Res.string.comic_sides), controller, scope)
                        TapZoneChip(TapZonePreset.FRAME, profile.tapZonePreset, stringResource(Res.string.comic_frame), controller, scope)
                        TapZoneChip(TapZonePreset.CORNER, profile.tapZonePreset, stringResource(Res.string.comic_corner), controller, scope)
                        TapZoneChip(TapZonePreset.BOOK, profile.tapZonePreset, stringResource(Res.string.book_reader_title_fallback), controller, scope)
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
                            mirrorX = profile.mirrorX,
                            mirrorY = profile.mirrorY,
                        )
                    }
                    SettingsSwitchRow(
                        label = stringResource(Res.string.book_reader_invert_tap_zones),
                        checked = profile.invertTapZones,
                        onChange = {
                            if (profile.isWebtoon) controller.setStripInvert(scope, it) else controller.setInvertTapZones(scope, it)
                        },
                    )
                    SettingsSwitchRow(stringResource(Res.string.comic_mirror_x), profile.mirrorX) {
                        if (profile.isWebtoon) controller.setStripMirrorX(scope, it) else controller.setMirrorX(scope, it)
                    }
                    SettingsSwitchRow(stringResource(Res.string.comic_mirror_y), profile.mirrorY) {
                        if (profile.isWebtoon) controller.setStripMirrorY(scope, it) else controller.setMirrorY(scope, it)
                    }
                }
                ComicSection.BEHAVIOR -> {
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
                    SettingsSwitchRow(stringResource(Res.string.comic_quality), options.highQuality) { enabled ->
                        controller.updateOptions { copy(highQuality = enabled) }
                    }
                    if (!profile.isWebtoon && profile.animatedPageTurns) {
                        SectionLabel(stringResource(Res.string.book_reader_layout_single))
                        TransitionChoices(options.transition) { selected -> controller.updateOptions { copy(transition = selected) } }
                        SectionLabel(stringResource(Res.string.book_reader_layout_double))
                        TransitionChoices(options.spreadTransition) { selected -> controller.updateOptions { copy(spreadTransition = selected) } }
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
                }
                ComicSection.DEVICE -> ComicDeviceOptions(profile, controller)
            }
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
        onClick = {
            if (controller.profile.value.isWebtoon) controller.setStripZones(scope, preset)
            else controller.setTapZonePreset(scope, preset)
        },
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
    mirrorX: Boolean,
    mirrorY: Boolean,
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
                        mirrorX = mirrorX,
                        mirrorY = mirrorY,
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

@Composable
private fun ComicDeviceOptions(profile: EffectiveComicProfile, controller: ComicReaderController) {
    val options = profile.options
    SectionLabel(stringResource(Res.string.comic_device))
    SettingsSwitchRow(stringResource(Res.string.comic_number), options.showNumber) { enabled ->
        controller.updateOptions { copy(showNumber = enabled) }
    }
    SettingsSwitchRow(stringResource(Res.string.comic_show_mode), options.showMode) { enabled ->
        controller.updateOptions { copy(showMode = enabled) }
    }
    SettingsSwitchRow(stringResource(Res.string.comic_show_zones), options.showZones) { enabled ->
        controller.updateOptions { copy(showZones = enabled) }
    }
    SettingsSwitchRow(stringResource(Res.string.comic_fullscreen), options.fullscreen) { enabled ->
        controller.updateOptions { copy(fullscreen = enabled) }
    }
    SettingsSwitchRow(stringResource(Res.string.comic_cutout), options.underCutout) { enabled ->
        controller.updateOptions { copy(underCutout = enabled) }
    }
    if (profile.isWebtoon) {
        CommitSliderRow(stringResource(Res.string.comic_strip_width), options.stripWidth, 1..100, { "$it%" }) { value ->
            controller.updateOptions { copy(stripWidth = value) }
        }
    } else {
        SettingsSwitchRow(stringResource(Res.string.comic_spread_cutout), options.spreadUnderCutout) { enabled ->
            controller.updateOptions { copy(spreadUnderCutout = enabled) }
        }
        SettingsSwitchRow(stringResource(Res.string.comic_fast_zoom), options.fastZoom) { enabled ->
            controller.updateOptions { copy(fastZoom = enabled) }
        }
    }
    SettingsSwitchRow(stringResource(Res.string.comic_long_press), options.longPress) { enabled ->
        controller.updateOptions { copy(longPress = enabled) }
    }
    SettingsSwitchRow(stringResource(Res.string.comic_volume), options.invertVolume) { enabled ->
        controller.updateOptions { copy(invertVolume = enabled) }
    }
    SettingsSwitchRow(stringResource(Res.string.comic_navigate), options.navigatePan) { enabled ->
        controller.updateOptions { copy(navigatePan = enabled) }
    }
    SettingsSwitchRow(stringResource(Res.string.comic_landscape), options.landscapeZoom) { enabled ->
        controller.updateOptions { copy(landscapeZoom = enabled) }
    }
    SettingsSwitchRow(stringResource(Res.string.comic_skip_read), options.skipRead) { enabled ->
        controller.updateOptions { copy(skipRead = enabled) }
    }
    SettingsSwitchRow(stringResource(Res.string.comic_skip_duplicates), options.skipDuplicates) { enabled ->
        controller.updateOptions { copy(skipDuplicates = enabled) }
    }
    SettingsSwitchRow(stringResource(Res.string.comic_folders), options.seriesFolders) { enabled ->
        controller.updateOptions { copy(seriesFolders = enabled) }
    }
    SettingsSwitchRow(
        stringResource(Res.string.comic_double_tap),
        if (profile.isWebtoon) options.stripDoubleTap else options.doubleTap,
    ) { enabled ->
        controller.updateOptions { if (profile.isWebtoon) copy(stripDoubleTap = enabled) else copy(doubleTap = enabled) }
    }
    CommitSliderRow(stringResource(Res.string.comic_zoom_speed), options.zoomMillis, 0..1000, { "$it ms" }) { value ->
        controller.updateOptions { copy(zoomMillis = value) }
    }
    CommitSliderRow(stringResource(Res.string.comic_interval), options.intervalSeconds, 1..30, { "$it s" }) { value ->
        controller.updateOptions { copy(intervalSeconds = value) }
    }
    CommitSliderRow(stringResource(Res.string.comic_light), options.screenBrightness, 0..100, { "$it%" }) { value ->
        controller.updateOptions { copy(screenBrightness = value) }
    }
    CommitSliderRow(stringResource(Res.string.comic_distance), options.hideDistance, 0..200, { "$it dp" }) { value ->
        controller.updateOptions { copy(hideDistance = value) }
    }
    SectionLabel(stringResource(Res.string.comic_rail))
    ComicChipRow {
        PageRail.entries.forEach { rail ->
            val label = when (rail) {
                PageRail.OFF -> Res.string.book_reader_tap_preset_disabled
                PageRail.LEFT -> Res.string.comic_left
                PageRail.RIGHT -> Res.string.comic_right
            }
            ComicOptionChip(profile.rail == rail, stringResource(label)) { controller.updateOptions { copy(rails = rails + (profile.mode to rail)) } }
        }
    }
    if (profile.rail != PageRail.OFF) {
        CommitSliderRow(stringResource(Res.string.comic_rail_height), options.railHeight, 25..100, { "$it%" }) { value ->
            controller.updateOptions { copy(railHeight = value) }
        }
    }
    SectionLabel(stringResource(Res.string.comic_flash))
    ComicChipRow {
        val white = stringResource(Res.string.book_reader_background_white)
        val black = stringResource(Res.string.book_reader_background_black)
        PageFlash.entries.forEach { flash ->
            val label = when (flash) {
                PageFlash.OFF -> stringResource(Res.string.book_reader_tap_preset_disabled)
                PageFlash.BLACK -> black
                PageFlash.WHITE -> white
                PageFlash.WHITE_BLACK -> "$white → $black"
            }
            ComicOptionChip(options.flash == flash, label) { controller.updateOptions { copy(flash = flash) } }
        }
    }
    if (options.flash != PageFlash.OFF) {
        CommitSliderRow(stringResource(Res.string.comic_flash_duration), options.flashMillis, 10..1000, { "$it ms" }) { value ->
            controller.updateOptions { copy(flashMillis = value) }
        }
        CommitSliderRow(stringResource(Res.string.comic_flash_interval), options.flashInterval, 1..100, { "$it" }) { value ->
            controller.updateOptions { copy(flashInterval = value) }
        }
    }
}

private enum class ComicSection { LAYOUT, FILTERS, TOUCH, BEHAVIOR, DEVICE }

@Composable
private fun ComicTintOptions(profile: EffectiveComicProfile, controller: ComicReaderController) {
    val options = profile.options
    SectionLabel(stringResource(Res.string.comic_device))
    SettingsSwitchRow(stringResource(Res.string.book_reader_color_filter_grayscale), options.grayscale) { enabled ->
        controller.updateOptions { copy(grayscale = enabled) }
    }
    SettingsSwitchRow(stringResource(Res.string.book_reader_color_filter_invert), options.invert) { enabled ->
        controller.updateOptions { copy(invert = enabled) }
    }
    CommitSliderRow(stringResource(Res.string.comic_tint), options.tintAlpha, 0..255, { "$it" }) { value ->
        controller.updateOptions { copy(tintAlpha = value) }
    }
    if (options.tintAlpha > 0) {
        Box(Modifier.fillMaxWidth().height(24.dp).background(Color(options.tintRed, options.tintGreen, options.tintBlue, options.tintAlpha)))
        CommitSliderRow(stringResource(Res.string.comic_red), options.tintRed, 0..255, { "$it" }) { value ->
            controller.updateOptions { copy(tintRed = value) }
        }
        CommitSliderRow(stringResource(Res.string.comic_green), options.tintGreen, 0..255, { "$it" }) { value ->
            controller.updateOptions { copy(tintGreen = value) }
        }
        CommitSliderRow(stringResource(Res.string.comic_blue), options.tintBlue, 0..255, { "$it" }) { value ->
            controller.updateOptions { copy(tintBlue = value) }
        }
        ComicChipRow {
            TintBlend.entries.forEach { blend ->
                val label = when (blend) {
                    TintBlend.NORMAL -> Res.string.comic_normal
                    TintBlend.MULTIPLY -> Res.string.comic_multiply
                    TintBlend.SCREEN -> Res.string.comic_screen
                    TintBlend.OVERLAY -> Res.string.comic_overlay
                    TintBlend.DARKEN -> Res.string.comic_darken
                    TintBlend.LIGHTEN -> Res.string.comic_lighten
                    TintBlend.DIFFERENCE -> Res.string.comic_difference
                }
                ComicOptionChip(options.tintBlend == blend, stringResource(label)) { controller.updateOptions { copy(tintBlend = blend) } }
            }
        }
    }
}

@Composable
private fun TransitionChoices(selected: TurnEffect, onChange: (TurnEffect) -> Unit) {
    ComicChipRow {
        TurnEffect.entries.forEach { effect ->
            val label = when (effect) {
                TurnEffect.SLIDE -> stringResource(Res.string.comic_slide)
                TurnEffect.FLIP -> stringResource(Res.string.comic_flip)
                TurnEffect.FLIP_LEFT -> stringResource(Res.string.comic_flip) + " ←"
                TurnEffect.FLIP_RIGHT -> stringResource(Res.string.comic_flip) + " →"
                TurnEffect.STACK_LEFT -> stringResource(Res.string.comic_stack) + " ←"
                TurnEffect.STACK_RIGHT -> stringResource(Res.string.comic_stack) + " →"
                TurnEffect.STACK_UP -> stringResource(Res.string.comic_stack) + " ↑"
                TurnEffect.STACK_DOWN -> stringResource(Res.string.comic_stack) + " ↓"
                TurnEffect.SPHERE -> stringResource(Res.string.comic_sphere)
                TurnEffect.CUBE_IN -> stringResource(Res.string.comic_cube_in)
                TurnEffect.CUBE_OUT -> stringResource(Res.string.comic_cube_out)
                TurnEffect.FADE -> stringResource(Res.string.comic_fade)
                TurnEffect.FADE_WHITE -> stringResource(Res.string.comic_fade) + " · " + stringResource(Res.string.book_reader_background_white)
                TurnEffect.NONE -> stringResource(Res.string.book_reader_tap_preset_disabled)
            }
            ComicOptionChip(selected == effect, label) { onChange(effect) }
        }
    }
}

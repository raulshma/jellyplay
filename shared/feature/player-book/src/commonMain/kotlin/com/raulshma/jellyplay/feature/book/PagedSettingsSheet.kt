package com.raulshma.jellyplay.feature.book

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.composables.icons.tabler.Tabler
import com.composables.icons.tabler.outline.List
import com.raulshma.jellyplay.core.datastore.reader.ColorFilterPreset
import com.raulshma.jellyplay.core.datastore.reader.ReaderBackground
import com.raulshma.jellyplay.core.datastore.reader.ReaderStore
import com.raulshma.jellyplay.core.datastore.reader.ReadingDirection
import com.raulshma.jellyplay.core.datastore.reader.ReadingLayout
import com.raulshma.jellyplay.core.designsystem.theme.houseFilterChipColors
import com.raulshma.jellyplay.core.ui.components.TvSafeSheet
import com.raulshma.jellyplay.feature.book.generated.resources.Res
import com.raulshma.jellyplay.feature.book.generated.resources.book_reader_animated_turns
import com.raulshma.jellyplay.feature.book.generated.resources.book_reader_background_auto
import com.raulshma.jellyplay.feature.book.generated.resources.book_reader_background_black
import com.raulshma.jellyplay.feature.book.generated.resources.book_reader_background_dark_gray
import com.raulshma.jellyplay.feature.book.generated.resources.book_reader_background_label
import com.raulshma.jellyplay.feature.book.generated.resources.book_reader_background_white
import com.raulshma.jellyplay.feature.book.generated.resources.book_reader_behavior
import com.raulshma.jellyplay.feature.book.generated.resources.book_reader_color_filter_custom
import com.raulshma.jellyplay.feature.book.generated.resources.book_reader_color_filter_grayscale
import com.raulshma.jellyplay.feature.book.generated.resources.book_reader_color_filter_invert
import com.raulshma.jellyplay.feature.book.generated.resources.book_reader_color_filter_label
import com.raulshma.jellyplay.feature.book.generated.resources.book_reader_color_filter_none
import com.raulshma.jellyplay.feature.book.generated.resources.book_reader_color_filter_sepia
import com.raulshma.jellyplay.feature.book.generated.resources.book_reader_crop_borders
import com.raulshma.jellyplay.feature.book.generated.resources.book_reader_direction_ltr
import com.raulshma.jellyplay.feature.book.generated.resources.book_reader_direction_rtl
import com.raulshma.jellyplay.feature.book.generated.resources.book_reader_filter_contrast
import com.raulshma.jellyplay.feature.book.generated.resources.book_reader_filter_warmth
import com.raulshma.jellyplay.feature.book.generated.resources.book_reader_fit_mode
import com.raulshma.jellyplay.feature.book.generated.resources.book_reader_fit_original
import com.raulshma.jellyplay.feature.book.generated.resources.book_reader_fit_page
import com.raulshma.jellyplay.feature.book.generated.resources.book_reader_fit_width
import com.raulshma.jellyplay.feature.book.generated.resources.book_reader_layout
import com.raulshma.jellyplay.feature.book.generated.resources.book_reader_layout_double
import com.raulshma.jellyplay.feature.book.generated.resources.book_reader_layout_single
import com.raulshma.jellyplay.feature.book.generated.resources.book_reader_pdf_view_continuous
import com.raulshma.jellyplay.feature.book.generated.resources.book_reader_pdf_view_mode
import com.raulshma.jellyplay.feature.book.generated.resources.book_reader_pdf_view_paged
import com.raulshma.jellyplay.feature.book.generated.resources.book_reader_settings
import com.raulshma.jellyplay.feature.book.generated.resources.book_reader_toc
import com.raulshma.jellyplay.feature.book.generated.resources.book_reader_toc_rail
import com.raulshma.jellyplay.feature.book.generated.resources.book_reader_volume_keys
import org.jetbrains.compose.resources.stringResource

/**
 * The settings sheet for PAGED books: the per-book reading direction chips,
 * the per-session page-fit chips ([ReaderFitMode] is view state — deliberately
 * not persisted), the behavior section, plus the TOC entry when the format
 * has one (PDF outlines only — CBZ/CBR books have no TOC story, so the row is
 * absent rather than disabled). PDF additionally exposes continuous vertical
 * scroll (`reader_pdf_scroll_mode`), margin crop, background and GPU color
 * filter controls riding the shared global `ReaderSlice` axes.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PagedSettingsSheet(
    direction: ReadingDirection,
    layout: ReadingLayout,
    tocAvailable: Boolean,
    fitMode: ReaderFitMode,
    prefs: ReaderPrefsSnapshot,
    preferences: ReaderPreferences,
    onSetDirection: (ReadingDirection) -> Unit,
    onSetLayout: (ReadingLayout) -> Unit,
    onSetFitMode: (ReaderFitMode) -> Unit,
    onBehaviorChange: (ReaderBehaviorState) -> Unit,
    onOpenToc: () -> Unit,
    onDismissRequest: () -> Unit,
) {
    val behavior = prefs.behaviorState()
    val isPdf = tocAvailable
    val pdfScrollMode = isPdf && prefs.global.pdfScrollMode
    TvSafeSheet(onDismissRequest = onDismissRequest) {
        Column(
            modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
        ) {
            SheetTitle(text = stringResource(Res.string.book_reader_settings))
            if (isPdf) {
                SectionLabel(text = stringResource(Res.string.book_reader_pdf_view_mode), topPadding = 8.dp)
                PagedPdfChipRow {
                    PagedPdfChip(selected = !pdfScrollMode, label = stringResource(Res.string.book_reader_pdf_view_paged)) {
                        preferences.setPdfScrollMode(false)
                    }
                    PagedPdfChip(selected = pdfScrollMode, label = stringResource(Res.string.book_reader_pdf_view_continuous)) {
                        preferences.setPdfScrollMode(true)
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                FilterChip(
                    colors = houseFilterChipColors(),
                    selected = direction == ReadingDirection.LTR,
                    onClick = { onSetDirection(ReadingDirection.LTR) },
                    label = { Text(stringResource(Res.string.book_reader_direction_ltr)) },
                )
                FilterChip(
                    colors = houseFilterChipColors(),
                    selected = direction == ReadingDirection.RTL,
                    onClick = { onSetDirection(ReadingDirection.RTL) },
                    label = { Text(stringResource(Res.string.book_reader_direction_rtl)) },
                )
            }
            if (!pdfScrollMode) {
                SectionLabel(text = stringResource(Res.string.book_reader_layout), topPadding = 8.dp)
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    FilterChip(
                        colors = houseFilterChipColors(),
                        selected = layout == ReadingLayout.SINGLE,
                        onClick = { onSetLayout(ReadingLayout.SINGLE) },
                        label = { Text(stringResource(Res.string.book_reader_layout_single)) },
                    )
                    FilterChip(
                        colors = houseFilterChipColors(),
                        selected = layout == ReadingLayout.DOUBLE,
                        onClick = { onSetLayout(ReadingLayout.DOUBLE) },
                        label = { Text(stringResource(Res.string.book_reader_layout_double)) },
                    )
                }
                SectionLabel(text = stringResource(Res.string.book_reader_fit_mode), topPadding = 8.dp)
                PagedPdfChipRow {
                    FilterChip(
                        colors = houseFilterChipColors(),
                        selected = fitMode == ReaderFitMode.FIT_WIDTH,
                        onClick = { onSetFitMode(ReaderFitMode.FIT_WIDTH) },
                        label = { Text(stringResource(Res.string.book_reader_fit_width)) },
                    )
                    FilterChip(
                        colors = houseFilterChipColors(),
                        selected = fitMode == ReaderFitMode.FIT_PAGE,
                        onClick = { onSetFitMode(ReaderFitMode.FIT_PAGE) },
                        label = { Text(stringResource(Res.string.book_reader_fit_page)) },
                    )
                    FilterChip(
                        colors = houseFilterChipColors(),
                        selected = fitMode == ReaderFitMode.ORIGINAL,
                        onClick = { onSetFitMode(ReaderFitMode.ORIGINAL) },
                        label = { Text(stringResource(Res.string.book_reader_fit_original)) },
                    )
                }
            }
            SectionLabel(text = stringResource(Res.string.book_reader_behavior))
            SettingsSwitchRow(
                label = stringResource(Res.string.book_reader_volume_keys),
                checked = behavior.volumeKeyPaging,
                onChange = { onBehaviorChange(behavior.copy(volumeKeyPaging = it)) },
            )
            SettingsSwitchRow(
                label = stringResource(Res.string.book_reader_animated_turns),
                checked = behavior.animatedPageTurns,
                onChange = { onBehaviorChange(behavior.copy(animatedPageTurns = it)) },
            )
            if (tocAvailable) {
                SettingsSwitchRow(
                    label = stringResource(Res.string.book_reader_toc_rail),
                    checked = behavior.tocRailVisible,
                    onChange = { onBehaviorChange(behavior.copy(tocRailVisible = it)) },
                )
            }
            if (isPdf) {
                SettingsSwitchRow(
                    label = stringResource(Res.string.book_reader_crop_borders),
                    checked = prefs.global.autoCropBorders,
                    onChange = { preferences.setAutoCropBorders(it) },
                )
                SectionLabel(text = stringResource(Res.string.book_reader_background_label), topPadding = 16.dp)
                PagedPdfChipRow {
                    PagedPdfChip(prefs.global.readerBackground == ReaderBackground.BLACK, stringResource(Res.string.book_reader_background_black)) {
                        preferences.setReaderBackground(ReaderBackground.BLACK)
                    }
                    PagedPdfChip(prefs.global.readerBackground == ReaderBackground.DARK_GRAY, stringResource(Res.string.book_reader_background_dark_gray)) {
                        preferences.setReaderBackground(ReaderBackground.DARK_GRAY)
                    }
                    PagedPdfChip(prefs.global.readerBackground == ReaderBackground.WHITE, stringResource(Res.string.book_reader_background_white)) {
                        preferences.setReaderBackground(ReaderBackground.WHITE)
                    }
                    PagedPdfChip(prefs.global.readerBackground == ReaderBackground.AUTO, stringResource(Res.string.book_reader_background_auto)) {
                        preferences.setReaderBackground(ReaderBackground.AUTO)
                    }
                }
                SectionLabel(text = stringResource(Res.string.book_reader_color_filter_label), topPadding = 16.dp)
                PagedPdfChipRow {
                    PagedPdfChip(prefs.global.colorFilterPreset == ColorFilterPreset.NONE, stringResource(Res.string.book_reader_color_filter_none)) {
                        preferences.setColorFilterPreset(ColorFilterPreset.NONE)
                    }
                    PagedPdfChip(prefs.global.colorFilterPreset == ColorFilterPreset.INVERT, stringResource(Res.string.book_reader_color_filter_invert)) {
                        preferences.setColorFilterPreset(ColorFilterPreset.INVERT)
                    }
                    PagedPdfChip(prefs.global.colorFilterPreset == ColorFilterPreset.SEPIA, stringResource(Res.string.book_reader_color_filter_sepia)) {
                        preferences.setColorFilterPreset(ColorFilterPreset.SEPIA)
                    }
                    PagedPdfChip(prefs.global.colorFilterPreset == ColorFilterPreset.GRAYSCALE, stringResource(Res.string.book_reader_color_filter_grayscale)) {
                        preferences.setColorFilterPreset(ColorFilterPreset.GRAYSCALE)
                    }
                    PagedPdfChip(prefs.global.colorFilterPreset == ColorFilterPreset.CUSTOM, stringResource(Res.string.book_reader_color_filter_custom)) {
                        preferences.setColorFilterPreset(ColorFilterPreset.CUSTOM)
                    }
                }
                CommitSliderRow(
                    label = stringResource(Res.string.book_reader_filter_warmth),
                    value = prefs.global.colorFilterWarmth,
                    range = ReaderStore.MIN_COLOR_WARMTH..ReaderStore.MAX_COLOR_WARMTH,
                    valueCaption = { "$it" },
                    onCommit = { preferences.setColorFilterWarmth(it) },
                )
                CommitSliderRow(
                    label = stringResource(Res.string.book_reader_filter_contrast),
                    value = prefs.global.colorFilterContrast,
                    range = ReaderStore.MIN_COLOR_CONTRAST..ReaderStore.MAX_COLOR_CONTRAST,
                    valueCaption = { "$it" },
                    onCommit = { preferences.setColorFilterContrast(it) },
                )
            }
            if (tocAvailable) {
                TextButton(
                    onClick = onOpenToc,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                ) {
                    Icon(imageVector = Tabler.Outline.List, contentDescription = null)
                    Spacer(modifier = Modifier.size(8.dp))
                    Text(stringResource(Res.string.book_reader_toc))
                }
            }
            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}

@Composable
private fun PagedPdfChipRow(content: @Composable RowScope.() -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        content = content,
    )
}

@Composable
private fun PagedPdfChip(selected: Boolean, label: String, onClick: () -> Unit) {
    FilterChip(
        colors = houseFilterChipColors(),
        selected = selected,
        onClick = onClick,
        label = { Text(label) },
    )
}

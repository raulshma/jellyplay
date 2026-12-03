package com.raulshma.jellyplay.feature.details

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.unit.dp
import com.composables.icons.tabler.Tabler
import com.composables.icons.tabler.outline.Stack2
import com.raulshma.jellyplay.core.model.MediaDetail
import com.raulshma.jellyplay.core.model.MediaSource
import com.raulshma.jellyplay.core.model.MediaSourceVersionInfo
import com.raulshma.jellyplay.core.model.preferredMediaSource
import com.raulshma.jellyplay.core.model.toVersionDisplayInfo
import com.raulshma.jellyplay.core.ui.components.SheetHeader
import com.raulshma.jellyplay.core.ui.components.TvSafeSheet
import com.raulshma.jellyplay.core.ui.components.VersionOptionCard
import com.raulshma.jellyplay.core.ui.tv.LocalTvMode
import com.raulshma.jellyplay.core.ui.tv.ifElse
import com.raulshma.jellyplay.core.ui.tv.tryRequestFocus
import com.raulshma.jellyplay.core.ui.tv.tvFocusGroupRestorer
import com.raulshma.jellyplay.feature.details.generated.resources.Res
import com.raulshma.jellyplay.feature.details.generated.resources.detail_version_select
import org.jetbrains.compose.resources.stringResource

/**
 * One resolved card of the detail screen's version picker — the pure output of
 * [buildVersionPickerOptions], unit-testable without composing anything.
 */
@Immutable
internal data class VersionPickerOption(
    /** The media source id handed back through the play dispatch. */
    val sourceId: String,
    /** Structured presentation (headline, multi-line plugin details, quality, specs, type). */
    val info: MediaSourceVersionInfo,
    val isSelected: Boolean,
)

/**
 * Pure selection-state derivation for the version picker: one option per
 * [MediaSource], with the effective active source ([MediaDetail.preferredMediaSource]
 * — matching what Play dispatches and [DetailMediaInfoSection] inspects) marked
 * as selected. Pure → directly unit-testable.
 */
internal fun buildVersionPickerOptions(
    detail: MediaDetail,
    selectedSourceId: String?,
): List<VersionPickerOption> {
    val activeSourceId = detail.preferredMediaSource(selectedSourceId)?.id
    return detail.mediaSources.map { source ->
        VersionPickerOption(
            sourceId = source.id,
            info = source.toVersionDisplayInfo(),
            isSelected = source.id == activeSourceId,
        )
    }
}

/**
 * The detail screen's version picker (multi-version items): a `TvSafeSheet`
 * presenting full-width vertical [VersionOptionCard]s so both rich probed
 * library versions (codec, audio, container, size, bitrate) and multi-line
 * plugin descriptors (Gelato / AIOStreams) remain readable without clipping.
 * Selection updates the pending pick — the Play button dispatches it through
 * `onPlayClick` and [DetailMediaInfoSection] immediately reflects its streams.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun VersionPickerSheet(
    detail: MediaDetail,
    selectedSourceId: String?,
    onSelect: (sourceId: String) -> Unit,
    onDismiss: () -> Unit,
) {
    val isTv = LocalTvMode.current
    val options = remember(detail, selectedSourceId) {
        buildVersionPickerOptions(detail, selectedSourceId)
    }
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(isTv, options) {
        if (isTv && options.isNotEmpty()) {
            focusRequester.tryRequestFocus("version_sheet")
        }
    }

    TvSafeSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 16.dp),
        ) {
            SheetHeader(
                title = stringResource(Res.string.detail_version_select),
                icon = Tabler.Outline.Stack2,
                onClose = onDismiss,
            )
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .tvFocusGroupRestorer(),
                contentPadding = PaddingValues(
                    horizontal = if (isTv) 4.dp else 16.dp,
                    vertical = 4.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                itemsIndexed(
                    items = options,
                    key = { _, option -> option.sourceId },
                    contentType = { _, _ -> "versionOption" },
                ) { index, option ->
                    val isTarget = option.isSelected || (options.none { it.isSelected } && index == 0)
                    VersionOptionCard(
                        info = option.info,
                        selected = option.isSelected,
                        onClick = {
                            onSelect(option.sourceId)
                            onDismiss()
                        },
                        focusRequesterModifier = Modifier.ifElse(
                            isTarget,
                            Modifier.focusRequester(focusRequester),
                        ),
                    )
                }
            }
        }
    }
}

package com.raulshma.jellyplay.feature.player.video.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.unit.dp
import com.composables.icons.tabler.Tabler
import com.composables.icons.tabler.outline.Stack2
import com.raulshma.jellyplay.core.ui.components.PlayerModalBottomSheet
import com.raulshma.jellyplay.core.ui.components.SheetHeader
import com.raulshma.jellyplay.core.ui.components.VersionOptionCard
import com.raulshma.jellyplay.core.ui.tv.LocalTvMode
import com.raulshma.jellyplay.core.ui.tv.ifElse
import com.raulshma.jellyplay.core.ui.tv.tryRequestFocus
import com.raulshma.jellyplay.core.ui.tv.verticalWrapAround
import com.raulshma.jellyplay.feature.player.video.PlayerVersionOption

/**
 * In-player Version picker sheet backed by the shared [VersionOptionCard] so
 * multi-version files and Gelato / AIOStreams plugin sources show full
 * multi-line descriptors, quality badges, and technical specs consistently
 * with the Details screen's `VersionPickerSheet`.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PlayerVersionPickerSheet(
    title: String,
    options: List<PlayerVersionOption>,
    onSelect: (sourceId: String) -> Unit,
    onDismiss: () -> Unit,
    footer: @Composable (() -> Unit)? = null,
) {
    val isTv = LocalTvMode.current
    val focusRequester = remember { FocusRequester() }

    LaunchedEffect(isTv, options) {
        if (isTv && options.isNotEmpty()) {
            focusRequester.tryRequestFocus("sheet")
        }
    }

    PlayerModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 16.dp),
        ) {
            SheetHeader(
                title = title,
                icon = Tabler.Outline.Stack2,
            )
            Spacer(Modifier.height(8.dp))
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalWrapAround()
                    .weight(1f, fill = false),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                itemsIndexed(
                    items = options,
                    key = { _, option -> option.sourceId },
                    contentType = { _, _ -> "version" },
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
            if (footer != null) {
                Spacer(Modifier.height(8.dp))
                footer()
            }
        }
    }
}

package com.raulshma.jellyplay.feature.player.video.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.composables.icons.tabler.Tabler
import com.composables.icons.tabler.outline.AlertCircle
import com.composables.icons.tabler.outline.Clock
import com.composables.icons.tabler.outline.PlayerSkipForward
import com.composables.icons.tabler.outline.Refresh
import com.composables.icons.tabler.outline.Search
import com.composables.icons.tabler.outline.Subtitles
import com.composables.icons.tabler.outline.X
import com.raulshma.jellyplay.core.designsystem.theme.LocalThemeAppearance
import com.raulshma.jellyplay.core.designsystem.theme.ShapeCache
import com.raulshma.jellyplay.core.designsystem.theme.bundleBorder
import com.raulshma.jellyplay.core.designsystem.theme.houseTextFieldColors
import com.raulshma.jellyplay.core.designsystem.theme.monoStyleOr
import com.raulshma.jellyplay.core.ui.animation.FadeThroughAnimatedContent
import com.raulshma.jellyplay.core.ui.components.JellyPlayCircularProgressIndicator
import com.raulshma.jellyplay.core.ui.components.PlayerModalBottomSheet
import com.raulshma.jellyplay.core.ui.components.SheetHeader
import com.raulshma.jellyplay.core.ui.tv.LocalTvMode
import com.raulshma.jellyplay.core.ui.tv.rememberTvFocusState
import com.raulshma.jellyplay.core.ui.tv.tryRequestFocus
import com.raulshma.jellyplay.core.ui.tv.tvFocusIndicator
import com.raulshma.jellyplay.feature.player.video.SubtitlePreviewState
import com.raulshma.jellyplay.feature.player.video.generated.resources.Res
import com.raulshma.jellyplay.feature.player.video.generated.resources.player_video_subtitle_cue_search_clamped
import com.raulshma.jellyplay.feature.player.video.generated.resources.player_video_subtitle_cue_search_empty
import com.raulshma.jellyplay.feature.player.video.generated.resources.player_video_subtitle_cue_search_heard_at
import com.raulshma.jellyplay.feature.player.video.generated.resources.player_video_subtitle_cue_search_hint
import com.raulshma.jellyplay.feature.player.video.generated.resources.player_video_subtitle_cue_search_image_notice
import com.raulshma.jellyplay.feature.player.video.generated.resources.player_video_subtitle_cue_search_jump
import com.raulshma.jellyplay.feature.player.video.generated.resources.player_video_subtitle_cue_search_loading
import com.raulshma.jellyplay.feature.player.video.generated.resources.player_video_subtitle_cue_search_matches
import com.raulshma.jellyplay.feature.player.video.generated.resources.player_video_subtitle_cue_search_no_matches
import com.raulshma.jellyplay.feature.player.video.generated.resources.player_video_subtitle_cue_search_placeholder
import com.raulshma.jellyplay.feature.player.video.generated.resources.player_video_subtitle_cue_search_title
import com.raulshma.jellyplay.feature.player.video.generated.resources.player_video_subtitle_delay_reset
import com.raulshma.jellyplay.feature.player.video.subtitle.SubtitleCueSearch
import org.jetbrains.compose.resources.stringResource

/**
 * Searchable "Sync to Heard Line" subtitle cue sheet: pauses playback and
 * snapshots [heardAtMs] on open, scrolls directly to the cue nearest the
 * current playback position, supports accent/case/punctuation-insensitive
 * multi-word AND search, and lets the user tap the line they just heard to
 * compute & apply `(heardAtMs - cueStartMs).coerceIn(-30_000L, 30_000L)` and
 * resume playback immediately. Also provides **Jump to line** (seek) and
 * **Reset** (zero offset).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SubtitleCueSearchSheet(
    previewState: SubtitlePreviewState,
    heardAtMs: Long,
    currentDelayMs: Long,
    wasPlayingOnOpen: Boolean,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onSheetVisibleChange: (Boolean) -> Unit,
    onEnsureCuesLoaded: () -> Unit,
    onApplyDelay: (Long) -> Unit,
    onJumpToCue: (Long) -> Unit,
    onDismiss: () -> Unit,
) {
    val isTv = LocalTvMode.current
    var query by rememberSaveable { mutableStateOf("") }
    var actionCommitted by remember { mutableStateOf(false) }
    var hasAutoScrolled by remember { mutableStateOf(false) }

    val currentOnResume by rememberUpdatedState(onResume)
    val currentOnSheetVisibleChange by rememberUpdatedState(onSheetVisibleChange)

    val allCues = previewState.cues.orEmpty()
    val cueIndex = remember(allCues) {
        SubtitleCueSearch.Index(allCues)
    }
    val filteredCues = remember(cueIndex, query) {
        cueIndex.search(query)
    }
    val nearestTrackIndex = remember(allCues, heardAtMs, currentDelayMs) {
        SubtitleCueSearch.findNearestCueIndex(allCues, heardAtMs, currentDelayMs)
    }

    val listState = rememberLazyListState()
    val searchFocusRequester = remember { FocusRequester() }

    // On open: pause playback while searching, enable the preview pump, and
    // trigger an on-demand fetch if cues are not loaded yet.
    LaunchedEffect(Unit) {
        if (wasPlayingOnOpen) onPause()
        currentOnSheetVisibleChange(true)
        if (!previewState.isLoading && previewState.cues.isNullOrEmpty() && !previewState.isImageSubtitle) {
            onEnsureCuesLoaded()
        }
        if (isTv) searchFocusRequester.tryRequestFocus("subtitle-cue-search")
    }

    // Auto-scroll to the nearest cue once when the full cue list arrives.
    LaunchedEffect(allCues, nearestTrackIndex) {
        if (!hasAutoScrolled && allCues.isNotEmpty() && nearestTrackIndex >= 0 && query.isBlank()) {
            listState.scrollToItem((nearestTrackIndex - 1).coerceAtLeast(0))
            hasAutoScrolled = true
        }
    }

    // Restore playback if the user dismisses without committing an action.
    DisposableEffect(Unit) {
        onDispose {
            currentOnSheetVisibleChange(false)
            if (!actionCommitted && wasPlayingOnOpen) {
                currentOnResume()
            }
        }
    }

    PlayerModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
        ) {
            SheetHeader(
                title = stringResource(Res.string.player_video_subtitle_cue_search_title),
                icon = Tabler.Outline.Subtitles,
            )

            Spacer(Modifier.height(6.dp))

            Text(
                text = stringResource(Res.string.player_video_subtitle_cue_search_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Spacer(Modifier.height(12.dp))

            // Context bar: captured timestamp + current delay + Reset button.
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Surface(
                    shape = ShapeCache.smoothPill,
                    color = MaterialTheme.colorScheme.primaryContainer,
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            Tabler.Outline.Clock,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(14.dp),
                        )
                        Text(
                            text = stringResource(
                                Res.string.player_video_subtitle_cue_search_heard_at,
                                SubtitleCueSearch.formatCueTimestampMs(heardAtMs),
                            ),
                            style = LocalThemeAppearance.current.monoStyleOr(
                                MaterialTheme.typography.labelMedium.copy(
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.SemiBold,
                                ),
                            ),
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.testTag("subtitle_cue_search_heard_at"),
                        )
                    }
                }

                Surface(
                    shape = ShapeCache.smoothPill,
                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
                ) {
                    Text(
                        text = formatDelayLabelMs(currentDelayMs),
                        style = LocalThemeAppearance.current.monoStyleOr(MaterialTheme.typography.labelMedium.copy(fontFamily = FontFamily.Monospace)),
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                            .testTag("subtitle_cue_search_current_delay"),
                    )
                }

                Spacer(Modifier.weight(1f))

                TextButton(
                    onClick = { onApplyDelay(0L) },
                    enabled = currentDelayMs != 0L,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    modifier = Modifier.testTag("subtitle_cue_search_reset"),
                ) {
                    Icon(
                        Tabler.Outline.Refresh,
                        contentDescription = null,
                        modifier = Modifier.size(15.dp),
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(stringResource(Res.string.player_video_subtitle_delay_reset))
                }
            }

            if (!previewState.trackLabel.isNullOrBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = previewState.trackLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Spacer(Modifier.height(10.dp))

            // Search input (shown once cues are loaded or available).
            if (allCues.isNotEmpty()) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(searchFocusRequester)
                        .testTag("subtitle_cue_search_input"),
                    singleLine = true,
                    placeholder = {
                        Text(stringResource(Res.string.player_video_subtitle_cue_search_placeholder))
                    },
                    leadingIcon = {
                        Icon(
                            Tabler.Outline.Search,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                    },
                    trailingIcon = if (query.isNotEmpty()) {
                        {
                            IconButton(
                                onClick = { query = "" },
                                modifier = Modifier.testTag("subtitle_cue_search_clear"),
                            ) {
                                Icon(
                                    Tabler.Outline.X,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        }
                    } else null,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = {}),
                    shape = ShapeCache.smooth12,
                    colors = houseTextFieldColors(),
                )

                Spacer(Modifier.height(6.dp))

                Text(
                    text = stringResource(
                        Res.string.player_video_subtitle_cue_search_matches,
                        filteredCues.size,
                        allCues.size,
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testTag("subtitle_cue_search_count"),
                )

                Spacer(Modifier.height(8.dp))
            }

            // Body: loading / image-subtitle notice / empty / cue list.
FadeThroughAnimatedContent(
    targetState = when {
        previewState.isLoading -> "loading"
        previewState.isImageSubtitle -> "image"
        allCues.isEmpty() -> "empty"
        filteredCues.isEmpty() -> "nomatch"
        else -> "content"
    },
    label = "cueSearch",
) { extracted ->
when (extracted) {
                "loading" -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(180.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            JellyPlayCircularProgressIndicator(modifier = Modifier.size(28.dp))
                            Text(
                                text = stringResource(Res.string.player_video_subtitle_cue_search_loading),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }

                "image" -> {
                    NoticeCard(
                        message = stringResource(Res.string.player_video_subtitle_cue_search_image_notice),
                        testTag = "subtitle_cue_search_image_notice",
                    )
                }

                "empty" -> {
                    NoticeCard(
                        message = stringResource(Res.string.player_video_subtitle_cue_search_empty),
                        testTag = "subtitle_cue_search_empty",
                    )
                }

                "nomatch" -> {
                    NoticeCard(
                        message = stringResource(
                            Res.string.player_video_subtitle_cue_search_no_matches,
                            query.trim(),
                        ),
                        testTag = "subtitle_cue_search_no_matches",
                    )
                }

                else -> {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 160.dp, max = 380.dp)
                            .testTag("subtitle_cue_search_list"),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        items(
                            items = filteredCues,
                            key = { "${it.index}:${it.cue.startTimeUs}" },
                        ) { indexed ->
                            val computed = remember(heardAtMs, indexed.startMs) {
                                SubtitleCueSearch.computeSyncDelay(heardAtMs, indexed.startMs)
                            }
                            val isNearest = indexed.index == nearestTrackIndex
                            CueSearchRow(
                                indexed = indexed,
                                computed = computed,
                                isNearest = isNearest,
                                onSyncClick = {
                                    actionCommitted = true
                                    onApplyDelay(computed.clampedDelayMs)
                                    if (wasPlayingOnOpen) onResume()
                                    onDismiss()
                                },
                                onJumpClick = {
                                    actionCommitted = true
                                    onJumpToCue(indexed.startMs)
                                    if (wasPlayingOnOpen) onResume()
                                    onDismiss()
                                },
                            )
                        }
                    }
                }
            }
}
        }
    }
}

@Composable
private fun CueSearchRow(
    indexed: SubtitleCueSearch.IndexedCue,
    computed: SubtitleCueSearch.ComputedSyncDelay,
    isNearest: Boolean,
    onSyncClick: () -> Unit,
    onJumpClick: () -> Unit,
) {
    val rowFocus = rememberTvFocusState()
    val jumpFocus = rememberTvFocusState()
    val delayText = if (computed.wasClamped) {
        stringResource(
            Res.string.player_video_subtitle_cue_search_clamped,
            formatDelayLabelMs(computed.clampedDelayMs),
        )
    } else {
        val signed = if (computed.clampedDelayMs > 0L) "+${formatDelayLabelMs(computed.clampedDelayMs)}" else formatDelayLabelMs(computed.clampedDelayMs)
        signed
    }

    Surface(
        shape = ShapeCache.smooth12,
        color = if (isNearest) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh
        },
        border = if (isNearest) {
            LocalThemeAppearance.current.bundleBorder(BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)))
        } else null,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .tvFocusIndicator(rowFocus, ShapeCache.smooth8)
                    .clip(ShapeCache.smooth8)
                    .then(rowFocus.focusModifier)
                    .focusable()
                    .onKeyEvent { event ->
                        if (event.type == KeyEventType.KeyDown &&
                            (event.key == Key.DirectionCenter || event.key == Key.Enter || event.key == Key.NumPadEnter)
                        ) {
                            onSyncClick()
                            true
                        } else {
                            false
                        }
                    }
                    .clickable(onClick = onSyncClick)
                    .padding(4.dp)
                    .testTag("subtitle_cue_row_${indexed.index}"),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = SubtitleCueSearch.formatCueTimestampMs(indexed.startMs),
                        style = LocalThemeAppearance.current.monoStyleOr(
                            MaterialTheme.typography.labelMedium.copy(
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.SemiBold,
                            ),
                        ),
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        text = "→ $delayText",
                        style = LocalThemeAppearance.current.monoStyleOr(MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace)),
                        color = if (computed.wasClamped) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }
                Text(
                    text = indexed.cue.text.toString(),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Box(
                modifier = Modifier
                    .size(36.dp)
                    .tvFocusIndicator(jumpFocus, CircleShape)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f))
                    .then(jumpFocus.focusModifier)
                    .focusable()
                    .onKeyEvent { event ->
                        if (event.type == KeyEventType.KeyDown &&
                            (event.key == Key.DirectionCenter || event.key == Key.Enter || event.key == Key.NumPadEnter)
                        ) {
                            onJumpClick()
                            true
                        } else {
                            false
                        }
                    }
                    .clickable(onClick = onJumpClick)
                    .testTag("subtitle_cue_jump_${indexed.index}"),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Tabler.Outline.PlayerSkipForward,
                    contentDescription = stringResource(Res.string.player_video_subtitle_cue_search_jump),
                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

@Composable
private fun NoticeCard(
    message: String,
    testTag: String,
) {
    Surface(
        shape = ShapeCache.smooth12,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier
            .fillMaxWidth()
            .testTag(testTag),
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                Tabler.Outline.AlertCircle,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp),
            )
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

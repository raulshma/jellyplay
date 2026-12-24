package com.raulshma.jellyplay.feature.home

import com.raulshma.jellyplay.core.ui.components.posterSharedElementKey
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.composables.icons.tabler.Tabler
import com.composables.icons.tabler.outline.DotsVertical
import com.composables.icons.tabler.outline.Refresh
import com.raulshma.jellyplay.core.data.util.ArtworkUrls
import com.raulshma.jellyplay.core.model.formatBytes
import com.raulshma.jellyplay.core.model.leavingLabel
import com.raulshma.jellyplay.core.model.wallNowMillis
import com.raulshma.jellyplay.core.ui.adaptive.LocalAdaptiveInfo
import com.raulshma.jellyplay.core.ui.adaptive.bottomPadding
import com.raulshma.jellyplay.core.ui.adaptive.contentPadding
import com.raulshma.jellyplay.core.ui.animation.FadeThroughAnimatedContent
import com.raulshma.jellyplay.core.ui.components.JellyPlayScreenScaffold
import com.raulshma.jellyplay.core.ui.components.PosterCard
import com.raulshma.jellyplay.core.ui.components.rememberScreenBackgroundColorState
import com.raulshma.jellyplay.core.ui.tv.CenteredBringIntoView
import com.raulshma.jellyplay.core.ui.tv.LocalTvMode
import com.raulshma.jellyplay.core.ui.tv.TvGrabInitialFocus
import com.raulshma.jellyplay.core.ui.tv.tvFocusGroupRestorer
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel
import com.raulshma.jellyplay.feature.home.generated.resources.Res
import com.raulshma.jellyplay.feature.home.generated.resources.leavingsoon_empty
import com.raulshma.jellyplay.feature.home.generated.resources.leavingsoon_keep
import com.raulshma.jellyplay.feature.home.generated.resources.leavingsoon_postpone
import com.raulshma.jellyplay.feature.home.generated.resources.leavingsoon_refresh_cd
import com.raulshma.jellyplay.feature.home.generated.resources.leavingsoon_request_removal
import com.raulshma.jellyplay.feature.home.generated.resources.leavingsoon_title
import com.raulshma.jellyplay.feature.home.generated.resources.leavingsoon_total_reclaimable

/**
 * Leaving Soon: dated removals soonest-first with the total
 * reclaimable size; per-row Keep / Postpone / Request-removal actions.
 */
@Composable
fun LeavingSoonScreen(
    onBack: () -> Unit,
    onOpenItem: (String) -> Unit = {},
    viewModel: LeavingSoonViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val artwork: ArtworkUrls = koinInject()
    val isTv = LocalTvMode.current
    val adaptiveInfo = LocalAdaptiveInfo.current
    val contentPad = adaptiveInfo.contentPadding(isTv)
    val focusRequester = remember { FocusRequester() }
    TvGrabInitialFocus(focusRequester = focusRequester, itemCount = 1, tag = "leavingsoon_init")

    JellyPlayScreenScaffold(
        title = stringResource(Res.string.leavingsoon_title),
        onBack = onBack,
        backgroundColorState = rememberScreenBackgroundColorState(),
        actions = {
            IconButton(onClick = { viewModel.refresh() }) {
                Icon(Tabler.Outline.Refresh, contentDescription = stringResource(Res.string.leavingsoon_refresh_cd))
            }
        },
    ) { innerPadding ->
        CenteredBringIntoView {
            FadeThroughAnimatedContent(
                targetState = state,
                contentKey = { it::class },
                label = "leavingSoon",
            ) { current ->
            when (current) {
                LeavingSoonUiState.Loading -> Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .padding(start = contentPad, end = contentPad, top = 8.dp)
                        .tvFocusGroupRestorer()
                        .focusRequester(focusRequester),
                ) {
                    Text(
                        text = stringResource(Res.string.leavingsoon_refresh_cd),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }

                LeavingSoonUiState.Empty -> Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .padding(start = contentPad, end = contentPad, top = 8.dp)
                        .tvFocusGroupRestorer()
                        .focusRequester(focusRequester),
                ) {
                    Text(
                        text = stringResource(Res.string.leavingsoon_empty),
                        style = MaterialTheme.typography.bodyLarge,
                    )
                }

                is LeavingSoonUiState.Ready -> {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                            .tvFocusGroupRestorer()
                            .focusRequester(focusRequester),
                        contentPadding = PaddingValues(
                            start = contentPad,
                            end = contentPad,
                            top = 8.dp,
                            bottom = adaptiveInfo.bottomPadding(isTv),
                        ),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        item(key = "ls-total") {
                            Text(
                                text = stringResource(
                                    Res.string.leavingsoon_total_reclaimable,
                                    current.totalReclaimableBytes.formatBytes(),
                                ),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                        items(
                            items = current.rows,
                            key = { row -> row.entry.providerKey + row.entry.itemKey },
                            contentType = { "leavingSoonRow" },
                        ) { row ->
                            var menuOpen by remember(row.entry.itemKey) { mutableStateOf(false) }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                val item = row.item
                                if (item != null) {
                                    PosterCard(
                                        item = item,
                                        sharedElementKey = posterSharedElementKey(item.id),
                                        imageUrl = artwork.poster(item),
                                        onClick = { onOpenItem(item.id) },
                                        modifier = Modifier.width(92.dp),
                                    )
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = item?.name?.takeIf { it.isNotBlank() } ?: row.entry.title,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    Text(
                                        text = leavingLabel(row.entry.leavesAtMs, wallNowMillis()),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.error,
                                    )
                                    if (row.entry.sizeBytes > 0) {
                                        Text(
                                            text = row.entry.sizeBytes.formatBytes(),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                                Box {
                                    IconButton(onClick = { menuOpen = true }) {
                                        Icon(Tabler.Outline.DotsVertical, contentDescription = null)
                                    }
                                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                                        val jellyfinId = row.entry.jellyfinItemId
                                        DropdownMenuItem(
                                            text = { Text(stringResource(Res.string.leavingsoon_keep)) },
                                            enabled = jellyfinId != null,
                                            onClick = {
                                                menuOpen = false
                                                jellyfinId?.let { viewModel.keep(it) }
                                            },
                                        )
                                        DropdownMenuItem(
                                            text = { Text(stringResource(Res.string.leavingsoon_postpone)) },
                                            enabled = jellyfinId != null,
                                            onClick = {
                                                menuOpen = false
                                                jellyfinId?.let { viewModel.postpone(it, 30) }
                                            },
                                        )
                                        DropdownMenuItem(
                                            text = { Text(stringResource(Res.string.leavingsoon_request_removal)) },
                                            enabled = jellyfinId != null,
                                            onClick = {
                                                menuOpen = false
                                                jellyfinId?.let { viewModel.requestRemoval(it) }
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
        }
    }
}

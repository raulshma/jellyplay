package com.raulshma.jellyplay.feature.admin.statistics

import com.raulshma.jellyplay.core.designsystem.theme.rememberDetailEntrance
import com.raulshma.jellyplay.core.designsystem.theme.detailEntrance
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import com.raulshma.jellyplay.core.ui.components.JellyPlayLinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import com.raulshma.jellyplay.core.ui.components.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import org.jetbrains.compose.resources.stringResource

import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import org.koin.compose.viewmodel.koinViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.composables.icons.tabler.Tabler
import com.composables.icons.tabler.outline.ArrowsUpDown
import com.composables.icons.tabler.outline.Check
import com.composables.icons.tabler.outline.FileDownload
import com.composables.icons.tabler.outline.InfoCircle
import com.raulshma.jellyplay.core.designsystem.theme.AnimationTokens
import com.raulshma.jellyplay.core.designsystem.theme.ShapeCache
import com.raulshma.jellyplay.core.model.PlaybackReportingStatus
import com.raulshma.jellyplay.core.model.UserStatistics
import com.raulshma.jellyplay.core.ui.adaptive.LocalAdaptiveInfo
import com.raulshma.jellyplay.core.ui.adaptive.bottomPadding
import com.raulshma.jellyplay.core.ui.animation.FadeThroughAnimatedContent
import com.raulshma.jellyplay.core.ui.animation.pressScaleTarget
import com.raulshma.jellyplay.core.ui.components.ErrorScreen
import com.raulshma.jellyplay.core.ui.components.JellyPlayScreenScaffold
import com.raulshma.jellyplay.core.ui.components.focusIndicator
import com.raulshma.jellyplay.core.ui.components.ScreenLoadingState
import com.raulshma.jellyplay.core.ui.message.LocalUserMessageBus
import com.raulshma.jellyplay.core.ui.tv.TvGrabInitialFocus
import com.raulshma.jellyplay.core.ui.tv.tvFocusGroupRestorer
import com.raulshma.jellyplay.feature.admin.generated.resources.Res
import com.raulshma.jellyplay.feature.admin.generated.resources.admin_completion
import com.raulshma.jellyplay.feature.admin.generated.resources.admin_failed_load_statistics
import com.raulshma.jellyplay.feature.admin.generated.resources.admin_stat_active_now
import com.raulshma.jellyplay.feature.admin.generated.resources.admin_stat_episodes
import com.raulshma.jellyplay.feature.admin.generated.resources.admin_stat_movies
import com.raulshma.jellyplay.feature.admin.generated.resources.admin_stat_songs
import com.raulshma.jellyplay.feature.admin.generated.resources.admin_stat_total_plays
import com.raulshma.jellyplay.feature.admin.generated.resources.admin_stat_total_users
import com.raulshma.jellyplay.feature.admin.generated.resources.admin_user_statistics_title
import com.raulshma.jellyplay.feature.admin.generated.resources.user_stats_export_cd
import com.raulshma.jellyplay.feature.admin.generated.resources.user_stats_export_shared
import com.raulshma.jellyplay.feature.admin.generated.resources.user_stats_sort_cd
import com.raulshma.jellyplay.feature.admin.statistics.components.SummaryStatCard

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UserStatisticsScreen(
    onBack: () -> Unit,
    onUserDetail: (userId: String) -> Unit,
    viewModel: UserStatisticsViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val adaptiveInfo = LocalAdaptiveInfo.current
    val statisticsExport = rememberStatisticsExport()
    val bus = LocalUserMessageBus.current
    val exportSharedMessage = stringResource(Res.string.user_stats_export_shared)
    var showSortMenu by remember { mutableStateOf(false) }

    // TV focus-on-launch: focus the first user card once data arrives so D-pad input lands on
    // content, not the navigation drawer.
    val listFocusRequester = remember { FocusRequester() }
    TvGrabInitialFocus(
        focusRequester = listFocusRequester,
        itemCount = if (state.isLoading || state.error != null) 0 else state.users.size.coerceAtLeast(1),
        tag = "user_stats_init",
    )

    // The CSV share request rides the VM's one-shot exportRequests channel
    // (the codified StateManagementConventions §2 idiom) — the former
    // shareRequested parked boolean + consumeExportRequest dance re-fired
    // the share sheet on re-subscription (a StateFlow replays its current
    // value to every new collector). Keyed on Unit: this collector lives for
    // the screen's composition lifetime and consumes each request exactly
    // once. The request carries the exported row snapshot as its payload —
    // reading the composition `state` here would race the recomposition (the
    // channel emission can land before the re-merged state recomposes) and
    // export the PREVIOUS rows.
    LaunchedEffect(Unit) {
        viewModel.exportRequests.collect { users ->
            statisticsExport.shareUserStatsCsv(users)
            bus.info(exportSharedMessage)
        }
    }

    JellyPlayScreenScaffold(
        title = stringResource(Res.string.admin_user_statistics_title),
        onBack = onBack,
        actions = {
            IconButton(onClick = { showSortMenu = true }) {
                Icon(
                    Tabler.Outline.ArrowsUpDown,
                    contentDescription = stringResource(Res.string.user_stats_sort_cd),
                )
            }
            DropdownMenu(
                expanded = showSortMenu,
                onDismissRequest = { showSortMenu = false },
            ) {
                UserStatisticsSort.entries.forEach { sort ->
                    DropdownMenuItem(
                        text = { Text(stringResource(sort.labelRes)) },
                        onClick = {
                            viewModel.setSort(sort)
                            showSortMenu = false
                        },
                        leadingIcon = {
                            if (state.sort == sort) {
                                Icon(Tabler.Outline.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                            } else {
                                Spacer(modifier = Modifier.size(18.dp))
                            }
                        },
                    )
                }
            }
            IconButton(onClick = { viewModel.requestExport() }) {
                Icon(
                    Tabler.Outline.FileDownload,
                    contentDescription = stringResource(Res.string.user_stats_export_cd),
                )
            }
        },
    ) { paddingValues ->
FadeThroughAnimatedContent(
    targetState = when {
        state.isLoading -> "loading"
        state.error != null -> "error"
        else -> "content"
    },
    label = "userStatistics",
) { extracted ->
when (extracted) {
            "loading" -> ScreenLoadingState()
            "error" -> ErrorScreen(
                message = state.error ?: stringResource(Res.string.admin_failed_load_statistics),
                onRetry = { viewModel.loadStatistics() },
            )
            else -> PullToRefreshBox(
                isRefreshing = state.isRefreshing,
                onRefresh = { viewModel.refresh() },
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues),
            ) {
                val listState = rememberLazyListState()
                val sectionEntrance = rememberDetailEntrance()
                // Hoisted visible-item observation: loads per-user counts as rows
                // enter the viewport without attaching a LaunchedEffect per card.
                LaunchedEffect(listState, state.users) {
                    val knownUserIds = state.users.mapTo(HashSet()) { it.userId }
                    snapshotFlow {
                        listState.layoutInfo.visibleItemsInfo.mapNotNull { info ->
                            (info.key as? String)?.takeIf { it in knownUserIds }
                        }
                    }
                        .distinctUntilChanged()
                        .collect { visibleUserIds ->
                            visibleUserIds.forEach(viewModel::ensureCountsLoaded)
                        }
                }
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .tvFocusGroupRestorer()
                        .focusRequester(listFocusRequester),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(
                        start = 8.dp,
                        end = 8.dp,
                        top = 8.dp,
                        bottom = adaptiveInfo.bottomPadding(),
                    ),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    item {
                        Box(modifier = Modifier.detailEntrance(progress = { sectionEntrance.value }, itemIndex = 0)) {
                            PluginStatusBanner(pluginStatus = state.pluginStatus)
                        }
                    }

                    item {
                        Box(modifier = Modifier.detailEntrance(progress = { sectionEntrance.value }, itemIndex = 1)) {
                            SummaryRow(
                                totalUsers = state.totalUsers.toLong(),
                                activeThisWeek = state.activeThisWeek.toLong(),
                                totalPlays = state.totalPlays.toLong(),
                            )
                        }
                    }

                    itemsIndexed(
                        items = state.users,
                        key = { _, it -> it.userId },
                        contentType = { _, _ -> "userStat" },
                    ) { index, user ->
                        UserStatisticsCard(
                            user = user,
                            pluginStatus = state.pluginStatus,
                            onClick = { onUserDetail(user.userId) },
                            modifier = Modifier.detailEntrance(
                                progress = { sectionEntrance.value },
                                itemIndex = index + 2,
                            ),
                        )
                    }
                }
            }
        }
}
    }
}

@Composable
private fun PluginStatusBanner(pluginStatus: PlaybackReportingStatus) {
    if (pluginStatus == PlaybackReportingStatus.UNAVAILABLE) {
        Card(
            shape = ShapeCache.smooth16,
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.tertiaryContainer,
            ),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
        ) {
            Row(
                modifier = Modifier.padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    Tabler.Outline.InfoCircle,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onTertiaryContainer,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(Modifier.width(12.dp))
                Text(
                    "Limited stats available. Install the Playback Reporting plugin for watch time data and detailed analytics.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                )
            }
        }
    }
}

@Composable
private fun SummaryRow(
    totalUsers: Long,
    activeThisWeek: Long,
    totalPlays: Long,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        SummaryStatCard(
            value = totalUsers,
            label = stringResource(Res.string.admin_stat_total_users),
            modifier = Modifier.weight(1f),
        )
        SummaryStatCard(
            value = activeThisWeek,
            label = stringResource(Res.string.admin_stat_active_now),
            modifier = Modifier.weight(1f),
        )
        SummaryStatCard(
            value = totalPlays,
            label = stringResource(Res.string.admin_stat_total_plays),
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun UserStatisticsCard(
    user: UserStatistics,
    pluginStatus: PlaybackReportingStatus,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale = animateFloatAsState(
        targetValue = pressScaleTarget(isPressed = isPressed, defaultScale = AnimationTokens.CardPressScale),
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "userCardScale",
    )
    val containerColors = listOf(
        MaterialTheme.colorScheme.primaryContainer,
        MaterialTheme.colorScheme.secondaryContainer,
        MaterialTheme.colorScheme.tertiaryContainer,
    )
    val avatarColor = containerColors[user.userId.hashCode().mod(containerColors.size)]

    Card(
        shape = ShapeCache.smooth20,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ),
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp)
            .graphicsLayer { scaleX = scale.value; scaleY = scale.value }
            .focusIndicator(ShapeCache.smooth20)
            .clickable(interactionSource = interactionSource, indication = null, onClick = onClick),
    ) {
        Column(modifier = Modifier.padding(20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(avatarColor),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        user.userName.take(1).uppercase(),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
                Spacer(Modifier.width(16.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            user.userName,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        if (user.isAdmin) {
                            Spacer(Modifier.width(8.dp))
                            Box(
                                modifier = Modifier
                                    .clip(ShapeCache.smoothPill)
                                    .background(MaterialTheme.colorScheme.primaryContainer)
                                    .padding(horizontal = 8.dp, vertical = 2.dp),
                            ) {
                                Text(
                                    "Admin",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                )
                            }
                        }
                        if (user.isCurrentlyActive) {
                            Spacer(Modifier.width(8.dp))
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.primary),
                            )
                        }
                    }
                    val lastSeen = user.lastSeen
                    if (!lastSeen.isNullOrBlank()) {
                        Text(
                            // Formatted (V-59): the server's raw ISO-8601
                            // with nanoseconds ("2026-12-10T17:03:28.126…")
                            // rendered verbatim.
                            "Last seen: ${formatLastSeen(lastSeen)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            Spacer(Modifier.height(12.dp))

            // Zero counts render nothing (V-59): "0 Episodes" pills on
            // every inactive user read as broken data, not as a pending
            // fetch (the fetched values fill in when the row's lazy
            // fetch lands, same as the songs/watch-time pills below).
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (user.moviePlayCount > 0) {
                    StatPill("${user.moviePlayCount} " + stringResource(Res.string.admin_stat_movies))
                }
                if (user.episodePlayCount > 0) {
                    StatPill("${user.episodePlayCount} " + stringResource(Res.string.admin_stat_episodes))
                }
                if (user.songPlayCount > 0) StatPill("${user.songPlayCount} " + stringResource(Res.string.admin_stat_songs))
                if (pluginStatus == PlaybackReportingStatus.AVAILABLE && user.totalWatchTimeSec > 0) {
                    StatPill(formatDuration(user.totalWatchTimeSec))
                }
            }

            if (user.completionRate > 0f) {
                Spacer(Modifier.height(12.dp))
                // Plain determinate bar + percent (V-59): the wavy
                // indicator's transparent track + end stop-dot rendered as
                // a short segment and a stray dot floating at the card's
                // right edge, with the value itself nowhere to be seen.
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        stringResource(Res.string.admin_completion),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(6.dp)
                            .clip(ShapeCache.smooth4)
                            .background(MaterialTheme.colorScheme.surfaceVariant),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxHeight()
                                .fillMaxWidth(user.completionRate.coerceIn(0f, 1f))
                                .background(MaterialTheme.colorScheme.primary),
                        )
                    }
                    Text(
                        "${(user.completionRate.coerceIn(0f, 1f) * 100).toInt()}%",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
    }
}

@Composable
private fun StatPill(text: String) {
    Box(
        modifier = Modifier
            .clip(ShapeCache.smoothPill)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .padding(horizontal = 10.dp, vertical = 4.dp),
    ) {
        Text(
            text,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

private fun formatDuration(seconds: Long): String =
    com.raulshma.jellyplay.core.ui.components.formatDurationApproxSeconds(seconds)

/**
 * The card's "Last seen" face (V-59): server ISO-8601 (offset or naive,
 * nanosecond precision) → "Dec 10, 2026 · 5:03 PM" in the default locale.
 * Unparseable values fall back to the raw string — a garbled timestamp
 * beats a crash on an admin screen.
 */
private fun formatLastSeen(iso: String): String {
    val formatter = java.time.format.DateTimeFormatter.ofPattern("MMM d, yyyy · h:mm a", java.util.Locale.getDefault())
    val parsed = runCatching { java.time.OffsetDateTime.parse(iso) }.getOrNull()
        ?.toLocalDateTime()
        ?: runCatching { java.time.LocalDateTime.parse(iso) }.getOrNull()
        ?: return iso
    return formatter.format(parsed)
}

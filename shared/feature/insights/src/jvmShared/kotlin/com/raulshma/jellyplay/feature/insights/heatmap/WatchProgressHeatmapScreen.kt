package com.raulshma.jellyplay.feature.insights.heatmap

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import com.raulshma.jellyplay.core.ui.components.PullToRefreshBox
import com.raulshma.jellyplay.core.ui.harness.harnessClickTarget
import com.raulshma.jellyplay.core.ui.tv.LocalTvMode
import com.raulshma.jellyplay.core.ui.components.TvSafeSheet
import com.raulshma.jellyplay.core.ui.components.SheetDragHandle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import kotlin.math.roundToInt
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.layout.ContentScale
import coil3.size.Size as CoilSize
import com.raulshma.jellyplay.feature.insights.generated.resources.Res
import com.raulshma.jellyplay.feature.insights.generated.resources.insights_activity_grid
import com.raulshma.jellyplay.feature.insights.generated.resources.insights_cd_configure_heatmap
import com.raulshma.jellyplay.feature.insights.generated.resources.insights_cd_next_year
import com.raulshma.jellyplay.feature.insights.generated.resources.insights_cd_open_reading_stats
import com.raulshma.jellyplay.feature.insights.generated.resources.insights_cd_previous_year
import com.raulshma.jellyplay.feature.insights.generated.resources.insights_cd_share
import com.raulshma.jellyplay.feature.insights.generated.resources.insights_day_sat
import com.raulshma.jellyplay.feature.insights.generated.resources.insights_day_sun
import com.raulshma.jellyplay.feature.insights.generated.resources.insights_day_thu
import com.raulshma.jellyplay.feature.insights.generated.resources.insights_day_tue
import com.raulshma.jellyplay.feature.insights.generated.resources.insights_days_format
import com.raulshma.jellyplay.feature.insights.generated.resources.insights_duration_hm
import com.raulshma.jellyplay.feature.insights.generated.resources.insights_duration_m
import com.raulshma.jellyplay.feature.insights.generated.resources.insights_duration_under_minute
import com.raulshma.jellyplay.feature.insights.generated.resources.insights_filter_type
import com.raulshma.jellyplay.feature.insights.generated.resources.insights_heatmap_summary
import com.raulshma.jellyplay.feature.insights.generated.resources.insights_legend_less
import com.raulshma.jellyplay.feature.insights.generated.resources.insights_legend_more
import com.raulshma.jellyplay.feature.insights.generated.resources.insights_loading
import com.raulshma.jellyplay.feature.insights.generated.resources.insights_minutes_watched
import com.raulshma.jellyplay.feature.insights.generated.resources.insights_no_activity
import com.raulshma.jellyplay.feature.insights.generated.resources.insights_no_activity_for_year
import com.raulshma.jellyplay.feature.insights.generated.resources.insights_played
import com.raulshma.jellyplay.feature.insights.generated.resources.insights_plugin_missing_message
import com.raulshma.jellyplay.feature.insights.generated.resources.insights_select_year
import com.raulshma.jellyplay.feature.insights.generated.resources.insights_sessions_watched
import com.raulshma.jellyplay.feature.insights.generated.resources.insights_share_chooser_title
import com.raulshma.jellyplay.feature.insights.generated.resources.insights_stat_active_days
import com.raulshma.jellyplay.feature.insights.generated.resources.insights_stat_current_streak
import com.raulshma.jellyplay.feature.insights.generated.resources.insights_stat_longest_streak
import com.raulshma.jellyplay.feature.insights.generated.resources.insights_title_watch_progress
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import com.composables.icons.tabler.Tabler
import com.raulshma.jellyplay.core.ui.image.MediaImage
import com.composables.icons.tabler.outline.AlertTriangle
import com.composables.icons.tabler.outline.Books
import com.composables.icons.tabler.outline.Check
import com.composables.icons.tabler.outline.ChevronLeft
import com.composables.icons.tabler.outline.ChevronRight
import com.composables.icons.tabler.outline.Filter
import com.composables.icons.tabler.outline.Photo
import com.composables.icons.tabler.outline.PlayerPlay
import com.composables.icons.tabler.outline.Share
import com.raulshma.jellyplay.core.data.repository.DailyWatchActivity
import com.raulshma.jellyplay.core.data.repository.HeatmapFilter
import com.raulshma.jellyplay.core.designsystem.theme.bundleBorder
import com.raulshma.jellyplay.core.designsystem.theme.chipContainerColor
import com.raulshma.jellyplay.core.designsystem.theme.chipContentColor
import com.raulshma.jellyplay.core.designsystem.theme.LocalThemeAppearance
import com.raulshma.jellyplay.core.designsystem.theme.topSheetShape
import com.raulshma.jellyplay.core.designsystem.theme.fadedOutlineVariantColor
import com.raulshma.jellyplay.core.designsystem.theme.ShapeCache
import com.raulshma.jellyplay.core.designsystem.theme.isLightColor
import com.raulshma.jellyplay.core.ui.adaptive.LocalAdaptiveInfo
import com.raulshma.jellyplay.core.ui.adaptive.WindowSizeClass
import com.raulshma.jellyplay.core.ui.animation.FadeThroughAnimatedContent
import com.raulshma.jellyplay.core.ui.components.ScreenLoadingState
import com.raulshma.jellyplay.core.ui.components.ErrorScreen
import com.raulshma.jellyplay.core.ui.components.JellyPlayScreenScaffold
import com.raulshma.jellyplay.core.ui.components.focusIndicator
import com.raulshma.jellyplay.core.ui.tv.TvGrabInitialFocus
import com.raulshma.jellyplay.core.ui.tv.rememberTvFocusState
import com.raulshma.jellyplay.core.ui.tv.tvFocusIndicator
import com.raulshma.jellyplay.core.ui.tv.tvFocusRestorer
import com.raulshma.jellyplay.core.ui.tv.TvFocusDefaults
import com.raulshma.jellyplay.core.ui.tv.input.onDpadKey
import kotlinx.coroutines.launch
import java.time.LocalDate

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WatchProgressHeatmapScreen(
    onBack: () -> Unit,
    onItemClick: (String) -> Unit = {},
    onOpenReadingStats: () -> Unit = {},
    viewModel: WatchProgressHeatmapViewModel = koinViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val adaptiveInfo = LocalAdaptiveInfo.current
    // Share seam (editor picker gating pattern): the Android actual carries the
    // capture + FileProvider chooser bodies; the desktop actual
    // snapshots the same layer and opens the PNG in the system viewer. The
    // chooser title resolves here in composition — the legacy body called
    // Context.getString at share time. The capture: the grid records
    // itself into this layer each draw pass and both actuals snapshot it
    // (subtree share, not whole-window).
    val captureLayer = rememberGraphicsLayer()
    val shareChooserTitle = stringResource(Res.string.insights_share_chooser_title)
    val share = rememberHeatmapShare(shareChooserTitle, captureLayer)

    // TV focus-on-launch: focus the heatmap content once it arrives so D-pad input lands on
    // content, not the navigation drawer.
    val contentFocusRequester = remember { FocusRequester() }
    TvGrabInitialFocus(
        focusRequester = contentFocusRequester,
        itemCount = if (state.loadPhase is WatchProgressHeatmapLoadPhase.Loading) 0 else 1,
        tag = "heatmap_init",
    )

    // The share request rides the VM's one-shot shareRequests channel (the
    // codified StateManagementConventions §2 idiom) — the former
    // shareRequested parked boolean + HeatmapEvent.ShareConsumed consume
    // dance re-fired the share sheet on re-subscription (a StateFlow replays
    // its current value to every new collector). Keyed on the share seam:
    // the collector relaunches when the seam appears or is re-created (the
    // body needs the seam to snapshot the grid's own capture layer), and
    // while the seam is absent there IS no collector — requests buffer in
    // the channel and drain once the seam arrives. Each request is consumed
    // exactly once.
    LaunchedEffect(share) {
        if (share == null) return@LaunchedEffect
        viewModel.shareRequests.collect {
            share.shareHeatmapImage()
        }
    }

    JellyPlayScreenScaffold(
        title = stringResource(Res.string.insights_title_watch_progress),
        onBack = onBack,
        actions = {
            val readingStatsFocusState = rememberTvFocusState()
            IconButton(
                onClick = onOpenReadingStats,
                modifier = Modifier
                    .then(readingStatsFocusState.focusModifier)
                    .tvFocusIndicator(readingStatsFocusState, CircleShape),
            ) {
                Icon(
                    Tabler.Outline.Books,
                    contentDescription = stringResource(Res.string.insights_cd_open_reading_stats),
                )
            }
            if (share != null) {
                val shareFocusState = rememberTvFocusState()
                IconButton(
                    onClick = { viewModel.requestShare() },
                    // e2e: click-reach target (harness-gated no-op) — see HarnessClickBridge.
                    modifier = Modifier
                        .harnessClickTarget("insights-heatmap-share")
                        .then(shareFocusState.focusModifier)
                        .tvFocusIndicator(shareFocusState, CircleShape),
                ) {
                    Icon(Tabler.Outline.Share, contentDescription = stringResource(Res.string.insights_cd_share))
                }
            }
            var menuExpanded by remember { mutableStateOf(false) }
            Box {
                val filterFocusState = rememberTvFocusState()
                IconButton(
                    onClick = { menuExpanded = true },
                    modifier = Modifier.then(filterFocusState.focusModifier).tvFocusIndicator(filterFocusState, CircleShape),
                ) {
                    Icon(Tabler.Outline.Filter, contentDescription = stringResource(Res.string.insights_cd_configure_heatmap))
                }
                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false },
                ) {
                    Text(
                        text = stringResource(Res.string.insights_filter_type),
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold,
                    )
                    HeatmapFilter.entries.forEach { filter ->
                        DropdownMenuItem(
                            text = { Text(filter.label) },
                            onClick = {
                                viewModel.onEvent(HeatmapEvent.SetFilter(filter))
                                menuExpanded = false
                            },
                            leadingIcon = {
                                if (state.filter == filter) {
                                    Icon(Tabler.Outline.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                                } else {
                                    Spacer(modifier = Modifier.size(18.dp))
                                }
                            }
                        )
                    }
                    HorizontalDivider(color = fadedOutlineVariantColor(), modifier = Modifier.padding(vertical = 4.dp))
                    Text(
                        text = stringResource(Res.string.insights_select_year),
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold,
                    )
                    val currentYear = java.time.LocalDate.now().year
                    for (y in currentYear downTo (currentYear - 4)) {
                        DropdownMenuItem(
                            text = { Text(y.toString()) },
                            onClick = {
                                viewModel.onEvent(HeatmapEvent.SetYear(y))
                                menuExpanded = false
                            },
                            leadingIcon = {
                                if (state.year == y) {
                                    Icon(Tabler.Outline.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                                } else {
                                    Spacer(modifier = Modifier.size(18.dp))
                                }
                            }
                        )
                    }
                }
            }
        },
    ) { innerPadding ->
        val isTv = LocalTvMode.current
        // The content face is one lambda invoked from the single else site
        // below (its pull-to-refresh indicator reads the phase), as the
        // former fall-through rendered it.
        val heatmapContent: @Composable () -> Unit = {
                if (adaptiveInfo.windowSizeClass == WindowSizeClass.Compact) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .tvFocusRestorer()
                            .focusGroup()
                            .focusRequester(contentFocusRequester)
                            .padding(innerPadding)
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp),
                    ) {
                        if (!state.isPluginAvailable) {
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = ShapeCache.smooth8,
                                color = MaterialTheme.colorScheme.errorContainer,
                            ) {
                                Text(
                                    text = stringResource(Res.string.insights_plugin_missing_message),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier.padding(12.dp),
                                )
                            }
                            Spacer(Modifier.height(8.dp))
                        }

                        if (state.dailyActivities.isEmpty()) {
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = ShapeCache.smooth8,
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            ) {
                                Text(
                                    text = stringResource(Res.string.insights_no_activity_for_year, state.year),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(12.dp),
                                )
                            }
                            Spacer(Modifier.height(8.dp))
                        }

                        YearSelector(
                            year = state.year,
                            onYearChange = { viewModel.onEvent(HeatmapEvent.SetYear(it)) },
                        )

                        Spacer(Modifier.height(12.dp))

                        StreakStats(streakInfo = state.streakInfo)

                        Spacer(Modifier.height(16.dp))

                        FilterChips(
                            currentFilter = state.filter,
                            onFilterChange = { viewModel.onEvent(HeatmapEvent.SetFilter(it)) },
                        )

                        Spacer(Modifier.height(12.dp))

                        HeatmapGrid(
                            year = state.year,
                            dailyActivities = state.dailyActivities,
                            minActivityDate = state.minActivityDate,
                            onDayClick = { viewModel.onEvent(HeatmapEvent.SelectDay(it)) },
                            captureLayer = captureLayer,
                        )
                    }
                } else {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .tvFocusRestorer()
                            .focusGroup()
                            .focusRequester(contentFocusRequester)
                            .padding(innerPadding)
                            .padding(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(24.dp),
                    ) {
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(16.dp),
                        ) {
                            if (!state.isPluginAvailable) {
                                Surface(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = ShapeCache.smooth8,
                                    color = MaterialTheme.colorScheme.errorContainer,
                                ) {
                                    Text(
                                        text = stringResource(Res.string.insights_plugin_missing_message),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onErrorContainer,
                                        modifier = Modifier.padding(12.dp),
                                    )
                                }
                            }

                            if (state.dailyActivities.isEmpty()) {
                                Surface(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = ShapeCache.smooth8,
                                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                ) {
                                    Text(
                                        text = stringResource(Res.string.insights_no_activity_for_year, state.year),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(12.dp),
                                    )
                                }
                            }

                            YearSelector(
                                year = state.year,
                                onYearChange = { viewModel.onEvent(HeatmapEvent.SetYear(it)) },
                            )

                            StreakStats(streakInfo = state.streakInfo)

                            FilterChips(
                                currentFilter = state.filter,
                                onFilterChange = { viewModel.onEvent(HeatmapEvent.SetFilter(it)) },
                            )
                        }

                        Column(
                            modifier = Modifier
                                .weight(1.5f)
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(16.dp),
                        ) {
                            Text(
                                text = stringResource(Res.string.insights_activity_grid),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                            )

                            HeatmapGrid(
                                year = state.year,
                                dailyActivities = state.dailyActivities,
                                minActivityDate = state.minActivityDate,
                                onDayClick = { viewModel.onEvent(HeatmapEvent.SelectDay(it)) },
                                captureLayer = captureLayer,
                            )
                        }
                    }
                }
            }
        val contentFace: @Composable () -> Unit = {
            if (isTv) {
                heatmapContent()
            } else {
                PullToRefreshBox(
                    isRefreshing = state.loadPhase is WatchProgressHeatmapLoadPhase.Loading,
                    onRefresh = { viewModel.refresh() },
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                ) {
                    heatmapContent()
                }
            }
        }
        // ONE contentFace call site: the spinner and the Failed-over-empty
        // error face keep their rung precedence via the guarded arms; every
        // other phase flows through the else arm, so a refresh never
        // remounts the heatmap content (and its scroll states).
        val phase = state.loadPhase
FadeThroughAnimatedContent(
    targetState = when {
        phase is WatchProgressHeatmapLoadPhase.Loading && state.dailyActivities.isEmpty() -> "loading"
        phase is WatchProgressHeatmapLoadPhase.Failed && state.dailyActivities.isEmpty() -> "error"
        else -> "content"
    },
    label = "heatmap",
) { extracted ->
when (extracted) {
            "loading" -> {
                ScreenLoadingState(
                    message = stringResource(Res.string.insights_loading),
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                )
            }
            "error" -> {
                val content: @Composable (Modifier) -> Unit = { mod ->
                    ErrorScreen(
                        message = (phase as? WatchProgressHeatmapLoadPhase.Failed)?.message.orEmpty(),
                        onRetry = { viewModel.refresh() },
                        icon = Tabler.Outline.AlertTriangle,
                        modifier = mod.fillMaxSize(),
                    )
                }
                if (isTv) {
                    content(Modifier.padding(innerPadding))
                } else {
                    PullToRefreshBox(
                        isRefreshing = state.loadPhase is WatchProgressHeatmapLoadPhase.Loading,
                        onRefresh = { viewModel.refresh() },
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding),
                    ) {
                        content(Modifier)
                    }
                }
            }
            else -> contentFace()
        }
}
    }

    state.selectedDay?.let { dayInfo ->
        DayDetailSheet(
            dayInfo = dayInfo,
            onDismiss = { viewModel.onEvent(HeatmapEvent.DismissDayDetail) },
            onItemClick = onItemClick,
        )
    }
}

@Composable
private fun YearSelector(
    year: Int,
    onYearChange: (Int) -> Unit,
) {
    val prevYearFocusState = rememberTvFocusState()
    val nextYearFocusState = rememberTvFocusState()
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
        modifier = Modifier.fillMaxWidth(),
    ) {
        IconButton(
            onClick = { onYearChange(year - 1) },
            modifier = Modifier.then(prevYearFocusState.focusModifier).tvFocusIndicator(prevYearFocusState, CircleShape),
        ) {
            Icon(Tabler.Outline.ChevronLeft, contentDescription = stringResource(Res.string.insights_cd_previous_year))
        }
        Text(
            text = year.toString(),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 16.dp),
        )
        val currentYear = LocalDate.now().year
        IconButton(
            onClick = { onYearChange(minOf(year + 1, currentYear)) },
            enabled = year < currentYear,
            modifier = Modifier.then(nextYearFocusState.focusModifier).tvFocusIndicator(nextYearFocusState, CircleShape),
        ) {
            Icon(Tabler.Outline.ChevronRight, contentDescription = stringResource(Res.string.insights_cd_next_year))
        }
    }
}

@Composable
private fun StreakStats(
    streakInfo: com.raulshma.jellyplay.core.data.repository.StreakInfo,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = ShapeCache.smooth12,
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f),
        border = LocalThemeAppearance.current.bundleBorder(
            androidx.compose.foundation.BorderStroke(
                1.dp,
                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
            ),
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 16.dp, horizontal = 8.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            StatItem(stringResource(Res.string.insights_stat_current_streak), stringResource(Res.string.insights_days_format, streakInfo.currentStreak))
            VerticalDivider(
                modifier = Modifier.height(24.dp),
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
            )
            StatItem(stringResource(Res.string.insights_stat_longest_streak), stringResource(Res.string.insights_days_format, streakInfo.longestStreak))
            VerticalDivider(
                modifier = Modifier.height(24.dp),
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
            )
            StatItem(stringResource(Res.string.insights_stat_active_days), streakInfo.totalActiveDays.toString())
        }
    }
}

@Composable
private fun StatItem(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = value,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary,
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun FilterChips(
    currentFilter: HeatmapFilter,
    onFilterChange: (HeatmapFilter) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.Center,
    ) {
        HeatmapFilter.entries.forEach { filter ->
            FilterChip(
                selected = currentFilter == filter,
                onClick = { onFilterChange(filter) },
                label = { Text(filter.label) },
                modifier = Modifier.padding(horizontal = 4.dp),
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = LocalThemeAppearance.current.chipContainerColor(
                        selected = currentFilter == filter,
                        legacyUnselected = MaterialTheme.colorScheme.surfaceContainerLow,
                        legacySelected = MaterialTheme.colorScheme.primaryContainer,
                    ),
                    selectedLabelColor = LocalThemeAppearance.current.chipContentColor(
                        selected = currentFilter == filter,
                        legacySelectedContent = MaterialTheme.colorScheme.onPrimaryContainer,
                    ),
                ),
            )
        }
    }
}

@Composable
private fun HeatmapGrid(
    year: Int,
    dailyActivities: List<DailyWatchActivity>,
    minActivityDate: LocalDate?,
    onDayClick: (LocalDate?) -> Unit,
    captureLayer: GraphicsLayer? = null,
) {
    val (grid, numWeeks) = remember(year, dailyActivities, minActivityDate) {
        HeatmapGridModel.calculateGrid(year, dailyActivities, minActivityDate, LocalDate.now())
    }
    val activeDays = remember(grid) { grid.count { it != null && it.level > 0 } }
    val heatmapSummary = pluralStringResource(Res.plurals.insights_heatmap_summary, activeDays, year, activeDays)

    val cellSize = 11.dp
    val cellGap = 2.dp
    val labelWidth = 28.dp
    val monthLabelHeight = 18.dp
    val cornerRadius = 2.dp

    val cellSizePx = with(LocalDensity.current) { cellSize.toPx() }
    val cellGapPx = with(LocalDensity.current) { cellGap.toPx() }
    val cornerRadiusPx = with(LocalDensity.current) { cornerRadius.toPx() }
    val monthLabelHeightPx = with(LocalDensity.current) { monthLabelHeight.toPx() }

    val isDark = !isLightColor(MaterialTheme.colorScheme.background)
    val levelColors = remember(isDark) {
        if (isDark) {
            com.raulshma.jellyplay.core.designsystem.theme.HeatmapPalette.dark
        } else {
            com.raulshma.jellyplay.core.designsystem.theme.HeatmapPalette.light
        }
    }

    val gridStartDate = remember(year, minActivityDate) {
        HeatmapGridModel.gridStartDate(year, minActivityDate)
    }

    val monthPositions = remember(year, gridStartDate) {
        HeatmapGridModel.monthLabels(year, gridStartDate, LocalDate.now())
    }

    val sun = stringResource(Res.string.insights_day_sun)
    val tue = stringResource(Res.string.insights_day_tue)
    val thu = stringResource(Res.string.insights_day_thu)
    val sat = stringResource(Res.string.insights_day_sat)
    val dayLabels = remember(sun, tue, thu, sat) {
        listOf(sun, "", tue, "", thu, "", sat)
    }

    val gridWidthDp = with(LocalDensity.current) { (numWeeks * (cellSizePx + cellGapPx)).toDp() }

    val isTv = LocalTvMode.current

    // TV D-pad cursor over the grid as a flat cell index (week * 7 + day), matching the canvas
    // layout. Populated cells form one contiguous run (every day from the grid start up to today
    // or year end), so clamping movement to that range clamps at the data edges without wrapping.
    val minCellIndex = remember(grid) { grid.indexOfFirst { it != null } }
    val maxCellIndex = remember(grid) { grid.indexOfLast { it != null } }
    var focusedCellIndex by remember(grid) { mutableIntStateOf(HeatmapGridModel.initialFocusedCellIndex(grid, LocalDate.now())) }
    var heatmapHasFocus by remember { mutableStateOf(false) }
    var viewportWidthPx by remember { mutableFloatStateOf(0f) }

    fun moveFocusedCell(delta: Int): Boolean {
        val next = HeatmapGridModel.clampFocus(focusedCellIndex, delta, minCellIndex, maxCellIndex)
            ?: return false
        focusedCellIndex = next
        return true
    }

    val focusRingColor = MaterialTheme.colorScheme.primary
    val focusRingWidthPx = with(LocalDensity.current) { TvFocusDefaults.BorderWidth.toPx() }

    // Share capture: when a layer is provided (Android share path), every
    // draw pass re-records this subtree into it so the share seam can snapshot
    // the grid — labels, cells, legend — instead of the whole window. Recording
    // passes the content through the layer; on-screen output is unchanged.
    val captureModifier = if (captureLayer != null) {
        Modifier.drawWithContent {
            captureLayer.record { this@drawWithContent.drawContent() }
            drawLayer(captureLayer)
        }
    } else {
        Modifier
    }

    // Wrapper needed for the capture: the recorded layer holds exactly the
    // nodes drawn under one modifier, so grid + legend move under a Column.
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .then(captureModifier),
    ) {
    Box(modifier = Modifier
        .fillMaxWidth()) {
        DayLabels(
            dayLabels = dayLabels,
            cellSizePx = cellSizePx,
            cellGapPx = cellGapPx,
            monthLabelHeightPx = monthLabelHeightPx,
        )

        val scrollState = rememberScrollState()
        LaunchedEffect(numWeeks, year) {
            scrollState.scrollTo(scrollState.maxValue)
        }

        // Keep the focused week inside the viewport while the grid holds focus (TV D-pad).
        LaunchedEffect(focusedCellIndex, heatmapHasFocus, viewportWidthPx) {
            if (!heatmapHasFocus || focusedCellIndex < 0) return@LaunchedEffect
            if (viewportWidthPx <= 0f) return@LaunchedEffect
            val target = HeatmapGridModel.scrollTargetForFocus(
                focusedIndex = focusedCellIndex,
                cellStridePx = cellSizePx + cellGapPx,
                cellSizePx = cellSizePx,
                scrollValuePx = scrollState.value,
                viewportWidthPx = viewportWidthPx,
            ) ?: return@LaunchedEffect
            scrollState.animateScrollTo(target.roundToInt().coerceIn(0, scrollState.maxValue))
        }

        Column(
            modifier = Modifier
                .padding(start = labelWidth)
                .horizontalScroll(scrollState)
                .then(
                    if (isTv) {
                        Modifier.onSizeChanged { viewportWidthPx = it.width.toFloat() }
                    } else {
                        Modifier
                    },
                ),
        ) {
            Box(
                modifier = Modifier
                    .width(gridWidthDp)
                    .height(monthLabelHeight),
            ) {
                monthPositions.forEach { (weekIndex, monthLabel) ->
                    val xOffset = with(LocalDensity.current) { (weekIndex * (cellSizePx + cellGapPx)).toDp() }
                    Text(
                        text = monthLabel,
                        modifier = Modifier.offset(x = xOffset),
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Spacer(Modifier.height(2.dp))

            Canvas(
                modifier = Modifier
                    .width(gridWidthDp)
                    .height(
                        with(LocalDensity.current) {
                            ((cellSizePx + cellGapPx) * 7 + 4f).toDp()
                        }
                    )
                    .semantics { contentDescription = heatmapSummary }
                    .pointerInput(numWeeks) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            // Pointer→day resolution is HeatmapGridModel's
                            // (the verbatim former inline math): out-of-grid
                            // taps are dropped without dispatching; in-grid
                            // taps on unpopulated cells dispatch a null day.
                            if (HeatmapGridModel.isInsideGrid(
                                    x = down.position.x,
                                    y = down.position.y,
                                    cellStridePx = cellSizePx + cellGapPx,
                                    numWeeks = numWeeks,
                                )
                            ) {
                                onDayClick(
                                    HeatmapGridModel.dayAt(
                                        x = down.position.x,
                                        y = down.position.y,
                                        cellStridePx = cellSizePx + cellGapPx,
                                        numWeeks = numWeeks,
                                        grid = grid,
                                    ),
                                )
                            }
                        }
                    }
                    .then(
                        if (isTv) {
                            Modifier
                                .onFocusChanged { heatmapHasFocus = it.isFocused }
                                .focusable()
                                .onDpadKey(
                                    // Direction keys that hit the data edge are left unconsumed so
                                    // focus traversal can move focus out of the grid; the cursor
                                    // itself never wraps.
                                    onLeft = { moveFocusedCell(-1) },
                                    onRight = { moveFocusedCell(1) },
                                    onUp = { moveFocusedCell(-7) },
                                    onDown = { moveFocusedCell(7) },
                                    onSelect = {
                                        val cell = grid.getOrNull(focusedCellIndex)
                                        if (cell != null) {
                                            onDayClick(cell.date)
                                            true
                                        } else {
                                            false
                                        }
                                    },
                                )
                        } else {
                            Modifier
                        },
                    ),
            ) {
                for (week in 0 until numWeeks) {
                    for (day in 0 until 7) {
                        val pos = week * 7 + day
                        val cell = grid.getOrNull(pos)
                        val level = cell?.level ?: 0
                        val color = levelColors[level]

                        val x = week * (cellSizePx + cellGapPx)
                        val y = day * (cellSizePx + cellGapPx)

                        drawRoundRect(
                            color = color,
                            topLeft = Offset(x, y),
                            size = Size(cellSizePx, cellSizePx),
                            cornerRadius = CornerRadius(cornerRadiusPx),
                        )
                    }
                }

                if (isTv && heatmapHasFocus && grid.getOrNull(focusedCellIndex) != null) {
                    val x = (focusedCellIndex / 7) * (cellSizePx + cellGapPx)
                    val y = (focusedCellIndex % 7) * (cellSizePx + cellGapPx)
                    val halfRing = focusRingWidthPx / 2f
                    drawRoundRect(
                        color = focusRingColor,
                        topLeft = Offset(x - halfRing, y - halfRing),
                        size = Size(cellSizePx + focusRingWidthPx, cellSizePx + focusRingWidthPx),
                        cornerRadius = CornerRadius(cornerRadiusPx + halfRing),
                        style = Stroke(width = focusRingWidthPx),
                    )
                }
            }
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp),
        horizontalArrangement = Arrangement.End,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            stringResource(Res.string.insights_legend_less),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.width(4.dp))
        levelColors.forEach { color ->
            Box(
                modifier = Modifier
                    .size(cellSize)
                    .clip(RoundedCornerShape(cornerRadius))
                    .background(color)
            )
            Spacer(Modifier.width(2.dp))
        }
        Text(
            stringResource(Res.string.insights_legend_more),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    } // capture wrapper Column
}

@Composable
private fun DayLabels(
    dayLabels: List<String>,
    cellSizePx: Float,
    cellGapPx: Float,
    monthLabelHeightPx: Float,
) {
    Column(modifier = Modifier.width(28.dp)) {
        Spacer(
            Modifier.height(
                with(LocalDensity.current) { monthLabelHeightPx.toDp() }
            )
        )
        dayLabels.forEach { label ->
            if (label.isNotEmpty()) {
                Box(
                    modifier = Modifier.height(
                        with(LocalDensity.current) { (cellSizePx + cellGapPx).toDp() }
                    ),
                    contentAlignment = Alignment.CenterEnd,
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                Spacer(
                    Modifier.height(
                        with(LocalDensity.current) { (cellSizePx + cellGapPx).toDp() }
                    )
                )
            }
        }
    }
}

/**
 * The per-day aggregates [rememberedDayItemAggregates] produces: the max
 * watched duration per item id plus the first-wins display-name map.
 */
private data class DayItemAggregates(
    val maxDurationByItem: Map<String, Long>,
    val nameByItem: Map<String, String>,
)

/**
 * Aggregates once per [dayInfo]: max watched duration per item plus a
 * first-wins name map (same winner as the previous sessions.first lookup),
 * so the row loop is O(unique items) instead of re-scanning all sessions per
 * unique item on every recomposition. Shared by the touch and TV variants
 * of [DayDetailSheet].
 */
@Composable
private fun rememberedDayItemAggregates(dayInfo: SelectedDayInfo): DayItemAggregates =
    remember(dayInfo) {
        val maxDurations = dayInfo.sessions
            .groupBy { it.itemId }
            .mapValues { (_, sessions) -> sessions.maxOf { it.duration } }
        val names = HashMap<String, String>(maxDurations.size)
        dayInfo.sessions.forEach { names.getOrPut(it.itemId) { it.name } }
        DayItemAggregates(maxDurations, names)
    }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DayDetailSheet(
    dayInfo: SelectedDayInfo,
    onDismiss: () -> Unit,
    onItemClick: (String) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    val isTv = com.raulshma.jellyplay.core.ui.tv.LocalTvMode.current
    if (isTv) {
        com.raulshma.jellyplay.core.ui.components.TvSafeSheet(
            onDismissRequest = onDismiss,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 32.dp),
            ) {
                Text(
                    text = dayInfo.dateLabel,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )

                Spacer(Modifier.height(4.dp))

                val totalMinutes = dayInfo.sessions.sumOf {
                    kotlin.math.max(0L, it.duration / 60_000_000_000L)
                }
                val hours = totalMinutes / 60
                val mins = totalMinutes % 60
                val durationText = when {
                    hours > 0 -> stringResource(Res.string.insights_duration_hm, hours, mins)
                    mins > 0 -> stringResource(Res.string.insights_duration_m, mins)
                    dayInfo.sessions.isNotEmpty() -> stringResource(Res.string.insights_duration_under_minute)
                    else -> stringResource(Res.string.insights_no_activity)
                }
                Text(
                    text = pluralStringResource(Res.plurals.insights_sessions_watched, dayInfo.sessions.size, dayInfo.sessions.size, durationText),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                Spacer(Modifier.height(12.dp))

                val (maxDurationByItem, nameByItem) = rememberedDayItemAggregates(dayInfo)

                maxDurationByItem.forEach { (itemId, durationTicks) ->
                    val resolved = dayInfo.resolvedItems[itemId]
                    val name = resolved?.name ?: nameByItem.getValue(itemId)
                    val imageUrl = resolved?.imageUrl
                    val posMinutes = durationTicks / 60_000_000_000L

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusIndicator(ShapeCache.smooth8)
                            .clip(ShapeCache.smooth8)
                            .clickable { onItemClick(itemId) }
                            .padding(vertical = 6.dp),
                    ) {
                        if (imageUrl != null) {
                            MediaImage(
                                url = imageUrl,
                                contentDescription = name,
                                contentScale = ContentScale.Crop,
                                size = CoilSize(128, 128),
                                placeholderIcon = Tabler.Outline.Photo,
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(ShapeCache.smooth4),
                            )
                            Spacer(Modifier.width(12.dp))
                        } else {
                            Surface(
                                modifier = Modifier.size(40.dp),
                                shape = ShapeCache.smooth4,
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        Tabler.Outline.PlayerPlay,
                                        contentDescription = null,
                                        modifier = Modifier.size(20.dp),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            Spacer(Modifier.width(12.dp))
                        }

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = name,
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = if (posMinutes > 0) stringResource(Res.string.insights_minutes_watched, posMinutes) else stringResource(Res.string.insights_played),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    HorizontalDivider(
                        modifier = Modifier.padding(vertical = 2.dp),
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                    )
                }
            }
        }
    } else {
        ModalBottomSheet(
            onDismissRequest = onDismiss,
            sheetState = sheetState,
            shape = LocalThemeAppearance.current.topSheetShape(ShapeCache.smoothTop28),
            containerColor = MaterialTheme.colorScheme.surface,
            dragHandle = { SheetDragHandle() },
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 32.dp),
            ) {
                Text(
                    text = dayInfo.dateLabel,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )

                Spacer(Modifier.height(4.dp))

                val totalMinutes = dayInfo.sessions.sumOf {
                    kotlin.math.max(0L, it.duration / 60_000_000_000L)
                }
                val hours = totalMinutes / 60
                val mins = totalMinutes % 60
                val durationText = when {
                    hours > 0 -> stringResource(Res.string.insights_duration_hm, hours, mins)
                    mins > 0 -> stringResource(Res.string.insights_duration_m, mins)
                    dayInfo.sessions.isNotEmpty() -> stringResource(Res.string.insights_duration_under_minute)
                    else -> stringResource(Res.string.insights_no_activity)
                }
                Text(
                    text = pluralStringResource(Res.plurals.insights_sessions_watched, dayInfo.sessions.size, dayInfo.sessions.size, durationText),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                Spacer(Modifier.height(12.dp))

                val (maxDurationByItem, nameByItem) = rememberedDayItemAggregates(dayInfo)

                maxDurationByItem.forEach { (itemId, durationTicks) ->
                    val resolved = dayInfo.resolvedItems[itemId]
                    val name = resolved?.name ?: nameByItem.getValue(itemId)
                    val imageUrl = resolved?.imageUrl
                    val posMinutes = durationTicks / 60_000_000_000L

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusIndicator(ShapeCache.smooth8)
                            .clip(ShapeCache.smooth8)
                            .clickable { onItemClick(itemId) }
                            .padding(vertical = 6.dp),
                    ) {
                        if (imageUrl != null) {
                            MediaImage(
                                url = imageUrl,
                                contentDescription = name,
                                contentScale = ContentScale.Crop,
                                size = CoilSize(128, 128),
                                placeholderIcon = Tabler.Outline.Photo,
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(ShapeCache.smooth4),
                            )
                            Spacer(Modifier.width(12.dp))
                        } else {
                            Surface(
                                modifier = Modifier.size(40.dp),
                                shape = ShapeCache.smooth4,
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        Tabler.Outline.PlayerPlay,
                                        contentDescription = null,
                                        modifier = Modifier.size(20.dp),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            Spacer(Modifier.width(12.dp))
                        }

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = name,
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = if (posMinutes > 0) stringResource(Res.string.insights_minutes_watched, posMinutes) else stringResource(Res.string.insights_played),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    HorizontalDivider(
                        modifier = Modifier.padding(vertical = 2.dp),
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                    )
                }
            }
        }
    }
}

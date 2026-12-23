package com.raulshma.jellyplay.feature.insights.reading

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.composables.icons.tabler.Tabler
import com.composables.icons.tabler.outline.Books
import com.raulshma.jellyplay.core.data.repository.DailyWatchActivity
import com.raulshma.jellyplay.core.designsystem.theme.HeatmapPalette
import com.raulshma.jellyplay.core.designsystem.theme.ShapeCache
import com.raulshma.jellyplay.core.designsystem.theme.isLightColor
import com.raulshma.jellyplay.core.designsystem.theme.settingsGroupCardColors
import com.raulshma.jellyplay.core.model.ReadingDayBucket
import com.raulshma.jellyplay.core.model.ReadingSourceKind
import com.raulshma.jellyplay.core.model.ReadingStatsSummary
import com.raulshma.jellyplay.core.ui.components.JellyPlayScreenScaffold
import com.raulshma.jellyplay.core.ui.components.ScreenEmptyState
import com.raulshma.jellyplay.core.ui.components.ScreenLoadingState
import com.raulshma.jellyplay.core.ui.tv.LocalTvMode
import com.raulshma.jellyplay.core.ui.tv.tvFocusRestorer
import com.raulshma.jellyplay.feature.insights.heatmap.HeatmapGridModel
import com.raulshma.jellyplay.feature.insights.generated.resources.Res
import com.raulshma.jellyplay.feature.insights.generated.resources.insights_activity_grid
import com.raulshma.jellyplay.feature.insights.generated.resources.insights_day_sat
import com.raulshma.jellyplay.feature.insights.generated.resources.insights_day_sun
import com.raulshma.jellyplay.feature.insights.generated.resources.insights_day_thu
import com.raulshma.jellyplay.feature.insights.generated.resources.insights_day_tue
import com.raulshma.jellyplay.feature.insights.generated.resources.insights_days_format
import com.raulshma.jellyplay.feature.insights.generated.resources.insights_duration_hm
import com.raulshma.jellyplay.feature.insights.generated.resources.insights_duration_m
import com.raulshma.jellyplay.feature.insights.generated.resources.insights_duration_under_minute
import com.raulshma.jellyplay.feature.insights.generated.resources.insights_legend_less
import com.raulshma.jellyplay.feature.insights.generated.resources.insights_legend_more
import com.raulshma.jellyplay.feature.insights.generated.resources.insights_loading
import com.raulshma.jellyplay.feature.insights.generated.resources.insights_reading_chapters_completed
import com.raulshma.jellyplay.feature.insights.generated.resources.insights_reading_chapters_short
import com.raulshma.jellyplay.feature.insights.generated.resources.insights_reading_format_breakdown
import com.raulshma.jellyplay.feature.insights.generated.resources.insights_reading_pages_turned
import com.raulshma.jellyplay.feature.insights.generated.resources.insights_reading_source_local
import com.raulshma.jellyplay.feature.insights.generated.resources.insights_reading_stats_all_time
import com.raulshma.jellyplay.feature.insights.generated.resources.insights_reading_stats_empty
import com.raulshma.jellyplay.feature.insights.generated.resources.insights_reading_stats_empty_title
import com.raulshma.jellyplay.feature.insights.generated.resources.insights_reading_stats_month
import com.raulshma.jellyplay.feature.insights.generated.resources.insights_reading_stats_title
import com.raulshma.jellyplay.feature.insights.generated.resources.insights_reading_stats_today
import com.raulshma.jellyplay.feature.insights.generated.resources.insights_reading_stats_week
import com.raulshma.jellyplay.feature.insights.generated.resources.insights_reading_top_series
import com.raulshma.jellyplay.feature.insights.generated.resources.insights_stat_current_streak
import com.raulshma.jellyplay.feature.insights.generated.resources.insights_stat_longest_streak
import java.time.LocalDate
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

@Composable
fun ReadingStatsScreen(
    onBack: () -> Unit,
    viewModel: ReadingStatsViewModel = koinViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    JellyPlayScreenScaffold(
        title = stringResource(Res.string.insights_reading_stats_title),
        onBack = onBack,
    ) { innerPadding ->
        when {
            !state.isLoaded -> ScreenLoadingState(
                message = stringResource(Res.string.insights_loading),
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            )
            state.summary.isEmpty -> ScreenEmptyState(
                icon = Tabler.Outline.Books,
                title = stringResource(Res.string.insights_reading_stats_empty_title),
                description = stringResource(Res.string.insights_reading_stats_empty),
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(horizontal = 32.dp),
            )
            else -> ReadingStatsContent(
                summary = state.summary,
                todayDayKey = state.todayDayKey,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .tvFocusRestorer()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 12.dp),
            )
        }
    }
}

@Composable
private fun ReadingStatsContent(
    summary: ReadingStatsSummary,
    todayDayKey: Int,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        ReadingKpiStrip(summary = summary)
        ReadingStreakRow(summary = summary)
        ReadingActivityCard(summary = summary, todayDayKey = todayDayKey)
        if (summary.byFormat.isNotEmpty()) {
            ReadingFormatCard(summary = summary)
        }
        if (summary.topSeries.isNotEmpty()) {
            ReadingTopSeriesCard(summary = summary)
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun ReadingKpiStrip(summary: ReadingStatsSummary) {
    val today = readingDurationText(summary.todayDurationMs)
    val week = readingDurationText(summary.weekDurationMs)
    val month = readingDurationText(summary.monthDurationMs)
    val allTime = readingDurationText(summary.totalDurationMs)
    ReadingStatPanel {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 16.dp, horizontal = 8.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.Top,
        ) {
            ReadingStatItem(
                label = stringResource(Res.string.insights_reading_stats_today),
                value = today,
                modifier = Modifier.weight(1f),
            )
            ReadingStatItem(
                label = stringResource(Res.string.insights_reading_stats_week),
                value = week,
                modifier = Modifier.weight(1f),
            )
            ReadingStatItem(
                label = stringResource(Res.string.insights_reading_stats_month),
                value = month,
                modifier = Modifier.weight(1f),
            )
            ReadingStatItem(
                label = stringResource(Res.string.insights_reading_stats_all_time),
                value = allTime,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun ReadingStreakRow(summary: ReadingStatsSummary) {
    ReadingStatPanel {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 12.dp, horizontal = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                ReadingStatItem(
                    label = stringResource(Res.string.insights_stat_current_streak),
                    value = stringResource(Res.string.insights_days_format, summary.currentStreakDays),
                    modifier = Modifier.weight(1f),
                )
                ReadingStatItem(
                    label = stringResource(Res.string.insights_stat_longest_streak),
                    value = stringResource(Res.string.insights_days_format, summary.longestStreakDays),
                    modifier = Modifier.weight(1f),
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                ReadingStatItem(
                    label = stringResource(Res.string.insights_reading_pages_turned),
                    value = summary.totalPagesTurned.toString(),
                    modifier = Modifier.weight(1f),
                )
                ReadingStatItem(
                    label = stringResource(Res.string.insights_reading_chapters_completed),
                    value = summary.totalChaptersCompleted.toString(),
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun ReadingStatPanel(content: @Composable ColumnScope.() -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = ShapeCache.smooth12,
        colors = settingsGroupCardColors(),
        content = content,
    )
}

@Composable
private fun ReadingStatItem(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.padding(horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = value,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun ReadingActivityCard(summary: ReadingStatsSummary, todayDayKey: Int) {
    val today = remember(todayDayKey) {
        if (todayDayKey in 10000101..99991231) {
            LocalDate.of(todayDayKey / 10_000, (todayDayKey / 100) % 100, todayDayKey % 100)
        } else {
            LocalDate.now()
        }
    }
    val year = today.year
    val dailyActivities = remember(summary.dailyBuckets) {
        summary.dailyBuckets.map { bucket ->
            DailyWatchActivity(date = dayKeyToIsoDate(bucket.localDayKey), value = bucket.activeDurationMs)
        }
    }
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = ShapeCache.smooth12,
        colors = settingsGroupCardColors(),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = stringResource(Res.string.insights_activity_grid),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(12.dp))
            ReadingHeatmapGrid(year = year, today = today, dailyActivities = dailyActivities, dailyBuckets = summary.dailyBuckets)
        }
    }
}

@Composable
private fun ReadingHeatmapGrid(
    year: Int,
    today: LocalDate,
    dailyActivities: List<DailyWatchActivity>,
    dailyBuckets: List<ReadingDayBucket>,
) {
    val minActivityDate = remember(dailyBuckets, year) {
        dailyBuckets
            .firstOrNull { bucket -> bucket.localDayKey / 10_000 == year }
            ?.let { bucket -> LocalDate.parse(dayKeyToIsoDate(bucket.localDayKey)) }
    }
    val (grid, numWeeks) = remember(year, dailyActivities, minActivityDate, today) {
        HeatmapGridModel.calculateGrid(year, dailyActivities, minActivityDate, today)
    }
    val isDark = !isLightColor(MaterialTheme.colorScheme.background)
    val levelColors = remember(isDark) {
        if (isDark) HeatmapPalette.dark else HeatmapPalette.light
    }

    val cellSize = 11.dp
    val cellGap = 2.dp
    val stride = cellSize + cellGap
    val cellSizePx = with(LocalDensity.current) { cellSize.toPx() }
    val stridePx = with(LocalDensity.current) { stride.toPx() }
    val cornerPx = with(LocalDensity.current) { 2.dp.toPx() }
    val gridWidth = with(LocalDensity.current) { (numWeeks * stridePx).toDp() }

    val sun = stringResource(Res.string.insights_day_sun)
    val tue = stringResource(Res.string.insights_day_tue)
    val thu = stringResource(Res.string.insights_day_thu)
    val sat = stringResource(Res.string.insights_day_sat)
    val dayLabels = remember(sun, tue, thu, sat) { listOf(sun, "", tue, "", thu, "", sat) }

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.width(28.dp)) {
                dayLabels.forEach { label ->
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(stride),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        if (label.isNotEmpty()) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
            val scrollState = rememberScrollState()
            LaunchedEffect(numWeeks, year) {
                scrollState.scrollTo(scrollState.maxValue)
            }
            Box(
                modifier = Modifier
                    .horizontalScroll(scrollState)
                    .padding(start = 4.dp),
            ) {
                Canvas(
                    modifier = Modifier
                        .width(gridWidth)
                        .height(stride * 7),
                ) {
                    for (week in 0 until numWeeks) {
                        for (day in 0 until 7) {
                            val cell = grid.getOrNull(week * 7 + day)
                            val level = cell?.level ?: 0
                            drawRoundRect(
                                color = levelColors[level.coerceIn(0, levelColors.lastIndex)],
                                topLeft = Offset(week * stridePx, day * stridePx),
                                size = Size(cellSizePx, cellSizePx),
                                cornerRadius = CornerRadius(cornerPx),
                            )
                        }
                    }
                }
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(Res.string.insights_legend_less),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.width(6.dp))
            levelColors.forEach { color ->
                Box(
                    modifier = Modifier
                        .size(cellSize)
                        .clip(ShapeCache.smooth4)
                        .background(color),
                )
                Spacer(Modifier.width(3.dp))
            }
            Spacer(Modifier.width(2.dp))
            Text(
                text = stringResource(Res.string.insights_legend_more),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun ReadingFormatCard(summary: ReadingStatsSummary) {
    val maxDuration = summary.byFormat.maxOfOrNull { it.activeDurationMs }?.coerceAtLeast(1L) ?: 1L
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = ShapeCache.smooth12,
        colors = settingsGroupCardColors(),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = stringResource(Res.string.insights_reading_format_breakdown),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            summary.byFormat.forEach { stat ->
                val fraction = (stat.activeDurationMs.toFloat() / maxDuration.toFloat()).coerceIn(0f, 1f)
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stat.format,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Spacer(Modifier.weight(1f))
                        Text(
                            text = readingDurationText(stat.activeDurationMs),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                            .clip(ShapeCache.smooth4)
                            .background(MaterialTheme.colorScheme.surfaceVariant),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(fraction)
                                .height(8.dp)
                                .clip(ShapeCache.smooth4)
                                .background(MaterialTheme.colorScheme.primary),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ReadingTopSeriesCard(summary: ReadingStatsSummary) {
    val isTv = LocalTvMode.current
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = ShapeCache.smooth12,
        colors = settingsGroupCardColors(),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(if (isTv) 16.dp else 12.dp),
        ) {
            Text(
                text = stringResource(Res.string.insights_reading_top_series),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            summary.topSeries.forEach { item ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = item.titleSnapshot.ifBlank { item.seriesKey },
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = readingDurationText(item.activeDurationMs) + " · " +
                                stringResource(Res.string.insights_reading_chapters_short, item.chaptersCompleted),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Surface(
                        shape = ShapeCache.smooth8,
                        color = if (item.sourceKind == ReadingSourceKind.LOCAL) {
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant
                        },
                    ) {
                        Text(
                            text = if (item.sourceKind == ReadingSourceKind.LOCAL) {
                                stringResource(Res.string.insights_reading_source_local)
                            } else {
                                "Jellyfin"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun readingDurationText(durationMs: Long): String {
    val safeMs = durationMs.coerceAtLeast(0L)
    val totalMinutes = safeMs / 60_000L
    val hours = totalMinutes / 60L
    val mins = totalMinutes % 60L
    return when {
        hours > 0L -> stringResource(Res.string.insights_duration_hm, hours.toInt(), mins.toInt())
        totalMinutes > 0L -> stringResource(Res.string.insights_duration_m, totalMinutes.toInt())
        safeMs > 0L -> stringResource(Res.string.insights_duration_under_minute)
        else -> stringResource(Res.string.insights_duration_m, 0)
    }
}

private fun dayKeyToIsoDate(dayKey: Int): String {
    val year = dayKey / 10_000
    val month = ((dayKey / 100) % 100).toString().padStart(2, '0')
    val day = (dayKey % 100).toString().padStart(2, '0')
    return "$year-$month-$day"
}

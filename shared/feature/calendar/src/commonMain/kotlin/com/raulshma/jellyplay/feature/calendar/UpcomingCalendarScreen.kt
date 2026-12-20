package com.raulshma.jellyplay.feature.calendar

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.composables.icons.tabler.Tabler
import com.composables.icons.tabler.outline.AdjustmentsHorizontal
import com.composables.icons.tabler.outline.Calendar
import com.composables.icons.tabler.outline.Check
import com.composables.icons.tabler.outline.ChevronLeft
import com.composables.icons.tabler.outline.ChevronRight
import com.composables.icons.tabler.outline.LayoutGrid
import com.composables.icons.tabler.outline.LayoutList
import com.composables.icons.tabler.outline.Photo
import com.composables.icons.tabler.outline.Refresh
import com.composables.icons.tabler.outline.X
import com.raulshma.jellyplay.core.designsystem.theme.AnimationTokens
import com.raulshma.jellyplay.core.designsystem.theme.LocalThemeAppearance
import com.raulshma.jellyplay.core.designsystem.theme.ShapeCache
import com.raulshma.jellyplay.core.designsystem.theme.StatusColors
import com.raulshma.jellyplay.core.designsystem.theme.bundleBorder
import com.raulshma.jellyplay.core.designsystem.theme.houseFilterChipColors
import com.raulshma.jellyplay.core.designsystem.theme.settingsGroupContainerColor
import com.raulshma.jellyplay.core.model.CalendarFirstDayOfWeek
import com.raulshma.jellyplay.core.model.CalendarPresentationMode
import com.raulshma.jellyplay.core.model.CalendarViewMode
import com.raulshma.jellyplay.core.model.arr.ArrCalendarItem
import com.raulshma.jellyplay.core.model.arr.ArrMediaType
import com.raulshma.jellyplay.core.ui.adaptive.LocalAdaptiveInfo
import com.raulshma.jellyplay.core.ui.adaptive.WindowSizeClass
import com.raulshma.jellyplay.core.ui.animation.FadeThroughAnimatedContent
import com.raulshma.jellyplay.core.ui.animation.lazyHorizontalFadingEdges
import com.raulshma.jellyplay.core.ui.components.DelayedLoadingScreen
import com.raulshma.jellyplay.core.ui.components.ErrorScreen
import com.raulshma.jellyplay.core.ui.components.FeatureDisabledState
import com.raulshma.jellyplay.core.ui.components.JellyPlayScreenScaffold
import com.raulshma.jellyplay.core.ui.components.PullToRefreshBox
import com.raulshma.jellyplay.core.ui.components.ScreenEmptyState
import com.raulshma.jellyplay.core.ui.components.TopBarStyle
import com.raulshma.jellyplay.core.ui.generated.resources.Res as CoreUiRes
import com.raulshma.jellyplay.core.ui.generated.resources.core_cancel
import com.raulshma.jellyplay.core.ui.generated.resources.core_ok
import com.raulshma.jellyplay.core.ui.message.LocalUserMessageBus
import com.raulshma.jellyplay.core.ui.tv.LocalTvMode
import com.raulshma.jellyplay.core.ui.tv.TvGrabInitialFocus
import com.raulshma.jellyplay.core.ui.tv.rememberTvFocusState
import com.raulshma.jellyplay.core.ui.tv.tvFocusGroupRestorer
import com.raulshma.jellyplay.core.ui.tv.tvFocusIndicator
import com.raulshma.jellyplay.feature.calendar.generated.resources.Res
import com.raulshma.jellyplay.feature.calendar.generated.resources.calendar_agenda_range_label
import com.raulshma.jellyplay.feature.calendar.generated.resources.calendar_day_selected_empty
import com.raulshma.jellyplay.feature.calendar.generated.resources.calendar_empty_desc
import com.raulshma.jellyplay.feature.calendar.generated.resources.calendar_empty_title
import com.raulshma.jellyplay.feature.calendar.generated.resources.calendar_filter_all
import com.raulshma.jellyplay.feature.calendar.generated.resources.calendar_filter_clear
import com.raulshma.jellyplay.feature.calendar.generated.resources.calendar_filter_downloaded
import com.raulshma.jellyplay.feature.calendar.generated.resources.calendar_filter_in_library
import com.raulshma.jellyplay.feature.calendar.generated.resources.calendar_filter_missing
import com.raulshma.jellyplay.feature.calendar.generated.resources.calendar_filter_mode_and
import com.raulshma.jellyplay.feature.calendar.generated.resources.calendar_filter_mode_or
import com.raulshma.jellyplay.feature.calendar.generated.resources.calendar_filter_monitored
import com.raulshma.jellyplay.feature.calendar.generated.resources.calendar_filter_movies
import com.raulshma.jellyplay.feature.calendar.generated.resources.calendar_filter_requested
import com.raulshma.jellyplay.feature.calendar.generated.resources.calendar_filter_series
import com.raulshma.jellyplay.feature.calendar.generated.resources.calendar_filter_unmonitored
import com.raulshma.jellyplay.feature.calendar.generated.resources.calendar_filter_watched
import com.raulshma.jellyplay.feature.calendar.generated.resources.calendar_filter_watchlist
import com.raulshma.jellyplay.feature.calendar.generated.resources.calendar_first_day_label
import com.raulshma.jellyplay.feature.calendar.generated.resources.calendar_first_day_monday
import com.raulshma.jellyplay.feature.calendar.generated.resources.calendar_first_day_saturday
import com.raulshma.jellyplay.feature.calendar.generated.resources.calendar_first_day_sunday
import com.raulshma.jellyplay.feature.calendar.generated.resources.calendar_go_today
import com.raulshma.jellyplay.feature.calendar.generated.resources.calendar_include_unmonitored
import com.raulshma.jellyplay.feature.calendar.generated.resources.calendar_mode_backdrop
import com.raulshma.jellyplay.feature.calendar.generated.resources.calendar_mode_cards
import com.raulshma.jellyplay.feature.calendar.generated.resources.calendar_mode_list
import com.raulshma.jellyplay.feature.calendar.generated.resources.calendar_next_month_cd
import com.raulshma.jellyplay.feature.calendar.generated.resources.calendar_no_detail
import com.raulshma.jellyplay.feature.calendar.generated.resources.calendar_no_servers_desc
import com.raulshma.jellyplay.feature.calendar.generated.resources.calendar_no_servers_title
import com.raulshma.jellyplay.feature.calendar.generated.resources.calendar_open_settings
import com.raulshma.jellyplay.feature.calendar.generated.resources.calendar_pick_date_cd
import com.raulshma.jellyplay.feature.calendar.generated.resources.calendar_prefs_cd
import com.raulshma.jellyplay.feature.calendar.generated.resources.calendar_prev_month_cd
import com.raulshma.jellyplay.feature.calendar.generated.resources.calendar_refresh_cd
import com.raulshma.jellyplay.feature.calendar.generated.resources.calendar_releases_count
import com.raulshma.jellyplay.feature.calendar.generated.resources.calendar_shoko_toggle
import com.raulshma.jellyplay.feature.calendar.generated.resources.calendar_shoko_type_credits
import com.raulshma.jellyplay.feature.calendar.generated.resources.calendar_shoko_type_episodes
import com.raulshma.jellyplay.feature.calendar.generated.resources.calendar_shoko_type_other
import com.raulshma.jellyplay.feature.calendar.generated.resources.calendar_shoko_type_parodies
import com.raulshma.jellyplay.feature.calendar.generated.resources.calendar_shoko_type_specials
import com.raulshma.jellyplay.feature.calendar.generated.resources.calendar_shoko_type_trailers
import com.raulshma.jellyplay.feature.calendar.generated.resources.calendar_time_12h
import com.raulshma.jellyplay.feature.calendar.generated.resources.calendar_time_24h
import com.raulshma.jellyplay.feature.calendar.generated.resources.calendar_time_format_label
import com.raulshma.jellyplay.feature.calendar.generated.resources.calendar_title
import com.raulshma.jellyplay.feature.calendar.generated.resources.calendar_today
import com.raulshma.jellyplay.feature.calendar.generated.resources.calendar_view_agenda
import com.raulshma.jellyplay.feature.calendar.generated.resources.calendar_view_day
import com.raulshma.jellyplay.feature.calendar.generated.resources.calendar_view_month
import com.raulshma.jellyplay.feature.calendar.generated.resources.calendar_view_week
import kotlin.time.Instant
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.onDay
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun UpcomingCalendarScreen(
    onBack: () -> Unit,
    onOpenArrSettings: () -> Unit = {},
    onItemClick: (tmdbId: Int, mediaType: String) -> Unit = { _, _ -> },
    viewModel: UpcomingCalendarViewModel = koinViewModel(),
) {
    val state by viewModel.state
    val bus = LocalUserMessageBus.current
    val noDetailText = stringResource(Res.string.calendar_no_detail)
    val listState = rememberLazyListState()
    val today = remember { today() }
    val isTv = LocalTvMode.current
    val adaptive = LocalAdaptiveInfo.current
    val cardGridColumns = when (adaptive.windowSizeClass) {
        WindowSizeClass.Compact -> 2
        WindowSizeClass.Medium -> 3
        WindowSizeClass.Expanded -> 4
    }

    val listFocusRequester = remember { FocusRequester() }
    TvGrabInitialFocus(
        focusRequester = listFocusRequester,
        itemCount = when (state.loadPhase) {
            UpcomingCalendarLoadPhase.Loading,
            is UpcomingCalendarLoadPhase.Failed,
            -> 0
            else -> if (state.noServers || state.items.isEmpty()) 0 else 1
        },
        tag = "calendar_init",
    )

    var showDatePicker by remember { mutableStateOf(false) }
    // ONE open slot for the top-bar dropdowns: the mode and prefs menus can
    // never be open at once, and no render site re-derives which one wins.
    var openMenu by remember { mutableStateOf<CalendarTopBarMenu?>(null) }
    var pendingScrollDate by remember { mutableStateOf<LocalDate?>(null) }

    LaunchedEffect(pendingScrollDate, state.items, state.viewMode) {
        val target = pendingScrollDate ?: return@LaunchedEffect
        val days = groupByDay(
            items = state.items,
            filter = state.filter,
            filterState = state.filterState,
            itemFlags = state.itemFlags,
            includeUnmonitored = state.includeUnmonitored,
        )
        val index = days.indexOfFirst { it.date == target }
        if (index >= 0) {
            listState.animateScrollToItem(index + 3)
            pendingScrollDate = null
        }
    }

    JellyPlayScreenScaffold(
        title = stringResource(Res.string.calendar_title),
        onBack = onBack,
        topBarStyle = TopBarStyle.Collapsing,
        actions = {
            Box {
                val modeIcon = when (state.presentationMode) {
                    CalendarPresentationMode.LIST -> Tabler.Outline.LayoutList
                    CalendarPresentationMode.BACKDROP -> Tabler.Outline.Photo
                    CalendarPresentationMode.CARDS -> Tabler.Outline.LayoutGrid
                }
                IconButton(onClick = { openMenu = CalendarTopBarMenu.MODE }) {
                    Icon(modeIcon, contentDescription = null)
                }
                DropdownMenu(
                    expanded = openMenu == CalendarTopBarMenu.MODE,
                    onDismissRequest = { openMenu = null },
                ) {
                    PresentationMenuItem(
                        label = stringResource(Res.string.calendar_mode_list),
                        selected = state.presentationMode == CalendarPresentationMode.LIST,
                        icon = Tabler.Outline.LayoutList,
                        onClick = {
                            viewModel.setPresentationMode(CalendarPresentationMode.LIST)
                            openMenu = null
                        },
                    )
                    PresentationMenuItem(
                        label = stringResource(Res.string.calendar_mode_backdrop),
                        selected = state.presentationMode == CalendarPresentationMode.BACKDROP,
                        icon = Tabler.Outline.Photo,
                        onClick = {
                            viewModel.setPresentationMode(CalendarPresentationMode.BACKDROP)
                            openMenu = null
                        },
                    )
                    PresentationMenuItem(
                        label = stringResource(Res.string.calendar_mode_cards),
                        selected = state.presentationMode == CalendarPresentationMode.CARDS,
                        icon = Tabler.Outline.LayoutGrid,
                        onClick = {
                            viewModel.setPresentationMode(CalendarPresentationMode.CARDS)
                            openMenu = null
                        },
                    )
                }
            }
            Box {
                IconButton(onClick = { openMenu = CalendarTopBarMenu.PREFS }) {
                    Icon(
                        Tabler.Outline.AdjustmentsHorizontal,
                        contentDescription = stringResource(Res.string.calendar_prefs_cd),
                    )
                }
                CalendarPrefsDropdown(
                    expanded = openMenu == CalendarTopBarMenu.PREFS,
                    firstDayOfWeek = state.firstDayOfWeek,
                    use24hTime = state.use24hTime,
                    includeUnmonitored = state.includeUnmonitored,
                    onDismiss = { openMenu = null },
                    onSelectFirstDay = viewModel::setFirstDayOfWeek,
                    onSelectTimeFormat = viewModel::setUse24hTime,
                    onToggleUnmonitored = viewModel::setIncludeUnmonitored,
                )
            }
            IconButton(onClick = { viewModel.refresh() }, enabled = state.loadPhase !is UpcomingCalendarLoadPhase.Loading) {
                Icon(Tabler.Outline.Refresh, contentDescription = stringResource(Res.string.calendar_refresh_cd))
            }
        },
    ) { paddingValues ->
        val bottomPadding = paddingValues.calculateBottomPadding()

        Box(modifier = Modifier.fillMaxSize()) {
            // The no-servers gate outranks every load face (its former
            // first rung); below it, the phase decides — folded with the
            // beside-list's emptiness exactly as the former fields were.
            // The content face is one lambda invoked from the single else
            // site below (its pull-to-refresh indicator reads the phase),
            // as the former fall-through rendered it.
            if (state.noServers) {
                FeatureDisabledState(
                    title = stringResource(Res.string.calendar_no_servers_title),
                    body = stringResource(Res.string.calendar_no_servers_desc),
                    ctaLabel = stringResource(Res.string.calendar_open_settings),
                    onOpenSettings = onOpenArrSettings,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                val contentFace: @Composable () -> Unit = {
                    val dateRange: ClosedRange<LocalDate>? = remember(
                        state.viewMode,
                        state.selectedDate,
                        state.firstDayOfWeek,
                    ) {
                        when (state.viewMode) {
                            CalendarViewMode.DAY -> state.selectedDate..state.selectedDate
                            CalendarViewMode.WEEK -> {
                                val (ws, we) = weekWindow(state.selectedDate, state.firstDayOfWeek)
                                ws..we
                            }
                            CalendarViewMode.MONTH -> null
                            CalendarViewMode.AGENDA -> {
                                val (start, end) = agendaWindow(state.selectedDate)
                                start..end
                            }
                        }
                    }

                    val allWindowDays = remember(
                        state.items,
                        state.filter,
                        state.filterState,
                        state.itemFlags,
                        state.includeUnmonitored,
                    ) {
                        groupByDay(
                            items = state.items,
                            filter = state.filter,
                            filterState = state.filterState,
                            itemFlags = state.itemFlags,
                            includeUnmonitored = state.includeUnmonitored,
                        )
                    }

                    val activeDays = remember(
                        state.items,
                        state.filter,
                        state.filterState,
                        state.itemFlags,
                        state.includeUnmonitored,
                        dateRange,
                    ) {
                        groupByDay(
                            items = state.items,
                            filter = state.filter,
                            filterState = state.filterState,
                            itemFlags = state.itemFlags,
                            includeUnmonitored = state.includeUnmonitored,
                            dateRange = dateRange,
                        )
                    }

                    PullToRefreshBox(
                        isRefreshing = state.loadPhase is UpcomingCalendarLoadPhase.Loading && state.items.isNotEmpty(),
                        onRefresh = { viewModel.refresh() },
                        enabled = !isTv,
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        LazyColumn(
                            state = listState,
                            modifier = Modifier
                                .fillMaxSize()
                                .tvFocusGroupRestorer()
                                .focusRequester(listFocusRequester),
                            contentPadding = PaddingValues(
                                start = 16.dp,
                                top = 8.dp,
                                end = 16.dp,
                                bottom = 16.dp + bottomPadding,
                            ),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            item(key = "viewModeRow") {
                                ViewModeRow(
                                    selected = state.viewMode,
                                    onSelect = viewModel::setViewMode,
                                )
                            }
                            item(key = "periodNav") {
                                val navLabel = when (state.viewMode) {
                                    CalendarViewMode.DAY -> state.selectedDate.toDayHeaderLabel()
                                    CalendarViewMode.WEEK -> {
                                        val (ws, we) = weekWindow(state.selectedDate, state.firstDayOfWeek)
                                        "${calendarShortMonthDay(ws)} – ${calendarShortMonthDay(we)}"
                                    }
                                    CalendarViewMode.MONTH -> state.visibleMonth.toMonthYearLabel()
                                    CalendarViewMode.AGENDA -> stringResource(
                                        Res.string.calendar_agenda_range_label,
                                        calendarShortMonthDay(state.selectedDate),
                                    )
                                }
                                MonthNavHeader(
                                    label = navLabel,
                                    canGoBack = true,
                                    onPrevious = { viewModel.shiftPeriod(-1) },
                                    onNext = { viewModel.shiftPeriod(1) },
                                    onToday = { viewModel.goToToday() },
                                    onLabelClick = { showDatePicker = true },
                                )
                            }
                            item(key = "filterRow") {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    FilterRow(
                                        selected = state.filter,
                                        onSelect = viewModel::setFilter,
                                    )
                                    CombinableFilterChipsRow(
                                        filterState = state.filterState,
                                        onToggleMatchMode = viewModel::toggleFilterMatchMode,
                                        onCycleTag = viewModel::cycleFilterTag,
                                        onClear = viewModel::clearAdvancedFilters,
                                    )
                                    if (state.shokoConfigured) {
                                        ShokoFilterChipsRow(
                                            showShoko = state.showShoko,
                                            excludedTypes = state.shokoExcludedEpisodeTypes,
                                            onToggleShoko = viewModel::setShowShoko,
                                            onToggleType = viewModel::toggleShokoEpisodeType,
                                        )
                                    }
                                }
                            }

                            if (state.viewMode == CalendarViewMode.WEEK) {
                                item(key = "weekStrip") {
                                    WeekDayStrip(
                                        anchorDate = state.selectedDate,
                                        today = today,
                                        firstDayOfWeek = state.firstDayOfWeek,
                                        dayCounts = allWindowDays.associate { it.date to it.items.size },
                                        onSelectDate = viewModel::selectDate,
                                    )
                                }
                            }

                            if (state.viewMode == CalendarViewMode.MONTH) {
                                item(key = "monthGrid") {
                                    MonthCalendarGrid(
                                        month = state.visibleMonth,
                                        selectedDate = state.selectedDate,
                                        today = today,
                                        firstDayOfWeek = state.firstDayOfWeek,
                                        days = allWindowDays,
                                        itemFlags = state.itemFlags,
                                        onSelectDate = viewModel::selectDate,
                                    )
                                }
                            }

                            val renderedDays = if (state.viewMode == CalendarViewMode.MONTH) {
                                val selectedBucket = allWindowDays.filter { it.date == state.selectedDate }
                                selectedBucket.ifEmpty {
                                    if (state.selectedDate == state.visibleMonth.onDay(1)) allWindowDays else emptyList()
                                }
                            } else {
                                activeDays
                            }

                            if (renderedDays.isEmpty()) {
                                item(key = "emptyView") {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 36.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        if (state.viewMode == CalendarViewMode.DAY || state.viewMode == CalendarViewMode.MONTH) {
                                            Text(
                                                text = stringResource(
                                                    Res.string.calendar_day_selected_empty,
                                                    state.selectedDate.toDayHeaderLabel(),
                                                ),
                                                style = MaterialTheme.typography.bodyLarge,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        } else {
                                            ScreenEmptyState(
                                                icon = Tabler.Outline.Calendar,
                                                title = stringResource(Res.string.calendar_empty_title),
                                                description = stringResource(Res.string.calendar_empty_desc),
                                                actionLabel = stringResource(Res.string.calendar_go_today),
                                                onAction = { viewModel.goToToday() },
                                                modifier = Modifier.fillMaxWidth(),
                                            )
                                        }
                                    }
                                }
                            } else {
                                renderedDays.forEach { day ->
                                    item(key = "dayHeader_${day.date}") {
                                        DayHeader(
                                            date = day.date,
                                            today = today,
                                            count = day.items.size,
                                        )
                                    }
                                    calendarDayItems(
                                        day = day,
                                        presentationMode = state.presentationMode,
                                        gridColumns = cardGridColumns,
                                        use24hTime = state.use24hTime,
                                        itemFlags = state.itemFlags,
                                        viewModel = viewModel,
                                        noDetailText = noDetailText,
                                        onItemClick = onItemClick,
                                        showInfoMessage = { bus.info(it) },
                                    )
                                }
                            }
                        }
                    }
                }
                // ONE content call site: empty-window faces keep their rung
                // precedence via the guarded arms; every other phase flows
                // through the else arm, so a refresh never remounts the
                // calendar list (and its LazyListState) across transitions.
                val phase = state.loadPhase
FadeThroughAnimatedContent(
    targetState = when {
        phase is UpcomingCalendarLoadPhase.Loading && state.items.isEmpty() -> "loading"
        phase is UpcomingCalendarLoadPhase.Failed && state.items.isEmpty() -> "error"
        else -> "content"
    },
    label = "calendar",
) { extracted ->
when (extracted) {
                    "loading" -> {
                        DelayedLoadingScreen(
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                    "error" -> {
                        ErrorScreen(
                            message = (phase as? UpcomingCalendarLoadPhase.Failed)?.message.orEmpty(),
                            onRetry = { viewModel.refresh() },
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                    else -> contentFace()
                }
}
            }
        }

        if (showDatePicker) {
            val datePickerState = rememberDatePickerState(
                initialSelectedDateMillis = state.selectedDate
                    .atStartOfDayIn(TimeZone.currentSystemDefault())
                    .toEpochMilliseconds(),
            )
            DatePickerDialog(
                onDismissRequest = { showDatePicker = false },
                colors = DatePickerDefaults.colors(containerColor = MaterialTheme.colorScheme.surface),
                confirmButton = {
                    TextButton(
                        onClick = {
                            datePickerState.selectedDateMillis?.let { millis ->
                                val picked = Instant.fromEpochMilliseconds(millis)
                                    .toLocalDateTime(TimeZone.UTC)
                                    .date
                                viewModel.goToDate(picked)
                                pendingScrollDate = picked
                            }
                            showDatePicker = false
                        },
                    ) {
                        Text(stringResource(CoreUiRes.string.core_ok))
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showDatePicker = false }) {
                        Text(stringResource(CoreUiRes.string.core_cancel))
                    }
                },
            ) {
                DatePicker(state = datePickerState)
            }
        }
    }
}

private fun LazyListScope.calendarDayItems(
    day: CalendarDay,
    presentationMode: CalendarPresentationMode,
    gridColumns: Int,
    use24hTime: Boolean,
    itemFlags: Map<String, CalendarItemFlags>,
    viewModel: UpcomingCalendarViewModel,
    noDetailText: String,
    onItemClick: (tmdbId: Int, mediaType: String) -> Unit,
    showInfoMessage: (String) -> Unit,
) {
    if (presentationMode == CalendarPresentationMode.CARDS) {
        val rows = day.items.chunked(gridColumns.coerceAtLeast(1))
        items(
            items = rows,
            key = { row -> "grid_${day.date}_${row.joinToString("|") { viewModel.stableRowId(it) }}" },
            contentType = { "calendarCardRow" },
        ) { rowItems ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                rowItems.forEach { item ->
                    CalendarItemHost(
                        item = item,
                        presentationMode = presentationMode,
                        use24hTime = use24hTime,
                        flags = itemFlags[item.rowKey()] ?: CalendarItemFlags(),
                        viewModel = viewModel,
                        noDetailText = noDetailText,
                        onItemClick = onItemClick,
                        showInfoMessage = showInfoMessage,
                        modifier = Modifier.weight(1f),
                    )
                }
                val remainder = gridColumns - rowItems.size
                repeat(remainder) {
                    Spacer(modifier = Modifier.weight(1f))
                }
            }
        }
    } else {
        items(
            items = day.items,
            key = { viewModel.stableRowId(it) },
            contentType = { "calendar_${presentationMode.name}" },
        ) { item ->
            CalendarItemHost(
                item = item,
                presentationMode = presentationMode,
                use24hTime = use24hTime,
                flags = itemFlags[item.rowKey()] ?: CalendarItemFlags(),
                viewModel = viewModel,
                noDetailText = noDetailText,
                onItemClick = onItemClick,
                showInfoMessage = showInfoMessage,
            )
        }
    }
}

@Composable
private fun CalendarItemHost(
    item: ArrCalendarItem,
    presentationMode: CalendarPresentationMode,
    use24hTime: Boolean,
    flags: CalendarItemFlags,
    viewModel: UpcomingCalendarViewModel,
    noDetailText: String,
    onItemClick: (tmdbId: Int, mediaType: String) -> Unit,
    showInfoMessage: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val enrichedPosterState = item.tmdbId?.let { tmdbId ->
        remember(tmdbId) { viewModel.enrichedPosterFor(tmdbId) }
            .collectAsStateWithLifecycle(viewModel.enrichedPosters.value[tmdbId])
    }
    val enrichedBackdropState = item.tmdbId?.let { tmdbId ->
        remember(tmdbId) { viewModel.enrichedBackdropFor(tmdbId) }
            .collectAsStateWithLifecycle(viewModel.enrichedBackdrops.value[tmdbId])
    }
    val uriHandler = androidx.compose.ui.platform.LocalUriHandler.current
    val cardOnClick = remember(item, noDetailText, onItemClick, viewModel, uriHandler) {
        {
            val tmdbId = item.tmdbId
            val shokoUrl = viewModel.shokoWebUrlFor(item)
            when {
                tmdbId != null -> {
                    val mediaType = if (item.mediaType == ArrMediaType.MOVIE) "movie" else "tv"
                    onItemClick(tmdbId, mediaType)
                }
                shokoUrl != null -> uriHandler.openUri(shokoUrl)
                else -> showInfoMessage(noDetailText)
            }
        }
    }
    val cardEnabled = item.tmdbId != null || viewModel.shokoWebUrlFor(item) != null
    when (presentationMode) {
        CalendarPresentationMode.LIST -> CalendarCard(
            item = item,
            enrichedPosterUrl = enrichedPosterState?.value,
            enabled = cardEnabled,
            flags = flags,
            use24hTime = use24hTime,
            onClick = cardOnClick,
            modifier = modifier,
        )
        CalendarPresentationMode.BACKDROP -> CalendarBackdropCard(
            item = item,
            enrichedPosterUrl = enrichedPosterState?.value,
            enrichedBackdropUrl = enrichedBackdropState?.value,
            enabled = cardEnabled,
            flags = flags,
            use24hTime = use24hTime,
            onClick = cardOnClick,
            modifier = modifier,
        )
        CalendarPresentationMode.CARDS -> CalendarPosterGridCard(
            item = item,
            enrichedPosterUrl = enrichedPosterState?.value,
            enabled = cardEnabled,
            flags = flags,
            use24hTime = use24hTime,
            onClick = cardOnClick,
            modifier = modifier,
        )
    }
}

/** The top bar's dropdown menus — the vocabulary of the screen's one open menu slot. */
private enum class CalendarTopBarMenu { MODE, PREFS }

@Composable
private fun PresentationMenuItem(
    label: String,
    selected: Boolean,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit,
) {
    DropdownMenuItem(
        text = { Text(label) },
        leadingIcon = { Icon(icon, contentDescription = null) },
        trailingIcon = if (selected) {
            { Icon(Tabler.Outline.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
        } else {
            null
        },
        onClick = onClick,
    )
}

@Composable
private fun CalendarPrefsDropdown(
    expanded: Boolean,
    firstDayOfWeek: CalendarFirstDayOfWeek,
    use24hTime: Boolean,
    includeUnmonitored: Boolean,
    onDismiss: () -> Unit,
    onSelectFirstDay: (CalendarFirstDayOfWeek) -> Unit,
    onSelectTimeFormat: (Boolean) -> Unit,
    onToggleUnmonitored: (Boolean) -> Unit,
) {
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
    ) {
        DropdownMenuItem(
            text = { Text(stringResource(Res.string.calendar_include_unmonitored)) },
            trailingIcon = {
                Checkbox(
                    checked = includeUnmonitored,
                    onCheckedChange = null,
                )
            },
            onClick = { onToggleUnmonitored(!includeUnmonitored) },
        )
        DropdownMenuItem(
            text = {
                Text(
                    "${stringResource(Res.string.calendar_first_day_label)}: ${firstDayLabel(firstDayOfWeek)}",
                    fontWeight = FontWeight.Medium,
                )
            },
            onClick = {},
            enabled = false,
        )
        listOf(
            CalendarFirstDayOfWeek.MONDAY to stringResource(Res.string.calendar_first_day_monday),
            CalendarFirstDayOfWeek.SUNDAY to stringResource(Res.string.calendar_first_day_sunday),
            CalendarFirstDayOfWeek.SATURDAY to stringResource(Res.string.calendar_first_day_saturday),
        ).forEach { (day, label) ->
            DropdownMenuItem(
                text = { Text(label) },
                trailingIcon = if (firstDayOfWeek == day) {
                    { Icon(Tabler.Outline.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                } else {
                    null
                },
                onClick = { onSelectFirstDay(day) },
            )
        }
        DropdownMenuItem(
            text = {
                Text(
                    stringResource(Res.string.calendar_time_format_label),
                    fontWeight = FontWeight.Medium,
                )
            },
            onClick = {},
            enabled = false,
        )
        DropdownMenuItem(
            text = { Text(stringResource(Res.string.calendar_time_12h)) },
            trailingIcon = if (!use24hTime) {
                { Icon(Tabler.Outline.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
            } else {
                null
            },
            onClick = { onSelectTimeFormat(false) },
        )
        DropdownMenuItem(
            text = { Text(stringResource(Res.string.calendar_time_24h)) },
            trailingIcon = if (use24hTime) {
                { Icon(Tabler.Outline.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
            } else {
                null
            },
            onClick = { onSelectTimeFormat(true) },
        )
    }
}

@Composable
private fun firstDayLabel(day: CalendarFirstDayOfWeek): String = when (day) {
    CalendarFirstDayOfWeek.MONDAY -> stringResource(Res.string.calendar_first_day_monday)
    CalendarFirstDayOfWeek.SUNDAY -> stringResource(Res.string.calendar_first_day_sunday)
    CalendarFirstDayOfWeek.SATURDAY -> stringResource(Res.string.calendar_first_day_saturday)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ViewModeRow(
    selected: CalendarViewMode,
    onSelect: (CalendarViewMode) -> Unit,
) {
    val options = listOf(
        CalendarViewMode.DAY to stringResource(Res.string.calendar_view_day),
        CalendarViewMode.WEEK to stringResource(Res.string.calendar_view_week),
        CalendarViewMode.MONTH to stringResource(Res.string.calendar_view_month),
        CalendarViewMode.AGENDA to stringResource(Res.string.calendar_view_agenda),
    )
    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
        options.forEachIndexed { index, (mode, label) ->
            SegmentedButton(
                selected = mode == selected,
                onClick = { onSelect(mode) },
                shape = SegmentedButtonDefaults.itemShape(index, options.size),
            ) {
                Text(label, maxLines = 1)
            }
        }
    }
}

@Composable
private fun CombinableFilterChipsRow(
    filterState: CalendarFilterState,
    onToggleMatchMode: () -> Unit,
    onCycleTag: (CalendarFilterTag) -> Unit,
    onClear: () -> Unit,
) {
    val chips = listOf(
        CalendarFilterTag.WATCHLIST to stringResource(Res.string.calendar_filter_watchlist),
        CalendarFilterTag.WATCHED to stringResource(Res.string.calendar_filter_watched),
        CalendarFilterTag.REQUESTED to stringResource(Res.string.calendar_filter_requested),
        CalendarFilterTag.IN_LIBRARY to stringResource(Res.string.calendar_filter_in_library),
        CalendarFilterTag.MONITORED to stringResource(Res.string.calendar_filter_monitored),
        CalendarFilterTag.UNMONITORED to stringResource(Res.string.calendar_filter_unmonitored),
        CalendarFilterTag.DOWNLOADED to stringResource(Res.string.calendar_filter_downloaded),
        CalendarFilterTag.MISSING to stringResource(Res.string.calendar_filter_missing),
    )

    val filterRowState = androidx.compose.foundation.lazy.rememberLazyListState()
    LazyRow(
        state = filterRowState,
        modifier = Modifier.lazyHorizontalFadingEdges(filterRowState),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        item(key = "matchMode") {
            val modeLabel = if (filterState.matchMode == CalendarFilterMatchMode.OR) {
                stringResource(Res.string.calendar_filter_mode_or)
            } else {
                stringResource(Res.string.calendar_filter_mode_and)
            }
            FilterChip(
                selected = true,
                onClick = onToggleMatchMode,
                label = { Text(modeLabel, fontWeight = FontWeight.Bold) },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = MaterialTheme.colorScheme.tertiaryContainer,
                    selectedLabelColor = MaterialTheme.colorScheme.onTertiaryContainer,
                ),
            )
        }
        items(chips, key = { it.first.name }) { (tag, label) ->
            val rule = filterState.ruleFor(tag)
            val prefix = when (rule) {
                CalendarTagRule.OFF -> ""
                CalendarTagRule.INCLUDE -> "+ "
                CalendarTagRule.EXCLUDE -> "NOT "
            }
            FilterChip(
                selected = rule != CalendarTagRule.OFF,
                onClick = { onCycleTag(tag) },
                label = { Text("$prefix$label") },
                colors = when (rule) {
                    CalendarTagRule.EXCLUDE -> FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.errorContainer,
                        selectedLabelColor = MaterialTheme.colorScheme.onErrorContainer,
                    )
                    CalendarTagRule.INCLUDE -> FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                        selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                    CalendarTagRule.OFF -> FilterChipDefaults.filterChipColors()
                },
            )
        }
        if (filterState.hasActiveRules) {
            item(key = "clearFilters") {
                FilterChip(
                    colors = houseFilterChipColors(),
                    selected = false,
                    onClick = onClear,
                    leadingIcon = { Icon(Tabler.Outline.X, contentDescription = null, modifier = Modifier.size(14.dp)) },
                    label = { Text(stringResource(Res.string.calendar_filter_clear)) },
                )
            }
        }
    }
}

/**
 * The Shoko source row: the master toggle plus per-type chips.
 * A chip reads selected while its type is NOT excluded; tapping toggles the
 * exclusion (instant re-filter, no refetch).
 */
@Composable
private fun ShokoFilterChipsRow(
    showShoko: Boolean,
    excludedTypes: Set<String>,
    onToggleShoko: (Boolean) -> Unit,
    onToggleType: (String) -> Unit,
) {
    val typeChips = listOf(
        "Episodes" to stringResource(Res.string.calendar_shoko_type_episodes),
        "Specials" to stringResource(Res.string.calendar_shoko_type_specials),
        "Credits" to stringResource(Res.string.calendar_shoko_type_credits),
        "Trailers" to stringResource(Res.string.calendar_shoko_type_trailers),
        "Parodies" to stringResource(Res.string.calendar_shoko_type_parodies),
        "Other" to stringResource(Res.string.calendar_shoko_type_other),
    )
    val shokoRowState = androidx.compose.foundation.lazy.rememberLazyListState()
    LazyRow(
        state = shokoRowState,
        modifier = Modifier.lazyHorizontalFadingEdges(shokoRowState),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        item(key = "shokoToggle") {
            FilterChip(
                selected = showShoko,
                onClick = { onToggleShoko(!showShoko) },
                label = {
                    Text(
                        text = stringResource(Res.string.calendar_shoko_toggle),
                        fontWeight = FontWeight.Bold,
                    )
                },
                colors = if (showShoko) {
                    FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                        selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                } else {
                    FilterChipDefaults.filterChipColors()
                },
            )
        }
        if (showShoko) {
            items(typeChips, key = { it.first }) { (type, label) ->
                FilterChip(
                    colors = houseFilterChipColors(),
                    selected = type !in excludedTypes,
                    onClick = { onToggleType(type) },
                    label = { Text(label) },
                )
            }
        }
    }
}

@Composable
private fun WeekDayStrip(
    anchorDate: LocalDate,
    today: LocalDate,
    firstDayOfWeek: CalendarFirstDayOfWeek,
    dayCounts: Map<LocalDate, Int>,
    onSelectDate: (LocalDate) -> Unit,
) {
    val (weekStart, _) = weekWindow(anchorDate, firstDayOfWeek)
    val daysOfWeek = List(7) { offset -> weekStart.plus(offset, DateTimeUnit.DAY) }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        daysOfWeek.forEach { date ->
            val count = dayCounts[date] ?: 0
            val isSelected = date == anchorDate
            val isToday = date == today
            val focusState = rememberTvFocusState(focusedScale = AnimationTokens.TvFocusScaleCard)
            Surface(
                modifier = Modifier
                    .weight(1f)
                    .clip(ShapeCache.smooth12)
                    .then(focusState.focusModifier)
                    .then(Modifier.tvFocusIndicator(focusState, ShapeCache.smooth12))
                    .clickable { onSelectDate(date) },
                shape = ShapeCache.smooth12,
                color = if (isSelected) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceContainer
                },
                border = if (isToday && !isSelected) {
                    LocalThemeAppearance.current.bundleBorder(BorderStroke(1.dp, MaterialTheme.colorScheme.primary))
                } else {
                    null
                },
            ) {
                Column(
                    modifier = Modifier.padding(vertical = 8.dp, horizontal = 2.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Text(
                        text = weekdayShortHeader(date.dayOfWeek),
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isSelected) {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                    Text(
                        text = date.day.toString(),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = if (isSelected) {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                    )
                    if (count > 0) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary),
                        )
                    } else {
                        Spacer(Modifier.height(6.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun MonthCalendarGrid(
    month: kotlinx.datetime.YearMonth,
    selectedDate: LocalDate,
    today: LocalDate,
    firstDayOfWeek: CalendarFirstDayOfWeek,
    days: List<CalendarDay>,
    itemFlags: Map<String, CalendarItemFlags>,
    onSelectDate: (LocalDate) -> Unit,
) {
    val weekdays = remember(firstDayOfWeek) { orderedWeekdays(firstDayOfWeek) }
    val cells = remember(month, firstDayOfWeek) { monthGridCells(month, firstDayOfWeek) }
    val dayMap = remember(days) { days.associateBy { it.date } }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = ShapeCache.smooth12,
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(modifier = Modifier.fillMaxWidth()) {
                weekdays.forEach { dow ->
                    Text(
                        text = weekdayShortHeader(dow),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            cells.chunked(7).forEach { week ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    week.forEach { date ->
                        if (date == null) {
                            Spacer(modifier = Modifier.weight(1f).aspectRatio(1f))
                        } else {
                            val bucket = dayMap[date]
                            val count = bucket?.items?.size ?: 0
                            val hasWatchlist = bucket?.items?.any { itemFlags[it.rowKey()]?.isWatchlist == true } == true
                            val hasWatched = bucket?.items?.any { itemFlags[it.rowKey()]?.isWatched == true } == true
                            val isSelected = date == selectedDate
                            val isToday = date == today
                            val cellFocus = rememberTvFocusState(focusedScale = AnimationTokens.TvFocusScaleButton)
                            Surface(
                                modifier = Modifier
                                    .weight(1f)
                                    .aspectRatio(1f)
                                    .clip(ShapeCache.smooth8)
                                    .then(cellFocus.focusModifier)
                                    .then(Modifier.tvFocusIndicator(cellFocus, ShapeCache.smooth8))
                                    .clickable { onSelectDate(date) },
                                shape = ShapeCache.smooth8,
                                // Every day gets a defined cell (V-52): empty
                                // days were surfaceContainer on a
                                // surfaceContainer grid — invisible, so the
                                // month floated unstructured around the few
                                // release days that lifted to High.
                                color = when {
                                    isSelected -> MaterialTheme.colorScheme.primaryContainer
                                    count > 0 -> MaterialTheme.colorScheme.surfaceContainerHigh
                                    else -> settingsGroupContainerColor()
                                },
                                border = if (isToday) {
                                    LocalThemeAppearance.current.bundleBorder(BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary))
                                } else {
                                    null
                                },
                            ) {
                                Column(
                                    modifier = Modifier.fillMaxSize().padding(3.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(
                                        text = date.day.toString(),
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = if (isSelected || isToday) FontWeight.Bold else FontWeight.Normal,
                                        color = if (isSelected) {
                                            MaterialTheme.colorScheme.onPrimaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.onSurface
                                        },
                                    )
                                    if (count > 0) {
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            val dotColor = when {
                                                hasWatchlist -> MaterialTheme.colorScheme.primary
                                                hasWatched -> StatusColors.available
                                                else -> MaterialTheme.colorScheme.secondary
                                            }
                                            Box(
                                                modifier = Modifier
                                                    .size(5.dp)
                                                    .clip(CircleShape)
                                                    .background(dotColor),
                                            )
                                            Text(
                                                text = count.toString(),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                    } else {
                                        Spacer(Modifier.height(1.dp))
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

@Composable
private fun MonthNavHeader(
    label: String,
    canGoBack: Boolean,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onToday: () -> Unit,
    onLabelClick: () -> Unit = {},
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = ShapeCache.smooth12,
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onPrevious, enabled = canGoBack) {
                Icon(Tabler.Outline.ChevronLeft, contentDescription = stringResource(Res.string.calendar_prev_month_cd))
            }
            val pickDateLabel = stringResource(Res.string.calendar_pick_date_cd)
            Row(
                modifier = Modifier
                    .weight(1f)
                    .clickable(
                        interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                        indication = null,
                        onClickLabel = pickDateLabel,
                        role = androidx.compose.ui.semantics.Role.Button,
                        onClick = onLabelClick,
                    )
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(Modifier.width(6.dp))
                Icon(
                    Tabler.Outline.Calendar,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = onNext) {
                Icon(Tabler.Outline.ChevronRight, contentDescription = stringResource(Res.string.calendar_next_month_cd))
            }
            TextButton(onClick = onToday) {
                Text(stringResource(Res.string.calendar_today))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FilterRow(
    selected: CalendarFilter,
    onSelect: (CalendarFilter) -> Unit,
) {
    val options = listOf(
        CalendarFilter.ALL to stringResource(Res.string.calendar_filter_all),
        CalendarFilter.MOVIES to stringResource(Res.string.calendar_filter_movies),
        CalendarFilter.SERIES to stringResource(Res.string.calendar_filter_series),
    )
    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
        options.forEachIndexed { index, (filter, label) ->
            SegmentedButton(
                selected = filter == selected,
                onClick = { onSelect(filter) },
                shape = SegmentedButtonDefaults.itemShape(index, options.size),
            ) {
                Text(label)
            }
        }
    }
}

@Composable
private fun DayHeader(date: LocalDate, today: LocalDate, count: Int) {
    val relative = date.toRelativeLabel(today)
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Surface(
            shape = ShapeCache.smoothPill,
            color = MaterialTheme.colorScheme.secondaryContainer,
        ) {
            Text(
                text = date.toDayHeaderLabel(),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            )
        }
        if (relative != null) {
            Spacer(Modifier.size(8.dp))
            Surface(
                shape = ShapeCache.smoothPill,
                color = MaterialTheme.colorScheme.primaryContainer,
            ) {
                Text(
                    text = relative,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }
        }
        Spacer(Modifier.size(8.dp))
        Text(
            // Plurals (V-52): the flat "%d releases" string read
            // "1 releases" on every single-release day.
            text = pluralStringResource(Res.plurals.calendar_releases_count, count, count),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

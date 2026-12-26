package com.raulshma.jellyplay.feature.admin.logs

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import com.composables.icons.tabler.Tabler
import com.composables.icons.tabler.outline.Activity
import com.composables.icons.tabler.outline.ArrowLeft
import com.composables.icons.tabler.outline.FileText
import com.composables.icons.tabler.outline.PlayerPause
import com.composables.icons.tabler.outline.PlayerPlay
import com.composables.icons.tabler.outline.Refresh
import com.raulshma.jellyplay.core.designsystem.theme.AlphaEasing
import com.raulshma.jellyplay.core.designsystem.theme.AnimationTokens
import com.raulshma.jellyplay.core.designsystem.theme.LocalThemeAppearance
import com.raulshma.jellyplay.core.designsystem.theme.ShapeCache
import com.raulshma.jellyplay.core.designsystem.theme.StatusColors
import com.raulshma.jellyplay.core.ui.logs.LogLineRole
import com.raulshma.jellyplay.core.ui.logs.LogLineSpan
import com.raulshma.jellyplay.core.ui.logs.parseLogLineSpans
import com.raulshma.jellyplay.core.designsystem.theme.bundleBorder
import com.raulshma.jellyplay.core.designsystem.theme.monoStyleOr
import com.raulshma.jellyplay.core.designsystem.theme.settingsGroupCardColors
import com.raulshma.jellyplay.core.designsystem.theme.settingsGroupContainerColor
import com.raulshma.jellyplay.core.model.ActivityLogEntry
import com.raulshma.jellyplay.core.model.ActivityLogSeverity
import com.raulshma.jellyplay.core.model.LogFile
import com.raulshma.jellyplay.core.model.formatBytes
import com.raulshma.jellyplay.core.ui.adaptive.LocalAdaptiveInfo
import com.raulshma.jellyplay.core.ui.adaptive.bottomPadding
import com.raulshma.jellyplay.core.ui.animation.FadeThroughAnimatedContent
import com.raulshma.jellyplay.core.ui.animation.isMotionSuppressed
import com.raulshma.jellyplay.core.ui.animation.pressScaleTarget
import com.raulshma.jellyplay.core.ui.components.JellyPlayLinearProgressIndicator
import com.raulshma.jellyplay.core.ui.components.JellyPlayScreenScaffold
import com.raulshma.jellyplay.core.ui.components.ScreenEmptyState
import com.raulshma.jellyplay.core.ui.components.SearchField
import com.raulshma.jellyplay.core.ui.components.focusIndicator
import com.raulshma.jellyplay.core.ui.components.rememberScreenBackgroundColorState
import com.raulshma.jellyplay.core.ui.tv.LocalTvMode
import com.raulshma.jellyplay.core.ui.tv.TvGrabInitialFocus
import com.raulshma.jellyplay.core.ui.tv.rememberTvFocusState
import com.raulshma.jellyplay.core.ui.tv.tvFocusGroupRestorer
import com.raulshma.jellyplay.core.ui.tv.tvFocusIndicator
import com.raulshma.jellyplay.feature.admin.generated.resources.Res
import com.raulshma.jellyplay.feature.admin.generated.resources.admin_back
import com.raulshma.jellyplay.feature.admin.generated.resources.admin_live_streaming_active
import com.raulshma.jellyplay.feature.admin.generated.resources.admin_loading
import com.raulshma.jellyplay.feature.admin.generated.resources.admin_logs_search_placeholder
import com.raulshma.jellyplay.feature.admin.generated.resources.admin_logs_title
import com.raulshma.jellyplay.feature.admin.generated.resources.admin_n_lines
import com.raulshma.jellyplay.feature.admin.generated.resources.admin_no_activity_log
import com.raulshma.jellyplay.feature.admin.generated.resources.admin_no_log_files
import com.raulshma.jellyplay.feature.admin.generated.resources.admin_pause_live_logs
import com.raulshma.jellyplay.feature.admin.generated.resources.admin_refresh
import com.raulshma.jellyplay.feature.admin.generated.resources.admin_resume_live_logs
import com.raulshma.jellyplay.feature.admin.generated.resources.admin_start_live_cd
import com.raulshma.jellyplay.feature.admin.generated.resources.admin_stop_live_cd
import com.raulshma.jellyplay.feature.admin.generated.resources.admin_tab_activity_log
import com.raulshma.jellyplay.feature.admin.generated.resources.admin_tab_log_files
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

/** Duration for which newly appended log lines stay highlighted. */
private const val LOG_HIGHLIGHT_DURATION_MS = 4_000L

/** Highlight ticker cadence (~30 Hz) while any line's decay is animating. */
private const val LOG_HIGHLIGHT_TICK_MS = 33L

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LogsScreen(
    onBack: () -> Unit,
    viewModel: LogsViewModel = koinViewModel(),
) {
    val state = viewModel.state
    val adaptiveInfo = LocalAdaptiveInfo.current
    val isTv = LocalTvMode.current
    val backgroundColorState = rememberScreenBackgroundColorState()
    val tabs = listOf(Res.string.admin_tab_log_files, Res.string.admin_tab_activity_log)

    // The 5 s selected-file poll is visibility-bound (the JellyPlayTranscodesScreen
    // shape): it runs only between START and STOP, so a back-stacked Logs
    // screen no longer polls. The user's pause toggle stays the VM-internal
    // round gate.
    LifecycleStartEffect(Unit) {
        viewModel.startLogPolling()
        onStopOrDispose { viewModel.stopLogPolling() }
    }

    // TV focus-on-launch: focus the active tab's list once data arrives so D-pad input lands on
    // content, not the navigation drawer. Resets when the user switches tabs.
    val listFocusRequester = remember { FocusRequester() }
    val activeItemCount = when (state.selectedTabIndex) {
        0 -> when (val panel = state.panelPhase) {
            LogPanelPhase.Idle -> state.logFiles.size
            is LogPanelPhase.Loaded -> panel.file.lines.size
            else -> 0
        }
        else -> state.activityEntries.size
    }
    TvGrabInitialFocus(
        focusRequester = listFocusRequester,
        itemCount = activeItemCount,
        tag = "logs_init",
    )

    JellyPlayScreenScaffold(
        title = stringResource(Res.string.admin_logs_title),
        onBack = onBack,
        backgroundColorState = backgroundColorState,
        actions = {
            if (state.selectedTabIndex == 1) {
                val liveFocusState = rememberTvFocusState()
                if (state.isLiveStreamActive) {
                    IconButton(
                        onClick = { viewModel.stopLiveStream() },
                        modifier = Modifier.then(liveFocusState.focusModifier).tvFocusIndicator(liveFocusState, CircleShape),
                    ) {
                        Icon(
                            Tabler.Outline.PlayerPause,
                            contentDescription = stringResource(Res.string.admin_stop_live_cd),
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                } else {
                    IconButton(
                        onClick = { viewModel.startLiveStream() },
                        modifier = Modifier.then(liveFocusState.focusModifier).tvFocusIndicator(liveFocusState, CircleShape),
                    ) {
                        Icon(Tabler.Outline.Activity, contentDescription = stringResource(Res.string.admin_start_live_cd))
                    }
                }
            }
            val refreshFocusState = rememberTvFocusState()
            IconButton(
                onClick = { viewModel.loadInitialData() },
                modifier = Modifier.then(refreshFocusState.focusModifier).tvFocusIndicator(refreshFocusState, CircleShape),
            ) {
                Icon(Tabler.Outline.Refresh, contentDescription = stringResource(Res.string.admin_refresh))
            }
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .imePadding(),
        ) {
            PrimaryTabRow(
                selectedTabIndex = state.selectedTabIndex,
            ) {
                tabs.forEachIndexed { index, tabRes ->
                    Tab(
                        selected = state.selectedTabIndex == index,
                        onClick = { viewModel.selectTab(index) },
                        text = { Text(stringResource(tabRes)) },
                    )
                }
            }

            // Message-text filter. Applies to whichever tab is active. The
            // raw query + all three filtered mirrors live in the VM (the
            // debounced collector in its init) — this screen is render-only.
            SearchField(
                value = state.searchQuery,
                onValueChange = viewModel::updateSearchQuery,
                placeholder = stringResource(Res.string.admin_logs_search_placeholder),
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
            )

            FadeThroughAnimatedContent(
                targetState = state.selectedTabIndex,
                label = "logsTabs",
            ) { face ->
            when (face) {
                0 -> {
                    LogFilesTab(
                        logFiles = state.filteredLogFiles,
                        panelPhase = state.panelPhase,
                        lines = state.filteredLogLines,
                        isPollingActive = state.isLogPollingActive,
                        onTogglePolling = { viewModel.toggleLogPolling() },
                        onFileClick = { viewModel.loadLogFile(it) },
                        onBackToList = { viewModel.clearSelectedLogFile() },
                        bottomPadding = adaptiveInfo.bottomPadding(isTv),
                        listFocusRequester = listFocusRequester,
                    )
                }
                1 -> {
                    ActivityLogTab(
                        entries = state.filteredActivityEntries,
                        isLiveActive = state.isLiveStreamActive,
                        liveEntryIds = state.liveEntryIds,
                        isLoadingMore = state.isLoadingMoreActivity,
                        onLoadMore = { viewModel.loadMoreActivity() },
                        bottomPadding = adaptiveInfo.bottomPadding(isTv),
                        listFocusRequester = listFocusRequester,
                    )
                }
            }
            }
        }
    }
}

@Composable
private fun LogFilesTab(
    logFiles: List<LogFile>,
    panelPhase: LogPanelPhase,
    lines: List<LogLine>,
    isPollingActive: Boolean,
    onTogglePolling: () -> Unit,
    onFileClick: (String) -> Unit,
    onBackToList: () -> Unit,
    bottomPadding: androidx.compose.ui.unit.Dp,
    listFocusRequester: FocusRequester,
) {
    // Suppression reads the ONE fold once for the whole tab: under
    // reduced motion the highlight is static (full alpha while fresh,
    // gone at expiry) — no animated decay and no ticker redraws (the
    // ticker sleeps to the soonest expiry instead).
    val motionSuppressed = isMotionSuppressed()

    // The panel phase is the ONE decision: every non-idle arm names its file
    // (the old `selectedLogFileName ?: loading` fallback was the torn
    // triple's tell), only Loading draws the progress bar, and only Loaded
    // carries the list / pause toggle / line count.
    FadeThroughAnimatedContent(
        targetState = if (panelPhase != LogPanelPhase.Idle) "panel" else "idle",
        label = "logPanel",
    ) { extracted ->
    if (extracted == "panel") {
        val activeFileName = when (val panel = panelPhase) {
            is LogPanelPhase.Loading -> panel.fileName
            is LogPanelPhase.Loaded -> panel.file.name
            is LogPanelPhase.Failed -> panel.fileName
            LogPanelPhase.Idle -> null
        }
        val isLoaded = panelPhase is LogPanelPhase.Loaded
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val backFocusState = rememberTvFocusState()
                OutlinedButton(
                    onClick = onBackToList,
                    modifier = Modifier.then(backFocusState.focusModifier).tvFocusIndicator(backFocusState, ShapeCache.smooth12),
                ) {
                    Icon(
                        Tabler.Outline.ArrowLeft,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(stringResource(Res.string.admin_back))
                }
                Spacer(Modifier.width(12.dp))
                Text(
                    activeFileName ?: stringResource(Res.string.admin_loading),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (isLoaded && lines.isNotEmpty()) {
                    val pollingFocusState = rememberTvFocusState()
                    IconButton(
                        onClick = onTogglePolling,
                        modifier = Modifier.then(pollingFocusState.focusModifier).tvFocusIndicator(pollingFocusState, CircleShape),
                    ) {
                        Icon(
                            imageVector = if (isPollingActive) Tabler.Outline.PlayerPause else Tabler.Outline.PlayerPlay,
                            contentDescription = stringResource(if (isPollingActive) Res.string.admin_pause_live_logs else Res.string.admin_resume_live_logs),
                            tint = if (isPollingActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    val lineCount = lines.size
                    Box(
                        modifier = Modifier
                            .clip(ShapeCache.smoothPill)
                            .background(MaterialTheme.colorScheme.surfaceContainer)
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                    ) {
                        Text(
                            stringResource(Res.string.admin_n_lines, lineCount),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            FadeThroughAnimatedContent(
                targetState = panelPhase is LogPanelPhase.Loading,
                label = "logPanelBody",
            ) { loading ->
            if (loading) {
                @OptIn(ExperimentalMaterial3ExpressiveApi::class)
                JellyPlayLinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth(),
                )
            } else {
                val listState = rememberLazyListState()

                var hasInitialScrolled by remember(activeFileName) { mutableStateOf(false) }
                // Follow-mode scroll policy: the engage (initial open, or
                // resuming a paused poll) gets one animated jump to the tail;
                // every subsequent automatic poll tick snaps. An animated
                // scroll across thousands of lines per 5 s tick fights any
                // user scroll in flight and burns frames for no benefit.
                var animateNextFollow by remember(activeFileName) { mutableStateOf(true) }

                LaunchedEffect(lines.size, isPollingActive) {
                    if (lines.isNotEmpty()) {
                        if (!hasInitialScrolled) {
                            listState.scrollToItem(lines.lastIndex)
                            hasInitialScrolled = true
                        } else if (isPollingActive) {
                            if (animateNextFollow) {
                                listState.animateScrollToItem(lines.lastIndex)
                                animateNextFollow = false
                            } else {
                                listState.scrollToItem(lines.lastIndex)
                            }
                        } else {
                            // Paused: re-arm the animated jump for the next resume.
                            animateNextFollow = true
                        }
                    }
                }

                // ONE ticker scalar for the whole list (ADR-0025 decisions
                // 9/19): while any line is highlighted it advances nowMs
                // at LOG_HIGHLIGHT_TICK_MS; each line reads it inside
                // drawBehind (draw phase, no recomposition, no per-line
                // animator) and shapes the decay with the designsystem
                // AlphaEasing token. Under suppression the highlight is
                // static, so the ticker sleeps straight to the soonest
                // expiry (one redraw per expiry, no 30 Hz repaint). The
                // former per-line animateFloatAsState × N lines — and the
                // per-line animateItem placement on every poll append
                // (a recorded decision-9 exception: placement animation
                // fought tail-follow scrolling on thousand-line logs;
                // ADR-0025 implementation record) — are gone.
                var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
                LaunchedEffect(lines, motionSuppressed) {
                    if (lines.none { it.isNew }) return@LaunchedEffect
                    nowMs = System.currentTimeMillis()
                    while (lines.any { it.isNew && nowMs < it.addedTime + LOG_HIGHLIGHT_DURATION_MS }) {
                        if (motionSuppressed) {
                            val soonestExpiryMs = lines
                                .filter { it.isNew }
                                .minOf { it.addedTime + LOG_HIGHLIGHT_DURATION_MS }
                            delay(
                                (soonestExpiryMs - System.currentTimeMillis())
                                    .coerceAtLeast(LOG_HIGHLIGHT_TICK_MS),
                            )
                        } else {
                            delay(LOG_HIGHLIGHT_TICK_MS)
                        }
                        nowMs = System.currentTimeMillis()
                    }
                }

                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .tvFocusGroupRestorer()
                        .focusRequester(listFocusRequester)
                        .padding(horizontal = 8.dp),
                ) {
                    items(
                        items = lines,
                        key = { line -> line.index },
                        contentType = { "logLine" },
                    ) { line ->
                        val annotatedLine = remember(line.text) { annotatedLogLine(parseLogLineSpans(line.text)) }
                        val highlightColor = MaterialTheme.colorScheme.primary

                        Text(
                            text = annotatedLine,
                            style = LocalThemeAppearance.current.monoStyleOr(
                                MaterialTheme.typography.bodySmall.copy(
                                    fontFamily = FontFamily.Monospace,
                                ),
                            ),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .fillMaxWidth()
                                .drawBehind {
                                    if (line.isNew) {
                                        val remainingMs =
                                            line.addedTime + LOG_HIGHLIGHT_DURATION_MS - nowMs
                                        if (remainingMs > 0) {
                                            val fade = if (motionSuppressed) {
                                                1f
                                            } else {
                                                AlphaEasing.transform(
                                                    (remainingMs.toFloat() / LOG_HIGHLIGHT_DURATION_MS)
                                                        .coerceIn(0f, 1f),
                                                )
                                            }
                                            drawRect(highlightColor.copy(alpha = 0.15f * fade))
                                        }
                                    }
                                }
                                .padding(horizontal = 8.dp, vertical = 2.dp),
                        )
                    }
                }
            }
            }
        }
    } else {
        if (logFiles.isEmpty()) {
            ScreenEmptyState(
                icon = Tabler.Outline.FileText,
                title = stringResource(Res.string.admin_no_log_files),
            )
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .tvFocusGroupRestorer()
                    .focusRequester(listFocusRequester),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = 8.dp,
                    bottom = bottomPadding,
                ),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                items(items = logFiles, key = { it.name }, contentType = { "logFile" }) { file ->
                    LogFileItem(file = file, onClick = { onFileClick(file.name) })
                }
            }
        }
    }
    }
}

@Composable
private fun LogFileItem(file: LogFile, onClick: () -> Unit) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = pressScaleTarget(isPressed = isPressed, defaultScale = AnimationTokens.CompactRowPressScale),
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "logFileScale",
    )

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .focusIndicator(ShapeCache.smooth16)
            .clickable(interactionSource = interactionSource, indication = null, onClick = onClick),
        shape = ShapeCache.smooth16,
        colors = settingsGroupCardColors(),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                Tabler.Outline.FileText,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(24.dp),
            )
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    file.name,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row {
                    if (file.dateModified.isNotBlank()) {
                        Text(
                            file.dateModified.take(19).replace("T", " "),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (file.size > 0) {
                        Spacer(Modifier.width(8.dp))
                        Text(
                            // The one storage-byte table (ByteFormatter): the
                            // local integer-KB/no-GB variant is gone — declared
                            // unifying delta, KB now renders one-decimal and
                            // GB-band sizes stop collapsing into MB.
                            file.size.formatBytes(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ActivityLogTab(
    entries: List<ActivityLogEntry>,
    isLiveActive: Boolean,
    liveEntryIds: Set<Long>,
    isLoadingMore: Boolean,
    onLoadMore: () -> Unit,
    bottomPadding: androidx.compose.ui.unit.Dp,
    listFocusRequester: FocusRequester,
) {
    val listState = rememberLazyListState()
    val shouldLoadMore by remember {
        derivedStateOf {
            val lastVisibleIndex = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            lastVisibleIndex >= listState.layoutInfo.totalItemsCount - 5
        }
    }

    LaunchedEffect(shouldLoadMore) {
        if (shouldLoadMore && !isLoadingMore) {
            onLoadMore()
        }
    }

    if (isLiveActive) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.primaryContainer)
                .padding(horizontal = 16.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                stringResource(Res.string.admin_live_streaming_active),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
        }
    }

    if (entries.isEmpty()) {
        ScreenEmptyState(
            icon = Tabler.Outline.Activity,
            title = stringResource(Res.string.admin_no_activity_log),
        )
    } else {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .tvFocusGroupRestorer()
                .focusRequester(listFocusRequester),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = 8.dp,
                bottom = bottomPadding,
            ),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            items(items = entries, key = { it.id }, contentType = { "activityEntry" }) { entry ->
                ActivityEntryItem(
                    entry = entry,
                    isNew = entry.id in liveEntryIds,
                )
            }
            if (isLoadingMore) {
                item {
                    Box(
                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        @OptIn(ExperimentalMaterial3ExpressiveApi::class)
                        LoadingIndicator(
                            modifier = Modifier.size(24.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ActivityEntryItem(entry: ActivityLogEntry, isNew: Boolean = false) {
    val severityColor = when (entry.severity) {
        ActivityLogSeverity.ERROR, ActivityLogSeverity.FATAL -> MaterialTheme.colorScheme.error
        ActivityLogSeverity.WARNING -> StatusColors.warning
        ActivityLogSeverity.TRACE, ActivityLogSeverity.DEBUG -> MaterialTheme.colorScheme.onSurfaceVariant
        ActivityLogSeverity.INFORMATION -> MaterialTheme.colorScheme.primary
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = ShapeCache.smooth12,
        colors = CardDefaults.cardColors(
            containerColor = if (isNew) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.15f)
            else settingsGroupContainerColor(),
        ),
        border = if (isNew) LocalThemeAppearance.current.bundleBorder(androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.3f))) else null,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Box(
                modifier = Modifier
                    .padding(top = 4.dp)
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(severityColor),
            )
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    entry.name,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                entry.overview?.let {
                    Text(
                        it,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
                Row(
                    modifier = Modifier.padding(top = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        entry.date.take(19).replace("T", " "),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (entry.type.isNotBlank()) {
                        Spacer(Modifier.width(8.dp))
                        Box(
                            modifier = Modifier
                                .clip(ShapeCache.smooth4)
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                                .padding(horizontal = 6.dp, vertical = 1.dp),
                        ) {
                            Text(
                                entry.type,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Draws a parsed log line: the severity decision (token find + span split)
 * is [parseLogLineSpans]'s (JVM-tested); this map applies the role → tint
 * ladder (the static [StatusColors] palette — no theme reads, so it stays a
 * plain function and the caller's `remember(line.text)` memoization
 * survives) and bolds the severity spans.
 */
private fun annotatedLogLine(spans: List<LogLineSpan>): AnnotatedString = buildAnnotatedString {
    spans.forEach { span ->
        val role = span.role
        if (role == null) {
            append(span.text)
        } else {
            val color = when (role) {
                LogLineRole.ERROR -> StatusColors.error
                LogLineRole.WARNING -> StatusColors.warning
                LogLineRole.INFO -> StatusColors.info
                LogLineRole.DEBUG -> StatusColors.debug
            }
            withStyle(SpanStyle(color = color, fontWeight = FontWeight.Bold)) {
                append(span.text)
            }
        }
    }
}

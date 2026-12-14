package com.raulshma.jellyplay.feature.livetv.epg

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import com.raulshma.jellyplay.core.ui.components.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlinx.datetime.TimeZone
import org.koin.compose.viewmodel.koinViewModel
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.composables.icons.tabler.Tabler
import com.composables.icons.tabler.outline.*
import com.raulshma.jellyplay.core.designsystem.theme.bundleBorder
import com.raulshma.jellyplay.core.designsystem.theme.appearanceBorder
import com.raulshma.jellyplay.core.designsystem.theme.LocalThemeAppearance
import com.raulshma.jellyplay.core.designsystem.theme.ShapeCache
import com.raulshma.jellyplay.core.model.LiveTvProgram
import com.raulshma.jellyplay.core.ui.adaptive.LocalAdaptiveInfo
import com.raulshma.jellyplay.core.ui.adaptive.bottomPadding
import com.raulshma.jellyplay.core.ui.adaptive.contentPadding
import com.raulshma.jellyplay.core.ui.adaptive.itemSpacing
import com.raulshma.jellyplay.core.ui.components.ErrorScreen
import com.raulshma.jellyplay.core.ui.components.focusIndicator
import com.raulshma.jellyplay.core.ui.components.HeaderStatusIndicator
import com.raulshma.jellyplay.core.ui.components.JellyPlayScreenScaffold
import com.raulshma.jellyplay.core.ui.components.LocalNetworkStatus
import com.raulshma.jellyplay.core.ui.components.ScreenEmptyState
import com.raulshma.jellyplay.core.ui.components.rememberScreenBackgroundColorState
import com.raulshma.jellyplay.core.ui.components.resolveHeaderStatus
import com.raulshma.jellyplay.core.ui.message.asText
import com.raulshma.jellyplay.core.ui.tv.LocalTvMode
import com.raulshma.jellyplay.core.ui.tv.TvGrabInitialFocus
import com.raulshma.jellyplay.core.ui.tv.rememberTvFocusState
import com.raulshma.jellyplay.core.ui.tv.tvFocusGroupRestorer
import com.raulshma.jellyplay.core.ui.tv.tvFocusIndicator
import com.raulshma.jellyplay.core.ui.tv.input.onDpadKey
import com.raulshma.jellyplay.feature.livetv.isAiringAt
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import com.raulshma.jellyplay.core.ui.animation.FadeThroughAnimatedContent
import com.raulshma.jellyplay.core.ui.components.ScreenLoadingState
import org.jetbrains.compose.resources.stringResource
import com.raulshma.jellyplay.feature.livetv.components.RecordDialog
import com.raulshma.jellyplay.feature.livetv.generated.resources.Res
import com.raulshma.jellyplay.feature.livetv.generated.resources.livetv_channel
import com.raulshma.jellyplay.feature.livetv.generated.resources.livetv_epg_title
import com.raulshma.jellyplay.feature.livetv.generated.resources.livetv_live
import com.raulshma.jellyplay.feature.livetv.generated.resources.livetv_no_guide_available
import com.raulshma.jellyplay.feature.livetv.generated.resources.livetv_record_once
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/** Timeline nudge for D-pad left/right presses that find no focusable program while the guide can still scroll (60 min). */
private const val TIMELINE_SHIFT_DP = 240

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EpgScreen(
    onProgramClick: (LiveTvProgram) -> Unit,
    onBack: () -> Unit,
    onRecordClick: ((LiveTvProgram) -> Unit)? = null,
    viewModel: EpgViewModel = koinViewModel(),
) {
    val networkStatus by LocalNetworkStatus.current.collectAsStateWithLifecycle()
    val headerStatus = resolveHeaderStatus(
        isLoading = viewModel.isLoading,
        hasError = viewModel.error != null,
        networkStatus = networkStatus,
    )

    val adaptiveInfo = LocalAdaptiveInfo.current
    val isTv = LocalTvMode.current
    val contentPad = adaptiveInfo.contentPadding(isTv)
    val bottomPad = adaptiveInfo.bottomPadding(isTv)

    val backgroundColorState = rememberScreenBackgroundColorState()
    val focusRequester = remember { FocusRequester() }

    // Guide auto-refresh is tied to screen visibility (same STARTED/STOP gate
    // as the settings admin session polling): the 5-minute loop runs only
    // while the EPG is foregrounded, not for the VM's whole lifetime in the
    // back stack.
    LifecycleStartEffect(Unit) {
        viewModel.startAutoRefresh()
        onStopOrDispose { viewModel.stopAutoRefresh() }
    }

    JellyPlayScreenScaffold(
        title = stringResource(Res.string.livetv_epg_title),
        onBack = onBack,
        backgroundColorState = backgroundColorState,
        topBarStyle = com.raulshma.jellyplay.core.ui.components.TopBarStyle.None,
        actions = {
            HeaderStatusIndicator(
                status = headerStatus,
                modifier = Modifier.padding(start = 12.dp),
            )
        },
    ) {
FadeThroughAnimatedContent(
    targetState = when {
        viewModel.isLoading && viewModel.channels.isEmpty() -> "loading"
        viewModel.error != null && viewModel.channels.isEmpty() -> "error"
        viewModel.channels.isEmpty() -> "empty"
        else -> "content"
    },
    label = "epg",
) { extracted ->
when {
            viewModel.isLoading && viewModel.channels.isEmpty() -> {
                ScreenLoadingState()
            }
            viewModel.error != null && viewModel.channels.isEmpty() -> {
                ErrorScreen(
                    message = viewModel.error!!.asText(),
                    onRetry = { viewModel.loadGuide() },
                )
            }
            viewModel.channels.isEmpty() && !viewModel.isLoading -> {
                ScreenEmptyState(
                    icon = Tabler.Outline.Calendar,
                    title = stringResource(Res.string.livetv_no_guide_available),
                )
            }
            else -> {
                PullToRefreshBox(
                    isRefreshing = viewModel.isLoading,
                    onRefresh = { viewModel.loadGuide() },
                ) {
                    // The default record callback is remembered so every grid
                    // refresh (a new gridData instance arrives every fetch)
                    // hands the rows the SAME lambda instance — reused rows
                    // skip recomposition instead of seeing a fresh unstable
                    // parameter.
                    val defaultRecordClick =
                        remember(onRecordClick) { { program: LiveTvProgram -> viewModel.requestRecord(program) } }
                    EpgGrid(
                        gridData = viewModel.gridData,
                        now = viewModel.now.collectAsStateWithLifecycle(),
                        contentPadding = contentPad,
                        bottomPadding = bottomPad,
                        onProgramClick = onProgramClick,
                        onRecordClick = onRecordClick ?: defaultRecordClick,
                        focusRequester = focusRequester,
                    )
                }
            }
        }
}
    }

    viewModel.recordDialog?.let { state ->
        RecordDialog(
            state = state,
            onRecordOnce = { viewModel.confirmRecord() },
            onRecordSeries = {},
            onCancelTimer = {},
            onCancelSeries = {},
            onDismiss = { viewModel.dismissRecordDialog() },
        )
    }
}

@Composable
private fun EpgGrid(
    gridData: EpgGridData,
    // Held as a State (same idiom as KaraokeLyricsView's LongState) so the
    // 30s now-tick never recomposes this grid or its channel rows: only the
    // derived live-cell check and the now-line leaf below read it.
    now: State<kotlin.time.Instant>,
    contentPadding: androidx.compose.ui.unit.Dp,
    bottomPadding: androidx.compose.ui.unit.Dp,
    onProgramClick: (LiveTvProgram) -> Unit,
    onRecordClick: ((LiveTvProgram) -> Unit)?,
    focusRequester: FocusRequester,
) {
    val density = LocalDensity.current
    val horizontalScrollState = rememberScrollState()
    val lazyListState = rememberLazyListState()
    val channelColumnWidth = EpgGridLayout.CHANNEL_COLUMN_WIDTH
    val scope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current

    // D-pad right/left first runs the normal focus search; when there is no
    // focusable program in that direction but the shared timeline window can
    // still scroll, nudge it so the revealed programs become the next focus
    // targets (the one-step runway keeps the immediate next cell composed, so
    // focus search picks it up; the nudge recomposes the next step's cells).
    fun shiftTimeline(forward: Boolean): Boolean {
        val delta = with(density) { TIMELINE_SHIFT_DP.dp.roundToPx() } * if (forward) 1 else -1
        val target = (horizontalScrollState.value + delta).coerceIn(0, horizontalScrollState.maxValue)
        if (target == horizontalScrollState.value) return false
        scope.launch { horizontalScrollState.animateScrollTo(target) }
        return true
    }

    TvGrabInitialFocus(
        focusRequester = focusRequester,
        itemCount = gridData.rows.size,
        tag = "epg_init",
    )

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .onDpadKey(
                onRight = { focusManager.moveFocus(FocusDirection.Right) || shiftTimeline(forward = true) },
                onLeft = { focusManager.moveFocus(FocusDirection.Left) || shiftTimeline(forward = false) },
            ),
    ) {
        // The program-strip viewport: grid width minus the sticky channel
        // column. Drives the cell-composition window's step (half the
        // viewport), so a row composes only the cells near the visible
        // scroll range — see [ChannelProgramsStrip].
        val stripViewportPx = (constraints.maxWidth - with(density) { channelColumnWidth.toPx() })
            .roundToInt()
            .coerceAtLeast(1)
        val viewportStepPx = (stripViewportPx / 2).coerceAtLeast(1)

        LazyColumn(
            state = lazyListState,
            modifier = Modifier
                .fillMaxSize()
                .tvFocusGroupRestorer(),
            contentPadding = PaddingValues(bottom = bottomPadding),
        ) {
            // ── Sticky time-header row ──
            item(key = "epg_time_header", contentType = "time_header") {
                TimeHeaderRow(
                    windowStart = gridData.windowStart,
                    windowEnd = gridData.windowEnd,
                    totalWidthDp = gridData.totalWidthDp,
                    channelColumnWidth = channelColumnWidth,
                    horizontalScrollState = horizontalScrollState,
                )
            }

            // ── Channel rows ──
            itemsIndexed(
                items = gridData.rows,
                key = { _, row -> "channel_${row.channel.id}" },
                contentType = { _, _ -> "channel_row" },
            ) { index, row ->
                // Layout is purely geometric: depends only on the row's data
                // + the grid window bounds, NOT on `now` and NOT on the
                // EpgGridData instance identity — keyed on the bounds so a
                // diff-merged (instance-reused) row under a fresh snapshot
                // still hits this cache. Re-laid out only when the data or
                // fetch window changes, so the 30s now-tick never invalidates
                // it.
                val rowLayout = remember(row, gridData.windowStart, gridData.windowEnd) {
                    layoutChannelRow(row, gridData)
                }
                ChannelProgramsRow(
                    rowLayout = rowLayout,
                    windowStart = gridData.windowStart,
                    now = now,
                    channelColumnWidth = channelColumnWidth,
                    totalWidthDp = gridData.totalWidthDp,
                    stripViewportPx = stripViewportPx,
                    viewportStepPx = viewportStepPx,
                    horizontalScrollState = horizontalScrollState,
                    onProgramClick = onProgramClick,
                    onRecordClick = onRecordClick,
                    modifier = if (index == 0) Modifier.focusRequester(focusRequester) else Modifier,
                )
            }
        }

        // ── "Now" vertical indicator line ──
        // Rendered as an overlay across the full grid height, offset by the
        // current horizontal scroll so it tracks the current time accurately.
        // `now` is read only inside [NowIndicatorLine], so the 30s tick that
        // moves the line recomposes just that leaf — never the channel rows
        // or the time header above.
        NowIndicatorLine(
            now = now,
            windowStart = gridData.windowStart,
            windowEnd = gridData.windowEnd,
            totalWidthDp = gridData.totalWidthDp,
            channelColumnWidth = channelColumnWidth,
            horizontalScrollState = horizontalScrollState,
        )
    }
}

@Composable
private fun NowIndicatorLine(
    now: State<kotlin.time.Instant>,
    windowStart: kotlin.time.Instant,
    windowEnd: kotlin.time.Instant,
    totalWidthDp: Float,
    channelColumnWidth: androidx.compose.ui.unit.Dp,
    horizontalScrollState: androidx.compose.foundation.ScrollState,
) {
    val nowValue = now.value
    if (nowValue < windowStart || nowValue > windowEnd) return

    val density = LocalDensity.current
    val channelColPx = with(density) { channelColumnWidth.toPx() }
    val nowOffsetPx = with(density) { nowValue.offsetDp(windowStart).dp.toPx() }
    val totalWidthPx = with(density) { totalWidthDp.dp.toPx() }
    // The scroll value is read only inside the offset/graphicsLayer lambdas
    // (layout/draw phase) so EPG scrolling never recomposes this leaf;
    // visibility is gated by a draw-phase alpha instead of the former
    // composition-time range check.
    Box(
        modifier = Modifier
            .offset {
                val scrollPx = horizontalScrollState.value
                IntOffset(
                    x = (channelColPx + nowOffsetPx - scrollPx).roundToInt(),
                    y = 0,
                )
            }
            .graphicsLayer {
                val scrollPx = horizontalScrollState.value
                val xPx = channelColPx + nowOffsetPx - scrollPx
                alpha = if (xPx >= channelColPx && xPx <= channelColPx + totalWidthPx) 1f else 0f
            }
            .fillMaxHeight()
            .width(2.dp)
            .background(MaterialTheme.colorScheme.error.copy(alpha = 0.7f)),
    )
}

@Composable
private fun TimeHeaderRow(
    windowStart: kotlin.time.Instant,
    windowEnd: kotlin.time.Instant,
    totalWidthDp: Float,
    channelColumnWidth: androidx.compose.ui.unit.Dp,
    horizontalScrollState: androidx.compose.foundation.ScrollState,
) {
    val timeZone = TimeZone.currentSystemDefault()
    val markers = remember(windowStart, windowEnd, timeZone) {
        buildTimeMarkers(windowStart, windowEnd).map { marker ->
            marker.offsetDp(windowStart) to marker.formatTimeHeader(timeZone)
        }
    }
    Row(modifier = Modifier.fillMaxWidth()) {
        // Sticky channel-column header
        Box(
            modifier = Modifier
                .width(channelColumnWidth)
                .height(EpgGridLayout.TIME_HEADER_HEIGHT)
                .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.95f))
                .padding(horizontal = 12.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            Text(
                text = stringResource(Res.string.livetv_channel),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontWeight = FontWeight.SemiBold,
            )
        }
        // Horizontally-scrolling time ruler
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(EpgGridLayout.TIME_HEADER_HEIGHT)
                .horizontalScroll(horizontalScrollState),
        ) {
            Box(modifier = Modifier.width(totalWidthDp.dp)) {
                markers.forEach { (x, label) ->
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .offset(x = x.dp)
                            .padding(start = 4.dp, top = 8.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun ChannelProgramsRow(
    rowLayout: ChannelRowLayout,
    windowStart: kotlin.time.Instant,
    now: State<kotlin.time.Instant>,
    channelColumnWidth: androidx.compose.ui.unit.Dp,
    totalWidthDp: Float,
    stripViewportPx: Int,
    viewportStepPx: Int,
    horizontalScrollState: androidx.compose.foundation.ScrollState,
    onProgramClick: (LiveTvProgram) -> Unit,
    onRecordClick: ((LiveTvProgram) -> Unit)?,
    modifier: Modifier = Modifier,
) {
    Row(modifier = modifier.fillMaxWidth().height(EpgGridLayout.CHANNEL_ROW_HEIGHT)) {
        // Sticky channel-name cell
        ChannelNameCell(
            name = rowLayout.channel.name,
            number = rowLayout.channel.number,
            width = channelColumnWidth,
        )
        // Programs strip — horizontal scroll shared with header row.
        ChannelProgramsStrip(
            rowLayout = rowLayout,
            windowStart = windowStart,
            now = now,
            totalWidthDp = totalWidthDp,
            stripViewportPx = stripViewportPx,
            viewportStepPx = viewportStepPx,
            horizontalScrollState = horizontalScrollState,
            onProgramClick = onProgramClick,
            onRecordClick = onRecordClick,
        )
    }
}

/**
 * The per-row program strip. The scroll geometry is IDENTICAL to the former
 * always-full strip — the same shared [horizontalScrollState] over the same
 * full-window-width content box — but only the cells near the visible scroll
 * range are COMPOSED:
 *
 * The shared scroll offset is read through a coarse anchor
 * ([viewportStepPx]-granular step index) instead of per frame: between step
 * boundaries scrolling recomposes nothing (the scroll itself is the usual
 * layout/draw-phase operation), and crossing a boundary recomposes the strip
 * once to swap in the newly revealed cells. The composed window spans one
 * full step of runway behind the anchor and the viewport plus one step
 * ahead, so cells at the edges are always composed before they scroll into
 * view — including the D-pad focus search's next target.
 *
 * Cells keep their absolute window-relative offsets inside the full-width
 * content box, so pixels-per-minute, the sticky time header alignment, the
 * now-line and the scroll linkage between header and rows are unchanged.
 */
@Composable
private fun ChannelProgramsStrip(
    rowLayout: ChannelRowLayout,
    windowStart: kotlin.time.Instant,
    now: State<kotlin.time.Instant>,
    totalWidthDp: Float,
    stripViewportPx: Int,
    viewportStepPx: Int,
    horizontalScrollState: androidx.compose.foundation.ScrollState,
    onProgramClick: (LiveTvProgram) -> Unit,
    onRecordClick: ((LiveTvProgram) -> Unit)?,
) {
    // The coarse scroll anchor: which [viewportStepPx] step the shared scroll
    // offset currently sits in. The derived read means a scroll frame only
    // notifies this strip when the step index itself flips.
    val anchorStep by remember(horizontalScrollState, viewportStepPx) {
        derivedStateOf { horizontalScrollState.value / viewportStepPx }
    }
    // The composed window, in strip dp: one step behind the anchor through
    // the anchor + viewport + one step. Covers the visible range for every
    // scroll offset within the anchor's step, with a full step of runway on
    // each side.
    val densityFactor = LocalDensity.current.density
    val composeStartDp = ((anchorStep - 1) * viewportStepPx) / densityFactor
    val composeEndDp = (anchorStep * viewportStepPx + stripViewportPx + viewportStepPx) / densityFactor

    // Derive the single currently-live program id for this row from `now`.
    // `now` arrives as a State so the 30s tick never recomposes this strip:
    // the derived value re-evaluates on each tick and notifies readers only
    // when the live program id actually flips — so just the one cell whose
    // live status changes is invalidated, not the entire program strip.
    // `now` is a remember key so a new State instance (e.g. VM swap) is not
    // captured stale by the cached derived block.
    val liveProgramId by remember(rowLayout, windowStart, now) {
        derivedStateOf {
            // The shared airing predicate over the already-parsed layout
            // Instants (non-null on both bounds → the same half-open
            // [start, end) comparison this used to inline).
            val live = rowLayout.programLayouts.firstOrNull { layout ->
                isAiringAt(start = layout.start, end = layout.end, now = now.value)
            }
            live?.program?.id
        }
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(horizontalScrollState),
    ) {
        Box(modifier = Modifier.width(totalWidthDp.dp)) {
            rowLayout.programLayouts.forEach { layout ->
                // Viewport limit: skip cells entirely outside the composed
                // window (half-open [start, start+width) interval overlap).
                val layoutEndDp = layout.startOffsetDp + layout.widthDp
                if (layout.startOffsetDp >= composeEndDp || layoutEndDp <= composeStartDp) return@forEach
                // Keyed by program id so a step-boundary recomposition that
                // shifts the visible list only composes the newly revealed
                // cells — surviving cells keep their slots and skip.
                key(layout.program.id) {
                    // Memoize per-cell click lambdas so they don't reallocate
                    // on every recomposition of the strip.
                    val clickLambda = remember(onProgramClick) {
                        { onProgramClick(layout.program) }
                    }
                    val recordLambda = remember(onRecordClick) {
                        onRecordClick?.let { cb -> { cb(layout.program) } }
                    }
                    ProgramCell(
                        layout = layout,
                        isCurrent = liveProgramId == layout.program.id,
                        onClick = clickLambda,
                        onRecordClick = recordLambda,
                        modifier = Modifier.offset(x = layout.startOffsetDp.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun ChannelNameCell(
    name: String,
    number: String?,
    width: androidx.compose.ui.unit.Dp,
) {
    Column(
        modifier = Modifier
            .width(width)
            .fillMaxHeight()
            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.95f))
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        if (!number.isNullOrBlank()) {
            Text(
                text = number,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
        }
        Text(
            text = name,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
            fontWeight = FontWeight.SemiBold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun ProgramCell(
    layout: ProgramLayout,
    isCurrent: Boolean,
    onClick: () -> Unit,
    onRecordClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val focusState = rememberTvFocusState()
    val recordLabel = stringResource(Res.string.livetv_record_once)
    val containerColor = if (isCurrent) {
        MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)
    } else {
        MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f)
    }
    val borderColor = if (isCurrent) {
        MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)
    } else {
        Color.Transparent
    }
    Box(
        modifier = modifier
            .width(layout.widthDp.dp)
            .fillMaxHeight()
            .padding(end = 2.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .then(focusState.focusModifier)
                .tvFocusIndicator(focusState, ShapeCache.smooth8)
                .clip(ShapeCache.smooth8)
                .background(containerColor)
                .appearanceBorder(LocalThemeAppearance.current.bundleBorder(androidx.compose.foundation.BorderStroke(1.dp, borderColor)), ShapeCache.smooth8)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onClick,
                )
                .padding(horizontal = 8.dp, vertical = 6.dp),
        ) {
            Text(
                text = layout.program.name,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
                fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (isCurrent) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    modifier = Modifier.padding(top = 2.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary),
                    )
                    Text(
                        text = stringResource(Res.string.livetv_live),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
            if (onRecordClick != null) {
                Spacer(Modifier.height(2.dp))
                // Filled record dot (V-20): the bare outline circle read as
                // an empty radio/loading placeholder in every cell.
                Row(
                    modifier = Modifier
                        .focusIndicator(CircleShape)
                        .clip(CircleShape)
                        .clickable(onClick = onRecordClick)
                        .semantics {
                            contentDescription = recordLabel
                        }
                        .padding(horizontal = 6.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.error),
                    )
                }
            }
        }
    }
}

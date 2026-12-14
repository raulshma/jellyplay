package com.raulshma.jellyplay.feature.downloads

import androidx.compose.animation.core.animateFloatAsState
import com.raulshma.jellyplay.core.designsystem.theme.ShapeCache
import com.raulshma.jellyplay.core.designsystem.theme.detailEntrance
import com.raulshma.jellyplay.core.designsystem.theme.lazyPlacementSpec
import com.raulshma.jellyplay.core.designsystem.theme.rememberDetailEntrance
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.TriStateCheckbox
import com.raulshma.jellyplay.core.ui.animation.SwipeActionBox
import com.raulshma.jellyplay.core.ui.components.SelectionActionBar
import com.raulshma.jellyplay.core.ui.components.JellyPlayCircularProgressIndicator
import com.raulshma.jellyplay.core.ui.components.ScreenEmptyState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.raulshma.jellyplay.core.ui.components.clearFloatingNav
import com.raulshma.jellyplay.core.ui.components.floatingNavClearanceDp
import com.raulshma.jellyplay.core.ui.components.TvSafeSheet
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.raulshma.jellyplay.core.data.repository.DownloadProgress
import com.raulshma.jellyplay.core.model.DownloadItem
import com.raulshma.jellyplay.core.model.DownloadStatus
import com.raulshma.jellyplay.core.model.ResyncCategory
import com.raulshma.jellyplay.core.model.formatBytes
import com.raulshma.jellyplay.core.model.formatEta
import com.raulshma.jellyplay.core.model.formatSpeed
import com.raulshma.jellyplay.core.ui.adaptive.LocalAdaptiveInfo
import com.raulshma.jellyplay.core.ui.adaptive.bottomPadding
import com.raulshma.jellyplay.core.ui.adaptive.contentPadding
import com.raulshma.jellyplay.core.ui.adaptive.itemSpacing
import com.raulshma.jellyplay.core.ui.message.LocalUserMessageBus
import com.raulshma.jellyplay.core.ui.tv.LocalTvMode
import com.raulshma.jellyplay.core.ui.tv.TvGrabInitialFocus
import com.raulshma.jellyplay.core.ui.tv.rememberTvFocusState
import com.raulshma.jellyplay.core.ui.tv.tvFocusGroupRestorer
import com.raulshma.jellyplay.core.ui.tv.tvFocusIndicator
import com.composables.icons.tabler.Tabler
import com.composables.icons.tabler.outline.*
import com.raulshma.jellyplay.core.ui.animation.FadeThroughAnimatedContent
import com.raulshma.jellyplay.core.ui.components.ScreenLoadingState
import com.raulshma.jellyplay.feature.downloads.generated.resources.Res
import com.raulshma.jellyplay.feature.downloads.generated.resources.downloads_action_clear_selection
import com.raulshma.jellyplay.feature.downloads.generated.resources.downloads_suggestions_queued
import com.raulshma.jellyplay.feature.downloads.generated.resources.downloads_action_select_all
import com.raulshma.jellyplay.feature.downloads.generated.resources.downloads_arm_series_armed
import com.raulshma.jellyplay.feature.downloads.generated.resources.downloads_arm_series_title
import com.raulshma.jellyplay.feature.downloads.generated.resources.downloads_armed_series_title
import com.raulshma.jellyplay.feature.downloads.generated.resources.downloads_close
import com.raulshma.jellyplay.feature.downloads.generated.resources.downloads_delete
import com.raulshma.jellyplay.feature.downloads.generated.resources.downloads_deleted_message
import com.raulshma.jellyplay.feature.downloads.generated.resources.downloads_empty_description
import com.raulshma.jellyplay.feature.downloads.generated.resources.downloads_empty_title
import com.raulshma.jellyplay.feature.downloads.generated.resources.downloads_force_resync_action
import com.raulshma.jellyplay.feature.downloads.generated.resources.downloads_force_resync_data_chapters
import com.raulshma.jellyplay.feature.downloads.generated.resources.downloads_force_resync_data_chapters_desc
import com.raulshma.jellyplay.feature.downloads.generated.resources.downloads_force_resync_data_backdrop
import com.raulshma.jellyplay.feature.downloads.generated.resources.downloads_force_resync_data_backdrop_desc
import com.raulshma.jellyplay.feature.downloads.generated.resources.downloads_force_resync_data_header
import com.raulshma.jellyplay.feature.downloads.generated.resources.downloads_force_resync_data_metadata
import com.raulshma.jellyplay.feature.downloads.generated.resources.downloads_force_resync_data_metadata_desc
import com.raulshma.jellyplay.feature.downloads.generated.resources.downloads_force_resync_data_poster
import com.raulshma.jellyplay.feature.downloads.generated.resources.downloads_force_resync_data_poster_desc
import com.raulshma.jellyplay.feature.downloads.generated.resources.downloads_force_resync_data_segments
import com.raulshma.jellyplay.feature.downloads.generated.resources.downloads_force_resync_data_segments_desc
import com.raulshma.jellyplay.feature.downloads.generated.resources.downloads_force_resync_data_subtitles
import com.raulshma.jellyplay.feature.downloads.generated.resources.downloads_force_resync_data_subtitles_desc
import com.raulshma.jellyplay.feature.downloads.generated.resources.downloads_force_resync_data_trickplay
import com.raulshma.jellyplay.feature.downloads.generated.resources.downloads_force_resync_data_trickplay_desc
import com.raulshma.jellyplay.feature.downloads.generated.resources.downloads_force_resync_description
import com.raulshma.jellyplay.feature.downloads.generated.resources.downloads_force_resync_done
import com.raulshma.jellyplay.feature.downloads.generated.resources.downloads_force_resync_empty
import com.raulshma.jellyplay.feature.downloads.generated.resources.downloads_force_resync_in_progress
import com.raulshma.jellyplay.feature.downloads.generated.resources.downloads_force_resync_items_header
import com.raulshma.jellyplay.feature.downloads.generated.resources.downloads_force_resync_no_data
import com.raulshma.jellyplay.feature.downloads.generated.resources.downloads_force_resync_summary
import com.raulshma.jellyplay.feature.downloads.generated.resources.downloads_force_resync_title
import com.raulshma.jellyplay.feature.downloads.generated.resources.downloads_no_items_in_category
import com.raulshma.jellyplay.feature.downloads.generated.resources.downloads_resync_action
import com.raulshma.jellyplay.feature.downloads.generated.resources.downloads_resync_batch_empty
import com.raulshma.jellyplay.feature.downloads.generated.resources.downloads_resync_batch_title
import com.raulshma.jellyplay.feature.downloads.generated.resources.downloads_resync_check_all_cd
import com.raulshma.jellyplay.feature.downloads.generated.resources.downloads_resync_media_changed
import com.raulshma.jellyplay.feature.downloads.generated.resources.downloads_resync_progress
import com.raulshma.jellyplay.feature.downloads.generated.resources.downloads_resync_resync_all
import com.raulshma.jellyplay.feature.downloads.generated.resources.downloads_screen_title
import com.raulshma.jellyplay.feature.downloads.generated.resources.downloads_season_n
import com.raulshma.jellyplay.feature.downloads.generated.resources.downloads_selected_count
import com.raulshma.jellyplay.feature.downloads.sheets.DownloadsResyncSheet
import com.raulshma.jellyplay.feature.downloads.sheets.ForceResyncSheet
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/**
 * Which resync sheet the Downloads screen has open, if any: the resync
 * progress sheet ([Resync], armed by the app-bar resync action after
 * `checkAllForUpdates()`) or the force-resync picker ([ForceResync]). ONE
 * nullable slot behind the former `showResyncSheet` / `showForceResyncSheet`
 * boolean pair — the StateManagementConventions "one of N" encoding. The two
 * sheets were already mutually exclusive on screen (each `if` rendered its
 * own, and the handoff armed the second only after closing the first), but
 * the booleans allowed the combination to be represented; one slot makes the
 * replacement structural — writing [ForceResync] IS closing [Resync], so the
 * former "hide one flag, run the VM clear, show the other" choreography
 * collapses to a single arm write after the same `clearResyncProgress` call.
 * Newest write wins; both sheets' content and the VM commands they invoke are
 * unchanged (the resync/force-resync VM state machine itself is out of scope).
 * (Unrelated to the details module's `ResyncSheet` composable in
 * com/raulshma/jellyplay/feature/details/SyncUpdateBanner.kt — a different
 * surface; this slot is the Downloads screen's vocabulary only.)
 */
internal enum class ResyncSheet { Resync, ForceResync }

@OptIn(ExperimentalMaterial3Api::class, androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun DownloadsScreen(
    onItemClick: (String) -> Unit,
    onPlayOffline: (itemId: String, mediaType: com.raulshma.jellyplay.core.model.MediaType) -> Unit,
    onStreamOffline: (itemId: String) -> Unit,
    onOpenStorageSettings: () -> Unit,
    onBack: () -> Unit,
    viewModel: DownloadsViewModel = koinViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val downloads = uiState.downloads
    // Grouped view model (gh-175): the rendered rows (series/season headers +
    // items) under the active type filter and sort, plus the expansion state
    // the headers read. uiState.downloads stays the flat source of truth for
    // actions; rows only decide what renders and in what order. Null while
    // the first (off-Main) derivation is still in flight.
    val currentRows = viewModel.rows.collectAsStateWithLifecycle(initialValue = null).value
    val listFilter by viewModel.filter.collectAsStateWithLifecycle()
    val listStatusFilter by viewModel.statusFilter.collectAsStateWithLifecycle()
    val listSort by viewModel.sort.collectAsStateWithLifecycle()
    val expandedKeys by viewModel.expandedKeys.collectAsStateWithLifecycle()
    val selectionHintSeen by viewModel.selectionHintSeen.collectAsStateWithLifecycle()
    // Live per-row progress, collected ONCE into a State whose .value is
    // never read at this level. Collecting here subscribes the upstream
    // (that's intended — it keeps the tick hot); only RECOMPOSITION is
    // deferred: just the DOWNLOADING rows' item lambdas read .value below,
    // so a 2 s progress tick re-executes those row scopes alone and this
    // screen body stays put (rows and dialogs now live in DownloadItemRow.kt
    // and DownloadsDialogs.kt; same deferred hot-read pattern as
    // VideoPlayerScreen's ChapterPickerBinder / SleepTimerSheetBinder
    // leaves).
    val progressById = viewModel.progressById.collectAsStateWithLifecycle()
    val networkStatus by com.raulshma.jellyplay.core.ui.components.LocalNetworkStatus.current.collectAsStateWithLifecycle()
    val headerStatus = com.raulshma.jellyplay.core.ui.components.resolveHeaderStatus(
        isLoading = uiState.isLoading,
        hasError = uiState.error != null,
        networkStatus = networkStatus,
    )
    val updatesAvailable by viewModel.resyncActions.updatesAvailable.collectAsStateWithLifecycle()
    val checking by viewModel.resyncActions.checking.collectAsStateWithLifecycle()
    val updateRows by viewModel.resyncActions.updateRows.collectAsStateWithLifecycle(initialValue = emptyList())
    val resyncProgress by viewModel.resyncActions.resyncProgress.collectAsStateWithLifecycle()

    // One-shot delete feedback (screen-forward seam): resolve the texts here,
    // post each emitted message through the app-wide UserMessageBus.
    val bus = LocalUserMessageBus.current
    val deletedText = stringResource(Res.string.downloads_deleted_message)
    val suggestionsQueuedText = stringResource(Res.string.downloads_suggestions_queued)
    val seriesArmedText = stringResource(Res.string.downloads_arm_series_armed)
    LaunchedEffect(bus) {
        viewModel.messages.collect { message ->
            when (message) {
                DownloadsUserMessage.Deleted -> bus.info(deletedText)
                DownloadsUserMessage.SuggestionsQueued -> bus.info(suggestionsQueuedText)
                DownloadsUserMessage.SeriesArmed -> bus.info(seriesArmedText)
                is DownloadsUserMessage.Raw -> bus.error(message.text)
            }
        }
    }

    // Pending delete confirmations live on the ViewModel now — two
    // [ConfirmationHost] machines ([DownloadsViewModel.pendingDelete], single
    // item, and [DownloadsViewModel.pendingBulkDelete], bulk selection) whose
    // synchronous settle arm subsumes this screen's old "confirm write never
    // cleared" screen-held remember{} machines. The dialogs are driven by the
    // hosts via [DownloadsDeleteDialogs] (DownloadsDialogs.kt) at the bottom
    // of this body.
    // Which resync sheet is open (Resync / ForceResync) — ONE slot
    // ([ResyncSheet]; newest write replaces, see its KDoc).
    var activeResyncSheet by remember { mutableStateOf<ResyncSheet?>(null) }
    // The "Arm a series" picker (gh-225 follow-up): open from the entry beside
    // the armed-series section at both render sites; dialog-local query state.
    var showArmSeriesPicker by remember { mutableStateOf(false) }

    val adaptiveInfo = LocalAdaptiveInfo.current
    val isTv = LocalTvMode.current
    // Bottom-pinned action bar must clear the app's floating navigation bar
    // (it paints above screen content at BottomCenter). floatingNavClearanceDp
    // is presence-aware — where no bar is painted (TV/expanded/full-screen)
    // only the system nav-bar inset remains — and the bar's clearFloatingNav
    // ride-up slides it in lockstep with the nav's hide animation.

    val selectionMode = uiState.selectionMode
    val selectedIds = uiState.selectedIds
    // Action-bar admission folded into the pure [DownloadActions] admission
    // table: each control cluster derives ONE available-action set per scope
    // ([availableBulkActions] folds the whole vocabulary in a single pass,
    // reusing [DownloadActions.supports] per action) and reads membership off
    // it — a control exists only when the current selection (or the full
    // visible list, for the global actions) actually contains an item the
    // action admits, so the bars never offer a no-op (e.g. Pause with only
    // paused items selected). Same remember keys as the per-button predicates
    // this replaces.
    val selectedItems = remember(selectionMode, downloads, selectedIds) {
        if (selectionMode) downloads.filter { it.id in selectedIds } else emptyList()
    }
    val selectedBulkActions = remember(downloads, selectedIds) {
        DownloadActions.availableBulkActions(downloads, selectedIds, DownloadActionScope.Selected)
    }
    // Global actions: the app-bar Pause All / Resume All / Cancel All / Retry
    // all failed buttons exist only when the matching status exists in the
    // STATUS FILTER's view (the same visibility rule selectAll applies), and
    // they act on exactly that view's ids — a filter that hides every paused
    // row also hides Resume All, and a click can never touch rows the list
    // isn't showing. Cancel All is destructive, so it confirms first
    // (pendingCancelAll, payload = the visible ids).
    val visibleDownloads = remember(downloads, listStatusFilter) {
        downloads.filter { listStatusFilter.accepts(it) }
    }
    val visibleIds = remember(visibleDownloads) { visibleDownloads.map { it.id } }
    val visibleBulkActions = remember(visibleDownloads) {
        DownloadActions.availableBulkActions(visibleDownloads, emptySet(), DownloadActionScope.All)
    }

    val backgroundColorState = com.raulshma.jellyplay.core.ui.components.rememberScreenBackgroundColorState()

    // TV focus-on-launch: focus the first download row once data arrives so D-pad input lands on
    // content, not the navigation drawer.
    val listFocusRequester = remember { FocusRequester() }
    TvGrabInitialFocus(
        focusRequester = listFocusRequester,
        itemCount = currentRows?.size ?: 0,
        tag = "downloads_init",
    )

    com.raulshma.jellyplay.core.ui.components.JellyPlayScreenScaffold(
        title = stringResource(Res.string.downloads_screen_title),
        onBack = onBack,
        backgroundColorState = backgroundColorState,
        actions = {
            // Global actions (reachable without entering selection mode).
            // Pause All halts every active transfer; Retry all failed
            // re-queues every Failed download. Each is disabled when there's
            // nothing to act on in the filter's view so none offers a no-op,
            // mirroring the selection-bar predicates.
            if (DownloadBulkAction.PAUSE in visibleBulkActions) {
                TvActionIconButton(
                    face = DownloadBulkAction.PAUSE.allFace,
                    onClick = { viewModel.applyBulkActionToIds(DownloadBulkAction.PAUSE, visibleIds) },
                )
            }
            if (DownloadBulkAction.RESUME in visibleBulkActions) {
                TvActionIconButton(
                    face = DownloadBulkAction.RESUME.allFace,
                    onClick = { viewModel.applyBulkActionToIds(DownloadBulkAction.RESUME, visibleIds) },
                )
            }
            if (DownloadBulkAction.CANCEL in visibleBulkActions) {
                TvActionIconButton(
                    face = DownloadBulkAction.CANCEL.allFace,
                    // Cancel All is destructive: confirm over the visible ids
                    // before dispatching (the confirm stays this surface's).
                    onClick = { viewModel.pendingCancelAll.show(visibleIds) },
                )
            }
            if (DownloadBulkAction.RETRY_FAILED in visibleBulkActions) {
                TvActionIconButton(
                    face = DownloadBulkAction.RETRY_FAILED.allFace,
                    onClick = { viewModel.applyBulkActionToIds(DownloadBulkAction.RETRY_FAILED, visibleIds) },
                )
            }
            // Accumulated transfer ring (left of the resync action): one
            // determinate ring over the whole to-download set (landed media
            // stay counted, queued ones estimated) with the batch's percent
            // inside. Hidden while nothing is in flight.
            DownloadsAggregateProgressRing(
                downloads = downloads,
                progressById = viewModel.progressById,
            )
            // Resync action: checks every download for available updates and
            // opens the resync sheet. The badge dot appears when any item is
            // flagged, so the user knows updates are waiting without opening
            // the sheet.
            Box {
                val syncFocus = rememberTvFocusState()
                IconButton(
                    onClick = {
                        viewModel.resyncActions.checkAllForUpdates()
                        activeResyncSheet = ResyncSheet.Resync
                    },
                    modifier = Modifier
                        .then(syncFocus.focusModifier)
                        .tvFocusIndicator(syncFocus, CircleShape),
                ) {
                    if (checking) {
                        JellyPlayCircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                        )
                    } else {
                        Icon(
                            Tabler.Outline.Refresh,
                            contentDescription = stringResource(Res.string.downloads_resync_check_all_cd),
                        )
                    }
                }
                if (updatesAvailable > 0) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .align(Alignment.TopEnd)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.error),
                    )
                }
            }
            com.raulshma.jellyplay.core.ui.components.HeaderStatusIndicator(
                status = headerStatus,
                modifier = Modifier.padding(start = 12.dp),
            )
        },
    ) {
        // "Storage used" (plus the quota bar when a max-download-storage cap
        // is set) rides the live progress tick (bytes accumulate mid-transfer),
        // so it is collected INSIDE this leaf — the screen body above is not
        // invalidated per tick, only this one header. Same `totalStorage > 0`
        // visibility rule the inline Text had.
        DownloadsStorageUsedText(
            totalStorageBytes = viewModel.totalStorageBytes,
            maxStorageBytes = viewModel.maxStorageBytes,
            formatBytes = Long::formatBytes,
            horizontalPadding = adaptiveInfo.contentPadding(isTv),
            onOpenStorageSettings = onOpenStorageSettings,
        )

        if (downloads.isEmpty()) {
            // The section rides ABOVE the empty state: with the list empty,
            // a series whose files were all deleted but whose arm row lives
            // on still needs its un-arm escape hatch (the picker entry rides
            // unconditionally — arming a zero-download series is exactly the
            // flow this screen exists for).
            ArmedSeriesSection(
                armedSeries = viewModel.seriesPolicyActions.armedSeries,
                onOpenPicker = { showArmSeriesPicker = true },
                onUnArm = viewModel.seriesPolicyActions::unArmSeries,
                onReArm = viewModel.seriesPolicyActions::reArmSeries,
                modifier = Modifier
                    .padding(horizontal = adaptiveInfo.contentPadding(isTv))
                    .padding(bottom = 12.dp),
            )
            ScreenEmptyState(
                icon = Tabler.Outline.Download,
                title = stringResource(Res.string.downloads_empty_title),
                description = stringResource(Res.string.downloads_empty_description),
            )
        } else {
            // Type filter (All / Movies / Series) + status filter (All / Active
            // / Completed / Failed, gh-178) + sort menu (gh-175), plus the
            // expand/collapse-all control while the view has series groups.
            DownloadsFilterBar(
                selected = listFilter,
                onSelectFilter = viewModel::setFilter,
                statusFilter = listStatusFilter,
                onSelectStatusFilter = viewModel::setStatusFilter,
                sort = listSort,
                onSelectSort = viewModel::setSort,
                hasGroups = currentRows?.any { it is DownloadListRow.SeriesHeader } == true,
                anyExpanded = expandedKeys.isNotEmpty(),
                onToggleExpandAll = {
                    if (expandedKeys.isEmpty()) viewModel.expandAll() else viewModel.collapseAll()
                },
                modifier = Modifier
                    .padding(horizontal = adaptiveInfo.contentPadding(isTv))
                    .padding(bottom = 4.dp),
            )
            // The rows' three formatters are the shared core-model ByteFormatter
            // extensions, passed as static references — identical across rows,
            // no per-row allocation (the list recomposes on every progress
            // tick / speed sample) and no ViewModel hop (the former
            // DownloadsViewModel forwards are gone).
            val formatBytes = Long::formatBytes
            val formatSpeed = Long::formatSpeed
            val formatEta = ::formatEta
            // Index flagged-update rows by mediaItemId so each list row can
            // render an "update available" dot without a per-row scan. Computed
            // in composable scope (above the LazyColumn) so `remember` is valid.
            val updateIds = remember(updateRows) { updateRows.map { it.id }.toHashSet() }
            // Download-id → media-item-id map so group headers can count the
            // flagged episodes inside them (updateRows are keyed by media item
            // id; header episodeIds are download ids). Only COMPLETED rows
            // enter the map — the same gate the row-level dots apply, so a
            // stale flag on a re-downloading row can't light a header whose
            // rows show no dot.
            val mediaItemIdByDownloadId = remember(downloads) {
                downloads
                    .filter { it.status == DownloadStatus.COMPLETED }
                    .associate { it.id to it.mediaItemId }
            }
            // Download-id → item map for the group headers' transfer controls
            // (gh-178): each header's pause/cancel gate folds its own episode
            // ids through the shared admission table over this map's values.
            val itemById = remember(downloads) { downloads.associateBy { it.id } }
            val headerUpdateCount = remember(updateIds, mediaItemIdByDownloadId) {
                { episodeIds: List<String> ->
                    episodeIds.count { id -> mediaItemIdByDownloadId[id]?.let { it in updateIds } == true }
                }
            }
            // Shared entrance reveal for the whole list — the same fix as
            // MediaDetailBody's LocalDetailEntrance, via the shared
            // [rememberDetailEntrance] + [detailEntrance] pair. ONE Animatable
            // driven once when the list mounts replaces the per-row
            // `mutableStateOf + LaunchedEffect + AnimatedVisibility` triple,
            // which allocated 2 state objects, a coroutine, and an animation
            // node for every scroll-composed row and then recomposed each row
            // twice. Rows read the progress inside the modifier's
            // graphicsLayer lambda (draw phase), so rows composed later during
            // scroll render at the settled 1f immediately — no animation,
            // coroutine, or extra recomposition. Re-mounting this branch
            // (empty -> non-empty) gets a fresh 0f, matching how newly
            // composed rows animated before.
            val entrance = rememberDetailEntrance()
            // One shared body for the armed-series section, rendered ONCE above
            // the Box that switches between the rows list and the category-empty
            // state: "Arm a series" stays reachable while the download list
            // scrolls AND when the active filter matches no rows (the armed list
            // is policy state, not filterable downloads). It also spans the
            // brief first-rows-derivation window — its content is policy state,
            // not download-dependent.
            val armedSection: @Composable (Modifier) -> Unit = { sectionModifier ->
                ArmedSeriesSection(
                    armedSeries = viewModel.seriesPolicyActions.armedSeries,
                    onOpenPicker = { showArmSeriesPicker = true },
                    onUnArm = viewModel.seriesPolicyActions::unArmSeries,
                    onReArm = viewModel.seriesPolicyActions::reArmSeries,
                    modifier = sectionModifier,
                )
            }
            // The armed section and the download list compete for one
            // (non-scrolling) viewport: a section measured against the full
            // incoming height — the armed card alone claims up to its 320 dp
            // cap — starts the list past a short window's bottom edge
            // entirely (a 240 dp-high desktop window renders zero list rows,
            // with nothing to scroll into view). The layout below reserves
            // the list's floor FIRST: the section is measured against the
            // height left after the floor, and the list takes everything the
            // section didn't use, never less than the floor. Windows at or
            // below the two floors' sum can't fund both — there the list's
            // floor yields to the section's own (MinArmedSectionHeight), so
            // the compact armed-rows entry stays tappable.
            SectionAboveReservedList(
                section = {
                    armedSection(
                        Modifier
                            .padding(horizontal = adaptiveInfo.contentPadding(isTv))
                            .padding(bottom = 4.dp),
                    )
                },
                listMinHeight = 120.dp,
                sectionMinHeight = MinArmedSectionHeight,
            ) {
                Box(modifier = Modifier.fillMaxSize()) {
                    val rows = currentRows
                    FadeThroughAnimatedContent(
                        targetState = when {
                            rows == null -> "loading"
                            rows.isEmpty() -> "empty"
                            else -> "content"
                        },
                        label = "downloads",
                    ) { face ->
                    when (face) {
                        "loading" -> {
                            // First (off-Main) rows derivation still in flight:
                            // a real loading face (never the empty state —
                            // an initial emptyList would flash category-empty
                            // while downloads exist).
                            ScreenLoadingState(modifier = Modifier.fillMaxSize())
                        }
                        "empty" -> {
                        // A filter with nothing matching it (e.g. Series while only
                        // movies are downloaded) — category-empty, not the blank
                        // list; the armed section above carries "Arm a series", so
                        // it survives every filter (its armed card still self-hides
                        // at zero rows).
                        ScreenEmptyState(
                            icon = Tabler.Outline.Download,
                            title = stringResource(Res.string.downloads_no_items_in_category),
                        )
                        }
                        else -> {
                        val rows = rows ?: return@FadeThroughAnimatedContent
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxSize()
                                .tvFocusGroupRestorer()
                                .focusRequester(listFocusRequester),
                            contentPadding = PaddingValues(
                                start = adaptiveInfo.contentPadding(isTv),
                                end = adaptiveInfo.contentPadding(isTv),
                                top = 8.dp,
                                // Grow bottom padding while selecting so the action bar
                                // clears the floating nav and doesn't cover the last row.
                                bottom = if (selectionMode) floatingNavClearanceDp + 72.dp else adaptiveInfo.bottomPadding(isTv),
                            ),
                            verticalArrangement = Arrangement.spacedBy(adaptiveInfo.itemSpacing(isTv)),
                        ) {
                            // Long-press hint: shown until the user enters selection
                            // mode for the first time (persisted, so it never
                            // returns) AND never while selecting — the affordance is
                            // discoverable without lingering on every session.
                            item(key = "selection_hint", contentType = "selectionHint") {
                                if (!selectionMode && !selectionHintSeen) {
                                    SelectionHintRow()
                                }
                            }
                            // Ask-mode suggestions (gh-181): the pending
                            // "ask before download" prompts, above every list state
                            // (empty included — answering them is the screen's most
                            // urgent action).
                            item(key = "auto_download_suggestions", contentType = "suggestions") {
                                val suggestionList by viewModel.seriesPolicyActions.suggestions.collectAsStateWithLifecycle()
                                if (suggestionList.isNotEmpty()) {
                                    AutoDownloadSuggestionsCard(
                                        suggestions = suggestionList,
                                        onDownloadAll = {
                                            viewModel.seriesPolicyActions.downloadSuggestions(suggestionList.map { it.episodeId })
                                        },
                                        onDownload = { viewModel.seriesPolicyActions.downloadSuggestions(listOf(it)) },
                                        onDismiss = { viewModel.seriesPolicyActions.dismissSuggestions(listOf(it)) },
                                        modifier = Modifier.padding(bottom = 4.dp),
                                    )
                                }
                            }
                            // The armed-series section rides OUTSIDE this list
                            // (pinned above it) so the "Arm a series" entry stays
                            // reachable while the rows scroll.
                            itemsIndexed(
                                items = rows,
                                key = { _, row -> row.key },
                                contentType = { _, row ->
                                    when (row) {
                                        is DownloadListRow.SeriesHeader -> "seriesHeader"
                                        is DownloadListRow.SeasonHeader -> "seasonHeader"
                                        is DownloadListRow.Item -> "downloadItem"
                                    }
                                },
                            ) { index, row ->
                                // Placement/enter/exit animation for the expand-collapse
                                // reflow: the header slides to its new slot and disclosed
                                // episodes fade in (animateItem's defaults) instead of
                                // snapping. Composition-safe: this runs inside the items
                                // block's LazyItemScope.
                                val placementSpec = lazyPlacementSpec()
                                val entranceModifier = Modifier
                                    .animateItem(placementSpec = placementSpec)
                                    .detailEntrance(
                                        progress = { entrance.value },
                                        slideDivisor = 10f,
                                        itemIndex = index,
                                    )
                                // Group-transfer wiring shared by both header kinds
                                // (gh-178): the header's ids resolved to live items,
                                // then the admission table decides whether pause /
                                // cancel exist for the group (null = never offer a
                                // no-op). Item rows leave all three unset.
                                val header = row as? DownloadListRow.GroupHeader
                                val groupItems = remember(row.key, itemById) {
                                    header?.episodeIds?.mapNotNull(itemById::get).orEmpty()
                                }
                                val onPauseGroup = header?.let {
                                    groupTransferAction(DownloadBulkAction.PAUSE, groupItems, it.episodeIds, viewModel)
                                }
                                val onCancelGroup = header?.let {
                                    groupTransferAction(DownloadBulkAction.CANCEL, groupItems, it.episodeIds, viewModel)
                                }
                                // Collapsed-group aggregate bar: only groups with an
                                // episode in the Active set read the live progress
                                // map here — the same deferred hot-read gate the
                                // in-flight item rows apply — so idle headers never
                                // subscribe and a progress tick re-executes just the
                                // live groups' row scopes. Queued/paused-only groups
                                // light the bar at their (possibly 0%) fraction; the
                                // function itself gates the same way.
                                val groupProgress = header?.let {
                                    if (groupItems.any { item -> item.status in DownloadStatusFilter.ACTIVE_STATUSES }) {
                                        downloadGroupProgressFraction(groupItems, progressById.value)
                                    } else {
                                        null
                                    }
                                }
                                when (row) {
                                    is DownloadListRow.SeriesHeader -> {
                                        DownloadListHeaderRow(
                                            title = row.name,
                                            episodeCount = row.episodeCount,
                                            episodeIds = row.episodeIds,
                                            completedCount = row.completedCount,
                                            totalBytes = row.totalBytes,
                                            groupProgress = groupProgress,
                                            imageUrl = row.imageUrl,
                                            imageBlurHash = row.imageBlurHash,
                                            updateCount = headerUpdateCount(row.episodeIds),
                                            expanded = row.key in expandedKeys,
                                            selectionMode = selectionMode,
                                            selection = groupSelectionState(row.episodeIds, selectedIds),
                                            onToggleExpanded = { viewModel.toggleExpanded(row.key) },
                                            onToggleGroupSelection = { viewModel.toggleGroupSelection(row.episodeIds) },
                                            onPauseGroup = onPauseGroup,
                                            onCancelGroup = onCancelGroup,
                                            onPlayTarget = { viewModel.resolveGroupPlayTarget(row.episodeIds) },
                                            onPlayOffline = onPlayOffline,
                                            modifier = entranceModifier,
                                        )
                                    }
                                    is DownloadListRow.SeasonHeader -> {
                                        DownloadListHeaderRow(
                                            title = row.name?.takeIf(String::isNotBlank)
                                                ?: row.number?.let { stringResource(Res.string.downloads_season_n, it) },
                                            episodeCount = row.episodeCount,
                                            episodeIds = row.episodeIds,
                                            completedCount = row.completedCount,
                                            totalBytes = row.totalBytes,
                                            groupProgress = groupProgress,
                                            updateCount = headerUpdateCount(row.episodeIds),
                                            expanded = row.key in expandedKeys,
                                            selectionMode = selectionMode,
                                            selection = groupSelectionState(row.episodeIds, selectedIds),
                                            onToggleExpanded = { viewModel.toggleExpanded(row.key) },
                                            onToggleGroupSelection = { viewModel.toggleGroupSelection(row.episodeIds) },
                                            onPauseGroup = onPauseGroup,
                                            onCancelGroup = onCancelGroup,
                                            onPlayTarget = { viewModel.resolveGroupPlayTarget(row.episodeIds) },
                                            onPlayOffline = onPlayOffline,
                                            modifier = entranceModifier.padding(start = 28.dp),
                                        )
                                    }
                                    is DownloadListRow.Item -> {
                                        val download = row.download
                                        // Hot read scoped to the only rows that move: just the
                                        // DOWNLOADING rows' lambdas subscribe to the live
                                        // progress map, so a tick re-executes those item
                                        // lambdas only — never the enclosing screen body.
                                        val liveProgress = if (download.status == DownloadStatus.DOWNLOADING) {
                                            progressById.value[download.id]
                                        } else {
                                            null
                                        }
                                        val itemRow: @Composable (Modifier) -> Unit = { rowModifier ->
                                            DownloadItemRow(
                                                // Deferred draw-phase read of the shared entrance
                                                // progress: alpha + a slide of 1/10 of the row
                                                // height reproduce the fadeIn +
                                                // slideInVertically(it / 10) entrance with zero
                                                // per-row state, coroutine, or animation node.
                                                modifier = rowModifier,
                                                item = download,
                                                liveProgress = liveProgress,
                                                formatBytes = formatBytes,
                                                formatSpeed = formatSpeed,
                                                formatEta = formatEta,
                                                selected = download.id in selectedIds,
                                                selectionMode = selectionMode,
                                                hasUpdate = download.status == DownloadStatus.COMPLETED &&
                                                    download.mediaItemId in updateIds,
                                                // Completed downloads open their detail page on tap
                                                // (matching the online experience) rather than auto-playing.
                                                // A distinct Play action is still available in the row.
                                                // Both gates read the module's COMPLETED-is-playable
                                                // fold instead of restating the status check.
                                                onOpenDetail = {
                                                    if (DownloadActions.isPlayable(download)) {
                                                        onItemClick(download.mediaItemId)
                                                    }
                                                },
                                                onPlay = {
                                                    if (DownloadActions.isPlayable(download)) {
                                                        onPlayOffline(download.mediaItemId, download.mediaType)
                                                    }
                                                },
                                                // Stream-instead: offered for completed downloads
                                                // while online — plays the server copy when the
                                                // local file is unwanted (data roaming, a broken
                                                // transfer, preferring the transcoded ladder). The
                                                // COMPLETED half is the module's playable fold; the
                                                // connectivity half stays a call-site (presentation)
                                                // gate.
                                                onStream = if (DownloadActions.isPlayable(download) && networkStatus.hasNetwork) {
                                                    { onStreamOffline(download.mediaItemId) }
                                                } else {
                                                    null
                                                },
                                                // One sink per row: the row dispatches a bare action
                                                // and the screen owns the per-verb policy — DELETE
                                                // confirms through the same dialog the swipe gesture
                                                // uses, everything else dispatches at Item scope.
                                                onAction = { action ->
                                                    when (action) {
                                                        DownloadBulkAction.DELETE -> viewModel.pendingDelete.show(download)
                                                        else -> viewModel.applyBulkAction(action, DownloadActionScope.Item(download.id))
                                                    }
                                                },
                                                onMoveToFront = { viewModel.moveToFront(download) },
                                                onLowerPriority = { viewModel.lowerPriority(download) },
                                                onToggleSelection = { viewModel.toggleSelection(download) },
                                            )
                                        }
                                        // Swipe-to-delete shortcut (touch, outside selection
                                        // mode): reveals the trash background and opens the
                                        // SAME confirm dialog the row's delete action uses —
                                        // the destructive step keeps its confirmation. TV rows
                                        // skip the wrapper (D-pad focus, no touch).
                                        // Disclosed group members sit one indent level in —
                                        // half the season sub-header's 28dp slot, a visible
                                        // nesting cue that doesn't crowd the row — so an
                                        // expanded series reads as a tree, not a flat run of
                                        // lookalike cards.
                                        val rowPlacement = entranceModifier.then(
                                            if (row.insideGroup) Modifier.padding(start = 14.dp) else Modifier,
                                        )
                                        if (!selectionMode && !isTv) {
                                            SwipeActionBox(
                                                onAction = { viewModel.pendingDelete.show(download) },
                                                actionContentDescription = stringResource(Res.string.downloads_delete),
                                                modifier = rowPlacement,
                                                shape = ShapeCache.smooth12,
                                            ) {
                                                itemRow(Modifier)
                                            }
                                        } else {
                                            itemRow(rowPlacement)
                                        }
                                    }
                                }
                            }
                        }
                    }
                    }
                    }

                    // Selection-mode bottom action bar. The shared core/ui shell
                    // (smooth12 / surfaceContainerHigh / shadow 8) with the
                    // downloads-specific cluster slotted in: pause / resume /
                    // cancel lead (each gated on its own membership read off
                    // [selectedBulkActions], the slot contract explicitly allows
                    // ignoring the folded boolean) and the destructive bulk delete
                    // trails. The cluster keeps the bar's plain IconButton chrome —
                    // its own select-all/clear buttons carry no TV focus ring
                    // either, so the faces come from the table while the chrome
                    // stays the bar's.
                    if (selectionMode) {
                        SelectionActionBar(
                            countLabel = stringResource(Res.string.downloads_selected_count, selectedIds.size),
                            selectedCount = selectedIds.size,
                            selectAllLabel = stringResource(Res.string.downloads_action_select_all),
                            clearLabel = stringResource(Res.string.downloads_action_clear_selection),
                            onSelectAll = { viewModel.selectAll() },
                            onClear = { viewModel.clearSelection() },
                            leadingActions = { _ ->
                                CompactIconButton(
                                    onClick = { viewModel.applyBulkAction(DownloadBulkAction.PAUSE, DownloadActionScope.Selected) },
                                    enabled = DownloadBulkAction.PAUSE in selectedBulkActions,
                                ) {
                                    SelectionBarActionIcon(DownloadBulkAction.PAUSE)
                                }
                                CompactIconButton(
                                    onClick = { viewModel.applyBulkAction(DownloadBulkAction.RESUME, DownloadActionScope.Selected) },
                                    enabled = DownloadBulkAction.RESUME in selectedBulkActions,
                                ) {
                                    SelectionBarActionIcon(DownloadBulkAction.RESUME)
                                }
                                CompactIconButton(
                                    onClick = { viewModel.applyBulkAction(DownloadBulkAction.CANCEL, DownloadActionScope.Selected) },
                                    enabled = DownloadBulkAction.CANCEL in selectedBulkActions,
                                ) {
                                    SelectionBarActionIcon(DownloadBulkAction.CANCEL)
                                }
                            },
                            actions = { actionsEnabled ->
                                FilledTonalButton(
                                    onClick = { viewModel.pendingBulkDelete.show(Unit) },
                                    enabled = actionsEnabled,
                                    shape = ShapeCache.smooth12,
                                    contentPadding = ButtonDefaults.TextButtonWithIconContentPadding,
                                    colors = ButtonDefaults.filledTonalButtonColors(
                                        contentColor = MaterialTheme.colorScheme.error,
                                    ),
                                ) {
                                    Icon(Tabler.Outline.Trash, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(stringResource(Res.string.downloads_delete))
                                }
                            },
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp)
                                // Sit above the floating nav (presence-aware
                                // clearance) and slide up in lockstep when the nav
                                // hides itself.
                                .clearFloatingNav(extraBottom = 0.dp),
                        )
                    }
                }
            }
        }
    }

    DownloadsDeleteDialogs(
        viewModel = viewModel,
        selectedItems = selectedItems,
        selectedIds = selectedIds,
    )

    if (activeResyncSheet == ResyncSheet.Resync) {
        DownloadsResyncSheet(
            updateRows = updateRows,
            checking = checking,
            progress = resyncProgress,
            onResyncAll = viewModel.resyncActions::resyncAll,
            onResyncOne = viewModel.resyncActions::resyncOne,
            onForceResync = {
                // Escalation handoff: one slot write replaces the resync
                // sheet with the force picker (the old hide-one-flag-then-
                // show-the-other pair); the VM clear command and its order
                // are unchanged.
                viewModel.resyncActions.clearResyncProgress()
                activeResyncSheet = ResyncSheet.ForceResync
            },
            onDismiss = {
                activeResyncSheet = null
                viewModel.resyncActions.clearResyncProgress()
            },
        )
    }

    if (activeResyncSheet == ResyncSheet.ForceResync) {
        // Candidates resolve straight from the DB on each open (suspend) so the
        // picker offers every eligible downloaded item — not just those inside
        // the UI list's 500-row window, and not an empty set when the sheet is
        // opened before the list flow's first emission.
        var forceResyncCandidates by remember { mutableStateOf<List<ForceResyncCandidate>>(emptyList()) }
        // Keyed on Unit: the enclosing `if` remounts this block on every sheet
        // open, so a sheet-keyed key would be a constant that can never re-fire.
        LaunchedEffect(Unit) {
            forceResyncCandidates = viewModel.resyncActions.forceResyncCandidates()
        }
        ForceResyncSheet(
            candidates = forceResyncCandidates,
            progress = resyncProgress,
            onSync = { ids, options -> viewModel.resyncActions.forceResync(ids, options) },
            onDismiss = {
                activeResyncSheet = null
                viewModel.resyncActions.clearResyncProgress()
            },
        )
    }

    // The manual arm (gh-225 follow-up): search dialog over the library's
    // SERIES items; a pick arms without enqueueing anything. The suspend
    // search rides the policy holder's LibraryFeed seam; query/results are
    // dialog-local state (the sheet's own KDoc).
    if (showArmSeriesPicker) {
        ArmSeriesPickerSheet(
            onSearch = viewModel.seriesPolicyActions::searchArmCandidates,
            onArm = viewModel.seriesPolicyActions::armSeries,
            onDismiss = { showArmSeriesPicker = false },
        )
    }
}

/**
 * The armed-series section (ADR-0015): the [ArmSeriesEntry] picker affordance
 * stacked above — when arm rows exist — the [ArmedSeriesCard]. Armed series
 * survive the empty list (that is the point of ADR-0015): a series whose
 * files were all deleted but whose arm row lives on stays listed with its
 * resolved mode, the un-arm verb and — for a NEVER tombstone row — the
 * re-arm affordance, beside the always-present picker entry (arming a
 * zero-download series is exactly the flow this screen exists for): one
 * "auto-download state" block above the list. Both placements wire
 * [onUnArm]/[onReArm] straight from the policy holder; per-site outer
 * spacing (horizontal content padding, the gap below the section) rides
 * [modifier] — the 4 dp entry→card gap is intrinsic to the section.
 *
 * The placement the section got from [SectionAboveReservedList] is the
 * viewport minus the list's reserved floor, and below
 * [MinUsableArmedRowsHeight] that budget fits the entry and the card's
 * chrome but not one usable row — the pinned card would render its rows
 * region at zero height with the un-arm/re-arm verbs unreachable. There the
 * card swaps for the compact [ArmedRowsSheetEntry], which opens a
 * [TvSafeSheet] hosting the SAME card at sheet height: the rows and their
 * actions stay reachable however little screen the section was granted. At
 * or below the list's floor the layout reserves this fallback footprint
 * ([MinArmedSectionHeight], see [SectionAboveReservedList]) so that grant
 * never collapses to zero. Sufficient budgets keep the card pinned in place,
 * unchanged.
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun ArmedSeriesSection(
    armedSeries: StateFlow<List<ArmedSeriesRow>>,
    onOpenPicker: () -> Unit,
    onUnArm: (String) -> Unit,
    onReArm: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val armedRows by armedSeries.collectAsStateWithLifecycle()
    var showRowsSheet by remember { mutableStateOf(false) }
    BoxWithConstraints(modifier = modifier) {
        // Resolved in the BoxWithConstraints scope itself: the implicit
        // receiver doesn't carry into the nested Column lambda.
        val fitsPinnedCard = maxHeight >= MinUsableArmedRowsHeight
        Column {
            ArmSeriesEntry(onOpen = onOpenPicker)
            if (armedRows.isNotEmpty()) {
                if (fitsPinnedCard) {
                    ArmedSeriesCard(
                        rows = armedRows,
                        onUnArm = onUnArm,
                        onReArm = onReArm,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                } else {
                    ArmedRowsSheetEntry(
                        onOpen = { showRowsSheet = true },
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }
        }
        if (showRowsSheet) {
            // The short-viewport escape hatch: the SAME card (rows, verbs,
            // wiring) at sheet height. It stays open across an action — the
            // rows update in place (a stopped row flips to its re-arm verb).
            TvSafeSheet(
                onDismissRequest = { showRowsSheet = false },
                title = stringResource(Res.string.downloads_armed_series_title),
            ) {
                ArmedSeriesCard(
                    rows = armedRows,
                    onUnArm = onUnArm,
                    onReArm = onReArm,
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
            }
        }
    }
}

/**
 * The armed-series section pinned above the download list, with the list's
 * height floor RESERVED: the section is measured against the viewport minus
 * [listMinHeight] (so the armed card can never push past the reserved zone —
 * its heightIn cap and weighted rows region let it fit any finite budget),
 * and the list is measured against everything the section didn't use, never
 * less than [listMinHeight] — unless the viewport itself is shorter, where
 * the floor yields to [sectionMinHeight] first (the section's escape-hatch
 * entry must stay reachable however short the window — see
 * [ArmedSeriesSection] and [MinArmedSectionHeight]) and then to the window,
 * so neither half ever measures past the incoming height (the rows'
 * short-budget escape lives in the section, see [ArmedSeriesSection]). A
 * plain Column cannot express this split — an unweighted section is measured
 * against the full incoming height (the card overflows the viewport and
 * pushes the list off-screen in short desktop windows), and weighted
 * children carve fixed shares (a short armed list would strand the list's
 * share as a blank band). Both halves stay pinned; the list scrolls within
 * its slice.
 */
@Composable
private fun SectionAboveReservedList(
    section: @Composable () -> Unit,
    listMinHeight: Dp,
    sectionMinHeight: Dp,
    list: @Composable () -> Unit,
) = Layout(content = { section(); list() }) { measurables, constraints ->
    // The section's floor, clamped to the viewport itself: a window shorter
    // than [sectionMinHeight] would otherwise coerce the section's content
    // ABOVE the incoming maxHeight — the child overflows this layout and its
    // bottom clips past the viewport — so there the floor yields to the
    // window.
    val sectionFloor = sectionMinHeight.roundToPx().coerceAtMost(constraints.maxHeight)
    // The list's reserved floor, assigned AFTER the section's floor is set
    // aside: at or below [listMinHeight] the viewport cannot fund both, and
    // the section's compact entry (its short-budget escape hatch) must stay
    // tappable, so the list's floor yields first and the section never
    // measures at zero height.
    val listFloor = listMinHeight.roundToPx()
        .coerceAtMost((constraints.maxHeight - sectionFloor).coerceAtLeast(0))
    val sectionPlaceable = measurables[0].measure(
        Constraints(
            minWidth = constraints.minWidth,
            maxWidth = constraints.maxWidth,
            minHeight = 0,
            // The section's budget: the viewport minus the list's reserved
            // floor — never below the section's own floor (the subtraction
            // above already yielded to it).
            maxHeight = constraints.maxHeight - listFloor,
        ),
    )
    // The list takes the remainder, floored — a short window shrinks the
    // list's floor (the armed section's fallback entry stays tappable)
    // before the section collapses, never the other way around.
    val listHeight = (constraints.maxHeight - sectionPlaceable.height).coerceAtLeast(listFloor)
    val listPlaceable = measurables[1].measure(
        Constraints(
            minWidth = constraints.minWidth,
            maxWidth = constraints.maxWidth,
            minHeight = 0,
            maxHeight = listHeight,
        ),
    )
    layout(constraints.maxWidth, constraints.maxHeight) {
        sectionPlaceable.placeRelative(0, 0)
        listPlaceable.placeRelative(0, sectionPlaceable.height)
    }
}

/**
 * The section budget below which the pinned armed card's weighted rows
 * region collapses under one usable row: the entry button (~40 dp) + the
 * 4 dp gap + the card's chrome (its 12/12 dp padding, header row, spacer)
 * leave nothing for the rows, so past it [ArmedSeriesSection] swaps the
 * card for the sheet entry — the verbs stay reachable through the sheet.
 */
private val MinUsableArmedRowsHeight = 176.dp

/**
 * The armed section's floor in [SectionAboveReservedList] — the fallback
 * footprint the list's floor yields to when the viewport cannot fund both
 * (at or below the 120 dp list floor the pre-reserve math handed the section
 * zero height, measuring [ArmedRowsSheetEntry] untappable): the picker entry
 * (~40 dp) + the 4 dp gap + the compact armed-rows entry (~40 dp) + the
 * section's 4 dp bottom clearance. Above the two floors' sum the yield never
 * bites — the list funds its floor first, unchanged.
 */
private val MinArmedSectionHeight = 88.dp

/**
 * The armed rows' short-viewport entry — the compact affordance that opens
 * the armed-rows sheet, rendered inside [ArmedSeriesSection] in place of the
 * pinned card when the section's budget cannot fit usable rows. The pinned
 * card's idiom: the same TextButton chrome and family icon, the card title
 * as the label.
 */
@Composable
private fun ArmedRowsSheetEntry(
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    TextButton(
        onClick = onOpen,
        modifier = modifier,
    ) {
        Icon(
            Tabler.Outline.Radar,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.width(6.dp))
        Text(stringResource(Res.string.downloads_armed_series_title))
    }
}

/**
 * The armed-series section's "Arm a series" entry (gh-225 follow-up) — the
 * small affordance that opens the picker, rendered inside
 * [ArmedSeriesSection] above the armed card. A compact text button in the
 * suggestion-card's idiom: the same pill-ish chrome, no per-site re-styling.
 */
@Composable
private fun ArmSeriesEntry(
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    TextButton(
        onClick = onOpen,
        modifier = modifier,
    ) {
        Icon(
            Tabler.Outline.Radar,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.width(6.dp))
        Text(stringResource(Res.string.downloads_arm_series_title))
    }
}

/**
 * The [DownloadGroupHeader] wiring shared by the series and season header
 * rows — the branches differ only in title resolution, the season's leading
 * indent, and the series' artwork (season sub-headers stay text-only so the
 * hierarchy reads at a glance); the selection tri-state, update dot, group
 * Play, and group transfer controls are identical. [onPlayTarget] resolves
 * the header's play target (an offline DB read) and is launched off the click
 * path.
 */
@Composable
private fun DownloadListHeaderRow(
    title: String?,
    episodeCount: Int,
    episodeIds: List<String>,
    completedCount: Int,
    totalBytes: Long,
    groupProgress: Float?,
    updateCount: Int,
    expanded: Boolean,
    selectionMode: Boolean,
    selection: ToggleableState,
    onToggleExpanded: () -> Unit,
    onToggleGroupSelection: () -> Unit,
    onPauseGroup: (() -> Unit)?,
    onCancelGroup: (() -> Unit)?,
    onPlayTarget: suspend () -> DownloadItem?,
    onPlayOffline: (itemId: String, mediaType: com.raulshma.jellyplay.core.model.MediaType) -> Unit,
    modifier: Modifier = Modifier,
    imageUrl: String? = null,
    imageBlurHash: String? = null,
) {
    val groupScope = rememberCoroutineScope()
    DownloadGroupHeader(
        title = title,
        episodeCount = episodeCount,
        expanded = expanded,
        selectionMode = selectionMode,
        selection = selection,
        onToggleExpanded = onToggleExpanded,
        onToggleGroupSelection = onToggleGroupSelection,
        completedCount = completedCount,
        totalBytes = totalBytes,
        formatBytes = Long::formatBytes,
        groupProgress = groupProgress,
        updateCount = updateCount,
        imageUrl = imageUrl,
        imageBlurHash = imageBlurHash,
        onPauseGroup = onPauseGroup,
        onCancelGroup = onCancelGroup,
        onPlay = {
            groupScope.launch {
                onPlayTarget()?.let { target -> onPlayOffline(target.mediaItemId, target.mediaType) }
            }
        },
        modifier = modifier,
    )
}

/**
 * The app bar's accumulated-transfer ring (sits left of the resync action):
 * ONE determinate ring reading "% of the total media to download" — the sums
 * span the whole to-download set (landed media stay counted, queued media
 * estimate at the average known size, failed rows leave until retried) while
 * the Active status set (PENDING/QUEUED/DOWNLOADING/PAUSED, the same set the
 * status filter's Active view folds) gates visibility. Hidden entirely while
 * nothing is in flight ([aggregateProgressFraction] yields null). The live
 * byte map is read INSIDE this leaf (the screen's deferred hot-read pattern,
 * same as the storage header) so a 2 s progress tick re-executes this ring
 * alone, never the screen body; the structural list arrives as a parameter
 * that only changes on status transitions.
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun DownloadsAggregateProgressRing(
    downloads: List<DownloadItem>,
    progressById: StateFlow<Map<String, DownloadProgress>>,
    modifier: Modifier = Modifier,
) {
    val liveById by progressById.collectAsStateWithLifecycle()
    val fraction = aggregateProgressFraction(downloads, DownloadStatusFilter.ACTIVE_STATUSES, liveById) ?: return
    val animatedFraction by animateFloatAsState(
        targetValue = fraction,
        animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
        label = "aggregateDownloadProgress",
    )
    Box(
        modifier = modifier.size(36.dp),
        contentAlignment = Alignment.Center,
    ) {
        JellyPlayCircularProgressIndicator(
            progress = { animatedFraction },
            modifier = Modifier.fillMaxSize(),
        )
        Text(
            "${(fraction * 100).toInt()}%",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.primary,
            maxLines = 1,
        )
    }
}

/**
 * The selection bar's leading-action icon at the bar's own 20dp size — the
 * face table's icon + label with none of the TV chrome: the bar's in-shell
 * select-all / clear buttons are plain IconButtons, so this cluster matches
 * them instead of [TvActionIconButton]'s focus ring.
 */
@Composable
private fun SelectionBarActionIcon(action: DownloadBulkAction) {
    val face = action.face
    Icon(
        face.icon,
        contentDescription = stringResource(face.labelRes),
        modifier = Modifier.size(20.dp),
    )
}

/**
 * The group headers' transfer wiring (gh-178): null when no episode in
 * [groupItems] admits [action] (the header hides the button — the same
 * "never offer a no-op" rule the appbar actions apply, folded over the
 * group's own items with the All scope), otherwise a dispatch to the VM's
 * ids-scoped fold over [episodeIds]. A plain function, not a @Composable —
 * the lambda allocation is unconditional either way.
 */
private fun groupTransferAction(
    action: DownloadBulkAction,
    groupItems: List<DownloadItem>,
    episodeIds: List<String>,
    viewModel: DownloadsViewModel,
): (() -> Unit)? {
    if (!DownloadActions.supports(action, groupItems, emptySet(), DownloadActionScope.All)) return null
    return { viewModel.applyBulkActionToIds(action, episodeIds) }
}

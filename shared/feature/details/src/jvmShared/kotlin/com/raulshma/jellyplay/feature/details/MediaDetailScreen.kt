package com.raulshma.jellyplay.feature.details

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import com.raulshma.jellyplay.core.data.download.toSeriesPolicyChoice
import com.raulshma.jellyplay.core.data.util.ImageUrlProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import com.composables.icons.tabler.Tabler
import kotlinx.coroutines.launch
import kotlin.random.Random
import com.composables.icons.tabler.outline.Trash
import com.raulshma.jellyplay.core.designsystem.theme.ArtworkThemeWrapper
import com.raulshma.jellyplay.core.designsystem.theme.rememberIsLightTheme
import com.raulshma.jellyplay.core.model.MediaItem
import com.raulshma.jellyplay.core.model.deeplink.DeepLinkGrammar
import com.raulshma.jellyplay.core.model.formatBytes
import com.raulshma.jellyplay.core.model.MediaType
import com.raulshma.jellyplay.core.model.seriesIdForDetail
import com.raulshma.jellyplay.core.model.seerr.IssueModal
import com.raulshma.jellyplay.core.ui.components.seerr.SeerrIssueReportSheet
import com.raulshma.jellyplay.core.model.MediaQuickActionScope
import com.raulshma.jellyplay.core.model.PendingConfirmation
import com.raulshma.jellyplay.core.model.PlaylistEntry
import com.raulshma.jellyplay.core.model.isAudioType
import com.raulshma.jellyplay.core.model.isVideoType
import com.raulshma.jellyplay.core.model.seerr.SeerrSearchItem
import com.raulshma.jellyplay.core.ui.components.ConfirmDialog
import com.raulshma.jellyplay.core.ui.components.ConfirmState
import com.raulshma.jellyplay.core.ui.components.ConfirmTone
import com.raulshma.jellyplay.core.ui.components.downloads.DeleteDownloadedEpisodesSheet
import com.raulshma.jellyplay.core.ui.components.LocalMediaQuickActionController
import com.raulshma.jellyplay.core.ui.components.QuickActionAdapter
import com.raulshma.jellyplay.core.ui.components.QuickActionIntakeHost
import com.raulshma.jellyplay.core.ui.components.downloads.RefreshMetadataSheet
import com.raulshma.jellyplay.core.ui.components.seerr.SeerrRequestDialog
import com.raulshma.jellyplay.core.ui.components.downloads.SeriesDownloadAutoSection
import com.raulshma.jellyplay.core.ui.components.downloads.SeriesDownloadSheet
import com.raulshma.jellyplay.core.ui.components.TvSafeSheet
import com.raulshma.jellyplay.core.ui.components.downloads.downloadedSeasonSlices
import com.raulshma.jellyplay.core.ui.components.rememberConfirmState
import com.raulshma.jellyplay.core.ui.components.rememberQuickActionIntake
import com.raulshma.jellyplay.core.ui.components.rememberVideoClickHandler
import com.raulshma.jellyplay.core.ui.feedback.SnackbarQueue
import com.raulshma.jellyplay.core.ui.feedback.SnackbarQueueEffect
import com.raulshma.jellyplay.core.ui.navigation.Route
import com.raulshma.jellyplay.core.ui.tv.input.onDpadKey
import com.raulshma.jellyplay.feature.details.generated.resources.Res
import com.raulshma.jellyplay.feature.details.generated.resources.detail_cancel
import com.raulshma.jellyplay.feature.details.generated.resources.detail_cellular_download_message
import com.raulshma.jellyplay.feature.details.generated.resources.detail_cellular_download_title
import com.raulshma.jellyplay.feature.details.generated.resources.detail_delete
import com.raulshma.jellyplay.feature.details.generated.resources.detail_delete_download_message
import com.raulshma.jellyplay.feature.details.generated.resources.detail_delete_download_title
import com.raulshma.jellyplay.feature.details.generated.resources.detail_delete_episode_message
import com.raulshma.jellyplay.feature.details.generated.resources.detail_delete_episode_title
import com.raulshma.jellyplay.feature.details.generated.resources.detail_delete_downloads_title
import com.raulshma.jellyplay.feature.details.generated.resources.detail_download_anyway
import com.raulshma.jellyplay.feature.details.generated.resources.detail_download_series_armed_short
import com.raulshma.jellyplay.feature.details.generated.resources.detail_mark_season_unwatched_confirm_message
import com.raulshma.jellyplay.feature.details.generated.resources.detail_mark_season_unwatched_confirm_title
import com.raulshma.jellyplay.feature.details.generated.resources.detail_mark_season_watched_confirm_message
import com.raulshma.jellyplay.feature.details.generated.resources.detail_mark_season_watched_confirm_title
import com.raulshma.jellyplay.feature.details.generated.resources.detail_mark_series_unwatched_confirm_message
import com.raulshma.jellyplay.feature.details.generated.resources.detail_mark_series_unwatched_confirm_title
import com.raulshma.jellyplay.feature.details.generated.resources.detail_mark_series_watched_confirm_message
import com.raulshma.jellyplay.feature.details.generated.resources.detail_mark_series_watched_confirm_title
import com.raulshma.jellyplay.feature.details.generated.resources.detail_msg_issue_reported
import com.raulshma.jellyplay.feature.details.generated.resources.detail_msg_no_episodes_queued
import com.raulshma.jellyplay.feature.details.generated.resources.detail_msg_watch_party_started
import com.raulshma.jellyplay.feature.details.generated.resources.detail_hidden_confirm_message
import com.raulshma.jellyplay.feature.details.generated.resources.detail_hidden_confirm_snooze
import com.raulshma.jellyplay.feature.details.generated.resources.detail_hidden_confirm_title
import com.raulshma.jellyplay.feature.details.generated.resources.detail_option_disable_spoiler_guard
import com.raulshma.jellyplay.feature.details.generated.resources.detail_option_hide_everywhere
import com.raulshma.jellyplay.feature.details.generated.resources.detail_spoiler_guard_disable_message
import com.raulshma.jellyplay.feature.details.generated.resources.detail_spoiler_guard_disable_snooze
import com.raulshma.jellyplay.feature.details.generated.resources.detail_spoiler_guard_disable_title
import com.raulshma.jellyplay.feature.details.generated.resources.detail_option_split_versions
import com.raulshma.jellyplay.feature.details.generated.resources.detail_playlist_delete
import com.raulshma.jellyplay.feature.details.generated.resources.detail_playlist_delete_confirm
import com.raulshma.jellyplay.feature.details.generated.resources.detail_playlist_delete_downloads_message
import com.raulshma.jellyplay.feature.details.generated.resources.detail_playlist_download_already
import com.raulshma.jellyplay.feature.details.generated.resources.detail_playlist_download_queued
import com.raulshma.jellyplay.feature.details.generated.resources.detail_playlist_download_unavailable
import com.raulshma.jellyplay.feature.details.generated.resources.detail_split_confirm_message
import com.raulshma.jellyplay.feature.details.generated.resources.detail_split_confirm_title
import com.raulshma.jellyplay.feature.details.generated.resources.detail_episodes_queued
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import org.jetbrains.compose.resources.getString
import com.raulshma.jellyplay.core.ui.generated.resources.Res as CoreUiRes
import com.raulshma.jellyplay.core.ui.generated.resources.core_confirm
import com.raulshma.jellyplay.core.ui.generated.resources.core_cancel
import org.jetbrains.compose.resources.pluralStringResource

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun MediaDetailScreen(
    itemId: String,
    onPlayClick: (itemId: String, mediaSourceId: String?, startPosition: Long, subtitleStreamIndex: Int?, audioStreamIndex: Int?) -> Unit,
    onAudioClick: (itemId: String) -> Unit,
    /**
     * Open the book reader for a BOOK item (details screen Read button).
     * The jump pair is the one-shot "Contents" deep-link destination (EPUB
     * href / 0-based PDF page) — nulls for plain Read/Continue.
     */
    onReadClick: (itemId: String, jumpHref: String?, jumpPage: Int?) -> Unit = { _, _, _ -> },
    onItemClick: (itemId: String) -> Unit,
    onPersonClick: (personId: String) -> Unit,
    onNavigateToSeries: (seriesId: String) -> Unit,
    onManageSeries: (seriesId: String) -> Unit = {},
    /** Open Manage Movie (Radarr) for a tracked movie item. */
    onManageMovie: (itemId: String) -> Unit = {},
    onNavigate: (Route) -> Unit = {},
    onEditClick: (itemId: String) -> Unit = {},
    /** Seed for the series download sheet (route deep-link from a card
     * long-press Download on a series). Consumed once the item loads. */
    openDownloadSheetOnEntry: Boolean = false,
    onBack: () -> Unit,
    /**
     * The process-wide playback seams the play funnels read — ONE
     * constructor bundle instead of four mid-body `koinInject` pulls (the
     * constructor convention this screen already follows with [viewModel]):
     * the default resolves the same Koin singles the pulls did, so the
     * navigation wiring is unchanged, and a direct construction hands fakes.
     */
    seams: MediaDetailPlaybackSeams = rememberMediaDetailPlaybackSeams(),
    viewModel: DetailViewModel = koinViewModel(),
) {
    val routeItemId = remember(itemId) { DeepLinkGrammar.canonicalItemId(itemId) }
    // Declared before the load-item effect below so the trailer-dismiss reset
    // can be merged into it (was previously a separate LaunchedEffect(routeItemId)).
    var activeTrailerKey by remember { mutableStateOf<String?>(null) }
    var activePlaylistDialog by remember { mutableStateOf<PlaylistDialogKind?>(null) }
    // Spoiler Guard disable-confirm snooze opt-in — cleared on
    // both confirm and dismiss so a stale check never rides the next ask.
    var spoilerSnoozeChecked by remember { mutableStateOf(false) }
    // Hidden Content hide-confirm snooze opt-in — same clearing rule.
    var hiddenSnoozeChecked by remember { mutableStateOf(false) }

    // The POST_NOTIFICATIONS runtime-flow seam (Android actual fires the
    // Android 13+ system dialog when not granted; desktop is a no-op). The
    // per-series notify toggle's first enable invokes it beside the config
    // write — the MainActivity cold-start prompt pattern, mirrored.
    val requestSeriesNotificationPermission = rememberSeriesNotificationPermissionRequest()

    // Navigation keeps covered entries alive. Only the resumed destination owns
    // the shared theme player and download progress refreshes.
    LifecycleResumeEffect(viewModel) {
        viewModel.onEvent(DetailUiEvent.Resumed)
        onPauseOrDispose { viewModel.onEvent(DetailUiEvent.Paused) }
    }

    LaunchedEffect(routeItemId) {
        viewModel.onEvent(DetailUiEvent.LoadItem(routeItemId))
        // Dismiss any open trailer dialog when navigating to a different item
        // (previously a separate LaunchedEffect(routeItemId) block).
        activeTrailerKey = null
        activePlaylistDialog = null
    }

    // The root's BASE projection: the uiState with the late-landing
    // enrichment leaves (trailers/reviews/similar/franchise/...) pinned to
    // their defaults, deduped on that projection so an enrichment landing no
    // longer re-executes this scope's state-bag construction and the content
    // scaffold below it. The late leaves ride the sub-flow provided to the
    // content tree further down ([LocalDetailLateEnrichments]), leaf-collected
    // where they are consumed (the scroll body's admission fold, the seasons
    // band, the backdrop host).
    // Seed both projections together. Measuring a placeholder list even once
    // clamps a restored scroll index before its poster row can be matched.
    val initial = remember(viewModel, routeItemId) {
        viewModel.uiState.value.takeIf { it.detail?.item?.id == routeItemId } ?: DetailUiState()
    }
    val routeState = remember(viewModel, routeItemId) {
        viewModel.uiState.filter { it.detail == null || it.detail.item.id == routeItemId }
    }
    val uiState by remember(routeState) {
        routeState.map { it.withoutLateEnrichments() }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(remember(initial) { initial.withoutLateEnrichments() })

    // Import pickup: an arrival naming this title's successor
    // redirects the open detail in place.
    LaunchedEffect(uiState.arrSuccessorItemId) {
        val successor = uiState.arrSuccessorItemId
        if (successor != null && successor != routeItemId) {
            onItemClick(successor)
        }
    }
    // Download-lifecycle slice, slim projection: the always-composed
    // root needs only the button spinner + picker + downloaded-ids +
    // cellular-warning fields (they flow into DetailContentState below), so
    // collecting the slim rootState keeps a ~2 s transfer tick — which only
    // moves episodeDownloadProgress — from recomposing this root scope and
    // re-running the ~60-field bag construction. The per-tick map and the
    // sheets read the full state in their own narrow scopes below.
    val downloads by viewModel.downloads.rootState.collectAsStateWithLifecycle()
    // Resync slice: same story — the always-composed freshness banner reads it
    // through the bag; the resync sheet reads the same value.
    val resyncState by viewModel.resync.state.collectAsStateWithLifecycle()
    val detail = uiState.detail
    val canManageSeries by viewModel.canManageSeries.collectAsStateWithLifecycle()
    val preferences by viewModel.preferences.collectAsStateWithLifecycle()
    val uriHandler = LocalUriHandler.current

    val currentItem = detail?.item
    val targetBackdropId = currentItem
        ?.takeIf { it.mediaType == MediaType.EPISODE }?.seriesId
        ?: currentItem?.id
        ?: routeItemId
    // On-entry freshness check (TTL-gated, safe on every entry) — ports the
    // old OfflineDetailScreen auto-fire. Only relevant when there's local
    // content to check (an attached download or a local origin); the sync
    // manager no-ops within the per-item 1h TTL or while offline.
    val hasLocalContent = uiState.detailContext?.download != null || uiState.origin?.isLocal == true
    LaunchedEffect(currentItem?.id, hasLocalContent) {
        if (currentItem != null && hasLocalContent) {
            viewModel.resync.checkForUpdates()
        }
    }
    // Memoized so the URL isn't rebuilt on every recomposition (e.g. on each
    // scroll-derived state change funnelling through ArtworkThemeWrapper).
    // Books have no Backdrop image — the hero (and the cover-tinted theme)
    // source the PRIMARY (cover) art instead. Item-backed ids resolve through
    // the tag-aware resolver (keyed on the ITEM, not its id, so a re-tagged
    // artwork remints the URL); the parent-series leg (episodes render the
    // SERIES backdrop) has no series backdrop tag on MediaImageTags, so it
    // stays the raw untagged getter — same target id as before.
    val backdropUrl = remember(currentItem) {
        when {
            currentItem == null -> viewModel.getBackdropUrl(targetBackdropId)
            currentItem.mediaType == MediaType.BOOK -> viewModel.artwork.poster(currentItem)
            currentItem.mediaType == MediaType.EPISODE ->
                viewModel.getBackdropUrl(currentItem.seriesId ?: currentItem.id)
            else -> viewModel.artwork.backdrop(currentItem)
        }
    }

    val outerIsLightTheme = rememberIsLightTheme()

    // ── Sheet/dialog session. The seven screen-local sheet-visibility flags
    // (series download / refresh-metadata / version picker / split confirm /
    // delete-episodes / resync / download-details) plus their open/dismiss
    // cascades live in the tested [DetailDialogSession] — the series sheet's
    // reset arm alone used to be hand-repeated in three call sites. The
    // hosting `if`s stay below (Compose needs them there); the confirm
    // MACHINES further down ([PendingConfirmation] pair, mark-played
    // [ConfirmState]) stay screen-local — deferred-call machines, not
    // open/close flags. ──
    val dialogSession = remember(viewModel) {
        DetailDialogSession(
            cascades = object : DetailDialogSession.Cascades {
                override fun prepareSeriesDownloadSheet() {
                    viewModel.downloads.loadDownloadedEpisodeIds()
                    viewModel.downloads.prepareDownloadSheetEpisodes()
                }

                override fun resetSeriesDownloadSheetState() {
                    viewModel.downloads.resetDownloadSheetState()
                }

                override fun loadDownloadFileInventory() {
                    viewModel.downloads.loadDownloadFileInventory()
                }

                override fun clearDownloadFileInventory() {
                    viewModel.downloads.clearDownloadFileInventory()
                }

                override fun clearResyncState() {
                    viewModel.resync.clearResyncState()
                }
            },
        )
    }
    /**
     * The version picked in the version picker for the CURRENT item; null =
     * the server's default (first) source. Keyed reset on item change so the
     * pending pick never leaks across items. (The picker's OPEN flag is on
     * [dialogSession]; this is the selection value the play path reads.)
     */
    var selectedVersionId by remember(detail?.item?.id) { mutableStateOf<String?>(null) }

    // Route deep-link: a card long-press Download on a series lands here so
    // the user picks seasons/episodes. Seed the sheet once the detail resolves
    // as a series (the sheet host below also gates on that), re-running when
    // the loaded id changes so the flag survives a slow first load.
    LaunchedEffect(openDownloadSheetOnEntry, detail?.item?.id) {
        if (openDownloadSheetOnEntry && detail?.item?.mediaType == MediaType.SERIES) {
            dialogSession.openSeriesDownloadSheet()
        }
    }
    val snackbarHostState = remember { SnackbarHostState() }
    val screenScope = rememberCoroutineScope()

    // ── Unified-provider action dialog state. Delete / resync /
    // re-download get the same TV/mobile focus, back, and snackbar handling as
    // the existing detail actions. ──
    /**
     * Delete-confirm machines ([PendingConfirmation]). The deletes are
     * fire-and-forget (the VM-owned `OfflineDeleteActions` launches on its own
     * scope and returns immediately), so the machine settles SYNCHRONOUSLY at
     * the confirm tap — `clear()` runs before the handler returns, which makes
     * double-fire structurally impossible and leaves the machine's in-flight
     * guard arm unreachable here (dismiss/confirm are called with
     * `inFlight = false`). Settle arm: an explicit [PendingConfirmation.clear]
     * at confirm, so the pending item never outlives the dialog.
     */
    var pendingDelete by remember { mutableStateOf(PendingConfirmation<PendingDelete>()) }
    /** Pending delete of a downloaded episode from the seasons section. */
    var pendingDeleteEpisode by remember { mutableStateOf(PendingConfirmation<PendingEpisodeDelete>()) }
    /** Pending delete of one downloaded playlist entry (a row's ⋮ "Delete download"). */
    var pendingDeletePlaylistEntry by remember { mutableStateOf(PendingConfirmation<PendingPlaylistEntryDelete>()) }
    /** Pending "Delete downloads" of a downloaded playlist — every entry's download. */
    var pendingDeletePlaylistDownloads by remember { mutableStateOf(PendingConfirmation<PendingPlaylistDownloadsDelete>()) }

    // Series/season mark-played cascades recurse into every episode and clear
    // all resume positions, so they're gated behind a confirm. ONE machine:
    // the shared [ConfirmState] holds the deferred call, and the ONE pending
    // [MarkPlayedConfirmRequest] carries what the dialog must say (scope x
    // direction) - one value covers series/season confirm and the watched
    // mirror.
    val markPlayedConfirm = rememberConfirmState()
    var markPlayedRequest by remember { mutableStateOf<MarkPlayedConfirmRequest?>(null) }

    // The four mark-played callbacks (item/season × watched/unwatched) fold
    // into one remembered dispatcher: [DetailPlayPolicies.dispatchMarkPlayedAction]
    // owns the confirm-vs-direct table over (mediaType × season action) and this
    // lambda only arms the single request value + ViewModel call.
    // mediaType is read fresh at invocation (not captured) so the gate always
    // sees the loaded item's type.
    val dispatchMarkPlayedAction = remember(viewModel, markPlayedConfirm, preferences.confirmMarkPlayed) {
        { isSeasonAction: Boolean, toWatched: Boolean, seasonId: String? ->
            val request = MarkPlayedConfirmRequest(
                scope = if (isSeasonAction) {
                    MarkPlayedConfirmRequest.Scope.Season(requireNotNull(seasonId))
                } else {
                    MarkPlayedConfirmRequest.Scope.Item
                },
                toWatched = toWatched,
                confirm = markPlayedConfirm,
            )
            val confirm: () -> Unit = {
                markPlayedConfirm.request {
                    when (val scope = request.scope) {
                        MarkPlayedConfirmRequest.Scope.Item ->
                            if (toWatched) viewModel.onEvent(DetailUiEvent.MarkPlayed)
                            else viewModel.onEvent(DetailUiEvent.MarkUnplayed)
                        is MarkPlayedConfirmRequest.Scope.Season ->
                            if (toWatched) viewModel.onEvent(DetailUiEvent.MarkSeasonPlayed(scope.seasonId))
                            else viewModel.onEvent(DetailUiEvent.MarkSeasonUnplayed(scope.seasonId))
                    }
                }
                markPlayedRequest = request
            }
            // Direct dispatch: reachable only for item-level marks on
            // movies/episodes with the confirm-mark-played pref off (the
            // season row of the gate always confirms, so the season callbacks
            // never take this branch).
            val action: () -> Unit = {
                if (toWatched) viewModel.onEvent(DetailUiEvent.MarkPlayed)
                else viewModel.onEvent(DetailUiEvent.MarkUnplayed)
            }
            DetailPlayPolicies.dispatchMarkPlayedAction(
                mediaType = uiState.detail?.item?.mediaType,
                isSeasonAction = isSeasonAction,
                confirm = confirm,
                action = action,
                requireConfirmation = preferences.confirmMarkPlayed,
            )
        }
    }

    // Quick actions for row items (related/collection/episode cards) and the
    // TV Menu key on the focused card, on the shared intake (core/ui — see
    // QuickActionIntake). The controller is provided to every
    // PosterCard/EpisodeCard below via CompositionLocal. Download / Remove
    // download ride the same intake as the library grid (#147): a downloaded
    // row card flips the slot to "Remove download". The downloaded set is
    // read through the VM flow's .value at resolve time (not collected) —
    // the sheet re-resolves on every open, so no snapshot churn here.
    val quickActionIntake = rememberQuickActionIntake(
        scope = MediaQuickActionScope.DETAIL,
        includeDownload = true,
        isDownloaded = remember(viewModel) {
            { item: MediaItem -> viewModel.quickActionDownloadedIds.value.contains(item.id) }
        },
        adapter = remember(viewModel, onPlayClick, onItemClick) {
            QuickActionAdapter(
                onPlay = { item ->
                    onPlayClick(
                        item.id,
                        null,
                        item.playbackPositionTicks ?: 0L,
                        viewModel.selectedSubtitleIndex,
                        viewModel.selectedAudioIndex,
                    )
                },
                onOpenDetail = { item -> onItemClick(item.id) },
                onMarkPlayed = { item, played ->
                    viewModel.onEvent(DetailUiEvent.MarkRowItemPlayed(item = item, played = played))
                },
                onDownload = { item ->
                    viewModel.onEvent(DetailUiEvent.DownloadRowItem(item = item, onOpenDetail = onItemClick))
                },
                onRemoveDownload = { item ->
                    viewModel.onEvent(DetailUiEvent.RemoveRowItemDownload(item = item))
                },
            )
        },
    )

    // ── Queued-episodes plural snackbar (see the SeriesDownload branch
    // below) — the core/ui SnackbarQueue. The queue owns the one-at-a-time +
    // FIFO discipline (burst-queued SeriesDownload counts must queue, not
    // overwrite; the head pops only AFTER showSnackbar returns), and the
    // count→text resolution is injected here as a @Composable because CMP's
    // suspend plural resolver is internal. The queue's residual edge — a
    // directly-following DetailMessage.Text can still win the
    // SnackbarHostState mutex before this effect's next frame — is documented
    // and pinned as accepted behaviour on [SnackbarQueue]. ──
    val snackbarQueue = remember { SnackbarQueue<Int>() }
    SnackbarQueueEffect(
        queue = snackbarQueue,
        snackbarHostState = snackbarHostState,
        resolve = { count -> pluralStringResource(Res.plurals.detail_episodes_queued, count, count) },
    )

    // The report modal closes itself on an accepted report; the count bump
    // is its confirmation cue (the holder cannot post a screen message).
    var lastAcceptedReports by remember { mutableStateOf(0) }
    LaunchedEffect(uiState.seerrTitleIssues.acceptedReports) {
        val accepted = uiState.seerrTitleIssues.acceptedReports
        if (accepted > lastAcceptedReports) {
            lastAcceptedReports = accepted
            snackbarHostState.showSnackbar(getString(Res.string.detail_msg_issue_reported))
        }
    }

    LaunchedEffect(Unit) {
        viewModel.messages.collect { message ->
            when (message) {
                is DetailMessage.Text -> snackbarHostState.showSnackbar(message.text)
                is DetailMessage.SeriesDownload -> {
                    // Plain strings resolve via the suspend compose-resources
                    // resolver inside collect (syncplay flow-escape pattern).
                    // The PLURAL cannot: CMP's suspend plural resolver is
                    // internal, so the count is queued in composition-owned
                    // state ([SnackbarQueue]) and rendered above with the
                    // @Composable pluralStringResource, one-at-a-time, FIFO.
                    if (message.error != null) {
                        snackbarHostState.showSnackbar(message.error)
                    } else if (message.queuedCount > 0) {
                        snackbarQueue.enqueue(message.queuedCount)
                    } else {
                        snackbarHostState.showSnackbar(getString(Res.string.detail_msg_no_episodes_queued))
                    }
                }
                is DetailMessage.WatchPartyStarted -> {
                    // Fire-and-forget confirmation; navigation (below) is the
                    // primary feedback. Launched on screenScope so it does not
                    // block the navigate-to-player handoff.
                    screenScope.launch {
                        snackbarHostState.showSnackbar(
                            getString(Res.string.detail_msg_watch_party_started)
                        )
                    }
                    // Open the player, reusing the SAME Route.VideoPlayer builder
                    // the play button uses (DetailsNavigation wires onPlayClick →
                    // Route.VideoPlayer). startPositionTicks = 0 = fresh group
                    // start; the SyncPlayBridge auto-detects the active session.
                    onPlayClick(message.itemId, null, 0L, null, null)
                }
                is DetailMessage.PlaylistItemRemoved -> {
                    screenScope.launch {
                        val result = snackbarHostState.showSnackbar(
                            message = message.text,
                            actionLabel = message.undoLabel,
                            duration = SnackbarDuration.Short,
                        )
                        if (result == SnackbarResult.ActionPerformed) {
                            viewModel.onEvent(DetailUiEvent.RestorePlaylistEntry(message.itemId))
                        }
                    }
                }
                is DetailMessage.PlaylistDeleted -> onBack()
                is DetailMessage.PlaylistDownload -> {
                    // The playlist batch's one snackbar. Plain strings resolve
                    // via the suspend compose-resources resolver (the pattern
                    // above); no plural is involved, so no queue either. The
                    // counts are up to three segments joined by " · " — a zero
                    // count is dropped, so a batch that queued nothing reads
                    // as the already-downloaded count alone.
                    val queued = getString(Res.string.detail_playlist_download_queued, message.queuedCount)
                    val summary = message.error ?: listOfNotNull(
                        queued.takeIf { message.queuedCount > 0 },
                        getString(Res.string.detail_playlist_download_already, message.alreadyDownloaded)
                            .takeIf { message.alreadyDownloaded > 0 },
                        getString(Res.string.detail_playlist_download_unavailable, message.unavailable)
                            .takeIf { message.unavailable > 0 },
                    ).joinToString(" · ").ifEmpty { queued }
                    snackbarHostState.showSnackbar(summary)
                }
            }
        }
    }

    val cellularWarningMb = downloads.cellularDownloadWarningMb
    if (cellularWarningMb != null) {
        ConfirmDialog(
            title = stringResource(Res.string.detail_cellular_download_title),
            message = stringResource(Res.string.detail_cellular_download_message, cellularWarningMb),
            confirmText = stringResource(Res.string.detail_download_anyway),
            dismissText = stringResource(Res.string.detail_cancel),
            tone = ConfirmTone.NEUTRAL,
            onConfirm = { viewModel.downloads.confirmCellularDownload() },
            onDismiss = { viewModel.downloads.dismissCellularDownloadWarning() },
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onDpadKey(
                onMenu = {
                    // TV remote Menu button: open the focused card's quick
                    // actions. The focused card is tracked by the rows via
                    // onFocusedMediaItem; an unfocused Menu propagates — the
                    // only host with the non-consuming contract, hence the
                    // returned flag instead of `true`.
                    quickActionIntake.openFocusedItem()
                },
            ),
    ) {
        ArtworkThemeWrapper(
            imageUrl = backdropUrl,
            dynamicTheming = preferences.theme.dynamicTheming,
            darkTheme = !outerIsLightTheme,
            oledMode = preferences.theme.oledMode,
            colorStyle = preferences.theme.colorStyle,
            accentColorSwatch = preferences.theme.accentColorSwatch,
        ) {
            // Seerr integration state (the data holder's single snapshot,
            // folded into uiState as-is) plus the dialog holder's frozen-at-open
            // item — the render gate for the request dialog below.
            val seerrRequest = uiState.seerrRequest
            val seerrDialogItem by viewModel.seerrRequestDialog.item.collectAsStateWithLifecycle()
            // *arr holders' snapshots — the render gates for the
            // release/add sheets below (target null = closed).
            val arrReleaseSearch by viewModel.itemReleaseSearch.state.collectAsStateWithLifecycle()
            val arrAddState by viewModel.arrAdd.state.collectAsStateWithLifecycle()

            // Seerr card loading state for prefetch animation: one root-level
            // bundle of the callback + loading state; descendant rows read them
            // via the composition locals.
            com.raulshma.jellyplay.core.ui.components.seerr.ProvideSeerrCardPrefetching(
                prefetchDetail = { tmdbId, mediaType, onDone ->
                    viewModel.seerrRequests.prefetchDetails(tmdbId, mediaType, onDone)
                }
            ) {
                val rememberedGetChapterImageUrl = remember(viewModel) {
                    { id: String, index: Int, tag: String? -> viewModel.getChapterImageUrl(id, index, tag) }
                }

                // Series id used by season-episode fetches. Keyed on BOTH the
                // item id and the resolved series id so it recomputes once the
                // detail arrives. Previously this keyed only on `routeItemId`, so on
                // first composition (detail still null) an episode resolved to
                // its own id as the series id — producing wrong/empty season
                // fetches and wasted refetches.
                val seriesIdForSeasons = remember(routeItemId, detail?.item?.seriesId) {
                    detail?.item?.seriesId ?: routeItemId
                }

                // Constructed directly (not via `remember`) — DetailContentState
                // is a @Immutable data class, so Compose structural-equals it for
                // free and `DetailContent` is skipped whenever no field actually
                // changed. The former 22-key `remember` added per-recomposition
                // key-comparison cost and silently drifted whenever a new uiState
                // field was added without updating the key list.
                val state = DetailContentState(
                    core = uiState,
                    itemId = routeItemId,
                    // Resolve the user's last-pinned season for this series from
                    // the projected preferences. An active resume still wins
                    // (decided in SeasonStartResolver); null when nothing is
                    // pinned → prior behaviour.
                    persistedSeasonId = preferences.lastViewedSeasonBySeries[seriesIdForSeasons],
                    selectedVersionId = selectedVersionId,
                    canManageSeries = canManageSeries,
                    preferences = preferences,
                    resyncState = resyncState,
                    downloads = DetailContentState.DownloadsExtras(
                        isDownloading = downloads.isDownloading,
                        isDownloadingSeries = downloads.isDownloadingSeries,
                        isDownloadingPlaylist = downloads.isDownloadingPlaylist,
                        downloadedEpisodeIds = downloads.downloadedEpisodeIds,
                        downloadPicker = downloads.downloadPicker,
                    ),
                )

                // Remembered with no keys: the lambda captures the delegated
                // MutableState itself, so the assignment resolves at invocation
                // and stays correct across recompositions. A fresh lambda per
                // pass would re-key rememberVideoClickHandler — and every
                // bundle downstream that captures its result — each time.
                val onPlayYouTube = remember { { key: String -> activeTrailerKey = key } }
                val onVideoClick = rememberVideoClickHandler(
                    uriHandler = uriHandler,
                    onPlayYouTube = onPlayYouTube,
                )

                // ── Per-concern callback bundles. Each bundle is remembered on
                // exactly the inputs its lambdas capture, so a new capability
                // edits its bundle here + its section file — not a growing flat
                // constructor. Two bundles additionally key on plain local vals
                // their lambdas capture (`detail`, `seriesIdForSeasons`): the
                // former single remember was effectively refreshed every
                // recomposition, and these captures must not go stale now that
                // every bundle key (incl. `onVideoClick`, stable since
                // `onPlayYouTube` was remembered) is stable. Delegated reads
                // (`uiState`, `var … by remember`) resolve at invocation time
                // and need no keys. ──
                // The resolver itself is the stateless core:data single the VM
                // holds — sections tag URLs off the MediaItems they already
                // render; only the chapter getter (coordinates, no id) stays a
                // lambda.
                val artworkCallbacks = remember(viewModel, rememberedGetChapterImageUrl) {
                    ArtworkCallbacks(
                        urls = viewModel.artwork,
                        getChapterImageUrl = rememberedGetChapterImageUrl,
                        // The raw untagged backdrop getter — the parent-series
                        // leg of the content tree's backdrop fold (an id with
                        // no MediaItem in scope). The same read the screen's
                        // own backdropUrl fold makes below.
                        getBackdropUrl = { id -> viewModel.getBackdropUrl(id) },
                        getWideCardBackdropUrl = { id ->
                            viewModel.getBackdropUrl(id, maxWidth = ImageUrlProvider.WIDE_CARD_BACKDROP_WIDTH)
                        },
                    )
                }

                // The process-wide playback seams arrive as ONE constructor
                // bundle ([MediaDetailPlaybackSeams]), hoisted to the screen's
                // signature.
                //
                // Playlist dispatch (Play and Shuffle share it): the offline copy
                // queues only what is on the device, so an undownloaded row never
                // starts playback. [startIndex] is a position in [entries] — the
                // Play set (playlistPlaybackEntries) or its shuffled twin; an
                // index past the end falls back to the first entry that did.
                // The audio queue is the dispatch list's tracks in ITS order
                // ([playlistAudioQueue]): the event carries the tracks
                // themselves, so Shuffle's permutation is the queue and the VM
                // never rebuilds it from the saved list.
                val playPlaylistFrom: (List<PlaylistEntry>, Int) -> Unit = { entries, startIndex ->
                    val start = startIndex.coerceAtMost(entries.lastIndex)
                    if (start >= 0) {
                        val target = entries[start].item
                        if (target.mediaType.isAudioType) {
                            val audioQueue = playlistAudioQueue(entries, start)
                            if (audioQueue != null) {
                                viewModel.onEvent(
                                    DetailUiEvent.PlayPlaylistAudio(
                                        tracks = audioQueue.tracks,
                                        startIndex = audioQueue.startIndex,
                                    ),
                                )
                                onAudioClick(target.id)
                            }
                        } else if (target.mediaType.isVideoType) {
                            seams.videoQueue.clear()
                            entries.drop(start + 1)
                                .map { it.item }
                                .filter { it.mediaType.isVideoType }
                                .forEach { queued ->
                                    seams.videoQueue.enqueueLast(
                                        com.raulshma.jellyplay.core.data.playback.VideoQueueItem(
                                            itemId = queued.id,
                                            title = queued.name,
                                            subtitle = queued.seriesName ?: queued.year?.toString(),
                                            imageUrl = viewModel.artwork.poster(queued),
                                            runTimeTicks = queued.runTimeTicks,
                                        ),
                                    )
                                }
                            onPlayClick(target.id, null, target.playbackPositionTicks ?: 0L, null, null)
                        }
                    }
                }
                val playbackCallbacks = remember(viewModel, seams, onPlayClick, onAudioClick, onReadClick, routeItemId) {
                    PlaybackCallbacks(
                        onPlayClick = { playItemId: String, sourceId: String?, start: Long ->
                            // The play click's whole decision is the pure
                            // [DetailPlaySequencer] fold — the stream
                            // selection ([DetailPlayPolicies.resolveDetailPlayDispatch])
                            // plus the trailer-then-feature sequencing
                            // (with the queue-seeding order its KDoc
                            // documents); this lambda only executes the
                            // returned effects in order.
                            DetailPlaySequencer.sequence(
                                DetailPlaySequencer.DetailPlayContext(
                                    requestedItemId = playItemId,
                                    requestedMediaSourceId = sourceId,
                                    requestedStartPositionTicks = start,
                                    currentItem = uiState.detail?.item,
                                    origin = uiState.origin,
                                    localSubtitleIndex = viewModel.selectedLocalSubtitleIndex,
                                    remoteSubtitleIndex = viewModel.selectedSubtitleIndex,
                                    audioStreamIndex = viewModel.selectedAudioIndex,
                                    // Read live off the VM's flow: the root
                                    // collects the base projection, whose
                                    // trailer leaf is pinned empty — the merged
                                    // list is a late enrichment.
                                    trailers = viewModel.uiState.value.trailers,
                                    // The loaded detail item IS the route id; fall
                                    // back to the raw getter for the pre-load window.
                                    currentItemPosterUrl = uiState.detail?.item
                                        ?.takeIf { it.id == routeItemId }
                                        ?.let { viewModel.artwork.poster(it) }
                                        ?: viewModel.getImageUrl(routeItemId),
                                    playTrailerBeforeMovie = seams.videoPlayerStore.videoPlayer.value.playTrailerBeforeMovie,
                                    isSyncPlayActive = seams.syncPlayManager.isInSyncPlaySession,
                                ),
                            ).forEach { effect ->
                                when (effect) {
                                    is DetailPlaySequencer.DetailPlayEffect.EnqueueNext ->
                                        seams.videoQueue.enqueueNext(effect.item)
                                    is DetailPlaySequencer.DetailPlayEffect.PlaySession -> onPlayClick(
                                        effect.itemId,
                                        effect.mediaSourceId,
                                        effect.startPositionTicks,
                                        effect.subtitleStreamIndex,
                                        effect.audioStreamIndex,
                                    )
                                }
                            }
                        },
                        onPlayChapter = { start ->
                            // Resume the current item at a chapter position. Reuses the
                            // same play path + stream selection as the primary play button
                            // via the shared [DetailPlayPolicies.resolveDetailPlayDispatch]
                            // fold; this lambda only dispatches.
                            val dispatch = DetailPlayPolicies.resolveDetailPlayDispatch(
                                origin = uiState.origin,
                                localSubtitleIndex = viewModel.selectedLocalSubtitleIndex,
                                remoteSubtitleIndex = viewModel.selectedSubtitleIndex,
                                audioStreamIndex = viewModel.selectedAudioIndex,
                            )
                            onPlayClick(
                                routeItemId,
                                null,
                                start,
                                dispatch.subtitleStreamIndex,
                                dispatch.audioStreamIndex,
                            )
                        },
                        onPlayExtra = { extra ->
                            // Play a special feature / extra from the start. An extra is
                            // its own item (trailer / featurette / deleted scene), so it
                            // starts at position 0 and inherits no subtitle/audio selection
                            // from the parent item.
                            onPlayClick(extra.id, null, 0L, null, null)
                        },
                        onAudioClick = { onAudioClick(routeItemId) },
                        onReadClick = { readItemId: String, jumpHref: String?, jumpPage: Int? ->
                            onReadClick(readItemId, jumpHref, jumpPage)
                        },
                        onPlayAlbumTrack = { index: Int -> viewModel.onEvent(DetailUiEvent.PlayAlbum(startIndex = index)) },
                        onSubtitleSelect = { idx: Int? -> viewModel.onEvent(DetailUiEvent.SelectSubtitle(idx)) },
                        onAudioSelect = { idx: Int? -> viewModel.onEvent(DetailUiEvent.SelectAudio(idx)) },
                        onSelectLocalSubtitle = { index -> viewModel.onEvent(DetailUiEvent.SelectLocalSubtitle(index)) },
                        onStartInstantMix = { viewModel.onEvent(DetailUiEvent.StartInstantMix) },
                        onStartRadio = { viewModel.onEvent(DetailUiEvent.StartRadio) },
                        onStartWatchParty = { viewModel.watchParty.startScreenItem() },
                        // "Play (with pre-rolls)": arm the one-shot Cinema
                        // Mode override, then dispatch the current item from
                        // the start through the normal play path — the
                        // session's user-open funnel consumes the override
                        // into LoadRequest.forceCinemaMode and the pipeline's
                        // cinema gate ORs it over the global pref (remaining
                        // vetoes still apply). The stream selection is the
                        // same policy fold, forced via the override record.
                        onPlayWithPrerolls = {
                            seams.cinemaModeOverride.arm()
                            val dispatch = DetailPlayPolicies.resolveDetailPlayDispatch(
                                origin = uiState.origin,
                                localSubtitleIndex = viewModel.selectedLocalSubtitleIndex,
                                remoteSubtitleIndex = viewModel.selectedSubtitleIndex,
                                audioStreamIndex = viewModel.selectedAudioIndex,
                                forceCinemaMode = true,
                            )
                            onPlayClick(
                                routeItemId,
                                null,
                                0L,
                                dispatch.subtitleStreamIndex,
                                dispatch.audioStreamIndex,
                            )
                        },
                        onOpenVersionPicker = { dialogSession.openVersionPicker() },
                        // "Play collection in order": start at the FIRST
                        // UNWATCHED member (franchisePlayOrder — plain in-order
                        // when every member is watched or user data is absent)
                        // and append the members AFTER it to the manual queue
                        // (VideoQueueController.enqueueLast, queue-first
                        // semantics; suppressed under SyncPlay by the player's
                        // advance routing — VideoQueueController's own contract).
                        // The start rides the raw onPlayClick path (not the
                        // detail-dispatch wrapper): the target is another item,
                        // so the current item's stream selections must not
                        // carry over (the onPlayExtra precedent).
                        onPlayCollectionInOrder = { collection ->
                            franchisePlayOrder(collection.members)?.let { order ->
                                order.queuedTail.forEach { member ->
                                    seams.videoQueue.enqueueLast(
                                        com.raulshma.jellyplay.core.data.playback.VideoQueueItem(
                                            itemId = member.id,
                                            title = member.name,
                                            subtitle = member.seriesName ?: member.year?.toString(),
                                            imageUrl = viewModel.artwork.poster(member),
                                            runTimeTicks = member.runTimeTicks,
                                        ),
                                    )
                                }
                                onPlayClick(order.start.id, null, 0L, null, null)
                            }
                        },
                        onPlayPlaylist = { requestedIndex ->
                            // The requested position is one in the FULL saved list: an
                            // entry that did not make the queue (undownloaded, or
                            // of an unplayable type) falls back to the first that did.
                            val state = viewModel.uiState.value
                            val allEntries = state.playlistState.entries
                            val entries = playlistPlaybackEntries(
                                entries = allEntries,
                                isLocal = state.origin?.isLocal == true,
                                downloadedIds = viewModel.quickActionDownloadedIds.value,
                            )
                            val startIndex = entries.indexOfFirst { it === allEntries.getOrNull(requestedIndex) }
                                .coerceAtLeast(0)
                            playPlaylistFrom(entries, startIndex)
                        },
                        onShufflePlaylist = {
                            val state = viewModel.uiState.value
                            playPlaylistFrom(
                                shuffledPlaylistPlaybackEntries(
                                    entries = state.playlistState.entries,
                                    isLocal = state.origin?.isLocal == true,
                                    downloadedIds = viewModel.quickActionDownloadedIds.value,
                                    random = Random.Default,
                                ),
                                0,
                            )
                        },
                    )
                }

                val downloadCallbacks = remember(viewModel, routeItemId, detail) {
                    DownloadCallbacks(
                        onDownloadClick = { viewModel.downloads.startDownload() },
                        onOpenDownloadPicker = { viewModel.downloads.openDownloadPicker() },
                        onDismissDownloadPicker = { viewModel.downloads.dismissDownloadPicker() },
                        onPendingQualityChange = { viewModel.downloads.setPendingQuality(it) },
                        onPendingSubtitleSelectionChange = { viewModel.downloads.setPendingSubtitleSelection(it) },
                        onDownloadSeriesClick = { dialogSession.openSeriesDownloadSheet() },
                        onDeleteDownload = {
                            val target = detail?.item
                            val isEpisode = target?.mediaType == MediaType.EPISODE
                            pendingDelete = pendingDelete.hold(
                                PendingDelete(
                                    itemId = target?.id ?: routeItemId,
                                    name = target?.name ?: "",
                                    sizeBytes = uiState.detailContext?.download?.totalSizeBytes ?: 0L,
                                    isEpisode = isEpisode,
                                ),
                            )
                        },
                        onDeleteDownloadedEpisodes = { dialogSession.openDeleteEpisodesSheet() },
                        // The sheet reads the swept entry list and the downloaded
                        // set live from state; the helper seeds quality at open
                        // and estimates what is swept now AND every page that
                        // lands while the sheet stays open.
                        onOpenPlaylistDownload = {
                            viewModel.downloads.openPlaylistDownloadSheet(
                                entries = viewModel.uiState.value.playlistState.entries,
                                liveEntries = viewModel.uiState
                                    .map { it.playlistState.entries }
                                    .distinctUntilChanged(),
                            )
                        },
                        onDeletePlaylistDownloads = {
                            val target = detail?.item
                            pendingDeletePlaylistDownloads = pendingDeletePlaylistDownloads.hold(
                                PendingPlaylistDownloadsDelete(
                                    playlistId = target?.id ?: routeItemId,
                                    name = target?.name ?: "",
                                ),
                            )
                        },
                        onDeleteEpisode = { episodeId ->
                            val ep = uiState.episodes.values.flatten().firstOrNull { it.id == episodeId }
                            pendingDeleteEpisode = pendingDeleteEpisode.hold(
                                PendingEpisodeDelete(
                                    episodeId = episodeId,
                                    name = ep?.name ?: "",
                                ),
                            )
                        },
                        onOpenResync = { dialogSession.openResyncSheet() },
                        onOpenDownloadDetails = {
                            // Load the on-disk inventory (media + sidecars) before showing
                            // the sheet so sizes are fresh; it re-reads on every open.
                            dialogSession.openDownloadDetailsSheet()
                        },
                    )
                }

                val seasonsCallbacks = remember(viewModel, seriesIdForSeasons, dispatchMarkPlayedAction, uiState.sonarrServersResolved, uiState.detail) {
                    SeasonsCallbacks(
                        onSeasonSelected = { seasonId: String ->
                            viewModel.onEvent(
                                DetailUiEvent.LoadEpisodesForSeason(seriesId = seriesIdForSeasons, seasonId = seasonId),
                            )
                        },
                        onSeasonPinned = { seasonId: String ->
                            viewModel.onEvent(
                                DetailUiEvent.SetLastViewedSeason(seriesId = seriesIdForSeasons, seasonId = seasonId),
                            )
                        },
                        onEpisodesDescendingChange = { descending: Boolean ->
                            viewModel.onEvent(DetailUiEvent.SetEpisodesDescending(descending))
                        },
                        onCompactEpisodeListChange = { enabled: Boolean ->
                            viewModel.onEvent(DetailUiEvent.SetCompactEpisodeList(enabled))
                        },
                        onMarkSeasonPlayed = { seasonId -> dispatchMarkPlayedAction(true, true, seasonId) },
                        onMarkSeasonUnplayed = { seasonId -> dispatchMarkPlayedAction(true, false, seasonId) },
                        // The season eye-menu's release search (Sonarr resolved).
                        canSearchSeasonReleases = uiState.sonarrServersResolved,
                        onSearchSeasonReleases = { seasonNumber ->
                            val loaded = uiState.detail
                            if (loaded != null) {
                                viewModel.onEvent(
                                    DetailUiEvent.OpenItemReleaseSearch(
                                        com.raulshma.jellyplay.core.model.arr.ArrReleaseTarget(
                                            kind = com.raulshma.jellyplay.core.model.arr.ArrServiceKind.SONARR,
                                            title = loaded.item.name.orEmpty(),
                                            tvdbId = loaded.providerIds["tvdb"]?.toIntOrNull(),
                                            seriesId = seriesIdForSeasons,
                                            seasonNumber = seasonNumber,
                                        ),
                                    ),
                                )
                            }
                        },
                    )
                }

                // Leaving Soon ⋮ state: the hoisted tag entry's
                // Leaving fact gates Keep/Postpone; Mark/Request ride the
                // repository gate (silent no-op when unconfigured).
                val leavingSoonEntry = uiState.detail?.item?.let { currentItem ->
                    com.raulshma.jellyplay.core.ui.components.LocalMediaTags.current.entryFor(currentItem)?.leaving
                }
                val userDataCallbacks = remember(
                    viewModel,
                    dispatchMarkPlayedAction,
                    uiState.spoilerGuardEnabled,
                    uiState.spoilerGuardToggleAvailable,
                    uiState.hiddenContentEnabled,
                    uiState.hiddenToggleAvailable,
                    leavingSoonEntry,
                ) {
                    UserDataCallbacks(
                        onToggleFavorite = { viewModel.onEvent(DetailUiEvent.ToggleFavorite) },
                        // dispatchMarkPlayedAction(isSeasonAction, toWatched, seasonId)
                        onMarkPlayed = { dispatchMarkPlayedAction(false, true, null) },
                        onMarkUnplayed = { dispatchMarkPlayedAction(false, false, null) },
                        onHideFromNextUp = { viewModel.onEvent(DetailUiEvent.HideFromNextUp) },
                        onShowFromNextUp = { viewModel.onEvent(DetailUiEvent.ShowFromNextUp) },
                        onHideFromContinueWatching = { viewModel.onEvent(DetailUiEvent.HideFromContinueWatching) },
                        onShowFromContinueWatching = { viewModel.onEvent(DetailUiEvent.ShowFromContinueWatching) },
                        spoilerGuardEnabled = uiState.spoilerGuardEnabled,
                        canToggleSpoilerGuard = uiState.spoilerGuardToggleAvailable,
                        onToggleSpoilerGuard = { viewModel.onEvent(DetailUiEvent.ToggleSpoilerGuard) },
                        hiddenContentEnabled = uiState.hiddenContentEnabled,
                        canToggleHiddenContent = uiState.hiddenToggleAvailable,
                        onToggleHiddenContent = { viewModel.onEvent(DetailUiEvent.ToggleHiddenContent) },
                        leavingSoonEntry = leavingSoonEntry,
                        leavingSoonActionsAvailable = uiState.detail?.item?.mediaType == com.raulshma.jellyplay.core.model.MediaType.MOVIE ||
                            uiState.detail?.item?.mediaType == com.raulshma.jellyplay.core.model.MediaType.SERIES,
                        onKeepLeavingSoon = { viewModel.onEvent(DetailUiEvent.KeepLeavingSoon) },
                        onPostponeLeavingSoon = { viewModel.onEvent(DetailUiEvent.PostponeLeavingSoon) },
                        onMarkLeavingSoon = { viewModel.onEvent(DetailUiEvent.MarkLeavingSoon) },
                        onRequestLeavingSoonRemoval = { viewModel.onEvent(DetailUiEvent.RequestLeavingSoonRemoval) },
                        onShowDetailUpNext = { viewModel.onEvent(DetailUiEvent.SetShowDetailUpNext(enabled = true)) },
                        onHideDetailUpNext = { viewModel.onEvent(DetailUiEvent.SetShowDetailUpNext(enabled = false)) },
                        onHideFranchiseRow = { collectionId ->
                            viewModel.onEvent(DetailUiEvent.HideFranchiseRow(collectionId))
                        },
                        // The config write routes through the VM; the
                        // POST_NOTIFICATIONS runtime prompt (first enable on
                        // Android 13+, the MainActivity cold-start pattern)
                        // fires beside it via the platform seam. Desktop —
                        // where the surfaces are hidden — never reaches this.
                        onToggleSeriesNotifications = { enabled ->
                            viewModel.onEvent(DetailUiEvent.SetSeriesNotifications(enabled))
                            if (enabled) requestSeriesNotificationPermission()
                        },
                    )
                }

                val seerrCallbacks = remember(viewModel, onVideoClick) {
                    SeerrCallbacks(
                        onSeerrRequest = { item: SeerrSearchItem ->
                            viewModel.seerrRequestDialog.open(item)
                        },
                        onVideoClick = onVideoClick,
                        onReportIssue = { viewModel.onEvent(DetailUiEvent.OpenIssueReport) },
                    )
                }

                // *arr item-menu openers: targets are built from the
                // loaded detail at tap time (the holder resolves episode/
                // season series-tvdb ids from the parent series id).
                val arrCallbacks = remember(viewModel) {
                    ArrCallbacks(
                        onAddToArr = {
                            viewModel.uiState.value.detail?.let { loaded ->
                                arrAddTargetOf(loaded)?.let { target ->
                                    viewModel.onEvent(DetailUiEvent.OpenArrAdd(target))
                                }
                            }
                        },
                        onSearchReleases = {
                            viewModel.uiState.value.detail?.let { loaded ->
                                arrReleaseTargetOf(loaded)?.let { target ->
                                    viewModel.onEvent(DetailUiEvent.OpenItemReleaseSearch(target))
                                }
                            }
                        },
                        onLoadTitleStatus = {
                            viewModel.onEvent(DetailUiEvent.LoadArrTitleStatus)
                        },
                    )
                }

                val addToCallbacks = remember(viewModel) {
                    AddToCallbacks(
                        onAddToPlaylist = { viewModel.playlists.openPicker() },
                        onAddToCollection = { viewModel.collections.openPicker() },
                    )
                }

                val navigationCallbacks = remember(
                    onItemClick, onPersonClick, onNavigateToSeries, onNavigate, onEditClick,
                    onManageSeries, onManageMovie, onBack, routeItemId,
                ) {
                    NavigationCallbacks(
                        onBack = onBack,
                        onNavigate = onNavigate,
                        onItemClick = onItemClick,
                        onPersonClick = onPersonClick,
                        onSeeAllCast = {
                            onNavigate(com.raulshma.jellyplay.core.ui.navigation.Route.CastAndCrew(routeItemId))
                        },
                        onNavigateToSeries = onNavigateToSeries,
                        onManageSeries = { onManageSeries(routeItemId) },
                        onManageMovie = { onManageMovie(routeItemId) },
                        onOpenVideoBookmarks = {
                            onNavigate(com.raulshma.jellyplay.core.ui.navigation.Route.VideoBookmarks)
                        },
                        onEditClick = { onEditClick(routeItemId) },
                    )
                }

                val screenCallbacks = remember(viewModel, routeItemId, quickActionIntake) {
                    ScreenCallbacks(
                        onRetry = { viewModel.onEvent(DetailUiEvent.LoadItem(routeItemId)) },
                        onRefresh = { viewModel.onEvent(DetailUiEvent.ForceRefresh) },
                        onMediaQuickActions = { item -> quickActionIntake.controller.show(item) },
                        onFocusedMediaItem = { item -> quickActionIntake.tvFocusedItem = item },
                        onToggleThemeMusicMuted = { muted ->
                            viewModel.onEvent(DetailUiEvent.SetThemeMusicMuted(muted))
                        },
                    )
                }

                val metadataCallbacks = remember(viewModel) {
                    MetadataCallbacks(
                        onRefreshMetadata = { dialogSession.openRefreshMetadataSheet() },
                        onIdentify = { viewModel.metadataAdmin.openIdentifyScreenItem() },
                        onOpenMergeVersions = { viewModel.metadataAdmin.openMergeVersions() },
                        onSplitVersions = { dialogSession.openSplitConfirm() },
                    )
                }

                val playlistCallbacks = remember(viewModel, playbackCallbacks) {
                    PlaylistCallbacks(
                        onRetry = { viewModel.onEvent(DetailUiEvent.RetryPlaylistEntries) },
                        onPlayEntry = { index -> playbackCallbacks.onPlayPlaylist(index) },
                        onMoveUp = { entry ->
                            val idx = viewModel.uiState.value.playlistState.entries
                                .indexOfFirst { it.playlistItemId == entry.playlistItemId }
                            if (idx > 0) viewModel.onEvent(DetailUiEvent.MovePlaylistEntry(entry, idx - 1))
                        },
                        onMoveDown = { entry ->
                            val entries = viewModel.uiState.value.playlistState.entries
                            val idx = entries.indexOfFirst { it.playlistItemId == entry.playlistItemId }
                            if (idx != -1 && idx < entries.lastIndex) {
                                viewModel.onEvent(DetailUiEvent.MovePlaylistEntry(entry, idx + 1))
                            }
                        },
                        // The drag handle's persist: the row lands at the index it
                        // was dropped on in the list it was dragged in.
                        onMoveEntry = { entry, newIndex ->
                            viewModel.onEvent(DetailUiEvent.MovePlaylistEntry(entry, newIndex))
                        },
                        onRemoveEntry = { entry -> viewModel.onEvent(DetailUiEvent.RemovePlaylistEntry(entry)) },
                        // One entry on its own: a plain item download (never the
                        // offline copy), and the confirm for one entry's delete.
                        onDownloadEntry = { entry ->
                            viewModel.onEvent(
                                DetailUiEvent.DownloadRowItem(item = entry.item, onOpenDetail = onItemClick),
                            )
                        },
                        onDeleteEntryDownload = { entry ->
                            pendingDeletePlaylistEntry = pendingDeletePlaylistEntry.hold(
                                PendingPlaylistEntryDelete(itemId = entry.item.id, name = entry.item.name),
                            )
                        },
                        onOpenRenameDialog = { activePlaylistDialog = PlaylistDialogKind.RENAME },
                        onOpenDeleteDialog = { activePlaylistDialog = PlaylistDialogKind.DELETE_CONFIRM },
                    )
                }

                val callbacks = remember(
                    artworkCallbacks,
                    playbackCallbacks,
                    downloadCallbacks,
                    seasonsCallbacks,
                    userDataCallbacks,
                    seerrCallbacks,
                    addToCallbacks,
                    navigationCallbacks,
                    screenCallbacks,
                    metadataCallbacks,
                    playlistCallbacks,
                    arrCallbacks,
                ) {
                    DetailContentCallbacks(
                        artwork = artworkCallbacks,
                        playback = playbackCallbacks,
                        download = downloadCallbacks,
                        seasons = seasonsCallbacks,
                        userData = userDataCallbacks,
                        seerr = seerrCallbacks,
                        addTo = addToCallbacks,
                        navigation = navigationCallbacks,
                        screen = screenCallbacks,
                        metadata = metadataCallbacks,
                        playlist = playlistCallbacks,
                        arr = arrCallbacks,
                    )
                }

                val availableStorageProvider = remember(viewModel) {
                    val provider: suspend (Boolean) -> Long = { isAudio: Boolean ->
                        viewModel.getAvailableStorageReading(isAudio).availableBytes
                    }
                    provider
                }

                // The per-tick episodeDownloadProgress map is collected in
                // the narrow provider scope below — the only root-scope reader
                // of the full download state — so a ~2 s transfer tick
                // recomposes the provider plus the local's read-tracked rows,
                // never this scope's DetailContentState construction.
                EpisodeDownloadProgressProvider(viewModel.downloads.state) {
                    CompositionLocalProvider(
                        LocalMediaQuickActionController provides quickActionIntake.controller,
                        // The current item's live download row rides the flow
                        // local (not DetailContentState — see the local's KDoc):
                        // providing the flow object is stable, and only the leaf
                        // that reads the value (the ⋮ options-menu builder)
                        // collects it, so a ~2 s transfer tick never re-executes
                        // the DetailContentState construction above.
                        LocalActiveDownloadFlow provides
                            remember(routeItemId) { viewModel.downloads.downloadFlow(routeItemId) },
                        // The device's downloaded-item ids (the flow, not the
                        // value — same placement rule as above): the playlist
                        // rows' marker and verbs, the ⋮ menu's delete entry and
                        // the action row's offline play gate collect it.
                        LocalDownloadedItemIds provides viewModel.quickActionDownloadedIds,
                        // The late-landing enrichment sub-flow (see the local's
                        // KDoc): the scroll body collects it for the merged
                        // admission/render view and the backdrop host
                        // leaf-collects its two late reads — never this root.
                        LocalInitialDetailEnrichments provides remember(initial) { initial.lateEnrichments() },
                        LocalDetailLateEnrichments provides remember(routeState) {
                            routeState
                                .map { it.lateEnrichments() }
                                .distinctUntilChanged()
                        },
                    ) {
                        DetailContent(
                            state = state,
                            callbacks = callbacks,
                            availableStorageProvider = availableStorageProvider,
                            // The process-wide playback seams ride the screen's
                            // one bundle down to the content tree (the queue
                            // seeding + SyncPlay veto reads) — no mid-body
                            // koinInject pulls below the screen signature.
                            seams = seams,
                        )
                    }
                }

                // Seerr request dialog — the dialog holder owns the open
                // cascade and the dismiss ordering; the screen only gates the
                // render on its frozen-at-open item.
                seerrDialogItem?.let { item ->
                    SeerrRequestDialog(
                        item = item,
                        snapshot = seerrRequest,
                        onConfirm = { (serverId, profileId, rootFolder, tags, seasons, tvdbId) ->
                            viewModel.seerrRequests.requestMedia(item, seasons, serverId, profileId, rootFolder, tags, tvdbId)
                        },
                        onDismiss = { viewModel.seerrRequestDialog.dismiss() },
                    )
                }

                // *arr sheets — the item-menu release search (the
                // core:ui sheet the queue screen shares) and the Add sheet,
                // both gated on their holder's frozen-at-open target.
                arrReleaseSearch.target?.let { target ->
                    com.raulshma.jellyplay.core.ui.components.arr.ReleaseSearchSheet(
                        subtitle = target.title,
                        sheet = arrReleaseSearch.sheet,
                        onDismiss = { viewModel.itemReleaseSearch.dismiss() },
                        onSearchAgain = { viewModel.itemReleaseSearch.searchAgain() },
                        onSortSelected = { viewModel.itemReleaseSearch.selectSort(it) },
                        onToggleInfo = { viewModel.itemReleaseSearch.toggleInfo(it) },
                        onRequestGrab = { viewModel.itemReleaseSearch.requestGrab(it) },
                        onDismissGrabDialog = { viewModel.itemReleaseSearch.dismissGrabDialog() },
                        onConfirmGrab = { viewModel.itemReleaseSearch.confirmGrab() },
                        onDismissGrabError = { viewModel.itemReleaseSearch.dismissGrabError() },
                    )
                }
                arrAddState.target?.let {
                    ArrAddSheet(
                        state = arrAddState,
                        holder = viewModel.arrAdd,
                    )
                }

                // Seerr report-issue modal — hosted off the holder's single
                // modal slot (reports/form, or one report's thread).
                val titleIssues = uiState.seerrTitleIssues
                if (titleIssues.modal != IssueModal.Closed) {
                    val loadedItem = uiState.detail?.item
                    SeerrIssueReportSheet(
                        state = titleIssues,
                        title = loadedItem?.name.orEmpty(),
                        isTv = loadedItem?.mediaType == MediaType.SERIES ||
                            loadedItem?.mediaType == MediaType.SEASON ||
                            loadedItem?.mediaType == MediaType.EPISODE,
                        onReport = { type, season, episode, message ->
                            viewModel.onEvent(DetailUiEvent.SubmitIssueReport(type, season, episode, message))
                        },
                        onOpenIssue = { viewModel.onEvent(DetailUiEvent.OpenIssueThread(it)) },
                        onComment = { viewModel.onEvent(DetailUiEvent.CommentOnIssue(it)) },
                        onSetOpen = { viewModel.onEvent(DetailUiEvent.SetIssueOpen(it)) },
                        onSetOpenWithComment = { open, comment ->
                            viewModel.onEvent(DetailUiEvent.SetIssueOpen(open, comment))
                        },
                        onRetry = { viewModel.onEvent(DetailUiEvent.OpenIssueReport) },
                        onRetryThread = { viewModel.onEvent(DetailUiEvent.RetryIssueThread) },
                        onDismiss = { viewModel.onEvent(DetailUiEvent.DismissIssueReport) },
                        defaultSeason = loadedItem?.seasonNumber ?: 0,
                        defaultEpisode = loadedItem?.episodeNumber ?: 0,
                    )
                }
            } // CompositionLocalProvider
        }

        // ── Add-to-Playlist sheet + create dialog. State is collected from the
        // owning helper at the composition site that reads it — a closed sheet
        // composes nothing and the content core never sees a playlist tick. ──
        val playlistState by viewModel.playlists.state.collectAsStateWithLifecycle()
        if (playlistState.showPicker && detail != null) {
            val playlistSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
            TvSafeSheet(
                onDismissRequest = { viewModel.playlists.dismissPicker() },
                sheetState = playlistSheetState,
            ) {
                AddToPlaylistSheet(
                    playlists = playlistState.targets,
                    isLoading = playlistState.isLoadingTargets,
                    isAdding = playlistState.isAdding,
                    onWatchLater = { viewModel.watchLater.addToWatchLater() },
                    onPick = { playlist -> viewModel.playlists.addTo(playlist) },
                    onCreateNew = { viewModel.playlists.openCreateDialog() },
                    onDismiss = { viewModel.playlists.dismissPicker() },
                )
            }
        }

        if (playlistState.showCreateDialog) {
            CreatePlaylistDialog(
                isLoading = playlistState.isAdding,
                onConfirm = { name, overview ->
                    viewModel.playlists.createAndAdd(name, overview)
                },
                onDismiss = { viewModel.playlists.dismissCreateDialog() },
            )
        }

        // ── Playlist download sheet (entry checklist + quality + lazy estimate).
        // The sheet collects the full download state itself while open; the
        // swept entry list and the downloaded-id set arrive live so a page
        // landing after the open joins the checklist; the list's own "still
        // reading" read gates Confirm until the sweep is final. ──
        if (detail?.item?.mediaType == MediaType.PLAYLIST) {
            val sheetDownloads by viewModel.downloads.state.collectAsStateWithLifecycle()
            val sheetDownloadedIds by viewModel.quickActionDownloadedIds.collectAsStateWithLifecycle()
            val sheet = sheetDownloads.playlistSheet
            if (sheet.visible) {
                val entries = uiState.playlistState.entries
                PlaylistDownloadSheet(
                    entries = entries,
                    sweepIncomplete = uiState.playlistState.hasMore,
                    downloadedIds = sheetDownloadedIds,
                    sheet = sheet,
                    availableStorageProvider = { isAudio -> viewModel.getAvailableStorageReading(isAudio) },
                    posterUrl = { item -> viewModel.artwork.poster(item, maxWidth = 300) },
                    onToggle = viewModel.downloads::togglePlaylistEntry,
                    onSelectAll = viewModel.downloads::selectAllPlaylistEntries,
                    onDeselectAll = { viewModel.downloads.deselectAllPlaylistEntries(entries) },
                    onQualityChange = viewModel.downloads::setPlaylistSheetQuality,
                    onConfirm = {
                        viewModel.downloads.confirmPlaylistDownload(entries, sheetDownloadedIds)
                    },
                    onDismiss = { viewModel.downloads.dismissPlaylistDownloadSheet() },
                )
            }
        }

        // ── Add-to-Collection sheet + create dialog (the same
        // AddToTargetActions module with the collection adapter). ──
        val collectionState by viewModel.collections.state.collectAsStateWithLifecycle()
        if (collectionState.showPicker && detail != null) {
            val collectionSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
            TvSafeSheet(
                onDismissRequest = { viewModel.collections.dismissPicker() },
                sheetState = collectionSheetState,
            ) {
                AddToCollectionSheet(
                    collections = collectionState.targets,
                    isLoading = collectionState.isLoadingTargets,
                    isAdding = collectionState.isAdding,
                    onPick = { collection -> viewModel.collections.addTo(collection) },
                    onCreateNew = { viewModel.collections.openCreateDialog() },
                    onDismiss = { viewModel.collections.dismissPicker() },
                )
            }
        }

        if (collectionState.showCreateDialog) {
            CreateCollectionDialog(
                isLoading = collectionState.isAdding,
                onConfirm = { name ->
                    viewModel.collections.createAndAdd(name)
                },
                onDismiss = { viewModel.collections.dismissCreateDialog() },
            )
        }

        val detailItem = detail?.item
        // A SEASON or EPISODE page hosts the same sheet over its parent
        // series' catalogue (session.seriesId resolves through the same
        // fold), so the ⋮ "Download Series" entry offered there actually
        // opens. The predicate is the fold itself — no second hand-spelling
        // of the series-scoped types.
        if (dialogSession.showSeriesDownloadSheet && detailItem?.seriesIdForDetail != null) {
            val downloadSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
            // Sheet-scoped full-state collect — these fields ride the
            // sheet cache, not the slim root projection; this subscription
            // lives only while the sheet is composed.
            val sheetDownloads by viewModel.downloads.state.collectAsStateWithLifecycle()
            // Seed the policy chips from the series' stored override (the
            // open reset put them on Default; the stored value wins once the
            // read lands).
            LaunchedEffect(detailItem.id) {
                dialogSession.seedSeriesDownloadPolicy(viewModel.downloads.seriesPolicy())
            }
            TvSafeSheet(
                onDismissRequest = { dialogSession.dismissSeriesDownloadSheet() },
                sheetState = downloadSheetState,
            ) {
                // The explicit arm-without-enqueueing row (gh-225 follow-up)
                // rides the sheet's auto-download slot, inside its
                // collapsed-by-default disclosure section — not a card
                // stacked above the sheet header. Wired like this block's
                // other sheet callbacks (the lifecycle helper directly —
                // the callback bundles are remembered in the content-tree
                // scope above and not visible at the sheet host).
                // State-aware: once the arm write lands the row flips to
                // its non-interactive confirmation state (seriesArmed), so
                // a repeat click can't re-post the armed toast, and the
                // collapsed section summary switches to the armed short
                // label.
                val seriesArmed by viewModel.downloads.seriesArmed.collectAsStateWithLifecycle()
                SeriesDownloadSheet(
                    seasons = uiState.seasons,
                    episodes = sheetDownloads.downloadSheetEpisodes,
                    loadingSeasons = sheetDownloads.downloadSheetLoadingSeasons,
                    downloadedEpisodeIds = sheetDownloads.downloadedEpisodeIds,
                    onLoadEpisodes = { seasonId ->
                        viewModel.downloads.loadDownloadSheetEpisodes(seasonId)
                    },
                    isDownloading = sheetDownloads.isDownloadingSeries,
                    selectedPolicy = dialogSession.seriesDownloadPolicy,
                    onPolicySelect = { dialogSession.selectSeriesDownloadPolicy(it) },
                    autoSection = SeriesDownloadAutoSection(
                        content = {
                            SeriesArmActionRow(
                                // Arm + chip re-seed: once the write lands the stored row
                                // (a flipped tombstone reads Default again — the sentinel
                                // is never a chip) re-seeds the sheet's policy selection,
                                // so a confirm AFTER arming rides the refreshed choice
                                // instead of the stale chip the sheet opened with. The
                                // selection only moves through this arm action or an
                                // explicit chip tap — never on its own.
                                onArm = {
                                    viewModel.downloads.armSeries {
                                        dialogSession.seedSeriesDownloadPolicy(viewModel.downloads.seriesPolicy())
                                    }
                                },
                                armed = seriesArmed,
                            )
                        },
                        summary = if (seriesArmed) {
                            stringResource(Res.string.detail_download_series_armed_short)
                        } else {
                            null
                        },
                    ),
                    onDownload = { selectedEpisodes, policy ->
                        val nonEmpty = selectedEpisodes.filter { it.value.isNotEmpty() }
                        dialogSession.seriesDownloadConfirmed {
                            viewModel.downloads.downloadSeries(nonEmpty, policy.toSeriesPolicyChoice())
                        }
                    },
                    onDismiss = { dialogSession.dismissSeriesDownloadSheet() },
                )
            }
        }

        // ── Identify sheet (⋮ menu). State lives in the VM's metadataAdmin
        // helper; a successful apply bumps appliedCount → reload the item so
        // the screen reflects the server-replaced metadata. ──
        val identifyState by viewModel.metadataAdmin.identifyState.collectAsStateWithLifecycle()
        LaunchedEffect(identifyState.appliedCount) {
            if (identifyState.appliedCount > 0) {
                viewModel.onEvent(DetailUiEvent.ForceRefresh)
            }
        }
        identifyState.query?.let {
            IdentifySheet(
                state = identifyState,
                onQueryChange = viewModel.metadataAdmin::updateIdentifyQuery,
                onSearch = { viewModel.metadataAdmin.searchIdentify() },
                onApply = { result, replaceImages -> viewModel.metadataAdmin.applyIdentify(result, replaceImages) },
                onDismiss = { viewModel.metadataAdmin.dismissIdentify() },
            )
        }

        // ── Version picker (chevron beside Play / ⋮ menu → Version). A pure
        // UI selection: the pick rides the screen-local state until the next
        // Play dispatch. ──
        if (dialogSession.showVersionPicker && detail != null) {
            VersionPickerSheet(
                detail = detail,
                selectedSourceId = selectedVersionId,
                onSelect = { sourceId -> selectedVersionId = sourceId },
                onDismiss = { dialogSession.dismissVersionPicker() },
            )
        }

        // ── Merge versions sheet (⋮ menu, admin). State lives in the
        // metadataAdmin helper like Identify; a successful merge/split bumps
        // mutationCount → reload the item so the screen reflects the
        // server-side library mutation. ──
        val mergeState by viewModel.metadataAdmin.mergeState.collectAsStateWithLifecycle()
        if (mergeState.candidates != null) {
            MergeVersionsSheet(
                candidates = mergeState.candidates.orEmpty(),
                isLoading = mergeState.isLoading,
                isMerging = mergeState.isMerging,
                onMerge = { candidateIds -> viewModel.metadataAdmin.mergeVersions(candidateIds) },
                onDismiss = { viewModel.metadataAdmin.dismissMergeVersions() },
            )
        }
        LaunchedEffect(viewModel.metadataAdmin.mutationCount.collectAsStateWithLifecycle().value) {
            if (viewModel.metadataAdmin.mutationCount.value > 0) {
                viewModel.onEvent(DetailUiEvent.ForceRefresh)
            }
        }

        // ── Spoiler Guard disable confirm: turning protection off
        // asks first, with the 15-minute snooze opt-in beside the copy. ──
        if (uiState.spoilerDisableConfirmPending) {
            ConfirmDialog(
                title = stringResource(Res.string.detail_spoiler_guard_disable_title),
                message = stringResource(Res.string.detail_spoiler_guard_disable_message),
                confirmText = stringResource(Res.string.detail_option_disable_spoiler_guard),
                dismissText = stringResource(CoreUiRes.string.core_cancel),
                onConfirm = {
                    val snooze = spoilerSnoozeChecked
                    spoilerSnoozeChecked = false
                    viewModel.onEvent(DetailUiEvent.ConfirmSpoilerDisable(snooze = snooze))
                },
                onDismiss = {
                    spoilerSnoozeChecked = false
                    viewModel.onEvent(DetailUiEvent.DismissSpoilerDisable)
                },
                content = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            checked = spoilerSnoozeChecked,
                            onCheckedChange = { spoilerSnoozeChecked = it },
                        )
                        Text(
                            text = stringResource(Res.string.detail_spoiler_guard_disable_snooze),
                            modifier = Modifier.padding(start = 8.dp),
                        )
                    }
                },
            )
        }

        // ── Hidden Content hide confirm: hiding everywhere asks
        // first, with the 15-minute snooze opt-in beside the copy. ──
        if (uiState.hiddenHideConfirmPending) {
            ConfirmDialog(
                title = stringResource(Res.string.detail_hidden_confirm_title),
                message = stringResource(Res.string.detail_hidden_confirm_message),
                confirmText = stringResource(Res.string.detail_option_hide_everywhere),
                dismissText = stringResource(CoreUiRes.string.core_cancel),
                onConfirm = {
                    val snooze = hiddenSnoozeChecked
                    hiddenSnoozeChecked = false
                    viewModel.onEvent(DetailUiEvent.ConfirmHiddenHide(snooze = snooze))
                },
                onDismiss = {
                    hiddenSnoozeChecked = false
                    viewModel.onEvent(DetailUiEvent.DismissHiddenHide)
                },
                content = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            checked = hiddenSnoozeChecked,
                            onCheckedChange = { hiddenSnoozeChecked = it },
                        )
                        Text(
                            text = stringResource(Res.string.detail_hidden_confirm_snooze),
                            modifier = Modifier.padding(start = 8.dp),
                        )
                    }
                },
            )
        }

        // ── Split versions confirm (⋮ menu, admin). Splitting dissolves the
        // merged entry server-side — strong-confirm before firing. ──
        if (dialogSession.showSplitConfirm && detailItem != null) {
            ConfirmDialog(
                title = stringResource(Res.string.detail_split_confirm_title),
                message = stringResource(Res.string.detail_split_confirm_message),
                confirmText = stringResource(Res.string.detail_option_split_versions),
                dismissText = stringResource(CoreUiRes.string.core_cancel),
                onConfirm = {
                    dialogSession.splitConfirmed { viewModel.metadataAdmin.splitScreenItem() }
                },
                onDismiss = { dialogSession.dismissSplitConfirm() },
            )
        }

        if (detailItem != null) {
            when (activePlaylistDialog) {
                PlaylistDialogKind.RENAME -> {
                    RenamePlaylistDialog(
                        initialName = detailItem.name,
                        initialOverview = detailItem.overview.orEmpty(),
                        isLoading = uiState.playlistState.isMutating,
                        onConfirm = { name, overview ->
                            activePlaylistDialog = null
                            viewModel.onEvent(DetailUiEvent.RenamePlaylist(name, overview))
                        },
                        onDismiss = { activePlaylistDialog = null },
                    )
                }

                PlaylistDialogKind.DELETE_CONFIRM -> {
                    ConfirmDialog(
                        title = stringResource(Res.string.detail_playlist_delete),
                        message = stringResource(Res.string.detail_playlist_delete_confirm, detailItem.name),
                        confirmText = stringResource(Res.string.detail_delete),
                        dismissText = stringResource(CoreUiRes.string.core_cancel),
                        tone = ConfirmTone.DESTRUCTIVE,
                        confirmEnabled = !uiState.playlistState.isMutating,
                        onConfirm = {
                            activePlaylistDialog = null
                            viewModel.onEvent(DetailUiEvent.DeletePlaylist)
                        },
                        onDismiss = { activePlaylistDialog = null },
                    )
                }

                null -> Unit
            }
        }

        // ── "Refresh metadata" mode sheet (⋮ menu). The sheet body is shared
        // with the metadata editor (core/ui); the write itself runs through
        // the VM's MetadataAdminActions helper (admin-gated entry above). ──
        if (dialogSession.showRefreshMetadataSheet && detailItem != null) {
            RefreshMetadataSheet(
                itemName = detailItem.name.orEmpty(),
                onConfirm = { option ->
                    dialogSession.refreshMetadataConfirmed {
                        viewModel.metadataAdmin.refreshScreenItem(option)
                    }
                },
                onDismiss = { dialogSession.dismissRefreshMetadataSheet() },
            )
        }

        // ── Series batch-delete sheet. Replaces the old
        // OfflineSeriesScreen trash flow: multi-select downloaded episodes /
        // whole seasons / the entire series, then route through the merged
        // DetailViewModel offline-delete methods (which collapse a fully-
        // selected season into a single deleteOfflineSeason transaction). ──
        if (dialogSession.showDeleteEpisodesSheet && detailItem?.mediaType == MediaType.SERIES) {
            // For a LOCAL origin every episode in the snapshot is downloaded;
            // the sheet treats each listed episode as deletable. The shared
            // derivation drops seasons that carry no episodes so the sheet
            // renders no empty rows.
            val downloadedSlices = remember(uiState.seasons, uiState.episodes) {
                downloadedSeasonSlices(seasons = uiState.seasons, episodesBySeason = uiState.episodes)
            }
            val totalSizeBytes = uiState.detailContext?.seriesAggregate?.totalSizeBytes ?: 0L
            val downloadedEpisodeCount = remember(uiState.detailContext, downloadedSlices) {
                uiState.detailContext?.seriesAggregate?.downloadedEpisodeCount
                    ?: downloadedSlices.episodesBySeason.values.sumOf { it.size }
            }
            val deleteSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
            TvSafeSheet(
                onDismissRequest = { dialogSession.dismissDeleteEpisodesSheet() },
                sheetState = deleteSheetState,
            ) {
                DeleteDownloadedEpisodesSheet(
                    seasons = downloadedSlices.seasons,
                    episodes = downloadedSlices.episodesBySeason,
                    totalSizeBytes = totalSizeBytes,
                    episodeSizeBytes = uiState.detailContext?.seriesAggregate?.episodeSizeBytes ?: emptyMap(),
                    onDelete = { episodeIds ->
                        dialogSession.dismissDeleteEpisodesSheet()
                        viewModel.offline.deleteOfflineEpisodes(episodeIds.toList())
                        // If every downloaded episode was selected there's nothing
                        // left to show — pop back to where the user came from.
                        if (episodeIds.size >= downloadedEpisodeCount) {
                            onBack()
                        }
                    },
                    onDeleteEntireSeries = {
                        dialogSession.dismissDeleteEpisodesSheet()
                        viewModel.offline.deleteOfflineSeries(routeItemId)
                        onBack()
                    },
                    onDismiss = { dialogSession.dismissDeleteEpisodesSheet() },
                )
            }
        }

        com.raulshma.jellyplay.core.ui.components.JellyPlaySnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 80.dp),
        )

        // Mark-played confirm (series-wide or one season): watched vs
        // unwatched and series vs season differ only in verb/message, both
        // derived from the ONE pending request.
        val request = markPlayedRequest
        if (request != null && request.confirm.isVisible) {
            val isSeason = request.scope is MarkPlayedConfirmRequest.Scope.Season
            val toWatched = request.toWatched
            val title = stringResource(
                when {
                    isSeason && toWatched -> Res.string.detail_mark_season_watched_confirm_title
                    isSeason -> Res.string.detail_mark_season_unwatched_confirm_title
                    toWatched -> Res.string.detail_mark_series_watched_confirm_title
                    else -> Res.string.detail_mark_series_unwatched_confirm_title
                },
            )
            val message = stringResource(
                when {
                    isSeason && toWatched -> Res.string.detail_mark_season_watched_confirm_message
                    isSeason -> Res.string.detail_mark_season_unwatched_confirm_message
                    toWatched -> Res.string.detail_mark_series_watched_confirm_message
                    else -> Res.string.detail_mark_series_unwatched_confirm_message
                },
            )
            request.confirm.ConfirmDialog(
                title = title,
                message = message,
                confirmText = stringResource(CoreUiRes.string.core_confirm),
                dismissText = stringResource(CoreUiRes.string.core_cancel),
            )
        }

        activeTrailerKey?.let { key ->
            InlineTrailerDialog(
                videoKey = key,
                onDismiss = { activeTrailerKey = null },
            )
        }

        // Long-press / TV-Menu quick actions for row cards — the shared
        // intake hosts the sheet AND the remove-download confirm (removal
        // only ever deletes the local download; the server copy is
        // untouched).
        QuickActionIntakeHost(quickActionIntake)

        // ── Unified-provider delete confirmation. ──
        // Single item: deletes the current item's attached download. Episode: a
        // downloaded episode from the seasons section. Both route through the
        // merged DetailViewModel offline-delete methods.
        pendingDelete.item?.let { target ->
            ConfirmDialog(
                title = stringResource(Res.string.detail_delete_download_title),
                message = stringResource(
                    Res.string.detail_delete_download_message,
                    target.name,
                    target.sizeBytes.formatBytes(),
                ),
                confirmText = stringResource(Res.string.detail_delete),
                dismissText = stringResource(Res.string.detail_cancel),
                icon = Tabler.Outline.Trash,
                tone = ConfirmTone.DESTRUCTIVE,
                onConfirm = {
                    val item = pendingDelete.confirm(inFlight = false) ?: return@ConfirmDialog
                    viewModel.offline.deleteOfflineItem(item.itemId)
                    pendingDelete = pendingDelete.clear()
                    // A LOCAL origin has nothing left once its only download is
                    // removed — pop back instead of stranding the user on an
                    // empty detail (matches the series batch-delete behavior).
                    if (uiState.origin?.isLocal == true) onBack()
                },
                onDismiss = { pendingDelete = pendingDelete.dismiss(inFlight = false) },
            )
        }
        pendingDeleteEpisode.item?.let { ep ->
            ConfirmDialog(
                title = stringResource(Res.string.detail_delete_episode_title),
                message = stringResource(Res.string.detail_delete_episode_message, ep.name),
                confirmText = stringResource(Res.string.detail_delete),
                dismissText = stringResource(Res.string.detail_cancel),
                icon = Tabler.Outline.Trash,
                tone = ConfirmTone.DESTRUCTIVE,
                onConfirm = {
                    val item = pendingDeleteEpisode.confirm(inFlight = false) ?: return@ConfirmDialog
                    viewModel.offline.deleteOfflineEpisode(item.episodeId)
                    pendingDeleteEpisode = pendingDeleteEpisode.clear()
                },
                onDismiss = { pendingDeleteEpisode = pendingDeleteEpisode.dismiss(inFlight = false) },
            )
        }
        // One playlist entry's download — a row's ⋮ "Delete download", from the
        // server's playlist or the offline copy alike.
        pendingDeletePlaylistEntry.item?.let { entry ->
            ConfirmDialog(
                title = stringResource(Res.string.detail_delete_download_title),
                message = stringResource(Res.string.detail_delete_episode_message, entry.name),
                confirmText = stringResource(Res.string.detail_delete),
                dismissText = stringResource(Res.string.detail_cancel),
                icon = Tabler.Outline.Trash,
                tone = ConfirmTone.DESTRUCTIVE,
                onConfirm = {
                    val item = pendingDeletePlaylistEntry.confirm(inFlight = false) ?: return@ConfirmDialog
                    // Read BEFORE the delete lands: on the offline copy the
                    // playlist leaves with its last downloaded entry's download
                    // (the orphan hygiene), so pop back instead of stranding the
                    // user on a detail that no longer exists.
                    val wasLastDownloadedEntry = uiState.origin?.isLocal == true &&
                        uiState.playlistState.entries.count { it.item.id in viewModel.quickActionDownloadedIds.value } == 1
                    viewModel.offline.deleteOfflineItem(item.itemId)
                    pendingDeletePlaylistEntry = pendingDeletePlaylistEntry.clear()
                    if (wasLastDownloadedEntry) onBack()
                },
                onDismiss = { pendingDeletePlaylistEntry = pendingDeletePlaylistEntry.dismiss(inFlight = false) },
            )
        }
        // Every entry's download of a downloaded playlist (its ⋮ "Delete
        // downloads") — the copy goes with the last one.
        pendingDeletePlaylistDownloads.item?.let { playlist ->
            ConfirmDialog(
                title = stringResource(Res.string.detail_delete_downloads_title),
                message = stringResource(Res.string.detail_playlist_delete_downloads_message, playlist.name),
                confirmText = stringResource(Res.string.detail_delete),
                dismissText = stringResource(Res.string.detail_cancel),
                icon = Tabler.Outline.Trash,
                tone = ConfirmTone.DESTRUCTIVE,
                onConfirm = {
                    val item = pendingDeletePlaylistDownloads.confirm(inFlight = false) ?: return@ConfirmDialog
                    viewModel.offline.deleteOfflinePlaylist(item.playlistId)
                    pendingDeletePlaylistDownloads = pendingDeletePlaylistDownloads.clear()
                    // Same reason as above: an offline copy has nothing left
                    // once its entries' downloads are gone.
                    if (uiState.origin?.isLocal == true) onBack()
                },
                onDismiss = { pendingDeletePlaylistDownloads = pendingDeletePlaylistDownloads.dismiss(inFlight = false) },
            )
        }

        // ── Resync bottom sheet. Lists what changed and offers a
        // resync / re-download action with live status. ──
        if (dialogSession.showResyncSheet) {
            ResyncSheet(
                syncState = uiState.detailContext?.syncState,
                resyncState = resyncState,
                onResync = { viewModel.resync.resync() },
                onRedownloadMedia = { viewModel.resync.redownloadMedia() },
                onDismiss = { dialogSession.dismissResyncSheet() },
            )
        }

        // ── Full download-details bottom sheet. Consolidates the attached
        // download lifecycle, media identity + watch progress, per-source media
        // info, and the on-disk downloaded files into one scrollable surface.
        // Opened by tapping the DownloadInfoCard header. Gated on the snapshot
        // item so a mid-open clearance simply dismisses it. ──
        val detailsItem = detail?.item
        if (dialogSession.showDownloadDetailsSheet && detailsItem != null) {
            // Sheet-scoped full-state collect (inventory fields aren't on
            // the slim root projection); lives only while the sheet is composed.
            val sheetDownloads by viewModel.downloads.state.collectAsStateWithLifecycle()
            // Episode/season sheets render the SERIES backdrop — MediaImageTags
            // carries no series backdrop tag, so that leg stays the raw untagged
            // getter; every item-backed id resolves through the tag-aware
            // resolver (same target ids as before, + the item's own tag).
            val sheetBackdropUrl = uiState.assets.backdropPath
                // Smart-cast hoist: seriesId is a public API property of another
                // module, so the null check can't smart-cast it inline.
                ?: detailsItem.seriesId?.let { seriesId -> viewModel.getBackdropUrl(seriesId) }
                ?: viewModel.artwork.backdrop(detailsItem)

            val sheetPosterUrl = uiState.assets.posterPath
                ?: viewModel.artwork.poster(detailsItem)

            DownloadDetailsSheet(
                download = uiState.detailContext?.download,
                item = detailsItem,
                mediaSources = detail.mediaSources,
                inventory = sheetDownloads.downloadFileInventory,
                isLoadingInventory = sheetDownloads.isLoadingDownloadFiles,
                backdropUrl = sheetBackdropUrl,
                posterUrl = sheetPosterUrl,
                onDismiss = { dialogSession.dismissDownloadDetailsSheet() },
            )
        }
    } // Box
}

/**
 * Pending delete of the current item's attached download (single item or the
 * current episode). Surfaced as a confirm dialog because removing the file
 * clears resume state and frees storage.
 */
@androidx.compose.runtime.Immutable
private data class PendingDelete(
    val itemId: String,
    val name: String,
    val sizeBytes: Long,
    val isEpisode: Boolean,
)

/** Pending delete of a downloaded episode from the seasons section. */
@androidx.compose.runtime.Immutable
private data class PendingEpisodeDelete(
    val episodeId: String,
    val name: String,
)

/** Pending delete of one playlist entry's download. */
@androidx.compose.runtime.Immutable
private data class PendingPlaylistEntryDelete(
    val itemId: String,
    val name: String,
)

/** Pending delete of every entry's download of a downloaded playlist. */
@androidx.compose.runtime.Immutable
private data class PendingPlaylistDownloadsDelete(
    val playlistId: String,
    val name: String,
)

/**
 * ONE pending mark-played confirm: the [Scope] + direction pair the dialog's
 * verb/message derive from, plus the shared [ConfirmState] holding the
 * deferred ViewModel call. Replaces the two hand-synced confirm machines and
 * their `toWatched` mirrors; [ConfirmState.isVisible] stays the dialog-open
 * flag and settles on both dismiss and confirm, leaving a stale request value
 * that is benign until the next request overwrites it (same semantics the
 * `toWatched` mirrors had).
 */
private data class MarkPlayedConfirmRequest(
    val scope: Scope,
    val toWatched: Boolean,
    val confirm: ConfirmState,
) {
    /** What the confirm addresses: the item itself (a series) or one season. */
    sealed interface Scope {
        data object Item : Scope
        data class Season(val seasonId: String) : Scope
    }
}

/**
 * The one place the always-composed content tree reads the FULL download
 * state — the per-tick [DownloadLifecycleState.episodeDownloadProgress] map
 * for the seasons section's bars. Collecting here (not at the screen root)
 * keeps a ~2 s transfer tick's invalidation inside this provider scope plus
 * [LocalEpisodeDownloadProgress]'s read-tracked rows (`compositionLocalOf` —
 * see the local's KDoc); the root scope's slim [DownloadRootState] collect
 * and the ~60-field DetailContentState construction never see a tick.
 */
@Composable
private fun EpisodeDownloadProgressProvider(
    state: StateFlow<DownloadLifecycleState>,
    content: @Composable () -> Unit,
) {
    val downloads by state.collectAsStateWithLifecycle()
    CompositionLocalProvider(
        LocalEpisodeDownloadProgress provides downloads.episodeDownloadProgress,
        content = content,
    )
}

/**
 * The process-wide playback seams the media-detail screen's play funnels
 * read — ONE constructor-shaped bundle instead of four mid-body `koinInject`
 * pulls (the screen's constructor convention, same as its `viewModel`
 * parameter). All four are process-wide core:data / datastore /
 * player-contract singles:
 *
 *  - [videoQueue]: the manual up-next queue (DetailContent's koinInject
 *    precedent) — the franchise row's "play collection in order" tail and
 *    the the preroll's feature seed append to it around the start dispatch;
 *  - [cinemaModeOverride]: the one-shot Cinema Mode override ("Play with
 *    pre-rolls" arms it);
 *  - [syncPlayManager]: the SyncPlay flag the trailer pre-roll sequencing
 *    vetoes on;
 *  - [videoPlayerStore]: the playback-prefs slice the trailer-then-feature
 *    toggle reads at dispatch time.
 *
 * [rememberMediaDetailPlaybackSeams] resolves the same Koin singles the
 * former pulls did, so the navigation wiring is unchanged; a direct
 * construction (tests) hands fakes.
 */
data class MediaDetailPlaybackSeams(
    val videoQueue: com.raulshma.jellyplay.core.data.playback.VideoQueueController,
    val cinemaModeOverride: com.raulshma.jellyplay.core.data.playback.CinemaModeOverride,
    val syncPlayManager: com.raulshma.jellyplay.core.data.syncplay.SyncPlayManager,
    val videoPlayerStore: com.raulshma.jellyplay.core.datastore.videoplayer.VideoPlayerStore,
)

/** The bundle's composition-time default: the four Koin singles, one seam. */
@Composable
fun rememberMediaDetailPlaybackSeams(): MediaDetailPlaybackSeams = MediaDetailPlaybackSeams(
    videoQueue = org.koin.compose.koinInject(),
    cinemaModeOverride = org.koin.compose.koinInject(),
    syncPlayManager = org.koin.compose.koinInject(),
    videoPlayerStore = org.koin.compose.koinInject(),
)

private enum class PlaylistDialogKind {
    RENAME,
    DELETE_CONFIRM,
}

/**
 * The Add-to-*arr target for the loaded [detail]: movies key off
 * tmdb, series off tvdb; other kinds have no add verb. Null when the
 * identity the kind needs is absent (the menu gate already hides those).
 */
private fun arrAddTargetOf(
    detail: com.raulshma.jellyplay.core.model.MediaDetail,
): com.raulshma.jellyplay.core.model.arr.ArrReleaseTarget? {
    val item = detail.item
    return when (item.mediaType) {
        com.raulshma.jellyplay.core.model.MediaType.MOVIE -> {
            val tmdbId = resolveTmdbId(detail) ?: return null
            com.raulshma.jellyplay.core.model.arr.ArrReleaseTarget(
                kind = com.raulshma.jellyplay.core.model.arr.ArrServiceKind.RADARR,
                title = item.name.orEmpty(),
                tmdbId = tmdbId,
            )
        }
        com.raulshma.jellyplay.core.model.MediaType.SERIES -> {
            val tvdbId = detail.providerIds["tvdb"]?.toIntOrNull() ?: return null
            com.raulshma.jellyplay.core.model.arr.ArrReleaseTarget(
                kind = com.raulshma.jellyplay.core.model.arr.ArrServiceKind.SONARR,
                title = item.name.orEmpty(),
                tvdbId = tvdbId,
            )
        }
        else -> null
    }
}

/**
 * The release-search target for the loaded [detail]: tracked
 * movies key off tmdb; episodes key off season/episode numbers + the
 * parent series id (the holder resolves its tvdb id). Null for other kinds.
 */
private fun arrReleaseTargetOf(
    detail: com.raulshma.jellyplay.core.model.MediaDetail,
): com.raulshma.jellyplay.core.model.arr.ArrReleaseTarget? {
    val item = detail.item
    return when (item.mediaType) {
        com.raulshma.jellyplay.core.model.MediaType.MOVIE -> {
            val tmdbId = resolveTmdbId(detail) ?: return null
            com.raulshma.jellyplay.core.model.arr.ArrReleaseTarget(
                kind = com.raulshma.jellyplay.core.model.arr.ArrServiceKind.RADARR,
                title = item.name.orEmpty(),
                tmdbId = tmdbId,
            )
        }
        com.raulshma.jellyplay.core.model.MediaType.EPISODE -> {
            if (item.seasonNumber == null || item.episodeNumber == null) {
                null
            } else {
                com.raulshma.jellyplay.core.model.arr.ArrReleaseTarget(
                    kind = com.raulshma.jellyplay.core.model.arr.ArrServiceKind.SONARR,
                    title = item.name.orEmpty(),
                    seriesId = item.seriesId,
                    seasonNumber = item.seasonNumber,
                    episodeNumber = item.episodeNumber,
                )
            }
        }
        else -> null
    }
}

package com.raulshma.jellyplay.feature.details

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.composables.icons.tabler.Tabler
import com.composables.icons.tabler.outline.AlertTriangle
import com.composables.icons.tabler.outline.ArrowsJoin
import com.composables.icons.tabler.outline.ArrowsSplit
import com.composables.icons.tabler.outline.Bell
import com.composables.icons.tabler.outline.BellOff
import com.composables.icons.tabler.outline.Bookmark
import com.composables.icons.tabler.outline.Clock
import com.composables.icons.tabler.outline.Download
import com.composables.icons.tabler.outline.Eye
import com.composables.icons.tabler.outline.EyeOff
import com.composables.icons.tabler.outline.Heart
import com.composables.icons.tabler.outline.InfoCircle
import com.composables.icons.tabler.outline.ListDetails
import com.composables.icons.tabler.outline.Movie
import com.composables.icons.tabler.outline.Pencil
import com.composables.icons.tabler.outline.PlayerTrackNext
import com.composables.icons.tabler.outline.PlayerTrackPrev
import com.composables.icons.tabler.outline.Playlist
import com.composables.icons.tabler.outline.Plus
import com.composables.icons.tabler.outline.Radio
import com.composables.icons.tabler.outline.Refresh
import com.composables.icons.tabler.outline.Search
import com.composables.icons.tabler.outline.Share
import com.composables.icons.tabler.outline.Stack2
import com.composables.icons.tabler.outline.Trash
import com.composables.icons.tabler.outline.Users
import com.composables.icons.tabler.outline.WaveSine
import com.raulshma.jellyplay.core.designsystem.theme.ShapeCache
import com.raulshma.jellyplay.core.designsystem.theme.StatusColors
import com.raulshma.jellyplay.core.model.DetailPreferences
import com.raulshma.jellyplay.core.model.DownloadItem
import com.raulshma.jellyplay.core.model.DownloadStatus
import com.raulshma.jellyplay.core.model.MediaDetail
import com.raulshma.jellyplay.core.model.MediaItem
import com.raulshma.jellyplay.core.model.MediaType
import com.raulshma.jellyplay.core.model.PlaylistEntry
import com.raulshma.jellyplay.core.model.PromotedRailSource
import com.raulshma.jellyplay.core.model.isAudioType
import com.raulshma.jellyplay.core.model.isVideoType
import com.raulshma.jellyplay.core.model.seriesIdForDetail
import com.raulshma.jellyplay.feature.details.generated.resources.Res
import com.raulshma.jellyplay.feature.details.generated.resources.detail_delete_download_title
import com.raulshma.jellyplay.feature.details.generated.resources.detail_option_add_to_collection
import com.raulshma.jellyplay.feature.details.generated.resources.detail_option_add_to_playlist
import com.raulshma.jellyplay.feature.details.generated.resources.detail_option_add_to_radarr
import com.raulshma.jellyplay.feature.details.generated.resources.detail_option_add_to_sonarr
import com.raulshma.jellyplay.feature.details.generated.resources.detail_option_delete_downloads
import com.raulshma.jellyplay.feature.details.generated.resources.detail_option_disable_spoiler_guard
import com.raulshma.jellyplay.feature.details.generated.resources.detail_option_download
import com.raulshma.jellyplay.feature.details.generated.resources.detail_option_download_series
import com.raulshma.jellyplay.feature.details.generated.resources.detail_option_downloading
import com.raulshma.jellyplay.feature.details.generated.resources.detail_option_downloading_percent
import com.raulshma.jellyplay.feature.details.generated.resources.detail_option_downloading_series
import com.raulshma.jellyplay.feature.details.generated.resources.detail_option_edit
import com.raulshma.jellyplay.feature.details.generated.resources.detail_option_enable_spoiler_guard
import com.raulshma.jellyplay.feature.details.generated.resources.detail_option_hide_detail_up_next
import com.raulshma.jellyplay.feature.details.generated.resources.detail_option_hide_everywhere
import com.raulshma.jellyplay.feature.details.generated.resources.detail_option_hide_from_continue_watching
import com.raulshma.jellyplay.feature.details.generated.resources.detail_option_hide_from_next_up
import com.raulshma.jellyplay.feature.details.generated.resources.detail_option_identify
import com.raulshma.jellyplay.feature.details.generated.resources.detail_option_instant_mix
import com.raulshma.jellyplay.feature.details.generated.resources.detail_option_leaving_keep
import com.raulshma.jellyplay.feature.details.generated.resources.detail_option_leaving_mark
import com.raulshma.jellyplay.feature.details.generated.resources.detail_option_leaving_postpone
import com.raulshma.jellyplay.feature.details.generated.resources.detail_option_leaving_request_removal
import com.raulshma.jellyplay.feature.details.generated.resources.detail_option_manage_movie
import com.raulshma.jellyplay.feature.details.generated.resources.detail_option_manage_series
import com.raulshma.jellyplay.feature.details.generated.resources.detail_option_merge_versions
import com.raulshma.jellyplay.feature.details.generated.resources.detail_option_notify_new_episodes
import com.raulshma.jellyplay.feature.details.generated.resources.detail_option_play_last
import com.raulshma.jellyplay.feature.details.generated.resources.detail_option_play_next
import com.raulshma.jellyplay.feature.details.generated.resources.detail_option_play_with_prerolls
import com.raulshma.jellyplay.feature.details.generated.resources.detail_option_refresh_metadata
import com.raulshma.jellyplay.feature.details.generated.resources.detail_option_report_issue
import com.raulshma.jellyplay.feature.details.generated.resources.detail_option_search_releases
import com.raulshma.jellyplay.feature.details.generated.resources.detail_option_share
import com.raulshma.jellyplay.feature.details.generated.resources.detail_option_show_detail_up_next
import com.raulshma.jellyplay.feature.details.generated.resources.detail_option_show_in_continue_watching
import com.raulshma.jellyplay.feature.details.generated.resources.detail_option_show_in_next_up
import com.raulshma.jellyplay.feature.details.generated.resources.detail_option_split_versions
import com.raulshma.jellyplay.feature.details.generated.resources.detail_option_start_radio
import com.raulshma.jellyplay.feature.details.generated.resources.detail_option_stop_notify_new_episodes
import com.raulshma.jellyplay.feature.details.generated.resources.detail_option_technical_info
import com.raulshma.jellyplay.feature.details.generated.resources.detail_option_unhide_everywhere
import com.raulshma.jellyplay.feature.details.generated.resources.detail_option_version
import com.raulshma.jellyplay.feature.details.generated.resources.detail_option_video_bookmarks
import com.raulshma.jellyplay.feature.details.generated.resources.detail_option_visibility
import com.raulshma.jellyplay.feature.details.generated.resources.detail_option_watch_party
import com.raulshma.jellyplay.feature.details.generated.resources.detail_playlist_delete
import com.raulshma.jellyplay.feature.details.generated.resources.detail_playlist_rename
import kotlinx.coroutines.flow.MutableStateFlow
import org.jetbrains.compose.resources.stringResource

/**
 * A single resolved options-menu entry, shared by the touch [DropdownMenu]
 * and the TV [TvSafeSheet] so the two menus can never drift apart.
 *
 * [id] is a stable snake_case action key ("download", "watch_party", …) the
 * Promoted-rail filter keys on: the landscape rail lifts a fixed id set
 * out of this list and the ⋮ menu suppresses exactly those ids while the rail
 * shows them, so an id must identify the menu SLOT (never the label — the
 * download slot's label legitimately varies download → downloading → delete
 * by transfer state).
 */
internal data class MediaOption(
    val id: String,
    val label: String,
    val icon: ImageVector,
    val enabled: Boolean = true,
    /** A count badge over the icon ("9+"); null renders no badge. */
    val badge: String? = null,
    /** Tints the icon with the pending (amber) accent — the open-issue indicator. */
    val accentIcon: Boolean = false,
    /**
     * Section subheader rendered above this entry in the menus (V-23): the
     * five eye-off visibility toggles cluster under one "Visibility" header
     * instead of reading as five identical flat rows. Null = no header.
     */
    val sectionHeader: String? = null,
    val onClick: () -> Unit,
)

/**
 * One option's glyph: its icon (amber when [MediaOption.accentIcon]) with the
 * optional count badge riding the top corner. Shared by the dropdown, the TV
 * sheet and the promoted rail so the three menus never drift.
 */
@Composable
internal fun MediaOptionGlyph(
    icon: ImageVector,
    badge: String?,
    accentIcon: Boolean,
    iconSizeDp: androidx.compose.ui.unit.Dp = 24.dp,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (accentIcon) StatusColors.pending else LocalContentColor.current,
            modifier = Modifier.size(iconSizeDp),
        )
        if (badge != null) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .offset(x = 6.dp, y = (-6).dp)
                    .clip(ShapeCache.smooth8)
                    .background(StatusColors.pending)
                    .padding(horizontal = 4.dp, vertical = 1.dp),
            ) {
                Text(
                    text = badge,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 10.sp,
                        lineHeight = 10.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                    color = androidx.compose.ui.graphics.Color.White,
                )
            }
        }
    }
}

/** [MediaOptionGlyph] over a whole [MediaOption] — the renderers' one entry. */
@Composable
internal fun MediaOptionIcon(option: MediaOption, modifier: Modifier = Modifier) {
    MediaOptionGlyph(
        icon = option.icon,
        badge = option.badge,
        accentIcon = option.accentIcon,
        modifier = modifier,
    )
}

/**
 * The fixed option-id set the landscape/TV detail rail promotes out of the ⋮
 * menu (per-item customization is explicitly out of scope). Ids the
 * current menu does not carry are ignored: "mark_watched" and "trailer" act
 * from the action row / videos row today, so the rail renders only the
 * entries that actually resolve.
 */
internal val PromotedMediaOptionIds: List<String> = listOf(
    "download",
    "mark_watched",
    "trailer",
    "watch_party",
)

/**
 * The detail_promoted_rail_source preset → the option-id set the rail
 * promotes. DEFAULT is the shipped [PromotedMediaOptionIds]; COMPACT keeps
 * the offline/watch-state anchors (download + mark watched) for the smallest
 * rail; VIEWING drops the download entry for stream-only users (watched
 * state, trailer, watch party). Per-item customization stays out of scope —
 * these are whole-preset choices, and every preset still renders only the
 * entries the menu actually carries for the current item. Pure.
 */
internal fun promotedIdsFor(source: PromotedRailSource): List<String> = when (source) {
    PromotedRailSource.DEFAULT -> PromotedMediaOptionIds
    PromotedRailSource.COMPACT -> listOf("download", "mark_watched")
    PromotedRailSource.VIEWING -> listOf("mark_watched", "trailer", "watch_party")
}

/**
 * This list minus every option whose [MediaOption.id] is in [promotedIds] —
 * the ⋮-menu half of the no-dupes rule (applied only while the rail
 * actually shows the promoted set; an empty [promotedIds] is a pass-through).
 * Pure and order-preserving.
 */
internal fun List<MediaOption>.excludingIds(promotedIds: Set<String>): List<MediaOption> =
    if (promotedIds.isEmpty()) {
        this
    } else {
        filter { it.id !in promotedIds }
    }

/**
 * This list's options whose [MediaOption.id] is in [promotedIds], resolved in
 * the fixed [PromotedMediaOptionIds] order (the rail's row order is stable
 * regardless of where each entry sits in the menu) and skipping ids the menu
 * does not carry. Pure.
 */
internal fun List<MediaOption>.promotedOptions(
    promotedIds: Collection<String> = PromotedMediaOptionIds,
): List<MediaOption> = promotedIds.mapNotNull { id -> firstOrNull { it.id == id } }

/**
 * The "Play (with pre-rolls)" entry's gate — server intros are
 * meaningful only for MOVIE/EPISODE plays (a SERIES has nothing of its own
 * to pre-roll; intros are episode-scoped), need the server (never offline),
 * and the caller resolves the host-level SyncPlay veto into [canPlay].
 * Pure — pinned by the menu tests.
 */
internal fun offersPlayWithPrerolls(
    mediaType: MediaType?,
    isOffline: Boolean,
    canPlay: Boolean,
): Boolean = canPlay && !isOffline &&
    (mediaType == MediaType.MOVIE || mediaType == MediaType.EPISODE)

/**
 * The "Notify me about new episodes" entry's gate — a per-SERIES opt-in
 * (an episode's notifications key off its parent series; nothing else has a
 * "new episode"), needs the server (the worker reads Jellyfin + optionally
 * *arr), and only where a notification stack exists (desktop: none — the
 * entry hides). Pure — pinned by the menu tests.
 */
internal fun offersSeriesNewEpisodeNotifications(
    mediaType: MediaType?,
    isOffline: Boolean,
    platformSupported: Boolean,
): Boolean = platformSupported && !isOffline && mediaType == MediaType.SERIES

/**
 * The playlist "Download" entry's gate — a PLAYLIST with at least one loaded
 * entry, on a remote origin (the batch verb reads every page off the server;
 * an empty or not-yet-loaded list has nothing to download). Pure — pinned by
 * the menu tests.
 */
internal fun offersPlaylistDownload(
    mediaType: MediaType?,
    isOffline: Boolean,
    entryCount: Int,
): Boolean = !isOffline && mediaType == MediaType.PLAYLIST && entryCount > 0

/**
 * The offline playlist copy's "Delete downloads" entry's gate — a PLAYLIST
 * on a local origin whose saved list holds at least one entry that is on the
 * device. Pure — pinned by the menu tests.
 */
internal fun offersPlaylistDownloadDeletion(
    mediaType: MediaType?,
    isOffline: Boolean,
    downloadedEntryCount: Int,
): Boolean = isOffline && mediaType == MediaType.PLAYLIST && downloadedEntryCount > 0

/**
 * Builds the single ordered list of options-menu entries for the media
 * detail screen. Both the DropdownMenu (touch) and TvSafeSheet (TV)
 * renderers iterate this list, eliminating the previous duplication where
 * each menu reimplemented the same item/condition/download-progress logic.
 *
 * Each entry's [onClick] closes whichever menu is open (via [onClose])
 * before performing its action.
 */
@Composable
internal fun rememberMediaOptions(
    item: MediaItem?,
    detail: MediaDetail?,
    itemId: String,
    isAudio: Boolean,
    isSeries: Boolean,
    seasons: List<MediaItem>,
    preferences: DetailPreferences,
    isDownloading: Boolean,
    isDownloadingSeries: Boolean,
    canManageSeries: Boolean,
    canDeleteDownloadedSeries: Boolean,
    canEditMetadata: Boolean,
    canRefreshMetadata: Boolean,
    canIdentify: Boolean,
    canAddToPlaylist: Boolean,
    canAddToCollection: Boolean,
    canInstantMix: Boolean,
    canStartRadio: Boolean,
    isOffline: Boolean,
    onClose: () -> Unit,
    onEditClick: () -> Unit,
    onShare: () -> Unit,
    onDownload: () -> Unit,
    onDownloadSeries: () -> Unit,
    onDeleteDownload: () -> Unit,
    onDeleteDownloadedSeries: () -> Unit,
    onHideFromNextUp: () -> Unit,
    onShowFromNextUp: () -> Unit,
    onHideFromContinueWatching: () -> Unit,
    onShowFromContinueWatching: () -> Unit,
    onHideDetailUpNext: () -> Unit = {},
    onShowDetailUpNext: () -> Unit = {},
    onManageSeries: () -> Unit,
    onRefreshMetadata: () -> Unit = {},
    onIdentify: () -> Unit = {},
    onTechnicalInfo: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onAddToCollection: () -> Unit = {},
    onStartInstantMix: () -> Unit = {},
    onStartRadio: () -> Unit = {},
    onStartWatchParty: () -> Unit = {},
    canStartWatchParty: Boolean = false,
    /** The item carries more than one version — offers the version picker. */
    canPickVersion: Boolean = false,
    onVersionPicker: () -> Unit = {},
    /** Admin gate for the version group/split entries (RequiresElevation server-side). */
    canMergeVersions: Boolean = false,
    onMergeVersions: () -> Unit = {},
    /** The item is version-merged (more than one media source) — offers Split. */
    canSplitVersions: Boolean = false,
    onSplitVersions: () -> Unit = {},
    /** Enqueues the item onto the player's manual up-next queue (head / tail). */
    onPlayNextInQueue: () -> Unit = {},
    onPlayLastInQueue: () -> Unit = {},
    /**
     * The host-level half of the "Play (with pre-rolls)" gate (SyncPlay
     * + remote-origin resolution; the media-type/offline terms live in
     * [offersPlayWithPrerolls]).
     */
    canPlayWithPrerolls: Boolean = false,
    /** Plays the current item with server intros forced for this single play. */
    onPlayWithPrerolls: () -> Unit = {},
    /**
     * The current series' new-episode notification opt-in (the menu
     * entry's checkmark state) and the write. Only rendered where
     * [platformSupportsNotifications] holds — desktop hides the entry.
     */
    seriesNotificationsEnabled: Boolean = false,
    platformSupportsNotifications: Boolean = false,
    onToggleSeriesNotifications: (enabled: Boolean) -> Unit = {},
    canRenamePlaylist: Boolean = false,
    onRenamePlaylist: () -> Unit = {},
    canDeletePlaylist: Boolean = false,
    onDeletePlaylist: () -> Unit = {},
    /**
     * The current playlist's loaded entries — gates the playlist "Download"
     * entry (the batch verb) and the offline copy's "Delete downloads" entry.
     */
    playlistEntries: List<PlaylistEntry> = emptyList(),
    /** True while the playlist batch verb is starting — the entry reads "Downloading…". */
    isDownloadingPlaylist: Boolean = false,
    onDownloadPlaylist: () -> Unit = {},
    /** Open the confirm for deleting the offline playlist copy's downloads. */
    onDeletePlaylistDownloads: () -> Unit = {},
    /** The Seerr report-issue entry's gate: report button on, connected, and the viewer may view or create issues. */
    canReportIssue: Boolean = false,
    /** The open-issue count badge ("9+"); null renders none. */
    reportIssueBadge: String? = null,
    /** Tints the report icon amber when the issue indicator is on and reports are open. */
    reportIssueAccent: Boolean = false,
    /** Opens the report modal for the current title. */
    onReportIssue: () -> Unit = {},
    // ── *arr item-menu family: gates computed in DetailContent ──
    /** Tracked-in-Radarr movie → Manage Movie route. */
    canManageMovie: Boolean = false,
    onManageMovie: () -> Unit = {},
    /** Untracked movie with a Radarr server resolved → Add sheet. */
    canAddToRadarr: Boolean = false,
    /** Untracked series with a Sonarr server resolved → Add sheet. */
    canAddToSonarr: Boolean = false,
    /** Opens the Add-to-*arr sheet for the current item. */
    onAddToArr: () -> Unit = {},
    /** Tracked movie / resolvable episode → item-menu release sheet. */
    canSearchReleases: Boolean = false,
    onSearchReleases: () -> Unit = {},
    // ── Spoiler Guard: the current item (or its series) is
    // protected for this user; the toggle intent routes through the VM's
    // snooze-confirm state machine. ──
    spoilerGuardEnabled: Boolean = false,
    canToggleSpoilerGuard: Boolean = false,
    onToggleSpoilerGuard: () -> Unit = {},
    // ── Hidden Content: mirrors the spoiler toggle's shape. ──
    hiddenContentEnabled: Boolean = false,
    canToggleHiddenContent: Boolean = false,
    onToggleHiddenContent: () -> Unit = {},
    // ── Leaving Soon: Keep/Postpone when leaving; Mark/Request otherwise. ──
    leavingSoonEntry: com.raulshma.jellyplay.core.model.TagLeaving? = null,
    leavingSoonActionsAvailable: Boolean = false,
    onKeepLeavingSoon: () -> Unit = {},
    onPostponeLeavingSoon: () -> Unit = {},
    onMarkLeavingSoon: () -> Unit = {},
    onRequestLeavingSoonRemoval: () -> Unit = {},
    // ── Video Bookmarks library entry. ──
    onOpenVideoBookmarks: () -> Unit = {},
): List<MediaOption> {
    // The current item's live download row — the flow arrives through
    // [LocalActiveDownloadFlow] and is collected HERE (this builder is the
    // value's only reader), so a ~2 s transfer tick recomposes this scope
    // (rebuilding the option list with the fresh percent) and nothing above
    // it — never the DetailContentState construction or the content tree.
    val activeDownloadFlow = LocalActiveDownloadFlow.current
    val activeDownload by remember(activeDownloadFlow) {
        activeDownloadFlow ?: kotlinx.coroutines.flow.emptyFlow<DownloadItem?>()
    }.collectAsStateWithLifecycle(initialValue = null)

    // Downloaded item ids, same leaf-collection placement: the offline
    // playlist copy's "Delete downloads" gate is the set's only reader here.
    val downloadedItemIdsFlow = LocalDownloadedItemIds.current
    val downloadedItemIds by remember(downloadedItemIdsFlow) {
        downloadedItemIdsFlow ?: MutableStateFlow(emptySet())
    }.collectAsStateWithLifecycle(initialValue = emptySet())

    // Download status / progress, resolved once for both the label and the
    // enabled flag so the two menus stay in lock-step.
    val activeDownloadRow = activeDownload
    val downloadStatus = activeDownloadRow?.status
    val isDownloadActive = downloadStatus == DownloadStatus.PENDING ||
        downloadStatus == DownloadStatus.DOWNLOADING ||
        downloadStatus == DownloadStatus.PAUSED
    val isDownloadCompleted = downloadStatus == DownloadStatus.COMPLETED
    val downloadProgress = if (activeDownloadRow != null && activeDownloadRow.totalSizeBytes > 0) {
        activeDownloadRow.downloadedBytes.toFloat() / activeDownloadRow.totalSizeBytes
    } else 0f

    val isPlaylist = item?.mediaType == MediaType.PLAYLIST
    val canDownload = item != null && detail != null && detail.mediaSources.isNotEmpty() &&
        !isPlaylist && (item.mediaType.isAudioType || (!isAudio && !isSeries))
    val playlistDownloadOffered = offersPlaylistDownload(
        mediaType = item?.mediaType,
        isOffline = isOffline,
        entryCount = playlistEntries.size,
    )
    val canDeletePlaylistDownloads = offersPlaylistDownloadDeletion(
        mediaType = item?.mediaType,
        isOffline = isOffline,
        downloadedEntryCount = playlistEntries.count { it.item.id in downloadedItemIds },
    )

    // Resolve localized labels in the @Composable body — the remember {} calculation lambda
    // below is not a composable scope, so stringResource cannot be called inside it.
    val labelEdit = stringResource(Res.string.detail_option_edit)
    val labelShare = stringResource(Res.string.detail_option_share)
    val labelDeleteDownload = stringResource(Res.string.detail_delete_download_title)
    val labelDownloadingPercent = stringResource(Res.string.detail_option_downloading_percent, (downloadProgress * 100).toInt())
    val labelDownloading = stringResource(Res.string.detail_option_downloading)
    val labelDownload = stringResource(Res.string.detail_option_download)
    val labelDownloadingSeries = stringResource(Res.string.detail_option_downloading_series)
    val labelDownloadSeries = stringResource(Res.string.detail_option_download_series)
    val labelHideFromNextUp = stringResource(Res.string.detail_option_hide_from_next_up)
    val labelHideFromContinueWatching = stringResource(Res.string.detail_option_hide_from_continue_watching)
    val labelEnableSpoilerGuard = stringResource(Res.string.detail_option_enable_spoiler_guard)
    val labelDisableSpoilerGuard = stringResource(Res.string.detail_option_disable_spoiler_guard)
    val labelHideEverywhere = stringResource(Res.string.detail_option_hide_everywhere)
    val labelVisibility = stringResource(Res.string.detail_option_visibility)
    val labelLeavingKeep = stringResource(Res.string.detail_option_leaving_keep)
    val labelLeavingPostpone = stringResource(Res.string.detail_option_leaving_postpone)
    val labelLeavingMark = stringResource(Res.string.detail_option_leaving_mark)
    val labelLeavingRequestRemoval = stringResource(Res.string.detail_option_leaving_request_removal)
    val labelVideoBookmarks = stringResource(Res.string.detail_option_video_bookmarks)
    val labelUnhideEverywhere = stringResource(Res.string.detail_option_unhide_everywhere)
    val labelShowInNextUp = stringResource(Res.string.detail_option_show_in_next_up)
    val labelShowInContinueWatching = stringResource(Res.string.detail_option_show_in_continue_watching)
    val labelHideDetailUpNext = stringResource(Res.string.detail_option_hide_detail_up_next)
    val labelShowDetailUpNext = stringResource(Res.string.detail_option_show_detail_up_next)
    val labelTechnicalInfo = stringResource(Res.string.detail_option_technical_info)
    val labelManageSeries = stringResource(Res.string.detail_option_manage_series)
    val labelManageMovie = stringResource(Res.string.detail_option_manage_movie)
    val labelAddToRadarr = stringResource(Res.string.detail_option_add_to_radarr)
    val labelAddToSonarr = stringResource(Res.string.detail_option_add_to_sonarr)
    val labelSearchReleases = stringResource(Res.string.detail_option_search_releases)
    val labelRefreshMetadata = stringResource(Res.string.detail_option_refresh_metadata)
    val labelIdentify = stringResource(Res.string.detail_option_identify)
    val labelAddToPlaylist = stringResource(Res.string.detail_option_add_to_playlist)
    val labelAddToCollection = stringResource(Res.string.detail_option_add_to_collection)
    val labelDeleteDownloads = stringResource(Res.string.detail_option_delete_downloads)
    val labelInstantMix = stringResource(Res.string.detail_option_instant_mix)
    val labelStartRadio = stringResource(Res.string.detail_option_start_radio)
    val labelWatchParty = stringResource(Res.string.detail_option_watch_party)
    val labelVersion = stringResource(Res.string.detail_option_version)
    val labelMergeVersions = stringResource(Res.string.detail_option_merge_versions)
    val labelSplitVersions = stringResource(Res.string.detail_option_split_versions)
    val labelPlayNextInQueue = stringResource(Res.string.detail_option_play_next)
    val labelPlayLastInQueue = stringResource(Res.string.detail_option_play_last)
    val labelPlayWithPrerolls = stringResource(Res.string.detail_option_play_with_prerolls)
    val labelNotifyNewEpisodes = stringResource(Res.string.detail_option_notify_new_episodes)
    val labelStopNotifyingNewEpisodes = stringResource(Res.string.detail_option_stop_notify_new_episodes)
    val labelReportIssue = stringResource(Res.string.detail_option_report_issue)
    val labelRenamePlaylist = stringResource(Res.string.detail_playlist_rename)
    val labelDeletePlaylist = stringResource(Res.string.detail_playlist_delete)

    return remember(item, detail, itemId, isAudio, isSeries, isPlaylist, seasons, preferences.showShareMediaOption,
        preferences.nextUpExcludedSeriesIds, preferences.hiddenCwItemIds, preferences.showDetailUpNext,
        activeDownload, isDownloading, isDownloadingSeries, isDownloadActive, isDownloadCompleted,
        downloadStatus, downloadProgress, canManageSeries, canDeleteDownloadedSeries, canEditMetadata,
        canRefreshMetadata, canIdentify, canAddToPlaylist, canAddToCollection, canInstantMix, canStartRadio, canStartWatchParty, isOffline,
        playlistDownloadOffered, canDeletePlaylistDownloads, isDownloadingPlaylist,
        canPickVersion, canMergeVersions, canSplitVersions, labelManageSeries,
        labelRefreshMetadata, labelIdentify, labelStartRadio, labelVersion, labelMergeVersions, labelSplitVersions,
        labelAddToPlaylist, labelDeleteDownloads, labelInstantMix, labelAddToCollection,
        labelHideDetailUpNext, labelShowDetailUpNext, labelWatchParty, labelVisibility,
        labelPlayNextInQueue, labelPlayLastInQueue, labelPlayWithPrerolls,
        seriesNotificationsEnabled, platformSupportsNotifications,
        labelNotifyNewEpisodes, labelStopNotifyingNewEpisodes,
        canReportIssue, reportIssueBadge, reportIssueAccent, labelReportIssue,
        canManageMovie, canAddToRadarr, canAddToSonarr, canSearchReleases,
        labelManageMovie, labelAddToRadarr, labelAddToSonarr, labelSearchReleases,
        leavingSoonEntry, leavingSoonActionsAvailable,
        labelLeavingKeep, labelLeavingPostpone, labelLeavingMark, labelLeavingRequestRemoval,
        canRenamePlaylist, canDeletePlaylist, labelRenamePlaylist, labelDeletePlaylist) {
        buildList {
            // The visibility cluster's subheader lands on whichever
            // visibility entry renders FIRST (the set is conditional per
            // item type), so the five eye-off toggles read as one group
            // under "Visibility" instead of five identical flat rows (V-23).
            var visibilityHeaderPending = true
            fun MediaOption.withVisibilityHeader(): MediaOption =
                if (visibilityHeaderPending) {
                    visibilityHeaderPending = false
                    copy(sectionHeader = labelVisibility)
                } else {
                    this
                }
            if (canRenamePlaylist) {
                add(MediaOption("rename_playlist", labelRenamePlaylist, Tabler.Outline.Pencil) {
                    onClose(); onRenamePlaylist()
                })
            }
            if (canDeletePlaylist) {
                add(MediaOption("delete_playlist", labelDeletePlaylist, Tabler.Outline.Trash) {
                    onClose(); onDeletePlaylist()
                })
            }
            // Metadata editor is a remote-only action (feature matrix: local = No);
            // gated on remoteDiscovery so a local origin never offers a server
            // edit it cannot fulfill.
            if (canEditMetadata) {
                add(MediaOption("edit_metadata", labelEdit, Tabler.Outline.Pencil) {
                    onClose(); onEditClick()
                })
            }
            // Server-side metadata refresh (the jellyfin-web "Refresh metadata"
            // dialog): admin-only (the server 403s non-admins) and remote-only,
            // same origin rule as the editor. Sits directly under Edit so the
            // two metadata-maintenance entries stay grouped.
            if (canRefreshMetadata) {
                add(MediaOption("refresh_metadata", labelRefreshMetadata, Tabler.Outline.Refresh) {
                    onClose(); onRefreshMetadata()
                })
            }
            // Identify (jellyfin-web parity): search providers by name/year/id
            // and apply the real match. Same admin + remote gates as refresh.
            if (canIdentify) {
                add(MediaOption("identify", labelIdentify, Tabler.Outline.Search) {
                    onClose(); onIdentify()
                })
            }
            // Version group/split (jellyfin-web "Merge versions" / "Split
            // versions"): admin-gated server-side (RequiresElevation — the
            // caller resolves the gate off the same isAdmin seam the refresh/
            // identify entries use), remote-only. The pair stays grouped with
            // the other metadata-maintenance entries.
            if (canMergeVersions) {
                add(MediaOption("merge_versions", labelMergeVersions, Tabler.Outline.ArrowsJoin) {
                    onClose(); onMergeVersions()
                })
            }
            if (canSplitVersions) {
                add(MediaOption("split_versions", labelSplitVersions, Tabler.Outline.ArrowsSplit) {
                    onClose(); onSplitVersions()
                })
            }
            // Version picker: multi-version items only (the size gate lives
            // with the caller, which also knows the origin/capability mix).
            if (canPickVersion) {
                add(MediaOption("version_picker", labelVersion, Tabler.Outline.Stack2) {
                    onClose(); onVersionPicker()
                })
            }
            if (preferences.showShareMediaOption) {
                add(MediaOption("share", labelShare, Tabler.Outline.Share) {
                    onClose(); onShare()
                })
            }
            if (canDownload) {
                // A completed, on-disk download is deletable in place of the old
                // dead "Downloaded" indicator — restores the delete affordance the
                // standalone offline detail screen had. An in-progress download
                // stays a read-only status row (cancel via the download manager).
                when {
                    isDownloadCompleted -> add(
                        MediaOption("delete_download", labelDeleteDownload, Tabler.Outline.Trash) {
                            onClose(); onDeleteDownload()
                        }
                    )
                    isDownloading || isDownloadActive -> add(
                        MediaOption(
                            id = "download",
                            label = if (downloadProgress > 0f && downloadStatus == DownloadStatus.DOWNLOADING) {
                                labelDownloadingPercent
                            } else {
                                labelDownloading
                            },
                            icon = Tabler.Outline.Download,
                            enabled = false,
                        ) { onClose(); onDownload() }
                    )
                    else -> add(
                        MediaOption("download", labelDownload, Tabler.Outline.Download) {
                            onClose(); onDownload()
                        }
                    )
                }
            // Playlist download (the batch verb): every entry at the default
            // quality behind one storage-policy check — remote-only like the
            // series entry. Its id is deliberately not "download", so the
            // landscape rail never lifts it out of the ⋮ menu.
            } else if (playlistDownloadOffered) {
                add(
                    MediaOption(
                        id = "download_playlist",
                        label = if (isDownloadingPlaylist) labelDownloading else labelDownload,
                        icon = Tabler.Outline.Download,
                        enabled = !isDownloadingPlaylist,
                    ) {
                        onClose(); onDownloadPlaylist()
                    }
                )
            }
            // Series download pulls media from the server, so it is offered only on a
            // remote origin (offline mode cannot start a new transfer). Independent
            // of the single-item Download above (not else-if): a SEASON page has no
            // download entry at all without it (a season carries no media sources),
            // and an EPISODE page reached by opening a season showed only the
            // single-episode Download — the sheet queues against the parent series
            // (seriesIdForDetail) from all three series-scoped pages.
            if (!isOffline && !isAudio && item != null &&
                item.seriesIdForDetail != null && seasons.isNotEmpty()
            ) {
                add(
                    MediaOption(
                        id = "download_series",
                        label = if (isDownloadingSeries) labelDownloadingSeries else labelDownloadSeries,
                        icon = Tabler.Outline.Download,
                        enabled = !isDownloadingSeries,
                    ) {
                        onClose(); onDownloadSeries()
                    }
                )
            }
            // Series batch-delete: a local-origin series that actually has
            // downloaded episodes. Opens the multi-select sheet that drives
            // DetailViewModel.deleteOfflineEpisodes / deleteOfflineSeries.
            if (canDeleteDownloadedSeries) {
                add(MediaOption("delete_downloads", labelDeleteDownloads, Tabler.Outline.Trash) {
                    onClose(); onDeleteDownloadedSeries()
                })
            }
            // Playlist batch-delete: the offline playlist copy's ⋮ menu, once
            // one entry is on the device — deletes every entry's download
            // behind its own confirm (the copy goes with the last one).
            if (canDeletePlaylistDownloads) {
                add(MediaOption("delete_downloads", labelDeleteDownloads, Tabler.Outline.Trash) {
                    onClose(); onDeletePlaylistDownloads()
                })
            }
            // Add to Playlist: only for playable video items and series (a
            // series expands to its episodes in the VM). Audio/album detail
            // already has its own playlist flow in feature/music, so it is
            // excluded here to avoid a duplicate entry path. Remote-only — a
            // local origin has no server playlist target.
            if (canAddToPlaylist && item != null && (item.mediaType.isVideoType || item.mediaType == MediaType.SERIES)) {
                add(MediaOption("add_to_playlist", labelAddToPlaylist, Tabler.Outline.Playlist) {
                    onClose(); onAddToPlaylist()
                })
            }
            // Add to Collection: mirrors the Add-to-Playlist gate (playable
            // video items + series, remote-only) but assembles a Jellyfin
            // collection (BoxSet) instead. A series expands to its episode ids
            // in the VM. Sits directly under Add to Playlist so the two
            // assemble-into actions stay grouped.
            if (canAddToCollection && item != null && (item.mediaType.isVideoType || item.mediaType == MediaType.SERIES)) {
                add(MediaOption("add_to_collection", labelAddToCollection, Tabler.Outline.Stack2) {
                    onClose(); onAddToCollection()
                })
            }
            // Play next / Play last: enqueue onto the player's manual up-next
            // queue (session-scoped; the player drains it queue-first). Video
            // items only — a series has nothing playable of its own, audio has
            // the audio queue.
            if (item != null && item.mediaType.isVideoType) {
                add(MediaOption("play_next_in_queue", labelPlayNextInQueue, Tabler.Outline.PlayerTrackNext) {
                    onClose(); onPlayNextInQueue()
                })
                add(MediaOption("play_last_in_queue", labelPlayLastInQueue, Tabler.Outline.PlayerTrackPrev) {
                    onClose(); onPlayLastInQueue()
                })
            }
            // Play (with pre-rolls) — the item plays with server intros
            // FORCED for this single play (bypasses the global cinema-mode
            // pref; the pipeline's remaining vetoes still apply). Suppressed
            // for SERIES (intros are episode-scoped), offline (intros are a
            // server read) and during SyncPlay (the host-level half rides
            // [canPlayWithPrerolls]).
            if (offersPlayWithPrerolls(
                    mediaType = item?.mediaType,
                    isOffline = isOffline,
                    canPlay = canPlayWithPrerolls,
                )
            ) {
                add(MediaOption("play_with_prerolls", labelPlayWithPrerolls, Tabler.Outline.Movie) {
                    onClose(); onPlayWithPrerolls()
                })
            }
            // Instant Mix: audio-only. Builds a shuffled track queue seeded from
            // the current item via Jellyfin's instant-mix endpoint. The gate
            // (audio type + remoteDiscovery) is resolved in DetailContent so the
            // menu entry only renders for a remote audio item.
            if (canInstantMix) {
                add(MediaOption("instant_mix", labelInstantMix, Tabler.Outline.WaveSine) {
                    onClose(); onStartInstantMix()
                })
            }
            // Start Radio: audio-only, next to Instant Mix — an instant-mix
            // seed that keeps refilling itself as the queue drains until the
            // user stops it from the player's queue sheet.
            if (canStartRadio) {
                add(MediaOption("start_radio", labelStartRadio, Tabler.Outline.Radio) {
                    onClose(); onStartRadio()
                })
            }
            // Watch Party: bootstraps a SyncPlay group for the current item and
            // opens the player. Requires a working server + connectivity, gated
            // on capabilities.remoteWorkAllowed (resolved in DetailContent). No
            // invite link / share / deep-link — the player auto-detects the
            // active session once the group is joined + the queue is seeded.
            if (canStartWatchParty) {
                add(MediaOption("watch_party", labelWatchParty, Tabler.Outline.Users) {
                    onClose(); onStartWatchParty()
                })
            }
            if (isSeries || item?.seriesId != null) {
                // Next Up exclusion is keyed by series id; an episode resolves
                // to its parent series, a series to itself.
                val seriesId = item?.seriesId ?: item?.id
                val isHiddenFromNextUp =
                    seriesId != null && seriesId in preferences.nextUpExcludedSeriesIds
                add(
                    MediaOption(
                        id = "next_up_visibility",
                        label = if (isHiddenFromNextUp) labelShowInNextUp else labelHideFromNextUp,
                        icon = if (isHiddenFromNextUp) Tabler.Outline.Eye else Tabler.Outline.EyeOff,
                    ) {
                        onClose()
                        if (isHiddenFromNextUp) onShowFromNextUp() else onHideFromNextUp()
                    }.withVisibilityHeader()
                )
            }
            // "Notify me about new episodes" — the checkmark mirrors the
            // per-series opt-in (same label/icon state flip as the visibility
            // entries above; the menu carries no checkbox renderer). The gate
            // (SERIES-only, server-only, notification-stack platforms only)
            // lives in offersSeriesNewEpisodeNotifications.
            if (offersSeriesNewEpisodeNotifications(
                    mediaType = item?.mediaType,
                    isOffline = isOffline,
                    platformSupported = platformSupportsNotifications,
                )
            ) {
                add(
                    MediaOption(
                        id = "notify_new_episodes",
                        label = if (seriesNotificationsEnabled) {
                            labelStopNotifyingNewEpisodes
                        } else {
                            labelNotifyNewEpisodes
                        },
                        icon = if (seriesNotificationsEnabled) Tabler.Outline.BellOff else Tabler.Outline.Bell,
                    ) {
                        onClose()
                        onToggleSeriesNotifications(!seriesNotificationsEnabled)
                    }
                )
            }
            if (isSeries) {
                val isDetailUpNextHidden = !preferences.showDetailUpNext
                add(
                    MediaOption(
                        id = "detail_up_next_visibility",
                        label = if (isDetailUpNextHidden) labelShowDetailUpNext else labelHideDetailUpNext,
                        icon = if (isDetailUpNextHidden) Tabler.Outline.Eye else Tabler.Outline.EyeOff,
                    ) {
                        onClose()
                        if (isDetailUpNextHidden) onShowDetailUpNext() else onHideDetailUpNext()
                    }.withVisibilityHeader()
                )
            }
            if (!isPlaylist) {
                val isHiddenFromCw = item?.id in preferences.hiddenCwItemIds
                add(
                    MediaOption(
                        id = "continue_watching_visibility",
                        label = if (isHiddenFromCw) labelShowInContinueWatching else labelHideFromContinueWatching,
                        icon = if (isHiddenFromCw) Tabler.Outline.Eye else Tabler.Outline.EyeOff,
                    ) {
                        onClose()
                        if (isHiddenFromCw) onShowFromContinueWatching() else onHideFromContinueWatching()
                    }.withVisibilityHeader()
                )
            }
            if (canToggleSpoilerGuard && !isPlaylist) {
                add(
                    MediaOption(
                        id = "spoiler_guard_toggle",
                        label = if (spoilerGuardEnabled) labelDisableSpoilerGuard else labelEnableSpoilerGuard,
                        icon = if (spoilerGuardEnabled) Tabler.Outline.Eye else Tabler.Outline.EyeOff,
                    ) {
                        onClose()
                        onToggleSpoilerGuard()
                    }.withVisibilityHeader()
                )
            }
            if (canToggleHiddenContent && !isPlaylist) {
                add(
                    MediaOption(
                        id = "hidden_content_toggle",
                        label = if (hiddenContentEnabled) labelUnhideEverywhere else labelHideEverywhere,
                        icon = if (hiddenContentEnabled) Tabler.Outline.Eye else Tabler.Outline.EyeOff,
                    ) {
                        onClose()
                        onToggleHiddenContent()
                    }.withVisibilityHeader()
                )
            }
            // Leaving Soon: Keep/Postpone while leaving; Mark/Request otherwise.
            if (!isPlaylist && leavingSoonEntry != null) {
                add(
                    MediaOption(
                        id = "leaving_soon_keep",
                        label = labelLeavingKeep,
                        icon = Tabler.Outline.Heart,
                    ) {
                        onClose()
                        onKeepLeavingSoon()
                    }
                )
                add(
                    MediaOption(
                        id = "leaving_soon_postpone",
                        label = labelLeavingPostpone,
                        icon = Tabler.Outline.Clock,
                    ) {
                        onClose()
                        onPostponeLeavingSoon()
                    }
                )
            } else if (!isPlaylist && leavingSoonActionsAvailable) {
                add(
                    MediaOption(
                        id = "leaving_soon_mark",
                        label = labelLeavingMark,
                        icon = Tabler.Outline.Clock,
                    ) {
                        onClose()
                        onMarkLeavingSoon()
                    }
                )
                add(
                    MediaOption(
                        id = "leaving_soon_request_removal",
                        label = labelLeavingRequestRemoval,
                        icon = Tabler.Outline.Trash,
                    ) {
                        onClose()
                        onRequestLeavingSoonRemoval()
                    }
                )
            }
            if (!isPlaylist && !isAudio) {
                add(
                    MediaOption(
                        id = "video_bookmarks_library",
                        label = labelVideoBookmarks,
                        icon = Tabler.Outline.Bookmark,
                    ) {
                        onClose()
                        onOpenVideoBookmarks()
                    }
                )
            }
            if (canManageSeries) {
                add(MediaOption("manage_series", labelManageSeries, Tabler.Outline.ListDetails) {
                    onClose(); onManageSeries()
                })
            }
            if (canManageMovie) {
                add(MediaOption("manage_movie", labelManageMovie, Tabler.Outline.ListDetails) {
                    onClose(); onManageMovie()
                })
            }
            if (canAddToRadarr) {
                add(MediaOption("add_to_radarr", labelAddToRadarr, Tabler.Outline.Plus) {
                    onClose(); onAddToArr()
                })
            }
            if (canAddToSonarr) {
                add(MediaOption("add_to_sonarr", labelAddToSonarr, Tabler.Outline.Plus) {
                    onClose(); onAddToArr()
                })
            }
            if (canSearchReleases) {
                add(MediaOption("search_releases", labelSearchReleases, Tabler.Outline.Search) {
                    onClose(); onSearchReleases()
                })
            }
            if (!isPlaylist) {
                add(MediaOption("technical_info", labelTechnicalInfo, Tabler.Outline.InfoCircle) {
                    onClose(); onTechnicalInfo()
                })
            }
            if (canReportIssue) {
                add(
                    MediaOption(
                        id = "report_issue",
                        label = labelReportIssue,
                        icon = Tabler.Outline.AlertTriangle,
                        badge = reportIssueBadge,
                        accentIcon = reportIssueAccent,
                    ) {
                        onClose(); onReportIssue()
                    }
                )
            }
        }
    }
}

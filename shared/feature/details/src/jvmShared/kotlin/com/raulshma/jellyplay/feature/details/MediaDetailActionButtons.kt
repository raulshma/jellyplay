package com.raulshma.jellyplay.feature.details

import com.raulshma.jellyplay.core.designsystem.theme.AnimationTokens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.composables.icons.tabler.Tabler
import com.composables.icons.tabler.filled.Heart
import com.composables.icons.tabler.filled.PlayerPlay
import com.composables.icons.tabler.outline.ArrowsShuffle
import com.composables.icons.tabler.outline.Book
import com.composables.icons.tabler.outline.ChevronDown
import com.composables.icons.tabler.outline.Download
import com.composables.icons.tabler.outline.Eye
import com.composables.icons.tabler.outline.EyeOff
import com.composables.icons.tabler.outline.Heart
import com.composables.icons.tabler.outline.PlayerPlay
import com.composables.icons.tabler.outline.PlayerTrackNext
import com.composables.icons.tabler.outline.Trash
import com.raulshma.jellyplay.core.designsystem.theme.AppearanceShape
import com.raulshma.jellyplay.core.designsystem.theme.LocalThemeAppearance
import com.raulshma.jellyplay.core.designsystem.theme.PrimaryActionKind
import com.raulshma.jellyplay.core.designsystem.theme.ShapeCache
import com.raulshma.jellyplay.core.designsystem.theme.appearanceBorder
import com.raulshma.jellyplay.core.designsystem.theme.flatPanels
import com.raulshma.jellyplay.core.designsystem.theme.panelHairline
import com.raulshma.jellyplay.core.designsystem.theme.playLabelStyle
import com.raulshma.jellyplay.core.designsystem.theme.primaryActionColor
import com.raulshma.jellyplay.core.designsystem.theme.primaryActionContentColor
import com.raulshma.jellyplay.core.designsystem.theme.shape
import com.raulshma.jellyplay.core.model.BookFormat
import com.raulshma.jellyplay.core.model.BookProgressPolicy
import com.raulshma.jellyplay.core.model.MediaDetail
import com.raulshma.jellyplay.core.model.MediaType
import com.raulshma.jellyplay.core.model.isAudioType
import com.raulshma.jellyplay.core.model.preferredMediaSource
import com.raulshma.jellyplay.core.model.progressFraction
import com.raulshma.jellyplay.core.ui.animation.isReducedMotion
import com.raulshma.jellyplay.core.ui.animation.pressScaleValueForLogic
import com.raulshma.jellyplay.core.ui.feedback.rememberConfirmHaptic
import com.raulshma.jellyplay.core.ui.image.MediaImage
import com.raulshma.jellyplay.core.ui.navigation.Route
import com.raulshma.jellyplay.core.ui.tv.LocalTvMode
import com.raulshma.jellyplay.core.ui.tv.rememberTvFocusState
import com.raulshma.jellyplay.core.ui.tv.tvFocusIndicator
import com.raulshma.jellyplay.feature.details.generated.resources.Res
import com.raulshma.jellyplay.feature.details.generated.resources.detail_cd_favorite
import com.raulshma.jellyplay.feature.details.generated.resources.detail_cd_mark_as_unwatched
import com.raulshma.jellyplay.feature.details.generated.resources.detail_cd_mark_as_watched
import com.raulshma.jellyplay.feature.details.generated.resources.detail_play_finding_episode
import com.raulshma.jellyplay.feature.details.generated.resources.detail_play_no_episodes
import com.raulshma.jellyplay.feature.details.generated.resources.detail_play_no_episodes_available
import com.raulshma.jellyplay.feature.details.generated.resources.detail_play_play
import com.raulshma.jellyplay.feature.details.generated.resources.detail_play_resume
import com.raulshma.jellyplay.feature.details.generated.resources.detail_continue_percent
import com.raulshma.jellyplay.feature.details.generated.resources.detail_continue_page
import com.raulshma.jellyplay.feature.details.generated.resources.detail_book_download_only
import com.raulshma.jellyplay.feature.details.generated.resources.detail_cd_mark_as_finished
import com.raulshma.jellyplay.feature.details.generated.resources.detail_cd_mark_as_unfinished
import com.raulshma.jellyplay.feature.details.generated.resources.detail_read
import com.raulshma.jellyplay.feature.details.generated.resources.detail_skip_available_both
import com.raulshma.jellyplay.feature.details.generated.resources.detail_skip_available_credits
import com.raulshma.jellyplay.feature.details.generated.resources.detail_skip_available_intro
import com.raulshma.jellyplay.feature.details.generated.resources.detail_option_delete_downloads
import com.raulshma.jellyplay.feature.details.generated.resources.detail_option_download
import com.raulshma.jellyplay.feature.details.generated.resources.detail_shuffle_playlist
import com.raulshma.jellyplay.feature.details.generated.resources.detail_up_next
import com.raulshma.jellyplay.feature.details.generated.resources.detail_version_select
import kotlinx.coroutines.flow.MutableStateFlow
import org.jetbrains.compose.resources.stringResource

import kotlin.math.roundToInt

/**
 * Play / mark-watched / favorite buttons for the media-detail screen, in both a
 * stacked vertical layout (landscape left rail) and a horizontal row (portrait
 * body).
 *
 * Now takes [DetailContentState] + [DetailContentCallbacks] bundles instead of
 * ~18 flat parameters, making the composable skippable. The vertical/horizontal
 * play-button duplication is resolved by a shared [PlayButton] that accepts a
 * [PlayButtonStyle].
 *
 * Behaviour is identical to the former implementation.
 */
@Composable
internal fun DetailActionButtons(
    state: DetailContentState,
    callbacks: DetailContentCallbacks,
    modifier: Modifier = Modifier,
    vertical: Boolean = false,
    contentFocusRequester: FocusRequester? = null,
    /**
     * Tier-2 compact-phone header: Play fills the row width (instead of the
     * fixed 200dp), uses the filled glyph, and drops the target label's
     * "S2:E7" suffix (the eyebrow already names the episode). Horizontal
     * branch only; the vertical rail never sets it.
     */
    tier2Compact: Boolean = false,
    /**
     * Horizontal inset of the horizontal branch, threaded from the body's
     * single content pad so the play row's edges align with the poster,
     * stream row and badges above/below. Vertical branch ignores it (the
     * rail pads itself).
     */
    bodyContentPad: Dp = 24.dp,
) {
    val detail = state.core.detail ?: return
    val item = detail.item
    val isAudio = item.mediaType.isAudioType
    val isAlbum = item.mediaType == MediaType.ALBUM
    // Books fork before the audio/video playability ladder: a readable format
    // (CBZ/CBR/PDF/EPUB) gets a Read button; anything else is download-only —
    // the primary button is hidden and never dispatches Route.VideoPlayer.
    // Exception: a book whose path is BLANK (server withheld it — measured on
    // misconfigured/path-substituted servers) gets an optimistic Read button;
    // the reader resolves the real format from the download response and
    // reports a precise error if the file is genuinely unreadable.
    // Folders (library container folders) are not playable either — normally
    // they drill into a section before reaching detail, but a deep link can
    // still land here, so the ladder must never offer Play on one.
    val isBook = item.mediaType == MediaType.BOOK
    val isFolder = item.mediaType == MediaType.FOLDER
    val isPlaylist = item.mediaType == MediaType.PLAYLIST
    // The offline copy plays only what is on the device (the entry filter
    // onPlayPlaylist applies too), so a copy without one downloaded playable
    // entry dims the primary button instead of dispatching a dead start.
    val downloadedItemIdsFlow = LocalDownloadedItemIds.current
    val downloadedItemIds by remember(downloadedItemIdsFlow) {
        downloadedItemIdsFlow ?: MutableStateFlow(emptySet())
    }.collectAsStateWithLifecycle(initialValue = emptySet())
    val playablePlaylistEntries = if (isPlaylist) {
        playlistPlaybackEntries(
            entries = state.core.playlistState.entries,
            isLocal = state.core.origin?.isLocal == true,
            downloadedIds = downloadedItemIds,
        )
    } else {
        emptyList()
    }
    val hasPlayablePlaylistItems = playablePlaylistEntries.isNotEmpty()
    val bookFormat = if (isBook) BookFormat.fromPath(detail.path) else null
    val isReadableBook = bookFormat != null
    val isFormatUnknownBook = isBook && !isReadableBook && detail.path.isNullOrBlank()
    // Resume decode by format through BookProgressPolicy (the single owner of
    // the ticks↔page/percent encodings): paged books (CBZ/CBR/PDF) store
    // 0-based page-position ticks → 1-based label; EPUB (reflowable) stores
    // percent ticks → rounded percent, clamped 0..100.
    val bookPage = item.playbackPositionTicks
        ?.takeIf { it > 0 && bookFormat?.isReflowable != true }
        ?.let { BookProgressPolicy.ticksToPage(it) + 1 }
    val bookPercent = item.playbackPositionTicks
        ?.takeIf { it > 0 && bookFormat?.isReflowable == true }
        ?.let { (BookProgressPolicy.ticksToPercent(it) * 100).roundToInt().coerceIn(0, 100) }
        ?.takeIf { it > 0 }

    // SEASON rides the smart-target gate too (#168): its target is the
    // season-scoped resume/next-up episode, and without one the click must
    // not dispatch the season CONTAINER id to the player.
    val isSeries = item.mediaType == MediaType.SERIES
    // Series tree semantics (resolving label, no-episodes guard, target-
    // required play) apply to a SEASON entry as well — its snapshot IS a
    // series catalogue.
    val isSeriesLike = isSeries || item.mediaType == MediaType.SEASON
    val target = if (showsSeasonTree(item.mediaType)) state.core.smartPlayTarget else null
    val itemProgressFraction = item.progressFraction()
    val hasProgress = itemProgressFraction != null && itemProgressFraction > 0f
    val allSeasonsFetched = state.core.seasons.isEmpty() || state.core.seasons.all { it.id in state.core.fetchedSeasonIds }
    val allEpisodesEmpty = remember(state.core.seasons, state.core.episodes) {
        state.core.seasons.isNotEmpty() && state.core.episodes.values.all { it.isEmpty() }
    }
    val isResolvingSeriesTarget = isSeriesLike &&
        target == null &&
        !allSeasonsFetched
    val hasNoEpisodes = isSeriesLike && allSeasonsFetched && (allEpisodesEmpty || state.core.episodes.isEmpty())
    // A series with no episodes has no valid play target — never let the primary button
    // dispatch play on the series root item. The button already dims when this is false.
    // A book is playable when its format is readable in-app OR unknown-but-unprobed
    // (blank path — the reader probes the download response); a known-but-unsupported
    // extension (e.g. .mobi) is download-only. A folder is never playable (container).
    val canPlayPrimary = when {
        isFolder -> false
        isPlaylist -> hasPlayablePlaylistItems
        isBook -> isReadableBook || isFormatUnknownBook
        else -> isAudio || !isSeriesLike || target != null
    }
    val progress = if (target != null) {
        // Smart-play resume math: the position is the resolver's
        // startPositionTicks, not the episode's saved playbackPositionTicks.
        target.episode.progressFraction(positionTicks = target.startPositionTicks) ?: 0f
    } else if (!isPlaylist && hasProgress) {
        itemProgressFraction
    } else 0f

    val playLabel = when {
        isReadableBook && bookPage != null -> stringResource(Res.string.detail_continue_page, bookPage)
        isReadableBook && bookPercent != null -> stringResource(Res.string.detail_continue_percent, bookPercent)
        isReadableBook || isFormatUnknownBook -> stringResource(Res.string.detail_read)
        target != null -> if (tier2Compact) {
            // Tier-2 compact: the eyebrow beside the poster already names the
            // episode, so the CTA drops its "S2:E7" suffix. Replay has no
            // generic string — it keeps its suffixed label.
            when (target.labelKind) {
                LabelKind.RESUME_EPISODE -> stringResource(Res.string.detail_play_resume)
                LabelKind.PLAY_EPISODE -> stringResource(Res.string.detail_play_play)
                LabelKind.NEXT_UP_EPISODE -> stringResource(Res.string.detail_up_next)
                else -> target.label
            }
        } else {
            target.label
        }
        isResolvingSeriesTarget -> stringResource(Res.string.detail_play_finding_episode)
        hasNoEpisodes -> stringResource(Res.string.detail_play_no_episodes_available)
        isSeriesLike -> stringResource(Res.string.detail_play_no_episodes)
        !isPlaylist && hasProgress -> stringResource(Res.string.detail_play_resume)
        else -> stringResource(Res.string.detail_play_play)
    }

    val playInteractionSource = remember { MutableInteractionSource() }
    val isPlayPressed by playInteractionSource.collectIsPressedAsState()
    val playScale by animateFloatAsState(
        targetValue = pressScaleValueForLogic(isPressed = isPlayPressed && canPlayPrimary, reducedMotion = isReducedMotion(), defaultScale = AnimationTokens.CardPressScale),
        animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
        label = "playButtonScale",
    )
    val markInteractionSource = remember { MutableInteractionSource() }
    val isMarkPressed by markInteractionSource.collectIsPressedAsState()
    val markScale by animateFloatAsState(
        targetValue = pressScaleValueForLogic(isPressed = isMarkPressed, reducedMotion = isReducedMotion(), defaultScale = AnimationTokens.IconPressScale),
        animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
        label = "markButtonScale",
    )
    val favoriteInteractionSource = remember { MutableInteractionSource() }
    val isFavoritePressed by favoriteInteractionSource.collectIsPressedAsState()
    val favoriteScale by animateFloatAsState(
        targetValue = pressScaleValueForLogic(isPressed = isFavoritePressed, reducedMotion = isReducedMotion(), defaultScale = AnimationTokens.IconPressScale),
        animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
        label = "favoriteButtonScale",
    )

    // Shared click handler — identical for vertical and horizontal so the two
    // branches can never diverge in play-resolution logic.
    val playConfirmHaptic = rememberConfirmHaptic()
    val onPlay = remember(canPlayPrimary, isBook, isPlaylist, isAlbum, isAudio, target, item, detail, state.selectedVersionId, callbacks, state.core.albumTracks) {
        {
            if (!canPlayPrimary) return@remember
            playConfirmHaptic()
            if (isBook) {
                callbacks.playback.onReadClick(item.id, null, null)
            } else if (isPlaylist) {
                callbacks.playback.onPlayPlaylist(0)
            } else if (isAlbum && state.core.albumTracks.isNotEmpty()) {
                callbacks.playback.onPlayAlbumTrack(0)
                state.core.albumTracks.firstOrNull()?.let { track ->
                    callbacks.navigation.onNavigate(Route.AudioPlayer(track.id))
                }
            } else if (isAudio) {
                callbacks.playback.onAudioClick()
            } else if (target != null) {
                // On an episode detail the target is the item itself, so the
                // pending version pick applies; a series target plays a
                // different item than the one the picker listed, so the server
                // default (null) stands.
                val sourceId = if (target.episode.id == item.id) {
                    detail.preferredMediaSource(state.selectedVersionId)?.id
                } else null
                callbacks.playback.onPlayClick(target.episode.id, sourceId, target.startPositionTicks)
            } else {
                val sourceId = detail.preferredMediaSource(state.selectedVersionId)?.id
                val startPos = item.playbackPositionTicks ?: 0L
                callbacks.playback.onPlayClick(item.id, sourceId, startPos)
            }
        }
    }
    // The version chevron sits beside Play only when the item actually has
    // more than one version (media source) to choose between — video items
    // only (audio/albums resolve playback elsewhere; books/playlists have no sources).
    val canPickVersion = !isBook && !isFolder && !isPlaylist && !isAudio && detail.mediaSources.size > 1
    // Playlist-only actions beside Play. Shuffle needs two playable entries to
    // be a shuffle. Download opens the playlist download sheet on the server's
    // playlist (the ⋮ entry's twin); the offline copy's button flips to the
    // "Delete downloads" confirm. A playlist with an entry on the device
    // reads as downloaded (primary tint), whatever else is queued.
    val isLocalPlaylist = isPlaylist && state.core.origin?.isLocal == true
    val canShufflePlaylist = playablePlaylistEntries.size >= 2
    val playlistHasDownload = isPlaylist && state.core.playlistState.entries.any { it.item.id in downloadedItemIds }
    val playlistDownloadAction: PlaylistDownloadAction? = when {
        !isPlaylist -> null
        isLocalPlaylist -> if (playlistHasDownload) PlaylistDownloadAction.DELETE_DOWNLOADS else null
        state.core.playlistState.entries.isNotEmpty() -> PlaylistDownloadAction.DOWNLOAD_SHEET
        else -> null
    }

    if (vertical) {
        Column(
            modifier = modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            FadingItem {
                if (!isFolder && (isReadableBook || isFormatUnknownBook || !isBook)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        PlayButton(
                            style = PlayButtonStyle.Vertical,
                            label = playLabel,
                            icon = if (isBook) Tabler.Outline.Book else Tabler.Outline.PlayerPlay,
                            canPlayPrimary = canPlayPrimary,
                            progress = progress,
                            playScale = playScale,
                            interactionSource = playInteractionSource,
                            contentFocusRequester = contentFocusRequester,
                            onClick = onPlay,
                            modifier = Modifier.weight(1f),
                        )
                        if (canPickVersion) {
                            VersionPickerButton(
                                style = PlayButtonStyle.Vertical,
                                onClick = callbacks.playback.onOpenVersionPicker,
                            )
                        }
                        if (canShufflePlaylist) {
                            ShufflePlaylistButton(
                                style = PlayButtonStyle.Vertical,
                                onClick = callbacks.playback.onShufflePlaylist,
                            )
                        }
                        playlistDownloadAction?.let { action ->
                            PlaylistDownloadButton(
                                style = PlayButtonStyle.Vertical,
                                action = action,
                                downloaded = playlistHasDownload,
                                onOpenSheet = callbacks.download.onOpenPlaylistDownload,
                                onDeleteDownloads = callbacks.download.onDeletePlaylistDownloads,
                            )
                        }
                    }
                } else if (isBook) {
                    // Readable-format gate kept the Read button hidden — state
                    // the limitation instead of leaving an unexplained gap.
                    DownloadOnlyBadge(style = PlayButtonStyle.Vertical)
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val markTvFocusState = rememberTvFocusState(focusedScale = AnimationTokens.TvFocusScaleTransport)
                val favoriteTvFocusState = rememberTvFocusState(focusedScale = AnimationTokens.TvFocusScaleTransport)

                if (!isPlaylist) {
                    FadingItem(modifier = Modifier.weight(1f)) {
                        MarkWatchedButton(
                            style = IconButtonStyle.Vertical,
                            isPlayed = item.isPlayed,
                            scale = markScale,
                            interactionSource = markInteractionSource,
                            focusState = markTvFocusState,
                            isBook = isBook,
                            onClick = { if (item.isPlayed) callbacks.userData.onMarkUnplayed() else callbacks.userData.onMarkPlayed() },
                        )
                    }
                }
                FadingItem(modifier = Modifier.weight(1f)) {
                    FavoriteButton(
                        style = IconButtonStyle.Vertical,
                        isFavorite = item.isFavorite,
                        scale = favoriteScale,
                        interactionSource = favoriteInteractionSource,
                        focusState = favoriteTvFocusState,
                        onClick = callbacks.userData.onToggleFavorite,
                    )
                }
            }
        }
    } else {
        Row(
            modifier = modifier
                .fillMaxWidth()
                .padding(horizontal = bodyContentPad),
            horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.Start),
        ) {
            val playHFocusState = rememberTvFocusState(focusedScale = AnimationTokens.TvFocusScaleButton)
            val markHFocusState = rememberTvFocusState(focusedScale = AnimationTokens.TvFocusScaleTransport)
            val favoriteHFocusState = rememberTvFocusState(focusedScale = AnimationTokens.TvFocusScaleTransport)

            FadingItem(modifier = if (tier2Compact) Modifier.weight(1f) else Modifier) {
                if (!isFolder && (isReadableBook || isFormatUnknownBook || !isBook)) {
                    PlayButton(
                        style = PlayButtonStyle.Horizontal,
                        label = playLabel,
                        icon = when {
                            isBook -> Tabler.Outline.Book
                            tier2Compact -> Tabler.Filled.PlayerPlay
                            else -> Tabler.Outline.PlayerPlay
                        },
                        fillWidth = tier2Compact,
                        canPlayPrimary = canPlayPrimary,
                        progress = progress,
                        playScale = playScale,
                        interactionSource = playInteractionSource,
                        contentFocusRequester = contentFocusRequester,
                        onClick = onPlay,
                    )
                } else if (isBook) {
                    DownloadOnlyBadge(style = PlayButtonStyle.Horizontal)
                }
            }

            if (canPickVersion) {
                FadingItem {
                    VersionPickerButton(
                        style = PlayButtonStyle.Horizontal,
                        onClick = callbacks.playback.onOpenVersionPicker,
                    )
                }
            }

            if (canShufflePlaylist) {
                FadingItem {
                    ShufflePlaylistButton(
                        style = PlayButtonStyle.Horizontal,
                        onClick = callbacks.playback.onShufflePlaylist,
                    )
                }
            }

            playlistDownloadAction?.let { action ->
                FadingItem {
                    PlaylistDownloadButton(
                        style = PlayButtonStyle.Horizontal,
                        action = action,
                        downloaded = playlistHasDownload,
                        onOpenSheet = callbacks.download.onOpenPlaylistDownload,
                        onDeleteDownloads = callbacks.download.onDeletePlaylistDownloads,
                    )
                }
            }

            if (!isPlaylist) {
                FadingItem {
                    MarkWatchedButton(
                        style = IconButtonStyle.Horizontal,
                        isPlayed = item.isPlayed,
                        scale = markScale,
                        interactionSource = markInteractionSource,
                        focusState = markHFocusState,
                        isBook = isBook,
                        onClick = { if (item.isPlayed) callbacks.userData.onMarkUnplayed() else callbacks.userData.onMarkPlayed() },
                    )
                }
            }

            FadingItem {
                FavoriteButton(
                    style = IconButtonStyle.Horizontal,
                    isFavorite = item.isFavorite,
                    scale = favoriteScale,
                    interactionSource = favoriteInteractionSource,
                    focusState = favoriteHFocusState,
                    onClick = callbacks.userData.onToggleFavorite,
                )
            }
        }
    }
}

/** Distinguishes the vertical (full-width, 52dp) from horizontal (fixed 200×56dp) play button. */
private enum class PlayButtonStyle { Vertical, Horizontal }

/** What the playlist's action-row download button does, decided once above the layouts. */
private enum class PlaylistDownloadAction { DOWNLOAD_SHEET, DELETE_DOWNLOADS }

/**
 * The small chevron button beside Play that opens the version picker
 * ([VersionPickerSheet]) — rendered only when the item carries more than one
 * version. Sized to the Play button's height so the pair reads as one control
 * (play this version / pick another).
 */
@Composable
private fun VersionPickerButton(
    style: PlayButtonStyle,
    onClick: () -> Unit,
) {
    PlayAdjacentButton(
        style = style,
        icon = Tabler.Outline.ChevronDown,
        label = stringResource(Res.string.detail_version_select),
        onClick = onClick,
    )
}

/** Shuffle beside Play: dispatches the playlist's playable entries in random order. */
@Composable
private fun ShufflePlaylistButton(
    style: PlayButtonStyle,
    onClick: () -> Unit,
) {
    PlayAdjacentButton(
        style = style,
        icon = Tabler.Outline.ArrowsShuffle,
        label = stringResource(Res.string.detail_shuffle_playlist),
        onClick = onClick,
    )
}

/**
 * The playlist's Download beside Play: the server's playlist opens the
 * download sheet (the ⋮ entry's twin), the offline copy opens the "Delete
 * downloads" confirm. A playlist with an entry on the device tints primary —
 * the row's downloaded marker.
 */
@Composable
private fun PlaylistDownloadButton(
    style: PlayButtonStyle,
    action: PlaylistDownloadAction,
    downloaded: Boolean,
    onOpenSheet: () -> Unit,
    onDeleteDownloads: () -> Unit,
) {
    val delete = action == PlaylistDownloadAction.DELETE_DOWNLOADS
    PlayAdjacentButton(
        style = style,
        icon = if (delete) Tabler.Outline.Trash else Tabler.Outline.Download,
        label = stringResource(if (delete) Res.string.detail_option_delete_downloads else Res.string.detail_option_download),
        onClick = if (delete) onDeleteDownloads else onOpenSheet,
        highlighted = downloaded,
    )
}

/**
 * The square icon button sized to the Play button's height (the pair reads as
 * one control). [highlighted] tints the icon primary — the row's downloaded
 * marker — instead of the resting on-surface.
 */
@Composable
private fun PlayAdjacentButton(
    style: PlayButtonStyle,
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    highlighted: Boolean = false,
) {
    val focusState = rememberTvFocusState(focusedScale = AnimationTokens.TvFocusScaleTransport)
    val shape = if (style == PlayButtonStyle.Vertical) ShapeCache.smooth14 else ShapeCache.smooth16
    // Height tracks Play's declared height (Minimal 56dp, Expressive 48dp)
    // so the pair still reads as one control; width follows the
    // secondary-tile size when declared. Null tokens keep the 52/56dp legacy.
    val appearance = LocalThemeAppearance.current
    val playHeight = appearance.primaryAction.playButtonHeight
        ?: if (style == PlayButtonStyle.Vertical) 52.dp else 56.dp
    val tileWidth = appearance.primaryAction.secondaryTileSize
        ?: appearance.primaryAction.playButtonHeight
        ?: 52.dp
    val baseModifier = Modifier.height(playHeight).width(tileWidth)
    Box(
        contentAlignment = Alignment.Center,
        modifier = baseModifier
            .clip(shape)
            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.15f))
            .then(focusState.focusModifier)
            .then(Modifier.tvFocusIndicator(focusState, shape))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            ),
    ) {
        Icon(
            icon,
            contentDescription = label,
            tint = if (highlighted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.size(22.dp),
        )
    }
}

/**
 * Non-clickable informational pill occupying the Read button's slot when a
 * book's format cannot be opened in-app (download-only) — keeps the row's
 * geometry stable and states why there is no Read action.
 */
@Composable
private fun DownloadOnlyBadge(style: PlayButtonStyle) {
    val shape = if (style == PlayButtonStyle.Vertical) ShapeCache.smooth14 else ShapeCache.smooth16
    val iconSize = if (style == PlayButtonStyle.Vertical) 22.dp else 24.dp
    val spacerSize = if (style == PlayButtonStyle.Vertical) 6.dp else 8.dp
    // Occupies Play's slot, so it tracks Play's token height like PlayButton.
    val appearance = LocalThemeAppearance.current
    val playHeight = appearance.primaryAction.playButtonHeight
        ?: if (style == PlayButtonStyle.Vertical) 52.dp else 56.dp
    val baseModifier = if (style == PlayButtonStyle.Vertical) {
        Modifier.fillMaxWidth().height(playHeight)
    } else {
        Modifier.height(playHeight).width(200.dp)
    }
    Box(
        modifier = baseModifier
            .clip(shape)
            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
        contentAlignment = Alignment.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                Tabler.Outline.Book,
                contentDescription = null,
                modifier = Modifier.size(iconSize),
                tint = MaterialTheme.colorScheme.onPrimary,
            )
            Spacer(Modifier.size(spacerSize))
            Text(
                text = stringResource(Res.string.detail_book_download_only),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onPrimary,
            )
        }
    }
}

/** Distinguishes vertical (weight 1f, 48dp) from horizontal (56×56dp) icon buttons. */
private enum class IconButtonStyle { Vertical, Horizontal }

@Composable
private fun PlayButton(
    style: PlayButtonStyle,
    label: String,
    icon: ImageVector = Tabler.Outline.PlayerPlay,
    canPlayPrimary: Boolean,
    progress: Float,
    playScale: Float,
    interactionSource: MutableInteractionSource,
    contentFocusRequester: FocusRequester?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    /** Horizontal-only: fill the row's remaining width instead of the fixed 200dp (tier-2 compact). */
    fillWidth: Boolean = false,
) {
    val isTv = LocalTvMode.current
    val playFocusState = rememberTvFocusState(focusedScale = AnimationTokens.TvFocusScaleButton)
    // Report the play target's focus into the trailer-preview port —
    // on TV (with `trailer_preview_on_focus` on) the hero's muted preview
    // mounts exactly while this button holds focus. The write is a no-op
    // for non-gated consumers (non-TV ignores the flag in the mount
    // machine); leaving composition drops it so a disposed button can never
    // leave a stale "focused" behind.
    val trailerFocusPort = LocalTrailerFocusPreview.current
    LaunchedEffect(playFocusState.isFocused) {
        trailerFocusPort.playTargetFocused = playFocusState.isFocused
    }
    DisposableEffect(Unit) {
        onDispose { trailerFocusPort.playTargetFocused = false }
    }
    // Play fill/geometry are primary-action tokens: Expressive paints the
    // flat neutral pill (full-pill geometry); Minimal is T3 Code's primary
    // button (accent fill, variant radius, pinned to its own tokens — the
    // artwork-derived ambient scheme replaces the root primary in this
    // subtree ~1s after mount, and the accent must stay exact T3 blue).
    val appearance = LocalThemeAppearance.current
    val legacyShape = if (style == PlayButtonStyle.Vertical) ShapeCache.smooth14 else ShapeCache.smooth16
    val shape = appearance.shape(
        AppearanceShape.MEDIUM,
        fallback = if (appearance.primaryAction.kind == PrimaryActionKind.NEUTRAL_CTA) CircleShape else legacyShape,
    )
    val iconSize = if (style == PlayButtonStyle.Vertical) 22.dp else 24.dp
    val spacerSize = if (style == PlayButtonStyle.Vertical) 6.dp else 8.dp

    // One resolved height for every orientation: the declared token height
    // applies in the horizontal row too, not just the vertical rail —
    // beside-tile heights key off the same token, so the row is one height.
    val playHeight = appearance.primaryAction.playButtonHeight
        ?: if (style == PlayButtonStyle.Vertical) 52.dp else 56.dp
    val baseModifier = if (style == PlayButtonStyle.Vertical) {
        Modifier.fillMaxWidth().height(playHeight)
    } else if (fillWidth) {
        Modifier.fillMaxWidth().height(playHeight)
    } else {
        Modifier.height(playHeight).width(200.dp)
    }

    Box(
        modifier = modifier.then(baseModifier)
            .clip(shape)
            .background(
                when {
                    isTv && playFocusState.isFocused -> MaterialTheme.colorScheme.onPrimary
                    canPlayPrimary -> appearance.primaryActionColor()
                    else -> appearance.primaryActionColor().copy(alpha = 0.45f)
                },
            )
            .then(
                contentFocusRequester?.let { Modifier.focusRequester(it) } ?: Modifier,
            )
            .then(playFocusState.focusModifier)
            .then(Modifier.tvFocusIndicator(playFocusState, shape, color = MaterialTheme.colorScheme.onPrimary))
            .graphicsLayer { scaleX = playScale; scaleY = playScale }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = true,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (progress > 0f) {
            // Feathered trailing edge (V-30): the progress fill's hard
            // rectangle edge read as a rendering seam split across the pill.
            val progressFill = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.15f)
            val featherBrush = remember(progressFill) {
                androidx.compose.ui.graphics.Brush.horizontalGradient(
                    colorStops = arrayOf(
                        0.0f to progressFill,
                        0.82f to progressFill,
                        1.0f to androidx.compose.ui.graphics.Color.Transparent,
                    ),
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(progress)
                    .align(Alignment.CenterStart)
                    .background(featherBrush),
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            val playContentColor = when {
                isTv && playFocusState.isFocused -> MaterialTheme.colorScheme.primary
                else -> appearance.primaryActionContentColor()
            }
            Icon(
                icon,
                contentDescription = null,
                modifier = Modifier.size(iconSize),
                tint = playContentColor,
            )
            Spacer(Modifier.size(spacerSize))
            Text(
                label,
                style = appearance.playLabelStyle(MaterialTheme.typography.titleMedium),
                color = playContentColor,
            )
        }
    }
}

@Composable
private fun MarkWatchedButton(
    style: IconButtonStyle,
    isPlayed: Boolean,
    scale: Float,
    interactionSource: MutableInteractionSource,
    focusState: com.raulshma.jellyplay.core.ui.tv.TvFocusState,
    /** BOOK items read "finished" instead of "watched" in the a11y copy. */
    isBook: Boolean = false,
    onClick: () -> Unit,
) {
    val confirmHaptic = rememberConfirmHaptic()
    val isTv = LocalTvMode.current
    // Secondary tiles sit on surfaceContainerHigh under the neutral-CTA /
    // flat-panel rows (tonal steps, no translucent wash); flat-panel rows
    // add the outline hairline on the variant radius.
    val appearance = LocalThemeAppearance.current
    val panelStroke = appearance.panelHairline()
    val shape = when {
        appearance.primaryAction.kind == PrimaryActionKind.NEUTRAL_CTA -> ShapeCache.smooth16
        else -> appearance.shape(
            AppearanceShape.MEDIUM,
            fallback = if (style == IconButtonStyle.Vertical) ShapeCache.smooth12 else ShapeCache.smooth16,
        )
    }
    // Tiles beside Play match Play's height exactly: declared tile size,
    // else Play's height, else legacy (56dp square horizontal / 48dp
    // vertical). Rows with no tokens keep the legacy sizes untouched.
    val tileSize = appearance.primaryAction.secondaryTileSize
        ?: appearance.primaryAction.playButtonHeight
    val baseModifier = if (style == IconButtonStyle.Vertical) {
        Modifier.fillMaxWidth().height(tileSize ?: 48.dp)
    } else {
        Modifier.size(tileSize ?: 56.dp)
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = baseModifier
            .clip(shape)
            .background(
                if (appearance.primaryAction.kind == PrimaryActionKind.NEUTRAL_CTA || appearance.flatPanels) {
                    MaterialTheme.colorScheme.surfaceContainerHigh
                } else {
                    MaterialTheme.colorScheme.onSurface.copy(alpha = 0.15f)
                },
            )
            .appearanceBorder(panelStroke, shape)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .then(focusState.focusModifier)
            .then(Modifier.tvFocusIndicator(focusState, shape))
            .clickable(interactionSource = interactionSource, indication = null, onClick = { confirmHaptic(); onClick() }),
    ) {
        val contentDescription = when {
            isBook && isPlayed -> stringResource(Res.string.detail_cd_mark_as_unfinished)
            isBook -> stringResource(Res.string.detail_cd_mark_as_finished)
            isPlayed -> stringResource(Res.string.detail_cd_mark_as_unwatched)
            else -> stringResource(Res.string.detail_cd_mark_as_watched)
        }
        Icon(
            if (isPlayed) Tabler.Outline.Eye else Tabler.Outline.EyeOff,
            contentDescription = contentDescription,
            tint = if (isPlayed) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun FavoriteButton(
    style: IconButtonStyle,
    isFavorite: Boolean,
    scale: Float,
    interactionSource: MutableInteractionSource,
    focusState: com.raulshma.jellyplay.core.ui.tv.TvFocusState,
    onClick: () -> Unit,
) {
    val confirmHaptic = rememberConfirmHaptic()
    val appearance = LocalThemeAppearance.current
    val panelStroke = appearance.panelHairline()
    val shape = when {
        appearance.primaryAction.kind == PrimaryActionKind.NEUTRAL_CTA -> ShapeCache.smooth16
        else -> appearance.shape(
            AppearanceShape.MEDIUM,
            fallback = if (style == IconButtonStyle.Vertical) ShapeCache.smooth12 else ShapeCache.smooth16,
        )
    }
    // Same resolved tile size as MarkWatchedButton (see there): beside Play
    // the tile height always equals Play's height on token rows.
    val tileSize = appearance.primaryAction.secondaryTileSize
        ?: appearance.primaryAction.playButtonHeight
    val baseModifier = if (style == IconButtonStyle.Vertical) {
        Modifier.fillMaxWidth().height(tileSize ?: 48.dp)
    } else {
        Modifier.size(tileSize ?: 56.dp)
    }
    // Heart swap: a tiny scale crossfade between outline/filled, so the toggle
    // reads as an event rather than an icon swap. Specs captured in composition
    // (transitionSpec is not composable).
    val heartFadeSpec = MaterialTheme.motionScheme.fastEffectsSpec<Float>()
    val heartScaleSpec = MaterialTheme.motionScheme.fastSpatialSpec<Float>()

    Box(
        contentAlignment = Alignment.Center,
        modifier = baseModifier
            .clip(shape)
            .background(
                if (appearance.primaryAction.kind == PrimaryActionKind.NEUTRAL_CTA || appearance.flatPanels) {
                    MaterialTheme.colorScheme.surfaceContainerHigh
                } else {
                    MaterialTheme.colorScheme.onSurface.copy(alpha = 0.15f)
                },
            )
            .appearanceBorder(panelStroke, shape)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .then(focusState.focusModifier)
            .then(Modifier.tvFocusIndicator(focusState, shape))
            .clickable(interactionSource = interactionSource, indication = null, onClick = { confirmHaptic(); onClick() }),
    ) {
        AnimatedContent(
            targetState = isFavorite,
            transitionSpec = {
                (
                    fadeIn(animationSpec = heartFadeSpec) +
                        scaleIn(
                            initialScale = 0.7f,
                            animationSpec = heartScaleSpec,
                        )
                    ).togetherWith(
                    fadeOut(animationSpec = heartFadeSpec) +
                        scaleOut(
                            targetScale = 0.7f,
                            animationSpec = heartScaleSpec,
                        ),
                )
            },
            label = "favoriteHeartSwap",
        ) { favorite ->
            Icon(
                if (favorite) Tabler.Filled.Heart else Tabler.Outline.Heart,
                contentDescription = stringResource(Res.string.detail_cd_favorite),
                tint = if (favorite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

/**
 * Informational badge advertising that intro/credits skip points are available
 * for this item. Rendered alongside primary metadata (year, runtime, rating)
 * only when at least one segment resolved. Static (non-focusable) with a subtle
 * primary-tinted container and track-skip icon.
 *
 * @param hasIntro true when an INTRO segment was resolved.
 * @param hasCredits true when an OUTRO (credits) segment was resolved.
 */
/** The skip-availability label, or null when neither segment resolved. */
@Composable
internal fun segmentAvailabilityLabel(hasIntro: Boolean, hasCredits: Boolean): String? = when {
    !hasIntro && !hasCredits -> null
    hasIntro && hasCredits -> stringResource(Res.string.detail_skip_available_both)
    hasIntro -> stringResource(Res.string.detail_skip_available_intro)
    else -> stringResource(Res.string.detail_skip_available_credits)
}

@Composable
internal fun SegmentAvailabilityChip(
    hasIntro: Boolean,
    hasCredits: Boolean,
    modifier: Modifier = Modifier,
) {
    val label = segmentAvailabilityLabel(hasIntro, hasCredits) ?: return
    Box(
        modifier = modifier
            .clip(ShapeCache.smooth8)
            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.15f))
            .padding(horizontal = 7.dp, vertical = 2.5.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(
                Tabler.Outline.PlayerTrackNext,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(13.dp),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

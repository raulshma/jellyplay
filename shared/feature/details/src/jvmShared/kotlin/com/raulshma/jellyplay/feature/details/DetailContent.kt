package com.raulshma.jellyplay.feature.details

import androidx.compose.animation.EnterExitState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.TopAppBarDefaults
import com.raulshma.jellyplay.core.ui.components.PullToRefreshBox
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.raulshma.jellyplay.core.data.util.ImageUrlProvider
import com.raulshma.jellyplay.core.model.MediaType
import com.raulshma.jellyplay.core.model.MediaStream
import com.raulshma.jellyplay.core.model.isAudioType
import com.raulshma.jellyplay.core.designsystem.theme.LocalThemeAppearance
import com.raulshma.jellyplay.core.designsystem.theme.backgroundBrush
import com.raulshma.jellyplay.core.ui.adaptive.LocalAdaptiveInfo
import com.raulshma.jellyplay.core.ui.adaptive.WindowSizeClass
import com.raulshma.jellyplay.core.ui.adaptive.contentPadding
import com.raulshma.jellyplay.core.ui.components.DelayedLoadingScreen
import com.raulshma.jellyplay.core.ui.components.ErrorScreen
import com.raulshma.jellyplay.core.ui.components.LoadingScreen
import com.raulshma.jellyplay.core.ui.components.LocalAnimatedVisibilityScope
import com.raulshma.jellyplay.core.ui.components.SharedArtworkHandoff
import com.raulshma.jellyplay.core.ui.components.artworkTransitionsEnabled
import com.raulshma.jellyplay.core.ui.components.floatingNavClearanceDp
import com.raulshma.jellyplay.core.ui.navigation.Route
import com.raulshma.jellyplay.core.ui.tv.LocalTvMode
import com.raulshma.jellyplay.core.ui.tv.input.onDpadKeyEvent
import com.raulshma.jellyplay.core.ui.tv.tryRequestFocus
import com.raulshma.jellyplay.core.ui.tv.tvFocusGroupRestorer
import com.composables.icons.tabler.Tabler
import com.composables.icons.tabler.outline.AlertTriangle
import com.raulshma.jellyplay.core.designsystem.theme.rememberDetailEntrance
import com.raulshma.jellyplay.core.ui.animation.FadeThroughAnimatedContent
import com.raulshma.jellyplay.feature.details.generated.resources.Res
import com.raulshma.jellyplay.feature.details.generated.resources.detail_share_via
import org.jetbrains.compose.resources.stringResource

/**
 * Max frames to wait for the detail content's [FocusRequester] to attach on TV
 * before giving up the focus request. ~0.3s at 60fps. See [DetailContent].
 */
private const val FOCUS_REQUEST_RETRY_FRAMES = 20

/**
 * The private orchestrator for the media-detail content tree.
 *
 * Receives only [state] + [callbacks] bundles (two parameters instead of the
 * former 50 flat ones) so the Compose compiler treats it as skippable and
 * children stop recomposing on every unrelated lambda reallocation.
 *
 * Behaviour is identical to the former `DetailContent` in `MediaDetailScreen.kt`;
 * scroll, backdrop, top-bar, download-dialog, and TV-focus concerns have been
 * hoisted into sibling files. The portrait/landscape layout branches are
 * de-duplicated so [DetailContentBody] is invoked exactly once per branch.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DetailContent(
    state: DetailContentState,
    callbacks: DetailContentCallbacks,
    availableStorageProvider: suspend (isAudio: Boolean) -> Long,
    /**
     * The process-wide playback seams ([MediaDetailPlaybackSeams]) the
     * content tree's play-adjacent reads consume — the queue seeding behind
     * the ⋮ menu's play-next/play-last entries and the SyncPlay veto over
     * "Play (with pre-rolls)" — threaded from the screen's one bundle
     * instead of mid-body `koinInject` pulls (the recorded Detail play
     * sequencer decision).
     */
    seams: MediaDetailPlaybackSeams,
) {
    val item = state.core.detail?.item
    val listState = rememberLazyListState()
    val isAudio = item?.mediaType?.isAudioType == true
    val isAlbum = item?.mediaType == MediaType.ALBUM
    val isSeries = item?.mediaType == MediaType.SERIES

    val adaptiveInfo = LocalAdaptiveInfo.current
    val isExpanded = adaptiveInfo.windowSizeClass != WindowSizeClass.Compact
    val isTv = LocalTvMode.current
    // Freeze the tapped source before any lazy item composes. Start fetching
    // the full artwork immediately, but keep heavy sections and their own
    // entrances off the moving frames. The visibility state follows navigation
    // (including interruptions) without a timer or per-frame recomposition.
    val tapped = remember(state.itemId) { SharedArtworkHandoff.peek(state.itemId) }
    val artwork = tapped?.takeIf { it.sharedElementKey != null && artworkTransitionsEnabled() }
    val returning = remember(state.itemId) { item != null }
    val entering = !returning && artwork != null &&
        LocalAnimatedVisibilityScope.current?.transition?.currentState == EnterExitState.PreEnter
    val contentVisible = item != null && !entering
    val scrollState = rememberDetailScrollState(listState, contentVisible)

    // Options-menu open state, lifted so the backdrop can hold its ambient
    // trailer still while the menu is up (V-29 — the artwork changed behind
    // the open panel).
    var optionsMenuOpen by remember { mutableStateOf(false) }

    val mediaType = item?.mediaType ?: artwork?.mediaType
    val seriesId = if (item != null) item.seriesId else artwork?.seriesId
    val targetBackdropId = seriesId?.takeIf { mediaType != null && showsParentSeriesContext(mediaType) }
        ?: state.itemId

    val contentFocusRequester = remember { FocusRequester() }
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior(rememberTopAppBarState())

    if (isTv) {
        LaunchedEffect(contentVisible) {
            if (!contentVisible) return@LaunchedEffect
            // The Play button carrying contentFocusRequester lives inside
            // AnimatedVisibility(contentVisible), so it may not be composed/
            // attached on the very frame contentVisible flips true. Poll once
            // per frame until the requester attaches (or up to
            // [FOCUS_REQUEST_RETRY_FRAMES] frames — ~0.3s at 60fps) so the
            // focus request is not silently swallowed by tryRequestFocus.
            //
            // FocusRequester has no public isAttached() API, so a frame-bounded
            // retry loop is the canonical workaround.
            repeat(FOCUS_REQUEST_RETRY_FRAMES) {
                withFrameNanos { }
                if (contentFocusRequester.tryRequestFocus("detail_content")) return@LaunchedEffect
            }
        }
    }

    // Share seam: chooser title pre-resolved in composition; the Android
    // actual keeps the legacy ACTION_SEND chooser body, desktop is a no-op.
    val shareMedia = rememberShareMediaAction(
        itemId = state.itemId,
        chooserTitle = stringResource(Res.string.detail_share_via),
    )

    // The TV focus-gated trailer preview's port — the single holder
    // instance the Play button (deep in the body) writes and DetailBackdrop
    // reads; provided below so the button's writes reach it on both the
    // touch and TV branches.
    val trailerFocusPreview = remember { TrailerFocusPreviewState() }

    // Manual up-next queue (the player drains it queue-first). The controller
    // is process-wide, so "play next" here feeds the player's queue sheet even
    // before the player opens — it arrives on the screen's [seams] bundle.
    fun enqueueInQueue(item: com.raulshma.jellyplay.core.model.MediaItem?, next: Boolean) {
        if (item == null) return
        val queueItem = com.raulshma.jellyplay.core.data.playback.VideoQueueItem(
            itemId = item.id,
            title = item.name,
            subtitle = item.seriesName ?: item.year?.toString(),
            imageUrl = callbacks.artwork.urls.poster(item, maxWidth = 300),
            runTimeTicks = item.runTimeTicks,
        )
        if (next) seams.videoQueue.enqueueNext(queueItem) else seams.videoQueue.enqueueLast(queueItem)
    }

    // "Play (with pre-rolls)": the SyncPlay veto is host-level (the
    // process-wide SyncPlayManager on the [seams] bundle) — a group session
    // owns the playback order, so the per-invocation intro override is
    // meaningless there. The media-type + offline gates live with the menu
    // entry ([MediaOptionsMenu.offersPlayWithPrerolls]).

    val mediaOptions = rememberMediaOptions(
        onPlayNextInQueue = {
            enqueueInQueue(item, next = true)
        },
        onPlayLastInQueue = {
            enqueueInQueue(item, next = false)
        },
        canPlayWithPrerolls = !isSeries && !seams.syncPlayManager.isInSyncPlaySession,
        onPlayWithPrerolls = callbacks.playback.onPlayWithPrerolls,
        item = item,
        detail = state.core.detail,
        itemId = state.itemId,
        isAudio = isAudio,
        isSeries = isSeries,
        seasons = state.core.seasons,
        preferences = state.preferences,
        isDownloading = state.downloads.isDownloading,
        isDownloadingSeries = state.downloads.isDownloadingSeries,
        canManageSeries = state.canManageSeries,
        canDeleteDownloadedSeries = state.core.origin?.isLocal == true &&
            isSeries &&
            (state.core.detailContext?.seriesAggregate?.downloadedEpisodeCount ?: 0) > 0,
        canEditMetadata = state.core.capabilities.remoteDiscovery,
        canRefreshMetadata = state.core.canManageMetadata && state.core.capabilities.remoteDiscovery,
        canIdentify = state.core.canManageMetadata && state.core.capabilities.remoteDiscovery &&
            (item?.mediaType == MediaType.SERIES || item?.mediaType == MediaType.MOVIE),
        canPickVersion = !isAudio && !isSeries && (state.core.detail?.mediaSources?.size ?: 0) > 1,
        onVersionPicker = callbacks.playback.onOpenVersionPicker,
        // The Merge/Split endpoints are Movies-only server-side
        // (/Videos/MergeVersions, /Videos/{id}/AlternateSources) and
        // admin-gated (RequiresElevation) — the same gate the refresh/identify
        // entries resolve. Split only applies to an already-merged item.
        canMergeVersions = state.core.canManageMetadata && state.core.capabilities.remoteDiscovery &&
            item?.mediaType == MediaType.MOVIE,
        onMergeVersions = callbacks.metadata.onOpenMergeVersions,
        canSplitVersions = state.core.canManageMetadata && state.core.capabilities.remoteDiscovery &&
            item?.mediaType == MediaType.MOVIE && (state.core.detail?.mediaSources?.size ?: 0) > 1,
        onSplitVersions = callbacks.metadata.onSplitVersions,
        canAddToPlaylist = state.core.capabilities.remoteDiscovery,
        canAddToCollection = state.core.capabilities.remoteDiscovery,
        canInstantMix = isAudio && state.core.capabilities.remoteDiscovery,
        canStartRadio = isAudio && state.core.capabilities.remoteDiscovery,
        canStartWatchParty = state.core.capabilities.remoteWorkAllowed && item?.mediaType != MediaType.PLAYLIST,
        isOffline = state.core.origin?.isLocal == true,
        onClose = { /* menus close themselves */ },
        onEditClick = callbacks.navigation.onEditClick,
        onShare = shareMedia,
        onDownload = callbacks.download.onOpenDownloadPicker,
        onDownloadSeries = callbacks.download.onDownloadSeriesClick,
        onDeleteDownload = callbacks.download.onDeleteDownload,
        onDeleteDownloadedSeries = callbacks.download.onDeleteDownloadedEpisodes,
        onHideFromNextUp = callbacks.userData.onHideFromNextUp,
        onShowFromNextUp = callbacks.userData.onShowFromNextUp,
        onHideFromContinueWatching = callbacks.userData.onHideFromContinueWatching,
        onShowFromContinueWatching = callbacks.userData.onShowFromContinueWatching,
        spoilerGuardEnabled = callbacks.userData.spoilerGuardEnabled,
        canToggleSpoilerGuard = callbacks.userData.canToggleSpoilerGuard,
        onToggleSpoilerGuard = callbacks.userData.onToggleSpoilerGuard,
        hiddenContentEnabled = callbacks.userData.hiddenContentEnabled,
        canToggleHiddenContent = callbacks.userData.canToggleHiddenContent,
        onToggleHiddenContent = callbacks.userData.onToggleHiddenContent,
        leavingSoonEntry = callbacks.userData.leavingSoonEntry,
        leavingSoonActionsAvailable = callbacks.userData.leavingSoonActionsAvailable,
        onKeepLeavingSoon = callbacks.userData.onKeepLeavingSoon,
        onPostponeLeavingSoon = callbacks.userData.onPostponeLeavingSoon,
        onMarkLeavingSoon = callbacks.userData.onMarkLeavingSoon,
        onRequestLeavingSoonRemoval = callbacks.userData.onRequestLeavingSoonRemoval,
        onOpenVideoBookmarks = callbacks.navigation.onOpenVideoBookmarks,
        onHideDetailUpNext = callbacks.userData.onHideDetailUpNext,
        onShowDetailUpNext = callbacks.userData.onShowDetailUpNext,
        // The per-series notify entry rides the platform seam — desktop
        // (no notification stack) never sees it.
        seriesNotificationsEnabled = state.core.seriesNotificationsEnabled,
        platformSupportsNotifications = platformHasNotificationStack,
        onToggleSeriesNotifications = callbacks.userData.onToggleSeriesNotifications,
        onManageSeries = callbacks.navigation.onManageSeries,
        onRefreshMetadata = callbacks.metadata.onRefreshMetadata,
        onIdentify = callbacks.metadata.onIdentify,
        onTechnicalInfo = { callbacks.navigation.onNavigate(Route.MediaInfo(state.itemId)) },
        onAddToPlaylist = callbacks.addTo.onAddToPlaylist,
        onAddToCollection = callbacks.addTo.onAddToCollection,
        onStartInstantMix = callbacks.playback.onStartInstantMix,
        onStartRadio = callbacks.playback.onStartRadio,
        onStartWatchParty = callbacks.playback.onStartWatchParty,
        canRenamePlaylist = item?.mediaType == MediaType.PLAYLIST && state.core.capabilities.remoteDiscovery,
        onRenamePlaylist = callbacks.playlist.onOpenRenameDialog,
        canDeletePlaylist = item?.mediaType == MediaType.PLAYLIST &&
            state.core.capabilities.remoteDiscovery &&
            state.core.detail?.canDelete != false,
        onDeletePlaylist = callbacks.playlist.onOpenDeleteDialog,
        playlistEntries = state.core.playlistState.entries,
        isDownloadingPlaylist = state.downloads.isDownloadingPlaylist,
        onDownloadPlaylist = callbacks.download.onOpenPlaylistDownload,
        onDeletePlaylistDownloads = callbacks.download.onDeletePlaylistDownloads,
        // The Seerr report-issue entry: pref-gated + connected, and the
        // viewer must be able to view or create issues for it to exist at all.
        canReportIssue = state.core.showSeerrReportButton && state.core.isSeerrConnected &&
            state.core.capabilities.remoteDiscovery &&
            (state.core.seerrTitleIssues.viewer?.canViewIssues == true ||
                state.core.seerrTitleIssues.viewer?.canCreateIssues == true),
        reportIssueBadge = if (state.core.showSeerrIssueIndicator) state.core.seerrTitleIssues.badge else null,
        reportIssueAccent = state.core.showSeerrIssueIndicator && state.core.seerrTitleIssues.badge != null,
        onReportIssue = callbacks.seerr.onReportIssue,
        // *arr item-menu entries: the tracked probes + server
        // latches the arrServerResolve enrichment wrote; unknown (null)
        // tracked state hides both Manage and Add.
        canManageMovie = state.core.capabilities.remoteDiscovery &&
            item?.mediaType == MediaType.MOVIE && state.core.arrMovieTracked == true,
        canAddToRadarr = state.core.capabilities.remoteDiscovery &&
            item?.mediaType == MediaType.MOVIE && state.core.arrMovieTracked == false &&
            state.core.radarrServersResolved,
        canAddToSonarr = state.core.capabilities.remoteDiscovery &&
            item?.mediaType == MediaType.SERIES && state.core.arrSeriesTracked == false &&
            state.core.sonarrServersResolved,
        onManageMovie = callbacks.navigation.onManageMovie,
        onAddToArr = callbacks.arr.onAddToArr,
        canSearchReleases = state.core.capabilities.remoteDiscovery && when (item?.mediaType) {
            MediaType.MOVIE -> state.core.arrMovieTracked == true
            MediaType.EPISODE -> state.core.sonarrServersResolved &&
                item.seasonNumber != null && item.episodeNumber != null
            else -> false
        },
        onSearchReleases = callbacks.arr.onSearchReleases,
    )

    // ── promoted rail resolution ─────────────────────────────────────
    // The promoted subset of [mediaOptions] lifts into the landscape rail; the
    // ⋮ menu suppresses exactly those ids while the rail shows them (no
    // dupes). Which preset promotes is the detail_promoted_rail_source pref
    // (DEFAULT = the shipped fixed set); Effective only where the rail exists
    // — the landscape body — and gated on the display preference; both off →
    // the ⋮ list passes through unchanged.
    val showsLandscapeRail = isExpanded && adaptiveInfo.isLandscape
    val promotedOptionIds = if (showsLandscapeRail && state.preferences.showPromotedActionsLandscape) {
        promotedIdsFor(state.preferences.promotedRailSource).toSet()
    } else {
        emptySet()
    }
    val overflowOptions = remember(mediaOptions, promotedOptionIds) { mediaOptions.excludingIds(promotedOptionIds) }
    val promotedActions = remember(mediaOptions, promotedOptionIds) { mediaOptions.promotedOptions(promotedOptionIds) }

    val appearance = com.raulshma.jellyplay.core.designsystem.theme.LocalThemeAppearance.current
    val backgroundColorState = scrollState.backgroundColorState
    val backgroundModifier = remember(appearance) {
        val variantBrush = appearance.backgroundBrush()
        if (variantBrush != null) {
            Modifier.background(variantBrush)
        } else {
            // Read the snapshot state inside drawBehind so a scroll-driven
            // background-colour change re-draws without recomposing DetailContent.
            Modifier.drawBehind { drawRect(backgroundColorState.value) }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .then(backgroundModifier)
            .onDpadKeyEvent(
                onBack = { e ->
                    if (e.isKeyUp) { callbacks.navigation.onBack() }
                    true
                },
            ),
    ) {
        // Loading / error overlays are only painted while there is no content yet
        // (contentVisible == false). Once detail resolves the content tree renders and any
        // subsequent Refreshing / Loaded / silent-failure state is invisible underneath it.
        // On TV the loading surface must be focusable (LoadingScreen grabs focus) so the
        // D-pad isn't orphaned until data arrives; on touch a delayed spinner keeps fast
        // loads from flickering.
        FadeThroughAnimatedContent(
            targetState = when {
                !contentVisible && state.core.loadState is DetailUiLoadState.Loading -> "loading"
                !contentVisible && state.core.loadState is DetailUiLoadState.Error -> "error"
                else -> "none"
            },
            label = "detailOverlay",
        ) { extracted ->
        when (extracted) {
            "loading" -> {
                if (isTv) {
                    LoadingScreen(modifier = Modifier.fillMaxSize())
                } else {
                    DelayedLoadingScreen(modifier = Modifier.fillMaxSize())
                }
            }
            "error" -> {
                val loadError = state.core.loadState as? DetailUiLoadState.Error
                ErrorScreen(
                    message = loadError?.message.orEmpty(),
                    onRetry = if (loadError?.accessDenied == true) null else callbacks.screen.onRetry,
                    icon = Tabler.Outline.AlertTriangle,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            else -> {
                // Content renders below; overlays stay hidden.
            }
        }
        }

        // Books ship no 16:9 backdrop — the portrait cover IS the hero art, so
        // every book hero sources the PRIMARY (cover) art below. Large screens
        // (tablet/TV/desktop) keep the blurred cover-mode hero plus the poster
        // card; compact phones crop the cover sharp edge-to-edge and drop the
        // poster card (the portrait hero's hideBookPoster) since the hero
        // already shows it.
        val isBook = mediaType == MediaType.BOOK
        // Missing-backdrop fallback (V-21): an item with no backdrop tag (and
        // no on-disk backdrop) rendered a full-height black void — the hero
        // band was empty scrim. The poster then fills the band blurred (the
        // book BLURRED treatment), so the hero always carries art. Episodes
        // resolve through the series id (raw getter below) and are untouched.
        val posterFallbackHero = !isBook && item != null &&
            !(showsParentSeriesContext(item.mediaType) && item.seriesId != null) &&
            item.imageTags.backdrop == null && state.core.assets.backdropPath == null
        val coverHero = when {
            posterFallbackHero -> BookCoverHero.BLURRED
            !isBook -> BookCoverHero.NONE
            !isTv && !isExpanded -> BookCoverHero.SHARP
            else -> BookCoverHero.BLURRED
        }
        // Item-backed ids resolve through the bundle's tag-aware resolver
        // (books render their Primary cover, everything else the Backdrop);
        // the parent-series leg (episodes/seasons render the SERIES backdrop —
        // MediaImageTags carries no series backdrop tag) stays the raw untagged
        // getter on [ArtworkCallbacks] (an id this scope holds no MediaItem
        // for), same target id as before. Remembered on the item (not its id)
        // so a tag change re-keys, per the bundle-resolver pattern.
        val targetsBackdrop = artwork?.target == SharedArtworkHandoff.Target.BACKDROP ||
            coverHero == BookCoverHero.SHARP
        val posterHandoff = artwork?.takeUnless { targetsBackdrop }
        val backdropHandoff = artwork?.takeIf { targetsBackdrop }
        val backdropSeed = backdropHandoff?.takeIf {
            it.matchesBackdrop || coverHero == BookCoverHero.SHARP
        }
        val getBackdropUrl = remember(item, isBook, posterFallbackHero, backdropSeed, callbacks.artwork) {
            { backdropId: String ->
                when {
                    item != null && backdropId == item.id && isBook ->
                        callbacks.artwork.urls.poster(item)
                    item != null && backdropId == item.id && posterFallbackHero ->
                        callbacks.artwork.urls.poster(item)
                    item != null && backdropId == item.id ->
                        callbacks.artwork.urls.backdrop(item)
                    item == null && backdropSeed != null ->
                        backdropSeed.url
                    else -> callbacks.artwork.getBackdropUrl(backdropId)
                }
            }
        }
        // Matches Home's wide-row backdrop URL (`maxWidth = WIDE_CARD_BACKDROP_WIDTH`)
        // so DetailBackdrop's `placeholderMemoryCacheKey` hits Coil's memory cache
        // while the full-resolution backdrop decodes (books reuse their poster URL).
        val getPlaceholderBackdropUrl = remember(item, isBook, posterFallbackHero, backdropSeed, callbacks.artwork) {
            { backdropId: String ->
                when {
                    backdropSeed != null -> backdropSeed.url
                    item != null && backdropId == item.id && isBook ->
                        callbacks.artwork.urls.poster(item)
                    item != null && backdropId == item.id && posterFallbackHero ->
                        callbacks.artwork.urls.poster(item)
                    item != null && backdropId == item.id ->
                        callbacks.artwork.urls.backdrop(
                            item,
                            maxWidth = ImageUrlProvider.WIDE_CARD_BACKDROP_WIDTH,
                        )
                    else -> callbacks.artwork.getWideCardBackdropUrl(backdropId)
                }
            }
        }
        DetailBackdropHost(
            targetBackdropId = targetBackdropId,
            backdropBlurHash = if (isBook || posterFallbackHero) item?.blurHashes?.primary else item?.blurHashes?.backdrop,
            getBackdropUrl = getBackdropUrl,
            getPlaceholderBackdropUrl = getPlaceholderBackdropUrl,
            preferences = state.preferences,
            scrollState = scrollState,
            localBackdropPath = if (isBook) state.core.assets.posterPath else state.core.assets.backdropPath,
            coverHero = coverHero,
            trailerFocusPreview = trailerFocusPreview,
            suppressAmbientPreview = optionsMenuOpen,
            handoff = backdropHandoff,
        )

        // The port reaches the Play button through the composition
        // local (the holder itself travels to the backdrop as a parameter
        // above) — the local scopes exactly the body subtrees that render
        // the button.
        CompositionLocalProvider(LocalTrailerFocusPreview provides trailerFocusPreview) {
            // Pull-to-refresh lets the user force a fresh fetch (invalidating the
            // in-memory caches) by pulling the content down. Disabled on TV — the
            // D-pad has no drag gesture, and the LazyColumn's tvFocusRestorer stays
            // the outermost modifier there.
            if (!isTv) {
                PullToRefreshBox(
                    isRefreshing = state.core.loadState is DetailUiLoadState.Refreshing,
                    onRefresh = callbacks.screen.onRefresh,
                    modifier = Modifier.fillMaxSize(),
                ) {
                    DetailScrollContent(
                        state = state,
                        callbacks = callbacks,
                        listState = listState,
                        scrollState = scrollState,
                        contentVisible = contentVisible,
                        contentFocusRequester = contentFocusRequester,
                        isExpanded = isExpanded,
                        isTv = isTv,
                        item = item,
                        isAudio = isAudio,
                        isAlbum = isAlbum,
                        promotedActions = promotedActions,
                        posterHandoff = posterHandoff,
                    )
                }
            } else {
                DetailScrollContent(
                    state = state,
                    callbacks = callbacks,
                    listState = listState,
                    scrollState = scrollState,
                    contentVisible = contentVisible,
                    contentFocusRequester = contentFocusRequester,
                    isExpanded = isExpanded,
                    isTv = isTv,
                    item = item,
                    isAudio = isAudio,
                    isAlbum = isAlbum,
                    promotedActions = promotedActions,
                    posterHandoff = posterHandoff,
                )
            }
        }

        DetailTopBar(
            itemName = item?.name ?: "",
            scrollState = scrollState,
            onBack = callbacks.navigation.onBack,
            mediaOptions = overflowOptions,
            contentFocusRequester = contentFocusRequester,
            scrollBehavior = scrollBehavior,
            // The mute chip exists only while theme audio is actually
            // audible; its icon reflects the per-series memory (the same
            // theme-source keying the VM's enrichment gate uses).
            themeMusicVisible = state.core.themeMusicPlaying,
            themeMusicMuted = state.preferences.isThemeMusicMutedFor(
                item?.seriesId ?: state.itemId,
            ),
            onToggleThemeMusicMuted = callbacks.screen.onToggleThemeMusicMuted,
            onOptionsMenuOpenChange = { optionsMenuOpen = it },
        )
    }

    if (state.downloads.downloadPicker.visible) {
        val source = state.core.detail?.mediaSources?.firstOrNull()
        // External/deliverable subtitle streams eligible for offline bundling.
        // Shares MediaStream.isBundleableSubtitle with the download writer + sync
        // comparator so the multi-select shows exactly the subtitles that save.
        val subtitleStreams: List<MediaStream> = remember(source) {
            source?.mediaStreams
                ?.filter { it.isBundleableSubtitle }
                ?: emptyList()
        }
        DownloadPickerSheet(
            fileSize = source?.size,
            isAudio = isAudio,
            availableStorageProvider = availableStorageProvider,
            subtitleStreams = subtitleStreams,
            pendingQuality = state.downloads.downloadPicker.quality,
            pendingSubtitleSelection = state.downloads.downloadPicker.subtitleSelection,
            onPendingQualityChange = callbacks.download.onPendingQualityChange,
            onPendingSubtitleSelectionChange = callbacks.download.onPendingSubtitleSelectionChange,
            onConfirm = { callbacks.download.onDownloadClick() },
            onDismiss = callbacks.download.onDismissDownloadPicker,
        )
    }
}

/**
 * The scrollable detail body (spacer + body items). Extracted so the
 * touch path can wrap it in a [PullToRefreshBox] while the TV path keeps the
 * [LazyColumn] at the top of the modifier chain (for [tvFocusRestorer]).
 *
 * The portrait body is VIRTUALIZED: each logical section is its own list item
 * ([detailBodyPortraitItems]) and the compact episode list is individual items
 * in the same list — only the viewport's sections compose on open. The
 * expanded-width two-pane body keeps the former single-item composition (see
 * the branch comment below). The body reads the merged content view (base +
 * the late-enrichment leaves) so a late enrichment landing re-executes this
 * scope — never the content root above it.
 */
@Composable
private fun DetailScrollContent(
    state: DetailContentState,
    callbacks: DetailContentCallbacks,
    listState: androidx.compose.foundation.lazy.LazyListState,
    scrollState: DetailScrollState,
    contentVisible: Boolean,
    contentFocusRequester: androidx.compose.ui.focus.FocusRequester,
    isExpanded: Boolean,
    isTv: Boolean,
    item: com.raulshma.jellyplay.core.model.MediaItem?,
    isAudio: Boolean,
    isAlbum: Boolean,
    /** The ⋮ options' promoted subset for the landscape rail (empty = none). */
    promotedActions: List<MediaOption>,
    posterHandoff: SharedArtworkHandoff.Entry? = null,
) {
    val adaptiveInfo = LocalAdaptiveInfo.current
    val isLandscapeBody = isExpanded && adaptiveInfo.isLandscape

    // The late-enrichment sub-flow: this scope re-executes on a late landing
    // (the flattened body's admission + the seasons band fold read the merged
    // view) while the content root above does not — the root collects the base
    // projection, which collapses those emissions before they reach it.
    val late by LocalDetailLateEnrichments.current.collectAsStateWithLifecycle(LocalInitialDetailEnrichments.current)
    val mergedCore = remember(state.core, late) { state.core.copy(late = late) }
    val bodyState = remember(state, mergedCore) { state.copy(core = mergedCore) }
    val detail = bodyState.core.detail.takeIf { contentVisible }

    // Single source of truth for the body's horizontal inset so text, chips,
    // and the poster/action row all share the same left edge.
    val bodyContentPad = adaptiveInfo.contentPadding(isTv)

    // The section rhythm, folded here in composition (the lazy scope below
    // cannot read locals): Expressive uses the design's 28dp section token,
    // Minimal T3 Code's 20dp.
    val detailSectionSpacing = LocalThemeAppearance.current.spacing.section

    // The single shared entrance scalar (designsystem, decision 9) drives
    // every FadingItem / StaggeredDetailSection in both layout branches.
    // The stagger-style preference rides as the fold's step input — it only
    // takes effect on the EXPRESSIVE dial (restrained reveals synchronously).
    val staggerStep = state.preferences.staggerStyle.step
    val alreadyLoaded = remember(state.itemId) { detail != null }
    val entranceProgress = if (alreadyLoaded) null else rememberDetailEntrance(start = detail != null)

    // The flattened portrait body's admission (the registry's module rows,
    // re-sorted into the enum's declaration order + the user's stored section
    // permutation), computed only for a loaded item.
    val admittedSections = if (detail != null) {
        remember(bodyState) {
            DetailSectionRegistry.admittedSections(
                state = bodyState,
                detail = detail,
                showActionButtons = true,
                showMediaInfo = true,
                sectionOrder = bodyState.preferences.sectionOrder,
            )
        }
    } else {
        emptyList()
    }

    // The flattened portrait body's seasons band (the hoisted tab selection +
    // the selected season's display episodes), computed only when the seasons
    // slot is admitted — the band's items hang directly off the list.
    val seasonsBand = if (!isLandscapeBody && item != null && detail != null &&
        admittedSections.contains(DetailSectionKind.SEASONS)
    ) {
        rememberDetailSeasonsBand(
            state = bodyState,
            callbacks = callbacks,
            item = item,
            isLocalOrigin = state.core.origin?.isLocal == true,
            persistedSeasonId = state.persistedSeasonId,
        )
    } else {
        null
    }

    CompositionLocalProvider(
        LocalDetailEntranceProgress provides entranceProgress,
        LocalDetailStaggerStep provides staggerStep,
    ) {
        LazyColumn(
            state = listState,
            // Bottom clearance for the floating nav bar (presence-gated in
            // core/ui): without it the last slot's 48dp tail alone could
            // not scroll the final section clear of the bar. Top stays 0 —
            // the backdrop spacer item owns the top inset.
            contentPadding = PaddingValues(bottom = floatingNavClearanceDp),
            modifier = Modifier
                .fillMaxSize()
                .then(if (isTv) Modifier.tvFocusGroupRestorer() else Modifier),
        ) {
            item(key = "detail_spacer", contentType = "detail_spacer") {
                Spacer(modifier = Modifier.height(scrollState.baseBackdropHeight - 150.dp))
            }

            if (isLandscapeBody) {
                // The expanded-width two-pane body keeps the former single-item
                // composition: its poster/action rail spans the body's full
                // height and scrolls WITH the content, which one vertical list
                // cannot reproduce per-section without pinning the rail — so
                // the rail + body stay one item and the sections compose
                // eagerly (their rows are virtualized horizontal LazyRows).
                item(key = "detail_body", contentType = "detail_body") {
                    val gradientEndPx = with(LocalDensity.current) { 150.dp.toPx() }
                    // Read the colour here (the item's own scope) so colour-animation
                    // frames rebuild the brush without recomposing anything above, and
                    // scroll-offset frames — which don't touch the colour — rebuild
                    // nothing at all.
                    val fadeColor by scrollState.backgroundColorState
                    val fadeBrush = remember(fadeColor, gradientEndPx) {
                        Brush.verticalGradient(
                            colors = listOf(
                                Color.Transparent,
                                fadeColor.copy(alpha = 0.9f),
                                fadeColor,
                            ),
                            startY = 0f,
                            endY = gradientEndPx,
                        )
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .drawBehind { drawRect(fadeBrush) },
                    ) {
                        DetailBodyLandscape(
                            state = bodyState,
                            callbacks = callbacks,
                            scrollState = scrollState,
                            contentVisible = contentVisible,
                            contentFocusRequester = contentFocusRequester,
                            isAudio = isAudio,
                            isAlbum = isAlbum,
                            isExpanded = isExpanded,
                            item = item,
                            promotedActions = promotedActions,
                            posterHandoff = posterHandoff,
                        )
                    }
                }
            } else {
                detailBodyPortraitItems(
                    state = bodyState,
                    callbacks = callbacks,
                    scrollState = scrollState,
                    contentVisible = contentVisible,
                    contentFocusRequester = contentFocusRequester,
                    isExpanded = isExpanded,
                    isTv = isTv,
                    item = item,
                    detail = detail,
                    bodyContentPad = bodyContentPad,
                    admittedSections = admittedSections,
                    seasonsBand = seasonsBand,
                    sectionSpacing = detailSectionSpacing,
                    posterHandoff = posterHandoff,
                )
            }
        }
    }
}

/**
 * The backdrop's late-read host: the merged trailer list and the theme-video
 * clip URL are the two late-enrichment leaves the content ROOT consumes (the
 * hero's autoplay preview). They are collected HERE — in a scope whose only
 * content is the backdrop — so an enrichment landing re-executes this host and
 * recomposes the backdrop, while [DetailContent]'s scaffold above (options
 * menu, top bar, loading overlays) skips on the unchanged base projection.
 */
@Composable
private fun DetailBackdropHost(
    targetBackdropId: String,
    backdropBlurHash: String?,
    getBackdropUrl: (String) -> String,
    getPlaceholderBackdropUrl: (String) -> String,
    preferences: com.raulshma.jellyplay.core.model.DetailPreferences,
    scrollState: DetailScrollState,
    localBackdropPath: String?,
    coverHero: BookCoverHero,
    trailerFocusPreview: TrailerFocusPreviewState,
    suppressAmbientPreview: Boolean = false,
    handoff: SharedArtworkHandoff.Entry? = null,
) {
    val late by LocalDetailLateEnrichments.current.collectAsStateWithLifecycle(LocalInitialDetailEnrichments.current)
    DetailBackdrop(
        targetBackdropId = targetBackdropId,
        backdropBlurHash = backdropBlurHash,
        getBackdropUrl = getBackdropUrl,
        getPlaceholderBackdropUrl = getPlaceholderBackdropUrl,
        trailers = late.trailers,
        preferences = preferences,
        scrollState = scrollState,
        localBackdropPath = localBackdropPath,
        coverHero = coverHero,
        themeVideoStreamUrl = late.themeVideoStreamUrl,
        trailerFocusPreview = trailerFocusPreview,
        suppressAmbientPreview = suppressAmbientPreview,
        handoff = handoff,
    )
}

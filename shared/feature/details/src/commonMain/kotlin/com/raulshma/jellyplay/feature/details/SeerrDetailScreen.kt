package com.raulshma.jellyplay.feature.details

import com.raulshma.jellyplay.core.designsystem.theme.AnimationTokens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import com.raulshma.jellyplay.core.designsystem.theme.bundleBorder
import com.raulshma.jellyplay.core.designsystem.theme.LocalThemeAppearance
import com.raulshma.jellyplay.core.designsystem.theme.ShapeCache
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import com.raulshma.jellyplay.core.ui.components.JellyPlayLoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.SuggestionChipDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.MediumTopAppBar
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.raulshma.jellyplay.core.designsystem.theme.ArtworkThemeWrapper
import com.raulshma.jellyplay.core.designsystem.theme.LocalThemeVariant
import com.raulshma.jellyplay.core.designsystem.theme.backgroundBrush
import com.raulshma.jellyplay.core.designsystem.theme.rememberDetailCardBorder
import com.raulshma.jellyplay.core.designsystem.theme.rememberIsLightTheme
import com.raulshma.jellyplay.core.designsystem.theme.LocalIsSoothingTheme
import com.raulshma.jellyplay.core.model.ExternalUrl
import com.raulshma.jellyplay.core.model.SeerrDetailPreferences
import com.raulshma.jellyplay.core.model.seerr.SeerrEpisode
import com.raulshma.jellyplay.core.model.seerr.SeerrMovieDetails
import com.raulshma.jellyplay.core.model.seerr.SeerrRatings
import com.raulshma.jellyplay.core.model.seerr.SeerrRelatedVideo
import com.raulshma.jellyplay.core.model.seerr.SeerrRequestButtonState
import com.raulshma.jellyplay.core.model.seerr.SeerrSearchItem
import com.raulshma.jellyplay.core.model.seerr.SeerrTvDetails
import com.raulshma.jellyplay.core.model.seerr.seerrRequestButtonState
import com.raulshma.jellyplay.core.model.seerr.toSeerrSearchItem
import com.raulshma.jellyplay.core.ui.adaptive.LocalAdaptiveInfo
import com.raulshma.jellyplay.core.ui.adaptive.WindowSizeClass
import com.raulshma.jellyplay.core.ui.adaptive.contentPadding
import com.raulshma.jellyplay.core.ui.adaptive.detailBodyMaxWidth
import com.raulshma.jellyplay.core.ui.adaptive.rowCardWidth
import com.raulshma.jellyplay.core.ui.components.CircleBgBackButton
import com.raulshma.jellyplay.core.ui.components.ErrorScreen
import com.raulshma.jellyplay.core.ui.components.LocalAnimatedVisibilityScope
import com.raulshma.jellyplay.core.ui.components.LocalSharedTransitionScope
import com.raulshma.jellyplay.core.ui.components.SharedArtworkHandoff
import com.raulshma.jellyplay.core.ui.components.rememberCardPosterShape
import com.raulshma.jellyplay.core.ui.components.rememberSharedElementModifier
import com.raulshma.jellyplay.core.ui.components.seerrPosterSharedElementKey
import com.raulshma.jellyplay.core.ui.components.seerr.SeerrMediaCard
import com.raulshma.jellyplay.core.model.seerr.CollectionRequestSlot
import com.raulshma.jellyplay.core.ui.components.seerr.SeerrCollectionRequestSheet
import com.raulshma.jellyplay.core.ui.components.seerr.SeerrRequestDialog
import com.raulshma.jellyplay.core.ui.components.rememberVideoClickHandler
import com.raulshma.jellyplay.core.ui.components.seerr.seerrCardClickHandler
import com.raulshma.jellyplay.core.ui.components.focusIndicator
import com.raulshma.jellyplay.core.designsystem.theme.StatusColors
import com.raulshma.jellyplay.core.ui.image.MediaImage
import com.raulshma.jellyplay.core.ui.image.rememberMediaImageMemoryCacheKey
import com.raulshma.jellyplay.core.ui.image.rowCardDecodeSize
import com.raulshma.jellyplay.core.ui.tv.LocalTvMode
import com.raulshma.jellyplay.core.ui.tv.FocusRestoringItemRow
import com.raulshma.jellyplay.core.ui.tv.tryRequestFocus
import com.raulshma.jellyplay.core.ui.tv.rememberTvFocusState
import com.raulshma.jellyplay.core.ui.tv.tvFocusIndicator
import com.raulshma.jellyplay.core.ui.tv.input.onDpadKeyEvent
import com.raulshma.jellyplay.core.ui.tv.tvFocusGroupRestorer
import com.composables.icons.tabler.Tabler
import com.composables.icons.tabler.outline.ArrowRight
import com.composables.icons.tabler.outline.Check
import com.composables.icons.tabler.outline.Eye
import com.composables.icons.tabler.outline.EyeOff
import com.composables.icons.tabler.outline.Clock
import com.composables.icons.tabler.outline.Hourglass
import com.composables.icons.tabler.outline.Plus
import com.raulshma.jellyplay.core.ui.animation.FadeThroughAnimatedContent
import com.raulshma.jellyplay.feature.details.generated.resources.Res
import com.raulshma.jellyplay.feature.details.generated.resources.detail_available
import com.raulshma.jellyplay.feature.details.generated.resources.detail_option_enable_spoiler_guard
import com.raulshma.jellyplay.feature.details.generated.resources.detail_option_spoiler_guard_pending
import com.raulshma.jellyplay.feature.details.generated.resources.detail_link_imdb
import com.raulshma.jellyplay.feature.details.generated.resources.detail_link_letterboxd
import com.raulshma.jellyplay.feature.details.generated.resources.detail_link_simkl
import com.raulshma.jellyplay.feature.details.generated.resources.detail_link_tmdb
import com.raulshma.jellyplay.feature.details.generated.resources.detail_link_tvdb
import com.raulshma.jellyplay.feature.details.generated.resources.detail_request
import com.raulshma.jellyplay.feature.details.generated.resources.detail_section_cast
import com.raulshma.jellyplay.feature.details.generated.resources.detail_section_recommendations
import com.raulshma.jellyplay.feature.details.generated.resources.detail_section_similar
import com.raulshma.jellyplay.feature.details.generated.resources.detail_seerr_collection_quota_stopped
import com.raulshma.jellyplay.feature.details.generated.resources.detail_seerr_collection_request_missing
import com.raulshma.jellyplay.feature.details.generated.resources.detail_seerr_collection_requested
import com.raulshma.jellyplay.feature.details.generated.resources.detail_seerr_overview
import com.raulshma.jellyplay.feature.details.generated.resources.detail_seerr_pending
import com.raulshma.jellyplay.feature.details.generated.resources.detail_seerr_processing
import com.raulshma.jellyplay.feature.details.generated.resources.detail_seerr_requested
import com.raulshma.jellyplay.feature.details.generated.resources.detail_seerr_unknown_error
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

@OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SeerrDetailScreen(
    tmdbId: Int,
    mediaType: String,
    onBack: () -> Unit,
    onNavigate: (com.raulshma.jellyplay.core.ui.navigation.Route) -> Unit = {},
    viewModel: SeerrDetailViewModel = koinViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val movieDetail = uiState.movieDetails
    val tvDetail = uiState.tvDetails
    val ratings = uiState.ratings
    val isLoading = uiState.isLoading
    val error = uiState.error
    val seerrRecommendations = uiState.recommendations
    val seerrSimilar = uiState.similar
    val seerrSnapshot by viewModel.seerrSnapshot.collectAsStateWithLifecycle()
    val seerrDialogItem by viewModel.seerrDialogItem.collectAsStateWithLifecycle()
    val preferences by viewModel.preferences.collectAsStateWithLifecycle()
    val seerrPrefs by viewModel.seerrPreferences.collectAsStateWithLifecycle()
    val collectionSlot by viewModel.collectionSlot.collectAsStateWithLifecycle()
    val collectionResult by viewModel.collectionResult.collectAsStateWithLifecycle()
    val collectionSnackbarHostState = remember { SnackbarHostState() }

    // The batch's outcome lands after the sheet closes — one snackbar per batch.
    LaunchedEffect(collectionResult) {
        val result = collectionResult ?: return@LaunchedEffect
        val text = getString(
            Res.string.detail_seerr_collection_requested,
            result.requested,
            result.attempted,
        ) + if (result.quotaExceeded) getString(Res.string.detail_seerr_collection_quota_stopped) else ""
        collectionSnackbarHostState.showSnackbar(text)
        viewModel.clearCollectionResult()
    }

    val selectedSeasonNumber = uiState.selectedSeasonNumber
    val episodesBySeason = uiState.episodesBySeason
    val isLoadingEpisodes = uiState.isLoadingEpisodes
    val jellyfinItemId = uiState.jellyfinItemId

    val uriHandler = LocalUriHandler.current

    LaunchedEffect(tmdbId, mediaType) {
        viewModel.loadDetails(tmdbId, mediaType)
    }

    // ONE fold of the movie/tv union for this screen, computed here — the
    // outermost composition holding movieDetail/tvDetail — and passed down to
    // the content/body/buttons instead of re-derived per site; the precedence
    // rules live once in SeerrDetailView.of instead of a ladder per read site.
    val view = SeerrDetailView.of(movieDetail, tvDetail)
    val backdropUrl = view.backdropUrl
    val handoff = remember(tmdbId, mediaType) {
        SharedArtworkHandoff.peek(seerrPosterSharedElementKey(tmdbId, mediaType))
    }
    val outerIsLightTheme = rememberIsLightTheme()
    var activeTrailerKey by remember { mutableStateOf<String?>(null) }

    ArtworkThemeWrapper(
        imageUrl = backdropUrl ?: "",
        dynamicTheming = preferences.theme.dynamicTheming,
        darkTheme = !outerIsLightTheme,
        oledMode = preferences.theme.oledMode,
        colorStyle = preferences.theme.colorStyle,
        accentColorSwatch = preferences.theme.accentColorSwatch,
    ) {
        // One root-level bundle of the Seerr card-loading state + prefetch
        // callback; descendant rows read them via the composition locals.
        com.raulshma.jellyplay.core.ui.components.seerr.ProvideSeerrCardPrefetching(
            prefetchDetail = { tmdbId, mediaType, onDone ->
                viewModel.prefetchRelatedDetails(tmdbId, mediaType, onDone)
            }
        ) {

        val hasContent = movieDetail != null || tvDetail != null
        Box(modifier = Modifier.fillMaxSize()) {
            SeerrDetailContent(
                view = view,
                hasContent = hasContent,
                ratings = ratings,
                recommendations = seerrRecommendations,
                similar = seerrSimilar,
                onRequestClick = {
                    // The dialog item is built from whichever detail is
                    // loaded (movies and shows carry different fields);
                    // the holder owns the rest of the open cascade. The
                    // mapping itself lives beside the Seerr types in
                    // core/model (the ArrCalendarItem.toSeerrSearchItem
                    // precedent) so it can be pinned by model tests.
                    val item = movieDetail?.toSeerrSearchItem()
                        ?: tvDetail?.toSeerrSearchItem()
                    item?.let { viewModel.openRequestDialog(it) }
                },
                onNavigate = onNavigate,
                jellyfinItemId = jellyfinItemId,
                spoilerPendingArmed = uiState.spoilerPendingArmed,
                spoilerGuardAvailable = uiState.spoilerGuardAvailable,
                onToggleSpoilerPending = { viewModel.toggleSpoilerPending() },
                onBack = onBack,
                streamingRegion = seerrPrefs.streamingRegion,
                discoverRegion = seerrPrefs.discoverRegion,
                seerrServerUrl = seerrPrefs.serverUrl,
                selectedSeasonNumber = selectedSeasonNumber,
                episodesBySeason = episodesBySeason,
                isLoadingEpisodes = isLoadingEpisodes,
                onSeasonClick = { seasonNumber ->
                    tvDetail?.id?.let { tvId ->
                        viewModel.toggleSeason(tvId, seasonNumber)
                    }
                },
                onVideoClick = rememberVideoClickHandler(
                    uriHandler = uriHandler,
                    onPlayYouTube = { key -> activeTrailerKey = key },
                ),
                preferences = preferences,
                handoff = handoff,
                onRequestMissingFromCollection = { collectionId ->
                    viewModel.openCollectionRequests(collectionId)
                },
            )

            FadeThroughAnimatedContent(
                targetState = when {
                    !hasContent && isLoading -> "loading"
                    !hasContent && error != null -> "error"
                    else -> "none"
                },
                label = "seerrDetail",
            ) { extracted ->
                when (extracted) {
                    "loading" -> {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            JellyPlayLoadingIndicator()
                        }
                    }
                    "error" -> {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            ErrorScreen(
                                message = error ?: stringResource(Res.string.detail_seerr_unknown_error),
                                onRetry = { viewModel.loadDetails(tmdbId, mediaType) },
                            )
                        }
                    }
                    else -> {
                        // Content renders underneath; overlays stay hidden.
                    }
                }
            }

            // Seerr request dialog — gated on the dialog holder's frozen-at-open
            // item; the open/dismiss choreography is the holder's (same pattern
            // as the search and media-detail request dialogs).
            seerrDialogItem?.let { item ->
                SeerrRequestDialog(
                    item = item,
                    snapshot = seerrSnapshot,
                    onConfirm = { (serverId, profileId, rootFolder, tags, seasons, tvdbId) ->
                        viewModel.requestMedia(item, seasons, serverId, profileId, rootFolder, tags, tvdbId)
                    },
                    onDismiss = { viewModel.dismissRequestDialog() }
                )
            }

            // Batch collection-request sheet + its result snackbar.
            SeerrCollectionRequestSheet(
                slot = collectionSlot,
                onToggle = { tmdbId, picked -> viewModel.setCollectionPicked(tmdbId, picked) },
                onToggleAll = { viewModel.setAllCollectionPicked(it) },
                onRequest = { viewModel.requestPickedCollection() },
                onDismiss = { viewModel.dismissCollectionRequests() },
                onRetry = {
                    (collectionSlot as? CollectionRequestSlot.Open)?.collectionId?.let { collectionId ->
                        viewModel.openCollectionRequests(collectionId)
                    }
                },
            )
            SnackbarHost(
                hostState = collectionSnackbarHostState,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 24.dp),
            )

            activeTrailerKey?.let { key ->
                InlineTrailerDialog(
                    videoKey = key,
                    onDismiss = { activeTrailerKey = null },
                )
            }
        }
        } // ProvideSeerrCardPrefetching
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SeerrDetailContent(
    /** The screen's one movie/tv fold ([SeerrDetailView.of]) — passed down, never re-derived here. */
    view: SeerrDetailView,
    /** Whether either detail leg is loaded — gates the scroll controller and the TV focus wait. */
    hasContent: Boolean,
    ratings: SeerrRatings?,
    recommendations: List<SeerrSearchItem>,
    similar: List<SeerrSearchItem>,
    onRequestClick: () -> Unit,
    onNavigate: (com.raulshma.jellyplay.core.ui.navigation.Route) -> Unit,
    jellyfinItemId: String?,
    /** Spoiler Guard pending pre-arm: armed state + seam gate + intent. */
    spoilerPendingArmed: Boolean = false,
    spoilerGuardAvailable: Boolean = false,
    onToggleSpoilerPending: () -> Unit = {},
    onBack: () -> Unit,
    streamingRegion: String = "US",
    discoverRegion: String = "US",
    seerrServerUrl: String = "",
    selectedSeasonNumber: Int? = null,
    episodesBySeason: Map<Int, List<SeerrEpisode>> = emptyMap(),
    isLoadingEpisodes: Boolean = false,
    onSeasonClick: (Int) -> Unit = {},
    onVideoClick: (SeerrRelatedVideo) -> Unit,
    preferences: SeerrDetailPreferences,
    handoff: SharedArtworkHandoff.Entry? = null,
    /** Opens the batch collection-request sheet for a TMDB collection id. */
    onRequestMissingFromCollection: (Int) -> Unit = {},
) {
    val listState = rememberLazyListState()
    val adaptiveInfo = LocalAdaptiveInfo.current
    val isExpanded = adaptiveInfo.windowSizeClass != WindowSizeClass.Compact
    val isTv = LocalTvMode.current
    val density = LocalDensity.current

    val isSoothing = LocalIsSoothingTheme.current
    // Rebuilt only when the appearance / palette change so the consuming
    // Cards see a stable BorderStroke instance between scroll frames. This
    // screen includes the Aurora arm; the other detail-card borders opt
    // out via includeAurora = false to keep their historical no-border look.
    val appearance = com.raulshma.jellyplay.core.designsystem.theme.LocalThemeAppearance.current
    val cardBorder = appearance.rememberDetailCardBorder()

    // The screen's one fold of the movie/tv union (computed at the screen
    // root, passed down) — the header art, ids, external links and rating
    // badge below all read it, and the body / action buttons receive the
    // SAME instance; the content precedence lives once in SeerrDetailView.of.
    val backdropUrl = view.backdropUrl
    val title = view.title
    val posterUrl = view.posterUrl
    val effectivePosterUrl = posterUrl ?: handoff?.url
    val sharedPosterKey = handoff?.sharedElementKey
    val sharedEnabled = LocalSharedTransitionScope.current != null &&
        LocalAnimatedVisibilityScope.current != null &&
        sharedPosterKey != null
    val cardPosterShape = rememberCardPosterShape()
    val posterPlaceholderCacheKey = rememberMediaImageMemoryCacheKey(
        url = effectivePosterUrl,
        size = handoff?.decodeSize ?: rowCardDecodeSize(width = 360, aspectRatio = 2f / 3f),
    )

    @Composable
    fun HeroPosterCard(
        cardModifier: Modifier,
        fallbackShape: androidx.compose.ui.graphics.Shape,
        elevation: Dp,
        decodeSize: coil3.size.Size,
    ) {
        val shape = if (sharedEnabled) cardPosterShape else fallbackShape
        Card(
            modifier = cardModifier,
            shape = shape,
            border = cardBorder,
            elevation = CardDefaults.cardElevation(defaultElevation = elevation),
        ) {
            MediaImage(
                url = effectivePosterUrl ?: "",
                contentDescription = title,
                placeholderMemoryCacheKey = posterPlaceholderCacheKey,
                size = decodeSize,
                crossfade = !sharedEnabled,
                modifier = Modifier
                    .fillMaxSize()
                    .clip(shape)
                    .then(rememberSharedElementModifier(if (sharedEnabled) sharedPosterKey else null)),
                contentScale = ContentScale.Crop,
            )
        }
    }

    val relatedVideos = view.relatedVideos
    val trailerVideo = remember(relatedVideos) {
        relatedVideos.firstOrNull {
            it.site?.lowercase() == "youtube" &&
            (it.type?.lowercase() == "trailer" || it.type?.lowercase() == "teaser")
        } ?: relatedVideos.firstOrNull { it.site?.lowercase() == "youtube" }
    }
    var autoplayEmbedFailed by remember { mutableStateOf(false) }

    val contentFocusRequester = remember { FocusRequester() }

    // Reuse the shared detail scroll-state controller instead of re-implementing
    // the backdrop-height/scroll-offset/fraction/color/nav-bar-sync chain here.
    // Behaviour is identical; consolidating removes ~40 lines of duplicated
    // scroll math and keeps the two detail surfaces from drifting apart.
    val detailScrollState = rememberDetailScrollState(listState, hasContent)
    // Rare-change geometry stays as plain composition reads; the per-frame
    // values are captured as State refs and read inside the draw/layer lambdas
    // (and the isolated top bar) below, so scroll frames stop recomposing the
    // screen body.
    val backdropHeight = detailScrollState.backdropHeight
    val baseBackdropHeight = detailScrollState.baseBackdropHeight
    val scrollOffsetState = detailScrollState.scrollOffsetState
    val scrollFractionState = detailScrollState.scrollFractionState
    val backgroundColorState = detailScrollState.backgroundColorState

    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior(rememberTopAppBarState())

    if (isTv) {
        LaunchedEffect(Unit) {
            var focused = false
            androidx.compose.runtime.snapshotFlow { hasContent }.collect {
                if (it && !focused) {
                    focused = true
                    kotlinx.coroutines.delay(50)
                    contentFocusRequester.tryRequestFocus()
                }
            }
        }
    }

    val variantBrush = com.raulshma.jellyplay.core.designsystem.theme.LocalThemeAppearance.current.backgroundBrush()
    val backgroundModifier = if (variantBrush != null) {
        Modifier.background(variantBrush)
    } else {
        // Read the snapshot state inside drawBehind so the animated background
        // colour re-draws without recomposing the screen body (mirrors
        // DetailContent's backgroundModifier).
        Modifier.drawBehind { drawRect(backgroundColorState.value) }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .then(backgroundModifier)
            .onDpadKeyEvent(
                onBack = { e ->
                    if (e.isKeyUp) { onBack() }
                    true
                },
            ),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(backdropHeight)
                .graphicsLayer {
                    translationY = -scrollOffsetState.value * 0.5f
                    alpha = 1f - (scrollFractionState.value * 0.8f)
                }
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val scale = 1f + (scrollOffsetState.value * 0.001f).coerceAtLeast(0f)
                        scaleX = scale
                        scaleY = scale
                    }
            ) {
                if (backdropUrl != null) {
                    MediaImage(
                        url = backdropUrl,
                        contentDescription = null,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop
                    )
                }
                val playAutoplayTrailer = preferences.trailerAutoplay && trailerVideo != null && !autoplayEmbedFailed
                val trailerKey = trailerVideo?.key
                if (playAutoplayTrailer && trailerKey != null) {
                    InlineTrailerPlayerHost(
                        videoKey = trailerKey,
                        modifier = Modifier.fillMaxSize(),
                        muted = true,
                        showControls = false,
                        autoplay = true,
                        focusable = false,
                        cropToFill = true,
                        onEmbedFailed = { autoplayEmbedFailed = true },
                    )
                }
            }

            // Read the colour in this scope so colour-animation frames rebuild
            // the brush without recomposing anything above; scroll-offset
            // frames — which don't touch the colour — rebuild nothing at all.
            // Rebuilt only when the theme colour / backdrop geometry change, not
            // on every scroll frame (mirrors DetailContent's fadeBrush).
            // Bottom-anchored fade on every window size class — landscape
            // tablets previously got a full-height 0.5→1.0 wash instead, which
            // read as a dimmed backdrop rather than a fade.
            val scrimColor by backgroundColorState
            val scrimBrush = remember(scrimColor, backdropHeight, baseBackdropHeight, density) {
                Brush.verticalGradient(
                    colors = listOf(
                        Color.Transparent,
                        scrimColor.copy(alpha = 0.4f),
                        scrimColor.copy(alpha = 0.9f),
                        scrimColor,
                    ),
                    startY = with(density) { (baseBackdropHeight - 200.dp).toPx() },
                    endY = with(density) { backdropHeight.toPx() }
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(scrimBrush)
            )
        }

        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .then(if (isTv) Modifier.tvFocusGroupRestorer() else Modifier),
        ) {
            item { Spacer(modifier = Modifier.height(baseBackdropHeight - 150.dp)) }

            item {
                // Same colour read as the scrimBrush above: only colour-animation
                // frames rebuild this brush, never scroll frames.
                // Rebuilt only when the theme colour / density change, not on every
                // scroll frame (mirrors the backdrop scrimBrush above).
                val headerFadeColor by backgroundColorState
                val headerFadeBrush = remember(headerFadeColor, density) {
                    Brush.verticalGradient(
                        colors = listOf(
                            Color.Transparent,
                            headerFadeColor.copy(alpha = 0.9f),
                            headerFadeColor,
                        ),
                        startY = 0f,
                        endY = with(density) { 150.dp.toPx() }
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(headerFadeBrush)
                ) {
                    // Landscape and portrait branches share the whole detail
                    // body; only its layout modifier differs (weighted inside
                    // the landscape Row, full-width in the portrait Column).
                    val detailBody: @Composable (Modifier) -> Unit = { bodyModifier ->
                        SeerrDetailBody(
                            view = view,
                            ratings = ratings,
                            recommendations = recommendations,
                            similar = similar,
                            onNavigate = onNavigate,
                            modifier = bodyModifier,
                            streamingRegion = streamingRegion,
                            discoverRegion = discoverRegion,
                            seerrServerUrl = seerrServerUrl,
                            selectedSeasonNumber = selectedSeasonNumber,
                            episodesBySeason = episodesBySeason,
                            isLoadingEpisodes = isLoadingEpisodes,
                            onSeasonClick = onSeasonClick,
                            onVideoClick = onVideoClick,
                            onRequestMissingFromCollection = onRequestMissingFromCollection,
                        )
                    }
                    if (isExpanded && adaptiveInfo.isLandscape) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = adaptiveInfo.contentPadding(isTv))
                                .offset(y = (-80).dp),
                            horizontalArrangement = Arrangement.spacedBy(32.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Column(
                                modifier = Modifier.width(240.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                HeroPosterCard(
                                    cardModifier = Modifier
                                        .fillMaxWidth()
                                        .aspectRatio(2f / 3f),
                                    fallbackShape = ShapeCache.smooth12,
                                    elevation = if (isSoothing) 1.5.dp else 12.dp,
                                    decodeSize = com.raulshma.jellyplay.core.ui.image.rememberDpDecodeSize(240.dp, 360.dp),
                                )

                                if (hasContent) {
                                    Spacer(Modifier.height(24.dp))

                                    MediaInfoCondensed(
                                        view = view,
                                        ratings = ratings,
                                        modifier = Modifier.fillMaxWidth()
                                    )

                                    Spacer(Modifier.height(24.dp))

                                    SeerrActionButtons(
                                        view = view,
                                        onRequestClick = onRequestClick,
                                        jellyfinItemId = jellyfinItemId,
                                        onOpenInLibrary = { id ->
                                            onNavigate(com.raulshma.jellyplay.core.ui.navigation.Route.MediaDetail(id))
                                        },
                                        spoilerPendingArmed = spoilerPendingArmed,
                                        spoilerGuardAvailable = spoilerGuardAvailable,
                                        onToggleSpoilerPending = onToggleSpoilerPending,
                                        modifier = Modifier.fillMaxWidth(),
                                        contentFocusRequester = contentFocusRequester,
                                    )

                                    Spacer(Modifier.height(24.dp))

                                    // The former private ExternalLinksRow, generalized into the
                                    // shared DetailExternalLinksRow — same three brand chips,
                                    // same id sources and url construction, plain links now.
                                    val seerrMediaType = if (view.isMovie) "movie" else "tv"
                                    val seerrTmdbId = view.tmdbId
                                    val seerrImdbId = view.imdbId
                                    val seerrTvdbId = view.tvdbId
                                    val tmdbLabel = stringResource(Res.string.detail_link_tmdb)
                                    val imdbLabel = stringResource(Res.string.detail_link_imdb)
                                    val tvdbLabel = stringResource(Res.string.detail_link_tvdb)
                                    val letterboxdLabel = stringResource(Res.string.detail_link_letterboxd)
                                    val simklLabel = stringResource(Res.string.detail_link_simkl)
                                    // Memoized on exactly the id inputs the builder
                                    // reads (the media-detail externalLinks idiom)
                                    // so the list is not re-allocated per
                                    // recomposition of the rail.
                                    val externalLinks = remember(
                                        seerrMediaType,
                                        seerrTmdbId,
                                        seerrImdbId,
                                        seerrTvdbId,
                                        tmdbLabel,
                                        imdbLabel,
                                        tvdbLabel,
                                        letterboxdLabel,
                                        simklLabel,
                                    ) {
                                        buildList {
                                            add(ExternalUrl(name = tmdbLabel, url = "https://www.themoviedb.org/$seerrMediaType/$seerrTmdbId"))
                                            seerrImdbId?.let { add(ExternalUrl(name = imdbLabel, url = "https://www.imdb.com/title/$it")) }
                                            seerrTvdbId?.let { add(ExternalUrl(name = tvdbLabel, url = "https://thetvdb.com/dereferrer/series/$seerrTvdbId")) }
                                            if (view.isMovie) {
                                                val lbUrl = seerrImdbId?.let { "https://letterboxd.com/imdb/$it" }
                                                    ?: "https://letterboxd.com/tmdb/$seerrTmdbId"
                                                add(ExternalUrl(name = letterboxdLabel, url = lbUrl))
                                            }
                                            val simklUrl = seerrImdbId?.let { "https://api.simkl.com/redirect?to=simkl&imdb=$it" }
                                                ?: "https://api.simkl.com/redirect?to=simkl&tmdb=$seerrTmdbId&type=$seerrMediaType"
                                            add(ExternalUrl(name = simklLabel, url = simklUrl))
                                        }
                                    }
                                    DetailExternalLinksRow(links = externalLinks)
                                }
                            }

                            if (hasContent) {
                                detailBody(Modifier.weight(1f))
                            }
                        }
                    } else {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 24.dp)
                                .offset(y = (-40).dp)
                        ) {
                            Row(verticalAlignment = Alignment.Bottom) {
                                HeroPosterCard(
                                    cardModifier = Modifier
                                        .width(120.dp)
                                        .aspectRatio(2f / 3f),
                                    fallbackShape = ShapeCache.smooth8,
                                    elevation = if (isSoothing) 1.5.dp else 8.dp,
                                    decodeSize = com.raulshma.jellyplay.core.ui.image.rememberDpDecodeSize(120.dp, 180.dp),
                                )
                                Spacer(Modifier.width(16.dp))
                                if (hasContent) {
                                    Column {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(
                                                text = title,
                                                style = MaterialTheme.typography.headlineMedium,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.onSurface,
                                                modifier = Modifier.weight(1f, fill = false)
                                            )

                                            val contentRating = view.usContentRating
                                            if (contentRating != null) {
                                                Spacer(Modifier.width(8.dp))
                                                Surface(
                                                    color = Color.Transparent,
                                                    border = LocalThemeAppearance.current.bundleBorder(androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f))),
                                                    shape = ShapeCache.smooth4
                                                ) {
                                                    Text(
                                                        text = contentRating,
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f),
                                                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                                                    )
                                                }
                                            }
                                        }
                                        val tagline = view.tagline
                                        tagline?.takeIf { it.isNotBlank() }?.let {
                                            Text(
                                                text = it,
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
                                            )
                                        }
                                    }
                                }
                            }

                            if (hasContent) {
                                Spacer(Modifier.height(16.dp))

                                MediaInfoCondensed(
                                    view = view,
                                    ratings = ratings,
                                    modifier = Modifier.fillMaxWidth()
                                )

                                Spacer(Modifier.height(24.dp))

                                SeerrActionButtons(
                                    view = view,
                                    onRequestClick = onRequestClick,
                                    jellyfinItemId = jellyfinItemId,
                                    onOpenInLibrary = { id ->
                                        onNavigate(com.raulshma.jellyplay.core.ui.navigation.Route.MediaDetail(id))
                                    },
                                    spoilerPendingArmed = spoilerPendingArmed,
                                    spoilerGuardAvailable = spoilerGuardAvailable,
                                    onToggleSpoilerPending = onToggleSpoilerPending,
                                    modifier = Modifier.fillMaxWidth(),
                                    contentFocusRequester = contentFocusRequester,
                                )

                                Spacer(Modifier.height(32.dp))

                                detailBody(Modifier.fillMaxWidth())
                            }
                        }
                    }
                }
            }
        }

        // Top Bar
        SeerrDetailTopBar(
            title = title,
            scrollState = detailScrollState,
            onBack = onBack,
            scrollBehavior = scrollBehavior,
        )
    }
}

/**
 * The Seerr detail's collapsing top bar. The M3 `colors` API takes plain
 * Colors, so the animated container colour and collapse progress are read in
 * this bar's own scope: their ticks recompose only the bar, never the screen
 * body. Values are unchanged from the former inline composition.
 */
@Composable
private fun SeerrDetailTopBar(
    title: String,
    scrollState: DetailScrollState,
    onBack: () -> Unit,
    scrollBehavior: androidx.compose.material3.TopAppBarScrollBehavior,
) {
    // SeerrDetail historically named the media-detail "scrollCollapsed" value
    // appBarColor.
    val scrollCollapsed by scrollState.scrollCollapsedState
    val animatedContainerColor = lerp(
        Color.Transparent,
        scrollState.backgroundColorState.value.copy(alpha = 0.95f),
        scrollCollapsed,
    )
    // Title visibility flips once at the collapse threshold instead of
    // re-evaluating the fraction per scroll frame.
    val titleVisible by remember(scrollState.scrollFractionState) {
        derivedStateOf { scrollState.scrollFractionState.value > 0.7f }
    }

    MediumTopAppBar(
        title = {
            AnimatedVisibility(
                visible = titleVisible,
                enter = fadeIn(MaterialTheme.motionScheme.defaultEffectsSpec()) + slideInVertically(MaterialTheme.motionScheme.defaultEffectsSpec()) { it / 2 },
                exit = fadeOut(MaterialTheme.motionScheme.defaultEffectsSpec()) + slideOutVertically(MaterialTheme.motionScheme.defaultEffectsSpec()) { it / 2 }
            ) {
                Text(
                    text = title,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurface,
                    style = MaterialTheme.typography.titleMedium
                )
            }
        },
        navigationIcon = {
            CircleBgBackButton(
                onClick = onBack,
                scrollCollapsed = scrollCollapsed,
            )
        },
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = animatedContainerColor,
            scrolledContainerColor = animatedContainerColor,
            navigationIconContentColor = MaterialTheme.colorScheme.onSurface,
            titleContentColor = MaterialTheme.colorScheme.onSurface
        ),
        scrollBehavior = scrollBehavior,
    )
}

@Composable
private fun SeerrActionButtons(
    /** The screen's one movie/tv fold ([SeerrDetailView.of]); only [SeerrDetailView.mediaInfo] is read here. */
    view: SeerrDetailView,
    onRequestClick: () -> Unit,
    jellyfinItemId: String?,
    onOpenInLibrary: (String) -> Unit,
    modifier: Modifier = Modifier,
    contentFocusRequester: FocusRequester? = null,
    /** Spoiler Guard pending pre-arm: armed state + seam gate + intent. */
    spoilerPendingArmed: Boolean = false,
    spoilerGuardAvailable: Boolean = false,
    onToggleSpoilerPending: () -> Unit = {},
) {
    // The screen fold, passed down: only the mediaInfo the button state
    // reads — the movie/tv precedence is SeerrDetailView.of's, not this
    // shell's.
    val mediaInfo = view.mediaInfo
    // The gating fold (pending/processing/existing request entry) AND the
    // button precedence (available > requested > requestable) live in
    // core/model's SeerrStatusDecisions — the same table the requests list
    // renders through. This shell only maps the returned state to this
    // screen's (label, icon, color) chrome below.
    val buttonState = remember(mediaInfo) { seerrRequestButtonState(mediaInfo) }
    val buttonFocusState = rememberTvFocusState(focusedScale = AnimationTokens.TvFocusScaleButton)
    val spoilerFocusState = rememberTvFocusState(focusedScale = AnimationTokens.TvFocusScaleButton)

    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        when (buttonState) {
            is SeerrRequestButtonState.Available -> {
                // When the Jellyfin library item has been resolved, the button opens it
                // directly. Otherwise it stays disabled (still indicates availability).
                Button(
                    onClick = { jellyfinItemId?.let(onOpenInLibrary) },
                    modifier = Modifier
                        .weight(1f)
                        .then(
                            contentFocusRequester?.let { Modifier.focusRequester(it) } ?: Modifier
                        )
                        .then(buttonFocusState.focusModifier)
                        .then(Modifier.tvFocusIndicator(buttonFocusState, ShapeCache.smooth12)),
                    shape = ShapeCache.smooth12,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f),
                        contentColor = MaterialTheme.colorScheme.onSurface,
                        disabledContainerColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f),
                        disabledContentColor = MaterialTheme.colorScheme.onSurface
                    ),
                    contentPadding = PaddingValues(vertical = 12.dp),
                    enabled = jellyfinItemId != null
                ) {
                    Icon(Tabler.Outline.Check, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(Res.string.detail_available), fontWeight = FontWeight.Bold)
                }
            }
            is SeerrRequestButtonState.Requested -> {
                // This screen's presentation of the in-flight phases — the
                // label/icon/color triple the requests chip table cannot own
                // (its labels are the requests Res class and it carries no
                // per-phase icons; its request-status-aware arms don't apply
                // to this button). The DECISION is shared; only this chrome
                // is feature-scoped.
                val (labelRes, icon, color) = when (buttonState) {
                    SeerrRequestButtonState.Requested.Processing -> Triple(Res.string.detail_seerr_processing, Tabler.Outline.Hourglass, StatusColors.info)
                    SeerrRequestButtonState.Requested.Pending -> Triple(Res.string.detail_seerr_pending, Tabler.Outline.Clock, StatusColors.pending)
                    SeerrRequestButtonState.Requested.ExistingRequest -> Triple(Res.string.detail_seerr_requested, Tabler.Outline.ArrowRight, StatusColors.requested)
                }
                Button(
                    onClick = {},
                    modifier = Modifier
                        .weight(1f)
                        .then(
                            contentFocusRequester?.let { Modifier.focusRequester(it) } ?: Modifier
                        )
                        .then(buttonFocusState.focusModifier)
                        .then(Modifier.tvFocusIndicator(buttonFocusState, ShapeCache.smooth12)),
                    shape = ShapeCache.smooth12,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = color.copy(alpha = 0.15f),
                        contentColor = color,
                        disabledContainerColor = color.copy(alpha = 0.15f),
                        disabledContentColor = color
                    ),
                    contentPadding = PaddingValues(vertical = 12.dp),
                    enabled = false
                ) {
                    Icon(icon, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(labelRes), fontWeight = FontWeight.Bold)
                }
            }
            is SeerrRequestButtonState.NotRequested -> {
                Button(
                    onClick = onRequestClick,
                    modifier = Modifier
                        .weight(1f)
                        .then(
                            contentFocusRequester?.let { Modifier.focusRequester(it) } ?: Modifier
                        )
                        .then(buttonFocusState.focusModifier)
                        .then(Modifier.tvFocusIndicator(buttonFocusState, ShapeCache.smooth12)),
                    shape = ShapeCache.smooth12,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    ),
                    contentPadding = PaddingValues(vertical = 12.dp)
                ) {
                    Icon(Tabler.Outline.Plus, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(Res.string.detail_request), fontWeight = FontWeight.Bold)
                }
            }
        }
        // Spoiler Guard pending pre-arm: arms protection for this
        // title before it arrives in the library; the plugin auto-promotes.
        if (spoilerGuardAvailable) {
            Button(
                onClick = onToggleSpoilerPending,
                modifier = Modifier
                    .weight(1f)
                    .then(spoilerFocusState.focusModifier)
                    .then(Modifier.tvFocusIndicator(spoilerFocusState, ShapeCache.smooth12)),
                shape = ShapeCache.smooth12,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f),
                    contentColor = MaterialTheme.colorScheme.onSurface
                ),
                contentPadding = PaddingValues(vertical = 12.dp)
            ) {
                Icon(
                    if (spoilerPendingArmed) Tabler.Outline.Eye else Tabler.Outline.EyeOff,
                    contentDescription = null,
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    stringResource(
                        if (spoilerPendingArmed) {
                            Res.string.detail_option_spoiler_guard_pending
                        } else {
                            Res.string.detail_option_enable_spoiler_guard
                        }
                    ),
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}

@Composable
private fun SeerrDetailBody(
    /** The screen's one movie/tv fold ([SeerrDetailView.of]) — passed down, never re-derived here. */
    view: SeerrDetailView,
    ratings: SeerrRatings?,
    recommendations: List<SeerrSearchItem>,
    similar: List<SeerrSearchItem>,
    onNavigate: (com.raulshma.jellyplay.core.ui.navigation.Route) -> Unit,
    modifier: Modifier = Modifier,
    streamingRegion: String = "US",
    discoverRegion: String = "US",
    seerrServerUrl: String = "",
    selectedSeasonNumber: Int? = null,
    episodesBySeason: Map<Int, List<SeerrEpisode>> = emptyMap(),
    isLoadingEpisodes: Boolean = false,
    onSeasonClick: (Int) -> Unit = {},
    onVideoClick: (SeerrRelatedVideo) -> Unit,
    /** Opens the batch collection-request sheet for a TMDB collection id. */
    onRequestMissingFromCollection: (Int) -> Unit = {},
) {
    val adaptiveInfo = LocalAdaptiveInfo.current
    val isTv = LocalTvMode.current
    val isExpanded = adaptiveInfo.windowSizeClass != WindowSizeClass.Compact
    val maxWidth = adaptiveInfo.detailBodyMaxWidth(isTv)

    // The screen's one fold, passed down; the two layout branches below read
    // the SAME cast/videos computation instead of each carrying a verbatim
    // twin of the ladder (the former shape).
    val cast = view.cast
    val videos = view.relatedVideos

    Box(
        modifier = modifier.fillMaxWidth(),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = maxWidth)
                .padding(bottom = 48.dp),
            verticalArrangement = Arrangement.spacedBy(32.dp)
        ) {
            // Overview Section
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                val overview = view.overview
                if (overview.isNotBlank()) {
                    Text(
                        text = stringResource(Res.string.detail_seerr_overview),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = overview,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f),
                        lineHeight = 24.sp
                    )
                }

                val keywords = view.keywords
                if (keywords.isNotEmpty()) {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        keywords.take(10).forEach { keyword ->
                            SuggestionChip(
                                onClick = { },
                                label = { Text(keyword.name, style = MaterialTheme.typography.labelSmall) },
                                modifier = Modifier.focusIndicator(ShapeCache.smoothPill),
                                colors = SuggestionChipDefaults.suggestionChipColors(
                                    containerColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f),
                                    labelColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
                                ),
                                border = null
                            )
                        }
                    }
                }
            }


            // Collection batch request (movie leg): the TMDB collection this
            // movie belongs to, with the missing members requestable in batch.
            view.collection?.let { collection ->
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = collection.name,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    OutlinedButton(
                        onClick = { onRequestMissingFromCollection(collection.id) },
                        shape = ShapeCache.smooth12,
                        modifier = Modifier.focusIndicator(),
                    ) {
                        Text(stringResource(Res.string.detail_seerr_collection_request_missing))
                    }
                }
            }

            if (isExpanded) {
                // Two column layout for Cast/Videos and Media Details
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(32.dp)
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(32.dp)
                    ) {
                        // Cast
                        if (cast.isNotEmpty()) {
                            CastSection(cast)
                        }

                        // Seasons (TV only — view.seasons is empty on the movie leg)
                        if (view.seasons.isNotEmpty()) {
                            SeasonsSection(
                                seasons = view.seasons,
                                selectedSeasonNumber = selectedSeasonNumber,
                                episodesBySeason = episodesBySeason,
                                isLoadingEpisodes = isLoadingEpisodes,
                                onSeasonClick = onSeasonClick,
                                showPosterUrl = view.seasonsPosterUrl,
                            )
                        }

                        // Videos
                        if (videos.isNotEmpty()) {
                            VideosSection(videos, onVideoClick)
                        }
                    }

                    Column(
                        modifier = Modifier.width(300.dp),
                        verticalArrangement = Arrangement.spacedBy(32.dp)
                    ) {
                        MediaInformationSection(view, streamingRegion, discoverRegion, seerrServerUrl)
                    }
                }
            } else {
                // Stacked layout for compact screens
                if (cast.isNotEmpty()) {
                    CastSection(cast)
                }

                if (view.seasons.isNotEmpty()) {
                    SeasonsSection(
                        seasons = view.seasons,
                        selectedSeasonNumber = selectedSeasonNumber,
                        episodesBySeason = episodesBySeason,
                        isLoadingEpisodes = isLoadingEpisodes,
                        onSeasonClick = onSeasonClick,
                        showPosterUrl = view.seasonsPosterUrl,
                    )
                }

                if (videos.isNotEmpty()) {
                    VideosSection(videos, onVideoClick)
                }

                MediaInformationSection(view, streamingRegion, discoverRegion, seerrServerUrl)
            }

            // Recommendations
            AnimatedVisibility(
                visible = recommendations.isNotEmpty(),
                enter = fadeIn(MaterialTheme.motionScheme.defaultEffectsSpec()) +
                        slideInVertically(
                            initialOffsetY = { it / 16 },
                            animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
                        ),
                exit = fadeOut(MaterialTheme.motionScheme.fastEffectsSpec()),
            ) {
                SeerrHorizontalSection(
                    title = stringResource(Res.string.detail_section_recommendations),
                    items = recommendations,
                    onNavigate = onNavigate
                )
            }

            // Similar
            AnimatedVisibility(
                visible = similar.isNotEmpty(),
                enter = fadeIn(MaterialTheme.motionScheme.defaultEffectsSpec()) +
                        slideInVertically(
                            initialOffsetY = { it / 16 },
                            animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
                        ),
                exit = fadeOut(MaterialTheme.motionScheme.fastEffectsSpec()),
            ) {
                SeerrHorizontalSection(
                    title = stringResource(Res.string.detail_section_similar),
                    items = similar,
                    onNavigate = onNavigate
                )
            }
        }
    }
}

@Composable
private fun SeerrHorizontalSection(
    title: String,
    items: List<SeerrSearchItem>,
    onNavigate: (com.raulshma.jellyplay.core.ui.navigation.Route) -> Unit,
) {
    val loadingState = com.raulshma.jellyplay.core.ui.components.seerr.LocalSeerrCardLoadingState.current
    val prefetch = com.raulshma.jellyplay.core.ui.components.seerr.LocalSeerrPrefetch.current
    val uniqueItems = remember(items) { items.distinctBy { it.id } }
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface
        )
        FocusRestoringItemRow(
            items = uniqueItems,
            key = { it.id },
            contentType = { "seerrSearchItem" },
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            contentPadding = PaddingValues(horizontal = 4.dp),
        ) { item ->
            SeerrMediaCard(
                item = item,
                imageUrl = item.posterUrl,
                isLoading = loadingState?.isLoading(item.id) == true,
                sharedElementKey = if (!item.posterUrl.isNullOrBlank()) {
                    seerrPosterSharedElementKey(
                        tmdbId = item.id,
                        mediaType = item.mediaType,
                        scope = "seerr_detail_$title",
                    )
                } else {
                    null
                },
                onClick = seerrCardClickHandler(
                    loadingState = loadingState,
                    prefetch = prefetch,
                    id = item.id,
                    mediaType = item.mediaType,
                ) {
                    onNavigate(com.raulshma.jellyplay.core.ui.navigation.Route.SeerrDetail(item.id, item.mediaType))
                },
                modifier = Modifier.width(
                    LocalAdaptiveInfo.current.rowCardWidth(LocalTvMode.current)
                )
            )
        }
    }
}

/**
 * Seerr family's cast row — TMDB profile avatars over [SeerrCastMember].
 * Deliberately NOT collapsed with the media family's DetailCastSection
 * (MediaDetailBodySections) despite the same-sounding name: that one renders
 * [PersonItem] over Jellyfin PersonInfo with person navigation and a
 * local-origin branch, and a different card geometry — a collapse would
 * change one family's UI. The genuinely shared section vocabulary lives in
 * commonMain (DetailSectionVocabulary.kt).
 */
@Composable
private fun CastSection(
    cast: List<SeerrCastMember>,
) {
    val uniqueCast = remember(cast) { cast.distinctBy { it.id } }
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(
            text = stringResource(Res.string.detail_section_cast),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface
        )
        FocusRestoringItemRow(
            items = uniqueCast,
            key = { it.id },
            contentType = { "castMember" },
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            contentPadding = PaddingValues(horizontal = 4.dp),
        ) { member ->
                val name = member.name
                val character = member.character
                val profileUrl = member.profileUrl

                Column(
                    modifier = Modifier.width(100.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        modifier = Modifier
                            .size(80.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f))
                    ) {
                        MediaImage(
                            url = profileUrl ?: "",
                            contentDescription = name,
                            size = com.raulshma.jellyplay.core.ui.image.rememberDpDecodeSize(80.dp),
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Crop
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = name,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = character,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center
                    )
                }
        }
    }
}

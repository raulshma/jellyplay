package com.raulshma.jellyplay.feature.photos

import com.raulshma.jellyplay.core.ui.components.JellyPlayBackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import com.raulshma.jellyplay.core.designsystem.theme.ShapeCache
import com.raulshma.jellyplay.core.designsystem.theme.smoothCornerShape
import com.raulshma.jellyplay.core.model.formatBytes
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import kotlinx.coroutines.flow.collectLatest
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import org.koin.compose.viewmodel.koinViewModel
import com.composables.icons.tabler.Tabler
import com.composables.icons.tabler.outline.ChevronLeft
import com.composables.icons.tabler.outline.ChevronRight
import com.composables.icons.tabler.outline.Download
import com.composables.icons.tabler.outline.Adjustments
import com.composables.icons.tabler.outline.InfoCircle
import com.composables.icons.tabler.outline.PlayerPause
import com.composables.icons.tabler.outline.PlayerPlay
import com.composables.icons.tabler.outline.Share
import com.composables.icons.tabler.outline.X
import com.raulshma.jellyplay.core.ui.animation.FadeThroughAnimatedContent
import com.raulshma.jellyplay.core.ui.animation.lazyItemPlacementSpec
import com.raulshma.jellyplay.core.ui.components.ArtworkIconScrim
import com.raulshma.jellyplay.core.ui.components.DelayedLoadingScreen
import com.raulshma.jellyplay.core.ui.components.focusIndicator
import com.raulshma.jellyplay.core.ui.components.LoadingScreen
import com.raulshma.jellyplay.core.ui.components.LocalAnimatedVisibilityScope
import com.raulshma.jellyplay.core.ui.components.LocalImageQualityCap
import com.raulshma.jellyplay.core.ui.components.LocalSharedTransitionScope
import com.raulshma.jellyplay.core.ui.components.SharedArtworkHandoff
import com.raulshma.jellyplay.core.ui.components.rememberImagesDataSaverActive
import com.raulshma.jellyplay.core.ui.components.rememberSharedElementModifier
import com.raulshma.jellyplay.core.ui.image.mediaImageUrl
import com.raulshma.jellyplay.core.ui.image.MediaImage
import com.raulshma.jellyplay.core.ui.image.rememberMediaImageMemoryCacheKey
import com.raulshma.jellyplay.core.ui.message.LocalUserMessageBus
import com.raulshma.jellyplay.core.ui.tv.LocalTvMode
import com.raulshma.jellyplay.core.ui.tv.tvFocusGroupRestorer
import com.raulshma.jellyplay.core.ui.tv.tryRequestFocus
import com.raulshma.jellyplay.core.ui.tv.input.onDpadKeyEvent
import com.raulshma.jellyplay.feature.photos.generated.resources.Res
import com.raulshma.jellyplay.feature.photos.generated.resources.photos_cd_adjust
import com.raulshma.jellyplay.feature.photos.generated.resources.photos_cd_close
import com.raulshma.jellyplay.feature.photos.generated.resources.photos_cd_info
import com.raulshma.jellyplay.feature.photos.generated.resources.photos_cd_next
import com.raulshma.jellyplay.feature.photos.generated.resources.photos_cd_previous
import com.raulshma.jellyplay.feature.photos.generated.resources.photos_cd_save
import com.raulshma.jellyplay.feature.photos.generated.resources.photos_cd_share
import com.raulshma.jellyplay.feature.photos.generated.resources.photos_photo_adjustments
import com.raulshma.jellyplay.feature.photos.generated.resources.photos_photo_brightness
import com.raulshma.jellyplay.feature.photos.generated.resources.photos_photo_contrast
import com.raulshma.jellyplay.feature.photos.generated.resources.photos_photo_failed_to_load
import com.raulshma.jellyplay.feature.photos.generated.resources.photos_photo_saturation
import com.raulshma.jellyplay.feature.photos.generated.resources.photos_photo_saved_to_gallery
import com.raulshma.jellyplay.feature.photos.generated.resources.photos_photo_slideshow
import com.raulshma.jellyplay.feature.photos.generated.resources.photos_photo_start_slideshow
import com.raulshma.jellyplay.feature.photos.generated.resources.photos_photo_stop_slideshow
import com.raulshma.jellyplay.feature.photos.generated.resources.photos_reset

// Filmstrip thumbnails all share the same 6dp smooth-corner shape; a single
// file-level val avoids allocating a fresh AbsoluteSmoothCornerShape per item
// on every recomposition (kept local rather than as a ShapeCache entry because
// ShapeCache tokens flatten to zero corner in synthwave mode, and this shape
// must stay rounded).
private val filmstripThumbShape = smoothCornerShape(6.dp)

/**
 * Network width of the pre-load placeholder request (no tap handoff — deep
 * links): matches the album tile's 400 px poster width so the untagged
 * fallback decodes the same rendition the tile would have.
 */
private const val PHOTO_SHARED_PLACEHOLDER_MAX_WIDTH = 400

/**
 * Holds the viewer's in-flight neighbor prefetches (the home hero's
 * enqueue-targetless-preload posture): the only product is Coil's disk +
 * memory caches — no target, no transition. Each settle REPLACES the
 * outstanding pair first, so a fast swipe that lands before the last prefetch
 * finished drops the now-stale transfer instead of letting it burn bandwidth
 * toward an entry nobody will read; [cancel] runs at composition leave so no
 * prefetch outlives the viewer.
 */
private class NeighborPhotoPrefetcher {
    private var disposables: List<coil3.request.Disposable> = emptyList()

    fun prefetch(context: coil3.PlatformContext, urls: List<String>, decodeSize: coil3.size.Size) {
        cancel()
        disposables = urls.filter { it.isNotBlank() }.map { url ->
            SingletonImageLoader.get(context).enqueue(
                ImageRequest.Builder(context)
                    .data(url)
                    // Same URL + decode size as the display request → the same
                    // auto-derived cache keys (the memory-cache key embeds the
                    // size string). No transition: a targetless preload, only
                    // the caches matter.
                    .size(decodeSize)
                    .build()
            )
        }
    }

    fun cancel() {
        disposables.forEach { it.dispose() }
        disposables = emptyList()
    }
}

/** One arm of the photo viewer's ordered back ladder. */
sealed interface PhotoViewerBackAction {
    data object CloseAdjustments : PhotoViewerBackAction
    data object DismissInfo : PhotoViewerBackAction
    data object CloseFilmstrip : PhotoViewerBackAction
    data object StopSlideshow : PhotoViewerBackAction
    data object ExitViewer : PhotoViewerBackAction
}

/**
 * The viewer's exhaustive back fold: adjustments panel → info overlay →
 * filmstrip → slideshow → exit. Pure so both back sites (the predictive-back
 * callback and the TV remote's D-pad Back) consume the SAME ladder — the two
 * used to hand-copy it and could drift apart.
 */
fun photoViewerBackAction(
    showAdjustments: Boolean,
    showInfo: Boolean,
    showFilmstrip: Boolean,
    isSlideshowActive: Boolean,
): PhotoViewerBackAction = when {
    showAdjustments -> PhotoViewerBackAction.CloseAdjustments
    showInfo -> PhotoViewerBackAction.DismissInfo
    showFilmstrip -> PhotoViewerBackAction.CloseFilmstrip
    isSlideshowActive -> PhotoViewerBackAction.StopSlideshow
    else -> PhotoViewerBackAction.ExitViewer
}

/**
 * The album-tile → viewer shared-element key for one photo. The literal is
 * the cross-module convention every poster source already uses
 * (`"poster_${item.id}"` — PosterCard, ThumbCard, the library grids), so a
 * photo opened from any surface claims the same morph; [PhotoAlbumScreen]
 * and this viewer both derive through here so the two sides cannot drift.
 * A key mismatch fails silently (unpaired shared elements just render), so
 * the literal is pinned by PhotoSharedElementKeyTest.
 */
internal fun photoSharedElementKey(itemId: String): String = "poster_$itemId"

/**
 * Whether the tapped tile's handoff bitmap may paint as the placeholder for
 * the photo currently on screen: always pre-load (the flight itself), and
 * after load only while the OPENED photo is showing. A swiped-to sibling
 * must never paint the opened tile while its own fit decode runs — that
 * would flash the wrong photo (the wrong-morph class the poster sources
 * gate with `showsItemOwnPoster`).
 */
internal fun photoHandoffPlaceholderApplies(currentPhotoId: String?, routeItemId: String): Boolean =
    currentPhotoId == null || currentPhotoId == routeItemId

@Composable
fun PhotoViewerScreen(
    itemId: String,
    parentId: String?,
    onBack: () -> Unit,
    viewModel: PhotoViewerViewModel = koinViewModel(),
) {
    val isTv = LocalTvMode.current
    val bus = LocalUserMessageBus.current
    // Resolved in the composable body — the save-result LaunchedEffect below is
    // not a composable scope (the legacy code deferred this via UiText instead).
    val photoSavedMessage = stringResource(Res.string.photos_photo_saved_to_gallery)
    // One content snapshot (photo/detail/siblings/index/load pair) behind one
    // collect — replacing six hand-synced reads that could observe a torn
    // navigation. Slideshow/export/adjustment states stay separate (hot
    // sliders must not copy the content state per tick).
    val viewerState by viewModel.state
    val photo = viewerState.photo
    val siblings = viewerState.siblings
    val currentIndex = viewerState.currentIndex
    val isLoading = viewerState.isLoading
    val error = viewerState.error
    val photoDetail = viewerState.photoDetail
    val isSlideshowActive by viewModel.isSlideshowActive
    // The save machine's derived projection (a plain Boolean getter over the
    // phase) — the save button's spinner gate reads it exactly as before.
    val isSaving = viewModel.isSaving
    val savePhase by viewModel.savePhase
    val showAdjustments by viewModel.showAdjustments
    // Album-tile → viewer morph (ADR-0025 decision 6): live only when both
    // transition scopes are provided (null on TV / perf-off postures). The
    // tapped tile's handoff (exact URL + decode size it already decoded)
    // lets the ungated shared layer below paint the tile bitmap from the
    // first frame instead of dropping to the untagged URL / blurHash.
    val sharedEnabled = LocalSharedTransitionScope.current != null &&
        LocalAnimatedVisibilityScope.current != null

    val artworkHandoff = remember(itemId) { SharedArtworkHandoff.peek(itemId) }

    LaunchedEffect(itemId, parentId) {
        viewModel.load(itemId, parentId)
    }

    // The pinch/pan transform lives in PhotoTransformState (the PageZoomState
    // idiom): the screen holds no parallel MutableFloatState mirrors, and the
    // gesture thresholds/decisions live in PhotoGesturePolicy beside it.
    val transform = remember { PhotoTransformState() }
    var showControls by remember { mutableStateOf(true) }
    var showInfo by remember { mutableStateOf(false) }
    var showFilmstrip by remember { mutableStateOf(false) }
    var filmstripFocusRequester = remember { FocusRequester() }
    val rootFocusRequester = remember { FocusRequester() }

    LaunchedEffect(currentIndex) {
        transform.reset()
    }

    // The viewport both image paths share — measured once on this root Box
    // (the full-screen surface [PhotoImage] fits its photo into), so the
    // prefetch's decode bounds and the display request's are the same value
    // by construction, and their memory-cache keys can never drift.
    var prefetchViewportWidth by remember { mutableIntStateOf(0) }
    var prefetchViewportHeight by remember { mutableIntStateOf(0) }
    // The neighbor prefetcher + the exact request shape the display path
    // mints: the fit-first rendition URL ([PhotoViewerViewModel.getImageUrl]
    // at [photoFitNetworkMaxWidth], the same builder [PhotoImage] reads for
    // the un-zoomed display) through the same quality-cap transform
    // [MediaImage] applies, decoded at the viewport size with the display
    // path's no-clamp posture. Every settle (swipe / d-pad / slideshow — all
    // funnel through navigateTo's index change) REPLACES the outstanding
    // pair, and leaving the composition cancels whatever is in flight.
    val neighborPrefetcher = remember { NeighborPhotoPrefetcher() }
    DisposableEffect(neighborPrefetcher) {
        onDispose { neighborPrefetcher.cancel() }
    }
    val prefetchContext = coil3.compose.LocalPlatformContext.current
    val prefetchQualityCap = LocalImageQualityCap.current
    // Data saver holds the prefetch back exactly as it holds the display
    // request (which stays on the blurHash while active) — a metered
    // connection never pays for photos the user hasn't opened yet.
    val prefetchDataSaverActive = rememberImagesDataSaverActive()
    LaunchedEffect(
        currentIndex, siblings, prefetchDataSaverActive, prefetchQualityCap,
        prefetchViewportWidth, prefetchViewportHeight,
    ) {
        if (prefetchDataSaverActive) return@LaunchedEffect
        if (prefetchViewportWidth <= 0 || prefetchViewportHeight <= 0) return@LaunchedEffect
        val neighbors = listOfNotNull(
            siblings.getOrNull(currentIndex - 1),
            siblings.getOrNull(currentIndex + 1),
        )
        if (neighbors.isEmpty()) return@LaunchedEffect
        neighborPrefetcher.prefetch(
            context = prefetchContext,
            urls = neighbors.map { neighbor ->
                // Fit-first, matching the display request a swipe to this
                // neighbor mints. (A neighbor already upgraded to the original
                // keeps benefiting: the fitted rendition is exactly the
                // placeholder key its upgraded request hands off to.)
                mediaImageUrl(
                    viewModel.getImageUrl(
                        neighbor,
                        maxWidth = photoFitNetworkMaxWidth(prefetchViewportWidth),
                    ),
                    prefetchQualityCap,
                )
            },
            decodeSize = coil3.size.Size(prefetchViewportWidth, prefetchViewportHeight),
        )
    }

    LaunchedEffect(showFilmstrip) {
        kotlinx.coroutines.delay(100)
        if (showFilmstrip) {
            filmstripFocusRequester.tryRequestFocus("photo_filmstrip")
        } else {
            rootFocusRequester.tryRequestFocus("photo_root")
        }
    }

    // The save machine folds exhaustively over the phase — Idle/Saving are
    // explicitly armless (no snackbar while no save ran or one is in flight),
    // the terminal faces post to the bus and dismiss back to Idle.
    LaunchedEffect(savePhase) {
        when (val phase = savePhase) {
            SavePhotoPhase.Idle -> Unit
            SavePhotoPhase.Saving -> Unit
            SavePhotoPhase.Succeeded -> {
                bus.info(photoSavedMessage)
                viewModel.clearSaveResult()
            }
            is SavePhotoPhase.Failed -> {
                bus.error(phase.message)
                viewModel.clearSaveResult()
            }
        }
    }

    // Register an OnBackInvokedCallback for the predictive-back gesture / system
    // back button. Without this the photo viewer — a full-screen scene with a
    // pointer-input layer that consumes edge events — has no back callback, and
    // the predictive-back swipe crashes while the close button (which calls
    // onBack directly) and the 3-button nav back work. Consumes the same pure
    // layer-peel as the TV remote's onBack (see [photoViewerBackAction]).
    JellyPlayBackHandler(enabled = true) {
        when (photoViewerBackAction(showAdjustments, showInfo, showFilmstrip, isSlideshowActive)) {
            PhotoViewerBackAction.CloseAdjustments -> viewModel.hideAdjustments()
            PhotoViewerBackAction.DismissInfo -> showInfo = false
            PhotoViewerBackAction.CloseFilmstrip -> showFilmstrip = false
            PhotoViewerBackAction.StopSlideshow -> viewModel.stopSlideshow()
            PhotoViewerBackAction.ExitViewer -> onBack()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .focusRequester(rootFocusRequester)
            .focusable()
            .onSizeChanged {
                prefetchViewportWidth = it.width
                prefetchViewportHeight = it.height
            }
            .onDpadKeyEvent(
                onBack = { e ->
                    if (e.isKeyUp) {
                        when (photoViewerBackAction(showAdjustments, showInfo, showFilmstrip, isSlideshowActive)) {
                            PhotoViewerBackAction.CloseAdjustments -> viewModel.hideAdjustments()
                            PhotoViewerBackAction.DismissInfo -> showInfo = false
                            PhotoViewerBackAction.CloseFilmstrip -> showFilmstrip = false
                            PhotoViewerBackAction.StopSlideshow -> viewModel.stopSlideshow()
                            PhotoViewerBackAction.ExitViewer -> onBack()
                        }
                    }
                    true
                },
                onLeft = { e ->
                    if (e.isKeyUp && !showFilmstrip && viewModel.hasPrevious()) {
                        viewModel.navigateTo(currentIndex - 1)
                    }
                    true
                },
                onRight = { e ->
                    if (e.isKeyUp && !showFilmstrip && viewModel.hasNext()) {
                        viewModel.navigateTo(currentIndex + 1)
                    }
                    true
                },
                onUp = { e ->
                    if (e.isKeyUp) {
                        showInfo = !showInfo
                        showFilmstrip = false
                        if (showInfo) {
                            viewModel.hideAdjustments()
                        }
                    }
                    true
                },
                onDown = { e ->
                    if (e.isKeyUp && siblings.size > 1) {
                        showFilmstrip = !showFilmstrip
                        showInfo = false
                        if (showFilmstrip) {
                            viewModel.hideAdjustments()
                        }
                    }
                    true
                },
                onSelect = { e ->
                    if (e.isKeyUp && !isTv) showControls = !showControls
                    true
                },
                onPlayPause = { e ->
                    if (e.isKeyUp) viewModel.toggleSlideshow()
                    true
                },
            ),
    ) {
        // Ungated shared photo layer (the detail hero poster's shape): it
        // composes from the FIRST frame — pre-load it paints the tapped
        // tile's handoff bitmap (or the untagged id URL on a deep link) and
        // carries the shared element, so the morph has a destination during
        // the nav transition instead of composing after it ended (the
        // on-device QA lesson in DetailBodyItems). The same node then
        // upgrades in place to the fitted decode as the load resolves, and
        // its key follows the current photo so a swiped-to sibling morphs
        // back to ITS tile. Perf-off/TV postures render it empty pre-load
        // (see PhotoImage) and keep the spinner face below.
        PhotoImage(
            photo = photo,
            routeItemId = itemId,
            handoff = artworkHandoff,
            sharedElementKey = photoSharedElementKey(photo?.id ?: itemId),
            showSharedPlaceholder = sharedEnabled && error == null,
            viewModel = viewModel,
            currentIndex = currentIndex,
            viewportWidthPx = prefetchViewportWidth,
            viewportHeightPx = prefetchViewportHeight,
            transform = transform,
            onTap = { if (!isTv) showControls = !showControls },
            onDoubleTap = { currentScale ->
                // Same gate as the pan admission: zoomed in → collapse
                // to the fitted identity, at fit → jump to the target.
                if (PhotoGesturePolicy.acceptsPan(currentScale)) {
                    transform.reset()
                } else {
                    transform.zoomTo(PHOTO_DOUBLE_TAP_ZOOM)
                }
            },
        )

        FadeThroughAnimatedContent(
            targetState = when {
                error != null -> "error"
                photo != null -> "content"
                // Shared journeys: the ungated layer above IS the loading
                // face (its entrance is the morph) — a spinner here would
                // only cover the flight. Non-shared postures keep the
                // former delayed-spinner face verbatim.
                sharedEnabled -> "blank"
                isLoading -> "loading"
                else -> "blank" // nothing loaded yet: render nothing (former fallthrough)
            },
            label = "photoViewer",
        ) { extracted ->
        when (extracted) {
            "loading" -> {
                DelayedLoadingScreen()
            }
            "error" -> {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = error ?: stringResource(Res.string.photos_photo_failed_to_load),
                        color = Color.White,
                        style = MaterialTheme.typography.bodyLarge,
                    )
                }
            }
            else -> Unit // "blank"/"content": the photo layer above and the
            // ungated chrome below carry the screen; this AnimatedContent
            // owns only the loading/error faces.
        }
        }

        // Ungated chrome (the detail overlay shape): alignment resolves in
        // the root Box scope here — inside the FadeThrough branch the
        // filmstrip's BottomCenter landed at the top of the screen.
        if (photo != null) {
            AnimatedVisibility(
                    visible = showControls || isTv,
                    enter = fadeIn(MaterialTheme.motionScheme.defaultEffectsSpec()),
                    exit = fadeOut(MaterialTheme.motionScheme.defaultEffectsSpec()),
                ) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        // Full-bleed scrim gradient behind the top controls: it
                        // spans from the very top of the screen (including the
                        // status bar inset) out to the left/right edges, so the
                        // controls stay legible over bright photos. The controls
                        // themselves are padded with the system insets below.
                        // Remembered on the theme scrim colour, not re-allocated
                        // per recomposition (photo nav, slideshow advance,
                        // adjustment ticks).
                        val scrimColor = MaterialTheme.colorScheme.scrim
                        val topScrimBrush = remember(scrimColor) {
                            Brush.verticalGradient(
                                0f to scrimColor.copy(alpha = 0.7f),
                                1f to Color.Transparent,
                            )
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(160.dp)
                                .align(Alignment.TopCenter)
                                .background(topScrimBrush)
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .statusBarsPadding()
                                .navigationBarsPadding()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                        ) {
                            Row(
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                OverlayIconButton(
                                    onClick = onBack,
                                ) {
                                    Icon(Tabler.Outline.X, contentDescription = stringResource(Res.string.photos_cd_close), tint = Color.White)
                                }
                                Spacer(modifier = Modifier.size(8.dp))
                                Text(
                                    text = photo?.name ?: "",
                                    color = Color.White,
                                    style = MaterialTheme.typography.titleSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }

                            if (!isTv) {
                                Spacer(modifier = Modifier.size(8.dp))
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    if (viewModel.canExportPhotos) {
                                        OverlayActionButton(
                                            onClick = {
                                                viewModel.sharePhoto { errorMsg ->
                                                    bus.error(errorMsg)
                                                }
                                            },
                                        ) {
                                            Icon(Tabler.Outline.Share, contentDescription = stringResource(Res.string.photos_cd_share), tint = Color.White, modifier = Modifier.size(20.dp))
                                        }

                                        OverlayActionButton(
                                            onClick = { viewModel.savePhotoToGallery() },
                                        ) {
                                            if (isSaving) {
                                                com.raulshma.jellyplay.core.ui.components.JellyPlayCircularProgressIndicator(modifier = Modifier.size(20.dp), color = Color.White)
                                            } else {
                                                Icon(Tabler.Outline.Download, contentDescription = stringResource(Res.string.photos_cd_save), tint = Color.White, modifier = Modifier.size(20.dp))
                                            }
                                        }
                                    }

                                    OverlayActionButton(
                                        onClick = { viewModel.toggleSlideshow() },
                                    ) {
                                        Icon(
                                            if (isSlideshowActive) Tabler.Outline.PlayerPause else Tabler.Outline.PlayerPlay,
                                            contentDescription = if (isSlideshowActive) stringResource(Res.string.photos_photo_stop_slideshow) else stringResource(Res.string.photos_photo_start_slideshow),
                                            tint = Color.White,
                                            modifier = Modifier.size(20.dp),
                                        )
                                    }

                                    OverlayActionButton(
                                        onClick = {
                                            showInfo = !showInfo
                                            if (showInfo) {
                                                viewModel.hideAdjustments()
                                            }
                                        },
                                    ) {
                                        Icon(Tabler.Outline.InfoCircle, contentDescription = stringResource(Res.string.photos_cd_info), tint = Color.White, modifier = Modifier.size(20.dp))
                                    }

                                    OverlayActionButton(
                                        onClick = {
                                            viewModel.toggleAdjustments()
                                            if (viewModel.showAdjustments.value) {
                                                showInfo = false
                                            }
                                        },
                                    ) {
                                        Icon(Tabler.Outline.Adjustments, contentDescription = stringResource(Res.string.photos_cd_adjust), tint = Color.White, modifier = Modifier.size(20.dp))
                                    }
                                }
                            }
                        }

                        if (siblings.size > 1) {
                            Row(
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .fillMaxWidth()
                                    .padding(bottom = if (siblings.size > 1) 88.dp else 24.dp),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                if (!isTv && viewModel.hasPrevious()) {
                                    OverlayIconButton(
                                        onClick = { viewModel.navigateTo(currentIndex - 1) },
                                    ) {
                                        Icon(Tabler.Outline.ChevronLeft, contentDescription = stringResource(Res.string.photos_cd_previous), tint = Color.White.copy(alpha = 0.7f))
                                    }
                                    Spacer(modifier = Modifier.size(12.dp))
                                }

                                Text(
                                    text = "${currentIndex + 1} / ${siblings.size}",
                                    color = Color.White.copy(alpha = 0.7f),
                                    style = MaterialTheme.typography.labelLarge,
                                )

                                if (!isTv && viewModel.hasNext()) {
                                    Spacer(modifier = Modifier.size(12.dp))
                                    OverlayIconButton(
                                        onClick = { viewModel.navigateTo(currentIndex + 1) },
                                    ) {
                                        Icon(Tabler.Outline.ChevronRight, contentDescription = stringResource(Res.string.photos_cd_next), tint = Color.White.copy(alpha = 0.7f))
                                    }
                                }

                                if (isSlideshowActive) {
                                    Spacer(modifier = Modifier.size(8.dp))
                                    Surface(
                                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.3f),
                                        shape = ShapeCache.smooth4,
                                    ) {
                                        Text(
                                            text = stringResource(Res.string.photos_photo_slideshow),
                                            color = Color.White,
                                            style = MaterialTheme.typography.labelSmall,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                        )
                                    }
                                }
                            }
                        }


                    }
                    }
                }

                AnimatedVisibility(
                    visible = showInfo,
                    enter = fadeIn(MaterialTheme.motionScheme.defaultEffectsSpec()) +
                        slideInVertically(MaterialTheme.motionScheme.defaultSpatialSpec()) { it / 3 },
                    exit = fadeOut(MaterialTheme.motionScheme.fastEffectsSpec()) +
                        slideOutVertically(MaterialTheme.motionScheme.fastSpatialSpec()) { it / 3 },
                ) {
                    PhotoInfoOverlay(
                        photo = photo,
                        detail = photoDetail,
                        onDismiss = { showInfo = false },
                        modifier = Modifier.align(Alignment.BottomCenter),
                    )
                }

                AnimatedVisibility(
                    visible = showAdjustments,
                    enter = fadeIn(MaterialTheme.motionScheme.defaultEffectsSpec()) +
                        slideInVertically(MaterialTheme.motionScheme.defaultSpatialSpec()) { it / 3 },
                    exit = fadeOut(MaterialTheme.motionScheme.fastEffectsSpec()) +
                        slideOutVertically(MaterialTheme.motionScheme.fastSpatialSpec()) { it / 3 },
                ) {
                    PhotoAdjustmentsPanel(
                        viewModel = viewModel,
                        modifier = Modifier.align(Alignment.BottomCenter),
                    )
                }

                if (siblings.size > 1) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .navigationBarsPadding(),
                    ) {
                        PhotoFilmstrip(
                            siblings = siblings,
                            currentIndex = currentIndex,
                            onPhotoClick = { index ->
                                viewModel.navigateTo(index)
                            },
                            thumbnailUrl = viewModel::getThumbnailUrl,
                            focusRequester = filmstripFocusRequester,
                            onBack = { showFilmstrip = false },
                        )
                    }
                }
            }
    }
}

@Composable
private fun PhotoAdjustmentsPanel(
    viewModel: PhotoViewerViewModel,
    modifier: Modifier = Modifier,
) {
    val brightness by viewModel.brightness
    val contrast by viewModel.contrast
    val saturation by viewModel.saturation

    androidx.compose.material3.Surface(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(16.dp),
        color = Color.Black.copy(alpha = 0.8f),
        shape = ShapeCache.smooth12,
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(Res.string.photos_photo_adjustments),
                    color = Color.White,
                    style = MaterialTheme.typography.titleSmall,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    androidx.compose.material3.TextButton(
                        onClick = { viewModel.resetAdjustments() },
                    ) {
                        Text(stringResource(Res.string.photos_reset), color = MaterialTheme.colorScheme.primary)
                    }
                    OverlayIconButton(
                        onClick = { viewModel.hideAdjustments() },
                    ) {
                        Icon(Tabler.Outline.X, contentDescription = stringResource(Res.string.photos_cd_close), tint = Color.White, modifier = Modifier.size(18.dp))
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            Text(stringResource(Res.string.photos_photo_brightness, (brightness * 100).toInt()), color = Color.White, style = MaterialTheme.typography.bodySmall)
            androidx.compose.material3.Slider(
                value = brightness,
                onValueChange = { viewModel.setBrightness(it) },
                valueRange = 0f..2f,
            )
            Text(stringResource(Res.string.photos_photo_contrast, (contrast * 100).toInt()), color = Color.White, style = MaterialTheme.typography.bodySmall)
            androidx.compose.material3.Slider(
                value = contrast,
                onValueChange = { viewModel.setContrast(it) },
                valueRange = 0f..2f,
            )
            Text(stringResource(Res.string.photos_photo_saturation, (saturation * 100).toInt()), color = Color.White, style = MaterialTheme.typography.bodySmall)
            androidx.compose.material3.Slider(
                value = saturation,
                onValueChange = { viewModel.setSaturation(it) },
                valueRange = 0f..2f,
            )
        }
    }
}

@Composable
private fun PhotoImage(
    photo: com.raulshma.jellyplay.core.model.MediaItem?,
    routeItemId: String,
    handoff: SharedArtworkHandoff.Entry?,
    sharedElementKey: String,
    showSharedPlaceholder: Boolean,
    viewModel: PhotoViewerViewModel,
    currentIndex: Int,
    viewportWidthPx: Int,
    viewportHeightPx: Int,
    transform: PhotoTransformState,
    onTap: () -> Unit,
    onDoubleTap: (currentScale: Float) -> Unit,
) {
    val brightness by viewModel.brightness
    val contrast by viewModel.contrast
    val saturation by viewModel.saturation
    val colorFilter = remember(brightness, contrast, saturation) {
        if (brightness == 1f && contrast == 1f && saturation == 1f) {
            null
        } else {
            // The android.graphics.ColorMatrix math lives in the
            // platform seam (androidMain verbatim; desktop builds
            // the same matrix with Compose's ColorMatrix).
            photoAdjustmentColorFilter(brightness, contrast, saturation)
        }
    }
    // Fit-first network ladder. The un-zoomed display requests the
    // viewport-width rendition (server-side maxWidth — the download is
    // bounded to what a Fit display can sample, instead of the original);
    // once a settled zoom passes fit the request upgrades to the original
    // once per photo ([PhotoViewerViewModel.requestOriginalResolution] — the
    // set keeps the upgraded request across swipes so returning re-requests
    // the SAME url from Coil's caches instead of downgrading), and the decode
    // ladder stays the memory bound in both postures. Pre-load (photo == null,
    // the shared-element flight) the ladder stands down: the tapped tile's
    // handoff request paints first (the detail hero's URL fallback chain),
    // then the untagged id-level URL at tile width on a deep link.
    val isOriginalResolution = photo != null && photo.id in viewModel.originalResolutionIds.value
    val fitMaxWidth = photoFitNetworkMaxWidth(viewportWidthPx)
    val fitUrl = remember(photo, fitMaxWidth) {
        photo?.let { viewModel.getImageUrl(it, maxWidth = fitMaxWidth) }
    }
    val originalUrl = if (isOriginalResolution) {
        remember(photo) { viewModel.getImageUrl(photo, maxWidth = null) }
    } else {
        null
    }
    val placeholderUrl = remember(handoff, routeItemId) {
        handoff?.url
            ?: viewModel.getImageUrl(routeItemId, maxWidth = PHOTO_SHARED_PLACEHOLDER_MAX_WIDTH)
    }
    val imageUrl = originalUrl ?: fitUrl ?: placeholderUrl
    // While the upgraded original loads, Coil paints the still-cached fitted
    // decode as its placeholder — the swap from the fitted rendition never
    // drops to the blurHash (swiping back to an upgraded photo benefits the
    // same way). The key reproduces the fitted request's auto-derived
    // memory-cache key: the quality-cap-transformed URL plus Coil's resolved
    // size string under the `coil#size` extra (the display path passes the
    // size unclamped — performanceModeAware = false — so no clamp applies
    // here either). Guarded like the prefetcher above: the viewport reads 0
    // on the photo's first composition frame (pre-layout), where a Size-built
    // key would throw.
    val qualityCap = LocalImageQualityCap.current
    val fitPlaceholderKey = remember(fitUrl, qualityCap, viewportWidthPx, viewportHeightPx) {
        fitUrl?.let { photoFitPlaceholderMemoryCacheKey(it, qualityCap, viewportWidthPx, viewportHeightPx) }
    }
    var lastTapTime by remember { mutableStateOf(0L) }
    // Per-photo, like the screen's transform reset per index: a photo switch
    // restarts at the fitted decode.
    var decodeScale by remember(photo?.id) { mutableFloatStateOf(1f) }
    // Tile→viewer placeholder handoff: while the fitted (or pre-load) decode
    // runs, Coil paints the tapped tile's cached bitmap — the grid image
    // stays on screen across the morph instead of dropping to the blurHash.
    // Applies only until a swipe moves to a sibling (see
    // photoHandoffPlaceholderApplies); the zoom-upgrade path keeps its own
    // fitted-decode placeholder above.
    val handoffPlaceholderKey = rememberMediaImageMemoryCacheKey(
        url = handoff?.url,
        size = handoff?.decodeSize
            ?: coil3.size.Size(PHOTO_SHARED_PLACEHOLDER_MAX_WIDTH, PHOTO_SHARED_PLACEHOLDER_MAX_WIDTH),
    )
    val placeholderKey = fitPlaceholderKey?.takeIf { isOriginalResolution }
        ?: handoffPlaceholderKey.takeIf { photoHandoffPlaceholderApplies(photo?.id, routeItemId) }
    // Decode bounds: the ladder's viewport × settled-zoom once loaded; the
    // handoff tile's own bounds pre-load (its request is already cached at
    // exactly that size).
    val displayDecodeSize = if (photo == null) {
        handoff?.decodeSize
            ?: coil3.size.Size(PHOTO_SHARED_PLACEHOLDER_MAX_WIDTH, PHOTO_SHARED_PLACEHOLDER_MAX_WIDTH)
    } else {
        coil3.size.Size(
            (viewportWidthPx * decodeScale).roundToInt().coerceAtLeast(1),
            (viewportHeightPx * decodeScale).roundToInt().coerceAtLeast(1),
        )
    }
    // Read once here (before the visibility guard below returns) so the
    // shared-element registration is unconditional in this composition.
    val sharedModifier = rememberSharedElementModifier(sharedElementKey)

    // Zoom settle → re-decode: snapshotFlow re-emits on every scale change and
    // collectLatest cancels the pending settle when a new value arrives, so
    // pinch frames keep resetting the timer and the still moment fires it —
    // the same restart-on-new-value semantics the scale-keyed relaunch had,
    // but the subscription is coroutine-side: composition never reads the
    // scale, so pinch frames no longer recompose this scope. ContentScale.Fit
    // re-fits ANY decode to this Box, so swapping the decode size never
    // moves the rendered image — the graphicsLayer below keeps the raw
    // transform and the zoom stays continuous. The same settled zoom past
    // fit is the network ladder's upgrade hook: the request moves to the
    // original resolution (once per photo) exactly when the decode moves
    // past the viewport.
    LaunchedEffect(photo?.id) {
        val loadedPhoto = photo ?: return@LaunchedEffect
        snapshotFlow { transform.scale }
            .collectLatest {
                kotlinx.coroutines.delay(PHOTO_ZOOM_SETTLE_MS)
                val target = photoDecodeTarget(transform.scale, decodeScale) ?: return@collectLatest
                decodeScale = target
                if (target > 1f) viewModel.requestOriginalResolution(loadedPhoto.id)
            }
    }

    // Nothing to fly with: perf-off/TV preloads (the spinner face above owns
    // the screen) and failed loads (the error face does) render empty here,
    // preserving their former look. Shared journeys render the placeholder.
    if (photo == null && !showSharedPlaceholder) {
        Box(modifier = Modifier.fillMaxSize())
        return
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            // A thin adapter: the gesture machine's decisions (zoom band, pan
            // admission, tap discrimination, swipe direction) live in
            // PhotoGesturePolicy / PhotoTransformState — this loop only
            // translates pointer events into those calls.
            .pointerInput(photo?.id ?: routeItemId) {
                // Pre-load the layer is a passive morph surface: no gesture
                // consumption until the photo (and its siblings) resolve.
                if (photo == null) return@pointerInput
                awaitEachGesture {
                    val firstDown = awaitFirstDown()
                    firstDown.consume()

                    val downPosition = firstDown.position
                    var isMultiTouch = false
                    var pastSlop = false
                    var previousDistance = 0f
                    var previousCentroid = firstDown.position
                    var dragDeltaX = 0f
                    var dragDeltaY = 0f

                    do {
                        val event = awaitPointerEvent()
                        val changes = event.changes

                        when {
                            changes.size >= 2 -> {
                                isMultiTouch = true
                                pastSlop = true
                                val pos0 = changes[0].position
                                val pos1 = changes[1].position
                                val distance = (pos0 - pos1).getDistance()
                                val centroid = (pos0 + pos1) / 2f

                                if (previousDistance > 0f) {
                                    val zoom = distance / previousDistance
                                    val pan = centroid - previousCentroid
                                    val newScale = transform.applyPinch(zoom)
                                    if (PhotoGesturePolicy.acceptsPan(newScale)) {
                                        transform.addPan(pan.x, pan.y)
                                    } else {
                                        // A pinch that collapses back into the
                                        // fitted scale re-centers the photo.
                                        transform.resetPan()
                                    }
                                }

                                previousDistance = distance
                                previousCentroid = centroid
                            }
                            !isMultiTouch -> {
                                val change = changes.first()
                                val currentPos = change.position
                                dragDeltaX = currentPos.x - downPosition.x
                                dragDeltaY = currentPos.y - downPosition.y
                                val movement = (currentPos - downPosition).getDistance()

                                if (!pastSlop && movement > viewConfiguration.touchSlop) {
                                    pastSlop = true
                                }

                                if (pastSlop && PhotoGesturePolicy.acceptsPan(transform.scale)) {
                                    val posChange = change.positionChange()
                                    transform.addPan(posChange.x, posChange.y)
                                }
                            }
                        }

                        changes.forEach { it.consume() }
                    } while (changes.any { it.pressed })

                    if (!pastSlop && !isMultiTouch) {
                        // Clock.System epoch-millis read — the double-tap
                        // window math is unchanged.
                        val now = kotlin.time.Clock.System.now().toEpochMilliseconds()
                        if (PhotoGesturePolicy.isDoubleTap(now, lastTapTime)) {
                            onDoubleTap(transform.scale)
                            lastTapTime = 0L
                        } else {
                            onTap()
                            lastTapTime = now
                        }
                    } else if (!isMultiTouch && pastSlop && PhotoGesturePolicy.acceptsSwipe(transform.scale)) {
                        when (PhotoGesturePolicy.swipeDecision(dragDeltaX, dragDeltaY)) {
                            SwipeDecision.PREVIOUS ->
                                if (viewModel.hasPrevious()) {
                                    viewModel.navigateTo(currentIndex - 1)
                                }
                            SwipeDecision.NEXT ->
                                if (viewModel.hasNext()) {
                                    viewModel.navigateTo(currentIndex + 1)
                                }
                            SwipeDecision.NONE -> {}
                        }
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        MediaImage(
            url = imageUrl,
            contentDescription = photo?.name ?: "",
            blurHash = photo?.blurHashes?.primary,
            // The photo is Fit (letterboxed) so the actual image keeps its
            // aspect ratio, but the blurHash background should fill the whole
            // screen behind it instead of letterboxing the same way.
            blurHashContentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxSize()
                // Tile → viewer morph (ADR-0025 decision 6): same key the
                // album/library tiles registered, matching bounds spec via
                // the helper; a plain Modifier when scopes are null.
                .then(sharedModifier)
                .graphicsLayer {
                    scaleX = transform.scale
                    scaleY = transform.scale
                    translationX = transform.offsetX
                    translationY = transform.offsetY
                },
            contentScale = ContentScale.Fit,
            // Decode ladder: viewport-fit at 1×, viewport × the settled zoom
            // after (capped at PHOTO_MAX_DECODE_SCALE) — the decode is always
            // bounded by the viewport regardless of the downloaded rendition.
            // Pre-load it is the handoff tile's own bounds (displayDecodeSize).
            size = displayDecodeSize,
            // Full-screen surface: the ladder's decode passes unclamped —
            // performance mode's concrete-size tiers (768²/256²) would
            // regress the sharpness a full-screen photo needs.
            performanceModeAware = false,
            // Placeholder chain: the fitted decode stands in for the upgraded
            // original while it loads; otherwise the tapped tile's cached
            // bitmap stands in for the fitted/pre-load decode (null once a
            // sibling is showing — see photoHandoffPlaceholderApplies).
            placeholderMemoryCacheKey = placeholderKey,
            colorFilter = colorFilter,
        )
    }
}

@Composable
private fun PhotoInfoOverlay(
    photo: com.raulshma.jellyplay.core.model.MediaItem?,
    detail: com.raulshma.jellyplay.core.model.MediaDetail?,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(16.dp),
        color = Color.Black.copy(alpha = 0.85f),
        shape = ShapeCache.smooth12,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = photo?.name ?: "Photo Info",
                    style = MaterialTheme.typography.titleMedium,
                    color = Color.White,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(modifier = Modifier.width(8.dp))
                OverlayIconButton(onClick = onDismiss) {
                    Icon(Tabler.Outline.X, contentDescription = stringResource(Res.string.photos_cd_close), tint = Color.White, modifier = Modifier.size(18.dp))
                }
            }

            if (detail != null) {
                val scrollState = androidx.compose.foundation.rememberScrollState()
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 220.dp)
                        .verticalScroll(scrollState),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    InfoRow("Date", detail.dateCreated)
                    InfoRow("Tags", detail.tagItems.takeIf { it.isNotEmpty() }?.joinToString(", ") { it.name })
                    InfoRow("People", detail.people.takeIf { it.isNotEmpty() }?.joinToString(", ") { it.name })

                    val mediaSource = detail.mediaSources.firstOrNull()
                    if (mediaSource != null) {
                        InfoRow("File", mediaSource.name)
                        // The one storage-byte table (ByteFormatter) — declared
                        // unifying delta: this site's ÷1000 ladder (and its
                        // "%.1f KB" floor for sub-KB sizes) is gone, sizes now
                        // render on the ÷1024 house convention.
                        InfoRow("Size", mediaSource.size?.formatBytes())
                        mediaSource.mediaStreams.firstOrNull { it.width != null && it.height != null }?.let { stream ->
                            InfoRow("Resolution", "${stream.width} x ${stream.height}")
                        }
                    }

                    val overview = photo?.overview
                    if (overview != null) {
                        Text(
                            text = overview,
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.7f),
                            maxLines = 3,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun InfoRow(label: String, value: String?) {
    if (value != null) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                color = Color.White.copy(alpha = 0.7f),
                modifier = Modifier.width(80.dp),
            )
            Text(
                text = value,
                style = MaterialTheme.typography.bodySmall,
                color = Color.White,
            )
        }
    }
}

@Composable
private fun PhotoFilmstrip(
    siblings: List<com.raulshma.jellyplay.core.model.MediaItem>,
    currentIndex: Int,
    onPhotoClick: (Int) -> Unit,
    /** Item-based thumbnail builder — the sibling MediaItem is in hand here. */
    thumbnailUrl: (com.raulshma.jellyplay.core.model.MediaItem) -> String,
    focusRequester: FocusRequester,
    onBack: () -> Unit,
) {
    val listState = rememberLazyListState()

    LaunchedEffect(currentIndex) {
        if (currentIndex in siblings.indices) {
            listState.animateScrollToItem((currentIndex - 2).coerceAtLeast(0))
        }
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = Color.Black.copy(alpha = 0.8f),
    ) {
        LazyRow(
            state = listState,
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier
                .fillMaxWidth()
                // Restorer wraps the group (before focusGroup) so the filmstrip
                // remembers its last-focused thumbnail; the group also gives the
                // focusRequester a target to redirect into (the row itself has no
                // focus node) — without it the filmstrip grab silently no-ops and
                // the strip is unreachable on TV.
                .tvFocusGroupRestorer()
                .focusRequester(focusRequester)
                .onDpadKeyEvent(
                    onBack = { e ->
                        if (e.isKeyUp) onBack()
                        true
                    },
                    onSelect = { e ->
                        true
                    },
                ),
        ) {
            itemsIndexed(
                items = siblings,
                key = { _, item -> item.id },
                contentType = { _, _ -> "photo_thumbnail" },
            ) { index, item ->
                val isSelected = index == currentIndex
                val interactionSource = remember { MutableInteractionSource() }
                val isFocused by interactionSource.collectIsFocusedAsState()
                val isHighlighted = isSelected || isFocused
                val placementSpec = lazyItemPlacementSpec()

                Box(
                    modifier = Modifier
                        .animateItem(placementSpec = placementSpec)
                        .size(if (isHighlighted) 64.dp else 52.dp)
                        .clip(filmstripThumbShape)
                        .background(Color.DarkGray.copy(alpha = 0.5f))
                        .clickable(
                            interactionSource = interactionSource,
                            indication = null,
                        ) { onPhotoClick(index) },
                    contentAlignment = Alignment.Center,
                ) {
                    MediaImage(
                        url = thumbnailUrl(item),
                        contentDescription = item.name,
                        blurHash = item.blurHashes.primary,
                        size = com.raulshma.jellyplay.core.ui.image.rememberDpDecodeSize(64.dp),
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop,
                    )
                    if (isHighlighted) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .clip(filmstripThumbShape)
                                .background(
                                    if (isFocused) MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)
                                    else MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
                                )
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun OverlayIconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Box(
        modifier = modifier
            .size(44.dp)
            .focusIndicator(CircleShape)
            .clip(CircleShape)
            // White icon chrome over an arbitrary photo — the dark scrim circle
            // keeps it legible over white photos, where the raw image offers no
            // contrast (the top-edge gradient only covers the title row).
            .background(ArtworkIconScrim)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}

@Composable
private fun OverlayActionButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Box(
        modifier = modifier
            .size(44.dp)
            .focusIndicator(CircleShape)
            .clip(CircleShape)
            .background(ArtworkIconScrim)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}

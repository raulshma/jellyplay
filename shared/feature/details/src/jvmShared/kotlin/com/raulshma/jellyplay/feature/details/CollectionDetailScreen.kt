package com.raulshma.jellyplay.feature.details

import com.raulshma.jellyplay.core.ui.components.posterSharedElementKey
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.size.Size as CoilSize
import com.raulshma.jellyplay.core.designsystem.theme.detailEntrance
import com.raulshma.jellyplay.core.designsystem.theme.rememberDetailEntrance
import com.raulshma.jellyplay.core.model.MediaItem
import com.raulshma.jellyplay.core.model.MediaQuickActionScope
import com.raulshma.jellyplay.core.model.MediaType
import com.composables.icons.tabler.Tabler
import com.composables.icons.tabler.outline.LayoutGrid
import com.raulshma.jellyplay.core.ui.adaptive.LocalAdaptiveInfo
import com.raulshma.jellyplay.core.ui.adaptive.bottomPadding
import com.raulshma.jellyplay.core.ui.adaptive.contentPadding
import com.raulshma.jellyplay.core.ui.adaptive.gridMinSize
import com.raulshma.jellyplay.core.ui.adaptive.itemSpacing
import com.raulshma.jellyplay.core.ui.components.JellyPlayScreenScaffold
import com.raulshma.jellyplay.core.ui.components.TopBarStyle
import com.raulshma.jellyplay.core.ui.components.ErrorScreen
import com.raulshma.jellyplay.core.ui.components.DelayedLoadingScreen
import com.raulshma.jellyplay.core.ui.components.DeferredRefreshEffect
import com.raulshma.jellyplay.core.model.progressFraction
import com.raulshma.jellyplay.core.ui.animation.FadeThroughAnimatedContent
import com.raulshma.jellyplay.core.ui.components.PosterCard
import com.raulshma.jellyplay.core.ui.components.LocalMediaQuickActionController
import com.raulshma.jellyplay.core.ui.components.QuickActionAdapter
import com.raulshma.jellyplay.core.ui.components.QuickActionIntakeHost
import com.raulshma.jellyplay.core.ui.components.rememberQuickActionIntake
import com.raulshma.jellyplay.core.ui.image.MediaImage
import com.raulshma.jellyplay.core.ui.tv.LocalTvMode
import com.raulshma.jellyplay.core.ui.tv.TvFocusableGrid
import com.raulshma.jellyplay.core.ui.tv.input.onDpadKey
import com.raulshma.jellyplay.feature.details.generated.resources.Res
import com.raulshma.jellyplay.feature.details.generated.resources.detail_collection_empty_description
import com.raulshma.jellyplay.feature.details.generated.resources.detail_collection_empty_title
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CollectionDetailScreen(
    collectionId: String,
    onItemClick: (String) -> Unit,
    onBack: () -> Unit,
    onSeerrItemClick: (tmdbId: Int, mediaType: String) -> Unit = { _, _ -> },
    viewModel: CollectionDetailViewModel = koinViewModel(),
) {
    LaunchedEffect(collectionId) {
        viewModel.loadCollection(collectionId)
    }

    DeferredRefreshEffect(viewModel.deferredRefresher)

    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val moreFromState by viewModel.moreFromState.collectAsStateWithLifecycle()
    val success = state as? CollectionDetailUiState.Success
    val items = success?.items ?: emptyList()
    val title = success?.detail?.item?.name ?: "Collection"

    val backdropVisible = remember { mutableStateOf(false) }
    val contentVisible = remember { mutableStateOf(false) }

    // Shared entrance progress for the poster grid — the same
    // [rememberDetailEntrance] + [detailEntrance] pair as the downloads list.
    // ONE Animatable for the whole grid replaces the per-cell
    // `mutableStateOf + LaunchedEffect + AnimatedVisibility` triple; it starts
    // at the exact moment the per-cell animations used to (when the loaded
    // state arrives), and cells read it inside the modifier's draw-phase
    // lambda, so cells composed later during scroll just see the settled 1f
    // and render immediately.
    val gridEntrance = rememberDetailEntrance(start = success != null)

    LaunchedEffect(success) {
        if (success != null) {
            backdropVisible.value = true
            contentVisible.value = true
        }
    }

    // Collected (not read as a .value snapshot inside the intake's
    // isDownloaded lambda) so the resolver is rebuilt when the downloaded set
    // changes — a download completing flips the card's Download↔Remove-download
    // action without waiting for an unrelated recomposition. The set is
    // distinct-collapsed upstream, so active transfers don't churn it.
    val downloadedIds by viewModel.downloadedIds.collectAsStateWithLifecycle()

    // Long-press / TV-Menu quick actions for collection cards, on the shared
    // intake (core/ui — see QuickActionIntake). Download / Remove download
    // ride the same intake as the library grid (#147).
    val quickActionIntake = rememberQuickActionIntake(
        scope = MediaQuickActionScope.DETAIL,
        includeDownload = true,
        isDownloaded = remember(downloadedIds) {
            { item: MediaItem -> downloadedIds.contains(item.id) }
        },
        adapter = remember(viewModel, onItemClick) {
            QuickActionAdapter(
                onPlay = { item -> onItemClick(item.id) },
                onOpenDetail = { item -> onItemClick(item.id) },
                onMarkPlayed = viewModel::markItemPlayed,
                onDownload = { item -> viewModel.downloadItem(item, onOpenDetail = onItemClick) },
                onRemoveDownload = viewModel::removeItemDownload,
            )
        },
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onDpadKey(
                onMenu = {
                    quickActionIntake.openFocusedItem()
                    true
                },
            ),
    ) {
        CompositionLocalProvider(LocalMediaQuickActionController provides quickActionIntake.controller) {
        JellyPlayScreenScaffold(
            title = title,
            onBack = onBack,
            topBarStyle = TopBarStyle.Collapsing,
        ) { padding ->
        FadeThroughAnimatedContent(
            targetState = state,
            contentKey = { it::class },
            label = "collectionDetail",
        ) { face ->
        when (face) {
            CollectionDetailUiState.Loading -> {
                DelayedLoadingScreen(modifier = Modifier.padding(padding))
            }

            is CollectionDetailUiState.Error -> {
                ErrorScreen(
                    message = (state as CollectionDetailUiState.Error).message,
                    onRetry = { viewModel.loadCollection(collectionId) },
                    modifier = Modifier.padding(padding),
                )
            }

            is CollectionDetailUiState.Success -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding),
                ) {
                    AnimatedVisibility(
                            visible = backdropVisible.value,
                            enter = fadeIn(MaterialTheme.motionScheme.slowEffectsSpec()) + slideInVertically(
                                initialOffsetY = { -it / 6 },
                                animationSpec = MaterialTheme.motionScheme.slowSpatialSpec(),
                            ),
                            exit = fadeOut(MaterialTheme.motionScheme.fastEffectsSpec()) + slideOutVertically(animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(), targetOffsetY = { -it / 6 })
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(200.dp),
                            ) {
                                MediaImage(
                                    // The loaded collection item's id IS the route id —
                                    // resolve through the tag-aware accessor so the URL
                                    // carries the collection's own Backdrop tag; the raw
                                    // getter covers the not-yet-loaded frame.
                                    url = success?.detail?.item
                                        ?.takeIf { it.id == collectionId }
                                        ?.let { viewModel.backdrop(it) }
                                        ?: viewModel.getBackdropUrl(collectionId),
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .graphicsLayer { alpha = 0.7f },
                                    // Full-width backdrop banner (~200 dp tall). Decode large
                                    // enough for tablets/TV rather than the blurry 512 default.
                                    size = CoilSize(1280, 720),
                                )
                            }
                        }

                    AnimatedVisibility(
                        visible = contentVisible.value,
                        enter = fadeIn(
                            MaterialTheme.motionScheme.defaultEffectsSpec()
                        ),
                        exit = fadeOut(MaterialTheme.motionScheme.fastEffectsSpec())
                    ) {
                        val adaptiveInfo = LocalAdaptiveInfo.current
                        val isTv = LocalTvMode.current
                        val contentPad = adaptiveInfo.contentPadding(isTv)
                        val gridMin = adaptiveInfo.gridMinSize(isTv)
                        val spacing = adaptiveInfo.itemSpacing(isTv)

                        // an empty collection previously rendered
                        // just the backdrop banner with nothing below. Surface a
                        // proper empty state instead of a bare grid.
                        if (items.isEmpty()) {
                            com.raulshma.jellyplay.core.ui.components.ScreenEmptyState(
                                icon = Tabler.Outline.LayoutGrid,
                                title = stringResource(Res.string.detail_collection_empty_title),
                                description = stringResource(Res.string.detail_collection_empty_description),
                                modifier = Modifier.fillMaxSize(),
                            )
                        } else {
                        TvFocusableGrid(
                            items = items,
                            key = { it.id },
                            columns = GridCells.Adaptive(gridMin),
                            // The Seerr "Missing from this collection" strip
                            // — full-span above the library items.
                            extraContent = {
                                item(span = { androidx.compose.foundation.lazy.grid.GridItemSpan(maxLineSpan) }) {
                                    com.raulshma.jellyplay.core.ui.components.seerr.SeerrMoreFromStrip(
                                        state = moreFromState,
                                        onItemClick = onSeerrItemClick,
                                    )
                                }
                            },
                            contentPadding = PaddingValues(
                                horizontal = contentPad,
                                vertical = 8.dp,
                            ),
                            horizontalArrangement = Arrangement.spacedBy(spacing),
                            verticalArrangement = Arrangement.spacedBy(spacing),
                            modifier = Modifier.fillMaxSize(),
                            contentType = { "mediaItem" },
                            onFocusedIndexChange = { index -> items.getOrNull(index)?.let { quickActionIntake.tvFocusedItem = it } },
                        ) { index, item, focusModifier ->
                            val itemProgress = item.progressFraction()
                            PosterCard(
                                item = item,
                                // Keyed on the item (not its id) so a tag change re-keys.
                                imageUrl = remember(item) { viewModel.poster(item) },
                                onClick = { onItemClick(item.id) },
                                // graphicsLayer before focusModifier so the reveal
                                // wraps the whole cell (focus indicator included),
                                // matching the AnimatedVisibility wrapper it
                                // replaces: fade + slide up from 1/8 of the cell
                                // height. The shared Animatable is read inside
                                // the modifier's draw-phase lambda, so cells
                                // composed later during scroll render at the
                                // settled 1f immediately.
                                modifier = Modifier
                                    .detailEntrance(progress = { gridEntrance.value }, itemIndex = index)
                                    .then(focusModifier),
                                showProgress = itemProgress != null && itemProgress > 0f,
                                progressPercent = itemProgress ?: 0f,
                                sharedElementKey = posterSharedElementKey(item.id),
                            )
                        }
                        } // close else (items non-empty)
                    }
                }
            }
        }
        }
        } // close scaffold content lambda
        } // close CompositionLocalProvider
    } // close Box
    // Quick-action sheet + remove-download confirm — the shared intake hosts
    // both (removal only ever deletes the local download; the server copy is
    // untouched).
    QuickActionIntakeHost(quickActionIntake)
} // close CollectionDetailScreen

package com.raulshma.jellyplay.feature.music.musichome

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
import com.raulshma.jellyplay.core.ui.components.PullToRefreshBox
import com.raulshma.jellyplay.core.ui.components.DeferredRefreshEffect
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.unit.dp
import org.koin.compose.viewmodel.koinViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.raulshma.jellyplay.core.ui.components.ErrorScreen
import com.raulshma.jellyplay.core.ui.components.ScreenEmptyState
import com.raulshma.jellyplay.core.ui.components.ScreenLoadingState
import com.raulshma.jellyplay.core.ui.components.rememberScreenBackgroundColorState
import com.raulshma.jellyplay.core.ui.adaptive.LocalAdaptiveInfo
import com.raulshma.jellyplay.core.ui.adaptive.WindowSizeClass
import com.raulshma.jellyplay.core.ui.adaptive.bottomPadding
import com.raulshma.jellyplay.core.ui.tv.LocalTvMode
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import com.raulshma.jellyplay.core.ui.tv.TvGrabInitialFocus
import com.raulshma.jellyplay.core.ui.tv.tvFocusGroupRestorer
import com.raulshma.jellyplay.feature.music.components.RecentlyPlayedSection
import com.raulshma.jellyplay.feature.music.components.ArtistsSection
import com.raulshma.jellyplay.feature.music.components.MusicHomeQuickLinks
import com.raulshma.jellyplay.feature.music.components.NewReleasesSection
import com.raulshma.jellyplay.feature.music.generated.resources.Res
import com.raulshma.jellyplay.feature.music.generated.resources.music_check_jellyfin_libraries
import com.raulshma.jellyplay.feature.music.generated.resources.music_loading_music
import com.raulshma.jellyplay.feature.music.generated.resources.music_no_music_available
import com.composables.icons.tabler.Tabler
import com.composables.icons.tabler.outline.*
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import com.raulshma.jellyplay.core.ui.animation.FadeThroughAnimatedContent

/**
 * Bundles the navigation actions passed into [MusicHomeScreen].
 *
 * Grouping them into a single `@Immutable` value lets the navigation call site
 * `remember` one instance, so the music subtree is treated as skip-worthy by
 * the Compose compiler instead of recomposing on every parent state change
 * (each unstable lambda parameter would otherwise be a distinct stability
 * key). Mirrors the [com.raulshma.jellyplay.feature.home.HomeCallbacks] /
 * [com.raulshma.jellyplay.feature.settings.SettingsNavActions] pattern.
 *
 * Seven actions are plain navigator pushes (identical per shell, wired once in
 * the shared section graph). [onNowPlayingClick] and [onAmbientClick] are the
 * Now Playing / Ambient quick links' host-supplied actions — each shell reads its
 * own audio core at click time, so they arrive via the shell's
 * `ShellHostHooks` rather than the shared graph.
 *
 * Callers should construct via `remember(...) { MusicNavActions(...) }` so
 * the same instance is reused across recompositions.
 */
@Immutable
data class MusicNavActions(
    /** Open the generic media detail screen; also the Recently Played /
     * Favorite Tracks row-leaf click (a track's detail). */
    val onItemClick: (itemId: String) -> Unit = {},
    val onAlbumClick: (albumId: String) -> Unit = {},
    val onArtistClick: (artistId: String) -> Unit = {},
    val onArtistsClick: () -> Unit = {},
    val onAlbumsClick: () -> Unit = {},
    val onTracksClick: () -> Unit = {},
    val onGenresClick: () -> Unit = {},
    val onPlaylistsClick: () -> Unit = {},
    val onNowPlayingClick: () -> Unit = {},
    val onAmbientClick: () -> Unit = {},
)

@OptIn(ExperimentalMaterial3Api::class, androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
fun MusicHomeScreen(
    navActions: MusicNavActions,
    viewModel: MusicHomeViewModel = koinViewModel(),
) {
    val onItemClick = navActions.onItemClick
    val onAlbumClick = navActions.onAlbumClick
    val onArtistClick = navActions.onArtistClick
    val onArtistsClick = navActions.onArtistsClick
    val onAlbumsClick = navActions.onAlbumsClick
    val onTracksClick = navActions.onTracksClick
    val onGenresClick = navActions.onGenresClick
    val onPlaylistsClick = navActions.onPlaylistsClick
    val onNowPlayingClick = navActions.onNowPlayingClick
    val onAmbientClick = navActions.onAmbientClick

    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    DeferredRefreshEffect(viewModel.deferredRefresher)
    val backgroundColorState = rememberScreenBackgroundColorState()
    val scope = rememberCoroutineScope()

    val adaptiveInfo = LocalAdaptiveInfo.current
    val isExpanded = adaptiveInfo.windowSizeClass != WindowSizeClass.Compact
    val isTv = LocalTvMode.current

    val initialFocusRequester = remember { FocusRequester() }
    val quickLinksFirstAction = remember { FocusRequester() }

    // Focus groups for each section to build a vertical chain
    val quickLinksRow = remember { FocusRequester() }

    val artistsHeader = remember { FocusRequester() }
    val artistsRow = remember { FocusRequester() }

    val latestAlbumsHeader = remember { FocusRequester() }
    val latestAlbumsRow = remember { FocusRequester() }

    val topRatedAlbumsHeader = remember { FocusRequester() }
    val topRatedAlbumsRow = remember { FocusRequester() }

    val recentlyPlayedHeader = remember { FocusRequester() }
    val recentlyPlayedRow = remember { FocusRequester() }

    val favoriteTracksHeader = remember { FocusRequester() }
    val favoriteTracksRow = remember { FocusRequester() }

    TvGrabInitialFocus(
        focusRequester = initialFocusRequester,
        itemCount = uiState.sections.size,
        tag = "music_home_init"
    )

    PullToRefreshBox(
        isRefreshing = uiState.isLoading && uiState.sections.isNotEmpty(),
        onRefresh = {
            viewModel.refresh()
        },
        modifier = Modifier
            .fillMaxSize()
            .drawBehind { drawRect(backgroundColorState.value) }
            .statusBarsPadding(),
    ) {
        FadeThroughAnimatedContent(
            targetState = uiState,
            contentKey = { it.phase },
            label = "musicHome",
        ) { state ->
            when (state.phase) {
                MusicHomePhase.Error -> ErrorScreen(
                    message = state.error.orEmpty(),
                    onRetry = { scope.launch { viewModel.loadSections() } },
                )
                MusicHomePhase.Loading -> ScreenLoadingState(message = stringResource(Res.string.music_loading_music))
                MusicHomePhase.Empty -> ScreenEmptyState(
                    icon = Tabler.Outline.Music,
                    title = stringResource(Res.string.music_no_music_available),
                    description = stringResource(Res.string.music_check_jellyfin_libraries),
                )
                MusicHomePhase.Content -> {
                    val sections = state.sections
                    // Look up each section by typed identity (exhaustive over MusicHomeSectionType),
                    // so a renamed label can never silently hide a section.
                    fun section(type: MusicHomeSectionType): MusicHomeSection? =
                        sections.firstOrNull { it.type == type }

                    val artistsSection = section(MusicHomeSectionType.FAVORITE_ARTISTS)
                    val latestAlbumsSection = section(MusicHomeSectionType.LATEST_ALBUMS)
                    val topRatedAlbumsSection = section(MusicHomeSectionType.TOP_RATED_ALBUMS)
                    val recentlyPlayedSection = section(MusicHomeSectionType.RECENTLY_PLAYED)
                    val favoriteTracksSection = section(MusicHomeSectionType.FAVORITE_TRACKS)
                    val spotlightSection = listOfNotNull(
                        recentlyPlayedSection,
                        latestAlbumsSection,
                        favoriteTracksSection,
                        artistsSection,
                        topRatedAlbumsSection,
                    ).firstOrNull() ?: sections.first()
                    val spotlightItem = spotlightSection.items.first()

                    // Dynamic list of active sections/cards to build the vertical chain.
                    // Each entry is (headerFocusRequester?, rowFocusRequester); the quick-links
                    // row has no header so its header slot is null.
                    val activeChain = remember(sections) {
                        buildList {
                            add(Pair(null as FocusRequester?, quickLinksRow))
                            if (artistsSection != null) add(Pair(artistsHeader, artistsRow))
                            if (latestAlbumsSection != null) add(Pair(latestAlbumsHeader, latestAlbumsRow))
                            if (topRatedAlbumsSection != null) add(Pair(topRatedAlbumsHeader, topRatedAlbumsRow))
                            if (recentlyPlayedSection != null) add(Pair(recentlyPlayedHeader, recentlyPlayedRow))
                            if (favoriteTracksSection != null) add(Pair(favoriteTracksHeader, favoriteTracksRow))
                        }
                    }

                    // Inline helpers to query activeChain neighbors
                    val getHeaderFocusLinks = remember(activeChain) {
                        { index: Int ->
                            if (index <= 0) Pair(null, null)
                            else Pair(activeChain[index - 1].second, activeChain[index].second)
                        }
                    }

                    val getRowFocusLinks = remember(activeChain) {
                        { index: Int ->
                            if (index < 0) Pair(null, null)
                            else {
                                val up = activeChain[index].first ?: (if (index > 0) activeChain[index - 1].second else null)
                                val down = if (index < activeChain.lastIndex) {
                                    activeChain[index + 1].first ?: activeChain[index + 1].second
                                } else {
                                    null
                                }
                                Pair(up, down)
                            }
                        }
                    }

                    LazyColumn(
                        state = rememberLazyListState(),
                        modifier = Modifier
                            .fillMaxSize()
                            .tvFocusGroupRestorer(),
                        horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally,
                        contentPadding = PaddingValues(
                            bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + adaptiveInfo.bottomPadding(isTv)
                        ),
                    ) {
                        item(key = "music_spotlight") {
                            Spacer(modifier = Modifier.height(72.dp))
                            MusicHomeSpotlight(
                                item = spotlightItem,
                                eyebrow = stringResource(spotlightSection.type.displayNameRes),
                                imageUrl = viewModel.artworkUrls.poster(spotlightItem),
                                isExpanded = isExpanded,
                                isTv = isTv,
                                playFocusRequester = initialFocusRequester,
                                downFocusRequester = quickLinksFirstAction,
                                onPlay = {
                                    when (spotlightSection.type) {
                                        MusicHomeSectionType.FAVORITE_ARTISTS -> viewModel.playArtist(spotlightItem.id)
                                        MusicHomeSectionType.LATEST_ALBUMS,
                                        MusicHomeSectionType.TOP_RATED_ALBUMS -> viewModel.playAlbum(spotlightItem.id)
                                        MusicHomeSectionType.RECENTLY_PLAYED,
                                        MusicHomeSectionType.FAVORITE_TRACKS -> viewModel.playSpotlightTrack(spotlightItem, spotlightSection.items)
                                    }
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .widthIn(max = 1440.dp)
                                    .padding(horizontal = 24.dp),
                            )
                        }

                        item(key = "music_quick_links") {
                            val index = activeChain.indexOfFirst { it.second == quickLinksRow }
                            val (_, downLink) = getRowFocusLinks(index)

                            Spacer(modifier = Modifier.height(28.dp))
                            MusicHomeQuickLinks(
                                onNowPlayingClick = onNowPlayingClick,
                                onAmbientClick = onAmbientClick,
                                onTracksClick = onTracksClick,
                                onAlbumsClick = onAlbumsClick,
                                onArtistsClick = onArtistsClick,
                                onGenresClick = onGenresClick,
                                onPlaylistsClick = onPlaylistsClick,
                                firstFocusRequester = quickLinksFirstAction,
                                rowFocusRequester = quickLinksRow,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .widthIn(max = 1440.dp),
                                rowModifier = Modifier.focusProperties {
                                    @Suppress("DEPRECATION")
                                    exit = { direction ->
                                        when (direction) {
                                            FocusDirection.Up -> initialFocusRequester
                                            FocusDirection.Down -> downLink ?: FocusRequester.Default
                                            else -> FocusRequester.Default
                                        }
                                    }
                                }
                            )
                        }

                        artistsSection?.let { section ->
                            item {
                                val index = activeChain.indexOfFirst { it.second == artistsRow }
                                val (headerUp, _) = getHeaderFocusLinks(index)
                                val (_, rowDown) = getRowFocusLinks(index)

                                Spacer(modifier = Modifier.height(24.dp))
                                ArtistsSection(
                                    artists = section.items,
                                    onArtistClick = onArtistClick,
                                    onArtistPlayClick = { artistId ->
                                        viewModel.playArtist(artistId)
                                    },
                                    onViewAllClick = onArtistsClick,
                                    // The section rows' builders stay raw-id: the section
                                    // components resolve by item id internally, so no
                                    // MediaItem (hence no tag) is in hand at this call site.
                                    imageUrlBuilder = { viewModel.getImageUrl(it) },
                                    modifier = Modifier.fillMaxWidth().widthIn(max = 1440.dp),
                                    headerFocusRequester = artistsHeader,
                                    rowFocusRequester = artistsRow,
                                    upFocusRequester = headerUp,
                                    downFocusRequester = rowDown,
                                )
                            }
                        }

                        latestAlbumsSection?.let { section ->
                            item {
                                val index = activeChain.indexOfFirst { it.second == latestAlbumsRow }
                                val (headerUp, _) = getHeaderFocusLinks(index)
                                val (_, rowDown) = getRowFocusLinks(index)

                                Spacer(modifier = Modifier.height(24.dp))
                                NewReleasesSection(
                                    albums = section.items,
                                    onAlbumClick = onAlbumClick,
                                    onAlbumPlayClick = { albumId ->
                                        viewModel.playAlbum(albumId)
                                    },
                                    onPlayAllClick = {
                                        viewModel.playAlbums(section.items)
                                    },
                                    onShuffleClick = {
                                        viewModel.shuffleAlbums(section.items)
                                    },
                                    imageUrlBuilder = { viewModel.getImageUrl(it) },
                                    modifier = Modifier.fillMaxWidth().widthIn(max = 1440.dp),
                                    headerFocusRequester = latestAlbumsHeader,
                                    rowFocusRequester = latestAlbumsRow,
                                    upFocusRequester = headerUp,
                                    downFocusRequester = rowDown,
                                )
                            }
                        }

                        topRatedAlbumsSection?.let { section ->
                            item {
                                val index = activeChain.indexOfFirst { it.second == topRatedAlbumsRow }
                                val (headerUp, _) = getHeaderFocusLinks(index)
                                val (_, rowDown) = getRowFocusLinks(index)

                                Spacer(modifier = Modifier.height(24.dp))
                                NewReleasesSection(
                                    albums = section.items,
                                    onAlbumClick = onAlbumClick,
                                    onAlbumPlayClick = { albumId ->
                                        viewModel.playAlbum(albumId)
                                    },
                                    onPlayAllClick = {
                                        viewModel.playAlbums(section.items)
                                    },
                                    onShuffleClick = {
                                        viewModel.shuffleAlbums(section.items)
                                    },
                                    imageUrlBuilder = { viewModel.getImageUrl(it) },
                                    modifier = Modifier.fillMaxWidth().widthIn(max = 1440.dp),
                                    title = stringResource(section.type.displayNameRes),
                                    subtitle = stringResource(section.type.subtitleRes),
                                    headerFocusRequester = topRatedAlbumsHeader,
                                    rowFocusRequester = topRatedAlbumsRow,
                                    upFocusRequester = headerUp,
                                    downFocusRequester = rowDown,
                                )
                            }
                        }

                        recentlyPlayedSection?.let { section ->
                            item {
                                val index = activeChain.indexOfFirst { it.second == recentlyPlayedRow }
                                val (headerUp, _) = getHeaderFocusLinks(index)
                                val (_, rowDown) = getRowFocusLinks(index)

                                Spacer(modifier = Modifier.height(24.dp))
                                RecentlyPlayedSection(
                                    tracks = section.items,
                                    onTrackClick = onItemClick,
                                    onTrackPlayClick = { idx ->
                                        viewModel.playAll(section.items, idx)
                                    },
                                    onPlayAllClick = {
                                        viewModel.playAll(section.items)
                                    },
                                    onShuffleClick = {
                                        viewModel.shufflePlay(section.items)
                                    },
                                    imageUrlBuilder = { viewModel.getImageUrl(it) },
                                    modifier = Modifier.fillMaxWidth().widthIn(max = 1440.dp),
                                    headerFocusRequester = recentlyPlayedHeader,
                                    rowFocusRequester = recentlyPlayedRow,
                                    upFocusRequester = headerUp,
                                    downFocusRequester = rowDown,
                                )
                            }
                        }

                        favoriteTracksSection?.let { section ->
                            item {
                                val index = activeChain.indexOfFirst { it.second == favoriteTracksRow }
                                val (headerUp, _) = getHeaderFocusLinks(index)
                                val (_, rowDown) = getRowFocusLinks(index)

                                Spacer(modifier = Modifier.height(24.dp))
                                RecentlyPlayedSection(
                                    tracks = section.items,
                                    onTrackClick = onItemClick,
                                    onTrackPlayClick = { idx ->
                                        viewModel.playAll(section.items, idx)
                                    },
                                    onPlayAllClick = {
                                        viewModel.playAll(section.items)
                                    },
                                    onShuffleClick = {
                                        viewModel.shufflePlay(section.items)
                                    },
                                    imageUrlBuilder = { viewModel.getImageUrl(it) },
                                    modifier = Modifier.fillMaxWidth().widthIn(max = 1440.dp),
                                    title = stringResource(section.type.displayNameRes),
                                    subtitle = stringResource(section.type.subtitleRes),
                                    headerFocusRequester = favoriteTracksHeader,
                                    rowFocusRequester = favoriteTracksRow,
                                    upFocusRequester = headerUp,
                                    downFocusRequester = rowDown,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private enum class MusicHomePhase { Error, Loading, Empty, Content }

private val MusicHomeUiState.phase: MusicHomePhase
    get() = when {
        sections.isNotEmpty() -> MusicHomePhase.Content
        error != null -> MusicHomePhase.Error
        isLoading -> MusicHomePhase.Loading
        else -> MusicHomePhase.Empty
    }

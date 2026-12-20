package com.raulshma.jellyplay.feature.player.video.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.composables.icons.tabler.Tabler
import com.composables.icons.tabler.outline.*
import com.raulshma.jellyplay.core.designsystem.theme.AnimationTokens
import com.raulshma.jellyplay.core.designsystem.theme.LocalArtworkColors
import com.raulshma.jellyplay.core.designsystem.theme.LocalThemeAppearance
import com.raulshma.jellyplay.core.designsystem.theme.LyricEmphasisTokens
import com.raulshma.jellyplay.core.designsystem.theme.ShapeCache
import com.raulshma.jellyplay.core.designsystem.theme.appearanceBorder
import com.raulshma.jellyplay.core.designsystem.theme.bundleBorder
import com.raulshma.jellyplay.core.designsystem.theme.backdropInkColor
import com.raulshma.jellyplay.core.designsystem.theme.lyricEmphasisWeight
import com.raulshma.jellyplay.core.model.LyricsLine
import com.raulshma.jellyplay.core.model.MediaItem as JellyfinMediaItem
import com.raulshma.jellyplay.core.model.PersonInfo
import com.raulshma.jellyplay.core.ui.image.MediaImage
import com.raulshma.jellyplay.core.ui.image.rememberDpDecodeSize
import com.raulshma.jellyplay.core.ui.tv.rememberTvFocusState
import com.raulshma.jellyplay.core.ui.tv.tvFocusGroupRestorer
import com.raulshma.jellyplay.core.ui.tv.tvFocusIndicator
import com.raulshma.jellyplay.feature.player.video.TrackOption
import com.raulshma.jellyplay.feature.player.video.generated.resources.Res
import com.raulshma.jellyplay.feature.player.video.generated.resources.player_video_audio_stream
import com.raulshma.jellyplay.feature.player.video.generated.resources.player_video_cast_and_crew
import com.raulshma.jellyplay.feature.player.video.generated.resources.player_video_cast_connected_streaming
import com.raulshma.jellyplay.feature.player.video.generated.resources.player_video_cast_connecting_device
import com.raulshma.jellyplay.feature.player.video.generated.resources.player_video_companion
import com.raulshma.jellyplay.feature.player.video.generated.resources.player_video_disconnect
import com.raulshma.jellyplay.feature.player.video.generated.resources.player_video_episode_title
import com.raulshma.jellyplay.feature.player.video.generated.resources.player_video_episodes
import com.raulshma.jellyplay.feature.player.video.generated.resources.player_video_lyrics
import com.raulshma.jellyplay.feature.player.video.generated.resources.player_video_lyrics_subtitles_tab
import com.raulshma.jellyplay.feature.player.video.generated.resources.player_video_media_tracks
import com.raulshma.jellyplay.feature.player.video.generated.resources.player_video_no_episodes_found
import com.raulshma.jellyplay.feature.player.video.generated.resources.player_video_overview_tab
import com.raulshma.jellyplay.feature.player.video.generated.resources.player_video_pause
import com.raulshma.jellyplay.feature.player.video.generated.resources.player_video_play
import com.raulshma.jellyplay.feature.player.video.generated.resources.player_video_poster
import com.raulshma.jellyplay.feature.player.video.generated.resources.player_video_rotate_screen
import com.raulshma.jellyplay.feature.player.video.generated.resources.player_video_seek_backward_10s
import com.raulshma.jellyplay.feature.player.video.generated.resources.player_video_seek_forward_30s
import com.raulshma.jellyplay.feature.player.video.generated.resources.player_video_selected
import com.raulshma.jellyplay.feature.player.video.generated.resources.player_video_subtitles
import com.raulshma.jellyplay.feature.player.video.generated.resources.player_video_synopsis
import com.raulshma.jellyplay.feature.player.video.generated.resources.player_video_unknown
import com.raulshma.jellyplay.feature.player.video.generated.resources.player_video_volume
import com.raulshma.jellyplay.feature.player.video.rememberIsPortraitOrientation
import kotlinx.coroutines.flow.StateFlow
import org.jetbrains.compose.resources.stringResource

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CompanionDashboard(
    title: String,
    subtitle: String,
    overview: String,
    people: List<PersonInfo>,
    lyricsLines: List<LyricsLine>,
    artworkUrl: String?,
    isPlaying: Boolean,
    // StateFlow rather than a collected Long so the cast position tick (multiple
    // times per second during playback) is collected *inside* the leaf consumers
    // (CompanionControlBar + SubtitlesTabContent) instead of at the dashboard
    // root. Threading a raw Long here forced the whole ~850-line composable
    // (header, poster, tabs, tab content) to recompose per tick; only the slider
    // + two time labels and the lyrics active-line index actually need it.
    castPositionFlow: StateFlow<Long>,
    // StateFlow rather than a pre-collected Float for the same reason: the
    // volume slider in CompanionControlBar is the only reader, and it changes
    // continuously while a slider drag (or cast-session volume event) is in
    // flight.
    castVolumeFlow: StateFlow<Float>,
    durationMs: Long,
    isConnecting: Boolean,
    audioTracks: List<TrackOption>,
    subtitleTracks: List<TrackOption>,
    episodes: List<JellyfinMediaItem>,
    onPlayPause: () -> Unit,
    onSeekBack: () -> Unit,
    onSeekForward: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onVolumeChange: (Float) -> Unit,
    onDisconnect: () -> Unit,
    onSelectAudioTrack: (TrackOption) -> Unit,
    onSelectSubtitleTrack: (TrackOption) -> Unit,
    onPlayEpisode: (String) -> Unit,
    /** Tag-carrying portrait resolver for the cast-and-crew row (the VM's [ArtworkUrls] slot). */
    personPortraitUrl: (PersonInfo) -> String,
    /** Tag-carrying episode poster resolver for the episodes tab. */
    episodePosterUrl: (JellyfinMediaItem) -> String,
    onToggleOrientation: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val artworkColors = LocalArtworkColors.current
    val coroutineScope = rememberCoroutineScope()
    val isPortrait = rememberIsPortraitOrientation()

    // Smooth backdrop colors derived from artwork
    val dominantColor = artworkColors?.dominant ?: MaterialTheme.colorScheme.primaryContainer
    val darkMutedColor = artworkColors?.darkMuted ?: MaterialTheme.colorScheme.background

    val animatedBgStart by animateColorAsState(
        targetValue = dominantColor,
        animationSpec = MaterialTheme.motionScheme.slowEffectsSpec(),
        label = "bgStart"
    )
    val animatedBgEnd by animateColorAsState(
        targetValue = darkMutedColor,
        animationSpec = MaterialTheme.motionScheme.slowEffectsSpec(),
        label = "bgEnd"
    )
    // Ink derives from the backdrop tone, never fixed white: a light artwork
    // gradient (or the light-theme scheme fallback) would swallow white text
    // whole. Every ink/border in this file reads this pair — threaded down to
    // the sub-composables as `ink` so header and tab content cannot disagree
    // mid-animation (animated base here, artwork target in the leaves).
    val ink = backdropInkColor(animatedBgEnd)
    val inkSecondary = ink.copy(alpha = 0.7f)

    var selectedTab by remember { mutableIntStateOf(0) }
    val tabs = listOf(
        Res.string.player_video_overview_tab,
        Res.string.player_video_lyrics_subtitles_tab,
        Res.string.player_video_episodes,
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        animatedBgEnd,
                        animatedBgStart.copy(alpha = 0.35f),
                        animatedBgEnd
                    )
                )
            )
    ) {
        // Floating ambient color blobs
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.5f)
                .align(Alignment.TopCenter)
                .blur(80.dp)
                .graphicsLayer { alpha = 0.45f }
                .background(
                    // Rebuilt only when the artwork palette changes, not on
                    // every dashboard recomposition (tab switches, play-state
                    // flips, track-list loads).
                    remember(dominantColor) {
                        Brush.radialGradient(
                            colors = listOf(dominantColor, Color.Transparent),
                            radius = 800f
                        )
                    }
                )
        )

        if (isPortrait) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding(),
                contentPadding = PaddingValues(bottom = 24.dp)
            ) {
                // Header Bar
                item { CompanionHeaderRow(isConnecting = isConnecting, onToggleOrientation = onToggleOrientation, onDisconnect = onDisconnect, ink = ink, inkSecondary = inkSecondary) }

                // Poster & Metadata Stack
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        MediaImage(
                            url = artworkUrl.orEmpty(),
                            contentDescription = stringResource(Res.string.player_video_poster),
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(width = 135.dp, height = 202.dp)
                                .clip(ShapeCache.smooth16)
                                .appearanceBorder(LocalThemeAppearance.current.bundleBorder(BorderStroke(1.dp, ink.copy(alpha = 0.12f))), ShapeCache.smooth16)
                        )

                        Spacer(Modifier.height(16.dp))

                        Text(
                            text = title,
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center,
                            color = ink
                        )
                        if (subtitle.isNotBlank()) {
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = subtitle,
                                style = MaterialTheme.typography.bodyLarge,
                                color = inkSecondary,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }

                // Controls panel
                item {
                    Box(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                    ) {
                        CompanionControlBar(
                            isPlaying = isPlaying,
                            castPositionFlow = castPositionFlow,
                            castVolumeFlow = castVolumeFlow,
                            durationMs = durationMs,
                            onPlayPause = onPlayPause,
                            onSeekBack = onSeekBack,
                            onSeekForward = onSeekForward,
                            onSeekTo = onSeekTo,
                            onVolumeChange = onVolumeChange,
                            ink = ink, inkSecondary = inkSecondary
                        )
                    }
                }

                // Tabs
                item {
                    TabRow(
                        selectedTabIndex = selectedTab,
                        containerColor = Color.Transparent,
                        divider = {},
                        indicator = { tabPositions ->
                            TabRowDefaults.SecondaryIndicator(
                                Modifier.tabIndicatorOffset(tabPositions[selectedTab]),
                            )
                        },
                        modifier = Modifier.padding(horizontal = 16.dp)
                    ) {
                        tabs.forEachIndexed { index, name ->
                            Tab(
                                selected = selectedTab == index,
                                onClick = { selectedTab = index },
                                text = {
                                    Text(
                                        stringResource(name),
                                        fontWeight = if (selectedTab == index) FontWeight.Bold else FontWeight.Normal
                                    )
                                }
                            )
                        }
                    }
                }

                // Tab content frame
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp)
                            .clip(ShapeCache.smooth24)
                            .background(MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.35f))
                            .appearanceBorder(LocalThemeAppearance.current.bundleBorder(BorderStroke(1.dp, ink.copy(alpha = 0.08f))), ShapeCache.smooth24)
                            .heightIn(min = 250.dp, max = 500.dp)
                    ) {
                        when (selectedTab) {
                            0 -> OverviewTabContent(overview = overview, people = people, personPortraitUrl = personPortraitUrl, ink = ink, inkSecondary = inkSecondary)
                            1 -> SubtitlesTabContent(
                                lyricsLines = lyricsLines,
                                castPositionFlow = castPositionFlow,
                                audioTracks = audioTracks,
                                subtitleTracks = subtitleTracks,
                                onSelectAudioTrack = onSelectAudioTrack,
                                onSelectSubtitleTrack = onSelectSubtitleTrack,
                                ink = ink, inkSecondary = inkSecondary
                            )
                            2 -> EpisodesTabContent(episodes = episodes, onPlayEpisode = onPlayEpisode, episodePosterUrl = episodePosterUrl, ink = ink, inkSecondary = inkSecondary)
                        }
                    }
                }
            }
        } else {
            // Landscape layout
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
            ) {
                // Header Bar
                CompanionHeaderRow(isConnecting = isConnecting, onToggleOrientation = onToggleOrientation, onDisconnect = onDisconnect, ink = ink, inkSecondary = inkSecondary)

                // Main Details and Metadata View
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(20.dp)
                ) {
                    // Media Poster Card
                    MediaImage(
                        url = artworkUrl.orEmpty(),
                        contentDescription = stringResource(Res.string.player_video_poster),
                        size = rememberDpDecodeSize(90.dp, 135.dp),
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(width = 90.dp, height = 135.dp)
                            .clip(ShapeCache.smooth16)
                            .appearanceBorder(LocalThemeAppearance.current.bundleBorder(BorderStroke(1.dp, ink.copy(alpha = 0.12f))), ShapeCache.smooth16)
                    )

                    Column(
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            color = ink
                        )
                        if (subtitle.isNotBlank()) {
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = subtitle,
                                style = MaterialTheme.typography.bodyLarge,
                                color = inkSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                // Tab Rows
                TabRow(
                    selectedTabIndex = selectedTab,
                    containerColor = Color.Transparent,
                    divider = {},
                    indicator = { tabPositions ->
                        TabRowDefaults.SecondaryIndicator(
                            Modifier.tabIndicatorOffset(tabPositions[selectedTab]),
                        )
                    },
                    modifier = Modifier.padding(horizontal = 16.dp)
                ) {
                    tabs.forEachIndexed { index, name ->
                        Tab(
                            selected = selectedTab == index,
                            onClick = { selectedTab = index },
                            text = {
                                Text(
                                    stringResource(name),
                                    fontWeight = if (selectedTab == index) FontWeight.Bold else FontWeight.Normal
                                )
                            }
                        )
                    }
                }

                // Tab Content Frame
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(16.dp)
                        .clip(ShapeCache.smooth24)
                        .background(MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.35f))
                        .appearanceBorder(LocalThemeAppearance.current.bundleBorder(BorderStroke(1.dp, ink.copy(alpha = 0.08f))), ShapeCache.smooth24)
                ) {
                    when (selectedTab) {
                        0 -> OverviewTabContent(overview = overview, people = people, personPortraitUrl = personPortraitUrl, ink = ink, inkSecondary = inkSecondary)
                        1 -> SubtitlesTabContent(
                            lyricsLines = lyricsLines,
                            castPositionFlow = castPositionFlow,
                            audioTracks = audioTracks,
                            subtitleTracks = subtitleTracks,
                            onSelectAudioTrack = onSelectAudioTrack,
                            onSelectSubtitleTrack = onSelectSubtitleTrack,
                            ink = ink, inkSecondary = inkSecondary
                        )
                        2 -> EpisodesTabContent(episodes = episodes, onPlayEpisode = onPlayEpisode, episodePosterUrl = episodePosterUrl, ink = ink, inkSecondary = inkSecondary)
                    }
                }

                // Playback Controls Panel
                CompanionControlBar(
                    isPlaying = isPlaying,
                    castPositionFlow = castPositionFlow,
                    castVolumeFlow = castVolumeFlow,
                    durationMs = durationMs,
                    onPlayPause = onPlayPause,
                    onSeekBack = onSeekBack,
                    onSeekForward = onSeekForward,
                    onSeekTo = onSeekTo,
                    onVolumeChange = onVolumeChange,
                    ink = ink, inkSecondary = inkSecondary
                )
            }
        }
    }
}

@Composable
fun OverviewTabContent(
    overview: String,
    people: List<PersonInfo>,
    personPortraitUrl: (PersonInfo) -> String,
    ink: Color,
    inkSecondary: Color,
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .tvFocusGroupRestorer(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        if (overview.isNotBlank()) {
            item {
                Column {
                    Text(
                        text = stringResource(Res.string.player_video_synopsis),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = overview,
                        style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 22.sp),
                        color = ink.copy(alpha = 0.85f)
                    )
                }
            }
        }

        if (people.isNotEmpty()) {
            item {
                Column {
                    Text(
                        text = stringResource(Res.string.player_video_cast_and_crew),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Spacer(Modifier.height(10.dp))
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(people, key = { it.id }, contentType = { "person" }) { person ->
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier.width(72.dp)
                            ) {
                                val avatarUrl = remember(person, personPortraitUrl) { personPortraitUrl(person) }
                                MediaImage(
                                    url = avatarUrl,
                                    contentDescription = person.name,
                                    size = rememberDpDecodeSize(60.dp),
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(60.dp)
                                        .clip(CircleShape),
                                )
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = person.name,
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    textAlign = TextAlign.Center,
                                    color = ink
                                )
                                person.role?.let { role ->
                                    Text(
                                        text = role,
                                        style = MaterialTheme.typography.labelSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        textAlign = TextAlign.Center,
                                        color = inkSecondary
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SubtitlesTabContent(
    lyricsLines: List<LyricsLine>,
    castPositionFlow: StateFlow<Long>,
    audioTracks: List<TrackOption>,
    subtitleTracks: List<TrackOption>,
    onSelectAudioTrack: (TrackOption) -> Unit,
    onSelectSubtitleTrack: (TrackOption) -> Unit,
    ink: Color,
    inkSecondary: Color,
) {
    // Collect the cast position tick at this leaf — the derivedStateOf below
    // already gates recomposition to active-line crossings, but receiving the
    // raw Long from the dashboard root would still force the dashboard itself
    // to recompose on every tick.
    val currentPositionMs by castPositionFlow.collectAsStateWithLifecycle()
    var subTabSelected by remember { mutableIntStateOf(if (lyricsLines.isNotEmpty()) 0 else 1) }

    Column(modifier = Modifier.fillMaxSize()) {
        if (lyricsLines.isNotEmpty()) {
            TabRow(
                selectedTabIndex = subTabSelected,
                containerColor = Color.Transparent,
                divider = {},
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
            ) {
                Tab(
                    selected = subTabSelected == 0,
                    onClick = { subTabSelected = 0 },
                    text = { Text(stringResource(Res.string.player_video_lyrics)) }
                )
                Tab(
                    selected = subTabSelected == 1,
                    onClick = { subTabSelected = 1 },
                    text = { Text(stringResource(Res.string.player_video_media_tracks)) }
                )
            }
        }

        Box(modifier = Modifier.weight(1f)) {
            if (lyricsLines.isNotEmpty() && subTabSelected == 0) {
                // Real-time scrolling lyrics. derivedStateOf ensures recomposition fires
                // only when the active line index actually crosses a lyric boundary —
                // currentPositionMs ticks multiple times per second but most ticks do
                // not change the active line.
                val activeLineIndex by remember {
                    derivedStateOf {
                        lyricsLines.indexOfLast { it.timeMs <= currentPositionMs }.coerceAtLeast(0)
                    }
                }

                // One scalar for the whole list (ADR-0025 decision 19): rows
                // derive their emphasis weight and color crossfade in draw phase.
                val activeIndexState = animateFloatAsState(
                    targetValue = activeLineIndex.toFloat(),
                    animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
                    label = "companionLyricActiveLineIndex",
                )
                val inactiveLyricColor = inkSecondary
                val activeLyricColor = MaterialTheme.colorScheme.primary
                val lyricStyle = MaterialTheme.typography.titleMedium.copy(fontSize = 18.sp)

                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(vertical = 40.dp, horizontal = 20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    // Keyed by index — stable per line so slot identity survives any
                    // re-emission of the same lyrics list (e.g. a parent recomposition).
                    itemsIndexed(lyricsLines, key = { idx, _ -> "lyric_$idx" }, contentType = { _, _ -> "lyric" }) { index, line ->
                        val isActive = index == activeLineIndex
                        val fontWeight = if (isActive) FontWeight.Bold else FontWeight.Normal
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .graphicsLayer {
                                    val weight = lyricEmphasisWeight(activeIndexState.value, index)
                                    val scaleVal = 1f +
                                        (LyricEmphasisTokens.COMPANION_LYRIC_ACTIVE_SCALE - 1f) * weight
                                    scaleX = scaleVal
                                    scaleY = scaleVal
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = line.text,
                                style = lyricStyle,
                                fontWeight = fontWeight,
                                color = inactiveLyricColor,
                                textAlign = TextAlign.Center,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .graphicsLayer {
                                        alpha = 1f - lyricEmphasisWeight(activeIndexState.value, index)
                                    },
                            )
                            Text(
                                text = line.text,
                                style = lyricStyle,
                                fontWeight = fontWeight,
                                color = activeLyricColor,
                                textAlign = TextAlign.Center,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .graphicsLayer {
                                        alpha = lyricEmphasisWeight(activeIndexState.value, index)
                                    },
                            )
                        }
                    }
                }
            } else {
                // Subtitle and Audio selectors
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .tvFocusGroupRestorer(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    if (audioTracks.isNotEmpty()) {
                        item {
                            Text(
                                stringResource(Res.string.player_video_audio_stream),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Spacer(Modifier.height(8.dp))
                            TrackSelectorGroup(tracks = audioTracks, onSelect = onSelectAudioTrack, ink = ink, inkSecondary = inkSecondary)
                        }
                    }

                    if (subtitleTracks.isNotEmpty()) {
                        item {
                            Text(
                                stringResource(Res.string.player_video_subtitles),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Spacer(Modifier.height(8.dp))
                            TrackSelectorGroup(tracks = subtitleTracks, onSelect = onSelectSubtitleTrack, ink = ink, inkSecondary = inkSecondary)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun TrackSelectorGroup(
    tracks: List<TrackOption>,
    onSelect: (TrackOption) -> Unit,
    ink: Color,
    inkSecondary: Color,
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        tracks.forEach { track ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(ShapeCache.smooth12)
                    .background(
                        if (track.isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f)
                        else Color.Transparent
                    )
                    .clickable { onSelect(track) }
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text(
                        text = track.label.ifBlank { stringResource(Res.string.player_video_unknown) },
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = if (track.isSelected) FontWeight.Bold else FontWeight.Normal,
                        color = if (track.isSelected) MaterialTheme.colorScheme.primary else ink
                    )
                    track.language?.let { lang ->
                        Text(
                            text = lang.uppercase(),
                            style = MaterialTheme.typography.labelSmall,
                            color = inkSecondary
                        )
                    }
                }

                if (track.isSelected) {
                    Icon(
                        imageVector = Tabler.Outline.Check,
                        contentDescription = stringResource(Res.string.player_video_selected),
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun EpisodesTabContent(
    episodes: List<JellyfinMediaItem>,
    onPlayEpisode: (String) -> Unit,
    episodePosterUrl: (JellyfinMediaItem) -> String,
    ink: Color,
    inkSecondary: Color,
) {
    if (episodes.isEmpty()) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            Text(
                stringResource(Res.string.player_video_no_episodes_found),
                style = MaterialTheme.typography.bodyMedium,
                color = inkSecondary
            )
        }
    } else {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .tvFocusGroupRestorer(),
            contentPadding = PaddingValues(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(episodes, key = { it.id }, contentType = { "episode" }) { episode ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(ShapeCache.smooth12)
                        .clickable { onPlayEpisode(episode.id) }
                        .padding(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    val thumbUrl = remember(episode, episodePosterUrl) { episodePosterUrl(episode) }
                    MediaImage(
                        url = thumbUrl,
                        contentDescription = episode.name,
                        size = rememberDpDecodeSize(80.dp, 50.dp),
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(width = 80.dp, height = 50.dp)
                            .clip(ShapeCache.smooth8)
                    )

                    Column(
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            text = stringResource(Res.string.player_video_episode_title, episode.episodeNumber ?: 0, episode.name),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = ink,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        episode.overview?.let { overview ->
                            Text(
                                text = overview,
                                style = MaterialTheme.typography.bodySmall,
                                color = inkSecondary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun CompanionControlBar(
    isPlaying: Boolean,
    castPositionFlow: StateFlow<Long>,
    castVolumeFlow: StateFlow<Float>,
    durationMs: Long,
    onPlayPause: () -> Unit,
    onSeekBack: () -> Unit,
    onSeekForward: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onVolumeChange: (Float) -> Unit,
    ink: Color,
    inkSecondary: Color,
) {
    // Collect the high-frequency cast position tick here, at the leaf that
    // actually renders the slider + time labels, instead of receiving a
    // pre-collected Long from the dashboard root. This confines the per-tick
    // recomposition to CompanionControlBar (and the lyrics tab via its own
    // derivedStateOf) and stops the entire CompanionDashboard tree from
    // recomposing on every position update.
    val currentPositionMs by castPositionFlow.collectAsStateWithLifecycle()
    val volume by castVolumeFlow.collectAsStateWithLifecycle()
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(ShapeCache.smooth32)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.55f))
            .appearanceBorder(LocalThemeAppearance.current.bundleBorder(BorderStroke(1.dp, ink.copy(alpha = 0.08f))), ShapeCache.smooth32)
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Timeline & Slider
        val formattedPosition = remember(currentPositionMs) { formatDuration(currentPositionMs) }
        val formattedDuration = remember(durationMs) { formatDuration(durationMs) }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(formattedPosition, style = MaterialTheme.typography.labelMedium, color = inkSecondary)
            Text(formattedDuration, style = MaterialTheme.typography.labelMedium, color = inkSecondary)
        }

        // Scrub-then-commit: the drag publishes only the local
        // dragValue — the old wiring sent a Cast-channel RPC per pointer
        // frame, each running the full SyncPlay→cast→local seek ladder. One
        // commit lands on release; while dragging, the local value wins over
        // the incoming position ticks (the LiveSeekBar anti-fight pattern).
        var isSeekDragging by remember { mutableStateOf(false) }
        var dragPositionMs by remember { mutableFloatStateOf(currentPositionMs.toFloat()) }
        LaunchedEffect(currentPositionMs) {
            if (!isSeekDragging) dragPositionMs = currentPositionMs.toFloat()
        }
        Slider(
            value = if (durationMs > 0) dragPositionMs else 0f,
            valueRange = 0f..(if (durationMs > 0) durationMs.toFloat() else 1f),
            onValueChange = { pos ->
                isSeekDragging = true
                dragPositionMs = pos
            },
            onValueChangeFinished = {
                isSeekDragging = false
                onSeekTo(dragPositionMs.toLong())
            },
            colors = SliderDefaults.colors(
                inactiveTrackColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.24f),
            ),
            modifier = Modifier.fillMaxWidth()
        )

        // Buttons Bar
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Volume controls
            var localVolume by remember(volume) { mutableStateOf(volume) }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.width(100.dp)
            ) {
                Icon(
                    imageVector = if (localVolume <= 0.01f) Tabler.Outline.Volume3 else Tabler.Outline.Volume,
                    contentDescription = stringResource(Res.string.player_video_volume),
                    tint = ink,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(Modifier.width(6.dp))
                Slider(
                    value = localVolume,
                    onValueChange = { localVolume = it },
                    // Commit-on-release: the RPC moves out of the
                    // drag frames; the settled value lands once.
                    onValueChangeFinished = { onVolumeChange(localVolume) },
                    modifier = Modifier.weight(1f)
                )
            }

            // Seek Back
            val seekBackFocusState = rememberTvFocusState(focusedScale = AnimationTokens.TvFocusScaleHero)
            IconButton(
                onClick = onSeekBack,
                modifier = Modifier
                    .then(seekBackFocusState.focusModifier)
                    .tvFocusIndicator(seekBackFocusState, CircleShape),
            ) {
                Icon(
                    imageVector = Tabler.Outline.PlayerSkipBack,
                    contentDescription = stringResource(Res.string.player_video_seek_backward_10s),
                    tint = ink,
                    modifier = Modifier.size(24.dp)
                )
            }

            // Play/Pause Floating Circle
            val playPauseFocusState = rememberTvFocusState(focusedScale = AnimationTokens.TvFocusScaleTransport)
            FloatingActionButton(
                onClick = onPlayPause,
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                shape = CircleShape,
                modifier = Modifier.size(56.dp)
                    .then(playPauseFocusState.focusModifier)
                    .tvFocusIndicator(playPauseFocusState, CircleShape)
            ) {
                Icon(
                    imageVector = if (isPlaying) Tabler.Outline.PlayerPause else Tabler.Outline.PlayerPlay,
                    contentDescription = if (isPlaying) stringResource(Res.string.player_video_pause) else stringResource(Res.string.player_video_play),
                    modifier = Modifier.size(28.dp)
                )
            }

            // Seek Forward
            val seekForwardFocusState = rememberTvFocusState(focusedScale = AnimationTokens.TvFocusScaleHero)
            IconButton(
                onClick = onSeekForward,
                modifier = Modifier
                    .then(seekForwardFocusState.focusModifier)
                    .tvFocusIndicator(seekForwardFocusState, CircleShape),
            ) {
                Icon(
                    imageVector = Tabler.Outline.PlayerSkipForward,
                    contentDescription = stringResource(Res.string.player_video_seek_forward_30s),
                    tint = ink,
                    modifier = Modifier.size(24.dp)
                )
            }

            // Dummy spacing to balance the volume row
            Spacer(modifier = Modifier.width(100.dp))
        }
    }
}

private fun formatDuration(durationMs: Long): String =
    com.raulshma.jellyplay.core.ui.components.formatDurationMs(durationMs)

/**
 * Top header bar of the Companion (cast) dashboard: cast icon + connection
 * status on the left, rotate-screen + disconnect buttons on the right. Shared
 * by the portrait (LazyColumn item) and landscape (Column) layouts, which
 * previously duplicated this block byte-for-byte apart from focus-state var
 * naming.
 */
@Composable
private fun CompanionHeaderRow(
    isConnecting: Boolean,
    onToggleOrientation: () -> Unit,
    onDisconnect: () -> Unit,
    ink: Color,
    inkSecondary: Color,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Tabler.Outline.Cast,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(24.dp)
            )
            Column {
                Text(
                    text = if (isConnecting) stringResource(Res.string.player_video_cast_connecting_device) else stringResource(Res.string.player_video_cast_connected_streaming),
                    style = MaterialTheme.typography.labelMedium,
                    color = inkSecondary
                )
                Text(
                    text = stringResource(Res.string.player_video_companion),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = ink
                )
            }
        }

        val rotateFocusState = rememberTvFocusState(focusedScale = AnimationTokens.TvFocusScaleHero)
        val disconnectFocusState = rememberTvFocusState(focusedScale = AnimationTokens.TvFocusScaleButton)
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onToggleOrientation,
                colors = IconButtonDefaults.iconButtonColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                    contentColor = ink
                ),
                modifier = Modifier.size(36.dp)
                    .then(rotateFocusState.focusModifier)
                    .tvFocusIndicator(rotateFocusState, CircleShape)
            ) {
                Icon(
                    imageVector = Tabler.Outline.Rotate,
                    contentDescription = stringResource(Res.string.player_video_rotate_screen),
                    modifier = Modifier.size(18.dp)
                )
            }

            Button(
                onClick = onDisconnect,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer
                ),
                shape = ShapeCache.smoothPill,
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                modifier = Modifier
                    .then(disconnectFocusState.focusModifier)
                    .tvFocusIndicator(disconnectFocusState, ShapeCache.smoothPill)
            ) {
                Icon(
                    imageVector = Tabler.Outline.X,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(stringResource(Res.string.player_video_disconnect), style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}


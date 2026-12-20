package com.raulshma.jellyplay.feature.details

import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MediumTopAppBar
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.composables.icons.tabler.Tabler
import com.composables.icons.tabler.outline.DotsVertical
import com.composables.icons.tabler.outline.Volume2
import com.composables.icons.tabler.outline.VolumeOff
import com.raulshma.jellyplay.core.designsystem.theme.ShapeCache
import com.raulshma.jellyplay.core.designsystem.theme.disabledContentColor
import com.raulshma.jellyplay.core.ui.animation.verticalFadingEdges
import com.raulshma.jellyplay.core.ui.components.ArtworkIconScrim
import com.raulshma.jellyplay.core.ui.components.CircleBgBackButton
import com.raulshma.jellyplay.core.ui.components.TvSafeSheet
import com.raulshma.jellyplay.core.ui.components.focusIndicator
import com.raulshma.jellyplay.core.ui.tv.LocalTvMode
import com.raulshma.jellyplay.core.ui.tv.verticalWrapAround
import com.raulshma.jellyplay.feature.details.generated.resources.Res
import com.raulshma.jellyplay.feature.details.generated.resources.detail_cd_options
import com.raulshma.jellyplay.feature.details.generated.resources.detail_cd_theme_music_mute
import com.raulshma.jellyplay.feature.details.generated.resources.detail_cd_theme_music_unmute
import org.jetbrains.compose.resources.stringResource

/**
 * The options menu's ONE slot — replaces the former `menuExpanded` +
 * `showTvOptionsMenu` boolean pair, whose both-true state rendered the
 * touch dropdown and the TV sheet over each other. The fork is the
 * surface, decided once by [detailOptionsMenuForTv]: TV gets the sheet
 * (D-pad list), touch gets the dropdown.
 */
internal enum class DetailOptionsMenu {
    Dropdown,
    TvSheet,
}

/**
 * How far below the collapsed bar the top-bar container colour fades to
 * transparent (see the brush in [DetailTopBar]).
 */
private val detailTopBarFadeHeight = 40.dp

/** The surface fork (formerly inline in the overflow button's onClick). */
internal fun detailOptionsMenuForTv(isTv: Boolean): DetailOptionsMenu =
    if (isTv) DetailOptionsMenu.TvSheet else DetailOptionsMenu.Dropdown

/**
 * The collapsing medium top bar for the detail screen: back button, item title
 * (fades in as the backdrop scrolls under), and the overflow options menu
 * (touch `DropdownMenu` + TV `TvSafeSheet`).
 *
 * Extracted verbatim from the former `DetailContent` in `MediaDetailScreen.kt`;
 * behaviour is identical. The [mediaOptions] list is the single source of truth
 * shared between the touch dropdown and the TV sheet so they can never drift.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DetailTopBar(
    itemName: String,
    scrollState: DetailScrollState,
    onBack: () -> Unit,
    mediaOptions: List<MediaOption>,
    contentFocusRequester: FocusRequester,
    scrollBehavior: androidx.compose.material3.TopAppBarScrollBehavior,
    modifier: Modifier = Modifier,
    /** Whether the mute chip renders at all — only while theme audio plays. */
    themeMusicVisible: Boolean = false,
    /** The per-series memory the chip's icon reflects (muted → VolumeOff). */
    themeMusicMuted: Boolean = false,
    onToggleThemeMusicMuted: (Boolean) -> Unit = {},
    /**
     * Reports the options menu's open state to the host (V-29): the detail
     * backdrop holds its ambient trailer still while the menu is up, so the
     * artwork doesn't change behind the panel the user is reading.
     */
    onOptionsMenuOpenChange: (Boolean) -> Unit = {},
) {
    // Per-frame values are read as State refs: the container colour inside the
    // drawWithCache below, the collapse progress inside the title's graphicsLayer,
    // and threshold decisions behind a derived boolean that recomposes only on
    // the flip (never per collapse-animation tick).
    val scrollCollapsedState = scrollState.scrollCollapsedState
    val containerColorState = scrollState.containerColorState
    val iconsOnBackdrop by remember(scrollCollapsedState) {
        derivedStateOf { scrollCollapsedState.value < 0.5f }
    }
    val isTv = LocalTvMode.current
    var optionsMenu by remember { mutableStateOf<DetailOptionsMenu?>(null) }
    androidx.compose.runtime.LaunchedEffect(optionsMenu) {
        onOptionsMenuOpenChange(optionsMenu != null)
    }

    // The container colour fades to transparent over the bottom
    // [detailTopBarFadeHeight] instead of ending in a hard rect edge at the
    // bar's bottom: a solid rect read as an abrupt line across the backdrop
    // as soon as the scroll fraction lifted it off transparent. The extra
    // height is bottom padding on the bar's box (no input/focus surface), so
    // the brush stays solid through the whole bar — title and icons never
    // ghost against scrolling content — and only its tail below the bar
    // fades. drawWithCache rebuilds the brush only when the container colour
    // actually changes, mirroring DetailBackdrop's scrim.
    val topBarFadeHeight = detailTopBarFadeHeight
    Box(
        modifier = modifier
            .fillMaxWidth()
            .drawWithCache {
                val containerColor = containerColorState.value
                val fadePx = topBarFadeHeight.toPx()
                val solidEndFraction = if (size.height > fadePx) {
                    (size.height - fadePx) / size.height
                } else {
                    0f
                }
                val containerBrush = Brush.verticalGradient(
                    0f to containerColor,
                    solidEndFraction to containerColor,
                    1f to Color.Transparent,
                    startY = 0f,
                    endY = size.height,
                )
                onDrawBehind {
                    drawRect(containerBrush)
                }
            }
            .padding(bottom = topBarFadeHeight),
    ) {
        MediumTopAppBar(
            title = {
                Text(
                    text = itemName,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurface,
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
                    // The fade-in rides a graphicsLayer read so the collapse
                    // animation redraws the layer without recomposing the title.
                    modifier = Modifier.graphicsLayer { alpha = scrollCollapsedState.value },
                )
            },
            navigationIcon = {
                // CircleBgBackButton takes a plain Float, so the collapse
                // progress is read inside a dedicated scope: collapse-animation
                // ticks recompose only the button, not the bar.
                CollapsingCircleBgBackButton(
                    scrollCollapsedState = scrollCollapsedState,
                    onClick = onBack,
                )
            },
            actions = {
                val editIconColor = if (iconsOnBackdrop) Color.White else MaterialTheme.colorScheme.onSurface
                // The ambient theme-music mute chip — visible only while a
                // theme plays; tapping mutes immediately AND writes the
                // per-series memory (the VM command does both).
                if (themeMusicVisible) {
                    IconButton(
                        onClick = { onToggleThemeMusicMuted(!themeMusicMuted) },
                        modifier = Modifier
                            .focusIndicator(CircleShape)
                            .focusProperties { down = contentFocusRequester }
                            .padding(8.dp)
                            .clip(CircleShape)
                            .background(
                                color = if (iconsOnBackdrop) ArtworkIconScrim else Color.Transparent,
                            ),
                    ) {
                        Icon(
                            if (themeMusicMuted) Tabler.Outline.VolumeOff else Tabler.Outline.Volume2,
                            contentDescription = stringResource(
                                if (themeMusicMuted) {
                                    Res.string.detail_cd_theme_music_unmute
                                } else {
                                    Res.string.detail_cd_theme_music_mute
                                },
                            ),
                            tint = editIconColor,
                        )
                    }
                }
                Box {
                    IconButton(
                        onClick = { optionsMenu = detailOptionsMenuForTv(isTv) },
                        modifier = Modifier
                            .focusIndicator(CircleShape)
                            .focusProperties { down = contentFocusRequester }
                            .padding(8.dp)
                            .clip(CircleShape)
                            .background(
                                color = if (iconsOnBackdrop) ArtworkIconScrim else Color.Transparent,
                            ),
                    ) {
                        Icon(
                            Tabler.Outline.DotsVertical,
                            contentDescription = stringResource(Res.string.detail_cd_options),
                            tint = editIconColor,
                        )
                    }
                    if (!isTv) {
                        // Bounded panel (V-23): the flat 15+-item list
                        // previously grew to ~90% of screen height and
                        // ~62% width over the hero. The cap keeps the panel
                        // a menu. The body is a plain scroll Column with its
                        // OWN scroll state (not the menu's silent internal
                        // scroller) so the vertical fading edges can show
                        // while more items remain below/above — the plain
                        // DropdownMenu column gave no cue that the list
                        // continued past the cap. A lazy list cannot live
                        // here: DropdownMenu intrinsically measures its
                        // content to size the panel, and lazy layouts throw
                        // on intrinsic measurement (device-verified crash).
                        val menuScrollState = rememberScrollState()
                        // DropdownMenuItem rows are 48dp; a section header is
                        // labelMedium text + 12/4dp padding ≈ 32dp. The
                        // estimate only sizes the panel (capped at 600dp,
                        // the player overflow's cap); a few dp of
                        // mis-estimate just shifts the fade, never clips
                        // interactability (the list scrolls).
                        val estimatedMenuHeight = mediaOptions.fold(0.dp) { acc, option ->
                            acc + 48.dp + if (option.sectionHeader != null) 32.dp else 0.dp
                        }
                        DropdownMenu(
                            expanded = optionsMenu == DetailOptionsMenu.Dropdown,
                            onDismissRequest = { optionsMenu = null },
                            modifier = Modifier.widthIn(max = 320.dp),
                        ) {
                            Column(
                                // Fading OUTSIDE the scroll modifier: inside it, the
                                // layer measures the full content height and the
                                // bottom fade lands past the viewport (device pass).
                                // 44dp ≈ a full row: at the default 24dp the fade only
                                // covered row padding and read as no cue at all.
                                modifier = Modifier
                                    .height(minOf(estimatedMenuHeight, 600.dp))
                                    .verticalFadingEdges(menuScrollState, length = 44.dp)
                                    .verticalScroll(menuScrollState),
                            ) {
                                mediaOptions.forEach { option ->
                                    option.sectionHeader?.let { header ->
                                        Text(
                                            text = header,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.padding(
                                                start = 16.dp,
                                                end = 16.dp,
                                                top = 12.dp,
                                                bottom = 4.dp,
                                            ),
                                        )
                                    }
                                    DropdownMenuItem(
                                        text = { Text(option.label) },
                                        // Clear the slot BEFORE the option command fires.
                                        onClick = { optionsMenu = null; option.onClick() },
                                        enabled = option.enabled,
                                        leadingIcon = {
                                            MediaOptionIcon(option)
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            },
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = Color.Transparent,
                scrolledContainerColor = Color.Transparent,
            ),
            modifier = Modifier.statusBarsPadding(),
            scrollBehavior = scrollBehavior,
        )
    }

    if (optionsMenu == DetailOptionsMenu.TvSheet) {
        TvSafeSheet(
            onDismissRequest = { optionsMenu = null },
            title = stringResource(Res.string.detail_cd_options),
            scrollable = true,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalWrapAround()
                    .padding(bottom = 8.dp),
            ) {
                mediaOptions.forEach { option ->
                    option.sectionHeader?.let { header ->
                        Text(
                            text = header,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(
                                start = 16.dp,
                                end = 16.dp,
                                top = 12.dp,
                                bottom = 4.dp,
                            ),
                        )
                    }
                    TvOptionItem(
                        icon = option.icon,
                        label = option.label,
                        enabled = option.enabled,
                        badge = option.badge,
                        accentIcon = option.accentIcon,
                        onClick = {
                            optionsMenu = null
                            option.onClick()
                        },
                    )
                }
            }
        }
    }
}

/**
 * Reads the collapse progress in its own scope so the collapse animation's
 * ticks recompose only the back button ([CircleBgBackButton] takes a plain
 * Float), not the whole top bar. Values are unchanged.
 */
@Composable
private fun CollapsingCircleBgBackButton(
    scrollCollapsedState: State<Float>,
    onClick: () -> Unit,
) {
    CircleBgBackButton(onClick = onClick, scrollCollapsed = scrollCollapsedState.value)
}

@Composable
private fun TvOptionItem(
    icon: ImageVector,
    label: String,
    enabled: Boolean = true,
    badge: String? = null,
    accentIcon: Boolean = false,
    onClick: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = ShapeCache.smooth12,
        color = if (isFocused) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
        contentColor = if (isFocused) MaterialTheme.colorScheme.onPrimaryContainer
        else if (!enabled) disabledContentColor()
        else MaterialTheme.colorScheme.onSurface,
        interactionSource = interactionSource,
        modifier = Modifier.focusIndicator().fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            MediaOptionGlyph(icon = icon, badge = badge, accentIcon = accentIcon)
            Text(
                text = label,
                style = MaterialTheme.typography.bodyLarge,
            )
        }
    }
}

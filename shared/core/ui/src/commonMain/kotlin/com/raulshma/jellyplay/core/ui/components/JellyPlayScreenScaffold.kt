package com.raulshma.jellyplay.core.ui.components

import com.raulshma.jellyplay.core.designsystem.theme.AnimationTokens
import com.raulshma.jellyplay.core.ui.generated.resources.Res
import com.raulshma.jellyplay.core.ui.generated.resources.core_ui_back

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MediumTopAppBar
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import org.jetbrains.compose.resources.stringResource
import com.raulshma.jellyplay.core.designsystem.theme.backgroundBrush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.raulshma.jellyplay.core.designsystem.theme.ShapeCache
import com.raulshma.jellyplay.core.ui.adaptive.LocalJellyPlayUi
import com.raulshma.jellyplay.core.ui.tv.LocalTvMode
import com.raulshma.jellyplay.core.ui.tv.rememberTvFocusState
import com.raulshma.jellyplay.core.ui.tv.tryRequestFocus
import com.raulshma.jellyplay.core.ui.tv.tvFocusIndicator
import com.composables.icons.tabler.Tabler
import com.composables.icons.tabler.outline.*

@Composable
fun rememberScreenBackgroundColorState(
    artworkColor: Color? = null,
    isLightTheme: Boolean = com.raulshma.jellyplay.core.designsystem.theme.LocalIsLightTheme.current,
): State<Color> {
    val appearance = com.raulshma.jellyplay.core.designsystem.theme.LocalThemeAppearance.current
    // Gradient variants (Synthwave, Aurora) paint their own full-bleed background,
    // so the remembered screen background must stay transparent over them.
    return if (appearance.backgroundBrush() != null) {
        remember(appearance) { mutableStateOf(Color.Transparent) }
    } else {
        val baseColor = artworkColor
            ?: MaterialTheme.colorScheme.background
        val targetBackgroundColor = if (isLightTheme) {
            MaterialTheme.colorScheme.background
        } else {
            lerp(baseColor, Color.Black, 0.65f)
        }
        animateColorAsState(
            targetValue = targetBackgroundColor,
            animationSpec = MaterialTheme.motionScheme.slowEffectsSpec(),
            label = "screenBackgroundColor",
        )
    }
}

/**
 * House styles for [JellyPlayScreenScaffold]'s header. The value decides both where the
 * title sits and how the bar tracks scroll:
 *
 * @property Standard   Compact pinned header. The title renders inline, right of the back
 *                      button, on a single line; it ellipsizes when long and never pushes
 *                      [JellyPlayScreenScaffold]'s `actions` out of the bar. This is the
 *                      default and the house style for list/detail screens.
 * @property Collapsing [MediumTopAppBar]: the title starts as a
 *                      large heading below the back/actions row and collapses into the row
 *                      as content scrolls. Use only when the screen intentionally leads
 *                      with a hero-style large title.
 * @property None       No header at all; the screen owns its own top bar or has none.
 */
enum class TopBarStyle {
    Standard,
    Collapsing,
    None,
}

/**
 * Standard screen scaffold: shared header (title + optional back button + `actions`) over
 * scrollable content on the themed background.
 *
 * Title placement is governed by [TopBarStyle]; see its KDoc before picking a non-default
 * style. `actions` are always laid out at the end of the header row and keep their full
 * width regardless of title length.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun JellyPlayScreenScaffold(
    title: String,
    onBack: (() -> Unit)? = null,
    backgroundColor: Color = MaterialTheme.colorScheme.background,
    topBarStyle: TopBarStyle = TopBarStyle.Standard,
    actions: @Composable () -> Unit = {},
    content: @Composable (PaddingValues) -> Unit,
) {
    JellyPlayScreenScaffold(
        title = title,
        onBack = onBack,
        backgroundColorState = rememberUpdatedState(backgroundColor),
        topBarStyle = topBarStyle,
        actions = actions,
        content = content,
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun JellyPlayScreenScaffold(
    title: String,
    onBack: (() -> Unit)? = null,
    backgroundColorState: State<Color>,
    topBarStyle: TopBarStyle = TopBarStyle.Standard,
    actions: @Composable () -> Unit = {},
    content: @Composable (PaddingValues) -> Unit,
) {
    val navBarColor = LocalNavigationBarColor.current
    LaunchedEffect(backgroundColorState) {
        snapshotFlow { backgroundColorState.value }.collect { navBarColor.value = it }
    }

    val scrollBehavior = when (topBarStyle) {
        TopBarStyle.Collapsing -> TopAppBarDefaults.exitUntilCollapsedScrollBehavior(rememberTopAppBarState())
        TopBarStyle.Standard -> TopAppBarDefaults.pinnedScrollBehavior(rememberTopAppBarState())
        TopBarStyle.None -> null
    }

    val isTv = LocalJellyPlayUi.current.isTv

    val variantBrush = com.raulshma.jellyplay.core.designsystem.theme.LocalThemeAppearance.current.backgroundBrush()
    val backgroundModifier = if (variantBrush != null) {
        Modifier.background(variantBrush)
    } else {
        Modifier.drawBehind { drawRect(backgroundColorState.value) }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .then(backgroundModifier)
            .then(
                if (scrollBehavior != null) Modifier.nestedScroll(scrollBehavior.nestedScrollConnection)
                else Modifier
            ),
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            if (topBarStyle != TopBarStyle.None) {
                val topAppBarColors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color.Transparent,
                    scrolledContainerColor = Color.Transparent,
                )

                if (topBarStyle == TopBarStyle.Collapsing) {
                    MediumTopAppBar(
                        title = {
                            ScreenTitle(text = title, isCollapsing = true)
                        },
                        navigationIcon = {
                            if (onBack != null) {
                                CircleBgBackButton(onClick = onBack, iconColor = MaterialTheme.colorScheme.onSurface)
                            }
                        },
                        actions = { actions() },
                        colors = topAppBarColors,
                        scrollBehavior = scrollBehavior,
                    )
                } else {
                    TopAppBar(
                        title = {
                            ScreenTitle(text = title, isCollapsing = false)
                        },
                        navigationIcon = {
                            if (onBack != null) {
                                CircleBgBackButton(onClick = onBack, iconColor = MaterialTheme.colorScheme.onSurface)
                            }
                        },
                        actions = { actions() },
                        colors = topAppBarColors,
                        scrollBehavior = scrollBehavior,
                    )
                }
            }

            content(WindowInsets.navigationBars.asPaddingValues())
        }
    }
}

@Composable
private fun ScreenTitle(text: String, isCollapsing: Boolean = false) {
    val appearance = com.raulshma.jellyplay.core.designsystem.theme.LocalThemeAppearance.current
    Text(
        text = text,
        style = (if (isCollapsing) MaterialTheme.typography.headlineLarge else MaterialTheme.typography.titleLarge).copy(
            fontWeight = appearance.typography.screenTitleWeight,
        ),
        color = MaterialTheme.colorScheme.onSurface,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

/**
 * The translucent circle behind white icon chrome that floats over arbitrary
 * artwork (hero back buttons, overflow menus, pager arrows). Deliberately a
 * constant DARK color in every theme: a `surface`-based scrim turns white in
 * light themes and erases the icon exactly when there is no artwork behind it
 * (gh-228). Paired with white icon tints; theme-owned `onSurface` chrome
 * (solid-background screens) must not use it.
 *
 * Alpha 0.5, not the shipped 0.3: at 0.3 a white glyph over bright artwork
 * (pale skin tones, sky) measured under the 3:1 non-text contrast floor —
 * the detail overflow dots all but vanished on light backdrops.
 */
val ArtworkIconScrim: Color = Color.Black.copy(alpha = 0.5f)

@Composable
fun CircleBgBackButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    scrollCollapsed: Float = 0f,
    iconColor: Color? = null,
) {
    val isTv = LocalJellyPlayUi.current.isTv

    if (isTv) return

    val resolvedIconColor = iconColor
        ?: lerp(Color.White, MaterialTheme.colorScheme.onSurface, scrollCollapsed)
    // The scrim only helps a white icon over arbitrary artwork. When a caller passes
    // an explicit iconColor (e.g. a solid-background screen) they own contrast, so drop the scrim.
    val bgColor = when {
        iconColor != null -> Color.Transparent
        scrollCollapsed < 0.5f -> ArtworkIconScrim
        else -> Color.Transparent
    }

    IconButton(
        onClick = onClick,
        modifier = modifier
            .padding(8.dp)
            .clip(CircleShape)
            .background(bgColor),
    ) {
        Icon(
            Tabler.Outline.ArrowLeft,
            contentDescription = stringResource(Res.string.core_ui_back),
            tint = resolvedIconColor,
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ScreenLoadingState(
    message: String? = null,
    modifier: Modifier = Modifier,
) {
    val isTv = com.raulshma.jellyplay.core.ui.tv.LocalTvMode.current
    val focusRequester = remember { FocusRequester() }
    // On TV the spinner must hold focus while real data is unavailable, otherwise focus is orphaned
    // (nothing else on the screen is focusable until the list/grid composes).
    if (isTv) {
        LaunchedEffect(Unit) { focusRequester.tryRequestFocus("screen_loading") }
    }
    Box(
        modifier = modifier
            .fillMaxSize()
            .then(if (isTv) Modifier.focusRequester(focusRequester).focusable() else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(16.dp),
        ) {
            JellyPlayLoadingIndicator(
                color = MaterialTheme.colorScheme.primary,
            )
            if (message != null) {
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ScreenEmptyState(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    description: String? = null,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    /** When true, disables the action button and swaps its label for a small
     *  spinner. Use while the action is in flight so the tap isn't silent. */
    actionLoading: Boolean = false,
    /** Quieter second action under the primary button (rendered only when both
     *  the label and the handler are non-null) — e.g. restore-from-backup
     *  beside add-server on the empty server list. */
    secondaryActionLabel: String? = null,
    onSecondaryAction: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val isTv = LocalTvMode.current
    val focusRequester = remember { FocusRequester() }
    val hasAction = actionLabel != null && onAction != null
    // On TV the empty state must hold focus, otherwise focus is orphaned and falls to the
    // always-composed navigation drawer rail, which snaps open when it gains focus.
    if (isTv) {
        LaunchedEffect(Unit) { focusRequester.tryRequestFocus("screen_empty") }
    }
    Box(
        modifier = modifier
            .fillMaxSize()
            // With an action button the button is the focus target; without one the Box itself
            // becomes a focus sink so the screen always owns focus on TV.
            .then(if (isTv && !hasAction) Modifier.focusRequester(focusRequester).focusable() else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                icon,
                contentDescription = null,
                modifier = Modifier.size(64.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            if (description != null) {
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (actionLabel != null && onAction != null) {
                Spacer(Modifier.height(8.dp))
                val actionFocusState = rememberTvFocusState(focusedScale = AnimationTokens.TvFocusScaleButton)
                androidx.compose.material3.OutlinedButton(
                    onClick = onAction,
                    enabled = !actionLoading,
                    modifier = Modifier
                        .then(if (isTv) Modifier.focusRequester(focusRequester) else Modifier)
                        .then(actionFocusState.focusModifier)
                        .tvFocusIndicator(actionFocusState, ShapeCache.smooth12),
                ) {
                    if (actionLoading) {
                        JellyPlayCircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                        )
                    } else {
                        Text(actionLabel)
                    }
                }
            }
            if (secondaryActionLabel != null && onSecondaryAction != null) {
                val secondaryFocusState = rememberTvFocusState(focusedScale = AnimationTokens.TvFocusScaleButton)
                androidx.compose.material3.TextButton(
                    onClick = onSecondaryAction,
                    modifier = Modifier
                        .then(secondaryFocusState.focusModifier)
                        .tvFocusIndicator(secondaryFocusState, ShapeCache.smooth12),
                ) {
                    Text(secondaryActionLabel)
                }
            }
        }
    }
}

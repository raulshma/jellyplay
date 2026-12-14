package com.raulshma.jellyplay.feature.details

import com.raulshma.jellyplay.core.designsystem.theme.AnimationTokens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Spacer
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.raulshma.jellyplay.core.designsystem.theme.LocalReducedMotion
import com.raulshma.jellyplay.core.designsystem.theme.LocalThemeAppearance
import com.raulshma.jellyplay.core.designsystem.theme.MotionLevel
import com.raulshma.jellyplay.core.designsystem.theme.ShapeCache
import com.raulshma.jellyplay.core.designsystem.theme.sharedElementBoundsSpec
import com.raulshma.jellyplay.core.model.MediaItem
import com.raulshma.jellyplay.core.model.MediaType
import com.raulshma.jellyplay.core.ui.adaptive.LocalAdaptiveInfo
import com.raulshma.jellyplay.core.ui.adaptive.contentPadding
import com.raulshma.jellyplay.core.ui.components.ErrorScreen
import com.raulshma.jellyplay.core.ui.components.LocalAnimatedVisibilityScope
import com.raulshma.jellyplay.core.ui.components.LocalSharedTransitionScope
import com.raulshma.jellyplay.core.ui.components.SharedArtworkHandoff
import com.raulshma.jellyplay.core.ui.components.rememberCardPosterShape
import com.raulshma.jellyplay.core.ui.image.MediaImage
import com.raulshma.jellyplay.core.ui.image.rememberMediaImageMemoryCacheKey
import com.raulshma.jellyplay.core.ui.tv.rememberTvFocusState
import com.raulshma.jellyplay.core.ui.tv.tvFocusIndicator
import androidx.compose.ui.ExperimentalComposeUiApi

/**
 * Landscape (two-column) layout: poster + action buttons in the left rail, body
 * in the right. Extracted verbatim from the former `DetailContent` branch;
 * behaviour is identical. [DetailContentBody] is invoked once with
 * `showActionButtons = false` because actions live in the left rail.
 *
 * [promotedActions] is the promoted rail slice of the ⋮ options list — the fixed
 * promoted set resolved by the caller (which owns the display-preference gate
 * and the matching ⋮-menu suppression); empty = nothing renders under the
 * action buttons.
 */
@Composable
internal fun DetailBodyLandscape(
    state: DetailContentState,
    callbacks: DetailContentCallbacks,
    scrollState: DetailScrollState,
    contentVisible: Boolean,
    contentFocusRequester: FocusRequester,
    isAudio: Boolean,
    isAlbum: Boolean,
    isExpanded: Boolean,
    item: MediaItem?,
    promotedActions: List<MediaOption> = emptyList(),
) {
    val adaptiveInfo = LocalAdaptiveInfo.current
    val isTv = com.raulshma.jellyplay.core.ui.tv.LocalTvMode.current
    val detail = state.core.detail
    // Card→detail morph (decision 6), landscape twin of the portrait hero
    // poster: when shared elements are live the rail poster renders ungated
    // from the first frame (its entrance IS the morph) — gated on
    // `contentVisible` it composed after the nav transition ended and the
    // morph window was missed (device pass 2026-12-14 finding 1). Corner
    // shape resolves through the card scaffold's own resolver so the morph
    // landing does not snap the radius.
    val sharedEnabled = LocalSharedTransitionScope.current != null &&
        LocalAnimatedVisibilityScope.current != null
    val handoff = remember(state.itemId) { SharedArtworkHandoff.peek(state.itemId) }
    val landscapePosterShape = rememberCardPosterShape()

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = adaptiveInfo.contentPadding(isTv)),
        horizontalArrangement = Arrangement.spacedBy(32.dp),
        verticalAlignment = Alignment.Top,
    ) {
        // Left column: poster + action buttons
        AnimatedVisibility(
            visible = contentVisible || sharedEnabled,
            enter = EnterTransition.None,
            exit = ExitTransition.None,
        ) {
            @Composable
            fun RailContent(posterFadesIn: Boolean) {
                Column(
                    modifier = Modifier.width(220.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    // Prefer the on-disk poster (DetailAssets.posterPath) for a
                    // LOCAL origin before the server fallback; the loaded item's
                    // id IS state.itemId, so the resolver tags the URL with the
                    // item's own Primary tag. Pre-load, the tap handoff URL
                    // (the tile's exact request string) or the untagged
                    // id-level URL stands in so the morph paints a real bitmap
                    // from the first frame.
                    val posterImageUrl = state.core.assets.posterPath
                        ?: item?.let { callbacks.artwork.urls.poster(it) }
                        ?: handoff?.url
                        ?: callbacks.artwork.urls.posterFor(item, state.itemId)
                    val poster: @Composable () -> Unit = {
                        DetailPoster(
                            itemId = state.itemId,
                            primaryBlurHash = item?.blurHashes?.primary,
                            getImageUrl = { posterImageUrl },
                            posterWidth = 220.dp,
                            posterHeight = 330.dp,
                            contentAlphaState = scrollState.contentAlphaState,
                            sharedElementKey = "poster_${state.itemId}",
                            smoothShape = landscapePosterShape,
                            decodeWidth = 660,
                            decodeHeight = 990,
                            handoffDecodeSize = handoff?.decodeSize,
                        )
                    }
                    if (posterFadesIn) {
                        FadingItem(content = poster)
                    } else {
                        poster()
                    }
                    if (detail != null && item != null) {
                        DetailActionButtons(
                            state = state,
                            callbacks = callbacks,
                            vertical = true,
                            contentFocusRequester = contentFocusRequester,
                        )
                        // Promoted rail: the fixed option subset lifted out of
                        // the ⋮ menu (which suppresses exactly these while the rail
                        // shows them). Sits under the action buttons so the TV
                        // focus order reads poster → play → rail actions → body.
                        DetailPromotedActions(options = promotedActions)
                    }
                }
            }
            RailContent(posterFadesIn = !sharedEnabled)
        }

        if (detail != null && item != null) {
            AnimatedVisibility(
                visible = contentVisible,
                enter = EnterTransition.None,
                exit = ExitTransition.None,
                modifier = Modifier.weight(1f),
            ) {
                DetailContentBody(
                    state = state,
                    callbacks = callbacks,
                    contentFocusRequester = contentFocusRequester,
                    showActionButtons = false,
                )
            }
        } else {
            val err = state.core.loadState as? DetailUiLoadState.Error
            if (err != null) {
                ErrorScreen(
                    message = err.message,
                    onRetry = if (err.accessDenied) null else callbacks.screen.onRetry,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

/**
 * The shared-transition-aware poster used by the landscape left rail. Kept here
 * (not inlined) so the `ExperimentalSharedTransitionApi` opt-in is scoped to
 * one call site.
 */
@OptIn(androidx.compose.animation.ExperimentalSharedTransitionApi::class, ExperimentalComposeUiApi::class)
@Composable
private fun DetailPoster(
    itemId: String,
    primaryBlurHash: String?,
    getImageUrl: (String) -> String,
    posterWidth: androidx.compose.ui.unit.Dp,
    posterHeight: androidx.compose.ui.unit.Dp,
    /** Snapshot-read content fade; read inside the graphicsLayer below. */
    contentAlphaState: State<Float>,
    sharedElementKey: String,
    smoothShape: androidx.compose.ui.graphics.Shape,
    decodeWidth: Int,
    decodeHeight: Int,
    /** The tapped tile's decode bounds (tap handoff), for the placeholder key. */
    handoffDecodeSize: coil3.size.Size? = null,
) {
    val sharedTransitionScope = LocalSharedTransitionScope.current
    val animatedVisibilityScope = LocalAnimatedVisibilityScope.current
    val sharedEnabled = sharedTransitionScope != null && animatedVisibilityScope != null
    // Bounds token (ADR-0025 decision 6): mirror of the card-side wiring —
    // the morph rides the dial's bounds spec and snaps under suppression.
    val boundsLevel = if (LocalReducedMotion.current) {
        MotionLevel.INSTANT
    } else {
        LocalThemeAppearance.current.motion.level
    }
    val sharedPosterModifier =
        if (sharedEnabled) {
            with(sharedTransitionScope) {
                Modifier.sharedElement(
                    rememberSharedContentState(key = sharedElementKey),
                    animatedVisibilityScope = animatedVisibilityScope,
                    boundsTransform = { _, _ -> sharedElementBoundsSpec(boundsLevel) },
                )
            }
        } else Modifier
    // The list→detail handoff (the portrait header poster's rationale): the
    // grid tile decoded this same poster URL at 360×540, so its memory-cache
    // key becomes the placeholder while this larger rail decode runs.
    MediaImage(
        url = getImageUrl(itemId),
        contentDescription = null,
        blurHash = primaryBlurHash,
        placeholderMemoryCacheKey = rememberMediaImageMemoryCacheKey(
            url = getImageUrl(itemId),
            size = handoffDecodeSize ?: coil3.size.Size(360, 540),
        ),
        // posterWidth × 3× decode width; 2/3 aspect → proportional height.
        // Avoids under-sized decode (blur on TV) and over-sized decode (memory
        // waste on phone) from the default size.
        size = coil3.size.Size(decodeWidth, decodeHeight),
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(2f / 3f)
            .clip(smoothShape)
            // Ungated while shared elements are live (see DetailBodyLandscape):
            // the morph is the entrance, so the load-gated content alpha must
            // not fade the poster in over it.
            .graphicsLayer { alpha = if (sharedEnabled) 1f else contentAlphaState.value }
            .then(sharedPosterModifier),
        contentScale = ContentScale.Crop,
    )
}

/**
 * The landscape/TV detail rail's promoted actions: the fixed subset of
 * the ⋮ options list ([PromotedMediaOptionIds]) rendered under
 * [DetailActionButtons] — paired two-per-row as equal-weight stacked tiles
 * (the watched/favorite pair's shape), a lone trailing action as a
 * full-width icon+label row — so the top actions escape the overflow sheet
 * where TV D-pad cost is highest. Availability logic is unchanged — an option
 * the menu disabled (e.g. an in-flight download row) stays disabled here.
 * Renders nothing when the caller resolved no promoted options (gate off /
 * none available).
 */
@Composable
internal fun DetailPromotedActions(
    options: List<MediaOption>,
    modifier: Modifier = Modifier,
) {
    if (options.isEmpty()) return
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // Two promoted actions share a row (the watched/favorite tile pair in
        // the action row above): Download + Start watch party read as one
        // equal-weight pair instead of two full-width stacked rows. A lone
        // trailing action keeps the full-width row tile.
        options.chunked(2).forEach { pair ->
            if (pair.size == 1) {
                DetailPromotedAction(option = pair.single())
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    pair.forEach { option ->
                        DetailPromotedAction(
                            option = option,
                            stacked = true,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    }
}

/**
 * One promoted rail action at the rail's button chrome: the full-width
 * icon+label row tile, or — in a paired row ([stacked]) — an equal-weight
 * tile with the glyph above its label so "Start watch party" fits a
 * half-rail tile whole instead of ellipsizing.
 */
@Composable
private fun DetailPromotedAction(
    option: MediaOption,
    stacked: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val focusState = rememberTvFocusState(focusedScale = AnimationTokens.TvFocusScaleButton)
    // A disabled option stays visible-but-inert (the TV sheet's
    // disabled-item treatment): no focus chrome, no click.
    val tileModifier = modifier
        .clip(ShapeCache.smooth12)
        .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.15f))
        .then(if (option.enabled) focusState.focusModifier else Modifier)
        .then(
            if (option.enabled) Modifier.tvFocusIndicator(focusState, ShapeCache.smooth12)
            else Modifier
        )
        .clickable(
            interactionSource = remember { MutableInteractionSource() },
            indication = null,
            enabled = option.enabled,
            onClick = option.onClick,
        )
        .graphicsLayer { alpha = if (option.enabled) 1f else 0.38f }
    if (stacked) {
        Column(
            modifier = tileModifier
                // 78dp: icon (20) + gap (4) + two label lines (~36) + vertical
                // padding (16) — at 64dp the second line clipped and
                // "Start watch party" ellipsized to one line (device pass).
                .height(78.dp)
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            MediaOptionGlyph(
                icon = option.icon,
                badge = option.badge,
                accentIcon = option.accentIcon,
                iconSizeDp = 20.dp,
            )
            Text(
                text = option.label,
                style = MaterialTheme.typography.labelLarge,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
    } else {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = tileModifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            MediaOptionGlyph(
                icon = option.icon,
                badge = option.badge,
                accentIcon = option.accentIcon,
                iconSizeDp = 20.dp,
            )
            Text(
                text = option.label,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

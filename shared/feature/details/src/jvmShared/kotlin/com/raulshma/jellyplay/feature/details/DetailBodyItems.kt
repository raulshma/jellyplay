package com.raulshma.jellyplay.feature.details

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.raulshma.jellyplay.core.model.MediaDetail
import com.raulshma.jellyplay.core.model.MediaItem
import com.raulshma.jellyplay.core.model.MediaType
import com.raulshma.jellyplay.core.ui.adaptive.LocalAdaptiveInfo
import com.raulshma.jellyplay.core.ui.adaptive.contentPadding
import com.raulshma.jellyplay.core.ui.components.ErrorScreen
import com.raulshma.jellyplay.core.ui.image.MediaImage
import com.raulshma.jellyplay.core.ui.image.rememberMediaImageMemoryCacheKey
import com.raulshma.jellyplay.core.designsystem.theme.LocalThemeAppearance
import com.raulshma.jellyplay.core.ui.components.LocalAnimatedVisibilityScope
import com.raulshma.jellyplay.core.ui.components.LocalSharedTransitionScope
import com.raulshma.jellyplay.core.ui.components.SharedArtworkHandoff
import com.raulshma.jellyplay.core.ui.components.rememberCardPosterShape
import com.raulshma.jellyplay.core.ui.components.rememberSharedElementModifier

/**
 * The portrait detail body's VIRTUALIZED composition: instead of one
 * non-virtualized LazyColumn item holding the whole section column, each
 * logical section is its own list item (stable [LazyListScope.item] key +
 * contentType), and the compact episode list is individual items in the same
 * list (see [detailSeasonBandItems]). Only the viewport's items compose on
 * open, and a section further down composes when scrolled to rather than
 * eagerly on entry.
 *
 * The layout result is kept identical to the former single-item column:
 *  - the hero slot (poster + title block + action row) paints the same
 *    backdrop-fade gradient at its top;
 *  - every slot paints the same animated body background across its full
 *    bounds, spacing included, so theme-brush variants — where the screen root
 *    paints a brush rather than the flat colour — show through nowhere (the
 *    former body painted one continuous rect);
 *  - the former `spacedBy(24.dp)` section rhythm becomes a per-slot bottom pad
 *    (24; the body's 48 dp tail on the last slot), and an admitted slot whose
 *    content renders empty still occupies its pad — the former empty slot's
 *    gap.
 */

/** Bottom pad between section slots — the former body column's spacedBy gap. */
internal val DETAIL_SECTION_SPACING: Dp = 24.dp

/** Bottom pad of the body's last slot — the former body column's bottom padding. */
internal val DETAIL_BODY_TAIL_SPACING: Dp = 48.dp

/**
 * Tier-2 compact hero-zone gap: the three gaps around the action row
 * (identity → Play, Play → stream pills, stream pills → synopsis) sit at
 * this tighter, even rhythm on phones instead of the full section token
 * — the identity block's own gaps run 6–12dp, so a 24/28dp section pad
 * read as uneven dead bands stacked through the hero (device pass).
 * Tier-2 only; the shipped layouts keep [sectionSpacing] untouched.
 */
internal val DETAIL_TIER2_HERO_GAP: Dp = 16.dp

/**
 * The portrait body's items: the hero band (poster + the pinned header/action
 * sections), then every remaining admitted section in the registry's emission
 * order, with the seasons slot expanded into its band's items. [state] is the
 * body's merged view (base content + the late-enrichment leaves) so the
 * section modules read the same fields they always did.
 */
internal fun LazyListScope.detailBodyPortraitItems(
    state: DetailContentState,
    callbacks: DetailContentCallbacks,
    scrollState: DetailScrollState,
    contentVisible: Boolean,
    contentFocusRequester: FocusRequester?,
    isExpanded: Boolean,
    isTv: Boolean,
    item: MediaItem?,
    detail: MediaDetail?,
    bodyContentPad: Dp,
    /** The body's admitted sections in emission order (empty while nothing is loaded). */
    admittedSections: List<DetailSectionKind>,
    /** The hoisted seasons band (null while nothing is loaded / the tree has no seasons). */
    seasonsBand: SeasonsBandModel?,
    /**
     * The section rhythm, folded by the composable caller (this lazy scope
     * cannot read composition locals): [DETAIL_SECTION_SPACING] normally,
     * the design's section token (28dp) under Expressive.
     */
    sectionSpacing: Dp = DETAIL_SECTION_SPACING,
    disablePosterSharedElement: Boolean = false,
) {
    // The hero band owns the body's first slots: the pinned chrome kinds
    // (HEADER, then ACTION_ROW — their canonical pinned order) are what sat
    // directly under the poster overlap, inside the fade band.
    val heroKinds = admittedSections.takeWhile {
        it == DetailSectionKind.HEADER || it == DetailSectionKind.ACTION_ROW
    }
    val remainingBase = admittedSections.drop(heroKinds.size)
    // Tier-2 compact default (compact non-TV portrait with NO stored custom
    // order): the stream pills directly under the Play row, ahead of the
    // synopsis. A stored permutation — already folded into admittedSections —
    // always wins verbatim.
    val tier2Compact = !isExpanded && !isTv
    val remainingSections = if (tier2Compact && state.preferences.sectionOrder.isEmpty()) {
        mediaInfoBeforeOverview(remainingBase)
    } else {
        remainingBase
    }
    val lastSection = remainingSections.lastOrNull()

    item(key = "detail_hero", contentType = "detail_hero") {
        DetailBodyHeroSlot(
            scrollState = scrollState,
            // Tier-2: the gap under the Play row is the tight hero gap, not
            // the full section token (see DETAIL_TIER2_HERO_GAP).
            bottomSpacing = if (remainingSections.isEmpty()) {
                DETAIL_BODY_TAIL_SPACING
            } else if (tier2Compact) {
                DETAIL_TIER2_HERO_GAP
            } else {
                sectionSpacing
            },
        ) {
            DetailPortraitHeroContent(
                state = state,
                callbacks = callbacks,
                scrollState = scrollState,
                contentVisible = contentVisible,
                contentFocusRequester = contentFocusRequester,
                isExpanded = isExpanded,
                isTv = isTv,
                item = item,
                detail = detail,
                bodyContentPad = bodyContentPad,
                heroKinds = heroKinds,
                disablePosterSharedElement = disablePosterSharedElement,
            )
        }
    }

    if (detail == null || item == null) return

    remainingSections.forEach { kind ->
        if (kind == DetailSectionKind.SEASONS) {
            detailSeasonBandItems(
                band = seasonsBand,
                scrollState = scrollState,
                sectionTailSpacing = if (kind == lastSection) DETAIL_BODY_TAIL_SPACING else sectionSpacing,
            )
        } else {
            item(
                key = "detail_section_${kind.name}",
                contentType = "detail_section_${kind.name}",
            ) {
                // Seamless late arrivals: a section admitted after the initial
                // load (a late enrichment landing) fades in while the slots
                // below it spring to their new positions instead of jumping
                // a full section height in one frame.
                val placementSpec = com.raulshma.jellyplay.core.ui.animation.lazyItemPlacementSpec()
                val fadeSpec = androidx.compose.material3.MaterialTheme.motionScheme
                    .defaultEffectsSpec<Float>()
                DetailBodySectionSlot(
                    modifier = Modifier.animateItem(
                        fadeInSpec = fadeSpec,
                        fadeOutSpec = fadeSpec,
                        placementSpec = placementSpec,
                    ),
                    scrollState = scrollState,
                    // Tier-2: the gap under the stream pills matches the
                    // hero gap above the Play row (DETAIL_TIER2_HERO_GAP).
                    bottomSpacing = when {
                        kind == lastSection -> DETAIL_BODY_TAIL_SPACING
                        tier2Compact && kind == DetailSectionKind.MEDIA_INFO -> DETAIL_TIER2_HERO_GAP
                        else -> sectionSpacing
                    },
                ) {
                    // Every kind is module-owned (DetailSectionRegistryTest's
                    // completeness pin), so the dispatch cannot miss.
                    val moduleScope = DetailSectionRenderScope(
                        state = state,
                        callbacks = callbacks,
                        detail = detail,
                        item = item,
                        isLocalOrigin = state.core.origin?.isLocal == true,
                        bodyContentPad = bodyContentPad,
                        contentFocusRequester = contentFocusRequester,
                        tier2Compact = tier2Compact,
                    )
                    requireNotNull(DetailSectionRegistry.moduleFor(kind)) {
                        "no DetailSectionModule registered for $kind"
                    }.Content(moduleScope)
                }
            }
        }
    }
}

/**
 * The hero band's content: the overlapping poster block and the pinned header
 * + action-row sections, verbatim from the former portrait body column (the
 * poster's overlap offset, the spacer, the content AnimatedVisibility, the
 * `key(section)`-anchored module dispatch).
 */
@Composable
private fun DetailPortraitHeroContent(
    state: DetailContentState,
    callbacks: DetailContentCallbacks,
    scrollState: DetailScrollState,
    contentVisible: Boolean,
    contentFocusRequester: FocusRequester?,
    isExpanded: Boolean,
    isTv: Boolean,
    item: MediaItem?,
    detail: MediaDetail?,
    bodyContentPad: Dp,
    heroKinds: List<DetailSectionKind>,
    disablePosterSharedElement: Boolean = false,
) {
    val adaptiveInfo = LocalAdaptiveInfo.current
    // Expressive section rhythm (28dp) inside the hero band, matching the
    // caller-folded sectionSpacing for the lazy slots below the hero; Minimal
    // uses T3 Code's 20dp.
    val heroSectionSpacing = LocalThemeAppearance.current.spacing.section
    // Books on compact phones: the hero backdrop already shows the cover
    // sharp edge-to-edge (BookCoverHero.SHARP), so the poster card would be
    // a duplicate. Tablet/TV/desktop keep the poster next to the blurred hero.
    val hideBookPoster = item?.mediaType == MediaType.BOOK && !isTv && !isExpanded
    // Tier-2 compact hero (compact non-TV portrait): poster BESIDE the
    // identity block instead of the shipped orphan overlap, and the hero
    // band renders identity + action row only (the header's chips moved
    // under the synopsis — see the tier-2 overview). Every other form
    // factor keeps the shipped hero verbatim below.
    val tier2Compact = !isExpanded && !isTv
    // Tier-2 poster width adapts (device pass): a fixed 104dp poster left
    // the identity column ~208dp on a 360dp phone — long titles wrapped to
    // the 3-line ellipsis beside it. The poster takes ~30% of the padded
    // width (88–104dp), shrinking only for very long titles so the
    // identity column keeps the wider share — the range stays narrow so
    // the poster's scale doesn't visibly jump between titles. Height
    // stays true 2:3.
    val tier2PosterWidth: Dp = if (tier2Compact) {
        val windowWidth = with(LocalDensity.current) {
            LocalWindowInfo.current.containerSize.width.toDp()
        }
        val availableWidth = windowWidth - bodyContentPad * 2
        if ((item?.name?.length ?: 0) > 28) {
            88.dp
        } else {
            (availableWidth * 0.30f).coerceIn(88.dp, 104.dp)
        }
    } else {
        104.dp
    }
    val tier2PosterHeight: Dp = tier2PosterWidth * 1.5f

    Column(modifier = Modifier.padding(top = 0.dp)) {
        if (tier2Compact) {
            // The identity scrim paints behind the row (and feathers 96dp
            // above it over the backdrop): tier-2 puts the title/tagline/meta
            // beside the poster, inside the hero-slot gradient's still-
            // transparent head, where bright artwork washed the text out
            // (device-verified under 2:1 on pale backdrops). The poster and
            // identity draw on top of the scrim, untouched.
            // The standalone external-ratings strip renders INSIDE the
            // identity column under its meta row (DetailHeaderIdentity's
            // own placement): the chips are icon-only and compact now, so
            // the strip fits the
            // beside-poster column (~208dp) in the free space right of the
            // poster instead of taking a full-width line under it. The
            // former measured full-width hosting (onSizeChanged + offset
            // under the row) retired with the text-label chips that
            // wrapped and orphaned their last pill inside the column.
            Box(modifier = Modifier.fillMaxWidth()) {
                Tier2IdentityScrim(scrollState = scrollState)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = bodyContentPad)
                        .offset(y = (-16).dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    if (!hideBookPoster) {
                        DetailHeroPoster(
                            state = state,
                            callbacks = callbacks,
                            item = item,
                            scrollState = scrollState,
                            contentVisible = contentVisible,
                            width = tier2PosterWidth,
                            height = tier2PosterHeight,
                            disablePosterSharedElement = disablePosterSharedElement,
                        )
                        Spacer(Modifier.width(16.dp))
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        if (detail != null && item != null) {
                            DetailHeaderIdentity(
                                state = state,
                                callbacks = callbacks,
                                detail = detail,
                                item = item,
                                tier2Compact = true,
                            )
                        }
                    }
                }
            }
            // No layout spacer below the identity row: the row's -16dp
            // visual offset alone leaves the even DETAIL_TIER2_HERO_GAP
            // (16dp) between the identity block and the Play row, matching
            // the gaps under the Play row and the stream pills.
        } else {
            if (!hideBookPoster) {
                val posterWidth = when {
                    isTv -> 160.dp
                    isExpanded -> 140.dp
                    else -> 120.dp
                }
                val posterHeight = posterWidth * 1.2f
                val overlap = 40.dp
                val boxHeight = posterHeight - overlap
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(boxHeight),
                ) {
                    Row(
                        modifier = Modifier
                            .padding(horizontal = bodyContentPad)
                            .offset(y = -overlap),
                        verticalAlignment = Alignment.Bottom,
                    ) {
                        DetailHeroPoster(
                            state = state,
                            callbacks = callbacks,
                            item = item,
                            scrollState = scrollState,
                            contentVisible = contentVisible,
                            width = posterWidth,
                            height = posterHeight,
                            disablePosterSharedElement = disablePosterSharedElement,
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(heroSectionSpacing))
        }

        if (detail != null && item != null) {
            AnimatedVisibility(
                visible = contentVisible,
                enter = EnterTransition.None,
                exit = ExitTransition.None,
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(heroSectionSpacing),
                ) {
                    heroKinds.forEach { kind ->
                        // Tier-2 compact rendered the header identity beside
                        // the poster above; its chips live under the synopsis.
                        if (!(tier2Compact && kind == DetailSectionKind.HEADER)) {
                            // Key each slot by its kind so a membership change on item
                            // switch keeps per-section state anchored to its identity
                            // (the body column's former key(section) discipline).
                            key(kind) {
                                val moduleScope = DetailSectionRenderScope(
                                    state = state,
                                    callbacks = callbacks,
                                    detail = detail,
                                    item = item,
                                    isLocalOrigin = state.core.origin?.isLocal == true,
                                    bodyContentPad = bodyContentPad,
                                    contentFocusRequester = contentFocusRequester,
                                    tier2Compact = tier2Compact,
                                )
                                requireNotNull(DetailSectionRegistry.moduleFor(kind)) {
                                    "no DetailSectionModule registered for $kind"
                                }.Content(moduleScope)
                            }
                        }
                    }
                }
            }
        } else {
            // The portrait body's inline error slot (the full-screen overlay
            // paints beneath the list; this is the visible error surface).
            val err = state.core.loadState as? DetailUiLoadState.Error
            if (err != null) {
                ErrorScreen(
                    message = err.message,
                    onRetry = if (err.accessDenied) null else callbacks.screen.onRetry,
                )
            }
        }
    }
}

/**
 * The hero poster card shared by both hero shapes: the list→detail handoff
 * (the tapped grid tile's cached bitmap paints while this larger decode
 * runs) and the scroll-alpha fade, verbatim from the former inline poster.
 */
@Composable
private fun DetailHeroPoster(
    state: DetailContentState,
    callbacks: DetailContentCallbacks,
    item: MediaItem?,
    scrollState: DetailScrollState,
    contentVisible: Boolean,
    width: Dp,
    height: Dp,
    disablePosterSharedElement: Boolean = false,
) {
    // Card→detail morph (decision 6): the shared element only pairs while
    // BOTH transition scopes are live, and only if this poster is composed
    // and painted during the nav transition itself. The former shape —
    // gated on `contentVisible` (detail loaded) inside FadingItem's
    // load-started entrance, alpha driven by the same load-gated scalar —
    // composed the poster ~150–700 ms AFTER the nav slide had finished, so
    // the morph window was missed entirely (found in on-device QA,
    // 2026-12-14). When shared elements are
    // live the poster therefore renders ungated from the first frame: its
    // entrance IS the morph, at alpha 1, from the tap-handoff URL (or the
    // untagged id-level URL on a deep link) until the loaded item's tagged
    // URL / on-disk asset takes over below. Perf-off/TV postures (null
    // SharedTransitionScope) keep the former gated entrance verbatim.
    // Only reveal the poster ungated from frame 0 when a PosterCard actually
    // handed off its artwork (`handoff != null`); non-poster entries (deep
    // links, Continue Watching episodes) reveal the poster together with the
    // rest of the hero once content arrives.
    val handoff = remember(state.itemId) { SharedArtworkHandoff.peek(state.itemId) }
    val sharedEnabled = LocalSharedTransitionScope.current != null &&
        LocalAnimatedVisibilityScope.current != null &&
        handoff != null &&
        !disablePosterSharedElement
    // Same corner resolver as MediaCardScaffold — the morph interpolates
    // bounds, not clip shape, so a mismatched radius would snap at landing.
    val posterShape = rememberCardPosterShape()
    // Prefer the on-disk poster (DetailAssets.posterPath) for a LOCAL origin
    // before the server fallback. The loaded item's id IS state.itemId, so
    // the resolver tags the URL with the item's own Primary tag; pre-load
    // the handoff URL stands in (identical string to the tile's request),
    // then the untagged id-level URL (deep links) — both start decoding on
    // the first frame instead of after the load.
    val posterUrl = state.core.assets.posterPath
        ?: item?.let { callbacks.artwork.urls.poster(it) }
        ?: handoff?.url
        ?: callbacks.artwork.urls.posterFor(item, state.itemId)

    @Composable
    fun HeroPosterImage() {
        MediaImage(
            url = posterUrl,
            contentDescription = null,
            blurHash = item?.blurHashes?.primary,
            placeholderMemoryCacheKey = rememberMediaImageMemoryCacheKey(
                url = posterUrl,
                size = handoff?.decodeSize ?: coil3.size.Size(360, 540),
            ),
            // Portrait poster (~120 dp × 3× ≈ 432 px) — decode a
            // right-sized thumbnail instead of the default 512×512
            // (or larger) bitmap. MUST mirror PosterCardDetailDecodeSize's
            // tap-time preload in core:ui.
            size = coil3.size.Size(480, 600),
            modifier = Modifier
                .fillMaxSize()
                .clip(posterShape)
                .graphicsLayer {
                    alpha = if (sharedEnabled) 1f else scrollState.contentAlphaState.value
                }
                // Card→detail morph (decision 6): same key the grid
                // PosterCards pass, matching the landscape rail. Null when
                // arriving from a WideMediaCard so only the backdrop morphs.
                .then(rememberSharedElementModifier(if (sharedEnabled) "poster_${state.itemId}" else null)),
            contentScale = ContentScale.Crop,
        )
    }

    if (sharedEnabled) {
        Box(
            modifier = Modifier
                .width(width)
                .requiredHeight(height),
        ) {
            HeroPosterImage()
        }
    } else {
        AnimatedVisibility(
            visible = contentVisible,
            enter = EnterTransition.None,
            exit = ExitTransition.None,
        ) {
            FadingItem(
                modifier = Modifier
                    .width(width)
                    .requiredHeight(height),
            ) {
                HeroPosterImage()
            }
        }
    }
}

/** Feather above the tier-2 identity row over which its scrim fades in. */
private val Tier2IdentityScrimFeather: Dp = 96.dp

/**
 * Tier-2 identity scrim height: the feather plus the poster's 156dp — by
 * the scrim's bottom edge the hero-slot gradient behind it is already
 * ~opaque, so the two gradients meet without a visible seam even when the
 * identity column stands taller than the poster.
 */
private val Tier2IdentityScrimHeight: Dp = Tier2IdentityScrimFeather + 156.dp

/**
 * The tier-2 identity block's legibility scrim: a full-width vertical
 * gradient in the animated body colour — transparent at the feather's top,
 * ~50% where the identity row begins, ~78% through the title/tagline band,
 * 92% at its bottom. It sits behind the poster + identity row and draws
 * 96dp above the slot (the poster's own -16dp offset proves the lazy item
 * does not clip the overhang), so it feathers into the backdrop instead of
 * starting at a hard edge. Independent of the appearance row's backdrop-dim
 * multiplier: that pref lifts the BACKDROP's dim, but the text sitting on
 * the artwork still needs its floor.
 */
@Composable
private fun Tier2IdentityScrim(scrollState: DetailScrollState) {
    val fadeColor by scrollState.backgroundColorState
    val density = LocalDensity.current
    val featherFraction = Tier2IdentityScrimFeather / Tier2IdentityScrimHeight
    val scrimBrush = remember(fadeColor) {
        Brush.verticalGradient(
            0f to Color.Transparent,
            featherFraction to fadeColor.copy(alpha = 0.5f),
            (featherFraction + 0.27f) to fadeColor.copy(alpha = 0.78f),
            1f to fadeColor.copy(alpha = 0.92f),
            startY = 0f,
            endY = with(density) { Tier2IdentityScrimHeight.toPx() },
        )
    }
    // The custom layout reports ZERO height and places the 252dp scrim
    // 96dp above its slot: a plain offset child would still count its full
    // 252dp measured height toward the wrapping Box (device-verified — a
    // dead 96dp gap opened above the Play row).
    val featherPx = with(density) { Tier2IdentityScrimFeather.roundToPx() }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .layout { measurable, constraints ->
                val measurerMaxHeight = if (constraints.maxHeight == Int.MAX_VALUE) {
                    constraints.maxHeight
                } else {
                    constraints.maxHeight + featherPx
                }
                val placeable = measurable.measure(
                    constraints.copy(minHeight = 0, maxHeight = measurerMaxHeight),
                )
                layout(placeable.width, 0) {
                    placeable.placeRelative(0, -featherPx)
                }
            }
            .height(Tier2IdentityScrimHeight)
            .drawBehind { drawRect(scrimBrush) },
    )
}

/**
 * The hero band's slot: paints the body's backdrop-fade gradient (transparent
 * at the body's top edge, resolved to the background colour 150 dp down — the
 * exact brush the former single body item painted) across the slot's full
 * bounds, spacing included. The colour is read inside drawBehind so
 * colour-animation frames rebuild the brush without recomposing anything.
 */
@Composable
private fun DetailBodyHeroSlot(
    scrollState: DetailScrollState,
    bottomSpacing: Dp,
    content: @Composable () -> Unit,
) {
    val gradientEndPx = with(LocalDensity.current) { 150.dp.toPx() }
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
            .drawBehind { drawRect(fadeBrush) }
            .padding(bottom = bottomSpacing),
    ) {
        content()
    }
}

/**
 * One section slot's background: the animated body background colour across
 * the slot's full bounds (the bottom spacing included). Read inside drawBehind
 * so a scroll-driven colour change re-draws without recomposing the slot.
 */
@Composable
internal fun DetailBodySectionSlot(
    scrollState: DetailScrollState,
    bottomSpacing: Dp,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val backgroundColorState = scrollState.backgroundColorState
    Box(
        modifier = modifier
            .fillMaxWidth()
            .drawBehind { drawRect(backgroundColorState.value) }
            .padding(bottom = bottomSpacing),
    ) {
        content()
    }
}

package com.raulshma.jellyplay.feature.details

import com.raulshma.jellyplay.core.ui.components.detailScopedSharedElementKey
import com.raulshma.jellyplay.core.designsystem.theme.AnimationTokens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import com.raulshma.jellyplay.core.ui.animation.lazyHorizontalFadingEdges
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import org.koin.compose.koinInject
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.shape.CircleShape
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.composables.icons.tabler.Tabler
import com.composables.icons.tabler.filled.BuildingBroadcastTower
import com.composables.icons.tabler.filled.Category
import com.composables.icons.tabler.filled.Tag
import com.composables.icons.tabler.outline.ArrowDown
import com.composables.icons.tabler.outline.ArrowUp
import com.composables.icons.tabler.outline.BuildingBroadcastTower
import com.composables.icons.tabler.outline.Category
import com.composables.icons.tabler.outline.Check
import com.composables.icons.tabler.outline.DotsVertical
import com.composables.icons.tabler.outline.Download
import com.composables.icons.tabler.outline.GripVertical
import com.composables.icons.tabler.outline.Heart
import com.composables.icons.tabler.outline.PlayerPlay
import com.composables.icons.tabler.outline.PlayerTrackNext
import com.composables.icons.tabler.outline.Star
import com.composables.icons.tabler.outline.Tag
import com.composables.icons.tabler.outline.Trash
import com.composables.icons.tabler.outline.Users
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter
import com.raulshma.jellyplay.core.designsystem.theme.ShapeCache
import com.raulshma.jellyplay.core.designsystem.theme.AppearanceShape
import com.raulshma.jellyplay.core.designsystem.theme.LocalThemeAppearance
import com.raulshma.jellyplay.core.designsystem.theme.appearanceBorder
import com.raulshma.jellyplay.core.designsystem.theme.flatPanels
import com.raulshma.jellyplay.core.designsystem.theme.panelHairline
import com.raulshma.jellyplay.core.designsystem.theme.shape
import com.raulshma.jellyplay.core.model.MediaDetail
import com.raulshma.jellyplay.core.model.MediaItem
import com.raulshma.jellyplay.core.model.MediaType
import com.raulshma.jellyplay.core.model.PlaylistEntry
import com.raulshma.jellyplay.core.model.dtddUnreportedTracked
import com.raulshma.jellyplay.core.model.formatBytes
import com.raulshma.jellyplay.core.model.isAudioType
import com.raulshma.jellyplay.core.model.isVideoType
import com.raulshma.jellyplay.core.model.StreamType
import com.raulshma.jellyplay.core.model.preferredMediaSource
import com.raulshma.jellyplay.core.model.progressFraction
import com.raulshma.jellyplay.core.model.seerr.SeerrSearchItem
import com.raulshma.jellyplay.core.ui.adaptive.LocalAdaptiveInfo
import com.raulshma.jellyplay.core.ui.adaptive.WindowSizeClass
import com.raulshma.jellyplay.core.ui.components.EpisodeWatchedTag
import com.raulshma.jellyplay.core.ui.components.ExpandableText
import com.raulshma.jellyplay.core.ui.components.JellyPlayLoadingIndicator
import com.raulshma.jellyplay.core.ui.components.PosterCard
import com.raulshma.jellyplay.core.ui.components.formatDurationMs
import com.raulshma.jellyplay.core.ui.reorder.ReorderDragHandle
import com.raulshma.jellyplay.core.ui.reorder.rememberReorderableOrderedList
import com.raulshma.jellyplay.core.ui.reorder.reorderDragVisual
import com.raulshma.jellyplay.core.ui.components.formatOneDecimal
import com.raulshma.jellyplay.core.ui.components.formatRuntimeLabelFromTicks
import com.raulshma.jellyplay.core.ui.components.formatDurationFromTicks
import com.raulshma.jellyplay.core.ui.components.OfflinePersonItem
import com.raulshma.jellyplay.core.ui.components.ParentalRatingPill
import com.raulshma.jellyplay.core.ui.components.ScopedIcon
import com.raulshma.jellyplay.core.ui.generated.resources.Res as CoreUiRes
import com.raulshma.jellyplay.core.ui.generated.resources.core_retry
import com.raulshma.jellyplay.core.ui.generated.resources.core_ui_downloaded
import com.raulshma.jellyplay.core.ui.image.MediaImage
import com.raulshma.jellyplay.core.ui.image.rememberArtworkRequest
import com.raulshma.jellyplay.core.ui.navigation.Route
import com.raulshma.jellyplay.core.ui.tv.LocalTvMode
import com.raulshma.jellyplay.core.ui.tv.TvFocusableItemRow
import com.raulshma.jellyplay.core.ui.util.formatFileSize
import com.raulshma.jellyplay.core.ui.tv.rememberTvFocusState
import com.raulshma.jellyplay.core.ui.tv.tvFocusGroupRestorer
import com.raulshma.jellyplay.core.ui.tv.tvFocusIndicator
import com.raulshma.jellyplay.feature.details.generated.resources.Res
import com.raulshma.jellyplay.feature.details.generated.resources.detail_content_warnings_title
import com.raulshma.jellyplay.feature.details.generated.resources.detail_ribbon_certified_fresh
import com.raulshma.jellyplay.feature.details.generated.resources.detail_ribbon_letterboxd
import com.raulshma.jellyplay.feature.details.generated.resources.detail_wikidata_awards_title
import com.raulshma.jellyplay.feature.details.generated.resources.detail_dtdd_done
import com.raulshma.jellyplay.feature.details.generated.resources.detail_dtdd_not_reported
import com.raulshma.jellyplay.feature.details.generated.resources.detail_dtdd_search_topics
import com.raulshma.jellyplay.feature.details.generated.resources.detail_dtdd_track_triggers
import com.raulshma.jellyplay.feature.details.generated.resources.detail_header_air_last
import com.raulshma.jellyplay.feature.details.generated.resources.detail_header_air_next
import com.raulshma.jellyplay.feature.details.generated.resources.detail_header_bitrate_total
import com.raulshma.jellyplay.feature.details.generated.resources.detail_header_bitrate_video
import com.raulshma.jellyplay.feature.details.generated.resources.detail_header_progress_count_remaining
import com.raulshma.jellyplay.feature.details.generated.resources.detail_header_progress_count_watched
import com.raulshma.jellyplay.feature.details.generated.resources.detail_header_progress_remaining
import com.raulshma.jellyplay.feature.details.generated.resources.detail_header_progress_watched
import com.raulshma.jellyplay.feature.details.generated.resources.detail_header_release_cinema
import com.raulshma.jellyplay.feature.details.generated.resources.detail_header_release_digital
import com.raulshma.jellyplay.feature.details.generated.resources.detail_header_release_physical
import com.raulshma.jellyplay.feature.details.generated.resources.detail_link_letterboxd
import com.raulshma.jellyplay.feature.details.generated.resources.detail_link_simkl
import kotlin.time.Clock
import kotlinx.datetime.TimeZone
import kotlinx.datetime.todayIn
import com.raulshma.jellyplay.feature.details.generated.resources.detail_book_finished_badge
import com.raulshma.jellyplay.feature.details.generated.resources.detail_book_format_comic
import com.raulshma.jellyplay.feature.details.generated.resources.detail_book_page_progress
import com.raulshma.jellyplay.feature.details.generated.resources.detail_book_percent_progress
import com.raulshma.jellyplay.feature.details.generated.resources.detail_cd_episode_play
import com.raulshma.jellyplay.feature.details.generated.resources.detail_delete_download_title
import com.raulshma.jellyplay.feature.details.generated.resources.detail_episodes_count
import com.raulshma.jellyplay.feature.details.generated.resources.detail_link_imdb
import com.raulshma.jellyplay.feature.details.generated.resources.detail_link_tmdb
import com.raulshma.jellyplay.feature.details.generated.resources.detail_more_like_this_on_device
import com.raulshma.jellyplay.feature.details.generated.resources.detail_option_download
import com.raulshma.jellyplay.feature.details.generated.resources.detail_option_notify_new_episodes
import com.raulshma.jellyplay.feature.details.generated.resources.detail_option_stop_notify_new_episodes
import com.raulshma.jellyplay.feature.details.generated.resources.detail_playlist_empty
import com.raulshma.jellyplay.feature.details.generated.resources.detail_playlist_empty_hint
import com.raulshma.jellyplay.feature.details.generated.resources.detail_playlist_entry_not_downloaded
import com.raulshma.jellyplay.feature.details.generated.resources.detail_playlist_entry_not_editable
import com.raulshma.jellyplay.feature.details.generated.resources.detail_playlist_item_count
import com.raulshma.jellyplay.feature.details.generated.resources.detail_playlist_load_failed
import com.raulshma.jellyplay.feature.details.generated.resources.detail_playlist_load_rest_failed
import com.raulshma.jellyplay.feature.details.generated.resources.detail_playlist_more_options
import com.raulshma.jellyplay.feature.details.generated.resources.detail_playlist_move_down
import com.raulshma.jellyplay.feature.details.generated.resources.detail_playlist_move_up
import com.raulshma.jellyplay.feature.details.generated.resources.detail_playlist_reorder_handle
import com.raulshma.jellyplay.feature.details.generated.resources.detail_playlist_offline
import com.raulshma.jellyplay.feature.details.generated.resources.detail_playlist_remove
import com.raulshma.jellyplay.feature.details.generated.resources.detail_section_cast_crew
import com.raulshma.jellyplay.feature.details.generated.resources.detail_section_chapters
import com.raulshma.jellyplay.feature.details.generated.resources.detail_section_items
import com.raulshma.jellyplay.feature.details.generated.resources.detail_section_more_like_this
import com.raulshma.jellyplay.feature.details.generated.resources.detail_section_airing_next
import com.composables.icons.tabler.outline.AlertTriangle
import com.raulshma.jellyplay.feature.details.generated.resources.detail_section_seerr_recommendations
import com.raulshma.jellyplay.feature.details.generated.resources.detail_seerr_section_error_title
import com.raulshma.jellyplay.feature.details.generated.resources.detail_section_seerr_similar
import com.raulshma.jellyplay.feature.details.generated.resources.detail_section_special_features
import com.raulshma.jellyplay.feature.details.generated.resources.detail_section_tracks
import com.raulshma.jellyplay.feature.details.generated.resources.detail_see_all
import com.raulshma.jellyplay.feature.details.generated.resources.detail_time_left_format
import com.raulshma.jellyplay.feature.details.generated.resources.detail_up_next
import com.raulshma.jellyplay.feature.details.generated.resources.detail_watched_badge
import com.raulshma.jellyplay.feature.details.generated.resources.jellyplay_det_similar_badge
import kotlinx.coroutines.flow.MutableStateFlow
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/**
 * The detail body's per-family section renderers, decomposed out of the former
 * ~1,060-line inline [DetailContentBody] column.
 *
 * The trunk ([DetailContentBody]) walks the ordered list the section-module
 * registry produces and routes each [DetailSectionKind] to its module's
 * renderer. Every
 * renderer owns exactly one [StaggeredDetailSection] slot, receives its
 * `delayIndex` from the admission descriptor (never re-states it), and keeps
 * the former inline body verbatim — same content gates, same remember keys,
 * same focus choreography. Sections whose slot used to compose empty (seasons
 * on a movie, overview without a synopsis, ...) still render their empty slot:
 * membership and the inner content gate are deliberately separate layers, so
 * the body's vertical rhythm is byte-identical.
 */

/**
 * Pill chip for a navigable metadata facet (genre / tag / studio). The genre and
 * tag rows shared the same clip → background → focus → clickable → padding → Text
 * shape, differing only in colour and the route argument; this collapses them so
 * the look stays consistent and the duplicated modifier chain lives once.
 *
 * [enabled] renders the chip as a non-clickable label (used for genres on a
 * LOCAL origin that can't fulfil a drill-in) — focus + click are attached only
 * when navigable, matching the previous per-branch gating.
 *
 * [leadingIcon] is the chip's optional scoped glyph (a [ScopedIcon] in the
 * user's `icon_style`), drawn ahead of the label in the chip's content colour;
 * null keeps the text-only pill. The label stays the chip's only accessible
 * name — the glyph is decoration.
 */
@Composable
internal fun TagChip(
    label: String,
    containerColor: Color,
    contentColor: Color,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    leadingIcon: (@Composable () -> Unit)? = null,
    onClick: () -> Unit = {},
    /** Tier-2 compact: smaller padding/type (used under the synopsis). */
    compact: Boolean = false,
) {
    val focusState = rememberTvFocusState(focusedScale = AnimationTokens.TvFocusScaleButton)
    // Flat-panel rows square the facet chips onto the surface ladder with
    // the solid hairline — caller tints (translucent washes, the studio
    // row's ambient primaryContainer) flatten to surfaceContainer.
    val appearance = LocalThemeAppearance.current
    val panelStroke = appearance.panelHairline()
    val chipShape = appearance.shape(AppearanceShape.SMALL, ShapeCache.smooth16)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .clip(chipShape)
            .background(
                if (appearance.flatPanels) MaterialTheme.colorScheme.surfaceContainer else containerColor,
            )
            .appearanceBorder(panelStroke, chipShape)
            .then(if (enabled) focusState.focusModifier else Modifier)
            .then(if (enabled) Modifier.tvFocusIndicator(focusState, chipShape) else Modifier)
            .then(if (enabled) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(
                horizontal = appearance.chips.badgeHorizontalPadding ?: if (compact) 10.dp else 14.dp,
                vertical = appearance.chips.badgeVerticalPadding ?: if (compact) 5.dp else 7.dp,
            ),
    ) {
        if (leadingIcon != null) {
            leadingIcon()
            Spacer(Modifier.width(6.dp))
        }
        Text(
            text = label,
            style = if (compact) MaterialTheme.typography.labelMedium else MaterialTheme.typography.titleSmall,
            color = contentColor,
        )
    }
}

/**
 * One horizontal chip row for the header's metadata facets (genres / tags /
 * studios). The three rows were hand-copied LazyRows differing only in items,
 * colours, navigability, contentType hint and the route their taps fire; the
 * studio row additionally re-open-coded the [TagChip] chain inline — every chip
 * now renders through [TagChip] (identical clip → background → focus → click →
 * padding chain and `focusedScale = AnimationTokens.TvFocusScaleButton`).
 *
 * [lucide] / [material] / [emoji] name the row's glyph together (the three
 * IconStyle faces of one concept — see [ScopedIcon]); every chip of the row
 * leads with it. All three null renders text-only chips (V-26: the genre
 * and tag rows dropped their generic repeated glyphs — a wall of identical
 * grid/tag icons said nothing the label didn't).
 */
@Composable
private fun <T> DetailChipRow(
    chips: List<T>,
    key: (T) -> Any,
    label: (T) -> String,
    containerColor: Color,
    contentColor: Color,
    navigable: Boolean,
    compact: Boolean = false,
    lucide: ImageVector? = null,
    material: ImageVector? = null,
    emoji: String? = null,
    onClick: (T) -> Unit,
    contentType: String? = null,
) {
    val chipRowState = androidx.compose.foundation.lazy.rememberLazyListState()
    LazyRow(
        state = chipRowState,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        // Edge fades (V-08): genre/tag rows clipped mid-pill at the right
        // edge with no scroll cue. 32dp (not the 16dp default): at 16dp the
        // fade over the dark chip fill was effectively invisible and the
        // clipped chip read as a hard cut (device pass).
        modifier = Modifier
            .lazyHorizontalFadingEdges(chipRowState, length = 32.dp)
            .tvFocusGroupRestorer(),
    ) {
        items(chips, key = key, contentType = { contentType }) { chip ->
            FadingItem {
                TagChip(
                    label = label(chip),
                    containerColor = containerColor,
                    contentColor = contentColor,
                    enabled = navigable,
                    compact = compact,
                    leadingIcon = if (lucide != null && material != null && emoji != null) {
                        {
                            ScopedIcon(
                                lucide = lucide,
                                material = material,
                                emoji = emoji,
                                modifier = Modifier.size(16.dp),
                                tint = contentColor,
                            )
                        }
                    } else {
                        null
                    },
                    onClick = { onClick(chip) },
                )
            }
        }
    }
}

/**
 * The "prefer logos" detail title: the item's server clear-logo rendered at the
 * cinematic 2.39:1 ratio with the text title kept as the accessibility label
 * AND as the automatic fallback — the text shows while the logo loads and
 * permanently on a Coil error, so a missing/broken logo never blanks the title
 * block. The text title is never rendered alongside a successfully loaded logo.
 */
@Composable
private fun DetailLogoTitle(
    title: String,
    logoUrl: String,
    modifier: Modifier = Modifier,
) {
    var logoLoaded by remember(logoUrl) { mutableStateOf(false) }
    var logoFailed by remember(logoUrl) { mutableStateOf(false) }
    Box(
        modifier = modifier
            .fillMaxWidth(LOGO_TITLE_WIDTH_FRACTION)
            .aspectRatio(LOGO_TITLE_ASPECT_RATIO)
            .semantics { heading() },
        contentAlignment = Alignment.CenterStart,
    ) {
        if (!logoLoaded) {
            Text(
                text = title,
                style = MaterialTheme.typography.headlineLarge.copy(fontWeight = FontWeight.Bold),
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
        val logoRequest = rememberArtworkRequest(logoUrl)
        if (!logoFailed) {
            AsyncImage(
                model = logoRequest,
                // The text title is the logo's accessibility label; suppressed
                // while the text is on screen so it is never announced twice.
                contentDescription = if (logoLoaded) title else null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize(),
                onState = { state ->
                    when (state) {
                        is AsyncImagePainter.State.Success -> logoLoaded = true
                        is AsyncImagePainter.State.Error -> logoFailed = true
                        else -> Unit
                    }
                },
            )
        }
    }
}

@Composable
private fun HeaderDatePill(text: String) {
    Box(
        modifier = Modifier
            .clip(ShapeCache.smooth4)
            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f))
            .padding(horizontal = 8.dp, vertical = 3.dp),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f),
        )
    }
}

/** Width of the logo title as a fraction of the detail body width. */
private const val LOGO_TITLE_WIDTH_FRACTION = 0.5f

/** Cinematic clear-logo aspect (the ratio Jellyfin documents for Logo art). */
private const val LOGO_TITLE_ASPECT_RATIO = 2.39f

/**
 * The pure decision behind the detail header's tagline line: the first
 * non-blank tagline when the user opted into "show tagline", else null —
 * and null on an empty/blank taglines list, so an older server (no Taglines
 * on the wire) or an offline snapshot simply renders no line. Pure →
 * directly unit-testable (the [preferLogoTitleEnabled] pattern).
 */
internal fun detailHeaderTagline(taglines: List<String>, showTagline: Boolean): String? =
    if (showTagline) taglines.firstOrNull { it.isNotBlank() } else null


// ── Header (delayIndex 0) ─────────────────────────────────────────────────

@Composable
internal fun DetailHeaderSection(
    delayIndex: Int,
    state: DetailContentState,
    callbacks: DetailContentCallbacks,
    detail: MediaDetail,
    item: MediaItem,
    bodyContentPad: Dp,
) {
    StaggeredDetailSection(visible = true, delayIndex = delayIndex) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = bodyContentPad),
        ) {
            DetailHeaderIdentity(
                state = state,
                callbacks = callbacks,
                detail = detail,
                item = item,
                tier2Compact = false,
            )
            DetailHeaderChipsBlock(
                state = state,
                callbacks = callbacks,
                detail = detail,
                item = item,
                compactChips = false,
            )
        }
    }
}

/**
 * The header's identity block: the series/episode eyebrow, title (text or
 * preferred logo), original title, tagline, book author, and the metadata
 * row. Rendered by [DetailHeaderSection] on the shipped layout and beside
 * the poster by the tier-2 compact hero — there [tier2Compact] demotes the
 * eyebrow to one muted line and flattens the metadata row to plain text,
 * dropping the size/bitrate/date/progress pills (they live in
 * ⋮ → Technical Info, or in the Play button's progress fill).
 */
@Composable
internal fun DetailHeaderIdentity(
    state: DetailContentState,
    callbacks: DetailContentCallbacks,
    detail: MediaDetail,
    item: MediaItem,
    tier2Compact: Boolean,
) {
    val isBook = item.mediaType == MediaType.BOOK
    val book = state.core.late.book
    // Tier-2 renders this block over the backdrop's fade zone (beside the
    // poster, where the hero-slot gradient is still mostly transparent), so
    // the shipped muted alphas wash out over bright artwork — title-adjacent
    // tagline/meta text measured under 2:1 on light backdrops. Tier-2 lifts
    // every identity text to near-full onSurface; the shipped layout (over
    // the opaque slot background) keeps its muted hierarchy verbatim.
    val metaTextColor = if (tier2Compact) {
        MaterialTheme.colorScheme.onSurface.copy(alpha = 0.92f)
    } else {
        MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
    }
    val softTextColor = if (tier2Compact) {
        MaterialTheme.colorScheme.onSurface.copy(alpha = 0.88f)
    } else {
        MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f)
    }
    val taglineColor = if (tier2Compact) {
        MaterialTheme.colorScheme.onSurface.copy(alpha = 0.88f)
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        if (tier2Compact) {
            Tier2HeaderEyebrow(item = item, callbacks = callbacks)
        } else {
            if (showsParentSeriesContext(item.mediaType) && item.seriesId != null) {
                val seriesNavFocusState = rememberTvFocusState(focusedScale = AnimationTokens.TvFocusScaleControl)
                FadingItem {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(ShapeCache.smooth8)
                            .then(seriesNavFocusState.focusModifier)
                            .then(Modifier.tvFocusIndicator(seriesNavFocusState, ShapeCache.smooth8))
                            .clickable { item.seriesId?.let(callbacks.navigation.onNavigateToSeries) }
                            .padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = item.seriesName ?: "Series",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.95f),
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        // EPISODE reads its seasonName; a SEASON entry IS the
                        // season — its own name is the label.
                        val seasonLabel = if (item.mediaType == MediaType.SEASON) item.name else item.seasonName
                        seasonLabel?.let { season ->
                            Text(
                                text = " › ",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.outlineVariant,
                            )
                            Text(
                                text = season,
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }

            if (item.mediaType == MediaType.EPISODE) {
                val season = item.seasonNumber ?: item.parentId?.toIntOrNull()
                val episode = item.episodeNumber ?: item.indexNumber
                val episodeContext = buildString {
                    if (season != null) append("S$season")
                    if (episode != null) {
                        if (isNotEmpty()) append(" · ")
                        append("E$episode")
                    }
                }
                if (episodeContext.isNotBlank() || item.isPlayed) {
                    FadingItem {
                        Column {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                if (episodeContext.isNotBlank()) {
                                    Text(
                                        text = episodeContext,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.88f),
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }
                                if (item.isPlayed) {
                                    EpisodeWatchedTag(
                                        label = stringResource(Res.string.detail_watched_badge),
                                    )
                                }
                            }
                            Spacer(Modifier.height(2.dp))
                        }
                    }
                }
            }
        }

        FadingItem {
            val logoTag = detail.logoImageTag
            // Keyed on the item (not its id) so a tag change re-keys; the
            // resolver forwards the item's own Logo tag (the same value the
            // logoTag gate reads).
            val logoUrl = remember(item, logoTag) {
                if (logoTag != null) callbacks.artwork.urls.logo(item) else ""
            }
            if (preferLogoTitleEnabled(state.preferences.preferLogos, logoTag, logoUrl)) {
                DetailLogoTitle(
                    title = item.name,
                    logoUrl = logoUrl,
                )
            } else {
                Text(
                    text = item.name,
                    // Tier-2 squeezes the title beside the poster (~208dp):
                    // a long title steps down one size so more of it fits
                    // before the 3-line ellipsis (device pass).
                    style = if (tier2Compact && item.name.length > 28) {
                        MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold)
                    } else {
                        MaterialTheme.typography.headlineLarge.copy(fontWeight = FontWeight.Bold)
                    },
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.semantics { heading() },
                )
            }
        }

        item.originalTitle
            ?.takeIf { it.isNotBlank() && !it.equals(item.name, ignoreCase = true) }
            ?.let { originalTitle ->
                FadingItem {
                    Column {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = originalTitle,
                            style = MaterialTheme.typography.titleMedium,
                            color = softTextColor,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

        // The item's first tagline under the title — italic, muted,
        // capped at two lines. Silent absence is the contract when the
        // snapshot carries no taglines (older servers / offline) or the
        // show_tagline preference is off.
        detailHeaderTagline(
            taglines = detail.taglines,
            showTagline = state.preferences.showTagline,
        )?.let { tagline ->
            FadingItem {
                Column {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = tagline,
                        style = MaterialTheme.typography.bodyMedium.copy(fontStyle = FontStyle.Italic),
                        color = taglineColor,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        // Book author line — the one credit a book carries. From
        // whichever field the server populated (person or artist item).
        if (isBook) {
            bookAuthorLabel(detail, item)?.let { author ->
                FadingItem {
                    Column {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = author,
                            style = MaterialTheme.typography.titleMedium,
                            color = softTextColor,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(12.dp))
        // The standalone external-ratings strip renders on its OWN row
        // below the meta row (device pass): inside the meta FlowRow the
        // wide RT/IMDb strip wrapped to a third line, orphaning the critic
        // star on line two, and the whole row reshuffled when the async
        // ratings landed. Extracted, the arrival only appends a line under
        // a stable meta row. Standalone placement only — when the plugin
        // ratings row is present the chips merge into THAT row's FlowRow
        // instead (PluginRatingsSectionModule), so the strip never renders
        // twice (the externalRatingsStandaloneInHeader contract).
        val criticRating = if (state.preferences.showExternalRatings) detail.criticRating else null
        val standaloneRatings = externalRatingsStandaloneInHeader(
            showExternalRatings = state.preferences.showExternalRatings,
            hasPluginRatings = state.core.late.pluginRatings.isNotEmpty(),
            external = state.core.late.externalRatings,
        )
        FadingItem {
            // One text scale for the whole meta row (V-26): year/runtime
            // at bodyMedium sit level with the rating pills instead of
            // towering over them at titleMedium with ragged baselines.
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
            ) {
                item.year?.let {
                    Text(
                        text = it.toString(),
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = metaTextColor,
                    )
                }
                // A playlist's count and runtime are its swept list's, not
                // the item's own (the runtime lands once the sweep
                // completes). The server DOES fill a playlist item's
                // runtime, so the generic chip below is skipped for a
                // playlist: printed beside the stats it laid the runtime
                // down twice, and its copy went stale after an in-place
                // remove, which re-sweeps the list but not the header item.
                if (item.mediaType == MediaType.PLAYLIST) {
                    val stats = remember(state.core.playlistState) { playlistStats(state.core.playlistState) }
                    Text(
                        text = pluralStringResource(
                            Res.plurals.detail_playlist_item_count,
                            stats.itemCount,
                            stats.itemCount,
                        ),
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = metaTextColor,
                    )
                    stats.runtimeTicks?.let { ticks ->
                        formatRuntimeLabelFromTicks(ticks)?.let { runtime ->
                            Text(
                                text = runtime,
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = metaTextColor,
                            )
                        }
                    }
                } else {
                    formatRuntimeLabelFromTicks(item.runTimeTicks)?.let { runtime ->
                        Text(
                            text = runtime,
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = metaTextColor,
                        )
                    }
                }
                // The details page's rating box: board-aware colours when
                // `colored_ratings_enabled` is on, the neutral pill off.
                item.officialRating?.let { ParentalRatingPill(rating = it) }
                item.communityRating?.let { rating ->
                    // The "%.1f" route (core/ui's formatOneDecimal): the
                    // exact String.format("%.1f", …) rendering this site
                    // shipped — HALF_UP at the first decimal, host-locale
                    // separator (Float.toDouble() is exact, so the pinned
                    // rounding inputs are unaffected).
                    val ratingText = remember(rating) { formatOneDecimal(rating.toDouble()) }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        // Users, not Heart: the heart glyph already means
                        // Favorite on this screen (the action-row button
                        // below) — the community score wearing it read as a
                        // favorite count at a glance.
                        Icon(
                            Tabler.Outline.Users,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = ratingText,
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = metaTextColor,
                        )
                    }
                }
                // The critic score stays in the meta row (the badges row
                // below is standalone-only — see its note).
                criticRating?.let { rating ->
                    val criticText = remember(rating) { String.format("%.0f", rating) }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Tabler.Outline.Star,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.tertiary,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = "$criticText%",
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = metaTextColor,
                        )
                    }
                }
                // Book meta: file format + reading progress (the
                // video-oriented year/runtime/rating set above renders
                // mostly empty for books; these are the slots that count).
                if (isBook && book != null) {
                    val comicLabel = stringResource(Res.string.detail_book_format_comic)
                    Text(
                        text = bookFormatLabel(book.format, comicLabel),
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = metaTextColor,
                    )
                    when (
                        val progress = resolveBookReadingProgress(
                            isPlayed = item.isPlayed,
                            ticks = item.playbackPositionTicks ?: 0L,
                            format = book.format,
                            pageCount = book.pageCount,
                        )
                    ) {
                        BookReadingProgress.Finished -> {
                            Box(
                                modifier = Modifier
                                    .clip(ShapeCache.smooth4)
                                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.15f))
                                    .padding(horizontal = 6.dp, vertical = 2.dp),
                            ) {
                                Text(
                                    text = stringResource(Res.string.detail_book_finished_badge),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                        is BookReadingProgress.Percent -> if (progress.percent > 0f) {
                            Text(
                                text = stringResource(
                                    Res.string.detail_book_percent_progress,
                                    (progress.percent * 100).toInt().coerceIn(0, 100),
                                ),
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = metaTextColor,
                            )
                        }
                        is BookReadingProgress.Pages -> {
                            Text(
                                text = stringResource(
                                    Res.string.detail_book_page_progress,
                                    progress.page,
                                    progress.pageCount,
                                ),
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = metaTextColor,
                            )
                        }
                        BookReadingProgress.NotStarted, BookReadingProgress.Unknown -> Unit
                    }
                }
                // The skip-intro/credits availability chips (the
                // detail_show_skip_chips pref; on by default).
                if (state.preferences.showSkipChips) {
                    if (tier2Compact) {
                        // Tier-2: quiet plain-text segment in the meta line
                        // instead of the blue availability pill.
                        segmentAvailabilityLabel(
                            hasIntro = state.core.late.hasIntroSegment,
                            hasCredits = state.core.late.hasCreditSegment,
                        )?.let { label ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Icon(
                                    Tabler.Outline.PlayerTrackNext,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f),
                                    modifier = Modifier.size(14.dp),
                                )
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f),
                                )
                            }
                        }
                    } else {
                        SegmentAvailabilityChip(
                            hasIntro = state.core.late.hasIntroSegment,
                            hasCredits = state.core.late.hasCreditSegment,
                        )
                    }
                }
                // Watch Progress cycling pill (% -> Watched -> Remaining)
                val watchProgress = remember(
                    detail,
                    state.core.sortedEpisodes,
                    state.core.episodes,
                    state.core.late.collectionItems,
                    state.core.playlistState,
                ) { resolveDetailWatchProgress(state.core, detail) }
                watchProgress?.let { progress ->
                    var progressMode by remember(item.id) { mutableStateOf(DetailWatchProgressMode.PERCENT) }
                    val progressText = when (progressMode) {
                        DetailWatchProgressMode.PERCENT -> if (progress.isContainer) {
                            "${progress.percentInt}% (${progress.watchedCount}/${progress.totalCount})"
                        } else {
                            "${progress.percentInt}%"
                        }
                        DetailWatchProgressMode.WATCHED -> if (progress.totalTicks > 0L) {
                            stringResource(
                                Res.string.detail_header_progress_watched,
                                formatDurationFromTicks(progress.watchedTicks),
                            )
                        } else {
                            stringResource(
                                Res.string.detail_header_progress_count_watched,
                                progress.watchedCount,
                                progress.totalCount,
                            )
                        }
                        DetailWatchProgressMode.REMAINING -> if (progress.totalTicks > 0L) {
                            stringResource(
                                Res.string.detail_header_progress_remaining,
                                formatDurationFromTicks(progress.remainingTicks),
                            )
                        } else {
                            stringResource(
                                Res.string.detail_header_progress_count_remaining,
                                (progress.totalCount - progress.watchedCount).coerceAtLeast(0),
                            )
                        }
                    }
                    if (tier2Compact) {
                        // Tier-2: plain-text percent segment (the cycling pill
                        // interaction stays on the shipped layout; the Play
                        // button's own progress fill carries position). A 0%
                        // segment says nothing and orphan-wraps the narrow
                        // beside-poster meta line, so it renders only above 0.
                        if (progress.percentInt > 0) {
                            Text(
                                text = if (progress.isContainer) {
                                    "${progress.percentInt}% (${progress.watchedCount}/${progress.totalCount})"
                                } else {
                                    "${progress.percentInt}%"
                                },
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = metaTextColor,
                            )
                        }
                    } else {
                        val progressFocus = rememberTvFocusState(focusedScale = AnimationTokens.TvFocusScaleButton)
                        Box(
                            modifier = Modifier
                                .clip(ShapeCache.smooth4)
                                .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f))
                                .then(progressFocus.focusModifier)
                                .then(Modifier.tvFocusIndicator(progressFocus, ShapeCache.smooth4))
                                .clickable { progressMode = progressMode.next() }
                                .padding(horizontal = 8.dp, vertical = 3.dp),
                        ) {
                            Text(
                                text = progressText,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.9f),
                            )
                        }
                    }
                }
                // File size & Video <-> Total Bitrate toggle pill
                val mediaMetrics = remember(detail, state.selectedVersionId) {
                    resolveDetailMediaMetrics(detail, state.selectedVersionId)
                }
                // Tier-2 drops the probe pills from the meta line (size and
                // bitrates live in ⋮ → Technical Info).
                if (!tier2Compact) mediaMetrics?.fileSizeBytes?.let { bytes ->
                    Box(
                        modifier = Modifier
                            .clip(ShapeCache.smooth4)
                            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f))
                            .padding(horizontal = 8.dp, vertical = 3.dp),
                    ) {
                        Text(
                            text = formatFileSize(bytes),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f),
                        )
                    }
                }
                if (!tier2Compact && (mediaMetrics?.videoBitrateBps != null || mediaMetrics?.totalBitrateBps != null)) {
                    var showTotalBitrate by remember(item.id, state.selectedVersionId) { mutableStateOf(false) }
                    val canToggleBitrate =
                        mediaMetrics.videoBitrateBps != null && mediaMetrics.totalBitrateBps != null
                    val activeBps = if (showTotalBitrate) {
                        mediaMetrics.totalBitrateBps ?: mediaMetrics.videoBitrateBps
                    } else {
                        mediaMetrics.videoBitrateBps ?: mediaMetrics.totalBitrateBps
                    }
                    if (activeBps != null) {
                        val formattedBps = remember(activeBps) { MediaInfoFormat.formatBitrate(activeBps) }
                        val bitrateLabel = if (showTotalBitrate || mediaMetrics.videoBitrateBps == null) {
                            stringResource(Res.string.detail_header_bitrate_total, formattedBps)
                        } else {
                            stringResource(Res.string.detail_header_bitrate_video, formattedBps)
                        }
                        val bitrateFocus = rememberTvFocusState(focusedScale = AnimationTokens.TvFocusScaleButton)
                        Box(
                            modifier = Modifier
                                .clip(ShapeCache.smooth4)
                                .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f))
                                .then(if (canToggleBitrate) bitrateFocus.focusModifier else Modifier)
                                .then(if (canToggleBitrate) Modifier.tvFocusIndicator(bitrateFocus, ShapeCache.smooth4) else Modifier)
                                .then(
                                    if (canToggleBitrate) {
                                        Modifier.clickable { showTotalBitrate = !showTotalBitrate }
                                    } else {
                                        Modifier
                                    },
                                )
                                .padding(horizontal = 8.dp, vertical = 3.dp),
                        ) {
                            Text(
                                text = bitrateLabel,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f),
                            )
                        }
                    }
                }
                // Movie Cinema / Digital / Physical release date pills
                // (shipped layout only — tier-2 compact keeps the meta line plain)
                if (!tier2Compact && item.mediaType == MediaType.MOVIE) {
                    state.core.late.releaseDates?.let { dates ->
                        dates.cinemaDate?.takeIf { it.isNotBlank() }?.let { iso ->
                            HeaderDatePill(stringResource(Res.string.detail_header_release_cinema, formatDate(iso)))
                        }
                        dates.digitalDate?.takeIf { it.isNotBlank() }?.let { iso ->
                            HeaderDatePill(stringResource(Res.string.detail_header_release_digital, formatDate(iso)))
                        }
                        dates.physicalDate?.takeIf { it.isNotBlank() }?.let { iso ->
                            HeaderDatePill(stringResource(Res.string.detail_header_release_physical, formatDate(iso)))
                        }
                    }
                }
                // Series / Season Next & Last Air Date pills
                val today = remember { Clock.System.todayIn(TimeZone.currentSystemDefault()) }
                val airDates = remember(
                    item,
                    state.core.late.upcomingEpisodes,
                    state.core.episodes,
                    state.core.sortedEpisodes,
                    today,
                ) {
                    resolveSeriesAirDates(
                        item = item,
                        upcomingEpisodes = state.core.late.upcomingEpisodes,
                        episodes = state.core.episodes,
                        sortedEpisodes = state.core.sortedEpisodes,
                        today = today,
                    )
                }
                if (!tier2Compact) {
                    airDates?.nextAirDate?.let { iso ->
                        HeaderDatePill(stringResource(Res.string.detail_header_air_next, formatDate(iso)))
                    }
                    airDates?.lastAirDate?.let { iso ->
                        HeaderDatePill(stringResource(Res.string.detail_header_air_last, formatDate(iso)))
                    }
                }
            }
        }
        // The standalone external-ratings strip on its OWN row below the
        // meta row — extracted from the meta FlowRow (see the grouping note
        // at the criticRating declaration). The critic star stays in the
        // meta row: pairing it with RatingsRow here nested a FlowRow in a
        // FlowRow, and the inner row's full-width measure pushed the badges
        // under the star, orphaning it anyway (device-verified). Chips
        // deep-link to the provider when their source carries a url (the
        // shared RatingsRow).
        if (standaloneRatings) {
            FadingItem {
                Column {
                    Spacer(Modifier.height(8.dp))
                    // Tier-2 (beside the poster): single-line scrollable
                    // with a fading right edge — four chips + awards
                    // overflow the identity column and must not wrap
                    // under the title. Full-width placements flow.
                    RatingsRow(
                        critics = state.core.late.externalRatings.critics,
                        audience = state.core.late.externalRatings.audience,
                        imdb = state.core.late.externalRatings.imdb,
                        tmdb = state.core.late.externalRatings.tmdb,
                        rtUrl = state.core.late.externalRatings.rtUrl,
                        imdbUrl = state.core.late.externalRatings.imdbUrl,
                        tmdbUrl = state.core.late.externalRatings.tmdbUrl,
                        awards = state.core.late.externalRatings.awards,
                        scrollable = tier2Compact,
                    )
                }
            }
        }
    }
}

/**
 * Tier-2 compact eyebrow: series (› season) and the episode's S/E context
 * collapsed into ONE muted line beside the poster, replacing the shipped two
 * stacked rows (bright series row + standalone S2·E7 line). The whole line
 * still navigates to the series when a series context exists.
 */
@Composable
private fun Tier2HeaderEyebrow(item: MediaItem, callbacks: DetailContentCallbacks) {
    val hasSeriesContext = showsParentSeriesContext(item.mediaType) && item.seriesId != null
    val season = item.seasonNumber ?: item.parentId?.toIntOrNull()
    val episode = item.episodeNumber ?: item.indexNumber
    val episodeContext = buildString {
        if (season != null) append("S$season")
        if (episode != null) {
            if (isNotEmpty()) append(" · ")
            append("E$episode")
        }
    }
    if (!hasSeriesContext && episodeContext.isBlank() && !item.isPlayed) return
    val seriesNavFocusState = rememberTvFocusState(focusedScale = AnimationTokens.TvFocusScaleControl)
    FadingItem {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(ShapeCache.smooth8)
                .then(if (hasSeriesContext) seriesNavFocusState.focusModifier else Modifier)
                .then(if (hasSeriesContext) Modifier.tvFocusIndicator(seriesNavFocusState, ShapeCache.smooth8) else Modifier)
                .clickable(enabled = hasSeriesContext) { item.seriesId?.let(callbacks.navigation.onNavigateToSeries) }
                .padding(vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (hasSeriesContext) {
                Text(
                    text = item.seriesName ?: "Series",
                    style = MaterialTheme.typography.titleSmall,
                    // Tier-2 only: this line sits over artwork (see the
                    // metaTextColor note in DetailHeaderIdentity).
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f),
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                val seasonLabel = if (item.mediaType == MediaType.SEASON) item.name else item.seasonName
                seasonLabel?.let { seasonName ->
                    Text(
                        text = " › ",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                    )
                    Text(
                        text = seasonName,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (episodeContext.isNotBlank()) {
                    Text(
                        text = " · $episodeContext",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f),
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                    )
                }
            } else if (episodeContext.isNotBlank()) {
                Text(
                    text = episodeContext,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f),
                    fontWeight = FontWeight.SemiBold,
                )
            }
            if (item.isPlayed) {
                Spacer(Modifier.width(8.dp))
                EpisodeWatchedTag(label = stringResource(Res.string.detail_watched_badge))
            }
        }
    }
}

/**
 * The header's chip rows below the metadata row: genres, tags, content
 * warnings, award ribbons, studios, and the local-series aggregate. Rendered
 * by [DetailHeaderSection] on the shipped layout and under the synopsis by
 * the tier-2 compact overview ([compactChips] shrinks the pills one step
 * there). Every sub-block keeps its own gate and leading spacer.
 */
@Composable
internal fun DetailHeaderChipsBlock(
    state: DetailContentState,
    callbacks: DetailContentCallbacks,
    detail: MediaDetail,
    item: MediaItem,
    compactChips: Boolean,
) {
    val isBook = item.mediaType == MediaType.BOOK

    Column(modifier = Modifier.fillMaxWidth()) {
        item.genres.takeIf { it.isNotEmpty() && state.preferences.showGenreChips }?.let { genres ->
            Spacer(Modifier.height(14.dp))
            // Genre chips: tappable → a filtered library section (REMOTE only).
            // LOCAL origin renders as non-clickable labels — gated by
            // capabilities.tagNavigation so a local origin never offers a
            // drill-in it can't fulfill. Mirrors the studio chip pattern.
            val genreNavEnabled = state.core.capabilities.tagNavigation
            DetailChipRow(
                chips = genres,
                key = { it },
                contentType = "genre",
                navigable = genreNavEnabled,
                compact = compactChips,
                containerColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.18f),
                contentColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.95f),
                label = { it },
                onClick = { genre ->
                    callbacks.navigation.onNavigate(
                        Route.LibrarySection(
                            title = genre,
                            genre = genre,
                        ),
                    )
                },
            )
        }

        detail.tagItems.takeIf {
            it.isNotEmpty() && state.preferences.showTagChips && state.core.capabilities.tagNavigation
        }?.let { tags ->
            Spacer(Modifier.height(10.dp))
            // Tag chips: tappable → a filtered library section (REMOTE only).
            // Same tagNavigation gate as genres; tagItems carry a name + id
            // but the library query filters tags by name, so name is all we pass.
            DetailChipRow(
                chips = tags,
                key = { it.name },
                contentType = "tag",
                navigable = true,
                compact = compactChips,
                containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f),
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.95f),
                label = { it.name },
                onClick = { tag ->
                    callbacks.navigation.onNavigate(
                        Route.LibrarySection(
                            title = tag.name,
                            tag = tag.name,
                        ),
                    )
                },
            )
        }

        // DoesTheDogDie content warnings: severity chips for
        // reported topics + green chips for tracked-but-unreported
        // triggers; the header button opens the tracked-topic picker.
        val contentWarnings = state.core.late.contentWarnings
        if (contentWarnings != null && (contentWarnings.found || contentWarnings.confirmed)) {
            var showDtddPicker by remember { mutableStateOf(false) }
            Spacer(Modifier.height(12.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = stringResource(Res.string.detail_content_warnings_title),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                TextButton(onClick = { showDtddPicker = true }) {
                    Text(stringResource(Res.string.detail_dtdd_track_triggers))
                }
            }
            if (showDtddPicker) {
                DtddTrackedTriggersDialog(
                    tracked = state.core.late.dtddTrackedTriggers,
                    onDismiss = { showDtddPicker = false },
                )
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                contentWarnings.topics.forEach { topic ->
                    val (container, content) = dtddSeverityColors(topic.severity)
                    TagChip(
                        label = "${topic.name} ${topic.yesPercent}% · ${topic.totalVotes}",
                        containerColor = container,
                        contentColor = content,
                        enabled = false,
                        compact = compactChips,
                    )
                }
                dtddUnreportedTracked(state.core.late.dtddTrackedTriggers, contentWarnings).forEach { name ->
                    TagChip(
                        label = stringResource(Res.string.detail_dtdd_not_reported, name),
                        containerColor = Color(0xFF2E7D32).copy(alpha = 0.85f),
                        contentColor = Color.White,
                        enabled = false,
                        compact = compactChips,
                    )
                }
            }
        }

        // Wikidata detailed awards + chart ribbons.
        val wikidataAwards = state.core.late.wikidataAwards
        val awardRibbons = state.core.late.awardRibbons
        if (wikidataAwards.isNotEmpty() || awardRibbons?.certifiedFresh == true || awardRibbons?.letterboxdRank != null) {
            var awardsExpanded by remember { mutableStateOf(false) }
            Spacer(Modifier.height(12.dp))
            Text(
                text = stringResource(Res.string.detail_wikidata_awards_title),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.clickable { awardsExpanded = !awardsExpanded },
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(top = 6.dp),
            ) {
                if (awardRibbons?.certifiedFresh == true) {
                    TagChip(
                        label = stringResource(Res.string.detail_ribbon_certified_fresh),
                        containerColor = Color(0xFFB3261E).copy(alpha = 0.88f),
                        contentColor = Color.White,
                        enabled = false,
                        compact = compactChips,
                    )
                }
                awardRibbons?.letterboxdRank?.let { rank ->
                    TagChip(
                        label = stringResource(Res.string.detail_ribbon_letterboxd, rank),
                        containerColor = Color(0xFF00C030).copy(alpha = 0.85f),
                        contentColor = Color.Black,
                        enabled = false,
                        compact = compactChips,
                    )
                }
            }
            if (awardsExpanded) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.padding(top = 6.dp),
                ) {
                    wikidataAwards.forEach { award ->
                        val details = listOfNotNull(
                            award.result.takeIf { it.isNotBlank() },
                            award.year?.toString(),
                            award.recipients.takeIf { it.isNotEmpty() }?.joinToString(", "),
                            award.works.takeIf { it.isNotEmpty() }?.joinToString(", "),
                        ).joinToString(" · ")
                        Text(
                            text = if (details.isBlank()) award.award else "${award.award} — $details",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
            }
        }

        // No audio-language chip row: it duplicated the audio pill below
        // (selected language + channels; every track is listed in the
        // pill's picker sheet) and its tap fabricated a library TAG
        // filter from a stream property — Jellyfin has no audio-language
        // item filter, so taps dead-ended at "No results" unless the
        // item happened to carry a user tag with the language's name.

        detail.studios.takeIf { it.isNotEmpty() && !isBook && state.preferences.showStudioChips }?.let { studios ->
            Spacer(Modifier.height(10.dp))
            // Studio chips: REMOTE keeps click -> StudioDetail; LOCAL
            // (detail.item.studios names only, no server id) renders as
            // non-clickable labels. Gated by capabilities.studioNavigation
            // so a local origin never offers a drill-in it can't fulfill.
            val studioNavEnabled = state.core.capabilities.studioNavigation
            DetailChipRow(
                chips = studios,
                key = { it.id },
                contentType = "studio",
                navigable = studioNavEnabled,
                compact = compactChips,
                containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f),
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.95f),
                lucide = Tabler.Outline.BuildingBroadcastTower,
                material = Tabler.Filled.BuildingBroadcastTower,
                emoji = "🏢",
                label = { it.name },
                onClick = { studio ->
                    callbacks.navigation.onNavigate(
                        Route.StudioDetail(studio.id, studio.name),
                    )
                },
            )
        }

        // ── Aggregate local-series header ("N episodes · size") ──
        // Mirrors OfflineSeriesScreen. Rendered only for a local series
        // (detailContext.seriesAggregate != null on a SERIES item). Placed
        // in the title metadata block so the count is visible alongside
        // genres/studios.
        if (item.mediaType == MediaType.SERIES) {
            state.core.detailContext?.seriesAggregate?.let { aggregate ->
                if (aggregate.downloadedEpisodeCount > 0 || aggregate.totalSizeBytes > 0L) {
                    Spacer(Modifier.height(10.dp))
                    FadingItem {
                        val parts = buildList {
                            if (aggregate.downloadedEpisodeCount > 0) {
                                add(
                                    pluralStringResource(
                                        Res.plurals.detail_episodes_count,
                                        aggregate.downloadedEpisodeCount,
                                        aggregate.downloadedEpisodeCount,
                                    ),
                                )
                            }
                            if (aggregate.totalSizeBytes > 0L) {
                                add(aggregate.totalSizeBytes.formatBytes())
                            }
                        }
                        Text(
                            text = parts.joinToString(" · "),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

// ── Action row (delayIndex 1) ─────────────────────────────────────────────

/**
 * Whether [DetailHeaderChipsBlock] would render anything — the tier-2
 * overview's chips-under-synopsis gate mirrors the block's own sub-gates so
 * the slot only opens when a chip row exists.
 */
private fun detailHeaderHasChips(
    state: DetailContentState,
    detail: MediaDetail,
    item: MediaItem,
): Boolean {
    val prefs = state.preferences
    if (item.genres.isNotEmpty() && prefs.showGenreChips) return true
    if (detail.tagItems.isNotEmpty() && prefs.showTagChips && state.core.capabilities.tagNavigation) return true
    if (detail.studios.isNotEmpty() && item.mediaType != MediaType.BOOK && prefs.showStudioChips) return true
    val warnings = state.core.late.contentWarnings
    if (warnings != null && (warnings.found || warnings.confirmed)) return true
    if (state.core.late.wikidataAwards.isNotEmpty()) return true
    val ribbons = state.core.late.awardRibbons
    if (ribbons?.certifiedFresh == true || ribbons?.letterboxdRank != null) return true
    return false
}

@Composable
internal fun DetailActionRowSection(
    delayIndex: Int,
    state: DetailContentState,
    callbacks: DetailContentCallbacks,
    contentFocusRequester: FocusRequester?,
    tier2Compact: Boolean = false,
    bodyContentPad: Dp,
) {
    StaggeredDetailSection(visible = true, delayIndex = delayIndex) {
        DetailActionButtons(
            state = state,
            callbacks = callbacks,
            vertical = false,
            contentFocusRequester = contentFocusRequester,
            tier2Compact = tier2Compact,
            bodyContentPad = bodyContentPad,
        )
    }
}

// ── Book (delayIndex 2 reading card + TOC half of slot 4) ─────────────────

@Composable
internal fun DetailBookReadingCardSection(
    delayIndex: Int,
    state: DetailContentState,
    item: MediaItem,
    bodyContentPad: Dp,
) {
    // ── Book reading card ──
    // Progress bar + percent/pages + local marks counts. Occupies the
    // media-info slot (delayIndex 2) which never renders for books.
    val book = state.core.late.book
    StaggeredDetailSection(visible = book != null, delayIndex = delayIndex) {
        book?.let { bookState ->
            val progress = resolveBookReadingProgress(
                isPlayed = item.isPlayed,
                ticks = item.playbackPositionTicks ?: 0L,
                format = bookState.format,
                pageCount = bookState.pageCount,
            )
            FadingItem {
                BookReadingCard(
                    format = bookState.format,
                    progress = progress,
                    bookmarkCount = bookState.bookmarkCount,
                    highlightCount = bookState.highlightCount,
                    modifier = Modifier.padding(horizontal = bodyContentPad),
                )
            }
        }
    }
}

// ── Media info (delayIndex 2) ─────────────────────────────────────────────

/**
 * Whether [DetailMediaInfoSection] would render anything — the admission
 * mirror of its branch gates below (remote source with streams / local
 * badges or subtitles / local subtitle picker with options). The
 * MEDIA_INFO module's admission reads this so a slot with nothing to show
 * (a SERIES, which carries no media source of its own, or a source still
 * loading) drops out of the body entirely instead of reserving its
 * section-spacing pad as a dead band under the action row.
 */
internal fun mediaInfoHasRenderableContent(
    state: DetailContentState,
    detail: MediaDetail,
): Boolean {
    val capabilities = state.core.capabilities
    val source = detail.preferredMediaSource(state.selectedVersionId)
    val localSubtitles = if (capabilities.localSubtitleSelection) {
        state.core.localSubtitles
    } else {
        emptyList()
    }
    return when {
        capabilities.remoteStreamSelection && source != null ->
            // Mirror MediaInfoSection's own gate: it renders nothing unless a
            // VIDEO/AUDIO/SUBTITLE stream exists, so an image-only source
            // (EMBEDDED_IMAGE art) must not admit the slot either.
            source.mediaStreams.any {
                it.type == StreamType.VIDEO || it.type == StreamType.AUDIO || it.type == StreamType.SUBTITLE
            }
        capabilities.localStreamInfo && source != null ->
            source.mediaStreams.any {
                it.type == StreamType.VIDEO || it.type == StreamType.AUDIO
            } || localSubtitles.isNotEmpty()
        capabilities.localSubtitleSelection ->
            localSubtitles.isNotEmpty()
        else -> false
    }
}

@Composable
internal fun DetailMediaInfoSection(
    delayIndex: Int,
    state: DetailContentState,
    callbacks: DetailContentCallbacks,
    detail: MediaDetail,
    item: MediaItem,
    bodyContentPad: Dp,
) {
    StaggeredDetailSection(visible = !item.mediaType.isAudioType, delayIndex = delayIndex) {
        // Stream selection is source-aware:
        //  - REMOTE (remoteStreamSelection): full MediaInfoSection with audio
        //    + subtitle inventories from the server MediaSource.
        //  - LOCAL (localStreamInfo): read-only quality/audio badges probed
        //    from the downloaded file, plus the manifest-backed
        //    LocalSubtitlePicker. Audio is switched in the player, not here.
        //  - LOCAL subtitles only (localSubtitleSelection): LocalSubtitlePicker
        //    alone — the file couldn't be probed (missing/corrupt/legacy).
        // Each branch is gated independently so a plain remote item with no
        // source still renders nothing.
        val source = detail.preferredMediaSource(state.selectedVersionId)
        when {
            state.core.capabilities.remoteStreamSelection && source != null -> {
                MediaInfoSection(
                    mediaStreams = source.mediaStreams,
                    container = source.container,
                    selectedAudioIndex = state.core.selectedAudioIndex,
                    selectedSubtitleIndex = state.core.selectedSubtitleIndex,
                    onAudioSelect = callbacks.playback.onAudioSelect,
                    onSubtitleSelect = callbacks.playback.onSubtitleSelect,
                    preferences = state.preferences,
                    // Shared body pad (like the local branch below) so the
                    // stream pills' edges align with poster/play/badges.
                    horizontalPadding = bodyContentPad,
                )
            }
            state.core.capabilities.localStreamInfo && source != null -> {
                // Quality + audio (read-only, probed) share a single badge row
                // with the local subtitle pill, matching the remote section's
                // 3-pill layout. The pill always renders (OFF when the manifest
                // advertises no bundled subtitles); it is only interactive when
                // a list is passed.
                LocalMediaInfoSection(
                    mediaStreams = source.mediaStreams,
                    container = source.container,
                    subtitles = if (state.core.capabilities.localSubtitleSelection) state.core.localSubtitles else emptyList(),
                    selectedSubtitleIndex = state.core.selectedLocalSubtitleIndex,
                    onSelectSubtitle = callbacks.playback.onSelectLocalSubtitle,
                    horizontalPadding = bodyContentPad,
                )
            }
            state.core.capabilities.localSubtitleSelection -> {
                LocalSubtitlePicker(
                    subtitles = state.core.localSubtitles,
                    selectedIndex = state.core.selectedLocalSubtitleIndex,
                    onSelect = callbacks.playback.onSelectLocalSubtitle,
                    modifier = Modifier.padding(horizontal = bodyContentPad),
                )
            }
        }
    }
}

// ── Overview (delayIndex 3) ───────────────────────────────────────────────

@Composable
internal fun DetailOverviewSection(
    delayIndex: Int,
    state: DetailContentState,
    callbacks: DetailContentCallbacks,
    detail: MediaDetail,
    item: MediaItem,
    bodyContentPad: Dp,
    tier2Compact: Boolean = false,
) {
    // External-link chips — the server's externalUrls first, then
    // TMDB/IMDb constructed from the provider ids, deduped by host so
    // a server-sourced entry outranks its constructed twin. The whole
    // row hides when the merged list is empty, when the origin is
    // LOCAL (offline detail: nothing reachable to open) or when the
    // show_external_links preference is off. Shown after the media description.
    val tmdbLinkLabel = stringResource(Res.string.detail_link_tmdb)
    val imdbLinkLabel = stringResource(Res.string.detail_link_imdb)
    val letterboxdLinkLabel = stringResource(Res.string.detail_link_letterboxd)
    val simklLinkLabel = stringResource(Res.string.detail_link_simkl)
    // Memoized on exactly the inputs the merge reads (the SeasonsSection
    // note: collection keys, not the whole detail's data-class equality).
    val externalLinks = remember(
        detail.externalUrls,
        detail.providerIds,
        item.mediaType,
        tmdbLinkLabel,
        imdbLinkLabel,
        letterboxdLinkLabel,
        simklLinkLabel,
    ) {
        buildDetailExternalLinks(
            detail = detail,
            mediaType = if (item.mediaType == MediaType.MOVIE) "movie" else "tv",
            tmdbLabel = tmdbLinkLabel,
            imdbLabel = imdbLinkLabel,
            letterboxdLabel = letterboxdLinkLabel,
            simklLabel = simklLinkLabel,
        )
    }
    val showExternalLinks = detailExternalLinksVisible(
        showExternalLinks = state.preferences.showExternalLinks,
        origin = state.core.origin,
        links = externalLinks,
    )

    // Admin *arr status dropdown: admin-gated (canManageMetadata),
    // remote-only, and only on kinds with a title-status fold. The instance
    // list rides the enrichment-retained summary; rows load on first open.
    val arrSummary = state.core.arrServersSummary
    val arrKindServers = remember(arrSummary, item.mediaType) {
        when (item.mediaType) {
            MediaType.MOVIE -> arrSummary?.radarrServers.orEmpty()
            MediaType.SERIES, MediaType.EPISODE, MediaType.SEASON -> arrSummary?.sonarrServers.orEmpty()
            else -> emptyList()
        }
    }
    val showArrStatus = state.core.canManageMetadata &&
        state.core.capabilities.remoteDiscovery &&
        state.core.origin?.isLocal != true &&
        (arrKindServers.isNotEmpty() || state.core.bazarrBridgeServers.isNotEmpty())

    val overview = item.overview?.takeIf { it.isNotBlank() }
    // Tier-2 compact renders the header chip rows under the synopsis, so the
    // slot must also open when only chips exist.
    val showChips = tier2Compact && detailHeaderHasChips(state, detail, item)
    if (overview == null && !showExternalLinks && !showArrStatus && !showChips) return

    StaggeredDetailSection(visible = true, delayIndex = delayIndex) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = bodyContentPad),
        ) {
            if (overview != null) {
                FadingItem {
                    // F5: cap the overview so long synopses don't push everything
                    // below the fold, with a "Read more" toggle (the collapsed
                    // line count is the detail_overview_collapse_lines pref —
                    // the shipped value was 4).
                    ExpandableText(
                        text = overview,
                        collapsedMaxLines = state.preferences.overviewCollapseLines,
                        style = MaterialTheme.typography.bodyLarge.copy(
                            lineHeight = androidx.compose.ui.unit.TextUnit(24f, androidx.compose.ui.unit.TextUnitType.Sp),
                        ),
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f),
                    )
                }
            }
            if (showChips) {
                // Tier-2 compact: the header's chip rows live under the
                // synopsis (they shipped above Play, ahead of the synopsis).
                DetailHeaderChipsBlock(
                    state = state,
                    callbacks = callbacks,
                    detail = detail,
                    item = item,
                    compactChips = true,
                )
            }
            if (showExternalLinks) {
                if (overview != null || showChips) {
                    // After chip rows the demoted links row needs more air
                    // than after the synopsis paragraph, or it reads as a
                    // footnote trapped between the chips and the next heading.
                    Spacer(Modifier.height(if (showChips) 16.dp else 12.dp))
                }
                FadingItem {
                    DetailExternalLinksRow(
                        links = externalLinks,
                        arrangement = Arrangement.spacedBy(12.dp),
                        downloadProgressFraction = state.core.arrProgressFraction,
                        downloadTimeLeft = state.core.arrProgressTimeLeft,
                        demoteToText = tier2Compact,
                    )
                }
            }
            if (showArrStatus) {
                if (overview != null || showExternalLinks) {
                    Spacer(Modifier.height(12.dp))
                }
                FadingItem {
                    ArrStatusDropdownChip(
                        servers = arrKindServers,
                        rows = state.core.arrTitleStatusRows,
                        bazarrServers = state.core.bazarrBridgeServers,
                        onFirstOpen = { callbacks.arr.onLoadTitleStatus() },
                    )
                }
            }
        }
    }
}

// ── Chapters / Contents (delayIndex 4) ────────────────────────────────────

@Composable
internal fun DetailChaptersSection(
    delayIndex: Int,
    state: DetailContentState,
    callbacks: DetailContentCallbacks,
    detail: MediaDetail,
    item: MediaItem,
    bodyContentPad: Dp,
) {
    // ── Chapters / Contents ──
    // Books render the local TOC cache as a vertical, expandable list that
    // deep-links into the reader (href for EPUB, page for PDF); video keeps
    // the server chapter thumbnail row that resumes the player at the
    // chapter's start position (gated by capabilities.chapters so an item
    // without chapter data never offers a drill-in it can't fulfill).
    val book = state.core.late.book
    val showBookToc = item.mediaType == MediaType.BOOK && !book?.toc.isNullOrEmpty()
    StaggeredDetailSection(
        visible = showBookToc || (state.core.capabilities.chapters && detail.chapters.isNotEmpty()),
        delayIndex = delayIndex,
    ) {
        if (showBookToc) {
            FadingItem {
                BookTocSection(
                    toc = book?.toc.orEmpty(),
                    contentPadding = bodyContentPad,
                    onJump = { entry ->
                        callbacks.playback.onReadClick(item.id, entry.href, entry.page)
                    },
                )
            }
        } else {
            val chapters = detail.chapters
            if (chapters.isNotEmpty()) {
                Column {
                    FadingItem {
                        Text(
                            text = stringResource(Res.string.detail_section_chapters),
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = LocalThemeAppearance.current.typography.sectionTitleWeight),
                            modifier = Modifier
                                .padding(horizontal = bodyContentPad)
                                .semantics { heading() },
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    Spacer(Modifier.height(16.dp))
                    // ChapterInfo has no id and startPositionTicks isn't guaranteed
                    // unique — Jellyfin can emit duplicate positions (seen in the wild),
                    // which crashes LazyRow with a duplicate key. Pair each chapter with
                    // its list index so the key is collision-free. The index is already
                    // the stable identity used for /Images/Chapter/{index} lookups below.
                    // Memoized on [chapters] so the pair list is not re-allocated per
                    // recomposition (the SeasonsPresentation idiom).
                    val chapterPairs = remember(chapters) { chapters.mapIndexed { i, c -> i to c } }
                    TvFocusableItemRow(
                        items = chapterPairs,
                        key = { (index, chapter) -> "chapter_${index}_${chapter.startPositionTicks}" },
                        contentPadding = PaddingValues(horizontal = bodyContentPad),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) { _, (index, chapter), focusModifier ->
                        val chapterImageUrl = remember(item.id, index, chapter.imageTag) {
                            callbacks.artwork.getChapterImageUrl(item.id, index, chapter.imageTag)
                        }
                        val chapterClick = remember(chapter.startPositionTicks) {
                            { callbacks.playback.onPlayChapter(chapter.startPositionTicks) }
                        }
                        ChapterTile(
                            name = chapter.name,
                            imageUrl = chapterImageUrl,
                            timestamp = com.raulshma.jellyplay.core.ui.components.formatDurationFromTicks(
                                chapter.startPositionTicks,
                            ),
                            onClick = chapterClick,
                            // The detail_chapter_card_size pref (±20% over the
                            // shipped geometry — the enum carries the multiplier).
                            cardScale = state.preferences.chapterCardSize.scale,
                            modifier = focusModifier,
                        )
                    }
                }
            }
        }
    }
}

// ── Music (delayIndex 5) ──────────────────────────────────────────────────

@Composable
internal fun DetailAlbumTracksSection(
    delayIndex: Int,
    state: DetailContentState,
    callbacks: DetailContentCallbacks,
    item: MediaItem,
    bodyContentPad: Dp,
) {
    StaggeredDetailSection(
        visible = item.mediaType.isAudioType && state.core.albumTracks.isNotEmpty(),
        delayIndex = delayIndex,
    ) {
        Column(modifier = Modifier.padding(horizontal = bodyContentPad)) {
            FadingItem {
                Text(
                    text = stringResource(Res.string.detail_section_tracks),
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = LocalThemeAppearance.current.typography.sectionTitleWeight),
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.semantics { heading() },
                )
            }
            Spacer(Modifier.height(12.dp))
            Column(
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                state.core.albumTracks.forEachIndexed { index, track ->
                    val trackClick = remember(track.id) { { callbacks.navigation.onItemClick(track.id) } }
                    val trackPlayClick = remember(track.id, index) { { callbacks.playback.onPlayAlbumTrack(index); callbacks.navigation.onItemClick(track.id) } }
                    // Keyed on the item (not its id) so a tag change re-keys.
                    val trackImageUrl = remember(track) { callbacks.artwork.urls.poster(track) }
                    FadingItem {
                        AlbumTrackItem(
                            track = track,
                            index = index + 1,
                            imageUrl = trackImageUrl,
                            onClick = trackClick,
                            onPlayClick = trackPlayClick,
                        )
                    }
                }
            }
        }
    }
}

// ── Up Next card (delayIndex 6, ahead of seasons) ─────────────────────────

@Composable
internal fun DetailUpNextCardSection(
    delayIndex: Int,
    state: DetailContentState,
    callbacks: DetailContentCallbacks,
    bodyContentPad: Dp,
) {
    // The admission fold guarantees SERIES + a resolved target + the preference
    // on. The card captures the target it was composed with; a preference flip
    // or a resolved target change recomposes the whole slot before any tap can
    // land on it.
    val target = state.core.late.smartPlayTarget ?: return
    StaggeredDetailSection(visible = true, delayIndex = delayIndex) {
        Column(modifier = Modifier.padding(horizontal = bodyContentPad)) {
            UpNextSection(
                target = target,
                onPlayClick = {
                    val sourceId = null
                    callbacks.playback.onPlayClick(target.episode.id, sourceId, target.startPositionTicks)
                },
                onHideClick = callbacks.userData.onHideDetailUpNext,
            )
        }
    }
}

// ── Airing next (delayIndex 6, between up-next and seasons) ───────────

@Composable
internal fun DetailUpcomingEpisodesSection(
    delayIndex: Int,
    state: DetailContentState,
    callbacks: DetailContentCallbacks,
    bodyContentPad: Dp,
) {
    // Admission guarantees the strip has rows (and the preference on); the
    // empty gate here mirrors the sibling renderers' content check.
    val upcoming = state.core.late.upcomingEpisodes
    val adaptiveInfo = LocalAdaptiveInfo.current
    val isTv = LocalTvMode.current
    val isCompact = !isTv && adaptiveInfo.windowSizeClass == WindowSizeClass.Compact

    // The per-row bell rides the slot the upcoming slot reserved for it —
    // hidden outright on desktop (no notification stack) and
    // keyed to the strip's one shared per-series state.core.
    val bellVisible = showsSeriesNotifyBell(
        platformSupported = platformHasNotificationStack,
        mediaType = state.core.detail?.item?.mediaType,
    )
    val bellEnabledLabel = stringResource(Res.string.detail_option_stop_notify_new_episodes)
    val bellDisabledLabel = stringResource(Res.string.detail_option_notify_new_episodes)
    val bellContent: (@Composable () -> Unit)? = if (bellVisible) {
        {
            UpcomingEpisodeNotifyBell(
                enabled = state.core.seriesNotificationsEnabled,
                contentDescription = if (state.core.seriesNotificationsEnabled) {
                    bellEnabledLabel
                } else {
                    bellDisabledLabel
                },
                onClick = {
                    callbacks.userData.onToggleSeriesNotifications(
                        !state.core.seriesNotificationsEnabled,
                    )
                },
            )
        }
    } else {
        null
    }

    StaggeredDetailSection(visible = upcoming.isNotEmpty(), delayIndex = delayIndex) {
        Column {
            FadingItem {
                Text(
                    text = stringResource(Res.string.detail_section_airing_next),
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = LocalThemeAppearance.current.typography.sectionTitleWeight),
                    modifier = Modifier
                        .padding(horizontal = bodyContentPad)
                        .semantics { heading() },
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            Spacer(Modifier.height(if (isCompact) 12.dp else 16.dp))
            if (isCompact) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = bodyContentPad),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    upcoming.forEach { episode ->
                        val episodeClick = remember(episode.id) { { callbacks.navigation.onItemClick(episode.id) } }
                        // Keyed on the item (not its id) so a tag change re-keys.
                        val episodeImageUrl = remember(episode) { callbacks.artwork.urls.poster(episode) }
                        FadingItem {
                            UpcomingEpisodeCard(
                                episode = episode,
                                imageUrl = episodeImageUrl,
                                onClick = episodeClick,
                                trailingContent = bellContent,
                                isCompact = true,
                            )
                        }
                    }
                }
            } else {
                TvFocusableItemRow(
                    items = upcoming,
                    key = { "upcoming_${it.id}" },
                    contentPadding = PaddingValues(horizontal = bodyContentPad),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    onFocusedIndexChange = { index ->
                        upcoming.getOrNull(index)?.let(callbacks.screen.onFocusedMediaItem)
                    },
                ) { _, episode, focusModifier ->
                    val episodeClick = remember(episode.id) { { callbacks.navigation.onItemClick(episode.id) } }
                    // Keyed on the item (not its id) so a tag change re-keys.
                    val episodeImageUrl = remember(episode) { callbacks.artwork.urls.poster(episode) }
                    UpcomingEpisodeCard(
                        episode = episode,
                        imageUrl = episodeImageUrl,
                        onClick = episodeClick,
                        modifier = focusModifier,
                        trailingContent = bellContent,
                        isCompact = false,
                    )
                }
            }
        }
    }
}

// ── Seasons (delayIndex 6, after up-next) ─────────────────────────────────

@Composable
internal fun DetailSeasonsSection(
    delayIndex: Int,
    state: DetailContentState,
    callbacks: DetailContentCallbacks,
    item: MediaItem,
    isLocalOrigin: Boolean,
    bodyContentPad: Dp,
) {
    // Media-type membership is the admission fold's job (SEASONS admits only
    // SERIES/EPISODE/SEASON); what remains here is the content-presence half.
    val showSeasons = state.core.seasons.isNotEmpty()
    if (!showSeasons) return

    StaggeredDetailSection(visible = true, delayIndex = delayIndex) {
        CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
                // The section's presentation (skip-specials filter + hide-
                // thumbnails neutralization for a LOCAL origin, the downloaded-
                // episode three-way fold, the SEASON entry filter, the
                // current-item/current-season pair — see SeasonsPresentation)
                // folds once here. Memoized on exactly the inputs that feed it
                // so it is not recomputed (allocating a new Map + per-season
                // Lists) on every recomposition of this detail item
                // (scroll-driven FadingItem animations, sibling sections
                // animating).
                val presentation = remember(
                    state.core.seasons,
                    state.core.episodes,
                    state.preferences,
                    state.downloads.downloadedEpisodeIds,
                    state.core.assets,
                    item.id,
                    item.mediaType,
                    item.seasonId,
                    isLocalOrigin,
                ) {
                    SeasonsPresentation.from(state, item, isLocalOrigin)
                }
                // The section-level callback bundle: the screen-level seasons
                // bundle plus the episode interactions, which the screen
                // bundles express one level up (play dispatch, item
                // navigation, quick-action intake, per-episode delete).
                // Remembered on exactly the screen-level bundles its lambdas
                // capture (each of them remembered on stable keys upstream),
                // so sibling-section recompositions reuse the bundle instead
                // of rebuilding its ten lambdas.
                val sectionCallbacks = remember(
                    callbacks.seasons,
                    callbacks.playback,
                    callbacks.navigation,
                    callbacks.screen,
                    callbacks.download,
                ) {
                    SeasonsSectionCallbacks(
                        onSeasonSelected = callbacks.seasons.onSeasonSelected,
                        onSeasonPinned = callbacks.seasons.onSeasonPinned,
                        onEpisodesDescendingChange = callbacks.seasons.onEpisodesDescendingChange,
                        onCompactEpisodeListChange = callbacks.seasons.onCompactEpisodeListChange,
                        onMarkSeasonPlayed = callbacks.seasons.onMarkSeasonPlayed,
                        onMarkSeasonUnplayed = callbacks.seasons.onMarkSeasonUnplayed,
                        onEpisodePlayClick = { episode ->
                            val sourceId = null
                            val startPos = episode.playbackPositionTicks ?: 0L
                            callbacks.playback.onPlayClick(episode.id, sourceId, startPos)
                        },
                        onEpisodeDetailClick = { episode ->
                            callbacks.navigation.onItemClick(episode.id)
                        },
                        onEpisodeLongPress = callbacks.screen.onMediaQuickActions,
                        onFocusedEpisodeChange = callbacks.screen.onFocusedMediaItem,
                        onEpisodeDeleteClick = { episode -> callbacks.download.onDeleteEpisode(episode.id) },
                    )
                }
                SeasonsSection(
                    presentation = presentation,
                    seriesItem = item,
                    smartPlayTarget = state.core.late.smartPlayTarget,
                    fetchedSeasonIds = state.core.fetchedSeasonIds,
                    persistedSeasonId = state.persistedSeasonId,
                    urls = callbacks.artwork.urls,
                    callbacks = sectionCallbacks,
                    animeMarkers = state.core.late.animeMarkers,
                    seasonRatings = state.core.late.seasonRatings,
                )
            }
        }
    }

// ── Collection (delayIndex 7) ─────────────────────────────────────────────

@Composable
internal fun DetailCollectionItemsSection(
    delayIndex: Int,
    state: DetailContentState,
    callbacks: DetailContentCallbacks,
    bodyContentPad: Dp,
) {
    // COLLECTION membership is the admission fold's job; what remains here
    // is the content-presence half.
    val showCollection = state.core.late.collectionItems.isNotEmpty()
    if (!showCollection) return

    StaggeredDetailSection(visible = true, delayIndex = delayIndex) {
        Column {
            FadingItem {
                Text(
                    text = stringResource(Res.string.detail_section_items),
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = LocalThemeAppearance.current.typography.sectionTitleWeight),
                    modifier = Modifier
                        .padding(horizontal = bodyContentPad)
                        .semantics { heading() },
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            Spacer(Modifier.height(16.dp))
            TvFocusableItemRow(
                items = state.core.late.collectionItems,
                key = { "collection_${it.id}" },
                contentPadding = PaddingValues(horizontal = bodyContentPad),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                onFocusedIndexChange = { index ->
                    state.core.late.collectionItems.getOrNull(index)?.let(callbacks.screen.onFocusedMediaItem)
                },
            ) { _, collectionItem, focusModifier ->
                val collectionClick = remember(collectionItem.id) { { callbacks.navigation.onItemClick(collectionItem.id) } }
                val collectionProgress = collectionItem.progressFraction()
                // Keyed on the item (not its id) so a tag change re-keys.
                val collectionImageUrl = remember(collectionItem) { callbacks.artwork.urls.poster(collectionItem) }
                PosterCard(
                    item = collectionItem,
                    sharedElementKey = detailScopedSharedElementKey(state.itemId, "collection", collectionItem.id),
                    imageUrl = collectionImageUrl,
                    onClick = collectionClick,
                    showProgress = collectionProgress != null && collectionProgress > 0f,
                    progressPercent = collectionProgress ?: 0f,
                    modifier = focusModifier.width(160.dp),
                )
            }
        }
    }
}

// ── Playlist items (delayIndex 7) ─────────────────────────────────────────

@Composable
internal fun DetailPlaylistItemsSection(
    delayIndex: Int,
    state: DetailContentState,
    callbacks: DetailContentCallbacks,
    bodyContentPad: Dp,
) {
    val playlistState = state.core.playlistState
    val entries = playlistState.entries
    val canEdit = state.core.capabilities.remoteDiscovery
    // The saved entry list loads for the offline copy too (the entries role
    // picks the read by origin), so the offline notice is only for a playlist
    // whose entries cannot be read at all.
    val isLocal = state.core.origin?.isLocal == true
    val isTv = LocalTvMode.current
    // The downloaded-id FLOW local is collected here, at the section: only
    // the rows read which entries are on the device (marker + row verbs).
    val downloadedItemIdsFlow = LocalDownloadedItemIds.current
    val downloadedItemIds by remember(downloadedItemIdsFlow) {
        downloadedItemIdsFlow ?: MutableStateFlow(emptySet())
    }.collectAsStateWithLifecycle(initialValue = emptySet())
    var activeMenuRowKey by remember { mutableStateOf<String?>(null) }

    StaggeredDetailSection(visible = true, delayIndex = delayIndex) {
        Column(modifier = Modifier.padding(horizontal = bodyContentPad)) {
            FadingItem {
                Text(
                    text = stringResource(Res.string.detail_section_items),
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = LocalThemeAppearance.current.typography.sectionTitleWeight),
                    modifier = Modifier.semantics { heading() },
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            Spacer(Modifier.height(12.dp))
            when {
                !canEdit && !isLocal -> {
                    Text(
                        text = stringResource(Res.string.detail_playlist_offline),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                playlistState.phase is PlaylistEntriesPhase.Loading && entries.isEmpty() -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 24.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        JellyPlayLoadingIndicator(color = MaterialTheme.colorScheme.primary)
                    }
                }
                playlistState.phase is PlaylistEntriesPhase.Failed && entries.isEmpty() -> {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = playlistState.phase.message ?: stringResource(Res.string.detail_playlist_load_failed),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error,
                        )
                        OutlinedButton(onClick = callbacks.playlist.onRetry) {
                            Text(stringResource(CoreUiRes.string.core_retry))
                        }
                    }
                }
                entries.isEmpty() -> {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = stringResource(Res.string.detail_playlist_empty),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = stringResource(Res.string.detail_playlist_empty_hint),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                else -> {
                    // Drag reorder (touch/desktop): the shared reorderable
                    // holder's mirror gives instant feedback, and ONE
                    // onMoveEntry fires at drag end — the dragged row's index
                    // at gesture start → its final index — riding the same
                    // optimistic move the row ⋮ Move up/down dispatches. TV
                    // keeps those menu moves as its only reorder path.
                    var dragStart by remember { mutableStateOf<PlaylistEditSelection?>(null) }
                    val latestOnMoveEntry by rememberUpdatedState(callbacks.playlist.onMoveEntry)
                    val reorder = rememberReorderableOrderedList(
                        storedOrder = entries,
                        onPersist = { finalOrder ->
                            val start = dragStart
                            if (start != null) {
                                val toIndex = finalOrder.destinationIndexFor(start)
                                if (toIndex != null && start.index != toIndex) latestOnMoveEntry(start, toIndex)
                            }
                        },
                    )
                    val canDragList = canEdit && playlistState.snapshotEditBlock == null && !isTv && entries.size > 1
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        reorder.items.forEachIndexed { index, entry ->
                            val imageUrl = remember(entry.item) { callbacks.artwork.urls.poster(entry.item, maxWidth = 300) }
                            val onRowClick = remember(entry.item.id) { { callbacks.navigation.onItemClick(entry.item.id) } }
                            val onPlayClick = remember(index) { { callbacks.playlist.onPlayEntry(index) } }
                            val rowBlock = playlistState.editBlock(index)
                            val selection = playlistState.editSelection(index)
                            val canEditRow = canEdit && rowBlock == null && selection != null
                            val editBlockedNote = if (
                                canEdit && (rowBlock == PlaylistEditBlockReason.MissingToken ||
                                    rowBlock == PlaylistEditBlockReason.SharedToken)
                            ) {
                                stringResource(Res.string.detail_playlist_entry_not_editable)
                            } else {
                                null
                            }
                            // Keyed per ROW, never on the entry token alone: the token is the
                            // item id, so two copies of one item share it and would open both
                            // menus at once. Every menu item dismisses before acting, so the
                            // index cannot go stale under an open menu.
                            val rowKey = "${entry.item.id}:$index"
                            // The offline copy lists every saved entry, downloaded
                            // or not; one without a download is shown but inert.
                            val isDownloaded = entry.item.id in downloadedItemIds
                            val isUnavailableOffline = isLocal && !isDownloaded
                            PlaylistEntryRow(
                                entry = entry,
                                index = index + 1,
                                imageUrl = imageUrl,
                                isDownloaded = isDownloaded,
                                isUnavailableOffline = isUnavailableOffline,
                                isPlayable = !isUnavailableOffline &&
                                    (entry.item.mediaType.isVideoType || entry.item.mediaType.isAudioType),
                                canMoveUp = canEditRow && index > 0,
                                canMoveDown = canEditRow && index < entries.lastIndex,
                                canRemove = canEditRow,
                                editBlockedNote = editBlockedNote,
                                onDownload = if (isDownloaded || isLocal) null else {
                                    { callbacks.playlist.onDownloadEntry(entry) }
                                },
                                onDeleteDownload = if (isDownloaded) {
                                    { callbacks.playlist.onDeleteEntryDownload(entry) }
                                } else null,
                                onMeasure = if (canDragList) {
                                    { reorder.recordHeight(entry, it) }
                                } else {
                                    null
                                },
                                drag = if (canDragList && canEditRow && selection != null) {
                                    PlaylistRowDrag(
                                        // The holder's visual item (held through the
                                        // drop-settle), not dragStart: the lift must
                                        // outlive the persist bookkeeping below.
                                        isDragging = reorder.draggingItem == entry,
                                        anyDragActive = reorder.draggingItem != null,
                                        dragTranslationY = { reorder.dragTranslation.value },
                                        dragLiftProgress = { reorder.dragLift.value },
                                        onDragStart = {
                                            dragStart = selection
                                            reorder.onDragStart(entry)
                                        },
                                        onDrag = { delta -> reorder.onDrag(entry, delta) },
                                        onDragEnd = {
                                            // The holder persists INSIDE onDragEnd (reading dragStart)…
                                            reorder.onDragEnd()
                                            // …so the context clears only after the move was emitted.
                                            dragStart = null
                                        },
                                    )
                                } else {
                                    null
                                },
                                menuExpanded = activeMenuRowKey == rowKey,
                                onOpenMenu = { activeMenuRowKey = rowKey },
                                onDismissMenu = { if (activeMenuRowKey == rowKey) activeMenuRowKey = null },
                                onClick = onRowClick,
                                onPlayClick = onPlayClick,
                                onMoveUp = { selection?.let { callbacks.playlist.onMoveUp(it) } },
                                onMoveDown = { selection?.let { callbacks.playlist.onMoveDown(it) } },
                                onRemove = { selection?.let { callbacks.playlist.onRemoveEntry(it) } },
                            )
                        }
                        if (playlistState.hasMore) {
                            Spacer(Modifier.height(6.dp))
                            if (playlistState.phase is PlaylistEntriesPhase.Failed) {
                                // A page failed mid-sweep: the rows that landed
                                // stay, and the retry re-sweeps the list.
                                OutlinedButton(
                                    onClick = callbacks.playlist.onRetry,
                                    modifier = Modifier.align(Alignment.CenterHorizontally),
                                ) {
                                    Text(stringResource(Res.string.detail_playlist_load_rest_failed))
                                }
                            } else {
                                // The sweep is still reading pages.
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 8.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    JellyPlayLoadingIndicator(color = MaterialTheme.colorScheme.primary)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** The row's drag-reorder wiring (touch/desktop); null keeps the row drag-free. */
private data class PlaylistRowDrag(
    val isDragging: Boolean,
    val anyDragActive: Boolean,
    val dragTranslationY: () -> Float,
    val dragLiftProgress: () -> Float,
    val onDragStart: () -> Unit,
    val onDrag: (deltaY: Float) -> Boolean,
    val onDragEnd: () -> Unit,
)

@Composable
private fun PlaylistEntryRow(
    entry: PlaylistEntry,
    index: Int,
    imageUrl: String,
    /** The entry's item is on the device — the marker, and what offers the row's delete. */
    isDownloaded: Boolean,
    /**
     * The offline copy lists an entry whose item is NOT on the device: it
     * reads "Not downloaded" and takes no action — no detail, play or menu.
     */
    isUnavailableOffline: Boolean,
    isPlayable: Boolean,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    canRemove: Boolean,
    /** Short explanation for a row whose edit token is missing or shared. */
    editBlockedNote: String?,
    // Non-null adds that verb to the row's ⋮ menu.
    onDownload: (() -> Unit)?,
    onDeleteDownload: (() -> Unit)?,
    /** The reorderable holder's height record (drag lists only). */
    onMeasure: ((heightPx: Int) -> Unit)?,
    drag: PlaylistRowDrag?,
    menuExpanded: Boolean,
    onOpenMenu: () -> Unit,
    onDismissMenu: () -> Unit,
    onClick: () -> Unit,
    onPlayClick: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onRemove: () -> Unit,
) {
    val item = entry.item
    val interactionSource = remember { MutableInteractionSource() }
    val rowFocusState = rememberTvFocusState(focusedScale = AnimationTokens.TvFocusScaleControl)
    val playFocusState = rememberTvFocusState(focusedScale = AnimationTokens.TvFocusScaleTransport)
    val menuFocusState = rememberTvFocusState(focusedScale = AnimationTokens.TvFocusScaleTransport)
    // The gesture wiring rides ReorderDragHandle's own updated-state mirror
    // (core:ui reorder): the pointerInput is keyed once, so a closure captured
    // at first composition would address a dead drag context.
    val hasMenuActions = canMoveUp || canMoveDown || canRemove || onDownload != null || onDeleteDownload != null
    val progress = item.progressFraction()
    val subtitle = if (isUnavailableOffline) {
        stringResource(Res.string.detail_playlist_entry_not_downloaded)
    } else {
        remember(item) { formatPlaylistEntrySubtitle(item) }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (isUnavailableOffline) 0.6f else 1f)
            .then(if (onMeasure != null) Modifier.onSizeChanged { onMeasure(it.height) } else Modifier)
            // The drag lift (finger-tracked translation, scale, shadow,
            // sibling dim) — owned by the reorder holder, read in draw phase.
            .then(
                if (drag != null) {
                    Modifier.reorderDragVisual(
                        isActive = drag.isDragging,
                        anyActive = drag.anyDragActive,
                        dragTranslationY = drag.dragTranslationY,
                        dragLift = drag.dragLiftProgress,
                        shadowShape = ShapeCache.smooth12,
                    )
                } else {
                    Modifier
                },
            )
            .clip(ShapeCache.smooth12)
            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.04f))
            .then(rowFocusState.focusModifier)
            .then(Modifier.tvFocusIndicator(rowFocusState, ShapeCache.smooth12))
            .combinedClickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = !isUnavailableOffline,
                onClick = onClick,
                onLongClick = { if (hasMenuActions) onOpenMenu() },
            )
            .padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "$index",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(24.dp),
        )

        Box(
            modifier = Modifier
                .size(width = 48.dp, height = 64.dp)
                .clip(ShapeCache.smooth8)
                .background(MaterialTheme.colorScheme.surfaceVariant),
        ) {
            if (imageUrl.isNotEmpty()) {
                MediaImage(
                    url = imageUrl,
                    contentDescription = item.name,
                    blurHash = item.blurHashes.primary,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                    size = coil3.size.Size(144, 192),
                )
            }
            if (progress != null && progress > 0f && !item.isPlayed) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth(progress)
                        .height(3.dp)
                        .background(MaterialTheme.colorScheme.primary),
                )
            }
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = item.name,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (item.isPlayed) {
                    Icon(
                        Tabler.Outline.Check,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(14.dp),
                    )
                }
                if (isDownloaded) {
                    Icon(
                        Tabler.Outline.Download,
                        contentDescription = stringResource(CoreUiRes.string.core_ui_downloaded),
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(14.dp),
                    )
                }
            }
            if (subtitle.isNotBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            item.runTimeTicks?.takeIf { it > 0L }?.let { ticks ->
                Text(
                    text = formatDurationMs(ticks / 10_000),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                )
            }
            if (editBlockedNote != null) {
                Text(
                    text = editBlockedNote,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        if (isPlayable) {
            IconButton(
                onClick = onPlayClick,
                modifier = Modifier
                    .then(playFocusState.focusModifier)
                    .tvFocusIndicator(playFocusState, CircleShape),
            ) {
                Icon(
                    Tabler.Outline.PlayerPlay,
                    contentDescription = stringResource(Res.string.detail_cd_episode_play),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        // The long-press drag handle (touch reorder) — the shared core:ui
        // handle (pickup/drop haptics, swap ticks, updated-state wiring).
        if (drag != null) {
            ReorderDragHandle(
                contentDescription = stringResource(Res.string.detail_playlist_reorder_handle),
                isDragging = drag.isDragging,
                onDragStart = drag.onDragStart,
                onDrag = drag.onDrag,
                onDragEnd = drag.onDragEnd,
            )
        }

        if (hasMenuActions) {
            Box {
                IconButton(
                    onClick = onOpenMenu,
                    modifier = Modifier
                        .then(menuFocusState.focusModifier)
                        .tvFocusIndicator(menuFocusState, CircleShape),
                ) {
                    Icon(
                        Tabler.Outline.DotsVertical,
                        contentDescription = stringResource(Res.string.detail_playlist_more_options),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = onDismissMenu,
                ) {
                    if (canMoveUp) {
                        DropdownMenuItem(
                            text = { Text(stringResource(Res.string.detail_playlist_move_up)) },
                            leadingIcon = { Icon(Tabler.Outline.ArrowUp, contentDescription = null) },
                            onClick = {
                                onDismissMenu()
                                onMoveUp()
                            },
                        )
                    }
                    if (canMoveDown) {
                        DropdownMenuItem(
                            text = { Text(stringResource(Res.string.detail_playlist_move_down)) },
                            leadingIcon = { Icon(Tabler.Outline.ArrowDown, contentDescription = null) },
                            onClick = {
                                onDismissMenu()
                                onMoveDown()
                            },
                        )
                    }
                    onDownload?.let { download ->
                        DropdownMenuItem(
                            text = { Text(stringResource(Res.string.detail_option_download)) },
                            leadingIcon = { Icon(Tabler.Outline.Download, contentDescription = null) },
                            onClick = {
                                onDismissMenu()
                                download()
                            },
                        )
                    }
                    onDeleteDownload?.let { deleteDownload ->
                        DropdownMenuItem(
                            text = { Text(stringResource(Res.string.detail_delete_download_title)) },
                            leadingIcon = { Icon(Tabler.Outline.Trash, contentDescription = null) },
                            onClick = {
                                onDismissMenu()
                                deleteDownload()
                            },
                        )
                    }
                    if (canRemove) {
                        DropdownMenuItem(
                            text = {
                                Text(
                                    stringResource(Res.string.detail_playlist_remove),
                                    color = MaterialTheme.colorScheme.error,
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    Tabler.Outline.Trash,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.error,
                                )
                            },
                            onClick = {
                                onDismissMenu()
                                onRemove()
                            },
                        )
                    }
                }
            }
        }
    }
}

internal fun formatPlaylistEntrySubtitle(item: MediaItem): String = when (item.mediaType) {
    MediaType.EPISODE -> {
        val code = buildString {
            item.seasonNumber?.let { append("S$it") }
            item.episodeNumber?.let {
                if (isNotEmpty()) append(" · ")
                append("E$it")
            }
        }
        listOfNotNull(code.takeIf { it.isNotBlank() }, item.seriesName).joinToString(" · ")
    }
    MediaType.AUDIO, MediaType.MUSIC -> {
        val artist = item.albumArtist ?: item.artistItems.firstOrNull()?.name
        listOfNotNull(artist, item.album).joinToString(" — ")
    }
    else -> item.year?.toString().orEmpty()
}

// ── Cast & crew (delayIndex 8) ────────────────────────────────────────────

/**
 * Media family's cast row. Deliberately NOT collapsed with the Seerr family's
 * `CastSection` (SeerrDetailScreen) despite the same-sounding name: this one
 * renders [PersonItem] over Jellyfin [PersonInfo] (person navigation, the
 * "see all" split, the OfflinePersonItem branch for local origins), while
 * Seerr renders TMDB profile avatars over `SeerrCastMember` with different
 * geometry — a collapse would change one family's UI. The genuinely shared
 * section vocabulary lives in commonMain (DetailSectionVocabulary.kt).
 */
@Composable
internal fun DetailCastSection(
    delayIndex: Int,
    state: DetailContentState,
    callbacks: DetailContentCallbacks,
    detail: MediaDetail,
    item: MediaItem,
    bodyContentPad: Dp,
) {
    val showCast = item.mediaType != MediaType.BOOK && detail.people.isNotEmpty()
    if (!showCast) return

    StaggeredDetailSection(visible = true, delayIndex = delayIndex) {
        Column {
                // "See all" appears only when the cast is large enough to hide
                // people behind the single row (the detail_cast_see_all_limit
                // pref — the shipped threshold was 12), and only for a
                // navigable (remote) origin — the Cast & Crew screen re-fetches
                // the full people list.
                val showSeeAllCast = detail.people.size > state.preferences.castSeeAllLimit &&
                    state.core.capabilities.personNavigation
                FadingItem {
                    androidx.compose.foundation.layout.Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = bodyContentPad),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stringResource(Res.string.detail_section_cast_crew),
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = LocalThemeAppearance.current.typography.sectionTitleWeight),
                            modifier = Modifier.semantics { heading() },
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        if (showSeeAllCast) {
                            val seeAllFocusState = rememberTvFocusState(focusedScale = AnimationTokens.TvFocusScaleButton)
                            Text(
                                text = stringResource(Res.string.detail_see_all),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier
                                    .clip(ShapeCache.smooth16)
                                    .then(seeAllFocusState.focusModifier)
                                    .then(Modifier.tvFocusIndicator(seeAllFocusState, ShapeCache.smooth16))
                                    .clickable { callbacks.navigation.onSeeAllCast() }
                                    .padding(horizontal = 8.dp, vertical = 4.dp),
                            )
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
                CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
                    // Cast rendering branches on capabilities.personNavigation:
                    //  - REMOTE (personNavigation true): existing PersonItem,
                    //    click -> onPersonClick, portrait via the resolver
                    //    (the person's own primary tag included).
                    //  - LOCAL (personNavigation false): OfflinePersonItem with
                    //    the on-disk cast portrait (assets.castImages[id])
                    //    preferred over the server URL fallback, NO click.
                    val personNavEnabled = state.core.capabilities.personNavigation
                    MediaTagPersonPrefetch(detail.people.map { it.id })
                    TvFocusableItemRow(
                        items = detail.people,
                        key = { "person_${it.id}" },
                        contentPadding = PaddingValues(horizontal = bodyContentPad),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                    ) { _, person, focusModifier ->
                        if (personNavEnabled) {
                            val personClick = remember(person.id) { { callbacks.navigation.onPersonClick(person.id) } }
                            // Keyed on the person (not the id) so a tag change re-keys.
                            val personImageUrl = remember(person) { callbacks.artwork.urls.personPortrait(person) }
                            PersonItem(
                                person = person,
                                imageUrl = personImageUrl,
                                onClick = personClick,
                                modifier = focusModifier,
                                density = state.preferences.castItemSize,
                            )
                        } else {
                            // Local portrait preferred, then server URL fallback.
                            val localPortrait = state.core.assets.castImages[person.id]
                            val personImageUrl = remember(person, localPortrait) {
                                localPortrait ?: callbacks.artwork.urls.personPortrait(person)
                            }
                            OfflinePersonItem(
                                person = person.toOfflinePersonInfo(),
                                imageUrl = personImageUrl,
                                modifier = focusModifier,
                                // No onClick — local persons have no server id to drill into.
                            )
                        }
                    }
                }
            }
    }
}

// ── More in this collection (delayIndex 10, ahead of the similar rows) ─

@Composable
internal fun DetailMoreInCollectionSection(
    delayIndex: Int,
    state: DetailContentState,
    callbacks: DetailContentCallbacks,
    bodyContentPad: Dp,
) {
    // The admission fold admits the slot only for VISIBLE rows (the
    // eye-hidden ones excluded), so the wrapper re-filters with the same
    // predicate — a hidden row never composes.
    val hidden = state.core.hiddenFranchiseCollections[state.itemId].orEmpty()
    val rows = state.core.late.franchiseCollections.filterNot { it.id in hidden }
    StaggeredDetailSection(visible = rows.isNotEmpty(), delayIndex = delayIndex) {
        Column(verticalArrangement = Arrangement.spacedBy(24.dp)) {
            rows.forEach { collection ->
                FranchiseCollectionRow(
                    parentId = state.itemId,
                    collection = collection,
                    bodyContentPad = bodyContentPad,
                    onPlayCollectionInOrder = callbacks.playback.onPlayCollectionInOrder,
                    onHideRow = { callbacks.userData.onHideFranchiseRow(collection.id) },
                    onSeeAll = {
                        callbacks.navigation.onNavigate(Route.CollectionDetail(collection.id))
                    },
                    onItemClick = callbacks.navigation.onItemClick,
                    onItemFocus = callbacks.screen.onFocusedMediaItem,
                    urls = callbacks.artwork.urls,
                )
            }
        }
    }
}

// ── More like this (delayIndex 10) ────────────────────────────────────────

@Composable
internal fun DetailMoreLikeThisSection(
    delayIndex: Int,
    state: DetailContentState,
    callbacks: DetailContentCallbacks,
    isLocalOrigin: Boolean,
    bodyContentPad: Dp,
) {
    StaggeredDetailSection(visible = true, delayIndex = delayIndex) {
        // A LOCAL origin has no server "similar" list, so it shows on-device
        // titles mined from the offline library (localRelatedItems) instead;
        // remote keeps the server-sourced relatedItems. Either way the row
        // renders identically — only the source + an "On-device" badge differ.
        val moreLikeThis = if (isLocalOrigin) state.core.late.localRelatedItems else state.core.late.relatedItems
        if (moreLikeThis.isNotEmpty()) {
            Column {
                FadingItem {
                    androidx.compose.foundation.layout.Row(
                        modifier = Modifier.padding(horizontal = bodyContentPad),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = stringResource(Res.string.detail_section_more_like_this),
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = LocalThemeAppearance.current.typography.sectionTitleWeight),
                            modifier = Modifier.semantics { heading() },
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        if (isLocalOrigin) {
                            Text(
                                text = stringResource(Res.string.detail_more_like_this_on_device),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier
                                    .clip(ShapeCache.smooth16)
                                    .background(MaterialTheme.colorScheme.surfaceVariant)
                                    .padding(horizontal = 8.dp, vertical = 2.dp),
                            )
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
                // Compute the card width once from the already-read adaptiveInfo
                // instead of re-reading LocalAdaptiveInfo.current inside each
                // visible item lambda (one CompositionLocal read per item).
                val adaptiveInfo = LocalAdaptiveInfo.current
                val relatedCardWidth = if (adaptiveInfo.windowSizeClass != WindowSizeClass.Compact) 200.dp else 160.dp
                TvFocusableItemRow(
                    items = moreLikeThis,
                    key = { "related_${it.id}" },
                    contentPadding = PaddingValues(horizontal = bodyContentPad),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    onFocusedIndexChange = { index ->
                        moreLikeThis.getOrNull(index)?.let(callbacks.screen.onFocusedMediaItem)
                    },
                ) { _, related, focusModifier ->
                    val relatedClick = remember(related.id) { { callbacks.navigation.onItemClick(related.id) } }
                    // Keyed on the item (not its id) so a tag change re-keys.
                    val relatedImageUrl = remember(related) { callbacks.artwork.urls.poster(related) }
                    PosterCard(
                        item = related,
                        sharedElementKey = detailScopedSharedElementKey(state.itemId, "related", related.id),
                        imageUrl = relatedImageUrl,
                        onClick = relatedClick,
                        modifier = focusModifier.width(relatedCardWidth),
                    )
                }
            }
        }
    }
}

// ── JellyPlay plugin sections (ADR 0010): ratings chips + scored similar ──

// (The PLUGIN_RATINGS row renders through PluginRatingsSectionModule — the
// detail section registry's batch-1 pilot; its renderer moved there verbatim.)

/**
 * Score rendering for a plugin rating chip: whole scores stay integers
 * ("86"), fractional ones keep exactly one decimal ("8.5") — mdblist mixes
 * 0–100 percent sources (RT/Metacritic/Trakt) with 0–10 star sources
 * (IMDb/TMDB/Letterboxd), and a uniform "%.1f" would pin a fake ".0" onto
 * every percentage.
 */
internal fun formatPluginScore(score: Double): String =
    if (score % 1.0 == 0.0) score.toLong().toString() else formatOneDecimal(score)

/**
 * The companion plugin's server-scored "More like this" row (ADR 0010):
 * mirrors [DetailMoreLikeThisSection]'s poster-row scaffolding exactly —
 * same geometry, same click/focus wiring — with the plugin's score-ordered
 * hydration in place of the stock list and a distinguishing source badge
 * beside the shared title. Replaces the stock row while non-empty (the
 * admission fold suppresses MORE_LIKE_THIS on hasPluginSimilar); empty
 * hydration falls back to the stock row.
 */
@Composable
internal fun DetailJellyPlaySimilarSection(
    delayIndex: Int,
    state: DetailContentState,
    callbacks: DetailContentCallbacks,
    bodyContentPad: Dp,
) {
    val similar = state.core.late.pluginSimilarItems
    StaggeredDetailSection(visible = similar.isNotEmpty(), delayIndex = delayIndex) {
        Column {
            FadingItem {
                androidx.compose.foundation.layout.Row(
                    modifier = Modifier.padding(horizontal = bodyContentPad),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = stringResource(Res.string.detail_section_more_like_this),
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = LocalThemeAppearance.current.typography.sectionTitleWeight),
                        modifier = Modifier.semantics { heading() },
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = stringResource(Res.string.jellyplay_det_similar_badge),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .clip(ShapeCache.smooth16)
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                            .padding(horizontal = 8.dp, vertical = 2.dp),
                    )
                }
            }
            Spacer(Modifier.height(16.dp))
            // Card width resolved once per slot (the DetailMoreLikeThisSection note).
            val adaptiveInfo = LocalAdaptiveInfo.current
            val similarCardWidth = if (adaptiveInfo.windowSizeClass != WindowSizeClass.Compact) 200.dp else 160.dp
            TvFocusableItemRow(
                items = similar,
                key = { "plugin_sim_${it.id}" },
                contentPadding = PaddingValues(horizontal = bodyContentPad),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                onFocusedIndexChange = { index ->
                    similar.getOrNull(index)?.let(callbacks.screen.onFocusedMediaItem)
                },
            ) { _, similarItem, focusModifier ->
                val similarClick = remember(similarItem.id) { { callbacks.navigation.onItemClick(similarItem.id) } }
                // Keyed on the item (not its id) so a tag change re-keys.
                val similarImageUrl = remember(similarItem) { callbacks.artwork.urls.poster(similarItem) }
                PosterCard(
                    item = similarItem,
                    sharedElementKey = detailScopedSharedElementKey(state.itemId, "similar", similarItem.id),
                    imageUrl = similarImageUrl,
                    onClick = similarClick,
                    modifier = focusModifier.width(similarCardWidth),
                )
            }
        }
    }
}

// ── Seerr rows (delayIndex 11 / 12) ───────────────────────────────────────

@Composable
internal fun DetailSeerrRowSection(
    delayIndex: Int,
    titleRes: StringResource,
    items: List<SeerrSearchItem>,
    keyPrefix: String,
    contentType: String,
    callbacks: DetailContentCallbacks,
) {
    StaggeredDetailSection(visible = true, delayIndex = delayIndex) {
        SeerrItemsRow(
            title = stringResource(titleRes),
            keyPrefix = keyPrefix,
            contentType = contentType,
            items = items,
            onSeerrRequest = callbacks.seerr.onSeerrRequest,
            onNavigate = callbacks.navigation.onNavigate,
        )
    }
}

/**
 * The Seerr load-failure row at the very bottom of the body (declared last
 * in the section registry): a warning-sign disc beside the section title
 * and the failure's own message, so a connected-but-failing Seerr explains
 * itself instead of its sections silently vanishing. Rendered only when
 * [DetailLateEnrichments.seerrSectionError] carries a message (the module's
 * admission re-checks the connected gate).
 */
@Composable
internal fun DetailSeerrSectionErrorSection(
    delayIndex: Int,
    state: DetailContentState,
    bodyContentPad: Dp,
) {
    val error = state.core.late.seerrSectionError ?: return
    StaggeredDetailSection(visible = true, delayIndex = delayIndex) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = bodyContentPad, vertical = 8.dp)
                .clip(ShapeCache.smooth12)
                .background(MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.35f))
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.errorContainer),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Tabler.Outline.AlertTriangle,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.size(18.dp),
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(Res.string.detail_seerr_section_error_title),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = error,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

// ── Special features / extras (delayIndex 13) ─────────────────────────────

@Composable
internal fun DetailSpecialFeaturesSection(
    delayIndex: Int,
    state: DetailContentState,
    callbacks: DetailContentCallbacks,
    bodyContentPad: Dp,
) {
    // ── Special Features / Extras ──
    // Featurettes, deleted scenes, interviews, etc. attached server-side via
    // Jellyfin's /Items/{id}/SpecialFeatures. Rendered as a tappable poster row
    // (matching "More like this") so an extra plays in the video player on tap.
    // Remote-only: the fetch is gated by capabilities.remoteDiscovery (see
    // triggerRemoteSideEffects), and an empty list hides the section entirely.
    StaggeredDetailSection(
        visible = state.core.capabilities.remoteDiscovery && state.core.late.specialFeatures.isNotEmpty(),
        delayIndex = delayIndex,
    ) {
        val extras = state.core.late.specialFeatures
        Column {
            FadingItem {
                Text(
                    text = stringResource(Res.string.detail_section_special_features),
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = LocalThemeAppearance.current.typography.sectionTitleWeight),
                    modifier = Modifier
                        .padding(horizontal = bodyContentPad)
                        .semantics { heading() },
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            Spacer(Modifier.height(16.dp))
            // Compute the card width once from the already-read adaptiveInfo
            // instead of re-reading LocalAdaptiveInfo.current inside each
            // visible item lambda (one CompositionLocal read per item).
            val adaptiveInfo = LocalAdaptiveInfo.current
            val extraCardWidth = if (adaptiveInfo.windowSizeClass != WindowSizeClass.Compact) 200.dp else 160.dp
            TvFocusableItemRow(
                items = extras,
                key = { "extra_${it.id}" },
                contentPadding = PaddingValues(horizontal = bodyContentPad),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                onFocusedIndexChange = { index ->
                    extras.getOrNull(index)?.let(callbacks.screen.onFocusedMediaItem)
                },
            ) { _, extra, focusModifier ->
                val extraClick = remember(extra.id) { { callbacks.playback.onPlayExtra(extra) } }
                // Keyed on the item (not its id) so a tag change re-keys.
                val extraImageUrl = remember(extra) { callbacks.artwork.urls.poster(extra) }
                PosterCard(
                    item = extra,
                    imageUrl = extraImageUrl,
                    onClick = extraClick,
                    modifier = focusModifier.width(extraCardWidth),
                )
            }
        }
    }
}

// ── Download footer (delayIndex 15) ───────────────────────────────────────

@Composable
internal fun DetailDownloadFooterSection(
    delayIndex: Int,
    state: DetailContentState,
    callbacks: DetailContentCallbacks,
    item: MediaItem,
    bodyContentPad: Dp,
) {
    // ── Download info card + freshness banner ──
    // Rendered for a snapshot with an attached download (remote-with-download
    // OR local origin). Gated so a plain remote-no-download item never shows
    // it. Placed at the end of the body so it reads as a footer below all
    // content sections (delayIndex 15 = one past the last content section,
    // so the footer is the final step of the entrance stagger). The
    // seriesAggregate-only local series (no per-item download) is handled
    // by the header above; this card is per-item.
    val attachedDownload = state.core.detailContext?.download
    StaggeredDetailSection(visible = true, delayIndex = delayIndex) {
        Column(modifier = Modifier.padding(horizontal = bodyContentPad)) {
            // Freshness banner: surfaces a server-detected update or a media-file
            // change that needs a full re-download. Tappable -> opens the resync
            // sheet. Hidden when there's nothing to act on.
            SyncUpdateBanner(
                syncState = state.core.detailContext?.syncState,
                resyncState = state.resyncState,
                onClick = callbacks.download.onOpenResync,
            )
            DownloadInfoCard(
                download = attachedDownload,
                item = item,
                onClick = callbacks.download.onOpenDownloadDetails,
            )
        }
    }
}

/** Chapter thumbnail tile for the video chapter row (slot 4's video variant). */
@Composable
private fun ChapterTile(
    name: String,
    imageUrl: String,
    timestamp: String,
    onClick: () -> Unit,
    /**
     * The detail_chapter_card_size pref's multiplier over the shipped fixed
     * geometry (180 dp card / 104 dp thumbnail): COMPACT 0.8, DEFAULT 1.0,
     * LARGE 1.2 (±20%).
     */
    cardScale: Float = 1f,
    modifier: Modifier = Modifier,
) {
    val focusState = rememberTvFocusState(focusedScale = AnimationTokens.TvFocusScaleCard)
    Column(
        modifier = modifier
            .width((180 * cardScale).dp)
            .then(focusState.focusModifier)
            .then(Modifier.tvFocusIndicator(focusState, ShapeCache.smooth12))
            .clickable(onClick = onClick),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            modifier = Modifier
                .height((104 * cardScale).dp)
                .fillMaxWidth()
                .clip(ShapeCache.smooth12)
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            if (imageUrl.isNotEmpty()) {
                MediaImage(
                    url = imageUrl,
                    contentDescription = name,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                )
            } else {
                Icon(
                    Tabler.Outline.PlayerPlay,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Text(
            text = name,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = timestamp,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
        )
    }
}

/** DTDD severity chip colors (red ≥90%, orange 75–89%, yellow 50–74%, neutral below). */
@Composable
private fun dtddSeverityColors(severity: com.raulshma.jellyplay.core.model.DtddSeverity): Pair<Color, Color> = when (severity) {
    com.raulshma.jellyplay.core.model.DtddSeverity.RED -> Color(0xFFB3261E).copy(alpha = 0.88f) to Color.White
    com.raulshma.jellyplay.core.model.DtddSeverity.ORANGE -> Color(0xFFE65100).copy(alpha = 0.88f) to Color.White
    com.raulshma.jellyplay.core.model.DtddSeverity.YELLOW -> Color(0xFFF9A825).copy(alpha = 0.88f) to Color.Black
    com.raulshma.jellyplay.core.model.DtddSeverity.NEUTRAL ->
        MaterialTheme.colorScheme.onSurface.copy(alpha = 0.15f) to MaterialTheme.colorScheme.onSurface.copy(alpha = 0.95f)
}

/**
 * Tracked-triggers picker: searchable catalog multi-select
 * persisting topic names to the library slice immediately on toggle.
 */
@Composable
private fun DtddTrackedTriggersDialog(
    tracked: List<String>,
    onDismiss: () -> Unit,
) {
    val libraryStore: com.raulshma.jellyplay.core.datastore.library.LibraryStore = koinInject()
    val dtddRoutes: com.raulshma.jellyplay.core.network.api.JellyPlayDtddRoutes = koinInject()
    val scope = rememberCoroutineScope()
    var catalog by remember { mutableStateOf<List<com.raulshma.jellyplay.core.model.DtddCatalogTopic>>(emptyList()) }
    var query by remember { mutableStateOf("") }
    var selected by remember(tracked) { mutableStateOf(tracked.toSet()) }

    LaunchedEffect(Unit) {
        catalog = dtddRoutes.getDtddCatalog().getOrNull().orEmpty()
    }

    val filtered = remember(catalog, query) {
        if (query.isBlank()) catalog else catalog.filter {
            it.name.contains(query, ignoreCase = true) || it.category.contains(query, ignoreCase = true)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.detail_dtdd_track_triggers)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    label = { Text(stringResource(Res.string.detail_dtdd_search_topics)) },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                )
                LazyColumn(modifier = Modifier.height(320.dp).fillMaxWidth()) {
                    items(filtered, key = { it.id }) { topic ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    val next = if (topic.name in selected) {
                                        selected - topic.name
                                    } else {
                                        selected + topic.name
                                    }
                                    selected = next
                                    scope.launch { libraryStore.setDtddTrackedTriggers(next.sorted()) }
                                }
                                .padding(vertical = 4.dp),
                        ) {
                            Checkbox(checked = topic.name in selected, onCheckedChange = null)
                            Column {
                                Text(topic.name, style = MaterialTheme.typography.bodyMedium)
                                if (topic.category.isNotBlank()) {
                                    Text(
                                        text = topic.category,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(Res.string.detail_dtdd_done))
            }
        },
    )
}

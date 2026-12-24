package com.raulshma.jellyplay.core.ui.components.cards

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.raulshma.jellyplay.core.designsystem.theme.StatusColors
import com.raulshma.jellyplay.core.designsystem.theme.isLightColor
import com.raulshma.jellyplay.core.model.MediaCardSurface
import com.raulshma.jellyplay.core.model.MediaItem
import com.raulshma.jellyplay.core.model.MediaTagAnchor
import com.raulshma.jellyplay.core.model.MediaTagChip
import com.raulshma.jellyplay.core.model.MediaTagConfig
import com.raulshma.jellyplay.core.model.MediaTagDensity
import com.raulshma.jellyplay.core.model.MediaTagEntry
import com.raulshma.jellyplay.core.model.MediaTagGroup
import com.raulshma.jellyplay.core.model.MediaTagLayout
import com.raulshma.jellyplay.core.model.MediaTagSpacing
import com.raulshma.jellyplay.core.model.MediaTagTone
import com.raulshma.jellyplay.core.model.MediaType
import com.raulshma.jellyplay.core.model.effectiveFor
import com.raulshma.jellyplay.core.model.localMediaTagEntry
import com.raulshma.jellyplay.core.model.mediaTagChips
import com.raulshma.jellyplay.core.model.mediaTagKey
import com.raulshma.jellyplay.core.model.wallNowMillis
import com.raulshma.jellyplay.core.ui.components.GlassBadge
import com.raulshma.jellyplay.core.ui.components.LocalMediaTags
import com.raulshma.jellyplay.core.ui.components.MediaTagHostState
import com.raulshma.jellyplay.core.ui.components.ParentalRatingPalette
import com.raulshma.jellyplay.core.ui.components.rememberDominantColor

/**
 * The extended-media-tags overlay: renders [mediaTagChips] for
 * one card under the user's resolved layout. Reads are synchronous against
 * the hoisted [LocalMediaTags] snapshot (server entry or local fallback) —
 * zero per-card effects; the only effectful path is the opt-in artwork
 * color extraction (preset-gated dominant-color read).
 *
 * Layouts: CORNERS (anchored column, the caller's modifier aligns it),
 * BANDS (top+bottom gradient bars; the caller passes a fill modifier),
 * CAPTION (strip along the bottom edge), SUMMARY (the single priority
 * pill), MINIMAL (group dot cluster + corner score).
 */
@Composable
fun MediaTagOverlay(
    item: MediaItem,
    modifier: Modifier = Modifier,
    surface: MediaCardSurface = MediaCardSurface.GRID,
    imageUrl: String? = null,
    /**
     * True on hosts whose card chrome already renders the community rating
     * (the ★ pill on poster/wide cards): the tag list then drops its
     * duplicate plain-number score chip (V-01).
     */
    dedupeCommunityRating: Boolean = false,
) {
    val host = LocalMediaTags.current
    val entry = host.entryFor(item)
    val chips = remember(item.id, entry?.revision, host.config, host.transcodeVerdicts, surface, dedupeCommunityRating) {
        host.chipsFor(item, surface, dedupeCommunityRating)
    }
    if (chips.isEmpty()) return

    val config = host.config.effectiveFor(entry, item)
    val layout = mediaTagLayoutFor(config, item, surface)
    val baseDensity = LocalDensity.current
    val scale = config.scalePercent.coerceIn(50, 200) / 100f
    CompositionLocalProvider(
        LocalDensity provides Density(baseDensity.density, baseDensity.fontScale * scale),
    ) {
        when (layout) {
            MediaTagLayout.CORNERS -> Column(
                verticalArrangement = Arrangement.spacedBy(spacingDp(config.spacing)),
                modifier = modifier,
            ) {
                // Bounded corner tower (V-02): the priority-ordered head of
                // the list wins; the tail (status/custom chips) yields before
                // the stack buries faces and poster logos.
                chips.take(CORNERS_CHIP_CAP).forEach { chip -> MediaTagChipView(chip, config.density) }
            }

            MediaTagLayout.BANDS -> {
                val tint = artworkTint(item, entry, config, imageUrl)
                Box(modifier = modifier.fillMaxSize()) {
                    MediaTagBand(
                        chips = chips.take(BAND_CHIP_CAP),
                        density = config.density,
                        tint = tint,
                        modifier = Modifier.align(Alignment.TopCenter),
                        top = true,
                    )
                    if (chips.size > BAND_CHIP_CAP) {
                        MediaTagBand(
                            chips = chips.drop(BAND_CHIP_CAP).take(BAND_CHIP_CAP),
                            density = config.density,
                            tint = tint,
                            modifier = Modifier.align(Alignment.BottomCenter),
                            top = false,
                        )
                    }
                }
            }

            MediaTagLayout.CAPTION -> {
                val tint = artworkTint(item, entry, config, imageUrl)
                val captionBg = if (tint != null && !isLightColor(tint)) tint else Color.Black.copy(alpha = 0.62f)
                Row(
                    horizontalArrangement = Arrangement.spacedBy(spacingDp(config.spacing)),
                    modifier = modifier
                        .fillMaxWidth()
                        .background(captionBg)
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                ) {
                    chips.take(BAND_CHIP_CAP).forEach { chip -> MediaTagChipView(chip, config.density) }
                }
            }

            MediaTagLayout.SUMMARY -> Box(modifier = modifier) {
                MediaTagChipView(chips.first(), config.density)
            }

            MediaTagLayout.MINIMAL -> Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp),
                modifier = modifier,
            ) {
                // One dot per distinct group present (max 5) + the corner score.
                chips.map { it.group }.distinct().take(5).forEach { group ->
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .background(groupDotColor(group), CircleShape),
                    )
                }
                val score = entry?.communityRating ?: item.communityRating?.toDouble()
                if (score != null) {
                    Text(
                        text = score.toString().take(3),
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
    }
}

/** The chip list one card renders (server entry wins; local fallback otherwise). */
fun MediaTagHostState.chipsFor(
    item: MediaItem,
    surface: MediaCardSurface,
    dedupeCommunityRating: Boolean = false,
): List<MediaTagChip> {
    val entry = entryFor(item) ?: localMediaTagEntry(item)
    return mediaTagChips(
        entry = entry,
        item = item,
        config = config,
        surface = surface,
        nowMs = wallNowMillis(),
        transcodeWonPlay = transcodeVerdicts[mediaTagKey(item.id)],
        dedupeCommunityRating = dedupeCommunityRating,
    )
}

/** Effective layout incl. shape overrides (episode thumbs / list rows). */
fun mediaTagLayoutFor(
    config: MediaTagConfig,
    item: MediaItem,
    surface: MediaCardSurface,
): MediaTagLayout {
    if (surface == MediaCardSurface.LIST) {
        config.listLayout?.let { return it }
    }
    if (item.mediaType == MediaType.EPISODE) {
        config.episodeLayout?.let { return it }
    }
    return config.layout
}

@Immutable
private object MediaTagOverlayTokens {
    const val BAND_CHIP_CAP = 4
    const val CORNERS_CHIP_CAP = 4
}

private const val BAND_CHIP_CAP = MediaTagOverlayTokens.BAND_CHIP_CAP
private const val CORNERS_CHIP_CAP = MediaTagOverlayTokens.CORNERS_CHIP_CAP

@Composable
private fun MediaTagBand(
    chips: List<MediaTagChip>,
    density: MediaTagDensity,
    tint: Color?,
    modifier: Modifier = Modifier,
    top: Boolean,
) {
    // A light artwork tint would wash the band near-white and strand the
    // white chip text (V-03) — bright tints fall back to the neutral black
    // scrim so every band reads dark.
    val bandColor = if (tint != null && !isLightColor(tint)) tint else Color.Black
    val brush = remember(bandColor, top) {
        Brush.verticalGradient(
            colors = if (top) {
                listOf(bandColor.copy(alpha = 0.72f), Color.Transparent)
            } else {
                listOf(Color.Transparent, bandColor.copy(alpha = 0.72f))
            },
        )
    }
    Row(
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        modifier = modifier
            .fillMaxWidth()
            .background(brush)
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 6.dp, vertical = 6.dp),
    ) {
        chips.forEach { chip -> MediaTagChipView(chip, density) }
    }
}

@Composable
private fun MediaTagChipView(chip: MediaTagChip, density: MediaTagDensity) {
    val base = chipBackground(chip)
    GlassBadge(
        background = base,
        horizontalPadding = if (density == MediaTagDensity.COMPACT) 5.dp else 7.dp,
        verticalPadding = if (density == MediaTagDensity.COMPACT) 2.dp else 3.dp,
    ) {
        Text(
            text = chip.label,
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = if (density == MediaTagDensity.COMPACT) 9.sp else 11.sp,
            ),
            color = chipForeground(chip, base),
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
        )
    }
}

@Composable
private fun chipBackground(chip: MediaTagChip): Color {
    val primary = MaterialTheme.colorScheme.primary
    return when (chip.tone) {
        MediaTagTone.LEAVING -> Color(0xFFE65100).copy(alpha = 0.90f)
        MediaTagTone.GOOD -> StatusColors.successDeep.copy(alpha = 0.88f)
        MediaTagTone.BAD -> Color(0xFF8E0000).copy(alpha = 0.88f)
        MediaTagTone.WARN -> Color(0xFF8D6E00).copy(alpha = 0.88f)
        MediaTagTone.PRIMARY -> primary.copy(alpha = 0.88f)
        MediaTagTone.SCORE_GOOD -> StatusColors.successDeep.copy(alpha = 0.88f)
        MediaTagTone.SCORE_MID -> Color(0xFF8D6E00).copy(alpha = 0.88f)
        MediaTagTone.SCORE_BAD -> Color(0xFF8E0000).copy(alpha = 0.88f)
        MediaTagTone.NEUTRAL -> if (chip.group == MediaTagGroup.AGE_RATING) {
            ParentalRatingPalette.colorsFor(chip.label).container
        } else {
            // Dark enough for white text over bright artwork (V-03): a 45%
            // wash over a white cover renders light-grey-on-white.
            Color.Black.copy(alpha = 0.68f)
        }
    }
}

private fun chipForeground(chip: MediaTagChip, background: Color): Color =
    if (chip.group == MediaTagGroup.AGE_RATING && chip.tone == MediaTagTone.NEUTRAL) {
        ParentalRatingPalette.colorsFor(chip.label).content
    } else {
        Color.White
    }

@Composable
private fun groupDotColor(group: MediaTagGroup): Color = when (group) {
    MediaTagGroup.LEAVING -> Color(0xFFFFA726)
    MediaTagGroup.QUALITY -> Color(0xFF42A5F5)
    MediaTagGroup.NAMED_RATING, MediaTagGroup.AWARD -> Color(0xFFAB47BC)
    MediaTagGroup.AGE_RATING -> Color(0xFFFFCA28)
    MediaTagGroup.GENRE -> Color(0xFF66BB6A)
    MediaTagGroup.LANGUAGE -> Color(0xFF26C6DA)
    MediaTagGroup.LOGO -> Color(0xFF90A4AE)
    MediaTagGroup.CUSTOM -> Color(0xFFEF5350)
    MediaTagGroup.PEOPLE -> Color(0xFF8D6E63)
    MediaTagGroup.STATUS -> Color(0xFFFFEE58)
    MediaTagGroup.TRANSCODE -> Color(0xFFFF7043)
}

/**
 * Artwork-color tint for BANDS/CAPTION: the cached config color when the
 * preset is on, else the opt-in dominant-color extraction, else null
 * (neutral scrim).
 */
@Composable
private fun artworkTint(
    item: MediaItem,
    entry: MediaTagEntry?,
    config: MediaTagConfig,
    imageUrl: String?,
): Color? {
    if (!config.artworkColorEnabled) return null
    val cached = config.artworkColorCache[mediaTagKey(item.id)]
        ?: entry?.tmdbId?.let { config.artworkColorCache[it] }
    cached?.let { parseHexColor(it)?.let { color -> return color } }
    if (imageUrl.isNullOrBlank()) return null
    return rememberDominantColor(imageUrl = imageUrl, itemId = item.id)
}

private fun parseHexColor(hex: String): Color? {
    val raw = hex.removePrefix("#")
    val value = raw.toLongOrNull(16) ?: return null
    return when (raw.length) {
        6 -> Color(0xFF000000L or value)
        8 -> Color(value)
        else -> null
    }
}

/**
 * The placement modifier for a card's [MediaTagOverlay] when it does NOT
 * ride the top-left stack (the CORNERS/TOP_START case, which callers mount
 * inside their badge column instead): BANDS fills the card, CAPTION hugs
 * the bottom edge, every other layout anchors per the config's nine-anchor
 * choice with the edge-spacing inset. The ONE placement fold shared by
 * [com.raulshma.jellyplay.core.ui.components.PosterCard],
 * [com.raulshma.jellyplay.core.ui.components.WideMediaCard] and the settings
 * live preview, so the three hosts can never drift apart.
 */
fun BoxScope.mediaTagOverlayPlacement(config: MediaTagConfig, layout: MediaTagLayout): Modifier {
    val edgePad = when (config.edgeSpacing) {
        MediaTagSpacing.TIGHT -> 4.dp
        MediaTagSpacing.DEFAULT -> 6.dp
        MediaTagSpacing.ROOMY -> 10.dp
    }
    val anchorAlignment = when (config.anchor) {
        MediaTagAnchor.TOP_START -> Alignment.TopStart
        MediaTagAnchor.TOP_CENTER -> Alignment.TopCenter
        MediaTagAnchor.TOP_END -> Alignment.TopEnd
        MediaTagAnchor.CENTER_START -> Alignment.CenterStart
        MediaTagAnchor.CENTER -> Alignment.Center
        MediaTagAnchor.CENTER_END -> Alignment.CenterEnd
        MediaTagAnchor.BOTTOM_START -> Alignment.BottomStart
        MediaTagAnchor.BOTTOM_CENTER -> Alignment.BottomCenter
        MediaTagAnchor.BOTTOM_END -> Alignment.BottomEnd
    }
    return when (layout) {
        MediaTagLayout.BANDS -> Modifier.matchParentSize()
        MediaTagLayout.CAPTION -> Modifier.align(Alignment.BottomCenter)
        else -> Modifier.align(anchorAlignment).padding(edgePad)
    }
}

private fun spacingDp(spacing: MediaTagSpacing) = when (spacing) {
    MediaTagSpacing.TIGHT -> 2.dp
    MediaTagSpacing.DEFAULT -> 4.dp
    MediaTagSpacing.ROOMY -> 6.dp
}

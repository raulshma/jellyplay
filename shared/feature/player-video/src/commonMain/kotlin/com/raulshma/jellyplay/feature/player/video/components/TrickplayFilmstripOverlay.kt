package com.raulshma.jellyplay.feature.player.video.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.raulshma.jellyplay.core.designsystem.theme.LocalThemeAppearance
import com.raulshma.jellyplay.core.designsystem.theme.ShapeCache
import com.raulshma.jellyplay.core.designsystem.theme.monoStyleOr
import com.raulshma.jellyplay.core.designsystem.theme.playerOnScrim
import com.raulshma.jellyplay.core.designsystem.theme.playerScrimColor
import com.raulshma.jellyplay.core.ui.components.formatDurationMs
import com.raulshma.jellyplay.feature.player.video.PlatformBitmap
import com.raulshma.jellyplay.feature.player.video.asPlatformImageBitmap

/** The filmstrip's tile height; the width follows the manifest's tile aspect. */
private val FILMSTRIP_TILE_HEIGHT = 64.dp

/** Gap between adjacent tiles (one tile of "film"). */
private val FILMSTRIP_TILE_GAP = 2.dp

/**
 * The FILMSTRIP trickplay surface (#7): a horizontal strip of adjacent
 * sprite tiles centered on the seek position — the SAME
 * `TrickplayManager` tile lookups the bubble uses, composed as a Row instead
 * of a floating card ("no floating bubble chrome"). The tile window and its
 * slide-as-position-moves step are the policy's ([com.raulshma.jellyplay.feature.player.video.filmstripWindow]);
 * this composable only resolves the window's tiles (center first — the seek
 * position's tile is the one the user is aiming at) and renders them.
 *
 * Loading sits HERE, inside the visible overlay's own recompose scope: each
 * window change suspends-resolves only the tile bitmaps (the manager's
 * per-index cache makes re-renders free), never the parent composition.
 */
@Composable
internal fun TrickplayFilmstripOverlay(
    tileIndices: List<Int>,
    intervalMs: Int,
    tileAspect: Float,
    positionMs: Long,
    loadTile: suspend (positionMs: Long) -> PlatformBitmap?,
    /** The target-timestamp chip; the seek-preview-time pref gates it. */
    showTimestamp: Boolean = true,
    modifier: Modifier = Modifier,
) {
    // Resolve the window's tiles into a SnapshotStateList of ImageBitmaps so each
    // tile converts once on arrival instead of re-converting every already-loaded
    // tile whenever a neighbor finishes. Center-first load order: the tile at the
    // seek position lands before its neighbors.
    val imageBitmaps = remember(tileIndices) {
        mutableStateListOf<ImageBitmap?>().apply {
            repeat(tileIndices.size) { add(null) }
        }
    }
    LaunchedEffect(tileIndices, intervalMs) {
        val center = tileCenterIndex(tileIndices)
        val orderedSlots = tileIndices.indices.sortedBy { kotlin.math.abs(tileIndices[it] - center) }
        val stepMs = intervalMs.coerceAtLeast(1).toLong()
        for ((index, slot) in orderedSlots.withIndex()) {
            val bitmap = loadTile(tileIndices[slot].toLong() * stepMs)
            if (slot in imageBitmaps.indices) {
                imageBitmaps[slot] = bitmap?.asPlatformImageBitmap()
            }
            // Only yield between loads (the center slot's bitmap must paint
            // even if a neighbor load cancels); sequential-by-design.
            if (index != orderedSlots.lastIndex) kotlinx.coroutines.yield()
        }
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier,
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(FILMSTRIP_TILE_GAP),
            modifier = Modifier
                .clip(ShapeCache.smooth8)
                .background(playerScrimColor().copy(alpha = 0.35f))
                .padding(FILMSTRIP_TILE_GAP),
        ) {
            val tileWidth = FILMSTRIP_TILE_HEIGHT * tileAspect
            for (slot in 0 until imageBitmaps.size) {
                val imageBitmap = imageBitmaps[slot]
                Box(
                    modifier = Modifier
                        .width(tileWidth)
                        .height(FILMSTRIP_TILE_HEIGHT)
                        .clip(ShapeCache.smooth5)
                        .background(playerScrimColor().copy(alpha = 0.25f)),
                    contentAlignment = Alignment.Center,
                ) {
                    if (imageBitmap != null) {
                        Image(
                            bitmap = imageBitmap,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .width(tileWidth)
                                .fillMaxHeight(),
                        )
                    }
                }
            }
        }
        if (showTimestamp) {
            Text(
                text = formatDurationMs(positionMs, paddedMinutes = true),
                style = LocalThemeAppearance.current.monoStyleOr(
                    MaterialTheme.typography.labelSmall.copy(
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Medium,
                    ),
                ),
                color = playerOnScrim().copy(alpha = 0.85f),
                modifier = Modifier
                    .padding(top = 4.dp)
                    .clip(ShapeCache.smooth6)
                    .background(playerScrimColor().copy(alpha = 0.4f))
                    .padding(horizontal = 8.dp, vertical = 2.dp),
            )
        }
    }
}

/** The window's center tile (the seek position's tile) — the load order's anchor. */
private fun tileCenterIndex(window: List<Int>): Int = if (window.isEmpty()) 0 else window[window.size / 2]

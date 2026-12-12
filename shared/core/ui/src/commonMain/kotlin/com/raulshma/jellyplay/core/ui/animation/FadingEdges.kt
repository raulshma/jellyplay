package com.raulshma.jellyplay.core.ui.animation

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Horizontally fades the edges of a horizontally-scrollable row so users can
 * tell there is more content to scroll to. Each fade is only drawn while there
 * is content beyond that edge, and disappears once the row reaches its end.
 *
 * Requires an offscreen compositing layer so the [BlendMode.DstIn] mask keeps
 * the faded pixels fully transparent instead of blending against the parent.
 */
fun Modifier.horizontalFadingEdges(
    scrollState: ScrollState,
    length: Dp = 16.dp,
): Modifier = this
    .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
    .drawWithCache {
        val width = size.width
        val lengthPx = length.toPx()
        val leadingFade = Brush.horizontalGradient(
            colors = listOf(Color.Transparent, Color.Black),
            startX = 0f,
            endX = lengthPx,
        )
        val trailingFade = Brush.horizontalGradient(
            colors = listOf(Color.Black, Color.Transparent),
            startX = width - lengthPx,
            endX = width,
        )

        onDrawWithContent {
            drawContent()

            if (scrollState.value > 0) {
                drawRect(
                    brush = leadingFade,
                    blendMode = BlendMode.DstIn,
                )
            }

            if (scrollState.value < scrollState.maxValue) {
                drawRect(
                    brush = trailingFade,
                    blendMode = BlendMode.DstIn,
                )
            }
        }
    }

/**
 * The [LazyListState] twin of [horizontalFadingEdges] for LazyRow chip
 * strips (V-08): each fade draws only while content remains beyond that
 * edge, read from the layout info in the draw phase (no recomposition).
 * The caller must supply the row's own [LazyListState] (create it at the
 * row and pass it to both the LazyRow and this modifier).
 */
fun Modifier.lazyHorizontalFadingEdges(
    listState: LazyListState,
    length: Dp = 16.dp,
): Modifier = this
    .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
    .drawWithCache {
        val width = size.width
        val lengthPx = length.toPx()
        val leadingFade = Brush.horizontalGradient(
            colors = listOf(Color.Transparent, Color.Black),
            startX = 0f,
            endX = lengthPx,
        )
        val trailingFade = Brush.horizontalGradient(
            colors = listOf(Color.Black, Color.Transparent),
            startX = width - lengthPx,
            endX = width,
        )

        onDrawWithContent {
            drawContent()
            val info = listState.layoutInfo
            val canScrollBackward =
                info.visibleItemsInfo.firstOrNull()?.index != 0 ||
                    (info.visibleItemsInfo.firstOrNull()?.offset ?: 0) < 0
            val canScrollForward =
                (info.visibleItemsInfo.lastOrNull()?.index ?: 0) < info.totalItemsCount - 1

            if (canScrollBackward) {
                drawRect(brush = leadingFade, blendMode = BlendMode.DstIn)
            }
            if (canScrollForward) {
                drawRect(brush = trailingFade, blendMode = BlendMode.DstIn)
            }
        }
    }

/**
 * The vertical twin of [horizontalFadingEdges], for height-capped scroll
 * columns (the detail screen's ⋮ options dropdown): fades the top edge
 * while content remains above and the bottom edge while content remains
 * below, driven by the column's own [ScrollState] in the draw phase (no
 * recomposition). A plain scroll column — not a lazy list — because the
 * host here is a `DropdownMenu`, which intrinsically measures its content
 * to size the panel and lazy layouts throw on intrinsic measurement.
 */
fun Modifier.verticalFadingEdges(
    scrollState: ScrollState,
    length: Dp = 24.dp,
): Modifier = this
    .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
    .drawWithCache {
        val height = size.height
        val lengthPx = length.toPx()
        val leadingFade = Brush.verticalGradient(
            colors = listOf(Color.Transparent, Color.Black),
            startY = 0f,
            endY = lengthPx,
        )
        val trailingFade = Brush.verticalGradient(
            colors = listOf(Color.Black, Color.Transparent),
            startY = height - lengthPx,
            endY = height,
        )

        onDrawWithContent {
            drawContent()

            if (scrollState.value > 0) {
                drawRect(
                    brush = leadingFade,
                    blendMode = BlendMode.DstIn,
                )
            }

            if (scrollState.value < scrollState.maxValue) {
                drawRect(
                    brush = trailingFade,
                    blendMode = BlendMode.DstIn,
                )
            }
        }
    }

package com.raulshma.jellyplay.core.ui.components

import com.raulshma.jellyplay.core.designsystem.theme.loopTweenSpec

import com.raulshma.jellyplay.core.designsystem.theme.LoopMotionTokens

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import com.raulshma.jellyplay.core.designsystem.theme.ShapeCache
import com.raulshma.jellyplay.core.ui.animation.isMotionSuppressed

/**
 * The three bar-height states of the shared "now playing" equalizer indicator,
 * in 0..1 fractions of the 12.dp bar height. Held as [State] so
 * [NowPlayingBars] reads them in draw phase (graphicsLayer) instead of
 * composition — per-frame ticks invalidate draw only.
 */
@Stable
class NowPlayingBarHeights internal constructor(
    internal val bar1: State<Float>,
    internal val bar2: State<Float>,
    internal val bar3: State<Float>,
)

private class ConstantFloatState(override val value: Float) : State<Float>

private val StaticNowPlayingBarHeights = NowPlayingBarHeights(
    bar1 = ConstantFloatState(0.6f),
    bar2 = ConstantFloatState(0.5f),
    bar3 = ConstantFloatState(0.7f),
)

/**
 * HOISTED animation source for the shared [NowPlayingBars] indicator:
 * settings' active-devices rows and the admin dashboard's
 * active-sessions rows each used to run their own byte-identical
 * [rememberInfiniteTransition] copy — an N-row screen drove N per-row
 * animation clocks redrawing in lockstep, buying nothing per row. Call this
 * ONCE per screen (at the row-list level) and hand the result to every
 * [NowPlayingBars]; one clock, identical visuals. Reduced-motion freezes the
 * bars at their static mid heights, exactly like the private copies did.
 */
@Composable
fun rememberNowPlayingBarHeights(): NowPlayingBarHeights {
    if (isMotionSuppressed()) return StaticNowPlayingBarHeights
    val infiniteTransition = rememberInfiniteTransition(label = "nowPlaying")
    val bar1 = infiniteTransition.animateFloat(
        initialValue = 0.3f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = loopTweenSpec(LoopMotionTokens.NOW_PLAYING_BAR_1_MILLIS, FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "bar1",
    )
    val bar2 = infiniteTransition.animateFloat(
        initialValue = 0.6f,
        targetValue = 0.4f,
        animationSpec = infiniteRepeatable(
            animation = loopTweenSpec(LoopMotionTokens.NOW_PLAYING_BAR_2_MILLIS, FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "bar2",
    )
    val bar3 = infiniteTransition.animateFloat(
        initialValue = 0.5f,
        targetValue = 0.9f,
        animationSpec = infiniteRepeatable(
            animation = loopTweenSpec(LoopMotionTokens.NOW_PLAYING_BAR_3_MILLIS, FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "bar3",
    )
    return remember(bar1, bar2, bar3) { NowPlayingBarHeights(bar1, bar2, bar3) }
}

/**
 * The three-bar "now playing" equalizer glyph (12.dp tall, 2.dp bars). Reads
 * hoisted [heights] — see [rememberNowPlayingBarHeights] for why the
 * transition lives at the caller. Each bar's height fraction is read inside
 * `graphicsLayer` (draw phase, no per-frame recomposition or relayout). Clips
 * through the shared [ShapeCache.smooth4] like the deleted per-module copies
 * did (a fresh shape per bar per frame is churn the cache exists to avoid).
 */
@Composable
fun NowPlayingBars(
    heights: NowPlayingBarHeights,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.primary,
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(1.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier.height(12.dp),
    ) {
        NowPlayingBar(heights.bar1, color)
        NowPlayingBar(heights.bar2, color)
        NowPlayingBar(heights.bar3, color)
    }
}

@Composable
private fun NowPlayingBar(
    heightFraction: State<Float>,
    color: Color,
) {
    Box(
        modifier = Modifier
            .width(2.dp)
            .height(12.dp)
            .graphicsLayer {
                scaleY = heightFraction.value
            }
            .clip(ShapeCache.smooth4)
            .background(color),
    )
}

package com.raulshma.jellyplay.core.ui.components

import com.raulshma.jellyplay.core.designsystem.theme.AnimationTokens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import com.raulshma.jellyplay.core.designsystem.theme.AppearanceShape
import com.raulshma.jellyplay.core.designsystem.theme.LocalThemeAppearance
import com.raulshma.jellyplay.core.designsystem.theme.ShapeCache
import com.raulshma.jellyplay.core.designsystem.theme.appearanceBorder
import com.raulshma.jellyplay.core.designsystem.theme.panelHairline
import com.raulshma.jellyplay.core.designsystem.theme.shape
import com.raulshma.jellyplay.core.ui.animation.pressScaleTarget
import com.raulshma.jellyplay.core.ui.tv.rememberTvFocusState
import com.raulshma.jellyplay.core.ui.tv.tvFocusIndicator

/**
 * The shared visual container behind every expressive chip/pill in the app
 * (filter-sheet option chips, the pinned filter row, the library action chips,
 * the home rows' "See All" pill): press scale + shape morph + full D-pad focus
 * support (border + breathing glow). Callers only pick the container color,
 * force the "active" highlight morph when they represent a selected/active
 * state, and fill in the content — a [Row] with 6.dp spacing is provided.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ExpressiveChipContainer(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    containerColor: Color,
    forceActive: Boolean = false,
    enabled: Boolean = true,
    contentPadding: PaddingValues = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
    content: @Composable RowScope.() -> Unit,
) {
    val focusState = rememberTvFocusState(focusedScale = AnimationTokens.TvFocusScaleButton)
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val baseScale = animateFloatAsState(
        targetValue = pressScaleTarget(isPressed = isPressed, defaultScale = AnimationTokens.CardPressScale),
        animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
        label = "expressiveChipPressedScale",
    )
    val shapeMorphProgress = animateFloatAsState(
        targetValue = if (isPressed || forceActive || focusState.isFocused) 1f else 0f,
        animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
        label = "expressiveChipShapeMorph",
    )
    // Derived boolean so the shape swap invalidates the composition only when
    // the morph crosses 0.5f, not on every animation frame.
    val morphed by remember { derivedStateOf { shapeMorphProgress.value > 0.5f } }
    // Shape-scale rows (Minimal) pin every chip to the plain 6dp corner with
    // a solid hairline — no morph, no pill. The caller still owns the
    // container color (its selected/resting pair already reads from the scheme).
    val appearance = LocalThemeAppearance.current
    val shape = appearance.shape(
        AppearanceShape.SMALL,
        fallback = if (morphed) ShapeCache.smooth20 else ShapeCache.smooth16,
    )
    val panelStroke = appearance.panelHairline()

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = modifier
            .graphicsLayer {
                val scale = baseScale.value * focusState.scale
                scaleX = scale
                scaleY = scale
                alpha = if (enabled) 1f else 0.38f
            }
            .clip(shape)
            .background(containerColor)
            .appearanceBorder(panelStroke, shape)
            .then(focusState.focusModifier)
            .tvFocusIndicator(focusState, shape)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
                onClick = onClick,
            )
            .padding(contentPadding),
        content = content,
    )
}

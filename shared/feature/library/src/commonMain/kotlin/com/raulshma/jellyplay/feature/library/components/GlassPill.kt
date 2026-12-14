package com.raulshma.jellyplay.feature.library.components

import com.raulshma.jellyplay.core.designsystem.theme.AnimationTokens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.raulshma.jellyplay.core.designsystem.theme.AppearanceShape
import com.raulshma.jellyplay.core.designsystem.theme.ChipTextKind
import com.raulshma.jellyplay.core.designsystem.theme.LocalIsLightTheme
import com.raulshma.jellyplay.core.designsystem.theme.LocalThemeAppearance
import com.raulshma.jellyplay.core.designsystem.theme.ShapeCache
import com.raulshma.jellyplay.core.designsystem.theme.bundleBorder
import com.raulshma.jellyplay.core.designsystem.theme.chipContainerColor
import com.raulshma.jellyplay.core.designsystem.theme.chipContentColor
import com.raulshma.jellyplay.core.designsystem.theme.flatPanels
import com.raulshma.jellyplay.core.designsystem.theme.shape
import com.raulshma.jellyplay.core.ui.animation.animateContentSizeNoClip
import com.raulshma.jellyplay.core.ui.animation.isReducedMotion
import com.raulshma.jellyplay.core.ui.animation.pressScaleValueForLogic
import com.raulshma.jellyplay.core.ui.tv.rememberTvFocusState
import com.raulshma.jellyplay.core.ui.tv.tvFocusIndicator

@Composable
internal fun GlassPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val focusState = rememberTvFocusState(focusedScale = AnimationTokens.TvFocusScaleButton)
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val baseScale by animateFloatAsState(
        targetValue = pressScaleValueForLogic(isPressed = isPressed, reducedMotion = isReducedMotion(), defaultScale = AnimationTokens.CardPressScale),
        animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
        label = "pillPressedScale"
    )
    val scale = baseScale * focusState.scale

    val shapeMorphProgress by animateFloatAsState(
        targetValue = if (isPressed || selected) 1f else 0f,
        animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
        label = "pillShapeMorph"
    )
    val appearance = LocalThemeAppearance.current
    val shape = appearance.shape(
        AppearanceShape.SMALL,
        fallback = remember(shapeMorphProgress) {
            if (shapeMorphProgress > 0.5f) ShapeCache.smooth20 else ShapeCache.smooth16
        },
    )

    val isLight = LocalIsLightTheme.current
    // Folder pills share the chip selection token (see GlassFilterChip) and
    // carry the flat-panel hairline on hairline rows.
    val surfaceColor = appearance.chipContainerColor(
        selected = selected,
        legacyUnselected = if (isLight) {
            MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
        } else {
            MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f)
        },
    )
    val contentColor = appearance.chipContentColor(selected)

    Surface(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(shape)
            .then(focusState.focusModifier)
            .tvFocusIndicator(focusState, shape)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
            .animateContentSizeNoClip(MaterialTheme.motionScheme.slowSpatialSpec()),
        shape = shape,
        color = surfaceColor,
        contentColor = contentColor,
        border = if (appearance.flatPanels) {
            appearance.bundleBorder(
                BorderStroke(
                    width = 1.dp,
                    color = if (selected) {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else {
                        MaterialTheme.colorScheme.outline
                    },
                ),
            )
        } else {
            null
        },
    ) {
        Text(
            text = label,
            modifier = Modifier.padding(
                horizontal = appearance.chips.horizontalPadding ?: 16.dp,
                vertical = appearance.chips.verticalPadding ?: 10.dp,
            ),
            style = if (appearance.chips.textKind == ChipTextKind.LABEL_LARGE) {
                MaterialTheme.typography.labelLarge
            } else {
                MaterialTheme.typography.titleSmall
            },
            fontWeight = if (selected && appearance.chips.emphasizeSelectedWithBold) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

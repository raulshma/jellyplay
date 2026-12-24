package com.raulshma.jellyplay.feature.music.components

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.SuggestionChipDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import com.raulshma.jellyplay.core.designsystem.theme.AnimationTokens
import com.raulshma.jellyplay.core.designsystem.theme.ShapeCache
import com.raulshma.jellyplay.core.designsystem.theme.fadedOutlineVariantColor
import com.raulshma.jellyplay.core.ui.animation.pressScaleProgressValue
import com.raulshma.jellyplay.core.ui.animation.rememberPressProgress

@Composable
fun GenreChip(
    name: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressProgress = rememberPressProgress(
        interactionSource = interactionSource,
        animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
    )

    SuggestionChip(
        onClick = onClick,
        label = {
            Text(
                text = name,
                style = MaterialTheme.typography.bodyMedium,
            )
        },
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer {
                val progress = pressProgress.value
                val scale = pressScaleProgressValue(progress, AnimationTokens.CardPressScale) *
                    pressScaleProgressValue(progress, AnimationTokens.CompactRowPressScale)
                scaleX = scale
                scaleY = scale
                rotationZ = -1f * progress
            },
        interactionSource = interactionSource,
        colors = SuggestionChipDefaults.suggestionChipColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            labelColor = MaterialTheme.colorScheme.onPrimaryContainer,
        ),
        shape = ShapeCache.smooth12,
        border = SuggestionChipDefaults.suggestionChipBorder(
            enabled = true,
            borderColor = fadedOutlineVariantColor(),
        ),
    )
}

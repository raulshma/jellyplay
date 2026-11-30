package com.raulshma.jellyplay.feature.onboarding.components

import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.dp
import com.composables.icons.tabler.Tabler
import com.composables.icons.tabler.outline.Subtitles
import com.raulshma.jellyplay.core.designsystem.theme.ShapeCache
import com.raulshma.jellyplay.core.model.SubtitleColor
import com.raulshma.jellyplay.core.model.SubtitleEdgeType
import com.raulshma.jellyplay.core.model.SubtitleStyle
import com.raulshma.jellyplay.core.ui.components.focusIndicator
import com.raulshma.jellyplay.core.ui.components.subtitleColorToCompose
import com.raulshma.jellyplay.feature.onboarding.generated.resources.Res
import com.raulshma.jellyplay.feature.onboarding.generated.resources.onboarding_subtitles_edge_type
import com.raulshma.jellyplay.feature.onboarding.generated.resources.onboarding_subtitles_edge_depressed
import com.raulshma.jellyplay.feature.onboarding.generated.resources.onboarding_subtitles_edge_drop_shadow
import com.raulshma.jellyplay.feature.onboarding.generated.resources.onboarding_subtitles_edge_none
import com.raulshma.jellyplay.feature.onboarding.generated.resources.onboarding_subtitles_edge_outline
import com.raulshma.jellyplay.feature.onboarding.generated.resources.onboarding_subtitles_edge_raised
import com.raulshma.jellyplay.feature.onboarding.generated.resources.onboarding_subtitles_font_color
import com.raulshma.jellyplay.feature.onboarding.generated.resources.onboarding_subtitles_font_size
import com.raulshma.jellyplay.feature.onboarding.generated.resources.onboarding_subtitles_preview
import com.raulshma.jellyplay.feature.onboarding.generated.resources.onboarding_subtitles_subtitle
import com.raulshma.jellyplay.feature.onboarding.generated.resources.onboarding_subtitles_title
import org.jetbrains.compose.resources.stringResource

private val FONT_COLOR_CHOICES = listOf(
    SubtitleColor.WHITE,
    SubtitleColor.YELLOW,
    SubtitleColor.GREEN,
    SubtitleColor.CYAN,
)

@Composable
fun SubtitlesStep(
    subtitleStyle: SubtitleStyle,
    onSubtitleStyleChange: (SubtitleStyle) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(
                start = OnboardingPageHorizontalPadding,
                top = 12.dp,
                end = OnboardingPageHorizontalPadding,
                bottom = 16.dp,
            ),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        OnboardingStepScaffold(
            title = stringResource(Res.string.onboarding_subtitles_title),
            subtitle = stringResource(Res.string.onboarding_subtitles_subtitle),
            icon = Tabler.Outline.Subtitles,
        ) {
            // Live preview on top: every control below repaints it, so the
            // result is visible without scrolling past the controls.
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(ShapeCache.smooth16)
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                    .padding(horizontal = 24.dp, vertical = 28.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(Res.string.onboarding_subtitles_preview),
                    fontSize = subtitleStyle.fontSize.sp,
                    color = subtitleColorToCompose(subtitleStyle.fontColor),
                    textAlign = TextAlign.Center,
                )
            }

            OnboardingField(
                label = stringResource(Res.string.onboarding_subtitles_font_size),
                value = subtitleStyle.fontSize.toString(),
            ) {
                Slider(
                    value = subtitleStyle.fontSize.toFloat(),
                    onValueChange = { onSubtitleStyleChange(subtitleStyle.copy(fontSize = it.toInt())) },
                    valueRange = 14f..48f,
                    steps = 8,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            OnboardingField(label = stringResource(Res.string.onboarding_subtitles_font_color)) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    FONT_COLOR_CHOICES.forEach { color ->
                        val selected = color == subtitleStyle.fontColor
                        val displayColor = subtitleColorToCompose(color)
                        val interactionSource = remember { MutableInteractionSource() }
                        // Selection is an accent RING: a filled overlay would
                        // hide the very swatch the user is judging.
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(44.dp)
                                .clip(ShapeCache.smoothPill)
                                .background(
                                    if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
                                )
                                .padding(3.dp)
                                .clip(ShapeCache.smoothPill)
                                .background(displayColor)
                                .swatchSelectable(selected, interactionSource) {
                                    onSubtitleStyleChange(subtitleStyle.copy(fontColor = color))
                                },
                        )
                    }
                }
            }

            OnboardingField(label = stringResource(Res.string.onboarding_subtitles_edge_type)) {
                OnboardingOptionList(
                    options = SubtitleEdgeType.entries,
                    selected = subtitleStyle.edgeType,
                    label = { it.label() },
                    onSelect = { onSubtitleStyleChange(subtitleStyle.copy(edgeType = it)) },
                )
            }
        }
    }
}

/** Touch target for a swatch, announced as one radio button (the row labels the group). */
@Composable
private fun Modifier.swatchSelectable(
    selected: Boolean,
    interactionSource: MutableInteractionSource,
    onClick: () -> Unit,
): Modifier = this
    .focusIndicator(ShapeCache.smoothPill)
    .selectable(
        selected = selected,
        interactionSource = interactionSource,
        indication = null,
        role = Role.RadioButton,
        onClick = onClick,
    )

@Composable
private fun SubtitleEdgeType.label(): String = when (this) {
    SubtitleEdgeType.NONE -> stringResource(Res.string.onboarding_subtitles_edge_none)
    SubtitleEdgeType.OUTLINE -> stringResource(Res.string.onboarding_subtitles_edge_outline)
    SubtitleEdgeType.DROP_SHADOW -> stringResource(Res.string.onboarding_subtitles_edge_drop_shadow)
    SubtitleEdgeType.RAISED -> stringResource(Res.string.onboarding_subtitles_edge_raised)
    SubtitleEdgeType.DEPRESSED -> stringResource(Res.string.onboarding_subtitles_edge_depressed)
}

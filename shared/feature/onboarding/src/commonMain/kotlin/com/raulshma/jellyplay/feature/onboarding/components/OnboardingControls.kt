package com.raulshma.jellyplay.feature.onboarding.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.composables.icons.tabler.Tabler
import com.composables.icons.tabler.outline.Check
import com.raulshma.jellyplay.core.designsystem.theme.ShapeCache
import com.raulshma.jellyplay.core.designsystem.theme.AnimationTokens
import com.raulshma.jellyplay.core.ui.animation.pressScale
import com.raulshma.jellyplay.core.ui.components.LocalReducedMotion
import com.raulshma.jellyplay.core.ui.components.focusIndicator

/**
 * One labelled group of controls: the label sits 8dp above what it names, so
 * a reader never has to guess which options a caption belongs to. [value]
 * mirrors the current choice at the label's end (the slider's number).
 */
@Composable
fun OnboardingField(
    label: String,
    value: String? = null,
    content: @Composable () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = label,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            if (value != null) {
                Spacer(Modifier.width(12.dp))
                Text(
                    text = value,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
        content()
    }
}

/** Heading for a sub-section inside a step (the merged Playback step's Video / Audio). */
@Composable
fun OnboardingGroupHeading(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.primary,
    )
}

/**
 * Single-choice list as ONE connected surface: rows share a container and are
 * told apart by hairlines, where a stack of separate cards read as unrelated
 * options. The selected row fills with [secondaryContainer] and grows a check.
 */
@Composable
fun <T> OnboardingOptionList(
    options: List<T>,
    selected: T?,
    label: @Composable (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = ShapeCache.smooth16,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Column(modifier = Modifier.clip(ShapeCache.smooth16)) {
            options.forEachIndexed { index, option ->
                if (index > 0) {
                    HorizontalDivider(
                        modifier = Modifier.padding(start = 16.dp),
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                    )
                }
                OnboardingOptionRow(
                    label = label(option),
                    selected = option == selected,
                    onClick = { onSelect(option) },
                )
            }
        }
    }
}

@Composable
private fun OnboardingOptionRow(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val reducedMotion = LocalReducedMotion.current
    val colorSpec = if (reducedMotion) snap<Color>() else MaterialTheme.motionScheme.defaultEffectsSpec()
    val backgroundColor by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent,
        animationSpec = colorSpec,
        label = "optionRowBg",
    )
    val textColor by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurface,
        animationSpec = colorSpec,
        label = "optionRowText",
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(backgroundColor)
            .focusIndicator(ShapeCache.smooth16)
            .selectable(
                selected = selected,
                role = Role.RadioButton,
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = textColor,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(12.dp))
        // The slot is always reserved so the label never shifts on selection.
        Box(modifier = Modifier.size(20.dp), contentAlignment = Alignment.Center) {
            if (selected) {
                Icon(
                    imageVector = Tabler.Outline.Check,
                    contentDescription = null,
                    tint = textColor,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

/**
 * Short choices as wrapping chips. Chips never clip: a long label, a large
 * font scale or a narrow screen moves a chip to the next line instead of
 * squeezing its text. Selection shows as fill, an accent outline and weight.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun <T> OnboardingChoiceChips(
    options: List<T>,
    selected: T?,
    label: @Composable (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    icon: (@Composable (T) -> ImageVector)? = null,
) {
    FlowRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        options.forEach { option ->
            OnboardingOptionCard(
                label = label(option),
                icon = icon?.invoke(option),
                selected = option == selected,
                onClick = { onSelect(option) },
            )
        }
    }
}

/**
 * One selectable tile. In a weighted row it stretches to its share; on its
 * own (inside [OnboardingChoiceChips]) it hugs its content.
 */
@Composable
fun OnboardingOptionCard(
    label: String,
    icon: ImageVector? = null,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val reducedMotion = LocalReducedMotion.current
    val floatSpec = if (reducedMotion) snap<Float>() else MaterialTheme.motionScheme.defaultSpatialSpec()
    val colorSpec = if (reducedMotion) snap<Color>() else MaterialTheme.motionScheme.defaultEffectsSpec()
    val selectionScale by animateFloatAsState(
        targetValue = if (selected) 1f else 0f,
        animationSpec = floatSpec,
        label = "optionCardSelectionScale",
    )
    val containerColor by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.primaryContainer
        else MaterialTheme.colorScheme.surfaceContainerHigh,
        animationSpec = colorSpec,
        label = "optionCardColor",
    )
    val contentColor by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.onPrimaryContainer
        else MaterialTheme.colorScheme.onSurface,
        animationSpec = colorSpec,
        label = "optionCardContentColor",
    )
    val borderColor by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.primary
        else Color.Transparent,
        animationSpec = colorSpec,
        label = "optionCardBorder",
    )

    Box(
        modifier = modifier
            .heightIn(min = 48.dp)
            .pressScale(
                interactionSource = interactionSource,
                defaultScale = AnimationTokens.CardPressScale,
                spec = floatSpec,
            )
            .clip(ShapeCache.smooth16)
            .background(containerColor)
            .drawBehind {
                if (selectionScale > 0.01f) {
                    val strokeWidth = 2.dp.toPx()
                    val cornerRadius = 16.dp.toPx()
                    drawRoundRect(
                        color = borderColor,
                        topLeft = Offset.Zero,
                        size = size,
                        cornerRadius = CornerRadius(cornerRadius),
                        style = Stroke(width = strokeWidth),
                        alpha = selectionScale,
                    )
                }
            }
            .focusIndicator()
            .selectable(
                selected = selected,
                role = Role.RadioButton,
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = 16.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier.size(20.dp),
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = contentColor,
            )
            if (selected) {
                Icon(
                    imageVector = Tabler.Outline.Check,
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier
                        .size(18.dp)
                        .graphicsLayer {
                            scaleX = selectionScale
                            scaleY = selectionScale
                        },
                )
            }
        }
    }
}

/**
 * A whole-row switch. The row is the one toggleable node (TalkBack reads a
 * single "Switch, on" with the title and subtitle); the trailing [Switch] is
 * display-only so the row never announces twice.
 */
@Composable
fun OnboardingToggleRow(
    title: String,
    subtitle: String? = null,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    enabled: Boolean = true,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val reducedMotion = LocalReducedMotion.current
    val floatSpec = if (reducedMotion) snap<Float>() else MaterialTheme.motionScheme.fastSpatialSpec()
    val colorSpec = if (reducedMotion) snap<Color>() else MaterialTheme.motionScheme.defaultEffectsSpec()
    val backgroundColor by animateColorAsState(
        targetValue = if (checked) MaterialTheme.colorScheme.primaryContainer
        else MaterialTheme.colorScheme.surfaceContainerHigh,
        animationSpec = colorSpec,
        label = "toggleRowBg",
    )
    val titleColor by animateColorAsState(
        targetValue = when {
            !enabled -> MaterialTheme.colorScheme.onSurfaceVariant
            checked -> MaterialTheme.colorScheme.onPrimaryContainer
            else -> MaterialTheme.colorScheme.onSurface
        },
        animationSpec = colorSpec,
        label = "toggleRowTitleColor",
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .pressScale(
                interactionSource = interactionSource,
                defaultScale = AnimationTokens.CardPressScale,
                spec = floatSpec,
            )
            .focusIndicator(ShapeCache.smooth16)
            .clip(ShapeCache.smooth16)
            .background(backgroundColor)
            .toggleable(
                value = checked,
                enabled = enabled,
                role = Role.Switch,
                interactionSource = interactionSource,
                indication = null,
                onValueChange = onCheckedChange,
            )
            .padding(start = 16.dp, top = 12.dp, end = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                color = titleColor,
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Switch(
            checked = checked,
            onCheckedChange = null,
            enabled = enabled,
            colors = SwitchDefaults.colors(
                disabledUncheckedThumbColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f),
                disabledUncheckedTrackColor = MaterialTheme.colorScheme.surfaceVariant,
            ),
            modifier = Modifier.focusProperties { canFocus = false },
        )
    }
}

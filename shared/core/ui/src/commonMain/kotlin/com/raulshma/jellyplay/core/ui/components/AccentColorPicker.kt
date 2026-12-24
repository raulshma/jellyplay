package com.raulshma.jellyplay.core.ui.components

import com.raulshma.jellyplay.core.designsystem.theme.AnimationTokens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import com.raulshma.jellyplay.core.ui.animation.lazyHorizontalFadingEdges
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.composables.icons.tabler.Tabler
import com.composables.icons.tabler.outline.Check
import com.composables.icons.tabler.outline.ColorFilter
import com.composables.icons.tabler.outline.Palette
import com.composables.icons.tabler.outline.Wand
import com.raulshma.jellyplay.core.designsystem.theme.AccentColorSwatch
import com.raulshma.jellyplay.core.ui.generated.resources.Res
import com.raulshma.jellyplay.core.ui.generated.resources.core_ui_accent_color_subtitle
import com.raulshma.jellyplay.core.ui.generated.resources.core_ui_accent_color_title
import com.raulshma.jellyplay.core.ui.generated.resources.core_ui_color_style_subtitle
import com.raulshma.jellyplay.core.ui.generated.resources.core_ui_color_style_title
import com.raulshma.jellyplay.core.ui.generated.resources.core_ui_dynamic_colors
import com.raulshma.jellyplay.core.ui.generated.resources.core_ui_variant_accent_subtitle
import com.raulshma.jellyplay.core.ui.generated.resources.core_ui_variant_accent_title
import com.raulshma.jellyplay.core.designsystem.theme.AppearanceShape
import com.raulshma.jellyplay.core.designsystem.theme.LocalThemeAppearance
import com.raulshma.jellyplay.core.designsystem.theme.ShapeCache
import com.raulshma.jellyplay.core.designsystem.theme.ThemeVariant
import com.raulshma.jellyplay.core.designsystem.theme.groupedItemContainerColor
import com.raulshma.jellyplay.core.designsystem.theme.groupedShape
import com.raulshma.jellyplay.core.designsystem.theme.lightModeHairlineBorder
import com.raulshma.jellyplay.core.designsystem.theme.panelHairline
import com.raulshma.jellyplay.core.designsystem.theme.primaryContainerContentColor
import com.raulshma.jellyplay.core.designsystem.theme.shape
import com.raulshma.jellyplay.core.designsystem.theme.accentOptions
import com.raulshma.jellyplay.core.model.ColorStyle
import com.raulshma.jellyplay.core.ui.animation.isInteractionScaleSuppressed
import com.raulshma.jellyplay.core.ui.animation.isMotionSuppressed
import com.raulshma.jellyplay.core.ui.animation.pressScaleTarget
import com.raulshma.jellyplay.core.ui.tv.rememberTvFocusState
import com.raulshma.jellyplay.core.ui.tv.tvFocusGroupRestorer
import com.raulshma.jellyplay.core.ui.tv.tvFocusIndicator

/**
 * The grouped-list chrome the three pickers below share as settings rows:
 * the [groupedShape] for this picker's slot in the enclosing
 * [SettingsItemList] (consuming its index exactly like `SettingListItem`
 * does — outside a list the picker is a lone row and carries all four
 * outer corners) paired with the row's panel hairline stroke. Joins stay
 * square: only the first/last row of the group rounds its outer corners.
 */
@Composable
private fun groupedPickerShapeAndStroke(): Pair<androidx.compose.ui.graphics.Shape, BorderStroke?> {
    val appearance = LocalThemeAppearance.current
    val resolvedIndex = rememberSettingsItemIndex(0)
    val resolvedCount = if (LocalSettingsItemIndex.current != null) LocalSettingsItemCount.current else 1
    val shape = appearance.groupedShape(resolvedIndex, resolvedCount, innerRadius = 0.dp)
    return shape to appearance.panelHairline()
}

@Composable
fun AccentColorPicker(
    selectedSwatch: String,
    onSwatchSelected: (String) -> Unit,
    modifier: Modifier = Modifier,
    title: String = stringResource(Res.string.core_ui_accent_color_title),
    subtitle: String = stringResource(Res.string.core_ui_accent_color_subtitle),
    icon: ImageVector = Tabler.Outline.Palette,
    /**
     * The EFFECTIVE appearance the applied scheme uses (theme mode + dark-locked
     * variants + TV forcing), so swatches preview the shade that will actually
     * paint. Defaults to the system setting for shells without a theme-mode
     * preference; the Theme leaf passes its folded effective flag.
     */
    isDark: Boolean = isSystemInDarkTheme(),
) {
    val (shape, panelStroke) = groupedPickerShapeAndStroke()
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(groupedItemContainerColor())
            .then(
                panelStroke?.let { Modifier.border(it, shape) }
                    ?: Modifier.lightModeHairlineBorder(shape),
            )
            .padding(vertical = 12.dp, horizontal = 16.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(22.dp)
            )
            Spacer(modifier = Modifier.width(16.dp))
            Column {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        val swatches = AccentColorSwatch.entries
        val swatchRowState = androidx.compose.foundation.lazy.rememberLazyListState()
        LazyRow(
            state = swatchRowState,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            // Padding room for the selected circle's hero scale (1.1x) and
            // TV focus emphasis: without it the ring slices flat at the
            // row's left/bottom bounds. End padding additionally rests the
            // last circle inside the card edge at max scroll.
            contentPadding = PaddingValues(start = 8.dp, top = 8.dp, end = 16.dp, bottom = 8.dp),
            // Edge fade (V-56/V-08): the swatch row clipped its last circle
            // mid-swatch at the card edge with no scroll cue.
            modifier = Modifier.fillMaxWidth().lazyHorizontalFadingEdges(swatchRowState).tvFocusGroupRestorer()
        ) {
            items(count = swatches.size, key = { swatches[it].name }, contentType = { "swatch" }) { i ->
                val swatch = swatches[i]
                val isSelected = (selectedSwatch.lowercase() == swatch.name.lowercase()) ||
                    (selectedSwatch == "dynamic" && swatch == AccentColorSwatch.DYNAMIC)

                if (swatch == AccentColorSwatch.DYNAMIC) {
                    DynamicSwatchCircle(
                        isSelected = isSelected,
                        onClick = { onSwatchSelected("dynamic") }
                    )
                } else {
                    SwatchCircle(
                        swatch = swatch,
                        isDark = isDark,
                        isSelected = isSelected,
                        onClick = { onSwatchSelected(swatch.name.lowercase()) }
                    )
                }
            }
        }
    }
}

@Composable
private fun swatchTargetScale(isPressed: Boolean, isSelected: Boolean): Float = when {
    isPressed && !isInteractionScaleSuppressed() -> AnimationTokens.IconPressScale
    !isMotionSuppressed() && isSelected -> AnimationTokens.TvFocusScaleHero
    else -> 1f
}

@Composable
fun SwatchCircle(
    swatch: AccentColorSwatch,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isDark: Boolean = isSystemInDarkTheme(),
) {
    val colorLong = if (isDark) swatch.darkColor else swatch.lightColor
    val color = Color(colorLong)

    val tvFocusState = rememberTvFocusState(focusedScale = AnimationTokens.TvFocusScaleEmphasis)
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    val scale = animateFloatAsState(
        targetValue = swatchTargetScale(isPressed, isSelected),
        animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
        label = "swatchScale"
    )

    // Rings sit on the picker container (outside the colored circle): the
    // selected ring takes onSurface so it separates from the container in
    // every scheme — scheme primary vanished against the same-hue swatch of
    // the *current* accent, and the unselected ring at 20% variant ink was
    // near-invisible on light containers.
    val borderStroke = if (isSelected) {
        Modifier.border(2.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
    } else {
        Modifier.border(1.dp, MaterialTheme.colorScheme.onSurfaceVariant, CircleShape)
    }

    val isLight = (color.red * 0.299f + color.green * 0.587f + color.blue * 0.114f) > 0.5f
    val checkTint = if (isLight) Color.Black else Color.White

    Box(
        modifier = modifier
            .size(44.dp)
            // each swatch was an unlabeled 44dp Box — TalkBack
            // only announced "selected". Expose the colour name as the node's
            // content description + RadioButton role + selected state so the
            // picker reads "Sapphire Blue, selected" / "Coral Orange".
            .semantics(mergeDescendants = true) {
                contentDescription = swatch.displayName
                role = Role.RadioButton
                selected = isSelected
            }
            .graphicsLayer {
                scaleX = scale.value
                scaleY = scale.value
            }
            .then(borderStroke)
            .padding(4.dp)
            .clip(CircleShape)
            .background(color)
            .then(tvFocusState.focusModifier)
            .tvFocusIndicator(tvFocusState, CircleShape)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        if (isSelected) {
            // Decorative check — the merged-descendants semantics above already
            // convey selected state, so this icon must be unlabeled or TalkBack
            // would read "selected" twice.
            Icon(
                imageVector = Tabler.Outline.Check,
                contentDescription = null,
                tint = checkTint,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
fun DynamicSwatchCircle(
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    swatchName: String = stringResource(Res.string.core_ui_dynamic_colors),
) {
    val tvFocusState = rememberTvFocusState(focusedScale = AnimationTokens.TvFocusScaleEmphasis)
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    val scale = animateFloatAsState(
        targetValue = swatchTargetScale(isPressed, isSelected),
        animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
        label = "dynamicSwatchScale"
    )

    val borderStroke = if (isSelected) {
        Modifier.border(2.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
    } else {
        Modifier.border(1.dp, MaterialTheme.colorScheme.onSurfaceVariant, CircleShape)
    }

    val gradient = Brush.sweepGradient(
        colors = listOf(
            Color(0xFF4285F4), // Blue
            Color(0xFF34A853), // Green
            Color(0xFFFBBC05), // Yellow
            Color(0xFAEA4335), // Red
            Color(0xFF4285F4) // Blue
        )
    )

    Box(
        modifier = modifier
            .size(44.dp)
            // same accessibility treatment as SwatchCircle — the
            // Dynamic swatch announces its label + selected state for TalkBack.
            .semantics(mergeDescendants = true) {
                contentDescription = swatchName
                role = Role.RadioButton
                selected = isSelected
            }
            .graphicsLayer {
                scaleX = scale.value
                scaleY = scale.value
            }
            .then(borderStroke)
            .padding(4.dp)
            .clip(CircleShape)
            .background(gradient)
            .then(tvFocusState.focusModifier)
            .tvFocusIndicator(tvFocusState, CircleShape)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(22.dp)
                .clip(CircleShape)
                .background(Color.Black.copy(alpha = 0.35f)),
            contentAlignment = Alignment.Center,
        ) {
            // Decorative wand — merged-descendants semantics already label the node.
            Icon(
                imageVector = Tabler.Outline.Wand,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

@Composable
fun ColorStylePicker(
    selectedStyle: ColorStyle,
    onStyleSelected: (ColorStyle) -> Unit,
    modifier: Modifier = Modifier,
    title: String = stringResource(Res.string.core_ui_color_style_title),
    subtitle: String = stringResource(Res.string.core_ui_color_style_subtitle),
    icon: ImageVector = Tabler.Outline.ColorFilter,
) {
    val (shape, panelStroke) = groupedPickerShapeAndStroke()
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(groupedItemContainerColor())
            .then(
                panelStroke?.let { Modifier.border(it, shape) }
                    ?: Modifier.lightModeHairlineBorder(shape),
            )
            .padding(vertical = 12.dp, horizontal = 16.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(22.dp)
            )
            Spacer(modifier = Modifier.width(16.dp))
            Column {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        val styles = ColorStyle.entries
        val styleRowState = androidx.compose.foundation.lazy.rememberLazyListState()
        LazyRow(
            state = styleRowState,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth().lazyHorizontalFadingEdges(styleRowState).tvFocusGroupRestorer()
        ) {
            items(count = styles.size, key = { styles[it].name }, contentType = { "style" }) { i ->
                val style = styles[i]
                val isSelected = style == selectedStyle

                val tvFocusState = rememberTvFocusState(focusedScale = AnimationTokens.TvFocusScaleButton)
                val interactionSource = remember { MutableInteractionSource() }
                val isPressed by interactionSource.collectIsPressedAsState()

                val scale = animateFloatAsState(
                    targetValue = pressScaleTarget(isPressed = isPressed, defaultScale = AnimationTokens.CardPressScale),
                    animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
                    label = "styleChipScale"
                )

                // Selected ink is measured against the container wash
                // (primaryContainerContentColor): neither onSurface nor
                // onPrimaryContainer wins in every scheme.
                val containerColor by animateColorAsState(
                    targetValue = if (isSelected) MaterialTheme.colorScheme.primaryContainer
                    else groupedItemContainerColor(),
                    animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
                    label = "styleChipContainerColor"
                )
                val contentColor by animateColorAsState(
                    targetValue = if (isSelected) primaryContainerContentColor(base = groupedItemContainerColor())
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                    animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
                    label = "styleChipContentColor"
                )
                val chipShape = LocalThemeAppearance.current.shape(AppearanceShape.SMALL, ShapeCache.smooth14)

                Box(
                    modifier = Modifier
                        .graphicsLayer {
                            scaleX = scale.value
                            scaleY = scale.value
                        }
                        .clip(chipShape)
                        .background(containerColor)
                        .then(tvFocusState.focusModifier)
                        .tvFocusIndicator(tvFocusState, chipShape)
                        .clickable(
                            interactionSource = interactionSource,
                            indication = null,
                            onClick = { onStyleSelected(style) }
                        )
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = style.displayName,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                        color = contentColor
                    )
                }
            }
        }
    }
}

@Composable
fun VariantAccentPicker(
    variant: ThemeVariant,
    selectedAccent: String,
    onAccentSelected: (String) -> Unit,
    modifier: Modifier = Modifier,
    isDark: Boolean = isSystemInDarkTheme(),
) {
    val accents = variant.accentOptions().orEmpty()
    // An empty variant renders no row, so it consumes no list slot either —
    // the index bump rides only the non-empty path below.
    if (accents.isEmpty()) return
    val (shape, panelStroke) = groupedPickerShapeAndStroke()
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(groupedItemContainerColor())
            .then(
                panelStroke?.let { Modifier.border(it, shape) }
                    ?: Modifier.lightModeHairlineBorder(shape),
            )
            .padding(vertical = 12.dp, horizontal = 16.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(
                imageVector = Tabler.Outline.Palette,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(22.dp)
            )
            Spacer(modifier = Modifier.width(16.dp))
            Column {
                Text(
                    text = stringResource(Res.string.core_ui_variant_accent_title, variant.displayName),
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = stringResource(Res.string.core_ui_variant_accent_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Edge fade parity with AccentColorPicker above: without it the last
        // swatch clipped mid-circle at the card edge with no scroll cue.
        val accentRowState = androidx.compose.foundation.lazy.rememberLazyListState()
        LazyRow(
            state = accentRowState,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            // Padding room parity with AccentColorPicker above (hero-scale
            // ring must not slice at the row bounds).
            contentPadding = PaddingValues(start = 8.dp, top = 8.dp, end = 16.dp, bottom = 8.dp),
            modifier = Modifier.fillMaxWidth().lazyHorizontalFadingEdges(accentRowState).tvFocusGroupRestorer()
        ) {
            items(count = accents.size, key = { accents[it].id }, contentType = { "accent" }) { i ->
                val accent = accents[i]
                val color = if (isDark) accent.darkColor else accent.lightColor
                val isSelected = selectedAccent.lowercase() == accent.id.lowercase()

                val tvFocusState = rememberTvFocusState(focusedScale = AnimationTokens.TvFocusScaleEmphasis)
                val interactionSource = remember { MutableInteractionSource() }
                val isPressed by interactionSource.collectIsPressedAsState()

                val scale = animateFloatAsState(
                    targetValue = swatchTargetScale(isPressed, isSelected),
                    animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
                    label = "variantSwatchScale"
                )

                val borderStroke = if (isSelected) {
                    Modifier.border(2.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
                } else {
                    Modifier.border(1.dp, MaterialTheme.colorScheme.onSurfaceVariant, CircleShape)
                }

                val isLight = (color.red * 0.299f + color.green * 0.587f + color.blue * 0.114f) > 0.5f
                val checkTint = if (isLight) Color.Black else Color.White

                Box(
                    modifier = Modifier
                        .size(44.dp)
                        // mirror SwatchCircle a11y semantics so
                        // TalkBack reads the accent name + selected state
                        // instead of just "selected".
                        .semantics(mergeDescendants = true) {
                            contentDescription = accent.label
                            role = Role.RadioButton
                            selected = isSelected
                        }
                        .graphicsLayer {
                            scaleX = scale.value
                            scaleY = scale.value
                        }
                        .then(borderStroke)
                        .padding(4.dp)
                        .clip(CircleShape)
                        .background(color)
                        .then(tvFocusState.focusModifier)
                        .tvFocusIndicator(tvFocusState, CircleShape)
                        .clickable(
                            interactionSource = interactionSource,
                            indication = null,
                            onClick = { onAccentSelected(accent.id) }
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    if (isSelected) {
                        Icon(
                            imageVector = Tabler.Outline.Check,
                            // Decorative check — the merged-descendants semantics
                            // above already convey selected state.
                            contentDescription = null,
                            tint = checkTint,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
}

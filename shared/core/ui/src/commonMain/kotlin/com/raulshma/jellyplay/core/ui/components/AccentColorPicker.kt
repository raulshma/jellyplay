package com.raulshma.jellyplay.core.ui.components

import com.raulshma.jellyplay.core.designsystem.theme.AnimationTokens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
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
import com.raulshma.jellyplay.core.ui.generated.resources.core_ui_dynamic_word
import com.raulshma.jellyplay.core.ui.generated.resources.core_ui_selected
import com.raulshma.jellyplay.core.ui.generated.resources.core_ui_variant_accent_subtitle
import com.raulshma.jellyplay.core.ui.generated.resources.core_ui_variant_accent_title
import com.raulshma.jellyplay.core.designsystem.theme.AppearanceShape
import com.raulshma.jellyplay.core.designsystem.theme.LocalThemeAppearance
import com.raulshma.jellyplay.core.designsystem.theme.ShapeCache
import com.raulshma.jellyplay.core.designsystem.theme.ThemeVariant
import com.raulshma.jellyplay.core.designsystem.theme.groupedItemContainerColor
import com.raulshma.jellyplay.core.designsystem.theme.primaryContainerContentColor
import com.raulshma.jellyplay.core.designsystem.theme.shape
import com.raulshma.jellyplay.core.designsystem.theme.accentOptions
import com.raulshma.jellyplay.core.model.ColorStyle
import com.raulshma.jellyplay.core.ui.animation.isMotionSuppressed
import com.raulshma.jellyplay.core.ui.animation.pressScaleTarget
import com.raulshma.jellyplay.core.ui.tv.rememberTvFocusState
import com.raulshma.jellyplay.core.ui.tv.tvFocusGroupRestorer
import com.raulshma.jellyplay.core.ui.tv.tvFocusIndicator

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
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(LocalThemeAppearance.current.shape(AppearanceShape.MEDIUM, ShapeCache.smooth16))
            .background(groupedItemContainerColor())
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

        // All swatches wrap into a labeled grid instead of a horizontally
        // scrolling row: on phone widths the old LazyRow sliced the last
        // circle mid-swatch at the card edge, and the names existed only
        // for TalkBack. The wrap guarantees every accent is visible at a
        // glance and touchable without hunting a scrolled-off circle.
        val swatches = AccentColorSwatch.entries
        @OptIn(ExperimentalLayoutApi::class)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxWidth().tvFocusGroupRestorer(),
        ) {
            val dynamicWord = stringResource(Res.string.core_ui_dynamic_word)
            val dynamicLabel = stringResource(Res.string.core_ui_dynamic_colors)
            swatches.forEach { swatch ->
                val isSelected = (selectedSwatch.lowercase() == swatch.name.lowercase()) ||
                    (selectedSwatch == "dynamic" && swatch == AccentColorSwatch.DYNAMIC)

                if (swatch == AccentColorSwatch.DYNAMIC) {
                    DynamicSwatchTile(
                        isSelected = isSelected,
                        label = dynamicWord,
                        contentDescription = dynamicLabel,
                        onClick = { onSwatchSelected("dynamic") }
                    )
                } else {
                    SwatchTile(
                        color = Color(if (isDark) swatch.darkColor else swatch.lightColor),
                        label = swatchAccentShortLabel(swatch),
                        contentDescription = swatch.displayName,
                        isSelected = isSelected,
                        onClick = { onSwatchSelected(swatch.name.lowercase()) }
                    )
                }
            }
        }
    }
}

/**
 * Short visible label for a standard accent swatch. The full
 * [AccentColorSwatch.displayName] ("Sapphire Blue", "Brand (Default)")
 * stays the TalkBack description; the tile shows the one-word form so the
 * 3-column grid reads at a glance.
 */
private fun swatchAccentShortLabel(swatch: AccentColorSwatch): String = when (swatch) {
    AccentColorSwatch.DYNAMIC -> "Dynamic"
    AccentColorSwatch.BRAND -> "Brand"
    AccentColorSwatch.SAPPHIRE -> "Sapphire"
    AccentColorSwatch.EMERALD -> "Emerald"
    AccentColorSwatch.AMETHYST -> "Amethyst"
    AccentColorSwatch.ROSE -> "Rose"
    AccentColorSwatch.CORAL -> "Coral"
    AccentColorSwatch.AMBER -> "Amber"
    AccentColorSwatch.CRIMSON -> "Crimson"
}

/** Luminance fold for the check/glyph ink on a swatch: light fill takes black ink. */
private fun swatchCheckTint(fill: Color): Color {
    val luminance = fill.red * 0.299f + fill.green * 0.587f + fill.blue * 0.114f
    return if (luminance > 0.5f) Color.Black else Color.White
}

/**
 * The one tile grammar for every accent picker (standard swatches, the
 * Dynamic swatch, and per-variant accents): a 72×80dp touch target, a
 * 40dp color disc, and a short label beneath. Selected state is
 * triple-cued — a 2dp `onSurface` ring around the disc, a check (or wand
 * for Dynamic), and bold `onSurface` label ink — so selection never rests
 * on color alone. Unselected tiles recede: a 1dp `outlineVariant`
 * hairline ring and `onSurfaceVariant` regular-weight label. Press
 * feedback rides the house motion tokens; TV focus keeps its glow +
 * breathing indicator on the disc shape.
 */
@Composable
private fun AccentSwatchTile(
    fill: @Composable () -> Brush,
    glyph: ImageVector?,
    glyphTint: Color,
    label: String,
    spokenName: String,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tvFocusState = rememberTvFocusState(focusedScale = AnimationTokens.TvFocusScaleEmphasis)
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    val scale by animateFloatAsState(
        targetValue = when {
            isMotionSuppressed() -> 1f
            isPressed -> AnimationTokens.IconPressScale
            isSelected -> AnimationTokens.TvFocusScaleHero
            else -> 1f
        },
        animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
        label = "swatchScale",
    )

    val ringWidth by animateDpAsState(
        targetValue = if (isSelected) 2.dp else 1.dp,
        animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
        label = "swatchRingWidth",
    )
    val ringColor by animateColorAsState(
        targetValue = if (isSelected) MaterialTheme.colorScheme.onSurface
        else MaterialTheme.colorScheme.outlineVariant,
        animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
        label = "swatchRingColor",
    )
    val labelColor by animateColorAsState(
        targetValue = if (isSelected) MaterialTheme.colorScheme.onSurface
        else MaterialTheme.colorScheme.onSurfaceVariant,
        animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
        label = "swatchLabelColor",
    )

    // TalkBack reads the full color name plus the selected-state word;
    // the RadioButton role + selected flag carries the state semantics.
    val selectedWord = stringResource(Res.string.core_ui_selected)
    val spokenDescription = if (isSelected) "$spokenName, $selectedWord" else spokenName

    Column(
        modifier = modifier
            .size(72.dp, 80.dp)
            .semantics(mergeDescendants = true) {
                contentDescription = spokenDescription
                role = Role.RadioButton
                selected = isSelected
            }
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .then(tvFocusState.focusModifier)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Top,
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .border(ringWidth, ringColor, CircleShape)
                .padding(3.dp)
                .clip(CircleShape)
                .background(fill())
                .tvFocusIndicator(tvFocusState, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            if (glyph != null) {
                // Decorative glyph — the merged semantics above already
                // convey the name and selected state.
                Icon(
                    imageVector = glyph,
                    contentDescription = null,
                    tint = glyphTint,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
            color = labelColor,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun SwatchTile(
    color: Color,
    label: String,
    contentDescription: String,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    AccentSwatchTile(
        fill = { Brush.verticalGradient(listOf(color.copy(alpha = 0.92f), color)) },
        glyph = if (isSelected) Tabler.Outline.Check else null,
        glyphTint = swatchCheckTint(color),
        label = label,
        spokenName = contentDescription,
        isSelected = isSelected,
        onClick = onClick,
        modifier = modifier,
    )
}

@Composable
private fun DynamicSwatchTile(
    isSelected: Boolean,
    label: String,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    // Sweep of the live scheme roles (primary → tertiary → secondary)
    // instead of fixed brand hues: the tile previews the palette that
    // dynamic color would actually paint, in every theme variant.
    val gradient = Brush.sweepGradient(
        colors = listOf(scheme.primary, scheme.tertiary, scheme.secondary, scheme.primary),
    )
    AccentSwatchTile(
        fill = { gradient },
        glyph = Tabler.Outline.Wand,
        glyphTint = Color.White,
        label = label,
        spokenName = contentDescription,
        isSelected = isSelected,
        onClick = onClick,
        modifier = modifier,
    )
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
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(LocalThemeAppearance.current.shape(AppearanceShape.MEDIUM, ShapeCache.smooth16))
            .background(groupedItemContainerColor())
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

                val scale by animateFloatAsState(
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
                            scaleX = scale
                            scaleY = scale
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
    if (accents.isEmpty()) return
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(LocalThemeAppearance.current.shape(AppearanceShape.MEDIUM, ShapeCache.smooth16))
            .background(groupedItemContainerColor())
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

        // Same labeled wrapping grid as the standard picker — one tile
        // grammar serves every accent surface (see [AccentSwatchTile]).
        @OptIn(ExperimentalLayoutApi::class)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxWidth().tvFocusGroupRestorer(),
        ) {
            accents.forEach { accent ->
                val color = if (isDark) accent.darkColor else accent.lightColor
                val isSelected = selectedAccent.lowercase() == accent.id.lowercase()
                SwatchTile(
                    color = color,
                    label = accent.label,
                    contentDescription = accent.label,
                    isSelected = isSelected,
                    onClick = { onAccentSelected(accent.id) }
                )
            }
        }
    }
}

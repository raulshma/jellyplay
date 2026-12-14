package com.raulshma.jellyplay.core.ui.components

import com.raulshma.jellyplay.core.designsystem.theme.highlightPulseSpec

import com.raulshma.jellyplay.core.designsystem.theme.AnimationTokens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.keyframes
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.foundation.layout.heightIn
import com.raulshma.jellyplay.core.model.ListDensity
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.MutableIntState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import com.composables.icons.tabler.Tabler
import com.composables.icons.tabler.outline.ChevronRight
import com.raulshma.jellyplay.core.designsystem.theme.bundleBorder
import com.raulshma.jellyplay.core.designsystem.theme.appearanceBorder
import com.raulshma.jellyplay.core.designsystem.theme.LocalThemeAppearance
import com.raulshma.jellyplay.core.designsystem.theme.ShapeCache
import com.raulshma.jellyplay.core.designsystem.theme.groupedShape
import com.raulshma.jellyplay.core.designsystem.theme.monoStyleOr
import com.raulshma.jellyplay.core.designsystem.theme.panelHairline
import com.raulshma.jellyplay.core.designsystem.theme.groupedItemContainerColor
import com.raulshma.jellyplay.core.designsystem.theme.lightModeHairlineBorder
import com.raulshma.jellyplay.core.designsystem.theme.settingsSwitchColors
import com.raulshma.jellyplay.core.ui.animation.pressScale
import com.raulshma.jellyplay.core.ui.feedback.rememberConfirmHaptic
import com.raulshma.jellyplay.core.ui.tv.enableMarqueeOnFocus
import com.raulshma.jellyplay.core.ui.tv.rememberTvFocusState
import com.raulshma.jellyplay.core.ui.tv.tryRequestFocus
import com.raulshma.jellyplay.core.ui.tv.tvFocusIndicator

/**
 * Canonical TV-aware settings row components, shared across feature modules.
 *
 * Moved here from `feature/settings/.../SettingsItems.kt` so non-settings surfaces (e.g. admin user
 * detail) can reuse the same focus/press-scale/bring-into-view/marquee machinery instead of
 * hand-rolling `ListItem` + `.clickable` rows that are invisible to the D-pad.
 *
 * Each item self-manages its own [FocusRequester] + [rememberTvFocusState] (focusedScale = AnimationTokens.TvFocusScaleRow)
 * + [tvFocusIndicator]; callers do NOT pass focus modifiers. Pass `highlighted = true` to grab
 * focus and scroll the item into view (used by deep-link/highlight flows).
 */

private val TrailingTextMaxWidth = 160.dp

/**
 * Drives the one-shot highlight glow used by [SettingListItemImpl] / [SettingToggleItemImpl]:
 * snaps to full intensity on `highlighted`, then animates down through a fixed keyframe curve so
 * the item pulses to draw attention for deep-link/scroll-into-view flows. Once animated it does
 * not re-fire until `highlighted` toggles back to false, so re-composition is cheap.
 *
 * Returns the current glow alpha in `0f..1f`; callers apply it to shadow/background/border.
 */
@Composable
private fun rememberHighlightGlow(highlighted: Boolean): Float {
    val highlightProgress = remember { Animatable(0f) }
    var hasAnimatedHighlight by rememberSaveable(highlighted) { mutableStateOf(false) }
    LaunchedEffect(highlighted) {
        if (highlighted && !hasAnimatedHighlight) {
            hasAnimatedHighlight = true
            highlightProgress.snapTo(1f)
            highlightProgress.animateTo(
                targetValue = 0f,
                animationSpec = highlightPulseSpec()
            )
        } else if (!highlighted) {
            hasAnimatedHighlight = false
            highlightProgress.snapTo(0f)
        }
    }
    return highlightProgress.value
}

/**
 * The shadow + background + border modifiers that visualize [rememberHighlightGlow]'s alpha.
 * Pass the glow alpha and the clip [shape]; returns [Modifier] (identity when `glowAlpha <= 0f`).
 */
@Composable
private fun Modifier.highlightGlow(glowAlpha: Float, shape: androidx.compose.ui.graphics.Shape, primaryColor: Color): Modifier =
    this
        .then(
            if (glowAlpha > 0f) {
                Modifier.shadow(
                    elevation = 14.dp * glowAlpha,
                    shape = shape,
                    clip = false,
                    ambientColor = primaryColor.copy(alpha = 0.6f * glowAlpha),
                    spotColor = primaryColor.copy(alpha = 0.5f * glowAlpha),
                )
            } else Modifier
        )
        .clip(shape)
        .background(
            if (glowAlpha > 0f) primaryColor.copy(alpha = 0.2f * glowAlpha)
            else Color.Transparent
        )
        .then(
            if (glowAlpha > 0f) {
                Modifier.appearanceBorder(
                    LocalThemeAppearance.current.bundleBorder(
                        androidx.compose.foundation.BorderStroke(
                            width = 2.dp,
                            color = primaryColor.copy(alpha = glowAlpha),
                        ),
                    ),
                    shape,
                )
            } else Modifier
        )



/**
 * The list-density setting's face on the shared list rows: COMPACT sets the
 * headline in the smaller bodyMedium style (rows tighten around the shorter
 * text), ROOMY enforces a taller row minimum, DEFAULT keeps Material's
 * shipped row. Both [SettingListItem] and [SettingToggleItem] read it, so
 * one setting governs every settings row's density.
 */
private val ListDensity.headlineStyle: androidx.compose.ui.text.TextStyle
    @Composable get() = when (this) {
        ListDensity.COMPACT -> MaterialTheme.typography.bodyMedium
        ListDensity.DEFAULT -> MaterialTheme.typography.bodyLarge
        ListDensity.ROOMY -> MaterialTheme.typography.bodyLarge
    }

/** The ROOMY row-height floor (no-op for the other densities). */
private val ListDensity.rowMinHeight: androidx.compose.ui.unit.Dp
    get() = when (this) {
        ListDensity.ROOMY -> 88.dp
        else -> androidx.compose.ui.unit.Dp.Unspecified
    }

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SettingListItem(
    icon: ImageVector,
    title: String,
    subtitle: String?,
    index: Int = 0,
    count: Int = 1,
    trailingText: String? = null,
    isDestructive: Boolean = false,
    highlighted: Boolean = false,
    modifier: Modifier = Modifier,
    showChevron: Boolean = true,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    // Inside a SettingsItemList, pick up the auto-incrementing index and the
    // caller-supplied total so call sites stop passing index/count by hand.
    val listIndex = LocalSettingsItemIndex.current
    val resolvedIndex = listIndex?.value ?: index
    val resolvedCount = if (listIndex != null) LocalSettingsItemCount.current else count
    if (listIndex != null) listIndex.intValue += 1
    SettingListItemImpl(
        icon = icon,
        title = title,
        subtitle = subtitle,
        index = resolvedIndex,
        count = resolvedCount,
        trailingText = trailingText,
        isDestructive = isDestructive,
        highlighted = highlighted,
        modifier = modifier,
        showChevron = showChevron,
        enabled = enabled,
        onClick = onClick,
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SettingListItemImpl(
    icon: ImageVector,
    title: String,
    subtitle: String?,
    index: Int,
    count: Int,
    trailingText: String?,
    isDestructive: Boolean,
    highlighted: Boolean,
    modifier: Modifier,
    showChevron: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val tvFocusState = rememberTvFocusState(focusedScale = AnimationTokens.TvFocusScaleRow)
    val interactionSource = remember { MutableInteractionSource() }

    // Destructive rows keep the error family on the headline, icon and
    // subtitle: alpha-blended error ink measured under AA, so the signal is
    // carried at full strength instead of being dropped. Disabled rows dim
    // every ink equally so a greyed row reads as inert (the Theme leaf's
    // dark-locked mode row).
    val headlineColor = if (isDestructive) MaterialTheme.colorScheme.error
    else MaterialTheme.colorScheme.onSurface
    val supportingColor = if (isDestructive) MaterialTheme.colorScheme.error
    else MaterialTheme.colorScheme.onSurfaceVariant
    val iconColor = if (isDestructive) MaterialTheme.colorScheme.error
    else MaterialTheme.colorScheme.onSurfaceVariant
    val disabledAlpha = if (enabled) 1f else 0.5f

    val appearance = LocalThemeAppearance.current
    val shape = appearance.groupedShape(index, count, innerRadius = 0.dp)
    val panelStroke = appearance.panelHairline()

    val focusRequester = remember { FocusRequester() }
    val bringIntoViewRequester = remember { BringIntoViewRequester() }
    val primaryColor = MaterialTheme.colorScheme.primary
    val glowAlpha = rememberHighlightGlow(highlighted)

    LaunchedEffect(highlighted) {
        if (highlighted) {
            // Wait for BOTH (a) the screen-level coarse group-scroll to bring this item into the
            // composition window and finish its animation, and (b) the parent SettingsGroup's
            // expand animation to settle. Without this delay the measured offset is still
            // mid-transition (or the item is not yet composed) and the bring-into-view either
            // misses its target or lands at the wrong position.
            kotlinx.coroutines.delay(400)
            focusRequester.tryRequestFocus("settings_item")
            bringIntoViewRequester.bringIntoView()
        }
    }

    ListItem(
        headlineContent = {
            Text(
                text = title,
                style = LocalListDensity.current.headlineStyle,
                fontWeight = FontWeight.Medium,
                color = headlineColor.copy(alpha = disabledAlpha),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.enableMarqueeOnFocus(focused = tvFocusState.isFocused),
            )
        },
        supportingContent = {
            if (!subtitle.isNullOrBlank()) {
                // Expandable so a long row description (#168 classic-rows
                // explainer) is fully readable: two collapsed lines + a
                // "Read more" toggle that only appears on real overflow. The
                // toggle's own click target wins over the row's, so tapping
                // it never fires the row action.
                ExpandableText(
                    text = subtitle,
                    collapsedMaxLines = 2,
                    style = MaterialTheme.typography.bodySmall,
                    color = supportingColor.copy(alpha = disabledAlpha),
                    // Neutral toggle (V-54): the primary-lavender default
                    // dotted every long subtitle with a colored link.
                    toggleColor = MaterialTheme.colorScheme.onSurface,
                )
            }
        },
        leadingContent = {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = iconColor.copy(alpha = disabledAlpha),
                modifier = Modifier.size(22.dp),
            )
        },
        trailingContent = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (trailingText != null) {
                    Text(
                        text = trailingText,
                        style = appearance.monoStyleOr(MaterialTheme.typography.labelMedium),
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = disabledAlpha),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        // The trailing slot is a value chip, not a second text
                        // column: an unconstrained long value (the worst case
                        // being the Track-Selection preset's
                        // "Manual (per-series overrides only)" — Issue #7)
                        // claims most of the row's width inside M3 ListItem's
                        // unweighted trailing measure and squeezes the
                        // headline/supporting text into compressed slivers.
                        // Cap the chip and let the ellipsis carry the rest.
                        modifier = Modifier.widthIn(max = TrailingTextMaxWidth),
                    )
                }
                if (showChevron) {
                    Icon(
                        Tabler.Outline.ChevronRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = disabledAlpha),
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        },
        colors = ListItemDefaults.colors(
            containerColor = groupedItemContainerColor(),
        ),
        modifier = Modifier
            .fillMaxWidth()
            .then(
                LocalListDensity.current.rowMinHeight
                    .takeIf { it != androidx.compose.ui.unit.Dp.Unspecified }
                    ?.let { Modifier.heightIn(min = it) }
                    ?: Modifier,
            )
            .then(modifier)
            .pressScale(
                interactionSource = interactionSource,
                defaultScale = AnimationTokens.RowPressScale,
                spec = MaterialTheme.motionScheme.fastSpatialSpec(),
                pressedAlpha = 0.7f,
            )
            .highlightGlow(glowAlpha, shape, primaryColor)
            .then(
                panelStroke?.let { Modifier.border(it, shape) }
                    ?: Modifier.lightModeHairlineBorder(shape),
            )
            .focusRequester(focusRequester)
            .bringIntoViewRequester(bringIntoViewRequester)
            .then(tvFocusState.focusModifier)
            .tvFocusIndicator(tvFocusState, shape)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
                onClick = onClick,
            ),
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SettingToggleItem(
    icon: ImageVector,
    title: String,
    subtitle: String?,
    checked: Boolean,
    index: Int = 0,
    count: Int = 1,
    highlighted: Boolean = false,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
    onCheckedChange: (Boolean) -> Unit,
    onClick: (() -> Unit)? = null,
) {
    val listIndex = LocalSettingsItemIndex.current
    val resolvedIndex = listIndex?.value ?: index
    val resolvedCount = if (listIndex != null) LocalSettingsItemCount.current else count
    if (listIndex != null) listIndex.intValue += 1
    SettingToggleItemImpl(
        icon = icon,
        title = title,
        subtitle = subtitle,
        checked = checked,
        index = resolvedIndex,
        count = resolvedCount,
        highlighted = highlighted,
        enabled = enabled,
        modifier = modifier,
        onCheckedChange = onCheckedChange,
        onClick = onClick,
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SettingToggleItemImpl(
    icon: ImageVector,
    title: String,
    subtitle: String?,
    checked: Boolean,
    index: Int,
    count: Int,
    highlighted: Boolean,
    enabled: Boolean,
    modifier: Modifier,
    onCheckedChange: (Boolean) -> Unit,
    onClick: (() -> Unit)?,
) {
    val tvFocusState = rememberTvFocusState(focusedScale = AnimationTokens.TvFocusScaleRow)
    val interactionSource = remember { MutableInteractionSource() }
    val confirmHaptic = rememberConfirmHaptic()
    // Icon does NOT tint on check (V-56): the Switch already carries the
    // state; a lavender icon encoded it a second time, inconsistently
    // with the non-toggle rows beside it.
    val iconColor by animateColorAsState(
        targetValue = if (!enabled) MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
        else MaterialTheme.colorScheme.onSurfaceVariant,
        animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
        label = "toggleIconColor",
    )
    val headlineColor = if (!enabled) MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
    else MaterialTheme.colorScheme.onSurface

    val appearance = LocalThemeAppearance.current
    val shape = appearance.groupedShape(index, count, innerRadius = 0.dp)
    val panelStroke = appearance.panelHairline()

    val focusRequester = remember { FocusRequester() }
    val bringIntoViewRequester = remember { BringIntoViewRequester() }
    val primaryColor = MaterialTheme.colorScheme.primary
    val glowAlpha = rememberHighlightGlow(highlighted)

    LaunchedEffect(highlighted) {
        if (highlighted) {
            // Wait for BOTH (a) the screen-level coarse group-scroll to bring this item into the
            // composition window and finish its animation, and (b) the parent SettingsGroup's
            // expand animation to settle. Without this delay the measured offset is still
            // mid-transition (or the item is not yet composed) and the bring-into-view either
            // misses its target or lands at the wrong position.
            kotlinx.coroutines.delay(400)
            focusRequester.tryRequestFocus("settings_item")
            bringIntoViewRequester.bringIntoView()
        }
    }

    ListItem(
        headlineContent = {
            Text(
                text = title,
                style = LocalListDensity.current.headlineStyle,
                fontWeight = FontWeight.Medium,
                color = headlineColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.enableMarqueeOnFocus(focused = tvFocusState.isFocused),
            )
        },
        supportingContent = {
            if (!subtitle.isNullOrBlank()) {
                // Expandable so a long row description (#168 classic-rows
                // explainer) is fully readable: two collapsed lines + a
                // "Read more" toggle that only appears on real overflow. The
                // toggle's own click target wins over the row's, so tapping
                // it expands instead of flipping the Switch.
                ExpandableText(
                    text = subtitle,
                    collapsedMaxLines = 2,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    toggleColor = MaterialTheme.colorScheme.onSurface,
                )
            }
        },
        leadingContent = {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = iconColor,
                modifier = Modifier.size(22.dp),
            )
        },
        trailingContent = {
            Switch(
                checked = checked,
                onCheckedChange = onCheckedChange,
                enabled = enabled,
                // Stronger OFF state (V-56): the default unchecked track/
                // thumb nearly vanished on dark grouped containers. The one
                // resolver owns the triple so no call site can drift.
                colors = settingsSwitchColors(),
            )
        },
        colors = ListItemDefaults.colors(
            containerColor = groupedItemContainerColor(),
        ),
        modifier = Modifier
            .fillMaxWidth()
            .then(
                LocalListDensity.current.rowMinHeight
                    .takeIf { it != androidx.compose.ui.unit.Dp.Unspecified }
                    ?.let { Modifier.heightIn(min = it) }
                    ?: Modifier,
            )
            .then(modifier)
            .pressScale(
                interactionSource = interactionSource,
                defaultScale = AnimationTokens.RowPressScale,
                spec = MaterialTheme.motionScheme.fastSpatialSpec(),
                pressedAlpha = 0.7f,
            )
            .highlightGlow(glowAlpha, shape, primaryColor)
            .then(
                panelStroke?.let { Modifier.border(it, shape) }
                    ?: Modifier.lightModeHairlineBorder(shape),
            )
            .focusRequester(focusRequester)
            .bringIntoViewRequester(bringIntoViewRequester)
            .then(tvFocusState.focusModifier)
            .tvFocusIndicator(tvFocusState, shape)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
            ) { confirmHaptic(); onClick?.invoke() ?: onCheckedChange(!checked) },
    )
}

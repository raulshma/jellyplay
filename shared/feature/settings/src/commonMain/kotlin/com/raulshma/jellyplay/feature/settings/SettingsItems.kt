package com.raulshma.jellyplay.feature.settings

import com.raulshma.jellyplay.core.designsystem.theme.AnimationTokens

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import com.raulshma.jellyplay.core.ui.tv.LocalTvMode
import com.raulshma.jellyplay.core.ui.tv.enableMarqueeOnFocus
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import com.raulshma.jellyplay.core.designsystem.theme.AppearanceShape
import com.raulshma.jellyplay.core.designsystem.theme.LocalThemeAppearance
import com.raulshma.jellyplay.core.designsystem.theme.groupedShape
import com.raulshma.jellyplay.core.designsystem.theme.shape
import com.raulshma.jellyplay.core.designsystem.theme.ShapeCache
import com.raulshma.jellyplay.core.designsystem.theme.groupedItemContainerColor
import com.raulshma.jellyplay.core.designsystem.theme.primaryContainerContentColor
import com.raulshma.jellyplay.core.designsystem.theme.lightModeHairlineBorder
import com.raulshma.jellyplay.core.designsystem.theme.settingsSwitchColors
import com.raulshma.jellyplay.core.ui.animation.pressScale
import com.raulshma.jellyplay.core.ui.message.LocalUserMessageBus
import com.raulshma.jellyplay.core.ui.components.LocalSettingsItemCount
import com.raulshma.jellyplay.core.ui.components.LocalSettingsItemIndex
import com.raulshma.jellyplay.core.ui.components.rememberSettingsItemIndex
import com.raulshma.jellyplay.core.ui.tv.rememberTvFocusState
import com.raulshma.jellyplay.core.ui.tv.tvFocusIndicator
import com.composables.icons.tabler.Tabler
import com.composables.icons.tabler.outline.*
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import com.raulshma.jellyplay.core.ui.tv.tryRequestFocus
import com.raulshma.jellyplay.core.ui.components.focusIndicator
import androidx.compose.foundation.background
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.TooltipAnchorPosition
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import com.raulshma.jellyplay.core.ui.generated.resources.Res as CoreUiRes
import com.raulshma.jellyplay.core.ui.generated.resources.core_copy
import com.raulshma.jellyplay.core.ui.generated.resources.core_copied_to_clipboard
import com.raulshma.jellyplay.feature.settings.generated.resources.Res
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_advanced_hidden
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_advanced_settings_hidden
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_advanced_shown
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_hide_advanced
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_reorder_section
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_show_advanced

// `SettingListItem` / `SettingToggleItem` live canonically in
// `core/ui/.../components/SettingItems.kt` (shared with feature/admin). Call sites in this module
// import them directly; no re-export wrapper is kept here. This file holds the settings-specific
// row variants (reorderable, info-only) and the advanced-settings affordances.

@Composable
internal fun SettingReorderableToggleItem(
    icon: ImageVector,
    title: String,
    subtitle: String?,
    checked: Boolean,
    index: Int = 0,
    count: Int = 1,
    isDragging: Boolean = false,
    modifier: Modifier = Modifier,
    onCheckedChange: (Boolean) -> Unit,
    onClick: (() -> Unit)? = null,
    onDragStart: () -> Unit,
    onDrag: (Float) -> Unit,
    onDragEnd: () -> Unit,
) {
    val tvFocusState = rememberTvFocusState(focusedScale = AnimationTokens.TvFocusScaleRow)
    val interactionSource = remember { MutableInteractionSource() }
    val iconColor by animateColorAsState(
        targetValue = if (checked) MaterialTheme.colorScheme.primary
        else MaterialTheme.colorScheme.onSurfaceVariant,
        animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
        label = "reorderableToggleIconColor",
    )

    // Inside a SettingsItemList the auto-index wins over the explicit
    // [index]/[count] params (the canonical rows' precedence); outside one
    // the explicit pair still slots the row (the hand-indexed groups).
    val listIndex = LocalSettingsItemIndex.current
    val resolvedIndex = rememberSettingsItemIndex(index)
    val resolvedCount = if (listIndex != null) LocalSettingsItemCount.current else count
    val shape = LocalThemeAppearance.current.groupedShape(resolvedIndex, resolvedCount, innerRadius = 0.dp)

    ListItem(
        headlineContent = {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.enableMarqueeOnFocus(focused = tvFocusState.isFocused),
            )
        },
        supportingContent = {
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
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
            Row(verticalAlignment = Alignment.CenterVertically) {
                Switch(
                    checked = checked,
                    onCheckedChange = onCheckedChange,
                    // The canonical OFF-state ink (one resolver, no re-fold).
                    colors = settingsSwitchColors(),
                )
                Spacer(Modifier.width(8.dp))
                androidx.compose.foundation.layout.Box(
                    modifier = Modifier
                        .size(40.dp)
                        .pointerInput(Unit) {
                            detectDragGesturesAfterLongPress(
                                onDragStart = {
                                    onDragStart()
                                },
                                onDragEnd = {
                                    onDragEnd()
                                },
                                onDragCancel = {
                                    onDragEnd()
                                },
                            ) { change, dragAmount ->
                                change.consume()
                                onDrag(dragAmount.y)
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Tabler.Outline.GripVertical,
                        contentDescription = stringResource(Res.string.settings_reorder_section),
                        tint = if (isDragging) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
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
            .then(modifier)
            .pressScale(
                interactionSource = interactionSource,
                defaultScale = AnimationTokens.RowPressScale,
                spec = MaterialTheme.motionScheme.fastSpatialSpec(),
                // While dragging the row dims to a flat 0.85f — press-dim must
                // not compound with the drag dim, so the press alpha arm is
                // neutralized (1f) and the drag layer below owns the dim.
                pressedAlpha = if (isDragging) 1f else 0.7f,
            )
            .graphicsLayer {
                alpha = if (isDragging) 0.85f else 1f
            }
            .clip(shape)
            .lightModeHairlineBorder(shape)
            .then(tvFocusState.focusModifier)
            .tvFocusIndicator(tvFocusState, shape)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick ?: { onCheckedChange(!checked) },
            ),
    )
}

/**
 * [SettingReorderableToggleItem]'s no-toggle twin: a reorderable list row with
 * only the drag handle — for reorder lists whose items carry no on/off state
 * (the detail section-order editor; the nav-customization group's rows are
 * hide+order, hence the switch twin). Same chrome verbatim minus the Switch.
 */
@Composable
internal fun SettingReorderableItem(
    icon: ImageVector,
    title: String,
    index: Int = 0,
    count: Int = 1,
    isDragging: Boolean = false,
    modifier: Modifier = Modifier,
    onDragStart: () -> Unit,
    onDrag: (Float) -> Unit,
    onDragEnd: () -> Unit,
) {
    val tvFocusState = rememberTvFocusState(focusedScale = AnimationTokens.TvFocusScaleRow)
    val interactionSource = remember { MutableInteractionSource() }
    // SettingsItemList auto-index wins over the explicit pair (canonical
    // precedence); outside a list the explicit pair still slots the row.
    val listIndex = LocalSettingsItemIndex.current
    val resolvedIndex = rememberSettingsItemIndex(index)
    val resolvedCount = if (listIndex != null) LocalSettingsItemCount.current else count
    val shape = LocalThemeAppearance.current.groupedShape(resolvedIndex, resolvedCount, innerRadius = 0.dp)

    ListItem(
        headlineContent = {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.enableMarqueeOnFocus(focused = tvFocusState.isFocused),
            )
        },
        leadingContent = {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(22.dp),
            )
        },
        trailingContent = {
            androidx.compose.foundation.layout.Box(
                modifier = Modifier
                    .size(40.dp)
                    .pointerInput(Unit) {
                        detectDragGesturesAfterLongPress(
                            onDragStart = {
                                onDragStart()
                            },
                            onDragEnd = {
                                onDragEnd()
                            },
                            onDragCancel = {
                                onDragEnd()
                            },
                        ) { change, dragAmount ->
                            change.consume()
                            onDrag(dragAmount.y)
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Tabler.Outline.GripVertical,
                    contentDescription = stringResource(Res.string.settings_reorder_section),
                    tint = if (isDragging) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }
        },
        colors = ListItemDefaults.colors(
            containerColor = groupedItemContainerColor(),
        ),
        modifier = Modifier
            .fillMaxWidth()
            .then(modifier)
            .pressScale(
                interactionSource = interactionSource,
                defaultScale = AnimationTokens.RowPressScale,
                spec = MaterialTheme.motionScheme.fastSpatialSpec(),
                // While dragging the row dims to a flat 0.85f — press-dim must
                // not compound with the drag dim, so the press alpha arm is
                // neutralized (1f) and the drag layer below owns the dim.
                pressedAlpha = if (isDragging) 1f else 0.7f,
            )
            .graphicsLayer {
                alpha = if (isDragging) 0.85f else 1f
            }
            .clip(shape)
            .lightModeHairlineBorder(shape)
            .then(tvFocusState.focusModifier)
            .tvFocusIndicator(tvFocusState, shape),
    )
}

@Composable
internal fun SettingInfoItem(
    icon: ImageVector,
    title: String,
    subtitle: String?,
    index: Int = 0,
    count: Int = 1,
    copyableValue: String? = null,
    copyLabel: String = stringResource(CoreUiRes.string.core_copy),
    copiedLabel: String = stringResource(CoreUiRes.string.core_copied_to_clipboard),
    modifier: Modifier = Modifier,
) {
    // SettingsItemList auto-index wins over the explicit pair (canonical
    // precedence); outside a list the explicit pair still slots the row.
    val listIndex = LocalSettingsItemIndex.current
    val resolvedIndex = rememberSettingsItemIndex(index)
    val resolvedCount = if (listIndex != null) LocalSettingsItemCount.current else count
    val shape = LocalThemeAppearance.current.groupedShape(resolvedIndex, resolvedCount, innerRadius = 0.dp)
    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
    val bus = LocalUserMessageBus.current

    ListItem(
        headlineContent = {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
            )
        },
        supportingContent = {
            // Nullable for parity with core-ui's SettingListItem/SettingToggleItem
            // (a future rowSubtitle feed renders nothing rather than forcing a
            // `?: ""` artifact); existing callers all pass real or empty text,
            // which renders exactly as before.
            Text(
                text = subtitle.orEmpty(),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
        leadingContent = {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(22.dp),
            )
        },
        trailingContent = if (copyableValue != null) {
            {
                val focusShape = androidx.compose.foundation.shape.CircleShape
                val focusState = rememberTvFocusState(focusedScale = AnimationTokens.TvFocusScaleTransport)
                IconButton(
                    onClick = {
                        // Copy server address/version/name to the clipboard.
                        // Plain-text copy so it pastes into any field;
                        // surface a snackbar so the tap isn't silent.
                        clipboard.setText(AnnotatedString(copyableValue))
                        bus.info(copiedLabel)
                    },
                    modifier = Modifier
                        .focusIndicator(focusShape)
                        .then(focusState.focusModifier)
                        .tvFocusIndicator(focusState, focusShape),
                ) {
                    Icon(
                        imageVector = Tabler.Outline.Copy,
                        contentDescription = copyLabel,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        } else null,
        colors = ListItemDefaults.colors(
            containerColor = groupedItemContainerColor(),
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .lightModeHairlineBorder(shape)
            .then(modifier),
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun AdvancedSettingsToggleButton(
    showAdvanced: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isTv = LocalTvMode.current
    val bus = LocalUserMessageBus.current
    val tooltipText = stringResource(
        if (showAdvanced) Res.string.settings_hide_advanced else Res.string.settings_show_advanced,
    )
    val toastMessage = stringResource(
        if (showAdvanced) Res.string.settings_advanced_hidden else Res.string.settings_advanced_shown,
    )
    val onClickAction: () -> Unit = {
        onToggle()
        bus.info(toastMessage)
    }

    TooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
        tooltip = {
            PlainTooltip {
                Text(tooltipText)
            }
        },
        state = rememberTooltipState(),
    ) {
        if (isTv) {
            val focusState = rememberTvFocusState(focusedScale = AnimationTokens.TvFocusScaleEmphasis)
            val toggleShape = LocalThemeAppearance.current.shape(AppearanceShape.SMALL, ShapeCache.smooth10)
            Box(
                modifier = modifier
                    .size(36.dp)
                    .then(focusState.focusModifier)
                    .tvFocusIndicator(focusState, toggleShape)
                    .background(
                        color = if (showAdvanced) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
                        shape = toggleShape
                    )
                    .clickable(onClick = onClickAction),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = if (showAdvanced) Tabler.Outline.Eye else Tabler.Outline.EyeOff,
                    contentDescription = tooltipText,
                    // Measured ink for the primaryContainer wash (neither
                    // primary nor a fixed paired ink wins in every scheme).
                    tint = if (showAdvanced) primaryContainerContentColor() else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(22.dp),
                )
            }
        } else {
            IconButton(
                onClick = onClickAction,
                modifier = modifier,
                colors = IconButtonDefaults.iconButtonColors(
                    containerColor = if (showAdvanced) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
                    contentColor = if (showAdvanced) primaryContainerContentColor() else MaterialTheme.colorScheme.onSurfaceVariant
                )
            ) {
                Icon(
                    imageVector = if (showAdvanced) Tabler.Outline.Eye else Tabler.Outline.EyeOff,
                    contentDescription = tooltipText,
                    modifier = Modifier.size(22.dp),
                )
            }
        }
    }
}

@Composable
internal fun HiddenSettingsHint(
    hiddenCount: Int,
    onShowAdvanced: () -> Unit,
) {
    // A filled, button-roled affordance — previously bare caption text on the
    // scaffold background, indistinguishable from footnote copy.
    val hintShape = LocalThemeAppearance.current.shape(AppearanceShape.MEDIUM, ShapeCache.smooth16)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .focusIndicator(hintShape)
            .clip(hintShape)
            .background(groupedItemContainerColor())
            .semantics { role = Role.Button }
            .clickable(onClick = onShowAdvanced)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            Tabler.Outline.EyeOff,
            contentDescription = null,
            modifier = Modifier.size(16.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = pluralStringResource(Res.plurals.settings_advanced_settings_hidden, hiddenCount, hiddenCount),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

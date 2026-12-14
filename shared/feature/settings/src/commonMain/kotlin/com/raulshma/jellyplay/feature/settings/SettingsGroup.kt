package com.raulshma.jellyplay.feature.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.raulshma.jellyplay.core.designsystem.theme.AlphaEasing
import com.raulshma.jellyplay.core.designsystem.theme.FancyTransitionEasing
import com.raulshma.jellyplay.core.designsystem.theme.LocalIsLightTheme
import com.raulshma.jellyplay.core.designsystem.theme.AppearanceShape
import com.raulshma.jellyplay.core.designsystem.theme.LocalThemeAppearance
import com.raulshma.jellyplay.core.designsystem.theme.ShapeCache
import com.raulshma.jellyplay.core.designsystem.theme.flatPanels
import com.raulshma.jellyplay.core.designsystem.theme.panelHairline
import com.raulshma.jellyplay.core.designsystem.theme.selectionTileColors
import com.raulshma.jellyplay.core.designsystem.theme.accentWashContentColor
import com.raulshma.jellyplay.core.designsystem.theme.shape
import com.raulshma.jellyplay.core.designsystem.theme.lightModeHairlineBorder
import com.raulshma.jellyplay.core.designsystem.theme.settingsGroupContainerColor
import com.raulshma.jellyplay.core.designsystem.theme.AnimationTokens
import com.raulshma.jellyplay.core.ui.animation.pressScale
import com.raulshma.jellyplay.core.ui.tv.rememberTvFocusState
import com.raulshma.jellyplay.core.ui.tv.tvFocusIndicator
import com.composables.icons.tabler.Tabler
import com.composables.icons.tabler.outline.*
import org.jetbrains.compose.resources.stringResource
import com.raulshma.jellyplay.core.ui.generated.resources.detail_cd_collapse
import com.raulshma.jellyplay.core.ui.generated.resources.detail_cd_expand

@Composable
internal fun SettingsGroup(
    icon: ImageVector,
    title: String,
    summary: @Composable (() -> String)? = null,
    badge: @Composable (() -> Unit)? = null,
    initiallyExpanded: Boolean = false,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    var expanded by rememberSaveable { mutableStateOf(initiallyExpanded) }
    var lastInitiallyExpanded by rememberSaveable { mutableStateOf(initiallyExpanded) }

    LaunchedEffect(initiallyExpanded) {
        if (initiallyExpanded && initiallyExpanded != lastInitiallyExpanded) {
            expanded = true
        }
        lastInitiallyExpanded = initiallyExpanded
    }

    // Flat-panel rows (Minimal) flatten the group chrome: no primary wash
    // on the expanded header, a plain 8dp container with a solid hairline,
    // and the variant's own 12dp gutters — T3 Code borders every panel
    // instead of tinting it.
    val appearance = LocalThemeAppearance.current
    // Localized expand/collapse faces (core-ui's detail strings): the header
    // previously read hardcoded English "Expand"/"Collapse" to TalkBack in
    // every locale, on both the chevron and (now) the row's state description.
    val collapseText = stringResource(com.raulshma.jellyplay.core.ui.generated.resources.Res.string.detail_cd_collapse)
    val expandText = stringResource(com.raulshma.jellyplay.core.ui.generated.resources.Res.string.detail_cd_expand)
    val panelStroke = appearance.panelHairline()
    val (iconBgTarget, iconTintTarget) = appearance.selectionTileColors(
        active = expanded,
        legacyActiveBg = MaterialTheme.colorScheme.primary.copy(alpha = 0.15f),
        legacyInactiveBg = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.05f),
        // Measure the tint against the same 15% wash the tile paints: the
        // accent pairing collapsed below AA on several schemes.
        legacyActiveTint = accentWashContentColor(),
        legacyInactiveTint = MaterialTheme.colorScheme.onSurfaceVariant,
    )

    val iconColor by animateColorAsState(
        targetValue = iconTintTarget,
        animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
        label = "groupIconColor",
    )

    val iconBgColor by animateColorAsState(
        targetValue = iconBgTarget,
        animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
        label = "groupIconBgColor",
    )

    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
        label = "chevronRotation",
    )

    val headerTvFocusState = rememberTvFocusState(focusedScale = AnimationTokens.TvFocusScaleControl)
    val headerInteractionSource = remember { MutableInteractionSource() }

    val isLight = LocalIsLightTheme.current
    // Android 13 can reject touches inside tall generic-path clips after
    // scrolling, which only bites expanded groups (the tall ones). Expanded
    // groups switch to a rounded outline — fully interactive including the
    // last rows, square-corner override retained; collapsed groups keep the
    // theme's smooth clip.
    val groupShape = appearance.shape(
        AppearanceShape.MEDIUM,
        fallback = if (expanded) ShapeCache.rounded24 else ShapeCache.smooth24,
    )

    Column(
        modifier = modifier
            .fillMaxWidth()
            .then(if (isLight && !appearance.flatPanels) Modifier.shadow(2.dp, groupShape) else Modifier)
            .clip(groupShape)
            .background(settingsGroupContainerColor())
            .then(
                panelStroke?.let { Modifier.border(it, groupShape) }
                    ?: Modifier.lightModeHairlineBorder(groupShape),
            )
            .padding(
                horizontal = appearance.spacing.groupPaddingHorizontal ?: 16.dp,
                vertical = appearance.spacing.groupPaddingVertical ?: 14.dp,
            ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .pressScale(
                    interactionSource = headerInteractionSource,
                    defaultScale = AnimationTokens.CompactRowPressScale,
                    spec = MaterialTheme.motionScheme.fastSpatialSpec(),
                )
                .tvFocusIndicator(
                    headerTvFocusState,
                    appearance.shape(AppearanceShape.MEDIUM, ShapeCache.smooth16),
                )
                .clip(appearance.shape(AppearanceShape.MEDIUM, ShapeCache.smooth16))
                .then(headerTvFocusState.focusModifier)
                // The localized face rides the action label ("Double tap to
                // expand"), not stateDescription: Expand/Collapse name the
                // action, not the state, and the chevron below is decorative
                // so the same text is not announced twice.
                .clickable(
                    interactionSource = headerInteractionSource,
                    indication = null,
                    onClickLabel = if (expanded) collapseText else expandText,
                ) { expanded = !expanded }
                .padding(vertical = 4.dp, horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            androidx.compose.foundation.layout.Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(appearance.shape(AppearanceShape.SMALL, ShapeCache.smooth12))
                    .background(iconBgColor),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = iconColor,
                    modifier = Modifier.size(20.dp),
                )
            }
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = appearance.typography.sectionTitleWeight,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!expanded) {
                    summary?.invoke()?.let { summaryText ->
                        Text(
                            text = summaryText,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            if (badge != null) {
                badge()
                Spacer(Modifier.width(8.dp))
            }
            Icon(
                imageVector = Tabler.Outline.ChevronDown,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .size(24.dp)
                    .graphicsLayer { rotationZ = chevronRotation },
            )
        }

        AnimatedVisibility(
            visible = expanded,
            enter = fadeIn(
                animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
            ) + expandVertically(
                animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
            ),
            exit = fadeOut(
                animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
            ) + shrinkVertically(
                animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
            ),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                content()
            }
        }
    }
}

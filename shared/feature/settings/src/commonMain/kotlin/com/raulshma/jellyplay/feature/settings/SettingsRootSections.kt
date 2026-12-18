package com.raulshma.jellyplay.feature.settings

import com.raulshma.jellyplay.core.designsystem.theme.AnimationTokens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.raulshma.jellyplay.core.model.UserInfo
import com.raulshma.jellyplay.core.model.buildUserImageUrl
import com.raulshma.jellyplay.core.ui.animation.pressScale
import com.raulshma.jellyplay.core.ui.feedback.rememberConfirmHaptic
import com.raulshma.jellyplay.core.ui.tv.LocalTvMode
import com.raulshma.jellyplay.core.ui.tv.rememberTvFocusState
import com.raulshma.jellyplay.core.ui.tv.tvFocusIndicator
import com.raulshma.jellyplay.core.designsystem.theme.bundleBorder
import com.raulshma.jellyplay.core.designsystem.theme.appearanceBorder
import com.raulshma.jellyplay.core.designsystem.theme.AppearanceShape
import com.raulshma.jellyplay.core.designsystem.theme.LocalThemeAppearance
import com.raulshma.jellyplay.core.designsystem.theme.ShapeCache
import com.raulshma.jellyplay.core.designsystem.theme.flatPanels
import com.raulshma.jellyplay.core.designsystem.theme.monoStyleOr
import com.raulshma.jellyplay.core.designsystem.theme.panelHairline
import com.raulshma.jellyplay.core.designsystem.theme.selectionTileColors
import com.raulshma.jellyplay.core.designsystem.theme.shape
import com.raulshma.jellyplay.core.designsystem.theme.groupedItemContainerColor
import com.raulshma.jellyplay.core.designsystem.theme.hairlineBorderColor
import com.raulshma.jellyplay.core.designsystem.theme.lightModeHairlineBorder
import com.raulshma.jellyplay.core.designsystem.theme.settingsSwitchColors
import com.raulshma.jellyplay.core.designsystem.theme.LocalIsLightTheme
import com.raulshma.jellyplay.core.designsystem.theme.settingsGroupContainerColor
import com.composables.icons.tabler.Tabler
import com.composables.icons.tabler.outline.*
import com.raulshma.jellyplay.core.designsystem.theme.detailEntrance
import com.raulshma.jellyplay.core.ui.image.rememberArtworkRequest
import org.jetbrains.compose.resources.stringResource
import com.raulshma.jellyplay.feature.settings.generated.resources.Res
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_admin_badge
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_connected_server
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_member_badge
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_newsletter_cd
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_power_user_mode
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_power_user_mode_desc
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_search_placeholder
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_switch_user

/** The settings-root entrance scalar (decision 9): ONE Animatable for the
 * whole pane, provided by SettingsBrowsePane; sections read it through
 * Modifier.detailEntrance with their declaration step as itemIndex. */
internal val LocalSettingsEntranceProgress =
    staticCompositionLocalOf<androidx.compose.animation.core.Animatable<Float, androidx.compose.animation.core.AnimationVector1D>?> { null }

/**
 * Pill-shaped admin/member role badge. Used in the account [SettingsGroup] header and the
 * [SettingsProfileBanner]. Defaults mirror the group-header padding; the banner passes tighter
 * padding via [horizontalPadding]/[verticalPadding].
 */
@Composable
internal fun RoleBadge(
    isAdmin: Boolean,
    modifier: Modifier = Modifier,
    horizontalPadding: androidx.compose.ui.unit.Dp = 8.dp,
    verticalPadding: androidx.compose.ui.unit.Dp = 2.dp,
) {
    // Solid container (not @0.5 wash): the translucent plum wash flattened
    // against its plum on-color in Expressive dark (~1.65:1); the scheme's
    // container/on-container pair is designed to contrast solid.
    val container = if (isAdmin) MaterialTheme.colorScheme.tertiaryContainer
    else MaterialTheme.colorScheme.surfaceContainerHighest
    val onContainer = if (isAdmin) MaterialTheme.colorScheme.onTertiaryContainer
    else MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        modifier = modifier
            .clip(CircleShape)
            .background(container)
            .padding(horizontal = horizontalPadding, vertical = verticalPadding),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(
            imageVector = if (isAdmin) Tabler.Outline.Shield else Tabler.Outline.User,
            contentDescription = null,
            tint = onContainer,
            modifier = Modifier.size(11.dp),
        )
        Text(
            text = stringResource(if (isAdmin) Res.string.settings_admin_badge else Res.string.settings_member_badge),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Medium,
            color = onContainer,
        )
    }
}

@Composable
internal fun SettingsProfileBanner(
    userName: String,
    currentUser: UserInfo?,
    serverAddress: String?,
    isAdmin: Boolean,
    /**
     * The plugin's newsletter entry (the trailing News icon) — hidden while
     * the probe lacks the feature or the user's `newsletter` toggle is off
     * (the banner keeps its two-icon rhythm absent the entry).
     */
    newsletterVisible: Boolean,
    onNewsletterClick: () -> Unit,
    onUserManagementClick: () -> Unit,
    onServerManagementClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val avatarUrl = remember(serverAddress, currentUser) {
        if (!serverAddress.isNullOrBlank() && currentUser != null) {
            val url = buildUserImageUrl(
                baseUrl = serverAddress,
                userId = currentUser.id,
                imageType = "Primary",
                maxWidth = 160,
                tag = currentUser.primaryImageTag,
            )
            url.ifBlank { null }
        } else null
    }

    val isLight = LocalIsLightTheme.current
    val isTv = LocalTvMode.current
    val appearance = LocalThemeAppearance.current
    val panelStroke = appearance.panelHairline()
    val bannerShape = appearance.shape(AppearanceShape.MEDIUM, ShapeCache.smooth24)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .then(if (isLight && !appearance.flatPanels) Modifier.shadow(2.dp, bannerShape) else Modifier)
            .clip(bannerShape)
            .background(settingsGroupContainerColor())
            .then(
                panelStroke?.let { Modifier.border(it, bannerShape) }
                    ?: Modifier.lightModeHairlineBorder(bannerShape),
            )
            .padding(
                horizontal = appearance.spacing.groupPaddingHorizontal ?: 16.dp,
                vertical = appearance.spacing.groupPaddingVertical ?: 14.dp,
            ),
    ) {
        // Profile Info Row
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Avatar (Clean circle without flashy border). The initial
            // renders UNDER the image unconditionally (V-55): a 404'd or
            // still-loading avatar previously left a blank grey disc,
            // while a loaded one simply covers the letter.
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = if (userName.isNotBlank()) userName.take(1).uppercase() else "U",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = if (appearance.flatPanels) {
                        MaterialTheme.colorScheme.onSurface
                    } else {
                        MaterialTheme.colorScheme.primary
                    },
                )
                val avatarRequest = rememberArtworkRequest(avatarUrl)
                if (avatarUrl != null) {
                    AsyncImage(
                        model = avatarRequest,
                        contentDescription = userName,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }

            Spacer(Modifier.width(12.dp))

            // Name, Role & Server Status
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = userName,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = appearance.typography.sectionTitleWeight,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    RoleBadge(
                        isAdmin = isAdmin,
                        horizontalPadding = 6.dp,
                        verticalPadding = 1.dp,
                    )
                }

                Spacer(Modifier.height(3.dp))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .clip(CircleShape)
                        .then(
                            if (!isTv) Modifier.clickable(onClick = onServerManagementClick)
                            else Modifier,
                        )
                        .padding(vertical = 1.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            // Light-aware green: #4CAF50 measured 2.78:1 on light
                            // group fills; the deeper step passes on white.
                            .background(if (isLight) Color(0xFF2E7D32) else Color(0xFF4CAF50)),
                    )
                    Text(
                        text = serverAddress?.takeIf { it.isNotBlank() } ?: stringResource(Res.string.settings_connected_server),
                        style = appearance.monoStyleOr(MaterialTheme.typography.bodySmall),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            // Trailing Action Icons
            Row(
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SettingsIconButton(
                    onClick = onUserManagementClick,
                    icon = Tabler.Outline.Users,
                    contentDescription = stringResource(Res.string.settings_switch_user),
                    iconSize = 19.dp,
                )
                if (newsletterVisible) {
                    SettingsIconButton(
                        onClick = onNewsletterClick,
                        icon = Tabler.Outline.News,
                        contentDescription = stringResource(Res.string.settings_newsletter_cd),
                        iconSize = 19.dp,
                    )
                }
            }
        }
    }
}

/**
 * Compact hero-styled toggle card for Power User Mode. Visually contiguous with the profile
 * banner above it and the [SettingsGroup] cards below — same smooth24 container,
 * [settingsGroupContainerColor] fill, hairline border and light-mode shadow — but a single
 * compact row: the group-header icon tile (tints primary while enabled) and a shrunken switch
 * instead of a full-height ListItem, so the toggle reads as part of the hero cluster rather
 * than a detached list row.
 */
@Composable
internal fun PowerUserModeCard(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val isLight = LocalIsLightTheme.current
    val tvFocusState = rememberTvFocusState(focusedScale = AnimationTokens.TvFocusScaleControl)
    val interactionSource = remember { MutableInteractionSource() }
    val confirmHaptic = rememberConfirmHaptic()

    val appearance = LocalThemeAppearance.current
    val panelStroke = appearance.panelHairline()
    val (iconTileTarget, iconTintTarget) = appearance.selectionTileColors(
        active = checked,
        legacyActiveBg = MaterialTheme.colorScheme.primary.copy(alpha = 0.15f),
        legacyInactiveBg = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.05f),
        legacyActiveTint = MaterialTheme.colorScheme.primary,
        legacyInactiveTint = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    val iconTint by animateColorAsState(
        targetValue = iconTintTarget,
        animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
        label = "powerUserIconTint",
    )
    val iconTileColor by animateColorAsState(
        targetValue = iconTileTarget,
        animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
        label = "powerUserIconTile",
    )

    val cardShape = appearance.shape(AppearanceShape.MEDIUM, ShapeCache.smooth24)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .then(if (isLight && !appearance.flatPanels) Modifier.shadow(2.dp, cardShape) else Modifier)
            .pressScale(
                interactionSource = interactionSource,
                defaultScale = AnimationTokens.CompactRowPressScale,
                spec = MaterialTheme.motionScheme.fastSpatialSpec(),
            )
            .tvFocusIndicator(tvFocusState, cardShape)
            .clip(cardShape)
            .background(settingsGroupContainerColor())
            .then(
                panelStroke?.let { Modifier.border(it, cardShape) }
                    ?: Modifier.lightModeHairlineBorder(cardShape),
            )
            .then(tvFocusState.focusModifier)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
            ) {
                confirmHaptic()
                onCheckedChange(!checked)
            }
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(30.dp)
                .clip(appearance.shape(AppearanceShape.SMALL, ShapeCache.smooth12))
                .background(iconTileColor),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Tabler.Outline.AdjustmentsHorizontal,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(17.dp),
            )
        }

        Spacer(Modifier.width(10.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stringResource(Res.string.settings_power_user_mode),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = appearance.typography.sectionTitleWeight,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(1.dp))
            // Two lines (V-55): the one-line cap ellipsized the description
            // against the switch on every narrow width.
            Text(
                text = stringResource(Res.string.settings_power_user_mode_desc),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }

        Spacer(Modifier.width(8.dp))

        // The row itself is the tap target; the switch is a display-only affordance shrunk
        // below M3's 48dp minimum so the card stays one compact row tall.
        CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides 0.dp) {
            Switch(
                checked = checked,
                onCheckedChange = null,
                modifier = Modifier.scale(0.8f),
                // The canonical OFF-state ink (one resolver, no re-fold).
                colors = settingsSwitchColors(),
            )
        }
    }
}

/**
 * Section scaffold: one lazy item wrapped in the staggered entrance, headed
 * by the section's declared non-clickable category header when it leads one
 * ([SETTINGS_ENTRANCE_SECTIONS]' `headerRes` — the group-grain carrier of the
 * root's category taxonomy, ADR-0017). The single step index derives from the
 * same ordered declaration — one taxonomy across phone/TV/desktop — so
 * inserting a section renumbers the followers automatically. Hoisted out of
 * [SettingsScreen] so `isTv` arrives as an explicit parameter; the
 * entrance-step key check still throws on undeclared keys.
 */
internal fun LazyListScope.settingsSection(
    key: String,
    isTv: Boolean,
    content: @Composable () -> Unit,
) {
    val step = requireNotNull(settingsEntranceStep(key)) {
        "undeclared settings entrance section '$key' — add it to SETTINGS_ENTRANCE_SECTIONS"
    }
    val header = SETTINGS_ENTRANCE_SECTIONS.first { it.key == key }.headerRes
    item(key = key) {
        val entrance = LocalSettingsEntranceProgress.current
        Column(
            modifier = if (entrance != null) {
                Modifier.detailEntrance(progress = { entrance.value }, itemIndex = step)
            } else {
                Modifier
            },
        ) {
            if (header != null) {
                SettingsCategoryHeader(title = stringResource(header))
            }
            content()
        }
    }
}

/**
 * One non-clickable settings-root category header (ADR-0017's flat root):
 * a plain label row above the entrance/action rows of its category. Renders
 * on every surface; on TV it is an ordinary unfocusable Text the D-pad steps
 * over (no focus target of its own).
 */
@Composable
internal fun SettingsCategoryHeader(title: String) {
    val flatPanels = LocalThemeAppearance.current.flatPanels
    Text(
        text = title,
        style = if (flatPanels) MaterialTheme.typography.labelMedium else MaterialTheme.typography.labelLarge,
        fontWeight = if (flatPanels) FontWeight.Medium else FontWeight.SemiBold,
        // Neutral ink in both arms (weight/size carry the hierarchy): primary
        // as a label measured under AA in light schemes (Soothing ocean
        // ~3.8:1, Synthwave violet ~3.7:1), while onSurfaceVariant passes on
        // the background in every scheme.
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 4.dp, top = 6.dp, bottom = 2.dp),
    )
}


@Composable
internal fun SettingsIconButton(
    onClick: () -> Unit,
    icon: ImageVector,
    contentDescription: String,
    modifier: Modifier = Modifier,
    tint: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    iconSize: androidx.compose.ui.unit.Dp = 20.dp,
) {
    val isTv = LocalTvMode.current
    if (isTv) {
        val focusState = rememberTvFocusState(focusedScale = AnimationTokens.TvFocusScaleEmphasis)
        Box(
            modifier = modifier
                .size(36.dp)
                .then(focusState.focusModifier)
                .tvFocusIndicator(focusState, LocalThemeAppearance.current.shape(AppearanceShape.SMALL, ShapeCache.smooth10))
                .clickable(onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                icon,
                contentDescription = contentDescription,
                modifier = Modifier.size(iconSize),
                tint = tint,
            )
        }
    } else {
        IconButton(onClick = onClick, modifier = modifier) {
            Icon(
                icon,
                contentDescription = contentDescription,
                modifier = Modifier.size(iconSize),
                tint = tint,
            )
        }
    }
}

@Composable
internal fun SettingsTvCollapsedSearchRow(
    onSearchClicked: () -> Unit,
    searchBoxFocusRequester: FocusRequester,
    modifier: Modifier = Modifier,
) {
    val appearance = LocalThemeAppearance.current
    val searchShape = appearance.shape(AppearanceShape.SMALL, ShapeCache.smooth16)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(56.dp)
            .appearanceBorder(
                appearance.bundleBorder(
                    androidx.compose.foundation.BorderStroke(
                        width = 1.dp,
                        color = if (appearance.flatPanels) {
                            MaterialTheme.colorScheme.outline
                        } else {
                            hairlineBorderColor()
                        },
                    ),
                ),
                searchShape,
            )
            .background(
                color = groupedItemContainerColor(),
                shape = searchShape
            )
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val searchBoxFocusState = rememberTvFocusState(focusedScale = AnimationTokens.TvFocusScaleControl)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .focusRequester(searchBoxFocusRequester)
                .then(searchBoxFocusState.focusModifier)
                .tvFocusIndicator(searchBoxFocusState, appearance.shape(AppearanceShape.SMALL, ShapeCache.smooth12))
                .clickable(onClick = onSearchClicked)
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Tabler.Outline.Search,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.width(12.dp))
            Text(
                text = stringResource(Res.string.settings_search_placeholder),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

package com.raulshma.jellyplay.navigation.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.NavKey
import com.composables.icons.tabler.Tabler
import com.composables.icons.tabler.outline.Search
import com.raulshma.jellyplay.core.designsystem.theme.AppearanceShape
import com.raulshma.jellyplay.core.designsystem.theme.LocalThemeAppearance
import com.raulshma.jellyplay.core.designsystem.theme.ShapeCache
import com.raulshma.jellyplay.core.designsystem.theme.chromeActiveContainerColor
import com.raulshma.jellyplay.core.designsystem.theme.chromeActiveContentColor
import com.raulshma.jellyplay.core.designsystem.theme.chromeBorder
import com.raulshma.jellyplay.core.designsystem.theme.shape
import com.raulshma.jellyplay.core.ui.components.focusIndicator
import com.raulshma.jellyplay.core.ui.feedback.rememberSelectionTickHaptic
import com.raulshma.jellyplay.navigation.NavIcon
import com.raulshma.jellyplay.core.ui.navigation.Route

/**
 * Material Design 3 Expressive Floating Navigation Bar (Google Photos redesign style).
 *
 * Consists of:
 * 1. A floating main capsule pill holding top-level navigation items (e.g. Home, Library, Live TV)
 *    and an integrated right action pill button ("Create" / Quick action).
 * 2. A standalone floating circular Search FAB docked beside the main capsule.
 */
@Composable
fun ExpressiveFloatingNavigationBar(
    routes: Map<Route, String>,
    currentTopLevel: NavKey,
    onNavigate: (Route) -> Unit,
    showLabels: Boolean,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainer,
    isOverflowExpanded: Boolean = false,
    onOverflowToggle: (Boolean) -> Unit = {},
    downloadCount: Int = 0,
    modifier: Modifier = Modifier,
) {
    // Separate Search route if present in top level routes
    val searchEntry = routes.entries.find { it.key is Route.Search }
    val mainRoutes = routes.filterKeys { it !is Route.Search }

    // Floating-chrome tokens: Expressive paints the design's dual-pill
    // chrome (90% under a ghost border, active tab on secondaryContainer
    // with primary ink); Minimal is fully opaque under a solid hairline on
    // the plain radius scale, its selected row on accentSurface with text
    // ink — never an accent wash. Legacy translucent pill elsewhere.
    val scheme = MaterialTheme.colorScheme
    val appearance = LocalThemeAppearance.current
    val chrome = appearance.floatingChrome
    val pillAlpha = chrome.surfaceAlpha ?: 0.85f
    val pillBorder = appearance.chromeBorder(scheme.onSurface.copy(alpha = 0.08f))
    val pillShadow = if (chrome.flatCapsules) 0.dp else 6.dp
    val pillTonal = if (chrome.flatCapsules) 0.dp else 2.dp
    val pillTonalMore = if (chrome.flatCapsules) 0.dp else 3.dp
    val activeContainer = appearance.chromeActiveContainerColor(
        scheme.primaryContainer.copy(alpha = 0.85f),
    )
    val activeContent = appearance.chromeActiveContentColor(scheme.onPrimaryContainer)
    val utilityContent = if (chrome.utilityContentMuted) scheme.onSurfaceVariant else scheme.onSurface
    val utilitySelectedBg = appearance.chromeActiveContainerColor(scheme.primaryContainer)
    val navIconSize = chrome.iconSize ?: 24.dp
    // Compact chrome tokens (Minimal): shorter capsule and tighter item
    // padding; legacy 56/14/10dp elsewhere. Unlabelled items derive −4dp
    // from the labelled token so icon-only items stay narrower.
    val capsuleHeight = chrome.capsuleHeight ?: 56.dp
    val itemHorizontalPadding = chrome.itemHorizontalPadding ?: 14.dp
    val itemHorizontalPaddingUnlabelled =
        if (chrome.itemHorizontalPadding != null) itemHorizontalPadding - 4.dp else 10.dp
    val itemVerticalPadding = chrome.itemVerticalPadding ?: 10.dp
    val capsuleShape = appearance.shape(AppearanceShape.MEDIUM, ShapeCache.smoothPill)
    val chipShape = appearance.shape(AppearanceShape.SMALL, CircleShape)

    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
            // ── 1. Main Navigation Capsule Pill ──
            Surface(
                shape = capsuleShape,
                color = containerColor.copy(alpha = pillAlpha),
                tonalElevation = pillTonal,
                shadowElevation = pillShadow,
                border = pillBorder,
                modifier = Modifier.height(capsuleHeight)
            ) {
                Row(
                    modifier = Modifier
                        .animateContentSize(animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec())
                        .fillMaxHeight()
                        .padding(horizontal = 6.dp, vertical = 3.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    mainRoutes.forEach { (route, label) ->
                        androidx.compose.runtime.key(route) {
                            // Selection tick on tab pick (gated by the haptics
                            // preference); confirm-grade would overstate a
                            // tab switch.
                            val selectionTick = rememberSelectionTickHaptic()
                            val selected = route == currentTopLevel
                            val activeContainerColor = if (selected) {
                                activeContainer
                            } else {
                                Color.Transparent
                            }
                            val contentColor by animateColorAsState(
                                targetValue = if (selected) {
                                    activeContent
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
                                label = "navItemColor"
                            )

                            // Only the active item shows a label — unselected
                            // items stay icon-only. Suppressed entirely when the
                            // user has disabled nav-bar labels. Search and the
                            // ⋮ "More" toggle below never carry a label.
                            val shouldShowLabel = selected && showLabels

                            Surface(
                                shape = chipShape,
                                color = activeContainerColor,
                                modifier = Modifier
                                    .focusIndicator(chipShape)
                                    .clickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null,
                                        onClick = {
                                            if (route != currentTopLevel) selectionTick()
                                            onNavigate(route)
                                        }
                                    )
                            ) {
                                Row(
                                    modifier = Modifier
                                        .animateContentSize(animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec())
                                        .padding(
                                            horizontal = if (shouldShowLabel) itemHorizontalPadding else itemHorizontalPaddingUnlabelled,
                                            vertical = itemVerticalPadding
                                        ),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    NavIcon(route, label, selected = selected, tint = contentColor, iconSize = navIconSize)
                                    if (shouldShowLabel) {
                                        Text(
                                            text = label,
                                            color = contentColor,
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = if (selected) {
                                                chrome.selectedLabelWeight ?: FontWeight.Bold
                                            } else {
                                                chrome.unselectedLabelWeight ?: FontWeight.Medium
                                            },
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // ── 2. Joined action pill: Search + "More" toggle ──
            // Two circular tap targets sharing one bordered capsule container.
            // The container stays neutral; each side highlights individually so
            // tapping one doesn't select the whole badge.
            if (searchEntry != null) {
                val isSearchSelected = currentTopLevel is Route.Search
                val searchTint by animateColorAsState(
                    targetValue = if (isSearchSelected) {
                        activeContent
                    } else {
                        utilityContent
                    },
                    animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
                    label = "searchIconTint",
                )
                val moreTint by animateColorAsState(
                    targetValue = if (isOverflowExpanded) {
                        activeContent
                    } else {
                        utilityContent
                    },
                    animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
                    label = "moreIconTint",
                )
                val searchBg by animateColorAsState(
                    targetValue = if (isSearchSelected) {
                        utilitySelectedBg
                    } else {
                        Color.Transparent
                    },
                    animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
                    label = "searchBg",
                )
                val moreBg by animateColorAsState(
                    targetValue = if (isOverflowExpanded) {
                        utilitySelectedBg
                    } else {
                        Color.Transparent
                    },
                    animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
                    label = "moreBg",
                )

                Surface(
                    shape = capsuleShape,
                    color = containerColor.copy(alpha = pillAlpha),
                    tonalElevation = pillTonalMore,
                    shadowElevation = pillShadow,
                    border = pillBorder,
                    modifier = Modifier.height(capsuleHeight),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxHeight()
                            .padding(horizontal = 4.dp, vertical = 2.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        // Search (direct tab switch) — own highlight.
                        Box(
                            modifier = Modifier
                                .size(42.dp)
                                .focusIndicator(chipShape)
                                .background(searchBg, chipShape)
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    onClick = { onNavigate(searchEntry.key) },
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Tabler.Outline.Search,
                                contentDescription = searchEntry.value,
                                tint = searchTint,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                        // "More" toggle — own highlight, expands overflow.
                        Box(
                            modifier = Modifier
                                .size(42.dp)
                                .focusIndicator(chipShape)
                                .background(moreBg, chipShape)
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    onClick = { onOverflowToggle(!isOverflowExpanded) },
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            MoreToggleIcon(
                                isExpanded = isOverflowExpanded,
                                tint = moreTint,
                                badgeCount = downloadCount,
                            )
                        }
                    }
                }
            } else {
                // No Search route in this nav set — still expose "More".
                val moreFabColor by animateColorAsState(
                    targetValue = if (isOverflowExpanded) {
                        utilitySelectedBg
                    } else {
                        containerColor.copy(alpha = pillAlpha)
                    },
                    animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
                    label = "moreFabColor",
                )
                Surface(
                    shape = capsuleShape,
                    color = moreFabColor,
                    tonalElevation = pillTonalMore,
                    shadowElevation = pillShadow,
                    border = pillBorder,
                    modifier = Modifier
                        .size(capsuleHeight)
                        .focusIndicator(capsuleShape)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = { onOverflowToggle(!isOverflowExpanded) },
                        ),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        MoreToggleIcon(
                            isExpanded = isOverflowExpanded,
                            tint = if (isOverflowExpanded) {
                                activeContent
                            } else {
                                utilityContent
                            },
                            badgeCount = downloadCount,
                        )
                    }
                }
            }
        }
    }

package com.raulshma.jellyplay.navigation.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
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
import com.raulshma.jellyplay.core.designsystem.theme.LocalThemeVariant
import com.raulshma.jellyplay.core.designsystem.theme.ShapeCache
import com.raulshma.jellyplay.core.designsystem.theme.ThemeVariant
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

    // Expressive paints the design's dual-pill chrome: surfaceContainer at
    // 90% under a 1dp outlineVariant/40 ghost border, no shadow (tonal
    // layering), and the active tab on secondaryContainer with primary ink.
    val scheme = MaterialTheme.colorScheme
    val expressive = LocalThemeVariant.current == ThemeVariant.EXPRESSIVE
    val pillAlpha = if (expressive) 0.90f else 0.85f
    val pillBorderColor = if (expressive) {
        scheme.outlineVariant.copy(alpha = 0.4f)
    } else {
        scheme.onSurface.copy(alpha = 0.08f)
    }
    val pillShadow = if (expressive) 0.dp else 6.dp
    val pillTonal = if (expressive) 0.dp else 2.dp
    val pillTonalMore = if (expressive) 0.dp else 3.dp
    val activeContainer = if (expressive) scheme.secondaryContainer else scheme.primaryContainer.copy(alpha = 0.85f)
    val activeContent = if (expressive) scheme.primary else scheme.onPrimaryContainer
    val utilityContent = if (expressive) scheme.onSurfaceVariant else scheme.onSurface
    val utilitySelectedBg = if (expressive) scheme.secondaryContainer else scheme.primaryContainer
    val navIconSize = if (expressive) 20.dp else 24.dp

    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
            // ── 1. Main Navigation Capsule Pill ──
            Surface(
                shape = ShapeCache.smoothPill,
                color = containerColor.copy(alpha = pillAlpha),
                tonalElevation = pillTonal,
                shadowElevation = pillShadow,
                border = BorderStroke(
                    width = 1.dp,
                    color = pillBorderColor
                ),
                modifier = Modifier.height(56.dp)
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
                                shape = CircleShape,
                                color = activeContainerColor,
                                modifier = Modifier
                                    .focusIndicator(CircleShape)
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
                                            horizontal = if (shouldShowLabel) 14.dp else 10.dp,
                                            vertical = 10.dp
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
                                            fontWeight = when {
                                                !selected -> FontWeight.Medium
                                                expressive -> FontWeight.SemiBold
                                                else -> FontWeight.Bold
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
                    shape = ShapeCache.smoothPill,
                    color = containerColor.copy(alpha = pillAlpha),
                    tonalElevation = pillTonalMore,
                    shadowElevation = pillShadow,
                    border = BorderStroke(
                        width = 1.dp,
                        color = pillBorderColor,
                    ),
                    modifier = Modifier.height(56.dp),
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
                                .focusIndicator(CircleShape)
                                .background(searchBg, CircleShape)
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
                                .focusIndicator(CircleShape)
                                .background(moreBg, CircleShape)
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
                    shape = CircleShape,
                    color = moreFabColor,
                    tonalElevation = pillTonalMore,
                    shadowElevation = pillShadow,
                    border = BorderStroke(
                        width = 1.dp,
                        color = pillBorderColor,
                    ),
                    modifier = Modifier
                        .size(56.dp)
                        .focusIndicator(CircleShape)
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

package com.raulshma.jellyplay.feature.admin.dashboard.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.composables.icons.tabler.Tabler
import com.composables.icons.tabler.outline.Archive
import com.composables.icons.tabler.outline.ChartBar
import com.composables.icons.tabler.outline.Broadcast
import com.composables.icons.tabler.outline.Clock
import com.composables.icons.tabler.outline.DeviceDesktop
import com.composables.icons.tabler.outline.FileText
import com.composables.icons.tabler.outline.Graph
import com.composables.icons.tabler.outline.Sparkles
import com.composables.icons.tabler.outline.PlayerPlay
import com.composables.icons.tabler.outline.Puzzle
import com.composables.icons.tabler.outline.Transform
import com.composables.icons.tabler.outline.Users
import com.composables.icons.tabler.outline.Trash
import com.composables.icons.tabler.outline.EyeOff
import com.composables.icons.tabler.outline.Tool
import com.raulshma.jellyplay.core.designsystem.theme.AnimationTokens
import com.raulshma.jellyplay.core.designsystem.theme.ShapeCache
import com.raulshma.jellyplay.core.ui.animation.isReducedMotion
import com.raulshma.jellyplay.core.ui.animation.pressScaleValueForLogic
import com.raulshma.jellyplay.core.ui.components.focusIndicator
import com.raulshma.jellyplay.feature.admin.generated.resources.Res
import com.raulshma.jellyplay.feature.admin.generated.resources.admin_backups_title
import com.raulshma.jellyplay.feature.admin.generated.resources.admin_devices_title
import com.raulshma.jellyplay.feature.admin.generated.resources.admin_logs_title
import com.raulshma.jellyplay.feature.admin.generated.resources.admin_plugins_title
import com.raulshma.jellyplay.feature.admin.generated.resources.admin_qa_statistics
import com.raulshma.jellyplay.feature.admin.generated.resources.admin_qa_tasks
import com.raulshma.jellyplay.feature.admin.generated.resources.admin_qa_watched
import com.raulshma.jellyplay.feature.admin.generated.resources.admin_quick_access
import com.raulshma.jellyplay.feature.admin.generated.resources.admin_stale_media_title
import com.raulshma.jellyplay.feature.admin.generated.resources.admin_users_title
import com.raulshma.jellyplay.feature.admin.generated.resources.admin_hidden_title
import com.raulshma.jellyplay.feature.admin.generated.resources.admin_maintenance_title
import com.raulshma.jellyplay.feature.admin.generated.resources.admin_seerrautomation_title
import com.raulshma.jellyplay.feature.admin.generated.resources.admin_catchup_title
import com.raulshma.jellyplay.feature.admin.generated.resources.admin_ops_usage_title
import com.raulshma.jellyplay.feature.admin.generated.resources.admin_ops_whatsnew_title
import com.raulshma.jellyplay.feature.admin.generated.resources.jellyplay_an_title
import com.raulshma.jellyplay.feature.admin.generated.resources.jellyplay_bc_title
import com.raulshma.jellyplay.feature.admin.generated.resources.jellyplay_tr_title

@Composable
fun QuickActionsSection(
    onScheduledTasks: () -> Unit,
    onDevices: () -> Unit,
    onLogs: () -> Unit,
    onUserStatistics: () -> Unit = {},
    onStaleMedia: () -> Unit = {},
    onWatchedMediaCleanup: () -> Unit = {},
    onPlugins: () -> Unit = {},
    onUsers: () -> Unit = {},
    onBackups: () -> Unit = {},
    /**
     * The JellyPlay companion-plugin transcodes monitor. [showTranscodes]
     * is the plugin gate (AVAILABLE + `transcodes` feature) — when off the tile
     * does not render and the row stays exactly as it was on a stock server.
     */
    showTranscodes: Boolean = false,
    onTranscodes: () -> Unit = {},
    /**
     * The JellyPlay companion-plugin broadcast composer.
     * [showBroadcast] is the plugin gate (AVAILABLE + `events` feature —
     * broadcasts ride the events stream); when off the tile does not render.
     * The plugin tiles share their own trailing row so a stock server's
     * three-tile rows stay untouched.
     */
    showBroadcast: Boolean = false,
    onBroadcast: () -> Unit = {},
    /**
     * The JellyPlay companion-plugin analytics dashboard.
     * [showAnalytics] is the plugin gate (AVAILABLE + `analytics` feature);
     * when off the tile does not render.
     */
    showAnalytics: Boolean = false,
    onAnalytics: () -> Unit = {},
    /** The cross-user Hidden Content editor tile, gated on `hidden-content`. */
    showHiddenContent: Boolean = false,
    onHiddenContent: () -> Unit = {},
    /** The Maintenance Mode tile, gated on `maintenance-mode`. */
    showMaintenance: Boolean = false,
    onMaintenance: () -> Unit = {},
    /** The Seerr automations tile, gated on `seerr-automations`. */
    showSeerrAutomations: Boolean = false,
    onSeerrAutomations: () -> Unit = {},
    /** The Catch Up admin tile, gated on `catch-up`. */
    showCatchUp: Boolean = false,
    onCatchUp: () -> Unit = {},
    /** What's New tile, gated on plugin presence. */
    showWhatsNew: Boolean = false,
    onWhatsNew: () -> Unit = {},
    /** Usage Stats tile, gated on `usage-stats`. */
    showUsageStats: Boolean = false,
    onUsageStats: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
        Text(
            stringResource(Res.string.admin_quick_access),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(start = 12.dp),
        )
        Spacer(Modifier.height(12.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            QuickActionButton(
                // Chart, not people (V-58): the Users glyph belongs to the
                // Users tile below; Statistics is play-count data.
                icon = Tabler.Outline.ChartBar,
                label = stringResource(Res.string.admin_qa_statistics),
                iconBackgroundColor = MaterialTheme.colorScheme.primaryContainer,
                iconTint = MaterialTheme.colorScheme.onPrimaryContainer,
                onClick = onUserStatistics,
                modifier = Modifier.weight(1f),
            )
            QuickActionButton(
                // Clock, not a play triangle (V-58): scheduled tasks are
                // time-driven jobs, not playback.
                icon = Tabler.Outline.Clock,
                label = stringResource(Res.string.admin_qa_tasks),
                iconBackgroundColor = MaterialTheme.colorScheme.secondaryContainer,
                iconTint = MaterialTheme.colorScheme.onSecondaryContainer,
                onClick = onScheduledTasks,
                modifier = Modifier.weight(1f),
            )
            QuickActionButton(
                icon = Tabler.Outline.DeviceDesktop,
                label = stringResource(Res.string.admin_devices_title),
                iconBackgroundColor = MaterialTheme.colorScheme.tertiaryContainer,
                iconTint = MaterialTheme.colorScheme.onTertiaryContainer,
                onClick = onDevices,
                modifier = Modifier.weight(1f),
            )
        }
        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            QuickActionButton(
                icon = Tabler.Outline.FileText,
                label = stringResource(Res.string.admin_logs_title),
                iconBackgroundColor = MaterialTheme.colorScheme.primaryContainer,
                iconTint = MaterialTheme.colorScheme.onPrimaryContainer,
                onClick = onLogs,
                modifier = Modifier.weight(1f),
            )
            QuickActionButton(
                icon = Tabler.Outline.Trash,
                label = stringResource(Res.string.admin_stale_media_title),
                iconBackgroundColor = MaterialTheme.colorScheme.secondaryContainer,
                iconTint = MaterialTheme.colorScheme.onSecondaryContainer,
                onClick = onStaleMedia,
                modifier = Modifier.weight(1f),
            )
            QuickActionButton(
                icon = Tabler.Outline.EyeOff,
                label = stringResource(Res.string.admin_qa_watched),
                iconBackgroundColor = MaterialTheme.colorScheme.tertiaryContainer,
                iconTint = MaterialTheme.colorScheme.onTertiaryContainer,
                onClick = onWatchedMediaCleanup,
                modifier = Modifier.weight(1f),
            )
        }
        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            QuickActionButton(
                icon = Tabler.Outline.Users,
                label = stringResource(Res.string.admin_users_title),
                iconBackgroundColor = MaterialTheme.colorScheme.secondaryContainer,
                iconTint = MaterialTheme.colorScheme.onSecondaryContainer,
                onClick = onUsers,
                modifier = Modifier.weight(1f),
            )
            QuickActionButton(
                icon = Tabler.Outline.Tool,
                label = stringResource(Res.string.admin_plugins_title),
                iconBackgroundColor = MaterialTheme.colorScheme.primaryContainer,
                iconTint = MaterialTheme.colorScheme.onPrimaryContainer,
                onClick = onPlugins,
                modifier = Modifier.weight(1f),
            )
            QuickActionButton(
                icon = Tabler.Outline.Archive,
                label = stringResource(Res.string.admin_backups_title),
                iconBackgroundColor = MaterialTheme.colorScheme.tertiaryContainer,
                iconTint = MaterialTheme.colorScheme.onTertiaryContainer,
                onClick = onBackups,
                modifier = Modifier.weight(1f),
            )
        }
        // The JellyPlay companion-plugin tiles — each gated by its
        // own feature key, so the row composes only where the plugin exposes
        // at least one of them (a stock server never renders it).
        if (showTranscodes || showBroadcast || showAnalytics || showHiddenContent || showMaintenance || showSeerrAutomations || showCatchUp || showWhatsNew || showUsageStats) {
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (showTranscodes) {
                    QuickActionButton(
                        icon = Tabler.Outline.Transform,
                        label = stringResource(Res.string.jellyplay_tr_title),
                        iconBackgroundColor = MaterialTheme.colorScheme.primaryContainer,
                        iconTint = MaterialTheme.colorScheme.onPrimaryContainer,
                        onClick = onTranscodes,
                        modifier = Modifier.weight(1f),
                    )
                }
                if (showBroadcast) {
                    QuickActionButton(
                        icon = Tabler.Outline.Broadcast,
                        label = stringResource(Res.string.jellyplay_bc_title),
                        iconBackgroundColor = MaterialTheme.colorScheme.secondaryContainer,
                        iconTint = MaterialTheme.colorScheme.onSecondaryContainer,
                        onClick = onBroadcast,
                        modifier = Modifier.weight(1f),
                    )
                }
                if (showAnalytics) {
                    QuickActionButton(
                        icon = Tabler.Outline.Graph,
                        label = stringResource(Res.string.jellyplay_an_title),
                        iconBackgroundColor = MaterialTheme.colorScheme.tertiaryContainer,
                        iconTint = MaterialTheme.colorScheme.onTertiaryContainer,
                        onClick = onAnalytics,
                        modifier = Modifier.weight(1f),
                    )
                }
                if (showHiddenContent) {
                    QuickActionButton(
                        icon = Tabler.Outline.EyeOff,
                        label = stringResource(Res.string.admin_hidden_title),
                        iconBackgroundColor = MaterialTheme.colorScheme.primaryContainer,
                        iconTint = MaterialTheme.colorScheme.onPrimaryContainer,
                        onClick = onHiddenContent,
                        modifier = Modifier.weight(1f),
                    )
                }
                if (showMaintenance) {
                    QuickActionButton(
                        icon = Tabler.Outline.Tool,
                        label = stringResource(Res.string.admin_maintenance_title),
                        iconBackgroundColor = MaterialTheme.colorScheme.tertiaryContainer,
                        iconTint = MaterialTheme.colorScheme.onTertiaryContainer,
                        onClick = onMaintenance,
                        modifier = Modifier.weight(1f),
                    )
                }
                if (showSeerrAutomations) {
                    QuickActionButton(
                        icon = Tabler.Outline.Puzzle,
                        label = stringResource(Res.string.admin_seerrautomation_title),
                        iconBackgroundColor = MaterialTheme.colorScheme.secondaryContainer,
                        iconTint = MaterialTheme.colorScheme.onSecondaryContainer,
                        onClick = onSeerrAutomations,
                        modifier = Modifier.weight(1f),
                    )
                }
                if (showCatchUp) {
                    QuickActionButton(
                        icon = Tabler.Outline.Clock,
                        label = stringResource(Res.string.admin_catchup_title),
                        iconBackgroundColor = MaterialTheme.colorScheme.primaryContainer,
                        iconTint = MaterialTheme.colorScheme.onPrimaryContainer,
                        onClick = onCatchUp,
                        modifier = Modifier.weight(1f),
                    )
                }
                if (showWhatsNew) {
                    QuickActionButton(
                        icon = Tabler.Outline.Sparkles,
                        label = stringResource(Res.string.admin_ops_whatsnew_title),
                        iconBackgroundColor = MaterialTheme.colorScheme.secondaryContainer,
                        iconTint = MaterialTheme.colorScheme.onSecondaryContainer,
                        onClick = onWhatsNew,
                        modifier = Modifier.weight(1f),
                    )
                }
                if (showUsageStats) {
                    QuickActionButton(
                        icon = Tabler.Outline.Graph,
                        label = stringResource(Res.string.admin_ops_usage_title),
                        iconBackgroundColor = MaterialTheme.colorScheme.tertiaryContainer,
                        iconTint = MaterialTheme.colorScheme.onTertiaryContainer,
                        onClick = onUsageStats,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
private fun QuickActionButton(
    icon: ImageVector,
    label: String,
    iconBackgroundColor: androidx.compose.ui.graphics.Color,
    iconTint: androidx.compose.ui.graphics.Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = pressScaleValueForLogic(isPressed = isPressed, reducedMotion = isReducedMotion(), defaultScale = AnimationTokens.SmallControlPressScale),
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "quickActionScale",
    )

    Column(
        modifier = modifier
            // Focus indicator first: its elevation shadow must be drawn behind
            // the opaque fill and outside the clip, otherwise the glow is
            // clipped to the tile and painted over the fill as an inset rect.
            .focusIndicator(ShapeCache.smooth16)
            .clip(ShapeCache.smooth16)
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clickable(interactionSource = interactionSource, indication = null, onClick = onClick)
            .padding(vertical = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(CircleShape)
                .background(iconBackgroundColor),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                icon,
                contentDescription = label,
                modifier = Modifier.size(22.dp),
                tint = iconTint,
            )
        }
        Spacer(Modifier.height(10.dp))
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

package com.raulshma.jellyplay.feature.auth

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.composables.icons.tabler.Tabler
import com.composables.icons.tabler.outline.*
import com.raulshma.jellyplay.core.designsystem.theme.AnimationTokens
import com.raulshma.jellyplay.core.designsystem.theme.Dimensions
import com.raulshma.jellyplay.core.designsystem.theme.LocalIsSoothingTheme
import com.raulshma.jellyplay.core.designsystem.theme.LocalThemeAppearance
import com.raulshma.jellyplay.core.designsystem.theme.ShapeCache
import com.raulshma.jellyplay.core.designsystem.theme.backgroundBrush
import com.raulshma.jellyplay.core.designsystem.theme.detailEntrance
import com.raulshma.jellyplay.core.designsystem.theme.rememberAuthCardBorder
import com.raulshma.jellyplay.core.designsystem.theme.rememberDetailEntrance
import com.raulshma.jellyplay.core.designsystem.theme.settingsGroupCardColors
import com.raulshma.jellyplay.core.model.ServerHealth
import com.raulshma.jellyplay.core.model.ServerInfo
import com.raulshma.jellyplay.core.ui.adaptive.LocalAdaptiveInfo
import com.raulshma.jellyplay.core.ui.adaptive.contentPadding
import com.raulshma.jellyplay.core.ui.adaptive.itemSpacing
import com.raulshma.jellyplay.core.ui.animation.FadeThroughAnimatedContent
import com.raulshma.jellyplay.core.ui.components.AddListRow
import com.raulshma.jellyplay.core.ui.components.DotLabel
import com.raulshma.jellyplay.core.ui.components.ScreenEmptyState
import com.raulshma.jellyplay.core.ui.components.ScreenLoadingState
import com.raulshma.jellyplay.core.ui.components.clearFloatingNav
import com.raulshma.jellyplay.core.ui.components.focusIndicator
import com.raulshma.jellyplay.core.ui.components.rememberScreenBackgroundColorState
import com.raulshma.jellyplay.core.ui.tv.LocalTvMode
import com.raulshma.jellyplay.core.ui.tv.rememberTvFocusState
import com.raulshma.jellyplay.core.ui.tv.tryRequestFocus
import com.raulshma.jellyplay.core.ui.tv.tvFocusGroupRestorer
import com.raulshma.jellyplay.core.ui.tv.tvFocusIndicator
import com.raulshma.jellyplay.feature.auth.generated.resources.Res
import com.raulshma.jellyplay.feature.auth.generated.resources.auth_add_server
import com.raulshma.jellyplay.feature.auth.generated.resources.auth_app_name
import com.raulshma.jellyplay.feature.auth.generated.resources.auth_browse_local_library
import com.raulshma.jellyplay.feature.auth.generated.resources.auth_cancel
import com.raulshma.jellyplay.feature.auth.generated.resources.auth_local_library
import com.raulshma.jellyplay.feature.auth.generated.resources.auth_no_servers_added_desc
import com.raulshma.jellyplay.feature.auth.generated.resources.auth_no_servers_added_title
import com.raulshma.jellyplay.feature.auth.generated.resources.auth_remove
import com.raulshma.jellyplay.feature.auth.generated.resources.auth_remove_server
import com.raulshma.jellyplay.feature.auth.generated.resources.auth_remove_server_message
import com.raulshma.jellyplay.feature.auth.generated.resources.auth_remove_server_title
import com.raulshma.jellyplay.feature.auth.generated.resources.auth_restore_backup
import com.raulshma.jellyplay.feature.auth.generated.resources.server_health_checking
import com.raulshma.jellyplay.feature.auth.generated.resources.server_health_healthy
import com.raulshma.jellyplay.feature.auth.generated.resources.server_health_unreachable
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

@OptIn(ExperimentalMaterial3Api::class, androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ServerListScreen(
    onAddServer: () -> Unit,
    onServerSelected: (ServerInfo) -> Unit,
    /** Opens the restore-from-backup wizard; null hides the affordances (the
     *  signed-in shell keeps backup/restore inside settings instead). */
    onRestoreBackup: (() -> Unit)? = null,
    /** Opens the offline local library; null hides all entry points (signed-in server management). */
    onBrowseLocalLibrary: (() -> Unit)? = null,
    viewModel: AuthViewModel = koinViewModel(),
) {
    val servers by viewModel.servers.collectAsStateWithLifecycle()
    val serverHealth by viewModel.serverHealth.collectAsStateWithLifecycle()

    // `servers` is null only until the first database emission lands (see
    // AuthViewModel.servers) — the empty-list render below is reserved for a
    // CONFIRMED-empty list, not the pre-emission window.
    val savedServers = servers.orEmpty()

    val hasBackgroundBrush = LocalThemeAppearance.current.backgroundBrush() != null
    val backgroundColorState = rememberScreenBackgroundColorState()

    // One-shot reachability ping per saved server on screen entry.
    LaunchedEffect(savedServers.map { it.address }) {
        viewModel.checkServersHealth(savedServers)
    }

    Scaffold(
        containerColor = backgroundColorState.value,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(Res.string.auth_app_name)) },
                actions = {
                    if (onBrowseLocalLibrary != null) {
                        IconButton(onClick = onBrowseLocalLibrary) {
                            Icon(
                                Tabler.Outline.Books,
                                contentDescription = stringResource(Res.string.auth_browse_local_library),
                            )
                        }
                    }
                    if (onRestoreBackup != null) {
                        IconButton(onClick = onRestoreBackup) {
                            Icon(
                                Tabler.Outline.DatabaseImport,
                                contentDescription = stringResource(Res.string.auth_restore_backup),
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = if (hasBackgroundBrush) Color.Transparent else MaterialTheme.colorScheme.surface,
                    scrolledContainerColor = if (hasBackgroundBrush) Color.Transparent else MaterialTheme.colorScheme.surface,
                )
            )
        },
    ) { padding ->
        val adaptiveInfo = LocalAdaptiveInfo.current
        val isTv = LocalTvMode.current
        val contentPad = adaptiveInfo.contentPadding(isTv)
        val spacing = adaptiveInfo.itemSpacing(isTv)

        Box(modifier = Modifier.padding(padding).fillMaxSize()) {
            FadeThroughAnimatedContent(
                targetState = when {
                    servers == null -> "loading"
                    savedServers.isEmpty() -> "empty"
                    else -> "content"
                },
                label = "serverList",
            ) { face ->
            when (face) {
                "loading" -> {
                // First server-list emission still pending — neither the
                // empty surface nor the list yet (the former emptyList()
                // initial flashed the permanent "No servers added" state
                // during this window before the rows replaced it).
                ScreenLoadingState(modifier = Modifier.fillMaxSize())
                }
                "empty" -> {
                Column(modifier = Modifier.fillMaxSize()) {
                    Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                        ScreenEmptyState(
                            icon = Tabler.Outline.Server,
                            title = stringResource(Res.string.auth_no_servers_added_title),
                            description = stringResource(Res.string.auth_no_servers_added_desc),
                            actionLabel = stringResource(Res.string.auth_add_server),
                            onAction = onAddServer,
                            secondaryActionLabel = onRestoreBackup?.let { stringResource(Res.string.auth_restore_backup) },
                            onSecondaryAction = onRestoreBackup,
                        )
                    }
                    if (onBrowseLocalLibrary != null) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 88.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            TextButton(onClick = onBrowseLocalLibrary) {
                                Icon(
                                    Tabler.Outline.Books,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.size(8.dp))
                                Text(stringResource(Res.string.auth_browse_local_library))
                            }
                        }
                    }
                }
                }
                else -> {
                val firstItemFocusRequester = remember { FocusRequester() }
                LaunchedEffect(Unit) {
                    if (isTv) firstItemFocusRequester.tryRequestFocus("server_first")
                }
                val entrance = rememberDetailEntrance()
                LazyColumn(
                    modifier = Modifier.fillMaxSize().tvFocusGroupRestorer(),
                    contentPadding = PaddingValues(
                        start = contentPad,
                        end = contentPad,
                        top = contentPad,
                        bottom = contentPad + Dimensions.floatingNavHeight,
                    ),
                    verticalArrangement = Arrangement.spacedBy(spacing),
                ) {
                    itemsIndexed(savedServers, key = { _, it -> it.id }, contentType = { _, _ -> "server" }) { index, server ->
                        Box(modifier = Modifier.detailEntrance(progress = { entrance.value }, itemIndex = index)) {
                            ServerItem(
                                server = server,
                                health = serverHealth[server.address],
                                firstFocusModifier = if (index == 0) Modifier.focusRequester(firstItemFocusRequester) else Modifier,
                                onClick = { onServerSelected(server) },
                                onDelete = { viewModel.removeServer(server.id) },
                            )
                        }
                    }

                    if (onBrowseLocalLibrary != null) {
                        item(key = "local_library", contentType = "local_library") {
                            LocalLibraryListRow(onClick = onBrowseLocalLibrary)
                        }
                    }

                    // TV has no FAB, so the add action lives in the list.
                    if (isTv) {
                        item(key = "add_server", contentType = "add_server") {
                            AddListRow(
                                label = stringResource(Res.string.auth_add_server),
                                onClick = onAddServer,
                            )
                        }
                    }
                }
            }
            }
            }

            if (!isTv) {
                val fabFocusState = rememberTvFocusState(focusedScale = AnimationTokens.TvFocusScaleButton)
                // The signed-out auth host composes this screen with NO floating
                // nav bar at all — reserving its height there parked the FAB a
                // phantom bar-height above the bottom edge. clearFloatingNav
                // presence-gates the bar-height term and its ride-up offset
                // self-collapses where the nav is absent; includeSystemInset is
                // false because the Scaffold above already consumes the
                // navigationBars inset and hands it to this Box's padding.
                ExtendedFloatingActionButton(
                    onClick = onAddServer,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .then(fabFocusState.focusModifier)
                        .tvFocusIndicator(fabFocusState, ShapeCache.smooth16)
                        .padding(end = 16.dp)
                        .clearFloatingNav(includeSystemInset = false),
                    icon = { Icon(Tabler.Outline.Plus, contentDescription = null) },
                    text = { Text(stringResource(Res.string.auth_add_server)) },
                )
            }
        }
    }
}

@Composable
private fun LocalLibraryListRow(onClick: () -> Unit) {
    val shape = ShapeCache.smooth12
    val tvFocusState = rememberTvFocusState()
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .then(tvFocusState.focusModifier)
            .tvFocusIndicator(tvFocusState, shape)
            .focusIndicator(shape)
            .clickable(onClick = onClick),
        colors = settingsGroupCardColors(),
        shape = shape,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                Tabler.Outline.Books,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.size(12.dp))
            Text(
                text = stringResource(Res.string.auth_local_library),
                style = MaterialTheme.typography.titleMedium,
            )
        }
    }
}

@Composable
private fun ServerItem(
    server: ServerInfo,
    health: ServerHealth?,
    onClick: () -> Unit,
    onDelete: () -> Unit,
    firstFocusModifier: Modifier = Modifier,
) {
    var showDeleteConfirm by remember { mutableStateOf(false) }
    val isSoothing = LocalIsSoothingTheme.current
    val border = LocalThemeAppearance.current.rememberAuthCardBorder()

    // ShapeCache tokens already flatten to sharp corners while the synthwave
    // variant is active (the flag branch in ShapeCache), so only soothing's larger
    // radius needs a branch here.
    val shape = if (isSoothing) ShapeCache.smooth16 else ShapeCache.smooth12

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .then(firstFocusModifier)
            .focusIndicator(shape)
            .clickable(onClick = onClick),
        colors = settingsGroupCardColors(),
        shape = shape,
        border = border,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = server.name,
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(
                    text = server.address,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (health != null) {
                    Spacer(modifier = Modifier.size(6.dp))
                    ServerHealthBadge(health = health)
                }
            }
            val deleteFocusState = rememberTvFocusState()
            IconButton(
                onClick = { showDeleteConfirm = true },
                modifier = Modifier.then(deleteFocusState.focusModifier).tvFocusIndicator(deleteFocusState, CircleShape),
            ) {
                Icon(
                    Tabler.Outline.Trash,
                    contentDescription = stringResource(Res.string.auth_remove_server),
                    tint = MaterialTheme.colorScheme.error,
                )
            }
        }
    }

    if (showDeleteConfirm) {
        com.raulshma.jellyplay.core.ui.components.ConfirmDialog(
            title = stringResource(Res.string.auth_remove_server_title),
            message = stringResource(Res.string.auth_remove_server_message, server.name),
            confirmText = stringResource(Res.string.auth_remove),
            dismissText = stringResource(Res.string.auth_cancel),
            onConfirm = onDelete,
            onDismiss = { showDeleteConfirm = false },
        )
    }
}

@Composable
private fun ServerHealthBadge(
    health: ServerHealth,
) {
    val (dotColor, label) = when (health) {
        is ServerHealth.Healthy -> MaterialTheme.colorScheme.tertiary to
            stringResource(Res.string.server_health_healthy)
        is ServerHealth.Unreachable -> MaterialTheme.colorScheme.error to
            stringResource(Res.string.server_health_unreachable)
        is ServerHealth.Checking -> MaterialTheme.colorScheme.outline to
            stringResource(Res.string.server_health_checking)
        is ServerHealth.Unknown -> MaterialTheme.colorScheme.outline to
            stringResource(Res.string.server_health_checking)
    }
    DotLabel(text = label, dotColor = dotColor)
}

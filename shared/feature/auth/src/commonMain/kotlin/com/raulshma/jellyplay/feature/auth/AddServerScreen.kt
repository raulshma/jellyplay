package com.raulshma.jellyplay.feature.auth

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Alignment.Companion.CenterVertically
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.composables.icons.tabler.Tabler
import com.composables.icons.tabler.outline.*
import com.raulshma.jellyplay.core.designsystem.theme.AnimationTokens
import com.raulshma.jellyplay.core.designsystem.theme.LocalThemeAppearance
import com.raulshma.jellyplay.core.designsystem.theme.ShapeCache
import com.raulshma.jellyplay.core.designsystem.theme.fadedOutlineVariantColor
import com.raulshma.jellyplay.core.designsystem.theme.groupedItemContainerColor
import com.raulshma.jellyplay.core.designsystem.theme.groupedShape
import com.raulshma.jellyplay.core.designsystem.theme.houseTextFieldColors
import com.raulshma.jellyplay.core.designsystem.theme.primaryButtonColors
import com.raulshma.jellyplay.core.model.DiscoveredServer
import com.raulshma.jellyplay.core.ui.adaptive.LocalAdaptiveInfo
import com.raulshma.jellyplay.core.ui.adaptive.contentPadding
import com.raulshma.jellyplay.core.ui.components.JellyPlayLoadingIndicator
import com.raulshma.jellyplay.core.ui.components.JellyPlayScreenScaffold
import com.raulshma.jellyplay.core.ui.components.focusIndicator
import com.raulshma.jellyplay.core.ui.message.asText
import com.raulshma.jellyplay.core.ui.tv.LocalTvMode
import com.raulshma.jellyplay.core.ui.tv.rememberTvFocusState
import com.raulshma.jellyplay.core.ui.tv.tryRequestFocus
import com.raulshma.jellyplay.core.ui.tv.tvFocusGroupRestorer
import com.raulshma.jellyplay.core.ui.tv.tvFocusIndicator
import com.raulshma.jellyplay.feature.auth.generated.resources.Res
import com.raulshma.jellyplay.feature.auth.generated.resources.auth_add_server_subtitle
import com.raulshma.jellyplay.feature.auth.generated.resources.auth_add_server_title
import com.raulshma.jellyplay.feature.auth.generated.resources.auth_cancel
import com.raulshma.jellyplay.feature.auth.generated.resources.auth_collapse
import com.raulshma.jellyplay.feature.auth.generated.resources.auth_connect
import com.raulshma.jellyplay.feature.auth.generated.resources.auth_connect_to_jellyfin
import com.raulshma.jellyplay.feature.auth.generated.resources.auth_connecting
import com.raulshma.jellyplay.feature.auth.generated.resources.auth_discovery_unavailable
import com.raulshma.jellyplay.feature.auth.generated.resources.auth_expand
import com.raulshma.jellyplay.feature.auth.generated.resources.auth_local_network_allow
import com.raulshma.jellyplay.feature.auth.generated.resources.auth_local_network_rationale_body
import com.raulshma.jellyplay.feature.auth.generated.resources.auth_local_network_rationale_title
import com.raulshma.jellyplay.feature.auth.generated.resources.auth_no_servers_found
import com.raulshma.jellyplay.feature.auth.generated.resources.auth_or_enter_manually
import com.raulshma.jellyplay.feature.auth.generated.resources.auth_retry
import com.raulshma.jellyplay.feature.auth.generated.resources.auth_scanning_for_servers
import com.raulshma.jellyplay.feature.auth.generated.resources.auth_server_address
import com.raulshma.jellyplay.feature.auth.generated.resources.auth_server_address_hint
import com.raulshma.jellyplay.feature.auth.generated.resources.auth_server_address_invalid
import com.raulshma.jellyplay.feature.auth.generated.resources.auth_server_one_found
import com.raulshma.jellyplay.feature.auth.generated.resources.auth_server_one_found_scanning
import com.raulshma.jellyplay.feature.auth.generated.resources.auth_servers_found
import com.raulshma.jellyplay.feature.auth.generated.resources.auth_servers_found_scanning
import com.raulshma.jellyplay.feature.auth.generated.resources.auth_stop
import com.raulshma.jellyplay.feature.auth.generated.resources.auth_tls_trust_body
import com.raulshma.jellyplay.feature.auth.generated.resources.auth_tls_trust_confirm
import com.raulshma.jellyplay.feature.auth.generated.resources.auth_tls_trust_title
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun AddServerScreen(
    onServerAdded: (String) -> Unit,
    onBack: () -> Unit,
    viewModel: AddServerViewModel = koinViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    var contentVisible by remember { mutableStateOf(false) }

    // Android 17+: local network access is required for SSDP discovery. The
    // composition side only bridges the platform seam's state into the
    // ViewModel ([AddServerViewModel.onLocalNetworkAccessSynced]); the
    // choreography decisions — the rationale-banner predicate and the
    // discovery auto-start — live in the ViewModel (pinned by
    // AddServerViewModelPermissionSyncTest). The launcher in
    // [rememberLocalNetworkAccess] stays the grant surface: "Allow access"
    // flips its state-backed flag, the keys below re-fire, and the sync
    // starts the post-grant scan.
    val localNetwork = rememberLocalNetworkAccess()

    // Content entrance runs once per screen instance (pure presentation).
    LaunchedEffect(Unit) { contentVisible = true }

    LaunchedEffect(localNetwork.enforced, localNetwork.isGranted) {
        viewModel.onLocalNetworkAccessSynced(localNetwork.enforced, localNetwork.isGranted)
    }

    JellyPlayScreenScaffold(
        title = stringResource(Res.string.auth_add_server_title),
        onBack = onBack,
    ) { padding ->
        val adaptiveInfo = LocalAdaptiveInfo.current
        val isTv = LocalTvMode.current
        val contentPad = adaptiveInfo.contentPadding(isTv)

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .imePadding()
                .padding(horizontal = contentPad)
                .tvFocusGroupRestorer(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(0.dp),
        ) {
            // Header
            item {
                Spacer(modifier = Modifier.height(24.dp))
                AnimatedVisibility(
                    visible = contentVisible,
                    enter = fadeIn(MaterialTheme.motionScheme.defaultEffectsSpec()) + slideInVertically(
                        initialOffsetY = { it / 20 },
                        animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
                    ),
                    exit = fadeOut(MaterialTheme.motionScheme.fastEffectsSpec()) + slideOutVertically(animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(), targetOffsetY = { it / 20 })
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(
                            Tabler.Outline.Server,
                            contentDescription = null,
                            modifier = Modifier.size(72.dp),
                            tint = MaterialTheme.colorScheme.primary,
                        )
                        Spacer(modifier = Modifier.height(24.dp))
                        Text(
                            stringResource(Res.string.auth_connect_to_jellyfin),
                            style = MaterialTheme.typography.headlineSmall,
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            stringResource(Res.string.auth_add_server_subtitle),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Spacer(modifier = Modifier.height(24.dp))
            }

            // Local network permission rationale (Android 17+), driven by the
            // ViewModel's folded predicate (uiState.localNetworkRationale).
            // Shown when discovery can't work yet; the "Allow access" button
            // launches the system prompt and the grant flips the seam's state,
            // re-firing the sync that starts discovery.
            item {
                AnimatedVisibility(
                    visible = contentVisible && uiState.localNetworkRationale,
                    enter = fadeIn(MaterialTheme.motionScheme.defaultEffectsSpec()) + slideInVertically(
                        initialOffsetY = { it / 20 },
                        animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
                    ),
                    exit = fadeOut(MaterialTheme.motionScheme.fastEffectsSpec()) + slideOutVertically(animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(), targetOffsetY = { it / 20 })
                ) {
                    LocalNetworkRationaleBanner(
                        onAllow = {
                            localNetwork.requestAccess?.invoke()
                        },
                    )
                }
                Spacer(modifier = Modifier.height(12.dp))
            }

            // Discovery Section
            item {
                AnimatedVisibility(
                    visible = contentVisible,
                    enter = fadeIn(MaterialTheme.motionScheme.defaultEffectsSpec()) + slideInVertically(
                        initialOffsetY = { it / 20 },
                        animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
                    ),
                    exit = fadeOut(MaterialTheme.motionScheme.fastEffectsSpec()) + slideOutVertically(animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(), targetOffsetY = { it / 20 })
                ) {
                    DiscoverySection(
                        uiState = uiState,
                        onRetry = { viewModel.startDiscovery() },
                        onStop = { viewModel.stopDiscovery() },
                        onServerSelected = { server ->
                            viewModel.connectToServer(server.address) { result ->
                                result.onSuccess { onServerAdded(server.address) }
                            }
                        },
                    )
                }
            }

            // Divider between discovery and manual entry
            item {
                AnimatedVisibility(
                    visible = contentVisible,
                    enter = fadeIn(MaterialTheme.motionScheme.defaultEffectsSpec()),
                    exit = fadeOut(MaterialTheme.motionScheme.fastEffectsSpec())
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Spacer(modifier = Modifier.height(16.dp))
                        Row(
                            verticalAlignment = CenterVertically,
                            modifier = Modifier.padding(horizontal = 16.dp),
                        ) {
                            HorizontalDivider(color = fadedOutlineVariantColor(), modifier = Modifier.weight(1f))
                            Text(
                                stringResource(Res.string.auth_or_enter_manually),
                                modifier = Modifier.padding(horizontal = 16.dp),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            HorizontalDivider(color = fadedOutlineVariantColor(), modifier = Modifier.weight(1f))
                        }
                        Spacer(modifier = Modifier.height(16.dp))
                    }
                }
            }

            // Manual Entry Section
            item {
                AnimatedVisibility(
                    visible = contentVisible,
                    enter = fadeIn(MaterialTheme.motionScheme.defaultEffectsSpec()) + slideInVertically(
                        initialOffsetY = { it / 20 },
                        animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
                    ),
                    exit = fadeOut(MaterialTheme.motionScheme.fastEffectsSpec()) + slideOutVertically(animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(), targetOffsetY = { it / 20 })
                ) {
                    ManualEntrySection(
                        uiState = uiState,
                        onAddressChange = { viewModel.updateManualAddress(it) },
                        onConnect = {
                            viewModel.connectToServer(uiState.manualAddress) { result ->
                                result.onSuccess { onServerAdded(uiState.manualAddress.trim()) }
                            }
                        },
                    )
                }
                Spacer(modifier = Modifier.height(32.dp))
            }
        }
    }

    // Self-signed certificate offer: shown only while the connect phase is
    // TlsTrustPending (the ViewModel classified the failure as TLS trust
    // against an https address). Confirm persists the host grant and retries
    // the exact same connect (the network layer picks the grant up at the
    // next TLS handshake — no client rebuild).
    (uiState.connectPhase as? AddServerConnectPhase.TlsTrustPending)?.let { pending ->
        AlertDialog(
            onDismissRequest = { viewModel.dismissTrustPrompt() },
            title = { Text(stringResource(Res.string.auth_tls_trust_title)) },
            text = { Text(stringResource(Res.string.auth_tls_trust_body, pending.address)) },
            confirmButton = {
                TextButton(onClick = { viewModel.confirmTrustServer() }) {
                    Text(stringResource(Res.string.auth_tls_trust_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.dismissTrustPrompt() }) {
                    Text(stringResource(Res.string.auth_cancel))
                }
            },
        )
    }
}

@Composable
private fun DiscoverySection(
    uiState: AddServerUiState,
    onRetry: () -> Unit,
    onStop: () -> Unit,
    onServerSelected: (DiscoveredServer) -> Unit,
) {
    val hasServers = uiState.discoveredServers.isNotEmpty()
    val serverCount = uiState.discoveredServers.size

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec()),
    ) {
        when {
            uiState.discoveryPhase is AddServerDiscoveryPhase.Failed -> {
                DiscoveryFailedRow(onRetry = onRetry)
            }
            uiState.discoveryPhase is AddServerDiscoveryPhase.Running && !hasServers -> {
                ScanningRow(onStop = onStop)
            }
            hasServers -> {
                ServerCountRow(
                    serverCount = serverCount,
                    isScanning = uiState.discoveryPhase is AddServerDiscoveryPhase.Running,
                    servers = uiState.discoveredServers,
                    isConnecting = uiState.connectPhase is AddServerConnectPhase.Connecting,
                    onServerSelected = onServerSelected,
                )
            }
            else -> {
                NoServersRow(onRetry = onRetry)
            }
        }
    }
}

@Composable
private fun ScanningRow(onStop: () -> Unit) {
    Row(
        verticalAlignment = CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(ShapeCache.smooth16)
            .background(groupedItemContainerColor())
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        @OptIn(ExperimentalMaterial3ExpressiveApi::class)
        LoadingIndicator(
            modifier = Modifier.size(16.dp),
            color = MaterialTheme.colorScheme.primary,
        )
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = stringResource(Res.string.auth_scanning_for_servers),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        val stopFocusState = rememberTvFocusState()
        TextButton(
            onClick = onStop,
            contentPadding = androidx.compose.foundation.layout.PaddingValues(),
            modifier = Modifier.then(stopFocusState.focusModifier).tvFocusIndicator(stopFocusState, ShapeCache.smooth12),
        ) {
            Text(stringResource(Res.string.auth_stop))
        }
    }
}

@Composable
private fun ServerCountRow(
    serverCount: Int,
    isScanning: Boolean,
    servers: List<DiscoveredServer>,
    isConnecting: Boolean,
    onServerSelected: (DiscoveredServer) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
        label = "chevron",
    )

    Column {
        Row(
            verticalAlignment = CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .focusIndicator(ShapeCache.smooth16)
                .clip(ShapeCache.smooth16)
                .background(MaterialTheme.colorScheme.primaryContainer)
                .clickable { expanded = !expanded }
                .padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            if (isScanning) {
                @OptIn(ExperimentalMaterial3ExpressiveApi::class)
                LoadingIndicator(
                    modifier = Modifier.size(16.dp),
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
                Spacer(modifier = Modifier.width(12.dp))
            } else {
                Icon(
                    Tabler.Outline.Wifi,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                )
                Spacer(modifier = Modifier.width(10.dp))
            }
            // Compose-resources formatting with the arg inline
            // (stringResource(res, arg) shape); the %1$d placeholders resolve
            // multiplatform inside stringResource.
            val serversFoundRes = if (isScanning) {
                if (serverCount == 1) Res.string.auth_server_one_found_scanning else Res.string.auth_servers_found_scanning
            } else {
                if (serverCount == 1) Res.string.auth_server_one_found else Res.string.auth_servers_found
            }
            Text(
                text = stringResource(serversFoundRes, serverCount),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.weight(1f),
            )
            Icon(
                Tabler.Outline.ChevronDown,
                contentDescription = stringResource(if (expanded) Res.string.auth_collapse else Res.string.auth_expand),
                modifier = Modifier
                    .size(20.dp)
                    .rotate(chevronRotation),
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
            )
        }

        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically(
                animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
                expandFrom = Alignment.Top,
            ) + fadeIn(MaterialTheme.motionScheme.fastEffectsSpec()),
            exit = shrinkVertically(animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec()) + fadeOut(MaterialTheme.motionScheme.fastEffectsSpec()),
        ) {
            Column(
                modifier = Modifier.padding(top = 8.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                servers.forEachIndexed { index, server ->
                    DiscoveredServerItem(
                        server = server,
                        onClick = { onServerSelected(server) },
                        isConnecting = isConnecting,
                        shape = LocalThemeAppearance.current.groupedShape(
                            index = index,
                            count = servers.size,
                            outerRadius = 16.dp,
                            innerRadius = 0.dp,
                        ),
                    )
                }
            }
        }
    }
}

@Composable
private fun DiscoveryFailedRow(onRetry: () -> Unit) {
    Row(
        verticalAlignment = CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(ShapeCache.smooth16)
            .background(groupedItemContainerColor())
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Icon(
            Tabler.Outline.WifiOff,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
            tint = MaterialTheme.colorScheme.error,
        )
        Spacer(modifier = Modifier.width(10.dp))
        Text(
            text = stringResource(Res.string.auth_discovery_unavailable),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        val retryFocusState = rememberTvFocusState()
        TextButton(
            onClick = onRetry,
            contentPadding = androidx.compose.foundation.layout.PaddingValues(),
            modifier = Modifier.then(retryFocusState.focusModifier).tvFocusIndicator(retryFocusState, ShapeCache.smooth12),
        ) {
            Text(stringResource(Res.string.auth_retry))
        }
    }
}

@Composable
private fun NoServersRow(onRetry: () -> Unit) {
    Row(
        verticalAlignment = CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(ShapeCache.smooth16)
            .background(groupedItemContainerColor())
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Text(
            text = stringResource(Res.string.auth_no_servers_found),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        val noServersRetryFocusState = rememberTvFocusState()
        TextButton(
            onClick = onRetry,
            contentPadding = androidx.compose.foundation.layout.PaddingValues(),
            modifier = Modifier.then(noServersRetryFocusState.focusModifier).tvFocusIndicator(noServersRetryFocusState, ShapeCache.smooth12),
        ) {
            Text(stringResource(Res.string.auth_retry))
        }
    }
}

@Composable
private fun DiscoveredServerItem(
    server: DiscoveredServer,
    onClick: () -> Unit,
    isConnecting: Boolean,
    shape: androidx.compose.ui.graphics.Shape = ShapeCache.smooth12,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .focusIndicator(shape)
            .clip(shape)
            .background(groupedItemContainerColor())
            .clickable(onClick = onClick, enabled = !isConnecting)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(ShapeCache.smooth12)
                .background(MaterialTheme.colorScheme.surfaceContainerHighest),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Tabler.Outline.Server,
                contentDescription = null,
                modifier = Modifier.size(22.dp),
                tint = MaterialTheme.colorScheme.primary,
            )
        }
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = server.name,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
            )
            Text(
                text = server.address,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Icon(
            Tabler.Outline.CircleCheck,
            contentDescription = stringResource(Res.string.auth_connect),
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(20.dp),
        )
    }
}

@Composable
private fun ManualEntrySection(
    uiState: AddServerUiState,
    onAddressChange: (String) -> Unit,
    onConnect: () -> Unit,
) {
    val isTv = LocalTvMode.current
    val addressFocusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current
    val addressInvalid = stringResource(Res.string.auth_server_address_invalid)

    // Live URL validation — mirrors the ServerManagementScreen "add address"
    // sheet. Considers the address valid once it has a non-blank host with no
    // spaces, tolerating an optional scheme and trailing path.
    val isAddressValid = remember(uiState.manualAddress) {
        val trimmed = uiState.manualAddress.trim()
        if (trimmed.isBlank()) false
        else runCatching {
            val host = trimmed.substringAfter("://", trimmed).substringBefore('/')
            host.isNotBlank() && !host.contains(' ')
        }.getOrDefault(false)
    }
    val showInvalid = uiState.manualAddress.isNotBlank() && !isAddressValid

    LaunchedEffect(Unit) {
        if (isTv) addressFocusRequester.tryRequestFocus("manual_address")
    }

    // The connect phase folds every former boolean/optional read: Connecting
    // drives the spinner/enable algebra; Failed and TlsTrustPending both
    // carry the explanatory error the field renders (TlsTrustPending's error
    // shows under the field while the trust dialog is up — exactly what the
    // former flag machine rendered).
    val connectPhase = uiState.connectPhase
    val connecting = connectPhase is AddServerConnectPhase.Connecting
    val connectError: AuthMessage? = when (val phase = connectPhase) {
        is AddServerConnectPhase.Failed -> phase.error
        is AddServerConnectPhase.TlsTrustPending -> phase.error
        AddServerConnectPhase.Idle, AddServerConnectPhase.Connecting -> null
    }

    Column {
        OutlinedTextField(
            value = uiState.manualAddress,
            onValueChange = onAddressChange,
            label = { Text(stringResource(Res.string.auth_server_address)) },
            placeholder = { Text(stringResource(Res.string.auth_server_address_hint)) },
            singleLine = true,
            isError = connectError != null || showInvalid,
            supportingText = when {
                showInvalid -> { { Text(addressInvalid) } }
                connectError != null -> { { Text(connectError.asText()) } }
                else -> null
            },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(
                onDone = {
                    if (!connecting && uiState.manualAddress.isNotBlank() && isAddressValid) {
                        keyboardController?.hide()
                        onConnect()
                    }
                },
            ),
            modifier = Modifier.fillMaxWidth().focusRequester(addressFocusRequester),
            enabled = !connecting,
            colors = houseTextFieldColors(),
        )

        Spacer(modifier = Modifier.height(16.dp))

        val connectFocusState = rememberTvFocusState(focusedScale = AnimationTokens.TvFocusScaleCard)
        Button(
            colors = primaryButtonColors(),
            onClick = onConnect,
            enabled = !connecting && uiState.manualAddress.isNotBlank() && isAddressValid,
            modifier = Modifier.fillMaxWidth()
                .then(connectFocusState.focusModifier)
                .tvFocusIndicator(connectFocusState, ShapeCache.smooth12),
        ) {
            if (connecting) {
                JellyPlayLoadingIndicator(
                    modifier = Modifier.size(20.dp),
                    color = MaterialTheme.colorScheme.onPrimary,
                )
                Spacer(modifier = Modifier.width(8.dp))
            }
            Text(if (connecting) stringResource(Res.string.auth_connecting) else stringResource(Res.string.auth_connect))
        }
    }
}

/**
 * Rationale banner shown on Android 17+ when local network access has not been
 * granted. Discovery and LAN connections can't work without it, so rather than
 * spinning a scan that will silently return nothing, we explain why and offer a
 * one-tap grant. "Allow access" launches the system permission prompt; the
 * caller starts discovery on a successful grant.
 */
@Composable
private fun LocalNetworkRationaleBanner(onAllow: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = ShapeCache.smooth16,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.errorContainer,
        ),
    ) {
        Row(
            verticalAlignment = CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
        ) {
            Icon(
                Tabler.Outline.Wifi,
                contentDescription = null,
                modifier = Modifier.size(22.dp),
                tint = MaterialTheme.colorScheme.onErrorContainer,
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(Res.string.auth_local_network_rationale_title),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = stringResource(Res.string.auth_local_network_rationale_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            val allowFocusState = rememberTvFocusState(focusedScale = AnimationTokens.TvFocusScaleCard)
            Button(
                colors = primaryButtonColors(),
                onClick = onAllow,
                modifier = Modifier
                    .then(allowFocusState.focusModifier)
                    .tvFocusIndicator(allowFocusState, ShapeCache.smooth12),
            ) {
                Text(stringResource(Res.string.auth_local_network_allow))
            }
        }
    }
}

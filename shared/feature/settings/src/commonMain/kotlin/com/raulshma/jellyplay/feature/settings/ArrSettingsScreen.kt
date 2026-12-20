package com.raulshma.jellyplay.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.composables.icons.tabler.Tabler
import com.composables.icons.tabler.outline.DeviceFloppy
import com.composables.icons.tabler.outline.Plus
import com.composables.icons.tabler.outline.Refresh
import com.composables.icons.tabler.outline.Trash
import com.raulshma.jellyplay.core.designsystem.theme.houseTextFieldColors
import com.raulshma.jellyplay.core.designsystem.theme.settingsGroupCardColors
import com.raulshma.jellyplay.core.designsystem.theme.settingsSwitchColors
import com.raulshma.jellyplay.core.model.arr.ArrDiscoveryError
import com.raulshma.jellyplay.core.model.arr.ArrServerConfig
import com.raulshma.jellyplay.core.model.arr.ArrServiceKind
import com.raulshma.jellyplay.core.ui.components.ImeAlertDialog
import com.raulshma.jellyplay.core.ui.components.JellyPlayScreenScaffold
import com.raulshma.jellyplay.core.ui.components.focusIndicator
import com.raulshma.jellyplay.core.ui.components.rememberScreenBackgroundColorState
import com.raulshma.jellyplay.core.ui.tv.CenteredBringIntoView
import com.raulshma.jellyplay.core.ui.tv.TvGrabInitialFocus
import com.raulshma.jellyplay.core.ui.tv.tvFocusGroupRestorer
import com.raulshma.jellyplay.feature.settings.generated.resources.Res
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_add
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_api_key_label
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_arr_add_manual_server
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_arr_auto_discover
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_arr_auto_discover_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_arr_base_url
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_arr_base_url_placeholder
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_arr_direct_integration
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_arr_direct_integration_body
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_arr_manual
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_arr_no_admin_hint
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_arr_no_servers_hint
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_arr_radarr_seerr
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_arr_remove_manual_server_cd
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_arr_resolving
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_arr_servers
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_arr_sonarr_seerr
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_arr_test
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_arr_test_all
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_cancel
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_integrations_arr
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_name
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_radarr
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_refresh_cd
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_sonarr
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

/**
 * Settings surface for the direct Radarr/Sonarr integration.
 *
 * Lists every server JellyPlay will contact (auto-discovered via Seerr first,
 * then manual overrides), lets the user toggle Seerr auto-discovery, and
 * provides add/remove for manual server entries. Discovered servers are
 * read-only — to remove one, edit it in Seerr.
 *
 * The server list resolved here is the *arr features' only gate (ADR-0019):
 * queue, calendar, requests enrichment and Manage Series run when at least
 * one server is configured and stay inert otherwise.
 */
@OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun ArrSettingsScreen(
    onBack: () -> Unit,
    highlightSettingId: String? = null,
    viewModel: ArrSettingsViewModel = koinViewModel(),
) {
    val preferences by viewModel.preferences.collectAsStateWithLifecycle()
    val servers by viewModel.servers.collectAsStateWithLifecycle()
    val isRefreshing by viewModel.isRefreshing.collectAsStateWithLifecycle()
    val serverStatus by viewModel.serverStatus.collectAsStateWithLifecycle()
    val allServers = remember(servers) { servers.radarrServers + servers.sonarrServers }

    var showAddDialog by remember { mutableStateOf(false) }

    val focusRequester = remember { FocusRequester() }
    TvGrabInitialFocus(
        focusRequester = focusRequester,
        itemCount = 1,
        tag = "arr_init",
    )

    val backgroundColorState = rememberScreenBackgroundColorState()

    // Not on PreferenceScreenScaffold: input-form chrome (fillMaxWidth + imePadding + fixed
    // padding + spacedBy), not the LazyColumn chassis the scaffold owns.
    JellyPlayScreenScaffold(
        title = stringResource(Res.string.settings_integrations_arr),
        onBack = onBack,
        backgroundColorState = backgroundColorState,
        actions = {
            IconButton(
                onClick = { viewModel.refreshServers() },
                enabled = !isRefreshing,
                modifier = Modifier.focusIndicator(CircleShape),
            ) {
                Icon(Tabler.Outline.Refresh, contentDescription = stringResource(Res.string.settings_refresh_cd))
            }
        },
    ) { padding ->
        CenteredBringIntoView {
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .padding(padding)
                .imePadding()
                .tvFocusGroupRestorer()
                .focusRequester(focusRequester),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Text(
                    stringResource(Res.string.settings_arr_direct_integration),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            item {
                Text(
                    stringResource(Res.string.settings_arr_direct_integration_body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = settingsGroupCardColors(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(stringResource(Res.string.settings_arr_auto_discover), style = MaterialTheme.typography.bodyLarge)
                            Text(
                                stringResource(Res.string.settings_arr_auto_discover_subtitle),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Switch(
                            checked = preferences.useSeerrDiscovery,
                            onCheckedChange = { viewModel.setUseSeerrDiscovery(it) },
                            modifier = Modifier.focusIndicator(),
                            colors = settingsSwitchColors(),
                        )
                    }
                }
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        stringResource(Res.string.settings_arr_servers),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .padding(top = 8.dp)
                            .weight(1f),
                    )
                    if (allServers.isNotEmpty()) {
                        TextButton(
                            onClick = { viewModel.testAllServers() },
                            modifier = Modifier.focusIndicator(),
                        ) {
                            Text(stringResource(Res.string.settings_arr_test_all))
                        }
                    }
                }
            }

            if (allServers.isEmpty()) {
                item(contentType = "arrHint") {
                    val text = when {
                        isRefreshing -> stringResource(Res.string.settings_arr_resolving)
                        servers.discoveryError is ArrDiscoveryError.NoAdminPermission ->
                            stringResource(Res.string.settings_arr_no_admin_hint)
                        servers.discoveryError is ArrDiscoveryError.Other ->
                            (servers.discoveryError as ArrDiscoveryError.Other).message
                        else -> stringResource(Res.string.settings_arr_no_servers_hint)
                    }
                    Text(
                        text,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                // A non-empty list with a discovery error means the user added a
                // manual server as a workaround; surface the misconfiguration so
                // they know auto-discover is still broken.
                servers.discoveryError?.let { err ->
                    item(contentType = "arrError") {
                        Text(
                            when (err) {
                                is ArrDiscoveryError.NoAdminPermission ->
                                    stringResource(Res.string.settings_arr_no_admin_hint)
                                is ArrDiscoveryError.Other -> err.message
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
                items(allServers, key = { it.id }, contentType = { "arrServer" }) { server ->
                    ServerRow(
                        server = server,
                        status = serverStatus[server.id]
                            ?: ConnectionProbe.Status.Idle,
                        onTest = { viewModel.testServer(server) },
                        onRemove = { viewModel.removeManualServer(server) },
                    )
                }
            }

            item(contentType = "arrAddButton") {
                OutlinedButton(
                    onClick = { showAddDialog = true },
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusIndicator(),
                ) {
                    Icon(Tabler.Outline.Plus, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(Res.string.settings_arr_add_manual_server))
                }
            }
        }
        }
    }

    if (showAddDialog) {
        AddManualServerDialog(
            onDismiss = { showAddDialog = false },
            onAdd = { name, baseUrl, apiKey, kind ->
                viewModel.addManualServer(name, baseUrl, apiKey, kind)
                showAddDialog = false
            },
        )
    }
}

@Composable
private fun ServerRow(
    server: ArrServerConfig,
    status: ConnectionProbe.Status<Unit>,
    onTest: () -> Unit,
    onRemove: (ArrServerConfig) -> Unit,
) {
    val isTesting = status is ConnectionProbe.Status.Testing
    Card(modifier = Modifier.fillMaxWidth(), colors = CardDefaults.cardColors()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ConnectionProbeStatusIndicator(status, style = ConnectionProbeIndicatorStyle.Pip)
                Spacer(Modifier.width(8.dp))
                Text(server.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.width(8.dp))
                val tagText = when {
                    server.isManual -> stringResource(Res.string.settings_arr_manual)
                    server.kind == ArrServiceKind.RADARR -> stringResource(Res.string.settings_arr_radarr_seerr)
                    else -> stringResource(Res.string.settings_arr_sonarr_seerr)
                }
                Text(
                    tagText,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                server.baseUrl,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            // Status label + error detail via the shared Message style: it
            // renders "Connecting…" while Testing and the failure text on
            // Error, and deliberately NOTHING on Connected — an explicit
            // "Connected" line would crowd every healthy row (the pip already
            // tells the story).
            ConnectionProbeStatusIndicator(status, style = ConnectionProbeIndicatorStyle.Message)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedButton(
                    onClick = onTest,
                    enabled = !isTesting,
                    modifier = Modifier.focusIndicator(),
                ) {
                    Text(stringResource(Res.string.settings_arr_test))
                }
                Spacer(Modifier.width(8.dp))
                if (server.isManual) {
                    IconButton(
                        onClick = { onRemove(server) },
                        modifier = Modifier.focusIndicator(CircleShape),
                    ) {
                        Icon(Tabler.Outline.Trash, contentDescription = stringResource(Res.string.settings_arr_remove_manual_server_cd))
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddManualServerDialog(
    onDismiss: () -> Unit,
    onAdd: (name: String, baseUrl: String, apiKey: String, ArrServiceKind) -> Unit,
) {
    var name by remember { mutableStateOf("") }
    var baseUrl by remember { mutableStateOf("") }
    var apiKey by remember { mutableStateOf("") }
    // Radarr is the more common first entry; default to it.
    var kind by remember { mutableStateOf(ArrServiceKind.RADARR) }

    ImeAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.settings_arr_add_manual_server)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    ArrServiceKind.entries.forEachIndexed { index, value ->
                        SegmentedButton(
                            selected = kind == value,
                            onClick = { kind = value },
                            shape = SegmentedButtonDefaults.itemShape(index, ArrServiceKind.entries.size),
                        ) {
                            Text(stringResource(if (value == ArrServiceKind.RADARR) Res.string.settings_radarr else Res.string.settings_sonarr))
                        }
                    }
                }
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(Res.string.settings_name)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    colors = houseTextFieldColors(),
                )
                OutlinedTextField(
                    value = baseUrl,
                    onValueChange = { baseUrl = it },
                    label = { Text(stringResource(Res.string.settings_arr_base_url)) },
                    placeholder = { Text(stringResource(Res.string.settings_arr_base_url_placeholder)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    colors = houseTextFieldColors(),
                )
                OutlinedTextField(
                    value = apiKey,
                    onValueChange = { apiKey = it },
                    label = { Text(stringResource(Res.string.settings_api_key_label)) },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth(),
                    colors = houseTextFieldColors(),
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onAdd(name, baseUrl, apiKey, kind) },
                enabled = name.isNotBlank() && baseUrl.isNotBlank() && apiKey.isNotBlank(),
            ) {
                Icon(Tabler.Outline.DeviceFloppy, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(stringResource(Res.string.settings_add))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(Res.string.settings_cancel)) }
        },
    )
}

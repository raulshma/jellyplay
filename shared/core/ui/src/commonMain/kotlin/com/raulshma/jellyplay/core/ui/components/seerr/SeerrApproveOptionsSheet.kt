package com.raulshma.jellyplay.core.ui.components.seerr

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.raulshma.jellyplay.core.designsystem.theme.LocalThemeAppearance
import com.raulshma.jellyplay.core.designsystem.theme.ShapeCache
import com.raulshma.jellyplay.core.designsystem.theme.chipContainerColor
import com.raulshma.jellyplay.core.designsystem.theme.chipContentColor
import com.raulshma.jellyplay.core.designsystem.theme.primaryButtonColors
import com.raulshma.jellyplay.core.model.seerr.SeerrApproveOptions
import com.raulshma.jellyplay.core.model.seerr.SeerrMediaKind
import com.raulshma.jellyplay.core.model.seerr.SeerrRadarrServiceDetail
import com.raulshma.jellyplay.core.model.seerr.SeerrRequestItem
import com.raulshma.jellyplay.core.model.seerr.SeerrSonarrServiceDetail
import com.raulshma.jellyplay.core.model.seerr.SeerrUser
import com.raulshma.jellyplay.core.model.seerr.kind
import com.raulshma.jellyplay.core.ui.components.JellyPlayCircularProgressIndicator
import com.raulshma.jellyplay.core.ui.components.SheetHeader
import com.raulshma.jellyplay.core.ui.components.TvSafeSheet
import com.raulshma.jellyplay.core.ui.components.focusIndicator
import com.raulshma.jellyplay.core.ui.generated.resources.Res
import com.raulshma.jellyplay.core.ui.generated.resources.core_cancel
import com.raulshma.jellyplay.core.ui.generated.resources.core_ui_seerr_approve
import com.raulshma.jellyplay.core.ui.generated.resources.core_ui_seerr_approve_keep_current
import com.raulshma.jellyplay.core.ui.generated.resources.core_ui_seerr_approve_options_title
import com.raulshma.jellyplay.core.ui.generated.resources.core_ui_seerr_approve_request_as
import com.raulshma.jellyplay.core.ui.generated.resources.core_ui_seerr_destination_server_radarr
import com.raulshma.jellyplay.core.ui.generated.resources.core_ui_seerr_destination_server_sonarr
import com.raulshma.jellyplay.core.ui.generated.resources.core_ui_seerr_loading_options
import com.raulshma.jellyplay.core.ui.generated.resources.core_ui_seerr_quality_profile
import com.raulshma.jellyplay.core.ui.generated.resources.core_ui_seerr_root_folder
import com.raulshma.jellyplay.core.ui.generated.resources.core_ui_seerr_tags
import org.jetbrains.compose.resources.stringResource

/**
 * "Approve with options" — the edit-before-approve sheet. It opens prefilled
 * from the [request] being approved: every picker sits on the request's own
 * entry and falls back to its server's request-sheet defaults (the
 * [SeerrRequestDefaults] approve rungs), so the sheet starts as the request
 * stands and hands back what the approver settled on as [SeerrApproveOptions].
 *
 * [radarrServers] and [sonarrServers] are the raw service lists — the sheet
 * keeps the request's kind (and its 4K column) itself. [users] is the
 * requester picker, administrators only; empty hides it. The lifecycle is the
 * caller's: [isLoading] holds the form back while the services are read, and
 * [onApprove] is the caller's to clear the sheet before the command goes out.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SeerrApproveOptionsSheet(
    request: SeerrRequestItem,
    title: String,
    radarrServers: List<SeerrRadarrServiceDetail>,
    sonarrServers: List<SeerrSonarrServiceDetail>,
    users: List<SeerrUser>,
    isLoading: Boolean,
    onApprove: (SeerrApproveOptions) -> Unit,
    onDismiss: () -> Unit,
) {
    val servers = remember(request, radarrServers, sonarrServers) {
        SeerrRequestDefaults.approveServers(
            all = if (request.kind == SeerrMediaKind.MOVIE) {
                radarrServers.map { it.toApproveServer() }
            } else {
                sonarrServers.map { it.toApproveServer() }
            },
            is4k = request.is4k,
        )
    }

    TvSafeSheet(onDismissRequest = onDismiss, scrollable = true) {
        SheetHeader(
            title = stringResource(Res.string.core_ui_seerr_approve_options_title),
            subtitle = title,
            onClose = onDismiss,
        )
        if (isLoading) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 8.dp),
            ) {
                JellyPlayCircularProgressIndicator(modifier = Modifier.size(24.dp))
                Spacer(Modifier.width(12.dp))
                Text(
                    text = stringResource(Res.string.core_ui_seerr_loading_options),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                )
            }
        } else {
            ApproveOptionsForm(
                request = request,
                servers = servers,
                users = users,
                onApprove = onApprove,
                onDismiss = onDismiss,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun ApproveOptionsForm(
    request: SeerrRequestItem,
    servers: List<ApproveServer>,
    users: List<SeerrUser>,
    onApprove: (SeerrApproveOptions) -> Unit,
    onDismiss: () -> Unit,
) {
    val colorScheme = MaterialTheme.colorScheme
    val isTv = request.kind != SeerrMediaKind.MOVIE

    var serverIndex by remember(request) {
        mutableIntStateOf(SeerrRequestDefaults.approveServerIndex(servers, request.serverId))
    }
    val server = servers.getOrNull(serverIndex)
    // A server switch re-opens the pickers on the new server (the request
    // sheet's re-application rule): its defaults, and only the request's tags
    // it knows.
    var profileIndex by remember(server) {
        mutableIntStateOf(server?.let { SeerrRequestDefaults.approveProfileIndex(it, request.profileId) } ?: 0)
    }
    var rootFolderIndex by remember(server) {
        mutableIntStateOf(server?.let { SeerrRequestDefaults.approveRootFolderIndex(it, request.rootFolder) } ?: 0)
    }
    var tags by remember(server) {
        mutableStateOf(server?.let { SeerrRequestDefaults.approveTagIds(it, request.tags) } ?: emptySet())
    }
    // The requester picker opens on nothing picked ("Keep current").
    var userIndex by remember(request) { mutableIntStateOf(-1) }

    val profiles = server?.profiles.orEmpty()
    val rootFolders = server?.rootFolders.orEmpty()
    val serverTags = server?.tags.orEmpty()

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 24.dp, end = 24.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        if (servers.isNotEmpty()) {
            LabeledDropdown(
                label = stringResource(
                    if (isTv) Res.string.core_ui_seerr_destination_server_sonarr else Res.string.core_ui_seerr_destination_server_radarr,
                ),
                options = servers.map { it.name },
                selectedIndex = serverIndex,
                onSelected = { serverIndex = it },
            )
        }

        if (profiles.isNotEmpty()) {
            LabeledDropdown(
                label = stringResource(Res.string.core_ui_seerr_quality_profile),
                options = profiles.map { it.name },
                selectedIndex = profileIndex.coerceIn(0, profiles.lastIndex),
                onSelected = { profileIndex = it },
            )
        }

        if (rootFolders.isNotEmpty()) {
            LabeledDropdown(
                label = stringResource(Res.string.core_ui_seerr_root_folder),
                options = rootFolders.map { it.path },
                selectedIndex = rootFolderIndex.coerceIn(0, rootFolders.lastIndex),
                onSelected = { rootFolderIndex = it },
            )
        }

        if (serverTags.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(Res.string.core_ui_seerr_tags),
                    style = MaterialTheme.typography.labelLarge,
                    color = colorScheme.onSurfaceVariant,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    serverTags.forEach { tag ->
                        val isSelected = tag.id in tags
                        FilterChip(
                            selected = isSelected,
                            onClick = { tags = if (isSelected) tags - tag.id else tags + tag.id },
                            label = {
                                Text(
                                    text = tag.label,
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = LocalThemeAppearance.current.chipContainerColor(
                                    selected = true,
                                    legacyUnselected = colorScheme.onSurface.copy(alpha = 0.08f),
                                    legacySelected = colorScheme.primary.copy(alpha = 0.2f),
                                ),
                                selectedLabelColor = LocalThemeAppearance.current.chipContentColor(
                                    selected = true,
                                    legacySelectedContent = colorScheme.primary,
                                ),
                                containerColor = LocalThemeAppearance.current.chipContainerColor(
                                    selected = false,
                                    legacyUnselected = colorScheme.onSurface.copy(alpha = 0.08f),
                                    legacySelected = colorScheme.primary.copy(alpha = 0.2f),
                                ),
                                labelColor = colorScheme.onSurfaceVariant,
                            ),
                            border = null,
                        )
                    }
                }
            }
        }

        if (users.isNotEmpty()) {
            LabeledDropdown(
                label = stringResource(Res.string.core_ui_seerr_approve_request_as),
                options = users.map { it.username?.takeIf(String::isNotBlank) ?: it.email },
                selectedIndex = userIndex,
                onSelected = { userIndex = it },
                emptyLabel = stringResource(Res.string.core_ui_seerr_approve_keep_current),
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedButton(
                onClick = onDismiss,
                shape = ShapeCache.smooth12,
            ) {
                Text(stringResource(Res.string.core_cancel), color = colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.width(12.dp))
            Button(
                colors = primaryButtonColors(),
                onClick = {
                    // Only departures from the request as it stands ride the
                    // edit — an untouched sheet sends no overrides at all and
                    // the approver approves as-is (no needless edit PUT, and
                    // clearing every tag is expressible as an empty list).
                    // A server switch counts as a departure for the fields
                    // scoped to it. There is no language-profile picker, so
                    // that field never counts as an override.
                    val serverChanged = server?.id != request.serverId
                    val pickedTags = tags.toList()
                    val initialTags = server?.let {
                        SeerrRequestDefaults.approveTagIds(it, request.tags)
                    }.orEmpty()
                    onApprove(
                        SeerrApproveOptions(
                            serverId = server?.id?.takeIf { serverChanged },
                            profileId = profiles.getOrNull(profileIndex)?.id?.takeIf { picked ->
                                serverChanged || picked != request.profileId
                            },
                            rootFolder = rootFolders.getOrNull(rootFolderIndex)?.path?.takeIf { picked ->
                                serverChanged || picked != request.rootFolder
                            },
                            tags = pickedTags.takeIf { picked ->
                                serverChanged || picked.toSet() != initialTags
                            },
                            userId = users.getOrNull(userIndex)?.id?.takeIf { picked ->
                                picked != request.requestedBy.id
                            },
                        ),
                    )
                },
                shape = ShapeCache.smooth12,
                modifier = Modifier.focusIndicator(),
            ) {
                Text(stringResource(Res.string.core_ui_seerr_approve), fontWeight = FontWeight.Bold)
            }
        }
    }
}

package com.raulshma.jellyplay.feature.admin.seerrautomation

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.raulshma.jellyplay.core.designsystem.theme.primaryButtonColors
import com.raulshma.jellyplay.core.ui.adaptive.LocalAdaptiveInfo
import com.raulshma.jellyplay.core.ui.adaptive.bottomPadding
import com.raulshma.jellyplay.core.ui.adaptive.contentPadding
import com.raulshma.jellyplay.core.ui.components.JellyPlayScreenScaffold
import com.raulshma.jellyplay.core.ui.tv.LocalTvMode
import com.raulshma.jellyplay.feature.admin.generated.resources.Res
import com.raulshma.jellyplay.feature.admin.generated.resources.admin_seerrautomation_import_users
import com.raulshma.jellyplay.feature.admin.generated.resources.admin_seerrautomation_jellyfin_admin
import com.raulshma.jellyplay.feature.admin.generated.resources.admin_seerrautomation_mismatch
import com.raulshma.jellyplay.feature.admin.generated.resources.admin_seerrautomation_no_account
import com.raulshma.jellyplay.feature.admin.generated.resources.admin_seerrautomation_sync_watchlist
import com.raulshma.jellyplay.feature.admin.generated.resources.admin_seerrautomation_title
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

/**
 * Admin → Seerr Automations: the Jellyfin↔Seerr permission
 * audit plus on-demand user-import and watchlist-sync runs.
 */
@Composable
fun AdminSeerrAutomationsScreen(
    onBack: () -> Unit,
    viewModel: AdminSeerrAutomationsViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val isTv = LocalTvMode.current
    val adaptiveInfo = LocalAdaptiveInfo.current

    JellyPlayScreenScaffold(
        title = stringResource(Res.string.admin_seerrautomation_title),
        onBack = onBack,
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(
                start = adaptiveInfo.contentPadding(isTv),
                end = adaptiveInfo.contentPadding(isTv),
                top = 16.dp,
                bottom = adaptiveInfo.bottomPadding(isTv),
            ),
        ) {
            item(key = "admin-seerrautomation-actions") {
                Row {
                    Button(colors = primaryButtonColors(), onClick = { viewModel.importUsers() }) {
                        Text(stringResource(Res.string.admin_seerrautomation_import_users))
                    }
                    TextButton(
                        onClick = { viewModel.syncWatchlist() },
                        modifier = Modifier.padding(start = 8.dp),
                    ) {
                        Text(stringResource(Res.string.admin_seerrautomation_sync_watchlist))
                    }
                }
            }
            items(state.audit, key = { entry -> entry.jellyfinUserId }) { entry ->
                val supporting = buildList {
                    if (entry.jellyfinIsAdmin) {
                        add(stringResource(Res.string.admin_seerrautomation_jellyfin_admin))
                    }
                    if (!entry.hasSeerrAccount) {
                        add(stringResource(Res.string.admin_seerrautomation_no_account))
                    }
                    if (entry.mismatch) {
                        add(stringResource(Res.string.admin_seerrautomation_mismatch))
                    }
                }.joinToString(" · ")
                ListItem(
                    headlineContent = {
                        Text(
                            text = entry.jellyfinUsername.ifBlank { entry.jellyfinUserId },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            fontWeight = FontWeight.Medium,
                        )
                    },
                    supportingContent = {
                        Column {
                            entry.seerrUsername?.let { seerrUsername ->
                                Text(
                                    text = seerrUsername,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            if (supporting.isNotEmpty()) {
                                Text(
                                    text = supporting,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (entry.mismatch) {
                                        MaterialTheme.colorScheme.error
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                )
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

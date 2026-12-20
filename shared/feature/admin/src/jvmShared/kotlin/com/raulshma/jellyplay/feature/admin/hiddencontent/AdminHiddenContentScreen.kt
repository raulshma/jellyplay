package com.raulshma.jellyplay.feature.admin.hiddencontent

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.composables.icons.tabler.Tabler
import com.composables.icons.tabler.outline.Eye
import com.composables.icons.tabler.outline.EyeOff
import com.raulshma.jellyplay.core.designsystem.theme.houseFilterChipColors
import com.raulshma.jellyplay.core.designsystem.theme.houseTextFieldColors
import com.raulshma.jellyplay.core.designsystem.theme.primaryButtonColors
import com.raulshma.jellyplay.core.model.HiddenScope
import com.raulshma.jellyplay.core.ui.adaptive.LocalAdaptiveInfo
import com.raulshma.jellyplay.core.ui.adaptive.bottomPadding
import com.raulshma.jellyplay.core.ui.adaptive.contentPadding
import com.raulshma.jellyplay.core.ui.components.ConfirmDialog
import com.raulshma.jellyplay.core.ui.components.JellyPlayScreenScaffold
import com.raulshma.jellyplay.core.ui.tv.LocalTvMode
import com.raulshma.jellyplay.feature.admin.generated.resources.Res
import com.raulshma.jellyplay.feature.admin.generated.resources.admin_hidden_clear_all
import com.raulshma.jellyplay.feature.admin.generated.resources.admin_hidden_clear_confirm_message
import com.raulshma.jellyplay.feature.admin.generated.resources.admin_hidden_clear_confirm_title
import com.raulshma.jellyplay.feature.admin.generated.resources.admin_hidden_edit
import com.raulshma.jellyplay.feature.admin.generated.resources.admin_hidden_empty
import com.raulshma.jellyplay.feature.admin.generated.resources.admin_hidden_hide_cd
import com.raulshma.jellyplay.feature.admin.generated.resources.admin_hidden_pick_user
import com.raulshma.jellyplay.feature.admin.generated.resources.admin_hidden_read_only
import com.raulshma.jellyplay.feature.admin.generated.resources.admin_hidden_scope_continuewatching
import com.raulshma.jellyplay.feature.admin.generated.resources.admin_hidden_scope_global
import com.raulshma.jellyplay.feature.admin.generated.resources.admin_hidden_scope_home
import com.raulshma.jellyplay.feature.admin.generated.resources.admin_hidden_scope_nextup
import com.raulshma.jellyplay.feature.admin.generated.resources.admin_hidden_search_hint
import com.raulshma.jellyplay.feature.admin.generated.resources.admin_hidden_title
import com.raulshma.jellyplay.feature.admin.generated.resources.admin_hidden_unhide_cd
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

/**
 * Admin → Hidden Content: cross-user hidden-list management.
 * Pick a user, review their list read-only, unlock Edit to unhide/clear or
 * hide titles for them via library search. Writes ride the plugin's
 * admin routes; the shared AdminRouteContainer gates the whole screen.
 */
@Composable
fun AdminHiddenContentScreen(
    onBack: () -> Unit,
    viewModel: AdminHiddenContentViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val isTv = LocalTvMode.current
    val adaptiveInfo = LocalAdaptiveInfo.current

    JellyPlayScreenScaffold(
        title = stringResource(Res.string.admin_hidden_title),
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
            item(key = "admin-hidden-users") {
                Text(
                    text = stringResource(Res.string.admin_hidden_pick_user),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 8.dp),
                )
                LazyRow {
                    items(state.users, key = { user -> user.id }) { user ->
                        FilterChip(
                            colors = houseFilterChipColors(),
                            selected = state.selectedUserId == user.id,
                            onClick = { viewModel.selectUser(user.id) },
                            label = { Text(user.name.ifBlank { user.id }) },
                            modifier = Modifier.padding(end = 8.dp),
                        )
                    }
                }
            }

            if (state.selectedUserId != null) {
                item(key = "admin-hidden-edit-row") {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(top = 16.dp),
                    ) {
                        FilterChip(
                            colors = houseFilterChipColors(),
                            selected = state.editUnlocked,
                            onClick = { viewModel.setEditUnlocked(!state.editUnlocked) },
                            label = { Text(stringResource(Res.string.admin_hidden_edit)) },
                        )
                        if (!state.editUnlocked) {
                            Text(
                                text = stringResource(Res.string.admin_hidden_read_only),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(start = 12.dp),
                            )
                        }
                    }
                }

                if (state.editUnlocked) {
                    item(key = "admin-hidden-search") {
                        OutlinedTextField(
                            value = state.searchQuery,
                            onValueChange = { viewModel.setSearchQuery(it) },
                            placeholder = { Text(stringResource(Res.string.admin_hidden_search_hint)) },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 16.dp),
                            colors = houseTextFieldColors(),
                        )
                    }
                    items(state.searchResults, key = { item -> "search-${item.id}" }) { item ->
                        ListItem(
                            headlineContent = {
                                Text(
                                    text = item.name ?: item.id,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            },
                            trailingContent = {
                                IconButton(onClick = { viewModel.hideForSelected(item) }) {
                                    Icon(
                                        Tabler.Outline.EyeOff,
                                        contentDescription = stringResource(
                                            Res.string.admin_hidden_hide_cd,
                                            item.name ?: item.id,
                                        ),
                                    )
                                }
                            },
                        )
                    }
                }

                if (state.entries.isEmpty()) {
                    item(key = "admin-hidden-empty") {
                        Text(
                            text = stringResource(Res.string.admin_hidden_empty),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 24.dp),
                        )
                    }
                } else {
                    items(state.entries, key = { entry -> "${entry.itemId}-${entry.scope.wireKey}" }) { entry ->
                        val item = state.items[entry.itemId]
                        ListItem(
                            headlineContent = {
                                Text(
                                    text = item?.name?.takeIf { it.isNotBlank() } ?: entry.itemId,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            },
                            supportingContent = {
                                Text(
                                    text = stringResource(
                                        when (entry.scope) {
                                            HiddenScope.GLOBAL -> Res.string.admin_hidden_scope_global
                                            HiddenScope.CONTINUE_WATCHING -> Res.string.admin_hidden_scope_continuewatching
                                            HiddenScope.NEXT_UP -> Res.string.admin_hidden_scope_nextup
                                            HiddenScope.HOME -> Res.string.admin_hidden_scope_home
                                        },
                                    ),
                                )
                            },
                            trailingContent = {
                                if (state.editUnlocked) {
                                    IconButton(onClick = { viewModel.unhide(entry) }) {
                                        Icon(
                                            Tabler.Outline.Eye,
                                            contentDescription = stringResource(
                                                Res.string.admin_hidden_unhide_cd,
                                                item?.name?.takeIf { it.isNotBlank() } ?: entry.itemId,
                                            ),
                                        )
                                    }
                                }
                            },
                        )
                    }
                    if (state.editUnlocked) {
                        item(key = "admin-hidden-clear") {
                            Button(
                                colors = primaryButtonColors(),
                                onClick = { viewModel.openClearConfirm() },
                                modifier = Modifier.padding(top = 16.dp),
                            ) {
                                Text(stringResource(Res.string.admin_hidden_clear_all))
                            }
                        }
                    }
                }
            }
        }
    }

    if (state.clearConfirmPending) {
        ConfirmDialog(
            title = stringResource(Res.string.admin_hidden_clear_confirm_title),
            message = stringResource(Res.string.admin_hidden_clear_confirm_message),
            confirmText = stringResource(Res.string.admin_hidden_clear_all),
            onConfirm = { viewModel.clearAll() },
            onDismiss = { viewModel.dismissClearConfirm() },
        )
    }
}

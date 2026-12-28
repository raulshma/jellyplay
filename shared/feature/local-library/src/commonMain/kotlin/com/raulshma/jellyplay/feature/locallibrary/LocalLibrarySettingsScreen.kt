package com.raulshma.jellyplay.feature.locallibrary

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import kotlinx.coroutines.delay
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.composables.icons.tabler.Tabler
import com.composables.icons.tabler.outline.ChevronDown
import com.composables.icons.tabler.outline.Plus
import com.raulshma.jellyplay.core.designsystem.theme.primaryButtonColors
import com.raulshma.jellyplay.core.designsystem.theme.settingsGroupCardColors
import com.raulshma.jellyplay.core.model.LocalLibraryRoot
import com.raulshma.jellyplay.core.model.LocalRootStatus
import com.raulshma.jellyplay.core.model.RootLayoutMode
import com.raulshma.jellyplay.core.model.formatBytes
import com.raulshma.jellyplay.core.data.local.LocalScanState
import com.raulshma.jellyplay.core.ui.components.ImeAlertDialog
import com.raulshma.jellyplay.core.ui.components.JellyPlayLinearProgressIndicator
import com.raulshma.jellyplay.core.ui.components.JellyPlayScreenScaffold
import com.raulshma.jellyplay.core.ui.components.floatingNavClearanceDp
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.Res
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_add_folder
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_cache_section
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_cache_size
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_cancel
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_clear_caches
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_clear_caches_message
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_detected_layout_label
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_folder_permission_denied
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_folders_empty
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_folders_section
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_picker_android_only
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_reindex
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_reindex_all
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_relink
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_remove
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_remove_delete_progress
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_remove_delete_progress_desc
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_remove_dialog_title
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_remove_disk_note
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_remove_keep_history
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_remove_keep_history_desc
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_retry
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_settings_title
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_layout_picker_label
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

@Composable
fun LocalLibrarySettingsScreen(
    onBack: () -> Unit,
    viewModel: LocalLibrarySettingsViewModel = koinViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var addFolderCandidate by remember { mutableStateOf<LocalAddFolderCandidate?>(null) }
    var folderAccessDenied by remember { mutableStateOf(false) }
    var relinkRootId by remember { mutableStateOf<String?>(null) }
    var showClearCachesConfirm by remember { mutableStateOf(false) }

    val picker = rememberLocalFolderPicker(
        onFolderPicked = { treeUri, displayName ->
            folderAccessDenied = false
            addFolderCandidate = LocalAddFolderCandidate(
                treeUri = treeUri,
                displayName = displayName,
                relinkRootId = relinkRootId,
            )
            relinkRootId = null
        },
        onPermissionError = { folderAccessDenied = true },
    )

    // "Indexed … ago" stays honest while the screen sits open.
    var nowMs by remember { mutableLongStateOf(kotlin.time.Clock.System.now().toEpochMilliseconds()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(60_000)
            nowMs = kotlin.time.Clock.System.now().toEpochMilliseconds()
        }
    }

    JellyPlayScreenScaffold(
        title = stringResource(Res.string.local_library_settings_title),
        onBack = onBack,
    ) { paddingValues ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues),
            contentPadding = PaddingValues(
                start = 16.dp,
                top = 12.dp,
                end = 16.dp,
                bottom = floatingNavClearanceDp + 12.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item(key = "scan_banner", contentType = "banner") {
                LocalScanStateBanner(
                    scanState = state.scanState,
                    onRetry = { viewModel.reindexAll() },
                )
            }

            item(key = "add_folder", contentType = "add_folder") {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Button(
                        onClick = {
                            // Plain Add never inherits a stale relink intent
                            // left by a cancelled picker.
                            relinkRootId = null
                            picker.launch()
                        },
                        enabled = picker.isSupported,
                        colors = primaryButtonColors(),
                    ) {
                        Icon(
                            imageVector = Tabler.Outline.Plus,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(stringResource(Res.string.local_library_add_folder))
                    }
                    if (!picker.isSupported) {
                        Text(
                            text = stringResource(Res.string.local_library_picker_android_only),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 6.dp),
                        )
                    }
                    if (folderAccessDenied && picker.isSupported) {
                        Row(
                            modifier = Modifier.padding(top = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = stringResource(Res.string.local_library_folder_permission_denied),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(onClick = { picker.launch() }) {
                                Text(stringResource(Res.string.local_library_retry))
                            }
                        }
                    }
                }
            }

            item(key = "folders_header", contentType = "header") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(Res.string.local_library_folders_section),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    TextButton(
                        onClick = { viewModel.reindexAll() },
                        enabled = state.roots.isNotEmpty(),
                    ) {
                        Text(stringResource(Res.string.local_library_reindex_all))
                    }
                }
            }

            if (state.roots.isEmpty()) {
                item(key = "folders_empty", contentType = "empty") {
                    Column {
                        Text(
                            text = stringResource(Res.string.local_library_folders_empty),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (picker.isSupported) {
                            TextButton(onClick = { picker.launch() }) {
                                Text(stringResource(Res.string.local_library_add_folder))
                            }
                        }
                    }
                }
            } else {
                items(
                    items = state.roots,
                    key = { it.id },
                    contentType = { "root_card" },
                ) { root ->
                    LocalRootCard(
                        root = root,
                        nowMs = nowMs,
                        scanState = state.scanState,
                        pickerSupported = picker.isSupported,
                        onChangeLayout = { mode -> viewModel.updateLayoutMode(root.id, mode) },
                        onReindex = { viewModel.reindexRoot(root.id) },
                        onRelink = {
                            relinkRootId = root.id
                            picker.launch(root.treeUri)
                        },
                        onRemove = { viewModel.requestRemoveRoot(root) },
                    )
                }
            }

            item(key = "cache_section", contentType = "cache") {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.medium,
                    colors = settingsGroupCardColors(),
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = stringResource(Res.string.local_library_cache_section),
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Text(
                            text = stringResource(
                                Res.string.local_library_cache_size,
                                state.cacheSummary.totalCacheBytes.formatBytes(),
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                        OutlinedButton(
                            onClick = { showClearCachesConfirm = true },
                            modifier = Modifier.padding(top = 8.dp),
                        ) {
                            Text(stringResource(Res.string.local_library_clear_caches))
                        }
                    }
                }
            }
        }
    }

    addFolderCandidate?.let { candidate ->
        LocalAddFolderDialog(
            candidate = candidate,
            isRelink = candidate.relinkRootId != null,
            onDismiss = { addFolderCandidate = null },
            onConfirm = { displayName, layoutMode ->
                viewModel.addOrRelinkRoot(candidate.treeUri, displayName, layoutMode)
            },
        )
    }

    if (showClearCachesConfirm) {
        ImeAlertDialog(
            onDismissRequest = { showClearCachesConfirm = false },
            title = { Text(stringResource(Res.string.local_library_clear_caches)) },
            text = { Text(stringResource(Res.string.local_library_clear_caches_message)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showClearCachesConfirm = false
                        viewModel.clearCaches()
                    },
                ) {
                    Text(stringResource(Res.string.local_library_clear_caches))
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearCachesConfirm = false }) {
                    Text(stringResource(Res.string.local_library_cancel))
                }
            },
        )
    }

    state.pendingRemoveRoot?.let { target ->
        LocalRemoveRootDialog(
            root = target,
            onDismiss = { viewModel.dismissRemoveRoot() },
            onConfirm = { deleteProgress -> viewModel.confirmRemoveRoot(deleteProgress) },
        )
    }
}

@Composable
private fun LocalRootCard(
    root: LocalLibraryRoot,
    nowMs: Long,
    scanState: LocalScanState,
    pickerSupported: Boolean,
    onChangeLayout: (RootLayoutMode) -> Unit,
    onReindex: () -> Unit,
    onRelink: () -> Unit,
    onRemove: () -> Unit,
) {
    var layoutMenuExpanded by remember { mutableStateOf(false) }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        colors = settingsGroupCardColors(),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = root.displayName,
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f),
                )
                LocalBadge(
                    text = rootStatusLabel(root.status),
                    warning = root.status != LocalRootStatus.AVAILABLE,
                )
            }

            Text(
                text = lastIndexedLabel(root.lastIndexedAtMs, nowMs),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp),
            )

            // Per-mode explanations live in the layout menu's supporting
            // text instead of repeating the same generic sentence per card.
            val detectedLayout = root.detectedLayout
            if (root.layoutMode == RootLayoutMode.AUTO && detectedLayout != null) {
                Text(
                    text = stringResource(
                        Res.string.local_library_detected_layout_label,
                        layoutModeLabel(detectedLayout),
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(Res.string.local_library_layout_picker_label),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(modifier = Modifier.width(8.dp))
                Box {
                    OutlinedButton(onClick = { layoutMenuExpanded = true }) {
                        Text(layoutModeLabel(root.layoutMode))
                        Spacer(modifier = Modifier.width(4.dp))
                        Icon(
                            imageVector = Tabler.Outline.ChevronDown,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                    DropdownMenu(
                        expanded = layoutMenuExpanded,
                        onDismissRequest = { layoutMenuExpanded = false },
                    ) {
                        RootLayoutMode.entries.forEach { mode ->
                            DropdownMenuItem(
                                text = {
                                    Column {
                                        Text(layoutModeLabel(mode))
                                        Text(
                                            text = layoutModeDescription(mode),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                },
                                leadingIcon = {
                                    LocalMenuCheckIcon(selected = root.layoutMode == mode)
                                },
                                modifier = Modifier.semantics {
                                    selected = root.layoutMode == mode
                                },
                                onClick = {
                                    layoutMenuExpanded = false
                                    onChangeLayout(mode)
                                },
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                TextButton(onClick = onReindex) {
                    Text(stringResource(Res.string.local_library_reindex))
                }
                if (root.status != LocalRootStatus.AVAILABLE && pickerSupported) {
                    TextButton(onClick = onRelink) {
                        Text(stringResource(Res.string.local_library_relink))
                    }
                }
                Spacer(modifier = Modifier.weight(1f))
                TextButton(onClick = onRemove) {
                    Text(
                        text = stringResource(Res.string.local_library_remove),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }

            // Local feedback for this root's own scan (the screen-top
            // banner alone left the tapped card looking inert).
            val scanningThisRoot = scanState as? LocalScanState.Scanning
            if (scanningThisRoot != null && scanningThisRoot.rootId == root.id) {
                if (scanningThisRoot.totalSeries > 0) {
                    JellyPlayLinearProgressIndicator(
                        progress = {
                            scanningThisRoot.processedSeries.toFloat() /
                                scanningThisRoot.totalSeries.toFloat()
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp),
                    )
                } else {
                    JellyPlayLinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun LocalRemoveRootDialog(
    root: LocalLibraryRoot,
    onDismiss: () -> Unit,
    onConfirm: (deleteProgressAndBookmarks: Boolean) -> Unit,
) {
    var deleteProgress by remember(root.id) { mutableStateOf(false) }

    ImeAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.local_library_remove_dialog_title, root.displayName)) },
        text = {
            Column {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(MaterialTheme.shapes.small)
                        .selectable(
                            selected = !deleteProgress,
                            onClick = { deleteProgress = false },
                            role = Role.RadioButton,
                        )
                        .padding(vertical = 6.dp, horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(
                        selected = !deleteProgress,
                        onClick = null,
                    )
                    Column(modifier = Modifier.padding(start = 8.dp)) {
                        Text(
                            text = stringResource(Res.string.local_library_remove_keep_history),
                            style = MaterialTheme.typography.bodyLarge,
                        )
                        Text(
                            text = stringResource(Res.string.local_library_remove_keep_history_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(MaterialTheme.shapes.small)
                        .selectable(
                            selected = deleteProgress,
                            onClick = { deleteProgress = true },
                            role = Role.RadioButton,
                        )
                        .padding(vertical = 6.dp, horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(
                        selected = deleteProgress,
                        onClick = null,
                    )
                    Column(modifier = Modifier.padding(start = 8.dp)) {
                        Text(
                            text = stringResource(Res.string.local_library_remove_delete_progress),
                            style = MaterialTheme.typography.bodyLarge,
                        )
                        Text(
                            text = stringResource(Res.string.local_library_remove_delete_progress_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                Text(
                    text = stringResource(Res.string.local_library_remove_disk_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(deleteProgress) },
            ) {
                Text(
                    text = stringResource(Res.string.local_library_remove),
                    color = MaterialTheme.colorScheme.error,
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(Res.string.local_library_cancel))
            }
        },
    )
}

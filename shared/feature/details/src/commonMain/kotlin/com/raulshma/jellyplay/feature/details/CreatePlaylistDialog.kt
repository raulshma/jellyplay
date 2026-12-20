package com.raulshma.jellyplay.feature.details

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.unit.dp
import com.raulshma.jellyplay.core.designsystem.theme.houseTextFieldColors
import com.raulshma.jellyplay.core.ui.components.ImeAlertDialog
import com.raulshma.jellyplay.core.ui.components.JellyPlayLoadingIndicator
import com.raulshma.jellyplay.core.ui.tv.RequestOrRestoreFocus
import com.raulshma.jellyplay.feature.details.generated.resources.Res
import com.raulshma.jellyplay.feature.details.generated.resources.detail_cancel
import com.raulshma.jellyplay.feature.details.generated.resources.detail_playlist_create
import com.raulshma.jellyplay.feature.details.generated.resources.detail_playlist_desc_label
import com.raulshma.jellyplay.feature.details.generated.resources.detail_playlist_name_label
import com.raulshma.jellyplay.feature.details.generated.resources.detail_playlist_new_title
import com.raulshma.jellyplay.feature.details.generated.resources.detail_playlist_rename
import com.raulshma.jellyplay.feature.details.generated.resources.detail_playlist_save
import org.jetbrains.compose.resources.stringResource

/**
 * Create-and-add playlist dialog for the detail-screen Add-to-Playlist flow.
 */
@Composable
internal fun CreatePlaylistDialog(
    isLoading: Boolean,
    onConfirm: (name: String, overview: String) -> Unit,
    onDismiss: () -> Unit,
) {
    PlaylistFormDialog(
        title = stringResource(Res.string.detail_playlist_new_title),
        confirmLabel = stringResource(Res.string.detail_playlist_create),
        initialName = "",
        initialOverview = "",
        focusTag = "create_playlist_name",
        isLoading = isLoading,
        onConfirm = onConfirm,
        onDismiss = onDismiss,
    )
}

/** Rename playlist dialog hosted from `MediaDetailScreen`'s overflow menu. */
@Composable
internal fun RenamePlaylistDialog(
    initialName: String,
    initialOverview: String,
    isLoading: Boolean,
    onConfirm: (name: String, overview: String) -> Unit,
    onDismiss: () -> Unit,
) {
    PlaylistFormDialog(
        title = stringResource(Res.string.detail_playlist_rename),
        confirmLabel = stringResource(Res.string.detail_playlist_save),
        initialName = initialName,
        initialOverview = initialOverview,
        focusTag = "rename_playlist_name",
        isLoading = isLoading,
        onConfirm = onConfirm,
        onDismiss = onDismiss,
    )
}

@Composable
private fun PlaylistFormDialog(
    title: String,
    confirmLabel: String,
    initialName: String,
    initialOverview: String,
    focusTag: String,
    isLoading: Boolean,
    onConfirm: (name: String, overview: String) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by remember(initialName) { mutableStateOf(initialName) }
    var overview by remember(initialOverview) { mutableStateOf(initialOverview) }
    val nameFocusRequester = remember { FocusRequester() }
    RequestOrRestoreFocus(nameFocusRequester, focusTag)

    ImeAlertDialog(
        onDismissRequest = { if (!isLoading) onDismiss() },
        title = { Text(title) },
        text = {
            Column {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(Res.string.detail_playlist_name_label)) },
                    singleLine = true,
                    enabled = !isLoading,
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(nameFocusRequester),
                    colors = houseTextFieldColors(),
                )
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = overview,
                    onValueChange = { overview = it },
                    label = { Text(stringResource(Res.string.detail_playlist_desc_label)) },
                    minLines = 2,
                    maxLines = 4,
                    enabled = !isLoading,
                    modifier = Modifier.fillMaxWidth(),
                    colors = houseTextFieldColors(),
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(name, overview) },
                enabled = !isLoading && name.isNotBlank(),
            ) {
                if (isLoading) {
                    JellyPlayLoadingIndicator(
                        modifier = Modifier.height(18.dp),
                        color = MaterialTheme.colorScheme.primary,
                    )
                } else {
                    Text(confirmLabel)
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !isLoading) {
                Text(stringResource(Res.string.detail_cancel))
            }
        },
    )
}

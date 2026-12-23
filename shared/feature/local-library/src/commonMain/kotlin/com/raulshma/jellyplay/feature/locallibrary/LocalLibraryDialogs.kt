package com.raulshma.jellyplay.feature.locallibrary

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.raulshma.jellyplay.core.designsystem.theme.houseTextFieldColors
import com.raulshma.jellyplay.core.model.RootLayoutMode
import com.raulshma.jellyplay.core.ui.components.ImeAlertDialog
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.Res
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_add_folder
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_cancel
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_choose_layout_title
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_folder_name_label
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_layout_picker_label
import org.jetbrains.compose.resources.stringResource

internal data class LocalAddFolderCandidate(
    val treeUri: String,
    val displayName: String,
)

@Composable
internal fun LocalAddFolderDialog(
    candidate: LocalAddFolderCandidate,
    onDismiss: () -> Unit,
    onConfirm: (displayName: String, layoutMode: RootLayoutMode) -> Unit,
) {
    var displayName by remember(candidate.treeUri) { mutableStateOf(candidate.displayName) }
    var selectedLayout by remember(candidate.treeUri) { mutableStateOf(RootLayoutMode.AUTO) }

    ImeAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.local_library_choose_layout_title)) },
        text = {
            Column {
                OutlinedTextField(
                    value = displayName,
                    onValueChange = { displayName = it },
                    label = { Text(stringResource(Res.string.local_library_folder_name_label)) },
                    singleLine = true,
                    colors = houseTextFieldColors(),
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    text = stringResource(Res.string.local_library_layout_picker_label),
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.padding(top = 12.dp, bottom = 4.dp),
                )
                RootLayoutMode.entries.forEach { mode ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(MaterialTheme.shapes.small)
                            .selectable(
                                selected = selectedLayout == mode,
                                onClick = { selectedLayout = mode },
                                role = Role.RadioButton,
                            )
                            .padding(vertical = 6.dp, horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(
                            selected = selectedLayout == mode,
                            onClick = null,
                        )
                        Column(modifier = Modifier.padding(start = 8.dp)) {
                            Text(text = layoutModeLabel(mode), style = MaterialTheme.typography.bodyLarge)
                            Text(
                                text = layoutModeDescription(mode),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val cleanName = displayName.trim().ifBlank { candidate.displayName }
                    onDismiss()
                    onConfirm(cleanName, selectedLayout)
                },
                enabled = displayName.trim().isNotEmpty() || candidate.displayName.isNotBlank(),
            ) {
                Text(stringResource(Res.string.local_library_add_folder))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(Res.string.local_library_cancel))
            }
        },
    )
}

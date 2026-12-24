package com.raulshma.jellyplay.feature.locallibrary

import android.content.ContentResolver
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.Res
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_default_folder_name
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.stringResource

@Composable
actual fun rememberLocalFolderPicker(
    onFolderPicked: (treeUri: String, displayName: String) -> Unit,
    onPermissionError: () -> Unit,
): LocalFolderPickerLauncher {
    val context = LocalContext.current
    val defaultFolderName = stringResource(Res.string.local_library_default_folder_name)
    val currentOnFolderPicked by rememberUpdatedState(onFolderPicked)
    val currentOnPermissionError by rememberUpdatedState(onPermissionError)
    val scope = rememberCoroutineScope()

    val launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
    ) { uri: Uri? ->
        if (uri != null) {
            val treeUri = uri.toString()
            scope.launch {
                // Persisting the grant and resolving the display name's
                // ContentResolver.query are blocking provider calls: keep
                // them off the main thread and deliver callbacks back on it.
                val displayName = withContext(Dispatchers.IO) {
                    val persisted = runCatching {
                        context.contentResolver.takePersistableUriPermission(
                            uri,
                            Intent.FLAG_GRANT_READ_URI_PERMISSION,
                        )
                        true
                    }.getOrDefault(false)
                    if (!persisted) {
                        null
                    } else {
                        resolveFolderDisplayName(context.contentResolver, uri, defaultFolderName)
                    }
                }
                if (displayName == null) {
                    currentOnPermissionError()
                } else {
                    currentOnFolderPicked(treeUri, displayName)
                }
            }
        }
    }

    return LocalFolderPickerLauncher(
        isSupported = true,
        launchImpl = { launcher.launch(null) },
        launchWithInitialImpl = { initial ->
            launcher.launch(initial?.takeIf { it.isNotBlank() }?.let(Uri::parse))
        },
    )
}

private fun resolveFolderDisplayName(
    contentResolver: ContentResolver,
    uri: Uri,
    defaultFolderName: String,
): String {
    val treeDocId = runCatching { DocumentsContract.getTreeDocumentId(uri) }.getOrNull()
    if (treeDocId != null) {
        val documentUri = runCatching {
            DocumentsContract.buildDocumentUriUsingTree(uri, treeDocId)
        }.getOrNull()
        if (documentUri != null) {
            val queried = runCatching {
                contentResolver.query(
                    documentUri,
                    arrayOf(OpenableColumns.DISPLAY_NAME),
                    null,
                    null,
                    null,
                ).use { cursor ->
                    if (cursor != null && cursor.moveToFirst()) {
                        val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (index >= 0) cursor.getString(index) else null
                    } else {
                        null
                    }
                }
            }.getOrNull()
            if (!queried.isNullOrBlank()) return queried
        }
    }
    val afterColon = treeDocId?.substringAfterLast(':', "")?.trimEnd('/')?.takeIf { it.isNotEmpty() }
    return afterColon
        ?: uri.lastPathSegment?.substringAfterLast(':')?.takeIf { it.isNotEmpty() }
        ?: uri.lastPathSegment
        ?: defaultFolderName
}

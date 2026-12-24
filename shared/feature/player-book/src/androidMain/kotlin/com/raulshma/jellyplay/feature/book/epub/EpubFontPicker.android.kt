package com.raulshma.jellyplay.feature.book.epub

import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import com.raulshma.jellyplay.core.concurrency.runCatchingRethrowingCancellation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val FONT_MIME_TYPES = arrayOf(
    "font/ttf",
    "font/otf",
    "application/x-font-ttf",
    "application/x-font-opentype",
    "application/octet-stream",
)

@Composable
actual fun rememberEpubFontPicker(
    onFontPicked: (displayName: String, bytes: ByteArray) -> Unit,
): EpubFontPickerLauncher {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val currentOnFontPicked by rememberUpdatedState(onFontPicked)

    val launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                val picked = runCatchingRethrowingCancellation {
                    withContext(Dispatchers.IO) {
                        val displayName = queryFontDisplayName(context, uri)
                        if (!displayName.lowercase().let { it.endsWith(".ttf") || it.endsWith(".otf") }) {
                            return@withContext null
                        }
                        val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                            ?: return@withContext null
                        displayName to bytes
                    }
                }.getOrNull()
                if (picked != null) currentOnFontPicked(picked.first, picked.second)
            }
        }
    }

    return EpubFontPickerLauncher(
        isSupported = true,
        launchImpl = { launcher.launch(FONT_MIME_TYPES) },
    )
}

private fun queryFontDisplayName(context: android.content.Context, uri: Uri): String {
    val queried = runCatching {
        context.contentResolver.query(
            uri,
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
    return queried?.takeIf { it.isNotBlank() }
        ?: uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
        ?: "font.ttf"
}

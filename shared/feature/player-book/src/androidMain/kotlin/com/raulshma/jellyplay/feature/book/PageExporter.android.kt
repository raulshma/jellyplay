package com.raulshma.jellyplay.feature.book

import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import java.io.File
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal actual val hasPageShareSheet: Boolean = true

@Composable
internal actual fun rememberPageExporter(): PageExporter {
    val context = LocalContext.current
    val resolver = context.contentResolver
    val destination = remember { AtomicReference<CompletableDeferred<android.net.Uri?>?>(null) }
    val saveAs = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("image/*")) {
        destination.getAndSet(null)?.complete(it)
    }
    return remember(context, saveAs) {
        PageExporter { action, image, name, folder ->
            if (action == PageAction.SAVE) {
                if (Build.VERSION.SDK_INT >= 29) {
                    withContext(Dispatchers.IO) { savePage(context, image, name, folder) }
                } else {
                    val pending = CompletableDeferred<android.net.Uri?>()
                    destination.set(pending)
                    val uri = try {
                        saveAs.launch(name)
                        pending.await() ?: return@PageExporter true
                    } finally {
                        destination.compareAndSet(pending, null)
                    }
                    withContext(Dispatchers.IO) {
                        resolver.openOutputStream(uri)?.use { it.write(image.bytes) } != null
                    }
                }
            } else {
                val uri = withContext(Dispatchers.IO) {
                    val dir = File(context.cacheDir, "shared_images").apply { mkdirs() }
                    val file = File.createTempFile("page-", "." + image.extension, dir)
                    file.writeBytes(image.bytes)
                    FileProvider.getUriForFile(context, context.packageName + ".fileprovider", file)
                }
                val clip = ClipData.newUri(resolver, name, uri)
                when (action) {
                    PageAction.SHARE -> {
                        val intent = Intent(Intent.ACTION_SEND).apply {
                            type = image.mime
                            clipData = clip
                            putExtra(Intent.EXTRA_STREAM, uri)
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        context.startActivity(Intent.createChooser(intent, null))
                        true
                    }
                    PageAction.COPY -> {
                        context.getSystemService(ClipboardManager::class.java).setPrimaryClip(clip)
                        true
                    }
                    else -> false
                }
            }
        }
    }
}

@androidx.annotation.RequiresApi(29)
private fun savePage(context: Context, image: ComicImage, name: String, folder: String?): Boolean {
    val resolver = context.contentResolver
    val values = ContentValues().apply {
        put(MediaStore.Images.Media.DISPLAY_NAME, name)
        put(MediaStore.Images.Media.MIME_TYPE, image.mime)
        put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/JellyPlay/" + (folder ?: ""))
        put(MediaStore.Images.Media.IS_PENDING, 1)
    }
    val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return false
    var complete = false
    try {
        val stream = resolver.openOutputStream(uri) ?: return false
        stream.use { it.write(image.bytes) }
        values.clear()
        values.put(MediaStore.Images.Media.IS_PENDING, 0)
        complete = resolver.update(uri, values, null, null) > 0
        return complete
    } finally {
        if (!complete) resolver.delete(uri, null, null)
    }
}

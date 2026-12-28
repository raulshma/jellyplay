package com.raulshma.jellyplay.feature.book

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.raulshma.jellyplay.core.concurrency.runCatchingRethrowingCancellation
import com.raulshma.jellyplay.core.ui.components.JellyPlayCircularProgressIndicator
import com.raulshma.jellyplay.core.ui.components.TvSafeSheet
import com.raulshma.jellyplay.feature.book.generated.resources.*
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

private enum class ExportPhase { IDLE, BUSY, FAILED }

internal enum class PageAction { SAVE, SHARE, COPY, COVER }

internal class ComicImage(val bytes: ByteArray, val extension: String) {
    val mime get() = if (extension == "jpg") "image/jpeg" else "image/$extension"
}

internal interface OriginalPageSource {
    suspend fun originalPage(index: Int): ComicImage?
}

internal fun safePageName(raw: String): String = raw.map {
    if (it.isLetterOrDigit() || it == '-' || it == '_' || it == ' ') it else '_'
}.joinToString("").take(60).trim().ifBlank { "JellyPlay" }

internal fun interface PageExporter {
    suspend fun export(action: PageAction, image: ComicImage, name: String, folder: String?): Boolean
}

@Composable
internal expect fun rememberPageExporter(): PageExporter

internal expect val hasPageShareSheet: Boolean

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
internal fun ComicPageActions(
    page: Int,
    title: String,
    controller: ComicReaderController,
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val exporter = rememberPageExporter()
    var phase by remember(page) { mutableStateOf(ExportPhase.IDLE) }
    val busy = phase == ExportPhase.BUSY
    TvSafeSheet(onDismissRequest = { if (!busy) onDismiss() }) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            SheetTitle(stringResource(Res.string.book_reader_bookmark_page, page + 1))
            if (busy) JellyPlayCircularProgressIndicator()
            if (phase == ExportPhase.FAILED) Text(stringResource(Res.string.comic_failed))
            PageAction.entries.forEach { action ->
                if (action == PageAction.COVER && !controller.canSetCover) return@forEach
                val label = when (action) {
                    PageAction.SAVE -> Res.string.book_reader_dialog_save
                    PageAction.SHARE -> if (hasPageShareSheet) Res.string.comic_share else Res.string.comic_reveal
                    PageAction.COPY -> Res.string.comic_copy
                    PageAction.COVER -> Res.string.comic_cover
                }
                TextButton(
                    enabled = !busy,
                    onClick = {
                        phase = ExportPhase.BUSY
                        scope.launch {
                            val success = runCatchingRethrowingCancellation {
                                controller.pageAction(page, title, action, exporter)
                            }.getOrDefault(false)
                            if (success) onDismiss() else phase = ExportPhase.FAILED
                        }
                    },
                ) { Text(stringResource(label)) }
            }
        }
    }
}

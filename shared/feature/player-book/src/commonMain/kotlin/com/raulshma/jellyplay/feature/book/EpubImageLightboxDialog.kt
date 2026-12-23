package com.raulshma.jellyplay.feature.book

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.composables.icons.tabler.Tabler
import com.composables.icons.tabler.outline.X
import com.raulshma.jellyplay.core.concurrency.runCatchingRethrowingCancellation
import com.raulshma.jellyplay.core.ui.image.decodeImageBytes
import com.raulshma.jellyplay.feature.book.epub.EpubEvent
import com.raulshma.jellyplay.feature.book.generated.resources.Res
import com.raulshma.jellyplay.feature.book.generated.resources.book_reader_lightbox_close
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okio.ByteString.Companion.decodeBase64
import org.jetbrains.compose.resources.stringResource

private const val MIN_LIGHTBOX_SCALE = 1f
private const val DOUBLE_TAP_LIGHTBOX_SCALE = 2.5f
private const val MAX_LIGHTBOX_SCALE = 5f
private const val LIGHTBOX_DECODE_MAX_EDGE_PX = 4096

/**
 * Full-screen black lightbox for an EPUB illustration (`imageTap`): decodes
 * the data URL off the UI thread, supports pinch-zoom, pan and double-tap
 * zoom toggle, with a persistent close action. Screen-local (lives in
 * [ReaderSheetStack.lightboxImage]) so its state never touches the VM's
 * member budget.
 */
@Composable
internal fun EpubImageLightboxDialog(
    event: EpubEvent.ImageTap,
    onDismiss: () -> Unit,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnClickOutside = true,
        ),
    ) {
        val decoded by produceState<ImageBitmap?>(initialValue = null, event.dataUrl) {
            val base64 = event.dataUrl.substringAfter(',', "")
            val bytes = runCatchingRethrowingCancellation {
                base64.decodeBase64()?.toByteArray()
            }.getOrNull()
            value = if (bytes == null || bytes.isEmpty()) {
                null
            } else {
                withContext(Dispatchers.Default) {
                    decodeImageBytes(bytes, maxEdgePx = LIGHTBOX_DECODE_MAX_EDGE_PX)
                }
            }
        }
        var scale by remember(event.dataUrl) { mutableFloatStateOf(MIN_LIGHTBOX_SCALE) }
        var offset by remember(event.dataUrl) { mutableStateOf(Offset.Zero) }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
                .pointerInput(event.dataUrl) {
                    detectTapGestures(
                        onDoubleTap = {
                            if (scale > MIN_LIGHTBOX_SCALE) {
                                scale = MIN_LIGHTBOX_SCALE
                                offset = Offset.Zero
                            } else {
                                scale = DOUBLE_TAP_LIGHTBOX_SCALE
                            }
                        },
                    )
                }
                .pointerInput(event.dataUrl) {
                    detectTransformGestures { _, pan, zoom, _ ->
                        val nextScale = (scale * zoom).coerceIn(MIN_LIGHTBOX_SCALE, MAX_LIGHTBOX_SCALE)
                        scale = nextScale
                        offset = if (nextScale <= MIN_LIGHTBOX_SCALE) Offset.Zero else offset + pan
                    }
                },
        ) {
            val bitmap = decoded
            if (bitmap != null) {
                Image(
                    bitmap = bitmap,
                    contentDescription = event.alt.ifBlank { null },
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                            translationX = offset.x
                            translationY = offset.y
                        },
                )
            } else if (event.alt.isNotBlank()) {
                Text(
                    text = event.alt,
                    style = MaterialTheme.typography.bodyLarge,
                    color = Color.White,
                    modifier = Modifier.align(Alignment.Center).padding(32.dp),
                )
            }

            IconButton(
                onClick = onDismiss,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .statusBarsPadding()
                    .padding(16.dp),
            ) {
                Icon(
                    imageVector = Tabler.Outline.X,
                    contentDescription = stringResource(Res.string.book_reader_lightbox_close),
                    tint = Color.White,
                )
            }
        }
    }
}

package com.raulshma.jellyplay.feature.book

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import java.awt.Desktop
import java.awt.Toolkit
import java.awt.datatransfer.DataFlavor
import java.awt.datatransfer.Transferable
import java.awt.datatransfer.UnsupportedFlavorException
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal actual val hasPageShareSheet: Boolean = false

@Composable
internal actual fun rememberPageExporter(): PageExporter = remember {
    PageExporter { action, image, name, folder ->
        withContext(Dispatchers.IO) {
            val file = if (action == PageAction.SAVE) {
                val pictures = File(System.getProperty("user.home"), "Pictures/JellyPlay")
                val directory = if (folder != null) File(pictures, folder) else pictures
                directory.mkdirs()
                val target = File(directory, name)
                if (target.createNewFile()) target else Files.createTempFile(
                    directory.toPath(), name.substringBeforeLast('.') + "-", "." + image.extension,
                ).toFile()
            } else {
                File.createTempFile("JellyPlay-", "." + image.extension).also { it.deleteOnExit() }
            }
            file.writeBytes(image.bytes)
            when (action) {
                PageAction.SAVE -> true
                PageAction.SHARE -> {
                    val desktop = Desktop.getDesktop()
                    if (desktop.isSupported(Desktop.Action.BROWSE_FILE_DIR)) desktop.browseFileDirectory(file)
                    else desktop.open(file.parentFile)
                    true
                }
                PageAction.COPY -> {
                    Toolkit.getDefaultToolkit().systemClipboard.setContents(PageTransfer(file), null)
                    true
                }
                PageAction.COVER -> false
            }
        }
    }
}

private class PageTransfer(private val file: File) : Transferable {
    override fun getTransferDataFlavors() = arrayOf(DataFlavor.javaFileListFlavor, DataFlavor.imageFlavor)
    override fun isDataFlavorSupported(flavor: DataFlavor) = flavor in transferDataFlavors
    override fun getTransferData(flavor: DataFlavor): Any = when (flavor) {
        DataFlavor.javaFileListFlavor -> listOf(file)
        DataFlavor.imageFlavor -> Toolkit.getDefaultToolkit().createImage(file.absolutePath)
        else -> throw UnsupportedFlavorException(flavor)
    }
}

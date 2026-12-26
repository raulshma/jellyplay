package com.raulshma.jellyplay.feature.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import java.awt.Desktop
import java.io.File

/**
 * Desktop actual of the [PlatformIntents] seam: URLs browse through the AWT
 * `Desktop`, exported log files reveal/open via `Desktop`, and there is no
 * per-app system notification settings surface.
 */
internal class DesktopPlatformIntents : PlatformIntents {
    override fun openUrl(url: String) {
        runCatching { Desktop.getDesktop().browse(java.net.URI(url)) }
    }

    override fun shareLogFile(subject: String, chooserTitle: String, fileUri: String) {
        val file = File(fileUri)
        if (!file.exists()) return
        runOnBackgroundThread("jellyplay-reveal-log") {
            runCatching {
                val desktop = Desktop.getDesktop()
                if (desktop.isSupported(Desktop.Action.BROWSE_FILE_DIR)) {
                    desktop.browseFileDirectory(file)
                } else if (desktop.isSupported(Desktop.Action.OPEN)) {
                    desktop.open(file.parentFile ?: file)
                }
            }
        }
    }

    override fun shareJson(subject: String, chooserTitle: String, body: String) {
        // No system share sheet on desktop — the screen already copied the
        // JSON to the clipboard before calling this, so the share degrades to
        // that clipboard copy.
    }

    override fun canOpenSystemNotificationSettings(): Boolean = false

    override fun openSystemNotificationSettings() {
        // No per-app system notification settings on desktop.
    }

    override fun openLogsFolder(dirPath: String) {
        runOnBackgroundThread("jellyplay-open-logs") {
            runCatching {
                val dir = File(dirPath).apply { mkdirs() }
                val desktop = Desktop.getDesktop()
                if (desktop.isSupported(Desktop.Action.OPEN)) {
                    desktop.open(dir)
                }
            }
        }
    }

    private fun runOnBackgroundThread(name: String, block: () -> Unit) {
        Thread(block, name).apply {
            isDaemon = true
            start()
        }
    }
}

@Composable
internal actual fun rememberPlatformIntents(): PlatformIntents =
    remember { DesktopPlatformIntents() }

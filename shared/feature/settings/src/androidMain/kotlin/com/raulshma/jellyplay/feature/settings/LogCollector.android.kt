package com.raulshma.jellyplay.feature.settings

import android.content.Context
import android.os.Build
import androidx.core.content.FileProvider
import java.io.File

/**
 * Android actual of the [LogCollector] seam: writes a redacted bundle with
 * diagnostics header, latest crash report, persistent rotating app logs, and
 * a bounded redacted `logcat -d --pid` tail, pruning stale exports under
 * `cacheDir/shared_logs/` before returning the FileProvider Uri.
 */
internal class AndroidLogCollector(
    private val context: Context,
) : LogCollector {
    override fun collectLogs(appVersion: String, buildType: String, serverAddress: String?): String? =
        collectLogsWithMetadata(appVersion, buildType, serverAddress, serverVersion = null, verboseNetworkLogging = null)

    override fun collectLogsWithMetadata(
        appVersion: String,
        buildType: String,
        serverAddress: String?,
        serverVersion: String?,
        verboseNetworkLogging: Boolean?,
    ): String? {
        val exportDir = File(context.cacheDir, "shared_logs")
        val logsDir = File(context.filesDir, "logs")
        val platform = "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}) — ${Build.MANUFACTURER} ${Build.MODEL}"
        val pid = android.os.Process.myPid()
        val logFile = LogBundleWriter.writeBundle(
            exportDir = exportDir,
            logsDir = logsDir,
            appVersion = appVersion,
            buildType = buildType,
            platform = platform,
            serverAddress = serverAddress,
            serverVersion = serverVersion,
            verboseNetworkLogging = verboseNetworkLogging,
            extraSectionTitle = "Logcat (PID $pid)",
            extraLinesProvider = { captureLogcatTail(pid, LogBundleWriter.MAX_EXTRA_LINES) },
        )
        return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", logFile).toString()
    }

    private fun captureLogcatTail(pid: Int, maxLines: Int): List<String> {
        val process = ProcessBuilder("logcat", "-d", "--pid=$pid", "-v", "time")
            .redirectErrorStream(true)
            .start()
        return try {
            val tail = ArrayDeque<String>(minOf(maxLines, 256))
            process.inputStream.bufferedReader().useLines { seq ->
                for (line in seq) {
                    if (tail.size >= maxLines) {
                        tail.removeFirst()
                    }
                    tail.addLast(line)
                }
            }
            tail.toList()
        } finally {
            runCatching { process.destroy() }
        }
    }
}

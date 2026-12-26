package com.raulshma.jellyplay.feature.settings

import java.io.File

/**
 * Desktop actual of the [LogCollector] seam: writes a redacted bundle with
 * diagnostics header, latest `crash-*.log`, and persistent rotating
 * `app.log*` files into `<logsDir>/shared_logs/` and returns the absolute file
 * path for [PlatformIntents.shareLogFile].
 */
internal class DesktopLogCollector(
    private val logsDir: File,
) : LogCollector {
    override fun collectLogs(appVersion: String, buildType: String, serverAddress: String?): String? =
        collectLogsWithMetadata(appVersion, buildType, serverAddress, serverVersion = null, verboseNetworkLogging = null)

    override fun collectLogsWithMetadata(
        appVersion: String,
        buildType: String,
        serverAddress: String?,
        serverVersion: String?,
        verboseNetworkLogging: Boolean?,
    ): String? =
        runCatching {
            val exportDir = File(logsDir, "shared_logs")
            val platform = "${System.getProperty("os.name")} ${System.getProperty("os.version")} (${System.getProperty("os.arch")})"
            LogBundleWriter.writeBundle(
                exportDir = exportDir,
                logsDir = logsDir,
                appVersion = appVersion,
                buildType = buildType,
                platform = platform,
                serverAddress = serverAddress,
                serverVersion = serverVersion,
                verboseNetworkLogging = verboseNetworkLogging,
            ).absolutePath
        }.getOrNull()
}

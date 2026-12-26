package com.raulshma.jellyplay.feature.settings

/**
 * Platform seam behind [AboutViewModel.sendAppLogs] and [AppLogsViewModel.exportLogs].
 * Collects the app's diagnostics bundle into a shareable file and returns an
 * opaque platform reference to it (FileProvider Uri on Android, file path on
 * Desktop), or null on failure.
 */
fun interface LogCollector {
    fun collectLogs(appVersion: String, buildType: String, serverAddress: String?): String?

    /** Extended overload carrying optional server version and verbose network logging state. */
    fun collectLogsWithMetadata(
        appVersion: String,
        buildType: String,
        serverAddress: String?,
        serverVersion: String? = null,
        verboseNetworkLogging: Boolean? = null,
    ): String? = collectLogs(appVersion, buildType, serverAddress)
}

package com.raulshma.jellyplay.feature.settings

import com.raulshma.jellyplay.core.data.log.RotatingFileLogSink
import com.raulshma.jellyplay.core.model.log.AppLogRegistry
import com.raulshma.jellyplay.core.model.log.LogRedactor
import java.io.BufferedWriter
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStreamWriter
import java.nio.charset.StandardCharsets
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Shared JVM bundle writer behind both `AndroidLogCollector` and
 * `DesktopLogCollector`.
 *
 * Emits:
 *  1. Diagnostics header (version, build type, platform, server, server version, verbose network logging, timestamp)
 *  2. Latest `crash-*.log` from [logsDir] (sorted numerically by `(epochMillis, seq)`), capped by UTF-8 bytes
 *  3. Rotating persistent logs (`app.log.1` → `app.log`) read under the active sink's lock when available
 *  4. Optional platform tail section (Android logcat dump)
 *
 * Every line passes through [LogRedactor.redactLine] defensively before
 * hitting the export file, and stale `jellyplay_logs_*.txt` exports in
 * [exportDir] are pruned before writing the new bundle.
 */
internal object LogBundleWriter {

    private const val EXPORT_PREFIX = "jellyplay_logs_"
    private const val EXPORT_SUFFIX = ".txt"
    private const val EXPORT_MAX_AGE_MS = 60L * 60L * 1000L // 1 hour
    private const val MAX_CRASH_BYTES = 64L * 1024L
    const val MAX_EXTRA_LINES = 2_000
    private val CRASH_NAME_REGEX = Regex("^crash-(\\d+)(?:-(\\d+))?\\.log$")

    fun writeBundle(
        exportDir: File,
        logsDir: File?,
        appVersion: String,
        buildType: String,
        platform: String,
        serverAddress: String?,
        serverVersion: String? = null,
        verboseNetworkLogging: Boolean? = null,
        extraSectionTitle: String? = null,
        extraLinesProvider: (() -> List<String>)? = null,
        clockMillis: () -> Long = System::currentTimeMillis,
    ): File {
        exportDir.mkdirs()
        val now = clockMillis()
        pruneOldExports(exportDir, now)

        val outFile = File(exportDir, "$EXPORT_PREFIX$now$EXPORT_SUFFIX")
        val iso = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }.format(Date(now))

        BufferedWriter(OutputStreamWriter(FileOutputStream(outFile), StandardCharsets.UTF_8)).use { writer ->
            writer.write(
                LogRedactor.formatDiagnosticsHeader(
                    appVersion = appVersion,
                    buildType = buildType,
                    platform = platform,
                    serverAddress = serverAddress,
                    serverVersion = serverVersion,
                    verboseNetworkLogging = verboseNetworkLogging,
                    timestampIso = iso,
                ),
            )
            writer.newLine()

            if (logsDir != null && logsDir.isDirectory) {
                val latestCrash = logsDir.listFiles { file ->
                    file.isFile && parseCrashOrder(file.name) != null
                }?.maxWithOrNull(
                    compareBy<File> { parseCrashOrder(it.name)!!.first }
                        .thenBy { parseCrashOrder(it.name)!!.second },
                )

                if (latestCrash != null) {
                    writer.write("--- Latest Crash Report (${latestCrash.name}) ---")
                    writer.newLine()
                    writeRedactedFile(writer, latestCrash, MAX_CRASH_BYTES)
                    writer.newLine()
                }

                writer.write("--- App Logs ---")
                writer.newLine()
                val sameDirAsRegistry = AppLogRegistry.logDirectoryPath()
                    ?.let { runCatching { File(it).canonicalPath == logsDir.canonicalPath }.getOrDefault(false) }
                    ?: false
                var wroteAny = false
                if (sameDirAsRegistry) {
                    val handled = AppLogRegistry.exportLines { line ->
                        wroteAny = true
                        writer.write(LogRedactor.redactLine(line))
                        writer.newLine()
                    }
                    if (!handled) {
                        wroteAny = writeRotatingFilesDirectly(writer, logsDir)
                    }
                } else {
                    wroteAny = writeRotatingFilesDirectly(writer, logsDir)
                }
                if (!wroteAny) {
                    writer.write("(no persistent app log entries yet)")
                    writer.newLine()
                }
                writer.newLine()
            }

            if (extraSectionTitle != null && extraLinesProvider != null) {
                writer.write("--- $extraSectionTitle ---")
                writer.newLine()
                val lines = try {
                    extraLinesProvider().takeLast(MAX_EXTRA_LINES)
                } catch (e: Exception) {
                    listOf("Unable to capture $extraSectionTitle: ${e.message}")
                }
                if (lines.isEmpty()) {
                    writer.write("(empty)")
                    writer.newLine()
                } else {
                    for (line in lines) {
                        writer.write(LogRedactor.redactLine(line))
                        writer.newLine()
                    }
                }
            }
        }
        return outFile
    }

    internal fun parseCrashOrder(fileName: String): Pair<Long, Int>? {
        val match = CRASH_NAME_REGEX.matchEntire(fileName) ?: return null
        val millis = match.groupValues[1].toLongOrNull() ?: return null
        val seq = match.groupValues[2].toIntOrNull() ?: 0
        return millis to seq
    }

    internal fun pruneOldExports(exportDir: File, nowMillis: Long) {
        val cutoff = nowMillis - EXPORT_MAX_AGE_MS
        exportDir.listFiles { file ->
            file.isFile && file.name.startsWith(EXPORT_PREFIX) && file.name.endsWith(EXPORT_SUFFIX)
        }?.forEach { file ->
            if (file.lastModified() < cutoff) {
                runCatching { file.delete() }
            }
        }
    }

    private fun writeRotatingFilesDirectly(writer: BufferedWriter, logsDir: File): Boolean {
        val appLogFiles = listOf(
            File(logsDir, RotatingFileLogSink.ARCHIVE_FILE_NAME),
            File(logsDir, RotatingFileLogSink.ACTIVE_FILE_NAME),
        ).filter { it.isFile }
        if (appLogFiles.isEmpty()) return false
        var wrote = false
        for (logFile in appLogFiles) {
            if (writeRedactedFile(writer, logFile, maxBytes = null) > 0L) {
                wrote = true
            }
        }
        return wrote
    }

    private fun writeRedactedFile(writer: BufferedWriter, file: File, maxBytes: Long?): Long {
        var bytesWritten = 0L
        file.bufferedReader(StandardCharsets.UTF_8).useLines { seq ->
            for (line in seq) {
                val safe = LogRedactor.redactLine(line)
                val lineBytes = safe.toByteArray(StandardCharsets.UTF_8).size.toLong() + 1L
                if (maxBytes != null && bytesWritten + lineBytes > maxBytes) {
                    writer.write("...(truncated)")
                    writer.newLine()
                    return bytesWritten
                }
                writer.write(safe)
                writer.newLine()
                bytesWritten += lineBytes
            }
        }
        return bytesWritten
    }
}

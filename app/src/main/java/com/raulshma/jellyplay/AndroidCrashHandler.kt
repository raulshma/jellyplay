package com.raulshma.jellyplay

import com.raulshma.jellyplay.core.model.log.AppLogLevel
import com.raulshma.jellyplay.core.model.log.AppLogRegistry
import com.raulshma.jellyplay.core.model.log.LogRedactor
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.nio.charset.StandardCharsets
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Uncaught-exception handler for Android, mirroring Desktop's
 * `DesktopCrashHandler`.
 *
 * Writes a redacted, UTF-8-safe size-capped `crash-<epochMillis>.log` into
 * [logsDir] (rotating to keep the newest [maxFiles] reports using numeric
 * `(epochMillis, seq)` ordering), logs a marker line into [AppLogRegistry],
 * and always chains to whatever default handler was installed before even if
 * formatting encounters an `Error`.
 */
class AndroidCrashHandler(
    private val logsDir: File,
    private val maxFiles: Int = DEFAULT_MAX_FILES,
    private val maxReportBytes: Int = DEFAULT_MAX_REPORT_BYTES,
    private val clockMillis: () -> Long = System::currentTimeMillis,
) {
    init {
        require(maxFiles >= 1) { "maxFiles must be >= 1, got $maxFiles" }
        require(maxReportBytes > 0) { "maxReportBytes must be > 0, got $maxReportBytes" }
    }

    @Volatile
    private var installed = false

    fun install(): AndroidCrashHandler {
        synchronized(this) {
            if (installed) return this
            installed = true
            val previous = Thread.getDefaultUncaughtExceptionHandler()
            Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
                try {
                    writeCrashReport(thread.name, throwable)
                } catch (_: Throwable) {
                    // Guarantee previous handler runs even under OOM / StackOverflow.
                }
                previous?.uncaughtException(thread, throwable)
            }
            return this
        }
    }

    internal fun writeCrashReport(threadName: String, throwable: Throwable): File? {
        synchronized(this) {
            return try {
                if (!logsDir.exists() && !logsDir.mkdirs()) return null
                val ts = clockMillis()
                val file = reserveCrashFile(ts)
                val body = try {
                    formatReport(ts, threadName, throwable)
                } catch (_: Throwable) {
                    "JellyPlay Android Crash Report\nThread: $threadName\nException: ${throwable::class.java.name}\n"
                }
                file.writeText(body, StandardCharsets.UTF_8)
                pruneOldReports()
                AppLogRegistry.record(
                    AppLogLevel.ERROR,
                    "Crash",
                    "Uncaught exception on thread '$threadName' (${throwable::class.simpleName}): ${throwable.message} -> ${file.name}",
                )
                file
            } catch (_: Throwable) {
                null
            }
        }
    }

    private fun reserveCrashFile(epochMillis: Long): File {
        val candidate = File(logsDir, "crash-$epochMillis.log")
        if (!candidate.exists()) return candidate
        var seq = 1
        while (true) {
            val next = File(logsDir, "crash-$epochMillis-$seq.log")
            if (!next.exists()) return next
            seq++
        }
    }

    private fun formatReport(epochMillis: Long, threadName: String, throwable: Throwable): String {
        val fmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        val sw = StringWriter()
        PrintWriter(sw).use { pw -> throwable.printStackTrace(pw) }
        val raw = buildString {
            appendLine("JellyPlay Android Crash Report")
            appendLine("Timestamp: ${fmt.format(Date(epochMillis))}")
            appendLine("Thread: $threadName")
            appendLine("Exception: ${throwable::class.java.name}")
            appendLine()
            append(LogRedactor.redact(sw.toString()))
        }
        val bounded = truncateUtf8Safe(raw, maxReportBytes)
        return if (bounded.length < raw.length) "$bounded\n...(truncated)\n" else raw
    }

    private fun pruneOldReports() {
        val reports = logsDir.listFiles { file ->
            file.isFile && parseCrashOrder(file.name) != null
        }?.sortedWith(
            compareByDescending<File> { parseCrashOrder(it.name)!!.first }
                .thenByDescending { parseCrashOrder(it.name)!!.second },
        ) ?: return
        if (reports.size > maxFiles) {
            reports.drop(maxFiles).forEach { runCatching { it.delete() } }
        }
    }

    companion object {
        const val DEFAULT_MAX_FILES: Int = 5
        const val DEFAULT_MAX_REPORT_BYTES: Int = 64 * 1024
        private val CRASH_NAME_REGEX = Regex("^crash-(\\d+)(?:-(\\d+))?\\.log$")

        /** Parses `crash-<epochMillis>[-<seq>].log` for numeric ordering (`-1` > unsuffixed). */
        internal fun parseCrashOrder(fileName: String): Pair<Long, Int>? {
            val match = CRASH_NAME_REGEX.matchEntire(fileName) ?: return null
            val millis = match.groupValues[1].toLongOrNull() ?: return null
            val seq = match.groupValues[2].toIntOrNull() ?: 0
            return millis to seq
        }

        private fun truncateUtf8Safe(text: String, maxBytes: Int): String {
            var bytes = 0
            var i = 0
            while (i < text.length) {
                val cp = text.codePointAt(i)
                val charCount = Character.charCount(cp)
                val cpBytes = when {
                    cp <= 0x7F -> 1
                    cp <= 0x7FF -> 2
                    cp <= 0xFFFF -> 3
                    else -> 4
                }
                if (bytes + cpBytes > maxBytes) {
                    return text.substring(0, i)
                }
                bytes += cpBytes
                i += charCount
            }
            return text
        }
    }
}

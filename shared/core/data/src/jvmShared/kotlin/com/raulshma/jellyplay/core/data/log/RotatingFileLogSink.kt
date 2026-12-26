package com.raulshma.jellyplay.core.data.log

import com.raulshma.jellyplay.core.model.log.AppLogLevel
import com.raulshma.jellyplay.core.model.log.AppLogSink
import com.raulshma.jellyplay.core.model.log.LogRedactor
import java.io.File
import java.io.FileOutputStream
import java.io.PrintWriter
import java.io.StringWriter
import java.nio.charset.StandardCharsets
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.CountDownLatch
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

/**
 * Thread-safe rotating file sink implementing [AppLogSink] for Android and
 * Desktop (`jvmShared`).
 *
 * Formatting and disk writes run on a single daemon background thread so
 * [record] never blocks the main/UI thread. Writes UTC ISO-8601 lines into
 * `<logsDir>/app.log` and rotates to `app.log.1` when the active file would
 * exceed [maxFileBytes] (2 MiB total across both files by default). Every line
 * and stack trace is redacted via [LogRedactor] **before** hitting disk. I/O
 * failures are swallowed silently so logging can never crash the app.
 */
class RotatingFileLogSink(
    private val logsDir: File,
    private val maxFileBytes: Long = DEFAULT_MAX_FILE_BYTES,
    private val maxStackTraceBytes: Int = DEFAULT_MAX_STACK_TRACE_BYTES,
    private val clockMillis: () -> Long = System::currentTimeMillis,
    private val async: Boolean = true,
) : AppLogSink {

    init {
        require(maxFileBytes > 0L) { "maxFileBytes must be > 0, got $maxFileBytes" }
        require(maxStackTraceBytes > 0) { "maxStackTraceBytes must be > 0, got $maxStackTraceBytes" }
    }

    private val lock = Any()
    @Volatile private var generation = 0L
    private val activeFile: File get() = File(logsDir, ACTIVE_FILE_NAME)
    private val archiveFile: File get() = File(logsDir, ARCHIVE_FILE_NAME)

    // Drop new entries during bursts. Never retain an unbounded number of
    // messages/throwables or run disk work on a caller's thread.
    private val writerExecutor = if (async) {
        ThreadPoolExecutor(
            1, 1, 0L, TimeUnit.MILLISECONDS, ArrayBlockingQueue(MAX_PENDING_ENTRIES),
            { runnable ->
                Thread(runnable, "jellyplay-app-log-writer").apply {
                    isDaemon = true
                    priority = Thread.MIN_PRIORITY
                }
            },
            ThreadPoolExecutor.DiscardPolicy(),
        )
    } else {
        null
    }

    private val isoFormat: ThreadLocal<SimpleDateFormat> = ThreadLocal.withInitial {
        SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
    }

    override fun record(level: AppLogLevel, tag: String, message: String, throwable: Throwable?) {
        val entryGeneration = generation
        val timestampMs = clockMillis()
        val task = Runnable {
            val formatted = formatEntry(timestampMs, level, tag, message, throwable)
            val bytes = formatted.toByteArray(StandardCharsets.UTF_8)
            synchronized(lock) {
                try {
                    if (entryGeneration != generation) return@synchronized
                    if (!logsDir.exists() && !logsDir.mkdirs()) return@synchronized
                    rotateIfNeeded(bytes.size.toLong())
                    FileOutputStream(activeFile, true).use { out ->
                        out.write(bytes)
                    }
                } catch (_: Exception) {
                    // Never crash the app from a logging path.
                }
            }
        }
        val executor = writerExecutor
        if (executor != null) {
            try {
                executor.execute(task)
            } catch (_: Exception) {
                // Drop gracefully if executor is unavailable.
            }
        } else {
            task.run()
        }
    }

    override fun flush() {
        val executor = writerExecutor ?: return
        val latch = CountDownLatch(1)
        try {
            // A flush barrier must bypass the record discard policy even at capacity.
            executor.prestartCoreThread()
            val budget = TimeUnit.SECONDS.toNanos(FLUSH_TIMEOUT_SECONDS)
            val start = System.nanoTime()
            if (executor.queue.offer(Runnable { latch.countDown() }, budget, TimeUnit.NANOSECONDS)) {
                latch.await(budget - (System.nanoTime() - start), TimeUnit.NANOSECONDS)
            }
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
        } catch (_: Exception) {
            // Best-effort flush.
        }
    }

    override fun readTail(maxLines: Int): List<String> {
        if (maxLines <= 0) return emptyList()
        flush()
        synchronized(lock) {
            return try {
                val lines = ArrayDeque<String>(minOf(maxLines, 256))
                val sources = listOf(archiveFile, activeFile).filter { it.isFile }
                for (file in sources) {
                    file.bufferedReader(StandardCharsets.UTF_8).useLines { seq ->
                        for (line in seq) {
                            if (lines.size >= maxLines) {
                                lines.removeFirst()
                            }
                            lines.addLast(line)
                        }
                    }
                }
                lines.toList()
            } catch (_: Exception) {
                emptyList()
            }
        }
    }

    override fun exportLines(consumer: (String) -> Unit): Boolean {
        flush()
        synchronized(lock) {
            return try {
                val sources = listOf(archiveFile, activeFile).filter { it.isFile }
                for (file in sources) {
                    file.bufferedReader(StandardCharsets.UTF_8).useLines { seq ->
                        seq.forEach(consumer)
                    }
                }
                true
            } catch (_: Exception) {
                false
            }
        }
    }

    override fun listFiles(): List<String> = logFiles().map { it.absolutePath }

    override fun logDirectoryPath(): String = logsDir.absolutePath

    /** Returns existing rotating log files in chronological order (oldest first). */
    fun logFiles(): List<File> {
        flush()
        return synchronized(lock) {
            listOf(archiveFile, activeFile).filter { it.isFile }
        }
    }

    override fun clear() {
        synchronized(lock) {
            // Invalidate queued and partially formatted pre-clear records.
            generation++
            try {
                archiveFile.delete()
                activeFile.delete()
            } catch (_: Exception) {
                // Best-effort clear.
            }
        }
    }

    private fun rotateIfNeeded(incomingBytes: Long) {
        val current = activeFile
        if (current.exists() && current.length() > 0L && current.length() + incomingBytes > maxFileBytes) {
            val archive = archiveFile
            if (archive.exists()) archive.delete()
            if (!current.renameTo(archive)) {
                // Fallback if rename fails on some filesystems: only truncate
                // active log if copying to the archive succeeded.
                val copied = try {
                    current.copyTo(archive, overwrite = true)
                    true
                } catch (_: Exception) {
                    false
                }
                if (copied) {
                    runCatching { current.writeBytes(ByteArray(0)) }
                }
            }
        }
    }

    private fun formatEntry(
        timestampMs: Long,
        level: AppLogLevel,
        tag: String,
        message: String,
        throwable: Throwable?,
    ): String {
        val timestamp = isoFormat.get()!!.format(Date(timestampMs))
        val safeMessage = LogRedactor.redact(message)
        val sb = StringBuilder(safeMessage.length + tag.length + 48)
        sb.append(timestamp)
            .append(' ')
            .append(level.code)
            .append('/')
            .append(tag)
            .append(": ")
            .append(safeMessage)
            .append('\n')
        if (throwable != null) {
            val sw = StringWriter()
            PrintWriter(sw).use { pw -> throwable.printStackTrace(pw) }
            val redactedTrace = LogRedactor.redact(sw.toString())
            val boundedTrace = truncateUtf8Safe(redactedTrace, maxStackTraceBytes)
            sb.append(boundedTrace)
            if (!boundedTrace.endsWith('\n')) sb.append('\n')
            if (boundedTrace.length < redactedTrace.length) {
                sb.append("...(stack trace truncated)\n")
            }
        }
        return sb.toString()
    }

    companion object {
        const val ACTIVE_FILE_NAME: String = "app.log"
        const val ARCHIVE_FILE_NAME: String = "app.log.1"
        const val DEFAULT_MAX_FILE_BYTES: Long = 1024L * 1024L // 1 MiB per file (2 MiB total)
        const val DEFAULT_MAX_STACK_TRACE_BYTES: Int = 8 * 1024 // 8 KiB per event
        internal const val MAX_PENDING_ENTRIES = 256
        private const val FLUSH_TIMEOUT_SECONDS: Long = 3L

        /** Truncates [text] to at most [maxBytes] UTF-8 bytes without splitting a code point. */
        internal fun truncateUtf8Safe(text: String, maxBytes: Int): String {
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

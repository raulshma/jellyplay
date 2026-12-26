package com.raulshma.jellyplay.core.model.log

import kotlin.concurrent.Volatile

/** Severity level shared by all app log facades, the file sink, and the viewer. */
enum class AppLogLevel(val code: Char, val rank: Int) {
    DEBUG('D', 1),
    INFO('I', 2),
    WARN('W', 3),
    ERROR('E', 4),
}

/**
 * Process-wide sink contract for persistent app logs.
 *
 * Lives in `:shared:core:model` so `:shared:core:network`, `:shared:core:data`,
 * `:shared:core:ui`, `:shared:feature:settings`, and both shells can record to
 * and read from one sink without introducing any new module edge.
 */
interface AppLogSink {
    fun record(level: AppLogLevel, tag: String, message: String, throwable: Throwable? = null)

    /** Blocks until all asynchronously queued records have been flushed to storage. */
    fun flush() {}

    /** Returns up to the most recent [maxLines] lines in chronological order. */
    fun readTail(maxLines: Int): List<String> = emptyList()

    /**
     * Streams all persisted rotating log lines chronologically into [consumer]
     * under the sink's own lock, avoiding rotation races during export.
     * Returns true when the sink handled the read (even if empty).
     */
    fun exportLines(consumer: (String) -> Unit): Boolean = false

    /** Paths to persisted rotating log files in chronological order. */
    fun listFiles(): List<String> = emptyList()

    /** Platform path to the directory holding persistent log files, or null. */
    fun logDirectoryPath(): String? = null

    /** Deletes persisted rotating log files (does not touch crash reports). */
    fun clear() {}
}

/** Default sink used before platform startup wires the rotating file writer. */
object NoOpAppLogSink : AppLogSink {
    override fun record(level: AppLogLevel, tag: String, message: String, throwable: Throwable?) = Unit
}

/**
 * Global registry holding the active [AppLogSink].
 *
 * Default is [NoOpAppLogSink] so unit tests and pre-startup calls incur zero
 * disk I/O. Platform shells install their `RotatingFileLogSink` at startup.
 */
object AppLogRegistry {
    @Volatile
    var sink: AppLogSink = NoOpAppLogSink
        private set

    /**
     * Controls whether `DEBUG` calls from `NetworkLog.d` and `UiLog.logUiDebug`
     * forward to [sink]. Defaults to `false` so non-minified builds and Desktop
     * don't flood the rotating buffer with debug chatter and evict W/E lines.
     */
    @Volatile
    var debugForwardingEnabled: Boolean = false

    fun install(newSink: AppLogSink) {
        sink = newSink
    }

    fun reset() {
        sink = NoOpAppLogSink
        debugForwardingEnabled = false
    }

    fun record(level: AppLogLevel, tag: String, message: String, throwable: Throwable? = null) {
        sink.record(level, tag, message, throwable)
    }

    fun flush() = sink.flush()

    fun readTail(maxLines: Int): List<String> = sink.readTail(maxLines)

    fun exportLines(consumer: (String) -> Unit): Boolean = sink.exportLines(consumer)

    fun listFiles(): List<String> = sink.listFiles()

    fun logDirectoryPath(): String? = sink.logDirectoryPath()

    fun clear() = sink.clear()
}

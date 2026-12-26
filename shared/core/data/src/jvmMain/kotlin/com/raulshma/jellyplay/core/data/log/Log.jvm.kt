package com.raulshma.jellyplay.core.data.log

import com.raulshma.jellyplay.core.model.log.AppLogLevel
import com.raulshma.jellyplay.core.model.log.AppLogRegistry
import java.io.PrintStream

/**
 * Desktop actual of the [Log] facade: `[LEVEL][tag] message` lines on stdout
 * (stderr for `e`), with stack traces for the throwable-taking overloads,
 * plus forwarding to [AppLogRegistry]. `d`/`i` forward to [AppLogRegistry]
 * only when [verboseLoggingEnabled] is true (default false), matching Android.
 * Returns 0 — there is no logcat line count to report.
 */
actual object Log {
    @Volatile
    var verboseLoggingEnabled: Boolean = false

    actual fun d(tag: String, message: String): Int {
        printLine(System.out, "D", tag, message)
        if (verboseLoggingEnabled) AppLogRegistry.record(AppLogLevel.DEBUG, tag, message)
        return 0
    }

    actual fun d(tag: String, message: String, throwable: Throwable?): Int {
        printLine(System.out, "D", tag, message)
        throwable?.printStackTrace(System.out)
        if (verboseLoggingEnabled) AppLogRegistry.record(AppLogLevel.DEBUG, tag, message, throwable)
        return 0
    }

    actual fun i(tag: String, message: String): Int {
        printLine(System.out, "I", tag, message)
        if (verboseLoggingEnabled) AppLogRegistry.record(AppLogLevel.INFO, tag, message)
        return 0
    }

    actual fun w(tag: String, message: String): Int {
        printLine(System.out, "W", tag, message)
        AppLogRegistry.record(AppLogLevel.WARN, tag, message)
        return 0
    }

    actual fun w(tag: String, throwable: Throwable): Int {
        printLine(System.out, "W", tag, throwable.toString())
        throwable.printStackTrace(System.out)
        AppLogRegistry.record(AppLogLevel.WARN, tag, throwable.toString(), throwable)
        return 0
    }

    actual fun w(tag: String, message: String, throwable: Throwable?): Int {
        printLine(System.out, "W", tag, message)
        throwable?.printStackTrace(System.out)
        AppLogRegistry.record(AppLogLevel.WARN, tag, message, throwable)
        return 0
    }

    actual fun e(tag: String, message: String): Int {
        printLine(System.err, "E", tag, message)
        AppLogRegistry.record(AppLogLevel.ERROR, tag, message)
        return 0
    }

    actual fun e(tag: String, message: String, throwable: Throwable?): Int {
        printLine(System.err, "E", tag, message)
        throwable?.printStackTrace(System.err)
        AppLogRegistry.record(AppLogLevel.ERROR, tag, message, throwable)
        return 0
    }

    private fun printLine(stream: PrintStream, level: String, tag: String, message: String) {
        stream.println("[$level][$tag] $message")
    }
}

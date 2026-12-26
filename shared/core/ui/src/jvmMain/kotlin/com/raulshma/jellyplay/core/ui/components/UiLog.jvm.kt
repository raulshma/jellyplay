package com.raulshma.jellyplay.core.ui.components

import com.raulshma.jellyplay.core.model.log.AppLogLevel
import com.raulshma.jellyplay.core.model.log.AppLogRegistry

internal actual fun logUiWarning(tag: String, message: String, error: Throwable?) {
    AppLogRegistry.record(AppLogLevel.WARN, tag, message, error)
    System.err.println("W/$tag: $message${error?.let { ": $it" } ?: ""}")
}

internal actual fun logUiDebug(tag: String, message: String) {
    if (AppLogRegistry.debugForwardingEnabled) {
        AppLogRegistry.record(AppLogLevel.DEBUG, tag, message)
    }
    // Desktop debug chatter goes to stdout so it stays out of stderr warnings.
    println("D/$tag: $message")
}

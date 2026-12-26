package com.raulshma.jellyplay.core.ui.components

import android.util.Log
import com.raulshma.jellyplay.core.model.log.AppLogLevel
import com.raulshma.jellyplay.core.model.log.AppLogRegistry

internal actual fun logUiWarning(tag: String, message: String, error: Throwable?) {
    AppLogRegistry.record(AppLogLevel.WARN, tag, message, error)
    Log.w(tag, message, error)
}

internal actual fun logUiDebug(tag: String, message: String) {
    if (AppLogRegistry.debugForwardingEnabled) {
        AppLogRegistry.record(AppLogLevel.DEBUG, tag, message)
    }
    Log.d(tag, message)
}

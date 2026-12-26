package com.raulshma.jellyplay.core.network

import android.util.Log
import com.raulshma.jellyplay.core.model.log.AppLogLevel
import com.raulshma.jellyplay.core.model.log.AppLogRegistry

actual object NetworkLog {
    actual fun d(tag: String, message: String) {
        if (AppLogRegistry.debugForwardingEnabled) {
            AppLogRegistry.record(AppLogLevel.DEBUG, tag, message)
        }
        Log.d(tag, message)
    }

    actual fun w(tag: String, message: String) {
        AppLogRegistry.record(AppLogLevel.WARN, tag, message)
        Log.w(tag, message)
    }

    actual fun w(tag: String, message: String, error: Throwable?) {
        AppLogRegistry.record(AppLogLevel.WARN, tag, message, error)
        Log.w(tag, message, error)
    }

    actual fun e(tag: String, message: String, error: Throwable?) {
        AppLogRegistry.record(AppLogLevel.ERROR, tag, message, error)
        Log.e(tag, message, error)
    }

    actual fun isDebugEnabled(tag: String): Boolean = Log.isLoggable(tag, Log.DEBUG)
}

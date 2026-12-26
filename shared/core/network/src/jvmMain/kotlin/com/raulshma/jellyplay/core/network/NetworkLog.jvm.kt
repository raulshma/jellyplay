package com.raulshma.jellyplay.core.network

import com.raulshma.jellyplay.core.model.log.AppLogLevel
import com.raulshma.jellyplay.core.model.log.AppLogRegistry
import java.util.concurrent.ConcurrentHashMap
import org.slf4j.Logger
import org.slf4j.LoggerFactory

actual object NetworkLog {
    private val loggers = ConcurrentHashMap<String, Logger>()

    private fun logger(tag: String): Logger = loggers.computeIfAbsent(tag, LoggerFactory::getLogger)

    actual fun d(tag: String, message: String) {
        if (AppLogRegistry.debugForwardingEnabled) {
            AppLogRegistry.record(AppLogLevel.DEBUG, tag, message)
        }
        logger(tag).debug(message)
    }

    actual fun w(tag: String, message: String) {
        AppLogRegistry.record(AppLogLevel.WARN, tag, message)
        logger(tag).warn(message)
    }

    actual fun w(tag: String, message: String, error: Throwable?) {
        AppLogRegistry.record(AppLogLevel.WARN, tag, message, error)
        logger(tag).warn(message, error)
    }

    actual fun e(tag: String, message: String, error: Throwable?) {
        AppLogRegistry.record(AppLogLevel.ERROR, tag, message, error)
        logger(tag).error(message, error)
    }

    actual fun isDebugEnabled(tag: String): Boolean = logger(tag).isDebugEnabled
}

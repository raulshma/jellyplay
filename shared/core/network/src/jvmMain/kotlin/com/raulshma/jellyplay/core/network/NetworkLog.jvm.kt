package com.raulshma.jellyplay.core.network

import java.util.concurrent.ConcurrentHashMap
import org.slf4j.Logger
import org.slf4j.LoggerFactory

actual object NetworkLog {
    private val loggers = ConcurrentHashMap<String, Logger>()

    private fun logger(tag: String): Logger = loggers.computeIfAbsent(tag, LoggerFactory::getLogger)

    actual fun d(tag: String, message: String) {
        logger(tag).debug(message)
    }

    actual fun w(tag: String, message: String) {
        logger(tag).warn(message)
    }

    actual fun w(tag: String, message: String, error: Throwable?) {
        logger(tag).warn(message, error)
    }

    actual fun e(tag: String, message: String, error: Throwable?) {
        logger(tag).error(message, error)
    }

    actual fun isDebugEnabled(tag: String): Boolean = logger(tag).isDebugEnabled
}

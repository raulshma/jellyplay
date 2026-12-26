package com.raulshma.jellyplay

import com.raulshma.jellyplay.core.model.log.AppLogLevel
import com.raulshma.jellyplay.core.model.log.AppLogRegistry
import com.raulshma.jellyplay.core.model.log.AppLogSink
import java.io.File
import java.nio.file.Files
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class AndroidCrashHandlerTest {

    private val tempDirs = mutableListOf<File>()
    private val originalHandler = Thread.getDefaultUncaughtExceptionHandler()

    private fun newLogsDir(): File =
        Files.createTempDirectory("jellyplay-android-crash-test").toFile().also { tempDirs.add(it) }

    @After
    fun tearDown() {
        Thread.setDefaultUncaughtExceptionHandler(originalHandler)
        AppLogRegistry.reset()
        tempDirs.forEach { it.deleteRecursively() }
        tempDirs.clear()
    }

    @Test
    fun writesRedactedReportRecordsMarkerAndRotates() {
        val dir = newLogsDir()
        val recorded = mutableListOf<Pair<AppLogLevel, String>>()
        AppLogRegistry.install(object : AppLogSink {
            override fun record(level: AppLogLevel, tag: String, message: String, throwable: Throwable?) {
                recorded.add(level to message)
            }
        })

        var ts = 1_000L
        val handler = AndroidCrashHandler(dir, maxFiles = 2, clockMillis = { ts++ })
        val f1 = handler.writeCrashReport("main", IllegalStateException("api_key=secret1"))
        val f2 = handler.writeCrashReport("main", IllegalStateException("api_key=secret2"))
        val f3 = handler.writeCrashReport("main", IllegalStateException("api_key=secret3"))

        assertNotNull(f1)
        assertNotNull(f2)
        assertNotNull(f3)
        val remaining = dir.listFiles { it.name.startsWith("crash-") }?.map { it.name }?.sorted()
        assertEquals(listOf("crash-1001.log", "crash-1002.log"), remaining)

        val latestText = f3!!.readText()
        assertFalse(latestText.contains("secret3"))
        assertTrue(latestText.contains("api_key=[redacted]"))
        assertEquals(3, recorded.size)
        assertTrue(recorded.all { it.first == AppLogLevel.ERROR })
    }

    @Test
    fun installIsIdempotentAndChainsPreviousHandler() {
        val dir = newLogsDir()
        var chained: Throwable? = null
        Thread.setDefaultUncaughtExceptionHandler { _, t -> chained = t }

        val handler = AndroidCrashHandler(dir).install()
        val installed = Thread.getDefaultUncaughtExceptionHandler()
        handler.install()
        assertSame(installed, Thread.getDefaultUncaughtExceptionHandler())

        val boom = RuntimeException("boom")
        installed!!.uncaughtException(Thread.currentThread(), boom)

        assertSame(boom, chained)
        assertEquals(1, dir.listFiles { it.name.startsWith("crash-") }?.size)
    }

    @Test
    fun numericCrashOrderingKeepsSameMillisecondSequencedReportsOverOlderOnes() {
        val dir = newLogsDir()
        val handler = AndroidCrashHandler(dir, maxFiles = 2, clockMillis = { 1_000L })

        handler.writeCrashReport("main", IllegalStateException("first"))
        handler.writeCrashReport("main", IllegalStateException("second"))
        handler.writeCrashReport("main", IllegalStateException("third"))

        val remaining = dir.listFiles { it.name.startsWith("crash-") }?.map { it.name }?.sorted()
        assertEquals(listOf("crash-1000-1.log", "crash-1000-2.log"), remaining)
    }

    @Test
    fun truncationDoesNotCorruptMultiByteCharacters() {
        val dir = newLogsDir()
        val handler = AndroidCrashHandler(dir, maxReportBytes = 140)
        val file = handler.writeCrashReport("main", IllegalStateException("日本語😀".repeat(40)))
        assertNotNull(file)
        val text = file!!.readText()
        assertFalse(text.contains('\uFFFD'))
        assertTrue(text.contains("...(truncated)"))
    }
}

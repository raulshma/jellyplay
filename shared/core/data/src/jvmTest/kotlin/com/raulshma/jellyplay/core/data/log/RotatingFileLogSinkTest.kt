package com.raulshma.jellyplay.core.data.log

import com.raulshma.jellyplay.core.model.log.AppLogLevel
import java.io.File
import java.io.PrintWriter
import java.nio.file.Files
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class RotatingFileLogSinkTest {

    private val tempDirs = mutableListOf<File>()

    private fun newLogsDir(): File =
        Files.createTempDirectory("jellyplay-log-sink-test").toFile().also { tempDirs.add(it) }

    @AfterTest
    fun cleanup() {
        tempDirs.forEach { it.deleteRecursively() }
        tempDirs.clear()
    }

    @Test
    fun stalledWriterDropsOverflowAndClearInvalidatesQueuedEntries() {
        val sink = RotatingFileLogSink(newLogsDir())
        val started = CountDownLatch(1)
        val resume = CountDownLatch(1)
        val stalled = object : Throwable() {
            override fun printStackTrace(s: PrintWriter) {
                started.countDown()
                resume.await(5, TimeUnit.SECONDS)
            }
        }
        sink.record(AppLogLevel.ERROR, "Test", "in progress", stalled)
        try {
            assertTrue(started.await(3, TimeUnit.SECONDS))
            repeat(RotatingFileLogSink.MAX_PENDING_ENTRIES) {
                sink.record(AppLogLevel.INFO, "Test", "pending $it")
            }
            sink.clear()
            sink.record(AppLogLevel.INFO, "Test", "overflow")
        } finally {
            resume.countDown()
        }
        assertTrue(sink.readTail(10).isEmpty())
        sink.record(AppLogLevel.INFO, "Test", "recovered")
        assertTrue(sink.readTail(10).single().endsWith("recovered"))
    }

    @Test
    fun recordsFormattedRedactedLinesAndReadsChronologicalTail() {
        val dir = newLogsDir()
        val sink = RotatingFileLogSink(dir, clockMillis = { 1_766_678_400_000L })

        sink.record(AppLogLevel.WARN, "HomeRefresher", "GET https://host.test/Items?api_key=secret123 failed")
        sink.record(AppLogLevel.ERROR, "Auth", "Authorization: Bearer supersecret")

        val tail = sink.readTail(10)
        assertEquals(2, tail.size)
        assertTrue(tail[0].contains(" W/HomeRefresher: "))
        assertTrue(tail[0].contains("api_key=[redacted]"))
        assertFalse(tail[0].contains("secret123"))
        assertTrue(tail[1].contains(" E/Auth: "))
        assertTrue(tail[1].contains("Authorization: [redacted]"))
        assertFalse(tail[1].contains("supersecret"))
    }

    @Test
    fun rotatesWhenActiveFileExceedsCapAndTailSpansBothFiles() {
        val dir = newLogsDir()
        val sink = RotatingFileLogSink(dir, maxFileBytes = 200L)

        repeat(10) { i ->
            sink.record(AppLogLevel.INFO, "Tag", "entry-number-$i-${"x".repeat(40)}")
        }

        val files = sink.logFiles()
        assertEquals(2, files.size, "should keep archive + active after rotation")
        assertEquals(RotatingFileLogSink.ARCHIVE_FILE_NAME, files[0].name)
        assertEquals(RotatingFileLogSink.ACTIVE_FILE_NAME, files[1].name)

        val all = sink.readTail(100)
        assertTrue(all.size >= 3)
        assertTrue(all.last().contains("entry-number-9-"))
        assertTrue(sink.readTail(2).size == 2)
        assertTrue(sink.readTail(2).last().contains("entry-number-9-"))
    }

    @Test
    fun truncatesOversizedStackTracesAndRedactsThrowableMessage() {
        val dir = newLogsDir()
        val sink = RotatingFileLogSink(dir, maxStackTraceBytes = 256)
        val boom = IllegalStateException("token=leaked999 " + "z".repeat(1000))

        sink.record(AppLogLevel.ERROR, "Net", "boom", boom)
        sink.flush()

        val content = File(dir, RotatingFileLogSink.ACTIVE_FILE_NAME).readText()
        assertFalse(content.contains("leaked999"))
        assertTrue(content.contains("(stack trace truncated)"))
    }

    @Test
    fun clearRemovesRotatingFilesOnly() {
        val dir = newLogsDir()
        val crashFile = File(dir, "crash-123.log").apply { writeText("keep me") }
        val sink = RotatingFileLogSink(dir)
        sink.record(AppLogLevel.WARN, "T", "hello")
        assertEquals(1, sink.logFiles().size)

        sink.clear()

        assertTrue(sink.logFiles().isEmpty())
        assertTrue(crashFile.exists(), "clear must not delete crash reports")
    }

    @Test
    fun concurrentWritesNeverThrowOrLoseFormat() {
        val dir = newLogsDir()
        val sink = RotatingFileLogSink(dir, maxFileBytes = 2048L)
        val pool = Executors.newFixedThreadPool(4)
        val latch = CountDownLatch(4)
        repeat(4) { worker ->
            pool.execute {
                try {
                    repeat(50) { i ->
                        sink.record(AppLogLevel.INFO, "W$worker", "msg-$i")
                    }
                } finally {
                    latch.countDown()
                }
            }
        }
        assertTrue(latch.await(10, TimeUnit.SECONDS))
        pool.shutdown()

        val lines = sink.readTail(500)
        assertTrue(lines.isNotEmpty())
        assertTrue(lines.all { it.contains(" I/W") })
    }

    @Test
    fun exportLinesStreamsUnderLockAndUnwritablePathDoesNotThrow() {
        val dir = newLogsDir()
        val sink = RotatingFileLogSink(dir, async = false)
        sink.record(AppLogLevel.INFO, "App", "first")
        sink.record(AppLogLevel.WARN, "App", "second")

        val exported = mutableListOf<String>()
        assertTrue(sink.exportLines { exported.add(it) })
        assertEquals(2, exported.size)
        assertEquals(1, sink.listFiles().size)

        val blockedPath = File(dir, "file-not-dir").apply { writeText("blocker") }
        val brokenSink = RotatingFileLogSink(blockedPath, async = false)
        brokenSink.record(AppLogLevel.ERROR, "App", "should not throw")
        assertTrue(brokenSink.readTail(10).isEmpty())
    }

    @Test
    fun truncateUtf8SafeNeverSplitsMultiByteCodePoints() {
        val text = "abé😀cd"
        val cut = RotatingFileLogSink.truncateUtf8Safe(text, 5)
        assertEquals("abé", cut)
        assertFalse(cut.contains('\uFFFD'))
    }
}

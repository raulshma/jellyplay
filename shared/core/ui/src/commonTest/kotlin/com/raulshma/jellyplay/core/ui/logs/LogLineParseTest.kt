package com.raulshma.jellyplay.core.ui.logs

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Pins the shared log-line parse ([parseLogLineSpans] + [detectLogLineRole] +
 * the token → [LogLineRole] ladder) consumed by both Admin `LogsScreen` and
 * Settings `AppLogsScreen`.
 */
class LogLineParseTest {

    private fun spans(line: String) = parseLogLineSpans(line)

    @Test
    fun `the severity ladder folds every token to its role, bold`() {
        val ladder = mapOf(
            "ERROR" to LogLineRole.ERROR,
            "FATAL" to LogLineRole.ERROR,
            "WARN" to LogLineRole.WARNING,
            "WARNING" to LogLineRole.WARNING,
            "INFO" to LogLineRole.INFO,
            "DEBUG" to LogLineRole.DEBUG,
            "TRACE" to LogLineRole.DEBUG,
        )
        ladder.forEach { (token, role) ->
            val parsed = spans("2026-10-19 12:00:00.001 $token Server started")
            assertEquals(3, parsed.size, "at token $token")
            val tokenSpan = parsed[1]
            assertEquals(token, tokenSpan.text, "at token $token — text kept verbatim")
            assertEquals(role, tokenSpan.role, "at token $token")
            assertTrue(tokenSpan.bold, "at token $token — the severity span is bold")
        }
    }

    @Test
    fun `tokens match case-insensitively and keep their original casing`() {
        val parsed = spans("err Error running task")
        assertEquals("Error", parsed[1].text)
        assertEquals(LogLineRole.ERROR, parsed[1].role)
        assertTrue(parsed[1].bold)
    }

    @Test
    fun `a token inside a word does not split the line`() {
        listOf(
            "INFORMATION extra",
            "warned about the leash",
            "DEBUGGING the parser",
        ).forEach { line ->
            val parsed = spans(line)
            assertEquals(1, parsed.size, "at line '$line'")
            assertEquals(line, parsed[0].text)
            assertEquals(null, parsed[0].role)
            assertEquals(false, parsed[0].bold)
        }
    }

    @Test
    fun `warn yields to warning inside the longer word`() {
        val parsed = spans("WARNING disk almost full")
        assertEquals("WARNING", parsed[1].text)
        assertEquals(LogLineRole.WARNING, parsed[1].role)
    }

    @Test
    fun `the line splits into prefix token suffix verbatim`() {
        val parsed = spans("2026-10-19 INFO Hello world")
        assertEquals(
            listOf(
                LogLineSpan("2026-10-19 ", role = null, bold = false),
                LogLineSpan("INFO", role = LogLineRole.INFO, bold = true),
                LogLineSpan(" Hello world", role = null, bold = false),
            ),
            parsed,
        )
    }

    @Test
    fun `a token at either edge still produces every span`() {
        assertEquals(
            listOf(
                LogLineSpan("", role = null, bold = false),
                LogLineSpan("ERROR", role = LogLineRole.ERROR, bold = true),
                LogLineSpan(" boom", role = null, bold = false),
            ),
            spans("ERROR boom"),
        )
        assertEquals(
            listOf(
                LogLineSpan("boom ", role = null, bold = false),
                LogLineSpan("TRACE", role = LogLineRole.DEBUG, bold = true),
                LogLineSpan("", role = null, bold = false),
            ),
            spans("boom TRACE"),
        )
    }

    @Test
    fun `a line without a token is one plain unbolded span`() {
        val parsed = spans("no severity here at all")
        assertEquals(listOf(LogLineSpan("no severity here at all", role = null, bold = false)), parsed)
    }

    @Test
    fun `an empty line parses to one empty span`() {
        assertEquals(listOf(LogLineSpan("", role = null, bold = false)), spans(""))
    }

    @Test
    fun `detectLogLineRole handles compact app log prefixes and stack frames`() {
        assertEquals(LogLineRole.ERROR, detectLogLineRole("2026-12-25T16:00:00.000Z E/HomeRefresher: boom"))
        assertEquals(LogLineRole.WARNING, detectLogLineRole("2026-12-25T16:00:00.000Z W/HomeSections: retry"))
        assertEquals(LogLineRole.INFO, detectLogLineRole("2026-12-25T16:00:00.000Z I/OkHttp: --> GET https://host"))
        assertEquals(LogLineRole.DEBUG, detectLogLineRole("2026-12-25T16:00:00.000Z D/Sync: ok"))
        assertNull(detectLogLineRole("\tat com.raulshma.jellyplay.Foo.bar(Foo.kt:42)"))
        assertNull(detectLogLineRole("Caused by: java.lang.RuntimeException: error connecting"))
    }

    @Test
    fun `parseAppLogLineSpans prioritizes compact prefix over severity words in message`() {
        val line = "2026-12-25T16:00:00.000Z E/HomeRefresher: Failed to load info"
        val spans = parseAppLogLineSpans(line)
        assertEquals(3, spans.size)
        assertEquals("2026-12-25T16:00:00.000Z ", spans[0].text)
        assertEquals("E/HomeRefresher", spans[1].text)
        assertEquals(LogLineRole.ERROR, spans[1].role)
        assertTrue(spans[1].bold)
        assertEquals(": Failed to load info", spans[2].text)
        assertNull(spans[2].role)
    }
}

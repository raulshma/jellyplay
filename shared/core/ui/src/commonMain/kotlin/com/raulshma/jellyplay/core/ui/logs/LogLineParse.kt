package com.raulshma.jellyplay.core.ui.logs

/**
 * Shared log-file line parse used by both Admin's server `LogsScreen` and
 * Settings' local `AppLogsScreen`.
 *
 * The regex matches a whole-word severity token anywhere in the line (the
 * alternation order makes `WARN` yield to `WARNING` — the `WARN` arm fails
 * its trailing word boundary inside the longer word); the token keeps its
 * original casing in the span text.
 */
val LOG_LEVEL_REGEX: Regex = Regex("\\b(ERROR|FATAL|WARN|WARNING|INFO|DEBUG|TRACE)\\b", RegexOption.IGNORE_CASE)

/**
 * Matches the compact `<ISO> <D|I|W|E>/<Tag>:` prefix emitted by
 * `RotatingFileLogSink` (and Android logcat brief format).
 */
private val COMPACT_LEVEL_PREFIX_REGEX: Regex = Regex(
    "(?:^|\\s)([DIWE])/[A-Za-z0-9_.-]+\\s*(?=[:(])",
)

private val CONTINUATION_PREFIX_REGEX: Regex = Regex(
    "^(?:\\s+at\\s+|\\s+\\.\\.\\.\\s+\\d+\\s+more|Caused by:|Suppressed:|\\s+)",
)

/**
 * The severity roles the parsed token folds onto — the four-tint ladder the
 * log viewers render (ERROR/FATAL share the error tint, DEBUG/TRACE the debug
 * tint, WARN and WARNING the warning tint, INFO its own).
 */
enum class LogLineRole {
    ERROR,
    WARNING,
    INFO,
    DEBUG,
}

/**
 * One contiguous span of a parsed log line: [text] verbatim, [role] the
 * severity the span's token folded onto (null = unhighlighted filler), and
 * [bold] whether the span renders bold (only severity tokens do).
 */
data class LogLineSpan(
    val text: String,
    val role: LogLineRole?,
    val bold: Boolean,
)

/**
 * Parses [line] into its spans: the text before the severity token, the
 * token itself (role-mapped, bold), and the text after it — or the whole
 * line as one plain span when no severity token appears.
 */
fun parseLogLineSpans(line: String): List<LogLineSpan> {
    val match = LOG_LEVEL_REGEX.find(line) ?: return listOf(LogLineSpan(line, role = null, bold = false))
    return listOf(
        LogLineSpan(line.substring(0, match.range.first), role = null, bold = false),
        LogLineSpan(match.value, roleOf(match.value), bold = true),
        LogLineSpan(line.substring(match.range.last + 1), role = null, bold = false),
    )
}

/**
 * Parses a persistent app-log line into spans, prioritizing the compact
 * `D|I|W|E/Tag:` prefix over any severity word that happens to appear inside
 * the message body (so `E/HomeRefresher: info missing` tints `E/HomeRefresher`
 * as ERROR instead of tinting `info` as INFO). Falls back to
 * [parseLogLineSpans] when no compact prefix is present and the line is not a
 * stack-trace continuation.
 */
fun parseAppLogLineSpans(line: String): List<LogLineSpan> {
    val compactMatch = COMPACT_LEVEL_PREFIX_REGEX.find(line)
    if (compactMatch != null) {
        val role = compactRoleOf(compactMatch.groupValues[1])
        val start = compactMatch.groups[1]?.range?.first ?: compactMatch.range.first
        val end = compactMatch.range.last + 1
        return listOf(
            LogLineSpan(line.substring(0, start), role = null, bold = false),
            LogLineSpan(line.substring(start, end), role = role, bold = true),
            LogLineSpan(line.substring(end), role = null, bold = false),
        )
    }
    if (CONTINUATION_PREFIX_REGEX.containsMatchIn(line)) {
        return listOf(LogLineSpan(line, role = null, bold = false))
    }
    return parseLogLineSpans(line)
}

/**
 * Detects the severity role of [line], checking the compact `D/Tag:` prefix
 * first (for persistent app logs), returning `null` for stack-trace
 * continuation lines (including `Caused by:` and indented frames), and falling
 * back to [LOG_LEVEL_REGEX] for plain severity-word lines.
 */
fun detectLogLineRole(line: String): LogLineRole? {
    COMPACT_LEVEL_PREFIX_REGEX.find(line)?.let { match ->
        return compactRoleOf(match.groupValues[1])
    }
    if (CONTINUATION_PREFIX_REGEX.containsMatchIn(line)) {
        return null
    }
    return LOG_LEVEL_REGEX.find(line)?.let { roleOf(it.value) }
}

private fun compactRoleOf(code: String): LogLineRole? = when (code) {
    "E" -> LogLineRole.ERROR
    "W" -> LogLineRole.WARNING
    "I" -> LogLineRole.INFO
    "D" -> LogLineRole.DEBUG
    else -> null
}

/** The token → role fold (case-insensitive — the regex already matched loosely). */
private fun roleOf(token: String): LogLineRole = when (token.uppercase()) {
    "ERROR", "FATAL" -> LogLineRole.ERROR
    "WARN", "WARNING" -> LogLineRole.WARNING
    "INFO" -> LogLineRole.INFO
    "DEBUG", "TRACE" -> LogLineRole.DEBUG
    else -> throw IllegalStateException("Unhandled log token: $token")
}

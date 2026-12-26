package com.raulshma.jellyplay.core.model.log

/**
 * Single shared redaction policy for all log sinks, OkHttp header logging,
 * and user-initiated log exports.
 *
 * Redacts credentials (auth query/key-value parameters, sensitive HTTP headers
 * on standalone or prefixed log lines, Bearer/Basic/Digest tokens, and
 * MediaBrowser `Token="..."` fields) while keeping server hosts and URL paths
 * intact so networking bugs remain diagnosable.
 */
object LogRedactor {

    /**
     * Matches credential-bearing query or standalone key-value parameters such
     * as `?ApiKey=...`, `&api_key=...`, `?token=...`, `x-api-key=...`,
     * `?X-Emby-Token=...`, `?AccessToken=...`. Does not match prefixed
     * identifiers like `mytoken=...`, and stops before closing braces/brackets.
     */
    val TOKEN_PARAM_PATTERN: Regex = Regex(
        "(?i)(^|[\\s?&;,{])(api_key|api-key|apikey|token|x-emby-token|x-api-key|accesstoken|access_token)=(?:\\[redacted\\]|[^&\\s\"'\\])},;]+)",
    )

    /**
     * Matches sensitive HTTP header key/value pairs both at line start AND
     * after a log prefix (e.g. Android `logcat -v time` or `app.log` lines).
     */
    private val SENSITIVE_HEADER_LINE_PATTERN: Regex = Regex(
        "(?i)((?:^|[\\s;,])(?:authorization|x-emby-token|x-api-key|cookie|set-cookie)\\s*:\\s*)(.+)$",
    )

    private val AUTH_SCHEME_TOKEN_PATTERN: Regex = Regex(
        "(?i)\\b(Bearer|Basic|Digest)\\s+[A-Za-z0-9._~+/=-]+",
    )

    private val MEDIABROWSER_TOKEN_PATTERN: Regex = Regex(
        "(?i)(Token\\s*=\\s*\")([^\"]+)(\")",
    )

    // Userinfo ends at the last @ in the authority. Leave path/query @ signs intact.
    private val URL_USERINFO = Regex("""://[^/\s?#]*@""")

    const val REDACTED: String = "[redacted]"

    /**
     * Redacts sensitive credentials from a single log line (or multi-line
     * block, line by line so header anchoring stays accurate).
     */
    fun redact(text: String): String {
        if (text.isEmpty()) return text
        return if (text.contains('\n')) {
            text.lineSequence().joinToString("\n") { redactLine(it) }
        } else {
            redactLine(text)
        }
    }

    /** Redacts credentials from a single line without splitting on newlines. */
    fun redactLine(line: String): String {
        if (line.isEmpty()) return line
        var out = if ('@' in line) URL_USERINFO.replace(line, "://") else line
        if (SENSITIVE_HEADER_LINE_PATTERN.containsMatchIn(out)) {
            out = SENSITIVE_HEADER_LINE_PATTERN.replace(out) { mr ->
                "${mr.groupValues[1]}$REDACTED"
            }
        }
        if (TOKEN_PARAM_PATTERN.containsMatchIn(out)) {
            out = TOKEN_PARAM_PATTERN.replace(out) { mr ->
                val sep = mr.groupValues[1]
                val key = mr.groupValues[2]
                "$sep$key=$REDACTED"
            }
        }
        if (AUTH_SCHEME_TOKEN_PATTERN.containsMatchIn(out)) {
            out = AUTH_SCHEME_TOKEN_PATTERN.replace(out) { mr ->
                "${mr.groupValues[1]} $REDACTED"
            }
        }
        if (MEDIABROWSER_TOKEN_PATTERN.containsMatchIn(out)) {
            out = MEDIABROWSER_TOKEN_PATTERN.replace(out) { mr ->
                "${mr.groupValues[1]}$REDACTED${mr.groupValues[3]}"
            }
        }
        return out
    }

    /** Formats a diagnostics header block safely (never includes tokens). */
    fun formatDiagnosticsHeader(
        appVersion: String,
        buildType: String,
        platform: String,
        serverAddress: String?,
        serverVersion: String? = null,
        verboseNetworkLogging: Boolean? = null,
        timestampIso: String? = null,
    ): String = buildString {
        appendLine("=== JellyPlay Diagnostics ===")
        appendLine("App: JellyPlay $appVersion ($buildType)")
        appendLine("Platform: $platform")
        timestampIso?.let { appendLine("Collected: $it") }
        appendLine("Server: ${serverAddress?.let(::redactLine) ?: "Not connected"}")
        serverVersion?.takeIf { it.isNotBlank() }?.let { appendLine("Server Version: $it") }
        verboseNetworkLogging?.let {
            appendLine("Verbose Network Logging: ${if (it) "On" else "Off"}")
        }
        appendLine("=============================")
    }
}

package com.raulshma.jellyplay.core.model.log

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LogRedactorTest {

    @Test
    fun removesUrlUserInfoOnlyWithinTheAuthority() {
        val input = "GET https://alice:p%40ss@media.example:8096/path/@me?token=secret and http://user@[::1]/"
        val expected = "GET https://media.example:8096/path/@me?token=[redacted] and http://[::1]/"
        assertEquals(expected, LogRedactor.redactLine(input))
        assertEquals(expected, LogRedactor.redact(expected))
        val header = LogRedactor.formatDiagnosticsHeader("1", "Debug", "Android", "https://alice:secret@media.example/jellyfin")
        assertTrue("Server: https://media.example/jellyfin" in header)
    }

    @Test
    fun redactsQueryParamTokensWhileKeepingHostAndPath() {
        val url = "GET https://media.example.com:8096/Items/123?api_key=secret123&Limit=20&AccessToken=abcXYZ"
        val redacted = LogRedactor.redactLine(url)

        assertTrue(redacted.startsWith("GET https://media.example.com:8096/Items/123?"))
        assertTrue(redacted.contains("api_key=[redacted]"))
        assertTrue(redacted.contains("Limit=20"))
        assertTrue(redacted.contains("AccessToken=[redacted]"))
        assertFalse(redacted.contains("secret123"))
        assertFalse(redacted.contains("abcXYZ"))
    }

    @Test
    fun redactsCaseInsensitiveEmbyAndBearerHeaders() {
        val headers = """
            X-Emby-Token: deadbeef1234
            x-api-key: my-arr-key
            Authorization: MediaBrowser Client="JellyPlay", Token="tok999"
            Cookie: session=xyz
            Set-Cookie: sid=abc; HttpOnly
            Accept: application/json
        """.trimIndent()

        val redacted = LogRedactor.redact(headers)

        assertFalse(redacted.contains("deadbeef1234"))
        assertFalse(redacted.contains("my-arr-key"))
        assertFalse(redacted.contains("tok999"))
        assertFalse(redacted.contains("session=xyz"))
        assertFalse(redacted.contains("sid=abc"))
        assertTrue(redacted.contains("X-Emby-Token: [redacted]"))
        assertTrue(redacted.contains("x-api-key: [redacted]"))
        assertTrue(redacted.contains("Authorization: [redacted]"))
        assertTrue(redacted.contains("Cookie: [redacted]"))
        assertTrue(redacted.contains("Set-Cookie: [redacted]"))
        assertTrue(redacted.contains("Accept: application/json"))
    }

    @Test
    fun redactsInlineBearerAndMediaBrowserTokens() {
        val line = "Failed request with Bearer eyJhbGciOiJIUzI1NiJ9.abc.def and MediaBrowser Token=\"t0k3n\""
        val redacted = LogRedactor.redactLine(line)

        assertFalse(redacted.contains("eyJhbGciOiJIUzI1NiJ9"))
        assertFalse(redacted.contains("t0k3n"))
        assertTrue(redacted.contains("Bearer [redacted]"))
        assertTrue(redacted.contains("Token=\"[redacted]\""))
    }

    @Test
    fun redactsStandaloneTokenKeyValueButNotPrefixedIdentifiers() {
        val line = "IllegalStateException: token=leaked999 x-api-key=arrsecret map={token=braced} mytoken=keepme"
        val redacted = LogRedactor.redactLine(line)

        assertFalse(redacted.contains("leaked999"))
        assertFalse(redacted.contains("arrsecret"))
        assertFalse(redacted.contains("braced"))
        assertTrue(redacted.contains("token=[redacted]"))
        assertTrue(redacted.contains("x-api-key=[redacted]"))
        assertTrue(redacted.contains("map={token=[redacted]}"))
        assertTrue(redacted.contains("mytoken=keepme"))
    }

    @Test
    fun redactsPrefixedLogcatHeadersAndBasicAuth() {
        val logcat = "12-25 16:00:00.000 I/OkHttp(1234): X-Emby-Token: deadbeef1234"
        val redactedLogcat = LogRedactor.redactLine(logcat)
        assertFalse(redactedLogcat.contains("deadbeef1234"))
        assertTrue(redactedLogcat.contains("X-Emby-Token: [redacted]"))

        val auth = "2026-12-25T16:00:00.000Z W/Net: Authorization: Basic dXNlcjpwYXNz"
        val redactedAuth = LogRedactor.redactLine(auth)
        assertFalse(redactedAuth.contains("dXNlcjpwYXNz"))
        assertTrue(redactedAuth.contains("Authorization: [redacted]"))
    }

    @Test
    fun leavesSafeTextAndHostsUntouched() {
        val safe = "W/HomeRefresher: Failed to reach https://aiostreams.example.com/jellyfin/UserViews (500)"
        assertEquals(safe, LogRedactor.redactLine(safe))
    }

    @Test
    fun headerFormattingIncludesMetadataAndRedactsServerQueryToken() {
        val header = LogRedactor.formatDiagnosticsHeader(
            appVersion = "0.12.1",
            buildType = "Release",
            platform = "Android 14",
            serverAddress = "https://host.example.com?api_key=leak",
            serverVersion = "10.10.0",
            verboseNetworkLogging = true,
            timestampIso = "2026-12-25T16:00:00Z",
        )

        assertTrue(header.contains("JellyPlay 0.12.1 (Release)"))
        assertTrue(header.contains("Android 14"))
        assertTrue(header.contains("https://host.example.com?api_key=[redacted]"))
        assertFalse(header.contains("leak"))
        assertTrue(header.contains("Server Version: 10.10.0"))
        assertTrue(header.contains("Verbose Network Logging: On"))
    }
}

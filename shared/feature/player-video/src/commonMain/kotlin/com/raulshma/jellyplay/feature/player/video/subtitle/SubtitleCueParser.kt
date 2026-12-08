package com.raulshma.jellyplay.feature.player.video.subtitle

import com.raulshma.jellyplay.feature.player.video.engine.TimedCue
import java.nio.charset.StandardCharsets

/**
 * Pure KMP text-subtitle parser covering WebVTT (`.vtt`, Jellyfin's universal
 * `/Videos/{id}/{sourceId}/Subtitles/{index}/Stream.vtt` extraction format),
 * SubRip (`.srt`), and SubStation Alpha (`.ass` / `.ssa` dialogue lines).
 *
 * Used by [JellyfinSubtitleCueRepository] on every platform (Android Phone,
 * Android TV, Desktop JVM) so the searchable "Sync to Heard Line" sheet works
 * identically across external side-loaded tracks and embedded text tracks
 * extracted by Jellyfin.
 */
internal object SubtitleCueParser {

    private enum class Format {
        VTT,
        SRT,
        ASS,
    }

    private val HTML_OR_VTT_TAG_REGEX = Regex("<[^>]+>")
    private val CURLY_OVERRIDE_REGEX = Regex("\\{[^}]*\\}")
    private val ASS_DRAWING_TAG_REGEX = Regex("""\\p[1-9]\b""")

    /**
     * Parses raw subtitle [bytes] into chronological [TimedCue] entries.
     * [formatHint] may be a MIME type (`text/vtt`), codec (`ass`, `subrip`),
     * or URL/extension (`.srt`, `Stream.vtt?ApiKey=...`).
     */
    fun parse(bytes: ByteArray, formatHint: String? = null): List<TimedCue> {
        if (bytes.isEmpty()) return emptyList()
        val decoded = decodeText(bytes)
        return parseText(decoded, formatHint)
    }

    /** Parses an already-decoded subtitle document into chronological [TimedCue]s. */
    fun parseText(rawText: String, formatHint: String? = null): List<TimedCue> {
        if (rawText.isBlank()) return emptyList()
        val normalized = rawText
            .removePrefix("\uFEFF")
            .replace("\r\n", "\n")
            .replace('\r', '\n')
        val format = detectFormat(normalized, formatHint) ?: return emptyList()
        val rawCues = when (format) {
            Format.VTT -> parseVtt(normalized)
            Format.SRT -> parseSrt(normalized)
            Format.ASS -> parseAss(normalized)
        }
        return rawCues
            .filter { it.startTimeUs >= 0L && it.text.isNotBlank() }
            .sortedWith(compareBy<TimedCue> { it.startTimeUs }.thenBy { it.endTimeUs })
    }

    private fun decodeText(bytes: ByteArray): String {
        return when {
            bytes.size >= 3 &&
                bytes[0] == 0xEF.toByte() &&
                bytes[1] == 0xBB.toByte() &&
                bytes[2] == 0xBF.toByte() ->
                String(bytes, 3, bytes.size - 3, StandardCharsets.UTF_8)
            bytes.size >= 2 &&
                bytes[0] == 0xFF.toByte() &&
                bytes[1] == 0xFE.toByte() ->
                String(bytes, 2, bytes.size - 2, StandardCharsets.UTF_16LE)
            bytes.size >= 2 &&
                bytes[0] == 0xFE.toByte() &&
                bytes[1] == 0xFF.toByte() ->
                String(bytes, 2, bytes.size - 2, StandardCharsets.UTF_16BE)
            else -> String(bytes, StandardCharsets.UTF_8)
        }
    }

    private fun detectFormat(text: String, formatHint: String?): Format? {
        val trimmedStart = text.trimStart()
        // Content sniffing takes priority over ambiguous hints (e.g., Jellyfin
        // serves WebVTT even when a track's original codec metadata says ASS).
        if (trimmedStart.startsWith("WEBVTT", ignoreCase = true)) return Format.VTT
        if (trimmedStart.contains("[Script Info]", ignoreCase = true) ||
            trimmedStart.contains("[Events]", ignoreCase = true) ||
            text.lineSequence().any { it.trimStart().startsWith("Dialogue:", ignoreCase = true) }
        ) {
            return Format.ASS
        }

        val hint = formatHint?.substringBefore('?')?.lowercase().orEmpty()
        return when {
            hint.contains("vtt") || hint.endsWith(".vtt") -> Format.VTT
            hint.contains("ass") || hint.contains("ssa") ||
                hint.endsWith(".ass") || hint.endsWith(".ssa") -> Format.ASS
            hint.contains("srt") || hint.contains("subrip") || hint.endsWith(".srt") -> Format.SRT
            text.contains("-->") -> Format.SRT
            else -> null
        }
    }

    private fun parseVtt(text: String): List<TimedCue> {
        val cues = mutableListOf<TimedCue>()
        val blocks = text.split(Regex("\n{2,}"))
        for (block in blocks) {
            val lines = block.lines().map { it.trimEnd() }.dropWhile { it.isBlank() }
            if (lines.isEmpty()) continue
            val first = lines.first().trim()
            if (first.startsWith("WEBVTT", ignoreCase = true) ||
                first.startsWith("NOTE", ignoreCase = true) ||
                first.startsWith("STYLE", ignoreCase = true) ||
                first.startsWith("REGION", ignoreCase = true)
            ) {
                continue
            }
            val timingLineIndex = lines.indexOfFirst { it.contains("-->") }
            if (timingLineIndex < 0) continue
            val timing = parseArrowTiming(lines[timingLineIndex]) ?: continue
            val payload = lines.drop(timingLineIndex + 1)
                .map { cleanVttOrSrtLine(it) }
                .filter { it.isNotEmpty() }
                .joinToString("\n")
            if (payload.isNotEmpty()) {
                cues.add(
                    TimedCue(
                        startTimeUs = timing.first,
                        endTimeUs = timing.second,
                        text = payload,
                    ),
                )
            }
        }
        return cues
    }

    private fun parseSrt(text: String): List<TimedCue> {
        val cues = mutableListOf<TimedCue>()
        val blocks = text.split(Regex("\n{2,}"))
        for (block in blocks) {
            val lines = block.lines().map { it.trimEnd() }.dropWhile { it.isBlank() }
            if (lines.isEmpty()) continue
            val timingLineIndex = lines.indexOfFirst { it.contains("-->") }
            if (timingLineIndex < 0) continue
            val timing = parseArrowTiming(lines[timingLineIndex]) ?: continue
            val payload = lines.drop(timingLineIndex + 1)
                .map { cleanVttOrSrtLine(it) }
                .filter { it.isNotEmpty() }
                .joinToString("\n")
            if (payload.isNotEmpty()) {
                cues.add(
                    TimedCue(
                        startTimeUs = timing.first,
                        endTimeUs = timing.second,
                        text = payload,
                    ),
                )
            }
        }
        return cues
    }

    private fun parseAss(text: String): List<TimedCue> {
        val cues = mutableListOf<TimedCue>()
        var inEvents = false
        var startIdx = 1
        var endIdx = 2
        var textIdx = 9
        var columnCount = 10

        for (rawLine in text.lineSequence()) {
            val line = rawLine.trim()
            if (line.isEmpty() || line.startsWith(';')) continue
            if (line.startsWith('[') && line.endsWith(']')) {
                inEvents = line.equals("[Events]", ignoreCase = true)
                continue
            }
            if (!inEvents && !line.startsWith("Dialogue:", ignoreCase = true)) continue

            if (line.startsWith("Format:", ignoreCase = true)) {
                val cols = line.substringAfter(':').split(',').map { it.trim().lowercase() }
                val s = cols.indexOf("start")
                val e = cols.indexOf("end")
                val t = cols.indexOf("text")
                if (s >= 0 && e >= 0 && t >= 0) {
                    startIdx = s
                    endIdx = e
                    textIdx = t
                    columnCount = cols.size
                }
                continue
            }

            if (line.startsWith("Dialogue:", ignoreCase = true)) {
                val body = line.substringAfter(':').trimStart()
                val parts = body.split(',', limit = columnCount)
                if (parts.size <= maxOf(startIdx, endIdx, textIdx)) continue
                val startUs = parseTimestampUs(parts[startIdx].trim()) ?: continue
                val endUs = parseTimestampUs(parts[endIdx].trim()) ?: continue
                val rawDialogue = parts[textIdx]
                // Skip ASS vector drawing commands (\p1, \p2, ...): they are
                // geometric coordinate strings, not spoken dialogue.
                if (ASS_DRAWING_TAG_REGEX.containsMatchIn(rawDialogue)) continue
                val cleaned = cleanAssText(rawDialogue)
                if (cleaned.isNotEmpty()) {
                    val safeEndUs = if (endUs > startUs) endUs else startUs + DEFAULT_CUE_DURATION_US
                    cues.add(
                        TimedCue(
                            startTimeUs = startUs,
                            endTimeUs = safeEndUs,
                            text = cleaned,
                        ),
                    )
                }
            }
        }
        return cues
    }

    private fun parseArrowTiming(line: String): Pair<Long, Long>? {
        val arrowIdx = line.indexOf("-->")
        if (arrowIdx < 0) return null
        val startToken = line.substring(0, arrowIdx).trim().substringBefore(' ')
        // End timestamp may be followed by WebVTT cue settings (e.g. `align:start line:90%`).
        val endToken = line.substring(arrowIdx + 3).trim().split(Regex("\\s+"), limit = 2).firstOrNull()
            ?: return null
        val startUs = parseTimestampUs(startToken) ?: return null
        val endUs = parseTimestampUs(endToken) ?: return null
        val safeEndUs = if (endUs > startUs) endUs else startUs + DEFAULT_CUE_DURATION_US
        return startUs to safeEndUs
    }

    /**
     * Parses `HH:MM:SS.mmm`, `HH:MM:SS,mmm`, `MM:SS.mmm`, or ASS `H:MM:SS.cc`
     * into microseconds.
     */
    internal fun parseTimestampUs(token: String): Long? {
        val clean = token.trim()
        if (clean.isEmpty()) return null
        val parts = clean.split(':')
        if (parts.size !in 2..3) return null

        val hours: Long
        val minutes: Long
        val secPart: String
        if (parts.size == 3) {
            hours = parts[0].toLongOrNull() ?: return null
            minutes = parts[1].toLongOrNull() ?: return null
            secPart = parts[2]
        } else {
            hours = 0L
            minutes = parts[0].toLongOrNull() ?: return null
            secPart = parts[1]
        }
        if (hours < 0 || minutes < 0) return null

        val sepIdx = secPart.indexOfFirst { it == '.' || it == ',' }
        val seconds: Long
        val millis: Long
        if (sepIdx < 0) {
            seconds = secPart.toLongOrNull() ?: return null
            millis = 0L
        } else {
            seconds = secPart.substring(0, sepIdx).toLongOrNull() ?: return null
            val fracRaw = secPart.substring(sepIdx + 1).takeWhile { it.isDigit() }
            millis = when (fracRaw.length) {
                0 -> 0L
                1 -> (fracRaw.toLongOrNull() ?: return null) * 100L
                2 -> (fracRaw.toLongOrNull() ?: return null) * 10L // ASS centiseconds
                else -> fracRaw.substring(0, 3).toLongOrNull() ?: return null
            }
        }
        if (seconds < 0 || millis < 0) return null
        val totalMs = ((hours * 3600L) + (minutes * 60L) + seconds) * 1000L + millis
        return totalMs * 1000L
    }

    private fun cleanVttOrSrtLine(line: String): String {
        val stripped = line
            .replace(HTML_OR_VTT_TAG_REGEX, "")
            .replace(CURLY_OVERRIDE_REGEX, "")
        return decodeHtmlEntities(stripped).trim()
    }

    private fun cleanAssText(raw: String): String {
        return raw
            .replace(CURLY_OVERRIDE_REGEX, "")
            .replace("\\N", "\n")
            .replace("\\n", "\n")
            .replace("\\h", " ")
            .lines()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .joinToString("\n")
    }

    private fun decodeHtmlEntities(text: String): String = text
        .replace("&amp;", "&")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace("&#39;", "'")
        .replace("&apos;", "'")
        .replace("&nbsp;", " ")

    private const val DEFAULT_CUE_DURATION_US = 1_000_000L
}

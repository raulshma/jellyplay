package com.raulshma.jellyplay.feature.book.epub

import com.raulshma.jellyplay.core.datastore.reader.ReadingDirection

/**
 * Typed view of the JS↔native event channel (`reader.js` → host). The events
 * are self-authored JSON of a fixed shape (`{"type":…,"value":…}`), so this
 * parser is hand-rolled — this module has no kotlinx-serialization compile
 * dependency of its own. Any input that does not decode into a known event is
 * dropped, never thrown. Raw strings decode to domain types here at the
 * boundary; nothing downstream compares wire tokens.
 */
internal sealed interface EpubEvent {
    /** Relocation percent, 0.0..1.0. */
    data class Percent(val value: Double) : EpubEvent

    /** `loading` | `locations` | `locationsReady` | `ready` | `error` — see [EpubReaderStatus]. */
    data class Status(val status: EpubReaderStatus) : EpubEvent

    /** `ltr` | `rtl` as reported by the book's package metadata. */
    data class Direction(val direction: ReadingDirection) : EpubEvent

    /** Flattened table of contents (JS side already flattened subitems). */
    data class Toc(val items: List<EpubTocItem>) : EpubEvent

    /** Rich relocation: chapter label + remaining chapter pages (see [EpubRelocation]). */
    data class Relocated(val relocation: EpubRelocation) : EpubEvent

    /** Content tap, resolved to a zone from the raw x + viewport width. */
    data class Tap(val zone: EpubTapZone) : EpubEvent

    /** Horizontal content swipe; `toLeft` is the physical swipe direction. */
    data class Swipe(val toLeft: Boolean) : EpubEvent

    /** Text selection inside the content iframe. */
    data class Selected(val cfi: String, val text: String) : EpubEvent

    /** The previously reported selection went away. */
    data object SelectionCleared : EpubEvent

    /** Final event of one `search` call (token-matched). */
    data class SearchResults(val token: Int, val results: List<EpubSearchResult>) : EpubEvent

    /** The chapter's speakable paragraphs (answer to `getSpeechContext`). */
    data class SpeechContext(val paragraphs: List<EpubSpeechParagraph>) : EpubEvent

    /** rAF auto-scroll ended (user input, end of book, or turned off). */
    data object AutoScrollStopped : EpubEvent

    /** A `display(cfi)` failed (goToCfi / flow switch) — native falls back to percent. */
    data class DisplayError(val cfi: String) : EpubEvent

    /** Tap on a non-link book image (full-size data URL for the lightbox). */
    data class ImageTap(val dataUrl: String, val alt: String) : EpubEvent

    /** Tap on a footnote/endnote reference (inline preview sheet + jump href). */
    data class FootnoteTap(val title: String, val text: String, val href: String) : EpubEvent
}

internal data class EpubTocItem(val label: String, val href: String)

internal object EpubEventParser {

    /**
     * Parses a bridge payload into events. Accepts a single event object, an
     * array of them, or a JSON-quoted string wrapping either (what WebView
     * `evaluateJavascript` callbacks receive on desktop). Malformed input →
     * empty list.
     */
    fun parse(raw: String?): List<EpubEvent> {
        if (raw.isNullOrBlank()) return emptyList()
        val value = MiniJson.parse(raw) ?: return emptyList()
        return when (value) {
            is String -> parse(value)
            is List<*> -> value.mapNotNull { event(it) }
            else -> event(value)?.let(::listOf) ?: emptyList()
        }
    }

    private fun event(value: Any?): EpubEvent? {
        val map = value as? Map<*, *> ?: return null
        return when (map["type"]) {
            "percent" -> (map["value"] as? Number)
                ?.let { EpubEvent.Percent(it.toDouble().coerceIn(0.0, 1.0)) }
            "status" -> (map["value"] as? String)
                ?.takeIf { it.isNotBlank() }
                ?.let { EpubEvent.Status(it.toEpubStatus()) }
            "direction" -> (map["value"] as? String)
                ?.takeIf { it.isNotBlank() }
                ?.let { EpubEvent.Direction(it.toReadingDirection()) }
            "toc" -> EpubEvent.Toc(tocItems(map["value"]))
            // Optional fields absent → nulls/"" (locations not ready, or an
            // older reader.js that only posts the plain percent).
            "relocated" -> EpubEvent.Relocated(
                EpubRelocation(
                    percent = (map["percent"] as? Number)?.toDouble()?.coerceIn(0.0, 1.0),
                    chapterLabel = (map["chapterLabel"] as? String).orEmpty(),
                    remainingPages = (map["remainingPages"] as? Number)?.toInt(),
                    remainingLocations = (map["remainingLocations"] as? Number)?.toInt(),
                    cfi = (map["cfi"] as? String)?.takeIf { it.isNotBlank() },
                    href = (map["href"] as? String)?.takeIf { it.isNotBlank() },
                ),
            )
            "tap" -> EpubEvent.Tap(
                tapZoneFor(
                    x = (map["x"] as? Number)?.toDouble(),
                    width = (map["width"] as? Number)?.toDouble(),
                ),
            )
            "swipe" -> (map["dir"] as? String)?.takeIf { it == "left" || it == "right" }
                ?.let { EpubEvent.Swipe(toLeft = it == "left") }
            "selected" -> (map["cfi"] as? String)
                ?.takeIf { it.isNotBlank() }
                ?.let { EpubEvent.Selected(cfi = it, text = (map["text"] as? String).orEmpty()) }
            "selectionCleared" -> EpubEvent.SelectionCleared
            "searchResults" -> {
                val token = (map["token"] as? Number)?.toInt()
                if (token == null) null else EpubEvent.SearchResults(token, searchResults(map["results"]))
            }
            "speechContext" -> EpubEvent.SpeechContext(speechParagraphs(map["paragraphs"]))
            "autoScrollStopped" -> EpubEvent.AutoScrollStopped
            "displayError" -> EpubEvent.DisplayError((map["cfi"] as? String).orEmpty())
            "imageTap" -> (map["dataUrl"] as? String)
                ?.takeIf { it.isNotBlank() }
                ?.let { EpubEvent.ImageTap(dataUrl = it, alt = (map["alt"] as? String).orEmpty()) }
            "footnoteTap" -> {
                val text = (map["text"] as? String)?.takeIf { it.isNotBlank() }
                val href = (map["href"] as? String)?.takeIf { it.isNotBlank() }
                if (text != null && href != null) {
                    EpubEvent.FootnoteTap(
                        title = (map["title"] as? String).orEmpty(),
                        text = text,
                        href = href,
                    )
                } else {
                    null
                }
            }
            else -> null
        }
    }

    private fun tocItems(value: Any?): List<EpubTocItem> =
        (value as? List<*>)?.mapNotNull { item ->
            val map = item as? Map<*, *> ?: return@mapNotNull null
            val href = (map["href"] as? String)?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            EpubTocItem(label = (map["label"] as? String).orEmpty(), href = href)
        } ?: emptyList()

    private fun searchResults(value: Any?): List<EpubSearchResult> =
        (value as? List<*>)?.mapNotNull { item ->
            val map = item as? Map<*, *> ?: return@mapNotNull null
            val cfi = (map["cfi"] as? String)?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            EpubSearchResult(
                cfi = cfi,
                excerpt = (map["excerpt"] as? String).orEmpty(),
                chapter = (map["chapter"] as? String).orEmpty(),
            )
        } ?: emptyList()

    private fun speechParagraphs(value: Any?): List<EpubSpeechParagraph> =
        (value as? List<*>)?.mapNotNull { item ->
            val map = item as? Map<*, *> ?: return@mapNotNull null
            val cfi = (map["cfi"] as? String)?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            EpubSpeechParagraph(cfi = cfi, text = (map["text"] as? String).orEmpty())
        } ?: emptyList()
}

/**
 * Resolves a content tap's zone from the raw gesture coordinates the
 * WebView reports (iframe-relative x against the host page width — the
 * content iframe is a full-bleed stage, so the scales agree). The DECISION
 * lives on the Kotlin side, unit-tested, instead of in reader.js — the
 * native paged reader's tap zones funnel through this same resolver, so the
 * thirds rule exists exactly once. A missing/garbage width degrades to
 * CENTER (chrome toggle — never a page turn), so a broken geometry report
 * can never turn every tap into forward paging; the direction-aware
 * zone→action mapping is `readerNavDecision` in ReaderInput.kt.
 */
internal fun tapZoneFor(x: Double?, width: Double?): EpubTapZone {
    if (x == null || width == null || width <= 0.0 || x < 0.0 || x > width) return EpubTapZone.CENTER
    return when {
        x < width / 3.0 -> EpubTapZone.LEFT
        x > width * 2.0 / 3.0 -> EpubTapZone.RIGHT
        else -> EpubTapZone.CENTER
    }
}

private fun String.toEpubStatus(): EpubReaderStatus = when (this) {
    // `locations` = epub.js started generating locations; the book is still
    // booting, so it folds into LOADING like the initial `loading`.
    "locations" -> EpubReaderStatus.LOADING
    "locationsReady" -> EpubReaderStatus.LOCATIONS_READY
    "ready" -> EpubReaderStatus.READY
    "error" -> EpubReaderStatus.ERROR
    else -> EpubReaderStatus.LOADING
}

private fun String.toReadingDirection(): ReadingDirection =
    if (equals("rtl", ignoreCase = true)) ReadingDirection.RTL else ReadingDirection.LTR

/** Minimal strict JSON reader (objects/arrays/strings/numbers/booleans/null). */
internal object MiniJson {

    fun parse(text: String): Any? = runCatching {
        val parser = Parser(text)
        val value = parser.parseValue()
        parser.expectEnd()
        value
    }.getOrNull()

    private class Parser(private val text: String) {
        private var pos = 0

        fun expectEnd() {
            skipWhitespace()
            if (pos != text.length) fail("trailing content")
        }

        fun parseValue(): Any? {
            skipWhitespace()
            if (pos >= text.length) fail("eof")
            return when (text[pos]) {
                '{' -> parseObject()
                '[' -> parseArray()
                '"' -> parseString()
                't' -> literal("true", true)
                'f' -> literal("false", false)
                'n' -> literal("null", null)
                else -> parseNumber()
            }
        }

        private fun literal(word: String, value: Any?): Any? {
            if (!text.startsWith(word, pos)) fail("literal")
            pos += word.length
            return value
        }

        private fun parseObject(): Map<String, Any?> {
            pos++ // {
            val result = LinkedHashMap<String, Any?>()
            skipWhitespace()
            if (takeIfPresent('}')) return result
            while (true) {
                skipWhitespace()
                if (pos >= text.length || text[pos] != '"') fail("key")
                val key = parseString()
                skipWhitespace()
                if (pos >= text.length || text[pos] != ':') fail("colon")
                pos++
                result[key] = parseValue()
                skipWhitespace()
                when {
                    takeIfPresent(',') -> Unit
                    takeIfPresent('}') -> return result
                    else -> fail("object")
                }
            }
        }

        private fun parseArray(): List<Any?> {
            pos++ // [
            val result = ArrayList<Any?>()
            skipWhitespace()
            if (takeIfPresent(']')) return result
            while (true) {
                result.add(parseValue())
                skipWhitespace()
                when {
                    takeIfPresent(',') -> Unit
                    takeIfPresent(']') -> return result
                    else -> fail("array")
                }
            }
        }

        private fun parseString(): String {
            pos++ // opening quote
            val builder = StringBuilder()
            while (pos < text.length) {
                when (val c = text[pos++]) {
                    '"' -> return builder.toString()
                    '\\' -> builder.append(escape())
                    else -> builder.append(c)
                }
            }
            fail("unterminated string")
        }

        private fun escape(): Char {
            if (pos >= text.length) fail("eof escape")
            return when (val e = text[pos++]) {
                '"' -> '"'
                '\\' -> '\\'
                '/' -> '/'
                'b' -> '\b'
                'f' -> '\u000C'
                'n' -> '\n'
                'r' -> '\r'
                't' -> '\t'
                'u' -> {
                    if (pos + 4 > text.length) fail("unicode escape")
                    val code = text.substring(pos, pos + 4).toIntOrNull(16) ?: fail("unicode escape")
                    pos += 4
                    code.toChar()
                }
                else -> fail("escape")
            }
        }

        private fun parseNumber(): Double {
            val start = pos
            if (pos < text.length && (text[pos] == '-' || text[pos] == '+')) pos++
            while (pos < text.length) {
                val c = text[pos]
                if (c.isDigit() || c == '.' || c == 'e' || c == 'E') {
                    pos++
                } else if ((c == '-' || c == '+') && pos > start && (text[pos - 1] == 'e' || text[pos - 1] == 'E')) {
                    pos++
                } else {
                    break
                }
            }
            return text.substring(start, pos).toDoubleOrNull() ?: fail("number")
        }

        private fun takeIfPresent(c: Char): Boolean {
            if (pos < text.length && text[pos] == c) {
                pos++
                return true
            }
            return false
        }

        private fun skipWhitespace() {
            while (pos < text.length && text[pos].isWhitespace()) pos++
        }

        private fun fail(why: String): Nothing = throw IllegalArgumentException(why)
    }
}

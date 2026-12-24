package com.raulshma.jellyplay.core.data.local

import com.raulshma.jellyplay.core.model.ComicInfo
import org.xml.sax.ErrorHandler
import org.xml.sax.SAXParseException
import java.io.ByteArrayInputStream
import javax.xml.parsers.DocumentBuilderFactory
import javax.xml.parsers.ParserConfigurationException

/**
 * XXE-hardened `ComicInfo.xml` parser (ADR-0027 §3.3 rule 6).
 *
 * Two controls, because only the first holds on every platform:
 *
 * 1. **Prolog gate.** A payload is refused unless its prolog is nothing but
 *    whitespace, closed comments and closed processing instructions followed
 *    by the root start tag — so no DOCTYPE, and with it no entity declaration
 *    (internal or external), ever reaches the platform parser. `ComicInfo.xml`
 *    never legitimately carries one. Encodings that do not scan as ASCII
 *    (UTF-16, a non-UTF-8 byte-order mark) are refused rather than guessed at.
 * 2. **Parser switches, where the platform offers them.** The factory also
 *    turns off XInclude, entity expansion, external general/parameter
 *    entities and external DTD loading. Android's platform factory throws for
 *    XInclude and every one of those SAX/Xerces features — an exception that
 *    used to abort the whole parse and drop ALL ComicInfo metadata on Android
 *    — so each switch is now applied only where supported; the gate above is
 *    what carries the guarantee everywhere.
 *
 * Any failure (malformed XML, refused prolog, non-`ComicInfo` root, oversize
 * payload) returns `null` so one bad archive never aborts a library scan.
 */
object ComicInfoParser {

    private const val MAX_XML_BYTES = 4 * 1024 * 1024

    fun parse(bytes: ByteArray): ComicInfo? = parse(bytes, DocumentBuilderFactory::newInstance)

    fun parse(xml: String): ComicInfo? = parse(xml.toByteArray(Charsets.UTF_8))

    /** [newFactory] is injectable so the JVM lane can stand in for Android's platform factory. */
    internal fun parse(bytes: ByteArray, newFactory: () -> DocumentBuilderFactory): ComicInfo? {
        if (bytes.isEmpty() || bytes.size > MAX_XML_BYTES || refusesProlog(bytes)) return null
        return parseInternal(bytes, newFactory())
    }

    /**
     * XML admits a DOCTYPE only before the root element, so a prolog made of
     * nothing but whitespace, closed comments and closed processing
     * instructions, ending in a start tag, declares none. Anything else is
     * refused: a `<!DOCTYPE`, an unterminated comment or PI, a NUL or other
     * non-ASCII byte (UTF-16 and friends do not scan as text here), no root.
     */
    private fun refusesProlog(bytes: ByteArray): Boolean {
        var i = if (bytes.hasUtf8Bom()) 3 else 0
        while (true) {
            while (i < bytes.size && bytes[i].isXmlWhitespace()) i++
            if (!bytes.has("<", i)) return true
            when {
                bytes.has("<!--", i) -> {
                    val end = bytes.indexOfAscii("-->", i + 4)
                    if (end < 0) return true
                    i = end + 3
                }
                bytes.has("<?", i) -> {
                    val end = bytes.indexOfAscii("?>", i + 2)
                    if (end < 0) return true
                    i = end + 2
                }
                // A start tag opens the root (no DOCTYPE can follow it); a `<!`,
                // `</`, a NUL, ... do not.
                else -> return !bytes.hasNameStartCharAt(i + 1)
            }
        }
    }

    /**
     * One defence-in-depth switch. Its rejection means the platform parser
     * doesn't offer the knob (Android offers none of them), not that the
     * payload is unsafe — the prolog gate already settled that.
     */
    private inline fun harden(apply: () -> Unit) {
        try {
            apply()
        } catch (_: UnsupportedOperationException) {
            // XInclude on Android.
        } catch (_: ParserConfigurationException) {
            // SAX/Xerces features on Android.
        } catch (_: IllegalArgumentException) {
            // JAXP attributes on Android.
        }
    }

    private fun parseInternal(bytes: ByteArray, factory: DocumentBuilderFactory): ComicInfo? = runCatching {
        factory.apply {
            isNamespaceAware = true
            isExpandEntityReferences = false
            harden { isXIncludeAware = false }
            harden { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
            harden { setFeature("http://xml.org/sax/features/external-general-entities", false) }
            harden { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
            harden { setFeature("http://xml.org/sax/features/nonvalidating/load-external-dtd", false) }
            // Literal property names: Android's stub javax.xml.XMLConstants omits these fields.
            harden { setAttribute("http://javax.xml.XMLConstants/property/accessExternalDTD", "") }
            harden { setAttribute("http://javax.xml.XMLConstants/property/accessExternalSchema", "") }
        }
        val builder = factory.newDocumentBuilder()
        builder.setErrorHandler(
            object : ErrorHandler {
                override fun warning(exception: SAXParseException) = Unit

                override fun error(exception: SAXParseException): Nothing = throw exception

                override fun fatalError(exception: SAXParseException): Nothing = throw exception
            },
        )
        val document = ByteArrayInputStream(bytes).use { input -> builder.parse(input) }
        val root = document.documentElement ?: return@runCatching null
        val rootName = (root.localName ?: root.nodeName).substringAfter(':')
        if (!rootName.equals("ComicInfo", ignoreCase = true)) return@runCatching null

        val fields = LinkedHashMap<String, String>()
        val nodes = root.childNodes
        for (i in 0 until nodes.length) {
            val node = nodes.item(i) ?: continue
            if (node.nodeType != org.w3c.dom.Node.ELEMENT_NODE) continue
            val tag = (node.localName ?: node.nodeName).substringAfter(':')
            val text = node.textContent?.trim().orEmpty()
            if (text.isNotEmpty()) fields.putIfAbsent(tag, text)
        }

        fun text(name: String): String? =
            fields[name] ?: fields.entries.firstOrNull { it.key.equals(name, ignoreCase = true) }?.value

        fun int(name: String): Int? = text(name)?.toIntOrNull()

        ComicInfo(
            title = text("Title"),
            series = text("Series"),
            summary = text("Summary"),
            writer = text("Writer"),
            penciller = text("Penciller"),
            inker = text("Inker"),
            colorist = text("Colorist"),
            genre = text("Genre"),
            tags = text("Tags"),
            volume = text("Volume"),
            number = text("Number"),
            count = int("Count"),
            manga = text("Manga"),
            web = text("Web"),
            year = int("Year"),
            month = int("Month"),
            day = int("Day"),
            languageIso = text("LanguageISO"),
            notes = text("Notes"),
        )
    }.getOrNull()

    private fun ByteArray.has(text: String, at: Int): Boolean {
        if (at < 0 || at + text.length > size) return false
        for (k in text.indices) if (this[at + k] != text[k].code.toByte()) return false
        return true
    }

    private fun ByteArray.indexOfAscii(text: String, from: Int): Int {
        for (at in from.coerceAtLeast(0)..(size - text.length)) if (has(text, at)) return at
        return -1
    }

    private fun ByteArray.hasUtf8Bom(): Boolean =
        size >= 3 && this[0] == 0xEF.toByte() && this[1] == 0xBB.toByte() && this[2] == 0xBF.toByte()

    private fun ByteArray.hasNameStartCharAt(index: Int): Boolean {
        val c = getOrNull(index)?.toInt()?.and(0xFF)?.toChar() ?: return false
        return c in 'a'..'z' || c in 'A'..'Z' || c == '_' || c == ':'
    }

    private fun Byte.isXmlWhitespace(): Boolean =
        this == 0x20.toByte() || this == 0x09.toByte() || this == 0x0A.toByte() || this == 0x0D.toByte()
}

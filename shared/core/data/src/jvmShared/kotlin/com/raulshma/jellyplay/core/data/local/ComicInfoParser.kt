package com.raulshma.jellyplay.core.data.local

import com.raulshma.jellyplay.core.model.ComicInfo
import org.xml.sax.ErrorHandler
import org.xml.sax.SAXParseException
import java.io.ByteArrayInputStream
import javax.xml.parsers.DocumentBuilderFactory

/**
 * XXE-hardened `ComicInfo.xml` parser (ADR-0027 §3.3 rule 6).
 *
 * Disables DOCTYPE declarations, external general/parameter entities and
 * external DTD loading, XInclude and entity expansion. Any parser failure
 * (malformed XML, rejected DOCTYPE, non-`ComicInfo` root, oversize payload)
 * returns `null` so one bad archive never aborts a library scan.
 */
object ComicInfoParser {

    private const val MAX_XML_BYTES = 4 * 1024 * 1024

    fun parse(bytes: ByteArray): ComicInfo? {
        if (bytes.isEmpty() || bytes.size > MAX_XML_BYTES) return null
        return parseInternal(bytes)
    }

    fun parse(xml: String): ComicInfo? {
        if (xml.isEmpty() || xml.length > MAX_XML_BYTES) return null
        return parseInternal(xml.toByteArray(Charsets.UTF_8))
    }

    private fun parseInternal(bytes: ByteArray): ComicInfo? = runCatching {
        val factory = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = true
            isXIncludeAware = false
            isExpandEntityReferences = false
            setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
            setFeature("http://xml.org/sax/features/external-general-entities", false)
            setFeature("http://xml.org/sax/features/external-parameter-entities", false)
            setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false)
            // Literal property names: Android's stub javax.xml.XMLConstants omits these fields.
            // Optional belt-and-braces atop disallow-doctype-decl (which must succeed — fail closed).
            runCatching { setAttribute("http://javax.xml.XMLConstants/property/accessExternalDTD", "") }
            runCatching { setAttribute("http://javax.xml.XMLConstants/property/accessExternalSchema", "") }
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
}

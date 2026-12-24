package com.raulshma.jellyplay.feature.book

import com.raulshma.jellyplay.core.testfixtures.AndroidPlatformDocumentBuilderFactory
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class EpubTocParserTest {

    @Test
    fun `epub 3 nav document opening with an xhtml doctype yields a depth-first toc`() {
        val entries = EpubTocParser().parse(
            writeEpub(
                "META-INF/container.xml" to CONTAINER,
                "OEBPS/content.opf" to EPUB3_OPF,
                "OEBPS/nav.xhtml" to NAV,
            ),
        )

        assertEquals(
            listOf("Chapter One" to "OEBPS/ch1.xhtml", "Section" to "OEBPS/ch1.xhtml#s1", "Chapter Two" to "OEBPS/ch2.xhtml"),
            entries.map { it.label to it.href },
        )
        assertEquals(listOf(0, 1, 0), entries.map { it.level })
    }

    @Test
    fun `epub 2 ncx opening with the public dtd yields a toc`() {
        val entries = EpubTocParser().parse(
            writeEpub(
                "META-INF/container.xml" to CONTAINER,
                "OEBPS/content.opf" to EPUB2_OPF,
                "OEBPS/toc.ncx" to NCX,
            ),
        )

        assertEquals(listOf("Chapter One" to "OEBPS/ch1.xhtml"), entries.map { it.label to it.href })
    }

    @Test
    fun `parses under a factory that rejects every hardening switch like Android's platform parser`() {
        val factory = AndroidPlatformDocumentBuilderFactory()

        val entries = EpubTocParser { factory }.parse(
            writeEpub(
                "META-INF/container.xml" to CONTAINER,
                "OEBPS/content.opf" to EPUB3_OPF,
                "OEBPS/nav.xhtml" to NAV,
            ),
        )

        assertEquals(listOf("Chapter One", "Section", "Chapter Two"), entries.map { it.label })
        assertTrue(factory.rejected.isNotEmpty())
    }

    @Test
    fun `a doctype with an internal subset is refused without consulting the parser`() {
        var factoriesCreated = 0
        val parser = EpubTocParser {
            factoriesCreated++
            DocumentBuilderFactory.newInstance()
        }

        // The container is the first document read: nothing may be parsed after it.
        val entityContainer = "<!DOCTYPE container [ <!ENTITY xxe SYSTEM \"file:///etc/passwd\"> ]>" + CONTAINER
        assertTrue(parser.parse(writeEpub("META-INF/container.xml" to entityContainer)).isEmpty())
        assertEquals(0, factoriesCreated)

        // Further in, the refused document costs the TOC; the entity never expands.
        val entityNav = "<!DOCTYPE html [ <!ENTITY xxe \"EXPANDED\"> ]>" + NAV
        val entries = parser.parse(
            writeEpub(
                "META-INF/container.xml" to CONTAINER,
                "OEBPS/content.opf" to EPUB3_OPF,
                "OEBPS/nav.xhtml" to entityNav,
            ),
        )
        assertTrue(entries.isEmpty())
    }

    @Test
    fun `an external dtd is never fetched and never lends entities`() {
        // A DTD the parser could resolve if it honored the DOCTYPE: the label would read
        // "Chapter CANARY". It must stay unreferenced — the entity is undeclared, the TOC empty.
        val dtd = File.createTempFile("jp-epub-toc", ".dtd").apply {
            writeText("<!ENTITY canary \"CANARY\">")
            deleteOnExit()
        }
        val externalNav = "<!DOCTYPE html SYSTEM \"${dtd.toURI()}\">" +
            NAV.replace(">Chapter One<", ">Chapter &canary;<")

        val entries = EpubTocParser().parse(
            writeEpub(
                "META-INF/container.xml" to CONTAINER,
                "OEBPS/content.opf" to EPUB3_OPF,
                "OEBPS/nav.xhtml" to externalNav,
            ),
        )

        assertTrue(entries.none { it.label.contains("CANARY") })
    }

    private fun writeEpub(vararg entries: Pair<String, String>): File =
        File.createTempFile("jp-epub-toc", ".epub").apply {
            deleteOnExit()
            ZipOutputStream(outputStream().buffered()).use { zip ->
                for ((name, text) in entries) {
                    zip.putNextEntry(ZipEntry(name))
                    zip.write(text.toByteArray())
                    zip.closeEntry()
                }
            }
        }

    companion object {
        private const val CONTAINER = """<?xml version="1.0"?>
            <container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
              <rootfiles>
                <rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/>
              </rootfiles>
            </container>
        """

        private const val EPUB3_OPF = """<?xml version="1.0"?>
            <package xmlns="http://www.idpf.org/2007/opf" version="3.0">
              <manifest>
                <item id="nav" href="nav.xhtml" media-type="application/xhtml+xml" properties="nav"/>
                <item id="c1" href="ch1.xhtml" media-type="application/xhtml+xml"/>
              </manifest>
              <spine toc="nav"><itemref idref="c1"/></spine>
            </package>
        """

        private const val EPUB2_OPF = """<?xml version="1.0"?>
            <package xmlns="http://www.idpf.org/2007/opf" version="2.0">
              <manifest>
                <item id="ncx" href="toc.ncx" media-type="application/x-dtbncx+xml"/>
                <item id="c1" href="ch1.xhtml" media-type="application/xhtml+xml"/>
              </manifest>
              <spine toc="ncx"><itemref idref="c1"/></spine>
            </package>
        """

        private const val NAV = """<?xml version="1.0" encoding="utf-8"?>
            <!DOCTYPE html>
            <html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops">
              <body>
                <nav epub:type="toc">
                  <ol>
                    <li><a href="ch1.xhtml">Chapter One</a>
                      <ol><li><a href="ch1.xhtml#s1">Section</a></li></ol>
                    </li>
                    <li><a href="ch2.xhtml">Chapter Two</a></li>
                  </ol>
                </nav>
              </body>
            </html>
        """

        private const val NCX = """<?xml version="1.0" encoding="UTF-8"?>
            <!DOCTYPE ncx PUBLIC "-//NISO//DTD ncx 2005-1//EN" "http://www.daisy.org/z3986/2005/ncx-2005-1.dtd">
            <ncx xmlns="http://www.daisy.org/z3986/2005/ncx/" version="2005-1">
              <navMap>
                <navPoint id="n1" playOrder="1">
                  <navLabel><text>Chapter One</text></navLabel>
                  <content src="ch1.xhtml"/>
                </navPoint>
              </navMap>
            </ncx>
        """
    }
}

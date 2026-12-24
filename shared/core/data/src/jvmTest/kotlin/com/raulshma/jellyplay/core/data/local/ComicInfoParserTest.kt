package com.raulshma.jellyplay.core.data.local

import com.raulshma.jellyplay.core.testfixtures.AndroidPlatformDocumentBuilderFactory
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ComicInfoParserTest {

    @Test
    fun `parses all nineteen fields with trimming and typed ints`() {
        val xml = """
            <?xml version="1.0" encoding="utf-8"?>
            <ComicInfo xmlns:xsd="http://www.w3.org/2001/XMLSchema" xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance">
              <Title>  The Chapter Title  </Title>
              <Series>Solo Leveling</Series>
              <Summary> A hunter story </Summary>
              <Writer> Chugong </Writer>
              <Penciller> Dubu </Penciller>
              <Inker> Dubsu </Inker>
              <Colorist> Redice </Colorist>
              <Genre> Action, Fantasy </Genre>
              <Tags> manhwa, dungeon </Tags>
              <Volume> 3 </Volume>
              <Number> 27.5 </Number>
              <Count> 179 </Count>
              <Manga> Yes </Manga>
              <Web> Yes </Web>
              <Year> 2018 </Year>
              <Month> 3 </Month>
              <Day> 4 </Day>
              <LanguageISO> ko </LanguageISO>
              <Notes> Notes field </Notes>
            </ComicInfo>
        """.trimIndent()

        val ci = assertNotNull(ComicInfoParser.parse(xml))
        assertEquals("The Chapter Title", ci.title)
        assertEquals("Solo Leveling", ci.series)
        assertEquals("A hunter story", ci.summary)
        assertEquals("Chugong", ci.writer)
        assertEquals("Dubu", ci.penciller)
        assertEquals("Dubsu", ci.inker)
        assertEquals("Redice", ci.colorist)
        assertEquals("Action, Fantasy", ci.genre)
        assertEquals("manhwa, dungeon", ci.tags)
        assertEquals("3", ci.volume)
        assertEquals("27.5", ci.number)
        assertEquals(179, ci.count)
        assertEquals("Yes", ci.manga)
        assertEquals("Yes", ci.web)
        assertEquals(2018, ci.year)
        assertEquals(3, ci.month)
        assertEquals(4, ci.day)
        assertEquals("ko", ci.languageIso)
        assertEquals("Notes field", ci.notes)
        assertTrue(ci.isWebYes)
        assertEquals("Chugong, Dubu, Dubsu, Redice", ci.authorsText())
    }

    @Test
    fun `missing and non-numeric optional fields degrade to null without failing`() {
        val xml = """
            <ComicInfo>
              <Series>Only Series</Series>
              <Count>not-a-number</Count>
              <Year></Year>
              <Web>No</Web>
              <Writer></Writer>
            </ComicInfo>
        """.trimIndent()
        val ci = assertNotNull(ComicInfoParser.parse(xml.toByteArray()))
        assertEquals("Only Series", ci.series)
        assertNull(ci.count)
        assertNull(ci.year)
        assertNull(ci.writer)
        assertNull(ci.penciller)
        assertEquals("No", ci.web)
        assertTrue(!ci.isWebYes)
        assertNull(ci.authorsText())
    }

    @Test
    fun `malformed xml non ComicInfo root empty and oversize return null`() {
        assertNull(ComicInfoParser.parse("<ComicInfo><Series>Broken"))
        assertNull(ComicInfoParser.parse("<NotComicInfo><Series>X</Series></NotComicInfo>"))
        assertNull(ComicInfoParser.parse(ByteArray(0)))
        assertNull(ComicInfoParser.parse("   ".toByteArray()))
        assertNull(ComicInfoParser.parse(ByteArray(4 * 1024 * 1024 + 1)))
    }

    @Test
    fun `external entity XXE payload never expands secret file content`() {
        val secretFile = File.createTempFile("jp-xxe-secret", ".txt").apply {
            writeText("TOP_SECRET_CANARY_VALUE_12345")
            deleteOnExit()
        }
        try {
            val uri = secretFile.toURI().toString()
            val payloads = listOf(
                """
                    <?xml version="1.0"?>
                    <!DOCTYPE ComicInfo [ <!ENTITY xxe SYSTEM "$uri"> ]>
                    <ComicInfo><Series>&xxe;</Series></ComicInfo>
                """.trimIndent(),
                """
                    <?xml version="1.0"?>
                    <!DOCTYPE ComicInfo [ <!ENTITY % remote SYSTEM "$uri"> %remote; ]>
                    <ComicInfo><Series>safe</Series></ComicInfo>
                """.trimIndent(),
            )
            for (xml in payloads) {
                val parsed = ComicInfoParser.parse(xml)
                assertTrue(parsed == null || parsed.series?.contains("TOP_SECRET_CANARY") != true)
            }
        } finally {
            secretFile.delete()
        }
    }

    @Test
    fun `parses under a factory that rejects every hardening switch like Android's platform parser`() {
        val xml = """
            <ComicInfo>
              <Series>Berserk</Series>
              <Manga>YesAndRightToLeft</Manga>
              <Volume>1</Volume>
            </ComicInfo>
        """.trimIndent()
        val factory = AndroidPlatformDocumentBuilderFactory()

        val ci = assertNotNull(ComicInfoParser.parse(xml.toByteArray()) { factory })

        assertEquals("Berserk", ci.series)
        assertEquals("YesAndRightToLeft", ci.manga)
        assertEquals("1", ci.volume)
        // Every switch is still attempted: one rejection must not skip the rest.
        assertEquals(
            listOf(
                "XInclude",
                "http://apache.org/xml/features/disallow-doctype-decl",
                "http://xml.org/sax/features/external-general-entities",
                "http://xml.org/sax/features/external-parameter-entities",
                "http://xml.org/sax/features/nonvalidating/load-external-dtd",
                "http://javax.xml.XMLConstants/property/accessExternalDTD",
                "http://javax.xml.XMLConstants/property/accessExternalSchema",
            ),
            factory.rejected,
        )
    }

    @Test
    fun `doctype in the prolog is refused before any parser is consulted`() {
        var factoriesCreated = 0
        val newFactory: () -> DocumentBuilderFactory = {
            factoriesCreated++
            DocumentBuilderFactory.newInstance()
        }
        val refused = listOf(
            // Internal subset: entity declarations.
            "<!DOCTYPE ComicInfo [ <!ENTITY xxe SYSTEM \"file:///etc/passwd\"> ]>" +
                "<ComicInfo><Series>&xxe;</Series></ComicInfo>",
            // External subset only — never fetched either.
            "<!DOCTYPE ComicInfo SYSTEM \"http://example.invalid/ComicInfo.dtd\">" +
                "<ComicInfo><Series>x</Series></ComicInfo>",
            // Past a byte-order mark, a declaration, a comment and a PI.
            "\uFEFF<?xml version=\"1.0\" encoding=\"utf-8\"?><!-- exported -->" +
                "<?xml-stylesheet type=\"text/xsl\" href=\"c.xsl\"?>" +
                "<!DOCTYPE ComicInfo><ComicInfo><Series>x</Series></ComicInfo>",
            // An unterminated prolog.
            "<!-- unterminated <ComicInfo><Series>x</Series></ComicInfo>",
            // No root at all.
            "   ",
        )
        for (xml in refused) {
            assertNull(ComicInfoParser.parse(xml.toByteArray(), newFactory), xml.take(48))
        }
        // Encodings that do not scan as ASCII are refused, not guessed at.
        val utf16 = "<?xml version=\"1.0\" encoding=\"UTF-16\"?><ComicInfo><Series>x</Series></ComicInfo>"
        assertNull(ComicInfoParser.parse(utf16.toByteArray(Charsets.UTF_16)))
        assertEquals(0, factoriesCreated)
    }

    @Test
    fun `byte order mark comments and processing instructions before the root still parse`() {
        val xml = "\uFEFF<?xml version=\"1.0\" encoding=\"utf-8\"?><!-- exported -->" +
            "<?xml-stylesheet type=\"text/xsl\" href=\"c.xsl\"?>" +
            "<ComicInfo><Series>Kept</Series></ComicInfo>"

        assertEquals("Kept", ComicInfoParser.parse(xml.toByteArray())?.series)
    }
}

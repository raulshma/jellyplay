package com.raulshma.jellyplay.feature.book

import java.io.File
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Source-scan pins for `reader.js` footnote detection and tap handling (the
 * source-scan convention of [EpubProtocolMirrorTest] — there is no JS engine
 * in the unit-test runtime):
 * - footnote id matching uses a tight anchored fragment regex, never the old
 *   loose whole-href substring pattern (`notes.xhtml`, `chapter-notes.xhtml`
 *   and external `-note` URLs must fall through to ordinary link navigation);
 * - `handleFootnoteTap` only consumes taps after validating the link is an
 *   inline-previewable footnote, and falls back to link navigation for
 *   unresolved cross-chapter notes rather than swallowing them.
 */
class EpubFootnoteScriptTest {

    private val readerJs = File("src/commonMain/composeResources/files/epubjs/reader.js").readText()

    private fun footnoteBlock(): String {
        val start = readerJs.indexOf("    function isFootnoteFragmentId(value) {")
        assertTrue(start >= 0, "reader.js must define isFootnoteFragmentId")
        val end = readerJs.indexOf("    function findTappableImage(target) {", start)
        assertTrue(end > start, "footnote block must sit before findTappableImage")
        return readerJs.substring(start, end)
    }

    @Test
    fun `footnote fragment id regex is tight and rejects document or external names`() {
        val block = footnoteBlock()
        assertFalse("notePattern" in block, "loose notePattern must not be used for footnote detection")

        val idFnStart = block.indexOf("function isFootnoteFragmentId")
        val regexStart = block.indexOf("return /", idFnStart) + "return /".length
        val regexEnd = block.indexOf("/i.test", regexStart)
        assertTrue(regexStart > "return /".length && regexEnd > regexStart, "id regex literal must be findable")
        val pattern = Regex(block.substring(regexStart, regexEnd), RegexOption.IGNORE_CASE)

        listOf("fn1", "fn_12", "fn-3", "note4", "note_5", "footnote6", "footnote-7", "endnote8", "endnote_9", "FN_1")
            .forEach { id -> assertTrue(pattern.matches(id), "$id must match tight footnote fragment pattern") }

        listOf("notes.xhtml", "chapter-notes.xhtml", "notes2.xhtml", "my-note", "note", "footnote", "notes2", "fn1a", "")
            .forEach { id -> assertFalse(pattern.matches(id), "$id must NOT match tight footnote fragment pattern") }

        val findLink = block.substring(
            block.indexOf("function findFootnoteLink"),
            block.indexOf("function findElementById"),
        )
        assertTrue("isInternalFragmentLink(href)" in findLink)
        assertTrue("noteref" in findLink && "doc-noteref" in findLink)
    }

    @Test
    fun `handleFootnoteTap never swallows links it cannot preview`() {
        val block = footnoteBlock()
        val handle = block.substring(block.indexOf("    function handleFootnoteTap(ev) {"))
        assertFalse("if (pathPart.indexOf('://') >= 0) return true;" in handle, "external URL must not return consumed")

        val bailOutIdx = handle.indexOf("if (!fragment || pathPart.indexOf('://') >= 0) return false;")
        assertTrue(bailOutIdx >= 0, "fragment-less and external links must bail out unconsumed")
        val firstConsumeIdx = handle.indexOf("consumeSpecialTap(ev)")
        assertTrue(firstConsumeIdx > bailOutIdx, "must not consume before external/fragment-less validation")

        val targetSectionBailOut = handle.indexOf("if (!targetSection) return false;")
        assertTrue(targetSectionBailOut > bailOutIdx && targetSectionBailOut < firstConsumeIdx)

        val syncTextBailOut = handle.indexOf("if (!syncText) return false;")
        assertTrue(syncTextBailOut >= 0, "same-section notes without text must return unconsumed")
        val syncConsumeAfterBailOut = handle.indexOf("consumeSpecialTap(ev)", syncTextBailOut)
        assertTrue(syncConsumeAfterBailOut > syncTextBailOut, "same-section consume must happen after text validation")

        assertTrue("navigateToTarget()" in handle, "unresolvable cross-chapter notes must fall back to navigation")
        assertTrue(".catch(function () {" in handle, "cross-chapter load failures must be caught and navigated")
    }

    @Test
    fun `bare svg roots are tappable lightbox images serialized to a data url`() {
        val findBlock = readerJs.substring(
            readerJs.indexOf("    function findTappableImage(target) {"),
            readerJs.indexOf("    function postImageTapDataUrl"),
        )
        assertTrue("tag === 'svg'" in findBlock, "findTappableImage must match bare <svg> roots, not only <img>/<image>")

        val sourceBlock = readerJs.substring(
            readerJs.indexOf("    function imageSourceOf(node, tag) {"),
            readerJs.indexOf("    function handleImageTap(ev) {"),
        )
        assertTrue("tag === 'svg'" in sourceBlock, "imageSourceOf must special-case svg roots (they have no src)")
        assertTrue("XMLSerializer" in sourceBlock, "svg roots must serialize via XMLSerializer")
        assertTrue("data:image/svg+xml" in sourceBlock, "serialized svg must become an svg data url for the lightbox")

        val handle = readerJs.substring(readerJs.indexOf("    function handleImageTap(ev) {"))
        assertTrue("querySelector('title')" in handle, "svg lightbox alt must fall back to the <title> child text")
    }
}

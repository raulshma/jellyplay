package com.raulshma.jellyplay.feature.book

import android.content.Context
import android.net.Uri
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.cos.COSDictionary
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineNode
import java.util.IdentityHashMap
import okio.Path

/**
 * Android PDF outline parser over pdfbox-android (catalog `pdfboxAndroid`,
 * Apache-2.0). The API mirrors desktop PDFBox's outline surface verbatim
 * (one `com.tom_roush.pdfbox` package under the hood) — only the document
 * load and the one-time resource init differ:
 *
 * - [PDFBoxResourceLoader.init] must run once before any pdfbox call on
 *   Android (it points the library at the app's assets/resources). Done
 *   lazily under [resourceLoaderReady] from the Koin-injected
 *   [applicationContext] (androidBookPlayerModule precedent), so nothing
 *   touches the context until the first PDF TOC is actually requested.
 *
 * - `PDDocument.load(File)` is the 2.0.x loading entry (desktop uses the
 *   3.x `Loader.loadPDF`).
 *
 * Failure contract identical to desktop: corrupt/locked/outline-less files
 * fold to an empty list, unresolvable destinations to null page indices.
 */
actual class PdfOutlineParser(private val applicationContext: Context) {

    private val resourceLoaderReady: Unit by lazy {
        PDFBoxResourceLoader.init(applicationContext)
    }

    actual fun parse(path: Path): List<PdfOutlineNode> = runCatching {
        resourceLoaderReady
        val contentUri = pdfContentUriOrNull(path.toString())
        if (contentUri != null) {
            val uri = Uri.parse(contentUri)
            val stream = applicationContext.contentResolver.openInputStream(uri) ?: return emptyList()
            stream.use { input ->
                PDDocument.load(input).use { document -> document.extractOutline() }
            }
        } else {
            PDDocument.load(path.toFile()).use { document -> document.extractOutline() }
        }
    }.getOrDefault(emptyList())

    private fun PDDocument.extractOutline(): List<PdfOutlineNode> {
        val outline = documentCatalog.documentOutline ?: return emptyList()
        val pageIndices = buildPageIndexMap(this)
        return outline.walk(this, pageIndices)
    }

    private fun buildPageIndexMap(document: PDDocument): Map<COSDictionary, Int> {
        val pages = document.pages
        val indices = IdentityHashMap<COSDictionary, Int>(pages.count)
        pages.forEachIndexed { idx, page ->
            indices[page.cosObject] = idx
        }
        return indices
    }

    private fun PDOutlineNode.walk(
        document: PDDocument,
        pageIndices: Map<COSDictionary, Int>,
    ): List<PdfOutlineNode> =
        children().asSequence().mapNotNull { item ->
            // Per-item tolerance: a broken subtree must not sink its siblings.
            runCatching {
                PdfOutlineNode(
                    title = item.title?.trim().orEmpty(),
                    pageIndex = runCatching { item.findDestinationPage(document)?.cosObject?.let(pageIndices::get) }
                        .getOrNull(),
                    children = if (item.hasChildren()) item.walk(document, pageIndices) else emptyList(),
                )
            }.getOrNull()
        }.toList()
}

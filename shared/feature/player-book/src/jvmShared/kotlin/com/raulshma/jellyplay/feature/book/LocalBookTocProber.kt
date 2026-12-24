package com.raulshma.jellyplay.feature.book

import com.raulshma.jellyplay.core.data.book.BookTocProbe
import com.raulshma.jellyplay.core.data.book.BookTocProber
import com.raulshma.jellyplay.core.model.BookFormat
import java.io.File
import java.util.zip.ZipFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okio.Path.Companion.toPath

/**
 * The player-book implementation of the detail screen's TOC probe — parses
 * the book file the way the reader would, without opening the reader:
 *
 * - **PDF**: the platform [PdfOutlineParser] (PDFBox outline walk), entries
 *   flattened depth-first with the node tree's nesting preserved.
 * - **EPUB**: [EpubTocParser] over the container (NCX/nav). No page count —
 *   reflowable books are percent-positioned (BookProgressPolicy).
 * - **CBZ**: image-entry count only (comic archives have no TOC story) —
 *   this is what lets the detail screen say "Page N of M" before the book
 *   was ever opened.
 * - **CBR / CB7 / CBT / DIRECTORY**: null — RAR lives in junrar's streaming
 *   open, CB7 is solid and must never be re-decompressed speculatively on
 *   detail open, and CBT/raw folders already get page counts from the scanner
 *   (or cache on first read); their counts arrive via `book_toc_cache`.
 *
 * Everything runs on [Dispatchers.IO] and folds every failure to null — a
 * probe is a speculative enrichment, never an error surface.
 */
class LocalBookTocProber(
    private val pdfOutlineParser: PdfOutlineParser,
) : BookTocProber {

    private val epubTocParser = EpubTocParser()

    override suspend fun probe(filePath: String?, format: BookFormat): BookTocProbe? {
        if (filePath.isNullOrBlank()) return null
        val file = File(filePath)
        if (!file.isFile) return null
        return withContext(Dispatchers.IO) {
            when (format) {
                BookFormat.PDF -> {
                    BookTocProbe(
                        format = format,
                        pageCount = 0,
                        entries = parseOutlineNodes(filePath).flatMap { it.flattenToTocEntries() },
                    )
                }

                BookFormat.EPUB -> {
                    val entries = epubTocParser.parse(file)
                    if (entries.isEmpty()) null else BookTocProbe(format = format, pageCount = 0, entries = entries)
                }

                BookFormat.CBZ -> probeComicPageCount(file, BookFormat.CBZ)
                // Page count comes from scanner / book_toc_cache on first open —
                // never re-decompress a solid CB7 speculatively on detail open.
                BookFormat.CBR, BookFormat.CB7, BookFormat.CBT, BookFormat.DIRECTORY -> null
            }
        }
    }

    /**
     * Speculative outline parse — non-suspend on purpose (the guard keeps
     * bare runCatching out of suspend bodies): a parse failure degrades to no
     * outline, the probe's never-an-error-surface contract.
     */
    private fun parseOutlineNodes(filePath: String) =
        runCatching { pdfOutlineParser.parse(filePath.toPath()) }.getOrDefault(emptyList())

    private fun probeComicPageCount(file: File, format: BookFormat): BookTocProbe? = runCatching {
        ZipFile(file).use { zip ->
            val pageCount = zip.entries().asSequence()
                .filter { !it.isDirectory }
                .count { entry ->
                    val name = entry.name.substringAfterLast('/')
                    val ext = name.substringAfterLast('.', "").lowercase()
                    ext in ComicArchiveDocument.IMAGE_EXTENSIONS
                }
            if (pageCount > 0) BookTocProbe(format = format, pageCount = pageCount, entries = emptyList()) else null
        }
    }.getOrNull()
}

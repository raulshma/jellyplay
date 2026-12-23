package com.raulshma.jellyplay.feature.book

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.raulshma.jellyplay.core.model.BookFormat
import com.raulshma.jellyplay.core.model.LocalChapter
import okio.Path

/**
 * Android book opener: CBZ/CBR/CB7/CBT → comic page source (CB7/CBT via
 * [extractionCache]), PDF → the platform PdfRenderer back-end, and local
 * raw folders via [openLocal]. Every open failure (corrupt archive, password
 * PDF, missing file) collapses to `null` — the opener's cannot-open contract —
 * so no exception ever escapes into composition.
 *
 * [rarEntryReaderFactory] rides the distribution seam: bound (junrar) on the
 * store line, null on fdroid — where RAR comics are unsupported by
 * construction because junrar's UnRAR license is non-free there. See
 * [RarEntryReaderFactory].
 */
class AndroidBookDocumentOpener(
    private val rarEntryReaderFactory: RarEntryReaderFactory?,
    private val safArchiveOpener: AndroidSafArchiveOpener? = null,
    private val extractionCache: ArchiveExtractionCache? = null,
) : BookDocumentOpener {

    override suspend fun open(path: Path, format: BookFormat): BookDocument? =
        withContext(Dispatchers.IO) {
            when (format) {
                BookFormat.CBZ, BookFormat.CBR ->
                    ComicArchiveDocument.open(path, rarEntryReaderFactory = rarEntryReaderFactory)
                BookFormat.CB7, BookFormat.CBT -> extractionCache?.let { cache ->
                    ComicArchiveDocument.openFileZeroCopy(
                        file = path.toFile(),
                        imageExtensions = ComicArchiveDocument.IMAGE_EXTENSIONS,
                        rarEntryReaderFactory = rarEntryReaderFactory,
                        extractionCache = cache,
                    )
                }
                BookFormat.PDF -> AndroidPdfDocument.open(path.toFile())
                // Reflowable never reaches the page-based opener; the epub
                // reader resolves it upstream — null keeps `when` total.
                // DIRECTORY is a local-only raw folder opened via openLocal.
                BookFormat.EPUB, BookFormat.DIRECTORY -> null
            }
        }

    override suspend fun openLocal(chapter: LocalChapter): BookDocument? =
        safArchiveOpener?.openLocal(chapter)

    override suspend fun resolveLocalReflowable(chapter: LocalChapter): Path? =
        safArchiveOpener?.resolveReflowableFile(chapter)
}

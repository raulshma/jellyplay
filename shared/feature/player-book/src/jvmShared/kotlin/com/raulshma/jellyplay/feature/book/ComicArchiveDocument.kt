package com.raulshma.jellyplay.feature.book

import androidx.compose.ui.graphics.ImageBitmap
import com.raulshma.jellyplay.core.model.LocalChapterNameParser
import java.io.ByteArrayInputStream
import java.io.File
import java.io.InputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import com.raulshma.jellyplay.core.ui.image.decodeImageBytes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okio.Path
import okio.Path.Companion.toPath

/**
 * Comic-archive (CBZ/CBR) pager. Entries keep only image extensions
 * (jpg/jpeg/png/gif/bmp/webp — DJVU-style sidecars and metadata files are
 * dropped) and order them with a digit-aware natural sort, so `page2.jpg`
 * lands before `page10.jpg` the way a reader expects.
 *
 * [Companion.open] sniffs the container: the zip path is tried first and RAR
 * only when it fails or holds no images — some .cbr files are actually zip,
 * so content beats the file extension. Pages decode through the platform
 * [decodeImageBytes] actual (Android BitmapFactory / desktop ImageIO), capped
 * on the longest edge so a high-res scan can't turn each cached page into a
 * ~100 MB bitmap, and pass through a [PageCache] so a swipe never re-extracts
 * the neighboring page. Render sizing is ignored — archives carry no vector
 * layer (pageSize stays null: the entry images are unknowable before
 * extraction, and the cache key collapses to the page).
 */
class ComicArchiveDocument private constructor(
    private val source: PageSource,
) : BookDocument {

    override val pageCount: Int get() = source.pageCount

    private val cache = PageCache<ImageBitmap>()

    /** Entry names in page order — exposed (internal) for the natural-sort fixture test. */
    internal val pageEntryNames: List<String> get() = source.pageEntryNames

    /** Underlying entry byte source for region/subsampling decoders (owned by this document). */
    internal val pageSource: PageSource get() = source

    /** Archives ignore render width — one cache slot per page under a constant width. */
    private fun comicCacheKey(pageIndex: Int): PageCacheKey = PageCacheKey(pageIndex, COMIC_CACHE_RENDER_WIDTH)

    override suspend fun renderPage(pageIndex: Int, widthPx: Int): ImageBitmap? {
        if (pageIndex !in 0 until source.pageCount) return null
        cache[comicCacheKey(pageIndex)]?.let { return it }
        val bytes = withContext(Dispatchers.IO) { source.readBytes(pageIndex) } ?: return null
        // Decode off the caller: the pager's LaunchedEffects run on the UI
        // dispatcher, and a full comic page (BitmapFactory/ImageIO) is a
        // multi-hundred-ms main-thread freeze if decoded in place.
        return withContext(Dispatchers.Default) { decodeImageBytes(bytes, COMIC_MAX_DECODE_EDGE) }
            ?.also { cache.put(comicCacheKey(pageIndex), it) }
    }

    override fun onPageChanged(page: Int) = cache.onPageChanged(page)

    override fun close() {
        cache.clear()
        source.close()
    }

    companion object {
        val IMAGE_EXTENSIONS = setOf("jpg", "jpeg", "png", "gif", "bmp", "webp")

        /** Width component of the comic cache keys — sizing is ignored, so it is constant. */
        private const val COMIC_CACHE_RENDER_WIDTH = 0

        /**
         * Longest-edge decode cap: the window cache holds 5 pages, and at
         * native size a single 4000x6000 scan is a ~96 MB bitmap — the cap
         * keeps every page comfortably above fit-width display resolution
         * while bounding the cache at a fraction of that.
         */
        private const val COMIC_MAX_DECODE_EDGE = 4000

        /** Digit-aware natural order — delegates to [LocalChapterNameParser.naturalCompare]. */
        internal fun naturalCompare(a: String, b: String): Int =
            LocalChapterNameParser.naturalCompare(a, b)

        /** Image-extension filter shared by the zip and rar pipelines. */
        internal fun isImageEntry(name: String, imageExtensions: Set<String>): Boolean =
            name.substringAfterLast('.', "").lowercase() in imageExtensions

        /** Filter + natural-sort a list of entry names — the rar pipeline's pure, fake-testable core. */
        internal fun pageNames(entryNames: List<String>, imageExtensions: Set<String>): List<String> =
            entryNames
                .filter { isImageEntry(it, imageExtensions) }
                .sortedWith { a, b -> naturalCompare(a, b) }

        /**
         * Opens [path] as a comic archive; null when neither container yields
         * images. Zip is tried first and RAR only on failure or an image-less
         * zip — sniffing beats extension trust. [rarEntryReaderFactory]
         * supplies the platform RAR back-end; null (unbound — fdroid) means
         * RAR is unsupported on this distribution and only zip opens.
         */
        fun open(
            path: Path,
            imageExtensions: Set<String> = IMAGE_EXTENSIONS,
            rarEntryReaderFactory: RarEntryReaderFactory? = null,
        ): ComicArchiveDocument? {
            openZip(path, imageExtensions)?.let { return it }
            return openRar(path, imageExtensions, rarEntryReaderFactory)
        }

        private fun openZip(path: Path, imageExtensions: Set<String>): ComicArchiveDocument? = runCatching {
            val zip = ZipFile(path.toFile())
            val imageEntries = zip.entries().asSequence()
                .filter { !it.isDirectory }
                .filter { isImageEntry(it.name, imageExtensions) }
                .sortedWith { a, b -> naturalCompare(a.name, b.name) }
                .toList()
            if (imageEntries.isEmpty()) {
                runCatching { zip.close() }
                null
            } else {
                ComicArchiveDocument(ZipPageSource(zip, imageEntries))
            }
        }.getOrNull()

        /**
         * RAR (CBR) back-end: the bound factory's reader extracts one page at
         * a time into memory — never the whole archive upfront. A null factory
         * (fdroid binds none — see [RarEntryReaderFactory]) or an archive the
         * back-end cannot open yields null, the same cannot-open contract as
         * the zip path.
         */
        private fun openRar(
            path: Path,
            imageExtensions: Set<String>,
            rarEntryReaderFactory: RarEntryReaderFactory?,
        ): ComicArchiveDocument? {
            val reader = rarEntryReaderFactory?.open(path.toFile()) ?: return null
            val names = pageNames(reader.entryNames, imageExtensions)
            if (names.isEmpty()) {
                runCatching { reader.close() }
                return null
            }
            return ComicArchiveDocument(RarPageSource(names, reader))
        }

        /** Wraps an already-opened [PageSource] (CBZ channel / folder / extraction sources). */
        internal fun openSource(source: PageSource): ComicArchiveDocument? {
            if (source.pageCount <= 0) {
                runCatching { source.close() }
                return null
            }
            return ComicArchiveDocument(source)
        }

        /**
         * Zero-copy local comic open: raw directory → CBZ channel (`FileChannel`
         * + Commons Compress `ZipFile`) → CB7 (7z magic or `.cb7`/`.7z` extension,
         * when [extractionCache] is supplied) → CBT (`.cbt`/`.tar` extension,
         * when [extractionCache] is supplied) → `java.util.zip` / RAR sniffer.
         * Corrupt or unsupported inputs collapse to `null` (never throw).
         */
        fun openFileZeroCopy(
            file: File,
            imageExtensions: Set<String> = IMAGE_EXTENSIONS,
            rarEntryReaderFactory: RarEntryReaderFactory? = null,
            extractionCache: ArchiveExtractionCache? = null,
        ): ComicArchiveDocument? = runCatching {
            if (file.isDirectory) {
                return RawDirFilePageSource.open(file, imageExtensions)?.let(::openSource)
            }
            if (!file.isFile) return null
            CbzChannelPageSource.open(file, imageExtensions)?.let { source ->
                return openSource(source)
            }
            if (extractionCache != null) {
                val lowerName = file.name.lowercase()
                if (lowerName.endsWith(".cb7") || lowerName.endsWith(".7z") || fileHasSevenZMagic(file)) {
                    Cb7ExtractionPageSource.open(file, extractionCache, imageExtensions)?.let { source ->
                        return openSource(source)
                    }
                }
                if (lowerName.endsWith(".cbt") || lowerName.endsWith(".tar")) {
                    CbtExtractionPageSource.open(file, extractionCache, imageExtensions)?.let { source ->
                        return openSource(source)
                    }
                }
            }
            open(file.absolutePath.toPath(), imageExtensions, rarEntryReaderFactory)
        }.getOrNull()

        private fun fileHasSevenZMagic(file: File): Boolean = runCatching {
            val header = ByteArray(6)
            var read = 0
            java.io.FileInputStream(file).use { input ->
                while (read < header.size) {
                    val n = input.read(header, read, header.size - read)
                    if (n < 0) break
                    read += n
                }
            }
            Cb7ExtractionPageSource.hasSevenZMagic(header, read)
        }.getOrDefault(false)
    }
}

/** Root-level `ComicInfo.xml` entry-name match (case-insensitive, tolerates leading `./` and `\` separators). */
internal fun isRootComicInfoName(name: String): Boolean {
    val normalized = name.replace('\\', '/').removePrefix("./")
    return normalized.equals("ComicInfo.xml", ignoreCase = true)
}

/**
 * Reads up to [maxBytes] bytes from this stream (`read < 0` is EOF — a legal
 * 0-byte read keeps looping). Returns `null` when EOF arrives with 0 bytes.
 */
internal fun InputStream.readUpToBytes(maxBytes: Int): ByteArray? {
    if (maxBytes <= 0) return null
    val buffer = ByteArray(maxBytes)
    var total = 0
    while (total < maxBytes) {
        val read = read(buffer, total, maxBytes - total)
        if (read < 0) break
        total += read
    }
    return if (total == 0) null else if (total == maxBytes) buffer else buffer.copyOf(total)
}

/** File-scoped per-page byte source; members block — call from Dispatchers.IO. */
internal interface PageSource : AutoCloseable {
    val pageCount: Int
    val pageEntryNames: List<String>

    /** Null when the entry can't be read (corrupt archive / decode-time failure surfaced earlier). */
    fun readBytes(pageIndex: Int): ByteArray?

    /** Stream over the page's entry bytes for header-only probes; caller closes it. */
    fun openEntryStream(pageIndex: Int): InputStream?

    /**
     * Reads at most [maxBytes] leading bytes of [pageIndex] so header-only
     * dimension probes avoid decompressing multi-MB images into RAM.
     */
    fun readHeaderBytes(pageIndex: Int, maxBytes: Int = DEFAULT_HEADER_PROBE_BYTES): ByteArray? {
        if (maxBytes <= 0) return null
        return openEntryStream(pageIndex)?.use { stream -> stream.readUpToBytes(maxBytes) }
    }

    /** Bytes of root `ComicInfo.xml` when present, else null. */
    fun readComicInfoXml(): ByteArray?

    override fun close()

    companion object {
        const val DEFAULT_HEADER_PROBE_BYTES: Int = 64 * 1024
    }
}

private class ZipPageSource(
    private val zip: ZipFile,
    private val entries: List<ZipEntry>,
) : PageSource {
    override val pageCount: Int get() = entries.size
    override val pageEntryNames: List<String> get() = entries.map { it.name }
    override fun readBytes(pageIndex: Int): ByteArray? = runCatching {
        zip.getInputStream(entries[pageIndex]).use { stream -> stream.readBytes() }
    }.getOrNull()

    override fun openEntryStream(pageIndex: Int): InputStream? {
        if (pageIndex !in entries.indices) return null
        return runCatching { zip.getInputStream(entries[pageIndex]) }.getOrNull()
    }

    override fun readComicInfoXml(): ByteArray? = runCatching {
        val entry = zip.entries().asSequence().firstOrNull { !it.isDirectory && isRootComicInfoName(it.name) }
            ?: return@runCatching null
        zip.getInputStream(entry).use { stream -> stream.readBytes() }
    }.getOrNull()

    override fun close() {
        runCatching { zip.close() }
    }
}

/**
 * Seam over the platform RAR back-end so the filter/sort/dispatch logic stays
 * unit-testable without a real .rar fixture. Public so hosts can implement it
 * beside their binding: the store line ships the junrar adapter
 * (app/src/store, JunrarRarEntryReader) and the desktop host its own twin —
 * no binding at all (fdroid) means RAR comics are unsupported there, because
 * junrar ships under the UnRAR license — free to use for decompression only;
 * it must never be used to (re)create RAR archives — which is non-free for
 * F-Droid.
 */
public interface RarEntryReader : AutoCloseable {
    /** All non-directory entry header names, archive order. */
    val entryNames: List<String>

    /** Extracts one entry into memory; null on any failure. Implementations must be single-flight. */
    fun readEntry(headerName: String): ByteArray?

    override fun close() = Unit
}

/**
 * Supplies the platform RAR back-end for [ComicArchiveDocument.open]. A fun
 * interface so each host binds its own reader via a lambda/companion — a null
 * or unbound factory means RAR is unsupported on the current distribution
 * (the fdroid line binds nothing: junrar's UnRAR license — free to use for
 * decompression only; it must never be used to (re)create RAR archives — is
 * non-free there; that license note travels with every binding).
 */
public fun interface RarEntryReaderFactory {
    /** Opens [file] as a RAR archive; null when it can't be opened (corrupt / not RAR). */
    fun open(file: File): RarEntryReader?
}

internal class RarPageSource(
    private val names: List<String>,
    private val reader: RarEntryReader,
) : PageSource {
    override val pageCount: Int get() = names.size
    override val pageEntryNames: List<String> get() = names
    override fun readBytes(pageIndex: Int): ByteArray? =
        if (pageIndex in names.indices) reader.readEntry(names[pageIndex]) else null

    override fun openEntryStream(pageIndex: Int): InputStream? =
        readBytes(pageIndex)?.let(::ByteArrayInputStream)

    override fun readComicInfoXml(): ByteArray? = runCatching {
        val entryName = reader.entryNames.firstOrNull(::isRootComicInfoName) ?: return@runCatching null
        reader.readEntry(entryName)
    }.getOrNull()

    override fun close() {
        reader.close()
    }
}

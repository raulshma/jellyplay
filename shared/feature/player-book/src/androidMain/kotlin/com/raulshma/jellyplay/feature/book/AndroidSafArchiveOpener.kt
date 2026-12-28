package com.raulshma.jellyplay.feature.book

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import com.raulshma.jellyplay.core.concurrency.runCatchingRethrowingCancellation
import com.raulshma.jellyplay.core.data.local.ArchiveMetadata
import com.raulshma.jellyplay.core.data.local.LocalArchiveMetadataReader
import com.raulshma.jellyplay.core.data.local.LocalTreeEnumerator
import com.raulshma.jellyplay.core.model.LocalChapter
import com.raulshma.jellyplay.core.model.LocalEntryFormat
import java.io.Closeable
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.nio.channels.SeekableByteChannel
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.nio.file.StandardOpenOption
import java.security.MessageDigest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import okio.Path
import okio.Path.Companion.toPath

/**
 * Android local-library archive & document opener over SAF `content://` URIs
 * (plus `file://` / plain paths for local files and tests).
 *
 * CBZ opens zero-copy: `ContentResolver.openFileDescriptor(uri, "r")` →
 * `ParcelFileDescriptor.AutoCloseInputStream` → `FileChannel` →
 * [CbzChannelPageSource] (Commons Compress `ZipFile` over `SeekableByteChannel`).
 * Only when the fd is non-seekable (e.g. a cloud pipe provider returning a
 * pipe whose `channel.size()` throws) does it stream once into the LRU-bounded
 * `<cacheDir>/local-saf-fallback` cache and open from `FileChannel` there.
 *
 * CB7 (7z over seekable channel or fallback copy) and CBT (sequential tar stream)
 * extract once into `extractionCache` (`<cacheDir>/local-archive-extract`); warm
 * opens and warm `inspect` calls never re-read or re-decompress the archive.
 * RAW_DIR streams pages zero-copy over `treeEnumerator` + `openInputStream`.
 *
 * Also implements [LocalArchiveMetadataReader] so `LocalLibraryScanner` reads
 * `ComicInfo.xml`, page count and page-0 cover bytes without binding
 * `commons-compress` into `core:data`.
 */
class AndroidSafArchiveOpener(
    context: Context,
    private val rarEntryReaderFactory: RarEntryReaderFactory? = null,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val maxFallbackBytes: Long = DEFAULT_MAX_FALLBACK_BYTES,
    private val extractionCache: ArchiveExtractionCache = ArchiveExtractionCache(
        File(context.cacheDir, EXTRACTION_CACHE_DIR_NAME),
    ),
    private val treeEnumerator: LocalTreeEnumerator? = null,
) : LocalArchiveMetadataReader {

    private val appContext: Context = context.applicationContext
    private val contentResolver: ContentResolver get() = appContext.contentResolver

    override suspend fun inspect(uri: String, format: LocalEntryFormat): ArchiveMetadata? =
        withContext(ioDispatcher) { inspectBlocking(uri, format) }

    suspend fun openLocal(chapter: LocalChapter): BookDocument? = when (chapter.format) {
        LocalEntryFormat.CBZ -> openCbz(chapter)
        LocalEntryFormat.CBR -> openCbr(chapter)
        LocalEntryFormat.CB7 -> openCb7(chapter)
        LocalEntryFormat.CBT -> openCbt(chapter)
        LocalEntryFormat.RAW_DIR -> openRawDir(chapter)
        LocalEntryFormat.PDF -> openPdf(chapter)
        // EPUB renders in the reflowable WebView host via resolveReflowableFile.
        LocalEntryFormat.EPUB -> null
    }

    suspend fun openCbz(chapter: LocalChapter): ComicArchiveDocument? =
        openDocumentCancellableIo { openCbzBlocking(chapter) }

    suspend fun openCbr(chapter: LocalChapter): BookDocument? =
        openDocumentCancellableIo { openCbrBlocking(chapter) }

    suspend fun openPdf(chapter: LocalChapter): AndroidPdfDocument? =
        openDocumentCancellableIo { openPdfBlocking(chapter) }

    suspend fun openCb7(chapter: LocalChapter): ComicArchiveDocument? =
        openDocumentCancellableIo { openCb7Blocking(chapter) }

    suspend fun openCbt(chapter: LocalChapter): ComicArchiveDocument? =
        openDocumentCancellableIo { openCbtBlocking(chapter) }

    suspend fun openRawDir(chapter: LocalChapter): ComicArchiveDocument? =
        openDocumentCancellableIo { openRawDirBlocking(chapter) }

    suspend fun resolveReflowableFile(chapter: LocalChapter): Path? =
        withContext(ioDispatcher) { resolveReflowableBlocking(chapter) }

    // ── Blocking helpers (class-level so no bare runCatching sits in a suspend body) ──

    /**
     * Runs a blocking open on [ioDispatcher] and closes the returned document
     * if this coroutine was cancelled while open was finishing: withContext's
     * prompt cancellation discards the return value on exit, so capture it in
     * a local var and dispose it on the cancellation path (mirrors
     * `ComicReaderController.openSessionCancellableIo`).
     */
    private suspend fun <T : BookDocument> openDocumentCancellableIo(open: suspend () -> T?): T? {
        var handle: T? = null
        try {
            withContext(ioDispatcher + NonCancellable) {
                handle = open()
            }
        } catch (ce: CancellationException) {
            handle?.let { closeDocumentQuietly(it) }
            throw ce
        }
        return handle
    }

    private suspend fun closeDocumentQuietly(document: BookDocument) {
        withContext(ioDispatcher + NonCancellable) {
            runCatchingRethrowingCancellation { document.close() }.getOrNull()
        }
    }

    private suspend fun openRawDirBlocking(chapter: LocalChapter): ComicArchiveDocument? {
        val uriString = chapter.documentUri
        val local = localFileOrNull(uriString)
        return if (local != null) {
            RawDirFilePageSource.open(local, ComicArchiveDocument.IMAGE_EXTENSIONS)
                ?.let(ComicArchiveDocument::openSource)
        } else {
            val enumerator = treeEnumerator
            if (enumerator == null) {
                null
            } else {
                val source = RawDirSafPageSource.open(
                    treeEnumerator = enumerator,
                    treeUri = uriString,
                    dirUri = uriString,
                    openStream = { childUri -> openRawChildStream(childUri) },
                    imageExtensions = ComicArchiveDocument.IMAGE_EXTENSIONS,
                )
                source?.let(ComicArchiveDocument::openSource)
            }
        }
    }

    private fun resolveReflowableBlocking(chapter: LocalChapter): Path? {
        if (chapter.format != LocalEntryFormat.EPUB) return null
        val uriString = chapter.documentUri
        val localFile = localFileOrNull(uriString)
        if (localFile != null) {
            return localFile.takeIf { it.isFile }?.absolutePath?.toPath()
        }
        val uri = runCatching { Uri.parse(uriString) }.getOrNull() ?: return null
        return materializeToCache(uri, EPUB_EXT, chapter.sizeBytes)?.absolutePath?.toPath()
    }

    private fun openCbzBlocking(chapter: LocalChapter): ComicArchiveDocument? {
        val uriString = chapter.documentUri
        localFileOrNull(uriString)?.let { file ->
            return ComicArchiveDocument.openFileZeroCopy(
                file = file,
                imageExtensions = ComicArchiveDocument.IMAGE_EXTENSIONS,
                rarEntryReaderFactory = rarEntryReaderFactory,
            )
        }
        val uri = runCatching { Uri.parse(uriString) }.getOrNull() ?: return null
        val fdHandle = openSeekableFdChannel(uri)
        if (fdHandle != null) {
            val source = CbzChannelPageSource.open(
                channel = fdHandle.channel,
                closeables = listOf(fdHandle.input),
                imageExtensions = ComicArchiveDocument.IMAGE_EXTENSIONS,
            ) ?: return null
            return ComicArchiveDocument.openSource(source)
        }
        val cacheFile = materializeToCache(uri, CBZ_EXT, chapter.sizeBytes) ?: return null
        return ComicArchiveDocument.openFileZeroCopy(
            file = cacheFile,
            imageExtensions = ComicArchiveDocument.IMAGE_EXTENSIONS,
            rarEntryReaderFactory = rarEntryReaderFactory,
        )
    }

    private fun openCbrBlocking(chapter: LocalChapter): BookDocument? {
        val file = resolveSeekableFile(chapter.documentUri, chapter.sizeBytes, CBR_EXT) ?: return null
        return ComicArchiveDocument.openFileZeroCopy(
            file = file,
            imageExtensions = ComicArchiveDocument.IMAGE_EXTENSIONS,
            rarEntryReaderFactory = rarEntryReaderFactory,
        )
    }

    private fun openPdfBlocking(chapter: LocalChapter): AndroidPdfDocument? {
        val uriString = chapter.documentUri
        localFileOrNull(uriString)?.let { file -> return AndroidPdfDocument.open(file) }
        val uri = runCatching { Uri.parse(uriString) }.getOrNull() ?: return null
        val pfd = runCatching { contentResolver.openFileDescriptor(uri, "r") }.getOrNull()
        if (pfd != null) {
            val direct = AndroidPdfDocument.open(pfd)
            if (direct != null) return direct
        }
        val cacheFile = materializeToCache(uri, PDF_EXT, chapter.sizeBytes) ?: return null
        return AndroidPdfDocument.open(cacheFile)
    }

    private fun openCb7Blocking(chapter: LocalChapter): ComicArchiveDocument? {
        val uriString = chapter.documentUri
        val local = localFileOrNull(uriString)
        val openChannel: () -> SeekableByteChannel? = if (local != null) {
            {
                if (!local.isFile) null
                else runCatching { Files.newByteChannel(local.toPath(), StandardOpenOption.READ) }.getOrNull()
            }
        } else {
            val uri = runCatching { Uri.parse(uriString) }.getOrNull() ?: return null
            { openSevenZChannel(uri, chapter.sizeBytes) }
        }
        val source = Cb7ExtractionPageSource.open(
            openChannel = openChannel,
            cacheKey = uriString,
            fingerprint = documentFingerprint(uriString, chapter.sizeBytes, chapter.lastModifiedMs),
            extractionCache = extractionCache,
            imageExtensions = ComicArchiveDocument.IMAGE_EXTENSIONS,
        ) ?: return null
        return ComicArchiveDocument.openSource(source)
    }

    private fun openCbtBlocking(chapter: LocalChapter): ComicArchiveDocument? {
        val uriString = chapter.documentUri
        val local = localFileOrNull(uriString)
        val openStream: () -> InputStream? = if (local != null) {
            { local.takeIf { it.isFile }?.inputStream()?.buffered() }
        } else {
            { openCbtStream(uriString, chapter.sizeBytes) }
        }
        val source = CbtExtractionPageSource.open(
            openStream = openStream,
            cacheKey = uriString,
            fingerprint = documentFingerprint(uriString, chapter.sizeBytes, chapter.lastModifiedMs),
            extractionCache = extractionCache,
            imageExtensions = ComicArchiveDocument.IMAGE_EXTENSIONS,
        ) ?: return null
        return ComicArchiveDocument.openSource(source)
    }

    private fun openSevenZChannel(uri: Uri, expectedSize: Long): SeekableByteChannel? {
        val handle = openSeekableFdChannel(uri)
        if (handle != null) {
            return seekableChannelWithExtras(handle.channel, handle.input)
        }
        val cacheFile = materializeToCache(uri, CB7_EXT, expectedSize) ?: return null
        return runCatching {
            seekableChannelWithExtras(Files.newByteChannel(cacheFile.toPath(), StandardOpenOption.READ))
        }.getOrNull()
    }

    private fun openCbtStream(uriString: String, expectedSize: Long): InputStream? {
        localFileOrNull(uriString)?.let { file ->
            return runCatching { if (file.isFile) file.inputStream().buffered() else null }.getOrNull()
        }
        val uri = runCatching { Uri.parse(uriString) }.getOrNull() ?: return null
        val direct = runCatching { contentResolver.openInputStream(uri) }.getOrNull()
        if (direct != null) return direct.buffered()
        return materializeToCache(uri, CBT_EXT, expectedSize)?.let { file ->
            runCatching { file.inputStream().buffered() }.getOrNull()
        }
    }

    private fun openRawChildStream(childUri: String): InputStream? {
        localFileOrNull(childUri)?.let { file ->
            return runCatching { if (file.isFile) file.inputStream() else null }.getOrNull()
        }
        val uri = runCatching { Uri.parse(childUri) }.getOrNull() ?: return null
        return runCatching { contentResolver.openInputStream(uri) }.getOrNull()
    }

    private fun seekableChannelWithExtras(
        channel: SeekableByteChannel,
        vararg extras: Closeable,
    ): SeekableByteChannel = object : SeekableByteChannel by channel {
        override fun close() {
            try {
                channel.close()
            } finally {
                extras.forEach { closeable -> runCatching { closeable.close() } }
            }
        }
    }

    private fun inspectBlocking(uriString: String, format: LocalEntryFormat): ArchiveMetadata? = when (format) {
        LocalEntryFormat.CBZ -> inspectZipLikeBlocking(uriString, CBZ_EXT)
        LocalEntryFormat.CBR -> {
            inspectZipLikeBlocking(uriString, CBR_EXT) ?: inspectRarBlocking(uriString)
        }
        LocalEntryFormat.CB7 -> inspectCb7Blocking(uriString)
        LocalEntryFormat.CBT -> inspectCbtBlocking(uriString)
        // RAW_DIR metadata is read natively by LocalLibraryScanner; PDF/EPUB never inspect here.
        LocalEntryFormat.RAW_DIR, LocalEntryFormat.PDF, LocalEntryFormat.EPUB -> null
    }

    private fun inspectCb7Blocking(uriString: String): ArchiveMetadata? {
        val local = localFileOrNull(uriString)
        val openChannel: () -> SeekableByteChannel? = if (local != null) {
            {
                if (!local.isFile) null
                else runCatching { Files.newByteChannel(local.toPath(), StandardOpenOption.READ) }.getOrNull()
            }
        } else {
            val uri = runCatching { Uri.parse(uriString) }.getOrNull() ?: return null
            { openSevenZChannel(uri, -1L) }
        }
        return Cb7ExtractionPageSource.inspect(
            openChannel = openChannel,
            cacheKey = uriString,
            fingerprint = documentFingerprint(uriString, -1L, 0L),
            extractionCache = extractionCache,
            imageExtensions = ComicArchiveDocument.IMAGE_EXTENSIONS,
        )
    }

    private fun inspectCbtBlocking(uriString: String): ArchiveMetadata? {
        val local = localFileOrNull(uriString)
        val openStream: () -> InputStream? = if (local != null) {
            { local.takeIf { it.isFile }?.inputStream()?.buffered() }
        } else {
            { openCbtStream(uriString, -1L) }
        }
        return CbtExtractionPageSource.inspectStream(
            openStream = openStream,
            cacheKey = uriString,
            fingerprint = documentFingerprint(uriString, -1L, 0L),
            extractionCache = extractionCache,
            imageExtensions = ComicArchiveDocument.IMAGE_EXTENSIONS,
        )
    }

    private fun documentFingerprint(uriString: String, fallbackSize: Long, fallbackModified: Long): String {
        localFileOrNull(uriString)?.let { file ->
            if (file.exists()) return extractionFileFingerprint(file)
        }
        val uri = runCatching { Uri.parse(uriString) }.getOrNull() ?: return "$fallbackSize:$fallbackModified"
        val queried = querySizeAndModified(uri)
        val size = queried?.first ?: fallbackSize
        val modified = queried?.second ?: fallbackModified
        return "$size:$modified"
    }

    private fun querySizeAndModified(uri: Uri): Pair<Long, Long>? {
        val fullProjection = arrayOf(OpenableColumns.SIZE, DocumentsContract.Document.COLUMN_LAST_MODIFIED)
        val full = runCatching {
            contentResolver.query(uri, fullProjection, null, null, null)?.use { c ->
                if (!c.moveToFirst()) {
                    null
                } else {
                    val size = if (!c.isNull(0)) c.getLong(0) else -1L
                    val modified = if (c.columnCount > 1 && !c.isNull(1)) c.getLong(1) else 0L
                    size to modified
                }
            }
        }.getOrNull()
        if (full != null) return full
        return runCatching {
            contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { c ->
                if (!c.moveToFirst()) {
                    null
                } else {
                    val size = if (!c.isNull(0)) c.getLong(0) else -1L
                    size to 0L
                }
            }
        }.getOrNull()
    }

    private fun inspectZipLikeBlocking(uriString: String, extension: String): ArchiveMetadata? {
        val local = localFileOrNull(uriString)
        val source = if (local != null) {
            CbzChannelPageSource.open(local)
        } else {
            val uri = runCatching { Uri.parse(uriString) }.getOrNull() ?: return null
            val fdHandle = openSeekableFdChannel(uri)
            if (fdHandle != null) {
                CbzChannelPageSource.open(fdHandle.channel, closeables = listOf(fdHandle.input))
            } else {
                materializeToCache(uri, extension, -1L)?.let { CbzChannelPageSource.open(it) }
            }
        } ?: return null

        source.use { src ->
            if (src.pageCount <= 0) return null
            return ArchiveMetadata(
                comicInfoXml = src.readComicInfoXml(),
                pageCount = src.pageCount,
                firstPageBytes = src.readBytes(0),
            )
        }
    }

    private fun inspectRarBlocking(uriString: String): ArchiveMetadata? {
        val factory = rarEntryReaderFactory ?: return null
        val file = resolveSeekableFile(uriString, expectedSize = -1L, extension = CBR_EXT) ?: return null
        val reader = factory.open(file) ?: return null
        val names = ComicArchiveDocument.pageNames(reader.entryNames, ComicArchiveDocument.IMAGE_EXTENSIONS)
        if (names.isEmpty()) {
            runCatching { reader.close() }
            return null
        }
        return RarPageSource(names, reader).use { src ->
            ArchiveMetadata(
                comicInfoXml = src.readComicInfoXml(),
                pageCount = src.pageCount,
                firstPageBytes = src.readBytes(0),
            )
        }
    }

    private fun resolveSeekableFile(uriString: String, expectedSize: Long, extension: String): File? {
        localFileOrNull(uriString)?.let { file -> return file.takeIf { it.isFile } }
        val uri = runCatching { Uri.parse(uriString) }.getOrNull() ?: return null
        return materializeToCache(uri, extension, expectedSize)
    }

    private class SeekableFdHandle(
        val channel: SeekableByteChannel,
        val input: ParcelFileDescriptor.AutoCloseInputStream,
    )

    /**
     * Opens the SAF fd as a seekable [SeekableByteChannel]; null (with every
     * handle already closed) when `openFileDescriptor` fails, the fd is a pipe
     * (size ≤ 0 or `position`/`size` throws `IOException`), or zip probing
     * should fall back to a cache copy.
     */
    private fun openSeekableFdChannel(uri: Uri): SeekableFdHandle? {
        val pfd = runCatching { contentResolver.openFileDescriptor(uri, "r") }.getOrNull() ?: return null
        val input = ParcelFileDescriptor.AutoCloseInputStream(pfd)
        return try {
            val channel = input.channel
            val size = channel.size()
            if (size <= 0L) {
                runCatching { input.close() }
                null
            } else {
                val pos = channel.position()
                channel.position(pos)
                SeekableFdHandle(channel, input)
            }
        } catch (_: IOException) {
            runCatching { input.close() }
            null
        } catch (_: SecurityException) {
            runCatching { input.close() }
            null
        }
    }

    private fun localFileOrNull(uriString: String): File? {
        if (uriString.isBlank() || uriString.startsWith("content://", ignoreCase = true)) return null
        // Absolute paths can contain URI delimiters or a drive letter. Keep their exact spelling.
        File(uriString).takeIf { it.isAbsolute }?.let { return it }
        val uri = runCatching { Uri.parse(uriString) }.getOrNull() ?: return null
        return when (uri.scheme?.lowercase()) {
            null, "", "file" -> uri.path?.let { path -> File(path) } ?: File(uriString).takeIf { it.path.isNotBlank() }
            else -> null
        }
    }

    private fun materializeToCache(uri: Uri, extension: String, expectedSize: Long): File? {
        val dir = File(appContext.cacheDir, FALLBACK_DIR_NAME)
        if (!dir.exists() && !dir.mkdirs()) return null
        val queried = querySizeAndModified(uri)
        val effectiveSize = queried?.first?.takeIf { it > 0L } ?: expectedSize
        val modified = queried?.second?.takeIf { it > 0L } ?: 0L
        val verifySize = queried?.first?.takeIf { it > 0L } ?: expectedSize
        val uriPrefix = sha256Hex(uri.toString()).take(16)
        val contentKey = sha256Hex("${uri}|$effectiveSize|$modified").take(KEY_HEX_LEN)
        val fileName = "${uriPrefix}_${contentKey}$extension"
        val target = File(dir, fileName)
        if (modified > 0L && target.isFile && target.length() > 0L &&
            (effectiveSize <= 0L || target.length() == effectiveSize)
        ) {
            target.setLastModified(System.currentTimeMillis())
            cleanStaleFallbackVersions(dir, uriPrefix, target.name)
            pruneFallbackDir(dir, target)
            return target
        }

        val tmp = File(dir, "$fileName.$TMP_SUFFIX")
        return try {
            val written = copyUriToFile(uri, tmp)
            if (!written) {
                runCatching { tmp.delete() }
                return null
            }
            if (verifySize > 0L && tmp.length() != verifySize) {
                runCatching { tmp.delete() }
                return null
            }
            moveAtomically(tmp, target)
            target.setLastModified(System.currentTimeMillis())
            cleanStaleFallbackVersions(dir, uriPrefix, target.name)
            pruneFallbackDir(dir, target)
            target
        } catch (_: IOException) {
            null
        } catch (_: SecurityException) {
            null
        } finally {
            if (tmp.exists()) runCatching { tmp.delete() }
        }
    }

    private fun cleanStaleFallbackVersions(dir: File, uriPrefix: String, keepName: String) {
        runCatching {
            val prefix = "${uriPrefix}_"
            dir.listFiles { file ->
                file.isFile && file.extension != TMP_SUFFIX && file.name.startsWith(prefix) && file.name != keepName
            }?.forEach { file -> runCatching { file.delete() } }
        }
    }

    private fun copyUriToFile(uri: Uri, tmp: File): Boolean = runCatching {
        val local = localFileOrNull(uri.toString())
        val input = if (local != null) local.inputStream() else contentResolver.openInputStream(uri)
            ?: return@runCatching false
        input.use { stream ->
            FileOutputStream(tmp).use { out ->
                stream.copyTo(out)
                out.fd.sync()
            }
        }
        tmp.length() > 0L
    }.getOrDefault(false)

    private fun pruneFallbackDir(dir: File, protectedFile: File) {
        runCatching {
            val files = dir.listFiles { file -> file.isFile && file.extension != "tmp" }
                ?.sortedByDescending { it.lastModified() }
                ?: return
            var total = files.sumOf { it.length() }
            if (total <= maxFallbackBytes) return
            for (file in files.reversed()) {
                if (total <= maxFallbackBytes) break
                if (file == protectedFile) continue
                val length = file.length()
                if (file.delete()) total -= length
            }
        }
    }

    private fun moveAtomically(tmp: File, target: File) {
        runCatching {
            Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }.getOrElse {
            if (target.exists()) target.delete()
            check(tmp.renameTo(target)) { "Failed to promote SAF fallback temp file" }
        }
    }

    companion object {
        const val DEFAULT_MAX_FALLBACK_BYTES: Long = 512L * 1024L * 1024L
        private const val FALLBACK_DIR_NAME = "local-saf-fallback"
        private const val TMP_SUFFIX = "tmp"
        private const val KEY_HEX_LEN = 24
        private const val CBZ_EXT = ".cbz"
        private const val CBR_EXT = ".cbr"
        private const val CB7_EXT = ".cb7"
        private const val CBT_EXT = ".cbt"
        private const val EXTRACTION_CACHE_DIR_NAME = "local-archive-extract"
        private const val PDF_EXT = ".pdf"
        private const val EPUB_EXT = ".epub"
        private const val HEX_CHARS = "0123456789abcdef"

        private fun sha256Hex(text: String): String {
            val bytes = MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8))
            return buildString(bytes.size * 2) {
                for (b in bytes) {
                    val v = b.toInt() and 0xFF
                    append(HEX_CHARS[v ushr 4])
                    append(HEX_CHARS[v and 0x0F])
                }
            }
        }
    }
}

package com.raulshma.jellyplay.feature.book

import com.raulshma.jellyplay.core.concurrency.runCatchingRethrowingCancellation
import com.raulshma.jellyplay.core.data.local.ComicInfoParser
import com.raulshma.jellyplay.core.data.local.LocalLibraryRepository
import com.raulshma.jellyplay.core.data.local.LocalPageMetricsRepository
import com.raulshma.jellyplay.core.data.playback.PlaybackIdentity
import com.raulshma.jellyplay.core.data.repository.DetailFeed
import com.raulshma.jellyplay.core.data.repository.PlaybackRepository
import com.raulshma.jellyplay.core.model.BookFormat
import com.raulshma.jellyplay.core.model.BookSource
import com.raulshma.jellyplay.core.model.ComicInfo
import com.raulshma.jellyplay.core.model.LocalPageMetrics
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Shared Android/Desktop [ComicSessionOpener]: local chapters open through
 * [BookDocumentOpener.openLocal] (SAF zero-copy channel on Android) with a
 * local-file zero-copy fallback; Jellyfin items resolve through the reader
 * cache ([BookContentResolver]) so opening a tile session alongside the
 * reader's [BookDocument] never re-downloads a cached file. Only comic formats
 * ([BookFormat.isComic]) enter this path — PDF and EPUB keep their own back-ends.
 */
internal class JvmComicSessionOpener(
    private val detailFeed: DetailFeed,
    private val playbackRepository: PlaybackRepository,
    private val playbackIdentity: PlaybackIdentity,
    private val contentResolver: BookContentResolver,
    private val documentOpener: BookDocumentOpener,
    private val localLibraryRepository: LocalLibraryRepository?,
    private val metricsRepository: LocalPageMetricsRepository,
    private val rarEntryReaderFactory: RarEntryReaderFactory?,
    private val desktop: Boolean,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val extractionCache: ArchiveExtractionCache? = null,
) : ComicSessionOpener {

    override suspend fun open(
        source: BookSource,
        format: BookFormat,
        onProgress: (Float?) -> Unit,
    ): ComicRenderSession? {
        if (!format.isComic) return null
        return withContext(ioDispatcher) {
            val imageExtensions = if (desktop) {
                ComicArchiveDocument.IMAGE_EXTENSIONS - "webp"
            } else {
                ComicArchiveDocument.IMAGE_EXTENSIONS
            }
            when (source) {
                is BookSource.LocalChapter -> openLocal(source, imageExtensions)
                is BookSource.Jellyfin -> openJellyfin(source, format, imageExtensions, onProgress)
            }
        }
    }

    private suspend fun openLocal(
        source: BookSource.LocalChapter,
        imageExtensions: Set<String>,
    ): ComicRenderSession? {
        val repo = localLibraryRepository ?: return null
        val chapter = runCatchingRethrowingCancellation { repo.getChapter(source.chapterId) }.getOrNull()
            ?: return null
        val opened = runCatchingRethrowingCancellation { documentOpener.openLocal(chapter) }.getOrNull()
            as? ComicArchiveDocument
        val doc = opened ?: openLocalFile(chapter.documentUri, imageExtensions) ?: return null
        return JvmComicRenderSession(
            document = doc,
            bookKey = source.bookKey,
            fingerprint = "${chapter.sizeBytes}:${chapter.lastModifiedMs}",
            metricsRepository = metricsRepository,
            ioDispatcher = ioDispatcher,
        )
    }

    private suspend fun openJellyfin(
        source: BookSource.Jellyfin,
        format: BookFormat,
        imageExtensions: Set<String>,
        onProgress: (Float?) -> Unit,
    ): ComicRenderSession? {
        val detail = runCatchingRethrowingCancellation {
            detailFeed.getMediaDetail(source.itemId, force = false)
        }.getOrNull()?.getOrNull() ?: return null
        val downloadUrl = playbackRepository.getBookDownloadUrl(source.itemId)
        val accessToken = playbackIdentity.accessToken()
        val resolved = runCatchingRethrowingCancellation {
            contentResolver.resolve(
                itemId = source.itemId,
                fileName = detail.path,
                format = format,
                downloadUrl = downloadUrl,
                accessToken = accessToken,
                onProgress = { progress -> onProgress(progress.fraction) },
            )
        }.getOrNull() ?: return null
        val file = resolved.path.toFile()
        val doc = openFileZeroCopySafe(file, imageExtensions)
            ?: runCatchingRethrowingCancellation { documentOpener.open(resolved.path, format) }.getOrNull()
                as? ComicArchiveDocument
            ?: return null
        return JvmComicRenderSession(
            document = doc,
            bookKey = source.bookKey,
            fingerprint = "${file.length()}:${file.lastModified()}",
            metricsRepository = metricsRepository,
            ioDispatcher = ioDispatcher,
        )
    }

    private fun openLocalFile(documentUri: String, imageExtensions: Set<String>): ComicArchiveDocument? {
        val file = if (documentUri.startsWith("file://")) {
            File(documentUri.removePrefix("file://"))
        } else {
            File(documentUri)
        }
        if (!file.isFile && !file.isDirectory) return null
        return openFileZeroCopySafe(file, imageExtensions)
    }

    private fun openFileZeroCopySafe(file: File, imageExtensions: Set<String>): ComicArchiveDocument? =
        runCatching {
            ComicArchiveDocument.openFileZeroCopy(
                file = file,
                imageExtensions = imageExtensions,
                rarEntryReaderFactory = rarEntryReaderFactory,
                extractionCache = extractionCache,
            )
        }.getOrNull()
}

internal class JvmComicRenderSession(
    private val document: ComicArchiveDocument,
    override val bookKey: String,
    override val fingerprint: String,
    private val metricsRepository: LocalPageMetricsRepository,
    private val ioDispatcher: CoroutineDispatcher,
    boundsDecoder: ImageBoundsDecoder = platformImageBoundsDecoder(),
) : ComicRenderSession, OriginalPageSource {

    private val pageSource: PageSource get() = document.pageSource
    private val closed = AtomicBoolean(false)
    private val prober = PageDimensionProber(metricsRepository, boundsDecoder, ioDispatcher)

    override val pageCount: Int get() = document.pageCount

    override val regionDecoder: PageRegionDecoder =
        createPageRegionDecoder(document.pageSource, ioDispatcher)

    override suspend fun probeMetrics(): List<LocalPageMetrics> =
        prober.probeAll(bookKey, fingerprint, pageSource)

    override suspend fun probeMetrics(onBatch: (List<LocalPageMetrics>) -> Unit): List<LocalPageMetrics> =
        prober.probeAll(bookKey, fingerprint, pageSource, onBatch = onBatch)

    override suspend fun originalPage(index: Int): ComicImage? = withContext(ioDispatcher) {
        if (closed.get() || index !in 0 until pageCount) return@withContext null
        val type = when (val ext = pageSource.pageEntryNames[index].substringAfterLast('.').lowercase()) {
            "jpeg", "jpg" -> "jpg"
            "webp", "gif", "png", "bmp", "avif", "jxl" -> ext
            else -> return@withContext null
        }
        val stream = pageSource.openEntryStream(index) ?: return@withContext null
        stream.use {
            val output = java.io.ByteArrayOutputStream()
            val buffer = ByteArray(32 * 1024)
            while (true) {
                val read = it.read(buffer)
                if (read < 0) break
                if (output.size() + read > 32 * 1024 * 1024) return@withContext null
                output.write(buffer, 0, read)
            }
            if (output.size() == 0) null else ComicImage(output.toByteArray(), type)
        }
    }

    override suspend fun readComicInfo(): ComicInfo? = withContext(ioDispatcher) {
        val xml = runCatchingRethrowingCancellation { pageSource.readComicInfoXml() }.getOrNull()
            ?: return@withContext null
        ComicInfoParser.parse(xml)
    }

    override fun close() {
        if (closed.compareAndSet(false, true)) {
            runCatching { regionDecoder.close() }
            document.close()
        }
    }
}

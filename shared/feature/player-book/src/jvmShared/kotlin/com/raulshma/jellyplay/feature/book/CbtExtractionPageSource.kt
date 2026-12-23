package com.raulshma.jellyplay.feature.book

import com.raulshma.jellyplay.core.data.local.ArchiveMetadata
import java.io.File
import java.io.IOException
import java.io.InputStream
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream

/**
 * CBT (tar) comic page source backed by [ArchiveExtractionCache].
 *
 * Cold open streams the tar exactly once into `<slot>.tmp` staging part files,
 * then [ArchiveExtractionCache.WriteSession.promote] sorts original entry
 * names naturally, renames pages to flat `00000.<ext>` files and moves the
 * directory atomically. Entry bytes are never used as filesystem paths
 * (zip-slip safe, nested dirs flattened, Unicode names only live in JSON).
 * Warm open reuses the promoted slot with zero re-extraction and zero stream
 * opens ([openStream] is not invoked on a cache hit).
 *
 * Cold [inspectStream] peeks sequentially in memory (count images, root
 * `ComicInfo.xml`, lowest-natural-sorted image bytes) and never touches disk.
 */
internal object CbtExtractionPageSource {

    fun open(
        openStream: () -> InputStream?,
        cacheKey: String,
        fingerprint: String,
        extractionCache: ArchiveExtractionCache,
        imageExtensions: Set<String> = ComicArchiveDocument.IMAGE_EXTENSIONS,
    ): ExtractedDirPageSource? {
        extractionCache.openExisting(cacheKey, fingerprint)?.let { return ExtractedDirPageSource(it) }
        return extractionCache.withExtractionLock(cacheKey, fingerprint) {
            extractionCache.openExisting(cacheKey, fingerprint)?.let {
                return@withExtractionLock ExtractedDirPageSource(it)
            }
            extractAndOpen(openStream, cacheKey, fingerprint, extractionCache, imageExtensions)
        }
    }

    fun open(
        file: File,
        extractionCache: ArchiveExtractionCache,
        imageExtensions: Set<String> = ComicArchiveDocument.IMAGE_EXTENSIONS,
    ): ExtractedDirPageSource? {
        if (!file.isFile) return null
        return open(
            openStream = { file.inputStream().buffered() },
            cacheKey = file.absolutePath,
            fingerprint = extractionFileFingerprint(file),
            extractionCache = extractionCache,
            imageExtensions = imageExtensions,
        )
    }

    fun inspectStream(
        openStream: () -> InputStream?,
        cacheKey: String? = null,
        fingerprint: String? = null,
        extractionCache: ArchiveExtractionCache? = null,
        imageExtensions: Set<String> = ComicArchiveDocument.IMAGE_EXTENSIONS,
    ): ArchiveMetadata? {
        warmMetadata(extractionCache, cacheKey, fingerprint)?.let { return it }
        return runCatching {
            openStream()?.use { raw -> inspectTarStream(raw.buffered(), imageExtensions) }
        }.getOrNull()
    }

    private fun extractAndOpen(
        openStream: () -> InputStream?,
        cacheKey: String,
        fingerprint: String,
        extractionCache: ArchiveExtractionCache,
        imageExtensions: Set<String>,
    ): ExtractedDirPageSource? {
        val session = runCatching {
            extractionCache.beginWrite(cacheKey, fingerprint)
        }.getOrNull() ?: return null
        val extracted = runCatching {
            val input = openStream() ?: return@runCatching false
            input.use { raw -> extractTarStream(raw.buffered(), session, imageExtensions) }
        }.getOrDefault(false)
        if (!extracted) {
            session.abort()
            return null
        }
        return runCatching { ExtractedDirPageSource(session.promote()) }.getOrElse {
            session.abort()
            null
        }
    }

    private fun extractTarStream(
        input: InputStream,
        session: ArchiveExtractionCache.WriteSession,
        imageExtensions: Set<String>,
    ): Boolean {
        TarArchiveInputStream(input).use { tar ->
            var imageCount = 0
            while (true) {
                val entry = tar.nextEntry ?: break
                if (entry.isDirectory) continue
                if (!tar.canReadEntryData(entry)) return false
                val name = entry.name
                when {
                    isRootComicInfoName(name) -> {
                        if (!session.addComicInfo(tar, entry.size)) return false
                    }
                    entry.size > 0L && ComicArchiveDocument.isImageEntry(name, imageExtensions) -> {
                        if (!session.addImage(name, tar, entry.size)) return false
                        imageCount++
                    }
                }
            }
            return imageCount > 0
        }
    }

    private fun inspectTarStream(input: InputStream, imageExtensions: Set<String>): ArchiveMetadata? {
        TarArchiveInputStream(input).use { tar ->
            var imageCount = 0
            var bestName: String? = null
            var bestBytes: ByteArray? = null
            var comicInfo: ByteArray? = null
            while (true) {
                val entry = tar.nextEntry ?: break
                if (entry.isDirectory) continue
                if (!tar.canReadEntryData(entry)) throw IOException("Unreadable tar entry")
                val name = entry.name
                when {
                    isRootComicInfoName(name) && comicInfo == null -> {
                        comicInfo = readBoundedEntryBytes(tar, entry.size, ArchiveExtractionCache.MAX_COMIC_INFO_BYTES)
                    }
                    entry.size > 0L && ComicArchiveDocument.isImageEntry(name, imageExtensions) -> {
                        imageCount++
                        val best = bestName
                        if (best == null || ComicArchiveDocument.naturalCompare(name, best) < 0) {
                            readBoundedEntryBytes(tar, entry.size, MAX_INSPECT_IMAGE_BYTES)?.let { bytes ->
                                bestName = name
                                bestBytes = bytes
                            }
                        }
                    }
                }
            }
            return if (imageCount > 0) ArchiveMetadata(comicInfo, imageCount, bestBytes) else null
        }
    }

    private fun warmMetadata(
        extractionCache: ArchiveExtractionCache?,
        cacheKey: String?,
        fingerprint: String?,
    ): ArchiveMetadata? {
        if (extractionCache == null || cacheKey == null || fingerprint == null) return null
        val handle = runCatching { extractionCache.openExisting(cacheKey, fingerprint) }.getOrNull() ?: return null
        return ExtractedDirPageSource(handle).use { src ->
            if (src.pageCount <= 0) null else ArchiveMetadata(src.readComicInfoXml(), src.pageCount, src.readBytes(0))
        }
    }

    internal const val MAX_INSPECT_IMAGE_BYTES: Long = 64L * 1024L * 1024L
}

internal fun extractionFileFingerprint(file: File): String = "${file.length()}:${file.lastModified()}"

/**
 * Reads exactly [expectedSize] bytes from [input] when `0 <= expectedSize <= maxBytes`;
 * returns null (caller skips storing) when the entry exceeds [maxBytes] or has unknown size.
 * Throws [IOException] on truncated streams so corrupt archives never promote partial data.
 */
internal fun readBoundedEntryBytes(input: InputStream, expectedSize: Long, maxBytes: Long): ByteArray? {
    if (expectedSize < 0L || expectedSize > maxBytes || expectedSize > Int.MAX_VALUE) return null
    val bytes = ByteArray(expectedSize.toInt())
    var offset = 0
    while (offset < bytes.size) {
        val read = input.read(bytes, offset, bytes.size - offset)
        if (read < 0) throw IOException("Unexpected end of archive entry")
        offset += read
    }
    return bytes
}

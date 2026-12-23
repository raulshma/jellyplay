package com.raulshma.jellyplay.feature.book

import com.raulshma.jellyplay.core.data.local.ArchiveMetadata
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.nio.channels.SeekableByteChannel
import java.nio.file.Files
import java.nio.file.StandardOpenOption
import org.apache.commons.compress.archivers.sevenz.SevenZFile

/**
 * CB7 (7z) comic page source backed by [ArchiveExtractionCache] and
 * `SevenZFile` (LZMA/LZMA2 decoded by `org.tukaani:xz`).
 *
 * Solid 7z archives can only decode blocks forward, so extraction iterates
 * entries strictly in archive order via `getNextEntry()` + sequential `read`
 * (never `getInputStream(entry)`, which rebuilds decoder streams and thrashes
 * on solid blocks). Opened streams and channels are closed as soon as
 * extraction finishes — page reads afterwards come from extracted files.
 *
 * Encrypted/password-protected archives throw `PasswordRequiredException`
 * (an `IOException`) from header decode or block read: caught cleanly,
 * `.tmp` aborted, and `null` returned so the reader shows `CannotOpen`.
 */
internal object Cb7ExtractionPageSource {

    private val SEVEN_Z_MAGIC = byteArrayOf(0x37, 0x7A, 0xBC.toByte(), 0xAF.toByte(), 0x27, 0x1C)

    fun hasSevenZMagic(header: ByteArray, length: Int = header.size): Boolean {
        if (length < SEVEN_Z_MAGIC.size) return false
        for (i in SEVEN_Z_MAGIC.indices) {
            if (header[i] != SEVEN_Z_MAGIC[i]) return false
        }
        return true
    }

    fun open(
        openChannel: () -> SeekableByteChannel?,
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
            extractAndOpen(openChannel, cacheKey, fingerprint, extractionCache, imageExtensions)
        }
    }

    fun open(
        file: File,
        extractionCache: ArchiveExtractionCache,
        imageExtensions: Set<String> = ComicArchiveDocument.IMAGE_EXTENSIONS,
    ): ExtractedDirPageSource? {
        if (!file.isFile) return null
        return open(
            openChannel = {
                runCatching { Files.newByteChannel(file.toPath(), StandardOpenOption.READ) }.getOrNull()
            },
            cacheKey = file.absolutePath,
            fingerprint = extractionFileFingerprint(file),
            extractionCache = extractionCache,
            imageExtensions = imageExtensions,
        )
    }

    fun inspect(
        openChannel: () -> SeekableByteChannel?,
        cacheKey: String? = null,
        fingerprint: String? = null,
        extractionCache: ArchiveExtractionCache? = null,
        imageExtensions: Set<String> = ComicArchiveDocument.IMAGE_EXTENSIONS,
    ): ArchiveMetadata? {
        if (extractionCache != null && cacheKey != null && fingerprint != null) {
            val handle = runCatching { extractionCache.openExisting(cacheKey, fingerprint) }.getOrNull()
            if (handle != null) {
                return ExtractedDirPageSource(handle).use { src ->
                    if (src.pageCount <= 0) null else ArchiveMetadata(src.readComicInfoXml(), src.pageCount, src.readBytes(0))
                }
            }
        }
        return runCatching {
            openChannel()?.use { channel -> inspectSevenZ(channel, imageExtensions) }
        }.getOrNull()
    }

    private fun extractAndOpen(
        openChannel: () -> SeekableByteChannel?,
        cacheKey: String,
        fingerprint: String,
        extractionCache: ArchiveExtractionCache,
        imageExtensions: Set<String>,
    ): ExtractedDirPageSource? {
        val session = runCatching {
            extractionCache.beginWrite(cacheKey, fingerprint)
        }.getOrNull() ?: return null
        val extracted = runCatching {
            val channel = openChannel() ?: return@runCatching false
            channel.use { ch -> extractSevenZ(ch, session, imageExtensions) }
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

    private fun extractSevenZ(
        channel: SeekableByteChannel,
        session: ArchiveExtractionCache.WriteSession,
        imageExtensions: Set<String>,
    ): Boolean {
        SevenZFile.builder().setSeekableByteChannel(channel).get().use { sevenZ ->
            val entryStream = SevenZEntryInputStream(sevenZ)
            var imageCount = 0
            while (true) {
                val entry = sevenZ.nextEntry ?: break
                if (entry.isDirectory || entry.isAntiItem || !entry.hasStream()) continue
                val name = entry.name ?: continue
                when {
                    isRootComicInfoName(name) -> {
                        if (!session.addComicInfo(entryStream, entry.size)) return false
                    }
                    entry.size > 0L && ComicArchiveDocument.isImageEntry(name, imageExtensions) -> {
                        if (!session.addImage(name, entryStream, entry.size)) return false
                        imageCount++
                    }
                }
            }
            return imageCount > 0
        }
    }

    private fun inspectSevenZ(channel: SeekableByteChannel, imageExtensions: Set<String>): ArchiveMetadata? {
        SevenZFile.builder().setSeekableByteChannel(channel).get().use { sevenZ ->
            val entryStream = SevenZEntryInputStream(sevenZ)
            var imageCount = 0
            var bestName: String? = null
            var bestBytes: ByteArray? = null
            var comicInfo: ByteArray? = null
            while (true) {
                val entry = sevenZ.nextEntry ?: break
                if (entry.isDirectory || entry.isAntiItem || !entry.hasStream()) continue
                val name = entry.name ?: continue
                when {
                    isRootComicInfoName(name) && comicInfo == null -> {
                        comicInfo = readBoundedEntryBytes(entryStream, entry.size, ArchiveExtractionCache.MAX_COMIC_INFO_BYTES)
                    }
                    entry.size > 0L && ComicArchiveDocument.isImageEntry(name, imageExtensions) -> {
                        imageCount++
                        val best = bestName
                        if (best == null || ComicArchiveDocument.naturalCompare(name, best) < 0) {
                            readBoundedEntryBytes(
                                entryStream,
                                entry.size,
                                CbtExtractionPageSource.MAX_INSPECT_IMAGE_BYTES,
                            )?.let { bytes ->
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

    /** Adapts `SevenZFile` current-entry `read` to `InputStream`; callers bound reads to entry size. */
    private class SevenZEntryInputStream(private val sevenZ: SevenZFile) : InputStream() {
        override fun read(): Int {
            val one = ByteArray(1)
            val n = sevenZ.read(one, 0, 1)
            return if (n < 0) -1 else one[0].toInt() and 0xFF
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (len == 0) return 0
            return sevenZ.read(b, off, len)
        }
    }
}

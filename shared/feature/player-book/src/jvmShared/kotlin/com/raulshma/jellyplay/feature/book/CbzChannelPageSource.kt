package com.raulshma.jellyplay.feature.book

import com.raulshma.jellyplay.core.model.LocalChapterNameParser
import java.io.ByteArrayInputStream
import java.io.Closeable
import java.io.File
import java.io.InputStream
import java.nio.channels.SeekableByteChannel
import java.nio.file.Files
import java.nio.file.StandardOpenOption
import org.apache.commons.compress.archivers.zip.ZipArchiveEntry
import org.apache.commons.compress.archivers.zip.ZipFile

/**
 * Zero-copy CBZ [PageSource] over Apache Commons Compress [ZipFile] reading a
 * [SeekableByteChannel] (a SAF `FileChannel` or a fallback cache-file channel).
 * Page pixels are never decoded here — `readBytes` returns the stored entry
 * bytes and `openEntryStream` returns an independent in-memory stream for
 * header-only dimension probes.
 *
 * Commons Compress shares a single channel position across open streams from
 * one `ZipFile`, so every entry read runs inside `synchronized(lock)` and
 * `openEntryStream` hands out a detached `ByteArrayInputStream` — a probe or
 * prefetch never corrupts another thread's in-flight read.
 *
 * `close()` is idempotent and closes `ZipFile`, [channel] and every extra
 * [closeables] handle (e.g. `ParcelFileDescriptor.AutoCloseInputStream`, which
 * also releases the underlying `ParcelFileDescriptor`).
 */
internal class CbzChannelPageSource private constructor(
    private val zip: ZipFile,
    private val entries: List<ZipArchiveEntry>,
    private val comicInfoEntry: ZipArchiveEntry?,
    private val channel: SeekableByteChannel,
    private val closeables: List<Closeable>,
) : PageSource {

    private val lock = Any()

    @Volatile
    private var closed = false

    override val pageCount: Int get() = entries.size

    override val pageEntryNames: List<String> = entries.map { it.name }

    override fun readBytes(pageIndex: Int): ByteArray? {
        if (pageIndex !in entries.indices || closed) return null
        return readEntryBytesLocked(entries[pageIndex])
    }

    override fun openEntryStream(pageIndex: Int): InputStream? {
        if (pageIndex !in entries.indices || closed) return null
        val bytes = readEntryBytesLocked(entries[pageIndex]) ?: return null
        return ByteArrayInputStream(bytes)
    }

    override fun readHeaderBytes(pageIndex: Int, maxBytes: Int): ByteArray? {
        if (pageIndex !in entries.indices || maxBytes <= 0 || closed) return null
        return synchronized(lock) {
            if (closed) return@synchronized null
            runCatching {
                zip.getInputStream(entries[pageIndex]).use { stream -> stream.readUpToBytes(maxBytes) }
            }.getOrNull()
        }
    }

    override fun readComicInfoXml(): ByteArray? {
        val entry = comicInfoEntry ?: return null
        if (closed) return null
        if (entry.size > MAX_COMIC_INFO_BYTES) return null
        return readEntryBytesLocked(entry)
    }

    private fun readEntryBytesLocked(entry: ZipArchiveEntry): ByteArray? = synchronized(lock) {
        if (closed) return@synchronized null
        runCatching {
            zip.getInputStream(entry).use { stream -> stream.readBytes() }
        }.getOrNull()
    }

    override fun close() {
        synchronized(lock) {
            if (closed) return
            closed = true
            runCatching { zip.close() }
            runCatching { channel.close() }
            closeables.forEach { closeable -> runCatching { closeable.close() } }
        }
    }

    companion object {
        private const val MAX_COMIC_INFO_BYTES = 4L * 1024L * 1024L

        /**
         * Opens [channel] as a CBZ page source; returns null (closing [channel]
         * and [closeables]) when the channel is not a readable zip or holds no
         * image entries. [closeables] are closed on both failure and [close].
         */
        fun open(
            channel: SeekableByteChannel,
            closeables: List<Closeable> = emptyList(),
            imageExtensions: Set<String> = ComicArchiveDocument.IMAGE_EXTENSIONS,
        ): CbzChannelPageSource? {
            val allCloseables = closeables + listOf(Closeable { runCatching { channel.close() } })
            val zip = runCatching {
                ZipFile.builder().setSeekableByteChannel(channel).get()
            }.getOrElse {
                closeAll(allCloseables)
                return null
            }
            val entries = runCatching {
                zip.entries.asSequence()
                    .filter { !it.isDirectory }
                    .filter { ComicArchiveDocument.isImageEntry(it.name, imageExtensions) }
                    .sortedWith { a, b -> LocalChapterNameParser.naturalCompare(a.name, b.name) }
                    .toList()
            }.getOrElse {
                runCatching { zip.close() }
                closeAll(allCloseables)
                return null
            }
            if (entries.isEmpty()) {
                runCatching { zip.close() }
                closeAll(allCloseables)
                return null
            }
            val comicInfo = runCatching {
                zip.entries.asSequence().firstOrNull { !it.isDirectory && isRootComicInfoName(it.name) }
            }.getOrNull()
            return CbzChannelPageSource(zip, entries, comicInfo, channel, allCloseables)
        }

        /** Opens a local [file] over its own `FileChannel`. */
        fun open(
            file: File,
            imageExtensions: Set<String> = ComicArchiveDocument.IMAGE_EXTENSIONS,
        ): CbzChannelPageSource? {
            if (!file.isFile) return null
            val channel = runCatching {
                Files.newByteChannel(file.toPath(), StandardOpenOption.READ)
            }.getOrNull() ?: return null
            return open(channel, closeables = emptyList(), imageExtensions = imageExtensions)
        }

        private fun closeAll(closeables: List<Closeable>) {
            closeables.forEach { closeable -> runCatching { closeable.close() } }
        }
    }
}

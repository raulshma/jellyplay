package com.raulshma.jellyplay.feature.book

import com.raulshma.jellyplay.core.data.local.LocalTreeEntry
import com.raulshma.jellyplay.core.data.local.LocalTreeEnumerator
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.InputStream

/**
 * Zero-copy raw image folder page source over `java.io.File` (desktop local
 * folders, `file://` URIs and `jvmTest` fixtures). Non-recursive: only direct
 * child image files participate, sorted by natural digit-aware order, with a
 * case-insensitive sibling `ComicInfo.xml`. Page streams are fresh
 * `FileInputStream`s — `close()` holds no resources.
 */
internal class RawDirFilePageSource private constructor(
    private val entries: List<File>,
    private val comicInfoFile: File?,
) : PageSource {

    override val pageCount: Int get() = entries.size

    override val pageEntryNames: List<String> = entries.map { it.name }

    override fun readBytes(pageIndex: Int): ByteArray? {
        val file = entries.getOrNull(pageIndex) ?: return null
        return runCatching { if (file.isFile) file.readBytes() else null }.getOrNull()
    }

    override fun openEntryStream(pageIndex: Int): InputStream? {
        val file = entries.getOrNull(pageIndex) ?: return null
        return runCatching { if (file.isFile) FileInputStream(file) else null }.getOrNull()
    }

    override fun readComicInfoXml(): ByteArray? {
        val file = comicInfoFile ?: return null
        if (!file.isFile || file.length() > ArchiveExtractionCache.MAX_COMIC_INFO_BYTES) return null
        return runCatching { file.readBytes() }.getOrNull()
    }

    override fun close() = Unit

    companion object {
        fun open(
            dir: File,
            imageExtensions: Set<String> = ComicArchiveDocument.IMAGE_EXTENSIONS,
        ): RawDirFilePageSource? {
            if (!dir.isDirectory) return null
            val children = dir.listFiles() ?: return null
            val images = children
                .filter { it.isFile && ComicArchiveDocument.isImageEntry(it.name, imageExtensions) }
                .sortedWith { a, b ->
                    val c = ComicArchiveDocument.naturalCompare(a.name, b.name)
                    if (c != 0) c else a.name.compareTo(b.name)
                }
            if (images.isEmpty()) return null
            val comicInfo = children.firstOrNull { it.isFile && it.name.equals("ComicInfo.xml", ignoreCase = true) }
            return RawDirFilePageSource(images, comicInfo)
        }
    }
}

/**
 * Zero-copy raw image folder page source over SAF `LocalTreeEntry` children.
 * Pure, non-suspend state after construction: [create] filters + naturally
 * sorts pre-listed children, and [open] bridges a suspend [LocalTreeEnumerator]
 * listing. Each page read opens a fresh stream via [openStream] (typically
 * `contentResolver.openInputStream`) — never `runBlocking`, never cached bytes.
 */
internal class RawDirSafPageSource private constructor(
    private val entries: List<LocalTreeEntry>,
    private val comicInfoEntry: LocalTreeEntry?,
    private val openStream: (String) -> InputStream?,
) : PageSource {

    override val pageCount: Int get() = entries.size

    override val pageEntryNames: List<String> = entries.map { it.name }

    override fun readBytes(pageIndex: Int): ByteArray? {
        return runCatching {
            openEntryStream(pageIndex)?.use { stream -> stream.readBytes() }
        }.getOrNull()
    }

    override fun openEntryStream(pageIndex: Int): InputStream? {
        val entry = entries.getOrNull(pageIndex) ?: return null
        return runCatching { openStream(entry.documentUri) }.getOrNull()
    }

    override fun readComicInfoXml(): ByteArray? {
        val entry = comicInfoEntry ?: return null
        return runCatching {
            openStream(entry.documentUri)?.use { stream ->
                readUpTo(stream, ArchiveExtractionCache.MAX_COMIC_INFO_BYTES)
            }
        }.getOrNull()
    }

    override fun close() = Unit

    companion object {
        fun create(
            children: List<LocalTreeEntry>,
            openStream: (String) -> InputStream?,
            imageExtensions: Set<String> = ComicArchiveDocument.IMAGE_EXTENSIONS,
        ): RawDirSafPageSource? {
            val images = children
                .filter { !it.isDirectory && ComicArchiveDocument.isImageEntry(it.name, imageExtensions) }
                .sortedWith { a, b ->
                    val c = ComicArchiveDocument.naturalCompare(a.name, b.name)
                    if (c != 0) c else a.documentUri.compareTo(b.documentUri)
                }
            if (images.isEmpty()) return null
            val comicInfo = children.firstOrNull { !it.isDirectory && it.name.equals("ComicInfo.xml", ignoreCase = true) }
            return RawDirSafPageSource(images, comicInfo, openStream)
        }

        suspend fun open(
            treeEnumerator: LocalTreeEnumerator,
            treeUri: String,
            dirUri: String,
            openStream: (String) -> InputStream?,
            imageExtensions: Set<String> = ComicArchiveDocument.IMAGE_EXTENSIONS,
        ): RawDirSafPageSource? {
            val children = treeEnumerator.listChildren(treeUri, dirUri) ?: return null
            return create(children, openStream, imageExtensions)
        }

        private fun readUpTo(stream: InputStream, maxBytes: Long): ByteArray? {
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(8192)
            var total = 0L
            while (true) {
                val read = stream.read(buffer)
                if (read < 0) break
                total += read
                if (total > maxBytes) return null
                out.write(buffer, 0, read)
            }
            return out.toByteArray()
        }
    }
}

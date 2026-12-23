package com.raulshma.jellyplay.core.data.local

import com.raulshma.jellyplay.core.model.LocalEntryFormat
import com.raulshma.jellyplay.core.model.LocalRootStatus

/** One SAF child row (or fake-tree node) under a parent directory. */
data class LocalTreeEntry(
    val documentUri: String,
    /** Relative path supplied by the enumerator; scanner derives canonical paths from tree position. */
    val relativePath: String,
    val name: String,
    val isDirectory: Boolean,
    val sizeBytes: Long,
    val lastModifiedMs: Long,
)

/**
 * SAF tree listing seam (implemented in `androidMain` by `SafTreeEnumerator`
 * over `DocumentsContract.buildChildDocumentsUriUsingTree`). [listChildren]
 * returns `null` on I/O failure / inaccessible document (distinct from an
 * empty list for a readable but empty directory).
 */
interface LocalTreeEnumerator {
    suspend fun listChildren(treeUri: String, parentUri: String): List<LocalTreeEntry>?

    suspend fun isAccessible(treeUri: String): LocalRootStatus
}

/** Reads bounded file bytes (`cover.*`, `ComicInfo.xml`, raw-dir page 0) from a document URI. */
interface LocalFileOpener {
    suspend fun readBytes(uri: String, maxBytes: Int): ByteArray?
}

/** Result of inspecting an archive without decoding page bitmaps into UI images. */
class ArchiveMetadata(
    val comicInfoXml: ByteArray?,
    val pageCount: Int,
    val firstPageBytes: ByteArray?,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is ArchiveMetadata) return false
        return comicInfoXml.contentEquals(other.comicInfoXml) &&
            pageCount == other.pageCount &&
            firstPageBytes.contentEquals(other.firstPageBytes)
    }

    override fun hashCode(): Int {
        var result = comicInfoXml.contentHashCode()
        result = 31 * result + pageCount
        result = 31 * result + firstPageBytes.contentHashCode()
        return result
    }
}

/**
 * Implemented by `player-book` (the sole owner of `commons-compress` in Phase 1)
 * so `core:data` never opens comic archives itself.
 */
interface LocalArchiveMetadataReader {
    suspend fun inspect(uri: String, format: LocalEntryFormat): ArchiveMetadata?
}

/**
 * App-cache cover thumbnail store (`<cacheDir>/local-covers/<seriesId>.webp`,
 * WebP ≤ 600px, atomic `.tmp` → rename). [storeCover] returns the cover cache
 * key (`<seriesId>.webp`) on success or `null` on failure.
 */
interface LocalCoverCache {
    suspend fun storeCover(seriesId: String, fingerprint: String, rawBytes: ByteArray): String?

    suspend fun deleteCover(seriesId: String)

    suspend fun clearAll()

    suspend fun cacheSizeBytes(): Long

    /** Absolute file path for a [storeCover]-returned cache key, when resolvable by the platform. */
    fun coverFilePath(coverCacheKey: String): String? = null

    /** True when the cover file for [coverCacheKey] still exists on disk (optimistic default). */
    suspend fun coverExists(coverCacheKey: String): Boolean = true
}

/** App-cache extracted-chapter store for sequential/solid CBT & CB7 archives (ADR-0027 D4). */
interface LocalArchiveExtractionCacheControl {
    suspend fun clearAll()
    suspend fun cacheSizeBytes(): Long
}

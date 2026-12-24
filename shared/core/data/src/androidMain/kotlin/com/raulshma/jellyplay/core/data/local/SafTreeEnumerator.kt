package com.raulshma.jellyplay.core.data.local

import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.provider.DocumentsContract
import com.raulshma.jellyplay.core.model.LocalRootStatus
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

/**
 * SAF tree listing over `DocumentsContract` (ADR-0027 §3.3 rule 1).
 *
 * - Uses only `contentResolver` queries — never `MANAGE_EXTERNAL_STORAGE` and
 *   never raw `java.io.File` paths on `content://` URIs.
 * - Queries an explicit 5-column projection (never `null` projection) so
 *   misbehaving document providers that choke on wide projections stay safe.
 * - Returns `null` from [listChildren] on `SecurityException` / I/O failure
 *   (distinct from an empty list for a readable empty directory), so the
 *   scanner can tell "root went away" apart from "root is now empty".
 * - Uses `getDocumentId` / path-segment extraction rather than trusting
 *   `DocumentsContract.isTreeUri` (which is also true for
 *   `/tree/<id>/document/<docId>` URIs).
 */
class SafTreeEnumerator(
    private val context: Context,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : LocalTreeEnumerator {

    override suspend fun listChildren(treeUri: String, parentUri: String): List<LocalTreeEntry>? =
        withContext(ioDispatcher) { queryChildren(treeUri, parentUri) }

    override suspend fun isAccessible(treeUri: String): LocalRootStatus =
        withContext(ioDispatcher) { probeAccessibility(treeUri) }

    private fun probeAccessibility(treeUri: String): LocalRootStatus {
        val uri = runCatching { Uri.parse(treeUri) }.getOrNull() ?: return LocalRootStatus.UNAVAILABLE
        val persisted = runCatching { context.contentResolver.persistedUriPermissions }.getOrNull()
        if (!persisted.isNullOrEmpty()) {
            val granted = persisted.any { perm ->
                perm.isReadPermission && (perm.uri.toString() == treeUri || perm.uri == uri)
            }
            if (!granted) return LocalRootStatus.PERMISSION_REVOKED
        }
        val parentDocId = documentIdOf(uri) ?: return LocalRootStatus.UNAVAILABLE
        val childrenUri = try {
            DocumentsContract.buildChildDocumentsUriUsingTree(uri, parentDocId)
        } catch (_: IllegalArgumentException) {
            return LocalRootStatus.UNAVAILABLE
        } catch (_: SecurityException) {
            return LocalRootStatus.PERMISSION_REVOKED
        }
        return try {
            val cursor = context.contentResolver.query(childrenUri, PROJECTION, null, null, null)
                ?: return LocalRootStatus.UNAVAILABLE
            cursor.close()
            LocalRootStatus.AVAILABLE
        } catch (_: SecurityException) {
            LocalRootStatus.PERMISSION_REVOKED
        } catch (_: Exception) {
            LocalRootStatus.UNAVAILABLE
        }
    }

    private fun queryChildren(treeUri: String, parentUri: String): List<LocalTreeEntry>? = runCatching {
        val tree = Uri.parse(treeUri)
        val parent = Uri.parse(parentUri)
        val parentDocId = documentIdOf(parent) ?: return@runCatching null
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(tree, parentDocId)
        val cursor: Cursor = context.contentResolver.query(childrenUri, PROJECTION, null, null, null)
            ?: return@runCatching null
        cursor.use { c ->
            val idIdx = c.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
            val nameIdx = c.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
            val mimeIdx = c.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
            val sizeIdx = c.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
            val modifiedIdx = c.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)
            val out = ArrayList<LocalTreeEntry>(c.count.coerceAtLeast(0))
            while (c.moveToNext()) {
                val docId = c.getString(idIdx) ?: continue
                val name = if (nameIdx >= 0 && !c.isNull(nameIdx)) c.getString(nameIdx) else null
                if (name.isNullOrEmpty()) continue
                val mime = if (mimeIdx >= 0 && !c.isNull(mimeIdx)) c.getString(mimeIdx) else null
                val size = if (sizeIdx >= 0 && !c.isNull(sizeIdx)) c.getLong(sizeIdx) else 0L
                val modified = if (modifiedIdx >= 0 && !c.isNull(modifiedIdx)) c.getLong(modifiedIdx) else 0L
                val docUri = DocumentsContract.buildDocumentUriUsingTree(tree, docId).toString()
                out += LocalTreeEntry(
                    documentUri = docUri,
                    relativePath = name,
                    name = name,
                    isDirectory = mime == DocumentsContract.Document.MIME_TYPE_DIR,
                    sizeBytes = size.coerceAtLeast(0L),
                    lastModifiedMs = modified,
                )
            }
            out
        }
    }.getOrNull()

    private fun documentIdOf(uri: Uri): String? {
        val segments = uri.pathSegments
        if (segments.size >= 4 && segments[0] == "tree" && segments[2] == "document") {
            return segments[3]
        }
        if (segments.size >= 2 && segments[0] == "document") {
            return segments[1]
        }
        if (segments.size >= 2 && segments[0] == "tree") {
            return segments[1]
        }
        return runCatching { DocumentsContract.getDocumentId(uri) }.getOrNull()
    }

    private companion object {
        val PROJECTION = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED,
        )
    }
}

/**
 * SAF `LocalFileOpener` reading bounded bytes over `contentResolver` (minSdk 28
 * safe — manual buffer loop, never `InputStream.readNBytes` which is API 33).
 */
class SafLocalFileOpener(
    private val context: Context,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : LocalFileOpener {

    override suspend fun readBytes(uri: String, maxBytes: Int): ByteArray? =
        withContext(ioDispatcher) { readBounded(uri, maxBytes) }

    private fun readBounded(uri: String, maxBytes: Int): ByteArray? {
        if (maxBytes <= 0) return null
        val parsed = runCatching { Uri.parse(uri) }.getOrNull() ?: return null
        return runCatching {
            context.contentResolver.openInputStream(parsed)?.use { input ->
                val out = ByteArrayOutputStream(minOf(maxBytes, DEFAULT_BUFFER_SIZE * 2))
                val buffer = ByteArray(8192)
                var total = 0
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    total += read
                    if (total > maxBytes) return@runCatching null
                    out.write(buffer, 0, read)
                }
                out.toByteArray()
            }
        }.getOrNull()
    }
}

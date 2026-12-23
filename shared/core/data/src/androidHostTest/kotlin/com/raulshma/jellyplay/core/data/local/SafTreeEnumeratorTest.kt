package com.raulshma.jellyplay.core.data.local

import android.app.Application
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.database.Cursor
import android.database.MatrixCursor
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.DocumentsContract
import androidx.test.core.app.ApplicationProvider
import com.raulshma.jellyplay.core.model.LocalRootStatus
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.function.Supplier
import kotlinx.coroutines.test.runTest
import org.junit.After
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowContentResolver

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class SafTreeEnumeratorTest {

    private lateinit var context: Context
    private lateinit var provider: FakeDocumentsProvider
    private lateinit var enumerator: SafTreeEnumerator

    private class FakeDocumentsProvider : ContentProvider() {
        var handler: (Uri, Array<out String>?) -> Cursor? = { _, _ -> null }
        val queries = mutableListOf<Pair<Uri, List<String>?>>()

        override fun onCreate(): Boolean = true

        override fun getType(uri: Uri): String? = null

        override fun query(
            uri: Uri,
            projection: Array<out String>?,
            selection: String?,
            selectionArgs: Array<out String>?,
            sortOrder: String?,
        ): Cursor? {
            queries += uri to projection?.toList()
            return handler(uri, projection)
        }

        override fun insert(uri: Uri, values: ContentValues?): Uri? = null

        override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0

        override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0
    }

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        clearPersistedPermissions()
        provider = FakeDocumentsProvider()
        ShadowContentResolver.registerProviderInternal(AUTHORITY, provider)
        enumerator = SafTreeEnumerator(context)
    }

    @After
    fun teardown() {
        clearPersistedPermissions()
    }

    private fun clearPersistedPermissions() {
        context.contentResolver.persistedUriPermissions.forEach { perm ->
            context.contentResolver.releasePersistableUriPermission(
                perm.uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
            )
        }
    }

    private fun row(docId: String, name: String?, mime: String, size: Long?, mtime: Long?): Array<Any?> {
        val values = arrayOf<Any?>(docId, name, mime, size, mtime)
        return values
    }

    private val fiveColumns = arrayOf(
        DocumentsContract.Document.COLUMN_DOCUMENT_ID,
        DocumentsContract.Document.COLUMN_DISPLAY_NAME,
        DocumentsContract.Document.COLUMN_MIME_TYPE,
        DocumentsContract.Document.COLUMN_SIZE,
        DocumentsContract.Document.COLUMN_LAST_MODIFIED,
    )

    @Test
    fun `listChildren uses explicit 5-column projection and maps nested tree document uris`() = runTest {
        val treeUri = DocumentsContract.buildTreeDocumentUri(AUTHORITY, ROOT_DOC_ID)
        val rootChildrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, ROOT_DOC_ID)
        val subDocId = "$ROOT_DOC_ID/Sub"
        val subChildrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, subDocId)

        provider.handler = { uri, _ ->
            when (uri) {
                rootChildrenUri -> MatrixCursor(fiveColumns).apply {
                    addRow(row(subDocId, "Sub", DocumentsContract.Document.MIME_TYPE_DIR, null, null))
                    addRow(row("$ROOT_DOC_ID/01.cbz", "01.cbz", "application/octet-stream", 2048L, 123_456L))
                }
                subChildrenUri -> MatrixCursor(fiveColumns).apply {
                    addRow(row("$subDocId/inner.cbz", "inner.cbz", "application/zip", 99L, 777L))
                }
                else -> null
            }
        }

        val top = enumerator.listChildren(treeUri.toString(), treeUri.toString())!!
        assertEquals(2, top.size)
        val dirEntry = top[0]
        assertTrue(dirEntry.isDirectory)
        assertEquals("Sub", dirEntry.name)
        assertEquals("Sub", dirEntry.relativePath)
        assertEquals(0L, dirEntry.sizeBytes)
        assertEquals(0L, dirEntry.lastModifiedMs)

        val cbzEntry = top[1]
        assertFalse(cbzEntry.isDirectory)
        assertEquals(2048L, cbzEntry.sizeBytes)
        assertEquals(123_456L, cbzEntry.lastModifiedMs)

        val expectedDirUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, subDocId).toString()
        assertEquals(expectedDirUri, dirEntry.documentUri)
        val segments = Uri.parse(dirEntry.documentUri).pathSegments
        assertEquals("tree", segments[0])
        assertEquals("document", segments[2])

        assertEquals(listOf(fiveColumns.toList()), provider.queries.map { it.second })

        // Feeding back the child documentUri (which isTreeUri() == true) lists the subfolder, not the root.
        val inner = enumerator.listChildren(treeUri.toString(), dirEntry.documentUri)!!
        assertEquals(1, inner.size)
        assertEquals("inner.cbz", inner.single().name)
        assertEquals(subChildrenUri.toString(), provider.queries.last().first.toString())
    }

    @Test
    fun `listChildren distinguishes failure null from empty directory and skips blank names`() = runTest {
        val treeUri = DocumentsContract.buildTreeDocumentUri(AUTHORITY, ROOT_DOC_ID)
        val treeUriString = treeUri.toString()

        provider.handler = { _, _ -> throw SecurityException("denied") }
        assertNull(enumerator.listChildren(treeUriString, treeUriString))

        provider.handler = { _, _ -> null }
        assertNull(enumerator.listChildren(treeUriString, treeUriString))

        provider.handler = { _, _ -> MatrixCursor(fiveColumns) }
        assertTrue(enumerator.listChildren(treeUriString, treeUriString)!!.isEmpty())

        provider.handler = { _, _ ->
            MatrixCursor(fiveColumns).apply {
                addRow(row("$ROOT_DOC_ID/ok.cbz", "ok.cbz", "application/zip", -5L, 10L))
                addRow(row("$ROOT_DOC_ID/noname", null, "application/zip", 10L, 10L))
            }
        }
        val filtered = enumerator.listChildren(treeUriString, treeUriString)!!
        assertEquals(1, filtered.size)
        assertEquals("ok.cbz", filtered.single().name)
        assertEquals(0L, filtered.single().sizeBytes, "negative provider size clamped to 0")
    }

    @Test
    fun `isAccessible honors persisted read grants provider security errors and unavailable providers`() = runTest {
        val treeUri = DocumentsContract.buildTreeDocumentUri(AUTHORITY, ROOT_DOC_ID)
        val treeUriString = treeUri.toString()

        // No persisted permissions at all, readable root cursor -> AVAILABLE.
        provider.handler = { _, _ -> MatrixCursor(fiveColumns) }
        assertEquals(LocalRootStatus.AVAILABLE, enumerator.isAccessible(treeUriString))

        context.contentResolver.takePersistableUriPermission(treeUri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        assertEquals(LocalRootStatus.AVAILABLE, enumerator.isAccessible(treeUriString))

        // Persisted grants exist, but none for this tree -> PERMISSION_REVOKED without even needing query to succeed.
        val otherTree = DocumentsContract.buildTreeDocumentUri(AUTHORITY, "primary:Other")
        context.contentResolver.releasePersistableUriPermission(treeUri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        context.contentResolver.takePersistableUriPermission(otherTree, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        assertEquals(LocalRootStatus.PERMISSION_REVOKED, enumerator.isAccessible(treeUriString))

        context.contentResolver.takePersistableUriPermission(treeUri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        provider.handler = { _, _ -> throw SecurityException("grant revoked") }
        assertEquals(LocalRootStatus.PERMISSION_REVOKED, enumerator.isAccessible(treeUriString))

        provider.handler = { _, _ -> null }
        assertEquals(LocalRootStatus.UNAVAILABLE, enumerator.isAccessible(treeUriString))
    }

    @Test
    fun `SafLocalFileOpener reads bounded content and file streams and rejects oversize`() = runTest {
        val opener = SafLocalFileOpener(context)
        val payload = ByteArray(20_000) { (it % 251).toByte() }
        val contentUri = Uri.parse("content://com.example.unregistered.test/doc/1")
        shadowOf(context.contentResolver).registerInputStreamSupplier(contentUri, Supplier { ByteArrayInputStream(payload) })

        val readFull = opener.readBytes(contentUri.toString(), payload.size)
        assertNotNull(readFull)
        assertTrue(payload.contentEquals(readFull!!))

        assertNull(opener.readBytes(contentUri.toString(), payload.size - 1), "exceeding maxBytes returns null rather than truncating silently")
        assertNull(opener.readBytes(contentUri.toString(), 0))

        val tempFile = File(context.cacheDir, "saf-opener-test-${System.nanoTime()}.bin").apply {
            writeBytes(payload)
            deleteOnExit()
        }
        val fileUri = Uri.fromFile(tempFile).toString()
        val readFile = opener.readBytes(fileUri, payload.size + 100)
        assertTrue(payload.contentEquals(readFile!!))
        assertNull(opener.readBytes(Uri.fromFile(File(context.cacheDir, "does-not-exist.bin")).toString(), 1024))
        tempFile.delete()
    }

    @Test
    fun `AndroidLocalCoverCache writes downscaled webp atomically and manages cache lifecycle`() = runTest {
        val coverCache = AndroidLocalCoverCache(context)
        coverCache.clearAll()

        val source = Bitmap.createBitmap(1200, 800, Bitmap.Config.ARGB_8888)
        val pngOut = ByteArrayOutputStream()
        assertTrue(source.compress(Bitmap.CompressFormat.PNG, 100, pngOut))
        source.recycle()

        val key = coverCache.storeCover("series-1", "fp-1", pngOut.toByteArray())
        assertEquals("series-1.webp", key)

        val path = coverCache.coverFilePath(key!!)
        assertNotNull(path)
        val coverFile = File(path!!)
        assertTrue(coverFile.exists())
        assertFalse(File(coverFile.parentFile, "series-1.webp.tmp").exists(), "temp file must be promoted, never left behind")

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(coverFile.absolutePath, bounds)
        assertTrue(maxOf(bounds.outWidth, bounds.outHeight) in 1..600, "cover max edge must be <= 600 (got ${bounds.outWidth}x${bounds.outHeight})")
        assertEquals(600, bounds.outWidth)
        assertEquals(400, bounds.outHeight)

        val sizeAfterFirst = coverCache.cacheSizeBytes()
        assertTrue(sizeAfterFirst > 0L)
        assertEquals(coverFile.length(), sizeAfterFirst)

        assertNull(coverCache.coverFilePath("../outside.webp"))
        assertNull(coverCache.coverFilePath("sub/dir.webp"))
        assertNull(coverCache.storeCover("  ", "fp", pngOut.toByteArray()))

        // Small source images are not upscaled.
        val smallSource = Bitmap.createBitmap(320, 200, Bitmap.Config.ARGB_8888)
        val smallOut = ByteArrayOutputStream()
        smallSource.compress(Bitmap.CompressFormat.PNG, 100, smallOut)
        smallSource.recycle()
        val smallKey = coverCache.storeCover("series-small", "fp-small", smallOut.toByteArray())
        val smallBounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(coverCache.coverFilePath(smallKey!!)!!, smallBounds)
        assertEquals(320, smallBounds.outWidth)
        assertEquals(200, smallBounds.outHeight)

        coverCache.deleteCover("series-1")
        assertFalse(coverFile.exists())
        assertTrue(coverCache.cacheSizeBytes() < sizeAfterFirst)

        coverCache.clearAll()
        assertEquals(0L, coverCache.cacheSizeBytes())
    }

    private companion object {
        const val AUTHORITY = "com.android.externalstorage.documents"
        const val ROOT_DOC_ID = "primary:Manga"
    }
}

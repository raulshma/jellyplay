package com.raulshma.jellyplay.feature.book

import android.app.Application
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.pm.ProviderInfo
import android.database.Cursor
import android.database.MatrixCursor
import android.graphics.Bitmap
import android.net.Uri
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.content.res.AssetFileDescriptor
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import androidx.test.core.app.ApplicationProvider
import com.raulshma.jellyplay.core.model.LocalRootStatus
import com.raulshma.jellyplay.core.data.local.LocalTreeEntry
import com.raulshma.jellyplay.core.data.local.LocalTreeEnumerator
import com.raulshma.jellyplay.core.model.LocalChapter
import com.raulshma.jellyplay.core.model.LocalEntryFormat
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Random
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.apache.commons.compress.archivers.sevenz.SevenZArchiveEntry
import org.apache.commons.compress.archivers.sevenz.SevenZMethod
import org.apache.commons.compress.archivers.sevenz.SevenZOutputFile
import org.apache.commons.compress.archivers.tar.TarArchiveEntry
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowContentResolver

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class AndroidSafArchiveOpenerTest {

    private lateinit var context: Context
    private lateinit var provider: FakeSafProvider
    private lateinit var opener: AndroidSafArchiveOpener

    private class FakeSafProvider(private val appContext: Context) : ContentProvider() {
        var fileForUri: (Uri) -> File? = { null }

        /**
         * For URIs in this set, the FIRST descriptor opened for that URI is a
         * 0-byte file (`channel.size() == 0L` → non-seekable branch) and every
         * subsequent open for that URI serves [fileForUri]'s real bytes.
         */
        val nonSeekableFirstOpenUris = mutableSetOf<Uri>()

        /**
         * For URIs in this set every open returns a bounded [AssetFileDescriptor]
         * (`length >= 0`, like a compressed APK asset): `ContentResolver.openFileDescriptor`
         * rejects bounded assets ("Not a whole file") so the fd probe fails on EVERY
         * open, while `openInputStream` still streams the full current [fileForUri] bytes.
         */
        val nonSeekableUris = mutableSetOf<Uri>()
        var sizeAndModifiedForUri: (Uri) -> Pair<Long, Long>? = { null }
        val openCounts = mutableMapOf<Uri, Int>()
        val openedUris = mutableListOf<Uri>()
        /** Test hook invoked inside [openPfd] before the descriptor is built. */
        var onOpenPfd: (Uri) -> Unit = {}
        private var emptyFile: File? = null

        override fun onCreate(): Boolean = true

        override fun getType(uri: Uri): String? = null

        override fun query(
            uri: Uri,
            projection: Array<out String>?,
            selection: String?,
            selectionArgs: Array<out String>?,
            sortOrder: String?,
        ): Cursor? {
            val sm = sizeAndModifiedForUri(uri) ?: return null
            val cols = projection?.toList()
                ?: listOf(OpenableColumns.SIZE, DocumentsContract.Document.COLUMN_LAST_MODIFIED)
            val cursor = MatrixCursor(cols.toTypedArray())
            cursor.addRow(
                cols.map { col ->
                    when (col) {
                        OpenableColumns.SIZE -> sm.first
                        DocumentsContract.Document.COLUMN_LAST_MODIFIED -> sm.second
                        else -> null
                    }
                },
            )
            return cursor
        }

        override fun insert(uri: Uri, values: ContentValues?): Uri? = null

        override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0

        override fun update(
            uri: Uri,
            values: ContentValues?,
            selection: String?,
            selectionArgs: Array<out String>?,
        ): Int = 0

        override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor? = openPfd(uri)

        override fun openFile(uri: Uri, mode: String, signal: CancellationSignal?): ParcelFileDescriptor? =
            openPfd(uri)

        override fun openAssetFile(uri: Uri, mode: String): AssetFileDescriptor? =
            openAfd(uri)

        override fun openAssetFile(
            uri: Uri,
            mode: String,
            signal: CancellationSignal?,
        ): AssetFileDescriptor? =
            openAfd(uri)

        private fun openAfd(uri: Uri): AssetFileDescriptor? {
            val pfd = openPfd(uri) ?: return null
            val length = if (uri in nonSeekableUris) {
                val size = pfd.statSize
                if (size <= 0L) {
                    pfd.close()
                    return null
                }
                size
            } else {
                AssetFileDescriptor.UNKNOWN_LENGTH
            }
            return AssetFileDescriptor(pfd, 0L, length)
        }

        private fun openPfd(uri: Uri): ParcelFileDescriptor? {
            val count = (openCounts[uri] ?: 0) + 1
            openCounts[uri] = count
            openedUris += uri
            onOpenPfd(uri)
            val target: File? = if (uri in nonSeekableFirstOpenUris && count == 1) {
                emptyProbeFile()
            } else {
                fileForUri(uri)
            }
            val file = target ?: return null
            return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
        }

        private fun emptyProbeFile(): File =
            emptyFile ?: File(appContext.cacheDir, "empty-probe-${System.nanoTime()}.bin").also { f ->
                f.writeBytes(ByteArray(0))
                f.deleteOnExit()
                emptyFile = f
            }
    }

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        fallbackDir().deleteRecursively()
        defaultExtractionDir().deleteRecursively()
        provider = FakeSafProvider(context)
        ShadowContentResolver.registerProviderInternal(AUTHORITY, provider)
        provider.attachInfo(
            context,
            ProviderInfo().apply {
                authority = AUTHORITY
                exported = false
            },
        )
        opener = AndroidSafArchiveOpener(context, ioDispatcher = Dispatchers.IO)
    }

    @After
    fun tearDown() {
        fallbackDir().deleteRecursively()
        defaultExtractionDir().deleteRecursively()
    }

    private fun fallbackDir() = File(context.cacheDir, "local-saf-fallback")

    private fun defaultExtractionDir() = File(context.cacheDir, "local-archive-extract")

    private fun newExtractionCache(): ArchiveExtractionCache =
        ArchiveExtractionCache(File(context.cacheDir, "test-extract-${System.nanoTime()}"))

    private fun fallbackFiles(): List<File> =
        fallbackDir().listFiles()?.filter { it.isFile } ?: emptyList()

    private fun pngBytes(color: Int, width: Int = 16, height: Int = 24): ByteArray {
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(color)
        val out = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
        bmp.recycle()
        return out.toByteArray()
    }

    private fun writeZip(file: File, entries: List<Pair<String, ByteArray>>): File {
        ZipOutputStream(file.outputStream().buffered()).use { zip ->
            for ((name, bytes) in entries) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(bytes)
                zip.closeEntry()
            }
        }
        return file
    }

    private fun tempCbz(name: String = "book.cbz"): File {
        val file = File(context.cacheDir, "fixture-${System.nanoTime()}-$name")
        file.deleteOnExit()
        return file
    }

    private fun chapter(
        uri: String,
        format: LocalEntryFormat,
        sizeBytes: Long = 0L,
        id: String = "ch-1",
    ): LocalChapter = LocalChapter(
        id = id,
        seriesId = "series-1",
        relativePath = "Series/$id",
        documentUri = uri,
        format = format,
        rawFileName = "$id.${format.extension ?: "dir"}",
        displayTitle = "Chapter $id",
        sizeBytes = sizeBytes,
    )

    @Test
    fun `local file CBZ opens via zero-copy and renders real pages`() = runTest {
        val p0 = pngBytes(0xFF0000.toInt())
        val p1 = pngBytes(0x0000FF)
        val cbz = writeZip(
            tempCbz(),
            listOf("10.png" to p1, "2.png" to p0, "notes.txt" to byteArrayOf(1)),
        )

        val doc = assertNotNull(opener.openLocal(chapter(cbz.absolutePath, LocalEntryFormat.CBZ, cbz.length())))

        assertEquals(2, doc.pageCount)
        assertNotNull(doc.renderPage(0, 200))
        assertNotNull(doc.renderPage(1, 200))
        doc.close()
        doc.close()
        assertNull(doc.renderPage(0, 200))
        assertTrue(fallbackFiles().isEmpty(), "local files must never be copied into fallback cache")
    }

    @Test
    fun `seekable SAF content URI opens CBZ zero-copy without fallback copy`() = runTest {
        val cbz = writeZip(
            tempCbz(),
            listOf("10.jpg" to pngBytes(0x0000FF), "2.jpg" to pngBytes(0x00FF00)),
        )
        provider.fileForUri = { uri -> if (uri.authority == AUTHORITY) cbz else null }
        val uri = "content://$AUTHORITY/comics/book.cbz"
        val ch = chapter(uri, LocalEntryFormat.CBZ, cbz.length())

        val doc = assertNotNull(opener.openCbz(ch))
        try {
            assertEquals(2, doc.pageCount)
            assertEquals(listOf("2.jpg", "10.jpg"), doc.pageEntryNames)
            assertNotNull(doc.renderPage(0, 200))
        } finally {
            doc.close()
        }
        assertTrue(fallbackFiles().isEmpty(), "seekable SAF fd must open zero-copy without cache materialization")
        assertTrue(provider.openedUris.isNotEmpty())
    }

    @Test
    fun `inspect returns root ComicInfo page count and page zero bytes and skips non archives`() = runTest {
        val page0 = pngBytes(0x112233)
        val page1 = pngBytes(0x445566)
        val rootXml = "<ComicInfo><Series>Root Manga</Series></ComicInfo>".toByteArray()
        val cbz = writeZip(
            tempCbz(),
            listOf(
                "10.png" to page1,
                "sub/ComicInfo.xml" to "<ComicInfo><Series>Wrong</Series></ComicInfo>".toByteArray(),
                "comicinfo.xml" to rootXml,
                "2.png" to page0,
            ),
        )
        provider.fileForUri = { uri -> if (uri.authority == AUTHORITY) cbz else null }
        val uri = "content://$AUTHORITY/comics/inspect.cbz"

        val meta = assertNotNull(opener.inspect(uri, LocalEntryFormat.CBZ))

        assertEquals(2, meta.pageCount)
        assertEquals("Root Manga", String(meta.comicInfoXml!!).let { it.substringAfter("<Series>").substringBefore("</Series>") })
        assertTrue(meta.firstPageBytes!!.contentEquals(page0), "page 0 must be natural-sorted 2.png, not 10.png")
        assertTrue(fallbackFiles().isEmpty(), "seekable inspect must not materialize cache copy")

        assertNull(opener.inspect(uri, LocalEntryFormat.CB7))
        assertNull(opener.inspect(uri, LocalEntryFormat.CBT))
        assertNull(opener.inspect(uri, LocalEntryFormat.PDF))
        assertNull(opener.inspect(uri, LocalEntryFormat.RAW_DIR))
    }

    @Test
    fun `non-seekable SAF fd materializes once into fallback cache and reuses cache on reopen`() = runTest {
        val cbz = writeZip(
            tempCbz(),
            listOf("1.png" to pngBytes(0xAA0000), "2.png" to pngBytes(0x00AA00)),
        )
        provider.fileForUri = { uri -> if (uri.authority == AUTHORITY) cbz else null }
        val uri = "content://$AUTHORITY/comics/nonseek.cbz"
        provider.nonSeekableFirstOpenUris += Uri.parse(uri)
        val ch = chapter(uri, LocalEntryFormat.CBZ, cbz.length())

        val doc1 = assertNotNull(opener.openCbz(ch))
        assertEquals(2, doc1.pageCount)
        assertNotNull(doc1.renderPage(1, 200))
        doc1.close()

        val filesAfterFirst = fallbackFiles()
        assertEquals(1, filesAfterFirst.size, "fallback copy must land as a single promoted file")
        assertEquals(cbz.length(), filesAfterFirst.single().length())
        assertTrue(filesAfterFirst.single().extension == "cbz")

        // Reopen must not create a duplicate cache file or leave temp files behind.
        val openCountBefore = provider.openedUris.size
        val doc2 = assertNotNull(opener.openCbz(ch))
        assertEquals(2, doc2.pageCount)
        doc2.close()

        assertEquals(1, fallbackFiles().size, "cache hit must not create a duplicate cache file")
        assertTrue(fallbackFiles().none { it.name.endsWith(".tmp") }, "no leftover temp files")
        assertTrue(provider.openedUris.size >= openCountBefore)
    }

    @Test
    fun `corrupt CBZ returns null for both seekable and non-seekable sources`() = runTest {
        val corrupt = File(context.cacheDir, "corrupt-${System.nanoTime()}.cbz")
        corrupt.writeBytes(ByteArray(2048) { 0x55 })
        corrupt.deleteOnExit()
        provider.fileForUri = { uri -> if (uri.authority == AUTHORITY) corrupt else null }

        val seekableUri = "content://$AUTHORITY/comics/corrupt-seek.cbz"
        assertNull(opener.openCbz(chapter(seekableUri, LocalEntryFormat.CBZ, corrupt.length())))
        assertTrue(fallbackFiles().isEmpty(), "corrupt seekable zip must not write fallback copy")
        assertNull(opener.inspect(seekableUri, LocalEntryFormat.CBZ))

        val nonSeekUri = "content://$AUTHORITY/comics/corrupt-nonseek.cbz"
        provider.nonSeekableFirstOpenUris += Uri.parse(nonSeekUri)
        assertNull(opener.openCbz(chapter(nonSeekUri, LocalEntryFormat.CBZ, corrupt.length())))
    }

    private fun writeCb7(file: File, entries: List<Pair<String, ByteArray>>): File {
        SevenZOutputFile(file).use { sz ->
            sz.setContentCompression(SevenZMethod.LZMA2)
            for ((name, bytes) in entries) {
                val entry = SevenZArchiveEntry()
                entry.name = name
                entry.size = bytes.size.toLong()
                sz.putArchiveEntry(entry)
                if (bytes.isNotEmpty()) sz.write(bytes)
                sz.closeArchiveEntry()
            }
            sz.finish()
        }
        return file
    }

    private fun writeTar(file: File, entries: List<Pair<String, ByteArray>>): File {
        TarArchiveOutputStream(file.outputStream().buffered()).use { tar ->
            for ((name, bytes) in entries) {
                val entry = TarArchiveEntry(name)
                entry.size = bytes.size.toLong()
                tar.putArchiveEntry(entry)
                if (bytes.isNotEmpty()) tar.write(bytes)
                tar.closeArchiveEntry()
            }
            tar.finish()
        }
        return file
    }

    @Test
    fun `local CB7 inspect peeks without disk writes then openLocal extracts and warm inspect reuses`() = runTest {
        val p0 = pngBytes(0x112233)
        val p1 = pngBytes(0x445566)
        val rootXml = "<ComicInfo><Series>Local CB7</Series></ComicInfo>".toByteArray()
        val cb7 = writeCb7(
            tempCbz("local.cb7"),
            listOf("10.png" to p1, "sub/ComicInfo.xml" to "<ComicInfo/>".toByteArray(), "ComicInfo.xml" to rootXml, "2.png" to p0),
        )
        val cache = newExtractionCache()
        try {
            val localOpener = AndroidSafArchiveOpener(
                context = context,
                ioDispatcher = Dispatchers.IO,
                extractionCache = cache,
            )
            val uri = cb7.absolutePath

            val meta = assertNotNull(localOpener.inspect(uri, LocalEntryFormat.CB7))
            assertEquals(2, meta.pageCount)
            assertTrue(p0.contentEquals(meta.firstPageBytes))
            assertTrue(rootXml.contentEquals(meta.comicInfoXml))
            assertEquals(0L, cache.cacheSizeBytesBlocking(), "cold inspect must not extract pages to disk")

            val ch = chapter(uri, LocalEntryFormat.CB7, cb7.length())
            val doc1 = assertIs<ComicArchiveDocument>(localOpener.openLocal(ch))
            assertEquals(2, doc1.pageCount)
            assertEquals(listOf("2.png", "10.png"), doc1.pageEntryNames)
            assertNotNull(doc1.renderPage(0, 200))
            doc1.close()

            assertTrue(cache.cacheSizeBytesBlocking() > 0L)
            val slotDir = cache.rootDir.listFiles()!!.single { it.isDirectory }
            val fileMtimesBefore = slotDir.listFiles()!!.associate { it.name to it.lastModified() }

            val warmMeta = assertNotNull(localOpener.inspect(uri, LocalEntryFormat.CB7))
            assertEquals(2, warmMeta.pageCount)
            assertTrue(p0.contentEquals(warmMeta.firstPageBytes))

            val doc2 = assertNotNull(localOpener.openLocal(ch))
            assertEquals(2, doc2.pageCount)
            doc2.close()

            assertEquals(fileMtimesBefore, slotDir.listFiles()!!.associate { it.name to it.lastModified() })
            assertTrue(slotDir.listFiles()!!.none { it.name.endsWith(".tmp") })
        } finally {
            cache.rootDir.deleteRecursively()
        }
    }

    @Test
    fun `SAF content URI CB7 openLocal extracts once warm hit skips fd and non-seekable falls back`() = runTest {
        val p0 = pngBytes(0x00FF00)
        val p1 = pngBytes(0xFF00FF)
        val cb7 = writeCb7(tempCbz("saf.cb7"), listOf("b.png" to p1, "a.png" to p0))
        val cache = newExtractionCache()
        try {
            val safOpener = AndroidSafArchiveOpener(
                context = context,
                ioDispatcher = Dispatchers.IO,
                extractionCache = cache,
            )
            provider.fileForUri = { uri -> if (uri.authority == AUTHORITY) cb7 else null }

            val uri = "content://$AUTHORITY/comics/one.cb7"
            val ch = chapter(uri, LocalEntryFormat.CB7, cb7.length())

            val doc1 = assertNotNull(safOpener.openLocal(ch))
            assertEquals(2, doc1.pageCount)
            assertNotNull(doc1.renderPage(0, 200))
            doc1.close()
            assertTrue(fallbackFiles().isEmpty(), "seekable SAF CB7 must use fd channel directly")

            val openedAfterFirst = provider.openedUris.size
            val doc2 = assertNotNull(safOpener.openLocal(ch))
            assertEquals(2, doc2.pageCount)
            doc2.close()
            assertEquals(openedAfterFirst, provider.openedUris.size, "warm SAF CB7 open must not reopen the archive fd")

            // Non-seekable first fd → materializes into fallback cache and still opens via extraction cache.
            val nonSeekUri = "content://$AUTHORITY/comics/nonseek.cb7"
            provider.nonSeekableFirstOpenUris += Uri.parse(nonSeekUri)
            val docNonSeek = assertNotNull(
                safOpener.openLocal(chapter(nonSeekUri, LocalEntryFormat.CB7, cb7.length(), id = "ns")),
            )
            assertEquals(2, docNonSeek.pageCount)
            docNonSeek.close()
            assertEquals(1, fallbackFiles().size)
            assertTrue(fallbackFiles().single().name.endsWith(".cb7"))
        } finally {
            cache.rootDir.deleteRecursively()
        }
    }

    @Test
    fun `cancelled CB7 open finishing in IO closes the document and releases its extraction pin`() = runTest {
        val cb7 = writeCb7(tempCbz("cancel.cb7"), listOf("1.png" to pngBytes(0x00AAFF)))
        provider.fileForUri = { uri -> if (uri.authority == AUTHORITY) cb7 else null }
        val uri = "content://$AUTHORITY/comics/cancel.cb7"
        val cache = newExtractionCache()
        val safOpener = AndroidSafArchiveOpener(
            context = context,
            ioDispatcher = Dispatchers.IO,
            extractionCache = cache,
        )
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        provider.onOpenPfd = { targetUri ->
            if (targetUri.toString() == uri) {
                entered.countDown()
                check(release.await(10, TimeUnit.SECONDS)) { "timed out waiting for test to let open finish" }
            }
        }
        try {
            val job = launch(Dispatchers.Default) {
                safOpener.openCb7(chapter(uri, LocalEntryFormat.CB7, cb7.length()))
            }
            assertTrue(entered.await(10, TimeUnit.SECONDS), "open must reach the SAF descriptor handoff")
            job.cancel()
            release.countDown()
            job.join()

            assertTrue(job.isCancelled)
            assertTrue(cache.cacheSizeBytesBlocking() > 0L, "open extracted pages before cancellation landed")
            cache.clearAllBlocking()
            assertEquals(
                0L,
                cache.cacheSizeBytesBlocking(),
                "cancelled open must close its document and release the extraction pin so clear can evict the slot",
            )
        } finally {
            release.countDown()
            provider.onOpenPfd = {}
            cache.rootDir.deleteRecursively()
        }
    }

    @Test
    fun `CBT inspect openLocal warm reuse and corrupt handling for SAF and local files`() = runTest {
        val p0 = pngBytes(0x123456)
        val p1 = pngBytes(0x654321)
        val rootXml = "<ComicInfo><Series>Tar</Series></ComicInfo>".toByteArray()
        val cbt = writeTar(
            tempCbz("book.cbt"),
            listOf("10.jpg" to p1, "2.jpg" to p0, "ComicInfo.xml" to rootXml),
        )
        val cache = newExtractionCache()
        try {
            val cbtOpener = AndroidSafArchiveOpener(
                context = context,
                ioDispatcher = Dispatchers.IO,
                extractionCache = cache,
            )
            provider.fileForUri = { uri -> if (uri.authority == AUTHORITY) cbt else null }

            val safUri = "content://$AUTHORITY/comics/book.cbt"
            val coldMeta = assertNotNull(cbtOpener.inspect(safUri, LocalEntryFormat.CBT))
            assertEquals(2, coldMeta.pageCount)
            assertTrue(p0.contentEquals(coldMeta.firstPageBytes))
            assertTrue(rootXml.contentEquals(coldMeta.comicInfoXml))
            assertEquals(0L, cache.cacheSizeBytesBlocking(), "cold CBT inspect must not touch extraction cache")

            val ch = chapter(safUri, LocalEntryFormat.CBT, cbt.length())
            val doc1 = assertIs<ComicArchiveDocument>(cbtOpener.openLocal(ch))
            assertEquals(2, doc1.pageCount)
            assertEquals(listOf("2.jpg", "10.jpg"), doc1.pageEntryNames)
            assertNotNull(doc1.renderPage(0, 200))
            doc1.close()

            val openedAfterFirst = provider.openedUris.size
            val doc2 = assertNotNull(cbtOpener.openLocal(ch))
            assertEquals(2, doc2.pageCount)
            doc2.close()
            assertEquals(openedAfterFirst, provider.openedUris.size, "warm CBT open must not reopen archive stream")

            // Corrupt local + SAF CBT return null cleanly.
            val corrupt = File(context.cacheDir, "bad-${System.nanoTime()}.cbt").apply {
                writeBytes(ByteArray(1500) { 0x33 })
                deleteOnExit()
            }
            assertNull(cbtOpener.openLocal(chapter(corrupt.absolutePath, LocalEntryFormat.CBT, corrupt.length())))
            assertNull(cbtOpener.inspect(corrupt.absolutePath, LocalEntryFormat.CBT))
            provider.fileForUri = { uri -> if (uri.authority == AUTHORITY) corrupt else null }
            val badUri = "content://$AUTHORITY/comics/bad.cbt"
            assertNull(cbtOpener.openLocal(chapter(badUri, LocalEntryFormat.CBT, corrupt.length())))
            assertNull(cbtOpener.inspect(badUri, LocalEntryFormat.CBT))
            assertTrue(cache.rootDir.listFiles().orEmpty().none { it.name.endsWith(".tmp") })
        } finally {
            cache.rootDir.deleteRecursively()
        }
    }

    private class FakeTreeEnumerator(
        var children: List<LocalTreeEntry>?,
    ) : LocalTreeEnumerator {
        override suspend fun listChildren(treeUri: String, parentUri: String): List<LocalTreeEntry>? = children
        override suspend fun isAccessible(treeUri: String): LocalRootStatus = LocalRootStatus.AVAILABLE
    }

    @Test
    fun `SAF RAW_DIR openLocal streams children zero-copy with natural sort and sibling ComicInfo`() = runTest {
        val p0 = pngBytes(0xABCDEF)
        val p1 = pngBytes(0xFEDCBA)
        val filesByUri = mapOf(
            "content://$AUTHORITY/raw/2.png" to p0,
            "content://$AUTHORITY/raw/10.png" to p1,
            "content://$AUTHORITY/raw/ci" to "<ComicInfo><Series>RawDir</Series></ComicInfo>".toByteArray(),
        )
        val backingFiles = mutableMapOf<String, File>()
        filesByUri.forEach { (uri, bytes) ->
            backingFiles[uri] = File(context.cacheDir, "child-${System.nanoTime()}.bin").apply {
                writeBytes(bytes)
                deleteOnExit()
            }
        }
        provider.fileForUri = { uri -> backingFiles[uri.toString()] }

        val dirUri = "content://$AUTHORITY/raw"
        val enumerator = FakeTreeEnumerator(
            listOf(
                LocalTreeEntry("content://$AUTHORITY/raw/10.png", "10.png", "10.png", false, p1.size.toLong(), 1L),
                LocalTreeEntry("$dirUri/sub", "sub", "sub", true, 0L, 1L),
                LocalTreeEntry("content://$AUTHORITY/raw/2.png", "2.png", "2.png", false, p0.size.toLong(), 1L),
                LocalTreeEntry("content://$AUTHORITY/raw/ci", "ComicInfo.xml", "ComicInfo.xml", false, 30L, 1L),
            ),
        )
        val cache = newExtractionCache()
        try {
            val rawOpener = AndroidSafArchiveOpener(
                context = context,
                ioDispatcher = Dispatchers.IO,
                extractionCache = cache,
                treeEnumerator = enumerator,
            )
            val rawChapter = chapter(dirUri, LocalEntryFormat.RAW_DIR)

            val doc = assertIs<ComicArchiveDocument>(rawOpener.openLocal(rawChapter))
            assertEquals(2, doc.pageCount)
            assertEquals(listOf("2.png", "10.png"), doc.pageEntryNames)
            assertNotNull(doc.renderPage(0, 200))
            assertNotNull(doc.renderPage(1, 200))
            doc.close()

            assertEquals(0L, cache.cacheSizeBytesBlocking(), "raw dirs are zero-copy and must not extract into cache")
            assertTrue(fallbackFiles().isEmpty())
            assertNull(rawOpener.inspect(dirUri, LocalEntryFormat.RAW_DIR))

            // Missing enumerator or empty listing → null.
            val noEnumOpener = AndroidSafArchiveOpener(
                context = context,
                ioDispatcher = Dispatchers.IO,
                extractionCache = cache,
                treeEnumerator = null,
            )
            assertNull(noEnumOpener.openLocal(rawChapter))

            enumerator.children = emptyList()
            assertNull(rawOpener.openLocal(rawChapter))

            enumerator.children = null
            assertNull(rawOpener.openLocal(rawChapter))
        } finally {
            cache.rootDir.deleteRecursively()
        }
        assertFalse(backingFiles.isEmpty())
    }

    @Test
    fun `openLocal routes CBR zip containers and returns null for non-matching containers and EPUB`() = runTest {
        val zipCbr = writeZip(tempCbz("fake.cbr"), listOf("1.png" to pngBytes(0x123456)))
        provider.fileForUri = { uri -> if (uri.authority == AUTHORITY) zipCbr else null }
        val cbrUri = "content://$AUTHORITY/comics/vol.cbr"

        val cbrDoc = opener.openLocal(chapter(cbrUri, LocalEntryFormat.CBR, zipCbr.length()))
        assertNotNull(cbrDoc, "zip-format .cbr must open without junrar")
        assertEquals(1, cbrDoc.pageCount)
        cbrDoc.close()

        assertNull(opener.openLocal(chapter(cbrUri, LocalEntryFormat.CB7)))
        assertNull(opener.openLocal(chapter(cbrUri, LocalEntryFormat.CBT)))
        assertNull(opener.openLocal(chapter(cbrUri, LocalEntryFormat.RAW_DIR)))
        assertNull(opener.openLocal(chapter(cbrUri, LocalEntryFormat.EPUB)))
    }

    @Test
    fun `resolveReflowableFile returns local path or materializes EPUB into cache`() = runTest {
        val epubBytes = ByteArray(4096) { (it % 251).toByte() }
        val localEpub = File(context.cacheDir, "local-${System.nanoTime()}.epub")
        localEpub.writeBytes(epubBytes)
        localEpub.deleteOnExit()

        val localPath = opener.resolveReflowableFile(chapter(localEpub.absolutePath, LocalEntryFormat.EPUB))
        assertEquals(localEpub.absolutePath, localPath?.toString())
        assertNull(opener.resolveReflowableFile(chapter(localEpub.absolutePath, LocalEntryFormat.CBZ)))

        val epubFile = File(context.cacheDir, "remote-${System.nanoTime()}.epub")
        epubFile.writeBytes(epubBytes)
        epubFile.deleteOnExit()
        provider.fileForUri = { uri -> if (uri.authority == AUTHORITY) epubFile else null }
        val contentUri = "content://$AUTHORITY/books/novel.epub"

        val resolved = assertNotNull(opener.resolveReflowableFile(chapter(contentUri, LocalEntryFormat.EPUB, epubBytes.size.toLong())))
        val resolvedFile = resolved.toFile()
        assertTrue(resolvedFile.isFile)
        assertTrue(resolvedFile.name.endsWith(".epub"))
        assertTrue(resolvedFile.readBytes().contentEquals(epubBytes))
    }

    @Test
    fun `fallback cache evicts oldest entries above maxFallbackBytes while protecting current file`() = runTest {
        val random = Random(42L)
        fun bigCbz(): File {
            val bytes1 = ByteArray(14 * 1024).also { random.nextBytes(it) }
            val bytes2 = ByteArray(14 * 1024).also { random.nextBytes(it) }
            return writeZip(tempCbz(), listOf("1.png" to bytes1, "2.png" to bytes2))
        }
        val cbzA = bigCbz()
        val cbzB = bigCbz()
        val uriA = "content://$AUTHORITY/comics/a.cbz"
        val uriB = "content://$AUTHORITY/comics/b.cbz"
        provider.fileForUri = { uri ->
            when (uri.toString()) {
                uriA -> cbzA
                uriB -> cbzB
                else -> null
            }
        }
        provider.nonSeekableFirstOpenUris += Uri.parse(uriA)
        provider.nonSeekableFirstOpenUris += Uri.parse(uriB)

        val smallCapOpener = AndroidSafArchiveOpener(
            context = context,
            ioDispatcher = Dispatchers.IO,
            maxFallbackBytes = 40L * 1024L,
        )

        val docA = assertNotNull(smallCapOpener.openCbz(chapter(uriA, LocalEntryFormat.CBZ, cbzA.length(), id = "a")))
        assertEquals(2, docA.pageCount)
        docA.close()
        Thread.sleep(25)

        val docB = assertNotNull(smallCapOpener.openCbz(chapter(uriB, LocalEntryFormat.CBZ, cbzB.length(), id = "b")))
        try {
            assertEquals(2, docB.pageCount)
        } finally {
            docB.close()
        }

        val remaining = fallbackFiles()
        assertTrue(remaining.none { it.name.endsWith(".tmp") })
        assertTrue(
            remaining.sumOf { it.length() } <= 40L * 1024L,
            "fallback cache must stay within maxFallbackBytes after prune",
        )
        assertEquals(1, remaining.size, "oldest fallback file should have been evicted, keeping current one")
    }

    private fun writeStoredZip(file: File, entries: List<Pair<String, ByteArray>>): File {
        ZipOutputStream(file.outputStream().buffered()).use { zip ->
            for ((name, bytes) in entries) {
                val crc32 = CRC32().apply { update(bytes) }
                val entry = ZipEntry(name).apply {
                    method = ZipEntry.STORED
                    size = bytes.size.toLong()
                    compressedSize = bytes.size.toLong()
                    crc = crc32.value
                }
                zip.putNextEntry(entry)
                zip.write(bytes)
                zip.closeEntry()
            }
        }
        return file
    }

    @Test
    fun `non-seekable SAF same-size replacement with unknown mtime and zero size never serves stale fallback`() = runTest {
        val v1 = writeStoredZip(
            tempCbz("v1.cbz"),
            listOf("1.png" to ByteArray(600) { 0x11 }, "2.png" to ByteArray(600) { 0x22 }),
        )
        val v2 = writeStoredZip(
            tempCbz("v2.cbz"),
            listOf("1.png" to ByteArray(600) { 0x33 }, "3.png" to ByteArray(600) { 0x44 }),
        )
        assertEquals(v1.length(), v2.length(), "fixture must test a same-byte-size replacement")
        var currentFile = v1
        provider.fileForUri = { uri -> if (uri.authority == AUTHORITY) currentFile else null }
        val uri = "content://$AUTHORITY/comics/replaced-unknown.cbz"
        val uriObj = Uri.parse(uri)
        provider.nonSeekableUris += uriObj
        val ch = chapter(uri, LocalEntryFormat.CBZ, sizeBytes = 0L)

        val doc1 = assertNotNull(opener.openCbz(ch))
        try {
            assertEquals(listOf("1.png", "2.png"), doc1.pageEntryNames)
        } finally {
            doc1.close()
        }
        assertEquals(1, fallbackFiles().size)
        assertEquals(2, provider.openCounts[uriObj], "first fallback open must open fd probe once and stream copy once")

        currentFile = v2

        val doc2 = assertNotNull(opener.openCbz(ch))
        try {
            assertEquals(
                listOf("1.png", "3.png"),
                doc2.pageEntryNames,
                "unknown mtime with expectedSize <= 0 must re-copy fresh bytes instead of trusting stale cache",
            )
        } finally {
            doc2.close()
        }
        assertEquals(1, fallbackFiles().size, "fresh copy with unchanged key must overwrite target without duplicates")
        assertTrue(fallbackFiles().none { it.name.endsWith(".tmp") }, "no leftover temp files")
    }

    @Test
    fun `non-seekable SAF known mtime warm hit skips copy and replacement evicts old version`() = runTest {
        val v1 = writeStoredZip(tempCbz("v1m.cbz"), listOf("1.png" to ByteArray(800) { 0x11 }))
        val v2 = writeStoredZip(tempCbz("v2m.cbz"), listOf("2.png" to ByteArray(800) { 0x22 }))
        assertEquals(v1.length(), v2.length(), "fixture must differ only in mtime, not size")
        var currentFile = v1
        var currentModified = 1_000L
        provider.fileForUri = { uri -> if (uri.authority == AUTHORITY) currentFile else null }
        provider.sizeAndModifiedForUri = { uri ->
            if (uri.authority == AUTHORITY) currentFile.length() to currentModified else null
        }
        val uri = "content://$AUTHORITY/comics/replaced-mtime.cbz"
        provider.nonSeekableUris += Uri.parse(uri)
        val ch = chapter(uri, LocalEntryFormat.CBZ, sizeBytes = 0L)

        val doc1 = assertNotNull(opener.openCbz(ch))
        try {
            assertEquals(listOf("1.png"), doc1.pageEntryNames)
        } finally {
            doc1.close()
        }
        val filesAfterFirst = fallbackFiles()
        assertEquals(1, filesAfterFirst.size)
        val firstCacheName = filesAfterFirst.single().name
        assertTrue(firstCacheName.endsWith(".cbz"))
        val uriObj = Uri.parse(uri)
        val openCountAfterFirst = provider.openCounts[uriObj] ?: 0

        val doc2 = assertNotNull(opener.openCbz(ch))
        try {
            assertEquals(listOf("1.png"), doc2.pageEntryNames)
        } finally {
            doc2.close()
        }
        assertEquals(
            openCountAfterFirst + 1,
            provider.openCounts[uriObj],
            "warm hit with matching mtime and size must only open the fd probe and skip the stream copy",
        )
        assertEquals(1, fallbackFiles().size)
        assertEquals(firstCacheName, fallbackFiles().single().name)

        currentFile = v2
        currentModified = 2_000L

        val doc3 = assertNotNull(opener.openCbz(ch))
        try {
            assertEquals(listOf("2.png"), doc3.pageEntryNames, "new mtime must produce fresh content for same-size file")
        } finally {
            doc3.close()
        }
        assertEquals(1, fallbackFiles().size, "old revision of same URI must be removed from fallback cache")
        assertFalse(File(fallbackDir(), firstCacheName).exists(), "stale v1 cache file must be deleted")
        assertTrue(fallbackFiles().none { it.name.endsWith(".tmp") })
    }

    @Test
    fun `inspect non-seekable SAF with unknown mtime does not serve stale ComicInfo pageCount or first page`() = runTest {
        val v1Page0 = ByteArray(256) { 0x0A }
        val v2Page0 = ByteArray(300) { 0x2B }
        val xml1 = "<ComicInfo><Series>First Series</Series></ComicInfo>".toByteArray()
        val xml2 = "<ComicInfo><Series>Second Series</Series></ComicInfo>".toByteArray()
        val v1 = writeZip(
            tempCbz("iv1.cbz"),
            listOf("1.png" to v1Page0, "ComicInfo.xml" to xml1),
        )
        val v2 = writeZip(
            tempCbz("iv2.cbz"),
            listOf(
                "1.png" to v2Page0,
                "2.png" to ByteArray(128) { 0x2C },
                "3.png" to ByteArray(128) { 0x2D },
                "ComicInfo.xml" to xml2,
            ),
        )
        var currentFile = v1
        provider.fileForUri = { uri -> if (uri.authority == AUTHORITY) currentFile else null }
        val uri = "content://$AUTHORITY/comics/inspect-nonseek.cbz"
        provider.nonSeekableUris += Uri.parse(uri)

        val meta1 = assertNotNull(opener.inspect(uri, LocalEntryFormat.CBZ))
        assertEquals(1, meta1.pageCount)
        assertTrue(String(meta1.comicInfoXml!!).contains("First Series"))
        assertTrue(v1Page0.contentEquals(meta1.firstPageBytes))
        assertEquals(1, fallbackFiles().size)

        currentFile = v2

        val meta2 = assertNotNull(opener.inspect(uri, LocalEntryFormat.CBZ))
        assertEquals(3, meta2.pageCount, "inspect must not return stale pageCount after same-URI replacement")
        assertTrue(String(meta2.comicInfoXml!!).contains("Second Series"), "inspect must return fresh ComicInfo.xml")
        assertTrue(v2Page0.contentEquals(meta2.firstPageBytes), "inspect must return fresh page-0 bytes")
        assertEquals(1, fallbackFiles().size, "repeated unknown-mtime inspects must not accumulate duplicate cache files")
        assertTrue(fallbackFiles().none { it.name.endsWith(".tmp") })
    }

    companion object {
        private const val AUTHORITY = "com.raulshma.jellyplay.test.safarchiveopener"
    }
}

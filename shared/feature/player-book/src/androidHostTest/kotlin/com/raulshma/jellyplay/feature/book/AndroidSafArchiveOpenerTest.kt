package com.raulshma.jellyplay.feature.book

import android.app.Application
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.pm.ProviderInfo
import android.database.Cursor
import android.graphics.Bitmap
import android.net.Uri
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.content.res.AssetFileDescriptor
import androidx.test.core.app.ApplicationProvider
import com.raulshma.jellyplay.core.model.LocalChapter
import com.raulshma.jellyplay.core.model.LocalEntryFormat
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Random
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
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
        val openCounts = mutableMapOf<Uri, Int>()
        val openedUris = mutableListOf<Uri>()
        private var emptyFile: File? = null

        override fun onCreate(): Boolean = true

        override fun getType(uri: Uri): String? = null

        override fun query(
            uri: Uri,
            projection: Array<out String>?,
            selection: String?,
            selectionArgs: Array<out String>?,
            sortOrder: String?,
        ): Cursor? = null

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
            openPfd(uri)?.let { AssetFileDescriptor(it, 0L, AssetFileDescriptor.UNKNOWN_LENGTH) }

        override fun openAssetFile(
            uri: Uri,
            mode: String,
            signal: CancellationSignal?,
        ): AssetFileDescriptor? =
            openPfd(uri)?.let { AssetFileDescriptor(it, 0L, AssetFileDescriptor.UNKNOWN_LENGTH) }

        private fun openPfd(uri: Uri): ParcelFileDescriptor? {
            val count = (openCounts[uri] ?: 0) + 1
            openCounts[uri] = count
            openedUris += uri
            val target: File? = if (uri in nonSeekableFirstOpenUris && count == 1) {
                emptyFile ?: File(appContext.cacheDir, "empty-probe-${System.nanoTime()}.bin").also { f ->
                    f.writeBytes(ByteArray(0))
                    f.deleteOnExit()
                    emptyFile = f
                }
            } else {
                fileForUri(uri)
            }
            val file = target ?: return null
            return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
        }
    }

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        fallbackDir().deleteRecursively()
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
    }

    private fun fallbackDir() = File(context.cacheDir, "local-saf-fallback")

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

    @Test
    fun `openLocal routes CBR zip containers and defers EPUB CB7 CBT and RAW_DIR`() = runTest {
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

    companion object {
        private const val AUTHORITY = "com.raulshma.jellyplay.test.safarchiveopener"
    }
}

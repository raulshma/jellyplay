package com.raulshma.jellyplay.feature.book

import com.raulshma.jellyplay.core.model.LocalRootStatus
import com.raulshma.jellyplay.core.data.local.LocalTreeEntry
import com.raulshma.jellyplay.core.data.local.LocalTreeEnumerator
import java.io.ByteArrayInputStream
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest

class RawDirPageSourceTest {

    private val tempDirs = mutableListOf<File>()

    @AfterTest
    fun tearDown() {
        tempDirs.forEach { it.deleteRecursively() }
        tempDirs.clear()
    }

    private fun newTempDir(prefix: String = "rawdir-test"): File =
        Files.createTempDirectory(prefix).toFile().also { tempDirs.add(it) }

    private fun treeEntry(name: String, isDir: Boolean = false, uri: String = "content://tree/$name") = LocalTreeEntry(
        documentUri = uri,
        relativePath = name,
        name = name,
        isDirectory = isDir,
        sizeBytes = 0L,
        lastModifiedMs = 0L,
    )

    @Test
    fun `RawDirFilePageSource filters non-recursively sorts naturally and reads sibling ComicInfo`() {
        val dir = newTempDir()
        val p2 = byteArrayOf(2, 2, 2)
        val p10 = byteArrayOf(10, 10)
        val cover = byteArrayOf(99)
        File(dir, "10.png").writeBytes(p10)
        File(dir, "2.png").writeBytes(p2)
        File(dir, "Cover.PNG").writeBytes(cover)
        File(dir, "notes.txt").writeText("ignore me")
        File(dir, "comicinfo.XML").writeText("<ComicInfo><Series>Folder</Series></ComicInfo>")
        val subDir = File(dir, "sub").apply { mkdirs() }
        File(subDir, "1.png").writeBytes(byteArrayOf(1))
        File(dir, "fake.jpg").mkdir() // directory named like an image must be ignored

        val source = assertNotNull(RawDirFilePageSource.open(dir))
        assertEquals(3, source.pageCount)
        assertEquals(listOf("2.png", "10.png", "Cover.PNG"), source.pageEntryNames)
        assertTrue(p2.contentEquals(source.readBytes(0)))
        assertTrue(p10.contentEquals(source.readBytes(1)))
        assertTrue(cover.contentEquals(source.readBytes(2)))
        assertNull(source.readBytes(3))
        assertNull(source.openEntryStream(-1))
        assertEquals("<ComicInfo><Series>Folder</Series></ComicInfo>", String(source.readComicInfoXml()!!))

        // Fresh streams per call, caller closes.
        val s1 = assertNotNull(source.openEntryStream(1))
        val s2 = assertNotNull(source.openEntryStream(1))
        assertTrue(p10.contentEquals(s1.readBytes()))
        assertTrue(p10.contentEquals(s2.readBytes()))
        s1.close()
        s2.close()
        source.close()

        val doc = assertNotNull(ComicArchiveDocument.openSource(RawDirFilePageSource.open(dir)!!))
        assertEquals(3, doc.pageCount)
        assertEquals(listOf("2.png", "10.png", "Cover.PNG"), doc.pageEntryNames)
        doc.close()
    }

    @Test
    fun `RawDirFilePageSource returns null for non dirs and dirs without images`() {
        val dir = newTempDir()
        File(dir, "only.txt").writeText("x")
        assertNull(RawDirFilePageSource.open(dir))
        assertNull(RawDirFilePageSource.open(File(dir, "only.txt")))
        assertNull(RawDirFilePageSource.open(File(dir, "missing")))
    }

    @Test
    fun `RawDirSafPageSource create filters sorts and opens fresh child streams`() {
        val children = listOf(
            treeEntry("10.jpg", uri = "content://doc/10"),
            treeEntry("sub", isDir = true, uri = "content://doc/dir"),
            treeEntry("2.jpg", uri = "content://doc/2"),
            treeEntry("readme.txt", uri = "content://doc/txt"),
            treeEntry("ComicInfo.xml", uri = "content://doc/xml"),
            treeEntry("cover.webp", uri = "content://doc/cover"),
        )
        val streamsByUri = mapOf(
            "content://doc/10" to byteArrayOf(10),
            "content://doc/2" to byteArrayOf(2),
            "content://doc/cover" to byteArrayOf(7, 7),
            "content://doc/xml" to "<ComicInfo/>".toByteArray(),
        )
        val openedUris = mutableListOf<String>()
        val source = assertNotNull(
            RawDirSafPageSource.create(
                children = children,
                openStream = { uri ->
                    openedUris += uri
                    streamsByUri[uri]?.let { ByteArrayInputStream(it) }
                },
            ),
        )

        assertEquals(listOf("2.jpg", "10.jpg", "cover.webp"), source.pageEntryNames)
        assertEquals(3, source.pageCount)
        assertEquals(listOf<Byte>(2), source.readBytes(0)!!.toList())
        assertEquals(listOf<Byte>(2), source.readBytes(0)!!.toList())
        assertEquals(listOf("content://doc/2", "content://doc/2"), openedUris.take(2))

        val pageStream = assertNotNull(source.openEntryStream(2))
        assertTrue(pageStream.readBytes().contentEquals(byteArrayOf(7, 7)))
        pageStream.close()

        assertTrue("<ComicInfo/>".toByteArray().contentEquals(source.readComicInfoXml()))
        assertEquals(3, source.pageCount, "close must not invalidate zero-copy SAF source")
        source.close()

        assertNull(RawDirSafPageSource.create(emptyList(), openStream = { null }))
        assertNull(RawDirSafPageSource.create(listOf(treeEntry("only.txt")), openStream = { null }))
    }

    @Test
    fun `RawDirSafPageSource open lists children through enumerator and handles null or empty`() = runTest {
        val dirUri = "content://com.android.externalstorage.documents/tree/root/document/series"
        var seenArgs: Pair<String, String>? = null
        val enumerator = object : LocalTreeEnumerator {
            var next: List<LocalTreeEntry>? = listOf(treeEntry("b10.png"), treeEntry("b2.png"))
            override suspend fun listChildren(treeUri: String, parentUri: String): List<LocalTreeEntry>? {
                seenArgs = treeUri to parentUri
                return next
            }
            override suspend fun isAccessible(treeUri: String): LocalRootStatus = LocalRootStatus.AVAILABLE
        }
        val bytes = mapOf(
            "content://tree/b2.png" to byteArrayOf(2),
            "content://tree/b10.png" to byteArrayOf(1, 0),
        )
        val openStream: (String) -> java.io.InputStream? = { uri -> bytes[uri]?.let { ByteArrayInputStream(it) } }

        val source = assertNotNull(RawDirSafPageSource.open(enumerator, dirUri, dirUri, openStream))
        assertEquals(dirUri to dirUri, seenArgs)
        assertEquals(listOf("b2.png", "b10.png"), source.pageEntryNames)
        assertNull(source.readComicInfoXml())

        enumerator.next = emptyList()
        assertNull(RawDirSafPageSource.open(enumerator, dirUri, dirUri, openStream))

        enumerator.next = null
        assertNull(RawDirSafPageSource.open(enumerator, dirUri, dirUri, openStream))
    }
}

package com.raulshma.jellyplay.feature.book

import com.raulshma.jellyplay.core.datastore.reader.CustomEpubFont
import com.raulshma.jellyplay.feature.book.epub.EpubCustomFontStore
import okio.FileSystem
import okio.Path
import okio.Path.Companion.toPath
import java.nio.file.Files
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.CoroutineContext
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest

class EpubCustomFontStoreTest {

    private val tempDirs = mutableListOf<Path>()

    private fun newRoot(): Path {
        val dir = Files.createTempDirectory("epub-font-store-test").toAbsolutePath().toString().toPath()
        tempDirs.add(dir)
        return dir
    }

    @AfterTest
    fun cleanUp() {
        tempDirs.forEach { dir ->
            runCatching { FileSystem.SYSTEM.deleteRecursively(dir, mustExist = false) }
        }
        tempDirs.clear()
    }

    private fun ttfBytes(magic: String = "\u0000\u0001\u0000\u0000") =
        magic.encodeToByteArray() + ByteArray(32) { 7 }

    private fun otfBytes() = "OTTO".encodeToByteArray() + ByteArray(32) { 3 }

    @Test
    fun `round trip persists ttf true and otf fonts with display names`() = runTest {
        val root = newRoot()
        val store = EpubCustomFontStore(root)
        val ttf = store.importFont("Lora", "ttf", ttfBytes())
        val trueType = store.importFont("Merriweather", "", ttfBytes("true"))
        val otf = store.importFont("Inter", "otf", otfBytes())
        assertNotNull(ttf)
        assertNotNull(trueType)
        assertNotNull(otf)
        assertEquals(CustomEpubFont.FORMAT_TTF, ttf.format)
        assertEquals(CustomEpubFont.FORMAT_TTF, trueType.format)
        assertEquals(CustomEpubFont.FORMAT_OTF, otf.format)

        val reopened = EpubCustomFontStore(root)
        val listed = reopened.listFonts()
        assertEquals(listOf("Inter", "Lora", "Merriweather"), listed.map { it.displayName })
        listed.forEach { font ->
            val path = reopened.fileFor(font)
            assertNotNull(path)
            assertEquals(font.fileName, path.name)
            assertTrue(FileSystem.SYSTEM.exists(path))
        }
        assertEquals(listOf(ttf.fileName, trueType.fileName, otf.fileName).size, listed.size)
    }

    @Test
    fun `rejects empty short junk and format mismatch bytes`() = runTest {
        val store = EpubCustomFontStore(newRoot())
        assertNull(store.importFont("Empty", "ttf", ByteArray(0)))
        assertNull(store.importFont("Short", "ttf", byteArrayOf(0, 1, 0)))
        assertNull(store.importFont("Junk", "ttf", "not-a-font-at-all".encodeToByteArray()))
        assertNull(store.importFont("WrongExt", "otf", ttfBytes()))
        assertNull(store.importFont("WrongExt2", ".ttf", otfBytes()))
        assertTrue(store.listFonts().isEmpty())
    }

    @Test
    fun `fileFor and deleteFont block path traversal ids and filenames`() = runTest {
        val root = newRoot()
        val outside = root.parent ?: error("temp root must have a parent")
        val sentinelName = "outside-${System.nanoTime()}.ttf"
        val sentinelPath = outside / sentinelName
        FileSystem.SYSTEM.write(sentinelPath) { write(ttfBytes()) }
        try {
            val store = EpubCustomFontStore(root)
            val valid = store.importFont("Valid", "ttf", ttfBytes())
            assertNotNull(valid)

            assertNull(store.fileFor(valid.copy(id = "../outside")))
            assertNull(store.fileFor(valid.copy(id = "a/b")))
            assertNull(store.fileFor(valid.copy(id = "")))
            assertNull(store.fileFor(valid.copy(format = "ttf", fileName = "../$sentinelName")))
            assertNull(store.fileFor(valid.copy(fileName = "other.ttf")))
            assertNull(store.fileFor(valid.copy(format = "exe", fileName = "${valid.id}.exe")))

            store.deleteFont("../$sentinelName")
            store.deleteFont(valid.id + "/../../")
            store.deleteFont("../../outside")
            assertTrue(FileSystem.SYSTEM.exists(sentinelPath))
            assertTrue(store.listFonts().isNotEmpty())
        } finally {
            FileSystem.SYSTEM.delete(sentinelPath, mustExist = false)
        }
    }

    @Test
    fun `deleteFont removes binary and name sidecar`() = runTest {
        val root = newRoot()
        val store = EpubCustomFontStore(root)
        val imported = store.importFont("Crimson Pro", "otf", otfBytes())
        assertNotNull(imported)
        assertNotNull(store.fileFor(imported))

        store.deleteFont(imported.id)
        assertEquals(emptyList(), store.listFonts())
        val afterDeletePath = store.fileFor(imported)
        assertNotNull(afterDeletePath)
        assertFalse(FileSystem.SYSTEM.exists(afterDeletePath))
        assertFalse(FileSystem.SYSTEM.exists(root / "${imported.id}.otf"))
        assertFalse(FileSystem.SYSTEM.exists(root / "${imported.id}.name"))
        // Idempotent on already-deleted / never-seen ids.
        store.deleteFont(imported.id)
        store.deleteFont("missing-id")
    }

    @Test
    fun `fileFor derives pure path without disk existence check`() {
        val store = EpubCustomFontStore(newRoot())
        val neverImported = CustomEpubFont(
            id = "not-on-disk",
            displayName = "Ghost",
            fileName = "not-on-disk.ttf",
            format = CustomEpubFont.FORMAT_TTF,
        )
        assertNotNull(store.fileFor(neverImported))
    }

    @Test
    fun `store disk methods dispatch onto injected io dispatcher`() = runTest {
        val callerThread = Thread.currentThread().name
        val dispatchCount = AtomicInteger(0)
        val workerThreads = java.util.concurrent.ConcurrentLinkedQueue<String>()
        val countingDispatcher = object : CoroutineDispatcher() {
            override fun dispatch(context: CoroutineContext, block: Runnable) {
                dispatchCount.incrementAndGet()
                Dispatchers.IO.dispatch(
                    context,
                    Runnable {
                        workerThreads += Thread.currentThread().name
                        block.run()
                    },
                )
            }
        }
        val store = EpubCustomFontStore(newRoot(), ioDispatcher = countingDispatcher)

        val imported = store.importFont("Lora", "ttf", ttfBytes())
        assertNotNull(imported)
        val listed = store.listFonts()
        assertEquals(listOf("Lora"), listed.map { it.displayName })
        store.deleteFont(imported.id)
        assertTrue(store.listFonts().isEmpty())

        assertTrue(dispatchCount.get() >= 4, "expected store IO to use injected dispatcher")
        assertTrue(workerThreads.isNotEmpty())
        assertTrue(workerThreads.none { it == callerThread }, "disk blocks must not run on caller thread")
    }
}

package com.raulshma.jellyplay.core.data.local

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class AndroidLocalCoverCacheTest {

    private lateinit var context: Context
    private lateinit var coverDir: File
    private lateinit var cache: AndroidLocalCoverCache

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        coverDir = File(context.cacheDir, "local-covers")
        coverDir.deleteRecursively()
        cache = AndroidLocalCoverCache(context, ioDispatcher = Dispatchers.IO)
    }

    @After
    fun tearDown() {
        coverDir.deleteRecursively()
    }

    @Test
    fun coverFilePath_returnsPathWithoutCreatingDirectory_andRejectsUnsafeKeys() {
        assertFalse(coverDir.exists())

        assertEquals(File(coverDir, "s1.webp").absolutePath, cache.coverFilePath("s1.webp"))
        assertNull(cache.coverFilePath(""))
        assertNull(cache.coverFilePath("../evil.webp"))
        assertNull(cache.coverFilePath("sub/s1.webp"))

        assertFalse(coverDir.exists(), "coverFilePath must be pure path math and never mkdirs")
    }

    @Test
    fun coverExists_checksRealFilePresence_rejectsTraversal_andDoesNotCreateDirectory() = runTest {
        assertFalse(coverDir.exists())
        assertFalse(cache.coverExists("missing.webp"))
        assertFalse(coverDir.exists(), "coverExists must not create the cover directory")

        coverDir.mkdirs()
        File(coverDir, "s1.webp").writeBytes(byteArrayOf(1, 2, 3))
        File(coverDir, "adir").mkdirs()

        assertTrue(cache.coverExists("s1.webp"))
        assertFalse(cache.coverExists("missing.webp"))
        assertFalse(cache.coverExists("adir"), "directories must not count as cover files")
        assertFalse(cache.coverExists("../s1.webp"))
        assertFalse(cache.coverExists(".."))
        assertFalse(cache.coverExists(""))
        assertFalse(cache.coverExists("sub/s1.webp"))
    }

    @Test
    fun clearAll_removesCoverFiles_soCoverExistsReturnsFalse() = runTest {
        coverDir.mkdirs()
        File(coverDir, "s1.webp").writeBytes(byteArrayOf(1, 2, 3))
        File(coverDir, "s2.webp").writeBytes(byteArrayOf(4, 5, 6))
        assertTrue(cache.coverExists("s1.webp"))
        assertTrue(cache.coverExists("s2.webp"))
        assertTrue(cache.cacheSizeBytes() > 0L)

        cache.clearAll()

        assertFalse(cache.coverExists("s1.webp"))
        assertFalse(cache.coverExists("s2.webp"))
        assertEquals(0L, cache.cacheSizeBytes())
    }
}
